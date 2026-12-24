-- ==============================================================================
-- LinguaVision AI — Initial Hosted Supabase Schema Migration (Option A)
-- Creates 12 core tables + plan_configs, RLS policies, auth signup trigger,
-- seed data (Free/Premium plans + 8 priority languages), private Storage bucket,
-- and Realtime publication for video_jobs & download_jobs.
-- Matches docs/DATABASE_DESIGN.md and backend/app/db/models/* pin-to-pin.
-- ==============================================================================

CREATE EXTENSION IF NOT EXISTS "pgcrypto";

-- ------------------------------------------------------------------------------
-- 1. Supporting Config Table: plan_configs (backend-configurable limits)
-- ------------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS public.plan_configs (
    plan_code               TEXT PRIMARY KEY CHECK (plan_code IN ('free', 'premium')),
    display_name            TEXT NOT NULL,
    monthly_job_limit       INTEGER NOT NULL CHECK (monthly_job_limit > 0),
    monthly_minutes_limit   NUMERIC(10,2) NOT NULL CHECK (monthly_minutes_limit > 0),
    max_upload_size_mb      INTEGER NOT NULL CHECK (max_upload_size_mb > 0),
    max_video_duration_sec  INTEGER NOT NULL CHECK (max_video_duration_sec > 0),
    allowed_resolutions     JSONB NOT NULL,
    allowed_device_presets  JSONB NOT NULL,
    allowed_audio_formats   JSONB NOT NULL,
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

-- ------------------------------------------------------------------------------
-- 2. Core Tables (12 Required)
-- ------------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS public.profiles (
    id                    UUID PRIMARY KEY REFERENCES auth.users(id) ON DELETE CASCADE,
    email                 TEXT NOT NULL UNIQUE,
    full_name             TEXT NOT NULL,
    avatar_url            TEXT,
    preferred_ui_lang     TEXT NOT NULL DEFAULT 'en',
    preferred_target_lang TEXT,
    onboarding_done       BOOLEAN NOT NULL DEFAULT FALSE,
    account_status        TEXT NOT NULL DEFAULT 'active'
                          CHECK (account_status IN ('active', 'suspended', 'pending_deletion')),
    created_at            TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at            TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_profiles_status ON public.profiles(account_status);

CREATE TABLE IF NOT EXISTS public.subscriptions (
    id                       UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id                  UUID NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
    plan_code                TEXT NOT NULL REFERENCES public.plan_configs(plan_code) DEFAULT 'free',
    status                   TEXT NOT NULL DEFAULT 'active'
                             CHECK (status IN ('active', 'trialing', 'past_due', 'cancelled', 'expired')),
    current_period_start     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    current_period_end       TIMESTAMPTZ NOT NULL,
    provider                 TEXT NOT NULL DEFAULT 'admin_config'
                             CHECK (provider IN ('admin_config', 'google_play')),
    external_subscription_id TEXT,
    auto_renew               BOOLEAN NOT NULL DEFAULT FALSE,
    created_at               TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at               TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_active_subscription_per_user
    ON public.subscriptions(user_id) WHERE status IN ('active', 'trialing');
CREATE INDEX IF NOT EXISTS idx_subscriptions_user_status ON public.subscriptions(user_id, status);

CREATE TABLE IF NOT EXISTS public.languages (
    code            TEXT PRIMARY KEY,
    bcp47_code      TEXT NOT NULL UNIQUE,
    name_english    TEXT NOT NULL,
    name_native     TEXT NOT NULL,
    script          TEXT NOT NULL,
    is_indic        BOOLEAN NOT NULL DEFAULT FALSE,
    asr_supported   BOOLEAN NOT NULL DEFAULT FALSE,
    mt_supported    BOOLEAN NOT NULL DEFAULT FALSE,
    tts_supported   BOOLEAN NOT NULL DEFAULT FALSE,
    align_model_id  TEXT,
    font_family     TEXT NOT NULL DEFAULT 'Noto Sans',
    is_premium_only BOOLEAN NOT NULL DEFAULT FALSE,
    is_enabled      BOOLEAN NOT NULL DEFAULT TRUE,
    sort_order      INTEGER NOT NULL DEFAULT 100
);
CREATE INDEX IF NOT EXISTS idx_languages_enabled ON public.languages(is_enabled, sort_order);

CREATE TABLE IF NOT EXISTS public.projects (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id       UUID NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
    title         TEXT NOT NULL CHECK (char_length(title) BETWEEN 1 AND 160),
    description   TEXT,
    thumbnail_key TEXT,
    is_archived   BOOLEAN NOT NULL DEFAULT FALSE,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at    TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_projects_user_created ON public.projects(user_id, created_at DESC);

CREATE TABLE IF NOT EXISTS public.uploaded_videos (
    id                 UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id            UUID NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
    project_id         UUID REFERENCES public.projects(id) ON DELETE SET NULL,
    source_type        TEXT NOT NULL CHECK (source_type IN ('local_upload', 'authorized_url')),
    source_url         TEXT,
    original_filename  TEXT NOT NULL,
    mime_type          TEXT NOT NULL,
    storage_bucket     TEXT NOT NULL,
    storage_key        TEXT NOT NULL UNIQUE,
    file_size_bytes    BIGINT NOT NULL CHECK (file_size_bytes > 0),
    sha256_hex         TEXT,
    duration_sec       NUMERIC(10,3) CHECK (duration_sec IS NULL OR duration_sec >= 0),
    width              INTEGER CHECK (width IS NULL OR width > 0),
    height             INTEGER CHECK (height IS NULL OR height > 0),
    fps                NUMERIC(8,3),
    video_codec        TEXT,
    audio_codec        TEXT,
    has_audio          BOOLEAN,
    rotation_deg       INTEGER NOT NULL DEFAULT 0,
    bitrate_bps        BIGINT,
    detected_lang_code TEXT REFERENCES public.languages(code),
    detected_lang_conf NUMERIC(4,3) CHECK (detected_lang_conf IS NULL OR detected_lang_conf BETWEEN 0 AND 1),
    upload_status      TEXT NOT NULL DEFAULT 'pending_upload'
                       CHECK (upload_status IN ('pending_upload', 'uploaded', 'probing', 'ready', 'failed', 'deleted')),
    error_message      TEXT,
    metadata_json      JSONB NOT NULL DEFAULT '{}'::jsonb,
    expires_at         TIMESTAMPTZ,
    created_at         TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at         TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_uploaded_videos_user_created ON public.uploaded_videos(user_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_uploaded_videos_project ON public.uploaded_videos(project_id);
CREATE INDEX IF NOT EXISTS idx_uploaded_videos_status ON public.uploaded_videos(upload_status);

CREATE TABLE IF NOT EXISTS public.video_jobs (
    id                         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id                    UUID NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
    project_id                 UUID REFERENCES public.projects(id) ON DELETE SET NULL,
    uploaded_video_id          UUID NOT NULL REFERENCES public.uploaded_videos(id) ON DELETE CASCADE,
    idempotency_key            TEXT,
    job_type                   TEXT NOT NULL DEFAULT 'video_pipeline'
                               CHECK (job_type IN ('video_pipeline', 'audio_export')),
    enable_voice_translation   BOOLEAN NOT NULL DEFAULT FALSE,
    enable_subtitles           BOOLEAN NOT NULL DEFAULT FALSE,
    enable_quality_conversion  BOOLEAN NOT NULL DEFAULT FALSE,
    enable_device_optimization BOOLEAN NOT NULL DEFAULT FALSE,
    target_voice_lang          TEXT REFERENCES public.languages(code),
    target_subtitle_lang       TEXT REFERENCES public.languages(code),
    target_quality             TEXT CHECK (target_quality IS NULL OR target_quality IN ('360p','480p','720p','1080p','1440p','2160p')),
    is_upscale                 BOOLEAN NOT NULL DEFAULT FALSE,
    device_preset              TEXT CHECK (device_preset IS NULL OR device_preset IN ('mobile','tablet','laptop','desktop','custom')),
    target_width               INTEGER CHECK (target_width IS NULL OR (target_width BETWEEN 240 AND 3840 AND target_width % 2 = 0)),
    target_height              INTEGER CHECK (target_height IS NULL OR (target_height BETWEEN 240 AND 3840 AND target_height % 2 = 0)),
    fit_mode                   TEXT CHECK (fit_mode IS NULL OR fit_mode IN ('fit', 'crop')),
    subtitle_mode              TEXT CHECK (subtitle_mode IS NULL OR subtitle_mode IN ('none', 'soft', 'hardcoded', 'both')),
    subtitle_style_json        JSONB NOT NULL DEFAULT '{}'::jsonb,
    pipeline_options_json      JSONB NOT NULL DEFAULT '{}'::jsonb,
    queue_name                 TEXT NOT NULL CHECK (queue_name IN ('media_cpu', 'ai_gpu', 'priority')),
    priority_level             INTEGER NOT NULL DEFAULT 0,
    celery_task_id             TEXT,
    status                     TEXT NOT NULL DEFAULT 'queued' CHECK (status IN (
        'queued','probing','extracting_audio','separating_audio','diarizing',
        'transcribing','aligning','preprocessing_nlp','translating',
        'synthesizing_tts','syncing_audio','generating_subtitles',
        'rendering','uploading_output','completed','failed','cancelled'
    )),
    progress_percent           NUMERIC(5,2) NOT NULL DEFAULT 0 CHECK (progress_percent BETWEEN 0 AND 100),
    current_stage_message      TEXT,
    cancel_requested           BOOLEAN NOT NULL DEFAULT FALSE,
    error_code                 TEXT,
    error_message              TEXT,
    started_at                 TIMESTAMPTZ,
    completed_at               TIMESTAMPTZ,
    created_at                 TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at                 TIMESTAMPTZ NOT NULL DEFAULT NOW(),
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
CREATE UNIQUE INDEX IF NOT EXISTS uq_video_jobs_idempotency
    ON public.video_jobs(user_id, idempotency_key) WHERE idempotency_key IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_video_jobs_user_created ON public.video_jobs(user_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_video_jobs_queue_status ON public.video_jobs(status, priority_level DESC, created_at ASC);

CREATE TABLE IF NOT EXISTS public.translation_jobs (
    id                   UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id              UUID NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
    video_job_id         UUID NOT NULL REFERENCES public.video_jobs(id) ON DELETE CASCADE,
    purpose              TEXT NOT NULL CHECK (purpose IN ('voice_dub', 'subtitle', 'shared_asr')),
    source_lang_code     TEXT REFERENCES public.languages(code),
    target_lang_code     TEXT REFERENCES public.languages(code),
    asr_provider         TEXT,
    alignment_provider   TEXT,
    alignment_mode       TEXT CHECK (alignment_mode IS NULL OR alignment_mode IN ('word_aligned','segment_fallback','skipped')),
    translation_provider TEXT,
    tts_provider         TEXT,
    diarization_enabled  BOOLEAN NOT NULL DEFAULT FALSE,
    separation_enabled   BOOLEAN NOT NULL DEFAULT FALSE,
    speaker_count        INTEGER,
    segment_count        INTEGER,
    avg_sync_drift_ms    INTEGER,
    warnings_json        JSONB NOT NULL DEFAULT '[]'::jsonb,
    status               TEXT NOT NULL DEFAULT 'pending'
                         CHECK (status IN ('pending','running','completed','failed','cancelled')),
    error_code           TEXT,
    error_message        TEXT,
    processing_time_ms   INTEGER,
    created_at           TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at           TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_translation_jobs_video_job ON public.translation_jobs(video_job_id);
CREATE INDEX IF NOT EXISTS idx_translation_jobs_user ON public.translation_jobs(user_id, created_at DESC);

CREATE TABLE IF NOT EXISTS public.subtitles (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id           UUID NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
    video_job_id      UUID NOT NULL REFERENCES public.video_jobs(id) ON DELETE CASCADE,
    lang_code         TEXT NOT NULL REFERENCES public.languages(code),
    format            TEXT NOT NULL CHECK (format IN ('srt', 'vtt', 'ass')),
    is_original_lang  BOOLEAN NOT NULL DEFAULT FALSE,
    embed_mode        TEXT NOT NULL CHECK (embed_mode IN ('export_only', 'soft', 'hardcoded')),
    storage_bucket    TEXT NOT NULL,
    storage_key       TEXT NOT NULL UNIQUE,
    file_size_bytes   BIGINT NOT NULL CHECK (file_size_bytes >= 0),
    cue_count         INTEGER NOT NULL CHECK (cue_count >= 0),
    style_config_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    expires_at        TIMESTAMPTZ,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_subtitles_video_job ON public.subtitles(video_job_id);
CREATE INDEX IF NOT EXISTS idx_subtitles_user ON public.subtitles(user_id, created_at DESC);

CREATE TABLE IF NOT EXISTS public.generated_videos (
    id                 UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id            UUID NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
    video_job_id       UUID NOT NULL REFERENCES public.video_jobs(id) ON DELETE CASCADE,
    storage_bucket     TEXT NOT NULL,
    storage_key        TEXT NOT NULL UNIQUE,
    container_format   TEXT NOT NULL CHECK (container_format IN ('mp4', 'mkv', 'webm')),
    mime_type          TEXT NOT NULL,
    file_size_bytes    BIGINT NOT NULL CHECK (file_size_bytes > 0),
    duration_sec       NUMERIC(10,3) NOT NULL CHECK (duration_sec >= 0),
    width              INTEGER NOT NULL CHECK (width > 0),
    height             INTEGER NOT NULL CHECK (height > 0),
    fps                NUMERIC(8,3),
    video_codec        TEXT NOT NULL,
    audio_codec        TEXT,
    has_soft_subtitles BOOLEAN NOT NULL DEFAULT FALSE,
    has_hard_subtitles BOOLEAN NOT NULL DEFAULT FALSE,
    video_was_copied   BOOLEAN NOT NULL DEFAULT FALSE,
    audio_was_copied   BOOLEAN NOT NULL DEFAULT FALSE,
    voice_lang_code    TEXT REFERENCES public.languages(code),
    thumbnail_key      TEXT,
    sha256_hex         TEXT,
    expires_at         TIMESTAMPTZ,
    created_at         TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_generated_videos_job ON public.generated_videos(video_job_id);
CREATE INDEX IF NOT EXISTS idx_generated_videos_user_created ON public.generated_videos(user_id, created_at DESC);

CREATE TABLE IF NOT EXISTS public.audio_exports (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id           UUID NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
    uploaded_video_id UUID NOT NULL REFERENCES public.uploaded_videos(id) ON DELETE CASCADE,
    video_job_id      UUID REFERENCES public.video_jobs(id) ON DELETE SET NULL,
    track_type        TEXT NOT NULL CHECK (track_type IN ('original', 'translated', 'separated_vocals')),
    target_lang_code  TEXT REFERENCES public.languages(code),
    format            TEXT NOT NULL CHECK (format IN ('mp3', 'wav', 'm4a', 'aac')),
    sample_rate_hz    INTEGER NOT NULL DEFAULT 44100 CHECK (sample_rate_hz > 0),
    bitrate_kbps      INTEGER,
    duration_sec      NUMERIC(10,3) NOT NULL DEFAULT 0 CHECK (duration_sec >= 0),
    storage_bucket    TEXT NOT NULL,
    storage_key       TEXT NOT NULL UNIQUE,
    file_size_bytes   BIGINT NOT NULL DEFAULT 1 CHECK (file_size_bytes > 0),
    status            TEXT NOT NULL DEFAULT 'queued'
                      CHECK (status IN ('queued','processing','completed','failed')),
    error_message     TEXT,
    expires_at        TIMESTAMPTZ,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_audio_exports_user_created ON public.audio_exports(user_id, created_at DESC);

CREATE TABLE IF NOT EXISTS public.download_jobs (
    id                 UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id            UUID NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
    platform           TEXT NOT NULL CHECK (platform IN ('youtube', 'instagram', 'facebook', 'direct_authorized')),
    source_url         TEXT NOT NULL,
    authorization_mode TEXT NOT NULL CHECK (authorization_mode IN ('official_api', 'creator_oauth', 'direct_permitted')),
    selected_format_id TEXT,
    selected_quality   TEXT,
    title              TEXT,
    storage_bucket     TEXT,
    storage_key        TEXT UNIQUE,
    file_size_bytes    BIGINT CHECK (file_size_bytes IS NULL OR file_size_bytes >= 0),
    mime_type          TEXT,
    promoted_upload_id UUID REFERENCES public.uploaded_videos(id) ON DELETE SET NULL,
    status             TEXT NOT NULL DEFAULT 'queued'
                       CHECK (status IN ('validating','ready_formats','queued','downloading','completed','rejected','failed','cancelled')),
    progress_percent   NUMERIC(5,2) NOT NULL DEFAULT 0 CHECK (progress_percent BETWEEN 0 AND 100),
    error_code         TEXT,
    error_message      TEXT,
    expires_at         TIMESTAMPTZ,
    created_at         TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at         TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_download_jobs_user_created ON public.download_jobs(user_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_download_jobs_status ON public.download_jobs(status);

CREATE TABLE IF NOT EXISTS public.usage_records (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id         UUID NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
    video_job_id    UUID REFERENCES public.video_jobs(id) ON DELETE SET NULL,
    audio_export_id UUID REFERENCES public.audio_exports(id) ON DELETE SET NULL,
    download_job_id UUID REFERENCES public.download_jobs(id) ON DELETE SET NULL,
    metric_type     TEXT NOT NULL CHECK (metric_type IN (
        'job_count', 'processing_minutes', 'asr_minutes', 'tts_characters', 'storage_bytes', 'download_bytes'
    )),
    quantity        NUMERIC(14,4) NOT NULL CHECK (quantity >= 0),
    unit            TEXT NOT NULL,
    period_start    TIMESTAMPTZ NOT NULL,
    period_end      TIMESTAMPTZ NOT NULL,
    status          TEXT NOT NULL DEFAULT 'committed'
                    CHECK (status IN ('reserved', 'committed', 'released')),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_usage_records_user_period ON public.usage_records(user_id, period_start, metric_type, status);

-- ------------------------------------------------------------------------------
-- 3. Triggers (updated_at + automatic profile/free-subscription on Auth signup)
-- ------------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION public.set_updated_at()
RETURNS TRIGGER
LANGUAGE plpgsql
SET search_path = public
AS $$
BEGIN
    NEW.updated_at = NOW();
    RETURN NEW;
END;
$$;

DO $$
DECLARE
    tbl TEXT;
BEGIN
    FOREACH tbl IN ARRAY ARRAY[
        'plan_configs', 'profiles', 'subscriptions', 'projects',
        'uploaded_videos', 'video_jobs', 'translation_jobs', 'download_jobs'
    ] LOOP
        EXECUTE format('DROP TRIGGER IF EXISTS trg_%I_updated_at ON public.%I;', tbl, tbl);
        EXECUTE format(
            'CREATE TRIGGER trg_%I_updated_at BEFORE UPDATE ON public.%I '
            'FOR EACH ROW EXECUTE FUNCTION public.set_updated_at();',
            tbl, tbl
        );
    END LOOP;
END;
$$;

CREATE OR REPLACE FUNCTION public.handle_new_auth_user()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
    INSERT INTO public.profiles (id, email, full_name)
    VALUES (
        NEW.id,
        NEW.email,
        COALESCE(NULLIF(NEW.raw_user_meta_data->>'full_name', ''), split_part(NEW.email, '@', 1))
    )
    ON CONFLICT (id) DO NOTHING;

    INSERT INTO public.subscriptions (user_id, plan_code, status, current_period_start, current_period_end)
    VALUES (NEW.id, 'free', 'active', NOW(), NOW() + INTERVAL '30 days')
    ON CONFLICT DO NOTHING;

    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS on_auth_user_created ON auth.users;
CREATE TRIGGER on_auth_user_created
    AFTER INSERT ON auth.users
    FOR EACH ROW EXECUTE FUNCTION public.handle_new_auth_user();

-- ------------------------------------------------------------------------------
-- 4. Row-Level Security (RLS) on ALL 13 Tables
-- ------------------------------------------------------------------------------
ALTER TABLE public.plan_configs     ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.profiles         ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.subscriptions    ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.languages        ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.projects         ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.uploaded_videos  ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.video_jobs       ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.translation_jobs ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.subtitles        ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.generated_videos ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.audio_exports    ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.download_jobs    ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.usage_records    ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS plan_configs_read_all ON public.plan_configs;
CREATE POLICY plan_configs_read_all ON public.plan_configs
    FOR SELECT TO authenticated USING (is_active = TRUE);

DROP POLICY IF EXISTS languages_read_all ON public.languages;
CREATE POLICY languages_read_all ON public.languages
    FOR SELECT TO authenticated USING (is_enabled = TRUE);

DROP POLICY IF EXISTS profiles_self_select ON public.profiles;
CREATE POLICY profiles_self_select ON public.profiles
    FOR SELECT TO authenticated USING ((SELECT auth.uid()) = id);

DROP POLICY IF EXISTS profiles_self_update ON public.profiles;
CREATE POLICY profiles_self_update ON public.profiles
    FOR UPDATE TO authenticated
    USING ((SELECT auth.uid()) = id)
    WITH CHECK ((SELECT auth.uid()) = id);

DROP POLICY IF EXISTS projects_owner_all ON public.projects;
CREATE POLICY projects_owner_all ON public.projects
    FOR ALL TO authenticated
    USING ((SELECT auth.uid()) = user_id)
    WITH CHECK ((SELECT auth.uid()) = user_id);

DROP POLICY IF EXISTS uploaded_videos_owner_all ON public.uploaded_videos;
CREATE POLICY uploaded_videos_owner_all ON public.uploaded_videos
    FOR ALL TO authenticated
    USING ((SELECT auth.uid()) = user_id)
    WITH CHECK ((SELECT auth.uid()) = user_id);

-- Server-managed workflow tables: owner read-only (writes strictly via backend service_role)
DROP POLICY IF EXISTS subscriptions_owner_read ON public.subscriptions;
CREATE POLICY subscriptions_owner_read ON public.subscriptions
    FOR SELECT TO authenticated USING ((SELECT auth.uid()) = user_id);

DROP POLICY IF EXISTS video_jobs_owner_read ON public.video_jobs;
CREATE POLICY video_jobs_owner_read ON public.video_jobs
    FOR SELECT TO authenticated USING ((SELECT auth.uid()) = user_id);

DROP POLICY IF EXISTS translation_jobs_owner_read ON public.translation_jobs;
CREATE POLICY translation_jobs_owner_read ON public.translation_jobs
    FOR SELECT TO authenticated USING ((SELECT auth.uid()) = user_id);

DROP POLICY IF EXISTS subtitles_owner_read ON public.subtitles;
CREATE POLICY subtitles_owner_read ON public.subtitles
    FOR SELECT TO authenticated USING ((SELECT auth.uid()) = user_id);

DROP POLICY IF EXISTS generated_videos_owner_read ON public.generated_videos;
CREATE POLICY generated_videos_owner_read ON public.generated_videos
    FOR SELECT TO authenticated USING ((SELECT auth.uid()) = user_id);

DROP POLICY IF EXISTS audio_exports_owner_read ON public.audio_exports;
CREATE POLICY audio_exports_owner_read ON public.audio_exports
    FOR SELECT TO authenticated USING ((SELECT auth.uid()) = user_id);

DROP POLICY IF EXISTS download_jobs_owner_read ON public.download_jobs;
CREATE POLICY download_jobs_owner_read ON public.download_jobs
    FOR SELECT TO authenticated USING ((SELECT auth.uid()) = user_id);

DROP POLICY IF EXISTS usage_records_owner_read ON public.usage_records;
CREATE POLICY usage_records_owner_read ON public.usage_records
    FOR SELECT TO authenticated USING ((SELECT auth.uid()) = user_id);

-- ------------------------------------------------------------------------------
-- 5. Seed Configurable Plans & Priority v1 Languages (Idempotent)
-- ------------------------------------------------------------------------------
INSERT INTO public.plan_configs (
    plan_code, display_name, monthly_job_limit, monthly_minutes_limit,
    max_upload_size_mb, max_video_duration_sec, allowed_resolutions,
    allowed_device_presets, allowed_audio_formats, allow_subtitle_styling,
    allow_hardcoded_subs, allow_vtt_export, allow_diarization,
    allow_vocal_separation, allow_expanded_langs, queue_priority,
    retention_days, watermark_enabled, is_active
) VALUES
(
    'free', 'Free', 10, 30.00, 200, 600,
    '["360p","480p","720p"]'::jsonb,
    '["mobile","desktop"]'::jsonb,
    '["mp3","m4a"]'::jsonb,
    FALSE, FALSE, FALSE, FALSE, FALSE, FALSE, 'standard', 7, FALSE, TRUE
),
(
    'premium', 'Premium', 100, 300.00, 2048, 3600,
    '["360p","480p","720p","1080p","1440p","2160p"]'::jsonb,
    '["mobile","tablet","laptop","desktop","custom"]'::jsonb,
    '["mp3","wav","m4a","aac"]'::jsonb,
    TRUE, TRUE, TRUE, TRUE, TRUE, TRUE, 'priority', 30, FALSE, TRUE
)
ON CONFLICT (plan_code) DO NOTHING;

INSERT INTO public.languages (
    code, bcp47_code, name_english, name_native, script, is_indic,
    asr_supported, mt_supported, tts_supported, align_model_id,
    font_family, is_premium_only, is_enabled, sort_order
) VALUES
('en', 'en-US', 'English',   'English',  'Latn', FALSE, TRUE, TRUE, TRUE, NULL, 'Noto Sans', FALSE, TRUE, 1),
('hi', 'hi-IN', 'Hindi',     'हिन्दी',    'Deva', TRUE,  TRUE, TRUE, TRUE, NULL, 'Noto Sans Devanagari', FALSE, TRUE, 2),
('kn', 'kn-IN', 'Kannada',   'ಕನ್ನಡ',    'Knda', TRUE,  TRUE, TRUE, TRUE, NULL, 'Noto Sans Kannada', FALSE, TRUE, 3),
('ta', 'ta-IN', 'Tamil',     'தமிழ்',    'Taml', TRUE,  TRUE, TRUE, TRUE, NULL, 'Noto Sans Tamil', FALSE, TRUE, 4),
('te', 'te-IN', 'Telugu',    'తెలుగు',   'Telu', TRUE,  TRUE, TRUE, TRUE, NULL, 'Noto Sans Telugu', FALSE, TRUE, 5),
('ml', 'ml-IN', 'Malayalam', 'മലയാളം',   'Mlym', TRUE,  TRUE, TRUE, TRUE, NULL, 'Noto Sans Malayalam', TRUE, TRUE, 6),
('mr', 'mr-IN', 'Marathi',   'मराठी',    'Deva', TRUE,  TRUE, TRUE, TRUE, NULL, 'Noto Sans Devanagari', TRUE, TRUE, 7),
('bn', 'bn-IN', 'Bengali',   'বাংলা',    'Beng', TRUE,  TRUE, TRUE, TRUE, NULL, 'Noto Sans Bengali', TRUE, TRUE, 8)
ON CONFLICT (code) DO NOTHING;

-- ------------------------------------------------------------------------------
-- 6. Private Storage Bucket + Owner-Scoped RLS Policies
-- ------------------------------------------------------------------------------
INSERT INTO storage.buckets (id, name, public)
VALUES ('linguavision-private', 'linguavision-private', FALSE)
ON CONFLICT (id) DO UPDATE SET public = FALSE;

DROP POLICY IF EXISTS lv_storage_owner_select ON storage.objects;
CREATE POLICY lv_storage_owner_select ON storage.objects
    FOR SELECT TO authenticated
    USING (
        bucket_id = 'linguavision-private'
        AND (storage.foldername(name))[1] IN ('uploads', 'outputs', 'audio_exports', 'downloads')
        AND (storage.foldername(name))[2] = (SELECT auth.uid())::text
    );

DROP POLICY IF EXISTS lv_storage_owner_insert ON storage.objects;
CREATE POLICY lv_storage_owner_insert ON storage.objects
    FOR INSERT TO authenticated
    WITH CHECK (
        bucket_id = 'linguavision-private'
        AND (storage.foldername(name))[1] = 'uploads'
        AND (storage.foldername(name))[2] = (SELECT auth.uid())::text
    );

DROP POLICY IF EXISTS lv_storage_owner_delete ON storage.objects;
CREATE POLICY lv_storage_owner_delete ON storage.objects
    FOR DELETE TO authenticated
    USING (
        bucket_id = 'linguavision-private'
        AND (storage.foldername(name))[1] IN ('uploads', 'outputs', 'audio_exports', 'downloads')
        AND (storage.foldername(name))[2] = (SELECT auth.uid())::text
    );

-- ------------------------------------------------------------------------------
-- 7. Realtime Publication (video_jobs & download_jobs)
-- ------------------------------------------------------------------------------
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_publication WHERE pubname = 'supabase_realtime') THEN
        IF NOT EXISTS (
            SELECT 1 FROM pg_publication_tables
            WHERE pubname = 'supabase_realtime' AND schemaname = 'public' AND tablename = 'video_jobs'
        ) THEN
            ALTER PUBLICATION supabase_realtime ADD TABLE public.video_jobs;
        END IF;

        IF NOT EXISTS (
            SELECT 1 FROM pg_publication_tables
            WHERE pubname = 'supabase_realtime' AND schemaname = 'public' AND tablename = 'download_jobs'
        ) THEN
            ALTER PUBLICATION supabase_realtime ADD TABLE public.download_jobs;
        END IF;
    END IF;
END;
$$;
