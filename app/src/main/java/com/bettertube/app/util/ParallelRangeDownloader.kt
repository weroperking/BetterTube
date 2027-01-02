package com.bettertube.app.util

import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

data class ParallelDownloadResult(
    val contentType: String,
    val totalBytes: Long,
    val usedParallelRanges: Boolean,
    val chunkCount: Int,
)

class HttpStatusException(val statusCode: Int, message: String = "HTTP $statusCode") :
    IllegalStateException(message)

object ParallelRangeDownloader {

    private const val RANGE_THRESHOLD_BYTES = 512L * 1024L
    private const val MIN_CHUNK_BYTES = 128L * 1024L
    private const val DEFAULT_MAX_CONCURRENCY = 12
    private const val IO_BUFFER_BYTES = 256 * 1024
    private const val PROGRESS_INTERVAL_MS = 80L

    private val CONTENT_RANGE_TOTAL_REGEX =
        Regex("""bytes\s+\d+-\d+/(\d+)""", RegexOption.IGNORE_CASE)

    suspend fun downloadToFile(
        url: String,
        destFile: File,
        userAgent: String,
        referer: String = "",
        cookie: String = "",
        accept: String = "*/*",
        httpClient: OkHttpClient = FastMediaExtractor.mediaDownloadClient,
        maxConcurrency: Int = DEFAULT_MAX_CONCURRENCY,
        expectedTotalBytes: Long = -1L,
        onProgress: ((downloadedBytes: Long, totalBytes: Long, speedBytesPerSec: Long) -> Unit)? = null,
    ): ParallelDownloadResult {
        destFile.parentFile?.mkdirs()

        val probeReq =
            buildRequest(
                url = url,
                userAgent = userAgent,
                referer = referer,
                cookie = cookie,
                accept = accept,
                rangeHeader = "bytes=0-0",
            )

        val startedAtNs = System.nanoTime()
        val lastReportNs = AtomicLong(0L)
        val highWaterBytes = AtomicLong(0L)
        val monotonicProgress: ((Long, Long, Long) -> Unit)? =
            onProgress?.let { cb ->
                { downloadedBytes, totalBytes, speedBytesPerSec ->
                    val safeDownloaded =
                        highWaterBytes.accumulateAndGet(downloadedBytes) { prev, next ->
                            maxOf(prev, next)
                        }
                    cb(safeDownloaded, totalBytes, speedBytesPerSec)
                }
            }

        httpClient.newCall(probeReq).execute().use { probeResp ->
            if (probeResp.code in 400..404) {
                throw HttpStatusException(probeResp.code)
            }

            if (probeResp.code == 416) {
                // Server rejected 0-0 range (e.g. empty/chunked origin); fall back to plain GET.
                return downloadSingleStream(
                    url = url,
                    destFile = destFile,
                    userAgent = userAgent,
                    referer = referer,
                    cookie = cookie,
                    accept = accept,
                    httpClient = httpClient,
                    startedAtNs = startedAtNs,
                    lastReportNs = lastReportNs,
                    expectedTotalBytes = expectedTotalBytes,
                    onProgress = monotonicProgress,
                )
            }

            if (probeResp.code != 416 && !probeResp.isSuccessful) {
                throw HttpStatusException(probeResp.code)
            }

            val contentType =
                probeResp.header("Content-Type")
                    .orEmpty()
                    .substringBefore(';')
                    .trim()
                    .lowercase(Locale.US)
            if (contentType.startsWith("text/html")) {
                throw IllegalStateException("Remote server returned web page instead of media")
            }

            val isPartial = probeResp.code == 206
            val totalFromRange =
                parseContentRangeTotal(probeResp.header("Content-Range"))
                    ?: probeResp.header("Content-Length")?.toLongOrNull()
                    ?: -1L

            if (isPartial && totalFromRange >= RANGE_THRESHOLD_BYTES) {
                // Drain 1 byte quickly so OkHttp returns the pooled HTTP/2 socket cleanly.
                runCatching { probeResp.body?.byteStream()?.read() }
                probeResp.close()

                val chunkPlan = computeChunkPlan(totalFromRange, maxConcurrency)
                if (chunkPlan.size > 1) {
                    val rangeSucceeded =
                        runCatching {
                            downloadChunksInParallel(
                                url = url,
                                destFile = destFile,
                                totalBytes = totalFromRange,
                                chunks = chunkPlan,
                                userAgent = userAgent,
                                referer = referer,
                                cookie = cookie,
                                accept = accept,
                                httpClient = httpClient,
                                maxConcurrency = maxConcurrency,
                                startedAtNs = startedAtNs,
                                lastReportNs = lastReportNs,
                                onProgress = monotonicProgress,
                            )
                        }.onFailure { err ->
                            if (err is CancellationException) throw err
                        }.isSuccess

                    if (rangeSucceeded && destFile.exists() && destFile.length() == totalFromRange) {
                        return ParallelDownloadResult(
                            contentType = contentType,
                            totalBytes = totalFromRange,
                            usedParallelRanges = true,
                            chunkCount = chunkPlan.size,
                        )
                    }
                }
                // Fallback if parallel range split fails cleanly on origin quirk
                if (destFile.exists()) destFile.delete()
                return downloadSingleStream(
                    url = url,
                    destFile = destFile,
                    userAgent = userAgent,
                    referer = referer,
                    cookie = cookie,
                    accept = accept,
                    httpClient = httpClient,
                    startedAtNs = startedAtNs,
                    lastReportNs = lastReportNs,
                    expectedTotalBytes = expectedTotalBytes,
                    onProgress = monotonicProgress,
                )
            }

            if (!isPartial) {
                // Server ignored Range header and sent HTTP 200 with full stream right now: consume it directly!
                val resolvedTotal =
                    (probeResp.body?.contentLength() ?: -1L).let { len ->
                        if (len > 0L) len else expectedTotalBytes
                    }
                val totalWritten =
                    streamResponseToFile(
                        response = probeResp,
                        destFile = destFile,
                        expectedTotalBytes = resolvedTotal,
                        startedAtNs = startedAtNs,
                        lastReportNs = lastReportNs,
                        onProgress = monotonicProgress,
                    )
                return ParallelDownloadResult(
                    contentType = contentType,
                    totalBytes = totalWritten,
                    usedParallelRanges = false,
                    chunkCount = 1,
                )
            }
        }

        // Small range-capable payload (<512KB): single full GET avoids multi-request setup overhead
        return downloadSingleStream(
            url = url,
            destFile = destFile,
            userAgent = userAgent,
            referer = referer,
            cookie = cookie,
            accept = accept,
            httpClient = httpClient,
            startedAtNs = startedAtNs,
            lastReportNs = lastReportNs,
            expectedTotalBytes = expectedTotalBytes,
            onProgress = monotonicProgress,
        )
    }

