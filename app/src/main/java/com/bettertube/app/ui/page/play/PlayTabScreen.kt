package com.bettertube.app.ui.page.play

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.bettertube.app.R
import com.bettertube.app.database.objects.DownloadedVideoInfo
import com.bettertube.app.download.Task
import com.bettertube.app.ui.components.BetterTubeMascot
import com.bettertube.app.ui.components.MascotPose
import com.bettertube.app.ui.components.PaperclipCard
import com.bettertube.app.ui.components.PrimaryButton
import com.bettertube.app.ui.components.SelectionCircle
import com.bettertube.app.ui.theme.BetterTubeTheme
import com.bettertube.app.ui.theme.betterTubeColors
import com.bettertube.app.util.DownloadUtil
import com.bettertube.app.util.FileUtil
import com.bettertube.app.util.LocalVideoThumbKey
import com.bettertube.app.util.MediaItemCategory
import com.bettertube.app.util.MediaLibraryActions
import com.bettertube.app.util.VaultMediaStreaming
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.koin.androidx.compose.koinViewModel

@Composable
fun PlayTabScreen(
    modifier: Modifier = Modifier,
    onOpenUrlInBrowser: ((String) -> Unit)? = null,
    onDiscoverAndDownload: () -> Unit = {},
    viewModel: PlayTabViewModel = koinViewModel(),
) {
    val context = LocalContext.current
    val downloadingItems by viewModel.downloadingItems.collectAsStateWithLifecycle()
    val filteredLibraryItems by viewModel.filteredLibraryItems.collectAsStateWithLifecycle()
    val totalLibraryItems by viewModel.allLibraryItems.collectAsStateWithLifecycle()
    val activeFilter by viewModel.activeFilter.collectAsStateWithLifecycle()
    val isSearchExpanded by viewModel.isSearchExpanded.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val isMultiSelectMode by viewModel.isMultiSelectMode.collectAsStateWithLifecycle()
    val selectedItemIds by viewModel.selectedItemIds.collectAsStateWithLifecycle()
    val activeDetailTask by viewModel.activeDetailTask.collectAsStateWithLifecycle()
    val activeActionsItem by viewModel.activeActionsItem.collectAsStateWithLifecycle()
    val renameTarget by viewModel.renameTarget.collectAsStateWithLifecycle()
    val convertingItemId by viewModel.convertingItemId.collectAsStateWithLifecycle()
    val convertingAudioState by viewModel.convertingAudioState.collectAsStateWithLifecycle()
    val isRestoring by viewModel.isRestoring.collectAsStateWithLifecycle()
    var activeViewerItemId by remember { mutableStateOf<Int?>(null) }

    val deleteOriginalLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.StartIntentSenderForResult()
        ) { _ -> }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.rescanLocalFolders(notifyUser = false)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(viewModel) {
        viewModel.rescanLocalFolders()
        viewModel.uiMessages.collect { msg ->
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.pendingDeleteRequests.collect { sender ->
            runCatching {
                deleteOriginalLauncher.launch(IntentSenderRequest.Builder(sender).build())
            }
        }
    }

    if (isMultiSelectMode) {
        BackHandler { viewModel.exitMultiSelectMode() }
    }

    PlayTabContent(
        downloadingItems = downloadingItems,
        libraryItems = filteredLibraryItems,
        totalLibraryCount = totalLibraryItems.size,
        activeFilter = activeFilter,
        isSearchExpanded = isSearchExpanded,
        searchQuery = searchQuery,
        isMultiSelectMode = isMultiSelectMode,
        selectedItemIds = selectedItemIds,
        convertingItemId = convertingItemId,
        convertingAudioState = convertingAudioState,
        isRestoring = isRestoring,
        onDownloadingItemClick = viewModel::openTaskDetail,
        onFilterSelected = viewModel::setFilter,
        onToggleSearch = viewModel::toggleSearchExpanded,
        onSearchQueryChange = viewModel::onSearchQueryChanged,
        onEnterMultiSelect = viewModel::enterMultiSelectMode,
        onExitMultiSelect = viewModel::exitMultiSelectMode,
        onToggleSelectAll = viewModel::toggleSelectAllVisible,
        onToggleItemSelection = { item -> viewModel.toggleItemSelection(item.info.id) },
        onDeleteSelected = viewModel::deleteSelectedToTrash,
        onRestoreFolderClick = { viewModel.rescanLocalFolders(notifyUser = true) },
        onDiscoverAndDownload = {
            com.bettertube.app.util.telemetry.BetterTubeTelemetry.trackFeatureUsed(
                "play_empty_discover",
                surface = "play",
            )
            onDiscoverAndDownload()
        },
        onResetFilters = {
            com.bettertube.app.util.telemetry.BetterTubeTelemetry.recordFilterReset("play")
            viewModel.resetFiltersAndSearch()
        },
        onLibraryItemClick = { item ->
            activeViewerItemId = item.info.id
        },
        onLibraryItemMoreClick = viewModel::openItemActions,
        modifier = modifier,
    )

    activeViewerItemId?.let { openedId ->
        if (filteredLibraryItems.isNotEmpty()) {
            val viewerItems =
                remember(filteredLibraryItems) {
                    filteredLibraryItems.map { libItem ->
                        com.bettertube.app.ui.components.MediaViewerItem(
                            id = "play_${libItem.info.id}",
                            mediaPath = libItem.info.videoPath,
                            title = libItem.info.videoTitle,
                            subtitle = libItem.info.videoAuthor.takeIf { it.isNotBlank() },
                            category = libItem.category,
                            thumbnailUrl = libItem.info.thumbnailUrl.takeIf { it.isNotBlank() },
                        )
                    }
                }
            val startIndex =
                filteredLibraryItems.indexOfFirst { it.info.id == openedId }.coerceAtLeast(0)
            com.bettertube.app.ui.components.InternalMediaViewerDialog(
                items = viewerItems,
                initialIndex = startIndex,
                autoPlayInitialItem = true,
                onDismiss = { activeViewerItemId = null },
            )
        } else {
            activeViewerItemId = null
        }
    }

    activeDetailTask?.let { taskItem ->
        DownloadTaskDetailSheet(
            item = taskItem,
            onPauseResume = viewModel::togglePauseResume,
            onCancelTask = viewModel::cancelAndRemoveTask,
            onOpenInBrowser =
                onOpenUrlInBrowser?.let { opener ->
                    { browserUrl ->
                        viewModel.dismissTaskDetail()
                        opener(browserUrl)
                    }
                },
            onDismiss = viewModel::dismissTaskDetail,
        )
    }

    activeActionsItem?.let { libraryItem ->
        ItemActionsSheet(
            item = libraryItem,
            onOpenUrl = { url ->
                runCatching {
                    val intent =
                        Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                    context.startActivity(intent)
                }
            },
            onRename = viewModel::openRenameDialog,
            onLockIntoVault = viewModel::lockIntoVault,
            onConvertToAudio = viewModel::convertToAudio,
            onShare = { item ->
                val shareIntent =
                    FileUtil.createIntentForSharingFile(
                        path = item.info.videoPath,
                        hintTitle = item.info.videoTitle,
                        hintQualityTag = item.qualityTag,
                    )
                if (shareIntent != null) {
                    val chooser =
                        Intent.createChooser(
                            shareIntent,
                            context.getString(R.string.play_action_share),
                        )
                    context.startActivity(chooser)
                } else {
                    Toast.makeText(
                            context,
                            context.getString(R.string.file_unavailable),
                            Toast.LENGTH_SHORT,
                        )
                        .show()
                }
                viewModel.dismissItemActions()
            },
            onDeleteFile = viewModel::deleteItemToTrash,
            onDismiss = viewModel::dismissItemActions,
        )
    }

    renameTarget?.let { target ->
        RenameFileDialog(
            initialTitle = target.info.videoTitle,
            onConfirm = { updatedName -> viewModel.confirmRename(target, updatedName) },
            onDismiss = viewModel::dismissRenameDialog,
        )
    }
}

