package com.aiconference.app.turns

import com.aiconference.app.tiles.AiService
import org.junit.Assert.assertEquals
import org.junit.Test

class TurnOrderTest {
    @Test
    fun roundRobinFollowsTheOrderAndWraps() {
        val turns = TurnOrder()
        assertEquals(AiService.CHATGPT, turns.current())
        assertEquals(AiService.GEMINI, turns.advance())
        assertEquals(AiService.GROK, turns.advance())
        assertEquals(AiService.CLAUDE, turns.advance())
        assertEquals(AiService.CHATGPT, turns.advance())
    }

    @Test
    fun movingASpeakerChangesWhoIsNext() {
        val turns = TurnOrder()
        turns.move(3, 0)
        assertEquals(
            listOf(AiService.CLAUDE, AiService.CHATGPT, AiService.GEMINI, AiService.GROK),
            turns.snapshot(),
        )
    }
}
