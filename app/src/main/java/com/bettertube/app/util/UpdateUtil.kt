package com.bettertube.app.util

import android.content.Context
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import com.bettertube.app.App
import com.bettertube.app.App.Companion.applicationScope
import com.bettertube.app.App.Companion.context
import com.bettertube.app.R
import com.bettertube.app.util.FileUtil.getFileProvider
import com.bettertube.app.util.PreferenceUtil.getBoolean
import com.bettertube.app.util.PreferenceUtil.getInt
import com.bettertube.app.util.PreferenceUtil.getLong
import com.bettertube.app.util.PreferenceUtil.getString
import com.bettertube.app.util.PreferenceUtil.updateLong
import com.yausername.youtubedl_android.YoutubeDL
import java.io.File
import java.util.regex.Pattern
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.ResponseBody

object UpdateUtil {

    private const val OWNER = "weroperking"
    private const val REPO = "BetterTube"
    private val RELEASE_REPOS = listOf("BetterTube", "BetterTube-sync")
    private const val TAG = "UpdateUtil"
    const val PROJECT_REPO_URL = "https://github.com/$OWNER/$REPO"
    const val PROJECT_RELEASES_URL = "$PROJECT_REPO_URL/releases"
    const val PROJECT_ISSUES_URL = "$PROJECT_REPO_URL/issues/new"

    private val client = OkHttpClient()

    private val jsonFormat = Json { ignoreUnknownKeys = true }

    private const val YT_DLP_AUTO_UPDATE_INTERVAL_MS = 86_400_000L
    private const val MANDATORY_CHECK_THROTTLE_MS = 300_000L

    private val mutableYtDlpVersionFlow = MutableStateFlow(YT_DLP_VERSION.getString())
    val ytDlpVersionFlow: StateFlow<String> = mutableYtDlpVersionFlow.asStateFlow()

    sealed interface MandatoryUpdateUiState {
        data object Hidden : MandatoryUpdateUiState

        data class Available(
            val release: Release,
            val currentVersion: String,
            val latestVersion: String,
            val isDownloading: Boolean = false,
            val progressPercent: Int = 0,
            val downloadedBytes: Long = 0L,
            val totalBytes: Long = -1L,
            val readyApkFile: File? = null,
            val downloadsFileName: String? = null,
            val needsInstallPermission: Boolean = false,
            val errorMessage: String? = null,
        ) : MandatoryUpdateUiState
    }

    private val mutableMandatoryUpdateState =
        MutableStateFlow<MandatoryUpdateUiState>(MandatoryUpdateUiState.Hidden)
    val mandatoryUpdateState: StateFlow<MandatoryUpdateUiState> =
        mutableMandatoryUpdateState.asStateFlow()

    @Volatile private var lastMandatoryCheckAt: Long = 0L
    private var otaDownloadJob: Job? = null

    fun syncStoredYtDlpVersion(version: String) {
        if (version.isNotBlank()) {
            PreferenceUtil.encodeString(YT_DLP_VERSION, version)
            mutableYtDlpVersionFlow.value = version
        }
    }

    suspend fun maybeAutoUpdateYtDlp(appContext: Context = context): YoutubeDL.UpdateStatus? {
        if (!YT_DLP_AUTO_UPDATE.getBoolean(true)) return null
        val lastAttempt = YT_DLP_UPDATE_TIME.getLong(0L)
        val elapsed = System.currentTimeMillis() - lastAttempt
        if (lastAttempt > 0L && elapsed in 0 until YT_DLP_AUTO_UPDATE_INTERVAL_MS) {
            return null
        }
        if (!NetworkUtil.isOnline(appContext)) return null
        if (YT_DLP_AUTO_UPDATE_WIFI_ONLY.getBoolean(true) && !NetworkUtil.isWifiConnected(appContext)) {
            return null
        }
        return runCatching { updateYtDlp() }.getOrNull()
    }

    suspend fun updateYtDlp(): YoutubeDL.UpdateStatus? =
        withContext(Dispatchers.IO) {
            val channel =
                when (YT_DLP_UPDATE_CHANNEL.getInt()) {
                    YT_DLP_NIGHTLY -> YoutubeDL.UpdateChannel.NIGHTLY
                    else -> YoutubeDL.UpdateChannel.STABLE
                }

            YoutubeDL.getInstance()
                .updateYoutubeDL(appContext = context, updateChannel = channel)
                .also { status ->
                    val latestVersion =
                        YoutubeDL.getInstance().version(context)?.also { version ->
                            syncStoredYtDlpVersion(version)
                        } ?: YT_DLP_VERSION.getString()
                    YT_DLP_UPDATE_TIME.updateLong(System.currentTimeMillis())
                    if (status == YoutubeDL.UpdateStatus.DONE) {
                        NotificationUtil.notifyToolUpdate(
                            title = context.getString(R.string.notification_engine_updated_title),
                            text =
                                context.getString(
                                    R.string.notification_engine_updated_body,
                                    latestVersion.ifBlank { "latest" },
                                ),
                            isEngineUpdate = true,
                        )
                    }
                }
        }

