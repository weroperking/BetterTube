package com.bettertube.app.player

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.bettertube.app.MainActivity
import com.bettertube.app.R
import com.bettertube.app.ui.components.player.AndroidEqualizerController
import com.bettertube.app.ui.components.player.PlayerRuntimeBridge
import com.bettertube.app.ui.components.player.resolveEqBandsForSelection
import com.bettertube.app.util.VaultMediaStreaming

/**
 * Foreground Media3 [MediaSessionService] providing persistent background audio playback
 * and system status-bar / lock-screen media notification controls (Prev / Play-Pause / Next / Seek)
 * whenever audio is playing or the user leaves / closes the app.
 */
class BetterTubePlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private var player: ExoPlayer? = null
    private val equalizerController = AndroidEqualizerController()

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()

        val settings = PlayerRuntimeBridge.currentSettings()
        val handleFocus = !settings.playTogetherWithOtherApps

        val exoPlayer =
            ExoPlayer.Builder(this)
                .setMediaSourceFactory(
                    DefaultMediaSourceFactory(VaultMediaStreaming.createPlaybackDataSourceFactory(this))
                )
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                        .build(),
                    /* handleAudioFocus = */ handleFocus,
                )
                .setHandleAudioBecomingNoisy(true)
                .setWakeMode(C.WAKE_MODE_LOCAL)
                .build()

        val syncEqualizer = {
            val latest = PlayerRuntimeBridge.currentSettings()
            val bands =
                resolveEqBandsForSelection(
                    latest.equalizerPresetIndex,
                    latest.equalizerCustomBands,
                )
            equalizerController.attach(exoPlayer.audioSessionId)
            equalizerController.apply(latest.equalizerEnabled, bands)
            BetterTubePlayerController.updateAudioSessionId(exoPlayer.audioSessionId)
        }

        exoPlayer.addListener(
            object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    BetterTubePlayerController.syncFromServicePlayer(exoPlayer)
                }

                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    BetterTubePlayerController.syncFromServicePlayer(exoPlayer)
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_READY) {
                        syncEqualizer()
                    }
                    BetterTubePlayerController.syncFromServicePlayer(exoPlayer)
                }

                override fun onAudioSessionIdChanged(audioSessionId: Int) {
                    syncEqualizer()
                }

                override fun onPlayerError(error: PlaybackException) {
                    BetterTubePlayerController.syncFromServicePlayer(exoPlayer)
                }
            }
        )

        val sessionPlayer = PlaybackSessionPlayer(exoPlayer)

        val sessionIntent =
            PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra(MainActivity.EXTRA_OPEN_AUDIO_PLAYER, true)
                },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )

        val session =
            MediaSession.Builder(this, sessionPlayer)
                .setSessionActivity(sessionIntent)
                .setCallback(
                    object : MediaSession.Callback {
                        override fun onConnect(
                            session: MediaSession,
                            controller: MediaSession.ControllerInfo,
                        ): MediaSession.ConnectionResult =
                            MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                                .setAvailablePlayerCommands(sessionPlayer.availableCommands)
                                .build()
                    }
                )
                .build()

        val notificationProvider =
            DefaultMediaNotificationProvider.Builder(this)
                .setChannelId(CHANNEL_ID)
                .setChannelName(R.string.player_audio_notification_channel)
                .setNotificationId(NOTIFICATION_ID)
                .build()
                .apply {
                    setSmallIcon(R.drawable.ic_stat_bettertube)
                }
        setMediaNotificationProvider(notificationProvider)

        player = exoPlayer
        mediaSession = session
        BetterTubePlayerController.attachServicePlayer(
            context = this,
            player = exoPlayer,
            sessionAudioId = exoPlayer.audioSessionId,
            onEqualizerUpdate = { enabled, bandsDb ->
                equalizerController.attach(exoPlayer.audioSessionId)
                equalizerController.apply(enabled, bandsDb)
            },
        )
        syncEqualizer()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val currentPlayer = player
        if (!shouldKeepServiceAliveOnTaskRemoved(currentPlayer)) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        BetterTubePlayerController.detachServicePlayer()
        equalizerController.release()
        mediaSession?.release()
        mediaSession = null
        player?.release()
        player = null
        super.onDestroy()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            val existing = manager.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel =
                    NotificationChannel(
                        CHANNEL_ID,
                        getString(R.string.player_audio_notification_channel),
                        NotificationManager.IMPORTANCE_LOW,
                    ).apply {
                        description = getString(R.string.player_audio_notification_channel_desc)
                        setShowBadge(false)
                        lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                    }
                manager.createNotificationChannel(channel)
            }
        }
    }

    companion object {
        const val CHANNEL_ID = "bettertube_background_playback"
        const val NOTIFICATION_ID = 4401

        internal fun shouldKeepServiceAliveOnTaskRemoved(player: Player?): Boolean {
            if (player == null || player.mediaItemCount <= 0) return false
            return player.isPlaying ||
                player.playWhenReady ||
                player.playbackState == Player.STATE_BUFFERING
        }
    }
}

