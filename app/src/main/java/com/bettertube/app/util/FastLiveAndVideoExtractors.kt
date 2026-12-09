package com.bettertube.app.util

import java.net.URI
import java.net.URLEncoder
import java.util.Locale
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * Native Kotlin extractors for Live & Video Streaming platforms:
 * Twitch (VOD, Clip, Live HLS), Vimeo (VOD & Live), Dailymotion (VOD & Live),
 * Castr (Live/VOD player & embeds), Kick (Live, VOD, Clips), Rumble, and Streamable.
 *
 * Includes a native Kotlin HLS (.m3u8) master-playlist variant parser so QualityPicker shows
 * accurate resolutions and DownloadUtil remuxes/records natively with libffmpeg.so.
 */
internal object FastLiveAndVideoExtractors {

    private const val WEB_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/132.0.0.0 Safari/537.36"
    private const val TWITCH_CLIENT_ID = "kimne78kx3ncx6brgo4mv6wki5h1ko"

    // ============================================================================================
    // NATIVE HLS (.m3u8) MASTER PLAYLIST PARSER
    // ============================================================================================

    fun parseHlsMasterVariants(
        masterUrl: String,
        referer: String = "",
        cookieHeader: String = "",
        userAgent: String = WEB_UA,
    ): List<Format> {
        val body =
            FastMediaExtractor.fetchTextOnly(
                url = masterUrl,
                userAgent = userAgent,
                cookieHeader = cookieHeader,
                referer = referer,
            ) ?: return listOf(
                Format(
                    formatId = "hls_auto",
                    formatNote = "HLS Auto",
                    ext = "mp4",
                    protocol = "m3u8_native",
                    url = masterUrl,
                    vcodec = "avc1",
                    acodec = "mp4a",
                    httpHeaders = buildHeaders(userAgent, referer),
                )
            )

        return parseHlsMasterBody(
            masterUrl = masterUrl,
            playlistBody = body,
            referer = referer,
            userAgent = userAgent,
        )
    }

