package com.linguavision.ai.feature.workflow

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.linguavision.ai.BuildConfig
import com.linguavision.ai.core.common.AppResult
import com.linguavision.ai.core.network.dto.CreateJobRequestDto
import com.linguavision.ai.core.network.dto.UploadFromUrlRequestDto
import com.linguavision.ai.core.network.dto.UploadInitRequestDto
import com.linguavision.ai.core.workers.VideoUploadWorker
import com.linguavision.ai.data.repository.AuthSessionManager
import com.linguavision.ai.data.repository.LinguaVisionRepository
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
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

data class WorkflowUiState(
    val draft: JobDraft = JobDraft(),
    val activePlan: PlanConfig = PreviewCatalog.freePlan,
    val urlInputText: String = "",
    val urlError: String? = null,
    val upscaleCheck: UpscaleCheckResult = UpscaleCheckResult(false, null),
    val plannedStages: List<String> = emptyList(),
    val lastValidation: ValidationResult = ValidationResult(true),
    val submittedPreviewJob: JobSummaryItem? = null,
    val isSubmitting: Boolean = false,
    val uploadProgressPercent: Int = 0,
    val submitStageMessage: String? = null,
    val submitError: String? = null
)

/**
 * Shared Hilt ViewModel scoped to WorkflowGraph across Screens 6-12.
 * Supports real streaming upload + FFprobe polling + estimate + job creation when
 * authenticated against FastAPI, while keeping UI Preview Mode strictly explicit.
 */
