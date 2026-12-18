package com.bettertube.app.util

import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

/**
 * Native fast extractors for Facebook (mbasic / mobile HTML + embedded video JSON),
 * Instagram mobile `?__a=1&__d=dis` API, and deep Pinterest video/carousel detection.
 */
internal object FastSocialExtractors {
    private val relayJson = Json { ignoreUnknownKeys = true; isLenient = true }
    private fun JsonElement?.asObj(): JsonObject? = this as? JsonObject
    private fun JsonElement?.asArr(): JsonArray? = this as? JsonArray
    private fun JsonElement?.asStr(): String? = (this as? JsonPrimitive)?.contentOrNull

    private const val DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
    private const val MOBILE_CHROME_UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
    private const val MOBILE_SAFARI_UA =
        "Mozilla/5.0 (iPhone; CPU iPhone OS 17_5 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.5 Mobile/15E148 Safari/604.1"

    private val FACEBOOK_NAV_HEADERS =
        mapOf(
            "Sec-Fetch-Dest" to "document",
            "Sec-Fetch-Mode" to "navigate",
            "Sec-Fetch-Site" to "none",
            "Sec-Fetch-User" to "?1",
        )

    suspend fun extractFacebookFast(
        url: String,
        cookieHeader: String = "",
    ): FastExtractResult? {
        val resolvedUrl =
            if (url.contains("fb.watch", true) ||
                url.contains("/share/", true) ||
                url.contains("fb.com/", true)
            ) {
                FastMediaExtractor.resolveRedirectChainSafely(
                    startUrl = url,
                    userAgent = DESKTOP_UA,
                    stopIfPathContains = listOf("/watch", "/reel", "/videos", "/posts", "/permalink", "/photo"),
                    extraHeaders = FACEBOOK_NAV_HEADERS,
                )
            } else {
                url
            }

        val cleanUrl = resolvedUrl.trim()
        val wwwUrl = toFacebookSubdomain(cleanUrl, "www.facebook.com")
        val mobileUrl = toFacebookSubdomain(cleanUrl, "m.facebook.com")

        // Prefer www.facebook.com first because it serves complete Relay JSON (all_subattachments/photo_image/video)
        val wwwResult =
            FastMediaExtractor.fetchTextWithFinalUrl(
                wwwUrl,
                DESKTOP_UA,
                cookieHeader,
                "https://www.facebook.com/",
                extraHeaders = FACEBOOK_NAV_HEADERS,
            )?.let { (finalUrl, html) ->
                extractFacebookFromHtml(html, finalUrl.ifBlank { cleanUrl }, DESKTOP_UA, cookieHeader)
            }
        if (wwwResult != null) return wwwResult

        val mobileResult =
            FastMediaExtractor.fetchTextWithFinalUrl(
                mobileUrl,
                MOBILE_CHROME_UA,
                cookieHeader,
                "https://m.facebook.com/",
                extraHeaders = FACEBOOK_NAV_HEADERS,
            )?.let { (finalUrl, html) ->
                extractFacebookFromHtml(html, finalUrl.ifBlank { cleanUrl }, MOBILE_CHROME_UA, cookieHeader)
            }
        if (mobileResult != null) return mobileResult

        // Fallback to Chromium WebView: real Chrome TLS + JS Relay hydration + WebView login cookies
        val captured = HeadlessWebViewExtractor.loadAndCapture(wwwUrl) ?: return null
        return extractFacebookFromCapturedPage(captured)
    }