/**
 * [ForwardingPlayer] wrapper ensuring Media3's status-bar notification and lock-screen
 * controls always expose Next, Previous, Play/Pause, and Seek commands when items are queued,
 * including >4s restart on Previous and clean wrap-around across single/multi-track queues.
 */
@OptIn(UnstableApi::class)
internal class PlaybackSessionPlayer(
    private val delegate: Player,
) : ForwardingPlayer(delegate) {

    override fun getAvailableCommands(): Player.Commands {
        val base = super.getAvailableCommands()
        if (delegate.mediaItemCount <= 0) return base
        return base.buildUpon()
            .addAll(
                Player.COMMAND_PLAY_PAUSE,
                Player.COMMAND_PREPARE,
                Player.COMMAND_STOP,
                Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
                Player.COMMAND_SEEK_BACK,
                Player.COMMAND_SEEK_FORWARD,
                Player.COMMAND_SEEK_TO_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_PREVIOUS,
                Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_NEXT,
                Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                Player.COMMAND_SET_SPEED_AND_PITCH,
                Player.COMMAND_SET_REPEAT_MODE,
                Player.COMMAND_SET_SHUFFLE_MODE,
            )
            .build()
    }

    override fun isCommandAvailable(command: Int): Boolean {
        if (delegate.mediaItemCount > 0 && command in ALWAYS_ACTIVE_COMMANDS) {
            return true
        }
        return super.isCommandAvailable(command)
    }

    override fun seekToNext() {
        performSessionNext(delegate)
    }

    override fun seekToNextMediaItem() {
        performSessionNext(delegate)
    }

    override fun seekToPrevious() {
        performSessionPrevious(delegate)
    }

    override fun seekToPreviousMediaItem() {
        performSessionPrevious(delegate)
    }

    companion object {
        private val ALWAYS_ACTIVE_COMMANDS =
            setOf(
                Player.COMMAND_PLAY_PAUSE,
                Player.COMMAND_PREPARE,
                Player.COMMAND_STOP,
                Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
                Player.COMMAND_SEEK_BACK,
                Player.COMMAND_SEEK_FORWARD,
                Player.COMMAND_SEEK_TO_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_PREVIOUS,
                Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_NEXT,
                Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                Player.COMMAND_SET_SPEED_AND_PITCH,
                Player.COMMAND_SET_REPEAT_MODE,
                Player.COMMAND_SET_SHUFFLE_MODE,
            )

        internal fun performSessionNext(player: Player) {
            val count = player.mediaItemCount
            if (count <= 0) return
            when {
                player.hasNextMediaItem() -> player.seekToNextMediaItem()
                count > 1 -> player.seekTo(0, 0L)
                else -> player.seekTo(0L)
            }
            player.play()
            BetterTubePlayerController.syncFromServicePlayer(player)
        }

        internal fun performSessionPrevious(player: Player) {
            val count = player.mediaItemCount
            if (count <= 0) return
            if (player.currentPosition > 4_000L) {
                player.seekTo(0L)
            } else if (player.hasPreviousMediaItem()) {
                player.seekToPreviousMediaItem()
            } else if (count > 1) {
                player.seekTo(count - 1, 0L)
            } else {
                player.seekTo(0L)
            }
            player.play()
            BetterTubePlayerController.syncFromServicePlayer(player)
        }
    }
}
