package com.whisperbubble.service

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class BubbleStateHolderTest {

    @Before
    @After
    fun reset() {
        BubbleStateHolder.update { BubbleUiState() }
    }

    @Test
    fun updateSeesResultOfPreviousUpdate() {
        repeat(3) { BubbleStateHolder.update { it.copy(amplitude = it.amplitude + 0.25f) } }
        assertEquals(0.75f, BubbleStateHolder.state.value.amplitude, 1e-6f)
    }

    @Test
    fun updateAppliesTransformToCurrentState() {
        BubbleStateHolder.update { it.copy(phase = BubblePhase.RECORDING, amplitude = 0.5f) }
        BubbleStateHolder.update { it.copy(phase = BubblePhase.TRANSCRIBING) }

        val s = BubbleStateHolder.state.value
        assertEquals(BubblePhase.TRANSCRIBING, s.phase)
        assertEquals("amplitude from the first update must be kept", 0.5f, s.amplitude, 0f)
    }
}
