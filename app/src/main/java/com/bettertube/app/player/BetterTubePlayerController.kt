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
import com.bettertube.app.ui.components.player.PlayerRepeatMode
import com.bettertube.app.util.DownloadUtil
import com.bettertube.app.util.FastExtractResult
import com.bettertube.app.util.FastMediaExtractor
import com.bettertube.app.util.VaultMediaStreaming
import com.bettertube.app.util.VideoInfo
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import java.io.File
import java.util.LinkedHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

data class MiniPlayerTrack(
    val id: String,
    val title: String,
    val artist: String = "",
    val artworkUrl: String = "",
    val sourceUri: String,
    val isVideoBacked: Boolean = false,
    val sourceVideoUrl: String = "",
    val durationMs: Long = 0L,
    val pageUrl: String = "",
    val httpHeaders: Map<String, String> = emptyMap(),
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
    val isBuffering: Boolean = false,
    val repeatMode: PlayerRepeatMode = PlayerRepeatMode.Off,
    val isShuffle: Boolean = false,
) {
    val hasNext: Boolean get() = queue.size > 1 && currentIndex < queue.lastIndex
    val hasPrevious: Boolean get() = queue.size > 1 && currentIndex > 0
}

/**
 * Thread-safe LRU cache and resolver for streaming music audio URLs & HTTP headers.
 * Used both for instant Music tab prefetching and inside [BetterTubePlaybackService]'s
 * ResolvingDataSource when advancing tracks while the app UI is closed.
 */
object AudioStreamCache {
    private const val MAX_ENTRIES = 64
    private const val TTL_MS = 10L * 60L * 1000L

    data class ResolvedAudioStream(
        val url: String,
        val headers: Map<String, String> = emptyMap(),
        val cachedAtMs: Long = System.currentTimeMillis(),
    )

    private val byWatchUrl =
        object : LinkedHashMap<String, ResolvedAudioStream>(MAX_ENTRIES, 0.75f, true) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<String, ResolvedAudioStream>?
            ): Boolean = size > MAX_ENTRIES
        }

    private val headersByStreamUrl =
        object : LinkedHashMap<String, Map<String, String>>(MAX_ENTRIES, 0.75f, true) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<String, Map<String, String>>?
            ): Boolean = size > MAX_ENTRIES
        }

    @Synchronized
    fun put(watchUrl: String, streamUrl: String, headers: Map<String, String>) {
        if (streamUrl.isBlank()) return
        val cleanHeaders = headers.filterValues { it.isNotBlank() }
        if (watchUrl.isNotBlank()) {
            byWatchUrl[watchUrl.trim()] = ResolvedAudioStream(streamUrl, cleanHeaders)
        }
        if (cleanHeaders.isNotEmpty()) {
            headersByStreamUrl[streamUrl] = cleanHeaders
        }
    }

    @Synchronized
    fun get(watchUrl: String): ResolvedAudioStream? {
        val key = watchUrl.trim()
        if (key.isEmpty()) return null
        val entry = byWatchUrl[key] ?: return null
        if (System.currentTimeMillis() - entry.cachedAtMs > TTL_MS) {
            byWatchUrl.remove(key)
            return null
        }
        return entry
    }

    @Synchronized
    fun getHeadersForStreamUrl(streamUrl: String): Map<String, String> =
        headersByStreamUrl[streamUrl].orEmpty()

    @Synchronized
    fun clear() {
        byWatchUrl.clear()
        headersByStreamUrl.clear()
    }

    fun resolveBlocking(watchUrl: String): ResolvedAudioStream? =
        get(watchUrl) ?: runBlocking(Dispatchers.IO) { resolveSuspend(watchUrl) }

    suspend fun resolveSuspend(watchUrl: String): ResolvedAudioStream? {
        val cleanUrl = watchUrl.trim()
        if (cleanUrl.isBlank()) return null
        get(cleanUrl)?.let { return it }

        val fast = runCatching { FastMediaExtractor.tryFastExtractBeforeYtDlp(cleanUrl) }.getOrNull()
        val fastInfo = (fast as? FastExtractResult.SingleInfo)?.info
        fastInfo?.let(::extractAudioStreamFromInfo)?.let { resolved ->
            put(cleanUrl, resolved.url, resolved.headers)
            return resolved
        }

        val ytDlpInfo =
            runCatching {
                DownloadUtil.getPlaylistOrVideoInfo(
                    playlistURL = cleanUrl,
                    downloadPreferences = DownloadUtil.DownloadPreferences.createFromPreferences(),
                ).getOrNull() as? VideoInfo
            }.getOrNull()
        return ytDlpInfo?.let(::extractAudioStreamFromInfo)?.also { resolved ->
            put(cleanUrl, resolved.url, resolved.headers)
        }
    }

    fun extractAudioStreamFromInfo(info: VideoInfo): ResolvedAudioStream? {
        val formats = info.formats.orEmpty()
        val bestAudioOnly =
            formats
                .filter { !it.url.isNullOrBlank() && it.containsAudio() && !it.containsVideo() }
                .maxByOrNull { it.abr ?: it.tbr ?: 0.0 }
        val chosenFormat =
            bestAudioOnly
                ?: formats.firstOrNull { !it.url.isNullOrBlank() && it.containsAudio() }
                ?: info.requestedFormats?.firstOrNull { !it.url.isNullOrBlank() && it.containsAudio() }
        val chosenUrl =
            chosenFormat?.url
                ?: info.requestedDownloads?.firstOrNull { !it.url.isNullOrBlank() }?.url
                ?: return null

        val mergedHeaders = LinkedHashMap<String, String>()
        chosenFormat?.httpHeaders?.forEach { (k, v) ->
            if (k.isNotBlank() && v.isNotBlank()) mergedHeaders[k] = v
        }
        return ResolvedAudioStream(url = chosenUrl, headers = mergedHeaders)
    }

    fun buildLazyMusicUri(watchUrl: String): String =
        "btmusic://play?url=${Uri.encode(watchUrl.trim())}"

    fun prefetchUpcomingAsync(
        scope: CoroutineScope,
        queue: List<MiniPlayerTrack>,
        currentIndex: Int,
    ) {
        val targets =
            listOfNotNull(
                queue.getOrNull(currentIndex + 1),
                queue.getOrNull(currentIndex + 2),
            )
                .mapNotNull { track ->
                    val raw =
                        when {
                            track.sourceUri.startsWith("btmusic://") ->
                                Uri.parse(track.sourceUri).getQueryParameter("url")
                            track.pageUrl.isNotBlank() -> track.pageUrl
                            else -> null
                        }
                    raw?.takeIf { it.isNotBlank() && get(it) == null }
                }
                .distinct()
        if (targets.isEmpty()) return
        scope.launch(Dispatchers.IO) {
            targets.forEach { watchUrl ->
                runCatching { resolveSuspend(watchUrl) }
            }
        }
    }
}

