from datetime import UTC, datetime
from typing import Annotated
from uuid import UUID, uuid4

from fastapi import APIRouter, Depends, Header, Query, status
from pydantic import BaseModel, ConfigDict, Field
from sqlalchemy import select

from app.core.config import get_settings
from app.core.exceptions import AppError, ProviderNotConfiguredError
from app.core.rate_limit import rate_limit
from app.core.security import CurrentUserDep
from app.core.storage import create_presigned_get, validate_storage_key_owner
from app.db.models import GeneratedVideo, Project, Subtitle, UploadedVideo, VideoJob
from app.db.session import DbSessionDep
from app.modules.users.router import get_active_plan_for_user
from app.modules.video_jobs.planner import JobPlanRequest, build_execution_plan
from app.modules.video_jobs.retry import (
    evaluate_retry_eligibility,
    record_retry_attempt,
)
from app.modules.video_jobs.validation import (
    can_delete_video_job,
    validate_job_language_and_formats,
)
from app.modules.ws.states import to_canonical_job_state

router = APIRouter(prefix="/jobs", tags=["video_jobs"])


class CreateJobRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")
    project_id: UUID | None = None
    uploaded_video_id: UUID
    enable_voice_translation: bool = False
    target_voice_lang: str | None = None
    enable_subtitles: bool = False
    target_subtitle_lang: str | None = None
    subtitle_mode: str = Field(default="soft", pattern="^(none|soft|hardcoded|both)$")
    subtitle_formats: list[str] = Field(default_factory=lambda: ["srt"])
    subtitle_style: dict = Field(default_factory=dict)
    enable_quality_conversion: bool = False
    target_quality: str | None = Field(default=None, pattern="^(360p|480p|720p|1080p|1440p|2160p)$")
    enable_device_optimization: bool = False
    device_preset: str | None = Field(
        default=None, pattern="^(mobile|tablet|laptop|desktop|custom)$"
    )
    target_width: int | None = Field(default=None, ge=240, le=3840)
    target_height: int | None = Field(default=None, ge=240, le=3840)
    fit_mode: str = Field(default="fit", pattern="^(fit|crop)$")
    pipeline_options: dict = Field(default_factory=dict)


def _validate_entitlements_and_flags(body: CreateJobRequest, plan) -> None:
    if not (
        body.enable_voice_translation
        or body.enable_subtitles
        or body.enable_quality_conversion
        or body.enable_device_optimization
    ):
        raise AppError(
            "VALIDATION_ERROR",
            "Enable at least one processing feature "
            "(voice, subtitles, quality, or device optimization).",
        )
    ok_langs, lang_err = validate_job_language_and_formats(
        body.enable_voice_translation,
        body.target_voice_lang,
        body.enable_subtitles,
        body.target_subtitle_lang,
        body.subtitle_formats,
    )
    if not ok_langs:
        raise AppError("VALIDATION_ERROR", lang_err or "Invalid language or subtitle format.")
    if body.enable_quality_conversion and body.target_quality not in plan.allowed_resolutions:
        raise AppError(
            "FORBIDDEN",
            f"Quality '{body.target_quality}' is not allowed on your {plan.display_name} plan.",
            status_code=403,
        )
    if body.enable_device_optimization:
        if body.device_preset not in plan.allowed_device_presets:
            raise AppError(
                "FORBIDDEN",
                (
                    f"Device preset '{body.device_preset}' is not allowed on your "
                    f"{plan.display_name} plan."
                ),
                status_code=403,
            )
        if body.device_preset == "custom":
            if (
                not body.target_width
                or not body.target_height
                or body.target_width % 2 != 0
                or body.target_height % 2 != 0
            ):
                raise AppError(
                    "VALIDATION_ERROR",
                    "Custom dimensions must be even integers between 240 and 3840.",
                )
    if (
        body.enable_subtitles
        and body.subtitle_mode in ("hardcoded", "both")
        and not plan.allow_hardcoded_subs
    ):
        raise AppError(
            "FORBIDDEN",
            "Hardcoded styled subtitles require the Premium plan.",
            status_code=403,
        )


def _assert_ai_providers_configured(enable_voice_translation: bool, enable_subtitles: bool) -> None:
    s = get_settings()
    if (enable_voice_translation or enable_subtitles) and s.asr_provider == "none":
        raise ProviderNotConfiguredError(
            "ASR (Whisper)", "Set ASR_PROVIDER and run worker-ai (Phase 3)."
        )
    if enable_voice_translation:
        if s.translation_provider == "none":
            raise ProviderNotConfiguredError(
                "Translation (IndicTrans2)", "Set TRANSLATION_PROVIDER (Phase 3)."
            )
        if s.tts_provider == "none" and not (s.cloud_tts_provider and s.cloud_tts_api_key):
            raise ProviderNotConfiguredError(
                "TTS (Indic Parler-TTS / Cloud)",
                "Set TTS_PROVIDER or Cloud TTS credentials (Phase 3).",
            )


