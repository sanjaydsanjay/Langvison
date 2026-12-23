from functools import lru_cache
from typing import Literal

from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_file=".env", env_file_encoding="utf-8", extra="ignore")

    app_env: Literal["development", "staging", "production"] = "development"
    app_name: str = "LinguaVision AI"
    api_prefix: str = "/api/v1"
    cors_origins: str = "http://localhost:3000,http://10.0.2.2:8000"

    # Database
    database_url: str = "postgresql+asyncpg://postgres:postgres@localhost:5432/linguavision"
    database_sync_url: str = "postgresql+psycopg://postgres:postgres@localhost:5432/linguavision"

    # Supabase Auth (NEVER expose service_role_key or jwt_secret to Android client)
    supabase_url: str = ""
    supabase_jwt_secret: str = ""
    supabase_jwks_url: str = ""
    supabase_jwt_audience: str = "authenticated"

    # Redis
    redis_url: str = "redis://localhost:6379/0"

    # Object Storage (Private bucket)
    storage_backend: Literal["s3", "supabase"] = "s3"
    s3_endpoint_url: str = "http://localhost:9000"
    s3_region: str = "us-east-1"
    s3_bucket: str = "linguavision-private"
    s3_access_key: str = "minioadmin"
    s3_secret_key: str = "minioadmin"
    signed_put_ttl_sec: int = 900
    signed_get_ttl_sec: int = 3600

    # AI / NLP Providers (explicitly disabled unless configured)
    allow_non_commercial_models: bool = False
    asr_provider: str = "none"
    whisper_model_size: str = "medium"
    align_provider: str = "none"
    translation_provider: str = "none"
    tts_provider: str = "none"
    cloud_tts_provider: str = ""
    cloud_tts_api_key: str = ""
    cloud_tts_region: str = ""
    diarization_enabled: bool = False
    separation_enabled: bool = False
    hf_token: str = ""

    # Social Media Downloader (official APIs / authorized URLs only)
    enable_direct_authorized_url_download: bool = True
    enable_youtube_official_api: bool = False
    youtube_api_key: str = ""
    enable_instagram_official_api: bool = False
    enable_facebook_official_api: bool = False
    max_direct_download_mb: int = 500

    # Rate limits
    rate_limit_default_rpm: int = 120
    rate_limit_upload_rpm: int = 20
    rate_limit_job_rpm: int = 10
    rate_limit_download_inspect_rpm: int = 15

    # Local worker temp directory
    temp_work_dir: str = "/tmp/linguavision"

    @property
    def cors_origin_list(self) -> list[str]:
        return [item.strip() for item in self.cors_origins.split(",") if item.strip()]


@lru_cache(maxsize=1)
def get_settings() -> Settings:
    return Settings()
