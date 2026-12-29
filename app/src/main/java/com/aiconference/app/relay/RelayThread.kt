package com.aiconference.app.relay

import com.aiconference.app.tiles.AiService

/** Reads rounds out of the thread, and writes the message that lets the AIs answer each other. */
object RelayThread {

    /** Keeps a very long answer from overflowing another site's composer. */
    private const val MAX_QUOTED = 4000

    /** The person's message and the replies to it, for the round that holds [id]. */
    fun roundOf(messages: List<RelayMessage>, id: Long): List<RelayMessage> {
        val at = messages.indexOfFirst { it.id == id }
        if (at < 0) return emptyList()
        val start = (at downTo 0).firstOrNull { messages[it].from == null } ?: 0
        val end = (at + 1..messages.lastIndex).firstOrNull { messages[it].from == null } ?: messages.size
        return messages.subList(start, end).toList()
    }

    /** Finished answers in a round, by who gave them. */
    fun answers(round: List<RelayMessage>): Map<AiService, String> = buildMap {
        round.forEach { message ->
            val from = message.from ?: return@forEach
            if (!message.pending && !message.failed && !message.passed && message.text.isNotBlank()) put(from, message.text)
        }
    }

    /**
     * What to send each of [to] so that it responds to the others. An AI is
     * never shown its own answer, and one with nothing to respond to is left out.
     * When the person has [said] something meanwhile, everyone gets that too.
     */
    fun crossTalk(
        answers: Map<AiService, String>,
        to: Collection<AiService>,
        said: String? = null,
    ): Map<AiService, String> =
        buildMap {
            to.forEach { reader ->
                val others = answers.filterKeys { it != reader }
                if (others.isEmpty()) {
                    if (said != null) put(reader, said)
                    return@forEach
                }
                val quoted = others.entries.joinToString("\n\n") { (service, text) ->
                    "${service.label} said:\n${clip(text)}"
                }
                put(
                    reader,
                    "Here is what the others in the group said.\n\n$quoted\n\n" + if (said != null) {
                            "And here is what I say:\n$said"
                        } else {
                            "Reply to them in a few sentences. Say what you agree with, " +
                                "what you would change, and why. If you have nothing new to add, " +
                                "reply with only the word PASS."
                        },
                )
            }
        }

    /** PASS alone, or PASS with a short reason after it. */
    fun isPass(text: String): Boolean {
        val words = text.trim().trimStart('*', '"', '_')
        return words.filter { it.isLetter() }.equals("pass", ignoreCase = true) ||
            (words.length < 80 && Regex("PASS\\b.*", RegexOption.DOT_MATCHES_ALL).matches(words))
    }

    /** Some AIs answer and still add the word on a line of its own. */
    fun withoutPass(text: String): String =
        text.lines().filterNot { it.filter(Char::isLetter) == "PASS" }.joinToString("\n").trim()

    private fun clip(text: String): String =
        if (text.length <= MAX_QUOTED) text else text.take(MAX_QUOTED).trimEnd() + "…"
}