def _serialize_job(j: VideoJob) -> dict:
    return {
        "job_id": str(j.id),
        "project_id": str(j.project_id) if j.project_id else None,
        "uploaded_video_id": str(j.uploaded_video_id),
        "state": to_canonical_job_state(j.status),
        "status": j.status,
        "queue_name": j.queue_name,
        "progress_percent": float(j.progress_percent),
        "current_stage_message": j.current_stage_message,
        "is_upscale": j.is_upscale,
        "enable_voice_translation": j.enable_voice_translation,
        "enable_subtitles": j.enable_subtitles,
        "enable_quality_conversion": j.enable_quality_conversion,
        "enable_device_optimization": j.enable_device_optimization,
        "target_voice_lang": j.target_voice_lang,
        "target_subtitle_lang": j.target_subtitle_lang,
        "target_quality": j.target_quality,
        "device_preset": j.device_preset,
        "error_code": j.error_code,
        "error_message": j.error_message,
        "ws_path": f"{get_settings().api_prefix}/ws/jobs/{j.id}",
        "created_at": j.created_at.isoformat() if j.created_at else None,
    }


@router.post("/estimate")
async def estimate_job(
    body: CreateJobRequest,
    user: CurrentUserDep,
    db: DbSessionDep,
) -> dict:
    _, plan = await get_active_plan_for_user(db, user)
    _validate_entitlements_and_flags(body, plan)
    video = (
        await db.execute(
            select(UploadedVideo).where(
                UploadedVideo.id == body.uploaded_video_id,
                UploadedVideo.user_id == user.id,
            )
        )
    ).scalar_one_or_none()
    if video is None:
        raise AppError("NOT_FOUND", "Uploaded video not found.", status_code=404)
    plan_res = build_execution_plan(
        JobPlanRequest(
            enable_voice_translation=body.enable_voice_translation,
            enable_subtitles=body.enable_subtitles,
            enable_quality_conversion=body.enable_quality_conversion,
            enable_device_optimization=body.enable_device_optimization,
            target_quality=body.target_quality,
            device_preset=body.device_preset,
            subtitle_mode=body.subtitle_mode,
            source_height=video.height,
            plan_queue_priority=plan.queue_priority,
        )
    )
    return {
        "queue_name": plan_res.queue_name,
        "planned_stages": plan_res.planned_stages,
        "video_stream_action": plan_res.video_stream_action,
        "audio_stream_action": plan_res.audio_stream_action,
        "is_upscale": plan_res.is_upscale,
        "upscale_warning": plan_res.upscale_warning,
    }


