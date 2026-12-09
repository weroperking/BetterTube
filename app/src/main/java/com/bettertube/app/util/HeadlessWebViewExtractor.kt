package com.bettertube.app.util

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.bettertube.app.App
import java.io.ByteArrayInputStream
import java.util.Collections
import java.util.LinkedHashSet
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

data class WebViewCapturedPage(
    val finalUrl: String,
    val html: String,
    val title: String,
    val interceptedVideos: List<String>,
    val interceptedImages: List<String>,
    val domVideos: List<String>,
    val domImages: List<String>,
    val cookieHeader: String,
    val userAgent: String,
)

/**
 * Turbocharged off-screen Chromium WebView extractor.
 *
 * Cuts capture latency from 3-9s down to ~200-600ms via:
 * 1) Background Chromium WebView pre-warming.
 * 2) Network-level blocking of ads, trackers, webfonts, analytics, and bloat subresources.
 * 3) Early short-circuit triggers the moment a playable stream (.m3u8/.mp4/CDN) is intercepted.
 */
object HeadlessWebViewExtractor {

    private const val DEFAULT_TIMEOUT_MS = 6000L
    private const val HYDRATION_DELAY_MS = 220L
    private const val FAST_VIDEO_SHORT_CIRCUIT_DELAY_MS = 120L
    private const val EARLY_PROBE_DELAY_MS = 380L
    private const val RETRY_HYDRATION_DELAY_MS = 450L
    private const val MAX_HTML_LENGTH = 650_000

    private val warmedUp = AtomicBoolean(false)

    private val BLOCKED_AD_AND_TRACKER_HOSTS =
        setOf(
            "doubleclick.net",
            "googlesyndication.com",
            "googletagmanager.com",
            "google-analytics.com",
            "adservice.google.com",
            "pagead2.googlesyndication.com",
            "scorecardresearch.com",
            "quantserve.com",
            "taboola.com",
            "outbrain.com",
            "criteo.com",
            "pubmatic.com",
            "rubiconproject.com",
            "openx.net",
            "adnxs.com",
            "amazon-adsystem.com",
            "sentry.io",
            "browser.sentry-cdn.com",
            "datadoghq.com",
            "hotjar.com",
            "segment.io",
            "cdn.segment.com",
            "mixpanel.com",
            "amplitude.com",
            "branch.io",
            "appsflyer.com",
            "newrelic.com",
            "clarity.ms",
            "mc.yandex.ru",
            "an.yandex.ru",
        )

    private val BLOCKED_STATIC_EXTENSIONS =
        setOf(".woff", ".woff2", ".ttf", ".otf", ".eot", ".ico", ".map")

    private val CAPTURE_DOM_JS =
        """
        (function() {
          try {
            var videos = [];
            var pushVid = function(u) {
              if (u && typeof u === 'string' && u.indexOf('http') === 0 && videos.indexOf(u) === -1) {
                videos.push(u);
              }
            };
            var vids = document.querySelectorAll('video, video source');
            for (var i = 0; i < vids.length; i++) {
              pushVid(vids[i].currentSrc || vids[i].src || vids[i].getAttribute('src'));
            }
            var ogVid = document.querySelector('meta[property="og:video"], meta[property="og:video:secure_url"], meta[property="og:video:url"]');
            if (ogVid) pushVid(ogVid.getAttribute('content'));

            var images = [];
            var pushImg = function(u) {
              if (u && typeof u === 'string' && u.indexOf('http') === 0 && images.indexOf(u) === -1) {
                images.push(u);
              }
            };
            var ogImg = document.querySelector('meta[property="og:image"], meta[name="twitter:image"]');
            if (ogImg) pushImg(ogImg.getAttribute('content'));
            var imgs = document.querySelectorAll('img');
            for (var j = 0; j < imgs.length && images.length < 40; j++) {
              var im = imgs[j];
              var src = im.currentSrc || im.src || im.getAttribute('src') || '';
              var w = im.naturalWidth || 0;
              var h = im.naturalHeight || 0;
              if (w >= 140 || h >= 140 || src.indexOf('pinimg.com') !== -1 || src.indexOf('scontent') !== -1 || src.indexOf('cdninstagram') !== -1) {
                pushImg(src);
              }
            }

            var ogTitle = document.querySelector('meta[property="og:title"]');
            var title = (ogTitle && ogTitle.getAttribute('content')) || document.title || '';
            var html = document.documentElement ? document.documentElement.outerHTML : '';
            if (html.length > $MAX_HTML_LENGTH) {
              html = html.slice(0, $MAX_HTML_LENGTH);
            }
            return JSON.stringify({
              finalUrl: window.location.href || '',
              title: title,
              videos: videos,
              images: images,
              html: html
            });
          } catch (e) {
            return JSON.stringify({ finalUrl: window.location.href || '', title: '', videos: [], images: [], html: '' });
          }
        })();
        """.trimIndent()

