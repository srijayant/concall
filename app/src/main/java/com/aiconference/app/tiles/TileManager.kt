package com.aiconference.app.tiles

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.aiconference.app.ConferenceMode
import com.aiconference.app.popout.PopOutActivity
import com.aiconference.app.relay.DiscussionFiles
import com.aiconference.app.relay.EndedDiscussion
import com.aiconference.app.relay.RelayMessage
import com.aiconference.app.relay.RelayOutcome
import com.aiconference.app.relay.RelaySession
import com.aiconference.app.relay.RelayThread
import com.aiconference.app.relay.RoomNote
import com.aiconference.app.relay.SiteAdapters
import com.aiconference.app.turns.SilenceGate
import com.aiconference.app.turns.TurnOrder
import com.aiconference.app.web.LoginUrls
import com.aiconference.app.web.TileWebViewFactory
import java.util.UUID

/**
 * App-scoped state for the conference: the list of tiles, the WebView pool
 * (so sessions survive recomposition / pop-out moves), sign-in, and mic
 * arbitration.
 *
 * Mic policy: every web tile may listen, so the AIs hear the room and each
 * other. A tile's own mic control stops only that tile. The global mute
 * stops all of them. Playback from every tile is mixed; see SharedPlayback.
 */
class TileManager(private val appContext: Context) : TileWebViewFactory.Host {

    companion object {
        const val MAX_TILES = 6
        private const val TURN_POLL_MS = 200L
        private const val SPEAKING_LEVEL = 0.02f
        private const val SPEAKING_HOLD_MS = 1200L
        private const val PREFS = "ui"
        private const val PREF_SETUP_DONE = "setup_done"
        private const val PREF_ROOM_NOTE = "room_note"
        private const val PREF_BRIEFED = "briefed_"
        private const val PREF_TALK = "talk_switch"

        private const val TALKING = "Talking to each other"

        /** The AIs pause here and wait for a tap, so a forgotten phone does not use up four plans. */
        private const val MAX_TALK_ROUNDS = 10
        private const val TALK_PAUSE_MS = 800L
        private const val PAGES_BACK_MS = 5000L

        /** Gemini's website has no voice mode, so a turn given to it would never end. */
        private val VOICES = listOf(AiService.CHATGPT, AiService.GROK, AiService.CLAUDE)
    }

    val tiles = mutableStateListOf<Tile>()

    /** Global user mute. Applies to every tile. */
    var micOpen by mutableStateOf(true)
        private set

    var mode by mutableStateOf(ConferenceMode.TEXT)
        private set

    val relayMessages = mutableStateListOf<RelayMessage>()
    var relayBusy by mutableStateOf(false)
        private set

    /** AIs the person has switched off for the next message. */
    val leftOut = mutableStateListOf<AiService>()

    /** The sign-in list. Shown on first run, and again whenever the person asks for it. */
    var showPeople by mutableStateOf(!prefs().getBoolean(PREF_SETUP_DONE, false))
        private set

    /** What every AI is told before the first message. The person can rewrite it. */
    var roomNote by mutableStateOf(prefs().getString(PREF_ROOM_NOTE, null) ?: RoomNote.DEFAULT)
        private set

    /** On: after every round the AIs answer each other, until they have nothing to add. */
    var talkToEachOther by mutableStateOf(prefs().getBoolean(PREF_TALK, false))
        private set

    /** Set once the person ends the discussion. Nothing is sent until they go on or start a new one. */
    var ended by mutableStateOf<EndedDiscussion?>(null)
        private set
    private val files = DiscussionFiles(appContext)
    private var savedBefore: EndedDiscussion? = null

    /** What the person wrote while the AIs were busy. It goes out when the round ends. */
    var queued by mutableStateOf("")
        private set

    /** The AI whose own page is open full screen. */
    var openPage by mutableStateOf<Tile?>(null)
        private set

