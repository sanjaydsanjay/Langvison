package com.linguavision.ai.core.network

import com.linguavision.ai.core.network.dto.WsJobEventDto
import com.linguavision.ai.core.security.SecureTokenStore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Connects to WS /api/v1/ws/jobs/{jobId} using first-frame JWT auth
 * (never puts JWT in URL query strings!).
 */
@Singleton
class JobWebSocketClient @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val tokenStore: SecureTokenStore,
    private val json: Json
) {
    fun observeJob(wsUrl: String): Flow<WsJobEventDto> = callbackFlow {
        val token = tokenStore.getAccessToken()
        if (token.isNullOrBlank()) {
            close(IllegalStateException("Missing auth token for job WebSocket."))
            return@callbackFlow
        }

        val request = Request.Builder().url(wsUrl).build()
        val socket = okHttpClient.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    val authFrame = buildJsonObject {
                        put("type", "auth")
                        put("token", token)
                    }.toString()
                    webSocket.send(authFrame)
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    runCatching {
                        json.decodeFromString(WsJobEventDto.serializer(), text)
                    }.onSuccess { event ->
                        trySend(event)
                        val terminal = setOf("completed", "failed", "cancelled")
                        if (event.type in terminal || event.status in terminal || event.state in terminal) {
                            webSocket.close(1000, "done")
                            close()
                        } else if (event.type == "error") {
                            webSocket.close(1008, "server_error")
                            close()
                        }
                    }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    close(t)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    close()
                }
            }
        )

        awaitClose { socket.cancel() }
    }
}
