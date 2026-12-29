package com.aiconference.app.web

import com.aiconference.app.tiles.AiService

/**
 * Decides which pages are a sign-in wall, which ones mean the account is in,
 * when Google has refused the sign-in, and which pasted links are safe to
 * open inside a tile.
 *
 * Every tile shares one cookie store, so a Google account signed in on one
 * tile is already signed in on the others.
 */
object LoginUrls {

    private val httpsUrl = Regex("""https://\S+""")
    private val googleAccountsHost = Regex("""accounts\.google\.(com|[a-z]{2,3}|com?\.[a-z]{2})""")
    private val googleSessionCookies = setOf("SID", "__Secure-1PSID", "__Secure-3PSID")

    fun hostOf(url: String): String? {
        val rest = url.substringAfter("://", missingDelimiterValue = "")
        if (rest.isEmpty()) return null
        val authority = rest.substringBefore('/').substringBefore('?').substringBefore('#')
        if (authority.isEmpty()) return null
        val hostPort = if (authority.contains('@')) authority.substringAfterLast('@') else authority
        return hostPort.substringBefore(':').removePrefix("www.").lowercase().takeIf { it.isNotEmpty() }
    }

    fun pathOf(url: String): String {
        val rest = url.substringAfter("://", missingDelimiterValue = "")
        val raw = rest.substringAfter('/', missingDelimiterValue = "")
        val path = raw.substringBefore('?').substringBefore('#')
        return if (path.isEmpty()) "/" else "/$path"
    }

    /** Google's own account pages, including the country domains it hops through. */
    fun isGoogleSignIn(url: String): Boolean {
        val host = hostOf(url) ?: return false
        return host == "accounts.youtube.com" || googleAccountsHost.matches(host)
    }

    /** An account provider's page: Google, Apple, or Microsoft. No script of ours runs there. */
    fun isIdentityProvider(url: String): Boolean {
        if (isGoogleSignIn(url)) return true
        val host = hostOf(url) ?: return false
        return host == "appleid.apple.com" ||
            host == "login.microsoftonline.com" ||
            host == "login.live.com"
    }

    /** Google turned this sign-in down. The screen then offers email, Chrome, or the app. */
    fun isRefused(url: String): Boolean {
        if (url.isBlank()) return false
        if (url.contains("disallowed_useragent", ignoreCase = true)) return true
        if (!isGoogleSignIn(url)) return false
        val path = pathOf(url)
        return path.contains("/signin/rejected") || path.startsWith("/signin/oauth/error")
    }

    /** True when a `Cookie` header for accounts.google.com carries a signed-in session. */
    fun hasGoogleSession(cookieHeader: String?): Boolean {
        if (cookieHeader.isNullOrBlank()) return false
        return cookieHeader.split(';').any { pair ->
            val name = pair.substringBefore('=').trim()
            val value = pair.substringAfter('=', missingDelimiterValue = "").trim()
            name in googleSessionCookies && value.isNotEmpty()
        }
    }

    /** The service's own product pages, where the tile's mic and mute script may run. */
    fun isServicePage(service: AiService, url: String?): Boolean {
        val host = url?.let { hostOf(it) } ?: return false
        return service.appHosts.any { host == it || host.endsWith(".$it") }
    }

    /**
     * Gemini has no login page of its own and opens signed out, so it counts
     * as a login wall until a Google session exists.
     */
    fun isLoginPage(service: AiService, url: String, googleSignedIn: Boolean = true): Boolean {
        if (isIdentityProvider(url)) return true
        val host = hostOf(url) ?: return false
        val path = pathOf(url)
        return when (service) {
            AiService.CHATGPT ->
                host == "auth.openai.com" ||
                    host == "auth0.openai.com" ||
                    ((host == "chatgpt.com" || host == "chat.openai.com") && path.startsWith("/auth"))
            AiService.CLAUDE ->
                host == "claude.ai" && (path.startsWith("/login") || path.startsWith("/magic"))
            AiService.GROK ->
                host == "accounts.x.ai" ||
                    (host == "grok.com" && (path.startsWith("/sign-in") || path.startsWith("/login"))) ||
                    ((host == "x.com" || host == "twitter.com") && path.startsWith("/i/"))
            AiService.GEMINI -> !googleSignedIn && host == "gemini.google.com"
        }
    }

    /** The product itself, after the login wall. Bare marketing homepages stay out. */
    fun isSignedInApp(service: AiService, url: String, googleSignedIn: Boolean = true): Boolean {
        if (url.isBlank() || isRefused(url) || isLoginPage(service, url, googleSignedIn)) return false
        val host = hostOf(url) ?: return false
        val path = pathOf(url)
        return when (service) {
            AiService.CHATGPT ->
                (host == "chatgpt.com" || host == "chat.openai.com") &&
                    (path == "/" || path.startsWith("/c/") || path.startsWith("/g/") || path.startsWith("/a/"))
            AiService.CLAUDE ->
                host == "claude.ai" && (
                    path.startsWith("/new") ||
                        path.startsWith("/chat") ||
                        path.startsWith("/recents") ||
                        path.startsWith("/project")
                    )
            AiService.GROK -> host == "grok.com" && path == "/"
            AiService.GEMINI -> host == "gemini.google.com" && !path.startsWith("/signin")
        }
    }

    fun shouldReturnToGrid(
        signingIn: Boolean,
        sawLogin: Boolean,
        service: AiService,
        url: String,
        googleSignedIn: Boolean = true,
    ): Boolean = signingIn && sawLogin && isSignedInApp(service, url, googleSignedIn)

    /** Pull the first https link out of a copied email, dropping trailing punctuation. */
    fun extractHttpsUrl(text: String): String? {
        val raw = httpsUrl.find(text.trim())?.value ?: return null
        return raw.trimEnd('.', ',', ';', ')', ']', '>', '"', '\'')
    }

    fun pasteAllowed(service: AiService, text: String): Boolean {
        val url = extractHttpsUrl(text) ?: return false
        val host = hostOf(url) ?: return false
        return service.signInLinkHosts.any { host == it || host.endsWith(".$it") }
    }
}
