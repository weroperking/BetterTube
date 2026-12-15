package com.bettertube.app.ui.page.tools

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.bettertube.app.R
import com.bettertube.app.ui.components.PrimaryButton
import com.bettertube.app.ui.components.SelectionCircle
import com.bettertube.app.ui.page.settings.SettingsTopBar
import com.bettertube.app.ui.theme.betterTubeColors
import com.bettertube.app.util.MediaLibraryActions
import com.bettertube.app.util.RecoverItemCategory
import java.io.File
import org.koin.androidx.compose.koinViewModel

@Composable
fun RecoverDeletedScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: RecoverDeletedViewModel = koinViewModel(),
) {
    val context = LocalContext.current
    val activeTab by viewModel.activeTab.collectAsStateWithLifecycle()
    val items by viewModel.filteredItems.collectAsStateWithLifecycle()
    val selectedIds by viewModel.selectedIds.collectAsStateWithLifecycle()
    var showConfirmPermanentDelete by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message ->
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .navigationBarsPadding()
    ) {
        val allVisibleSelected = items.isNotEmpty() && items.all { it.info.id in selectedIds }

        SettingsTopBar(
            title = stringResource(R.string.play_select_files_title, selectedIds.size),
            onNavigateBack = onNavigateBack,
            backTestTag = "recover_back_button",
            trailingContent = {
                Box(
                    modifier =
                        Modifier.size(48.dp)
                            .clickable(enabled = items.isNotEmpty()) {
                                viewModel.toggleSelectAllVisible()
                            }
                            .testTag("recover_select_all_button"),
                    contentAlignment = Alignment.Center,
                ) {
                    SelectionCircle(selected = allVisibleSelected)
                }
            },
        )

        RecoverFilterTabRow(
            activeTab = activeTab,
            onSelectTab = viewModel::selectTab,
        )

        if (items.isEmpty()) {
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.RestoreFromTrash,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(48.dp),
                    )
                    Text(
                        text = stringResource(R.string.recover_empty_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = stringResource(R.string.recover_empty_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth().testTag("recover_items_list"),
                contentPadding = PaddingValues(vertical = 8.dp),
            ) {
                items(items = items, key = { it.info.id }) { item ->
                    val isSelected = item.info.id in selectedIds
                    RecoverDeletedRow(
                        item = item,
                        isSelected = isSelected,
                        onClick = { viewModel.toggleSelection(item.info.id) },
                    )
                }
            }
        }

        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.recover_footer_notice),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(12.dp))
            val hasSelection = selectedIds.isNotEmpty()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Button(
                    onClick = { showConfirmPermanentDelete = true },
                    enabled = hasSelection,
                    shape = RoundedCornerShape(50),
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                            contentColor = MaterialTheme.colorScheme.error,
                            disabledContainerColor = MaterialTheme.betterTubeColors.disabledContainer,
                            disabledContentColor = MaterialTheme.betterTubeColors.disabledContent,
                        ),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                    modifier =
                        Modifier.weight(1f)
                            .heightIn(min = 52.dp)
                            .testTag("recover_delete_button"),
                ) {
                    Text(
                        text = stringResource(R.string.recover_action_delete),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                PrimaryButton(
                    text = stringResource(R.string.recover_action_recover),
                    onClick = viewModel::recoverSelected,
                    enabled = hasSelection,
                    testTag = "recover_restore_button",
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }

    if (showConfirmPermanentDelete) {
        AlertDialog(
            onDismissRequest = { showConfirmPermanentDelete = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Text(
                    text = stringResource(R.string.recover_confirm_delete_title),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            },
            text = {
                Text(
                    text =
                        pluralStringResource(
                            R.plurals.recover_confirm_delete_body_count,
                            selectedIds.size,
                            selectedIds.size,
                        ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            dismissButton = {
                TextButton(onClick = { showConfirmPermanentDelete = false }) {
                    Text(
                        text = stringResource(R.string.dialog_cancel),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmPermanentDelete = false
                        viewModel.permanentlyDeleteSelected()
                    },
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError,
                        ),
                    modifier = Modifier.testTag("recover_confirm_permanent_delete"),
                ) {
                    Text(text = stringResource(R.string.recover_action_delete))
                }
            },
        )
    }
}

@Composable
private fun RecoverFilterTabRow(
    activeTab: RecoverFilterTab,
    onSelectTab: (RecoverFilterTab) -> Unit,
) {
    val tabs =
        listOf(
            RecoverFilterTab.All to stringResource(R.string.recover_tab_all),
            RecoverFilterTab.Video to stringResource(R.string.recover_tab_video),
            RecoverFilterTab.Audio to stringResource(R.string.recover_tab_audio),
            RecoverFilterTab.Photo to stringResource(R.string.recover_tab_photo),
            RecoverFilterTab.Other to stringResource(R.string.recover_tab_other),
        )
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
            tabs.forEach { (tab, label) ->
                val selected = activeTab == tab
                Column(
                    modifier =
                        Modifier.weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .selectable(
                                selected = selected,
                                role = Role.Tab,
                                onClick = { onSelectTab(tab) },
                            )
                            .testTag("recover_tab_${tab.name.lowercase()}"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = label,
                        style =
                            MaterialTheme.typography.titleSmall.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            ),
                        color =
                            if (selected) MaterialTheme.colorScheme.onSurface
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(vertical = 10.dp),
                    )
                    Box(
                        modifier =
                            Modifier.width(24.dp)
                                .height(3.dp)
                                .clip(RoundedCornerShape(50))
                                .background(
                                    if (selected) MaterialTheme.betterTubeColors.accent
                                    else MaterialTheme.colorScheme.background
                                )
                    )
                }
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.betterTubeColors.divider)
    }
}

@Composable
private fun RecoverDeletedRow(
    item: TrashedUiItem,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .testTag("recover_row_${item.info.id}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SelectionCircle(selected = isSelected)

        Spacer(modifier = Modifier.width(12.dp))

        Box(
            modifier =
                Modifier.size(64.dp)
                    .clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            val thumbModel: Any? =
                item.info.thumbnailUrl.takeIf { it.isNotBlank() }?.let { raw ->
                    if (raw.startsWith("http")) raw else File(raw)
                }
                    ?: if (item.category == RecoverItemCategory.Photo) {
                        File(item.info.videoPath)
                    } else null

            if (thumbModel != null) {
                AsyncImage(
                    model = thumbModel,
                    contentDescription = stringResource(R.string.cd_video_thumbnail),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    imageVector =
                        when (item.category) {
                            RecoverItemCategory.Video -> Icons.Outlined.PlayCircle
                            RecoverItemCategory.Audio -> Icons.Outlined.MusicNote
                            RecoverItemCategory.Photo -> Icons.Outlined.Image
                            RecoverItemCategory.Other -> Icons.Outlined.Description
                        },
                    contentDescription = stringResource(R.string.cd_video_thumbnail),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(26.dp),
                )
            }

            Box(
                modifier =
                    Modifier.align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(MaterialTheme.betterTubeColors.badgeOverlay)
                        .padding(vertical = 2.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text =
                        pluralStringResource(
                            R.plurals.recover_days_badge,
                            item.daysSinceDeleted,
                            item.daysSinceDeleted,
                        ),
                    style =
                        MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.betterTubeColors.badgeContent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.info.videoTitle,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector =
                        when (item.category) {
                            RecoverItemCategory.Video -> Icons.Outlined.PlayCircle
                            RecoverItemCategory.Audio -> Icons.Outlined.MusicNote
                            RecoverItemCategory.Photo -> Icons.Outlined.Image
                            RecoverItemCategory.Other -> Icons.Outlined.Description
                        },
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
                val metaParts = buildList {
                    if (
                        item.category != RecoverItemCategory.Photo &&
                            item.category != RecoverItemCategory.Other &&
                            item.durationSeconds > 0
                    ) {
                        add(MediaLibraryActions.formatDurationText(item.durationSeconds))
                    }
                    if (item.fileSizeBytes > 0L) {
                        add(MediaLibraryActions.formatFileSizeText(item.fileSizeBytes))
                    }
                }
                if (metaParts.isNotEmpty()) {
                    Text(
                        text = metaParts.joinToString("  |  "),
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