    internal fun extractFacebookFromCapturedPage(captured: WebViewCapturedPage): FastExtractResult? {
        val cleanSourceUrl = toFacebookSubdomain(captured.finalUrl, "www.facebook.com")
        val capturedVideos =
            (captured.interceptedVideos + captured.domVideos)
                .map { FastMediaExtractor.unescapeJsonUrl(it) }
                .filter { it.startsWith("http") }
                .distinct()

        // Try HTML/JSON extractor first (yields HD/SD labels + title + og:image)
        extractFacebookFromHtml(
            html = captured.html,
            sourceUrl = cleanSourceUrl,
            userAgent = captured.userAgent.ifBlank { MOBILE_CHROME_UA },
            cookieHeader = captured.cookieHeader,
        )?.let { result ->
            // Prefer VideoInfo if we got it, OR upgrade gallery if a video stream was also intercepted
            if (result is FastExtractResult.SingleInfo || capturedVideos.isEmpty()) {
                return result
            }
        }

        val rawTitle =
            captured.title
                .replace(" | Facebook", "")
                .replace(" - Facebook", "")
                .trim()
                .take(100)
                .ifBlank { "Facebook Media" }

        if (capturedVideos.isNotEmpty()) {
            val mp4Candidates =
                capturedVideos.filter { it.substringBefore('?').endsWith(".mp4", ignoreCase = true) || !it.contains(".m3u8", ignoreCase = true) }
            val primaryUrl = mp4Candidates.firstOrNull() ?: capturedVideos.first()
            val thumb =
                FastMediaExtractor.extractMetaContent(captured.html, "og:image")?.takeIf { it.startsWith("http") }
                    ?: (captured.interceptedImages + captured.domImages).firstOrNull { !isFacebookStaticOrTinyImage(it) }
            return FastExtractResult.SingleInfo(
                VideoInfo(
                    id = cleanSourceUrl.hashCode().toUInt().toString(16),
                    title = rawTitle,
                    uploader = "Facebook",
                    thumbnail = thumb,
                    originalUrl = cleanSourceUrl,
                    webpageUrl = cleanSourceUrl,
                    extractor = "facebook",
                    extractorKey = "Facebook",
                    ext = if (primaryUrl.contains(".m3u8", ignoreCase = true)) "m3u8" else "mp4",
                    vcodec = "avc1",
                    acodec = "mp4a",
                    formats =
                        capturedVideos.take(4).mapIndexed { idx, vidUrl ->
                            Format(
                                formatId = if (idx == 0) "hd" else "alt_$idx",
                                formatNote = if (idx == 0) "HD" else "Stream ${idx + 1}",
                                ext = if (vidUrl.contains(".m3u8", ignoreCase = true)) "m3u8" else "mp4",
                                url = vidUrl,
                                vcodec = "avc1",
                                acodec = "mp4a",
                            )
                        },
                )
            )
        }

        val fallbackImages =
            (captured.interceptedImages + captured.domImages)
                .map { FastMediaExtractor.unescapeJsonUrl(it) }
                .filter { it.startsWith("http") && !isFacebookStaticOrTinyImage(it) }
                .distinct()
                .take(30)
        if (fallbackImages.isEmpty()) return null
        val items =
            fallbackImages.mapIndexed { idx, imgUrl ->
                val ext = FastMediaExtractor.guessImageExtFromUrl(imgUrl, fallback = "jpg")
                GalleryMediaItem(
                    id = idx.toString(),
                    mediaUrl = imgUrl,
                    thumbnailUrl = imgUrl,
                    fileExtension = ext,
                    isGif = ext == "gif",
                    refererUrl = cleanSourceUrl,
                    cookieHeader = captured.cookieHeader,
                    userAgent = captured.userAgent.ifBlank { MOBILE_CHROME_UA },
                )
            }
        return FastExtractResult.Gallery(
            MediaGalleryResult(
                sourceUrl = cleanSourceUrl,
                title = rawTitle,
                author = "Facebook",
                extractorKey = "Facebook",
                items = items,
            )
        )
    }

