package com.agrinex.soil.core.net

import com.agrinex.soil.core.protocol.agx1.Agx1Codec
import com.agrinex.soil.core.protocol.agx1.Agx1Frame
import com.agrinex.soil.core.protocol.agx1.Agx1MessageTypes
import com.agrinex.soil.core.protocol.agx1.Agx1StreamDecoder
import com.agrinex.soil.core.protocol.agx1.SequenceTracker
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString

/**
 * AGX1 WebSocket transport. Live updates are optional in the simulator, so a
 * failure here is surfaced as "REST only" rather than silently fabricating a
 * live link.
 */
class Agx1WebSocketClient(
    private val client: OkHttpClient,
    private val scope: CoroutineScope,
    private val listener: Listener,
) {
    interface Listener {
        fun onOpen()
        fun onFrame(frame: Agx1Frame)
        fun onClosed(code: Int, reason: String)
        fun onFailure(message: String)
    }

    private var webSocket: WebSocket? = null
    private var heartbeatJob: Job? = null
    private val outboundSequence = AtomicLong(0)
    private val decoder = Agx1StreamDecoder()
    private val sequences = SequenceTracker()
    private var closedByClient = false

    var unknownFrames: Long = 0
        private set
    var duplicateFrames: Long = 0
        private set
    var sequenceGaps: Long = 0
        private set
    var crcErrors: Long = 0
        private set

    val isOpen: Boolean get() = webSocket != null

    fun connect(wsUrl: String) {
        close()
        closedByClient = false
        decoder.reset()
        sequences.reset()
        outboundSequence.set(0)
        unknownFrames = 0
        duplicateFrames = 0
        sequenceGaps = 0
        crcErrors = 0
        val request = Request.Builder().url(wsUrl).build()
        webSocket = client.newWebSocket(request, socketListener)
    }

    fun send(msgType: Int, payload: JsonObject): Boolean {
        val socket = webSocket ?: return false
        val sequence = outboundSequence.incrementAndGet() and 0xFFFFFFFFL
        val bytes = try {
            Agx1Codec.encode(msgType, sequence, payload)
        } catch (e: Exception) {
            return false
        }
        return socket.send(ByteString.of(*bytes))
    }

    fun close() {
        closedByClient = true
        heartbeatJob?.cancel()
        heartbeatJob = null
        webSocket?.close(1000, "client closed")
        webSocket = null
    }

    private fun startHeartbeat() {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            while (isActive) {
                delay(HEARTBEAT_MS)
                send(Agx1MessageTypes.HEARTBEAT, JsonObject(emptyMap()))
            }
        }
    }

    private val socketListener = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            listener.onOpen()
            send(
                Agx1MessageTypes.HELLO,
                JsonObject(
                    mapOf(
                        "client" to JsonPrimitive("agrinex-soil-android"),
                        "protocol" to JsonPrimitive(1),
                    ),
                ),
            )
            startHeartbeat()
        }

        override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
            val frames = decoder.feed(bytes.toByteArray())
            crcErrors = decoder.crcErrors
            for (frame in frames) {
                val fresh = sequences.accept(frame.sequence)
                duplicateFrames = sequences.duplicates
                sequenceGaps = sequences.gaps
                if (!fresh) continue
                when (frame.msgType) {
                    Agx1MessageTypes.HEARTBEAT -> Unit
                    Agx1MessageTypes.STATUS,
                    Agx1MessageTypes.DEVICE_INFO,
                    Agx1MessageTypes.SCAN_PROGRESS,
                    Agx1MessageTypes.SCAN_COMPLETE,
                    Agx1MessageTypes.ERROR,
                    Agx1MessageTypes.REFERENCE_CAPTURE,
                    -> listener.onFrame(frame)
                    else -> unknownFrames++
                }
            }
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            // v1 frames are binary. Text messages are diagnostics, never payloads.
            unknownFrames++
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            heartbeatJob?.cancel()
            heartbeatJob = null
            webSocket.close(1000, null)
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            heartbeatJob?.cancel()
            heartbeatJob = null
            if (this@Agx1WebSocketClient.webSocket === webSocket) {
                this@Agx1WebSocketClient.webSocket = null
            }
            if (!closedByClient) listener.onClosed(code, reason.ifBlank { "socket closed" })
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            heartbeatJob?.cancel()
            heartbeatJob = null
            if (this@Agx1WebSocketClient.webSocket === webSocket) {
                this@Agx1WebSocketClient.webSocket = null
            }
            if (!closedByClient) {
                listener.onFailure(t.message ?: t.javaClass.simpleName)
            }
        }
    }

    private companion object {
        const val HEARTBEAT_MS = 15_000L
    }
}
