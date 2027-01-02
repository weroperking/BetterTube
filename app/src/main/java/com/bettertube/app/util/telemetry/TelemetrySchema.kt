package com.bettertube.app.util.telemetry

import java.net.URI
import java.util.Locale

/**
 * Open-source-auditable allowlist of telemetry events, property keys, and sanitizers.
 *
 * BetterTube strictly strips raw URLs, media titles, search queries, file paths,
 * cookies, Vault contents, and YouTube account identifiers before any event leaves
 * the device.
 */
object TelemetryEvents {
    const val APP_SESSION_STARTED = "app_session_started"
    const val APP_SESSION_ENDED = "app_session_ended"
    const val SCREEN_VIEWED = "screen_viewed"
    const val SCREEN_DWELL = "screen_dwell"
    const val DOWNLOAD_QUEUED = "download_queued"
    const val DOWNLOAD_COMPLETED = "download_completed"
    const val DOWNLOAD_FAILED = "download_failed"
    const val DOWNLOAD_CANCELED = "download_canceled"
    const val DOWNLOAD_RETRIED = "download_retried"
    const val METADATA_FETCH_OUTCOME = "metadata_fetch_outcome"
    const val FEATURE_USED = "feature_used"
    const val FLOW_OPENED = "flow_opened"
    const val FLOW_COMPLETED = "flow_completed"
    const val FLOW_ABANDONED = "flow_abandoned"
    const val CONFUSION_SIGNAL = "confusion_signal"

    val ALL_EVENTS: Set<String> =
        setOf(
            APP_SESSION_STARTED,
            APP_SESSION_ENDED,
            SCREEN_VIEWED,
            SCREEN_DWELL,
            DOWNLOAD_QUEUED,
            DOWNLOAD_COMPLETED,
            DOWNLOAD_FAILED,
            DOWNLOAD_CANCELED,
            DOWNLOAD_RETRIED,
            METADATA_FETCH_OUTCOME,
            FEATURE_USED,
            FLOW_OPENED,
            FLOW_COMPLETED,
            FLOW_ABANDONED,
            CONFUSION_SIGNAL,
        )
}

enum class TelemetryMediaType(val wireName: String) {
    Video("video"),
    Audio("audio"),
    Image("image"),
    Playlist("playlist"),
    Other("other"),
}

enum class TelemetrySourceSurface(val wireName: String) {
    Search("search"),
    PasteButton("paste_button"),
    ClipboardBanner("clipboard_banner"),
    YouTubeFeed("youtube_feed"),
    MusicFeed("music_feed"),
    SubFeed("sub_feed"),
    InAppBrowser("in_app_browser"),
    ShareIntent("share_intent"),
    PlaylistImport("playlist_import"),
    DirectLink("direct_link"),
    Unknown("unknown"),
}

enum class TelemetryFormatChoice(val wireName: String) {
    QuickDefault("quick_default"),
    CustomVideoRes("custom_video_res"),
    AudioMp3("audio_mp3"),
    AudioM4a("audio_m4a"),
    AudioOpus("audio_opus"),
    ImageGallery("image_gallery"),
    ImageGif("image_gif"),
    WithSubtitles("with_subtitles"),
    DirectStream("direct_stream"),
    CustomCommand("custom_command"),
    Unknown("unknown"),
}

enum class TelemetryErrorCategory(val wireName: String) {
    Network("network"),
    DrmProtected("drm_protected"),
    ExtractorUnsupported("extractor_unsupported"),
    AuthRequired("auth_required"),
    Storage("storage"),
    Timeout("timeout"),
    Canceled("canceled"),
    RateLimited("rate_limited"),
    Unknown("unknown"),
}

enum class TelemetryFlowName(val wireName: String) {
    QualityPicker("quality_picker"),
    PlaylistSelection("playlist_selection"),
    ImageGallery("image_gallery"),
    BrowserSniffer("browser_sniffer"),
    VaultSetup("vault_setup"),
    YouTubeSignIn("youtube_signin"),
}

