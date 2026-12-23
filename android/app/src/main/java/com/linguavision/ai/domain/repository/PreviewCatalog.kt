package com.linguavision.ai.domain.repository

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

/**
 * Clearly labeled UI Preview Mode sample catalog matching docs/API_DOCUMENTATION.md.
 * Replaced seamlessly by Retrofit + Room repositories in Phase 2/3.
 * Never fabricates AI processing results or fake progress ticks.
 */
object PreviewCatalog {

    val sampleProfile = UserProfile(
        id = "preview-user-01",
        email = "student@linguavision.example",
        fullName = "LinguaVision Preview User",
        planTier = PlanTier.FREE,
        preferredUiLang = "en",
        preferredTargetLang = "kn",
        onboardingDone = true
    )

    val freePlan = PlanConfig(
        tier = PlanTier.FREE,
        displayName = "Free",
        monthlyJobLimit = 10,
        monthlyMinutesLimit = 30.0,
        maxUploadSizeMb = 200,
        maxVideoDurationSec = 600,
        allowedResolutions = listOf(VideoQuality.ORIGINAL, VideoQuality.P360, VideoQuality.P480, VideoQuality.P720),
        allowedDevicePresets = listOf(DevicePreset.ORIGINAL, DevicePreset.MOBILE, DevicePreset.DESKTOP),
        allowedAudioFormats = listOf(AudioFormat.MP3, AudioFormat.M4A),
        allowSubtitleStyling = false,
        allowHardcodedSubs = false,
        allowVttExport = false,
        allowDiarization = false,
        allowVocalSeparation = false,
        allowExpandedLangs = false,
        queuePriority = "standard",
        retentionDays = 7
    )

    val premiumPlan = PlanConfig(
        tier = PlanTier.PREMIUM,
        displayName = "Premium",
        monthlyJobLimit = 100,
        monthlyMinutesLimit = 300.0,
        maxUploadSizeMb = 2048,
        maxVideoDurationSec = 3600,
        allowedResolutions = VideoQuality.entries,
        allowedDevicePresets = DevicePreset.entries,
        allowedAudioFormats = AudioFormat.entries,
        allowSubtitleStyling = true,
        allowHardcodedSubs = true,
        allowVttExport = true,
        allowDiarization = true,
        allowVocalSeparation = true,
        allowExpandedLangs = true,
        queuePriority = "priority",
        retentionDays = 30
    )

    val sampleUsage = UsageSummary(
        planTier = PlanTier.FREE,
        jobsUsed = 2,
        jobsLimit = freePlan.monthlyJobLimit,
        minutesUsed = 4.5,
        minutesLimit = freePlan.monthlyMinutesLimit,
        periodLabel = "UI Preview Quota (configurable via backend)"
    )

    val languages = listOf(
        LanguageOption("en", "en-US", "English", "English", "Latn", false, true, true, true, false),
        LanguageOption("hi", "hi-IN", "Hindi", "हिन्दी", "Deva", true, true, true, true, false),
        LanguageOption("kn", "kn-IN", "Kannada", "ಕನ್ನಡ", "Knda", true, true, true, true, false),
        LanguageOption("ta", "ta-IN", "Tamil", "தமிழ்", "Taml", true, true, true, true, false),
        LanguageOption("te", "te-IN", "Telugu", "తెలుగు", "Telu", true, true, true, true, false),
        LanguageOption("ml", "ml-IN", "Malayalam", "മലയാളം", "Mlym", true, true, true, true, true),
        LanguageOption("mr", "mr-IN", "Marathi", "मराठी", "Deva", true, true, true, true, true),
        LanguageOption("bn", "bn-IN", "Bengali", "বাংলা", "Beng", true, true, true, true, true)
    )

    val sampleJobs = listOf(
        JobSummaryItem(
            id = "sample-job-1",
            title = "Hindi Physics Lecture (Sample Layout)",
            sourceLang = "HI",
            voiceTargetLang = "KN",
            subtitleTargetLang = "KN",
            qualityLabel = "720p",
            deviceLabel = "Mobile (9:16)",
            status = JobStatus.PREVIEW_READY,
            progressPercent = 0f,
            stageMessage = "Backend worker not yet connected — UI layout sample",
            createdLabel = "Sample"
        ),
        JobSummaryItem(
            id = "sample-job-2",
            title = "English Intro — Subtitles Only (Sample)",
            sourceLang = "EN",
            voiceTargetLang = null,
            subtitleTargetLang = "KN",
            qualityLabel = "Original",
            deviceLabel = "Original",
            status = JobStatus.PREVIEW_READY,
            progressPercent = 0f,
            stageMessage = "Original voice preserved (-c:a copy) when run on backend",
            createdLabel = "Sample"
        )
    )

    val sampleDownloads = listOf(
        DownloadedMediaItem(
            id = "dl-sample-1",
            title = "Sample Download Slot (Empty until backend runs)",
            kind = "Video",
            formatLabel = "MP4 · 720p",
            sizeLabel = "—",
            savedDateLabel = "Preview"
        )
    )

    fun languageName(code: String?): String {
        if (code == null) return "Auto-Detect"
        return languages.firstOrNull { it.code == code }?.let { "${it.nameEnglish} (${it.nameNative})" }
            ?: code.uppercase()
    }
}
