package com.aiconference.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.aiconference.app.ConferenceMode
import com.aiconference.app.tiles.AiService
import com.aiconference.app.tiles.Tile
import com.aiconference.app.tiles.TileKind
import com.aiconference.app.tiles.TileManager

/** Callbacks the screen needs from the hosting activity. */
class ConferenceActions(
    val popOutTile: (Tile) -> Unit,
    val bringBackTile: (Tile) -> Unit,
    val launchNativeApp: (AiService) -> Boolean,
    val launchNativeNow: (AiService) -> Boolean,
    val openInChrome: (String) -> Unit,
    val isNativeAppInstalled: (AiService) -> Boolean,
    val toggleSpeaker: () -> Boolean,
    val requestPermissions: () -> Unit,
)

@Composable
fun ConferenceScreen(
    manager: TileManager,
    actions: ConferenceActions,
    hasCameraPermission: Boolean,
    speakerOn: Boolean,
) {
    var showAddSheet by remember { mutableStateOf(false) }
    var showTurnSheet by remember { mutableStateOf(false) }
    val signingIn = manager.tiles.firstOrNull { it.signingIn && it.kind == TileKind.WEB }
    if (signingIn != null) {
        SignInScreen(tile = signingIn, manager = manager, actions = actions)
        return
    }

    Column(modifier = Modifier.fillMaxSize().background(Color(0xFF101014))) {
        HeaderBar(manager)
        ModeSwitch(manager)
        when (manager.mode) {
            ConferenceMode.TEXT -> Box(Modifier.weight(1f).fillMaxWidth()) {
                // Tiles stay attached and resumed. The thread covers them.
                HiddenRelayTiles(manager)
                RelayScreen(manager)
            }
            ConferenceMode.GRID, ConferenceMode.TURNS -> {
                if (manager.mode == ConferenceMode.TURNS) {
                    TurnBar(manager, onOrder = { showTurnSheet = true })
                }
                TileGrid(
                    manager = manager,
                    actions = actions,
                    hasCameraPermission = hasCameraPermission,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        ControlBar(
            manager = manager,
            speakerOn = speakerOn,
            onToggleSpeaker = actions.toggleSpeaker,
            onAdd = { showAddSheet = true },
        )
    }

    if (showAddSheet) {
        AddParticipantSheet(
            manager = manager,
            actions = actions,
            onDismiss = { showAddSheet = false },
        )
    }
    if (showTurnSheet) {
        TurnOrderSheet(manager = manager, onDismiss = { showTurnSheet = false })
    }
}

@Composable
private fun ModeSwitch(manager: TileManager) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ModeChip("Grid", manager.mode == ConferenceMode.GRID) { manager.switchMode(ConferenceMode.GRID) }
        ModeChip("Text", manager.mode == ConferenceMode.TEXT) { manager.switchMode(ConferenceMode.TEXT) }
        ModeChip("Turns", manager.mode == ConferenceMode.TURNS) { manager.switchMode(ConferenceMode.TURNS) }
    }
}

@Composable
private fun ModeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text = label,
        color = if (selected) Color(0xFF101014) else Color.White,
        style = MaterialTheme.typography.labelLarge,
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) Color(0xFF34C77B) else Color(0xFF2A2A32))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp),
    )
}

@Composable
private fun TurnBar(manager: TileManager, onOrder: () -> Unit) {
    val speaker = manager.currentSpeaker()
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            manager.turnStatus.ifBlank { "Waiting for ${speaker.label}" },
            color = speaker.accent,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onOrder) { Text("Order") }
        TextButton(onClick = { manager.skipTurn() }) { Text("Next") }
    }
}