    internal fun parseHlsMasterBody(
        masterUrl: String,
        playlistBody: String,
        referer: String = "",
        userAgent: String = WEB_UA,
    ): List<Format> {
        val headers = buildHeaders(userAgent, referer)
        val lines = playlistBody.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        if (!lines.any { it.startsWith("#EXT-X-STREAM-INF") }) {
            return listOf(
                Format(
                    formatId = "hls_auto",
                    formatNote = "HLS Auto",
                    ext = "mp4",
                    protocol = "m3u8_native",
                    url = masterUrl,
                    vcodec = "avc1",
                    acodec = "mp4a",
                    httpHeaders = headers,
                )
            )
        }

        val variants = mutableListOf<Format>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            if (line.startsWith("#EXT-X-STREAM-INF:")) {
                val attrs = line.substringAfter("#EXT-X-STREAM-INF:")
                var nextIdx = i + 1
                while (nextIdx < lines.size && lines[nextIdx].startsWith("#")) {
                    nextIdx++
                }
                val streamUri = lines.getOrNull(nextIdx)
                if (!streamUri.isNullOrBlank()) {
                    val absUrl = resolveRelativeUrl(masterUrl, streamUri)
                    val resMatch = Regex("""RESOLUTION=(\d+)x(\d+)""").find(attrs)
                    val width = resMatch?.groupValues?.getOrNull(1)?.toDoubleOrNull()
                    val height = resMatch?.groupValues?.getOrNull(2)?.toDoubleOrNull()
                    val bandwidth = Regex("""BANDWIDTH=(\d+)""").find(attrs)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
                    val fps = Regex("""FRAME-RATE=([\d.]+)""").find(attrs)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
                    val nameAttr = Regex("""NAME="([^"]+)"""").find(attrs)?.groupValues?.getOrNull(1)
                    val videoAttr = Regex("""VIDEO="([^"]+)"""").find(attrs)?.groupValues?.getOrNull(1)
                    val isAudioOnly =
                        videoAttr.equals("audio_only", ignoreCase = true) ||
                            nameAttr.equals("audio_only", ignoreCase = true) ||
                            (height == null && attrs.contains("audio", ignoreCase = true))

                    val label =
                        when {
                            isAudioOnly -> "Audio Only"
                            !nameAttr.isNullOrBlank() -> nameAttr
                            height != null && fps != null && fps >= 48.0 -> "${height.toInt()}p${fps.toInt()}"
                            height != null -> "${height.toInt()}p"
                            else -> "HLS Stream"
                        }

                    variants.add(
                        Format(
                            formatId = if (isAudioOnly) "hls_audio" else "hls_${height?.toInt() ?: variants.size}_${variants.size}",
                            formatNote = label,
                            ext = if (isAudioOnly) "m4a" else "mp4",
                            protocol = "m3u8_native",
                            url = absUrl,
                            width = if (isAudioOnly) null else width,
                            height = if (isAudioOnly) null else height,
                            fps = if (isAudioOnly) null else fps,
                            tbr = bandwidth?.div(1000.0),
                            vcodec = if (isAudioOnly) "none" else "avc1",
                            acodec = "mp4a",
                            httpHeaders = headers,
                        )
                    )
                }
                i = nextIdx + 1
                continue
            }
            i++
        }

        return variants
            .distinctBy { it.url }
            .sortedByDescending { (it.height ?: 0.0) * 10_000.0 + (it.tbr ?: 0.0) }
            .ifEmpty {
                listOf(
                    Format(
                        formatId = "hls_auto",
                        formatNote = "HLS Auto",
                        ext = "mp4",
                        protocol = "m3u8_native",
                        url = masterUrl,
                        vcodec = "avc1",
                        acodec = "mp4a",
                        httpHeaders = headers,
                    )
                )
            }
    }

    // ============================================================================================
    // TWITCH (Clips MP4, VODs HLS, Live Channels HLS)
    // ============================================================================================

    suspend fun extractTwitchFast(url: String): FastExtractResult? {
        val uri = runCatching { URI(url) }.getOrNull() ?: return null
        val host = uri.host?.lowercase(Locale.US).orEmpty()
        val segments = uri.path.orEmpty().split('/').filter { it.isNotBlank() }

        // 1. Clips: clips.twitch.tv/<slug> OR twitch.tv/<channel>/clip/<slug>
        val clipSlug =
            when {
                host == "clips.twitch.tv" && segments.isNotEmpty() -> segments[0]
                segments.size >= 3 && segments[1].equals("clip", ignoreCase = true) -> segments[2]
                else -> null
            }
        if (!clipSlug.isNullOrBlank()) {
            extractTwitchClip(url, clipSlug)?.let { return FastExtractResult.SingleInfo(it) }
        }

        // 2. VODs: twitch.tv/videos/<id>
        val vodId =
            if (segments.size >= 2 && segments[0].equals("videos", ignoreCase = true)) {
                segments[1].takeWhile { it.isDigit() }
            } else null
        if (!vodId.isNullOrBlank()) {
            extractTwitchVodOrLive(url = url, vodId = vodId, channel = null)?.let {
                return FastExtractResult.SingleInfo(it)
            }
        }

        // 3. Live Channel: twitch.tv/<channel>
        val channel =
            segments.firstOrNull()?.takeIf {
                it.lowercase(Locale.US) !in setOf("directory", "downloads", "jobs", "turbo", "p", "settings", "subscriptions")
            }
        if (!channel.isNullOrBlank()) {
            extractTwitchVodOrLive(url = url, vodId = null, channel = channel)?.let {
                return FastExtractResult.SingleInfo(it)
            }
        }

        return extractViaFastWebView(url, "Twitch", isLive = channel != null && vodId == null && clipSlug == null)
    }

    private fun extractTwitchClip(sourceUrl: String, slug: String): VideoInfo? {
        val query =
            """
            {
              clip(slug: "$slug") {
                id
                title
                durationSeconds
                thumbnailURL
                broadcaster { displayName }
                videoQualities { quality frameRate sourceURL }
                playbackAccessToken(params: {platform: "web", playerType: "embed"}) {
                  signature
                  value
                }
              }
            }
            """.trimIndent()
        val data = postTwitchGql(query)?.optJSONObject("data")?.optJSONObject("clip") ?: return null
        return parseTwitchClipJson(sourceUrl, slug, data)
    }

    internal fun parseTwitchClipJson(
        sourceUrl: String,
        slug: String,
        clipObj: JSONObject,
    ): VideoInfo? {
        val tokenObj = clipObj.optJSONObject("playbackAccessToken")
        val sig = tokenObj?.optString("signature").orEmpty()
        val tokenVal = tokenObj?.optString("value").orEmpty()
        val qualities = clipObj.optJSONArray("videoQualities") ?: return null

        val formats = mutableListOf<Format>()
        for (i in 0 until qualities.length()) {
            val q = qualities.optJSONObject(i) ?: continue
            val rawUrl = q.optString("sourceURL").takeIf { it.startsWith("http") } ?: continue
            val signedUrl =
                if (sig.isNotBlank() && tokenVal.isNotBlank()) {
                    val sep = if ('?' in rawUrl) "&" else "?"
                    "$rawUrl${sep}sig=$sig&token=${urlEncode(tokenVal)}"
                } else rawUrl
            val qLabel = q.optString("quality")
            val height = qLabel.toDoubleOrNull()
            val fps = q.optDouble("frameRate").takeIf { !it.isNaN() && it > 0.0 }
            formats.add(
                Format(
                    formatId = "clip_${qLabel.ifBlank { i.toString() }}",
                    formatNote = if (height != null) "${height.toInt()}p${fps?.toInt()?.takeIf { it >= 48 } ?: ""}" else qLabel,
                    ext = "mp4",
                    url = signedUrl,
                    height = height,
                    fps = fps,
                    vcodec = "avc1",
                    acodec = "mp4a",
                    httpHeaders = buildHeaders(WEB_UA, "https://clips.twitch.tv/"),
                )
            )
        }
        if (formats.isEmpty()) return null

        return VideoInfo(
            id = clipObj.optString("id").ifBlank { slug },
            title = clipObj.optString("title").ifBlank { "Twitch Clip $slug" },
            uploader = clipObj.optJSONObject("broadcaster")?.optString("displayName")?.ifBlank { "Twitch" } ?: "Twitch",
            thumbnail = clipObj.optString("thumbnailURL").takeIf { it.startsWith("http") },
            duration = clipObj.optDouble("durationSeconds").takeIf { !it.isNaN() && it > 0.0 },
            formats = formats.sortedByDescending { it.height ?: 0.0 },
            webpageUrl = sourceUrl,
            originalUrl = sourceUrl,
            extractor = "twitch:clips",
            extractorKey = "TwitchClips",
            ext = "mp4",
        )
    }

    private fun extractTwitchVodOrLive(
        url: String,
        vodId: String?,
        channel: String?,
    ): VideoInfo? {
        val isVod = !vodId.isNullOrBlank()
        val login = channel.orEmpty()
        val query =
            if (isVod) {
                """
                {
                  video(id: "$vodId") {
                    id
                    title
                    lengthSeconds
                    previewThumbnailURL(width: 1280, height: 720)
                    owner { displayName }
                  }
                  streamPlaybackAccessToken(channelName: "", params: {platform: "web", playerBackend: "mediaplayer", playerType: "site"}) { value signature }
                  videoPlaybackAccessToken(id: "$vodId", params: {platform: "web", playerBackend: "mediaplayer", playerType: "site"}) {
                    value
                    signature
                  }
                }
                """.trimIndent()
            } else {
                """
                {
                  user(login: "$login") {
                    displayName
                    stream {
                      id
                      title
                      previewImageURL(width: 1280, height: 720)
                    }
                  }
                  streamPlaybackAccessToken(channelName: "$login", params: {platform: "web", playerBackend: "mediaplayer", playerType: "site"}) {
                    value
                    signature
                  }
                }
                """.trimIndent()
            }

        val root = postTwitchGql(query)?.optJSONObject("data") ?: return null
        val tokenObj =
            if (isVod) root.optJSONObject("videoPlaybackAccessToken")
            else root.optJSONObject("streamPlaybackAccessToken")
        val tokenVal = tokenObj?.optString("value")?.takeIf { it.isNotBlank() } ?: return null
        val sig = tokenObj.optString("signature").takeIf { it.isNotBlank() } ?: return null

        val p = (100_000..9_999_999).random()
        val masterUrl =
            if (isVod) {
                "https://usher.ttvnw.net/vod/$vodId.m3u8?nauthsig=$sig&nauth=${urlEncode(tokenVal)}&allow_source=true&allow_audio_only=true&player=twitchweb&p=$p"
            } else {
                "https://usher.ttvnw.net/api/channel/hls/${login.lowercase(Locale.US)}.m3u8?sig=$sig&token=${urlEncode(tokenVal)}&allow_source=true&allow_audio_only=true&fast_bread=true&p=$p"
            }

        val variants =
            parseHlsMasterVariants(
                masterUrl = masterUrl,
                referer = "https://www.twitch.tv/",
                userAgent = WEB_UA,
            )

        if (isVod) {
            val video = root.optJSONObject("video")
            return VideoInfo(
                id = vodId!!,
                title = video?.optString("title")?.ifBlank { "Twitch VOD $vodId" } ?: "Twitch VOD $vodId",
                uploader = video?.optJSONObject("owner")?.optString("displayName")?.ifBlank { "Twitch" } ?: "Twitch",
                thumbnail = video?.optString("previewThumbnailURL")?.takeIf { it.startsWith("http") },
                duration = video?.optDouble("lengthSeconds")?.takeIf { !it.isNaN() && it > 0.0 },
                formats = variants,
                webpageUrl = url,
                originalUrl = url,
                extractor = "twitch:vod",
                extractorKey = "Twitch",
                ext = "mp4",
                protocol = "m3u8_native",
            )
        } else {
            val user = root.optJSONObject("user") ?: return null
            val stream = user.optJSONObject("stream") ?: return null
            val displayName = user.optString("displayName").ifBlank { login }
            return VideoInfo(
                id = stream.optString("id").ifBlank { login },
                title = stream.optString("title").ifBlank { "$displayName Live" },
                uploader = displayName,
                thumbnail = stream.optString("previewImageURL").takeIf { it.startsWith("http") },
                liveStatus = "is_live",
                formats = variants,
                webpageUrl = url,
                originalUrl = url,
                extractor = "twitch:live",
                extractorKey = "Twitch",
                ext = "mp4",
                protocol = "m3u8_native",
            )
        }
    }

    private fun postTwitchGql(query: String): JSONObject? =
        runCatching {
            val payload = JSONObject().apply { put("query", query) }
            val req =
                Request.Builder()
                    .url("https://gql.twitch.tv/gql")
                    .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .header("Client-ID", TWITCH_CLIENT_ID)
                    .header("User-Agent", WEB_UA)
                    .header("Origin", "https://www.twitch.tv")
                    .header("Referer", "https://www.twitch.tv/")
                    .build()
            FastMediaExtractor.httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                resp.body?.string()?.let(::JSONObject)
            }
        }.getOrNull()

