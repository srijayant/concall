package com.aiconference.app.ui

import com.aiconference.app.tiles.AiService
import org.junit.Assert.assertEquals
import org.junit.Test

class CallStateTest {
    private fun state(turn: AiService, turns: Boolean = true, signedOut: AiService? = null) = CallState(
        people = AiService.entries.map {
            Person(it, if (it == signedOut) Presence.SIGNED_OUT else Presence.READY)
        },
        takingTurns = turns,
        order = listOf(AiService.CHATGPT, AiService.GROK, AiService.CLAUDE),
        turn = turn,
        speaking = null,
        status = "",
        micOpen = true,
        speakerOn = true,
        cameraOn = false,
    )

    @Test
    fun theQueueWrapsRound() {
        assertEquals(listOf(AiService.CLAUDE, AiService.CHATGPT), state(AiService.GROK).upNext)
        assertEquals("Next", state(AiService.GROK).note(AiService.CLAUDE))
        assertEquals("Then", state(AiService.GROK).note(AiService.CHATGPT))
    }

    @Test
    fun someoneSignedOutIsPassedOver() {
        val state = state(AiService.GROK, signedOut = AiService.CLAUDE)
        assertEquals(listOf(AiService.CHATGPT), state.upNext)
        assertEquals("Not signed in", state.note(AiService.CLAUDE))
    }

    @Test
    fun geminiNeverGetsATurn() {
        assertEquals("No voice on its website", state(AiService.GROK).note(AiService.GEMINI))
    }

    @Test
    fun everyoneListensWhenNobodyTakesTurns() {
        assertEquals("Listening", state(AiService.GROK, turns = false).note(AiService.GROK))
    }
}
