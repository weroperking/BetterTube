package com.bettertube.app

import android.app.Application
import android.util.Base64
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import com.bettertube.app.data.PlatformCatalog
import com.bettertube.app.data.PlatformId
import com.bettertube.app.ui.page.download.MorePlatformsTab
import com.bettertube.app.ui.page.settings.AboutScreen
import com.bettertube.app.ui.page.settings.CreditsScreen
import com.bettertube.app.ui.theme.BetterTubeTheme
import com.bettertube.app.util.FastCommunityExtractors
import com.bettertube.app.util.FastExtractResult
import com.bettertube.app.util.FastLiveAndVideoExtractors
import com.bettertube.app.util.FastMediaExtractor
import com.bettertube.app.util.FastShortFormExtractors
import com.bettertube.app.util.Format
import com.bettertube.app.util.HeadlessWebViewExtractor
import com.bettertube.app.util.UpdateUtil
import com.bettertube.app.util.VideoInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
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
class NativePlatformExtractorsTest {

    @get:Rule val composeTestRule = createComposeRule()

    @Test
    fun parseHlsMasterBody_extractsVideoVariantsAndAudioOnly() {
        val m3u8 =
            """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=6200000,RESOLUTION=1920x1080,FRAME-RATE=60.0,NAME="1080p60"
            chunked/index-dvr.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=2400000,RESOLUTION=1280x720,FRAME-RATE=30.0
            720p30/index-dvr.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=160000,VIDEO="audio_only",NAME="audio_only"
            audio_only/index-dvr.m3u8
            """.trimIndent()

        val formats =
            FastLiveAndVideoExtractors.parseHlsMasterBody(
                masterUrl = "https://usher.ttvnw.net/vod/12345.m3u8",
                playlistBody = m3u8,
                referer = "https://www.twitch.tv/",
            )

        assertEquals(3, formats.size)
        assertEquals(1080, formats[0].height?.toInt())
        assertEquals("https://usher.ttvnw.net/vod/chunked/index-dvr.m3u8", formats[0].url)
        assertEquals("m3u8_native", formats[0].protocol)
        val audioOnly = formats.first { it.vcodec == "none" }
        assertEquals("m4a", audioOnly.ext)
        assertEquals("Audio Only", audioOnly.formatNote)
    }

    @Test
    fun parseTwitchClipJson_buildsSignedMp4Formats() {
        val clipJson =
            JSONObject(
                """
                {
                  "id": "clip-123",
                  "title": "Epic Play",
                  "durationSeconds": 28,
                  "thumbnailURL": "https://clips-media-assets2.twitch.tv/thumb.jpg",
                  "broadcaster": {"displayName": "StreamerOne"},
                  "playbackAccessToken": {"signature": "sigabc", "value": "{\"clip\":1}"},
                  "videoQualities": [
                    {"quality": "1080", "frameRate": 60, "sourceURL": "https://clips-media-assets2.twitch.tv/1080.mp4"},
                    {"quality": "720", "frameRate": 30, "sourceURL": "https://clips-media-assets2.twitch.tv/720.mp4"}
                  ]
                }
                """.trimIndent()
            )
        val info = FastLiveAndVideoExtractors.parseTwitchClipJson("https://clips.twitch.tv/EpicPlay", "EpicPlay", clipJson)
        assertNotNull(info)
        assertEquals("Epic Play", info!!.title)
        assertEquals("StreamerOne", info.uploader)
        assertEquals(2, info.formats!!.size)
        assertTrue(info.formats!![0].url!!.contains("sig=sigabc"))
        assertTrue(info.formats!![0].url!!.contains("token="))
    }

