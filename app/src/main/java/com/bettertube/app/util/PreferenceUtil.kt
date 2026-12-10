package com.bettertube.app.util

import android.os.Build
import androidx.annotation.DeprecatedSinceApi
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.bettertube.app.App.Companion.applicationScope
import com.bettertube.app.App.Companion.context
import com.bettertube.app.App.Companion.isDebugBuild
import com.bettertube.app.App.Companion.isFDroidBuild
import com.bettertube.app.R
import com.bettertube.app.database.objects.CommandTemplate
import com.bettertube.app.download.Task
import com.bettertube.app.util.PreferenceUtil.getInt
import com.tencent.mmkv.MMKV
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

const val CUSTOM_COMMAND = "custom_command"
const val CONCURRENT = "concurrent_fragments"
const val EXTRACT_AUDIO = "extract_audio"
const val THUMBNAIL = "create_thumbnail"
const val YT_DLP_VERSION = "yt-dlp_init"
const val YT_DLP_AUTO_UPDATE = "yt-dlp_update"
const val DEBUG = "debug"
const val CONFIGURE = "configure"
const val DARK_THEME_VALUE = "dark_theme_value"
const val AUDIO_CONVERT = "audio_convert"
const val AUDIO_CONVERSION_FORMAT = "audio_convert_format"
const val AUDIO_FORMAT = "audio_format_preferred"
const val AUDIO_QUALITY = "audio_quality"
const val VIDEO_FORMAT = "video_format"
const val VIDEO_QUALITY = "quality"

const val FORMAT_SORTING = "format_sorting"
const val SORTING_FIELDS = "sorting_fields"

const val WELCOME_DIALOG = "welcome_dialog"
const val VIDEO_DIRECTORY = "download_dir"
const val AUDIO_DIRECTORY = "audio_dir"
const val COMMAND_DIRECTORY = "command_directory"
const val SDCARD_DOWNLOAD = "sdcard_download"
const val SDCARD_URI = "sd_card_uri"
const val SUBDIRECTORY_EXTRACTOR = "sub-directory"
const val SUBDIRECTORY_PLAYLIST_TITLE = "subdirectory_playlist_title"
const val PLAYLIST = "playlist"
private const val LANGUAGE = "language"
const val CONTENT_REGION = "content_region"
const val NOTIFICATION = "notification"
const val NOTIFICATION_PROGRESS = "notification_progress"
const val NOTIFICATION_COMPLETED = "notification_completed"
const val NOTIFICATION_RECOMMENDED = "notification_recommended"
const val NOTIFICATION_TOOLS = "notification_tools"
const val NOTIFICATION_TOOLBAR = "notification_toolbar"
const val NOTIFICATION_LAST_RECOMMENDED_AT = "notification_last_recommended_at"
const val SUBTITLE = "subtitle"
const val EMBED_SUBTITLE = "embed_subtitle"
const val KEEP_SUBTITLE_FILES = "keep_subtitle"
const val SUBTITLE_LANGUAGE = "sub_lang"
const val AUTO_SUBTITLE = "auto_subtitle"
const val CONVERT_SUBTITLE = "convert_subtitle"
const val AUTO_TRANSLATED_SUBTITLES = "translated_subs"

