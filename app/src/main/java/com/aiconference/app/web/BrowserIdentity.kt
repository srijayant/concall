package com.aiconference.app.web

import android.webkit.WebSettings
import androidx.webkit.UserAgentMetadata
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature

/**
 * Presents the WebView as the Chromium it is built from, the way
 * WebView-based browsers do.
 *
 * The User-Agent is the reduced string every Chromium sends. The client
 * hints keep the WebView's own values and only lose the "Android WebView"
 * brand. They do not claim to be Google Chrome: an earlier build did, and
 * Google refused its sign-in page. Nothing on the page is patched by script.
 */
object BrowserIdentity {

    private val chromeVersion = Regex("""Chrome/(\d[\d.]*)""")

    /** Version of the Chromium inside this WebView, or null if the UA has none. */
    fun chromeFullVersion(defaultUserAgent: String): String? =
        chromeVersion.find(defaultUserAgent)?.groupValues?.get(1)

    fun chromeMajor(defaultUserAgent: String): String? =
        chromeFullVersion(defaultUserAgent)?.substringBefore('.')

    /**
     * Chromium's reduced User-Agent. The WebView default carries `; wv`,
     * `Version/4.0`, the device model, and a `Build/` token; a browser sends
     * none of them.
     */
    fun userAgent(defaultUserAgent: String): String {
        val major = chromeMajor(defaultUserAgent) ?: return defaultUserAgent
        return "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/$major.0.0.0 Mobile Safari/537.36"
    }

    /** The one client-hint brand that marks an embedded WebView. */
    fun isWebViewBrand(brand: String?): Boolean =
        brand.orEmpty().contains("WebView", ignoreCase = true)

    fun apply(settings: WebSettings, defaultUserAgent: String) {
        // Read the hints while the User-Agent is still the default: they are
        // only populated for it.
        val ownHints = if (WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)) {
            runCatching { WebSettingsCompat.getUserAgentMetadata(settings) }.getOrNull()
        } else {
            null
        }

        settings.userAgentString = userAgent(defaultUserAgent)

        if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
            runCatching {
                WebSettingsCompat.setRequestedWithHeaderOriginAllowList(settings, emptySet())
            }
        }

        if (ownHints == null) return
        val brands = ownHints.brandVersionList.filterNot { isWebViewBrand(it.brand) }
        if (brands.isEmpty()) return
        runCatching {
            WebSettingsCompat.setUserAgentMetadata(
                settings,
                UserAgentMetadata.Builder(ownHints).setBrandVersionList(brands).build(),
            )
        }
    }
}
