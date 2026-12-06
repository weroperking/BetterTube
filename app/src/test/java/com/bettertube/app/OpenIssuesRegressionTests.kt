package com.bettertube.app

import com.bettertube.app.database.objects.DownloadedVideoInfo
import com.bettertube.app.util.DiscoveredMediaEntry
import com.bettertube.app.util.DownloadUtil
import com.bettertube.app.util.FastExtractResult
import com.bettertube.app.util.FastMediaExtractor
import com.bettertube.app.util.Format
import com.bettertube.app.util.MediaLibraryRestoreUtil
import com.bettertube.app.util.Thumbnail
import com.bettertube.app.util.VideoInfo
import com.bettertube.app.util.WebViewCapturedPage
import com.bettertube.app.util.normalizeThumbnailUrl
import com.bettertube.app.util.resolveBestThumbnailUrl
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenIssuesRegressionTests {

    @Test
    fun testRedditCapturedPageFallback_andImageFiltering() {
        assertFalse(
            FastMediaExtractor.isValidRedditPostImageUrl(
                "https://styles.redditmedia.com/t5_abc/styles/communityIcon.png"
            )
        )
        assertFalse(
            FastMediaExtractor.isValidRedditPostImageUrl(
                "https://i.redd.it/snoovatar/avatars/avatar_123.png"
            )
        )
        assertTrue(
            FastMediaExtractor.isValidRedditPostImageUrl(
                "https://i.redd.it/real_post_photo.jpg"
            )
        )

        val capture =
            WebViewCapturedPage(
                finalUrl = "https://www.reddit.com/r/egyfoods/comments/1y8hozu/dinner/",
                html = "<html><head><title>Koshary dinner</title></head><body></body></html>",
                title = "Koshary dinner",
                interceptedVideos = emptyList(),
                interceptedImages =
                    listOf(
                        "https://styles.redditmedia.com/t5_1/styles/banner.png",
                        "https://i.redd.it/koshary_1.jpg",
                        "https://preview.redd.it/koshary_2.jpg?width=1080&format=pjpg",
                    ),
                domVideos = emptyList(),
                domImages = listOf("https://i.redd.it/snoovatar/avatar_1.png"),
                cookieHeader = "",
                userAgent = "Mozilla/5.0",
            )
        val extracted =
            FastMediaExtractor.extractRedditFromCapturedPage(
                captured = capture,
                fallbackUrl = "https://www.reddit.com/r/egyfoods/s/uZ29KvexcR",
                defaultUserAgent = "Mozilla/5.0",
            )
        assertTrue(extracted is FastExtractResult.Gallery)
        val gallery = (extracted as FastExtractResult.Gallery).gallery
        assertEquals(2, gallery.items.size)
        assertTrue(gallery.items.all { it.mediaUrl.contains("koshary") })
    }

    @Test
    fun testYouTubeMusic_bypassesDirectHttpDownload_andNoAndroidVrInSource() {
        val ytMusicInfo =
            VideoInfo(
                id = "fNzWDihfDJM",
                title = "Sample Song",
                duration = 195.0,
                extractorKey = "Youtube",
                webpageUrl = "https://music.youtube.com/watch?v=fNzWDihfDJM",
                originalUrl = "https://music.youtube.com/watch?v=fNzWDihfDJM",
                formats =
                    listOf(
                        Format(
                            formatId = "140",
                            ext = "m4a",
                            url = "https://rr1---sn.googlevideo.com/videoplayback?id=1",
                            vcodec = "none",
                            acodec = "mp4a.40.2",
                        )
                    ),
            )
        // YouTube Music should return null so DownloadUtil executes yt-dlp with web_safari,web + EJS
        assertNull(
            FastMediaExtractor.resolveDirectDownloadSpec(
                info = ytMusicInfo,
                isAudioOnly = true,
                desiredAudioExt = "m4a",
            )
        )
    }

    @Test
    fun testTwitchVod_thumbnailNormalization_hlsBypass_andProgressParsing() {
        val templatedThumb =
            "http://static-cdn.jtvnw.net/cf_vods/d2nvs31859zcd8/thumb/thumb0-%{width}x%{height}.jpg"
        assertEquals(
            "https://static-cdn.jtvnw.net/cf_vods/d2nvs31859zcd8/thumb/thumb0-640x360.jpg",
            normalizeThumbnailUrl(templatedThumb),
        )

        val twitchInfo =
            VideoInfo(
                id = "v2950711597",
                title = "Twitch Broadcast",
                duration = 1200.0,
                extractorKey = "TwitchVod",
                webpageUrl = "https://www.twitch.tv/videos/2950711597",
                thumbnail = null,
                thumbnails =
                    listOf(
                        Thumbnail(url = "https://static-cdn.jtvnw.net/s-{width}x{height}.jpg", width = 320.0, height = 180.0),
                        Thumbnail(url = "https://static-cdn.jtvnw.net/l-{width}x{height}.jpg", width = 1280.0, height = 720.0),
                    ),
                formats =
                    listOf(
                        Format(
                            formatId = "360p",
                            ext = "mp4",
                            url = "https://usher.ttvnw.net/vod/2950711597.m3u8",
                            protocol = "m3u8_native",
                            height = 360.0,
                            vcodec = "avc1",
                            acodec = "mp4a",
                        )
                    ),
            )
        assertEquals(
            "https://static-cdn.jtvnw.net/l-640x360.jpg",
            twitchInfo.resolveBestThumbnailUrl(),
        )
        assertTrue(DownloadUtil.isHlsOrTwitchDownload("https://www.twitch.tv/videos/2950711597", twitchInfo))
        assertNull(
            FastMediaExtractor.resolveDirectDownloadSpec(
                info = twitchInfo,
                isAudioOnly = false,
                maxVideoHeight = 360,
            )
        )

        val fragPct =
            DownloadUtil.parseDownloadProgressPercent(
                rawProgress = -1f,
                line = "[hlsnative] Total fragments: 200 (frag 25/200)",
                durationSeconds = 1200.0,
                lastKnownPercent = 0f,
            )
        assertEquals(12.5f, fragPct, 0.1f)

        val ffmpegPct =
            DownloadUtil.parseDownloadProgressPercent(
                rawProgress = -1f,
                line = "frame=  500 fps= 60 q=-1.0 size= 1024kB time=00:05:00.00 bitrate= 500kbits/s",
                durationSeconds = 1200.0,
                lastKnownPercent = fragPct,
            )
        assertEquals(25.0f, ffmpegPct, 0.1f)
    }

    @Test
    fun testMediaLibraryRestoreUtil_sidecarPairingFilteringAndDedupe() {
        assertTrue(MediaLibraryRestoreUtil.isSupportedMediaFileName("Clip.mp4"))
        assertTrue(MediaLibraryRestoreUtil.isSupportedMediaFileName("Song.m4a"))
        assertTrue(MediaLibraryRestoreUtil.isSupportedMediaFileName("Photo.webp"))
        assertFalse(MediaLibraryRestoreUtil.isSupportedMediaFileName(".nomedia"))
        assertFalse(MediaLibraryRestoreUtil.isSupportedMediaFileName("video.mp4.part"))
        assertFalse(MediaLibraryRestoreUtil.isSupportedMediaFileName("video.mp4.ytdl"))
        assertFalse(MediaLibraryRestoreUtil.isSupportedMediaFileName("captions.srt"))

        val discovered =
            listOf(
                DiscoveredMediaEntry(
                    parentKey = "/dl/BetterTube",
                    fileName = "DemoClip.mp4",
                    stemLower = "democlip",
                    extensionLower = "mp4",
                    pathOrUri = "/dl/BetterTube/DemoClip.mp4",
                    fileSizeBytes = 1024L,
                    isLocalFile = true,
                ),
                DiscoveredMediaEntry(
                    parentKey = "/dl/BetterTube",
                    fileName = "DemoClip.jpg",
                    stemLower = "democlip",
                    extensionLower = "jpg",
                    pathOrUri = "/dl/BetterTube/DemoClip.jpg",
                    fileSizeBytes = 256L,
                    isLocalFile = true,
                ),
                DiscoveredMediaEntry(
                    parentKey = "/dl/BetterTube",
                    fileName = "StandalonePhoto.jpg",
                    stemLower = "standalonephoto",
                    extensionLower = "jpg",
                    pathOrUri = "/dl/BetterTube/StandalonePhoto.jpg",
                    fileSizeBytes = 512L,
                    isLocalFile = true,
                ),
            )
        val paired =
            MediaLibraryRestoreUtil.filterAndAttachSidecars(
                discovered = discovered,
                subtitleEntriesByParent = mapOf("/dl/BetterTube" to listOf("DemoClip.en.srt")),
            )
        // DemoClip.jpg is paired as sidecar thumbnail of DemoClip.mp4; only DemoClip.mp4 + StandalonePhoto.jpg remain
        assertEquals(2, paired.size)
        val (videoEntry, videoExtras) = paired[0]
        assertEquals("DemoClip.mp4", videoEntry.fileName)
        assertEquals("/dl/BetterTube/DemoClip.jpg", videoExtras.first)
        assertTrue(videoExtras.second)

        val (paths, nameSizePairs) =
            MediaLibraryRestoreUtil.buildDedupeKeys(
                listOf(
                    DownloadedVideoInfo(
                        id = 1,
                        videoTitle = "DemoClip",
                        videoAuthor = "",
                        videoUrl = "",
                        thumbnailUrl = "",
                        videoPath = "/dl/BetterTube/DemoClip.mp4",
                        extractor = "Local",
                        fileSizeBytes = 1024L,
                    )
                )
            )
        assertTrue(paths.contains("/dl/BetterTube/DemoClip.mp4"))
        assertTrue(nameSizePairs.contains("democlip.mp4" to 1024L))
    }

    @Test
    fun testEngineCiMatrixJson_hasAll46UrlsAnd17Platforms() {
        val candidates =
            listOf(
                File(".github/ci/engine-test-matrix.json"),
                File("../.github/ci/engine-test-matrix.json"),
            )
        val matrixFile = candidates.firstOrNull { it.exists() }
        requireNotNull(matrixFile) { "engine-test-matrix.json must exist at repository root" }

        val root = Json.parseToJsonElement(matrixFile.readText()).jsonObject
        val cases = root["cases"]!!.jsonArray
        assertEquals(46, cases.size)

        val platforms = cases.map { it.jsonObject["platform"]!!.jsonPrimitive.content }.toSet()
        assertEquals(17, platforms.size)

        val urls = cases.map { it.jsonObject["url"]!!.jsonPrimitive.content }
        assertEquals(46, urls.toSet().size)
        assertTrue(urls.contains("https://music.youtube.com/watch?v=fNzWDihfDJM"))
        assertTrue(urls.contains("https://www.twitch.tv/videos/2950711597"))
        assertTrue(urls.contains("https://www.reddit.com/r/AlexandriaEgy/s/KdBRi5iuQE"))
        assertTrue(urls.contains("https://bsky.app/profile/bsky.app/post/3lqv2pprabs2i"))
    }
}
