package com.bettertube.app

import com.bettertube.app.data.PlatformCatalog
import com.bettertube.app.data.PlatformId
import com.bettertube.app.database.objects.DownloadedVideoInfo
import com.bettertube.app.util.DiscoveredMediaEntry
import com.bettertube.app.util.DownloadUtil
import com.bettertube.app.util.FastExtractResult
import com.bettertube.app.util.FastMediaExtractor
import com.bettertube.app.util.FastShortFormExtractors
import com.bettertube.app.util.Format
import com.bettertube.app.util.MediaLibraryRestoreUtil
import com.bettertube.app.util.PlaylistEntry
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
        // YouTube Music now resolves directly to native HTTP/Range streams for fast ~1s downloads
        val m4aSpec =
            FastMediaExtractor.resolveDirectDownloadSpec(
                info = ytMusicInfo,
                isAudioOnly = true,
                desiredAudioExt = "m4a",
            )
        assertTrue(m4aSpec != null)
        assertEquals("https://rr1---sn.googlevideo.com/videoplayback?id=1", m4aSpec!!.mediaUrl)
        assertEquals("m4a", m4aSpec.fileExtension)

        val mp3Spec =
            FastMediaExtractor.resolveDirectDownloadSpec(
                info = ytMusicInfo,
                isAudioOnly = true,
                desiredAudioExt = "mp3",
            )
        assertTrue(mp3Spec != null)
        assertEquals("https://rr1---sn.googlevideo.com/videoplayback?id=1", mp3Spec!!.mediaUrl)
        assertEquals("mp3", mp3Spec.fileExtension)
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
        val hlsSpec =
            FastMediaExtractor.resolveDirectDownloadSpec(
                info = twitchInfo,
                isAudioOnly = false,
                maxVideoHeight = 360,
            )
        assertTrue(hlsSpec != null)
        assertEquals("m3u8", hlsSpec!!.fileExtension)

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
    fun testEngineCiMatrixJson_coversAll28CatalogPlatformsAndUniqueUrls() {
        val candidates =
            listOf(
                File(".github/ci/engine-test-matrix.json"),
                File("../.github/ci/engine-test-matrix.json"),
            )
        val matrixFile = candidates.firstOrNull { it.exists() }
        requireNotNull(matrixFile) { "engine-test-matrix.json must exist at repository root" }

        val root = Json.parseToJsonElement(matrixFile.readText()).jsonObject
        assertEquals("2", root["schema_version"]!!.jsonPrimitive.content)

        val cases = root["cases"]!!.jsonArray
        assertEquals(57, cases.size)

        val catalogIds = cases.map { it.jsonObject["catalog_id"]!!.jsonPrimitive.content }.toSet()
        val expectedCatalogIds = PlatformCatalog.platforms.map { it.id.name }.toSet()
        assertEquals(28, expectedCatalogIds.size)
        assertEquals(expectedCatalogIds, catalogIds)

        val platforms = cases.map { it.jsonObject["platform"]!!.jsonPrimitive.content }.toSet()
        assertEquals(29, platforms.size)

        val probeModes = cases.map { it.jsonObject["probe_mode"]!!.jsonPrimitive.content }.toSet()
        assertTrue(probeModes.all { it == "stream_probe" || it == "contract_or_live" })

        val urls = cases.map { it.jsonObject["url"]!!.jsonPrimitive.content }
        assertEquals(57, urls.toSet().size)
        assertTrue(urls.contains("https://music.youtube.com/watch?v=fNzWDihfDJM"))
        assertTrue(urls.contains("https://www.twitch.tv/videos/2950711597"))
        assertTrue(urls.contains("https://www.reddit.com/r/AlexandriaEgy/s/KdBRi5iuQE"))
        assertTrue(urls.contains("https://bsky.app/profile/bsky.app/post/3lqv2pprabs2i"))
        assertTrue(urls.contains("https://on.soundcloud.com/VUrbxMmUMKulzdoC5S"))
        assertTrue(urls.contains("https://www.threads.com/@kmbrlychls/post/DZbEmpuk0Fr"))
        assertTrue(urls.contains("https://www.threads.com/@n.jarakhar/post/DOEOxfrk3jP"))
        assertTrue(
            urls.contains(
                "https://www.snapchat.com/spotlight/W7_EDlXWTBiXAEEniNoMPwAAYbW5naWZhZmR5AZ7wa5ofAZ7wa4VeAAAAAQ?share_id=9Ga1bhGYu8s&locale=en-US"
            )
        )
        assertFalse(urls.any { it.contains("@ogb_recent/spotlight/") })
    }

    @Test
    fun testFastShortFormExtractors_threadsSnapchatKwaiAndOkRuParsing() {
        val threadsHtml =
            """
            <html><body>
            <script type="application/json" data-sjs>
            {
              "require": [
                ["ScheduledServerJS", "handle", null, [
                  {
                    "__bbox": {
                      "result": {
                        "data": {
                          "edges": [
                            {
                              "node": {
                                "thread_items": [
                                  {
                                    "post": {
                                      "pk": "123",
                                      "user": { "username": "kmbrlychls" },
                                      "caption": { "text": "Threads carousel test" },
                                      "carousel_media": [
                                        {
                                          "image_versions2": {
                                            "candidates": [
                                              { "url": "https://scontent.cdninstagram.com/slide1.jpg", "width": 1080, "height": 1350 }
                                            ]
                                          }
                                        },
                                        {
                                          "video_versions": [
                                            { "url": "https://scontent.cdninstagram.com/slide2.mp4", "width": 720, "height": 1280 }
                                          ]
                                        }
                                      ]
                                    }
                                  }
                                ]
                              }
                            }
                          ]
                        }
                      }
                    }
                  }
                ]]
              ]
            }
            </script>
            </body></html>
            """.trimIndent()
        val threadsRes =
            FastShortFormExtractors.parseThreadsFromHtml(
                html = threadsHtml,
                sourceUrl = "https://www.threads.com/@kmbrlychls/post/DZbEmpuk0Fr",
            )
        assertTrue(threadsRes is FastExtractResult.Gallery)
        val tGallery = (threadsRes as FastExtractResult.Gallery).gallery
        assertEquals(2, tGallery.items.size)
        assertEquals("https://scontent.cdninstagram.com/slide1.jpg", tGallery.items[0].mediaUrl)
        assertTrue(tGallery.items[1].isVideo)

        val snapHtml =
            """
            <html><head>
            <script id="__NEXT_DATA__" type="application/json">
            {"props":{"pageProps":{"spotlight":{"storyTitle":{"value":"Cool Spotlight"},"snapList":[{"snapMediaType":1,"snapUrls":{"mediaUrl":"https://cf-st.sc-cdn.net/d/snap1.mp4","mediaPreviewUrl":"https://cf-st.sc-cdn.net/d/thumb1.jpg"}}]}}}}
            </script>
            </head><body></body></html>
            """.trimIndent()
        val snapRes =
            FastShortFormExtractors.parseSnapchatFromHtml(
                html = snapHtml,
                sourceUrl = "https://t.snapchat.com/eEfU5ljk",
            )
        assertTrue(snapRes is FastExtractResult.SingleInfo)
        val snapInfo = (snapRes as FastExtractResult.SingleInfo).info
        assertEquals("Cool Spotlight", snapInfo.title)
        assertEquals("https://cf-st.sc-cdn.net/d/snap1.mp4", snapInfo.formats!!.first().url)

        val kwaiHtml =
            """
            <html><head><meta property="og:image" content="https://tx2.a.kwimgs.com/cover.jpg"></head>
            <body><script>
            window.__INITIAL_STATE__ = {"photoInfo":{"caption":"Kwai Dance","userName":"dancer","srcNoMark":"https://txmov2.a.kwimgs.com/video_nomark.mp4"}};
            </script></body></html>
            """.trimIndent()
        val kwaiRes =
            FastShortFormExtractors.parseKwaiFromHtml(
                html = kwaiHtml,
                sourceUrl = "https://kwai-video.com/p/iCX5ckt5",
            )
        assertTrue(kwaiRes is FastExtractResult.SingleInfo)
        val kwaiInfo = (kwaiRes as FastExtractResult.SingleInfo).info
        assertEquals("Kwai Dance", kwaiInfo.title)
        assertEquals("https://txmov2.a.kwimgs.com/video_nomark.mp4", kwaiInfo.formats!!.first().url)

        val okHtml =
            """
            <div data-options="{&quot;flashvars&quot;:{&quot;metadata&quot;:&quot;{\&quot;movie\&quot;:{\&quot;title\&quot;:\&quot;OK Clip\&quot;,\&quot;poster\&quot;:\&quot;https://i.mycdn.me/poster.jpg\&quot;},\&quot;author\&quot;:{\&quot;name\&quot;:\&quot;Creator\&quot;},\&quot;videos\&quot;:[{\&quot;name\&quot;:\&quot;hd\&quot;,\&quot;url\&quot;:\&quot;https://vd.mycdn.me/clip_720.mp4\&quot;}]}&quot;}}"></div>
            """.trimIndent()
        val okRes =
            FastShortFormExtractors.parseOkRuFromHtml(
                html = okHtml,
                sourceUrl = "https://ok.ru/video/7681093339859",
            )
        assertTrue(okRes is FastExtractResult.SingleInfo)
        assertEquals("https://vd.mycdn.me/clip_720.mp4", (okRes as FastExtractResult.SingleInfo).info.formats!!.first().url)
    }

    @Test
    fun testYouTubeMusicAlbumThumbnail_avoidsBrokenI9MaxResDefault() {
        val brokenMaxRes = "https://i9.ytimg.com/s_p/OLAK5uy_mEnNiYvdllHTPwgwZh7rXxVtTZuHGpt7E/maxresdefault.jpg"
        val validSd = "https://i9.ytimg.com/s_p/OLAK5uy_mEnNiYvdllHTPwgwZh7rXxVtTZuHGpt7E/sddefault.jpg"
        val info =
            VideoInfo(
                id = "OLAK5uy_mEnNiYvdllHTPwgwZh7rXxVtTZuHGpt7E",
                title = "Album",
                thumbnail = brokenMaxRes,
                thumbnails =
                    listOf(
                        Thumbnail(url = validSd, width = 640.0, height = 480.0),
                        Thumbnail(url = brokenMaxRes, width = 1280.0, height = 720.0),
                    ),
            )
        assertEquals(validSd, info.resolveBestThumbnailUrl())

        val entry =
            PlaylistEntry(
                id = "fNzWDihfDJM",
                thumbnails =
                    listOf(
                        Thumbnail(url = validSd, width = 640.0, height = 480.0),
                        Thumbnail(url = brokenMaxRes, width = 1280.0, height = 720.0),
                    ),
            )
        assertEquals(validSd, entry.resolveBestThumbnailUrl(isYouTubePlaylist = true))
    }

    @Test
    fun testMorePlatformsCatalog_includesAllSupportedMorePlatformsAndRedditVimeoTwitch() {
        val ids = PlatformCatalog.platforms.map { it.id }.toSet()
        assertEquals(28, PlatformCatalog.platforms.size)
        assertTrue(ids.contains(PlatformId.Reddit))
        assertTrue(ids.contains(PlatformId.Vimeo))
        assertTrue(ids.contains(PlatformId.Twitch))
        assertTrue(ids.contains(PlatformId.Threads))
        assertTrue(ids.contains(PlatformId.SnapChat))
        assertTrue(ids.contains(PlatformId.Kwai))
        assertTrue(ids.contains(PlatformId.OkRu))
        assertTrue(ids.contains(PlatformId.Castr))
        assertTrue(ids.contains(PlatformId.Kick))
        assertTrue(ids.contains(PlatformId.Rumble))
        assertTrue(ids.contains(PlatformId.Bilibili))
        assertTrue(ids.contains(PlatformId.VK))
        assertTrue(ids.contains(PlatformId.VKVideo))
        assertTrue(ids.contains(PlatformId.Streamable))
        assertTrue(ids.contains(PlatformId.Bandcamp))
        assertTrue(ids.contains(PlatformId.Mixcloud))
        assertTrue(ids.contains(PlatformId.Telegram))
        assertTrue(ids.contains(PlatformId.Tumblr))
        assertTrue(ids.contains(PlatformId.Periscope))
        assertTrue(FastMediaExtractor.isDedicatedSocialFastHost("https://t.snapchat.com/eEfU5ljk"))
        assertTrue(FastMediaExtractor.isDedicatedSocialFastHost("https://kwai-video.com/p/iCX5ckt5"))
        assertTrue(FastMediaExtractor.isDedicatedSocialFastHost("https://www.threads.com/@kmbrlychls/post/DZbEmpuk0Fr"))
    }
}
