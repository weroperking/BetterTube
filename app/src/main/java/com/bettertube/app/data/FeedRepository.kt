package com.bettertube.app.data

import com.bettertube.app.App
import com.bettertube.app.R
import com.bettertube.app.util.AccountAuthManager
import com.bettertube.app.util.DownloadUtil
import com.bettertube.app.util.FastMediaExtractor
import com.bettertube.app.util.FileUtil.getCookiesFile
import com.bettertube.app.util.PlaylistEntry
import com.bettertube.app.util.PreferenceUtil
import com.bettertube.app.util.RegionCatalog
import com.bettertube.app.util.toDurationText
import com.bettertube.app.util.toHttpsUrl
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import okhttp3.Request
import org.json.JSONArray

@Serializable
data class FeedVideoItem(
    val id: String,
    val title: String,
    val channelName: String,
    val durationSeconds: Int,
    val durationText: String,
    val thumbnailUrl: String?,
    val url: String,
    val viewCount: Long?,
    val channelAvatarUrl: String? = null,
    val channelId: String? = null,
    val isShort: Boolean = false,
)

@Serializable
data class FeedMusicItem(
    val id: String,
    val title: String,
    val artistName: String,
    val playCountText: String,
    val artworkUrl: String?,
    val url: String,
    val durationText: String,
)

@Serializable
data class LibraryPlaylistCollage(
    val id: String,
    val title: String,
    val url: String,
    val thumbnailUrls: List<String>,
)

@Serializable
data class MusicMoodCategory(
    val id: String,
    val title: String,
    val query: String,
)

@Serializable
data class MusicSearchResult(
    val query: String,
    val songs: List<FeedMusicItem> = emptyList(),
    val albumsAndPlaylists: List<LibraryPlaylistCollage> = emptyList(),
)

@Serializable
data class MusicFeedContent(
    val songMixes: List<FeedMusicItem> = emptyList(),
    val libraryPlaylists: List<LibraryPlaylistCollage> = emptyList(),
    val trendingSongs: List<FeedMusicItem> = emptyList(),
    val newReleases: List<LibraryPlaylistCollage> = emptyList(),
    val charts: List<FeedMusicItem> = emptyList(),
    val moods: List<MusicMoodCategory> = emptyList(),
    val regionCode: String = "US",
    val regionDisplayName: String = "United States",
)

@Serializable
data class SubscribedChannel(
    val id: String,
    val name: String,
    val avatarUrl: String?,
)

@Serializable
data class SubscriptionFeedContent(
    val channels: List<SubscribedChannel>,
    val videos: List<FeedVideoItem>,
    val requiresSignIn: Boolean,
)

@Serializable
data class FeedPlaylistItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val thumbnailUrl: String?,
    val url: String,
)

interface FeedRepository {
    suspend fun searchVideos(query: String): Result<List<FeedVideoItem>>

    suspend fun searchSuggestions(query: String): Result<List<String>> = Result.success(emptyList())

    suspend fun searchMusic(query: String): Result<MusicSearchResult> =
        Result.success(MusicSearchResult(query = query))

    suspend fun youtubeFeed(): Result<List<FeedVideoItem>>

    suspend fun musicFeed(): Result<MusicFeedContent>

    suspend fun subscriptions(): Result<SubscriptionFeedContent>

    suspend fun youtubeHistory(): Result<List<FeedVideoItem>>

    suspend fun youtubeWatchLater(): Result<List<FeedVideoItem>>

    suspend fun youtubePlaylists(): Result<List<FeedPlaylistItem>>

    suspend fun hotSearches(): Result<List<String>>
}

class YtDlpFeedRepository : FeedRepository {

    companion object {
        private const val YT_DLP_FEED_FALLBACK_TIMEOUT_MS = 12_000L
        internal const val YOUTUBE_CACHE_PREFIX = "yt_feed_v2_"
        internal const val MUSIC_CACHE_PREFIX = "music_feed_v2_"
        internal const val SUB_CACHE_PREFIX = "sub_feed_v2_"
    }

