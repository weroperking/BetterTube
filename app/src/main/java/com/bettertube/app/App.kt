package com.bettertube.app

import android.annotation.SuppressLint
import android.app.Application
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.os.IBinder
import androidx.core.content.getSystemService
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.bettertube.app.data.FeedRepository
import com.bettertube.app.data.YtDlpFeedRepository
import com.bettertube.app.download.DownloaderV2
import com.bettertube.app.download.DownloaderV2Impl
import com.bettertube.app.ui.page.account.AccountViewModel
import com.bettertube.app.ui.page.download.DownloadTabViewModel
import com.bettertube.app.ui.page.download.HomePageViewModel
import com.bettertube.app.ui.page.download.ShareOverlayViewModel
import com.bettertube.app.ui.page.downloadv2.configure.DownloadDialogViewModel
import com.bettertube.app.ui.page.play.PlayTabViewModel
import com.bettertube.app.ui.page.settings.SettingsViewModel
import com.bettertube.app.ui.page.settings.network.CookiesViewModel
import com.bettertube.app.ui.page.tools.RecoverDeletedViewModel
import com.bettertube.app.ui.page.tools.VaultViewModel
import com.bettertube.app.ui.page.videolist.VideoListViewModel
import com.bettertube.app.util.COOKIES
import com.bettertube.app.util.MediaLibraryActions
import com.bettertube.app.util.MediaLibraryRestoreUtil
import com.bettertube.app.work.TrashCleanupWorker
import com.bettertube.app.util.AUDIO_DIRECTORY
import com.bettertube.app.util.COMMAND_DIRECTORY
import com.bettertube.app.util.DOWNLOAD_PATH_DISPLAY
import com.bettertube.app.util.DOWNLOAD_TREE_URI
import com.bettertube.app.util.Directory
import com.bettertube.app.util.DownloadUtil
import com.bettertube.app.util.FastMediaExtractor
import com.bettertube.app.util.FileUtil
import com.bettertube.app.util.FileUtil.createEmptyFile
import com.bettertube.app.util.FileUtil.getCookiesFile
import com.bettertube.app.util.FileUtil.getExternalDownloadDirectory
import com.bettertube.app.util.FileUtil.getExternalPrivateDownloadDirectory
import com.bettertube.app.util.HeadlessWebViewExtractor
import com.bettertube.app.util.NotificationUtil
import com.bettertube.app.util.PreferenceUtil
import com.bettertube.app.util.PreferenceUtil.getBoolean
import com.bettertube.app.util.PreferenceUtil.getString
import com.bettertube.app.util.PreferenceUtil.updateBoolean
import com.bettertube.app.util.PreferenceUtil.updateString
import com.bettertube.app.util.IMAGE_DIRECTORY
import com.bettertube.app.util.SDCARD_DOWNLOAD
import com.bettertube.app.util.SDCARD_URI
import com.bettertube.app.util.UpdateUtil
import com.bettertube.app.util.VaultEccMirror
import com.bettertube.app.util.VaultMediaStreaming
import com.bettertube.app.util.VIDEO_DIRECTORY
import com.bettertube.app.util.YT_DLP_VERSION
import com.tencent.mmkv.MMKV
import com.yausername.aria2c.Aria2c
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.core.context.startKoin
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

class App : Application(), ImageLoaderFactory {
    override fun newImageLoader(): ImageLoader = VaultMediaStreaming.getVaultImageLoader(this)

