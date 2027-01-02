package com.bettertube.app.util.telemetry

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import com.bettertube.app.BuildConfig
import com.bettertube.app.util.AccountAuthManager
import com.bettertube.app.util.DarkThemePreference
import com.bettertube.app.util.PreferenceUtil
import com.bettertube.app.util.PreferenceUtil.getString
import com.bettertube.app.util.YT_DLP_VERSION
import com.bettertube.app.util.getCurrentAppLocale
import com.tencent.mmkv.MMKV
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Abstraction for event delivery so unit tests can inspect sanitized telemetry payloads
 * without making network requests.
 */
interface TelemetrySink {
    fun capture(event: String, distinctId: String, properties: Map<String, Any>)

    fun screen(screenName: String, properties: Map<String, Any>)

    fun flush()
}

/**
 * Central, always-on, anonymous telemetry gateway for BetterTube.
 *
 * Bundles allowlisted events, 60-second KPI rollups, operation traces, scrubbed
 * WARN/ERROR logs, and sanitized crash reports into a single batched packet (gzipped
 * when > 2 KB) sent to the private BetterTube Cloudflare Worker proxy.
 *
 * ZERO PostHog API keys are packaged inside the Android APK; the Worker validates,
 * rate-limits, scrubs, and forwards packets to PostHog Cloud server-side.
 * All data uses a random install-local UUID stored in MMKV and is NEVER linked to
 * the user's YouTube account, cookies, search text, URLs, titles, or Vault.
 */
object BetterTubeTelemetry {
    private const val MMKV_ANONYMOUS_ID_KEY = "telemetry_anonymous_id"
    private const val RAGE_TAP_THRESHOLD = 3
    private const val RAGE_TAP_WINDOW_MS = 1_500L
    private const val TAB_OSCILLATION_THRESHOLD = 4
    private const val TAB_OSCILLATION_WINDOW_MS = 8_000L

    // Packet batching thresholds aligned with backend/worker.md
    private const val DEFAULT_FLUSH_INTERVAL_SEC = 60L
    private const val MAX_BUFFER_ITEMS = 50
    private const val MAX_EVENTS_PER_PACKET = 100
    private const val MAX_KPIS_PER_PACKET = 10
    private const val MAX_TRACES_PER_PACKET = 50
    private const val MAX_LOGS_PER_PACKET = 40
    private const val MAX_CRASHES_PER_PACKET = 10

    private val initialized = AtomicBoolean(false)
    private val flushing = AtomicBoolean(false)
    private val flushIntervalSec = AtomicLong(DEFAULT_FLUSH_INTERVAL_SEC)
    @Volatile private var backoffUntilMs: Long = 0L

    @Volatile private var sink: TelemetrySink? = null
    @Volatile private var transport: TelemetryPacketTransport? = null
    @Volatile private var diskQueue: TelemetryDiskQueue? = null
    @Volatile private var appContext: Context? = null
    @Volatile private var anonymousId: String = ""
    @Volatile private var clockMs: () -> Long = { System.currentTimeMillis() }
    @Volatile private var ffmpegReadyFlag: Boolean = false

    private val scheduler =
        Executors.newSingleThreadScheduledExecutor { runnable ->
            Thread(runnable, "bettertube-telemetry").apply { isDaemon = true }
        }
    @Volatile private var scheduledFlush: ScheduledFuture<*>? = null

    // Active session & screen dwell state
    private val stateLock = Any()
    private var sessionStartMs: Long = 0L
    private var sessionEntrySource: String = "launcher"
    private var currentScreenName: String? = null
    private var currentScreenEnteredMs: Long = 0L
    private var currentScreenActionsCount: Int = 0
    private var previousScreenName: String? = null

    // Buffered packet buckets
    private val bufferLock = Any()
    private val bufferedEvents = ArrayList<TelemetryEventItem>()
    private val bufferedKpis = ArrayList<TelemetryKpiItem>()
    private val bufferedTraces = ArrayList<TelemetryTraceItem>()
    private val bufferedLogs = ArrayList<TelemetryLogItem>()
    private val bufferedCrashes = ArrayList<TelemetryCrashItem>()

    // Per-window KPI accumulator (rolled up into kpis[] on every flush)
    private var kpiWindowStartMs: Long = 0L
    private var kpiActiveStartMs: Long = 0L
    private var kpiAccumulatedActiveMs: Long = 0L
    private var kpiDownloadsQueued: Int = 0
    private var kpiDownloadsCompleted: Int = 0
    private var kpiDownloadsFailed: Int = 0
    private var kpiDownloadsCanceled: Int = 0
    private var kpiDownloadsRetried: Int = 0
    private var kpiMetadataFetches: Int = 0
    private var kpiMetadataFailures: Int = 0
    private var kpiBrowserFallbacks: Int = 0
    private var kpiDownloadDurationSumMs: Long = 0L
    private var kpiDownloadDurationCount: Int = 0
    private var kpiMetadataLatencySumMs: Long = 0L
    private var kpiMetadataLatencyCount: Int = 0

    // Per-flow lifecycle timing
    private data class ActiveFlow(
        val flowName: TelemetryFlowName,
        val startedMs: Long,
        var stepReached: String,
        val platform: String?,
    )

    private val activeFlows = ConcurrentHashMap<String, ActiveFlow>()
    private val activeDownloadStarts = ConcurrentHashMap<String, Long>()
    private val downloadRetryCounts = ConcurrentHashMap<String, Int>()
    private val lastSourceSurfaceByUrl = ConcurrentHashMap<String, TelemetrySourceSurface>()

