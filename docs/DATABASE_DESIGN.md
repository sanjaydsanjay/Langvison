# LinguaVision AI — Database Design

**Document Version:** 1.0.0  
**Last Updated:** 2026-12-23  
**Engine:** PostgreSQL 16 (Supabase PostgreSQL in staging/production; `postgres:16-alpine` locally)  
**Migrations:** Alembic (`backend/alembic/versions/`)  
**Media Storage Policy:** **Zero binary media blobs inside PostgreSQL.** Only private object storage keys (`bucket` + `object_key`) and metadata are stored.

---

## 1. Table Summary (12 Required Core Tables + 1 Config Table)

| # | Table | Purpose | RLS Owner Rule |
| :- | :--- | :--- | :--- |
| 1 | `profiles` | App user profile synced 1:1 with `auth.users(id)` | `auth.uid() = id` |
| 2 | `subscriptions` | User's current/historical plan tier, period, status, billing ref | `auth.uid() = user_id` |
| 3 | `projects` | Logical workspace grouping uploads, jobs, and outputs | `auth.uid() = user_id` |
| 4 | `uploaded_videos` | Source video metadata (local upload or ingested authorized URL) | `auth.uid() = user_id` |
| 5 | `video_jobs` | Master conditional workflow job orchestrating selected features | `auth.uid() = user_id` |
| 6 | `translation_jobs` | ASR / alignment / MT / TTS execution details linked to a `video_job` | `auth.uid() = user_id` |
| 7 | `languages` | Master catalog of languages & capability flags (ASR/MT/TTS/align/tier) | Public read (`authenticated`), admin write |
| 8 | `subtitles` | Generated/translated subtitle tracks (`SRT`, `VTT`, `ASS`) & styling JSON | `auth.uid() = user_id` |
| 9 | `generated_videos` | Final rendered MP4/MKV output artifacts & FFprobe specs | `auth.uid() = user_id` |
| 10 | `audio_exports` | Extracted/translated/separated audio artifacts (`MP3`, `WAV`, `M4A`, `AAC`) | `auth.uid() = user_id` |
| 11 | `download_jobs` | Social media / authorized URL download requests & fetched formats | `auth.uid() = user_id` |
| 12 | `usage_records` | Auditable consumption ledger (minutes, jobs, bytes) per user & period | `auth.uid() = user_id` |
| 13* | `plan_configs` *(supporting config table)* | Backend-configurable Free/Premium quotas, allowed resolutions, sizes, priorities | Public read (`authenticated`), service-role write |

---

## 2. Entity-Relationship (ER) Diagram

```mermaid
erDiagram
    plan_configs ||--o{ subscriptions : defines
    profiles ||--o{ subscriptions : holds
    profiles ||--o{ projects : owns
    profiles ||--o{ uploaded_videos : owns
    profiles ||--o{ video_jobs : submits
    profiles ||--o{ translation_jobs : owns
    profiles ||--o{ subtitles : owns
    profiles ||--o{ generated_videos : owns
    profiles ||--o{ audio_exports : owns
    profiles ||--o{ download_jobs : requests
    profiles ||--o{ usage_records : records

    projects ||--o{ uploaded_videos : organizes
    projects ||--o{ video_jobs : groups

    uploaded_videos ||--o{ video_jobs : feeds
    uploaded_videos ||--o{ audio_exports : sources
    download_jobs ||--o| uploaded_videos : promotes_to

    languages ||--o{ uploaded_videos : detected_as
    languages ||--o{ translation_jobs : source_lang
    languages ||--o{ translation_jobs : target_lang
    languages ||--o{ subtitles : lang_code

    video_jobs ||--o{ translation_jobs : executes
    video_jobs ||--o{ subtitles : produces
    video_jobs ||--o{ generated_videos : outputs
    video_jobs ||--o{ audio_exports : outputs
    video_jobs ||--o{ usage_records : consumes
```

---

## 3. Detailed DDL Specification

