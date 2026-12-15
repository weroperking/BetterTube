package com.bettertube.app

import com.bettertube.app.util.BrokenSiteReportUtil
import com.bettertube.app.util.DownloadUtil
import com.bettertube.app.util.FastExtractResult
import com.bettertube.app.util.FastMediaExtractor
import com.bettertube.app.util.FastPlaylistAndAudioExtractor
import com.bettertube.app.util.FastSocialExtractors
import com.bettertube.app.util.Format
import com.bettertube.app.util.HeadlessWebViewExtractor
import com.bettertube.app.util.VideoInfo
import com.bettertube.app.util.WebViewCapturedPage
import com.bettertube.app.util.extractUrlFromSharedText
import java.nio.file.Files
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SnapTubeParityAndBugFixTests {

    @Test
    fun testDetectDrmProtectedPlatform_andErrorDetection() {
        assertEquals("Spotify", FastMediaExtractor.detectDrmProtectedPlatform("https://open.spotify.com/track/123"))
        assertEquals("Spotify", FastMediaExtractor.detectDrmProtectedPlatform("https://spotify.link/abc"))
        assertEquals("Apple Music", FastMediaExtractor.detectDrmProtectedPlatform("https://music.apple.com/us/album/xyz"))
        assertEquals("Tidal", FastMediaExtractor.detectDrmProtectedPlatform("https://tidal.com/browse/track/99"))
        assertEquals("Netflix", FastMediaExtractor.detectDrmProtectedPlatform("https://www.netflix.com/watch/123"))

        assertNull(FastMediaExtractor.detectDrmProtectedPlatform("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertNull(FastMediaExtractor.detectDrmProtectedPlatform("https://soundcloud.com/artist/sets/chill"))

        val drmMsg = "ERROR: [spotify] track: The requested site is known to use DRM protection."
        assertTrue(BrokenSiteReportUtil.isDrmProtectedError(drmMsg))
        assertFalse(BrokenSiteReportUtil.shouldOfferBrowserFallback(drmMsg))
    }

    @Test
    fun testSanitizeDownloadTitle_handlesInstagramCdnUrlsAndTwitterIds() {
        val cdnTitle = "https://scontent-iad3-1.cdninstagram.com/v/t50.2886-16/very_long_cdn_url?efg=abc&oh=123"
        val igClean = DownloadUtil.sanitizeDownloadTitle(cdnTitle, "Instagram", "DgLO1P8nTo9")
        assertEquals("Instagram_DgLO1P8nTo9", igClean)
        assertFalse(igClean.contains("://"))

        val xClean = DownloadUtil.sanitizeDownloadTitle("NAvKN4DK_xuCG5mF", "Twitter", "NAvKN4DK_xuCG5mF")
        assertEquals("Twitter_NAvKN4DK_xuCG5mF", xClean)

        val normalTitle = DownloadUtil.sanitizeDownloadTitle("Awesome Concert Video", "Youtube", "abc123")
        assertEquals("Awesome Concert Video", normalTitle)
    }

    @Test
    fun testFastSocialExtractors_facebookVideoAndMultiImageCarousel() {
        val videoHtml =
            """
            <html><head><meta property="og:title" content="Cool Reel | Facebook"><meta property="og:image" content="https://scontent.xx.fbcdn.net/thumb.jpg"></head>
            <body><script>var x={"browser_native_hd_url":"https:\/\/video.xx.fbcdn.net\/hd_video.mp4?token=1","browser_native_sd_url":"https:\/\/video.xx.fbcdn.net\/sd_video.mp4?token=1"};</script></body></html>
            """.trimIndent()
        val vidRes =
            FastSocialExtractors.extractFacebookFromHtml(
                html = videoHtml,
                sourceUrl = "https://mbasic.facebook.com/watch/?v=12345",
                userAgent = "Mozilla/5.0",
                cookieHeader = "",
            )
        assertTrue(vidRes is FastExtractResult.SingleInfo)
        val info = (vidRes as FastExtractResult.SingleInfo).info
        assertEquals("Cool Reel", info.title)
        assertEquals(2, info.formats?.size)
        assertEquals("https://video.xx.fbcdn.net/hd_video.mp4?token=1", info.formats?.firstOrNull()?.url)

        val photoHtml =
            """
            <html><head><meta property="og:title" content="Trip Album | Facebook"></head>
            <body>
            <img src="https://scontent.xx.fbcdn.net/v/t39.30808-6/photo1.jpg?stp=dst-jpg"/>
            <img src="https://scontent.xx.fbcdn.net/v/t39.30808-6/photo2.jpg?stp=dst-jpg"/>
            </body></html>
            """.trimIndent()
        val photoRes =
            FastSocialExtractors.extractFacebookFromHtml(
                html = photoHtml,
                sourceUrl = "https://www.facebook.com/user/posts/999",
                userAgent = "Mozilla/5.0",
                cookieHeader = "",
            )
        assertTrue(photoRes is FastExtractResult.Gallery)
        val gallery = (photoRes as FastExtractResult.Gallery).gallery
        assertEquals(2, gallery.items.size)
        assertFalse(gallery.items.any { it.isVideo })
    }

    @Test
    fun testFastSocialExtractors_pinterestDeepVideoBeatsThumbnail() {
        val htmlWithEmbeddedPinimgVideo =
            """
            <html>
              <meta property="og:image" content="https://i.pinimg.com/thumb.jpg">
              <script>{"video_url":"https://v1.pinimg.com/videos/mc/720p/a/b/c.mp4"}</script>
            </html>
            """.trimIndent()
        val videos = FastSocialExtractors.extractPinterestVideoUrlsDeep(null, htmlWithEmbeddedPinimgVideo)
        assertEquals(listOf("https://v1.pinimg.com/videos/mc/720p/a/b/c.mp4"), videos)

        val htmlWithOgVideo =
            """
            <html>
              <meta property="og:image" content="https://i.pinimg.com/thumb.jpg">
              <meta property="og:video" content="https://v1.pinimg.com/videos/mc/expMp4/xyz.mp4">
            </html>
            """.trimIndent()
        val ogVideos = FastSocialExtractors.extractPinterestVideoUrlsDeep(null, htmlWithOgVideo)
        assertEquals(listOf("https://v1.pinimg.com/videos/mc/expMp4/xyz.mp4"), ogVideos)
    }

    @Test
    fun testFastPlaylistAndAudioExtractor_youtubePlaylistIdAndSapisidAuthHeader() {
        assertEquals(
            "PLrEnWoR732-BHrPp_Pm8_VleD68f9s14-",
            FastPlaylistAndAudioExtractor.extractYouTubePlaylistId(
                "https://www.youtube.com/playlist?list=PLrEnWoR732-BHrPp_Pm8_VleD68f9s14-"
            ),
        )
        assertEquals(
            "OLAK5uy_k12345",
            FastPlaylistAndAudioExtractor.extractYouTubePlaylistId(
                "https://music.youtube.com/watch?v=dQw4w9WgXcQ&list=OLAK5uy_k12345"
            ),
        )

        val authPair =
            FastPlaylistAndAudioExtractor.buildYouTubeSapisidAuthHeader(
                "SID=abc; SAPISID=test_sapisid_token; __Secure-3PSID=xyz"
            )
        assertNotNull(authPair)
        assertTrue(authPair!!.first.startsWith("SAPISIDHASH "))
        assertEquals(40, authPair.first.substringAfter('_').length)
        assertEquals("https://www.youtube.com", authPair.second)
    }

    @Test
    fun testResolveDirectDownloadSpec_progressiveVsAdaptiveMerging() {
        val adaptiveYouTubeInfo =
            VideoInfo(
                id = "yt_1",
                title = "4K Demo",
                duration = 120.0,
                extractorKey = "Youtube",
                webpageUrl = "https://www.youtube.com/watch?v=yt_1",
                formats =
                    listOf(
                        Format(formatId = "18", ext = "mp4", url = "https://rr.example/360.mp4", height = 360.0, vcodec = "avc1", acodec = "mp4a"),
                        Format(formatId = "137", ext = "mp4", url = "https://rr.example/1080.mp4", height = 1080.0, vcodec = "avc1", acodec = "none"),
                        Format(formatId = "140", ext = "m4a", url = "https://rr.example/audio.m4a", vcodec = "none", acodec = "mp4a"),
                    ),
            )

        // When user wants 1080p and 1080p is adaptive DASH, return null so yt-dlp merges 1080p+m4a cleanly
        assertNull(
            FastMediaExtractor.resolveDirectDownloadSpec(
                info = adaptiveYouTubeInfo,
                isAudioOnly = false,
                maxVideoHeight = 1080,
            )
        )

        // When user wants 360p progressive, stream directly via OkHttp
        val fast360 =
            FastMediaExtractor.resolveDirectDownloadSpec(
                info = adaptiveYouTubeInfo,
                isAudioOnly = false,
                maxVideoHeight = 360,
            )
        assertNotNull(fast360)
        assertEquals("https://rr.example/360.mp4", fast360?.mediaUrl)
        assertEquals(120, fast360?.durationSeconds)

        // M4A direct audio matches 140; MP3 also resolves directly to audio.m4a for fast local libffmpeg conversion
        val fastM4a =
            FastMediaExtractor.resolveDirectDownloadSpec(
                info = adaptiveYouTubeInfo,
                isAudioOnly = true,
                desiredAudioExt = "m4a",
            )
        assertNotNull(fastM4a)
        assertEquals("https://rr.example/audio.m4a", fastM4a?.mediaUrl)
        assertEquals("m4a", fastM4a?.fileExtension)

        val fastMp3 =
            FastMediaExtractor.resolveDirectDownloadSpec(
                info = adaptiveYouTubeInfo,
                isAudioOnly = true,
                desiredAudioExt = "mp3",
            )
        assertNotNull(fastMp3)
        assertEquals("https://rr.example/audio.m4a", fastMp3?.mediaUrl)
        assertEquals("mp3", fastMp3?.fileExtension)
    }

    @Test
    fun testUrlClassificationAndPlaylistDetection() {
        assertTrue(FastMediaExtractor.isLikelyPlaylistOrFeedUrl("https://soundcloud.com/lofi/sets/night"))
        assertTrue(FastMediaExtractor.isLikelyPlaylistOrFeedUrl("https://www.youtube.com/playlist?list=PLabcdef"))
        assertFalse(FastMediaExtractor.isLikelyPlaylistOrFeedUrl("https://soundcloud.com/lofi/track-1"))

        assertEquals(
            "https://open.spotify.com/track/4uLU6hMCjMI75M1A2tKUQC",
            extractUrlFromSharedText("Listen: open.spotify.com/track/4uLU6hMCjMI75M1A2tKUQC"),
        )
    }

    @Test
    fun testJsRuntimeResolution_andEjsYouTubeDetection() {
        val tempDir = Files.createTempDirectory("bt_native_libs").toFile()
        try {
            assertEquals("quickjs", DownloadUtil.resolveJsRuntimeArg(tempDir.absolutePath))

            val qjsFile = java.io.File(tempDir, "libqjs.so").apply { writeText("stub") }
            assertEquals("quickjs:${qjsFile.absolutePath}", DownloadUtil.resolveJsRuntimeArg(tempDir.absolutePath))

            val denoFile = java.io.File(tempDir, "libdeno.so").apply { writeText("stub") }
            assertEquals("deno:${denoFile.absolutePath}", DownloadUtil.resolveJsRuntimeArg(tempDir.absolutePath))
        } finally {
            tempDir.deleteRecursively()
        }

        assertTrue(DownloadUtil.shouldAttachEjsRemoteComponent("https://youtu.be/8_BKSGoA3Ho?si=fVlpAhu-PEmqWhvH"))
        assertTrue(DownloadUtil.shouldAttachEjsRemoteComponent("ytsearch10:lofi beats"))
        assertFalse(DownloadUtil.shouldAttachEjsRemoteComponent("https://www.instagram.com/reel/abc/"))
    }

    @Test
    fun testHeadlessWebViewHelpers_andPinterestFacebookCaptureParsing() {
        val sanitizedUa =
            HeadlessWebViewExtractor.sanitizeWebViewUserAgent(
                "Mozilla/5.0 (Linux; Android 11; CPH1911; wv) AppleWebKit/537.36 Chrome/126.0.0.0 Mobile Safari/537.36"
            )
        assertFalse(sanitizedUa.contains("; wv"))

        assertTrue(HeadlessWebViewExtractor.isLikelyMediaVideoUrl("https://v1.pinimg.com/videos/mc/720p/a/b/c.mp4"))
        assertTrue(HeadlessWebViewExtractor.isLikelyMediaVideoUrl("https://video.xx.fbcdn.net/v/t42.1790-2/test.mp4?efg=1"))
        assertFalse(HeadlessWebViewExtractor.isLikelyMediaVideoUrl("https://example.com/chunk.ts"))

        assertTrue(HeadlessWebViewExtractor.isLikelySocialImageUrl("https://i.pinimg.com/736x/ab/cd/ef/pic.jpg"))
        assertFalse(HeadlessWebViewExtractor.isLikelySocialImageUrl("https://i.pinimg.com/75x75_RS/avatar.jpg"))

        val domRaw =
            """{"finalUrl":"https://www.pinterest.com/pin/12345/","title":"Wallpaper Pin","videos":[],"images":["https://i.pinimg.com/736x/aa/bb/cc/wallpaper.jpg"],"html":"<html></html>"}"""
        val escapedRaw = JsonPrimitive(domRaw).toString()
        val parsedDom = HeadlessWebViewExtractor.parseCapturedDomJson(escapedRaw)
        assertNotNull(parsedDom)
        assertEquals("https://www.pinterest.com/pin/12345/", parsedDom?.finalUrl)
        assertEquals("Wallpaper Pin", parsedDom?.title)

        // Verify pin.it captured page upgrades image to /originals/
        val pinRes =
            FastMediaExtractor.parsePinterestPage(
                finalUrl = "https://www.pinterest.com/pin/12345/",
                html = "<html><head><title>Pinterest</title></head></html>",
                userAgent = sanitizedUa,
                cookieHeader = "",
                allowVideoFallback = true,
                extraImages = listOf("https://i.pinimg.com/736x/aa/bb/cc/wallpaper.jpg"),
                fallbackTitle = "Aesthetic Sky",
            )
        assertTrue(pinRes is FastExtractResult.Gallery)
        val pinGallery = (pinRes as FastExtractResult.Gallery).gallery
        assertEquals("Aesthetic Sky", pinGallery.title)
        assertEquals("https://i.pinimg.com/originals/aa/bb/cc/wallpaper.jpg", pinGallery.items.first().mediaUrl)

        // Verify Facebook captured page with intercepted .mp4 when static HTML had Relay shell only
        val fbCapture =
            WebViewCapturedPage(
                finalUrl = "https://www.facebook.com/watch/?v=555666",
                html = "<html><head><title>Funny Cat | Facebook</title></head><body></body></html>",
                title = "Funny Cat | Facebook",
                interceptedVideos = listOf("https://video.xx.fbcdn.net/v/t42.1790-2/hd.mp4?token=abc"),
                interceptedImages = emptyList(),
                domVideos = emptyList(),
                domImages = emptyList(),
                cookieHeader = "c_user=1; xs=2",
                userAgent = sanitizedUa,
            )
        val fbRes = FastSocialExtractors.extractFacebookFromCapturedPage(fbCapture)
        assertTrue(fbRes is FastExtractResult.SingleInfo)
        val fbInfo = (fbRes as FastExtractResult.SingleInfo).info
        assertEquals("Funny Cat", fbInfo.title)
        assertEquals("https://video.xx.fbcdn.net/v/t42.1790-2/hd.mp4?token=abc", fbInfo.formats?.firstOrNull()?.url)
    }

    @Test
    fun testFastSocialExtractors_facebookRelayStoryScopedGalleryAndSuggestedVideoIsolation() {
        val relayMultiImageHtml =
            """
            <html><head><meta property="og:title" content="City Album | Facebook"></head><body>
            <script type="application/json">{
              "require": [[
                "RelayPrefetchedStreamCache", "next", [], [
                  "adp_CometSinglePostDialogContentQueryRelayPreloader",
                  {
                    "__bbox": {
                      "result": {
                        "data": {
                          "story": {
                            "post_id": "1504239948477950",
                            "message": {"text": "Sunset views across the city"},
                            "attachments": [{
                              "styles": {
                                "attachment": {
                                  "all_subattachments": {
                                    "nodes": [
                                      {"media": {"__typename": "Photo", "viewer_image": {"uri": "https:\/\/scontent.xx.fbcdn.net\/v\/t39.30808-6\/img1.png"}}},
                                      {"media": {"__typename": "Photo", "viewer_image": {"uri": "https:\/\/scontent.xx.fbcdn.net\/v\/t39.30808-6\/img2.jpg"}}}
                                    ]
                                  }
                                }
                              }
                            }]
                          }
                        }
                      }
                    }
                  }
                ]
              ]]
            }</script>
            <script type="application/json">{
              "suggested_feed_story": {
                "post_id": "999999999999",
                "attachments": [{"media": {"browser_native_hd_url": "https:\/\/video.xx.fbcdn.net\/unrelated_suggested.mp4"}}]
              }
            }</script>
            </body></html>
            """.trimIndent()

        val res =
            FastSocialExtractors.extractFacebookFromHtml(
                html = relayMultiImageHtml,
                sourceUrl = "https://www.facebook.com/100066758767172/posts/1504239948477950/",
                userAgent = "Mozilla/5.0",
                cookieHeader = "",
            )
        assertTrue(res is FastExtractResult.Gallery)
        val gallery = (res as FastExtractResult.Gallery).gallery
        assertEquals("Sunset views across the city", gallery.title)
        assertEquals(2, gallery.items.size)
        assertEquals("https://scontent.xx.fbcdn.net/v/t39.30808-6/img1.png", gallery.items[0].mediaUrl)
        assertEquals("https://scontent.xx.fbcdn.net/v/t39.30808-6/img2.jpg", gallery.items[1].mediaUrl)
    }
}
