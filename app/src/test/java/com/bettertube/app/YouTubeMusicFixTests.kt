package com.bettertube.app

import android.app.Application
import android.net.Uri
import androidx.compose.ui.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.bettertube.app.ui.components.player.LarkPalette
import com.bettertube.app.ui.theme.BetterTubeColors
import com.bettertube.app.util.BrokenSiteReportUtil
import com.bettertube.app.util.DownloadUtil
import com.bettertube.app.util.FastExtractResult
import com.bettertube.app.util.FastMediaExtractor
import com.bettertube.app.util.FileUtil.getCookiesFile
import com.bettertube.app.util.MediaItemCategory
import com.bettertube.app.util.MediaLibraryActions
import com.bettertube.app.util.PreferenceUtil.updateBoolean
import com.bettertube.app.util.PreferenceUtil.updateString
import com.bettertube.app.util.YOUTUBE_DATA_SYNC_ID
import com.bettertube.app.util.YOUTUBE_SIGNED_IN
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class YouTubeMusicFixTests {

    @Before
    fun setup() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        App.context = app
        App.applicationScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob())
        runCatching { com.tencent.mmkv.MMKV.initialize(app) }
    }

    @Test
    fun youtubeMusic_isRecognizedAsYouTubeAndDedicatedSocialHost() {
        val musicUrl = "https://music.youtube.com/watch?v=-1MsBC6Ecw8&si=lObgEBqvipma5Jgz&drli=1"
        assertTrue(FastMediaExtractor.isLikelyYouTubeUrl(musicUrl))
        assertTrue(FastMediaExtractor.isDedicatedSocialFastHost(musicUrl))

        val regularYtUrl = "https://www.youtube.com/watch?v=GwSSrwryxN0"
        assertTrue(FastMediaExtractor.isLikelyYouTubeUrl(regularYtUrl))
        assertTrue(FastMediaExtractor.isDedicatedSocialFastHost(regularYtUrl))
    }

    @Test
    fun playlistDetector_ignoresRadioAndMixListsOnWatchUrls() {
        val singleMusicUrl = "https://music.youtube.com/watch?v=-1MsBC6Ecw8&si=lObgEBqvipma5Jgz&drli=1"
        assertFalse(FastMediaExtractor.isLikelyPlaylistOrFeedUrl(singleMusicUrl))

        val radioMixUrl = "https://music.youtube.com/watch?v=-1MsBC6Ecw8&list=RDAMVM-1MsBC6Ecw8"
        assertFalse("Algorithmic radio mix on watch URL must be treated as single track", FastMediaExtractor.isLikelyPlaylistOrFeedUrl(radioMixUrl))

        val genuinePlaylistUrl = "https://music.youtube.com/playlist?list=PL1234567890ABCDEF"
        assertTrue(FastMediaExtractor.isLikelyPlaylistOrFeedUrl(genuinePlaylistUrl))
    }

    @Test
    fun youtubeMusic_neverFallsBackToGenericImageGallery() = runBlocking {
        val musicUrl = "https://music.youtube.com/watch?v=-1MsBC6Ecw8&si=lObgEBqvipma5Jgz&drli=1"
        val fallbackResult = FastMediaExtractor.extractFallbackAfterYtDlpFailure(musicUrl)
        assertFalse(
            "YouTube Music URLs must NEVER fall back to generic web image gallery",
            fallbackResult is FastExtractResult.Gallery,
        )
    }

    @Test
    fun fastExtractBeforeYtDlp_returnsSingleInfoForYouTubeMusicTrack() = runBlocking {
        val musicUrl = "https://music.youtube.com/watch?v=-1MsBC6Ecw8&si=lObgEBqvipma5Jgz&drli=1"
        val result = FastMediaExtractor.tryFastExtractBeforeYtDlp(musicUrl)
        assertTrue("Expected SingleInfo for YouTube Music track, got: $result", result is FastExtractResult.SingleInfo)
        val info = (result as FastExtractResult.SingleInfo).info
        assertEquals("-1MsBC6Ecw8", info.id)
        assertTrue(info.title.contains("Greed", ignoreCase = true))
        assertNotNull(info.thumbnail)
        assertTrue(info.formats.orEmpty().isNotEmpty())
        assertTrue("Should have audio formats", info.formats.orEmpty().any { it.isAudioOnly() })
        assertTrue("Should have video formats", info.formats.orEmpty().any { it.containsVideo() })
    }

    @Test
    fun buildYouTubeExtractorArgs_usesMobileClientsForYouTubeMusic() {
        val musicUrl = "https://music.youtube.com/watch?v=-1MsBC6Ecw8"
        val musicArgs = DownloadUtil.buildYouTubeExtractorArgs(musicUrl, skipTranslatedSubs = false, forInfoFetch = false)
        assertNotNull(musicArgs)
        assertTrue("Must include android_music for music.youtube.com", musicArgs!!.contains("android_music"))

        val regularUrl = "https://www.youtube.com/watch?v=GwSSrwryxN0"
        val regArgs = DownloadUtil.buildYouTubeExtractorArgs(regularUrl, skipTranslatedSubs = false, forInfoFetch = false)
        assertNotNull(regArgs)
        assertTrue("Must include android client for youtube.com", regArgs!!.contains("player_client=android,ios,web"))

        val overrideArgs = DownloadUtil.buildYouTubeExtractorArgs(musicUrl, skipTranslatedSubs = false, forInfoFetch = false, playerClientOverride = "android_music,android")
        assertNotNull(overrideArgs)
        assertTrue(overrideArgs!!.contains("player_client=android_music,android"))
    }

    @Test
    fun formatUserFriendlyError_returnsSessionVerifyWhenSignedInOnYouTube() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        YOUTUBE_SIGNED_IN.updateBoolean(true)
        val ytUrl = "https://www.youtube.com/watch?v=GwSSrwryxN0"
        val errorMsg = "ERROR: Sign in to confirm you’re not a bot. Use --cookies-from-browser or --cookies for the authentication."
        val friendly = BrokenSiteReportUtil.formatUserFriendlyError(app, errorMsg, isDownload = false, url = ytUrl)
        assertEquals(app.getString(R.string.error_youtube_session_verify), friendly)
    }

    @Test
    fun larkPalette_matchesBetterTubeStandardOledAndAccent() {
        assertEquals(BetterTubeColors.Accent, LarkPalette.AccentOrange)
        assertEquals(BetterTubeColors.AccentSecondary, LarkPalette.AudioGoldTitle)
        assertEquals(Color(0xFF000000), LarkPalette.AudioGradientBottom)
        assertEquals(Color(0xFF121214), LarkPalette.SheetBackground)
        assertEquals(Color(0xFF1C1C1F), LarkPalette.SheetSurface)
        assertEquals(Color(0xFF28282C), LarkPalette.SheetBorder)
    }

    @Test
    fun buildYouTubeExtractorArgs_signedInAppendsTvClientAndDataSyncId() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val cookiesFile = app.getCookiesFile()
        cookiesFile.parentFile?.mkdirs()
        cookiesFile.writeText("# Netscape HTTP Cookie File\n.youtube.com\tTRUE\t/\tTRUE\t2147483647\tSID\tTEST_SID\n")
        try {
            YOUTUBE_SIGNED_IN.updateBoolean(true)
            YOUTUBE_DATA_SYNC_ID.updateString("TEST_SYNC_ID_XYZ")

            val url = "https://www.youtube.com/watch?v=GwSSrwryxN0"
            val args = DownloadUtil.buildYouTubeExtractorArgs(url, skipTranslatedSubs = false, forInfoFetch = false)
            assertNotNull(args)
            assertTrue("Expected tv,mweb,web in args when signed in", args!!.contains("player_client=tv,mweb,web"))
            assertTrue("Expected data_sync_id in args", args.contains("data_sync_id=TEST_SYNC_ID_XYZ"))
        } finally {
            cookiesFile.delete()
            YOUTUBE_SIGNED_IN.updateBoolean(false)
            YOUTUBE_DATA_SYNC_ID.updateString("")
        }
    }

    @Test
    fun vaultImportTrueMove_deletesDirectFileSource() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val dummyFile = File(app.cacheDir, "test_audio_vault_move_${System.currentTimeMillis()}.mp3")
        dummyFile.writeBytes(ByteArray(1024) { 0x55.toByte() })
        assertTrue("Dummy source file must exist before import", dummyFile.exists())

        val outcome = MediaLibraryActions.importMediaIntoVault(
            context = app,
            uris = listOf(Uri.fromFile(dummyFile)),
            category = MediaItemCategory.Music,
        )

        assertEquals("Expected 1 imported item", 1, outcome.importedCount)
        assertEquals("Expected 1 file deleted directly", 1, outcome.deletedDirectlyCount)
        assertFalse("Original source file must be deleted from original location", dummyFile.exists())
    }
}
