package com.bettertube.app.player

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class MiniPlayerTrack(
    val id: String,
    val title: String,
    val artist: String = "",
    val artworkUrl: String = "",
    val sourceUri: String,
    val isVideoBacked: Boolean = false,
    val sourceVideoUrl: String = "",
    val durationMs: Long = 0L,
)

data class MiniPlayerState(
    val track: MiniPlayerTrack,
    val queue: List<MiniPlayerTrack> = listOf(track),
    val currentIndex: Int = 0,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = track.durationMs,
    val playbackSpeed: Float = 1f,
    val errorMessage: String? = null,
) {
    val hasNext: Boolean get() = queue.size > 1 && currentIndex < queue.lastIndex
    val hasPrevious: Boolean get() = queue.size > 1 && currentIndex > 0
}

/**
 * Process-wide controller bridging UI mini-player, Music tab inline playback, and the
 * [BetterTubePlaybackService] MediaSessionService for background playback & notifications.
 *
 * Gracefully keeps in-memory playback state synchronized even when running in headless/Robolectric
 * environments where binding a real MediaSessionService is unavailable.
 */
object BetterTubePlayerController {

    private val _state = MutableStateFlow<MiniPlayerState?>(null)
    val state: StateFlow<MiniPlayerState?> = _state.asStateFlow()

    @Volatile
    private var controllerFuture: ListenableFuture<MediaController>? = null

    @Volatile
    private var activePlayer: Player? = null

    @Volatile
    private var serviceContext: Context? = null

    fun attachServicePlayer(context: Context, player: Player) {
        serviceContext = context.applicationContext
        activePlayer = player
        // If a track was queued before the service bound, load it now.
        val pending = _state.value
        if (pending != null && player.mediaItemCount == 0) {
            loadQueueIntoPlayer(player, pending.queue, pending.currentIndex, pending.positionMs, pending.isPlaying)
        }
    }

    fun detachServicePlayer() {
        activePlayer = null
        serviceContext = null
    }

    fun syncFromServicePlayer(player: Player) {
        _state.update { current ->
            if (current == null) return@update null
            val idx = player.currentMediaItemIndex.coerceIn(0, (current.queue.size - 1).coerceAtLeast(0))
            val track = current.queue.getOrNull(idx) ?: current.track
            val dur = player.duration.takeIf { it > 0L } ?: track.durationMs.coerceAtLeast(current.durationMs)
            current.copy(
                track = track,
                currentIndex = idx,
                isPlaying = player.isPlaying,
                positionMs = player.currentPosition.coerceAtLeast(0L),
                durationMs = dur,
                errorMessage = if (player.playerError != null) player.playerError?.localizedMessage else null,
            )
        }
    }

    fun playTrack(
        context: Context,
        track: MiniPlayerTrack,
        queue: List<MiniPlayerTrack> = listOf(track),
        startPositionMs: Long = 0L,
        autoPlay: Boolean = true,
    ) {
        val effectiveQueue = if (queue.isNotEmpty()) queue else listOf(track)
        val index = effectiveQueue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        val activeTrack = effectiveQueue[index]
        _state.value =
            MiniPlayerState(
                track = activeTrack,
                queue = effectiveQueue,
                currentIndex = index,
                isPlaying = autoPlay,
                positionMs = startPositionMs.coerceAtLeast(0L),
                durationMs = activeTrack.durationMs,
                errorMessage = null,
            )

        ensureServiceAndController(context)
        val player = activePlayer
        if (player != null) {
            loadQueueIntoPlayer(player, effectiveQueue, index, startPositionMs, autoPlay)
        }
    }

    fun updateBackgroundSnapshot(
        track: MiniPlayerTrack,
        isPlaying: Boolean,
        positionMs: Long,
        durationMs: Long,
    ) {
        _state.update { current ->
            val queue = current?.queue?.takeIf { q -> q.any { it.id == track.id } } ?: listOf(track)
            val idx = queue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
            MiniPlayerState(
                track = track,
                queue = queue,
                currentIndex = idx,
                isPlaying = isPlaying,
                positionMs = positionMs.coerceAtLeast(0L),
                durationMs = durationMs.coerceAtLeast(track.durationMs),
                playbackSpeed = current?.playbackSpeed ?: 1f,
                errorMessage = null,
            )
        }
    }

    fun togglePlayPause() {
        val player = activePlayer
        val handled =
            if (player != null) {
                runCatching {
                    if (player.isPlaying) {
                        player.pause()
                    } else {
                        player.play()
                    }
                    syncFromServicePlayer(player)
                }.isSuccess
            } else {
                false
            }
        if (!handled) {
            _state.update { it?.copy(isPlaying = !it.isPlaying) }
        }
    }

    fun seekTo(positionMs: Long) {
        val safePos = positionMs.coerceAtLeast(0L)
        activePlayer?.let { player -> runCatching { player.seekTo(safePos) } }
        _state.update { it?.copy(positionMs = safePos) }
    }

