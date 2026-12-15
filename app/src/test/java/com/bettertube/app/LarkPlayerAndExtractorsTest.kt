package com.bettertube.app

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bettertube.app.data.PlatformId
import com.bettertube.app.ui.components.InternalMediaViewerDialog
import com.bettertube.app.ui.components.MediaViewerItem
import com.bettertube.app.ui.components.platformIconRes
import com.bettertube.app.ui.theme.BetterTubeTheme
import com.bettertube.app.util.FastMediaExtractor
import com.bettertube.app.util.FastSocialExtractors
import com.bettertube.app.util.Format
import com.bettertube.app.util.MediaItemCategory
import com.bettertube.app.util.VideoInfo
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class LarkPlayerAndExtractorsTest {

    @get:Rule val composeTestRule = createComposeRule()

    @Test
    fun decodeHtmlEntities_decodesHexAndDecimalEntitiesCorrectly() {
        // Hex entities from user's bug report: &#xb7; (middle dot ·), &#x627; (Arabic alef ا), &#x645; (Arabic meem م)
        val rawTitle = "39K views &#xb7; 2.6K reactions | &#x645;&#x627; (MP4)"
        val decoded = FastMediaExtractor.decodeHtmlEntities(rawTitle)
        assertEquals("39K views · 2.6K reactions | ما (MP4)", decoded)

        // Decimal & named entities
        val rawNamed = "Tom &amp; Jerry &lt;&gt; &quot;Fun&quot; &apos;Night&apos; &#8212; Show"
        val decodedNamed = FastMediaExtractor.decodeHtmlEntities(rawNamed)
        assertEquals("Tom & Jerry <> \"Fun\" 'Night' — Show", decodedNamed)
    }

    @Test
    fun platformIconRes_resolvesNonZeroDrawableForAll28Platforms() {
        val allPlatforms = PlatformId.entries
        assertEquals(28, allPlatforms.size)

        allPlatforms.forEach { platformId ->
            val iconRes = platformIconRes(platformId)
            assertTrue(
                "Expected non-zero drawable resource for platform ${platformId.name}",
                iconRes != 0,
            )
        }
    }

    @Test
    fun pinterestVideoPinDetection_identifiesVideoPinAndDistinguishesFromImage() {
        val videoHtml =
            """
            <html>
            <head>
              <meta property="og:video" content="https://v1.pinimg.com/videos/mc/720p/123.mp4" />
            </head>
            <body>
              <script id="__PWS_DATA__" type="application/json">{"props": {"video": "v1.pinimg.com/videos/mc/720p/123.mp4"}}</script>
            </body>
            </html>
            """.trimIndent()
        assertTrue(FastSocialExtractors.looksLikePinterestVideoPin(null, videoHtml))

        val hlsHtml =
            """
            <html><body>"video_list": {"V_HLS": {"url": "https://v1.pinimg.com/videos/hls/exp.m3u8"}}</body></html>
            """.trimIndent()
        assertTrue(FastSocialExtractors.looksLikePinterestVideoPin(null, hlsHtml))

        val pureImageHtml =
            """
            <html>
            <head>
              <meta property="og:image" content="https://i.pinimg.com/originals/abc.jpg" />
            </head>
            <body><div>Static image pin</div></body>
            </html>
            """.trimIndent()
        assertFalse(FastSocialExtractors.looksLikePinterestVideoPin(null, pureImageHtml))
    }

    @Test
    fun youtubeMusicDirectSpecResolution_acceptsMusicDomain() {
        val testInfo =
            VideoInfo(
                id = "ytm123",
                title = "Awesome Track",
                formats =
                    listOf(
                        Format(
                            formatId = "140",
                            url = "https://rr---sn.googlevideo.com/videoplayback?source=youtube&itag=140",
                            ext = "m4a",
                            vcodec = "none",
                            acodec = "mp4a.40.2",
                            abr = 128.0,
                        ),
                        Format(
                            formatId = "251",
                            url = "https://rr---sn.googlevideo.com/videoplayback?source=youtube&itag=251",
                            ext = "webm",
                            vcodec = "none",
                            acodec = "opus",
                            abr = 160.0,
                        ),
                    ),
                originalUrl = "https://music.youtube.com/watch?v=ytm123",
            )

        val directSpec =
            FastMediaExtractor.resolveDirectDownloadSpec(
                info = testInfo,
                isAudioOnly = true,
                desiredAudioExt = "m4a",
                maxVideoHeight = 1080,
            )
        assertNotNull("Expected non-null direct download spec for music.youtube.com", directSpec)
        assertEquals("m4a", directSpec?.fileExtension)
        assertTrue(directSpec?.mediaUrl?.contains("itag=140") == true)

        val directMp3Spec =
            FastMediaExtractor.resolveDirectDownloadSpec(
                info = testInfo,
                isAudioOnly = true,
                desiredAudioExt = "mp3",
                maxVideoHeight = 1080,
            )
        assertNotNull("Expected non-null direct download spec for mp3 transcode", directMp3Spec)
        assertEquals("mp3", directMp3Spec?.fileExtension)
    }

    @Test
    fun larkPlayerControls_rendersWideViewLockAndSettingsButtons() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tmpDir = File(context.cacheDir, "lark_test").apply { mkdirs() }
        val dummyVideo = File(tmpDir, "test_vid.mp4").apply { writeBytes(ByteArray(0)) }

        val items =
            listOf(
                MediaViewerItem(
                    id = "v1",
                    mediaPath = dummyVideo.absolutePath,
                    title = "BetterTube Lark Player Design Demo",
                    subtitle = "1080p FHD · 60fps",
                    category = MediaItemCategory.Video,
                )
            )

        composeTestRule.setContent {
            BetterTubeTheme(darkTheme = true) {
                InternalMediaViewerDialog(
                    items = items,
                    initialIndex = 0,
                    onDismiss = {},
                )
            }
        }
        composeTestRule.waitForIdle()

        // Core Player tags
        composeTestRule.onNodeWithTag("media_viewer_pager").assertIsDisplayed()
        composeTestRule.onNodeWithTag("player_play_pause_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("player_seek_slider").assertIsDisplayed()
        composeTestRule.onNodeWithTag("player_wide_view_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("player_speed_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("player_lock_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("player_settings_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("player_rewind_10_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("player_forward_10_button").assertIsDisplayed()

        // Test Wide View button tap cycles aspect mode
        composeTestRule.onNodeWithTag("player_wide_view_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Wide Fill", useUnmergedTree = true).assertIsDisplayed()

        // Test Screen Lock mode
        composeTestRule.onNodeWithTag("player_lock_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("player_unlock_button").assertIsDisplayed()

        // Unlock
        composeTestRule.onNodeWithTag("player_unlock_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("player_lock_button").assertIsDisplayed()
    }
}
