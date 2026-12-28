package com.aiconference.app.web

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ChromeIdentityTest {

    private val webViewUa =
        "Mozilla/5.0 (Linux; Android 14; CPH2581 Build/UKQ1.230924.001; wv) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Version/4.0 Chrome/131.0.6778.135 Mobile Safari/537.36"

    @Test
    fun userAgentIsChromesReducedForm() {
        assertEquals(
            "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/131.0.0.0 Mobile Safari/537.36",
            ChromeIdentity.userAgent(webViewUa),
        )
    }

    @Test
    fun nothingThatMarksAWebViewSurvives() {
        val ua = ChromeIdentity.userAgent(webViewUa)
        assertFalse(ua.contains("wv"))
        assertFalse(ua.contains("Version/"))
        assertFalse(ua.contains("Build/"))
        assertFalse(ua.contains("CPH2581"))
    }

    @Test
    fun versionsComeFromTheWebViewItself() {
        assertEquals("131", ChromeIdentity.chromeMajor(webViewUa))
        assertEquals("131.0.6778.135", ChromeIdentity.chromeFullVersion(webViewUa))
    }

    @Test
    fun aUserAgentWithoutChromeIsLeftAlone() {
        assertEquals("SomethingElse/1.0", ChromeIdentity.userAgent("SomethingElse/1.0"))
    }

    @Test
    fun platformVersionHasThreeParts() {
        assertEquals("14.0.0", ChromeIdentity.platformVersion("14"))
        assertEquals("8.1.0", ChromeIdentity.platformVersion("8.1"))
        assertEquals("14.0.0", ChromeIdentity.platformVersion(null))
        assertEquals("14.0.0", ChromeIdentity.platformVersion("Baklava"))
    }
}
