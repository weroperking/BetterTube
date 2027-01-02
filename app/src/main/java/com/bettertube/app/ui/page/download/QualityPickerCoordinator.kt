package com.bettertube.app.ui.page.download

import androidx.compose.runtime.Immutable
import com.bettertube.app.App
import com.bettertube.app.R
import com.bettertube.app.download.DownloaderV2
import com.bettertube.app.download.Task
import com.bettertube.app.download.TaskFactory
import com.bettertube.app.util.BrokenSiteReportUtil
import com.bettertube.app.util.DownloadUtil
import com.bettertube.app.util.FastExtractResult
import com.bettertube.app.util.FastMediaExtractor
import com.bettertube.app.util.Format
import com.bettertube.app.util.ImportedPlaylistDocument
import com.bettertube.app.util.MediaGalleryResult
import com.bettertube.app.util.MediaMetadataCache
import com.bettertube.app.util.PlaylistEntry
import com.bettertube.app.util.PlaylistResult
import com.bettertube.app.util.VideoInfo
import com.bettertube.app.util.YouTubeMusicSyncHelper
import com.bettertube.app.util.YoutubeDLInfo
import com.bettertube.app.util.normalizeThumbnailUrl
import com.bettertube.app.util.resolveBestThumbnailUrl
import com.bettertube.app.util.toDurationText
import com.bettertube.app.util.telemetry.BetterTubeTelemetry
import com.bettertube.app.util.telemetry.TelemetryClassifiers
import com.bettertube.app.util.telemetry.TelemetryErrorCategory
import com.bettertube.app.util.telemetry.TelemetryFlowName
import com.bettertube.app.util.telemetry.TelemetryFormatChoice
import com.bettertube.app.util.telemetry.TelemetryMediaType
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Immutable
data class BrowserHeaderOverrides(
    val refererUrl: String = "",
    val cookieHeader: String = "",
    val userAgent: String = "",
    val originHeader: String = "",
)

sealed interface PlaylistSyncStatus {
    data object None : PlaylistSyncStatus

    data object Connecting : PlaylistSyncStatus

    data class Connected(val readyCount: Int) : PlaylistSyncStatus

    data class OfflineFallback(val trackCount: Int) : PlaylistSyncStatus
}

@Immutable
data class PlaylistEntryUiItem(
    val playlistIndex: Int,
    val displayNumber: Int,
    val title: String,
    val durationText: String,
    val durationSeconds: Int,
    val thumbnailUrl: String?,
    val watchUrl: String?,
    val uploader: String,
    val album: String = "",
)

@Immutable
data class PlaylistSelectionState(
    val playlistUrl: String,
    val playlistTitle: String,
    val playlistChannel: String,
    val rawResult: PlaylistResult,
    val items: List<PlaylistEntryUiItem>,
    val selectedIndexes: Set<Int>,
    val showQualitySheet: Boolean = false,
    val isImportedPlaylist: Boolean = false,
    val isMetroListSource: Boolean = false,
    val syncStatus: PlaylistSyncStatus = PlaylistSyncStatus.None,
    val subtitleCatalog: SubtitleCatalog = SubtitleCatalog(),
) {
    val selectedCount: Int
        get() = selectedIndexes.size

    val allSelected: Boolean
        get() = items.isNotEmpty() && selectedIndexes.size == items.size
}