/**
 * Process-wide controller bridging UI players (full-screen [AudioPlayerContent], [BetterTubeMiniPlayerBar],
 * Music tab inline playback) and [BetterTubePlaybackService] MediaSessionService so status-bar &
 * lock-screen controls (Prev / Play-Pause / Next / Seek / Artwork) stay active across the app
 * and continue running cleanly even if the user closes the app.
 */
object BetterTubePlayerController {

    private val controllerScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow<MiniPlayerState?>(null)
    val state: StateFlow<MiniPlayerState?> = _state.asStateFlow()

    private val _audioSessionId = MutableStateFlow(0)
    val audioSessionId: StateFlow<Int> = _audioSessionId.asStateFlow()

    @Volatile
    private var controllerFuture: ListenableFuture<MediaController>? = null

    @Volatile
    private var activePlayer: Player? = null

    @Volatile
    private var serviceContext: Context? = null

    @Volatile
    private var equalizerCallback: ((enabled: Boolean, bandsDb: List<Int>) -> Unit)? = null

    private var positionTickerJob: Job? = null

    fun attachServicePlayer(
        context: Context,
        player: Player,
        sessionAudioId: Int = 0,
        onEqualizerUpdate: ((enabled: Boolean, bandsDb: List<Int>) -> Unit)? = null,
    ) {
        serviceContext = context.applicationContext
        activePlayer = player
        if (sessionAudioId > 0) _audioSessionId.value = sessionAudioId
        equalizerCallback = onEqualizerUpdate
        val pending = _state.value
        if (pending != null && player.mediaItemCount == 0) {
            loadQueueIntoPlayer(
                player = player,
                queue = pending.queue,
                startIndex = pending.currentIndex,
                startPositionMs = pending.positionMs,
                autoPlay = pending.isPlaying,
                repeatMode = pending.repeatMode,
                isShuffle = pending.isShuffle,
                speed = pending.playbackSpeed,
            )
            enrichActiveArtworkAsync(context.applicationContext, pending.track)
        }
        startOrStopPositionTicker()
    }

