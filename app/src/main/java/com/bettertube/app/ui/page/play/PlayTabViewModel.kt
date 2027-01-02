package com.bettertube.app.ui.page.play

import android.content.Context
import android.content.IntentSender
import android.net.Uri
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bettertube.app.R
import com.bettertube.app.database.objects.DownloadedVideoInfo
import com.bettertube.app.download.DownloaderV2
import com.bettertube.app.download.Task
import com.bettertube.app.download.Task.DownloadState
import com.bettertube.app.util.BrokenSiteReportUtil
import com.bettertube.app.util.DatabaseUtil
import com.bettertube.app.util.FastMediaExtractor
import com.bettertube.app.util.LocalMediaMetadata
import com.bettertube.app.util.MediaItemCategory
import com.bettertube.app.util.MediaLibraryActions
import com.bettertube.app.util.MediaLibraryActions.mediaCategory
import com.bettertube.app.util.MediaLibraryRestoreUtil
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

@OptIn(FlowPreview::class)

enum class LibraryMediaFilter {
    All,
    MusicOnly,
    VideoOnly,
    PictureEtc,
}

enum class DownloadingTaskStatus {
    Running,
    FetchingInfo,
    Queued,
    Paused,
    Failed,
}

data class DownloadingUiItem(
    val task: Task,
    val title: String,
    val thumbnailUrl: String?,
    val progress: Float,
    val speedText: String?,
    val percentText: String,
    val status: DownloadingTaskStatus,
    val errorMessage: String? = null,
    val rawErrorForReport: String? = null,
)

data class PlayLibraryItem(
    val info: DownloadedVideoInfo,
    val category: MediaItemCategory,
    val durationSeconds: Int,
    val fileSizeBytes: Long,
    val qualityTag: String,
    val hasSubtitles: Boolean,
    val domainLabel: String,
)

data class ConvertingAudioState(
    val itemId: Int,
    val title: String,
    val thumbnailUrl: String?,
    val videoPath: String,
    val progress: Float,
)

