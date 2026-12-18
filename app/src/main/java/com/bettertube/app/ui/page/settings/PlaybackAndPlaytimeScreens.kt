package com.bettertube.app.ui.page.settings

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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.outlined.Equalizer
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bettertube.app.R
import com.bettertube.app.ui.components.BetterTubeMascot
import com.bettertube.app.ui.components.MascotPose
import com.bettertube.app.ui.components.player.LarkPalette
import com.bettertube.app.ui.components.player.PlayerRuntimeBridge
import com.bettertube.app.ui.components.player.formatPlaytimeShort
import com.bettertube.app.ui.theme.betterTubeColors
import com.bettertube.app.util.PreferenceUtil
import com.bettertube.app.util.PreferenceUtil.AppSettings
import kotlin.math.roundToInt

@Composable
fun PlaybackSettingsScreen(
    appSettings: AppSettings,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    onPlayTogetherChanged: (Boolean) -> Unit = { enabled ->
        if (PlayerRuntimeBridge.isStoreReady()) PreferenceUtil.modifyPlayTogether(enabled)
    },
    onGaplessChanged: (Boolean) -> Unit = { enabled ->
        if (PlayerRuntimeBridge.isStoreReady()) PreferenceUtil.modifyGaplessPlayback(enabled)
    },
    onCrossfadeChanged: (enabled: Boolean, seconds: Int) -> Unit = { enabled, secs ->
        if (PlayerRuntimeBridge.isStoreReady()) PreferenceUtil.modifyCrossfade(enabled, secs)
    },
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(Color.Black)
                .statusBarsPadding()
                .navigationBarsPadding()
                .testTag("playback_settings_screen"),
    ) {
        LarkSubpageTopBar(
            title = stringResource(R.string.settings_playback_title),
            onNavigateBack = onNavigateBack,
            backTestTag = "playback_back_button",
        )

        Spacer(modifier = Modifier.height(10.dp))

        PlaybackToggleRow(
            icon = Icons.Outlined.Headphones,
            title = stringResource(R.string.playback_play_together),
            subtitle = null,
            checked = appSettings.playTogetherWithOtherApps,
            testTag = "playback_play_together_switch",
            onCheckedChange = onPlayTogetherChanged,
        )

        Spacer(modifier = Modifier.height(8.dp))

        PlaybackToggleRow(
            icon = Icons.Outlined.GraphicEq,
            title = stringResource(R.string.playback_gapless),
            subtitle = stringResource(R.string.playback_gapless_desc),
            checked = appSettings.gaplessPlayback,
            testTag = "playback_gapless_switch",
            onCheckedChange = onGaplessChanged,
        )

        Spacer(modifier = Modifier.height(8.dp))

        PlaybackToggleRow(
            icon = Icons.Outlined.Equalizer,
            title = stringResource(R.string.playback_crossfade),
            subtitle = stringResource(R.string.playback_crossfade_desc),
            checked = appSettings.crossfadeEnabled,
            testTag = "playback_crossfade_switch",
            onCheckedChange = { enabled ->
                onCrossfadeChanged(enabled, appSettings.crossfadeSeconds)
            },
        )

        if (appSettings.crossfadeEnabled) {
            Column(
                modifier =
                    Modifier.fillMaxWidth()
                        .padding(start = 60.dp, end = 24.dp, top = 6.dp),
            ) {
                Text(
                    text = stringResource(R.string.playback_crossfade_seconds, appSettings.crossfadeSeconds),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(start = 8.dp).testTag("playback_crossfade_seconds_label"),
                )
                Spacer(modifier = Modifier.height(8.dp))
                Slider(
                    value = appSettings.crossfadeSeconds.coerceIn(1, 12).toFloat(),
                    onValueChange = { raw ->
                        onCrossfadeChanged(true, raw.roundToInt().coerceIn(1, 12))
                    },
                    valueRange = 1f..12f,
                    steps = 10,
                    colors =
                        SliderDefaults.colors(
                            thumbColor = MaterialTheme.betterTubeColors.accent,
                            activeTrackColor = MaterialTheme.betterTubeColors.accent,
                            inactiveTrackColor = MaterialTheme.betterTubeColors.borderSubtle,
                        ),
                    modifier = Modifier.fillMaxWidth().testTag("playback_crossfade_slider"),
                )
            }
        }
    }
}

@Composable
private fun PlaybackToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit,
) {
    Column(
        modifier =
            Modifier.fillMaxWidth()
                .clickable { onCheckedChange(!checked) }
                .padding(horizontal = 20.dp, vertical = 14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(26.dp),
            )
            Spacer(modifier = Modifier.width(18.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Medium,
                    fontSize = 18.sp,
                ),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors =
                    SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = MaterialTheme.betterTubeColors.accent,
                        checkedBorderColor = Color.Transparent,
                        uncheckedThumbColor = Color.White,
                        uncheckedTrackColor = Color(0xFF3A3A3F),
                        uncheckedBorderColor = Color.Transparent,
                    ),
                modifier = Modifier.testTag(testTag),
            )
        }
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 44.dp, end = 52.dp, top = 4.dp),
            )
        }
    }
}

