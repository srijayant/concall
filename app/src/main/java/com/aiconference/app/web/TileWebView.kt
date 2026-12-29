package com.aiconference.app.web

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.MutableContextWrapper
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Message
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.content.ContextCompat
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.aiconference.app.tiles.AiService
import com.aiconference.app.tiles.Tile

/**
 * Creates and configures the WebView backing one AI tile.
 *
 * Every tile uses the same cookie store, so one Google sign-in serves all of
 * them. Account pages (Google, Apple, Microsoft) load untouched: the tile's
 * script is only added on the service's own hosts, and a page that opens a
 * window of its own gets a real one, so an account chooser can hand its
 * result back to the page that opened it.
 */
object TileWebViewFactory {

    interface Host {
        /** The page is getting the microphone: the person pressed its mic button. */
        fun onMicRequested(tileId: String)

        /** Ask Android for the microphone, then call [done] whatever the answer. */
        fun requestMicPermission(done: () -> Unit)

        fun onPageReady(tileId: String)

        /** The full-screen sign-in reached the product. */
        fun onSignedIn(tileId: String)

        fun onPopupOpened(tileId: String, popup: WebView)
        fun onPopupPage(tileId: String, url: String)
        fun onPopupClosed(tileId: String, popup: WebView)
    }

    const val INIT_SCRIPT = """
        (function() {
          if (!window.__aiconfInit) {
          window.__aiconfInit = true;

          window.__aiconfStreams = [];
          window.__aiconfOutputOn = true;
          if (navigator.mediaDevices && navigator.mediaDevices.getUserMedia) {
            var orig = navigator.mediaDevices.getUserMedia.bind(navigator.mediaDevices);
            // Echo cancellation subtracts the speaker from the microphone.
            // That is right for a phone call, and it is why one AI cannot
            // hear another AI playing out loud. Ask for the room instead.
            function roomMic(c) {
              var next = {};
              if (c) { for (var k in c) next[k] = c[k]; }
              if (next.audio === undefined || next.audio === false) return next;
              var spec = next.audio === true ? {} : next.audio;
              var copy = {};
              for (var key in spec) copy[key] = spec[key];
              copy.echoCancellation = false;
              copy.noiseSuppression = false;
              next.audio = copy;
              return next;
            }
            navigator.mediaDevices.getUserMedia = function(c) {
              var requested = c;
              return orig(roomMic(c)).catch(function() { return orig(requested); }).then(function(s) {
                window.__aiconfStreams.push(s);
                s.getAudioTracks().forEach(function(t) {
                  if (t.applyConstraints) {
                    t.applyConstraints({ echoCancellation: false, noiseSuppression: false });
                  }
                });
                if (window.__aiconfMicOn === false) {
                  s.getAudioTracks().forEach(function(t) { t.enabled = false; });
                }
                return s;
              });
            };
          }
          window.__aiconfSetMic = function(on) {
            window.__aiconfMicOn = on;
            (window.__aiconfStreams || []).forEach(function(s) {
              s.getAudioTracks().forEach(function(t) { t.enabled = on; });
            });
          };
          function applyOutput(root) {
            var els = root.querySelectorAll ? root.querySelectorAll('audio,video') : [];
            for (var i = 0; i < els.length; i++) els[i].muted = !window.__aiconfOutputOn;
          }
          window.__aiconfSetOutput = function(on) {
            window.__aiconfOutputOn = on;
            applyOutput(document);
          };
          new MutationObserver(function() {
            if (!window.__aiconfOutputOn) applyOutput(document);
          }).observe(document.documentElement, { childList: true, subtree: true });

          document.addEventListener('click', function(e) {
            var a = e.target && e.target.closest ? e.target.closest('a') : null;
            if (a && a.target === '_blank') a.target = '_self';
          }, true);
          }

          // Playback level for turn-taking. A media element can be metered
          // with captureStream. Voice that plays only through Web Audio
          // never shows up here, and the turn then waits instead of guessing.
          window.__aiconfReadLevel = function() {
            var peak = 0;
            var els = document.querySelectorAll('audio,video');
            for (var i = 0; i < els.length; i++) {
              var el = els[i];
              try {
                if (!el.__aiconfMeter) {
                  var stream = el.captureStream ? el.captureStream() : (el.mozCaptureStream ? el.mozCaptureStream() : null);
                  if (!stream || !stream.getAudioTracks().length) continue;
                  var ctx = window.__aiconfMeterCtx || (window.__aiconfMeterCtx = new (window.AudioContext || window.webkitAudioContext)());
                  var src = ctx.createMediaStreamSource(stream);
                  var analyser = ctx.createAnalyser();
                  analyser.fftSize = 512;
                  src.connect(analyser);
                  el.__aiconfMeter = analyser;
                }
                var data = new Uint8Array(el.__aiconfMeter.fftSize);
                el.__aiconfMeter.getByteTimeDomainData(data);
                var sum = 0;
                for (var j = 0; j < data.length; j++) {
                  var v = (data[j] - 128) / 128;
                  sum += v * v;
                }
                var rms = Math.sqrt(sum / data.length);
                if (rms > peak) peak = rms;
              } catch (e) {}
            }
            return peak;
          };
        })();
    """

