package com.bettertube.app.download

import android.app.PendingIntent
import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.util.Log
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.SnapshotStateMap
import coil.ImageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.bettertube.app.App
import com.bettertube.app.R
import com.bettertube.app.download.Task.DownloadState
import com.bettertube.app.download.Task.DownloadState.Canceled
import com.bettertube.app.download.Task.DownloadState.Completed
import com.bettertube.app.download.Task.DownloadState.Error
import com.bettertube.app.download.Task.DownloadState.FetchingInfo
import com.bettertube.app.download.Task.DownloadState.Idle
import com.bettertube.app.download.Task.DownloadState.ReadyWithInfo
import com.bettertube.app.download.Task.DownloadState.Running
import com.bettertube.app.download.Task.RestartableAction.Download
import com.bettertube.app.download.Task.RestartableAction.FetchInfo
import com.bettertube.app.download.Task.TypeInfo
import com.bettertube.app.util.BrokenSiteReportUtil
import com.bettertube.app.util.CONVERT_MP3
import com.bettertube.app.util.DownloadUtil
import com.bettertube.app.util.FastExtractResult
import com.bettertube.app.util.FastMediaExtractor
import com.bettertube.app.util.FORMAT_COMPATIBILITY
import com.bettertube.app.util.FileUtil
import com.bettertube.app.util.MAX_MOBILE_TASKS
import com.bettertube.app.util.MAX_WIFI_TASKS
import com.bettertube.app.util.NetworkUtil
import com.bettertube.app.util.NotificationUtil
import com.bettertube.app.util.PreferenceUtil
import com.bettertube.app.util.PreferenceUtil.getInt
import com.bettertube.app.util.RES_1080P
import com.bettertube.app.util.RES_1440P
import com.bettertube.app.util.RES_2160P
import com.bettertube.app.util.RES_360P
import com.bettertube.app.util.RES_480P
import com.bettertube.app.util.RES_720P
import com.bettertube.app.util.VaultMediaStreaming
import com.bettertube.app.util.VideoInfo
import com.bettertube.app.util.YouTubeMusicSyncHelper
import com.bettertube.app.util.telemetry.BetterTubeTelemetry
import com.bettertube.app.util.telemetry.TelemetryFormatChoice
import com.bettertube.app.util.telemetry.TelemetryMediaType
import com.yausername.youtubedl_android.YoutubeDL
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent

private const val TAG = "DownloaderV2"

interface DownloaderV2 {
    fun getTaskStateMap(): SnapshotStateMap<Task, Task.State>

    fun cancel(task: Task): Boolean

    fun cancel(taskId: String): Boolean {
        return getTaskStateMap().keys.find { it.id == taskId }?.let { cancel(it) } ?: false
    }

    fun restart(task: Task)

    fun enqueue(task: Task)

    fun enqueue(task: Task, state: Task.State)

    fun enqueue(taskWithState: TaskFactory.TaskWithState) {
        val (task, state) = taskWithState
        enqueue(task, state)
    }

    fun enqueueBatch(tasks: List<TaskFactory.TaskWithState>) {
        tasks.forEach(::enqueue)
    }

    fun remove(task: Task): Boolean

    fun cancelAndRemove(task: Task): Boolean {
        cancel(task)
        return remove(task)
    }

    fun onForegroundServiceTimeout() {}

    fun resumeQueuedTasks() {}
}

internal object FakeDownloaderV2 : DownloaderV2 {
    override fun getTaskStateMap(): SnapshotStateMap<Task, Task.State> = mutableStateMapOf()

    override fun cancel(task: Task): Boolean = false

    override fun restart(task: Task) {}

    override fun enqueue(task: Task) {}

    override fun enqueue(task: Task, state: Task.State) {}

    override fun remove(task: Task): Boolean = true

    override fun cancelAndRemove(task: Task): Boolean = true
}

@OptIn(FlowPreview::class)
class DownloaderV2Impl(private val appContext: Context) : DownloaderV2, KoinComponent {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val stateLock = Any()
    private val taskStateMap = mutableStateMapOf<Task, Task.State>()
    private val snapshotFlow = snapshotFlow { synchronized(stateLock) { taskStateMap.toMap() } }
    private val imageLoader: ImageLoader get() = VaultMediaStreaming.getVaultImageLoader(appContext)
    @Volatile private var isServiceTimedOut = false

    private fun Map<Task, Task.State>.lifecycleSignature(): List<Triple<String, Int, Boolean>> =
        entries
            .map { (task, state) ->
                val phase =
                    when (state.downloadState) {
                        is Idle -> 0
                        is FetchingInfo -> 1
                        ReadyWithInfo -> 2
                        is Running -> 3
                        is Canceled -> 4
                        is Error -> 5
                        is Completed -> 6
                    }
                Triple(task.id, phase, state.videoInfo != null)
            }
            .sortedBy { it.first }

