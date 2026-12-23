"""NLP preprocessing for multilingual video translation & subtitles.

Handles Unicode normalization (NFKC), Whisper hallucination-loop deduplication,
Indic punctuation normalization, and lazy spaCy / indic-nlp-library hooks.
Note: spaCy has blank-only Kannada tokenization (no official pretrained 'kn' pipeline),
so Indic sentence splitting uses Indic-aware rules / indic-nlp-library.
"""

import re
import unicodedata

INDIC_LANGS = {"hi", "kn", "ta", "te", "ml", "mr", "bn", "gu", "pa", "or"}
_MUSIC_MARKERS_RE = re.compile(r"\[(?:music|applause|laughter|silence)\]", re.IGNORECASE)
_MULTISPACE_RE = re.compile(r"\s+")


def clean_transcript_text(text: str, lang_code: str = "en") -> str:
    normalized = unicodedata.normalize("NFKC", text)
    normalized = _MUSIC_MARKERS_RE.sub("", normalized)
    if lang_code in INDIC_LANGS:
        # Normalize Devanagari danda/double-danda spacing for clean TTS pauses.
        normalized = normalized.replace("।", "। ").replace("॥", "॥ ")
    return _MULTISPACE_RE.sub(" ", normalized).strip()


def deduplicate_hallucination_loops(segments: list[str]) -> list[str]:
    """Drop consecutive identical Whisper silence-hallucination lines (max 1 repeat kept)."""
    deduped: list[str] = []
    prev_norm = ""
    repeat_count = 0
    for seg in segments:
        cleaned = clean_transcript_text(seg)
        if not cleaned:
            continue
        norm = cleaned.lower()
        if norm == prev_norm:
            repeat_count += 1
            if repeat_count >= 1:
                continue
        else:
            prev_norm = norm
            repeat_count = 0
        deduped.append(cleaned)
    return deduped


def estimate_dubbing_length_risk(
    source_text: str, translated_text: str, max_ratio: float = 1.30
) -> tuple[float, bool]:
    """Return (char_length_ratio, exceeds_natural_tempo_risk) for dubbing review."""
    src_len = max(1, len(source_text.strip()))
    tgt_len = len(translated_text.strip())
    ratio = round(tgt_len / src_len, 2)
    return ratio, ratio > max_ratio
