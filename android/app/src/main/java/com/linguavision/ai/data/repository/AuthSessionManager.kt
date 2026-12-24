package com.linguavision.ai.data.repository

import com.linguavision.ai.core.datastore.UserPrefsDataStore
import com.linguavision.ai.core.security.SecureTokenStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Coordinates encrypted JWT session state and lightweight onboarding prefs.
 * Zero backend/AI secrets stored on device.
 */
@Singleton
class AuthSessionManager @Inject constructor(
    private val tokenStore: SecureTokenStore,
    private val prefs: UserPrefsDataStore
) {
    val onboardingDone: Flow<Boolean> = prefs.onboardingDone
    val lastTargetLang: Flow<String> = prefs.lastTargetLang
    val sessionActive: StateFlow<Boolean> = tokenStore.sessionActive

    fun hasActiveSession(): Boolean = !tokenStore.getAccessToken().isNullOrBlank()

    fun getAccessToken(): String? = tokenStore.getAccessToken()

    fun saveSession(accessToken: String, refreshToken: String?) {
        tokenStore.saveTokens(accessToken, refreshToken)
    }

    suspend fun markOnboardingCompleted() {
        prefs.setOnboardingDone(true)
    }

    suspend fun rememberTargetLanguage(code: String) {
        prefs.setLastTargetLang(code)
    }

    fun clearSession() {
        tokenStore.clear()
    }
}