### 3.0 Supporting Config Table: `plan_configs`
Backend-configurable limits so **zero quotas or pricing claims are hardcoded**.
```sql
CREATE TABLE plan_configs (
    plan_code               TEXT PRIMARY KEY CHECK (plan_code IN ('free', 'premium')),
    display_name            TEXT NOT NULL,
    monthly_job_limit       INTEGER NOT NULL CHECK (monthly_job_limit > 0),
    monthly_minutes_limit   NUMERIC(10,2) NOT NULL CHECK (monthly_minutes_limit > 0),
    max_upload_size_mb      INTEGER NOT NULL CHECK (max_upload_size_mb > 0),
    max_video_duration_sec  INTEGER NOT NULL CHECK (max_video_duration_sec > 0),
    allowed_resolutions     JSONB NOT NULL,      -- e.g. ["360p","480p","720p"]
    allowed_device_presets  JSONB NOT NULL,      -- e.g. ["original","mobile","desktop"]
    allowed_audio_formats   JSONB NOT NULL,      -- e.g. ["mp3","m4a"]
    allow_subtitle_styling  BOOLEAN NOT NULL DEFAULT FALSE,
    allow_hardcoded_subs    BOOLEAN NOT NULL DEFAULT FALSE,
    allow_vtt_export        BOOLEAN NOT NULL DEFAULT FALSE,
    allow_diarization       BOOLEAN NOT NULL DEFAULT FALSE,
    allow_vocal_separation  BOOLEAN NOT NULL DEFAULT FALSE,
    allow_expanded_langs    BOOLEAN NOT NULL DEFAULT FALSE,
    queue_priority          TEXT NOT NULL CHECK (queue_priority IN ('standard', 'priority')),
    retention_days          INTEGER NOT NULL CHECK (retention_days > 0),
    watermark_enabled       BOOLEAN NOT NULL DEFAULT FALSE,
    is_active               BOOLEAN NOT NULL DEFAULT TRUE,
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
```

### 3.1 `profiles`
```sql
CREATE TABLE profiles (
    id                  UUID PRIMARY KEY, -- matches Supabase auth.users.id
    email               TEXT NOT NULL UNIQUE,
    full_name           TEXT NOT NULL,
    avatar_url          TEXT,
    preferred_ui_lang   TEXT NOT NULL DEFAULT 'en',
    preferred_target_lang TEXT,
    onboarding_done     BOOLEAN NOT NULL DEFAULT FALSE,
    account_status      TEXT NOT NULL DEFAULT 'active'
                        CHECK (account_status IN ('active', 'suspended', 'pending_deletion')),
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_profiles_status ON profiles(account_status);
```

### 3.2 `subscriptions`
```sql
CREATE TABLE subscriptions (
    id                      UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id                 UUID NOT NULL REFERENCES profiles(id) ON DELETE CASCADE,
    plan_code               TEXT NOT NULL REFERENCES plan_configs(plan_code) DEFAULT 'free',
    status                  TEXT NOT NULL DEFAULT 'active'
                            CHECK (status IN ('active', 'trialing', 'past_due', 'cancelled', 'expired')),
    current_period_start    TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    current_period_end      TIMESTAMPTZ NOT NULL,
    provider                TEXT NOT NULL DEFAULT 'admin_config'
                            CHECK (provider IN ('admin_config', 'google_play')),
    external_subscription_id TEXT,
    auto_renew              BOOLEAN NOT NULL DEFAULT FALSE,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
-- Only one active/trialing subscription per user at a time
CREATE UNIQUE INDEX uq_active_subscription_per_user
    ON subscriptions(user_id) WHERE status IN ('active', 'trialing');
CREATE INDEX idx_subscriptions_user_status ON subscriptions(user_id, status);
```

