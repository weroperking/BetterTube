package com.bettertube.app.ui.page.browser

import androidx.compose.runtime.Immutable

enum class SniffedMediaType(
    val badgeLabel: String,
    val defaultExtension: String,
    val isAudioOnly: Boolean,
) {
    HLS("HLS", "mp4", false),
    DASH("DASH", "mp4", false),
    MP4("MP4", "mp4", false),
    WEBM("WEBM", "webm", false),
    MP3("MP3", "mp3", true),
    VIDEO("VIDEO", "mp4", false),
    AUDIO("AUDIO", "mp3", true),
}

@Immutable
data class SniffedMediaItem(
    val id: String,
    val url: String,
    val title: String,
    val mediaType: SniffedMediaType,
    val contentType: String?,
    val sizeBytes: Long?,
    val pageReferer: String,
    val cookieHeader: String,
    val userAgent: String,
    val isDrmProtected: Boolean = false,
    val thumbnailUrl: String = "",
    val durationSeconds: Int? = null,
    val originHeader: String = "",
)
