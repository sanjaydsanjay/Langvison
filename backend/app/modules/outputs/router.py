from uuid import UUID

from fastapi import APIRouter, Query
from sqlalchemy import select

from app.core.exceptions import AppError
from app.core.security import CurrentUserDep
from app.core.storage import create_presigned_get, validate_storage_key_owner
from app.db.models import GeneratedVideo, Subtitle
from app.db.session import DbSessionDep

router = APIRouter(prefix="/outputs", tags=["outputs"])


@router.get("/videos")
async def list_output_videos(
    user: CurrentUserDep,
    db: DbSessionDep,
    limit: int = Query(default=20, ge=1, le=100),
) -> dict:
    """List the authenticated user's generated videos with short-lived signed URLs."""
    rows = (
        (
            await db.execute(
                select(GeneratedVideo)
                .where(GeneratedVideo.user_id == user.id)
                .order_by(GeneratedVideo.created_at.desc())
                .limit(limit)
            )
        )
        .scalars()
        .all()
    )
    items: list[dict] = []
    for row in rows:
        validate_storage_key_owner(row.storage_key, str(user.id))
        filename = f"linguavision_{str(row.id)[:8]}.{row.container_format}"
        preview_url, expires_at = create_presigned_get(row.storage_key, filename, "inline")
        download_url, _ = create_presigned_get(row.storage_key, filename, "attachment")
        items.append(
            {
                "id": str(row.id),
                "video_job_id": str(row.video_job_id),
                "container_format": row.container_format,
                "mime_type": row.mime_type,
                "file_size_bytes": row.file_size_bytes,
                "duration_sec": float(row.duration_sec),
                "width": row.width,
                "height": row.height,
                "fps": float(row.fps) if row.fps is not None else None,
                "video_codec": row.video_codec,
                "audio_codec": row.audio_codec,
                "has_soft_subtitles": row.has_soft_subtitles,
                "has_hard_subtitles": row.has_hard_subtitles,
                "video_was_copied": row.video_was_copied,
                "audio_was_copied": row.audio_was_copied,
                "voice_lang_code": row.voice_lang_code,
                "preview_url": preview_url,
                "download_url": download_url,
                "expires_at": expires_at.isoformat(),
                "created_at": row.created_at.isoformat() if row.created_at else None,
            }
        )
    return {"items": items, "next_cursor": None, "has_more": False}


@router.get("/videos/{video_id}/signed-url")
async def get_video_signed_url(
    video_id: UUID,
    user: CurrentUserDep,
    db: DbSessionDep,
    disposition: str = Query(default="attachment", pattern="^(inline|attachment)$"),
) -> dict:
    row = (
        await db.execute(
            select(GeneratedVideo).where(
                GeneratedVideo.id == video_id, GeneratedVideo.user_id == user.id
            )
        )
    ).scalar_one_or_none()
    if row is None:
        raise AppError("NOT_FOUND", "Generated video output not found.", status_code=404)
    validate_storage_key_owner(row.storage_key, str(user.id))
    filename = f"linguavision_{str(row.id)[:8]}.{row.container_format}"
    url, expires_at = create_presigned_get(row.storage_key, filename, disposition)
    return {
        "resource_id": str(row.id),
        "url": url,
        "disposition": disposition,
        "expires_at": expires_at.isoformat(),
    }


@router.get("/subtitles/{subtitle_id}/signed-url")
async def get_subtitle_signed_url(
    subtitle_id: UUID,
    user: CurrentUserDep,
    db: DbSessionDep,
    disposition: str = Query(default="attachment", pattern="^(inline|attachment)$"),
) -> dict:
    row = (
        await db.execute(
            select(Subtitle).where(Subtitle.id == subtitle_id, Subtitle.user_id == user.id)
        )
    ).scalar_one_or_none()
    if row is None:
        raise AppError("NOT_FOUND", "Subtitle output not found.", status_code=404)
    validate_storage_key_owner(row.storage_key, str(user.id))
    filename = f"subtitles_{row.lang_code}_{str(row.id)[:8]}.{row.format}"
    url, expires_at = create_presigned_get(row.storage_key, filename, disposition)
    return {
        "resource_id": str(row.id),
        "url": url,
        "disposition": disposition,
        "expires_at": expires_at.isoformat(),
    }
