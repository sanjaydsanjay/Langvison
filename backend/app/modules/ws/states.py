"""Canonical WebSocket state mapping (zero artificial progress)."""

_CANONICAL_STATE_MAP: dict[str, str] = {
    "queued": "queued",
    "pending_upload": "uploading",
    "uploaded": "uploading",
    "uploading_output": "uploading",
    "completed": "completed",
    "failed": "failed",
    "cancelled": "cancelled",
}


def to_canonical_job_state(raw_status: str) -> str:
    """Map granular pipeline statuses onto canonical states.

    Canonical states: queued | uploading | processing | completed | failed | cancelled.
    """
    return _CANONICAL_STATE_MAP.get(raw_status, "processing")