    /** Whose voice is coming out of the phone during a call, as far as the page lets us hear it. */
    var speaking by mutableStateOf<AiService?>(null)
        private set

    var turnRandom by mutableStateOf(false)
        private set
    var turnRevision by mutableStateOf(0)
        private set
    var turnStatus by mutableStateOf("")
        private set

    /** Set by the activity on screen. Asks Android for the microphone, then calls back. */
    var micPermissionRequester: ((done: () -> Unit) -> Unit)? = null

    private val webViews = HashMap<String, WebView>()
    private val turns = TurnOrder(VOICES)

    /** Tiles whose page took the microphone during this call. */
    private val voiceUsed = mutableSetOf<String>()
    private var lastHeardAt = 0L
    private val silence = SilenceGate()
    private val handler = Handler(Looper.getMainLooper())
    private var nextMessageId = 1L
    private var pendingReplies = 0
    private var noteInRound = ""
    private var talkRounds = 0

    /** Who each AI was last told is on the call. */
    private val toldRoom = HashMap<AiService, List<AiService>>()
    private var roundForAll = true

    /** AIs that had the note on a page whose address never gained a chat id. */
    private val briefedHere = mutableSetOf<AiService>()
    private val relay = RelaySession(
        webViewFor = { service -> tileFor(service)?.let { webViewFor(it) } },
        onDone = { service, outcome -> finishRelayReply(service, outcome) },
    )
    private val pollTurns = object : Runnable {
        override fun run() {
            if (mode != ConferenceMode.TURNS) return
            val service = turns.current()
            val tile = tileFor(service)
            val webView = tile?.let { webViews[it.id] }
            if (tile == null || webView == null) {
                handler.postDelayed(this, TURN_POLL_MS)
                return
            }
            TileWebViewFactory.readLevel(webView, service) { level ->
                if (mode != ConferenceMode.TURNS || turns.current() != service) return@readLevel
                if (silence.onLevel(level, TURN_POLL_MS)) advanceTurn()
                else if (silence.heardSpeech) {
                    speaking = service
                    turnStatus = "Speaking now. The others wait."
                }
            }
            handler.postDelayed(this, TURN_POLL_MS)
        }
    }

    /** Everyone at once: whoever is loudest is shown as the speaker. */
    private val pollEveryone = object : Runnable {
        override fun run() {
            if (mode != ConferenceMode.EVERYONE) return
            VOICES.forEach { service ->
                val webView = tileFor(service)?.let { webViews[it.id] } ?: return@forEach
                TileWebViewFactory.readLevel(webView, service) { level ->
                    if (mode != ConferenceMode.EVERYONE || level < SPEAKING_LEVEL) return@readLevel
                    speaking = service
                    lastHeardAt = System.currentTimeMillis()
                }
            }
            if (System.currentTimeMillis() - lastHeardAt > SPEAKING_HOLD_MS) speaking = null
            handler.postDelayed(this, TURN_POLL_MS)
        }
    }

    /** Windows opened by a tile's page, at most one per tile. */
    private val popups = HashMap<String, WebView>()

    init {
        TileWebViewFactory.dropLegacyProfiles()
        // Default roster: the four AIs plus the user's camera tile.
        addCameraTile()
        AiService.entries.forEach { addWebTile(it) }
    }

    fun canAddTile(): Boolean = tiles.size < MAX_TILES

    fun hasCameraTile(): Boolean = tiles.any { it.kind == TileKind.CAMERA }

    fun addWebTile(service: AiService): Tile? {
        if (!canAddTile()) return null
        val tile = Tile(UUID.randomUUID().toString(), TileKind.WEB, service)
        tiles.add(tile)
        return tile
    }

    fun addCameraTile(): Tile? {
        if (!canAddTile() || hasCameraTile()) return null
        val tile = Tile(UUID.randomUUID().toString(), TileKind.CAMERA, null)
        tiles.add(tile)
        return tile
    }

