package com.linguavision.ai.core.common

sealed interface AppResult<out T> {
    data class Success<T>(val data: T) : AppResult<T>
    data class Error(val error: AppError) : AppResult<Nothing>
}

sealed class AppError(val message: String) {
    data class Network(val detail: String = "Check your internet connection and retry.") : AppError(detail)
    data class Unauthorized(val detail: String = "Session expired. Please sign in again.") : AppError(detail)
    data class Forbidden(val detail: String) : AppError(detail)
    data class QuotaExceeded(val detail: String) : AppError(detail)
    data class ProviderNotConfigured(val detail: String) : AppError(detail)
    data class UrlRejected(val detail: String) : AppError(detail)
    data class Validation(val detail: String) : AppError(detail)
    data class Server(val code: String, val detail: String) : AppError(detail)
}

fun mapApiErrorCode(code: String?, message: String?): AppError {
    val msg = message ?: "Request failed."
    return when (code) {
        "UNAUTHORIZED" -> AppError.Unauthorized(msg)
        "FORBIDDEN" -> AppError.Forbidden(msg)
        "QUOTA_EXCEEDED", "RATE_LIMITED" -> AppError.QuotaExceeded(msg)
        "PROVIDER_NOT_CONFIGURED" -> AppError.ProviderNotConfigured(msg)
        "URL_REJECTED" -> AppError.UrlRejected(msg)
        "VALIDATION_ERROR", "UNSUPPORTED_MEDIA_TYPE", "FILE_TOO_LARGE" -> AppError.Validation(msg)
        else -> AppError.Server(code ?: "UNKNOWN", msg)
    }
}
