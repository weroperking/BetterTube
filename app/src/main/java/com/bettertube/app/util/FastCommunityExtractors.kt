package com.bettertube.app.util

import android.net.Uri
import android.util.Base64
import java.util.Locale
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * Native Kotlin extractors for Music, Regional Video, Microblogging & Messaging Platforms:
 * - Bandcamp (tracks + full album playlists via data-tralbum)
 * - Bilibili (bilibili.com / b23.tv API + DASH dual-track + progressive MP4)
 * - VK & VK Video (vk.com / vkvideo.ru playerParams & wall galleries)
 * - Telegram Public Posts (t.me/?embed=1&single=1 video & photo galleries)
 * - Periscope (pscp.tv proxsee.pscp.tv API + OG fallback)
 * - Mixcloud (GraphQL cloudcastLookup + XOR stream deciphering)
 * - Tumblr (___INITIAL_STATE___ NPF blocks + JSON-LD + va/64.media.tumblr.com)
 */
internal object FastCommunityExtractors {

    private const val WEB_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/132.0.0.0 Safari/537.36"
    private const val MOBILE_UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/132.0.0.0 Mobile Safari/537.36"
    private const val MIXCLOUD_XOR_KEY = "IFYOUWANTTHEMIXCASSETTEYOUHAVETOTRACKITDOWN"

    // ============================================================================================
    // BANDCAMP (tracks + full albums)
    // ============================================================================================

    fun extractBandcampFast(url: String, cookieHeader: String = ""): FastExtractResult? {
        val html =
            FastMediaExtractor.fetchTextOnly(url, WEB_UA, cookieHeader, "https://bandcamp.com/")
                ?: return null
        return parseBandcampHtml(url, html)
    }

