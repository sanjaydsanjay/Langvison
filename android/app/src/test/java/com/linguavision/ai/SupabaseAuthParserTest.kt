package com.linguavision.ai

import com.linguavision.ai.core.network.SupabaseAuthResponseDto
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SupabaseAuthParserTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun parsesSuccessfulLoginPayload() {
        val raw = """
            {"access_token":"eyJhbGci.test","refresh_token":"ref_123","expires_in":3600,"token_type":"bearer"}
        """.trimIndent()
        val dto = json.decodeFromString(SupabaseAuthResponseDto.serializer(), raw)
        assertEquals("eyJhbGci.test", dto.accessToken)
        assertEquals("ref_123", dto.refreshToken)
        assertEquals(3600L, dto.expiresIn)
    }

    @Test
    fun parsesErrorDescriptionWhenInvalidCredentials() {
        val raw = """{"error_description":"Invalid login credentials"}"""
        val dto = json.decodeFromString(SupabaseAuthResponseDto.serializer(), raw)
        assertNull(dto.accessToken)
        assertEquals("Invalid login credentials", dto.errorDescription)
    }
}