    fun tileById(id: String): Tile? = tiles.firstOrNull { it.id == id }

    /** Get or lazily create the WebView backing a web tile. */
    fun webViewFor(tile: Tile): WebView =
        webViews.getOrPut(tile.id) { TileWebViewFactory.create(appContext, tile, this) }

    private fun prefs() = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun openPeople() {
        showPeople = true
    }

    fun finishPeople() {
        showPeople = false
        prefs().edit().putBoolean(PREF_SETUP_DONE, true).apply()
    }

    /** Show one AI's own page. A page still on a login wall goes to sign-in instead. */
    fun openPageOf(service: AiService) {
        val tile = tileFor(service) ?: return
        if (tile.onLoginPage) beginSignIn(tile) else openPage = tile
    }

    fun closePage() {
        openPage = null
    }

    fun peekWebView(tile: Tile): WebView? = webViews[tile.id]

    fun reload(tile: Tile) {
        webViews[tile.id]?.reload()
    }

    fun popupFor(tile: Tile): WebView? = popups[tile.id]

    fun closePopup(tile: Tile) {
        tile.popupOpen = false
        popups.remove(tile.id)?.let { popup ->
            (popup.parent as? android.view.ViewGroup)?.removeView(popup)
            popup.destroy()
        }
    }

    /**
     * Open the full-screen sign-in page. A login page already on screen is
     * kept, so typed text survives. Otherwise the service's sign-in page
     * loads, which for Gemini is Google's own.
     */
    fun beginSignIn(tile: Tile) {
        val service = tile.service ?: return
        showSignIn(tile)
        tile.loginRefused = false
        val current = webViews[tile.id]?.url
        val alreadyOnLogin = current != null &&
            !LoginUrls.isRefused(current) &&
            LoginUrls.isLoginPage(service, current)
        if (alreadyOnLogin) {
            webViews[tile.id]?.requestFocus()
        } else {
            webViewFor(tile).loadUrl(service.signInUrl)
        }
    }

    /** The fallback after Google refuses: the service's own email form. */
    fun beginEmailSignIn(tile: Tile) {
        val emailUrl = tile.service?.emailLoginUrl ?: return
        closePopup(tile)
        showSignIn(tile)
        tile.loginRefused = false
        webViewFor(tile).loadUrl(emailUrl)
    }

    private fun showSignIn(tile: Tile) {
        tiles.forEach { it.signingIn = false }
        tile.signingIn = true
        tile.signInDismissed = false
        if (tile.onLoginPage) tile.sawLoginDuringSignIn = true
    }

    /** The person closed the sign-in screen. */
    fun finishSignIn(tile: Tile) {
        tile.signInDismissed = true
        endSignIn(tile)
    }

    private fun endSignIn(tile: Tile) {
        closePopup(tile)
        tile.signingIn = false
        tile.sawLoginDuringSignIn = false
        tile.loginRefused = false
        TileWebViewFactory.flushCookies()
    }

    /** Back on the sign-in screen: close the account window, then page back, then leave. */
    fun signInBack(tile: Tile) {
        val wv = webViews[tile.id]
        when {
            tile.popupOpen -> closePopup(tile)
            wv != null && wv.canGoBack() -> wv.goBack()
            else -> finishSignIn(tile)
        }
    }

    /** Open a copied magic link in this tile. Returns false when it isn't this service. */
    fun pasteSignInLink(tile: Tile, clipboardText: String): Boolean {
        val service = tile.service ?: return false
        if (!LoginUrls.pasteAllowed(service, clipboardText)) return false
        val url = LoginUrls.extractHttpsUrl(clipboardText) ?: return false
        closePopup(tile)
        tile.signingIn = true
        tile.sawLoginDuringSignIn = true
        webViewFor(tile).loadUrl(url)
        return true
    }

    /** Stop or resume one tile's microphone. The others keep listening. */
    fun setTileMicMuted(tile: Tile, muted: Boolean) {
        tile.micMuted = muted
        applyMicState()
    }