    fun updateAudioSessionId(audioSessionId: Int) {
        if (audioSessionId > 0) {
            _audioSessionId.value = audioSessionId
        }
    }

    fun detachServicePlayer() {
        positionTickerJob?.cancel()
        positionTickerJob = null
        equalizerCallback = null
        activePlayer = null
        serviceContext = null
        _audioSessionId.value = 0
    }

    fun applyEqualizer(enabled: Boolean, bandsDb: List<Int>) {
        equalizerCallback?.invoke(enabled, bandsDb)
    }

    fun syncFromServicePlayer(player: Player) {
        val prevIndex = _state.value?.currentIndex ?: -1
        _state.update { current ->
            if (current == null) return@update null
            val idx = player.currentMediaItemIndex.coerceIn(0, (current.queue.size - 1).coerceAtLeast(0))
            val track = current.queue.getOrNull(idx) ?: current.track
            val dur = player.duration.takeIf { it > 0L } ?: track.durationMs.coerceAtLeast(current.durationMs)
            val uiRepeat =
                when (player.repeatMode) {
                    Player.REPEAT_MODE_ONE -> PlayerRepeatMode.One
                    Player.REPEAT_MODE_ALL -> PlayerRepeatMode.All
                    else -> PlayerRepeatMode.Off
                }
            current.copy(
                track = track,
                currentIndex = idx,
                isPlaying = player.isPlaying,
                positionMs = player.currentPosition.coerceAtLeast(0L),
                durationMs = dur,
                playbackSpeed = player.playbackParameters.speed,
                errorMessage = if (player.playerError != null) player.playerError?.localizedMessage else null,
                isBuffering = player.playbackState == Player.STATE_BUFFERING,
                repeatMode = uiRepeat,
                isShuffle = player.shuffleModeEnabled,
            )
        }
        val updated = _state.value
        if (updated != null && updated.currentIndex != prevIndex) {
            serviceContext?.let { ctx -> enrichActiveArtworkAsync(ctx, updated.track) }
            AudioStreamCache.prefetchUpcomingAsync(
                controllerScope,
                updated.queue,
                updated.currentIndex,
            )
        }
        startOrStopPositionTicker()
    }

    fun isTrackActive(itemId: String, sourceUri: String): Boolean {
        val active = _state.value?.track ?: return false
        return (itemId.isNotBlank() && active.id == itemId) ||
            (sourceUri.isNotBlank() && (active.sourceUri == sourceUri || active.pageUrl == sourceUri))
    }

    fun playTrack(
        context: Context,
        track: MiniPlayerTrack,
        queue: List<MiniPlayerTrack> = listOf(track),
        startPositionMs: Long = 0L,
        autoPlay: Boolean = true,
    ) {
        val effectiveQueue = if (queue.isNotEmpty()) queue else listOf(track)
        val index =
            effectiveQueue.indexOfFirst {
                (track.id.isNotBlank() && it.id == track.id) ||
                    (track.sourceUri.isNotBlank() && it.sourceUri == track.sourceUri)
            }.coerceAtLeast(0)
        val activeTrack = effectiveQueue[index]

        effectiveQueue.forEach { entry ->
            if (entry.httpHeaders.isNotEmpty() && entry.sourceUri.startsWith("http")) {
                AudioStreamCache.put(entry.pageUrl, entry.sourceUri, entry.httpHeaders)
            }
        }

        val currentRepeat = _state.value?.repeatMode ?: PlayerRepeatMode.Off
        val currentShuffle = _state.value?.isShuffle ?: false
        val currentSpeed = _state.value?.playbackSpeed ?: 1f

        _state.value =
            MiniPlayerState(
                track = activeTrack,
                queue = effectiveQueue,
                currentIndex = index,
                isPlaying = autoPlay,
                positionMs = startPositionMs.coerceAtLeast(0L),
                durationMs = activeTrack.durationMs,
                playbackSpeed = currentSpeed,
                errorMessage = null,
                isBuffering = autoPlay && activeTrack.sourceUri.let { it.startsWith("http") || it.startsWith("btmusic://") },
                repeatMode = currentRepeat,
                isShuffle = currentShuffle,
            )

        ensureServiceAndController(context)
        val player = activePlayer
        if (player != null) {
            loadQueueIntoPlayer(
                player = player,
                queue = effectiveQueue,
                startIndex = index,
                startPositionMs = startPositionMs,
                autoPlay = autoPlay,
                repeatMode = currentRepeat,
                isShuffle = currentShuffle,
                speed = currentSpeed,
            )
        }
        if (autoBindService) {
            enrichActiveArtworkAsync(context.applicationContext, activeTrack)
            AudioStreamCache.prefetchUpcomingAsync(controllerScope, effectiveQueue, index)
        }
        startOrStopPositionTicker()
    }

