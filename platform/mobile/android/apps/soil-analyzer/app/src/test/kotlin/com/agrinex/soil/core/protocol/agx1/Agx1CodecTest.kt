package com.agrinex.soil.core.protocol.agx1

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class Agx1CodecTest {
    @Test
    fun frameRoundTripPreservesTypeSequenceAndPayload() {
        val payload = buildJsonObject {
            put("state", "idle")
            put("temperature_c", 24.5)
            put("fault", JsonPrimitive(""))
        }
        val bytes = Agx1Codec.encode(Agx1MessageTypes.STATUS, 42L, payload)
        val frame = Agx1Codec.decode(bytes)

        assertEquals(Agx1MessageTypes.STATUS, frame.msgType)
        assertEquals(42L, frame.sequence)
        assertEquals(0, frame.flags)
        assertEquals(JsonPrimitive("idle"), frame.payload["state"])
        assertEquals(payload, frame.payload)
    }

    @Test
    fun tamperedCrcIsRejected() {
        val bytes = Agx1Codec.encode(Agx1MessageTypes.HEARTBEAT, 7L, buildJsonObject { })
        bytes[bytes.lastIndex] = (bytes.last().toInt() xor 0xFF).toByte()
        val error = assertThrows(Agx1FrameException::class.java) {
            Agx1Codec.decode(bytes)
        }
        assertTrue(error.message.orEmpty().contains("crc", ignoreCase = true))
    }

    @Test
    fun badMagicAndVersionAreRejected() {
        val badMagic = Agx1Codec.encode(Agx1MessageTypes.STATUS, 1L, buildJsonObject { })
        badMagic[0] = 'B'.code.toByte()
        assertThrows(Agx1FrameException::class.java) {
            Agx1Codec.decode(badMagic)
        }

        val badVersion = Agx1Codec.encode(Agx1MessageTypes.STATUS, 2L, buildJsonObject { })
        badVersion[4] = 9.toByte()
        assertThrows(Agx1FrameException::class.java) {
            Agx1Codec.decode(badVersion)
        }
    }

    @Test
    fun streamDecoderHandlesSplitFramesAndLeadingGarbage() {
        val first = Agx1Codec.encode(Agx1MessageTypes.STATUS, 1L, buildJsonObject { })
        val second = Agx1Codec.encode(Agx1MessageTypes.STATUS, 2L, buildJsonObject { })
        val decoder = Agx1StreamDecoder()

        val withGarbage = byteArrayOf(0x00, 0x11, 0x22) + first
        val partial = withGarbage.copyOfRange(0, 7)
        assertTrue(decoder.feed(partial).isEmpty())

        val frames = decoder.feed(withGarbage.copyOfRange(7, withGarbage.size) + second)
        assertEquals(listOf(1L, 2L), frames.map { it.sequence })
        assertEquals(3L, decoder.resyncedBytes)
    }

    @Test
    fun sequenceTrackerRejectsDuplicatesAndCountsWrapAsOneStep() {
        val tracker = SequenceTracker()
        assertTrue(tracker.accept(10L))
        assertTrue(tracker.accept(11L))
        assertFalse(tracker.accept(11L))
        assertEquals(1L, tracker.duplicates)

        assertTrue(tracker.accept(14L))
        assertEquals(2L, tracker.gaps)
        assertEquals(3L, tracker.accepted)

        val wrap = SequenceTracker()
        assertTrue(wrap.accept(0xFFFFFFFEL))
        assertTrue(wrap.accept(0xFFFFFFFFL))
        assertTrue(wrap.accept(0L))
        assertTrue(wrap.accept(1L))
        assertEquals(0L, wrap.gaps)
        assertFalse(wrap.accept(1L))
        assertEquals(1L, wrap.duplicates)
    }
}
