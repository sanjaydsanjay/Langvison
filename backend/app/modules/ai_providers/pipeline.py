"""Conditional 10-stage AI/NLP video translation & subtitle pipeline orchestrator.

Strictly honors docs/TRD.md & docs/SYSTEM_ARCHITECTURE.md:
- All 4 core features (voice dubbing, subtitles, quality, device opt) are independent & optional.
- When both voice translation and subtitles are enabled, ASR runs EXACTLY ONCE.
- Subtitle language can differ from voice language (e.g. HI source -> EN dub + KN subtitles).
- Unconfigured AI providers raise explicit ProviderNotConfiguredError (zero fake outputs).
- FFmpeg commands are always safe argument arrays (shell=False).
"""

import os
from collections.abc import Callable
from dataclasses import dataclass, field

from app.modules.ai_providers.interfaces import (
    ASRProvider,
    ASRResult,
    TranscriptSegment,
    TranslationProvider,
    TTSProvider,
)
from app.modules.media_engine.ffmpeg_builder import (
    BuiltFFmpegCommand,
    RenderSpec,
    build_asr_wav_extract_command,
    build_video_render_command,
)
from app.modules.subtitles.generator import (
    SubtitleCue,
    SubtitleStyle,
    generate_ass,
    generate_srt,
    generate_vtt,
)
from app.modules.translation.nlp_preprocess import (
    clean_transcript_text,
    deduplicate_hallucination_loops,
    estimate_dubbing_length_risk,
)
from app.modules.tts.sync_mixer import compute_clamped_tempo

ProgressCallback = Callable[[str, float, str], None]
CommandRunner = Callable[[list[str]], None]

ISO1_TO_ISO2: dict[str, str] = {
    "en": "eng",
    "hi": "hin",
    "kn": "kan",
    "ta": "tam",
    "te": "tel",
    "ml": "mal",
    "mr": "mar",
    "bn": "ben",
}


@dataclass(frozen=True)
class PipelineJobConfig:
    input_video_path: str
    output_video_path: str
    work_dir: str
    enable_voice_translation: bool = False
    target_voice_lang: str | None = None
    voice_style: str = "neutral"
    enable_subtitles: bool = False
    target_subtitle_lang: str | None = None
    subtitle_mode: str = "soft"  # none | soft | hardcoded | both
    subtitle_formats: tuple[str, ...] = ("srt",)
    subtitle_style: SubtitleStyle = field(default_factory=SubtitleStyle)
    source_lang_hint: str | None = None
    target_quality: str | None = None
    device_preset: str | None = None
    custom_width: int | None = None
    custom_height: int | None = None
    fit_mode: str = "fit"


@dataclass(frozen=True)
class PipelineResult:
    detected_language: str
    alignment_mode: str
    asr_run_count: int
    segment_count: int
    warnings: list[str]
    subtitle_paths: dict[str, str]  # format -> local file path
    render_command: BuiltFFmpegCommand
    dubbed_audio_path: str | None
    tempo_factors: list[float]


def _default_noop_progress(_stage: str, _pct: float, _msg: str) -> None:
    return


