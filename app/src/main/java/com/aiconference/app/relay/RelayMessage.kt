package com.aiconference.app.relay

import com.aiconference.app.tiles.AiService

data class RelayMessage(
    val id: Long,
    val from: AiService?,
    val text: String,
    val pending: Boolean = false,
)
