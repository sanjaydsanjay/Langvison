from datetime import UTC, datetime, timedelta
from typing import Annotated
from uuid import UUID, uuid4

from fastapi import APIRouter, Depends, status
from pydantic import BaseModel, ConfigDict, Field
from sqlalchemy import select

from app.core.config import get_settings
from app.core.exceptions import AppError
from app.core.rate_limit import rate_limit
from app.core.security import CurrentUserDep
from app.core.ssrf import safe_head_with_redirects
from app.core.storage import (
    create_presigned_put,
    delete_object,
    head_object,
    read_leading_bytes,
    sanitize_filename,
    validate_storage_key_owner,
)
from app.db.models import Project, UploadedVideo
from app.db.session import DbSessionDep
from app.modules.uploads.magic_bytes import (
    ALLOWED_VIDEO_MIMES,
    validate_declared_upload,
    validate_magic_bytes,
)
from app.modules.users.router import get_active_plan_for_user

router = APIRouter(prefix="/uploads", tags=["uploads"])


class UploadInitRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")
    project_id: UUID | None = None
    original_filename: str = Field(min_length=1, max_length=255)
    mime_type: str = Field(min_length=3, max_length=100)
    file_size_bytes: int = Field(gt=0)


class UploadFromUrlRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")
    project_id: UUID | None = None
    source_url: str = Field(min_length=8, max_length=2048)
    original_filename: str | None = Field(default=None, max_length=255)


@router.post("/init", status_code=status.HTTP_201_CREATED)
async def init_upload(
    body: UploadInitRequest,
    user: CurrentUserDep,
    db: DbSessionDep,
    _rl: Annotated[None, Depends(rate_limit("uploads_init", get_settings().rate_limit_upload_rpm))],
) -> dict:
    _, plan = await get_active_plan_for_user(db, user)
    safe_name = sanitize_filename(body.original_filename)
    normalized_mime = body.mime_type.strip().lower()
    ext = validate_declared_upload(
        safe_name,
        normalized_mime,
        body.file_size_bytes,
        plan.max_upload_size_mb,
    )

    if body.project_id:
        proj = (
            await db.execute(
                select(Project).where(Project.id == body.project_id, Project.user_id == user.id)
            )
        ).scalar_one_or_none()
        if proj is None:
            raise AppError("NOT_FOUND", "Target project not found.", status_code=404)

    upload_id = uuid4()
    settings = get_settings()
    storage_key = f"uploads/{user.id}/{upload_id}/source{ext}"
    put_url, expires_at = create_presigned_put(storage_key, normalized_mime)

    row = UploadedVideo(
        id=upload_id,
        user_id=user.id,
        project_id=body.project_id,
        source_type="local_upload",
        original_filename=safe_name,
        mime_type=normalized_mime,
        storage_bucket=settings.s3_bucket,
        storage_key=storage_key,
        file_size_bytes=body.file_size_bytes,
        upload_status="pending_upload",
        expires_at=datetime.now(UTC) + timedelta(days=plan.retention_days),
    )
    db.add(row)
    await db.commit()

    return {
        "upload_id": str(upload_id),
        "storage_key": storage_key,
        "put_url": put_url,
        "required_headers": {"Content-Type": normalized_mime},
        "expires_at": expires_at.isoformat(),
    }


@router.post("/{upload_id}/complete", status_code=status.HTTP_202_ACCEPTED)
async def complete_upload(
    upload_id: UUID,
    user: CurrentUserDep,
    db: DbSessionDep,
) -> dict:
    row = (
        await db.execute(
            select(UploadedVideo).where(
                UploadedVideo.id == upload_id, UploadedVideo.user_id == user.id
            )
        )
    ).scalar_one_or_none()
    if row is None:
        raise AppError("NOT_FOUND", "Upload record not found.", status_code=404)
    validate_storage_key_owner(row.storage_key, str(user.id))
    if row.upload_status != "pending_upload":
        if row.upload_status in ("probing", "ready"):
            return {
                "upload_id": str(row.id),
                "status": row.upload_status,
                "detected_mime": row.mime_type,
            }
        raise AppError(
            "CONFLICT",
            f"Upload in status '{row.upload_status}' cannot be completed.",
            status_code=409,
        )

    head_object(row.storage_key)
    leading = read_leading_bytes(row.storage_key, 64)
    detected_mime = validate_magic_bytes(leading, row.mime_type)

    row.mime_type = detected_mime
    row.upload_status = "probing"
    await db.commit()

    # Dispatch async FFprobe metadata task on media_cpu queue.
    from app.workers.tasks import probe_video_task

    probe_video_task.delay(str(row.id), str(user.id))
    return {"upload_id": str(row.id), "status": "probing", "detected_mime": detected_mime}


