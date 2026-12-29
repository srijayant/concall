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
import com.aiconference.app.relay.RelayMessage
import com.aiconference.app.relay.RelaySession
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
    }

    val tiles = mutableStateListOf<Tile>()

    /** Global user mute. Applies to every tile. */
    var micOpen by mutableStateOf(true)
        private set

    var mode by mutableStateOf(ConferenceMode.GRID)
        private set

    val relayMessages = mutableStateListOf<RelayMessage>()
    var relayBusy by mutableStateOf(false)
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
    private val turns = TurnOrder()
    private val silence = SilenceGate()
    private val handler = Handler(Looper.getMainLooper())
    private var nextMessageId = 1L
    private var pendingReplies = 0
    private val relay = RelaySession(
        webViewFor = { service -> tileFor(service)?.let { webViewFor(it) } },
        onReply = { service, text -> finishRelayReply(service, text) },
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
                else if (silence.heardSpeech) turnStatus = "${service.label} is speaking"
            }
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

    fun removeTile(tile: Tile) {
        tiles.remove(tile)
        closePopup(tile)
        webViews.remove(tile.id)?.let { wv ->
            (wv.parent as? android.view.ViewGroup)?.removeView(wv)
            wv.destroy()
        }
    }

    fun tileById(id: String): Tile? = tiles.firstOrNull { it.id == id }

    /** Get or lazily create the WebView backing a web tile. */
    fun webViewFor(tile: Tile): WebView =
        webViews.getOrPut(tile.id) { TileWebViewFactory.create(appContext, tile, this) }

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
        mode = next
        if (next == ConferenceMode.TEXT) ensureRelayTiles()
        if (next == ConferenceMode.TURNS) beginTurn() else stopTurns()
        applyMicState()
        applyOutputState()
    }

    fun sendRelay(text: String) {
        if (relayBusy || text.isBlank()) return
        ensureRelayTiles()
        relayBusy = true
        relayMessages.add(RelayMessage(nextMessageId++, null, text))
        SiteAdapters.all.forEach { adapter ->
            relayMessages.add(RelayMessage(nextMessageId++, adapter.service, "", pending = true))
        }
        pendingReplies = SiteAdapters.all.size
        relay.send(text)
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

    private fun tileFor(service: AiService): Tile? =
        tiles.firstOrNull { it.kind == TileKind.WEB && it.service == service }

    private fun finishRelayReply(service: AiService, text: String) {
        val index = relayMessages.indexOfLast { it.from == service && it.pending }
        if (index >= 0) {
            relayMessages[index] = relayMessages[index].copy(text = text, pending = false)
        } else {
            relayMessages.add(RelayMessage(nextMessageId++, service, text))
        }
        pendingReplies -= 1
        if (pendingReplies <= 0) relayBusy = false
    }

    private fun beginTurn() {
        silence.reset()
        val service = turns.current()
        turnStatus = "Waiting for ${service.label}"
        turnRevision += 1
        applyMicState()
        applyOutputState()
        tileFor(service)?.let { tile ->
            webViews[tile.id]?.let { TileWebViewFactory.startVoice(it, service) }
        }
        handler.removeCallbacks(pollTurns)
        handler.post(pollTurns)
    }

    private fun advanceTurn() {
        turns.advance()
        beginTurn()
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
        ConferenceMode.GRID -> true
        ConferenceMode.TEXT -> false
        ConferenceMode.TURNS -> service == turns.current()
    }

    private fun outputAllowed(service: AiService): Boolean = when (mode) {
        ConferenceMode.GRID -> true
        ConferenceMode.TEXT -> false
        ConferenceMode.TURNS -> service == turns.current()
    }

    // ---- TileWebViewFactory.Host ----

    override fun onMicRequested(tileId: String) {
        val tile = tileById(tileId) ?: return
        // Pressing the page's mic button means this tile should hear.
        if (tile.micMuted) setTileMicMuted(tile, false)
    }

    override fun requestMicPermission(done: () -> Unit) {
        micPermissionRequester?.invoke(done) ?: done()
    }

    override fun onPageReady(tileId: String) {
        val tile = tileById(tileId) ?: return
        val service = tile.service ?: return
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