const val TEMPLATE_ID = "template_id"
const val MAX_FILE_SIZE = "max_file_size"
const val SPONSORBLOCK = "sponsorblock"
const val SPONSORBLOCK_CATEGORIES = "sponsorblock_categories"
const val ARIA2C = "aria2c"
const val COOKIES = "cookies"
const val USER_AGENT = "user_agent"
const val USER_AGENT_STRING = "user_agent_string"
const val AUTO_UPDATE = "auto_update"
const val UPDATE_CHANNEL = "update_channel"
const val PRIVATE_MODE = "private_mode"
const val CELLULAR_DOWNLOAD = "cellular_download"
const val RATE_LIMIT = "rate_limit"
const val MAX_RATE = "max_rate"
const val MAX_WIFI_TASKS = "max_wifi_tasks"
const val MAX_MOBILE_TASKS = "max_mobile_tasks"
const val DOWNLOAD_TREE_URI = "download_tree_uri"
const val DOWNLOAD_PATH_DISPLAY = "download_path_display"
const val RESTORED_TREE_URIS = "restored_tree_uris"
private const val HIGH_CONTRAST = "high_contrast"
const val DISABLE_PREVIEW = "disable_preview"
const val PRIVATE_DIRECTORY = "private_directory"
const val CROP_ARTWORK = "crop_artwork"
const val EMBED_THUMBNAIL = "embed_thumbnail"
const val FORMAT_SELECTION = "format_selection"
const val VIDEO_CLIP = "video_clip"
const val PROXY = "proxy"
const val PROXY_URL = "proxy_url"
const val OUTPUT_TEMPLATE = "output_template"
const val CUSTOM_OUTPUT_TEMPLATE = "custom_output_template"
const val DOWNLOAD_ARCHIVE = "download_archive"
const val EMBED_METADATA = "embed_metadata"
const val RESTRICT_FILENAMES = "restrict_filenames"
const val AV1_HARDWARE_ACCELERATED = "av1_hardware_accelerated"
const val FORCE_IPV4 = "force_ipv4"
const val MERGE_OUTPUT_MKV = "merge_to_mkv"
const val USE_CUSTOM_AUDIO_PRESET = "custom_audio_preset"

const val MERGE_MULTI_AUDIO_STREAM = "multi_audio_stream"

const val DOWNLOAD_TYPE_INITIALIZATION = "download_type_init"
private const val DOWNLOAD_TYPE = "download_type"

const val YT_DLP_UPDATE_CHANNEL = "yt-dlp_update_channel"
const val YT_DLP_UPDATE_TIME = "yt-dlp_last_update"
const val YT_DLP_UPDATE_INTERVAL = "yt-dlp_update_interval"
const val YT_DLP_AUTO_UPDATE_WIFI_ONLY = "yt-dlp_auto_update_wifi_only"

private const val INTERVAL_DAY = 86_400_000L
private const val INTERVAL_WEEK = 86_400_000L * 7
private const val INTERVAL_MONTH = 86_400_000L * 30

const val DEFAULT_INTERVAL = INTERVAL_WEEK

val UpdateIntervalList =
    mapOf(
        INTERVAL_DAY to R.string.every_day,
        INTERVAL_WEEK to R.string.every_week,
        INTERVAL_MONTH to R.string.every_month,
    )

const val NOT_SPECIFIED = 0
const val DEFAULT = NOT_SPECIFIED
const val SYSTEM_DEFAULT = NOT_SPECIFIED
const val NOT_CONVERT = NOT_SPECIFIED

const val NONE = NOT_SPECIFIED
const val USE_PREVIOUS_SELECTION = 1

enum class DownloadType {
    Audio,
    Video,
    Playlist,
    Command,
}

const val CONVERT_ASS = 1
const val CONVERT_LRC = 2
const val CONVERT_SRT = 3
const val CONVERT_VTT = 4

const val STABLE = 0
const val PRE_RELEASE = 1

const val YT_DLP_STABLE = 0
const val YT_DLP_NIGHTLY = 1

const val OPUS = 1
const val M4A = 2

const val FORMAT_COMPATIBILITY = 1
const val FORMAT_QUALITY = 2

const val CONVERT_MP3 = 0
const val CONVERT_M4A = 1

const val HIGH = 1
const val MEDIUM = 2
const val LOW = 3
const val ULTRA_LOW = 4

const val RES_HIGHEST = 0
const val RES_2160P = 1
const val RES_1440P = 2
const val RES_1080P = 3
const val RES_720P = 4
const val RES_480P = 5
const val RES_360P = 6
const val RES_LOWEST = 7

const val TEMPLATE_EXAMPLE = """--no-mtime -S "ext""""

const val TEMPLATE_SHORTCUTS = "template_shortcuts"

const val TASK_LIST = "task_list"
const val SAVED_LINKS = "saved_links"

const val VAULT_PASSWORD_ENABLED = "vault_password_enabled"
const val VAULT_PIN_SALT = "vault_pin_salt"
const val VAULT_PIN_HASH = "vault_pin_hash"
const val VAULT_BIOMETRIC_ENABLED = "vault_biometric_enabled"
const val VAULT_SECURITY_EMAIL = "vault_security_email"
const val VAULT_ONBOARDING_COMPLETED = "vault_onboarding_completed"
const val VAULT_BIO_WRAPPED_KEY = "vault_bio_wrapped_key"
const val VAULT_BIO_WRAP_IV = "vault_bio_wrap_iv"

