import unicodedata


def normalize_caption_text(text: str) -> str:
    """Normalize Unicode (NFKC) and collapse redundant whitespace without breaking Indic ligatures."""
    cleaned = unicodedata.normalize("NFKC", text)
    return " ".join(cleaned.split())


def wrap_subtitle_lines(text: str, max_chars_per_line: int = 42, max_lines: int = 2) -> str:
    """Wrap subtitle text cleanly at word boundaries preserving Kannada/Indic words intact."""
    cleaned = normalize_caption_text(text)
    if not cleaned or len(cleaned) <= max_chars_per_line:
        return cleaned

    words = cleaned.split(" ")
    lines: list[str] = []
    current = ""

    for word in words:
        candidate = word if not current else f"{current} {word}"
        if len(candidate) <= max_chars_per_line or not current:
            current = candidate
        else:
            lines.append(current)
            current = word
            if len(lines) == max_lines - 1:
                break

    # Append any remaining words to the last allowed line rather than silently dropping text.
    consumed = len(" ".join(lines).split()) if lines else 0
    remaining_words = words[consumed:]
    if remaining_words:
        lines.append(" ".join(remaining_words))
    elif current and len(lines) < max_lines:
        lines.append(current)

    return "\n".join(lines[:max_lines])


def check_reading_speed_cps(text: str, duration_sec: float, is_indic: bool = False) -> tuple[float, bool]:
    """Return (chars_per_sec, is_within_target) for subtitle readability checks."""
    if duration_sec <= 0:
        return (0.0, False)
    compact = normalize_caption_text(text)
    cps = round(len(compact) / duration_sec, 2)
    target = 12.0 if is_indic else 17.0
    return (cps, cps <= target)