### 3.3 `languages`
```sql
CREATE TABLE languages (
    code                TEXT PRIMARY KEY,       -- ISO 639-1 (e.g. 'en', 'hi', 'kn', 'ta')
    bcp47_code          TEXT NOT NULL UNIQUE,   -- e.g. 'kn-IN', 'hi-IN', 'en-US'
    name_english        TEXT NOT NULL,          -- 'Kannada'
    name_native         TEXT NOT NULL,          -- 'ಕನ್ನಡ'
    script              TEXT NOT NULL,          -- 'Knda', 'Deva', 'Latn'
    is_indic            BOOLEAN NOT NULL DEFAULT FALSE,
    asr_supported       BOOLEAN NOT NULL DEFAULT FALSE,
    mt_supported        BOOLEAN NOT NULL DEFAULT FALSE,
    tts_supported       BOOLEAN NOT NULL DEFAULT FALSE,
    align_model_id      TEXT,                   -- explicit HF wav2vec2 checkpoint if verified
    font_family         TEXT NOT NULL DEFAULT 'Noto Sans',
    is_premium_only     BOOLEAN NOT NULL DEFAULT FALSE,
    is_enabled          BOOLEAN NOT NULL DEFAULT TRUE,
    sort_order          INTEGER NOT NULL DEFAULT 100
);
CREATE INDEX idx_languages_enabled ON languages(is_enabled, sort_order);
```
*Seed v1 priority set:* `en` (English), `hi` (Hindi), `kn` (Kannada), `ta` (Tamil), `te` (Telugu), `ml` (Malayalam), `mr` (Marathi), `bn` (Bengali). All flags reflect **verified** configured providers only.

### 3.4 `projects`
```sql
CREATE TABLE projects (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id         UUID NOT NULL REFERENCES profiles(id) ON DELETE CASCADE,
    title           TEXT NOT NULL CHECK (char_length(title) BETWEEN 1 AND 160),
    description     TEXT,
    thumbnail_key   TEXT,
    is_archived     BOOLEAN NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_projects_user_created ON projects(user_id, created_at DESC);
```

### 3.5 `uploaded_videos`
```sql
CREATE TABLE uploaded_videos (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id             UUID NOT NULL REFERENCES profiles(id) ON DELETE CASCADE,
    project_id          UUID REFERENCES projects(id) ON DELETE SET NULL,
    source_type         TEXT NOT NULL CHECK (source_type IN ('local_upload', 'authorized_url')),
    source_url          TEXT,
    original_filename   TEXT NOT NULL,
    mime_type           TEXT NOT NULL,
    storage_bucket      TEXT NOT NULL,
    storage_key         TEXT NOT NULL UNIQUE,
    file_size_bytes     BIGINT NOT NULL CHECK (file_size_bytes > 0),
    sha256_hex          TEXT,
    duration_sec        NUMERIC(10,3) CHECK (duration_sec IS NULL OR duration_sec >= 0),
    width               INTEGER CHECK (width IS NULL OR width > 0),
    height              INTEGER CHECK (height IS NULL OR height > 0),
    fps                 NUMERIC(8,3),
    video_codec         TEXT,
    audio_codec         TEXT,
    has_audio           BOOLEAN,
    rotation_deg        INTEGER NOT NULL DEFAULT 0,
    bitrate_bps         BIGINT,
    detected_lang_code  TEXT REFERENCES languages(code),
    detected_lang_conf  NUMERIC(4,3) CHECK (detected_lang_conf IS NULL OR detected_lang_conf BETWEEN 0 AND 1),
    upload_status       TEXT NOT NULL DEFAULT 'pending_upload'
                        CHECK (upload_status IN ('pending_upload', 'uploaded', 'probing', 'ready', 'failed', 'deleted')),
    error_message       TEXT,
    metadata_json       JSONB NOT NULL DEFAULT '{}'::jsonb,
    expires_at          TIMESTAMPTZ,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_uploaded_videos_user_created ON uploaded_videos(user_id, created_at DESC);
CREATE INDEX idx_uploaded_videos_project ON uploaded_videos(project_id);
CREATE INDEX idx_uploaded_videos_status ON uploaded_videos(upload_status);
```

