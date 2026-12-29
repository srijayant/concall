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
    val userMessages: List<String>,
    /** Visible while the site is still writing. Empty means "use text stability only". */
    val busySignals: List<String>,
    /** Parts inside a message that are the page's own, such as headings and thinking steps. */
    val notTheAnswer: List<String> = emptyList(),
    /** What is likely to be in the way, for whoever is fixing the locators. */
    val blocker: String,
)

object SiteAdapters {
    val chatgpt = SiteAdapter(
        service = AiService.CHATGPT,
        composers = listOf(
            // The phone page has its own plain text box. The desktop editor is #prompt-textarea.
            "textarea[data-mobile-composer-prompt]",
            "div#prompt-textarea[contenteditable='true']",
            "[data-composer-markdown][contenteditable='true']",
            "#prompt-textarea",
        ),
        sendButtons = listOf(
            "button[data-composer-submit]",
            "button[data-testid='send-button']",
            "button[aria-label='Send prompt']",
            "button[aria-label='Send message']",
        ),
        assistantMessages = listOf(
            // Several versions of the page are in use at once. Never match [data-conversation-role]:
            // it sits on a hidden heading that only says "ChatGPT said:".
            "[data-turn-response='answer'] [data-response-body]",
            "[data-chatgpt-selection-message-id]",
            "[data-message-role='assistant'] [data-assistant-markdown-root]",
            "[data-message-author-role='assistant']",
            "[data-markdown-text-style='assistant-message']:not([data-markdown-text-tone='tertiary'])",
        ),
        userMessages = listOf(
            "[data-user-message-bubble]",
            "[data-message-role='user']",
            "[data-message-author-role='user']",
        ),
        busySignals = listOf(
            "button[data-stop-generating]",
            "button[data-testid='stop-button']",
            "button[data-testid='composer-stop-button']",
            "button[aria-label='Stop generating']",
        ),
        notTheAnswer = listOf(
            "[data-message-attribution]",
            "[data-conversation-role]",
            "[data-markdown-text-tone='tertiary']",
            ".turn-action-controls",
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
        userMessages = listOf("user-query"),
        busySignals = listOf(
            "button[aria-label='Stop response']",
            ".stop-icon",
        ),
        blocker = "Gemini's composer is a custom element. Gemini Live is not on this website, so the relay is text only.",
    )

    val grok = SiteAdapter(
        service = AiService.GROK,
        composers = listOf(
            "[data-testid='chat-input'] [contenteditable='true']",
            "div.ProseMirror[contenteditable='true']",
            "textarea[aria-label]",
            "div[contenteditable='true']",
            "textarea",
        ),
        sendButtons = listOf(
            "button[data-testid='chat-submit']",
            "button[aria-label='Submit']",
            "button[type='submit']",
            "button[aria-label='Send']",
        ),
        assistantMessages = listOf(
            "[data-testid='assistant-message'] [data-response-markdown]",
            "[data-testid='assistant-message']",
            ".response-content-markdown",
        ),
        userMessages = listOf("[data-testid='user-message']"),
        busySignals = listOf(
            "button[data-testid='composer-stop']",
            "button[aria-label='Stop model response']",
        ),
        notTheAnswer = listOf(
            "[data-no-copy]",
            "[data-testid='conversation-trace-slot']",
            "[data-testid='response-footer-actions']",
            "[data-testid='conversation-response-sources']",
        ),
        blocker = "Grok keeps only the messages near the visible part of the chat in the page, so the driver scrolls to the end before it reads. A Cloudflare check can also cover the page.",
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
            "[data-is-streaming]",
            ".font-claude-response",
            "[data-testid='assistant-message']",
        ),
        userMessages = listOf("[data-testid='user-message']"),
        busySignals = listOf(
            "button[aria-label='Stop response']",
            "[data-is-streaming='true']",
        ),
        // The line that says what Claude is thinking about is not its answer.
        notTheAnswer = listOf(
            "[data-cds='TurnStatus']",
            "[data-testid='message-actions']",
        ),
        blocker = "The adapter talks to whichever Claude model the signed-in chat already has. It does not switch the model to Claude 4, because that picker is not a stable control.",
    )

    val all: List<SiteAdapter> = listOf(chatgpt, gemini, grok, claude)

    fun forService(service: AiService): SiteAdapter =
        all.first { it.service == service }
}
