package com.bettertube.app.util

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteDatabase.OPEN_READONLY
import android.media.MediaCodec
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import android.webkit.CookieManager
import android.webkit.MimeTypeMap
import androidx.annotation.CheckResult
import com.bettertube.app.App
import com.bettertube.app.App.Companion.audioDownloadDir
import com.bettertube.app.App.Companion.context
import com.bettertube.app.App.Companion.videoDownloadDir
import com.bettertube.app.Downloader
import com.bettertube.app.Downloader.onProcessEnded
import com.bettertube.app.Downloader.onProcessStarted
import com.bettertube.app.Downloader.onTaskEnded
import com.bettertube.app.Downloader.onTaskError
import com.bettertube.app.Downloader.onTaskStarted
import com.bettertube.app.Downloader.toNotificationId
import com.bettertube.app.R
import com.bettertube.app.database.objects.CommandTemplate
import com.bettertube.app.database.objects.DownloadedVideoInfo
import com.bettertube.app.download.Task
import com.bettertube.app.util.FileUtil.getArchiveFile
import com.bettertube.app.util.FileUtil.getConfigFile
import com.bettertube.app.util.FileUtil.getCookiesFile
import com.bettertube.app.util.FileUtil.getExternalTempDir
import com.bettertube.app.util.FileUtil.getFileName
import com.bettertube.app.util.FileUtil.getFileSize
import com.bettertube.app.util.FileUtil.getSdcardTempDir
import com.bettertube.app.util.FileUtil.moveFilesToSdcard
import com.bettertube.app.util.PreferenceUtil.COOKIE_HEADER
import com.bettertube.app.util.PreferenceUtil.getBoolean
import com.bettertube.app.util.PreferenceUtil.getInt
import com.bettertube.app.util.PreferenceUtil.getString
import com.bettertube.app.util.PreferenceUtil.updateBoolean
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.YoutubeDLRequest
import com.yausername.youtubedl_android.YoutubeDLResponse
import java.io.File
import java.nio.ByteBuffer
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

object DownloadUtil {

    object CookieScheme {
        const val NAME = "name"
        const val VALUE = "value"
        const val SECURE = "is_secure"
        const val EXPIRY = "expires_utc"
        const val HOST = "host_key"
        const val PATH = "path"
    }

    private val jsonFormat = Json { ignoreUnknownKeys = true }

    private const val TAG = "DownloadUtil"

    const val BASENAME = "%(title).120B"

    const val EXTENSION = ".%(ext)s"

    private const val ID = "[%(id)s]"

    private const val CLIP_TIMESTAMP = "%(section_start)d-%(section_end)d"

    const val OUTPUT_TEMPLATE_DEFAULT = BASENAME + EXTENSION

    const val OUTPUT_TEMPLATE_ID = "$BASENAME $ID$EXTENSION"

    private const val OUTPUT_TEMPLATE_CLIPS = "$BASENAME [$CLIP_TIMESTAMP]$EXTENSION"

    private const val OUTPUT_TEMPLATE_CHAPTERS =
        "chapter:$BASENAME/%(section_number)d - %(section_title).200B$EXTENSION"

    private const val OUTPUT_TEMPLATE_SPLIT = "$BASENAME/$OUTPUT_TEMPLATE_DEFAULT"

    private const val PLAYLIST_TITLE_SUBDIRECTORY_PREFIX = "%(playlist)s/"

    private const val CROP_ARTWORK_COMMAND =
        """--ppa "ffmpeg: -c:v mjpeg -vf crop=\"'if(gt(ih,iw),iw,ih)':'if(gt(iw,ih),ih,iw)'\"""""

    @CheckResult
    fun getPlaylistOrVideoInfo(
        playlistURL: String,
        downloadPreferences: DownloadPreferences = DownloadPreferences.createFromPreferences(),
        onWarningDetected: ((String) -> Unit)? = null,
    ): Result<YoutubeDLInfo> =
        YoutubeDL.runCatching {
            val isPlaylistCandidate = FastMediaExtractor.isLikelyPlaylistOrFeedUrl(playlistURL)
            val request = YoutubeDLRequest(playlistURL)
            with(request) {
                if (isPlaylistCandidate) {
                    addOption("--flat-playlist")
                } else {
                    addOption("--no-playlist")
                }
                buildYouTubeExtractorArgs(
                    url = playlistURL,
                    skipTranslatedSubs = false,
                    forInfoFetch = true,
                )?.let { addOption("--extractor-args", it) }
                applyJsRuntimeAndEjs(playlistURL)
                addOption("--dump-single-json")
                addOption("--trim-filenames", 150)
                addOption("-o", BASENAME)
                addOption("-R", "1")
                addOption("--extractor-retries", "1")
                addOption("--socket-timeout", "8")
                downloadPreferences.run {
                    if (extractAudio) {
                        addOption("-x")
                    }
                    applyFormatSorter(this, toFormatSorter())
                    if (proxy) {
                        enableProxy(proxyUrl)
                    }
                    if (forceIpv4) {
                        addOption("-4")
                    }
                    if (cookies || (cookieHeader.isBlank() && context.getCookiesFile().exists())) {
                        enableCookies(userAgentString)
                    }
                    applyHttpHeaders(this)
                    if (restrictFilenames) {
                        addOption("--restrict-filenames")
                    }
                }
            }
            val response =
                YoutubeDL.getInstance().execute(request, playlistURL) { _, _, line ->
                    if (line.contains("WARNING:", ignoreCase = true)) {
                        onWarningDetected?.invoke(line)
                    }
                }
            if (response.err.contains("WARNING:", ignoreCase = true)) {
                onWarningDetected?.invoke(response.err)
            }
            response.out.run {
                val playlistInfo = jsonFormat.decodeFromString<PlaylistResult>(this)
                if (playlistInfo.type != "playlist") {
                    jsonFormat.decodeFromString<VideoInfo>(this)
                } else playlistInfo
            }
        }

    @CheckResult
    fun searchYtDlp(
        query: String,
        limit: Int = 20,
        taskKey: String? = "search_${query.hashCode()}",
        downloadPreferences: DownloadPreferences = DownloadPreferences.createFromPreferences(),
    ): Result<List<PlaylistEntry>> =
        YoutubeDL.runCatching {
            val trimmed = query.trim()
            require(trimmed.isNotEmpty())
            val searchTarget = "ytsearch$limit:$trimmed"
            val request = YoutubeDLRequest(searchTarget).apply {
                addOption("--flat-playlist")
                addOption("--dump-single-json")
                addOption("-R", "1")
                addOption("--socket-timeout", "10")
                applyJsRuntimeAndEjs(searchTarget)
                downloadPreferences.run {
                    if (proxy) enableProxy(proxyUrl)
                    if (forceIpv4) addOption("-4")
                    if (cookies || context.getCookiesFile().exists()) {
                        enableCookies(userAgentString)
                    }
                }
            }
            val output = YoutubeDL.getInstance().execute(request, taskKey, null).out
            val result = jsonFormat.decodeFromString<PlaylistResult>(output)
            result.entries.orEmpty()
        }

    @CheckResult
    fun fetchFlatPlaylistFeed(
        feedUrl: String,
        limit: Int = 35,
        taskKey: String? = "feed_${feedUrl.hashCode()}",
        downloadPreferences: DownloadPreferences = DownloadPreferences.createFromPreferences(),
    ): Result<PlaylistResult> =
        YoutubeDL.runCatching {
            val request = YoutubeDLRequest(feedUrl).apply {
                addOption("--flat-playlist")
                addOption("--dump-single-json")
                addOption("--playlist-end", limit)
                addOption("-R", "1")
                addOption("--socket-timeout", "12")
                applyJsRuntimeAndEjs(feedUrl)
                downloadPreferences.run {
                    if (proxy) enableProxy(proxyUrl)
                    if (forceIpv4) addOption("-4")
                    if (cookies || context.getCookiesFile().exists()) {
                        enableCookies(userAgentString)
                    }
                }
            }
            val output = YoutubeDL.getInstance().execute(request, taskKey, null).out
            jsonFormat.decodeFromString<PlaylistResult>(output)
        }

    @CheckResult
    private fun getVideoInfo(
        request: YoutubeDLRequest,
        taskKey: String? = null,
    ): Result<VideoInfo> =
        request.runCatching {
            val response: YoutubeDLResponse =
                YoutubeDL.getInstance().execute(request, taskKey, null)
            jsonFormat.decodeFromString(response.out)
        }

    @CheckResult
    fun fetchVideoInfoFromUrl(
        url: String,
        playlistIndex: Int? = null,
        taskKey: String? = null,
        preferences: DownloadPreferences = DownloadPreferences.createFromPreferences(),
    ): Result<VideoInfo> {
        with(preferences) {
            val request =
                YoutubeDLRequest(url).apply {
                    addOption("-o", BASENAME)
                    addOption("--trim-filenames", 150)
                    if (restrictFilenames) {
                        addOption("--restrict-filenames")
                    }
                    if (extractAudio) {
                        addOption("-x")
                    }
                    applyFormatSorter(this@with, toFormatSorter())
                    if (cookies || (cookieHeader.isBlank() && context.getCookiesFile().exists())) {
                        enableCookies(userAgentString)
                    }
                    applyHttpHeaders(this@with)
                    if (proxy) {
                        enableProxy(proxyUrl)
                    }
                    if (forceIpv4) {
                        addOption("-4")
                    }
                    if (autoSubtitle) {
                        addOption("--write-auto-subs")
                    }
                    buildYouTubeExtractorArgs(
                        url = url,
                        skipTranslatedSubs = autoSubtitle && !autoTranslatedSubtitles,
                        forInfoFetch = true,
                    )?.let { addOption("--extractor-args", it) }
                    applyJsRuntimeAndEjs(url)
                    if (playlistIndex != null) {
                        addOption("--playlist-items", playlistIndex)
                        addOption("--dump-json")
                    } else {
                        addOption("--dump-single-json")
                        addOption("--no-playlist")
                    }
                    addOption("-R", "1")
                    addOption("--extractor-retries", "1")
                    addOption("--socket-timeout", "8")
                }
            return getVideoInfo(request, taskKey)
        }
    }

