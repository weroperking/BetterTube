package com.bettertube.app.ui.page.tools

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bettertube.app.R
import com.bettertube.app.database.objects.DownloadedVideoInfo
import com.bettertube.app.util.DatabaseUtil
import com.bettertube.app.util.LocalMediaMetadata
import com.bettertube.app.util.MediaLibraryActions
import com.bettertube.app.util.MediaLibraryActions.recoverCategory
import com.bettertube.app.util.RecoverItemCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class RecoverFilterTab {
    All,
    Video,
    Audio,
    Photo,
    Other,
}

data class TrashedUiItem(
    val info: DownloadedVideoInfo,
    val category: RecoverItemCategory,
    val daysSinceDeleted: Int,
    val durationSeconds: Int,
    val fileSizeBytes: Long,
)

class RecoverDeletedViewModel(
    private val appContext: Context,
) : ViewModel() {

    private val metadataCache = MutableStateFlow<Map<Int, LocalMediaMetadata>>(emptyMap())
    private val enrichedIds = HashSet<Int>()

    private val _activeTab = MutableStateFlow(RecoverFilterTab.All)
    val activeTab: StateFlow<RecoverFilterTab> = _activeTab.asStateFlow()

    private val _selectedIds = MutableStateFlow<Set<Int>>(emptySet())
    val selectedIds: StateFlow<Set<Int>> = _selectedIds.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages = _messages.asSharedFlow()

    val allTrashedItems: StateFlow<List<TrashedUiItem>> =
        combine(DatabaseUtil.getTrashedItemsFlow(), metadataCache) { items, metaMap ->
                enqueueMissingMetadata(items)
                val now = System.currentTimeMillis()
                items.map { info ->
                    val cached = metaMap[info.id]
                    val deletedAt = info.trashedAtMillis.takeIf { it > 0L } ?: now
                    val days = ((now - deletedAt).coerceAtLeast(0L) / DAY_MILLIS).toInt()
                    TrashedUiItem(
                        info = info,
                        category = info.recoverCategory(),
                        daysSinceDeleted = days,
                        durationSeconds =
                            cached?.durationSeconds?.takeIf { it > 0 } ?: info.durationSeconds,
                        fileSizeBytes =
                            cached?.fileSizeBytes?.takeIf { it > 0L } ?: info.fileSizeBytes,
                    )
                }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val filteredItems: StateFlow<List<TrashedUiItem>> =
        combine(allTrashedItems, _activeTab) { items, tab ->
                when (tab) {
                    RecoverFilterTab.All -> items
                    RecoverFilterTab.Video ->
                        items.filter { it.category == RecoverItemCategory.Video }
                    RecoverFilterTab.Audio ->
                        items.filter { it.category == RecoverItemCategory.Audio }
                    RecoverFilterTab.Photo ->
                        items.filter { it.category == RecoverItemCategory.Photo }
                    RecoverFilterTab.Other ->
                        items.filter { it.category == RecoverItemCategory.Other }
                }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch {
            MediaLibraryActions.purgeExpiredTrash(appContext)
        }
    }

    fun selectTab(tab: RecoverFilterTab) {
        _activeTab.value = tab
    }

    fun toggleSelection(id: Int) {
        _selectedIds.update { current -> if (id in current) current - id else current + id }
    }

    fun toggleSelectAllVisible() {
        val visibleIds = filteredItems.value.map { it.info.id }.toSet()
        if (visibleIds.isEmpty()) return
        _selectedIds.update { current ->
            if (visibleIds.all { it in current }) current - visibleIds else current + visibleIds
        }
    }

    fun recoverSelected() {
        val ids = _selectedIds.value
        if (ids.isEmpty()) return
        val targets = allTrashedItems.value.filter { it.info.id in ids }.map { it.info }
        _selectedIds.value = emptySet()
        viewModelScope.launch {
            val count = MediaLibraryActions.recoverTrashedItems(appContext, targets)
            _messages.tryEmit(
                appContext.resources.getQuantityString(
                    R.plurals.recover_restored_count,
                    count,
                    count,
                )
            )
        }
    }

    fun permanentlyDeleteSelected() {
        val ids = _selectedIds.value
        if (ids.isEmpty()) return
        val targets = allTrashedItems.value.filter { it.info.id in ids }.map { it.info }
        _selectedIds.value = emptySet()
        viewModelScope.launch {
            val count = MediaLibraryActions.permanentlyDeleteTrashedItems(appContext, targets)
            _messages.tryEmit(
                appContext.resources.getQuantityString(
                    R.plurals.recover_deleted_permanently_count,
                    count,
                    count,
                )
            )
        }
    }

    private fun enqueueMissingMetadata(items: List<DownloadedVideoInfo>) {
        val pending =
            items.filter { info ->
                !enrichedIds.contains(info.id) &&
                    (info.fileSizeBytes <= 0L ||
                        (info.recoverCategory() != RecoverItemCategory.Photo &&
                            info.recoverCategory() != RecoverItemCategory.Other &&
                            info.durationSeconds <= 0))
            }
        if (pending.isEmpty()) return
        pending.forEach { enrichedIds.add(it.id) }
        viewModelScope.launch(Dispatchers.IO) {
            val map = LinkedHashMap<Int, LocalMediaMetadata>(pending.size)
            val updates = mutableListOf<DownloadedVideoInfo>()
            pending.forEach { info ->
                val meta = MediaLibraryActions.extractLocalMediaMetadata(appContext, info)
                map[info.id] = meta
                if (
                    meta.fileSizeBytes != info.fileSizeBytes ||
                        meta.durationSeconds != info.durationSeconds
                ) {
                    updates +=
                        info.copy(
                            fileSizeBytes = meta.fileSizeBytes,
                            durationSeconds = meta.durationSeconds,
                        )
                }
            }
            metadataCache.update { it + map }
            if (updates.isNotEmpty()) {
                runCatching { DatabaseUtil.updateInfoList(updates) }
            }
        }
    }

    companion object {
        private const val DAY_MILLIS = 86_400_000L
    }
}
