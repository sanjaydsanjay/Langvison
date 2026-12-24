package com.linguavision.ai.core.network.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ErrorEnvelopeDto(
    val error: ErrorDetailDto
)

@Serializable
data class ErrorDetailDto(
    val code: String,
    val message: String,
    @SerialName("request_id") val requestId: String? = null
)

@Serializable
data class ItemsWrapperDto<T>(
    val items: List<T>,
    @SerialName("next_cursor") val nextCursor: String? = null,
    @SerialName("has_more") val hasMore: Boolean = false
)

@Serializable
data class ProfileDto(
    val id: String,
    val email: String,
    @SerialName("full_name") val fullName: String,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("preferred_ui_lang") val preferredUiLang: String = "en",
    @SerialName("preferred_target_lang") val preferredTargetLang: String? = null,
    @SerialName("onboarding_done") val onboardingDone: Boolean = false,
    @SerialName("plan_code") val planCode: String = "free",
    @SerialName("subscription_status") val subscriptionStatus: String = "active"
)

@Serializable
data class PlanConfigDto(
    @SerialName("plan_code") val planCode: String,
    @SerialName("display_name") val displayName: String,
    @SerialName("monthly_job_limit") val monthlyJobLimit: Int,
    @SerialName("monthly_minutes_limit") val monthlyMinutesLimit: Double,
    @SerialName("max_upload_size_mb") val maxUploadSizeMb: Int,
    @SerialName("max_video_duration_sec") val maxVideoDurationSec: Int,
    @SerialName("allowed_resolutions") val allowedResolutions: List<String>,
    @SerialName("allowed_device_presets") val allowedDevicePresets: List<String>,
    @SerialName("allowed_audio_formats") val allowedAudioFormats: List<String>,
    @SerialName("allow_hardcoded_subs") val allowHardcodedSubs: Boolean,
    @SerialName("allow_vtt_export") val allowVttExport: Boolean,
    @SerialName("allow_diarization") val allowDiarization: Boolean,
    @SerialName("allow_vocal_separation") val allowVocalSeparation: Boolean,
    @SerialName("queue_priority") val queuePriority: String,
    @SerialName("retention_days") val retentionDays: Int
)

@Serializable
data class UsageMetricDto(
    val used: Double,
    val limit: Double
)

@Serializable
data class UsageSummaryDto(
    @SerialName("plan_code") val planCode: String,
    @SerialName("period_start") val periodStart: String,
    @SerialName("period_end") val periodEnd: String,
    val jobs: UsageMetricDto,
    @SerialName("processing_minutes") val processingMinutes: UsageMetricDto,
    @SerialName("max_upload_size_mb") val maxUploadSizeMb: Int,
    @SerialName("allowed_resolutions") val allowedResolutions: List<String>,
    @SerialName("allowed_audio_formats") val allowedAudioFormats: List<String>,
    @SerialName("queue_priority") val queuePriority: String
)

@Serializable
data class LanguageDto(
    val code: String,
    @SerialName("bcp47_code") val bcp47Code: String,
    @SerialName("name_english") val nameEnglish: String,
    @SerialName("name_native") val nameNative: String,
    val script: String,
    @SerialName("is_indic") val isIndic: Boolean,
    @SerialName("asr_supported") val asrSupported: Boolean,
    @SerialName("mt_supported") val mtSupported: Boolean,
    @SerialName("tts_supported") val ttsSupported: Boolean,
    @SerialName("font_family") val fontFamily: String,
    @SerialName("is_premium_only") val isPremiumOnly: Boolean
)

@Serializable
data class UploadInitRequestDto(
    @SerialName("project_id") val projectId: String? = null,
    @SerialName("original_filename") val originalFilename: String,
    @SerialName("mime_type") val mimeType: String,
    @SerialName("file_size_bytes") val fileSizeBytes: Long
)

@Serializable
data class UploadInitResponseDto(
    @SerialName("upload_id") val uploadId: String,
    @SerialName("storage_key") val storageKey: String,
    @SerialName("put_url") val putUrl: String,
    @SerialName("expires_at") val expiresAt: String
)

@Serializable
data class UploadedVideoDto(
    val id: String,
    @SerialName("original_filename") val originalFilename: String,
    @SerialName("mime_type") val mimeType: String,
    @SerialName("duration_sec") val durationSec: Double? = null,
    val width: Int? = null,
    val height: Int? = null,
    @SerialName("detected_lang_code") val detectedLangCode: String? = null,
    @SerialName("upload_status") val uploadStatus: String,
    @SerialName("error_message") val errorMessage: String? = null
)

