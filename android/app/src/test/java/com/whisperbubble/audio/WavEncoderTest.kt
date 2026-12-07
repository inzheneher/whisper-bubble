package com.whisperbubble.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WavEncoderTest {

    @Test
    fun encodesValidRiffWaveHeaderAndPcmPayload() {
        val samples = FloatArray(1600) { i -> (i % 100) / 100f - 0.5f }
        val wav = WavEncoder.encodePcm16(samples)

        // 44-byte header + 1600 * 2 bytes
        assertEquals(44 + 3200, wav.size)
        assertEquals("RIFF", String(wav, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(wav, 8, 4, Charsets.US_ASCII))
        assertEquals("fmt ", String(wav, 12, 4, Charsets.US_ASCII))
        assertEquals("data", String(wav, 36, 4, Charsets.US_ASCII))
        assertTrue(wav.size > 44)
    }
}
