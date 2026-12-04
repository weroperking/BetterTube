package com.bettertube.app.util

import android.net.Uri
import android.webkit.CookieManager
import com.bettertube.app.App
import com.bettertube.app.util.FileUtil.getCookiesFile
import java.io.File
import java.util.LinkedHashMap
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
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

    private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "avif")
    private val DIRECT_MEDIA_EXTENSIONS = setOf("mp4", "webm", "mkv", "mov", "m4v", "mp3", "m4a", "opus", "aac", "flac", "wav")

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .writeTimeout(6, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    fun isLikelyYouTubeUrl(url: String): Boolean {
        val host = extractHost(url)
        return host == "youtu.be" ||
            host.endsWith("youtube.com") ||
            host.endsWith("youtube-nocookie.com")
    }

    fun isLikelyPlaylistOrFeedUrl(url: String): Boolean {
        val lower = url.lowercase(Locale.US)
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
        val path = uri.path.orEmpty().lowercase(Locale.US)
        if (!uri.getQueryParameter("list").isNullOrBlank()) return true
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

    suspend fun tryFastExtractBeforeYtDlp(
        url: String,
        cookieOverride: String = "",
        userAgentOverride: String = "",
        refererOverride: String = "",
    ): FastExtractResult =
        withContext(Dispatchers.IO) {
            val cleanUrl = url.trim()
            if (cleanUrl.isEmpty()) return@withContext FastExtractResult.None

            // Fast-path: direct image/GIF or direct media file URL by extension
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

            // YouTube is always video/audio -> go straight to yt-dlp without HTML overhead
            if (isLikelyYouTubeUrl(cleanUrl)) {
                return@withContext FastExtractResult.None
            }

            val host = extractHost(cleanUrl)
            val ua = userAgentOverride.ifBlank { DESKTOP_USER_AGENT }
            val cookies = resolveCookiesForUrl(cleanUrl, cookieOverride)

            return@withContext when {
                host == "bsky.app" || host.endsWith(".bsky.app") ->
                    extractBluesky(cleanUrl) ?: FastExtractResult.None
                host == "pin.it" || host.contains("pinterest.") ->
                    extractPinterest(cleanUrl, ua, cookies, allowVideoFallback = false)
                        ?: FastExtractResult.None
                host == "x.com" || host.endsWith(".x.com") || host == "twitter.com" || host.endsWith(".twitter.com") ->
                    extractTwitterX(cleanUrl, ua, cookies, allowVideoFallback = false)
                        ?: FastExtractResult.None
                host.endsWith("tiktok.com") ->
                    extractTikTokPhotoMode(cleanUrl, ua, cookies) ?: FastExtractResult.None
                host.endsWith("instagram.com") || host.endsWith("threads.net") || host.endsWith("threads.com") ->
                    extractInstagramOrThreads(cleanUrl, ua, cookies, allowVideoFallback = false)
                        ?: FastExtractResult.None
                else -> FastExtractResult.None
            }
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

            when {
                host == "bsky.app" || host.endsWith(".bsky.app") ->
                    extractBluesky(cleanUrl)?.let { return@withContext it }
                host == "pin.it" || host.contains("pinterest.") ->
                    extractPinterest(cleanUrl, ua, cookies, allowVideoFallback = true)?.let {
                        return@withContext it
                    }
                host == "x.com" || host.endsWith(".x.com") || host == "twitter.com" || host.endsWith(".twitter.com") ->
                    extractTwitterX(cleanUrl, ua, cookies, allowVideoFallback = true)?.let {
                        return@withContext it
                    }
                host.endsWith("tiktok.com") ->
                    extractTikTokPhotoMode(cleanUrl, ua, cookies)?.let { return@withContext it }
                host.endsWith("instagram.com") || host.endsWith("threads.net") || host.endsWith("threads.com") ->
                    extractInstagramOrThreads(cleanUrl, ua, cookies, allowVideoFallback = true)?.let {
                        return@withContext it
                    }
            }

            extractGenericWebMedia(
                url = cleanUrl,
                userAgent = ua,
                cookieHeader = cookies,
                referer = refererOverride.ifBlank { cleanUrl },
            ) ?: FastExtractResult.None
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

    private fun extractTikTokPhotoMode(
        url: String,
        userAgent: String,
        cookieHeader: String,
    ): FastExtractResult? =
        runCatching {
            val (finalUrl, html) = fetchTextWithFinalUrl(url, userAgent, cookieHeader, url) ?: return null
            val jsonStr =
                extractScriptTagJson(html, "__UNIVERSAL_DATA_FOR_REHYDRATION__")
                    ?: extractScriptTagJson(html, "SIGI_STATE")
                    ?: return null
            val root = json.parseToJsonElement(jsonStr).jsonObject

            val itemStruct = findTikTokItemStruct(root) ?: return null
            val imagePost =
                itemStruct["imagePost"]?.asObjOrNull()
                    ?: itemStruct["image_post_info"]?.asObjOrNull()
                    ?: return null

            val imagesArr = imagePost["images"]?.asArrOrNull() ?: return null
            if (imagesArr.isEmpty()) return null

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
                    urlList?.firstNotNullOfOrNull { it.asStringOrNull()?.takeIf { s -> s.startsWith("http") } }
                }
            if (slideUrls.isEmpty()) return null

            val authorObj = itemStruct["author"]?.asObjOrNull()
            val author =
                authorObj?.get("uniqueId")?.asStringOrNull()
                    ?: authorObj?.get("nickname")?.asStringOrNull()
                    ?: "TikTok"
            val desc = itemStruct["desc"]?.asStringOrNull()?.trim().orEmpty()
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

            FastExtractResult.Gallery(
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
        }.getOrNull()

    private fun findTikTokItemStruct(root: JsonObject): JsonObject? {
        val defaultScope = root["__DEFAULT_SCOPE__"]?.asObjOrNull()
        if (defaultScope != null) {
            val detailEntry =
                defaultScope.entries
                    .firstOrNull { (k, _) -> k.contains("video-detail", ignoreCase = true) }
                    ?.value
                    ?.asObjOrNull()
            val struct =
                detailEntry?.get("itemInfo")?.asObjOrNull()?.get("itemStruct")?.asObjOrNull()
            if (struct != null) return struct
        }
        val itemModule = root["ItemModule"]?.asObjOrNull()
        return itemModule?.values?.firstOrNull()?.asObjOrNull()
    }

    private fun extractPinterest(
        url: String,
        userAgent: String,
        cookieHeader: String,
        allowVideoFallback: Boolean,
    ): FastExtractResult? =
        runCatching {
            val (finalUrl, html) = fetchTextWithFinalUrl(url, userAgent, cookieHeader, url) ?: return null
            val pwsJson = extractScriptTagJson(html, "__PWS_DATA__")

            val discoveredImages = LinkedHashSet<String>()
            var title = extractMetaContent(html, "og:title") ?: "Pinterest Pin"
            var author = "Pinterest"
            var hasVideoStream = false
            var videoStreamUrl: String? = null

            if (pwsJson != null) {
                runCatching {
                    val rootObj = JSONObject(pwsJson)
                    val pinsObj =
                        rootObj.optJSONObject("props")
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
                            val videosObj = pin.optJSONObject("videos")?.optJSONObject("video_list")
                            if (videosObj != null && videosObj.length() > 0) {
                                hasVideoStream = true
                                videoStreamUrl = pickBestPinterestVideoUrl(videosObj)
                            }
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

            if (hasVideoStream && !allowVideoFallback) {
                return null
            }

            if (hasVideoStream && allowVideoFallback && !videoStreamUrl.isNullOrBlank()) {
                return FastExtractResult.SingleInfo(
                    VideoInfo(
                        id = finalUrl.hashCode().toUInt().toString(16),
                        title = title,
                        uploader = author,
                        thumbnail = discoveredImages.firstOrNull(),
                        originalUrl = videoStreamUrl,
                        webpageUrl = finalUrl,
                        extractorKey = "Pinterest",
                        ext = "mp4",
                        vcodec = "avc1",
                        acodec = "mp4a",
                        formats =
                            listOf(
                                Format(
                                    formatId = "direct",
                                    ext = "mp4",
                                    url = videoStreamUrl,
                                    vcodec = "avc1",
                                    acodec = "mp4a",
                                )
                            ),
                    )
                )
            }

            if (discoveredImages.isEmpty()) {
                val metaImg =
                    extractMetaContent(html, "og:image")
                        ?: extractMetaContent(html, "twitter:image")
                if (!metaImg.isNullOrBlank() && metaImg.startsWith("http")) {
                    discoveredImages.add(upgradePinimgToOriginal(metaImg))
                }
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
                        originalUrl = bestVideoUrl,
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

    private fun extractInstagramOrThreads(
        url: String,
        userAgent: String,
        cookieHeader: String,
        allowVideoFallback: Boolean,
    ): FastExtractResult? =
        runCatching {
            val isReel = url.contains("/reel/", ignoreCase = true) || url.contains("/reels/", ignoreCase = true)
            if (isReel && !allowVideoFallback) return null

            val isThreads = url.contains("threads.net", ignoreCase = true) || url.contains("threads.com", ignoreCase = true)
            val embedUrl =
                if (!isThreads && url.contains("/p/", ignoreCase = true)) {
                    val base = url.substringBefore('?').trimEnd('/')
                    "$base/embed/captioned/"
                } else {
                    url
                }

            val html =
                fetchTextOnly(embedUrl, userAgent, cookieHeader, url)
                    ?: (if (embedUrl != url) fetchTextOnly(url, userAgent, cookieHeader, url) else null)
                    ?: return null

            val imageUrls = LinkedHashSet<String>()

            // Parse Instagram embed / page JSON blocks if present
            val displayUrlRegex = Regex(""""display_url"\s*:\s*"(https?:\\?/\\?/[^"]+)"""")
            displayUrlRegex.findAll(html).forEach { match ->
                val raw = unescapeJsonUrl(match.groupValues[1])
                if (raw.startsWith("http") && !isInstagramAvatarOrUi(raw)) {
                    imageUrls.add(raw)
                }
            }

            // Parse EmbedMedia img tags on /embed/captioned/
            val embedImgRegex = Regex("""<img[^>]+class="[^"]*EmbeddedMediaImage[^"]*"[^>]+src="([^"]+)"""")
            embedImgRegex.findAll(html).forEach { match ->
                val decoded = decodeHtmlEntities(match.groupValues[1])
                if (decoded.startsWith("http") && !isInstagramAvatarOrUi(decoded)) {
                    imageUrls.add(decoded)
                }
            }

            if (imageUrls.isEmpty() && allowVideoFallback) {
                val ogImg = extractMetaContent(html, "og:image")
                if (!ogImg.isNullOrBlank() && ogImg.startsWith("http") && !isInstagramAvatarOrUi(ogImg)) {
                    imageUrls.add(ogImg)
                }
            }

            if (imageUrls.isEmpty()) return null

            val title =
                extractMetaContent(html, "og:title")
                    ?.takeIf { it.isNotBlank() }
                    ?: if (isThreads) "Threads post" else "Instagram post"
            val extractorKey = if (isThreads) "Threads" else "Instagram"

            val items =
                imageUrls.mapIndexed { idx, imgUrl ->
                    val ext = guessImageExtFromUrl(imgUrl, fallback = "jpg")
                    GalleryMediaItem(
                        id = idx.toString(),
                        mediaUrl = imgUrl,
                        thumbnailUrl = imgUrl,
                        fileExtension = ext,
                        isGif = ext == "gif",
                        refererUrl = url,
                        cookieHeader = cookieHeader,
                        userAgent = userAgent,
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

                if (items.isEmpty()) return@runCatching null

                FastExtractResult.Gallery(
                    MediaGalleryResult(
                        sourceUrl = finalUrl,
                        title = pageTitle,
                        author = host,
                        extractorKey = host,
                        items = items.take(30),
                    )
                )
            }
        }.getOrNull()

    private fun fetchTextOnly(
        url: String,
        userAgent: String,
        cookieHeader: String = "",
        referer: String = "",
    ): String? = fetchTextWithFinalUrl(url, userAgent, cookieHeader, referer)?.second

    private fun fetchTextWithFinalUrl(
        url: String,
        userAgent: String,
        cookieHeader: String = "",
        referer: String = "",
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
                    }
                    .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val body = resp.body?.string() ?: return@runCatching null
                resp.request.url.toString() to body
            }
        }.getOrNull()

    private fun resolveCookiesForUrl(url: String, overrideCookie: String): String {
        if (overrideCookie.isNotBlank()) return overrideCookie
        val webViewCookie =
            runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull().orEmpty()
        if (webViewCookie.isNotBlank()) return webViewCookie
        val cookiesFile = App.context.getCookiesFile()
        if (cookiesFile.exists()) {
            return parseNetscapeCookiesForUrl(cookiesFile, url)
        }
        return ""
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

    private fun extractScriptTagJson(html: String, scriptId: String): String? {
        val pattern =
            Regex(
                """<script[^>]*\bid=["']${Regex.escape(scriptId)}["'][^>]*>(.*?)</script>""",
                setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
            )
        return pattern.find(html)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun extractMetaContent(html: String, propertyOrName: String): String? {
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

    private fun extractHtmlTitle(html: String): String? {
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

    private fun isInstagramAvatarOrUi(url: String): Boolean {
        val lower = url.lowercase(Locale.US)
        return lower.contains("s150x150") ||
            lower.contains("s100x100") ||
            lower.contains("/static/") ||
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

    private fun extractHost(url: String): String =
        runCatching { Uri.parse(url).host.orEmpty().removePrefix("www.").lowercase(Locale.US) }
            .getOrDefault("")

    private fun extractPathExtension(url: String): String {
        val path = runCatching { Uri.parse(url).path }.getOrNull().orEmpty()
        return path.substringAfterLast('/', "").substringAfterLast('.', "").lowercase(Locale.US)
    }

    private fun guessImageExtFromUrl(url: String, fallback: String): String {
        val ext = extractPathExtension(url)
        return when (ext) {
            in IMAGE_EXTENSIONS -> if (ext == "jpeg") "jpg" else ext
            else -> fallback
        }
    }

    private fun deriveFileTitle(url: String, fallback: String): String {
        val last = runCatching { Uri.parse(url).lastPathSegment }.getOrNull().orEmpty()
        val stem = last.substringBeforeLast('.').trim()
        return stem.takeIf { it.length in 2..80 } ?: fallback
    }

    private fun decodeHtmlEntities(input: String): String =
        input
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("\\u0026", "&")

    private fun unescapeJsonUrl(raw: String): String =
        raw.replace("\\/", "/").replace("\\u0026", "&")

    private fun JsonElement.asObjOrNull(): JsonObject? = this as? JsonObject

    private fun JsonElement.asArrOrNull(): JsonArray? = this as? JsonArray

    private fun JsonElement.asStringOrNull(): String? = (this as? JsonPrimitive)?.contentOrNull
}
