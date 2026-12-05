package com.bettertube.app.util

import android.net.Uri
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * Native fast extractors for YouTube (Shorts + Innertube Playlists) and SoundCloud (Tracks + Sets),
 * avoiding slow Python/yt-dlp process startup whenever direct streams or flat entries are available.
 */
internal object FastPlaylistAndAudioExtractor {

    private const val WEB_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
    private const val SOUNDCLOUD_API = "https://api-v2.soundcloud.com"
    private val cachedSoundCloudClientId = AtomicReference<String?>(null)

    fun extractYouTubePlaylistId(url: String): String? {
        val androidUri = runCatching { Uri.parse(url) }.getOrNull()
        val javaUri = if (androidUri == null) runCatching { java.net.URI(url) }.getOrNull() else null
        val listParam =
            runCatching { androidUri?.getQueryParameter("list") }.getOrNull()
                ?: javaUri?.rawQuery
                    ?.split('&')
                    ?.firstOrNull { it.startsWith("list=", ignoreCase = true) }
                    ?.substringAfter('=')
        if (!listParam.isNullOrBlank()) return listParam.trim()
        val segments =
            runCatching { androidUri?.pathSegments }.getOrNull()
                ?: javaUri?.path?.split('/')?.filter { it.isNotEmpty() }
                ?: emptyList()
        if (segments.size >= 2 && segments[0].equals("playlist", ignoreCase = true)) {
            return segments[1].trim().takeIf { it.isNotEmpty() }
        }
        return null
    }

    fun buildYouTubeSapisidAuthHeader(cookieHeader: String): Pair<String, String>? {
        if (cookieHeader.isBlank()) return null
        val pairs =
            cookieHeader.split(';').mapNotNull { entry ->
                val idx = entry.indexOf('=')
                if (idx <= 0) return@mapNotNull null
                entry.substring(0, idx).trim() to entry.substring(idx + 1).trim()
            }.toMap()
        val sapisid =
            pairs["SAPISID"]
                ?: pairs["__Secure-3PAPISID"]
                ?: pairs["__Secure-1PAPISID"]
                ?: return null
        val timestamp = System.currentTimeMillis() / 1000L
        val origin = "https://www.youtube.com"
        val digest =
            MessageDigest.getInstance("SHA-1")
                .digest("$timestamp $sapisid $origin".toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
        return "SAPISIDHASH ${timestamp}_$digest" to origin
    }

    fun extractYouTubePlaylistFast(url: String, cookieHeader: String = ""): PlaylistResult? {
        val listId = extractYouTubePlaylistId(url) ?: return null
        // Skip dynamic auto-mixes like RD... if not browseable or handle them via browse/HTML
        val isMusic = url.contains("music.youtube.com", ignoreCase = true)
        val browseId = if (listId.startsWith("VL")) listId else "VL$listId"

        val apiResult =
            runCatching {
                val payload =
                    JSONObject().apply {
                        put("browseId", browseId)
                        put(
                            "context",
                            JSONObject().apply {
                                put(
                                    "client",
                                    JSONObject().apply {
                                        put("clientName", if (isMusic) "WEB_REMIX" else "WEB")
                                        put("clientVersion", if (isMusic) "1.20241126.01.00" else "2.20241126.01.00")
                                        put("hl", "en")
                                        put("gl", "US")
                                    },
                                )
                            },
                        )
                    }
                val reqBuilder =
                    Request.Builder()
                        .url("https://www.youtube.com/youtubei/v1/browse?prettyPrint=false")
                        .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                        .header("User-Agent", WEB_USER_AGENT)
                        .header("Origin", "https://www.youtube.com")
                        .header("Referer", url)
                if (cookieHeader.isNotBlank()) {
                    reqBuilder.header("Cookie", cookieHeader)
                    buildYouTubeSapisidAuthHeader(cookieHeader)?.let { (auth, origin) ->
                        reqBuilder.header("Authorization", auth)
                        reqBuilder.header("X-Origin", origin)
                    }
                }
                val body =
                    FastMediaExtractor.extendedHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                        if (!resp.isSuccessful) return@use null
                        resp.body?.string()
                    } ?: return@runCatching null
                parseYouTubeBrowsePlaylistJson(JSONObject(body), url, listId)
            }.getOrNull()

        if (apiResult != null && !apiResult.entries.isNullOrEmpty()) {
            return apiResult
        }

        // Fallback: scrape ytInitialData directly from playlist HTML
        return runCatching {
            val html = FastMediaExtractor.fetchTextOnly(url, WEB_USER_AGENT, cookieHeader, "https://www.youtube.com/")
                ?: return@runCatching null
            val initialDataStr = extractBalancedJsonAfterMarker(html, "var ytInitialData = ")
                ?: extractBalancedJsonAfterMarker(html, "ytInitialData = ")
                ?: return@runCatching null
            parseYouTubeBrowsePlaylistJson(JSONObject(initialDataStr), url, listId)
        }.getOrNull()
    }

