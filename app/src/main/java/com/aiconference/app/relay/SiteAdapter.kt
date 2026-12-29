package com.aiconference.app.relay

import com.aiconference.app.tiles.AiService

/**
 * One site's composer, send control, and assistant reply.
 *
 * The adapter does not scrape a private API. It drives the same page a person
 * uses: find the composer by role or label, type, press send, then read the
 * assistant message once it stops changing. Locators are the part that breaks
 * when a site redesigns.
 */
data class SiteAdapter(
    val service: AiService,
    val composers: List<String>,
    val sendButtons: List<String>,
    val assistantMessages: List<String>,
    /** Visible while the site is still writing. Empty means "use text stability only". */
    val busySignals: List<String>,
    val blocker: String,
)

object SiteAdapters {
    val chatgpt = SiteAdapter(
        service = AiService.CHATGPT,
        composers = listOf(
            "#prompt-textarea",
            "div[contenteditable='true']#prompt-textarea",
            "textarea[name='prompt-textarea']",
            "div[contenteditable='true'][data-placeholder]",
        ),
        sendButtons = listOf(
            "button[data-testid='send-button']",
            "button[aria-label='Send prompt']",
            "button[aria-label='Send message']",
        ),
        assistantMessages = listOf(
            "[data-message-author-role='assistant']",
            "[data-testid='conversation-turn'] [data-message-author-role='assistant']",
        ),
        busySignals = listOf(
            "button[aria-label='Stop generating']",
            "button[data-testid='stop-button']",
        ),
        blocker = "ChatGPT's composer id and send button change without notice. A login wall or a voice screen hides the text composer.",
    )

    val gemini = SiteAdapter(
        service = AiService.GEMINI,
        composers = listOf(
            "rich-textarea div[contenteditable='true']",
            "div.ql-editor[contenteditable='true']",
            "div[contenteditable='true'][aria-label]",
            "textarea",
        ),
        sendButtons = listOf(
            "button[aria-label='Send message']",
            "button.send-button",
            "button[aria-label='Send']",
        ),
        assistantMessages = listOf(
            "message-content",
            ".model-response-text",
            "model-response",
        ),
        busySignals = listOf(
            "button[aria-label='Stop response']",
            ".stop-icon",
        ),
        blocker = "Gemini's composer is a custom element. Gemini Live is not on this website, so the relay is text only.",
    )

    val grok = SiteAdapter(
        service = AiService.GROK,
        composers = listOf(
            "textarea[aria-label]",
            "div[contenteditable='true']",
            "textarea",
        ),
        sendButtons = listOf(
            "button[aria-label='Submit']",
            "button[type='submit']",
            "button[aria-label='Send']",
        ),
        assistantMessages = listOf(
            "[data-testid='message']",
            ".message-bubble",
            "article",
        ),
        busySignals = listOf(
            "button[aria-label='Stop']",
            "button[aria-label='Stop generating']",
        ),
        blocker = "Grok's page markup is not stable, and the adapter may pick up the wrong message block until the locators are checked on a signed-in phone.",
    )

    val claude = SiteAdapter(
        service = AiService.CLAUDE,
        composers = listOf(
            "div.ProseMirror[contenteditable='true']",
            "[data-testid='chat-input']",
            "div[contenteditable='true']",
        ),
        sendButtons = listOf(
            "button[aria-label='Send message']",
            "button[aria-label='Send Message']",
            "button[type='submit']",
        ),
        assistantMessages = listOf(
            "[data-testid='assistant-message']",
            ".font-claude-response",
            "[data-is-streaming]",
        ),
        busySignals = listOf(
            "button[aria-label='Stop response']",
            "[data-is-streaming='true']",
        ),
        blocker = "The adapter talks to whichever Claude model the signed-in chat already has. It does not switch the model to Claude 4, because that picker is not a stable control.",
    )

    val all: List<SiteAdapter> = listOf(chatgpt, gemini, grok, claude)

    fun forService(service: AiService): SiteAdapter =
        all.first { it.service == service }
}