    fun selectIndex(index: Int) {
        val current = _state.value ?: return
        if (index !in current.queue.indices) return
        val target = current.queue[index]
        val player = activePlayer
        val handled =
            if (player != null) {
                runCatching {
                    player.seekTo(index, 0L)
                    player.play()
                    syncFromServicePlayer(player)
                }.isSuccess
            } else {
                false
            }
        if (!handled) {
            _state.update {
                it?.copy(
                    track = target,
                    currentIndex = index,
                    positionMs = 0L,
                    durationMs = target.durationMs,
                    isPlaying = true,
                    errorMessage = null,
                )
            }
        }
        AudioStreamCache.prefetchUpcomingAsync(controllerScope, current.queue, index)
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
                repeatMode = current?.repeatMode ?: PlayerRepeatMode.Off,
                isShuffle = current?.isShuffle ?: false,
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
                        if (player.playbackState == Player.STATE_ENDED) {
                            player.seekTo(0L)
                        }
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
        startOrStopPositionTicker()
    }

    fun pause() {
        val player = activePlayer
        if (player != null) {
            runCatching {
                player.pause()
                syncFromServicePlayer(player)
            }
        } else {
            _state.update { it?.copy(isPlaying = false) }
        }
        startOrStopPositionTicker()
    }

    fun seekTo(positionMs: Long) {
        val safePos = positionMs.coerceAtLeast(0L)
        activePlayer?.let { player -> runCatching { player.seekTo(safePos) } }
        _state.update { it?.copy(positionMs = safePos) }
    }