    internal fun parseBandcampHtml(sourceUrl: String, html: String): FastExtractResult? {
        val rawTralbum =
            Regex("""data-tralbum=(["'])(.*?)\1""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
                .find(html)
                ?.groupValues
                ?.getOrNull(2)
                ?.let(::decodeHtmlEntities)
                ?: return null
        val tralbum = runCatching { JSONObject(rawTralbum) }.getOrNull() ?: return null

        val embedObj =
            Regex("""data-embed=(["'])(.*?)\1""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
                .find(html)
                ?.groupValues
                ?.getOrNull(2)
                ?.let(::decodeHtmlEntities)
                ?.let { runCatching { JSONObject(it) }.getOrNull() }

        val artist = tralbum.optString("artist").ifBlank { "Bandcamp" }
        val current = tralbum.optJSONObject("current")
        val albumOrTrackTitle =
            current?.optString("title")?.ifBlank { null }
                ?: embedObj?.optString("album_title")?.ifBlank { null }
                ?: FastMediaExtractor.extractMetaContent(html, "og:title")
                ?: "Bandcamp Audio"
        val thumb = FastMediaExtractor.extractMetaContent(html, "og:image")
        val trackInfoArr = tralbum.optJSONArray("trackinfo") ?: return null

        // Single track page or 1-track release -> VideoInfo with direct audio streams
        if (trackInfoArr.length() == 1 || sourceUrl.contains("/track/", ignoreCase = true)) {
            val t = trackInfoArr.optJSONObject(0) ?: return null
            val fileObj = t.optJSONObject("file") ?: return null
            val formats = extractBandcampTrackFormats(fileObj, sourceUrl)
            if (formats.isEmpty()) return null
            val title = t.optString("title").ifBlank { albumOrTrackTitle }
            val duration = t.optDouble("duration").takeIf { !it.isNaN() && it > 0.0 }
            val trackId = t.optLong("track_id", 0L).takeIf { it > 0L }?.toString()
                ?: sourceUrl.hashCode().toUInt().toString(16)
            return FastExtractResult.SingleInfo(
                VideoInfo(
                    id = trackId,
                    title = title,
                    uploader = t.optString("artist").ifBlank { artist },
                    thumbnail = thumb,
                    duration = duration,
                    formats = formats,
                    webpageUrl = sourceUrl,
                    originalUrl = sourceUrl,
                    extractor = "bandcamp",
                    extractorKey = "Bandcamp",
                    ext = "mp3",
                    vcodec = "none",
                    acodec = "mp3",
                )
            )
        }

        // Full album -> PlaylistResult
        val entries = mutableListOf<PlaylistEntry>()
        val baseHost =
            runCatching {
                val u = Uri.parse(sourceUrl)
                "${u.scheme ?: "https"}://${u.host}"
            }.getOrDefault("")
        for (i in 0 until trackInfoArr.length()) {
            val t = trackInfoArr.optJSONObject(i) ?: continue
            val titleLink = t.optString("title_link")
            val trackUrl =
                when {
                    titleLink.startsWith("http") -> titleLink
                    titleLink.startsWith("/") && baseHost.isNotBlank() -> "$baseHost$titleLink"
                    else -> null
                } ?: continue
            val trackId = t.optLong("track_id", i.toLong()).toString()
            entries.add(
                PlaylistEntry(
                    id = trackId,
                    url = trackUrl,
                    title = t.optString("title").ifBlank { "Track ${i + 1}" },
                    duration = t.optDouble("duration").takeIf { !it.isNaN() && it > 0.0 } ?: 0.0,
                    uploader = t.optString("artist").ifBlank { artist },
                    thumbnail = thumb,
                    ieKey = "Bandcamp",
                )
            )
        }
        if (entries.isEmpty()) return null
        return FastExtractResult.Playlist(
            PlaylistResult(
                title = albumOrTrackTitle,
                uploader = artist,
                channel = artist,
                entries = entries,
                webpageUrl = sourceUrl,
                originalUrl = sourceUrl,
                extractorKey = "Bandcamp",
            )
        )
    }

    private fun extractBandcampTrackFormats(fileObj: JSONObject, sourceUrl: String): List<Format> {
        val formats = mutableListOf<Format>()
        val keys = fileObj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val rawUrl = fileObj.optString(k)
            val streamUrl =
                when {
                    rawUrl.startsWith("http") -> rawUrl
                    rawUrl.startsWith("//") -> "https:$rawUrl"
                    else -> continue
                }
            val abr =
                Regex("""(\d{2,3})""").find(k)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
                    ?: if (k.contains("v0", ignoreCase = true)) 245.0 else 128.0
            val ext = if (k.contains("mp3", ignoreCase = true)) "mp3" else "m4a"
            formats.add(
                Format(
                    formatId = k,
                    formatNote = "Audio (${k.uppercase(Locale.US)})",
                    ext = ext,
                    url = streamUrl,
                    abr = abr,
                    vcodec = "none",
                    acodec = ext,
                    httpHeaders = mapOf("User-Agent" to WEB_UA, "Referer" to sourceUrl),
                )
            )
        }
        return formats.sortedByDescending { it.abr ?: 0.0 }
    }

    // ============================================================================================
    // BILIBILI (bilibili.com / b23.tv)
    // ============================================================================================

    suspend fun extractBilibiliFast(url: String, cookieHeader: String = ""): FastExtractResult? {
        val cleanUrl =
            if (url.contains("b23.tv", ignoreCase = true)) {
                FastMediaExtractor.fetchTextWithFinalUrl(url, MOBILE_UA, cookieHeader, "https://www.bilibili.com/")
                    ?.first
                    ?.takeIf { it.startsWith("http") }
                    ?: url
            } else url

        val bvid = Regex("""\b(BV[0-9A-Za-z]{10})\b""").find(cleanUrl)?.groupValues?.getOrNull(1)
        val aid = Regex("""\bav(\d+)\b""", RegexOption.IGNORE_CASE).find(cleanUrl)?.groupValues?.getOrNull(1)
        if (bvid == null && aid == null) return null

        val effectiveCookie =
            cookieHeader.ifBlank {
                "buvid3=00000000-0000-4000-8000-000000000001infoc; b_nut=1700000000"
            }

        val viewEndpoint =
            if (bvid != null) "https://api.bilibili.com/x/web-interface/view?bvid=$bvid"
            else "https://api.bilibili.com/x/web-interface/view?aid=$aid"

        val viewBody =
            FastMediaExtractor.fetchTextOnly(viewEndpoint, WEB_UA, effectiveCookie, "https://www.bilibili.com/")
        val viewRoot = viewBody?.let { runCatching { JSONObject(it) }.getOrNull() }
        val viewData = viewRoot?.optJSONObject("data")
        val resolvedBvid = viewData?.optString("bvid")?.ifBlank { bvid.orEmpty() } ?: bvid.orEmpty()
        val pageNum = Regex("""[?&]p=(\d+)""").find(cleanUrl)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 1
        val pages = viewData?.optJSONArray("pages")
        val selectedPage =
            if (pages != null && pages.length() > 0) {
                pages.optJSONObject((pageNum - 1).coerceIn(0, pages.length() - 1))
            } else null
        val cid = selectedPage?.optLong("cid")?.takeIf { it > 0L } ?: viewData?.optLong("cid") ?: 0L

        val formats = mutableListOf<Format>()
        if (cid > 0L) {
            // Prefer DASH (fnval=16) for HD adaptive dual-track fast muxing; fallback to progressive MP4 (fnval=1)
            val dashUrl =
                "https://api.bilibili.com/x/player/playurl?bvid=$resolvedBvid&cid=$cid&qn=80&fnval=16&fourk=1"
            val dashBody =
                FastMediaExtractor.fetchTextOnly(dashUrl, WEB_UA, effectiveCookie, "https://www.bilibili.com/")
            val dashRoot = dashBody?.let { runCatching { JSONObject(it) }.getOrNull() }
            val playData = dashRoot?.optJSONObject("data")

            if (playData != null) {
                parseBilibiliPlayDataFormats(playData, formats)
            }
            if (formats.none { it.containsVideo() && it.containsAudio() }) {
                val progUrl =
                    "https://api.bilibili.com/x/player/playurl?bvid=$resolvedBvid&cid=$cid&qn=64&fnval=1"
                val progBody =
                    FastMediaExtractor.fetchTextOnly(progUrl, WEB_UA, effectiveCookie, "https://www.bilibili.com/")
                val progData =
                    progBody?.let { runCatching { JSONObject(it) }.getOrNull() }?.optJSONObject("data")
                if (progData != null) {
                    parseBilibiliPlayDataFormats(progData, formats)
                }
            }
        }

        // Fallback: Parse embedded window.__playinfo__ directly from Bilibili video HTML page
        var htmlTitle: String? = null
        if (formats.isEmpty() && resolvedBvid.isNotBlank()) {
            val pageHtml =
                FastMediaExtractor.fetchTextOnly(
                    "https://www.bilibili.com/video/$resolvedBvid",
                    WEB_UA,
                    effectiveCookie,
                    "https://www.bilibili.com/",
                )
            if (!pageHtml.isNullOrBlank()) {
                htmlTitle = FastMediaExtractor.extractMetaContent(pageHtml, "og:title")
                val playInfoMatch =
                    Regex("""window\.__playinfo__\s*=\s*(\{.*?\})\s*</script>""", RegexOption.DOT_MATCHES_ALL)
                        .find(pageHtml)
                        ?.groupValues
                        ?.getOrNull(1)
                if (!playInfoMatch.isNullOrBlank()) {
                    runCatching { JSONObject(playInfoMatch).optJSONObject("data") }
                        .getOrNull()
                        ?.let { parseBilibiliPlayDataFormats(it, formats) }
                }
            }
        }
        if (formats.isEmpty()) return null

        val title =
            viewData?.optString("title")?.ifBlank { null }
                ?: htmlTitle?.ifBlank { null }
                ?: "Bilibili ${resolvedBvid.ifBlank { aid.orEmpty() }}"
        val author = viewData?.optJSONObject("owner")?.optString("name")?.ifBlank { "Bilibili" } ?: "Bilibili"
        val thumb = viewData?.optString("pic")?.toHttpsUrl()?.takeIf { it.startsWith("http") }
        val duration = viewData?.optDouble("duration")?.takeIf { !it.isNaN() && it > 0.0 }

        return FastExtractResult.SingleInfo(
            VideoInfo(
                id = resolvedBvid.ifBlank { aid.orEmpty() },
                title = title,
                uploader = author,
                thumbnail = thumb,
                duration = duration,
                formats = formats,
                webpageUrl = cleanUrl,
                originalUrl = cleanUrl,
                extractor = "bilibili",
                extractorKey = "BiliBili",
                ext = "mp4",
            )
        )
    }

    internal fun parseBilibiliPlayDataFormats(playData: JSONObject, out: MutableList<Format>) {
        val headers = mapOf("User-Agent" to WEB_UA, "Referer" to "https://www.bilibili.com/")
        val durl = playData.optJSONArray("durl")
        if (durl != null) {
            for (i in 0 until durl.length()) {
                val entry = durl.optJSONObject(i) ?: continue
                val mediaUrl = entry.optString("url").takeIf { it.startsWith("http") } ?: continue
                out.add(
                    Format(
                        formatId = "durl_$i",
                        formatNote = "MP4",
                        ext = "mp4",
                        url = mediaUrl,
                        fileSize = entry.optDouble("size").takeIf { !it.isNaN() && it > 0.0 },
                        vcodec = "avc1",
                        acodec = "mp4a",
                        httpHeaders = headers,
                    )
                )
            }
        }
        val dash = playData.optJSONObject("dash") ?: return
        val videos = dash.optJSONArray("video")
        if (videos != null) {
            for (i in 0 until videos.length()) {
                val v = videos.optJSONObject(i) ?: continue
                val streamUrl = v.optString("baseUrl").ifBlank { v.optString("base_url") }
                    .takeIf { it.startsWith("http") } ?: continue
                val h = v.optDouble("height").takeIf { !it.isNaN() && it > 0.0 }
                val w = v.optDouble("width").takeIf { !it.isNaN() && it > 0.0 }
                val codec = v.optString("codecs").ifBlank { "avc1" }
                out.add(
                    Format(
                        formatId = "bili_v_${v.optInt("id", i)}_$i",
                        formatNote = h?.let { "${it.toInt()}p" } ?: "Video",
                        ext = "mp4",
                        url = streamUrl,
                        width = w,
                        height = h,
                        vbr = v.optDouble("bandwidth").takeIf { !it.isNaN() }?.div(1000.0),
                        vcodec = codec,
                        acodec = "none",
                        httpHeaders = headers,
                    )
                )
            }
        }
        val audios = dash.optJSONArray("audio")
        if (audios != null) {
            for (i in 0 until audios.length()) {
                val a = audios.optJSONObject(i) ?: continue
                val streamUrl = a.optString("baseUrl").ifBlank { a.optString("base_url") }
                    .takeIf { it.startsWith("http") } ?: continue
                out.add(
                    Format(
                        formatId = "bili_a_${a.optInt("id", i)}",
                        formatNote = "Audio M4A",
                        ext = "m4a",
                        url = streamUrl,
                        abr = a.optDouble("bandwidth").takeIf { !it.isNaN() }?.div(1000.0),
                        vcodec = "none",
                        acodec = "mp4a.40.2",
                        httpHeaders = headers,
                    )
                )
            }
        }
    }

    // ============================================================================================
    // VK & VK VIDEO (vk.com / vkvideo.ru)
    // ============================================================================================

    suspend fun extractVkFast(url: String, cookieHeader: String = ""): FastExtractResult? {
        val vidMatch =
            Regex("""(?:video|clip)(-?\d+)_(\d+)""", RegexOption.IGNORE_CASE).find(url)
        if (vidMatch != null) {
            val oid = vidMatch.groupValues[1]
            val id = vidMatch.groupValues[2]
            val embedUrl = "https://vk.com/video_ext.php?oid=$oid&id=$id"
            val candidateUrls =
                listOf(
                    embedUrl,
                    "https://vkvideo.ru/video${oid}_$id",
                    "https://m.vk.com/video${oid}_$id",
                )
            for (target in candidateUrls) {
                val html =
                    FastMediaExtractor.fetchTextOnly(target, WEB_UA, cookieHeader, "https://vkvideo.ru/")
                        ?: continue
                parseVkVideoHtml(url, "${oid}_$id", html)?.let {
                    return FastExtractResult.SingleInfo(it)
                }
            }
        }

        // Fallback: VK post/wall HTML (video streams or wall photos) or WebView
        val html = FastMediaExtractor.fetchTextOnly(url, WEB_UA, cookieHeader, "https://vk.com/")
        if (!html.isNullOrBlank()) {
            parseVkVideoHtml(url, url.hashCode().toUInt().toString(16), html)?.let {
                return FastExtractResult.SingleInfo(it)
            }
            parseVkWallPhotos(url, html)?.let { return it }
        }
        val captured = HeadlessWebViewExtractor.loadAndCapture(url, timeoutMs = 4800L, videoOnly = false)
            ?: return null
        val vidUrls = (captured.interceptedVideos + captured.domVideos).distinct()
        if (vidUrls.isNotEmpty()) {
            return FastExtractResult.SingleInfo(
                VideoInfo(
                    id = url.hashCode().toUInt().toString(16),
                    title = captured.title.ifBlank { "VK Video" },
                    uploader = "VK",
                    formats =
                        vidUrls.take(4).mapIndexed { idx, u ->
                            val isHls = u.contains(".m3u8", ignoreCase = true)
                            Format(
                                formatId = "vk_wv_$idx",
                                ext = "mp4",
                                protocol = if (isHls) "m3u8_native" else null,
                                url = u,
                                vcodec = "avc1",
                                acodec = "mp4a",
                                httpHeaders = mapOf("User-Agent" to WEB_UA, "Referer" to captured.finalUrl),
                            )
                        },
                    webpageUrl = captured.finalUrl,
                    originalUrl = url,
                    extractor = "vk",
                    extractorKey = if (url.contains("vkvideo.ru", ignoreCase = true)) "VKVideo" else "VK",
                    ext = "mp4",
                )
            )
        }
        return null
    }

    internal fun parseVkWallPhotos(sourceUrl: String, html: String): FastExtractResult.Gallery? {
        val photos = LinkedHashSet<String>()
        Regex("""https?://sun\d+-\d+\.userapi\.com/[^"'\s\\<>]+\.(?:jpg|jpeg|png|webp)(?:\?[^"'\s\\<>]*)?""", RegexOption.IGNORE_CASE)
            .findAll(html)
            .forEach { m ->
                val clean = FastMediaExtractor.unescapeJsonUrl(m.value)
                if (!clean.contains("_50.") && !clean.contains("cs=50x50") && !clean.contains("cs=100x100")) {
                    photos.add(clean)
                }
            }
        if (photos.isEmpty()) {
            FastMediaExtractor.extractMetaContent(html, "og:image")
                ?.takeIf { it.startsWith("http") && !it.contains("vk_logo") }
                ?.let(photos::add)
        }
        if (photos.isEmpty()) return null
        val title =
            FastMediaExtractor.extractMetaContent(html, "og:title")
                ?.takeIf { it.isNotBlank() && !it.equals("VK.com | VK", ignoreCase = true) }
                ?: "VK Post"
        val items =
            photos.take(20).mapIndexed { idx, img ->
                GalleryMediaItem(
                    id = idx.toString(),
                    mediaUrl = img,
                    thumbnailUrl = img,
                    fileExtension = FastMediaExtractor.guessImageExtFromUrl(img, "jpg"),
                    refererUrl = "https://vk.com/",
                    userAgent = WEB_UA,
                )
            }
        return FastExtractResult.Gallery(
            MediaGalleryResult(
                sourceUrl = sourceUrl,
                title = title,
                author = "VK",
                extractorKey = "VK",
                items = items,
            )
        )
    }

    internal fun parseVkVideoHtml(sourceUrl: String, videoId: String, html: String): VideoInfo? {
        val formats = mutableListOf<Format>()
        val headers = mapOf("User-Agent" to WEB_UA, "Referer" to "https://vkvideo.ru/")
        val qualityMap =
            listOf(
                "url1080" to 1080.0,
                "url720" to 720.0,
                "url480" to 480.0,
                "url360" to 360.0,
                "url240" to 240.0,
            )
        for ((key, height) in qualityMap) {
            val match = Regex(""""$key"\s*:\s*"(https?:[^"]+)"""").find(html)
            val streamUrl = match?.groupValues?.getOrNull(1)?.let(FastMediaExtractor::unescapeJsonUrl)
            if (!streamUrl.isNullOrBlank() && streamUrl.startsWith("http")) {
                formats.add(
                    Format(
                        formatId = key,
                        formatNote = "${height.toInt()}p",
                        ext = "mp4",
                        url = streamUrl,
                        height = height,
                        vcodec = "avc1",
                        acodec = "mp4a",
                        httpHeaders = headers,
                    )
                )
            }
        }
        val hlsMatch =
            Regex(""""(?:hls|hls_ondemand)"\s*:\s*"(https?:[^"]+\.m3u8[^"]*)"""")
                .find(html)
                ?.groupValues
                ?.getOrNull(1)
                ?.let(FastMediaExtractor::unescapeJsonUrl)
        if (!hlsMatch.isNullOrBlank() && hlsMatch.startsWith("http")) {
            formats.add(
                Format(
                    formatId = "vk_hls",
                    formatNote = "HLS Auto",
                    ext = "mp4",
                    protocol = "m3u8_native",
                    url = hlsMatch,
                    vcodec = "avc1",
                    acodec = "mp4a",
                    httpHeaders = headers,
                )
            )
        }
        if (formats.isEmpty()) return null
        val title =
            Regex(""""md_title"\s*:\s*"([^"]+)"""").find(html)?.groupValues?.getOrNull(1)
                ?.let(FastMediaExtractor::unescapeJsonUrl)
                ?: FastMediaExtractor.extractMetaContent(html, "og:title")
                ?: "VK Video $videoId"
        val author =
            Regex(""""md_author"\s*:\s*"([^"]+)"""").find(html)?.groupValues?.getOrNull(1)
                ?.let(FastMediaExtractor::unescapeJsonUrl)
                ?: "VK Video"
        val thumb =
            Regex(""""jpg"\s*:\s*"(https?:[^"]+)"""").find(html)?.groupValues?.getOrNull(1)
                ?.let(FastMediaExtractor::unescapeJsonUrl)
                ?: FastMediaExtractor.extractMetaContent(html, "og:image")
        val duration =
            Regex(""""duration"\s*:\s*(\d+)""").find(html)?.groupValues?.getOrNull(1)?.toDoubleOrNull()

        return VideoInfo(
            id = videoId,
            title = title,
            uploader = author,
            thumbnail = thumb,
            duration = duration,
            formats = formats,
            webpageUrl = sourceUrl,
            originalUrl = sourceUrl,
            extractor = "vk",
            extractorKey = if (sourceUrl.contains("vkvideo.ru", ignoreCase = true)) "VKVideo" else "VK",
            ext = "mp4",
        )
    }

    // ============================================================================================
    // TELEGRAM PUBLIC POSTS (t.me / telegram.me)
    // ============================================================================================

    fun extractTelegramFast(url: String): FastExtractResult? {
        val clean = url.substringBefore('?').trimEnd('/')
        val embedUrl = "$clean?embed=1&single=1"
        val html =
            FastMediaExtractor.fetchTextOnly(embedUrl, WEB_UA, "", "https://t.me/")
                ?: FastMediaExtractor.fetchTextOnly(clean, WEB_UA, "", "https://t.me/")
                ?: return null
        return parseTelegramPostHtml(clean, html)
    }

    internal fun parseTelegramPostHtml(sourceUrl: String, html: String): FastExtractResult? {
        val videos = LinkedHashSet<String>()
        Regex("""<video[^>]+src=["'](https?:[^"']+)["']""", RegexOption.IGNORE_CASE)
            .findAll(html)
            .forEach { videos.add(decodeHtmlEntities(it.groupValues[1])) }
        Regex("""<source[^>]+src=["'](https?:[^"']+)["']""", RegexOption.IGNORE_CASE)
            .findAll(html)
            .forEach { videos.add(decodeHtmlEntities(it.groupValues[1])) }

        val photos = LinkedHashSet<String>()
        Regex("""tgme_widget_message_photo_wrap[^>]+background-image:url\(['"]?(https?:[^'")]+)['"]?\)""", RegexOption.IGNORE_CASE)
            .findAll(html)
            .forEach { photos.add(decodeHtmlEntities(it.groupValues[1])) }

        val author =
            Regex("""<div class=["']tgme_widget_message_author[^"']*["']>.*?<span[^>]*>(.*?)</span>""", RegexOption.DOT_MATCHES_ALL)
                .find(html)?.groupValues?.getOrNull(1)
                ?.replace(Regex("<[^>]+>"), "")
                ?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: "Telegram"
        val caption =
            Regex("""<div class=["']tgme_widget_message_text[^"']*["'][^>]*>(.*?)</div>""", RegexOption.DOT_MATCHES_ALL)
                .find(html)?.groupValues?.getOrNull(1)
                ?.replace(Regex("<[^>]+>"), " ")
                ?.replace(Regex("\\s+"), " ")
                ?.trim()
                ?.takeIf { it.isNotBlank() }
        val poster =
            Regex("""<video[^>]+poster=["'](https?:[^"']+)["']""", RegexOption.IGNORE_CASE)
                .find(html)?.groupValues?.getOrNull(1)?.let(::decodeHtmlEntities)
                ?: photos.firstOrNull()
        val title = caption?.take(90) ?: "$author Telegram Post"

        if (videos.size == 1 && photos.isEmpty()) {
            val vUrl = videos.first()
            return FastExtractResult.SingleInfo(
                VideoInfo(
                    id = sourceUrl.hashCode().toUInt().toString(16),
                    title = title,
                    uploader = author,
                    thumbnail = poster,
                    formats =
                        listOf(
                            Format(
                                formatId = "tg_mp4",
                                formatNote = "MP4",
                                ext = "mp4",
                                url = vUrl,
                                vcodec = "avc1",
                                acodec = "mp4a",
                                httpHeaders = mapOf("User-Agent" to WEB_UA, "Referer" to "https://t.me/"),
                            )
                        ),
                    webpageUrl = sourceUrl,
                    originalUrl = sourceUrl,
                    extractor = "telegram",
                    extractorKey = "Telegram",
                    ext = "mp4",
                )
            )
        }

        val items = mutableListOf<GalleryMediaItem>()
        videos.forEach { v ->
            items.add(
                GalleryMediaItem(
                    id = items.size.toString(),
                    mediaUrl = v,
                    thumbnailUrl = poster ?: v,
                    fileExtension = "mp4",
                    isVideo = true,
                    refererUrl = "https://t.me/",
                    userAgent = WEB_UA,
                )
            )
        }
        photos.forEach { p ->
            items.add(
                GalleryMediaItem(
                    id = items.size.toString(),
                    mediaUrl = p,
                    thumbnailUrl = p,
                    fileExtension = FastMediaExtractor.guessImageExtFromUrl(p, "jpg"),
                    isVideo = false,
                    refererUrl = "https://t.me/",
                    userAgent = WEB_UA,
                )
            )
        }
        if (items.isEmpty()) return null
        return FastExtractResult.Gallery(
            MediaGalleryResult(
                sourceUrl = sourceUrl,
                title = title,
                author = author,
                extractorKey = "Telegram",
                items = items,
            )
        )
    }

    // ============================================================================================
    // PERISCOPE (pscp.tv / periscope.tv)
    // ============================================================================================

    fun extractPeriscopeFast(url: String, cookieHeader: String = ""): FastExtractResult? {
        val broadcastId =
            Regex("""(?:pscp\.tv|periscope\.tv)/(?:w/|[^/]+/)?([0-9A-Za-z]{10,20})""", RegexOption.IGNORE_CASE)
                .find(url)
                ?.groupValues
                ?.getOrNull(1)
        if (!broadcastId.isNullOrBlank()) {
            val apiUrl = "https://proxsee.pscp.tv/api/v2/accessVideoPublic?broadcast_id=$broadcastId"
            FastMediaExtractor.fetchTextOnly(apiUrl, WEB_UA, cookieHeader, "https://www.pscp.tv/")
                ?.let { body ->
                    runCatching { JSONObject(body) }.getOrNull()?.let { root ->
                        parsePeriscopeJson(url, broadcastId, root)?.let {
                            return FastExtractResult.SingleInfo(it)
                        }
                    }
                }
        }
        // Fallback: HTML OG / M3U8 scan
        val html = FastMediaExtractor.fetchTextOnly(url, WEB_UA, cookieHeader, "https://www.pscp.tv/") ?: return null
        val ogVid =
            FastMediaExtractor.extractMetaContent(html, "og:video:secure_url")
                ?: FastMediaExtractor.extractMetaContent(html, "og:video")
                ?: Regex("""https?://[^"'\s]+\.m3u8[^"'\s]*""").find(html)?.value
        if (!ogVid.isNullOrBlank() && ogVid.startsWith("http")) {
            val isHls = ogVid.contains(".m3u8", ignoreCase = true)
            return FastExtractResult.SingleInfo(
                VideoInfo(
                    id = broadcastId ?: url.hashCode().toUInt().toString(16),
                    title = FastMediaExtractor.extractMetaContent(html, "og:title") ?: "Periscope Broadcast",
                    uploader = "Periscope",
                    thumbnail = FastMediaExtractor.extractMetaContent(html, "og:image"),
                    formats =
                        listOf(
                            Format(
                                formatId = "pscp_fallback",
                                formatNote = if (isHls) "HLS" else "MP4",
                                ext = "mp4",
                                protocol = if (isHls) "m3u8_native" else null,
                                url = ogVid,
                                vcodec = "avc1",
                                acodec = "mp4a",
                            )
                        ),
                    webpageUrl = url,
                    originalUrl = url,
                    extractor = "periscope",
                    extractorKey = "Periscope",
                    ext = "mp4",
                )
            )
        }
        return null
    }

    internal fun parsePeriscopeJson(sourceUrl: String, broadcastId: String, root: JSONObject): VideoInfo? {
        val streamUrl =
            listOf(
                root.optString("replay_url"),
                root.optString("https_hls_url"),
                root.optString("hls_url"),
                root.optString("lhls_url"),
            ).firstOrNull { it.startsWith("http") } ?: return null
        val broadcast = root.optJSONObject("broadcast")
        val state = broadcast?.optString("state").orEmpty()
        val isLive = state.equals("RUNNING", ignoreCase = true)
        return VideoInfo(
            id = broadcastId,
            title = broadcast?.optString("status")?.ifBlank { "Periscope $broadcastId" } ?: "Periscope $broadcastId",
            uploader = broadcast?.optString("user_display_name")?.ifBlank { "Periscope" } ?: "Periscope",
            thumbnail = broadcast?.optString("image_url")?.takeIf { it.startsWith("http") },
            liveStatus = if (isLive) "is_live" else null,
            formats =
                listOf(
                    Format(
                        formatId = "pscp_hls",
                        formatNote = if (isLive) "Live HLS" else "Replay HLS",
                        ext = "mp4",
                        protocol = "m3u8_native",
                        url = streamUrl,
                        vcodec = "avc1",
                        acodec = "mp4a",
                        httpHeaders = mapOf("User-Agent" to WEB_UA),
                    )
                ),
            webpageUrl = sourceUrl,
            originalUrl = sourceUrl,
            extractor = "periscope",
            extractorKey = "Periscope",
            ext = "mp4",
        )
    }

    // ============================================================================================
    // MIXCLOUD (GraphQL + XOR stream URL deciphering)
    // ============================================================================================

    fun extractMixcloudFast(url: String, cookieHeader: String = ""): FastExtractResult? {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return null
        val segments = uri.pathSegments.orEmpty()
        if (segments.size < 2) return null
        val username = segments[0]
        val slug = segments[1]

        val gqlQuery =
            """
            query {
              cloudcastLookup(lookup: {username: "$username", slug: "$slug"}) {
                id
                name
                audioLength
                owner { displayName }
                picture(width: 1024, height: 1024) { url }
                streamInfo { url hlsUrl dashUrl }
              }
            }
            """.trimIndent()

        val payload = JSONObject().apply { put("query", gqlQuery) }
        val req =
            Request.Builder()
                .url("https://app.mixcloud.com/graphql")
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .header("User-Agent", WEB_UA)
                .header("Origin", "https://www.mixcloud.com")
                .header("Referer", "https://www.mixcloud.com/")
                .apply { if (cookieHeader.isNotBlank()) header("Cookie", cookieHeader) }
                .build()

        val body =
            runCatching {
                FastMediaExtractor.httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    resp.body?.string()
                }
            }.getOrNull() ?: return null

        val lookup =
            runCatching { JSONObject(body) }.getOrNull()
                ?.optJSONObject("data")
                ?.optJSONObject("cloudcastLookup")
                ?: return null
        return parseMixcloudLookup(url, lookup)?.let { FastExtractResult.SingleInfo(it) }
    }

    internal fun parseMixcloudLookup(sourceUrl: String, lookup: JSONObject): VideoInfo? {
        val streamInfo = lookup.optJSONObject("streamInfo") ?: return null
        val formats = mutableListOf<Format>()

        val decodedDirect = streamInfo.optString("url").takeIf { it.isNotBlank() }?.let(::xorDecodeMixcloudUrl)
        if (!decodedDirect.isNullOrBlank() && decodedDirect.startsWith("http")) {
            val ext = if (decodedDirect.contains(".mp3", ignoreCase = true)) "mp3" else "m4a"
            formats.add(
                Format(
                    formatId = "mixcloud_direct",
                    formatNote = "Audio (${ext.uppercase(Locale.US)})",
                    ext = ext,
                    url = decodedDirect,
                    abr = 128.0,
                    vcodec = "none",
                    acodec = if (ext == "mp3") "mp3" else "mp4a.40.2",
                    httpHeaders = mapOf("User-Agent" to WEB_UA, "Referer" to "https://www.mixcloud.com/"),
                )
            )
        }

        val decodedHls = streamInfo.optString("hlsUrl").takeIf { it.isNotBlank() }?.let(::xorDecodeMixcloudUrl)
        if (!decodedHls.isNullOrBlank() && decodedHls.startsWith("http")) {
            formats.add(
                Format(
                    formatId = "mixcloud_hls",
                    formatNote = "Audio HLS (M4A)",
                    ext = "m4a",
                    protocol = "m3u8_native",
                    url = decodedHls,
                    abr = 128.0,
                    vcodec = "none",
                    acodec = "mp4a.40.2",
                    httpHeaders = mapOf("User-Agent" to WEB_UA, "Referer" to "https://www.mixcloud.com/"),
                )
            )
        }
        if (formats.isEmpty()) return null

        return VideoInfo(
            id = lookup.optString("id").ifBlank { sourceUrl.hashCode().toUInt().toString(16) },
            title = lookup.optString("name").ifBlank { "Mixcloud Audio" },
            uploader = lookup.optJSONObject("owner")?.optString("displayName")?.ifBlank { "Mixcloud" } ?: "Mixcloud",
            thumbnail = lookup.optJSONObject("picture")?.optString("url")?.takeIf { it.startsWith("http") },
            duration = lookup.optDouble("audioLength").takeIf { !it.isNaN() && it > 0.0 },
            formats = formats,
            webpageUrl = sourceUrl,
            originalUrl = sourceUrl,
            extractor = "mixcloud",
            extractorKey = "Mixcloud",
            ext = formats.first().ext ?: "m4a",
            vcodec = "none",
            acodec = "mp4a",
        )
    }

    internal fun xorDecodeMixcloudUrl(encoded: String): String {
        val raw =
            runCatching { Base64.decode(encoded, Base64.DEFAULT) }
                .getOrNull()
                ?.takeIf { it.isNotEmpty() }
                ?: return ""
        val keyBytes = MIXCLOUD_XOR_KEY.toByteArray(Charsets.UTF_8)
        val out = ByteArray(raw.size)
        for (i in raw.indices) {
            out[i] = (raw[i].toInt() xor keyBytes[i % keyBytes.size].toInt()).toByte()
        }
        return String(out, Charsets.UTF_8)
    }

    // ============================================================================================
    // TUMBLR (___INITIAL_STATE___ NPF + video/photo media)
    // ============================================================================================

    suspend fun extractTumblrFast(url: String, cookieHeader: String = ""): FastExtractResult? {
        val html =
            FastMediaExtractor.fetchTextOnly(url, WEB_UA, cookieHeader, "https://www.tumblr.com/")
        if (!html.isNullOrBlank()) {
            parseTumblrHtml(url, html)?.let { return it }
        }
        val captured = HeadlessWebViewExtractor.loadAndCapture(url, timeoutMs = 4500L) ?: return null
        return parseTumblrHtml(
            sourceUrl = captured.finalUrl.ifBlank { url },
            html = captured.html,
            extraVideos = captured.interceptedVideos + captured.domVideos,
            extraImages = captured.interceptedImages + captured.domImages,
        )
    }

    internal fun parseTumblrHtml(
        sourceUrl: String,
        html: String,
        extraVideos: List<String> = emptyList(),
        extraImages: List<String> = emptyList(),
    ): FastExtractResult? {
        val videos = LinkedHashSet<String>()
        val images = LinkedHashSet<String>()

        extraVideos.filter { it.startsWith("http") }.forEach { videos.add(it) }
        Regex("""https?://va\.media\.tumblr\.com/tumblr_[^"'\s\\<>]+\.mp4(?:\?[^"'\s\\<>]*)?""", RegexOption.IGNORE_CASE)
            .findAll(html)
            .forEach { videos.add(FastMediaExtractor.unescapeJsonUrl(it.value)) }
        FastMediaExtractor.extractMetaContent(html, "og:video:secure_url")
            ?.takeIf { it.startsWith("http") }?.let { videos.add(it) }
        FastMediaExtractor.extractMetaContent(html, "og:video")
            ?.takeIf { it.startsWith("http") }?.let { videos.add(it) }

        extraImages.filter { it.startsWith("http") }.forEach { images.add(it) }
        Regex("""https?://\d+\.media\.tumblr\.com/[^"'\s\\<>]+\.(?:jpg|jpeg|png|webp|gif)v?(?:\?[^"'\s\\<>]*)?""", RegexOption.IGNORE_CASE)
            .findAll(html)
            .forEach { m ->
                val imgUrl = FastMediaExtractor.unescapeJsonUrl(m.value)
                if (!imgUrl.contains("avatar_", ignoreCase = true) && !imgUrl.contains("_64.", ignoreCase = true)) {
                    images.add(imgUrl)
                }
            }
        FastMediaExtractor.extractMetaContent(html, "og:image")
            ?.takeIf { it.startsWith("http") && !it.contains("avatar_", ignoreCase = true) }
            ?.let { images.add(it) }

        val title =
            FastMediaExtractor.extractMetaContent(html, "og:title")
                ?: FastMediaExtractor.extractHtmlTitle(html)
                ?: "Tumblr Post"

        if (videos.size == 1 && images.size <= 1) {
            val vUrl = videos.first()
            return FastExtractResult.SingleInfo(
                VideoInfo(
                    id = sourceUrl.hashCode().toUInt().toString(16),
                    title = title,
                    uploader = "Tumblr",
                    thumbnail = images.firstOrNull(),
                    formats =
                        listOf(
                            Format(
                                formatId = "tumblr_mp4",
                                formatNote = "MP4",
                                ext = "mp4",
                                url = vUrl,
                                vcodec = "avc1",
                                acodec = "mp4a",
                                httpHeaders = mapOf("User-Agent" to WEB_UA, "Referer" to "https://www.tumblr.com/"),
                            )
                        ),
                    webpageUrl = sourceUrl,
                    originalUrl = sourceUrl,
                    extractor = "tumblr",
                    extractorKey = "Tumblr",
                    ext = "mp4",
                )
            )
        }

        val items = mutableListOf<GalleryMediaItem>()
        videos.forEach { v ->
            items.add(
                GalleryMediaItem(
                    id = items.size.toString(),
                    mediaUrl = v,
                    thumbnailUrl = images.firstOrNull() ?: v,
                    fileExtension = "mp4",
                    isVideo = true,
                    refererUrl = "https://www.tumblr.com/",
                    userAgent = WEB_UA,
                )
            )
        }
        images.forEach { img ->
            val ext = FastMediaExtractor.guessImageExtFromUrl(img, "jpg")
            items.add(
                GalleryMediaItem(
                    id = items.size.toString(),
                    mediaUrl = img,
                    thumbnailUrl = img,
                    fileExtension = ext,
                    isGif = ext == "gif",
                    isVideo = false,
                    refererUrl = "https://www.tumblr.com/",
                    userAgent = WEB_UA,
                )
            )
        }
        if (items.isEmpty()) return null
        return FastExtractResult.Gallery(
            MediaGalleryResult(
                sourceUrl = sourceUrl,
                title = title,
                author = "Tumblr",
                extractorKey = "Tumblr",
                items = items,
            )
        )
    }

    internal fun decodeHtmlEntities(raw: String): String =
        raw
            .replace("&quot;", "\"")
            .replace("&#34;", "\"")
            .replace("&apos;", "'")
            .replace("&#39;", "'")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
}