    // Confusion detectors
    private val tapHistoryByTarget = HashMap<String, ArrayDeque<Long>>()
    private val tabSwitchHistory = ArrayDeque<Pair<String, Long>>()
    private var lastTabSwitchActionBaseline: Int = 0
    private var lastFilterResetScreen: String? = null
    private var filterResetHistory = ArrayDeque<Long>()

    fun initialize(application: Application) {
        appContext = application.applicationContext
        if (initialized.getAndSet(true)) return
        anonymousId = loadOrCreateAnonymousId()
        diskQueue = TelemetryDiskQueue(File(application.filesDir, "telemetry_queue"))
        transport = OkHttpTelemetryPacketTransport(TelemetrySanitizer.resolveWorkerEndpoint())
        synchronized(bufferLock) {
            kpiWindowStartMs = clockMs()
        }
        // Upload any deferred crash or offline packets shortly after startup.
        scheduler.schedule({ flushInternal(forceDiskDrain = true) }, 5L, TimeUnit.SECONDS)
    }

    fun markFfmpegReady(ready: Boolean) {
        ffmpegReadyFlag = ready
    }

    /** Installs a fake sink/transport and monotonic clock for deterministic Robolectric/JVM tests. */
    internal fun installTestHarness(
        testSink: TelemetrySink,
        testDistinctId: String = "test-anon-uuid",
        testClockMs: () -> Long = { System.currentTimeMillis() },
        testTransport: TelemetryPacketTransport? = null,
    ) {
        cancelScheduledFlush()
        synchronized(stateLock) {
            sink = testSink
            transport = testTransport
            diskQueue = null
            anonymousId = testDistinctId
            clockMs = testClockMs
            sessionStartMs = 0L
            currentScreenName = null
            currentScreenEnteredMs = 0L
            currentScreenActionsCount = 0
            previousScreenName = null
            tapHistoryByTarget.clear()
            tabSwitchHistory.clear()
            filterResetHistory.clear()
            lastFilterResetScreen = null
            ffmpegReadyFlag = false
            backoffUntilMs = 0L
            flushIntervalSec.set(DEFAULT_FLUSH_INTERVAL_SEC)
        }
        synchronized(bufferLock) {
            bufferedEvents.clear()
            bufferedKpis.clear()
            bufferedTraces.clear()
            bufferedLogs.clear()
            bufferedCrashes.clear()
            resetKpiCountersLocked(testClockMs())
        }
        activeFlows.clear()
        activeDownloadStarts.clear()
        downloadRetryCounts.clear()
        lastSourceSurfaceByUrl.clear()
    }

    internal fun resetTestHarness() {
        cancelScheduledFlush()
        synchronized(stateLock) {
            sink = null
            transport = null
            diskQueue = null
            clockMs = { System.currentTimeMillis() }
            sessionStartMs = 0L
            currentScreenName = null
            currentScreenEnteredMs = 0L
            currentScreenActionsCount = 0
            previousScreenName = null
            tapHistoryByTarget.clear()
            tabSwitchHistory.clear()
            filterResetHistory.clear()
            lastFilterResetScreen = null
            backoffUntilMs = 0L
            flushIntervalSec.set(DEFAULT_FLUSH_INTERVAL_SEC)
        }
        synchronized(bufferLock) {
            bufferedEvents.clear()
            bufferedKpis.clear()
            bufferedTraces.clear()
            bufferedLogs.clear()
            bufferedCrashes.clear()
            resetKpiCountersLocked(clockMs())
        }
        activeFlows.clear()
        activeDownloadStarts.clear()
        downloadRetryCounts.clear()
        lastSourceSurfaceByUrl.clear()
    }

    /** Builds a snapshot packet of currently buffered items (without clearing disk) for testing. */
    internal fun drainCurrentPacketForTest(): TelemetryPacket? {
        val now = clockMs()
        return buildAndDrainPacket(now)
    }

    private fun loadOrCreateAnonymousId(): String =
        runCatching {
            val mmkv = MMKV.defaultMMKV()
            val existing = mmkv.decodeString(MMKV_ANONYMOUS_ID_KEY, null)?.trim()
            if (!existing.isNullOrEmpty() && isUuidLike(existing)) {
                existing
            } else {
                UUID.randomUUID().toString().also { generated ->
                    mmkv.encode(MMKV_ANONYMOUS_ID_KEY, generated)
                }
            }
        }.getOrElse { UUID.randomUUID().toString() }

    private fun isUuidLike(value: String): Boolean =
        runCatching { UUID.fromString(value); true }.getOrDefault(false)

    private fun resolveThemeMode(): String {
        val settings = runCatching { PreferenceUtil.AppSettingsStateFlow.value }.getOrNull()
        return when (settings?.darkTheme?.darkThemeValue) {
            DarkThemePreference.OFF -> "light"
            DarkThemePreference.FOLLOW_SYSTEM -> "system"
            else -> "dark"
        }
    }

    private fun buildAppInfo(): TelemetryAppInfo {
        val primaryAbi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty().ifBlank { "unknown" }
        return TelemetryAppInfo(
            version = BuildConfig.VERSION_NAME,
            buildCode = BuildConfig.VERSION_CODE,
            abi = primaryAbi.take(24),
            debug = BuildConfig.DEBUG,
        )
    }