    @Serializable
    data class DownloadPreferences(
        val extractAudio: Boolean,
        val createThumbnail: Boolean,
        val downloadPlaylist: Boolean,
        val subdirectoryExtractor: Boolean,
        val subdirectoryPlaylistTitle: Boolean,
        val commandDirectory: String,
        val downloadSubtitle: Boolean,
        val embedSubtitle: Boolean,
        val keepSubtitle: Boolean,
        val subtitleLanguage: String,
        val autoSubtitle: Boolean,
        val autoTranslatedSubtitles: Boolean,
        val convertSubtitle: Int,
        val concurrentFragments: Int,
        val sponsorBlock: Boolean,
        val sponsorBlockCategory: String,
        val cookies: Boolean,
        val aria2c: Boolean,
        val useCustomAudioPreset: Boolean,
        val audioFormat: Int,
        val audioQuality: Int,
        val convertAudio: Boolean,
        val formatSorting: Boolean,
        val sortingFields: String,
        val audioConvertFormat: Int,
        val audioBitrate: String = "",
        val videoFormat: Int,
        val formatIdString: String,
        val videoResolution: Int,
        val privateMode: Boolean,
        val rateLimit: Boolean,
        val maxDownloadRate: String,
        val privateDirectory: Boolean,
        val cropArtwork: Boolean,
        val sdcard: Boolean,
        val sdcardUri: String,
        val embedThumbnail: Boolean,
        val videoClips: List<VideoClip>,
        val splitByChapter: Boolean,
        val debug: Boolean,
        val proxy: Boolean,
        val proxyUrl: String,
        val newTitle: String,
        val userAgentString: String,
        val outputTemplate: String,
        val useDownloadArchive: Boolean,
        val embedMetadata: Boolean,
        val restrictFilenames: Boolean,
        val supportAv1HardwareDecoding: Boolean,
        val forceIpv4: Boolean,
        val mergeAudioStream: Boolean,
        val mergeToMkv: Boolean,
        val refererUrl: String = "",
        val cookieHeader: String = "",
        val strictTrackNaming: Boolean = false,
    ) {
        companion object {
            val EMPTY =
                DownloadPreferences(
                    extractAudio = false,
                    createThumbnail = false,
                    downloadPlaylist = false,
                    subdirectoryExtractor = false,
                    subdirectoryPlaylistTitle = false,
                    commandDirectory = "",
                    downloadSubtitle = false,
                    embedSubtitle = false,
                    keepSubtitle = false,
                    subtitleLanguage = "",
                    autoSubtitle = false,
                    autoTranslatedSubtitles = false,
                    convertSubtitle = 0,
                    concurrentFragments = 0,
                    sponsorBlock = false,
                    sponsorBlockCategory = "",
                    cookies = false,
                    aria2c = false,
                    audioFormat = 0,
                    audioQuality = 0,
                    convertAudio = false,
                    formatSorting = false,
                    sortingFields = "",
                    audioConvertFormat = 0,
                    audioBitrate = "",
                    videoFormat = 0,
                    formatIdString = "",
                    videoResolution = 0,
                    privateMode = false,
                    rateLimit = false,
                    maxDownloadRate = "",
                    privateDirectory = false,
                    cropArtwork = false,
                    sdcard = false,
                    sdcardUri = "",
                    embedThumbnail = false,
                    videoClips = emptyList(),
                    splitByChapter = false,
                    debug = false,
                    proxy = false,
                    proxyUrl = "",
                    newTitle = "",
                    userAgentString = "",
                    outputTemplate = "",
                    useDownloadArchive = false,
                    embedMetadata = false,
                    restrictFilenames = false,
                    supportAv1HardwareDecoding = false,
                    forceIpv4 = false,
                    mergeAudioStream = false,
                    mergeToMkv = false,
                    useCustomAudioPreset = false,
                )

            fun createFromPreferences(): DownloadPreferences {
                val downloadSubtitle = SUBTITLE.getBoolean()
                val embedSubtitle = EMBED_SUBTITLE.getBoolean()
                return DownloadPreferences(
                    extractAudio = EXTRACT_AUDIO.getBoolean(),
                    createThumbnail = THUMBNAIL.getBoolean(),
                    downloadPlaylist = PLAYLIST.getBoolean(),
                    subdirectoryExtractor = SUBDIRECTORY_EXTRACTOR.getBoolean(),
                    subdirectoryPlaylistTitle = SUBDIRECTORY_PLAYLIST_TITLE.getBoolean(),
                    commandDirectory = COMMAND_DIRECTORY.getString(),
                    downloadSubtitle = downloadSubtitle,
                    embedSubtitle = embedSubtitle,
                    keepSubtitle = KEEP_SUBTITLE_FILES.getBoolean(),
                    subtitleLanguage = SUBTITLE_LANGUAGE.getString(),
                    autoSubtitle = AUTO_SUBTITLE.getBoolean(),
                    autoTranslatedSubtitles = AUTO_TRANSLATED_SUBTITLES.getBoolean(),
                    convertSubtitle = CONVERT_SUBTITLE.getInt(),
                    concurrentFragments = CONCURRENT.getInt(),
                    sponsorBlock = SPONSORBLOCK.getBoolean(),
                    sponsorBlockCategory = PreferenceUtil.getSponsorBlockCategories(),
                    cookies = COOKIES.getBoolean(),
                    aria2c = ARIA2C.getBoolean(),
                    useCustomAudioPreset = USE_CUSTOM_AUDIO_PRESET.getBoolean(),
                    audioFormat = AUDIO_FORMAT.getInt(),
                    audioQuality = AUDIO_QUALITY.getInt(),
                    convertAudio = AUDIO_CONVERT.getBoolean(),
                    formatSorting = FORMAT_SORTING.getBoolean(),
                    sortingFields = SORTING_FIELDS.getString(),
                    audioConvertFormat = PreferenceUtil.getAudioConvertFormat(),
                    audioBitrate = "",
                    videoFormat = PreferenceUtil.getVideoFormat(),
                    formatIdString = "",
                    videoResolution = PreferenceUtil.getVideoResolution(),
                    privateMode = PRIVATE_MODE.getBoolean(),
                    rateLimit = RATE_LIMIT.getBoolean(),
                    maxDownloadRate = PreferenceUtil.getMaxDownloadRate(),
                    privateDirectory = PRIVATE_DIRECTORY.getBoolean(),
                    cropArtwork = CROP_ARTWORK.getBoolean(),
                    sdcard = SDCARD_DOWNLOAD.getBoolean(),
                    sdcardUri = SDCARD_URI.getString(),
                    embedThumbnail = EMBED_THUMBNAIL.getBoolean(),
                    videoClips = emptyList(),
                    splitByChapter = false,
                    debug = DEBUG.getBoolean(),
                    proxy = PROXY.getBoolean(),
                    proxyUrl = PROXY_URL.getString(),
                    newTitle = "",
                    userAgentString =
                        USER_AGENT_STRING.run { if (USER_AGENT.getBoolean()) getString() else "" },
                    outputTemplate = OUTPUT_TEMPLATE.getString(),
                    useDownloadArchive = DOWNLOAD_ARCHIVE.getBoolean(),
                    embedMetadata = EMBED_METADATA.getBoolean(),
                    restrictFilenames = RESTRICT_FILENAMES.getBoolean(),
                    supportAv1HardwareDecoding = checkIfAv1HardwareAccelerated(),
                    forceIpv4 = FORCE_IPV4.getBoolean(),
                    mergeAudioStream = false,
                    mergeToMkv =
                        (downloadSubtitle && embedSubtitle) || MERGE_OUTPUT_MKV.getBoolean(),
                )
            }
        }
    }

    private fun YoutubeDLRequest.enableCookies(userAgentString: String): YoutubeDLRequest =
        this.addOption("--cookies", context.getCookiesFile().absolutePath)

    private fun YoutubeDLRequest.applyHttpHeaders(preferences: DownloadPreferences): YoutubeDLRequest =
        this.apply {
            if (preferences.userAgentString.isNotBlank()) {
                addOption("--add-header", "User-Agent:${preferences.userAgentString}")
            }
            if (preferences.refererUrl.isNotBlank()) {
                addOption("--add-header", "Referer:${preferences.refererUrl}")
            }
            if (preferences.cookieHeader.isNotBlank()) {
                addOption("--add-header", "Cookie:${preferences.cookieHeader}")
            }
        }

    private fun YoutubeDLRequest.enableProxy(proxyUrl: String): YoutubeDLRequest =
        this.addOption("--proxy", proxyUrl)

    private fun YoutubeDLRequest.useDownloadArchive(): YoutubeDLRequest =
        this.addOption("--download-archive", context.getArchiveFile().absolutePath)

    @CheckResult
    fun getCookieListFromDatabase(): Result<List<Cookie>> = runCatching {
        CookieManager.getInstance().run {
            if (!hasCookies()) throw Exception("There are no cookies in the database!")
            flush()
        }
        SQLiteDatabase.openDatabase(
                context.dataDir.resolve("app_webview/Default/Cookies").absolutePath,
                null,
                OPEN_READONLY,
            )
            .run {
                val projection =
                    arrayOf(
                        CookieScheme.HOST,
                        CookieScheme.EXPIRY,
                        CookieScheme.PATH,
                        CookieScheme.NAME,
                        CookieScheme.VALUE,
                        CookieScheme.SECURE,
                    )
                val cookieList = mutableListOf<Cookie>()
                query("cookies", projection, null, null, null, null, null).run {
                    while (moveToNext()) {
                        val expiry = getLong(getColumnIndexOrThrow(CookieScheme.EXPIRY))
                        val name = getString(getColumnIndexOrThrow(CookieScheme.NAME))
                        val value = getString(getColumnIndexOrThrow(CookieScheme.VALUE))
                        val path = getString(getColumnIndexOrThrow(CookieScheme.PATH))
                        val secure = getLong(getColumnIndexOrThrow(CookieScheme.SECURE)) == 1L
                        val hostKey = getString(getColumnIndexOrThrow(CookieScheme.HOST))

                        val host = if (hostKey[0] != '.') ".$hostKey" else hostKey
                        cookieList.add(
                            Cookie(
                                domain = host,
                                name = name,
                                value = value,
                                path = path,
                                secure = secure,
                                expiry = expiry,
                            )
                        )
                    }
                    close()
                }
                close()
                cookieList
            }
    }

    fun List<Cookie>.toCookiesFileContent(): String =
        this.fold(StringBuilder(COOKIE_HEADER)) { acc, cookie ->
                acc.append(cookie.toNetscapeCookieString()).append("\n")
            }
            .toString()

    fun getCookiesContentFromDatabase(): Result<String> =
        getCookieListFromDatabase().mapCatching { it.toCookiesFileContent() }

    private fun YoutubeDLRequest.enableAria2c(): YoutubeDLRequest =
        this.addOption("--downloader", "libaria2c.so")
            .addOption(
                "--downloader-args",
                "aria2c:-x 16 -s 16 -k 1M --min-split-size=1M --file-allocation=none --max-concurrent-downloads=8 --summary-interval=1",
            )

    private fun YoutubeDLRequest.addOptionsForVideoDownloads(
        downloadPreferences: DownloadPreferences
    ): YoutubeDLRequest =
        this.apply {
            downloadPreferences.run {
                addOption("--add-metadata")
                addOption("--no-embed-info-json")
                if (formatIdString.isNotEmpty()) {
                    addOption("-f", formatIdString)
                    if (mergeAudioStream) {
                        addOption("--audio-multistreams")
                    }
                } else {
                    applyFormatSorter(this, toFormatSorter())
                }
                if (downloadSubtitle) {
                    if (autoSubtitle) {
                        addOption("--write-auto-subs")
                    }
                    subtitleLanguage
                        .takeIf { it.isNotEmpty() }
                        ?.let { addOption("--sub-langs", it) }
                    if (embedSubtitle) {
                        addOption("--embed-subs")
                        if (keepSubtitle) {
                            addOption("--write-subs")
                        }
                    } else {
                        addOption("--write-subs")
                    }
                    when (convertSubtitle) {
                        CONVERT_ASS -> addOption("--convert-subs", "ass")
                        CONVERT_SRT -> addOption("--convert-subs", "srt")
                        CONVERT_VTT -> addOption("--convert-subs", "vtt")
                        CONVERT_LRC -> addOption("--convert-subs", "lrc")
                        else -> {}
                    }
                }
                if (mergeToMkv) {
                    addOption("--remux-video", "mkv")
                    addOption("--merge-output-format", "mkv")
                }
                if (embedThumbnail) {
                    addOption("--embed-thumbnail")
                }
                if (videoClips.isEmpty()) addOption("--embed-chapters")
            }
        }

