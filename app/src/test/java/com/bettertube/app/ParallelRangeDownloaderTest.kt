package com.bettertube.app.util

import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ParallelRangeDownloaderTest {

    @Test
    fun downloadToFile_splitsLargePayloadAcrossParallel206RangesAndMatchesSha256() = runBlocking {
        // 1.5 MB payload (> 512 KB range threshold) with deterministic bytes
        val payload = ByteArray(1_536 * 1024).apply { Random(42).nextBytes(this) }
        val expectedHash = sha256(payload)
        val rangeRequests = AtomicInteger(0)

        ServerSocket(0).use { server ->
            val pool = Executors.newCachedThreadPool()
            val serverThread =
                Thread {
                    while (!server.isClosed) {
                        val client = runCatching { server.accept() }.getOrNull() ?: break
                        pool.execute { handleRangeHttpClient(client, payload, supportsRanges = true, rangeRequests) }
                    }
                }.apply { isDaemon = true; start() }

            try {
                val destFile = File.createTempFile("parallel_range_test_", ".bin")
                destFile.deleteOnExit()

                val client = OkHttpClient.Builder().build()
                val result =
                    ParallelRangeDownloader.downloadToFile(
                        url = "http://127.0.0.1:${server.localPort}/media.mp4",
                        destFile = destFile,
                        userAgent = "BetterTube-Test/1.0",
                        httpClient = client,
                        maxConcurrency = 8,
                    )

                assertTrue("Expected multi-connection range download", result.usedParallelRanges)
                assertTrue("Expected multiple chunks, got ${result.chunkCount}", result.chunkCount >= 2)
                assertTrue("Expected multiple HTTP range requests", rangeRequests.get() >= 3)
                assertEquals(payload.size.toLong(), result.totalBytes)
                assertEquals(payload.size.toLong(), destFile.length())
                assertArrayEquals(expectedHash, sha256(destFile.readBytes()))
            } finally {
                runCatching { server.close() }
                serverThread.interrupt()
                pool.shutdownNow()
            }
        }
    }

    @Test
    fun downloadToFile_fallsBackCleanlyWhenOriginIgnoresRangeWith200() = runBlocking {
        val payload = ByteArray(700 * 1024).apply { Random(99).nextBytes(this) }
        val expectedHash = sha256(payload)
        val requests = AtomicInteger(0)

        ServerSocket(0).use { server ->
            val pool = Executors.newCachedThreadPool()
            val serverThread =
                Thread {
                    while (!server.isClosed) {
                        val client = runCatching { server.accept() }.getOrNull() ?: break
                        pool.execute { handleRangeHttpClient(client, payload, supportsRanges = false, requests) }
                    }
                }.apply { isDaemon = true; start() }

            try {
                val destFile = File.createTempFile("fallback_stream_test_", ".mp4")
                destFile.deleteOnExit()

                val result =
                    ParallelRangeDownloader.downloadToFile(
                        url = "http://127.0.0.1:${server.localPort}/fallback.mp4",
                        destFile = destFile,
                        userAgent = "BetterTube-Test/1.0",
                        httpClient = OkHttpClient.Builder().build(),
                    )

                assertFalse(result.usedParallelRanges)
                assertEquals(1, result.chunkCount)
                assertEquals(payload.size.toLong(), destFile.length())
                assertArrayEquals(expectedHash, sha256(destFile.readBytes()))
            } finally {
                runCatching { server.close() }
                serverThread.interrupt()
                pool.shutdownNow()
            }
        }
    }

    @Test
    fun formatSpeedText_formatsBytesKbAndMbCleanly() {
        assertEquals("512B/s", ParallelRangeDownloader.formatSpeedText(512))
        assertTrue(ParallelRangeDownloader.formatSpeedText(500 * 1024).contains("KB/s"))
        assertTrue(ParallelRangeDownloader.formatSpeedText(12L * 1024L * 1024L).contains("MB/s"))
    }

    private fun handleRangeHttpClient(
        socket: Socket,
        payload: ByteArray,
        supportsRanges: Boolean,
        counter: AtomicInteger,
    ) {
        socket.use { s ->
            val reader = BufferedReader(InputStreamReader(s.getInputStream()))
            val requestLine = reader.readLine() ?: return
            if (!requestLine.startsWith("GET ")) return

            var rangeHeader: String? = null
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                if (line.startsWith("Range:", ignoreCase = true)) {
                    rangeHeader = line.substringAfter(':').trim()
                }
            }
            counter.incrementAndGet()

            val out = s.getOutputStream()
            if (supportsRanges && rangeHeader != null && rangeHeader.startsWith("bytes=")) {
                val rangeSpec = rangeHeader.removePrefix("bytes=").split('-')
                val start = rangeSpec.getOrNull(0)?.toIntOrNull() ?: 0
                val end =
                    rangeSpec.getOrNull(1)?.toIntOrNull()?.coerceAtMost(payload.lastIndex)
                        ?: payload.lastIndex
                val len = (end - start + 1).coerceAtLeast(0)
                val headers =
                    "HTTP/1.1 206 Partial Content\r\n" +
                        "Content-Type: video/mp4\r\n" +
                        "Accept-Ranges: bytes\r\n" +
                        "Content-Range: bytes $start-$end/${payload.size}\r\n" +
                        "Content-Length: $len\r\n" +
                        "Connection: close\r\n\r\n"
                out.write(headers.toByteArray(Charsets.US_ASCII))
                if (len > 0) {
                    out.write(payload, start, len)
                }
            } else {
                val headers =
                    "HTTP/1.1 200 OK\r\n" +
                        "Content-Type: video/mp4\r\n" +
                        "Content-Length: ${payload.size}\r\n" +
                        "Connection: close\r\n\r\n"
                out.write(headers.toByteArray(Charsets.US_ASCII))
                out.write(payload)
            }
            out.flush()
        }
    }

    private fun sha256(bytes: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(bytes)
}
