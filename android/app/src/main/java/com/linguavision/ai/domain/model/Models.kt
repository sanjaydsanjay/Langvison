package com.linguavision.ai.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class PlanTier(val code: String, val displayName: String) {
    FREE("free", "Free"),
    PREMIUM("premium", "Premium")
}

data class UserProfile(
    val id: String,
    val email: String,
    val fullName: String,
    val planTier: PlanTier,
    val preferredUiLang: String = "en",
    val preferredTargetLang: String? = "kn",
    val onboardingDone: Boolean = false
)

data class PlanConfig(
    val tier: PlanTier,
    val displayName: String,
    val monthlyJobLimit: Int,
    val monthlyMinutesLimit: Double,
    val maxUploadSizeMb: Int,
    val maxVideoDurationSec: Int,
    val allowedResolutions: List<VideoQuality>,
    val allowedDevicePresets: List<DevicePreset>,
    val allowedAudioFormats: List<AudioFormat>,
    val allowSubtitleStyling: Boolean,
    val allowHardcodedSubs: Boolean,
    val allowVttExport: Boolean,
    val allowDiarization: Boolean,
    val allowVocalSeparation: Boolean,
    val allowExpandedLangs: Boolean,
    val queuePriority: String,
    val retentionDays: Int
)

data class UsageSummary(
    val planTier: PlanTier,
    val jobsUsed: Int,
    val jobsLimit: Int,
    val minutesUsed: Double,
    val minutesLimit: Double,
    val periodLabel: String
) {
    val jobsFraction: Float
        get() = if (jobsLimit <= 0) 0f else (jobsUsed.toFloat() / jobsLimit).coerceIn(0f, 1f)
    val minutesFraction: Float
        get() = if (minutesLimit <= 0.0) 0f else (minutesUsed / minutesLimit).toFloat().coerceIn(0f, 1f)
}

data class LanguageOption(
    val code: String,
    val bcp47: String,
    val nameEnglish: String,
    val nameNative: String,
    val script: String,
    val isIndic: Boolean,
    val asrSupported: Boolean,
    val mtSupported: Boolean,
    val ttsSupported: Boolean,
    val isPremiumOnly: Boolean = false
)

@Serializable
enum class VideoQuality(val label: String, val heightPx: Int, val isStandard: Boolean) {
    ORIGINAL("Original", 0, true),
    P360("360p", 360, true),
    P480("480p", 480, true),
    P720("720p", 720, true),
    P1080("1080p", 1080, false),
    P1440("1440p", 1440, false),
    P2160("2160p (4K)", 2160, false)
}

@Serializable
enum class DevicePreset(
    val label: String,
    val ratioLabel: String,
    val defaultWidth: Int,
    val defaultHeight: Int,
    val isStandard: Boolean
) {
    ORIGINAL("Original", "Source", 0, 0, true),
    MOBILE("Mobile", "9:16", 1080, 1920, true),
    TABLET("Tablet", "4:3", 1440, 1080, false),
    LAPTOP("Laptop", "16:10", 1920, 1200, false),
    DESKTOP("Desktop", "16:9", 1920, 1080, true),
    CUSTOM("Custom", "W × H", 1280, 720, false)
}

@Serializable
enum class FitMode(val label: String, val description: String) {
    FIT("Fit (Pad)", "Keep full frame with clean bars"),
    CROP("Crop (Fill)", "Fill target frame by center crop")
}

@Serializable
enum class SubtitleMode(val label: String, val description: String) {
    SOFT("Soft Subtitles", "Selectable track, no video re-encode"),
    HARDCODED("Hardcoded (Burn-in)", "Permanently styled onto video frames"),
    BOTH("Soft + Hardcoded", "Embedded track and burned-in preview")
}

@Serializable
enum class SubtitleFormat(val ext: String, val label: String) {
    SRT("srt", "SRT"),
    VTT("vtt", "WebVTT")
}

@Serializable
enum class SubtitlePosition(val label: String) {
    BOTTOM("Bottom"),
    CENTER("Center"),
    TOP("Top")
}

data class SubtitleStyleConfig(
    val fontFamily: String = "Noto Sans Kannada",
    val fontSizeSp: Int = 22,
    val textColorHex: Long = 0xFFFFFFFF,
    val bgOpacity: Float = 0.55f,
    val outlineEnabled: Boolean = true,
    val position: SubtitlePosition = SubtitlePosition.BOTTOM,
    val verticalMarginDp: Int = 32
)

data class VideoMetadataPreview(
    val assetId: String,
    val displayName: String,
    val sourceType: String, // "local_upload" or "authorized_url"
    val sourceUri: String,
    val mimeType: String,
    val fileSizeMb: Double,
    val durationSec: Int,
    val widthPx: Int,
    val heightPx: Int,
    val fps: Int,
    val detectedLangCode: String? = null,
    val detectedLangConfidence: Float? = null,
    val isPreviewPlaceholder: Boolean = true,
    val fileSizeBytes: Long = 0L
)

