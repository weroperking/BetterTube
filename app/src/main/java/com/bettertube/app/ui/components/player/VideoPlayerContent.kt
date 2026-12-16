package com.bettertube.app.ui.components.player

import android.app.Activity
import android.content.Context
import android.media.AudioManager
import android.net.Uri
import android.view.ViewGroup
import android.view.WindowManager
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.BrightnessHigh
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Forward10
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Replay10
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.bettertube.app.R
import com.bettertube.app.ui.theme.betterTubeColors
import com.bettertube.app.util.FileUtil
import com.bettertube.app.util.LocalVideoThumbKey
import com.bettertube.app.util.MediaLibraryActions
import com.bettertube.app.util.VaultMediaStreaming
import java.io.File
import java.util.Locale
import kotlinx.coroutines.delay

@OptIn(UnstableApi::class)
@Composable
fun VideoPlayerContent(
    mediaPath: String,
    title: String,
    subtitle: String?,
    thumbnailUrl: String?,
    isCurrentPage: Boolean,
    autoPlayOnOpen: Boolean,
    pageCounterLabel: String?,
    hasPrev: Boolean,
    hasNext: Boolean,
    onPrevTrack: () -> Unit,
    onNextTrack: () -> Unit,
    onShareMedia: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val audioManager =
        remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }
    val imageLoader = remember(context) { VaultMediaStreaming.getVaultImageLoader(context) }

    var aspectMode by remember { mutableStateOf(VideoAspectMode.Fit) }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var repeatMode by remember { mutableStateOf(PlayerRepeatMode.Off) }
    var sleepTimer by remember { mutableStateOf(SleepTimerPreset.Off) }
    var keepScreenOn by remember { mutableStateOf(true) }
    var isLocked by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }

    var hasStartedPlayback by remember(mediaPath, autoPlayOnOpen) { mutableStateOf(autoPlayOnOpen) }
    var isPlaying by remember { mutableStateOf(autoPlayOnOpen) }
    var currentPositionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var isBuffering by remember { mutableStateOf(autoPlayOnOpen) }
    var controlsVisible by remember { mutableStateOf(true) }
    var isSeeking by remember { mutableStateOf(false) }
    var seekSliderPos by remember { mutableFloatStateOf(0f) }

    var gestureOverlay by remember { mutableStateOf<GestureHudOverlay>(GestureHudOverlay.None) }
    var doubleTapFeedback by remember { mutableStateOf<DoubleTapSeekFeedback?>(null) }
    var horizontalScrubStartMs by remember { mutableLongStateOf(0L) }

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

    DisposableEffect(exoPlayer, isCurrentPage, keepScreenOn) {
        val listener =
            object : Player.Listener {
                override fun onIsPlayingChanged(playing: Boolean) {
                    isPlaying = playing
                    if (playing) hasStartedPlayback = true
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    isBuffering =
                        playbackState == Player.STATE_BUFFERING &&
                            (exoPlayer.playWhenReady || hasStartedPlayback)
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

        val window = activity?.window
        if (keepScreenOn && isCurrentPage) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }

        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            exoPlayer.removeListener(listener)
        }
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

    LaunchedEffect(controlsVisible, isPlaying, isCurrentPage, isLocked) {
        if (controlsVisible && isPlaying && isCurrentPage && !isLocked) {
            delay(4000L)
            controlsVisible = false
        }
    }

    LaunchedEffect(gestureOverlay) {
        if (gestureOverlay !is GestureHudOverlay.None) {
            delay(1500L)
            gestureOverlay = GestureHudOverlay.None
        }
    }

    LaunchedEffect(doubleTapFeedback) {
        if (doubleTapFeedback != null) {
            delay(800L)
            doubleTapFeedback = null
        }
    }

    BoxWithConstraints(
        modifier =
            Modifier.fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .pointerInput(isLocked) {
                    detectTapGestures(
                        onTap = { controlsVisible = !controlsVisible },
                        onDoubleTap = { offset ->
                            if (!isLocked) {
                                val isRightHalf = offset.x > (size.width / 2f)
                                if (isRightHalf) {
                                    val target =
                                        (exoPlayer.currentPosition + 10000L)
                                            .coerceAtMost(durationMs.coerceAtLeast(0L))
                                    exoPlayer.seekTo(target)
                                    currentPositionMs = target
                                    doubleTapFeedback = DoubleTapSeekFeedback(isForward = true)
                                } else {
                                    val target =
                                        (exoPlayer.currentPosition - 10000L).coerceAtLeast(0L)
                                    exoPlayer.seekTo(target)
                                    currentPositionMs = target
                                    doubleTapFeedback = DoubleTapSeekFeedback(isForward = false)
                                }
                            }
                        },
                    )
                }
                .pointerInput(isLocked) {
                    if (isLocked) return@pointerInput
                    detectVerticalDragGestures { change, dragAmount ->
                        change.consume()
                        val isRightHalf = change.position.x > (size.width / 2f)
                        if (isRightHalf && audioManager != null) {
                            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                            val currentVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                            val delta = if (dragAmount < 0) 1 else -1
                            val newVol = (currentVol + delta).coerceIn(0, maxVol)
                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, newVol, 0)
                            val pct = ((newVol.toFloat() / maxVol.toFloat()) * 100f).toInt()
                            gestureOverlay = GestureHudOverlay.Volume(pct)
                        } else if (!isRightHalf && activity != null) {
                            val lp = activity.window.attributes
                            val currentB = if (lp.screenBrightness < 0f) 0.5f else lp.screenBrightness
                            val delta = (-dragAmount / 300f)
                            val newB = (currentB + delta).coerceIn(0.05f, 1.0f)
                            lp.screenBrightness = newB
                            activity.window.attributes = lp
                            gestureOverlay = GestureHudOverlay.Brightness((newB * 100f).toInt())
                        }
                    }
                }
                .pointerInput(isLocked) {
                    if (isLocked) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragStart = { horizontalScrubStartMs = exoPlayer.currentPosition },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            if (durationMs > 0L) {
                                val deltaMs = (dragAmount * 250L).toLong()
                                val target =
                                    (exoPlayer.currentPosition + deltaMs).coerceIn(0L, durationMs)
                                exoPlayer.seekTo(target)
                                currentPositionMs = target
                                val deltaSec = ((target - horizontalScrubStartMs) / 1000L).toInt()
                                gestureOverlay =
                                    GestureHudOverlay.Seek(
                                        horizontalScrubStartMs,
                                        target,
                                        deltaSec,
                                    )
                            }
                        },
                    )
                },
    ) {
        val resolvedThumb =
            remember(thumbnailUrl, mediaPath) {
                thumbnailUrl?.takeIf { it.isNotBlank() }
                    ?: mediaPath.takeIf { it.isNotBlank() }?.let { LocalVideoThumbKey(it) }
            }

        Box(
            modifier =
                when (aspectMode) {
                    VideoAspectMode.Ratio16x9 ->
                        Modifier.fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .align(Alignment.Center)
                            .border(1.dp, MaterialTheme.betterTubeColors.borderSubtle)
                    VideoAspectMode.Ratio4x3 ->
                        Modifier.fillMaxWidth()
                            .aspectRatio(4f / 3f)
                            .align(Alignment.Center)
                            .border(1.dp, MaterialTheme.betterTubeColors.borderSubtle)
                    else -> Modifier.fillMaxSize()
                },
            contentAlignment = Alignment.Center,
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        layoutParams =
                            ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                        player = exoPlayer
                        useController = false
                        isClickable = false
                        isFocusable = false
                        resizeMode =
                            when (aspectMode) {
                                VideoAspectMode.WideFill -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                VideoAspectMode.Ratio16x9 -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                                VideoAspectMode.Ratio4x3 -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                                VideoAspectMode.Fit -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                            }
                    }
                },
                update = { view ->
                    view.resizeMode =
                        when (aspectMode) {
                            VideoAspectMode.WideFill -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                            VideoAspectMode.Ratio16x9 -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                            VideoAspectMode.Ratio4x3 -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                            VideoAspectMode.Fit -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                        }
                },
            )

            if (!hasStartedPlayback && resolvedThumb != null) {
                AsyncImage(
                    model = resolvedThumb,
                    imageLoader = imageLoader,
                    contentDescription = title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        if (!hasStartedPlayback && !isPlaying && !isBuffering) {
            Box(
                modifier =
                    Modifier.size(72.dp)
                        .align(Alignment.Center)
                        .clip(CircleShape)
                        .background(MaterialTheme.betterTubeColors.accent)
                        .clickable {
                            hasStartedPlayback = true
                            exoPlayer.play()
                        }
                        .testTag("player_center_play_button"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.PlayArrow,
                    contentDescription = stringResource(R.string.player_play),
                    tint = MaterialTheme.betterTubeColors.onAccent,
                    modifier = Modifier.size(40.dp),
                )
            }
        }

        if (isBuffering) {
            CircularProgressIndicator(
                modifier = Modifier.size(48.dp).align(Alignment.Center),
                color = MaterialTheme.betterTubeColors.accent,
                strokeWidth = 3.dp,
            )
        }

        doubleTapFeedback?.let { feedback ->
            Box(
                modifier =
                    Modifier.align(
                            if (feedback.isForward) Alignment.CenterEnd else Alignment.CenterStart
                        )
                        .padding(horizontal = 48.dp),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.betterTubeColors.surfaceCard.copy(alpha = 0.9f),
                    border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
                    modifier = Modifier.size(72.dp),
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector =
                                if (feedback.isForward) Icons.Outlined.Forward10
                                else Icons.Outlined.Replay10,
                            contentDescription = null,
                            tint = MaterialTheme.betterTubeColors.accent,
                            modifier = Modifier.size(32.dp),
                        )
                        Text(
                            text = if (feedback.isForward) "+10s" else "-10s",
                            style =
                                MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold
                                ),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = gestureOverlay !is GestureHudOverlay.None,
            enter = fadeIn() + scaleIn(),
            exit = fadeOut() + scaleOut(),
            modifier = Modifier.align(Alignment.Center),
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.betterTubeColors.surfaceCard.copy(alpha = 0.92f),
                border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
                modifier = Modifier.padding(16.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when (val overlay = gestureOverlay) {
                        is GestureHudOverlay.Volume -> {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.VolumeUp,
                                contentDescription = null,
                                tint = MaterialTheme.betterTubeColors.accent,
                            )
                            Text(
                                text =
                                    stringResource(R.string.player_volume_hud, overlay.percent),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        is GestureHudOverlay.Brightness -> {
                            Icon(
                                imageVector = Icons.Outlined.BrightnessHigh,
                                contentDescription = null,
                                tint = MaterialTheme.betterTubeColors.accent,
                            )
                            Text(
                                text =
                                    stringResource(R.string.player_brightness_hud, overlay.percent),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        is GestureHudOverlay.Seek -> {
                            val sign =
                                if (overlay.deltaSec >= 0) "+${overlay.deltaSec}s"
                                else "${overlay.deltaSec}s"
                            Text(
                                text =
                                    "$sign (${MediaLibraryActions.formatDurationText((overlay.targetMs / 1000L).toInt())})",
                                style =
                                    MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Bold
                                    ),
                                color = MaterialTheme.betterTubeColors.accent,
                            )
                        }
                        GestureHudOverlay.None -> Unit
                    }
                }
            }
        }

        if (isLocked) {
            AnimatedVisibility(
                visible = controlsVisible,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.CenterStart).padding(start = 24.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.betterTubeColors.accent,
                    modifier =
                        Modifier.minimumInteractiveComponentSize()
                            .clickable { isLocked = false }
                            .testTag("player_unlock_button"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.betterTubeColors.onAccent,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = stringResource(R.string.player_unlock_screen),
                            style =
                                MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = FontWeight.Bold
                                ),
                            color = MaterialTheme.betterTubeColors.onAccent,
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = !isLocked && (controlsVisible || !hasStartedPlayback),
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    colors =
                                        listOf(
                                            MaterialTheme.colorScheme.background.copy(alpha = 0.92f),
                                            Color.Transparent,
                                        )
                                )
                            )
                            .statusBarsPadding()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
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
                            text = title,
                            style =
                                MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold
                                ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text =
                                subtitle?.takeIf { it.isNotBlank() }
                                    ?: stringResource(R.string.player_title),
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
                            border =
                                BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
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

                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.betterTubeColors.accent.copy(alpha = 0.18f),
                        border =
                            BorderStroke(
                                1.dp,
                                MaterialTheme.betterTubeColors.accent.copy(alpha = 0.45f),
                            ),
                        modifier =
                            Modifier.minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(999.dp))
                                .clickable { aspectMode = aspectMode.next() }
                                .testTag("player_wide_view_button"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector =
                                    if (aspectMode == VideoAspectMode.WideFill)
                                        Icons.Outlined.FullscreenExit
                                    else Icons.Outlined.Fullscreen,
                                contentDescription = stringResource(aspectMode.labelRes),
                                tint = MaterialTheme.betterTubeColors.accent,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = stringResource(aspectMode.labelRes),
                                style =
                                    MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold
                                    ),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }

                    IconButton(
                        onClick = { isLocked = true },
                        modifier = Modifier.testTag("player_lock_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.LockOpen,
                            contentDescription = stringResource(R.string.player_lock_screen),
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

                Column(
                    modifier =
                        Modifier.fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    colors =
                                        listOf(
                                            Color.Transparent,
                                            MaterialTheme.colorScheme.background.copy(alpha = 0.94f),
                                        )
                                )
                            )
                            .navigationBarsPadding()
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                ) {
                    val totalDurationSec = (durationMs / 1000L).toInt()
                    val currentPosSec = (currentPositionMs / 1000L).toInt()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = MediaLibraryActions.formatDurationText(currentPosSec),
                            style =
                                MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.SemiBold
                                ),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = MediaLibraryActions.formatDurationText(totalDurationSec),
                            style =
                                MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.SemiBold
                                ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    val progressFraction =
                        if (durationMs > 0L)
                            (currentPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                        else 0f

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
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.betterTubeColors.surfaceCard,
                            border =
                                BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
                            modifier =
                                Modifier.minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable {
                                        val nextIdx =
                                            (AVAILABLE_PLAYBACK_SPEEDS.indexOf(playbackSpeed) + 1) %
                                                AVAILABLE_PLAYBACK_SPEEDS.size
                                        playbackSpeed = AVAILABLE_PLAYBACK_SPEEDS[nextIdx]
                                    }
                                    .testTag("player_speed_button"),
                        ) {
                            Text(
                                text = String.format(Locale.US, "%.2fx", playbackSpeed),
                                style =
                                    MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold
                                    ),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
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
                                modifier = Modifier.size(26.dp),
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
                                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                        alpha = 0.4f
                                    ),
                                modifier = Modifier.size(28.dp),
                            )
                        }

                        Box(
                            modifier =
                                Modifier.size(60.dp)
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
                                    if (isPlaying) Icons.Outlined.Pause
                                    else Icons.Outlined.PlayArrow,
                                contentDescription =
                                    stringResource(
                                        if (isPlaying) R.string.player_pause
                                        else R.string.player_play
                                    ),
                                tint = MaterialTheme.betterTubeColors.onAccent,
                                modifier = Modifier.size(34.dp),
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
                                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                        alpha = 0.4f
                                    ),
                                modifier = Modifier.size(28.dp),
                            )
                        }

                        IconButton(
                            onClick = {
                                val rawTarget = exoPlayer.currentPosition + 10000L
                                val target =
                                    if (durationMs > 0L) rawTarget.coerceAtMost(durationMs)
                                    else rawTarget
                                exoPlayer.seekTo(target)
                                currentPositionMs = target
                            },
                            modifier = Modifier.testTag("player_forward_10_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Forward10,
                                contentDescription = stringResource(R.string.player_forward_10),
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(26.dp),
                            )
                        }

                        IconButton(
                            onClick = { FileUtil.openFile(mediaPath, hintTitle = title) {} },
                            modifier = Modifier.testTag("player_open_external_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                contentDescription = stringResource(R.string.player_open_external),
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }
            }
        }

        if (showSettingsSheet) {
            PlayerSettingsSheet(
                isVideo = true,
                currentSpeed = playbackSpeed,
                currentAspect = aspectMode,
                currentRepeat = repeatMode,
                currentSleepTimer = sleepTimer,
                keepScreenOn = keepScreenOn,
                onSpeedSelected = { playbackSpeed = it },
                onAspectSelected = { aspectMode = it },
                onRepeatSelected = { repeatMode = it },
                onSleepTimerSelected = { sleepTimer = it },
                onToggleKeepScreenOn = { keepScreenOn = it },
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
