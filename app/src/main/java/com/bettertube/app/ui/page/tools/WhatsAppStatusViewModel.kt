package com.bettertube.app.ui.page.tools

import android.app.Application
import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Environment
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bettertube.app.R
import com.bettertube.app.database.objects.DownloadedVideoInfo
import com.bettertube.app.util.DatabaseUtil
import com.bettertube.app.util.FileUtil
import com.bettertube.app.util.PreferenceUtil
import com.bettertube.app.util.toDurationText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

data class WhatsAppStatusItem(
    val uri: Uri,
    val name: String,
    val isVideo: Boolean,
    val durationSeconds: Int = 0,
    val durationText: String = "",
    val sizeBytes: Long = 0L,
    val lastModified: Long = 0L,
    val isDownloaded: Boolean = false,
)

sealed interface WhatsAppStatusUiState {
    data object Loading : WhatsAppStatusUiState
    data class Content(
        val items: List<WhatsAppStatusItem>,
        val hasPersistedPermission: Boolean,
        val needsFolderPermission: Boolean,
    ) : WhatsAppStatusUiState
}

sealed interface WhatsAppStatusEvent {
    data class ToastMessage(val message: String) : WhatsAppStatusEvent
}

class WhatsAppStatusViewModel(
    application: Application,
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow<WhatsAppStatusUiState>(WhatsAppStatusUiState.Loading)
    val uiState: StateFlow<WhatsAppStatusUiState> = _uiState.asStateFlow()

    private val _events = Channel<WhatsAppStatusEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    init {
        loadStatuses()
    }

    fun loadStatuses() {
        viewModelScope.launch {
            _uiState.value = WhatsAppStatusUiState.Loading
            val app = getApplication<Application>()
            val items = withContext(Dispatchers.IO) {
                scanStatuses(app)
            }
            val treeUri = PreferenceUtil.AppSettingsStateFlow.value.whatsappStatusTreeUri
            val hasPersisted = treeUri.isNotBlank()
            val needsPermission = items.isEmpty() && !hasPersisted

            _uiState.value = WhatsAppStatusUiState.Content(
                items = items,
                hasPersistedPermission = hasPersisted,
                needsFolderPermission = needsPermission,
            )
        }
    }

    fun onFolderPermissionGranted(treeUri: Uri) {
        val app = getApplication<Application>()
        runCatching {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
            app.contentResolver.takePersistableUriPermission(treeUri, flags)
        }
        viewModelScope.launch {
            PreferenceUtil.modifyWhatsappStatusTreeUri(treeUri.toString())
            loadStatuses()
        }
    }

    fun downloadStatus(item: WhatsAppStatusItem) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val success = withContext(Dispatchers.IO) {
                saveStatusToDisk(app, item)
            }
            if (success) {
                val current = _uiState.value
                if (current is WhatsAppStatusUiState.Content) {
                    val updatedList = current.items.map {
                        if (it.uri == item.uri) it.copy(isDownloaded = true) else it
                    }
                    _uiState.value = current.copy(items = updatedList)
                }
                _events.send(
                    WhatsAppStatusEvent.ToastMessage(
                        app.getString(R.string.whatsapp_status_saved)
                    )
                )
            } else {
                _events.send(
                    WhatsAppStatusEvent.ToastMessage(
                        app.getString(R.string.whatsapp_status_save_failed)
                    )
                )
            }
        }
    }

    fun downloadAll() {
        viewModelScope.launch {
            val current = _uiState.value
            if (current !is WhatsAppStatusUiState.Content) return@launch
            val toDownload = current.items.filter { !it.isDownloaded }
            if (toDownload.isEmpty()) {
                val app = getApplication<Application>()
                _events.send(
                    WhatsAppStatusEvent.ToastMessage(
                        app.getString(R.string.whatsapp_status_all_already_saved)
                    )
                )
                return@launch
            }

            val app = getApplication<Application>()
            var savedCount = 0
            withContext(Dispatchers.IO) {
                toDownload.forEach { item ->
                    if (saveStatusToDisk(app, item)) {
                        savedCount++
                    }
                }
            }
            val updatedList = current.items.map { it.copy(isDownloaded = true) }
            _uiState.value = current.copy(items = updatedList)
            _events.send(
                WhatsAppStatusEvent.ToastMessage(
                    app.getString(R.string.whatsapp_status_saved_all, savedCount)
                )
            )
        }
    }

    private fun scanStatuses(context: Context): List<WhatsAppStatusItem> {
        val result = mutableListOf<WhatsAppStatusItem>()
        val directDirs = listOf(
            File(Environment.getExternalStorageDirectory(), "Android/media/com.whatsapp/WhatsApp/Media/.Statuses"),
            File(Environment.getExternalStorageDirectory(), "WhatsApp/Media/.Statuses"),
            File(Environment.getExternalStorageDirectory(), "Android/media/com.whatsapp.w4b/WhatsApp Business/Media/.Statuses"),
        )

        for (dir in directDirs) {
            if (dir.exists() && dir.isDirectory) {
                val files = dir.listFiles() ?: continue
                for (file in files) {
                    if (isValidStatusFile(file.name)) {
                        val isVid = isVideoExtension(file.extension)
                        val durationSec = if (isVid) getVideoDurationSeconds(context, Uri.fromFile(file)) else 0
                        val destCheck = File(FileUtil.getExternalDownloadDirectory(), file.name)
                        result.add(
                            WhatsAppStatusItem(
                                uri = Uri.fromFile(file),
                                name = file.name,
                                isVideo = isVid,
                                durationSeconds = durationSec,
                                durationText = if (durationSec > 0) durationSec.toDurationText() else "",
                                sizeBytes = file.length(),
                                lastModified = file.lastModified(),
                                isDownloaded = destCheck.exists(),
                            )
                        )
                    }
                }
            }
        }

        if (result.isNotEmpty()) {
            return result.sortedByDescending { it.lastModified }
        }

        val treeUriStr = PreferenceUtil.AppSettingsStateFlow.value.whatsappStatusTreeUri
        if (treeUriStr.isNotBlank()) {
            val treeUri = Uri.parse(treeUriStr)
            val doc = runCatching { DocumentFile.fromTreeUri(context, treeUri) }.getOrNull()
            if (doc != null && doc.exists() && doc.canRead()) {
                val files = doc.listFiles()
                for (file in files) {
                    val name = file.name ?: continue
                    if (isValidStatusFile(name)) {
                        val isVid = file.type?.startsWith("video/") == true || isVideoExtension(name.substringAfterLast('.'))
                        val durationSec = if (isVid) getVideoDurationSeconds(context, file.uri) else 0
                        val destCheck = File(FileUtil.getExternalDownloadDirectory(), name)
                        result.add(
                            WhatsAppStatusItem(
                                uri = file.uri,
                                name = name,
                                isVideo = isVid,
                                durationSeconds = durationSec,
                                durationText = if (durationSec > 0) durationSec.toDurationText() else "",
                                sizeBytes = file.length(),
                                lastModified = file.lastModified(),
                                isDownloaded = destCheck.exists(),
                            )
                        )
                    }
                }
            }
        }

        return result.sortedByDescending { it.lastModified }
    }

    private fun isValidStatusFile(name: String): Boolean {
        if (name.startsWith(".nomedia") || name.startsWith(".")) return false
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext in listOf("jpg", "jpeg", "png", "webp", "mp4", "3gp")
    }

    private fun isVideoExtension(ext: String): Boolean =
        ext.lowercase() in listOf("mp4", "3gp", "mkv", "webm")

    private fun getVideoDurationSeconds(context: Context, uri: Uri): Int {
        val retriever = MediaMetadataRetriever()
        return try {
            if (uri.scheme == "file") {
                retriever.setDataSource(uri.path)
            } else {
                retriever.setDataSource(context, uri)
            }
            val time = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            val durationMs = time?.toLongOrNull() ?: 0L
            (durationMs / 1000L).toInt()
        } catch (_: Exception) {
            0
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun saveStatusToDisk(context: Context, item: WhatsAppStatusItem): Boolean {
        return try {
            val destDir = FileUtil.getExternalDownloadDirectory()
            if (!destDir.exists()) destDir.mkdirs()
            val destFile = File(destDir, item.name)

            val inputStream = context.contentResolver.openInputStream(item.uri) ?: return false
            inputStream.use { input ->
                FileOutputStream(destFile).use { out ->
                    input.copyTo(out)
                }
            }

            DatabaseUtil.insertInfo(
                DownloadedVideoInfo(
                    id = 0,
                    videoTitle = item.name.substringBeforeLast('.'),
                    videoAuthor = "WhatsApp Status",
                    videoUrl = item.uri.toString(),
                    thumbnailUrl = item.uri.toString(),
                    videoPath = destFile.absolutePath,
                    extractor = "whatsapp_status",
                    durationSeconds = item.durationSeconds,
                    fileSizeBytes = destFile.length(),
                    qualityTag = if (item.isVideo) "VIDEO" else "IMAGE",
                )
            )
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }
}
