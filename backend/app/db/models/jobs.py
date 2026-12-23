from datetime import datetime
from decimal import Decimal
from uuid import UUID, uuid4

from sqlalchemy import (
    BigInteger,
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

VALID_JOB_STATUSES = (
    "'queued','probing','extracting_audio','separating_audio','diarizing',"
    "'transcribing','aligning','preprocessing_nlp','translating',"
    "'synthesizing_tts','syncing_audio','generating_subtitles',"
    "'rendering','uploading_output','completed','failed','cancelled'"
)


class VideoJob(Base, TimestampMixin):
    __tablename__ = "video_jobs"
    __table_args__ = (
        CheckConstraint("job_type IN ('video_pipeline', 'audio_export')", name="ck_vj_type"),
        CheckConstraint(f"status IN ({VALID_JOB_STATUSES})", name="ck_vj_status"),
        CheckConstraint("queue_name IN ('media_cpu', 'ai_gpu', 'priority')", name="ck_vj_queue"),
        CheckConstraint("progress_percent BETWEEN 0 AND 100", name="ck_vj_progress"),
        CheckConstraint(
            "target_quality IS NULL OR target_quality IN "
            "('360p','480p','720p','1080p','1440p','2160p')",
            name="ck_vj_quality",
        ),
        CheckConstraint(
            "device_preset IS NULL OR device_preset IN "
            "('mobile','tablet','laptop','desktop','custom')",
            name="ck_vj_device",
        ),
        CheckConstraint("fit_mode IS NULL OR fit_mode IN ('fit', 'crop')", name="ck_vj_fit"),
        CheckConstraint(
            "subtitle_mode IS NULL OR subtitle_mode IN ('none', 'soft', 'hardcoded', 'both')",
            name="ck_vj_sub_mode",
        ),
        CheckConstraint(
            "job_type = 'audio_export' OR enable_voice_translation OR enable_subtitles "
            "OR enable_quality_conversion OR enable_device_optimization",
            name="ck_at_least_one_feature",
        ),
        Index("idx_video_jobs_user_created", "user_id", "created_at"),
        Index("idx_video_jobs_queue_status", "status", "priority_level", "created_at"),
    )

    id: Mapped[UUID] = mapped_column(PGUUID(as_uuid=True), primary_key=True, default=uuid4)
    user_id: Mapped[UUID] = mapped_column(
        PGUUID(as_uuid=True), ForeignKey("profiles.id", ondelete="CASCADE"), nullable=False
    )
    project_id: Mapped[UUID | None] = mapped_column(
        PGUUID(as_uuid=True), ForeignKey("projects.id", ondelete="SET NULL")
    )
    uploaded_video_id: Mapped[UUID] = mapped_column(
        PGUUID(as_uuid=True), ForeignKey("uploaded_videos.id", ondelete="CASCADE"), nullable=False
    )
    idempotency_key: Mapped[str | None] = mapped_column(Text)
    job_type: Mapped[str] = mapped_column(Text, default="video_pipeline", nullable=False)

    enable_voice_translation: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)
    enable_subtitles: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)
    enable_quality_conversion: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)
    enable_device_optimization: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)

    target_voice_lang: Mapped[str | None] = mapped_column(Text, ForeignKey("languages.code"))
    target_subtitle_lang: Mapped[str | None] = mapped_column(Text, ForeignKey("languages.code"))
    target_quality: Mapped[str | None] = mapped_column(Text)
    is_upscale: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)
    device_preset: Mapped[str | None] = mapped_column(Text)
    target_width: Mapped[int | None] = mapped_column(Integer)
    target_height: Mapped[int | None] = mapped_column(Integer)
    fit_mode: Mapped[str | None] = mapped_column(Text)
    subtitle_mode: Mapped[str | None] = mapped_column(Text)
    subtitle_style_json: Mapped[dict] = mapped_column(JSONB, default=dict, nullable=False)
    pipeline_options_json: Mapped[dict] = mapped_column(JSONB, default=dict, nullable=False)

    queue_name: Mapped[str] = mapped_column(Text, default="media_cpu", nullable=False)
    priority_level: Mapped[int] = mapped_column(Integer, default=0, nullable=False)
    celery_task_id: Mapped[str | None] = mapped_column(Text)
    status: Mapped[str] = mapped_column(Text, default="queued", nullable=False)
    progress_percent: Mapped[Decimal] = mapped_column(Numeric(5, 2), default=0, nullable=False)
    current_stage_message: Mapped[str | None] = mapped_column(Text)
    cancel_requested: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)
    error_code: Mapped[str | None] = mapped_column(Text)
    error_message: Mapped[str | None] = mapped_column(Text)
    started_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    completed_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))


