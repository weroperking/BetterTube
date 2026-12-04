package com.bettertube.app.util

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.FileProvider
import com.bettertube.app.App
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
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
    private const val TAG = "UpdateUtil"
    const val PROJECT_REPO_URL = "https://github.com/$OWNER/$REPO"
    const val PROJECT_RELEASES_URL = "$PROJECT_REPO_URL/releases"
    const val PROJECT_ISSUES_URL = "$PROJECT_REPO_URL/issues/new"
    const val FEEDBACK_EMAIL = "support@bettertube.app"

    private val client = OkHttpClient()

    private val requestForReleases =
        Request.Builder().url("https://api.github.com/repos/${OWNER}/${REPO}/releases").build()

    private val jsonFormat = Json { ignoreUnknownKeys = true }

    private const val YT_DLP_AUTO_UPDATE_INTERVAL_MS = 86_400_000L

    private val mutableYtDlpVersionFlow = MutableStateFlow(YT_DLP_VERSION.getString())
    val ytDlpVersionFlow: StateFlow<String> = mutableYtDlpVersionFlow.asStateFlow()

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

    private fun getLatestRelease(): Release =
        client.newCall(requestForReleases).execute().body.use { body ->
            val releaseList = jsonFormat.decodeFromString<List<Release>>(body?.string().orEmpty())
            val stable = UPDATE_CHANNEL.getInt() == STABLE
            releaseList
                .filter { if (stable) it.name.toVersion() is Version.Stable else true }
                .maxByOrNull { it.name.toVersion() } ?: throw Exception("null response")
        }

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
                client.newCall(requestForReleases).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IllegalStateException("HTTP ${response.code}")
                    }
                    val bodyStr = response.body?.string().orEmpty()
                    val releaseList = jsonFormat.decodeFromString<List<Release>>(bodyStr)
                    val stable = UPDATE_CHANNEL.getInt() == STABLE
                    val latestRelease =
                        releaseList
                            .filter { if (stable) it.name.toVersion() is Version.Stable else true }
                            .maxByOrNull { it.name.toVersion() }
                    val currentVersion = context.getCurrentVersion()
                    if (latestRelease != null && currentVersion < latestRelease.name.toVersion()) {
                        val releaseLabel = latestRelease.name ?: latestRelease.tagName.orEmpty()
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
                        UpdateCheckResult.UpToDate(currentVersion.toVersionName())
                    }
                }
            }.getOrElse { th ->
                UpdateCheckResult.Error(th.message ?: "Unable to check for updates")
            }
        }

    suspend fun maybeNotifyNewTools(appContext: Context = App.context) {
        if (!NOTIFICATION_TOOLS.getBoolean(true)) return
        if (!NetworkUtil.isOnline(appContext)) return
        runCatching { checkForAppUpdate(appContext) }
    }

    fun checkForUpdate(context: Context = App.context): Release? {
        val currentVersion = context.getCurrentVersion()
        val latestRelease = getLatestRelease()
        val latestVersion = latestRelease.name.toVersion()
        return if (currentVersion < latestVersion) latestRelease else null
    }

    private fun Context.getCurrentVersion(): Version =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager
                .getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
                .versionName
                .toVersion()
        } else {
            packageManager.getPackageInfo(packageName, 0).versionName.toVersion()
        }

    private fun Context.getLatestApk() = File(getExternalFilesDir("apk"), "latest.apk")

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
                val apkVersion =
                    context.packageManager
                        .getPackageArchiveInfo(apkFile.absolutePath, 0)
                        ?.versionName
                        .toVersion()
                if (apkVersion <= context.getCurrentVersion()) {
                    apkFile.delete()
                }
            }
        }

    suspend fun downloadApk(
        context: Context = App.context,
        release: Release,
    ): Flow<DownloadStatus> =
        withContext(Dispatchers.IO) {
            val apkVersion =
                context.packageManager
                    .getPackageArchiveInfo(context.getLatestApk().absolutePath, 0)
                    ?.versionName
                    .toVersion()

            Log.d(TAG, apkVersion.toString())

            if (apkVersion >= release.name.toVersion()) {
                return@withContext flow<DownloadStatus> {
                    emit(DownloadStatus.Finished(context.getLatestApk()))
                }
            }

            val abiList = Build.SUPPORTED_ABIS
            val preferredArch = abiList.firstOrNull() ?: return@withContext emptyFlow()

            val targetUrl =
                release.assets
                    ?.find { it.name?.contains(preferredArch) ?: false }
                    ?.browserDownloadUrl ?: return@withContext emptyFlow()
            val request = Request.Builder().url(targetUrl).build()
            try {
                val response = client.newCall(request).execute()
                val responseBody = response.body ?: return@withContext emptyFlow()
                return@withContext responseBody.downloadFileWithProgress(context.getLatestApk())
            } catch (e: Exception) {
                e.printStackTrace()
            }
            emptyFlow()
        }

    private fun ResponseBody.downloadFileWithProgress(saveFile: File): Flow<DownloadStatus> =
        flow {
                emit(DownloadStatus.Progress(0))

                var deleteFile = true

                try {
                    byteStream().use { inputStream ->
                        saveFile.outputStream().use { outputStream ->
                            val totalBytes = contentLength()
                            val data = ByteArray(8_192)
                            var progressBytes = 0L

                            while (true) {
                                val bytes = inputStream.read(data)
                                if (bytes == -1) break
                                outputStream.write(data, 0, bytes)
                                progressBytes += bytes
                                emit(
                                    DownloadStatus.Progress(
                                        percent =
                                            if (totalBytes > 0) ((progressBytes * 100) / totalBytes).toInt()
                                            else 0
                                    )
                                )
                            }

                            when {
                                totalBytes > 0 && progressBytes < totalBytes ->
                                    throw Exception("missing bytes")
                                totalBytes > 0 && progressBytes > totalBytes ->
                                    throw Exception("too many bytes")
                                else -> deleteFile = false
                            }
                        }
                    }

                    emit(DownloadStatus.Finished(saveFile))
                } finally {
                    if (deleteFile) {
                        saveFile.delete()
                    }
                }
            }
            .flowOn(Dispatchers.IO)
            .distinctUntilChanged()

    @Serializable
    data class Release(
        @SerialName("html_url") val htmlUrl: String? = null,
        @SerialName("tag_name") val tagName: String? = null,
        val name: String? = null,
        val draft: Boolean? = null,
        @SerialName("prerelease") val preRelease: Boolean? = null,
        @SerialName("created_at") val createdAt: String? = null,
        @SerialName("published_at") val publishedAt: String? = null,
        val assets: List<AssetsItem>? = null,
        val body: String? = null,
    )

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

        data class Progress(val percent: Int) : DownloadStatus()

        data class Finished(val file: File) : DownloadStatus()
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
