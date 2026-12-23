QUALITY_HEIGHT_MAP: dict[str, int] = {
    "360p": 360,
    "480p": 480,
    "720p": 720,
    "1080p": 1080,
    "1440p": 1440,
    "2160p": 2160,
}

DEVICE_PRESET_MAP: dict[str, tuple[int, int]] = {
    "mobile": (1080, 1920),   # 9:16 vertical
    "tablet": (1440, 1080),   # 4:3
    "laptop": (1920, 1200),   # 16:10
    "desktop": (1920, 1080),  # 16:9
}

AUDIO_FORMAT_CODEC_MAP: dict[str, list[str]] = {
    "mp3": ["-vn", "-c:a", "libmp3lame", "-b:a", "192k"],
    "wav": ["-vn", "-c:a", "pcm_s16le", "-ar", "44100"],
    "m4a": ["-vn", "-c:a", "aac", "-b:a", "192k", "-movflags", "+faststart"],
    "aac": ["-vn", "-c:a", "aac", "-b:a", "192k", "-f", "adts"],
}
