package com.bettertube.app.data

import com.bettertube.app.App
import com.bettertube.app.R
import com.bettertube.app.util.AccountAuthManager
import com.bettertube.app.util.DownloadUtil
import com.bettertube.app.util.FileUtil.getCookiesFile
import com.bettertube.app.util.PlaylistEntry
import com.bettertube.app.util.toDurationText
import com.bettertube.app.util.toHttpsUrl
import com.bettertube.app.util.FastMediaExtractor
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray

data class FeedVideoItem(
    val id: String,
    val title: String,
    val channelName: String,
    val durationSeconds: Int,
    val durationText: String,
    val thumbnailUrl: String?,
    val url: String,
    val viewCount: Long?,
)

data class FeedMusicItem(
    val id: String,
    val title: String,
    val artistName: String,
    val playCountText: String,
    val artworkUrl: String?,
    val url: String,
    val durationText: String,
)

data class LibraryPlaylistCollage(
    val id: String,
    val title: String,
    val url: String,
    val thumbnailUrls: List<String>,
)

data class MusicFeedContent(
    val songMixes: List<FeedMusicItem>,
    val libraryPlaylists: List<LibraryPlaylistCollage> = emptyList(),
    val trendingSongs: List<FeedMusicItem> = emptyList(),
)

data class SubscribedChannel(
    val id: String,
    val name: String,
    val avatarUrl: String?,
)

data class SubscriptionFeedContent(
    val channels: List<SubscribedChannel>,
    val videos: List<FeedVideoItem>,
    val requiresSignIn: Boolean,
)

data class FeedPlaylistItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val thumbnailUrl: String?,
    val url: String,
)

interface FeedRepository {
    suspend fun searchVideos(query: String): Result<List<FeedVideoItem>>

    suspend fun youtubeFeed(): Result<List<FeedVideoItem>>

    suspend fun musicFeed(): Result<MusicFeedContent>

    suspend fun subscriptions(): Result<SubscriptionFeedContent>

    suspend fun youtubeHistory(): Result<List<FeedVideoItem>>

    suspend fun youtubeWatchLater(): Result<List<FeedVideoItem>>

    suspend fun youtubePlaylists(): Result<List<FeedPlaylistItem>>

    suspend fun hotSearches(): Result<List<String>>
}

class YtDlpFeedRepository : FeedRepository {

