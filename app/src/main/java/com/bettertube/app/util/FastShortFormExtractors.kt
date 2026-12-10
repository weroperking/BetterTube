package com.bettertube.app.util

import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull

/**
 * Dedicated native fast extractors for short-form social and regional video platforms:
 * Threads (threads.net / threads.com data-sjs Relay JSON),
 * Snapchat (Spotlight + t.snapchat.com __NEXT_DATA__ / JSON-LD / og:video),
 * Kwai (kwai-video.com / kwai.com __INITIAL_STATE__ / photoInfo / srcNoMark),
 * and OK.ru (data-options flashvars fallback when yt-dlp fails).
 */
internal object FastShortFormExtractors {

    private const val DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/132.0.0.0 Safari/537.36"
    private const val MOBILE_SAFARI_UA =
        "Mozilla/5.0 (iPhone; CPU iPhone OS 17_5 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.5 Mobile/15E148 Safari/604.1"

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private fun JsonElement?.asObj(): JsonObject? = this as? JsonObject

    private fun JsonElement?.asArr(): JsonArray? = this as? JsonArray

    private fun JsonElement?.asStr(): String? = (this as? JsonPrimitive)?.contentOrNull

    private fun JsonElement?.asLong(): Long? = (this as? JsonPrimitive)?.longOrNull

    private fun JsonElement?.asInt(): Int? = (this as? JsonPrimitive)?.intOrNull

    private fun parseJsonObject(raw: String): JsonObject? =
        runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()

    private fun parseJsonArray(raw: String): JsonArray? =
        runCatching { json.parseToJsonElement(raw).asArr() }.getOrNull()

    private val THREADS_NAV_HEADERS =
        mapOf(
            "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8",
            "Accept-Language" to "en-US,en;q=0.9",
            "Sec-Fetch-Dest" to "document",
            "Sec-Fetch-Mode" to "navigate",
            "Sec-Fetch-Site" to "none",
            "Sec-Fetch-User" to "?1",
        )

    // ============================================================================================
    // THREADS (threads.net / threads.com)
    // ============================================================================================

    suspend fun extractThreadsFast(
        url: String,
        cookieHeader: String = "",
        allowVideoFallback: Boolean = true,
    ): FastExtractResult? {
        val cleanUrl = url.substringBefore('?').trimEnd('/')
        val netUrl = cleanUrl.replace("://www.threads.com", "://www.threads.net", ignoreCase = true)
            .replace("://threads.com", "://www.threads.net", ignoreCase = true)
        val comUrl = cleanUrl.replace("://www.threads.net", "://www.threads.com", ignoreCase = true)
            .replace("://threads.net", "://www.threads.com", ignoreCase = true)

        val embedUrl = "$netUrl/embed"

        val fastResult =
            FastMediaExtractor.raceFirstNonNull(
                {
                    val (finalUrl, html) =
                        FastMediaExtractor.fetchTextWithFinalUrl(
                            url = comUrl,
                            userAgent = MOBILE_SAFARI_UA,
                            cookieHeader = cookieHeader,
                            referer = "",
                            extraHeaders = THREADS_NAV_HEADERS,
                        ) ?: return@raceFirstNonNull null
                    parseThreadsFromHtml(
                        html = html,
                        sourceUrl = finalUrl.ifBlank { cleanUrl },
                        userAgent = MOBILE_SAFARI_UA,
                        cookieHeader = cookieHeader,
                        allowVideoFallback = allowVideoFallback,
                    )
                },
                {
                    val (finalUrl, html) =
                        FastMediaExtractor.fetchTextWithFinalUrl(
                            url = netUrl,
                            userAgent = DESKTOP_UA,
                            cookieHeader = cookieHeader,
                            referer = "",
                            extraHeaders = THREADS_NAV_HEADERS,
                        ) ?: return@raceFirstNonNull null
                    parseThreadsFromHtml(
                        html = html,
                        sourceUrl = finalUrl.ifBlank { cleanUrl },
                        userAgent = DESKTOP_UA,
                        cookieHeader = cookieHeader,
                        allowVideoFallback = allowVideoFallback,
                    )
                },
                {
                    val (finalUrl, html) =
                        FastMediaExtractor.fetchTextWithFinalUrl(
                            url = embedUrl,
                            userAgent = DESKTOP_UA,
                            cookieHeader = cookieHeader,
                            referer = "https://www.threads.com/",
                            extraHeaders = THREADS_NAV_HEADERS,
                        ) ?: return@raceFirstNonNull null
                    parseThreadsFromHtml(
                        html = html,
                        sourceUrl = finalUrl.ifBlank { cleanUrl },
                        userAgent = DESKTOP_UA,
                        cookieHeader = cookieHeader,
                        allowVideoFallback = allowVideoFallback,
                    )
                },
            )
        if (fastResult != null) return fastResult

        val captured = HeadlessWebViewExtractor.loadAndCapture(comUrl) ?: return null
        return parseThreadsFromHtml(
            html = captured.html,
            sourceUrl = captured.finalUrl.ifBlank { cleanUrl },
            userAgent = captured.userAgent.ifBlank { MOBILE_SAFARI_UA },
            cookieHeader = captured.cookieHeader.ifBlank { cookieHeader },
            allowVideoFallback = allowVideoFallback,
            extraVideos = captured.interceptedVideos + captured.domVideos,
            extraImages = captured.interceptedImages + captured.domImages,
            fallbackTitle = captured.title,
        )
    }