    internal fun extractFacebookFromHtml(
        html: String,
        sourceUrl: String,
        userAgent: String,
        cookieHeader: String,
    ): FastExtractResult? {
        val cleanSourceUrl = toFacebookSubdomain(sourceUrl, "www.facebook.com")
        val rawTitle =
            FastMediaExtractor.extractMetaContent(html, "og:title")
                ?: FastMediaExtractor.extractHtmlTitle(html)
                ?: "Facebook Media"
        val title =
            rawTitle
                .replace(" | Facebook", "")
                .replace(" - Facebook", "")
                .trim()
                .take(100)
                .ifBlank { "Facebook Media" }

        // 1. Check Relay <script type="application/json"> story payload scoped to target post/reel ID first
        val relayStory = extractFacebookRelayStoryMedia(html, cleanSourceUrl)
        val thumb =
            FastMediaExtractor.extractMetaContent(html, "og:image")
                ?.takeIf { it.startsWith("http") }

        if (relayStory != null) {
            val relayTitle = relayStory.title?.takeIf { it.isNotBlank() } ?: title
            if (relayStory.videos.isNotEmpty()) {
                val bestVideo = relayStory.videos.first()
                val altVideo = relayStory.videos.drop(1).firstOrNull { it != bestVideo }
                val formats = buildList {
                    add(
                        Format(
                            formatId = "hd",
                            formatNote = "HD",
                            ext = "mp4",
                            url = bestVideo,
                            height = 720.0,
                            vcodec = "avc1",
                            acodec = "mp4a",
                        )
                    )
                    if (altVideo != null) {
                        add(
                            Format(
                                formatId = "sd",
                                formatNote = "SD",
                                ext = "mp4",
                                url = altVideo,
                                height = 360.0,
                                vcodec = "avc1",
                                acodec = "mp4a",
                            )
                        )
                    }
                }
                return FastExtractResult.SingleInfo(
                    VideoInfo(
                        id = cleanSourceUrl.hashCode().toUInt().toString(16),
                        title = relayTitle,
                        uploader = "Facebook",
                        thumbnail = thumb,
                        originalUrl = cleanSourceUrl,
                        webpageUrl = cleanSourceUrl,
                        extractor = "facebook",
                        extractorKey = "Facebook",
                        ext = "mp4",
                        vcodec = "avc1",
                        acodec = "mp4a",
                        formats = formats,
                    )
                )
            }
            if (relayStory.images.isNotEmpty()) {
                val items =
                    relayStory.images.take(30).mapIndexed { idx, imgUrl ->
                        val ext = FastMediaExtractor.guessImageExtFromUrl(imgUrl, fallback = "jpg")
                        GalleryMediaItem(
                            id = idx.toString(),
                            mediaUrl = imgUrl,
                            thumbnailUrl = imgUrl,
                            fileExtension = ext,
                            isGif = ext == "gif",
                            refererUrl = cleanSourceUrl,
                            cookieHeader = cookieHeader,
                            userAgent = userAgent,
                        )
                    }
                return FastExtractResult.Gallery(
                    MediaGalleryResult(
                        sourceUrl = cleanSourceUrl,
                        title = relayTitle,
                        author = "Facebook",
                        extractorKey = "Facebook",
                        items = items,
                    )
                )
            }
        }

        // 2. Check embedded HD / SD MP4 stream URLs in script JSON or HTML video tags
        val hdUrl =
            findFacebookJsonVideoUrl(html, listOf("browser_native_hd_url", "playable_url_quality_hd", "hd_src_no_ratelimit", "hd_src"))
        val sdUrl =
            findFacebookJsonVideoUrl(html, listOf("browser_native_sd_url", "playable_url", "sd_src_no_ratelimit", "sd_src"))
                ?: FastMediaExtractor.extractMetaContent(html, "og:video:secure_url")
                ?: FastMediaExtractor.extractMetaContent(html, "og:video")
                ?: Regex("""<video[^>]+src=["']([^"']+\.mp4[^"']*)["']""", RegexOption.IGNORE_CASE)
                    .find(html)
                    ?.groupValues
                    ?.getOrNull(1)
                    ?.let { FastMediaExtractor.decodeHtmlEntities(it) }
                ?: Regex("""href=["'](/video_redirect/\?src=[^"']+)["']""", RegexOption.IGNORE_CASE)
                    .find(html)
                    ?.groupValues
                    ?.getOrNull(1)
                    ?.substringAfter("src=")
                    ?.substringBefore('&')
                    ?.let { java.net.URLDecoder.decode(it, "UTF-8") }

        val validHd = hdUrl?.takeIf { it.startsWith("http") }
        val validSd = sdUrl?.takeIf { it.startsWith("http") && it != validHd }

        if (validHd != null || validSd != null) {
            val formats = buildList {
                if (validHd != null) {
                    add(
                        Format(
                            formatId = "hd",
                            formatNote = "HD",
                            ext = "mp4",
                            url = validHd,
                            height = 720.0,
                            vcodec = "avc1",
                            acodec = "mp4a",
                        )
                    )
                }
                if (validSd != null) {
                    add(
                        Format(
                            formatId = "sd",
                            formatNote = "SD",
                            ext = "mp4",
                            url = validSd,
                            height = 360.0,
                            vcodec = "avc1",
                            acodec = "mp4a",
                        )
                    )
                }
            }
            return FastExtractResult.SingleInfo(
                VideoInfo(
                    id = cleanSourceUrl.hashCode().toUInt().toString(16),
                    title = title,
                    uploader = "Facebook",
                    thumbnail = thumb,
                    originalUrl = cleanSourceUrl,
                    webpageUrl = cleanSourceUrl,
                    extractor = "facebook",
                    extractorKey = "Facebook",
                    ext = "mp4",
                    vcodec = "avc1",
                    acodec = "mp4a",
                    formats = formats,
                )
            )
        }

        // 2. Collect multi-image / photo post URLs (fbcdn scontent high-res photos)
        val imageUrls = LinkedHashSet<String>()
        val imgRegex =
            Regex("""(?:https?:)?//scontent[^"'\s\\<>]+(?:\.(?:jpg|jpeg|png|webp)(?:\?[^"'\s\\<>]*)?)""", RegexOption.IGNORE_CASE)
        imgRegex.findAll(html).forEach { match ->
            val unescaped = FastMediaExtractor.unescapeJsonUrl(match.value).let {
                if (it.startsWith("//")) "https:$it" else it
            }
            if (!isFacebookStaticOrTinyImage(unescaped)) {
                imageUrls.add(unescaped)
            }
        }
        if (imageUrls.isEmpty() && thumb != null && !isFacebookStaticOrTinyImage(thumb)) {
            imageUrls.add(thumb)
        }

        if (imageUrls.isEmpty()) return null
        val items =
            imageUrls.take(30).mapIndexed { idx, imgUrl ->
                val ext = FastMediaExtractor.guessImageExtFromUrl(imgUrl, fallback = "jpg")
                GalleryMediaItem(
                    id = idx.toString(),
                    mediaUrl = imgUrl,
                    thumbnailUrl = imgUrl,
                    fileExtension = ext,
                    isGif = ext == "gif",
                    refererUrl = cleanSourceUrl,
                    cookieHeader = cookieHeader,
                    userAgent = userAgent,
                )
            }
        return FastExtractResult.Gallery(
            MediaGalleryResult(
                sourceUrl = cleanSourceUrl,
                title = title,
                author = "Facebook",
                extractorKey = "Facebook",
                items = items,
            )
        )
    }

