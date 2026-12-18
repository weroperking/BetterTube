package com.bettertube.app.ui.components.player

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.bettertube.app.R
import com.bettertube.app.ui.components.BetterTubeMascot
import com.bettertube.app.ui.components.MascotPose
import com.bettertube.app.util.LocalVideoThumbKey
import com.bettertube.app.util.VaultMediaStreaming
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EqualizerSheet(
    title: String,
    subtitle: String?,
    thumbnailUrl: String?,
    mediaPath: String,
    isPlaying: Boolean,
    progressFraction: Float,
    eqEnabled: Boolean,
    selectedPresetIndex: Int,
    bandsDb: List<Int>,
    onTogglePlayPause: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onSelectPreset: (Int) -> Unit,
    onBandChanged: (bandIndex: Int, newDb: Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val imageLoader = androidx.compose.runtime.remember(context) {
        VaultMediaStreaming.getVaultImageLoader(context)
    }
    val resolvedThumb = androidx.compose.runtime.remember(thumbnailUrl, mediaPath) {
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
                    .testTag("player_equalizer_sheet"),
        ) {
            // Mini-player top header inside sheet
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = LarkPalette.SheetSurface,
                    modifier = Modifier.size(48.dp),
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
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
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
                    Spacer(modifier = Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { progressFraction.coerceIn(0f, 1f) },
                        color = LarkPalette.AccentOrange,
                        trackColor = LarkPalette.SheetBorder,
                        modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(999.dp)),
                    )
                }

                IconButton(
                    onClick = onTogglePlayPause,
                    modifier = Modifier.testTag("eq_mini_play_pause"),
                ) {
                    Icon(
                        imageVector = if (isPlaying) LarkIcons.PauseSolid else LarkIcons.PlaySolid,
                        contentDescription = stringResource(if (isPlaying) R.string.player_pause else R.string.player_play),
                        tint = Color.White,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }

            // Downward chevron handle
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

            // Equalizer header + mascot badge + switch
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
                        modifier = Modifier.size(24.dp),
                    )
                    Text(
                        text = stringResource(R.string.player_equalizer_title),
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = Color.White,
                    )
                }
                Switch(
                    checked = eqEnabled,
                    onCheckedChange = onToggleEnabled,
                    colors =
                        SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = LarkPalette.AccentOrange,
                            uncheckedThumbColor = Color.White,
                            uncheckedTrackColor = Color(0xFF3A3A3F),
                            uncheckedBorderColor = Color.Transparent,
                        ),
                    modifier = Modifier.testTag("player_eq_master_switch"),
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // 10-band vertical EQ sliders matching Lark Player layout
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .padding(horizontal = 14.dp)
                        .alpha(if (eqEnabled) 1f else 0.45f),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EQ_FREQUENCY_LABELS.forEachIndexed { index, freqLabel ->
                    val db = bandsDb.getOrElse(index) { 0 }.coerceIn(-12, 12)
                    VerticalEqBandSlider(
                        db = db,
                        freqLabel = freqLabel,
                        enabled = eqEnabled,
                        onDbChange = { newDb -> onBandChanged(index, newDb) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // 2-column preset cards grid matching Lark Player
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                LARK_EQ_PRESETS.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        pair.forEach { preset ->
                            val isSelected = selectedPresetIndex == preset.index
                            EqPresetTile(
                                preset = preset,
                                selected = isSelected,
                                onClick = { onSelectPreset(preset.index) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VerticalEqBandSlider(
    db: Int,
    freqLabel: String,
    enabled: Boolean,
    onDbChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dbText =
        when {
            db > 0 -> "+$db"
            else -> db.toString()
        }
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = dbText,
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        Spacer(modifier = Modifier.height(8.dp))

        Box(
            modifier =
                Modifier.height(132.dp)
                    .fillMaxWidth()
                    .pointerInput(enabled, db) {
                        detectTapGestures { offset ->
                            if (!enabled) return@detectTapGestures
                            val norm = (1f - (offset.y / size.height)).coerceIn(0f, 1f)
                            val newDb = ((norm * 24f) - 12f).roundToInt().coerceIn(-12, 12)
                            onDbChange(newDb)
                        }
                    }
                    .pointerInput(enabled) {
                        detectDragGestures { change, _ ->
                            if (!enabled) return@detectDragGestures
                            change.consume()
                            val norm = (1f - (change.position.y / size.height)).coerceIn(0f, 1f)
                            val newDb = ((norm * 24f) - 12f).roundToInt().coerceIn(-12, 12)
                            onDbChange(newDb)
                        }
                    },
            contentAlignment = Alignment.Center,
        ) {
            // Vertical center track line
            Box(
                modifier =
                    Modifier.width(2.dp)
                        .fillMaxHeight()
                        .background(LarkPalette.SheetBorder),
            )

            // Center 0 dB bar & fill from 0 dB toward target
            val barColor = if (enabled) LarkPalette.AccentOrange else Color(0xFF52525B)
            val halfHeight = 62.dp
            if (db == 0) {
                Box(
                    modifier =
                        Modifier.size(8.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(barColor),
                )
            } else if (db > 0) {
                val fillHeight = (halfHeight * (db / 12f)).coerceAtLeast(10.dp)
                Box(
                    modifier =
                        Modifier.align(Alignment.Center)
                            .padding(bottom = fillHeight)
                            .width(8.dp)
                            .height(fillHeight)
                            .clip(RoundedCornerShape(999.dp))
                            .background(barColor),
                )
            } else {
                val fillHeight = (halfHeight * (-db / 12f)).coerceAtLeast(10.dp)
                Box(
                    modifier =
                        Modifier.align(Alignment.Center)
                            .padding(top = fillHeight)
                            .width(8.dp)
                            .height(fillHeight)
                            .clip(RoundedCornerShape(999.dp))
                            .background(barColor),
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = freqLabel,
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}

@Composable
private fun EqPresetTile(
    preset: EqPreset,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val containerColor = if (selected) LarkPalette.AccentOrange else LarkPalette.SheetSurface
    val contentColor = Color.White
    val iconColor = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = if (selected) null else BorderStroke(1.dp, LarkPalette.SheetBorder),
        modifier = modifier.height(100.dp).testTag("eq_preset_${preset.index}"),
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.Start,
        ) {
            Icon(
                imageVector = presetIconFor(preset.icon),
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier.size(26.dp),
            )
            Text(
                text = preset.name,
                style =
                    MaterialTheme.typography.titleMedium.copy(
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 16.sp,
                    ),
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun presetIconFor(icon: EqPresetIcon): ImageVector =
    when (icon) {
        EqPresetIcon.Custom -> LarkIcons.EqualizerBars
        EqPresetIcon.Bass -> LarkIcons.BassSpeaker
        EqPresetIcon.Vocal -> LarkIcons.VocalMic
        EqPresetIcon.Treble -> LarkIcons.TrebleSpark
        EqPresetIcon.Normal -> LarkIcons.AudioWave
        EqPresetIcon.Pop -> LarkIcons.MusicClef
        EqPresetIcon.HipHop -> LarkIcons.Headphones
        EqPresetIcon.Rock -> LarkIcons.AudioWave
        EqPresetIcon.Electronic -> LarkIcons.EqualizerBars
        EqPresetIcon.HeavyMetal -> LarkIcons.BassSpeaker
        EqPresetIcon.RnB -> LarkIcons.Headphones
        EqPresetIcon.Folk -> LarkIcons.MusicClef
        EqPresetIcon.Dance -> LarkIcons.TrebleSpark
        EqPresetIcon.Jazz -> LarkIcons.VocalMic
        EqPresetIcon.Classic -> LarkIcons.ClassicPiano
        EqPresetIcon.Latin -> LarkIcons.MusicClef
    }