    override fun onCreate() {
        super.onCreate()
        MMKV.initialize(this)
        com.bettertube.app.util.telemetry.BetterTubeTelemetry.initialize(this)

        if (org.koin.core.context.GlobalContext.getOrNull() == null) {
            startKoin {
                androidLogger()
                androidContext(this@App)
                modules(
                module {
                    single<DownloaderV2> { DownloaderV2Impl(androidContext()) }
                    single<FeedRepository> { YtDlpFeedRepository() }
                    viewModel { DownloadDialogViewModel(downloader = get()) }
                    viewModel { HomePageViewModel() }
                    viewModel { DownloadTabViewModel(feedRepository = get(), downloader = get()) }
                    viewModel { ShareOverlayViewModel(savedStateHandle = get(), downloader = get()) }
                    viewModel { PlayTabViewModel(appContext = androidContext(), downloader = get()) }
                    viewModel { SettingsViewModel(appContext = androidContext()) }
                    viewModel { VaultViewModel(appContext = androidContext()) }
                    viewModel { RecoverDeletedViewModel(appContext = androidContext()) }
                    viewModel { AccountViewModel(appContext = androidContext(), feedRepository = get()) }
                    viewModel { CookiesViewModel() }
                    viewModel { VideoListViewModel() }
                }
            )
        }
    }

        context = applicationContext
        packageInfo =
            packageManager.run {
                if (Build.VERSION.SDK_INT >= 33)
                    getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
                else {
                    @Suppress("DEPRECATION")
                    getPackageInfo(packageName, 0)
                }
            }
        applicationScope = CoroutineScope(SupervisorJob())

        clipboard = getSystemService()!!
        connectivityManager = getSystemService()!!

        applicationScope.launch(Dispatchers.IO) {
            delay(2_200L)
            FastMediaExtractor.warmUp()
            HeadlessWebViewExtractor.warmUp()
        }

        applicationScope.launch(Dispatchers.IO) {
            delay(2_500L)
            runCatching { VaultEccMirror.detectAndHealOnStartup(this@App) }
            runCatching { MediaLibraryActions.purgeExpiredTrash(this@App) }
            runCatching { MediaLibraryRestoreUtil.scanAndRestoreExistingMedia(this@App) }
        }

        applicationScope.launch(Dispatchers.IO) {
            val startMs = System.currentTimeMillis()
            try {
                FFmpeg.init(this@App)
                com.bettertube.app.util.telemetry.BetterTubeTelemetry.markFfmpegReady(true)
                com.bettertube.app.util.telemetry.BetterTubeTelemetry.recordTrace(
                    operation = "ffmpeg_init",
                    durationMs = System.currentTimeMillis() - startMs,
                    outcome = "ok",
                )
            } catch (th: Throwable) {
                com.bettertube.app.util.telemetry.BetterTubeTelemetry.markFfmpegReady(false)
                com.bettertube.app.util.telemetry.BetterTubeTelemetry.recordTrace(
                    operation = "ffmpeg_init",
                    durationMs = System.currentTimeMillis() - startMs,
                    outcome = "error",
                    errorCategory = com.bettertube.app.util.telemetry.TelemetryClassifiers.errorCategoryFromThrowable(th),
                )
                withContext(Dispatchers.Main) { startCrashReportActivity(th, source = "ffmpeg_init") }
            } finally {
                ffmpegReady.complete(Unit)
            }
        }

        applicationScope.launch(Dispatchers.IO) {
            val ytStartMs = System.currentTimeMillis()
            try {
                YoutubeDL.init(this@App)
                com.bettertube.app.util.telemetry.BetterTubeTelemetry.recordTrace(
                    operation = "yt_dlp_init",
                    durationMs = System.currentTimeMillis() - ytStartMs,
                    outcome = "ok",
                )
                if (COOKIES.getBoolean(false) && !getCookiesFile().exists()) {
                    DownloadUtil.getCookiesContentFromDatabase().getOrNull()?.let {
                        FileUtil.writeContentToFile(it, getCookiesFile())
                    }
                }
            } catch (th: Throwable) {
                com.bettertube.app.util.telemetry.BetterTubeTelemetry.recordTrace(
                    operation = "yt_dlp_init",
                    durationMs = System.currentTimeMillis() - ytStartMs,
                    outcome = "error",
                    errorCategory = com.bettertube.app.util.telemetry.TelemetryClassifiers.errorCategoryFromThrowable(th),
                )
                withContext(Dispatchers.Main) { startCrashReportActivity(th, source = "yt_dlp_init") }
            } finally {
                ytDlpReady.complete(Unit)
            }

            val ariaStartMs = System.currentTimeMillis()
            try {
                ffmpegReady.await()
                Aria2c.init(this@App)
                com.bettertube.app.util.telemetry.BetterTubeTelemetry.recordTrace(
                    operation = "aria2c_init",
                    durationMs = System.currentTimeMillis() - ariaStartMs,
                    outcome = "ok",
                )
            } catch (th: Throwable) {
                com.bettertube.app.util.telemetry.BetterTubeTelemetry.recordTrace(
                    operation = "aria2c_init",
                    durationMs = System.currentTimeMillis() - ariaStartMs,
                    outcome = "error",
                    errorCategory = com.bettertube.app.util.telemetry.TelemetryClassifiers.errorCategoryFromThrowable(th),
                )
                withContext(Dispatchers.Main) { startCrashReportActivity(th, source = "aria2c_init") }
            } finally {
                engineReady.complete(Unit)
            }

            runCatching {
                YoutubeDL.getInstance().version(this@App)?.let { version ->
                    UpdateUtil.syncStoredYtDlpVersion(version)
                }
            }
            delay(2_500L)
            runCatching { UpdateUtil.deleteOutdatedApk() }
            UpdateUtil.maybeAutoUpdateYtDlp(this@App)
            UpdateUtil.maybeNotifyNewTools(this@App)
        }
        val rootDir = FileUtil.getBetterTubeRootDirectory(ensureExists = false)
        videoDownloadDir = FileUtil.getBetterTubeVideosDirectory(ensureExists = false).absolutePath
        audioDownloadDir = FileUtil.getBetterTubeAudiosDirectory(ensureExists = false).absolutePath
        imageDownloadDir = FileUtil.getBetterTubeImagesDirectory(ensureExists = false).absolutePath

        applicationScope.launch(Dispatchers.IO) {
            runCatching {
                FileUtil.getBetterTubeRootDirectory(ensureExists = true)
                FileUtil.getBetterTubeVideosDirectory(ensureExists = true)
                FileUtil.getBetterTubeAudiosDirectory(ensureExists = true)
                FileUtil.getBetterTubeImagesDirectory(ensureExists = true)
                FileUtil.getVideoSubtitlesDirectory(ensureExists = true)
                FileUtil.getAudioSubtitlesDirectory(ensureExists = true)
            }
            VIDEO_DIRECTORY.updateString(videoDownloadDir)
            AUDIO_DIRECTORY.updateString(audioDownloadDir)
            IMAGE_DIRECTORY.updateString(imageDownloadDir)
            COMMAND_DIRECTORY.updateString(rootDir.absolutePath)
            SDCARD_DOWNLOAD.updateBoolean(false)
            PreferenceUtil.modifyDownloadPathDisplay(rootDir.absolutePath)
            if (Build.VERSION.SDK_INT >= 26) NotificationUtil.createNotificationChannel()
            NotificationUtil.syncToolbarNotification()
            runCatching { TrashCleanupWorker.schedulePeriodic(this@App) }
        }

        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            startCrashReportActivity(e, source = "uncaught_exception", threadName = thread?.name)
        }
    }

    private fun startCrashReportActivity(
        th: Throwable,
        source: String = "uncaught_exception",
        threadName: String? = null,
    ) {
        th.printStackTrace()
        runCatching {
            com.bettertube.app.util.telemetry.BetterTubeTelemetry.recordCrash(
                throwable = th,
                source = source,
                fatal = true,
                threadName = threadName,
            )
        }
        startActivity(
            Intent(this, CrashReportActivity::class.java)
                .setAction("$packageName.error_report")
                .apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    putExtra("error_report", getVersionReport() + "\n" + th.stackTraceToString())
                }
        )
    }

    companion object {
        lateinit var clipboard: ClipboardManager
        lateinit var videoDownloadDir: String
        lateinit var audioDownloadDir: String
        lateinit var imageDownloadDir: String
        var applicationScope: CoroutineScope = CoroutineScope(SupervisorJob())
        lateinit var connectivityManager: ConnectivityManager
        lateinit var packageInfo: PackageInfo

        var isServiceRunning = false

        private val connection =
            object : ServiceConnection {
                override fun onServiceConnected(className: ComponentName, service: IBinder) {
                    val binder = service as DownloadService.DownloadServiceBinder
                    isServiceRunning = true
                }

                override fun onServiceDisconnected(arg0: ComponentName) {
                    isServiceRunning = false
                }
            }

        fun startService() {
            if (isServiceRunning) return
            Intent(context.applicationContext, DownloadService::class.java).also { intent ->
                context.applicationContext.bindService(intent, connection, Context.BIND_AUTO_CREATE)
            }
        }

        fun stopService() {
            if (!isServiceRunning) return
            try {
                isServiceRunning = false
                context.applicationContext.run { unbindService(connection) }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        val privateDownloadDir: String
            get() =
                getExternalPrivateDownloadDirectory().run {
                    createEmptyFile(".nomedia")
                    absolutePath
                }

        fun updateDownloadDir(uri: Uri, directoryType: Directory) {
            val rootDir = FileUtil.getBetterTubeRootDirectory().absolutePath
            videoDownloadDir = FileUtil.getBetterTubeVideosDirectory().absolutePath
            audioDownloadDir = FileUtil.getBetterTubeAudiosDirectory().absolutePath
            imageDownloadDir = FileUtil.getBetterTubeImagesDirectory().absolutePath
            SDCARD_DOWNLOAD.updateBoolean(false)
            PreferenceUtil.encodeString(VIDEO_DIRECTORY, videoDownloadDir)
            PreferenceUtil.encodeString(AUDIO_DIRECTORY, audioDownloadDir)
            PreferenceUtil.encodeString(IMAGE_DIRECTORY, imageDownloadDir)
            PreferenceUtil.encodeString(COMMAND_DIRECTORY, rootDir)
            PreferenceUtil.modifyDownloadPathDisplay(rootDir)
        }

        fun updateDownloadFolder(uri: Uri): String {
            val rootDir = FileUtil.getBetterTubeRootDirectory().absolutePath
            updateDownloadDir(uri, Directory.VIDEO)
            return rootDir
        }

        fun getVersionReport(): String {
            val versionName = packageInfo.versionName
            val versionCode =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    packageInfo.longVersionCode
                } else {
                    @Suppress("DEPRECATION")
                    packageInfo.versionCode.toLong()
                }
            val release =
                if (Build.VERSION.SDK_INT >= 30) {
                    Build.VERSION.RELEASE_OR_CODENAME
                } else {
                    Build.VERSION.RELEASE
                }
            return StringBuilder()
                .append("App version: $versionName ($versionCode)\n")
                .append("Device information: Android $release (API ${Build.VERSION.SDK_INT})\n")
                .append("Supported ABIs: ${Build.SUPPORTED_ABIS.contentToString()}\n")
                .append("Yt-dlp version: ${YT_DLP_VERSION.getString()}\n")
                .toString()
        }

        fun isFDroidBuild(): Boolean = false

        fun isDebugBuild(): Boolean = BuildConfig.DEBUG

        private val ytDlpReady = CompletableDeferred<Unit>()
        private val ffmpegReady = CompletableDeferred<Unit>()
        private val engineReady = CompletableDeferred<Unit>()

        suspend fun awaitYtDlpReady() {
            ytDlpReady.await()
        }

        suspend fun awaitFfmpegReady() {
            ffmpegReady.await()
        }

        suspend fun awaitEngineReady() {
            engineReady.await()
        }

        @SuppressLint("StaticFieldLeak") lateinit var context: Context
    }
}
