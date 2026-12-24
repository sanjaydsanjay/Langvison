from datetime import UTC, datetime, timedelta

from fastapi import APIRouter, Query
from pydantic import BaseModel, ConfigDict, Field
from sqlalchemy import func, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.exceptions import AppError
from app.core.security import CurrentUser, CurrentUserDep
from app.db.models import Language, PlanConfig, Profile, Subscription, UsageRecord
from app.db.session import DbSessionDep

router = APIRouter(tags=["account"])


class ProfileUpdateRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")
    full_name: str | None = Field(default=None, min_length=1, max_length=120)
    preferred_ui_lang: str | None = Field(default=None, max_length=10)
    preferred_target_lang: str | None = Field(default=None, max_length=10)
    onboarding_done: bool | None = None


async def get_active_plan_for_user(
    db: AsyncSession, user: CurrentUser
) -> tuple[Subscription | None, PlanConfig]:
    sub = (
        await db.execute(
            select(Subscription)
            .where(Subscription.user_id == user.id, Subscription.status.in_(("active", "trialing")))
            .limit(1)
        )
    ).scalar_one_or_none()
    plan_code = sub.plan_code if sub else "free"
    plan = (
        await db.execute(select(PlanConfig).where(PlanConfig.plan_code == plan_code))
    ).scalar_one_or_none()
    if plan is None:
        raise AppError(
            "INTERNAL_ERROR",
            f"Missing plan_configs entry for '{plan_code}'.",
            status_code=500,
        )
    return sub, plan


@router.get("/profile")
async def get_profile(
    user: CurrentUserDep,
    db: DbSessionDep,
) -> dict:
    profile = (await db.execute(select(Profile).where(Profile.id == user.id))).scalar_one_or_none()
    if profile is None:
        raise AppError("NOT_FOUND", "Profile not found for authenticated user.", status_code=404)
    sub, plan = await get_active_plan_for_user(db, user)
    return {
        "id": str(profile.id),
        "email": profile.email,
        "full_name": profile.full_name,
        "avatar_url": profile.avatar_url,
        "preferred_ui_lang": profile.preferred_ui_lang,
        "preferred_target_lang": profile.preferred_target_lang,
        "onboarding_done": profile.onboarding_done,
        "account_status": profile.account_status,
        "plan_code": plan.plan_code,
        "subscription_status": sub.status if sub else "active",
    }


@router.patch("/profile")
async def update_profile(
    body: ProfileUpdateRequest,
    user: CurrentUserDep,
    db: DbSessionDep,
) -> dict:
    profile = (await db.execute(select(Profile).where(Profile.id == user.id))).scalar_one_or_none()
    if profile is None:
        raise AppError("NOT_FOUND", "Profile not found.", status_code=404)
    updates = body.model_dump(exclude_none=True)
    if "full_name" in updates:
        cleaned = updates["full_name"].strip()
        if not cleaned:
            raise AppError("VALIDATION_ERROR", "Full name cannot be blank.")
        updates["full_name"] = cleaned
    for field_name, val in updates.items():
        setattr(profile, field_name, val)
    await db.commit()
    await db.refresh(profile)
    return {
        "id": str(profile.id),
        "full_name": profile.full_name,
        "onboarding_done": profile.onboarding_done,
    }


@router.delete("/profile")
async def request_account_deletion(
    user: CurrentUserDep,
    db: DbSessionDep,
) -> dict:
    profile = (await db.execute(select(Profile).where(Profile.id == user.id))).scalar_one_or_none()
    if profile is None:
        raise AppError("NOT_FOUND", "Profile not found.", status_code=404)
    profile.account_status = "pending_deletion"
    await db.commit()
    return {"status": "pending_deletion"}


