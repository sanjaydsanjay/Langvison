package com.linguavision.ai.data.mapper

import com.linguavision.ai.core.database.CachedDownloadEntity
import com.linguavision.ai.core.database.CachedLanguageEntity
import com.linguavision.ai.core.network.dto.LanguageDto
import com.linguavision.ai.core.network.dto.PlanConfigDto
import com.linguavision.ai.core.network.dto.ProfileDto
import com.linguavision.ai.core.network.dto.UsageSummaryDto
import com.linguavision.ai.core.network.dto.VideoJobDto
import com.linguavision.ai.domain.model.AudioFormat
import com.linguavision.ai.domain.model.DevicePreset
import com.linguavision.ai.domain.model.DownloadedMediaItem
import com.linguavision.ai.domain.model.JobStatus
import com.linguavision.ai.domain.model.JobSummaryItem
import com.linguavision.ai.domain.model.LanguageOption
import com.linguavision.ai.domain.model.PlanConfig
import com.linguavision.ai.domain.model.PlanTier
import com.linguavision.ai.domain.model.UsageSummary
import com.linguavision.ai.domain.model.UserProfile
import com.linguavision.ai.domain.model.VideoQuality

fun ProfileDto.toDomain(): UserProfile = UserProfile(
    id = id,
    email = email,
    fullName = fullName,
    planTier = if (planCode == "premium") PlanTier.PREMIUM else PlanTier.FREE,
    preferredUiLang = preferredUiLang,
    preferredTargetLang = preferredTargetLang,
    onboardingDone = onboardingDone
)

fun PlanConfigDto.toDomain(): PlanConfig = PlanConfig(
    tier = if (planCode == "premium") PlanTier.PREMIUM else PlanTier.FREE,
    displayName = displayName,
    monthlyJobLimit = monthlyJobLimit,
    monthlyMinutesLimit = monthlyMinutesLimit,
    maxUploadSizeMb = maxUploadSizeMb,
    maxVideoDurationSec = maxVideoDurationSec,
    allowedResolutions = buildList {
        add(VideoQuality.ORIGINAL)
        allowedResolutions.forEach { code ->
            when (code) {
                "360p" -> add(VideoQuality.P360)
                "480p" -> add(VideoQuality.P480)
                "720p" -> add(VideoQuality.P720)
                "1080p" -> add(VideoQuality.P1080)
                "1440p" -> add(VideoQuality.P1440)
                "2160p" -> add(VideoQuality.P2160)
            }
        }
    }.distinct(),
    allowedDevicePresets = buildList {
        add(DevicePreset.ORIGINAL)
        allowedDevicePresets.forEach { code ->
            when (code) {
                "mobile" -> add(DevicePreset.MOBILE)
                "tablet" -> add(DevicePreset.TABLET)
                "laptop" -> add(DevicePreset.LAPTOP)
                "desktop" -> add(DevicePreset.DESKTOP)
                "custom" -> add(DevicePreset.CUSTOM)
            }
        }
    }.distinct(),
    allowedAudioFormats = allowedAudioFormats.mapNotNull { code ->
        AudioFormat.entries.firstOrNull { it.ext.equals(code, ignoreCase = true) }
    },
    allowSubtitleStyling = allowHardcodedSubs,
    allowHardcodedSubs = allowHardcodedSubs,
    allowVttExport = allowVttExport,
    allowDiarization = allowDiarization,
    allowVocalSeparation = allowVocalSeparation,
    allowExpandedLangs = planCode == "premium",
    queuePriority = queuePriority,
    retentionDays = retentionDays
)

fun UsageSummaryDto.toDomain(): UsageSummary = UsageSummary(
    planTier = if (planCode == "premium") PlanTier.PREMIUM else PlanTier.FREE,
    jobsUsed = jobs.used.toInt(),
    jobsLimit = jobs.limit.toInt(),
    minutesUsed = processingMinutes.used,
    minutesLimit = processingMinutes.limit,
    periodLabel = "${periodStart.take(10)} → ${periodEnd.take(10)}"
)

fun LanguageDto.toDomain(): LanguageOption = LanguageOption(
    code = code,
    bcp47 = bcp47Code,
    nameEnglish = nameEnglish,
    nameNative = nameNative,
    script = script,
    isIndic = isIndic,
    asrSupported = asrSupported,
    mtSupported = mtSupported,
    ttsSupported = ttsSupported,
    isPremiumOnly = isPremiumOnly
)

fun LanguageDto.toEntity(): CachedLanguageEntity = CachedLanguageEntity(
    code = code,
    nameEnglish = nameEnglish,
    nameNative = nameNative,
    script = script,
    asrSupported = asrSupported,
    mtSupported = mtSupported,
    ttsSupported = ttsSupported,
    isPremiumOnly = isPremiumOnly
)

fun CachedLanguageEntity.toDomain(): LanguageOption = LanguageOption(
    code = code,
    bcp47 = code,
    nameEnglish = nameEnglish,
    nameNative = nameNative,
    script = script,
    isIndic = script != "Latn",
    asrSupported = asrSupported,
    mtSupported = mtSupported,
    ttsSupported = ttsSupported,
    isPremiumOnly = isPremiumOnly
)

fun CachedDownloadEntity.toDomain(): DownloadedMediaItem = DownloadedMediaItem(
    id = id,
    title = title,
    kind = kind,
    formatLabel = formatLabel,
    sizeLabel = if (sizeBytes > 0) String.format("%.2f MB", sizeBytes / (1024.0 * 1024.0)) else "—",
    savedDateLabel = "Saved",
    isPreviewData = false
)

fun mapRawJobStatus(raw: String?): JobStatus? = when (raw) {
    "queued" -> JobStatus.QUEUED
    "pending_upload", "uploaded", "uploading", "probing" -> JobStatus.PROBING
    "extracting_audio", "separating_audio", "diarizing" -> JobStatus.EXTRACTING_AUDIO
    "transcribing", "aligning", "preprocessing_nlp" -> JobStatus.TRANSCRIBING
    "translating" -> JobStatus.TRANSLATING
    "synthesizing_tts", "syncing_audio" -> JobStatus.SYNTHESIZING_TTS
    "generating_subtitles" -> JobStatus.GENERATING_SUBTITLES
    "rendering", "uploading_output" -> JobStatus.RENDERING
    "completed" -> JobStatus.COMPLETED
    "failed" -> JobStatus.FAILED
    "cancelled" -> JobStatus.CANCELLED
    else -> null
}

fun VideoJobDto.toDomain(): JobSummaryItem {
    val mappedStatus = mapRawJobStatus(status) ?: mapRawJobStatus(state) ?: JobStatus.QUEUED
    return JobSummaryItem(
        id = jobId,
        title = "Job ${jobId.take(8)}",
        sourceLang = "AUTO",
        voiceTargetLang = null,
        subtitleTargetLang = null,
        qualityLabel = "Configured",
        deviceLabel = queueName,
        status = mappedStatus,
        progressPercent = progressPercent.toFloat(),
        stageMessage = errorMessage ?: currentStageMessage ?: mappedStatus.label,
        createdLabel = mappedStatus.label,
        isPreviewData = false
    )
}