    init {
        scope.launch(Dispatchers.Default) {
            snapshotFlow
                .map { it.lifecycleSignature() to it.countRunning() }
                .distinctUntilChanged()
                .onEach { doYourWork() }
                .map { (_, runningCount) -> runningCount }
                .distinctUntilChanged()
                .collect { if (it > 0) App.startService() else App.stopService() }
        }

        scope.launch(Dispatchers.IO) {
            enqueueFromBackup()

            snapshotFlow
                .map { it.filter { entry -> entry.value.downloadState !is Completed } }
                .distinctUntilChanged { old, new ->
                    old.keys == new.keys &&
                        old.all { (task, oldState) ->
                            val newState = new[task] ?: return@all false
                            oldState.downloadState::class == newState.downloadState::class &&
                                oldState.viewState.title == newState.viewState.title &&
                                oldState.videoInfo?.id == newState.videoInfo?.id
                        }
                }
                .debounce(1_000L)
                .collect {
                    PreferenceUtil.encodeTaskListBackup(it)
                }
        }

        scope.launch(Dispatchers.Default) {
            PreferenceUtil.AppSettingsStateFlow
                .map { Triple(it.maxWifiTasks, it.maxMobileTasks, it.cellularDownload) }
                .distinctUntilChanged()
                .collect { doYourWork() }
        }

        scope.launch(Dispatchers.Default) {
            NetworkUtil.observeConnectivity(appContext).collect {
                doYourWork()
            }
        }
    }

    private fun enqueueFromBackup() {
        val taskList =
            PreferenceUtil.decodeTaskListBackup()
                .filter { it.value.downloadState !is Completed }
                .mapValues { (_, state) ->
                    val preState = state.downloadState
                    val downloadState =
                        when (preState) {
                            is FetchingInfo,
                            Idle -> Canceled(action = FetchInfo)
                            is Running -> Canceled(action = Download, progress = preState.progress)
                            ReadyWithInfo -> Canceled(action = Download, progress = null)
                            else -> preState
                        }
                    state.copy(downloadState = downloadState)
                }
        taskList.forEach(::enqueue)
    }

    private fun Map<Task, Task.State>.countRunning(): Int = count { (_, state) ->
        state.downloadState is Running || state.downloadState is FetchingInfo
    }

    override fun getTaskStateMap(): SnapshotStateMap<Task, Task.State> = taskStateMap

    override fun enqueue(task: Task) {
        isServiceTimedOut = false
        synchronized(stateLock) {
            taskStateMap +=
                task to Task.State(Idle, null, Task.ViewState(url = task.url, title = task.url))
        }
    }

    override fun enqueue(task: Task, state: Task.State) {
        isServiceTimedOut = false
        synchronized(stateLock) {
            taskStateMap += task to state
        }
    }

    override fun enqueueBatch(tasks: List<TaskFactory.TaskWithState>) {
        if (tasks.isEmpty()) return
        isServiceTimedOut = false
        synchronized(stateLock) {
            taskStateMap.putAll(tasks.associate { it.task to it.state })
        }
    }

    override fun remove(task: Task): Boolean {
        NotificationUtil.cancelNotification(task.notificationId)
        return synchronized(stateLock) {
            if (taskStateMap.contains(task)) {
                taskStateMap.remove(task)
                true
            } else {
                false
            }
        }
    }

    override fun cancelAndRemove(task: Task): Boolean {
        task.cancelImpl()
        return remove(task)
    }

    override fun cancel(task: Task): Boolean = task.cancelImpl()

    override fun restart(task: Task) {
        isServiceTimedOut = false
        task.restartImpl()
    }

    override fun onForegroundServiceTimeout() {
        isServiceTimedOut = true
        val backupMap =
            synchronized(stateLock) {
                taskStateMap.entries.toList().forEach { (task, state) ->
                    when (val current = state.downloadState) {
                        is FetchingInfo -> {
                            runCatching { YoutubeDL.destroyProcessById(current.taskId) }
                            current.job.cancel()
                            NotificationUtil.cancelNotification(task.notificationId)
                            taskStateMap[task] = state.copy(downloadState = Idle)
                        }
                        is Running -> {
                            runCatching { YoutubeDL.destroyProcessById(current.taskId) }
                            current.job.cancel()
                            NotificationUtil.cancelNotification(task.notificationId)
                            val requeuedState = if (state.videoInfo != null) ReadyWithInfo else Idle
                            taskStateMap[task] = state.copy(downloadState = requeuedState)
                        }
                        else -> Unit
                    }
                }
                taskStateMap.filter { entry -> entry.value.downloadState !is Completed }
            }
        PreferenceUtil.encodeTaskListBackup(backupMap)
    }

