package com.linguavision.ai.data.repository

import com.linguavision.ai.core.common.AppError
import com.linguavision.ai.core.common.AppResult
import com.linguavision.ai.core.common.mapApiErrorCode
import com.linguavision.ai.core.database.DownloadDao
import com.linguavision.ai.core.database.LanguageDao
import com.linguavision.ai.core.network.ApiService
import com.linguavision.ai.core.network.JobWebSocketClient
import com.linguavision.ai.core.network.dto.AudioExportCreateDto
import com.linguavision.ai.core.network.dto.CreateJobRequestDto
import com.linguavision.ai.core.network.dto.ErrorEnvelopeDto
import com.linguavision.ai.core.network.dto.InspectDownloadRequestDto
import com.linguavision.ai.core.network.dto.InspectDownloadResponseDto
import com.linguavision.ai.core.network.dto.UploadInitRequestDto
import com.linguavision.ai.core.network.dto.UploadInitResponseDto
import com.linguavision.ai.core.network.dto.UploadedVideoDto
import com.linguavision.ai.core.network.dto.WsJobEventDto
import com.linguavision.ai.data.mapper.toDomain
import com.linguavision.ai.data.mapper.toEntity
import com.linguavision.ai.domain.model.DownloadedMediaItem
import com.linguavision.ai.domain.model.JobSummaryItem
import com.linguavision.ai.domain.model.LanguageOption
import com.linguavision.ai.domain.model.PlanConfig
import com.linguavision.ai.domain.model.UsageSummary
import com.linguavision.ai.domain.model.UserProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import retrofit2.HttpException
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Single repository coordinating Retrofit FastAPI client, Room offline cache,
 * and OkHttp first-frame-authenticated job progress WebSockets.
 * Every failure surfaces truthfully via typed AppError — zero silent fake fallbacks.
 */
@Singleton
class LinguaVisionRepository @Inject constructor(
    private val api: ApiService,
    private val languageDao: LanguageDao,
    private val downloadDao: DownloadDao,
    private val wsClient: JobWebSocketClient,
    private val json: Json
) {

    fun observeCachedLanguages(): Flow<List<LanguageOption>> =
        languageDao.observeAll().map { list -> list.map { it.toDomain() } }

    fun observeCachedDownloads(): Flow<List<DownloadedMediaItem>> =
        downloadDao.observeAll().map { list -> list.map { it.toDomain() } }

    suspend fun fetchProfile(): AppResult<UserProfile> = apiCall { api.getProfile().toDomain() }

    suspend fun fetchPlans(): AppResult<List<PlanConfig>> =
        apiCall { api.getPlans().items.map { it.toDomain() } }

    suspend fun fetchUsageSummary(): AppResult<UsageSummary> =
        apiCall { api.getUsageSummary().toDomain() }

    suspend fun refreshLanguages(): AppResult<List<LanguageOption>> = apiCall {
        val dtos = api.getLanguages().items
        languageDao.upsertAll(dtos.map { it.toEntity() })
        dtos.map { it.toDomain() }
    }

    suspend fun initUpload(request: UploadInitRequestDto): AppResult<UploadInitResponseDto> =
        apiCall { api.initUpload(request) }

    suspend fun completeUpload(uploadId: String): AppResult<UploadedVideoDto> =
        apiCall { api.completeUpload(uploadId) }

    suspend fun createJob(
        request: CreateJobRequestDto,
        idempotencyKey: String? = null
    ): AppResult<JobSummaryItem> = apiCall { api.createJob(request, idempotencyKey).toDomain() }

    suspend fun listJobs(status: String? = null): AppResult<List<JobSummaryItem>> =
        apiCall { api.listJobs(status).items.map { it.toDomain() } }

    suspend fun getJob(jobId: String): AppResult<JobSummaryItem> =
        apiCall { api.getJob(jobId).toDomain() }

    suspend fun cancelJob(jobId: String): AppResult<JobSummaryItem> =
        apiCall { api.cancelJob(jobId).toDomain() }

    suspend fun inspectDownload(platform: String, url: String): AppResult<InspectDownloadResponseDto> =
        apiCall { api.inspectDownload(InspectDownloadRequestDto(platform, url)) }

    suspend fun createAudioExport(request: AudioExportCreateDto): AppResult<Map<String, String>> =
        apiCall { api.createAudioExport(request) }

    fun observeJobProgress(wsUrl: String): Flow<WsJobEventDto> = wsClient.observeJob(wsUrl)

    private suspend fun <T> apiCall(block: suspend () -> T): AppResult<T> = try {
        AppResult.Success(block())
    } catch (e: HttpException) {
        val rawBody = runCatching { e.response()?.errorBody()?.string() }.getOrNull()
        val envelope = rawBody?.let {
            runCatching { json.decodeFromString(ErrorEnvelopeDto.serializer(), it) }.getOrNull()
        }
        AppResult.Error(
            if (envelope != null) {
                mapApiErrorCode(envelope.error.code, envelope.error.message)
            } else {
                when (e.code()) {
                    401 -> AppError.Unauthorized()
                    403 -> AppError.Forbidden("Access denied for this action or plan tier.")
                    429 -> AppError.QuotaExceeded("Rate or plan quota limit exceeded.")
                    503 -> AppError.ProviderNotConfigured("Requested backend service or AI provider is not configured.")
                    else -> AppError.Server("HTTP_${e.code()}", e.message())
                }
            }
        )
    } catch (e: IOException) {
        AppResult.Error(AppError.Network(e.message ?: "Unable to reach LinguaVision server."))
    } catch (e: Exception) {
        AppResult.Error(AppError.Server("CLIENT_ERROR", e.message ?: "Unexpected error."))
    }
}
