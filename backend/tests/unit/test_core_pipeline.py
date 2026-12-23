"""Pure-Python unit tests for LinguaVision AI backend core logic.

Runs cleanly with stdlib unittest (or pytest) without requiring Docker, FFmpeg, or GPU.
"""

import unittest

from app.modules.media_engine.ffmpeg_builder import (
    RenderSpec,
    build_asr_wav_extract_command,
    build_audio_extract_command,
    build_video_render_command,
    is_upscale_operation,
    parse_ffmpeg_progress_line,
)
from app.modules.subtitles.line_wrapper import (
    check_reading_speed_cps,
    normalize_caption_text,
    wrap_subtitle_lines,
)
from app.modules.video_jobs.planner import JobPlanRequest, build_execution_plan


class TestFFmpegBuilder(unittest.TestCase):
    def test_soft_subtitles_only_copies_video_and_audio(self) -> None:
        built = build_video_render_command(
            RenderSpec(
                input_video_path="/tmp/in.mp4",
                output_video_path="/tmp/out.mp4",
                soft_subtitle_path="/tmp/kn.srt",
                subtitle_lang_iso639_2="kan",
            )
        )
        self.assertTrue(built.video_copied)
        self.assertTrue(built.audio_copied)
        self.assertTrue(built.has_soft_subtitles)
        self.assertFalse(built.has_hard_subtitles)
        self.assertIn("copy", built.args)
        self.assertIn("mov_text", built.args)
        self.assertEqual(built.args[0], "ffmpeg")

    def test_device_crop_and_hardcoded_ass_single_encode_pass(self) -> None:
        built = build_video_render_command(
            RenderSpec(
                input_video_path="/tmp/in.mp4",
                output_video_path="/tmp/out.mp4",
                replaced_audio_path="/tmp/kn_dub.wav",
                hardcoded_ass_path="/tmp/styled.ass",
                device_preset="mobile",
                fit_mode="crop",
            )
        )
        self.assertFalse(built.video_copied)
        self.assertFalse(built.audio_copied)
        self.assertTrue(built.has_hard_subtitles)
        vf = built.args[built.args.index("-vf") + 1]
        self.assertIn("scale=1080:1920", vf)
        self.assertIn("crop=1080:1920", vf)
        self.assertIn("ass='/tmp/styled.ass'", vf)

    def test_device_fit_uses_pad_filter(self) -> None:
        built = build_video_render_command(
            RenderSpec(
                input_video_path="/tmp/in.mp4",
                output_video_path="/tmp/out.mp4",
                device_preset="desktop",
                fit_mode="fit",
            )
        )
        vf = built.args[built.args.index("-vf") + 1]
        self.assertIn("force_original_aspect_ratio=decrease", vf)
        self.assertIn("pad=1920:1080", vf)

    def test_upscale_detection_honest(self) -> None:
        self.assertTrue(is_upscale_operation(720, "1080p"))
        self.assertTrue(is_upscale_operation(480, "2160p"))
        self.assertFalse(is_upscale_operation(1080, "720p"))
        self.assertFalse(is_upscale_operation(720, "720p"))

    def test_audio_extract_commands_for_all_formats(self) -> None:
        for fmt in ("mp3", "wav", "m4a", "aac"):
            cmd = build_audio_extract_command("/tmp/in.mp4", f"/tmp/out.{fmt}", fmt)
            self.assertEqual(cmd[0], "ffmpeg")
            self.assertIn("-vn", cmd)
        with self.assertRaises(ValueError):
            build_audio_extract_command("/tmp/in.mp4", "/tmp/out.ogg", "ogg")

    def test_asr_wav_16k_mono(self) -> None:
        cmd = build_asr_wav_extract_command("/tmp/in.mp4", "/tmp/16k.wav")
        self.assertIn("16000", cmd)
        self.assertIn("1", cmd)

    def test_progress_pipe_parser_clamps(self) -> None:
        self.assertEqual(parse_ffmpeg_progress_line("out_time_us=50000000", 100.0), 50.0)
        self.assertEqual(parse_ffmpeg_progress_line("out_time_us=150000000", 100.0), 100.0)
        self.assertIsNone(parse_ffmpeg_progress_line("frame=120", 100.0))


class TestDAGPlanner(unittest.TestCase):
    def test_shared_asr_runs_once_for_voice_and_subtitles(self) -> None:
        plan = build_execution_plan(
            JobPlanRequest(
                enable_voice_translation=True,
                enable_subtitles=True,
                subtitle_mode="both",
                enable_quality_conversion=True,
                target_quality="1080p",
                source_height=720,
                plan_queue_priority="priority",
            )
        )
        self.assertEqual(plan.planned_stages.count("transcribing"), 1)
        self.assertEqual(plan.queue_name, "priority")
        self.assertTrue(plan.is_upscale)
        self.assertIn("does not create genuine new image detail", plan.upscale_warning or "")
        self.assertEqual(plan.video_stream_action, "reencode")
        self.assertEqual(plan.audio_stream_action, "replace_translated")

    def test_subtitles_only_preserves_original_audio_and_video(self) -> None:
        plan = build_execution_plan(
            JobPlanRequest(enable_subtitles=True, subtitle_mode="soft", source_height=720)
        )
        self.assertEqual(plan.video_stream_action, "copy")
        self.assertEqual(plan.audio_stream_action, "copy")
        self.assertEqual(plan.queue_name, "ai_gpu")

    def test_quality_only_routes_to_media_cpu(self) -> None:
        plan = build_execution_plan(
            JobPlanRequest(enable_quality_conversion=True, target_quality="480p", source_height=720)
        )
        self.assertEqual(plan.queue_name, "media_cpu")
        self.assertFalse(plan.needs_asr)
        self.assertEqual(plan.audio_stream_action, "copy")


class TestSubtitleWrapper(unittest.TestCase):
    def test_kannada_unicode_preserved_and_wrapped(self) -> None:
        text = "ನಮಸ್ಕಾರ ಸ್ನೇಹಿತರೆ ಇದು ಕನ್ನಡ ಭಾಷೆಯ ದೀರ್ಘ ಉಪಶೀರ್ಷಿಕೆ ಪರೀಕ್ಷೆಯಾಗಿದೆ"
        wrapped = wrap_subtitle_lines(text, max_chars_per_line=28, max_lines=2)
        lines = wrapped.split("\n")
        self.assertEqual(len(lines), 2)
        self.assertEqual(normalize_caption_text(" ".join(lines)), normalize_caption_text(text))

    def test_reading_speed_cps_indic_threshold(self) -> None:
        cps, ok = check_reading_speed_cps("ನಮಸ್ಕಾರ ಎಲ್ಲರಿಗೂ", duration_sec=2.0, is_indic=True)
        self.assertTrue(ok)
        self.assertLessEqual(cps, 12.0)


if __name__ == "__main__":
    unittest.main()
