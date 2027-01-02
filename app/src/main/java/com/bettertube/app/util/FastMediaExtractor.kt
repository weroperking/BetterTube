package com.bettertube.app.util

import android.net.Uri
import android.webkit.CookieManager
import com.bettertube.app.App
import com.bettertube.app.util.FileUtil.getCookiesFile
import java.io.File
import java.util.LinkedHashMap
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

@Serializable
data class GalleryMediaItem(
    val id: String,
    val mediaUrl: String,
    val thumbnailUrl: String = mediaUrl,
    val fileExtension: String = "jpg",
    val isGif: Boolean = false,
    val isMotionGif: Boolean = false,
    val isVideo: Boolean = false,
    val width: Int = 0,
    val height: Int = 0,
    val refererUrl: String = "",
    val cookieHeader: String = "",
    val userAgent: String = "",
)

@Serializable
data class MediaGalleryResult(
    val sourceUrl: String,
    val title: String,
    val author: String,
    val extractorKey: String,
    val items: List<GalleryMediaItem>,
    val optionalAudioUrl: String? = null,
    val optionalAudioTitle: String? = null,
)

sealed interface FastExtractResult {
    data class Gallery(val gallery: MediaGalleryResult) : FastExtractResult

    data class SingleInfo(val info: VideoInfo) : FastExtractResult

    data class Playlist(val result: PlaylistResult) : FastExtractResult

    data class DrmProtected(val platform: String, val url: String) : FastExtractResult

    data object None : FastExtractResult
}

object MediaMetadataCache {
    private const val MAX_ENTRIES = 64
    private const val TTL_MS = 10L * 60L * 1000L

    sealed interface CachedEntry {
        val timestampMs: Long

        data class YtDlp(
            val info: YoutubeDLInfo,
            override val timestampMs: Long = System.currentTimeMillis(),
        ) : CachedEntry

        data class Gallery(
            val gallery: MediaGalleryResult,
            override val timestampMs: Long = System.currentTimeMillis(),
        ) : CachedEntry
    }

    private val map =
        object : LinkedHashMap<String, CachedEntry>(MAX_ENTRIES, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedEntry>?): Boolean {
                return size > MAX_ENTRIES
            }
        }

    @Synchronized
    fun get(url: String): CachedEntry? {
        val key = normalizeKey(url)
        val entry = map[key] ?: return null
        if (System.currentTimeMillis() - entry.timestampMs > TTL_MS) {
            map.remove(key)
            return null
        }
        return entry
    }

    @Synchronized
    fun putYtDlp(url: String, info: YoutubeDLInfo) {
        map[normalizeKey(url)] = CachedEntry.YtDlp(info)
    }

    @Synchronized
    fun putGallery(url: String, gallery: MediaGalleryResult) {
        map[normalizeKey(url)] = CachedEntry.Gallery(gallery)
    }

    @Synchronized
    fun invalidate(url: String) {
        map.remove(normalizeKey(url))
    }

    private fun normalizeKey(url: String): String = url.trim()
}

object FastMediaExtractor {
    private const val DESKTOP_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
    private const val MOBILE_SAFARI_USER_AGENT =
        "Mozilla/5.0 (iPhone; CPU iPhone OS 17_5 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.5 Mobile/15E148 Safari/604.1"