const val YOUTUBE_SIGNED_IN = "youtube_signed_in"
const val YOUTUBE_ACCOUNT_NAME = "youtube_account_name"
const val YOUTUBE_ACCOUNT_AVATAR = "youtube_account_avatar"
const val YOUTUBE_RESTRICTED_MODE = "youtube_restricted_mode"
const val YOUTUBE_DATA_SYNC_ID = "youtube_data_sync_id"

private val StringPreferenceDefaults =
    mapOf(
        SPONSORBLOCK_CATEGORIES to "default",
        MAX_RATE to "1000",
        SUBTITLE_LANGUAGE to "en.*,.*-orig",
        OUTPUT_TEMPLATE to DownloadUtil.OUTPUT_TEMPLATE_ID,
        CUSTOM_OUTPUT_TEMPLATE to DownloadUtil.OUTPUT_TEMPLATE_ID,
    )

private val BooleanPreferenceDefaults =
    mapOf(
        FORMAT_SELECTION to true,
        CONFIGURE to true,
        CELLULAR_DOWNLOAD to false,
        YT_DLP_AUTO_UPDATE to true,
        YT_DLP_AUTO_UPDATE_WIFI_ONLY to true,
        NOTIFICATION to true,
        NOTIFICATION_PROGRESS to true,
        NOTIFICATION_COMPLETED to true,
        NOTIFICATION_RECOMMENDED to false,
        NOTIFICATION_TOOLS to true,
        NOTIFICATION_TOOLBAR to false,
        EMBED_METADATA to true,
        USE_CUSTOM_AUDIO_PRESET to false,
    )

private val IntPreferenceDefaults =
    mapOf(
        TEMPLATE_ID to 0,
        CONCURRENT to 12,
        LANGUAGE to SYSTEM_DEFAULT,
        DARK_THEME_VALUE to DarkThemePreference.ON,
        WELCOME_DIALOG to 1,
        AUDIO_CONVERSION_FORMAT to NOT_SPECIFIED,
        VIDEO_QUALITY to NOT_SPECIFIED,
        VIDEO_FORMAT to FORMAT_QUALITY,
        UPDATE_CHANNEL to STABLE,
        CONVERT_SUBTITLE to NOT_SPECIFIED,
        DOWNLOAD_TYPE_INITIALIZATION to USE_PREVIOUS_SELECTION,
        YT_DLP_UPDATE_CHANNEL to YT_DLP_NIGHTLY,
        DOWNLOAD_TYPE to DownloadType.Video.ordinal,
        MAX_WIFI_TASKS to 6,
        MAX_MOBILE_TASKS to 4,
    )

private val LongPreferenceDefaults = mapOf(YT_DLP_UPDATE_INTERVAL to DEFAULT_INTERVAL)

fun String.getStringDefault() = StringPreferenceDefaults.getOrElse(this) { "" }

object PreferenceUtil {
    private val kv: MMKV = MMKV.defaultMMKV()
    private val json = Json {
        ignoreUnknownKeys = true
        allowStructuredMapKeys = true
    }

    fun String.getInt(default: Int = IntPreferenceDefaults.getOrElse(this) { 0 }): Int =
        kv.decodeInt(this, default)

    fun String.getString(
        default: String = StringPreferenceDefaults.getOrElse(this) { "" }
    ): String = kv.decodeString(this) ?: default

    fun String.getBoolean(
        default: Boolean = BooleanPreferenceDefaults.getOrElse(this) { false }
    ): Boolean = kv.decodeBool(this, default)

    fun String.getLong(default: Long = LongPreferenceDefaults.getOrElse(this) { 0L }) =
        kv.decodeLong(this, default)

    fun String.updateString(newString: String) = kv.encode(this, newString)

    fun String.updateInt(newInt: Int) = kv.encode(this, newInt)

    fun String.updateLong(newLong: Long) = kv.encode(this, newLong)

    fun String.updateBoolean(newValue: Boolean) = kv.encode(this, newValue)

    fun updateValue(key: String, b: Boolean) = key.updateBoolean(b)

