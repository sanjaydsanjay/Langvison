from celery import Celery

from app.core.config import get_settings

settings = get_settings()

celery_app = Celery(
    "linguavision",
    broker=settings.redis_url,
    backend=settings.redis_url,
    include=["app.workers.tasks"],
)

celery_app.conf.update(
    task_serializer="json",
    accept_content=["json"],
    result_serializer="json",
    timezone="UTC",
    enable_utc=True,
    task_track_started=True,
    task_acks_late=True,
    worker_prefetch_multiplier=1,
    task_routes={
        "app.workers.tasks.probe_video_task": {"queue": "media_cpu"},
        "app.workers.tasks.audio_extract_task": {"queue": "media_cpu"},
        "app.workers.tasks.download_authorized_media_task": {"queue": "downloads"},
        "app.workers.tasks.ingest_authorized_url_upload_task": {"queue": "downloads"},
    },
    beat_schedule={
        "cleanup-orphaned-uploads-hourly": {
            "task": "app.workers.tasks.cleanup_orphaned_uploads_task",
            "schedule": 3600.0,
        }
    },
)