    fun setUserMicOpen(open: Boolean) {
        micOpen = open
        applyMicState()
    }

    fun setOutputMuted(tile: Tile, muted: Boolean) {
        tile.outputMuted = muted
        applyOutputState()
    }

    fun switchMode(next: ConferenceMode) {
        if (mode == next) return
        val previous = mode
        mode = next
        speaking = null
        if (next == ConferenceMode.TEXT) ensureRelayTiles()
        if (next == ConferenceMode.TURNS) beginTurn() else stopTurns()
        if (next == ConferenceMode.EVERYONE) {
            VOICES.forEach { startVoice(it) }
            handler.removeCallbacks(pollEveryone)
            handler.post(pollEveryone)
        }
        if (next == ConferenceMode.TEXT && previous != ConferenceMode.TEXT) {
            endVoice()
            // A message left waiting when the call began goes out once the pages are back.
            handler.postDelayed({ if (queued.isNotBlank()) afterRound() }, PAGES_BACK_MS)
        }
        applyMicState()
        applyOutputState()
    }

    fun saveRoomNote(text: String) {
        roomNote = text.trim()
        prefs().edit().putString(PREF_ROOM_NOTE, roomNote).apply()
    }

    /** The note in front of [text], unless this AI's open chat has already had it. */
    private fun withRoomNote(service: AiService, message: String): String {
        val text = message + "\n\n" + RoomNote.SHORT
        val room = recipients()
        val known = toldRoom.put(service, room)
        return when {
            needsNote(service) -> RoomNote.inFront(roomNote, service, room, text)
            known != null && known != room -> RoomNote.roomChanged(service, room, text)
            else -> text
        }
    }

    private fun needsNote(service: AiService): Boolean {
        val url = tileFor(service)?.let { webViews[it.id] }?.url
        val told = prefs().getString(PREF_BRIEFED + service.name, null)
        return roomNote.isNotBlank() && (told != roomNote || (RoomNote.isFreshChat(url) && service !in briefedHere))
    }

    private fun inRoom(service: AiService): Boolean =
        service !in leftOut && tileFor(service)?.let { it.checked && !it.onLoginPage } == true

    /** Signed in and not switched off, in the order they are listed. */
    fun recipients(): List<AiService> = AiService.entries.filter { inRoom(it) }

    /** Leaving someone out takes effect at once: it stops writing, and nobody is passed its answers. */
    fun toggleRecipient(service: AiService) {
        if (leftOut.remove(service)) return
        leftOut.add(service)
        val index = relayMessages.indexOfLast { it.from == service && it.pending }
        if (index < 0) return
        relay.drop(service)
        relayMessages.removeAt(index)
        oneFewerPending()
    }

    /** What the others may be shown: answers from those still in the conversation. */
    private fun answersStillIn(messageId: Long): Map<AiService, String> =
        RelayThread.answers(RelayThread.roundOf(relayMessages, messageId)).filterKeys { it !in leftOut }

    /**
     * One message to everyone who is switched on, or to [only] one of them.
     * While the AIs are busy, a message to everyone waits for the round to end.
     */
    fun sendRelay(text: String, only: AiService? = null): Boolean {
        if (text.isBlank() || ended != null) return false
        if (only != null) return startRound(text, mapOf(only to text), forAll = false)
        if (relayBusy) {
            queued = listOf(queued, text).filter { it.isNotBlank() }.joinToString("\n")
            return true
        }
        talkRounds = 0
        val all = listOf(queued, text).filter { it.isNotBlank() }.joinToString("\n")
        return startRound(all, recipients().associateWith { all }).also { if (it) queued = "" }
    }

    /** Turning it on picks up from the last answers. Turning it off lets the current ones finish. */
    fun updateTalkToEachOther(on: Boolean) {
        talkToEachOther = on
        prefs().edit().putBoolean(PREF_TALK, on).apply()
        if (on && !relayBusy && ended == null) relayMessages.lastOrNull()?.let { letThemReply(it.id) }
    }