    override fun resumeQueuedTasks() {
        if (!isServiceTimedOut) return
        isServiceTimedOut = false
        doYourWork()
    }

    private var Task.state: Task.State
        get() = synchronized(stateLock) { taskStateMap[this]!! }
        set(value) {
            synchronized(stateLock) { taskStateMap[this] = value }
        }

    private var Task.downloadState: DownloadState
        get() = synchronized(stateLock) { state.downloadState }
        set(value) {
            synchronized(stateLock) {
                val prevState = taskStateMap[this] ?: return
                taskStateMap[this] = prevState.copy(downloadState = value)
            }
        }

    private var Task.info: VideoInfo?
        get() = synchronized(stateLock) { taskStateMap[this]?.videoInfo }
        set(value) {
            synchronized(stateLock) {
                val prevState = taskStateMap[this] ?: return
                taskStateMap[this] = prevState.copy(videoInfo = value)
            }
        }

    private var Task.viewState: Task.ViewState
        get() = synchronized(stateLock) { state.viewState }
        set(value) {
            synchronized(stateLock) {
                val prevState = taskStateMap[this] ?: return
                taskStateMap[this] = prevState.copy(viewState = value)
            }
        }

    private fun isCancellationThrowable(throwable: Throwable?): Boolean {
        var current: Throwable? = throwable
        var depth = 0
        val visited = HashSet<Throwable>()
        while (current != null && depth < 10 && visited.add(current)) {
            if (current is CancellationException || current is YoutubeDL.CanceledException) {
                return true
            }
            val className = current::class.java.name
            val message = current.message.orEmpty()
            if (className.contains("CancellationException", ignoreCase = true) ||
                className.contains("JobCancellationException", ignoreCase = true) ||
                className.contains("CanceledException", ignoreCase = true) ||
                BrokenSiteReportUtil.isCancellationNoise(message)
            ) {
                return true
            }
            if (current.suppressedExceptions.any { sup -> isCancellationThrowable(sup) }) {
                return true
            }
            current = current.cause
            depth++
        }
        return false
    }

    private fun buildCleanErrorReport(throwable: Throwable, url: String): String {
        val host = BrokenSiteReportUtil.extractHostOnly(url)
        val raw =
            buildString {
                throwable.message?.takeIf { it.isNotBlank() }?.let { append(it) }
                val causeMsg = throwable.cause?.message?.takeIf { it.isNotBlank() }
                if (!causeMsg.isNullOrBlank() && !contains(causeMsg)) {
                    if (isNotEmpty()) append('\n')
                    append(causeMsg)
                }
            }.ifBlank { throwable.toString() }
        return BrokenSiteReportUtil.sanitizeErrorExcerpt(raw, host)
    }

    private fun Task.updateRunningProgress(
        progressPercentage: Float,
        text: String,
        onUpdated: (progressInt: Int, title: String) -> Unit = { _, _ -> },
    ) {
        val clampedPct = progressPercentage.coerceIn(0f, 99f)
        val rawProgress = clampedPct / 100f
        var effectivePctInt = clampedPct.toInt()
        val title =
            synchronized(stateLock) {
                val prevState = taskStateMap[this] ?: return@synchronized null
                val preState = prevState.downloadState
                if (preState is Running) {
                    val monotonicProgress = maxOf(preState.progress, rawProgress)
                    effectivePctInt = (monotonicProgress * 100f).toInt().coerceIn(0, 99)
                    taskStateMap[this] =
                        prevState.copy(
                            downloadState = preState.copy(progress = monotonicProgress, progressText = text)
                        )
                    prevState.viewState.title
                } else {
                    null
                }
            }
        if (title != null) {
            onUpdated(effectivePctInt, title)
        }
    }

    private fun Task.telemetryMediaType(): TelemetryMediaType =
        when (val taskType = type) {
            is TypeInfo.Playlist -> TelemetryMediaType.Playlist
            is TypeInfo.DirectMedia ->
                if (taskType.isImageOrGif) TelemetryMediaType.Image
                else if (preferences.extractAudio) TelemetryMediaType.Audio
                else TelemetryMediaType.Video
            is TypeInfo.CustomCommand -> TelemetryMediaType.Other
            TypeInfo.URL ->
                if (preferences.extractAudio) TelemetryMediaType.Audio
                else TelemetryMediaType.Video
        }