### 3.6 `video_jobs`
```sql
CREATE TABLE video_jobs (
    id                          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id                     UUID NOT NULL REFERENCES profiles(id) ON DELETE CASCADE,
    project_id                  UUID REFERENCES projects(id) ON DELETE SET NULL,
    uploaded_video_id           UUID NOT NULL REFERENCES uploaded_videos(id) ON DELETE CASCADE,
    idempotency_key             TEXT,
    job_type                    TEXT NOT NULL DEFAULT 'video_pipeline'
                                CHECK (job_type IN ('video_pipeline', 'audio_export')),
    -- Optional feature toggles (all independent!)
    enable_voice_translation    BOOLEAN NOT NULL DEFAULT FALSE,
    enable_subtitles            BOOLEAN NOT NULL DEFAULT FALSE,
    enable_quality_conversion   BOOLEAN NOT NULL DEFAULT FALSE,
    enable_device_optimization  BOOLEAN NOT NULL DEFAULT FALSE,
    -- Feature settings snapshots (validated JSONB)
    target_voice_lang           TEXT REFERENCES languages(code),
    target_subtitle_lang        TEXT REFERENCES languages(code),
    target_quality              TEXT CHECK (target_quality IS NULL OR target_quality IN ('360p','480p','720p','1080p','1440p','2160p')),
    is_upscale                  BOOLEAN NOT NULL DEFAULT FALSE,
    device_preset               TEXT CHECK (device_preset IS NULL OR device_preset IN ('mobile','tablet','laptop','desktop','custom')),
    target_width                INTEGER CHECK (target_width IS NULL OR (target_width BETWEEN 240 AND 3840 AND target_width % 2 = 0)),
    target_height               INTEGER CHECK (target_height IS NULL OR (target_height BETWEEN 240 AND 3840 AND target_height % 2 = 0)),
    fit_mode                    TEXT CHECK (fit_mode IS NULL OR fit_mode IN ('fit', 'crop')),
    subtitle_mode               TEXT CHECK (subtitle_mode IS NULL OR subtitle_mode IN ('none', 'soft', 'hardcoded', 'both')),
    subtitle_style_json         JSONB NOT NULL DEFAULT '{}'::jsonb,
    pipeline_options_json       JSONB NOT NULL DEFAULT '{}'::jsonb, -- diarization, bg ducking, speaker voice, etc.
    -- Execution state
    queue_name                  TEXT NOT NULL CHECK (queue_name IN ('media_cpu', 'ai_gpu', 'priority')),
    priority_level              INTEGER NOT NULL DEFAULT 0,
    celery_task_id              TEXT,
    status                      TEXT NOT NULL DEFAULT 'queued' CHECK (status IN (
        'queued','probing','extracting_audio','separating_audio','diarizing',
        'transcribing','aligning','preprocessing_nlp','translating',
        'synthesizing_tts','syncing_audio','generating_subtitles',
        'rendering','uploading_output','completed','failed','cancelled'
    )),
    progress_percent            NUMERIC(5,2) NOT NULL DEFAULT 0 CHECK (progress_percent BETWEEN 0 AND 100),
    current_stage_message       TEXT,
    cancel_requested            BOOLEAN NOT NULL DEFAULT FALSE,
    error_code                  TEXT,
    error_message               TEXT,
    started_at                  TIMESTAMPTZ,
    completed_at                TIMESTAMPTZ,
    created_at                  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at                  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_at_least_one_feature CHECK (
        job_type = 'audio_export'
        OR enable_voice_translation
        OR enable_subtitles
        OR enable_quality_conversion
        OR enable_device_optimization
    ),
    CONSTRAINT chk_custom_dims CHECK (
        device_preset IS DISTINCT FROM 'custom'
        OR (target_width IS NOT NULL AND target_height IS NOT NULL)
    )
);
CREATE UNIQUE INDEX uq_video_jobs_idempotency
    ON video_jobs(user_id, idempotency_key) WHERE idempotency_key IS NOT NULL;
CREATE INDEX idx_video_jobs_user_created ON video_jobs(user_id, created_at DESC);
CREATE INDEX idx_video_jobs_queue_status ON video_jobs(status, priority_level DESC, created_at ASC);
```

