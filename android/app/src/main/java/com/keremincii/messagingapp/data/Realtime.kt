package com.keremincii.messagingapp.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

/** Sunucudan WebSocket ile gelen olay (Go'daki event struct'ı). */
@Serializable
data class ServerEvent(
    val type: String, // "message" | "update" | "read" | "presence" | "typing" | "story"
    val message: Message? = null,
    @SerialName("user_id") val userId: Long = 0,
    @SerialName("up_to") val upTo: Long = 0,
    val online: Boolean? = null,
    @SerialName("last_seen") val lastSeen: String? = null,
)

@Serializable
private data class ClientEvent(
    val type: String,
    val with: Long,
    @SerialName("up_to") val upTo: Long = 0,
)

// WebSocket: anlık mesaj, kopunca 1-30 sn bekleyip tekrar bağlanır
class Realtime(
    private val http: OkHttpClient,
    private val json: Json,
    baseUrl: String,
) {
    private val url = baseUrl.replaceFirst("http", "ws") + "ws"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _events = MutableSharedFlow<ServerEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<ServerEvent> = _events

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected

    @Volatile private var socket: WebSocket? = null
    private var loop: Job? = null
    private var backoff = MIN_BACKOFF

    // Bağlantıyı başlat
    @Synchronized
    fun start() {
        if (loop?.isActive == true) return
        backoff = MIN_BACKOFF
        loop = scope.launch {
            while (isActive) {
                val closed = CompletableDeferred<Unit>()
                // Token'ı OkHttp interceptor'ı ekler (MessagingApp).
                socket = http.newWebSocket(Request.Builder().url(url).build(), Listener(closed))
                closed.await()
                socket = null
                _connected.value = false
                delay(backoff)
                backoff = (backoff * 2).coerceAtMost(MAX_BACKOFF)
            }
        }
    }

    /** "with kullanıcısının upTo'ya kadarki mesajlarını okudum." */
    fun sendRead(with: Long, upTo: Long) {
        socket?.send(json.encodeToString(ClientEvent.serializer(), ClientEvent("read", with, upTo)))
    }

    /** "with kullanıcısına yazıyorum." */
    fun sendTyping(with: Long) {
        socket?.send(json.encodeToString(ClientEvent.serializer(), ClientEvent("typing", with)))
    }

    private inner class Listener(private val closed: CompletableDeferred<Unit>) : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            backoff = MIN_BACKOFF
            _connected.value = true
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            runCatching { json.decodeFromString(ServerEvent.serializer(), text) }
                .onSuccess { _events.tryEmit(it) }
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(1000, null)
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            closed.complete(Unit)
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            closed.complete(Unit)
        }
    }

    private companion object {
        const val MIN_BACKOFF = 1_000L
        const val MAX_BACKOFF = 30_000L
    }
}