    // ============================================================================================
    // VIMEO (Progressive MP4 + HLS VOD & Live)
    // ============================================================================================

    suspend fun extractVimeoFast(url: String, cookieHeader: String = ""): FastExtractResult? {
        val (videoId, hashParam) = extractVimeoIdAndHash(url) ?: return null
        val configUrl =
            if (hashParam != null) {
                "https://player.vimeo.com/video/$videoId/config?h=$hashParam"
            } else {
                "https://player.vimeo.com/video/$videoId/config"
            }

        val configJson =
            FastMediaExtractor.fetchTextOnly(
                url = configUrl,
                userAgent = WEB_UA,
                cookieHeader = cookieHeader,
                referer = "https://vimeo.com/",
            )
        if (!configJson.isNullOrBlank()) {
            runCatching { JSONObject(configJson) }.getOrNull()?.let { root ->
                parseVimeoConfigJson(url, videoId, root)?.let {
                    return FastExtractResult.SingleInfo(it)
                }
            }
        }

        // Fallback: scrape Vimeo HTML for configUrl or embedded playerConfig JSON
        val html =
            FastMediaExtractor.fetchTextOnly(
                url = url,
                userAgent = WEB_UA,
                cookieHeader = cookieHeader,
                referer = "https://vimeo.com/",
            )
        if (!html.isNullOrBlank()) {
            val configHref =
                Regex("""https://player\.vimeo\.com/video/\d+/config[^"'\s\\<]+""")
                    .find(html)
                    ?.value
                    ?.let(FastMediaExtractor::unescapeJsonUrl)
            if (!configHref.isNullOrBlank()) {
                FastMediaExtractor.fetchTextOnly(configHref, WEB_UA, cookieHeader, "https://vimeo.com/")
                    ?.let { body ->
                        runCatching { JSONObject(body) }.getOrNull()?.let { root ->
                            parseVimeoConfigJson(url, videoId, root)?.let {
                                return FastExtractResult.SingleInfo(it)
                            }
                        }
                    }
            }
        }

        return extractViaFastWebView(url, "Vimeo")
    }