    private fun buildDeviceInfo(): TelemetryDeviceInfo {
        val isSignedIn = runCatching { AccountAuthManager.accountState.value.isSignedIn }.getOrDefault(false)
        val region = runCatching { PreferenceUtil.resolveEffectiveRegionCode() }.getOrDefault("US")
        val lang = runCatching { getCurrentAppLocale()?.language }.getOrNull().orEmpty().ifBlank { "en" }
        return TelemetryDeviceInfo(
            androidApi = Build.VERSION.SDK_INT,
            manufacturer = Build.MANUFACTURER.orEmpty().ifBlank { "unknown" }.take(32),
            language = lang.take(12),
            region = region.take(12),
            themeMode = resolveThemeMode(),
            networkType = currentNetworkType(),
            isYouTubeSignedIn = isSignedIn,
        )
    }

    private fun buildSuperProperties(): Map<String, Any> {
        val device = buildDeviceInfo()
        val raw =
            mapOf<String, Any?>(
                "app_version" to BuildConfig.VERSION_NAME,
                "app_build_code" to BuildConfig.VERSION_CODE,
                "android_api" to device.androidApi,
                "device_manufacturer" to device.manufacturer,
                "app_language" to device.language,
                "content_region" to device.region,
                "theme_mode" to device.themeMode,
                "is_youtube_signed_in" to device.isYouTubeSignedIn,
                "is_debug" to BuildConfig.DEBUG,
                "build_channel" to if (BuildConfig.DEBUG) "debug" else "release",
                "environment" to if (BuildConfig.DEBUG) "debug" else "production",
            )
        return TelemetrySanitizer.sanitizeProperties(raw)
    }

    private fun buildChannelTags(): Map<String, Any> =
        mapOf(
            "is_debug" to BuildConfig.DEBUG,
            "build_channel" to if (BuildConfig.DEBUG) "debug" else "release",
            "environment" to if (BuildConfig.DEBUG) "debug" else "production",
        )

    private fun emit(event: String, rawProperties: Map<String, Any?> = emptyMap()) {
        if (event !in TelemetryEvents.ALL_EVENTS) return
        val id = anonymousId.ifBlank { return }
        val sanitizedEventProps =
            LinkedHashMap<String, Any>(buildChannelTags()).apply {
                putAll(TelemetrySanitizer.sanitizeProperties(rawProperties))
            }
        val now = clockMs()

        sink?.let { activeSink ->
            val merged = LinkedHashMap<String, Any>(buildSuperProperties())
            merged.putAll(sanitizedEventProps)
            runCatching { activeSink.capture(event, id, merged) }
        }

        val shouldFlushNow: Boolean =
            synchronized(bufferLock) {
                if (bufferedEvents.size >= MAX_EVENTS_PER_PACKET) {
                    bufferedEvents.removeAt(0)
                }
                bufferedEvents.add(
                    TelemetryEventItem(
                        event = event,
                        tsMs = now,
                        props = sanitizedEventProps.toJsonElementMap(),
                    )
                )
                totalBufferedCountLocked() >= MAX_BUFFER_ITEMS
            }

        if (shouldFlushNow && transport != null && sink == null) {
            scheduleAsyncFlush()
        }
    }

    private fun totalBufferedCountLocked(): Int =
        bufferedEvents.size + bufferedKpis.size + bufferedTraces.size + bufferedLogs.size + bufferedCrashes.size

    private fun resetKpiCountersLocked(windowStart: Long) {
        kpiWindowStartMs = windowStart
        kpiDownloadsQueued = 0
        kpiDownloadsCompleted = 0
        kpiDownloadsFailed = 0
        kpiDownloadsCanceled = 0
        kpiDownloadsRetried = 0
        kpiMetadataFetches = 0
        kpiMetadataFailures = 0
        kpiBrowserFallbacks = 0
        kpiDownloadDurationSumMs = 0L
        kpiDownloadDurationCount = 0
        kpiMetadataLatencySumMs = 0L
        kpiMetadataLatencyCount = 0
        kpiAccumulatedActiveMs = 0L
        if (kpiActiveStartMs > 0L) {
            kpiActiveStartMs = windowStart
        }
    }

    private fun snapshotKpiItemLocked(now: Long): TelemetryKpiItem? {
        val activeMs =
            kpiAccumulatedActiveMs +
                if (kpiActiveStartMs > 0L) (now - kpiActiveStartMs).coerceAtLeast(0L) else 0L
        val activeSec = activeMs / 1_000L
        val hasActivity =
            activeSec > 0L ||
                kpiDownloadsQueued > 0 ||
                kpiDownloadsCompleted > 0 ||
                kpiDownloadsFailed > 0 ||
                kpiDownloadsCanceled > 0 ||
                kpiDownloadsRetried > 0 ||
                kpiMetadataFetches > 0 ||
                kpiMetadataFailures > 0 ||
                kpiBrowserFallbacks > 0
        if (!hasActivity) return null

        val avgDownloadMs =
            if (kpiDownloadDurationCount > 0) kpiDownloadDurationSumMs / kpiDownloadDurationCount else 0L
        val avgMetadataMs =
            if (kpiMetadataLatencyCount > 0) kpiMetadataLatencySumMs / kpiMetadataLatencyCount else 0L
        val startMs = if (kpiWindowStartMs > 0L) kpiWindowStartMs else now
        val item =
            TelemetryKpiItem(
                windowStartMs = startMs,
                windowEndMs = now.coerceAtLeast(startMs),
                activeSec = activeSec,
                downloadsQueued = kpiDownloadsQueued,
                downloadsCompleted = kpiDownloadsCompleted,
                downloadsFailed = kpiDownloadsFailed,
                downloadsCanceled = kpiDownloadsCanceled,
                downloadsRetried = kpiDownloadsRetried,
                metadataFetches = kpiMetadataFetches,
                metadataFailures = kpiMetadataFailures,
                browserFallbacks = kpiBrowserFallbacks,
                avgDownloadMs = avgDownloadMs,
                avgMetadataMs = avgMetadataMs,
            )
        resetKpiCountersLocked(now)
        return item
    }

