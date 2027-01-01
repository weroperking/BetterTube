@file:kotlin.OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.bettertube.app.ui.components.player

import android.app.Activity
import android.content.Context
import android.media.AudioManager
import android.net.Uri
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Toast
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BrightnessLow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.bettertube.app.R
import com.bettertube.app.ui.components.MediaViewerItem
import com.bettertube.app.util.FileUtil
import com.bettertube.app.util.LocalVideoThumbKey
import com.bettertube.app.util.MediaItemCategory
import com.bettertube.app.util.MediaLibraryActions
import com.bettertube.app.util.VaultMediaStreaming
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(UnstableApi::class, ExperimentalMaterial3Api::class)
@Composable
fun VideoPlayerContent(
    itemId: String = "",
    mediaPath: String,
    title: String,
    subtitle: String?,
    thumbnailUrl: String?,
    isCurrentPage: Boolean,
    autoPlayOnOpen: Boolean,
    initialPositionMs: Long = 0L,
    pageCounterLabel: String?,
    allTracks: List<MediaViewerItem> = emptyList(),
    currentIndex: Int = 0,
    canHideToVault: Boolean = true,
    hasPrev: Boolean,
    hasNext: Boolean,
    onPrevTrack: () -> Unit,
    onNextTrack: () -> Unit,
    onSelectTrack: (Int) -> Unit = {},
    onSwitchToAudioMode: (positionMs: Long, wasPlaying: Boolean) -> Unit = { _, _ -> },
    onShareMedia: () -> Unit,
    onItemRenamed: (newTitle: String, newPath: String) -> Unit = { _, _ -> },
    onItemRemoved: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val coroutineScope = rememberCoroutineScope()
    val audioManager =
        remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }
    val imageLoader = remember(context) { VaultMediaStreaming.getVaultImageLoader(context) }
    val initialSettings = remember { PlayerRuntimeBridge.currentSettings() }

    var aspectMode by remember { mutableStateOf(VideoAspectMode.Fit) }
    var aspectToastVisible by remember { mutableStateOf(false) }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var repeatMode by remember { mutableStateOf(PlayerRepeatMode.Off) }
    var isShuffle by remember { mutableStateOf(false) }
    var sleepMinutes by remember { mutableIntStateOf(0) }
    var sleepEndOfTrack by remember { mutableStateOf(initialSettings.sleepEndOfTrack) }
    var sleepRemainingSec by remember { mutableLongStateOf(0L) }
    var keepScreenOn by remember { mutableStateOf(true) }
    var isLocked by remember { mutableStateOf(false) }
    var isPowerSavingDim by remember { mutableStateOf(false) }

    var showMoreSheet by remember { mutableStateOf(false) }
    var showSpeedSheet by remember { mutableStateOf(false) }
    var showSleepSheet by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showEqSheet by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }

    var eqEnabled by remember { mutableStateOf(initialSettings.equalizerEnabled) }
    var eqPresetIndex by remember { mutableIntStateOf(initialSettings.equalizerPresetIndex) }
    var eqBands by remember {
        mutableStateOf(
            resolveEqBandsForSelection(
                initialSettings.equalizerPresetIndex,
                initialSettings.equalizerCustomBands,
            )
        )
    }
    val eqController = remember { AndroidEqualizerController() }

    var hasStartedPlayback by remember(mediaPath, autoPlayOnOpen) { mutableStateOf(autoPlayOnOpen) }
    var isPlaying by remember { mutableStateOf(autoPlayOnOpen) }
    var currentPositionMs by remember(mediaPath) { mutableLongStateOf(initialPositionMs.coerceAtLeast(0L)) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var isBuffering by remember { mutableStateOf(autoPlayOnOpen) }
    var controlsVisible by remember { mutableStateOf(true) }
    var isSeeking by remember { mutableStateOf(false) }
    var seekSliderPos by remember { mutableFloatStateOf(0f) }
    var sessionCounted by remember(mediaPath) { mutableStateOf(false) }
    var playbackError by remember(mediaPath) { mutableStateOf<String?>(null) }

    var gestureOverlay by remember { mutableStateOf<GestureHudOverlay>(GestureHudOverlay.None) }
    var doubleTapFeedback by remember { mutableStateOf<DoubleTapSeekFeedback?>(null) }
    var horizontalScrubStartMs by remember { mutableLongStateOf(0L) }

    val exoPlayer =
        remember(mediaPath) {
            val handleFocus = !initialSettings.playTogetherWithOtherApps
            ExoPlayer.Builder(context)
                .setMediaSourceFactory(
                    DefaultMediaSourceFactory(VaultMediaStreaming.createDataSourceFactory(context))
                )
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                        .build(),
                    handleFocus,
                )
                .build()
                .apply {
                    val uri =
                        if (mediaPath.startsWith("content://")) Uri.parse(mediaPath)
                        else Uri.fromFile(File(mediaPath))
                    setMediaItem(MediaItem.fromUri(uri))
                    prepare()
                    if (initialPositionMs > 0L) {
                        seekTo(initialPositionMs)
                    }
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

    LaunchedEffect(eqEnabled, eqBands, exoPlayer) {
        eqController.attach(exoPlayer.audioSessionId)
        eqController.apply(eqEnabled, eqBands)
    }

    LaunchedEffect(isCurrentPage, exoPlayer) {
        if (!isCurrentPage && exoPlayer.isPlaying) {
            exoPlayer.pause()
        }
    }

    LaunchedEffect(sleepMinutes) {
        if (sleepMinutes > 0) {
            sleepRemainingSec = sleepMinutes * 60L
            while (sleepRemainingSec > 0L) {
                delay(1000L)
                sleepRemainingSec -= 1L
            }
            exoPlayer.pause()
            sleepMinutes = 0
        } else {
            sleepRemainingSec = 0L
        }
    }

    LaunchedEffect(isPlaying, isCurrentPage) {
        if (isPlaying && isCurrentPage && !sessionCounted) {
            sessionCounted = true
            PlayerRuntimeBridge.incrementSessions()
        }
        var accSec = 0
        while (isPlaying && isCurrentPage) {
            delay(1000L)
            accSec += 1
            if (accSec >= 5) {
                PlayerRuntimeBridge.recordPlaytime(
                    isAudio = false,
                    deltaSeconds = accSec,
                    title = title,
                    creator = subtitle.orEmpty(),
                )
                accSec = 0
            }
        }
        if (accSec > 0) {
            PlayerRuntimeBridge.recordPlaytime(
                isAudio = false,
                deltaSeconds = accSec,
                title = title,
                creator = subtitle.orEmpty(),
            )
        }
    }

    DisposableEffect(exoPlayer, isCurrentPage, keepScreenOn) {
        val listener =
            object : Player.Listener {
                override fun onIsPlayingChanged(playing: Boolean) {
                    isPlaying = playing
                    if (playing) hasStartedPlayback = true
                }

                override fun onAudioSessionIdChanged(audioSessionId: Int) {
                    eqController.attach(audioSessionId)
                    eqController.apply(eqEnabled, eqBands)
                }

                override fun onPlayerError(error: PlaybackException) {
                    isPlaying = false
                    isBuffering = false
                    controlsVisible = true
                    playbackError = error.localizedMessage ?: context.getString(R.string.player_error_body)
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    isBuffering =
                        playbackState == Player.STATE_BUFFERING &&
                            (exoPlayer.playWhenReady || hasStartedPlayback)
                    if (playbackState == Player.STATE_READY) {
                        playbackError = null
                        durationMs = exoPlayer.duration.coerceAtLeast(0L)
                        eqController.attach(exoPlayer.audioSessionId)
                        eqController.apply(eqEnabled, eqBands)
                    }
                    if (playbackState == Player.STATE_ENDED) {
                        if (sleepEndOfTrack) {
                            exoPlayer.pause()
                            sleepEndOfTrack = false
                            PlayerRuntimeBridge.updateSleepEndOfTrack(false)
                        } else if (repeatMode == PlayerRepeatMode.One) {
                            exoPlayer.seekTo(0L)
                            exoPlayer.play()
                        } else if (repeatMode == PlayerRepeatMode.All && hasNext) {
                            onNextTrack()
                        }
                    }
                }
            }
        exoPlayer.addListener(listener)
        val window = activity?.window
        if (keepScreenOn && isCurrentPage && !isPowerSavingDim) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            exoPlayer.removeListener(listener)
        }
    }

    DisposableEffect(exoPlayer) {
        onDispose {
            eqController.release()
            exoPlayer.release()
        }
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

    LaunchedEffect(aspectMode, aspectToastVisible) {
        if (aspectToastVisible) {
            delay(2000L)
            aspectToastVisible = false
        }
    }

    BoxWithConstraints(
        modifier =
            Modifier.fillMaxSize()
                .background(Color.Black)
                .pointerInput(isLocked) {
                    detectTapGestures(
                        onTap = { controlsVisible = !controlsVisible },
                        onDoubleTap = { offset ->
                            if (!isLocked) {
                                val isRightHalf = offset.x > (size.width / 2f)
                                val delta = if (isRightHalf) 10_000L else -10_000L
                                val maxDur = if (durationMs > 0L) durationMs else Long.MAX_VALUE
                                val target = (exoPlayer.currentPosition + delta).coerceIn(0L, maxDur)
                                exoPlayer.seekTo(target)
                                currentPositionMs = target
                                doubleTapFeedback = DoubleTapSeekFeedback(isForward = isRightHalf)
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
                            val newVol = (currentVol + if (dragAmount < 0) 1 else -1).coerceIn(0, maxVol)
                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, newVol, 0)
                            val pct = if (maxVol > 0) ((newVol.toFloat() / maxVol) * 100f).toInt() else 0
                            gestureOverlay = GestureHudOverlay.Volume(pct)
                        } else if (!isRightHalf && activity != null) {
                            val lp = activity.window.attributes
                            val curB = if (lp.screenBrightness < 0f) 0.5f else lp.screenBrightness
                            val newB = (curB + (-dragAmount / 300f)).coerceIn(0.05f, 1.0f)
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
                                val target = (exoPlayer.currentPosition + deltaMs).coerceIn(0L, durationMs)
                                exoPlayer.seekTo(target)
                                currentPositionMs = target
                                val deltaSec = ((target - horizontalScrubStartMs) / 1000L).toInt()
                                gestureOverlay =
                                    GestureHudOverlay.Seek(horizontalScrubStartMs, target, deltaSec)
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
                        Modifier.fillMaxWidth().aspectRatio(16f / 9f).align(Alignment.Center)
                    VideoAspectMode.Ratio4x3 ->
                        Modifier.fillMaxWidth().aspectRatio(4f / 3f).align(Alignment.Center)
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
                            if (aspectMode == VideoAspectMode.WideFill)
                                AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                            else AspectRatioFrameLayout.RESIZE_MODE_FIT
                    }
                },
                update = { view ->
                    view.resizeMode =
                        if (aspectMode == VideoAspectMode.WideFill)
                            AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                        else AspectRatioFrameLayout.RESIZE_MODE_FIT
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

        // Lark center transport cluster (visible whenever controls are shown and not locked/mid-stream buffering)
        if (!isLocked && (controlsVisible || !hasStartedPlayback) && !(hasStartedPlayback && isBuffering)) {
            Row(
                modifier = Modifier.align(Alignment.Center),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(28.dp),
            ) {
                IconButton(
                    onClick = {
                        val target = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                        exoPlayer.seekTo(target)
                        currentPositionMs = target
                    },
                    modifier = Modifier.testTag("player_rewind_10_button"),
                ) {
                    Icon(
                        imageVector = LarkIcons.Rewind10,
                        contentDescription = stringResource(R.string.player_replay_10),
                        tint = Color.White,
                        modifier = Modifier.size(36.dp),
                    )
                }

                Box(
                    modifier =
                        Modifier.size(64.dp)
                            .clip(CircleShape)
                            .clickable {
                                if (exoPlayer.isPlaying) {
                                    exoPlayer.pause()
                                } else {
                                    hasStartedPlayback = true
                                    exoPlayer.play()
                                }
                            }
                            .testTag("player_center_play_button"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (isPlaying) LarkIcons.PauseSolid else LarkIcons.PlaySolid,
                        contentDescription =
                            stringResource(if (isPlaying) R.string.player_pause else R.string.player_play),
                        tint = Color.White,
                        modifier = Modifier.size(48.dp),
                    )
                }

                IconButton(
                    onClick = {
                        val raw = exoPlayer.currentPosition + 10_000L
                        val target = if (durationMs > 0L) raw.coerceAtMost(durationMs) else raw
                        exoPlayer.seekTo(target)
                        currentPositionMs = target
                    },
                    modifier = Modifier.testTag("player_forward_10_button"),
                ) {
                    Icon(
                        imageVector = LarkIcons.Forward10,
                        contentDescription = stringResource(R.string.player_forward_10),
                        tint = Color.White,
                        modifier = Modifier.size(36.dp),
                    )
                }
            }
        }

        if (playbackError != null) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = LarkPalette.SheetBackground.copy(alpha = 0.94f),
                border = BorderStroke(1.dp, LarkPalette.SheetBorder),
                modifier =
                    Modifier.align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(top = 64.dp, start = 24.dp, end = 24.dp)
                        .testTag("player_error_overlay"),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.player_error_title),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = Color.White,
                    )
                    Text(
                        text = playbackError ?: stringResource(R.string.player_error_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFD5D7DC),
                    )
                    Surface(
                        onClick = {
                            playbackError = null
                            isBuffering = true
                            exoPlayer.prepare()
                            exoPlayer.play()
                        },
                        shape = RoundedCornerShape(999.dp),
                        color = LarkPalette.AccentOrange,
                        modifier = Modifier.minimumInteractiveComponentSize().padding(top = 4.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.player_retry),
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }

        if (isBuffering && playbackError == null) {
            CircularProgressIndicator(
                modifier = Modifier.size(46.dp).align(Alignment.Center),
                color = Color.White,
                strokeWidth = 3.dp,
            )
        }

        doubleTapFeedback?.let { feedback ->
            Surface(
                shape = CircleShape,
                color = LarkPalette.SheetBackground.copy(alpha = 0.9f),
                modifier =
                    Modifier.align(
                            if (feedback.isForward) Alignment.CenterEnd else Alignment.CenterStart
                        )
                        .padding(horizontal = 48.dp)
                        .size(70.dp),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector =
                            if (feedback.isForward) LarkIcons.Forward10
                            else LarkIcons.Rewind10,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(30.dp),
                    )
                    Text(
                        text = if (feedback.isForward) "+10s" else "-10s",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = Color.White,
                    )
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
                shape = RoundedCornerShape(18.dp),
                color = LarkPalette.SheetBackground.copy(alpha = 0.92f),
                border = BorderStroke(1.dp, LarkPalette.SheetBorder),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    when (val overlay = gestureOverlay) {
                        is GestureHudOverlay.Volume -> {
                            Icon(LarkIcons.VolumeHud, null, tint = LarkPalette.AccentOrange)
                            Text(
                                text = stringResource(R.string.player_volume_hud, overlay.percent),
                                color = Color.White,
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                        is GestureHudOverlay.Brightness -> {
                            Icon(LarkIcons.BrightnessHud, null, tint = LarkPalette.AccentOrange)
                            Text(
                                text = stringResource(R.string.player_brightness_hud, overlay.percent),
                                color = Color.White,
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                        is GestureHudOverlay.Seek -> {
                            val sign = if (overlay.deltaSec >= 0) "+${overlay.deltaSec}s" else "${overlay.deltaSec}s"
                            Text(
                                text =
                                    "$sign (${MediaLibraryActions.formatDurationText((overlay.targetMs / 1000L).toInt())})",
                                color = LarkPalette.AccentOrange,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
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
                    color = LarkPalette.DarkButtonBg,
                    border = BorderStroke(1.dp, LarkPalette.AccentOrange.copy(alpha = 0.7f)),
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
                            imageVector = LarkIcons.LockClosed,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(R.string.player_unlock_screen),
                            color = Color.White,
                            style = MaterialTheme.typography.labelLarge,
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
                // Lark Top Bar: < Title ... [1/N] [1x] [⋮]
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(Color.Black.copy(alpha = 0.85f), Color.Transparent)
                                )
                            )
                            .statusBarsPadding()
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("player_close_button"),
                    ) {
                        Icon(
                            imageVector = LarkIcons.BackChevron,
                            contentDescription = stringResource(R.string.cd_close),
                            tint = Color.White,
                            modifier = Modifier.size(26.dp),
                        )
                    }

                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                        ),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(end = 6.dp),
                    )

                    if (pageCounterLabel != null) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = LarkPalette.DarkButtonBg,
                            border = BorderStroke(1.dp, LarkPalette.DarkButtonBorder),
                            modifier = Modifier.padding(end = 4.dp).testTag("media_viewer_counter_badge"),
                        ) {
                            Text(
                                text = pageCounterLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }

                    // Lark Speed gauge button (e.g., 1x)
                    Surface(
                        onClick = { showSpeedSheet = true },
                        shape = RoundedCornerShape(999.dp),
                        color = Color.Transparent,
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("player_speed_button"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = LarkIcons.SpeedDial,
                                contentDescription = stringResource(R.string.player_speed),
                                tint = Color.White,
                                modifier = Modifier.size(19.dp),
                            )
                            Text(
                                text = formatCompactSpeedLabel(playbackSpeed),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = Color.White,
                            )
                        }
                    }

                    IconButton(
                        onClick = { showMoreSheet = true },
                        modifier = Modifier.testTag("player_settings_button"),
                    ) {
                        Icon(
                            imageVector = LarkIcons.MoreDots,
                            contentDescription = stringResource(R.string.player_more_cd),
                            tint = Color.White,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }

                // Lark Bottom Controls: Seekbar + Timestamps + Play/Pause & 4 circular action buttons
                Column(
                    modifier =
                        Modifier.fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))
                                )
                            )
                            .navigationBarsPadding()
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                ) {
                    val progressFraction =
                        if (durationMs > 0L) (currentPositionMs.toFloat() / durationMs).coerceIn(0f, 1f)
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
                        thumb = {
                            Box(
                                modifier =
                                    Modifier.size(12.dp)
                                        .clip(CircleShape)
                                        .background(LarkPalette.AccentOrange)
                            )
                        },
                        track = { sliderState ->
                            SliderDefaults.Track(
                                sliderState = sliderState,
                                modifier = Modifier.height(3.dp),
                                colors =
                                    SliderDefaults.colors(
                                        thumbColor = LarkPalette.AccentOrange,
                                        activeTrackColor = LarkPalette.AccentOrange,
                                        inactiveTrackColor = Color.White.copy(alpha = 0.24f),
                                    ),
                                thumbTrackGapSize = 0.dp,
                                drawStopIndicator = null,
                            )
                        },
                        colors =
                            SliderDefaults.colors(
                                thumbColor = LarkPalette.AccentOrange,
                                activeTrackColor = LarkPalette.AccentOrange,
                                inactiveTrackColor = Color.White.copy(alpha = 0.24f),
                            ),
                        modifier = Modifier.fillMaxWidth().testTag("player_seek_slider"),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = MediaLibraryActions.formatDurationText((currentPositionMs / 1000L).toInt()),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFD5D7DC),
                        )
                        Text(
                            text = MediaLibraryActions.formatDurationText((durationMs / 1000L).toInt()),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFD5D7DC),
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Lark 4 circular bottom buttons + Play/Pause
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // Play/Pause toggle (always accessible in bottom bar + preserves testTag)
                        Surface(
                            onClick = {
                                if (exoPlayer.isPlaying) {
                                    exoPlayer.pause()
                                } else {
                                    hasStartedPlayback = true
                                    exoPlayer.play()
                                }
                            },
                            shape = CircleShape,
                            color = LarkPalette.DarkButtonBg,
                            border = BorderStroke(1.dp, LarkPalette.DarkButtonBorder),
                            modifier = Modifier.size(48.dp).testTag("player_play_pause_button"),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector =
                                        if (isPlaying) LarkIcons.PauseSolid else LarkIcons.PlaySolid,
                                    contentDescription =
                                        stringResource(if (isPlaying) R.string.player_pause else R.string.player_play),
                                    tint = Color.White,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }

                        // Headphones -> Switch Video to Lark Audio Player (preserving position & state)
                        Surface(
                            onClick = {
                                val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                                val wasPlaying = exoPlayer.isPlaying || exoPlayer.playWhenReady
                                exoPlayer.pause()
                                onSwitchToAudioMode(pos, wasPlaying)
                            },
                            shape = CircleShape,
                            color = LarkPalette.DarkButtonBg,
                            border = BorderStroke(1.dp, LarkPalette.DarkButtonBorder),
                            modifier = Modifier.size(48.dp).testTag("player_switch_audio_button"),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = LarkIcons.Headphones,
                                    contentDescription = stringResource(R.string.player_switch_to_audio),
                                    tint = Color.White,
                                    modifier = Modifier.size(21.dp),
                                )
                            }
                        }

                        // Aspect Ratio / Wide View toggle
                        Surface(
                            onClick = {
                                aspectMode = aspectMode.next()
                                aspectToastVisible = true
                            },
                            shape = CircleShape,
                            color = LarkPalette.DarkButtonBg,
                            border = BorderStroke(1.dp, LarkPalette.DarkButtonBorder),
                            modifier = Modifier.size(48.dp).testTag("player_wide_view_button"),
                        ) {
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Icon(
                                    imageVector = LarkIcons.AspectExpand,
                                    contentDescription = stringResource(aspectMode.labelRes),
                                    tint = Color.White,
                                    modifier = Modifier.size(17.dp),
                                )
                                Text(
                                    text = stringResource(aspectMode.labelRes),
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
                                    color = LarkPalette.AccentOrange,
                                    maxLines = 1,
                                )
                            }
                        }

                        // Lock screen controls
                        Surface(
                            onClick = { isLocked = true },
                            shape = CircleShape,
                            color = LarkPalette.DarkButtonBg,
                            border = BorderStroke(1.dp, LarkPalette.DarkButtonBorder),
                            modifier = Modifier.size(48.dp).testTag("player_lock_button"),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = LarkIcons.LockUnlocked,
                                    contentDescription = stringResource(R.string.player_lock_screen),
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }

                        // Queue sheet
                        Surface(
                            onClick = { showQueueSheet = true },
                            shape = CircleShape,
                            color = LarkPalette.DarkButtonBg,
                            border = BorderStroke(1.dp, LarkPalette.DarkButtonBorder),
                            modifier = Modifier.size(48.dp).testTag("player_queue_button"),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = LarkIcons.QueueList,
                                    contentDescription = stringResource(R.string.player_queue_cd),
                                    tint = Color.White,
                                    modifier = Modifier.size(21.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Power saving dim overlay
        if (isPowerSavingDim) {
            Box(
                modifier =
                    Modifier.fillMaxSize()
                        .background(LarkPalette.PowerSavingOverlay)
                        .clickable { isPowerSavingDim = false }
                        .testTag("player_power_saving_overlay"),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.BrightnessLow,
                        contentDescription = stringResource(R.string.player_power_saving_hint),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(40.dp),
                    )
                    Text(
                        text = stringResource(R.string.player_power_saving_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (showMoreSheet) {
            LarkMoreOptionsSheet(
                title = title,
                subtitle = subtitle,
                thumbnailUrl = thumbnailUrl,
                mediaPath = mediaPath,
                isPicture = false,
                isVideoMode = true,
                canSwitchAudioVideo = true,
                canHideToVault = canHideToVault,
                isPowerSavingDim = isPowerSavingDim,
                onRename = { showRenameDialog = true },
                onSwitchAudioVideo = {
                    val resumePos = exoPlayer.currentPosition.coerceAtLeast(0L)
                    val wasPlaying = exoPlayer.isPlaying || exoPlayer.playWhenReady
                    exoPlayer.pause()
                    onSwitchToAudioMode(resumePos, wasPlaying)
                },
                onOpenEqualizer = { showEqSheet = true },
                onShare = onShareMedia,
                onOpenSpeed = { showSpeedSheet = true },
                onOpenSleepTimer = { showSleepSheet = true },
                onTogglePowerSaving = { isPowerSavingDim = !isPowerSavingDim },
                onHideToVault = {
                    coroutineScope.launch {
                        PlayerRuntimeBridge.hideToVault(
                            context = context,
                            mediaPath = mediaPath,
                            idHint = itemId,
                            title = title,
                            category = MediaItemCategory.Video,
                        ).onSuccess { moved ->
                            if (moved) onItemRemoved()
                        }
                    }
                },
                onOpenExternal = { FileUtil.openFile(mediaPath, hintTitle = title) {} },
                onDelete = {
                    coroutineScope.launch {
                        PlayerRuntimeBridge.deleteToTrash(context, mediaPath, itemId).onSuccess { ok ->
                            if (ok) onItemRemoved()
                        }
                    }
                },
                onDismiss = { showMoreSheet = false },
            )
        }

        if (showSpeedSheet) {
            LarkSpeedSheet(
                currentSpeed = playbackSpeed,
                onSpeedSelected = { playbackSpeed = it },
                onDismiss = { showSpeedSheet = false },
            )
        }

        if (showSleepSheet) {
            LarkSleepTimerSheet(
                selectedMinutes = sleepMinutes,
                playLastOneToEnd = sleepEndOfTrack,
                onSelectMinutes = { sleepMinutes = it },
                onToggleEndOfTrack = { enabled ->
                    sleepEndOfTrack = enabled
                    PlayerRuntimeBridge.updateSleepEndOfTrack(enabled)
                },
                onDismiss = { showSleepSheet = false },
            )
        }

        if (showQueueSheet) {
            val progressFraction =
                if (durationMs > 0L) (currentPositionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
            LarkQueueSheet(
                allTracks =
                    allTracks.ifEmpty {
                        listOf(MediaViewerItem(itemId, mediaPath, title, subtitle, MediaItemCategory.Video, thumbnailUrl))
                    },
                currentIndex = currentIndex,
                isPlaying = isPlaying,
                progressFraction = progressFraction,
                repeatMode = repeatMode,
                isShuffle = isShuffle,
                onTogglePlayPause = {
                    if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                },
                onSetRepeatMode = { repeatMode = it },
                onToggleShuffle = { isShuffle = !isShuffle },
                onSelectTrack = { idx ->
                    showQueueSheet = false
                    onSelectTrack(idx)
                },
                onDismiss = { showQueueSheet = false },
            )
        }

        if (showEqSheet) {
            val progressFraction =
                if (durationMs > 0L) (currentPositionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
            EqualizerSheet(
                title = title,
                subtitle = subtitle,
                thumbnailUrl = thumbnailUrl,
                mediaPath = mediaPath,
                isPlaying = isPlaying,
                progressFraction = progressFraction,
                eqEnabled = eqEnabled,
                selectedPresetIndex = eqPresetIndex,
                bandsDb = eqBands,
                onTogglePlayPause = {
                    if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                },
                onToggleEnabled = { enabled ->
                    eqEnabled = enabled
                    PlayerRuntimeBridge.updateEqualizerEnabled(enabled)
                },
                onSelectPreset = { presetIdx ->
                    eqPresetIndex = presetIdx
                    eqBands =
                        resolveEqBandsForSelection(
                            presetIdx,
                            PlayerRuntimeBridge.currentSettings().equalizerCustomBands,
                        )
                    PlayerRuntimeBridge.updateEqualizerPreset(presetIdx)
                },
                onBandChanged = { bandIdx, newDb ->
                    val updated = eqBands.toMutableList().also { it[bandIdx] = newDb }
                    eqBands = updated
                    eqPresetIndex = 0
                    eqEnabled = true
                    PlayerRuntimeBridge.updateEqualizerEnabled(true)
                    PlayerRuntimeBridge.updateEqualizerPreset(0, updated)
                },
                onDismiss = { showEqSheet = false },
            )
        }

        if (showRenameDialog) {
            LarkRenameDialog(
                initialTitle = title,
                onConfirmRename = { newName ->
                    showRenameDialog = false
                    coroutineScope.launch {
                        PlayerRuntimeBridge.renameMedia(context, mediaPath, itemId, newName)
                            .onSuccess { updatedPath ->
                                onItemRenamed(newName, updatedPath)
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.player_rename_success, newName),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                            .onFailure {
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.player_rename_failed),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                    }
                },
                onDismiss = { showRenameDialog = false },
            )
        }
    }
}