    private data class FacebookRelayStoryMedia(
        val title: String?,
        val videos: List<String>,
        val images: List<String>,
    )

    private fun extractFacebookTargetId(sourceUrl: String): String? =
        Regex("""/(?:permalink|posts|videos|reel|reels)/(\d+)""").find(sourceUrl)?.groupValues?.getOrNull(1)
            ?: Regex("""[?&](?:story_fbid|v|fbid)=(\d+)""").find(sourceUrl)?.groupValues?.getOrNull(1)

    private fun extractFacebookRelayStoryMedia(html: String, sourceUrl: String): FacebookRelayStoryMedia? {
        val targetId = extractFacebookTargetId(sourceUrl)
        val scriptRegex =
            Regex(
                """<script[^>]*type=["']application/json["'][^>]*>(.*?)</script>""",
                setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
            )

        val videos = LinkedHashSet<String>()
        val images = LinkedHashSet<String>()
        var storyTitle: String? = null

        fun addUrl(target: LinkedHashSet<String>, raw: String?) {
            val clean = raw?.let { FastMediaExtractor.unescapeJsonUrl(it) }?.trim() ?: return
            if (clean.startsWith("http")) target.add(clean)
        }

        fun collectMediaNode(media: JsonObject?) {
            if (media == null) return
            for (key in listOf("browser_native_hd_url", "playable_url_quality_hd", "browser_native_sd_url", "playable_url")) {
                addUrl(videos, media[key].asStr())
            }
            media["videoDeliveryLegacyFields"].asObj()?.let { vdl ->
                for (key in listOf("browser_native_hd_url", "browser_native_sd_url")) {
                    addUrl(videos, vdl[key].asStr())
                }
            }
            for (imgKey in listOf("viewer_image", "photo_image", "image")) {
                val uri = media[imgKey].asObj()?.get("uri").asStr().orEmpty()
                if (uri.startsWith("http") && !isFacebookStaticOrTinyImage(uri)) {
                    addUrl(images, uri)
                    break
                }
            }
        }

        fun walkJson(node: JsonElement?) {
            when (node) {
                is JsonObject -> {
                    val postId = node["post_id"].asStr().orEmpty()
                    val nodeId = node["id"].asStr().orEmpty()
                    val attachments = node["attachments"].asArr()
                    val matchesTarget =
                        targetId == null ||
                            postId == targetId ||
                            nodeId == targetId
                    if (attachments != null && attachments.isNotEmpty() && matchesTarget) {
                        if (storyTitle.isNullOrBlank()) {
                            storyTitle =
                                node["message"]
                                    .asObj()
                                    ?.get("text")
                                    .asStr()
                                    ?.trim()
                                    ?.take(100)
                                    ?.takeIf { it.isNotBlank() }
                        }
                        for (el in attachments) {
                            val att = el.asObj() ?: continue
                            val styleAtt = att["styles"].asObj()?.get("attachment").asObj()
                            val subNodes =
                                styleAtt?.get("all_subattachments").asObj()?.get("nodes").asArr()
                                    ?: att["all_subattachments"].asObj()?.get("nodes").asArr()
                            if (subNodes != null) {
                                for (subEl in subNodes) {
                                    val sn = subEl.asObj() ?: continue
                                    collectMediaNode(sn["media"].asObj())
                                }
                            }
                            collectMediaNode(styleAtt?.get("media").asObj())
                            collectMediaNode(att["media"].asObj())
                        }
                    } else if (targetId != null && (nodeId == targetId || node["video_id"].asStr() == targetId)) {
                        collectMediaNode(node)
                    }
                    node.values.forEach { walkJson(it) }
                }
                is JsonArray -> {
                    node.forEach { walkJson(it) }
                }
                else -> Unit
            }
        }

        for (match in scriptRegex.findAll(html)) {
            val raw = match.groupValues.getOrNull(1)?.trim().orEmpty()
            if (raw.isEmpty()) continue
            if (targetId != null && !raw.contains(targetId)) continue
            if (!raw.contains("all_subattachments") &&
                !raw.contains("photo_image") &&
                !raw.contains("viewer_image") &&
                !raw.contains("browser_native_")
            ) {
                continue
            }
            val parsed = runCatching { relayJson.parseToJsonElement(raw) }.getOrNull() ?: continue
            walkJson(parsed)
            if (targetId != null && (videos.isNotEmpty() || images.isNotEmpty())) {
                break
            }
        }

        if (videos.isEmpty() && images.isEmpty()) return null
        return FacebookRelayStoryMedia(
            title = storyTitle,
            videos = videos.toList(),
            images = images.toList(),
        )
    }

