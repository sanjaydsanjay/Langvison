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
)
from sqlalchemy.dialects.postgresql import JSONB
from sqlalchemy.dialects.postgresql import UUID as PGUUID
from sqlalchemy.orm import Mapped, mapped_column

from app.db.base import Base, TimestampMixin


class Language(Base):
    __tablename__ = "languages"
    __table_args__ = (Index("idx_languages_enabled", "is_enabled", "sort_order"),)

    code: Mapped[str] = mapped_column(Text, primary_key=True)
    bcp47_code: Mapped[str] = mapped_column(Text, unique=True, nullable=False)
    name_english: Mapped[str] = mapped_column(Text, nullable=False)
    name_native: Mapped[str] = mapped_column(Text, nullable=False)
    script: Mapped[str] = mapped_column(Text, nullable=False)
    is_indic: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)
    asr_supported: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)
    mt_supported: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)
    tts_supported: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)
    align_model_id: Mapped[str | None] = mapped_column(Text)
    font_family: Mapped[str] = mapped_column(Text, default="Noto Sans", nullable=False)
    is_premium_only: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)
    is_enabled: Mapped[bool] = mapped_column(Boolean, default=True, nullable=False)
    sort_order: Mapped[int] = mapped_column(Integer, default=100, nullable=False)


class Project(Base, TimestampMixin):
    __tablename__ = "projects"
    __table_args__ = (
        CheckConstraint("char_length(title) BETWEEN 1 AND 160", name="ck_project_title_len"),
        Index("idx_projects_user_created", "user_id", "created_at"),
    )

    id: Mapped[UUID] = mapped_column(PGUUID(as_uuid=True), primary_key=True, default=uuid4)
    user_id: Mapped[UUID] = mapped_column(
        PGUUID(as_uuid=True), ForeignKey("profiles.id", ondelete="CASCADE"), nullable=False
    )
    title: Mapped[str] = mapped_column(Text, nullable=False)
    description: Mapped[str | None] = mapped_column(Text)
    thumbnail_key: Mapped[str | None] = mapped_column(Text)
    is_archived: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)


class UploadedVideo(Base, TimestampMixin):
    __tablename__ = "uploaded_videos"
    __table_args__ = (
        CheckConstraint("source_type IN ('local_upload', 'authorized_url')", name="ck_uv_src_type"),
        CheckConstraint("file_size_bytes > 0", name="ck_uv_size_pos"),
        CheckConstraint(
            "upload_status IN "
            "('pending_upload', 'uploaded', 'probing', 'ready', 'failed', 'deleted')",
            name="ck_uv_status",
        ),
        Index("idx_uploaded_videos_user_created", "user_id", "created_at"),
        Index("idx_uploaded_videos_project", "project_id"),
        Index("idx_uploaded_videos_status", "upload_status"),
    )

    id: Mapped[UUID] = mapped_column(PGUUID(as_uuid=True), primary_key=True, default=uuid4)
    user_id: Mapped[UUID] = mapped_column(
        PGUUID(as_uuid=True), ForeignKey("profiles.id", ondelete="CASCADE"), nullable=False
    )
    project_id: Mapped[UUID | None] = mapped_column(
        PGUUID(as_uuid=True), ForeignKey("projects.id", ondelete="SET NULL")
    )
    source_type: Mapped[str] = mapped_column(Text, nullable=False)
    source_url: Mapped[str | None] = mapped_column(Text)
    original_filename: Mapped[str] = mapped_column(Text, nullable=False)
    mime_type: Mapped[str] = mapped_column(Text, nullable=False)
    storage_bucket: Mapped[str] = mapped_column(Text, nullable=False)
    storage_key: Mapped[str] = mapped_column(Text, unique=True, nullable=False)
    file_size_bytes: Mapped[int] = mapped_column(BigInteger, nullable=False)
    sha256_hex: Mapped[str | None] = mapped_column(Text)
    duration_sec: Mapped[Decimal | None] = mapped_column(Numeric(10, 3))
    width: Mapped[int | None] = mapped_column(Integer)
    height: Mapped[int | None] = mapped_column(Integer)
    fps: Mapped[Decimal | None] = mapped_column(Numeric(8, 3))
    video_codec: Mapped[str | None] = mapped_column(Text)
    audio_codec: Mapped[str | None] = mapped_column(Text)
    has_audio: Mapped[bool | None] = mapped_column(Boolean)
    rotation_deg: Mapped[int] = mapped_column(Integer, default=0, nullable=False)
    bitrate_bps: Mapped[int | None] = mapped_column(BigInteger)
    detected_lang_code: Mapped[str | None] = mapped_column(Text, ForeignKey("languages.code"))
    detected_lang_conf: Mapped[Decimal | None] = mapped_column(Numeric(4, 3))
    upload_status: Mapped[str] = mapped_column(Text, default="pending_upload", nullable=False)
    error_message: Mapped[str | None] = mapped_column(Text)
    metadata_json: Mapped[dict] = mapped_column(JSONB, default=dict, nullable=False)
    expires_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
