package com.aiconference.app.web

import android.os.Build
import android.webkit.WebSettings
import androidx.webkit.UserAgentMetadata
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature

/**
 * Presents the WebView as the Chrome it is built from.
 *
 * Google refuses a sign-in page whose identity contradicts itself. The
 * header, `navigator.userAgent`, and the client hints therefore all describe
 * the same browser, and nothing on the page is patched by script.
 */
object ChromeIdentity {

    private val chromeVersion = Regex("""Chrome/(\d[\d.]*)""")

    /** Version of the Chromium inside this WebView, or null if the UA has none. */
    fun chromeFullVersion(defaultUserAgent: String): String? =
        chromeVersion.find(defaultUserAgent)?.groupValues?.get(1)

    fun chromeMajor(defaultUserAgent: String): String? =
        chromeFullVersion(defaultUserAgent)?.substringBefore('.')

    /**
     * Chrome's own reduced User-Agent. The WebView default carries `; wv`,
     * `Version/4.0`, the device model, and a `Build/` token; Chrome sends
     * none of them.
     */
    fun userAgent(defaultUserAgent: String): String {
        val major = chromeMajor(defaultUserAgent) ?: return defaultUserAgent
        return "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/$major.0.0.0 Mobile Safari/537.36"
    }

    fun apply(settings: WebSettings, defaultUserAgent: String) {
        settings.userAgentString = userAgent(defaultUserAgent)

        if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
            runCatching {
                WebSettingsCompat.setRequestedWithHeaderOriginAllowList(settings, emptySet())
            }
        }

        val full = chromeFullVersion(defaultUserAgent) ?: return
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)) return
        fun brand(name: String, version: String) = UserAgentMetadata.BrandVersion.Builder()
            .setBrand(name)
            .setMajorVersion(version.substringBefore('.'))
            .setFullVersion(version)
            .build()
        runCatching {
            WebSettingsCompat.setUserAgentMetadata(
                settings,
                UserAgentMetadata.Builder()
                    .setBrandVersionList(
                        listOf(
                            brand("Google Chrome", full),
                            brand("Chromium", full),
                            brand("Not_A Brand", "24.0.0.0"),
                        )
                    )
                    .setFullVersion(full)
                    .setPlatform("Android")
                    .setPlatformVersion(platformVersion(Build.VERSION.RELEASE))
                    .setModel(Build.MODEL.orEmpty())
                    .setMobile(true)
                    .build(),
            )
        }
    }

    /** Chrome reports three parts, e.g. `14.0.0`. */
    fun platformVersion(release: String?): String {
        val parts = release.orEmpty().split('.').filter { it.isNotEmpty() && it.all(Char::isDigit) }
        if (parts.isEmpty()) return "14.0.0"
        return (parts + listOf("0", "0")).take(3).joinToString(".")
    }
}
