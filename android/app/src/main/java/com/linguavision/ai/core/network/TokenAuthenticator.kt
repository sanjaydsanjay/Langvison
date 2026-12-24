package com.linguavision.ai.core.network

import com.linguavision.ai.core.security.SecureTokenStore
import okhttp3.Authenticator
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Single-flight 401 token refresh using SupabaseAuthClient.refreshTokenBlocking().
 * Clears expired JWTs cleanly if refresh fails or Supabase is unconfigured so
 * the app redirects deterministically to LoginScreen without looping.
 */
@Singleton
class TokenAuthenticator @Inject constructor(
    private val tokenStore: SecureTokenStore,
    private val supabaseAuthClient: SupabaseAuthClient
) : Authenticator {

    private val lock = Any()

    override fun authenticate(route: Route?, response: Response): Request? {
        val requestToken = response.request.header("Authorization")
            ?.takeIf { it.startsWith("Bearer ", ignoreCase = true) }
            ?.substring(7)
            ?.trim()
        // Never wipe session tokens for unauthenticated requests.
        if (requestToken.isNullOrBlank()) return null

        if (responseCount(response) >= 2) {
            tokenStore.clear()
            return null
        }
        synchronized(lock) {
            val currentToken = tokenStore.getAccessToken()
            // Another concurrent call already refreshed the token; retry once with it.
            if (!currentToken.isNullOrBlank() && currentToken != requestToken) {
                return response.request.newBuilder()
                    .header("Authorization", "Bearer $currentToken")
                    .build()
            }

            val refreshToken = tokenStore.getRefreshToken()
            val refreshed = refreshToken?.let { supabaseAuthClient.refreshTokenBlocking(it) }
            if (refreshed != null) {
                tokenStore.saveTokens(
                    refreshed.accessToken,
                    refreshed.refreshToken ?: refreshToken
                )
                return response.request.newBuilder()
                    .header("Authorization", "Bearer ${refreshed.accessToken}")
                    .build()
            }

            tokenStore.clear()
            return null
        }
    }

    private fun responseCount(response: Response): Int {
        var count = 1
        var prior = response.priorResponse
        while (prior != null) {
            count++
            prior = prior.priorResponse
        }
        return count
    }
}
