"""Pure job & output validation helpers (stdlib-only for offline unit tests)."""

ALLOWED_SUBTITLE_FORMATS = frozenset({"srt", "vtt", "ass"})
TERMINAL_JOB_STATUSES = frozenset({"completed", "failed", "cancelled"})


def validate_job_language_and_formats(
    enable_voice_translation: bool,
    target_voice_lang: str | None,
    enable_subtitles: bool,
    target_subtitle_lang: str | None,
    subtitle_formats: list[str] | None,
) -> tuple[bool, str | None]:
    """Verify required target language codes & permitted subtitle formats."""
    if enable_voice_translation and not (target_voice_lang and target_voice_lang.strip()):
        return False, "target_voice_lang is required when enable_voice_translation is true."
    if enable_subtitles:
        if not (target_subtitle_lang and target_subtitle_lang.strip()):
            return False, "target_subtitle_lang is required when enable_subtitles is true."
        formats = subtitle_formats if subtitle_formats is not None else ["srt"]
        if not formats:
            return False, "At least one subtitle format (srt, vtt, ass) is required."
        invalid = [f for f in formats if f.lower() not in ALLOWED_SUBTITLE_FORMATS]
        if invalid:
            return (
                False,
                f"Unsupported subtitle format(s): {', '.join(invalid)}. Allowed: srt, vtt, ass.",
            )
    return True, None


def can_delete_video_job(status: str) -> tuple[bool, str | None]:
    """Allow deleting only terminal jobs to avoid racing active Celery workers."""
    if status not in TERMINAL_JOB_STATUSES:
        return (
            False,
            f"Cannot delete job in active status '{status}'. "
            "Cancel it first and wait for completion.",
        )
    return True, None
