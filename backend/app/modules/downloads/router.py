from datetime import UTC, datetime, timedelta
from typing import Annotated
from uuid import UUID, uuid4

from fastapi import APIRouter, Depends, Query, status
from pydantic import BaseModel, ConfigDict, Field
from sqlalchemy import select

from app.core.config import get_settings
from app.core.exceptions import AppError
from app.core.rate_limit import rate_limit
from app.core.security import CurrentUserDep
from app.core.ssrf import safe_head_with_redirects
from app.core.storage import (
    create_presigned_get,
    delete_object,
    sanitize_filename,
    validate_storage_key_owner,
)
from app.db.models import DownloadJob, UploadedVideo
from app.db.session import DbSessionDep
from app.modules.users.router import get_active_plan_for_user

router = APIRouter(prefix="/downloads", tags=["downloads"])

PERMITTED_VIDEO_CONTENT_TYPES = {"video/mp4", "video/webm", "video/quicktime", "video/x-matroska"}


class InspectDownloadRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")
    platform: str = Field(pattern="^(youtube|instagram|facebook|direct_authorized)$")
    source_url: str = Field(min_length=8, max_length=2048)


class StartDownloadRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")
    download_job_id: UUID
    format_id: str = Field(default="direct_source", min_length=1, max_length=64)
    selected_quality: str | None = Field(default="source", max_length=32)


def _serialize_download(job: DownloadJob, signed_url: str | None = None) -> dict:
    return {
        "download_job_id": str(job.id),
        "platform": job.platform,
        "source_url": job.source_url,
        "authorization_mode": job.authorization_mode,
        "title": job.title,
        "selected_format_id": job.selected_format_id,
        "selected_quality": job.selected_quality,
        "file_size_bytes": job.file_size_bytes,
        "mime_type": job.mime_type,
        "status": job.status,
        "progress_percent": float(job.progress_percent),
        "promoted_upload_id": str(job.promoted_upload_id) if job.promoted_upload_id else None,
        "download_url": signed_url,
        "error_code": job.error_code,
        "error_message": job.error_message,
        "created_at": job.created_at.isoformat() if job.created_at else None,
    }


@router.post("/inspect", status_code=status.HTTP_200_OK)
async def inspect_download_url(
    body: InspectDownloadRequest,
    user: CurrentUserDep,
    db: DbSessionDep,
    _rl: Annotated[
        None,
        Depends(rate_limit("downloads_inspect", get_settings().rate_limit_download_inspect_rpm)),
    ],
) -> dict:
    """Strictly authorized media only. Never bypasses DRM or platform protections."""
    s = get_settings()
    if body.platform != "direct_authorized":
        flag_map = {
            "youtube": s.enable_youtube_official_api and bool(s.youtube_api_key),
            "instagram": s.enable_instagram_official_api,
            "facebook": s.enable_facebook_official_api,
        }
        if not flag_map.get(body.platform, False):
            raise AppError(
                code="URL_REJECTED",
                message=(
                    f"{body.platform.title()} official authorized API adapter is not configured. "
                    "LinguaVision AI never bypasses platform download protections or DRM."
                ),
                status_code=422,
            )

    if not s.enable_direct_authorized_url_download:
        raise AppError(
            "PROVIDER_NOT_CONFIGURED",
            "Direct authorized URL downloading is disabled.",
            status_code=503,
        )

    final_url, resp = await safe_head_with_redirects(body.source_url)
    content_type = resp.headers.get("content-type", "").split(";", 1)[0].strip().lower()
    if content_type not in PERMITTED_VIDEO_CONTENT_TYPES:
        raise AppError(
            code="URL_REJECTED",
            message=(
                "URL did not return a permitted direct video media type "
                f"(got '{content_type or 'unknown'}')."
            ),
            status_code=422,
        )

    size_raw = resp.headers.get("content-length")
    file_size = int(size_raw) if size_raw and size_raw.isdigit() else None
    if file_size and file_size > s.max_direct_download_mb * 1024 * 1024:
        raise AppError(
            code="FILE_TOO_LARGE",
            message=f"Remote media exceeds max allowed {s.max_direct_download_mb} MB.",
            status_code=413,
        )

    job = DownloadJob(
        id=uuid4(),
        user_id=user.id,
        platform=body.platform,
        source_url=final_url,
        authorization_mode="direct_permitted",
        title=sanitize_filename(
            final_url.rsplit("/", 1)[-1][:120], fallback="authorized_media.mp4"
        ),
        file_size_bytes=file_size,
        mime_type=content_type,
        status="ready_formats",
    )
    db.add(job)
    await db.commit()

    return {
        "download_job_id": str(job.id),
        "platform": job.platform,
        "authorization_mode": job.authorization_mode,
        "title": job.title,
        "formats": [
            {
                "format_id": "direct_source",
                "quality": "source",
                "container": content_type.split("/", 1)[1],
                "file_size_bytes": file_size,
            }
        ],
    }