    private suspend fun downloadChunksInParallel(
        url: String,
        destFile: File,
        totalBytes: Long,
        chunks: List<LongRange>,
        userAgent: String,
        referer: String,
        cookie: String,
        accept: String,
        httpClient: OkHttpClient,
        maxConcurrency: Int,
        startedAtNs: Long,
        lastReportNs: AtomicLong,
        onProgress: ((Long, Long, Long) -> Unit)?,
    ) = coroutineScope {
        RandomAccessFile(destFile, "rw").use { raf ->
            raf.setLength(totalBytes)
        }
        val semaphore = Semaphore(maxConcurrency.coerceIn(2, 16))
        val downloadedAtomic = AtomicLong(0L)

        FileChannel.open(destFile.toPath(), StandardOpenOption.WRITE).use { channel ->
            chunks
                .map { range ->
                    async(Dispatchers.IO) {
                        semaphore.withPermit {
                            downloadSingleChunkWithRetry(
                                url = url,
                                range = range,
                                totalBytes = totalBytes,
                                channel = channel,
                                userAgent = userAgent,
                                referer = referer,
                                cookie = cookie,
                                accept = accept,
                                httpClient = httpClient,
                                downloadedAtomic = downloadedAtomic,
                                startedAtNs = startedAtNs,
                                lastReportNs = lastReportNs,
                                onProgress = onProgress,
                            )
                        }
                    }
                }
                .awaitAll()
        }

        val finalSpeed = computeSpeedBytesPerSec(totalBytes, startedAtNs)
        onProgress?.invoke(totalBytes, totalBytes, finalSpeed)
    }

