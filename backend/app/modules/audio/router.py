from uuid import UUID, uuid4

from fastapi import APIRouter, Query, status
from pydantic import BaseModel, ConfigDict, Field
from sqlalchemy import select

from app.core.config import get_settings
from app.core.exceptions import AppError, ProviderNotConfiguredError
from app.core.security import CurrentUserDep
from app.core.storage import (
    create_presigned_get,
    delete_object,
    validate_storage_key_owner,
)
from app.db.models import AudioExport, UploadedVideo
from app.db.session import DbSessionDep
from app.modules.users.router import get_active_plan_for_user

router = APIRouter(prefix="/audio-exports", tags=["audio"])


class AudioExportCreate(BaseModel):
    model_config = ConfigDict(extra="forbid")
    uploaded_video_id: UUID
    track_type: str = Field(pattern="^(original|translated|separated_vocals)$")
    target_lang_code: str | None = None
    format: str = Field(pattern="^(mp3|wav|m4a|aac)$")


@router.post("", status_code=status.HTTP_202_ACCEPTED)
async def create_audio_export(
    body: AudioExportCreate,
    user: CurrentUserDep,
    db: DbSessionDep,
) -> dict:
    _, plan = await get_active_plan_for_user(db, user)
    if body.format not in plan.allowed_audio_formats:
        raise AppError(
            "FORBIDDEN", f"Audio format '{body.format}' requires Premium.", status_code=403
        )

    s = get_settings()
    if body.track_type == "separated_vocals" and not s.separation_enabled:
        raise ProviderNotConfiguredError(
            "Vocal separation (Demucs)", "SEPARATION_ENABLED is false."
        )
    if body.track_type == "translated" and (
        s.asr_provider == "none" or s.translation_provider == "none"
    ):
        raise ProviderNotConfiguredError(
            "Translated audio pipeline", "ASR/MT/TTS workers are not configured yet."
        )

    video = (
        await db.execute(
            select(UploadedVideo).where(
                UploadedVideo.id == body.uploaded_video_id, UploadedVideo.user_id == user.id
            )
        )
    ).scalar_one_or_none()
    if video is None:
        raise AppError("NOT_FOUND", "Source video not found.", status_code=404)

    export_id = uuid4()
    storage_key = f"audio_exports/{user.id}/{export_id}/audio.{body.format}"
    row = AudioExport(
        id=export_id,
        user_id=user.id,
        uploaded_video_id=video.id,
        track_type=body.track_type,
        target_lang_code=body.target_lang_code,
        format=body.format,
        storage_bucket=s.s3_bucket,
        storage_key=storage_key,
        status="queued",
    )
    db.add(row)
    await db.commit()

    from app.workers.tasks import audio_extract_task

    audio_extract_task.delay(str(row.id), str(user.id))
    return {
        "export_id": str(row.id),
        "status": "queued",
        "format": row.format,
        "track_type": row.track_type,
    }


@router.get("")
async def list_audio_exports(
    user: CurrentUserDep,
    db: DbSessionDep,
    limit: int = Query(default=20, ge=1, le=100),
) -> dict:
    rows = (
        (
            await db.execute(
                select(AudioExport)
                .where(AudioExport.user_id == user.id)
                .order_by(AudioExport.created_at.desc())
                .limit(limit)
            )
        )
        .scalars()
        .all()
    )
    items: list[dict] = []
    for row in rows:
        download_url = None
        if row.status == "completed":
            validate_storage_key_owner(row.storage_key, str(user.id))
            download_url, _ = create_presigned_get(
                row.storage_key, f"audio_{str(row.id)[:8]}.{row.format}", "attachment"
            )
        items.append(
            {
                "export_id": str(row.id),
                "status": row.status,
                "format": row.format,
                "track_type": row.track_type,
                "download_url": download_url,
                "error_message": row.error_message,
            }
        )
    return {"items": items, "next_cursor": None, "has_more": False}


@router.get("/{export_id}")
async def get_audio_export(
    export_id: UUID,
    user: CurrentUserDep,
    db: DbSessionDep,
) -> dict:
    row = (
        await db.execute(
            select(AudioExport).where(AudioExport.id == export_id, AudioExport.user_id == user.id)
        )
    ).scalar_one_or_none()
    if row is None:
        raise AppError("NOT_FOUND", "Audio export not found.", status_code=404)
    download_url = None
    if row.status == "completed":
        validate_storage_key_owner(row.storage_key, str(user.id))
        download_url, _ = create_presigned_get(row.storage_key, f"audio.{row.format}", "attachment")
    return {
        "export_id": str(row.id),
        "status": row.status,
        "format": row.format,
        "track_type": row.track_type,
        "download_url": download_url,
        "error_message": row.error_message,
    }


@router.delete("/{export_id}", status_code=status.HTTP_204_NO_CONTENT)
async def delete_audio_export(
    export_id: UUID,
    user: CurrentUserDep,
    db: DbSessionDep,
) -> None:
    row = (
        await db.execute(
            select(AudioExport).where(AudioExport.id == export_id, AudioExport.user_id == user.id)
        )
    ).scalar_one_or_none()
    if row is None:
        raise AppError("NOT_FOUND", "Audio export not found.", status_code=404)
    if row.status == "processing":
        raise AppError(
            "CONFLICT", "Cannot delete an audio export while it is processing.", status_code=409
        )
    validate_storage_key_owner(row.storage_key, str(user.id))
    delete_object(row.storage_key)
    await db.delete(row)
    await db.commit()