    fun skipNext() {
        val current = _state.value ?: return
        val player = activePlayer
        if (player != null) {
            val handled =
                runCatching {
                    when {
                        player.hasNextMediaItem() -> {
                            player.seekToNextMediaItem()
                            player.play()
                            syncFromServicePlayer(player)
                            true
                        }
                        current.queue.size > 1 -> {
                            player.seekTo(0, 0L)
                            player.play()
                            syncFromServicePlayer(player)
                            true
                        }
                        else -> {
                            player.seekTo(0L)
                            player.play()
                            syncFromServicePlayer(player)
                            true
                        }
                    }
                }.getOrDefault(false)
            if (handled) return
        }
        if (!current.hasNext) return
        val nextIndex = current.currentIndex + 1
        val nextTrack = current.queue[nextIndex]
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

    fun skipPrevious() {
        val current = _state.value ?: return
        val player = activePlayer
        val livePosition = player?.let { runCatching { it.currentPosition }.getOrNull() } ?: current.positionMs
        if (livePosition > 4_000L || !current.hasPrevious) {
            if (player != null && !current.hasPrevious && current.queue.size > 1 && livePosition <= 4_000L) {
                runCatching {
                    player.seekTo(current.queue.lastIndex, 0L)
                    player.play()
                    syncFromServicePlayer(player)
                }
                return
            }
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
                        player.play()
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

    fun setRepeatMode(mode: PlayerRepeatMode) {
        val playerMode =
            when (mode) {
                PlayerRepeatMode.Off -> Player.REPEAT_MODE_OFF
                PlayerRepeatMode.One -> Player.REPEAT_MODE_ONE
                PlayerRepeatMode.All -> Player.REPEAT_MODE_ALL
            }
        activePlayer?.let { player -> runCatching { player.repeatMode = playerMode } }
        _state.update { it?.copy(repeatMode = mode) }
    }

    fun setShuffleEnabled(enabled: Boolean) {
        activePlayer?.let { player -> runCatching { player.shuffleModeEnabled = enabled } }
        _state.update { it?.copy(isShuffle = enabled) }
    }

    fun retryPlayback() {
        val player = activePlayer ?: return
        runCatching {
            player.prepare()
            player.play()
            syncFromServicePlayer(player)
        }
    }

    fun stopAndClear(context: Context? = null) {
        positionTickerJob?.cancel()
        positionTickerJob = null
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
        positionTickerJob?.cancel()
        positionTickerJob = null
        runCatching { controllerFuture?.cancel(true) }
        controllerFuture = null
        activePlayer = null
        serviceContext = null
        equalizerCallback = null
        _audioSessionId.value = 0
        _state.value = null
    }

    @Volatile
    internal var autoBindService: Boolean = true

    private fun startOrStopPositionTicker() {
        val shouldTick = autoBindService && activePlayer != null && (_state.value?.isPlaying == true)
        if (!shouldTick) {
            positionTickerJob?.cancel()
            positionTickerJob = null
            return
        }
        if (positionTickerJob?.isActive == true) return
        positionTickerJob =
            controllerScope.launch {
                while (isActive) {
                    val p = activePlayer ?: break
                    val playing = runCatching { p.isPlaying }.getOrDefault(false)
                    val buffering = runCatching { p.playbackState == Player.STATE_BUFFERING }.getOrDefault(false)
                    if (!playing && !buffering) {
                        syncFromServicePlayer(p)
                        break
                    }
                    _state.update { current ->
                        current?.copy(
                            positionMs = runCatching { p.currentPosition }.getOrDefault(current.positionMs).coerceAtLeast(0L),
                            durationMs = runCatching { p.duration }.getOrDefault(-1L).takeIf { it > 0L } ?: current.durationMs,
                            isPlaying = playing,
                            isBuffering = buffering,
                        )
                    }
                    delay(400L)
                }
            }
    }

    private fun enrichActiveArtworkAsync(context: Context, track: MiniPlayerTrack) {
        if (track.artworkUrl.isNotBlank()) return
        controllerScope.launch(Dispatchers.IO) {
            val file = VaultMediaStreaming.resolveOrExtractLocalArtworkFile(context, track.sourceUri)
                ?: return@launch
            val uriString = Uri.fromFile(file).toString()
            controllerScope.launch(Dispatchers.Main.immediate) {
                val current = _state.value ?: return@launch
                if (current.track.id != track.id) return@launch
                val updatedTrack = current.track.copy(artworkUrl = uriString)
                val updatedQueue =
                    current.queue.mapIndexed { i, item ->
                        if (i == current.currentIndex) updatedTrack else item
                    }
                _state.value = current.copy(track = updatedTrack, queue = updatedQueue)
                val player = activePlayer ?: return@launch
                runCatching {
                    val idx = player.currentMediaItemIndex
                    if (idx in 0 until player.mediaItemCount) {
                        val existing = player.getMediaItemAt(idx)
                        val updatedMetadata =
                            existing.mediaMetadata
                                .buildUpon()
                                .setArtworkUri(Uri.fromFile(file))
                                .build()
                        val replaced = existing.buildUpon().setMediaMetadata(updatedMetadata).build()
                        player.replaceMediaItem(idx, replaced)
                    }
                }
            }
        }
    }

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
                                player = controller,
                                queue = current.queue,
                                startIndex = current.currentIndex,
                                startPositionMs = current.positionMs,
                                autoPlay = current.isPlaying,
                                repeatMode = current.repeatMode,
                                isShuffle = current.isShuffle,
                                speed = current.playbackSpeed,
                            )
                        }
                        startOrStopPositionTicker()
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
        repeatMode: PlayerRepeatMode = PlayerRepeatMode.Off,
        isShuffle: Boolean = false,
        speed: Float = 1f,
    ) {
        runCatching {
            val mediaItems = queue.map(::toMediaItem)
            player.repeatMode =
                when (repeatMode) {
                    PlayerRepeatMode.Off -> Player.REPEAT_MODE_OFF
                    PlayerRepeatMode.One -> Player.REPEAT_MODE_ONE
                    PlayerRepeatMode.All -> Player.REPEAT_MODE_ALL
                }
            player.shuffleModeEnabled = isShuffle
            player.setPlaybackSpeed(speed.coerceIn(0.5f, 2.5f))
            player.setMediaItems(
                mediaItems,
                startIndex.coerceIn(0, mediaItems.lastIndex),
                startPositionMs.coerceAtLeast(0L),
            )
            player.prepare()
            player.playWhenReady = autoPlay
        }
    }

    internal fun toMediaItem(track: MiniPlayerTrack): MediaItem {
        val uri =
            when {
                track.sourceUri.startsWith("http://") ||
                    track.sourceUri.startsWith("https://") ||
                    track.sourceUri.startsWith("btmusic://") ||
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