    fun encodeInt(key: String, int: Int) = key.updateInt(int)

    fun encodeString(key: String, string: String) = key.updateString(string)

    fun containsKey(key: String) = kv.containsKey(key)

    fun getRestoredTreeUris(): Set<String> {
        val raw = RESTORED_TREE_URIS.getString()
        if (raw.isBlank()) return emptySet()
        return runCatching { json.decodeFromString<Set<String>>(raw) }.getOrElse { emptySet() }
    }

    fun addRestoredTreeUri(uriString: String) {
        val clean = uriString.trim()
        if (clean.isBlank()) return
        val updated = getRestoredTreeUris() + clean
        RESTORED_TREE_URIS.updateString(json.encodeToString(updated))
    }

    fun getAudioConvertFormat(): Int = AUDIO_CONVERSION_FORMAT.getInt()

    fun getVideoResolution(): Int = VIDEO_QUALITY.getInt()

    fun getAudioQuality(): Int = AUDIO_QUALITY.getInt()

    fun getVideoFormat(): Int = VIDEO_FORMAT.getInt()

    fun getAudioFormat(): Int = AUDIO_FORMAT.getInt()

    fun getDownloadType(
        usePreviousType: Boolean = DOWNLOAD_TYPE_INITIALIZATION.getInt() == USE_PREVIOUS_SELECTION
    ): DownloadType? {
        return if (usePreviousType) {
            DownloadType.entries.firstOrNull { it.ordinal == DOWNLOAD_TYPE.getInt() }
                ?: DownloadType.Video
        } else {
            null
        }
    }

    fun updateDownloadType(type: DownloadType) = DOWNLOAD_TYPE.updateInt(type.ordinal)

    fun isNetworkAvailableForDownload() =
        CELLULAR_DOWNLOAD.getBoolean() || !com.bettertube.app.App.connectivityManager.isActiveNetworkMetered

    fun isAutoUpdateEnabled(): Boolean {
        return when {
            isFDroidBuild() -> false
            isDebugBuild() -> false
            else -> AUTO_UPDATE.getBoolean()
        }
    }

    @DeprecatedSinceApi(api = 33)
    fun getLocaleFromPreference(): Locale? {
        val languageCode = LANGUAGE.getInt()
        return LocaleLanguageCodeMap.entries.find { it.value == languageCode }?.key
    }

    fun saveLocalePreference(locale: Locale?) {
        if (Build.VERSION.SDK_INT < 33) {
            LANGUAGE.updateInt(LocaleLanguageCodeMap[locale] ?: SYSTEM_DEFAULT)
        }
    }

    fun getConcurrentFragments(level: Int = CONCURRENT.getInt()): Float {
        return when (level) {
            1 -> 0f
            8 -> 0.33f
            16 -> 0.66f
            else -> 1f
        }
    }

    fun getSponsorBlockCategories(): String = SPONSORBLOCK_CATEGORIES.getString()

    const val COOKIE_HEADER =
        "# Netscape HTTP Cookie File\n" + "# Auto-generated by BetterTube built-in WebView\n"

    val templateListStateFlow: StateFlow<List<CommandTemplate>> =
        DatabaseUtil.getTemplateFlow()
            .stateIn(applicationScope, started = SharingStarted.Eagerly, emptyList())

    private val List<CommandTemplate>.selectedTemplate: CommandTemplate?
        get() = find { it.id == TEMPLATE_ID.getInt() }

    fun getTemplate(): CommandTemplate {
        var template: CommandTemplate? = null
        runBlocking {
            for (cnt in 1..5) {
                template = templateListStateFlow.value.selectedTemplate
                if (template != null) return@runBlocking
                delay(100)
            }
        }
        return template ?: throw NoSuchElementException()
    }

    suspend fun initializeTemplateSample() {
        TEMPLATE_ID.updateInt(
            DatabaseUtil.insertTemplate(
                    CommandTemplate(
                        id = 0,
                        name = context.getString(R.string.custom_command_template),
                        template = TEMPLATE_EXAMPLE,
                    )
                )
                .toInt()
        )
    }

