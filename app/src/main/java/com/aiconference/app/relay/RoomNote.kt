package com.aiconference.app.relay

import com.aiconference.app.tiles.AiService

/** Tells each AI where it is before the first message, so it answers as one voice in a group. */
object RoomNote {
    const val YOU = "{you}"
    const val OTHERS = "{others}"

    val DEFAULT = """
        You are $YOU, and you are on a friendly group call. It is me, you, and $OTHERS.

        How it works:
        - My messages go to all of you at the same time.
        - What the others say reaches you afterwards, with their names on it. Then you can answer them.

        How to be on this call:
        - Talk like a friend texting in a group. One to three short sentences, 50 words at most. Plain words, no lists, headings or bold.
        - Give your main point first and leave the rest out. No greetings, no filler, no repeating what was already said. I will ask if I want more.
        - Say what you really think. If you disagree with someone, use their name and say why.
        - Speak only for yourself. Don't answer for the others or guess what they said.
    """.trimIndent()

    /** [note] with the names filled in, then [message], as one message. */
    fun inFront(note: String, reader: AiService, room: List<AiService>, message: String): String {
        return note.replace(YOU, reader.label).replace(OTHERS, names(reader, room)) + "\n\nMy first message:\n" + message
    }

    /** Someone joined or left since [reader] was last told who is here. */
    fun roomChanged(reader: AiService, room: List<AiService>, message: String): String =
        "(Who is on the call now: me, you, and ${names(reader, room)}.)\n\n$message"

    private fun names(reader: AiService, room: List<AiService>): String {
        val others = room.filter { it != reader }.map { it.label }
        return when (others.size) {
            0 -> "no one else"
            1 -> others[0]
            else -> others.dropLast(1).joinToString(", ") + " and " + others.last()
        }
    }

    /** Goes under every message, because the AIs drift back to long answers. */
    const val SHORT = "(Reply like a text message: 50 words at most, no filler, no lists or headings, unless I ask for more.)"

    /** A chat with no id in its address has nothing in it yet, so it has not had the note. */
    fun isFreshChat(url: String?): Boolean {
        val path = url.orEmpty().substringBefore('?').substringBefore('#').substringAfter("://").substringAfter('/', "")
        return path.trim('/').substringAfterLast('/') in setOf("", "new", "app")
    }
}