class TranslationJob(Base, TimestampMixin):
    __tablename__ = "translation_jobs"
    __table_args__ = (
        CheckConstraint("purpose IN ('voice_dub', 'subtitle', 'shared_asr')", name="ck_tj_purpose"),
        CheckConstraint(
            "status IN ('pending', 'running', 'completed', 'failed', 'cancelled')",
            name="ck_tj_status",
        ),
        Index("idx_translation_jobs_video_job", "video_job_id"),
    )

    id: Mapped[UUID] = mapped_column(PGUUID(as_uuid=True), primary_key=True, default=uuid4)
    user_id: Mapped[UUID] = mapped_column(
        PGUUID(as_uuid=True), ForeignKey("profiles.id", ondelete="CASCADE"), nullable=False
    )
    video_job_id: Mapped[UUID] = mapped_column(
        PGUUID(as_uuid=True), ForeignKey("video_jobs.id", ondelete="CASCADE"), nullable=False
    )
    purpose: Mapped[str] = mapped_column(Text, nullable=False)
    source_lang_code: Mapped[str | None] = mapped_column(Text, ForeignKey("languages.code"))
    target_lang_code: Mapped[str | None] = mapped_column(Text, ForeignKey("languages.code"))
    asr_provider: Mapped[str | None] = mapped_column(Text)
    alignment_provider: Mapped[str | None] = mapped_column(Text)
    alignment_mode: Mapped[str | None] = mapped_column(Text)
    translation_provider: Mapped[str | None] = mapped_column(Text)
    tts_provider: Mapped[str | None] = mapped_column(Text)
    diarization_enabled: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)
    separation_enabled: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)
    speaker_count: Mapped[int | None] = mapped_column(Integer)
    segment_count: Mapped[int | None] = mapped_column(Integer)
    avg_sync_drift_ms: Mapped[int | None] = mapped_column(Integer)
    warnings_json: Mapped[list] = mapped_column(JSONB, default=list, nullable=False)
    status: Mapped[str] = mapped_column(Text, default="pending", nullable=False)
    error_code: Mapped[str | None] = mapped_column(Text)
    error_message: Mapped[str | None] = mapped_column(Text)
    processing_time_ms: Mapped[int | None] = mapped_column(Integer)


class Subtitle(Base):
    __tablename__ = "subtitles"
    __table_args__ = (
        CheckConstraint("format IN ('srt', 'vtt', 'ass')", name="ck_sub_fmt"),
        CheckConstraint("embed_mode IN ('export_only', 'soft', 'hardcoded')", name="ck_sub_embed"),
        Index("idx_subtitles_video_job", "video_job_id"),
    )

    id: Mapped[UUID] = mapped_column(PGUUID(as_uuid=True), primary_key=True, default=uuid4)
    user_id: Mapped[UUID] = mapped_column(
        PGUUID(as_uuid=True), ForeignKey("profiles.id", ondelete="CASCADE"), nullable=False
    )
    video_job_id: Mapped[UUID] = mapped_column(
        PGUUID(as_uuid=True), ForeignKey("video_jobs.id", ondelete="CASCADE"), nullable=False
    )
    lang_code: Mapped[str] = mapped_column(Text, ForeignKey("languages.code"), nullable=False)
    format: Mapped[str] = mapped_column(Text, nullable=False)
    is_original_lang: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)
    embed_mode: Mapped[str] = mapped_column(Text, nullable=False)
    storage_bucket: Mapped[str] = mapped_column(Text, nullable=False)
    storage_key: Mapped[str] = mapped_column(Text, unique=True, nullable=False)
    file_size_bytes: Mapped[int] = mapped_column(BigInteger, nullable=False)
    cue_count: Mapped[int] = mapped_column(Integer, nullable=False)
    style_config_json: Mapped[dict] = mapped_column(JSONB, default=dict, nullable=False)
    expires_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.now(), nullable=False
    )


class GeneratedVideo(Base):
    __tablename__ = "generated_videos"
    __table_args__ = (
        CheckConstraint("container_format IN ('mp4', 'mkv', 'webm')", name="ck_gv_container"),
        CheckConstraint("file_size_bytes > 0", name="ck_gv_size_pos"),
        Index("idx_generated_videos_job", "video_job_id"),
        Index("idx_generated_videos_user_created", "user_id", "created_at"),
    )

    id: Mapped[UUID] = mapped_column(PGUUID(as_uuid=True), primary_key=True, default=uuid4)
    user_id: Mapped[UUID] = mapped_column(
        PGUUID(as_uuid=True), ForeignKey("profiles.id", ondelete="CASCADE"), nullable=False
    )
    video_job_id: Mapped[UUID] = mapped_column(
        PGUUID(as_uuid=True), ForeignKey("video_jobs.id", ondelete="CASCADE"), nullable=False
    )
    storage_bucket: Mapped[str] = mapped_column(Text, nullable=False)
    storage_key: Mapped[str] = mapped_column(Text, unique=True, nullable=False)
    container_format: Mapped[str] = mapped_column(Text, nullable=False)
    mime_type: Mapped[str] = mapped_column(Text, nullable=False)
    file_size_bytes: Mapped[int] = mapped_column(BigInteger, nullable=False)
    duration_sec: Mapped[Decimal] = mapped_column(Numeric(10, 3), nullable=False)
    width: Mapped[int] = mapped_column(Integer, nullable=False)
    height: Mapped[int] = mapped_column(Integer, nullable=False)
    fps: Mapped[Decimal | None] = mapped_column(Numeric(8, 3))
    video_codec: Mapped[str] = mapped_column(Text, nullable=False)
    audio_codec: Mapped[str | None] = mapped_column(Text)
    has_soft_subtitles: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)
    has_hard_subtitles: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)
    video_was_copied: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)
    audio_was_copied: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)
    voice_lang_code: Mapped[str | None] = mapped_column(Text, ForeignKey("languages.code"))
    thumbnail_key: Mapped[str | None] = mapped_column(Text)
    sha256_hex: Mapped[str | None] = mapped_column(Text)
    expires_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.now(), nullable=False
    )