/** Keeps the four relay WebViews alive while the thread covers them. */
@Composable
private fun HiddenRelayTiles(manager: TileManager) {
    Box(Modifier.fillMaxSize()) {
        manager.tiles.filter { it.kind == TileKind.WEB && it.service != null }.forEach { tile ->
            WebTile(tile, manager, Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun HeaderBar(manager: TileManager) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "AI Conference",
            color = Color.White,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.weight(1f))
        Text(
            text = when {
                !manager.micOpen -> "Mic muted"
                manager.mode == ConferenceMode.TEXT -> "Tiles are hidden"
                manager.mode == ConferenceMode.TURNS -> "One voice at a time"
                else -> "Every tile can hear"
            },
            color = Color(0xFF9A9AA5),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun TileGrid(
    manager: TileManager,
    actions: ConferenceActions,
    hasCameraPermission: Boolean,
    modifier: Modifier = Modifier,
) {
    val tiles = manager.tiles.toList()
    val columns = if (tiles.size <= 2) 1 else 2
    val rows = tiles.chunked(columns)

    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        rows.forEach { rowTiles ->
            Row(
                modifier = Modifier.fillMaxWidth().weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                rowTiles.forEach { tile ->
                    TileCard(
                        tile = tile,
                        manager = manager,
                        actions = actions,
                        hasCameraPermission = hasCameraPermission,
                        modifier = Modifier.weight(1f).fillMaxSize(),
                    )
                }
                // Keep cells square-ish when a row is not full.
                repeat(columns - rowTiles.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun TileCard(
    tile: Tile,
    manager: TileManager,
    actions: ConferenceActions,
    hasCameraPermission: Boolean,
    modifier: Modifier = Modifier,
) {
    val accent = tile.service?.accent ?: Color(0xFF34C77B)
    val isLiveMic = tile.kind == TileKind.WEB && manager.micOpen && !tile.micMuted

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF1A1A20))
            .border(
                width = if (isLiveMic) 2.dp else 1.dp,
                color = if (isLiveMic) accent else Color(0xFF2A2A32),
                shape = RoundedCornerShape(14.dp),
            ),
    ) {
        when {
            tile.poppedOut -> PoppedOutPlaceholder(tile) { actions.bringBackTile(tile) }
            tile.kind == TileKind.WEB -> {
                WebTile(tile, manager)
                if (tile.loginRefused) {
                    LoginRefusedOverlay(
                        tile = tile,
                        onEmail = { manager.beginEmailSignIn(tile) },
                        onChrome = {
                            tile.service?.let { actions.openInChrome(it.url) }
                        },
                        onNative = { tile.service?.let { actions.launchNativeNow(it) } },
                        nativeAvailable = tile.service?.let { actions.isNativeAppInstalled(it) } == true,
                    )
                } else if (tile.onLoginPage) {
                    Button(
                        onClick = { manager.beginSignIn(tile) },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 44.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accent,
                            contentColor = Color(0xFF101014),
                        ),
                    ) { Text("Sign in") }
                } else if (tile.service == AiService.GEMINI) {
                    // Google: Gemini Live is not in the Gemini web app.
                    Text(
                        text = if (actions.isNativeAppInstalled(AiService.GEMINI)) {
                            "Live is in the Gemini app"
                        } else {
                            "Live is not on the Gemini website"
                        },
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 44.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xE6101014))
                            .clickable(enabled = actions.isNativeAppInstalled(AiService.GEMINI)) {
                                actions.launchNativeNow(AiService.GEMINI)
                            }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                }
            }
            else -> CameraTile(
                tile = tile,
                hasCameraPermission = hasCameraPermission,
                onRequestPermission = actions.requestPermissions,
            )
        }

        // Name badge.
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(6.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xB3101014))
                .padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(accent))
            Spacer(Modifier.width(6.dp))
            Text(tile.label, color = Color.White, style = MaterialTheme.typography.labelSmall)
            if (isLiveMic) {
                Spacer(Modifier.width(6.dp))
                Icon(Icons.Filled.Mic, "live mic", tint = accent, modifier = Modifier.size(12.dp))
            }
        }

        // Per-tile controls.
        if (!tile.poppedOut) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xB3101014)),
            ) {
                if (tile.kind == TileKind.WEB) {
                    TileAction(
                        icon = if (tile.micMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                        description = if (tile.micMuted) "unmute ${tile.label}" else "mute ${tile.label} mic",
                        tint = if (tile.micMuted) Color(0xFFE05B5B) else Color.White,
                    ) { manager.setTileMicMuted(tile, !tile.micMuted) }
                    TileAction(
                        icon = if (tile.outputMuted) Icons.AutoMirrored.Filled.VolumeOff
                        else Icons.AutoMirrored.Filled.VolumeUp,
                        description = "mute ${tile.label}",
                        tint = if (tile.outputMuted) Color(0xFFE05B5B) else Color.White,
                    ) { manager.setOutputMuted(tile, !tile.outputMuted) }
                    TileAction(Icons.AutoMirrored.Filled.OpenInNew, "pop out") {
                        actions.popOutTile(tile)
                    }
                    TileAction(Icons.Filled.Refresh, "reload") { manager.reload(tile) }
                } else {
                    TileAction(Icons.Filled.Cameraswitch, "flip camera") {
                        tile.frontCamera = !tile.frontCamera
                    }
                }
                TileAction(Icons.Filled.Close, "remove tile") { manager.removeTile(tile) }
            }
        }
    }
}

