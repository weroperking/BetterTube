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
import com.bettertube.app.util.VideoInfo
import com.bettertube.app.util.YouTubeMusicSyncHelper
import com.yausername.youtubedl_android.YoutubeDL
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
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
    private val taskStateMap = mutableStateMapOf<Task, Task.State>()
    private val snapshotFlow = snapshotFlow { taskStateMap.toMap() }
    private val imageLoader by lazy { ImageLoader(appContext) }
    @Volatile private var isServiceTimedOut = false

    init {
        scope.launch(Dispatchers.Default) {
            snapshotFlow
                .onEach { doYourWork() }
                .map { it.countRunning() }
                .distinctUntilChanged()
                .collect { if (it > 0) App.startService() else App.stopService() }
        }

        scope.launch(Dispatchers.IO) {
            enqueueFromBackup()

            snapshotFlow
                .map { it.filter { entry -> entry.value.downloadState !is Completed } }
                .distinctUntilChanged()
                .collect {
                    it.forEach { entry -> Log.d(TAG, entry.value.viewState.title) }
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
        taskStateMap +=
            task to Task.State(Idle, null, Task.ViewState(url = task.url, title = task.url))
    }

    override fun enqueue(task: Task, state: Task.State) {
        isServiceTimedOut = false
        taskStateMap += task to state
    }

    override fun enqueueBatch(tasks: List<TaskFactory.TaskWithState>) {
        if (tasks.isEmpty()) return
        isServiceTimedOut = false
        taskStateMap.putAll(tasks.associate { it.task to it.state })
    }

    override fun remove(task: Task): Boolean {
        NotificationUtil.cancelNotification(task.notificationId)
        if (taskStateMap.contains(task)) {
            taskStateMap.remove(task)
            return true
        }
        return false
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
        PreferenceUtil.encodeTaskListBackup(
            taskStateMap.filter { entry -> entry.value.downloadState !is Completed }
        )
    }

    override fun resumeQueuedTasks() {
        if (!isServiceTimedOut) return
        isServiceTimedOut = false
        doYourWork()
    }

    private var Task.state: Task.State
        get() = taskStateMap[this]!!
        set(value) {
            taskStateMap[this] = value
        }

    private var Task.downloadState: DownloadState
        get() = state.downloadState
        set(value) {
            val prevState = state
            taskStateMap[this] = prevState.copy(downloadState = value)
        }

    private var Task.info: VideoInfo?
        get() = state.videoInfo
        set(value) {
            val prevState = state
            taskStateMap[this] = prevState.copy(videoInfo = value)
        }

    private var Task.viewState: Task.ViewState
        get() = state.viewState
        set(value) {
            val prevState = state
            taskStateMap[this] = prevState.copy(viewState = value)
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
        scope
            .launch(Dispatchers.Default) {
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
                            info = fastResult.info
                            downloadState = ReadyWithInfo
                            viewState = Task.ViewState.fromVideoInfo(fastResult.info)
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
                        info = it
                        downloadState = ReadyWithInfo
                        viewState = Task.ViewState.fromVideoInfo(it)
                    }
                    .onFailure { throwable ->
                        if (
                            throwable is YoutubeDL.CanceledException ||
                                throwable is CancellationException
                        ) {
                            return@onFailure
                        }
                        task.downloadState = Error(throwable = throwable, action = FetchInfo)
                        val host = BrokenSiteReportUtil.extractHostOnly(url)
                        NotificationUtil.notifyError(
                            title = viewState.title,
                            textId = R.string.fetch_info_error_msg,
                            notificationId = notificationId,
                            report =
                                BrokenSiteReportUtil.sanitizeErrorExcerpt(
                                    throwable.message ?: throwable.toString(),
                                    host,
                                ),
                        )
                    }
            }
            .also { job -> downloadState = FetchingInfo(job = job, taskId = id) }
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
        scope
            .launch(Dispatchers.Default) {
                DownloadUtil.downloadVideo(
                        videoInfo = info,
                        taskId = id,
                        downloadPreferences = preferences,
                        progressCallback = { progressPercentage, _, text ->
                            val progress = progressPercentage / 100f
                            when (val preState = downloadState) {
                                is Running -> {
                                    downloadState =
                                        preState.copy(progress = progress, progressText = text)
                                    NotificationUtil.notifyProgress(
                                        notificationId = notificationId,
                                        progress = progressPercentage.toInt(),
                                        text = text,
                                        title = viewState.title,
                                        taskId = id,
                                    )
                                }
                                else -> {}
                            }
                        },
                    )
                    .onSuccess { pathList ->
                        downloadState = Completed(pathList.firstOrNull())

                        val text =
                            appContext.getString(
                                if (pathList.isEmpty()) R.string.status_completed
                                else R.string.download_finish_notification
                            )
                        val thumbnailBitmap = loadNotificationThumbnail(viewState.thumbnailUrl)
                        FileUtil.createIntentForOpeningFile(pathList.firstOrNull()).run {
                            NotificationUtil.finishNotification(
                                notificationId = notificationId,
                                title = viewState.title,
                                text = text,
                                intent =
                                    if (this != null)
                                        PendingIntent.getActivity(
                                            appContext,
                                            notificationId,
                                            this,
                                            PendingIntent.FLAG_UPDATE_CURRENT or
                                                PendingIntent.FLAG_IMMUTABLE,
                                        )
                                    else null,
                                largeIcon = thumbnailBitmap,
                            )
                        }
                    }
                    .onFailure { throwable ->
                        if (
                            throwable is YoutubeDL.CanceledException ||
                                throwable is CancellationException
                        ) {
                            return@onFailure
                        }

                        val isYouTube = FastMediaExtractor.isLikelyYouTubeUrl(url)
                        if (isYouTube && preferences.extractAudio) {
                            val directPath =
                                runCatching {
                                    val targetDir =
                                        File(
                                            if (preferences.privateDirectory) App.privateDownloadDir
                                            else App.audioDownloadDir
                                        )
                                    YouTubeMusicSyncHelper.downloadDirectAudioStream(
                                        watchUrl = url,
                                        targetDir = targetDir,
                                        customTitle = preferences.newTitle.ifBlank { info?.title.orEmpty() },
                                        preferredExt = if (preferences.audioConvertFormat == CONVERT_MP3) "mp3" else "m4a",
                                        cookieHeader = preferences.cookieHeader,
                                        progressCallback = { pct, text ->
                                            val progress = pct / 100f
                                            when (val preState = downloadState) {
                                                is Running -> {
                                                    downloadState = preState.copy(progress = progress, progressText = text)
                                                    NotificationUtil.notifyProgress(
                                                        notificationId = notificationId,
                                                        progress = pct.toInt(),
                                                        text = text,
                                                        title = viewState.title,
                                                        taskId = id,
                                                    )
                                                }
                                                else -> {}
                                            }
                                        },
                                    )
                                }.getOrNull()

                            if (directPath != null) {
                                downloadState = Completed(directPath)
                                val text = appContext.getString(R.string.download_finish_notification)
                                val thumbnailBitmap = loadNotificationThumbnail(viewState.thumbnailUrl)
                                FileUtil.createIntentForOpeningFile(directPath).run {
                                    NotificationUtil.finishNotification(
                                        notificationId = notificationId,
                                        title = viewState.title,
                                        text = text,
                                        intent =
                                            if (this != null)
                                                PendingIntent.getActivity(
                                                    appContext,
                                                    notificationId,
                                                    this,
                                                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                                                )
                                            else null,
                                        largeIcon = thumbnailBitmap,
                                    )
                                }
                                return@launch
                            }
                        }

                        downloadState = Error(throwable = throwable, action = Download)
                        val host = BrokenSiteReportUtil.extractHostOnly(url)
                        NotificationUtil.notifyError(
                            title = viewState.title,
                            textId = R.string.download_error_msg,
                            notificationId = notificationId,
                            report =
                                BrokenSiteReportUtil.sanitizeErrorExcerpt(
                                    throwable.message ?: throwable.toString(),
                                    host,
                                ),
                        )
                    }
            }
            .also { job -> downloadState = Running(job = job, taskId = id) }
    }

    private fun Task.downloadAdaptiveDirect(spec: FastMediaExtractor.AdaptiveDirectMediaSpec) {
        scope
            .launch(Dispatchers.IO) {
                DownloadUtil.downloadAdaptiveDirectMedia(
                        spec = spec,
                        sourceUrl = url,
                        downloadPreferences = preferences,
                        progressCallback = { progressPercentage, _, text ->
                            val progress = progressPercentage / 100f
                            when (val preState = downloadState) {
                                is Running -> {
                                    downloadState =
                                        preState.copy(progress = progress, progressText = text)
                                    NotificationUtil.notifyProgress(
                                        notificationId = notificationId,
                                        progress = progressPercentage.toInt(),
                                        text = text,
                                        title = viewState.title,
                                        taskId = id,
                                    )
                                }
                                else -> Unit
                            }
                        },
                    )
                    .onSuccess { pathList ->
                        downloadState = Completed(pathList.firstOrNull())
                        val text =
                            appContext.getString(
                                if (pathList.isEmpty()) R.string.status_completed
                                else R.string.download_finish_notification
                            )
                        val thumbnailBitmap = loadNotificationThumbnail(viewState.thumbnailUrl)
                        FileUtil.createIntentForOpeningFile(pathList.firstOrNull()).run {
                            NotificationUtil.finishNotification(
                                notificationId = notificationId,
                                title = viewState.title,
                                text = text,
                                intent =
                                    if (this != null)
                                        PendingIntent.getActivity(
                                            appContext,
                                            notificationId,
                                            this,
                                            PendingIntent.FLAG_UPDATE_CURRENT or
                                                PendingIntent.FLAG_IMMUTABLE,
                                        )
                                    else null,
                                largeIcon = thumbnailBitmap,
                            )
                        }
                    }
                    .onFailure { throwable ->
                        if (throwable is CancellationException) {
                            return@onFailure
                        }
                        val fallbackInfo = info
                        if (fallbackInfo != null) {
                            Log.w(TAG, "Adaptive direct download failed (${throwable.message}); falling back to yt-dlp", throwable)
                            DownloadUtil.downloadVideo(
                                videoInfo = fallbackInfo,
                                taskId = id,
                                downloadPreferences = preferences,
                                progressCallback = { progressPercentage, _, text ->
                                    val progress = progressPercentage / 100f
                                    when (val preState = downloadState) {
                                        is Running -> {
                                            downloadState =
                                                preState.copy(progress = progress, progressText = text)
                                            NotificationUtil.notifyProgress(
                                                notificationId = notificationId,
                                                progress = progressPercentage.toInt(),
                                                text = text,
                                                title = viewState.title,
                                                taskId = id,
                                            )
                                        }
                                        else -> Unit
                                    }
                                },
                            ).onSuccess { pathList ->
                                downloadState = Completed(pathList.firstOrNull())
                                val text =
                                    appContext.getString(
                                        if (pathList.isEmpty()) R.string.status_completed
                                        else R.string.download_finish_notification
                                    )
                                val thumbnailBitmap = loadNotificationThumbnail(viewState.thumbnailUrl)
                                FileUtil.createIntentForOpeningFile(pathList.firstOrNull()).run {
                                    NotificationUtil.finishNotification(
                                        notificationId = notificationId,
                                        title = viewState.title,
                                        text = text,
                                        intent =
                                            if (this != null)
                                                PendingIntent.getActivity(
                                                    appContext,
                                                    notificationId,
                                                    this,
                                                    PendingIntent.FLAG_UPDATE_CURRENT or
                                                        PendingIntent.FLAG_IMMUTABLE,
                                                )
                                            else null,
                                        largeIcon = thumbnailBitmap,
                                    )
                                }
                                return@launch
                            }.onFailure { fallbackErr ->
                                downloadState = Error(throwable = fallbackErr, action = Download)
                                val host = BrokenSiteReportUtil.extractHostOnly(url)
                                NotificationUtil.notifyError(
                                    title = viewState.title,
                                    textId = R.string.download_error_msg,
                                    notificationId = notificationId,
                                    report =
                                        BrokenSiteReportUtil.sanitizeErrorExcerpt(
                                            fallbackErr.message ?: fallbackErr.toString(),
                                            host,
                                        ),
                                )
                                return@launch
                            }
                        }
                        downloadState = Error(throwable = throwable, action = Download)
                    }
            }
            .also { job -> downloadState = Running(job = job, taskId = id) }
    }

    private fun Task.downloadDirect(spec: TypeInfo.DirectMedia) {
        scope
            .launch(Dispatchers.IO) {
                DownloadUtil.downloadDirectMedia(
                        spec = spec,
                        sourceUrl = url,
                        downloadPreferences = preferences,
                        progressCallback = { progressPercentage, _, text ->
                            val progress = progressPercentage / 100f
                            when (val preState = downloadState) {
                                is Running -> {
                                    downloadState =
                                        preState.copy(progress = progress, progressText = text)
                                    NotificationUtil.notifyProgress(
                                        notificationId = notificationId,
                                        progress = progressPercentage.toInt(),
                                        text = text,
                                        title = viewState.title,
                                        taskId = id,
                                    )
                                }
                                else -> Unit
                            }
                        },
                    )
                    .onSuccess { pathList ->
                        downloadState = Completed(pathList.firstOrNull())
                        val text =
                            appContext.getString(
                                if (pathList.isEmpty()) R.string.status_completed
                                else R.string.download_finish_notification
                            )
                        val thumbnailBitmap = loadNotificationThumbnail(viewState.thumbnailUrl)
                        FileUtil.createIntentForOpeningFile(pathList.firstOrNull()).run {
                            NotificationUtil.finishNotification(
                                notificationId = notificationId,
                                title = viewState.title,
                                text = text,
                                intent =
                                    if (this != null)
                                        PendingIntent.getActivity(
                                            appContext,
                                            notificationId,
                                            this,
                                            PendingIntent.FLAG_UPDATE_CURRENT or
                                                PendingIntent.FLAG_IMMUTABLE,
                                        )
                                    else null,
                                largeIcon = thumbnailBitmap,
                            )
                        }
                    }
                    .onFailure { throwable ->
                        if (throwable is CancellationException) {
                            return@onFailure
                        }
                        val fallbackInfo = info
                        if (!spec.isImageOrGif && fallbackInfo != null) {
                            Log.w(TAG, "Direct stream failed (${throwable.message}); falling back to yt-dlp", throwable)
                            DownloadUtil.downloadVideo(
                                videoInfo = fallbackInfo,
                                taskId = id,
                                downloadPreferences = preferences,
                                progressCallback = { progressPercentage, _, text ->
                                    val progress = progressPercentage / 100f
                                    when (val preState = downloadState) {
                                        is Running -> {
                                            downloadState =
                                                preState.copy(progress = progress, progressText = text)
                                            NotificationUtil.notifyProgress(
                                                notificationId = notificationId,
                                                progress = progressPercentage.toInt(),
                                                text = text,
                                                title = viewState.title,
                                                taskId = id,
                                            )
                                        }
                                        else -> Unit
                                    }
                                },
                            ).onSuccess { pathList ->
                                downloadState = Completed(pathList.firstOrNull())
                                val text =
                                    appContext.getString(
                                        if (pathList.isEmpty()) R.string.status_completed
                                        else R.string.download_finish_notification
                                    )
                                val thumbnailBitmap = loadNotificationThumbnail(viewState.thumbnailUrl)
                                FileUtil.createIntentForOpeningFile(pathList.firstOrNull()).run {
                                    NotificationUtil.finishNotification(
                                        notificationId = notificationId,
                                        title = viewState.title,
                                        text = text,
                                        intent =
                                            if (this != null)
                                                PendingIntent.getActivity(
                                                    appContext,
                                                    notificationId,
                                                    this,
                                                    PendingIntent.FLAG_UPDATE_CURRENT or
                                                        PendingIntent.FLAG_IMMUTABLE,
                                                )
                                            else null,
                                        largeIcon = thumbnailBitmap,
                                    )
                                }
                                return@launch
                            }.onFailure { fallbackErr ->
                                downloadState = Error(throwable = fallbackErr, action = Download)
                                val host = BrokenSiteReportUtil.extractHostOnly(url)
                                NotificationUtil.notifyError(
                                    title = viewState.title,
                                    textId = R.string.download_error_msg,
                                    notificationId = notificationId,
                                    report =
                                        BrokenSiteReportUtil.sanitizeErrorExcerpt(
                                            fallbackErr.message ?: fallbackErr.toString(),
                                            host,
                                        ),
                                )
                                return@launch
                            }
                        }
                        downloadState = Error(throwable = throwable, action = Download)
                        val host = BrokenSiteReportUtil.extractHostOnly(url)
                        NotificationUtil.notifyError(
                            title = viewState.title,
                            textId = R.string.download_error_msg,
                            notificationId = notificationId,
                            report =
                                BrokenSiteReportUtil.sanitizeErrorExcerpt(
                                    throwable.message ?: throwable.toString(),
                                    host,
                                ),
                        )
                    }
            }
            .also { job -> downloadState = Running(job = job, taskId = id) }
    }

    private fun Task.cancelImpl(): Boolean {
        if (!taskStateMap.containsKey(this)) return false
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
        return true
    }

    private fun Task.restartImpl() {
        when (val preState = downloadState) {
            is DownloadState.Restartable -> {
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
        scope
            .launch {
                DownloadUtil.executeCustomCommandTask(url, id, template, preferences) {
                        progressPercentage,
                        _,
                        text ->
                        val progress = progressPercentage / 100f
                        when (val preState = downloadState) {
                            is Running -> {
                                downloadState =
                                    preState.copy(progress = progress, progressText = text)
                                NotificationUtil.makeNotificationForCustomCommand(
                                    notificationId = notificationId,
                                    taskId = id,
                                    progress = progressPercentage.toInt(),
                                    templateName = template.name,
                                    taskUrl = url,
                                    text = text,
                                )
                            }
                            else -> {}
                        }
                    }
                    .onFailure { throwable ->
                        if (
                            throwable is YoutubeDL.CanceledException ||
                                throwable is CancellationException
                        ) {
                            return@onFailure
                        }
                        downloadState = Error(throwable = throwable, action = Download)
                        val host = BrokenSiteReportUtil.extractHostOnly(url)
                        NotificationUtil.notifyError(
                            title = viewState.title,
                            textId = R.string.download_error_msg,
                            notificationId = notificationId,
                            report =
                                BrokenSiteReportUtil.sanitizeErrorExcerpt(
                                    throwable.message ?: throwable.toString(),
                                    host,
                                ),
                        )
                    }
                    .onSuccess {
                        downloadState = Completed(null)

                        val text = appContext.getString(R.string.status_completed)

                        NotificationUtil.finishNotification(
                            notificationId = notificationId,
                            title = viewState.title,
                            text = text,
                            intent = null,
                        )
                    }
            }
            .also { downloadState = Running(job = it, taskId = id) }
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