    data class AppSettings(
        val darkTheme: DarkThemePreference = DarkThemePreference(),
        val maxWifiTasks: Int = 6,
        val maxMobileTasks: Int = 4,
        val cellularDownload: Boolean = false,
        val rateLimit: Boolean = false,
        val maxRate: String = "1000",
        val notificationProgress: Boolean = true,
        val notificationCompleted: Boolean = true,
        val notificationRecommended: Boolean = false,
        val notificationTools: Boolean = true,
        val notificationToolbar: Boolean = false,
        val downloadPathDisplay: String = "",
        val contentRegion: String = "",
    )

    fun getMaxDownloadRate(): String = MAX_RATE.getString()

    private val mutableAppSettingsStateFlow =
        MutableStateFlow(
            AppSettings(
                darkTheme =
                    DarkThemePreference(
                        darkThemeValue = kv.decodeInt(DARK_THEME_VALUE, DarkThemePreference.ON),
                        isHighContrastModeEnabled = kv.decodeBool(HIGH_CONTRAST, false),
                    ),
                maxWifiTasks = kv.decodeInt(MAX_WIFI_TASKS, 6).coerceIn(1, 12),
                maxMobileTasks = kv.decodeInt(MAX_MOBILE_TASKS, 4).coerceIn(1, 12),
                cellularDownload = kv.decodeBool(CELLULAR_DOWNLOAD, false),
                rateLimit = kv.decodeBool(RATE_LIMIT, false),
                maxRate = kv.decodeString(MAX_RATE) ?: "1000",
                notificationProgress = kv.decodeBool(NOTIFICATION_PROGRESS, true),
                notificationCompleted = kv.decodeBool(NOTIFICATION_COMPLETED, true),
                notificationRecommended = kv.decodeBool(NOTIFICATION_RECOMMENDED, false),
                notificationTools = kv.decodeBool(NOTIFICATION_TOOLS, true),
                notificationToolbar = kv.decodeBool(NOTIFICATION_TOOLBAR, false),
                downloadPathDisplay = kv.decodeString(DOWNLOAD_PATH_DISPLAY) ?: "",
                contentRegion = (kv.decodeString(CONTENT_REGION) ?: "").trim().uppercase(Locale.US),
            )
        )
    val AppSettingsStateFlow = mutableAppSettingsStateFlow.asStateFlow()

    fun modifyDarkThemePreference(
        darkThemeValue: Int = AppSettingsStateFlow.value.darkTheme.darkThemeValue,
        isHighContrastModeEnabled: Boolean =
            AppSettingsStateFlow.value.darkTheme.isHighContrastModeEnabled,
    ) {
        mutableAppSettingsStateFlow.update {
            it.copy(
                darkTheme =
                    it.darkTheme.copy(
                        darkThemeValue = darkThemeValue,
                        isHighContrastModeEnabled = isHighContrastModeEnabled,
                    )
            )
        }
        applicationScope.launch(Dispatchers.IO) {
            kv.encode(DARK_THEME_VALUE, darkThemeValue)
            kv.encode(HIGH_CONTRAST, isHighContrastModeEnabled)
        }
    }

    fun modifyMaxDownloadTasks(wifiTasks: Int, mobileTasks: Int) {
        val safeWifi = wifiTasks.coerceIn(1, 12)
        val safeMobile = mobileTasks.coerceIn(1, 12)
        kv.encode(MAX_WIFI_TASKS, safeWifi)
        kv.encode(MAX_MOBILE_TASKS, safeMobile)
        mutableAppSettingsStateFlow.update {
            it.copy(maxWifiTasks = safeWifi, maxMobileTasks = safeMobile)
        }
    }

    fun modifyCellularDownload(enabled: Boolean) {
        kv.encode(CELLULAR_DOWNLOAD, enabled)
        mutableAppSettingsStateFlow.update { it.copy(cellularDownload = enabled) }
    }

    fun modifySpeedLimit(enabled: Boolean, maxRateKbps: String = AppSettingsStateFlow.value.maxRate) {
        kv.encode(RATE_LIMIT, enabled)
        kv.encode(MAX_RATE, maxRateKbps)
        mutableAppSettingsStateFlow.update {
            it.copy(rateLimit = enabled, maxRate = maxRateKbps)
        }
    }

    fun modifyNotificationProgress(enabled: Boolean) {
        kv.encode(NOTIFICATION_PROGRESS, enabled)
        mutableAppSettingsStateFlow.update { it.copy(notificationProgress = enabled) }
    }