    @CheckResult
    private fun DownloadPreferences.toAudioFormatSorter(): String =
        this.run {
            if (!useCustomAudioPreset) return@run ""
            val format =
                when (audioFormat) {
                    M4A -> "acodec:aac"
                    OPUS -> "acodec:opus"
                    else -> ""
                }
            val quality =
                when (audioQuality) {
                    HIGH -> "abr~192"
                    MEDIUM -> "abr~128"
                    LOW -> "abr~64"
                    else -> ""
                }
            return@run connectWithDelimiter(format, quality, delimiter = ",")
        }

    @CheckResult
    private fun DownloadPreferences.toVideoFormatSorter(): String =
        this.run {
            val format =
                when (videoFormat) {
                    FORMAT_COMPATIBILITY -> "proto,vcodec:h264,ext"
                    FORMAT_QUALITY ->
                        if (supportAv1HardwareDecoding) {
                            "vcodec:av01"
                        } else {
                            "vcodec:vp9.2"
                        }

                    else -> ""
                }
            val res =
                when (videoResolution) {
                    1 -> "res:2160"
                    2 -> "res:1440"
                    3 -> "res:1080"
                    4 -> "res:720"
                    5 -> "res:480"
                    6 -> "res:360"
                    7 -> "+res"
                    else -> ""
                }
            val sorter = if (videoFormat == FORMAT_COMPATIBILITY) {
                connectWithDelimiter(format, res, delimiter = ",")
            } else {
                connectWithDelimiter(res, format, delimiter = ",")
            }
            return@run sorter
        }

    private fun YoutubeDLRequest.applyFormatSorter(
        preferences: DownloadPreferences,
        sorter: String,
    ) =
        preferences.run {
            if (formatSorting && sortingFields.isNotEmpty()) addOption("-S", sortingFields)
            else if (sorter.isNotEmpty()) addOption("-S", sorter) else {}
        }

    @CheckResult
    fun DownloadPreferences.toFormatSorter(): String =
        connectWithDelimiter(
            this.toVideoFormatSorter(),
            this.toAudioFormatSorter(),
            delimiter = ",",
        )

    private fun YoutubeDLRequest.addOptionsForAudioDownloads(
        id: String,
        preferences: DownloadPreferences,
        playlistUrl: String,
    ): YoutubeDLRequest =
        this.apply {
            with(preferences) {
                addOption("-x")
                if (downloadSubtitle) {
                    addOption("--write-subs")

                    if (autoSubtitle) {
                        addOption("--write-auto-subs")
                    }
                    subtitleLanguage
                        .takeIf { it.isNotEmpty() }
                        ?.let { addOption("--sub-langs", it) }
                    when (convertSubtitle) {
                        CONVERT_ASS -> addOption("--convert-subs", "ass")
                        CONVERT_SRT -> addOption("--convert-subs", "srt")
                        CONVERT_VTT -> addOption("--convert-subs", "vtt")
                        CONVERT_LRC -> addOption("--convert-subs", "lrc")
                        else -> {}
                    }
                }
                if (formatIdString.isNotEmpty()) {
                    addOption("-f", formatIdString)
                    if (mergeAudioStream) {
                        addOption("--audio-multistreams")
                    }
                } else if (convertAudio) {
                    when (audioConvertFormat) {
                        CONVERT_MP3 -> {
                            addOption("--audio-format", "mp3")
                            if (audioBitrate.isNotEmpty()) {
                                addOption("--audio-quality", audioBitrate)
                            }
                        }

                        CONVERT_M4A -> {
                            addOption("--audio-format", "m4a")
                            if (audioBitrate.isNotEmpty()) {
                                addOption("--audio-quality", audioBitrate)
                            }
                        }
                    }
                } else {
                    applyFormatSorter(preferences, toAudioFormatSorter())
                }

                if (embedMetadata) {
                    addOption("--embed-metadata")
                    addOption("--embed-thumbnail")
                    addOption("--convert-thumbnails", "jpg")

                    if (cropArtwork) {
                        val configFile = context.getConfigFile(id)
                        FileUtil.writeContentToFile(CROP_ARTWORK_COMMAND, configFile)
                        addOption("--config", configFile.absolutePath)
                    }
                }
                addOption("--parse-metadata", "%(release_year,upload_date)s:%(meta_date)s")

                if (playlistUrl.isNotEmpty()) {
                    addOption("--parse-metadata", "%(album,playlist,title)s:%(meta_album)s")
                    addOption("--parse-metadata", "%(track_number,playlist_index)d:%(meta_track)s")
                } else {
                    addOption("--parse-metadata", "%(album,title)s:%(meta_album)s")
                }
            }
        }

    private fun insertInfoIntoDownloadHistory(
        videoInfo: VideoInfo,
        filePaths: List<String>,
        preferences: DownloadPreferences,
    ): List<String> =
        filePaths.onEach {
            DatabaseUtil.insertInfo(
                videoInfo.toDownloadedVideoInfo(videoPath = it, preferences = preferences)
            )
        }

    private fun VideoInfo.toDownloadedVideoInfo(
        id: Int = 0,
        videoPath: String,
        preferences: DownloadPreferences = DownloadPreferences.EMPTY,
    ): DownloadedVideoInfo {
        val ext = File(videoPath).extension.lowercase(Locale.US)
        val isAudio =
            preferences.extractAudio ||
                vcodec == "none" ||
                ext in setOf("mp3", "m4a", "opus", "aac", "flac", "wav", "ogg")
        val qualityTag =
            if (isAudio) {
                when {
                    ext.isNotBlank() -> ext.uppercase(Locale.US)
                    preferences.audioConvertFormat == CONVERT_MP3 -> "MP3"
                    else -> "M4A"
                }
            } else {
                val selectorHeight =
                    Regex("""height<=(\d+)""")
                        .find(preferences.formatIdString)
                        ?.groupValues
                        ?.getOrNull(1)
                        ?.toIntOrNull()
                val rawHeight =
                    selectorHeight
                        ?: requestedFormats?.firstOrNull { it.containsVideo() }?.height?.toInt()
                        ?: height?.toInt()
                when {
                    rawHeight != null && rawHeight >= 2160 -> "4K"
                    rawHeight != null && rawHeight >= 1440 -> "2K"
                    rawHeight != null && rawHeight > 0 -> "${rawHeight}P"
                    else ->
                        when (preferences.videoResolution) {
                            RES_2160P -> "4K"
                            RES_1440P -> "2K"
                            RES_1080P -> "1080P"
                            RES_720P -> "720P"
                            RES_480P -> "480P"
                            RES_360P -> "360P"
                            else -> ""
                        }
                }
            }
        val hasSidecarSubtitles =
            runCatching {
                    val file = File(videoPath)
                    val parent = file.parentFile
                    val base = file.nameWithoutExtension
                    parent
                        ?.listFiles()
                        ?.any { sibling ->
                            sibling.isFile &&
                                sibling.name.startsWith(base) &&
                                sibling.name.contains(Regex(SUBTITLE_REGEX))
                        } == true
                }
                .getOrDefault(false)

        val resolvedTitle =
            if (preferences.strictTrackNaming && preferences.newTitle.isNotBlank()) {
                preferences.newTitle.trim()
            } else {
                sanitizeDownloadTitle(title, extractorKey, this.id)
            }

        return DownloadedVideoInfo(
            id = id,
            videoTitle = resolvedTitle,
            videoAuthor = uploader ?: channel ?: uploaderId.toString(),
            videoUrl = webpageUrl ?: originalUrl.toString(),
            thumbnailUrl = resolveBestThumbnailUrl(),
            videoPath = videoPath,
            extractor = extractorKey,
            durationSeconds = (duration ?: 0.0).roundToInt().coerceAtLeast(0),
            fileSizeBytes = videoPath.getFileSize(),
            qualityTag = qualityTag,
            hasSubtitles = preferences.downloadSubtitle || hasSidecarSubtitles,
        )
    }

    private fun insertSplitChapterIntoHistory(
        videoInfo: VideoInfo,
        filePaths: List<String>,
        preferences: DownloadPreferences,
    ) =
        filePaths.onEach {
            DatabaseUtil.insertInfo(
                videoInfo
                    .toDownloadedVideoInfo(videoPath = it, preferences = preferences)
                    .copy(videoTitle = it.getFileName())
            )
        }

