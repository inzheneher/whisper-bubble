package com.whisperbubble.audio

import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class WavEncoderTest {

    private fun le(wav: ByteArray): ByteBuffer = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)

    @Test
    fun outputIsRiffWaveWithHeaderPlusTwoBytesPerSample() {
        val samples = FloatArray(1600) { i -> (i % 100) / 100f - 0.5f }
        val wav = WavEncoder.encodePcm16(samples)

        // 44-byte header + 1600 * 2 bytes
        assertEquals(44 + 3200, wav.size)
        assertEquals("RIFF", String(wav, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(wav, 8, 4, Charsets.US_ASCII))
        assertEquals("fmt ", String(wav, 12, 4, Charsets.US_ASCII))
        assertEquals("data", String(wav, 36, 4, Charsets.US_ASCII))
    }

    @Test
    fun headerFieldsDescribe16kHzMonoPcm16() {
        val wav = WavEncoder.encodePcm16(FloatArray(10))
        val bb = le(wav)
        assertEquals(36 + 20, bb.getInt(4))       // RIFF chunk size
        assertEquals(16, bb.getInt(16))           // fmt chunk size
        assertEquals(1, bb.getShort(20).toInt())  // PCM
        assertEquals(1, bb.getShort(22).toInt())  // channels
        assertEquals(16000, bb.getInt(24))        // sample rate
        assertEquals(32000, bb.getInt(28))        // byte rate
        assertEquals(2, bb.getShort(32).toInt())  // block align
        assertEquals(16, bb.getShort(34).toInt()) // bits per sample
        assertEquals(20, bb.getInt(40))           // data size
    }

    @Test
    fun emptyInputProducesHeaderOnly() {
        val wav = WavEncoder.encodePcm16(FloatArray(0))
        assertEquals(44, wav.size)
        assertEquals(0, le(wav).getInt(40))
    }

    @Test
    fun samplesAreScaledAndClamped() {
        // Scaling truncates toward zero: 0.5 -> 16383, -0.5 -> -16383.
        val wav = WavEncoder.encodePcm16(floatArrayOf(0f, 1f, -1f, 2f, -2f, 0.5f, -0.5f))
        val bb = le(wav)
        val pcm = (0 until 7).map { bb.getShort(44 + it * 2).toInt() }
        assertEquals(listOf(0, 32767, -32767, 32767, -32767, 16383, -16383), pcm)
    }

    @Test
    fun nanBecomesSilence() {
        val wav = WavEncoder.encodePcm16(floatArrayOf(Float.NaN))
        assertEquals(0, le(wav).getShort(44).toInt())
    }
}