    private fun Task.telemetryFormatChoice(): TelemetryFormatChoice =
        when (val taskType = type) {
            is TypeInfo.DirectMedia ->
                if (taskType.convertMp4ToGif) TelemetryFormatChoice.ImageGif
                else if (taskType.isImageOrGif) TelemetryFormatChoice.ImageGallery
                else TelemetryFormatChoice.DirectStream
            is TypeInfo.CustomCommand -> TelemetryFormatChoice.CustomCommand
            else ->
                when {
                    preferences.downloadSubtitle -> TelemetryFormatChoice.WithSubtitles
                    preferences.extractAudio && preferences.audioConvertFormat == CONVERT_MP3 ->
                        TelemetryFormatChoice.AudioMp3
                    preferences.extractAudio -> TelemetryFormatChoice.AudioM4a
                    else -> TelemetryFormatChoice.QuickDefault
                }
        }

    private fun Task.markCompleted(path: String?, finishMessage: String) {
        val snapshotView =
            synchronized(stateLock) {
                val prevState = taskStateMap[this] ?: return@synchronized null
                taskStateMap[this] = prevState.copy(downloadState = Completed(path))
                prevState.viewState
            } ?: return
        BetterTubeTelemetry.trackDownloadCompleted(
            taskId = id,
            rawUrl = url,
            extractorKey = snapshotView.extractorKey,
            mediaType = telemetryMediaType(),
            formatChoice = telemetryFormatChoice(),
        )

        scope.launch(Dispatchers.IO) {
            val thumbnailBitmap = loadNotificationThumbnail(snapshotView.thumbnailUrl)
            val openIntent = FileUtil.createIntentForOpeningFile(path)
            NotificationUtil.finishNotification(
                notificationId = notificationId,
                title = snapshotView.title,
                text = finishMessage,
                intent =
                    if (openIntent != null) {
                        PendingIntent.getActivity(
                            appContext,
                            notificationId,
                            openIntent,
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                        )
                    } else {
                        null
                    },
                largeIcon = thumbnailBitmap,
            )
        }
    }

    private val Task.notificationId: Int
        get() = id.hashCode()

    private fun effectiveMaxConcurrency(): Int {
        val isMetered = App.connectivityManager.isActiveNetworkMetered
        return if (isMetered) {
            MAX_MOBILE_TASKS.getInt().coerceIn(1, 12)
        } else {
            MAX_WIFI_TASKS.getInt().coerceIn(1, 12)
        }
    }

    @Synchronized
    private fun doYourWork() {
        if (isServiceTimedOut || !PreferenceUtil.isNetworkAvailableForDownload()) return
        val hasDirectMedia =
            taskStateMap.any { (task, state) ->
                task.type is TypeInfo.DirectMedia &&
                    (state.downloadState == ReadyWithInfo || state.downloadState == Idle)
            }
        val maxConcurrency =
            if (hasDirectMedia) maxOf(effectiveMaxConcurrency(), 8) else effectiveMaxConcurrency()
        while (!isServiceTimedOut &&
            PreferenceUtil.isNetworkAvailableForDownload() &&
            taskStateMap.countRunning() < maxConcurrency
        ) {
            val next =
                taskStateMap.entries
                    .sortedBy { (_, state) -> state.downloadState }
                    .firstOrNull { (_, state) ->
                        state.downloadState == ReadyWithInfo || state.downloadState == Idle
                    }
                    ?: break
            val (task, state) = next
            when (state.downloadState) {
                Idle -> task.prepare()
                ReadyWithInfo -> task.download()
                else -> break
            }
        }
    }

    private fun Task.prepare() {
        check(downloadState == Idle)
        when (type) {
            is TypeInfo.CustomCommand -> execute()
            is TypeInfo.DirectMedia -> {
                downloadState = ReadyWithInfo
                downloadDirect(type)
            }
            else -> fetchInfo()
        }
    }