    @CheckResult
    fun downloadVideo(
        videoInfo: VideoInfo? = null,
        playlistUrl: String = "",
        playlistItem: Int = 0,
        taskId: String,
        downloadPreferences: DownloadPreferences,
        progressCallback: ((Float, Long, String) -> Unit)?,
    ): Result<List<String>> {
        if (videoInfo == null)
            return Result.failure(Throwable(context.getString(R.string.fetch_info_error_msg)))

        with(downloadPreferences) {
            val url =
                playlistUrl.ifEmpty {
                    videoInfo.originalUrl
                        ?: videoInfo.webpageUrl
                        ?: return Result.failure(
                            Throwable(context.getString(R.string.fetch_info_error_msg))
                        )
                }
            val request = YoutubeDLRequest(url)
            val pathBuilder = StringBuilder()
            val outputBuilder = StringBuilder()

            val downloadStartedAt = System.currentTimeMillis()
            val isAudioPath = extractAudio || (videoInfo.vcodec == "none")

            request
                .apply {
                    addOption("--no-mtime")
                    addOption("--trim-filenames", 150)
                    if (cookies || (cookieHeader.isBlank() && context.getCookiesFile().exists())) {
                        enableCookies(userAgentString)
                    }
                    applyHttpHeaders(downloadPreferences)
                    buildYouTubeExtractorArgs(
                        url = url,
                        skipTranslatedSubs =
                            downloadSubtitle && autoSubtitle && !autoTranslatedSubtitles,
                        forInfoFetch = false,
                    )?.let { addOption("--extractor-args", it) }
                    applyJsRuntimeAndEjs(url)
                    if (restrictFilenames) {
                        addOption("--restrict-filenames")
                    }
                    if (proxy) {
                        enableProxy(proxyUrl)
                    }
                    if (forceIpv4) {
                        addOption("-4")
                    }
                    if (debug) {
                        addOption("-v")
                    }
                    if (useDownloadArchive) {
                        val archiveFile = context.getArchiveFile()
                        val archiveFileContent = archiveFile.readText()
                        if (archiveFileContent.contains("${videoInfo.extractor} ${videoInfo.id}")) {
                            return Result.failure(
                                YoutubeDLException(
                                    context.getString(R.string.download_archive_error)
                                )
                            )
                        } else {
                            useDownloadArchive()
                        }
                    }

                    addOption("--socket-timeout", "15")
                    addOption("--retries", "3")
                    addOption("--fragment-retries", "5")
                    if (rateLimit && maxDownloadRate.isNumberInRange(1, 1000000)) {
                        addOption("-r", "${maxDownloadRate}K")
                    }

                    if (playlistItem != 0 && downloadPlaylist) {
                        addOption("--playlist-items", playlistItem)
                        if (subdirectoryPlaylistTitle && !videoInfo.playlist.isNullOrEmpty()) {
                            outputBuilder.append(PLAYLIST_TITLE_SUBDIRECTORY_PREFIX)
                        }
                    } else {
                        addOption("--no-playlist")
                    }

                    val hlsOrTwitch = isHlsOrTwitchDownload(url, videoInfo)
                    if (hlsOrTwitch) {
                        addOption("--downloader", "m3u8:native")
                        addOption("--hls-prefer-native")
                        addOption("--concurrent-fragments", maxOf(concurrentFragments, 12))
                    } else if (aria2c) {
                        enableAria2c()
                    } else if (concurrentFragments > 1) {
                        addOption("--concurrent-fragments", maxOf(concurrentFragments, 8))
                    }

                    if (isAudioPath) {
                        if (privateDirectory) pathBuilder.append(App.privateDownloadDir)
                        else pathBuilder.append(audioDownloadDir)
                        addOptionsForAudioDownloads(
                            id = videoInfo.id,
                            preferences = downloadPreferences,
                            playlistUrl = playlistUrl,
                        )
                    } else {
                        if (privateDirectory) pathBuilder.append(App.privateDownloadDir)
                        else pathBuilder.append(videoDownloadDir)
                        addOptionsForVideoDownloads(downloadPreferences)
                    }
                    if (sponsorBlock) {
                        addOption("--sponsorblock-remove", sponsorBlockCategory)
                    }

                    if (createThumbnail) {
                        addOption("--write-thumbnail")
                        addOption("--convert-thumbnails", "png")
                    }
                    if (subdirectoryExtractor) {
                        pathBuilder.append("/${videoInfo.extractorKey}")
                    }

                    if (sdcard) {
                        addOption("-P", context.getSdcardTempDir(videoInfo.id).absolutePath)
                    } else {
                        addOption("-P", pathBuilder.toString())
                    }

                    videoClips.forEach {
                        addOption(
                            "--download-sections",
                            "*%d-%d".format(locale = Locale.US, it.start, it.end),
                        )
                    }
                    val effectiveReplacementTitle =
                        when {
                            newTitle.isNotEmpty() -> newTitle
                            videoInfo.title.isBlank() ||
                                videoInfo.title.contains("://") ||
                                (videoInfo.id.isNotBlank() &&
                                    videoInfo.title.equals(videoInfo.id, ignoreCase = true)) ->
                                sanitizeDownloadTitle(
                                    rawTitle = videoInfo.title,
                                    extractor = videoInfo.extractorKey,
                                    id = videoInfo.id,
                                )
                            else -> ""
                        }
                    if (effectiveReplacementTitle.isNotEmpty()) {
                        val safeMetaReplacement = effectiveReplacementTitle.replace("\\", "\\\\")
                        addCommands(listOf("--replace-in-metadata", "title", ".+", safeMetaReplacement))
                    }
                    if (Build.VERSION.SDK_INT > 23 && !sdcard)
                        addOption("-P", "temp:" + getExternalTempDir())

                    if (splitByChapter) {
                        addOption("-o", OUTPUT_TEMPLATE_CHAPTERS)
                        addOption("--split-chapters")
                    }

                    val output =
                        when {
                            splitByChapter -> OUTPUT_TEMPLATE_SPLIT
                            strictTrackNaming && newTitle.isNotBlank() && videoClips.isEmpty() -> {
                                val safeStem = sanitizeStrictTrackFilename(newTitle)
                                "${safeStem.replace("%", "%%")}$EXTENSION"
                            }
                            videoClips.isEmpty() -> outputTemplate
                            else -> OUTPUT_TEMPLATE_CLIPS
                        }

                    addOption("-o", outputBuilder.append(output).toString())

                    for (s in request.buildCommand()) Log.d(TAG, s)
                }
                .runCatching {
                    var lastKnownPercent = -1f
                    YoutubeDL.getInstance()
                        .execute(
                            request = this,
                            processId = taskId,
                            callback = { progress, etaInSeconds, line ->
                                val computedPercent =
                                    parseDownloadProgressPercent(
                                        rawProgress = progress,
                                        line = line,
                                        durationSeconds = videoInfo.duration,
                                        lastKnownPercent = lastKnownPercent,
                                    )
                                if (computedPercent >= 0f) {
                                    lastKnownPercent = computedPercent
                                }
                                val sanitizedLine =
                                    if (
                                        line.startsWith("WARNING:", ignoreCase = true) ||
                                            line.startsWith("ERROR:", ignoreCase = true) ||
                                            BrokenSiteReportUtil.isPartialYouTubeFormatWarning(line)
                                    ) {
                                        ""
                                    } else {
                                        line
                                    }
                                progressCallback?.invoke(computedPercent, etaInSeconds, sanitizedLine)
                            },
                        )
                }
                .onFailure { th ->
                    if (
                        sponsorBlock &&
                            th.message?.contains("Unable to communicate with SponsorBlock API") ==
                                true
                    ) {
                        th.printStackTrace()
                        return onFinishDownloading(
                            preferences = this,
                            videoInfo = videoInfo,
                            downloadPath = pathBuilder.toString(),
                            sdcardUri = sdcardUri,
                            downloadStartedAt = downloadStartedAt,
                        )
                    }

                    val isYouTube = FastMediaExtractor.isLikelyYouTubeUrl(url)
                    val thMsg = th.message.orEmpty()
                    val isFormatOrImageIssue =
                        thMsg.contains("Only images are available for download", ignoreCase = true) ||
                            thMsg.contains("Requested format is not available", ignoreCase = true) ||
                            thMsg.contains("format is not available", ignoreCase = true)

                    if (isYouTube && isFormatOrImageIssue) {
                        Log.w(TAG, "Retrying YouTube download with resilient mobile client and fallback format...")
                        val isMusic = url.contains("music.youtube.com", ignoreCase = true)
                        val retryReq =
                            YoutubeDLRequest(url).apply {
                                addOption("--no-mtime")
                                addOption("--trim-filenames", 150)
                                addOption("--no-playlist")
                                val fallbackClient = if (isMusic) "android_music,android" else "android,ios"
                                buildYouTubeExtractorArgs(
                                    url = url,
                                    skipTranslatedSubs = downloadSubtitle && autoSubtitle && !autoTranslatedSubtitles,
                                    forInfoFetch = false,
                                    playerClientOverride = fallbackClient,
                                )?.let { addOption("--extractor-args", it) }
                                if (cookies || (cookieHeader.isBlank() && context.getCookiesFile().exists())) {
                                    enableCookies(userAgentString)
                                }
                                applyHttpHeaders(this@with)
                                if (proxy) enableProxy(proxyUrl)
                                if (forceIpv4) addOption("-4")
                                addOption("--socket-timeout", "15")
                                addOption("--retries", "3")
                                addOption("--fragment-retries", "5")
                                if (isAudioPath) {
                                    addOption("-x")
                                    addOption("-f", "ba/b/bestaudio/worst[ext=m4a]/best")
                                } else {
                                    addOption("-f", "b/best/worst[ext=mp4]/best")
                                }
                                if (sdcard) {
                                    addOption("-P", context.getSdcardTempDir(videoInfo.id).absolutePath)
                                } else {
                                    addOption("-P", pathBuilder.toString())
                                }
                                addOption("-o", outputBuilder.toString())
                            }
                        val retryResult =
                            runCatching {
                                var retryLastPercent = -1f
                                YoutubeDL.getInstance().execute(
                                    request = retryReq,
                                    processId = "${taskId}_retry",
                                    callback = { progress, etaInSeconds, line ->
                                        val computedPercent =
                                            parseDownloadProgressPercent(
                                                rawProgress = progress,
                                                line = line,
                                                durationSeconds = videoInfo.duration,
                                                lastKnownPercent = retryLastPercent,
                                            )
                                        if (computedPercent >= 0f) retryLastPercent = computedPercent
                                        val sanitized =
                                            if (
                                                line.startsWith("WARNING:", ignoreCase = true) ||
                                                    line.startsWith("ERROR:", ignoreCase = true)
                                            ) {
                                                ""
                                            } else {
                                                line
                                            }
                                        progressCallback?.invoke(computedPercent, etaInSeconds, sanitized)
                                    },
                                )
                            }
                        if (retryResult.isSuccess) {
                            if (strictTrackNaming && newTitle.isNotBlank() && downloadSubtitle) {
                                val targetDir =
                                    if (sdcard) context.getSdcardTempDir(videoInfo.id)
                                    else File(pathBuilder.toString())
                                ensureStrictTrackSubtitles(
                                    watchUrl = url,
                                    downloadDir = targetDir,
                                    safeStem = sanitizeStrictTrackFilename(newTitle),
                                    requestedLanguages = subtitleLanguage,
                                    convertSubtitleMode = convertSubtitle,
                                    cookieHeader = cookieHeader,
                                    startedAtMs = downloadStartedAt,
                                )
                            }
                            return onFinishDownloading(
                                preferences = this,
                                videoInfo = videoInfo,
                                downloadPath = pathBuilder.toString(),
                                sdcardUri = sdcardUri,
                                downloadStartedAt = downloadStartedAt,
                            )
                        }
                    }

                    return Result.failure(th)
                }
            if (strictTrackNaming && newTitle.isNotBlank() && downloadSubtitle) {
                val targetDir =
                    if (sdcard) context.getSdcardTempDir(videoInfo.id)
                    else File(pathBuilder.toString())
                ensureStrictTrackSubtitles(
                    watchUrl = url,
                    downloadDir = targetDir,
                    safeStem = sanitizeStrictTrackFilename(newTitle),
                    requestedLanguages = subtitleLanguage,
                    convertSubtitleMode = convertSubtitle,
                    cookieHeader = cookieHeader,
                    startedAtMs = downloadStartedAt,
                )
            }
            return onFinishDownloading(
                preferences = this,
                videoInfo = videoInfo,
                downloadPath = pathBuilder.toString(),
                sdcardUri = sdcardUri,
                downloadStartedAt = downloadStartedAt,
            )
        }
    }

    internal fun sanitizeStrictTrackFilename(rawTitle: String): String {
        val cleaned =
            rawTitle
                .trim()
                .replace(Regex("""[/\\:*?"<>|\n\r\t]"""), "_")
                .replace(Regex("""_+"""), "_")
                .trim('_', ' ', '.')
                .take(120)
                .trim('_', ' ', '.')
        return cleaned.ifBlank { "Track_${System.currentTimeMillis()}" }
    }

    private fun ensureStrictTrackSubtitles(
        watchUrl: String,
        downloadDir: File,
        safeStem: String,
        requestedLanguages: String,
        convertSubtitleMode: Int,
        cookieHeader: String,
        startedAtMs: Long,
    ) {
        if (!downloadDir.exists()) downloadDir.mkdirs()
        val subRegex = Regex(SUBTITLE_REGEX, RegexOption.IGNORE_CASE)
        val existingSubs =
            downloadDir
                .listFiles()
                ?.filter { file ->
                    file.isFile &&
                        file.name.startsWith("$safeStem.") &&
                        subRegex.containsMatchIn(file.name) &&
                        (startedAtMs <= 0L || file.lastModified() >= startedAtMs - 10_000L)
                }
                .orEmpty()

        val preferredExt =
            when (convertSubtitleMode) {
                CONVERT_ASS -> "ass"
                CONVERT_VTT -> "vtt"
                CONVERT_LRC -> "lrc"
                else -> "srt"
            }

        val finalSubFiles =
            if (existingSubs.isEmpty()) {
                val langList =
                    requestedLanguages
                        .split(',')
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                val effectiveCookie = FastMediaExtractor.resolveCookiesForUrl(watchUrl, cookieHeader)
                YouTubeMusicSyncHelper.downloadSubtitleFallback(
                    watchUrl = watchUrl,
                    targetStemFile = File(downloadDir, safeStem),
                    requestedCodes = langList,
                    preferredExt = preferredExt,
                    cookieHeader = effectiveCookie,
                )
            } else if (existingSubs.size == 1) {
                val single = existingSubs.first()
                val ext = single.extension.lowercase(Locale.US).ifBlank { preferredExt }
                val exactFile = File(downloadDir, "$safeStem.$ext")
                if (single.absolutePath != exactFile.absolutePath && !exactFile.exists()) {
                    if (single.renameTo(exactFile)) listOf(exactFile) else listOf(single)
                } else {
                    listOf(single)
                }
            } else {
                existingSubs
            }

        if (finalSubFiles.isNotEmpty()) {
            MediaScannerConnection.scanFile(
                context,
                finalSubFiles.map { it.absolutePath }.toTypedArray(),
                null,
                null,
            )
        }
    }