    private suspend fun downloadSingleChunkWithRetry(
        url: String,
        range: LongRange,
        totalBytes: Long,
        channel: FileChannel,
        userAgent: String,
        referer: String,
        cookie: String,
        accept: String,
        httpClient: OkHttpClient,
        downloadedAtomic: AtomicLong,
        startedAtNs: Long,
        lastReportNs: AtomicLong,
        onProgress: ((Long, Long, Long) -> Unit)?,
    ) {
        val expectedChunkLen = range.last - range.first + 1L
        var lastError: Throwable? = null
        for (attempt in 0 until 3) {
            currentCoroutineContext().ensureActive()
            var chunkWritten = 0L
            try {
                val req =
                    buildRequest(
                        url = url,
                        userAgent = userAgent,
                        referer = referer,
                        cookie = cookie,
                        accept = accept,
                        rangeHeader = "bytes=${range.first}-${range.last}",
                    )
                httpClient.newCall(req).execute().use { resp ->
                    if (resp.code != 206 && !(range.first == 0L && resp.isSuccessful)) {
                        throw IllegalStateException("Expected HTTP 206 for range ${range.first}-${range.last}, got ${resp.code}")
                    }
                    val body = resp.body ?: throw IllegalStateException("Empty range response body")
                    val buffer = ByteArray(IO_BUFFER_BYTES)
                    var writePos = range.first
                    body.byteStream().use { input ->
                        while (chunkWritten < expectedChunkLen) {
                            currentCoroutineContext().ensureActive()
                            val maxToRead = minOf(buffer.size.toLong(), expectedChunkLen - chunkWritten).toInt()
                            val read = input.read(buffer, 0, maxToRead)
                            if (read == -1) break
                            val byteBuf = ByteBuffer.wrap(buffer, 0, read)
                            var localPos = writePos
                            while (byteBuf.hasRemaining()) {
                                val written = channel.write(byteBuf, localPos)
                                localPos += written
                            }
                            writePos = localPos
                            chunkWritten += read
                            val globalDownloaded = downloadedAtomic.addAndGet(read.toLong())
                            maybeEmitProgress(
                                downloaded = globalDownloaded.coerceAtMost(totalBytes),
                                totalBytes = totalBytes,
                                startedAtNs = startedAtNs,
                                lastReportNs = lastReportNs,
                                onProgress = onProgress,
                            )
                        }
                    }
                }
                if (chunkWritten != expectedChunkLen) {
                    throw IllegalStateException(
                        "Incomplete chunk ${range.first}-${range.last}: $chunkWritten / $expectedChunkLen"
                    )
                }
                return
            } catch (err: Throwable) {
                if (chunkWritten > 0L) {
                    downloadedAtomic.addAndGet(-chunkWritten)
                }
                if (err is CancellationException) throw err
                lastError = err
                if (attempt < 2) {
                    delay(150L * (attempt + 1))
                }
            }
        }
        throw lastError ?: IllegalStateException("Parallel range chunk failed")
    }

    private suspend fun downloadSingleStream(
        url: String,
        destFile: File,
        userAgent: String,
        referer: String,
        cookie: String,
        accept: String,
        httpClient: OkHttpClient,
        startedAtNs: Long,
        lastReportNs: AtomicLong,
        expectedTotalBytes: Long = -1L,
        onProgress: ((Long, Long, Long) -> Unit)?,
    ): ParallelDownloadResult {
        val req =
            buildRequest(
                url = url,
                userAgent = userAgent,
                referer = referer,
                cookie = cookie,
                accept = accept,
                rangeHeader = null,
            )
        httpClient.newCall(req).execute().use { resp ->
            if (resp.code in 400..404) {
                throw HttpStatusException(resp.code)
            }
            if (!resp.isSuccessful) {
                throw HttpStatusException(resp.code)
            }
            val contentType =
                resp.header("Content-Type")
                    .orEmpty()
                    .substringBefore(';')
                    .trim()
                    .lowercase(Locale.US)
            if (contentType.startsWith("text/html")) {
                throw IllegalStateException("Remote server returned web page instead of media")
            }
            val expected =
                (resp.body?.contentLength() ?: -1L).let { len ->
                    if (len > 0L) len else expectedTotalBytes
                }
            val totalWritten =
                streamResponseToFile(
                    response = resp,
                    destFile = destFile,
                    expectedTotalBytes = expected,
                    startedAtNs = startedAtNs,
                    lastReportNs = lastReportNs,
                    onProgress = onProgress,
                )
            return ParallelDownloadResult(
                contentType = contentType,
                totalBytes = totalWritten,
                usedParallelRanges = false,
                chunkCount = 1,
            )
        }
    }

