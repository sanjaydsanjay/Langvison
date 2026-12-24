"""Security & license-guard unit tests (run cleanly in CI with requirements-api)."""

import unittest

try:
    import httpx  # noqa: F401

    from app.core.exceptions import AppError
    from app.core.ssrf import is_ip_blocked_value, validate_safe_external_url
    from app.core.storage import (
        create_presigned_put,
        sanitize_filename,
        validate_storage_key_owner,
    )
    from app.modules.ai_providers.interfaces import enforce_commercial_license_guard
    from app.modules.uploads.magic_bytes import (
        detect_container_from_magic,
        validate_declared_upload,
        validate_magic_bytes,
    )

    DEPS_AVAILABLE = True
except ImportError:
    DEPS_AVAILABLE = False


@unittest.skipUnless(DEPS_AVAILABLE, "Requires fastapi/httpx/pydantic-settings from CI env")
class TestSecurityAndLicenseGuards(unittest.TestCase):
    def test_ssrf_blocks_private_loopback_metadata_and_allows_public(self) -> None:
        for blocked in (
            "127.0.0.1",
            "10.0.0.1",
            "172.16.5.1",
            "192.168.1.10",
            "169.254.169.254",
            "100.64.0.1",
            "198.18.0.1",
            "192.0.2.1",
            "::1",
            "::ffff:127.0.0.1",
            "::ffff:169.254.169.254",
            "fc00::1",
        ):
            self.assertTrue(is_ip_blocked_value(blocked), f"Should block {blocked}")
        self.assertFalse(is_ip_blocked_value("93.184.216.34"))

    def test_ssrf_blocks_bad_schemes_localhost_and_credentials(self) -> None:
        for bad_url in (
            "file:///etc/passwd",
            "ftp://example.com/video.mp4",
            "http://localhost/video.mp4",
            "https://metadata.google.internal/computeMetadata/v1/",
            "https://user:pass@93.184.216.34/video.mp4",
        ):
            with self.assertRaises(AppError):
                validate_safe_external_url(bad_url)

    def test_path_traversal_sanitizer_and_storage_ownership(self) -> None:
        self.assertEqual(sanitize_filename("../../etc/passwd.mp4"), "passwd.mp4")
        self.assertEqual(sanitize_filename("C:\\evil\\clip\x00.mp4"), "clip.mp4")
        validate_storage_key_owner("outputs/user-123/job-1/video.mp4", "user-123")
        with self.assertRaises(AppError):
            validate_storage_key_owner("outputs/other-user/job-1/video.mp4", "user-123")
        with self.assertRaises(AppError):
            validate_storage_key_owner("outputs/user-123/../other/video.mp4", "user-123")
        with self.assertRaises(AppError):
            validate_storage_key_owner("intermediate/user-123/chunk.wav", "user-123")
        for bad_put_key in ("outputs/user-123/x.mp4", "uploads/../other/x.mp4", "uploads\\x.mp4"):
            with self.assertRaises(AppError):
                create_presigned_put(bad_put_key, "video/mp4")

    def test_upload_extension_size_and_magic_bytes(self) -> None:
        self.assertEqual(
            validate_declared_upload("lecture.mp4", "VIDEO/MP4", 1024, max_mb=100),
            ".mp4",
        )
        with self.assertRaises(AppError):
            validate_declared_upload("malware.exe", "video/mp4", 1024, max_mb=100)
        with self.assertRaises(AppError):
            validate_declared_upload("huge.mp4", "video/mp4", 200 * 1024 * 1024, max_mb=100)
        self.assertEqual(
            detect_container_from_magic(b"\x00\x00\x00\x20ftypisom\x00\x00"),
            "video/mp4",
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
        enforce_commercial_license_guard("indictrans2")
        enforce_commercial_license_guard("indic_parler_tts")


if __name__ == "__main__":
    unittest.main()