    internal fun extractVimeoIdAndHash(url: String): Pair<String, String?>? {
        val uri = runCatching { URI(url) }.getOrNull() ?: return null
        val queryH = uri.rawQuery?.split('&')?.firstOrNull { it.startsWith("h=") }?.substringAfter('=')
        val segments = uri.path.orEmpty().split('/').filter { it.isNotBlank() }
        val idIdx = segments.indexOfLast { it.all(Char::isDigit) && it.length >= 5 }
        if (idIdx < 0) return null
        val vidId = segments[idIdx]
        val pathHash =
            segments.getOrNull(idIdx + 1)
                ?.takeIf { it.matches(Regex("[0-9a-fA-F]{6,16}")) }
        return vidId to (queryH ?: pathHash)
    }

    internal fun parseVimeoConfigJson(
        sourceUrl: String,
        videoId: String,
        root: JSONObject,
    ): VideoInfo? {
        val files = root.optJSONObject("request")?.optJSONObject("files") ?: return null
        val formats = mutableListOf<Format>()

        val progressive = files.optJSONArray("progressive")
        if (progressive != null) {
            for (i in 0 until progressive.length()) {
                val p = progressive.optJSONObject(i) ?: continue
                val mediaUrl = p.optString("url").takeIf { it.startsWith("http") } ?: continue
                val height = p.optDouble("height").takeIf { !it.isNaN() && it > 0.0 }
                val width = p.optDouble("width").takeIf { !it.isNaN() && it > 0.0 }
                val fps = p.optDouble("fps").takeIf { !it.isNaN() && it > 0.0 }
                val quality = p.optString("quality")
                formats.add(
                    Format(
                        formatId = "mp4_${quality.ifBlank { height?.toInt()?.toString() ?: i.toString() }}",
                        formatNote = quality.ifBlank { height?.toInt()?.let { "${it}p" } ?: "MP4" },
                        ext = "mp4",
                        url = mediaUrl,
                        width = width,
                        height = height,
                        fps = fps,
                        vcodec = "avc1",
                        acodec = "mp4a",
                        httpHeaders = buildHeaders(WEB_UA, "https://vimeo.com/"),
                    )
                )
            }
        }

        val hlsObj = files.optJSONObject("hls")
        val defaultCdn = hlsObj?.optString("default_cdn").orEmpty()
        val cdns = hlsObj?.optJSONObject("cdns")
        val hlsUrl =
            cdns?.optJSONObject(defaultCdn)?.optString("url")?.takeIf { it.startsWith("http") }
                ?: cdns?.keys()?.asSequence()?.firstNotNullOfOrNull { k ->
                    cdns.optJSONObject(k)?.optString("url")?.takeIf { it.startsWith("http") }
                }
        if (!hlsUrl.isNullOrBlank()) {
            formats.add(
                Format(
                    formatId = "hls_auto",
                    formatNote = "HLS Auto",
                    ext = "mp4",
                    protocol = "m3u8_native",
                    url = hlsUrl,
                    vcodec = "avc1",
                    acodec = "mp4a",
                    httpHeaders = buildHeaders(WEB_UA, "https://vimeo.com/"),
                )
            )
        }

        if (formats.isEmpty()) return null
        val videoObj = root.optJSONObject("video")
        val isLive = videoObj?.optJSONObject("live_event") != null
        val title = videoObj?.optString("title")?.ifBlank { "Vimeo $videoId" } ?: "Vimeo $videoId"
        val owner = videoObj?.optJSONObject("owner")?.optString("name")?.takeIf { it.isNotBlank() } ?: "Vimeo"
        val thumb = videoObj?.optJSONObject("thumbs")?.optString("base")?.takeIf { it.startsWith("http") }
            ?: videoObj?.optJSONObject("thumbs")?.optString("1280")?.takeIf { it.startsWith("http") }
        val duration = videoObj?.optDouble("duration")?.takeIf { !it.isNaN() && it > 0.0 }

        return VideoInfo(
            id = videoId,
            title = title,
            uploader = owner,
            thumbnail = thumb,
            duration = duration,
            liveStatus = if (isLive) "is_live" else null,
            formats = formats.sortedByDescending { (it.height ?: 0.0) },
            webpageUrl = sourceUrl,
            originalUrl = sourceUrl,
            extractor = "vimeo",
            extractorKey = "Vimeo",
            ext = "mp4",
        )
    }

    // ============================================================================================
    // DAILYMOTION (dai.ly + dailymotion.com metadata API, VOD & Live)
    // ============================================================================================

    suspend fun extractDailymotionFast(url: String, cookieHeader: String = ""): FastExtractResult? {
        val videoId = extractDailymotionId(url) ?: return null
        val metaUrl = "https://www.dailymotion.com/player/metadata/video/$videoId"
        val body =
            FastMediaExtractor.fetchTextOnly(
                url = metaUrl,
                userAgent = WEB_UA,
                cookieHeader = cookieHeader,
                referer = "https://www.dailymotion.com/",
            ) ?: return extractViaFastWebView(url, "Dailymotion")

        val root = runCatching { JSONObject(body) }.getOrNull()
        if (root != null) {
            parseDailymotionMetadata(url, videoId, root)?.let {
                return FastExtractResult.SingleInfo(it)
            }
        }
        return extractViaFastWebView(url, "Dailymotion")
    }

    internal fun extractDailymotionId(url: String): String? {
        val clean = url.substringBefore('?').substringBefore('#').trimEnd('/')
        return Regex("""(?:dai\.ly|dailymotion\.com/(?:embed/)?video)/([A-Za-z0-9]+)""", RegexOption.IGNORE_CASE)
            .find(clean)
            ?.groupValues
            ?.getOrNull(1)
    }