    fun modifyNotificationCompleted(enabled: Boolean) {
        kv.encode(NOTIFICATION_COMPLETED, enabled)
        mutableAppSettingsStateFlow.update { it.copy(notificationCompleted = enabled) }
    }

    fun modifyNotificationRecommended(enabled: Boolean) {
        kv.encode(NOTIFICATION_RECOMMENDED, enabled)
        mutableAppSettingsStateFlow.update { it.copy(notificationRecommended = enabled) }
    }

    fun modifyNotificationTools(enabled: Boolean) {
        kv.encode(NOTIFICATION_TOOLS, enabled)
        mutableAppSettingsStateFlow.update { it.copy(notificationTools = enabled) }
    }

    fun modifyNotificationToolbar(enabled: Boolean) {
        kv.encode(NOTIFICATION_TOOLBAR, enabled)
        mutableAppSettingsStateFlow.update { it.copy(notificationToolbar = enabled) }
    }

    fun modifyDownloadPathDisplay(displayPath: String) {
        kv.encode(DOWNLOAD_PATH_DISPLAY, displayPath)
        mutableAppSettingsStateFlow.update { it.copy(downloadPathDisplay = displayPath) }
    }

    fun modifyContentRegion(regionCode: String) {
        val normalized = regionCode.trim().uppercase(Locale.US).take(2)
        kv.encode(CONTENT_REGION, normalized)
        mutableAppSettingsStateFlow.update { it.copy(contentRegion = normalized) }
    }

    fun resolveEffectiveRegionCode(): String {
        val saved = AppSettingsStateFlow.value.contentRegion.trim().uppercase(Locale.US)
        if (saved.length == 2) return saved
        val sysCountry = Locale.getDefault().country.trim().uppercase(Locale.US)
        return if (sysCountry.length == 2) sysCountry else "US"
    }

    fun encodeTaskListBackup(map: Map<Task, Task.State>) =
        runCatching { json.encodeToString<Map<Task, Task.State>>(map) }
            .onSuccess { kv.encode(TASK_LIST, it) }
            .onFailure { it.printStackTrace() }

    fun decodeTaskListBackup(): Map<Task, Task.State> =
        runCatching {
                kv.decodeString(TASK_LIST)?.let { json.decodeFromString<Map<Task, Task.State>>(it) }
            }
            .onFailure { it.printStackTrace() }
            .getOrNull() ?: emptyMap()

    fun getSavedLinks(): Set<String> = kv.decodeStringSet(SAVED_LINKS) ?: emptySet()

    fun updateSavedLinks(links: Set<String>) = kv.encode(SAVED_LINKS, links)
}

data class DarkThemePreference(
    val darkThemeValue: Int = ON,
    val isHighContrastModeEnabled: Boolean = false,
) {
    companion object {
        const val FOLLOW_SYSTEM = 1
        const val ON = 2
        const val OFF = 3
    }

    @Composable
    fun isDarkTheme(): Boolean {
        return if (darkThemeValue == FOLLOW_SYSTEM) isSystemInDarkTheme() else darkThemeValue == ON
    }

    @Composable
    fun getDarkThemeDesc(): String {
        return when (darkThemeValue) {
            FOLLOW_SYSTEM -> stringResource(R.string.theme_use_system)
            ON -> stringResource(R.string.theme_dark)
            else -> stringResource(R.string.theme_light)
        }
    }
}

object PreferenceStrings {
    fun getSubtitleConversionFormat(subtitleFormat: Int = CONVERT_SUBTITLE.getInt()): String =
        when (subtitleFormat) {
            CONVERT_LRC -> context.getString(R.string.convert_to, "lrc")
            CONVERT_ASS -> context.getString(R.string.convert_to, "ass")
            CONVERT_SRT -> context.getString(R.string.convert_to, "srt")
            CONVERT_VTT -> context.getString(R.string.convert_to, "vtt")
            else -> context.getString(R.string.not_convert)
        }

    @Composable
    fun getAudioFormatDesc(audioFormatCode: Int = PreferenceUtil.getAudioFormat()): String =
        when (audioFormatCode) {
            M4A -> "M4A"
            OPUS -> "OPUS"
            else -> stringResource(R.string.not_specified)
        }

