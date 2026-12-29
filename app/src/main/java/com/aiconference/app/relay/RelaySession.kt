package com.aiconference.app.relay

import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import com.aiconference.app.tiles.AiService
import org.json.JSONObject

/**
 * Sends one typed message to each adapter's WebView and waits until that
 * site's assistant reply stops changing. The tiles do the talking; this
 * class only drives them and reports the text back.
 */
class RelaySession(
    private val webViewFor: (AiService) -> WebView?,
    private val onReply: (AiService, String) -> Unit,
) {
    private val handler = Handler(Looper.getMainLooper())
    private var generation = 0

    fun send(text: String) {
        generation += 1
        val mine = generation
        SiteAdapters.all.forEach { adapter ->
            val webView = webViewFor(adapter.service)
            if (webView == null) {
                onReply(adapter.service, adapter.blocker)
                return@forEach
            }
            webView.evaluateJavascript(ComposerDriver.sendScript(adapter, text)) { raw ->
                if (mine != generation) return@evaluateJavascript
                val sent = parse(raw)
                if (sent == null || !sent.optBoolean("ok")) {
                    val error = sent?.optString("error").orEmpty().ifBlank { "composer not found" }
                    onReply(adapter.service, "$error. ${adapter.blocker}")
                } else {
                    waitForReply(adapter, webView, sent.optString("before"), mine, startedAt = System.currentTimeMillis())
                }
            }
        }
    }

    fun cancel() {
        generation += 1
        handler.removeCallbacksAndMessages(null)
    }

    private fun waitForReply(
        adapter: SiteAdapter,
        webView: WebView,
        before: String,
        mine: Int,
        startedAt: Long,
        lastText: String = "",
        stableSince: Long = 0L,
    ) {
        handler.postDelayed({
            if (mine != generation) return@postDelayed
            webView.evaluateJavascript(ComposerDriver.probeScript(adapter, before)) { raw ->
                if (mine != generation) return@evaluateJavascript
                val probe = parse(raw)
                val text = probe?.optString("text").orEmpty()
                val busy = probe?.optBoolean("busy") == true
                val changed = probe?.optBoolean("changed") == true
                val now = System.currentTimeMillis()
                val same = changed && text.isNotBlank() && text == lastText
                val stableFor = if (same) now - stableSince else 0L
                when {
                    changed && !busy && same && stableFor >= STABLE_MS -> onReply(adapter.service, text)
                    now - startedAt >= TIMEOUT_MS -> {
                        val fallback = text.takeIf { changed && it.isNotBlank() }
                            ?: "No reply yet. ${adapter.blocker}"
                        onReply(adapter.service, fallback)
                    }
                    else -> waitForReply(
                        adapter,
                        webView,
                        before,
                        mine,
                        startedAt,
                        lastText = if (changed) text else lastText,
                        stableSince = if (same) stableSince else now,
                    )
                }
            }
        }, POLL_MS)
    }

    private fun parse(raw: String?): JSONObject? {
        val text = JsStrings.unquoteEvaluateResult(raw)
        if (text.isBlank()) return null
        return runCatching { JSONObject(text) }.getOrNull()
    }

    companion object {
        private const val POLL_MS = 500L
        private const val STABLE_MS = 1500L
        private const val TIMEOUT_MS = 45_000L
    }
}
