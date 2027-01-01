package com.bettertube.app.download

import androidx.annotation.CheckResult
import com.bettertube.app.download.Task.DownloadState.Idle
import com.bettertube.app.download.Task.DownloadState.ReadyWithInfo
import com.bettertube.app.util.DownloadUtil.DownloadPreferences
import com.bettertube.app.util.Format
import com.bettertube.app.util.PlaylistResult
import com.bettertube.app.util.VideoClip
import com.bettertube.app.util.VideoInfo
import com.bettertube.app.util.normalizeThumbnailUrl
import com.bettertube.app.util.resolveBestThumbnailUrl
import kotlin.math.roundToInt

object TaskFactory {
    @CheckResult
    fun createWithConfigurations(
        videoInfo: VideoInfo,
        formatList: List<Format>,
        videoClips: List<VideoClip>,
        splitByChapter: Boolean,
        newTitle: String,
        selectedSubtitles: List<String>,
        selectedAutoCaptions: List<String>,
    ): TaskWithState {
        val fileSize =
            formatList.fold(.0) { acc, format ->
                acc + (format.fileSize ?: format.fileSizeApprox ?: .0)
            }

        val info =
            videoInfo
                .run { if (fileSize != .0) copy(fileSize = fileSize) else this }
                .run { if (newTitle.isNotEmpty()) copy(title = newTitle) else this }

        val audioOnlyFormats = formatList.filter { it.isAudioOnly() }
        val videoFormats = formatList.filter { it.containsVideo() }
        val audioOnly = audioOnlyFormats.isNotEmpty() && videoFormats.isEmpty()
        val mergeAudioStream = audioOnlyFormats.size > 1
        val formatId = formatList.joinToString(separator = "+") { it.formatId.toString() }

        val subtitleLanguage =
            (selectedSubtitles + selectedAutoCaptions).joinToString(separator = ",")

        val originalUrlStr = info.originalUrl ?: info.webpageUrl.orEmpty()
        val isYouTubeSource = isYouTubeOrMusicUrl(originalUrlStr)
        val defaultLang =
            run {
                val deviceLang = java.util.Locale.getDefault().language.lowercase(java.util.Locale.US)
                if (deviceLang.isNotBlank() && deviceLang != "en") "$deviceLang,en" else "en"
            }

        val preferences =
            DownloadPreferences.createFromPreferences()
                .run {
                    copy(
                        formatIdString = formatId,
                        videoClips = videoClips,
                        splitByChapter = splitByChapter,
                        newTitle = newTitle,
                        mergeAudioStream = mergeAudioStream,
                        extractAudio = extractAudio || audioOnly,
                    )
                }
                .run {
                    when {
                        subtitleLanguage.isNotEmpty() ->
                            copy(
                                downloadSubtitle = true,
                                autoSubtitle = selectedAutoCaptions.isNotEmpty(),
                                subtitleLanguage = subtitleLanguage,
                                keepSubtitle = true,
                            )
                        isYouTubeSource ->
                            copy(
                                downloadSubtitle = true,
                                autoSubtitle = true,
                                subtitleLanguage = subtitleLanguage.ifEmpty { defaultLang },
                                keepSubtitle = true,
                            )
                        else -> this
                    }
                }

        val task = Task(url = info.originalUrl.toString(), preferences = preferences)
        val state =
            Task.State(
                downloadState = ReadyWithInfo,
                videoInfo = info,
                viewState =
                    Task.ViewState.fromVideoInfo(info = info)
                        .copy(videoFormats = videoFormats, audioOnlyFormats = audioOnlyFormats),
            )

        return TaskWithState(task, state)
    }

    @CheckResult
    fun createWithPlaylistResult(
        playlistUrl: String,
        indexList: List<Int>,
        playlistResult: PlaylistResult,
        preferences: DownloadPreferences,
    ): List<TaskWithState> {
        checkNotNull(playlistResult.entries)
        val indexEntryMap = indexList.associateWith { index -> playlistResult.entries[index - 1] }

        return indexEntryMap.map { (index, entry) ->
            val viewState =
                Task.ViewState(
                    url = entry.url ?: "",
                    title = entry.title ?: "${playlistResult.title} - $index",
                    duration = entry.duration?.roundToInt() ?: 0,
                    uploader = entry.uploader ?: entry.channel ?: playlistResult.channel ?: "",
                    thumbnailUrl =
                        entry.resolveBestThumbnailUrl(
                            isYouTubePlaylist =
                                playlistUrl.contains("youtube", ignoreCase = true) ||
                                    playlistUrl.contains("youtu.be", ignoreCase = true)
                        ).ifBlank { null },
                )
            val task = Task(url = playlistUrl, preferences = preferences, type = Task.TypeInfo.Playlist(index))
            val state = Task.State(downloadState = Idle, videoInfo = null, viewState = viewState)
            TaskWithState(task, state)
        }
    }

    data class PlaylistTaskItem(
        val playlistIndex: Int,
        val title: String,
        val durationSeconds: Int,
        val uploader: String,
        val thumbnailUrl: String?,
        val watchUrl: String?,
        val album: String = "",
        val strictTrackNaming: Boolean = false,
    )

    @CheckResult
    fun createForPlaylistItems(
        playlistUrl: String,
        items: List<PlaylistTaskItem>,
        preferences: DownloadPreferences,
    ): List<TaskWithState> {
        return items.map { item ->
            val directUrl = item.watchUrl?.takeIf { it.isNotBlank() }
            val taskUrl = directUrl ?: playlistUrl
            val taskType =
                if (directUrl != null) Task.TypeInfo.URL else Task.TypeInfo.Playlist(item.playlistIndex)
            val taskPreferences =
                preferences.copy(
                    downloadPlaylist = directUrl == null,
                    newTitle = if (item.strictTrackNaming && item.title.isNotBlank()) item.title else preferences.newTitle,
                    strictTrackNaming = item.strictTrackNaming || preferences.strictTrackNaming,
                )
            val viewState =
                Task.ViewState(
                    url = taskUrl,
                    title = item.title,
                    duration = item.durationSeconds,
                    uploader = item.uploader,
                    thumbnailUrl = item.thumbnailUrl?.let(::normalizeThumbnailUrl),
                )
            val task = Task(url = taskUrl, type = taskType, preferences = taskPreferences)
            val state = Task.State(downloadState = Idle, videoInfo = null, viewState = viewState)
            TaskWithState(task, state)
        }
    }

    internal fun isYouTubeOrMusicUrl(url: String): Boolean {
        val lowered = url.lowercase(java.util.Locale.US)
        return lowered.contains("youtube.com") ||
            lowered.contains("youtu.be") ||
            lowered.contains("music.youtube.com")
    }

    data class TaskWithState(val task: Task, val state: Task.State)
}