@Composable
private fun RowScope.TileAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    tint: Color = Color.White,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick, modifier = Modifier.size(32.dp)) {
        Icon(icon, description, tint = tint, modifier = Modifier.size(16.dp))
    }
}

/** Shown when Google turns the sign-in down: the ways in that do not need it. */
@Composable
private fun LoginRefusedOverlay(
    tile: Tile,
    onEmail: () -> Unit,
    onChrome: () -> Unit,
    onNative: () -> Unit,
    nativeAvailable: Boolean,
    modifier: Modifier = Modifier.fillMaxSize(),
) {
    val email = tile.service?.emailLoginUrl != null
    Column(
        modifier = modifier
            .background(Color(0xF2101014))
            .padding(16.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            "Google refused this sign-in",
            color = Color.White,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        Text(
            if (email) "Use the email on your ${tile.label} account instead."
            else "Gemini only accepts a Google account. Chrome already has yours.",
            color = Color(0xFFC8C8D0),
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp),
        )
        Button(
            onClick = if (email) onEmail else onChrome,
            modifier = Modifier.padding(top = 14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = tile.service?.accent ?: Color(0xFF2A2A32),
                contentColor = Color(0xFF101014),
            ),
        ) {
            Text(if (email) "Use email" else "Open in Chrome")
        }
        if (!email && nativeAvailable) {
            TextButton(onClick = onNative) { Text("Open ${tile.label} app") }
        }
    }
}

@Composable
private fun SignInScreen(
    tile: Tile,
    manager: TileManager,
    actions: ConferenceActions,
) {
    val clipboard = LocalClipboardManager.current
    var pasteNote by remember(tile.id) { mutableStateOf<String?>(null) }
    val service = tile.service

    BackHandler { manager.signInBack(tile) }

    Column(modifier = Modifier.fillMaxSize().background(Color(0xFF101014))) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { manager.finishSignIn(tile) }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "back", tint = Color.White)
            }
            Text(
                "Sign in to ${tile.label}",
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { manager.finishSignIn(tile) }) {
                Text("Done", color = service?.accent ?: Color.White)
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            WebTile(tile, manager)
            if (tile.loginRefused) {
                LoginRefusedOverlay(
                    tile = tile,
                    onEmail = { manager.beginEmailSignIn(tile) },
                    onChrome = { service?.let { actions.openInChrome(it.url) } },
                    onNative = { service?.let { actions.launchNativeNow(it) } },
                    nativeAvailable = service?.let { actions.isNativeAppInstalled(it) } == true,
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                )
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                pasteNote ?: when {
                    service == AiService.GEMINI ->
                        "Sign in to Google once. ChatGPT, Claude, and Grok then reuse this account."
                    else ->
                        "Tap “Continue with Google”. The account is shared by every tile, " +
                            "so Google asks for the password only the first time."
                },
                color = Color(0xFF9A9AA5),
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
            )
            if (service?.emailLoginUrl != null) {
                TextButton(onClick = {
                    val text = clipboard.getText()?.text.orEmpty()
                    pasteNote = if (manager.pasteSignInLink(tile, text)) {
                        null
                    } else {
                        "Copy the sign-in link from the email, then tap again."
                    }
                }) { Text("Signing in by email? Paste the link") }
            }
        }
    }
}

