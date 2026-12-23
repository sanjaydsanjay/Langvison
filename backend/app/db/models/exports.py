from datetime import datetime
from decimal import Decimal
from uuid import UUID, uuid4

from sqlalchemy import (
    BigInteger,
    CheckConstraint,
    DateTime,
    ForeignKey,
    Index,
    Integer,
    Numeric,
    Text,
    func,
)
from sqlalchemy.dialects.postgresql import UUID as PGUUID
from sqlalchemy.orm import Mapped, mapped_column

from app.db.base import Base, TimestampMixin


class AudioExport(Base):
    __tablename__ = "audio_exports"
    __table_args__ = (
        CheckConstraint(
            "track_type IN ('original', 'translated', 'separated_vocals')",
            name="ck_ae_track_type",
        ),
        CheckConstraint("format IN ('mp3', 'wav', 'm4a', 'aac')", name="ck_ae_format"),
        CheckConstraint(
            "status IN ('queued', 'processing', 'completed', 'failed')",
            name="ck_ae_status",
        ),
        Index("idx_audio_exports_user_created", "user_id", "created_at"),
    )

    id: Mapped[UUID] = mapped_column(PGUUID(as_uuid=True), primary_key=True, default=uuid4)
    user_id: Mapped[UUID] = mapped_column(
        PGUUID(as_uuid=True), ForeignKey("profiles.id", ondelete="CASCADE"), nullable=False
    )
    uploaded_video_id: Mapped[UUID] = mapped_column(
        PGUUID(as_uuid=True), ForeignKey("uploaded_videos.id", ondelete="CASCADE"), nullable=False
    )
    video_job_id: Mapped[UUID | None] = mapped_column(
        PGUUID(as_uuid=True), ForeignKey("video_jobs.id", ondelete="SET NULL")
    )
    track_type: Mapped[str] = mapped_column(Text, nullable=False)
    target_lang_code: Mapped[str | None] = mapped_column(Text, ForeignKey("languages.code"))
    format: Mapped[str] = mapped_column(Text, nullable=False)
    sample_rate_hz: Mapped[int] = mapped_column(Integer, default=44100, nullable=False)
    bitrate_kbps: Mapped[int | None] = mapped_column(Integer)
    duration_sec: Mapped[Decimal] = mapped_column(Numeric(10, 3), default=0, nullable=False)
    storage_bucket: Mapped[str] = mapped_column(Text, nullable=False)
    storage_key: Mapped[str] = mapped_column(Text, unique=True, nullable=False)
    file_size_bytes: Mapped[int] = mapped_column(BigInteger, default=1, nullable=False)
    status: Mapped[str] = mapped_column(Text, default="queued", nullable=False)
    error_message: Mapped[str | None] = mapped_column(Text)
    expires_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.now(), nullable=False
    )


class DownloadJob(Base, TimestampMixin):
    __tablename__ = "download_jobs"
    __table_args__ = (
        CheckConstraint(
            "platform IN ('youtube', 'instagram', 'facebook', 'direct_authorized')",
            name="ck_dj_platform",
        ),
        CheckConstraint(
            "authorization_mode IN ('official_api', 'creator_oauth', 'direct_permitted')",
            name="ck_dj_auth_mode",
        ),
        CheckConstraint(
            "status IN ('validating','ready_formats','queued','downloading',"
            "'completed','rejected','failed','cancelled')",
            name="ck_dj_status",
        ),
        Index("idx_download_jobs_user_created", "user_id", "created_at"),
    )

    id: Mapped[UUID] = mapped_column(PGUUID(as_uuid=True), primary_key=True, default=uuid4)
    user_id: Mapped[UUID] = mapped_column(
        PGUUID(as_uuid=True), ForeignKey("profiles.id", ondelete="CASCADE"), nullable=False
    )
    platform: Mapped[str] = mapped_column(Text, nullable=False)
    source_url: Mapped[str] = mapped_column(Text, nullable=False)
    authorization_mode: Mapped[str] = mapped_column(Text, nullable=False)
    selected_format_id: Mapped[str | None] = mapped_column(Text)
    selected_quality: Mapped[str | None] = mapped_column(Text)
    title: Mapped[str | None] = mapped_column(Text)
    storage_bucket: Mapped[str | None] = mapped_column(Text)
    storage_key: Mapped[str | None] = mapped_column(Text, unique=True)
    file_size_bytes: Mapped[int | None] = mapped_column(BigInteger)
    mime_type: Mapped[str | None] = mapped_column(Text)
    promoted_upload_id: Mapped[UUID | None] = mapped_column(
        PGUUID(as_uuid=True), ForeignKey("uploaded_videos.id", ondelete="SET NULL")
    )
    status: Mapped[str] = mapped_column(Text, default="queued", nullable=False)
    progress_percent: Mapped[Decimal] = mapped_column(Numeric(5, 2), default=0, nullable=False)
    error_code: Mapped[str | None] = mapped_column(Text)
    error_message: Mapped[str | None] = mapped_column(Text)
    expires_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))


class UsageRecord(Base):
    __tablename__ = "usage_records"
    __table_args__ = (
        CheckConstraint(
            "metric_type IN ('job_count','processing_minutes','asr_minutes',"
            "'tts_characters','storage_bytes','download_bytes')",
            name="ck_ur_metric",
        ),
        CheckConstraint("status IN ('reserved', 'committed', 'released')", name="ck_ur_status"),
        CheckConstraint("quantity >= 0", name="ck_ur_qty_nonneg"),
        Index("idx_usage_records_user_period", "user_id", "period_start", "metric_type", "status"),
    )

    id: Mapped[UUID] = mapped_column(PGUUID(as_uuid=True), primary_key=True, default=uuid4)
    user_id: Mapped[UUID] = mapped_column(
        PGUUID(as_uuid=True), ForeignKey("profiles.id", ondelete="CASCADE"), nullable=False
    )
    video_job_id: Mapped[UUID | None] = mapped_column(
        PGUUID(as_uuid=True), ForeignKey("video_jobs.id", ondelete="SET NULL")
    )
    audio_export_id: Mapped[UUID | None] = mapped_column(
        PGUUID(as_uuid=True), ForeignKey("audio_exports.id", ondelete="SET NULL")
    )
    download_job_id: Mapped[UUID | None] = mapped_column(
        PGUUID(as_uuid=True), ForeignKey("download_jobs.id", ondelete="SET NULL")
    )
    metric_type: Mapped[str] = mapped_column(Text, nullable=False)
    quantity: Mapped[Decimal] = mapped_column(Numeric(14, 4), nullable=False)
    unit: Mapped[str] = mapped_column(Text, nullable=False)
    period_start: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False)
    period_end: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False)
    status: Mapped[str] = mapped_column(Text, default="committed", nullable=False)
    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.now(), nullable=False
    )
