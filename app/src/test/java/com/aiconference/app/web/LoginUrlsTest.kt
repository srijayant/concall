package com.aiconference.app.web

import com.aiconference.app.tiles.AiService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LoginUrlsTest {

    @Test
    fun hostAndPathIgnoreQueryAndWww() {
        assertEquals("chatgpt.com", LoginUrls.hostOf("https://www.chatgpt.com/auth/login?next=/"))
        assertEquals("/auth/login", LoginUrls.pathOf("https://www.chatgpt.com/auth/login?next=/"))
        assertEquals("/", LoginUrls.pathOf("https://chatgpt.com"))
    }

    @Test
    fun googleSignInPagesAreAllowedToLoad() {
        assertFalse(LoginUrls.isRefused("https://accounts.google.com/o/oauth2/v2/auth?client_id=x"))
        assertFalse(LoginUrls.isRefused("https://accounts.google.com/v3/signin/identifier?continue=x"))
        assertFalse(LoginUrls.isRefused("https://accounts.google.com/ServiceLogin"))
        assertFalse(LoginUrls.isRefused("https://appleid.apple.com/auth/authorize"))
        assertFalse(LoginUrls.isRefused("https://gemini.google.com/app"))
        assertFalse(LoginUrls.isRefused("https://claude.ai/login"))
    }

    @Test
    fun onlyGooglesOwnRefusalCountsAsRefused() {
        assertTrue(LoginUrls.isRefused("https://accounts.google.com/v3/signin/rejected?rrk=46"))
        assertTrue(LoginUrls.isRefused("https://accounts.google.com/signin/rejected"))
        assertTrue(LoginUrls.isRefused("https://accounts.google.com/signin/oauth/error?authError=abc"))
        assertTrue(LoginUrls.isRefused("https://chatgpt.com/auth/login?error=disallowed_useragent"))
        assertFalse(LoginUrls.isRefused("https://example.com/v3/signin/rejected"))
    }

    @Test
    fun googleAccountHostsIncludeCountryDomainsOnly() {
        assertTrue(LoginUrls.isGoogleSignIn("https://accounts.google.com/ServiceLogin"))
        assertTrue(LoginUrls.isGoogleSignIn("https://accounts.google.co.in/accounts/SetSID"))
        assertTrue(LoginUrls.isGoogleSignIn("https://accounts.google.de/accounts/SetSID"))
        assertTrue(LoginUrls.isGoogleSignIn("https://accounts.youtube.com/accounts/SetSID"))
        assertFalse(LoginUrls.isGoogleSignIn("https://accounts.google.com.evil.example/login"))
        assertFalse(LoginUrls.isGoogleSignIn("https://accounts.google.evil.example/login"))
        assertFalse(LoginUrls.isGoogleSignIn("https://gemini.google.com/app"))
    }

    @Test
    fun accountProviderPagesAreALoginWallForEveryService() {
        AiService.entries.forEach { service ->
            assertTrue(LoginUrls.isLoginPage(service, "https://accounts.google.com/o/oauth2/v2/auth"))
            assertTrue(LoginUrls.isLoginPage(service, "https://appleid.apple.com/auth/authorize"))
            assertFalse(LoginUrls.isSignedInApp(service, "https://accounts.google.com/o/oauth2/v2/auth"))
        }
        assertTrue(LoginUrls.isLoginPage(AiService.GROK, "https://x.com/i/oauth2/authorize?client_id=x"))
    }

    @Test
    fun geminiIsALoginWallUntilGoogleIsSignedIn() {
        val app = "https://gemini.google.com/app"
        assertTrue(LoginUrls.isLoginPage(AiService.GEMINI, app, googleSignedIn = false))
        assertFalse(LoginUrls.isSignedInApp(AiService.GEMINI, app, googleSignedIn = false))
        assertFalse(LoginUrls.shouldReturnToGrid(true, true, AiService.GEMINI, app, googleSignedIn = false))

        assertFalse(LoginUrls.isLoginPage(AiService.GEMINI, app, googleSignedIn = true))
        assertTrue(LoginUrls.shouldReturnToGrid(true, true, AiService.GEMINI, app, googleSignedIn = true))
        assertTrue(LoginUrls.isLoginPage(AiService.GEMINI, AiService.GEMINI.signInUrl))
    }

    @Test
    fun googleSessionIsReadFromTheCookieHeader() {
        assertTrue(LoginUrls.hasGoogleSession("NID=1; SID=abc; HSID=def"))
        assertTrue(LoginUrls.hasGoogleSession("__Secure-1PSID=abc"))
        assertFalse(LoginUrls.hasGoogleSession("NID=1; __Host-GAPS=1:abc"))
        assertFalse(LoginUrls.hasGoogleSession("SID="))
        assertFalse(LoginUrls.hasGoogleSession("NOTSID=abc"))
        assertFalse(LoginUrls.hasGoogleSession(""))
        assertFalse(LoginUrls.hasGoogleSession(null))
    }

    @Test
    fun tileScriptRunsOnlyOnTheServicesOwnHosts() {
        assertTrue(LoginUrls.isServicePage(AiService.CHATGPT, "https://chatgpt.com/c/abc"))
        assertTrue(LoginUrls.isServicePage(AiService.GEMINI, "https://gemini.google.com/app"))
        assertFalse(LoginUrls.isServicePage(AiService.GEMINI, "https://accounts.google.com/ServiceLogin"))
        assertFalse(LoginUrls.isServicePage(AiService.CHATGPT, "https://auth.openai.com/log-in"))
        assertFalse(LoginUrls.isServicePage(AiService.CLAUDE, "https://notclaude.ai/new"))
        assertFalse(LoginUrls.isServicePage(AiService.CLAUDE, null))
    }

    @Test
    fun emailLoginPagesStayInTheSignInScreen() {
        assertTrue(LoginUrls.isLoginPage(AiService.CHATGPT, "https://chatgpt.com/auth/login"))
        assertTrue(LoginUrls.isLoginPage(AiService.CHATGPT, "https://auth.openai.com/log-in"))
        assertTrue(LoginUrls.isLoginPage(AiService.CLAUDE, "https://claude.ai/login"))
        assertTrue(LoginUrls.isLoginPage(AiService.GROK, "https://accounts.x.ai/sign-in?redirect=grok-com"))
        assertFalse(LoginUrls.isLoginPage(AiService.CHATGPT, "https://chatgpt.com/"))
        assertFalse(LoginUrls.isLoginPage(AiService.CLAUDE, "https://claude.ai/new"))
    }

    @Test
    fun signedInAppIsTheProductNotTheLoginWall() {
        assertTrue(LoginUrls.isSignedInApp(AiService.CHATGPT, "https://chatgpt.com/"))
        assertTrue(LoginUrls.isSignedInApp(AiService.CHATGPT, "https://chatgpt.com/c/abc"))
        assertFalse(LoginUrls.isSignedInApp(AiService.CHATGPT, "https://chatgpt.com/auth/login"))
        assertTrue(LoginUrls.isSignedInApp(AiService.CLAUDE, "https://claude.ai/new"))
        assertFalse(LoginUrls.isSignedInApp(AiService.CLAUDE, "https://claude.ai/"))
        assertTrue(LoginUrls.isSignedInApp(AiService.GROK, "https://grok.com/"))
        assertFalse(LoginUrls.isSignedInApp(AiService.GROK, "https://accounts.x.ai/sign-in"))
        assertTrue(LoginUrls.isSignedInApp(AiService.GEMINI, "https://gemini.google.com/app"))
    }

    @Test
    fun returnToGridOnlyAfterLoginWasActuallySeen() {
        assertFalse(
            LoginUrls.shouldReturnToGrid(true, false, AiService.CHATGPT, "https://chatgpt.com/")
        )
        assertTrue(
            LoginUrls.shouldReturnToGrid(true, true, AiService.CHATGPT, "https://chatgpt.com/")
        )
        assertFalse(
            LoginUrls.shouldReturnToGrid(true, true, AiService.CHATGPT, "https://chatgpt.com/auth/login")
        )
    }

    @Test
    fun pastedLinkMustBeHttpsOnThatService() {
        assertTrue(
            LoginUrls.pasteAllowed(
                AiService.CLAUDE,
                "Sign in: https://claude.ai/magic-link/abc).",
            )
        )
        assertEquals(
            "https://claude.ai/magic-link/abc",
            LoginUrls.extractHttpsUrl("Sign in: https://claude.ai/magic-link/abc)."),
        )
        assertFalse(LoginUrls.pasteAllowed(AiService.CLAUDE, "http://claude.ai/magic-link/abc"))
        assertFalse(LoginUrls.pasteAllowed(AiService.CLAUDE, "https://notclaude.ai/login"))
        assertFalse(LoginUrls.pasteAllowed(AiService.CHATGPT, "https://evil.com/chatgpt.com/auth"))
        assertTrue(LoginUrls.pasteAllowed(AiService.CHATGPT, "https://auth.openai.com/u/click?t=1"))
    }
}
