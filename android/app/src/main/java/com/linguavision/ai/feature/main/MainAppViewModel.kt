package com.linguavision.ai.feature.main

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.linguavision.ai.BuildConfig
import com.linguavision.ai.core.common.AppResult
import com.linguavision.ai.core.network.dto.ProjectDto
import com.linguavision.ai.data.repository.AuthSessionManager
import com.linguavision.ai.data.repository.LinguaVisionRepository
import com.linguavision.ai.domain.model.DownloadedMediaItem
import com.linguavision.ai.domain.model.JobSummaryItem
import com.linguavision.ai.domain.model.LanguageOption
import com.linguavision.ai.domain.model.PlanConfig
import com.linguavision.ai.domain.model.UsageSummary
import com.linguavision.ai.domain.model.UserProfile
import com.linguavision.ai.domain.repository.PreviewCatalog
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class MainAppUiState(
    val isLoading: Boolean = false,
    val isLiveSession: Boolean = false,
    val statusNotice: String? = null,
    val profile: UserProfile = PreviewCatalog.sampleProfile,
    val plans: List<PlanConfig> = listOf(PreviewCatalog.freePlan, PreviewCatalog.premiumPlan),
    val usage: UsageSummary = PreviewCatalog.sampleUsage,
    val projects: List<ProjectDto> = emptyList(),
    val jobs: List<JobSummaryItem> = PreviewCatalog.sampleJobs,
    val languages: List<LanguageOption> = PreviewCatalog.languages
)

/**
 * Shared state holder for Home, History, Downloads, Subscription, and Profile tabs.
 * Never fabricates live API successes: when no backend session is active or FastAPI
 * is unreachable (e.g. Docker unavailable), reports statusNotice honestly.
 */
@HiltViewModel
class MainAppViewModel @Inject constructor(
    private val repository: LinguaVisionRepository,
    private val sessionManager: AuthSessionManager
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        MainAppUiState(isLiveSession = sessionManager.hasActiveSession())
    )
    val uiState: StateFlow<MainAppUiState> = _uiState.asStateFlow()

    val cachedDownloads: StateFlow<List<DownloadedMediaItem>> = repository.observeCachedDownloads()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    fun resetOnLogout() {
        _uiState.value = MainAppUiState(
            isLiveSession = false,
            statusNotice = "Signed out. Sign in with Supabase Auth to reconnect live data."
        )
    }

    fun refreshIfAuthenticated() {
        if (_uiState.value.isLoading) return
        val hasSession = sessionManager.hasActiveSession()
        if (!hasSession || BuildConfig.UI_PREVIEW_MODE) {
            _uiState.update {
                it.copy(
                    isLiveSession = hasSession,
                    statusNotice = if (!hasSession) {
                        "UI Preview Mode — Sign in with Supabase Auth to connect live data."
                    } else {
                        "FastAPI backend offline (Docker/WSL pending). Showing honest layout preview."
                    }
                )
            }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, isLiveSession = true, statusNotice = null) }
            val errors = mutableListOf<String>()

            when (val res = repository.fetchProfile()) {
                is AppResult.Success -> _uiState.update { it.copy(profile = res.data) }
                is AppResult.Error -> errors += "Profile: ${res.error.message}"
            }
            when (val res = repository.fetchUsageSummary()) {
                is AppResult.Success -> _uiState.update { it.copy(usage = res.data) }
                is AppResult.Error -> errors += "Usage: ${res.error.message}"
            }
            when (val res = repository.fetchPlans()) {
                is AppResult.Success -> if (res.data.isNotEmpty()) _uiState.update { it.copy(plans = res.data) }
                is AppResult.Error -> errors += "Plans: ${res.error.message}"
            }
            when (val res = repository.refreshLanguages()) {
                is AppResult.Success -> if (res.data.isNotEmpty()) _uiState.update { it.copy(languages = res.data) }
                is AppResult.Error -> errors += "Languages: ${res.error.message}"
            }
            when (val res = repository.listProjects()) {
                is AppResult.Success -> _uiState.update { it.copy(projects = res.data) }
                is AppResult.Error -> errors += "Projects: ${res.error.message}"
            }
            when (val res = repository.listJobs()) {
                is AppResult.Success -> _uiState.update { it.copy(jobs = res.data) }
                is AppResult.Error -> errors += "Jobs: ${res.error.message}"
            }

            _uiState.update {
                it.copy(
                    isLoading = false,
                    statusNotice = if (errors.isEmpty()) null else "Backend unreachable: ${errors.first()}"
                )
            }
        }
    }
}
