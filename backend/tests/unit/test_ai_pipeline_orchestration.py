"""Unit tests for the conditional 10-stage AI pipeline orchestrator & quota logic."""

import os
import tempfile
import unittest
from decimal import Decimal

from app.modules.ai_providers.interfaces import (
    ASRProvider,
    ASRResult,
    TranscriptSegment,
    TranslationProvider,
    TTSProvider,
)
from app.modules.ai_providers.pipeline import (
    PipelineJobConfig,
    run_conditional_ai_pipeline,
)
from app.modules.video_jobs.quota import QuotaSnapshot, evaluate_quota_allowance


class _StubASR(ASRProvider):
    def __init__(self) -> None:
        self.calls = 0

    def transcribe(self, audio_wav_16k_path: str, language_hint: str | None = None) -> ASRResult:
        self.calls += 1
        return ASRResult(
            detected_language="hi",
            confidence=0.95,
            alignment_mode="segment_fallback",
            segments=[
                TranscriptSegment(0.0, 2.0, "नमस्ते दोस्तों"),
                TranscriptSegment(2.2, 4.5, "यह एक परीक्षण है"),
            ],
        )


class _StubMT(TranslationProvider):
    def __init__(self) -> None:
        self.targets: list[str] = []

    def translate_segments(
        self, segments: list[str], source_lang: str, target_lang: str
    ) -> list[str]:
        self.targets.append(target_lang)
        if target_lang == "kn":
            return ["ನಮಸ್ಕಾರ ಸ್ನೇಹಿತರೆ", "ಇದು ಒಂದು ಪರೀಕ್ಷೆ"]
        if target_lang == "en":
            return ["Hello friends", "This is a test"]
        return segments


class _StubTTS(TTSProvider):
    def __init__(self) -> None:
        self.calls = 0

    def synthesize(
        self,
        text: str,
        language_code: str,
        output_wav_path: str,
        voice_style: str = "neutral",
    ) -> None:
        self.calls += 1
        with open(output_wav_path, "wb") as fp:
            fp.write(b"RIFFtest")


class TestConditionalAIPipeline(unittest.TestCase):
    def test_voice_and_subtitles_different_langs_share_single_asr(self) -> None:
        asr = _StubASR()
        mt = _StubMT()
        tts = _StubTTS()
        ran_cmds: list[list[str]] = []

        with tempfile.TemporaryDirectory() as tmp:
            res = run_conditional_ai_pipeline(
                cfg=PipelineJobConfig(
                    input_video_path=os.path.join(tmp, "in.mp4"),
                    output_video_path=os.path.join(tmp, "out.mp4"),
                    work_dir=tmp,
                    enable_voice_translation=True,
                    target_voice_lang="en",
                    enable_subtitles=True,
                    target_subtitle_lang="kn",
                    subtitle_mode="both",
                    subtitle_formats=("srt", "vtt"),
                    target_quality="720p",
                ),
                command_runner=ran_cmds.append,
                asr_provider=asr,
                translation_provider=mt,
                tts_provider=tts,
                duration_probe_fn=lambda _p: 3.0,  # forces clamped tempo check
            )
            self.assertEqual(asr.calls, 1)
            self.assertEqual(res.asr_run_count, 1)
            self.assertEqual(mt.targets, ["en", "kn"])
            self.assertEqual(tts.calls, 2)
            self.assertEqual(res.tempo_factors[0], 1.30)  # clamped max natural speed
            self.assertFalse(res.render_command.video_copied)
            self.assertFalse(res.render_command.audio_copied)
            self.assertTrue(os.path.exists(res.subtitle_paths["srt"]))
            self.assertTrue(os.path.exists(res.subtitle_paths["vtt"]))
            self.assertTrue(os.path.exists(res.subtitle_paths["ass"]))
            with open(res.subtitle_paths["srt"], encoding="utf-8") as fp:
                self.assertIn("ನಮಸ್ಕಾರ ಸ್ನೇಹಿತರೆ", fp.read())

    def test_same_target_lang_skips_duplicate_translation_call(self) -> None:
        asr = _StubASR()
        mt = _StubMT()
        tts = _StubTTS()
        with tempfile.TemporaryDirectory() as tmp:
            res = run_conditional_ai_pipeline(
                cfg=PipelineJobConfig(
                    input_video_path=os.path.join(tmp, "in.mp4"),
                    output_video_path=os.path.join(tmp, "out.mp4"),
                    work_dir=tmp,
                    enable_voice_translation=True,
                    target_voice_lang="kn",
                    enable_subtitles=True,
                    target_subtitle_lang="kn",
                    subtitle_mode="soft",
                ),
                command_runner=lambda _c: None,
                asr_provider=asr,
                translation_provider=mt,
                tts_provider=tts,
            )
            self.assertEqual(asr.calls, 1)
            self.assertEqual(mt.targets, ["kn"])  # cached, translated ONCE!
            self.assertTrue(res.render_command.video_copied)

    def test_subtitles_only_never_calls_tts_and_preserves_streams(self) -> None:
        asr = _StubASR()
        mt = _StubMT()
        tts = _StubTTS()
        with tempfile.TemporaryDirectory() as tmp:
            res = run_conditional_ai_pipeline(
                cfg=PipelineJobConfig(
                    input_video_path=os.path.join(tmp, "in.mp4"),
                    output_video_path=os.path.join(tmp, "out.mp4"),
                    work_dir=tmp,
                    enable_voice_translation=False,
                    enable_subtitles=True,
                    target_subtitle_lang="kn",
                    subtitle_mode="soft",
                ),
                command_runner=lambda _c: None,
                asr_provider=asr,
                translation_provider=mt,
                tts_provider=tts,
            )
            self.assertEqual(tts.calls, 0)
            self.assertIsNone(res.dubbed_audio_path)
            self.assertTrue(res.render_command.video_copied)
            self.assertTrue(res.render_command.audio_copied)

    def test_quality_only_never_touches_ai_providers(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            res = run_conditional_ai_pipeline(
                cfg=PipelineJobConfig(
                    input_video_path=os.path.join(tmp, "in.mp4"),
                    output_video_path=os.path.join(tmp, "out.mp4"),
                    work_dir=tmp,
                    target_quality="480p",
                ),
                command_runner=lambda _c: None,
            )
            self.assertEqual(res.asr_run_count, 0)
            self.assertEqual(res.alignment_mode, "skipped")
            self.assertFalse(res.render_command.video_copied)
            self.assertTrue(res.render_command.audio_copied)


class TestQuotaEvaluation(unittest.TestCase):
    def test_allows_when_within_limits(self) -> None:
        snap = QuotaSnapshot(2, 10, Decimal("4.5"), Decimal("30.0"))
        ok, msg = evaluate_quota_allowance(snap, Decimal("5.0"))
        self.assertTrue(ok)
        self.assertIsNone(msg)

    def test_blocks_when_job_count_exceeded(self) -> None:
        snap = QuotaSnapshot(10, 10, Decimal("4.5"), Decimal("30.0"))
        ok, msg = evaluate_quota_allowance(snap, Decimal("1.0"))
        self.assertFalse(ok)
        self.assertIn("job limit", (msg or "").lower())

    def test_blocks_when_minutes_exceeded(self) -> None:
        snap = QuotaSnapshot(2, 10, Decimal("28.0"), Decimal("30.0"))
        ok, msg = evaluate_quota_allowance(snap, Decimal("5.0"))
        self.assertFalse(ok)
        self.assertIn("remaining quota", (msg or "").lower())


if __name__ == "__main__":
    unittest.main()
