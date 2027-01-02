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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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

    val isVaultEncrypted = remember(mediaPath) { mediaPath.endsWith(".sec", ignoreCase = true) }
    val isRemoteStream =
        remember(mediaPath) {
            mediaPath.startsWith("http://") ||
                mediaPath.startsWith("https://") ||
                mediaPath.startsWith("btmusic://")
        }

    val controllerState by BetterTubePlayerController.state.collectAsStateWithLifecycle()

    var localSpeed by remember { mutableFloatStateOf(1.0f) }
    var localRepeatMode by remember { mutableStateOf(PlayerRepeatMode.Off) }
    var localShuffle by remember { mutableStateOf(false) }
    var sleepMinutes by remember { mutableIntStateOf(0) }
    var sleepEndOfTrack by remember { mutableStateOf(initialSettings.sleepEndOfTrack) }
    var sleepRemainingSec by remember { mutableLongStateOf(0L) }
    var isFavorite by remember(mediaPath) { mutableStateOf(false) }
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

    val queueMiniTracks =
        remember(
            allTracks,
            itemId,
            mediaPath,
            title,
            subtitle,
            thumbnailUrl,
            isFromVideoMode,
            controllerState?.queue,
        ) {
            val existingQueue = controllerState?.queue.orEmpty()
            allTracks
                .filter {
                    !it.mediaPath.endsWith(".sec", ignoreCase = true) &&
                        it.category != MediaItemCategory.Picture
                }
                .map { t ->
                    val resolvedId = t.id.ifBlank { t.mediaPath }
                    val matched =
                        existingQueue.firstOrNull {
                            it.id == resolvedId || it.sourceUri == t.mediaPath
                        }
                    MiniPlayerTrack(
                        id = resolvedId,
                        title = t.title,
                        artist = t.subtitle.orEmpty(),
                        artworkUrl = t.thumbnailUrl.orEmpty(),
                        sourceUri = t.mediaPath,
                        isVideoBacked =
                            t.category == MediaItemCategory.Video ||
                                (t.mediaPath == mediaPath && isFromVideoMode),
                        pageUrl = matched?.pageUrl.orEmpty(),
                        httpHeaders = matched?.httpHeaders.orEmpty(),
                        durationMs = matched?.durationMs ?: 0L,
                    )
                }
                .ifEmpty {
                    listOf(
                        MiniPlayerTrack(
                            id = itemId.ifBlank { mediaPath },
                            title = title,
                            artist = subtitle.orEmpty(),
                            artworkUrl = thumbnailUrl.orEmpty(),
                            sourceUri = mediaPath,
                            isVideoBacked = isFromVideoMode,
                        )
                    )
                }
        }

    val currentMiniTrack =
        remember(
            queueMiniTracks,
            itemId,
            mediaPath,
            title,
            subtitle,
            thumbnailUrl,
            isFromVideoMode,
        ) {
            val resolvedId = itemId.ifBlank { mediaPath }
            queueMiniTracks.firstOrNull {
                it.id == resolvedId || it.sourceUri == mediaPath
            } ?: MiniPlayerTrack(
                id = resolvedId,
                title = title,
                artist = subtitle.orEmpty(),
                artworkUrl = thumbnailUrl.orEmpty(),
                sourceUri = mediaPath,
                isVideoBacked = isFromVideoMode,
            )
        }

    val isControllerOwningTrack =
        !isVaultEncrypted &&
            controllerState != null &&
            BetterTubePlayerController.isTrackActive(itemId, mediaPath)

    var vaultPlaying by remember(mediaPath) { mutableStateOf(autoPlayOnOpen) }
    var vaultPositionMs by remember(mediaPath) { mutableLongStateOf(initialPositionMs.coerceAtLeast(0L)) }
    var vaultDurationMs by remember(mediaPath) { mutableLongStateOf(0L) }
    var vaultError by remember(mediaPath) { mutableStateOf<String?>(null) }

    var isSeeking by remember { mutableStateOf(false) }
    var seekSliderPos by remember { mutableFloatStateOf(0f) }
    var sessionCounted by remember(mediaPath) { mutableStateOf(false) }

    // For encrypted .sec Vault audio, keep playback strictly private inside an isolated ExoPlayer.
    // All standard local & streaming audio uses BetterTubePlayerController + BetterTubePlaybackService
    // so status-bar / lock-screen controls work immediately and stay active when the app closes.
    val vaultExoPlayer =
        remember(mediaPath, isVaultEncrypted) {
            if (!isVaultEncrypted) {
                null
            } else {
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
        }

    val isPlaying =
        if (isVaultEncrypted) {
            vaultPlaying
        } else if (isControllerOwningTrack) {
            controllerState?.isPlaying == true
        } else {
            false
        }

    val currentPositionMs =
        if (isVaultEncrypted) {
            vaultPositionMs
        } else if (isControllerOwningTrack) {
            controllerState?.positionMs ?: 0L
        } else {
            initialPositionMs.coerceAtLeast(0L)
        }

    val durationMs =
        if (isVaultEncrypted) {
            vaultDurationMs
        } else if (isControllerOwningTrack) {
            controllerState?.durationMs ?: 0L
        } else {
            currentMiniTrack.durationMs
        }

    val playbackError =
        if (isVaultEncrypted) {
            vaultError
        } else if (isControllerOwningTrack) {
            controllerState?.errorMessage
        } else {
            null
        }

    val playbackSpeed =
        if (!isVaultEncrypted && isControllerOwningTrack) {
            controllerState?.playbackSpeed ?: localSpeed
        } else {
            localSpeed
        }

    val repeatMode =
        if (!isVaultEncrypted && isControllerOwningTrack) {
            controllerState?.repeatMode ?: localRepeatMode
        } else {
            localRepeatMode
        }

    val isShuffle =
        if (!isVaultEncrypted && isControllerOwningTrack) {
            controllerState?.isShuffle ?: localShuffle
        } else {
            localShuffle
        }

    LaunchedEffect(mediaPath) {
        isFavorite = withContext(Dispatchers.IO) { PlayerRuntimeBridge.isFavorite(mediaPath) }
        sidecarLyrics = PlayerRuntimeBridge.loadSidecarLyrics(mediaPath)
    }

    // Bind non-vault audio into BetterTubePlaybackService when auto-playing or continuing across swipes.
    LaunchedEffect(mediaPath, isCurrentPage, autoPlayOnOpen, isVaultEncrypted) {
        if (isVaultEncrypted || !isCurrentPage) return@LaunchedEffect
        val alreadyOwns = BetterTubePlayerController.isTrackActive(itemId, mediaPath)
        val controllerAlreadyPlaying = BetterTubePlayerController.state.value?.isPlaying == true
        val shouldStart = autoPlayOnOpen || controllerAlreadyPlaying
        if (shouldStart && !alreadyOwns) {
            BetterTubePlayerController.playTrack(
                context = context,
                track = currentMiniTrack,
                queue = queueMiniTracks,
                startPositionMs = initialPositionMs,
                autoPlay = true,
            )
        } else if (alreadyOwns && isFromVideoMode && initialPositionMs > 0L) {
            BetterTubePlayerController.seekTo(initialPositionMs)
            if (autoPlayOnOpen && BetterTubePlayerController.state.value?.isPlaying != true) {
                BetterTubePlayerController.togglePlayPause()
            }
        }
    }

    // Sync sleep-end-of-track when controller advances track
    val trackedIdForSleep = controllerState?.track?.id
    var initialSleepTrackId by remember(mediaPath, sleepEndOfTrack) {
        mutableStateOf(controllerState?.track?.id)
    }
    LaunchedEffect(trackedIdForSleep, sleepEndOfTrack) {
        if (!isVaultEncrypted &&
            sleepEndOfTrack &&
            initialSleepTrackId != null &&
            trackedIdForSleep != null &&
            trackedIdForSleep != initialSleepTrackId
        ) {
            BetterTubePlayerController.pause()
            sleepEndOfTrack = false
            PlayerRuntimeBridge.updateSleepEndOfTrack(false)
        }
        if (initialSleepTrackId == null && trackedIdForSleep != null) {
            initialSleepTrackId = trackedIdForSleep
        }
    }

    LaunchedEffect(localSpeed, vaultExoPlayer) {
        vaultExoPlayer?.playbackParameters = PlaybackParameters(localSpeed)
    }

    LaunchedEffect(localRepeatMode, vaultExoPlayer) {
        vaultExoPlayer?.repeatMode =
            when (localRepeatMode) {
                PlayerRepeatMode.Off -> Player.REPEAT_MODE_OFF
                PlayerRepeatMode.One -> Player.REPEAT_MODE_ONE
                PlayerRepeatMode.All -> Player.REPEAT_MODE_ALL
            }
    }

    LaunchedEffect(eqEnabled, eqBands, vaultExoPlayer, isVaultEncrypted) {
        if (isVaultEncrypted && vaultExoPlayer != null) {
            eqController.attach(vaultExoPlayer.audioSessionId)
            eqController.apply(eqEnabled, eqBands)
        } else if (!isVaultEncrypted) {
            BetterTubePlayerController.applyEqualizer(eqEnabled, eqBands)
        }
    }

    LaunchedEffect(isCurrentPage, vaultExoPlayer) {
        if (!isCurrentPage && vaultExoPlayer?.isPlaying == true) {
            vaultExoPlayer.pause()
        }
    }

    LaunchedEffect(sleepMinutes) {
        if (sleepMinutes > 0) {
            sleepRemainingSec = sleepMinutes * 60L
            while (sleepRemainingSec > 0L) {
                delay(1000L)
                sleepRemainingSec -= 1L
            }
            if (isVaultEncrypted) {
                vaultExoPlayer?.pause()
            } else {
                BetterTubePlayerController.pause()
            }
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

    DisposableEffect(vaultExoPlayer, isCurrentPage) {
        val vp = vaultExoPlayer
        if (vp == null) {
            onDispose {}
        } else {
            val listener =
                object : Player.Listener {
                    override fun onIsPlayingChanged(playing: Boolean) {
                        vaultPlaying = playing
                    }

                    override fun onAudioSessionIdChanged(audioSessionId: Int) {
                        eqController.attach(audioSessionId)
                        eqController.apply(eqEnabled, eqBands)
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        vaultPlaying = false
                        vaultError =
                            error.localizedMessage ?: context.getString(R.string.player_error_body)
                    }

                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (playbackState == Player.STATE_READY) {
                            vaultError = null
                            vaultDurationMs = vp.duration.coerceAtLeast(0L)
                            eqController.attach(vp.audioSessionId)
                            eqController.apply(eqEnabled, eqBands)
                        }
                        if (playbackState == Player.STATE_ENDED) {
                            if (sleepEndOfTrack) {
                                vp.pause()
                                sleepEndOfTrack = false
                                PlayerRuntimeBridge.updateSleepEndOfTrack(false)
                            } else if (localRepeatMode == PlayerRepeatMode.One) {
                                vp.seekTo(0L)
                                vp.play()
                            } else if (localRepeatMode == PlayerRepeatMode.All && hasNext) {
                                onNextTrack()
                            }
                        }
                    }
                }
            vp.addListener(listener)
            onDispose { vp.removeListener(listener) }
        }
    }

    DisposableEffect(vaultExoPlayer) {
        onDispose {
            eqController.release()
            vaultExoPlayer?.release()
        }
    }

    LaunchedEffect(vaultExoPlayer, isSeeking, isCurrentPage) {
        val vp = vaultExoPlayer ?: return@LaunchedEffect
        while (isCurrentPage) {
            if (!isSeeking) {
                vaultPositionMs = vp.currentPosition.coerceAtLeast(0L)
                vaultDurationMs = vp.duration.coerceAtLeast(0L)
            }
            delay(250L)
        }
    }

    val togglePlayPauseAction: () -> Unit = {
        if (isVaultEncrypted) {
            vaultExoPlayer?.let { vp ->
                if (vp.isPlaying) vp.pause() else vp.play()
            }
        } else if (isControllerOwningTrack) {
            BetterTubePlayerController.togglePlayPause()
        } else {
            BetterTubePlayerController.playTrack(
                context = context,
                track = currentMiniTrack,
                queue = queueMiniTracks,
                startPositionMs = currentPositionMs,
                autoPlay = true,
            )
        }
    }

    val seekToAction: (Long) -> Unit = { targetMs ->
        val safeTarget = targetMs.coerceAtLeast(0L)
        if (isVaultEncrypted) {
            vaultExoPlayer?.seekTo(safeTarget)
            vaultPositionMs = safeTarget
        } else if (isControllerOwningTrack) {
            BetterTubePlayerController.seekTo(safeTarget)
        } else {
            BetterTubePlayerController.playTrack(
                context = context,
                track = currentMiniTrack,
                queue = queueMiniTracks,
                startPositionMs = safeTarget,
                autoPlay = false,
            )
        }
    }

    val effectiveHasPrev = hasPrev || (!isVaultEncrypted && queueMiniTracks.size > 1)
    val effectiveHasNext = hasNext || (!isVaultEncrypted && queueMiniTracks.size > 1)

    val progressFraction =
        if (durationMs > 0L) (currentPositionMs.toFloat() / durationMs).coerceIn(0f, 1f)
        else 0f

    val activeControllerArtwork =
        controllerState?.track?.takeIf { isControllerOwningTrack }?.artworkUrl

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
                remember(activeControllerArtwork, thumbnailUrl, mediaPath, isRemoteStream) {
                    activeControllerArtwork?.takeIf { it.isNotBlank() }
                        ?: thumbnailUrl?.takeIf { it.isNotBlank() }
                        ?: mediaPath
                            .takeIf { it.isNotBlank() && !isRemoteStream }
                            ?.let { LocalVideoThumbKey(it) }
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
                            val pos = currentPositionMs
                            val wasPlaying = isPlaying
                            if (isVaultEncrypted) {
                                vaultExoPlayer?.pause()
                            } else if (isControllerOwningTrack) {
                                BetterTubePlayerController.pause()
                            }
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
                                if (isVaultEncrypted) {
                                    vaultError = null
                                    vaultExoPlayer?.prepare()
                                    vaultExoPlayer?.play()
                                } else {
                                    BetterTubePlayerController.retryPlayback()
                                }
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

            // Track Title + Subtitle + Heart + More Menu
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
                        seekToAction(targetMs)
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
                        onClick = {
                            if (isControllerOwningTrack) {
                                BetterTubePlayerController.skipPrevious()
                            } else {
                                onPrevTrack()
                            }
                        },
                        enabled = effectiveHasPrev,
                        modifier = Modifier.testTag("player_prev_button"),
                    ) {
                        Icon(
                            imageVector = LarkIcons.SkipPrev,
                            contentDescription = stringResource(R.string.player_prev_track),
                            tint = if (effectiveHasPrev) Color.White else Color(0xFF52525B),
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }

                IconButton(
                    onClick = {
                        seekToAction((currentPositionMs - 10_000L).coerceAtLeast(0L))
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
                            .clickable(onClick = togglePlayPauseAction)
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
                        val raw = currentPositionMs + 10_000L
                        val target = if (durationMs > 0L) raw.coerceAtMost(durationMs) else raw
                        seekToAction(target)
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
                        onClick = {
                            if (isControllerOwningTrack) {
                                BetterTubePlayerController.skipNext()
                            } else {
                                onNextTrack()
                            }
                        },
                        enabled = effectiveHasNext,
                        modifier = Modifier.testTag("player_next_button"),
                    ) {
                        Icon(
                            imageVector = LarkIcons.SkipNext,
                            contentDescription = stringResource(R.string.player_next_track),
                            tint = if (effectiveHasNext) Color.White else Color(0xFF52525B),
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
                onTogglePlayPause = togglePlayPauseAction,
                onSetRepeatMode = { nextMode ->
                    localRepeatMode = nextMode
                    if (isControllerOwningTrack) {
                        BetterTubePlayerController.setRepeatMode(nextMode)
                    }
                },
                onToggleShuffle = {
                    val toggled = !isShuffle
                    localShuffle = toggled
                    if (isControllerOwningTrack) {
                        BetterTubePlayerController.setShuffleEnabled(toggled)
                    }
                },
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
                thumbnailUrl = activeControllerArtwork?.takeIf { it.isNotBlank() } ?: thumbnailUrl,
                mediaPath = mediaPath,
                isPlaying = isPlaying,
                progressFraction = progressFraction,
                eqEnabled = eqEnabled,
                selectedPresetIndex = eqPresetIndex,
                bandsDb = eqBands,
                onTogglePlayPause = togglePlayPauseAction,
                onToggleEnabled = { enabled ->
                    eqEnabled = enabled
                    PlayerRuntimeBridge.updateEqualizerEnabled(enabled)
                    if (!isVaultEncrypted) {
                        BetterTubePlayerController.applyEqualizer(enabled, eqBands)
                    }
                },
                onSelectPreset = { presetIdx ->
                    eqPresetIndex = presetIdx
                    val bands =
                        resolveEqBandsForSelection(
                            presetIdx,
                            PlayerRuntimeBridge.currentSettings().equalizerCustomBands,
                        )
                    eqBands = bands
                    PlayerRuntimeBridge.updateEqualizerPreset(presetIdx)
                    if (!isVaultEncrypted) {
                        BetterTubePlayerController.applyEqualizer(eqEnabled, bands)
                    }
                },
                onBandChanged = { bandIdx, newDb ->
                    val updated = eqBands.toMutableList().also { it[bandIdx] = newDb }
                    eqBands = updated
                    eqPresetIndex = 0
                    eqEnabled = true
                    PlayerRuntimeBridge.updateEqualizerEnabled(true)
                    PlayerRuntimeBridge.updateEqualizerPreset(0, updated)
                    if (!isVaultEncrypted) {
                        BetterTubePlayerController.applyEqualizer(true, updated)
                    }
                },
                onDismiss = { showEqSheet = false },
            )
        }

        if (showMoreSheet) {
            LarkMoreOptionsSheet(
                title = title,
                subtitle = subtitle,
                thumbnailUrl = activeControllerArtwork?.takeIf { it.isNotBlank() } ?: thumbnailUrl,
                mediaPath = mediaPath,
                isPicture = false,
                isVideoMode = false,
                canSwitchAudioVideo = isFromVideoMode && onBackToVideo != null,
                canHideToVault = canHideToVault,
                isPowerSavingDim = isPowerSavingDim,
                isRemoteStream = isRemoteStream,
                onRename = { showRenameDialog = true },
                onSwitchAudioVideo = {
                    val resumePos = currentPositionMs
                    val wasPlaying = isPlaying
                    if (isVaultEncrypted) {
                        vaultExoPlayer?.pause()
                    } else if (isControllerOwningTrack) {
                        BetterTubePlayerController.pause()
                    }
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
                onSpeedSelected = { nextSpeed ->
                    localSpeed = nextSpeed
                    if (!isVaultEncrypted && isControllerOwningTrack) {
                        BetterTubePlayerController.setPlaybackSpeed(nextSpeed)
                    }
                },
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
