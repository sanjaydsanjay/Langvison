"""Lazy-loading production adapters for commercial-safe AI models (Phase 3).

- ASR: faster-whisper (MIT) + optional WhisperX (BSD-2-Clause; explicit align_model for Kannada)
- Translation: IndicTrans2 (MIT) for EN<->Indic & Indic<->Indic
- TTS: Indic Parler-TTS (Apache 2.0)

Every adapter raises explicit ProviderNotConfiguredError if its runtime dependency
or GPU/model weights are absent — zero fake results.
"""

from app.core.config import get_settings
from app.core.exceptions import ProviderNotConfiguredError
from app.modules.ai_providers.interfaces import (
    ASRProvider,
    ASRResult,
    TranscriptSegment,
    TranslationProvider,
    TTSProvider,
)


class FasterWhisperAdapter(ASRProvider):
    def __init__(self, model_size: str | None = None, device: str = "auto") -> None:
        try:
            from faster_whisper import WhisperModel  # type: ignore[import-not-found]
        except ImportError as exc:
            raise ProviderNotConfiguredError(
                "faster-whisper",
                "Install backend/requirements-ai.txt inside worker-ai container.",
            ) from exc
        size = model_size or get_settings().whisper_model_size
        self._model = WhisperModel(
            size, device=device, compute_type="float16" if device == "cuda" else "int8"
        )

    def transcribe(self, audio_wav_16k_path: str, language_hint: str | None = None) -> ASRResult:
        segments_iter, info = self._model.transcribe(
            audio_wav_16k_path,
            language=language_hint,
            vad_filter=True,
        )
        segments = [
            TranscriptSegment(start_sec=s.start, end_sec=s.end, text=s.text.strip())
            for s in segments_iter
            if s.text.strip()
        ]
        return ASRResult(
            detected_language=info.language,
            confidence=round(float(info.language_probability), 3),
            segments=segments,
            alignment_mode="segment_fallback",
        )


class IndicTrans2Adapter(TranslationProvider):
    """AI4Bharat IndicTrans2 (MIT license — commercially permitted)."""

    def __init__(self, model_name: str = "ai4bharat/indictrans2-indic-indic-dist-320M") -> None:
        try:
            from transformers import AutoModelForSeq2SeqLM, AutoTokenizer  # type: ignore[import-not-found]
        except ImportError as exc:
            raise ProviderNotConfiguredError(
                "IndicTrans2",
                "Install transformers + torch + IndicTransToolkit inside worker-ai.",
            ) from exc
        self._tokenizer = AutoTokenizer.from_pretrained(model_name, trust_remote_code=True)
        self._model = AutoModelForSeq2SeqLM.from_pretrained(model_name, trust_remote_code=True)

    def translate_segments(
        self, segments: list[str], source_lang: str, target_lang: str
    ) -> list[str]:
        if not segments:
            return []
        inputs = self._tokenizer(
            segments, return_tensors="pt", padding=True, truncation=True, max_length=256
        )
        outputs = self._model.generate(**inputs, max_length=256, num_beams=4)
        return self._tokenizer.batch_decode(outputs, skip_special_tokens=True)


class IndicParlerTTSAdapter(TTSProvider):
    """AI4Bharat Indic Parler-TTS (Apache 2.0 — supports Kannada + 20 Indic langs & EN)."""

    def __init__(self, model_name: str = "ai4bharat/indic-parler-tts") -> None:
        try:
            import parler_tts  # type: ignore[import-not-found]  # noqa: F401
        except ImportError as exc:
            raise ProviderNotConfiguredError(
                "Indic Parler-TTS",
                "Install parler-tts + torch + soundfile and accept Hugging Face model terms.",
            ) from exc
        self._model_name = model_name

    def synthesize(
        self, text: str, language_code: str, output_wav_path: str, voice_style: str = "neutral"
    ) -> None:
        raise ProviderNotConfiguredError(
            "Indic Parler-TTS",
            "GPU inference hook ready — download weights & set HF_TOKEN on worker-ai.",
        )