@Composable
internal fun PlayTabContent(
    downloadingItems: List<DownloadingUiItem>,
    libraryItems: List<PlayLibraryItem>,
    totalLibraryCount: Int,
    activeFilter: LibraryMediaFilter,
    isSearchExpanded: Boolean,
    searchQuery: String,
    isMultiSelectMode: Boolean,
    selectedItemIds: Set<Int>,
    convertingItemId: Int?,
    convertingAudioState: ConvertingAudioState? = null,
    isRestoring: Boolean = false,
    onDownloadingItemClick: (DownloadingUiItem) -> Unit,
    onFilterSelected: (LibraryMediaFilter) -> Unit,
    onToggleSearch: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onEnterMultiSelect: () -> Unit,
    onExitMultiSelect: () -> Unit,
    onToggleSelectAll: () -> Unit,
    onToggleItemSelection: (PlayLibraryItem) -> Unit,
    onDeleteSelected: () -> Unit,
    onRestoreFolderClick: () -> Unit = {},
    onDiscoverAndDownload: () -> Unit = {},
    onResetFilters: () -> Unit = {},
    onLibraryItemClick: (PlayLibraryItem) -> Unit,
    onLibraryItemMoreClick: (PlayLibraryItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .padding(top = 12.dp)
    ) {
        if (isRestoring) {
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.betterTubeColors.surfaceCard)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                LinearProgressIndicator(
                    modifier = Modifier.weight(1f).height(3.dp),
                    color = MaterialTheme.betterTubeColors.accent,
                    trackColor = MaterialTheme.betterTubeColors.borderSubtle,
                    strokeCap = StrokeCap.Round,
                )
                Text(
                    text = stringResource(R.string.play_restore_scanning),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val emptyStateFraction =
                if (downloadingItems.isEmpty() && !isSearchExpanded) 0.72f else 0.52f
            // Never shrink the empty state below the space its actions need, otherwise the
            // primary/reset CTA gets clipped on short viewports (lost clicks).
            val emptyStateMinHeight = maxOf(maxHeight * emptyStateFraction, 300.dp)
            LazyColumn(
                modifier = Modifier.fillMaxSize().testTag("play_tab_list"),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                if (!isMultiSelectMode && downloadingItems.isNotEmpty()) {
                    item(key = "downloading_header") {
                        Text(
                            text =
                                stringResource(
                                    R.string.play_downloading_header,
                                    downloadingItems.size,
                                ),
                            style =
                                MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold
                                ),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier =
                                Modifier.fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp)
                                    .testTag("play_downloading_header"),
                        )
                    }

                    items(
                        items = downloadingItems,
                        key = { "dl_${it.task.id}" },
                    ) { item ->
                        DownloadingTaskRow(
                            item = item,
                            onClick = { onDownloadingItemClick(item) },
                        )
                    }
                }

                item(key = "downloaded_header") {
                    if (isMultiSelectMode) {
                        val allVisibleSelected =
                            libraryItems.isNotEmpty() && libraryItems.all { it.info.id in selectedItemIds }
                        MultiSelectHeaderBar(
                            selectedCount = selectedItemIds.size,
                            allSelected = allVisibleSelected,
                            onClose = onExitMultiSelect,
                            onToggleSelectAll = onToggleSelectAll,
                        )
                    } else {
                        DownloadedSectionHeader(
                            activeFilter = activeFilter,
                            isSearchExpanded = isSearchExpanded,
                            canTrash = totalLibraryCount > 0,
                            showPeekingMascot = downloadingItems.isEmpty(),
                            onFilterSelected = onFilterSelected,
                            onEnterMultiSelect = onEnterMultiSelect,
                            onToggleSearch = onToggleSearch,
                        )
                    }
                }

                if (!isMultiSelectMode && convertingAudioState != null) {
                    item(key = "converting_audio_row") {
                        ConvertingAudioProgressRow(state = convertingAudioState)
                    }
                }

                if (!isMultiSelectMode && isSearchExpanded) {
                    item(key = "library_search_bar") {
                        LibrarySearchField(
                            query = searchQuery,
                            onQueryChange = onSearchQueryChange,
                            onClearOrClose = {
                                if (searchQuery.isNotEmpty()) onSearchQueryChange("")
                                else onToggleSearch()
                            },
                        )
                    }
                }

                if (libraryItems.isEmpty() && convertingAudioState == null) {
                    item(key = "library_empty_state") {
                        Box(
                            modifier =
                                Modifier.fillMaxWidth().heightIn(min = emptyStateMinHeight),
                            contentAlignment = Alignment.Center,
                        ) {
                            LibraryEmptyState(
                                isFilteredOrSearching =
                                    activeFilter != LibraryMediaFilter.All ||
                                        (isSearchExpanded && searchQuery.isNotBlank()),
                                isRestoring = isRestoring,
                                onRestoreFolderClick = onRestoreFolderClick,
                                onDiscoverAndDownload = onDiscoverAndDownload,
                                onResetFilters = onResetFilters,
                            )
                        }
                    }
                } else {
                    items(
                        items = libraryItems,
                        key = { "lib_${it.info.id}" },
                    ) { item ->
                        val isSelected = item.info.id in selectedItemIds
                        val isQueryActive = isSearchExpanded && searchQuery.isNotBlank()
                        DownloadedLibraryRow(
                            item = item,
                            isMultiSelectMode = isMultiSelectMode,
                            isSelected = isSelected,
                            isSearchHighlighted = isQueryActive,
                            onClick = {
                                if (isMultiSelectMode) onToggleItemSelection(item)
                                else onLibraryItemClick(item)
                            },
                            onMoreClick = { onLibraryItemMoreClick(item) },
                        )
                    }
                }
            }
        }

        if (isMultiSelectMode) {
            Column(
                modifier =
                    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background),
            ) {
                HorizontalDivider(
                    thickness = 1.dp,
                    color = MaterialTheme.betterTubeColors.borderSubtle,
                )
                PrimaryButton(
                    text = stringResource(R.string.play_delete_selected, selectedItemIds.size),
                    onClick = onDeleteSelected,
                    enabled = selectedItemIds.isNotEmpty(),
                    leadingIcon = Icons.Outlined.Delete,
                    testTag = "play_delete_selected_button",
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        }
    }
}

