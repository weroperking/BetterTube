package com.bettertube.app.ui.page.tools

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.bettertube.app.R
import com.bettertube.app.ui.components.BetterPillChip
import com.bettertube.app.ui.components.PrimaryButton
import com.bettertube.app.ui.components.SecondaryPillButton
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
                            .clip(RoundedCornerShape(50))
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
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.betterTubeColors.surfaceCard,
                    border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 28.dp),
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
                                imageVector = Icons.Outlined.RestoreFromTrash,
                                contentDescription = null,
                                tint = MaterialTheme.betterTubeColors.accent,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                        Text(
                            text = stringResource(R.string.recover_empty_title),
                            style =
                                MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold
                                ),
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
                    .background(MaterialTheme.colorScheme.background),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            HorizontalDivider(
                thickness = 1.dp,
                color = MaterialTheme.betterTubeColors.borderSubtle,
            )
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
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
                        shape = RoundedCornerShape(999.dp),
                        border =
                            if (hasSelection) {
                                BorderStroke(
                                    1.dp,
                                    MaterialTheme.colorScheme.error.copy(alpha = 0.35f),
                                )
                            } else {
                                BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle)
                            },
                        colors =
                            ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.betterTubeColors.surfaceElevated,
                                contentColor = MaterialTheme.colorScheme.error,
                                disabledContainerColor =
                                    MaterialTheme.betterTubeColors.disabledContainer,
                                disabledContentColor =
                                    MaterialTheme.betterTubeColors.disabledContent,
                            ),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                        modifier =
                            Modifier.weight(1f)
                                .heightIn(min = 52.dp)
                                .testTag("recover_delete_button"),
                    ) {
                        Text(
                            text = stringResource(R.string.recover_action_delete),
                            style =
                                MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = FontWeight.Bold
                                ),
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
    }

    if (showConfirmPermanentDelete) {
        Dialog(
            onDismissRequest = { showConfirmPermanentDelete = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.betterTubeColors.surfaceCard,
                border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
                tonalElevation = 0.dp,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
            ) {
                Column(modifier = Modifier.padding(horizontal = 22.dp, vertical = 22.dp)) {
                    Text(
                        text = stringResource(R.string.recover_confirm_delete_title),
                        style =
                            MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.Bold
                            ),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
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
                    Spacer(modifier = Modifier.height(22.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        SecondaryPillButton(
                            text = stringResource(R.string.dialog_cancel),
                            onClick = { showConfirmPermanentDelete = false },
                            modifier = Modifier.weight(1f),
                        )
                        Button(
                            onClick = {
                                showConfirmPermanentDelete = false
                                viewModel.permanentlyDeleteSelected()
                            },
                            shape = RoundedCornerShape(999.dp),
                            colors =
                                ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError,
                                ),
                            modifier =
                                Modifier.weight(1f)
                                    .heightIn(min = 52.dp)
                                    .testTag("recover_confirm_permanent_delete"),
                        ) {
                            Text(
                                text = stringResource(R.string.recover_action_delete),
                                style =
                                    MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = FontWeight.Bold
                                    ),
                            )
                        }
                    }
                }
            }
        }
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
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEach { (tab, label) ->
            BetterPillChip(
                label = label,
                selected = activeTab == tab,
                useWhiteSelectedStyle = true,
                onClick = { onSelectTab(tab) },
                modifier =
                    Modifier.minimumInteractiveComponentSize()
                        .testTag("recover_tab_${tab.name.lowercase()}"),
            )
        }
    }
}

@Composable
private fun RecoverDeletedRow(
    item: TrashedUiItem,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.betterTubeColors.surfaceCard,
        border =
            BorderStroke(
                width = if (isSelected) 1.5.dp else 1.dp,
                color =
                    if (isSelected) MaterialTheme.betterTubeColors.accent
                    else MaterialTheme.betterTubeColors.borderSubtle,
            ),
        tonalElevation = 0.dp,
        modifier =
            Modifier.fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 5.dp)
                .testTag("recover_row_${item.info.id}"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SelectionCircle(selected = isSelected)

            Spacer(modifier = Modifier.width(12.dp))

            Box(
                modifier =
                    Modifier.size(width = 72.dp, height = 56.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.betterTubeColors.surfaceElevated),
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
                        modifier = Modifier.size(24.dp),
                    )
                }

                Box(
                    modifier =
                        Modifier.align(Alignment.BottomCenter)
                            .padding(bottom = 4.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(MaterialTheme.betterTubeColors.accent)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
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
                            MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold
                            ),
                        color = MaterialTheme.betterTubeColors.onAccent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.info.videoTitle,
                    style =
                        MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.SemiBold
                        ),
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
                            text = metaParts.joinToString("  •  "),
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
}
