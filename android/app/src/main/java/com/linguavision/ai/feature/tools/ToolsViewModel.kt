package com.linguavision.ai.feature.tools

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.linguavision.ai.BuildConfig
import com.linguavision.ai.core.common.AppResult
import com.linguavision.ai.core.network.dto.AudioExportCreateDto
import com.linguavision.ai.core.network.dto.AudioExportResponseDto
import com.linguavision.ai.core.network.dto.DownloadJobDto
import com.linguavision.ai.core.network.dto.InspectDownloadResponseDto
import com.linguavision.ai.core.network.dto.StartDownloadRequestDto
import com.linguavision.ai.core.network.dto.UploadInitRequestDto
import com.linguavision.ai.core.workers.MediaDownloadWorker
import com.linguavision.ai.core.workers.VideoUploadWorker
import com.linguavision.ai.data.repository.AuthSessionManager
import com.linguavision.ai.data.repository.LinguaVisionRepository
import com.linguavision.ai.domain.model.AudioFormat
import com.linguavision.ai.domain.model.AudioTrackType
import com.linguavision.ai.domain.model.PlanConfig
import com.linguavision.ai.domain.model.SocialPlatform
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AudioToolUiState(
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val exportResult: AudioExportResponseDto? = null
)

data class DownloaderToolUiState(
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val inspected: InspectDownloadResponseDto? = null,
    val activeJob: DownloadJobDto? = null,
    val promotedUploadId: String? = null
)