### 3.7 `translation_jobs`
```sql
CREATE TABLE translation_jobs (
    id                      UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id                 UUID NOT NULL REFERENCES profiles(id) ON DELETE CASCADE,
    video_job_id            UUID NOT NULL REFERENCES video_jobs(id) ON DELETE CASCADE,
    purpose                 TEXT NOT NULL CHECK (purpose IN ('voice_dub', 'subtitle', 'shared_asr')),
    source_lang_code        TEXT REFERENCES languages(code),
    target_lang_code        TEXT REFERENCES languages(code),
    asr_provider            TEXT,
    alignment_provider      TEXT,
    alignment_mode          TEXT CHECK (alignment_mode IS NULL OR alignment_mode IN ('word_aligned','segment_fallback','skipped')),
    translation_provider    TEXT,
    tts_provider            TEXT,
    diarization_enabled     BOOLEAN NOT NULL DEFAULT FALSE,
    separation_enabled      BOOLEAN NOT NULL DEFAULT FALSE,
    speaker_count           INTEGER,
    segment_count           INTEGER,
    avg_sync_drift_ms       INTEGER,
    warnings_json           JSONB NOT NULL DEFAULT '[]'::jsonb,
    status                  TEXT NOT NULL DEFAULT 'pending'
                            CHECK (status IN ('pending','running','completed','failed','cancelled')),
    error_code              TEXT,
    error_message           TEXT,
    processing_time_ms      INTEGER,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_translation_jobs_video_job ON translation_jobs(video_job_id);
CREATE INDEX idx_translation_jobs_user ON translation_jobs(user_id, created_at DESC);
```

### 3.8 `subtitles`
```sql
CREATE TABLE subtitles (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id             UUID NOT NULL REFERENCES profiles(id) ON DELETE CASCADE,
    video_job_id        UUID NOT NULL REFERENCES video_jobs(id) ON DELETE CASCADE,
    lang_code           TEXT NOT NULL REFERENCES languages(code),
    format              TEXT NOT NULL CHECK (format IN ('srt', 'vtt', 'ass')),
    is_original_lang    BOOLEAN NOT NULL DEFAULT FALSE,
    embed_mode          TEXT NOT NULL CHECK (embed_mode IN ('export_only', 'soft', 'hardcoded')),
    storage_bucket      TEXT NOT NULL,
    storage_key         TEXT NOT NULL UNIQUE,
    file_size_bytes     BIGINT NOT NULL CHECK (file_size_bytes >= 0),
    cue_count           INTEGER NOT NULL CHECK (cue_count >= 0),
    style_config_json   JSONB NOT NULL DEFAULT '{}'::jsonb,
    expires_at          TIMESTAMPTZ,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_subtitles_video_job ON subtitles(video_job_id);
CREATE INDEX idx_subtitles_user ON subtitles(user_id, created_at DESC);
```

### 3.9 `generated_videos`
```sql
CREATE TABLE generated_videos (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id             UUID NOT NULL REFERENCES profiles(id) ON DELETE CASCADE,
    video_job_id        UUID NOT NULL REFERENCES video_jobs(id) ON DELETE CASCADE,
    storage_bucket      TEXT NOT NULL,
    storage_key         TEXT NOT NULL UNIQUE,
    container_format    TEXT NOT NULL CHECK (container_format IN ('mp4', 'mkv', 'webm')),
    mime_type           TEXT NOT NULL,
    file_size_bytes     BIGINT NOT NULL CHECK (file_size_bytes > 0),
    duration_sec        NUMERIC(10,3) NOT NULL CHECK (duration_sec >= 0),
    width               INTEGER NOT NULL CHECK (width > 0),
    height              INTEGER NOT NULL CHECK (height > 0),
    fps                 NUMERIC(8,3),
    video_codec         TEXT NOT NULL,
    audio_codec         TEXT,
    has_soft_subtitles  BOOLEAN NOT NULL DEFAULT FALSE,
    has_hard_subtitles  BOOLEAN NOT NULL DEFAULT FALSE,
    video_was_copied    BOOLEAN NOT NULL DEFAULT FALSE,
    audio_was_copied    BOOLEAN NOT NULL DEFAULT FALSE,
    voice_lang_code     TEXT REFERENCES languages(code),
    thumbnail_key       TEXT,
    sha256_hex          TEXT,
    expires_at          TIMESTAMPTZ,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_generated_videos_job ON generated_videos(video_job_id);
CREATE INDEX idx_generated_videos_user_created ON generated_videos(user_id, created_at DESC);
```