    override suspend fun hotSearches(): Result<List<String>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val lang = Locale.getDefault().language.ifBlank { "en" }
                val url =
                    "https://suggestqueries.google.com/complete/search?client=firefox&ds=yt&hl=$lang&q=trending"
                val request =
                    Request.Builder()
                        .url(url)
                        .header(
                            "User-Agent",
                            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36",
                        )
                        .build()
                val response = FastMediaExtractor.httpClient.newCall(request).execute()
                if (!response.isSuccessful) return@runCatching emptyList()
                val body = response.body?.string().orEmpty()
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
                list.take(8)
            }
        }

    override suspend fun searchVideos(query: String): Result<List<FeedVideoItem>> =
        withContext(Dispatchers.IO) {
            App.awaitYtDlpReady()
            DownloadUtil.searchYtDlp(query = query, limit = 20).map { entries ->
                entries.mapNotNull { it.toFeedVideoItem() }
            }
        }

    override suspend fun youtubeFeed(): Result<List<FeedVideoItem>> =
        withContext(Dispatchers.IO) {
            App.awaitYtDlpReady()
            if (isSignedInWithCookies()) {
                val homeItems =
                    DownloadUtil.fetchFlatPlaylistFeed(
                            feedUrl = "https://www.youtube.com/",
                            limit = 25,
                            taskKey = "feed_youtube_home",
                        )
                        .getOrNull()
                        ?.entries
                        .orEmpty()
                        .mapNotNull { it.toFeedVideoItem() }
                if (homeItems.isNotEmpty()) {
                    return@withContext Result.success(homeItems)
                }
                val subItems =
                    DownloadUtil.fetchFlatPlaylistFeed(
                            feedUrl = "https://www.youtube.com/feed/subscriptions",
                            limit = 20,
                            taskKey = "feed_youtube_home_subs",
                        )
                        .getOrNull()
                        ?.entries
                        .orEmpty()
                        .mapNotNull { it.toFeedVideoItem() }
                if (subItems.isNotEmpty()) {
                    return@withContext Result.success(subItems)
                }
            }
            DownloadUtil.searchYtDlp(
                query = "popular trending videos",
                limit = 20,
                taskKey = "feed_youtube",
            ).map { entries -> entries.mapNotNull { it.toFeedVideoItem() } }
        }

    override suspend fun musicFeed(): Result<MusicFeedContent> =
        withContext(Dispatchers.IO) {
            App.awaitYtDlpReady()
            if (isSignedInWithCookies()) {
                return@withContext loadPersonalizedMusicFeed()
            }
            loadPublicMusicFeed()
        }

    private suspend fun loadPersonalizedMusicFeed(): Result<MusicFeedContent> = coroutineScope {
        val myMixDeferred = async {
            DownloadUtil.fetchFlatPlaylistFeed(
                feedUrl = "https://music.youtube.com/playlist?list=RDMM",
                limit = 12,
                taskKey = "feed_ytm_rdmm",
            )
        }
        val likedMusicDeferred = async {
            DownloadUtil.fetchFlatPlaylistFeed(
                feedUrl = "https://music.youtube.com/playlist?list=LM",
                limit = 12,
                taskKey = "feed_ytm_lm",
            )
        }
        val playlistsDeferred = async {
            DownloadUtil.fetchFlatPlaylistFeed(
                feedUrl = "https://www.youtube.com/feed/playlists",
                limit = 12,
                taskKey = "feed_ytm_playlists",
            )
        }

        val myMixEntries = myMixDeferred.await().getOrNull()?.entries.orEmpty()
        val likedEntries = likedMusicDeferred.await().getOrNull()?.entries.orEmpty()
        val personalizedMixes =
            (myMixEntries + likedEntries)
                .mapNotNull { it.toFeedMusicItem() }
                .distinctBy { it.id }

        val rawPlaylists =
            playlistsDeferred.await().getOrNull()?.entries.orEmpty().mapNotNull {
                it.toFeedPlaylistItem()
            }

        val playlistSources = buildList {
            if (likedEntries.isNotEmpty()) {
                val likedThumbs =
                    likedEntries.mapNotNull { it.resolveThumbnailUrl() }.distinct().take(4)
                add(
                    LibraryPlaylistCollage(
                        id = "LM",
                        title = App.context.getString(R.string.music_liked_songs),
                        url = "https://music.youtube.com/playlist?list=LM",
                        thumbnailUrls = likedThumbs,
                    )
                )
            }
            rawPlaylists.take(8).forEach { playlist ->
                add(
                    LibraryPlaylistCollage(
                        id = playlist.id,
                        title = playlist.title,
                        url = playlist.url,
                        thumbnailUrls = listOfNotNull(playlist.thumbnailUrl),
                    )
                )
            }
        }

        val enrichedPlaylists =
            playlistSources
                .map { item ->
                    async {
                        if (item.thumbnailUrls.size >= 4 || item.id == "LM") {
                            item
                        } else {
                            val entries =
                                DownloadUtil.fetchFlatPlaylistFeed(
                                        feedUrl = item.url,
                                        limit = 4,
                                        taskKey = "feed_pl_thumbs_${item.id.hashCode()}",
                                    )
                                    .getOrNull()
                                    ?.entries
                                    .orEmpty()
                            val thumbs =
                                entries.mapNotNull { it.resolveThumbnailUrl() }.distinct().take(4)
                            item.copy(
                                thumbnailUrls =
                                    if (thumbs.isNotEmpty()) thumbs else item.thumbnailUrls
                            )
                        }
                    }
                }
                .map { it.await() }

        if (personalizedMixes.isEmpty() && enrichedPlaylists.isEmpty()) {
            return@coroutineScope loadPublicMusicFeed()
        }

        val mixes =
            if (personalizedMixes.isNotEmpty()) {
                personalizedMixes
            } else {
                DownloadUtil.searchYtDlp(
                        query = "top music mix hits",
                        limit = 10,
                        taskKey = "feed_music_mixes",
                    )
                    .getOrNull()
                    ?.mapNotNull { it.toFeedMusicItem() }
                    .orEmpty()
            }

        val trending =
            if (enrichedPlaylists.isEmpty()) {
                DownloadUtil.searchYtDlp(
                        query = "trending official audio songs",
                        limit = 14,
                        taskKey = "feed_music_trending",
                    )
                    .getOrNull()
                    ?.mapNotNull { it.toFeedMusicItem() }
                    .orEmpty()
            } else {
                emptyList()
            }

        Result.success(
            MusicFeedContent(
                songMixes = mixes,
                libraryPlaylists = enrichedPlaylists,
                trendingSongs = trending,
            )
        )
    }

    private suspend fun loadPublicMusicFeed(): Result<MusicFeedContent> = coroutineScope {
        val mixesDeferred = async {
            DownloadUtil.searchYtDlp(
                query = "top music mix hits",
                limit = 10,
                taskKey = "feed_music_mixes",
            )
        }
        val trendingDeferred = async {
            DownloadUtil.searchYtDlp(
                query = "trending official audio songs",
                limit = 14,
                taskKey = "feed_music_trending",
            )
        }

        val mixesResult = mixesDeferred.await()
        val trendingResult = trendingDeferred.await()

        val mixes = mixesResult.getOrNull()?.mapNotNull { it.toFeedMusicItem() }.orEmpty()
        val trending =
            trendingResult.getOrNull()?.mapNotNull { it.toFeedMusicItem() }.orEmpty()

        if (mixes.isEmpty() && trending.isEmpty()) {
            val failure =
                mixesResult.exceptionOrNull()
                    ?: trendingResult.exceptionOrNull()
                    ?: IllegalStateException("Unable to load music feed")
            Result.failure(failure)
        } else {
            Result.success(
                MusicFeedContent(
                    songMixes = mixes,
                    libraryPlaylists = emptyList(),
                    trendingSongs = trending,
                )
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

                val feedResult = feedDeferred.await()
                val channelsResult = channelsDeferred.await()

                feedResult.fold(
                    onSuccess = { playlist ->
                        val entries = playlist.entries.orEmpty()
                        val videos = entries.mapNotNull { it.toFeedVideoItem() }
                        val explicitChannels =
                            channelsResult
                                .getOrNull()
                                ?.entries
                                .orEmpty()
                                .mapNotNull { it.toSubscribedChannel() }
                                .distinctBy { it.name.lowercase() }
                        val channels =
                            if (explicitChannels.isNotEmpty()) {
                                explicitChannels
                            } else {
                                deriveChannelsFromEntries(entries)
                            }
                        Result.success(
                            SubscriptionFeedContent(
                                channels = channels,
                                videos = videos,
                                requiresSignIn = false,
                            )
                        )
                    },
                    onFailure = { throwable -> Result.failure(throwable) },
                )
            }
        }

    override suspend fun youtubeHistory(): Result<List<FeedVideoItem>> =
        fetchSignedInVideoList(
            feedUrl = "https://www.youtube.com/feed/history",
            taskKey = "yt_library_history",
        )

    override suspend fun youtubeWatchLater(): Result<List<FeedVideoItem>> =
        fetchSignedInVideoList(
            feedUrl = "https://www.youtube.com/playlist?list=WL",
            taskKey = "yt_library_watch_later",
        )

    override suspend fun youtubePlaylists(): Result<List<FeedPlaylistItem>> =
        withContext(Dispatchers.IO) {
            if (!isSignedInWithCookies()) {
                return@withContext Result.failure(
                    IllegalStateException(App.context.getString(R.string.account_not_signed_in))
                )
            }
            App.awaitYtDlpReady()
            DownloadUtil.fetchFlatPlaylistFeed(
                    feedUrl = "https://www.youtube.com/feed/playlists",
                    limit = 40,
                    taskKey = "yt_library_playlists",
                )
                .map { result -> result.entries.orEmpty().mapNotNull { it.toFeedPlaylistItem() } }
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
            App.awaitYtDlpReady()
            DownloadUtil.fetchFlatPlaylistFeed(
                    feedUrl = feedUrl,
                    limit = 40,
                    taskKey = taskKey,
                )
                .map { result -> result.entries.orEmpty().mapNotNull { it.toFeedVideoItem() } }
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