    internal fun parseDailymotionMetadata(
        sourceUrl: String,
        videoId: String,
        root: JSONObject,
    ): VideoInfo? {
        if (root.has("error") && !root.isNull("error")) return null
        val qualities = root.optJSONObject("qualities") ?: return null
        val formats = mutableListOf<Format>()
        var masterM3u8Url: String? = null

        val keys = qualities.keys()
        while (keys.hasNext()) {
            val qKey = keys.next()
            val arr = qualities.optJSONArray(qKey) ?: continue
            val height = qKey.toDoubleOrNull()
            for (i in 0 until arr.length()) {
                val entry = arr.optJSONObject(i) ?: continue
                val type = entry.optString("type").lowercase(Locale.US)
                val streamUrl = entry.optString("url").takeIf { it.startsWith("http") } ?: continue
                when {
                    type.contains("mp4") -> {
                        formats.add(
                            Format(
                                formatId = "mp4_$qKey",
                                formatNote = height?.let { "${it.toInt()}p" } ?: qKey,
                                ext = "mp4",
                                url = streamUrl,
                                height = height,
                                vcodec = "avc1",
                                acodec = "mp4a",
                                httpHeaders = buildHeaders(WEB_UA, "https://www.dailymotion.com/"),
                            )
                        )
                    }
                    type.contains("mpegurl") || streamUrl.contains(".m3u8", ignoreCase = true) -> {
                        if (qKey == "auto" || masterM3u8Url == null) {
                            masterM3u8Url = streamUrl
                        }
                        if (height != null) {
                            formats.add(
                                Format(
                                    formatId = "hls_$qKey",
                                    formatNote = "${height.toInt()}p (HLS)",
                                    ext = "mp4",
                                    protocol = "m3u8_native",
                                    url = streamUrl,
                                    height = height,
                                    vcodec = "avc1",
                                    acodec = "mp4a",
                                    httpHeaders = buildHeaders(WEB_UA, "https://www.dailymotion.com/"),
                                )
                            )
                        }
                    }
                }
            }
        }

        if (formats.isEmpty() && !masterM3u8Url.isNullOrBlank()) {
            formats.addAll(
                parseHlsMasterVariants(
                    masterUrl = masterM3u8Url!!,
                    referer = "https://www.dailymotion.com/",
                    userAgent = WEB_UA,
                )
            )
        } else if (formats.isEmpty()) {
            return null
        }

        val posters = root.optJSONObject("posters")
        val thumb =
            posters?.optString("1080")?.takeIf { it.startsWith("http") }
                ?: posters?.optString("720")?.takeIf { it.startsWith("http") }
                ?: posters?.optString("480")?.takeIf { it.startsWith("http") }
                ?: root.optString("poster_url").takeIf { it.startsWith("http") }
        val mode = root.optString("mode")
        val isLive = mode.equals("live", ignoreCase = true)

        return VideoInfo(
            id = videoId,
            title = root.optString("title").ifBlank { "Dailymotion $videoId" },
            uploader = root.optJSONObject("owner")?.optString("screenname")?.ifBlank { "Dailymotion" } ?: "Dailymotion",
            thumbnail = thumb,
            duration = root.optDouble("duration").takeIf { !it.isNaN() && it > 0.0 },
            liveStatus = if (isLive) "is_live" else null,
            formats = formats.sortedByDescending { it.height ?: 0.0 },
            webpageUrl = sourceUrl,
            originalUrl = sourceUrl,
            extractor = "dailymotion",
            extractorKey = "Dailymotion",
            ext = "mp4",
        )
    }

    // ============================================================================================
    // CASTR (castr.io / castr.com / player.castr.com live & VOD HLS embeds)
    // ============================================================================================

    suspend fun extractCastrFast(url: String, cookieHeader: String = ""): FastExtractResult? {
        val html =
            FastMediaExtractor.fetchTextOnly(
                url = url,
                userAgent = WEB_UA,
                cookieHeader = cookieHeader,
                referer = "https://player.castr.com/",
            )
        if (!html.isNullOrBlank()) {
            parseCastrHtml(url, html)?.let { return FastExtractResult.SingleInfo(it) }
        }
        return extractViaFastWebView(url, "Castr", isLive = true)
    }

    internal fun parseCastrHtml(sourceUrl: String, html: String): VideoInfo? {
        val title =
            FastMediaExtractor.extractMetaContent(html, "og:title")
                ?: FastMediaExtractor.extractHtmlTitle(html)
                ?: "Castr Live Stream"
        val thumb = FastMediaExtractor.extractMetaContent(html, "og:image")
        val m3u8Matches =
            Regex("""https?://[^"'\s\\<>]+\.m3u8(?:\?[^"'\s\\<>]*)?""", RegexOption.IGNORE_CASE)
                .findAll(html)
                .map { FastMediaExtractor.unescapeJsonUrl(it.value) }
                .distinct()
                .toList()
        val mp4Matches =
            Regex("""https?://[^"'\s\\<>]+\.mp4(?:\?[^"'\s\\<>]*)?""", RegexOption.IGNORE_CASE)
                .findAll(html)
                .map { FastMediaExtractor.unescapeJsonUrl(it.value) }
                .distinct()
                .toList()

        val formats = mutableListOf<Format>()
        mp4Matches.take(4).forEachIndexed { idx, mp4 ->
            formats.add(
                Format(
                    formatId = "castr_mp4_$idx",
                    formatNote = "MP4",
                    ext = "mp4",
                    url = mp4,
                    vcodec = "avc1",
                    acodec = "mp4a",
                    httpHeaders = buildHeaders(WEB_UA, sourceUrl),
                )
            )
        }
        m3u8Matches.firstOrNull()?.let { master ->
            formats.add(
                Format(
                    formatId = "castr_hls",
                    formatNote = "Live HLS",
                    ext = "mp4",
                    protocol = "m3u8_native",
                    url = master,
                    vcodec = "avc1",
                    acodec = "mp4a",
                    httpHeaders = buildHeaders(WEB_UA, sourceUrl),
                )
            )
        }
        if (formats.isEmpty()) return null
        return VideoInfo(
            id = sourceUrl.hashCode().toUInt().toString(16),
            title = title,
            uploader = "Castr",
            thumbnail = thumb,
            liveStatus = if (m3u8Matches.isNotEmpty() && mp4Matches.isEmpty()) "is_live" else null,
            formats = formats,
            webpageUrl = sourceUrl,
            originalUrl = sourceUrl,
            extractor = "castr",
            extractorKey = "Castr",
            ext = "mp4",
        )
    }