@router.post("/from-url", status_code=status.HTTP_202_ACCEPTED)
async def upload_from_authorized_url(
    body: UploadFromUrlRequest,
    user: CurrentUserDep,
    db: DbSessionDep,
    _rl: Annotated[None, Depends(rate_limit("uploads_url", get_settings().rate_limit_upload_rpm))],
) -> dict:
    """Ingest a direct authorized video URL with SSRF, redirect, MIME & size checks."""
    settings = get_settings()
    if not settings.enable_direct_authorized_url_download:
        raise AppError(
            "PROVIDER_NOT_CONFIGURED",
            "Authorized URL ingestion is disabled in this environment.",
            status_code=503,
        )
    _, plan = await get_active_plan_for_user(db, user)
    if body.project_id:
        proj = (
            await db.execute(
                select(Project).where(Project.id == body.project_id, Project.user_id == user.id)
            )
        ).scalar_one_or_none()
        if proj is None:
            raise AppError("NOT_FOUND", "Target project not found.", status_code=404)

    final_url, resp = await safe_head_with_redirects(body.source_url)
    mime = resp.headers.get("content-type", "").split(";", 1)[0].strip().lower()
    if mime not in ALLOWED_VIDEO_MIMES:
        raise AppError(
            code="URL_REJECTED",
            message=(
                "URL must point directly to a permitted video MIME type "
                f"(got '{mime or 'unknown'}')."
            ),
            status_code=422,
        )

    size_raw = resp.headers.get("content-length")
    file_size = int(size_raw) if size_raw and size_raw.isdigit() else 1
    max_bytes = plan.max_upload_size_mb * 1024 * 1024
    if file_size <= 0 or file_size > max_bytes:
        raise AppError(
            "FILE_TOO_LARGE",
            f"Remote video exceeds your plan limit ({plan.max_upload_size_mb} MB).",
            status_code=413,
        )

    ext_map = {
        "video/mp4": ".mp4",
        "video/webm": ".webm",
        "video/quicktime": ".mov",
        "video/x-matroska": ".mkv",
    }
    ext = ext_map[mime]
    raw_name = body.original_filename or final_url.rsplit("/", 1)[-1] or f"url_video{ext}"
    safe_name = sanitize_filename(raw_name, fallback=f"url_video{ext}")
    upload_id = uuid4()
    storage_key = f"uploads/{user.id}/{upload_id}/source{ext}"

    row = UploadedVideo(
        id=upload_id,
        user_id=user.id,
        project_id=body.project_id,
        source_type="authorized_url",
        source_url=final_url,
        original_filename=safe_name,
        mime_type=mime,
        storage_bucket=settings.s3_bucket,
        storage_key=storage_key,
        file_size_bytes=file_size,
        upload_status="uploaded",
        expires_at=datetime.now(UTC) + timedelta(days=plan.retention_days),
    )
    db.add(row)
    await db.commit()

    from app.workers.tasks import ingest_authorized_url_upload_task

    ingest_authorized_url_upload_task.apply_async(
        args=[str(row.id), str(user.id), plan.max_upload_size_mb],
        queue="downloads",
    )
    return {
        "upload_id": str(row.id),
        "status": "uploaded",
        "mime_type": mime,
        "source_url": final_url,
        "file_size_bytes": file_size,
    }


@router.get("/{upload_id}")
async def get_upload(
    upload_id: UUID,
    user: CurrentUserDep,
    db: DbSessionDep,
) -> dict:
    row = (
        await db.execute(
            select(UploadedVideo).where(
                UploadedVideo.id == upload_id, UploadedVideo.user_id == user.id
            )
        )
    ).scalar_one_or_none()
    if row is None:
        raise AppError("NOT_FOUND", "Upload record not found.", status_code=404)
    return {
        "id": str(row.id),
        "original_filename": row.original_filename,
        "mime_type": row.mime_type,
        "file_size_bytes": row.file_size_bytes,
        "duration_sec": float(row.duration_sec) if row.duration_sec is not None else None,
        "width": row.width,
        "height": row.height,
        "fps": float(row.fps) if row.fps is not None else None,
        "video_codec": row.video_codec,
        "audio_codec": row.audio_codec,
        "has_audio": row.has_audio,
        "detected_lang_code": row.detected_lang_code,
        "detected_lang_conf": float(row.detected_lang_conf)
        if row.detected_lang_conf is not None
        else None,
        "upload_status": row.upload_status,
        "error_message": row.error_message,
    }


@router.delete("/{upload_id}", status_code=status.HTTP_204_NO_CONTENT)
async def delete_upload(
    upload_id: UUID,
    user: CurrentUserDep,
    db: DbSessionDep,
) -> None:
    row = (
        await db.execute(
            select(UploadedVideo).where(
                UploadedVideo.id == upload_id, UploadedVideo.user_id == user.id
            )
        )
    ).scalar_one_or_none()
    if row is None:
        raise AppError("NOT_FOUND", "Upload record not found.", status_code=404)
    if row.upload_status == "probing":
        raise AppError(
            "CONFLICT",
            "Cannot delete an upload while metadata probing is in progress.",
            status_code=409,
        )
    validate_storage_key_owner(row.storage_key, str(user.id))
    delete_object(row.storage_key)
    await db.delete(row)
    await db.commit()
