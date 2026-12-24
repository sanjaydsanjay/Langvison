"""Pure-Python unit tests for Phase 5 retry eligibility & canonical WebSocket states."""

import unittest

from app.modules.video_jobs.retry import (
    evaluate_retry_eligibility,
    record_retry_attempt,
)
from app.modules.ws.states import to_canonical_job_state


class TestJobRetryPolicy(unittest.TestCase):
    def test_allows_retry_for_failed_and_cancelled_under_cap(self) -> None:
        self.assertEqual(evaluate_retry_eligibility("failed", 0), (True, None))
        self.assertEqual(evaluate_retry_eligibility("cancelled", 2), (True, None))

    def test_blocks_concurrent_or_completed_retry(self) -> None:
        for status in ("queued", "probing", "rendering", "completed"):
            ok, reason = evaluate_retry_eligibility(status, 0)
            self.assertFalse(ok, f"Expected retry blocked for {status}")
            self.assertIsNotNone(reason)

    def test_blocks_when_max_retries_reached(self) -> None:
        ok, reason = evaluate_retry_eligibility("failed", 3, max_retries=3)
        self.assertFalse(ok)
        self.assertIn("maximum retry limit", (reason or "").lower())

    def test_record_retry_attempt_increments_and_preserves_history(self) -> None:
        opts, count = record_retry_attempt({}, "RENDER_FAILED", "FFmpeg exit 1")
        self.assertEqual(count, 1)
        self.assertEqual(opts["retry_count"], 1)
        self.assertEqual(opts["retry_history"][0]["previous_error_code"], "RENDER_FAILED")

        opts2, count2 = record_retry_attempt(opts, "TIMEOUT", "Process timed out")
        self.assertEqual(count2, 2)
        self.assertEqual(len(opts2["retry_history"]), 2)


class TestCanonicalWebSocketStates(unittest.TestCase):
    def test_maps_all_required_canonical_states(self) -> None:
        self.assertEqual(to_canonical_job_state("queued"), "queued")
        self.assertEqual(to_canonical_job_state("pending_upload"), "uploading")
        self.assertEqual(to_canonical_job_state("uploading_output"), "uploading")
        self.assertEqual(to_canonical_job_state("probing"), "processing")
        self.assertEqual(to_canonical_job_state("rendering"), "processing")
        self.assertEqual(to_canonical_job_state("completed"), "completed")
        self.assertEqual(to_canonical_job_state("failed"), "failed")
        self.assertEqual(to_canonical_job_state("cancelled"), "cancelled")


if __name__ == "__main__":
    unittest.main()
