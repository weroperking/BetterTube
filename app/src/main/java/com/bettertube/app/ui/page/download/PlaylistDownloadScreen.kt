package com.bettertube.app.ui.page.download

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.PlaylistPlay
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.bettertube.app.R
import com.bettertube.app.ui.components.PrimaryButton
import com.bettertube.app.ui.theme.BetterTubeColors
import com.bettertube.app.ui.theme.BetterTubeTheme
import com.bettertube.app.ui.theme.betterTubeColors
import com.bettertube.app.util.PlaylistResult

@Composable
fun PlaylistDownloadScreen(
    state: PlaylistSelectionState,
    onClose: () -> Unit,
    onToggleSelectAll: () -> Unit,
    onToggleItem: (Int) -> Unit,
    onDownloadClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(enabled = !state.showQualitySheet, onBack = onClose)

    Surface(
        modifier = modifier.fillMaxSize().testTag("playlist_download_screen"),
        color = MaterialTheme.colorScheme.background,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier =
                    Modifier.fillMaxSize()
                        .widthIn(max = 720.dp)
                        .align(Alignment.Center)
                        .statusBarsPadding()
            ) {
                PlaylistTopBar(
                    title =
                        if (state.isImportedPlaylist && state.playlistTitle.isNotBlank()) {
                            state.playlistTitle
                        } else {
                            stringResource(R.string.playlist_download_title)
                        },
                    onClose = onClose,
                )

                if (state.isImportedPlaylist) {
                    MetroListSyncHeaderCard(
                        syncStatus = state.syncStatus,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }

                SelectAllRow(
                    allSelected = state.allSelected,
                    enabled = state.items.isNotEmpty(),
                    onClick = onToggleSelectAll,
                )

                if (state.items.isEmpty()) {
                    PlaylistEmptyContent(modifier = Modifier.weight(1f).fillMaxWidth())
                } else {
                    LazyColumn(
                        modifier =
                            Modifier.weight(1f)
                                .fillMaxWidth()
                                .testTag("playlist_items_list"),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(
                            items = state.items,
                            key = { it.playlistIndex },
                            contentType = { "playlist_entry" },
                        ) { item ->
                            val isSelected = item.playlistIndex in state.selectedIndexes
                            PlaylistEntryRow(
                                item = item,
                                selected = isSelected,
                                onClick = { onToggleItem(item.playlistIndex) },
                            )
                        }
                    }
                }

                PlaylistBottomBar(
                    selectedCount = state.selectedCount,
                    onDownloadClick = onDownloadClick,
                )
            }
        }
    }
}