    internal fun parseYouTubeBrowsePlaylistJson(
        root: JSONObject,
        sourceUrl: String,
        listId: String,
    ): PlaylistResult? {
        val headerObj = root.optJSONObject("header")
        val metadataTitle =
            root.optJSONObject("metadata")
                ?.optJSONObject("playlistMetadataRenderer")
                ?.optString("title")
                ?.takeIf { it.isNotBlank() }
                ?: extractTextFromRunsOrSimple(headerObj?.optJSONObject("playlistHeaderRenderer")?.optJSONObject("title"))
                ?: root.optJSONObject("microformat")
                    ?.optJSONObject("microformatDataRenderer")
                    ?.optString("title")
                    ?.takeIf { it.isNotBlank() }
                ?: "YouTube Playlist"

        val playlistOwner =
            extractTextFromRunsOrSimple(
                headerObj?.optJSONObject("playlistHeaderRenderer")?.optJSONObject("ownerText")
            )

        val collectedEntries = ArrayList<PlaylistEntry>()
        val seenIds = HashSet<String>()
        collectPlaylistRenderersRecursively(root, collectedEntries, seenIds)
        if (collectedEntries.isEmpty()) return null

        return PlaylistResult(
            uploader = playlistOwner,
            channel = playlistOwner,
            title = metadataTitle,
            type = "playlist",
            entries = collectedEntries,
            webpageUrl = sourceUrl,
            originalUrl = sourceUrl,
            extractorKey = "YoutubeTab",
        )
    }