    fun skipNext() {
        val current = _state.value ?: return
        if (!current.hasNext) return
        val nextIndex = current.currentIndex + 1
        val nextTrack = current.queue[nextIndex]
        val player = activePlayer
        val handled =
            if (player != null) {
                runCatching {
                    if (player.hasNextMediaItem()) {
                        player.seekToNextMediaItem()
                        syncFromServicePlayer(player)
                        true
                    } else {
                        false
                    }
                }.getOrDefault(false)
            } else {
                false
            }
        if (!handled) {
            _state.update {
                it?.copy(
                    track = nextTrack,
                    currentIndex = nextIndex,
                    positionMs = 0L,
                    durationMs = nextTrack.durationMs,
                    errorMessage = null,
                )
            }
        }
    }

    fun skipPrevious() {
        val current = _state.value ?: return
        val player = activePlayer
        if (current.positionMs > 4_000L || !current.hasPrevious) {
            seekTo(0L)
            return
        }
        val prevIndex = current.currentIndex - 1
        val prevTrack = current.queue[prevIndex]
        val handled =
            if (player != null) {
                runCatching {
                    if (player.hasPreviousMediaItem()) {
                        player.seekToPreviousMediaItem()
                        syncFromServicePlayer(player)
                        true
                    } else {
                        false
                    }
                }.getOrDefault(false)
            } else {
                false
            }
        if (!handled) {
            _state.update {
                it?.copy(
                    track = prevTrack,
                    currentIndex = prevIndex,
                    positionMs = 0L,
                    durationMs = prevTrack.durationMs,
                    errorMessage = null,
                )
            }
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.5f)
        activePlayer?.let { player -> runCatching { player.setPlaybackSpeed(clamped) } }
        _state.update { it?.copy(playbackSpeed = clamped) }
    }

    fun stopAndClear(context: Context? = null) {
        activePlayer?.let { p ->
            runCatching {
                p.stop()
                p.clearMediaItems()
            }
        }
        _state.value = null
        val ctx = context ?: serviceContext
        if (ctx != null) {
            runCatching {
                ctx.stopService(Intent(ctx, BetterTubePlaybackService::class.java))
            }
        }
    }

    fun clearForTesting() {
        runCatching { controllerFuture?.cancel(true) }
        controllerFuture = null
        activePlayer = null
        serviceContext = null
        _state.value = null
    }

    @Volatile
    internal var autoBindService: Boolean = true

    private fun ensureServiceAndController(context: Context) {
        if (!autoBindService) return
        val appContext = context.applicationContext
        runCatching {
            val intent = Intent(appContext, BetterTubePlaybackService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                appContext.startForegroundService(intent)
            } else {
                appContext.startService(intent)
            }
        }
        if (controllerFuture != null) return
        runCatching {
            val sessionToken =
                SessionToken(appContext, ComponentName(appContext, BetterTubePlaybackService::class.java))
            val future = MediaController.Builder(appContext, sessionToken).buildAsync()
            controllerFuture = future
            future.addListener(
                {
                    runCatching {
                        val controller = future.get()
                        activePlayer = controller
                        val current = _state.value
                        if (current != null && controller.mediaItemCount == 0) {
                            loadQueueIntoPlayer(
                                controller,
                                current.queue,
                                current.currentIndex,
                                current.positionMs,
                                current.isPlaying,
                            )
                        }
                    }.onFailure {
                        controllerFuture = null
                    }
                },
                MoreExecutors.directExecutor(),
            )
        }.onFailure {
            controllerFuture = null
        }
    }

    private fun loadQueueIntoPlayer(
        player: Player,
        queue: List<MiniPlayerTrack>,
        startIndex: Int,
        startPositionMs: Long,
        autoPlay: Boolean,
    ) {
        runCatching {
            val mediaItems = queue.map(::toMediaItem)
            player.setMediaItems(mediaItems, startIndex.coerceIn(0, mediaItems.lastIndex), startPositionMs.coerceAtLeast(0L))
            player.prepare()
            player.playWhenReady = autoPlay
        }
    }

    internal fun toMediaItem(track: MiniPlayerTrack): MediaItem {
        val uri =
            when {
                track.sourceUri.startsWith("http://") ||
                    track.sourceUri.startsWith("https://") ||
                    track.sourceUri.startsWith("content://") ||
                    track.sourceUri.startsWith("file://") -> Uri.parse(track.sourceUri)
                else -> Uri.fromFile(File(track.sourceUri))
            }
        val artworkUri =
            track.artworkUrl.takeIf { it.startsWith("http") || it.startsWith("content://") || it.startsWith("file://") }
                ?.let(Uri::parse)
        val metadata =
            MediaMetadata.Builder()
                .setTitle(track.title)
                .setArtist(track.artist.ifBlank { "BetterTube" })
                .setArtworkUri(artworkUri)
                .build()
        return MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(uri)
            .setMediaMetadata(metadata)
            .build()
    }
}
