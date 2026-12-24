package com.linguavision.ai.data.repository

import com.linguavision.ai.core.common.AppError
import com.linguavision.ai.core.common.AppResult
import com.linguavision.ai.core.common.mapApiErrorCode
import com.linguavision.ai.core.database.DownloadDao
import com.linguavision.ai.core.database.LanguageDao
import com.linguavision.ai.core.network.ApiService
import com.linguavision.ai.core.network.JobWebSocketClient
import com.linguavision.ai.core.network.dto.AudioExportCreateDto
import com.linguavision.ai.core.network.dto.AudioExportResponseDto
import com.linguavision.ai.core.network.dto.CreateJobRequestDto
import com.linguavision.ai.core.network.dto.DownloadJobDto
import com.linguavision.ai.core.network.dto.ErrorEnvelopeDto
import com.linguavision.ai.core.network.dto.GeneratedVideoOutputDto
import com.linguavision.ai.core.network.dto.InspectDownloadRequestDto
import com.linguavision.ai.core.network.dto.InspectDownloadResponseDto
import com.linguavision.ai.core.network.dto.JobEstimateResponseDto
import com.linguavision.ai.core.network.dto.ProfileUpdateRequestDto
import com.linguavision.ai.core.network.dto.ProjectCreateRequestDto
import com.linguavision.ai.core.network.dto.ProjectDto
import com.linguavision.ai.core.network.dto.PromoteDownloadResponseDto
import com.linguavision.ai.core.network.dto.SignedUrlResponseDto
import com.linguavision.ai.core.network.dto.StartDownloadRequestDto
import com.linguavision.ai.core.network.dto.SubscriptionSummaryDto
import com.linguavision.ai.core.network.dto.SubtitleTrackDto
import com.linguavision.ai.core.network.dto.UploadCompleteResponseDto
import com.linguavision.ai.core.network.dto.UploadFromUrlRequestDto
import com.linguavision.ai.core.network.dto.UploadFromUrlResponseDto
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

    suspend fun updateProfile(request: ProfileUpdateRequestDto): AppResult<Unit> =
        apiCall { api.updateProfile(request); Unit }

    suspend fun requestAccountDeletion(): AppResult<String> =
        apiCall { api.requestAccountDeletion().status }

    suspend fun fetchPlans(): AppResult<List<PlanConfig>> =
        apiCall { api.getPlans().items.map { it.toDomain() } }

    suspend fun fetchMySubscription(): AppResult<SubscriptionSummaryDto> =
        apiCall { api.getMySubscription() }

    suspend fun fetchUsageSummary(): AppResult<UsageSummary> =
        apiCall { api.getUsageSummary().toDomain() }

    suspend fun refreshLanguages(): AppResult<List<LanguageOption>> = apiCall {
        val dtos = api.getLanguages().items
        languageDao.upsertAll(dtos.map { it.toEntity() })
        dtos.map { it.toDomain() }
    }

    suspend fun listProjects(search: String? = null): AppResult<List<ProjectDto>> =
        apiCall { api.listProjects(search = search).items }

    suspend fun createProject(title: String, description: String? = null): AppResult<ProjectDto> =
        apiCall { api.createProject(ProjectCreateRequestDto(title, description)) }

    suspend fun deleteProject(projectId: String): AppResult<Unit> = apiCall {
        val resp = api.deleteProject(projectId)
        if (!resp.isSuccessful) throw HttpException(resp)
    }

    suspend fun initUpload(request: UploadInitRequestDto): AppResult<UploadInitResponseDto> =
        apiCall { api.initUpload(request) }

    suspend fun completeUpload(uploadId: String): AppResult<UploadCompleteResponseDto> =
        apiCall { api.completeUpload(uploadId) }

    suspend fun uploadFromUrl(request: UploadFromUrlRequestDto): AppResult<UploadFromUrlResponseDto> =
        apiCall { api.uploadFromUrl(request) }

    suspend fun getUpload(uploadId: String): AppResult<UploadedVideoDto> =
        apiCall { api.getUpload(uploadId) }

    suspend fun estimateJob(request: CreateJobRequestDto): AppResult<JobEstimateResponseDto> =
        apiCall { api.estimateJob(request) }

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

    suspend fun retryJob(jobId: String): AppResult<JobSummaryItem> =
        apiCall { api.retryJob(jobId).toDomain() }

    suspend fun deleteJob(jobId: String): AppResult<Unit> = apiCall {
        val resp = api.deleteJob(jobId)
        if (!resp.isSuccessful) throw HttpException(resp)
    }

    suspend fun listJobSubtitles(
        jobId: String,
        langCode: String? = null,
        format: String? = null
    ): AppResult<List<SubtitleTrackDto>> =
        apiCall { api.listJobSubtitles(jobId, langCode, format).items }

    suspend fun listOutputVideos(): AppResult<List<GeneratedVideoOutputDto>> =
        apiCall { api.listOutputVideos().items }

    suspend fun getVideoSignedUrl(
        videoId: String,
        disposition: String = "attachment"
    ): AppResult<SignedUrlResponseDto> = apiCall { api.getVideoSignedUrl(videoId, disposition) }

    suspend fun getSubtitleSignedUrl(
        subtitleId: String,
        disposition: String = "attachment"
    ): AppResult<SignedUrlResponseDto> = apiCall { api.getSubtitleSignedUrl(subtitleId, disposition) }

    suspend fun listAudioExports(): AppResult<List<AudioExportResponseDto>> =
        apiCall { api.listAudioExports().items }

    suspend fun createAudioExport(request: AudioExportCreateDto): AppResult<AudioExportResponseDto> =
        apiCall { api.createAudioExport(request) }

    suspend fun getAudioExport(exportId: String): AppResult<AudioExportResponseDto> =
        apiCall { api.getAudioExport(exportId) }

    suspend fun deleteAudioExport(exportId: String): AppResult<Unit> = apiCall {
        val resp = api.deleteAudioExport(exportId)
        if (!resp.isSuccessful) throw HttpException(resp)
    }

    suspend fun inspectDownload(platform: String, url: String): AppResult<InspectDownloadResponseDto> =
        apiCall { api.inspectDownload(InspectDownloadRequestDto(platform, url)) }

    suspend fun startDownload(request: StartDownloadRequestDto): AppResult<DownloadJobDto> =
        apiCall { api.startDownload(request) }

    suspend fun listDownloads(): AppResult<List<DownloadJobDto>> =
        apiCall { api.listDownloads().items }

    suspend fun getDownload(downloadId: String): AppResult<DownloadJobDto> =
        apiCall { api.getDownload(downloadId) }

    suspend fun promoteDownloadToUpload(downloadId: String): AppResult<PromoteDownloadResponseDto> =
        apiCall { api.promoteDownloadToUpload(downloadId) }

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