    @Test
    fun vimeo_extractsHashAndParsesProgressivePlusHlsAndLiveFlag() {
        val (id, hash) = FastLiveAndVideoExtractors.extractVimeoIdAndHash("https://vimeo.com/987654321/abcdef1234")!!
        assertEquals("987654321", id)
        assertEquals("abcdef1234", hash)

        val configJson =
            JSONObject(
                """
                {
                  "video": {
                    "title": "Vimeo Live Session",
                    "duration": 180,
                    "live_event": {"id": 42},
                    "owner": {"name": "Creative Studio"},
                    "thumbs": {"1280": "https://i.vimeocdn.com/video/thumb_1280.jpg"}
                  },
                  "request": {
                    "files": {
                      "progressive": [
                        {"url": "https://vod-progressive.akamaized.net/1080.mp4", "height": 1080, "width": 1920, "quality": "1080p", "fps": 60}
                      ],
                      "hls": {
                        "default_cdn": "akfire_interconnect_quic",
                        "cdns": {
                          "akfire_interconnect_quic": {"url": "https://skyfire.vimeocdn.com/live/master.m3u8"}
                        }
                      }
                    }
                  }
                }
                """.trimIndent()
            )
        val info = FastLiveAndVideoExtractors.parseVimeoConfigJson("https://vimeo.com/987654321", id, configJson)!!
        assertEquals("Vimeo Live Session", info.title)
        assertEquals("is_live", info.liveStatus)
        assertEquals(2, info.formats!!.size)
        assertTrue(info.formats!!.any { it.url == "https://skyfire.vimeocdn.com/live/master.m3u8" })
    }

    @Test
    fun dailymotion_parsesIdAndLiveMetadata() {
        assertEquals("x8abc12", FastLiveAndVideoExtractors.extractDailymotionId("https://dai.ly/x8abc12"))
        assertEquals("x9xyz99", FastLiveAndVideoExtractors.extractDailymotionId("https://www.dailymotion.com/video/x9xyz99?playlist=abc"))

        val meta =
            JSONObject(
                """
                {
                  "title": "Live News",
                  "mode": "live",
                  "duration": 0,
                  "owner": {"screenname": "NewsNetwork"},
                  "posters": {"720": "https://s2.dmcdn.net/v/poster720.jpg"},
                  "qualities": {
                    "720": [{"type": "application/x-mpegURL", "url": "https://www.dailymotion.com/cdn/live/720.m3u8"}],
                    "480": [{"type": "video/mp4", "url": "https://proxy.dmcdn.net/480.mp4"}]
                  }
                }
                """.trimIndent()
            )
        val info = FastLiveAndVideoExtractors.parseDailymotionMetadata("https://www.dailymotion.com/video/x9xyz99", "x9xyz99", meta)!!
        assertEquals("is_live", info.liveStatus)
        assertEquals("NewsNetwork", info.uploader)
        assertEquals(2, info.formats!!.size)
    }

    @Test
    fun castrAndNativeEmbedDetection_worksForLiveStreamsAndIframes() {
        val pageHtml =
            """
            <html><body>
              <iframe src="https://player.castr.com/live_abc123?autoplay=1"></iframe>
            </body></html>
            """.trimIndent()
        assertEquals(
            "https://player.castr.com/live_abc123?autoplay=1",
            FastLiveAndVideoExtractors.findNativeEmbedIframeUrl(pageHtml),
        )

        val castrHtml =
            """
            <html>
              <meta property="og:title" content="Church Sunday Live" />
              <script>const src = "https://stream.castr.io/live_abc/index.m3u8";</script>
            </html>
            """.trimIndent()
        val castrInfo = FastLiveAndVideoExtractors.parseCastrHtml("https://player.castr.com/live_abc123", castrHtml)!!
        assertEquals("Church Sunday Live", castrInfo.title)
        assertEquals("is_live", castrInfo.liveStatus)
        assertEquals("https://stream.castr.io/live_abc/index.m3u8", castrInfo.formats!![0].url)
    }

