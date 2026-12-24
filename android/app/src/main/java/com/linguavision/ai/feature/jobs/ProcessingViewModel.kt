package com.linguavision.ai.feature.jobs

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.linguavision.ai.BuildConfig
import com.linguavision.ai.core.common.AppResult
import com.linguavision.ai.data.mapper.mapRawJobStatus
import com.linguavision.ai.data.repository.LinguaVisionRepository
import com.linguavision.ai.domain.model.JobStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LiveProcessingUiState(
    val jobId: String = "",
    val status: JobStatus = JobStatus.PREVIEW_READY,
    val progressPercent: Float = 0f,
    val stageMessage: String = "Awaiting backend worker connection",
    val isLiveConnected: Boolean = false,
    val usingPollingFallback: Boolean = false,
    val errorCode: String? = null,
    val errorMessage: String? = null,
    val previewModeNotice: Boolean = BuildConfig.UI_PREVIEW_MODE
)

/**
 * Real-time job status ViewModel.
 * - In UI_PREVIEW_MODE, stays honestly at 0% (zero fake progress bars).
 * - When connected to the live FastAPI backend, streams first-frame-authenticated
 *   WebSocket events and falls back cleanly to 3s REST polling on reconnect exhaustion.
 */
@HiltViewModel
class ProcessingViewModel @Inject constructor(
    private val repository: LinguaVisionRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(LiveProcessingUiState())
    val uiState: StateFlow<LiveProcessingUiState> = _uiState.asStateFlow()

    private var watchJob: Job? = null
    private var activeJobId: String? = null

    fun startWatching(jobId: String, wsBaseUrl: String? = null) {
        if (activeJobId == jobId && watchJob?.isActive == true) return
        activeJobId = jobId
        if (BuildConfig.UI_PREVIEW_MODE || jobId.startsWith("preview-") || jobId.startsWith("sample-")) {
            _uiState.update {
                it.copy(
                    jobId = jobId,
                    status = JobStatus.PREVIEW_READY,
                    progressPercent = 0f,
                    stageMessage = "UI Preview Mode — Backend workers not connected yet.",
                    previewModeNotice = true
                )
            }
            return
        }

        watchJob?.cancel()
        watchJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    jobId = jobId,
                    previewModeNotice = false,
                    isLiveConnected = false,
                    usingPollingFallback = false,
                    errorCode = null,
                    errorMessage = null
                )
            }
            val resolvedWsUrl = wsBaseUrl ?: buildDefaultWsUrl(jobId)
            var attempts = 0
            while (attempts < MAX_WS_RETRIES) {
                try {
                    repository.observeJobProgress(resolvedWsUrl).collect { event ->
                        attempts = 0
                        _uiState.update { state ->
                            val resolvedStatus = mapRawJobStatus(event.status)
                                ?: mapRawJobStatus(event.type)
                                ?: mapRawJobStatus(event.state)
                                ?: state.status
                            state.copy(
                                isLiveConnected = true,
                                usingPollingFallback = false,
                                status = resolvedStatus,
                                progressPercent = (event.progressPercent ?: state.progressPercent.toDouble()).toFloat(),
                                stageMessage = event.errorMessage ?: event.stageMessage ?: state.stageMessage,
                                errorCode = event.errorCode,
                                errorMessage = event.errorMessage
                            )
                        }
                    }
                    // Normal clean close on terminal event — stop reconnecting.
                    if (_uiState.value.status in TERMINAL_STATUSES) return@launch
                } catch (_: Throwable) {
                    _uiState.update { it.copy(isLiveConnected = false) }
                }
                attempts++
                delay((1000L * (1L shl attempts.coerceAtMost(4))).coerceAtMost(15_000L))
            }

            // Graceful REST polling fallback every 3s if mobile WebSocket drops persistently.
            _uiState.update { it.copy(isLiveConnected = false, usingPollingFallback = true) }
            pollUntilTerminal(jobId)
        }
    }

    fun cancelActiveJob(jobId: String) {
        if (BuildConfig.UI_PREVIEW_MODE || jobId.startsWith("preview-") || jobId.startsWith("sample-")) return
        viewModelScope.launch {
            when (val res = repository.cancelJob(jobId)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(status = res.data.status, stageMessage = res.data.stageMessage)
                }
                is AppResult.Error -> _uiState.update { it.copy(errorMessage = res.error.message) }
            }
        }
    }

    fun retryActiveJob(jobId: String) {
        if (BuildConfig.UI_PREVIEW_MODE || jobId.startsWith("preview-") || jobId.startsWith("sample-")) return
        viewModelScope.launch {
            when (val res = repository.retryJob(jobId)) {
                is AppResult.Success -> {
                    activeJobId = null
                    _uiState.update {
                        it.copy(
                            status = res.data.status,
                            progressPercent = res.data.progressPercent,
                            stageMessage = res.data.stageMessage,
                            errorCode = null,
                            errorMessage = null
                        )
                    }
                    startWatching(jobId)
                }
                is AppResult.Error -> _uiState.update { it.copy(errorMessage = res.error.message) }
            }
        }
    }

    override fun onCleared() {
        watchJob?.cancel()
        super.onCleared()
    }

    private suspend fun pollUntilTerminal(jobId: String) {
        var consecutiveErrors = 0
        while (true) {
            when (val res = repository.getJob(jobId)) {
                is AppResult.Success -> {
                    consecutiveErrors = 0
                    _uiState.update {
                        it.copy(
                            status = res.data.status,
                            progressPercent = res.data.progressPercent,
                            stageMessage = res.data.stageMessage
                        )
                    }
                    if (res.data.status in TERMINAL_STATUSES) return
                }
                is AppResult.Error -> {
                    consecutiveErrors++
                    _uiState.update { it.copy(errorMessage = res.error.message) }
                    if (consecutiveErrors >= MAX_POLL_ERRORS) return
                }
            }
            delay(3_000L)
        }
    }

    private fun buildDefaultWsUrl(jobId: String): String {
        val base = BuildConfig.API_BASE_URL
            .replaceFirst("https://", "wss://")
            .replaceFirst("http://", "ws://")
            .trimEnd('/')
        return "$base/ws/jobs/$jobId"
    }

    private companion object {
        const val MAX_WS_RETRIES = 5
        const val MAX_POLL_ERRORS = 5
        val TERMINAL_STATUSES = setOf(JobStatus.COMPLETED, JobStatus.FAILED, JobStatus.CANCELLED)
    }
}
