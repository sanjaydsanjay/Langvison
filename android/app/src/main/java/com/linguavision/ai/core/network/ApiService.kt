package com.linguavision.ai.core.network

import com.linguavision.ai.core.network.dto.AudioExportCreateDto
import com.linguavision.ai.core.network.dto.CreateJobRequestDto
import com.linguavision.ai.core.network.dto.InspectDownloadRequestDto
import com.linguavision.ai.core.network.dto.InspectDownloadResponseDto
import com.linguavision.ai.core.network.dto.ItemsWrapperDto
import com.linguavision.ai.core.network.dto.LanguageDto
import com.linguavision.ai.core.network.dto.PlanConfigDto
import com.linguavision.ai.core.network.dto.ProfileDto
import com.linguavision.ai.core.network.dto.UploadInitRequestDto
import com.linguavision.ai.core.network.dto.UploadInitResponseDto
import com.linguavision.ai.core.network.dto.UploadedVideoDto
import com.linguavision.ai.core.network.dto.UsageSummaryDto
import com.linguavision.ai.core.network.dto.VideoJobDto
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface ApiService {
    @GET("profile")
    suspend fun getProfile(): ProfileDto

    @GET("plans")
    suspend fun getPlans(): ItemsWrapperDto<PlanConfigDto>

    @GET("usage/summary")
    suspend fun getUsageSummary(): UsageSummaryDto

    @GET("languages")
    suspend fun getLanguages(@Query("capability") capability: String? = null): ItemsWrapperDto<LanguageDto>

    @POST("uploads/init")
    suspend fun initUpload(@Body request: UploadInitRequestDto): UploadInitResponseDto

    @POST("uploads/{uploadId}/complete")
    suspend fun completeUpload(@Path("uploadId") uploadId: String): UploadedVideoDto

    @GET("uploads/{uploadId}")
    suspend fun getUpload(@Path("uploadId") uploadId: String): UploadedVideoDto

    @POST("jobs")
    suspend fun createJob(
        @Body request: CreateJobRequestDto,
        @Header("Idempotency-Key") idempotencyKey: String? = null
    ): VideoJobDto

    @GET("jobs")
    suspend fun listJobs(@Query("status") status: String? = null): ItemsWrapperDto<VideoJobDto>

    @GET("jobs/{jobId}")
    suspend fun getJob(@Path("jobId") jobId: String): VideoJobDto

    @POST("jobs/{jobId}/cancel")
    suspend fun cancelJob(@Path("jobId") jobId: String): VideoJobDto

    @POST("audio-exports")
    suspend fun createAudioExport(@Body request: AudioExportCreateDto): Map<String, String>

    @POST("downloads/inspect")
    suspend fun inspectDownload(@Body request: InspectDownloadRequestDto): InspectDownloadResponseDto
}