enum class TelemetryConfusionSignal(val wireName: String) {
    RageTap("rage_tap"),
    TabOscillation("tab_oscillation"),
    EmptyStateBounce("empty_state_bounce"),
    RepeatedFilterReset("repeated_filter_reset"),
    SearchErrorToBrowser("search_error_to_browser"),
}

/**
 * Classifies URLs, extractors, and errors strictly into anonymous category enums/tokens
 * on-device so raw links, titles, and messages never leave the device.
 */
object TelemetryClassifiers {
    fun platformFromUrl(rawUrl: String?, fallbackExtractor: String? = null): String {
        val extractorToken = fallbackExtractor?.trim()?.lowercase(Locale.US).orEmpty()
        if (extractorToken.isNotBlank()) {
            classifyToken(extractorToken)?.let { return it }
        }
        val host = extractHost(rawUrl)
        if (host.isNotBlank()) {
            classifyToken(host)?.let { return it }
        }
        return "other_web"
    }

    private fun extractHost(rawUrl: String?): String {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isEmpty()) return ""
        return runCatching {
            val withScheme = if (trimmed.contains("://")) trimmed else "https://$trimmed"
            URI(withScheme).host.orEmpty().lowercase(Locale.US).removePrefix("www.").removePrefix("m.")
        }.getOrDefault("")
    }

    private fun classifyToken(token: String): String? =
        when {
            token.contains("music.youtube") || token.contains("youtubemusic") -> "youtube_music"
            token.contains("youtube") || token.contains("youtu.be") -> "youtube"
            token.contains("instagram") -> "instagram"
            token.contains("tiktok") -> "tiktok"
            token.contains("facebook") || token.contains("fb.watch") -> "facebook"
            token.contains("pinterest") || token.contains("pin.it") -> "pinterest"
            token.contains("twitter") || token == "x.com" || token.endsWith(".x.com") || token.contains("t.co") -> "twitter_x"
            token.contains("kwai") -> "kwai"
            token.contains("threads") -> "threads"
            token.contains("snapchat") -> "snapchat"
            token.contains("dailymotion") -> "dailymotion"
            token.contains("soundcloud") -> "soundcloud"
            token.contains("bluesky") || token.contains("bsky.app") -> "bluesky"
            token.contains("ok.ru") || token.contains("odnoklassniki") -> "ok_ru"
            token.contains("reddit") || token.contains("redd.it") -> "reddit"
            token.contains("vimeo") -> "vimeo"
            token.contains("twitch") -> "twitch"
            token.contains("castr") -> "castr"
            token.contains("kick.com") || token == "kick" -> "kick"
            token.contains("rumble") -> "rumble"
            token.contains("bilibili") || token.contains("b23.tv") -> "bilibili"
            token.contains("vkvideo") -> "vk_video"
            token.contains("vk.com") || token == "vk" -> "vk"
            token.contains("streamable") -> "streamable"
            token.contains("bandcamp") -> "bandcamp"
            token.contains("mixcloud") -> "mixcloud"
            token.contains("telegram") || token.contains("t.me") -> "telegram"
            token.contains("tumblr") -> "tumblr"
            token.contains("periscope") -> "periscope"
            else -> null
        }

    fun errorCategoryFromThrowable(throwable: Throwable?): TelemetryErrorCategory =
        errorCategoryFromMessage(throwable?.message ?: throwable?.javaClass?.simpleName)

    fun errorCategoryFromMessage(rawMessage: String?): TelemetryErrorCategory {
        val msg = rawMessage?.lowercase(Locale.US).orEmpty()
        return when {
            msg.isBlank() -> TelemetryErrorCategory.Unknown
            msg.contains("cancel") -> TelemetryErrorCategory.Canceled
            msg.contains("drm") || msg.contains("widevine") || msg.contains("protected") ->
                TelemetryErrorCategory.DrmProtected
            msg.contains("timeout") || msg.contains("timed out") ->
                TelemetryErrorCategory.Timeout
            msg.contains("429") || msg.contains("rate limit") || msg.contains("too many requests") ->
                TelemetryErrorCategory.RateLimited
            msg.contains("401") ||
                msg.contains("403") ||
                msg.contains("sign in") ||
                msg.contains("login") ||
                msg.contains("cookie") ||
                msg.contains("private") -> TelemetryErrorCategory.AuthRequired
            msg.contains("enospc") ||
                msg.contains("storage") ||
                msg.contains("no space") ||
                msg.contains("permission denied") -> TelemetryErrorCategory.Storage
            msg.contains("network") ||
                msg.contains("socket") ||
                msg.contains("unknownhost") ||
                msg.contains("offline") ||
                msg.contains("connection") -> TelemetryErrorCategory.Network
            msg.contains("unsupported") ||
                msg.contains("no suitable format") ||
                msg.contains("unable to extract") ||
                msg.contains("not found") ||
                msg.contains("404") -> TelemetryErrorCategory.ExtractorUnsupported
            else -> TelemetryErrorCategory.Unknown
        }
    }
}

