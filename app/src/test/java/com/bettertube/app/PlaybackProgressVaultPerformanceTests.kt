package com.bettertube.app

import android.app.Application
import com.bettertube.app.ui.page.download.ResolvedPlayableStream
import com.bettertube.app.ui.page.download.resolvePlayableStreamFromInfo
import com.bettertube.app.util.DownloadUtil
import com.bettertube.app.util.Format
import com.bettertube.app.util.PreferenceUtil.getInt
import com.bettertube.app.util.VaultCryptoEngine
import com.bettertube.app.util.VideoInfo
import com.bettertube.app.util.WELCOME_DIALOG
import java.io.File
import java.security.MessageDigest
import javax.crypto.KeyGenerator
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class PlaybackProgressVaultPerformanceTests {

    @Test
    fun parseDownloadProgressPercent_parsesLineEvenWhenRawProgressIsZero() {
        val percentFromDownloadLine =
            DownloadUtil.parseDownloadProgressPercent(
                rawProgress = 0f,
                line = "[download]  42.5% of   18.40MiB at    3.20MiB/s ETA 00:03",
                durationSeconds = 120.0,
                lastKnownPercent = 0f,
            )
        assertEquals(42.5f, percentFromDownloadLine, 0.01f)

        val percentFromFragment =
            DownloadUtil.parseDownloadProgressPercent(
                rawProgress = 0f,
                line = "[download]   5.0% of ~  20.0MiB at  1.5MiB/s ETA 00:10 (frag 3/10)",
                durationSeconds = 120.0,
                lastKnownPercent = 0f,
            )
        assertEquals(30.0f, percentFromFragment, 0.01f)

        val percentFromFfmpegTime =
            DownloadUtil.parseDownloadProgressPercent(
                rawProgress = 0f,
                line = "size=    2048kB time=00:01:00.00 bitrate= 279.6kbits/s speed=4.2x",
                durationSeconds = 120.0,
                lastKnownPercent = 0f,
            )
        assertEquals(50.0f, percentFromFfmpegTime, 0.1f)
    }

    @Test
    fun resolvePlayableStreamFromInfo_pairsAdaptiveVideoAndAudioWithHeadersForShorts() {
        val ua = mapOf("User-Agent" to "com.google.ios.youtube/20.10.4")
        val info =
            VideoInfo(
                id = "short123456",
                title = "Sample Short",
                formats =
                    listOf(
                        Format(
                            formatId = "137",
                            ext = "mp4",
                            vcodec = "avc1.640028",
                            acodec = "none",
                            height = 1080.0,
                            url = "https://example.com/video_1080p.mp4",
                            httpHeaders = ua,
                        ),
                        Format(
                            formatId = "140",
                            ext = "m4a",
                            vcodec = "none",
                            acodec = "mp4a.40.2",
                            abr = 128.0,
                            url = "https://example.com/audio_140.m4a",
                            httpHeaders = ua,
                        ),
                    ),
            )

        val resolved = resolvePlayableStreamFromInfo(info)
        assertTrue(resolved is ResolvedPlayableStream.AdaptiveMerged)
        val merged = resolved as ResolvedPlayableStream.AdaptiveMerged
        assertEquals("https://example.com/video_1080p.mp4", merged.videoUrl)
        assertEquals("https://example.com/audio_140.m4a", merged.audioUrl)
        assertEquals(ua, merged.videoHeaders)
        assertEquals(ua, merged.audioHeaders)
    }

    @Test
    fun resolvePlayableStreamFromInfo_prefersProgressiveMp4WithHeadersAndHlsFallback() {
        val ua = mapOf("User-Agent" to "com.google.android.youtube/20.10.38")
        val progressiveInfo =
            VideoInfo(
                id = "vid12345678",
                title = "Regular Video",
                formats =
                    listOf(
                        Format(
                            formatId = "18",
                            ext = "mp4",
                            vcodec = "avc1.42001E",
                            acodec = "mp4a.40.2",
                            height = 360.0,
                            url = "https://example.com/prog_360.mp4",
                            httpHeaders = ua,
                        )
                    ),
            )
        val prog = resolvePlayableStreamFromInfo(progressiveInfo)
        assertTrue(prog is ResolvedPlayableStream.Progressive)
        assertEquals("https://example.com/prog_360.mp4", (prog as ResolvedPlayableStream.Progressive).url)
        assertEquals(ua, prog.headers)

        val hlsInfo =
            VideoInfo(
                id = "hls12345678",
                title = "HLS Video",
                formats =
                    listOf(
                        Format(
                            formatId = "hls_manifest",
                            ext = "mp4",
                            protocol = "m3u8_native",
                            vcodec = "avc1.64001F",
                            acodec = "mp4a.40.2",
                            url = "https://example.com/master.m3u8",
                            httpHeaders = ua,
                        )
                    ),
            )
        val hls = resolvePlayableStreamFromInfo(hlsInfo)
        assertTrue(hls is ResolvedPlayableStream.Hls)
        assertEquals("https://example.com/master.m3u8", (hls as ResolvedPlayableStream.Hls).url)
        assertEquals(ua, hls.headers)
    }

    @Test
    fun vaultCryptoEngine_fastChunkAndLegacyChunkRoundTripMatch() {
        val context = RuntimeEnvironment.getApplication()
        val keyGen = KeyGenerator.getInstance("AES").apply { init(256) }
        val key = keyGen.generateKey()
        val payload = ByteArray(1_200_000) { idx -> (idx * 31 and 0xFF).toByte() }
        val expectedSha = MessageDigest.getInstance("SHA-256").digest(payload)

        val fastFile = File(context.cacheDir, "test_fast_512k.sec")
        val legacyFile = File(context.cacheDir, "test_legacy_64k.sec")
        try {
            payload.inputStream().use {
                VaultCryptoEngine.encryptStreamToFile(
                    it,
                    fastFile,
                    key,
                    chunkSize = VaultCryptoEngine.FAST_CHUNK_SIZE,
                )
            }
            payload.inputStream().use {
                VaultCryptoEngine.encryptStreamToFile(
                    it,
                    legacyFile,
                    key,
                    chunkSize = VaultCryptoEngine.DEFAULT_CHUNK_SIZE,
                )
            }

            assertEquals(VaultCryptoEngine.FAST_CHUNK_SIZE, VaultCryptoEngine.readHeader(fastFile).chunkSize)
            assertEquals(VaultCryptoEngine.DEFAULT_CHUNK_SIZE, VaultCryptoEngine.readHeader(legacyFile).chunkSize)

            val decFast = VaultCryptoEngine.decryptFileToBytes(fastFile, key)
            val decLegacy = VaultCryptoEngine.decryptFileToBytes(legacyFile, key)

            assertArrayEquals(expectedSha, MessageDigest.getInstance("SHA-256").digest(decFast))
            assertArrayEquals(expectedSha, MessageDigest.getInstance("SHA-256").digest(decLegacy))
        } finally {
            fastFile.delete()
            legacyFile.delete()
        }
    }

    @Test
    fun welcomeDialog_defaultsDisabledOnFirstInstall() {
        assertEquals(0, WELCOME_DIALOG.getInt())
    }
}