    private fun fetchLatestReleaseAcrossRepos(): Release? {
        val stableOnly = UPDATE_CHANNEL.getInt() == STABLE
        val candidates = mutableListOf<Release>()
        var lastError: Throwable? = null
        var anySuccess = false

        for (repoName in RELEASE_REPOS) {
            val request =
                Request.Builder()
                    .url("https://api.github.com/repos/$OWNER/$repoName/releases")
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "BetterTube-Android")
                    .build()
            runCatching {
                    client.newCall(request).execute().use { response ->
                        if (response.code == 404) return@use
                        if (!response.isSuccessful) {
                            throw IllegalStateException("HTTP ${response.code}")
                        }
                        anySuccess = true
                        val bodyStr = response.body?.string().orEmpty()
                        val parsed = jsonFormat.decodeFromString<List<Release>>(bodyStr)
                        parsed
                            .filter { it.draft != true }
                            .filter {
                                if (stableOnly) {
                                    it.preRelease != true &&
                                        it.effectiveVersion() is Version.Stable
                                } else true
                            }
                            .maxByOrNull { it.effectiveVersion() }
                            ?.let { candidates += it }
                    }
                }
                .onFailure { lastError = it }
        }

        if (candidates.isEmpty() && !anySuccess && lastError != null) {
            throw lastError!!
        }
        return candidates.maxByOrNull { it.effectiveVersion() }
    }

    private fun getLatestRelease(): Release =
        fetchLatestReleaseAcrossRepos() ?: throw Exception("No releases found")

    sealed interface UpdateCheckResult {
        data object Idle : UpdateCheckResult
        data object Checking : UpdateCheckResult
        data class UpToDate(val currentVersion: String) : UpdateCheckResult
        data class UpdateAvailable(val release: Release) : UpdateCheckResult
        data class Error(val message: String) : UpdateCheckResult
    }

    suspend fun checkForAppUpdate(context: Context = App.context): UpdateCheckResult =
        withContext(Dispatchers.IO) {
            runCatching {
                val latestRelease = fetchLatestReleaseAcrossRepos()
                val currentVersion = context.getCurrentVersion()
                val latestVersion = latestRelease?.effectiveVersion()
                if (
                    latestRelease != null &&
                        latestVersion != null &&
                        latestVersion > EMPTY_VERSION &&
                        currentVersion < latestVersion
                ) {
                    val releaseLabel =
                        latestVersion.toVersionName().ifBlank {
                            latestRelease.name ?: latestRelease.tagName.orEmpty()
                        }
                    publishMandatoryUpdate(
                        release = latestRelease,
                        currentVersion = currentVersion.toVersionName(),
                        latestVersion = releaseLabel,
                    )
                    NotificationUtil.notifyToolUpdate(
                        title =
                            context.getString(
                                R.string.notification_tool_update_title,
                                releaseLabel,
                            ),
                        text = context.getString(R.string.notification_tool_update_body),
                        isEngineUpdate = false,
                    )
                    UpdateCheckResult.UpdateAvailable(latestRelease)
                } else {
                    if (mutableMandatoryUpdateState.value !is MandatoryUpdateUiState.Hidden) {
                        mutableMandatoryUpdateState.value = MandatoryUpdateUiState.Hidden
                    }
                    UpdateCheckResult.UpToDate(currentVersion.toVersionName())
                }
            }.getOrElse { th ->
                UpdateCheckResult.Error(th.message ?: "Unable to check for updates")
            }
        }

    private fun publishMandatoryUpdate(
        release: Release,
        currentVersion: String,
        latestVersion: String,
    ) {
        val currentState = mutableMandatoryUpdateState.value
        if (
            currentState is MandatoryUpdateUiState.Available &&
                currentState.latestVersion == latestVersion
        ) {
            return
        }
        val cachedApk =
            runCatching {
                    val file = context.getLatestApk()
                    if (file.exists() && isApkAtLeastVersion(context, file, release.effectiveVersion())) {
                        file
                    } else null
                }
                .getOrNull()

        mutableMandatoryUpdateState.value =
            MandatoryUpdateUiState.Available(
                release = release,
                currentVersion = currentVersion,
                latestVersion = latestVersion,
                readyApkFile = cachedApk,
                needsInstallPermission = cachedApk != null && !canInstallPackages(context),
            )
    }

    suspend fun checkMandatoryUpdateIfNeeded(
        appContext: Context = App.context,
        force: Boolean = false,
    ) {
        if (mutableMandatoryUpdateState.value is MandatoryUpdateUiState.Available) return
        if (!NetworkUtil.isOnline(appContext)) return
        val now = System.currentTimeMillis()
        if (!force && lastMandatoryCheckAt > 0L && now - lastMandatoryCheckAt < MANDATORY_CHECK_THROTTLE_MS) {
            return
        }
        lastMandatoryCheckAt = now
        checkForAppUpdate(appContext)
    }

    suspend fun maybeNotifyNewTools(appContext: Context = App.context) {
        checkMandatoryUpdateIfNeeded(appContext = appContext, force = true)
    }

    fun startMandatoryApkDownload(appContext: Context = App.context) {
        val current = mutableMandatoryUpdateState.value as? MandatoryUpdateUiState.Available ?: return
        if (current.isDownloading) return

        val readyFile = current.readyApkFile
        if (readyFile != null && readyFile.exists()) {
            triggerInstallOrRequestPermission(appContext, readyFile)
            return
        }

        otaDownloadJob?.cancel()
        otaDownloadJob =
            applicationScope.launch(Dispatchers.IO) {
                mutableMandatoryUpdateState.update { state ->
                    (state as? MandatoryUpdateUiState.Available)?.copy(
                        isDownloading = true,
                        progressPercent = 0,
                        downloadedBytes = 0L,
                        totalBytes = -1L,
                        errorMessage = null,
                        needsInstallPermission = false,
                    ) ?: state
                }

                downloadApk(appContext, current.release).collect { status ->
                    when (status) {
                        DownloadStatus.NotYet -> Unit
                        is DownloadStatus.Progress -> {
                            mutableMandatoryUpdateState.update { state ->
                                (state as? MandatoryUpdateUiState.Available)?.copy(
                                    isDownloading = true,
                                    progressPercent = status.percent,
                                    downloadedBytes = status.downloadedBytes,
                                    totalBytes = status.totalBytes,
                                    errorMessage = null,
                                ) ?: state
                            }
                        }

                        is DownloadStatus.Finished -> {
                            mutableMandatoryUpdateState.update { state ->
                                val available =
                                    state as? MandatoryUpdateUiState.Available
                                        ?: return@update state
                                available.copy(
                                    isDownloading = false,
                                    progressPercent = 100,
                                    readyApkFile = status.file,
                                    downloadsFileName =
                                        status.downloadsFileName ?: available.downloadsFileName,
                                    errorMessage = null,
                                )
                            }
                            withContext(Dispatchers.Main) {
                                triggerInstallOrRequestPermission(appContext, status.file)
                            }
                        }

                        is DownloadStatus.Error -> {
                            mutableMandatoryUpdateState.update { state ->
                                (state as? MandatoryUpdateUiState.Available)?.copy(
                                    isDownloading = false,
                                    errorMessage = status.message,
                                ) ?: state
                            }
                        }
                    }
                }
            }
    }

    fun onResumeCheckInstallPermission(appContext: Context = App.context) {
        val current = mutableMandatoryUpdateState.value as? MandatoryUpdateUiState.Available ?: return
        val file = current.readyApkFile ?: return
        if (current.needsInstallPermission && canInstallPackages(appContext) && file.exists()) {
            mutableMandatoryUpdateState.update { state ->
                (state as? MandatoryUpdateUiState.Available)?.copy(
                    needsInstallPermission = false,
                    errorMessage = null,
                ) ?: state
            }
            installLatestApk(appContext)
        }
    }

    fun triggerInstallOrRequestPermission(
        appContext: Context = App.context,
        apkFile: File? = null,
    ) {
        val file = apkFile ?: appContext.getLatestApk()
        if (!file.exists()) {
            startMandatoryApkDownload(appContext)
            return
        }
        if (!canInstallPackages(appContext)) {
            mutableMandatoryUpdateState.update { state ->
                (state as? MandatoryUpdateUiState.Available)?.copy(
                    isDownloading = false,
                    readyApkFile = file,
                    needsInstallPermission = true,
                    errorMessage = null,
                ) ?: state
            }
            openUnknownAppSourcesSettings(appContext)
        } else {
            mutableMandatoryUpdateState.update { state ->
                (state as? MandatoryUpdateUiState.Available)?.copy(
                    isDownloading = false,
                    progressPercent = 100,
                    readyApkFile = file,
                    needsInstallPermission = false,
                    errorMessage = null,
                ) ?: state
            }
            installLatestApk(appContext)
        }
    }

    fun canInstallPackages(appContext: Context = App.context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            appContext.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun openUnknownAppSourcesSettings(appContext: Context = App.context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val intent =
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${appContext.packageName}"),
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        runCatching { appContext.startActivity(intent) }
    }

    fun checkForUpdate(context: Context = App.context): Release? {
        val currentVersion = context.getCurrentVersion()
        val latestRelease = getLatestRelease()
        val latestVersion = latestRelease.effectiveVersion()
        return if (currentVersion < latestVersion) latestRelease else null
    }

    private fun Context.getCurrentVersion(): Version =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager
                .getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
                .versionName
                .toVersion()
        } else {
            @Suppress("DEPRECATION")
            packageManager.getPackageInfo(packageName, 0).versionName.toVersion()
        }

    private fun isApkAtLeastVersion(
        context: Context,
        apkFile: File,
        targetVersion: Version,
    ): Boolean {
        if (!apkFile.exists() || targetVersion <= EMPTY_VERSION) return false
        val archiveInfo =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    PackageManager.PackageInfoFlags.of(0),
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageArchiveInfo(apkFile.absolutePath, 0)
            }
        val apkVersion = archiveInfo?.versionName.toVersion()
        return apkVersion > EMPTY_VERSION && apkVersion >= targetVersion
    }

    private fun Context.getLatestApk(): File {
        val dir = getExternalFilesDir("apk")?.apply { mkdirs() } ?: File(filesDir, "apk").apply { mkdirs() }
        return File(dir, "latest.apk")
    }

    fun updateApkFileName(release: Release): String {
        val version = release.effectiveVersion().toVersionName().ifBlank {
            UpdateNotesFormatter.extractVersionLabel(release = release, fallback = "update")
        }
        val safeVersion = version.replace(Regex("[^A-Za-z0-9._-]"), "-")
        return "BetterTube-v$safeVersion.apk"
    }

    /**
     * Copies a finished update APK into the device's public Downloads folder so the user can
     * manually tap it from a file manager if they dismiss the package installer or the app is
     * killed before installation completes.
     *
     * Returns the file's display name inside Downloads, or null if the copy failed.
     */
    fun publishApkToDownloads(
        context: Context = App.context,
        apkFile: File,
        release: Release,
    ): String? {
        if (!apkFile.exists() || apkFile.length() <= 0L) return null
        val fileName = updateApkFileName(release)
        val mimeType = "application/vnd.android.package-archive"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val viaMediaStore =
                runCatching {
                        val resolver = context.contentResolver
                        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
                        val relativePath = Environment.DIRECTORY_DOWNLOADS
                        runCatching {
                            resolver.delete(
                                collection,
                                "${MediaStore.Downloads.DISPLAY_NAME} = ? AND " +
                                    "${MediaStore.Downloads.RELATIVE_PATH} LIKE ?",
                                arrayOf(fileName, "$relativePath%"),
                            )
                        }
                        val values =
                            ContentValues().apply {
                                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                                put(MediaStore.Downloads.RELATIVE_PATH, relativePath)
                                put(MediaStore.Downloads.IS_PENDING, 1)
                            }
                        val uri = resolver.insert(collection, values) ?: return@runCatching null
                        try {
                            val output = resolver.openOutputStream(uri)
                                ?: throw IllegalStateException("Unable to open Downloads output")
                            output.use { out ->
                                apkFile.inputStream().use { input -> input.copyTo(out) }
                            }
                            val completed =
                                ContentValues().apply {
                                    put(MediaStore.Downloads.IS_PENDING, 0)
                                }
                            resolver.update(uri, completed, null, null)
                            fileName
                        } catch (throwable: Throwable) {
                            runCatching { resolver.delete(uri, null, null) }
                            throw throwable
                        }
                    }
                    .getOrNull()
            if (!viaMediaStore.isNullOrBlank()) return viaMediaStore
        }

        return runCatching {
                @Suppress("DEPRECATION")
                val downloadsDir =
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                if (!downloadsDir.exists()) downloadsDir.mkdirs()
                val destination = File(downloadsDir, fileName)
                apkFile.copyTo(destination, overwrite = true)
                fileName
            }
            .getOrNull()
    }

    fun installLatestApk(context: Context = App.context) =
        context.run {
            kotlin
                .runCatching {
                    val contentUri =
                        FileProvider.getUriForFile(this, getFileProvider(), getLatestApk())
                    val intent =
                        Intent(Intent.ACTION_VIEW).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            setDataAndType(contentUri, "application/vnd.android.package-archive")
                        }
                    startActivity(intent)
                }
                .onFailure { throwable: Throwable ->
                    throwable.printStackTrace()
                    ToastUtil.makeToast(R.string.app_update_failed)
                }
        }

    suspend fun deleteOutdatedApk(context: Context = App.context) =
        context.runCatching {
            val apkFile = getLatestApk()
            if (apkFile.exists()) {
                val currentVer = context.getCurrentVersion()
                val archiveInfo =
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        context.packageManager.getPackageArchiveInfo(
                            apkFile.absolutePath,
                            PackageManager.PackageInfoFlags.of(0),
                        )
                    } else {
                        @Suppress("DEPRECATION")
                        context.packageManager.getPackageArchiveInfo(apkFile.absolutePath, 0)
                    }
                val apkVersion = archiveInfo?.versionName.toVersion()
                if (apkVersion <= currentVer) {
                    apkFile.delete()
                }
            }
        }

    private fun findBestApkAsset(release: Release): AssetsItem? {
        val apkAssets =
            release.assets.orEmpty().filter {
                !it.browserDownloadUrl.isNullOrBlank() &&
                    it.name?.endsWith(".apk", ignoreCase = true) == true
            }
        if (apkAssets.isEmpty()) return null

        for (abi in Build.SUPPORTED_ABIS) {
            val tokens =
                when (abi.lowercase()) {
                    "arm64-v8a" -> listOf("arm64-v8a", "armv8", "arm64")
                    "armeabi-v7a",
                    "armeabi" -> listOf("armeabi-v7a", "armv7")
                    "x86_64" -> listOf("x86_64")
                    "x86" -> listOf("x86")
                    else -> listOf(abi.lowercase())
                }
            val match =
                apkAssets.firstOrNull { asset ->
                    val name = asset.name.orEmpty().lowercase()
                    tokens.any { token -> name.contains(token) }
                }
            if (match != null) return match
        }

        return apkAssets.firstOrNull {
            it.name.orEmpty().contains("universal", ignoreCase = true)
        } ?: apkAssets.firstOrNull()
    }

    suspend fun downloadApk(
        context: Context = App.context,
        release: Release,
    ): Flow<DownloadStatus> =
        withContext(Dispatchers.IO) {
            val targetFile = context.getLatestApk()
            if (isApkAtLeastVersion(context, targetFile, release.effectiveVersion())) {
                val downloadsFileName = publishApkToDownloads(context, targetFile, release)
                return@withContext flow {
                    emit(DownloadStatus.Finished(targetFile, downloadsFileName))
                }
            }

            val asset = findBestApkAsset(release)
            val targetUrl = asset?.browserDownloadUrl
            if (targetUrl.isNullOrBlank()) {
                return@withContext flow {
                    emit(DownloadStatus.Error(context.getString(R.string.ota_no_apk_asset_error)))
                }
            }

            val request =
                Request.Builder()
                    .url(targetUrl)
                    .header("User-Agent", "BetterTube-Android")
                    .build()
            try {
                val response = client.newCall(request).execute()
                if (!response.isSuccessful) {
                    val code = response.code
                    response.close()
                    return@withContext flow {
                        emit(
                            DownloadStatus.Error(
                                context.getString(R.string.ota_download_http_error, code)
                            )
                        )
                    }
                }
                val responseBody = response.body
                if (responseBody == null) {
                    response.close()
                    return@withContext flow {
                        emit(DownloadStatus.Error(context.getString(R.string.ota_download_generic_error)))
                    }
                }
                val declaredSize = asset.size?.toLong() ?: -1L
                return@withContext responseBody.downloadFileWithProgress(
                    saveFile = targetFile,
                    fallbackTotalBytes = declaredSize,
                    context = context,
                    release = release,
                )
            } catch (e: Exception) {
                e.printStackTrace()
                return@withContext flow {
                    emit(
                        DownloadStatus.Error(
                            context.getString(R.string.ota_download_generic_error)
                        )
                    )
                }
            }
        }

    private fun ResponseBody.downloadFileWithProgress(
        saveFile: File,
        fallbackTotalBytes: Long = -1L,
        context: Context,
        release: Release,
    ): Flow<DownloadStatus> =
        flow {
                val totalBytes =
                    contentLength().takeIf { it > 0L }
                        ?: fallbackTotalBytes.takeIf { it > 0L }
                        ?: -1L
                emit(DownloadStatus.Progress(percent = 0, downloadedBytes = 0L, totalBytes = totalBytes))

                val tempFile = File(saveFile.parentFile, "${saveFile.name}.tmp")
                var success = false

                try {
                    byteStream().use { inputStream ->
                        tempFile.outputStream().use { outputStream ->
                            val data = ByteArray(16_384)
                            var progressBytes = 0L
                            var lastEmittedPercent = -1
                            var lastEmittedBytes = 0L

                            while (true) {
                                val bytes = inputStream.read(data)
                                if (bytes == -1) break
                                outputStream.write(data, 0, bytes)
                                progressBytes += bytes
                                val percent =
                                    if (totalBytes > 0) {
                                        ((progressBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                    } else {
                                        0
                                    }
                                if (
                                    percent != lastEmittedPercent ||
                                        progressBytes - lastEmittedBytes >= 131_072L
                                ) {
                                    lastEmittedPercent = percent
                                    lastEmittedBytes = progressBytes
                                    emit(
                                        DownloadStatus.Progress(
                                            percent = percent,
                                            downloadedBytes = progressBytes,
                                            totalBytes = totalBytes,
                                        )
                                    )
                                }
                            }
                            outputStream.flush()

                            val contentLen = contentLength()
                            when {
                                contentLen > 0 && progressBytes < contentLen ->
                                    throw IllegalStateException("Incomplete download")
                                contentLen > 0 && progressBytes > contentLen ->
                                    throw IllegalStateException("Unexpected download size")
                            }
                        }
                    }

                    if (saveFile.exists()) {
                        saveFile.delete()
                    }
                    if (!tempFile.renameTo(saveFile)) {
                        tempFile.copyTo(saveFile, overwrite = true)
                        tempFile.delete()
                    }
                    success = true
                    val downloadsFileName =
                        publishApkToDownloads(context, saveFile, release)
                    emit(DownloadStatus.Finished(saveFile, downloadsFileName))
                } catch (e: Exception) {
                    e.printStackTrace()
                    emit(
                        DownloadStatus.Error(
                            context.getString(R.string.ota_download_generic_error)
                        )
                    )
                } finally {
                    close()
                    if (!success && tempFile.exists()) {
                        tempFile.delete()
                    }
                }
            }
            .flowOn(Dispatchers.IO)

    @Serializable
    data class Release(
        @SerialName("html_url") val htmlUrl: String? = null,
        @SerialName("tag_name") val tagName: String? = null,
        @SerialName("target_commitish") val targetCommitish: String? = null,
        val name: String? = null,
        val draft: Boolean? = null,
        @SerialName("prerelease") val preRelease: Boolean? = null,
        @SerialName("created_at") val createdAt: String? = null,
        @SerialName("published_at") val publishedAt: String? = null,
        val assets: List<AssetsItem>? = null,
        val body: String? = null,
    ) {
        fun effectiveVersion(): Version {
            val fromName = name.toVersion()
            val fromTag = tagName.toVersion()
            return if (fromTag > fromName) fromTag else fromName
        }
    }

    @Serializable
    data class AssetsItem(
        val name: String? = null,
        @SerialName("content_type") val contentType: String? = null,
        val size: Int? = null,
        @SerialName("download_count") val downloadCount: Int? = null,
        @SerialName("created_at") val createdAt: String? = null,
        @SerialName("updated_at") val updatedAt: String? = null,
        @SerialName("browser_download_url") val browserDownloadUrl: String? = null,
    )

    sealed class DownloadStatus {
        object NotYet : DownloadStatus()

        data class Progress(
            val percent: Int,
            val downloadedBytes: Long = 0L,
            val totalBytes: Long = -1L,
        ) : DownloadStatus()

        data class Finished(
            val file: File,
            val downloadsFileName: String? = null,
        ) : DownloadStatus()

        data class Error(val message: String) : DownloadStatus()
    }

    private val pattern = Pattern.compile("""v?(\d+)\.(\d+)\.(\d+)(-(\w+)\.(\d+))?""")
    private val EMPTY_VERSION = Version.Stable()

    fun String?.toVersion(): Version =
        this?.run {
            val matcher = pattern.matcher(this)
            if (matcher.find()) {
                val major = matcher.group(1)?.toInt() ?: 0
                val minor = matcher.group(2)?.toInt() ?: 0
                val patch = matcher.group(3)?.toInt() ?: 0
                val buildNumber = matcher.group(6)?.toInt() ?: 0
                when (matcher.group(5)) {
                    "alpha" -> Version.Alpha(major, minor, patch, buildNumber)
                    "beta" -> Version.Beta(major, minor, patch, buildNumber)
                    "rc" -> Version.ReleaseCandidate(major, minor, patch, buildNumber)
                    else -> Version.Stable(major, minor, patch)
                }
            } else EMPTY_VERSION
        } ?: EMPTY_VERSION

    sealed class Version(val major: Int, val minor: Int, val patch: Int, val build: Int = 0) :
        Comparable<Version> {
        companion object {
            private const val BUILD = 10L
            private const val VARIANT = 100L
            private const val PATCH = 10_000L
            private const val MINOR = 1_000_000L
            private const val MAJOR = 100_000_000L

            private const val STABLE = VARIANT * 4
            private const val ALPHA = VARIANT * 1
            private const val BETA = VARIANT * 2
            private const val RELEASE_CANDIDATE = VARIANT * 3
        }

        abstract fun toVersionName(): String

        abstract fun toNumber(): Long

        class Alpha(
            versionMajor: Int = 0,
            versionMinor: Int = 0,
            versionPatch: Int = 0,
            versionBuild: Int = 0,
        ) : Version(versionMajor, versionMinor, versionPatch, versionBuild) {
            override fun toVersionName(): String = "${major}.${minor}.${patch}-alpha.$build"

            override fun toNumber(): Long =
                major * MAJOR + minor * MINOR + patch * PATCH + build * BUILD + ALPHA
        }

        class Beta(versionMajor: Int, versionMinor: Int, versionPatch: Int, versionBuild: Int) :
            Version(versionMajor, versionMinor, versionPatch, versionBuild) {
            override fun toVersionName(): String = "${major}.${minor}.${patch}-beta.$build"

            override fun toNumber(): Long =
                major * MAJOR + minor * MINOR + patch * PATCH + build * BUILD + BETA
        }

        class ReleaseCandidate(
            versionMajor: Int,
            versionMinor: Int,
            versionPatch: Int,
            versionBuild: Int,
        ) : Version(versionMajor, versionMinor, versionPatch, versionBuild) {
            override fun toVersionName(): String = "${major}.${minor}.${patch}-rc.$build"

            override fun toNumber(): Long =
                major * MAJOR + minor * MINOR + patch * PATCH + build * BUILD + RELEASE_CANDIDATE
        }

        class Stable(versionMajor: Int = 0, versionMinor: Int = 0, versionPatch: Int = 0) :
            Version(versionMajor, versionMinor, versionPatch) {
            override fun toVersionName(): String = "${major}.${minor}.${patch}"

            override fun toNumber(): Long =
                major * MAJOR + minor * MINOR + patch * PATCH + build * BUILD + STABLE
        }

        override operator fun compareTo(other: Version): Int =
            this.toNumber().compareTo(other.toNumber())
    }
}

enum class UpdateHighlightCategory {
    DOWNLOADS,
    PLATFORMS,
    AUDIO,
    IMPROVEMENTS,
}

data class UpdateHighlight(
    val category: UpdateHighlightCategory,
    val text: String,
)

data class UpdateTable(
    val headers: List<String>,
    val rows: List<List<String>>,
)

data class FormattedReleaseNotes(
    val highlights: List<UpdateHighlight>,
    val githubUrl: String?,
    val githubPillLabel: String?,
    val tables: List<UpdateTable> = emptyList(),
    val footerNotes: List<String> = emptyList(),
)

object UpdateNotesFormatter {
    private val githubUrlRegex =
        Regex("""https://github\.com/[^\s)\]>]+""", RegexOption.IGNORE_CASE)
    private val compareShortRefRegex =
        Regex("""/compare/[^\s.]+?\.\.\.([A-Za-z0-9._-]+)""", RegexOption.IGNORE_CASE)
    private val commitShaUrlRegex =
        Regex("""/commit/([0-9a-f]{7,40})""", RegexOption.IGNORE_CASE)
    private val markdownLinkRegex = Regex("""\[([^]]+)]\((https?://[^)]+)\)""")
    private val headingLineRegex = Regex("""^#{1,6}\s+.*$""")
    private val tableSeparatorRegex =
        Regex("""^\|?\s*:?-{2,}:?\s*(\|\s*:?-{2,}:?\s*)+\|?$""")
    private val fullChangelogLineRegex =
        Regex("""^\*{0,2}full\s+changelog\*{0,2}\s*:.*$""", RegexOption.IGNORE_CASE)
    private val metadataNoiseLineRegex =
        Regex(
            """^(?:what'?s\s+changed|new\s+contributors|release\s+notes|changes|changelog|commits|signed-off-by|co-authored-by)\s*:?.*$""",
            RegexOption.IGNORE_CASE,
        )
    private val footerVerificationLineRegex =
        Regex(
            """^(?:all\s+apks\s+are\b|all\s+builds\s+are\b|checksums?\b|sha-?256\b|signed,\s*zipaligned\b).*$""",
            RegexOption.IGNORE_CASE,
        )
    private val leadingBulletRegex = Regex("""^\s*(?:[*+\-•]|\d+[.)])\s+""")
    private val leadingHashRegex = Regex("""^(?:\[?[0-9a-f]{7,40}]?\s*[:\-–—]?\s+)+""", RegexOption.IGNORE_CASE)
    private val conventionalPrefixRegex =
        Regex(
            """^(?:feat|fix|perf|refactor|chore|ci|build|docs|style|test)(?:\([^)]+\))?!?:\s*""",
            RegexOption.IGNORE_CASE,
        )
    private val byAuthorInUrlRegex =
        Regex("""\s+by\s+@[A-Za-z0-9_-]+(?:\[bot])?(?:\s+in\s+https?://\S+)?\s*$""", RegexOption.IGNORE_CASE)
    private val trailingPrOrHashRegex =
        Regex("""\s*(?:\(\s*[0-9a-f]{7,40}\s*\)|\(\s*#\d+\s*\)|\[\s*[0-9a-f]{7,40}\s*]|\bin\s+#\d+)\s*$""", RegexOption.IGNORE_CASE)
    private val trailingMadeFirstRegex =
        Regex("""\s+made\s+their\s+first\s+contribution.*$""", RegexOption.IGNORE_CASE)
    private val bareUrlRegex = Regex("""https?://\S+""")
    private val multiSpaceRegex = Regex("""\s{2,}""")

    fun format(
        release: UpdateUtil.Release,
        fallbackHighlight: String,
    ): FormattedReleaseNotes {
        val rawBody = release.body.orEmpty().replace("\r\n", "\n").trim()
        val extractedUrls = githubUrlRegex.findAll(rawBody).map { it.value.trimEnd('.', ',', ';') }.toList()
        val releaseHtmlUrl = release.htmlUrl?.trim()?.takeIf { it.isNotBlank() }
        val resolvedGithubUrl =
            releaseHtmlUrl
                ?: extractedUrls.firstOrNull { !it.contains("/commit/") }
                ?: extractedUrls.firstOrNull()
                ?: UpdateUtil.PROJECT_RELEASES_URL

        val shaMatch =
            extractedUrls.firstNotNullOfOrNull { u -> commitShaUrlRegex.find(u)?.groupValues?.getOrNull(1) }
                ?: release.targetCommitish?.trim()?.takeIf {
                    it.matches(Regex("[0-9a-f]{7,40}", RegexOption.IGNORE_CASE))
                }
        val tagOrName =
            release.tagName?.trim()?.takeIf { it.isNotBlank() }
                ?: release.name?.trim()?.takeIf { it.isNotBlank() }
                ?: extractedUrls.firstNotNullOfOrNull { u -> compareShortRefRegex.find(u)?.groupValues?.getOrNull(1) }

        val pillLabel =
            when {
                !tagOrName.isNullOrBlank() && !shaMatch.isNullOrBlank() ->
                    "$tagOrName · ${shaMatch.take(7)}"
                !tagOrName.isNullOrBlank() -> tagOrName
                !shaMatch.isNullOrBlank() -> "Commit ${shaMatch.take(7)}"
                else -> "GitHub Release"
            }

        val highlights = mutableListOf<UpdateHighlight>()
        val tables = mutableListOf<UpdateTable>()
        val footerNotes = mutableListOf<String>()
        val seenNormalized = HashSet<String>()
        val pendingTableLines = mutableListOf<String>()

        fun flushPendingTable() {
            if (pendingTableLines.isEmpty()) return
            parseMarkdownTable(pendingTableLines)?.let { parsed -> tables += parsed }
            pendingTableLines.clear()
        }

        rawBody.lineSequence().forEach { rawLine ->
            val trimmed = rawLine.trim()
            if (isMarkdownTableLine(trimmed)) {
                pendingTableLines += trimmed
                return@forEach
            }
            if (trimmed.isNotBlank()) {
                flushPendingTable()
            } else {
                // Allow blank lines between header/separator/rows only if a table hasn't started data yet;
                // otherwise close the table cleanly.
                if (pendingTableLines.size >= 2) {
                    flushPendingTable()
                }
                return@forEach
            }

            val cleaned = cleanCommitOrMarkdownLine(trimmed) ?: return@forEach
            if (footerVerificationLineRegex.matches(cleaned)) {
                if (seenNormalized.add("footer:${cleaned.lowercase()}")) {
                    footerNotes += cleaned
                }
                return@forEach
            }

            val key = cleaned.lowercase()
            if (seenNormalized.add(key) && highlights.size < 6) {
                highlights += UpdateHighlight(category = classifyHighlight(cleaned), text = cleaned)
            }
        }
        flushPendingTable()

        if (tables.isEmpty() && footerNotes.isNotEmpty()) {
            footerNotes.forEach { note ->
                if (highlights.size < 6) {
                    highlights += UpdateHighlight(category = UpdateHighlightCategory.IMPROVEMENTS, text = note)
                }
            }
            footerNotes.clear()
        }

        if (highlights.isEmpty() && tables.isEmpty() && fallbackHighlight.isNotBlank()) {
            highlights +=
                UpdateHighlight(
                    category = UpdateHighlightCategory.IMPROVEMENTS,
                    text = fallbackHighlight.trim(),
                )
        }

        return FormattedReleaseNotes(
            highlights = highlights,
            githubUrl = resolvedGithubUrl,
            githubPillLabel = pillLabel,
            tables = tables,
            footerNotes = footerNotes,
        )
    }

    private fun isMarkdownTableLine(trimmedLine: String): Boolean {
        if (trimmedLine.isBlank()) return false
        if (tableSeparatorRegex.matches(trimmedLine)) return true
        val pipeCount = trimmedLine.count { it == '|' }
        return pipeCount >= 2 && (trimmedLine.startsWith('|') || trimmedLine.endsWith('|'))
    }

    private fun parseMarkdownTable(lines: List<String>): UpdateTable? {
        val parsedRows =
            lines
                .filterNot { tableSeparatorRegex.matches(it) }
                .mapNotNull { line ->
                    val cells =
                        line.trim()
                            .removePrefix("|")
                            .removeSuffix("|")
                            .split("|")
                            .map(::cleanTableCell)
                    cells.takeIf { row -> row.size >= 2 && row.any { it.isNotBlank() } }
                }
        if (parsedRows.size < 2) return null
        val headers = parsedRows.first()
        val dataRows = parsedRows.drop(1).map { row ->
            if (row.size < headers.size) {
                row + List(headers.size - row.size) { "" }
            } else {
                row.take(headers.size)
            }
        }
        return UpdateTable(headers = headers, rows = dataRows)
    }

    private fun cleanTableCell(rawCell: String): String {
        var cell = rawCell.trim()
        cell = markdownLinkRegex.replace(cell) { match -> match.groupValues[1].trim() }
        cell = cell.replace("**", "").replace("__", "").replace("`", "")
        return multiSpaceRegex.replace(cell, " ").trim()
    }

    fun extractVersionLabel(
        release: UpdateUtil.Release,
        fallback: String,
    ): String {
        val candidate =
            release.name?.trim()?.takeIf { it.isNotBlank() }
                ?: release.tagName?.trim()?.takeIf { it.isNotBlank() }
        val semverMatch =
            candidate?.let {
                Regex("""v?(\d+\.\d+\.\d+(?:-[A-Za-z0-9.]+)?)""").find(it)?.groupValues?.getOrNull(1)
            }
        return semverMatch?.takeIf { it.isNotBlank() }
            ?: candidate?.removePrefix("v")?.removePrefix("V")?.takeIf { it.isNotBlank() }
            ?: fallback
    }

    internal fun cleanCommitOrMarkdownLine(rawLine: String): String? {
        var line = rawLine.trim()
        if (line.isBlank()) return null
        if (headingLineRegex.matches(line)) return null
        if (tableSeparatorRegex.matches(line) || isMarkdownTableLine(line)) return null
        if (fullChangelogLineRegex.matches(line)) return null
        if (metadataNoiseLineRegex.matches(line)) return null
        if (line.startsWith("<!--") || line.startsWith("---")) return null

        // Strip bullet markers first, then markdown links & formatting
        line = leadingBulletRegex.replace(line, "").trim()
        if (fullChangelogLineRegex.matches(line) || metadataNoiseLineRegex.matches(line)) return null

        line = markdownLinkRegex.replace(line) { match ->
            val label = match.groupValues[1].trim()
            val url = match.groupValues[2].trim()
            val looksLikeHashOrUrl =
                label.matches(Regex("[0-9a-f]{7,40}", RegexOption.IGNORE_CASE)) ||
                    label.startsWith("http", ignoreCase = true) ||
                    url.contains("/commit/")
            if (looksLikeHashOrUrl) "" else label
        }

        // Remove trailing PR/author/commit clutter cleanly (run twice in case stacked)
        repeat(2) {
            line = byAuthorInUrlRegex.replace(line, "")
            line = trailingPrOrHashRegex.replace(line, "")
            line = trailingMadeFirstRegex.replace(line, "")
        }

        line = bareUrlRegex.replace(line, "")
        line = leadingHashRegex.replace(line.trim(), "")
        line = conventionalPrefixRegex.replace(line.trim(), "")
        line = line.replace("**", "").replace("__", "").replace("`", "")
        line = multiSpaceRegex.replace(line, " ").trim().trim('-', ':', '•', ' ')

        if (line.length < 4) return null
        if (line.matches(Regex("[0-9a-f]{7,40}", RegexOption.IGNORE_CASE))) return null

        return line.replaceFirstChar { ch ->
            if (ch.isLowerCase()) ch.titlecase() else ch.toString()
        }
    }

    private fun classifyHighlight(text: String): UpdateHighlightCategory {
        val lower = text.lowercase()
        return when {
            lower.contains("audio") ||
                lower.contains("music") ||
                lower.contains("track") ||
                lower.contains("song") ||
                lower.contains("sound") ||
                lower.contains("region") -> UpdateHighlightCategory.AUDIO

            lower.contains("support") ||
                lower.contains("platform") ||
                lower.contains("youtube") ||
                lower.contains("tiktok") ||
                lower.contains("instagram") ||
                lower.contains("twitch") ||
                lower.contains("vimeo") ||
                lower.contains("browser") ||
                lower.contains("region") -> UpdateHighlightCategory.PLATFORMS

            lower.contains("download") ||
                lower.contains("playlist") ||
                lower.contains("album") ||
                lower.contains("batch") ||
                lower.contains("1080") ||
                lower.contains("4k") ||
                lower.contains("quality") ||
                lower.contains("order") ||
                lower.contains("hls") -> UpdateHighlightCategory.DOWNLOADS

            else -> UpdateHighlightCategory.IMPROVEMENTS
        }
    }
}