data class JobDraft(
    val media: VideoMetadataPreview? = null,
    val projectTitle: String = "",
    val sourceLangOverride: String? = null, // null = Auto-Detect
    // All 4 core features are independent and optional
    val enableVoiceTranslation: Boolean = false,
    val targetVoiceLang: String = "kn",
    val voiceStyle: String = "Natural Neutral",
    val preserveBackgroundAudio: Boolean = false,
    val enableDiarization: Boolean = false,
    val enableSubtitles: Boolean = false,
    val targetSubtitleLang: String = "kn",
    val subtitleMode: SubtitleMode = SubtitleMode.SOFT,
    val subtitleFormats: Set<SubtitleFormat> = setOf(SubtitleFormat.SRT),
    val subtitleStyle: SubtitleStyleConfig = SubtitleStyleConfig(),
    val enableQualityConversion: Boolean = false,
    val targetQuality: VideoQuality = VideoQuality.ORIGINAL,
    val enableDeviceOptimization: Boolean = false,
    val devicePreset: DevicePreset = DevicePreset.ORIGINAL,
    val fitMode: FitMode = FitMode.FIT,
    val customWidth: String = "1280",
    val customHeight: String = "720"
) {
    val hasAnyTransformation: Boolean
        get() = enableVoiceTranslation ||
            enableSubtitles ||
            (enableQualityConversion && targetQuality != VideoQuality.ORIGINAL) ||
            (enableDeviceOptimization && devicePreset != DevicePreset.ORIGINAL)
}

@Serializable
enum class JobStatus(val label: String) {
    PREVIEW_READY("Preview Only"),
    QUEUED("Queued"),
    PROBING("Probing"),
    EXTRACTING_AUDIO("Extracting Audio"),
    TRANSCRIBING("Transcribing"),
    TRANSLATING("Translating"),
    SYNTHESIZING_TTS("Generating Voice"),
    GENERATING_SUBTITLES("Building Subtitles"),
    RENDERING("Rendering Video"),
    COMPLETED("Completed"),
    FAILED("Failed"),
    CANCELLED("Cancelled")
}

data class JobSummaryItem(
    val id: String,
    val title: String,
    val sourceLang: String,
    val voiceTargetLang: String?,
    val subtitleTargetLang: String?,
    val qualityLabel: String,
    val deviceLabel: String,
    val status: JobStatus,
    val progressPercent: Float,
    val stageMessage: String,
    val createdLabel: String,
    val isPreviewData: Boolean = true
)

data class DownloadedMediaItem(
    val id: String,
    val title: String,
    val kind: String, // "Video", "Audio", "Subtitles"
    val formatLabel: String,
    val sizeLabel: String,
    val savedDateLabel: String,
    val isPreviewData: Boolean = true
)

@Serializable
enum class AudioTrackType(val label: String, val subtitle: String) {
    ORIGINAL("Original Audio", "Extract untouched speech & sound"),
    TRANSLATED("Translated Voice", "Requires Phase 3 AI dubbing backend"),
    SEPARATED_VOCALS("Separated Vocals", "Optional Demucs separation (Premium)")
}

@Serializable
enum class AudioFormat(val ext: String, val label: String, val isStandard: Boolean) {
    MP3("mp3", "MP3", true),
    M4A("m4a", "M4A", true),
    WAV("wav", "WAV", false),
    AAC("aac", "AAC", false)
}

@Serializable
enum class SocialPlatform(val label: String, val notice: String) {
    YOUTUBE("YouTube", "Official API / creator-authorized media only"),
    INSTAGRAM("Instagram", "Authorized creator media & permitted links only"),
    FACEBOOK("Facebook", "Permitted media URLs & official access only"),
    DIRECT("Direct URL", "Direct HTTPS MP4/WebM/MOV permitted media links")
}

data class AuthorizedFormatOption(
    val id: String,
    val qualityLabel: String,
    val container: String,
    val estimatedSizeLabel: String
)

@Serializable
enum class ComingSoonFeature(
    val title: String,
    val badge: String,
    val tagline: String,
    val description: String,
    val highlights: List<String>
) {
    AI_CARTOON(
        title = "AI Cartoon Video",
        badge = "Coming Soon",
        tagline = "Stylized frame-to-frame animation conversion",
        description = "Transform supported videos into stylized cartoon visuals while preserving audio and subtitles. Scheduled for a post-v1 release once the core translation pipeline is complete.",
        highlights = listOf(
            "Multiple art presets (anime, comic, cel-shaded)",
            "Temporal flicker reduction across frames",
            "Keeps translated voice & subtitles synced"
        )
    ),
    VR_360(
        title = "360° VR Video",
        badge = "Coming Soon",
        tagline = "Spatial equirectangular & VR viewing exports",
        description = "Future module for creating and optimizing 360-degree immersive video formats with spatial subtitle placement. Not active in Release 1.",
        highlights = listOf(
            "Equirectangular projection metadata tagging",
            "Head-locked vs world-locked subtitle anchors",
            "High-resolution bandwidth-aware presets"
        )
    ),
    AI_ENHANCE(
        title = "AI Video Enhancement",
        badge = "Coming Soon",
        tagline = "Neural denoising, restoration & detail recovery",
        description = "Unlike ordinary FFmpeg upscaling (which only resizes pixels), this future module will evaluate neural super-resolution and denoising models on GPU workers.",
        highlights = listOf(
            "Genuine neural restoration vs basic pixel resize",
            "Low-light denoising & compression artifact cleanup",
            "Optional frame interpolation on supported clips"
        )
    )
}