@router.post("", status_code=status.HTTP_202_ACCEPTED)
async def create_job(
    body: CreateJobRequest,
    user: CurrentUserDep,
    db: DbSessionDep,
    _rl: Annotated[None, Depends(rate_limit("jobs_create", get_settings().rate_limit_job_rpm))],
    idempotency_key: str | None = Header(default=None, alias="Idempotency-Key"),
) -> dict:
    _, plan = await get_active_plan_for_user(db, user)
    _validate_entitlements_and_flags(body, plan)
    _assert_ai_providers_configured(body.enable_voice_translation, body.enable_subtitles)

    if body.project_id:
        proj = (
            await db.execute(
                select(Project).where(Project.id == body.project_id, Project.user_id == user.id)
            )
        ).scalar_one_or_none()
        if proj is None:
            raise AppError("NOT_FOUND", "Target project not found.", status_code=404)

    if idempotency_key:
        existing = (
            await db.execute(
                select(VideoJob).where(
                    VideoJob.user_id == user.id,
                    VideoJob.idempotency_key == idempotency_key,
                )
            )
        ).scalar_one_or_none()
        if existing:
            return _serialize_job(existing)

    video = (
        await db.execute(
            select(UploadedVideo).where(
                UploadedVideo.id == body.uploaded_video_id,
                UploadedVideo.user_id == user.id,
            )
        )
    ).scalar_one_or_none()
    if video is None:
        raise AppError("NOT_FOUND", "Uploaded video not found.", status_code=404)
    if video.upload_status != "ready":
        raise AppError(
            "CONFLICT",
            "Uploaded video must be in 'ready' state before processing "
            f"(got '{video.upload_status}').",
            status_code=409,
        )

    plan_res = build_execution_plan(
        JobPlanRequest(
            enable_voice_translation=body.enable_voice_translation,
            enable_subtitles=body.enable_subtitles,
            enable_quality_conversion=body.enable_quality_conversion,
            enable_device_optimization=body.enable_device_optimization,
            target_quality=body.target_quality,
            device_preset=body.device_preset,
            subtitle_mode=body.subtitle_mode,
            source_height=video.height,
            plan_queue_priority=plan.queue_priority,
        )
    )

    job = VideoJob(
        id=uuid4(),
        user_id=user.id,
        project_id=body.project_id,
        uploaded_video_id=video.id,
        idempotency_key=idempotency_key,
        enable_voice_translation=body.enable_voice_translation,
        enable_subtitles=body.enable_subtitles,
        enable_quality_conversion=body.enable_quality_conversion,
        enable_device_optimization=body.enable_device_optimization,
        target_voice_lang=body.target_voice_lang if body.enable_voice_translation else None,
        target_subtitle_lang=body.target_subtitle_lang if body.enable_subtitles else None,
        target_quality=body.target_quality if body.enable_quality_conversion else None,
        is_upscale=plan_res.is_upscale,
        device_preset=body.device_preset if body.enable_device_optimization else None,
        target_width=body.target_width if body.device_preset == "custom" else None,
        target_height=body.target_height if body.device_preset == "custom" else None,
        fit_mode=body.fit_mode if body.enable_device_optimization else None,
        subtitle_mode=body.subtitle_mode if body.enable_subtitles else "none",
        subtitle_style_json=body.subtitle_style,
        pipeline_options_json=body.pipeline_options,
        queue_name=plan_res.queue_name,
        priority_level=10 if plan.queue_priority == "priority" else 0,
        status="queued",
        current_stage_message="Queued for processing",
    )
    db.add(job)
    await db.commit()
    await db.refresh(job)

    from app.workers.tasks import run_video_job_task

    task = run_video_job_task.apply_async(args=[str(job.id), str(user.id)], queue=job.queue_name)
    job.celery_task_id = task.id
    await db.commit()

    payload = _serialize_job(job)
    payload["planned_stages"] = plan_res.planned_stages
    payload["upscale_warning"] = plan_res.upscale_warning
    return payload


@router.get("")
async def list_jobs(
    user: CurrentUserDep,
    db: DbSessionDep,
    status_filter: str | None = Query(default=None, alias="status"),
    limit: int = Query(default=20, ge=1, le=100),
) -> dict:
    stmt = (
        select(VideoJob)
        .where(VideoJob.user_id == user.id)
        .order_by(VideoJob.created_at.desc())
        .limit(limit)
    )
    if status_filter:
        stmt = stmt.where(VideoJob.status == status_filter)
    rows = (await db.execute(stmt)).scalars().all()
    return {"items": [_serialize_job(r) for r in rows], "next_cursor": None, "has_more": False}


@router.get("/{job_id}")
async def get_job(
    job_id: UUID,
    user: CurrentUserDep,
    db: DbSessionDep,
) -> dict:
    job = (
        await db.execute(select(VideoJob).where(VideoJob.id == job_id, VideoJob.user_id == user.id))
    ).scalar_one_or_none()
    if job is None:
        raise AppError("NOT_FOUND", "Job not found.", status_code=404)
    return _serialize_job(job)


@router.post("/{job_id}/cancel")
async def cancel_job(
    job_id: UUID,
    user: CurrentUserDep,
    db: DbSessionDep,
) -> dict:
    job = (
        await db.execute(select(VideoJob).where(VideoJob.id == job_id, VideoJob.user_id == user.id))
    ).scalar_one_or_none()
    if job is None:
        raise AppError("NOT_FOUND", "Job not found.", status_code=404)
    if job.status in ("completed", "failed", "cancelled"):
        raise AppError(
            "CONFLICT", f"Job already in terminal state '{job.status}'.", status_code=409
        )
    job.cancel_requested = True
    if job.status == "queued":
        job.status = "cancelled"
        job.completed_at = datetime.now(UTC)
    await db.commit()
    return _serialize_job(job)


