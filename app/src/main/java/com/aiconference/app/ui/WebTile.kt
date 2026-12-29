package com.aiconference.app.ui

import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.aiconference.app.tiles.Tile
import com.aiconference.app.tiles.TileManager
import com.aiconference.app.web.WebViewHost

/**
 * Hosts a pooled WebView, full screen or [covered] by another screen. The WebView is reparented in and
 * out (rather than recreated) so the AI session survives moving between
 * screens and round-trips through the pop-out window.
 *
 * A window the page opened itself (an account chooser) is drawn on top of
 * the page, with a control to close it.
 */
@Composable
fun WebTile(tile: Tile, manager: TileManager, modifier: Modifier = Modifier, covered: Boolean = false) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val container = remember(tile.id) {
        FrameLayout(context).apply {
            // A page behind another screen must not be read out or take focus.
            if (covered) {
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
            }
        }
    }
    val popupOpen = tile.popupOpen

    Box(modifier = modifier.fillMaxSize()) {
        AndroidView(
            factory = { container },
            modifier = Modifier.fillMaxSize(),
            update = {
                val webView = manager.webViewFor(tile)
                if (webView.parent !== container) {
                    WebViewHost.attach(webView, container, context)
                }
                val popup = if (popupOpen) manager.popupFor(tile) else null
                if (popup != null && popup.parent !== container) {
                    WebViewHost.attach(popup, container, context)
                }
            },
        )
        if (popupOpen && !covered) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xE6101014))
                    .clickable { manager.closePopup(tile) }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Close, null, tint = Color.White, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text("Close window", color = Color.White, style = MaterialTheme.typography.labelMedium)
            }
        }
    }

    DisposableEffect(tile.id) {
        onDispose {
            manager.peekWebView(tile)?.let { WebViewHost.detach(it, container, appContext) }
            manager.popupFor(tile)?.let { WebViewHost.detach(it, container, appContext) }
        }
    }
}
