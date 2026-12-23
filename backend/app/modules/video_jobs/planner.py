from dataclasses import dataclass

from app.modules.media_engine.ffmpeg_builder import is_upscale_operation


@dataclass(frozen=True)
class JobPlanRequest:
    enable_voice_translation: bool = False
    enable_subtitles: bool = False
    enable_quality_conversion: bool = False
    enable_device_optimization: bool = False
    target_quality: str | None = None
    device_preset: str | None = None
    subtitle_mode: str | None = None  # none | soft | hardcoded | both
    preserve_background_audio: bool = False
    enable_diarization: bool = False
    source_height: int | None = None
    plan_queue_priority: str = "standard"  # standard | priority


@dataclass(frozen=True)
class ExecutionPlan:
    queue_name: str
    planned_stages: list[str]
    needs_asr: bool
    video_stream_action: str  # copy | reencode
    audio_stream_action: str  # copy | replace_translated
    is_upscale: bool
    upscale_warning: str | None


def build_execution_plan(req: JobPlanRequest) -> ExecutionPlan:
    """Conditional DAG planner: runs ONLY selected features and shares 1 ASR pass."""
    needs_asr = req.enable_voice_translation or req.enable_subtitles
    has_hard_subs = req.enable_subtitles and req.subtitle_mode in ("hardcoded", "both")
    needs_video_reencode = (
        req.enable_quality_conversion or req.enable_device_optimization or has_hard_subs
    )

    stages: list[str] = ["probing"]
    if needs_asr:
        stages.append("extracting_audio")
        if req.preserve_background_audio:
            stages.append("separating_audio")
        stages.append("transcribing")
        if req.enable_diarization:
            stages.append("diarizing")
        stages.append("preprocessing_nlp")
    if req.enable_voice_translation:
        stages.extend(["translating", "synthesizing_tts", "syncing_audio"])
    elif req.enable_subtitles:
        stages.append("translating")
    if req.enable_subtitles:
        stages.append("generating_subtitles")
    stages.extend(["rendering", "uploading_output"])

    if req.plan_queue_priority == "priority":
        queue = "priority"
    elif needs_asr:
        queue = "ai_gpu"
    else:
        queue = "media_cpu"

    upscale = is_upscale_operation(req.source_height, req.target_quality)
    warning = (
        f"Target {req.target_quality} exceeds source {req.source_height}p. "
        "Standard upscaling enlarges pixel dimensions and does not create genuine new image detail."
        if upscale
        else None
    )

    return ExecutionPlan(
        queue_name=queue,
        planned_stages=stages,
        needs_asr=needs_asr,
        video_stream_action="reencode" if needs_video_reencode else "copy",
        audio_stream_action="replace_translated" if req.enable_voice_translation else "copy",
        is_upscale=upscale,
        upscale_warning=warning,
    )
