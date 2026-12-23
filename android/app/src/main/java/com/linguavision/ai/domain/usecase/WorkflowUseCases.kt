package com.linguavision.ai.domain.usecase

import com.linguavision.ai.domain.model.DevicePreset
import com.linguavision.ai.domain.model.JobDraft
import com.linguavision.ai.domain.model.PlanConfig
import com.linguavision.ai.domain.model.VideoQuality

data class UpscaleCheckResult(
    val isUpscale: Boolean,
    val message: String?
)

data class ValidationResult(
    val isValid: Boolean,
    val errors: List<String> = emptyList()
)

class EstimateUpscaleUseCase {
    operator fun invoke(sourceHeightPx: Int, targetQuality: VideoQuality): UpscaleCheckResult {
        if (sourceHeightPx <= 0 || targetQuality == VideoQuality.ORIGINAL) {
            return UpscaleCheckResult(isUpscale = false, message = null)
        }
        val upscaling = targetQuality.heightPx > sourceHeightPx
        return if (upscaling) {
            UpscaleCheckResult(
                isUpscale = true,
                message = "Target ${targetQuality.label} exceeds source ${sourceHeightPx}p. Standard upscaling enlarges pixel dimensions and does not create genuine new image detail."
            )
        } else {
            UpscaleCheckResult(isUpscale = false, message = null)
        }
    }
}

class ValidateJobDraftUseCase {
    operator fun invoke(draft: JobDraft, plan: PlanConfig): ValidationResult {
        val errors = mutableListOf<String>()

        if (draft.media == null) {
            errors += "Please select a video file or provide an authorized video URL."
        }
        if (!draft.hasAnyTransformation) {
            errors += "Enable at least one option (Voice Translation, Subtitles, Quality Conversion, or Device Optimization)."
        }
        if (draft.enableQualityConversion && draft.targetQuality != VideoQuality.ORIGINAL) {
            if (draft.targetQuality !in plan.allowedResolutions) {
                errors += "${draft.targetQuality.label} is locked on your ${plan.displayName} plan."
            }
        }
        if (draft.enableDeviceOptimization && draft.devicePreset == DevicePreset.CUSTOM) {
            val w = draft.customWidth.toIntOrNull()
            val h = draft.customHeight.toIntOrNull()
            if (w == null || h == null || w !in 240..3840 || h !in 240..3840 || w % 2 != 0 || h % 2 != 0) {
                errors += "Custom resolution must use even numbers between 240 and 3840."
            }
        }
        if (draft.enableSubtitles && draft.subtitleFormats.isEmpty()) {
            errors += "Select at least one subtitle export format (SRT or WebVTT)."
        }

        return ValidationResult(isValid = errors.isEmpty(), errors = errors)
    }
}

class BuildPlannedStagesUseCase {
    operator fun invoke(draft: JobDraft): List<String> {
        val stages = mutableListOf("FFprobe metadata check")
        val needsAsr = draft.enableVoiceTranslation || draft.enableSubtitles

        if (needsAsr) {
            stages += "Extract 16 kHz audio"
            if (draft.preserveBackgroundAudio) {
                stages += "Optional vocal separation (Demucs)"
            }
            stages += "Speech recognition & language detection (shared once)"
            if (draft.enableDiarization) {
                stages += "Optional speaker diarization (Pyannote)"
            }
            stages += "NLP preprocessing (spaCy / Indic NLP)"
        }
        if (draft.enableVoiceTranslation) {
            stages += "Machine translation → ${draft.targetVoiceLang.uppercase()}"
            stages += "TTS voice generation & audio sync"
        }
        if (draft.enableSubtitles) {
            stages += "Subtitle translation / formatting (${draft.subtitleMode.label})"
        }

        val needsVideoEncode =
            (draft.enableQualityConversion && draft.targetQuality != VideoQuality.ORIGINAL) ||
                (draft.enableDeviceOptimization && draft.devicePreset != DevicePreset.ORIGINAL) ||
                (draft.enableSubtitles && draft.subtitleMode.name != "SOFT")

        stages += if (needsVideoEncode) {
            "FFmpeg conditional video render & mux"
        } else {
            "FFmpeg stream-copy video (-c:v copy, zero quality loss)"
        }
        if (!draft.enableVoiceTranslation) {
            stages += "Preserve original audio stream (-c:a copy)"
        }
        stages += "Upload output & generate signed preview URL"
        return stages
    }
}