    @Test
    fun kickRumbleStreamable_parseNativeApiJsonCleanly() {
        val kickChannel =
            JSONObject(
                """
                {
                  "playback_url": "https://fa723fc1b171.us-west-2.playback.live-video.net/api/video/v1/live.m3u8",
                  "user": {"username": "KickHost"},
                  "livestream": {"session_title": "Live Gaming", "thumbnail": {"url": "https://images.kick.com/thumb.jpg"}}
                }
                """.trimIndent()
            )
        val kickInfo = FastLiveAndVideoExtractors.parseKickChannelJson("https://kick.com/kickhost", "kickhost", kickChannel)!!
        assertEquals("Live Gaming", kickInfo.title)
        assertEquals("is_live", kickInfo.liveStatus)

        val rumbleJson =
            JSONObject(
                """
                {
                  "title": "Rumble Podcast",
                  "duration": 640,
                  "author": {"name": "Host"},
                  "ua": {
                    "mp4": {"1080": {"url": "https://sp.rmbl.ws/video1080.mp4", "meta": {"w": 1920, "h": 1080, "size": 50000000}}}
                  }
                }
                """.trimIndent()
            )
        val rumbleInfo = FastLiveAndVideoExtractors.parseRumbleEmbedJson("https://rumble.com/embed/v12345", "v12345", rumbleJson)!!
        assertEquals("Rumble Podcast", rumbleInfo.title)
        assertEquals("https://sp.rmbl.ws/video1080.mp4", rumbleInfo.formats!![0].url)

        val streamableJson =
            JSONObject(
                """
                {
                  "title": "Short Clip",
                  "duration": 15.5,
                  "thumbnail_url": "//cdn-cf-east.streamable.com/image/abc.jpg",
                  "files": {
                    "mp4": {"url": "https://cdn-cf-east.streamable.com/video/mp4/abc.mp4", "width": 1280, "height": 720, "size": 2500000}
                  }
                }
                """.trimIndent()
            )
        val streamableInfo = FastLiveAndVideoExtractors.parseStreamableJson("https://streamable.com/abc", "abc", streamableJson)!!
        assertEquals("https://cdn-cf-east.streamable.com/image/abc.jpg", streamableInfo.thumbnail)
        assertEquals(720, streamableInfo.formats!![0].height?.toInt())
    }

    @Test
    fun bandcampAndMixcloud_parseTracksAlbumsAndXorStream() {
        val singleTrackHtml =
            """
            <div data-tralbum='{"artist":"Synth Artist","current":{"title":"Night Drive"},"trackinfo":[{"track_id":99,"title":"Night Drive","duration":210.5,"file":{"mp3-128":"https://t4.bcbits.com/stream/123"}}]}'></div>
            """.trimIndent()
        val singleResult = FastCommunityExtractors.parseBandcampHtml("https://artist.bandcamp.com/track/night-drive", singleTrackHtml)
        assertTrue(singleResult is FastExtractResult.SingleInfo)
        val trackInfo = (singleResult as FastExtractResult.SingleInfo).info
        assertEquals("Night Drive", trackInfo.title)
        assertEquals("https://t4.bcbits.com/stream/123", trackInfo.formats!![0].url)

        val albumHtml =
            """
            <div data-tralbum='{"artist":"Synth Artist","current":{"title":"Full LP"},"trackinfo":[{"track_id":1,"title":"Intro","duration":90,"title_link":"/track/intro"},{"track_id":2,"title":"Outro","duration":120,"title_link":"/track/outro"}]}'></div>
            """.trimIndent()
        val albumResult = FastCommunityExtractors.parseBandcampHtml("https://artist.bandcamp.com/album/full-lp", albumHtml)
        assertTrue(albumResult is FastExtractResult.Playlist)
        assertEquals(2, (albumResult as FastExtractResult.Playlist).result.entries?.size)

        // Mixcloud XOR decode roundtrip check
        val plainUrl = "https://stream1.mixcloud.com/c/m4a/64/a/b/c.m4a"
        val key = "IFYOUWANTTHEMIXCASSETTEYOUHAVETOTRACKITDOWN".toByteArray(Charsets.UTF_8)
        val plainBytes = plainUrl.toByteArray(Charsets.UTF_8)
        val xored = ByteArray(plainBytes.size) { idx -> (plainBytes[idx].toInt() xor key[idx % key.size].toInt()).toByte() }
        val encoded = Base64.encodeToString(xored, Base64.NO_WRAP)
        assertEquals(plainUrl, FastCommunityExtractors.xorDecodeMixcloudUrl(encoded))
    }

