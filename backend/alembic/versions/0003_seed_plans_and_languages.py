"""Seed configurable plan_configs (free/premium) and v1 priority languages."""

from alembic import op

revision = "0003_seed_plans_and_languages"
down_revision = "0002_rls_policies"
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.execute(
        """
        INSERT INTO plan_configs (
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
        """
    )

    op.execute(
        """
        INSERT INTO languages (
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
        """
    )


def downgrade() -> None:
    op.execute("DELETE FROM languages WHERE code IN ('en','hi','kn','ta','te','ml','mr','bn');")
    op.execute("DELETE FROM plan_configs WHERE plan_code IN ('free','premium');")
