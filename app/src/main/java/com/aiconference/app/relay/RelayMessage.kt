package com.aiconference.app.relay

import com.aiconference.app.tiles.AiService

/** One bubble in the group chat. [from] is null for the person. */
data class RelayMessage(
    val id: Long,
    val from: AiService?,
    val text: String,
    val pending: Boolean = false,
    /** The site gave no answer. [text] says why, and is never passed on to another AI. */
    val failed: Boolean = false,
    /** What the page looked like when it failed, without any conversation text. */
    val details: String = "",
    /** The AI was asked to respond to the others and had nothing to add. */
    val passed: Boolean = false,
    /** Starts a round the app began by itself, so it is not the person's own message. */
    val auto: Boolean = false,
)