    private fun Task.fetchInfo() {
        check(downloadState == Idle)
        val task = this
        val taskInfo = task.type
        val playlistIndex = if (taskInfo is TypeInfo.Playlist) taskInfo.index else null
        val job =
            scope.launch(Dispatchers.Default, start = CoroutineStart.LAZY) {
                if (playlistIndex == null) {
                    val fastResult =
                        FastMediaExtractor.tryFastExtractBeforeYtDlp(
                            url = url,
                            cookieOverride = preferences.cookieHeader,
                            userAgentOverride = preferences.userAgentString,
                            refererOverride = preferences.refererUrl,
                        )
                    when (fastResult) {
                        is FastExtractResult.DrmProtected -> {
                            val drmMessage =
                                appContext.getString(
                                    R.string.drm_protected_message,
                                    fastResult.platform,
                                )
                            task.downloadState =
                                Error(
                                    throwable = IllegalStateException(drmMessage),
                                    action = FetchInfo,
                                )
                            return@launch
                        }
                        is FastExtractResult.SingleInfo -> {
                            synchronized(stateLock) {
                                val prevState = taskStateMap[task] ?: return@synchronized
                                taskStateMap[task] =
                                    prevState.copy(
                                        videoInfo = fastResult.info,
                                        downloadState = ReadyWithInfo,
                                        viewState = Task.ViewState.fromVideoInfo(fastResult.info),
                                    )
                            }
                            return@launch
                        }
                        else -> Unit
                    }
                }

                DownloadUtil.fetchVideoInfoFromUrl(
                        url = url,
                        playlistIndex = playlistIndex,
                        preferences = preferences,
                        taskKey = id,
                    )
                    .onSuccess {
                        synchronized(stateLock) {
                            val prevState = taskStateMap[task] ?: return@synchronized
                            taskStateMap[task] =
                                prevState.copy(
                                    videoInfo = it,
                                    downloadState = ReadyWithInfo,
                                    viewState = Task.ViewState.fromVideoInfo(it),
                                )
                        }
                    }
                    .onFailure { throwable ->
                        if (isCancellationThrowable(throwable)) {
                            return@onFailure
                        }
                        task.downloadState = Error(throwable = throwable, action = FetchInfo)
                        NotificationUtil.notifyError(
                            title = viewState.title,
                            textId = R.string.fetch_info_error_msg,
                            notificationId = notificationId,
                            report = buildCleanErrorReport(throwable, url),
                        )
                    }
            }
        downloadState = FetchingInfo(job = job, taskId = id)
        job.start()
    }