    /** What follows a finished round: the person's waiting message first, then the AIs' own talk. */
    private fun afterRound() {
        if (relayBusy || ended != null || mode != ConferenceMode.TEXT) return
        val last = relayMessages.lastOrNull() ?: return
        val answers = answersStillIn(last.id)
        if (queued.isNotBlank()) {
            val said = queued
            val heard = if (talkToEachOther && roundForAll) answers else emptyMap()
            talkRounds = 0
            if (startRound(said, RelayThread.crossTalk(heard, recipients(), said))) queued = ""
        } else if (talkToEachOther && roundForAll && talkRounds < MAX_TALK_ROUNDS) {
            talkRounds += 1
            startRound(TALKING, RelayThread.crossTalk(answers, recipients()), auto = true)
        }
    }

    /** Stops everyone and saves what was said as a file. */
    fun endDiscussion() {
        if (ended != null || relayMessages.isEmpty()) return
        relayMessages.filter { it.pending }.forEach { message -> message.from?.let { relay.drop(it) } }
        relayMessages.removeAll { it.pending }
        pendingReplies = 0
        relayBusy = false
        if (queued.isNotBlank()) relayMessages.add(RelayMessage(nextMessageId++, null, "$queued\n(Not sent)"))
        queued = ""
        ended = files.save(relayMessages, savedBefore).also { if (it.name != null) savedBefore = it }
    }

    /** Goes on with a discussion that was ended. Ending it again updates the same file. */
    fun resumeDiscussion() {
        ended = null
    }

    /** Saves the discussion, then opens an empty chat in the app and on every AI's page. */
    fun newChat() {
        if (ended == null) {
            endDiscussion()
            // Keep it on screen when it could not be saved. Asking again clears it.
            if (ended?.let { it.name == null } == true) return
        }
        relayMessages.clear()
        ended = null
        savedBefore = null
        talkRounds = 0
        toldRoom.clear()
        briefedHere.clear()
        AiService.entries.forEach { service ->
            val tile = tileFor(service)?.takeIf { it.checked && !it.onLoginPage } ?: return@forEach
            // Not ready again until the empty page has loaded.
            tile.checked = false
            webViewFor(tile).loadUrl(service.url)
        }
    }

    /** Pass the answers in [messageId]'s round around, so each AI responds to the others. */
    fun letThemReply(messageId: Long): Boolean {
        val answers = answersStillIn(messageId)
        talkRounds = 1
        return startRound(TALKING, RelayThread.crossTalk(answers, recipients()), auto = true)
    }

    /** Ask the others about one AI's answer. */
    fun askOthersAbout(message: RelayMessage): Boolean {
        val from = message.from ?: return false
        return startRound(
            "What do you think of ${from.label}’s answer?",
            RelayThread.crossTalk(mapOf(from to message.text), recipients()),
        )
    }

    private fun startRound(
        shown: String,
        texts: Map<AiService, String>,
        auto: Boolean = false,
        forAll: Boolean = true,
    ): Boolean {
        if (relayBusy || ended != null || texts.isEmpty()) return false
        ensureRelayTiles()
        relayBusy = true
        roundForAll = forAll
        relayMessages.add(RelayMessage(nextMessageId++, null, shown, auto = auto))
        texts.keys.forEach { service ->
            relayMessages.add(RelayMessage(nextMessageId++, service, "", pending = true))
        }
        pendingReplies = texts.size
        noteInRound = roomNote
        relay.send(texts.mapValues { (service, text) -> withRoomNote(service, text) })
        return true
    }

    fun turnSnapshot() = turns.snapshot()

    fun currentSpeaker(): AiService = turns.current()

    fun moveTurn(from: Int, to: Int) {
        turns.move(from, to)
        turnRevision += 1
        if (mode == ConferenceMode.TURNS) beginTurn()
    }

