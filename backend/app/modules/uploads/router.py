from datetime import UTC, datetime, timedelta
from uuid import UUID, uuid4

from fastapi import APIRouter, Depends, status
from pydantic import BaseModel, ConfigDict, Field
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.config import get_settings
from app.core.exceptions import AppError
from app.core.rate_limit import rate_limit
from app.core.security import CurrentUser, get_current_user
from app.core.storage import (
    create_presigned_put,
    delete_object,
    head_object,
    read_leading_bytes,
)
from app.db.models import Project, UploadedVideo
from app.db.session import get_db
from app.modules.uploads.magic_bytes import validate_declared_upload, validate_magic_bytes
from app.modules.users.router import get_active_plan_for_user

router = APIRouter(prefix="/uploads", tags=["uploads"])


class UploadInitRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")
    project_id: UUID | None = None
    original_filename: str = Field(min_length=1, max_length=255)
    mime_type: str = Field(min_length=3, max_length=100)
    file_size_bytes: int = Field(gt=0)


@router.post("/init", status_code=status.HTTP_201_CREATED)
async def init_upload(
    body: UploadInitRequest,
    user: CurrentUser = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
    _rl: None = Depends(rate_limit("uploads_init", get_settings().rate_limit_upload_rpm)),
) -> dict:
    _, plan = await get_active_plan_for_user(db, user)
    ext = validate_declared_upload(
        body.original_filename,
        body.mime_type,
        body.file_size_bytes,
        plan.max_upload_size_mb,
    )

    if body.project_id:
        proj = (
            await db.execute(select(Project).where(Project.id == body.project_id, Project.user_id == user.id))
        ).scalar_one_or_none()
        if proj is None:
            raise AppError("NOT_FOUND", "Target project not found.", status_code=404)

    upload_id = uuid4()
    settings = get_settings()
    storage_key = f"uploads/{user.id}/{upload_id}/source{ext}"
    put_url, expires_at = create_presigned_put(storage_key, body.mime_type)

    row = UploadedVideo(
        id=upload_id,
        user_id=user.id,
        project_id=body.project_id,
        source_type="local_upload",
        original_filename=body.original_filename,
        mime_type=body.mime_type,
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
        "required_headers": {"Content-Type": body.mime_type},
        "expires_at": expires_at.isoformat(),
    }


@router.post("/{upload_id}/complete", status_code=status.HTTP_202_ACCEPTED)
async def complete_upload(
    upload_id: UUID,
    user: CurrentUser = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> dict:
    row = (
        await db.execute(
            select(UploadedVideo).where(UploadedVideo.id == upload_id, UploadedVideo.user_id == user.id)
        )
    ).scalar_one_or_none()
    if row is None:
        raise AppError("NOT_FOUND", "Upload record not found.", status_code=404)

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


@router.get("/{upload_id}")
async def get_upload(
    upload_id: UUID,
    user: CurrentUser = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> dict:
    row = (
        await db.execute(
            select(UploadedVideo).where(UploadedVideo.id == upload_id, UploadedVideo.user_id == user.id)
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
        "detected_lang_conf": float(row.detected_lang_conf) if row.detected_lang_conf is not None else None,
        "upload_status": row.upload_status,
        "error_message": row.error_message,
    }


@router.delete("/{upload_id}", status_code=status.HTTP_204_NO_CONTENT)
async def delete_upload(
    upload_id: UUID,
    user: CurrentUser = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> None:
    row = (
        await db.execute(
            select(UploadedVideo).where(UploadedVideo.id == upload_id, UploadedVideo.user_id == user.id)
        )
    ).scalar_one_or_none()
    if row is None:
        raise AppError("NOT_FOUND", "Upload record not found.", status_code=404)
    delete_object(row.storage_key)
    await db.delete(row)
    await db.commit()
