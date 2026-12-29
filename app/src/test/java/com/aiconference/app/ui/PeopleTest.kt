package com.aiconference.app.ui

import com.aiconference.app.tiles.AiService
import org.junit.Assert.assertEquals
import org.junit.Test

class PeopleTest {
    private fun people(ready: Int, rest: Presence) =
        AiService.entries.mapIndexed { i, s -> Person(s, if (i < ready) Presence.READY else rest) }

    @Test
    fun theHintNamesWhoWillGetTheMessage() {
        assertEquals("Message all four", composerHint(people(4, Presence.READY)))
        assertEquals("Message these three", composerHint(people(3, Presence.SIGNED_OUT)))
        assertEquals("Message ChatGPT and Gemini", composerHint(people(2, Presence.SIGNED_OUT)))
        assertEquals("Pick someone to ask", composerHint(people(0, Presence.SIGNED_OUT)))
        assertEquals("Getting everyone ready…", composerHint(people(0, Presence.CHECKING)))
    }

    @Test
    fun someoneSwitchedOffIsNotNamed() {
        val people = people(4, Presence.READY).map { it.copy(on = it.service == AiService.CLAUDE) }
        assertEquals("Message Claude", composerHint(people))
    }

    @Test
    fun startingNeedsOneSignIn() {
        assertEquals("Sign in to at least one", startLabel(people(0, Presence.SIGNED_OUT)))
        assertEquals("Checking who is signed in…", startLabel(people(0, Presence.CHECKING)))
        assertEquals("Start with ChatGPT", startLabel(people(1, Presence.SIGNED_OUT)))
        assertEquals("Start with these two", startLabel(people(2, Presence.CHECKING)))
        assertEquals("Start", startLabel(people(4, Presence.READY)))
    }
}