@Composable
private fun PlaylistTopBar(
    title: String,
    onClose: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = onClose,
            modifier = Modifier.testTag("playlist_close_button"),
        ) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = stringResource(R.string.cd_close),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun MetroListSyncHeaderCard(
    syncStatus: PlaylistSyncStatus,
    modifier: Modifier = Modifier,
) {
    val metroListGradient =
        remember {
            Brush.linearGradient(
                colors =
                    listOf(
                        BetterTubeColors.MetroListPink,
                        BetterTubeColors.MetroListMagenta,
                        BetterTubeColors.MetroListViolet,
                        BetterTubeColors.MetroListCyan,
                    )
            )
        }
    val prefix = stringResource(R.string.metrolist_sync_prefix)
    val brand = stringResource(R.string.metrolist_sync_brand)
    val suffix = stringResource(R.string.metrolist_sync_suffix)
    val headlineText =
        remember(prefix, brand, suffix) {
            buildAnnotatedString {
                append(prefix)
                withStyle(
                    SpanStyle(
                        brush = metroListGradient,
                        fontWeight = FontWeight.ExtraBold,
                    )
                ) {
                    append(brand)
                }
                append(suffix)
            }
        }

    Surface(
        modifier =
            modifier
                .fillMaxWidth()
                .border(
                    width = 1.dp,
                    brush =
                        Brush.linearGradient(
                            listOf(
                                BetterTubeColors.MetroListPink.copy(alpha = 0.55f),
                                BetterTubeColors.MetroListPurple.copy(alpha = 0.50f),
                                BetterTubeColors.MetroListCyan.copy(alpha = 0.50f),
                            )
                        ),
                    shape = RoundedCornerShape(18.dp),
                )
                .testTag("metrolist_sync_banner"),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.betterTubeColors.surfaceCard,
        tonalElevation = 0.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(
                text = headlineText,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag("metrolist_sync_headline"),
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = stringResource(R.string.metrolist_sync_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("metrolist_sync_subtitle"),
            )
            val statusText =
                when (syncStatus) {
                    PlaylistSyncStatus.None -> null
                    PlaylistSyncStatus.Connecting ->
                        stringResource(R.string.metrolist_status_connecting)
                    is PlaylistSyncStatus.Connected ->
                        stringResource(R.string.metrolist_status_connected, syncStatus.readyCount)
                    is PlaylistSyncStatus.OfflineFallback ->
                        stringResource(R.string.metrolist_status_offline, syncStatus.trackCount)
                }
            if (!statusText.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                val dotColor =
                    when (syncStatus) {
                        is PlaylistSyncStatus.Connected -> BetterTubeColors.MetroListTeal
                        PlaylistSyncStatus.Connecting -> MaterialTheme.betterTubeColors.accent
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier =
                            Modifier.size(8.dp).clip(CircleShape).background(dotColor)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = statusText,
                        style =
                            MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold
                            ),
                        color = dotColor,
                        modifier = Modifier.testTag("metrolist_sync_status"),
                    )
                }
            }
        }
    }
}

