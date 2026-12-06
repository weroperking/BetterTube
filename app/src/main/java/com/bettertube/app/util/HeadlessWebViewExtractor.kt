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
import java.util.Collections
import java.util.LinkedHashSet
import java.util.Locale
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
 * Off-screen Chromium WebView extractor used when raw OkHttp / Python yt-dlp clients are
 * rejected by TLS fingerprinting (HTTP 403 on pin.it/Pinterest/Cloudflare) or require real JS
 * hydration & session cookies (modern Facebook Relay/React pages).
 */
object HeadlessWebViewExtractor {

    private const val DEFAULT_TIMEOUT_MS = 9500L
    private const val HYDRATION_DELAY_MS = 850L
    private const val RETRY_HYDRATION_DELAY_MS = 950L
    private const val MAX_HTML_LENGTH = 650_000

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

    suspend fun loadAndCapture(
        url: String,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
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
                )
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun captureInsideWebView(
        appContext: android.content.Context,
        mainLooper: Looper,
        targetUrl: String,
    ): WebViewCapturedPage? =
        suspendCancellableCoroutine { cont ->
            val handler = Handler(mainLooper)
            val interceptedVideos = Collections.synchronizedSet(LinkedHashSet<String>())
            val interceptedImages = Collections.synchronizedSet(LinkedHashSet<String>())
            var currentUrl = targetUrl
            var settled = false
            var pendingCapture: Runnable? = null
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
                    loadsImagesAutomatically = true
                    mediaPlaybackRequiresUserGesture = false
                    allowFileAccess = false
                    allowContentAccess = false
                    mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                    // Strip "; wv" marker so Cloudflare/Pinterest/Facebook see standard Chrome Mobile
                    userAgentString = sanitizeWebViewUserAgent(userAgentString)
                }
            }
            val effectiveUserAgent =
                runCatching { webView.settings.userAgentString }.getOrNull().orEmpty()

            fun evaluateAndComplete(fallbackUrl: String) {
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
                        val hasMedia =
                            vidIntercepted.isNotEmpty() ||
                                imgIntercepted.isNotEmpty() ||
                                (snapshot?.videos?.isNotEmpty() == true) ||
                                (snapshot?.images?.isNotEmpty() == true) ||
                                (snapshot?.html?.contains("__PWS_DATA__", ignoreCase = true) == true)

                        if (!hasMedia && !retryUsed) {
                            retryUsed = true
                            val retryTask = Runnable { evaluateAndComplete(resolvedUrl) }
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
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)
                        if (settled) return
                        if (!url.isNullOrBlank()) {
                            currentUrl = url
                        }
                        pendingCapture?.let { handler.removeCallbacks(it) }
                        val task = Runnable { evaluateAndComplete(currentUrl) }
                        pendingCapture = task
                        val delay =
                            if (synchronized(interceptedVideos) { interceptedVideos.isNotEmpty() }) {
                                350L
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
                        if (!reqUrl.isNullOrBlank() && reqUrl.startsWith("http", ignoreCase = true)) {
                            if (request?.isForMainFrame == true) {
                                currentUrl = reqUrl
                            } else if (isLikelyMediaVideoUrl(reqUrl)) {
                                interceptedVideos.add(reqUrl)
                            } else if (isLikelySocialImageUrl(reqUrl)) {
                                interceptedImages.add(reqUrl)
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

    private val jsonParser = Json { ignoreUnknownKeys = true; isLenient = true }

    @Serializable
    internal data class CapturedDomSnapshot(
        val finalUrl: String = "",
        val title: String = "",
        val videos: List<String> = emptyList(),
        val images: List<String> = emptyList(),
        val html: String = "",
    )

    internal fun sanitizeWebViewUserAgent(rawUa: String?): String {
        val ua = rawUa?.trim().orEmpty()
        if (ua.isEmpty()) {
            return "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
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