    fun updateTurnRandom(on: Boolean) {
        turns.setRandom(on)
        turnRandom = on
        turnRevision += 1
    }

    /** Used when silence detection never hears the reply. Does not skip a turn that is still speaking. */
    fun skipTurn() {
        if (mode == ConferenceMode.TURNS) advanceTurn()
    }

    private fun ensureRelayTiles() {
        SiteAdapters.all.forEach { adapter ->
            val tile = tileFor(adapter.service) ?: addWebTile(adapter.service) ?: return@forEach
            webViewFor(tile)
        }
    }

    fun tileFor(service: AiService): Tile? =
        tiles.firstOrNull { it.kind == TileKind.WEB && it.service == service }

    private fun finishRelayReply(service: AiService, outcome: RelayOutcome) {
        val done = when (outcome) {
            is RelayOutcome.Answered -> {
                // Only an answer proves the note arrived.
                prefs().edit().putString(PREF_BRIEFED + service.name, noteInRound).apply()
                if (RoomNote.isFreshChat(tileFor(service)?.let { webViews[it.id] }?.url)) briefedHere += service
                val passed = RelayThread.isPass(outcome.text)
                RelayMessage(0, service, if (passed) "Nothing to add." else RelayThread.withoutPass(outcome.text), passed = passed)
            }
            is RelayOutcome.Failed ->
                RelayMessage(0, service, outcome.reason, failed = true, details = outcome.details)
        }
        val index = relayMessages.indexOfLast { it.from == service && it.pending }
        if (index >= 0) {
            relayMessages[index] = done.copy(id = relayMessages[index].id)
        } else {
            relayMessages.add(done.copy(id = nextMessageId++))
        }
        oneFewerPending()
    }

    private fun oneFewerPending() {
        pendingReplies -= 1
        if (pendingReplies <= 0) {
            relayBusy = false
            handler.postDelayed({ afterRound() }, TALK_PAUSE_MS)
        }
    }

    private fun beginTurn() {
        silence.reset()
        speaking = null
        val service = turns.current()
        turnStatus = "Your turn to talk. ${service.label} is listening."
        turnRevision += 1
        applyMicState()
        applyOutputState()
        startVoice(service)
        handler.removeCallbacks(pollTurns)
        handler.post(pollTurns)
    }

    private fun advanceTurn() {
        // Someone who is not signed in has nothing to say, so pass over them.
        for (step in VOICES.indices) {
            turns.advance()
            if (tileFor(turns.current())?.onLoginPage == false) break
        }
        beginTurn()
    }

    /** Press the page's voice button, unless that page already has the microphone. */
    private fun startVoice(service: AiService) {
        val tile = tileFor(service) ?: return
        if (tile.id in voiceUsed) return
        webViews[tile.id]?.let { TileWebViewFactory.startVoice(it, service) }
    }

    /**
     * The call is over. A page left in voice mode keeps the microphone and
     * hides the box that the group chat types into, so it is loaded again.
     */
    private fun endVoice() {
        voiceUsed.forEach { id -> webViews[id]?.reload() }
        voiceUsed.clear()
    }

    private fun stopTurns() {
        handler.removeCallbacks(pollTurns)
        silence.reset()
        turnStatus = ""
    }

    private fun applyMicState() {
        tiles.filter { it.kind == TileKind.WEB }.forEach { tile ->
            val service = tile.service ?: return@forEach
            val enabled = micOpen && !tile.micMuted && micAllowed(service)
            webViews[tile.id]?.let { TileWebViewFactory.setMicEnabled(it, service, enabled) }
        }
    }

    private fun applyOutputState() {
        tiles.filter { it.kind == TileKind.WEB }.forEach { tile ->
            val service = tile.service ?: return@forEach
            val enabled = !tile.outputMuted && outputAllowed(service)
            webViews[tile.id]?.let { TileWebViewFactory.setOutputEnabled(it, service, enabled) }
        }
    }

