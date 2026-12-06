package com.bettertube.app.util

import kotlin.math.roundToInt
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

sealed interface YoutubeDLInfo

@Serializable
data class VideoInfo(
    val id: String = "",
    val title: String = "",
    val formats: List<Format>? = emptyList(),
    val thumbnail: String? = null,
    val thumbnails: List<Thumbnail>? = null,
    val description: String? = null,
    val uploader: String? = null,
    @SerialName("uploader_id") val uploaderId: String? = null,
    val subtitles: Map<String, List<SubtitleFormat>> = emptyMap(),
    @SerialName("automatic_captions")
    val automaticCaptions: Map<String, List<SubtitleFormat>> = emptyMap(),
    val duration: Double? = null,
    @SerialName("view_count") val viewCount: Long? = null,
    @SerialName("webpage_url") val webpageUrl: String? = null,
    val tags: List<String>? = emptyList(),
    @SerialName("live_status") val liveStatus: String? = null,
    @SerialName("comment_count") val commentCount: Int? = null,
    val chapters: List<Chapter>? = null,
    @SerialName("like_count") val likeCount: Int? = null,
    val channel: String? = null,
    @SerialName("upload_date") val uploadDate: String? = null,
    val availability: String? = null,
    @SerialName("original_url") val originalUrl: String? = null,
    @SerialName("webpage_url_basename") val webpageUrlBasename: String? = null,
    @SerialName("webpage_url_domain") val webpageUrlDomain: String? = null,
    val extractor: String? = null,
    @SerialName("extractor_key") val extractorKey: String = "",
    val playlist: String? = null,
    @SerialName("playlist_index") val playlistIndex: Int? = null,
    @SerialName("display_id") val displayId: String? = null,
    val fulltitle: String? = null,
    @SerialName("duration_string") val durationString: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    val format: String? = null,
    @SerialName("format_id") val formatId: String? = null,
    val ext: String = "",
    val protocol: String? = null,
    @SerialName("format_note") val formatNote: String? = null,
    @SerialName("filesize_approx") val fileSizeApprox: Double? = null,
    @SerialName("filesize") val fileSize: Double? = null,
    val tbr: Double? = null,
    val width: Double? = null,
    val height: Double? = null,
    val resolution: String? = null,
    val fps: Double? = null,
    @SerialName("dynamic_range") val dynamicRange: String? = null,
    val vcodec: String? = null,
    val vbr: Double? = null,
    val acodec: String? = null,
    val abr: Double? = null,
    val asr: Int? = null,
    val epoch: Int? = null,
    @SerialName("requested_downloads") val requestedDownloads: List<RequestedDownload>? = null,
    @SerialName("requested_formats") val requestedFormats: List<Format>? = null,
    val filename: String? = null,
    @SerialName("_type") val type: String? = null,
) : YoutubeDLInfo

@Serializable
data class Format(
    @SerialName("format_id") val formatId: String? = null,
    @SerialName("format_note") val formatNote: String? = null,
    val ext: String? = null,
    @SerialName("acodec") val acodec: String? = null,
    @SerialName("vcodec") val vcodec: String? = null,
    val url: String? = null,
    val protocol: String? = null,
    val width: Double? = null,
    val height: Double? = null,
    val fps: Double? = null,
    @SerialName("audio_ext") val audioExt: String? = null,
    @SerialName("video_ext") val videoExt: String? = null,
    val format: String? = null,
    val resolution: String? = null,
    val vbr: Double? = null,
    val abr: Double? = null,
    val tbr: Double? = null,
    @SerialName("filesize") val fileSize: Double? = null,
    @SerialName("filesize_approx") val fileSizeApprox: Double? = null,
    @SerialName("http_headers") val httpHeaders: Map<String, String>? = null,
) {
    fun isAudioOnly(): Boolean = vcodec == null || vcodec == "none"

    fun isVideoOnly(): Boolean = acodec == null || acodec == "none"

    fun containsVideo(): Boolean = vcodec != null && vcodec != "none"

    fun containsAudio(): Boolean = acodec != null && acodec != "none"

    fun isHlsStream(): Boolean =
        protocol?.contains("m3u8", ignoreCase = true) == true ||
            protocol?.contains("hls", ignoreCase = true) == true ||
            url?.contains(".m3u8", ignoreCase = true) == true
}

@Serializable
data class VideoClip(val start: Int = 0, val end: Int = 0) {
    constructor(
        range: ClosedFloatingPointRange<Float>
    ) : this(range.start.roundToInt(), range.endInclusive.roundToInt())
}

@Serializable
data class Chapter(
    val title: String? = null,
    @SerialName("start_time") val startTime: Double? = null,
    @SerialName("end_time") val endTime: Double? = null,
)