def run_conditional_ai_pipeline(
    cfg: PipelineJobConfig,
    command_runner: CommandRunner,
    asr_provider: ASRProvider | None = None,
    translation_provider: TranslationProvider | None = None,
    tts_provider: TTSProvider | None = None,
    duration_probe_fn: Callable[[str], float] | None = None,
    on_progress: ProgressCallback = _default_noop_progress,
) -> PipelineResult:
    """Execute only the stages selected by the user and return artifact metadata."""
    os.makedirs(cfg.work_dir, exist_ok=True)
    warnings: list[str] = []
    subtitle_paths: dict[str, str] = {}
    tempo_factors: list[float] = []

    needs_asr = cfg.enable_voice_translation or cfg.enable_subtitles
    asr_result: ASRResult | None = None
    asr_run_count = 0
    cleaned_segments: list[TranscriptSegment] = []

    if needs_asr:
        if asr_provider is None:
            from app.core.exceptions import ProviderNotConfiguredError

            raise ProviderNotConfiguredError(
                "ASR", "ASR provider must be configured for voice translation or subtitles."
            )
        on_progress("extracting_audio", 10.0, "Extracting 16 kHz mono WAV for speech recognition")
        wav_16k = os.path.join(cfg.work_dir, "audio_16k.wav")
        command_runner(build_asr_wav_extract_command(cfg.input_video_path, wav_16k))

        on_progress("transcribing", 25.0, "Transcribing speech and detecting source language")
        asr_result = asr_provider.transcribe(wav_16k, language_hint=cfg.source_lang_hint)
        asr_run_count = 1
        if asr_result.alignment_mode == "segment_fallback":
            warnings.append(
                "Word-level alignment checkpoint not configured; used Whisper segment timestamps."
            )

        on_progress("preprocessing_nlp", 40.0, "Normalizing text & removing silence hallucinations")
        raw_texts = [seg.text for seg in asr_result.segments]
        cleaned_texts = deduplicate_hallucination_loops(raw_texts)
        cleaned_set_iter = iter(cleaned_texts)
        expected_next = next(cleaned_set_iter, None)
        for seg in asr_result.segments:
            c_text = clean_transcript_text(seg.text, asr_result.detected_language)
            if expected_next is not None and c_text.lower() == expected_next.lower():
                cleaned_segments.append(
                    TranscriptSegment(
                        start_sec=seg.start_sec,
                        end_sec=seg.end_sec,
                        text=c_text,
                        speaker_id=seg.speaker_id,
                    )
                )
                expected_next = next(cleaned_set_iter, None)

    src_lang = asr_result.detected_language if asr_result else "und"
    mt_cache: dict[str, list[str]] = {}

    def _translate_once(target_lang: str) -> list[str]:
        if target_lang == src_lang:
            return [s.text for s in cleaned_segments]
        if target_lang in mt_cache:
            return mt_cache[target_lang]
        if translation_provider is None:
            from app.core.exceptions import ProviderNotConfiguredError

            raise ProviderNotConfiguredError(
                "Translation", f"Translation provider required for {src_lang} -> {target_lang}."
            )
        translated = translation_provider.translate_segments(
            [s.text for s in cleaned_segments],
            source_lang=src_lang,
            target_lang=target_lang,
        )
        if len(translated) != len(cleaned_segments):
            raise RuntimeError("Translation provider returned mismatched segment count.")
        mt_cache[target_lang] = translated
        return translated

    dubbed_audio_path: str | None = None
    if cfg.enable_voice_translation and cfg.target_voice_lang:
        on_progress("translating", 55.0, f"Translating speech → {cfg.target_voice_lang.upper()}")
        voice_texts = _translate_once(cfg.target_voice_lang)

        if tts_provider is None:
            from app.core.exceptions import ProviderNotConfiguredError

            raise ProviderNotConfiguredError(
                "TTS", f"TTS provider required for dubbed speech ({cfg.target_voice_lang})."
            )
        on_progress("synthesizing_tts", 68.0, "Synthesizing translated voice segments")
        seg_wavs: list[str] = []
        for idx, (seg, translated_text) in enumerate(
            zip(cleaned_segments, voice_texts, strict=True)
        ):
            _, risky = estimate_dubbing_length_risk(seg.text, translated_text)
            if risky:
                warnings.append(f"Segment {idx + 1} translation exceeds 1.30x source length.")
            seg_wav = os.path.join(cfg.work_dir, f"tts_seg_{idx:04d}.wav")
            tts_provider.synthesize(
                translated_text,
                language_code=cfg.target_voice_lang,
                output_wav_path=seg_wav,
                voice_style=cfg.voice_style,
            )
            seg_wavs.append(seg_wav)
            if duration_probe_fn:
                tts_dur = duration_probe_fn(seg_wav)
                tempo, overflow = compute_clamped_tempo(tts_dur, seg.end_sec - seg.start_sec)
                tempo_factors.append(tempo)
                if overflow:
                    warnings.append(f"Segment {idx + 1} audio speed clamped at 1.30x.")

        if seg_wavs:
            dubbed_audio_path = os.path.join(cfg.work_dir, "dubbed_track.wav")
            concat_list = os.path.join(cfg.work_dir, "tts_concat.txt")
            with open(concat_list, "w", encoding="utf-8") as fp:
                for p in seg_wavs:
                    safe_p = p.replace("\\", "/").replace("'", "'\\''")
                    fp.write(f"file '{safe_p}'\n")
            on_progress("syncing_audio", 76.0, "Assembling synchronized dubbed audio track")
            command_runner(
                [
                    "ffmpeg",
                    "-y",
                    "-hide_banner",
                    "-f",
                    "concat",
                    "-safe",
                    "0",
                    "-i",
                    concat_list,
                    "-c:a",
                    "pcm_s16le",
                    dubbed_audio_path,
                ]
            )

    soft_sub_path: str | None = None
    hard_ass_path: str | None = None
    sub_iso2 = "und"
    if cfg.enable_subtitles and cfg.target_subtitle_lang:
        sub_lang = cfg.target_subtitle_lang
        sub_iso2 = ISO1_TO_ISO2.get(sub_lang, "und")
        if sub_lang != src_lang:
            on_progress("translating", 80.0, f"Translating subtitles → {sub_lang.upper()}")
        sub_texts = _translate_once(sub_lang)
        cues = [
            SubtitleCue(start_sec=seg.start_sec, end_sec=seg.end_sec, text=txt)
            for seg, txt in zip(cleaned_segments, sub_texts, strict=True)
        ]
        on_progress("generating_subtitles", 84.0, "Generating UTF-8 subtitle artifacts")
        if "srt" in cfg.subtitle_formats or cfg.subtitle_mode in ("soft", "both"):
            srt_path = os.path.join(cfg.work_dir, f"subtitles_{sub_lang}.srt")
            with open(srt_path, "w", encoding="utf-8") as fp:
                fp.write(generate_srt(cues))
            subtitle_paths["srt"] = srt_path
            if cfg.subtitle_mode in ("soft", "both"):
                soft_sub_path = srt_path

        if "vtt" in cfg.subtitle_formats:
            vtt_path = os.path.join(cfg.work_dir, f"subtitles_{sub_lang}.vtt")
            with open(vtt_path, "w", encoding="utf-8") as fp:
                fp.write(generate_vtt(cues))
            subtitle_paths["vtt"] = vtt_path

        if cfg.subtitle_mode in ("hardcoded", "both"):
            ass_path = os.path.join(cfg.work_dir, f"subtitles_{sub_lang}.ass")
            with open(ass_path, "w", encoding="utf-8") as fp:
                fp.write(generate_ass(cues, cfg.subtitle_style))
            subtitle_paths["ass"] = ass_path
            hard_ass_path = ass_path

    render_cmd = build_video_render_command(
        RenderSpec(
            input_video_path=cfg.input_video_path,
            output_video_path=cfg.output_video_path,
            replaced_audio_path=dubbed_audio_path,
            soft_subtitle_path=soft_sub_path,
            hardcoded_ass_path=hard_ass_path,
            subtitle_lang_iso639_2=sub_iso2,
            target_quality=cfg.target_quality,
            device_preset=cfg.device_preset,
            custom_width=cfg.custom_width,
            custom_height=cfg.custom_height,
            fit_mode=cfg.fit_mode,
        )
    )
    on_progress("rendering", 90.0, "Running conditional FFmpeg render & mux")
    command_runner(render_cmd.args)
    on_progress("completed", 100.0, "Pipeline completed")

    return PipelineResult(
        detected_language=src_lang,
        alignment_mode=asr_result.alignment_mode if asr_result else "skipped",
        asr_run_count=asr_run_count,
        segment_count=len(cleaned_segments),
        warnings=warnings,
        subtitle_paths=subtitle_paths,
        render_command=render_cmd,
        dubbed_audio_path=dubbed_audio_path,
        tempo_factors=tempo_factors,
    )
