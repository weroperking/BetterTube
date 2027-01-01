package com.bettertube.app.data

import android.net.Uri
import com.bettertube.app.App
import com.bettertube.app.R
import com.bettertube.app.util.AccountAuthManager
import com.bettertube.app.util.FastMediaExtractor
import com.bettertube.app.util.FastPlaylistAndAudioExtractor
import com.bettertube.app.util.FileUtil.getCookiesFile
import com.bettertube.app.util.PreferenceUtil
import com.bettertube.app.util.PreferenceUtil.getString
import com.bettertube.app.util.RegionCatalog
import com.bettertube.app.util.YOUTUBE_DATA_SYNC_ID
import com.bettertube.app.util.toDurationText
import com.bettertube.app.util.toHttpsUrl
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * Direct HTTP/2 InnerTube JSON + fast HTML fallback engine for Search, YouTube Home,
 * YouTube Music Discovery, Subscriptions, and Account Library feeds.
 */
internal object FastInnerTubeFeedEngine {
    private const val WEB_CLIENT_NAME = "WEB"
    private const val WEB_CLIENT_VERSION = "2.20250301.01.00"
    private const val WEB_CLIENT_ID = "1"
    private const val WEB_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/133.0.0.0 Safari/537.36"

    private const val REMIX_CLIENT_NAME = "WEB_REMIX"
    private const val REMIX_CLIENT_VERSION = "1.20250301.01.00"
    private const val REMIX_CLIENT_ID = "67"

    private const val ANDROID_CLIENT_NAME = "ANDROID"
    private const val ANDROID_CLIENT_VERSION = "20.09.38"
    private const val ANDROID_CLIENT_ID = "3"
    private const val ANDROID_UA =
        "com.google.android.youtube/20.09.38 (Linux; U; Android 14) gzip"

    @Volatile
    private var cachedCookieStamp: Long = -1L

    @Volatile
    private var cachedCookieHeader: String = ""

    private fun readYouTubeCookieHeader(): String {
        val state = AccountAuthManager.accountState.value
        val file: File =
            runCatching { App.context.getCookiesFile() }.getOrNull() ?: return ""
        if (!file.exists()) {
            cachedCookieStamp = -1L
            cachedCookieHeader = ""
            return if (state.restrictedModeEnabled) "PREF=f2=8000000" else ""
        }
        val stamp = file.lastModified()
        if (stamp != cachedCookieStamp || cachedCookieHeader.isBlank()) {
            val map = LinkedHashMap<String, String>()
            runCatching {
                file.readText().lineSequence().forEach { line ->
                    if (line.isBlank() || line.startsWith("#")) return@forEach
                    val cols = line.split('\t')
                    if (cols.size >= 7 &&
                        (cols[0].contains("youtube.com", ignoreCase = true) ||
                            cols[0].contains("google.com", ignoreCase = true))
                    ) {
                        val k = cols[5].trim()
                        val v = cols[6].trim()
                        if (k.isNotEmpty() && v.isNotEmpty()) map[k] = v
                    }
                }
            }
            if (state.restrictedModeEnabled) {
                val existingPref = map["PREF"].orEmpty()
                if (!existingPref.contains("f2=8000000")) {
                    map["PREF"] = if (existingPref.isBlank()) "f2=8000000" else "$existingPref&f2=8000000"
                }
            }
            cachedCookieHeader = map.entries.joinToString("; ") { "${it.key}=${it.value}" }
            cachedCookieStamp = stamp
        }
        return cachedCookieHeader
    }

    private fun localeHlGl(): Pair<String, String> {
        val locale = Locale.getDefault()
        val hl = locale.language.takeIf { it.isNotBlank() } ?: "en"
        val gl = runCatching { PreferenceUtil.resolveEffectiveRegionCode() }.getOrDefault("US")
        return hl to gl
    }

    private fun buildClientContext(
        clientName: String,
        clientVersion: String,
        androidSdkVersion: Int? = null,
    ): JSONObject {
        val (hl, gl) = localeHlGl()
        return JSONObject().apply {
            put(
                "client",
                JSONObject().apply {
                    put("clientName", clientName)
                    put("clientVersion", clientVersion)
                    put("hl", hl)
                    put("gl", gl)
                    if (androidSdkVersion != null) {
                        put("androidSdkVersion", androidSdkVersion)
                    }
                },
            )
        }
    }