    private fun buildAndDrainPacket(now: Long): TelemetryPacket? {
        val id = anonymousId.ifBlank { return null }
        val events: List<TelemetryEventItem>
        val kpis: List<TelemetryKpiItem>
        val traces: List<TelemetryTraceItem>
        val logs: List<TelemetryLogItem>
        val crashes: List<TelemetryCrashItem>

        synchronized(bufferLock) {
            snapshotKpiItemLocked(now)?.let { kpi ->
                if (bufferedKpis.size >= MAX_KPIS_PER_PACKET) bufferedKpis.removeAt(0)
                bufferedKpis.add(kpi)
            }
            if (totalBufferedCountLocked() == 0) return null

            events = bufferedEvents.take(MAX_EVENTS_PER_PACKET)
            kpis = bufferedKpis.take(MAX_KPIS_PER_PACKET)
            traces = bufferedTraces.take(MAX_TRACES_PER_PACKET)
            logs = bufferedLogs.take(MAX_LOGS_PER_PACKET)
            crashes = bufferedCrashes.take(MAX_CRASHES_PER_PACKET)

            bufferedEvents.subList(0, events.size).clear()
            bufferedKpis.subList(0, kpis.size).clear()
            bufferedTraces.subList(0, traces.size).clear()
            bufferedLogs.subList(0, logs.size).clear()
            bufferedCrashes.subList(0, crashes.size).clear()
        }

        return TelemetryPacket(
            schemaVersion = TelemetryPacket.SCHEMA_VERSION,
            packetId = UUID.randomUUID().toString(),
            sentAtMs = now,
            anonId = id,
            app = buildAppInfo(),
            device = buildDeviceInfo(),
            events = events,
            kpis = kpis,
            traces = traces,
            logs = logs,
            crashes = crashes,
        )
    }

    private fun schedulePeriodicFlush() {
        cancelScheduledFlush()
        if (transport == null || sink != null) return
        val interval = flushIntervalSec.get().coerceIn(30L, 600L)
        scheduledFlush =
            scheduler.scheduleWithFixedDelay(
                { flushInternal(forceDiskDrain = false) },
                interval,
                interval,
                TimeUnit.SECONDS,
            )
    }

    private fun cancelScheduledFlush() {
        scheduledFlush?.cancel(false)
        scheduledFlush = null
    }

    private fun scheduleAsyncFlush() {
        scheduler.execute { flushInternal(forceDiskDrain = false) }
    }

    private fun flushInternal(forceDiskDrain: Boolean) {
        val activeTransport = transport ?: return
        val now = clockMs()
        if (!forceDiskDrain && now < backoffUntilMs) return
        if (!flushing.compareAndSet(false, true)) return

        try {
            val queue = diskQueue
            // 1. Drain current in-memory buffer into a packet and send (or persist offline).
            val freshPacket = buildAndDrainPacket(now)
            if (freshPacket != null) {
                if (currentNetworkType() == "offline") {
                    queue?.enqueue(freshPacket)
                    return
                }
                when (val result = activeTransport.send(freshPacket)) {
                    is PacketSendResult.Accepted -> {
                        if (BuildConfig.DEBUG) {
                            runCatching {
                                android.util.Log.d(
                                    "BetterTubeTelemetry",
                                    "Packet sent (${freshPacket.totalItemCount()} items, accepted=${result.acceptedCount}, dedup=${result.deduplicated}, next=${result.nextFlushSec}s)",
                                )
                            }
                        }
                        backoffUntilMs = 0L
                        val previous = flushIntervalSec.getAndSet(result.nextFlushSec)
                        if (previous != result.nextFlushSec && scheduledFlush != null) {
                            schedulePeriodicFlush()
                        }
                    }
                    is PacketSendResult.RetryLater -> {
                        if (BuildConfig.DEBUG) {
                            runCatching {
                                android.util.Log.w(
                                    "BetterTubeTelemetry",
                                    "Packet queued for retry in ${result.retryAfterSec}s (${freshPacket.totalItemCount()} items)",
                                )
                            }
                        }
                        backoffUntilMs = clockMs() + (result.retryAfterSec * 1_000L)
                        queue?.enqueue(freshPacket)
                        return
                    }
                    is PacketSendResult.DropPacket -> {
                        if (BuildConfig.DEBUG) {
                            runCatching {
                                android.util.Log.w(
                                    "BetterTubeTelemetry",
                                    "Packet dropped: ${result.reason}",
                                )
                            }
                        }
                    }
                }
            }

            // 2. Retry any queued offline/crash packets while online.
            if (queue != null && currentNetworkType() != "offline") {
                val pending = queue.drainBatch(maxItems = 5)
                for ((file, packet) in pending) {
                    when (val result = activeTransport.send(packet)) {
                        is PacketSendResult.Accepted -> {
                            queue.delete(file)
                            backoffUntilMs = 0L
                        }
                        is PacketSendResult.RetryLater -> {
                            backoffUntilMs = clockMs() + (result.retryAfterSec * 1_000L)
                            break
                        }
                        is PacketSendResult.DropPacket -> {
                            queue.delete(file)
                        }
                    }
                }
            }
        } finally {
            flushing.set(false)
        }
    }

