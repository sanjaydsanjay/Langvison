import json
import subprocess
from dataclasses import dataclass


@dataclass(frozen=True)
class ProbeResult:
    duration_sec: float
    width: int | None
    height: int | None
    fps: float | None
    video_codec: str | None
    audio_codec: str | None
    has_audio: bool
    rotation_deg: int
    bitrate_bps: int | None
    raw_json: dict


def _parse_fps(rate_str: str | None) -> float | None:
    if not rate_str or rate_str == "0/0":
        return None
    if "/" in rate_str:
        num_s, den_s = rate_str.split("/", 1)
        try:
            den = float(den_s)
            return round(float(num_s) / den, 3) if den > 0 else None
        except ValueError:
            return None
    try:
        return round(float(rate_str), 3)
    except ValueError:
        return None


def probe_media_file(path: str, timeout_sec: float = 30.0) -> ProbeResult:
    """Run ffprobe safely using an argument array (never shell=True)."""
    cmd = [
        "ffprobe",
        "-v",
        "error",
        "-print_format",
        "json",
        "-show_format",
        "-show_streams",
        path,
    ]
    proc = subprocess.run(cmd, capture_output=True, text=True, timeout=timeout_sec, check=True)
    data = json.loads(proc.stdout)
    streams = data.get("streams", [])
    fmt = data.get("format", {})

    video_stream = next((s for s in streams if s.get("codec_type") == "video"), None)
    audio_stream = next((s for s in streams if s.get("codec_type") == "audio"), None)

    rotation = 0
    if video_stream:
        tags = video_stream.get("tags") or {}
        if "rotate" in tags:
            try:
                rotation = int(tags["rotate"])
            except ValueError:
                rotation = 0
        for sd in video_stream.get("side_data_list") or []:
            if "rotation" in sd:
                try:
                    rotation = int(sd["rotation"])
                except ValueError:
                    pass

    duration = float(fmt.get("duration") or (video_stream or {}).get("duration") or 0.0)
    bitrate_raw = fmt.get("bit_rate")
    return ProbeResult(
        duration_sec=round(duration, 3),
        width=video_stream.get("width") if video_stream else None,
        height=video_stream.get("height") if video_stream else None,
        fps=_parse_fps(video_stream.get("avg_frame_rate")) if video_stream else None,
        video_codec=video_stream.get("codec_name") if video_stream else None,
        audio_codec=audio_stream.get("codec_name") if audio_stream else None,
        has_audio=audio_stream is not None,
        rotation_deg=rotation,
        bitrate_bps=int(bitrate_raw) if bitrate_raw and str(bitrate_raw).isdigit() else None,
        raw_json=data,
    )
