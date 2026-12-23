package com.linguavision.ai.core.network

import com.linguavision.ai.core.security.SecureTokenStore
import okhttp3.Authenticator
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Single-flight 401 token refresh hook.
 * Clears expired JWTs cleanly when no refresh endpoint/token is configured so
 * the app redirects deterministically to LoginScreen without looping.
 * Wire Supabase /auth/v1/token?grant_type=refresh_token here when deploying live Auth.
 */
@Singleton
class TokenAuthenticator @Inject constructor(
    private val tokenStore: SecureTokenStore
) : Authenticator {

    private val lock = Any()

    override fun authenticate(route: Route?, response: Response): Request? {
        if (responseCount(response) >= 2) {
            tokenStore.clear()
            return null
        }
        synchronized(lock) {
            val requestToken = response.request.header("Authorization")?.removePrefix("Bearer ")?.trim()
            val currentToken = tokenStore.getAccessToken()
            // Another concurrent call already refreshed the token; retry once with it.
            if (!currentToken.isNullOrBlank() && currentToken != requestToken) {
                return response.request.newBuilder()
                    .header("Authorization", "Bearer $currentToken")
                    .build()
            }
            // No live refresh client wired yet — clear stale credentials rather than retrying forever.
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
