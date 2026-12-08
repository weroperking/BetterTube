package com.bettertube.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.bettertube.app.App
import com.bettertube.app.util.DownloadUtil
import com.bettertube.app.util.FastExtractResult
import com.bettertube.app.util.FastMediaExtractor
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
@Config(sdk = [34], application = Application::class)
class YouTubeMusicFixTests {

    @Before
    fun setup() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        App.context = app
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
}
