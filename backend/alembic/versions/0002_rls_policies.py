"""Enable PostgreSQL Row-Level Security (RLS) policies on all tables."""

from alembic import op

revision = "0002_rls_policies"
down_revision = "0001_initial_schema"
branch_labels = None
depends_on = None

ALL_TABLES = [
    "plan_configs",
    "profiles",
    "subscriptions",
    "projects",
    "uploaded_videos",
    "video_jobs",
    "translation_jobs",
    "languages",
    "subtitles",
    "generated_videos",
    "audio_exports",
    "download_jobs",
    "usage_records",
]

OWNER_READ_ONLY_TABLES = [
    "subscriptions",
    "video_jobs",
    "translation_jobs",
    "subtitles",
    "generated_videos",
    "audio_exports",
    "download_jobs",
    "usage_records",
]

OWNER_RW_TABLES = ["projects", "uploaded_videos"]


def upgrade() -> None:
    for tbl in ALL_TABLES:
        op.execute(f"ALTER TABLE {tbl} ENABLE ROW LEVEL SECURITY;")

    # Compatible with Supabase (auth.uid()). On plain local Postgres without auth schema,
    # run migrations with supabase/auth role or install minimal auth.uid() stub before enabling.
    op.execute(
        """
        DO $$
        BEGIN
            IF EXISTS (SELECT 1 FROM pg_proc p JOIN pg_namespace n ON p.pronamespace = n.oid
                       WHERE n.nspname = 'auth' AND p.proname = 'uid') THEN
                EXECUTE 'CREATE POLICY profiles_self_select ON profiles FOR SELECT USING (auth.uid() = id)';
                EXECUTE 'CREATE POLICY profiles_self_update ON profiles FOR UPDATE USING (auth.uid() = id)';
                EXECUTE 'CREATE POLICY languages_read_all ON languages FOR SELECT TO authenticated USING (is_enabled = TRUE)';
                EXECUTE 'CREATE POLICY plan_configs_read_all ON plan_configs FOR SELECT TO authenticated USING (is_active = TRUE)';
            END IF;
        END $$;
        """
    )

    for tbl in OWNER_RW_TABLES:
        op.execute(
            f"""
            DO $$
            BEGIN
                IF EXISTS (SELECT 1 FROM pg_proc p JOIN pg_namespace n ON p.pronamespace = n.oid
                           WHERE n.nspname = 'auth' AND p.proname = 'uid') THEN
                    EXECUTE 'CREATE POLICY {tbl}_owner_all ON {tbl} FOR ALL USING (auth.uid() = user_id) WITH CHECK (auth.uid() = user_id)';
                END IF;
            END $$;
            """
        )

    for tbl in OWNER_READ_ONLY_TABLES:
        op.execute(
            f"""
            DO $$
            BEGIN
                IF EXISTS (SELECT 1 FROM pg_proc p JOIN pg_namespace n ON p.pronamespace = n.oid
                           WHERE n.nspname = 'auth' AND p.proname = 'uid') THEN
                    EXECUTE 'CREATE POLICY {tbl}_owner_read ON {tbl} FOR SELECT USING (auth.uid() = user_id)';
                END IF;
            END $$;
            """
        )


def downgrade() -> None:
    for tbl in ALL_TABLES:
        op.execute(f"ALTER TABLE {tbl} DISABLE ROW LEVEL SECURITY;")
