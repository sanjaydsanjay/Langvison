package com.linguavision.ai.core.network

import com.linguavision.ai.core.network.dto.AudioExportCreateDto
import com.linguavision.ai.core.network.dto.AudioExportResponseDto
import com.linguavision.ai.core.network.dto.CreateJobRequestDto
import com.linguavision.ai.core.network.dto.DownloadJobDto
import com.linguavision.ai.core.network.dto.InspectDownloadRequestDto
import com.linguavision.ai.core.network.dto.InspectDownloadResponseDto
import com.linguavision.ai.core.network.dto.ItemsWrapperDto
import com.linguavision.ai.core.network.dto.JobEstimateResponseDto
import com.linguavision.ai.core.network.dto.LanguageDto
import com.linguavision.ai.core.network.dto.PlanConfigDto
import com.linguavision.ai.core.network.dto.ProfileDto
import com.linguavision.ai.core.network.dto.ProfilePatchResponseDto
import com.linguavision.ai.core.network.dto.ProfileUpdateRequestDto
import com.linguavision.ai.core.network.dto.ProjectCreateRequestDto
import com.linguavision.ai.core.network.dto.ProjectDto
import com.linguavision.ai.core.network.dto.ProjectUpdateRequestDto
import com.linguavision.ai.core.network.dto.PromoteDownloadResponseDto
import com.linguavision.ai.core.network.dto.StartDownloadRequestDto
import com.linguavision.ai.core.network.dto.StatusOnlyDto
import com.linguavision.ai.core.network.dto.SubscriptionSummaryDto
import com.linguavision.ai.core.network.dto.UploadCompleteResponseDto
import com.linguavision.ai.core.network.dto.UploadInitRequestDto
import com.linguavision.ai.core.network.dto.UploadInitResponseDto
import com.linguavision.ai.core.network.dto.UploadedVideoDto
import com.linguavision.ai.core.network.dto.UsageSummaryDto
import com.linguavision.ai.core.network.dto.VideoJobDto
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * Retrofit contract matching ONLY existing implemented FastAPI /api/v1 endpoints.
 * Unimplemented doc-planned routes are listed explicitly in docs/DEVELOPMENT_TASKS.md.
 */
interface ApiService {
    // Account, Plans, Subscriptions, Languages
    @GET("profile")
    suspend fun getProfile(): ProfileDto

    @PATCH("profile")
    suspend fun updateProfile(@Body request: ProfileUpdateRequestDto): ProfilePatchResponseDto

    @DELETE("profile")
    suspend fun requestAccountDeletion(): StatusOnlyDto

    @GET("plans")
    suspend fun getPlans(): ItemsWrapperDto<PlanConfigDto>

    @GET("subscriptions/me")
    suspend fun getMySubscription(): SubscriptionSummaryDto

    @GET("usage/summary")
    suspend fun getUsageSummary(): UsageSummaryDto

    @GET("languages")
    suspend fun getLanguages(@Query("capability") capability: String? = null): ItemsWrapperDto<LanguageDto>

    // Projects
    @GET("projects")
    suspend fun listProjects(
        @Query("archived") archived: Boolean = false,
        @Query("search") search: String? = null,
        @Query("limit") limit: Int = 20
    ): ItemsWrapperDto<ProjectDto>

    @POST("projects")
    suspend fun createProject(@Body request: ProjectCreateRequestDto): ProjectDto

    @GET("projects/{projectId}")
    suspend fun getProject(@Path("projectId") projectId: String): ProjectDto

    @PATCH("projects/{projectId}")
    suspend fun updateProject(
        @Path("projectId") projectId: String,
        @Body request: ProjectUpdateRequestDto
    ): ProjectDto

    @DELETE("projects/{projectId}")
    suspend fun deleteProject(@Path("projectId") projectId: String): Response<Unit>

    // Video Uploads
    @POST("uploads/init")
    suspend fun initUpload(@Body request: UploadInitRequestDto): UploadInitResponseDto

    @POST("uploads/{uploadId}/complete")
    suspend fun completeUpload(@Path("uploadId") uploadId: String): UploadCompleteResponseDto

    @GET("uploads/{uploadId}")
    suspend fun getUpload(@Path("uploadId") uploadId: String): UploadedVideoDto

    @DELETE("uploads/{uploadId}")
    suspend fun deleteUpload(@Path("uploadId") uploadId: String): Response<Unit>

    // Video Jobs
    @POST("jobs/estimate")
    suspend fun estimateJob(@Body request: CreateJobRequestDto): JobEstimateResponseDto

    @POST("jobs")
    suspend fun createJob(
        @Body request: CreateJobRequestDto,
        @Header("Idempotency-Key") idempotencyKey: String? = null
    ): VideoJobDto

    @GET("jobs")
    suspend fun listJobs(
        @Query("status") status: String? = null,
        @Query("limit") limit: Int = 20
    ): ItemsWrapperDto<VideoJobDto>

    @GET("jobs/{jobId}")
    suspend fun getJob(@Path("jobId") jobId: String): VideoJobDto

    @POST("jobs/{jobId}/cancel")
    suspend fun cancelJob(@Path("jobId") jobId: String): VideoJobDto

    // Audio Exports
    @POST("audio-exports")
    suspend fun createAudioExport(@Body request: AudioExportCreateDto): AudioExportResponseDto

    @GET("audio-exports/{exportId}")
    suspend fun getAudioExport(@Path("exportId") exportId: String): AudioExportResponseDto

    // Authorized Social / Direct Downloads
    @POST("downloads/inspect")
    suspend fun inspectDownload(@Body request: InspectDownloadRequestDto): InspectDownloadResponseDto

    @POST("downloads")
    suspend fun startDownload(@Body request: StartDownloadRequestDto): DownloadJobDto

    @GET("downloads")
    suspend fun listDownloads(@Query("limit") limit: Int = 20): ItemsWrapperDto<DownloadJobDto>

    @GET("downloads/{downloadId}")
    suspend fun getDownload(@Path("downloadId") downloadId: String): DownloadJobDto

    @POST("downloads/{downloadId}/promote-to-upload")
    suspend fun promoteDownloadToUpload(@Path("downloadId") downloadId: String): PromoteDownloadResponseDto

    @DELETE("downloads/{downloadId}")
    suspend fun deleteDownload(@Path("downloadId") downloadId: String): Response<Unit>
}