class QualityPickerCoordinator(
    private val scope: CoroutineScope,
    private val downloader: DownloaderV2,
) {
    private val _qualitySheetState = MutableStateFlow<QualitySheetState>(QualitySheetState.Hidden)
    val qualitySheetState = _qualitySheetState.asStateFlow()

    private val _playlistSelectionState = MutableStateFlow<PlaylistSelectionState?>(null)
    val playlistSelectionState = _playlistSelectionState.asStateFlow()

    private val _qualitySheetStep = MutableStateFlow(QualitySheetStep.Quick)
    val qualitySheetStep = _qualitySheetStep.asStateFlow()

    private val _selectedFormat =
        MutableStateFlow<DownloadFormatOption>(FormatCatalog.defaultOptionFromSettings(null))
    val selectedFormat = _selectedFormat.asStateFlow()

    private val _selectedSubtitleCodes = MutableStateFlow<Set<String>>(emptySet())
    val selectedSubtitleCodes = _selectedSubtitleCodes.asStateFlow()

    private val _showDownloadStartedDialog = MutableStateFlow(false)
    val showDownloadStartedDialog = _showDownloadStartedDialog.asStateFlow()

    private var metadataJob: Job? = null
    private var lastPreferAudio: Boolean = false
    private var activeHeaders: BrowserHeaderOverrides = BrowserHeaderOverrides()

    fun fetchAndOpen(
        url: String,
        preferAudio: Boolean = false,
        headers: BrowserHeaderOverrides = BrowserHeaderOverrides(),
        forceRefresh: Boolean = false,
    ) {
        metadataJob?.cancel()
        lastPreferAudio = preferAudio
        activeHeaders = headers
        _playlistSelectionState.value = null
        _qualitySheetStep.value = QualitySheetStep.Quick
        _selectedSubtitleCodes.value = emptySet()
        _selectedFormat.value = FormatCatalog.defaultOptionFromSettings(null, preferAudio)

        if (!forceRefresh) {
            when (val cached = MediaMetadataCache.get(url)) {
                is MediaMetadataCache.CachedEntry.Gallery -> {
                    openImageGalleryState(url, cached.gallery)
                    return
                }
                is MediaMetadataCache.CachedEntry.YtDlp -> {
                    when (val info = cached.info) {
                        is VideoInfo -> {
                            _selectedFormat.value =
                                FormatCatalog.defaultOptionFromSettings(info, preferAudio)
                            _selectedSubtitleCodes.value = defaultSubtitleCodesFor(url, info)
                            _qualitySheetState.value =
                                QualitySheetState.Ready(
                                    url = url,
                                    info = info,
                                    hasPartialFormatWarning = false,
                                )
                        }
                        is PlaylistResult -> {
                            val mappedItems = mapPlaylistEntries(url, info)
                            val initialSelected =
                                mappedItems.mapTo(HashSet(mappedItems.size)) { it.playlistIndex }
                            _playlistSelectionState.value =
                                PlaylistSelectionState(
                                    playlistUrl = url,
                                    playlistTitle = info.title.orEmpty(),
                                    playlistChannel = info.uploader ?: info.channel.orEmpty(),
                                    rawResult = info,
                                    items = mappedItems,
                                    selectedIndexes = initialSelected,
                                    showQualitySheet = false,
                                )
                            _qualitySheetState.value = QualitySheetState.Hidden
                        }
                    }
                    return
                }
                null -> Unit
            }
        } else {
            MediaMetadataCache.invalidate(url)
        }

        _qualitySheetState.value = QualitySheetState.Loading(url)
        val fetchStartMs = System.currentTimeMillis()
        BetterTubeTelemetry.startFlow(
            flowName = TelemetryFlowName.QualityPicker,
            initialStep = "loading",
            rawUrl = url,
        )

        metadataJob =
            scope.launch(Dispatchers.IO) {
                // Step 1: Fast native HTTP/JSON path (0ms Python/yt-dlp startup)
                when (
                    val fastResult =
                        FastMediaExtractor.tryFastExtractBeforeYtDlp(
                            url = url,
                            cookieOverride = headers.cookieHeader,
                            userAgentOverride = headers.userAgent,
                            refererOverride = headers.refererUrl,
                        )
                ) {
                    is FastExtractResult.DrmProtected -> {
                        BetterTubeTelemetry.trackMetadataFetchOutcome(
                            rawUrl = url,
                            outcome = "failed",
                            latencyMs = System.currentTimeMillis() - fetchStartMs,
                            errorCategory = TelemetryErrorCategory.DrmProtected,
                        )
                        _qualitySheetState.value =
                            QualitySheetState.DrmProtected(
                                url = fastResult.url,
                                platformName = fastResult.platform,
                                message =
                                    App.context.getString(
                                        R.string.drm_protected_message,
                                        fastResult.platform,
                                    ),
                            )
                        return@launch
                    }
                    is FastExtractResult.Gallery -> {
                        BetterTubeTelemetry.trackMetadataFetchOutcome(
                            rawUrl = url,
                            outcome = "success",
                            latencyMs = System.currentTimeMillis() - fetchStartMs,
                        )
                        BetterTubeTelemetry.advanceFlowStep(TelemetryFlowName.QualityPicker, "gallery_ready")
                        MediaMetadataCache.putGallery(url, fastResult.gallery)
                        openImageGalleryState(url, fastResult.gallery)
                        return@launch
                    }
                    is FastExtractResult.SingleInfo -> {
                        BetterTubeTelemetry.trackMetadataFetchOutcome(
                            rawUrl = url,
                            outcome = "success",
                            latencyMs = System.currentTimeMillis() - fetchStartMs,
                        )
                        BetterTubeTelemetry.advanceFlowStep(TelemetryFlowName.QualityPicker, "quick_ready")
                        MediaMetadataCache.putYtDlp(url, fastResult.info)
                        _selectedFormat.value =
                            FormatCatalog.defaultOptionFromSettings(fastResult.info, preferAudio)
                        _selectedSubtitleCodes.value = defaultSubtitleCodesFor(url, fastResult.info)
                        _qualitySheetState.value =
                            QualitySheetState.Ready(
                                url = url,
                                info = fastResult.info,
                                hasPartialFormatWarning = false,
                            )
                        return@launch
                    }
                    is FastExtractResult.Playlist -> {
                        MediaMetadataCache.putYtDlp(url, fastResult.result)
                        handleYtDlpSuccess(url, fastResult.result, preferAudio, false)
                        return@launch
                    }
                    FastExtractResult.None -> Unit
                }

                // Step 2: yt-dlp path (only waits for YoutubeDL.init, not FFmpeg/Aria2c)
                App.awaitYtDlpReady()
                val basePrefs = DownloadUtil.DownloadPreferences.createFromPreferences()
                val fetchPrefs = applyBrowserHeaders(basePrefs, headers)
                var hasPartialFormatWarning = false
                val ytResult =
                    DownloadUtil.getPlaylistOrVideoInfo(
                        playlistURL = url,
                        downloadPreferences = fetchPrefs,
                        onWarningDetected = { warningLine ->
                            if (BrokenSiteReportUtil.isPartialYouTubeFormatWarning(warningLine)) {
                                hasPartialFormatWarning = true
                            }
                        },
                    )

                ytResult
                    .onSuccess { info ->
                        BetterTubeTelemetry.trackMetadataFetchOutcome(
                            rawUrl = url,
                            outcome = "success",
                            latencyMs = System.currentTimeMillis() - fetchStartMs,
                        )
                        BetterTubeTelemetry.advanceFlowStep(TelemetryFlowName.QualityPicker, "quick_ready")
                        MediaMetadataCache.putYtDlp(url, info)
                        handleYtDlpSuccess(url, info, preferAudio, hasPartialFormatWarning)
                    }
                    .onFailure { th ->
                        // Step 3: Universal fallback for image/GIF/carousel pages when yt-dlp fails
                        when (
                            val fallback =
                                FastMediaExtractor.extractFallbackAfterYtDlpFailure(
                                    url = url,
                                    cookieOverride = headers.cookieHeader,
                                    userAgentOverride = headers.userAgent,
                                    refererOverride = headers.refererUrl,
                                )
                        ) {
                            is FastExtractResult.DrmProtected -> {
                                _qualitySheetState.value =
                                    QualitySheetState.DrmProtected(
                                        url = fallback.url,
                                        platformName = fallback.platform,
                                        message =
                                            App.context.getString(
                                                R.string.drm_protected_message,
                                                fallback.platform,
                                            ),
                                    )
                                return@launch
                            }
                            is FastExtractResult.Gallery -> {
                                MediaMetadataCache.putGallery(url, fallback.gallery)
                                openImageGalleryState(url, fallback.gallery)
                                return@launch
                            }
                            is FastExtractResult.SingleInfo -> {
                                MediaMetadataCache.putYtDlp(url, fallback.info)
                                _selectedFormat.value =
                                    FormatCatalog.defaultOptionFromSettings(fallback.info, preferAudio)
                                _qualitySheetState.value =
                                    QualitySheetState.Ready(
                                        url = url,
                                        info = fallback.info,
                                        hasPartialFormatWarning = false,
                                    )
                                return@launch
                            }
                            is FastExtractResult.Playlist -> {
                                MediaMetadataCache.putYtDlp(url, fallback.result)
                                handleYtDlpSuccess(url, fallback.result, preferAudio, false)
                                return@launch
                            }
                            FastExtractResult.None -> Unit
                        }

                        val rawError = th.message.orEmpty()
                        if (BrokenSiteReportUtil.isDrmProtectedError(rawError)) {
                            val host = BrokenSiteReportUtil.extractHostOnly(url)
                            val platform =
                                FastMediaExtractor.detectDrmProtectedPlatform(url)
                                    ?: host.ifBlank { "This source" }
                            _qualitySheetState.value =
                                QualitySheetState.DrmProtected(
                                    url = url,
                                    platformName = platform,
                                    message =
                                        App.context.getString(
                                            R.string.drm_protected_message,
                                            platform,
                                        ),
                                )
                            return@onFailure
                        }
                        val friendlyMessage =
                            BrokenSiteReportUtil.formatUserFriendlyError(
                                context = App.context,
                                rawMessage = rawError,
                                isDownload = false,
                                url = url,
                            )
                        BetterTubeTelemetry.trackMetadataFetchOutcome(
                            rawUrl = url,
                            outcome = "failed",
                            latencyMs = System.currentTimeMillis() - fetchStartMs,
                            errorCategory = TelemetryClassifiers.errorCategoryFromMessage(rawError),
                        )
                        _qualitySheetState.value =
                            QualitySheetState.Error(
                                url = url,
                                message = friendlyMessage,
                                rawError = rawError,
                            )
                    }
            }
    }

    fun loadImportedPlaylist(document: ImportedPlaylistDocument) {
        if (document.tracks.isEmpty()) return
        metadataJob?.cancel()
        lastPreferAudio = true
        activeHeaders = BrowserHeaderOverrides()
        _qualitySheetStep.value = QualitySheetStep.Quick
        _selectedSubtitleCodes.value = emptySet()
        _selectedFormat.value = FormatCatalog.defaultOptionFromSettings(null, preferAudio = true)
        _qualitySheetState.value = QualitySheetState.Hidden

        val mappedItems =
            document.tracks.mapIndexed { idx, track ->
                PlaylistEntryUiItem(
                    playlistIndex = track.index,
                    displayNumber = idx + 1,
                    title = track.title,
                    durationText =
                        if (track.durationSeconds > 0) track.durationSeconds.toDurationText() else "",
                    durationSeconds = track.durationSeconds,
                    thumbnailUrl = track.thumbnailUrl,
                    watchUrl = track.url,
                    uploader = track.artist,
                    album = track.album,
                )
            }
        val initialSelected = mappedItems.mapTo(HashSet(mappedItems.size)) { it.playlistIndex }
        val syntheticUrl = "metrolist://import/${document.playlistTitle}"
        val fallbackCatalog = YouTubeMusicSyncHelper.buildFallbackSubtitleCatalog()

        _playlistSelectionState.value =
            PlaylistSelectionState(
                playlistUrl = syntheticUrl,
                playlistTitle = document.playlistTitle,
                playlistChannel = "",
                rawResult =
                    PlaylistResult(
                        title = document.playlistTitle,
                        type = "playlist",
                        webpageUrl = syntheticUrl,
                        originalUrl = syntheticUrl,
                    ),
                items = mappedItems,
                selectedIndexes = initialSelected,
                showQualitySheet = false,
                isImportedPlaylist = true,
                isMetroListSource = document.isMetroListExport,
                syncStatus = PlaylistSyncStatus.Connecting,
                subtitleCatalog = fallbackCatalog,
            )

        metadataJob =
            scope.launch(Dispatchers.IO) {
                val cookieHeader =
                    runCatching {
                            FastMediaExtractor.resolveCookiesForUrl("https://music.youtube.com/")
                        }
                        .getOrDefault("")
                val probe =
                    runCatching {
                            YouTubeMusicSyncHelper.probeYouTubeMusicConnection(
                                urls = document.tracks.map { it.url },
                                cookieHeader = cookieHeader,
                            )
                        }
                        .getOrNull()

                if (probe == null) {
                    _playlistSelectionState.update { current ->
                        current?.copy(
                            syncStatus = PlaylistSyncStatus.OfflineFallback(current.items.size)
                        )
                    }
                    return@launch
                }

                _playlistSelectionState.update { current ->
                    if (current == null || !current.isImportedPlaylist) return@update current
                    val enrichedItems =
                        current.items.map { item ->
                            val videoId = item.watchUrl?.let(FastMediaExtractor::extractYouTubeVideoId)
                            val meta = videoId?.let { probe.trackMetadataById[it] } ?: return@map item
                            val resolvedDur =
                                if (item.durationSeconds > 0) item.durationSeconds else meta.durationSeconds
                            item.copy(
                                durationSeconds = resolvedDur,
                                durationText =
                                    if (resolvedDur > 0) resolvedDur.toDurationText()
                                    else item.durationText,
                                thumbnailUrl = item.thumbnailUrl?.takeIf { it.isNotBlank() } ?: meta.thumbnailUrl,
                            )
                        }
                    current.copy(
                        items = enrichedItems,
                        syncStatus =
                            if (probe.connected) PlaylistSyncStatus.Connected(enrichedItems.size)
                            else PlaylistSyncStatus.OfflineFallback(enrichedItems.size),
                        subtitleCatalog = probe.mergedSubtitleCatalog,
                    )
                }

                _qualitySheetState.update { sheet ->
                    if (sheet is QualitySheetState.Playlist && sheet.isImportedPlaylist) {
                        sheet.copy(subtitleCatalog = probe.mergedSubtitleCatalog)
                    } else {
                        sheet
                    }
                }
            }
    }

    private suspend fun handleYtDlpSuccess(
        url: String,
        info: YoutubeDLInfo,
        preferAudio: Boolean,
        hasPartialFormatWarning: Boolean,
    ) {
        when (info) {
            is VideoInfo -> {
                _selectedFormat.value =
                    FormatCatalog.defaultOptionFromSettings(info, preferAudio)
                _selectedSubtitleCodes.value = defaultSubtitleCodesFor(url, info)
                _qualitySheetState.value =
                    QualitySheetState.Ready(
                        url = url,
                        info = info,
                        hasPartialFormatWarning = hasPartialFormatWarning,
                    )
            }
            is PlaylistResult -> {
                val mappedItems =
                    withContext(Dispatchers.Default) {
                        mapPlaylistEntries(url, info)
                    }
                val initialSelected =
                    mappedItems.mapTo(HashSet(mappedItems.size)) { it.playlistIndex }
                _playlistSelectionState.value =
                    PlaylistSelectionState(
                        playlistUrl = url,
                        playlistTitle = info.title.orEmpty(),
                        playlistChannel = info.uploader ?: info.channel.orEmpty(),
                        rawResult = info,
                        items = mappedItems,
                        selectedIndexes = initialSelected,
                        showQualitySheet = false,
                    )
                _qualitySheetState.value = QualitySheetState.Hidden
            }
        }
    }

    private fun openImageGalleryState(url: String, gallery: MediaGalleryResult) {
        val allIds = gallery.items.mapTo(HashSet(gallery.items.size)) { it.id }
        _qualitySheetState.value =
            QualitySheetState.ImageGallery(
                url = url,
                gallery = gallery,
                selectedIds = allIds,
                convertMotionToGif = false,
                includeAudio = false,
            )
    }

    fun toggleGalleryItem(itemId: String) {
        _qualitySheetState.update { state ->
            if (state !is QualitySheetState.ImageGallery) return@update state
            val next =
                if (itemId in state.selectedIds) state.selectedIds - itemId
                else state.selectedIds + itemId
            state.copy(selectedIds = next)
        }
    }

    fun toggleGallerySelectAll() {
        _qualitySheetState.update { state ->
            if (state !is QualitySheetState.ImageGallery) return@update state
            val next =
                if (state.allSelected) emptySet()
                else state.gallery.items.mapTo(HashSet(state.gallery.items.size)) { it.id }
            state.copy(selectedIds = next)
        }
    }

    fun toggleGalleryConvertToGif() {
        _qualitySheetState.update { state ->
            if (state !is QualitySheetState.ImageGallery) return@update state
            state.copy(convertMotionToGif = !state.convertMotionToGif)
        }
    }

    fun toggleGalleryIncludeAudio() {
        _qualitySheetState.update { state ->
            if (state !is QualitySheetState.ImageGallery) return@update state
            state.copy(includeAudio = !state.includeAudio)
        }
    }

    fun togglePlaylistSelectAll() {
        _playlistSelectionState.update { state ->
            if (state == null) return@update null
            val nextSelected =
                if (state.allSelected) {
                    emptySet()
                } else {
                    state.items.mapTo(HashSet(state.items.size)) { it.playlistIndex }
                }
            state.copy(selectedIndexes = nextSelected)
        }
    }

    fun togglePlaylistItem(playlistIndex: Int) {
        _playlistSelectionState.update { state ->
            if (state == null) return@update null
            val nextSelected =
                if (playlistIndex in state.selectedIndexes) {
                    state.selectedIndexes - playlistIndex
                } else {
                    state.selectedIndexes + playlistIndex
                }
            state.copy(selectedIndexes = nextSelected)
        }
    }

    fun openPlaylistQualitySheet() {
        val state = _playlistSelectionState.value ?: return
        if (state.selectedIndexes.isEmpty()) return
        val preferAudio = lastPreferAudio || state.isImportedPlaylist
        _qualitySheetStep.value = QualitySheetStep.Quick
        _selectedSubtitleCodes.value = emptySet()
        _selectedFormat.value = FormatCatalog.defaultOptionFromSettings(null, preferAudio)
        _playlistSelectionState.value = state.copy(showQualitySheet = true)
        _qualitySheetState.value =
            QualitySheetState.Playlist(
                url = state.playlistUrl,
                result = state.rawResult,
                selectedCount = state.selectedCount,
                isImportedPlaylist = state.isImportedPlaylist,
                subtitleCatalog = state.subtitleCatalog,
            )
    }

    fun closePlaylistScreen() {
        metadataJob?.cancel()
        BetterTubeTelemetry.abandonFlow(TelemetryFlowName.PlaylistSelection, reason = "closed")
        _qualitySheetState.value = QualitySheetState.Hidden
        _qualitySheetStep.value = QualitySheetStep.Quick
        _playlistSelectionState.value = null
    }

    fun selectFormatOption(option: DownloadFormatOption) {
        _selectedFormat.value = option
    }

    fun openMoreFormats() {
        BetterTubeTelemetry.advanceFlowStep(TelemetryFlowName.QualityPicker, "more_formats")
        BetterTubeTelemetry.trackFeatureUsed("quality_more_formats", surface = "quality_picker")
        _qualitySheetStep.value = QualitySheetStep.MoreFormats
    }

    fun openSubtitles() {
        BetterTubeTelemetry.advanceFlowStep(TelemetryFlowName.QualityPicker, "subtitles")
        BetterTubeTelemetry.trackFeatureUsed("quality_subtitles", surface = "quality_picker")
        _qualitySheetStep.value = QualitySheetStep.Subtitles
    }

    fun navigateBackInSheet(): Boolean {
        return when (_qualitySheetStep.value) {
            QualitySheetStep.Subtitles -> {
                _qualitySheetStep.value = QualitySheetStep.MoreFormats
                true
            }
            QualitySheetStep.MoreFormats -> {
                _qualitySheetStep.value = QualitySheetStep.Quick
                true
            }
            QualitySheetStep.Quick -> false
        }
    }

    fun toggleSubtitleLanguage(code: String) {
        _selectedSubtitleCodes.update { current ->
            if (code in current) current - code else current + code
        }
    }

    fun clearSelectedSubtitles() {
        _selectedSubtitleCodes.value = emptySet()
    }

    fun dismissQualitySheet() {
        val current = _qualitySheetState.value
        val reason = if (current is QualitySheetState.Error) "error" else "dismissed"
        if (current !is QualitySheetState.Hidden) {
            BetterTubeTelemetry.abandonFlow(TelemetryFlowName.QualityPicker, reason = reason)
        }
        metadataJob?.cancel()
        _qualitySheetState.value = QualitySheetState.Hidden
        _qualitySheetStep.value = QualitySheetStep.Quick
        _playlistSelectionState.update { it?.copy(showQualitySheet = false) }
    }

    fun startSelectedDownload() {
        val currentState = _qualitySheetState.value
        val option = _selectedFormat.value
        val subtitleCodes = _selectedSubtitleCodes.value
        val basePrefs = DownloadUtil.DownloadPreferences.createFromPreferences()

        when (currentState) {
            is QualitySheetState.Ready -> {
                val info = currentState.info
                val targetUrl = info.originalUrl ?: info.webpageUrl ?: currentState.url
                val configuredPrefs =
                    applyBrowserHeaders(
                        FormatCatalog.applyFormatAndSubtitlesToPreferences(
                            basePreferences = basePrefs,
                            option = option,
                            selectedSubtitleCodes = subtitleCodes,
                            isPlaylist = false,
                            info = info,
                        ),
                        activeHeaders,
                    )
                val desiredAudioExt =
                    if (option is DownloadFormatOption.Audio && option.container == AudioContainer.MP3) {
                        "mp3"
                    } else {
                        "m4a"
                    }
                val maxVideoHeight =
                    (option as? DownloadFormatOption.Video)?.selectorMaxHeight ?: 720
                val directSpec =
                    if (!configuredPrefs.sponsorBlock && !configuredPrefs.useDownloadArchive) {
                        FastMediaExtractor.resolveDirectDownloadSpec(
                            info = info,
                            isAudioOnly = option is DownloadFormatOption.Audio,
                            desiredAudioExt = desiredAudioExt,
                            maxVideoHeight = maxVideoHeight,
                            hasSubtitles = subtitleCodes.isNotEmpty(),
                            hasClips = configuredPrefs.videoClips.isNotEmpty(),
                            splitByChapter = configuredPrefs.splitByChapter,
                            customTitle = configuredPrefs.newTitle,
                            refererOverride = configuredPrefs.refererUrl,
                            cookieOverride = configuredPrefs.cookieHeader,
                            userAgentOverride = configuredPrefs.userAgentString,
                        )
                    } else {
                        null
                    }
                val task =
                    if (directSpec != null) {
                        Task(url = targetUrl, type = directSpec, preferences = configuredPrefs)
                    } else {
                        Task(url = targetUrl, preferences = configuredPrefs)
                    }
                val viewState =
                    Task.ViewState.fromVideoInfo(info).let { base ->
                        if (directSpec != null) {
                            base.copy(
                                title = directSpec.title,
                                duration =
                                    if (base.duration > 0) base.duration else directSpec.durationSeconds,
                            )
                        } else {
                            base
                        }
                    }
                val initialState =
                    Task.State(
                        downloadState = Task.DownloadState.ReadyWithInfo,
                        videoInfo = info,
                        viewState = viewState,
                    )
                val mediaType =
                    if (option is DownloadFormatOption.Audio) TelemetryMediaType.Audio
                    else TelemetryMediaType.Video
                val formatChoice = resolveFormatChoice(option, subtitleCodes.isNotEmpty())
                BetterTubeTelemetry.completeFlow(TelemetryFlowName.QualityPicker, finalStep = "queued")
                BetterTubeTelemetry.trackDownloadQueued(
                    taskId = task.id,
                    rawUrl = targetUrl,
                    extractorKey = info.extractorKey,
                    mediaType = mediaType,
                    formatChoice = formatChoice,
                    hasSubtitles = subtitleCodes.isNotEmpty(),
                )
                _showDownloadStartedDialog.value = true
                _qualitySheetState.value = QualitySheetState.Hidden
                _qualitySheetStep.value = QualitySheetStep.Quick
                downloader.enqueue(task, initialState)
            }

            is QualitySheetState.Playlist -> {
                val playlistState = _playlistSelectionState.value ?: return
                val selectedSet = playlistState.selectedIndexes
                if (selectedSet.isEmpty()) return

                val configuredPrefs =
                    FormatCatalog.applyFormatAndSubtitlesToPreferences(
                        basePreferences = basePrefs,
                        option = option,
                        selectedSubtitleCodes = subtitleCodes,
                        isPlaylist = false,
                    )
                val selectedItems =
                    playlistState.items
                        .filter { it.playlistIndex in selectedSet }
                        .map { item ->
                            TaskFactory.PlaylistTaskItem(
                                playlistIndex = item.playlistIndex,
                                title = item.title,
                                durationSeconds = item.durationSeconds,
                                uploader = item.uploader,
                                thumbnailUrl = item.thumbnailUrl,
                                watchUrl = item.watchUrl,
                                album = item.album,
                                strictTrackNaming = playlistState.isImportedPlaylist,
                            )
                        }
                val batchTasks =
                    TaskFactory.createForPlaylistItems(
                        playlistUrl = playlistState.playlistUrl,
                        items = selectedItems,
                        preferences = configuredPrefs,
                    )

                BetterTubeTelemetry.completeFlow(TelemetryFlowName.QualityPicker, finalStep = "playlist_queued")
                BetterTubeTelemetry.completeFlow(TelemetryFlowName.PlaylistSelection, finalStep = "queued")
                BetterTubeTelemetry.trackDownloadQueued(
                    taskId = batchTasks.firstOrNull()?.task?.id ?: playlistState.playlistUrl.hashCode().toString(),
                    rawUrl = playlistState.playlistUrl,
                    extractorKey = playlistState.rawResult.extractorKey,
                    mediaType = TelemetryMediaType.Playlist,
                    formatChoice = resolveFormatChoice(option, subtitleCodes.isNotEmpty()),
                    itemCount = batchTasks.size,
                    hasSubtitles = subtitleCodes.isNotEmpty(),
                )
                _showDownloadStartedDialog.value = true
                _qualitySheetState.value = QualitySheetState.Hidden
                _qualitySheetStep.value = QualitySheetStep.Quick
                _playlistSelectionState.value = null
                scope.launch(Dispatchers.Default) {
                    downloader.enqueueBatch(batchTasks)
                }
            }

            is QualitySheetState.ImageGallery -> {
                val gallery = currentState.gallery
                val selectedItems =
                    gallery.items.filter { it.id in currentState.selectedIds }
                val wantsAudio =
                    currentState.includeAudio && !gallery.optionalAudioUrl.isNullOrBlank()
                if (selectedItems.isEmpty() && !wantsAudio) return

                val batch = ArrayList<TaskFactory.TaskWithState>(selectedItems.size + 1)
                val configuredPrefs = applyBrowserHeaders(basePrefs, activeHeaders)
                val multiCount = selectedItems.size

                selectedItems.forEachIndexed { idx, item ->
                    val suffix = if (multiCount > 1) "_${idx + 1}" else ""
                    val itemTitle = "${gallery.title.ifBlank { gallery.extractorKey }}$suffix"
                    val spec =
                        Task.TypeInfo.DirectMedia(
                            mediaUrl = item.mediaUrl,
                            title = itemTitle,
                            author = gallery.author,
                            extractorKey = gallery.extractorKey,
                            thumbnailUrl = item.thumbnailUrl,
                            fileExtension = item.fileExtension,
                            isImageOrGif = !item.isVideo,
                            convertMp4ToGif = item.isMotionGif && currentState.convertMotionToGif,
                            refererUrl = item.refererUrl,
                            cookieHeader = item.cookieHeader,
                            userAgent = item.userAgent,
                        )
                    val task = Task(url = currentState.url, type = spec, preferences = configuredPrefs)
                    val viewState =
                        Task.ViewState(
                            url = currentState.url,
                            title = itemTitle,
                            uploader = gallery.author,
                            extractorKey = gallery.extractorKey,
                            thumbnailUrl = item.thumbnailUrl,
                        )
                    batch.add(
                        TaskFactory.TaskWithState(
                            task = task,
                            state =
                                Task.State(
                                    downloadState = Task.DownloadState.ReadyWithInfo,
                                    videoInfo = null,
                                    viewState = viewState,
                                ),
                        )
                    )
                }

                if (wantsAudio) {
                    val audioUrl = gallery.optionalAudioUrl!!
                    val audioTitle = gallery.optionalAudioTitle ?: "${gallery.title}_audio"
                    val audioSpec =
                        Task.TypeInfo.DirectMedia(
                            mediaUrl = audioUrl,
                            title = audioTitle,
                            author = gallery.author,
                            extractorKey = gallery.extractorKey,
                            thumbnailUrl = gallery.items.firstOrNull()?.thumbnailUrl.orEmpty(),
                            fileExtension = "mp3",
                            isImageOrGif = false,
                            convertMp4ToGif = false,
                            refererUrl = gallery.sourceUrl,
                        )
                    val task =
                        Task(
                            url = currentState.url,
                            type = audioSpec,
                            preferences = configuredPrefs,
                        )
                    val viewState =
                        Task.ViewState(
                            url = currentState.url,
                            title = audioTitle,
                            uploader = gallery.author,
                            extractorKey = gallery.extractorKey,
                            thumbnailUrl = gallery.items.firstOrNull()?.thumbnailUrl,
                        )
                    batch.add(
                        TaskFactory.TaskWithState(
                            task = task,
                            state =
                                Task.State(
                                    downloadState = Task.DownloadState.ReadyWithInfo,
                                    videoInfo = null,
                                    viewState = viewState,
                                ),
                        )
                    )
                }

                val galleryFormat =
                    if (currentState.convertMotionToGif) TelemetryFormatChoice.ImageGif
                    else TelemetryFormatChoice.ImageGallery
                BetterTubeTelemetry.completeFlow(TelemetryFlowName.QualityPicker, finalStep = "gallery_queued")
                BetterTubeTelemetry.trackDownloadQueued(
                    taskId = batch.firstOrNull()?.task?.id ?: currentState.url.hashCode().toString(),
                    rawUrl = currentState.url,
                    extractorKey = gallery.extractorKey,
                    mediaType = TelemetryMediaType.Image,
                    formatChoice = galleryFormat,
                    itemCount = batch.size,
                )
                _showDownloadStartedDialog.value = true
                _qualitySheetState.value = QualitySheetState.Hidden
                _qualitySheetStep.value = QualitySheetStep.Quick
                downloader.enqueueBatch(batch)
            }

            else -> Unit
        }
    }

    fun startDirectBrowserDownload(
        mediaUrl: String,
        title: String,
        extension: String,
        isAudioOnly: Boolean,
        sizeBytes: Long?,
        headers: BrowserHeaderOverrides,
    ) {
        val cleanExt = extension.ifBlank { if (isAudioOnly) "mp3" else "mp4" }
        val basePrefs = DownloadUtil.DownloadPreferences.createFromPreferences()
        val withHeaders = applyBrowserHeaders(basePrefs, headers)
        val configuredPrefs =
            if (isAudioOnly) {
                withHeaders.copy(
                    extractAudio = true,
                    convertAudio = cleanExt == "mp3" || cleanExt == "m4a",
                    formatIdString = "",
                )
            } else {
                withHeaders.copy(
                    extractAudio = false,
                    convertAudio = false,
                    formatIdString = "",
                )
            }

        val host = BrokenSiteReportUtil.extractHostOnly(headers.refererUrl.ifBlank { mediaUrl })
        val resolvedTitle = title.ifBlank { "Media from $host" }
        val syntheticInfo =
            VideoInfo(
                id = (mediaUrl.hashCode().toUInt()).toString(16),
                title = resolvedTitle,
                originalUrl = mediaUrl,
                webpageUrl = headers.refererUrl.ifBlank { mediaUrl },
                extractorKey = host,
                ext = cleanExt,
                fileSize = sizeBytes?.toDouble(),
                vcodec = if (isAudioOnly) "none" else "avc1",
                acodec = "mp4a",
                formats =
                    listOf(
                        Format(
                            formatId = "direct",
                            ext = cleanExt,
                            url = mediaUrl,
                            fileSize = sizeBytes?.toDouble(),
                            vcodec = if (isAudioOnly) "none" else "avc1",
                            acodec = "mp4a",
                        )
                    ),
            )

        val task = Task(url = mediaUrl, preferences = configuredPrefs)
        val initialState =
            Task.State(
                downloadState = Task.DownloadState.ReadyWithInfo,
                videoInfo = syntheticInfo,
                viewState = Task.ViewState.fromVideoInfo(syntheticInfo),
            )
        BetterTubeTelemetry.trackDownloadQueued(
            taskId = task.id,
            rawUrl = headers.refererUrl.ifBlank { mediaUrl },
            extractorKey = host,
            mediaType = if (isAudioOnly) TelemetryMediaType.Audio else TelemetryMediaType.Video,
            formatChoice = TelemetryFormatChoice.DirectStream,
        )
        _showDownloadStartedDialog.value = true
        downloader.enqueue(task, initialState)
    }

    private fun resolveFormatChoice(
        option: DownloadFormatOption,
        hasSubtitles: Boolean,
    ): TelemetryFormatChoice =
        when {
            hasSubtitles -> TelemetryFormatChoice.WithSubtitles
            option is DownloadFormatOption.Audio ->
                when (option.container) {
                    AudioContainer.MP3 -> TelemetryFormatChoice.AudioMp3
                    AudioContainer.M4A -> TelemetryFormatChoice.AudioM4a
                }
            option is DownloadFormatOption.Video ->
                if (_qualitySheetStep.value == QualitySheetStep.MoreFormats) {
                    TelemetryFormatChoice.CustomVideoRes
                } else {
                    TelemetryFormatChoice.QuickDefault
                }
            else -> TelemetryFormatChoice.Unknown
        }

    fun dismissDownloadStartedDialog() {
        _showDownloadStartedDialog.value = false
    }

    private fun defaultSubtitleCodesFor(url: String, info: VideoInfo): Set<String> {
        if (!TaskFactory.isYouTubeOrMusicUrl(url)) return emptySet()
        val deviceLang = java.util.Locale.getDefault().language.lowercase(java.util.Locale.US)
        val available =
            (info.subtitles?.keys.orEmpty() + info.automaticCaptions?.keys.orEmpty())
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.equals("live_chat", ignoreCase = true) }
        if (available.isEmpty()) {
            return if (deviceLang.isNotBlank() && deviceLang != "en") setOf(deviceLang, "en") else setOf("en")
        }
        val preferred =
            available.firstOrNull { it.equals(deviceLang, ignoreCase = true) }
                ?: available.firstOrNull { it.startsWith("$deviceLang-", ignoreCase = true) }
                ?: available.firstOrNull { it.equals("en", ignoreCase = true) }
                ?: available.firstOrNull { it.startsWith("en-", ignoreCase = true) }
                ?: available.first()
        return setOf(preferred)
    }

    private fun applyBrowserHeaders(
        preferences: DownloadUtil.DownloadPreferences,
        headers: BrowserHeaderOverrides,
    ): DownloadUtil.DownloadPreferences {
        if (
            headers.refererUrl.isBlank() &&
                headers.cookieHeader.isBlank() &&
                headers.userAgent.isBlank() &&
                headers.originHeader.isBlank()
        ) {
            return preferences
        }
        return preferences.copy(
            refererUrl = headers.refererUrl.ifBlank { preferences.refererUrl },
            cookieHeader = headers.cookieHeader.ifBlank { preferences.cookieHeader },
            userAgentString = headers.userAgent.ifBlank { preferences.userAgentString },
            originHeader = headers.originHeader.ifBlank { preferences.originHeader },
        )
    }

    private fun mapPlaylistEntries(
        playlistUrl: String,
        result: PlaylistResult,
    ): List<PlaylistEntryUiItem> {
        val rawEntries = result.entries.orEmpty()
        if (rawEntries.isEmpty()) return emptyList()

        val fallbackUploader = result.uploader ?: result.channel.orEmpty()
        val isYouTubePlaylist =
            result.extractorKey?.contains("Youtube", ignoreCase = true) == true ||
                playlistUrl.contains("youtu.be", ignoreCase = true) ||
                playlistUrl.contains("youtube.com", ignoreCase = true)

        val mapped = ArrayList<PlaylistEntryUiItem>(rawEntries.size)
        rawEntries.forEachIndexed { zeroBasedIndex, entry ->
            val rawTitle = entry.title?.trim().orEmpty()
            val isUnavailablePlaceholder =
                (rawTitle.equals("[Private video]", ignoreCase = true) ||
                    rawTitle.equals("[Deleted video]", ignoreCase = true)) &&
                    (entry.duration == null || entry.duration <= 0.0) &&
                    entry.thumbnails.isNullOrEmpty()
            if (isUnavailablePlaceholder) return@forEachIndexed

            val oneBasedPlaylistIndex = zeroBasedIndex + 1
            val durationSec = entry.duration?.roundToInt()?.coerceAtLeast(0) ?: 0
            val durationLabel =
                if (durationSec > 0) {
                    durationSec.toDurationText()
                } else {
                    entry.durationString?.takeIf { it.isNotBlank() }.orEmpty()
                }
            val watchUrl = resolveEntryWatchUrl(entry, isYouTubePlaylist)
            val thumbUrl = resolveEntryThumbnailUrl(entry, isYouTubePlaylist)
            val resolvedTitle =
                rawTitle.ifBlank {
                    "${result.title.orEmpty().ifBlank { "Video" }} #$oneBasedPlaylistIndex"
                }

            mapped.add(
                PlaylistEntryUiItem(
                    playlistIndex = oneBasedPlaylistIndex,
                    displayNumber = mapped.size + 1,
                    title = resolvedTitle,
                    durationText = durationLabel,
                    durationSeconds = durationSec,
                    thumbnailUrl = thumbUrl,
                    watchUrl = watchUrl,
                    uploader = entry.uploader ?: entry.channel ?: fallbackUploader,
                )
            )
        }
        return mapped
    }

    private fun resolveEntryWatchUrl(entry: PlaylistEntry, isYouTubePlaylist: Boolean): String? {
        val raw = entry.url?.trim()?.takeIf { it.isNotEmpty() }
        if (raw != null && (raw.startsWith("http://") || raw.startsWith("https://"))) {
            return raw
        }
        val entryId = entry.id?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val isYouTubeEntry =
            entry.ieKey?.contains("Youtube", ignoreCase = true) == true || isYouTubePlaylist
        return if (isYouTubeEntry) {
            "https://www.youtube.com/watch?v=$entryId"
        } else {
            null
        }
    }

    private fun resolveEntryThumbnailUrl(entry: PlaylistEntry, isYouTubePlaylist: Boolean): String? =
        entry.resolveBestThumbnailUrl(isYouTubePlaylist).ifBlank { null }
}
