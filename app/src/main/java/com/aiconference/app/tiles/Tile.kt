package com.aiconference.app.tiles

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class TileKind { WEB, CAMERA }

/**
 * One participant in the conference grid. Web tiles own a WebView held in
 * [TileManager]'s pool so the session survives recomposition, reordering,
 * and moving between the grid and the pop-out window.
 */
class Tile(
    val id: String,
    val kind: TileKind,
    val service: AiService?,
) {
    /** Tile's media elements are muted via injected JS. */
    var outputMuted by mutableStateOf(false)

    /** This tile is not listening. The other tiles still can. */
    var micMuted by mutableStateOf(false)

    /** Tile currently lives in a separate pop-out window, grid shows a chip. */
    var poppedOut by mutableStateOf(false)

    /** Camera tile only: which lens the self-view uses. */
    var frontCamera by mutableStateOf(true)

    /** Google turned the sign-in down. The tile offers email, Chrome, or the app instead. */
    var loginRefused by mutableStateOf(false)

    /** Current page is a login wall: the service's own, or an account provider's. */
    var onLoginPage by mutableStateOf(false)

    /** The first page has finished loading, so [onLoginPage] can be trusted. */
    var checked by mutableStateOf(false)

    /** Full-screen sign-in is open for this tile. */
    var signingIn by mutableStateOf(false)

    /** Sign-in screen has shown a login wall, so a later app page means success. */
    var sawLoginDuringSignIn by mutableStateOf(false)

    /** The person backed out of this tile's sign-in, so it is not opened for them again. */
    var signInDismissed by mutableStateOf(false)

    /** The page opened a window of its own (an account chooser), drawn over the tile. */
    var popupOpen by mutableStateOf(false)

    val label: String get() = service?.label ?: "You"
}
