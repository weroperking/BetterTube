package com.bettertube.app.ui.page.browser

import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request

class MediaSnifferEngine(
    private val scope: CoroutineScope,
) {
    private val _detectedItems = MutableStateFlow<List<SniffedMediaItem>>(emptyList())
    val detectedItems = _detectedItems.asStateFlow()

    private val _drmDetectedOnPage = MutableStateFlow(false)
    val drmDetectedOnPage = _drmDetectedOnPage.asStateFlow()

    private val _pulseTrigger = MutableStateFlow(0)
    val pulseTrigger = _pulseTrigger.asStateFlow()

    @Volatile var currentPageUrl: String = ""
        private set

    @Volatile var currentPageTitle: String = ""
        private set

    @Volatile var currentUserAgent: String = ""
        private set

    private val probedUrls = ConcurrentHashMap.newKeySet<String>()
    private val itemsByKey = LinkedHashMap<String, SniffedMediaItem>()
    private val lock = Any()

    private val probeClient: OkHttpClient =
        OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()

    @Volatile var currentPagePoster: String = ""
        private set

    fun onPageStarted(url: String) {
        val prevUrl = currentPageUrl
        val prevHost = extractHost(prevUrl)
        val nextHost = extractHost(url)
        currentPageUrl = url
        if (prevHost != nextHost || url != prevUrl) {
            currentPageTitle = ""
            currentPagePoster = ""
        }
        _drmDetectedOnPage.value = false
    }

    fun onPageFinished(url: String) {
        if (url.isNotBlank()) {
            currentPageUrl = url
        }
    }

    fun registerDomMetadata(
        title: String?,
        posterUrl: String?,
    ) {
        val cleanedTitle = title?.trim().orEmpty()
        if (cleanedTitle.isNotEmpty() && !cleanedTitle.startsWith("http")) {
            currentPageTitle = cleanedTitle
        }
        val cleanedPoster = posterUrl?.trim().orEmpty()
        if (cleanedPoster.startsWith("http://", ignoreCase = true) || cleanedPoster.startsWith("https://", ignoreCase = true)) {
            currentPagePoster = cleanedPoster
        }
        synchronized(lock) {
            if (itemsByKey.isNotEmpty()) {
                val updated = LinkedHashMap<String, SniffedMediaItem>(itemsByKey.size)
                itemsByKey.forEach { (k, v) ->
                    updated[k] =
                        v.copy(
                            title =
                                if (cleanedTitle.isNotEmpty() && isGenericTitle(v.title, v.mediaType)) cleanedTitle
                                else v.title,
                            thumbnailUrl =
                                if (v.thumbnailUrl.isBlank() && cleanedPoster.isNotEmpty()) cleanedPoster
                                else v.thumbnailUrl,
                        )
                }
                itemsByKey.clear()
                itemsByKey.putAll(updated)
                _detectedItems.value = itemsByKey.values.toList().reversed()
            }
        }
    }

    fun registerDomMedia(
        mediaUrl: String,
        title: String? = null,
        posterUrl: String? = null,
        durationSeconds: Int? = null,
        mimeType: String? = null,
    ) {
        val cleanedUrl = mediaUrl.trim()
        if (!cleanedUrl.startsWith("http://", ignoreCase = true) && !cleanedUrl.startsWith("https://", ignoreCase = true)) {
            return
        }
        if (isJunkOrAdRequest(cleanedUrl)) return
        val resolvedType =
            classifyByContentType(mimeType)
                ?: classifyByUrlExtension(cleanedUrl)
                ?: SniffedMediaType.VIDEO
        val referer = currentPageUrl
        val origin = extractOrigin(referer)
        val cookieHeader = resolveCookies(cleanedUrl, referer)
        upsertDetectedItem(
            url = cleanedUrl,
            mediaType = resolvedType,
            contentType = mimeType?.substringBefore(';')?.trim() ?: defaultMimeFor(resolvedType),
            sizeBytes = null,
            referer = referer,
            cookieHeader = cookieHeader,
            userAgent = currentUserAgent,
            isDrm = _drmDetectedOnPage.value,
            overrideTitle = title?.trim()?.takeIf { it.isNotEmpty() },
            thumbnailUrl = posterUrl?.trim()?.takeIf { it.startsWith("http") } ?: currentPagePoster,
            durationSeconds = durationSeconds?.takeIf { it > 0 },
            originHeader = origin,
        )
    }

    fun onPageTitleUpdated(title: String?) {
        val cleaned = title?.trim().orEmpty()
        if (cleaned.isNotEmpty() && !cleaned.startsWith("http")) {
            currentPageTitle = cleaned
        }
    }

    fun updateUserAgent(ua: String) {
        if (ua.isNotBlank()) {
            currentUserAgent = ua
        }
    }

    fun markPageDrmProtected() {
        _drmDetectedOnPage.value = true
        synchronized(lock) {
            if (itemsByKey.isNotEmpty()) {
                val updated = LinkedHashMap<String, SniffedMediaItem>(itemsByKey.size)
                itemsByKey.forEach { (k, v) -> updated[k] = v.copy(isDrmProtected = true) }
                itemsByKey.clear()
                itemsByKey.putAll(updated)
                _detectedItems.value = itemsByKey.values.toList().reversed()
            }
        }
    }

    fun clearForNewNavigation() {
        synchronized(lock) {
            itemsByKey.clear()
            probedUrls.clear()
            _detectedItems.value = emptyList()
            _drmDetectedOnPage.value = false
        }
    }

    fun inspectInterceptedRequest(request: WebResourceRequest?) {
        val req = request ?: return
        val url = req.url?.toString() ?: return
        if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
            return
        }
        if (req.isForMainFrame) return

        val loweredUrl = url.lowercase(Locale.US)
        if (isDrmLicenseRequest(loweredUrl)) {
            markPageDrmProtected()
            return
        }
        if (isJunkOrAdRequest(url)) {
            return
        }

        val extType = classifyByUrlExtension(url)
        if (extType == null && isIgnoredStaticAsset(url)) {
            return
        }

        val reqHeaders = req.requestHeaders.orEmpty()
        val referer =
            reqHeaders["Referer"]
                ?: reqHeaders["referer"]
                ?: currentPageUrl
        val originHeader =
            reqHeaders["Origin"]
                ?: reqHeaders["origin"]
                ?: extractOrigin(referer)
        val userAgent =
            reqHeaders["User-Agent"]
                ?: reqHeaders["user-agent"]
                ?: currentUserAgent
        val cookieHeader = resolveCookies(url, referer)

        if (extType != null) {
            upsertDetectedItem(
                url = url,
                mediaType = extType,
                contentType = defaultMimeFor(extType),
                sizeBytes = null,
                referer = referer,
                cookieHeader = cookieHeader,
                userAgent = userAgent,
                isDrm = _drmDetectedOnPage.value,
                thumbnailUrl = currentPagePoster,
                originHeader = originHeader,
            )
            if (probedUrls.add(url)) {
                scope.launch(Dispatchers.IO) {
                    probeStreamHeadersAndDrm(
                        url = url,
                        fallbackType = extType,
                        referer = referer,
                        cookieHeader = cookieHeader,
                        userAgent = userAgent,
                        originHeader = originHeader,
                    )
                }
            }
            return
        }

        val accept = reqHeaders["Accept"] ?: reqHeaders["accept"] ?: ""
        val hasRange = reqHeaders.containsKey("Range") || reqHeaders.containsKey("range")
        val looksLikeMediaEndpoint =
            hasRange ||
                accept.contains("video", ignoreCase = true) ||
                accept.contains("audio", ignoreCase = true) ||
                loweredUrl.contains("videoplayback") ||
                loweredUrl.contains("/stream") ||
                loweredUrl.contains("mime=video") ||
                loweredUrl.contains("mime=audio") ||
                loweredUrl.contains("m3u8") ||
                loweredUrl.contains("mpd")

        if (looksLikeMediaEndpoint && probedUrls.add(url)) {
            scope.launch(Dispatchers.IO) {
                probeStreamHeadersAndDrm(
                    url = url,
                    fallbackType = null,
                    referer = referer,
                    cookieHeader = cookieHeader,
                    userAgent = userAgent,
                    originHeader = originHeader,
                )
            }
        }
    }

    private fun probeStreamHeadersAndDrm(
        url: String,
        fallbackType: SniffedMediaType?,
        referer: String,
        cookieHeader: String,
        userAgent: String,
        originHeader: String,
    ) {
        val isManifest =
            fallbackType == SniffedMediaType.HLS || fallbackType == SniffedMediaType.DASH
        val requestBuilder = Request.Builder().url(url)
        if (referer.isNotBlank()) requestBuilder.header("Referer", referer)
        if (originHeader.isNotBlank()) requestBuilder.header("Origin", originHeader)
        if (cookieHeader.isNotBlank()) requestBuilder.header("Cookie", cookieHeader)
        if (userAgent.isNotBlank()) requestBuilder.header("User-Agent", userAgent)

        if (isManifest) {
            requestBuilder.get()
        } else {
            requestBuilder.head()
        }

        val response =
            runCatching { probeClient.newCall(requestBuilder.build()).execute() }.getOrNull()
                ?: return

        response.use { res ->
            if (!res.isSuccessful && res.code == 405 && !isManifest) {
                // Retry with 1-byte range GET when server disallows HEAD.
                val rangeReq =
                    Request.Builder()
                        .url(url)
                        .get()
                        .header("Range", "bytes=0-1")
                        .apply {
                            if (referer.isNotBlank()) header("Referer", referer)
                            if (originHeader.isNotBlank()) header("Origin", originHeader)
                            if (cookieHeader.isNotBlank()) header("Cookie", cookieHeader)
                            if (userAgent.isNotBlank()) header("User-Agent", userAgent)
                        }
                        .build()
                runCatching { probeClient.newCall(rangeReq).execute() }.getOrNull()?.use { rangeRes ->
                    handleProbeResponse(
                        url = url,
                        fallbackType = fallbackType,
                        contentType = rangeRes.header("Content-Type"),
                        contentLength = parseContentLength(rangeRes.header("Content-Length"), rangeRes.header("Content-Range")),
                        drmHeaderFlag = hasDrmHeaders(rangeRes.headers.toMultimap()),
                        bodySnippet = null,
                        referer = referer,
                        cookieHeader = cookieHeader,
                        userAgent = userAgent,
                        originHeader = originHeader,
                    )
                }
                return
            }

            if (!res.isSuccessful) return

            val contentType = res.header("Content-Type")
            val contentLength =
                parseContentLength(res.header("Content-Length"), res.header("Content-Range"))
            val bodySnippet =
                if (isManifest) {
                    runCatching {
                        res.peekBody(256L * 1024L).string()
                    }.getOrNull()
                } else {
                    null
                }
            val drmDetected =
                _drmDetectedOnPage.value ||
                    hasDrmHeaders(res.headers.toMultimap()) ||
                    isManifestDrmProtected(contentType, bodySnippet)

            handleProbeResponse(
                url = url,
                fallbackType = fallbackType,
                contentType = contentType,
                contentLength = contentLength,
                drmHeaderFlag = drmDetected,
                bodySnippet = bodySnippet,
                referer = referer,
                cookieHeader = cookieHeader,
                userAgent = userAgent,
                originHeader = originHeader,
            )
        }
    }

    private fun handleProbeResponse(
        url: String,
        fallbackType: SniffedMediaType?,
        contentType: String?,
        contentLength: Long?,
        drmHeaderFlag: Boolean,
        bodySnippet: String?,
        referer: String,
        cookieHeader: String,
        userAgent: String,
        originHeader: String,
    ) {
        val resolvedType = classifyByContentType(contentType) ?: fallbackType ?: return
        // Filter tiny non-audio video probes/ads/tracking pixels (< 150 KB).
        if (
            !resolvedType.isAudioOnly &&
                resolvedType != SniffedMediaType.HLS &&
                resolvedType != SniffedMediaType.DASH &&
                contentLength != null &&
                contentLength in 1L until MIN_VIDEO_PROBE_BYTES
        ) {
            return
        }
        val manifestDrm = drmHeaderFlag || isManifestDrmProtected(contentType, bodySnippet)
        if (manifestDrm) {
            _drmDetectedOnPage.value = true
        }
        upsertDetectedItem(
            url = url,
            mediaType = resolvedType,
            contentType = contentType?.substringBefore(';')?.trim(),
            sizeBytes = contentLength,
            referer = referer,
            cookieHeader = cookieHeader,
            userAgent = userAgent,
            isDrm = manifestDrm || _drmDetectedOnPage.value,
            thumbnailUrl = currentPagePoster,
            originHeader = originHeader,
        )
    }

    private fun upsertDetectedItem(
        url: String,
        mediaType: SniffedMediaType,
        contentType: String?,
        sizeBytes: Long?,
        referer: String,
        cookieHeader: String,
        userAgent: String,
        isDrm: Boolean,
        overrideTitle: String? = null,
        thumbnailUrl: String = "",
        durationSeconds: Int? = null,
        originHeader: String = "",
    ) {
        val key = canonicalKey(url)
        val title = overrideTitle?.takeIf { it.isNotBlank() } ?: resolveDisplayTitle(url, mediaType)
        var addedNew = false

        synchronized(lock) {
            val existing = itemsByKey[key]
            val merged =
                if (existing != null) {
                    existing.copy(
                        title =
                            when {
                                !overrideTitle.isNullOrBlank() && isGenericTitle(existing.title, existing.mediaType) -> overrideTitle
                                isGenericTitle(existing.title, existing.mediaType) && !isGenericTitle(title, mediaType) -> title
                                else -> existing.title
                            },
                        mediaType = existing.mediaType,
                        contentType = contentType ?: existing.contentType,
                        sizeBytes = sizeBytes ?: existing.sizeBytes,
                        pageReferer = referer.ifBlank { existing.pageReferer },
                        cookieHeader = cookieHeader.ifBlank { existing.cookieHeader },
                        userAgent = userAgent.ifBlank { existing.userAgent },
                        isDrmProtected = existing.isDrmProtected || isDrm,
                        thumbnailUrl = thumbnailUrl.ifBlank { existing.thumbnailUrl },
                        durationSeconds = durationSeconds ?: existing.durationSeconds,
                        originHeader = originHeader.ifBlank { existing.originHeader },
                    )
                } else {
                    addedNew = true
                    SniffedMediaItem(
                        id = key,
                        url = url,
                        title = title,
                        mediaType = mediaType,
                        contentType = contentType,
                        sizeBytes = sizeBytes,
                        pageReferer = referer,
                        cookieHeader = cookieHeader,
                        userAgent = userAgent,
                        isDrmProtected = isDrm,
                        thumbnailUrl = thumbnailUrl,
                        durationSeconds = durationSeconds,
                        originHeader = originHeader,
                    )
                }
            itemsByKey[key] = merged
            _detectedItems.value = itemsByKey.values.toList().reversed()
        }

        if (addedNew) {
            _pulseTrigger.update { it + 1 }
        }
    }

    private fun isGenericTitle(title: String, type: SniffedMediaType): Boolean {
        val trimmed = title.trim()
        return trimmed.isEmpty() ||
            trimmed.startsWith("Media") ||
            trimmed.equals("${type.badgeLabel} stream", ignoreCase = true) ||
            trimmed.equals("master.m3u8", ignoreCase = true) ||
            trimmed.equals("index.m3u8", ignoreCase = true)
    }

    private fun resolveCookies(streamUrl: String, refererUrl: String): String {
        val cm = runCatching { CookieManager.getInstance() }.getOrNull() ?: return ""
        val streamCookies = runCatching { cm.getCookie(streamUrl) }.getOrNull().orEmpty()
        if (streamCookies.isNotBlank()) return streamCookies
        if (refererUrl.isNotBlank()) {
            return runCatching { cm.getCookie(refererUrl) }.getOrNull().orEmpty()
        }
        return ""
    }

    private fun resolveDisplayTitle(url: String, mediaType: SniffedMediaType): String {
        val lastSegment =
            runCatching { Uri.parse(url).lastPathSegment }
                .getOrNull()
                ?.substringBefore('?')
                ?.trim()
                ?.takeIf { it.length in 3..80 && !it.equals("videoplayback", ignoreCase = true) }
        val pageTitle = currentPageTitle.takeIf { it.isNotBlank() }
        return when {
            pageTitle != null && lastSegment != null && !lastSegment.equals("master.m3u8", ignoreCase = true) && !lastSegment.equals("index.m3u8", ignoreCase = true) ->
                "$pageTitle ($lastSegment)"
            pageTitle != null -> pageTitle
            lastSegment != null -> lastSegment
            else -> "${mediaType.badgeLabel} stream"
        }
    }

    private fun canonicalKey(url: String): String {
        val parsed = runCatching { Uri.parse(url) }.getOrNull() ?: return url
        return if (parsed.path?.contains("videoplayback") == true) {
            val mime = parsed.getQueryParameter("mime").orEmpty()
            val itag = parsed.getQueryParameter("itag").orEmpty()
            "${parsed.host}/videoplayback/$itag/$mime"
        } else {
            url.substringBefore('#')
        }
    }

    private fun classifyByUrlExtension(url: String): SniffedMediaType? {
        val path = runCatching { Uri.parse(url).path?.lowercase(Locale.US) }.getOrNull() ?: return null
        return when {
            path.endsWith(".m3u8") -> SniffedMediaType.HLS
            path.endsWith(".mpd") -> SniffedMediaType.DASH
            path.endsWith(".mp4") -> SniffedMediaType.MP4
            path.endsWith(".webm") -> SniffedMediaType.WEBM
            path.endsWith(".mp3") -> SniffedMediaType.MP3
            else -> null
        }
    }

    private fun classifyByContentType(rawContentType: String?): SniffedMediaType? {
        val mime = rawContentType?.substringBefore(';')?.trim()?.lowercase(Locale.US) ?: return null
        return when {
            mime == "application/vnd.apple.mpegurl" || mime == "application/x-mpegurl" ->
                SniffedMediaType.HLS
            mime == "application/dash+xml" -> SniffedMediaType.DASH
            mime == "video/mp4" -> SniffedMediaType.MP4
            mime == "video/webm" -> SniffedMediaType.WEBM
            mime == "audio/mpeg" || mime == "audio/mp3" -> SniffedMediaType.MP3
            mime.startsWith("video/") -> SniffedMediaType.VIDEO
            mime.startsWith("audio/") -> SniffedMediaType.AUDIO
            else -> null
        }
    }

    private fun defaultMimeFor(type: SniffedMediaType): String =
        when (type) {
            SniffedMediaType.HLS -> "application/vnd.apple.mpegurl"
            SniffedMediaType.DASH -> "application/dash+xml"
            SniffedMediaType.MP4 -> "video/mp4"
            SniffedMediaType.WEBM -> "video/webm"
            SniffedMediaType.MP3 -> "audio/mpeg"
            SniffedMediaType.VIDEO -> "video/*"
            SniffedMediaType.AUDIO -> "audio/*"
        }

    private fun isIgnoredStaticAsset(url: String): Boolean {
        val path = runCatching { Uri.parse(url).path?.lowercase(Locale.US) }.getOrNull() ?: return false
        return IGNORED_STATIC_EXTENSIONS.any { path.endsWith(it) }
    }

    private fun isDrmLicenseRequest(loweredUrl: String): Boolean {
        return DRM_URL_MARKERS.any { loweredUrl.contains(it) }
    }

    private fun hasDrmHeaders(headers: Map<String, List<String>>): Boolean {
        val contentType = headers.entries.firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }
            ?.value?.firstOrNull()?.lowercase(Locale.US).orEmpty()
        if (
            contentType.contains("widevine") ||
                contentType.contains("playready") ||
                contentType.contains("clearkey")
        ) {
            return true
        }
        return headers.keys.any { key ->
            val k = key.lowercase(Locale.US)
            k.contains("drm") || k.contains("widevine") || k.contains("playready")
        }
    }

    private fun isManifestDrmProtected(contentType: String?, snippet: String?): Boolean {
        val body = snippet?.lowercase(Locale.US) ?: return false
        // HLS DRM
        if (
            body.contains("#ext-x-key") &&
                (body.contains("sample-aes") ||
                    body.contains("com.apple.streamingkeydelivery") ||
                    body.contains("skd://") ||
                    body.contains("edef8ba9-79d6-4ace-a3c8-27dcd51d21ed") ||
                    body.contains("9a04f079-9840-4286-ab92-e65be0885f95"))
        ) {
            return true
        }
        // DASH ContentProtection DRM (Widevine, PlayReady, FairPlay, ClearKey)
        if (
            body.contains("<contentprotection") &&
                (body.contains("edef8ba9-79d6-4ace-a3c8-27dcd51d21ed") ||
                    body.contains("9a04f079-9840-4286-ab92-e65be0885f95") ||
                    body.contains("94ce86fb-07ff-4f43-adb8-93d2fa968ca2") ||
                    body.contains("e2719d58-a985-b3c9-781a-b030af78d30e") ||
                    body.contains("urn:mpeg:dash:mp4protection") ||
                    body.contains("widevine") ||
                    body.contains("playready"))
        ) {
            return true
        }
        return false
    }

    private fun parseContentLength(lengthHeader: String?, rangeHeader: String?): Long? {
        rangeHeader?.substringAfter('/', "")?.trim()?.toLongOrNull()?.takeIf { it > 0L }?.let {
            return it
        }
        return lengthHeader?.trim()?.toLongOrNull()?.takeIf { it > 0L }
    }

    internal fun isJunkOrAdRequest(url: String): Boolean {
        val lowered = url.lowercase(Locale.US)
        val parsed = runCatching { Uri.parse(url) }.getOrNull()
        val host = parsed?.host?.lowercase(Locale.US).orEmpty()
        val path = parsed?.path?.lowercase(Locale.US).orEmpty()
        if (AD_HOST_MARKERS.any { host.contains(it) }) return true
        if (SEGMENT_EXTENSIONS.any { path.endsWith(it) }) return true
        if (SEGMENT_PATH_MARKERS.any { path.contains(it) || lowered.contains(it) }) return true
        return false
    }

    private fun extractHost(url: String): String =
        runCatching { Uri.parse(url).host }.getOrNull().orEmpty()

    private fun extractOrigin(url: String): String =
        runCatching {
            val uri = Uri.parse(url.trim())
            val scheme = uri.scheme?.takeIf { it == "http" || it == "https" } ?: return@runCatching ""
            val host = uri.host?.takeIf { it.isNotBlank() } ?: return@runCatching ""
            "$scheme://$host"
        }.getOrDefault("")

    private companion object {
        const val MIN_VIDEO_PROBE_BYTES = 150L * 1024L
        val IGNORED_STATIC_EXTENSIONS =
            listOf(
                ".js", ".mjs", ".css", ".png", ".jpg", ".jpeg", ".gif", ".webp",
                ".svg", ".ico", ".woff", ".woff2", ".ttf", ".otf", ".eot", ".map",
            )
        val SEGMENT_EXTENSIONS =
            listOf(".ts", ".m4s", ".cmfv", ".cmfa", ".fmp4")
        val SEGMENT_PATH_MARKERS =
            listOf("/seg-", "/segment-", "/chunk-", "/frag-", "init.mp4")
        val AD_HOST_MARKERS =
            listOf(
                "doubleclick.net",
                "googlesyndication.com",
                "google-analytics.com",
                "googletagmanager.com",
                "adservice.google",
                "ads.",
                "adserver.",
                "pagead",
            )
        val DRM_URL_MARKERS =
            listOf(
                "widevine",
                "playready",
                "fairplay",
                "clearkey",
                "getlicense",
                "/license",
                "streamingkeydelivery",
                ".wvm",
            )
    }
}
