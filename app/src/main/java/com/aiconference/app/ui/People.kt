package com.aiconference.app.ui

import com.aiconference.app.tiles.AiService

enum class Presence { CHECKING, SIGNED_OUT, READY }

/** One AI as the screens show it. [on] is whether the next message goes to it. */
data class Person(val service: AiService, val presence: Presence, val on: Boolean = true) {
    val listening: Boolean get() = on && presence == Presence.READY
}

fun composerHint(people: List<Person>): String {
    val names = people.filter { it.listening }.map { it.service.label }
    return when {
        people.all { it.presence == Presence.CHECKING } -> "Getting everyone ready…"
        names.isEmpty() -> "Pick someone to ask"
        names.size == 4 -> "Message all four"
        names.size == 3 -> "Message these three"
        else -> "Message " + names.joinToString(" and ")
    }
}

/** The button under the sign-in list. */
fun startLabel(people: List<Person>): String {
    val ready = people.count { it.presence == Presence.READY }
    return when (ready) {
        0 -> if (people.any { it.presence == Presence.CHECKING }) "Checking who is signed in…" else "Sign in to at least one"
        1 -> "Start with ${people.first { it.presence == Presence.READY }.service.label}"
        2 -> "Start with these two"
        3 -> "Start with these three"
        else -> "Start"
    }
}
