from dataclasses import dataclass

from app.modules.media_engine.presets import (
    AUDIO_FORMAT_CODEC_MAP,
    DEVICE_PRESET_MAP,
    QUALITY_HEIGHT_MAP,
)


@dataclass(frozen=True)
class RenderSpec:
    input_video_path: str
    output_video_path: str
    replaced_audio_path: str | None = None
    soft_subtitle_path: str | None = None
    hardcoded_ass_path: str | None = None
    subtitle_lang_iso639_2: str = "und"
    target_quality: str | None = None
    device_preset: str | None = None
    custom_width: int | None = None
    custom_height: int | None = None
    fit_mode: str = "fit"
    emit_progress_pipe: bool = True


@dataclass(frozen=True)
class BuiltFFmpegCommand:
    args: list[str]
    video_copied: bool
    audio_copied: bool
    has_soft_subtitles: bool
    has_hard_subtitles: bool


def _escape_ass_filter_path(path: str) -> str:
    # Safe escaping for FFmpeg libass filter argument on Linux/Windows.
    return path.replace("\\", "/").replace(":", "\\:").replace("'", "\\'")


def is_upscale_operation(source_height: int | None, target_quality: str | None) -> bool:
    if not source_height or not target_quality:
        return False
    target_h = QUALITY_HEIGHT_MAP.get(target_quality)
    return bool(target_h and target_h > source_height)


def build_video_render_command(spec: RenderSpec) -> BuiltFFmpegCommand:
    """Build a safe argument-array FFmpeg command (never shell=True!).

    Preserves untouched streams with `-c:v copy` / `-c:a copy` whenever possible.
    """
    args: list[str] = ["ffmpeg", "-y", "-hide_banner"]
    if spec.emit_progress_pipe:
        args += ["-progress", "pipe:1", "-nostats"]

    args += ["-i", spec.input_video_path]
    next_input_idx = 1
    audio_input_idx: int | None = None
    sub_input_idx: int | None = None

    if spec.replaced_audio_path:
        args += ["-i", spec.replaced_audio_path]
        audio_input_idx = next_input_idx
        next_input_idx += 1

    if spec.soft_subtitle_path:
        args += ["-i", spec.soft_subtitle_path]
        sub_input_idx = next_input_idx
        next_input_idx += 1

    # Compose video filtergraph in a SINGLE encode pass.
    vf_parts: list[str] = []
    if spec.device_preset:
        if spec.device_preset == "custom":
            if not spec.custom_width or not spec.custom_height:
                raise ValueError("custom_width and custom_height are required for custom preset")
            target_w, target_h = spec.custom_width, spec.custom_height
        else:
            target_w, target_h = DEVICE_PRESET_MAP[spec.device_preset]

        if spec.fit_mode == "crop":
            vf_parts.append(
                f"scale={target_w}:{target_h}:force_original_aspect_ratio=increase:flags=lanczos,"
                f"crop={target_w}:{target_h},setsar=1"
            )
        else:
            vf_parts.append(
                f"scale={target_w}:{target_h}:force_original_aspect_ratio=decrease:flags=lanczos,"
                f"pad={target_w}:{target_h}:(ow-iw)/2:(oh-ih)/2:color=black,setsar=1"
            )
    elif spec.target_quality and spec.target_quality in QUALITY_HEIGHT_MAP:
        h = QUALITY_HEIGHT_MAP[spec.target_quality]
        vf_parts.append(
            f"scale=if(gt(iw\\,ih)\\,-2\\,{h}):if(gt(iw\\,ih)\\,{h}\\,-2):flags=lanczos"
        )

    if spec.hardcoded_ass_path:
        escaped = _escape_ass_filter_path(spec.hardcoded_ass_path)
        vf_parts.append(f"ass='{escaped}'")

    # Explicit stream mapping
    args += ["-map", "0:v:0"]
    if audio_input_idx is not None:
        args += ["-map", f"{audio_input_idx}:a:0"]
    else:
        args += ["-map", "0:a?"]

    if sub_input_idx is not None:
        args += ["-map", f"{sub_input_idx}:s:0"]

    video_copied = len(vf_parts) == 0
    if video_copied:
        args += ["-c:v", "copy"]
    else:
        args += [
            "-vf",
            ",".join(vf_parts),
            "-c:v",
            "libx264",
            "-preset",
            "medium",
            "-crf",
            "21",
            "-pix_fmt",
            "yuv420p",
        ]

    audio_copied = audio_input_idx is None
    if audio_copied:
        args += ["-c:a", "copy"]
    else:
        args += ["-c:a", "aac", "-b:a", "192k", "-shortest"]

    has_soft = sub_input_idx is not None
    if has_soft:
        # MP4 mov_text soft subtitles require zero video re-encoding!
        args += [
            "-c:s",
            "mov_text",
            "-metadata:s:s:0",
            f"language={spec.subtitle_lang_iso639_2}",
        ]

    args += ["-movflags", "+faststart", spec.output_video_path]
    return BuiltFFmpegCommand(
        args=args,
        video_copied=video_copied,
        audio_copied=audio_copied,
        has_soft_subtitles=has_soft,
        has_hard_subtitles=spec.hardcoded_ass_path is not None,
    )


def build_audio_extract_command(input_path: str, output_path: str, fmt: str) -> list[str]:
    fmt_key = fmt.lower()
    if fmt_key not in AUDIO_FORMAT_CODEC_MAP:
        raise ValueError(f"Unsupported audio export format: {fmt}")
    return [
        "ffmpeg",
        "-y",
        "-hide_banner",
        "-i",
        input_path,
        *AUDIO_FORMAT_CODEC_MAP[fmt_key],
        output_path,
    ]


def build_asr_wav_extract_command(input_path: str, output_wav_path: str) -> list[str]:
    return [
        "ffmpeg",
        "-y",
        "-hide_banner",
        "-i",
        input_path,
        "-vn",
        "-ac",
        "1",
        "-ar",
        "16000",
        "-c:a",
        "pcm_s16le",
        output_wav_path,
    ]


def parse_ffmpeg_progress_line(line: str, total_duration_sec: float) -> float | None:
    if total_duration_sec <= 0:
        return None
    if line.startswith("out_time_us="):
        raw = line.split("=", 1)[1].strip()
        if raw.isdigit():
            ratio = int(raw) / (total_duration_sec * 1_000_000.0)
            return round(max(0.0, min(100.0, ratio * 100.0)), 2)
    return None
