package com.aiconference.app.tiles

import androidx.compose.ui.graphics.Color

/**
 * The AI participants. No API keys are used anywhere: each service is loaded
 * as its web app inside a WebView, or (optionally) its native Android app is
 * launched in a separate flexible/freeform window.
 */
enum class AiService(
    val label: String,
    val url: String,
    val accent: Color,
    /** Known native app package names, in order of preference. */
    val nativePackages: List<String>,
    /**
     * The page the sign-in screen opens. It carries the service's own
     * "Continue with Google" button; Gemini goes to Google directly.
     */
    val signInUrl: String,
    /**
     * Email login page, the fallback when Google refuses the sign-in.
     * Null for Gemini, which only accepts a Google account.
     */
    val emailLoginUrl: String?,
    /** Hosts of the product itself. The tile's mic and mute script runs only there. */
    val appHosts: Set<String>,
    /** Hosts a pasted magic-link or email link is allowed to open in the tile. */
    val signInLinkHosts: Set<String>,
) {
    CHATGPT(
        label = "ChatGPT",
        url = "https://chatgpt.com/",
        accent = Color(0xFF74AA9C),
        nativePackages = listOf("com.openai.chatgpt"),
        signInUrl = "https://chatgpt.com/auth/login",
        emailLoginUrl = "https://chatgpt.com/auth/login",
        appHosts = setOf("chatgpt.com"),
        signInLinkHosts = setOf("chatgpt.com", "openai.com"),
    ),
    GEMINI(
        label = "Gemini",
        url = "https://gemini.google.com/app",
        accent = Color(0xFF4F8EF7),
        nativePackages = listOf("com.google.android.apps.bard"),
        signInUrl = "https://accounts.google.com/ServiceLogin?continue=https%3A%2F%2Fgemini.google.com%2Fapp",
        emailLoginUrl = null,
        appHosts = setOf("gemini.google.com"),
        signInLinkHosts = setOf("gemini.google.com"),
    ),
    CLAUDE(
        label = "Claude",
        url = "https://claude.ai/new",
        accent = Color(0xFFD97757),
        nativePackages = listOf("com.anthropic.claude"),
        signInUrl = "https://claude.ai/login",
        emailLoginUrl = "https://claude.ai/login",
        appHosts = setOf("claude.ai"),
        signInLinkHosts = setOf("claude.ai", "anthropic.com"),
    ),
    GROK(
        label = "Grok",
        url = "https://grok.com/",
        accent = Color(0xFFBBBBBB),
        nativePackages = listOf("ai.x.grok"),
        signInUrl = "https://accounts.x.ai/sign-in?redirect=grok-com",
        emailLoginUrl = "https://accounts.x.ai/sign-in?redirect=grok-com",
        appHosts = setOf("grok.com"),
        signInLinkHosts = setOf("grok.com", "x.ai", "x.com"),
    ),
}
