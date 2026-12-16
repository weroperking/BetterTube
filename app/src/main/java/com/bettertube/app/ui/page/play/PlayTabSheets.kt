@file:OptIn(ExperimentalMaterial3Api::class)

package com.bettertube.app.ui.page.play

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.bettertube.app.R
import com.bettertube.app.database.objects.DownloadedVideoInfo
import com.bettertube.app.download.Task
import com.bettertube.app.ui.components.BetterBottomSheet
import com.bettertube.app.ui.components.BugReportChoiceDialog
import com.bettertube.app.ui.components.MascotPose
import com.bettertube.app.ui.components.PrimaryButton
import com.bettertube.app.ui.components.SecondaryPillButton
import com.bettertube.app.ui.theme.BetterTubeTheme
import com.bettertube.app.ui.theme.betterTubeColors
import com.bettertube.app.util.BrokenSiteReportUtil
import com.bettertube.app.util.DownloadUtil
import com.bettertube.app.util.MediaItemCategory

@Composable
fun DownloadTaskDetailSheet(
    item: DownloadingUiItem,
    onPauseResume: (DownloadingUiItem) -> Unit,
    onCancelTask: (DownloadingUiItem) -> Unit,
    onOpenInBrowser: ((String) -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    BetterBottomSheet(
        onDismissRequest = onDismiss,
        mascotPose = MascotPose.GrippingSheet,
    ) {
        DownloadTaskDetailSheetContent(
            item = item,
            onPauseResume = { onPauseResume(item) },
            onCancelTask = { onCancelTask(item) },
            onOpenInBrowser = onOpenInBrowser,
        )
    }
}

@Composable
internal fun DownloadTaskDetailSheetContent(
    item: DownloadingUiItem,
    onPauseResume: () -> Unit,
    onCancelTask: () -> Unit,
    onOpenInBrowser: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val isPausedOrFailed =
        item.status == DownloadingTaskStatus.Paused || item.status == DownloadingTaskStatus.Failed
    var showBugReportDialog by remember { mutableStateOf(false) }
    val rawError = item.rawErrorForReport ?: item.errorMessage.orEmpty()

    if (showBugReportDialog) {
        BugReportChoiceDialog(
            onDismiss = { showBugReportDialog = false },
            failedUrl = item.task.url,
            errorMessage = rawError,
        )
    }

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .padding(bottom = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier =
                Modifier.size(width = 132.dp, height = 78.dp)
                    .clip(RoundedCornerShape(14.dp))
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
            }
            Box(
                modifier =
                    Modifier.size(34.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.betterTubeColors.badgeOverlay),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.PlayCircle,
                    contentDescription = stringResource(R.string.cd_video_thumbnail),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(22.dp),
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = item.title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )

        Spacer(modifier = Modifier.height(14.dp))

        val progressColor =
            when (item.status) {
                DownloadingTaskStatus.Failed -> MaterialTheme.colorScheme.error
                DownloadingTaskStatus.Paused -> MaterialTheme.betterTubeColors.warningOrange
                else -> MaterialTheme.betterTubeColors.accent
            }
        if (item.progress < 0f) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(5.dp),
                color = progressColor,
                trackColor = MaterialTheme.betterTubeColors.borderSubtle,
                strokeCap = StrokeCap.Round,
            )
        } else {
            LinearProgressIndicator(
                progress = { item.progress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(5.dp),
                color = progressColor,
                trackColor = MaterialTheme.betterTubeColors.borderSubtle,
                strokeCap = StrokeCap.Round,
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = item.speedText.orEmpty(),
                style = MaterialTheme.typography.labelSmall,
                color =
                    when (item.status) {
                        DownloadingTaskStatus.Running -> MaterialTheme.betterTubeColors.accent
                        DownloadingTaskStatus.Failed -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
            )
            Text(
                text = item.percentText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (!item.errorMessage.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(12.dp))
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = item.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                )
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SecondaryPillButton(
                text = stringResource(R.string.cancel),
                onClick = onCancelTask,
                leadingIcon = Icons.Outlined.Cancel,
                testTag = "download_detail_cancel_button",
                modifier = Modifier.weight(1f),
            )

            PrimaryButton(
                text =
                    stringResource(
                        if (isPausedOrFailed) R.string.play_resume else R.string.play_pause
                    ),
                onClick = onPauseResume,
                leadingIcon =
                    if (isPausedOrFailed) Icons.Outlined.PlayArrow else Icons.Outlined.Pause,
                testTag = "download_detail_pause_resume_button",
                modifier = Modifier.weight(1f),
            )
        }

        if (item.status == DownloadingTaskStatus.Failed) {
            val rawErr = item.rawErrorForReport ?: item.errorMessage.orEmpty()
            val showBrowserBtn =
                remember(rawErr, onOpenInBrowser) {
                    onOpenInBrowser != null &&
                        (BrokenSiteReportUtil.shouldOfferBrowserFallback(rawErr) ||
                            rawErr.isBlank())
                }
            if (showBrowserBtn && onOpenInBrowser != null) {
                val browserUrl =
                    remember(item.task.url, rawErr) {
                        BrokenSiteReportUtil.suggestedBrowserUrl(item.task.url, rawErr)
                    }
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { onOpenInBrowser(browserUrl) },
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
                            .testTag("download_detail_browser_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Public,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.action_open_in_browser),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedButton(
                onClick = { showBugReportDialog = true },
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
                        .testTag("download_detail_report_button"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.BugReport,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.report_broken_site),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@Composable
fun ItemActionsSheet(
    item: PlayLibraryItem,
    onOpenUrl: (String) -> Unit,
    onRename: (PlayLibraryItem) -> Unit,
    onLockIntoVault: (PlayLibraryItem) -> Unit,
    onConvertToAudio: (PlayLibraryItem) -> Unit,
    onShare: (PlayLibraryItem) -> Unit,
    onDeleteFile: (PlayLibraryItem) -> Unit,
    onDismiss: () -> Unit,
) {
    BetterBottomSheet(onDismissRequest = onDismiss) {
        ItemActionsSheetContent(
            item = item,
            onOpenUrl = { onOpenUrl(item.info.videoUrl) },
            onRename = { onRename(item) },
            onLockIntoVault = { onLockIntoVault(item) },
            onConvertToAudio = { onConvertToAudio(item) },
            onShare = { onShare(item) },
            onDeleteFile = { onDeleteFile(item) },
        )
    }
}

@Composable
internal fun ItemActionsSheetContent(
    item: PlayLibraryItem,
    onOpenUrl: () -> Unit,
    onRename: () -> Unit,
    onLockIntoVault: () -> Unit,
    onConvertToAudio: () -> Unit,
    onShare: () -> Unit,
    onDeleteFile: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp)
    ) {
        Row(
            modifier =
                Modifier.fillMaxWidth().padding(start = 4.dp, end = 0.dp, top = 6.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier =
                    Modifier.size(width = 64.dp, height = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.betterTubeColors.surfaceElevated),
                contentAlignment = Alignment.Center,
            ) {
                val thumbModel = item.info.thumbnailUrl.takeIf { it.isNotBlank() }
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
                                MediaItemCategory.Music -> Icons.Outlined.MusicNote
                                MediaItemCategory.Picture -> Icons.Outlined.Image
                                MediaItemCategory.Video -> Icons.Outlined.PlayCircle
                            },
                        contentDescription = stringResource(R.string.cd_video_thumbnail),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.info.videoTitle,
                    style =
                        MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.domainLabel.isNotBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = item.domainLabel,
                        style =
                            MaterialTheme.typography.bodySmall.copy(
                                textDecoration = TextDecoration.Underline
                            ),
                        color = MaterialTheme.betterTubeColors.link,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier =
                            Modifier.clickable(onClick = onOpenUrl)
                                .testTag("action_sheet_source_link"),
                    )
                }
            }

            IconButton(
                onClick = onRename,
                modifier = Modifier.testTag("action_sheet_rename_button"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Edit,
                    contentDescription = stringResource(R.string.cd_rename),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.betterTubeColors.surfaceElevated,
            border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
            tonalElevation = 0.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                SheetActionRow(
                    icon = Icons.Outlined.Lock,
                    label = stringResource(R.string.play_action_lock_vault),
                    onClick = onLockIntoVault,
                    testTag = "action_lock_vault",
                )

                if (item.category == MediaItemCategory.Video) {
                    HorizontalDivider(
                        thickness = 1.dp,
                        color = MaterialTheme.betterTubeColors.borderSubtle,
                    )
                    SheetActionRow(
                        icon = Icons.Outlined.MusicNote,
                        label = stringResource(R.string.play_action_convert_audio),
                        onClick = onConvertToAudio,
                        testTag = "action_convert_audio",
                    )
                }

                HorizontalDivider(
                    thickness = 1.dp,
                    color = MaterialTheme.betterTubeColors.borderSubtle,
                )

                SheetActionRow(
                    icon = Icons.Outlined.Share,
                    label = stringResource(R.string.play_action_share),
                    onClick = onShare,
                    testTag = "action_share_file",
                )

                HorizontalDivider(
                    thickness = 1.dp,
                    color = MaterialTheme.betterTubeColors.borderSubtle,
                )

                SheetActionRow(
                    icon = Icons.Outlined.Delete,
                    label = stringResource(R.string.play_action_delete_file),
                    onClick = onDeleteFile,
                    testTag = "action_delete_file",
                    isDestructive = true,
                )
            }
        }
    }
}

@Composable
private fun SheetActionRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    testTag: String,
    isDestructive: Boolean = false,
) {
    val contentTint =
        if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface

    Row(
        modifier =
            Modifier.fillMaxWidth()
                .heightIn(min = 54.dp)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentTint,
            modifier = Modifier.size(22.dp),
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
            color = contentTint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun RenameFileDialog(
    initialTitle: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember(initialTitle) { mutableStateOf(initialTitle) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).testTag("rename_dialog"),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.betterTubeColors.surfaceCard,
            border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
            tonalElevation = 0.dp,
        ) {
            Column(modifier = Modifier.padding(horizontal = 22.dp, vertical = 22.dp)) {
                Text(
                    text = stringResource(R.string.play_rename_title),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(16.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    placeholder = {
                        Text(
                            text = stringResource(R.string.play_rename_hint),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    colors =
                        OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.betterTubeColors.accent,
                            unfocusedBorderColor = MaterialTheme.betterTubeColors.borderSubtle,
                            focusedContainerColor = MaterialTheme.betterTubeColors.surfaceElevated,
                            unfocusedContainerColor = MaterialTheme.betterTubeColors.surfaceElevated,
                            focusedTextColor = MaterialTheme.colorScheme.onSurface,
                            unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                            cursorColor = MaterialTheme.betterTubeColors.accent,
                        ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().testTag("rename_text_field"),
                )
                Spacer(modifier = Modifier.height(20.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SecondaryPillButton(
                        text = stringResource(R.string.cancel),
                        onClick = onDismiss,
                        testTag = "rename_cancel_button",
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = { onConfirm(name) },
                        enabled = name.isNotBlank(),
                        shape = RoundedCornerShape(999.dp),
                        colors =
                            ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.betterTubeColors.accent,
                                contentColor = MaterialTheme.betterTubeColors.onAccent,
                                disabledContainerColor =
                                    MaterialTheme.betterTubeColors.disabledContainer,
                                disabledContentColor =
                                    MaterialTheme.betterTubeColors.disabledContent,
                            ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                        modifier =
                            Modifier.weight(1f)
                                .heightIn(min = 52.dp)
                                .testTag("rename_save_button"),
                    ) {
                        Text(
                            text = stringResource(R.string.play_save),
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

@Preview(showBackground = true)
@Composable
private fun DownloadTaskDetailSheetPreview() {
    BetterTubeTheme(darkTheme = true) {
        Surface(color = MaterialTheme.betterTubeColors.surfaceCard) {
            DownloadTaskDetailSheetContent(
                item =
                    DownloadingUiItem(
                        task =
                            Task(
                                url = "https://youtube.com/watch?v=demo",
                                preferences = DownloadUtil.DownloadPreferences.EMPTY,
                            ),
                        title = "BetterTube Engine Architecture Explained (720P)",
                        thumbnailUrl = null,
                        progress = 0.759f,
                        speedText = "1.4MB/S",
                        percentText = "75.9%",
                        status = DownloadingTaskStatus.Running,
                    ),
                onPauseResume = {},
                onCancelTask = {},
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun ItemActionsSheetPreview() {
    BetterTubeTheme(darkTheme = true) {
        Surface(color = MaterialTheme.betterTubeColors.surfaceCard) {
            ItemActionsSheetContent(
                item =
                    PlayLibraryItem(
                        info =
                            DownloadedVideoInfo(
                                id = 1,
                                videoTitle = "Open-source Video Downloader Demo & Benchmark",
                                videoAuthor = "BetterTube Labs",
                                videoUrl = "https://www.youtube.com/watch?v=demo",
                                thumbnailUrl = "",
                                videoPath = "/storage/emulated/0/Download/BetterTube/demo.mp4",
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
                onOpenUrl = {},
                onRename = {},
                onLockIntoVault = {},
                onConvertToAudio = {},
                onShare = {},
                onDeleteFile = {},
            )
        }
    }
}
