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
)
