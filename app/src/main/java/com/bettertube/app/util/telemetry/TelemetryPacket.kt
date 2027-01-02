package com.bettertube.app.util.telemetry

import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

/**
 * Wire models matching `backend/worker.md` Packet Schema v1.
 * All field names are snake_case to match the Cloudflare Worker validator verbatim.
 */
@Serializable
data class TelemetryPacket(
    @SerialName("schema_version") val schemaVersion: Int = SCHEMA_VERSION,
    @SerialName("packet_id") val packetId: String,
    @SerialName("sent_at_ms") val sentAtMs: Long,
    @SerialName("anon_id") val anonId: String,
    val app: TelemetryAppInfo,
    val device: TelemetryDeviceInfo,
    val events: List<TelemetryEventItem> = emptyList(),
    val kpis: List<TelemetryKpiItem> = emptyList(),
    val traces: List<TelemetryTraceItem> = emptyList(),
    val logs: List<TelemetryLogItem> = emptyList(),
    val crashes: List<TelemetryCrashItem> = emptyList(),
) {
    fun totalItemCount(): Int = events.size + kpis.size + traces.size + logs.size + crashes.size

    companion object {
        const val SCHEMA_VERSION = 1
    }
}

@Serializable
data class TelemetryAppInfo(
    val version: String,
    @SerialName("build_code") val buildCode: Int,
    val abi: String,
    val debug: Boolean,
)

@Serializable
data class TelemetryDeviceInfo(
    @SerialName("android_api") val androidApi: Int,
    val manufacturer: String,
    val language: String,
    val region: String,
    @SerialName("theme_mode") val themeMode: String,
    @SerialName("network_type") val networkType: String,
    @SerialName("is_youtube_signed_in") val isYouTubeSignedIn: Boolean,
)

@Serializable
data class TelemetryEventItem(
    val event: String,
    @SerialName("ts_ms") val tsMs: Long,
    val props: Map<String, JsonElement> = emptyMap(),
)

@Serializable
data class TelemetryKpiItem(
    @SerialName("window_start_ms") val windowStartMs: Long,
    @SerialName("window_end_ms") val windowEndMs: Long,
    @SerialName("active_sec") val activeSec: Long,
    @SerialName("downloads_queued") val downloadsQueued: Int,
    @SerialName("downloads_completed") val downloadsCompleted: Int,
    @SerialName("downloads_failed") val downloadsFailed: Int,
    @SerialName("downloads_canceled") val downloadsCanceled: Int,
    @SerialName("downloads_retried") val downloadsRetried: Int,
    @SerialName("metadata_fetches") val metadataFetches: Int,
    @SerialName("metadata_failures") val metadataFailures: Int,
    @SerialName("browser_fallbacks") val browserFallbacks: Int,
    @SerialName("avg_download_ms") val avgDownloadMs: Long,
    @SerialName("avg_metadata_ms") val avgMetadataMs: Long,
)

@Serializable
data class TelemetryTraceItem(
    @SerialName("span_id") val spanId: String,
    val operation: String,
    val platform: String? = null,
    @SerialName("ts_ms") val tsMs: Long,
    @SerialName("duration_ms") val durationMs: Long,
    val outcome: String,
    @SerialName("error_category") val errorCategory: String? = null,
)

@Serializable
data class TelemetryLogItem(
    val level: String,
    val tag: String,
    val code: String,
    val message: String,
    val platform: String? = null,
    @SerialName("ts_ms") val tsMs: Long,
)

@Serializable
data class TelemetryCrashItem(
    @SerialName("crash_id") val crashId: String,
    val fatal: Boolean,
    val source: String,
    @SerialName("thread_group") val threadGroup: String,
    @SerialName("exception_class") val exceptionClass: String,
    @SerialName("error_category") val errorCategory: String,
    @SerialName("sanitized_message") val sanitizedMessage: String,
    @SerialName("sanitized_stack_top") val sanitizedStackTop: List<String>,
    @SerialName("app_version") val appVersion: String,
    @SerialName("yt_dlp_version") val ytDlpVersion: String? = null,
    @SerialName("ffmpeg_ready") val ffmpegReady: Boolean,
    @SerialName("ts_ms") val tsMs: Long,
)

@Serializable
data class TelemetryPacketResponse(
    val ok: Boolean = false,
    @SerialName("packet_id") val packetId: String = "",
    @SerialName("accepted_count") val acceptedCount: Int = 0,
    @SerialName("dropped_count") val droppedCount: Int = 0,
    val deduplicated: Boolean = false,
    @SerialName("server_time_ms") val serverTimeMs: Long = 0L,
    @SerialName("next_flush_sec") val nextFlushSec: Long = 60L,
)

internal fun Map<String, Any>.toJsonElementMap(): Map<String, JsonElement> {
    val result = LinkedHashMap<String, JsonElement>(size)
    for ((key, value) in this) {
        result[key] = value.toSafeJsonElement()
    }
    return result
}

private fun Any.toSafeJsonElement(): JsonElement =
    when (this) {
        is Boolean -> JsonPrimitive(this)
        is Int -> JsonPrimitive(this)
        is Long -> JsonPrimitive(this)
        is Double -> if (isFinite()) JsonPrimitive(this) else JsonNull
        is Float -> if (isFinite()) JsonPrimitive(this.toDouble()) else JsonNull
        is String -> JsonPrimitive(this)
        else -> JsonNull
    }

internal fun gzipCompress(rawBytes: ByteArray): ByteArray {
    val out = ByteArrayOutputStream(rawBytes.size.coerceAtMost(8192))
    GZIPOutputStream(out).use { gzip ->
        gzip.write(rawBytes)
    }
    return out.toByteArray()
}
