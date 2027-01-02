package com.bettertube.app.ui.page.settings

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bettertube.app.App
import com.bettertube.app.R
import com.bettertube.app.util.DatabaseUtil
import com.bettertube.app.util.FileUtil.getFileProvider
import com.bettertube.app.util.PreferenceUtil.getString
import com.bettertube.app.util.UpdateUtil
import com.bettertube.app.util.YT_DLP_VERSION
import com.bettertube.app.util.telemetry.BetterTubeTelemetry
import com.yausername.youtubedl_android.YoutubeDL
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

sealed interface SettingsUiEvent {
    data class ToastMessage(val message: String) : SettingsUiEvent

    data class ShareApkReady(val uri: Uri) : SettingsUiEvent
}

class SettingsViewModel(private val appContext: Context) : ViewModel() {

    private val _updateCheckResult =
        MutableStateFlow<UpdateUtil.UpdateCheckResult>(UpdateUtil.UpdateCheckResult.Idle)
    val updateCheckResult: StateFlow<UpdateUtil.UpdateCheckResult> =
        _updateCheckResult.asStateFlow()

    val ytDlpVersion: StateFlow<String> = UpdateUtil.ytDlpVersionFlow

    private val _isUpdatingYtDlp = MutableStateFlow(false)
    val isUpdatingYtDlp: StateFlow<Boolean> = _isUpdatingYtDlp.asStateFlow()

    private val _ytDlpUpdateStatus = MutableStateFlow<Pair<Boolean, String>?>(null)
    val ytDlpUpdateStatus: StateFlow<Pair<Boolean, String>?> = _ytDlpUpdateStatus.asStateFlow()

    val trashedCount: StateFlow<Int> =
        DatabaseUtil.getTrashedItemsFlow()
            .map { it.size }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val vaultedCount: StateFlow<Int> =
        DatabaseUtil.getVaultItemsFlow()
            .map { it.size }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    private val _events = MutableSharedFlow<SettingsUiEvent>(extraBufferCapacity = 8)
    val events = _events.asSharedFlow()

    init {
        refreshYtDlpVersion()
    }

    fun refreshYtDlpVersion() {
        viewModelScope.launch(Dispatchers.IO) {
            withTimeoutOrNull(8_000L) { App.awaitYtDlpReady() }
            val version =
                runCatching { YoutubeDL.getInstance().version(appContext) }.getOrNull()
                    ?: YT_DLP_VERSION.getString()
            if (!version.isNullOrBlank()) {
                UpdateUtil.syncStoredYtDlpVersion(version)
            }
        }
    }

    fun checkForUpdates() {
        if (_updateCheckResult.value is UpdateUtil.UpdateCheckResult.Checking) return
        BetterTubeTelemetry.trackFeatureUsed("check_app_update", surface = "settings_about")
        viewModelScope.launch(Dispatchers.IO) {
            _updateCheckResult.value = UpdateUtil.UpdateCheckResult.Checking
            _updateCheckResult.value = UpdateUtil.checkForAppUpdate(appContext)
        }
    }

    fun updateYtDlp() {
        if (_isUpdatingYtDlp.value) return
        BetterTubeTelemetry.trackFeatureUsed("yt_dlp_update", surface = "settings_about")
        _isUpdatingYtDlp.value = true
        _ytDlpUpdateStatus.value = true to appContext.getString(R.string.about_ytdlp_updating_live)
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                    withTimeoutOrNull(8_000L) { App.awaitYtDlpReady() }
                    runCatching { YoutubeDL.init(appContext) }
                    UpdateUtil.updateYtDlp()
                }
                .onSuccess { status ->
                    val latest =
                        runCatching { YoutubeDL.getInstance().version(appContext) }.getOrNull()
                            ?: YT_DLP_VERSION.getString()
                    if (!latest.isNullOrBlank()) {
                        UpdateUtil.syncStoredYtDlpVersion(latest)
                    }
                    val (ok, msgRes) =
                        when (status) {
                            YoutubeDL.UpdateStatus.DONE ->
                                true to R.string.about_ytdlp_updated
                            YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE ->
                                true to R.string.about_ytdlp_already_up_to_date
                            else -> false to R.string.about_ytdlp_update_failed
                        }
                    val message = appContext.getString(msgRes)
                    _ytDlpUpdateStatus.value = ok to message
                    _events.tryEmit(SettingsUiEvent.ToastMessage(message))
                }
                .onFailure {
                    val message = appContext.getString(R.string.about_ytdlp_update_failed)
                    _ytDlpUpdateStatus.value = false to message
                    _events.tryEmit(SettingsUiEvent.ToastMessage(message))
                }
            _isUpdatingYtDlp.value = false
        }
    }

    fun prepareApkForShare() {
        BetterTubeTelemetry.trackFeatureUsed("share_apk", surface = "settings")
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                    val appInfo = appContext.applicationInfo
                    val sourcePath = appInfo.publicSourceDir ?: appInfo.sourceDir
                    val sourceFile = File(sourcePath)
                    require(sourceFile.exists()) { "APK not accessible" }

                    val versionName =
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            appContext.packageManager
                                .getPackageInfo(
                                    appContext.packageName,
                                    PackageManager.PackageInfoFlags.of(0),
                                )
                                .versionName
                        } else {
                            @Suppress("DEPRECATION")
                            appContext.packageManager
                                .getPackageInfo(appContext.packageName, 0)
                                .versionName
                        } ?: com.bettertube.app.BuildConfig.VERSION_NAME

                    val shareDir = File(appContext.cacheDir, "share").apply { mkdirs() }
                    val targetFile = File(shareDir, "BetterTube-$versionName.apk")
                    sourceFile.inputStream().use { input ->
                        targetFile.outputStream().use { output -> input.copyTo(output) }
                    }
                    FileProvider.getUriForFile(
                        appContext,
                        appContext.getFileProvider(),
                        targetFile,
                    )
                }
                .onSuccess { uri -> _events.tryEmit(SettingsUiEvent.ShareApkReady(uri)) }
                .onFailure {
                    _events.tryEmit(
                        SettingsUiEvent.ToastMessage(
                            appContext.getString(R.string.share_apk_failed)
                        )
                    )
                }
        }
    }

    fun openNotificationSystemSettings() {
        val intent =
            Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, appContext.packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        runCatching { appContext.startActivity(intent) }
    }
}
