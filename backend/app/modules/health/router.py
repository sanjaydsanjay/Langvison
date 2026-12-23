import shutil

from fastapi import APIRouter, Depends
from sqlalchemy import text
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.config import get_settings
from app.core.rate_limit import get_redis
from app.core.security import CurrentUser, get_current_user
from app.db.session import get_db

router = APIRouter(tags=["health"])


@router.get("/health/live")
async def health_live() -> dict:
    return {"status": "ok"}


@router.get("/health/ready")
async def health_ready(db: AsyncSession = Depends(get_db)) -> dict:
    checks: dict[str, str] = {}
    try:
        await db.execute(text("SELECT 1"))
        checks["database"] = "ok"
    except Exception as exc:
        checks["database"] = f"error: {type(exc).__name__}"

    try:
        pong = await get_redis().ping()
        checks["redis"] = "ok" if pong else "error"
    except Exception as exc:
        checks["redis"] = f"error: {type(exc).__name__}"

    checks["ffmpeg"] = "ok" if shutil.which("ffmpeg") else "missing"
    checks["ffprobe"] = "ok" if shutil.which("ffprobe") else "missing"

    overall = "ok" if all(v == "ok" for v in checks.values()) else "degraded"
    return {"status": overall, "checks": checks}


@router.get("/capabilities")
async def get_capabilities(_user: CurrentUser = Depends(get_current_user)) -> dict:
    """Honest report of configured AI & official social API providers."""
    s = get_settings()
    return {
        "asr": {
            "configured": s.asr_provider != "none",
            "provider": s.asr_provider,
            "model": s.whisper_model_size if s.asr_provider != "none" else None,
        },
        "alignment": {
            "configured": s.align_provider != "none",
            "provider": s.align_provider,
            "note": "Kannada requires explicit wav2vec2 align_model_id in languages table.",
        },
        "translation": {
            "configured": s.translation_provider != "none",
            "provider": s.translation_provider,
            "allow_non_commercial_models": s.allow_non_commercial_models,
        },
        "tts": {
            "configured": s.tts_provider != "none" or bool(s.cloud_tts_provider and s.cloud_tts_api_key),
            "provider": s.tts_provider if s.tts_provider != "none" else (s.cloud_tts_provider or "none"),
        },
        "diarization": {
            "configured": s.diarization_enabled and bool(s.hf_token),
            "reason": None if (s.diarization_enabled and s.hf_token) else "Enable DIARIZATION_ENABLED and set HF_TOKEN.",
        },
        "separation": {
            "configured": s.separation_enabled,
            "reason": None if s.separation_enabled else "SEPARATION_ENABLED is false (review Demucs weight terms before enabling).",
        },
        "social_official_apis": {
            "youtube": s.enable_youtube_official_api and bool(s.youtube_api_key),
            "instagram": s.enable_instagram_official_api,
            "facebook": s.enable_facebook_official_api,
            "direct_authorized": s.enable_direct_authorized_url_download,
        },
    }
