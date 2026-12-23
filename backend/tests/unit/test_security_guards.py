"""Security & license-guard unit tests (run cleanly in CI with requirements-api)."""

import unittest

try:
    import httpx  # noqa: F401

    from app.core.exceptions import AppError
    from app.core.ssrf import is_ip_blocked_value
    from app.modules.ai_providers.interfaces import enforce_commercial_license_guard
    from app.modules.uploads.magic_bytes import (
        detect_container_from_magic,
        validate_magic_bytes,
    )

    DEPS_AVAILABLE = True
except ImportError:
    DEPS_AVAILABLE = False


@unittest.skipUnless(DEPS_AVAILABLE, "Requires fastapi/httpx/pydantic-settings from CI env")
class TestSecurityAndLicenseGuards(unittest.TestCase):
    def test_ssrf_blocks_private_loopback_metadata_and_allows_public(self) -> None:
        for blocked in ("127.0.0.1", "10.0.0.1", "172.16.5.1", "192.168.1.10", "169.254.169.254"):
            self.assertTrue(is_ip_blocked_value(blocked), f"Should block {blocked}")
        self.assertFalse(is_ip_blocked_value("93.184.216.34"))

    def test_magic_bytes_detect_valid_containers_and_reject_spoofed(self) -> None:
        self.assertEqual(
            detect_container_from_magic(b"\x00\x00\x00\x20ftypisom\x00\x00"), "video/mp4"
        )
        self.assertEqual(
            detect_container_from_magic(b"\x00\x00\x00\x20ftypqt  \x00\x00"),
            "video/quicktime",
        )
        self.assertEqual(
            detect_container_from_magic(b"\x1a\x45\xdf\xa3" + b"webm" + b"\x00" * 16),
            "video/webm",
        )
        with self.assertRaises(AppError):
            validate_magic_bytes(b"\x89PNG\r\n\x1a\n" + b"\x00" * 16, "video/mp4")

    def test_license_guard_blocks_non_commercial_models_by_default(self) -> None:
        for blocked_model in ("nllb-200", "seamless-m4t", "xtts-v2"):
            with self.assertRaises(AppError):
                enforce_commercial_license_guard(blocked_model)
        # Commercial-safe defaults pass cleanly.
        enforce_commercial_license_guard("indictrans2")
        enforce_commercial_license_guard("indic_parler_tts")


if __name__ == "__main__":
    unittest.main()
