package com.bettertube.app.util.telemetry

import android.os.Build
import com.bettertube.app.BuildConfig
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

sealed interface PacketSendResult {
    data class Accepted(
        val nextFlushSec: Long,
        val deduplicated: Boolean,
        val acceptedCount: Int,
    ) : PacketSendResult

    data class RetryLater(val retryAfterSec: Long) : PacketSendResult

    data class DropPacket(val reason: String) : PacketSendResult
}

interface TelemetryPacketTransport {
    fun send(packet: TelemetryPacket): PacketSendResult
}

internal object TelemetryJson {
    val codec: Json =
        Json {
            encodeDefaults = true
            ignoreUnknownKeys = true
            explicitNulls = false
        }
}

/**
 * Sends batched gzip JSON packets over HTTPS to the BetterTube Cloudflare Worker proxy.
 * Contains zero PostHog API keys—the Worker injects the secret server-side.
 */
class OkHttpTelemetryPacketTransport(
    private val endpointUrl: String = TelemetrySanitizer.DEFAULT_WORKER_URL,
    private val client: OkHttpClient = defaultClient(),
) : TelemetryPacketTransport {

    override fun send(packet: TelemetryPacket): PacketSendResult {
        if (!TelemetrySanitizer.isValidWorkerUrl(endpointUrl)) {
            return PacketSendResult.DropPacket("invalid_worker_url")
        }

        val jsonBytes =
            runCatching {
                TelemetryJson.codec.encodeToString(TelemetryPacket.serializer(), packet)
                    .toByteArray(Charsets.UTF_8)
            }.getOrElse {
                return PacketSendResult.DropPacket("serialization_failed")
            }

        val shouldGzip = jsonBytes.size > GZIP_THRESHOLD_BYTES
        val wireBytes = if (shouldGzip) gzipCompress(jsonBytes) else jsonBytes
        if (wireBytes.size > MAX_COMPRESSED_BYTES) {
            return PacketSendResult.DropPacket("payload_too_large")
        }

        val userAgent = "BetterTube/${BuildConfig.VERSION_NAME} (Android ${Build.VERSION.SDK_INT})"
        val requestBuilder =
            Request.Builder()
                .url(endpointUrl)
                .header("Content-Type", JSON_CONTENT_TYPE)
                .header("X-BetterTube-Schema", TelemetryPacket.SCHEMA_VERSION.toString())
                .header("User-Agent", userAgent)
                .post(wireBytes.toRequestBody(JSON_MEDIA_TYPE))

        if (shouldGzip) {
            requestBuilder.header("Content-Encoding", "gzip")
        }

        return try {
            client.newCall(requestBuilder.build()).execute().use { response ->
                val code = response.code
                when {
                    code == 202 || code == 200 -> {
                        val bodyText = response.body?.string().orEmpty()
                        val parsed =
                            runCatching {
                                TelemetryJson.codec.decodeFromString(
                                    TelemetryPacketResponse.serializer(),
                                    bodyText,
                                )
                            }.getOrNull()
                        val nextFlush = (parsed?.nextFlushSec ?: 60L).coerceIn(MIN_FLUSH_SEC, MAX_FLUSH_SEC)
                        PacketSendResult.Accepted(
                            nextFlushSec = nextFlush,
                            deduplicated = parsed?.deduplicated ?: false,
                            acceptedCount = parsed?.acceptedCount ?: packet.totalItemCount(),
                        )
                    }
                    code == 429 -> {
                        val retryAfter =
                            response.header("Retry-After")?.toLongOrNull()?.coerceIn(10L, 600L)
                                ?: DEFAULT_RETRY_AFTER_SEC
                        PacketSendResult.RetryLater(retryAfter)
                    }
                    code in 500..599 -> PacketSendResult.RetryLater(DEFAULT_RETRY_AFTER_SEC)
                    else -> PacketSendResult.DropPacket("http_$code")
                }
            }
        } catch (_: IOException) {
            PacketSendResult.RetryLater(DEFAULT_RETRY_AFTER_SEC)
        } catch (_: Exception) {
            PacketSendResult.DropPacket("unexpected_transport_error")
        }
    }

    companion object {
        private const val JSON_CONTENT_TYPE = "application/json"
        private val JSON_MEDIA_TYPE = JSON_CONTENT_TYPE.toMediaType()
        internal const val GZIP_THRESHOLD_BYTES = 2_048
        internal const val MAX_COMPRESSED_BYTES = 131_072 // 128 KB
        private const val DEFAULT_RETRY_AFTER_SEC = 60L
        private const val MIN_FLUSH_SEC = 30L
        private const val MAX_FLUSH_SEC = 600L

        private fun defaultClient(): OkHttpClient =
            OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
                .retryOnConnectionFailure(false)
                .build()
    }
}

/**
 * Bounded on-device disk queue (max 20 packets / 1 MB) for offline retries and
 * fatal crash packets persisted before process termination.
 */
internal class TelemetryDiskQueue(private val queueDir: File) {
    private val lock = Any()

    fun enqueue(packet: TelemetryPacket): Boolean =
        synchronized(lock) {
            runCatching {
                if (!queueDir.exists()) queueDir.mkdirs()
                val jsonBytes =
                    TelemetryJson.codec.encodeToString(TelemetryPacket.serializer(), packet)
                        .toByteArray(Charsets.UTF_8)
                if (jsonBytes.size > MAX_SINGLE_FILE_BYTES) return false

                val tempFile = File(queueDir, "${packet.sentAtMs}_${packet.packetId}.json.tmp")
                val finalFile = File(queueDir, "${packet.sentAtMs}_${packet.packetId}.json")
                tempFile.writeBytes(jsonBytes)
                if (!tempFile.renameTo(finalFile)) {
                    tempFile.copyTo(finalFile, overwrite = true)
                    tempFile.delete()
                }
                enforceLimitsLocked()
                true
            }.getOrDefault(false)
        }

    fun drainBatch(maxItems: Int = 5): List<Pair<File, TelemetryPacket>> =
        synchronized(lock) {
            if (!queueDir.exists()) return emptyList()
            val files =
                queueDir.listFiles { f -> f.isFile && f.name.endsWith(".json") }
                    ?.sortedBy { it.name }
                    .orEmpty()
            val batch = ArrayList<Pair<File, TelemetryPacket>>(maxItems)
            for (file in files) {
                if (batch.size >= maxItems) break
                val parsed =
                    runCatching {
                        val text = file.readText(Charsets.UTF_8)
                        TelemetryJson.codec.decodeFromString(TelemetryPacket.serializer(), text)
                    }.getOrNull()
                if (parsed == null) {
                    runCatching { file.delete() }
                } else {
                    batch.add(file to parsed)
                }
            }
            batch
        }

    fun delete(file: File) {
        synchronized(lock) {
            runCatching { file.delete() }
        }
    }

    private fun enforceLimitsLocked() {
        val files =
            queueDir.listFiles { f -> f.isFile && f.name.endsWith(".json") }
                ?.sortedBy { it.name }
                ?.toMutableList()
                ?: return
        var totalBytes = files.sumOf { it.length() }
        while (files.size > MAX_PACKETS || totalBytes > MAX_TOTAL_BYTES) {
            val oldest = files.removeFirstOrNull() ?: break
            totalBytes -= oldest.length()
            runCatching { oldest.delete() }
        }
    }

    companion object {
        private const val MAX_PACKETS = 20
        private const val MAX_TOTAL_BYTES = 1_048_576L // 1 MB
        private const val MAX_SINGLE_FILE_BYTES = 262_144 // 256 KB
    }
}
