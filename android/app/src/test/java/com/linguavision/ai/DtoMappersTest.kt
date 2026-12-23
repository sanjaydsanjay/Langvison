package com.linguavision.ai

import com.linguavision.ai.core.common.AppError
import com.linguavision.ai.core.common.mapApiErrorCode
import com.linguavision.ai.core.network.dto.LanguageDto
import com.linguavision.ai.core.network.dto.PlanConfigDto
import com.linguavision.ai.core.network.dto.ProfileDto
import com.linguavision.ai.core.network.dto.VideoJobDto
import com.linguavision.ai.data.mapper.toDomain
import com.linguavision.ai.domain.model.JobStatus
import com.linguavision.ai.domain.model.PlanTier
import com.linguavision.ai.domain.model.VideoQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DtoMappersTest {

    @Test
    fun profileDto_mapsTierCorrectly() {
        val dto = ProfileDto(
            id = "u1",
            email = "test@example.com",
            fullName = "Sanjay",
            planCode = "premium"
        )
        val domain = dto.toDomain()
        assertEquals(PlanTier.PREMIUM, domain.planTier)
        assertEquals("Sanjay", domain.fullName)
    }

    @Test
    fun planConfigDto_includesOriginalAndAllowedResolutions() {
        val dto = PlanConfigDto(
            planCode = "free",
            displayName = "Free",
            monthlyJobLimit = 10,
            monthlyMinutesLimit = 30.0,
            maxUploadSizeMb = 200,
            maxVideoDurationSec = 600,
            allowedResolutions = listOf("360p", "480p", "720p"),
            allowedDevicePresets = listOf("mobile", "desktop"),
            allowedAudioFormats = listOf("mp3", "m4a"),
            allowHardcodedSubs = false,
            allowVttExport = false,
            allowDiarization = false,
            allowVocalSeparation = false,
            queuePriority = "standard",
            retentionDays = 7
        )
        val plan = dto.toDomain()
        assertTrue(VideoQuality.ORIGINAL in plan.allowedResolutions)
        assertTrue(VideoQuality.P720 in plan.allowedResolutions)
        assertTrue(VideoQuality.P2160 !in plan.allowedResolutions)
    }

    @Test
    fun languageDto_preservesKannadaNativeNameAndFlags() {
        val dto = LanguageDto(
            code = "kn",
            bcp47Code = "kn-IN",
            nameEnglish = "Kannada",
            nameNative = "ಕನ್ನಡ",
            script = "Knda",
            isIndic = true,
            asrSupported = true,
            mtSupported = true,
            ttsSupported = true,
            fontFamily = "Noto Sans Kannada",
            isPremiumOnly = false
        )
        val lang = dto.toDomain()
        assertEquals("ಕನ್ನಡ", lang.nameNative)
        assertTrue(lang.isIndic)
        assertTrue(lang.ttsSupported)
    }

    @Test
    fun videoJobDto_mapsFailedErrorState() {
        val dto = VideoJobDto(
            jobId = "12345678-aaaa-bbbb-cccc-000000000000",
            status = "failed",
            queueName = "ai_gpu",
            progressPercent = 12.5,
            errorCode = "PROVIDER_NOT_CONFIGURED",
            errorMessage = "TTS not configured"
        )
        val item = dto.toDomain()
        assertEquals(JobStatus.FAILED, item.status)
        assertEquals("TTS not configured", item.stageMessage)
    }

    @Test
    fun errorCodeMapper_mapsProviderNotConfiguredAndQuota() {
        assertTrue(mapApiErrorCode("PROVIDER_NOT_CONFIGURED", "missing") is AppError.ProviderNotConfigured)
        assertTrue(mapApiErrorCode("QUOTA_EXCEEDED", "limit") is AppError.QuotaExceeded)
        assertTrue(mapApiErrorCode("URL_REJECTED", "ssrf") is AppError.UrlRejected)
    }
}