/**
 * Enforces an explicit allowlist of safe property keys and scrubs accidental PII
 * (URLs, email addresses, file paths, or excessively long free text).
 */
object TelemetrySanitizer {
    private const val MAX_STRING_LENGTH = 64

    val ALLOWED_KEYS: Set<String> =
        setOf(
            // Global super properties
            "app_version",
            "app_build_code",
            "android_api",
            "device_manufacturer",
            "app_language",
            "content_region",
            "theme_mode",
            "is_youtube_signed_in",
            "is_debug",
            "build_channel",
            "environment",
            // Session & screen dwell
            "duration_sec",
            "entry_source",
            "network_type",
            "screen_name",
            "previous_screen",
            "actions_taken_count",
            // Download & metadata
            "platform",
            "media_type",
            "source_surface",
            "format_choice",
            "duration_ms",
            "latency_ms",
            "retry_count",
            "error_category",
            "outcome",
            "item_count",
            "has_subtitles",
            "opened_browser_fallback",
            // Features & flows
            "feature_name",
            "surface",
            "flow_name",
            "step_reached",
            "time_spent_ms",
            "reason",
            // Confusion signals
            "signal_type",
            "target_tag",
            "tap_count",
            "window_ms",
        )

    private val FORBIDDEN_VALUE_PATTERNS =
        listOf(
            Regex("""https?://""", RegexOption.IGNORE_CASE),
            Regex("""www\.""", RegexOption.IGNORE_CASE),
            Regex("""[a-zA-Z0-9._%+\-]+@[a-zA-Z0-9.\-]+\.[a-zA-Z]{2,}"""),
            Regex("""/storage/|/data/|/sdcard/|content://|file://""", RegexOption.IGNORE_CASE),
            Regex("""cookie|sessionid|sapisid|data_sync_id""", RegexOption.IGNORE_CASE),
        )

    private val SAFE_TOKEN_REGEX = Regex("""^[a-zA-Z0-9_.\-/:+ ]{1,64}$""")

    fun sanitizeProperties(raw: Map<String, Any?>): Map<String, Any> {
        val result = LinkedHashMap<String, Any>(raw.size)
        for ((key, value) in raw) {
            if (key !in ALLOWED_KEYS || value == null) continue
            val sanitized = sanitizeValue(value) ?: continue
            result[key] = sanitized
        }
        return result
    }

    private fun sanitizeValue(value: Any): Any? =
        when (value) {
            is Boolean -> value
            is Int -> value
            is Long -> value.coerceAtLeast(0L)
            is Double -> if (value.isFinite()) value else null
            is Float -> if (value.isFinite()) value.toDouble() else null
            is String -> sanitizeString(value)
            else -> null
        }

