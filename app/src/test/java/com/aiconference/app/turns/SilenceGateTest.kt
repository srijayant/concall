package com.aiconference.app.turns

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SilenceGateTest {
    @Test
    fun silenceBeforeAnySpeechDoesNotEndTheTurn() {
        val gate = SilenceGate(speakMs = 400, silenceMs = 1000)
        repeat(20) { assertFalse(gate.onLevel(0f, 200)) }
    }

    @Test
    fun aShortNoiseIsNotAReply() {
        val gate = SilenceGate(speakMs = 400, silenceMs = 1000)
        assertFalse(gate.onLevel(0.2f, 200))
        repeat(10) { assertFalse(gate.onLevel(0f, 200)) }
    }

    @Test
    fun aReplyEndsOnlyAfterSpeechThenSustainedSilence() {
        val gate = SilenceGate(speakMs = 400, silenceMs = 1000)
        assertFalse(gate.onLevel(0.2f, 200))
        assertFalse(gate.onLevel(0.2f, 200))
        assertTrue(gate.heardSpeech)
        repeat(4) { assertFalse(gate.onLevel(0f, 200)) }
        assertTrue(gate.onLevel(0f, 200))
    }

    @Test
    fun aDipInTheMiddleOfAReplyDoesNotEndIt() {
        val gate = SilenceGate(speakMs = 400, silenceMs = 1000)
        gate.onLevel(0.2f, 200)
        gate.onLevel(0.2f, 200)
        assertFalse(gate.onLevel(0f, 200))
        assertFalse(gate.onLevel(0.2f, 200))
        repeat(4) { assertFalse(gate.onLevel(0f, 200)) }
    }
}
