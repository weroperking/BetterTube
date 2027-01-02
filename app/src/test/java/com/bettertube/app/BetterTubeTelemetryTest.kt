package com.bettertube.app

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ApplicationProvider
import com.bettertube.app.ui.page.settings.MainSettingsScreen
import com.bettertube.app.ui.theme.BetterTubeTheme
import com.bettertube.app.util.telemetry.BetterTubeTelemetry
import com.bettertube.app.util.telemetry.TelemetryClassifiers
import com.bettertube.app.util.telemetry.TelemetryConfusionSignal
import com.bettertube.app.util.telemetry.TelemetryErrorCategory
import com.bettertube.app.util.telemetry.TelemetryEvents
import com.bettertube.app.util.telemetry.TelemetryFlowName
import com.bettertube.app.util.telemetry.TelemetryFormatChoice
import com.bettertube.app.util.telemetry.TelemetryJson
import com.bettertube.app.util.telemetry.TelemetryMediaType
import com.bettertube.app.util.telemetry.TelemetryPacket
import com.bettertube.app.util.telemetry.TelemetrySanitizer
import com.bettertube.app.util.telemetry.TelemetrySink
import com.bettertube.app.util.telemetry.TelemetrySourceSurface
import com.bettertube.app.util.telemetry.gzipCompress
import java.io.ByteArrayInputStream
import java.util.zip.GZIPInputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class BetterTubeTelemetryTest {

    @get:Rule
    val composeRule = createComposeRule()

    private data class RecordedEvent(
        val event: String,
        val distinctId: String,
        val properties: Map<String, Any>,
    )

    private class FakeTelemetrySink : TelemetrySink {
        val events = mutableListOf<RecordedEvent>()
        val screens = mutableListOf<Pair<String, Map<String, Any>>>()
        var flushCount = 0

        override fun capture(event: String, distinctId: String, properties: Map<String, Any>) {
            events.add(RecordedEvent(event, distinctId, properties))
        }

        override fun screen(screenName: String, properties: Map<String, Any>) {
            screens.add(screenName to properties)
        }

        override fun flush() {
            flushCount += 1
        }
    }

    private lateinit var fakeSink: FakeTelemetrySink
    private var currentTimeMs = 10_000L

    @Before
    fun setUp() {
        fakeSink = FakeTelemetrySink()
        currentTimeMs = 10_000L
        BetterTubeTelemetry.installTestHarness(
            testSink = fakeSink,
            testDistinctId = "11111111-1111-4111-8111-111111111111",
            testClockMs = { currentTimeMs },
        )
    }

    @After
    fun tearDown() {
        BetterTubeTelemetry.resetTestHarness()
    }

    @Test
    fun sanitizer_stripsUrlsEmailsPathsCookiesAndUnknownKeys() {
        val sanitized =
            TelemetrySanitizer.sanitizeProperties(
                mapOf(
                    "platform" to "youtube",
                    "media_type" to "video",
                    "source_surface" to "https://www.youtube.com/watch?v=secret",
                    "target_tag" to "user@example.com",
                    "feature_name" to "/storage/emulated/0/Download/video.mp4",
                    "reason" to "SAPISID=abc123",
                    "video_title" to "Private Title",
                    "youtube_email" to "me@gmail.com",
                    "duration_sec" to 42L,
                )
            )

        assertEquals("youtube", sanitized["platform"])
        assertEquals("video", sanitized["media_type"])
        assertEquals(42L, sanitized["duration_sec"])
        assertNull(sanitized["source_surface"])
        assertNull(sanitized["target_tag"])
        assertNull(sanitized["feature_name"])
        assertNull(sanitized["reason"])
        assertNull(sanitized["video_title"])
        assertNull(sanitized["youtube_email"])
    }

    @Test
    fun workerEndpointAndFreeTextScrubber_enforceHttpsAndRedactPii() {
        assertFalse(TelemetrySanitizer.isValidWorkerUrl(""))
        assertFalse(TelemetrySanitizer.isValidWorkerUrl("http://insecure.example.com/v1/packet"))
        assertTrue(TelemetrySanitizer.isValidWorkerUrl(TelemetrySanitizer.DEFAULT_WORKER_URL))
        assertEquals(
            "https://bettertube-worker.weroperking.workers.dev/v1/packet",
            TelemetrySanitizer.resolveWorkerEndpoint(""),
        )

        val scrubbed =
            TelemetrySanitizer.scrubFreeText(
                "Failed https://youtu.be/abc for me@example.com at /storage/emulated/0/a.mp4 cookie=secret123 192.168.1.5"
            )
        assertFalse(scrubbed.contains("youtu.be"))
        assertFalse(scrubbed.contains("me@example.com"))
        assertFalse(scrubbed.contains("/storage/"))
        assertFalse(scrubbed.contains("secret123"))
        assertFalse(scrubbed.contains("192.168.1.5"))
        assertTrue(scrubbed.contains("[url]"))
        assertTrue(scrubbed.contains("[email]"))
        assertTrue(scrubbed.contains("[path]"))
        assertTrue(scrubbed.contains("[redacted]"))
        assertTrue(scrubbed.contains("[ip]"))
    }

    @Test
    fun packetBundler_includesEventsKpisTracesLogsCrashesAndRoundTripsGzip() {
        BetterTubeTelemetry.onAppForegrounded("launcher")
        currentTimeMs += 5_000L
        BetterTubeTelemetry.trackMetadataFetchOutcome(
            rawUrl = "https://www.instagram.com/reel/secret",
            outcome = "error",
            latencyMs = 1_200L,
            errorCategory = TelemetryErrorCategory.AuthRequired,
            openedBrowserFallback = true,
        )
        BetterTubeTelemetry.trackDownloadQueued(
            taskId = "dl-1",
            rawUrl = "https://www.youtube.com/watch?v=secret",
            extractorKey = "Youtube",
            mediaType = TelemetryMediaType.Video,
            formatChoice = TelemetryFormatChoice.QuickDefault,
        )
        currentTimeMs += 3_000L
        BetterTubeTelemetry.trackDownloadCompleted(
            taskId = "dl-1",
            rawUrl = "https://www.youtube.com/watch?v=secret",
            extractorKey = "Youtube",
            mediaType = TelemetryMediaType.Video,
            formatChoice = TelemetryFormatChoice.QuickDefault,
        )
        BetterTubeTelemetry.recordLog(
            level = "INFO",
            tag = "Ignored",
            code = "NOOP",
            message = "Should be dropped on device",
        )
        BetterTubeTelemetry.recordLog(
            level = "WARN",
            tag = "Extractor",
            code = "AUTH_WARN",
            message = "Login needed for https://instagram.com/p/secret",
            platform = "instagram",
        )
        BetterTubeTelemetry.recordCrash(
            throwable = IllegalStateException("Bad path /data/user/0/secret"),
            source = "uncaught_exception",
            fatal = false,
            threadName = "main",
        )

        val packet = BetterTubeTelemetry.drainCurrentPacketForTest()
        assertNotNull(packet)
        packet!!
        assertEquals(1, packet.schemaVersion)
        assertEquals("11111111-1111-4111-8111-111111111111", packet.anonId)
        assertTrue(packet.events.isNotEmpty())
        assertEquals(
            BuildConfig.DEBUG.toString(),
            packet.events[0].props["is_debug"]?.toString(),
        )
        assertEquals(
            if (BuildConfig.DEBUG) "\"debug\"" else "\"release\"",
            packet.events[0].props["build_channel"]?.toString(),
        )
        assertEquals(
            if (BuildConfig.DEBUG) "\"debug\"" else "\"production\"",
            packet.events[0].props["environment"]?.toString(),
        )
        assertEquals(1, packet.kpis.size)
        assertEquals(8L, packet.kpis[0].activeSec)
        assertEquals(1, packet.kpis[0].downloadsQueued)
        assertEquals(1, packet.kpis[0].downloadsCompleted)
        assertEquals(1, packet.kpis[0].metadataFetches)
        assertEquals(1, packet.kpis[0].metadataFailures)
        assertEquals(1, packet.kpis[0].browserFallbacks)
        assertEquals(3_000L, packet.kpis[0].avgDownloadMs)
        assertEquals(2, packet.traces.size)
        assertEquals(1, packet.logs.size)
        assertEquals("WARN", packet.logs[0].level)
        assertFalse(packet.logs[0].message.contains("instagram.com"))
        assertEquals(1, packet.crashes.size)
        assertEquals("main", packet.crashes[0].threadGroup)
        assertFalse(packet.crashes[0].sanitizedMessage.contains("/data/user"))

        val json = TelemetryJson.codec.encodeToString(TelemetryPacket.serializer(), packet)
        val compressed = gzipCompress(json.toByteArray(Charsets.UTF_8))
        val inflated = GZIPInputStream(ByteArrayInputStream(compressed)).bufferedReader().readText()
        val decoded = TelemetryJson.codec.decodeFromString(TelemetryPacket.serializer(), inflated)
        assertEquals(packet.packetId, decoded.packetId)
        assertEquals(packet.crashes.size, decoded.crashes.size)
    }

    @Test
    fun classifiers_mapPlatformsAndErrorCategoriesWithoutLeakingUrls() {
        assertEquals("youtube", TelemetryClassifiers.platformFromUrl("https://youtu.be/dQw4w9WgXcQ"))
        assertEquals("youtube_music", TelemetryClassifiers.platformFromUrl("https://music.youtube.com/watch?v=abc"))
        assertEquals("tiktok", TelemetryClassifiers.platformFromUrl("https://www.tiktok.com/@creator/video/123"))
        assertEquals("instagram", TelemetryClassifiers.platformFromUrl("https://instagram.com/reel/xyz"))
        assertEquals("twitter_x", TelemetryClassifiers.platformFromUrl("https://x.com/user/status/123"))
        assertEquals("other_web", TelemetryClassifiers.platformFromUrl("https://example.org/private/clip"))

        assertEquals(TelemetryErrorCategory.DrmProtected, TelemetryClassifiers.errorCategoryFromMessage("Widevine DRM protected"))
        assertEquals(TelemetryErrorCategory.RateLimited, TelemetryClassifiers.errorCategoryFromMessage("HTTP Error 429 Too Many Requests"))
        assertEquals(TelemetryErrorCategory.AuthRequired, TelemetryClassifiers.errorCategoryFromMessage("Sign in to confirm your age"))
        assertEquals(TelemetryErrorCategory.Network, TelemetryClassifiers.errorCategoryFromMessage("UnknownHostException"))
    }

    @Test
    fun screenDwellAndSessionLifecycle_recordsExactDurationAndFlushes() {
        BetterTubeTelemetry.onAppForegrounded("share_intent")
        BetterTubeTelemetry.enterScreen("download")
        currentTimeMs += 15_000L
        BetterTubeTelemetry.recordScreenAction()
        BetterTubeTelemetry.recordScreenAction()
        BetterTubeTelemetry.enterScreen("play")
        currentTimeMs += 10_000L
        BetterTubeTelemetry.onAppBackgrounded()

        val started = fakeSink.events.first { it.event == TelemetryEvents.APP_SESSION_STARTED }
        assertEquals("share_intent", started.properties["entry_source"])

        val downloadDwell =
            fakeSink.events.first {
                it.event == TelemetryEvents.SCREEN_DWELL && it.properties["screen_name"] == "download"
            }
        assertEquals(15L, downloadDwell.properties["duration_sec"])
        assertEquals(2, downloadDwell.properties["actions_taken_count"])

        val ended = fakeSink.events.first { it.event == TelemetryEvents.APP_SESSION_ENDED }
        assertEquals(25L, ended.properties["duration_sec"])
        assertEquals(1, fakeSink.flushCount)
    }

    @Test
    fun downloadAndFlowEvents_recordPlatformMediaTypeAndAbandonment() {
        BetterTubeTelemetry.registerSourceSurface("https://www.instagram.com/p/abc", TelemetrySourceSurface.ClipboardBanner)
        BetterTubeTelemetry.startFlow(
            TelemetryFlowName.QualityPicker,
            initialStep = "loading",
            rawUrl = "https://www.instagram.com/p/abc",
        )
        currentTimeMs += 4_200L
        BetterTubeTelemetry.advanceFlowStep(TelemetryFlowName.QualityPicker, "more_formats")
        BetterTubeTelemetry.abandonFlow(TelemetryFlowName.QualityPicker, reason = "dismissed")

        val abandoned = fakeSink.events.first { it.event == TelemetryEvents.FLOW_ABANDONED }
        assertEquals("quality_picker", abandoned.properties["flow_name"])
        assertEquals("more_formats", abandoned.properties["step_reached"])
        assertEquals(4_200L, abandoned.properties["time_spent_ms"])
        assertEquals("instagram", abandoned.properties["platform"])

        BetterTubeTelemetry.trackDownloadQueued(
            taskId = "task-1",
            rawUrl = "https://www.instagram.com/p/abc",
            extractorKey = "Instagram",
            mediaType = TelemetryMediaType.Image,
            formatChoice = TelemetryFormatChoice.ImageGallery,
            itemCount = 3,
        )
        currentTimeMs += 2_000L
        BetterTubeTelemetry.trackDownloadCompleted(
            taskId = "task-1",
            rawUrl = "https://www.instagram.com/p/abc",
            extractorKey = "Instagram",
            mediaType = TelemetryMediaType.Image,
            formatChoice = TelemetryFormatChoice.ImageGallery,
        )

        val queued = fakeSink.events.first { it.event == TelemetryEvents.DOWNLOAD_QUEUED }
        assertEquals("image", queued.properties["media_type"])
        assertEquals("instagram", queued.properties["platform"])
        assertEquals("clipboard_banner", queued.properties["source_surface"])
        assertEquals(3, queued.properties["item_count"])

        val completed = fakeSink.events.first { it.event == TelemetryEvents.DOWNLOAD_COMPLETED }
        assertEquals(2_000L, completed.properties["duration_ms"])
    }

    @Test
    fun confusionDetectors_fireRageTapAndTabOscillation() {
        BetterTubeTelemetry.recordControlTap("search", "search_paste_button")
        currentTimeMs += 300L
        BetterTubeTelemetry.recordControlTap("search", "search_paste_button")
        currentTimeMs += 300L
        BetterTubeTelemetry.recordControlTap("search", "search_paste_button")

        val rageTap =
            fakeSink.events.first {
                it.event == TelemetryEvents.CONFUSION_SIGNAL &&
                    it.properties["signal_type"] == TelemetryConfusionSignal.RageTap.wireName
            }
        assertEquals("search_paste_button", rageTap.properties["target_tag"])
        assertEquals(3, rageTap.properties["tap_count"])

        listOf("play", "settings", "download", "play").forEach { tab ->
            currentTimeMs += 500L
            BetterTubeTelemetry.recordTabSwitch(tab)
        }
        assertTrue(
            fakeSink.events.any {
                it.event == TelemetryEvents.CONFUSION_SIGNAL &&
                    it.properties["signal_type"] == TelemetryConfusionSignal.TabOscillation.wireName
            }
        )
    }

    @Test
    fun privacyStrings_removeNoTelemetryClaimsAndExplainAnonymousPostHog() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val privacyBody = context.getString(R.string.policies_privacy_body)
        val onboardingGain = context.getString(R.string.onboarding_gain_2)

        assertFalse(privacyBody.contains("zero trackers", ignoreCase = true))
        assertFalse(privacyBody.contains("zero third-party analytics", ignoreCase = true))
        assertTrue(privacyBody.contains("PostHog Cloud", ignoreCase = true))
        assertTrue(privacyBody.contains("YouTube account", ignoreCase = true))
        assertTrue(privacyBody.contains("open-source", ignoreCase = true))

        assertFalse(onboardingGain.contains("zero trackers", ignoreCase = true))
        assertTrue(onboardingGain.contains("no personal data", ignoreCase = true))
    }

    @Test
    fun mainSettingsScreen_hasNoTelemetryOptOutToggle() {
        composeRule.setContent {
            BetterTubeTheme(darkTheme = true) {
                MainSettingsScreen(
                    trashedCount = 0,
                    vaultedCount = 0,
                    accountLabel = "Sign in",
                    onNavigate = {},
                    onOpenShareSheet = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Usage Telemetry", substring = true, ignoreCase = true)
            .assertCountEquals(0)
        composeRule.onAllNodesWithText("Opt out", substring = true, ignoreCase = true)
            .assertCountEquals(0)
    }
}
