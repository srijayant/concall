package com.aiconference.app.turns

import com.aiconference.app.tiles.AiService

/**
 * Who speaks, in order. Round-robin follows [order]. Random mode reshuffles
 * at the start of each new round and still gives every AI one turn.
 */
class TurnOrder(
    initial: List<AiService> = listOf(
        AiService.CHATGPT,
        AiService.GEMINI,
        AiService.GROK,
        AiService.CLAUDE,
    ),
) {
    private val order = initial.toMutableList()
    var random: Boolean = false
        private set
    var index: Int = 0
        private set

    fun snapshot(): List<AiService> = order.toList()

    fun current(): AiService = order[index.coerceIn(0, order.lastIndex)]

    fun setRandom(on: Boolean) {
        random = on
        if (on) reshuffleKeepingCurrent()
    }

    fun move(from: Int, to: Int) {
        if (from !in order.indices || to !in order.indices || from == to) return
        val speaking = current()
        val item = order.removeAt(from)
        order.add(to, item)
        index = order.indexOf(speaking).coerceAtLeast(0)
    }

    fun advance(): AiService {
        if (order.isEmpty()) error("No speakers")
        val wrapping = index == order.lastIndex
        index = (index + 1) % order.size
        if (random && wrapping) order.shuffle()
        return current()
    }

    private fun reshuffleKeepingCurrent() {
        val current = current()
        order.shuffle()
        order.remove(current)
        order.add(0, current)
        index = 0
    }
}