    private fun currentScopeKey(): String {
        val state = AccountAuthManager.accountState.value
        val region = PreferenceUtil.resolveEffectiveRegionCode()
        return FeedCacheStore.authScopeKey(state.isSignedIn, state.restrictedModeEnabled, region)
    }

    override suspend fun hotSearches(): Result<List<String>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val lang = Locale.getDefault().language.ifBlank { "en" }
                val gl = PreferenceUtil.resolveEffectiveRegionCode()
                val url =
                    "https://suggestqueries.google.com/complete/search?client=firefox&ds=yt&hl=$lang&gl=$gl&q=trending"
                val request =
                    Request.Builder()
                        .url(url)
                        .header(
                            "User-Agent",
                            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/133.0.0.0 Safari/537.36",
                        )
                        .build()
                val body =
                    FastMediaExtractor.httpClient.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) return@runCatching emptyList()
                        response.body?.string().orEmpty()
                    }
                val jsonArray = JSONArray(body)
                if (jsonArray.length() < 2) return@runCatching emptyList()
                val suggestions = jsonArray.getJSONArray(1)
                val list = mutableListOf<String>()
                for (i in 0 until suggestions.length()) {
                    val text = suggestions.getString(i).trim()
                    if (text.isNotBlank() && !list.contains(text)) {
                        list.add(text)
                    }
                }
                val trimmed = list.take(8)
                FeedCacheStore.putHotSearches(trimmed)
                trimmed
            }
        }

    override suspend fun searchSuggestions(query: String): Result<List<String>> =
        withContext(Dispatchers.IO) {
            runCatching { FastInnerTubeFeedEngine.searchSuggestions(query) }
        }

    override suspend fun searchMusic(query: String): Result<MusicSearchResult> =
        withContext(Dispatchers.IO) {
            val clean = query.trim()
            if (clean.isEmpty()) {
                return@withContext Result.success(MusicSearchResult(query = clean))
            }
            val fast = FastInnerTubeFeedEngine.searchMusic(query = clean, limit = 24)
            if (fast != null && (fast.songs.isNotEmpty() || fast.albumsAndPlaylists.isNotEmpty())) {
                return@withContext Result.success(fast)
            }
            val boundedFallback =
                withTimeoutOrNull(YT_DLP_FEED_FALLBACK_TIMEOUT_MS) {
                    App.awaitYtDlpReady()
                    DownloadUtil.searchYtDlp(
                        query = "$clean official audio song",
                        limit = 16,
                        taskKey = "feed_music_search_${clean.hashCode().toUInt()}",
                    )
                }
            val fallbackSongs =
                boundedFallback?.getOrNull()?.mapNotNull { it.toFeedMusicItem() }.orEmpty()
            if (fallbackSongs.isNotEmpty()) {
                Result.success(MusicSearchResult(query = clean, songs = fallbackSongs))
            } else {
                Result.failure(
                    boundedFallback?.exceptionOrNull()
                        ?: IllegalStateException("Unable to search music right now")
                )
            }
        }

    override suspend fun searchVideos(query: String): Result<List<FeedVideoItem>> =
        withContext(Dispatchers.IO) {
            val fast = FastInnerTubeFeedEngine.searchVideos(query = query, limit = 20)
            if (!fast.isNullOrEmpty()) {
                FeedCacheStore.putSearchResults(query, fast)
                return@withContext Result.success(fast)
            }
            val bounded =
                withTimeoutOrNull(YT_DLP_FEED_FALLBACK_TIMEOUT_MS) {
                    App.awaitYtDlpReady()
                    DownloadUtil.searchYtDlp(query = query, limit = 20)
                }
            if (bounded == null) {
                return@withContext Result.failure(IllegalStateException("Search timed out"))
            }
            bounded.map { entries ->
                entries.mapNotNull { it.toFeedVideoItem() }.also {
                    if (it.isNotEmpty()) FeedCacheStore.putSearchResults(query, it)
                }
            }
        }

    override suspend fun youtubeFeed(): Result<List<FeedVideoItem>> =
        withContext(Dispatchers.IO) {
            val signedIn = isSignedInWithCookies()
            val scopeKey = currentScopeKey()
            val fast = FastInnerTubeFeedEngine.youtubeFeed(signedIn = signedIn, limit = 25)
            if (!fast.isNullOrEmpty()) {
                FeedCacheStore.put("$YOUTUBE_CACHE_PREFIX$scopeKey", fast)
                return@withContext Result.success(fast)
            }

            // Bounded single fallback via yt-dlp so feeds never hang for minutes
            val bounded =
                withTimeoutOrNull(YT_DLP_FEED_FALLBACK_TIMEOUT_MS) {
                    App.awaitYtDlpReady()
                    val feedUrl =
                        if (signedIn) "https://www.youtube.com/feed/subscriptions"
                        else "https://www.youtube.com/feed/trending"
                    DownloadUtil.fetchFlatPlaylistFeed(
                        feedUrl = feedUrl,
                        limit = 20,
                        taskKey = "feed_youtube_fast_fallback",
                    )
                }
            val items = bounded?.getOrNull()?.entries.orEmpty().mapNotNull { it.toFeedVideoItem() }
            if (items.isNotEmpty()) {
                FeedCacheStore.put("$YOUTUBE_CACHE_PREFIX$scopeKey", items)
                Result.success(items)
            } else {
                Result.failure(
                    bounded?.exceptionOrNull()
                        ?: IllegalStateException("Unable to load YouTube feed right now")
                )
            }
        }

    override suspend fun musicFeed(): Result<MusicFeedContent> =
        withContext(Dispatchers.IO) {
            val signedIn = isSignedInWithCookies()
            val scopeKey = currentScopeKey()
            val fast = FastInnerTubeFeedEngine.musicFeed(signedIn = signedIn)
            if (fast != null) {
                FeedCacheStore.put("$MUSIC_CACHE_PREFIX$scopeKey", fast)
                return@withContext Result.success(fast)
            }

            // Bounded single fallback via yt-dlp so Music never hangs 10 minutes
            val regionCode = PreferenceUtil.resolveEffectiveRegionCode()
            val regionName = RegionCatalog.displayNameForCode(regionCode)
            val bounded =
                withTimeoutOrNull(YT_DLP_FEED_FALLBACK_TIMEOUT_MS) {
                    App.awaitYtDlpReady()
                    DownloadUtil.searchYtDlp(
                        query = "top music hits $regionName",
                        limit = 16,
                        taskKey = "feed_music_fallback_$regionCode",
                    )
                }
            val fallbackSongs = bounded?.getOrNull()?.mapNotNull { it.toFeedMusicItem() }.orEmpty()
            if (fallbackSongs.isNotEmpty()) {
                val content =
                    MusicFeedContent(
                        songMixes = fallbackSongs.take(8),
                        trendingSongs = fallbackSongs.drop(4),
                        charts = fallbackSongs.take(10),
                        moods = FastInnerTubeFeedEngine.defaultMoodCategories(),
                        regionCode = regionCode,
                        regionDisplayName = regionName,
                    )
                FeedCacheStore.put("$MUSIC_CACHE_PREFIX$scopeKey", content)
                Result.success(content)
            } else {
                Result.failure(
                    bounded?.exceptionOrNull()
                        ?: IllegalStateException("Unable to load music discovery feed right now")
                )
            }
        }

    override suspend fun subscriptions(): Result<SubscriptionFeedContent> =
        withContext(Dispatchers.IO) {
            if (!isSignedInWithCookies()) {
                return@withContext Result.success(
                    SubscriptionFeedContent(
                        channels = emptyList(),
                        videos = emptyList(),
                        requiresSignIn = true,
                    )
                )
            }

            val scopeKey = currentScopeKey()
            val fast = FastInnerTubeFeedEngine.subscriptions()
            if (fast != null) {
                FeedCacheStore.put("$SUB_CACHE_PREFIX$scopeKey", fast)
                return@withContext Result.success(fast)
            }

            val bounded =
                withTimeoutOrNull(YT_DLP_FEED_FALLBACK_TIMEOUT_MS) {
                    App.awaitYtDlpReady()
                    coroutineScope {
                        val feedDeferred = async {
                            DownloadUtil.fetchFlatPlaylistFeed(
                                feedUrl = "https://www.youtube.com/feed/subscriptions",
                                limit = 30,
                                taskKey = "feed_subscriptions",
                            )
                        }
                        val channelsDeferred = async {
                            DownloadUtil.fetchFlatPlaylistFeed(
                                feedUrl = "https://www.youtube.com/feed/channels",
                                limit = 40,
                                taskKey = "feed_sub_channels",
                            )
                        }
                        feedDeferred.await() to channelsDeferred.await()
                    }
                }
            if (bounded == null) {
                return@withContext Result.failure(
                    IllegalStateException("Loading subscriptions timed out. Please try again.")
                )
            }

            val (feedResult, channelsResult) = bounded
            feedResult.fold(
                onSuccess = { playlist ->
                    val entries = playlist.entries.orEmpty()
                    val explicitChannels =
                        channelsResult
                            .getOrNull()
                            ?.entries
                            .orEmpty()
                            .mapNotNull { it.toSubscribedChannel() }
                            .distinctBy { it.name.lowercase() }
                    val rawVideos = entries.mapNotNull { it.toFeedVideoItem() }
                    val channels =
                        if (explicitChannels.isNotEmpty()) explicitChannels
                        else deriveChannelsFromEntries(entries)
                    val avatarByName =
                        channels
                            .filter { !it.avatarUrl.isNullOrBlank() }
                            .associateBy({ it.name.lowercase(Locale.US) }, { it.avatarUrl })
                    val avatarById =
                        channels
                            .filter { !it.avatarUrl.isNullOrBlank() }
                            .associateBy({ it.id }, { it.avatarUrl })
                    val enrichedVideos =
                        rawVideos.map { v ->
                            val resolvedAvatar =
                                v.channelAvatarUrl
                                    ?: v.channelId?.let { avatarById[it] }
                                    ?: avatarByName[v.channelName.lowercase(Locale.US)]
                            if (resolvedAvatar != null) v.copy(channelAvatarUrl = resolvedAvatar) else v
                        }
                    val content =
                        SubscriptionFeedContent(
                            channels = channels,
                            videos = enrichedVideos,
                            requiresSignIn = false,
                        )
                    FeedCacheStore.put("$SUB_CACHE_PREFIX$scopeKey", content)
                    Result.success(content)
                },
                onFailure = { throwable -> Result.failure(throwable) },
            )
        }

    override suspend fun youtubeHistory(): Result<List<FeedVideoItem>> =
        withContext(Dispatchers.IO) {
            if (!isSignedInWithCookies()) {
                return@withContext Result.failure(
                    IllegalStateException(App.context.getString(R.string.account_not_signed_in))
                )
            }
            val scopeKey = currentScopeKey()
            val fast = FastInnerTubeFeedEngine.youtubeHistory(limit = 40)
            if (!fast.isNullOrEmpty()) {
                FeedCacheStore.put("yt_hist_$scopeKey", fast)
                return@withContext Result.success(fast)
            }
            fetchSignedInVideoList(
                feedUrl = "https://www.youtube.com/feed/history",
                taskKey = "yt_library_history",
            ).onSuccess { if (it.isNotEmpty()) FeedCacheStore.put("yt_hist_$scopeKey", it) }
        }

    override suspend fun youtubeWatchLater(): Result<List<FeedVideoItem>> =
        withContext(Dispatchers.IO) {
            if (!isSignedInWithCookies()) {
                return@withContext Result.failure(
                    IllegalStateException(App.context.getString(R.string.account_not_signed_in))
                )
            }
            val scopeKey = currentScopeKey()
            val fast = FastInnerTubeFeedEngine.youtubeWatchLater(limit = 40)
            if (!fast.isNullOrEmpty()) {
                FeedCacheStore.put("yt_wl_$scopeKey", fast)
                return@withContext Result.success(fast)
            }
            fetchSignedInVideoList(
                feedUrl = "https://www.youtube.com/playlist?list=WL",
                taskKey = "yt_library_watch_later",
            ).onSuccess { if (it.isNotEmpty()) FeedCacheStore.put("yt_wl_$scopeKey", it) }
        }

    override suspend fun youtubePlaylists(): Result<List<FeedPlaylistItem>> =
        withContext(Dispatchers.IO) {
            if (!isSignedInWithCookies()) {
                return@withContext Result.failure(
                    IllegalStateException(App.context.getString(R.string.account_not_signed_in))
                )
            }
            val scopeKey = currentScopeKey()
            val fast = FastInnerTubeFeedEngine.youtubePlaylists(limit = 40)
            if (!fast.isNullOrEmpty()) {
                FeedCacheStore.put("yt_pl_$scopeKey", fast)
                return@withContext Result.success(fast)
            }
            val bounded =
                withTimeoutOrNull(YT_DLP_FEED_FALLBACK_TIMEOUT_MS) {
                    App.awaitYtDlpReady()
                    DownloadUtil.fetchFlatPlaylistFeed(
                        feedUrl = "https://www.youtube.com/feed/playlists",
                        limit = 40,
                        taskKey = "yt_library_playlists",
                    )
                } ?: return@withContext Result.failure(IllegalStateException("Loading playlists timed out"))
            bounded.map { result ->
                result.entries.orEmpty().mapNotNull { it.toFeedPlaylistItem() }.also {
                    if (it.isNotEmpty()) FeedCacheStore.put("yt_pl_$scopeKey", it)
                }
            }
        }

    private suspend fun fetchSignedInVideoList(
        feedUrl: String,
        taskKey: String,
    ): Result<List<FeedVideoItem>> =
        withContext(Dispatchers.IO) {
            if (!isSignedInWithCookies()) {
                return@withContext Result.failure(
                    IllegalStateException(App.context.getString(R.string.account_not_signed_in))
                )
            }
            val bounded =
                withTimeoutOrNull(YT_DLP_FEED_FALLBACK_TIMEOUT_MS) {
                    App.awaitYtDlpReady()
                    DownloadUtil.fetchFlatPlaylistFeed(
                        feedUrl = feedUrl,
                        limit = 40,
                        taskKey = taskKey,
                    )
                } ?: return@withContext Result.failure(IllegalStateException("Request timed out"))
            bounded.map { result -> result.entries.orEmpty().mapNotNull { it.toFeedVideoItem() } }
        }

    private fun isSignedInWithCookies(): Boolean =
        AccountAuthManager.accountState.value.isSignedIn &&
            runCatching { App.context.getCookiesFile().exists() }.getOrDefault(false)

    private fun PlaylistEntry.toSubscribedChannel(): SubscribedChannel? {
        val displayName =
            title?.takeIf { it.isNotBlank() }
                ?: channel?.takeIf { it.isNotBlank() }
                ?: uploader?.takeIf { it.isNotBlank() }
                ?: return null
        val resolvedId = channelId?.takeIf { it.isNotBlank() }
            ?: id?.takeIf { it.isNotBlank() }
            ?: displayName
        val avatar =
            thumbnail?.toHttpsUrl()?.takeIf { it.isNotBlank() }
                ?: thumbnails?.lastOrNull()?.url?.toHttpsUrl()?.takeIf { it.isNotBlank() }
        return SubscribedChannel(id = resolvedId, name = displayName, avatarUrl = avatar)
    }

    private fun deriveChannelsFromEntries(entries: List<PlaylistEntry>): List<SubscribedChannel> =
        entries
            .mapNotNull { entry ->
                val name =
                    entry.channel?.takeIf { it.isNotBlank() }
                        ?: entry.uploader?.takeIf { it.isNotBlank() }
                        ?: return@mapNotNull null
                val key = entry.channelId?.takeIf { it.isNotBlank() } ?: name
                SubscribedChannel(id = key, name = name, avatarUrl = null)
            }
            .distinctBy { it.name.lowercase() }

    private fun PlaylistEntry.toFeedPlaylistItem(): FeedPlaylistItem? {
        val resolvedTitle = title?.takeIf { it.isNotBlank() } ?: return null
        val resolvedUrl = resolvePlaylistUrl() ?: return null
        val resolvedId = id?.takeIf { it.isNotBlank() } ?: resolvedUrl
        val owner = channel?.takeIf { it.isNotBlank() } ?: uploader?.takeIf { it.isNotBlank() }.orEmpty()
        return FeedPlaylistItem(
            id = resolvedId,
            title = resolvedTitle,
            subtitle = owner,
            thumbnailUrl = resolveThumbnailUrl(),
            url = resolvedUrl,
        )
    }

    private fun PlaylistEntry.resolvePlaylistUrl(): String? {
        val raw = url?.takeIf { it.isNotBlank() }
        if (raw != null && (raw.startsWith("http://") || raw.startsWith("https://"))) {
            return raw
        }
        val entryId = id?.takeIf { it.isNotBlank() } ?: return null
        return if (entryId.startsWith("PL") || entryId.startsWith("UU") || entryId == "WL" || entryId == "LL") {
            "https://www.youtube.com/playlist?list=$entryId"
        } else {
            "https://www.youtube.com/playlist?list=$entryId"
        }
    }

    private fun PlaylistEntry.toFeedVideoItem(): FeedVideoItem? {
        val resolvedUrl = resolveWatchUrl() ?: return null
        val resolvedTitle = title?.takeIf { it.isNotBlank() } ?: return null
        val durationSec = duration?.roundToInt() ?: 0
        return FeedVideoItem(
            id = id ?: resolvedUrl,
            title = resolvedTitle,
            channelName = uploader ?: channel ?: "",
            durationSeconds = durationSec,
            durationText = if (durationSec > 0) durationSec.toDurationText() else "",
            thumbnailUrl = resolveThumbnailUrl(),
            url = resolvedUrl,
            viewCount = viewCount,
        )
    }

    private fun PlaylistEntry.toFeedMusicItem(): FeedMusicItem? {
        val resolvedUrl = resolveWatchUrl() ?: return null
        val resolvedTitle = title?.takeIf { it.isNotBlank() } ?: return null
        val artist = uploader ?: channel ?: ""
        val durationSec = duration?.roundToInt() ?: 0
        val countFormatted = viewCount?.let { formatCompactCount(it) }
        val metaLine =
            listOfNotNull(
                    artist.takeIf { it.isNotBlank() },
                    countFormatted?.let { "$it plays" },
                )
                .joinToString(" • ")
        return FeedMusicItem(
            id = id ?: resolvedUrl,
            title = resolvedTitle,
            artistName = artist,
            playCountText = metaLine,
            artworkUrl = resolveThumbnailUrl(),
            url = resolvedUrl,
            durationText = if (durationSec > 0) durationSec.toDurationText() else "",
        )
    }

    private fun PlaylistEntry.resolveWatchUrl(): String? {
        val raw = url?.takeIf { it.isNotBlank() }
        if (raw != null && (raw.startsWith("http://") || raw.startsWith("https://"))) {
            return raw
        }
        val entryId = id?.takeIf { it.isNotBlank() } ?: return null
        return "https://www.youtube.com/watch?v=$entryId"
    }

    private fun PlaylistEntry.resolveThumbnailUrl(): String? {
        val fromList = thumbnails?.lastOrNull()?.url?.toHttpsUrl()?.takeIf { it.isNotBlank() }
        if (fromList != null) return fromList
        val entryId = id?.takeIf { it.length == 11 } ?: return null
        return "https://i.ytimg.com/vi/$entryId/hqdefault.jpg"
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
