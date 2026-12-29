package com.aiconference.app.web

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserIdentityTest {

    private val webViewUa =
        "Mozilla/5.0 (Linux; Android 14; CPH2581 Build/UKQ1.230924.001; wv) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Version/4.0 Chrome/131.0.6778.135 Mobile Safari/537.36"

    @Test
    fun userAgentIsChromiumsReducedForm() {
        assertEquals(
            "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/131.0.0.0 Mobile Safari/537.36",
            BrowserIdentity.userAgent(webViewUa),
        )
    }

    @Test
    fun nothingThatMarksAWebViewSurvives() {
        val ua = BrowserIdentity.userAgent(webViewUa)
        assertFalse(ua.contains("wv"))
        assertFalse(ua.contains("Version/"))
        assertFalse(ua.contains("Build/"))
        assertFalse(ua.contains("CPH2581"))
    }

    @Test
    fun versionsComeFromTheWebViewItself() {
        assertEquals("131", BrowserIdentity.chromeMajor(webViewUa))
        assertEquals("131.0.6778.135", BrowserIdentity.chromeFullVersion(webViewUa))
    }

    @Test
    fun aUserAgentWithoutChromeIsLeftAlone() {
        assertEquals("SomethingElse/1.0", BrowserIdentity.userAgent("SomethingElse/1.0"))
    }

    @Test
    fun onlyTheWebViewBrandIsDroppedFromTheClientHints() {
        assertTrue(BrowserIdentity.isWebViewBrand("Android WebView"))
        assertFalse(BrowserIdentity.isWebViewBrand("Chromium"))
        assertFalse(BrowserIdentity.isWebViewBrand("Not_A Brand"))
        assertFalse(BrowserIdentity.isWebViewBrand(null))
    }
}