@router.post("", status_code=status.HTTP_202_ACCEPTED)
async def start_download(
    body: StartDownloadRequest,
    user: CurrentUserDep,
    db: DbSessionDep,
) -> dict:
    job = (
        await db.execute(
            select(DownloadJob).where(
                DownloadJob.id == body.download_job_id, DownloadJob.user_id == user.id
            )
        )
    ).scalar_one_or_none()
    if job is None:
        raise AppError("NOT_FOUND", "Download job not found.", status_code=404)
    if job.status != "ready_formats":
        raise AppError(
            "CONFLICT",
            f"Download job must be in 'ready_formats' state (got '{job.status}').",
            status_code=409,
        )

    job.selected_format_id = body.format_id
    job.selected_quality = body.selected_quality
    job.status = "queued"
    await db.commit()

    from app.workers.tasks import download_authorized_media_task

    download_authorized_media_task.apply_async(args=[str(job.id), str(user.id)], queue="downloads")
    return _serialize_download(job)


@router.get("")
async def list_downloads(
    user: CurrentUserDep,
    db: DbSessionDep,
    limit: int = Query(default=20, ge=1, le=100),
) -> dict:
    rows = (
        (
            await db.execute(
                select(DownloadJob)
                .where(DownloadJob.user_id == user.id)
                .order_by(DownloadJob.created_at.desc())
                .limit(limit)
            )
        )
        .scalars()
        .all()
    )
    return {"items": [_serialize_download(r) for r in rows], "next_cursor": None, "has_more": False}


@router.get("/{download_id}")
async def get_download(
    download_id: UUID,
    user: CurrentUserDep,
    db: DbSessionDep,
) -> dict:
    job = (
        await db.execute(
            select(DownloadJob).where(DownloadJob.id == download_id, DownloadJob.user_id == user.id)
        )
    ).scalar_one_or_none()
    if job is None:
        raise AppError("NOT_FOUND", "Download job not found.", status_code=404)
    signed_url = None
    if job.status == "completed" and job.storage_key:
        validate_storage_key_owner(job.storage_key, str(user.id))
        signed_url, _ = create_presigned_get(
            job.storage_key, job.title or "media.mp4", "attachment"
        )
    return _serialize_download(job, signed_url)


@router.post("/{download_id}/promote-to-upload", status_code=status.HTTP_201_CREATED)
async def promote_download_to_upload(
    download_id: UUID,
    user: CurrentUserDep,
    db: DbSessionDep,
) -> dict:
    """Link a completed authorized download into uploaded_videos for the translation workflow."""
    job = (
        await db.execute(
            select(DownloadJob).where(DownloadJob.id == download_id, DownloadJob.user_id == user.id)
        )
    ).scalar_one_or_none()
    if job is None:
        raise AppError("NOT_FOUND", "Download job not found.", status_code=404)
    if job.status != "completed" or not job.storage_key or not job.file_size_bytes:
        raise AppError(
            "CONFLICT",
            "Download must be completed before sending to translation workflow.",
            status_code=409,
        )
    if job.promoted_upload_id:
        return {"upload_id": str(job.promoted_upload_id), "status": "already_promoted"}

    _, plan = await get_active_plan_for_user(db, user)
    upload = UploadedVideo(
        id=uuid4(),
        user_id=user.id,
        source_type="authorized_url",
        source_url=job.source_url,
        original_filename=job.title or "authorized_video.mp4",
        mime_type=job.mime_type or "video/mp4",
        storage_bucket=job.storage_bucket or get_settings().s3_bucket,
        storage_key=job.storage_key,
        file_size_bytes=job.file_size_bytes,
        upload_status="probing",
        expires_at=datetime.now(UTC) + timedelta(days=plan.retention_days),
    )
    db.add(upload)
    job.promoted_upload_id = upload.id
    await db.commit()

    from app.workers.tasks import probe_video_task

    probe_video_task.delay(str(upload.id), str(user.id))
    return {"upload_id": str(upload.id), "status": "probing"}


@router.delete("/{download_id}", status_code=status.HTTP_204_NO_CONTENT)
async def delete_download(
    download_id: UUID,
    user: CurrentUserDep,
    db: DbSessionDep,
) -> None:
    job = (
        await db.execute(
            select(DownloadJob).where(DownloadJob.id == download_id, DownloadJob.user_id == user.id)
        )
    ).scalar_one_or_none()
    if job is None:
        raise AppError("NOT_FOUND", "Download job not found.", status_code=404)
    if job.status in ("queued", "downloading"):
        raise AppError(
            "CONFLICT",
            f"Cannot delete a download job while it is '{job.status}'.",
            status_code=409,
        )
    if job.storage_key and not job.promoted_upload_id:
        validate_storage_key_owner(job.storage_key, str(user.id))
        delete_object(job.storage_key)
    await db.delete(job)
    await db.commit()