    // ============================================================================================
    // KICK (Live Channels, VODs, Clips + fast WebView fallback)
    // ============================================================================================

    suspend fun extractKickFast(url: String, cookieHeader: String = ""): FastExtractResult? {
        val uri = runCatching { URI(url) }.getOrNull() ?: return null
        val segments = uri.path.orEmpty().split('/').filter { it.isNotBlank() }
        val clipQuery = uri.rawQuery?.split('&')?.firstOrNull { it.startsWith("clip=") }?.substringAfter('=')

        // 1. Clips
        val clipId =
            clipQuery
                ?: if (segments.size >= 3 && segments[1].equals("clips", ignoreCase = true)) segments[2] else null
        if (!clipId.isNullOrBlank()) {
            FastMediaExtractor.fetchTextOnly(
                url = "https://kick.com/api/v2/clips/$clipId",
                userAgent = WEB_UA,
                cookieHeader = cookieHeader,
                referer = "https://kick.com/",
            )?.let { body ->
                runCatching { JSONObject(body) }.getOrNull()?.let { root ->
                    parseKickClipJson(url, clipId, root)?.let {
                        return FastExtractResult.SingleInfo(it)
                    }
                }
            }
        }

        // 2. VODs: kick.com/<channel>/videos/<uuid>
        val vodUuid =
            if (segments.size >= 3 && segments[1].equals("videos", ignoreCase = true)) segments[2] else null
        if (!vodUuid.isNullOrBlank()) {
            FastMediaExtractor.fetchTextOnly(
                url = "https://kick.com/api/v1/video/$vodUuid",
                userAgent = WEB_UA,
                cookieHeader = cookieHeader,
                referer = "https://kick.com/",
            )?.let { body ->
                runCatching { JSONObject(body) }.getOrNull()?.let { root ->
                    parseKickVodJson(url, vodUuid, root)?.let {
                        return FastExtractResult.SingleInfo(it)
                    }
                }
            }
        }

        // 3. Live Channel: kick.com/<slug>
        val slug = segments.firstOrNull()
        if (!slug.isNullOrBlank() && vodUuid == null && clipId == null) {
            FastMediaExtractor.fetchTextOnly(
                url = "https://kick.com/api/v2/channels/$slug",
                userAgent = WEB_UA,
                cookieHeader = cookieHeader,
                referer = "https://kick.com/",
            )?.let { body ->
                runCatching { JSONObject(body) }.getOrNull()?.let { root ->
                    parseKickChannelJson(url, slug, root)?.let {
                        return FastExtractResult.SingleInfo(it)
                    }
                }
            }
        }

        return extractViaFastWebView(url, "Kick", isLive = vodUuid == null && clipId == null)
    }

    internal fun parseKickChannelJson(sourceUrl: String, slug: String, root: JSONObject): VideoInfo? {
        val playback = root.optString("playback_url").takeIf { it.startsWith("http") } ?: return null
        val stream = root.optJSONObject("livestream")
        val title = stream?.optString("session_title")?.ifBlank { "$slug Live" } ?: "$slug Live"
        val user = root.optJSONObject("user")?.optString("username")?.ifBlank { slug } ?: slug
        val thumb = stream?.optJSONObject("thumbnail")?.optString("url")?.takeIf { it.startsWith("http") }
        return VideoInfo(
            id = slug,
            title = title,
            uploader = user,
            thumbnail = thumb,
            liveStatus = "is_live",
            formats =
                listOf(
                    Format(
                        formatId = "kick_live",
                        formatNote = "Live HLS",
                        ext = "mp4",
                        protocol = "m3u8_native",
                        url = playback,
                        vcodec = "avc1",
                        acodec = "mp4a",
                        httpHeaders = buildHeaders(WEB_UA, "https://kick.com/"),
                    )
                ),
            webpageUrl = sourceUrl,
            originalUrl = sourceUrl,
            extractor = "kick:live",
            extractorKey = "Kick",
            ext = "mp4",
        )
    }

    internal fun parseKickVodJson(sourceUrl: String, uuid: String, root: JSONObject): VideoInfo? {
        val source = root.optString("source").takeIf { it.startsWith("http") } ?: return null
        val stream = root.optJSONObject("livestream")
        val title = stream?.optString("session_title")?.ifBlank { "Kick VOD" } ?: "Kick VOD"
        val duration = stream?.optDouble("duration")?.takeIf { !it.isNaN() && it > 0.0 }?.div(1000.0)
        val thumb = stream?.optString("thumbnail")?.takeIf { it.startsWith("http") }
        return VideoInfo(
            id = uuid,
            title = title,
            uploader = "Kick",
            thumbnail = thumb,
            duration = duration,
            formats =
                listOf(
                    Format(
                        formatId = "kick_vod",
                        formatNote = "VOD HLS",
                        ext = "mp4",
                        protocol = "m3u8_native",
                        url = source,
                        vcodec = "avc1",
                        acodec = "mp4a",
                        httpHeaders = buildHeaders(WEB_UA, "https://kick.com/"),
                    )
                ),
            webpageUrl = sourceUrl,
            originalUrl = sourceUrl,
            extractor = "kick:vod",
            extractorKey = "Kick",
            ext = "mp4",
        )
    }