    internal fun parseThreadsFromHtml(
        html: String,
        sourceUrl: String,
        userAgent: String = MOBILE_SAFARI_UA,
        cookieHeader: String = "",
        allowVideoFallback: Boolean = true,
        extraVideos: List<String> = emptyList(),
        extraImages: List<String> = emptyList(),
        fallbackTitle: String = "",
    ): FastExtractResult? {
        val items = mutableListOf<GalleryMediaItem>()
        val seenMedia = LinkedHashSet<String>()
        var author = "Threads"
        var caption = ""

        fun addGalleryItem(
            mediaUrl: String,
            thumbUrl: String,
            isVideo: Boolean,
        ) {
            val clean = FastMediaExtractor.unescapeJsonUrl(mediaUrl)
            if (!clean.startsWith("http") || !seenMedia.add(clean)) return
            if (!isVideo && isThreadsAvatarOrUi(clean)) return
            val ext =
                if (isVideo) {
                    if (clean.contains(".m3u8", ignoreCase = true)) "m3u8" else "mp4"
                } else {
                    FastMediaExtractor.guessImageExtFromUrl(clean, fallback = "jpg")
                }
            items.add(
                GalleryMediaItem(
                    id = items.size.toString(),
                    mediaUrl = clean,
                    thumbnailUrl = FastMediaExtractor.unescapeJsonUrl(thumbUrl).takeIf { it.startsWith("http") } ?: clean,
                    fileExtension = ext,
                    isGif = !isVideo && ext == "gif",
                    isVideo = isVideo,
                    refererUrl = "https://www.threads.com/",
                    cookieHeader = cookieHeader,
                    userAgent = userAgent,
                )
            )
        }

        fun extractPostObject(post: JsonObject) {
            post["user"].asObj()?.get("username")?.asStr()?.takeIf { it.isNotBlank() }?.let {
                author = if (it.startsWith("@")) it else "@$it"
            }
            val capText = post["caption"].asObj()?.get("text")?.asStr()?.trim().orEmpty()
            if (capText.isNotBlank() && caption.isBlank()) {
                caption = capText
            }

            val carousel = post["carousel_media"].asArr()
            if (!carousel.isNullOrEmpty()) {
                for (slideEl in carousel) {
                    val slide = slideEl.asObj() ?: continue
                    val vid = pickBestTypedVersion(slide["video_versions"].asArr())
                    val img = pickBestTypedVersion(slide["image_versions2"].asObj()?.get("candidates").asArr())
                    if (vid != null) {
                        addGalleryItem(vid, img ?: vid, isVideo = true)
                    } else if (img != null) {
                        addGalleryItem(img, img, isVideo = false)
                    }
                }
            }

            val vid = pickBestTypedVersion(post["video_versions"].asArr())
                ?: post["video_url"].asStr()?.takeIf { it.startsWith("http") }
            val img = pickBestTypedVersion(post["image_versions2"].asObj()?.get("candidates").asArr())
                ?: post["display_url"].asStr()?.takeIf { it.startsWith("http") }
            if (vid != null) {
                addGalleryItem(vid, img ?: vid, isVideo = true)
            } else if (img != null) {
                addGalleryItem(img, img, isVideo = false)
            }
        }

        fun walkThreadsJson(node: JsonElement?) {
            when (node) {
                is JsonObject -> {
                    val hasPostMedia =
                        node.containsKey("carousel_media") ||
                            node.containsKey("video_versions") ||
                            node.containsKey("image_versions2") ||
                            node.containsKey("text_post_app_info")
                    if (hasPostMedia && (node.containsKey("pk") || node.containsKey("id") || node.containsKey("code") || node.containsKey("carousel_media"))) {
                        extractPostObject(node)
                    }
                    node.values.forEach(::walkThreadsJson)
                }
                is JsonArray -> node.forEach(::walkThreadsJson)
                else -> Unit
            }
        }

        val sjsRegex =
            Regex(
                """<script[^>]*data-sjs[^>]*>(.*?)</script>""",
                setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
            )
        sjsRegex.findAll(html).forEach { match ->
            val rawJson = match.groupValues[1].trim()
            if (rawJson.startsWith("{") &&
                (rawJson.contains("video_versions") ||
                    rawJson.contains("image_versions2") ||
                    rawJson.contains("carousel_media"))
            ) {
                parseJsonObject(rawJson)?.let(::walkThreadsJson)
            }
        }

        if (items.isEmpty()) {
            Regex("""["\\]*video_url["\\]*\s*:\s*["\\]*(https?:(?:[^"\\]|\\(?!"))+)["\\]*""")
                .findAll(html)
                .forEach { m -> addGalleryItem(m.groupValues[1], m.groupValues[1], isVideo = true) }
            Regex("""["\\]*display_url["\\]*\s*:\s*["\\]*(https?:(?:[^"\\]|\\(?!"))+)["\\]*""")
                .findAll(html)
                .forEach { m -> addGalleryItem(m.groupValues[1], m.groupValues[1], isVideo = false) }
        }

        if (items.isEmpty()) {
            FastMediaExtractor.extractMetaContent(html, "og:video:secure_url")?.let {
                addGalleryItem(it, FastMediaExtractor.extractMetaContent(html, "og:image") ?: it, isVideo = true)
            }
            FastMediaExtractor.extractMetaContent(html, "og:video")?.let {
                addGalleryItem(it, FastMediaExtractor.extractMetaContent(html, "og:image") ?: it, isVideo = true)
            }
            if (items.isEmpty()) {
                FastMediaExtractor.extractMetaContent(html, "og:image")?.let {
                    addGalleryItem(it, it, isVideo = false)
                }
            }
        }

        extraVideos.forEach { addGalleryItem(it, extraImages.firstOrNull() ?: it, isVideo = true) }
        if (items.isEmpty()) {
            extraImages.forEach { addGalleryItem(it, it, isVideo = false) }
        }

        if (items.isEmpty()) return null

        val ogTitle = FastMediaExtractor.extractMetaContent(html, "og:title")
        val title =
            caption.take(100)
                .ifBlank { ogTitle?.take(100).orEmpty() }
                .ifBlank { fallbackTitle.take(100) }
                .ifBlank { "Threads Post" }

        val authorFromUrl =
            Regex("""threads\.(?:net|com)/@([^/?#]+)""", RegexOption.IGNORE_CASE)
                .find(sourceUrl)
                ?.groupValues
                ?.getOrNull(1)
                ?.let { "@$it" }
        val resolvedAuthor = if (author == "Threads" && authorFromUrl != null) authorFromUrl else author

        if (items.size == 1 && items[0].isVideo) {
            if (!allowVideoFallback) return null
            val vid = items[0]
            return FastExtractResult.SingleInfo(
                VideoInfo(
                    id = sourceUrl.hashCode().toUInt().toString(16),
                    title = title,
                    uploader = resolvedAuthor,
                    thumbnail = vid.thumbnailUrl.takeIf { it != vid.mediaUrl },
                    originalUrl = sourceUrl,
                    webpageUrl = sourceUrl,
                    extractor = "threads",
                    extractorKey = "Threads",
                    ext = vid.fileExtension,
                    vcodec = "avc1",
                    acodec = "mp4a",
                    formats =
                        listOf(
                            Format(
                                formatId = "direct",
                                ext = vid.fileExtension,
                                url = vid.mediaUrl,
                                vcodec = "avc1",
                                acodec = "mp4a",
                            )
                        ),
                )
            )
        }

        return FastExtractResult.Gallery(
            MediaGalleryResult(
                sourceUrl = sourceUrl,
                title = title,
                author = resolvedAuthor,
                extractorKey = "Threads",
                items = items,
            )
        )
    }

