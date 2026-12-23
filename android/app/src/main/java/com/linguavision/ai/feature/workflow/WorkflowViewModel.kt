package com.linguavision.ai.feature.workflow

import androidx.lifecycle.ViewModel
import com.linguavision.ai.domain.model.AudioFormat
import com.linguavision.ai.domain.model.DevicePreset
import com.linguavision.ai.domain.model.FitMode
import com.linguavision.ai.domain.model.JobDraft
import com.linguavision.ai.domain.model.JobStatus
import com.linguavision.ai.domain.model.JobSummaryItem
import com.linguavision.ai.domain.model.PlanConfig
import com.linguavision.ai.domain.model.SubtitleFormat
import com.linguavision.ai.domain.model.SubtitleMode
import com.linguavision.ai.domain.model.SubtitlePosition
import com.linguavision.ai.domain.model.VideoMetadataPreview
import com.linguavision.ai.domain.model.VideoQuality
import com.linguavision.ai.domain.repository.PreviewCatalog
import com.linguavision.ai.domain.usecase.BuildPlannedStagesUseCase
import com.linguavision.ai.domain.usecase.EstimateUpscaleUseCase
import com.linguavision.ai.domain.usecase.UpscaleCheckResult
import com.linguavision.ai.domain.usecase.ValidateJobDraftUseCase
import com.linguavision.ai.domain.usecase.ValidationResult
import com.linguavision.ai.navigation.LanguagePickerMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID

data class WorkflowUiState(
    val draft: JobDraft = JobDraft(),
    val activePlan: PlanConfig = PreviewCatalog.freePlan,
    val urlInputText: String = "",
    val urlError: String? = null,
    val upscaleCheck: UpscaleCheckResult = UpscaleCheckResult(false, null),
    val plannedStages: List<String> = emptyList(),
    val lastValidation: ValidationResult = ValidationResult(true),
    val submittedPreviewJob: JobSummaryItem? = null
)

/**
 * Shared ViewModel scoped to WorkflowGraph so all 4 optional features stay synchronized
 * across Screens 6-12 without losing user choices.
 */
class WorkflowViewModel : ViewModel() {

    private val estimateUpscale = EstimateUpscaleUseCase()
    private val validateJobDraft = ValidateJobDraftUseCase()
    private val buildPlannedStages = BuildPlannedStagesUseCase()

    private val _uiState = MutableStateFlow(
        WorkflowUiState(
            plannedStages = buildPlannedStages(JobDraft())
        )
    )
    val uiState: StateFlow<WorkflowUiState> = _uiState.asStateFlow()

    fun resetDraft() {
        val fresh = JobDraft()
        _uiState.value = WorkflowUiState(
            draft = fresh,
            plannedStages = buildPlannedStages(fresh)
        )
    }

    fun selectLocalMedia(media: VideoMetadataPreview) {
        updateDraft {
            it.copy(
                media = media,
                projectTitle = it.projectTitle.ifBlank { media.displayName.substringBeforeLast('.') }
            )
        }
    }

    fun onUrlChanged(value: String) {
        _uiState.update { it.copy(urlInputText = value, urlError = null) }
    }

    fun confirmAuthorizedUrl(): Boolean {
        val raw = _uiState.value.urlInputText.trim()
        val validScheme = raw.startsWith("https://", ignoreCase = true) || raw.startsWith("http://", ignoreCase = true)
        if (!validScheme || raw.length < 12) {
            _uiState.update {
                it.copy(urlError = "Enter a valid HTTP/HTTPS authorized media URL (official API or permitted direct video link).")
            }
            return false
        }
        val media = VideoMetadataPreview(
            assetId = "url-${UUID.randomUUID().toString().take(8)}",
            displayName = raw.substringAfterLast('/').ifBlank { "authorized_video.mp4" }.take(64),
            sourceType = "authorized_url",
            sourceUri = raw,
            mimeType = "video/mp4",
            fileSizeMb = 0.0,
            durationSec = 0,
            widthPx = 1280,
            heightPx = 720,
            fps = 30,
            detectedLangCode = null,
            detectedLangConfidence = null,
            isPreviewPlaceholder = true
        )
        selectLocalMedia(media)
        return true
    }

    fun updateProjectTitle(title: String) = updateDraft { it.copy(projectTitle = title) }

    fun selectLanguage(mode: LanguagePickerMode, code: String?) {
        updateDraft {
            when (mode) {
                LanguagePickerMode.SOURCE -> it.copy(sourceLangOverride = code)
                LanguagePickerMode.VOICE_TARGET -> it.copy(targetVoiceLang = code ?: "kn")
                LanguagePickerMode.SUBTITLE_TARGET -> it.copy(targetSubtitleLang = code ?: "kn")
            }
        }
    }

    fun toggleVoiceTranslation(enabled: Boolean) = updateDraft { it.copy(enableVoiceTranslation = enabled) }
    fun selectVoiceStyle(style: String) = updateDraft { it.copy(voiceStyle = style) }
    fun togglePreserveBgAudio(enabled: Boolean) = updateDraft { it.copy(preserveBackgroundAudio = enabled) }
    fun toggleDiarization(enabled: Boolean) = updateDraft { it.copy(enableDiarization = enabled) }