    private fun findFacebookJsonVideoUrl(html: String, keys: List<String>): String? {
        for (key in keys) {
            val regex = Regex("""["']$key["']\s*:\s*["'](https?:[^"']+)["']""")
            val match = regex.find(html)?.groupValues?.getOrNull(1)
            if (!match.isNullOrBlank()) {
                val unescaped = FastMediaExtractor.unescapeJsonUrl(match)
                if (unescaped.startsWith("http")) return unescaped
            }
        }
        return null
    }

    private fun isFacebookStaticOrTinyImage(url: String): Boolean {
        val lower = url.lowercase(Locale.US)
        return lower.contains("rsrc.php") ||
            lower.contains("emoji.php") ||
            lower.contains("s50x50") ||
            lower.contains("p50x50") ||
            lower.contains("s40x40") ||
            lower.contains("p40x40") ||
            lower.contains("s32x32") ||
            lower.contains("p32x32") ||
            lower.contains("s60x60") ||
            lower.contains("t39.30808-1") ||
            lower.contains("/images/icons/")
    }

    private fun toFacebookSubdomain(url: String, subdomain: String): String =
        url.replace(Regex("""https?://(?:www|m|mbasic|web|touch)\.facebook\.com""", RegexOption.IGNORE_CASE), "https://$subdomain")