    private fun collectPlaylistRenderersRecursively(
        node: Any?,
        out: MutableList<PlaylistEntry>,
        seenIds: MutableSet<String>,
    ) {
        when (node) {
            is JSONObject -> {
                val plVideo = node.optJSONObject("playlistVideoRenderer")
                if (plVideo != null) {
                    val vidId = plVideo.optString("videoId").trim()
                    if (vidId.length == 11 && seenIds.add(vidId)) {
                        val title = extractTextFromRunsOrSimple(plVideo.optJSONObject("title")).orEmpty()
                        val author = extractTextFromRunsOrSimple(plVideo.optJSONObject("shortBylineText"))
                        val lengthSec = plVideo.optString("lengthSeconds").toDoubleOrNull()
                        val lengthText = extractTextFromRunsOrSimple(plVideo.optJSONObject("lengthText"))
                        val thumb = extractBestThumbnail(plVideo.optJSONObject("thumbnail"))
                            ?: "https://i.ytimg.com/vi/$vidId/mqdefault.jpg"
                        out.add(
                            PlaylistEntry(
                                id = vidId,
                                ieKey = "Youtube",
                                url = "https://www.youtube.com/watch?v=$vidId",
                                title = title.ifBlank { vidId },
                                duration = lengthSec ?: parseClockDurationSeconds(lengthText),
                                durationString = lengthText,
                                uploader = author,
                                channel = author,
                                thumbnail = thumb,
                                thumbnails = listOf(Thumbnail(url = thumb)),
                            )
                        )
                    }
                }

                val plPanelVideo = node.optJSONObject("playlistPanelVideoRenderer")
                if (plPanelVideo != null) {
                    val vidId = plPanelVideo.optString("videoId").trim()
                    if (vidId.length == 11 && seenIds.add(vidId)) {
                        val title = extractTextFromRunsOrSimple(plPanelVideo.optJSONObject("title")).orEmpty()
                        val author = extractTextFromRunsOrSimple(plPanelVideo.optJSONObject("shortBylineText"))
                            ?: extractTextFromRunsOrSimple(plPanelVideo.optJSONObject("longBylineText"))
                        val lengthText = extractTextFromRunsOrSimple(plPanelVideo.optJSONObject("lengthText"))
                        val thumb = extractBestThumbnail(plPanelVideo.optJSONObject("thumbnail"))
                            ?: "https://i.ytimg.com/vi/$vidId/mqdefault.jpg"
                        out.add(
                            PlaylistEntry(
                                id = vidId,
                                ieKey = "Youtube",
                                url = "https://www.youtube.com/watch?v=$vidId",
                                title = title.ifBlank { vidId },
                                duration = parseClockDurationSeconds(lengthText),
                                durationString = lengthText,
                                uploader = author,
                                channel = author,
                                thumbnail = thumb,
                                thumbnails = listOf(Thumbnail(url = thumb)),
                            )
                        )
                    }
                }

                val musicItem = node.optJSONObject("musicResponsiveListItemRenderer")
                if (musicItem != null) {
                    val vidId =
                        musicItem.optJSONObject("playlistItemData")?.optString("videoId")?.trim().orEmpty()
                    if (vidId.length == 11 && seenIds.add(vidId)) {
                        val flexCols = musicItem.optJSONArray("flexColumns")
                        val col0 =
                            flexCols?.optJSONObject(0)
                                ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                                ?.optJSONObject("text")
                        val col1 =
                            flexCols?.optJSONObject(1)
                                ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                                ?.optJSONObject("text")
                        val title = extractTextFromRunsOrSimple(col0).orEmpty()
                        val artist = extractTextFromRunsOrSimple(col1)
                        val fixedCols = musicItem.optJSONArray("fixedColumns")
                        val durText =
                            extractTextFromRunsOrSimple(
                                fixedCols?.optJSONObject(0)
                                    ?.optJSONObject("musicResponsiveListItemFixedColumnRenderer")
                                    ?.optJSONObject("text")
                            )
                        val thumb =
                            extractBestThumbnail(
                                musicItem.optJSONObject("thumbnail")
                                    ?.optJSONObject("musicThumbnailRenderer")
                                    ?.optJSONObject("thumbnail")
                            ) ?: "https://i.ytimg.com/vi/$vidId/mqdefault.jpg"
                        out.add(
                            PlaylistEntry(
                                id = vidId,
                                ieKey = "Youtube",
                                url = "https://music.youtube.com/watch?v=$vidId",
                                title = title.ifBlank { vidId },
                                duration = parseClockDurationSeconds(durText),
                                durationString = durText,
                                uploader = artist,
                                channel = artist,
                                thumbnail = thumb,
                                thumbnails = listOf(Thumbnail(url = thumb)),
                            )
                        )
                    }
                }

                val keys = node.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    if (key == "playlistVideoRenderer" || key == "playlistPanelVideoRenderer") continue
                    collectPlaylistRenderersRecursively(node.opt(key), out, seenIds)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    collectPlaylistRenderersRecursively(node.opt(i), out, seenIds)
                }
            }
        }
    }

    suspend fun extractSoundCloudFast(url: String, cookieHeader: String = ""): FastExtractResult? {
        val cleanUrl =
            if (url.contains("on.soundcloud.com", true) || url.contains("snd.sc", true)) {
                FastMediaExtractor.resolveRedirectChainSafely(
                    startUrl = url,
                    userAgent = WEB_USER_AGENT,
                ).substringBefore('?')
            } else {
                url.substringBefore('?')
            }

        val (finalUrl, html) =
            FastMediaExtractor.fetchTextWithFinalUrl(
                url = cleanUrl,
                userAgent = WEB_USER_AGENT,
                cookieHeader = cookieHeader,
                referer = "https://soundcloud.com/",
            ) ?: return null

        val hydrationJson = extractSoundCloudHydrationArray(html) ?: return null
        val clientId = resolveSoundCloudClientId(html) ?: return null

        for (i in 0 until hydrationJson.length()) {
            val item = hydrationJson.optJSONObject(i) ?: continue
            val hydratable = item.optString("hydratable")
            val data = item.optJSONObject("data") ?: continue

            if (hydratable == "sound") {
                return buildSoundCloudSingleInfo(data, finalUrl, clientId)
            }
            if (hydratable == "playlist") {
                val result = buildSoundCloudPlaylistResult(data, finalUrl, clientId)
                if (result != null && !result.entries.isNullOrEmpty()) {
                    return FastExtractResult.Playlist(result)
                }
            }
        }
        return null
    }

    internal fun extractSoundCloudHydrationArray(html: String): JSONArray? {
        val marker = "window.__sc_hydration = "
        val start = html.indexOf(marker)
        if (start < 0) return null
        val jsonStart = start + marker.length
        val endScript = html.indexOf(";</script>", startIndex = jsonStart)
        val raw =
            if (endScript > jsonStart) {
                html.substring(jsonStart, endScript).trim()
            } else {
                extractBalancedJsonArray(html, jsonStart) ?: return null
            }
        return runCatching { JSONArray(raw) }.getOrNull()
    }

    private fun resolveSoundCloudClientId(html: String): String? {
        cachedSoundCloudClientId.get()?.takeIf { it.isNotBlank() }?.let { return it }

        val scriptUrls =
            Regex("""https://a-v2\.sndcdn\.com/assets/[^"'\s]+\.js""")
                .findAll(html)
                .map { it.value }
                .toList()
                .reversed() // Last scripts usually hold app client_id

        for (scriptUrl in scriptUrls.take(6)) {
            val js = FastMediaExtractor.fetchTextOnly(scriptUrl, WEB_USER_AGENT) ?: continue
            val cid =
                Regex("""client_id\s*:\s*["']([A-Za-z0-9]{20,48})["']""")
                    .find(js)
                    ?.groupValues
                    ?.getOrNull(1)
            if (!cid.isNullOrBlank()) {
                cachedSoundCloudClientId.set(cid)
                return cid
            }
        }
        return null
    }

    private fun buildSoundCloudSingleInfo(
        track: JSONObject,
        pageUrl: String,
        clientId: String,
    ): FastExtractResult? {
        val title = track.optString("title").trim().ifBlank { "SoundCloud Track" }
        val trackId = track.optLong("id", 0L).let { if (it > 0) it.toString() else pageUrl.hashCode().toUInt().toString(16) }
        val author =
            track.optJSONObject("user")?.optString("username")?.takeIf { it.isNotBlank() }
                ?: "SoundCloud"
        val thumb =
            (track.optString("artwork_url").takeIf { it.startsWith("http") }
                ?: track.optJSONObject("user")?.optString("avatar_url")?.takeIf { it.startsWith("http") })
                ?.replace("-large.", "-t500x500.")
        val durationSec = track.optDouble("duration", 0.0).takeIf { it > 0.0 }?.div(1000.0)
        val trackAuth = track.optString("track_authorization")

        val transcodings =
            track.optJSONObject("media")?.optJSONArray("transcodings") ?: return null
        var progressiveUrl: String? = null
        var hlsOpusUrl: String? = null

        for (i in 0 until transcodings.length()) {
            val tr = transcodings.optJSONObject(i) ?: continue
            val apiMediaUrl = tr.optString("url").takeIf { it.startsWith("http") } ?: continue
            val protocol = tr.optJSONObject("format")?.optString("protocol").orEmpty()
            val mime = tr.optJSONObject("format")?.optString("mime_type").orEmpty()
            val resolved = resolveSoundCloudMediaEndpoint(apiMediaUrl, clientId, trackAuth) ?: continue
            if (protocol == "progressive" && mime.contains("mpeg", ignoreCase = true)) {
                progressiveUrl = resolved
                break
            } else if (protocol == "progressive" && progressiveUrl == null) {
                progressiveUrl = resolved
            } else if (protocol == "hls" && hlsOpusUrl == null) {
                hlsOpusUrl = resolved
            }
        }

        val formats = buildList {
            if (progressiveUrl != null) {
                add(
                    Format(
                        formatId = "http_mp3_128",
                        formatNote = "MP3 128kbps",
                        ext = "mp3",
                        url = progressiveUrl,
                        vcodec = "none",
                        acodec = "mp3",
                        abr = 128.0,
                    )
                )
            }
            if (hlsOpusUrl != null) {
                add(
                    Format(
                        formatId = "hls_opus",
                        formatNote = "HLS",
                        ext = if (hlsOpusUrl.contains(".mp3")) "mp3" else "m4a",
                        url = hlsOpusUrl,
                        vcodec = "none",
                        acodec = "mp4a",
                        abr = 128.0,
                    )
                )
            }
        }
        if (formats.isEmpty()) return null

        return FastExtractResult.SingleInfo(
            VideoInfo(
                id = trackId,
                title = title,
                uploader = author,
                channel = author,
                thumbnail = thumb,
                duration = durationSec,
                originalUrl = pageUrl,
                webpageUrl = track.optString("permalink_url").takeIf { it.startsWith("http") } ?: pageUrl,
                extractor = "soundcloud",
                extractorKey = "Soundcloud",
                ext = formats.first().ext ?: "mp3",
                vcodec = "none",
                acodec = formats.first().acodec,
                formats = formats,
            )
        )
    }

    private fun resolveSoundCloudMediaEndpoint(
        transcodingUrl: String,
        clientId: String,
        trackAuth: String,
    ): String? =
        runCatching {
            val sep = if ('?' in transcodingUrl) '&' else '?'
            val fullUrl =
                buildString {
                    append(transcodingUrl).append(sep).append("client_id=").append(clientId)
                    if (trackAuth.isNotBlank()) {
                        append("&track_authorization=").append(Uri.encode(trackAuth))
                    }
                }
            val body = FastMediaExtractor.fetchTextOnly(fullUrl, WEB_USER_AGENT) ?: return@runCatching null
            JSONObject(body).optString("url").takeIf { it.startsWith("http") }
        }.getOrNull()

    private fun buildSoundCloudPlaylistResult(
        playlist: JSONObject,
        pageUrl: String,
        clientId: String,
    ): PlaylistResult? {
        val title = playlist.optString("title").trim().ifBlank { "SoundCloud Set" }
        val uploader = playlist.optJSONObject("user")?.optString("username")?.takeIf { it.isNotBlank() }
        val rawTracks = playlist.optJSONArray("tracks") ?: return null
        val completeTracks = ArrayList<JSONObject>()
        val missingIds = ArrayList<Long>()

        for (i in 0 until rawTracks.length()) {
            val t = rawTracks.optJSONObject(i) ?: continue
            if (t.has("title") && t.optString("permalink_url").startsWith("http")) {
                completeTracks.add(t)
            } else {
                val id = t.optLong("id", 0L)
                if (id > 0L) missingIds.add(id)
            }
        }

        // Batch hydrate remaining track stubs via SoundCloud /tracks?ids=...
        missingIds.chunked(40).forEach { batch ->
            val idsParam = batch.joinToString(",")
            val batchUrl = "$SOUNDCLOUD_API/tracks?ids=$idsParam&client_id=$clientId"
            val body = FastMediaExtractor.fetchTextOnly(batchUrl, WEB_USER_AGENT) ?: return@forEach
            runCatching {
                val arr = JSONArray(body)
                for (j in 0 until arr.length()) {
                    arr.optJSONObject(j)?.let { completeTracks.add(it) }
                }
            }
        }

        val entries =
            completeTracks.mapNotNull { t ->
                val permalink = t.optString("permalink_url").takeIf { it.startsWith("http") } ?: return@mapNotNull null
                val trackTitle = t.optString("title").trim().ifBlank { return@mapNotNull null }
                val durSec = t.optDouble("duration", 0.0).takeIf { it > 0.0 }?.div(1000.0) ?: 0.0
                val artist = t.optJSONObject("user")?.optString("username") ?: uploader
                val thumb =
                    (t.optString("artwork_url").takeIf { it.startsWith("http") }
                        ?: t.optJSONObject("user")?.optString("avatar_url")?.takeIf { it.startsWith("http") })
                        ?.replace("-large.", "-t500x500.")
                PlaylistEntry(
                    id = t.optLong("id", 0L).takeIf { it > 0 }?.toString(),
                    ieKey = "Soundcloud",
                    url = permalink,
                    title = trackTitle,
                    duration = durSec,
                    uploader = artist,
                    channel = artist,
                    thumbnail = thumb,
                    thumbnails = thumb?.let { listOf(Thumbnail(url = it)) } ?: emptyList(),
                )
            }

        if (entries.isEmpty()) return null
        return PlaylistResult(
            uploader = uploader,
            channel = uploader,
            title = title,
            type = "playlist",
            entries = entries,
            webpageUrl = pageUrl,
            originalUrl = pageUrl,
            extractorKey = "SoundcloudSet",
        )
    }

    private fun extractBalancedJsonAfterMarker(html: String, marker: String): String? {
        val idx = html.indexOf(marker)
        if (idx < 0) return null
        val start = html.indexOf('{', idx + marker.length)
        if (start < 0) return null
        var depth = 0
        var inString = false
        var escaped = false
        for (i in start until html.length) {
            val c = html[i]
            if (escaped) {
                escaped = false
            } else if (c == '\\' && inString) {
                escaped = true
            } else if (c == '"') {
                inString = !inString
            } else if (!inString) {
                if (c == '{') depth++
                else if (c == '}') {
                    depth--
                    if (depth == 0) return html.substring(start, i + 1)
                }
            }
        }
        return null
    }

    private fun extractBalancedJsonArray(html: String, startOffset: Int): String? {
        val start = html.indexOf('[', startOffset)
        if (start < 0) return null
        var depth = 0
        var inString = false
        var escaped = false
        for (i in start until html.length) {
            val c = html[i]
            if (escaped) {
                escaped = false
            } else if (c == '\\' && inString) {
                escaped = true
            } else if (c == '"') {
                inString = !inString
            } else if (!inString) {
                if (c == '[') depth++
                else if (c == ']') {
                    depth--
                    if (depth == 0) return html.substring(start, i + 1)
                }
            }
        }
        return null
    }

    private fun extractTextFromRunsOrSimple(obj: JSONObject?): String? {
        if (obj == null) return null
        obj.optString("simpleText").takeIf { it.isNotBlank() }?.let { return it }
        val runs = obj.optJSONArray("runs") ?: return null
        return buildString {
            for (i in 0 until runs.length()) {
                append(runs.optJSONObject(i)?.optString("text").orEmpty())
            }
        }.trim().takeIf { it.isNotBlank() }
    }

    private fun extractBestThumbnail(thumbContainer: JSONObject?): String? {
        val arr = thumbContainer?.optJSONArray("thumbnails") ?: return null
        if (arr.length() == 0) return null
        return arr.optJSONObject(arr.length() - 1)?.optString("url")?.takeIf { it.startsWith("http") }
    }

    private fun parseClockDurationSeconds(text: String?): Double? {
        val clean = text?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val parts = clean.split(':').mapNotNull { it.toLongOrNull() }
        if (parts.isEmpty()) return null
        return when (parts.size) {
            3 -> (parts[0] * 3600 + parts[1] * 60 + parts[2]).toDouble()
            2 -> (parts[0] * 60 + parts[1]).toDouble()
            1 -> parts[0].toDouble()
            else -> null
        }
    }
}