@Composable
fun PlaytimeScreen(
    appSettings: AppSettings,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val totalSeconds = appSettings.playtimeMusicSeconds + appSettings.playtimeVideoSeconds
    val musicShare =
        if (totalSeconds > 0L) (appSettings.playtimeMusicSeconds.toFloat() / totalSeconds).coerceIn(0.06f, 0.94f)
        else 0.5f

    LazyColumn(
        modifier =
            modifier
                .fillMaxSize()
                .background(Color.Black)
                .statusBarsPadding()
                .navigationBarsPadding()
                .testTag("playtime_screen"),
        contentPadding = PaddingValues(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            LarkSubpageTopBar(
                title = stringResource(R.string.settings_playtime_title),
                onNavigateBack = onNavigateBack,
                backTestTag = "playtime_back_button",
            )
        }

        // Main Playtime Hero Card styled with BetterTube OLED + Tangerine ember accents
        item {
            val accent = MaterialTheme.betterTubeColors.accent
            val secondaryAccent = MaterialTheme.betterTubeColors.secondaryAccent
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.betterTubeColors.surfaceCard,
                border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
            ) {
                Column(
                    modifier =
                        Modifier.fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(Color(0xFF1F120A), MaterialTheme.betterTubeColors.surfaceCard)
                                )
                            )
                            .padding(22.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Schedule,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(30.dp),
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = accent.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
                        ) {
                            Text(
                                text = "${appSettings.playtimeSessionsCount} ${stringResource(R.string.playtime_sessions_label).lowercase()}",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = LarkPalette.SoftOrange,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = stringResource(R.string.playtime_total_label),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = formatPlaytimeShort(totalSeconds),
                        style = MaterialTheme.typography.displaySmall.copy(
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 36.sp,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("playtime_total_value"),
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    // Split indicator bar
                    Row(
                        modifier =
                            Modifier.fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(MaterialTheme.betterTubeColors.surfaceElevated),
                    ) {
                        Box(
                            modifier =
                                Modifier.weight(musicShare)
                                    .height(6.dp)
                                    .background(accent),
                        )
                        Box(
                            modifier =
                                Modifier.weight(1f - musicShare)
                                    .height(6.dp)
                                    .background(secondaryAccent),
                        )
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Icon(
                                imageVector = Icons.Outlined.Headphones,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(26.dp),
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = stringResource(R.string.playtime_music_label),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = formatPlaytimeShort(appSettings.playtimeMusicSeconds),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.testTag("playtime_music_value"),
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Icon(
                                imageVector = Icons.Outlined.PlayCircle,
                                contentDescription = null,
                                tint = secondaryAccent,
                                modifier = Modifier.size(26.dp),
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = stringResource(R.string.playtime_video_label),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = formatPlaytimeShort(appSettings.playtimeVideoSeconds),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.testTag("playtime_video_value"),
                            )
                        }
                    }
                }
            }
        }

        // Memories Card
        item {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.betterTubeColors.surfaceCard,
                border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
                modifier =
                    Modifier.fillMaxWidth()
                        .padding(horizontal = 18.dp)
                        .testTag("playtime_memories_card"),
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(20.dp)) {
                    Text(
                        text = stringResource(R.string.playtime_memories_title),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.betterTubeColors.accent,
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    MemorySummaryRow(
                        title = stringResource(R.string.playtime_last_played_card),
                        value =
                            appSettings.playtimeLastTitle.ifBlank {
                                stringResource(R.string.playtime_empty_value)
                            },
                    )
                    HorizontalDivider(
                        color = MaterialTheme.betterTubeColors.borderSubtle,
                        modifier = Modifier.padding(vertical = 14.dp),
                    )
                    MemorySummaryRow(
                        title = stringResource(R.string.playtime_favorite_artist_card),
                        value =
                            appSettings.playtimeTopArtist.ifBlank {
                                stringResource(R.string.playtime_empty_value)
                            },
                    )
                }
            }
        }
    }
}

@Composable
private fun MemorySummaryRow(title: String, value: String) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun LarkSubpageTopBar(
    title: String,
    onNavigateBack: () -> Unit,
    backTestTag: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = onNavigateBack,
            modifier = Modifier.size(48.dp).testTag(backTestTag),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                contentDescription = stringResource(R.string.back),
                tint = Color.White,
                modifier = Modifier.size(28.dp),
            )
        }
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
            color = Color.White,
            modifier = Modifier.weight(1f),
        )
        BetterTubeMascot(
            pose = MascotPose.SmirkBadge,
            playEntranceChoreography = false,
            modifier = Modifier.padding(end = 12.dp).size(26.dp),
        )
    }
}
