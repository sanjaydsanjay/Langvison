"""Audio duration matching & FFmpeg ducking/mix helpers for dubbed speech."""

MIN_NATURAL_TEMPO = 0.85
MAX_NATURAL_TEMPO = 1.30


def compute_clamped_tempo(tts_duration_sec: float, target_window_sec: float) -> tuple[float, bool]:
    """Compute pitch-preserving FFmpeg `atempo` factor clamped to natural speech bounds.

    Returns (tempo_factor, overflow_warning_bool).
    """
    if tts_duration_sec <= 0 or target_window_sec <= 0:
        return (1.0, False)
    needed = tts_duration_sec / target_window_sec
    if needed <= 1.0:
        return (1.0, False)  # Pad trailing silence instead of slowing speaker unnaturally
    if needed > MAX_NATURAL_TEMPO:
        return (MAX_NATURAL_TEMPO, True)
    return (round(needed, 3), False)


def build_atempo_filter_chain(tempo: float) -> str:
    """FFmpeg `atempo` only accepts [0.5, 2.0] per stage; chain safely if needed."""
    remaining = max(0.25, min(4.0, tempo))
    stages: list[str] = []
    while remaining > 2.0:
        stages.append("atempo=2.0")
        remaining /= 2.0
    while remaining < 0.5:
        stages.append("atempo=0.5")
        remaining /= 0.5
    stages.append(f"atempo={remaining:.3f}")
    return ",".join(stages)


def build_dub_mix_with_ducking_command(
    dubbed_voice_wav: str,
    accompaniment_wav: str,
    output_wav: str,
    bg_gain_db: float = -14.0,
) -> list[str]:
    """Build safe shell=False FFmpeg command mixing dubbed voice over ducked background audio."""
    return [
        "ffmpeg",
        "-y",
        "-hide_banner",
        "-i",
        dubbed_voice_wav,
        "-i",
        accompaniment_wav,
        "-filter_complex",
        f"[1:a]volume={bg_gain_db}dB[bg];[0:a][bg]amix=inputs=2:duration=first:dropout_transition=2[out]",
        "-map",
        "[out]",
        "-c:a",
        "pcm_s16le",
        output_wav,
    ]