    private fun currentNetworkType(): String {
        val ctx = appContext ?: return "unknown"
        return runCatching {
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return "unknown"
            val network = cm.activeNetwork ?: return "offline"
            val caps = cm.getNetworkCapabilities(network) ?: return "offline"
            when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "cellular"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ethernet"
                else -> "other"
            }
        }.getOrDefault("unknown")
    }

    // =========================================================================
    // New Worker-aligned collectors: Traces, Logs, Crashes
    // =========================================================================

    fun recordTrace(
        operation: String,
        durationMs: Long,
        outcome: String,
        platform: String? = null,
        errorCategory: TelemetryErrorCategory? = null,
    ) {
        val cleanOp = operation.trim().lowercase()
        if (cleanOp !in TelemetrySanitizer.ALLOWED_TRACE_OPERATIONS) return
        val cleanOutcome = if (outcome.equals("ok", ignoreCase = true)) "ok" else "error"
        val spanId = UUID.randomUUID().toString().replace("-", "").take(12)
        val item =
            TelemetryTraceItem(
                spanId = spanId,
                operation = cleanOp,
                platform = platform?.take(32),
                tsMs = clockMs(),
                durationMs = durationMs.coerceAtLeast(0L),
                outcome = cleanOutcome,
                errorCategory = errorCategory?.wireName,
            )
        val shouldFlushNow =
            synchronized(bufferLock) {
                if (bufferedTraces.size >= MAX_TRACES_PER_PACKET) bufferedTraces.removeAt(0)
                bufferedTraces.add(item)
                totalBufferedCountLocked() >= MAX_BUFFER_ITEMS
            }
        if (shouldFlushNow && transport != null && sink == null) {
            scheduleAsyncFlush()
        }
    }

    fun recordLog(
        level: String,
        tag: String,
        code: String,
        message: String,
        platform: String? = null,
    ) {
        val cleanLevel = level.trim().uppercase()
        if (cleanLevel !in TelemetrySanitizer.ALLOWED_LOG_LEVELS) return
        // Skip INFO logs on-device to conserve bandwidth & Worker/PostHog quota.
        if (cleanLevel == "INFO") return
        val item =
            TelemetryLogItem(
                level = cleanLevel,
                tag = TelemetrySanitizer.scrubFreeText(tag, 48).ifBlank { "App" },
                code = TelemetrySanitizer.scrubFreeText(code, 48).ifBlank { "UNSPECIFIED" },
                message = TelemetrySanitizer.scrubFreeText(message, TelemetrySanitizer.MAX_LOG_MESSAGE_LEN),
                platform = platform?.take(32),
                tsMs = clockMs(),
            )
        val shouldFlushNow =
            synchronized(bufferLock) {
                if (bufferedLogs.size >= MAX_LOGS_PER_PACKET) bufferedLogs.removeAt(0)
                bufferedLogs.add(item)
                totalBufferedCountLocked() >= MAX_BUFFER_ITEMS
            }
        if (shouldFlushNow && transport != null && sink == null) {
            scheduleAsyncFlush()
        }
    }

    /**
     * Captures a sanitized crash report and persists it synchronously to disk so it is
     * guaranteed to upload inside the next packet after the app restarts.
     */
    fun recordCrash(
        throwable: Throwable,
        source: String = "uncaught_exception",
        fatal: Boolean = true,
        threadName: String? = null,
    ) {
        val cleanSource =
            source.trim().lowercase().takeIf { it in TelemetrySanitizer.ALLOWED_CRASH_SOURCES }
                ?: "uncaught_exception"
        val threadGroup =
            if (threadName.equals("main", ignoreCase = true)) "main" else "background"
        val ytDlpVer = runCatching { YT_DLP_VERSION.getString().takeIf { it.isNotBlank() } }.getOrNull()
        val item =
            TelemetryCrashItem(
                crashId = UUID.randomUUID().toString(),
                fatal = fatal,
                source = cleanSource,
                threadGroup = threadGroup,
                exceptionClass = throwable.javaClass.name.take(120),
                errorCategory = TelemetryClassifiers.errorCategoryFromThrowable(throwable).wireName,
                sanitizedMessage =
                    TelemetrySanitizer.scrubFreeText(
                        throwable.message,
                        TelemetrySanitizer.MAX_LOG_MESSAGE_LEN,
                    ),
                sanitizedStackTop = TelemetrySanitizer.sanitizeStackTrace(throwable),
                appVersion = BuildConfig.VERSION_NAME,
                ytDlpVersion = ytDlpVer?.take(32),
                ffmpegReady = ffmpegReadyFlag,
                tsMs = clockMs(),
            )
        synchronized(bufferLock) {
            if (bufferedCrashes.size >= MAX_CRASHES_PER_PACKET) bufferedCrashes.removeAt(0)
            bufferedCrashes.add(item)
        }
        // Persist crash packet immediately so process termination never drops it.
        if (fatal) {
            val packet = buildAndDrainPacket(clockMs())
            if (packet != null) {
                diskQueue?.enqueue(packet)
            }
        }
    }

    // =========================================================================
    // Session & Screen Dwell Tracking
    // =========================================================================

    fun onAppForegrounded(entrySource: String = "launcher") {
        val now = clockMs()
        val shouldEmit =
            synchronized(stateLock) {
                if (sessionStartMs > 0L) {
                    false
                } else {
                    sessionStartMs = now
                    sessionEntrySource = entrySource
                    true
                }
            }
        if (shouldEmit) {
            synchronized(bufferLock) {
                if (kpiWindowStartMs == 0L) kpiWindowStartMs = now
                kpiActiveStartMs = now
            }
            emit(
                TelemetryEvents.APP_SESSION_STARTED,
                mapOf(
                    "entry_source" to entrySource,
                    "network_type" to currentNetworkType(),
                ),
            )
            schedulePeriodicFlush()
        }
    }

    fun onAppBackgrounded() {
        val now = clockMs()
        cancelScheduledFlush()
        val dwellToEmit: Triple<String, Long, Int>?
        val prevForDwell: String?
        val sessionDurationSec: Long?
        val entrySource: String
        synchronized(stateLock) {
            if (currentScreenName != null && currentScreenEnteredMs > 0L) {
                val sec = ((now - currentScreenEnteredMs) / 1_000L).coerceAtLeast(0L)
                dwellToEmit = Triple(currentScreenName!!, sec, currentScreenActionsCount)
                prevForDwell = previousScreenName
                currentScreenEnteredMs = now
                currentScreenActionsCount = 0
            } else {
                dwellToEmit = null
                prevForDwell = null
            }
            if (sessionStartMs > 0L) {
                sessionDurationSec = ((now - sessionStartMs) / 1_000L).coerceAtLeast(0L)
                entrySource = sessionEntrySource
                sessionStartMs = 0L
            } else {
                sessionDurationSec = null
                entrySource = sessionEntrySource
            }
        }
        synchronized(bufferLock) {
            if (kpiActiveStartMs > 0L) {
                kpiAccumulatedActiveMs += (now - kpiActiveStartMs).coerceAtLeast(0L)
                kpiActiveStartMs = 0L
            }
        }
        dwellToEmit?.let { (name, durationSec, actions) ->
            emit(
                TelemetryEvents.SCREEN_DWELL,
                mapOf(
                    "screen_name" to name,
                    "previous_screen" to prevForDwell,
                    "duration_sec" to durationSec,
                    "actions_taken_count" to actions,
                ),
            )
        }
        sessionDurationSec?.let { dur ->
            emit(
                TelemetryEvents.APP_SESSION_ENDED,
                mapOf(
                    "duration_sec" to dur,
                    "entry_source" to entrySource,
                    "network_type" to currentNetworkType(),
                ),
            )
            sink?.flush()
            if (transport != null && sink == null) {
                scheduleAsyncFlush()
            }
        }
    }

    fun enterScreen(screenName: String) {
        val now = clockMs()
        val cleanName = screenName.trim().lowercase().take(48)
        if (cleanName.isEmpty()) return
        val dwellToEmit: Triple<String, Long, Int>?
        val prevBeforeSwitch: String?
        synchronized(stateLock) {
            if (currentScreenName == cleanName) return
            val leaving = currentScreenName
            val leavingDurationSec =
                if (leaving != null && currentScreenEnteredMs > 0L) {
                    ((now - currentScreenEnteredMs) / 1_000L).coerceAtLeast(0L)
                } else {
                    0L
                }
            val leavingActions = currentScreenActionsCount
            dwellToEmit =
                if (leaving != null && currentScreenEnteredMs > 0L) {
                    Triple(leaving, leavingDurationSec, leavingActions)
                } else {
                    null
                }
            prevBeforeSwitch = previousScreenName
            previousScreenName = leaving
            currentScreenName = cleanName
            currentScreenEnteredMs = now
            currentScreenActionsCount = 0
        }

        dwellToEmit?.let { (leavingName, sec, actions) ->
            emit(
                TelemetryEvents.SCREEN_DWELL,
                mapOf(
                    "screen_name" to leavingName,
                    "previous_screen" to prevBeforeSwitch,
                    "duration_sec" to sec,
                    "actions_taken_count" to actions,
                ),
            )
        }

        val props =
            TelemetrySanitizer.sanitizeProperties(
                mapOf(
                    "screen_name" to cleanName,
                    "previous_screen" to dwellToEmit?.first,
                )
            )
        emit(TelemetryEvents.SCREEN_VIEWED, props)
        runCatching { sink?.screen(cleanName, props) }
    }

    fun recordScreenAction() {
        synchronized(stateLock) {
            currentScreenActionsCount += 1
        }
    }

    fun registerSourceSurface(rawUrl: String?, surface: TelemetrySourceSurface) {
        if (rawUrl.isNullOrBlank()) return
        lastSourceSurfaceByUrl[rawUrl.hashCode().toString()] = surface
    }

    fun resolveSourceSurface(rawUrl: String?): TelemetrySourceSurface {
        if (rawUrl.isNullOrBlank()) return TelemetrySourceSurface.Unknown
        return lastSourceSurfaceByUrl[rawUrl.hashCode().toString()] ?: TelemetrySourceSurface.DirectLink
    }

    fun trackFeatureUsed(
        featureName: String,
        surface: String? = null,
        platform: String? = null,
    ) {
        recordScreenAction()
        emit(
            TelemetryEvents.FEATURE_USED,
            mapOf(
                "feature_name" to featureName,
                "surface" to surface,
                "platform" to platform,
            ),
        )
    }

    fun trackMetadataFetchOutcome(
        rawUrl: String?,
        outcome: String,
        latencyMs: Long,
        errorCategory: TelemetryErrorCategory? = null,
        openedBrowserFallback: Boolean = false,
    ) {
        val platform = TelemetryClassifiers.platformFromUrl(rawUrl)
        val safeLatency = latencyMs.coerceAtLeast(0L)
        synchronized(bufferLock) {
            kpiMetadataFetches += 1
            kpiMetadataLatencySumMs += safeLatency
            kpiMetadataLatencyCount += 1
            if (!outcome.equals("ok", ignoreCase = true) && !outcome.equals("success", ignoreCase = true)) {
                kpiMetadataFailures += 1
            }
            if (openedBrowserFallback) {
                kpiBrowserFallbacks += 1
            }
        }
        recordTrace(
            operation = "metadata_fetch",
            durationMs = safeLatency,
            outcome = if (outcome.equals("ok", ignoreCase = true) || outcome.equals("success", ignoreCase = true)) "ok" else "error",
            platform = platform,
            errorCategory = errorCategory,
        )
        emit(
            TelemetryEvents.METADATA_FETCH_OUTCOME,
            mapOf(
                "platform" to platform,
                "outcome" to outcome,
                "latency_ms" to safeLatency,
                "error_category" to errorCategory?.wireName,
                "opened_browser_fallback" to openedBrowserFallback,
            ),
        )
    }

    fun trackDownloadQueued(
        taskId: String,
        rawUrl: String?,
        extractorKey: String?,
        mediaType: TelemetryMediaType,
        formatChoice: TelemetryFormatChoice,
        sourceSurface: TelemetrySourceSurface = resolveSourceSurface(rawUrl),
        itemCount: Int = 1,
        hasSubtitles: Boolean = false,
    ) {
        recordScreenAction()
        activeDownloadStarts[taskId] = clockMs()
        synchronized(bufferLock) { kpiDownloadsQueued += 1 }
        emit(
            TelemetryEvents.DOWNLOAD_QUEUED,
            mapOf(
                "platform" to TelemetryClassifiers.platformFromUrl(rawUrl, extractorKey),
                "media_type" to mediaType.wireName,
                "source_surface" to sourceSurface.wireName,
                "format_choice" to formatChoice.wireName,
                "item_count" to itemCount.coerceAtLeast(1),
                "has_subtitles" to hasSubtitles,
            ),
        )
    }

    fun trackDownloadCompleted(
        taskId: String,
        rawUrl: String?,
        extractorKey: String?,
        mediaType: TelemetryMediaType,
        formatChoice: TelemetryFormatChoice,
    ) {
        val started = activeDownloadStarts.remove(taskId)
        val durationMs = if (started != null) (clockMs() - started).coerceAtLeast(0L) else 0L
        val retries = downloadRetryCounts.remove(taskId) ?: 0
        val platform = TelemetryClassifiers.platformFromUrl(rawUrl, extractorKey)
        synchronized(bufferLock) {
            kpiDownloadsCompleted += 1
            if (durationMs > 0L) {
                kpiDownloadDurationSumMs += durationMs
                kpiDownloadDurationCount += 1
            }
        }
        recordTrace(
            operation = "download_task",
            durationMs = durationMs,
            outcome = "ok",
            platform = platform,
        )
        emit(
            TelemetryEvents.DOWNLOAD_COMPLETED,
            mapOf(
                "platform" to platform,
                "media_type" to mediaType.wireName,
                "format_choice" to formatChoice.wireName,
                "duration_ms" to durationMs,
                "retry_count" to retries,
            ),
        )
    }

    fun trackDownloadFailed(
        taskId: String,
        rawUrl: String?,
        extractorKey: String?,
        mediaType: TelemetryMediaType,
        throwable: Throwable?,
    ) {
        val started = activeDownloadStarts.remove(taskId)
        val durationMs = if (started != null) (clockMs() - started).coerceAtLeast(0L) else 0L
        val retries = downloadRetryCounts[taskId] ?: 0
        val platform = TelemetryClassifiers.platformFromUrl(rawUrl, extractorKey)
        val category = TelemetryClassifiers.errorCategoryFromThrowable(throwable)
        synchronized(bufferLock) { kpiDownloadsFailed += 1 }
        recordTrace(
            operation = "download_task",
            durationMs = durationMs,
            outcome = "error",
            platform = platform,
            errorCategory = category,
        )
        recordLog(
            level = "ERROR",
            tag = "DownloaderV2",
            code = "DL_${category.wireName.uppercase()}",
            message = throwable?.message ?: throwable?.javaClass?.simpleName ?: "Download failed",
            platform = platform,
        )
        emit(
            TelemetryEvents.DOWNLOAD_FAILED,
            mapOf(
                "platform" to platform,
                "media_type" to mediaType.wireName,
                "duration_ms" to durationMs,
                "retry_count" to retries,
                "error_category" to category.wireName,
            ),
        )
    }

    fun trackDownloadCanceled(
        taskId: String,
        rawUrl: String?,
        extractorKey: String?,
        mediaType: TelemetryMediaType,
    ) {
        val started = activeDownloadStarts.remove(taskId)
        val durationMs = if (started != null) (clockMs() - started).coerceAtLeast(0L) else 0L
        synchronized(bufferLock) { kpiDownloadsCanceled += 1 }
        emit(
            TelemetryEvents.DOWNLOAD_CANCELED,
            mapOf(
                "platform" to TelemetryClassifiers.platformFromUrl(rawUrl, extractorKey),
                "media_type" to mediaType.wireName,
                "duration_ms" to durationMs,
            ),
        )
    }

    fun trackDownloadRetried(
        taskId: String,
        rawUrl: String?,
        extractorKey: String?,
        mediaType: TelemetryMediaType,
    ) {
        val nextRetry = (downloadRetryCounts[taskId] ?: 0) + 1
        downloadRetryCounts[taskId] = nextRetry
        activeDownloadStarts[taskId] = clockMs()
        recordScreenAction()
        synchronized(bufferLock) { kpiDownloadsRetried += 1 }
        emit(
            TelemetryEvents.DOWNLOAD_RETRIED,
            mapOf(
                "platform" to TelemetryClassifiers.platformFromUrl(rawUrl, extractorKey),
                "media_type" to mediaType.wireName,
                "retry_count" to nextRetry,
            ),
        )
    }

    fun startFlow(
        flowName: TelemetryFlowName,
        initialStep: String = "opened",
        rawUrl: String? = null,
    ) {
        val platform = rawUrl?.let { TelemetryClassifiers.platformFromUrl(it) }
        activeFlows[flowName.wireName] =
            ActiveFlow(
                flowName = flowName,
                startedMs = clockMs(),
                stepReached = initialStep,
                platform = platform,
            )
        emit(
            TelemetryEvents.FLOW_OPENED,
            mapOf(
                "flow_name" to flowName.wireName,
                "step_reached" to initialStep,
                "platform" to platform,
            ),
        )
    }

    fun advanceFlowStep(flowName: TelemetryFlowName, step: String) {
        activeFlows[flowName.wireName]?.let { flow ->
            flow.stepReached = step
        }
    }

    fun completeFlow(flowName: TelemetryFlowName, finalStep: String? = null) {
        val flow = activeFlows.remove(flowName.wireName) ?: return
        val elapsed = (clockMs() - flow.startedMs).coerceAtLeast(0L)
        recordScreenAction()
        emit(
            TelemetryEvents.FLOW_COMPLETED,
            mapOf(
                "flow_name" to flowName.wireName,
                "step_reached" to (finalStep ?: flow.stepReached),
                "time_spent_ms" to elapsed,
                "platform" to flow.platform,
            ),
        )
    }

    fun abandonFlow(flowName: TelemetryFlowName, reason: String = "dismissed") {
        val flow = activeFlows.remove(flowName.wireName) ?: return
        val elapsed = (clockMs() - flow.startedMs).coerceAtLeast(0L)
        emit(
            TelemetryEvents.FLOW_ABANDONED,
            mapOf(
                "flow_name" to flowName.wireName,
                "step_reached" to flow.stepReached,
                "time_spent_ms" to elapsed,
                "reason" to reason,
                "platform" to flow.platform,
            ),
        )
    }

    fun recordConfusionSignal(
        signal: TelemetryConfusionSignal,
        screenName: String? = null,
        targetTag: String? = null,
        tapCount: Int? = null,
        windowMs: Long? = null,
    ) {
        val resolvedScreen = screenName ?: synchronized(stateLock) { currentScreenName }
        emit(
            TelemetryEvents.CONFUSION_SIGNAL,
            mapOf(
                "signal_type" to signal.wireName,
                "screen_name" to resolvedScreen,
                "target_tag" to targetTag,
                "tap_count" to tapCount,
                "window_ms" to windowMs,
            ),
        )
    }

    /** Detects rapid repeated taps on the same control (rage tap frustration signal). */
    fun recordControlTap(screenName: String, targetTag: String) {
        val now = clockMs()
        recordScreenAction()
        val key = "$screenName:$targetTag"
        val rageTapCount: Int? =
            synchronized(stateLock) {
                val queue = tapHistoryByTarget.getOrPut(key) { ArrayDeque() }
                while (queue.isNotEmpty() && now - queue.first() > RAGE_TAP_WINDOW_MS) {
                    queue.removeFirst()
                }
                queue.addLast(now)
                if (queue.size >= RAGE_TAP_THRESHOLD) {
                    val count = queue.size
                    queue.clear()
                    count
                } else {
                    null
                }
            }
        if (rageTapCount != null) {
            recordConfusionSignal(
                signal = TelemetryConfusionSignal.RageTap,
                screenName = screenName,
                targetTag = targetTag,
                tapCount = rageTapCount,
                windowMs = RAGE_TAP_WINDOW_MS,
            )
        }
    }

    /** Detects rapid back-and-forth tab switching without completing an action. */
    fun recordTabSwitch(tabName: String) {
        val now = clockMs()
        val shouldEmitOscillation: Boolean =
            synchronized(stateLock) {
                val hadActionSinceLastSwitch = currentScreenActionsCount > lastTabSwitchActionBaseline
                if (hadActionSinceLastSwitch) {
                    tabSwitchHistory.clear()
                    lastTabSwitchActionBaseline = currentScreenActionsCount
                }
                while (tabSwitchHistory.isNotEmpty() && now - tabSwitchHistory.first().second > TAB_OSCILLATION_WINDOW_MS) {
                    tabSwitchHistory.removeFirst()
                }
                tabSwitchHistory.addLast(tabName to now)
                if (tabSwitchHistory.size >= TAB_OSCILLATION_THRESHOLD) {
                    tabSwitchHistory.clear()
                    true
                } else {
                    false
                }
            }
        if (shouldEmitOscillation) {
            recordConfusionSignal(
                signal = TelemetryConfusionSignal.TabOscillation,
                screenName = tabName,
                targetTag = "bottom_nav",
                tapCount = TAB_OSCILLATION_THRESHOLD,
                windowMs = TAB_OSCILLATION_WINDOW_MS,
            )
        }
    }

    /** Tracks repeated filter resets on the same screen as a discovery/confusion signal. */
    fun recordFilterReset(screenName: String) {
        val now = clockMs()
        val count: Int? =
            synchronized(stateLock) {
                if (lastFilterResetScreen != screenName) {
                    filterResetHistory.clear()
                    lastFilterResetScreen = screenName
                }
                while (filterResetHistory.isNotEmpty() && now - filterResetHistory.first() > 30_000L) {
                    filterResetHistory.removeFirst()
                }
                filterResetHistory.addLast(now)
                if (filterResetHistory.size >= 2) {
                    filterResetHistory.size
                } else {
                    null
                }
            }
        if (count != null) {
            recordConfusionSignal(
                signal = TelemetryConfusionSignal.RepeatedFilterReset,
                screenName = screenName,
                tapCount = count,
                windowMs = 30_000L,
            )
        }
    }
}