@Composable
private fun SelectAllRow(
    allSelected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.betterTubeColors.surfaceCard,
        border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
        tonalElevation = 0.dp,
        modifier =
            Modifier.fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .toggleable(
                    value = allSelected,
                    enabled = enabled,
                    role = Role.Checkbox,
                    onValueChange = { onClick() },
                )
                .testTag("playlist_select_all_row"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PlaylistSelectionCircle(selected = allSelected)
            Spacer(modifier = Modifier.width(14.dp))
            Text(
                text = stringResource(R.string.playlist_select_all),
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun PlaylistEntryRow(
    item: PlaylistEntryUiItem,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val numberedTitle =
        remember(item.displayNumber, item.title) {
            buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                    append("${item.displayNumber}.\n")
                }
                append(item.title)
            }
        }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.betterTubeColors.surfaceCard,
        border =
            BorderStroke(
                width = if (selected) 1.5.dp else 1.dp,
                color =
                    if (selected) MaterialTheme.betterTubeColors.accent.copy(alpha = 0.72f)
                    else MaterialTheme.betterTubeColors.borderSubtle,
            ),
        tonalElevation = 0.dp,
        modifier =
            Modifier.fillMaxWidth()
                .toggleable(
                    value = selected,
                    role = Role.Checkbox,
                    onValueChange = { onClick() },
                )
                .testTag("playlist_item_${item.playlistIndex}"),
    ) {
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .heightIn(min = 92.dp)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PlaylistSelectionCircle(selected = selected)

            Spacer(modifier = Modifier.width(12.dp))

            Box(
                modifier =
                    Modifier.width(136.dp)
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.betterTubeColors.surfaceElevated),
                contentAlignment = Alignment.Center,
            ) {
                if (!item.thumbnailUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = item.thumbnailUrl,
                        contentDescription = stringResource(R.string.cd_video_thumbnail),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.PlayCircle,
                        contentDescription = stringResource(R.string.cd_video_thumbnail),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(30.dp),
                    )
                }

                if (item.durationText.isNotBlank()) {
                    Box(
                        modifier =
                            Modifier.align(Alignment.BottomEnd)
                                .padding(6.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(MaterialTheme.betterTubeColors.badgeOverlay)
                                .padding(horizontal = 5.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = item.durationText,
                            style =
                                MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.SemiBold
                                ),
                            color = MaterialTheme.betterTubeColors.badgeContent,
                            maxLines = 1,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = numberedTitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = if (item.uploader.isNotBlank()) 2 else 3,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.uploader.isNotBlank()) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = item.uploader,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun PlaylistSelectionCircle(selected: Boolean) {
    val accent = MaterialTheme.betterTubeColors.accent
    val onAccent = MaterialTheme.betterTubeColors.onAccent
    val outline = MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        modifier =
            Modifier.size(24.dp)
                .clip(CircleShape)
                .then(
                    if (selected) {
                        Modifier.background(accent)
                    } else {
                        Modifier.border(width = 1.75.dp, color = outline, shape = CircleShape)
                    }
                ),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = stringResource(R.string.cd_selected),
                tint = onAccent,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun PlaylistEmptyContent(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Outlined.PlaylistPlay,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(56.dp),
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.playlist_empty_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.playlist_empty_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun PlaylistBottomBar(
    selectedCount: Int,
    onDownloadClick: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.background,
        tonalElevation = 0.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
            HorizontalDivider(
                thickness = 1.dp,
                color = MaterialTheme.betterTubeColors.borderSubtle,
            )
            Box(
                modifier =
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)
            ) {
                PrimaryButton(
                    text = stringResource(R.string.playlist_download_count, selectedCount),
                    onClick = onDownloadClick,
                    enabled = selectedCount > 0,
                    leadingIcon = Icons.Filled.Download,
                    testTag = "playlist_download_button",
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun PlaylistDownloadScreenPreview() {
    val sampleItems =
        (1..66).map { index ->
            PlaylistEntryUiItem(
                playlistIndex = index,
                displayNumber = index,
                title = "A1 - Lesson $index | Essential Course Walkthrough & Practice Session",
                durationText = "10:04",
                durationSeconds = 604,
                thumbnailUrl = null,
                watchUrl = "https://www.youtube.com/watch?v=sample$index",
                uploader = "BetterTube Academy",
            )
        }
    BetterTubeTheme(darkTheme = true) {
        PlaylistDownloadScreen(
            state =
                PlaylistSelectionState(
                    playlistUrl = "https://www.youtube.com/playlist?list=PLsample",
                    playlistTitle = "Course Playlist",
                    playlistChannel = "BetterTube Academy",
                    rawResult = PlaylistResult(title = "Course Playlist"),
                    items = sampleItems,
                    selectedIndexes = sampleItems.map { it.playlistIndex }.toSet(),
                ),
            onClose = {},
            onToggleSelectAll = {},
            onToggleItem = {},
            onDownloadClick = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun PlaylistDownloadScreenNoneSelectedPreview() {
    val sampleItems =
        (1..5).map { index ->
            PlaylistEntryUiItem(
                playlistIndex = index,
                displayNumber = index,
                title = "Episode $index - Deep Dive Into Video Formats and Compression",
                durationText = "14:22",
                durationSeconds = 862,
                thumbnailUrl = null,
                watchUrl = "https://www.youtube.com/watch?v=sample$index",
                uploader = "BetterTube Labs",
            )
        }
    BetterTubeTheme(darkTheme = true) {
        PlaylistDownloadScreen(
            state =
                PlaylistSelectionState(
                    playlistUrl = "https://www.youtube.com/playlist?list=PLsample",
                    playlistTitle = "Course Playlist",
                    playlistChannel = "BetterTube Labs",
                    rawResult = PlaylistResult(title = "Course Playlist"),
                    items = sampleItems,
                    selectedIndexes = emptySet(),
                ),
            onClose = {},
            onToggleSelectAll = {},
            onToggleItem = {},
            onDownloadClick = {},
        )
    }
}
