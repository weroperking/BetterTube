package com.bettertube.app.ui.components.player

import androidx.annotation.StringRes
import com.bettertube.app.R

enum class VideoAspectMode(@StringRes val labelRes: Int) {
    Fit(R.string.player_aspect_fit),
    WideFill(R.string.player_aspect_fill),
    Ratio16x9(R.string.player_aspect_16_9),
    Ratio4x3(R.string.player_aspect_4_3);

    fun next(): VideoAspectMode =
        when (this) {
            Fit -> WideFill
            WideFill -> Ratio16x9
            Ratio16x9 -> Ratio4x3
            Ratio4x3 -> Fit
        }
}

enum class PlayerRepeatMode(@StringRes val labelRes: Int) {
    Off(R.string.player_repeat_off),
    One(R.string.player_repeat_one),
    All(R.string.player_repeat_all);

    fun next(): PlayerRepeatMode =
        when (this) {
            Off -> All
            All -> One
            One -> Off
        }
}

enum class SleepTimerPreset(val durationMinutes: Int, @StringRes val labelRes: Int) {
    Off(0, R.string.player_sleep_timer_off),
    Min15(15, R.string.player_sleep_timer_15),
    Min30(30, R.string.player_sleep_timer_30),
    Min45(45, R.string.player_sleep_timer_45),
    Min60(60, R.string.player_sleep_timer_60),
    EndOfTrack(-1, R.string.player_sleep_timer_end);
}

val AVAILABLE_PLAYBACK_SPEEDS = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)

sealed interface GestureHudOverlay {
    data object None : GestureHudOverlay
    data class Volume(val percent: Int) : GestureHudOverlay
    data class Brightness(val percent: Int) : GestureHudOverlay
    data class Seek(val currentMs: Long, val targetMs: Long, val deltaSec: Int) : GestureHudOverlay
}

data class DoubleTapSeekFeedback(
    val isForward: Boolean,
    val token: Long = System.currentTimeMillis(),
)