    private fun onFinishDownloading(
        preferences: DownloadPreferences,
        videoInfo: VideoInfo,
        downloadPath: String,
        sdcardUri: String,
        downloadStartedAt: Long = 0L,
    ): Result<List<String>> =
        preferences.run {
            val fileName =
                preferences.newTitle.ifEmpty {
                    videoInfo.filename
                        ?: videoInfo.requestedDownloads?.firstOrNull()?.filename
                        ?: sanitizeDownloadTitle(videoInfo.title, videoInfo.extractorKey, videoInfo.id)
                }

            Log.d(TAG, "onFinishDownloading: $fileName")
            if (sdcard) {
                moveFilesToSdcard(
                        sdcardUri = sdcardUri,
                        tempPath = context.getSdcardTempDir(videoInfo.id),
                    )
                    .onSuccess {
                        if (privateMode) {
                            return Result.success(emptyList())
                        } else if (splitByChapter) {
                            insertSplitChapterIntoHistory(videoInfo, it, this)
                        } else {
                            insertInfoIntoDownloadHistory(videoInfo, it, this)
                        }
                    }
            } else {
                FileUtil.scanFileToMediaLibraryPostDownload(
                        title = fileName,
                        downloadDir = downloadPath,
                        videoId = videoInfo.id,
                        minModifiedMs = downloadStartedAt,
                    )
                    .run {
                        if (privateMode) Result.success(emptyList())
                        else
                            Result.success(
                                if (splitByChapter) {
                                    insertSplitChapterIntoHistory(videoInfo, this, preferences)
                                } else {
                                    insertInfoIntoDownloadHistory(videoInfo, this, preferences)
                                }
                            )
                    }
            }
        }

    @CheckResult
    fun executeCustomCommandTask(
        urlString: String,
        taskId: String,
        template: CommandTemplate,
        preferences: DownloadPreferences,
        progressCallback: ((Float, Long, String) -> Unit),
    ): Result<YoutubeDLResponse> {
        val urlList = urlString.split(Regex("[\n ]")).filter { it.isNotBlank() }

        val request =
            with(preferences) {
                YoutubeDLRequest(urlList).apply {
                    commandDirectory.takeIf { it.isNotEmpty() }?.let { addOption("-P", it) }
                    addOption("--newline")
                    if (aria2c) {
                        enableAria2c()
                    }
                    if (useDownloadArchive) {
                        useDownloadArchive()
                    }
                    if (restrictFilenames) {
                        addOption("--restrict-filenames")
                    }
                    addOption(
                        "--config-locations",
                        FileUtil.writeContentToFile(template.template, context.getConfigFile())
                            .absolutePath,
                    )
                    if (cookies) {
                        enableCookies(userAgentString)
                    }
                    applyJsRuntimeAndEjs(urlList.firstOrNull().orEmpty())
                }
            }

        return runCatching {
            YoutubeDL.getInstance()
                .execute(request = request, processId = taskId, callback = progressCallback)
        }
    }

    suspend fun executeCommandInBackground(
        url: String,
        template: CommandTemplate = PreferenceUtil.getTemplate(),
        downloadPreferences: DownloadPreferences = DownloadPreferences.createFromPreferences(),
    ) {
        downloadPreferences.run {
            val taskId = Downloader.makeKey(url = url, templateName = template.name)
            val notificationId = taskId.toNotificationId()
            val urlList = url.split(Regex("[\n ]")).filter { it.isNotBlank() }

            ToastUtil.makeToastSuspend(context.getString(R.string.start_execute))
            val request =
                YoutubeDLRequest(urlList).apply {
                    commandDirectory.takeIf { it.isNotEmpty() }?.let { addOption("-P", it) }
                    addOption("--newline")
                    if (aria2c) {
                        enableAria2c()
                    }
                    if (useDownloadArchive) {
                        useDownloadArchive()
                    }
                    if (restrictFilenames) {
                        addOption("--restrict-filenames")
                    }
                    addOption(
                        "--config-locations",
                        FileUtil.writeContentToFile(template.template, context.getConfigFile())
                            .absolutePath,
                    )
                    if (cookies) {
                        enableCookies(userAgentString)
                    }
                    applyJsRuntimeAndEjs(url)
                }

            onProcessStarted()
            withContext(Dispatchers.Main) { onTaskStarted(template, url) }
            runCatching {
                    val response =
                        YoutubeDL.getInstance().execute(request = request, processId = taskId) {
                            progress,
                            _,
                            text ->
                            NotificationUtil.makeNotificationForCustomCommand(
                                notificationId = notificationId,
                                taskId = taskId,
                                progress = progress.toInt(),
                                templateName = template.name,
                                taskUrl = url,
                                text = text,
                            )
                            Downloader.updateTaskOutput(
                                template = template,
                                url = url,
                                line = text,
                                progress = progress,
                            )
                        }
                    onTaskEnded(template, url, response.out + "\n" + response.err)
                }
                .onFailure {
                    it.printStackTrace()
                    if (it is YoutubeDL.CanceledException) return@onFailure
                    it.message.run {
                        if (isNullOrEmpty()) onTaskEnded(template, url)
                        else onTaskError(this, template, url)
                    }
                }
            onProcessEnded()
        }
    }

