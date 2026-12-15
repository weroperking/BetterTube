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
import com.bettertube.app.util.SDCARD_DOWNLOAD
import com.bettertube.app.util.SDCARD_URI
import com.bettertube.app.util.UpdateUtil
import com.bettertube.app.util.VIDEO_DIRECTORY
import com.bettertube.app.util.YT_DLP_VERSION
import androidx.documentfile.provider.DocumentFile
import com.tencent.mmkv.MMKV
import com.yausername.aria2c.Aria2c
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.core.context.startKoin
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        MMKV.initialize(this)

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
            FastMediaExtractor.warmUp()
            HeadlessWebViewExtractor.warmUp()
        }

        applicationScope.launch(Dispatchers.IO) {
            runCatching { MediaLibraryActions.purgeExpiredTrash(this@App) }
            runCatching { MediaLibraryRestoreUtil.scanAndRestoreExistingMedia(this@App) }
        }

        applicationScope.launch(Dispatchers.IO) {
            try {
                FFmpeg.init(this@App)
            } catch (th: Throwable) {
                withContext(Dispatchers.Main) { startCrashReportActivity(th) }
            } finally {
                ffmpegReady.complete(Unit)
            }
        }

        applicationScope.launch(Dispatchers.IO) {
            try {
                YoutubeDL.init(this@App)
                if (COOKIES.getBoolean(false) && !getCookiesFile().exists()) {
                    DownloadUtil.getCookiesContentFromDatabase().getOrNull()?.let {
                        FileUtil.writeContentToFile(it, getCookiesFile())
                    }
                }
            } catch (th: Throwable) {
                withContext(Dispatchers.Main) { startCrashReportActivity(th) }
            } finally {
                ytDlpReady.complete(Unit)
            }

            try {
                ffmpegReady.await()
                Aria2c.init(this@App)
            } catch (th: Throwable) {
                withContext(Dispatchers.Main) { startCrashReportActivity(th) }
            } finally {
                engineReady.complete(Unit)
            }

            runCatching {
                YoutubeDL.getInstance().version(this@App)?.let { version ->
                    UpdateUtil.syncStoredYtDlpVersion(version)
                }
            }
            runCatching { UpdateUtil.deleteOutdatedApk() }
            UpdateUtil.maybeAutoUpdateYtDlp(this@App)
            UpdateUtil.maybeNotifyNewTools(this@App)
        }
        TrashCleanupWorker.schedulePeriodic(this)

        videoDownloadDir = VIDEO_DIRECTORY.getString(getExternalDownloadDirectory().absolutePath)
        audioDownloadDir = AUDIO_DIRECTORY.getString(File(videoDownloadDir, "Audio").absolutePath)
        if (!PreferenceUtil.containsKey(COMMAND_DIRECTORY)) {
            COMMAND_DIRECTORY.updateString(videoDownloadDir)
        }
        val initialPathDisplay =
            DOWNLOAD_PATH_DISPLAY.getString().ifBlank {
                if (SDCARD_DOWNLOAD.getBoolean() && SDCARD_URI.getString().isNotBlank()) {
                    SDCARD_URI.getString()
                } else {
                    videoDownloadDir
                }
            }
        PreferenceUtil.modifyDownloadPathDisplay(initialPathDisplay)
        if (Build.VERSION.SDK_INT >= 26) NotificationUtil.createNotificationChannel()
        NotificationUtil.syncToolbarNotification()

        Thread.setDefaultUncaughtExceptionHandler { _, e -> startCrashReportActivity(e) }
    }

    private fun startCrashReportActivity(th: Throwable) {
        th.printStackTrace()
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
        lateinit var applicationScope: CoroutineScope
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
            when (directoryType) {
                Directory.AUDIO -> {
                    val path = FileUtil.getRealPath(uri)
                    audioDownloadDir = path
                    PreferenceUtil.encodeString(AUDIO_DIRECTORY, path)
                }

                Directory.VIDEO -> {
                    updateDownloadFolder(uri)
                }

                Directory.CUSTOM_COMMAND -> {
                    FileUtil.getRealPath(uri)
                }

                Directory.SDCARD -> {
                    runCatching {
                        context.contentResolver?.takePersistableUriPermission(
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION or
                                Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                        )
                    }
                    PreferenceUtil.encodeString(SDCARD_URI, uri.toString())
                }
            }
        }

        fun updateDownloadFolder(uri: Uri): String {
            runCatching {
                context.contentResolver?.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            PreferenceUtil.encodeString(DOWNLOAD_TREE_URI, uri.toString())

            val pathStr = uri.path.orEmpty()
            val isPrimary = pathStr.contains("primary:")
            val realPath = if (isPrimary) FileUtil.getRealPath(uri) else null
            val canWriteDirectly =
                realPath != null &&
                    runCatching {
                        val dir = File(realPath)
                        if (!dir.exists()) dir.mkdirs()
                        val probe = File(dir, ".bettertube_write_probe")
                        probe.createNewFile().also { created -> if (created) probe.delete() }
                    }.getOrDefault(false)

            val displayPath =
                if (canWriteDirectly && realPath != null) {
                    SDCARD_DOWNLOAD.updateBoolean(false)
                    videoDownloadDir = realPath
                    audioDownloadDir = File(realPath, "Audio").absolutePath
                    PreferenceUtil.encodeString(VIDEO_DIRECTORY, videoDownloadDir)
                    PreferenceUtil.encodeString(AUDIO_DIRECTORY, audioDownloadDir)
                    PreferenceUtil.encodeString(COMMAND_DIRECTORY, videoDownloadDir)
                    realPath
                } else {
                    SDCARD_DOWNLOAD.updateBoolean(true)
                    PreferenceUtil.encodeString(SDCARD_URI, uri.toString())
                    val docName = DocumentFile.fromTreeUri(context, uri)?.name
                    realPath ?: docName ?: uri.lastPathSegment ?: uri.toString()
                }

            PreferenceUtil.modifyDownloadPathDisplay(displayPath)
            return displayPath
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