    private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "avif")
    private val DIRECT_MEDIA_EXTENSIONS = setOf("mp4", "webm", "mkv", "mov", "m4v", "mp3", "m4a", "opus", "aac", "flac", "wav")

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val sharedConnectionPool: okhttp3.ConnectionPool by lazy {
        okhttp3.ConnectionPool(32, 5, TimeUnit.MINUTES)
    }

    private val apiDispatcher: okhttp3.Dispatcher by lazy {
        okhttp3.Dispatcher(
            java.util.concurrent.Executors.newCachedThreadPool { runnable ->
                Thread(runnable, "bt-api-net").apply { isDaemon = true }
            }
        ).apply {
            maxRequests = 64
            maxRequestsPerHost = 24
        }
    }

    private val mediaDispatcher: okhttp3.Dispatcher by lazy {
        okhttp3.Dispatcher(
            java.util.concurrent.Executors.newCachedThreadPool { runnable ->
                Thread(runnable, "bt-media-net").apply { isDaemon = true }
            }
        ).apply {
            maxRequests = 128
            maxRequestsPerHost = 32
        }
    }

    val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectionPool(sharedConnectionPool)
            .dispatcher(apiDispatcher)
            .protocols(listOf(okhttp3.Protocol.HTTP_2, okhttp3.Protocol.HTTP_1_1))
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .writeTimeout(5, TimeUnit.SECONDS)
            .callTimeout(9, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    val extendedHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectionPool(sharedConnectionPool)
            .dispatcher(apiDispatcher)
            .protocols(listOf(okhttp3.Protocol.HTTP_2, okhttp3.Protocol.HTTP_1_1))
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(18, TimeUnit.SECONDS)
            .writeTimeout(8, TimeUnit.SECONDS)
            .callTimeout(22, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    val mediaDownloadClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectionPool(sharedConnectionPool)
            .dispatcher(mediaDispatcher)
            .protocols(listOf(okhttp3.Protocol.HTTP_2, okhttp3.Protocol.HTTP_1_1))
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .callTimeout(15, TimeUnit.MINUTES)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private val noRedirectHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectionPool(sharedConnectionPool)
            .dispatcher(apiDispatcher)
            .protocols(listOf(okhttp3.Protocol.HTTP_2, okhttp3.Protocol.HTTP_1_1))
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .writeTimeout(5, TimeUnit.SECONDS)
            .callTimeout(9, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    fun warmUp() {
        runCatching {
            val client = httpClient
            val warmupHosts = listOf(
                "https://www.youtube.com/generate_204",
                "https://music.youtube.com/generate_204",
                "https://i.ytimg.com/generate_204",
                "https://suggestqueries.google.com/generate_204",
            )
            warmupHosts.forEach { targetUrl ->
                apiDispatcher.executorService.execute {
                    runCatching {
                        val req = Request.Builder().url(targetUrl).head().build()
                        client.newCall(req).execute().close()
                    }
                }
            }
        }
        runCatching { extendedHttpClient.dispatcher }
        runCatching { mediaDownloadClient.dispatcher }
    }

    internal suspend fun raceFirstNonNull(
        vararg tasks: suspend () -> FastExtractResult?,
    ): FastExtractResult? = coroutineScope {
        if (tasks.isEmpty()) return@coroutineScope null
        val channel = Channel<FastExtractResult?>(capacity = tasks.size)
        val jobs =
            tasks.map { block ->
                launch(Dispatchers.IO) {
                    val result = runCatching { block() }.getOrNull()
                    channel.trySend(result)
                }
            }
        var remaining = jobs.size
        while (remaining > 0) {
            val result = channel.receive()
            remaining--
            if (result != null) {
                jobs.forEach { it.cancel() }
                channel.close()
                return@coroutineScope result
            }
        }
        channel.close()
        null
    }

    fun detectDrmProtectedPlatform(url: String): String? {
        val clean = url.trim()
        if (clean.isEmpty()) return null
        val host = extractHost(clean)
        if (host.isBlank()) return null
        return when {
            host == "spotify.com" ||
                host.endsWith(".spotify.com") ||
                host == "spotify.link" ||
                host == "spoti.fi" -> "Spotify"
            host == "music.apple.com" -> "Apple Music"
            host == "tidal.com" || host.endsWith(".tidal.com") -> "Tidal"
            host == "deezer.com" || host.endsWith(".deezer.com") || host == "dzr.page.link" -> "Deezer"
            host.startsWith("music.amazon.") -> "Amazon Music"
            host == "netflix.com" || host.endsWith(".netflix.com") -> "Netflix"
            host == "disneyplus.com" || host.endsWith(".disneyplus.com") -> "Disney+"
            host == "primevideo.com" || host.endsWith(".primevideo.com") -> "Prime Video"
            host == "max.com" || host.endsWith(".max.com") ||
                host == "hbomax.com" || host.endsWith(".hbomax.com") -> "Max"
            host == "hulu.com" || host.endsWith(".hulu.com") -> "Hulu"
            host == "peacocktv.com" || host.endsWith(".peacocktv.com") -> "Peacock"
            host == "paramountplus.com" || host.endsWith(".paramountplus.com") -> "Paramount+"
            else -> null
        }
    }

    fun isLikelyYouTubeUrl(url: String): Boolean {
        val host = extractHost(url)
        return host == "youtu.be" ||
            host.endsWith("youtube.com") ||
            host.endsWith("youtube-nocookie.com")
    }

    fun isLikelyPlaylistOrFeedUrl(url: String): Boolean {
        val lower = url.lowercase(Locale.US)
        val host = extractHost(url)
        val androidUri = runCatching { Uri.parse(url) }.getOrNull()
        val javaUri = if (androidUri == null) runCatching { java.net.URI(url) }.getOrNull() else null
        if (androidUri == null && javaUri == null) return false
        val path = (androidUri?.path ?: javaUri?.path).orEmpty().lowercase(Locale.US)
        val listParam =
            runCatching { androidUri?.getQueryParameter("list") }.getOrNull()
                ?: javaUri?.rawQuery
                    ?.split('&')
                    ?.firstOrNull { it.startsWith("list=", ignoreCase = true) }
                    ?.substringAfter('=')
        val hasVideoId = extractYouTubeVideoId(url) != null
        if (!listParam.isNullOrBlank()) {
            if (hasVideoId && (listParam.startsWith("RD", ignoreCase = true) || listParam.startsWith("TL", ignoreCase = true))) {
                // Algorithmic radio / topic mix attached to a specific video -> treat as single video
                return false
            }
            return true
        }
        if ((host == "soundcloud.com" || host.endsWith(".soundcloud.com")) &&
            (path.contains("/sets/") || path.endsWith("/sets") || path.endsWith("/albums"))
        ) {
            return true
        }
        return path.contains("/playlist") ||
            path.contains("/channel/") ||
            path.startsWith("/c/") ||
            path.startsWith("/user/") ||
            path.endsWith("/videos") ||
            path.endsWith("/shorts") ||
            path.endsWith("/streams") ||
            (isLikelyYouTubeUrl(url) && path.startsWith("/@")) ||
            lower.contains("music.youtube.com/playlist")
    }

    private fun isKnownImageGifHost(host: String): Boolean =
        host == "giphy.com" ||
            host.endsWith(".giphy.com") ||
            host == "gph.is" ||
            host == "tenor.com" ||
            host.endsWith(".tenor.com") ||
            host == "imgur.com" ||
            host.endsWith(".imgur.com") ||
            host == "unsplash.com" ||
            host.endsWith(".unsplash.com") ||
            host == "pexels.com" ||
            host.endsWith(".pexels.com") ||
            host == "deviantart.com" ||
            host.endsWith(".deviantart.com") ||
            host == "flickr.com" ||
            host.endsWith(".flickr.com")

    suspend fun tryFastExtractBeforeYtDlp(
        url: String,
        cookieOverride: String = "",
        userAgentOverride: String = "",
        refererOverride: String = "",
    ): FastExtractResult =
        withContext(Dispatchers.IO) {
            val cleanUrl = url.trim()
            if (cleanUrl.isEmpty()) return@withContext FastExtractResult.None

            // Tier 0 (<1ms): Instant local DRM gate (Spotify, Apple Music, Netflix, etc.)
            detectDrmProtectedPlatform(cleanUrl)?.let { platform ->
                return@withContext FastExtractResult.DrmProtected(platform = platform, url = cleanUrl)
            }

            // Tier 0 (<1ms): Direct image/GIF or direct media file URL by extension
            val pathExt = extractPathExtension(cleanUrl)
            if (pathExt in IMAGE_EXTENSIONS) {
                val host = extractHost(cleanUrl).ifBlank { "Image" }
                val fileName = deriveFileTitle(cleanUrl, host)
                return@withContext FastExtractResult.Gallery(
                    MediaGalleryResult(
                        sourceUrl = cleanUrl,
                        title = fileName,
                        author = host,
                        extractorKey = host,
                        items =
                            listOf(
                                GalleryMediaItem(
                                    id = "0",
                                    mediaUrl = cleanUrl,
                                    thumbnailUrl = cleanUrl,
                                    fileExtension = if (pathExt == "jpeg") "jpg" else pathExt,
                                    isGif = pathExt == "gif",
                                    refererUrl = refererOverride.ifBlank { cleanUrl },
                                    cookieHeader = cookieOverride,
                                    userAgent = userAgentOverride.ifBlank { DESKTOP_USER_AGENT },
                                )
                            ),
                    )
                )
            }

            if (pathExt in DIRECT_MEDIA_EXTENSIONS) {
                probeDirectMediaUrl(
                    url = cleanUrl,
                    ext = pathExt,
                    cookieOverride = cookieOverride,
                    userAgentOverride = userAgentOverride,
                    refererOverride = refererOverride,
                )?.let { return@withContext FastExtractResult.SingleInfo(it) }
            }

            val host = extractHost(cleanUrl)
            val ua = userAgentOverride.ifBlank { DESKTOP_USER_AGENT }
            val cookies = resolveCookiesForUrl(cleanUrl, cookieOverride)

            // Tier 1: Native fast Innertube path for YouTube single videos AND playlists (~250-500ms)
            if (isLikelyYouTubeUrl(cleanUrl)) {
                if (isLikelyPlaylistOrFeedUrl(cleanUrl)) {
                    FastPlaylistAndAudioExtractor.extractYouTubePlaylistFast(cleanUrl, cookies)?.let {
                        return@withContext FastExtractResult.Playlist(it)
                    }
                    return@withContext FastExtractResult.None
                } else {
                    extractYouTubeMetadataFast(cleanUrl, cookies)?.let {
                        return@withContext FastExtractResult.SingleInfo(it)
                    }
                    return@withContext FastExtractResult.None
                }
            }

            return@withContext when {
                host == "soundcloud.com" ||
                    host.endsWith(".soundcloud.com") ||
                    host == "snd.sc" ->
                    FastPlaylistAndAudioExtractor.extractSoundCloudFast(cleanUrl, cookies)
                        ?: FastExtractResult.None
                host == "twitch.tv" ||
                    host.endsWith(".twitch.tv") ->
                    FastLiveAndVideoExtractors.extractTwitchFast(cleanUrl)
                        ?: FastExtractResult.None
                host == "vimeo.com" ||
                    host.endsWith(".vimeo.com") ->
                    FastLiveAndVideoExtractors.extractVimeoFast(cleanUrl, cookies)
                        ?: FastExtractResult.None
                host == "dailymotion.com" ||
                    host.endsWith(".dailymotion.com") ||
                    host == "dai.ly" ->
                    FastLiveAndVideoExtractors.extractDailymotionFast(cleanUrl, cookies)
                        ?: FastExtractResult.None
                host == "castr.io" ||
                    host.endsWith(".castr.io") ||
                    host == "castr.com" ||
                    host.endsWith(".castr.com") ->
                    FastLiveAndVideoExtractors.extractCastrFast(cleanUrl, cookies)
                        ?: FastExtractResult.None
                host == "kick.com" ||
                    host.endsWith(".kick.com") ->
                    FastLiveAndVideoExtractors.extractKickFast(cleanUrl, cookies)
                        ?: FastExtractResult.None
                host == "rumble.com" ||
                    host.endsWith(".rumble.com") ->
                    FastLiveAndVideoExtractors.extractRumbleFast(cleanUrl, cookies)
                        ?: FastExtractResult.None
                host == "streamable.com" ||
                    host.endsWith(".streamable.com") ->
                    FastLiveAndVideoExtractors.extractStreamableFast(cleanUrl)
                        ?: FastExtractResult.None
                host == "bandcamp.com" ||
                    host.endsWith(".bandcamp.com") ->
                    FastCommunityExtractors.extractBandcampFast(cleanUrl, cookies)
                        ?: FastExtractResult.None
                host == "bilibili.com" ||
                    host.endsWith(".bilibili.com") ||
                    host == "b23.tv" ->
                    FastCommunityExtractors.extractBilibiliFast(cleanUrl, cookies)
                        ?: FastExtractResult.None
                host == "vk.com" ||
                    host.endsWith(".vk.com") ||
                    host == "vk.ru" ||
                    host.endsWith(".vk.ru") ||
                    host == "vkvideo.ru" ||
                    host.endsWith(".vkvideo.ru") ->
                    FastCommunityExtractors.extractVkFast(cleanUrl, cookies)
                        ?: FastExtractResult.None
                host == "t.me" ||
                    host == "telegram.me" ||
                    host.endsWith(".telegram.me") ->
                    FastCommunityExtractors.extractTelegramFast(cleanUrl)
                        ?: FastExtractResult.None
                host == "pscp.tv" ||
                    host.endsWith(".pscp.tv") ||
                    host == "periscope.tv" ||
                    host.endsWith(".periscope.tv") ->
                    FastCommunityExtractors.extractPeriscopeFast(cleanUrl, cookies)
                        ?: FastExtractResult.None
                host == "mixcloud.com" ||
                    host.endsWith(".mixcloud.com") ->
                    FastCommunityExtractors.extractMixcloudFast(cleanUrl, cookies)
                        ?: FastExtractResult.None
                host == "tumblr.com" ||
                    host.endsWith(".tumblr.com") ->
                    FastCommunityExtractors.extractTumblrFast(cleanUrl, cookies)
                        ?: FastExtractResult.None
                host == "facebook.com" ||
                    host.endsWith(".facebook.com") ||
                    host == "fb.watch" ||
                    host == "fb.com" ||
                    host.endsWith(".fb.com") ->
                    FastSocialExtractors.extractFacebookFast(cleanUrl, cookies)
                        ?: FastExtractResult.None
                host == "bsky.app" || host.endsWith(".bsky.app") ->
                    extractBluesky(cleanUrl) ?: FastExtractResult.None
                host == "pin.it" || host.contains("pinterest.") ->
                    extractPinterest(cleanUrl, ua, cookies, allowVideoFallback = true)
                        ?: FastExtractResult.None
                host == "x.com" || host.endsWith(".x.com") || host == "twitter.com" || host.endsWith(".twitter.com") ->
                    extractTwitterX(cleanUrl, ua, cookies, allowVideoFallback = true)
                        ?: FastExtractResult.None
                host == "tiktok.com" || host.endsWith(".tiktok.com") ->
                    extractTikTokFast(cleanUrl, cookieOverride) ?: FastExtractResult.None
                host == "instagr.am" ||
                    host.endsWith("instagram.com") ->
                    extractInstagramOrThreads(cleanUrl, ua, cookies, allowVideoFallback = true)
                        ?: FastExtractResult.None
                host.endsWith("threads.net") ||
                    host.endsWith("threads.com") ->
                    FastShortFormExtractors.extractThreadsFast(cleanUrl, cookies, allowVideoFallback = true)
                        ?: FastExtractResult.None
                host == "snapchat.com" ||
                    host.endsWith(".snapchat.com") ->
                    FastShortFormExtractors.extractSnapchatFast(cleanUrl, cookies)
                        ?: FastExtractResult.None
                host == "kwai.com" ||
                    host.endsWith(".kwai.com") ||
                    host == "kwai-video.com" ||
                    host.endsWith(".kwai-video.com") ||
                    host == "kw.ai" ->
                    FastShortFormExtractors.extractKwaiFast(cleanUrl, cookies)
                        ?: FastExtractResult.None
                host == "redd.it" || host == "reddit.com" || host.endsWith(".reddit.com") ->
                    extractRedditFast(cleanUrl, ua, cookies) ?: FastExtractResult.None
                isKnownImageGifHost(host) ->
                    extractGenericWebMedia(
                        url = cleanUrl,
                        userAgent = ua,
                        cookieHeader = cookies,
                        referer = refererOverride.ifBlank { cleanUrl },
                    ) ?: FastExtractResult.None
                else ->
                    classifyAndFastExtractUnknownUrl(
                        url = cleanUrl,
                        userAgent = ua,
                        cookieHeader = cookies,
                        referer = refererOverride.ifBlank { cleanUrl },
                    ) ?: FastExtractResult.None
            }
        }

    /**
     * Lightweight HEAD pre-classifier for unknown URLs without file extensions:
     * resolves direct image, video, or audio streams immediately before booting Python yt-dlp.
     */
    private fun classifyAndFastExtractUnknownUrl(
        url: String,
        userAgent: String,
        cookieHeader: String,
        referer: String,
    ): FastExtractResult? =
        runCatching {
            val req =
                Request.Builder()
                    .url(url)
                    .head()
                    .header("User-Agent", userAgent)
                    .apply {
                        if (cookieHeader.isNotBlank()) header("Cookie", cookieHeader)
                        if (referer.isNotBlank()) header("Referer", referer)
                    }
                    .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val finalUrl = resp.request.url.toString()
                val contentType = resp.header("Content-Type").orEmpty().lowercase(Locale.US)
                val host = extractHost(finalUrl).ifBlank { "Web" }
                when {
                    contentType.startsWith("image/") -> {
                        val ext =
                            contentType.substringAfter("image/").substringBefore(';').trim().let {
                                if (it == "jpeg") "jpg" else it.ifBlank { guessImageExtFromUrl(finalUrl, "jpg") }
                            }
                        FastExtractResult.Gallery(
                            MediaGalleryResult(
                                sourceUrl = finalUrl,
                                title = deriveFileTitle(finalUrl, host),
                                author = host,
                                extractorKey = host,
                                items =
                                    listOf(
                                        GalleryMediaItem(
                                            id = "0",
                                            mediaUrl = finalUrl,
                                            thumbnailUrl = finalUrl,
                                            fileExtension = ext,
                                            isGif = ext == "gif",
                                            refererUrl = referer,
                                            cookieHeader = cookieHeader,
                                            userAgent = userAgent,
                                        )
                                    ),
                            )
                        )
                    }
                    contentType.startsWith("video/") || contentType.startsWith("audio/") -> {
                        val isAudio = contentType.startsWith("audio/")
                        val ext =
                            contentType.substringAfter('/').substringBefore(';').trim().ifBlank {
                                if (isAudio) "mp3" else "mp4"
                            }
                        val contentLength = resp.header("Content-Length")?.toDoubleOrNull()
                        FastExtractResult.SingleInfo(
                            VideoInfo(
                                id = finalUrl.hashCode().toUInt().toString(16),
                                title = deriveFileTitle(finalUrl, host),
                                originalUrl = finalUrl,
                                webpageUrl = finalUrl,
                                extractorKey = host,
                                ext = ext,
                                fileSize = contentLength,
                                vcodec = if (isAudio) "none" else "avc1",
                                acodec = "mp4a",
                                formats =
                                    listOf(
                                        Format(
                                            formatId = "direct",
                                            ext = ext,
                                            url = finalUrl,
                                            fileSize = contentLength,
                                            vcodec = if (isAudio) "none" else "avc1",
                                            acodec = "mp4a",
                                        )
                                    ),
                            )
                        )
                    }
                    else -> null
                }
            }
        }.getOrNull()

    fun isDedicatedSocialFastHost(url: String): Boolean {
        val host = extractHost(url)
        return host == "youtube.com" ||
            host.endsWith(".youtube.com") ||
            host == "youtu.be" ||
            host.endsWith(".youtu.be") ||
            host == "youtube-nocookie.com" ||
            host.endsWith(".youtube-nocookie.com") ||
            host == "bsky.app" ||
            host.endsWith(".bsky.app") ||
            host == "pin.it" ||
            host.contains("pinterest.") ||
            host == "x.com" ||
            host.endsWith(".x.com") ||
            host == "twitter.com" ||
            host.endsWith(".twitter.com") ||
            host == "tiktok.com" ||
            host.endsWith(".tiktok.com") ||
            host == "instagr.am" ||
            host.endsWith("instagram.com") ||
            host.endsWith("threads.net") ||
            host.endsWith("threads.com") ||
            host == "facebook.com" ||
            host.endsWith(".facebook.com") ||
            host == "fb.watch" ||
            host == "fb.com" ||
            host.endsWith(".fb.com") ||
            host == "redd.it" ||
            host == "reddit.com" ||
            host.endsWith(".reddit.com") ||
            host == "snapchat.com" ||
            host.endsWith(".snapchat.com") ||
            host == "kwai.com" ||
            host.endsWith(".kwai.com") ||
            host == "kwai-video.com" ||
            host.endsWith(".kwai-video.com") ||
            host == "kw.ai" ||
            host == "soundcloud.com" ||
            host.endsWith(".soundcloud.com") ||
            host == "snd.sc" ||
            host == "twitch.tv" ||
            host.endsWith(".twitch.tv") ||
            host == "vimeo.com" ||
            host.endsWith(".vimeo.com") ||
            host == "dailymotion.com" ||
            host.endsWith(".dailymotion.com") ||
            host == "dai.ly" ||
            host == "castr.io" ||
            host.endsWith(".castr.io") ||
            host == "castr.com" ||
            host.endsWith(".castr.com") ||
            host == "kick.com" ||
            host.endsWith(".kick.com") ||
            host == "rumble.com" ||
            host.endsWith(".rumble.com") ||
            host == "streamable.com" ||
            host.endsWith(".streamable.com") ||
            host == "bandcamp.com" ||
            host.endsWith(".bandcamp.com") ||
            host == "bilibili.com" ||
            host.endsWith(".bilibili.com") ||
            host == "b23.tv" ||
            host == "vk.com" ||
            host.endsWith(".vk.com") ||
            host == "vk.ru" ||
            host.endsWith(".vk.ru") ||
            host == "vkvideo.ru" ||
            host.endsWith(".vkvideo.ru") ||
            host == "t.me" ||
            host == "telegram.me" ||
            host.endsWith(".telegram.me") ||
            host == "pscp.tv" ||
            host.endsWith(".pscp.tv") ||
            host == "periscope.tv" ||
            host.endsWith(".periscope.tv") ||
            host == "mixcloud.com" ||
            host.endsWith(".mixcloud.com") ||
            host == "tumblr.com" ||
            host.endsWith(".tumblr.com")
    }

    suspend fun extractFallbackAfterYtDlpFailure(
        url: String,
        cookieOverride: String = "",
        userAgentOverride: String = "",
        refererOverride: String = "",
    ): FastExtractResult =
        withContext(Dispatchers.IO) {
            val cleanUrl = url.trim()
            if (cleanUrl.isEmpty()) return@withContext FastExtractResult.None

            val host = extractHost(cleanUrl)
            val ua = userAgentOverride.ifBlank { DESKTOP_USER_AGENT }
            val cookies = resolveCookiesForUrl(cleanUrl, cookieOverride)

            // Never scrape YouTube or YouTube Music as generic web pages or image galleries!
            if (isLikelyYouTubeUrl(cleanUrl)) {
                extractYouTubeMetadataFast(cleanUrl, cookies)?.let {
                    return@withContext FastExtractResult.SingleInfo(it)
                }
                return@withContext FastExtractResult.None
            }

            if (host == "ok.ru" || host.endsWith(".ok.ru") || host == "odnoklassniki.ru" || host.endsWith(".odnoklassniki.ru")) {
                FastShortFormExtractors.extractOkRuFallback(cleanUrl, cookies)?.let {
                    return@withContext it
                }
            }

            // Skip repeating dedicated extractors that already ran right before yt-dlp;
            // only fall back to lightweight generic HTML/OpenGraph media extraction.
            if (!isDedicatedSocialFastHost(cleanUrl)) {
                extractGenericWebMedia(
                    url = cleanUrl,
                    userAgent = ua,
                    cookieHeader = cookies,
                    referer = refererOverride.ifBlank { cleanUrl },
                )?.let { return@withContext it }

                HeadlessWebViewExtractor.loadAndCapture(cleanUrl)?.let { captured ->
                    val capturedVideos =
                        (captured.interceptedVideos + captured.domVideos)
                            .map(::unescapeJsonUrl)
                            .filter { it.startsWith("http") }
                            .distinct()
                    if (capturedVideos.isNotEmpty()) {
                        val primaryVid =
                            capturedVideos.firstOrNull { !it.contains(".m3u8", ignoreCase = true) }
                                ?: capturedVideos.first()
                        val host = extractHost(captured.finalUrl).ifBlank { "Web" }
                        return@withContext FastExtractResult.SingleInfo(
                            VideoInfo(
                                id = captured.finalUrl.hashCode().toUInt().toString(16),
                                title = captured.title.trim().ifBlank { deriveFileTitle(captured.finalUrl, host) },
                                thumbnail = (captured.interceptedImages + captured.domImages).firstOrNull(),
                                originalUrl = captured.finalUrl,
                                webpageUrl = captured.finalUrl,
                                extractorKey = host,
                                ext = if (primaryVid.contains(".m3u8", ignoreCase = true)) "m3u8" else "mp4",
                                vcodec = "avc1",
                                acodec = "mp4a",
                                formats =
                                    capturedVideos.take(4).mapIndexed { idx, vidUrl ->
                                        Format(
                                            formatId = if (idx == 0) "direct" else "alt_$idx",
                                            ext = if (vidUrl.contains(".m3u8", ignoreCase = true)) "m3u8" else "mp4",
                                            url = vidUrl,
                                            vcodec = "avc1",
                                            acodec = "mp4a",
                                        )
                                    },
                            )
                        )
                    }
                    parseGenericWebMediaHtml(
                        finalUrl = captured.finalUrl,
                        html = captured.html,
                        userAgent = captured.userAgent.ifBlank { ua },
                        cookieHeader = captured.cookieHeader.ifBlank { cookies },
                        extraImages = captured.interceptedImages + captured.domImages,
                    )?.let { return@withContext it }
                }
            }

            FastExtractResult.None
        }

    private fun probeDirectMediaUrl(
        url: String,
        ext: String,
        cookieOverride: String,
        userAgentOverride: String,
        refererOverride: String,
    ): VideoInfo? =
        runCatching {
            val ua = userAgentOverride.ifBlank { DESKTOP_USER_AGENT }
            val req =
                Request.Builder()
                    .url(url)
                    .head()
                    .header("User-Agent", ua)
                    .apply {
                        if (cookieOverride.isNotBlank()) header("Cookie", cookieOverride)
                        if (refererOverride.isNotBlank()) header("Referer", refererOverride)
                    }
                    .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val contentLength = resp.header("Content-Length")?.toDoubleOrNull()
                val contentType = resp.header("Content-Type").orEmpty().lowercase(Locale.US)
                if (contentType.startsWith("text/html")) return@runCatching null
                val isAudio =
                    ext in setOf("mp3", "m4a", "opus", "aac", "flac", "wav") ||
                        contentType.startsWith("audio/")
                val host = extractHost(url).ifBlank { "Direct" }
                VideoInfo(
                    id = url.hashCode().toUInt().toString(16),
                    title = deriveFileTitle(url, host),
                    originalUrl = url,
                    webpageUrl = refererOverride.ifBlank { url },
                    extractorKey = host,
                    ext = ext,
                    fileSize = contentLength,
                    vcodec = if (isAudio) "none" else "avc1",
                    acodec = "mp4a",
                    formats =
                        listOf(
                            Format(
                                formatId = "direct",
                                ext = ext,
                                url = url,
                                fileSize = contentLength,
                                vcodec = if (isAudio) "none" else "avc1",
                                acodec = "mp4a",
                            )
                        ),
                )
            }
        }.getOrNull()

    private suspend fun extractTikTokFast(
        url: String,
        cookieOverride: String,
    ): FastExtractResult? {
        val cookies = resolveCookiesForUrl(url, cookieOverride)
        val resolvedUrl = resolveTikTokCanonicalUrl(url)
        return raceFirstNonNull(
            { extractTikTokFromMobileHtml(resolvedUrl, MOBILE_SAFARI_USER_AGENT, cookies) },
            { extractTikTokFromMobileHtml(resolvedUrl, DESKTOP_USER_AGENT, cookies) },
            { extractTikTokViaTikWm(resolvedUrl, fallbackOriginalUrl = url) },
        )
    }

    private fun resolveTikTokCanonicalUrl(url: String): String {
        val host = extractHost(url)
        val isShortLink =
            host == "vm.tiktok.com" ||
                host == "vt.tiktok.com" ||
                url.contains("tiktok.com/t/", ignoreCase = true)
        val unwrapped =
            if (isShortLink) {
                resolveRedirectChainSafely(
                    startUrl = url,
                    userAgent = MOBILE_SAFARI_USER_AGENT,
                    stopIfPathContains = listOf("/login"),
                )
            } else {
                url
            }
        return if (unwrapped.contains("/video/", ignoreCase = true) ||
            unwrapped.contains("/photo/", ignoreCase = true)
        ) {
            unwrapped.substringBefore('?')
        } else {
            unwrapped
        }
    }

    private fun extractTikTokFromMobileHtml(
        url: String,
        userAgent: String,
        cookieHeader: String,
    ): FastExtractResult? =
        runCatching {
            val (finalUrl, html) =
                fetchTextWithFinalUrl(url, userAgent, cookieHeader, "https://www.tiktok.com/")
                    ?: return null
            val jsonStr =
                extractScriptTagJson(html, "__UNIVERSAL_DATA_FOR_REHYDRATION__")
                    ?: extractScriptTagJson(html, "SIGI_STATE")
                    ?: return null
            val root = json.parseToJsonElement(jsonStr).jsonObject

            val itemStruct = findTikTokItemStruct(root) ?: return null
            val authorObj = itemStruct["author"]?.asObjOrNull()
            val author =
                authorObj?.get("uniqueId")?.asStringOrNull()
                    ?: authorObj?.get("nickname")?.asStringOrNull()
                    ?: "TikTok"
            val desc = itemStruct["desc"]?.asStringOrNull()?.trim().orEmpty()

            val imagePost =
                itemStruct["imagePost"]?.asObjOrNull()
                    ?: itemStruct["image_post_info"]?.asObjOrNull()

            if (imagePost != null) {
                val imagesArr = imagePost["images"]?.asArrOrNull() ?: return null
                val slideUrls =
                    imagesArr.mapNotNull { slideEl ->
                        val slideObj = slideEl.asObjOrNull() ?: return@mapNotNull null
                        val urlContainer =
                            slideObj["imageURL"]?.asObjOrNull()
                                ?: slideObj["thumbnail"]?.asObjOrNull()
                                ?: slideObj["display_image"]?.asObjOrNull()
                        val urlList =
                            urlContainer?.get("urlList")?.asArrOrNull()
                                ?: urlContainer?.get("url_list")?.asArrOrNull()
                        pickPreferredImageUrl(
                            urlList?.mapNotNull { it.asStringOrNull()?.takeIf { s -> s.startsWith("http") } }
                                .orEmpty()
                        )
                    }
                if (slideUrls.isNotEmpty()) {
                    val title = desc.ifBlank { "TikTok Photos ($author)" }
                    val musicObj = itemStruct["music"]?.asObjOrNull()
                    val audioUrl = musicObj?.get("playUrl")?.asStringOrNull()?.takeIf { it.startsWith("http") }
                    val audioTitle =
                        musicObj?.get("title")?.asStringOrNull()?.takeIf { it.isNotBlank() }
                            ?: "TikTok Sound"

                    val galleryItems =
                        slideUrls.mapIndexed { idx, imgUrl ->
                            val ext = guessImageExtFromUrl(imgUrl, fallback = "jpg")
                            GalleryMediaItem(
                                id = idx.toString(),
                                mediaUrl = imgUrl,
                                thumbnailUrl = imgUrl,
                                fileExtension = ext,
                                isGif = ext == "gif",
                                refererUrl = finalUrl,
                                cookieHeader = cookieHeader,
                                userAgent = userAgent,
                            )
                        }

                    return@runCatching FastExtractResult.Gallery(
                        MediaGalleryResult(
                            sourceUrl = finalUrl,
                            title = title,
                            author = author,
                            extractorKey = "TikTok",
                            items = galleryItems,
                            optionalAudioUrl = audioUrl,
                            optionalAudioTitle = audioTitle,
                        )
                    )
                }
            }

            // Video post fallback from HTML itemStruct
            val videoObj = itemStruct["video"]?.asObjOrNull()
            val videoUrl =
                videoObj?.get("playAddr")?.asStringOrNull()?.takeIf { it.startsWith("http") }
                    ?: videoObj?.get("downloadAddr")?.asStringOrNull()?.takeIf { it.startsWith("http") }
            if (videoUrl != null) {
                val thumb = videoObj?.get("cover")?.asStringOrNull()?.takeIf { it.startsWith("http") }
                val dur = videoObj?.get("duration")?.asStringOrNull()?.toDoubleOrNull()
                return@runCatching FastExtractResult.SingleInfo(
                    VideoInfo(
                        id = itemStruct["id"]?.asStringOrNull() ?: finalUrl.hashCode().toUInt().toString(16),
                        title = desc.ifBlank { "TikTok ($author)" },
                        uploader = author,
                        thumbnail = thumb,
                        duration = dur,
                        originalUrl = finalUrl,
                        webpageUrl = finalUrl,
                        extractorKey = "TikTok",
                        ext = "mp4",
                        vcodec = "avc1",
                        acodec = "mp4a",
                        formats =
                            listOf(
                                Format(
                                    formatId = "direct",
                                    formatNote = "No Watermark",
                                    ext = "mp4",
                                    url = videoUrl,
                                    vcodec = "avc1",
                                    acodec = "mp4a",
                                )
                            ),
                    )
                )
            }
            null
        }.getOrNull()

    private fun extractTikTokViaTikWm(
        url: String,
        fallbackOriginalUrl: String = url,
    ): FastExtractResult? {
        val candidates =
            listOf(url, fallbackOriginalUrl)
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
        for (targetUrl in candidates) {
            val result = queryTikWmSingleUrl(targetUrl)
            if (result != null) return result
        }
        return null
    }

    private fun queryTikWmSingleUrl(url: String): FastExtractResult? =
        runCatching {
            var root: JSONObject? = null
            for (attempt in 0..1) {
                val endpoint = "https://www.tikwm.com/api/?url=${urlEncodeSafe(url)}&hd=1"
                val req =
                    Request.Builder()
                        .url(endpoint)
                        .get()
                        .header("User-Agent", DESKTOP_USER_AGENT)
                        .header("Accept", "application/json")
                        .build()
                val body =
                    extendedHttpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@use null
                        resp.body?.string()
                    } ?: continue
                val parsed = runCatching { JSONObject(body) }.getOrNull() ?: continue
                val code = parsed.optInt("code", -1)
                if (code == 0) {
                    root = parsed
                    break
                }
                val msg = parsed.optString("msg").lowercase(Locale.US)
                if (attempt == 0 && (code == -1 && (msg.contains("limit") || msg.contains("1 request")))) {
                    Thread.sleep(1150L)
                } else {
                    break
                }
            }
            val validRoot = root ?: return null
            val data = validRoot.optJSONObject("data") ?: return null

            val authorObj = data.optJSONObject("author")
            val author =
                authorObj?.optString("unique_id")?.takeIf { it.isNotBlank() }
                    ?: authorObj?.optString("nickname")?.takeIf { it.isNotBlank() }
                    ?: "TikTok"
            val title = data.optString("title").trim().ifBlank { "TikTok ($author)" }
            val audioUrl =
                (data.optString("music").takeIf { it.startsWith("http") }
                    ?: data.optJSONObject("music_info")?.optString("play")?.takeIf { it.startsWith("http") })
            val audioTitle =
                data.optJSONObject("music_info")?.optString("title")?.takeIf { it.isNotBlank() }
                    ?: "TikTok Sound"

            val imagesArr = data.optJSONArray("images")
            if (imagesArr != null && imagesArr.length() > 0) {
                val galleryItems = mutableListOf<GalleryMediaItem>()
                for (i in 0 until imagesArr.length()) {
                    val imgUrl = imagesArr.optString(i).takeIf { it.startsWith("http") } ?: continue
                    val ext = guessImageExtFromUrl(imgUrl, fallback = "jpg")
                    galleryItems.add(
                        GalleryMediaItem(
                            id = galleryItems.size.toString(),
                            mediaUrl = imgUrl,
                            thumbnailUrl = imgUrl,
                            fileExtension = ext,
                            isGif = ext == "gif",
                            refererUrl = "https://www.tiktok.com/",
                            userAgent = MOBILE_SAFARI_USER_AGENT,
                        )
                    )
                }
                if (galleryItems.isNotEmpty()) {
                    return@runCatching FastExtractResult.Gallery(
                        MediaGalleryResult(
                            sourceUrl = url,
                            title = title,
                            author = author,
                            extractorKey = "TikTok",
                            items = galleryItems,
                            optionalAudioUrl = audioUrl,
                            optionalAudioTitle = audioTitle,
                        )
                    )
                }
            }

            val hdPlay = data.optString("hdplay").takeIf { it.startsWith("http") }
            val sdPlay = data.optString("play").takeIf { it.startsWith("http") }
            val wmPlay = data.optString("wmplay").takeIf { it.startsWith("http") }
            val primaryVideo = hdPlay ?: sdPlay ?: wmPlay ?: return null
            val thumb =
                data.optString("cover").takeIf { it.startsWith("http") }
                    ?: data.optString("origin_cover").takeIf { it.startsWith("http") }
            val duration = data.optDouble("duration", 0.0).takeIf { it > 0.0 }
            val formats = buildList {
                if (hdPlay != null) {
                    add(
                        Format(
                            formatId = "hd",
                            formatNote = "HD",
                            ext = "mp4",
                            url = hdPlay,
                            height = 1080.0,
                            vcodec = "avc1",
                            acodec = "mp4a",
                        )
                    )
                }
                if (sdPlay != null) {
                    add(
                        Format(
                            formatId = "sd",
                            formatNote = "SD",
                            ext = "mp4",
                            url = sdPlay,
                            height = 720.0,
                            vcodec = "avc1",
                            acodec = "mp4a",
                        )
                    )
                }
                if (hdPlay == null && sdPlay == null && wmPlay != null) {
                    add(
                        Format(
                            formatId = "wm",
                            formatNote = "Standard",
                            ext = "mp4",
                            url = wmPlay,
                            height = 720.0,
                            vcodec = "avc1",
                            acodec = "mp4a",
                        )
                    )
                }
            }

            FastExtractResult.SingleInfo(
                VideoInfo(
                    id = data.optString("id").ifBlank { url.hashCode().toUInt().toString(16) },
                    title = title,
                    uploader = author,
                    thumbnail = thumb,
                    duration = duration,
                    originalUrl = url,
                    webpageUrl = url,
                    extractorKey = "TikTok",
                    ext = "mp4",
                    vcodec = "avc1",
                    acodec = "mp4a",
                    formats = formats,
                )
            )
        }.getOrNull()

    private fun pickPreferredImageUrl(urls: List<String>): String? {
        if (urls.isEmpty()) return null
        return urls.firstOrNull { u ->
            val ext = extractPathExtension(u)
            ext == "jpg" || ext == "jpeg" || ext == "png" || ext == "webp"
        } ?: urls.lastOrNull()
    }

    private fun findTikTokItemStruct(root: JsonObject): JsonObject? {
        val defaultScope = root["__DEFAULT_SCOPE__"]?.asObjOrNull()
        if (defaultScope != null) {
            for ((k, v) in defaultScope.entries) {
                if (k.contains("detail", ignoreCase = true)) {
                    val obj = v.asObjOrNull() ?: continue
                    val struct =
                        obj["itemInfo"]?.asObjOrNull()?.get("itemStruct")?.asObjOrNull()
                            ?: obj["itemDetail"]?.asObjOrNull()
                    if (struct != null) return struct
                }
            }
        }
        val itemModule = root["ItemModule"]?.asObjOrNull()
        return itemModule?.values?.firstOrNull()?.asObjOrNull()
    }

    private suspend fun extractPinterest(
        url: String,
        userAgent: String,
        cookieHeader: String,
        allowVideoFallback: Boolean,
    ): FastExtractResult? {
        val fetched = runCatching { fetchTextWithFinalUrl(url, userAgent, cookieHeader, url) }.getOrNull()
        if (fetched != null) {
            parsePinterestPage(
                finalUrl = fetched.first,
                html = fetched.second,
                userAgent = userAgent,
                cookieHeader = cookieHeader,
                allowVideoFallback = allowVideoFallback,
            )?.let { return it }
        }

        // Fallback to Chromium WebView: bypasses pin.it / Pinterest Cloudflare TLS 403 and executes JS hydration
        val captured = HeadlessWebViewExtractor.loadAndCapture(url) ?: return null
        return parsePinterestPage(
            finalUrl = captured.finalUrl,
            html = captured.html,
            userAgent = captured.userAgent.ifBlank { userAgent },
            cookieHeader = captured.cookieHeader.ifBlank { cookieHeader },
            allowVideoFallback = allowVideoFallback,
            extraVideos = captured.interceptedVideos + captured.domVideos,
            extraImages = captured.interceptedImages + captured.domImages,
            fallbackTitle = captured.title,
            fromWebView = true,
        )
    }

    internal fun parsePinterestPage(
        finalUrl: String,
        html: String,
        userAgent: String,
        cookieHeader: String,
        allowVideoFallback: Boolean,
        extraVideos: List<String> = emptyList(),
        extraImages: List<String> = emptyList(),
        fallbackTitle: String = "",
        fromWebView: Boolean = false,
    ): FastExtractResult? =
        runCatching {
            val pwsJson = extractScriptTagJson(html, "__PWS_DATA__")

            val discoveredImages = LinkedHashSet<String>()
            var title =
                extractMetaContent(html, "og:title")
                    ?: fallbackTitle.takeIf { it.isNotBlank() && !it.equals("Pinterest", ignoreCase = true) }
                    ?: "Pinterest Pin"
            var author = "Pinterest"
            var rootObj: JSONObject? = null

            if (pwsJson != null) {
                runCatching {
                    val parsedRoot = JSONObject(pwsJson)
                    rootObj = parsedRoot
                    val pinsObj =
                        parsedRoot.optJSONObject("props")
                            ?.optJSONObject("initialReduxState")
                            ?.optJSONObject("pins")
                    if (pinsObj != null && pinsObj.length() > 0) {
                        val firstKey = pinsObj.keys().next()
                        val pin = pinsObj.optJSONObject(firstKey)
                        if (pin != null) {
                            pin.optString("title").takeIf { it.isNotBlank() }?.let { title = it }
                            pin.optJSONObject("pinner")?.optString("username")
                                ?.takeIf { it.isNotBlank() }
                                ?.let { author = it }
                            val imagesObj = pin.optJSONObject("images")
                            val origUrl =
                                imagesObj?.optJSONObject("orig")?.optString("url")
                                    ?: imagesObj?.optJSONObject("1200x")?.optString("url")
                                    ?: imagesObj?.optJSONObject("736x")?.optString("url")
                            if (!origUrl.isNullOrBlank() && origUrl.startsWith("http")) {
                                discoveredImages.add(upgradePinimgToOriginal(origUrl))
                            }
                        }
                    }
                }
            }

            // Inspect window.__PWS_RELAY_REGISTER_COMPLETED_REQUEST__ for Relay GraphQL pin & carousel data
            Regex("""window\.__PWS_RELAY_REGISTER_COMPLETED_REQUEST__\([^,]+,\s*(\{.*?\})\);""")
                .findAll(html)
                .forEach { match ->
                    runCatching {
                        val obj = JSONObject(match.groupValues[1])
                        val pq = obj.optJSONObject("data")?.optJSONObject("v3GetPinQueryv2")
                        val pinData = pq?.optJSONObject("data")
                        if (pinData != null) {
                            pinData.optString("title").takeIf { it.isNotBlank() }?.let { title = it }
                            pinData.optString("gridTitle").takeIf { it.isNotBlank() && title == "Pinterest Pin" }?.let { title = it }
                            val imagesOrig = pinData.optJSONObject("images_orig")?.optString("url")
                            val images1200 = pinData.optJSONObject("images_1200x")?.optString("url")
                            val images736 = pinData.optJSONObject("images_736x")?.optString("url")
                            val primaryUrl = imagesOrig ?: images1200 ?: images736
                            if (!primaryUrl.isNullOrBlank()) {
                                discoveredImages.add(upgradePinimgToOriginal(primaryUrl))
                            }
                            val carousel = pinData.optJSONObject("carouselData")?.optJSONArray("carouselSlots")
                            if (carousel != null) {
                                for (i in 0 until carousel.length()) {
                                    val slot = carousel.optJSONObject(i) ?: continue
                                    val sUrl =
                                        slot.optJSONObject("images_1200x")?.optString("url")
                                            ?: slot.optJSONObject("images_736x")?.optString("url")
                                            ?: slot.optJSONObject("images_orig")?.optString("url")
                                    if (!sUrl.isNullOrBlank()) {
                                        discoveredImages.add(upgradePinimgToOriginal(sUrl))
                                    }
                                }
                            }
                        }
                    }
                }

            // Always inspect videos (regular video pins, story_pin_data, v.pinimg.com, og:video, WebView intercepted)
            // BEFORE concluding it's an image pin (fixes #15).
            val deepVideos = FastSocialExtractors.extractPinterestVideoUrlsDeep(rootObj, html, finalUrl)
            val discoveredVideos =
                FastSocialExtractors.deduplicatePinterestVideoUrls(
                    (deepVideos + extraVideos)
                        .map(::unescapeJsonUrl)
                        .filter {
                            it.startsWith("http") &&
                                (it.contains(".mp4", ignoreCase = true) ||
                                    it.contains(".m3u8", ignoreCase = true) ||
                                    it.contains("pinimg.com/videos", ignoreCase = true))
                        }
                )
            if (discoveredVideos.isNotEmpty() && !allowVideoFallback) {
                return null
            }

            if (discoveredVideos.size == 1 && allowVideoFallback) {
                val videoStreamUrl = discoveredVideos.first()
                return FastExtractResult.SingleInfo(
                    VideoInfo(
                        id = finalUrl.hashCode().toUInt().toString(16),
                        title = title,
                        uploader = author,
                        thumbnail = discoveredImages.firstOrNull() ?: extraImages.firstOrNull(),
                        originalUrl = finalUrl,
                        webpageUrl = finalUrl,
                        extractorKey = "Pinterest",
                        ext = if (videoStreamUrl.contains(".m3u8", ignoreCase = true)) "m3u8" else "mp4",
                        vcodec = "avc1",
                        acodec = "mp4a",
                        formats =
                            listOf(
                                Format(
                                    formatId = "direct",
                                    ext = if (videoStreamUrl.contains(".m3u8", ignoreCase = true)) "m3u8" else "mp4",
                                    url = videoStreamUrl,
                                    vcodec = "avc1",
                                    acodec = "mp4a",
                                )
                            ),
                    )
                )
            }

            if (discoveredVideos.size > 1 && allowVideoFallback) {
                val galleryItems =
                    discoveredVideos.mapIndexed { idx, vidUrl ->
                        val isHls = vidUrl.contains(".m3u8", ignoreCase = true)
                        GalleryMediaItem(
                            id = idx.toString(),
                            mediaUrl = vidUrl,
                            thumbnailUrl = discoveredImages.firstOrNull() ?: extraImages.firstOrNull() ?: vidUrl,
                            fileExtension = if (isHls) "m3u8" else "mp4",
                            isVideo = true,
                            refererUrl = finalUrl,
                            cookieHeader = cookieHeader,
                            userAgent = userAgent,
                        )
                    }
                return FastExtractResult.Gallery(
                    MediaGalleryResult(
                        sourceUrl = finalUrl,
                        title = title,
                        author = author,
                        extractorKey = "Pinterest",
                        items = galleryItems,
                    )
                )
            }

            if (discoveredVideos.isEmpty() &&
                !fromWebView &&
                FastSocialExtractors.looksLikePinterestVideoPin(rootObj, html)
            ) {
                // Defer to HeadlessWebViewExtractor so dynamic JS video/HLS URLs are captured instead of og:image
                return null
            }

            if (discoveredImages.isEmpty()) {
                val metaImg =
                    extractMetaContent(html, "og:image")
                        ?: extractMetaContent(html, "twitter:image")
                if (!metaImg.isNullOrBlank() && metaImg.startsWith("http") && !isJunkWebImageUrl(metaImg)) {
                    discoveredImages.add(upgradePinimgToOriginal(metaImg))
                }
            }

            if (discoveredImages.isEmpty()) {
                val pinImgPattern = Regex("""https://i\.pinimg\.com/(?:originals|\d+x)/([a-f0-9]{2}/[a-f0-9]{2}/[a-f0-9]{2}/[a-f0-9]{32}\.(?:jpg|png|webp))""")
                pinImgPattern.findAll(html).forEach { m ->
                    val path = m.groupValues[1]
                    discoveredImages.add("https://i.pinimg.com/originals/$path")
                }
            }

            if (discoveredImages.isEmpty() && extraImages.isNotEmpty()) {
                extraImages
                    .map(::unescapeJsonUrl)
                    .filter { img ->
                        val lower = img.lowercase(Locale.US)
                        lower.startsWith("http") &&
                            !isJunkWebImageUrl(img) &&
                            !lower.contains("/75x75") &&
                            !lower.contains("/60x60") &&
                            !lower.contains("/30x30")
                    }
                    .forEach { img -> discoveredImages.add(upgradePinimgToOriginal(img)) }
            }

            if (discoveredImages.isEmpty()) return null

            val items =
                discoveredImages.mapIndexed { index, imgUrl ->
                    val ext = guessImageExtFromUrl(imgUrl, fallback = "jpg")
                    GalleryMediaItem(
                        id = index.toString(),
                        mediaUrl = imgUrl,
                        thumbnailUrl = imgUrl,
                        fileExtension = ext,
                        isGif = ext == "gif",
                        refererUrl = finalUrl,
                        cookieHeader = cookieHeader,
                        userAgent = userAgent,
                    )
                }

            FastExtractResult.Gallery(
                MediaGalleryResult(
                    sourceUrl = finalUrl,
                    title = title,
                    author = author,
                    extractorKey = "Pinterest",
                    items = items,
                )
            )
        }.getOrNull()

    private fun extractBluesky(url: String): FastExtractResult? =
        runCatching {
            val uri = Uri.parse(url)
            val segments = uri.pathSegments
            val profileIdx = segments.indexOf("profile")
            val postIdx = segments.indexOf("post")
            if (profileIdx < 0 || postIdx != profileIdx + 2 || postIdx + 1 >= segments.size) {
                return null
            }
            val actor = segments[profileIdx + 1]
            val rkey = segments[postIdx + 1]

            val did =
                if (actor.startsWith("did:")) {
                    actor
                } else {
                    val resolveUrl =
                        "https://public.api.bsky.app/xrpc/com.atproto.identity.resolveHandle?handle=" +
                            Uri.encode(actor)
                    val resolveBody = fetchTextOnly(resolveUrl, DESKTOP_USER_AGENT) ?: return null
                    JSONObject(resolveBody).optString("did").takeIf { it.startsWith("did:") } ?: return null
                }

            val atUri = "at://$did/app.bsky.feed.post/$rkey"
            val threadUrl =
                "https://public.api.bsky.app/xrpc/app.bsky.feed.getPostThread?uri=" +
                    Uri.encode(atUri) +
                    "&depth=0"
            val threadBody = fetchTextOnly(threadUrl, DESKTOP_USER_AGENT) ?: return null
            val root = JSONObject(threadBody)
            val post = root.optJSONObject("thread")?.optJSONObject("post") ?: return null
            val authorObj = post.optJSONObject("author")
            val author =
                authorObj?.optString("displayName")?.takeIf { it.isNotBlank() }
                    ?: authorObj?.optString("handle")?.takeIf { it.isNotBlank() }
                    ?: actor
            val recordText = post.optJSONObject("record")?.optString("text")?.trim().orEmpty()
            val title = recordText.ifBlank { "Bluesky post by $author" }

            val embed = post.optJSONObject("embed") ?: return null
            val galleryItems = mutableListOf<GalleryMediaItem>()
            collectBlueskyEmbedMedia(embed, url, galleryItems)

            if (galleryItems.isEmpty()) return null
            FastExtractResult.Gallery(
                MediaGalleryResult(
                    sourceUrl = url,
                    title = title,
                    author = author,
                    extractorKey = "Bluesky",
                    items = galleryItems,
                )
            )
        }.getOrNull()

    private fun collectBlueskyEmbedMedia(
        embed: JSONObject,
        pageUrl: String,
        out: MutableList<GalleryMediaItem>,
    ) {
        val type = embed.optString("\$type")
        val imagesArr = embed.optJSONArray("images")
        if (imagesArr != null) {
            for (i in 0 until imagesArr.length()) {
                val imgObj = imagesArr.optJSONObject(i) ?: continue
                val fullsize = imgObj.optString("fullsize").takeIf { it.startsWith("http") } ?: continue
                val thumb = imgObj.optString("thumb").takeIf { it.startsWith("http") } ?: fullsize
                val ratio = imgObj.optJSONObject("aspectRatio")
                val ext = guessImageExtFromUrl(fullsize, fallback = "jpg")
                out.add(
                    GalleryMediaItem(
                        id = out.size.toString(),
                        mediaUrl = fullsize,
                        thumbnailUrl = thumb,
                        fileExtension = ext,
                        isGif = ext == "gif",
                        width = ratio?.optInt("width") ?: 0,
                        height = ratio?.optInt("height") ?: 0,
                        refererUrl = pageUrl,
                        userAgent = DESKTOP_USER_AGENT,
                    )
                )
            }
        }
        if (type.contains("external")) {
            val extObj = embed.optJSONObject("external")
            val extUri = extObj?.optString("uri").orEmpty()
            val thumb = extObj?.optString("thumb").orEmpty()
            val cleanExtUri = extUri.substringBefore('?')
            if (cleanExtUri.endsWith(".gif", ignoreCase = true)) {
                out.add(
                    GalleryMediaItem(
                        id = out.size.toString(),
                        mediaUrl = extUri,
                        thumbnailUrl = thumb.ifBlank { extUri },
                        fileExtension = "gif",
                        isGif = true,
                        refererUrl = pageUrl,
                        userAgent = DESKTOP_USER_AGENT,
                    )
                )
            } else if (cleanExtUri.endsWith(".mp4", ignoreCase = true) && extUri.contains("tenor", ignoreCase = true)) {
                out.add(
                    GalleryMediaItem(
                        id = out.size.toString(),
                        mediaUrl = extUri,
                        thumbnailUrl = thumb.ifBlank { extUri },
                        fileExtension = "mp4",
                        isGif = true,
                        isMotionGif = true,
                        refererUrl = pageUrl,
                        userAgent = DESKTOP_USER_AGENT,
                    )
                )
            }
        }
        embed.optJSONObject("media")?.let { nested ->
            collectBlueskyEmbedMedia(nested, pageUrl, out)
        }
    }

    private fun extractTwitterX(
        url: String,
        userAgent: String,
        cookieHeader: String,
        allowVideoFallback: Boolean,
    ): FastExtractResult? =
        runCatching {
            val tweetId =
                Regex("""/status(?:es)?/(\d+)""").find(url)?.groupValues?.getOrNull(1)
                    ?: return null
            val token = computeTwitterSyndicationToken(tweetId)
            val endpoint =
                "https://cdn.syndication.twimg.com/tweet-result?id=$tweetId&lang=en&token=$token"
            val body = fetchTextOnly(endpoint, userAgent) ?: return null
            val obj = JSONObject(body)

            val userObj = obj.optJSONObject("user")
            val author =
                userObj?.optString("screen_name")?.takeIf { it.isNotBlank() }?.let { "@$it" }
                    ?: userObj?.optString("name")?.takeIf { it.isNotBlank() }
                    ?: "X"
            val text = obj.optString("text").trim()
            val title = text.ifBlank { "Post by $author" }

            val mediaDetails = obj.optJSONArray("mediaDetails")
            val items = mutableListOf<GalleryMediaItem>()
            var hasPureVideo = false
            var bestVideoUrl: String? = null
            var bestVideoThumb: String? = null

            if (mediaDetails != null) {
                for (i in 0 until mediaDetails.length()) {
                    val m = mediaDetails.optJSONObject(i) ?: continue
                    val mType = m.optString("type")
                    val baseImg = m.optString("media_url_https")
                    when (mType) {
                        "photo" -> {
                            if (baseImg.startsWith("http")) {
                                val origUrl = withTwitterOrigQuery(baseImg)
                                val ext = guessImageExtFromUrl(baseImg, fallback = "jpg")
                                items.add(
                                    GalleryMediaItem(
                                        id = items.size.toString(),
                                        mediaUrl = origUrl,
                                        thumbnailUrl = baseImg,
                                        fileExtension = ext,
                                        isGif = ext == "gif",
                                        refererUrl = url,
                                        cookieHeader = cookieHeader,
                                        userAgent = userAgent,
                                    )
                                )
                            }
                        }
                        "animated_gif" -> {
                            val mp4Url = pickBestTwitterMp4Variant(m.optJSONObject("video_info"))
                            if (mp4Url != null) {
                                items.add(
                                    GalleryMediaItem(
                                        id = items.size.toString(),
                                        mediaUrl = mp4Url,
                                        thumbnailUrl = baseImg.ifBlank { mp4Url },
                                        fileExtension = "mp4",
                                        isGif = true,
                                        isMotionGif = true,
                                        refererUrl = url,
                                        cookieHeader = cookieHeader,
                                        userAgent = userAgent,
                                    )
                                )
                            }
                        }
                        "video" -> {
                            hasPureVideo = true
                            val mp4Url = pickBestTwitterMp4Variant(m.optJSONObject("video_info"))
                            if (mp4Url != null && bestVideoUrl == null) {
                                bestVideoUrl = mp4Url
                                bestVideoThumb = baseImg.takeIf { it.startsWith("http") }
                            }
                        }
                    }
                }
            }

            if (items.isEmpty()) {
                val photos = obj.optJSONArray("photos")
                if (photos != null) {
                    for (i in 0 until photos.length()) {
                        val p = photos.optJSONObject(i) ?: continue
                        val rawUrl = p.optString("url").takeIf { it.startsWith("http") } ?: continue
                        val ext = guessImageExtFromUrl(rawUrl, fallback = "jpg")
                        items.add(
                            GalleryMediaItem(
                                id = items.size.toString(),
                                mediaUrl = withTwitterOrigQuery(rawUrl),
                                thumbnailUrl = rawUrl,
                                fileExtension = ext,
                                refererUrl = url,
                                userAgent = userAgent,
                            )
                        )
                    }
                }
            }

            if (hasPureVideo && items.isEmpty()) {
                if (!allowVideoFallback || bestVideoUrl == null) return null
                return FastExtractResult.SingleInfo(
                    VideoInfo(
                        id = tweetId,
                        title = title,
                        uploader = author,
                        thumbnail = bestVideoThumb,
                        originalUrl = url,
                        webpageUrl = url,
                        extractorKey = "Twitter",
                        ext = "mp4",
                        vcodec = "avc1",
                        acodec = "mp4a",
                        formats =
                            listOf(
                                Format(
                                    formatId = "direct",
                                    ext = "mp4",
                                    url = bestVideoUrl,
                                    vcodec = "avc1",
                                    acodec = "mp4a",
                                )
                            ),
                    )
                )
            }

            if (hasPureVideo && items.isNotEmpty() && bestVideoUrl != null) {
                items.add(
                    GalleryMediaItem(
                        id = items.size.toString(),
                        mediaUrl = bestVideoUrl,
                        thumbnailUrl = bestVideoThumb ?: bestVideoUrl,
                        fileExtension = "mp4",
                        isVideo = true,
                        refererUrl = url,
                        cookieHeader = cookieHeader,
                        userAgent = userAgent,
                    )
                )
            }

            if (items.isEmpty()) return null
            FastExtractResult.Gallery(
                MediaGalleryResult(
                    sourceUrl = url,
                    title = title,
                    author = author,
                    extractorKey = "Twitter",
                    items = items,
                )
            )
        }.getOrNull()

    private suspend fun extractInstagramOrThreads(
        url: String,
        userAgent: String,
        cookieHeader: String,
        allowVideoFallback: Boolean,
    ): FastExtractResult? {
        val isThreads =
            url.contains("threads.net", ignoreCase = true) ||
                url.contains("threads.com", ignoreCase = true)
        val cleanUrl = url.substringBefore('?').trimEnd('/')
        val shortcode =
            Regex("""/(?:p|reel|reels|tv)/([A-Za-z0-9_-]+)""")
                .find(cleanUrl)
                ?.groupValues
                ?.getOrNull(1)

        val fastResult =
            if (!isThreads && shortcode != null) {
                raceFirstNonNull(
                    { extractInstagramFromEmbedHtml(url, cleanUrl, userAgent, cookieHeader, allowVideoFallback) },
                    { FastSocialExtractors.extractInstagramViaApiA1(url, cleanUrl, shortcode, cookieHeader, allowVideoFallback) },
                    { extractInstagramViaGraphQL(url, shortcode, cookieHeader, allowVideoFallback) },
                )
            } else {
                extractInstagramFromEmbedHtml(url, cleanUrl, userAgent, cookieHeader, allowVideoFallback)
            }
        if (fastResult != null) return fastResult

        // Fallback to Chromium WebView if OkHttp was blocked/gated
        val captured = HeadlessWebViewExtractor.loadAndCapture(cleanUrl) ?: return null
        if (!isThreads) {
            extractInstagramMediaFromEmbedContextJson(
                html = captured.html,
                sourceUrl = url,
                allowVideoFallback = allowVideoFallback,
            )?.let { return it }
        }
        val videos =
            (captured.interceptedVideos + captured.domVideos)
                .map(::unescapeJsonUrl)
                .filter { it.startsWith("http") }
                .distinct()
        val images =
            (captured.interceptedImages + captured.domImages)
                .map(::unescapeJsonUrl)
                .filter { it.startsWith("http") && !isInstagramAvatarOrUi(it) }
                .distinct()
        val extractorKey = if (isThreads) "Threads" else "Instagram"
        val title = captured.title.trim().ifBlank { "$extractorKey post" }
        if (videos.size == 1 && images.isEmpty() && allowVideoFallback) {
            val vidUrl = videos.first()
            return FastExtractResult.SingleInfo(
                VideoInfo(
                    id = cleanUrl.hashCode().toUInt().toString(16),
                    title = title,
                    originalUrl = url,
                    webpageUrl = url,
                    extractorKey = extractorKey,
                    ext = "mp4",
                    vcodec = "avc1",
                    acodec = "mp4a",
                    formats = listOf(Format(formatId = "direct", ext = "mp4", url = vidUrl, vcodec = "avc1", acodec = "mp4a")),
                )
            )
        }
        val items = mutableListOf<GalleryMediaItem>()
        images.forEach { imgUrl ->
            val ext = guessImageExtFromUrl(imgUrl, fallback = "jpg")
            items.add(
                GalleryMediaItem(
                    id = items.size.toString(),
                    mediaUrl = imgUrl,
                    thumbnailUrl = imgUrl,
                    fileExtension = ext,
                    isGif = ext == "gif",
                    refererUrl = captured.finalUrl,
                    cookieHeader = captured.cookieHeader,
                    userAgent = captured.userAgent,
                )
            )
        }
        if (allowVideoFallback) {
            videos.forEach { vidUrl ->
                items.add(
                    GalleryMediaItem(
                        id = items.size.toString(),
                        mediaUrl = vidUrl,
                        thumbnailUrl = images.firstOrNull() ?: vidUrl,
                        fileExtension = "mp4",
                        isVideo = true,
                        refererUrl = captured.finalUrl,
                        cookieHeader = captured.cookieHeader,
                        userAgent = captured.userAgent,
                    )
                )
            }
        }
        if (items.isEmpty()) return null
        return FastExtractResult.Gallery(
            MediaGalleryResult(
                sourceUrl = url,
                title = title,
                author = extractorKey,
                extractorKey = extractorKey,
                items = items,
            )
        )
    }

    private fun extractInstagramViaGraphQL(
        sourceUrl: String,
        shortcode: String,
        cookieHeader: String,
        allowVideoFallback: Boolean,
    ): FastExtractResult? {
        val docIds =
            if (cookieHeader.isNotBlank()) {
                listOf("24368985919464652", "8845758582119845")
            } else {
                listOf("8845758582119845")
            }
        val variablesEncoded = urlEncodeSafe("""{"shortcode":"$shortcode"}""")
        for (docId in docIds) {
            val parsed =
                runCatching {
                    val formBody =
                        "variables=$variablesEncoded&doc_id=$docId"
                            .toRequestBody("application/x-www-form-urlencoded".toMediaType())
                    val req =
                        Request.Builder()
                            .url("https://www.instagram.com/graphql/query")
                            .post(formBody)
                            .header("User-Agent", DESKTOP_USER_AGENT)
                            .header("X-IG-App-ID", "936619743392459")
                            .header("Accept", "application/json")
                            .header("Referer", "https://www.instagram.com/")
                            .apply { if (cookieHeader.isNotBlank()) header("Cookie", cookieHeader) }
                            .build()
                    val body =
                        httpClient.newCall(req).execute().use { resp ->
                            if (!resp.isSuccessful) return@runCatching null
                            resp.body?.string()
                        } ?: return@runCatching null
                    val data = JSONObject(body).optJSONObject("data") ?: return@runCatching null
                    val media =
                        data.optJSONObject("xdt_shortcode_media")
                            ?: data.optJSONObject("shortcode_media")
                            ?: return@runCatching null

                    val owner = media.optJSONObject("owner")?.optString("username")?.takeIf { it.isNotBlank() }
                        ?: "Instagram"
                    val caption =
                        media.optJSONObject("edge_media_to_caption")
                            ?.optJSONArray("edges")
                            ?.optJSONObject(0)
                            ?.optJSONObject("node")
                            ?.optString("text")
                            ?.trim()
                            .orEmpty()
                    val title = caption.take(80).ifBlank { "Instagram ($owner)" }

                    val galleryItems = mutableListOf<GalleryMediaItem>()
                    val sidecarEdges =
                        media.optJSONObject("edge_sidecar_to_children")?.optJSONArray("edges")
                    if (sidecarEdges != null && sidecarEdges.length() > 0) {
                        for (i in 0 until sidecarEdges.length()) {
                            val node = sidecarEdges.optJSONObject(i)?.optJSONObject("node") ?: continue
                            val isVid = node.optBoolean("is_video", false)
                            val videoUrl = node.optString("video_url").takeIf { it.startsWith("http") }
                            val displayUrl = node.optString("display_url").takeIf { it.startsWith("http") }
                            if (isVid && videoUrl != null) {
                                galleryItems.add(
                                    GalleryMediaItem(
                                        id = galleryItems.size.toString(),
                                        mediaUrl = videoUrl,
                                        thumbnailUrl = displayUrl ?: videoUrl,
                                        fileExtension = "mp4",
                                        isVideo = true,
                                        refererUrl = "https://www.instagram.com/",
                                        userAgent = DESKTOP_USER_AGENT,
                                    )
                                )
                            } else if (displayUrl != null) {
                                val ext = guessImageExtFromUrl(displayUrl, fallback = "jpg")
                                galleryItems.add(
                                    GalleryMediaItem(
                                        id = galleryItems.size.toString(),
                                        mediaUrl = displayUrl,
                                        thumbnailUrl = displayUrl,
                                        fileExtension = ext,
                                        isGif = ext == "gif",
                                        refererUrl = "https://www.instagram.com/",
                                        userAgent = DESKTOP_USER_AGENT,
                                    )
                                )
                            }
                        }
                    }

                    if (galleryItems.isNotEmpty()) {
                        return@runCatching FastExtractResult.Gallery(
                            MediaGalleryResult(
                                sourceUrl = sourceUrl,
                                title = title,
                                author = owner,
                                extractorKey = "Instagram",
                                items = galleryItems,
                            )
                        )
                    }

                    val isVideo = media.optBoolean("is_video", false)
                    val videoUrl = media.optString("video_url").takeIf { it.startsWith("http") }
                    val displayUrl = media.optString("display_url").takeIf { it.startsWith("http") }

                    if (isVideo && videoUrl != null) {
                        if (!allowVideoFallback) return@runCatching null
                        return@runCatching FastExtractResult.SingleInfo(
                            VideoInfo(
                                id = shortcode,
                                title = title,
                                uploader = owner,
                                thumbnail = displayUrl,
                                originalUrl = sourceUrl,
                                webpageUrl = sourceUrl,
                                extractorKey = "Instagram",
                                ext = "mp4",
                                vcodec = "avc1",
                                acodec = "mp4a",
                                formats =
                                    listOf(
                                        Format(
                                            formatId = "direct",
                                            ext = "mp4",
                                            url = videoUrl,
                                            vcodec = "avc1",
                                            acodec = "mp4a",
                                        )
                                    ),
                            )
                        )
                    }

                    if (displayUrl != null) {
                        val ext = guessImageExtFromUrl(displayUrl, fallback = "jpg")
                        return@runCatching FastExtractResult.Gallery(
                            MediaGalleryResult(
                                sourceUrl = sourceUrl,
                                title = title,
                                author = owner,
                                extractorKey = "Instagram",
                                items =
                                    listOf(
                                        GalleryMediaItem(
                                            id = "0",
                                            mediaUrl = displayUrl,
                                            thumbnailUrl = displayUrl,
                                            fileExtension = ext,
                                            isGif = ext == "gif",
                                            refererUrl = "https://www.instagram.com/",
                                            userAgent = DESKTOP_USER_AGENT,
                                        )
                                    ),
                            )
                        )
                    }
                    null
                }.getOrNull()
            if (parsed != null) return parsed
        }
        return null
    }

    private fun extractInstagramFromEmbedHtml(
        url: String,
        cleanUrl: String,
        userAgent: String,
        cookieHeader: String,
        allowVideoFallback: Boolean,
    ): FastExtractResult? =
        runCatching {
            val isThreads =
                url.contains("threads.net", ignoreCase = true) ||
                    url.contains("threads.com", ignoreCase = true)
            val embedUrl =
                if (!isThreads && (cleanUrl.contains("/p/") || cleanUrl.contains("/reel/"))) {
                    "$cleanUrl/embed/captioned/"
                } else {
                    cleanUrl
                }

            val html =
                fetchTextOnly(embedUrl, MOBILE_SAFARI_USER_AGENT, cookieHeader, "https://www.instagram.com/")
                    ?: (if (embedUrl != cleanUrl) fetchTextOnly(cleanUrl, userAgent, cookieHeader, cleanUrl) else null)
                    ?: return null

            if (!isThreads) {
                extractInstagramMediaFromEmbedContextJson(
                    html = html,
                    sourceUrl = url,
                    allowVideoFallback = allowVideoFallback,
                )?.let { return@runCatching it }
            }

            val imageUrls = LinkedHashSet<String>()
            val videoUrls = LinkedHashSet<String>()

            // Collect unescaped OR single-escaped display_url & video_url anywhere in embed JSON blocks
            val displayUrlRegex = Regex("""\\?"display_url\\?"\s*:\s*\\?"(https?:(?:[^"\\]|\\(?!"))+)\\?"""")
            displayUrlRegex.findAll(html).forEach { match ->
                val raw = unescapeJsonUrl(match.groupValues[1])
                if (raw.startsWith("http") && !isInstagramAvatarOrUi(raw)) {
                    imageUrls.add(raw)
                }
            }

            val videoUrlRegex = Regex("""\\?"video_url\\?"\s*:\s*\\?"(https?:(?:[^"\\]|\\(?!"))+)\\?"""")
            videoUrlRegex.findAll(html).forEach { match ->
                val raw = unescapeJsonUrl(match.groupValues[1])
                if (raw.startsWith("http")) {
                    videoUrls.add(raw)
                }
            }

            // Order-independent EmbeddedMediaImage parsing (<img ... class="...EmbeddedMediaImage..." ... src="...">)
            val imgTagRegex = Regex("""<img\b([^>]+)>""", RegexOption.IGNORE_CASE)
            val srcAttrRegex = Regex("""\bsrc=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            imgTagRegex.findAll(html).forEach { tagMatch ->
                val attrs = tagMatch.groupValues[1]
                if (attrs.contains("EmbeddedMediaImage", ignoreCase = true) ||
                    attrs.contains("cdninstagram.com", ignoreCase = true) ||
                    attrs.contains("fbcdn.net", ignoreCase = true)
                ) {
                    val src = srcAttrRegex.find(attrs)?.groupValues?.getOrNull(1)?.let(::decodeHtmlEntities)
                    if (!src.isNullOrBlank() && src.startsWith("http") && !isInstagramAvatarOrUi(src)) {
                        imageUrls.add(src)
                    }
                }
            }

            if (imageUrls.isEmpty() && videoUrls.isEmpty()) {
                val ogVideo = extractMetaContent(html, "og:video")
                if (!ogVideo.isNullOrBlank() && ogVideo.startsWith("http")) {
                    videoUrls.add(ogVideo)
                }
                val ogImg = extractMetaContent(html, "og:image")
                if (!ogImg.isNullOrBlank() && ogImg.startsWith("http") && !isInstagramAvatarOrUi(ogImg)) {
                    imageUrls.add(ogImg)
                }
            }

            if (videoUrls.size == 1 && imageUrls.isEmpty()) {
                if (!allowVideoFallback) return null
                val vidUrl = videoUrls.first()
                return@runCatching FastExtractResult.SingleInfo(
                    VideoInfo(
                        id = cleanUrl.hashCode().toUInt().toString(16),
                        title = extractMetaContent(html, "og:title") ?: "Instagram Video",
                        originalUrl = url,
                        webpageUrl = url,
                        extractorKey = if (isThreads) "Threads" else "Instagram",
                        ext = "mp4",
                        vcodec = "avc1",
                        acodec = "mp4a",
                        formats =
                            listOf(
                                Format(
                                    formatId = "direct",
                                    ext = "mp4",
                                    url = vidUrl,
                                    vcodec = "avc1",
                                    acodec = "mp4a",
                                )
                            ),
                    )
                )
            }

            if (imageUrls.isEmpty() && videoUrls.isEmpty()) return null

            val title =
                extractMetaContent(html, "og:title")
                    ?.takeIf { it.isNotBlank() }
                    ?: if (isThreads) "Threads post" else "Instagram post"
            val extractorKey = if (isThreads) "Threads" else "Instagram"

            val items = mutableListOf<GalleryMediaItem>()
            imageUrls.forEach { imgUrl ->
                val ext = guessImageExtFromUrl(imgUrl, fallback = "jpg")
                items.add(
                    GalleryMediaItem(
                        id = items.size.toString(),
                        mediaUrl = imgUrl,
                        thumbnailUrl = imgUrl,
                        fileExtension = ext,
                        isGif = ext == "gif",
                        refererUrl = "https://www.instagram.com/",
                        userAgent = MOBILE_SAFARI_USER_AGENT,
                    )
                )
            }
            videoUrls.forEach { vidUrl ->
                items.add(
                    GalleryMediaItem(
                        id = items.size.toString(),
                        mediaUrl = vidUrl,
                        thumbnailUrl = imageUrls.firstOrNull() ?: vidUrl,
                        fileExtension = "mp4",
                        isVideo = true,
                        refererUrl = "https://www.instagram.com/",
                        userAgent = MOBILE_SAFARI_USER_AGENT,
                    )
                )
            }

            FastExtractResult.Gallery(
                MediaGalleryResult(
                    sourceUrl = url,
                    title = title,
                    author = extractorKey,
                    extractorKey = extractorKey,
                    items = items,
                )
            )
        }.getOrNull()

    internal fun parseInstagramContextJson(html: String): JsonObject? {
        val marker = "\"contextJSON\":"
        var searchIdx = 0
        while (true) {
            val idx = html.indexOf(marker, startIndex = searchIdx)
            if (idx < 0) return null
            var quoteStart = idx + marker.length
            while (quoteStart < html.length && html[quoteStart].isWhitespace()) {
                quoteStart++
            }
            if (quoteStart >= html.length || html[quoteStart] != '"') {
                searchIdx = idx + marker.length
                continue
            }
            var cursor = quoteStart + 1
            var escaped = false
            while (cursor < html.length) {
                val c = html[cursor]
                if (escaped) {
                    escaped = false
                } else if (c == '\\') {
                    escaped = true
                } else if (c == '"') {
                    break
                }
                cursor++
            }
            if (cursor < html.length && html[cursor] == '"') {
                val rawStringLiteral = html.substring(quoteStart, cursor + 1)
                val parsed =
                    runCatching {
                        val decodedStr = json.decodeFromString<String>(rawStringLiteral)
                        json.parseToJsonElement(decodedStr).jsonObject
                    }.getOrNull()
                if (parsed != null && (parsed.containsKey("gql_data") || parsed.containsKey("context"))) {
                    return parsed
                }
            }
            searchIdx = cursor + 1
        }
    }

    internal fun extractInstagramMediaFromEmbedContextJson(
        html: String,
        sourceUrl: String,
        allowVideoFallback: Boolean,
    ): FastExtractResult? {
        val contextObj = parseInstagramContextJson(html) ?: return null
        val gqlData = contextObj["gql_data"]?.asObjOrNull() ?: return null
        val media =
            gqlData["shortcode_media"]?.asObjOrNull()
                ?: gqlData["xdt_shortcode_media"]?.asObjOrNull()
                ?: return null

        val shortcode =
            media["shortcode"]?.asStringOrNull()?.takeIf { it.isNotBlank() }
                ?: sourceUrl.hashCode().toUInt().toString(16)
        val owner =
            media["owner"]?.asObjOrNull()?.get("username")?.asStringOrNull()?.takeIf { it.isNotBlank() }
                ?: "Instagram"
        val caption =
            media["edge_media_to_caption"]
                ?.asObjOrNull()
                ?.get("edges")
                ?.asArrOrNull()
                ?.firstOrNull()
                ?.asObjOrNull()
                ?.get("node")
                ?.asObjOrNull()
                ?.get("text")
                ?.asStringOrNull()
                ?.trim()
                .orEmpty()
        val title = caption.take(80).ifBlank { "Instagram ($owner)" }

        val sidecarEdges =
            media["edge_sidecar_to_children"]
                ?.asObjOrNull()
                ?.get("edges")
                ?.asArrOrNull()
        if (sidecarEdges != null && sidecarEdges.isNotEmpty()) {
            val galleryItems = mutableListOf<GalleryMediaItem>()
            for (edgeEl in sidecarEdges) {
                val node = edgeEl.asObjOrNull()?.get("node")?.asObjOrNull() ?: continue
                val isVid = (node["is_video"] as? JsonPrimitive)?.booleanOrNull == true
                val videoUrl = node["video_url"]?.asStringOrNull()?.takeIf { it.startsWith("http") }
                val displayUrl = node["display_url"]?.asStringOrNull()?.takeIf { it.startsWith("http") }
                if (isVid && videoUrl != null) {
                    galleryItems.add(
                        GalleryMediaItem(
                            id = galleryItems.size.toString(),
                            mediaUrl = videoUrl,
                            thumbnailUrl = displayUrl ?: videoUrl,
                            fileExtension = "mp4",
                            isVideo = true,
                            refererUrl = "https://www.instagram.com/",
                            userAgent = MOBILE_SAFARI_USER_AGENT,
                        )
                    )
                } else if (displayUrl != null && !isInstagramAvatarOrUi(displayUrl)) {
                    val ext = guessImageExtFromUrl(displayUrl, fallback = "jpg")
                    galleryItems.add(
                        GalleryMediaItem(
                            id = galleryItems.size.toString(),
                            mediaUrl = displayUrl,
                            thumbnailUrl = displayUrl,
                            fileExtension = ext,
                            isGif = ext == "gif",
                            refererUrl = "https://www.instagram.com/",
                            userAgent = MOBILE_SAFARI_USER_AGENT,
                        )
                    )
                }
            }
            if (galleryItems.isNotEmpty()) {
                return FastExtractResult.Gallery(
                    MediaGalleryResult(
                        sourceUrl = sourceUrl,
                        title = title,
                        author = owner,
                        extractorKey = "Instagram",
                        items = galleryItems,
                    )
                )
            }
        }

        val isVideo = (media["is_video"] as? JsonPrimitive)?.booleanOrNull == true
        val videoUrl = media["video_url"]?.asStringOrNull()?.takeIf { it.startsWith("http") }
        val displayUrl = media["display_url"]?.asStringOrNull()?.takeIf { it.startsWith("http") }

        if (isVideo && videoUrl != null) {
            if (!allowVideoFallback) return null
            return FastExtractResult.SingleInfo(
                VideoInfo(
                    id = shortcode,
                    title = title,
                    uploader = owner,
                    thumbnail = displayUrl,
                    originalUrl = sourceUrl,
                    webpageUrl = sourceUrl,
                    extractorKey = "Instagram",
                    ext = "mp4",
                    vcodec = "avc1",
                    acodec = "mp4a",
                    formats =
                        listOf(
                            Format(
                                formatId = "direct",
                                ext = "mp4",
                                url = videoUrl,
                                vcodec = "avc1",
                                acodec = "mp4a",
                            )
                        ),
                )
            )
        }

        if (displayUrl != null && !isInstagramAvatarOrUi(displayUrl)) {
            val ext = guessImageExtFromUrl(displayUrl, fallback = "jpg")
            return FastExtractResult.Gallery(
                MediaGalleryResult(
                    sourceUrl = sourceUrl,
                    title = title,
                    author = owner,
                    extractorKey = "Instagram",
                    items =
                        listOf(
                            GalleryMediaItem(
                                id = "0",
                                mediaUrl = displayUrl,
                                thumbnailUrl = displayUrl,
                                fileExtension = ext,
                                isGif = ext == "gif",
                                refererUrl = "https://www.instagram.com/",
                                userAgent = MOBILE_SAFARI_USER_AGENT,
                            )
                        ),
                )
            )
        }

        return null
    }

    private suspend fun extractRedditFast(
        url: String,
        userAgent: String,
        cookieHeader: String,
    ): FastExtractResult? =
        runCatching {
            val host = extractHost(url)
            if (host == "i.redd.it") {
                val ext = guessImageExtFromUrl(url, fallback = "jpg")
                return@runCatching FastExtractResult.Gallery(
                    MediaGalleryResult(
                        sourceUrl = url,
                        title = deriveFileTitle(url, "Reddit"),
                        author = "Reddit",
                        extractorKey = "Reddit",
                        items =
                            listOf(
                                GalleryMediaItem(
                                    id = "0",
                                    mediaUrl = url,
                                    thumbnailUrl = url,
                                    fileExtension = ext,
                                    isGif = ext == "gif",
                                    refererUrl = "https://www.reddit.com/",
                                    userAgent = userAgent,
                                )
                            ),
                    )
                )
            }

            // Resolve short links (/r/.../s/..., redd.it/...) first without triggering tracking domains
            val resolvedUrl =
                if (host == "redd.it" || url.contains("/s/", ignoreCase = true)) {
                    resolveRedirectChainSafely(
                        startUrl = url,
                        userAgent = DESKTOP_USER_AGENT,
                        stopIfPathContains = listOf("/comments/"),
                    )
                } else {
                    url
                }

            val cleanPathUrl =
                resolvedUrl.substringBefore('?')
                    .trimEnd('/')
                    .replace("://old.reddit.com", "://www.reddit.com")
                    .replace("://reddit.com", "://www.reddit.com")
                    .replace("://m.reddit.com", "://www.reddit.com")

            var postData = fetchRedditPostJson(cleanPathUrl, DESKTOP_USER_AGENT, cookieHeader)

            if (postData == null) {
                // HTML fallback for Shreddit (<shreddit-post>, <gallery-carousel>, packaged-media-json)
                val htmlUrls =
                    listOf(
                        cleanPathUrl,
                        cleanPathUrl.replace("://www.reddit.com", "://old.reddit.com"),
                    ).distinct()
                for (htmlTarget in htmlUrls) {
                    val html = fetchTextOnly(htmlTarget, DESKTOP_USER_AGENT, cookieHeader, "https://www.reddit.com/")
                    if (!html.isNullOrBlank()) {
                        extractRedditFromHtml(html, cleanPathUrl, userAgent)?.let { return@runCatching it }
                    }
                }

                // Real WebView fallback when Reddit blocks OkHttp with HTTP 403 / WAF / TLS challenges
                val captured = HeadlessWebViewExtractor.loadAndCapture(resolvedUrl)
                if (captured != null) {
                    val capturedCleanUrl =
                        captured.finalUrl
                            .ifBlank { cleanPathUrl }
                            .substringBefore('?')
                            .trimEnd('/')
                            .replace("://old.reddit.com", "://www.reddit.com")
                            .replace("://reddit.com", "://www.reddit.com")
                            .replace("://m.reddit.com", "://www.reddit.com")

                    val mergedCookies =
                        listOf(cookieHeader, captured.cookieHeader)
                            .filter { it.isNotBlank() }
                            .joinToString("; ")
                    val effectiveUa = captured.userAgent.ifBlank { userAgent }

                    extractRedditFromCapturedPage(
                        captured = captured,
                        fallbackUrl = capturedCleanUrl,
                        defaultUserAgent = effectiveUa,
                    )?.let { return@runCatching it }

                    if (captured.cookieHeader.isNotBlank() || captured.userAgent.isNotBlank()) {
                        postData = fetchRedditPostJson(capturedCleanUrl, effectiveUa, mergedCookies)
                    }
                }
                if (postData == null) {
                    return@runCatching null
                }
            }

            // Follow crosspost if current wrapper has no media directly
            val effectivePost =
                if (!postData.has("media_metadata") &&
                    !postData.optBoolean("is_video", false) &&
                    postData.optJSONArray("crosspost_parent_list")?.length() ?: 0 > 0
                ) {
                    postData.optJSONArray("crosspost_parent_list")?.optJSONObject(0) ?: postData
                } else {
                    postData
                }

            val title = effectivePost.optString("title").trim().ifBlank { "Reddit Post" }
            val author =
                effectivePost.optString("author").takeIf { it.isNotBlank() }?.let { "u/$it" }
                    ?: "Reddit"
            val galleryItems = mutableListOf<GalleryMediaItem>()

            // 1. Multi-image / GIF Reddit Gallery
            val mediaMeta = effectivePost.optJSONObject("media_metadata")
            val galleryOrder = effectivePost.optJSONObject("gallery_data")?.optJSONArray("items")
            if (mediaMeta != null && galleryOrder != null && galleryOrder.length() > 0) {
                for (i in 0 until galleryOrder.length()) {
                    val mediaId = galleryOrder.optJSONObject(i)?.optString("media_id") ?: continue
                    val entry = mediaMeta.optJSONObject(mediaId) ?: continue
                    val s = entry.optJSONObject("s") ?: continue
                    val gifUrl = s.optString("gif").takeIf { it.startsWith("http") }
                    val imgUrl = s.optString("u").takeIf { it.startsWith("http") }
                    val mp4Url = s.optString("mp4").takeIf { it.startsWith("http") }
                    val pickedUrl = gifUrl ?: imgUrl ?: mp4Url ?: continue
                    val ext =
                        when {
                            gifUrl != null -> "gif"
                            mp4Url != null && imgUrl == null -> "mp4"
                            else -> guessImageExtFromUrl(pickedUrl, fallback = "jpg")
                        }
                    galleryItems.add(
                        GalleryMediaItem(
                            id = galleryItems.size.toString(),
                            mediaUrl = pickedUrl,
                            thumbnailUrl = imgUrl ?: pickedUrl,
                            fileExtension = ext,
                            isGif = ext == "gif" || (gifUrl == null && mp4Url != null && imgUrl == null),
                            refererUrl = "https://www.reddit.com/",
                            userAgent = userAgent,
                        )
                    )
                }
            }

            if (galleryItems.isNotEmpty()) {
                return@runCatching FastExtractResult.Gallery(
                    MediaGalleryResult(
                        sourceUrl = resolvedUrl,
                        title = title,
                        author = author,
                        extractorKey = "Reddit",
                        items = galleryItems,
                    )
                )
            }

            // 2. Reddit hosted video (v.redd.it) -> SingleInfo with HLS + direct fallback URL
            val redditVideo =
                effectivePost.optJSONObject("secure_media")?.optJSONObject("reddit_video")
                    ?: effectivePost.optJSONObject("media")?.optJSONObject("reddit_video")
            if (redditVideo != null) {
                val hlsUrl = redditVideo.optString("hls_url").takeIf { it.startsWith("http") }
                val fallbackUrl = redditVideo.optString("fallback_url").takeIf { it.startsWith("http") }
                val videoStream = hlsUrl ?: fallbackUrl
                if (videoStream != null) {
                    val isGifVideo = redditVideo.optBoolean("is_gif", false)
                    val height = redditVideo.optDouble("height", 0.0).takeIf { it > 0.0 }
                    val width = redditVideo.optDouble("width", 0.0).takeIf { it > 0.0 }
                    val duration = redditVideo.optDouble("duration", 0.0).takeIf { it > 0.0 }
                    val thumb =
                        effectivePost.optJSONObject("preview")
                            ?.optJSONArray("images")
                            ?.optJSONObject(0)
                            ?.optJSONObject("source")
                            ?.optString("url")
                            ?.takeIf { it.startsWith("http") }
                    if (isGifVideo && fallbackUrl != null) {
                        return@runCatching FastExtractResult.Gallery(
                            MediaGalleryResult(
                                sourceUrl = resolvedUrl,
                                title = title,
                                author = author,
                                extractorKey = "Reddit",
                                items =
                                    listOf(
                                        GalleryMediaItem(
                                            id = "0",
                                            mediaUrl = fallbackUrl,
                                            thumbnailUrl = thumb ?: fallbackUrl,
                                            fileExtension = "mp4",
                                            isGif = true,
                                            isMotionGif = true,
                                            refererUrl = "https://www.reddit.com/",
                                            userAgent = userAgent,
                                        )
                                    ),
                            )
                        )
                    }
                    val formats = buildList {
                        if (fallbackUrl != null) {
                            add(
                                Format(
                                    formatId = "mp4",
                                    formatNote = height?.let { "${it.toInt()}p" } ?: "MP4",
                                    ext = "mp4",
                                    url = fallbackUrl,
                                    width = width,
                                    height = height,
                                    vcodec = "avc1",
                                    acodec = "mp4a",
                                )
                            )
                        }
                        if (hlsUrl != null) {
                            add(
                                Format(
                                    formatId = "hls",
                                    formatNote = "HLS",
                                    ext = "mp4",
                                    url = hlsUrl,
                                    width = width,
                                    height = height,
                                    vcodec = "avc1",
                                    acodec = "mp4a",
                                )
                            )
                        }
                    }
                    return@runCatching FastExtractResult.SingleInfo(
                        VideoInfo(
                            id = effectivePost.optString("id").ifBlank { resolvedUrl.hashCode().toUInt().toString(16) },
                            title = title,
                            uploader = author,
                            thumbnail = thumb,
                            duration = duration,
                            originalUrl = resolvedUrl,
                            webpageUrl = resolvedUrl,
                            extractorKey = "Reddit",
                            ext = "mp4",
                            vcodec = "avc1",
                            acodec = "mp4a",
                            formats = formats,
                        )
                    )
                }
            }

            // 3. Single image / GIF post
            val destUrl = effectivePost.optString("url_overridden_by_dest").ifBlank {
                effectivePost.optString("url")
            }
            val destExt = extractPathExtension(destUrl)
            if (destUrl.startsWith("http") && destExt in IMAGE_EXTENSIONS) {
                val cleanExt = if (destExt == "jpeg") "jpg" else destExt
                return@runCatching FastExtractResult.Gallery(
                    MediaGalleryResult(
                        sourceUrl = resolvedUrl,
                        title = title,
                        author = author,
                        extractorKey = "Reddit",
                        items =
                            listOf(
                                GalleryMediaItem(
                                    id = "0",
                                    mediaUrl = destUrl,
                                    thumbnailUrl = destUrl,
                                    fileExtension = cleanExt,
                                    isGif = cleanExt == "gif",
                                    refererUrl = "https://www.reddit.com/",
                                    userAgent = userAgent,
                                )
                            ),
                    )
                )
            }

            val previewSource =
                effectivePost.optJSONObject("preview")
                    ?.optJSONArray("images")
                    ?.optJSONObject(0)
                    ?.optJSONObject("source")
                    ?.optString("url")
                    ?.takeIf { it.startsWith("http") }
            if (previewSource != null) {
                val ext = guessImageExtFromUrl(previewSource, fallback = "jpg")
                return@runCatching FastExtractResult.Gallery(
                    MediaGalleryResult(
                        sourceUrl = resolvedUrl,
                        title = title,
                        author = author,
                        extractorKey = "Reddit",
                        items =
                            listOf(
                                GalleryMediaItem(
                                    id = "0",
                                    mediaUrl = previewSource,
                                    thumbnailUrl = previewSource,
                                    fileExtension = ext,
                                    isGif = ext == "gif",
                                    refererUrl = "https://www.reddit.com/",
                                    userAgent = userAgent,
                                )
                            ),
                    )
                )
            }

            null
        }.getOrNull()

    internal fun extractRedditFromHtml(
        html: String,
        resolvedUrl: String,
        userAgent: String,
    ): FastExtractResult? {
        val rawTitle =
            Regex("""<shreddit-post[^>]*\bpost-title=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                .find(html)?.groupValues?.getOrNull(1)?.let(::decodeHtmlEntities)
                ?: extractMetaContent(html, "og:title")
                ?: "Reddit Post"
        val author =
            Regex("""<shreddit-post[^>]*\bauthor=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                .find(html)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }?.let { "u/$it" }
                ?: "Reddit"

        // 1. Check packaged-media-json (Shreddit hosted video / gif)
        val packagedAttr =
            Regex("""packaged-media-json=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                .find(html)?.groupValues?.getOrNull(1)?.let(::decodeHtmlEntities)
        if (!packagedAttr.isNullOrBlank()) {
            val mp4Url =
                runCatching {
                    val root = json.parseToJsonElement(packagedAttr).jsonObject
                    val perms =
                        root["playbackMp4s"]?.asObjOrNull()?.get("permutations")?.asArrOrNull()
                    var bestWidth = -1
                    var bestUrl: String? = null
                    if (perms != null) {
                        for (permEl in perms) {
                            val src = permEl.asObjOrNull()?.get("source")?.asObjOrNull() ?: continue
                            val srcUrl = src["url"]?.asStringOrNull()?.takeIf { it.startsWith("http") } ?: continue
                            val dims = src["dimensions"]?.asObjOrNull()
                            val w = (dims?.get("width") as? JsonPrimitive)?.intOrNull ?: 0
                            if (w >= bestWidth) {
                                bestWidth = w
                                bestUrl = srcUrl
                            }
                        }
                    }
                    bestUrl
                }.getOrNull()
            if (mp4Url != null) {
                return FastExtractResult.SingleInfo(
                    VideoInfo(
                        id = resolvedUrl.hashCode().toUInt().toString(16),
                        title = rawTitle,
                        uploader = author,
                        originalUrl = resolvedUrl,
                        webpageUrl = resolvedUrl,
                        extractorKey = "Reddit",
                        ext = "mp4",
                        vcodec = "avc1",
                        acodec = "mp4a",
                        formats =
                            listOf(
                                Format(
                                    formatId = "mp4",
                                    formatNote = "MP4",
                                    ext = "mp4",
                                    url = mp4Url,
                                    vcodec = "avc1",
                                    acodec = "mp4a",
                                )
                            ),
                    )
                )
            }
        }

        // 2. Check Shreddit video src
        val vredditSrc =
            Regex("""https://v\.redd\.it/[A-Za-z0-9]+/(?:HLSPlaylist\.m3u8|DASH_\d+\.mp4)(?:\?[^"'\s<&]*)?""")
                .find(html)?.value?.let(::decodeHtmlEntities)
        if (!vredditSrc.isNullOrBlank()) {
            return FastExtractResult.SingleInfo(
                VideoInfo(
                    id = resolvedUrl.hashCode().toUInt().toString(16),
                    title = rawTitle,
                    uploader = author,
                    originalUrl = resolvedUrl,
                    webpageUrl = resolvedUrl,
                    extractorKey = "Reddit",
                    ext = "mp4",
                    vcodec = "avc1",
                    acodec = "mp4a",
                    formats =
                        listOf(
                            Format(
                                formatId = "direct",
                                ext = "mp4",
                                url = vredditSrc,
                                vcodec = "avc1",
                                acodec = "mp4a",
                            )
                        ),
                )
            )
        }

        // 3. Collect gallery/post images (i.redd.it / preview.redd.it from gallery-carousel or post content-href)
        val imageUrls = LinkedHashSet<String>()
        val contentHref =
            Regex("""<shreddit-post[^>]*\bcontent-href=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                .find(html)?.groupValues?.getOrNull(1)?.let(::decodeHtmlEntities)
        if (!contentHref.isNullOrBlank() && extractHost(contentHref) == "i.redd.it") {
            imageUrls.add(contentHref)
        }
        val reddImgRegex =
            Regex("""https://(?:i|preview)\.redd\.it/[A-Za-z0-9_.-]+(?:\.(?:jpg|jpeg|png|webp|gif))?(?:\?[^"'\s<]*)?""", RegexOption.IGNORE_CASE)
        reddImgRegex.findAll(html).forEach { m ->
            val candidate = decodeHtmlEntities(m.value)
            if (isValidRedditPostImageUrl(candidate)) {
                imageUrls.add(candidate)
            }
        }

        if (imageUrls.isNotEmpty()) {
            val items =
                imageUrls.take(30).mapIndexed { index, imgUrl ->
                    val ext = guessImageExtFromUrl(imgUrl, fallback = "jpg")
                    GalleryMediaItem(
                        id = index.toString(),
                        mediaUrl = imgUrl,
                        thumbnailUrl = imgUrl,
                        fileExtension = ext,
                        isGif = ext == "gif",
                        refererUrl = "https://www.reddit.com/",
                        userAgent = userAgent,
                    )
                }
            return FastExtractResult.Gallery(
                MediaGalleryResult(
                    sourceUrl = resolvedUrl,
                    title = rawTitle,
                    author = author,
                    extractorKey = "Reddit",
                    items = items,
                )
            )
        }

        return null
    }

    private fun fetchRedditPostJson(
        cleanPathUrl: String,
        userAgent: String,
        cookieHeader: String,
    ): JSONObject? {
        val postId =
            Regex("""/comments/([A-Za-z0-9]+)""")
                .find(cleanPathUrl)
                ?.groupValues
                ?.getOrNull(1)

        val jsonEndpoints =
            buildList {
                add("$cleanPathUrl.json?raw_json=1")
                add("${cleanPathUrl.replace("://www.reddit.com", "://old.reddit.com")}.json?raw_json=1")
                if (!postId.isNullOrBlank()) {
                    add("https://api.reddit.com/api/info/?id=t3_$postId&raw_json=1")
                }
            }

        for (endpoint in jsonEndpoints) {
            val body =
                runCatching {
                    val req =
                        Request.Builder()
                            .url(endpoint)
                            .get()
                            .header("User-Agent", userAgent)
                            .header("Accept", "application/json,text/plain;q=0.9,*/*;q=0.8")
                            .header("Accept-Language", "en-US,en;q=0.9")
                            .apply { if (cookieHeader.isNotBlank()) header("Cookie", cookieHeader) }
                            .build()
                    httpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@runCatching null
                        val contentType = resp.header("Content-Type").orEmpty().lowercase(Locale.US)
                        if (contentType.contains("html")) return@runCatching null
                        resp.body?.string()
                    }
                }.getOrNull() ?: continue

            val trimmedBody = body.trimStart()
            val child =
                when {
                    trimmedBody.startsWith("[") -> {
                        runCatching { JSONArray(trimmedBody) }.getOrNull()
                            ?.optJSONObject(0)
                            ?.optJSONObject("data")
                            ?.optJSONArray("children")
                            ?.optJSONObject(0)
                            ?.optJSONObject("data")
                    }
                    trimmedBody.startsWith("{") -> {
                        runCatching { JSONObject(trimmedBody) }.getOrNull()
                            ?.optJSONObject("data")
                            ?.optJSONArray("children")
                            ?.optJSONObject(0)
                            ?.optJSONObject("data")
                    }
                    else -> null
                }
            if (child != null) return child
        }
        return null
    }

    internal fun isValidRedditPostImageUrl(url: String): Boolean {
        val lower = url.lowercase(Locale.US)
        if (!lower.startsWith("http")) return false
        return !lower.contains("avatar") &&
            !lower.contains("award") &&
            !lower.contains("snoovatar") &&
            !lower.contains("emoji") &&
            !lower.contains("styles.redditmedia.com") &&
            !lower.contains("communityicon") &&
            !lower.contains("banner") &&
            !lower.contains("width=64&") &&
            !lower.contains("width=128&")
    }

    internal fun extractRedditFromCapturedPage(
        captured: WebViewCapturedPage,
        fallbackUrl: String,
        defaultUserAgent: String,
    ): FastExtractResult? {
        val resolvedUrl = captured.finalUrl.ifBlank { fallbackUrl }
        val ua = captured.userAgent.ifBlank { defaultUserAgent }
        if (captured.html.isNotBlank()) {
            extractRedditFromHtml(captured.html, resolvedUrl, ua)?.let { return it }
        }

        val videoUrls =
            (captured.interceptedVideos + captured.domVideos)
                .map(::unescapeJsonUrl)
                .filter { it.startsWith("http") && (it.contains("v.redd.it") || it.contains(".mp4") || it.contains(".m3u8")) }
                .distinct()
        val imageUrls =
            (captured.interceptedImages + captured.domImages)
                .map(::unescapeJsonUrl)
                .filter { (it.contains("i.redd.it/") || it.contains("preview.redd.it/")) && isValidRedditPostImageUrl(it) }
                .distinct()

        val title = captured.title.trim().ifBlank { deriveFileTitle(resolvedUrl, "Reddit") }

        if (videoUrls.isNotEmpty()) {
            val formats =
                videoUrls.take(4).mapIndexed { index, vUrl ->
                    val isHls = vUrl.contains(".m3u8", ignoreCase = true)
                    Format(
                        formatId = if (index == 0) (if (isHls) "hls" else "mp4") else "alt_$index",
                        formatNote = if (isHls) "HLS" else "MP4",
                        ext = "mp4",
                        url = vUrl,
                        protocol = if (isHls) "m3u8_native" else "https",
                        vcodec = "avc1",
                        acodec = "mp4a",
                    )
                }
            return FastExtractResult.SingleInfo(
                VideoInfo(
                    id = resolvedUrl.hashCode().toUInt().toString(16),
                    title = title,
                    uploader = "Reddit",
                    thumbnail = imageUrls.firstOrNull(),
                    originalUrl = resolvedUrl,
                    webpageUrl = resolvedUrl,
                    extractorKey = "Reddit",
                    ext = "mp4",
                    vcodec = "avc1",
                    acodec = "mp4a",
                    formats = formats,
                )
            )
        }

        if (imageUrls.isNotEmpty()) {
            val items =
                imageUrls.take(30).mapIndexed { index, imgUrl ->
                    val ext = guessImageExtFromUrl(imgUrl, fallback = "jpg")
                    GalleryMediaItem(
                        id = index.toString(),
                        mediaUrl = imgUrl,
                        thumbnailUrl = imgUrl,
                        fileExtension = ext,
                        isGif = ext == "gif",
                        refererUrl = "https://www.reddit.com/",
                        cookieHeader = captured.cookieHeader,
                        userAgent = ua,
                    )
                }
            return FastExtractResult.Gallery(
                MediaGalleryResult(
                    sourceUrl = resolvedUrl,
                    title = title,
                    author = "Reddit",
                    extractorKey = "Reddit",
                    items = items,
                )
            )
        }
        return null
    }

    private fun extractGenericWebMedia(
        url: String,
        userAgent: String,
        cookieHeader: String,
        referer: String,
    ): FastExtractResult? =
        runCatching {
            val req =
                Request.Builder()
                    .url(url)
                    .get()
                    .header("User-Agent", userAgent)
                    .apply {
                        if (cookieHeader.isNotBlank()) header("Cookie", cookieHeader)
                        if (referer.isNotBlank()) header("Referer", referer)
                    }
                    .build()

            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val finalUrl = resp.request.url.toString()
                val host = extractHost(finalUrl).ifBlank { "Web" }
                val contentType = resp.header("Content-Type").orEmpty().lowercase(Locale.US)

                if (contentType.startsWith("image/")) {
                    val ext =
                        contentType
                            .substringAfter("image/")
                            .substringBefore(';')
                            .trim()
                            .let {
                                when (it) {
                                    "jpeg" -> "jpg"
                                    "svg+xml" -> "png"
                                    else -> it.ifBlank { guessImageExtFromUrl(finalUrl, "jpg") }
                                }
                            }
                    return@runCatching FastExtractResult.Gallery(
                        MediaGalleryResult(
                            sourceUrl = finalUrl,
                            title = deriveFileTitle(finalUrl, host),
                            author = host,
                            extractorKey = host,
                            items =
                                listOf(
                                    GalleryMediaItem(
                                        id = "0",
                                        mediaUrl = finalUrl,
                                        thumbnailUrl = finalUrl,
                                        fileExtension = ext,
                                        isGif = ext == "gif",
                                        refererUrl = referer,
                                        cookieHeader = cookieHeader,
                                        userAgent = userAgent,
                                    )
                                ),
                        )
                    )
                }

                if (contentType.startsWith("video/") || contentType.startsWith("audio/")) {
                    val isAudio = contentType.startsWith("audio/")
                    val ext =
                        contentType.substringAfter('/').substringBefore(';').trim().ifBlank {
                            if (isAudio) "mp3" else "mp4"
                        }
                    val contentLength = resp.header("Content-Length")?.toDoubleOrNull()
                    return@runCatching FastExtractResult.SingleInfo(
                        VideoInfo(
                            id = finalUrl.hashCode().toUInt().toString(16),
                            title = deriveFileTitle(finalUrl, host),
                            originalUrl = finalUrl,
                            webpageUrl = finalUrl,
                            extractorKey = host,
                            ext = ext,
                            fileSize = contentLength,
                            vcodec = if (isAudio) "none" else "avc1",
                            acodec = "mp4a",
                            formats =
                                listOf(
                                    Format(
                                        formatId = "direct",
                                        ext = ext,
                                        url = finalUrl,
                                        fileSize = contentLength,
                                        vcodec = if (isAudio) "none" else "avc1",
                                        acodec = "mp4a",
                                    )
                                ),
                        )
                    )
                }

                if (!contentType.contains("html") && !contentType.contains("xml")) {
                    return@runCatching null
                }

                val html = resp.body?.source()?.let { source ->
                    source.request(512_000L)
                    source.buffer.clone().readUtf8()
                } ?: return@runCatching null

                FastLiveAndVideoExtractors.findNativeEmbedIframeUrl(html)?.let { embedUrl ->
                    val embedLower = embedUrl.lowercase(Locale.US)
                    val embeddedResult =
                        when {
                            embedLower.contains("castr.") ->
                                kotlinx.coroutines.runBlocking {
                                    FastLiveAndVideoExtractors.extractCastrFast(embedUrl, cookieHeader)
                                }
                            embedLower.contains("vimeo.com") ->
                                kotlinx.coroutines.runBlocking {
                                    FastLiveAndVideoExtractors.extractVimeoFast(embedUrl, cookieHeader)
                                }
                            embedLower.contains("dailymotion.com") ->
                                kotlinx.coroutines.runBlocking {
                                    FastLiveAndVideoExtractors.extractDailymotionFast(embedUrl, cookieHeader)
                                }
                            embedLower.contains("rumble.com") ->
                                kotlinx.coroutines.runBlocking {
                                    FastLiveAndVideoExtractors.extractRumbleFast(embedUrl, cookieHeader)
                                }
                            embedLower.contains("kick.com") ->
                                kotlinx.coroutines.runBlocking {
                                    FastLiveAndVideoExtractors.extractKickFast(embedUrl, cookieHeader)
                                }
                            else -> null
                        }
                    if (embeddedResult != null) return@runCatching embeddedResult
                }

                parseGenericWebMediaHtml(
                    finalUrl = finalUrl,
                    html = html,
                    userAgent = userAgent,
                    cookieHeader = cookieHeader,
                )
            }
        }.getOrNull()

    internal fun parseGenericWebMediaHtml(
        finalUrl: String,
        html: String,
        userAgent: String,
        cookieHeader: String,
        extraImages: List<String> = emptyList(),
    ): FastExtractResult? {
        val host = extractHost(finalUrl).ifBlank { "Web" }
        val pageTitle =
            extractMetaContent(html, "og:title")
                ?: extractHtmlTitle(html)
                ?: deriveFileTitle(finalUrl, host)

        val items = mutableListOf<GalleryMediaItem>()
        val seen = HashSet<String>()

        fun addImageCandidate(raw: String?, isGifHint: Boolean = false, isMotionHint: Boolean = false) {
            val resolved = resolveAbsoluteUrl(finalUrl, raw) ?: return
            if (!seen.add(resolved) || isJunkWebImageUrl(resolved)) return
            val ext =
                if (isMotionHint) {
                    "mp4"
                } else {
                    guessImageExtFromUrl(resolved, fallback = if (isGifHint) "gif" else "jpg")
                }
            items.add(
                GalleryMediaItem(
                    id = items.size.toString(),
                    mediaUrl = resolved,
                    thumbnailUrl = resolved,
                    fileExtension = ext,
                    isGif = isGifHint || ext == "gif",
                    isMotionGif = isMotionHint,
                    refererUrl = finalUrl,
                    cookieHeader = cookieHeader,
                    userAgent = userAgent,
                )
            )
        }

        // GIF platforms (Tenor / Giphy / Imgur) often expose mp4/gif via og:video / contentUrl
        val ogVideo = extractMetaContent(html, "og:video") ?: extractMetaContent(html, "og:video:url")
        if (!ogVideo.isNullOrBlank() && (ogVideo.contains(".mp4", true) || ogVideo.contains(".gif", true))) {
            val isMp4 = ogVideo.substringBefore('?').endsWith(".mp4", ignoreCase = true)
            val thumb = extractMetaContent(html, "og:image")
            val resolvedVideo = resolveAbsoluteUrl(finalUrl, ogVideo)
            if (resolvedVideo != null && seen.add(resolvedVideo)) {
                items.add(
                    GalleryMediaItem(
                        id = items.size.toString(),
                        mediaUrl = resolvedVideo,
                        thumbnailUrl = resolveAbsoluteUrl(finalUrl, thumb) ?: resolvedVideo,
                        fileExtension = if (isMp4) "mp4" else "gif",
                        isGif = true,
                        isMotionGif = isMp4,
                        refererUrl = finalUrl,
                        cookieHeader = cookieHeader,
                        userAgent = userAgent,
                    )
                )
            }
        }

        addImageCandidate(extractMetaContent(html, "og:image"))
        addImageCandidate(extractMetaContent(html, "twitter:image"))
        addImageCandidate(extractLinkHref(html, "image_src"))

        val imgRegex = Regex("""<img[^>]+(?:src|data-src)\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        imgRegex.findAll(html).take(24).forEach { match ->
            addImageCandidate(match.groupValues[1])
        }
        extraImages.forEach { addImageCandidate(it) }

        if (items.isEmpty()) return null

        return FastExtractResult.Gallery(
            MediaGalleryResult(
                sourceUrl = finalUrl,
                title = pageTitle,
                author = host,
                extractorKey = host,
                items = items.take(30),
            )
        )
    }

    internal fun fetchTextOnly(
        url: String,
        userAgent: String,
        cookieHeader: String = "",
        referer: String = "",
    ): String? = fetchTextWithFinalUrl(url, userAgent, cookieHeader, referer)?.second

    internal fun fetchTextWithFinalUrl(
        url: String,
        userAgent: String,
        cookieHeader: String = "",
        referer: String = "",
        extraHeaders: Map<String, String> = emptyMap(),
    ): Pair<String, String>? =
        runCatching {
            val req =
                Request.Builder()
                    .url(url)
                    .get()
                    .header("User-Agent", userAgent)
                    .header("Accept", "text/html,application/xhtml+xml,application/json;q=0.9,*/*;q=0.8")
                    .header("Accept-Language", "en-US,en;q=0.9")
                    .apply {
                        if (cookieHeader.isNotBlank()) header("Cookie", cookieHeader)
                        if (referer.isNotBlank()) header("Referer", referer)
                        extraHeaders.forEach { (k, v) -> header(k, v) }
                    }
                    .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val body = resp.body?.string() ?: return@runCatching null
                resp.request.url.toString() to body
            }
        }.getOrNull()

    internal fun resolveCookiesForUrl(url: String, overrideCookie: String = ""): String {
        val merged = LinkedHashMap<String, String>()
        fun absorbHeader(raw: String) {
            if (raw.isBlank()) return
            raw.split(';').forEach { part ->
                val idx = part.indexOf('=')
                if (idx <= 0) return@forEach
                val k = part.substring(0, idx).trim()
                val v = part.substring(idx + 1).trim()
                if (k.isNotEmpty() && v.isNotEmpty() && !merged.containsKey(k)) {
                    merged[k] = v
                }
            }
        }

        absorbHeader(overrideCookie)
        val manager = runCatching { CookieManager.getInstance() }.getOrNull()
        if (manager != null) {
            absorbHeader(runCatching { manager.getCookie(url) }.getOrNull().orEmpty())
            if (isLikelyYouTubeUrl(url)) {
                absorbHeader(runCatching { manager.getCookie("https://www.youtube.com") }.getOrNull().orEmpty())
                absorbHeader(runCatching { manager.getCookie("https://music.youtube.com") }.getOrNull().orEmpty())
            }
        }
        val cookiesFile = App.context.getCookiesFile()
        if (cookiesFile.exists()) {
            absorbHeader(parseNetscapeCookiesForUrl(cookiesFile, url))
            if (isLikelyYouTubeUrl(url)) {
                absorbHeader(parseNetscapeCookiesForUrl(cookiesFile, "https://www.youtube.com"))
                absorbHeader(parseNetscapeCookiesForUrl(cookiesFile, "https://music.youtube.com"))
            }
        }
        return merged.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    private fun parseNetscapeCookiesForUrl(file: File, url: String): String {
        val host = extractHost(url)
        if (host.isBlank()) return ""
        return runCatching {
            file.useLines { lines ->
                lines
                    .filter { it.isNotBlank() && !it.startsWith("#") }
                    .mapNotNull { line ->
                        val parts = line.split('\t')
                        if (parts.size < 7) return@mapNotNull null
                        val domain = parts[0].trimStart('.').lowercase(Locale.US)
                        if (host == domain || host.endsWith(".$domain")) {
                            "${parts[5]}=${parts[6]}"
                        } else null
                    }
                    .joinToString("; ")
            }
        }.getOrDefault("")
    }

    internal fun extractScriptTagJson(html: String, scriptId: String): String? {
        val pattern =
            Regex(
                """<script[^>]*\bid=["']${Regex.escape(scriptId)}["'][^>]*>(.*?)</script>""",
                setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
            )
        return pattern.find(html)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
    }

    internal fun extractMetaContent(html: String, propertyOrName: String): String? {
        val escaped = Regex.escape(propertyOrName)
        val p1 =
            Regex(
                """<meta[^>]+(?:property|name)=["']$escaped["'][^>]+content=["']([^"']+)["']""",
                RegexOption.IGNORE_CASE,
            )
        val p2 =
            Regex(
                """<meta[^>]+content=["']([^"']+)["'][^>]+(?:property|name)=["']$escaped["']""",
                RegexOption.IGNORE_CASE,
            )
        val raw = p1.find(html)?.groupValues?.getOrNull(1) ?: p2.find(html)?.groupValues?.getOrNull(1)
        return raw?.let(::decodeHtmlEntities)?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun extractLinkHref(html: String, relValue: String): String? {
        val escaped = Regex.escape(relValue)
        val p =
            Regex(
                """<link[^>]+rel=["']$escaped["'][^>]+href=["']([^"']+)["']""",
                RegexOption.IGNORE_CASE,
            )
        return p.find(html)?.groupValues?.getOrNull(1)?.let(::decodeHtmlEntities)?.trim()
    }

    internal fun extractHtmlTitle(html: String): String? {
        val p = Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        return p.find(html)?.groupValues?.getOrNull(1)?.let(::decodeHtmlEntities)?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun pickBestPinterestVideoUrl(videoList: JSONObject): String? {
        val candidates = mutableListOf<Pair<Int, String>>()
        val keys = videoList.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = videoList.optJSONObject(k) ?: continue
            val u = v.optString("url")
            if (u.startsWith("http") && u.contains(".mp4", ignoreCase = true)) {
                val w = v.optInt("width", 0)
                candidates.add(w to u)
            }
        }
        return candidates.maxByOrNull { it.first }?.second
    }

    private fun upgradePinimgToOriginal(url: String): String {
        if (!url.contains("pinimg.com", ignoreCase = true)) return url
        return url.replace(Regex("""/\d+x(?:_RS)?/"""), "/originals/")
    }

    private fun computeTwitterSyndicationToken(tweetId: String): String {
        val num = tweetId.toDoubleOrNull() ?: return "0"
        val value = (num / 1e15) * Math.PI
        return value.toString().replace("0", "").replace(".", "")
    }

    private fun withTwitterOrigQuery(rawUrl: String): String {
        val base = rawUrl.substringBefore('?')
        return "$base?name=orig"
    }

    private fun pickBestTwitterMp4Variant(videoInfo: JSONObject?): String? {
        val variants = videoInfo?.optJSONArray("variants") ?: return null
        var bestBitrate = -1L
        var bestUrl: String? = null
        for (i in 0 until variants.length()) {
            val v = variants.optJSONObject(i) ?: continue
            if (!v.optString("content_type").equals("video/mp4", ignoreCase = true)) continue
            val u = v.optString("url").takeIf { it.startsWith("http") } ?: continue
            val bitrate = v.optLong("bitrate", 0L)
            if (bitrate >= bestBitrate) {
                bestBitrate = bitrate
                bestUrl = u
            }
        }
        return bestUrl
    }

    internal fun resolveRedirectChainSafely(
        startUrl: String,
        userAgent: String,
        maxHops: Int = 5,
        stopIfPathContains: List<String> = emptyList(),
        extraHeaders: Map<String, String> = emptyMap(),
    ): String {
        var current = startUrl
        for (hop in 0 until maxHops) {
            val req =
                Request.Builder()
                    .url(current)
                    .get()
                    .header("User-Agent", userAgent)
                    .header("Accept", "text/html,application/xhtml+xml,*/*;q=0.8")
                    .apply {
                        extraHeaders.forEach { (k, v) -> header(k, v) }
                    }
                    .build()
            val location =
                runCatching {
                    noRedirectHttpClient.newCall(req).execute().use { resp ->
                        if (resp.code in 300..399) resp.header("Location") else null
                    }
                }.getOrNull() ?: break
            val nextUrl = resolveAbsoluteUrl(current, location) ?: break
            if (isTrackerRedirectHost(nextUrl)) break
            if (stopIfPathContains.any { nextUrl.contains(it, ignoreCase = true) }) {
                // Keep /comments/ target cleanly, stop before /login redirects
                if (nextUrl.contains("/login", ignoreCase = true)) break
                current = nextUrl
                if (nextUrl.contains("/comments/", ignoreCase = true)) break
                continue
            }
            current = nextUrl
        }
        return current
    }

    private fun isTrackerRedirectHost(url: String): Boolean {
        val host = extractHost(url)
        if (host.isBlank()) return false
        return host == "rlcdn.com" ||
            host.endsWith(".rlcdn.com") ||
            host.endsWith(".doubleclick.net") ||
            host.endsWith(".googlesyndication.com") ||
            host.endsWith(".google-analytics.com") ||
            host.contains("adservice.") ||
            host.endsWith(".taboola.com") ||
            host.endsWith(".outbrain.com")
    }

    private fun isInstagramAvatarOrUi(url: String): Boolean {
        val lower = url.lowercase(Locale.US)
        return lower.contains("s150x150") ||
            lower.contains("s100x100") ||
            lower.contains("p150x150") ||
            lower.contains("t51.82787-19") ||
            lower.contains("t51.2885-19") ||
            lower.contains("profile_pic") ||
            lower.contains("/static/") ||
            lower.contains("static.cdninstagram.com") ||
            lower.contains("rsrc.php")
    }

    private fun isJunkWebImageUrl(url: String): Boolean {
        val lower = url.lowercase(Locale.US)
        val cleanPath = lower.substringBefore('?').substringBefore('#')
        if (cleanPath.endsWith(".svg") || cleanPath.endsWith(".ico")) return true
        return lower.contains("favicon") ||
            lower.contains("sprite") ||
            lower.contains("1x1") ||
            lower.contains("pixel.") ||
            lower.contains("/emoji") ||
            lower.contains("profile_images") ||
            lower.contains("avatar")
    }

    private fun resolveAbsoluteUrl(baseUrl: String, candidate: String?): String? {
        val trimmed = candidate?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (trimmed.startsWith("data:", ignoreCase = true)) return null
        return runCatching {
            val base = java.net.URI(baseUrl)
            val resolved = base.resolve(trimmed).toString()
            if (resolved.startsWith("http://", true) || resolved.startsWith("https://", true)) {
                resolved
            } else null
        }.getOrNull()
    }

    internal fun extractHost(url: String): String {
        val androidHost = runCatching { Uri.parse(url).host }.getOrNull()
        if (!androidHost.isNullOrBlank()) {
            return androidHost.removePrefix("www.").lowercase(Locale.US)
        }
        return runCatching { java.net.URI(url).host.orEmpty() }
            .getOrDefault("")
            .removePrefix("www.")
            .lowercase(Locale.US)
    }

    private fun extractPathExtension(url: String): String {
        val path =
            runCatching { Uri.parse(url).path }.getOrNull()
                ?: runCatching { java.net.URI(url).path }.getOrNull().orEmpty()
        return path.substringAfterLast('/', "").substringAfterLast('.', "").lowercase(Locale.US)
    }

    private fun urlEncodeSafe(value: String): String =
        runCatching { Uri.encode(value) }.getOrNull()
            ?: java.net.URLEncoder.encode(value, "UTF-8")

    internal fun guessImageExtFromUrl(url: String, fallback: String): String {
        val ext = extractPathExtension(url)
        return when (ext) {
            in IMAGE_EXTENSIONS -> if (ext == "jpeg") "jpg" else ext
            else -> fallback
        }
    }

    private fun deriveFileTitle(url: String, fallback: String): String {
        val last =
            runCatching { Uri.parse(url).lastPathSegment }.getOrNull()
                ?: url.substringBefore('?').substringAfterLast('/')
        val stem = last.substringBeforeLast('.').trim()
        return stem.takeIf { it.length in 2..80 } ?: fallback
    }

    private val NUMERIC_HTML_ENTITY_REGEX = Regex("""&#(x?[0-9a-fA-F]+);""")

    internal fun decodeHtmlEntities(input: String): String {
        if (input.isEmpty() || (!input.contains('&') && !input.contains("\\u0026"))) {
            return input
        }
        val namedDecoded =
            input
                .replace("&amp;", "&")
                .replace("&quot;", "\"")
                .replace("&apos;", "'")
                .replace("&#39;", "'")
                .replace("&#x27;", "'")
                .replace("&nbsp;", " ")
                .replace("&ndash;", "–")
                .replace("&mdash;", "—")
                .replace("&hellip;", "…")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("\\u0026", "&")
        return NUMERIC_HTML_ENTITY_REGEX.replace(namedDecoded) { match ->
            val raw = match.groupValues[1]
            val codePoint =
                if (raw.startsWith("x", ignoreCase = true)) {
                    raw.substring(1).toIntOrNull(16)
                } else {
                    raw.toIntOrNull(10)
                }
            if (codePoint != null && codePoint in 1..Character.MAX_CODE_POINT) {
                String(Character.toChars(codePoint))
            } else {
                match.value
            }
        }
    }

    internal fun unescapeJsonUrl(raw: String): String =
        raw
            .replace("\\\\/", "/")
            .replace("\\\\u002F", "/")
            .replace("\\\\u002f", "/")
            .replace("\\\\u0026", "&")
            .replace("\\u002F", "/")
            .replace("\\u002f", "/")
            .replace("\\/", "/")
            .replace("\\u0026", "&")
            .replace("&amp;", "&")

    private data class InnertubeClientProfile(
        val clientName: String,
        val clientVersion: String,
        val clientNameHeader: String,
        val userAgent: String,
        val androidSdkVersion: Int?,
        val innertubeHost: String,
        val supportsWebAuth: Boolean = false,
    )

    private suspend fun extractYouTubeMetadataFast(url: String, cookieHeader: String = ""): VideoInfo? {
        val videoId = extractYouTubeVideoId(url) ?: return null
        val isMusic = url.contains("music.youtube.com", ignoreCase = true)
        val isShorts = url.contains("/shorts/", ignoreCase = true)
        val canonicalUrl =
            when {
                isShorts -> "https://www.youtube.com/shorts/$videoId"
                isMusic -> "https://music.youtube.com/watch?v=$videoId"
                else -> "https://www.youtube.com/watch?v=$videoId"
            }
        val targetHost = if (isMusic) "music.youtube.com" else "www.youtube.com"
        val effectiveCookie =
            if (AccountAuthManager.hasAuthTokensInCookieHeader(cookieHeader)) cookieHeader
            else resolveCookiesForUrl(url, cookieHeader)
        val hasWebAuth = AccountAuthManager.hasAuthTokensInCookieHeader(effectiveCookie)

        val clients =
            buildList {
                if (isMusic) {
                    add(
                        InnertubeClientProfile(
                            clientName = "ANDROID_MUSIC",
                            clientVersion = "7.29.52",
                            clientNameHeader = "67",
                            userAgent = "com.google.android.apps.youtube.music/7.29.52 (Linux; U; Android 14) gzip",
                            androidSdkVersion = 34,
                            innertubeHost = "music.youtube.com",
                            supportsWebAuth = false,
                        )
                    )
                }
                add(
                    InnertubeClientProfile(
                        clientName = "ANDROID_VR",
                        clientVersion = "1.62.27",
                        clientNameHeader = "28",
                        userAgent = "com.google.android.apps.youtube.vr.oculus/1.62.27 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
                        androidSdkVersion = 32,
                        innertubeHost = "www.youtube.com",
                        supportsWebAuth = false,
                    )
                )
                add(
                    InnertubeClientProfile(
                        clientName = "IOS",
                        clientVersion = "20.10.4",
                        clientNameHeader = "5",
                        userAgent = "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3 like Mac OS X)",
                        androidSdkVersion = null,
                        innertubeHost = targetHost,
                        supportsWebAuth = false,
                    )
                )
                add(
                    InnertubeClientProfile(
                        clientName = "ANDROID",
                        clientVersion = "20.10.38",
                        clientNameHeader = "3",
                        userAgent = "com.google.android.youtube/20.10.38 (Linux; U; Android 14) gzip",
                        androidSdkVersion = 34,
                        innertubeHost = targetHost,
                        supportsWebAuth = false,
                    )
                )
                if (hasWebAuth) {
                    add(
                        InnertubeClientProfile(
                            clientName = "TVHTML5",
                            clientVersion = "7.20250319.10.00",
                            clientNameHeader = "7",
                            userAgent = "Mozilla/5.0 (SMART-TV; LINUX; Tizen 7.0) AppleWebKit/537.36 (KHTML, like Gecko) Version/7.0 TV Safari/537.36",
                            androidSdkVersion = null,
                            innertubeHost = "www.youtube.com",
                            supportsWebAuth = true,
                        )
                    )
                }
            }

        val racedResult =
            coroutineScope {
                val resultsChannel = Channel<VideoInfo?>(clients.size)
                val jobs =
                    clients.map { profile ->
                        launch(Dispatchers.IO) {
                            val res =
                                fetchYouTubeInnertubePlayer(
                                    videoId = videoId,
                                    canonicalUrl = canonicalUrl,
                                    clientName = profile.clientName,
                                    clientVersion = profile.clientVersion,
                                    clientNameHeader = profile.clientNameHeader,
                                    userAgent = profile.userAgent,
                                    androidSdkVersion = profile.androidSdkVersion,
                                    cookieHeader = if (profile.supportsWebAuth) effectiveCookie else "",
                                    innertubeHost = profile.innertubeHost,
                                    supportsWebAuth = profile.supportsWebAuth,
                                )
                            resultsChannel.trySend(res)
                        }
                    }

                var fallbackCandidate: VideoInfo? = null
                var winner: VideoInfo? = null
                for (i in 0 until clients.size) {
                    val info = resultsChannel.receive()
                    if (info != null) {
                        val fmts = info.formats.orEmpty()
                        val hasDirectVideo =
                            fmts.any { fmt ->
                                !fmt.url.isNullOrBlank() && fmt.url.startsWith("http") && fmt.containsVideo()
                            }
                        val hasDirectAudio =
                            fmts.any { fmt ->
                                !fmt.url.isNullOrBlank() && fmt.url.startsWith("http") && fmt.containsAudio()
                            }
                        val hasDirectStreamUrl =
                            fmts.any { fmt -> !fmt.url.isNullOrBlank() && fmt.url.startsWith("http") }
                        if (hasDirectVideo && hasDirectAudio) {
                            winner = info
                            break
                        } else if (hasDirectStreamUrl && fallbackCandidate == null) {
                            fallbackCandidate = info
                        } else if (fallbackCandidate == null) {
                            fallbackCandidate = info
                        }
                    }
                }
                jobs.forEach { it.cancel() }
                resultsChannel.close()
                winner ?: fallbackCandidate
            }

        return racedResult ?: fetchYouTubeOembedFast(videoId, canonicalUrl)
    }

    private suspend fun fetchYouTubeInnertubePlayer(
        videoId: String,
        canonicalUrl: String,
        clientName: String,
        clientVersion: String,
        clientNameHeader: String,
        userAgent: String,
        androidSdkVersion: Int?,
        cookieHeader: String = "",
        innertubeHost: String = "www.youtube.com",
        supportsWebAuth: Boolean = false,
    ): VideoInfo? {
        return try {
            val payload =
                JSONObject().apply {
                    put("videoId", videoId)
                    put("contentCheckOk", true)
                    put("racyCheckOk", true)
                    put(
                        "context",
                        JSONObject().apply {
                            put(
                                "client",
                                JSONObject().apply {
                                    put("clientName", clientName)
                                    put("clientVersion", clientVersion)
                                    if (androidSdkVersion != null) {
                                        put("androidSdkVersion", androidSdkVersion)
                                    }
                                    put("hl", "en")
                                    put("gl", "US")
                                },
                            )
                        },
                    )
                }

            val req =
                Request.Builder()
                    .url("https://$innertubeHost/youtubei/v1/player?prettyPrint=false")
                    .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .header("User-Agent", userAgent)
                    .header("X-YouTube-Client-Name", clientNameHeader)
                    .header("X-YouTube-Client-Version", clientVersion)
                    .header("Origin", "https://$innertubeHost")
                    .apply {
                        if (supportsWebAuth && cookieHeader.isNotBlank()) {
                            header("Cookie", cookieHeader)
                            FastPlaylistAndAudioExtractor.buildYouTubeSapisidAuthHeader(cookieHeader)?.let { (auth, origin) ->
                                header("Authorization", auth)
                                header("X-Origin", origin)
                            }
                        }
                    }
                    .build()

            val body =
                suspendCancellableCoroutine<String?> { cont ->
                    val call = httpClient.newCall(req)
                    cont.invokeOnCancellation { call.cancel() }
                    call.enqueue(
                        object : okhttp3.Callback {
                            override fun onFailure(call: okhttp3.Call, e: java.io.IOException) {
                                if (cont.isActive) cont.resume(null)
                            }

                            override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                                val text =
                                    response.use { resp ->
                                        if (!resp.isSuccessful) null else resp.body?.string()
                                    }
                                if (cont.isActive) cont.resume(text)
                            }
                        }
                    )
                } ?: return null

            val root = JSONObject(body)
            val status = root.optJSONObject("playabilityStatus")?.optString("status").orEmpty()
            if (!status.equals("OK", ignoreCase = true)) return null

            val videoDetails = root.optJSONObject("videoDetails") ?: return null
            if (videoDetails.optBoolean("isLiveContent", false) || videoDetails.optBoolean("isLive", false)) {
                return null
            }

            val streamingData = root.optJSONObject("streamingData")
            val parsedFormats = mutableListOf<Format>()
            val clientHeaders = mapOf("User-Agent" to userAgent)
            if (streamingData != null) {
                parseInnertubeFormats(streamingData.optJSONArray("formats"), isAdaptive = false, clientHeaders = clientHeaders, out = parsedFormats)
                parseInnertubeFormats(streamingData.optJSONArray("adaptiveFormats"), isAdaptive = true, clientHeaders = clientHeaders, out = parsedFormats)
                val hlsManifestUrl = streamingData.optString("hlsManifestUrl").takeIf { it.startsWith("http") }
                if (hlsManifestUrl != null) {
                    parsedFormats.add(
                        Format(
                            formatId = "hls_manifest",
                            formatNote = "HLS",
                            ext = "mp4",
                            protocol = "m3u8_native",
                            acodec = "mp4a.40.2",
                            vcodec = "avc1.64001F",
                            url = hlsManifestUrl,
                            httpHeaders = clientHeaders.takeIf { it.isNotEmpty() },
                        )
                    )
                }
            }

            // Ensure candidate formats are always available for the Quality Picker sheet
            if (parsedFormats.none { it.isAudioOnly() }) {
                parsedFormats.add(Format(formatId = "140", ext = "m4a", formatNote = "Audio (M4A 128k)", abr = 128.0, acodec = "mp4a.40.2", vcodec = "none"))
                parsedFormats.add(Format(formatId = "251", ext = "webm", formatNote = "Audio (Opus 160k)", abr = 160.0, acodec = "opus", vcodec = "none"))
                parsedFormats.add(Format(formatId = "ba", ext = "m4a", formatNote = "Best Audio", abr = 256.0, acodec = "mp4a.40.2", vcodec = "none"))
                parsedFormats.add(Format(formatId = "mp3_best", ext = "mp3", formatNote = "MP3 (320 kbps)", abr = 320.0, acodec = "mp3", vcodec = "none"))
            }
            if (parsedFormats.none { it.containsVideo() }) {
                parsedFormats.add(Format(formatId = "22", ext = "mp4", formatNote = "720p HD", height = 720.0, width = 1280.0, vcodec = "avc1.64001F", acodec = "mp4a.40.2"))
                parsedFormats.add(Format(formatId = "18", ext = "mp4", formatNote = "360p", height = 360.0, width = 640.0, vcodec = "avc1.42001E", acodec = "mp4a.40.2"))
            }

            val title = decodeHtmlEntities(videoDetails.optString("title").trim()).ifBlank { "YouTube Video" }
            val author = videoDetails.optString("author").trim().takeIf { it.isNotBlank() }?.let(::decodeHtmlEntities)
            val durationSec = videoDetails.optString("lengthSeconds").toDoubleOrNull()
            val viewCount = videoDetails.optString("viewCount").toLongOrNull()
            val thumbsArr = videoDetails.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
            val bestThumb =
                if (thumbsArr != null && thumbsArr.length() > 0) {
                    thumbsArr.optJSONObject(thumbsArr.length() - 1)?.optString("url")
                } else {
                    "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
                }

            val manualSubs = LinkedHashMap<String, List<SubtitleFormat>>()
            val autoSubs = LinkedHashMap<String, List<SubtitleFormat>>()
            val captionTracks =
                root.optJSONObject("captions")
                    ?.optJSONObject("playerCaptionsTracklistRenderer")
                    ?.optJSONArray("captionTracks")
            if (captionTracks != null) {
                for (i in 0 until captionTracks.length()) {
                    val track = captionTracks.optJSONObject(i) ?: continue
                    val langCode = track.optString("languageCode").takeIf { it.isNotBlank() } ?: continue
                    val trackUrl = track.optString("baseUrl").takeIf { it.startsWith("http") } ?: continue
                    val trackName =
                        track.optJSONObject("name")?.optString("simpleText")?.takeIf { it.isNotBlank() }
                            ?: track.optJSONObject("name")
                                ?.optJSONArray("runs")
                                ?.optJSONObject(0)
                                ?.optString("text")
                            ?: langCode
                    val entry = listOf(SubtitleFormat(ext = "vtt", url = trackUrl, name = trackName))
                    if (track.optString("kind").equals("asr", ignoreCase = true)) {
                        autoSubs[langCode] = entry
                    } else {
                        manualSubs[langCode] = entry
                    }
                }
            }

            VideoInfo(
                id = videoId,
                title = title,
                formats = parsedFormats,
                thumbnail = bestThumb,
                uploader = author,
                channel = author,
                subtitles = manualSubs,
                automaticCaptions = autoSubs,
                duration = durationSec,
                viewCount = viewCount,
                webpageUrl = canonicalUrl,
                originalUrl = canonicalUrl,
                extractor = "youtube",
                extractorKey = "Youtube",
                ext = "mp4",
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
    }

    private fun fetchYouTubeOembedFast(videoId: String, canonicalUrl: String): VideoInfo? =
        runCatching {
            val req =
                Request.Builder()
                    .url("https://www.youtube.com/oembed?url=https://www.youtube.com/watch?v=$videoId&format=json")
                    .get()
                    .header("User-Agent", DESKTOP_USER_AGENT)
                    .build()
            val body =
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return null
                    resp.body?.string()
                } ?: return null
            val json = JSONObject(body)
            val title = decodeHtmlEntities(json.optString("title").trim()).ifBlank { "YouTube Video" }
            val author = json.optString("author_name").trim().takeIf { it.isNotBlank() }?.let(::decodeHtmlEntities)
            val thumb = json.optString("thumbnail_url").takeIf { it.isNotBlank() }
                ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"

            val fallbackFormats = listOf(
                Format(formatId = "140", ext = "m4a", formatNote = "Audio (M4A 128k)", abr = 128.0, acodec = "mp4a.40.2", vcodec = "none"),
                Format(formatId = "251", ext = "webm", formatNote = "Audio (Opus 160k)", abr = 160.0, acodec = "opus", vcodec = "none"),
                Format(formatId = "ba", ext = "m4a", formatNote = "Best Audio", abr = 256.0, acodec = "mp4a.40.2", vcodec = "none"),
                Format(formatId = "mp3_best", ext = "mp3", formatNote = "MP3 (320 kbps)", abr = 320.0, acodec = "mp3", vcodec = "none"),
                Format(formatId = "22", ext = "mp4", formatNote = "720p HD", height = 720.0, width = 1280.0, vcodec = "avc1.64001F", acodec = "mp4a.40.2"),
                Format(formatId = "18", ext = "mp4", formatNote = "360p", height = 360.0, width = 640.0, vcodec = "avc1.42001E", acodec = "mp4a.40.2")
            )

            VideoInfo(
                id = videoId,
                title = title,
                formats = fallbackFormats,
                thumbnail = thumb,
                uploader = author,
                channel = author,
                webpageUrl = canonicalUrl,
                originalUrl = canonicalUrl,
                extractor = "youtube",
                extractorKey = "Youtube",
                ext = "mp4",
            )
        }.getOrNull()

    private fun parseInnertubeFormats(
        arr: JSONArray?,
        isAdaptive: Boolean,
        clientHeaders: Map<String, String> = emptyMap(),
        out: MutableList<Format>,
    ) {
        if (arr == null) return
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val itag = obj.optInt("itag", 0)
            if (itag <= 0) continue
            val mimeType = obj.optString("mimeType")
            val baseMime = mimeType.substringBefore(';').trim().lowercase(Locale.US)
            val codecsRaw =
                Regex("""codecs="([^"]+)"""")
                    .find(mimeType)
                    ?.groupValues
                    ?.getOrNull(1)
                    .orEmpty()
            val codecParts = codecsRaw.split(',').map { it.trim() }.filter { it.isNotEmpty() }

            val isAudioMime = baseMime.startsWith("audio/")
            val isVideoMime = baseMime.startsWith("video/")
            if (!isAudioMime && !isVideoMime) continue

            val ext =
                when {
                    baseMime == "audio/mp4" -> "m4a"
                    baseMime == "video/mp4" -> "mp4"
                    baseMime.endsWith("/webm") -> "webm"
                    else -> baseMime.substringAfter('/', "mp4")
                }

            val vcodec: String?
            val acodec: String?
            if (isAudioMime) {
                vcodec = "none"
                acodec = codecParts.firstOrNull() ?: if (ext == "m4a") "mp4a" else "opus"
            } else if (isAdaptive) {
                vcodec = codecParts.firstOrNull() ?: "avc1"
                acodec = "none"
            } else {
                vcodec = codecParts.getOrNull(0) ?: "avc1"
                acodec = codecParts.getOrNull(1) ?: "mp4a"
            }

            val contentLength = obj.optString("contentLength").toDoubleOrNull()
            val bitrateKbps = obj.optDouble("averageBitrate", obj.optDouble("bitrate", 0.0)) / 1000.0
            val width = obj.optDouble("width", 0.0).takeIf { it > 0.0 }
            val height = obj.optDouble("height", 0.0).takeIf { it > 0.0 }
            val fps = obj.optDouble("fps", 0.0).takeIf { it > 0.0 }

            out.add(
                Format(
                    formatId = itag.toString(),
                    formatNote = obj.optString("qualityLabel").takeIf { it.isNotBlank() },
                    ext = ext,
                    acodec = acodec,
                    vcodec = vcodec,
                    url = obj.optString("url").takeIf { it.startsWith("http") },
                    width = width,
                    height = height,
                    fps = fps,
                    audioExt = if (isAudioMime) ext else null,
                    videoExt = if (isVideoMime) ext else null,
                    tbr = bitrateKbps.takeIf { it > 0.0 },
                    vbr = if (isVideoMime) bitrateKbps.takeIf { it > 0.0 } else null,
                    abr = if (isAudioMime) bitrateKbps.takeIf { it > 0.0 } else null,
                    fileSize = contentLength,
                    fileSizeApprox = contentLength,
                    httpHeaders = clientHeaders.takeIf { it.isNotEmpty() },
                )
            )
        }
    }

    internal fun extractYouTubeVideoId(url: String): String? {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return null
        val host = uri.host.orEmpty().removePrefix("www.").lowercase(Locale.US)
        val segments = uri.pathSegments.orEmpty()
        val rawId =
            when {
                host == "youtu.be" -> segments.firstOrNull()
                segments.firstOrNull() == "shorts" ||
                    segments.firstOrNull() == "live" ||
                    segments.firstOrNull() == "embed" -> segments.getOrNull(1)
                else -> uri.getQueryParameter("v")
            }
        return rawId?.trim()?.takeIf { it.length == 11 }
    }

    /**
     * Checks whether [info] + user-selected format can be downloaded directly via OkHttp
     * without spawning the Python yt-dlp process (0ms startup, 6x parallel throughput).
     */
    fun resolveDirectDownloadSpec(
        info: VideoInfo,
        isAudioOnly: Boolean,
        desiredAudioExt: String = "m3u8".takeIf { false } ?: "m4a",
        maxVideoHeight: Int = 720,
        hasSubtitles: Boolean = false,
        hasClips: Boolean = false,
        splitByChapter: Boolean = false,
        customTitle: String = "",
        refererOverride: String = "",
        cookieOverride: String = "",
        userAgentOverride: String = "",
    ): com.bettertube.app.download.Task.TypeInfo.DirectMedia? {
        if (hasSubtitles || hasClips || splitByChapter) return null
        val formats = info.formats.orEmpty()
        if (formats.isEmpty()) return null

        val sourceUrl = info.webpageUrl ?: info.originalUrl.orEmpty()

        val resolvedTitle =
            DownloadUtil.sanitizeDownloadTitle(
                rawTitle = customTitle.ifBlank { info.title },
                extractor = info.extractorKey,
                id = info.id,
            )
        val author = info.uploader ?: info.channel ?: info.extractorKey
        val durationSec = kotlin.math.round(info.duration ?: 0.0).toInt().coerceAtLeast(0)
        val pageReferer = refererOverride.ifBlank { sourceUrl }
        val resolvedThumbnail = info.resolveBestThumbnailUrl()

        if (isAudioOnly) {
            val cleanDesiredExt = desiredAudioExt.lowercase(Locale.US)
            val exactDirectAudio =
                formats
                    .filter { fmt ->
                        val u = fmt.url
                        !u.isNullOrBlank() &&
                            u.startsWith("http") &&
                            !fmt.isHlsStream() &&
                            fmt.isAudioOnly() &&
                            fmt.ext.equals(cleanDesiredExt, ignoreCase = true)
                    }
                    .maxByOrNull { it.abr ?: it.tbr ?: 0.0 }

            val fallbackDirectAudio =
                if (exactDirectAudio == null && cleanDesiredExt == "mp3") {
                    formats
                        .filter { fmt ->
                            val u = fmt.url
                            !u.isNullOrBlank() &&
                                u.startsWith("http") &&
                                !fmt.isHlsStream() &&
                                fmt.isAudioOnly()
                        }
                        .maxWithOrNull(
                            compareBy<Format>(
                                { if (it.ext.equals("m4a", ignoreCase = true)) 1 else 0 },
                                { it.abr ?: it.tbr ?: 0.0 },
                            )
                        )
                } else {
                    null
                }

            val directAudio = exactDirectAudio ?: fallbackDirectAudio
            if (directAudio != null) {
                val effectiveUa =
                    userAgentOverride.ifBlank { directAudio.httpHeaders?.get("User-Agent").orEmpty() }
                val effectiveReferer =
                    refererOverride.ifBlank { directAudio.httpHeaders?.get("Referer").orEmpty() }.ifBlank { sourceUrl }
                return com.bettertube.app.download.Task.TypeInfo.DirectMedia(
                    mediaUrl = directAudio.url!!,
                    title = resolvedTitle,
                    author = author,
                    extractorKey = info.extractorKey,
                    thumbnailUrl = resolvedThumbnail,
                    fileExtension = cleanDesiredExt,
                    isImageOrGif = false,
                    convertMp4ToGif = false,
                    refererUrl = effectiveReferer,
                    cookieHeader = cookieOverride,
                    userAgent = effectiveUa,
                    durationSeconds = durationSec,
                )
            }

            // Native HLS audio fallback (e.g. Mixcloud / Twitch audio-only HLS) -> FFmpeg native remux
            val hlsAudio =
                formats
                    .filter { fmt ->
                        val u = fmt.url
                        !u.isNullOrBlank() &&
                            u.startsWith("http") &&
                            fmt.isHlsStream() &&
                            fmt.isAudioOnly()
                    }
                    .maxByOrNull { it.abr ?: it.tbr ?: 0.0 } ?: return null
            val effectiveUa =
                userAgentOverride.ifBlank { hlsAudio.httpHeaders?.get("User-Agent").orEmpty() }
            val effectiveReferer =
                refererOverride.ifBlank { hlsAudio.httpHeaders?.get("Referer").orEmpty() }.ifBlank { sourceUrl }
            return com.bettertube.app.download.Task.TypeInfo.DirectMedia(
                mediaUrl = hlsAudio.url!!,
                title = resolvedTitle,
                author = author,
                extractorKey = info.extractorKey,
                thumbnailUrl = resolvedThumbnail,
                fileExtension = if (cleanDesiredExt in setOf("mp3", "m4a")) cleanDesiredExt else "m4a",
                isImageOrGif = false,
                convertMp4ToGif = false,
                refererUrl = effectiveReferer,
                cookieHeader = cookieOverride,
                userAgent = effectiveUa,
                durationSeconds = durationSec,
            )
        }

        // Video: prefer progressive stream containing BOTH video + audio (never HLS or DASH video-only)
        val progressiveVideos =
            formats.filter { fmt ->
                val u = fmt.url
                !u.isNullOrBlank() &&
                    u.startsWith("http") &&
                    !fmt.isHlsStream() &&
                    fmt.containsVideo() &&
                    fmt.containsAudio()
            }
        if (progressiveVideos.isEmpty()) {
            // Native HLS fallback (Twitch VOD/Live, Castr Live, Kick VOD/Live, Vimeo/Dailymotion/Periscope HLS)
            val hlsCandidates =
                formats.filter { fmt ->
                    val u = fmt.url
                    !u.isNullOrBlank() &&
                        u.startsWith("http") &&
                        fmt.isHlsStream() &&
                        !fmt.isAudioOnly()
                }
            if (hlsCandidates.isEmpty()) return null
            val chosenHls =
                hlsCandidates
                    .filter { (it.height?.toInt() ?: 0) in 0..maxVideoHeight }
                    .maxWithOrNull(compareBy({ it.height ?: 0.0 }, { it.tbr ?: 0.0 }))
                    ?: hlsCandidates.minByOrNull { it.height?.toInt() ?: Int.MAX_VALUE }
                    ?: return null
            val effectiveUa =
                userAgentOverride.ifBlank { chosenHls.httpHeaders?.get("User-Agent").orEmpty() }
            val effectiveReferer =
                refererOverride.ifBlank { chosenHls.httpHeaders?.get("Referer").orEmpty() }.ifBlank { sourceUrl }
            return com.bettertube.app.download.Task.TypeInfo.DirectMedia(
                mediaUrl = chosenHls.url!!,
                title = resolvedTitle,
                author = author,
                extractorKey = info.extractorKey,
                thumbnailUrl = resolvedThumbnail,
                fileExtension = "m3u8",
                isImageOrGif = false,
                convertMp4ToGif = false,
                refererUrl = effectiveReferer,
                cookieHeader = cookieOverride,
                userAgent = effectiveUa,
                durationSeconds = durationSec,
            )
        }

        // If higher-resolution video-only + separate audio formats exist above our best progressive stream,
        // let the caller inspect resolveAdaptiveDirectSpec or fallback to yt-dlp+ffmpeg!
        val bestProgressiveHeight = progressiveVideos.maxOfOrNull { it.height?.toInt() ?: 0 } ?: 0
        val hasAudioTrack = formats.any { it.isAudioOnly() && !it.url.isNullOrBlank() }
        val hasBetterAdaptiveForTarget =
            hasAudioTrack &&
                formats.any { fmt ->
                    fmt.isVideoOnly() &&
                        (fmt.height?.toInt() ?: 0) in (bestProgressiveHeight + 1)..maxVideoHeight &&
                        !fmt.url.isNullOrBlank()
                }
        if (hasBetterAdaptiveForTarget) return null

        val chosen =
            progressiveVideos
                .filter { (it.height?.toInt() ?: 0) <= maxVideoHeight }
                .maxByOrNull { (it.height?.toInt() ?: 0) }
                ?: progressiveVideos.minByOrNull { it.height?.toInt() ?: Int.MAX_VALUE }
                ?: return null

        val ext = chosen.ext?.lowercase(Locale.US)?.ifBlank { "mp4" } ?: "mp4"
        val effectiveUa =
            userAgentOverride.ifBlank { chosen.httpHeaders?.get("User-Agent").orEmpty() }
        val effectiveReferer =
            refererOverride.ifBlank { chosen.httpHeaders?.get("Referer").orEmpty() }.ifBlank { pageReferer }
        return com.bettertube.app.download.Task.TypeInfo.DirectMedia(
            mediaUrl = chosen.url!!,
            title = resolvedTitle,
            author = author,
            extractorKey = info.extractorKey,
            thumbnailUrl = resolvedThumbnail,
            fileExtension = ext,
            isImageOrGif = false,
            convertMp4ToGif = false,
            refererUrl = effectiveReferer,
            cookieHeader = cookieOverride,
            userAgent = effectiveUa,
            durationSeconds = durationSec,
        )
    }

    data class AdaptiveDirectMediaSpec(
        val videoUrl: String,
        val videoExt: String,
        val videoUserAgent: String,
        val audioUrl: String,
        val audioExt: String,
        val audioUserAgent: String,
        val outputExt: String,
        val qualityTag: String,
        val title: String,
        val author: String,
        val extractorKey: String,
        val thumbnailUrl: String,
        val refererUrl: String,
        val cookieHeader: String,
        val durationSeconds: Int,
        val videoExpectedBytes: Long = -1L,
        val audioExpectedBytes: Long = -1L,
    )

    fun resolveAdaptiveDirectSpec(
        info: VideoInfo,
        maxVideoHeight: Int = 1080,
        preferCompatibility: Boolean = true,
        mergeToMkv: Boolean = false,
        hasSubtitles: Boolean = false,
        hasClips: Boolean = false,
        splitByChapter: Boolean = false,
        customTitle: String = "",
        refererOverride: String = "",
        cookieOverride: String = "",
        userAgentOverride: String = "",
    ): AdaptiveDirectMediaSpec? {
        if (hasSubtitles || hasClips || splitByChapter) return null
        val sourceUrl = info.webpageUrl ?: info.originalUrl.orEmpty()
        val formats = info.formats.orEmpty()
        if (formats.isEmpty()) return null

        val videoCandidates =
            formats.filter { fmt ->
                val u = fmt.url
                !u.isNullOrBlank() &&
                    u.startsWith("http") &&
                    !fmt.isHlsStream() &&
                    fmt.isVideoOnly() &&
                    fmt.containsVideo()
            }
        val audioCandidates =
            formats.filter { fmt ->
                val u = fmt.url
                !u.isNullOrBlank() &&
                    u.startsWith("http") &&
                    !fmt.isHlsStream() &&
                    fmt.isAudioOnly()
            }
        if (videoCandidates.isEmpty() || audioCandidates.isEmpty()) return null

        val matchingHeightVideos =
            videoCandidates.filter { (it.height?.toInt() ?: 0) in 1..maxVideoHeight }.ifEmpty {
                listOfNotNull(videoCandidates.minByOrNull { it.height?.toInt() ?: Int.MAX_VALUE })
            }

        val chosenVideo =
            matchingHeightVideos.maxWithOrNull(
                compareBy<Format>(
                    { it.height?.toInt() ?: 0 },
                    {
                        val vcodec = it.vcodec.orEmpty().lowercase(Locale.US)
                        val isMp4 = it.ext.equals("mp4", ignoreCase = true)
                        if (preferCompatibility) {
                            when {
                                isMp4 && vcodec.startsWith("avc") -> 4
                                isMp4 -> 3
                                vcodec.startsWith("vp9") -> 2
                                else -> 1
                            }
                        } else {
                            when {
                                vcodec.startsWith("av01") -> 4
                                vcodec.startsWith("vp9") -> 3
                                isMp4 -> 2
                                else -> 1
                            }
                        }
                    },
                    { it.fps ?: 0.0 },
                    { it.vbr ?: it.tbr ?: 0.0 },
                )
            ) ?: return null

        val vExt = chosenVideo.ext?.lowercase(Locale.US)?.ifBlank { "mp4" } ?: "mp4"
        val chosenAudio =
            if (!mergeToMkv && vExt == "mp4") {
                audioCandidates
                    .filter { it.ext.equals("m4a", ignoreCase = true) }
                    .maxByOrNull { it.abr ?: it.tbr ?: 0.0 }
                    ?: audioCandidates.maxByOrNull { it.abr ?: it.tbr ?: 0.0 }
            } else {
                audioCandidates.maxByOrNull { it.abr ?: it.tbr ?: 0.0 }
            } ?: return null

        val aExt = chosenAudio.ext?.lowercase(Locale.US)?.ifBlank { "m4a" } ?: "m4a"
        val outExt =
            when {
                mergeToMkv -> "mkv"
                vExt == "mp4" && aExt == "m4a" -> "mp4"
                else -> "mkv"
            }
        val rawHeight = chosenVideo.height?.toInt() ?: 0
        val qualityTag =
            when {
                rawHeight >= 2160 -> "4K"
                rawHeight >= 1440 -> "2K"
                rawHeight > 0 -> "${rawHeight}P"
                else -> outExt.uppercase(Locale.US)
            }

        val resolvedTitle =
            DownloadUtil.sanitizeDownloadTitle(
                rawTitle = customTitle.ifBlank { info.title },
                extractor = info.extractorKey,
                id = info.id,
            )
        val author = info.uploader ?: info.channel ?: info.extractorKey
        val durationSec = kotlin.math.round(info.duration ?: 0.0).toInt().coerceAtLeast(0)
        val pageReferer = refererOverride.ifBlank { sourceUrl }

        return AdaptiveDirectMediaSpec(
            videoUrl = chosenVideo.url!!,
            videoExt = vExt,
            videoUserAgent = userAgentOverride.ifBlank { chosenVideo.httpHeaders?.get("User-Agent").orEmpty() },
            audioUrl = chosenAudio.url!!,
            audioExt = aExt,
            audioUserAgent = userAgentOverride.ifBlank { chosenAudio.httpHeaders?.get("User-Agent").orEmpty() },
            outputExt = outExt,
            qualityTag = qualityTag,
            title = resolvedTitle,
            author = author,
            extractorKey = info.extractorKey,
            thumbnailUrl = info.resolveBestThumbnailUrl(),
            refererUrl = pageReferer,
            cookieHeader = cookieOverride,
            durationSeconds = durationSec,
            videoExpectedBytes = (chosenVideo.fileSize ?: chosenVideo.fileSizeApprox ?: -1.0).toLong(),
            audioExpectedBytes = (chosenAudio.fileSize ?: chosenAudio.fileSizeApprox ?: -1.0).toLong(),
        )
    }

    private fun JsonElement.asObjOrNull(): JsonObject? = this as? JsonObject

    private fun JsonElement.asArrOrNull(): JsonArray? = this as? JsonArray

    private fun JsonElement.asStringOrNull(): String? = (this as? JsonPrimitive)?.contentOrNull
}
