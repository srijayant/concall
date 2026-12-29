package com.aiconference.app.relay

import com.aiconference.app.tiles.AiService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TranscriptTest {
    private val talk = listOf(
        RelayMessage(1, null, "Which idea: A/B?\nMore detail"),
        RelayMessage(2, AiService.CHATGPT, "A."),
        RelayMessage(3, AiService.GROK, "I couldn't read it.", failed = true),
        RelayMessage(4, null, "Talking to each other", auto = true),
        RelayMessage(5, AiService.GEMINI, "Nothing to add.", passed = true),
        RelayMessage(6, null, "Talking to each other", auto = true),
    )

    @Test
    fun everyoneIsNamedAndAnEmptyLastRoundIsLeftOut() {
        val expected = """
            # Which idea: A/B?

            29 December 2026, 20:30${"  "}
            With ChatGPT, Grok, Gemini

            ## Me

            Which idea: A/B?
            More detail

            ### ChatGPT

            A.

            *No answer from Grok. I couldn't read it.*

            ---

            *Talking to each other*

            *Gemini had nothing to add.*

        """.trimIndent()
        assertEquals(expected, Transcript.markdown(talk, "29 December 2026, 20:30"))
    }

    @Test
    fun theFileNameIsSafe() {
        assertEquals("2026-12-29 Which idea A B.md", Transcript.fileName(talk, "2026-12-29"))
        val odd = Transcript.fileName(listOf(RelayMessage(1, null, "../../x:*?\"<>|")), "s")
        assertFalse(odd.any { it in "/\\:*?\"<>|" })
        assertTrue(Transcript.fileName(listOf(RelayMessage(1, null, "word ".repeat(90))), "s").length < 60)
    }
}
