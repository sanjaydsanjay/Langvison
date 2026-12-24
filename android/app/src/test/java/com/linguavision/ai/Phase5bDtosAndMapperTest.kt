package com.linguavision.ai

import com.linguavision.ai.core.network.SupabaseAuthResponseDto
import com.linguavision.ai.core.network.dto.AudioExportResponseDto
import com.linguavision.ai.core.network.dto.GeneratedVideoOutputDto
import com.linguavision.ai.core.network.dto.SignedUrlResponseDto
import com.linguavision.ai.core.network.dto.SubtitleTrackDto
import com.linguavision.ai.core.network.dto.UploadFromUrlRequestDto
import com.linguavision.ai.core.network.dto.UploadFromUrlResponseDto
import com.linguavision.ai.core.network.dto.VideoJobDto
import com.linguavision.ai.core.network.dto.WsJobEventDto
import com.linguavision.ai.data.mapper.mapRawJobStatus
import com.linguavision.ai.data.mapper.toDomain
import com.linguavision.ai.domain.model.JobStatus
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase5bDtosAndMapperTest {

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    @Test
    fun uploadFromUrl_roundTripsSnakeCaseFields() {
        val req = UploadFromUrlRequestDto(
            projectId = "p-1",
            sourceUrl = "https://cdn.example.com/clip.mp4",
            originalFilename = "clip.mp4"
        )
        val encoded = json.encodeToString(UploadFromUrlRequestDto.serializer(), req)
        assertTrue(encoded.contains("\"source_url\""))
        assertTrue(encoded.contains("\"project_id\""))

        val respRaw = """
            {"upload_id":"u-9","status":"uploaded","mime_type":"video/mp4",
             "source_url":"https://cdn.example.com/clip.mp4","file_size_bytes":2048}
        """.trimIndent()
        val resp = json.decodeFromString(UploadFromUrlResponseDto.serializer(), respRaw)
        assertEquals("u-9", resp.uploadId)
        assertEquals(2048L, resp.fileSizeBytes)
    }

    @Test
    fun subtitleTrackAndSignedUrl_decodeBackendPayloads() {
        val subRaw = """
            {"id":"s-1","video_job_id":"j-1","lang_code":"kn","format":"srt",
             "is_original_lang":false,"embed_mode":"soft","file_size_bytes":512,
             "cue_count":14,"style_config_json":{},"download_url":"https://s3/sub.srt",
             "expires_at":"2026-12-24T12:00:00+00:00","created_at":null}
        """.trimIndent()
        val sub = json.decodeFromString(SubtitleTrackDto.serializer(), subRaw)
        assertEquals("kn", sub.langCode)
        assertEquals(14, sub.cueCount)

        val signedRaw = """
            {"resource_id":"s-1","url":"https://s3/fresh","disposition":"attachment",
             "expires_at":"2026-12-24T13:00:00+00:00"}
        """.trimIndent()
        val signed = json.decodeFromString(SignedUrlResponseDto.serializer(), signedRaw)
        assertEquals("attachment", signed.disposition)
    }

    @Test
    fun generatedVideoOutputAndAudioExport_decodeNullableFields() {
        val outRaw = """
            {"id":"gv-1","video_job_id":"j-1","container_format":"mp4","mime_type":"video/mp4",
             "file_size_bytes":10000,"duration_sec":12.5,"width":854,"height":480,"fps":null,
             "video_codec":"h264","audio_codec":null,"video_was_copied":false,"audio_was_copied":true,
             "preview_url":"https://s3/p","download_url":"https://s3/d",
             "expires_at":"2026-12-24T12:00:00+00:00"}
        """.trimIndent()
        val out = json.decodeFromString(GeneratedVideoOutputDto.serializer(), outRaw)
        assertNull(out.fps)
        assertNull(out.audioCodec)
        assertTrue(out.audioWasCopied)

        val audioRaw = """
            {"export_id":"ae-1","status":"queued","format":"mp3","track_type":"original",
             "download_url":null,"error_message":null}
        """.trimIndent()
        val audio = json.decodeFromString(AudioExportResponseDto.serializer(), audioRaw)
        assertEquals("ae-1", audio.exportId)
        assertNull(audio.downloadUrl)
    }

    @Test
    fun wsEventAndJobDto_supportCanonicalStateAndPreventProgressRegression() {
        val wsRaw = """
            {"type":"progress","job_id":"j-1","state":"processing","progress_percent":42.5,
             "stage_message":"Encoding 480p"}
        """.trimIndent()
        val ws = json.decodeFromString(WsJobEventDto.serializer(), wsRaw)
        assertEquals("processing", ws.state)
        assertNull(mapRawJobStatus("progress"))

        val jobRaw = """
            {"job_id":"j-1","state":"queued","status":"queued","queue_name":"media_cpu",
             "progress_percent":0.0,"retry_count":2}
        """.trimIndent()
        val job = json.decodeFromString(VideoJobDto.serializer(), jobRaw)
        assertEquals(2, job.retryCount)
        assertEquals(JobStatus.QUEUED, job.toDomain().status)
    }

    @Test
    fun supabaseAuthError_parsesGoTrueV2MessageAndErrorCode() {
        val raw = """{"error_code":"over_request_rate_limit","message":"Too many requests"}"""
        val dto = json.decodeFromString(SupabaseAuthResponseDto.serializer(), raw)
        assertEquals("over_request_rate_limit", dto.errorCode)
        assertEquals("Too many requests", dto.message)
    }
}