@Serializable
data class CreateJobRequestDto(
    @SerialName("project_id") val projectId: String? = null,
    @SerialName("uploaded_video_id") val uploadedVideoId: String,
    @SerialName("enable_voice_translation") val enableVoiceTranslation: Boolean = false,
    @SerialName("target_voice_lang") val targetVoiceLang: String? = null,
    @SerialName("enable_subtitles") val enableSubtitles: Boolean = false,
    @SerialName("target_subtitle_lang") val targetSubtitleLang: String? = null,
    @SerialName("subtitle_mode") val subtitleMode: String = "soft",
    @SerialName("subtitle_formats") val subtitleFormats: List<String> = listOf("srt"),
    @SerialName("enable_quality_conversion") val enableQualityConversion: Boolean = false,
    @SerialName("target_quality") val targetQuality: String? = null,
    @SerialName("enable_device_optimization") val enableDeviceOptimization: Boolean = false,
    @SerialName("device_preset") val devicePreset: String? = null,
    @SerialName("target_width") val targetWidth: Int? = null,
    @SerialName("target_height") val targetHeight: Int? = null,
    @SerialName("fit_mode") val fitMode: String = "fit"
)

@Serializable
data class VideoJobDto(
    @SerialName("job_id") val jobId: String,
    val state: String? = null,
    val status: String,
    @SerialName("queue_name") val queueName: String = "media_cpu",
    @SerialName("progress_percent") val progressPercent: Double = 0.0,
    @SerialName("current_stage_message") val currentStageMessage: String? = null,
    @SerialName("is_upscale") val isUpscale: Boolean = false,
    @SerialName("error_code") val errorCode: String? = null,
    @SerialName("error_message") val errorMessage: String? = null,
    @SerialName("ws_path") val wsPath: String? = null,
    @SerialName("planned_stages") val plannedStages: List<String> = emptyList(),
    @SerialName("retry_count") val retryCount: Int? = null
)

@Serializable
data class WsJobEventDto(
    val type: String,
    @SerialName("job_id") val jobId: String? = null,
    val state: String? = null,
    val status: String? = null,
    @SerialName("progress_percent") val progressPercent: Double? = null,
    @SerialName("stage_message") val stageMessage: String? = null,
    @SerialName("generated_video_id") val generatedVideoId: String? = null,
    @SerialName("error_code") val errorCode: String? = null,
    @SerialName("error_message") val errorMessage: String? = null
)

@Serializable
data class InspectDownloadRequestDto(
    val platform: String,
    @SerialName("source_url") val sourceUrl: String
)

@Serializable
data class DownloadFormatDto(
    @SerialName("format_id") val formatId: String,
    val quality: String,
    val container: String,
    @SerialName("file_size_bytes") val fileSizeBytes: Long? = null
)

@Serializable
data class InspectDownloadResponseDto(
    @SerialName("download_job_id") val downloadJobId: String,
    val platform: String,
    val title: String? = null,
    val formats: List<DownloadFormatDto>
)

@Serializable
data class AudioExportCreateDto(
    @SerialName("uploaded_video_id") val uploadedVideoId: String,
    @SerialName("track_type") val trackType: String,
    @SerialName("target_lang_code") val targetLangCode: String? = null,
    val format: String
)

@Serializable
data class AudioExportResponseDto(
    @SerialName("export_id") val exportId: String,
    val status: String,
    val format: String,
    @SerialName("track_type") val trackType: String,
    @SerialName("download_url") val downloadUrl: String? = null,
    @SerialName("error_message") val errorMessage: String? = null
)

@Serializable
data class ProfileUpdateRequestDto(
    @SerialName("full_name") val fullName: String? = null,
    @SerialName("preferred_ui_lang") val preferredUiLang: String? = null,
    @SerialName("preferred_target_lang") val preferredTargetLang: String? = null,
    @SerialName("onboarding_done") val onboardingDone: Boolean? = null
)

@Serializable
data class ProfilePatchResponseDto(
    val id: String,
    @SerialName("full_name") val fullName: String,
    @SerialName("onboarding_done") val onboardingDone: Boolean
)

@Serializable
data class StatusOnlyDto(
    val status: String
)

@Serializable
data class SubscriptionSummaryDto(
    @SerialName("plan_code") val planCode: String,
    @SerialName("display_name") val displayName: String,
    val status: String,
    @SerialName("current_period_start") val currentPeriodStart: String,
    @SerialName("current_period_end") val currentPeriodEnd: String,
    val provider: String
)

@Serializable
data class ProjectDto(
    val id: String,
    val title: String,
    val description: String? = null,
    @SerialName("is_archived") val isArchived: Boolean = false,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null
)

@Serializable
data class ProjectCreateRequestDto(
    val title: String,
    val description: String? = null
)

