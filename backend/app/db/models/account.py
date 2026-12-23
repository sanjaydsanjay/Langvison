from datetime import datetime
from decimal import Decimal
from uuid import UUID, uuid4

from sqlalchemy import (
    Boolean,
    CheckConstraint,
    DateTime,
    ForeignKey,
    Index,
    Integer,
    Numeric,
    Text,
    func,
)
from sqlalchemy.dialects.postgresql import JSONB
from sqlalchemy.dialects.postgresql import UUID as PGUUID
from sqlalchemy.orm import Mapped, mapped_column

from app.db.base import Base, TimestampMixin


class PlanConfig(Base):
    __tablename__ = "plan_configs"
    __table_args__ = (
        CheckConstraint("plan_code IN ('free', 'premium')", name="ck_plan_code"),
        CheckConstraint("monthly_job_limit > 0", name="ck_plan_job_limit"),
        CheckConstraint("monthly_minutes_limit > 0", name="ck_plan_min_limit"),
        CheckConstraint("queue_priority IN ('standard', 'priority')", name="ck_plan_priority"),
    )

    plan_code: Mapped[str] = mapped_column(Text, primary_key=True)
    display_name: Mapped[str] = mapped_column(Text, nullable=False)
    monthly_job_limit: Mapped[int] = mapped_column(Integer, nullable=False)
    monthly_minutes_limit: Mapped[Decimal] = mapped_column(Numeric(10, 2), nullable=False)
    max_upload_size_mb: Mapped[int] = mapped_column(Integer, nullable=False)
    max_video_duration_sec: Mapped[int] = mapped_column(Integer, nullable=False)
    allowed_resolutions: Mapped[list] = mapped_column(JSONB, nullable=False)
    allowed_device_presets: Mapped[list] = mapped_column(JSONB, nullable=False)
    allowed_audio_formats: Mapped[list] = mapped_column(JSONB, nullable=False)
    allow_subtitle_styling: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)
    allow_hardcoded_subs: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)
    allow_vtt_export: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)
    allow_diarization: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)
    allow_vocal_separation: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)
    allow_expanded_langs: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)
    queue_priority: Mapped[str] = mapped_column(Text, nullable=False)
    retention_days: Mapped[int] = mapped_column(Integer, nullable=False)
    watermark_enabled: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)
    is_active: Mapped[bool] = mapped_column(Boolean, default=True, nullable=False)
    updated_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.now(), onupdate=func.now(), nullable=False
    )


class Profile(Base, TimestampMixin):
    __tablename__ = "profiles"
    __table_args__ = (
        CheckConstraint(
            "account_status IN ('active', 'suspended', 'pending_deletion')",
            name="ck_profile_status",
        ),
        Index("idx_profiles_status", "account_status"),
    )

    id: Mapped[UUID] = mapped_column(PGUUID(as_uuid=True), primary_key=True)
    email: Mapped[str] = mapped_column(Text, unique=True, nullable=False)
    full_name: Mapped[str] = mapped_column(Text, nullable=False)
    avatar_url: Mapped[str | None] = mapped_column(Text)
    preferred_ui_lang: Mapped[str] = mapped_column(Text, default="en", nullable=False)
    preferred_target_lang: Mapped[str | None] = mapped_column(Text)
    onboarding_done: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)
    account_status: Mapped[str] = mapped_column(Text, default="active", nullable=False)


class Subscription(Base, TimestampMixin):
    __tablename__ = "subscriptions"
    __table_args__ = (
        CheckConstraint(
            "status IN ('active', 'trialing', 'past_due', 'cancelled', 'expired')",
            name="ck_sub_status",
        ),
        CheckConstraint(
            "provider IN ('admin_config', 'google_play')",
            name="ck_sub_provider",
        ),
        Index("idx_subscriptions_user_status", "user_id", "status"),
    )

    id: Mapped[UUID] = mapped_column(PGUUID(as_uuid=True), primary_key=True, default=uuid4)
    user_id: Mapped[UUID] = mapped_column(
        PGUUID(as_uuid=True), ForeignKey("profiles.id", ondelete="CASCADE"), nullable=False
    )
    plan_code: Mapped[str] = mapped_column(
        Text, ForeignKey("plan_configs.plan_code"), default="free", nullable=False
    )
    status: Mapped[str] = mapped_column(Text, default="active", nullable=False)
    current_period_start: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.now(), nullable=False
    )
    current_period_end: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False)
    provider: Mapped[str] = mapped_column(Text, default="admin_config", nullable=False)
    external_subscription_id: Mapped[str | None] = mapped_column(Text)
    auto_renew: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)
