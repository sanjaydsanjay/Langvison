"""Pluggable AI/NLP provider interfaces & license guardrails (Phase 3 contracts).

Zero fake AI outputs: unconfigured providers raise explicit ProviderNotConfiguredError.
Non-commercial models (CC-BY-NC 4.0 / CPML) are blocked unless explicitly allowed.
"""

from abc import ABC, abstractmethod
from dataclasses import dataclass

# Audited per docs/TECH_STACK.md Section 4
NON_COMMERCIAL_MODELS = {
    "nllb-200": "Meta NLLB-200 weights are CC-BY-NC 4.0 (non-commercial).",
    "seamless-m4t": "Meta SeamlessM4T weights are CC-BY-NC 4.0 (non-commercial).",
    "xtts-v2": "Coqui XTTS-v2 is CPML (non-commercial) and lacks native Kannada support.",
}


@dataclass(frozen=True)
class TranscriptSegment:
    start_sec: float
    end_sec: float
    text: str
    speaker_id: str | None = None


@dataclass(frozen=True)
class ASRResult:
    detected_language: str
    confidence: float
    segments: list[TranscriptSegment]
    alignment_mode: str  # word_aligned | segment_fallback


def enforce_commercial_license_guard(model_key: str) -> None:
    from app.core.config import get_settings
    from app.core.exceptions import AppError

    s = get_settings()
    reason = NON_COMMERCIAL_MODELS.get(model_key.lower())
    if reason and not s.allow_non_commercial_models:
        raise AppError(
            code="FORBIDDEN",
            message=f"Model '{model_key}' blocked by license policy: {reason}",
            status_code=403,
        )


class ASRProvider(ABC):
    @abstractmethod
    def transcribe(
        self, audio_wav_16k_path: str, language_hint: str | None = None
    ) -> ASRResult: ...


class TranslationProvider(ABC):
    @abstractmethod
    def translate_segments(
        self, segments: list[str], source_lang: str, target_lang: str
    ) -> list[str]: ...


class TTSProvider(ABC):
    @abstractmethod
    def synthesize(
        self,
        text: str,
        language_code: str,
        output_wav_path: str,
        voice_style: str = "neutral",
    ) -> None: ...


class SeparationProvider(ABC):
    @abstractmethod
    def separate(self, input_audio_path: str, output_dir: str) -> tuple[str, str]: ...


class DiarizationProvider(ABC):
    @abstractmethod
    def diarize(self, audio_wav_path: str) -> list[tuple[float, float, str]]: ...


def get_asr_provider() -> ASRProvider:
    from app.core.config import get_settings
    from app.core.exceptions import ProviderNotConfiguredError

    name = get_settings().asr_provider
    if name == "none":
        raise ProviderNotConfiguredError(
            "ASR", "Set ASR_PROVIDER=faster_whisper on worker-ai (Phase 3)."
        )
    raise ProviderNotConfiguredError("ASR", f"Adapter '{name}' is not installed in this container.")


def get_translation_provider() -> TranslationProvider:
    from app.core.config import get_settings
    from app.core.exceptions import ProviderNotConfiguredError

    name = get_settings().translation_provider
    enforce_commercial_license_guard(name)
    if name == "none":
        raise ProviderNotConfiguredError(
            "Translation", "Set TRANSLATION_PROVIDER=indictrans2 on worker-ai (Phase 3)."
        )
    raise ProviderNotConfiguredError(
        "Translation", f"Adapter '{name}' is not installed in this container."
    )


def get_tts_provider() -> TTSProvider:
    from app.core.config import get_settings
    from app.core.exceptions import ProviderNotConfiguredError

    name = get_settings().tts_provider
    enforce_commercial_license_guard(name)
    if name == "none":
        raise ProviderNotConfiguredError(
            "TTS", "Set TTS_PROVIDER=indic_parler_tts or Cloud TTS credentials (Phase 3)."
        )
    raise ProviderNotConfiguredError("TTS", f"Adapter '{name}' is not installed in this container.")
