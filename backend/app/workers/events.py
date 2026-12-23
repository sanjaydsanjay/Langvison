import json
import time
from typing import Any

import redis

from app.core.config import get_settings


class ThrottledJobEventPublisher:
    """Publish real Celery worker progress events to Redis Pub/Sub (max 2 Hz)."""

    def __init__(self, job_id: str, min_interval_sec: float = 0.5) -> None:
        self.channel = f"job_events:{job_id}"
        self.min_interval_sec = min_interval_sec
        self._last_sent = 0.0
        self._client = redis.from_url(get_settings().redis_url, decode_responses=True)

    def publish(self, event_type: str, payload: dict[str, Any], force: bool = False) -> None:
        now = time.monotonic()
        if not force and (now - self._last_sent) < self.min_interval_sec:
            return
        self._last_sent = now
        frame = {"type": event_type, **payload}
        self._client.publish(self.channel, json.dumps(frame))