@router.get("/plans")
async def list_plans(
    _user: CurrentUserDep,
    db: DbSessionDep,
) -> dict:
    rows = (
        (await db.execute(select(PlanConfig).where(PlanConfig.is_active.is_(True)))).scalars().all()
    )
    return {
        "items": [
            {
                "plan_code": r.plan_code,
                "display_name": r.display_name,
                "monthly_job_limit": r.monthly_job_limit,
                "monthly_minutes_limit": float(r.monthly_minutes_limit),
                "max_upload_size_mb": r.max_upload_size_mb,
                "max_video_duration_sec": r.max_video_duration_sec,
                "allowed_resolutions": r.allowed_resolutions,
                "allowed_device_presets": r.allowed_device_presets,
                "allowed_audio_formats": r.allowed_audio_formats,
                "allow_subtitle_styling": r.allow_subtitle_styling,
                "allow_hardcoded_subs": r.allow_hardcoded_subs,
                "allow_vtt_export": r.allow_vtt_export,
                "allow_diarization": r.allow_diarization,
                "allow_vocal_separation": r.allow_vocal_separation,
                "allow_expanded_langs": r.allow_expanded_langs,
                "queue_priority": r.queue_priority,
                "retention_days": r.retention_days,
            }
            for r in rows
        ]
    }


@router.get("/subscriptions/me")
async def get_my_subscription(
    user: CurrentUserDep,
    db: DbSessionDep,
) -> dict:
    sub, plan = await get_active_plan_for_user(db, user)
    now = datetime.now(UTC)
    return {
        "plan_code": plan.plan_code,
        "display_name": plan.display_name,
        "status": sub.status if sub else "active",
        "current_period_start": (sub.current_period_start if sub else now).isoformat(),
        "current_period_end": (
            sub.current_period_end if sub else now + timedelta(days=30)
        ).isoformat(),
        "provider": sub.provider if sub else "admin_config",
    }


@router.get("/usage/summary")
async def get_usage_summary(
    user: CurrentUserDep,
    db: DbSessionDep,
) -> dict:
    sub, plan = await get_active_plan_for_user(db, user)
    now = datetime.now(UTC)
    p_start = (
        sub.current_period_start
        if sub
        else now.replace(day=1, hour=0, minute=0, second=0, microsecond=0)
    )
    p_end = sub.current_period_end if sub else (p_start + timedelta(days=30))

    jobs_used = (
        await db.execute(
            select(func.coalesce(func.sum(UsageRecord.quantity), 0)).where(
                UsageRecord.user_id == user.id,
                UsageRecord.metric_type == "job_count",
                UsageRecord.period_start >= p_start,
                UsageRecord.status.in_(("reserved", "committed")),
            )
        )
    ).scalar_one()

    mins_used = (
        await db.execute(
            select(func.coalesce(func.sum(UsageRecord.quantity), 0)).where(
                UsageRecord.user_id == user.id,
                UsageRecord.metric_type == "processing_minutes",
                UsageRecord.period_start >= p_start,
                UsageRecord.status.in_(("reserved", "committed")),
            )
        )
    ).scalar_one()

    return {
        "plan_code": plan.plan_code,
        "period_start": p_start.isoformat(),
        "period_end": p_end.isoformat(),
        "jobs": {"used": int(jobs_used), "limit": plan.monthly_job_limit},
        "processing_minutes": {
            "used": float(mins_used),
            "limit": float(plan.monthly_minutes_limit),
        },
        "max_upload_size_mb": plan.max_upload_size_mb,
        "allowed_resolutions": plan.allowed_resolutions,
        "allowed_audio_formats": plan.allowed_audio_formats,
        "queue_priority": plan.queue_priority,
    }


@router.get("/languages")
async def list_languages(
    _user: CurrentUserDep,
    db: DbSessionDep,
    capability: str | None = Query(default=None, pattern="^(asr|mt|tts)$"),
) -> dict:
    stmt = select(Language).where(Language.is_enabled.is_(True)).order_by(Language.sort_order)
    if capability == "asr":
        stmt = stmt.where(Language.asr_supported.is_(True))
    elif capability == "mt":
        stmt = stmt.where(Language.mt_supported.is_(True))
    elif capability == "tts":
        stmt = stmt.where(Language.tts_supported.is_(True))
    rows = (await db.execute(stmt)).scalars().all()
    return {
        "items": [
            {
                "code": r.code,
                "bcp47_code": r.bcp47_code,
                "name_english": r.name_english,
                "name_native": r.name_native,
                "script": r.script,
                "is_indic": r.is_indic,
                "asr_supported": r.asr_supported,
                "mt_supported": r.mt_supported,
                "tts_supported": r.tts_supported,
                "font_family": r.font_family,
                "is_premium_only": r.is_premium_only,
            }
            for r in rows
        ]
    }
