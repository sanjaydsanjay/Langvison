package com.linguavision.ai.core.network

import com.linguavision.ai.BuildConfig
import com.linguavision.ai.core.common.AppError
import com.linguavision.ai.core.common.AppResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class SupabaseAuthResponseDto(
    @SerialName("access_token") val accessToken: String? = null,
    @SerialName("refresh_token") val refreshToken: String? = null,
    @SerialName("expires_in") val expiresIn: Long? = null,
    @SerialName("token_type") val tokenType: String? = null,
    val msg: String? = null,
    val message: String? = null,
    @SerialName("error_code") val errorCode: String? = null,
    @SerialName("error_description") val errorDescription: String? = null
)

data class AuthTokens(
    val accessToken: String,
    val refreshToken: String?
)

/**
 * Pure OkHttp + Kotlinx REST client for Supabase Auth.
 * Uses ONLY the public project URL and public anon key (NEVER service_role keys!).
 * Returns explicit AppError.ProviderNotConfigured when SUPABASE_URL/ANON_KEY are empty.
 */
@Singleton
class SupabaseAuthClient @Inject constructor(
    private val json: Json
) {
    private val authHttp = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    val isConfigured: Boolean
        get() = BuildConfig.SUPABASE_URL.isNotBlank() && BuildConfig.SUPABASE_ANON_KEY.isNotBlank()

    suspend fun signIn(email: String, password: String): AppResult<AuthTokens> =
        postAuth(
            path = "/auth/v1/token?grant_type=password",
            payload = buildJsonObject {
                put("email", email.trim())
                put("password", password)
            }.toString()
        )

    suspend fun signUp(email: String, password: String, fullName: String): AppResult<AuthTokens?> {
        if (!isConfigured) return notConfiguredError()
        return withContext(Dispatchers.IO) {
            val payload = buildJsonObject {
                put("email", email.trim())
                put("password", password)
                put("data", buildJsonObject { put("full_name", fullName.trim()) })
            }.toString()
            when (val res = executePost("/auth/v1/signup", payload)) {
                is AppResult.Success -> {
                    val access = res.data.accessToken
                    // Email confirmation enabled projects return null access_token until verified.
                    AppResult.Success(
                        if (!access.isNullOrBlank()) AuthTokens(access, res.data.refreshToken) else null
                    )
                }
                is AppResult.Error -> res
            }
        }
    }

    /** Synchronous refresh used safely inside OkHttp TokenAuthenticator's lock. */
    fun refreshTokenBlocking(refreshToken: String): AuthTokens? {
        if (!isConfigured || refreshToken.isBlank()) return null
        val payload = buildJsonObject { put("refresh_token", refreshToken) }.toString()
        val req = buildRequest("/auth/v1/token?grant_type=refresh_token", payload)
        return runCatching {
            authHttp.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string() ?: return@use null
                val dto = json.decodeFromString(SupabaseAuthResponseDto.serializer(), body)
                dto.accessToken?.takeIf { it.isNotBlank() }?.let { AuthTokens(it, dto.refreshToken) }
            }
        }.getOrNull()
    }

    /** Revoke active Supabase session server-side; local tokens are cleared by caller regardless. */
    suspend fun signOut(accessToken: String): AppResult<Unit> {
        if (!isConfigured || accessToken.isBlank()) return AppResult.Success(Unit)
        return withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url(BuildConfig.SUPABASE_URL.trimEnd('/') + "/auth/v1/logout")
                    .header("apikey", BuildConfig.SUPABASE_ANON_KEY)
                    .header("Authorization", "Bearer $accessToken")
                    .post("{}".toRequestBody("application/json".toMediaType()))
                    .build()
                authHttp.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful || resp.code == 401) {
                        AppResult.Success(Unit)
                    } else {
                        AppResult.Error(AppError.Server("SUPABASE_${resp.code}", "Logout request failed."))
                    }
                }
            }.getOrElse { err ->
                AppResult.Error(AppError.Network(err.message ?: "Unable to reach Supabase logout endpoint."))
            }
        }
    }

    private suspend fun postAuth(path: String, payload: String): AppResult<AuthTokens> {
        if (!isConfigured) return notConfiguredError()
        return withContext(Dispatchers.IO) {
            when (val res = executePost(path, payload)) {
                is AppResult.Success -> {
                    val access = res.data.accessToken
                    if (access.isNullOrBlank()) {
                        AppResult.Error(AppError.Unauthorized("Supabase did not return an access token."))
                    } else {
                        AppResult.Success(AuthTokens(access, res.data.refreshToken))
                    }
                }
                is AppResult.Error -> res
            }
        }
    }

    private fun executePost(path: String, payload: String): AppResult<SupabaseAuthResponseDto> = try {
        authHttp.newCall(buildRequest(path, payload)).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            val dto = runCatching {
                json.decodeFromString(SupabaseAuthResponseDto.serializer(), raw)
            }.getOrNull()
            if (resp.isSuccessful && dto != null) {
                AppResult.Success(dto)
            } else {
                val msg = dto?.errorDescription ?: dto?.msg ?: dto?.message
                    ?: "Authentication failed (HTTP ${resp.code})."
                AppResult.Error(
                    when (resp.code) {
                        401, 400 -> AppError.Unauthorized(msg)
                        429 -> AppError.Server("RATE_LIMITED", msg)
                        else -> AppError.Server("SUPABASE_${resp.code}", msg)
                    }
                )
            }
        }
    } catch (e: IOException) {
        AppResult.Error(AppError.Network(e.message ?: "Unable to reach Supabase Auth."))
    }

    private fun buildRequest(path: String, payload: String): Request =
        Request.Builder()
            .url(BuildConfig.SUPABASE_URL.trimEnd('/') + path)
            .header("apikey", BuildConfig.SUPABASE_ANON_KEY)
            .header("Content-Type", "application/json")
            .post(payload.toRequestBody("application/json".toMediaType()))
            .build()

    private fun notConfiguredError(): AppResult.Error = AppResult.Error(
        AppError.ProviderNotConfigured(
            "Supabase Auth is not configured (set public SUPABASE_URL and SUPABASE_ANON_KEY in BuildConfig)."
        )
    )
}