    /**
     * Pre-initializes Chromium WebView once on idle main thread so first capture skips cold startup.
     */
    fun warmUp() {
        if (!warmedUp.compareAndSet(false, true)) return
        val mainLooper = runCatching { Looper.getMainLooper() }.getOrNull() ?: return
        val appContext = runCatching { App.context.applicationContext }.getOrNull() ?: return
        Handler(mainLooper).post {
            runCatching {
                CookieManager.getInstance().setAcceptCookie(true)
                val wv = WebView(appContext)
                wv.settings.javaScriptEnabled = true
                wv.loadData("", "text/html", "utf-8")
                wv.destroy()
            }
        }
    }

    suspend fun loadAndCapture(
        url: String,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
        videoOnly: Boolean = false,
    ): WebViewCapturedPage? {
        val cleanUrl = url.trim()
        if (!cleanUrl.startsWith("http://", ignoreCase = true) &&
            !cleanUrl.startsWith("https://", ignoreCase = true)
        ) {
            return null
        }
        val mainLooper = runCatching { Looper.getMainLooper() }.getOrNull() ?: return null
        val appContext = runCatching { App.context.applicationContext }.getOrNull() ?: return null

        return withTimeoutOrNull(timeoutMs) {
            withContext(Dispatchers.Main.immediate) {
                captureInsideWebView(
                    appContext = appContext,
                    mainLooper = mainLooper,
                    targetUrl = cleanUrl,
                    videoOnly = videoOnly,
                )
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun captureInsideWebView(
        appContext: android.content.Context,
        mainLooper: Looper,
        targetUrl: String,
        videoOnly: Boolean,
    ): WebViewCapturedPage? =
        suspendCancellableCoroutine { cont ->
            val handler = Handler(mainLooper)
            val interceptedVideos = Collections.synchronizedSet(LinkedHashSet<String>())
            val interceptedImages = Collections.synchronizedSet(LinkedHashSet<String>())
            var currentUrl = targetUrl
            var settled = false
            var pendingCapture: Runnable? = null
            var earlyProbeTask: Runnable? = null
            var retryUsed = false

            val webView =
                runCatching {
                    WebView(appContext)
                }.getOrNull()

            if (webView == null) {
                if (cont.isActive) cont.resume(null)
                return@suspendCancellableCoroutine
            }

            fun cleanup() {
                pendingCapture?.let { handler.removeCallbacks(it) }
                pendingCapture = null
                earlyProbeTask?.let { handler.removeCallbacks(it) }
                earlyProbeTask = null
                runCatching {
                    webView.stopLoading()
                    webView.webChromeClient = null
                    webView.destroy()
                }
            }

            fun finishWith(result: WebViewCapturedPage?) {
                if (settled) return
                settled = true
                cleanup()
                if (cont.isActive) cont.resume(result)
            }

            cont.invokeOnCancellation {
                handler.post {
                    settled = true
                    cleanup()
                }
            }

            runCatching {
                CookieManager.getInstance().setAcceptCookie(true)
                CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)
                webView.settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    databaseEnabled = false
                    @Suppress("DEPRECATION")
                    setGeolocationEnabled(false)
                    loadsImagesAutomatically = !videoOnly
                    blockNetworkImage = videoOnly
                    mediaPlaybackRequiresUserGesture = false
                    allowFileAccess = false
                    allowContentAccess = false
                    cacheMode = WebSettings.LOAD_DEFAULT
                    mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                    // Strip "; wv" marker so Cloudflare/Pinterest/Facebook/Kick see standard Chrome Mobile
                    userAgentString = sanitizeWebViewUserAgent(userAgentString)
                }
            }
            val effectiveUserAgent =
                runCatching { webView.settings.userAgentString }.getOrNull().orEmpty()

            fun evaluateAndComplete(fallbackUrl: String, allowRetry: Boolean = true) {
                if (settled) return
                runCatching {
                    webView.evaluateJavascript(CAPTURE_DOM_JS) { raw ->
                        if (settled) return@evaluateJavascript
                        val snapshot = parseCapturedDomJson(raw)
                        val resolvedUrl =
                            snapshot?.finalUrl?.takeIf { it.startsWith("http") }
                                ?: fallbackUrl.ifBlank { currentUrl }
                        val vidIntercepted = synchronized(interceptedVideos) { interceptedVideos.toList() }
                        val imgIntercepted = synchronized(interceptedImages) { interceptedImages.toList() }
                        val hasVideo = vidIntercepted.isNotEmpty() || (snapshot?.videos?.isNotEmpty() == true)
                        val hasMedia =
                            hasVideo ||
                                (!videoOnly && (imgIntercepted.isNotEmpty() || (snapshot?.images?.isNotEmpty() == true))) ||
                                (snapshot?.html?.contains("__PWS_DATA__", ignoreCase = true) == true)

                        if (!hasMedia && allowRetry && !retryUsed) {
                            retryUsed = true
                            val retryTask = Runnable { evaluateAndComplete(resolvedUrl, allowRetry = false) }
                            pendingCapture = retryTask
                            handler.postDelayed(retryTask, RETRY_HYDRATION_DELAY_MS)
                            return@evaluateJavascript
                        }

                        val cookieHeader =
                            runCatching { CookieManager.getInstance().getCookie(resolvedUrl) }
                                .getOrNull()
                                .orEmpty()

                        finishWith(
                            WebViewCapturedPage(
                                finalUrl = resolvedUrl,
                                html = snapshot?.html.orEmpty(),
                                title = snapshot?.title.orEmpty(),
                                interceptedVideos = vidIntercepted,
                                interceptedImages = imgIntercepted,
                                domVideos = snapshot?.videos.orEmpty(),
                                domImages = snapshot?.images.orEmpty(),
                                cookieHeader = cookieHeader,
                                userAgent = effectiveUserAgent,
                            )
                        )
                    }
                }.onFailure {
                    finishWith(null)
                }
            }

            fun scheduleFastShortCircuit() {
                if (settled) return
                handler.post {
                    if (settled) return@post
                    pendingCapture?.let { handler.removeCallbacks(it) }
                    earlyProbeTask?.let { handler.removeCallbacks(it) }
                    val fastTask = Runnable { evaluateAndComplete(currentUrl, allowRetry = false) }
                    pendingCapture = fastTask
                    handler.postDelayed(fastTask, FAST_VIDEO_SHORT_CIRCUIT_DELAY_MS)
                }
            }

            webView.webViewClient =
                object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?,
                    ): Boolean {
                        val scheme = request?.url?.scheme?.lowercase(Locale.US).orEmpty()
                        return scheme != "http" && scheme != "https"
                    }

                    override fun onPageStarted(
                        view: WebView?,
                        url: String?,
                        favicon: android.graphics.Bitmap?,
                    ) {
                        super.onPageStarted(view, url, favicon)
                        if (!url.isNullOrBlank()) {
                            currentUrl = url
                        }
                        pendingCapture?.let { handler.removeCallbacks(it) }
                        pendingCapture = null
                        earlyProbeTask?.let { handler.removeCallbacks(it) }
                        // Fast early probe so slow ad/widget subresources never stall media extraction
                        val probe =
                            Runnable {
                                if (!settled) {
                                    val hasFastVideo =
                                        synchronized(interceptedVideos) { interceptedVideos.isNotEmpty() }
                                    if (hasFastVideo) {
                                        evaluateAndComplete(currentUrl, allowRetry = false)
                                    }
                                }
                            }
                        earlyProbeTask = probe
                        handler.postDelayed(probe, EARLY_PROBE_DELAY_MS)
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)
                        if (settled) return
                        if (!url.isNullOrBlank()) {
                            currentUrl = url
                        }
                        pendingCapture?.let { handler.removeCallbacks(it) }
                        val task = Runnable { evaluateAndComplete(currentUrl, allowRetry = true) }
                        pendingCapture = task
                        val delay =
                            if (synchronized(interceptedVideos) { interceptedVideos.isNotEmpty() }) {
                                FAST_VIDEO_SHORT_CIRCUIT_DELAY_MS
                            } else {
                                HYDRATION_DELAY_MS
                            }
                        handler.postDelayed(task, delay)
                    }