    @Composable
    fun getAudioQualityDesc(audioQualityCode: Int = PreferenceUtil.getAudioQuality()): String =
        when (audioQualityCode) {
            NOT_SPECIFIED -> stringResource(R.string.best_quality)
            HIGH -> "192 Kbps"
            MEDIUM -> "128 Kbps"
            LOW -> "64 Kbps"
            ULTRA_LOW -> "32 Kbps"
            else -> stringResource(R.string.lowest_bitrate)
        }

    @Composable
    fun getAudioConvertDesc(audioFormatCode: Int = PreferenceUtil.getAudioConvertFormat()): String {
        return when (audioFormatCode) {
            0 -> stringResource(R.string.convert_to).format("mp3")
            else -> stringResource(R.string.convert_to).format("m4a")
        }
    }

    @Composable
    fun getVideoFormatDescComp(videoFormatCode: Int = PreferenceUtil.getVideoFormat()): String {
        return when (videoFormatCode) {
            FORMAT_COMPATIBILITY -> stringResource(R.string.prefer_compatibility_desc)
            FORMAT_QUALITY -> stringResource(R.string.prefer_quality_desc)
            else -> stringResource(R.string.not_specified)
        }
    }

    @Composable
    fun getVideoResolutionDesc(
        videoQualityCode: Int = PreferenceUtil.getVideoResolution()
    ): String {
        return when (videoQualityCode) {
            1 -> "2160p"
            2 -> "1440p"
            3 -> "1080p"
            4 -> "720p"
            5 -> "480p"
            6 -> "360p"
            7 -> stringResource(R.string.lowest_quality)
            else -> stringResource(R.string.best_quality)
        }
    }

    @Composable
    fun getVideoFormatLabel(videoFormatPreference: Int = PreferenceUtil.getVideoFormat()): String {
        return when (videoFormatPreference) {
            FORMAT_COMPATIBILITY -> stringResource(id = R.string.legacy)
            else -> stringResource(id = R.string.quality)
        }
    }

    @Composable
    fun getUpdateIntervalText(interval: Long): String {
        return stringResource(
            id =
                when (interval) {
                    INTERVAL_DAY -> R.string.every_day
                    INTERVAL_WEEK -> R.string.every_week
                    INTERVAL_MONTH -> R.string.every_month
                    else -> R.string.disabled
                }
        )
    }

    @Composable
    fun getAudioPresetText(preferences: DownloadUtil.DownloadPreferences): String {
        return with(preferences) {
            when {
                formatSorting -> sortingFields
                !useCustomAudioPreset -> stringResource(R.string.best_quality)
                convertAudio -> {
                    when (audioConvertFormat) {
                        CONVERT_MP3 -> stringResource(R.string.convert_to, "MP3")
                        else -> stringResource(R.string.convert_to, "M4A")
                    }
                }
                else -> {
                    val preferredFormat =
                        when (audioFormat) {
                            M4A -> stringResource(R.string.prefer_placeholder, "M4A")
                            OPUS -> stringResource(R.string.prefer_placeholder, "OPUS")
                            else -> null
                        }
                    val preferredQuality =
                        when (audioQuality) {
                            NOT_SPECIFIED -> stringResource(R.string.best_quality)
                            HIGH -> "192 Kbps"
                            MEDIUM -> "128 Kbps"
                            LOW -> "64 Kbps"
                            ULTRA_LOW -> "32 Kbps"
                            else -> stringResource(R.string.lowest_bitrate)
                        }
                    listOfNotNull(preferredFormat, preferredQuality).joinToString(separator = ", ")
                }
            }
        }
    }

    @Composable
    fun getVideoPresetText(preferences: DownloadUtil.DownloadPreferences): String {
        return with(preferences) {
            when {
                formatSorting -> sortingFields
                else -> {
                    val preferredFormat =
                        stringResource(
                            id = R.string.prefer_placeholder,
                            stringResource(
                                id =
                                    if (videoFormat == FORMAT_QUALITY) R.string.quality
                                    else R.string.legacy
                            ),
                        )
                    val preferredResolution = getVideoResolutionDesc(videoResolution)
                    listOf(preferredFormat, preferredResolution).joinToString(separator = ", ")
                }
            }
        }
    }
}
