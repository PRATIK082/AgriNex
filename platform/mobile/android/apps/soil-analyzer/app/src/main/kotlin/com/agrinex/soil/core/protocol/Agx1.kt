package com.agrinex.soil.core.protocol.agx1

import com.agrinex.soil.core.protocol.ProtocolJson
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

object Agx1MessageTypes {
    const val HELLO = 0x01
    const val DEVICE_INFO = 0x02
    const val STATUS = 0x03
    const val SCAN_START = 0x10
    const val SCAN_PROGRESS = 0x11
    const val SCAN_COMPLETE = 0x12
    const val SCAN_ABORT = 0x13
    const val REFERENCE_CAPTURE = 0x20
    const val HEARTBEAT = 0x7E
    const val ERROR = 0x7F

    fun name(type: Int): String = when (type) {
        HELLO -> "hello"
        DEVICE_INFO -> "device_info"
        STATUS -> "status"
        SCAN_START -> "scan_start"
        SCAN_PROGRESS -> "scan_progress"
        SCAN_COMPLETE -> "scan_complete"
        SCAN_ABORT -> "scan_abort"
        REFERENCE_CAPTURE -> "reference_capture"
        HEARTBEAT -> "heartbeat"
        ERROR -> "error"
        else -> "0x%02x".format(type)
    }
}

class Agx1FrameException(message: String, cause: Throwable? = null) : Exception(message, cause)

data class Agx1Frame(
    val msgType: Int,
    val sequence: Long,
    val flags: Int,
    val payload: JsonObject,
    val rawPayload: String,
) {
    val typeName: String get() = Agx1MessageTypes.name(msgType)
}

/**
 * Deterministic canonical JSON (objects sorted by key) used by AGX1 and by
 * content hashes. Numbers and strings are delegated to kotlinx.serialization.
 */
object CanonicalJson {
    fun encode(element: JsonElement): String = when (element) {
        is JsonNull -> "null"
        is JsonObject -> element.entries
            .sortedBy { it.key }
            .joinToString(separator = ",", prefix = "{", postfix = "}") { (key, value) ->
                JsonPrimitive(key).toString() + ":" + encode(value)
            }
        is JsonArray -> element.joinToString(separator = ",", prefix = "[", postfix = "]") { encode(it) }
        is JsonPrimitive -> element.toString()
    }
}

object Agx1Codec {
    val MAGIC = byteArrayOf(0x41, 0x47, 0x58, 0x31) // AGX1
    const val VERSION = 1
    const val HEADER_SIZE = 16
    const val CRC_SIZE = 4
    const val MAX_PAYLOAD = 1_048_576

    fun encode(msgType: Int, sequence: Long, payload: JsonObject, flags: Int = 0): ByteArray {
        if (sequence !in 0..0xFFFFFFFFL) throw Agx1FrameException("sequence outside uint32")
        if (msgType !in 0..0xFF) throw Agx1FrameException("msg_type outside uint8")
        if (flags and 0xFFFF.inv() != 0) throw Agx1FrameException("flags outside uint16")
        val body = CanonicalJson.encode(payload).toByteArray(Charsets.UTF_8)
        if (body.size > MAX_PAYLOAD) throw Agx1FrameException("payload exceeds 1 MiB")

        val header = ByteBuffer.allocate(HEADER_SIZE).order(ByteOrder.BIG_ENDIAN)
            .put(MAGIC)
            .put(VERSION.toByte())
            .put(msgType.toByte())
            .putShort(flags.toShort())
            .putInt(sequence.toInt())
            .putInt(body.size)
            .array()

        val crc = CRC32().apply {
            update(header)
            update(body)
        }.value.toInt()

        return ByteBuffer.allocate(HEADER_SIZE + body.size + CRC_SIZE)
            .order(ByteOrder.BIG_ENDIAN)
            .put(header)
            .put(body)
            .putInt(crc)
            .array()
    }

    fun decode(data: ByteArray): Agx1Frame {
        if (data.size < HEADER_SIZE + CRC_SIZE) throw Agx1FrameException("frame too short")
        val buffer = ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN)
        val magic = ByteArray(4).also { buffer.get(it) }
        if (!magic.contentEquals(MAGIC)) throw Agx1FrameException("bad magic")
        val version = buffer.get().toInt() and 0xFF
        if (version != VERSION) throw Agx1FrameException("unsupported version $version")
        val msgType = buffer.get().toInt() and 0xFF
        val flags = buffer.short.toInt() and 0xFFFF
        val sequence = buffer.int.toLong() and 0xFFFFFFFFL
        val payloadLen = buffer.int.toLong() and 0xFFFFFFFFL
        if (payloadLen > MAX_PAYLOAD) throw Agx1FrameException("payload length exceeds limit")
        val expected = HEADER_SIZE.toLong() + payloadLen + CRC_SIZE
        if (data.size.toLong() != expected) {
            throw Agx1FrameException("length mismatch: got ${data.size}, expected $expected")
        }
        val payloadBytes = ByteArray(payloadLen.toInt()).also { buffer.get(it) }
        val expectedCrc = buffer.int.toLong() and 0xFFFFFFFFL
        val actualCrc = CRC32().apply { update(data, 0, HEADER_SIZE + payloadLen.toInt()) }
            .value and 0xFFFFFFFFL
        if (expectedCrc != actualCrc) throw Agx1FrameException("crc mismatch")
        if (flags and 0x0001 != 0) throw Agx1FrameException("CBOR payloads are not supported in v1")

