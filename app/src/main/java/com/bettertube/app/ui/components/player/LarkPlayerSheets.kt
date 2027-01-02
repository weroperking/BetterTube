package com.bettertube.app.ui.components.player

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.bettertube.app.R
import com.bettertube.app.ui.components.BetterTubeMascot
import com.bettertube.app.ui.components.MascotPose
import com.bettertube.app.ui.components.MediaViewerItem
import com.bettertube.app.util.LocalVideoThumbKey
import com.bettertube.app.util.MediaItemCategory
import com.bettertube.app.util.VaultMediaStreaming
import java.util.Locale
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LarkSpeedSheet(
    currentSpeed: Float,
    onSpeedSelected: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = LarkPalette.SheetBackground,
        contentColor = Color.White,
        dragHandle = null,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = 24.dp)
                    .testTag("player_speed_sheet"),
        ) {
            SheetChevronHandle(onDismiss = onDismiss)
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                BetterTubeMascot(
                    pose = MascotPose.SmirkBadge,
                    playEntranceChoreography = false,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = stringResource(R.string.player_speed),
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = Color.White,
                )
            }
            LARK_PLAYBACK_SPEEDS.forEach { speed ->
                val isSelected = abs(currentSpeed - speed) < 0.01f
                val valueStr =
                    if (speed == speed.toInt().toFloat()) String.format(Locale.US, "%.1f", speed)
                    else String.format(Locale.US, "%.2f", speed).trimEnd('0').trimEnd('.')
                val label =
                    if (abs(speed - 1.0f) < 0.01f) {
                        stringResource(R.string.player_speed_default_format, valueStr)
                    } else {
                        stringResource(R.string.player_speed_value_format, valueStr)
                    }
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clickable(role = Role.Button) {
                                onSpeedSelected(speed)
                                onDismiss()
                            }
                            .padding(horizontal = 24.dp, vertical = 14.dp)
                            .testTag("speed_option_$speed"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = label,
                        style =
                            MaterialTheme.typography.titleMedium.copy(
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                fontSize = 18.sp,
                            ),
                        color = if (isSelected) LarkPalette.AccentOrange else Color(0xFFE4E4E7),
                    )
                    if (isSelected) {
                        Icon(
                            imageVector = LarkIcons.CheckAccent,
                            contentDescription = null,
                            tint = LarkPalette.AccentOrange,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LarkSleepTimerSheet(
    selectedMinutes: Int,
    playLastOneToEnd: Boolean,
    onSelectMinutes: (Int) -> Unit,
    onToggleEndOfTrack: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showCustomDialog by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = LarkPalette.SheetBackground,
        contentColor = Color.White,
        dragHandle = null,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = 24.dp)
                    .testTag("player_sleep_timer_sheet"),
        ) {
            SheetChevronHandle(onDismiss = onDismiss)
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                BetterTubeMascot(
                    pose = MascotPose.SmirkBadge,
                    playEntranceChoreography = false,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = stringResource(R.string.player_sleep_timer_label),
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = Color.White,
                )
            }

            val turnOffSelected = selectedMinutes == 0 && !playLastOneToEnd
            SleepTimerOptionRow(
                label = stringResource(R.string.player_sleep_turn_off),
                selected = turnOffSelected,
                testTag = "sleep_option_0",
                onClick = {
                    onSelectMinutes(0)
                    onDismiss()
                },
            )

            LARK_SLEEP_MINUTE_OPTIONS.forEach { mins ->
                SleepTimerOptionRow(
                    label = stringResource(R.string.player_sleep_minutes_later, mins),
                    selected = selectedMinutes == mins,
                    testTag = "sleep_option_$mins",
                    onClick = {
                        onSelectMinutes(mins)
                        onDismiss()
                    },
                )
            }

            // Custom > Set row
            val isCustomActive =
                selectedMinutes > 0 && selectedMinutes !in LARK_SLEEP_MINUTE_OPTIONS
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable { showCustomDialog = true }
                        .padding(horizontal = 24.dp, vertical = 14.dp)
                        .testTag("sleep_option_custom"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                    Text(
                        text =
                            if (isCustomActive) {
                                stringResource(R.string.player_sleep_minutes_later, selectedMinutes)
                            } else {
                                stringResource(R.string.player_sleep_custom)
                            },
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp),
                        color = if (isCustomActive) LarkPalette.AccentOrange else Color(0xFFE4E4E7),
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.player_sleep_set),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Icon(
                            imageVector = LarkIcons.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                HorizontalDivider(
                    color = LarkPalette.SheetBorder,
                    thickness = 1.dp,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                )

                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .heightIn(min = 58.dp)
                            .clickable { onToggleEndOfTrack(!playLastOneToEnd) }
                            .padding(horizontal = 24.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.player_sleep_last_one_to_end),
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp),
                        color = Color(0xFFE4E4E7),
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = playLastOneToEnd,
                        onCheckedChange = onToggleEndOfTrack,
                        colors =
                            SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = LarkPalette.AccentOrange,
                                uncheckedThumbColor = Color.White,
                                uncheckedTrackColor = Color(0xFF3A3A3F),
                                uncheckedBorderColor = Color.Transparent,
                            ),
                        modifier = Modifier.testTag("sleep_end_of_track_switch"),
                    )
                }
            }
        }

        if (showCustomDialog) {
            var customText by remember {
                mutableStateOf(if (selectedMinutes > 0) selectedMinutes.toString() else "45")
            }
            AlertDialog(
                onDismissRequest = { showCustomDialog = false },
                containerColor = LarkPalette.SheetBackground,
                titleContentColor = Color.White,
                textContentColor = Color(0xFFE4E4E7),
                title = { Text(stringResource(R.string.player_sleep_custom)) },
                text = {
                    OutlinedTextField(
                        value = customText,
                        onValueChange = { input -> customText = input.filter { it.isDigit() }.take(3) },
                        singleLine = true,
                        label = { Text(stringResource(R.string.player_sleep_minutes_later, 1).replace("1 ", "")) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val mins = customText.toIntOrNull()?.coerceIn(1, 240) ?: 30
                            showCustomDialog = false
                            onSelectMinutes(mins)
                            onDismiss()
                        }
                    ) {
                        Text(stringResource(R.string.player_sleep_set), color = LarkPalette.AccentOrange)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showCustomDialog = false }) {
                        Text(stringResource(R.string.cancel), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
            )
        }
    }

    @Composable
    private fun SleepTimerOptionRow(
        label: String,
        selected: Boolean,
        testTag: String,
        onClick: () -> Unit,
    ) {
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .heightIn(min = 54.dp)
                    .clickable(role = Role.Button, onClick = onClick)
                    .padding(horizontal = 24.dp, vertical = 12.dp)
                    .testTag(testTag),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = label,
                style =
                    MaterialTheme.typography.titleMedium.copy(
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        fontSize = 18.sp,
                    ),
                color = if (selected) LarkPalette.AccentOrange else Color(0xFFE4E4E7),
            )
            if (selected) {
                Icon(
                    imageVector = LarkIcons.CheckAccent,
                    contentDescription = null,
                    tint = LarkPalette.AccentOrange,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LarkQueueSheet(
    allTracks: List<MediaViewerItem>,
    currentIndex: Int,
    isPlaying: Boolean,
    progressFraction: Float,
    repeatMode: PlayerRepeatMode,
    isShuffle: Boolean,
    onTogglePlayPause: () -> Unit,
    onSetRepeatMode: (PlayerRepeatMode) -> Unit,
    onToggleShuffle: () -> Unit,
    onSelectTrack: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val imageLoader = remember(context) { VaultMediaStreaming.getVaultImageLoader(context) }
    val currentItem = allTracks.getOrNull(currentIndex)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = LarkPalette.SheetBackground,
        contentColor = Color.White,
        dragHandle = null,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = 16.dp)
                    .testTag("player_queue_sheet"),
        ) {
            if (currentItem != null) {
                MiniPlayerSheetHeader(
                    item = currentItem,
                    isPlaying = isPlaying,
                    progressFraction = progressFraction,
                    onTogglePlayPause = onTogglePlayPause,
                )
            }

            SheetChevronHandle(onDismiss = onDismiss)

            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    BetterTubeMascot(
                        pose = MascotPose.SmirkBadge,
                        playEntranceChoreography = false,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        text = stringResource(R.string.player_queue_title),
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = Color.White,
                    )
                }
                Text(
                    text = stringResource(R.string.player_queue_count, allTracks.size),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            LazyColumn(
                modifier = Modifier.fillMaxWidth().height(340.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                itemsIndexed(allTracks, key = { idx, item -> "lark_q_${idx}_${item.id}" }) { idx, item ->
                    val isCurrent = idx == currentIndex
                    val thumbModel =
                        remember(item.thumbnailUrl, item.mediaPath) {
                            item.thumbnailUrl?.takeIf { it.isNotBlank() }
                                ?: item.mediaPath.takeIf { it.isNotBlank() }?.let { LocalVideoThumbKey(it) }
                        }
                    Row(
                        modifier =
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onSelectTrack(idx) }
                                .padding(horizontal = 6.dp, vertical = 6.dp)
                                .testTag("queue_item_$idx"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier =
                                Modifier.size(54.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(LarkPalette.SheetSurface),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (thumbModel != null) {
                                AsyncImage(
                                    model = thumbModel,
                                    imageLoader = imageLoader,
                                    contentDescription = item.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                Icon(
                                    imageVector = LarkIcons.MusicClef,
                                    contentDescription = null,
                                    tint = LarkPalette.SoftOrange,
                                )
                            }
                            if (isCurrent) {
                                Box(
                                    modifier =
                                        Modifier.fillMaxSize()
                                            .background(Color.Black.copy(alpha = 0.56f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = LarkIcons.AudioWave,
                                        contentDescription = null,
                                        tint = LarkPalette.AccentOrange,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                style =
                                    MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium
                                    ),
                                color = if (isCurrent) LarkPalette.AccentOrange else Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (item.category == MediaItemCategory.Video) {
                                    Surface(
                                        shape = RoundedCornerShape(4.dp),
                                        color = Color.Transparent,
                                        border = BorderStroke(1.dp, LarkPalette.SheetBorder),
                                    ) {
                                        Text(
                                            text = "MV",
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                                        )
                                    }
                                }
                                Text(
                                    text = item.subtitle?.takeIf { it.isNotBlank() } ?: stringResource(R.string.app_name),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        Icon(
                            imageVector = LarkIcons.DragGrip,
                            contentDescription = null,
                            tint = Color(0xFF71717A),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Bottom 3 mode pills: Repeat One, Repeat All, Shuffle
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                QueueModePill(
                    icon = LarkIcons.RepeatOne,
                    contentDescription = stringResource(R.string.player_repeat_one),
                    selected = repeatMode == PlayerRepeatMode.One,
                    onClick = {
                        onSetRepeatMode(
                            if (repeatMode == PlayerRepeatMode.One) PlayerRepeatMode.Off
                            else PlayerRepeatMode.One
                        )
                    },
                    modifier = Modifier.weight(1f),
                )
                QueueModePill(
                    icon = LarkIcons.RepeatAll,
                    contentDescription = stringResource(R.string.player_repeat_all),
                    selected = repeatMode == PlayerRepeatMode.All,
                    onClick = {
                        onSetRepeatMode(
                            if (repeatMode == PlayerRepeatMode.All) PlayerRepeatMode.Off
                            else PlayerRepeatMode.All
                        )
                    },
                    modifier = Modifier.weight(1f),
                )
                QueueModePill(
                    icon = LarkIcons.Shuffle,
                    contentDescription = stringResource(R.string.player_shuffle),
                    selected = isShuffle,
                    onClick = onToggleShuffle,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun QueueModePill(
    icon: ImageVector,
    contentDescription: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = if (selected) LarkPalette.AccentOrange else LarkPalette.SheetSurface,
        border = if (selected) null else BorderStroke(1.dp, LarkPalette.SheetBorder),
        modifier = modifier.height(48.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (selected) Color.White else Color(0xFFD5D7DC),
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LarkMoreOptionsSheet(
    title: String,
    subtitle: String?,
    thumbnailUrl: String?,
    mediaPath: String,
    isPicture: Boolean,
    isVideoMode: Boolean,
    canSwitchAudioVideo: Boolean,
    canHideToVault: Boolean,
    isPowerSavingDim: Boolean,
    isRemoteStream: Boolean = false,
    onRename: () -> Unit,
    onSwitchAudioVideo: (() -> Unit)?,
    onOpenEqualizer: (() -> Unit)?,
    onShare: () -> Unit,
    onOpenSpeed: (() -> Unit)?,
    onOpenSleepTimer: (() -> Unit)?,
    onTogglePowerSaving: () -> Unit,
    onHideToVault: () -> Unit,
    onOpenExternal: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val imageLoader = remember(context) { VaultMediaStreaming.getVaultImageLoader(context) }
    val resolvedThumb = remember(thumbnailUrl, mediaPath) {
        thumbnailUrl?.takeIf { it.isNotBlank() }
            ?: mediaPath.takeIf { it.isNotBlank() }?.let { LocalVideoThumbKey(it) }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = LarkPalette.SheetBackground,
        contentColor = Color.White,
        dragHandle = null,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 24.dp)
                    .testTag("player_more_sheet"),
        ) {
            SheetChevronHandle(onDismiss = onDismiss)

            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = LarkPalette.SheetSurface,
                    modifier = Modifier.size(50.dp),
                ) {
                    if (resolvedThumb != null) {
                        AsyncImage(
                            model = resolvedThumb,
                            imageLoader = imageLoader,
                            contentDescription = title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Box(contentAlignment = Alignment.Center) {
                            BetterTubeMascot(
                                pose = MascotPose.SmirkBadge,
                                playEntranceChoreography = false,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (!isRemoteStream) {
                    IconButton(
                        onClick = {
                            onDismiss()
                            onRename()
                        },
                        modifier = Modifier.testTag("player_more_rename_button"),
                    ) {
                        Icon(
                            imageVector = LarkIcons.EditPencil,
                            contentDescription = stringResource(R.string.player_rename),
                            tint = Color.White,
                            modifier = Modifier.size(21.dp),
                        )
                    }
                }
            }

            HorizontalDivider(
                color = LarkPalette.SheetBorder,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            )

            if (canSwitchAudioVideo && onSwitchAudioVideo != null) {
                MoreSheetActionRow(
                    icon = if (isVideoMode) LarkIcons.Headphones else LarkIcons.Videocam,
                    label =
                        stringResource(
                            if (isVideoMode) R.string.player_switch_to_audio
                            else R.string.player_back_to_video
                        ),
                    testTag = "player_more_switch_mode_row",
                    onClick = {
                        onDismiss()
                        onSwitchAudioVideo()
                    },
                )
            }

            if (!isPicture && onOpenEqualizer != null) {
                MoreSheetActionRow(
                    icon = LarkIcons.EqualizerBars,
                    label = stringResource(R.string.player_equalizer_title),
                    testTag = "player_more_eq_row",
                    onClick = {
                        onDismiss()
                        onOpenEqualizer()
                    },
                )
            }

            MoreSheetActionRow(
                icon = LarkIcons.ShareModern,
                label = stringResource(R.string.player_share_media),
                testTag = "player_more_share_row",
                onClick = {
                    onDismiss()
                    onShare()
                },
            )

            if (!isPicture && onOpenSpeed != null) {
                MoreSheetActionRow(
                    icon = LarkIcons.SpeedDial,
                    label = stringResource(R.string.player_speed),
                    testTag = "player_more_speed_row",
                    onClick = {
                        onDismiss()
                        onOpenSpeed()
                    },
                )
            }

            if (!isPicture && onOpenSleepTimer != null) {
                MoreSheetActionRow(
                    icon = LarkIcons.TimerClock,
                    label = stringResource(R.string.player_sleep_timer_label),
                    testTag = "player_more_sleep_row",
                    onClick = {
                        onDismiss()
                        onOpenSleepTimer()
                    },
                )
            }

            if (!isPicture) {
                MoreSheetActionRow(
                    icon = LarkIcons.PowerSavingMoon,
                    label = stringResource(R.string.player_power_saving),
                    trailingBadge = if (isPowerSavingDim) "ON" else null,
                    testTag = "player_more_power_saving_row",
                    onClick = {
                        onDismiss()
                        onTogglePowerSaving()
                    },
                )
            }

            if (!isRemoteStream) {
                MoreSheetActionRow(
                    icon = LarkIcons.OpenExternal,
                    label = stringResource(R.string.player_open_external),
                    testTag = "player_more_external_row",
                    onClick = {
                        onDismiss()
                        onOpenExternal()
                    },
                )
            }

            if (canHideToVault && !isRemoteStream) {
                MoreSheetActionRow(
                    icon = LarkIcons.HideVaultEye,
                    label = stringResource(R.string.player_hide_to_vault),
                    testTag = "player_more_hide_vault_row",
                    onClick = {
                        onDismiss()
                        onHideToVault()
                    },
                )
            }

            if (!isRemoteStream) {
                MoreSheetActionRow(
                    icon = LarkIcons.DeleteTrash,
                    label = stringResource(R.string.player_delete_file),
                    tint = Color(0xFFFF7A7A),
                    testTag = "player_more_delete_row",
                    onClick = {
                        onDismiss()
                        onDelete()
                    },
                )
            }
        }
    }
}

@Composable
private fun MoreSheetActionRow(
    icon: ImageVector,
    label: String,
    testTag: String,
    tint: Color = Color.White,
    trailingBadge: String? = null,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .heightIn(min = 54.dp)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 24.dp, vertical = 12.dp)
                .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (tint == Color.White) MaterialTheme.colorScheme.onSurfaceVariant else tint,
            modifier = Modifier.size(23.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp),
            color = tint,
            modifier = Modifier.weight(1f),
        )
        if (!trailingBadge.isNullOrBlank()) {
            Text(
                text = trailingBadge,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = LarkPalette.AccentOrange,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LarkLyricsSheet(
    title: String,
    lyricsText: String?,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = LarkPalette.SheetBackground,
        contentColor = Color.White,
        dragHandle = null,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 16.dp)
                    .testTag("player_lyrics_sheet"),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            SheetChevronHandle(onDismiss = onDismiss)
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = LarkPalette.AudioGoldTitle,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = lyricsText ?: stringResource(R.string.player_lyrics_empty),
                style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 26.sp),
                color = if (lyricsText != null) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(bottom = 24.dp),
            )
        }
    }
}

@Composable
fun LarkRenameDialog(
    initialTitle: String,
    onConfirmRename: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var draft by remember(initialTitle) { mutableStateOf(initialTitle) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LarkPalette.SheetBackground,
        titleContentColor = Color.White,
        textContentColor = Color(0xFFE4E4E7),
        title = { Text(stringResource(R.string.player_rename_title)) },
        text = {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                singleLine = true,
                label = { Text(stringResource(R.string.player_rename_hint)) },
                modifier = Modifier.fillMaxWidth().testTag("player_rename_input"),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirmRename(draft.trim()) },
                enabled = draft.trim().isNotBlank(),
                modifier = Modifier.testTag("player_rename_save_button"),
            ) {
                Text(stringResource(R.string.player_rename_save), color = LarkPalette.AccentOrange)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        modifier = Modifier.testTag("player_rename_dialog"),
    )
}

@Composable
private fun MiniPlayerSheetHeader(
    item: MediaViewerItem,
    isPlaying: Boolean,
    progressFraction: Float,
    onTogglePlayPause: () -> Unit,
) {
    val context = LocalContext.current
    val imageLoader = remember(context) { VaultMediaStreaming.getVaultImageLoader(context) }
    val thumb = remember(item.thumbnailUrl, item.mediaPath) {
        item.thumbnailUrl?.takeIf { it.isNotBlank() }
            ?: item.mediaPath.takeIf { it.isNotBlank() }?.let { LocalVideoThumbKey(it) }
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = LarkPalette.SheetSurface,
            modifier = Modifier.size(48.dp),
        ) {
            if (thumb != null) {
                AsyncImage(
                    model = thumb,
                    imageLoader = imageLoader,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(contentAlignment = Alignment.Center) {
                    BetterTubeMascot(
                        pose = MascotPose.SmirkBadge,
                        playEntranceChoreography = false,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!item.subtitle.isNullOrBlank()) {
                Text(
                    text = item.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { progressFraction.coerceIn(0f, 1f) },
                color = LarkPalette.AccentOrange,
                trackColor = LarkPalette.SheetBorder,
                modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(999.dp)),
            )
        }
        IconButton(onClick = onTogglePlayPause) {
            Icon(
                imageVector = if (isPlaying) LarkIcons.PauseSolid else LarkIcons.PlaySolid,
                contentDescription = stringResource(if (isPlaying) R.string.player_pause else R.string.player_play),
                tint = Color.White,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

@Composable
private fun SheetChevronHandle(onDismiss: () -> Unit) {
    Box(
        modifier = Modifier.fillMaxWidth().clickable { onDismiss() }.padding(vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = LarkIcons.ChevronDown,
            contentDescription = stringResource(R.string.cd_close),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp),
        )
    }
}