    private fun sanitizeString(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.length > MAX_STRING_LENGTH) return null
        if (FORBIDDEN_VALUE_PATTERNS.any { it.containsMatchIn(trimmed) }) return null
        if (!SAFE_TOKEN_REGEX.matches(trimmed)) return null
        return trimmed
    }

    private val SCRUB_URL_REGEX = Regex("""https?://\S+""", RegexOption.IGNORE_CASE)
    private val SCRUB_WWW_REGEX = Regex("""\bwww\.\S+""", RegexOption.IGNORE_CASE)
    private val SCRUB_EMAIL_REGEX = Regex("""[a-zA-Z0-9._%+\-]+@[a-zA-Z0-9.\-]+\.[a-zA-Z]{2,}""")
    private val SCRUB_PATH_REGEX = Regex("""(/storage/|/data/|/sdcard/|content://|file://)\S+""", RegexOption.IGNORE_CASE)
    private val SCRUB_SECRET_REGEX =
        Regex("""(cookie|sessionid|sapisid|authorization|bearer|token|data_sync_id)[=:\s]+\S+""", RegexOption.IGNORE_CASE)
    private val SCRUB_IPV4_REGEX = Regex("""\b(?:\d{1,3}\.){3}\d{1,3}\b""")

    const val DEFAULT_WORKER_URL = "https://bettertube-worker.weroperking.workers.dev/v1/packet"
    const val MAX_LOG_MESSAGE_LEN = 200
    const val MAX_STACK_FRAMES = 15
    const val MAX_STACK_FRAME_LEN = 180

    val ALLOWED_TRACE_OPERATIONS: Set<String> =
        setOf(
            "app_startup",
            "ffmpeg_init",
            "yt_dlp_init",
            "aria2c_init",
            "metadata_fetch",
            "yt_dlp_extract",
            "download_task",
            "ffmpeg_mux",
            "playlist_import",
            "vault_decrypt",
            "update_check",
        )

    val ALLOWED_LOG_LEVELS: Set<String> = setOf("INFO", "WARN", "ERROR")

    val ALLOWED_CRASH_SOURCES: Set<String> =
        setOf(
            "uncaught_exception",
            "ffmpeg_init",
            "yt_dlp_init",
            "aria2c_init",
            "caught_fatal",
        )

    /**
     * Scrubs free-text log/crash messages on-device to match the Worker's redaction rules.
     */
    fun scrubFreeText(raw: String?, maxLen: Int = MAX_LOG_MESSAGE_LEN): String {
        val initial = raw?.replace('\n', ' ')?.replace('\r', ' ')?.trim().orEmpty()
        if (initial.isEmpty()) return ""
        return initial
            .replace(SCRUB_URL_REGEX, "[url]")
            .replace(SCRUB_WWW_REGEX, "[url]")
            .replace(SCRUB_EMAIL_REGEX, "[email]")
            .replace(SCRUB_PATH_REGEX, "[path]")
            .replace(SCRUB_SECRET_REGEX, "[redacted]")
            .replace(SCRUB_IPV4_REGEX, "[ip]")
            .take(maxLen)
    }

    /**
     * Produces a capped, scrubbed list of top stack frames for sanitized crash reporting.
     */
    fun sanitizeStackTrace(throwable: Throwable?): List<String> {
        if (throwable == null) return emptyList()
        return throwable.stackTrace
            .take(MAX_STACK_FRAMES)
            .map { frame ->
                val raw = "${frame.className}.${frame.methodName}(${frame.fileName ?: "unknown"}:${frame.lineNumber})"
                scrubFreeText(raw, MAX_STACK_FRAME_LEN)
            }
            .filter { it.isNotEmpty() }
    }

    fun isValidWorkerUrl(url: String?): Boolean {
        val trimmed = url?.trim().orEmpty()
        if (trimmed.isEmpty()) return false
        return runCatching {
            val uri = URI(trimmed)
            uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()
        }.getOrDefault(false)
    }

    fun resolveWorkerEndpoint(configuredUrl: String? = null): String {
        val trimmed = configuredUrl?.trim().orEmpty()
        return if (isValidWorkerUrl(trimmed)) trimmed.trimEnd('/') else DEFAULT_WORKER_URL
    }
}
