package com.linguavision.ai.feature.jobs

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.linguavision.ai.BuildConfig
import com.linguavision.ai.core.common.AppResult
import com.linguavision.ai.core.network.dto.GeneratedVideoOutputDto
import com.linguavision.ai.core.workers.MediaDownloadWorker
import com.linguavision.ai.data.repository.AuthSessionManager
import com.linguavision.ai.data.repository.LinguaVisionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class VideoPreviewUiState(
    val isLoading: Boolean = false,
    val isPreviewMode: Boolean = BuildConfig.UI_PREVIEW_MODE,
    val output: GeneratedVideoOutputDto? = null,
    val playbackUrl: String? = null,
    val expiresAt: String? = null,
    val errorMessage: String? = null,
    val isDownloading: Boolean = false,
    val downloadProgressPercent: Int = 0,
    val downloadMessage: String? = null
)

/**
 * Fetches real generated video metadata & short-lived signed URLs for ExoPlayer playback,
 * supports refreshing expired signed URLs, and saves outputs via MediaDownloadWorker + Room.
 */
@HiltViewModel
class VideoPreviewViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val repository: LinguaVisionRepository,
    private val sessionManager: AuthSessionManager
) : ViewModel() {

    private val _uiState = MutableStateFlow(VideoPreviewUiState())
    val uiState: StateFlow<VideoPreviewUiState> = _uiState.asStateFlow()

    fun loadOutputForJob(jobId: String) {
        if (BuildConfig.UI_PREVIEW_MODE || !sessionManager.hasActiveSession() ||
            jobId.startsWith("preview-") || jobId.startsWith("sample-")
        ) {
            _uiState.value = VideoPreviewUiState(
                isPreviewMode = true,
                playbackUrl = null
            )
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, isPreviewMode = false, errorMessage = null) }
            when (val res = repository.listOutputVideos()) {
                is AppResult.Success -> {
                    val match = res.data.firstOrNull { it.videoJobId == jobId || it.id == jobId }
                    if (match == null) {
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                errorMessage = "No generated video output found yet for this job."
                            )
                        }
                    } else {
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                output = match,
                                playbackUrl = match.previewUrl,
                                expiresAt = match.expiresAt
                            )
                        }
                    }
                }
                is AppResult.Error -> {
                    _uiState.update { it.copy(isLoading = false, errorMessage = res.error.message) }
                }
            }
        }
    }

    fun refreshPlaybackUrl() {
        val outputId = _uiState.value.output?.id ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (val res = repository.getVideoSignedUrl(outputId, "inline")) {
                is AppResult.Success -> _uiState.update {
                    it.copy(
                        isLoading = false,
                        playbackUrl = res.data.url,
                        expiresAt = res.data.expiresAt
                    )
                }
                is AppResult.Error -> _uiState.update {
                    it.copy(isLoading = false, errorMessage = res.error.message)
                }
            }
        }
    }

    fun onPlaybackError(reason: String) {
        _uiState.update {
            it.copy(errorMessage = "Playback failed ($reason). Signed URL may have expired — tap Refresh Link.")
        }
    }

    fun downloadOutputToDevice() {
        val output = _uiState.value.output ?: return
        if (_uiState.value.isDownloading) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(isDownloading = true, downloadProgressPercent = 0, downloadMessage = "Requesting signed link...")
            }
            val signedUrl = when (val res = repository.getVideoSignedUrl(output.id, "attachment")) {
                is AppResult.Success -> res.data.url
                is AppResult.Error -> {
                    _uiState.update { it.copy(isDownloading = false, downloadMessage = res.error.message) }
                    return@launch
                }
            }
            val displayName = "linguavision_${output.id.take(8)}.${output.containerFormat}"
            val req = OneTimeWorkRequestBuilder<MediaDownloadWorker>()
                .setInputData(
                    workDataOf(
                        MediaDownloadWorker.KEY_GET_URL to signedUrl,
                        MediaDownloadWorker.KEY_DISPLAY_NAME to displayName,
                        MediaDownloadWorker.KEY_MIME_TYPE to output.mimeType,
                        MediaDownloadWorker.KEY_DOWNLOAD_ID to output.id,
                        MediaDownloadWorker.KEY_KIND to "Video",
                        MediaDownloadWorker.KEY_FORMAT_LABEL to output.containerFormat.uppercase()
                    )
                )
                .build()
            val wm = WorkManager.getInstance(appContext)
            wm.enqueue(req)
            val finalInfo = wm.getWorkInfoByIdFlow(req.id).first { info ->
                if (info != null) {
                    val pct = info.progress.getInt(MediaDownloadWorker.KEY_PROGRESS, _uiState.value.downloadProgressPercent)
                    _uiState.update { it.copy(downloadProgressPercent = pct) }
                }
                info != null && info.state.isFinished
            }
            if (finalInfo?.state == WorkInfo.State.SUCCEEDED) {
                _uiState.update {
                    it.copy(
                        isDownloading = false,
                        downloadProgressPercent = 100,
                        downloadMessage = "Saved to Movies/LinguaVision AI and Download History."
                    )
                }
            } else {
                val err = finalInfo?.outputData?.getString(MediaDownloadWorker.KEY_ERROR) ?: "Download failed."
                _uiState.update { it.copy(isDownloading = false, downloadMessage = err) }
            }
        }
    }
}
