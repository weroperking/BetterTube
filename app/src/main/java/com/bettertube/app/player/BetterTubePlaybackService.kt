package com.bettertube.app.player

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.bettertube.app.MainActivity
import com.bettertube.app.R

/**
 * Foreground Media3 [MediaSessionService] providing persistent background audio playback
 * and system media notification controls when the user leaves the app or opens another tab.
 */
class BetterTubePlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private var player: ExoPlayer? = null

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()

        val exoPlayer =
            ExoPlayer.Builder(this)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                        .build(),
                    /* handleAudioFocus = */ true,
                )
                .setHandleAudioBecomingNoisy(true)
                .setWakeMode(C.WAKE_MODE_LOCAL)
                .build()
        exoPlayer.addListener(
            object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    BetterTubePlayerController.syncFromServicePlayer(exoPlayer)
                }

                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    BetterTubePlayerController.syncFromServicePlayer(exoPlayer)
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    BetterTubePlayerController.syncFromServicePlayer(exoPlayer)
                }
            }
        )

        val sessionIntent =
            PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )

        val session =
            MediaSession.Builder(this, exoPlayer)
                .setSessionActivity(sessionIntent)
                .build()

        val notificationProvider =
            DefaultMediaNotificationProvider.Builder(this)
                .setChannelId(CHANNEL_ID)
                .setChannelName(R.string.player_audio_notification_channel)
                .setNotificationId(NOTIFICATION_ID)
                .build()
        setMediaNotificationProvider(notificationProvider)

        player = exoPlayer
        mediaSession = session
        BetterTubePlayerController.attachServicePlayer(this, exoPlayer)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val currentPlayer = mediaSession?.player
        if (currentPlayer == null || !currentPlayer.playWhenReady || currentPlayer.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        BetterTubePlayerController.detachServicePlayer()
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        player = null
        super.onDestroy()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel =
                    NotificationChannel(
                        CHANNEL_ID,
                        getString(R.string.player_audio_notification_channel),
                        NotificationManager.IMPORTANCE_LOW,
                    ).apply {
                        description = getString(R.string.player_audio_notification_channel_desc)
                        setShowBadge(false)
                    }
                manager.createNotificationChannel(channel)
            }
        }
    }

    companion object {
        const val CHANNEL_ID = "bettertube_background_playback"
        const val NOTIFICATION_ID = 4401
    }
}
