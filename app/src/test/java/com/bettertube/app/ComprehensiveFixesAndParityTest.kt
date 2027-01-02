package com.bettertube.app

import android.content.Context
import android.net.Uri
import android.webkit.WebResourceRequest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bettertube.app.data.FastInnerTubeFeedEngine
import com.bettertube.app.data.FeedVideoItem
import com.bettertube.app.download.TaskFactory
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import com.bettertube.app.player.AudioStreamCache
import com.bettertube.app.player.BetterTubePlaybackService
import com.bettertube.app.player.BetterTubePlayerController
import com.bettertube.app.player.MiniPlayerState
import com.bettertube.app.player.MiniPlayerTrack
import com.bettertube.app.player.PlaybackSessionPlayer
import com.bettertube.app.ui.components.MediaViewerItem
import com.bettertube.app.ui.components.player.AudioPlayerContent
import com.bettertube.app.ui.components.player.BetterTubeMiniPlayerBar
import com.bettertube.app.ui.components.player.VideoPlayerContent
import com.bettertube.app.ui.page.browser.MediaSnifferEngine
import com.bettertube.app.ui.page.download.FeedUiState
import com.bettertube.app.ui.page.download.SearchTabScreen
import com.bettertube.app.ui.page.download.SearchUiState
import com.bettertube.app.ui.page.download.YouTubeFeedTab
import com.bettertube.app.ui.page.download.YouTubeWatchScreen
import com.bettertube.app.ui.page.play.ConvertingAudioState
import com.bettertube.app.ui.page.play.LibraryMediaFilter
import com.bettertube.app.ui.page.play.PlayTabContent
import com.bettertube.app.ui.theme.BetterTubeTheme
import com.bettertube.app.util.FileUtil
import com.bettertube.app.util.Format
import com.bettertube.app.util.MediaItemCategory
import com.bettertube.app.util.MediaLibraryActions
import com.bettertube.app.util.VaultShareHelper
import com.bettertube.app.util.VideoInfo
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class ComprehensiveFixesAndParityTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @After
    fun tearDown() {
        BetterTubePlayerController.clearForTesting()
    }

    // -------------------------------------------------------------------------
    // Issue 1: Vault share MIME filtering & counts removed
    // -------------------------------------------------------------------------

    @Test
    fun vaultShareHelper_rejectsNonMediaOctetStreamAndAcceptsMediaExtensions() {
        assertNull(
            VaultShareHelper.resolveCategoryOrNull(
                context = context,
                uri = Uri.parse("file:///tmp/archive.zip"),
                intentMimeType = "application/octet-stream",
            )
        )
        assertNull(
            VaultShareHelper.resolveCategoryOrNull(
                context = context,
                uri = Uri.parse("file:///tmp/notes.txt"),
                intentMimeType = "application/octet-stream",
            )
        )
        assertEquals(
            MediaItemCategory.Video,
            VaultShareHelper.resolveCategoryOrNull(
                context = context,
                uri = Uri.parse("file:///tmp/vacation_clip.MP4"),
                intentMimeType = "application/octet-stream",
            ),
        )
        assertEquals(
            MediaItemCategory.Picture,
            VaultShareHelper.resolveCategoryOrNull(
                context = context,
                uri = Uri.parse("file:///tmp/receipt.jpg"),
                intentMimeType = "application/octet-stream",
            ),
        )
        assertEquals(
            MediaItemCategory.Music,
            VaultShareHelper.resolveCategoryOrNull(
                context = context,
                uri = Uri.parse("file:///tmp/podcast.mp3"),
                intentMimeType = "application/octet-stream",
            ),
        )
    }

    @Test
    fun vaultTabStrings_doNotIncludeItemCounts() {
        assertEquals("Video", context.getString(R.string.vault_tab_video))
        assertEquals("Music", context.getString(R.string.vault_tab_music))
        assertEquals("Photo", context.getString(R.string.vault_tab_photo))
    }

    // -------------------------------------------------------------------------
    // Issue 2: Background Audio Controller & Mini-Player + Lark Player UI
    // -------------------------------------------------------------------------

    @Test
    fun playerController_managesQueueSeekSkipSpeedAndClear() {
        val track1 =
            MiniPlayerTrack(
                id = "t1",
                title = "Track One",
                artist = "Artist A",
                sourceUri = "https://example.com/1.mp3",
                durationMs = 180_000L,
            )
        val track2 =
            MiniPlayerTrack(
                id = "t2",
                title = "Track Two",
                artist = "Artist B",
                sourceUri = "https://example.com/2.mp3",
                durationMs = 240_000L,
            )

        BetterTubePlayerController.autoBindService = false
        try {
            BetterTubePlayerController.playTrack(
                context = context,
                track = track1,
                queue = listOf(track1, track2),
                startPositionMs = 5_000L,
                autoPlay = true,
            )

            var state = BetterTubePlayerController.state.value
            assertNotNull(state)
            assertEquals("t1", state?.track?.id)
            assertTrue(state?.isPlaying == true)
            assertEquals(5_000L, state?.positionMs)
            assertTrue(state?.hasNext == true)
            assertFalse(state?.hasPrevious == true)

            BetterTubePlayerController.togglePlayPause()
            assertFalse(BetterTubePlayerController.state.value?.isPlaying == true)

            BetterTubePlayerController.seekTo(42_000L)
            assertEquals(42_000L, BetterTubePlayerController.state.value?.positionMs)

            BetterTubePlayerController.setPlaybackSpeed(1.5f)
            assertEquals(1.5f, BetterTubePlayerController.state.value?.playbackSpeed)

            BetterTubePlayerController.skipNext()
            state = BetterTubePlayerController.state.value
            assertEquals("t2", state?.track?.id)
            assertEquals(0L, state?.positionMs)
            assertTrue(state?.hasPrevious == true)

            BetterTubePlayerController.skipPrevious()
            assertEquals("t1", BetterTubePlayerController.state.value?.track?.id)

            val mediaItem = BetterTubePlayerController.toMediaItem(track1)
            assertEquals("t1", mediaItem.mediaId)
            assertEquals("Track One", mediaItem.mediaMetadata.title?.toString())
            assertEquals("Artist A", mediaItem.mediaMetadata.artist?.toString())

            BetterTubePlayerController.stopAndClear(context)
            assertNull(BetterTubePlayerController.state.value)
        } finally {
            BetterTubePlayerController.autoBindService = true
        }
    }

    @Test
    fun miniPlayerBar_rendersMetadataAndTriggersControls() {
        var toggled = false
        var skipped = false
        var dismissed = false
        var opened = false
        val track1 =
            MiniPlayerTrack(
                id = "song_1",
                title = "Midnight Echo",
                artist = "Synth Lab",
                sourceUri = "https://example.com/song.mp3",
                durationMs = 200_000L,
            )
        val track2 =
            MiniPlayerTrack(
                id = "song_2",
                title = "Dawn Pulse",
                artist = "Synth Lab",
                sourceUri = "https://example.com/song2.mp3",
                durationMs = 180_000L,
            )
        val state =
            MiniPlayerState(
                track = track1,
                queue = listOf(track1, track2),
                currentIndex = 0,
                isPlaying = true,
                positionMs = 100_000L,
                durationMs = 200_000L,
            )

        composeRule.setContent {
            BetterTubeTheme(darkTheme = true) {
                BetterTubeMiniPlayerBar(
                    state = state,
                    onTogglePlayPause = { toggled = true },
                    onNext = { skipped = true },
                    onDismiss = { dismissed = true },
                    onOpenFullPlayer = { opened = true },
                )
            }
        }

        composeRule.onNodeWithTag("mini_player_bar").assertIsDisplayed()
        composeRule.onNodeWithText("Midnight Echo").assertIsDisplayed()
        composeRule.onNodeWithTag("mini_player_play_pause").performClick()
        composeRule.onNodeWithTag("mini_player_next").performClick()
        composeRule.onNodeWithTag("mini_player_close").performClick()
        composeRule.onNodeWithText("Midnight Echo").performClick()

        assertTrue(toggled)
        assertTrue(skipped)
        assertTrue(dismissed)
        assertTrue(opened)
    }

    @Config(sdk = [36], qualifiers = "w412dp-h915dp-xxhdpi")
    @Test
    fun audioPlayerContent_usesLightTitleAndExposesBackToVideo() {
        val dummyFile = File(context.cacheDir, "test_audio_lark.mp3").apply { writeBytes(ByteArray(32)) }
        var backCalled = false
        val item =
            MediaViewerItem(
                id = "a1",
                mediaPath = dummyFile.absolutePath,
                title = "Clear Lark Song",
                subtitle = "Demo Artist",
                thumbnailUrl = null,
                category = MediaItemCategory.Music,
            )

        try {
            composeRule.setContent {
                BetterTubeTheme(darkTheme = true) {
                    AudioPlayerContent(
                        itemId = "a1",
                        mediaPath = dummyFile.absolutePath,
                        title = "Clear Lark Song",
                        subtitle = "Demo Artist",
                        thumbnailUrl = null,
                        isCurrentPage = true,
                        autoPlayOnOpen = false,
                        pageCounterLabel = "1 / 1",
                        allTracks = listOf(item),
                        currentIndex = 0,
                        isFromVideoMode = true,
                        hasPrev = false,
                        hasNext = false,
                        onBackToVideo = { _, _ -> backCalled = true },
                        onPrevTrack = {},
                        onNextTrack = {},
                        onSelectTrack = {},
                        onShareMedia = {},
                        onDismiss = {},
                    )
                }
            }
            composeRule.onNodeWithTag("audio_player_gold_title").assertIsDisplayed()
            composeRule.onNodeWithTag("player_back_to_video_button").assertIsDisplayed().performClick()
            composeRule.waitForIdle()
            assertTrue(backCalled)
        } finally {
            dummyFile.delete()
        }
    }

    @Test
    fun videoPlayerContent_displaysControlsOnInitialOpen() {
        val dummyVideo = File(context.cacheDir, "test_video_lark.mp4").apply { writeBytes(ByteArray(32)) }
        try {
            composeRule.setContent {
                BetterTubeTheme(darkTheme = true) {
                    VideoPlayerContent(
                        itemId = "v1",
                        mediaPath = dummyVideo.absolutePath,
                        title = "Sample Clip",
                        subtitle = "BetterTube",
                        thumbnailUrl = null,
                        isCurrentPage = true,
                        autoPlayOnOpen = false,
                        pageCounterLabel = "1 / 1",
                        hasPrev = false,
                        hasNext = false,
                        onPrevTrack = {},
                        onNextTrack = {},
                        onShareMedia = {},
                        onDismiss = {},
                    )
                }
            }
            composeRule.onNodeWithTag("player_play_pause_button").assertIsDisplayed()
            composeRule.onNodeWithTag("player_seek_slider").assertIsDisplayed()
        } finally {
            dummyVideo.delete()
        }
    }

    // -------------------------------------------------------------------------
    // Issue 3 & Issue 5: Play Tab Downloaded Layout & Converting Row + FFmpeg error honesty
    // -------------------------------------------------------------------------

    @Test
    fun playTabContent_rendersConvertingRowWithProgressPercent() {
        composeRule.setContent {
            BetterTubeTheme(darkTheme = true) {
                PlayTabContent(
                    downloadingItems = emptyList(),
                    libraryItems = emptyList(),
                    totalLibraryCount = 0,
                    activeFilter = LibraryMediaFilter.All,
                    isSearchExpanded = false,
                    searchQuery = "",
                    isMultiSelectMode = false,
                    selectedItemIds = emptySet(),
                    convertingItemId = 42,
                    convertingAudioState =
                        ConvertingAudioState(
                            itemId = 42,
                            title = "Pasta Recipe (720P_HD)(mp3)",
                            thumbnailUrl = null,
                            videoPath = "/tmp/pasta.mp4",
                            progress = 0.56f,
                        ),
                    onDownloadingItemClick = {},
                    onFilterSelected = {},
                    onToggleSearch = {},
                    onSearchQueryChange = {},
                    onEnterMultiSelect = {},
                    onExitMultiSelect = {},
                    onToggleSelectAll = {},
                    onToggleItemSelection = {},
                    onDeleteSelected = {},
                    onLibraryItemClick = {},
                    onLibraryItemMoreClick = {},
                )
            }
        }

        composeRule.onNodeWithTag("play_filter_button").assertIsDisplayed()
        composeRule.onNodeWithTag("play_trash_mode_button").assertIsDisplayed()
        composeRule.onNodeWithTag("play_search_toggle_button").assertIsDisplayed()
        composeRule.onNodeWithTag("play_converting_row").assertIsDisplayed()
        composeRule.onNodeWithTag("play_converting_percent").assertIsDisplayed()
        composeRule.onNodeWithText("56.0%").assertIsDisplayed()
    }

    @Test
    fun convertToAudioWithFfmpeg_failsHonestlyOnMissingSourceFile() = runBlocking {
        val missingItem =
            com.bettertube.app.database.objects.DownloadedVideoInfo(
                id = 999,
                videoTitle = "Missing Source",
                videoAuthor = "Tester",
                videoUrl = "https://example.com/missing",
                thumbnailUrl = "",
                videoPath = File(context.cacheDir, "does_not_exist_12345.mp4").absolutePath,
                extractor = "Direct",
            )
        val result =
            MediaLibraryActions.convertToAudioWithFfmpeg(
                context = context,
                item = missingItem,
            )
        assertTrue(result.isFailure)
    }

    // -------------------------------------------------------------------------
    // Issue 6: Shorts Parsing, Watch Screen, Subtitles Folders & Defaults
    // -------------------------------------------------------------------------

    @Test
    fun fastInnerTubeParser_extractsReelAndShortsLockupWithIsShortTrue() {
        val json =
            JSONObject(
                """
                {
                  "contents": [
                    {
                      "videoRenderer": {
                        "videoId": "abcdefghijk",
                        "title": { "runs": [{ "text": "Regular Video" }] },
                        "ownerText": { "runs": [{ "text": "Creator One" }] },
                        "lengthText": { "simpleText": "10:15" },
                        "viewCountText": { "simpleText": "120,000 views" }
                      }
                    },
                    {
                      "reelItemRenderer": {
                        "videoId": "short123456",
                        "headline": { "simpleText": "Quick Tip Short" },
                        "viewCountText": { "simpleText": "13K views" }
                      }
                    },
                    {
                      "shortsLockupViewModel": {
                        "entityId": "shorts-shelf-item-short789012",
                        "overlayMetadata": {
                          "primaryText": { "content": "Modern Lockup Short" },
                          "secondaryText": { "content": "21K views" }
                        }
                      }
                    }
                  ]
                }
                """.trimIndent()
            )

        val parsed = FastInnerTubeFeedEngine.parseVideoItemsFromJson(json, limit = 20)
        assertEquals(3, parsed.size)

        val regular = parsed.first { it.id == "abcdefghijk" }
        assertFalse(regular.isShort)
        assertEquals("https://www.youtube.com/watch?v=abcdefghijk", regular.url)

        val reel = parsed.first { it.id == "short123456" }
        assertTrue(reel.isShort)
        assertEquals("https://www.youtube.com/shorts/short123456", reel.url)

        val lockup = parsed.first { it.id == "short789012" }
        assertTrue(lockup.isShort)
        assertEquals("https://www.youtube.com/shorts/short789012", lockup.url)
    }

    @Test
    fun youtubeFeedTab_rendersShortsShelfAndCleanHeader() {
        val items =
            listOf(
                FeedVideoItem(
                    id = "vid00000001",
                    title = "Main Tutorial Video",
                    channelName = "UX Peak",
                    durationSeconds = 705,
                    durationText = "11:45",
                    thumbnailUrl = null,
                    url = "https://www.youtube.com/watch?v=vid00000001",
                    viewCount = 197_000L,
                    isShort = false,
                ),
                FeedVideoItem(
                    id = "shr00000001",
                    title = "60s Design Hack",
                    channelName = "",
                    durationSeconds = 0,
                    durationText = "",
                    thumbnailUrl = null,
                    url = "https://www.youtube.com/shorts/shr00000001",
                    viewCount = 13_000L,
                    isShort = true,
                ),
            )

        composeRule.setContent {
            BetterTubeTheme(darkTheme = true) {
                YouTubeFeedTab(
                    state = FeedUiState.Success(items),
                    isOnline = true,
                    onEnsureLoaded = {},
                    onRetry = {},
                    onVideoClick = {},
                )
            }
        }

        composeRule.onNodeWithTag("youtube_feed_list").assertIsDisplayed()
        composeRule.onNodeWithTag("youtube_shorts_shelf").assertIsDisplayed()
        composeRule.onNodeWithTag("youtube_short_shr00000001").assertIsDisplayed()
        composeRule.onNodeWithTag("youtube_mascot_header").assertDoesNotExist()
    }

    @Test
    fun youtubeWatchScreen_rendersControlsDownloadPillAndRelated() {
        val main =
            FeedVideoItem(
                id = "main1234567",
                title = "The Internet Is Trying To Cancel Claude",
                channelName = "Tech Brief",
                durationSeconds = 600,
                durationText = "10:00",
                thumbnailUrl = null,
                url = "https://www.youtube.com/watch?v=main1234567",
                viewCount = 50_000L,
            )
        val related =
            listOf(
                FeedVideoItem(
                    id = "rel12345678",
                    title = "Follow Up Analysis",
                    channelName = "Tech Brief",
                    durationSeconds = 300,
                    durationText = "05:00",
                    thumbnailUrl = null,
                    url = "https://www.youtube.com/watch?v=rel12345678",
                    viewCount = 12_000L,
                )
            )
        var downloaded = false
        var audioDownloaded = false

        composeRule.setContent {
            BetterTubeTheme(darkTheme = true) {
                YouTubeWatchScreen(
                    video = main,
                    relatedVideos = related,
                    onSelectRelated = {},
                    onDownloadClick = { downloaded = true },
                    onDownloadAudioClick = { audioDownloaded = true },
                    onOpenInBrowser = {},
                    onClose = {},
                )
            }
        }

        composeRule.onNodeWithTag("youtube_watch_screen").assertIsDisplayed()
        composeRule.onNodeWithText("The Internet Is Trying To Cancel Claude").assertIsDisplayed()
        composeRule.onNodeWithTag("youtube_watch_download_button").performClick()
        composeRule.onNodeWithTag("youtube_watch_audio_button").performClick()
        composeRule.onNodeWithTag("youtube_watch_related_rel12345678").assertIsDisplayed()
        assertTrue(downloaded)
        assertTrue(audioDownloaded)
    }

    @Test
    fun fileUtil_resolvesSeparateSubtitlesFoldersForVideoAndAudio() {
        val vidSubs = FileUtil.getVideoSubtitlesDirectory(ensureExists = false)
        val audSubs = FileUtil.getAudioSubtitlesDirectory(ensureExists = false)
        assertTrue(vidSubs.path.endsWith("/Download/BetterTube/Videos/Subtitles"))
        assertTrue(audSubs.path.endsWith("/Download/BetterTube/Audios/Subtitles"))
    }

    @Test
    fun taskFactory_enablesSubtitlesByDefaultForYouTubeAndMusic() {
        val ytInfo =
            VideoInfo(
                id = "yt_abc12345",
                title = "YouTube Sample",
                originalUrl = "https://www.youtube.com/watch?v=yt_abc12345",
                webpageUrl = "https://www.youtube.com/watch?v=yt_abc12345",
            )
        val ytTask =
            TaskFactory.createWithConfigurations(
                videoInfo = ytInfo,
                formatList = listOf(Format(formatId = "18", ext = "mp4", vcodec = "avc1", acodec = "mp4a")),
                videoClips = emptyList(),
                splitByChapter = false,
                newTitle = "",
                selectedSubtitles = emptyList(),
                selectedAutoCaptions = emptyList(),
            )
        assertTrue(ytTask.task.preferences.downloadSubtitle)
        assertTrue(ytTask.task.preferences.autoSubtitle)
        assertTrue(ytTask.task.preferences.keepSubtitle)

        val nonYtInfo =
            VideoInfo(
                id = "other_1",
                title = "Generic MP4",
                originalUrl = "https://cdn.example.com/clip.mp4",
                webpageUrl = "https://cdn.example.com/clip.mp4",
            )
        val nonYtTask =
            TaskFactory.createWithConfigurations(
                videoInfo = nonYtInfo,
                formatList = listOf(Format(formatId = "direct", ext = "mp4", vcodec = "avc1", acodec = "mp4a")),
                videoClips = emptyList(),
                splitByChapter = false,
                newTitle = "",
                selectedSubtitles = emptyList(),
                selectedAutoCaptions = emptyList(),
            )
        assertFalse(nonYtTask.task.preferences.downloadSubtitle)
    }

    // -------------------------------------------------------------------------
    // Issue 7: In-App Browser MediaSnifferEngine URL-change fix, filters, DOM metadata
    // -------------------------------------------------------------------------

    @Test
    fun mediaSnifferEngine_resetsTitleOnPageChangeAndPreservesOnSamePageFinish() {
        val engine = MediaSnifferEngine(CoroutineScope(SupervisorJob() + Dispatchers.Unconfined))

        engine.onPageStarted("https://site-a.example/watch/1")
        engine.onPageTitleUpdated("First Awesome Video")
        assertEquals("First Awesome Video", engine.currentPageTitle)

        // Calling onPageFinished must NOT clear title or poster.
        engine.onPageFinished("https://site-a.example/watch/1")
        assertEquals("First Awesome Video", engine.currentPageTitle)

        // Navigating to a new URL on same or different host MUST clear stale title.
        engine.onPageStarted("https://site-a.example/watch/2")
        assertEquals("", engine.currentPageTitle)
    }

    @Test
    fun mediaSnifferEngine_filtersAdsAndSegmentsAndEnrichesDomMetadata() {
        val engine = MediaSnifferEngine(CoroutineScope(SupervisorJob() + Dispatchers.Unconfined))
        engine.onPageStarted("https://videos.example.com/movie/42")

        assertTrue(engine.isJunkOrAdRequest("https://googleads.doubleclick.net/video.mp4"))
        assertTrue(engine.isJunkOrAdRequest("https://cdn.example.com/hls/seg-001.ts"))
        assertTrue(engine.isJunkOrAdRequest("https://cdn.example.com/dash/chunk-12.m4s"))
        assertFalse(engine.isJunkOrAdRequest("https://cdn.example.com/media/movie.mp4"))

        engine.registerDomMedia(
            mediaUrl = "https://cdn.example.com/media/movie.mp4",
            title = "My Real Movie Title",
            posterUrl = "https://cdn.example.com/thumbs/movie.jpg",
            durationSeconds = 125,
            mimeType = "video/mp4",
        )
        // Duplicate DOM registration should deduplicate cleanly.
        engine.registerDomMedia(
            mediaUrl = "https://cdn.example.com/media/movie.mp4",
            title = "My Real Movie Title",
            posterUrl = "https://cdn.example.com/thumbs/movie.jpg",
            durationSeconds = 125,
            mimeType = "video/mp4",
        )
        // Ad URL via registerDomMedia must be ignored.
        engine.registerDomMedia(
            mediaUrl = "https://doubleclick.net/ad.mp4",
            title = "Ad Clip",
        )

        val items = engine.detectedItems.value
        assertEquals(1, items.size)
        val item = items.first()
        assertEquals("My Real Movie Title", item.title)
        assertEquals("https://cdn.example.com/thumbs/movie.jpg", item.thumbnailUrl)
        assertEquals(125, item.durationSeconds)
        assertEquals("https://videos.example.com", item.originHeader)
    }

    @Test
    fun mediaSnifferEngine_inspectInterceptedRequestSkipsJunkSegments() {
        val engine = MediaSnifferEngine(CoroutineScope(SupervisorJob() + Dispatchers.Unconfined))
        engine.onPageStarted("https://videos.example.com/page")

        val adRequest = fakeWebResourceRequest("https://pagead.googlesyndication.com/clip.mp4")
        val tsRequest = fakeWebResourceRequest("https://cdn.example.com/stream/seg-004.ts")
        engine.inspectInterceptedRequest(adRequest)
        engine.inspectInterceptedRequest(tsRequest)

        assertTrue(engine.detectedItems.value.isEmpty())
    }

    @Test
    fun audioStreamCache_selectsBestAudioFormatPreservesHeadersAndBuildsLazyUri() {
        AudioStreamCache.clear()
        val info =
            VideoInfo(
                id = "song_99",
                title = "Night Drive",
                formats =
                    listOf(
                        Format(
                            formatId = "18",
                            ext = "mp4",
                            vcodec = "avc1",
                            acodec = "mp4a",
                            abr = 96.0,
                            url = "https://cdn.example.com/muxed.mp4",
                        ),
                        Format(
                            formatId = "251",
                            ext = "webm",
                            vcodec = "none",
                            acodec = "opus",
                            abr = 160.0,
                            url = "https://cdn.example.com/opus160.webm",
                            httpHeaders =
                                mapOf(
                                    "User-Agent" to "Mozilla/5.0",
                                    "Referer" to "https://music.youtube.com/",
                                ),
                        ),
                    ),
            )

        val resolved = AudioStreamCache.extractAudioStreamFromInfo(info)
        assertNotNull(resolved)
        assertEquals("https://cdn.example.com/opus160.webm", resolved?.url)
        assertEquals("Mozilla/5.0", resolved?.headers?.get("User-Agent"))
        assertEquals("https://music.youtube.com/", resolved?.headers?.get("Referer"))

        val watchUrl = "https://music.youtube.com/watch?v=song_99"
        AudioStreamCache.put(watchUrl, resolved!!.url, resolved.headers)
        assertEquals(resolved.url, AudioStreamCache.get(watchUrl)?.url)
        assertEquals(
            "Mozilla/5.0",
            AudioStreamCache.getHeadersForStreamUrl(resolved.url)["User-Agent"],
        )
        assertTrue(AudioStreamCache.buildLazyMusicUri(watchUrl).startsWith("btmusic://play?url="))
        val btMediaItem =
            BetterTubePlayerController.toMediaItem(
                MiniPlayerTrack(
                    id = "m1",
                    title = "Lazy Song",
                    sourceUri = AudioStreamCache.buildLazyMusicUri(watchUrl),
                )
            )
        assertEquals("btmusic", btMediaItem.localConfiguration?.uri?.scheme)
    }

    @Test
    fun playbackSession_exposesNextPrevCommandsAndSurvivesTaskRemovedWhilePlaying() {
        var currentIdx = 0
        var posMs = 1_000L
        var playing = true
        var playWhenReadyFlag = true
        val seekCalls = mutableListOf<Pair<Int, Long>>()

        val stubPlayer =
            object : Player by androidx.media3.common.ForwardingPlayer(
                object : SimpleBasePlayer(android.os.Looper.getMainLooper()) {
                    override fun getState(): State =
                        State.Builder()
                            .setAvailableCommands(
                                Player.Commands.Builder().add(Player.COMMAND_PLAY_PAUSE).build()
                            )
                            .setPlayWhenReady(playWhenReadyFlag, PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
                            .setPlaybackState(if (playing) Player.STATE_READY else Player.STATE_ENDED)
                            .setPlaylist(
                                listOf(
                                    MediaItemData.Builder("t1").build(),
                                    MediaItemData.Builder("t2").build(),
                                )
                            )
                            .setCurrentMediaItemIndex(currentIdx)
                            .setContentPositionMs(posMs)
                            .build()
                }
            ) {
                override fun getMediaItemCount(): Int = 2
                override fun getCurrentMediaItemIndex(): Int = currentIdx
                override fun getCurrentPosition(): Long = posMs
                override fun isPlaying(): Boolean = playing
                override fun getPlayWhenReady(): Boolean = playWhenReadyFlag
                override fun getPlaybackState(): Int = Player.STATE_READY
                override fun hasNextMediaItem(): Boolean = currentIdx < 1
                override fun hasPreviousMediaItem(): Boolean = currentIdx > 0
                override fun seekTo(positionMs: Long) {
                    posMs = positionMs
                    seekCalls += currentIdx to positionMs
                }
                override fun seekTo(mediaItemIndex: Int, positionMs: Long) {
                    currentIdx = mediaItemIndex
                    posMs = positionMs
                    seekCalls += mediaItemIndex to positionMs
                }
                override fun seekToNextMediaItem() {
                    currentIdx = (currentIdx + 1).coerceAtMost(1)
                    posMs = 0L
                }
                override fun seekToPreviousMediaItem() {
                    currentIdx = (currentIdx - 1).coerceAtLeast(0)
                    posMs = 0L
                }
                override fun play() {
                    playWhenReadyFlag = true
                    playing = true
                }
            }

        val sessionPlayer = PlaybackSessionPlayer(stubPlayer)
        assertTrue(sessionPlayer.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT))
        assertTrue(sessionPlayer.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS))
        assertTrue(sessionPlayer.isCommandAvailable(Player.COMMAND_PLAY_PAUSE))
        assertTrue(sessionPlayer.availableCommands.contains(Player.COMMAND_SEEK_TO_NEXT))
        assertTrue(sessionPlayer.availableCommands.contains(Player.COMMAND_SEEK_TO_PREVIOUS))

        // Task removed while playing must keep service alive
        assertTrue(BetterTubePlaybackService.shouldKeepServiceAliveOnTaskRemoved(stubPlayer))

        // Next moves 0 -> 1, wrapping cleanly from 1 -> 0
        sessionPlayer.seekToNextMediaItem()
        assertEquals(1, currentIdx)
        sessionPlayer.seekToNextMediaItem()
        assertEquals(0, currentIdx)

        // Prev at >4s restarts current track; <=4s goes to previous/last
        posMs = 8_000L
        sessionPlayer.seekToPreviousMediaItem()
        assertEquals(0L, posMs)
        assertEquals(0, currentIdx)

        posMs = 500L
        sessionPlayer.seekToPreviousMediaItem()
        assertEquals(1, currentIdx)

        // Stopped/paused player allows service shutdown on task removal
        playing = false
        playWhenReadyFlag = false
        assertFalse(BetterTubePlaybackService.shouldKeepServiceAliveOnTaskRemoved(stubPlayer))
    }

    @Config(sdk = [36], qualifiers = "w412dp-h915dp-xxhdpi")
    @Test
    fun searchTabHero_rendersMinimalistHomeWithMosaicBackdropAndLogo() {
        var submitClicks = 0
        composeRule.setContent {
            BetterTubeTheme(darkTheme = true) {
                SearchTabScreen(
                    query = "",
                    searchState = SearchUiState.Idle,
                    clipboardBannerUrl = null,
                    onQueryChange = {},
                    onSubmitQuery = { submitClicks++ },
                    onClearSearch = {},
                    onDismissClipboardBanner = {},
                    onAcceptClipboardBanner = {},
                    onVideoClick = {},
                    onRetrySearch = {},
                    isSearchActive = false,
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("search_hero_backdrop").assertIsDisplayed()
        composeRule.onNodeWithTag("search_hero_mascot").assertIsDisplayed()
        composeRule.onNodeWithTag("search_input_field").assertIsDisplayed()
        composeRule.onNodeWithTag("search_submit_button").assertIsDisplayed().performClick()
        assertEquals(1, submitClicks)
    }

    private fun fakeWebResourceRequest(url: String): WebResourceRequest =
        object : WebResourceRequest {
            override fun getUrl(): Uri = Uri.parse(url)
            override fun isForMainFrame(): Boolean = false
            override fun isRedirect(): Boolean = false
            override fun hasGesture(): Boolean = false
            override fun getMethod(): String = "GET"
            override fun getRequestHeaders(): MutableMap<String, String> = mutableMapOf()
        }
}