        val rawPayload = String(payloadBytes, Charsets.UTF_8)
        val element = try {
            ProtocolJson.parseToJsonElement(rawPayload)
        } catch (e: Exception) {
            throw Agx1FrameException("payload is not valid JSON", e)
        }
        val payload = try {
            element.jsonObject
        } catch (e: Exception) {
            throw Agx1FrameException("payload must be a JSON object", e)
        }
        return Agx1Frame(msgType, sequence, flags, payload, rawPayload)
    }
}

/**
 * Buffering decoder used on WebSocket byte streams. Garbage bytes are skipped
 * until "AGX1"; bad CRC frames are dropped and counted.
 */
class Agx1StreamDecoder {
    private var buffer: ByteArray = ByteArray(0)

    var crcErrors: Long = 0
        private set
    var decodeErrors: Long = 0
        private set
    var resyncedBytes: Long = 0
        private set

    fun feed(chunk: ByteArray): List<Agx1Frame> {
        if (chunk.isNotEmpty()) {
            val joined = ByteArray(buffer.size + chunk.size)
            buffer.copyInto(joined, 0)
            chunk.copyInto(joined, buffer.size)
            buffer = joined
        }
        val frames = mutableListOf<Agx1Frame>()
        while (true) {
            val magicIndex = indexOfMagic(buffer)
            if (magicIndex < 0) {
                // Keep the last three bytes in case they begin a split magic.
                if (buffer.size > 3) {
                    val drop = buffer.size - 3
                    resyncedBytes += drop
                    buffer = buffer.copyOfRange(drop, buffer.size)
                }
                break
            }
            if (magicIndex > 0) {
                resyncedBytes += magicIndex
                buffer = buffer.copyOfRange(magicIndex, buffer.size)
            }
            if (buffer.size < Agx1Codec.HEADER_SIZE + Agx1Codec.CRC_SIZE) break

            val version = buffer[4].toInt() and 0xFF
            if (version != Agx1Codec.VERSION) {
                resyncedBytes++
                buffer = buffer.copyOfRange(1, buffer.size)
                continue
            }
            val payloadLen = ByteBuffer.wrap(buffer, 12, 4).order(ByteOrder.BIG_ENDIAN)
                .int.toLong() and 0xFFFFFFFFL
            if (payloadLen > Agx1Codec.MAX_PAYLOAD) {
                resyncedBytes++
                buffer = buffer.copyOfRange(1, buffer.size)
                continue
            }
            val total = Agx1Codec.HEADER_SIZE + payloadLen.toInt() + Agx1Codec.CRC_SIZE
            if (buffer.size < total) break

            val candidate = buffer.copyOfRange(0, total)
            try {
                frames += Agx1Codec.decode(candidate)
                buffer = buffer.copyOfRange(total, buffer.size)
            } catch (e: Agx1FrameException) {
                if (e.message?.contains("crc") == true) {
                    crcErrors++
                } else {
                    decodeErrors++
                }
                // Drop the whole candidate frame so a following frame stays aligned.
                buffer = buffer.copyOfRange(total, buffer.size)
            }
        }
        return frames
    }

    fun reset() {
        buffer = ByteArray(0)
        crcErrors = 0
        decodeErrors = 0
        resyncedBytes = 0
    }

    private fun indexOfMagic(data: ByteArray): Int {
        if (data.size < 4) return -1
        for (i in 0..data.size - 4) {
            if (data[i] == 'A'.code.toByte() &&
                data[i + 1] == 'G'.code.toByte() &&
                data[i + 2] == 'X'.code.toByte() &&
                data[i + 3] == '1'.code.toByte()
            ) {
                return i
            }
        }
        return -1
    }
}

/**
 * Per-connection 32-bit sequence window. Duplicates are discarded; forward gaps
 * are counted. Wrapping at 2^32 is treated as one step, not a reset.
 */
class SequenceTracker {
    var lastAccepted: Long? = null
        private set
    var duplicates: Long = 0
        private set
    var gaps: Long = 0
        private set
    var accepted: Long = 0
        private set

    fun accept(sequence: Long): Boolean {
        if (sequence !in 0..0xFFFFFFFFL) return false
        val last = lastAccepted
        if (last == null) {
            lastAccepted = sequence
            accepted++
            return true
        }
        val delta = (sequence - last) and 0xFFFFFFFFL
        if (delta == 0L) {
            duplicates++
            return false
        }
        if (delta < 0x80000000L) {
            if (delta > 1L) gaps += delta - 1L
            lastAccepted = sequence
            accepted++
            return true
        }
        duplicates++
        return false
    }

    fun reset() {
        lastAccepted = null
        duplicates = 0
        gaps = 0
        accepted = 0
    }
}