                    override fun shouldInterceptRequest(
                        view: WebView?,
                        request: WebResourceRequest?,
                    ): WebResourceResponse? {
                        val reqUrl = request?.url?.toString()
                        val isMainFrame = request?.isForMainFrame == true
                        if (!reqUrl.isNullOrBlank() && reqUrl.startsWith("http", ignoreCase = true)) {
                            if (isMainFrame) {
                                currentUrl = reqUrl
                            } else {
                                if (isLikelyMediaVideoUrl(reqUrl)) {
                                    val added = interceptedVideos.add(reqUrl)
                                    if (added) {
                                        scheduleFastShortCircuit()
                                    }
                                    return super.shouldInterceptRequest(view, request)
                                }
                                if (!videoOnly && isLikelySocialImageUrl(reqUrl)) {
                                    interceptedImages.add(reqUrl)
                                    return super.shouldInterceptRequest(view, request)
                                }
                                if (shouldBlockNonMediaSubresource(reqUrl, isMainFrame = false, videoOnly = videoOnly)) {
                                    return emptyBlockedResponse()
                                }
                            }
                        }
                        return super.shouldInterceptRequest(view, request)
                    }
                }

            runCatching {
                webView.loadUrl(targetUrl)
            }.onFailure {
                finishWith(null)
            }
        }

    private fun emptyBlockedResponse(): WebResourceResponse =
        WebResourceResponse(
            "text/plain",
            "utf-8",
            ByteArrayInputStream(ByteArray(0)),
        )

    private val jsonParser = Json { ignoreUnknownKeys = true; isLenient = true }

    @Serializable
    internal data class CapturedDomSnapshot(
        val finalUrl: String = "",
        val title: String = "",
        val videos: List<String> = emptyList(),
        val images: List<String> = emptyList(),
        val html: String = "",
    )

    internal fun shouldBlockNonMediaSubresource(
        url: String,
        isMainFrame: Boolean,
        videoOnly: Boolean = false,
    ): Boolean {
        if (isMainFrame) return false
        val lower = url.lowercase(Locale.US)
        if (!lower.startsWith("http")) return false
        val pathOnly = lower.substringBefore('?').substringBefore('#')

        // Never block genuine video/stream manifests or chunks
        if (isLikelyMediaVideoUrl(url)) return false

        val host =
            lower.substringAfter("://").substringBefore('/').substringBefore(':').lowercase(Locale.US)
        if (BLOCKED_AD_AND_TRACKER_HOSTS.any { blocked ->
                host == blocked || host.endsWith(".$blocked")
            }
        ) {
            return true
        }
        if (BLOCKED_STATIC_EXTENSIONS.any { ext -> pathOnly.endsWith(ext) }) {
            return true
        }
        if (videoOnly && (pathOnly.endsWith(".css") || pathOnly.endsWith(".svg"))) {
            return true
        }
        if (lower.contains("/pixel?") ||
            lower.contains("/beacon") ||
            lower.contains("/telemetry") ||
            lower.contains("/collect?")
        ) {
            return true
        }
        return false
    }

    internal fun sanitizeWebViewUserAgent(rawUa: String?): String {
        val ua = rawUa?.trim().orEmpty()
        if (ua.isEmpty()) {
            return "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/132.0.0.0 Mobile Safari/537.36"
        }
        return ua.replace("; wv)", ")").replace("; wv;", ";")
    }

    internal fun isLikelyMediaVideoUrl(url: String): Boolean {
        val lower = url.lowercase(Locale.US)
        if (!lower.startsWith("http")) return false
        if (lower.contains("bytestart=") ||
            lower.endsWith(".ts") ||
            lower.endsWith(".m4s") ||
            lower.endsWith(".vtt") ||
            lower.contains("favicon")
        ) {
            return false
        }
        val pathOnly = lower.substringBefore('?')
        return pathOnly.endsWith(".mp4") ||
            pathOnly.endsWith(".m3u8") ||
            pathOnly.endsWith(".webm") ||
            lower.contains("usher.ttvnw.net/") ||
            lower.contains("ttvnw.net/") && lower.contains(".m3u8") ||
            lower.contains("vimeocdn.com/") && (lower.contains(".mp4") || lower.contains(".m3u8")) ||
            lower.contains("castr.io/") && lower.contains(".m3u8") ||
            lower.contains("castr.com/") && lower.contains(".m3u8") ||
            lower.contains("stream.castr") ||
            lower.contains("live-video.net/") ||
            lower.contains("bilivideo.com/") ||
            lower.contains("bilivideo.cn/") ||
            lower.contains("vkuservideo.net/") ||
            lower.contains("mycdn.me/") && lower.contains(".mp4") ||
            lower.contains("rumble.com/") && (lower.contains(".mp4") || lower.contains(".m3u8")) ||
            lower.contains("rmbl.ws/") ||
            lower.contains("streamable.com/") && lower.contains(".mp4") ||
            lower.contains("pscp.tv/") && lower.contains(".m3u8") ||
            lower.contains("va.media.tumblr.com/") ||
            lower.contains("v.redd.it/") ||
            lower.contains("v.pinimg.com/videos/") ||
            lower.contains("v1.pinimg.com/videos/") ||
            (lower.contains("fbcdn.net") && (lower.contains(".mp4") || lower.contains("/video"))) ||
            (lower.contains("cdninstagram.com") && lower.contains(".mp4"))
    }

    internal fun isLikelySocialImageUrl(url: String): Boolean {
        val lower = url.lowercase(Locale.US)
        if (!lower.startsWith("http")) return false
        if (lower.contains("rsrc.php") ||
            lower.contains("emoji.php") ||
            lower.contains("/images/icons/") ||
            lower.contains("avatar") ||
            lower.contains("snoovatar") ||
            lower.contains("award") ||
            lower.contains("styles.redditmedia.com") ||
            lower.contains("s32x32") ||
            lower.contains("p32x32") ||
            lower.contains("s40x40") ||
            lower.contains("p40x40") ||
            lower.contains("s50x50") ||
            lower.contains("p50x50") ||
            lower.contains("s60x60") ||
            lower.contains("t39.30808-1") ||
            lower.contains("/75x75") ||
            lower.contains("/60x60") ||
            lower.contains("/30x30")
        ) {
            return false
        }
        if (lower.contains("i.redd.it/") || lower.contains("preview.redd.it/")) {
            return !lower.contains("format=pjpg&auto=webp&s=") || lower.contains("width=")
        }
        if (lower.contains("i.pinimg.com/")) {
            return lower.contains("/originals/") ||
                lower.contains("/1200x/") ||
                lower.contains("/736x/") ||
                lower.contains("/564x/")
        }
        if (lower.contains("scontent") && (lower.contains("fbcdn.net") || lower.contains("cdninstagram.com"))) {
            return lower.contains(".jpg") ||
                lower.contains(".jpeg") ||
                lower.contains(".png") ||
                lower.contains(".webp")
        }
        return false
    }

    internal fun parseCapturedDomJson(rawJsResult: String?): CapturedDomSnapshot? {
        val trimmed = rawJsResult?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed == "null") return null
        return runCatching {
            val jsonStr =
                if (trimmed.startsWith("\"")) {
                    jsonParser.decodeFromString<String>(trimmed)
                } else {
                    trimmed
                }
            val decoded = jsonParser.decodeFromString<CapturedDomSnapshot>(jsonStr)
            decoded.copy(
                videos = decoded.videos.filter { it.startsWith("http") },
                images = decoded.images.filter { it.startsWith("http") },
            )
        }.getOrNull()
    }
}