@Composable
private fun DownloadingTaskRow(
    item: DownloadingUiItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.betterTubeColors.surfaceCard,
        border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
        tonalElevation = 0.dp,
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .testTag("downloading_row_${item.task.id}"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val context = LocalContext.current
            val imageLoader = remember(context) { VaultMediaStreaming.getVaultImageLoader(context) }

            Box(
                modifier =
                    Modifier.size(width = 72.dp, height = 52.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.betterTubeColors.surfaceElevated),
                contentAlignment = Alignment.Center,
            ) {
                if (!item.thumbnailUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = item.thumbnailUrl,
                        imageLoader = imageLoader,
                        contentDescription = stringResource(R.string.cd_video_thumbnail),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Box(
                    modifier =
                        Modifier.size(28.dp)
                            .clip(RoundedCornerShape(50))
                            .background(MaterialTheme.betterTubeColors.badgeOverlay),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PlayCircle,
                        contentDescription = stringResource(R.string.cd_video_thumbnail),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style =
                        MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.SemiBold
                        ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(8.dp))
                val progressColor =
                    when (item.status) {
                        DownloadingTaskStatus.Failed -> MaterialTheme.colorScheme.error
                        DownloadingTaskStatus.Paused -> MaterialTheme.betterTubeColors.warningOrange
                        else -> MaterialTheme.betterTubeColors.accent
                    }
                if (item.progress < 0f) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().height(4.dp),
                        color = progressColor,
                        trackColor = MaterialTheme.betterTubeColors.borderSubtle,
                        strokeCap = StrokeCap.Round,
                    )
                } else {
                    LinearProgressIndicator(
                        progress = { item.progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(4.dp),
                        color = progressColor,
                        trackColor = MaterialTheme.betterTubeColors.borderSubtle,
                        strokeCap = StrokeCap.Round,
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = item.speedText.orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color =
                            when (item.status) {
                                DownloadingTaskStatus.Running -> MaterialTheme.betterTubeColors.accent
                                DownloadingTaskStatus.Failed -> MaterialTheme.colorScheme.error
                                DownloadingTaskStatus.Paused ->
                                    MaterialTheme.betterTubeColors.warningOrange
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        maxLines = 1,
                    )
                    Text(
                        text = item.percentText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                if (item.status == DownloadingTaskStatus.Failed && !item.errorMessage.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = item.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("downloading_error_${item.task.id}"),
                    )
                }
            }

            IconButton(
                onClick = onClick,
                modifier = Modifier.testTag("downloading_chevron_${item.task.id}"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = stringResource(R.string.cd_chevron_right),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun DownloadedSectionHeader(
    activeFilter: LibraryMediaFilter,
    isSearchExpanded: Boolean,
    canTrash: Boolean,
    @Suppress("UNUSED_PARAMETER") showPeekingMascot: Boolean,
    onFilterSelected: (LibraryMediaFilter) -> Unit,
    onEnterMultiSelect: () -> Unit,
    onToggleSearch: () -> Unit,
) {
    var filterMenuExpanded by remember { mutableStateOf(false) }

    Row(
        modifier =
            Modifier.fillMaxWidth()
                .padding(start = 16.dp, end = 6.dp, top = 4.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.play_downloaded_header),
            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )

        Box {
            IconButton(
                onClick = { filterMenuExpanded = true },
                modifier = Modifier.testTag("play_filter_button"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.FilterList,
                    contentDescription = stringResource(R.string.cd_filter),
                    tint =
                        if (activeFilter != LibraryMediaFilter.All || filterMenuExpanded) {
                            MaterialTheme.betterTubeColors.accent
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    modifier = Modifier.size(22.dp),
                )
            }

            DropdownMenu(
                expanded = filterMenuExpanded,
                onDismissRequest = { filterMenuExpanded = false },
                containerColor = MaterialTheme.betterTubeColors.surfaceElevated,
                border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
                shape = RoundedCornerShape(16.dp),
            ) {
                FilterDropdownOption(
                    label = stringResource(R.string.play_filter_all),
                    icon = Icons.Outlined.VideoLibrary,
                    selected = activeFilter == LibraryMediaFilter.All,
                    testTag = "play_filter_all",
                    onClick = {
                        filterMenuExpanded = false
                        onFilterSelected(LibraryMediaFilter.All)
                    },
                )
                FilterDropdownOption(
                    label = stringResource(R.string.play_filter_music),
                    icon = Icons.Outlined.MusicNote,
                    selected = activeFilter == LibraryMediaFilter.MusicOnly,
                    testTag = "play_filter_music",
                    onClick = {
                        filterMenuExpanded = false
                        onFilterSelected(LibraryMediaFilter.MusicOnly)
                    },
                )
                FilterDropdownOption(
                    label = stringResource(R.string.play_filter_video),
                    icon = Icons.Outlined.PlayCircle,
                    selected = activeFilter == LibraryMediaFilter.VideoOnly,
                    testTag = "play_filter_video",
                    onClick = {
                        filterMenuExpanded = false
                        onFilterSelected(LibraryMediaFilter.VideoOnly)
                    },
                )
                FilterDropdownOption(
                    label = stringResource(R.string.play_filter_picture),
                    icon = Icons.Outlined.Image,
                    selected = activeFilter == LibraryMediaFilter.PictureEtc,
                    testTag = "play_filter_picture",
                    onClick = {
                        filterMenuExpanded = false
                        onFilterSelected(LibraryMediaFilter.PictureEtc)
                    },
                )
            }
        }

        IconButton(
            onClick = onEnterMultiSelect,
            enabled = canTrash,
            modifier = Modifier.testTag("play_trash_mode_button"),
        ) {
            Icon(
                imageVector = Icons.Outlined.Delete,
                contentDescription = stringResource(R.string.cd_trash_mode),
                tint =
                    if (canTrash) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier.size(22.dp),
            )
        }

        IconButton(
            onClick = onToggleSearch,
            modifier = Modifier.testTag("play_search_toggle_button"),
        ) {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = stringResource(R.string.cd_search_button),
                tint =
                    if (isSearchExpanded) MaterialTheme.betterTubeColors.accent
                    else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun ConvertingAudioProgressRow(
    state: ConvertingAudioState,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val imageLoader = remember(context) { VaultMediaStreaming.getVaultImageLoader(context) }
    val thumbModel: Any? =
        remember(state.thumbnailUrl, state.videoPath) {
            state.thumbnailUrl?.takeIf { it.isNotBlank() }
                ?: state.videoPath.takeIf { it.isNotBlank() }?.let { LocalVideoThumbKey(it) }
        }
    val pct = (state.progress.coerceIn(0f, 1f) * 100f)

    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 10.dp)
                .testTag("play_converting_row"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // SnapTube-style rounded square with vinyl disc overlay around thumbnail
        Box(
            modifier =
                Modifier.size(84.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.betterTubeColors.surfaceCard),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier =
                    Modifier.size(72.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.betterTubeColors.surfaceElevated),
                contentAlignment = Alignment.Center,
            ) {
                if (thumbModel != null) {
                    AsyncImage(
                        model = thumbModel,
                        imageLoader = imageLoader,
                        contentDescription = stringResource(R.string.cd_video_thumbnail),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(44.dp).clip(CircleShape),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.MusicNote,
                        contentDescription = null,
                        tint = MaterialTheme.betterTubeColors.accent,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = state.title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { state.progress.coerceIn(0.02f, 1f) },
                modifier = Modifier.fillMaxWidth().height(3.dp),
                color = MaterialTheme.betterTubeColors.accent,
                trackColor = MaterialTheme.betterTubeColors.borderSubtle,
                strokeCap = StrokeCap.Round,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.play_converting_label),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.play_converting_percent, pct),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("play_converting_percent"),
                )
            }
        }

        Box(
            modifier = Modifier.size(48.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Outlined.SwapHoriz,
                contentDescription = stringResource(R.string.play_converting_label),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun HeaderActionSquircle(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    active: Boolean,
    enabled: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val containerColor =
        when {
            active -> MaterialTheme.betterTubeColors.accent
            else -> MaterialTheme.betterTubeColors.surfaceCard
        }
    val iconTint =
        when {
            active -> MaterialTheme.betterTubeColors.onAccent
            !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
            else -> MaterialTheme.colorScheme.onSurface
        }
    val border =
        if (active) null
        else BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle)

    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        border = border,
        tonalElevation = 0.dp,
        modifier = modifier.heightIn(min = 48.dp).testTag(testTag),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = iconTint,
                modifier = Modifier.size(21.dp),
            )
        }
    }
}

@Composable
private fun FilterDropdownOption(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
) {
    val contentColor =
        if (selected) MaterialTheme.betterTubeColors.onAccent
        else MaterialTheme.colorScheme.onSurface

    DropdownMenuItem(
        text = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = label,
                    style =
                        MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        ),
                    color = contentColor,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
        },
        trailingIcon =
            if (selected) {
                {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = stringResource(R.string.cd_selected),
                        tint = MaterialTheme.betterTubeColors.onAccent,
                        modifier = Modifier.size(18.dp),
                    )
                }
            } else null,
        onClick = onClick,
        modifier =
            Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(
                    if (selected) MaterialTheme.betterTubeColors.accent else Color.Transparent
                )
                .testTag(testTag),
    )
}

@Composable
private fun MultiSelectHeaderBar(
    selectedCount: Int,
    allSelected: Boolean,
    onClose: () -> Unit,
    onToggleSelectAll: () -> Unit,
) {
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp)
                .testTag("play_multiselect_header"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = onClose,
            modifier = Modifier.testTag("play_multiselect_close"),
        ) {
            Icon(
                imageVector = Icons.Outlined.Close,
                contentDescription = stringResource(R.string.cd_close),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }

        Text(
            text = stringResource(R.string.play_select_files_title, selectedCount),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
        )

        Box(
            modifier =
                Modifier.size(48.dp)
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onToggleSelectAll)
                    .testTag("play_multiselect_select_all"),
            contentAlignment = Alignment.Center,
        ) {
            SelectionCircle(selected = allSelected)
        }
    }
}

@Composable
private fun LibrarySearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onClearOrClose: () -> Unit,
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    var isFocused by remember { mutableStateOf(false) }
    val activeBorder = isFocused || query.isNotBlank()

    Surface(
        modifier =
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.betterTubeColors.surfaceCard,
        border =
            BorderStroke(
                width = if (activeBorder) 1.5.dp else 1.dp,
                color =
                    if (activeBorder) MaterialTheme.betterTubeColors.accent
                    else MaterialTheme.betterTubeColors.borderSubtle,
            ),
    ) {
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = stringResource(R.string.cd_search_button),
                tint =
                    if (activeBorder) MaterialTheme.betterTubeColors.accent
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Box(modifier = Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text(
                        text = stringResource(R.string.play_search_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle =
                        MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                    cursorBrush = SolidColor(MaterialTheme.betterTubeColors.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions =
                        KeyboardActions(onSearch = { keyboardController?.hide() }),
                    modifier =
                        Modifier.fillMaxWidth()
                            .onFocusChanged { isFocused = it.isFocused }
                            .testTag("play_search_input"),
                )
            }
            IconButton(
                onClick = onClearOrClose,
                modifier = Modifier.testTag("play_search_clear"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = stringResource(R.string.cd_close),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun DownloadedLibraryRow(
    item: PlayLibraryItem,
    isMultiSelectMode: Boolean,
    isSelected: Boolean,
    isSearchHighlighted: Boolean,
    onClick: () -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rowBg =
        if (isSearchHighlighted || isSelected) {
            MaterialTheme.betterTubeColors.surfaceCard
        } else {
            Color.Transparent
        }
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .background(rowBg)
                .clickable(onClick = onClick)
                .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)
                .testTag("play_library_row_${item.info.id}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isMultiSelectMode) {
            SelectionCircle(selected = isSelected)
            Spacer(modifier = Modifier.width(12.dp))
        }

        val context = LocalContext.current
        val imageLoader = remember(context) { VaultMediaStreaming.getVaultImageLoader(context) }
        val resolvedThumbModel: Any? by
            produceState<Any?>(
                initialValue =
                    item.info.thumbnailUrl.takeIf { it.isNotBlank() }
                        ?: item.info.videoPath.trim().takeIf {
                            item.category == MediaItemCategory.Video && it.isNotBlank()
                        }?.let { LocalVideoThumbKey(it) },
                key1 = item.info.thumbnailUrl,
                key2 = item.info.videoPath,
                key3 = item.category,
            ) {
                value =
                    withContext(Dispatchers.IO) {
                        val remoteUrl = item.info.thumbnailUrl.takeIf { it.isNotBlank() }
                        val localPath = item.info.videoPath.trim()
                        val localFile =
                            localPath.takeIf { it.isNotBlank() }?.let { p ->
                                if (p.startsWith("content://")) Uri.parse(p) else File(p)
                            }
                        when (item.category) {
                            MediaItemCategory.Picture -> {
                                if (
                                    localFile != null &&
                                        ((localFile is File && localFile.exists()) || localFile is Uri)
                                ) {
                                    localFile
                                } else {
                                    remoteUrl
                                }
                            }
                            MediaItemCategory.Video -> {
                                val videoKey =
                                    localPath.takeIf { it.isNotBlank() }?.let { LocalVideoThumbKey(it) }
                                val localVideoFile =
                                    localPath.takeIf { it.isNotBlank() && !it.startsWith("content://") }
                                        ?.let { File(it) }
                                if (
                                    localVideoFile != null &&
                                        localVideoFile.exists() &&
                                        localVideoFile.length() > 0L
                                ) {
                                    videoKey
                                } else {
                                    remoteUrl ?: videoKey
                                }
                            }
                            MediaItemCategory.Music -> {
                                remoteUrl ?: localFile
                            }
                        }
                    }
            }

        Box(
            modifier =
                Modifier.size(84.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.betterTubeColors.surfaceCard),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector =
                    when (item.category) {
                        MediaItemCategory.Music -> Icons.Outlined.MusicNote
                        MediaItemCategory.Picture -> Icons.Outlined.Image
                        MediaItemCategory.Video -> Icons.Outlined.PlayCircle
                    },
                contentDescription = stringResource(R.string.cd_video_thumbnail),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(28.dp),
            )

            if (resolvedThumbModel != null) {
                AsyncImage(
                    model = resolvedThumbModel,
                    imageLoader = imageLoader,
                    contentDescription = stringResource(R.string.cd_video_thumbnail),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f).padding(end = 4.dp)) {
            MiddleEllipsisTaggedTitle(
                title = item.info.videoTitle,
                qualityTag = item.qualityTag,
            )

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector =
                        when (item.category) {
                            MediaItemCategory.Music -> Icons.Outlined.MusicNote
                            MediaItemCategory.Picture -> Icons.Outlined.Image
                            MediaItemCategory.Video -> Icons.Outlined.PlayCircle
                        },
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )

                val metaParts = buildList {
                    if (item.category != MediaItemCategory.Picture && item.durationSeconds > 0) {
                        add(MediaLibraryActions.formatDurationText(item.durationSeconds))
                    }
                    if (item.fileSizeBytes > 0L) {
                        add(MediaLibraryActions.formatFileSizeText(item.fileSizeBytes))
                    }
                }
                if (metaParts.isNotEmpty()) {
                    Text(
                        text = metaParts.joinToString(separator = "  |  "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (item.hasSubtitles) {
                    Text(
                        text = "|",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Box(
                        modifier =
                            Modifier.clip(RoundedCornerShape(4.dp))
                                .border(
                                    BorderStroke(
                                        width = 1.dp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                    ),
                                    shape = RoundedCornerShape(4.dp),
                                )
                                .padding(horizontal = 4.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.play_cc_badge),
                            style =
                                MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.SemiBold
                                ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        if (!isMultiSelectMode) {
            IconButton(
                onClick = onMoreClick,
                modifier = Modifier.testTag("play_item_more_${item.info.id}"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.MoreVert,
                    contentDescription = stringResource(R.string.cd_more_options),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun MiddleEllipsisTaggedTitle(
    title: String,
    qualityTag: String,
    modifier: Modifier = Modifier,
) {
    val textStyle = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
    val suffix = remember(qualityTag) { if (qualityTag.isNotBlank()) " ($qualityTag)" else "" }
    val fullText = remember(title, suffix) { "$title$suffix" }
    val textMeasurer = rememberTextMeasurer()

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val maxWidthPx = constraints.maxWidth
        val displayText =
            remember(fullText, suffix, maxWidthPx, textStyle) {
                if (maxWidthPx <= 0 || suffix.isEmpty()) {
                    fullText
                } else {
                    val measureConstraints = Constraints(maxWidth = maxWidthPx)
                    val fullLayout =
                        textMeasurer.measure(
                            text = fullText,
                            style = textStyle,
                            maxLines = 2,
                            constraints = measureConstraints,
                        )
                    if (!fullLayout.hasVisualOverflow) {
                        fullText
                    } else {
                        var low = 0
                        var high = title.length
                        var best = "...$suffix"
                        while (low <= high) {
                            val mid = (low + high) / 2
                            val candidate = "${title.take(mid).trimEnd()}...$suffix"
                            val layout =
                                textMeasurer.measure(
                                    text = candidate,
                                    style = textStyle,
                                    maxLines = 2,
                                    constraints = measureConstraints,
                                )
                            if (!layout.hasVisualOverflow) {
                                best = candidate
                                low = mid + 1
                            } else {
                                high = mid - 1
                            }
                        }
                        best
                    }
                }
            }

        Text(
            text = displayText,
            style = textStyle,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun LibraryEmptyState(
    isFilteredOrSearching: Boolean,
    isRestoring: Boolean = false,
    onRestoreFolderClick: () -> Unit = {},
    onDiscoverAndDownload: () -> Unit = {},
    onResetFilters: () -> Unit = {},
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.betterTubeColors.surfaceCard,
        border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier =
                    Modifier.size(56.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.betterTubeColors.surfaceElevated),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector =
                        if (isFilteredOrSearching) Icons.Outlined.Search
                        else Icons.Outlined.VideoLibrary,
                    contentDescription = null,
                    tint = MaterialTheme.betterTubeColors.accent,
                    modifier = Modifier.size(28.dp),
                )
            }
            Text(
                text =
                    stringResource(
                        if (isFilteredOrSearching) R.string.play_search_empty_title
                        else R.string.play_empty_title
                    ),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text =
                    stringResource(
                        if (isFilteredOrSearching) R.string.play_search_empty_subtitle
                        else R.string.play_empty_subtitle
                    ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(6.dp))
            if (isFilteredOrSearching) {
                OutlinedButton(
                    onClick = onResetFilters,
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.accent),
                    colors =
                        ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.betterTubeColors.accent
                        ),
                    modifier =
                        Modifier.heightIn(min = 48.dp).testTag("play_empty_reset_filter_button"),
                ) {
                    Text(
                        text = stringResource(R.string.play_reset_filters_cta),
                        style =
                            MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.SemiBold
                            ),
                    )
                }
            } else {
                PrimaryButton(
                    text = stringResource(R.string.play_empty_discover_cta),
                    onClick = onDiscoverAndDownload,
                    leadingIcon = Icons.Outlined.Search,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "play_empty_discover_button",
                )
                OutlinedButton(
                    onClick = onRestoreFolderClick,
                    enabled = !isRestoring,
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
                    colors =
                        ButtonDefaults.outlinedButtonColors(
                            containerColor = MaterialTheme.betterTubeColors.surfaceElevated,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                    modifier =
                        Modifier.fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("play_empty_restore_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.FolderOpen,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.play_restore_folder_cta),
                        style =
                            MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.SemiBold
                            ),
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun PlayTabScreenPreview() {
    BetterTubeTheme(darkTheme = true) {
        PlayTabContent(
            downloadingItems =
                listOf(
                    DownloadingUiItem(
                        task =
                            Task(
                                url = "https://youtube.com/watch?v=demo1",
                                preferences = DownloadUtil.DownloadPreferences.EMPTY,
                            ),
                        title = "BetterTube Engine Architecture & FFmpeg Pipeline (720P)",
                        thumbnailUrl = null,
                        progress = 0.759f,
                        speedText = "1.4MB/S",
                        percentText = "75.9%",
                        status = DownloadingTaskStatus.Running,
                    )
                ),
            libraryItems =
                listOf(
                    PlayLibraryItem(
                        info =
                            DownloadedVideoInfo(
                                id = 1,
                                videoTitle =
                                    "How to Build a Clean Material 3 Media Downloader Without Trackers or Ads in Kotlin",
                                videoAuthor = "BetterTube Labs",
                                videoUrl = "https://www.youtube.com/watch?v=1",
                                thumbnailUrl = "",
                                videoPath = "/sdcard/Download/BetterTube/video.mp4",
                                extractor = "Youtube",
                                durationSeconds = 307,
                                fileSizeBytes = 12_800_000L,
                                qualityTag = "360P",
                                hasSubtitles = true,
                            ),
                        category = MediaItemCategory.Video,
                        durationSeconds = 307,
                        fileSizeBytes = 12_800_000L,
                        qualityTag = "360P",
                        hasSubtitles = true,
                        domainLabel = "youtube.com",
                    ),
                    PlayLibraryItem(
                        info =
                            DownloadedVideoInfo(
                                id = 2,
                                videoTitle = "Night Drive Synthwave Sessions Vol. 4",
                                videoAuthor = "Horizon Audio",
                                videoUrl = "https://soundcloud.com/demo/track",
                                thumbnailUrl = "",
                                videoPath = "/sdcard/Download/BetterTube/Audio/track.mp3",
                                extractor = "Soundcloud",
                                durationSeconds = 214,
                                fileSizeBytes = 5_200_000L,
                                qualityTag = "MP3",
                                hasSubtitles = false,
                            ),
                        category = MediaItemCategory.Music,
                        durationSeconds = 214,
                        fileSizeBytes = 5_200_000L,
                        qualityTag = "MP3",
                        hasSubtitles = false,
                        domainLabel = "soundcloud.com",
                    ),
                ),
            totalLibraryCount = 2,
            activeFilter = LibraryMediaFilter.All,
            isSearchExpanded = false,
            searchQuery = "",
            isMultiSelectMode = false,
            selectedItemIds = emptySet(),
            convertingItemId = null,
            onDownloadingItemClick = {},
            onFilterSelected = {},
            onToggleSearch = {},
            onSearchQueryChange = {},
            onEnterMultiSelect = {},
            onExitMultiSelect = {},
            onToggleSelectAll = {},
            onToggleItemSelection = {},
            onDeleteSelected = {},
            onLibraryItemClick = {},
            onLibraryItemMoreClick = {},
        )
    }
}
