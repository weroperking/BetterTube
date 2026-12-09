package com.bettertube.app.ui.components

import android.app.Activity
import android.net.Uri
import android.os.Build
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Forward10
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Replay10
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.bettertube.app.R
import com.bettertube.app.ui.theme.betterTubeColors
import com.bettertube.app.util.FileUtil
import com.bettertube.app.util.MediaItemCategory
import com.bettertube.app.util.MediaLibraryActions
import com.bettertube.app.util.VaultMediaStreaming
import java.io.File
import kotlinx.coroutines.delay

@Immutable
data class MediaViewerItem(
    val id: String,
    val mediaPath: String,
    val title: String,
    val subtitle: String? = null,
    val category: MediaItemCategory,
    val thumbnailUrl: String? = null,
)

@Composable
fun InternalMediaViewerDialog(
    mediaPath: String,
    title: String,
    subtitle: String? = null,
    category: MediaItemCategory,
    onDismiss: () -> Unit,
) {
    InternalMediaViewerDialog(
        items =
            listOf(
                MediaViewerItem(
                    id = mediaPath,
                    mediaPath = mediaPath,
                    title = title,
                    subtitle = subtitle,
                    category = category,
                )
            ),
        initialIndex = 0,
        onDismiss = onDismiss,
    )
}