    private fun pickBestTypedVersion(arr: JsonArray?): String? {
        if (arr == null || arr.isEmpty()) return null
        var bestScore = -1L
        var bestUrl: String? = null
        for (el in arr) {
            val obj = el.asObj() ?: continue
            val u = obj["url"].asStr()?.takeIf { it.startsWith("http") } ?: continue
            val w = obj["width"].asLong() ?: 0L
            val h = obj["height"].asLong() ?: 0L
            val score = if (w > 0 && h > 0) w * h else w + h
            if (score >= bestScore) {
                bestScore = score
                bestUrl = u
            }
        }
        return bestUrl
    }

    private fun isThreadsAvatarOrUi(url: String): Boolean {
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

    // ============================================================================================
    // SNAPCHAT (snapchat.com/spotlight/... / t.snapchat.com/...)
    // ============================================================================================

    suspend fun extractSnapchatFast(
        url: String,
        cookieHeader: String = "",
    ): FastExtractResult? {
        val resolvedUrl =
            if (url.contains("t.snapchat.com", ignoreCase = true) ||
                url.contains("snapchat.com/t/", ignoreCase = true)
            ) {
                FastMediaExtractor.resolveRedirectChainSafely(
                    startUrl = url,
                    userAgent = DESKTOP_UA,
                    stopIfPathContains = listOf("/spotlight/", "/p/", "/add/"),
                )
            } else {
                url
            }

        val fastResult =
            FastMediaExtractor.raceFirstNonNull(
                {
                    val (finalUrl, html) =
                        FastMediaExtractor.fetchTextWithFinalUrl(
                            url = resolvedUrl,
                            userAgent = DESKTOP_UA,
                            cookieHeader = cookieHeader,
                            referer = "https://www.snapchat.com/",
                        ) ?: return@raceFirstNonNull null
                    parseSnapchatFromHtml(
                        html = html,
                        sourceUrl = finalUrl.ifBlank { resolvedUrl },
                        userAgent = DESKTOP_UA,
                        cookieHeader = cookieHeader,
                    )
                },
                {
                    val (finalUrl, html) =
                        FastMediaExtractor.fetchTextWithFinalUrl(
                            url = resolvedUrl,
                            userAgent = MOBILE_SAFARI_UA,
                            cookieHeader = cookieHeader,
                            referer = "https://www.snapchat.com/",
                        ) ?: return@raceFirstNonNull null
                    parseSnapchatFromHtml(
                        html = html,
                        sourceUrl = finalUrl.ifBlank { resolvedUrl },
                        userAgent = MOBILE_SAFARI_UA,
                        cookieHeader = cookieHeader,
                    )
                },
            )
        if (fastResult != null) return fastResult

        val captured = HeadlessWebViewExtractor.loadAndCapture(resolvedUrl) ?: return null
        return parseSnapchatFromHtml(
            html = captured.html,
            sourceUrl = captured.finalUrl.ifBlank { resolvedUrl },
            userAgent = captured.userAgent.ifBlank { DESKTOP_UA },
            cookieHeader = captured.cookieHeader.ifBlank { cookieHeader },
            extraVideos = captured.interceptedVideos + captured.domVideos,
            extraImages = captured.interceptedImages + captured.domImages,
            fallbackTitle = captured.title,
        )
    }

    internal fun parseSnapchatFromHtml(
        html: String,
        sourceUrl: String,
        userAgent: String = DESKTOP_UA,
        cookieHeader: String = "",
        extraVideos: List<String> = emptyList(),
        extraImages: List<String> = emptyList(),
        fallbackTitle: String = "",
    ): FastExtractResult? {
        val videoUrls = LinkedHashSet<String>()
        val imageUrls = LinkedHashSet<String>()
        var title = ""
        var author = "Snapchat"

        fun recordMedia(raw: String?) {
            val u = FastMediaExtractor.unescapeJsonUrl(raw.orEmpty())
            if (!u.startsWith("http")) return
            val lower = u.lowercase(Locale.US)
            if (lower.endsWith(".js") || lower.endsWith(".css") || lower.endsWith(".svg") || lower.contains("bitmoji")) {
                return
            }
            when {
                lower.contains(".mp4") || lower.contains(".m3u8") || lower.contains("mediaurl") || lower.contains("vid") ->
                    if (!lower.endsWith(".jpg") && !lower.endsWith(".png") && !lower.endsWith(".webp")) {
                        videoUrls.add(u)
                    } else {
                        imageUrls.add(u)
                    }
                lower.contains(".jpg") || lower.contains(".jpeg") || lower.contains(".png") || lower.contains(".webp") ->
                    imageUrls.add(u)
            }
        }

        // 1. __NEXT_DATA__
        val nextJsonStr = FastMediaExtractor.extractScriptTagJson(html, "__NEXT_DATA__")
        if (!nextJsonStr.isNullOrBlank()) {
            fun walkNext(node: JsonElement?) {
                when (node) {
                    is JsonObject -> {
                        if (title.isBlank()) {
                            title =
                                node["title"].asStr()?.takeIf { it.isNotBlank() }
                                    ?: node["storyTitle"].asObj()?.get("value").asStr()?.takeIf { it.isNotBlank() }
                                    ?: ""
                        }
                        val creator = node["creator"].asObj() ?: node["publicProfileInfo"].asObj()
                        if (creator != null) {
                            val handle =
                                creator["username"].asStr()?.takeIf { it.isNotBlank() }
                                    ?: creator["title"].asStr()?.takeIf { it.isNotBlank() }
                            if (!handle.isNullOrBlank()) author = handle
                        }
                        val snapUrls = node["snapUrls"].asObj()
                        if (snapUrls != null) {
                            val mUrl = snapUrls["mediaUrl"].asStr().orEmpty()
                            if (mUrl.startsWith("http")) {
                                val mediaType = node["snapMediaType"].asInt() ?: -1
                                if (mediaType == 0) imageUrls.add(mUrl) else videoUrls.add(mUrl)
                            }
                            val thumb =
                                snapUrls["mediaPreviewUrl"].asStr()?.ifBlank { null }
                                    ?: snapUrls["thumbnailUrl"].asStr().orEmpty()
                            if (thumb.startsWith("http")) imageUrls.add(thumb)
                        }
                        listOf("videoUrl", "contentUrl", "mediaUrl").forEach { key ->
                            val candidate = node[key].asStr().orEmpty()
                            if (candidate.startsWith("http")) recordMedia(candidate)
                        }
                        node.values.forEach(::walkNext)
                    }
                    is JsonArray -> node.forEach(::walkNext)
                    else -> Unit
                }
            }
            parseJsonObject(nextJsonStr)?.let(::walkNext)
        }

        // 2. application/ld+json VideoObject / ImageObject
        Regex("""<script[^>]*type=["']application/ld\+json["'][^>]*>(.*?)</script>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            .findAll(html)
            .forEach { m ->
                parseJsonObject(m.groupValues[1].trim())?.let { obj ->
                    val contentUrl = obj["contentUrl"].asStr().orEmpty()
                    if (contentUrl.startsWith("http")) videoUrls.add(contentUrl)
                    val thumbUrl = obj["thumbnailUrl"].asStr().orEmpty()
                    if (thumbUrl.startsWith("http")) imageUrls.add(thumbUrl)
                    if (title.isBlank()) title = obj["name"].asStr()?.takeIf { it.isNotBlank() } ?: ""
                }
            }

        // 3. Inline JSON fields (Next.js App Router / Remix / streaming hydration)
        listOf("mediaUrl", "videoUrl", "contentUrl").forEach { key ->
            Regex("""["\\]*$key["\\]*\s*:\s*["\\]*(https?:(?:[^"\\]|\\(?!"))+)["\\]*""")
                .findAll(html)
                .forEach { m -> recordMedia(m.groupValues[1]) }
        }

        // 4. og:video / <video> / sc-cdn.net direct URLs
        listOf("og:video:secure_url", "og:video", "og:video:url").forEach { prop ->
            FastMediaExtractor.extractMetaContent(html, prop)?.takeIf { it.startsWith("http") }?.let { videoUrls.add(it) }
        }
        Regex("""<video[^>]+src=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .findAll(html)
            .forEach { m ->
                val src = FastMediaExtractor.decodeHtmlEntities(m.groupValues[1])
                if (src.startsWith("http")) videoUrls.add(src)
            }
        Regex("""https?://[^\s"\'<>]*(?:bolt-gcdn|cf-st)\.sc-cdn\.net/[^\s"\'<>]+""")
            .findAll(html)
            .forEach { m ->
                val u = FastMediaExtractor.decodeHtmlEntities(m.groupValues[0])
                videoUrls.add(u)
            }
        FastMediaExtractor.extractMetaContent(html, "og:image")?.takeIf { it.startsWith("http") }?.let { imageUrls.add(it) }

        extraVideos.map { FastMediaExtractor.unescapeJsonUrl(it) }.filter { it.startsWith("http") }.forEach(videoUrls::add)
        extraImages.map { FastMediaExtractor.unescapeJsonUrl(it) }.filter { it.startsWith("http") }.forEach(imageUrls::add)

        if (videoUrls.isEmpty() && imageUrls.isEmpty()) return null

        val resolvedTitle =
            title.ifBlank { FastMediaExtractor.extractMetaContent(html, "og:title").orEmpty() }
                .ifBlank { fallbackTitle }
                .replace(" on Snapchat", "")
                .trim()
                .take(100)
                .ifBlank { "Snapchat Spotlight" }

        if (videoUrls.isNotEmpty()) {
            val ordered =
                videoUrls.sortedBy { if (it.contains(".m3u8", ignoreCase = true)) 1 else 0 }
            val primary = ordered.first()
            return FastExtractResult.SingleInfo(
                VideoInfo(
                    id = sourceUrl.hashCode().toUInt().toString(16),
                    title = resolvedTitle,
                    uploader = author,
                    thumbnail = imageUrls.firstOrNull(),
                    originalUrl = sourceUrl,
                    webpageUrl = sourceUrl,
                    extractor = "snapchat",
                    extractorKey = "Snapchat",
                    ext = if (primary.contains(".m3u8", ignoreCase = true)) "m3u8" else "mp4",
                    vcodec = "avc1",
                    acodec = "mp4a",
                    formats =
                        ordered.take(4).mapIndexed { idx, vid ->
                            val isHls = vid.contains(".m3u8", ignoreCase = true)
                            Format(
                                formatId = if (idx == 0) "direct" else "alt_$idx",
                                ext = if (isHls) "m3u8" else "mp4",
                                url = vid,
                                protocol = if (isHls) "m3u8_native" else "https",
                                vcodec = "avc1",
                                acodec = "mp4a",
                            )
                        },
                )
            )
        }

        val items =
            imageUrls.take(20).mapIndexed { idx, img ->
                val ext = FastMediaExtractor.guessImageExtFromUrl(img, fallback = "jpg")
                GalleryMediaItem(
                    id = idx.toString(),
                    mediaUrl = img,
                    thumbnailUrl = img,
                    fileExtension = ext,
                    refererUrl = "https://www.snapchat.com/",
                    cookieHeader = cookieHeader,
                    userAgent = userAgent,
                )
            }
        return FastExtractResult.Gallery(
            MediaGalleryResult(
                sourceUrl = sourceUrl,
                title = resolvedTitle,
                author = author,
                extractorKey = "Snapchat",
                items = items,
            )
        )
    }

    // ============================================================================================
    // KWAI (kwai-video.com / kwai.com / kw.ai)
    // ============================================================================================

    suspend fun extractKwaiFast(
        url: String,
        cookieHeader: String = "",
    ): FastExtractResult? {
        val resolvedUrl =
            if (url.contains("kwai-video.com", ignoreCase = true) ||
                url.contains("kw.ai", ignoreCase = true)
            ) {
                FastMediaExtractor.resolveRedirectChainSafely(
                    startUrl = url,
                    userAgent = MOBILE_SAFARI_UA,
                )
            } else {
                url
            }

        val fastResult =
            FastMediaExtractor.raceFirstNonNull(
                {
                    val (finalUrl, html) =
                        FastMediaExtractor.fetchTextWithFinalUrl(
                            url = resolvedUrl,
                            userAgent = MOBILE_SAFARI_UA,
                            cookieHeader = cookieHeader,
                            referer = "https://www.kwai.com/",
                        ) ?: return@raceFirstNonNull null
                    parseKwaiFromHtml(
                        html = html,
                        sourceUrl = finalUrl.ifBlank { resolvedUrl },
                        userAgent = MOBILE_SAFARI_UA,
                        cookieHeader = cookieHeader,
                    )
                },
                {
                    val (finalUrl, html) =
                        FastMediaExtractor.fetchTextWithFinalUrl(
                            url = resolvedUrl,
                            userAgent = DESKTOP_UA,
                            cookieHeader = cookieHeader,
                            referer = "https://www.kwai.com/",
                        ) ?: return@raceFirstNonNull null
                    parseKwaiFromHtml(
                        html = html,
                        sourceUrl = finalUrl.ifBlank { resolvedUrl },
                        userAgent = DESKTOP_UA,
                        cookieHeader = cookieHeader,
                    )
                },
            )
        if (fastResult != null) return fastResult

        val captured = HeadlessWebViewExtractor.loadAndCapture(resolvedUrl) ?: return null
        return parseKwaiFromHtml(
            html = captured.html,
            sourceUrl = captured.finalUrl.ifBlank { resolvedUrl },
            userAgent = captured.userAgent.ifBlank { MOBILE_SAFARI_UA },
            cookieHeader = captured.cookieHeader.ifBlank { cookieHeader },
            extraVideos = captured.interceptedVideos + captured.domVideos,
            extraImages = captured.interceptedImages + captured.domImages,
            fallbackTitle = captured.title,
        )
    }

    internal fun parseKwaiFromHtml(
        html: String,
        sourceUrl: String,
        userAgent: String = MOBILE_SAFARI_UA,
        cookieHeader: String = "",
        extraVideos: List<String> = emptyList(),
        extraImages: List<String> = emptyList(),
        fallbackTitle: String = "",
    ): FastExtractResult? {
        val videoUrls = LinkedHashSet<String>()
        val coverUrls = LinkedHashSet<String>()
        var title = ""
        var author = "Kwai"

        fun addVideo(raw: String?) {
            val clean = FastMediaExtractor.unescapeJsonUrl(raw.orEmpty())
            if (clean.startsWith("http") && !clean.endsWith(".jpg") && !clean.endsWith(".png") && !clean.endsWith(".webp")) {
                videoUrls.add(clean)
            }
        }

        // 1. Prioritize <script id="VideoObject" type="application/ld+json"> which pins the target post stream
        var pinnedContentUrl: String? = null
        Regex(
            """<script[^>]*type=["']application/ld\+json["'][^>]*>(.*?)</script>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
        ).findAll(html).forEach { m ->
            parseJsonObject(m.groupValues[1].trim())?.let { obj ->
                if (obj["@type"].asStr().equals("VideoObject", ignoreCase = true)) {
                    val contentUrl = FastMediaExtractor.unescapeJsonUrl(obj["contentUrl"].asStr().orEmpty())
                    if (contentUrl.startsWith("http")) {
                        pinnedContentUrl = pinnedContentUrl ?: contentUrl
                        addVideo(contentUrl)
                    }
                    if (title.isBlank()) {
                        title =
                            obj["description"].asStr()?.takeIf { it.isNotBlank() }
                                ?: obj["name"].asStr()?.takeIf { it.isNotBlank() }
                                ?: ""
                    }
                    val thumbArr = obj["thumbnailUrl"].asArr()
                    if (thumbArr != null) {
                        thumbArr.forEach { el ->
                            el.asStr()?.takeIf { it.startsWith("http") }?.let(coverUrls::add)
                        }
                    } else {
                        obj["thumbnailUrl"].asStr()?.takeIf { it.startsWith("http") }?.let(coverUrls::add)
                    }
                }
            }
        }

        // 2. Fallback to legacy __INITIAL_STATE__ / inline video keys if VideoObject wasn't present
        if (pinnedContentUrl == null) {
            listOf("srcNoMark", "mp4Url", "playUrl", "photoUrl", "videoUrl", "contentUrl").forEach { key ->
                Regex("""["']$key["']\s*:\s*["'](https?:[^"']+)["']""")
                    .findAll(html)
                    .forEach { m -> addVideo(m.groupValues[1]) }
            }

            val mvUrlsMatch = Regex("""["']mainMvUrls["']\s*:\s*(\[[^\]]*\])""").find(html)?.groupValues?.getOrNull(1)
            if (!mvUrlsMatch.isNullOrBlank()) {
                parseJsonArray(mvUrlsMatch)?.forEach { el ->
                    addVideo(el.asObj()?.get("url").asStr())
                }
            }
        }

        val coverMatch = Regex("""["']coverUrls["']\s*:\s*(\[[^\]]*\])""").find(html)?.groupValues?.getOrNull(1)
        if (!coverMatch.isNullOrBlank()) {
            parseJsonArray(coverMatch)?.forEach { el ->
                val u = FastMediaExtractor.unescapeJsonUrl(el.asObj()?.get("url").asStr().orEmpty())
                if (u.startsWith("http")) coverUrls.add(u)
            }
        }

        if (title.isBlank()) {
            Regex("""["']caption["']\s*:\s*["']([^"']{2,160})["']""")
                .find(html)?.groupValues?.getOrNull(1)?.let { title = FastMediaExtractor.decodeHtmlEntities(it) }
        }
        Regex("""["']userName["']\s*:\s*["']([^"']{1,60})["']""")
            .find(html)?.groupValues?.getOrNull(1)?.let { author = FastMediaExtractor.decodeHtmlEntities(it) }

        listOf("og:video:secure_url", "og:video", "og:video:url").forEach { prop ->
            FastMediaExtractor.extractMetaContent(html, prop)?.let(::addVideo)
        }
        Regex("""<video[^>]+src=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .findAll(html)
            .forEach { m -> addVideo(FastMediaExtractor.decodeHtmlEntities(m.groupValues[1])) }

        // Only scan broad CDN .mp4 URLs if neither VideoObject nor structured JSON keys found the target video
        if (videoUrls.isEmpty()) {
            Regex("""https?(?:://|:\\u002F\\u002F)[^"'\s<>]+\.(?:mp4|m3u8)[^"'\s<>]*""")
                .findAll(html)
                .forEach { m -> addVideo(m.groupValues[0]) }
        }

        FastMediaExtractor.extractMetaContent(html, "og:image")?.takeIf { it.startsWith("http") }?.let(coverUrls::add)
        extraVideos.forEach(::addVideo)
        extraImages.map { FastMediaExtractor.unescapeJsonUrl(it) }.filter { it.startsWith("http") }.forEach(coverUrls::add)

        if (videoUrls.isEmpty()) {
            if (coverUrls.isNotEmpty() && sourceUrl.contains("photo", ignoreCase = true)) {
                val galleryItems =
                    coverUrls.take(20).mapIndexed { idx, imgUrl ->
                        val ext = FastMediaExtractor.guessImageExtFromUrl(imgUrl, fallback = "webp")
                        GalleryMediaItem(
                            id = idx.toString(),
                            mediaUrl = imgUrl,
                            thumbnailUrl = imgUrl,
                            fileExtension = ext,
                            refererUrl = "https://www.kwai.com/",
                            cookieHeader = cookieHeader,
                            userAgent = userAgent,
                        )
                    }
                return FastExtractResult.Gallery(
                    MediaGalleryResult(
                        sourceUrl = sourceUrl,
                        title = title.ifBlank { FastMediaExtractor.extractMetaContent(html, "og:title").orEmpty() }.ifBlank { "Kwai Post" },
                        author = author,
                        extractorKey = "Kwai",
                        items = galleryItems,
                    )
                )
            }
            return null
        }

        val resolvedTitle =
            title.ifBlank { FastMediaExtractor.extractMetaContent(html, "og:title").orEmpty() }
                .ifBlank { fallbackTitle }
                .ifBlank { "Kwai Video" }
                .take(100)

        val ordered = videoUrls.sortedBy { if (it.contains(".m3u8", ignoreCase = true)) 1 else 0 }
        val primary = ordered.first()
        return FastExtractResult.SingleInfo(
            VideoInfo(
                id = sourceUrl.hashCode().toUInt().toString(16),
                title = resolvedTitle,
                uploader = author,
                thumbnail = coverUrls.firstOrNull(),
                originalUrl = sourceUrl,
                webpageUrl = sourceUrl,
                extractor = "kwai",
                extractorKey = "Kwai",
                ext = if (primary.contains(".m3u8", ignoreCase = true)) "m3u8" else "mp4",
                vcodec = "avc1",
                acodec = "mp4a",
                formats =
                    ordered.take(4).mapIndexed { idx, vid ->
                        val isHls = vid.contains(".m3u8", ignoreCase = true)
                        Format(
                            formatId = if (idx == 0) "direct" else "alt_$idx",
                            ext = if (isHls) "m3u8" else "mp4",
                            url = vid,
                            protocol = if (isHls) "m3u8_native" else "https",
                            vcodec = "avc1",
                            acodec = "mp4a",
                        )
                    },
            )
        )
    }

    // ============================================================================================
    // OK.RU FALLBACK (data-options JSON player metadata)
    // ============================================================================================

    fun extractOkRuFallback(
        url: String,
        cookieHeader: String = "",
    ): FastExtractResult? {
        val videoId = Regex("""/(?:video|videoembed)/(\d+)""").find(url)?.groupValues?.getOrNull(1)
        val candidates =
            buildList {
                if (videoId != null) add("https://ok.ru/videoembed/$videoId")
                add(
                    url.replace("://ok.ru/", "://m.ok.ru/", ignoreCase = true)
                        .replace("://www.ok.ru/", "://m.ok.ru/", ignoreCase = true)
                )
                add(url)
            }.distinct()
        for (target in candidates) {
            val (finalUrl, html) =
                FastMediaExtractor.fetchTextWithFinalUrl(
                    url = target,
                    userAgent = DESKTOP_UA,
                    cookieHeader = cookieHeader,
                    referer = "https://ok.ru/",
                ) ?: continue
            parseOkRuFromHtml(html, finalUrl.ifBlank { url })?.let { return it }
        }
        return null
    }

    internal fun parseOkRuFromHtml(
        html: String,
        sourceUrl: String,
    ): FastExtractResult? =
        runCatching {
            val dataOptionsRaw =
                Regex("""data-options=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                    .find(html)
                    ?.groupValues
                    ?.getOrNull(1)
                    ?.let(FastMediaExtractor::decodeHtmlEntities)
                    ?: return@runCatching null

            val root = parseJsonObject(dataOptionsRaw) ?: return@runCatching null
            val metadataEl = root["flashvars"].asObj()?.get("metadata") ?: return@runCatching null
            val meta = metadataEl.asObj() ?: metadataEl.asStr()?.let(::parseJsonObject) ?: return@runCatching null
            val movie = meta["movie"].asObj()
            val title =
                movie?.get("title").asStr()?.takeIf { it.isNotBlank() }
                    ?: FastMediaExtractor.extractMetaContent(html, "og:title")
                    ?: "OK.ru Video"
            val author = meta["author"].asObj()?.get("name").asStr()?.takeIf { it.isNotBlank() } ?: "OK.ru"
            val thumb = movie?.get("poster").asStr()?.takeIf { it.startsWith("http") }

            val qualityHeightMap =
                mapOf(
                    "mobile" to 144.0,
                    "lowest" to 240.0,
                    "low" to 360.0,
                    "sd" to 480.0,
                    "hd" to 720.0,
                    "full" to 1080.0,
                    "quad" to 1440.0,
                    "ultra" to 2160.0,
                )

            val formats = mutableListOf<Format>()
            val videos = meta["videos"].asArr()
            if (videos != null) {
                videos.forEachIndexed { i, el ->
                    val v = el.asObj() ?: return@forEachIndexed
                    val vidUrl = v["url"].asStr()?.takeIf { it.startsWith("http") } ?: return@forEachIndexed
                    val qName = v["name"].asStr().orEmpty().lowercase(Locale.US)
                    formats.add(
                        Format(
                            formatId = qName.ifBlank { "mp4_$i" },
                            formatNote = qName.uppercase(Locale.US),
                            ext = "mp4",
                            url = vidUrl,
                            height = qualityHeightMap[qName],
                            vcodec = "avc1",
                            acodec = "mp4a",
                        )
                    )
                }
            }
            val hls = meta["hlsManifestUrl"].asStr()?.takeIf { it.startsWith("http") }
            if (formats.isEmpty() && hls != null) {
                formats.add(
                    Format(
                        formatId = "hls",
                        formatNote = "HLS",
                        ext = "m3u8",
                        url = hls,
                        protocol = "m3u8_native",
                        vcodec = "avc1",
                        acodec = "mp4a",
                    )
                )
            }
            if (formats.isEmpty()) return@runCatching null

            FastExtractResult.SingleInfo(
                VideoInfo(
                    id = sourceUrl.hashCode().toUInt().toString(16),
                    title = title,
                    uploader = author,
                    thumbnail = thumb,
                    originalUrl = sourceUrl,
                    webpageUrl = sourceUrl,
                    extractor = "odnoklassniki",
                    extractorKey = "Odnoklassniki",
                    ext = if (formats.first().ext == "m3u8") "m3u8" else "mp4",
                    vcodec = "avc1",
                    acodec = "mp4a",
                    formats = formats,
                )
            )
        }.getOrNull()
}
