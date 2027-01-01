package com.bettertube.app.ui.components.player

import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import coil.compose.AsyncImage
import com.bettertube.app.R
import com.bettertube.app.player.BetterTubePlayerController
import com.bettertube.app.player.MiniPlayerTrack
import com.bettertube.app.ui.components.MediaViewerItem
import com.bettertube.app.util.FileUtil
import com.bettertube.app.util.LocalVideoThumbKey
import com.bettertube.app.util.MediaItemCategory
import com.bettertube.app.util.MediaLibraryActions
import com.bettertube.app.util.VaultMediaStreaming
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioPlayerContent(
    itemId: String = "",
    mediaPath: String,
    title: String,
    subtitle: String?,
    thumbnailUrl: String?,
    isCurrentPage: Boolean,
    autoPlayOnOpen: Boolean,
    initialPositionMs: Long = 0L,
    pageCounterLabel: String?,
    allTracks: List<MediaViewerItem>,
    currentIndex: Int,
    isFromVideoMode: Boolean = false,
    canHideToVault: Boolean = true,
    hasPrev: Boolean,
    hasNext: Boolean,
    onBackToVideo: ((positionMs: Long, wasPlaying: Boolean) -> Unit)? = null,
    onPrevTrack: () -> Unit,
    onNextTrack: () -> Unit,
    onSelectTrack: (Int) -> Unit,
    onShareMedia: () -> Unit,
    onItemRenamed: (newTitle: String, newPath: String) -> Unit = { _, _ -> },
    onItemRemoved: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val imageLoader = remember(context) { VaultMediaStreaming.getVaultImageLoader(context) }
    val initialSettings = remember { PlayerRuntimeBridge.currentSettings() }

    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var repeatMode by remember { mutableStateOf(PlayerRepeatMode.Off) }
    var isShuffle by remember { mutableStateOf(false) }
    var sleepMinutes by remember { mutableIntStateOf(0) }
    var sleepEndOfTrack by remember { mutableStateOf(initialSettings.sleepEndOfTrack) }
    var sleepRemainingSec by remember { mutableLongStateOf(0L) }
    var isFavorite by remember(mediaPath) { mutableStateOf(PlayerRuntimeBridge.isFavorite(mediaPath)) }
    var isPowerSavingDim by remember { mutableStateOf(false) }

    var showQueueSheet by remember { mutableStateOf(false) }
    var showMoreSheet by remember { mutableStateOf(false) }
    var showEqSheet by remember { mutableStateOf(false) }
    var showSpeedSheet by remember { mutableStateOf(false) }
    var showSleepSheet by remember { mutableStateOf(false) }
    var showLyricsSheet by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var sidecarLyrics by remember(mediaPath) { mutableStateOf<String?>(null) }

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
    var isSeeking by remember { mutableStateOf(false) }
    var seekSliderPos by remember { mutableFloatStateOf(0f) }
    var sessionCounted by remember(mediaPath) { mutableStateOf(false) }
    var playbackError by remember(mediaPath) { mutableStateOf<String?>(null) }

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
                        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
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

    LaunchedEffect(mediaPath) {
        sidecarLyrics = PlayerRuntimeBridge.loadSidecarLyrics(mediaPath)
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
                    isAudio = true,
                    deltaSeconds = accSec,
                    title = title,
                    creator = subtitle.orEmpty(),
                )
                accSec = 0
            }
        }
        if (accSec > 0) {
            PlayerRuntimeBridge.recordPlaytime(
                isAudio = true,
                deltaSeconds = accSec,
                title = title,
                creator = subtitle.orEmpty(),
            )
        }
    }

    DisposableEffect(exoPlayer, isCurrentPage) {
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
                    playbackError = error.localizedMessage ?: context.getString(R.string.player_error_body)
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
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
        onDispose { exoPlayer.removeListener(listener) }
    }

    val handleDismissWithBackgroundAudio: () -> Unit = {
        val shouldContinueInBackground =
            exoPlayer.isPlaying && !mediaPath.endsWith(".sec", ignoreCase = true)
        if (shouldContinueInBackground) {
            val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
            val dur = exoPlayer.duration.coerceAtLeast(durationMs)
            val currentTrack =
                MiniPlayerTrack(
                    id = itemId.ifBlank { mediaPath },
                    title = title,
                    artist = subtitle.orEmpty(),
                    artworkUrl = thumbnailUrl.orEmpty(),
                    sourceUri = mediaPath,
                    isVideoBacked = isFromVideoMode,
                    durationMs = dur,
                )
            val queue =
                allTracks
                    .filter { !it.mediaPath.endsWith(".sec", ignoreCase = true) && it.category != MediaItemCategory.Picture }
                    .map { t ->
                        MiniPlayerTrack(
                            id = t.id.ifBlank { t.mediaPath },
                            title = t.title,
                            artist = t.subtitle.orEmpty(),
                            artworkUrl = t.thumbnailUrl.orEmpty(),
                            sourceUri = t.mediaPath,
                            isVideoBacked = t.category == MediaItemCategory.Video,
                        )
                    }
                    .ifEmpty { listOf(currentTrack) }
            exoPlayer.pause()
            BetterTubePlayerController.playTrack(
                context = context,
                track = currentTrack,
                queue = queue,
                startPositionMs = pos,
                autoPlay = true,
            )
        }
        onDismiss()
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

    val progressFraction =
        if (durationMs > 0L) (currentPositionMs.toFloat() / durationMs).coerceIn(0f, 1f)
        else 0f

    Box(
        modifier =
            Modifier.fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(LarkPalette.AudioGradientTop, LarkPalette.AudioGradientBottom)
                    )
                ),
    ) {
        Column(
            modifier =
                Modifier.fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Top bar: Back chevron + optional counter badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                IconButton(
                    onClick = handleDismissWithBackgroundAudio,
                    modifier = Modifier.testTag("player_close_button"),
                ) {
                    Icon(
                        imageVector = LarkIcons.BackChevron,
                        contentDescription = stringResource(R.string.cd_close),
                        tint = Color.White,
                        modifier = Modifier.size(26.dp),
                    )
                }

                if (pageCounterLabel != null) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = LarkPalette.SheetSurface,
                        border = BorderStroke(1.dp, LarkPalette.SheetBorder),
                        modifier = Modifier.testTag("media_viewer_counter_badge"),
                    ) {
                        Text(
                            text = pageCounterLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.width(48.dp))
                }

                Spacer(modifier = Modifier.width(48.dp))
            }

            Spacer(modifier = Modifier.weight(0.2f))

            // Lark Rounded Square Album Artwork + Optional "Back to video" pill
            val resolvedThumb =
                remember(thumbnailUrl, mediaPath) {
                    thumbnailUrl?.takeIf { it.isNotBlank() }
                        ?: mediaPath.takeIf { it.isNotBlank() }?.let { LocalVideoThumbKey(it) }
                }

            Box(
                modifier = Modifier.fillMaxWidth().weight(2.2f),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier =
                        Modifier.fillMaxHeight()
                            .widthIn(max = 330.dp)
                            .aspectRatio(1f, matchHeightConstraintsFirst = true)
                            .shadow(22.dp, RoundedCornerShape(24.dp))
                            .clip(RoundedCornerShape(24.dp))
                            .background(LarkPalette.SheetSurface),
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
                    } else {
                        Box(
                            modifier =
                                Modifier.fillMaxSize()
                                    .background(
                                        Brush.linearGradient(
                                            colors = listOf(Color(0xFF232329), Color(0xFF141418))
                                        )
                                    ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = LarkIcons.MusicClef,
                                contentDescription = title,
                                tint = LarkPalette.AccentOrange.copy(alpha = 0.85f),
                                modifier = Modifier.size(72.dp),
                            )
                        }
                    }
                }

                if (isFromVideoMode && onBackToVideo != null) {
                    Surface(
                        onClick = {
                            val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                            val wasPlaying = exoPlayer.isPlaying || exoPlayer.playWhenReady
                            exoPlayer.pause()
                            onBackToVideo(pos, wasPlaying)
                        },
                        shape = RoundedCornerShape(999.dp),
                        color = Color.Black.copy(alpha = 0.68f),
                        modifier =
                            Modifier.align(Alignment.BottomCenter)
                                .padding(bottom = 14.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("player_back_to_video_button"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = LarkIcons.BackToVideoArrow,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = stringResource(R.string.player_back_to_video),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = Color.White,
                            )
                        }
                    }
                }
            }

            if (playbackError != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = LarkPalette.SheetSurface,
                    border = BorderStroke(1.dp, LarkPalette.SheetBorder),
                    modifier = Modifier.fillMaxWidth().testTag("player_error_banner"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = playbackError ?: stringResource(R.string.player_error_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFE4E4E7),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Surface(
                            onClick = {
                                playbackError = null
                                exoPlayer.prepare()
                                exoPlayer.play()
                            },
                            shape = RoundedCornerShape(999.dp),
                            color = LarkPalette.AccentOrange,
                            modifier = Modifier.minimumInteractiveComponentSize().padding(start = 8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.player_retry),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.weight(0.25f))

            // Track Title + Subtitle + Heart + More Menu (crisp Lark light typography)
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = title,
                    style =
                        MaterialTheme.typography.headlineSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp,
                            lineHeight = 25.sp,
                        ),
                    color = Color(0xFFF4F4F5),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().testTag("audio_player_gold_title"),
                )

                Spacer(modifier = Modifier.height(4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text =
                            subtitle?.takeIf { it.isNotBlank() }
                                ?: stringResource(R.string.player_audio_now_playing),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )

                    IconButton(
                        onClick = { isFavorite = PlayerRuntimeBridge.toggleFavorite(mediaPath) },
                        modifier = Modifier.testTag("player_favorite_button"),
                    ) {
                        Icon(
                            imageVector =
                                if (isFavorite) LarkIcons.FavoriteFilled else LarkIcons.FavoriteOutline,
                            contentDescription = stringResource(R.string.player_favorite_cd),
                            tint = if (isFavorite) LarkPalette.AccentOrange else Color(0xFFE4E4E7),
                            modifier = Modifier.size(23.dp),
                        )
                    }

                    IconButton(
                        onClick = { showMoreSheet = true },
                        modifier = Modifier.testTag("player_settings_button"),
                    ) {
                        Icon(
                            imageVector = LarkIcons.MoreDots,
                            contentDescription = stringResource(R.string.player_more_cd),
                            tint = Color(0xFFE4E4E7),
                            modifier = Modifier.size(23.dp),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Thin Lark Seekbar with 12dp circular thumb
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
                                inactiveTrackColor = Color.White.copy(alpha = 0.22f),
                            ),
                        thumbTrackGapSize = 0.dp,
                        drawStopIndicator = null,
                    )
                },
                colors =
                    SliderDefaults.colors(
                        thumbColor = LarkPalette.AccentOrange,
                        activeTrackColor = LarkPalette.AccentOrange,
                        inactiveTrackColor = Color.White.copy(alpha = 0.22f),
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
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = MediaLibraryActions.formatDurationText((durationMs / 1000L).toInt()),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(modifier = Modifier.weight(0.25f))

            // Center Tangerine Transport Cluster
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (allTracks.size > 1) {
                    IconButton(
                        onClick = onPrevTrack,
                        enabled = hasPrev,
                        modifier = Modifier.testTag("player_prev_button"),
                    ) {
                        Icon(
                            imageVector = LarkIcons.SkipPrev,
                            contentDescription = stringResource(R.string.player_prev_track),
                            tint = if (hasPrev) Color.White else Color(0xFF52525B),
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }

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
                        tint = LarkPalette.AccentOrange,
                        modifier = Modifier.size(36.dp),
                    )
                }

                Box(
                    modifier =
                        Modifier.size(72.dp)
                            .clip(RoundedCornerShape(22.dp))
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
                        imageVector = if (isPlaying) LarkIcons.PauseSolid else LarkIcons.PlaySolid,
                        contentDescription =
                            stringResource(if (isPlaying) R.string.player_pause else R.string.player_play),
                        tint = LarkPalette.AccentOrange,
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
                        tint = LarkPalette.AccentOrange,
                        modifier = Modifier.size(36.dp),
                    )
                }

                if (allTracks.size > 1) {
                    IconButton(
                        onClick = onNextTrack,
                        enabled = hasNext,
                        modifier = Modifier.testTag("player_next_button"),
                    ) {
                        Icon(
                            imageVector = LarkIcons.SkipNext,
                            contentDescription = stringResource(R.string.player_next_track),
                            tint = if (hasNext) Color.White else Color(0xFF52525B),
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.weight(0.3f))

            // Bottom Bar: EQ ON/OFF | [Lyrics] pill | Queue
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier =
                        Modifier.minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { showEqSheet = true }
                            .padding(horizontal = 8.dp, vertical = 8.dp)
                            .testTag("player_eq_button"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = LarkIcons.EqualizerBars,
                        contentDescription = stringResource(R.string.player_equalizer_title),
                        tint = if (eqEnabled) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        text = if (eqEnabled) "ON" else "OFF",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (eqEnabled) LarkPalette.AccentOrange else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Surface(
                    onClick = { showLyricsSheet = true },
                    shape = RoundedCornerShape(999.dp),
                    color = LarkPalette.SheetSurface,
                    border = BorderStroke(1.dp, LarkPalette.SheetBorder),
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("player_lyrics_button"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = LarkIcons.LyricsBubble,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(R.string.player_lyrics),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = Color(0xFFE4E4E7),
                        )
                    }
                }

                IconButton(
                    onClick = { showQueueSheet = true },
                    modifier = Modifier.testTag("player_queue_button"),
                ) {
                    Icon(
                        imageVector = LarkIcons.QueueList,
                        contentDescription = stringResource(R.string.player_queue_cd),
                        tint = Color.White,
                        modifier = Modifier.size(23.dp),
                    )
                }
            }
        }

        if (isPowerSavingDim) {
            Box(
                modifier =
                    Modifier.fillMaxSize()
                        .background(LarkPalette.PowerSavingOverlay)
                        .clickable { isPowerSavingDim = false }
                        .testTag("player_power_saving_overlay"),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.player_power_saving_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFF6B707B),
                )
            }
        }

        if (showQueueSheet) {
            LarkQueueSheet(
                allTracks = allTracks,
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

        if (showMoreSheet) {
            LarkMoreOptionsSheet(
                title = title,
                subtitle = subtitle,
                thumbnailUrl = thumbnailUrl,
                mediaPath = mediaPath,
                isPicture = false,
                isVideoMode = false,
                canSwitchAudioVideo = isFromVideoMode && onBackToVideo != null,
                canHideToVault = canHideToVault,
                isPowerSavingDim = isPowerSavingDim,
                onRename = { showRenameDialog = true },
                onSwitchAudioVideo = {
                    val resumePos = exoPlayer.currentPosition.coerceAtLeast(0L)
                    val wasPlaying = exoPlayer.isPlaying || exoPlayer.playWhenReady
                    exoPlayer.pause()
                    onBackToVideo?.invoke(resumePos, wasPlaying)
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
                            category = MediaItemCategory.Music,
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

        if (showLyricsSheet) {
            LarkLyricsSheet(
                title = title,
                lyricsText = sidecarLyrics,
                onDismiss = { showLyricsSheet = false },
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
