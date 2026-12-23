"""SRT, WebVTT, and styled ASS subtitle generation (UTF-8 Indic-safe).

Uses pure-Python formatting so output generation works deterministically everywhere,
including Kannada/Devanagari/Tamil/Telugu script preservation for libass + HarfBuzz.
"""

from dataclasses import dataclass

from app.modules.subtitles.line_wrapper import wrap_subtitle_lines


@dataclass(frozen=True)
class SubtitleCue:
    start_sec: float
    end_sec: float
    text: str


@dataclass(frozen=True)
class SubtitleStyle:
    font_family: str = "Noto Sans Kannada"
    font_size: int = 24
    text_color_hex: str = "#FFFFFF"
    outline_color_hex: str = "#000000"
    outline_width: int = 2
    bg_opacity: float = 0.55
    position: str = "bottom"  # top | center | bottom
    margin_v: int = 40
    play_res_x: int = 1280
    play_res_y: int = 720


def _fmt_srt_time(seconds: float) -> str:
    ms_total = max(0, round(seconds * 1000))
    hrs, rem = divmod(ms_total, 3_600_000)
    mins, rem = divmod(rem, 60_000)
    secs, ms = divmod(rem, 1000)
    return f"{hrs:02d}:{mins:02d}:{secs:02d},{ms:03d}"


def _fmt_vtt_time(seconds: float) -> str:
    return _fmt_srt_time(seconds).replace(",", ".")


def _fmt_ass_time(seconds: float) -> str:
    cs_total = max(0, round(seconds * 100))
    hrs, rem = divmod(cs_total, 360_000)
    mins, rem = divmod(rem, 6_000)
    secs, cs = divmod(rem, 100)
    return f"{hrs:d}:{mins:02d}:{secs:02d}.{cs:02d}"


def _hex_rgb_to_ass_abgr(hex_rgb: str, alpha_0_to_1: float = 1.0) -> str:
    """Convert '#RRGGBB' + opacity (1.0=opaque, 0.0=transparent) into ASS '&HAABBGGRR'."""
    clean = hex_rgb.lstrip("#")
    if len(clean) != 6:
        clean = "FFFFFF"
    r, g, b = clean[0:2], clean[2:4], clean[4:6]
    ass_alpha = round((1.0 - max(0.0, min(1.0, alpha_0_to_1))) * 255)
    return f"&H{ass_alpha:02X}{b.upper()}{g.upper()}{r.upper()}"


def _sanitize_cue_timing(cues: list[SubtitleCue], min_gap_sec: float = 0.04) -> list[SubtitleCue]:
    ordered = sorted(cues, key=lambda c: (c.start_sec, c.end_sec))
    result: list[SubtitleCue] = []
    for cue in ordered:
        start = max(0.0, cue.start_sec)
        end = max(start + 0.25, cue.end_sec)
        if result and start < result[-1].end_sec + min_gap_sec:
            start = result[-1].end_sec + min_gap_sec
            end = max(start + 0.25, end)
        result.append(SubtitleCue(start_sec=round(start, 3), end_sec=round(end, 3), text=cue.text))
    return result


def generate_srt(cues: list[SubtitleCue], max_chars_per_line: int = 42) -> str:
    sanitized = _sanitize_cue_timing(cues)
    blocks: list[str] = []
    for idx, cue in enumerate(sanitized, start=1):
        wrapped = wrap_subtitle_lines(cue.text, max_chars_per_line=max_chars_per_line, max_lines=2)
        blocks.append(
            f"{idx}\n{_fmt_srt_time(cue.start_sec)} --> {_fmt_srt_time(cue.end_sec)}\n{wrapped}"
        )
    return "\n\n".join(blocks) + ("\n" if blocks else "")


def generate_vtt(cues: list[SubtitleCue], max_chars_per_line: int = 42) -> str:
    sanitized = _sanitize_cue_timing(cues)
    blocks: list[str] = ["WEBVTT"]
    for cue in sanitized:
        wrapped = wrap_subtitle_lines(cue.text, max_chars_per_line=max_chars_per_line, max_lines=2)
        blocks.append(f"{_fmt_vtt_time(cue.start_sec)} --> {_fmt_vtt_time(cue.end_sec)}\n{wrapped}")
    return "\n\n".join(blocks) + "\n"


def generate_ass(
    cues: list[SubtitleCue], style: SubtitleStyle, max_chars_per_line: int = 42
) -> str:
    """Generate styled ASS script ready for FFmpeg libass + HarfBuzz Indic burn-in."""
    sanitized = _sanitize_cue_timing(cues)
    alignment = {"bottom": 2, "center": 5, "top": 8}.get(style.position, 2)
    primary_col = _hex_rgb_to_ass_abgr(style.text_color_hex, 1.0)
    outline_col = _hex_rgb_to_ass_abgr(style.outline_color_hex, 1.0)
    back_col = _hex_rgb_to_ass_abgr("#000000", style.bg_opacity)
    border_style = 3 if style.bg_opacity > 0.05 else 1

    header = (
        "[Script Info]\n"
        "Title: LinguaVision AI Subtitles\n"
        "ScriptType: v4.00+\n"
        f"PlayResX: {style.play_res_x}\n"
        f"PlayResY: {style.play_res_y}\n"
        "ScaledBorderAndShadow: yes\n\n"
        "[V4+ Styles]\n"
        "Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, "
        "OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, "
        "ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, "
        "MarginR, MarginV, Encoding\n"
        f"Style: Default,{style.font_family},{style.font_size},{primary_col},{primary_col},"
        f"{outline_col},{back_col},-1,0,0,0,100,100,0,0,{border_style},{style.outline_width},0,"
        f"{alignment},40,40,{style.margin_v},1\n\n"
        "[Events]\n"
        "Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n"
    )
    events: list[str] = []
    for cue in sanitized:
        wrapped = wrap_subtitle_lines(cue.text, max_chars_per_line=max_chars_per_line, max_lines=2)
        ass_text = wrapped.replace("{", "(").replace("}", ")").replace("\n", "\\N")
        events.append(
            f"Dialogue: 0,{_fmt_ass_time(cue.start_sec)},{_fmt_ass_time(cue.end_sec)},"
            f"Default,,0,0,0,,{ass_text}"
        )
    return header + "\n".join(events) + "\n"
