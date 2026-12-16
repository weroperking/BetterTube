package com.bettertube.app.ui.components.player

import android.net.Uri
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Forward10
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.RepeatOne
import androidx.compose.material.icons.outlined.Replay10
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import coil.compose.AsyncImage
import com.bettertube.app.R
import com.bettertube.app.ui.components.BetterSheetDragHandle
import com.bettertube.app.ui.components.BetterTubeMascot
import com.bettertube.app.ui.components.MascotPose
import com.bettertube.app.ui.components.MediaViewerItem
import com.bettertube.app.ui.theme.betterTubeColors
import com.bettertube.app.util.FileUtil
import com.bettertube.app.util.MediaLibraryActions
import com.bettertube.app.util.VaultMediaStreaming
import java.io.File
import java.util.Locale
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioPlayerContent(
    mediaPath: String,
    title: String,
    subtitle: String?,
    thumbnailUrl: String?,
    isCurrentPage: Boolean,
    autoPlayOnOpen: Boolean,
    pageCounterLabel: String?,
    allTracks: List<MediaViewerItem>,
    currentIndex: Int,
    hasPrev: Boolean,
    hasNext: Boolean,
    onPrevTrack: () -> Unit,
    onNextTrack: () -> Unit,
    onSelectTrack: (Int) -> Unit,
    onShareMedia: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val imageLoader = remember(context) { VaultMediaStreaming.getVaultImageLoader(context) }

    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var repeatMode by remember { mutableStateOf(PlayerRepeatMode.Off) }
    var isShuffle by remember { mutableStateOf(false) }
    var sleepTimer by remember { mutableStateOf(SleepTimerPreset.Off) }
    var sleepTimerRemainingSec by remember { mutableLongStateOf(0L) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }

    var hasStartedPlayback by remember(mediaPath, autoPlayOnOpen) { mutableStateOf(autoPlayOnOpen) }
    var isPlaying by remember { mutableStateOf(autoPlayOnOpen) }
    var currentPositionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var isSeeking by remember { mutableStateOf(false) }
    var seekSliderPos by remember { mutableFloatStateOf(0f) }

    val exoPlayer =
        remember(mediaPath) {
            ExoPlayer.Builder(context)
                .setMediaSourceFactory(
                    DefaultMediaSourceFactory(VaultMediaStreaming.createDataSourceFactory(context))
                )
                .build()
                .apply {
                    val uri =
                        if (mediaPath.startsWith("content://")) Uri.parse(mediaPath)
                        else Uri.fromFile(File(mediaPath))
                    setMediaItem(MediaItem.fromUri(uri))
                    prepare()
                    playWhenReady = autoPlayOnOpen && isCurrentPage
                }
        }

    LaunchedEffect(playbackSpeed, exoPlayer) {
        exoPlayer.playbackParameters = PlaybackParameters(playbackSpeed)
    }

    LaunchedEffect(repeatMode, exoPlayer) {
        exoPlayer.repeatMode =
            when (repeatMode) {
                PlayerRepeatMode.Off -> Player.REPEAT_MODE_OFF
                PlayerRepeatMode.One -> Player.REPEAT_MODE_ONE
                PlayerRepeatMode.All -> Player.REPEAT_MODE_ALL
            }
    }

    LaunchedEffect(isCurrentPage, exoPlayer) {
        if (!isCurrentPage && exoPlayer.isPlaying) {
            exoPlayer.pause()
        }
    }

    LaunchedEffect(sleepTimer) {
        if (sleepTimer.durationMinutes > 0) {
            sleepTimerRemainingSec = sleepTimer.durationMinutes * 60L
            while (sleepTimerRemainingSec > 0L) {
                delay(1000L)
                sleepTimerRemainingSec -= 1L
            }
            exoPlayer.pause()
            sleepTimer = SleepTimerPreset.Off
        } else {
            sleepTimerRemainingSec = 0L
        }
    }

    DisposableEffect(exoPlayer, isCurrentPage) {
        val listener =
            object : Player.Listener {
                override fun onIsPlayingChanged(playing: Boolean) {
                    isPlaying = playing
                    if (playing) hasStartedPlayback = true
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_READY) {
                        durationMs = exoPlayer.duration.coerceAtLeast(0L)
                    }
                    if (playbackState == Player.STATE_ENDED) {
                        if (repeatMode == PlayerRepeatMode.One) {
                            exoPlayer.seekTo(0L)
                            exoPlayer.play()
                        } else if (repeatMode == PlayerRepeatMode.All && hasNext) {
                            onNextTrack()
                        } else if (sleepTimer == SleepTimerPreset.EndOfTrack) {
                            exoPlayer.pause()
                        }
                    }
                }
            }
        exoPlayer.addListener(listener)

        onDispose { exoPlayer.removeListener(listener) }
    }

    DisposableEffect(exoPlayer) {
        onDispose { exoPlayer.release() }
    }

    LaunchedEffect(exoPlayer, isSeeking, isCurrentPage) {
        while (isCurrentPage) {
            if (!isSeeking) {
                currentPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                durationMs = exoPlayer.duration.coerceAtLeast(0L)
            }
            delay(250L)
        }
    }

    Box(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
    ) {
        Column(
            modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("player_close_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.cd_close),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }

                Spacer(modifier = Modifier.width(4.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.player_audio_now_playing),
                        style =
                            MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = subtitle?.takeIf { it.isNotBlank() } ?: title,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (pageCounterLabel != null) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.betterTubeColors.surfaceCard,
                        border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
                        modifier =
                            Modifier.padding(horizontal = 4.dp)
                                .testTag("media_viewer_counter_badge"),
                    ) {
                        Text(
                            text = pageCounterLabel,
                            style =
                                MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.SemiBold
                                ),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }

                IconButton(
                    onClick = onShareMedia,
                    modifier = Modifier.testTag("player_share_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Share,
                        contentDescription = stringResource(R.string.player_share_media),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }

                IconButton(
                    onClick = { showSettingsSheet = true },
                    modifier = Modifier.testTag("player_settings_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Settings,
                        contentDescription = stringResource(R.string.player_settings_title),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            Spacer(modifier = Modifier.weight(0.45f))

            // Signature IMG-08 Album Artwork Card with Peeking Mascot & Flanking Orange Equalizers
            val accentColor = MaterialTheme.betterTubeColors.accent
            val cardSurface = MaterialTheme.betterTubeColors.surfaceCard
            val resolvedThumb = remember(thumbnailUrl) { thumbnailUrl?.takeIf { it.isNotBlank() } }

            Box(
                modifier =
                    Modifier.size(244.dp)
                        .shadow(
                            elevation = 24.dp,
                            shape = RoundedCornerShape(26.dp),
                            ambientColor = accentColor.copy(alpha = 0.35f),
                            spotColor = accentColor.copy(alpha = 0.45f),
                        )
                        .clip(RoundedCornerShape(26.dp))
                        .background(cardSurface)
                        .border(
                            width = 1.5.dp,
                            color = accentColor.copy(alpha = 0.65f),
                            shape = RoundedCornerShape(26.dp),
                        ),
                contentAlignment = Alignment.Center,
            ) {
                if (resolvedThumb != null) {
                    AsyncImage(
                        model = resolvedThumb,
                        imageLoader = imageLoader,
                        contentDescription = title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        modifier =
                            Modifier.fillMaxWidth()
                                .height(104.dp)
                                .align(Alignment.BottomCenter)
                                .background(
                                    Brush.verticalGradient(
                                        colors =
                                            listOf(
                                                Color.Transparent,
                                                cardSurface.copy(alpha = 0.88f),
                                                cardSurface,
                                            )
                                    )
                                ),
                    )
                }

                Row(
                    modifier =
                        Modifier.align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.Bottom,
                ) {
                    EqualizerWaveIndicator(
                        isPlaying = isPlaying,
                        modifier = Modifier.padding(bottom = 16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    BetterTubeMascot(
                        pose = MascotPose.Peeking,
                        gazeY = if (isPlaying) 0.12f else 0f,
                        contentDescription = stringResource(R.string.cd_mascot_hero),
                        modifier = Modifier.size(width = 104.dp, height = 52.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    EqualizerWaveIndicator(
                        isPlaying = isPlaying,
                        mirrored = true,
                        modifier = Modifier.padding(bottom = 16.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(28.dp))

            Text(
                text = title,
                style =
                    MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp),
            )

            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp),
                )
            }

            Spacer(modifier = Modifier.weight(0.55f))

            val totalDurationSec = (durationMs / 1000L).toInt()
            val currentPosSec = (currentPositionMs / 1000L).toInt()

            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
            ) {
                val progressFraction =
                    if (durationMs > 0L) {
                        (currentPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                    } else {
                        0f
                    }

                Slider(
                    value = if (isSeeking) seekSliderPos else progressFraction,
                    onValueChange = { newVal ->
                        isSeeking = true
                        seekSliderPos = newVal
                    },
                    onValueChangeFinished = {
                        if (durationMs > 0L) {
                            val targetMs = (seekSliderPos * durationMs).toLong()
                            exoPlayer.seekTo(targetMs)
                            currentPositionMs = targetMs
                        }
                        isSeeking = false
                    },
                    colors =
                        SliderDefaults.colors(
                            thumbColor = MaterialTheme.betterTubeColors.accent,
                            activeTrackColor = MaterialTheme.betterTubeColors.accent,
                            inactiveTrackColor = MaterialTheme.betterTubeColors.borderSubtle,
                        ),
                    modifier = Modifier.fillMaxWidth().testTag("player_seek_slider"),
                )

                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = MediaLibraryActions.formatDurationText(currentPosSec),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = MediaLibraryActions.formatDurationText(totalDurationSec),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = { isShuffle = !isShuffle },
                    modifier = Modifier.testTag("player_shuffle_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Shuffle,
                        contentDescription = stringResource(R.string.player_shuffle),
                        tint =
                            if (isShuffle) MaterialTheme.betterTubeColors.accent
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp),
                    )
                }

                IconButton(
                    onClick = onPrevTrack,
                    enabled = hasPrev,
                    modifier = Modifier.testTag("player_prev_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.SkipPrevious,
                        contentDescription = stringResource(R.string.player_prev_track),
                        tint =
                            if (hasPrev) MaterialTheme.colorScheme.onSurface
                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                        modifier = Modifier.size(30.dp),
                    )
                }

                IconButton(
                    onClick = {
                        val target = (exoPlayer.currentPosition - 10000L).coerceAtLeast(0L)
                        exoPlayer.seekTo(target)
                        currentPositionMs = target
                    },
                    modifier = Modifier.testTag("player_rewind_10_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Replay10,
                        contentDescription = stringResource(R.string.player_replay_10),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(24.dp),
                    )
                }

                Box(
                    modifier =
                        Modifier.size(66.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.betterTubeColors.accent)
                            .clickable {
                                if (exoPlayer.isPlaying) {
                                    exoPlayer.pause()
                                } else {
                                    hasStartedPlayback = true
                                    exoPlayer.play()
                                }
                            }
                            .testTag("player_play_pause_button"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector =
                            if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                        contentDescription =
                            stringResource(
                                if (isPlaying) R.string.player_pause else R.string.player_play
                            ),
                        tint = MaterialTheme.betterTubeColors.onAccent,
                        modifier = Modifier.size(36.dp),
                    )
                }

                IconButton(
                    onClick = {
                        val rawTarget = exoPlayer.currentPosition + 10000L
                        val target =
                            if (durationMs > 0L) rawTarget.coerceAtMost(durationMs) else rawTarget
                        exoPlayer.seekTo(target)
                        currentPositionMs = target
                    },
                    modifier = Modifier.testTag("player_forward_10_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Forward10,
                        contentDescription = stringResource(R.string.player_forward_10),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(24.dp),
                    )
                }

                IconButton(
                    onClick = onNextTrack,
                    enabled = hasNext,
                    modifier = Modifier.testTag("player_next_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.SkipNext,
                        contentDescription = stringResource(R.string.player_next_track),
                        tint =
                            if (hasNext) MaterialTheme.colorScheme.onSurface
                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                        modifier = Modifier.size(30.dp),
                    )
                }

                IconButton(
                    onClick = { repeatMode = repeatMode.next() },
                    modifier = Modifier.testTag("player_repeat_button"),
                ) {
                    Icon(
                        imageVector =
                            if (repeatMode == PlayerRepeatMode.One) Icons.Outlined.RepeatOne
                            else Icons.Outlined.Repeat,
                        contentDescription = stringResource(repeatMode.labelRes),
                        tint =
                            if (repeatMode != PlayerRepeatMode.Off) {
                                MaterialTheme.betterTubeColors.accent
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        modifier = Modifier.size(22.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier =
                    Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.betterTubeColors.surfaceCard,
                    border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
                    modifier =
                        Modifier.weight(1f)
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(999.dp))
                            .clickable {
                                val nextIdx =
                                    (AVAILABLE_PLAYBACK_SPEEDS.indexOf(playbackSpeed) + 1) %
                                        AVAILABLE_PLAYBACK_SPEEDS.size
                                playbackSpeed = AVAILABLE_PLAYBACK_SPEEDS[nextIdx]
                            }
                            .testTag("player_speed_button"),
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = String.format(Locale.US, "%.2fx", playbackSpeed),
                            style =
                                MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.Bold
                                ),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }

                val isSleepActive = sleepTimer != SleepTimerPreset.Off
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color =
                        if (isSleepActive) {
                            MaterialTheme.betterTubeColors.accent.copy(alpha = 0.2f)
                        } else {
                            MaterialTheme.betterTubeColors.surfaceCard
                        },
                    border =
                        BorderStroke(
                            1.dp,
                            if (isSleepActive) MaterialTheme.betterTubeColors.accent
                            else MaterialTheme.betterTubeColors.borderSubtle,
                        ),
                    modifier =
                        Modifier.weight(1f)
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { showSettingsSheet = true }
                            .testTag("player_sleep_timer_button"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Timer,
                            contentDescription = null,
                            tint =
                                if (isSleepActive) MaterialTheme.betterTubeColors.accent
                                else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text =
                                if (sleepTimerRemainingSec > 0L) {
                                    val m = (sleepTimerRemainingSec / 60L).toInt()
                                    "${m}m"
                                } else {
                                    stringResource(sleepTimer.labelRes)
                                },
                            style =
                                MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.SemiBold
                                ),
                            color =
                                if (isSleepActive) MaterialTheme.betterTubeColors.accent
                                else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.betterTubeColors.surfaceCard,
                    border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
                    modifier =
                        Modifier.weight(1f)
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { showQueueSheet = true }
                            .testTag("player_queue_button"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.QueueMusic,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = stringResource(R.string.player_queue_count, allTracks.size),
                            style =
                                MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.SemiBold
                                ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }

        if (showQueueSheet) {
            QueueBottomSheet(
                allTracks = allTracks,
                currentIndex = currentIndex,
                onSelectTrack = { idx ->
                    showQueueSheet = false
                    onSelectTrack(idx)
                },
                onDismiss = { showQueueSheet = false },
            )
        }

        if (showSettingsSheet) {
            PlayerSettingsSheet(
                isVideo = false,
                currentSpeed = playbackSpeed,
                currentAspect = VideoAspectMode.Fit,
                currentRepeat = repeatMode,
                currentSleepTimer = sleepTimer,
                keepScreenOn = false,
                onSpeedSelected = { playbackSpeed = it },
                onAspectSelected = {},
                onRepeatSelected = { repeatMode = it },
                onSleepTimerSelected = { sleepTimer = it },
                onToggleKeepScreenOn = {},
                onOpenExternal = {
                    showSettingsSheet = false
                    FileUtil.openFile(mediaPath, hintTitle = title) {}
                },
                onShareMedia = {
                    showSettingsSheet = false
                    onShareMedia()
                },
                onDismiss = { showSettingsSheet = false },
            )
        }
    }
}

@Composable
private fun EqualizerWaveIndicator(
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    mirrored: Boolean = false,
) {
    val transition = rememberInfiniteTransition(label = "eq_anim")
    val h1 by
        transition.animateFloat(
            initialValue = 8f,
            targetValue = 26f,
            animationSpec =
                infiniteRepeatable(
                    animation = tween(420, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
            label = "h1",
        )
    val h2 by
        transition.animateFloat(
            initialValue = 20f,
            targetValue = 10f,
            animationSpec =
                infiniteRepeatable(
                    animation = tween(550, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
            label = "h2",
        )
    val h3 by
        transition.animateFloat(
            initialValue = 12f,
            targetValue = 28f,
            animationSpec =
                infiniteRepeatable(
                    animation = tween(480, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
            label = "h3",
        )
    val h4 by
        transition.animateFloat(
            initialValue = 22f,
            targetValue = 9f,
            animationSpec =
                infiniteRepeatable(
                    animation = tween(380, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
            label = "h4",
        )

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(3.5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val rawBars = listOf(h1, h2, h3, h4)
        val bars = if (mirrored) rawBars.reversed() else rawBars
        bars.forEach { height ->
            Box(
                modifier =
                    Modifier.width(3.5.dp)
                        .height(if (isPlaying) height.dp else 8.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(MaterialTheme.betterTubeColors.accent),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QueueBottomSheet(
    allTracks: List<MediaViewerItem>,
    currentIndex: Int,
    onSelectTrack: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    com.bettertube.app.ui.components.BetterBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier =
                Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 16.dp)
        ) {
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .padding(start = 20.dp, end = 8.dp, top = 4.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.player_queue_title),
                    style =
                        MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("queue_close_button"),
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

            LazyColumn(
                modifier = Modifier.fillMaxWidth().height(360.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                itemsIndexed(allTracks, key = { idx, item -> "queue_${idx}_${item.id}" }) {
                    idx,
                    item ->
                    val isCurrent = idx == currentIndex
                    Surface(
                        onClick = { onSelectTrack(idx) },
                        shape = RoundedCornerShape(14.dp),
                        color =
                            if (isCurrent) {
                                MaterialTheme.betterTubeColors.accent.copy(alpha = 0.14f)
                            } else {
                                MaterialTheme.betterTubeColors.surfaceElevated
                            },
                        border =
                            BorderStroke(
                                1.dp,
                                if (isCurrent) MaterialTheme.betterTubeColors.accent
                                else MaterialTheme.betterTubeColors.borderSubtle,
                            ),
                        modifier = Modifier.fillMaxWidth().testTag("queue_item_$idx"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector =
                                    if (isCurrent) Icons.Outlined.MusicNote
                                    else Icons.Outlined.PlayArrow,
                                contentDescription = null,
                                tint =
                                    if (isCurrent) MaterialTheme.betterTubeColors.accent
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.title,
                                    style =
                                        MaterialTheme.typography.bodyMedium.copy(
                                            fontWeight =
                                                if (isCurrent) FontWeight.Bold
                                                else FontWeight.Medium
                                        ),
                                    color =
                                        if (isCurrent) MaterialTheme.betterTubeColors.accent
                                        else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (!item.subtitle.isNullOrBlank()) {
                                    Text(
                                        text = item.subtitle,
                                        style = MaterialTheme.typography.labelSmall,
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
        }
    }
}