    @Test
    fun bilibiliVkTelegramPeriscopeTumblr_parseMediaFormatsAndGalleries() {
        val biliData =
            JSONObject(
                """
                {
                  "dash": {
                    "video": [{"id": 80, "baseUrl": "https://upos.bilivideo.com/v1080.m4s", "width": 1920, "height": 1080, "codecs": "avc1"}],
                    "audio": [{"id": 30280, "baseUrl": "https://upos.bilivideo.com/a192.m4s", "bandwidth": 192000}]
                  }
                }
                """.trimIndent()
            )
        val biliFormats = mutableListOf<Format>()
        FastCommunityExtractors.parseBilibiliPlayDataFormats(biliData, biliFormats)
        assertEquals(2, biliFormats.size)
        assertEquals(1080, biliFormats[0].height?.toInt())

        val vkHtml = """{"md_title":"VK Highlight","url1080":"https:\/\/vkvd.mycdn.me\/1080.mp4","hls":"https:\/\/vkvd.mycdn.me\/hls.m3u8"}"""
        val vkInfo = FastCommunityExtractors.parseVkVideoHtml("https://vkvideo.ru/video-1_2", "-1_2", vkHtml)!!
        assertEquals("VK Highlight", vkInfo.title)
        assertEquals(2, vkInfo.formats!!.size)

        val tgHtml =
            """
            <div class="tgme_widget_message_author"><span>NewsChannel</span></div>
            <div class="tgme_widget_message_text">Breaking clip</div>
            <video src="https://cdn4.telegram-cdn.org/file/video.mp4" poster="https://cdn4.telegram-cdn.org/file/thumb.jpg"></video>
            """.trimIndent()
        val tgRes = FastCommunityExtractors.parseTelegramPostHtml("https://t.me/newschannel/42", tgHtml)
        assertTrue(tgRes is FastExtractResult.SingleInfo)
        assertEquals("NewsChannel", (tgRes as FastExtractResult.SingleInfo).info.uploader)

        val pscpJson =
            JSONObject(
                """
                {
                  "https_hls_url": "https://prod-fastly.pscp.tv/live/master.m3u8",
                  "broadcast": {"status": "Live AMA", "user_display_name": "HostUser", "state": "RUNNING"}
                }
                """.trimIndent()
            )
        val pscpInfo = FastCommunityExtractors.parsePeriscopeJson("https://www.pscp.tv/w/1234567890", "1234567890", pscpJson)!!
        assertEquals("is_live", pscpInfo.liveStatus)

        val tumblrHtml =
            """
            <meta property="og:title" content="Cool Motion" />
            <video src="https://va.media.tumblr.com/tumblr_xyz123_720.mp4"></video>
            """.trimIndent()
        val tumblrRes = FastCommunityExtractors.parseTumblrHtml("https://blog.tumblr.com/post/123", tumblrHtml)
        assertTrue(tumblrRes is FastExtractResult.SingleInfo)
    }

    @Test
    fun fastHostRoutingAndHlsDirectSpecAndTurboWebViewFilter_workTogether() {
        val nativeUrls =
            listOf(
                "https://www.twitch.tv/videos/12345",
                "https://vimeo.com/12345678",
                "https://dai.ly/x8abcde",
                "https://player.castr.com/live_abc",
                "https://kick.com/streamer",
                "https://rumble.com/v1234-test.html",
                "https://www.bilibili.com/video/BV1xx411c7mD",
                "https://b23.tv/abc123",
                "https://vkvideo.ru/video-123_456",
                "https://streamable.com/abcde",
                "https://artist.bandcamp.com/album/test",
                "https://www.mixcloud.com/user/show/",
                "https://t.me/channel/100",
                "https://user.tumblr.com/post/999",
                "https://www.pscp.tv/w/1YqKDqAbCdEx",
            )
        nativeUrls.forEach { url ->
            assertTrue("Expected fast host route for $url", FastMediaExtractor.isDedicatedSocialFastHost(url))
        }

        val hlsOnlyVideo =
            VideoInfo(
                id = "live1",
                title = "Twitch Live",
                extractorKey = "Twitch",
                webpageUrl = "https://www.twitch.tv/test",
                formats =
                    listOf(
                        Format(
                            formatId = "hls_1080",
                            ext = "mp4",
                            protocol = "m3u8_native",
                            height = 1080.0,
                            url = "https://usher.ttvnw.net/api/channel/hls/test.m3u8",
                            vcodec = "avc1",
                            acodec = "mp4a",
                        )
                    ),
            )
        val directHlsSpec =
            FastMediaExtractor.resolveDirectDownloadSpec(
                info = hlsOnlyVideo,
                isAudioOnly = false,
                maxVideoHeight = 1080,
            )
        assertNotNull(directHlsSpec)
        assertEquals("m3u8", directHlsSpec!!.fileExtension)

        assertTrue(
            HeadlessWebViewExtractor.shouldBlockNonMediaSubresource(
                url = "https://securepubads.g.doubleclick.net/gampad/ads",
                isMainFrame = false,
                videoOnly = true,
            )
        )
        assertTrue(
            HeadlessWebViewExtractor.shouldBlockNonMediaSubresource(
                url = "https://cdn.example.com/styles/app.css",
                isMainFrame = false,
                videoOnly = true,
            )
        )
        assertFalse(
            HeadlessWebViewExtractor.shouldBlockNonMediaSubresource(
                url = "https://usher.ttvnw.net/api/channel/hls/stream.m3u8",
                isMainFrame = false,
                videoOnly = true,
            )
        )
        assertTrue(HeadlessWebViewExtractor.isLikelyMediaVideoUrl("https://stream.castr.io/live_1/index.m3u8"))
        assertTrue(HeadlessWebViewExtractor.isLikelyMediaVideoUrl("https://sp.rmbl.ws/s8/2/demo.mp4"))
    }