    private suspend fun streamResponseToFile(
        response: Response,
        destFile: File,
        expectedTotalBytes: Long,
        startedAtNs: Long,
        lastReportNs: AtomicLong,
        onProgress: ((Long, Long, Long) -> Unit)?,
    ): Long {
        val body = response.body ?: throw IllegalStateException("Empty response body")
        val buffer = ByteArray(IO_BUFFER_BYTES)
        var totalRead = 0L
        body.byteStream().use { input ->
            FileOutputStream(destFile).use { output ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = input.read(buffer)
                    if (read == -1) break
                    output.write(buffer, 0, read)
                    totalRead += read
                    maybeEmitProgress(
                        downloaded = totalRead,
                        totalBytes = expectedTotalBytes,
                        startedAtNs = startedAtNs,
                        lastReportNs = lastReportNs,
                        onProgress = onProgress,
                    )
                }
            }
        }
        val finalSpeed = computeSpeedBytesPerSec(totalRead, startedAtNs)
        onProgress?.invoke(totalRead, if (expectedTotalBytes > 0L) expectedTotalBytes else totalRead, finalSpeed)
        return totalRead
    }

    internal fun computeChunkPlan(totalBytes: Long, maxConcurrency: Int = DEFAULT_MAX_CONCURRENCY): List<LongRange> {
        if (totalBytes <= 0L) return emptyList()
        if (totalBytes < RANGE_THRESHOLD_BYTES) return listOf(0L until totalBytes)
        // Keep each range <= 4 MB so YouTube googlevideo CDN cannot throttle individual streams (>9 MB triggers throttling).
        val maxChunkBytes = 4L * 1024L * 1024L
        val desiredByWorkers =
            when {
                totalBytes >= 40L * 1024L * 1024L -> 6
                totalBytes >= 10L * 1024L * 1024L -> 4
                else -> 3
            }.coerceAtMost(maxConcurrency.coerceAtLeast(2))
        val desiredByMaxSize = ((totalBytes + maxChunkBytes - 1L) / maxChunkBytes).toInt()
        val desiredChunks =
            maxOf(desiredByWorkers, desiredByMaxSize)
                .coerceAtMost((totalBytes / MIN_CHUNK_BYTES).toInt().coerceAtLeast(1))
                .coerceAtMost(32)

        if (desiredChunks <= 1) return listOf(0L until totalBytes)

        val chunkSize = totalBytes / desiredChunks
        val ranges = ArrayList<LongRange>(desiredChunks)
        var offset = 0L
        for (idx in 0 until desiredChunks) {
            val end = if (idx == desiredChunks - 1) totalBytes - 1L else (offset + chunkSize - 1L)
            ranges.add(offset..end)
            offset = end + 1L
        }
        return ranges
    }

    internal fun parseContentRangeTotal(contentRange: String?): Long? {
        if (contentRange.isNullOrBlank()) return null
        return CONTENT_RANGE_TOTAL_REGEX.find(contentRange)?.groupValues?.getOrNull(1)?.toLongOrNull()
    }

    private fun buildRequest(
        url: String,
        userAgent: String,
        referer: String,
        cookie: String,
        accept: String,
        rangeHeader: String?,
    ): Request =
        Request.Builder()
            .url(url)
            .get()
            .header("User-Agent", userAgent)
            .header("Accept", accept)
            .apply {
                if (referer.isNotBlank()) header("Referer", referer)
                if (cookie.isNotBlank()) header("Cookie", cookie)
                if (!rangeHeader.isNullOrBlank()) header("Range", rangeHeader)
            }
            .build()

    private fun maybeEmitProgress(
        downloaded: Long,
        totalBytes: Long,
        startedAtNs: Long,
        lastReportNs: AtomicLong,
        onProgress: ((Long, Long, Long) -> Unit)?,
    ) {
        if (onProgress == null) return
        val now = System.nanoTime()
        val prev = lastReportNs.get()
        if ((prev == 0L || now - prev >= PROGRESS_INTERVAL_MS * 1_000_000L) && lastReportNs.compareAndSet(prev, now)) {
            onProgress(downloaded, totalBytes, computeSpeedBytesPerSec(downloaded, startedAtNs))
        }
    }

    private fun computeSpeedBytesPerSec(downloadedBytes: Long, startedAtNs: Long): Long {
        val elapsedNs = (System.nanoTime() - startedAtNs).coerceAtLeast(1L)
        return ((downloadedBytes.toDouble() * 1_000_000_000.0) / elapsedNs.toDouble()).toLong()
    }

    fun formatSpeedText(speedBytesPerSec: Long): String {
        if (speedBytesPerSec <= 0L) return ""
        val kbps = speedBytesPerSec / 1024.0
        val mbps = kbps / 1024.0
        return when {
            mbps >= 100.0 -> String.format(Locale.US, "%.0fMB/s", mbps)
            mbps >= 1.0 -> String.format(Locale.US, "%.1fMB/s", mbps)
            kbps >= 1.0 -> String.format(Locale.US, "%.0fKB/s", kbps)
            else -> "${speedBytesPerSec}B/s"
        }
    }
}