    fun toggleQualityConversion(enabled: Boolean) = updateDraft {
        it.copy(
            enableQualityConversion = enabled,
            targetQuality = if (!enabled) VideoQuality.ORIGINAL else if (it.targetQuality == VideoQuality.ORIGINAL) VideoQuality.P720 else it.targetQuality
        )
    }

    fun selectQuality(quality: VideoQuality) = updateDraft {
        it.copy(
            enableQualityConversion = quality != VideoQuality.ORIGINAL,
            targetQuality = quality
        )
    }

    fun toggleDeviceOptimization(enabled: Boolean) = updateDraft {
        it.copy(
            enableDeviceOptimization = enabled,
            devicePreset = if (!enabled) DevicePreset.ORIGINAL else if (it.devicePreset == DevicePreset.ORIGINAL) DevicePreset.MOBILE else it.devicePreset
        )
    }

    fun selectDevicePreset(preset: DevicePreset) = updateDraft {
        it.copy(
            enableDeviceOptimization = preset != DevicePreset.ORIGINAL,
            devicePreset = preset
        )
    }

    fun selectFitMode(fitMode: FitMode) = updateDraft { it.copy(fitMode = fitMode) }
    fun updateCustomWidth(w: String) = updateDraft { it.copy(customWidth = w.filter(Char::isDigit).take(4)) }
    fun updateCustomHeight(h: String) = updateDraft { it.copy(customHeight = h.filter(Char::isDigit).take(4)) }

    fun toggleSubtitles(enabled: Boolean) = updateDraft { it.copy(enableSubtitles = enabled) }
    fun selectSubtitleMode(mode: SubtitleMode) = updateDraft { it.copy(subtitleMode = mode) }
    fun toggleSubtitleFormat(format: SubtitleFormat) = updateDraft { draft ->
        val next = draft.subtitleFormats.toMutableSet()
        if (format in next) next.remove(format) else next.add(format)
        draft.copy(subtitleFormats = next)
    }
    fun updateSubtitleFont(font: String) = updateDraft { it.copy(subtitleStyle = it.subtitleStyle.copy(fontFamily = font)) }
    fun updateSubtitleSize(sizeSp: Int) = updateDraft { it.copy(subtitleStyle = it.subtitleStyle.copy(fontSizeSp = sizeSp)) }
    fun updateSubtitlePosition(position: SubtitlePosition) = updateDraft { it.copy(subtitleStyle = it.subtitleStyle.copy(position = position)) }
    fun updateSubtitleBgOpacity(opacity: Float) = updateDraft { it.copy(subtitleStyle = it.subtitleStyle.copy(bgOpacity = opacity)) }
    fun updateSubtitleColor(colorHex: Long) = updateDraft { it.copy(subtitleStyle = it.subtitleStyle.copy(textColorHex = colorHex)) }
    fun toggleSubtitleOutline(enabled: Boolean) = updateDraft { it.copy(subtitleStyle = it.subtitleStyle.copy(outlineEnabled = enabled)) }

    fun buildPreviewJobIfValid(): JobSummaryItem? {
        val current = _uiState.value
        val validation = validateJobDraft(current.draft, current.activePlan)
        if (!validation.isValid) {
            _uiState.update { it.copy(lastValidation = validation) }
            return null
        }
        val d = current.draft
        val job = JobSummaryItem(
            id = "preview-${UUID.randomUUID().toString().take(8)}",
            title = d.projectTitle.ifBlank { d.media?.displayName ?: "Untitled Video" },
            sourceLang = (d.sourceLangOverride ?: d.media?.detectedLangCode ?: "AUTO").uppercase(),
            voiceTargetLang = if (d.enableVoiceTranslation) d.targetVoiceLang.uppercase() else null,
            subtitleTargetLang = if (d.enableSubtitles) d.targetSubtitleLang.uppercase() else null,
            qualityLabel = if (d.enableQualityConversion) d.targetQuality.label else "Original",
            deviceLabel = if (d.enableDeviceOptimization) "${d.devicePreset.label} (${d.fitMode.label})" else "Original",
            status = JobStatus.PREVIEW_READY,
            progressPercent = 0f,
            stageMessage = "UI Preview Mode — Backend workers (Phase 2/3) are not connected yet. No fake AI run started.",
            createdLabel = "Just configured",
            isPreviewData = true
        )
        _uiState.update { it.copy(lastValidation = validation, submittedPreviewJob = job) }
        return job
    }

    private fun updateDraft(transform: (JobDraft) -> JobDraft) {
        _uiState.update { state ->
            val updated = transform(state.draft)
            val sourceHeight = updated.media?.heightPx ?: 0
            val upscale = if (updated.enableQualityConversion) {
                estimateUpscale(sourceHeight, updated.targetQuality)
            } else {
                UpscaleCheckResult(false, null)
            }
            state.copy(
                draft = updated,
                upscaleCheck = upscale,
                plannedStages = buildPlannedStages(updated),
                lastValidation = ValidationResult(true)
            )
        }
    }
}