    private const val GOOGLE_COOKIE_URL = "https://accounts.google.com"

    /** Builds before 0.1.4 kept one WebView profile per service. Their data is unreachable now. */
    fun dropLegacyProfiles() {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) return
        runCatching {
            val store = ProfileStore.getInstance()
            val legacy = AiService.entries.map { "tile-${it.name}" }
            store.allProfileNames.filter { it in legacy }.forEach { name ->
                runCatching { store.deleteProfile(name) }
            }
        }
    }

    fun googleSignedIn(): Boolean = runCatching {
        LoginUrls.hasGoogleSession(CookieManager.getInstance().getCookie(GOOGLE_COOKIE_URL))
    }.getOrDefault(false)

    fun create(appContext: Context, tile: Tile, host: Host): WebView {
        val service = requireNotNull(tile.service) { "Only web tiles own a WebView" }
        val webView = newWebView(appContext, multipleWindows = true)

        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            runCatching {
                WebViewCompat.addDocumentStartJavaScript(webView, INIT_SCRIPT, scriptOrigins(service))
            }
        }

        webView.webViewClient = object : WebViewClient() {
            @Deprecated("Deprecated in Java")
            override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean =
                intercept(view, Uri.parse(url))

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (!request.isForMainFrame) return false
                return intercept(view, request.url)
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                applyLoginState(view, tile, url, settled = false, host = host)
            }

            override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                // Single-page apps finish a login without a page load.
                applyLoginState(view, tile, url, settled = true, host = host)
            }

            override fun onPageFinished(view: WebView, url: String?) {
                if (LoginUrls.isServicePage(service, url)) view.evaluateJavascript(INIT_SCRIPT, null)
                applyLoginState(view, tile, url, settled = true, host = host)
                host.onPageReady(tile.id)
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest) {
                val wantsMic = PermissionRequest.RESOURCE_AUDIO_CAPTURE in request.resources
                if (wantsMic && !holds(webView.context, Manifest.permission.RECORD_AUDIO)) {
                    host.requestMicPermission { answer(request) }
                } else {
                    answer(request)
                }
            }

            private fun answer(request: PermissionRequest) {
                val ctx = webView.context
                val granted = request.resources.filter { res ->
                    when (res) {
                        PermissionRequest.RESOURCE_VIDEO_CAPTURE -> holds(ctx, Manifest.permission.CAMERA)
                        PermissionRequest.RESOURCE_AUDIO_CAPTURE -> holds(ctx, Manifest.permission.RECORD_AUDIO)
                        else -> false
                    }
                }
                // Refusing the page here would make it report a blocked
                // microphone. The tile becomes the one being talked to
                // instead, and every other tile's tracks are switched off.
                if (PermissionRequest.RESOURCE_AUDIO_CAPTURE in granted) host.onMicRequested(tile.id)
                // The page may have gone away while Android was asking.
                runCatching {
                    if (granted.isEmpty()) request.deny() else request.grant(granted.toTypedArray())
                }
            }

            override fun onCreateWindow(
                view: WebView,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message,
            ): Boolean {
                val transport = resultMsg.obj as? WebView.WebViewTransport ?: return false
                val popup = createPopup(appContext, tile, host)
                transport.webView = popup
                resultMsg.sendToTarget()
                host.onPopupOpened(tile.id, popup)
                return true
            }
        }

        webView.setDownloadListener { _, _, _, _, _ -> }

        // A saved session redirects the login page straight into the app.
        webView.loadUrl(service.emailLoginUrl ?: service.url)
        return webView
    }

    /**
     * A window the page opened itself, usually an account chooser. It keeps
     * `window.opener`, which is how the chooser returns its answer.
     */
    private fun createPopup(appContext: Context, tile: Tile, host: Host): WebView {
        val popup = newWebView(appContext, multipleWindows = false)
        popup.webViewClient = object : WebViewClient() {
            @Deprecated("Deprecated in Java")
            override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean =
                intercept(view, Uri.parse(url))

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (!request.isForMainFrame) return false
                return intercept(view, request.url)
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                url?.let { host.onPopupPage(tile.id, it) }
            }

            override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                url?.let { host.onPopupPage(tile.id, it) }
            }
        }
        popup.webChromeClient = object : WebChromeClient() {
            override fun onCloseWindow(window: WebView) {
                host.onPopupClosed(tile.id, window)
            }
        }
        popup.setDownloadListener { _, _, _, _, _ -> }
        return popup
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun newWebView(appContext: Context, multipleWindows: Boolean): WebView {
        val webView = WebView(MutableContextWrapper(appContext))
        webView.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            setSupportMultipleWindows(multipleWindows)
            javaScriptCanOpenWindowsAutomatically = false
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = true
            displayZoomControls = false
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            webView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_YES
        }
        BrowserIdentity.apply(webView.settings, WebSettings.getDefaultUserAgent(appContext))
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)
        return webView
    }

    private fun holds(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    private fun scriptOrigins(service: AiService): Set<String> =
        service.appHosts.flatMap { listOf("https://$it", "https://*.$it") }.toSet()

    private fun applyLoginState(view: WebView, tile: Tile, url: String?, settled: Boolean, host: Host) {
        val service = tile.service
        if (service == null || url.isNullOrBlank() || url == "about:blank") return
        val google = googleSignedIn()
        // A refusal shown in the account window stays until that window closes.
        if (!tile.popupOpen) tile.loginRefused = LoginUrls.isRefused(url)
        tile.onLoginPage = LoginUrls.isLoginPage(service, url, google)
        if (tile.signingIn && tile.onLoginPage) tile.sawLoginDuringSignIn = true
        if (settled &&
            LoginUrls.shouldReturnToGrid(tile.signingIn, tile.sawLoginDuringSignIn, service, url, google)
        ) {
            // Detach the WebView only after this callback returns.
            view.post { host.onSignedIn(tile.id) }
        }
    }

    private fun intercept(view: WebView, uri: Uri): Boolean =
        when (uri.scheme?.lowercase()) {
            "http", "https", "about", "javascript", "blob", "data" -> false
            "intent" -> {
                rewriteIntent(uri.toString())?.let { view.loadUrl(it) }
                true
            }
            "android-app" -> {
                rewriteAndroidApp(uri)?.let { view.loadUrl(it) }
                true
            }
            else -> true
        }

    fun flushCookies() {
        runCatching { CookieManager.getInstance().flush() }
    }

    private fun rewriteIntent(url: String): String? = runCatching {
        val intent = Intent.parseUri(url, Intent.URI_INTENT_SCHEME)
        intent.getStringExtra("browser_fallback_url")
            ?: intent.getStringExtra("S.browser_fallback_url")
            ?: intent.data?.let { data ->
                when (data.scheme?.lowercase()) {
                    "http", "https" -> data.toString()
                    else -> data.buildUpon().scheme("https").build().toString()
                }
            }
    }.getOrNull()

    private fun rewriteAndroidApp(uri: Uri): String? {
        val segs = uri.pathSegments
        if (segs.size >= 2 && segs[0] in listOf("http", "https")) {
            return "${segs[0]}://${segs.drop(1).joinToString("/")}"
        }
        return null
    }

    fun setMicEnabled(webView: WebView, service: AiService, enabled: Boolean) {
        if (!LoginUrls.isServicePage(service, webView.url)) return
        webView.evaluateJavascript("window.__aiconfSetMic && window.__aiconfSetMic($enabled);", null)
    }

    fun setOutputEnabled(webView: WebView, service: AiService, enabled: Boolean) {
        if (!LoginUrls.isServicePage(service, webView.url)) return
        webView.evaluateJavascript("window.__aiconfSetOutput && window.__aiconfSetOutput($enabled);", null)
    }

    /** Best effort. Each site names its voice button differently, and some hide it. */
    fun startVoice(webView: WebView, service: AiService) {
        if (!LoginUrls.isServicePage(service, webView.url)) return
        webView.evaluateJavascript(
            """
            (function() {
              var nodes = document.querySelectorAll('button,[role="button"]');
              for (var i = 0; i < nodes.length; i++) {
                var label = ((nodes[i].getAttribute('aria-label') || '') + ' ' + (nodes[i].textContent || '')).toLowerCase();
                if (/voice|talk|live|dictat/.test(label) && !/stop|end|mute/.test(label)) {
                  nodes[i].click();
                  return true;
                }
              }
              return false;
            })();
            """.trimIndent(),
            null,
        )
    }

    fun readLevel(webView: WebView, service: AiService, done: (Float) -> Unit) {
        if (!LoginUrls.isServicePage(service, webView.url)) {
            done(0f)
            return
        }
        webView.evaluateJavascript("window.__aiconfReadLevel ? window.__aiconfReadLevel() : 0") { raw ->
            done(raw?.toFloatOrNull() ?: 0f)
        }
    }
}