### 3.10 `audio_exports`
```sql
CREATE TABLE audio_exports (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id             UUID NOT NULL REFERENCES profiles(id) ON DELETE CASCADE,
    uploaded_video_id   UUID NOT NULL REFERENCES uploaded_videos(id) ON DELETE CASCADE,
    video_job_id        UUID REFERENCES video_jobs(id) ON DELETE SET NULL,
    track_type          TEXT NOT NULL CHECK (track_type IN ('original', 'translated', 'separated_vocals')),
    target_lang_code    TEXT REFERENCES languages(code),
    format              TEXT NOT NULL CHECK (format IN ('mp3', 'wav', 'm4a', 'aac')),
    sample_rate_hz      INTEGER NOT NULL CHECK (sample_rate_hz > 0),
    bitrate_kbps        INTEGER,
    duration_sec        NUMERIC(10,3) NOT NULL CHECK (duration_sec >= 0),
    storage_bucket      TEXT NOT NULL,
    storage_key         TEXT NOT NULL UNIQUE,
    file_size_bytes     BIGINT NOT NULL CHECK (file_size_bytes > 0),
    status              TEXT NOT NULL DEFAULT 'completed' CHECK (status IN ('queued','processing','completed','failed')),
    error_message       TEXT,
    expires_at          TIMESTAMPTZ,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_audio_exports_user_created ON audio_exports(user_id, created_at DESC);
```

### 3.11 `download_jobs`
```sql
CREATE TABLE download_jobs (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id             UUID NOT NULL REFERENCES profiles(id) ON DELETE CASCADE,
    platform            TEXT NOT NULL CHECK (platform IN ('youtube', 'instagram', 'facebook', 'direct_authorized')),
    source_url          TEXT NOT NULL,
    authorization_mode  TEXT NOT NULL CHECK (authorization_mode IN ('official_api', 'creator_oauth', 'direct_permitted')),
    selected_format_id  TEXT,
    selected_quality    TEXT,
    title               TEXT,
    storage_bucket      TEXT,
    storage_key         TEXT UNIQUE,
    file_size_bytes     BIGINT CHECK (file_size_bytes IS NULL OR file_size_bytes >= 0),
    mime_type           TEXT,
    promoted_upload_id  UUID REFERENCES uploaded_videos(id) ON DELETE SET NULL,
    status              TEXT NOT NULL DEFAULT 'queued'
                        CHECK (status IN ('validating','ready_formats','queued','downloading','completed','rejected','failed','cancelled')),
    progress_percent    NUMERIC(5,2) NOT NULL DEFAULT 0 CHECK (progress_percent BETWEEN 0 AND 100),
    error_code          TEXT,
    error_message       TEXT,
    expires_at          TIMESTAMPTZ,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_download_jobs_user_created ON download_jobs(user_id, created_at DESC);
CREATE INDEX idx_download_jobs_status ON download_jobs(status);
```