    private fun checkIfAv1HardwareAccelerated(): Boolean {
        if (PreferenceUtil.containsKey(AV1_HARDWARE_ACCELERATED)) {
            return AV1_HARDWARE_ACCELERATED.getBoolean()
        } else {
            val res =
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                    false
                } else {
                    MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { info ->
                        info.supportedTypes.any { it.equals("video/av01", ignoreCase = true) } &&
                            info.isHardwareAccelerated
                    }
                }
            AV1_HARDWARE_ACCELERATED.updateBoolean(res)
            return res
        }
    }

    suspend fun downloadDirectMedia(
        spec: Task.TypeInfo.DirectMedia,
        sourceUrl: String,
        downloadPreferences: DownloadPreferences,
        progressCallback: ((Float, Long, String) -> Unit)?,
    ): Result<List<String>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val sanitizedTitle = sanitizeDirectFileName(spec.title)
                val isHlsSource =
                    spec.mediaUrl.contains(".m3u8", ignoreCase = true) ||
                        spec.fileExtension.equals("m3u8", ignoreCase = true)
                val initialExt =
                    spec.fileExtension.ifBlank { if (spec.isImageOrGif) "jpg" else "mp3" }
                        .lowercase(Locale.US)
                        .let {
                            when {
                                it == "jpeg" -> "jpg"
                                it == "m3u8" -> "mp4"
                                else -> it
                            }
                        }
                val needsGifConversion = spec.convertMp4ToGif && initialExt == "mp4"

                val stagingRaw = File.createTempFile("bt_raw_", ".$initialExt", context.cacheDir)
                var stagingFinal: File? = null
                try {
                    val userAgent =
                        spec.userAgent.ifBlank {
                            downloadPreferences.userAgentString.ifBlank {
                                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/132.0.0.0 Safari/537.36"
                            }
                        }
                    val referer = spec.refererUrl.ifBlank { downloadPreferences.refererUrl }
                    val cookie = spec.cookieHeader.ifBlank { downloadPreferences.cookieHeader }

                    progressCallback?.invoke(5f, 0L, "")
                    val isLikelyMp3Source =
                        !isHlsSource &&
                            !spec.isImageOrGif &&
                            initialExt == "mp3"
                    val detectedExt =
                        if (isHlsSource) {
                            val hlsOk =
                                downloadHlsWithFfmpeg(
                                    hlsUrl = spec.mediaUrl,
                                    outputFile = stagingRaw,
                                    outputExt = initialExt,
                                    userAgent = userAgent,
                                    referer = referer,
                                    cookie = cookie,
                                    durationSeconds = spec.durationSeconds.toDouble(),
                                    progressCallback = progressCallback,
                                )
                            check(hlsOk && stagingRaw.exists() && stagingRaw.length() > 0L) {
                                "Native HLS stream capture failed"
                            }
                            initialExt
                        } else {
                            downloadToTempFileWithRetry(
                                mediaUrl = spec.mediaUrl,
                                destFile = stagingRaw,
                                userAgent = userAgent,
                                referer = referer,
                                cookie = cookie,
                                isImageOrGif = spec.isImageOrGif,
                                progressMultiplier = if (needsGifConversion || isLikelyMp3Source) 80.0 else 92.0,
                                progressCallback = progressCallback,
                            )
                        }

                    val needsMp3Transcode =
                        isLikelyMp3Source &&
                            ((detectedExt != null && detectedExt != "mp3") ||
                                (detectedExt == null && !spec.mediaUrl.contains(".mp3", ignoreCase = true)))

                    val resolvedExt: String
                    val readyFile: File =
                        if (needsGifConversion) {
                            val gifTemp = File.createTempFile("bt_gif_", ".gif", context.cacheDir)
                            val converted = convertMp4ToGifWithFfmpeg(stagingRaw, gifTemp)
                            if (converted && gifTemp.exists() && gifTemp.length() > 0L) {
                                stagingFinal = gifTemp
                                resolvedExt = "gif"
                                gifTemp
                            } else {
                                gifTemp.delete()
                                resolvedExt = "mp4"
                                stagingRaw
                            }
                        } else if (needsMp3Transcode) {
                            progressCallback?.invoke(88f, 0L, "")
                            val mp3Temp = File.createTempFile("bt_mp3_", ".mp3", context.cacheDir)
                            val converted = convertAudioToMp3WithFfmpeg(stagingRaw, mp3Temp)
                            if (converted && mp3Temp.exists() && mp3Temp.length() > 0L) {
                                stagingFinal = mp3Temp
                                resolvedExt = "mp3"
                                mp3Temp
                            } else {
                                mp3Temp.delete()
                                resolvedExt = detectedExt ?: "m4a"
                                stagingRaw
                            }
                        } else {
                            resolvedExt = detectedExt ?: initialExt
                            stagingRaw
                        }

                    check(readyFile.exists() && readyFile.length() > 0L) {
                        "Downloaded media file is empty"
                    }
                    val fileSizeBytes = readyFile.length()

                    val isActualImage =
                        spec.isImageOrGif ||
                            resolvedExt in setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "avif")
                    val finalPath =
                        persistDirectMediaFile(
                            sourceTempFile = readyFile,
                            sanitizedTitle = sanitizedTitle,
                            ext = resolvedExt,
                            isImageOrGif = isActualImage,
                            mediaUrl = spec.mediaUrl,
                            preferences = downloadPreferences,
                        )

                    progressCallback?.invoke(99f, 0L, "")

                    if (!downloadPreferences.privateMode) {
                        val tag = resolvedExt.uppercase(Locale.US)
                        val cleanTitle =
                            FastMediaExtractor.decodeHtmlEntities(spec.title).ifBlank { sanitizedTitle }
                        val cleanAuthor =
                            FastMediaExtractor.decodeHtmlEntities(spec.author)
                                .ifBlank { spec.extractorKey.ifBlank { "Web" } }
                        DatabaseUtil.insertInfo(
                            DownloadedVideoInfo(
                                id = 0,
                                videoTitle = cleanTitle,
                                videoAuthor = cleanAuthor,
                                videoUrl = sourceUrl,
                                thumbnailUrl =
                                    if (isActualImage) {
                                        finalPath
                                    } else {
                                        spec.thumbnailUrl.takeIf { it.isNotBlank() }.orEmpty()
                                    },
                                videoPath = finalPath,
                                extractor = spec.extractorKey.ifBlank { "Direct" },
                                durationSeconds = spec.durationSeconds,
                                fileSizeBytes = fileSizeBytes,
                                qualityTag = tag,
                                hasSubtitles = false,
                            )
                        )
                    }

                    listOf(finalPath)
                } finally {
                    stagingRaw.delete()
                    stagingFinal?.delete()
                }
            }
        }

    suspend fun downloadAdaptiveDirectMedia(
        spec: FastMediaExtractor.AdaptiveDirectMediaSpec,
        sourceUrl: String,
        downloadPreferences: DownloadPreferences,
        progressCallback: ((Float, Long, String) -> Unit)?,
    ): Result<List<String>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val sanitizedTitle = sanitizeDirectFileName(spec.title)
                val videoTemp = File.createTempFile("bt_vid_", ".${spec.videoExt}", context.cacheDir)
                val audioTemp = File.createTempFile("bt_aud_", ".${spec.audioExt}", context.cacheDir)
                val mergedTemp = File.createTempFile("bt_mux_", ".${spec.outputExt}", context.cacheDir)
                try {
                    val defaultUa =
                        downloadPreferences.userAgentString.ifBlank {
                            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
                        }
                    val videoUa = spec.videoUserAgent.ifBlank { defaultUa }
                    val audioUa = spec.audioUserAgent.ifBlank { defaultUa }
                    val referer = spec.refererUrl.ifBlank { downloadPreferences.refererUrl }
                    val cookie = spec.cookieHeader.ifBlank { downloadPreferences.cookieHeader }

                    progressCallback?.invoke(2f, 0L, "")
                    val videoPct = AtomicLong(0L)
                    val audioPct = AtomicLong(0L)
                    val combinedSpeed = AtomicLong(0L)

                    fun emitCombined() {
                        val v = videoPct.get().toFloat()
                        val a = audioPct.get().toFloat()
                        val weighted = ((v * 0.78f + a * 0.22f) * 0.92f).coerceIn(2f, 92f)
                        val speedTxt = ParallelRangeDownloader.formatSpeedText(combinedSpeed.get())
                        progressCallback?.invoke(weighted, 0L, speedTxt)
                    }

                    coroutineScope {
                        val videoDeferred =
                            async(Dispatchers.IO) {
                                downloadToTempFileWithRetry(
                                    mediaUrl = spec.videoUrl,
                                    destFile = videoTemp,
                                    userAgent = videoUa,
                                    referer = referer,
                                    cookie = cookie,
                                    isImageOrGif = false,
                                    progressMultiplier = 100.0,
                                    progressCallback = { pct, _, speedText ->
                                        videoPct.set(pct.toLong())
                                        if (speedText.isNotBlank()) {
                                            progressCallback?.invoke(
                                                ((pct * 0.78f + audioPct.get() * 0.22f) * 0.92f).coerceIn(2f, 92f),
                                                0L,
                                                speedText,
                                            )
                                        } else {
                                            emitCombined()
                                        }
                                    },
                                )
                            }
                        val audioDeferred =
                            async(Dispatchers.IO) {
                                downloadToTempFileWithRetry(
                                    mediaUrl = spec.audioUrl,
                                    destFile = audioTemp,
                                    userAgent = audioUa,
                                    referer = referer,
                                    cookie = cookie,
                                    isImageOrGif = false,
                                    progressMultiplier = 100.0,
                                    progressCallback = { pct, _, _ ->
                                        audioPct.set(pct.toLong())
                                    },
                                )
                            }
                        videoDeferred.await()
                        audioDeferred.await()
                    }

                    check(videoTemp.exists() && videoTemp.length() > 0L) {
                        "Adaptive video stream was empty"
                    }
                    check(audioTemp.exists() && audioTemp.length() > 0L) {
                        "Adaptive audio stream was empty"
                    }

                    progressCallback?.invoke(94f, 0L, "")
                    val muxed =
                        muxAdaptiveStreamsWithFfmpeg(
                            videoFile = videoTemp,
                            audioFile = audioTemp,
                            outputFile = mergedTemp,
                            outputExt = spec.outputExt,
                        )
                    check(muxed && mergedTemp.exists() && mergedTemp.length() > 0L) {
                        "Fast FFmpeg mux failed for ${spec.outputExt}"
                    }

                    val finalSize = mergedTemp.length()
                    val finalPath =
                        persistDirectMediaFile(
                            sourceTempFile = mergedTemp,
                            sanitizedTitle = sanitizedTitle,
                            ext = spec.outputExt,
                            isImageOrGif = false,
                            mediaUrl = spec.videoUrl,
                            preferences = downloadPreferences,
                        )
                    progressCallback?.invoke(99f, 0L, "")

                    if (!downloadPreferences.privateMode) {
                        val cleanTitle =
                            FastMediaExtractor.decodeHtmlEntities(spec.title).ifBlank { sanitizedTitle }
                        val cleanAuthor =
                            FastMediaExtractor.decodeHtmlEntities(spec.author)
                                .ifBlank { spec.extractorKey.ifBlank { "Web" } }
                        DatabaseUtil.insertInfo(
                            DownloadedVideoInfo(
                                id = 0,
                                videoTitle = cleanTitle,
                                videoAuthor = cleanAuthor,
                                videoUrl = sourceUrl,
                                thumbnailUrl = spec.thumbnailUrl,
                                videoPath = finalPath,
                                extractor = spec.extractorKey.ifBlank { "Direct" },
                                durationSeconds = spec.durationSeconds,
                                fileSizeBytes = finalSize,
                                qualityTag = spec.qualityTag.ifBlank { spec.outputExt.uppercase(Locale.US) },
                                hasSubtitles = false,
                            )
                        )
                    }
                    listOf(finalPath)
                } finally {
                    videoTemp.delete()
                    audioTemp.delete()
                    mergedTemp.delete()
                }
            }
        }

    private suspend fun downloadToTempFileWithRetry(
        mediaUrl: String,
        destFile: File,
        userAgent: String,
        referer: String,
        cookie: String,
        isImageOrGif: Boolean,
        progressMultiplier: Double,
        progressCallback: ((Float, Long, String) -> Unit)?,
    ): String? {
        val mediaHost = runCatching { Uri.parse(mediaUrl).host.orEmpty() }.getOrDefault("")
        val refererHost = runCatching { Uri.parse(referer).host.orEmpty() }.getOrDefault("")
        val sameOriginForCookie =
            cookie.isNotBlank() &&
                (refererHost.isNotBlank() && hostsShareRoot(mediaHost, refererHost))

        val attempts =
            buildList {
                add(
                    Triple(
                        referer,
                        if (sameOriginForCookie) cookie else "",
                        userAgent,
                    )
                )
                if (cookie.isNotBlank()) {
                    add(Triple(referer, "", userAgent))
                }
                if (referer.isNotBlank()) {
                    add(Triple("", "", userAgent))
                }
            }.distinct()

        val acceptHeader =
            if (isImageOrGif) "image/avif,image/webp,image/apng,image/*,*/*;q=0.8" else "*/*"

        var lastError: Throwable = IllegalStateException("Download failed")
        for ((attemptReferer, attemptCookie, attemptUa) in attempts) {
            try {
                val result =
                    ParallelRangeDownloader.downloadToFile(
                        url = mediaUrl,
                        destFile = destFile,
                        userAgent = attemptUa,
                        referer = attemptReferer,
                        cookie = attemptCookie,
                        accept = acceptHeader,
                        onProgress = { downloaded, totalBytes, speedBytesPerSec ->
                            val pct =
                                if (totalBytes > 0L) {
                                    ((downloaded.toDouble() / totalBytes.toDouble()) * progressMultiplier)
                                        .toFloat()
                                        .coerceIn(5f, 95f)
                                } else {
                                    50f
                                }
                            val speedText = ParallelRangeDownloader.formatSpeedText(speedBytesPerSec)
                            progressCallback?.invoke(pct, 0L, speedText)
                        },
                    )
                return extensionFromMimeType(result.contentType)
            } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                lastError = e
                val retryable =
                    (e is HttpStatusException && e.statusCode in 400..404) ||
                        e.message == "Remote server returned web page instead of media"
                if (!retryable) {
                    throw lastError
                }
            }
        }
        throw lastError
    }

    private fun hostsShareRoot(a: String, b: String): Boolean {
        if (a.isBlank() || b.isBlank()) return false
        if (a.equals(b, ignoreCase = true)) return true
        val rootA = a.split('.').takeLast(2).joinToString(".")
        val rootB = b.split('.').takeLast(2).joinToString(".")
        return rootA.equals(rootB, ignoreCase = true)
    }

    private fun extensionFromMimeType(mime: String): String? =
        when (mime) {
            "image/jpeg", "image/jpg" -> "jpg"
            "image/png" -> "png"
            "image/webp" -> "webp"
            "image/gif" -> "gif"
            "image/avif" -> "avif"
            "image/heic" -> "heic"
            "video/mp4" -> "mp4"
            "video/webm" -> "webm"
            "audio/mpeg", "audio/mp3" -> "mp3"
            "audio/mp4", "audio/m4a", "audio/aac" -> "m4a"
            else -> null
        }

    private fun persistDirectMediaFile(
        sourceTempFile: File,
        sanitizedTitle: String,
        ext: String,
        isImageOrGif: Boolean,
        mediaUrl: String,
        preferences: DownloadPreferences,
    ): String {
        val isAudio = !isImageOrGif && ext in setOf("mp3", "m4a", "opus", "aac", "flac", "wav", "ogg")
        val mimeType =
            when (ext.lowercase(Locale.US)) {
                "jpg", "jpeg" -> "image/jpeg"
                "png" -> "image/png"
                "webp" -> "image/webp"
                "gif" -> "image/gif"
                "heic" -> "image/heic"
                "avif" -> "image/avif"
                "mp4" -> "video/mp4"
                "webm" -> if (isAudio) "audio/webm" else "video/webm"
                "mp3" -> "audio/mpeg"
                "m4a" -> "audio/mp4"
                else ->
                    MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
                        ?: when {
                            isImageOrGif -> "image/jpeg"
                            isAudio -> "audio/mpeg"
                            else -> "video/mp4"
                        }
            }

        if (preferences.sdcard && preferences.sdcardUri.isNotBlank()) {
            val tempHolder = context.getSdcardTempDir(mediaUrl.hashCode().toUInt().toString(16))
            tempHolder.mkdirs()
            val staged = uniqueDirectFile(tempHolder, sanitizedTitle, ext)
            sourceTempFile.copyTo(staged, overwrite = true)
            val moved =
                moveFilesToSdcard(tempPath = tempHolder, sdcardUri = preferences.sdcardUri)
                    .getOrNull()
                    ?.firstOrNull()
            if (moved != null) return moved
        }

        if (preferences.privateDirectory) {
            val privatePublic = File(App.privateDownloadDir)
            val privateDir =
                if ((privatePublic.exists() || privatePublic.mkdirs()) && canWriteFileInDir(privatePublic)) {
                    privatePublic
                } else {
                    File(context.filesDir, "private_downloads").apply {
                        mkdirs()
                        File(this, ".nomedia").run { if (!exists()) runCatching { createNewFile() } }
                    }
                }
            val dest = uniqueDirectFile(privateDir, sanitizedTitle, ext)
            sourceTempFile.copyTo(dest, overwrite = true)
            return dest.absolutePath
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val savedViaMediaStore =
                saveTempFileToMediaStore(
                    sourceTempFile = sourceTempFile,
                    displayName = "$sanitizedTitle.$ext",
                    mimeType = mimeType,
                    isImageOrGif = isImageOrGif,
                    isAudio = isAudio,
                )
            if (savedViaMediaStore != null) {
                return savedViaMediaStore
            }
        }

        val targetDir = resolveWritableDirectMediaDirectory(isImageOrGif, isAudio)
        val finalDest = uniqueDirectFile(targetDir, sanitizedTitle, ext)
        sourceTempFile.copyTo(finalDest, overwrite = true)
        MediaScannerConnection.scanFile(
            context,
            arrayOf(finalDest.absolutePath),
            arrayOf(mimeType),
            null,
        )
        return finalDest.absolutePath
    }

    private fun saveTempFileToMediaStore(
        sourceTempFile: File,
        displayName: String,
        mimeType: String,
        isImageOrGif: Boolean,
        isAudio: Boolean,
    ): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val (collection, relativePath) =
            when {
                isImageOrGif ->
                    MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to
                        "${Environment.DIRECTORY_PICTURES}/BetterTube"
                isAudio ->
                    MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to
                        "${Environment.DIRECTORY_MUSIC}/BetterTube"
                else ->
                    MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to
                        "${Environment.DIRECTORY_MOVIES}/BetterTube"
            }

        val values =
            ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }

        val resolver = context.contentResolver
        var insertedUri: Uri? = null
        return runCatching {
            val uri = resolver.insert(collection, values) ?: return null
            insertedUri = uri
            resolver.openOutputStream(uri)?.use { out ->
                sourceTempFile.inputStream().use { input -> input.copyTo(out) }
            } ?: error("Cannot open MediaStore output stream")
            val publishValues =
                ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }
            resolver.update(uri, publishValues, null, null)
            uri.toString()
        }.getOrElse { th ->
            Log.w(TAG, "MediaStore insert failed for $displayName", th)
            insertedUri?.let { uri -> runCatching { resolver.delete(uri, null, null) } }
            null
        }
    }

    private fun canWriteFileInDir(dir: File): Boolean =
        runCatching {
            if (!dir.exists() && !dir.mkdirs()) return@runCatching false
            val probe = File(dir, ".bt_probe_${System.currentTimeMillis()}")
            probe.createNewFile().also { created -> if (created) probe.delete() }
        }.getOrDefault(false)

    private fun resolveWritableDirectMediaDirectory(
        isImageOrGif: Boolean,
        isAudio: Boolean,
    ): File {
        val candidates =
            buildList {
                if (isImageOrGif) {
                    add(
                        File(
                            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                            "BetterTube",
                        )
                    )
                } else if (isAudio) {
                    add(File(audioDownloadDir))
                } else {
                    add(File(videoDownloadDir))
                }
                add(File(videoDownloadDir))
                add(
                    File(
                        context.getExternalFilesDir(
                            when {
                                isImageOrGif -> Environment.DIRECTORY_PICTURES
                                isAudio -> Environment.DIRECTORY_MUSIC
                                else -> Environment.DIRECTORY_MOVIES
                            }
                        ) ?: context.filesDir,
                        "BetterTube",
                    )
                )
            }
        return candidates.firstOrNull { canWriteFileInDir(it) }
            ?: File(context.filesDir, "BetterTube").apply { mkdirs() }
    }

    private suspend fun convertMp4ToGifWithFfmpeg(inputMp4: File, outputGif: File): Boolean {
        return runCatching {
            App.awaitFfmpegReady()
            val ffmpegBin = File(context.applicationInfo.nativeLibraryDir, "libffmpeg.so")
            if (!ffmpegBin.exists()) return false
            val usrLibDir =
                File(context.noBackupFilesDir, "youtubedl-android/packages/ffmpeg/usr/lib")
            val ldLibraryPath =
                listOf(usrLibDir.absolutePath, context.applicationInfo.nativeLibraryDir)
                    .joinToString(":")

            val cmd =
                listOf(
                    ffmpegBin.absolutePath,
                    "-y",
                    "-i",
                    inputMp4.absolutePath,
                    "-vf",
                    "fps=15,scale=480:-1:flags=lanczos,split[s0][s1];[s0]palettegen[p];[s1][p]paletteuse",
                    "-loop",
                    "0",
                    outputGif.absolutePath,
                )
            val pb = ProcessBuilder(cmd).redirectErrorStream(true)
            pb.environment()["LD_LIBRARY_PATH"] = ldLibraryPath
            val process = pb.start()
            val finished = process.waitFor(25, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                return false
            }
            process.exitValue() == 0
        }.getOrDefault(false)
    }

    private suspend fun convertAudioToMp3WithFfmpeg(inputAudio: File, outputMp3: File): Boolean {
        return runCatching {
            App.awaitFfmpegReady()
            val ffmpegBin = File(context.applicationInfo.nativeLibraryDir, "libffmpeg.so")
            if (!ffmpegBin.exists()) return false
            val usrLibDir =
                File(context.noBackupFilesDir, "youtubedl-android/packages/ffmpeg/usr/lib")
            val ldLibraryPath =
                listOf(usrLibDir.absolutePath, context.applicationInfo.nativeLibraryDir)
                    .joinToString(":")

            val cmd =
                listOf(
                    ffmpegBin.absolutePath,
                    "-y",
                    "-i",
                    inputAudio.absolutePath,
                    "-vn",
                    "-c:a",
                    "libmp3lame",
                    "-q:a",
                    "2",
                    outputMp3.absolutePath,
                )
            val pb = ProcessBuilder(cmd).redirectErrorStream(true)
            pb.environment()["LD_LIBRARY_PATH"] = ldLibraryPath
            val process = pb.start()
            val finished = process.waitFor(45, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                return false
            }
            process.exitValue() == 0
        }.getOrDefault(false)
    }

    private fun muxMp4AdaptiveWithMediaMuxer(
        videoFile: File,
        audioFile: File,
        outputFile: File,
    ): Boolean =
        runCatching {
            val videoExtractor = MediaExtractor()
            val audioExtractor = MediaExtractor()
            var muxer: MediaMuxer? = null
            try {
                videoExtractor.setDataSource(videoFile.absolutePath)
                audioExtractor.setDataSource(audioFile.absolutePath)

                var videoTrackIdx = -1
                var videoFormat: MediaFormat? = null
                for (i in 0 until videoExtractor.trackCount) {
                    val fmt = videoExtractor.getTrackFormat(i)
                    val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                    if (mime.startsWith("video/")) {
                        videoTrackIdx = i
                        videoFormat = fmt
                        break
                    }
                }

                var audioTrackIdx = -1
                var audioFormat: MediaFormat? = null
                for (i in 0 until audioExtractor.trackCount) {
                    val fmt = audioExtractor.getTrackFormat(i)
                    val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                    if (mime.startsWith("audio/")) {
                        audioTrackIdx = i
                        audioFormat = fmt
                        break
                    }
                }

                if (videoTrackIdx < 0 || audioTrackIdx < 0 || videoFormat == null || audioFormat == null) {
                    return@runCatching false
                }

                videoExtractor.selectTrack(videoTrackIdx)
                audioExtractor.selectTrack(audioTrackIdx)

                muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                val outVideoTrack = muxer.addTrack(videoFormat)
                val outAudioTrack = muxer.addTrack(audioFormat)
                muxer.start()

                val maxBuf =
                    maxOf(
                        if (videoFormat.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) videoFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) else 0,
                        if (audioFormat.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) audioFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) else 0,
                        1024 * 1024,
                    )
                val buffer = ByteBuffer.allocate(maxBuf)
                val bufferInfo = MediaCodec.BufferInfo()

                while (true) {
                    bufferInfo.offset = 0
                    bufferInfo.size = videoExtractor.readSampleData(buffer, 0)
                    if (bufferInfo.size < 0) break
                    bufferInfo.presentationTimeUs = videoExtractor.sampleTime
                    bufferInfo.flags = videoExtractor.sampleFlags
                    muxer.writeSampleData(outVideoTrack, buffer, bufferInfo)
                    videoExtractor.advance()
                }

                while (true) {
                    bufferInfo.offset = 0
                    bufferInfo.size = audioExtractor.readSampleData(buffer, 0)
                    if (bufferInfo.size < 0) break
                    bufferInfo.presentationTimeUs = audioExtractor.sampleTime
                    bufferInfo.flags = audioExtractor.sampleFlags
                    muxer.writeSampleData(outAudioTrack, buffer, bufferInfo)
                    audioExtractor.advance()
                }

                muxer.stop()
                outputFile.exists() && outputFile.length() > 0L
            } finally {
                runCatching { muxer?.release() }
                runCatching { videoExtractor.release() }
                runCatching { audioExtractor.release() }
            }
        }.getOrDefault(false)

    private suspend fun muxAdaptiveStreamsWithFfmpeg(
        videoFile: File,
        audioFile: File,
        outputFile: File,
        outputExt: String,
    ): Boolean {
        if (outputExt.equals("mp4", ignoreCase = true) &&
            muxMp4AdaptiveWithMediaMuxer(videoFile, audioFile, outputFile)
        ) {
            return true
        }
        if (outputFile.exists()) outputFile.delete()
        return runCatching {
            App.awaitFfmpegReady()
            val ffmpegBin = File(context.applicationInfo.nativeLibraryDir, "libffmpeg.so")
            if (!ffmpegBin.exists()) return false
            val usrLibDir =
                File(context.noBackupFilesDir, "youtubedl-android/packages/ffmpeg/usr/lib")
            val ldLibraryPath =
                listOf(usrLibDir.absolutePath, context.applicationInfo.nativeLibraryDir)
                    .joinToString(":")

            val cmd =
                buildList {
                    add(ffmpegBin.absolutePath)
                    add("-y")
                    add("-i")
                    add(videoFile.absolutePath)
                    add("-i")
                    add(audioFile.absolutePath)
                    add("-c")
                    add("copy")
                    if (outputExt.equals("mp4", ignoreCase = true)) {
                        add("-movflags")
                        add("+faststart")
                    }
                    add(outputFile.absolutePath)
                }
            val pb = ProcessBuilder(cmd).redirectErrorStream(true)
            pb.environment()["LD_LIBRARY_PATH"] = ldLibraryPath
            val process = pb.start()
            val finished = process.waitFor(45, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                return false
            }
            process.exitValue() == 0
        }.getOrDefault(false)
    }

    private suspend fun downloadHlsWithFfmpeg(
        hlsUrl: String,
        outputFile: File,
        outputExt: String,
        userAgent: String,
        referer: String,
        cookie: String,
        durationSeconds: Double,
        progressCallback: ((Float, Long, String) -> Unit)?,
    ): Boolean {
        return runCatching {
            App.awaitFfmpegReady()
            val ffmpegBin = File(context.applicationInfo.nativeLibraryDir, "libffmpeg.so")
            if (!ffmpegBin.exists()) return false
            val usrLibDir =
                File(context.noBackupFilesDir, "youtubedl-android/packages/ffmpeg/usr/lib")
            val ldLibraryPath =
                listOf(usrLibDir.absolutePath, context.applicationInfo.nativeLibraryDir)
                    .joinToString(":")

            val headerLines =
                buildString {
                    if (referer.isNotBlank()) append("Referer: $referer\r\n")
                    if (cookie.isNotBlank()) append("Cookie: $cookie\r\n")
                }

            val isAudioTarget = outputExt in setOf("m4a", "mp3", "aac", "opus")
            val cmd =
                buildList {
                    add(ffmpegBin.absolutePath)
                    add("-y")
                    add("-loglevel")
                    add("info")
                    if (userAgent.isNotBlank()) {
                        add("-user_agent")
                        add(userAgent)
                    }
                    if (headerLines.isNotBlank()) {
                        add("-headers")
                        add(headerLines)
                    }
                    add("-reconnect")
                    add("1")
                    add("-reconnect_streamed")
                    add("1")
                    add("-reconnect_delay_max")
                    add("5")
                    add("-i")
                    add(hlsUrl)
                    if (isAudioTarget) {
                        add("-vn")
                        if (outputExt == "mp3") {
                            add("-c:a")
                            add("libmp3lame")
                            add("-q:a")
                            add("2")
                        } else {
                            add("-c:a")
                            add("copy")
                            add("-bsf:a")
                            add("aac_adtstoasc")
                        }
                    } else {
                        add("-c")
                        add("copy")
                        if (outputExt == "mp4") {
                            add("-bsf:a")
                            add("aac_adtstoasc")
                            add("-movflags")
                            add("+faststart")
                        }
                    }
                    add(outputFile.absolutePath)
                }

            val pb = ProcessBuilder(cmd).redirectErrorStream(true)
            pb.environment()["LD_LIBRARY_PATH"] = ldLibraryPath
            val process = pb.start()
            var lastPct = 5f
            try {
                process.inputStream.bufferedReader().use { reader ->
                    while (true) {
                        if (!currentCoroutineContext().isActive) {
                            runCatching {
                                process.outputStream.write('q'.code)
                                process.outputStream.flush()
                            }
                            if (!process.waitFor(3, TimeUnit.SECONDS)) {
                                process.destroyForcibly()
                            }
                            throw kotlinx.coroutines.CancellationException("HLS cancelled")
                        }
                        val line = reader.readLine() ?: break
                        val pct =
                            parseDownloadProgressPercent(
                                rawProgress = -1f,
                                line = line,
                                durationSeconds = durationSeconds.takeIf { it > 0.0 },
                                lastKnownPercent = lastPct,
                            )
                        if (pct > lastPct) {
                            lastPct = pct
                            progressCallback?.invoke(pct.coerceIn(5f, 95f), 0L, "")
                        }
                    }
                }
                val finished = process.waitFor(20, TimeUnit.SECONDS)
                if (!finished) {
                    process.destroyForcibly()
                    return false
                }
                process.exitValue() == 0
            } catch (ce: kotlinx.coroutines.CancellationException) {
                process.destroyForcibly()
                throw ce
            } catch (t: Throwable) {
                process.destroyForcibly()
                throw t
            }
        }.getOrElse { th ->
            if (th is kotlinx.coroutines.CancellationException) throw th
            false
        }
    }

    private fun uniqueDirectFile(dir: File, baseName: String, ext: String): File {
        val cleanBase = baseName.ifBlank { "media" }
        val cleanExt = ext.trimStart('.').ifBlank { "jpg" }
        var candidate = File(dir, "$cleanBase.$cleanExt")
        var counter = 1
        while (candidate.exists()) {
            candidate = File(dir, "${cleanBase}_$counter.$cleanExt")
            counter++
        }
        return candidate
    }

    private fun sanitizeDirectFileName(raw: String): String {
        val cleaned =
            raw.trim()
                .replace(Regex("""[/\\:*?"<>|\n\r\t]"""), "_")
                .replace(Regex("""_+"""), "_")
                .trim('_', ' ', '.')
                .take(80)
        return cleaned.ifBlank { "BetterTube_${System.currentTimeMillis()}" }
    }

    fun sanitizeDownloadTitle(rawTitle: String, extractor: String, id: String): String {
        val trimmed = FastMediaExtractor.decodeHtmlEntities(rawTitle).trim()
        val isUrlLike = trimmed.contains("://") || trimmed.startsWith("http", ignoreCase = true)
        val isSameAsId = id.isNotBlank() && trimmed.equals(id.trim(), ignoreCase = true)
        return if (trimmed.isBlank() || isUrlLike || isSameAsId) {
            val prefix = extractor.trim().ifBlank { "media" }
            val suffix = id.trim().ifBlank { System.currentTimeMillis().toString() }
            "${prefix}_${suffix}".take(80)
        } else {
            trimmed.take(120)
        }
    }

    internal fun resolveJsRuntimeArg(nativeLibraryDir: String?): String {
        val dir = nativeLibraryDir?.trim().orEmpty()
        if (dir.isNotEmpty()) {
            val denoBinary = File(dir, "libdeno.so")
            if (denoBinary.exists()) {
                return "deno:${denoBinary.absolutePath}"
            }
            val qjsBinary = File(dir, "libqjs.so")
            if (qjsBinary.exists()) {
                return "quickjs:${qjsBinary.absolutePath}"
            }
        }
        return "quickjs"
    }

    internal fun shouldAttachEjsRemoteComponent(targetUrl: String): Boolean {
        val trimmed = targetUrl.trim()
        if (trimmed.isEmpty()) return false
        return FastMediaExtractor.isLikelyYouTubeUrl(trimmed) ||
            trimmed.startsWith("ytsearch", ignoreCase = true)
    }

    private fun YoutubeDLRequest.applyJsRuntimeAndEjs(targetUrl: String): YoutubeDLRequest =
        apply {
            val nativeDir = runCatching { context.applicationInfo.nativeLibraryDir }.getOrNull()
            addOption("--js-runtimes", resolveJsRuntimeArg(nativeDir))
            if (shouldAttachEjsRemoteComponent(targetUrl)) {
                addOption("--remote-components", "ejs:github")
            }
        }

    internal fun buildYouTubeExtractorArgs(
        url: String,
        skipTranslatedSubs: Boolean,
        forInfoFetch: Boolean,
        playerClientOverride: String? = null,
    ): String? {
        if (!FastMediaExtractor.isLikelyYouTubeUrl(url)) return null
        val isMusic = url.contains("music.youtube.com", ignoreCase = true)
        val args = mutableListOf<String>()
        val syncId = runCatching { YOUTUBE_DATA_SYNC_ID.getString("").trim() }.getOrDefault("")
        val isSignedIn =
            runCatching {
                YOUTUBE_SIGNED_IN.getBoolean(false) &&
                    syncId.isNotEmpty() &&
                    runCatching { context.getCookiesFile().exists() }.getOrDefault(false)
            }.getOrDefault(false)
        if (!playerClientOverride.isNullOrBlank()) {
            args.add("player_client=$playerClientOverride")
        } else if (!isSignedIn) {
            // Drop android_vr (requires GVS PO token and breaks YT Music/HTTPS streams).
            // For YouTube Music, use android_music,android,ios,web to receive real audio/video streams.
            // For standard YouTube, use android,ios,web.
            if (isMusic) {
                args.add("player_client=android_music,android,ios,web")
            } else {
                args.add("player_client=android,ios,web")
            }
        }
        if (isSignedIn) {
            args.add("data_sync_id=$syncId")
        }
        if (skipTranslatedSubs) {
            args.add("skip=translated_subs")
        }
        return args.takeIf { it.isNotEmpty() }?.joinToString(";")?.let { "youtube:$it" }
    }

    internal fun isHlsOrTwitchDownload(url: String, videoInfo: VideoInfo): Boolean {
        val lowerUrl = url.lowercase(Locale.US)
        val webpageLower = videoInfo.webpageUrl.orEmpty().lowercase(Locale.US)
        val extractorLower = videoInfo.extractorKey.lowercase(Locale.US)
        if (lowerUrl.contains("twitch.tv") ||
            webpageLower.contains("twitch.tv") ||
            extractorLower.startsWith("twitch")
        ) {
            return true
        }
        if (videoInfo.protocol?.contains("m3u8", ignoreCase = true) == true ||
            videoInfo.protocol?.contains("hls", ignoreCase = true) == true
        ) {
            return true
        }
        return videoInfo.requestedFormats.orEmpty().any { it.isHlsStream() } ||
            videoInfo.formats.orEmpty().all { it.isHlsStream() }
    }

    internal fun parseDownloadProgressPercent(
        rawProgress: Float,
        line: String,
        durationSeconds: Double?,
        lastKnownPercent: Float,
    ): Float {
        if (rawProgress >= 0f) {
            return maxOf(lastKnownPercent, rawProgress.coerceIn(0f, 99f))
        }
        if (line.isNotBlank()) {
            FRAG_PROGRESS_REGEX.find(line)?.let { m ->
                val cur = m.groupValues[1].toFloatOrNull()
                val total = m.groupValues[2].toFloatOrNull()
                if (cur != null && total != null && total > 0f) {
                    val pct = (cur / total * 100f).coerceIn(0f, 99f)
                    return maxOf(lastKnownPercent, pct)
                }
            }
            YTDLP_PERCENT_REGEX.find(line)?.let { m ->
                val pct = m.groupValues[1].toFloatOrNull()
                if (pct != null) {
                    return maxOf(lastKnownPercent, pct.coerceIn(0f, 99f))
                }
            }
            if (durationSeconds != null && durationSeconds > 0.0) {
                FFMPEG_TIME_REGEX.find(line)?.let { m ->
                    val h = m.groupValues[1].toDoubleOrNull() ?: 0.0
                    val min = m.groupValues[2].toDoubleOrNull() ?: 0.0
                    val sec = m.groupValues[3].toDoubleOrNull() ?: 0.0
                    val elapsed = h * 3600.0 + min * 60.0 + sec
                    val pct = ((elapsed / durationSeconds) * 100.0).toFloat().coerceIn(0f, 99f)
                    return maxOf(lastKnownPercent, pct)
                }
            }
        }
        return lastKnownPercent
    }

    private val FRAG_PROGRESS_REGEX = Regex("""\(frag\s+(\d+)\s*/\s*(\d+)\)""", RegexOption.IGNORE_CASE)
    private val YTDLP_PERCENT_REGEX = Regex("""\[download\]\s+(\d+(?:\.\d+)?)%""", RegexOption.IGNORE_CASE)
    private val FFMPEG_TIME_REGEX = Regex("""time=(\d+):(\d+):(\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)
}
