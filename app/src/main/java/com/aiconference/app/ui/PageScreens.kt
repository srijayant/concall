package com.aiconference.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aiconference.app.tiles.AiService
import com.aiconference.app.tiles.Tile
import com.aiconference.app.tiles.TileManager

@Composable
private fun PageHeader(title: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onBack)
        Text(
            title,
            style = Look.heading(20.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        actions()
    }
}

/** One AI's own website, with the controls that used to sit on its tile. */
@Composable
fun PageScreen(tile: Tile, manager: TileManager, actions: ConferenceActions) {
    val service = tile.service ?: return
    BackHandler {
        when {
            tile.popupOpen -> manager.closePopup(tile)
            else -> manager.closePage()
        }
    }
    Screen(background = Look.Paper, content = Look.Ink) {
        PageHeader(tile.label, onBack = { manager.closePage() }) {
            RoundButton(
                if (tile.micMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                if (tile.micMuted) "Let ${tile.label} hear" else "Stop ${tile.label} hearing",
                { manager.setTileMicMuted(tile, !tile.micMuted) },
                ink = if (tile.micMuted) Look.Stop else Look.Ink,
            )
            RoundButton(
                if (tile.outputMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                if (tile.outputMuted) "Unmute ${tile.label}" else "Mute ${tile.label}",
                { manager.setOutputMuted(tile, !tile.outputMuted) },
                ink = if (tile.outputMuted) Look.Stop else Look.Ink,
            )
            RoundButton(Icons.AutoMirrored.Filled.OpenInNew, "Open in a floating window", { actions.popOutTile(tile) })
            RoundButton(Icons.Filled.Refresh, "Reload", { manager.reload(tile) })
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (tile.poppedOut) {
                PoppedOutPlaceholder(tile) { actions.bringBackTile(tile) }
            } else {
                WebTile(tile, manager)
            }
        }
        if (actions.isNativeAppInstalled(service)) {
            // Gemini Live, for one, exists only in the app.
            Pill(
                if (service == AiService.GEMINI) "Gemini Live is in the app. Open it" else "Open the ${service.label} app",
                { actions.launchNativeApp(service) },
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
            )
        }
    }
}

/** Shown when Google turns the sign-in down: the ways in that do not need it. */
@Composable
fun LoginRefusedOverlay(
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
            .background(Look.Paper)
            .padding(16.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            "Google refused this sign-in",
            color = Look.Ink,
            style = Look.heading(20.sp),
            textAlign = TextAlign.Center,
        )
        Text(
            if (email) "Use the email on your ${tile.label} account instead."
            else "Gemini only accepts a Google account. Chrome already has yours.",
            color = Look.Quiet,
            fontSize = 15.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp),
        )
        Pill(
            if (email) "Use email" else "Open in Chrome",
            if (email) onEmail else onChrome,
            Modifier.padding(top = 14.dp),
            fill = Look.Ink,
            ink = Color.White,
        )
        if (!email && nativeAvailable) {
            Pill("Open the ${tile.label} app", onNative, Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
fun SignInScreen(
    tile: Tile,
    manager: TileManager,
    actions: ConferenceActions,
) {
    val clipboard = LocalClipboardManager.current
    var pasteNote by remember(tile.id) { mutableStateOf<String?>(null) }
    val service = tile.service

    BackHandler { manager.signInBack(tile) }

    Screen(background = Look.Paper, content = Look.Ink) {
        PageHeader("Sign in to ${tile.label}", onBack = { manager.finishSignIn(tile) }) {
            Pill("Done", { manager.finishSignIn(tile) }, fill = Look.Ink, ink = Color.White)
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
                        "Tap “Continue with Google”. The account is shared by all four, " +
                            "so Google asks for the password only the first time."
                },
                color = Look.Quiet,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
            )
            if (service?.emailLoginUrl != null) {
                Pill("Signing in by email? Paste the link", {
                    val text = clipboard.getText()?.text.orEmpty()
                    pasteNote = if (manager.pasteSignInLink(tile, text)) {
                        null
                    } else {
                        "Copy the sign-in link from the email, then tap again."
                    }
                }, Modifier.padding(top = 8.dp))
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
            tint = Look.Quiet,
            modifier = Modifier.size(28.dp),
        )
        Text(
            "${tile.label} is in a floating window",
            color = Look.Quiet,
            modifier = Modifier.padding(top = 8.dp),
        )
        Text(
            "Tap to bring back",
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}