@HiltViewModel
class WorkflowViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val repository: LinguaVisionRepository,
    private val sessionManager: AuthSessionManager
) : ViewModel() {

    private val estimateUpscale = EstimateUpscaleUseCase()
    private val validateJobDraft = ValidateJobDraftUseCase()
    private val buildPlannedStages = BuildPlannedStagesUseCase()

    private val _uiState = MutableStateFlow(
        WorkflowUiState(plannedStages = buildPlannedStages(JobDraft()))
    )
    val uiState: StateFlow<WorkflowUiState> = _uiState.asStateFlow()

    val canUseLiveBackend: Boolean
        get() = !BuildConfig.UI_PREVIEW_MODE && sessionManager.hasActiveSession()

    fun syncActivePlan(plan: PlanConfig) {
        _uiState.update { it.copy(activePlan = plan) }
    }

    fun resetDraft() {
        val fresh = JobDraft()
        _uiState.value = WorkflowUiState(
            activePlan = _uiState.value.activePlan,
            plannedStages = buildPlannedStages(fresh)
        )
    }

    fun clearSubmitError() {
        _uiState.update { it.copy(submitError = null) }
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
            isPreviewPlaceholder = false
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

    /**
     * Explicit UI Preview Mode job builder (never claims backend execution succeeded).
     */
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
            stageMessage = "UI Preview Mode — No live backend job was submitted.",
            createdLabel = "Preview only",
            isPreviewData = true
        )
        _uiState.update { it.copy(lastValidation = validation, submittedPreviewJob = job) }
        return job
    }

    /**
     * Executes the real FastAPI + RustFS + Celery upload/estimate/create flow.
     * Surfaces honest errors on auth, network, entitlement, or unconfigured AI providers.
     */
    fun submitRealVideoJob(onJobCreated: (String) -> Unit) {
        if (_uiState.value.isSubmitting) return
        val current = _uiState.value
        val validation = validateJobDraft(current.draft, current.activePlan)
        if (!validation.isValid) {
            _uiState.update { it.copy(lastValidation = validation) }
            return
        }
        if (BuildConfig.UI_PREVIEW_MODE || !sessionManager.hasActiveSession()) {
            _uiState.update {
                it.copy(
                    submitError = "Real backend submission requires UI_PREVIEW_MODE=false and an active Supabase Auth session."
                )
            }
            return
        }
        val media = current.draft.media ?: return
        if (media.isPreviewPlaceholder || media.sourceUri.isBlank()) {
            _uiState.update {
                it.copy(submitError = "Select a real video file or authorized URL (not demo placeholder metadata).")
            }
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isSubmitting = true,
                    uploadProgressPercent = 0,
                    submitStageMessage = "Preparing upload...",
                    submitError = null
                )
            }

            val uploadId = if (media.sourceType == "authorized_url") {
                ingestFromAuthorizedUrl(media)
            } else {
                uploadLocalFileViaWorker(media)
            } ?: run {
                _uiState.update { it.copy(isSubmitting = false) }
                return@launch
            }

            val ready = awaitUploadReady(uploadId)
            if (!ready) {
                _uiState.update { it.copy(isSubmitting = false) }
                return@launch
            }

            val d = _uiState.value.draft
            val request = CreateJobRequestDto(
                uploadedVideoId = uploadId,
                enableVoiceTranslation = d.enableVoiceTranslation,
                targetVoiceLang = if (d.enableVoiceTranslation) d.targetVoiceLang else null,
                enableSubtitles = d.enableSubtitles,
                targetSubtitleLang = if (d.enableSubtitles) d.targetSubtitleLang else null,
                subtitleMode = when (d.subtitleMode) {
                    SubtitleMode.SOFT -> "soft"
                    SubtitleMode.HARDCODED -> "hardcoded"
                    SubtitleMode.BOTH -> "both"
                },
                subtitleFormats = d.subtitleFormats.map { it.ext }.ifEmpty { listOf("srt") },
                enableQualityConversion = d.enableQualityConversion,
                targetQuality = if (d.enableQualityConversion) d.targetQuality.label.substringBefore(" ") else null,
                enableDeviceOptimization = d.enableDeviceOptimization,
                devicePreset = if (d.enableDeviceOptimization) d.devicePreset.name.lowercase() else null,
                targetWidth = if (d.devicePreset == DevicePreset.CUSTOM) d.customWidth.toIntOrNull() else null,
                targetHeight = if (d.devicePreset == DevicePreset.CUSTOM) d.customHeight.toIntOrNull() else null,
                fitMode = if (d.fitMode == FitMode.CROP) "crop" else "fit"
            )

            _uiState.update { it.copy(submitStageMessage = "Validating execution plan...") }
            when (val est = repository.estimateJob(request)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(
                        upscaleCheck = UpscaleCheckResult(est.data.isUpscale, est.data.upscaleWarning),
                        plannedStages = est.data.plannedStages
                    )
                }
                is AppResult.Error -> {
                    _uiState.update { it.copy(isSubmitting = false, submitError = est.error.message) }
                    return@launch
                }
            }

            _uiState.update { it.copy(submitStageMessage = "Creating processing job...") }
            when (val created = repository.createJob(request, UUID.randomUUID().toString())) {
                is AppResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            uploadProgressPercent = 100,
                            submitStageMessage = null
                        )
                    }
                    onJobCreated(created.data.id)
                }
                is AppResult.Error -> {
                    _uiState.update { it.copy(isSubmitting = false, submitError = created.error.message) }
                }
            }
        }
    }

    private suspend fun ingestFromAuthorizedUrl(media: VideoMetadataPreview): String? {
        _uiState.update { it.copy(submitStageMessage = "Validating authorized URL...") }
        return when (
            val res = repository.uploadFromUrl(
                UploadFromUrlRequestDto(
                    sourceUrl = media.sourceUri,
                    originalFilename = media.displayName
                )
            )
        ) {
            is AppResult.Success -> res.data.uploadId
            is AppResult.Error -> {
                _uiState.update { it.copy(submitError = res.error.message) }
                null
            }
        }
    }

    private suspend fun uploadLocalFileViaWorker(media: VideoMetadataPreview): String? {
        val sizeBytes = if (media.fileSizeBytes > 0L) media.fileSizeBytes else (media.fileSizeMb * 1024 * 1024).toLong()
        if (sizeBytes <= 0L) {
            _uiState.update { it.copy(submitError = "Could not determine selected video file size.") }
            return null
        }
        val normalizedMime = media.mimeType.lowercase().ifBlank { "video/mp4" }
        _uiState.update { it.copy(submitStageMessage = "Requesting secure upload slot...") }
        val init = when (
            val res = repository.initUpload(
                UploadInitRequestDto(
                    originalFilename = media.displayName,
                    mimeType = normalizedMime,
                    fileSizeBytes = sizeBytes
                )
            )
        ) {
            is AppResult.Success -> res.data
            is AppResult.Error -> {
                _uiState.update { it.copy(submitError = res.error.message) }
                return null
            }
        }

        _uiState.update { it.copy(submitStageMessage = "Uploading video stream...") }
        val request = OneTimeWorkRequestBuilder<VideoUploadWorker>()
            .setInputData(
                workDataOf(
                    VideoUploadWorker.KEY_PUT_URL to init.putUrl,
                    VideoUploadWorker.KEY_VIDEO_URI to media.sourceUri,
                    VideoUploadWorker.KEY_MIME_TYPE to normalizedMime,
                    VideoUploadWorker.KEY_SIZE_BYTES to sizeBytes
                )
            )
            .build()
        val wm = WorkManager.getInstance(appContext)
        wm.enqueue(request)

        val finalInfo = wm.getWorkInfoByIdFlow(request.id).first { info ->
            if (info != null) {
                val pct = info.progress.getInt(VideoUploadWorker.KEY_PROGRESS, _uiState.value.uploadProgressPercent)
                _uiState.update { it.copy(uploadProgressPercent = pct) }
            }
            info != null && info.state.isFinished
        }
        if (finalInfo?.state != WorkInfo.State.SUCCEEDED) {
            val err = finalInfo?.outputData?.getString(VideoUploadWorker.KEY_ERROR) ?: "Streaming upload failed."
            _uiState.update { it.copy(submitError = err) }
            return null
        }

        _uiState.update { it.copy(uploadProgressPercent = 100, submitStageMessage = "Verifying uploaded file...") }
        return when (val done = repository.completeUpload(init.uploadId)) {
            is AppResult.Success -> done.data.uploadId
            is AppResult.Error -> {
                _uiState.update { it.copy(submitError = done.error.message) }
                null
            }
        }
    }

    private suspend fun awaitUploadReady(uploadId: String): Boolean {
        _uiState.update { it.copy(submitStageMessage = "Running FFprobe metadata check...") }
        repeat(40) {
            when (val res = repository.getUpload(uploadId)) {
                is AppResult.Success -> {
                    when (res.data.uploadStatus) {
                        "ready" -> return true
                        "failed" -> {
                            _uiState.update {
                                it.copy(submitError = res.data.errorMessage ?: "Video validation failed.")
                            }
                            return false
                        }
                    }
                }
                is AppResult.Error -> {
                    _uiState.update { it.copy(submitError = res.error.message) }
                    return false
                }
            }
            delay(1_500L)
        }
        _uiState.update { it.copy(submitError = "Timed out waiting for FFprobe metadata extraction.") }
        return false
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
                lastValidation = ValidationResult(true),
                submitError = null
            )
        }
    }
}
