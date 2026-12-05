package com.bettertube.app

import com.bettertube.app.ui.page.download.DownloadFormatOption
import com.bettertube.app.ui.page.download.FormatCatalog
import com.bettertube.app.util.BrokenSiteReportUtil
import com.bettertube.app.util.Cookie
import com.bettertube.app.util.FastExtractResult
import com.bettertube.app.util.FastMediaExtractor
import com.bettertube.app.util.Format
import com.bettertube.app.util.VideoInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BetterTubeBugFixTests {

    @Test
    fun testBrokenSiteReportUtil_isAuthenticationOrCookieError() {
        val instagramError =
            "WARNING: [Instagram] DgLO1P8nTo9: Instagram API is not granting access\n" +
                "ERROR: [Instagram] DgLO1P8nTo9: The webpage request was redirected to the login page. " +
                "You have exceeded the rate-limit for accessing posts anonymously. " +
                "Use --cookies-from-browser or --cookies for the authentication."
        assertTrue(BrokenSiteReportUtil.isAuthenticationOrCookieError(instagramError))

        val redditError =
            "ERROR: [Reddit] 1ybx7dy: Account authentication is required. " +
                "Use --cookies-from-browser or --cookies for the authentication."
        assertTrue(BrokenSiteReportUtil.isAuthenticationOrCookieError(redditError))

        val generic404 = "ERROR: [generic] 404 Not Found"
        assertFalse(BrokenSiteReportUtil.isAuthenticationOrCookieError(generic404))
    }

    @Test
    fun testBrokenSiteReportUtil_suggestedLoginUrl() {
        assertEquals(
            "https://www.instagram.com/accounts/login/",
            BrokenSiteReportUtil.suggestedLoginUrl("https://www.instagram.com/p/DgLO1P8nTo9/"),
        )
        assertEquals(
            "https://www.reddit.com/login/",
            BrokenSiteReportUtil.suggestedLoginUrl("https://www.reddit.com/r/videos/comments/1ybx7dy/test/"),
        )
        assertEquals(
            "https://www.tiktok.com/login",
            BrokenSiteReportUtil.suggestedLoginUrl("https://vm.tiktok.com/7714300852659342613/"),
        )
    }

    @Test
    fun testBrokenSiteReportUtil_sanitizeErrorExcerpt() {
        val longWarningPlusError =
            buildString {
                append("WARNING: [youtube] Some warning line that repeats. ")
                repeat(20) { append("Extremely long warning text that could overflow the character budget. ") }
                appendLine()
                append("ERROR: [youtube] Requested format is not available. Use --list-formats.")
            }
        val excerpt = BrokenSiteReportUtil.sanitizeErrorExcerpt(longWarningPlusError, "www.youtube.com")
        assertTrue("Excerpt must retain the critical ERROR line", excerpt.contains("Requested format is not available"))
    }

    @Test
    fun testFormatCatalog_quickVideoOptions_withInfo() {
        // Simulating a video that only has 360p and 1080p (no 240p or 720p)
        val info =
            VideoInfo(
                id = "test1234",
                title = "Test Video",
                formats =
                    listOf(
                        Format(formatId = "18", ext = "mp4", height = 360.0, width = 640.0, vcodec = "avc1"),
                        Format(formatId = "137", ext = "mp4", height = 1080.0, width = 1920.0, vcodec = "avc1"),
                        Format(formatId = "140", ext = "m4a", vcodec = "none", acodec = "mp4a.40.2"),
                    ),
            )
        val quick = FormatCatalog.quickVideoOptions(info)
        assertNotNull(quick)
        assertTrue(quick.isNotEmpty())
        // Fast option should pick 360p since 240p doesn't exist
        assertEquals(360, quick.first().tierHeight)
    }

    @Test
    fun testFormatCatalog_buildResilientVideoFormatSelector() {
        val info =
            VideoInfo(
                id = "tiktok_test",
                title = "TikTok Video",
                formats =
                    listOf(
                        // Vertical video 720x1280
                        Format(formatId = "download_addr", ext = "mp4", height = 1280.0, width = 720.0, vcodec = "h264", acodec = "aac"),
                    ),
            )
        val option =
            DownloadFormatOption.Video(
                tierHeight = 720,
                titleRes = 0,
                descriptionRes = 0,
                selectorMaxHeight = 720,
                estimatedBytes = null,
            )
        val selector = FormatCatalog.buildResilientVideoFormatSelector(option, info)
        assertTrue(
            "Selector must include fallback so yt-dlp does not fail with 'Requested format is not available'",
            selector.contains("bv*[height<=720]+ba/b[height<=720]/bv*+ba/b"),
        )
    }

    @Test
    fun testCookie_toNetscapeCookieString() {
        val cookie =
            Cookie(
                domain = ".instagram.com",
                name = "sessionid",
                value = "secret_session_token",
                path = "/",
                secure = true,
                expiry = 1770000000L,
            )
        val netscape = cookie.toNetscapeCookieString()
        val parts = netscape.split("\t")
        assertEquals(7, parts.size)
        assertEquals(".instagram.com", parts[0])
        assertEquals("TRUE", parts[1])
        assertEquals("/", parts[2])
        assertEquals("TRUE", parts[3])
        assertEquals("1770000000", parts[4])
        assertEquals("sessionid", parts[5])
        assertEquals("secret_session_token", parts[6])
    }

    @Test
    fun testFastMediaExtractor_instagramEmbedContextJsonCarousel() {
        val innerJson =
            """{"context":{},"gql_data":{"shortcode_media":{"shortcode":"DgHPrSDiAYz","owner":{"username":"creator"},"edge_media_to_caption":{"edges":[{"node":{"text":"My carousel caption"}}]},"edge_sidecar_to_children":{"edges":[{"node":{"is_video":false,"display_url":"https://scontent.cdninstagram.com/v/t51.29350-15/slide1.jpg?_nc_ht=scontent"}},{"node":{"is_video":false,"display_url":"https://scontent.cdninstagram.com/v/t51.29350-15/slide2.jpg?_nc_ht=scontent"}},{"node":{"is_video":true,"display_url":"https://scontent.cdninstagram.com/v/t51.29350-15/thumb3.jpg","video_url":"https://scontent.cdninstagram.com/v/t50.2886-16/slide3.mp4"}}]}}}}"""
        val escapedLiteral = kotlinx.serialization.json.Json.encodeToString(kotlinx.serialization.serializer<String>(), innerJson)
        val fakeEmbedHtml = """<script>var d={"contextJSON":$escapedLiteral,"other":1};</script>"""

        val result =
            FastMediaExtractor.extractInstagramMediaFromEmbedContextJson(
                html = fakeEmbedHtml,
                sourceUrl = "https://www.instagram.com/p/DgHPrSDiAYz/",
                allowVideoFallback = true,
            )
        assertTrue(result is FastExtractResult.Gallery)
        val gallery = (result as FastExtractResult.Gallery).gallery
        assertEquals("creator", gallery.author)
        assertEquals("My carousel caption", gallery.title)
        assertEquals(3, gallery.items.size)
        assertEquals("https://scontent.cdninstagram.com/v/t51.29350-15/slide1.jpg?_nc_ht=scontent", gallery.items[0].mediaUrl)
        assertEquals("https://scontent.cdninstagram.com/v/t51.29350-15/slide2.jpg?_nc_ht=scontent", gallery.items[1].mediaUrl)
        assertTrue(gallery.items[2].isVideo)
        assertEquals("https://scontent.cdninstagram.com/v/t50.2886-16/slide3.mp4", gallery.items[2].mediaUrl)
    }

    @Test
    fun testFastMediaExtractor_redditShredditHtmlGalleryAndVideo() {
        val galleryHtml =
            """<shreddit-post post-title="Nice photos" author="photog"><gallery-carousel><img src="https://preview.redd.it/abc1.jpg?width=1080&amp;auto=webp"><img src="https://i.redd.it/abc2.gif"></gallery-carousel></shreddit-post>"""
        val galleryRes =
            FastMediaExtractor.extractRedditFromHtml(
                html = galleryHtml,
                resolvedUrl = "https://www.reddit.com/r/pics/comments/123/nice_photos/",
                userAgent = "Mozilla/5.0",
            )
        assertTrue(galleryRes is FastExtractResult.Gallery)
        val items = (galleryRes as FastExtractResult.Gallery).gallery.items
        assertEquals(2, items.size)
        assertEquals("u/photog", galleryRes.gallery.author)
        assertTrue(items[1].isGif)

        val videoHtml =
            """<shreddit-post post-title="Clip" author="viduser" packaged-media-json="{&quot;playbackMp4s&quot;:{&quot;permutations&quot;:[{&quot;source&quot;:{&quot;url&quot;:&quot;https://v.redd.it/xyz/DASH_720.mp4&quot;,&quot;dimensions&quot;:{&quot;width&quot;:1280}}}]}}"></shreddit-post>"""
        val videoRes =
            FastMediaExtractor.extractRedditFromHtml(
                html = videoHtml,
                resolvedUrl = "https://www.reddit.com/r/videos/comments/456/clip/",
                userAgent = "Mozilla/5.0",
            )
        assertTrue(videoRes is FastExtractResult.SingleInfo)
        val info = (videoRes as FastExtractResult.SingleInfo).info
        assertEquals("https://v.redd.it/xyz/DASH_720.mp4", info.formats?.firstOrNull()?.url)
    }
}
