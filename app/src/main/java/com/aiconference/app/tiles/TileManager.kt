package com.aiconference.app.tiles

import android.content.Context
import android.webkit.WebView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.aiconference.app.popout.PopOutActivity
import com.aiconference.app.web.LoginUrls
import com.aiconference.app.web.TileWebViewFactory
import java.util.UUID

/**
 * App-scoped state for the conference: the list of tiles, the WebView pool
 * (so sessions survive recomposition / pop-out moves), sign-in, and mic
 * arbitration.
 *
 * Mic policy: at most ONE web tile holds a live microphone at a time
 * ("talking to"). Everything plays audio out through the shared app session,
 * so all participants are heard; the single-mic rule prevents four voice
 * modes from capturing each other's speech through the speaker. Pressing a
 * page's own mic button makes that tile the live one.
 */
class TileManager(private val appContext: Context) : TileWebViewFactory.Host {

    companion object {
        const val MAX_TILES = 6
    }

    val tiles = mutableStateListOf<Tile>()

    /** Tile currently allowed to capture mic audio, or null = nobody. */
    var activeMicTileId by mutableStateOf<String?>(null)
        private set

    /** Global user mute (push-to-talk off). Applies on top of the active tile. */
    var micOpen by mutableStateOf(true)
        private set

    /** Set by the activity on screen. Asks Android for the microphone, then calls back. */
    var micPermissionRequester: ((done: () -> Unit) -> Unit)? = null

    private val webViews = HashMap<String, WebView>()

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
        if (activeMicTileId == tile.id) activeMicTileId = null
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

    /** Select which tile the user is talking to (null = mute everyone's mic). */
    fun setActiveMicTile(tileId: String?) {
        activeMicTileId = tileId
        applyMicState()
    }

    fun setUserMicOpen(open: Boolean) {
        micOpen = open
        applyMicState()
    }

    fun setOutputMuted(tile: Tile, muted: Boolean) {
        tile.outputMuted = muted
        val service = tile.service ?: return
        webViews[tile.id]?.let { TileWebViewFactory.setOutputEnabled(it, service, !muted) }
    }

    private fun applyMicState() {
        tiles.filter { it.kind == TileKind.WEB }.forEach { tile ->
            val service = tile.service ?: return@forEach
            val enabled = micOpen && tile.id == activeMicTileId
            webViews[tile.id]?.let { TileWebViewFactory.setMicEnabled(it, service, enabled) }
        }
    }

    // ---- TileWebViewFactory.Host ----

    override fun onMicRequested(tileId: String) {
        if (activeMicTileId != tileId) setActiveMicTile(tileId)
    }

    override fun requestMicPermission(done: () -> Unit) {
        micPermissionRequester?.invoke(done) ?: done()
    }

    override fun onPageReady(tileId: String) {
        val tile = tileById(tileId) ?: return
        val service = tile.service ?: return
        val wv = webViews[tileId] ?: return
        // Re-assert per-tile state after navigation resets the page's JS world.
        TileWebViewFactory.setMicEnabled(wv, service, micOpen && tileId == activeMicTileId)
        TileWebViewFactory.setOutputEnabled(wv, service, !tile.outputMuted)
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
