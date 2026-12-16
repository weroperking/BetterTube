package com.bettertube.app.ui.components.player

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.bettertube.app.R
import com.bettertube.app.ui.components.BetterBottomSheet
import com.bettertube.app.ui.theme.betterTubeColors
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerSettingsSheet(
    isVideo: Boolean,
    currentSpeed: Float,
    currentAspect: VideoAspectMode,
    currentRepeat: PlayerRepeatMode,
    currentSleepTimer: SleepTimerPreset,
    keepScreenOn: Boolean,
    onSpeedSelected: (Float) -> Unit,
    onAspectSelected: (VideoAspectMode) -> Unit,
    onRepeatSelected: (PlayerRepeatMode) -> Unit,
    onSleepTimerSelected: (SleepTimerPreset) -> Unit,
    onToggleKeepScreenOn: (Boolean) -> Unit,
    onOpenExternal: () -> Unit,
    onShareMedia: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    BetterBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(bottom = 24.dp)
        ) {
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .padding(start = 20.dp, end = 8.dp, top = 4.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.player_settings_title),
                    style =
                        MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("player_settings_close_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.cd_close),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            HorizontalDivider(
                color = MaterialTheme.betterTubeColors.borderSubtle,
                thickness = 1.dp,
            )

            SectionHeader(title = stringResource(R.string.player_speed_label))
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AVAILABLE_PLAYBACK_SPEEDS.forEach { speed ->
                    val selected = (currentSpeed - speed) in -0.01f..0.01f
                    SelectableChip(
                        label = String.format(Locale.US, "%.2fx", speed),
                        selected = selected,
                        testTag = "speed_chip_${speed}",
                        onClick = { onSpeedSelected(speed) },
                    )
                }
            }

            if (isVideo) {
                Spacer(modifier = Modifier.height(16.dp))
                SectionHeader(title = stringResource(R.string.player_aspect_mode_label))
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    VideoAspectMode.entries.forEach { mode ->
                        SelectableChip(
                            label = stringResource(mode.labelRes),
                            selected = currentAspect == mode,
                            testTag = "aspect_chip_${mode.name}",
                            onClick = { onAspectSelected(mode) },
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            SectionHeader(title = stringResource(R.string.player_repeat_label))
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PlayerRepeatMode.entries.forEach { mode ->
                    SelectableChip(
                        label = stringResource(mode.labelRes),
                        selected = currentRepeat == mode,
                        testTag = "repeat_chip_${mode.name}",
                        onClick = { onRepeatSelected(mode) },
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            SectionHeader(title = stringResource(R.string.player_sleep_timer_label))
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SleepTimerPreset.entries.forEach { preset ->
                    SelectableChip(
                        label = stringResource(preset.labelRes),
                        selected = currentSleepTimer == preset,
                        testTag = "sleep_timer_chip_${preset.name}",
                        onClick = { onSleepTimerSelected(preset) },
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
            HorizontalDivider(
                color = MaterialTheme.betterTubeColors.borderSubtle,
                thickness = 1.dp,
            )

            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable { onToggleKeepScreenOn(!keepScreenOn) }
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.player_keep_screen_on),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Switch(
                    checked = keepScreenOn,
                    onCheckedChange = onToggleKeepScreenOn,
                    colors =
                        SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = MaterialTheme.betterTubeColors.accent,
                            checkedBorderColor = Color.Transparent,
                            uncheckedThumbColor = Color.White,
                            uncheckedTrackColor = MaterialTheme.betterTubeColors.surfaceElevated,
                            uncheckedBorderColor = MaterialTheme.betterTubeColors.borderSubtle,
                        ),
                    modifier = Modifier.testTag("player_settings_keep_screen_on_switch"),
                )
            }

            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clickable(onClick = onOpenExternal)
                        .padding(horizontal = 20.dp, vertical = 14.dp)
                        .testTag("player_settings_open_external_row"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(modifier = Modifier.width(16.dp))
                Text(
                    text = stringResource(R.string.player_open_external),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clickable(onClick = onShareMedia)
                        .padding(horizontal = 20.dp, vertical = 14.dp)
                        .testTag("player_settings_share_row"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Share,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(modifier = Modifier.width(16.dp))
                Text(
                    text = stringResource(R.string.player_share_media),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style =
            MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 8.dp),
    )
}

@Composable
private fun SelectableChip(
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
) {
    val accent = MaterialTheme.betterTubeColors.accent
    val onAccent = MaterialTheme.betterTubeColors.onAccent
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (selected) accent else MaterialTheme.betterTubeColors.surfaceElevated,
        border =
            if (selected) null
            else BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
        modifier =
            Modifier.minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(999.dp))
                .clickable(onClick = onClick)
                .testTag(testTag),
    ) {
        Text(
            text = label,
            style =
                MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
            color = if (selected) onAccent else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
        )
    }
}
