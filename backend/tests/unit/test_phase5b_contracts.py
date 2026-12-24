"""Offline stdlib-only unit tests for Phase 5B validation, retry, and WS state helpers."""

import unittest

from app.modules.video_jobs.retry import (
    evaluate_retry_eligibility,
    record_retry_attempt,
)
from app.modules.video_jobs.validation import (
    can_delete_video_job,
    validate_job_language_and_formats,
)
from app.modules.ws.states import to_canonical_job_state


class TestJobValidationHelpers(unittest.TestCase):
    def test_requires_target_languages_only_for_enabled_features(self) -> None:
        self.assertEqual(
            validate_job_language_and_formats(False, None, False, None, None),
            (True, None),
        )
        ok, err = validate_job_language_and_formats(True, None, False, None, None)
        self.assertFalse(ok)
        self.assertIn("target_voice_lang", err or "")

        ok2, err2 = validate_job_language_and_formats(False, None, True, "   ", ["srt"])
        self.assertFalse(ok2)
        self.assertIn("target_subtitle_lang", err2 or "")

    def test_validates_subtitle_formats_allowlist(self) -> None:
        self.assertEqual(
            validate_job_language_and_formats(False, None, True, "kn", ["SRT", "vtt", "ass"]),
            (True, None),
        )
        ok_empty, _ = validate_job_language_and_formats(False, None, True, "kn", [])
        self.assertFalse(ok_empty)
        ok_bad, err_bad = validate_job_language_and_formats(False, None, True, "kn", ["srt", "txt"])
        self.assertFalse(ok_bad)
        self.assertIn("txt", err_bad or "")

    def test_delete_allowed_only_for_terminal_job_statuses(self) -> None:
        for terminal in ("completed", "failed", "cancelled"):
            self.assertEqual(can_delete_video_job(terminal), (True, None))
        for active in ("queued", "probing", "transcribing", "rendering", "uploading_output"):
            ok, reason = can_delete_video_job(active)
            self.assertFalse(ok, f"Expected delete blocked for {active}")
            self.assertIsNotNone(reason)


class TestRetryAndStateEdgeCases(unittest.TestCase):
    def test_retry_history_caps_at_ten_and_truncates_error_message(self) -> None:
        opts: dict = {}
        long_msg = "x" * 600
        for idx in range(12):
            opts, count = record_retry_attempt(opts, f"ERR_{idx}", long_msg)
            self.assertEqual(count, idx + 1)
        self.assertEqual(len(opts["retry_history"]), 10)
        self.assertEqual(len(opts["retry_history"][-1]["previous_error_message"]), 300)
        ok, _ = evaluate_retry_eligibility("failed", 5, max_retries=3)
        self.assertFalse(ok)

    def test_canonical_state_mapping_covers_upload_and_processing_variants(self) -> None:
        for upload_state in ("pending_upload", "uploaded", "uploading_output"):
            self.assertEqual(to_canonical_job_state(upload_state), "uploading")
        for proc_state in ("probing", "transcribing", "synthesizing_tts", "generating_subtitles"):
            self.assertEqual(to_canonical_job_state(proc_state), "processing")


if __name__ == "__main__":
    unittest.main()
