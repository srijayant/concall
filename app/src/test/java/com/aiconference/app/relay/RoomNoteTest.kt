package com.aiconference.app.relay

import com.aiconference.app.tiles.AiService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RoomNoteTest {
    @Test
    fun namesAreFilledInAndTheMessageComesLast() {
        val sent = RoomNote.inFront(RoomNote.DEFAULT, AiService.CLAUDE, AiService.entries, "Hi people")
        assertTrue(sent.startsWith("You are Claude"))
        assertTrue(sent.contains("ChatGPT"))
        assertFalse(sent.contains("{"))
        assertTrue(sent.endsWith("Hi people"))
    }

    @Test
    fun someoneLeftOutIsNotNamed() {
        val sent = RoomNote.inFront("With {others}.", AiService.CLAUDE, listOf(AiService.CLAUDE, AiService.GROK), "Hi")
        assertEquals("With Grok.\n\nMy first message:\nHi", sent)
    }

    @Test
    fun onlyAChatWithoutAnIdIsFresh() {
        listOf(null, "https://chatgpt.com/", "https://claude.ai/new", "https://gemini.google.com/app?hl=en", "https://grok.com")
            .forEach { assertTrue("$it", RoomNote.isFreshChat(it)) }
        listOf("https://chatgpt.com/c/6771-ab", "https://claude.ai/chat/1f2e", "https://gemini.google.com/app/9ab1", "https://grok.com/c/77?rid=1")
            .forEach { assertFalse(it, RoomNote.isFreshChat(it)) }
    }

    @Test
    fun aChangeInTheRoomNamesWhoIsLeft() {
        val sent = RoomNote.roomChanged(AiService.CLAUDE, listOf(AiService.CLAUDE, AiService.GEMINI), "Hi")
        assertEquals("(Who is on the call now: me, you, and Gemini.)\n\nHi", sent)
    }
}
