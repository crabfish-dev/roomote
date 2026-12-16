package com.elvi.tvremote.protocol

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import org.junit.Assert.*
import org.junit.Test

class ProtoTest {
    @Test fun fragmentedMultibyteFrameAndCoalescedFollowingFrame() {
        val first = Proto.encode { bytes(90, ByteArray(180) { it.toByte() }) }
        val second = RemoteMessages.key(23)
        val output = ByteArrayOutputStream()
        Proto.writeFrame(output, first)
        Proto.writeFrame(output, second)
        val fragmented = object : InputStream() {
            private val input = ByteArrayInputStream(output.toByteArray())
            override fun read(): Int = input.read()
            override fun read(bytes: ByteArray, offset: Int, length: Int): Int =
                input.read(bytes, offset, minOf(length, 1))
        }
        assertArrayEquals(first, Proto.readFrame(fragmented))
        assertArrayEquals(second, Proto.readFrame(fragmented))
        assertEquals(-1, fragmented.read())
    }

    @Test fun navigationPacketMatchesWireSchema() {
        // RemoteMessage.key_inject (10), key_code (1)=DPAD_CENTER, direction (2)=SHORT.
        assertArrayEquals(byteArrayOf(0x52, 0x04, 0x08, 0x17, 0x10, 0x03), RemoteMessages.key(23))
    }

    @Test fun protobufUsesLastScalarAndSkipsUnknownFixedWidthFields() {
        val message = Proto.decode(byteArrayOf(
            0x08, 0x01, // Scalar field 1 = 1.
            0x15, 0x00, 0x00, 0x00, 0x00, // Unknown fixed32 field 2.
            0x19, 0, 0, 0, 0, 0, 0, 0, 0, // Unknown fixed64 field 3.
            0x08, 0x02, // Scalar field 1 = 2.
        ))
        assertEquals(2L, message.number(1))
    }

    @Test fun preservesNestedMessagesAndNegativeSignedVarint() {
        val encoded = Proto.encode {
            message(8) { number(1, -1) }
            message(8) { number(1, 42) }
        }
        assertEquals(-1L, Proto.decode(encoded).messages(8).first().number(1))
        assertEquals(42L, Proto.decode(encoded).message(8)!!.number(1))
    }

    @Test fun rejectsOversizeAndTruncatedFrames() {
        assertIoFailure { Proto.readFrame(ByteArrayInputStream(byteArrayOf(0xff.toByte(), 0xff.toByte(), 0x7f))) }
        assertIoFailure { Proto.readFrame(ByteArrayInputStream(byteArrayOf(0x05, 0x01))) }
        assertIoFailure { Proto.readFrame(ByteArrayInputStream(byteArrayOf(0x80.toByte()))) }
        assertIoFailure {
            Proto.readFrame(ByteArrayInputStream(ByteArray(5) { 0x80.toByte() }))
        }
    }

    @Test fun rejectsMalformedWireMessages() {
        assertIoFailure { Proto.decode(byteArrayOf(0)) } // Zero field number.
        assertIoFailure { Proto.decode(byteArrayOf(8, 0x80.toByte())) } // Truncated scalar.
        assertIoFailure { Proto.decode(byteArrayOf(0x0a, 5, 1)) } // Truncated bytes.
        assertIoFailure { Proto.decode(byteArrayOf(0x0b)) } // Unsupported start-group.
        assertIoFailure { Proto.decode(byteArrayOf(8) + ByteArray(10) { 0xff.toByte() }) }
    }

    @Test fun pairingEnvelopeUsesProtocolVersionTwoAndSuccessStatus() {
        val request = Proto.decode(RemoteMessages.pairingRequest())
        assertEquals(2L, request.number(1))
        assertEquals(200L, request.number(2))
        assertEquals("atvremote", request.message(10)!!.bytes(1)!!.toString(Charsets.UTF_8))
        val options = Proto.decode(RemoteMessages.pairingOptions()).message(20)!!
        assertEquals(1L, options.number(3))
        assertEquals(3L, options.message(1)!!.number(1))
        assertEquals(6L, options.message(1)!!.number(2))
    }

    @Test fun configureAdvertisesOnlyImplementedFeatures() {
        val configuration = Proto.decode(RemoteMessages.configure(RemoteMessages.FEATURES)).message(1)!!
        assertEquals(103L, configuration.number(1)) // Ping, key, IME, power and volume.
        assertEquals("com.elvi.tvremote", configuration.message(2)!!.bytes(5)!!.toString(Charsets.UTF_8))
    }

    @Test fun imeInsertionUsesUtf16CursorAndPreservesUnicodeAndWhitespace() {
        // A space, a Greek letter and an emoji occupy 4 UTF-16 units, 7 UTF-8 bytes.
        val bytes = RemoteMessages.text(" Ω😀", RemoteImeState(5, 68))
        assertArrayEquals(byteArrayOf(
            0xaa.toByte(), 0x01, 0x17, // Field 21, 23-byte batch.
            0x08, 0x05, 0x10, 0x44, // IME 5, field 68.
            0x1a, 0x11, 0x08, 0x01, 0x12, 0x0d, // Insert, then the text object.
            0x08, 0x04, 0x10, 0x04, 0x1a, 0x07,
            0x20, 0xce.toByte(), 0xa9.toByte(), 0xf0.toByte(), 0x9f.toByte(), 0x98.toByte(), 0x80.toByte(),
        ), bytes)
    }

    @Test fun imeUsesFocusAndEchoCountersBeforeUnrelatedBatchValues() {
        val focus = Proto.decode(Proto.encode {
            message(20) {
                message(1) { number(1, 5) }
                message(2) { number(1, 68) }
            }
        })
        val batch = Proto.decode(Proto.encode { message(21) { number(1, 1); number(2, 3) } })
        val show = Proto.decode(Proto.encode { message(22) { message(2) { number(1, 71) } } })
        val active = RemoteImeState().update(focus).update(batch)
        assertTrue(active.fieldReported)
        assertEquals(5L, active.imeCounter)
        assertEquals(68L, active.fieldCounter)
        val next = active.update(show).update(batch)
        assertEquals(5L, next.imeCounter)
        assertEquals(71L, next.fieldCounter)
    }

    @Test fun imeClearsCountersOnAppChangeAndUsesBatchFallback() {
        val nextApp = Proto.decode(Proto.encode {
            message(20) { message(1) { string(12, "new.tv.app") } }
        })
        val reset = RemoteImeState(5, 68).update(nextApp)
        assertFalse(reset.fieldReported)
        assertEquals(0L, reset.imeCounter)
        assertEquals(0L, reset.fieldCounter)
        val newField = reset.update(Proto.decode(Proto.encode {
            message(21) { number(1, 9); number(2, 4) }
        }))
        assertEquals(9L, newField.imeCounter)
        assertEquals(4L, newField.fieldCounter)
        val fields = newField.update(Proto.decode(Proto.encode {
            message(22) { message(2) {} }
            message(21) { number(1, 10); number(2, 5) }
        }))
        assertEquals(10L, fields.imeCounter)
        assertEquals("An explicit zero must override the fallback", 0L, fields.fieldCounter)
    }

    private fun assertIoFailure(block: () -> Unit) {
        try {
            block()
            fail("Expected malformed input to be rejected")
        } catch (_: IOException) {
            // Expected.
        }
    }
}