    @Test
    fun creditsScreen_removesSealAndDisplaysCompliantAttributions() {
        composeTestRule.setContent {
            BetterTubeTheme(darkTheme = true) {
                CreditsScreen(onNavigateBack = {})
            }
        }
        composeTestRule.onNodeWithText("Seal").assertDoesNotExist()
        composeTestRule.onNodeWithText("yt-dlp").assertIsDisplayed()
        composeTestRule.onNodeWithText("youtubedl-android").assertIsDisplayed()
        composeTestRule.onNodeWithText("FFmpeg").assertIsDisplayed()
        composeTestRule.onNode(hasScrollAction()).performScrollToNode(hasText("AndroidX Media3 (ExoPlayer)"))
        composeTestRule.onNodeWithText("AndroidX Media3 (ExoPlayer)").assertIsDisplayed()
    }

    @Test
    fun aboutScreen_rendersNativeEngineCardAndInteractiveUpdateControls() {
        var checkClicks = 0
        var ytdlpClicks = 0
        composeTestRule.setContent {
            BetterTubeTheme(darkTheme = true) {
                AboutScreen(
                    updateCheckResult = UpdateUtil.UpdateCheckResult.UpToDate("1.2.3"),
                    ytDlpVersion = "2026.04.01",
                    isUpdatingYtDlp = false,
                    onCheckForUpdates = { checkClicks++ },
                    onUpdateYtDlp = { ytdlpClicks++ },
                    onOpenPolicies = {},
                    onOpenCredits = {},
                    onNavigateBack = {},
                )
            }
        }
        composeTestRule.onNodeWithTag("about_check_updates_row").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("about_components_sheet").assertIsDisplayed()
        composeTestRule.onNodeWithTag("about_share_apk_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("about_native_engine_row").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("about_ytdlp_row").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("about_update_ytdlp_button").performScrollTo().performClick()
        assertEquals(1, checkClicks)
        assertEquals(1, ytdlpClicks)
    }

    @Test
    fun morePlatformsTab_rendersAll28PlatformsWithMascotHeader() {
        composeTestRule.setContent {
            BetterTubeTheme(darkTheme = true) {
                MorePlatformsTab(
                    platforms = PlatformCatalog.platforms,
                    onPlatformClick = {},
                )
            }
        }
        composeTestRule.onNodeWithTag("more_platforms_mascot_header").assertIsDisplayed()
        composeTestRule.onNodeWithTag("more_filter_all").assertDoesNotExist()
        composeTestRule.onNodeWithTag("more_filter_music").assertDoesNotExist()
        composeTestRule.onNodeWithTag("more_filter_video_live").assertDoesNotExist()
        composeTestRule.onNodeWithTag("platform_card_youtube").assertIsDisplayed()

        composeTestRule.onNodeWithTag("more_platforms_list").performScrollToNode(hasTestTag("platform_card_bandcamp"))
        composeTestRule.onNodeWithTag("platform_card_bandcamp").assertIsDisplayed()
        composeTestRule.onNodeWithTag("more_platforms_list").performScrollToNode(hasTestTag("platform_card_mixcloud"))
        composeTestRule.onNodeWithTag("platform_card_mixcloud").assertIsDisplayed()
        composeTestRule.onNodeWithTag("more_platforms_list").performScrollToNode(hasTestTag("platform_card_castr"))
        composeTestRule.onNodeWithTag("platform_card_castr").assertIsDisplayed()
        composeTestRule.onNodeWithTag("more_platforms_list").performScrollToNode(hasTestTag("platform_card_kick"))
        composeTestRule.onNodeWithTag("platform_card_kick").assertIsDisplayed()
    }

    @Test
    fun testNativeExtractors_28PlatformCoroutineStressTest() = runBlocking {
        val sampleUrlsByPlatform =
            mapOf(
                PlatformId.YouTube to "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
                PlatformId.Instagram to "https://www.instagram.com/reel/Dgmnkd_ROGX/",
                PlatformId.TikTok to "https://vm.tiktok.com/ZSsvkgMYo/",
                PlatformId.Facebook to "https://www.facebook.com/share/v/1E5pqxnacq/",
                PlatformId.Pinterest to "https://www.pinterest.com/pin/123456/",
                PlatformId.TwitterX to "https://x.com/user/status/1234567890",
                PlatformId.Kwai to "https://kwai-video.com/p/iCX5ckt5",
                PlatformId.Threads to "https://www.threads.com/@kmbrlychls/post/DZbEmpuk0Fr",
                PlatformId.SnapChat to "https://t.snapchat.com/eEfU5ljk",
                PlatformId.DailyMotion to "https://dai.ly/x8abc12",
                PlatformId.SoundCloud to "https://on.soundcloud.com/VUrbxMmUMKulzdoC5S",
                PlatformId.BlueSky to "https://bsky.app/profile/bsky.app/post/3lqv2pprabs2i",
                PlatformId.OkRu to "https://ok.ru/video/7681093339859",
                PlatformId.Reddit to "https://www.reddit.com/r/AlexandriaEgy/s/KdBRi5iuQE",
                PlatformId.Vimeo to "https://vimeo.com/987654321",
                PlatformId.Twitch to "https://www.twitch.tv/videos/2950711597",
                PlatformId.Castr to "https://player.castr.com/live_abc123",
                PlatformId.Kick to "https://kick.com/kickhost",
                PlatformId.Rumble to "https://rumble.com/v1234-test.html",
                PlatformId.Bilibili to "https://www.bilibili.com/video/BV1xx411c7mD",
                PlatformId.VK to "https://vk.com/wall-1_2",
                PlatformId.VKVideo to "https://vkvideo.ru/video-1_2",
                PlatformId.Streamable to "https://streamable.com/abcde",
                PlatformId.Bandcamp to "https://artist.bandcamp.com/track/night-drive",
                PlatformId.Mixcloud to "https://www.mixcloud.com/user/show/",
                PlatformId.Telegram to "https://t.me/newschannel/42",
                PlatformId.Tumblr to "https://blog.tumblr.com/post/123",
                PlatformId.Periscope to "https://www.pscp.tv/w/1234567890",
            )
        assertEquals(28, sampleUrlsByPlatform.size)

        val jobs =
            (0 until 4).flatMap { round ->
                PlatformCatalog.platforms.map { platform ->
                    async(Dispatchers.Default) {
                        val url = sampleUrlsByPlatform.getValue(platform.id)
                        when (platform.id) {
                            PlatformId.YouTube -> {
                                assertTrue(FastMediaExtractor.isLikelyYouTubeUrl(url))
                            }
                            PlatformId.DailyMotion -> {
                                assertEquals("x8abc12", FastLiveAndVideoExtractors.extractDailymotionId(url))
                            }
                            PlatformId.Vimeo -> {
                                val (id, _) = FastLiveAndVideoExtractors.extractVimeoIdAndHash(url)!!
                                assertEquals("987654321", id)
                            }
                            PlatformId.Twitch -> {
                                assertTrue(FastMediaExtractor.isDedicatedSocialFastHost(url))
                                val m3u8 =
                                    "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=3000000,RESOLUTION=1920x1080\nchunked/index.m3u8\n"
                                assertEquals(
                                    1,
                                    FastLiveAndVideoExtractors.parseHlsMasterBody(url, m3u8, "https://www.twitch.tv/").size,
                                )
                            }
                            PlatformId.Castr -> {
                                val castr =
                                    FastLiveAndVideoExtractors.parseCastrHtml(
                                        url,
                                        "<meta property=\"og:title\" content=\"Live $round\"/><script>\"https://stream.castr.io/l$round/index.m3u8\"</script>",
                                    )
                                assertNotNull(castr)
                            }
                            PlatformId.Kick -> {
                                val kick =
                                    FastLiveAndVideoExtractors.parseKickChannelJson(
                                        url,
                                        "kickhost",
                                        JSONObject("""{"playback_url":"https://playback.live-video.net/live.m3u8","user":{"username":"Host"}}"""),
                                    )
                                assertNotNull(kick)
                            }
                            PlatformId.Rumble -> {
                                val rumble =
                                    FastLiveAndVideoExtractors.parseRumbleEmbedJson(
                                        url,
                                        "v1234",
                                        JSONObject("""{"title":"Rumble $round","ua":{"mp4":{"720":{"url":"https://sp.rmbl.ws/720.mp4"}}}}"""),
                                    )
                                assertNotNull(rumble)
                            }
                            PlatformId.Streamable -> {
                                val streamable =
                                    FastLiveAndVideoExtractors.parseStreamableJson(
                                        url,
                                        "abcde",
                                        JSONObject("""{"title":"Clip $round","files":{"mp4":{"url":"https://cdn-cf-east.streamable.com/a.mp4","height":720}}}"""),
                                    )
                                assertNotNull(streamable)
                            }
                            PlatformId.Bandcamp -> {
                                val res =
                                    FastCommunityExtractors.parseBandcampHtml(
                                        url,
                                        """<div data-tralbum='{"artist":"Synth","current":{"title":"Drive $round"},"trackinfo":[{"track_id":1,"title":"Drive","duration":120,"file":{"mp3-128":"https://t4.bcbits.com/stream/1"}}]}'></div>""",
                                    )
                                assertTrue(res is FastExtractResult.SingleInfo)
                            }
                            PlatformId.VKVideo, PlatformId.VK -> {
                                val vk =
                                    FastCommunityExtractors.parseVkVideoHtml(
                                        url,
                                        "-1_2",
                                        """{"md_title":"VK $round","url720":"https:\/\/vkvd.mycdn.me\/720.mp4"}""",
                                    )
                                assertNotNull(vk)
                            }
                            PlatformId.Bilibili -> {
                                val list = mutableListOf<Format>()
                                FastCommunityExtractors.parseBilibiliPlayDataFormats(
                                    JSONObject("""{"dash":{"video":[{"id":80,"baseUrl":"https://upos.bilivideo.com/v.m4s","width":1920,"height":1080}]}}"""),
                                    list,
                                )
                                assertEquals(1, list.size)
                            }
                            PlatformId.Telegram -> {
                                val tg =
                                    FastCommunityExtractors.parseTelegramPostHtml(
                                        url,
                                        """<video src="https://cdn4.telegram-cdn.org/file/v.mp4"></video>""",
                                    )
                                assertTrue(tg is FastExtractResult.SingleInfo)
                            }
                            PlatformId.Tumblr -> {
                                val tb =
                                    FastCommunityExtractors.parseTumblrHtml(
                                        url,
                                        """<meta property="og:title" content="Cool Motion $round" /><video src="https://va.media.tumblr.com/tumblr_xyz123_720.mp4"></video>""",
                                    )
                                assertTrue(tb is FastExtractResult.SingleInfo)
                            }
                            PlatformId.Periscope -> {
                                val pscp =
                                    FastCommunityExtractors.parsePeriscopeJson(
                                        url,
                                        "1234567890",
                                        JSONObject("""{"https_hls_url":"https://prod-fastly.pscp.tv/live.m3u8","broadcast":{"status":"Live $round","state":"RUNNING"}}"""),
                                    )
                                assertNotNull(pscp)
                            }
                            PlatformId.OkRu -> {
                                val okRes =
                                    FastShortFormExtractors.parseOkRuFromHtml(
                                        html = """<div data-options="{&quot;flashvars&quot;:{&quot;metadata&quot;:&quot;{\&quot;movie\&quot;:{\&quot;title\&quot;:\&quot;OK Clip $round\&quot;},\&quot;author\&quot;:{\&quot;name\&quot;:\&quot;Creator\&quot;},\&quot;videos\&quot;:[{\&quot;name\&quot;:\&quot;hd\&quot;,\&quot;url\&quot;:\&quot;https://vd.mycdn.me/clip_720.mp4\&quot;}]}&quot;}}"></div>""",
                                        sourceUrl = url,
                                    )
                                assertTrue(okRes is FastExtractResult.SingleInfo)
                            }
                            PlatformId.Mixcloud -> {
                                assertTrue(FastMediaExtractor.isDedicatedSocialFastHost(url))
                                val plainUrl = "https://stream1.mixcloud.com/c/m4a/64/a/b/c.m4a"
                                val key = "IFYOUWANTTHEMIXCASSETTEYOUHAVETOTRACKITDOWN".toByteArray(Charsets.UTF_8)
                                val plainBytes = plainUrl.toByteArray(Charsets.UTF_8)
                                val xored = ByteArray(plainBytes.size) { idx -> (plainBytes[idx].toInt() xor key[idx % key.size].toInt()).toByte() }
                                val encoded = Base64.encodeToString(xored, Base64.NO_WRAP)
                                assertEquals(plainUrl, FastCommunityExtractors.xorDecodeMixcloudUrl(encoded))
                            }
                            else -> {
                                assertTrue(
                                    "Expected fast route for ${platform.id}: $url",
                                    FastMediaExtractor.isDedicatedSocialFastHost(url),
                                )
                            }
                        }
                        platform.id
                    }
                }
            }
        val completed = jobs.awaitAll()
        assertEquals(28 * 4, completed.size)
    }

    @Test
    fun kwaiSnapchatAndVkWallPhotos_prioritizePrimaryPostMediaCorrectly() {
        // Kwai VideoObject ld+json must win over desktop recommended-feed MP4s
        val kwaiHtml =
            """
            <html>
              <head>
                <script id="VideoObject" type="application/ld+json">
                  {"@type":"VideoObject","contentUrl":"https://aws-br-cdn.kwai.net/upic/target_video.mp4","description":"Target Clip","thumbnailUrl":["https://aws-br-cdn.kwai.net/upic/cover.webp"]}
                </script>
              </head>
              <body>
                <script>window.__INITIAL_STATE__={"mp4Url":"https://ak-br-cdn.kwai.net/upic/recommended_other.mp4"};</script>
              </body>
            </html>
            """.trimIndent()
        val kwaiResult = FastShortFormExtractors.parseKwaiFromHtml(kwaiHtml, "https://kwai-video.com/p/iCX5ckt5")
        assertTrue(kwaiResult is FastExtractResult.SingleInfo)
        val kwaiInfo = (kwaiResult as FastExtractResult.SingleInfo).info
        assertEquals("Target Clip", kwaiInfo.title)
        assertEquals("https://aws-br-cdn.kwai.net/upic/target_video.mp4", kwaiInfo.formats!![0].url)

        // Snapchat Spotlight without __NEXT_DATA__ extracts inline JSON / og:video
        val snapHtml =
            """
            <html>
              <meta property="og:title" content="Cool Spotlight on Snapchat" />
              <meta property="og:video" content="https://bolt-gcdn.sc-cdn.net/abc/spotlight.mp4" />
              <meta property="og:image" content="https://bolt-gcdn.sc-cdn.net/abc/thumb.jpg" />
            </html>
            """.trimIndent()
        val snapResult = FastShortFormExtractors.parseSnapchatFromHtml(snapHtml, "https://www.snapchat.com/spotlight/W7_test")
        assertTrue(snapResult is FastExtractResult.SingleInfo)
        val snapInfo = (snapResult as FastExtractResult.SingleInfo).info
        assertEquals("Cool Spotlight", snapInfo.title)
        assertEquals("https://bolt-gcdn.sc-cdn.net/abc/spotlight.mp4", snapInfo.formats!![0].url)

        // VK wall post with sun*.userapi.com gallery photos falls back to Gallery cleanly
        val vkWallHtml =
            """
            <html>
              <meta property="og:title" content="VK Photo Album" />
              <img src="https://sun9-42.userapi.com/impg/photo_one.jpg?size=1280x960" />
              <img src="https://sun9-10.userapi.com/impg/avatar.jpg?cs=50x50" />
            </html>
            """.trimIndent()
        val vkGallery = FastCommunityExtractors.parseVkWallPhotos("https://vk.com/wall-1_45616", vkWallHtml)
        assertNotNull(vkGallery)
        assertEquals(1, vkGallery!!.gallery.items.size)
        assertEquals("https://sun9-42.userapi.com/impg/photo_one.jpg?size=1280x960", vkGallery.gallery.items[0].mediaUrl)
    }
}