@Composable
fun InternalMediaViewerDialog(
    items: List<MediaViewerItem>,
    initialIndex: Int = 0,
    autoPlayInitialItem: Boolean = false,
    onDismiss: () -> Unit,
) {
    if (items.isEmpty()) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }

    val safeInitial = initialIndex.coerceIn(0, items.lastIndex)
    val pagerState = rememberPagerState(initialPage = safeInitial, pageCount = { items.size })
    var hasSwipedBetweenPages by remember { mutableStateOf(false) }
    var isActivePageZoomed by remember { mutableStateOf(false) }

    LaunchedEffect(pagerState.currentPage) {
        isActivePageZoomed = false
        if (pagerState.currentPage != safeInitial) {
            hasSwipedBetweenPages = true
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties =
            DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color.Black,
        ) {
            BackHandler(onBack = onDismiss)

            HorizontalPager(
                state = pagerState,
                key = { page -> items[page].id },
                userScrollEnabled = !isActivePageZoomed,
                beyondViewportPageCount = 1,
                modifier = Modifier.fillMaxSize().testTag("media_viewer_pager"),
            ) { pageIndex ->
                val item = items[pageIndex]
                val isCurrentPage = pagerState.currentPage == pageIndex
                val counterLabel =
                    if (items.size > 1) {
                        stringResource(R.string.media_viewer_counter, pageIndex + 1, items.size)
                    } else {
                        null
                    }
                val autoPlayOnOpen =
                    autoPlayInitialItem && pageIndex == safeInitial && !hasSwipedBetweenPages

                when (item.category) {
                    MediaItemCategory.Picture -> {
                        InternalImageViewer(
                            mediaPath = item.mediaPath,
                            title = item.title,
                            pageCounterLabel = counterLabel,
                            isCurrentPage = isCurrentPage,
                            onZoomStateChanged = { zoomed ->
                                if (isCurrentPage) {
                                    isActivePageZoomed = zoomed
                                }
                            },
                            onDismiss = onDismiss,
                        )
                    }
                    MediaItemCategory.Video,
                    MediaItemCategory.Music -> {
                        InternalAudioVideoPlayer(
                            mediaPath = item.mediaPath,
                            title = item.title,
                            subtitle = item.subtitle,
                            thumbnailUrl = item.thumbnailUrl,
                            isVideo = item.category == MediaItemCategory.Video,
                            isCurrentPage = isCurrentPage,
                            autoPlayOnOpen = autoPlayOnOpen,
                            pageCounterLabel = counterLabel,
                            onDismiss = onDismiss,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InternalImageViewer(
    mediaPath: String,
    title: String,
    pageCounterLabel: String?,
    isCurrentPage: Boolean,
    onZoomStateChanged: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val imageLoader = remember(context) { VaultMediaStreaming.getVaultImageLoader(context) }

    val model =
        remember(mediaPath) {
            if (mediaPath.startsWith("content://")) {
                Uri.parse(mediaPath)
            } else {
                File(mediaPath)
            }
        }

    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(isCurrentPage) {
        if (!isCurrentPage && scale != 1f) {
            scale = 1f
            offsetX = 0f
            offsetY = 0f
            onZoomStateChanged(false)
        }
    }

    Box(
        modifier =
            Modifier.fillMaxSize()
                .background(Color.Black)
                .pointerInput(isCurrentPage) {
                    detectTapGestures(
                        onDoubleTap = {
                            if (scale > 1.02f) {
                                scale = 1f
                                offsetX = 0f
                                offsetY = 0f
                                onZoomStateChanged(false)
                            } else {
                                scale = 2.5f
                                onZoomStateChanged(true)
                            }
                        }
                    )
                }
                .pointerInput(isCurrentPage) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val event = awaitPointerEvent()
                            val pressedCount = event.changes.count { it.pressed }
                            if (pressedCount > 1 || scale > 1.02f) {
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                val nextScale = (scale * zoomChange).coerceIn(1f, 5f)
                                scale = nextScale
                                if (nextScale > 1.02f) {
                                    offsetX += panChange.x
                                    offsetY += panChange.y
                                } else {
                                    offsetX = 0f
                                    offsetY = 0f
                                }
                                onZoomStateChanged(nextScale > 1.02f)
                                event.changes.forEach { change ->
                                    if (change.positionChanged()) change.consume()
                                }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                },
    ) {
        AsyncImage(
            model =
                ImageRequest.Builder(context)
                    .data(model)
                    .crossfade(true)
                    .build(),
            imageLoader = imageLoader,
            contentDescription = title,
            contentScale = ContentScale.Fit,
            modifier =
                Modifier.fillMaxSize()
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offsetX,
                        translationY = offsetY,
                    ),
        )

        // Top Header Overlay
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(48.dp).testTag("image_viewer_close_button"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = stringResource(R.string.cd_close),
                    tint = Color.White,
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.player_image_viewer),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (pageCounterLabel != null) {
                ViewerPageCounterPill(label = pageCounterLabel)
            }
            IconButton(
                onClick = {
                    FileUtil.openFile(mediaPath, hintTitle = title) {}
                },
                modifier = Modifier.size(48.dp).testTag("image_viewer_external_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                    contentDescription = stringResource(R.string.player_open_external),
                    tint = Color.White,
                )
            }
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun InternalAudioVideoPlayer(
    mediaPath: String,
    title: String,
    subtitle: String?,
    thumbnailUrl: String?,
    isVideo: Boolean,
    isCurrentPage: Boolean,
    autoPlayOnOpen: Boolean,
    pageCounterLabel: String?,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val imageLoader = remember(context) { VaultMediaStreaming.getVaultImageLoader(context) }
    var isWideView by remember { mutableStateOf(false) }
    var hasStartedPlayback by remember(mediaPath, autoPlayOnOpen) { mutableStateOf(autoPlayOnOpen) }
    var isPlaying by remember { mutableStateOf(autoPlayOnOpen) }
    var currentPositionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var isBuffering by remember { mutableStateOf(autoPlayOnOpen) }
    var controlsVisible by remember { mutableStateOf(true) }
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
                    val mediaUri =
                        if (mediaPath.startsWith("content://")) {
                            Uri.parse(mediaPath)
                        } else {
                            Uri.fromFile(File(mediaPath))
                        }
                    setMediaItem(MediaItem.fromUri(mediaUri))
                    prepare()
                    playWhenReady = autoPlayOnOpen && isCurrentPage
                }
        }

    LaunchedEffect(isCurrentPage, exoPlayer) {
        if (!isCurrentPage && exoPlayer.isPlaying) {
            exoPlayer.pause()
        }
    }

    DisposableEffect(exoPlayer, isCurrentPage, isVideo) {
        val listener =
            object : Player.Listener {
                override fun onIsPlayingChanged(playing: Boolean) {
                    isPlaying = playing
                    if (playing) {
                        hasStartedPlayback = true
                    }
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    isBuffering =
                        playbackState == Player.STATE_BUFFERING &&
                            (exoPlayer.playWhenReady || hasStartedPlayback)
                    if (playbackState == Player.STATE_READY) {
                        durationMs = exoPlayer.duration.coerceAtLeast(0L)
                    }
                }
            }
        exoPlayer.addListener(listener)

        val window = (context as? Activity)?.window
        if (isVideo && isCurrentPage) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }

        onDispose {
            if (isVideo) {
                window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
            exoPlayer.removeListener(listener)
        }
    }

    DisposableEffect(exoPlayer) {
        onDispose {
            exoPlayer.release()
        }
    }

    // Progress polling loop
    LaunchedEffect(exoPlayer, isSeeking, isCurrentPage) {
        while (isCurrentPage) {
            if (!isSeeking) {
                currentPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                durationMs = exoPlayer.duration.coerceAtLeast(0L)
            }
            delay(300L)
        }
    }

    // Auto-hide controls for video when actively playing
    LaunchedEffect(controlsVisible, isPlaying, isVideo, isCurrentPage) {
        if (controlsVisible && isPlaying && isVideo && isCurrentPage) {
            delay(4000L)
            controlsVisible = false
        }
    }

    Box(
        modifier =
            Modifier.fillMaxSize()
                .background(Color.Black)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {
                        if (isVideo) {
                            controlsVisible = !controlsVisible
                        }
                    },
                ),
    ) {
        val resolvedThumbModel: Any? =
            remember(thumbnailUrl) {
                thumbnailUrl
                    ?.takeIf { it.isNotBlank() }
                    ?.let { raw -> if (raw.startsWith("/")) File(raw) else raw }
            }

        if (isVideo) {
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
                            if (isWideView) {
                                AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                            } else {
                                AspectRatioFrameLayout.RESIZE_MODE_FIT
                            }
                    }
                },
                update = { view ->
                    view.resizeMode =
                        if (isWideView) {
                            AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                        } else {
                            AspectRatioFrameLayout.RESIZE_MODE_FIT
                        }
                },
            )

            if (!hasStartedPlayback && resolvedThumbModel != null) {
                AsyncImage(
                    model = resolvedThumbModel,
                    imageLoader = imageLoader,
                    contentDescription = title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        } else {
            // Audio Center Visualizer Card
            Column(
                modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Box(
                    modifier =
                        Modifier.size(140.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.betterTubeColors.accent.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (resolvedThumbModel != null) {
                        AsyncImage(
                            model = resolvedThumbModel,
                            imageLoader = imageLoader,
                            contentDescription = title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.MusicNote,
                            contentDescription = null,
                            tint = MaterialTheme.betterTubeColors.accent,
                            modifier = Modifier.size(68.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(24.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.7f),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        if (isVideo && !hasStartedPlayback && !isPlaying && !isBuffering) {
            Box(
                modifier =
                    Modifier.size(72.dp)
                        .align(Alignment.Center)
                        .clip(CircleShape)
                        .background(MaterialTheme.betterTubeColors.accent.copy(alpha = 0.92f))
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

        // Animated Overlays (Header & Bottom Controls)
        AnimatedVisibility(
            visible = controlsVisible || !isVideo || !hasStartedPlayback,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                // Top Bar
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .background(Color.Black.copy(alpha = 0.65f))
                            .statusBarsPadding()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(48.dp).testTag("player_close_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = stringResource(R.string.cd_close),
                            tint = Color.White,
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style =
                                MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text =
                                subtitle?.takeIf { it.isNotBlank() }
                                    ?: stringResource(
                                        if (isVideo) R.string.player_title
                                        else R.string.player_audio_now_playing
                                    ),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.7f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (pageCounterLabel != null) {
                        ViewerPageCounterPill(label = pageCounterLabel)
                    }
                    if (isVideo) {
                        IconButton(
                            onClick = { isWideView = !isWideView },
                            modifier = Modifier.size(48.dp).testTag("player_wide_view_button"),
                        ) {
                            Icon(
                                imageVector =
                                    if (isWideView) Icons.Outlined.FullscreenExit
                                    else Icons.Outlined.Fullscreen,
                                contentDescription =
                                    stringResource(
                                        if (isWideView) R.string.player_fit_screen
                                        else R.string.player_fill_screen
                                    ),
                                tint = Color.White,
                            )
                        }
                    }
                    IconButton(
                        onClick = { FileUtil.openFile(mediaPath, hintTitle = title) {} },
                        modifier = Modifier.size(48.dp).testTag("player_open_external_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                            contentDescription = stringResource(R.string.player_open_external),
                            tint = Color.White,
                        )
                    }
                }

                // Bottom Controls
                Column(
                    modifier =
                        Modifier.fillMaxWidth()
                            .background(Color.Black.copy(alpha = 0.75f))
                            .navigationBarsPadding()
                            .padding(horizontal = 20.dp, vertical = 14.dp),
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
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.85f),
                        )
                        Text(
                            text = MediaLibraryActions.formatDurationText(totalDurationSec),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.85f),
                        )
                    }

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
                                inactiveTrackColor = Color.White.copy(alpha = 0.3f),
                            ),
                        modifier = Modifier.fillMaxWidth().testTag("player_seek_slider"),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = {
                                val target = (exoPlayer.currentPosition - 10000L).coerceAtLeast(0L)
                                exoPlayer.seekTo(target)
                                currentPositionMs = target
                            },
                            modifier = Modifier.size(52.dp).testTag("player_rewind_10_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Replay10,
                                contentDescription = stringResource(R.string.player_replay_10),
                                tint = Color.White,
                                modifier = Modifier.size(32.dp),
                            )
                        }

                        Spacer(modifier = Modifier.width(28.dp))

                        Box(
                            modifier =
                                Modifier.size(64.dp)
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
                                modifier = Modifier.size(36.dp),
                            )
                        }

                        Spacer(modifier = Modifier.width(28.dp))

                        IconButton(
                            onClick = {
                                val rawTarget = exoPlayer.currentPosition + 10000L
                                val target =
                                    if (durationMs > 0L) rawTarget.coerceAtMost(durationMs)
                                    else rawTarget
                                exoPlayer.seekTo(target)
                                currentPositionMs = target
                            },
                            modifier = Modifier.size(52.dp).testTag("player_forward_10_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Forward10,
                                contentDescription = stringResource(R.string.player_forward_10),
                                tint = Color.White,
                                modifier = Modifier.size(32.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ViewerPageCounterPill(label: String) {
    Surface(
        shape = RoundedCornerShape(50),
        color = Color.White.copy(alpha = 0.16f),
        modifier = Modifier.padding(horizontal = 4.dp).testTag("media_viewer_counter_badge"),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = Color.White,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}
