"""Quota reservation, commit, and release helpers for usage_records."""

from dataclasses import dataclass
from decimal import Decimal


@dataclass(frozen=True)
class QuotaSnapshot:
    jobs_used: int
    jobs_limit: int
    minutes_used: Decimal
    minutes_limit: Decimal


def evaluate_quota_allowance(
    snapshot: QuotaSnapshot,
    estimated_minutes: Decimal,
) -> tuple[bool, str | None]:
    """Pure check verifying remaining jobs and minutes before enqueueing a job."""
    if snapshot.jobs_used + 1 > snapshot.jobs_limit:
        return (
            False,
            f"Monthly job limit reached ({snapshot.jobs_used}/{snapshot.jobs_limit}).",
        )
    if snapshot.minutes_used + estimated_minutes > snapshot.minutes_limit:
        return (
            False,
            (
                f"Estimated {estimated_minutes} min exceeds remaining quota "
                f"({snapshot.minutes_limit - snapshot.minutes_used} min left)."
            ),
        )
    return True, None