@HiltViewModel
class ToolsViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val repository: LinguaVisionRepository,
    private val sessionManager: AuthSessionManager
) : ViewModel() {

    private val _audioState = MutableStateFlow(AudioToolUiState())
    val audioState: StateFlow<AudioToolUiState> = _audioState.asStateFlow()

    private val _downloaderState = MutableStateFlow(DownloaderToolUiState())
    val downloaderState: StateFlow<DownloaderToolUiState> = _downloaderState.asStateFlow()

    val isLiveReady: Boolean
        get() = !BuildConfig.UI_PREVIEW_MODE && sessionManager.hasActiveSession()

    fun clearAudioMessages() {
        _audioState.update { it.copy(statusMessage = null, errorMessage = null) }
    }

    fun submitAudioExtraction(
        uriString: String,
        fileName: String,
        mimeType: String,
        sizeBytes: Long,
        trackType: AudioTrackType,
        targetLang: String?,
        format: AudioFormat,
        activePlan: PlanConfig
    ) {
        if (format !in activePlan.allowedAudioFormats) {
            _audioState.update {
                it.copy(errorMessage = "${format.label} audio export requires the Premium plan.")
            }
            return
        }
        if (!isLiveReady) {
            _audioState.update {
                it.copy(
                    statusMessage = "UI Preview Mode — Configured ${trackType.label} → ${format.label}. Connect FastAPI + Supabase Auth for live FFmpeg extraction.",
                    errorMessage = null
                )
            }
            return
        }
        if (sizeBytes <= 0L) {
            _audioState.update { it.copy(errorMessage = "Could not determine selected video file size.") }
            return
        }

        viewModelScope.launch {
            _audioState.update { it.copy(isBusy = true, errorMessage = null, statusMessage = "Initializing upload...", exportResult = null) }
            val normalizedMime = mimeType.lowercase().ifBlank { "video/mp4" }
            val init = when (val res = repository.initUpload(UploadInitRequestDto(originalFilename = fileName, mimeType = normalizedMime, fileSizeBytes = sizeBytes))) {
                is AppResult.Success -> res.data
                is AppResult.Error -> {
                    _audioState.update { it.copy(isBusy = false, errorMessage = res.error.message) }
                    return@launch
                }
            }

            _audioState.update { it.copy(statusMessage = "Uploading source video...") }
            val wm = WorkManager.getInstance(appContext)
            val uploadReq = OneTimeWorkRequestBuilder<VideoUploadWorker>()
                .setInputData(
                    workDataOf(
                        VideoUploadWorker.KEY_PUT_URL to init.putUrl,
                        VideoUploadWorker.KEY_VIDEO_URI to uriString,
                        VideoUploadWorker.KEY_MIME_TYPE to normalizedMime,
                        VideoUploadWorker.KEY_SIZE_BYTES to sizeBytes
                    )
                )
                .build()
            wm.enqueue(uploadReq)
            val upInfo = wm.getWorkInfoByIdFlow(uploadReq.id).first { it != null && it.state.isFinished }
            if (upInfo?.state != WorkInfo.State.SUCCEEDED) {
                _audioState.update {
                    it.copy(isBusy = false, errorMessage = upInfo?.outputData?.getString(VideoUploadWorker.KEY_ERROR) ?: "Upload failed.")
                }
                return@launch
            }

            when (val done = repository.completeUpload(init.uploadId)) {
                is AppResult.Error -> {
                    _audioState.update { it.copy(isBusy = false, errorMessage = done.error.message) }
                    return@launch
                }
                is AppResult.Success -> Unit
            }

            _audioState.update { it.copy(statusMessage = "Waiting for FFprobe check...") }
            var ready = false
            for (attempt in 0 until 40) {
                when (val u = repository.getUpload(init.uploadId)) {
                    is AppResult.Success -> when (u.data.uploadStatus) {
                        "ready" -> {
                            ready = true
                            break
                        }
                        "failed" -> {
                            _audioState.update { it.copy(isBusy = false, errorMessage = u.data.errorMessage ?: "Video probe failed.") }
                            return@launch
                        }
                    }
                    is AppResult.Error -> {
                        _audioState.update { it.copy(isBusy = false, errorMessage = u.error.message) }
                        return@launch
                    }
                }
                delay(1_200L)
            }
            if (!ready) {
                _audioState.update { it.copy(isBusy = false, errorMessage = "Timed out waiting for FFprobe check.") }
                return@launch
            }

            val backendTrack = when (trackType) {
                AudioTrackType.ORIGINAL -> "original"
                AudioTrackType.TRANSLATED -> "translated"
                AudioTrackType.SEPARATED_VOCALS -> "separated_vocals"
            }
            _audioState.update { it.copy(statusMessage = "Extracting ${format.label} audio...") }
            val created = when (
                val res = repository.createAudioExport(
                    AudioExportCreateDto(
                        uploadedVideoId = init.uploadId,
                        trackType = backendTrack,
                        targetLangCode = if (trackType == AudioTrackType.TRANSLATED) targetLang?.trim()?.ifBlank { null } else null,
                        format = format.ext
                    )
                )
            ) {
                is AppResult.Success -> res.data
                is AppResult.Error -> {
                    _audioState.update { it.copy(isBusy = false, errorMessage = res.error.message) }
                    return@launch
                }
            }

            repeat(45) {
                when (val statusRes = repository.getAudioExport(created.exportId)) {
                    is AppResult.Success -> {
                        when (statusRes.data.status) {
                            "completed" -> {
                                _audioState.update {
                                    it.copy(
                                        isBusy = false,
                                        exportResult = statusRes.data,
                                        statusMessage = "Audio ready (${format.label}). Tap Save Audio to download."
                                    )
                                }
                                return@launch
                            }
                            "failed" -> {
                                _audioState.update {
                                    it.copy(isBusy = false, errorMessage = statusRes.data.errorMessage ?: "Audio extraction failed.")
                                }
                                return@launch
                            }
                        }
                    }
                    is AppResult.Error -> {
                        _audioState.update { it.copy(isBusy = false, errorMessage = statusRes.error.message) }
                        return@launch
                    }
                }
                delay(1_200L)
            }
            _audioState.update { it.copy(isBusy = false, errorMessage = "Timed out waiting for audio export.") }
        }
    }

    fun saveAudioToDevice() {
        val exp = _audioState.value.exportResult ?: return
        val url = exp.downloadUrl ?: return
        val mime = when (exp.format.lowercase()) {
            "mp3" -> "audio/mpeg"
            "wav" -> "audio/wav"
            "m4a" -> "audio/mp4"
            "aac" -> "audio/aac"
            else -> "audio/mpeg"
        }
        viewModelScope.launch {
            _audioState.update { it.copy(isBusy = true, statusMessage = "Saving audio to Music/LinguaVision AI...") }
            val req = OneTimeWorkRequestBuilder<MediaDownloadWorker>()
                .setInputData(
                    workDataOf(
                        MediaDownloadWorker.KEY_GET_URL to url,
                        MediaDownloadWorker.KEY_DISPLAY_NAME to "linguavision_${exp.exportId.take(8)}.${exp.format}",
                        MediaDownloadWorker.KEY_MIME_TYPE to mime,
                        MediaDownloadWorker.KEY_DOWNLOAD_ID to exp.exportId,
                        MediaDownloadWorker.KEY_KIND to "Audio",
                        MediaDownloadWorker.KEY_FORMAT_LABEL to exp.format.uppercase()
                    )
                )
                .build()
            val wm = WorkManager.getInstance(appContext)
            wm.enqueue(req)
            val info = wm.getWorkInfoByIdFlow(req.id).first { it != null && it.state.isFinished }
            if (info?.state == WorkInfo.State.SUCCEEDED) {
                _audioState.update { it.copy(isBusy = false, statusMessage = "Saved to Music/LinguaVision AI & Download History.") }
            } else {
                _audioState.update { it.copy(isBusy = false, errorMessage = info?.outputData?.getString(MediaDownloadWorker.KEY_ERROR) ?: "Audio save failed.") }
            }
        }
    }

    fun inspectUrl(platform: SocialPlatform, rawUrl: String) {
        val trimmed = rawUrl.trim()
        if (!trimmed.startsWith("https://") && !trimmed.startsWith("http://")) {
            _downloaderState.update { it.copy(errorMessage = "Enter a valid HTTP/HTTPS URL.", statusMessage = null) }
            return
        }
        if (!isLiveReady) {
            val msg = if (platform != SocialPlatform.DIRECT) {
                "${platform.label} official API adapter is not configured yet. DRM/protected streams are rejected server-side."
            } else {
                "UI Preview Mode — URL syntax valid. Server-side SSRF validation & format inspection run once connected."
            }
            _downloaderState.update { it.copy(statusMessage = msg, errorMessage = null) }
            return
        }
        val platformKey = when (platform) {
            SocialPlatform.YOUTUBE -> "youtube"
            SocialPlatform.INSTAGRAM -> "instagram"
            SocialPlatform.FACEBOOK -> "facebook"
            SocialPlatform.DIRECT -> "direct_authorized"
        }
        viewModelScope.launch {
            _downloaderState.update { it.copy(isBusy = true, errorMessage = null, statusMessage = "Validating URL & formats...", inspected = null, activeJob = null, promotedUploadId = null) }
            when (val res = repository.inspectDownload(platformKey, trimmed)) {
                is AppResult.Success -> _downloaderState.update {
                    it.copy(isBusy = false, inspected = res.data, statusMessage = "Authorized formats retrieved.")
                }
                is AppResult.Error -> _downloaderState.update {
                    it.copy(isBusy = false, errorMessage = res.error.message)
                }
            }
        }
    }

    fun startDownload(formatId: String, quality: String) {
        val inspected = _downloaderState.value.inspected ?: return
        viewModelScope.launch {
            _downloaderState.update { it.copy(isBusy = true, errorMessage = null, statusMessage = "Starting authorized download...") }
            when (
                val started = repository.startDownload(
                    StartDownloadRequestDto(
                        downloadJobId = inspected.downloadJobId,
                        formatId = formatId,
                        selectedQuality = quality
                    )
                )
            ) {
                is AppResult.Error -> {
                    _downloaderState.update { it.copy(isBusy = false, errorMessage = started.error.message) }
                    return@launch
                }
                is AppResult.Success -> _downloaderState.update { it.copy(activeJob = started.data) }
            }
            repeat(60) {
                when (val poll = repository.getDownload(inspected.downloadJobId)) {
                    is AppResult.Success -> {
                        _downloaderState.update { it.copy(activeJob = poll.data) }
                        when (poll.data.status) {
                            "completed" -> {
                                _downloaderState.update { it.copy(isBusy = false, statusMessage = "Download ready.") }
                                return@launch
                            }
                            "failed" -> {
                                _downloaderState.update { it.copy(isBusy = false, errorMessage = poll.data.errorMessage ?: "Download failed.") }
                                return@launch
                            }
                        }
                    }
                    is AppResult.Error -> {
                        _downloaderState.update { it.copy(isBusy = false, errorMessage = poll.error.message) }
                        return@launch
                    }
                }
                delay(1_500L)
            }
            _downloaderState.update { it.copy(isBusy = false, errorMessage = "Timed out waiting for download.") }
        }
    }

    fun saveCompletedDownloadToDevice() {
        val job = _downloaderState.value.activeJob ?: return
        val url = job.downloadUrl ?: return
        viewModelScope.launch {
            _downloaderState.update { it.copy(isBusy = true, statusMessage = "Saving to Movies/LinguaVision AI...") }
            val req = OneTimeWorkRequestBuilder<MediaDownloadWorker>()
                .setInputData(
                    workDataOf(
                        MediaDownloadWorker.KEY_GET_URL to url,
                        MediaDownloadWorker.KEY_DISPLAY_NAME to (job.title ?: "authorized_media.mp4"),
                        MediaDownloadWorker.KEY_MIME_TYPE to (job.mimeType ?: "video/mp4"),
                        MediaDownloadWorker.KEY_DOWNLOAD_ID to job.downloadJobId,
                        MediaDownloadWorker.KEY_KIND to "Video",
                        MediaDownloadWorker.KEY_FORMAT_LABEL to (job.selectedQuality ?: "SOURCE").uppercase()
                    )
                )
                .build()
            val wm = WorkManager.getInstance(appContext)
            wm.enqueue(req)
            val info = wm.getWorkInfoByIdFlow(req.id).first { it != null && it.state.isFinished }
            if (info?.state == WorkInfo.State.SUCCEEDED) {
                _downloaderState.update { it.copy(isBusy = false, statusMessage = "Saved to Movies/LinguaVision AI & Download History.") }
            } else {
                _downloaderState.update { it.copy(isBusy = false, errorMessage = info?.outputData?.getString(MediaDownloadWorker.KEY_ERROR) ?: "Save failed.") }
            }
        }
    }
}