    private fun postInnerTube(
        host: String,
        endpoint: String,
        payload: JSONObject,
        clientNameHeader: String,
        clientVersion: String,
        userAgent: String,
        includeAuth: Boolean,
        useExtendedTimeout: Boolean = false,
    ): JSONObject? =
        runCatching {
            val cookieHeader = if (includeAuth) readYouTubeCookieHeader() else ""
            val origin = "https://$host"
            val reqBuilder =
                Request.Builder()
                    .url("$origin/youtubei/v1/$endpoint?prettyPrint=false")
                    .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .header("User-Agent", userAgent)
                    .header("X-YouTube-Client-Name", clientNameHeader)
                    .header("X-YouTube-Client-Version", clientVersion)
                    .header("Origin", origin)
                    .header("Referer", "$origin/")

            if (cookieHeader.isNotBlank()) {
                reqBuilder.header("Cookie", cookieHeader)
                reqBuilder.header("X-Goog-AuthUser", "0")
                FastPlaylistAndAudioExtractor.buildYouTubeSapisidAuthHeader(cookieHeader)?.let { (auth, authOrigin) ->
                    reqBuilder.header("Authorization", auth)
                    reqBuilder.header("X-Origin", authOrigin)
                }
                val syncId = runCatching { YOUTUBE_DATA_SYNC_ID.getString("") }.getOrDefault("")
                val pageId = syncId.substringAfter("||", "").trim()
                if (pageId.isNotEmpty()) {
                    reqBuilder.header("X-Goog-PageId", pageId)
                }
            }

            val client =
                if (useExtendedTimeout) FastMediaExtractor.extendedHttpClient
                else FastMediaExtractor.httpClient
            client.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string() ?: return@use null
                JSONObject(body)
            }
        }.getOrNull()

    private fun fetchInitialDataFromHtml(url: String, includeAuth: Boolean): JSONObject? =
        runCatching {
            val cookieHeader = if (includeAuth) readYouTubeCookieHeader() else ""
            val reqBuilder =
                Request.Builder()
                    .url(url)
                    .get()
                    .header("User-Agent", WEB_UA)
                    .header("Accept-Language", "${Locale.getDefault().language.ifBlank { "en" }},en;q=0.9")
            if (cookieHeader.isNotBlank()) {
                reqBuilder.header("Cookie", cookieHeader)
            }
            FastMediaExtractor.httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val html = resp.body?.string().orEmpty()
                if (html.isBlank()) return@use null
                extractYtInitialDataJson(html)
            }
        }.getOrNull()

    private fun extractYtInitialDataJson(html: String): JSONObject? {
        val marker =
            listOf("var ytInitialData = ", "window[\"ytInitialData\"] = ", "ytInitialData = ")
                .firstNotNullOfOrNull { token ->
                    val idx = html.indexOf(token)
                    if (idx >= 0) idx + token.length else null
                } ?: return null
        val start = html.indexOf('{', marker)
        if (start < 0) return null
        var depth = 0
        var inString = false
        var escaped = false
        for (i in start until html.length) {
            val c = html[i]
            if (escaped) {
                escaped = false
                continue
            }
            if (c == '\\' && inString) {
                escaped = true
                continue
            }
            if (c == '"') {
                inString = !inString
                continue
            }
            if (!inString) {
                if (c == '{') depth++
                else if (c == '}') {
                    depth--
                    if (depth == 0) {
                        val jsonSlice = html.substring(start, i + 1)
                        return runCatching { JSONObject(jsonSlice) }.getOrNull()
                    }
                }
            }
        }
        return null
    }

    suspend fun searchSuggestions(query: String): List<String> =
        withContext(Dispatchers.IO) {
            val clean = query.trim()
            if (clean.isEmpty()) return@withContext emptyList()
            FeedCacheStore.getSearchSuggestions(clean)?.let { return@withContext it }

            runCatching {
                val (hl, _) = localeHlGl()
                val encoded = Uri.encode(clean)
                val url =
                    "https://suggestqueries.google.com/complete/search?client=firefox&ds=yt&hl=$hl&q=$encoded"
                val req =
                    Request.Builder()
                        .url(url)
                        .header("User-Agent", WEB_UA)
                        .build()
                FastMediaExtractor.httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching emptyList()
                    val body = resp.body?.string().orEmpty()
                    val root = JSONArray(body)
                    if (root.length() < 2) return@runCatching emptyList()
                    val arr = root.getJSONArray(1)
                    buildList {
                        for (i in 0 until arr.length()) {
                            val text = arr.optString(i).trim()
                            if (text.isNotBlank() && !contains(text)) add(text)
                        }
                    }.take(8).also { FeedCacheStore.putSearchSuggestions(clean, it) }
                }
            }.getOrDefault(emptyList())
        }

    suspend fun searchVideos(query: String, limit: Int = 20): List<FeedVideoItem>? =
        withContext(Dispatchers.IO) {
            val clean = query.trim()
            if (clean.isEmpty()) return@withContext emptyList()

            val payloadWeb =
                JSONObject().apply {
                    put("context", buildClientContext(WEB_CLIENT_NAME, WEB_CLIENT_VERSION))
                    put("query", clean)
                }
            val webJson =
                postInnerTube(
                    host = "www.youtube.com",
                    endpoint = "search",
                    payload = payloadWeb,
                    clientNameHeader = WEB_CLIENT_ID,
                    clientVersion = WEB_CLIENT_VERSION,
                    userAgent = WEB_UA,
                    includeAuth = true,
                )
            val webItems = webJson?.let { parseVideoItemsFromJson(it, limit) }.orEmpty()
            if (webItems.isNotEmpty()) return@withContext webItems

            val payloadAndroid =
                JSONObject().apply {
                    put("context", buildClientContext(ANDROID_CLIENT_NAME, ANDROID_CLIENT_VERSION, 34))
                    put("query", clean)
                }
            val androidJson =
                postInnerTube(
                    host = "www.youtube.com",
                    endpoint = "search",
                    payload = payloadAndroid,
                    clientNameHeader = ANDROID_CLIENT_ID,
                    clientVersion = ANDROID_CLIENT_VERSION,
                    userAgent = ANDROID_UA,
                    includeAuth = false,
                )
            androidJson?.let { parseVideoItemsFromJson(it, limit) }?.takeIf { it.isNotEmpty() }
        }

    suspend fun youtubeFeed(signedIn: Boolean, limit: Int = 25): List<FeedVideoItem>? =
        withContext(Dispatchers.IO) {
            val (_, gl) = localeHlGl()
            val homePayload =
                JSONObject().apply {
                    put("context", buildClientContext(WEB_CLIENT_NAME, WEB_CLIENT_VERSION))
                    put("browseId", "FEwhat_to_watch")
                }
            val homeJson =
                postInnerTube(
                    host = "www.youtube.com",
                    endpoint = "browse",
                    payload = homePayload,
                    clientNameHeader = WEB_CLIENT_ID,
                    clientVersion = WEB_CLIENT_VERSION,
                    userAgent = WEB_UA,
                    includeAuth = signedIn,
                )
            val homeItems = homeJson?.let { parseVideoItemsFromJson(it, limit) }.orEmpty()
            if (homeItems.isNotEmpty()) return@withContext homeItems

            if (signedIn) {
                val subPayload =
                    JSONObject().apply {
                        put("context", buildClientContext(WEB_CLIENT_NAME, WEB_CLIENT_VERSION))
                        put("browseId", "FEsubscriptions")
                    }
                val subItems =
                    postInnerTube(
                        host = "www.youtube.com",
                        endpoint = "browse",
                        payload = subPayload,
                        clientNameHeader = WEB_CLIENT_ID,
                        clientVersion = WEB_CLIENT_VERSION,
                        userAgent = WEB_UA,
                        includeAuth = true,
                    )?.let { parseVideoItemsFromJson(it, limit) }.orEmpty()
                if (subItems.isNotEmpty()) return@withContext subItems

                val htmlHomeItems =
                    fetchInitialDataFromHtml("https://www.youtube.com/?gl=$gl", includeAuth = true)
                        ?.let { parseVideoItemsFromJson(it, limit) }
                        .orEmpty()
                if (htmlHomeItems.isNotEmpty()) return@withContext htmlHomeItems
            } else {
                val androidHome =
                    JSONObject().apply {
                        put("context", buildClientContext(ANDROID_CLIENT_NAME, ANDROID_CLIENT_VERSION, 34))
                        put("browseId", "FEwhat_to_watch")
                    }
                val androidItems =
                    postInnerTube(
                        host = "www.youtube.com",
                        endpoint = "browse",
                        payload = androidHome,
                        clientNameHeader = ANDROID_CLIENT_ID,
                        clientVersion = ANDROID_CLIENT_VERSION,
                        userAgent = ANDROID_UA,
                        includeAuth = false,
                    )?.let { parseVideoItemsFromJson(it, limit) }.orEmpty()
                if (androidItems.isNotEmpty()) return@withContext androidItems

                val trendingPayload =
                    JSONObject().apply {
                        put("context", buildClientContext(WEB_CLIENT_NAME, WEB_CLIENT_VERSION))
                        put("browseId", "FEtrending")
                    }
                val trendingItems =
                    postInnerTube(
                        host = "www.youtube.com",
                        endpoint = "browse",
                        payload = trendingPayload,
                        clientNameHeader = WEB_CLIENT_ID,
                        clientVersion = WEB_CLIENT_VERSION,
                        userAgent = WEB_UA,
                        includeAuth = false,
                    )?.let { parseVideoItemsFromJson(it, limit) }.orEmpty()
                if (trendingItems.isNotEmpty()) return@withContext trendingItems

                val htmlTrendingItems =
                    fetchInitialDataFromHtml("https://www.youtube.com/feed/trending?gl=$gl", includeAuth = false)
                        ?.let { parseVideoItemsFromJson(it, limit) }
                        .orEmpty()
                if (htmlTrendingItems.isNotEmpty()) return@withContext htmlTrendingItems
            }

            val regionName = RegionCatalog.displayNameForCode(gl)
            searchVideos("trending videos $regionName", limit = 20)
                ?: searchVideos("popular trending videos", limit = 20)
        }

    fun defaultMoodCategories(): List<MusicMoodCategory> =
        listOf(
            MusicMoodCategory("pop", "Pop", "pop hits"),
            MusicMoodCategory("hiphop", "Hip-Hop", "hip hop rap hits"),
            MusicMoodCategory("chill", "Chill", "chill lofi relax music"),
            MusicMoodCategory("workout", "Workout", "workout gym energy music"),
            MusicMoodCategory("focus", "Focus", "focus study instrumental"),
            MusicMoodCategory("party", "Party", "dance party club hits"),
            MusicMoodCategory("romance", "Romance", "romantic love songs"),
            MusicMoodCategory("indie", "Indie", "indie alternative music"),
        )

    suspend fun searchMusic(query: String, limit: Int = 24): MusicSearchResult? =
        withContext(Dispatchers.IO) {
            val clean = query.trim()
            if (clean.isEmpty()) return@withContext MusicSearchResult(query = clean)
            coroutineScope {
                val filteredSongsDeferred = async {
                    val payload =
                        JSONObject().apply {
                            put("context", buildClientContext(REMIX_CLIENT_NAME, REMIX_CLIENT_VERSION))
                            put("query", clean)
                            put("params", "EgWKAQIIAWoMEAMQBBAJEAoQBRAV")
                        }
                    postInnerTube(
                        host = "music.youtube.com",
                        endpoint = "search",
                        payload = payload,
                        clientNameHeader = REMIX_CLIENT_ID,
                        clientVersion = REMIX_CLIENT_VERSION,
                        userAgent = WEB_UA,
                        includeAuth = false,
                    )?.let { parseMusicSongsFromJson(it, limit) }.orEmpty()
                }
                val unfilteredDeferred = async {
                    val payload =
                        JSONObject().apply {
                            put("context", buildClientContext(REMIX_CLIENT_NAME, REMIX_CLIENT_VERSION))
                            put("query", clean)
                        }
                    postInnerTube(
                        host = "music.youtube.com",
                        endpoint = "search",
                        payload = payload,
                        clientNameHeader = REMIX_CLIENT_ID,
                        clientVersion = REMIX_CLIENT_VERSION,
                        userAgent = WEB_UA,
                        includeAuth = false,
                    )
                }

                val unfilteredJson = unfilteredDeferred.await()
                val songsPrimary = filteredSongsDeferred.await()
                val unfilteredSongs = unfilteredJson?.let { parseMusicSongsFromJson(it, limit) }.orEmpty()
                val albumsAndPlaylists =
                    unfilteredJson?.let { parseMusicPlaylistCollages(it, 12) }.orEmpty()
                val combinedSongs = (songsPrimary + unfilteredSongs).distinctBy { it.id }.take(limit)

                if (combinedSongs.isNotEmpty() || albumsAndPlaylists.isNotEmpty()) {
                    return@coroutineScope MusicSearchResult(
                        query = clean,
                        songs = combinedSongs,
                        albumsAndPlaylists = albumsAndPlaylists,
                    )
                }

                // Fallback to regular YouTube search mapped cleanly to music items
                val fallbackSongs = searchMusicSongs(clean, limit)
                if (fallbackSongs.isNotEmpty()) {
                    MusicSearchResult(query = clean, songs = fallbackSongs)
                } else {
                    null
                }
            }
        }

    suspend fun musicFeed(signedIn: Boolean): MusicFeedContent? =
        withContext(Dispatchers.IO) {
            val (_, regionCode) = localeHlGl()
            val regionName = RegionCatalog.displayNameForCode(regionCode)
            coroutineScope {
                val exploreDeferred = async {
                    postInnerTube(
                        host = "music.youtube.com",
                        endpoint = "browse",
                        payload = JSONObject().apply {
                            put("context", buildClientContext(REMIX_CLIENT_NAME, REMIX_CLIENT_VERSION))
                            put("browseId", "FEmusic_explore")
                        },
                        clientNameHeader = REMIX_CLIENT_ID,
                        clientVersion = REMIX_CLIENT_VERSION,
                        userAgent = WEB_UA,
                        includeAuth = signedIn,
                    )
                }
                val chartsDeferred = async {
                    postInnerTube(
                        host = "music.youtube.com",
                        endpoint = "browse",
                        payload = JSONObject().apply {
                            put("context", buildClientContext(REMIX_CLIENT_NAME, REMIX_CLIENT_VERSION))
                            put("browseId", "FEmusic_charts")
                        },
                        clientNameHeader = REMIX_CLIENT_ID,
                        clientVersion = REMIX_CLIENT_VERSION,
                        userAgent = WEB_UA,
                        includeAuth = signedIn,
                    )
                }
                val homeDeferred =
                    if (signedIn) {
                        async {
                            postInnerTube(
                                host = "music.youtube.com",
                                endpoint = "browse",
                                payload = JSONObject().apply {
                                    put("context", buildClientContext(REMIX_CLIENT_NAME, REMIX_CLIENT_VERSION))
                                    put("browseId", "FEmusic_home")
                                },
                                clientNameHeader = REMIX_CLIENT_ID,
                                clientVersion = REMIX_CLIENT_VERSION,
                                userAgent = WEB_UA,
                                includeAuth = true,
                            )
                        }
                    } else null
                val likedVideosDeferred =
                    if (signedIn) {
                        async {
                            postInnerTube(
                                host = "music.youtube.com",
                                endpoint = "browse",
                                payload = JSONObject().apply {
                                    put("context", buildClientContext(REMIX_CLIENT_NAME, REMIX_CLIENT_VERSION))
                                    put("browseId", "FEmusic_liked_videos")
                                },
                                clientNameHeader = REMIX_CLIENT_ID,
                                clientVersion = REMIX_CLIENT_VERSION,
                                userAgent = WEB_UA,
                                includeAuth = true,
                            )
                        }
                    } else null
                val playlistsDeferred =
                    if (signedIn) {
                        async {
                            postInnerTube(
                                host = "music.youtube.com",
                                endpoint = "browse",
                                payload = JSONObject().apply {
                                    put("context", buildClientContext(REMIX_CLIENT_NAME, REMIX_CLIENT_VERSION))
                                    put("browseId", "FEmusic_liked_playlists")
                                },
                                clientNameHeader = REMIX_CLIENT_ID,
                                clientVersion = REMIX_CLIENT_VERSION,
                                userAgent = WEB_UA,
                                includeAuth = true,
                            )
                        }
                    } else null

                val exploreJson = exploreDeferred.await()
                val chartsJson = chartsDeferred.await()
                val homeJson = homeDeferred?.await()
                val likedJson = likedVideosDeferred?.await()
                val playlistsJson = playlistsDeferred?.await()

                val exploreSongs = exploreJson?.let { parseMusicSongsFromJson(it, 24) }.orEmpty()
                val exploreReleases = exploreJson?.let { parseMusicPlaylistCollages(it, 12) }.orEmpty()
                val chartsSongs = chartsJson?.let { parseMusicSongsFromJson(it, 20) }.orEmpty()
                val chartsPlaylists = chartsJson?.let { parseMusicPlaylistCollages(it, 8) }.orEmpty()
                val homeSongs = homeJson?.let { parseMusicSongsFromJson(it, 16) }.orEmpty()
                val likedSongs = likedJson?.let { parseMusicSongsFromJson(it, 12) }.orEmpty()

                val libraryPlaylists =
                    if (signedIn) {
                        buildList {
                            if (likedSongs.isNotEmpty()) {
                                add(
                                    LibraryPlaylistCollage(
                                        id = "LM",
                                        title = App.context.getString(R.string.music_liked_songs),
                                        url = "https://music.youtube.com/playlist?list=LM",
                                        thumbnailUrls = likedSongs.mapNotNull { it.artworkUrl }.distinct().take(4),
                                    )
                                )
                            }
                            val parsedFromPlaylists =
                                playlistsJson?.let { parseMusicPlaylistCollages(it, 8) }.orEmpty()
                            val parsedFromHome =
                                if (parsedFromPlaylists.isEmpty()) {
                                    homeJson?.let { parseMusicPlaylistCollages(it, 8) }.orEmpty()
                                } else emptyList()
                            addAll((parsedFromPlaylists + parsedFromHome).distinctBy { it.id }.take(8))
                        }
                    } else emptyList()

                var mixes = (homeSongs + likedSongs).distinctBy { it.id }.take(16)
                var charts = chartsSongs.distinctBy { it.id }.take(16)
                var trending = exploreSongs.filterNot { s -> charts.any { it.id == s.id } }.take(16)
                val newReleases = (exploreReleases + chartsPlaylists).distinctBy { it.id }.take(12)

                // Regional discovery search boost when InnerTube browse returns partial/empty sections
                if (charts.isEmpty() || mixes.isEmpty() || trending.isEmpty()) {
                    val regionalHitsDeferred = async {
                        searchMusicSongs("top music hits $regionName", 16)
                    }
                    val regionalTrendingDeferred = async {
                        searchMusicSongs("trending official songs $regionName", 16)
                    }
                    val regionalHits = regionalHitsDeferred.await()
                    val regionalTrending = regionalTrendingDeferred.await()
                    if (charts.isEmpty()) charts = regionalHits.take(12)
                    if (mixes.isEmpty()) mixes = (regionalTrending + regionalHits).distinctBy { it.id }.take(12)
                    if (trending.isEmpty()) {
                        trending =
                            regionalTrending.filterNot { s -> charts.any { it.id == s.id } }.ifEmpty { regionalTrending }.take(14)
                    }
                }

                if (mixes.isEmpty() && charts.isEmpty() && trending.isEmpty() && libraryPlaylists.isEmpty() && newReleases.isEmpty()) {
                    null
                } else {
                    MusicFeedContent(
                        songMixes = mixes,
                        libraryPlaylists = libraryPlaylists,
                        trendingSongs = trending,
                        newReleases = newReleases,
                        charts = charts,
                        moods = defaultMoodCategories(),
                        regionCode = regionCode,
                        regionDisplayName = regionName,
                    )
                }
            }
        }

    private fun searchMusicSongs(query: String, limit: Int): List<FeedMusicItem> {
        val payload =
            JSONObject().apply {
                put("context", buildClientContext(REMIX_CLIENT_NAME, REMIX_CLIENT_VERSION))
                put("query", query)
                put("params", "EgWKAQIIAWoMEAMQBBAJEAoQBRAV")
            }
        val root =
            postInnerTube(
                host = "music.youtube.com",
                endpoint = "search",
                payload = payload,
                clientNameHeader = REMIX_CLIENT_ID,
                clientVersion = REMIX_CLIENT_VERSION,
                userAgent = WEB_UA,
                includeAuth = false,
            )
        val musicSongs = root?.let { parseMusicSongsFromJson(it, limit) }.orEmpty()
        if (musicSongs.isNotEmpty()) return musicSongs

        // Fallback to standard YouTube InnerTube search mapped to FeedMusicItem
        val webRoot =
            postInnerTube(
                host = "www.youtube.com",
                endpoint = "search",
                payload = JSONObject().apply {
                    put("context", buildClientContext(WEB_CLIENT_NAME, WEB_CLIENT_VERSION))
                    put("query", query)
                },
                clientNameHeader = WEB_CLIENT_ID,
                clientVersion = WEB_CLIENT_VERSION,
                userAgent = WEB_UA,
                includeAuth = false,
            )
        return webRoot?.let { parseVideoItemsFromJson(it, limit) }.orEmpty().map { v ->
            val meta =
                listOfNotNull(
                        v.channelName.takeIf { it.isNotBlank() },
                        v.viewCount?.let { "${formatCompactCount(it)} plays" },
                    )
                    .joinToString(" • ")
            FeedMusicItem(
                id = v.id,
                title = v.title,
                artistName = v.channelName,
                playCountText = meta,
                artworkUrl = v.thumbnailUrl,
                url = v.url,
                durationText = v.durationText,
            )
        }
    }

    suspend fun subscriptions(): SubscriptionFeedContent? =
        withContext(Dispatchers.IO) {
            coroutineScope {
                val feedDeferred = async {
                    postInnerTube(
                        host = "www.youtube.com",
                        endpoint = "browse",
                        payload = JSONObject().apply {
                            put("context", buildClientContext(WEB_CLIENT_NAME, WEB_CLIENT_VERSION))
                            put("browseId", "FEsubscriptions")
                        },
                        clientNameHeader = WEB_CLIENT_ID,
                        clientVersion = WEB_CLIENT_VERSION,
                        userAgent = WEB_UA,
                        includeAuth = true,
                    )
                }
                val channelsDeferred = async {
                    postInnerTube(
                        host = "www.youtube.com",
                        endpoint = "browse",
                        payload = JSONObject().apply {
                            put("context", buildClientContext(WEB_CLIENT_NAME, WEB_CLIENT_VERSION))
                            put("browseId", "FEchannels")
                        },
                        clientNameHeader = WEB_CLIENT_ID,
                        clientVersion = WEB_CLIENT_VERSION,
                        userAgent = WEB_UA,
                        includeAuth = true,
                    )
                }

                val feedJson =
                    feedDeferred.await()
                        ?: fetchInitialDataFromHtml(
                            "https://www.youtube.com/feed/subscriptions",
                            includeAuth = true,
                        )
                        ?: return@coroutineScope null
                val channelsJson =
                    channelsDeferred.await()
                        ?: fetchInitialDataFromHtml(
                            "https://www.youtube.com/feed/channels",
                            includeAuth = true,
                        )

                val rawVideos = parseVideoItemsFromJson(feedJson, 30)
                val explicitChannels =
                    channelsJson?.let { parseSubscribedChannels(it) }.orEmpty()

                val videoAvatarById =
                    rawVideos
                        .filter { !it.channelId.isNullOrBlank() && !it.channelAvatarUrl.isNullOrBlank() }
                        .associate { it.channelId!! to it.channelAvatarUrl!! }
                val videoAvatarByName =
                    rawVideos
                        .filter { it.channelName.isNotBlank() && !it.channelAvatarUrl.isNullOrBlank() }
                        .associate { it.channelName.lowercase(Locale.US) to it.channelAvatarUrl!! }

                val channels =
                    if (explicitChannels.isNotEmpty()) {
                        explicitChannels.map { ch ->
                            val resolved =
                                ch.avatarUrl
                                    ?: videoAvatarById[ch.id]
                                    ?: videoAvatarByName[ch.name.lowercase(Locale.US)]
                            if (resolved != null && resolved != ch.avatarUrl) ch.copy(avatarUrl = resolved) else ch
                        }
                    } else {
                        rawVideos
                            .mapNotNull { v ->
                                val name = v.channelName.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                                SubscribedChannel(
                                    id = v.channelId ?: name,
                                    name = name,
                                    avatarUrl = v.channelAvatarUrl ?: videoAvatarByName[name.lowercase(Locale.US)],
                                )
                            }
                            .distinctBy { it.name.lowercase(Locale.US) }
                    }

                val channelAvatarById =
                    channels.filter { !it.avatarUrl.isNullOrBlank() }.associate { it.id to it.avatarUrl!! }
                val channelAvatarByName =
                    channels.filter { !it.avatarUrl.isNullOrBlank() }.associate { it.name.lowercase(Locale.US) to it.avatarUrl!! }

                val enrichedVideos =
                    rawVideos.map { v ->
                        val resolvedAvatar =
                            v.channelAvatarUrl
                                ?: v.channelId?.let { channelAvatarById[it] }
                                ?: channelAvatarByName[v.channelName.lowercase(Locale.US)]
                        if (resolvedAvatar != null) v.copy(channelAvatarUrl = resolvedAvatar) else v
                    }

                if (enrichedVideos.isEmpty() && channels.isEmpty()) return@coroutineScope null
                SubscriptionFeedContent(
                    channels = channels,
                    videos = enrichedVideos,
                    requiresSignIn = false,
                )
            }
        }

    suspend fun youtubeHistory(limit: Int = 40): List<FeedVideoItem>? =
        withContext(Dispatchers.IO) {
            postInnerTube(
                host = "www.youtube.com",
                endpoint = "browse",
                payload = JSONObject().apply {
                    put("context", buildClientContext(WEB_CLIENT_NAME, WEB_CLIENT_VERSION))
                    put("browseId", "FEhistory")
                },
                clientNameHeader = WEB_CLIENT_ID,
                clientVersion = WEB_CLIENT_VERSION,
                userAgent = WEB_UA,
                includeAuth = true,
            )?.let { parseVideoItemsFromJson(it, limit) }?.takeIf { it.isNotEmpty() }
        }

    suspend fun youtubeWatchLater(limit: Int = 40): List<FeedVideoItem>? =
        withContext(Dispatchers.IO) {
            postInnerTube(
                host = "www.youtube.com",
                endpoint = "browse",
                payload = JSONObject().apply {
                    put("context", buildClientContext(WEB_CLIENT_NAME, WEB_CLIENT_VERSION))
                    put("browseId", "VLWL")
                },
                clientNameHeader = WEB_CLIENT_ID,
                clientVersion = WEB_CLIENT_VERSION,
                userAgent = WEB_UA,
                includeAuth = true,
            )?.let { parseVideoItemsFromJson(it, limit) }?.takeIf { it.isNotEmpty() }
        }

    suspend fun youtubePlaylists(limit: Int = 40): List<FeedPlaylistItem>? =
        withContext(Dispatchers.IO) {
            val root =
                postInnerTube(
                    host = "www.youtube.com",
                    endpoint = "browse",
                    payload = JSONObject().apply {
                        put("context", buildClientContext(WEB_CLIENT_NAME, WEB_CLIENT_VERSION))
                        put("browseId", "FEplaylist_aggregation")
                    },
                    clientNameHeader = WEB_CLIENT_ID,
                    clientVersion = WEB_CLIENT_VERSION,
                    userAgent = WEB_UA,
                    includeAuth = true,
                )
            root?.let { parseFeedPlaylistsFromJson(it, limit) }?.takeIf { it.isNotEmpty() }
        }

    internal fun parseVideoItemsFromJson(root: JSONObject, limit: Int): List<FeedVideoItem> {
        val out = ArrayList<FeedVideoItem>(limit.coerceAtMost(64))
        val seenIds = HashSet<String>(limit.coerceAtMost(64))
        collectVideosRecursively(root, out, seenIds, limit)
        return out
    }

    private fun collectVideosRecursively(
        node: Any?,
        out: MutableList<FeedVideoItem>,
        seenIds: MutableSet<String>,
        limit: Int,
    ) {
        if (out.size >= limit) return
        when (node) {
            is JSONObject -> {
                val renderer =
                    node.optJSONObject("videoRenderer")
                        ?: node.optJSONObject("compactVideoRenderer")
                        ?: node.optJSONObject("gridVideoRenderer")
                        ?: node.optJSONObject("playlistVideoRenderer")
                if (renderer != null) {
                    val videoId = renderer.optString("videoId").trim()
                    if (videoId.length == 11 && seenIds.add(videoId)) {
                        val title = extractText(renderer.optJSONObject("title")).orEmpty()
                        if (title.isNotBlank()) {
                            val channel =
                                extractText(renderer.optJSONObject("ownerText"))
                                    ?: extractText(renderer.optJSONObject("longBylineText"))
                                    ?: extractText(renderer.optJSONObject("shortBylineText"))
                                    ?: ""
                            val channelId = extractChannelBrowseId(renderer)
                            val channelAvatar = extractChannelAvatarUrl(renderer)
                            val durText =
                                extractText(renderer.optJSONObject("lengthText"))
                                    ?: extractOverlayTime(renderer.optJSONArray("thumbnailOverlays"))
                                    ?: ""
                            val durSec =
                                renderer.optString("lengthSeconds").toIntOrNull()
                                    ?: parseClockDurationSeconds(durText)
                            val viewsText =
                                extractText(renderer.optJSONObject("viewCountText"))
                                    ?: extractText(renderer.optJSONObject("shortViewCountText"))
                            val thumb =
                                extractLastThumbnail(renderer.optJSONObject("thumbnail"))
                                    ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
                            val isShortVideo =
                                renderer.optJSONObject("navigationEndpoint")
                                    ?.optJSONObject("commandMetadata")
                                    ?.optJSONObject("webCommandMetadata")
                                    ?.optString("url")
                                    ?.contains("/shorts/", ignoreCase = true) == true ||
                                    renderer.optJSONObject("navigationEndpoint")
                                        ?.optJSONObject("reelWatchEndpoint") != null
                            out +=
                                FeedVideoItem(
                                    id = videoId,
                                    title = title,
                                    channelName = channel,
                                    durationSeconds = durSec,
                                    durationText = if (durSec > 0) durSec.toDurationText() else durText,
                                    thumbnailUrl = thumb,
                                    url =
                                        if (isShortVideo) "https://www.youtube.com/shorts/$videoId"
                                        else "https://www.youtube.com/watch?v=$videoId",
                                    viewCount = parseViewCount(viewsText),
                                    channelAvatarUrl = channelAvatar,
                                    channelId = channelId,
                                    isShort = isShortVideo,
                                )
                        }
                    }
                    return
                }

                val reel = node.optJSONObject("reelItemRenderer")
                if (reel != null) {
                    val videoId = reel.optString("videoId").trim()
                    if (videoId.length == 11 && seenIds.add(videoId)) {
                        val title =
                            extractText(reel.optJSONObject("headline"))
                                ?: extractText(reel.optJSONObject("title"))
                                ?: ""
                        if (title.isNotBlank()) {
                            val viewsText =
                                extractText(reel.optJSONObject("viewCountText"))
                                    ?: extractText(reel.optJSONObject("accessibility")?.optJSONObject("accessibilityData"))
                            val thumb =
                                extractLastThumbnail(reel.optJSONObject("thumbnail"))
                                    ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
                            out +=
                                FeedVideoItem(
                                    id = videoId,
                                    title = title,
                                    channelName = "",
                                    durationSeconds = 0,
                                    durationText = "",
                                    thumbnailUrl = thumb,
                                    url = "https://www.youtube.com/shorts/$videoId",
                                    viewCount = parseViewCount(viewsText),
                                    isShort = true,
                                )
                        }
                    }
                    return
                }

                val shortsLockup = node.optJSONObject("shortsLockupViewModel")
                if (shortsLockup != null) {
                    val entityId = shortsLockup.optString("entityId").trim()
                    val onTapReelId =
                        shortsLockup.optJSONObject("onTap")
                            ?.optJSONObject("innertubeCommand")
                            ?.optJSONObject("reelWatchEndpoint")
                            ?.optString("videoId")
                            ?.trim()
                            .orEmpty()
                    val videoId =
                        when {
                            onTapReelId.length == 11 -> onTapReelId
                            entityId.startsWith("shorts-shelf-item-") ->
                                entityId.removePrefix("shorts-shelf-item-").take(11)
                            entityId.length == 11 -> entityId
                            else -> ""
                        }
                    if (videoId.length == 11 && seenIds.add(videoId)) {
                        val overlayMeta = shortsLockup.optJSONObject("overlayMetadata")
                        val title =
                            overlayMeta?.optJSONObject("primaryText")?.optString("content")?.trim()
                                ?: shortsLockup.optString("accessibilityText").substringBefore(',').trim()
                        if (title.isNotBlank()) {
                            val viewsText =
                                overlayMeta?.optJSONObject("secondaryText")?.optString("content")?.trim()
                            val thumb =
                                extractSourcesThumbnail(
                                    shortsLockup.optJSONObject("thumbnail")
                                        ?.optJSONObject("thumbnailViewModel")
                                        ?.optJSONObject("image")
                                ) ?: extractSourcesThumbnail(shortsLockup.optJSONObject("thumbnail"))
                                    ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
                            out +=
                                FeedVideoItem(
                                    id = videoId,
                                    title = title,
                                    channelName = "",
                                    durationSeconds = 0,
                                    durationText = "",
                                    thumbnailUrl = thumb,
                                    url = "https://www.youtube.com/shorts/$videoId",
                                    viewCount = parseViewCount(viewsText),
                                    isShort = true,
                                )
                        }
                    }
                    return
                }

                val lockup = node.optJSONObject("lockupViewModel")
                if (lockup != null) {
                    val contentType = lockup.optString("contentType")
                    val contentId = lockup.optString("contentId").trim()
                    if (
                        contentId.length == 11 &&
                            (contentType.isBlank() ||
                                contentType.contains("VIDEO", ignoreCase = true) ||
                                contentType.contains("SHORT", ignoreCase = true)) &&
                            seenIds.add(contentId)
                    ) {
                        val metaVm = lockup.optJSONObject("metadata")?.optJSONObject("lockupMetadataViewModel")
                        val title = metaVm?.optJSONObject("title")?.optString("content")?.trim().orEmpty()
                        if (title.isNotBlank()) {
                            val rows =
                                metaVm?.optJSONObject("metadata")
                                    ?.optJSONObject("contentMetadataViewModel")
                                    ?.optJSONArray("metadataRows")
                            val channel =
                                rows?.optJSONObject(0)
                                    ?.optJSONArray("metadataParts")
                                    ?.optJSONObject(0)
                                    ?.optJSONObject("text")
                                    ?.optString("content")
                                    ?.trim()
                                    .orEmpty()
                            var viewsText: String? = null
                            if (rows != null) {
                                for (r in 1 until rows.length()) {
                                    val parts = rows.optJSONObject(r)?.optJSONArray("metadataParts") ?: continue
                                    for (p in 0 until parts.length()) {
                                        val txt = parts.optJSONObject(p)?.optJSONObject("text")?.optString("content").orEmpty()
                                        if (txt.contains("view", ignoreCase = true)) {
                                            viewsText = txt
                                            break
                                        }
                                    }
                                }
                            }
                            val lockupAvatarVm =
                                metaVm?.optJSONObject("image")?.optJSONObject("decoratedAvatarViewModel")
                            val channelAvatar =
                                extractSourcesThumbnail(
                                    lockupAvatarVm?.optJSONObject("avatar")
                                        ?.optJSONObject("avatarViewModel")
                                        ?.optJSONObject("image")
                                        ?: metaVm?.optJSONObject("image")
                                            ?.optJSONObject("avatarViewModel")
                                            ?.optJSONObject("image")
                                )
                            val channelId =
                                lockupAvatarVm?.optJSONObject("rendererContext")
                                    ?.optJSONObject("commandContext")
                                    ?.optJSONObject("onTap")
                                    ?.optJSONObject("innertubeCommand")
                                    ?.optJSONObject("browseEndpoint")
                                    ?.optString("browseId")
                                    ?.trim()
                                    ?.takeIf { it.isNotEmpty() }
                            val thumbVm = lockup.optJSONObject("contentImage")?.optJSONObject("thumbnailViewModel")
                            val thumb =
                                extractSourcesThumbnail(thumbVm?.optJSONObject("image"))
                                    ?: "https://i.ytimg.com/vi/$contentId/hqdefault.jpg"
                            val durText = extractLockupOverlayDuration(thumbVm?.optJSONArray("overlays")).orEmpty()
                            val durSec = parseClockDurationSeconds(durText)
                            val isShortLockup = contentType.contains("SHORT", ignoreCase = true)
                            out +=
                                FeedVideoItem(
                                    id = contentId,
                                    title = title,
                                    channelName = channel,
                                    durationSeconds = durSec,
                                    durationText = if (durSec > 0) durSec.toDurationText() else durText,
                                    thumbnailUrl = thumb,
                                    url =
                                        if (isShortLockup) "https://www.youtube.com/shorts/$contentId"
                                        else "https://www.youtube.com/watch?v=$contentId",
                                    viewCount = parseViewCount(viewsText),
                                    channelAvatarUrl = channelAvatar,
                                    channelId = channelId,
                                    isShort = isShortLockup,
                                )
                        }
                    }
                    return
                }

                val keys = node.keys()
                while (keys.hasNext() && out.size < limit) {
                    val key = keys.next()
                    if (key == "adSlotRenderer" || key == "promotedSparklesWebRenderer") continue
                    collectVideosRecursively(node.opt(key), out, seenIds, limit)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    if (out.size >= limit) break
                    collectVideosRecursively(node.opt(i), out, seenIds, limit)
                }
            }
        }
    }

    private fun extractChannelAvatarUrl(renderer: JSONObject): String? {
        val supportedThumb =
            renderer.optJSONObject("channelThumbnailSupportedRenderers")
                ?.optJSONObject("channelThumbnailWithLinkRenderer")
                ?.optJSONObject("thumbnail")
                ?: renderer.optJSONObject("channelThumbnail")
        return extractLastThumbnail(supportedThumb)
    }

    private fun extractChannelBrowseId(renderer: JSONObject): String? {
        val linkBrowse =
            renderer.optJSONObject("channelThumbnailSupportedRenderers")
                ?.optJSONObject("channelThumbnailWithLinkRenderer")
                ?.optJSONObject("navigationEndpoint")
                ?.optJSONObject("browseEndpoint")
                ?.optString("browseId")
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
        if (linkBrowse != null) return linkBrowse

        listOf("ownerText", "longBylineText", "shortBylineText").forEach { key ->
            val runs = renderer.optJSONObject(key)?.optJSONArray("runs") ?: return@forEach
            val browseId =
                runs.optJSONObject(0)
                    ?.optJSONObject("navigationEndpoint")
                    ?.optJSONObject("browseEndpoint")
                    ?.optString("browseId")
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
            if (browseId != null) return browseId
        }
        return null
    }

    internal fun parseMusicSongsFromJson(root: JSONObject, limit: Int): List<FeedMusicItem> {
        val out = ArrayList<FeedMusicItem>(limit.coerceAtMost(32))
        val seenIds = HashSet<String>(limit.coerceAtMost(32))
        collectMusicSongsRecursively(root, out, seenIds, limit)
        return out
    }

    private fun collectMusicSongsRecursively(
        node: Any?,
        out: MutableList<FeedMusicItem>,
        seenIds: MutableSet<String>,
        limit: Int,
    ) {
        if (out.size >= limit) return
        when (node) {
            is JSONObject -> {
                val item = node.optJSONObject("musicResponsiveListItemRenderer")
                if (item != null) {
                    val videoId =
                        item.optJSONObject("playlistItemData")?.optString("videoId")?.trim()
                            ?: item.optJSONObject("overlay")
                                ?.optJSONObject("musicItemThumbnailOverlayRenderer")
                                ?.optJSONObject("content")
                                ?.optJSONObject("musicPlayButtonRenderer")
                                ?.optJSONObject("playNavigationEndpoint")
                                ?.optJSONObject("watchEndpoint")
                                ?.optString("videoId")
                                ?.trim()
                            ?: ""
                    if (videoId.length == 11 && seenIds.add(videoId)) {
                        val flexCols = item.optJSONArray("flexColumns")
                        val title =
                            extractText(
                                flexCols?.optJSONObject(0)
                                    ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                                    ?.optJSONObject("text")
                            ).orEmpty()
                        if (title.isNotBlank()) {
                            val subText =
                                extractText(
                                    flexCols?.optJSONObject(1)
                                        ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                                        ?.optJSONObject("text")
                                ).orEmpty()
                            val artist = subText.substringBefore(" • ").trim()
                            val durText =
                                extractText(
                                    item.optJSONArray("fixedColumns")
                                        ?.optJSONObject(0)
                                        ?.optJSONObject("musicResponsiveListItemFixedColumnRenderer")
                                        ?.optJSONObject("text")
                                ).orEmpty()
                            val durSec = parseClockDurationSeconds(durText)
                            val thumb =
                                extractLastThumbnail(
                                    item.optJSONObject("thumbnail")
                                        ?.optJSONObject("musicThumbnailRenderer")
                                        ?.optJSONObject("thumbnail")
                                ) ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
                            out +=
                                FeedMusicItem(
                                    id = videoId,
                                    title = title,
                                    artistName = artist,
                                    playCountText = subText.ifBlank { artist },
                                    artworkUrl = thumb,
                                    url = "https://music.youtube.com/watch?v=$videoId",
                                    durationText = if (durSec > 0) durSec.toDurationText() else durText,
                                )
                        }
                    }
                    return
                }

                val twoRow = node.optJSONObject("musicTwoRowItemRenderer")
                if (twoRow != null) {
                    val watchVid =
                        twoRow.optJSONObject("navigationEndpoint")
                            ?.optJSONObject("watchEndpoint")
                            ?.optString("videoId")
                            ?.trim()
                            .orEmpty()
                    if (watchVid.length == 11 && seenIds.add(watchVid)) {
                        val title = extractText(twoRow.optJSONObject("title")).orEmpty()
                        if (title.isNotBlank()) {
                            val sub = extractText(twoRow.optJSONObject("subtitle")).orEmpty()
                            val artist = sub.substringBefore(" • ").trim()
                            val thumb =
                                extractLastThumbnail(
                                    twoRow.optJSONObject("thumbnailRenderer")
                                        ?.optJSONObject("musicThumbnailRenderer")
                                        ?.optJSONObject("thumbnail")
                                ) ?: "https://i.ytimg.com/vi/$watchVid/hqdefault.jpg"
                            out +=
                                FeedMusicItem(
                                    id = watchVid,
                                    title = title,
                                    artistName = artist,
                                    playCountText = sub.ifBlank { artist },
                                    artworkUrl = thumb,
                                    url = "https://music.youtube.com/watch?v=$watchVid",
                                    durationText = "",
                                )
                        }
                    }
                }

                val keys = node.keys()
                while (keys.hasNext() && out.size < limit) {
                    collectMusicSongsRecursively(node.opt(keys.next()), out, seenIds, limit)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    if (out.size >= limit) break
                    collectMusicSongsRecursively(node.opt(i), out, seenIds, limit)
                }
            }
        }
    }

    private fun parseMusicPlaylistCollages(root: JSONObject, limit: Int): List<LibraryPlaylistCollage> {
        val out = ArrayList<LibraryPlaylistCollage>()
        val seenIds = HashSet<String>()
        collectMusicPlaylistsRecursively(root, out, seenIds, limit)
        return out
    }

    private fun collectMusicPlaylistsRecursively(
        node: Any?,
        out: MutableList<LibraryPlaylistCollage>,
        seenIds: MutableSet<String>,
        limit: Int,
    ) {
        if (out.size >= limit) return
        when (node) {
            is JSONObject -> {
                val twoRow = node.optJSONObject("musicTwoRowItemRenderer")
                if (twoRow != null) {
                    val browseId =
                        twoRow.optJSONObject("navigationEndpoint")
                            ?.optJSONObject("browseEndpoint")
                            ?.optString("browseId")
                            ?.trim()
                            .orEmpty()
                    if (browseId.startsWith("VL") || browseId.startsWith("PL") || browseId.startsWith("MPRE")) {
                        val listId = browseId.removePrefix("VL")
                        if (listId != "LM" && seenIds.add(listId)) {
                            val title = extractText(twoRow.optJSONObject("title")).orEmpty()
                            if (title.isNotBlank()) {
                                val thumb =
                                    extractLastThumbnail(
                                        twoRow.optJSONObject("thumbnailRenderer")
                                            ?.optJSONObject("musicThumbnailRenderer")
                                            ?.optJSONObject("thumbnail")
                                    )
                                out +=
                                    LibraryPlaylistCollage(
                                        id = listId,
                                        title = title,
                                        url = "https://music.youtube.com/playlist?list=$listId",
                                        thumbnailUrls = listOfNotNull(thumb),
                                    )
                            }
                        }
                    }
                }

                val keys = node.keys()
                while (keys.hasNext() && out.size < limit) {
                    collectMusicPlaylistsRecursively(node.opt(keys.next()), out, seenIds, limit)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    if (out.size >= limit) break
                    collectMusicPlaylistsRecursively(node.opt(i), out, seenIds, limit)
                }
            }
        }
    }

    private fun parseSubscribedChannels(root: JSONObject): List<SubscribedChannel> {
        val out = ArrayList<SubscribedChannel>()
        val seenIds = HashSet<String>()
        collectChannelsRecursively(root, out, seenIds)
        return out
    }

    private fun collectChannelsRecursively(
        node: Any?,
        out: MutableList<SubscribedChannel>,
        seenIds: MutableSet<String>,
    ) {
        if (out.size >= 50) return
        when (node) {
            is JSONObject -> {
                val renderer =
                    node.optJSONObject("channelRenderer") ?: node.optJSONObject("gridChannelRenderer")
                if (renderer != null) {
                    val id = renderer.optString("channelId").trim()
                    val name = extractText(renderer.optJSONObject("title")).orEmpty()
                    if (id.isNotBlank() && name.isNotBlank() && seenIds.add(name.lowercase(Locale.US))) {
                        val avatar = extractLastThumbnail(renderer.optJSONObject("thumbnail"))
                        out += SubscribedChannel(id = id, name = name, avatarUrl = avatar)
                    }
                    return
                }
                val keys = node.keys()
                while (keys.hasNext() && out.size < 50) {
                    collectChannelsRecursively(node.opt(keys.next()), out, seenIds)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    if (out.size >= 50) break
                    collectChannelsRecursively(node.opt(i), out, seenIds)
                }
            }
        }
    }

    private fun parseFeedPlaylistsFromJson(root: JSONObject, limit: Int): List<FeedPlaylistItem> {
        val out = ArrayList<FeedPlaylistItem>()
        val seenIds = HashSet<String>()
        collectFeedPlaylistsRecursively(root, out, seenIds, limit)
        return out
    }

    private fun collectFeedPlaylistsRecursively(
        node: Any?,
        out: MutableList<FeedPlaylistItem>,
        seenIds: MutableSet<String>,
        limit: Int,
    ) {
        if (out.size >= limit) return
        when (node) {
            is JSONObject -> {
                val renderer =
                    node.optJSONObject("playlistRenderer") ?: node.optJSONObject("gridPlaylistRenderer")
                if (renderer != null) {
                    val pid = renderer.optString("playlistId").trim()
                    val title = extractText(renderer.optJSONObject("title")).orEmpty()
                    if (pid.isNotBlank() && title.isNotBlank() && seenIds.add(pid)) {
                        val owner =
                            extractText(renderer.optJSONObject("shortBylineText"))
                                ?: extractText(renderer.optJSONObject("longBylineText"))
                                ?: extractText(renderer.optJSONObject("videoCountText"))
                                ?: ""
                        val thumb =
                            extractLastThumbnail(
                                renderer.optJSONArray("thumbnails")?.optJSONObject(0)
                                    ?: renderer.optJSONObject("thumbnail")
                            )
                        out +=
                            FeedPlaylistItem(
                                id = pid,
                                title = title,
                                subtitle = owner,
                                thumbnailUrl = thumb,
                                url = "https://www.youtube.com/playlist?list=$pid",
                            )
                    }
                    return
                }

                val lockup = node.optJSONObject("lockupViewModel")
                if (lockup != null) {
                    val contentType = lockup.optString("contentType")
                    val contentId = lockup.optString("contentId").trim()
                    if (contentId.isNotBlank() && contentType.contains("PLAYLIST", ignoreCase = true) && seenIds.add(contentId)) {
                        val metaVm = lockup.optJSONObject("metadata")?.optJSONObject("lockupMetadataViewModel")
                        val title = metaVm?.optJSONObject("title")?.optString("content")?.trim().orEmpty()
                        if (title.isNotBlank()) {
                            val sub =
                                metaVm?.optJSONObject("metadata")
                                    ?.optJSONObject("contentMetadataViewModel")
                                    ?.optJSONArray("metadataRows")
                                    ?.optJSONObject(0)
                                    ?.optJSONArray("metadataParts")
                                    ?.optJSONObject(0)
                                    ?.optJSONObject("text")
                                    ?.optString("content")
                                    .orEmpty()
                            val thumb =
                                extractSourcesThumbnail(
                                    lockup.optJSONObject("contentImage")
                                        ?.optJSONObject("collectionThumbnailViewModel")
                                        ?.optJSONObject("primaryThumbnail")
                                        ?.optJSONObject("thumbnailViewModel")
                                        ?.optJSONObject("image")
                                )
                            out +=
                                FeedPlaylistItem(
                                    id = contentId,
                                    title = title,
                                    subtitle = sub,
                                    thumbnailUrl = thumb,
                                    url = "https://www.youtube.com/playlist?list=$contentId",
                                )
                        }
                    }
                }

                val keys = node.keys()
                while (keys.hasNext() && out.size < limit) {
                    collectFeedPlaylistsRecursively(node.opt(keys.next()), out, seenIds, limit)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    if (out.size >= limit) break
                    collectFeedPlaylistsRecursively(node.opt(i), out, seenIds, limit)
                }
            }
        }
    }

    private fun extractText(obj: JSONObject?): String? {
        if (obj == null) return null
        obj.optString("simpleText").takeIf { it.isNotBlank() }?.let { return it.trim() }
        val runs = obj.optJSONArray("runs") ?: return null
        return buildString {
            for (i in 0 until runs.length()) {
                append(runs.optJSONObject(i)?.optString("text").orEmpty())
            }
        }.trim().takeIf { it.isNotBlank() }
    }

    private fun extractOverlayTime(overlays: JSONArray?): String? {
        if (overlays == null) return null
        for (i in 0 until overlays.length()) {
            val status = overlays.optJSONObject(i)?.optJSONObject("thumbnailOverlayTimeStatusRenderer")
                ?: continue
            extractText(status.optJSONObject("text"))?.let { return it }
        }
        return null
    }

    private fun extractLockupOverlayDuration(overlays: JSONArray?): String? {
        if (overlays == null) return null
        for (i in 0 until overlays.length()) {
            val badges =
                overlays.optJSONObject(i)
                    ?.optJSONObject("thumbnailOverlayBadgeViewModel")
                    ?.optJSONArray("thumbnailBadges")
                    ?: continue
            for (j in 0 until badges.length()) {
                val txt =
                    badges.optJSONObject(j)
                        ?.optJSONObject("thumbnailBadgeViewModel")
                        ?.optString("text")
                        ?.trim()
                if (!txt.isNullOrBlank() && txt.contains(':')) return txt
            }
        }
        return null
    }

    private fun extractLastThumbnail(thumbObj: JSONObject?): String? {
        val arr = thumbObj?.optJSONArray("thumbnails") ?: return null
        if (arr.length() == 0) return null
        val raw = arr.optJSONObject(arr.length() - 1)?.optString("url")?.trim().orEmpty()
        if (raw.isBlank()) return null
        return if (raw.startsWith("//")) "https:$raw" else raw.toHttpsUrl()
    }

    private fun extractSourcesThumbnail(imageObj: JSONObject?): String? {
        val arr = imageObj?.optJSONArray("sources") ?: return null
        if (arr.length() == 0) return null
        val raw = arr.optJSONObject(arr.length() - 1)?.optString("url")?.trim().orEmpty()
        if (raw.isBlank()) return null
        return if (raw.startsWith("//")) "https:$raw" else raw.toHttpsUrl()
    }

    internal fun parseClockDurationSeconds(text: String?): Int {
        val clean = text?.trim()?.takeIf { it.isNotEmpty() } ?: return 0
        val parts = clean.split(':').mapNotNull { it.trim().toIntOrNull() }
        if (parts.isEmpty()) return 0
        return when (parts.size) {
            3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
            2 -> parts[0] * 60 + parts[1]
            1 -> parts[0]
            else -> 0
        }
    }

    internal fun parseViewCount(text: String?): Long? {
        val clean = text?.trim()?.lowercase(Locale.US) ?: return null
        if (clean.isBlank()) return null
        val match = Regex("""([0-9]+(?:[.,][0-9]+)?)\s*([kmb])?""").find(clean) ?: return null
        val rawNum = match.groupValues[1].replace(",", "")
        val base = rawNum.toDoubleOrNull() ?: return null
        val mult =
            when (match.groupValues[2]) {
                "k" -> 1_000.0
                "m" -> 1_000_000.0
                "b" -> 1_000_000_000.0
                else -> 1.0
            }
        return (base * mult).toLong()
    }

    private fun formatCompactCount(count: Long): String =
        when {
            count >= 1_000_000_000L -> {
                val value = count / 1_000_000_000.0
                if (value >= 10.0) "${value.roundToInt()}B" else "${"%.1f".format(value).removeSuffix(".0")}B"
            }
            count >= 1_000_000L -> {
                val value = count / 1_000_000.0
                if (value >= 10.0) "${value.roundToInt()}M" else "${"%.1f".format(value).removeSuffix(".0")}M"
            }
            count >= 1_000L -> {
                val value = count / 1_000.0
                if (value >= 10.0) "${value.roundToInt()}K" else "${"%.1f".format(value).removeSuffix(".0")}K"
            }
            else -> count.toString()
        }
}
