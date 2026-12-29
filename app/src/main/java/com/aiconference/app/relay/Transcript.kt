package com.aiconference.app.relay

/** A discussion as Markdown, for keeping. */
object Transcript {

    /** [date] is shown under the title. */
    fun markdown(messages: List<RelayMessage>, date: String): String = buildString {
        val people = messages.mapNotNull { it.from }.distinct().joinToString(", ") { it.label }
        append("# ${title(messages)}\n\n$date")
        if (people.isNotEmpty()) append("  \nWith $people")
        append("\n")
        messages.forEachIndexed { index, message ->
            val from = message.from
            when {
                message.pending -> Unit
                message.auto -> if (messages.getOrNull(index + 1)?.from != null) append("\n---\n\n*Talking to each other*\n")
                from == null -> append("\n## Me\n\n${message.text}\n")
                message.passed -> append("\n*${from.label} had nothing to add.*\n")
                message.failed -> append("\n*No answer from ${from.label}. ${message.text}*\n")
                else -> append("\n### ${from.label}\n\n${message.text}\n")
            }
        }
    }

    /** [stamp] keeps two discussions that start with the same words apart. */
    fun fileName(messages: List<RelayMessage>, stamp: String): String {
        val words = title(messages).map { if (it.isLetterOrDigit()) it else ' ' }.joinToString("")
            .split(' ').filter { it.isNotEmpty() }.joinToString(" ").take(40).trim()
        return "$stamp $words".trim() + ".md"
    }

    private fun title(messages: List<RelayMessage>): String {
        val first = messages.firstOrNull { it.from == null && !it.auto }?.text.orEmpty().lineSequence().first().trim()
        return if (first.length <= 70) first.ifEmpty { "Discussion" } else first.take(70).substringBeforeLast(' ') + "…"
    }
}