    internal fun parseKickClipJson(sourceUrl: String, clipId: String, root: JSONObject): VideoInfo? {
        val clip = root.optJSONObject("clip") ?: root
        val videoUrl = clip.optString("video_url").takeIf { it.startsWith("http") } ?: return null
        val isHls = videoUrl.contains(".m3u8", ignoreCase = true)
        return VideoInfo(
            id = clipId,
            title = clip.optString("title").ifBlank { "Kick Clip" },
            uploader = clip.optJSONObject("channel")?.optString("username")?.ifBlank { "Kick" } ?: "Kick",
            thumbnail = clip.optString("thumbnail_url").takeIf { it.startsWith("http") },
            duration = clip.optDouble("duration").takeIf { !it.isNaN() && it > 0.0 },
            formats =
                listOf(
                    Format(
                        formatId = "kick_clip",
                        formatNote = "Clip",
                        ext = "mp4",
                        protocol = if (isHls) "m3u8_native" else null,
                        url = videoUrl,
                        vcodec = "avc1",
                        acodec = "mp4a",
                        httpHeaders = buildHeaders(WEB_UA, "https://kick.com/"),
                    )
                ),
            webpageUrl = sourceUrl,
            originalUrl = sourceUrl,
            extractor = "kick:clips",
            extractorKey = "Kick",
            ext = "mp4",
        )
    }

    // ============================================================================================
    // RUMBLE (embedJS v2 JSON + HTML extraction)
    // ============================================================================================

    suspend fun extractRumbleFast(url: String, cookieHeader: String = ""): FastExtractResult? {
        val embedIdFromUrl =
            Regex("""rumble\.com/embed/(v[A-Za-z0-9]+)""", RegexOption.IGNORE_CASE)
                .find(url)
                ?.groupValues
                ?.getOrNull(1)
        val embedId =
            embedIdFromUrl ?: run {
                val html =
                    FastMediaExtractor.fetchTextOnly(url, WEB_UA, cookieHeader, "https://rumble.com/")
                        ?: return extractViaFastWebView(url, "Rumble")
                Regex("""embedJS/u3/\?request=video[^"']*?[&?]v=([A-Za-z0-9]+)""")
                    .find(html)?.groupValues?.getOrNull(1)
                    ?: Regex(""""video"\s*:\s*"(v[A-Za-z0-9]+)"""")
                        .find(html)?.groupValues?.getOrNull(1)
            } ?: return extractViaFastWebView(url, "Rumble")

        val jsonText =
            FastMediaExtractor.fetchTextOnly(
                url = "https://rumble.com/embedJS/u3/?request=video&ver=2&v=$embedId",
                userAgent = WEB_UA,
                cookieHeader = cookieHeader,
                referer = "https://rumble.com/",
            ) ?: return null
        val root = runCatching { JSONObject(jsonText) }.getOrNull() ?: return null
        return parseRumbleEmbedJson(url, embedId, root)?.let { FastExtractResult.SingleInfo(it) }
    }

    internal fun parseRumbleEmbedJson(
        sourceUrl: String,
        embedId: String,
        root: JSONObject,
    ): VideoInfo? {
        val ua = root.optJSONObject("ua") ?: root.optJSONObject("u") ?: return null
        val formats = mutableListOf<Format>()

        val mp4Obj = ua.optJSONObject("mp4")
        if (mp4Obj != null) {
            val keys = mp4Obj.keys()
            while (keys.hasNext()) {
                val qKey = keys.next()
                val item = mp4Obj.optJSONObject(qKey) ?: continue
                val mediaUrl = item.optString("url").takeIf { it.startsWith("http") } ?: continue
                val meta = item.optJSONObject("meta")
                val h = meta?.optDouble("h")?.takeIf { !it.isNaN() && it > 0.0 } ?: qKey.toDoubleOrNull()
                val w = meta?.optDouble("w")?.takeIf { !it.isNaN() && it > 0.0 }
                formats.add(
                    Format(
                        formatId = "mp4_$qKey",
                        formatNote = h?.let { "${it.toInt()}p" } ?: qKey,
                        ext = "mp4",
                        url = mediaUrl,
                        width = w,
                        height = h,
                        fileSize = meta?.optDouble("size")?.takeIf { !it.isNaN() && it > 0.0 },
                        vcodec = "avc1",
                        acodec = "mp4a",
                        httpHeaders = buildHeaders(WEB_UA, "https://rumble.com/"),
                    )
                )
            }
        }

        val hlsObj = ua.optJSONObject("hls")
        val hlsUrl =
            hlsObj?.optString("url")?.takeIf { it.startsWith("http") }
                ?: hlsObj?.optJSONObject("auto")?.optString("url")?.takeIf { it.startsWith("http") }
        if (!hlsUrl.isNullOrBlank()) {
            formats.add(
                Format(
                    formatId = "hls_auto",
                    formatNote = "HLS Auto",
                    ext = "mp4",
                    protocol = "m3u8_native",
                    url = hlsUrl,
                    vcodec = "avc1",
                    acodec = "mp4a",
                    httpHeaders = buildHeaders(WEB_UA, "https://rumble.com/"),
                )
            )
        }

        if (formats.isEmpty()) return null
        val isLive = root.optInt("live", 0) == 2 || root.optInt("live", 0) == 1
        return VideoInfo(
            id = embedId,
            title = root.optString("title").ifBlank { "Rumble $embedId" },
            uploader = root.optJSONObject("author")?.optString("name")?.ifBlank { "Rumble" } ?: "Rumble",
            thumbnail = root.optString("i").takeIf { it.startsWith("http") },
            duration = root.optDouble("duration").takeIf { !it.isNaN() && it > 0.0 },
            liveStatus = if (isLive) "is_live" else null,
            formats = formats.sortedByDescending { it.height ?: 0.0 },
            webpageUrl = sourceUrl,
            originalUrl = sourceUrl,
            extractor = "rumble",
            extractorKey = "Rumble",
            ext = "mp4",
        )
    }

    // ============================================================================================
    // STREAMABLE (api.streamable.com JSON)
    // ============================================================================================

    suspend fun extractStreamableFast(url: String): FastExtractResult? {
        val code =
            Regex("""streamable\.com/(?:[es]/)?([A-Za-z0-9]+)""", RegexOption.IGNORE_CASE)
                .find(url)
                ?.groupValues
                ?.getOrNull(1)
                ?: return null
        val body =
            FastMediaExtractor.fetchTextOnly(
                url = "https://api.streamable.com/videos/$code",
                userAgent = WEB_UA,
                referer = "https://streamable.com/",
            ) ?: return null
        val root = runCatching { JSONObject(body) }.getOrNull() ?: return null
        return parseStreamableJson(url, code, root)?.let { FastExtractResult.SingleInfo(it) }
    }

    internal fun parseStreamableJson(sourceUrl: String, code: String, root: JSONObject): VideoInfo? {
        val files = root.optJSONObject("files") ?: return null
        val formats = mutableListOf<Format>()
        val keys = files.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val f = files.optJSONObject(key) ?: continue
            val rawUrl = f.optString("url")
            val mediaUrl =
                when {
                    rawUrl.startsWith("https://") || rawUrl.startsWith("http://") -> rawUrl
                    rawUrl.startsWith("//") -> "https:$rawUrl"
                    else -> continue
                }
            val height = f.optDouble("height").takeIf { !it.isNaN() && it > 0.0 }
            val width = f.optDouble("width").takeIf { !it.isNaN() && it > 0.0 }
            formats.add(
                Format(
                    formatId = key,
                    formatNote = height?.let { "${it.toInt()}p" } ?: key,
                    ext = "mp4",
                    url = mediaUrl,
                    width = width,
                    height = height,
                    fileSize = f.optDouble("size").takeIf { !it.isNaN() && it > 0.0 },
                    vcodec = "avc1",
                    acodec = "mp4a",
                    httpHeaders = buildHeaders(WEB_UA, "https://streamable.com/"),
                )
            )
        }
        if (formats.isEmpty()) return null
        val thumbRaw = root.optString("thumbnail_url")
        val thumb =
            when {
                thumbRaw.startsWith("http") -> thumbRaw
                thumbRaw.startsWith("//") -> "https:$thumbRaw"
                else -> null
            }
        return VideoInfo(
            id = code,
            title = root.optString("title").ifBlank { "Streamable $code" },
            uploader = "Streamable",
            thumbnail = thumb,
            duration = root.optDouble("duration").takeIf { !it.isNaN() && it > 0.0 },
            formats = formats.sortedByDescending { it.height ?: 0.0 },
            webpageUrl = sourceUrl,
            originalUrl = sourceUrl,
            extractor = "streamable",
            extractorKey = "Streamable",
            ext = "mp4",
        )
    }

