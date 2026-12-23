from app.core.exceptions import AppError

ALLOWED_VIDEO_MIMES = {
    "video/mp4",
    "video/webm",
    "video/quicktime",
    "video/x-matroska",
}

ALLOWED_VIDEO_EXTENSIONS = {".mp4", ".webm", ".mov", ".mkv"}


def detect_container_from_magic(header: bytes) -> str | None:
    """Inspect leading bytes of an uploaded video to defend against spoofed extensions."""
    if len(header) < 12:
        return None
    # ISO BMFF (MP4 / MOV) carries 'ftyp' at byte offset 4..8.
    if header[4:8] == b"ftyp":
        brand = header[8:12]
        if brand == b"qt  ":
            return "video/quicktime"
        return "video/mp4"
    # EBML header (Matroska / WebM): 1A 45 DF A3
    if header[:4] == b"\x1a\x45\xdf\xa3":
        if b"webm" in header[:64].lower():
            return "video/webm"
        return "video/x-matroska"
    return None


def validate_magic_bytes(header: bytes, declared_mime: str) -> str:
    detected = detect_container_from_magic(header)
    if detected is None:
        raise AppError(
            code="UNSUPPORTED_MEDIA_TYPE",
            message=(
                "Uploaded file header does not match a permitted video container "
                "(MP4, WebM, MOV, MKV)."
            ),
            status_code=415,
            details={"declared_mime": declared_mime},
        )
    return detected


def validate_declared_upload(
    filename: str, mime_type: str, file_size_bytes: int, max_mb: int
) -> str:
    lower_name = filename.lower()
    ext = ""
    if "." in lower_name:
        ext = "." + lower_name.rsplit(".", 1)[1]
    if ext not in ALLOWED_VIDEO_EXTENSIONS:
        raise AppError(
            code="UNSUPPORTED_MEDIA_TYPE",
            message=f"File extension '{ext or 'none'}' is not allowed. Use MP4, WebM, MOV, or MKV.",
            status_code=415,
        )
    if mime_type.lower() not in ALLOWED_VIDEO_MIMES:
        raise AppError(
            code="UNSUPPORTED_MEDIA_TYPE",
            message=f"MIME type '{mime_type}' is not allowed.",
            status_code=415,
        )
    max_bytes = max_mb * 1024 * 1024
    if file_size_bytes <= 0 or file_size_bytes > max_bytes:
        raise AppError(
            code="FILE_TOO_LARGE",
            message=f"File size must be between 1 byte and {max_mb} MB for your plan.",
            status_code=413,
            details={"max_mb": max_mb, "file_size_bytes": file_size_bytes},
        )
    return ext
