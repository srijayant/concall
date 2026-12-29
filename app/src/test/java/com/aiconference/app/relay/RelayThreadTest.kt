package com.aiconference.app.relay

import com.aiconference.app.tiles.AiService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RelayThreadTest {
    private val thread = listOf(
        RelayMessage(1, null, "first question"),
        RelayMessage(2, AiService.CHATGPT, "old answer"),
        RelayMessage(3, null, "second question"),
        RelayMessage(4, AiService.CHATGPT, "chatgpt answer"),
        RelayMessage(5, AiService.CLAUDE, "claude answer"),
        RelayMessage(6, AiService.GEMINI, "composer not found", failed = true),
        RelayMessage(7, AiService.GROK, "", pending = true),
    )

    @Test
    fun aRoundIsOneMessageAndItsReplies() {
        assertEquals(listOf(1L, 2L), RelayThread.roundOf(thread, 2).map { it.id })
        assertEquals(listOf(3L, 4L, 5L, 6L, 7L), RelayThread.roundOf(thread, 3).map { it.id })
        assertTrue(RelayThread.roundOf(thread, 99).isEmpty())
    }

    @Test
    fun failedAndPendingRepliesAreNotAnswers() {
        val answers = RelayThread.answers(RelayThread.roundOf(thread, 5))
        assertEquals(setOf(AiService.CHATGPT, AiService.CLAUDE), answers.keys)
    }

    @Test
    fun nobodyIsShownTheirOwnAnswer() {
        val answers = mapOf(AiService.CHATGPT to "chatgpt answer", AiService.CLAUDE to "claude answer")
        val sent = RelayThread.crossTalk(answers, listOf(AiService.CHATGPT, AiService.GROK))
        assertFalse(sent.getValue(AiService.CHATGPT).contains("chatgpt answer"))
        assertTrue(sent.getValue(AiService.CHATGPT).contains("claude answer"))
        assertTrue(sent.getValue(AiService.GROK).contains("chatgpt answer"))
    }

    @Test
    fun anAiWithNothingToAnswerIsLeftOut() {
        val sent = RelayThread.crossTalk(mapOf(AiService.CLAUDE to "only one"), AiService.entries)
        assertFalse(AiService.CLAUDE in sent)
        assertEquals(3, sent.size)
    }

    @Test
    fun aPassIsNotAnAnswer() {
        listOf("PASS", "Pass.", "**pass**", "PASS. Nothing new from me.").forEach { assertTrue(it, RelayThread.isPass(it)) }
        assertFalse(RelayThread.isPass("I'd pass on the second idea."))
        assertFalse(RelayThread.isPass("Pass on the second idea."))
        assertEquals("I agree.", RelayThread.withoutPass("I agree.\n\nPASS"))
        assertTrue(RelayThread.answers(listOf(RelayMessage(1, AiService.GROK, "PASS", passed = true))).isEmpty())
    }

    @Test
    fun whatThePersonSaysReachesEveryoneWithTheOthersAnswers() {
        val sent = RelayThread.crossTalk(mapOf(AiService.CLAUDE to "claude answer"), AiService.entries, "what about cost?")
        assertEquals(4, sent.size)
        assertEquals("what about cost?", sent.getValue(AiService.CLAUDE))
        assertTrue(sent.getValue(AiService.GROK).contains("claude answer"))
        assertTrue(sent.getValue(AiService.GROK).endsWith("what about cost?"))
    }
}