@Composable
private fun PoppedOutPlaceholder(tile: Tile, onBringBack: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().clickable(onClick = onBringBack).padding(12.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            Icons.AutoMirrored.Filled.OpenInNew,
            null,
            tint = Color(0xFF9A9AA5),
            modifier = Modifier.size(28.dp),
        )
        Text(
            "${tile.label} is in a floating window",
            color = Color(0xFF9A9AA5),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 8.dp),
        )
        Text(
            "Tap to bring back",
            color = Color.White,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun ControlBar(
    manager: TileManager,
    speakerOn: Boolean,
    onToggleSpeaker: () -> Boolean,
    onAdd: () -> Unit,
) {
    var speaker by remember { mutableStateOf(speakerOn) }

    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilledTonalIconButton(
            onClick = { manager.setUserMicOpen(!manager.micOpen) },
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = if (manager.micOpen) Color(0xFF2A2A32) else Color(0xFFE05B5B),
            ),
            modifier = Modifier.size(52.dp),
        ) {
            Icon(
                if (manager.micOpen) Icons.Filled.Mic else Icons.Filled.MicOff,
                "toggle microphone",
                tint = Color.White,
            )
        }
        FilledTonalIconButton(
            onClick = { speaker = onToggleSpeaker() },
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = Color(0xFF2A2A32),
            ),
            modifier = Modifier.size(52.dp),
        ) {
            Icon(
                if (speaker) Icons.AutoMirrored.Filled.VolumeUp else Icons.Filled.PhoneInTalk,
                "toggle speaker",
                tint = Color.White,
            )
        }
        FilledTonalIconButton(
            onClick = onAdd,
            enabled = manager.canAddTile(),
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = Color(0xFF2A2A32),
            ),
            modifier = Modifier.size(52.dp),
        ) {
            Icon(Icons.Filled.Add, "add participant", tint = Color.White)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddParticipantSheet(
    manager: TileManager,
    actions: ConferenceActions,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Color(0xFF1A1A20)) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Text(
                "Add participant (${manager.tiles.size}/${TileManager.MAX_TILES})",
                color = Color.White,
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(bottom = 4.dp),
            )
            Text(
                "“Add tile” keeps it in this grid. “Open app” launches ChatGPT/Gemini/etc. separately — this phone cannot embed another app in a tile.",
                color = Color(0xFF9A9AA5),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            AiService.entries.forEach { service ->
                Row(
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(service.accent))
                    Spacer(Modifier.width(10.dp))
                    Text(service.label, color = Color.White, modifier = Modifier.weight(1f))
                    TextButton(
                        onClick = { manager.addWebTile(service); onDismiss() },
                        enabled = manager.canAddTile(),
                    ) { Text("Add tile") }
                    if (actions.isNativeAppInstalled(service)) {
                        TextButton(onClick = { actions.launchNativeApp(service); onDismiss() }) {
                            Text("Open app")
                        }
                    }
                }
            }
            if (!manager.hasCameraTile()) {
                Row(
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.Videocam, null, tint = Color(0xFF34C77B), modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Your camera", color = Color.White, modifier = Modifier.weight(1f))
                    TextButton(
                        onClick = { manager.addCameraTile(); onDismiss() },
                        enabled = manager.canAddTile(),
                    ) { Text("Add tile") }
                }
            }
        }
    }
}
