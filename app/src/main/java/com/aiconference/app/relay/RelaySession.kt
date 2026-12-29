package com.aiconference.app.relay

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.webkit.WebView
import com.aiconference.app.tiles.AiService
import org.json.JSONObject
import org.json.JSONTokener

/** How one AI's part of a round ended. */
sealed interface RelayOutcome {
    data class Answered(val text: String) : RelayOutcome

    /** [reason] is for the person. [details] describes the page, for fixing a locator. */
    data class Failed(val reason: String, val details: String = "") : RelayOutcome
}

/**
 * Types a message into each AI's WebView, checks that it went, and waits until
 * that site's answer stops changing. The pages do the talking; this class only
 * drives them and reports the text back.
 */
class RelaySession(
    private val webViewFor: (AiService) -> WebView?,
    private val onDone: (service: AiService, outcome: RelayOutcome) -> Unit,
) {
    private val handler = Handler(Looper.getMainLooper())
    private var generation = 0
    private val underway = HashMap<AiService, Delivery>()

    /** Sends each AI its own text. */
    fun send(texts: Map<AiService, String>) {
        generation += 1
        val round = generation
        texts.forEach { (service, text) ->
            val webView = webViewFor(service)
            if (webView == null) {
                onDone(service, RelayOutcome.Failed("${service.label}’s page isn’t open."))
            } else {
                val delivery = Delivery(SiteAdapters.forService(service), webView, text, round)
                underway[service] = delivery
                delivery.start()
            }
        }
    }

    fun cancel() {
        generation += 1
        handler.removeCallbacksAndMessages(null)
    }

    /** Takes one AI out of the round and stops its page from writing. Nothing more is reported for it. */
    fun drop(service: AiService) {
        underway.remove(service)?.abandon()
    }

    private inner class Delivery(
        private val adapter: SiteAdapter,
        private val webView: WebView,
        private val text: String,
        private val round: Int,
    ) {
        private val name = adapter.service.label
        private val ways = ComposerDriver.waysFor(text)
        private var way = 0
        private var before = """{"n":0,"text":"","mine":0}"""
        private var pressed = false
        private var steps = 0
        private var live = true

        private fun current() = live && round == generation

        fun abandon() {
            live = false
            val stop = ComposerDriver.stopScript(adapter)
            webView.evaluateJavascript(stop, null)
            // The stop button can appear a moment after the message goes.
            handler.postDelayed({ if (adapter.service !in underway) webView.evaluateJavascript(stop, null) }, STOP_AGAIN_MS)
        }

        private var startedAt = 0L
        private var lastText = ""
        private var lastChangeAt = 0L
        private var sawBusy = false

        fun start() = run(ComposerDriver.beforeScript(adapter, text)) { result ->
            result?.let { before = it.toString() }
            type()
        }

        private fun type(): Unit = run(ComposerDriver.typeScript(adapter, text, ways[way])) { later(TYPE_MS) { press() } }

        private fun press() {
            steps += 1
            run(ComposerDriver.pressScript(adapter, text, orEnter = steps % 4 == 0)) { result ->
                val state = result?.optString("state").orEmpty()
                when {
                    state == "pressed" -> {
                        pressed = true
                        // Give the site time to take it before looking again.
                        later(PRESS_MS) { confirm() }
                    }
                    // It was there, send was pressed, and now it is gone.
                    pressed && state != "held" -> waitForAnswer()
                    steps >= (if (state == "none") MAX_STEPS_LOADING else MAX_STEPS) -> fail(
                        when (state) {
                            "none" -> "I couldn’t find where to type on $name’s page."
                            "empty" -> "$name’s page didn’t take the message."
                            else -> "I couldn’t press send on $name’s page."
                        },
                    )
                    state == "empty" && way < ways.lastIndex -> {
                        way += 1
                        type()
                    }
                    state == "empty" || state == "none" -> later(TYPE_MS) { type() }
                    else -> later(TYPE_MS) { press() }
                }
            }
        }

        /** Presses again only if the message is plainly still sitting in the box. */
        private fun confirm(): Unit = run(ComposerDriver.probeScript(adapter, text, before)) { result ->
            when {
                result?.optBoolean("sent") != false || result.optBoolean("busy") -> waitForAnswer()
                steps >= MAX_STEPS -> fail("I couldn’t press send on $name’s page.")
                else -> press()
            }
        }

        private fun waitForAnswer() {
            startedAt = SystemClock.elapsedRealtime()
            lastChangeAt = startedAt
            poll()
        }

        private fun poll(): Unit = later(POLL_MS) {
            run(ComposerDriver.probeScript(adapter, text, before)) { result ->
                val now = SystemClock.elapsedRealtime()
                val answer = if (result?.optBoolean("changed") == true) result.optString("text") else ""
                val busy = result?.optBoolean("busy") == true
                if (answer != lastText) {
                    lastText = answer
                    lastChangeAt = now
                }
                if (busy) sawBusy = true
                val quiet = now - lastChangeAt
                val settled = if (sawBusy) STABLE_MS else STABLE_UNSURE_MS
                val outOfTime = now - startedAt >= MAX_WAIT_MS || (!busy && quiet >= GIVE_UP_MS)
                when {
                    answer.isNotBlank() && !busy && quiet >= settled -> finish(RelayOutcome.Answered(answer))
                    outOfTime && answer.isNotBlank() -> finish(RelayOutcome.Answered(answer))
                    outOfTime -> fail("$name got the message, but I couldn’t read an answer.")
                    else -> poll()
                }
            }
        }

        private fun fail(reason: String) = run(ComposerDriver.describeScript(adapter)) { result ->
            finish(RelayOutcome.Failed(reason, "$name: $reason\n${result?.toString(1).orEmpty()}"))
        }

        private fun finish(outcome: RelayOutcome) {
            underway.remove(adapter.service)
            onDone(adapter.service, outcome)
        }

        private fun later(ms: Long, block: () -> Unit) {
            handler.postDelayed({ if (current()) block() }, ms)
        }

        private fun run(script: String, then: (JSONObject?) -> Unit) {
            webView.evaluateJavascript(script) { raw -> if (current()) then(parse(raw)) }
        }
    }

    /** evaluateJavascript wraps the string the script returns in quotes of its own. */
    private fun parse(raw: String?): JSONObject? = runCatching {
        JSONObject(JSONTokener(raw.orEmpty()).nextValue() as String)
    }.getOrNull()

    companion object {
        private const val TYPE_MS = 350L
        private const val PRESS_MS = 900L
        private const val STOP_AGAIN_MS = 1500L
        private const val MAX_STEPS = 12
        /** A page that has just been opened can take a while to show its text box. */
        private const val MAX_STEPS_LOADING = 30
        private const val POLL_MS = 500L
        private const val STABLE_MS = 1500L
        /** The page never showed that it was writing, so a pause could be a pause. */
        private const val STABLE_UNSURE_MS = 4000L
        /** Nothing new and no sign of writing for this long means there is nothing to wait for. */
        private const val GIVE_UP_MS = 45_000L
        private const val MAX_WAIT_MS = 300_000L
    }
}