    fun extractInstagramViaApiA1(
        sourceUrl: String,
        cleanUrl: String,
        shortcode: String,
        cookieHeader: String,
        allowVideoFallback: Boolean,
    ): FastExtractResult? =
        runCatching {
            val endpoint = "$cleanUrl/?__a=1&__d=dis"
            val req =
                Request.Builder()
                    .url(endpoint)
                    .get()
                    .header("User-Agent", MOBILE_SAFARI_UA)
                    .header("X-IG-App-ID", "936619743392459")
                    .header("Accept", "application/json, */*;q=0.8")
                    .header("Referer", "https://www.instagram.com/")
                    .apply { if (cookieHeader.isNotBlank()) header("Cookie", cookieHeader) }
                    .build()
            val body =
                FastMediaExtractor.httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching null
                    val ctype = resp.header("Content-Type").orEmpty().lowercase(Locale.US)
                    if (!ctype.contains("json")) return@runCatching null
                    resp.body?.string()
                } ?: return@runCatching null

            val root = JSONObject(body)
            val item = root.optJSONArray("items")?.optJSONObject(0) ?: return@runCatching null
            val userObj = item.optJSONObject("user")
            val owner = userObj?.optString("username")?.takeIf { it.isNotBlank() } ?: "Instagram"
            val caption = item.optJSONObject("caption")?.optString("text")?.trim().orEmpty()
            val title = caption.take(80).ifBlank { "Instagram ($owner)" }

            val carousel = item.optJSONArray("carousel_media")
            if (carousel != null && carousel.length() > 0) {
                val galleryItems = mutableListOf<GalleryMediaItem>()
                for (i in 0 until carousel.length()) {
                    val slide = carousel.optJSONObject(i) ?: continue
                    val videoUrl = pickBestInstagramVersion(slide.optJSONArray("video_versions"))
                    val imageUrl =
                        pickBestInstagramVersion(
                            slide.optJSONObject("image_versions2")?.optJSONArray("candidates")
                        )
                    if (videoUrl != null) {
                        galleryItems.add(
                            GalleryMediaItem(
                                id = galleryItems.size.toString(),
                                mediaUrl = videoUrl,
                                thumbnailUrl = imageUrl ?: videoUrl,
                                fileExtension = "mp4",
                                isVideo = true,
                                refererUrl = "https://www.instagram.com/",
                                userAgent = MOBILE_SAFARI_UA,
                            )
                        )
                    } else if (imageUrl != null) {
                        val ext = FastMediaExtractor.guessImageExtFromUrl(imageUrl, fallback = "jpg")
                        galleryItems.add(
                            GalleryMediaItem(
                                id = galleryItems.size.toString(),
                                mediaUrl = imageUrl,
                                thumbnailUrl = imageUrl,
                                fileExtension = ext,
                                isGif = ext == "gif",
                                refererUrl = "https://www.instagram.com/",
                                userAgent = MOBILE_SAFARI_UA,
                            )
                        )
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
            }

            val videoUrl = pickBestInstagramVersion(item.optJSONArray("video_versions"))
            val imageUrl =
                pickBestInstagramVersion(
                    item.optJSONObject("image_versions2")?.optJSONArray("candidates")
                )
            if (videoUrl != null) {
                if (!allowVideoFallback) return@runCatching null
                return@runCatching FastExtractResult.SingleInfo(
                    VideoInfo(
                        id = shortcode,
                        title = title,
                        uploader = owner,
                        thumbnail = imageUrl,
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

            if (imageUrl != null) {
                val ext = FastMediaExtractor.guessImageExtFromUrl(imageUrl, fallback = "jpg")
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
                                    mediaUrl = imageUrl,
                                    thumbnailUrl = imageUrl,
                                    fileExtension = ext,
                                    isGif = ext == "gif",
                                    refererUrl = "https://www.instagram.com/",
                                    userAgent = MOBILE_SAFARI_UA,
                                )
                            ),
                    )
                )
            }
            null
        }.getOrNull()

