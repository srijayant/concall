package com.aiconference.app.ui

import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.aiconference.app.ConferenceMode
import com.aiconference.app.relay.DiscussionFiles
import com.aiconference.app.relay.EndedDiscussion
import com.aiconference.app.relay.RelayMessage
import com.aiconference.app.relay.RelayThread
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

/**
 * Picks the screen. The four pages are always attached underneath, full size,
 * because the chat types into them and the call listens to them. Every screen
 * is opaque and takes the touches.
 */
@Composable
fun ConferenceScreen(
    manager: TileManager,
    actions: ConferenceActions,
    hasCameraPermission: Boolean,
    speakerOn: Boolean,
) {
    // Kept here so a half-written message survives reading an answer or taking a call.
    val draft = rememberSaveable { mutableStateOf("") }
    var reading by remember { mutableStateOf<RelayMessage?>(null) }
    var editingNote by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val signingIn = manager.tiles.firstOrNull { it.signingIn && it.kind == TileKind.WEB }
    val inFront = signingIn ?: manager.openPage

    val people = AiService.entries.map { service ->
        val tile = manager.tileFor(service)
        Person(
            service = service,
            presence = when {
                tile == null || !tile.checked -> Presence.CHECKING
                tile.onLoginPage -> Presence.SIGNED_OUT
                else -> Presence.READY
            },
            on = service !in manager.leftOut,
        )
    }

    Box(Modifier.fillMaxSize()) {
        LivePages(manager, except = inFront)
        val message = reading
        when {
            signingIn != null -> SignInScreen(signingIn, manager, actions)
            inFront != null -> PageScreen(inFront, manager, actions)
            manager.mode != ConferenceMode.TEXT -> Call(manager, actions, people, hasCameraPermission, speakerOn)
            manager.showPeople -> PeopleScreen(
                people = people,
                onSignIn = { service -> manager.tileFor(service)?.let { manager.beginSignIn(it) } },
                onStart = { manager.finishPeople() },
            )
            editingNote -> {
                BackHandler { editingNote = false }
                RoomNoteScreen(
                    saved = manager.roomNote,
                    onBack = { editingNote = false },
                    onSave = {
                        manager.saveRoomNote(it)
                        editingNote = false
                    },
                )
            }
            message?.from != null -> {
                BackHandler { reading = null }
                AnswerScreen(
                    round = RelayThread.roundOf(manager.relayMessages, message.id),
                    startWith = message.from,
                    busy = manager.relayBusy || manager.ended != null,
                    onBack = { reading = null },
                    onOpenPage = { manager.openPageOf(it) },
                    onAskOthers = { if (manager.askOthersAbout(it)) reading = null },
                    onReply = { service, text ->
                        manager.sendRelay(text, only = service).also { sent -> if (sent) reading = null }
                    },
                )
            }
            else -> ChatScreen(
                people = people,
                messages = manager.relayMessages,
                busy = manager.relayBusy,
                talking = manager.talkToEachOther,
                queued = manager.queued,
                ended = manager.ended,
                onResume = { manager.resumeDiscussion() },
                onShare = { shareDiscussion(context, it) },
                onNewChat = { manager.newChat() },
                onEnd = { manager.endDiscussion() },
                draft = draft,
                onTalking = { manager.updateTalkToEachOther(it) },
                onSend = { manager.sendRelay(it) },
                onTogglePerson = { manager.toggleRecipient(it) },
                onPeople = { manager.openPeople() },
                onCall = { manager.switchMode(ConferenceMode.TURNS) },
                onNote = { editingNote = true },
                onRead = { reading = it },
                onLetThemReply = { manager.letThemReply(it) },
            )
        }
    }
}

private fun shareDiscussion(context: Context, discussion: EndedDiscussion) {
    val send = Intent(Intent.ACTION_SEND)
        .setType(DiscussionFiles.MIME)
        .putExtra(Intent.EXTRA_STREAM, discussion.uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, "Share discussion"))
}

/** Keeps every page running while a screen covers it. */
@Composable
private fun LivePages(manager: TileManager, except: Tile?) {
    manager.tiles
        .filter { it.kind == TileKind.WEB && it !== except && !it.poppedOut }
        .forEach { tile -> key(tile.id) { WebTile(tile, manager, covered = true) } }
}

@Composable
private fun Call(
    manager: TileManager,
    actions: ConferenceActions,
    people: List<Person>,
    hasCameraPermission: Boolean,
    speakerOn: Boolean,
) {
    var speaker by remember { mutableStateOf(speakerOn) }
    var cameraOn by remember { mutableStateOf(false) }
    var showOrder by remember { mutableStateOf(false) }
    val takingTurns = manager.mode == ConferenceMode.TURNS
    val leave = { manager.switchMode(ConferenceMode.TEXT) }
    BackHandler(onBack = leave)

    // The order lives outside Compose. Reading the revision redraws it.
    val order = manager.turnRevision.let { manager.turnSnapshot() }
    val state = CallState(
        people = people,
        takingTurns = takingTurns,
        order = order,
        turn = manager.currentSpeaker(),
        speaking = manager.speaking,
        status = when {
            takingTurns -> manager.turnStatus
            manager.speaking != null -> "Speaking now. Everyone can hear."
            else -> "Everyone is listening."
        },
        micOpen = manager.micOpen,
        speakerOn = speaker,
        cameraOn = cameraOn,
    )
    CallScreen(
        state = state,
        actions = CallActions(
            onMode = { manager.switchMode(if (it) ConferenceMode.TURNS else ConferenceMode.EVERYONE) },
            onOrder = { showOrder = true },
            onSkip = { manager.skipTurn() },
            onOpenPage = { manager.openPageOf(it) },
            onMic = { manager.setUserMicOpen(!manager.micOpen) },
            onCamera = {
                cameraOn = !cameraOn
                if (cameraOn && !hasCameraPermission) actions.requestPermissions()
            },
            onSpeaker = { speaker = actions.toggleSpeaker() },
            onLeave = leave,
        ),
        camera = {
            manager.tiles.firstOrNull { it.kind == TileKind.CAMERA }?.let { tile ->
                CameraTile(tile, hasCameraPermission, onRequestPermission = actions.requestPermissions)
            }
        },
    )
    if (showOrder) TurnOrderSheet(manager = manager, onDismiss = { showOrder = false })
}