@router.post("/{job_id}/retry", status_code=status.HTTP_202_ACCEPTED)
async def retry_job(
    job_id: UUID,
    user: CurrentUserDep,
    db: DbSessionDep,
    _rl: Annotated[None, Depends(rate_limit("jobs_retry", get_settings().rate_limit_job_rpm))],
) -> dict:
    """Retry an eligible failed/cancelled job safely (row-locked to prevent duplicates)."""
    job = (
        await db.execute(
            select(VideoJob)
            .where(VideoJob.id == job_id, VideoJob.user_id == user.id)
            .with_for_update()
        )
    ).scalar_one_or_none()
    if job is None:
        raise AppError("NOT_FOUND", "Job not found.", status_code=404)

    current_opts = dict(job.pipeline_options_json or {})
    retry_count = int(current_opts.get("retry_count", 0))
    allowed, reason = evaluate_retry_eligibility(job.status, retry_count)
    if not allowed:
        raise AppError("CONFLICT", reason or "Job is not eligible for retry.", status_code=409)

    _assert_ai_providers_configured(job.enable_voice_translation, job.enable_subtitles)
    updated_opts, new_count = record_retry_attempt(current_opts, job.error_code, job.error_message)
    job.pipeline_options_json = updated_opts
    job.status = "queued"
    job.progress_percent = 0
    job.current_stage_message = f"Queued (retry {new_count})"
    job.cancel_requested = False
    job.error_code = None
    job.error_message = None
    job.started_at = None
    job.completed_at = None
    await db.commit()
    await db.refresh(job)

    from app.workers.tasks import run_video_job_task

    task = run_video_job_task.apply_async(args=[str(job.id), str(user.id)], queue=job.queue_name)
    job.celery_task_id = task.id
    await db.commit()

    payload = _serialize_job(job)
    payload["retry_count"] = new_count
    return payload


@router.delete("/{job_id}", status_code=status.HTTP_204_NO_CONTENT)
async def delete_job(
    job_id: UUID,
    user: CurrentUserDep,
    db: DbSessionDep,
) -> None:
    """Delete a terminal job record and all owner-validated generated output objects."""
    from app.core.storage import delete_object

    job = (
        await db.execute(
            select(VideoJob)
            .where(VideoJob.id == job_id, VideoJob.user_id == user.id)
            .with_for_update()
        )
    ).scalar_one_or_none()
    if job is None:
        raise AppError("NOT_FOUND", "Job not found.", status_code=404)

    allowed, reason = can_delete_video_job(job.status)
    if not allowed:
        raise AppError("CONFLICT", reason or "Active job cannot be deleted.", status_code=409)

    videos = (
        (
            await db.execute(
                select(GeneratedVideo).where(
                    GeneratedVideo.video_job_id == job.id, GeneratedVideo.user_id == user.id
                )
            )
        )
        .scalars()
        .all()
    )
    subs = (
        (
            await db.execute(
                select(Subtitle).where(Subtitle.video_job_id == job.id, Subtitle.user_id == user.id)
            )
        )
        .scalars()
        .all()
    )
    for out in (*videos, *subs):
        validate_storage_key_owner(out.storage_key, str(user.id))
        delete_object(out.storage_key)
    await db.delete(job)
    await db.commit()


@router.get("/{job_id}/subtitles")
async def list_job_subtitles(
    job_id: UUID,
    user: CurrentUserDep,
    db: DbSessionDep,
    lang_code: str | None = Query(default=None, max_length=16),
    format_filter: str | None = Query(default=None, alias="format", pattern="^(srt|vtt|ass)$"),
) -> dict:
    """Return generated subtitle tracks for a job owned by the authenticated user."""
    job = (
        await db.execute(select(VideoJob).where(VideoJob.id == job_id, VideoJob.user_id == user.id))
    ).scalar_one_or_none()
    if job is None:
        raise AppError("NOT_FOUND", "Job not found.", status_code=404)

    stmt = (
        select(Subtitle)
        .where(Subtitle.video_job_id == job.id, Subtitle.user_id == user.id)
        .order_by(Subtitle.created_at.asc())
    )
    if lang_code:
        stmt = stmt.where(Subtitle.lang_code == lang_code.strip().lower())
    if format_filter:
        stmt = stmt.where(Subtitle.format == format_filter)
    rows = (await db.execute(stmt)).scalars().all()
    items: list[dict] = []
    for row in rows:
        validate_storage_key_owner(row.storage_key, str(user.id))
        filename = f"subtitles_{row.lang_code}_{str(row.id)[:8]}.{row.format}"
        signed_url, expires_at = create_presigned_get(row.storage_key, filename, "attachment")
        items.append(
            {
                "id": str(row.id),
                "video_job_id": str(row.video_job_id),
                "lang_code": row.lang_code,
                "format": row.format,
                "is_original_lang": row.is_original_lang,
                "embed_mode": row.embed_mode,
                "file_size_bytes": row.file_size_bytes,
                "cue_count": row.cue_count,
                "style_config_json": row.style_config_json,
                "download_url": signed_url,
                "expires_at": expires_at.isoformat(),
                "created_at": row.created_at.isoformat() if row.created_at else None,
            }
        )
    return {"items": items, "next_cursor": None, "has_more": False}