    private fun Task.download() {
        if (type is TypeInfo.DirectMedia) {
            downloadDirect(type)
            return
        }
        check(downloadState == ReadyWithInfo && info != null)
        if (type is TypeInfo.CustomCommand) {
            execute()
            return
        }
        val currentInfo = info
        val usesGenericFormatSelection =
            preferences.formatIdString.isBlank() ||
                preferences.formatIdString.contains("height<=")
        if (
            currentInfo != null &&
                usesGenericFormatSelection &&
                !preferences.sponsorBlock &&
                !preferences.useDownloadArchive &&
                !preferences.downloadSubtitle &&
                !preferences.splitByChapter &&
                preferences.videoClips.isEmpty()
        ) {
            val desiredAudioExt =
                if (preferences.extractAudio && preferences.audioConvertFormat == CONVERT_MP3) {
                    "mp3"
                } else {
                    "m4a"
                }
            val maxVideoHeight =
                Regex("""height<=(\d+)""")
                    .find(preferences.formatIdString)
                    ?.groupValues
                    ?.getOrNull(1)
                    ?.toIntOrNull()
                    ?: when (preferences.videoResolution) {
                        RES_2160P -> 2160
                        RES_1440P -> 1440
                        RES_1080P -> 1080
                        RES_720P -> 720
                        RES_480P -> 480
                        RES_360P -> 360
                        else -> 1080
                    }
            val directSpec =
                FastMediaExtractor.resolveDirectDownloadSpec(
                    info = currentInfo,
                    isAudioOnly = preferences.extractAudio,
                    desiredAudioExt = desiredAudioExt,
                    maxVideoHeight = maxVideoHeight,
                    hasSubtitles = preferences.downloadSubtitle,
                    hasClips = preferences.videoClips.isNotEmpty(),
                    splitByChapter = preferences.splitByChapter,
                    customTitle = preferences.newTitle,
                    refererOverride = preferences.refererUrl,
                    cookieOverride = preferences.cookieHeader,
                    userAgentOverride = preferences.userAgentString,
                )
            if (directSpec != null) {
                downloadDirect(directSpec)
                return
            }

            if (!preferences.extractAudio) {
                val adaptiveSpec =
                    FastMediaExtractor.resolveAdaptiveDirectSpec(
                        info = currentInfo,
                        maxVideoHeight = maxVideoHeight,
                        preferCompatibility = preferences.videoFormat == FORMAT_COMPATIBILITY,
                        mergeToMkv = preferences.mergeToMkv,
                        hasSubtitles = preferences.downloadSubtitle,
                        hasClips = preferences.videoClips.isNotEmpty(),
                        splitByChapter = preferences.splitByChapter,
                        customTitle = preferences.newTitle,
                        refererOverride = preferences.refererUrl,
                        cookieOverride = preferences.cookieHeader,
                        userAgentOverride = preferences.userAgentString,
                    )
                if (adaptiveSpec != null) {
                    downloadAdaptiveDirect(adaptiveSpec)
                    return
                }
            }
        }
        val job =
            scope.launch(Dispatchers.Default, start = CoroutineStart.LAZY) {
                DownloadUtil.downloadVideo(
                        videoInfo = info,
                        taskId = id,
                        downloadPreferences = preferences,
                        progressCallback = { progressPercentage, _, text ->
                            updateRunningProgress(progressPercentage, text) { progressInt, title ->
                                NotificationUtil.notifyProgress(
                                    notificationId = notificationId,
                                    progress = progressInt,
                                    text = text,
                                    title = title,
                                    taskId = id,
                                )
                            }
                        },
                    )
                    .onSuccess { pathList ->
                        val text =
                            appContext.getString(
                                if (pathList.isEmpty()) R.string.status_completed
                                else R.string.download_finish_notification
                            )
                        markCompleted(pathList.firstOrNull(), text)
                    }
                    .onFailure { throwable ->
                        if (isCancellationThrowable(throwable)) {
                            return@onFailure
                        }

                        val isYouTube = FastMediaExtractor.isLikelyYouTubeUrl(url)
                        if (isYouTube && preferences.extractAudio) {
                            val directPath =
                                runCatching {
                                    val stagingDir =
                                        File(appContext.cacheDir, "ytm_direct_${id.hashCode()}")
                                            .apply { mkdirs() }
                                    try {
                                        val downloadedTempPath =
                                            YouTubeMusicSyncHelper.downloadDirectAudioStream(
                                                watchUrl = url,
                                                targetDir = stagingDir,
                                                customTitle =
                                                    preferences.newTitle.ifBlank { info?.title.orEmpty() },
                                                preferredExt =
                                                    if (preferences.audioConvertFormat == CONVERT_MP3) "mp3"
                                                    else "m4a",
                                                cookieHeader = preferences.cookieHeader,
                                                progressCallback = { pct, text ->
                                                    updateRunningProgress(pct, text) { progressInt, title ->
                                                        NotificationUtil.notifyProgress(
                                                            notificationId = notificationId,
                                                            progress = progressInt,
                                                            text = text,
                                                            title = title,
                                                            taskId = id,
                                                        )
                                                    }
                                                },
                                            )
                                        val tempFile = downloadedTempPath?.let(::File)?.takeIf { it.exists() && it.length() > 0L }
                                        if (tempFile != null) {
                                            val ext = tempFile.extension.ifBlank { "m4a" }
                                            val persistedPath =
                                                DownloadUtil.persistFileToOrganizedStorage(
                                                    sourceTempFile = tempFile,
                                                    sanitizedTitle =
                                                        tempFile.nameWithoutExtension.ifBlank {
                                                            DownloadUtil.sanitizeStrictTrackFilename(
                                                                preferences.newTitle.ifBlank {
                                                                    info?.title.orEmpty()
                                                                }
                                                            )
                                                        },
                                                    ext = ext,
                                                    isImageOrGif = false,
                                                    mediaUrl = url,
                                                    preferences = preferences,
                                                )
                                            if (!preferences.privateMode) {
                                                val cleanTitle =
                                                    DownloadUtil.sanitizeDownloadTitle(
                                                        rawTitle =
                                                            preferences.newTitle.ifBlank {
                                                                info?.title.orEmpty()
                                                            },
                                                        extractor = info?.extractorKey.orEmpty(),
                                                        id = info?.id.orEmpty(),
                                                    )
                                                com.bettertube.app.util.DatabaseUtil.insertInfoReturning(
                                                    com.bettertube.app.database.objects.DownloadedVideoInfo(
                                                        id = 0,
                                                        videoTitle = cleanTitle,
                                                        videoAuthor =
                                                            info?.uploader
                                                                ?: info?.channel
                                                                ?: "",
                                                        videoUrl = url,
                                                        thumbnailUrl =
                                                            viewState.thumbnailUrl.orEmpty(),
                                                        videoPath = persistedPath,
                                                        extractor =
                                                            info?.extractorKey?.ifBlank { "YouTube" }
                                                                ?: "YouTube",
                                                        durationSeconds = info?.duration?.toInt() ?: 0,
                                                        fileSizeBytes = tempFile.length(),
                                                        qualityTag = ext.uppercase(java.util.Locale.US),
                                                        hasSubtitles = false,
                                                    )
                                                )
                                            }
                                            persistedPath
                                        } else {
                                            null
                                        }
                                    } finally {
                                        stagingDir.deleteRecursively()
                                    }
                                }.getOrNull()

                            if (directPath != null) {
                                markCompleted(
                                    directPath,
                                    appContext.getString(R.string.download_finish_notification),
                                )
                                return@launch
                            }
                        }

                        downloadState = Error(throwable = throwable, action = Download)
                        BetterTubeTelemetry.trackDownloadFailed(
                            taskId = id,
                            rawUrl = url,
                            extractorKey = viewState.extractorKey,
                            mediaType = telemetryMediaType(),
                            throwable = throwable,
                        )
                        NotificationUtil.notifyError(
                            title = viewState.title,
                            textId = R.string.download_error_msg,
                            notificationId = notificationId,
                            report = buildCleanErrorReport(throwable, url),
                        )
                    }
            }
        downloadState = Running(job = job, taskId = id)
        job.start()
    }

