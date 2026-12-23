package com.linguavision.ai

import com.linguavision.ai.domain.model.DevicePreset
import com.linguavision.ai.domain.model.JobDraft
import com.linguavision.ai.domain.model.SubtitleFormat
import com.linguavision.ai.domain.model.SubtitleMode
import com.linguavision.ai.domain.model.VideoMetadataPreview
import com.linguavision.ai.domain.model.VideoQuality
import com.linguavision.ai.domain.repository.PreviewCatalog
import com.linguavision.ai.domain.usecase.BuildPlannedStagesUseCase
import com.linguavision.ai.domain.usecase.EstimateUpscaleUseCase
import com.linguavision.ai.domain.usecase.ValidateJobDraftUseCase
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkflowUseCasesTest {

    private val sample720p = VideoMetadataPreview(
        assetId = "a1",
        displayName = "sample.mp4",
        sourceType = "local_upload",
        sourceUri = "",
        mimeType = "video/mp4",
        fileSizeMb = 12.0,
        durationSec = 60,
        widthPx = 1280,
        heightPx = 720,
        fps = 30
    )

    @Test
    fun upscaleCheck_flags1080pFrom720p() {
        val useCase = EstimateUpscaleUseCase()
        val result = useCase(720, VideoQuality.P1080)
        assertTrue(result.isUpscale)
        assertNotNull(result.message)
    }

    @Test
    fun upscaleCheck_doesNotFlag480pFrom720p() {
        val useCase = EstimateUpscaleUseCase()
        val result = useCase(720, VideoQuality.P480)
        assertFalse(result.isUpscale)
    }

    @Test
    fun validator_rejectsEmptyTransformSelection() {
        val useCase = ValidateJobDraftUseCase()
        val draft = JobDraft(media = sample720p)
        val result = useCase(draft, PreviewCatalog.freePlan)
        assertFalse(result.isValid)
    }

    @Test
    fun validator_allowsSubtitlesOnlyWithoutVoiceTranslation() {
        val useCase = ValidateJobDraftUseCase()
        val draft = JobDraft(
            media = sample720p,
            enableVoiceTranslation = false,
            enableSubtitles = true,
            targetSubtitleLang = "kn",
            subtitleMode = SubtitleMode.SOFT,
            subtitleFormats = setOf(SubtitleFormat.SRT)
        )
        val result = useCase(draft, PreviewCatalog.freePlan)
        assertTrue(result.isValid)
    }

    @Test
    fun planner_preservesStreamsWhenOnlySoftSubtitlesSelected() {
        val planner = BuildPlannedStagesUseCase()
        val draft = JobDraft(
            media = sample720p,
            enableVoiceTranslation = false,
            enableSubtitles = true,
            subtitleMode = SubtitleMode.SOFT
        )
        val stages = planner(draft)
        assertTrue(stages.any { it.contains("-c:v copy") })
        assertTrue(stages.any { it.contains("-c:a copy") })
    }

    @Test
    fun planner_sharesSingleAsrWhenVoiceAndSubtitlesBothEnabled() {
        val planner = BuildPlannedStagesUseCase()
        val draft = JobDraft(
            media = sample720p,
            enableVoiceTranslation = true,
            enableSubtitles = true
        )
        val stages = planner(draft)
        assertTrue(stages.count { it.contains("Speech recognition") } == 1)
    }

    @Test
    fun validator_rejectsOddCustomResolution() {
        val useCase = ValidateJobDraftUseCase()
        val draft = JobDraft(
            media = sample720p,
            enableDeviceOptimization = true,
            devicePreset = DevicePreset.CUSTOM,
            customWidth = "1281",
            customHeight = "720"
        )
        val result = useCase(draft, PreviewCatalog.premiumPlan)
        assertFalse(result.isValid)
    }
}