    private fun micAllowed(service: AiService): Boolean = when (mode) {
        ConferenceMode.EVERYONE -> true
        ConferenceMode.TEXT -> false
        ConferenceMode.TURNS -> service == turns.current()
    }

    private fun outputAllowed(service: AiService): Boolean = when (mode) {
        ConferenceMode.EVERYONE -> true
        ConferenceMode.TEXT -> false
        ConferenceMode.TURNS -> service == turns.current()
    }

    // ---- TileWebViewFactory.Host ----

    override fun onMicRequested(tileId: String) {
        val tile = tileById(tileId) ?: return
        voiceUsed += tileId
        // Pressing the page's mic button means this tile should hear.
        if (tile.micMuted) setTileMicMuted(tile, false)
    }

    override fun requestMicPermission(done: () -> Unit) {
        micPermissionRequester?.invoke(done) ?: done()
    }

    override fun onPageReady(tileId: String) {
        val tile = tileById(tileId) ?: return
        val service = tile.service ?: return
        tile.checked = true
        briefedHere -= service
        val wv = webViews[tileId] ?: return
        // Re-assert per-tile state after navigation resets the page's JS world.
        TileWebViewFactory.setMicEnabled(wv, service, micOpen && !tile.micMuted && micAllowed(service))
        TileWebViewFactory.setOutputEnabled(wv, service, !tile.outputMuted && outputAllowed(service))
    }

    /**
     * One tile finished signing in. The Google account it used is now in the
     * shared cookie store, so the next tile still on a login page opens for
     * its own "Continue with Google".
     */
    override fun onSignedIn(tileId: String) {
        val tile = tileById(tileId) ?: return
        if (!tile.signingIn) return
        endSignIn(tile)
        refreshGoogleTiles(except = tile)
        tiles.firstOrNull {
            it !== tile && it.kind == TileKind.WEB && it.onLoginPage && !it.poppedOut && !it.signInDismissed
        }?.let { beginSignIn(it) }
    }

    /** A Gemini tile that loaded signed out picks the Google account up on reload. */
    private fun refreshGoogleTiles(except: Tile) {
        if (!TileWebViewFactory.googleSignedIn()) return
        tiles.filter { it !== except && it.service == AiService.GEMINI && it.onLoginPage }.forEach { tile ->
            val wv = webViews[tile.id] ?: return@forEach
            val url = wv.url
            if (url != null && LoginUrls.isLoginPage(AiService.GEMINI, url, googleSignedIn = true)) return@forEach
            tile.onLoginPage = false
            wv.loadUrl(AiService.GEMINI.url)
        }
    }

    override fun onPopupOpened(tileId: String, popup: WebView) {
        val tile = tileById(tileId)
        if (tile == null) {
            popup.post { popup.destroy() }
            return
        }
        closePopup(tile)
        popups[tileId] = popup
        tile.popupOpen = true
        // The pop-out window only hosts the page itself.
        if (tile.poppedOut) PopOutActivity.closeFor(tileId)
    }

    override fun onPopupPage(tileId: String, url: String) {
        val tile = tileById(tileId) ?: return
        val service = tile.service ?: return
        if (!tile.popupOpen) return
        if (LoginUrls.isRefused(url)) tile.loginRefused = true
        if (LoginUrls.isLoginPage(service, url)) {
            // An account window is too small to use in a quarter-screen tile.
            if (!tile.signingIn) showSignIn(tile)
            tile.sawLoginDuringSignIn = true
        }
    }

    override fun onPopupClosed(tileId: String, popup: WebView) {
        val tile = tileById(tileId)
        // Never destroy a WebView inside its own callback.
        popup.post {
            if (tile != null && popups[tileId] === popup) {
                closePopup(tile)
            } else {
                (popup.parent as? android.view.ViewGroup)?.removeView(popup)
                popup.destroy()
            }
        }
    }
}