@Serializable
data class RequestedDownload(
    @SerialName("requested_formats") val requestedFormats: List<Format>? = emptyList(),
    @SerialName("format_id") val formatId: String? = null,
    @SerialName("format_note") val formatNote: String? = null,
    val ext: String? = null,
    @SerialName("acodec") val acodec: String? = null,
    @SerialName("vcodec") val vcodec: String? = null,
    val url: String? = null,
    val protocol: String? = null,
    val width: Double? = null,
    val height: Double? = null,
    val fps: Double? = null,
    @SerialName("audio_ext") val audioExt: String? = null,
    @SerialName("video_ext") val videoExt: String? = null,
    val format: String? = null,
    val resolution: String? = null,
    val vbr: Double? = null,
    val abr: Double? = null,
    val tbr: Double? = null,
    @SerialName("filesize") val fileSize: Double? = null,
    @SerialName("filesize_approx") val fileSizeApprox: Double? = null,
    val filename: String? = null,
) {
    fun toFormat(): Format =
        Format(
            formatId = formatId,
            formatNote = formatNote,
            ext = ext,
            acodec = acodec,
            vcodec = vcodec,
            url = url,
            protocol = protocol,
            width = width,
            height = height,
            fps = fps,
            audioExt = audioExt,
            videoExt = videoExt,
            format = format,
            resolution = resolution,
            vbr = vbr,
            abr = abr,
            tbr = tbr,
            fileSize = fileSize,
            fileSizeApprox = fileSizeApprox,
        )
}

@Serializable
data class PlaylistResult(
    val uploader: String? = null,
    val availability: String? = null,
    val channel: String? = null,
    val title: String? = null,
    val description: String? = null,
    @SerialName("_type") val type: String? = null,
    val entries: List<PlaylistEntry>? = emptyList(),
    @SerialName("webpage_url") val webpageUrl: String? = null,
    @SerialName("original_url") val originalUrl: String? = null,
    @SerialName("extractor_key") val extractorKey: String? = null,
) : YoutubeDLInfo

@Serializable
data class Thumbnail(val url: String, val height: Double = .0, val width: Double = .0)

@Serializable
data class PlaylistEntry(
    @SerialName("_type") val type: String? = null,
    @SerialName("ie_key") val ieKey: String? = null,
    val id: String? = null,
    val url: String? = null,
    val title: String? = null,
    val duration: Double? = .0,
    @SerialName("duration_string") val durationString: String? = null,
    val uploader: String? = null,
    val channel: String? = null,
    @SerialName("channel_id") val channelId: String? = null,
    @SerialName("channel_url") val channelUrl: String? = null,
    @SerialName("view_count") val viewCount: Long? = null,
    val thumbnail: String? = null,
    val thumbnails: List<Thumbnail>? = emptyList(),
)

@Serializable
data class SubtitleFormat(
    val ext: String,
    val url: String,
    val name: String? = null,
    val protocol: String? = null,
)

fun normalizeThumbnailUrl(rawUrl: String?): String {
    val trimmed = rawUrl?.trim().orEmpty()
    if (trimmed.isEmpty()) return ""
    var resolved = trimmed.toHttpsUrl()
    resolved =
        resolved
            .replace("%{width}", "640")
            .replace("%{height}", "360")
            .replace("{width}", "640")
            .replace("{height}", "360")
    return resolved
}

private fun isYouTubeAlbumMaxResThumbnail(url: String): Boolean {
    val lower = url.lowercase()
    return lower.contains("i9.ytimg.com/s_p/") && lower.endsWith("/maxresdefault.jpg")
}

fun VideoInfo.resolveBestThumbnailUrl(): String {
    val candidates =
        buildList {
            normalizeThumbnailUrl(thumbnail).takeIf { it.isNotBlank() }?.let(::add)
            thumbnails
                .orEmpty()
                .filter { it.url.isNotBlank() }
                .sortedByDescending { thumb ->
                    if (thumb.width > 0.0 && thumb.height > 0.0) thumb.width * thumb.height
                    else thumb.width + thumb.height
                }
                .map { normalizeThumbnailUrl(it.url) }
                .filter { it.isNotBlank() }
                .forEach(::add)
        }.distinct()

    if (candidates.isEmpty()) return ""
    // YouTube Music OLAK5uy_* album playlists frequently list i9.ytimg.com/s_p/.../maxresdefault.jpg
    // even when that file 404s; prefer verified sd/hqdefault/lh3 candidates when available.
    return candidates.firstOrNull { !isYouTubeAlbumMaxResThumbnail(it) } ?: candidates.first()
}

fun PlaylistEntry.resolveBestThumbnailUrl(isYouTubePlaylist: Boolean = false): String {
    val candidates =
        buildList {
            thumbnails
                .orEmpty()
                .filter { it.url.isNotBlank() }
                .asReversed()
                .sortedByDescending { thumb ->
                    if (thumb.width > 0.0 && thumb.height > 0.0) thumb.width * thumb.height
                    else thumb.width + thumb.height
                }
                .map { normalizeThumbnailUrl(it.url) }
                .filter { it.isNotBlank() }
                .forEach(::add)
            normalizeThumbnailUrl(thumbnail).takeIf { it.isNotBlank() }?.let(::add)
        }.distinct()

    if (candidates.isNotEmpty()) {
        return candidates.firstOrNull { !isYouTubeAlbumMaxResThumbnail(it) } ?: candidates.first()
    }

    val entryId = id?.trim()?.takeIf { it.length == 11 } ?: return ""
    val isYouTubeEntry =
        ieKey?.contains("Youtube", ignoreCase = true) == true || isYouTubePlaylist
    return if (isYouTubeEntry) {
        "https://i.ytimg.com/vi/$entryId/mqdefault.jpg"
    } else {
        ""
    }
}

