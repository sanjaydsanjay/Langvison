"""Create all 12 core LinguaVision AI tables + plan_configs, indexes, and triggers."""

from alembic import op

from app.db.base import Base
from app.db import models  # noqa: F401

revision = "0001_initial_schema"
down_revision = None
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.execute('CREATE EXTENSION IF NOT EXISTS "pgcrypto";')
    bind = op.get_bind()
    Base.metadata.create_all(bind=bind)

    # Partial unique indexes documented in docs/DATABASE_DESIGN.md
    op.execute(
        """
        CREATE UNIQUE INDEX IF NOT EXISTS uq_active_subscription_per_user
            ON subscriptions(user_id) WHERE status IN ('active', 'trialing');
        """
    )
    op.execute(
        """
        CREATE UNIQUE INDEX IF NOT EXISTS uq_video_jobs_idempotency
            ON video_jobs(user_id, idempotency_key) WHERE idempotency_key IS NOT NULL;
        """
    )

    op.execute(
        """
        CREATE OR REPLACE FUNCTION set_updated_at()
        RETURNS TRIGGER AS $$
        BEGIN
            NEW.updated_at = NOW();
            RETURN NEW;
        END;
        $$ LANGUAGE plpgsql;
        """
    )
    for tbl in (
        "plan_configs",
        "profiles",
        "subscriptions",
        "projects",
        "uploaded_videos",
        "video_jobs",
        "translation_jobs",
        "download_jobs",
    ):
        op.execute(f"DROP TRIGGER IF EXISTS trg_{tbl}_updated_at ON {tbl};")
        op.execute(
            f"CREATE TRIGGER trg_{tbl}_updated_at BEFORE UPDATE ON {tbl} "
            "FOR EACH ROW EXECUTE FUNCTION set_updated_at();"
        )


def downgrade() -> None:
    bind = op.get_bind()
    Base.metadata.drop_all(bind=bind)
    op.execute("DROP FUNCTION IF EXISTS set_updated_at();")