    private fun Task.downloadAdaptiveDirect(spec: FastMediaExtractor.AdaptiveDirectMediaSpec) {
        val job =
            scope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
                DownloadUtil.downloadAdaptiveDirectMedia(
                        spec = spec,
                        sourceUrl = url,
                        downloadPreferences = preferences,
                        progressCallback = { progressPercentage, _, text ->
                            updateRunningProgress(progressPercentage, text) { progressInt, title ->
                                NotificationUtil.notifyProgress(
                                    notificationId = notificationId,
                                    progress = progressInt,
                                    text = text,
                                    title = title,
                                    taskId = id,
                                )
                            }
                        },
                    )
                    .onSuccess { pathList ->
                        val text =
                            appContext.getString(
                                if (pathList.isEmpty()) R.string.status_completed
                                else R.string.download_finish_notification
                            )
                        markCompleted(pathList.firstOrNull(), text)
                    }
                    .onFailure { throwable ->
                        if (isCancellationThrowable(throwable)) {
                            return@onFailure
                        }
                        val currentFloorPct = ((downloadState as? Running)?.progress ?: 0f) * 100f
                        val fallbackInfo = info
                        if (fallbackInfo != null) {
                            Log.w(TAG, "Adaptive direct download failed (${throwable.message}); falling back to yt-dlp", throwable)
                            DownloadUtil.downloadVideo(
                                videoInfo = fallbackInfo,
                                taskId = id,
                                downloadPreferences = preferences,
                                minProgressFloor = currentFloorPct,
                                progressCallback = { progressPercentage, _, text ->
                                    updateRunningProgress(progressPercentage, text) { progressInt, title ->
                                        NotificationUtil.notifyProgress(
                                            notificationId = notificationId,
                                            progress = progressInt,
                                            text = text,
                                            title = title,
                                            taskId = id,
                                        )
                                    }
                                },
                            ).onSuccess { pathList ->
                                val text =
                                    appContext.getString(
                                        if (pathList.isEmpty()) R.string.status_completed
                                        else R.string.download_finish_notification
                                    )
                                markCompleted(pathList.firstOrNull(), text)
                                return@launch
                            }.onFailure { fallbackErr ->
                                if (isCancellationThrowable(fallbackErr)) {
                                    return@onFailure
                                }
                                downloadState = Error(throwable = fallbackErr, action = Download)
                                NotificationUtil.notifyError(
                                    title = viewState.title,
                                    textId = R.string.download_error_msg,
                                    notificationId = notificationId,
                                    report = buildCleanErrorReport(fallbackErr, url),
                                )
                                return@launch
                            }
                        }
                        downloadState = Error(throwable = throwable, action = Download)
                        NotificationUtil.notifyError(
                            title = viewState.title,
                            textId = R.string.download_error_msg,
                            notificationId = notificationId,
                            report = buildCleanErrorReport(throwable, url),
                        )
                    }
            }
        downloadState = Running(job = job, taskId = id)
        job.start()
    }

    private fun Task.downloadDirect(spec: TypeInfo.DirectMedia) {
        val job =
            scope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
                DownloadUtil.downloadDirectMedia(
                        spec = spec,
                        sourceUrl = url,
                        downloadPreferences = preferences,
                        progressCallback = { progressPercentage, _, text ->
                            updateRunningProgress(progressPercentage, text) { progressInt, title ->
                                NotificationUtil.notifyProgress(
                                    notificationId = notificationId,
                                    progress = progressInt,
                                    text = text,
                                    title = title,
                                    taskId = id,
                                )
                            }
                        },
                    )
                    .onSuccess { pathList ->
                        val text =
                            appContext.getString(
                                if (pathList.isEmpty()) R.string.status_completed
                                else R.string.download_finish_notification
                            )
                        markCompleted(pathList.firstOrNull(), text)
                    }
                    .onFailure { throwable ->
                        if (isCancellationThrowable(throwable)) {
                            return@onFailure
                        }
                        val currentFloorPct = ((downloadState as? Running)?.progress ?: 0f) * 100f
                        val fallbackInfo = info
                        if (!spec.isImageOrGif && fallbackInfo != null) {
                            Log.w(TAG, "Direct stream failed (${throwable.message}); falling back to yt-dlp", throwable)
                            DownloadUtil.downloadVideo(
                                videoInfo = fallbackInfo,
                                taskId = id,
                                downloadPreferences = preferences,
                                minProgressFloor = currentFloorPct,
                                progressCallback = { progressPercentage, _, text ->
                                    updateRunningProgress(progressPercentage, text) { progressInt, title ->
                                        NotificationUtil.notifyProgress(
                                            notificationId = notificationId,
                                            progress = progressInt,
                                            text = text,
                                            title = title,
                                            taskId = id,
                                        )
                                    }
                                },
                            ).onSuccess { pathList ->
                                val text =
                                    appContext.getString(
                                        if (pathList.isEmpty()) R.string.status_completed
                                        else R.string.download_finish_notification
                                    )
                                markCompleted(pathList.firstOrNull(), text)
                                return@launch
                            }.onFailure { fallbackErr ->
                                if (isCancellationThrowable(fallbackErr)) {
                                    return@onFailure
                                }
                                downloadState = Error(throwable = fallbackErr, action = Download)
                                NotificationUtil.notifyError(
                                    title = viewState.title,
                                    textId = R.string.download_error_msg,
                                    notificationId = notificationId,
                                    report = buildCleanErrorReport(fallbackErr, url),
                                )
                                return@launch
                            }
                        }
                        downloadState = Error(throwable = throwable, action = Download)
                        NotificationUtil.notifyError(
                            title = viewState.title,
                            textId = R.string.download_error_msg,
                            notificationId = notificationId,
                            report = buildCleanErrorReport(throwable, url),
                        )
                    }
            }
        downloadState = Running(job = job, taskId = id)
        job.start()
    }

    private fun Task.cancelImpl(): Boolean {
        val contains = synchronized(stateLock) { taskStateMap.containsKey(this) }
        if (!contains) return false
        when (val preState = downloadState) {
            is DownloadState.Cancelable -> {
                runCatching { YoutubeDL.destroyProcessById(preState.taskId) }
                preState.job.cancel()
                val progress = if (preState is Running) preState.progress else null
                NotificationUtil.cancelNotification(notificationId)
                downloadState = Canceled(action = preState.action, progress = progress)
            }
            Idle -> downloadState = Canceled(action = FetchInfo)
            ReadyWithInfo -> downloadState = Canceled(action = Download)
            else -> return false
        }
        BetterTubeTelemetry.trackDownloadCanceled(
            taskId = id,
            rawUrl = url,
            extractorKey = viewState.extractorKey,
            mediaType = telemetryMediaType(),
        )
        return true
    }

    private fun Task.restartImpl() {
        when (val preState = downloadState) {
            is DownloadState.Restartable -> {
                BetterTubeTelemetry.trackDownloadRetried(
                    taskId = id,
                    rawUrl = url,
                    extractorKey = viewState.extractorKey,
                    mediaType = telemetryMediaType(),
                )
                downloadState =
                    when (preState.action) {
                        Download -> ReadyWithInfo
                        FetchInfo -> Idle
                    }
            }
            else -> throw IllegalStateException()
        }
    }

    private fun Task.execute() {
        check(downloadState == Idle)
        check(type is TypeInfo.CustomCommand)
        val template = type.template
        val job =
            scope.launch(Dispatchers.Default, start = CoroutineStart.LAZY) {
                DownloadUtil.executeCustomCommandTask(url, id, template, preferences) {
                        progressPercentage,
                        _,
                        text ->
                        updateRunningProgress(progressPercentage, text) { progressInt, _ ->
                            NotificationUtil.makeNotificationForCustomCommand(
                                notificationId = notificationId,
                                taskId = id,
                                progress = progressInt,
                                templateName = template.name,
                                taskUrl = url,
                                text = text,
                            )
                        }
                    }
                    .onFailure { throwable ->
                        if (isCancellationThrowable(throwable)) {
                            return@onFailure
                        }
                        downloadState = Error(throwable = throwable, action = Download)
                        NotificationUtil.notifyError(
                            title = viewState.title,
                            textId = R.string.download_error_msg,
                            notificationId = notificationId,
                            report = buildCleanErrorReport(throwable, url),
                        )
                    }
                    .onSuccess {
                        markCompleted(null, appContext.getString(R.string.status_completed))
                    }
            }
        downloadState = Running(job = job, taskId = id)
        job.start()
    }

    private suspend fun loadNotificationThumbnail(thumbnailUrl: String?): Bitmap? {
        if (thumbnailUrl.isNullOrBlank()) return null
        return runCatching {
                val request =
                    ImageRequest.Builder(appContext)
                        .data(thumbnailUrl)
                        .size(256)
                        .allowHardware(false)
                        .build()
                val result = imageLoader.execute(request) as? SuccessResult
                (result?.drawable as? BitmapDrawable)?.bitmap
            }
            .getOrNull()
    }
}