### 3.12 `usage_records`
```sql
CREATE TABLE usage_records (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id             UUID NOT NULL REFERENCES profiles(id) ON DELETE CASCADE,
    video_job_id        UUID REFERENCES video_jobs(id) ON DELETE SET NULL,
    audio_export_id     UUID REFERENCES audio_exports(id) ON DELETE SET NULL,
    download_job_id     UUID REFERENCES download_jobs(id) ON DELETE SET NULL,
    metric_type         TEXT NOT NULL CHECK (metric_type IN (
        'job_count', 'processing_minutes', 'asr_minutes', 'tts_characters', 'storage_bytes', 'download_bytes'
    )),
    quantity            NUMERIC(14,4) NOT NULL CHECK (quantity >= 0),
    unit                TEXT NOT NULL,
    period_start        TIMESTAMPTZ NOT NULL,
    period_end          TIMESTAMPTZ NOT NULL,
    status              TEXT NOT NULL DEFAULT 'committed'
                        CHECK (status IN ('reserved', 'committed', 'released')),
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_usage_records_user_period ON usage_records(user_id, period_start, metric_type, status);
```

---

## 4. Row-Level Security (RLS) Policies

Enable RLS on **every** table:
```sql
ALTER TABLE profiles ENABLE ROW LEVEL SECURITY;
ALTER TABLE subscriptions ENABLE ROW LEVEL SECURITY;
ALTER TABLE projects ENABLE ROW LEVEL SECURITY;
ALTER TABLE uploaded_videos ENABLE ROW LEVEL SECURITY;
ALTER TABLE video_jobs ENABLE ROW LEVEL SECURITY;
ALTER TABLE translation_jobs ENABLE ROW LEVEL SECURITY;
ALTER TABLE languages ENABLE ROW LEVEL SECURITY;
ALTER TABLE subtitles ENABLE ROW LEVEL SECURITY;
ALTER TABLE generated_videos ENABLE ROW LEVEL SECURITY;
ALTER TABLE audio_exports ENABLE ROW LEVEL SECURITY;
ALTER TABLE download_jobs ENABLE ROW LEVEL SECURITY;
ALTER TABLE usage_records ENABLE ROW LEVEL SECURITY;
ALTER TABLE plan_configs ENABLE ROW LEVEL SECURITY;

-- Example user-owned policies (applied similarly to all user_id tables)
CREATE POLICY profiles_self_select ON profiles FOR SELECT USING (auth.uid() = id);
CREATE POLICY profiles_self_update ON profiles FOR UPDATE USING (auth.uid() = id);

CREATE POLICY projects_owner_all ON projects FOR ALL
    USING (auth.uid() = user_id) WITH CHECK (auth.uid() = user_id);

-- Read-only catalog policies for authenticated clients
CREATE POLICY languages_read_all ON languages FOR SELECT TO authenticated USING (is_enabled = TRUE);
CREATE POLICY plan_configs_read_all ON plan_configs FOR SELECT TO authenticated USING (is_active = TRUE);

-- Sensitive tables: client read-only, writes strictly via backend service_role
CREATE POLICY subscriptions_owner_read ON subscriptions FOR SELECT USING (auth.uid() = user_id);
CREATE POLICY usage_owner_read ON usage_records FOR SELECT USING (auth.uid() = user_id);
CREATE POLICY generated_owner_read ON generated_videos FOR SELECT USING (auth.uid() = user_id);
CREATE POLICY subtitles_owner_read ON subtitles FOR SELECT USING (auth.uid() = user_id);
```
*Rule:* Clients never directly write to `subscriptions`, `usage_records`, `generated_videos`, `subtitles`, or `video_jobs.status`. All state mutations flow through FastAPI/Celery service-role connections after server-side validation.

---

## 5. Triggers & Migration Strategy
- Shared `set_updated_at()` PL/pgSQL trigger attached to all tables with `updated_at`.
- Supabase `on_auth_user_created` trigger automatically inserts a starter `profiles` row + initial `free` `subscriptions` row (`current_period_end = NOW() + INTERVAL '30 days'`).
- **Alembic Migrations:**
  - `0001_initial_schema.py` — tables, indexes, constraints, `set_updated_at()`.
  - `0002_rls_policies.py` — RLS enablement & policies.
  - `0003_seed_plans_and_languages.py` — idempotent seed for `plan_configs` (`free`, `premium`) and v1 `languages`.
- Rollbacks tested cleanly (`alembic downgrade -1 && alembic upgrade head`).
