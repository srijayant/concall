package com.aiconference.app.relay

import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import com.aiconference.app.tiles.AiService
import org.json.JSONObject

/**
 * Types a message into each AI's WebView and waits until that
 * site's assistant reply stops changing. The tiles do the talking; this
 * class only drives them and reports the text back.
 */
class RelaySession(
    private val webViewFor: (AiService) -> WebView?,
    private val onReply: (service: AiService, text: String, failed: Boolean) -> Unit,
) {
    private val handler = Handler(Looper.getMainLooper())
    private var generation = 0

    /** Sends each AI its own text. In an ordinary round every text is the same. */
    fun send(texts: Map<AiService, String>) {
        generation += 1
        val mine = generation
        texts.forEach { (service, text) ->
            val adapter = SiteAdapters.forService(service)
            val webView = webViewFor(service)
            if (webView == null) {
                onReply(service, adapter.blocker, true)
                return@forEach
            }
            webView.evaluateJavascript(ComposerDriver.typeScript(adapter, text)) { raw ->
                if (mine != generation) return@evaluateJavascript
                val typed = parse(raw)
                if (typed == null || !typed.optBoolean("ok")) {
                    val error = typed?.optString("error").orEmpty().ifBlank { "composer not found" }
                    onReply(service, "$error. ${adapter.blocker}", true)
                } else {
                    pressSend(adapter, webView, typed.optString("before"), mine, triesLeft = SEND_TRIES)
                }
            }
        }
    }

    private fun pressSend(adapter: SiteAdapter, webView: WebView, before: String, mine: Int, triesLeft: Int) {
        handler.postDelayed({
            if (mine != generation) return@postDelayed
            webView.evaluateJavascript(ComposerDriver.pressScript(adapter, orEnter = triesLeft <= 1)) { raw ->
                if (mine != generation) return@evaluateJavascript
                if (parse(raw)?.optBoolean("ok") == true || triesLeft <= 1) {
                    waitForReply(adapter, webView, before, mine, startedAt = System.currentTimeMillis())
                } else {
                    pressSend(adapter, webView, before, mine, triesLeft - 1)
                }
            }
        }, SEND_DELAY_MS)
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
                    changed && !busy && same && stableFor >= STABLE_MS -> onReply(adapter.service, text, false)
                    now - startedAt >= TIMEOUT_MS -> {
                        if (changed && text.isNotBlank()) onReply(adapter.service, text, false)
                        else onReply(adapter.service, "No reply yet. ${adapter.blocker}", true)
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
        private const val SEND_DELAY_MS = 300L
        private const val SEND_TRIES = 6
        private const val POLL_MS = 500L
        private const val STABLE_MS = 1500L
        private const val TIMEOUT_MS = 45_000L
    }
}