@Serializable
data class ProjectUpdateRequestDto(
    val title: String? = null,
    val description: String? = null,
    @SerialName("is_archived") val isArchived: Boolean? = null
)

@Serializable
data class UploadCompleteResponseDto(
    @SerialName("upload_id") val uploadId: String,
    val status: String,
    @SerialName("detected_mime") val detectedMime: String
)

@Serializable
data class JobEstimateResponseDto(
    @SerialName("queue_name") val queueName: String,
    @SerialName("planned_stages") val plannedStages: List<String>,
    @SerialName("video_stream_action") val videoStreamAction: String,
    @SerialName("audio_stream_action") val audioStreamAction: String,
    @SerialName("is_upscale") val isUpscale: Boolean,
    @SerialName("upscale_warning") val upscaleWarning: String? = null
)

@Serializable
data class StartDownloadRequestDto(
    @SerialName("download_job_id") val downloadJobId: String,
    @SerialName("format_id") val formatId: String = "direct_source",
    @SerialName("selected_quality") val selectedQuality: String? = "source"
)

@Serializable
data class DownloadJobDto(
    @SerialName("download_job_id") val downloadJobId: String,
    val platform: String,
    @SerialName("source_url") val sourceUrl: String,
    @SerialName("authorization_mode") val authorizationMode: String,
    val title: String? = null,
    @SerialName("selected_format_id") val selectedFormatId: String? = null,
    @SerialName("selected_quality") val selectedQuality: String? = null,
    @SerialName("file_size_bytes") val fileSizeBytes: Long? = null,
    @SerialName("mime_type") val mimeType: String? = null,
    val status: String,
    @SerialName("progress_percent") val progressPercent: Double = 0.0,
    @SerialName("promoted_upload_id") val promotedUploadId: String? = null,
    @SerialName("download_url") val downloadUrl: String? = null,
    @SerialName("error_code") val errorCode: String? = null,
    @SerialName("error_message") val errorMessage: String? = null,
    @SerialName("created_at") val createdAt: String? = null
)

@Serializable
data class PromoteDownloadResponseDto(
    @SerialName("upload_id") val uploadId: String,
    val status: String
)

@Serializable
data class UploadFromUrlRequestDto(
    @SerialName("project_id") val projectId: String? = null,
    @SerialName("source_url") val sourceUrl: String,
    @SerialName("original_filename") val originalFilename: String? = null
)

@Serializable
data class UploadFromUrlResponseDto(
    @SerialName("upload_id") val uploadId: String,
    val status: String,
    @SerialName("mime_type") val mimeType: String,
    @SerialName("source_url") val sourceUrl: String,
    @SerialName("file_size_bytes") val fileSizeBytes: Long
)

@Serializable
data class SubtitleTrackDto(
    val id: String,
    @SerialName("video_job_id") val videoJobId: String,
    @SerialName("lang_code") val langCode: String,
    val format: String,
    @SerialName("is_original_lang") val isOriginalLang: Boolean,
    @SerialName("embed_mode") val embedMode: String,
    @SerialName("file_size_bytes") val fileSizeBytes: Long,
    @SerialName("cue_count") val cueCount: Int,
    @SerialName("download_url") val downloadUrl: String,
    @SerialName("expires_at") val expiresAt: String,
    @SerialName("created_at") val createdAt: String? = null
)

@Serializable
data class GeneratedVideoOutputDto(
    val id: String,
    @SerialName("video_job_id") val videoJobId: String,
    @SerialName("container_format") val containerFormat: String,
    @SerialName("mime_type") val mimeType: String,
    @SerialName("file_size_bytes") val fileSizeBytes: Long,
    @SerialName("duration_sec") val durationSec: Double,
    val width: Int,
    val height: Int,
    val fps: Double? = null,
    @SerialName("video_codec") val videoCodec: String,
    @SerialName("audio_codec") val audioCodec: String? = null,
    @SerialName("has_soft_subtitles") val hasSoftSubtitles: Boolean = false,
    @SerialName("has_hard_subtitles") val hasHardSubtitles: Boolean = false,
    @SerialName("video_was_copied") val videoWasCopied: Boolean = false,
    @SerialName("audio_was_copied") val audioWasCopied: Boolean = false,
    @SerialName("voice_lang_code") val voiceLangCode: String? = null,
    @SerialName("preview_url") val previewUrl: String,
    @SerialName("download_url") val downloadUrl: String,
    @SerialName("expires_at") val expiresAt: String,
    @SerialName("created_at") val createdAt: String? = null
)

@Serializable
data class SignedUrlResponseDto(
    @SerialName("resource_id") val resourceId: String,
    val url: String,
    val disposition: String,
    @SerialName("expires_at") val expiresAt: String
)