    // ============================================================================================
    // SHARED FAST EMBED / WEBVIEW CAPTURE HELPER
    // ============================================================================================

    internal fun findNativeEmbedIframeUrl(html: String): String? {
        val iframeSrcRegex =
            Regex("""<iframe[^>]+src=["'](https?:[^"']+)["']""", RegexOption.IGNORE_CASE)
        for (match in iframeSrcRegex.findAll(html)) {
            val src = FastMediaExtractor.unescapeJsonUrl(match.groupValues[1])
            val lower = src.lowercase(Locale.US)
            if (lower.contains("player.castr.com") ||
                lower.contains("castr.io/") ||
                lower.contains("player.vimeo.com") ||
                lower.contains("dailymotion.com/embed") ||
                lower.contains("player.twitch.tv") ||
                lower.contains("clips.twitch.tv/embed") ||
                lower.contains("player.kick.com") ||
                lower.contains("rumble.com/embed")
            ) {
                return src
            }
        }
        return null
    }

    private suspend fun extractViaFastWebView(
        url: String,
        extractorName: String,
        isLive: Boolean = false,
    ): FastExtractResult? {
        val captured = HeadlessWebViewExtractor.loadAndCapture(url, timeoutMs = 4800L, videoOnly = true)
            ?: return null
        val candidates =
            (captured.interceptedVideos + captured.domVideos)
                .map(FastMediaExtractor::unescapeJsonUrl)
                .filter { it.startsWith("http") }
                .distinct()
        if (candidates.isEmpty()) return null
        val formats =
            candidates.take(6).mapIndexed { idx, streamUrl ->
                val isHls = streamUrl.contains(".m3u8", ignoreCase = true)
                Format(
                    formatId = "wv_$idx",
                    formatNote = if (isHls) (if (isLive) "Live HLS" else "HLS") else "MP4",
                    ext = "mp4",
                    protocol = if (isHls) "m3u8_native" else null,
                    url = streamUrl,
                    vcodec = "avc1",
                    acodec = "mp4a",
                    httpHeaders = buildHeaders(captured.userAgent.ifBlank { WEB_UA }, captured.finalUrl.ifBlank { url }),
                )
            }
        return FastExtractResult.SingleInfo(
            VideoInfo(
                id = url.hashCode().toUInt().toString(16),
                title = captured.title.ifBlank { extractorName },
                uploader = extractorName,
                thumbnail = (captured.interceptedImages + captured.domImages).firstOrNull(),
                liveStatus = if (isLive && candidates.any { it.contains(".m3u8", ignoreCase = true) }) "is_live" else null,
                formats = formats,
                webpageUrl = captured.finalUrl.ifBlank { url },
                originalUrl = url,
                extractor = extractorName.lowercase(Locale.US),
                extractorKey = extractorName,
                ext = "mp4",
            )
        )
    }

    private fun buildHeaders(userAgent: String, referer: String): Map<String, String> =
        buildMap {
            if (userAgent.isNotBlank()) put("User-Agent", userAgent)
            if (referer.isNotBlank()) put("Referer", referer)
        }

    private fun resolveRelativeUrl(base: String, relative: String): String =
        runCatching { URI(base).resolve(relative).toString() }.getOrDefault(relative)

    private fun urlEncode(value: String): String =
        runCatching { URLEncoder.encode(value, "UTF-8") }.getOrDefault(value)
}
