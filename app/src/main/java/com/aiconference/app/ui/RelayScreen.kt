package com.aiconference.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.aiconference.app.relay.RelayMessage
import com.aiconference.app.tiles.TileManager

/** One thread. The tiles stay loaded and hidden; this screen is what the person sees. */
@Composable
fun RelayScreen(manager: TileManager, modifier: Modifier = Modifier) {
    var draft by remember { mutableStateOf("") }
    Column(modifier = modifier.fillMaxSize().background(Color(0xFF101014))) {
        val waiting = manager.tiles.filter { it.kind == com.aiconference.app.tiles.TileKind.WEB && it.onLoginPage }
        if (waiting.isNotEmpty()) {
            Text(
                waiting.joinToString { it.label } + " still need sign-in. Switch to Grid, sign in, then come back.",
                color = Color(0xFFE0C36A),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(manager.relayMessages, key = { it.id }) { message ->
                RelayBubble(message)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Message all four") },
                singleLine = false,
            )
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = {
                    val text = draft.trim()
                    if (text.isNotEmpty()) {
                        manager.sendRelay(text)
                        draft = ""
                    }
                },
                enabled = !manager.relayBusy,
            ) { Text("Send") }
        }
    }
}

@Composable
private fun RelayBubble(message: RelayMessage) {
    val mine = message.from == null
    val accent = message.from?.accent ?: Color(0xFF34C77B)
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (mine) Alignment.End else Alignment.Start,
    ) {
        if (!mine) {
            Text(message.from?.label ?: "", color = accent, modifier = Modifier.padding(start = 4.dp, bottom = 2.dp))
        }
        Text(
            text = if (message.pending) "…" else message.text,
            color = Color.White,
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .background(if (mine) Color(0xFF1F6F4A) else Color(0xFF1A1A20))
                .padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}
