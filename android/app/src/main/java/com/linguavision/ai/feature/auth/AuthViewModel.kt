package com.linguavision.ai.feature.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.linguavision.ai.core.common.AppResult
import com.linguavision.ai.core.network.SupabaseAuthClient
import com.linguavision.ai.data.repository.AuthSessionManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AuthUiState(
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val infoMessage: String? = null,
    val isAuthenticated: Boolean = false,
    val isSupabaseConfigured: Boolean = false
)

/**
 * Coordinates real Supabase Auth sign-in/sign-up with Keystore JWT storage.
 * Never fabricates fake tokens when Supabase credentials are absent.
 */
@HiltViewModel
class AuthViewModel @Inject constructor(
    private val authClient: SupabaseAuthClient,
    private val sessionManager: AuthSessionManager
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        AuthUiState(
            isAuthenticated = sessionManager.hasActiveSession(),
            isSupabaseConfigured = authClient.isConfigured
        )
    )
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            sessionManager.sessionActive.collect { active ->
                _uiState.update { state ->
                    if (!active && state.isAuthenticated) {
                        state.copy(
                            isAuthenticated = false,
                            infoMessage = "Your session expired. Please sign in again."
                        )
                    } else {
                        state.copy(isAuthenticated = active)
                    }
                }
            }
        }
    }

    fun signIn(email: String, password: String) {
        if (!email.contains("@") || password.length < 6) {
            _uiState.update { it.copy(errorMessage = "Enter a valid email and 6+ character password.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, infoMessage = null) }
            when (val res = authClient.signIn(email, password)) {
                is AppResult.Success -> {
                    sessionManager.saveSession(res.data.accessToken, res.data.refreshToken)
                    _uiState.update { it.copy(isLoading = false, isAuthenticated = true) }
                }
                is AppResult.Error -> _uiState.update {
                    it.copy(isLoading = false, errorMessage = res.error.message)
                }
            }
        }
    }

    fun signUp(fullName: String, email: String, password: String) {
        if (fullName.isBlank() || !email.contains("@") || password.length < 8) {
            _uiState.update { it.copy(errorMessage = "Enter your name, valid email, and 8+ character password.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, infoMessage = null) }
            when (val res = authClient.signUp(email, password, fullName)) {
                is AppResult.Success -> {
                    val tokens = res.data
                    if (tokens != null) {
                        sessionManager.saveSession(tokens.accessToken, tokens.refreshToken)
                        _uiState.update { it.copy(isLoading = false, isAuthenticated = true) }
                    } else {
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                infoMessage = "Account created. Check your email to verify before signing in."
                            )
                        }
                    }
                }
                is AppResult.Error -> _uiState.update {
                    it.copy(isLoading = false, errorMessage = res.error.message)
                }
            }
        }
    }

    fun logout() {
        val currentToken = sessionManager.getAccessToken()
        sessionManager.clearSession()
        _uiState.update { it.copy(isAuthenticated = false, errorMessage = null, infoMessage = null) }
        if (!currentToken.isNullOrBlank()) {
            viewModelScope.launch { authClient.signOut(currentToken) }
        }
    }

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, infoMessage = null) }
    }
}