    private fun pickBestInstagramVersion(arr: JSONArray?): String? {
        if (arr == null || arr.length() == 0) return null
        var bestW = -1
        var bestUrl: String? = null
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val u = obj.optString("url").takeIf { it.startsWith("http") } ?: continue
            val w = obj.optInt("width", 0)
            if (w >= bestW) {
                bestW = w
                bestUrl = u
            }
        }
        return bestUrl
    }

    /**
     * Deeply searches Pinterest `__PWS_DATA__`, Relay GraphQL payloads, and raw HTML for `.mp4`
     * and `.m3u8` streams (regular video pins, story_pin_data / Idea Pins, carousel pins) BEFORE
     * falling back to `og:image`.
     */
    internal fun derivePinterestVideoClipKey(url: String): String {
        val noQuery = url.substringBefore('?').substringBefore('#').lowercase(Locale.US)
        val rawStem = noQuery.substringAfterLast('/').substringBeforeLast('.')
        val normalizedStem = rawStem.replace(Regex("""(?:_t\d+|_hls|_\d{3,4}[pw])$"""), "")
        return if (normalizedStem.length >= 16 && normalizedStem.all { it.isLetterOrDigit() || it == '_' || it == '-' }) {
            normalizedStem
        } else {
            Regex("""/videos/(?:mc|iht|hls|expmp4)?/?(?:\d+p/)?(.+?)\.(?:mp4|m3u8)$""", RegexOption.IGNORE_CASE)
                .find(noQuery)
                ?.groupValues
                ?.getOrNull(1)
                ?.replace(Regex("""(?:_t\d+|_hls|_\d{3,4}[pw])$"""), "")
                ?.trim('/')
                ?: noQuery
        }
    }

    internal fun deduplicatePinterestVideoUrls(urls: List<String>): List<String> {
        if (urls.isEmpty()) return emptyList()
        fun qualityScore(u: String): Int {
            val lower = u.lowercase(Locale.US)
            val extBonus = if (lower.contains(".mp4")) 10_000 else if (lower.contains(".m3u8")) 0 else 5_000
            val resScore =
                when {
                    lower.contains("/1080p/") -> 1080
                    lower.contains("/720p/") -> 720
                    lower.contains("/480p/") -> 480
                    lower.contains("/360p/") -> 360
                    lower.contains("/expmp4/") -> 700
                    else -> 500
                }
            return extBonus + resScore
        }

        val bestByClip = LinkedHashMap<String, String>()
        for (raw in urls) {
            val clean = raw.trim()
            if (!clean.startsWith("http")) continue
            val key = derivePinterestVideoClipKey(clean)
            val existing = bestByClip[key]
            if (existing == null || qualityScore(clean) > qualityScore(existing)) {
                bestByClip[key] = clean
            }
        }
        return bestByClip.values.toList()
    }

    internal fun extractPinterestVideoUrlsDeep(
        pwsRoot: JSONObject?,
        html: String,
        targetPinUrl: String = "",
    ): List<String> {
        val primaryCandidates = mutableListOf<String>()
        val fallbackCandidates = mutableListOf<String>()

        fun collectVideoUrl(raw: String?, dest: MutableList<String>) {
            val clean = raw?.let { FastMediaExtractor.unescapeJsonUrl(it) }?.trim().orEmpty()
            if (!clean.startsWith("http")) return
            val lower = clean.lowercase(Locale.US)
            if (lower.contains(".mp4") ||
                lower.contains(".m3u8") ||
                (lower.contains("pinimg.com/videos/") && !lower.contains("thumbnails"))
            ) {
                dest.add(clean)
            }
        }

        fun walkJson(node: Any?, dest: MutableList<String>) {
            when (node) {
                is JSONObject -> {
                    for (listKey in listOf("video_list", "videoList")) {
                        val vList = node.optJSONObject(listKey)
                        if (vList != null) {
                            val keys = vList.keys()
                            var bestMp4W = -1
                            var bestMp4: String? = null
                            var bestHlsW = -1
                            var bestHls: String? = null
                            while (keys.hasNext()) {
                                val k = keys.next()
                                val v = vList.optJSONObject(k) ?: continue
                                val u = FastMediaExtractor.unescapeJsonUrl(v.optString("url")).trim()
                                if (!u.startsWith("http")) continue
                                val w = v.optInt("width", 0)
                                val lowerU = u.lowercase(Locale.US)
                                if (lowerU.contains(".mp4")) {
                                    if (w >= bestMp4W) {
                                        bestMp4W = w
                                        bestMp4 = u
                                    }
                                } else if (lowerU.contains(".m3u8") || k.contains("HLS", ignoreCase = true)) {
                                    if (w >= bestHlsW) {
                                        bestHlsW = w
                                        bestHls = u
                                    }
                                }
                            }
                            if (bestMp4 != null) dest.add(bestMp4)
                            if (bestHls != null) dest.add(bestHls)
                        }
                    }
                    for (directKey in listOf("video_url", "videoUrl")) {
                        collectVideoUrl(node.optString(directKey), dest)
                    }
                    val keys = node.keys()
                    while (keys.hasNext()) {
                        walkJson(node.opt(keys.next()), dest)
                    }
                }
                is JSONArray -> {
                    for (i in 0 until node.length()) {
                        walkJson(node.opt(i), dest)
                    }
                }
            }
        }

        val pinId = Regex("""/pin/(\d+)""").find(targetPinUrl)?.groupValues?.getOrNull(1)
        if (pwsRoot != null) {
            val pinsObj =
                pwsRoot.optJSONObject("props")
                    ?.optJSONObject("initialReduxState")
                    ?.optJSONObject("pins")
            val primaryPinObj =
                when {
                    pinId != null && pinsObj?.optJSONObject(pinId) != null -> pinsObj.optJSONObject(pinId)
                    pinsObj != null && pinsObj.length() > 0 -> {
                        val firstKey = pinsObj.keys().next()
                        pinsObj.optJSONObject(firstKey)
                    }
                    else -> null
                }
            if (primaryPinObj != null) {
                walkJson(primaryPinObj, primaryCandidates)
            }
            if (primaryCandidates.isEmpty()) {
                walkJson(pwsRoot, fallbackCandidates)
            }
        }

        Regex("""window\.__PWS_RELAY_REGISTER_COMPLETED_REQUEST__\([^,]+,\s*(\{.*?\})\);""")
            .findAll(html)
            .forEach { match ->
                runCatching {
                    val obj = JSONObject(match.groupValues[1])
                    val pinData = obj.optJSONObject("data")?.optJSONObject("v3GetPinQueryv2")?.optJSONObject("data")
                    if (pinData != null) {
                        walkJson(pinData, primaryCandidates)
                    } else if (primaryCandidates.isEmpty()) {
                        walkJson(obj, fallbackCandidates)
                    }
                }
            }

        val ogVid =
            FastMediaExtractor.extractMetaContent(html, "og:video")
                ?: FastMediaExtractor.extractMetaContent(html, "og:video:secure_url")
                ?: FastMediaExtractor.extractMetaContent(html, "twitter:player:stream")
        if (!ogVid.isNullOrBlank()) {
            collectVideoUrl(ogVid, primaryCandidates)
        }

        if (primaryCandidates.isEmpty() && fallbackCandidates.isEmpty()) {
            Regex("""https?://v\d*\.pinimg\.com/videos/[^"'\s\\<>]+\.(?:mp4|m3u8)(?:\?[^"'\s\\<>]*)?""", RegexOption.IGNORE_CASE)
                .findAll(html)
                .forEach { m -> collectVideoUrl(m.value, fallbackCandidates) }
        }

        val rawCombined = primaryCandidates.ifEmpty { fallbackCandidates }
        return deduplicatePinterestVideoUrls(rawCombined)
    }

    internal fun looksLikePinterestVideoPin(pwsRoot: JSONObject?, html: String): Boolean {
        if (pwsRoot != null) {
            val raw = pwsRoot.toString()
            if (raw.contains("\"video_list\"") ||
                raw.contains("\"videoList\"") ||
                raw.contains("\"story_pin_data\"") ||
                raw.contains("\"storyPinData\"") ||
                raw.contains("\"videos\"")
            ) {
                return true
            }
        }
        return html.contains("v.pinimg.com/videos", ignoreCase = true) ||
            html.contains("pinimg.com/videos/", ignoreCase = true) ||
            html.contains("\"is_playable\":true", ignoreCase = true) ||
            html.contains("\"isPlayable\":true", ignoreCase = true) ||
            html.contains("\"video_list\"", ignoreCase = true) ||
            html.contains("\"videoList\"", ignoreCase = true) ||
            html.contains("\"story_pin_data\"", ignoreCase = true) ||
            html.contains("\"storyPinData\"", ignoreCase = true) ||
            html.contains("og:video", ignoreCase = true)
    }
}
