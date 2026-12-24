"""Pure retry-eligibility & history helpers for video_jobs (stdlib-only)."""

from datetime import UTC, datetime
from typing import Any

MAX_JOB_RETRIES = 3
ELIGIBLE_RETRY_STATUSES = frozenset({"failed", "cancelled"})


def evaluate_retry_eligibility(
    status: str,
    retry_count: int,
    max_retries: int = MAX_JOB_RETRIES,
) -> tuple[bool, str | None]:
    """Allow retry only for failed/cancelled jobs within retry cap (prevents concurrency)."""
    if status not in ELIGIBLE_RETRY_STATUSES:
        return (
            False,
            f"Job in status '{status}' cannot be retried; only failed or cancelled jobs qualify.",
        )
    if retry_count >= max_retries:
        return (
            False,
            f"Maximum retry limit ({max_retries}) reached for this job.",
        )
    return True, None


def record_retry_attempt(
    pipeline_options: dict[str, Any] | None,
    previous_error_code: str | None,
    previous_error_message: str | None,
) -> tuple[dict[str, Any], int]:
    """Increment retry_count & append previous failure info inside pipeline_options JSONB."""
    opts = dict(pipeline_options or {})
    current_count = int(opts.get("retry_count", 0))
    history = list(opts.get("retry_history", []))
    history.append(
        {
            "attempt": current_count + 1,
            "previous_error_code": previous_error_code,
            "previous_error_message": (previous_error_message or "")[:300],
            "retried_at": datetime.now(UTC).isoformat(),
        }
    )
    new_count = current_count + 1
    opts["retry_count"] = new_count
    opts["retry_history"] = history[-10:]
    return opts, new_count
