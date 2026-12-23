"""Unit tests for Phase 3 pure-Python subtitle, NLP preprocessing, and audio sync modules."""

import unittest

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
from app.modules.tts.sync_mixer import (
    build_atempo_filter_chain,
    build_dub_mix_with_ducking_command,
    compute_clamped_tempo,
)


class TestSubtitleGenerators(unittest.TestCase):
    def setUp(self) -> None:
        self.cues = [
            SubtitleCue(0.0, 2.5, "ನಮಸ್ಕಾರ ಸ್ನೇಹಿತರೆ, ಸ್ವಾಗತ."),
            SubtitleCue(2.51, 5.0, "ಇದು ಕನ್ನಡ ಉಪಶೀರ್ಷಿಕೆ ಪರೀಕ್ಷೆ."),
        ]

    def test_srt_format_and_gap_sanitization(self) -> None:
        srt = generate_srt(self.cues)
        self.assertIn("00:00:00,000 --> 00:00:02,500", srt)
        self.assertIn("00:00:02,540 --> 00:00:05,000", srt)  # enforces >= 40ms gap
        self.assertIn("ನಮಸ್ಕಾರ", srt)

    def test_vtt_header_and_dot_millis(self) -> None:
        vtt = generate_vtt(self.cues)
        self.assertTrue(vtt.startswith("WEBVTT\n\n"))
        self.assertIn("00:00:00.000 --> 00:00:02.500", vtt)

    def test_ass_kannada_font_and_position_alignment(self) -> None:
        ass = generate_ass(
            self.cues,
            SubtitleStyle(font_family="Noto Sans Kannada", position="top", bg_opacity=0.6),
        )
        self.assertIn("Noto Sans Kannada", ass)
        self.assertIn(",8,40,40,", ass)  # top alignment = 8
        self.assertIn("Dialogue: 0,", ass)


class TestNLPPreprocess(unittest.TestCase):
    def test_clean_removes_music_markers_and_normalizes_danda(self) -> None:
        cleaned = clean_transcript_text("नमस्ते [Music]   दुनिया।कैसे हो", lang_code="hi")
        self.assertNotIn("Music", cleaned)
        self.assertIn("दुनिया। कैसे हो", cleaned)

    def test_dedup_removes_consecutive_hallucinations(self) -> None:
        raw = ["Thank you", "Thank you", "Thank you", "Next sentence"]
        self.assertEqual(deduplicate_hallucination_loops(raw), ["Thank you", "Next sentence"])

    def test_dubbing_length_risk(self) -> None:
        ratio, risky = estimate_dubbing_length_risk("Hello", "Hello world this is much longer")
        self.assertTrue(risky)
        self.assertGreater(ratio, 1.30)


class TestAudioSyncMixer(unittest.TestCase):
    def test_tempo_clamped_at_max_natural(self) -> None:
        tempo, overflow = compute_clamped_tempo(tts_duration_sec=5.0, target_window_sec=2.5)
        self.assertEqual(tempo, 1.30)
        self.assertTrue(overflow)

    def test_short_tts_not_slowed_down(self) -> None:
        tempo, overflow = compute_clamped_tempo(tts_duration_sec=1.5, target_window_sec=3.0)
        self.assertEqual(tempo, 1.0)
        self.assertFalse(overflow)

    def test_atempo_chain_handles_out_of_range(self) -> None:
        self.assertEqual(build_atempo_filter_chain(2.5), "atempo=2.0,atempo=1.250")

    def test_ducking_mix_command_shell_safe_array(self) -> None:
        cmd = build_dub_mix_with_ducking_command(
            "/tmp/dub.wav", "/tmp/bg.wav", "/tmp/out.wav", -14.0
        )
        self.assertEqual(cmd[0], "ffmpeg")
        self.assertIn("volume=-14.0dB", " ".join(cmd))


if __name__ == "__main__":
    unittest.main()