class PlayTabViewModel(
    private val appContext: Context,
    private val downloader: DownloaderV2,
) : ViewModel() {

    private val metadataCache = MutableStateFlow<Map<Int, LocalMediaMetadata>>(emptyMap())
    private val enrichedIds = HashSet<Int>()

    private val _activeFilter = MutableStateFlow(LibraryMediaFilter.All)
    val activeFilter = _activeFilter.asStateFlow()

    private val _isSearchExpanded = MutableStateFlow(false)
    val isSearchExpanded = _isSearchExpanded.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery = _searchQuery.asStateFlow()

    private val _isMultiSelectMode = MutableStateFlow(false)
    val isMultiSelectMode = _isMultiSelectMode.asStateFlow()

    private val _selectedItemIds = MutableStateFlow<Set<Int>>(emptySet())
    val selectedItemIds = _selectedItemIds.asStateFlow()

    private val _activeDetailTaskId = MutableStateFlow<String?>(null)
    private val _activeActionsItemId = MutableStateFlow<Int?>(null)

    private val _renameTarget = MutableStateFlow<PlayLibraryItem?>(null)
    val renameTarget = _renameTarget.asStateFlow()

    private val _convertingItemId = MutableStateFlow<Int?>(null)
    val convertingItemId = _convertingItemId.asStateFlow()

    private val _convertingAudioState = MutableStateFlow<ConvertingAudioState?>(null)
    val convertingAudioState = _convertingAudioState.asStateFlow()

    private val _isRestoring = MutableStateFlow(false)
    val isRestoring = _isRestoring.asStateFlow()

    private val _uiMessages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val uiMessages = _uiMessages.asSharedFlow()

    private val _pendingDeleteRequests = MutableSharedFlow<IntentSender>(extraBufferCapacity = 4)
    val pendingDeleteRequests = _pendingDeleteRequests.asSharedFlow()

    private val _optimisticallyHiddenIds = MutableStateFlow<Set<Int>>(emptySet())

    private val historyFlow = DatabaseUtil.getDownloadHistoryFlow()

    val downloadingItems: StateFlow<List<DownloadingUiItem>> =
        snapshotFlow { downloader.getTaskStateMap().toMap() }
            .conflate()
            .sample(100L)
            .combine(MutableStateFlow(Unit)) { taskMap, _ ->
                taskMap.entries
                    .filter { (_, state) -> state.downloadState !is DownloadState.Completed }
                    .sortedByDescending { (task, _) -> task.timeCreated }
                    .map { (task, state) -> mapTaskToUiItem(task, state) }
            }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val activeDetailTask: StateFlow<DownloadingUiItem?> =
        combine(downloadingItems, _activeDetailTaskId) { items, activeId ->
                activeId?.let { id -> items.firstOrNull { it.task.id == id } }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val allLibraryItems: StateFlow<List<PlayLibraryItem>> =
        combine(historyFlow, metadataCache, _optimisticallyHiddenIds) { history, metaMap, hiddenIds ->
                val deduplicatedHistory =
                    history
                        .filterNot { it.id in hiddenIds }
                        .distinctBy { info ->
                            info.videoPath.ifBlank { "id_${info.id}" }
                        }
                deduplicatedHistory.map { info ->
                    val cached = metaMap[info.id]
                    val cleanTitle = FastMediaExtractor.decodeHtmlEntities(info.videoTitle)
                    val cleanAuthor = FastMediaExtractor.decodeHtmlEntities(info.videoAuthor)
                    val cleanInfo =
                        if (cleanTitle != info.videoTitle || cleanAuthor != info.videoAuthor) {
                            info.copy(videoTitle = cleanTitle, videoAuthor = cleanAuthor)
                        } else {
                            info
                        }
                    PlayLibraryItem(
                        info = cleanInfo,
                        category = cleanInfo.mediaCategory(),
                        durationSeconds =
                            cached?.durationSeconds?.takeIf { it > 0 } ?: cleanInfo.durationSeconds,
                        fileSizeBytes =
                            cached?.fileSizeBytes?.takeIf { it > 0L } ?: cleanInfo.fileSizeBytes,
                        qualityTag =
                            cached?.qualityTag?.takeIf { it.isNotBlank() } ?: cleanInfo.qualityTag,
                        hasSubtitles = cached?.hasSubtitles ?: cleanInfo.hasSubtitles,
                        domainLabel = MediaLibraryActions.extractDomainLabel(cleanInfo.videoUrl),
                    )
                }
            }
            .flowOn(Dispatchers.IO)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch(Dispatchers.IO) {
            historyFlow.collect { history ->
                enqueueMissingMetadataExtraction(history)
            }
        }
    }

    val filteredLibraryItems: StateFlow<List<PlayLibraryItem>> =
        combine(allLibraryItems, _activeFilter, _searchQuery, _isSearchExpanded) {
                items,
                filter,
                query,
                searchExpanded ->
                val byFilter =
                    when (filter) {
                        LibraryMediaFilter.All -> items
                        LibraryMediaFilter.MusicOnly ->
                            items.filter { it.category == MediaItemCategory.Music }
                        LibraryMediaFilter.VideoOnly ->
                            items.filter { it.category == MediaItemCategory.Video }
                        LibraryMediaFilter.PictureEtc ->
                            items.filter { it.category == MediaItemCategory.Picture }
                    }
                val trimmed = if (searchExpanded) query.trim() else ""
                if (trimmed.isEmpty()) {
                    byFilter
                } else {
                    byFilter.filter { item ->
                        item.info.videoTitle.contains(trimmed, ignoreCase = true) ||
                            item.info.videoAuthor.contains(trimmed, ignoreCase = true) ||
                            item.qualityTag.contains(trimmed, ignoreCase = true) ||
                            item.domainLabel.contains(trimmed, ignoreCase = true)
                    }
                }
            }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val activeActionsItem: StateFlow<PlayLibraryItem?> =
        combine(allLibraryItems, _activeActionsItemId) { items, activeId ->
                activeId?.let { id -> items.firstOrNull { it.info.id == id } }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private fun enqueueMissingMetadataExtraction(history: List<DownloadedVideoInfo>) {
        val pending =
            history.filter { info ->
                !enrichedIds.contains(info.id) &&
                    (info.fileSizeBytes <= 0L ||
                        info.durationSeconds <= 0 ||
                        info.qualityTag.isBlank())
            }
        if (pending.isEmpty()) return
        pending.forEach { enrichedIds.add(it.id) }

        viewModelScope.launch(Dispatchers.IO) {
            val semaphore = Semaphore(4)
            val results =
                pending
                    .map { info ->
                        async {
                            semaphore.withPermit {
                                info to MediaLibraryActions.extractLocalMediaMetadata(appContext, info)
                            }
                        }
                    }
                    .awaitAll()
            val extracted = LinkedHashMap<Int, LocalMediaMetadata>(pending.size)
            val updatedRows = mutableListOf<DownloadedVideoInfo>()
            results.forEach { (info, meta) ->
                extracted[info.id] = meta
                if (
                    meta.fileSizeBytes != info.fileSizeBytes ||
                        meta.durationSeconds != info.durationSeconds ||
                        meta.qualityTag != info.qualityTag ||
                        meta.hasSubtitles != info.hasSubtitles
                ) {
                    updatedRows +=
                        info.copy(
                            fileSizeBytes = meta.fileSizeBytes,
                            durationSeconds = meta.durationSeconds,
                            qualityTag = meta.qualityTag,
                            hasSubtitles = meta.hasSubtitles,
                        )
                }
            }
            metadataCache.update { current -> current + extracted }
            if (updatedRows.isNotEmpty()) {
                runCatching { DatabaseUtil.updateInfoList(updatedRows) }
            }
        }
    }

    fun setFilter(filter: LibraryMediaFilter) {
        _activeFilter.value = filter
    }

    fun toggleSearchExpanded() {
        val next = !_isSearchExpanded.value
        _isSearchExpanded.value = next
        if (!next) {
            _searchQuery.value = ""
        }
    }

    fun onSearchQueryChanged(query: String) {
        _searchQuery.value = query
    }

    fun resetFiltersAndSearch() {
        _activeFilter.value = LibraryMediaFilter.All
        _searchQuery.value = ""
        _isSearchExpanded.value = false
    }

    fun enterMultiSelectMode() {
        _isMultiSelectMode.value = true
        _selectedItemIds.value = emptySet()
    }

    fun exitMultiSelectMode() {
        _isMultiSelectMode.value = false
        _selectedItemIds.value = emptySet()
    }

    fun toggleItemSelection(itemId: Int) {
        _selectedItemIds.update { current ->
            if (itemId in current) current - itemId else current + itemId
        }
    }

    fun toggleSelectAllVisible() {
        val visibleIds = filteredLibraryItems.value.map { it.info.id }.toSet()
        if (visibleIds.isEmpty()) return
        _selectedItemIds.update { current ->
            if (visibleIds.all { it in current }) current - visibleIds else current + visibleIds
        }
    }

    fun deleteSelectedToTrash() {
        val selectedIds = _selectedItemIds.value
        if (selectedIds.isEmpty()) return
        val targets = allLibraryItems.value.filter { it.info.id in selectedIds }.map { it.info }
        val targetIds = targets.mapTo(HashSet()) { it.id }
        exitMultiSelectMode()
        _optimisticallyHiddenIds.update { it + targetIds }
        viewModelScope.launch {
            try {
                val movedCount = MediaLibraryActions.moveItemsToTrash(appContext, targets)
                _uiMessages.tryEmit(
                    if (movedCount <= 1) {
                        appContext.getString(R.string.play_moved_to_trash)
                    } else {
                        appContext.getString(R.string.play_moved_items_to_trash, movedCount)
                    }
                )
            } finally {
                _optimisticallyHiddenIds.update { it - targetIds }
            }
        }
    }

    fun openTaskDetail(item: DownloadingUiItem) {
        _activeDetailTaskId.value = item.task.id
    }

    fun dismissTaskDetail() {
        _activeDetailTaskId.value = null
    }

    fun togglePauseResume(item: DownloadingUiItem) {
        when (item.status) {
            DownloadingTaskStatus.Running,
            DownloadingTaskStatus.FetchingInfo,
            DownloadingTaskStatus.Queued -> downloader.cancel(item.task)
            DownloadingTaskStatus.Paused,
            DownloadingTaskStatus.Failed -> downloader.restart(item.task)
        }
    }

    fun cancelAndRemoveTask(item: DownloadingUiItem) {
        downloader.cancelAndRemove(item.task)
        if (_activeDetailTaskId.value == item.task.id) {
            _activeDetailTaskId.value = null
        }
    }

    fun openItemActions(item: PlayLibraryItem) {
        _activeActionsItemId.value = item.info.id
    }

    fun dismissItemActions() {
        _activeActionsItemId.value = null
    }

    fun openRenameDialog(item: PlayLibraryItem) {
        _activeActionsItemId.value = null
        _renameTarget.value = item
    }

    fun dismissRenameDialog() {
        _renameTarget.value = null
    }

    fun confirmRename(item: PlayLibraryItem, newName: String) {
        _renameTarget.value = null
        viewModelScope.launch {
            MediaLibraryActions.renameDownloadedItem(appContext, item.info, newName).onFailure {
                _uiMessages.tryEmit(appContext.getString(R.string.play_rename_failed))
            }
        }
    }

    fun lockIntoVault(item: PlayLibraryItem) {
        _activeActionsItemId.value = null
        val targetId = item.info.id
        _optimisticallyHiddenIds.update { it + targetId }
        viewModelScope.launch {
            try {
                val outcome = MediaLibraryActions.moveItemToVault(appContext, item.info)
                _uiMessages.tryEmit(appContext.getString(R.string.play_moved_to_vault))
                val pendingUri = outcome.pendingDeleteUri
                if (pendingUri != null) {
                    MediaLibraryActions.createMediaStoreDeleteIntentSender(
                        appContext,
                        listOf(pendingUri),
                    )?.let { sender -> _pendingDeleteRequests.tryEmit(sender) }
                }
            } finally {
                _optimisticallyHiddenIds.update { it - targetId }
            }
        }
    }

    fun convertToAudio(item: PlayLibraryItem) {
        if (_convertingItemId.value != null) return
        _activeActionsItemId.value = null
        _convertingItemId.value = item.info.id
        _convertingAudioState.value =
            ConvertingAudioState(
                itemId = item.info.id,
                title = item.info.videoTitle,
                thumbnailUrl = item.info.thumbnailUrl.takeIf { it.isNotBlank() },
                videoPath = item.info.videoPath,
                progress = 0.02f,
            )
        viewModelScope.launch {
            MediaLibraryActions.convertToAudioWithFfmpeg(
                context = appContext,
                item = item.info,
                onProgress = { progress ->
                    _convertingAudioState.update { current ->
                        current?.copy(progress = progress.coerceIn(0f, 1f))
                    }
                },
            )
                .onSuccess {
                    _uiMessages.tryEmit(appContext.getString(R.string.play_converted_to_audio))
                }
                .onFailure {
                    _uiMessages.tryEmit(appContext.getString(R.string.play_convert_audio_failed))
                }
            _convertingAudioState.value = null
            _convertingItemId.value = null
        }
    }

    fun deleteItemToTrash(item: PlayLibraryItem) {
        _activeActionsItemId.value = null
        val targetId = item.info.id
        _optimisticallyHiddenIds.update { it + targetId }
        viewModelScope.launch {
            try {
                MediaLibraryActions.moveItemsToTrash(appContext, listOf(item.info))
                _uiMessages.tryEmit(appContext.getString(R.string.play_moved_to_trash))
            } finally {
                _optimisticallyHiddenIds.update { it - targetId }
            }
        }
    }

    @Volatile
    private var lastAutoRescanAtMs: Long = 0L

    fun rescanLocalFolders(notifyUser: Boolean = false) {
        if (_isRestoring.value) return
        val now = System.currentTimeMillis()
        if (!notifyUser && now - lastAutoRescanAtMs < 30_000L) return
        _isRestoring.value = true
        viewModelScope.launch {
            val res = runCatching { MediaLibraryRestoreUtil.scanAndRestoreExistingMedia(appContext) }.getOrNull()
            lastAutoRescanAtMs = System.currentTimeMillis()
            _isRestoring.value = false
            if (res != null && res.restoredCount > 0) {
                _uiMessages.tryEmit(
                    appContext.resources.getQuantityString(
                        R.plurals.play_restored_items_count,
                        res.restoredCount,
                        res.restoredCount,
                    )
                )
            } else if (notifyUser) {
                _uiMessages.tryEmit(appContext.getString(R.string.play_restore_nothing_new))
            }
        }
    }

    fun restoreFromFolder(treeUri: Uri) {
        if (_isRestoring.value) return
        _isRestoring.value = true
        viewModelScope.launch {
            val res = runCatching { MediaLibraryRestoreUtil.restoreFromTreeUri(appContext, treeUri) }.getOrNull()
            _isRestoring.value = false
            val msg =
                when {
                    res != null && res.restoredCount > 0 ->
                        appContext.resources.getQuantityString(
                            R.plurals.play_restored_items_count,
                            res.restoredCount,
                            res.restoredCount,
                        )
                    else -> appContext.getString(R.string.play_restore_nothing_new)
                }
            _uiMessages.tryEmit(msg)
        }
    }

    private fun mapTaskToUiItem(task: Task, state: Task.State): DownloadingUiItem {
        val rawTitle = state.viewState.title.ifBlank { task.url }
        val displayTitle = FastMediaExtractor.decodeHtmlEntities(rawTitle)
        val thumb = state.viewState.thumbnailUrl
        return when (val dlState = state.downloadState) {
            is DownloadState.Running -> {
                val clamped = if (dlState.progress >= 0f) dlState.progress.coerceIn(0f, 1f) else -1f
                val pct =
                    if (clamped >= 0f) {
                        String.format(Locale.US, "%.1f%%", clamped * 100f)
                    } else {
                        "..."
                    }
                val speed = parseSpeedFromProgressLine(dlState.progressText)
                DownloadingUiItem(
                    task = task,
                    title = displayTitle,
                    thumbnailUrl = thumb,
                    progress = clamped,
                    speedText = speed,
                    percentText = pct,
                    status = DownloadingTaskStatus.Running,
                )
            }
            is DownloadState.FetchingInfo ->
                DownloadingUiItem(
                    task = task,
                    title = displayTitle,
                    thumbnailUrl = thumb,
                    progress = -1f,
                    speedText = appContext.getString(R.string.play_status_fetching),
                    percentText = "...",
                    status = DownloadingTaskStatus.FetchingInfo,
                )
            DownloadState.Idle,
            DownloadState.ReadyWithInfo ->
                DownloadingUiItem(
                    task = task,
                    title = displayTitle,
                    thumbnailUrl = thumb,
                    progress = 0f,
                    speedText = appContext.getString(R.string.play_status_waiting),
                    percentText = "0.0%",
                    status = DownloadingTaskStatus.Queued,
                )
            is DownloadState.Canceled -> {
                val p = (dlState.progress ?: 0f).coerceIn(0f, 1f)
                DownloadingUiItem(
                    task = task,
                    title = displayTitle,
                    thumbnailUrl = thumb,
                    progress = p,
                    speedText = appContext.getString(R.string.play_status_paused),
                    percentText = String.format(Locale.US, "%.1f%%", p * 100f),
                    status = DownloadingTaskStatus.Paused,
                )
            }
            is DownloadState.Error -> {
                val rawError = dlState.throwable.message.orEmpty()
                DownloadingUiItem(
                    task = task,
                    title = displayTitle,
                    thumbnailUrl = thumb,
                    progress = 0f,
                    speedText = appContext.getString(R.string.play_status_failed),
                    percentText = "0.0%",
                    status = DownloadingTaskStatus.Failed,
                    errorMessage =
                        BrokenSiteReportUtil.formatUserFriendlyError(
                            context = appContext,
                            rawMessage = rawError,
                            isDownload = true,
                            url = task.url,
                        ),
                    rawErrorForReport = rawError,
                )
            }
            is DownloadState.Completed ->
                DownloadingUiItem(
                    task = task,
                    title = displayTitle,
                    thumbnailUrl = thumb,
                    progress = 1f,
                    speedText = null,
                    percentText = "100%",
                    status = DownloadingTaskStatus.Running,
                )
        }
    }

    private fun parseSpeedFromProgressLine(line: String): String? {
        if (line.isBlank()) return null
        val match = SPEED_REGEX.find(line) ?: return null
        val numeric = match.groupValues[1].toDoubleOrNull() ?: return null
        val rawUnit = match.groupValues[2].uppercase(Locale.US).replace("IB/S", "B/S")
        val formattedNumber =
            if (numeric >= 100.0) String.format(Locale.US, "%.0f", numeric)
            else String.format(Locale.US, "%.1f", numeric)
        return "$formattedNumber$rawUnit"
    }

    companion object {
        private val SPEED_REGEX =
            Regex("""(\d+(?:\.\d+)?)\s*([KMGTP]?i?B/s)""", RegexOption.IGNORE_CASE)
    }
}
