package com.bettertube.app.util

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.util.Log
import android.webkit.MimeTypeMap
import androidx.annotation.CheckResult
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import com.bettertube.app.App.Companion.context
import com.bettertube.app.R
import java.io.File
import okhttp3.internal.closeQuietly

const val AUDIO_REGEX = "(mp3|aac|opus|m4a)$"
const val THUMBNAIL_REGEX = "\\.(jpg|png)$"
const val SUBTITLE_REGEX = "\\.(lrc|vtt|srt|ass|json3|srv.|ttml)$"
private const val PRIVATE_DIRECTORY_SUFFIX = ".BetterTube"

enum class Directory {
    AUDIO,
    VIDEO,
    SDCARD,
    CUSTOM_COMMAND,
}

object FileUtil {
    fun openFileFromResult(downloadResult: Result<List<String>>) {
        val filePaths = downloadResult.getOrNull()
        if (filePaths.isNullOrEmpty()) return
        openFile(filePaths.first()) {
            ToastUtil.makeToastSuspend(context.getString(R.string.file_unavailable))
        }
    }

    inline fun openFile(path: String, onFailureCallback: (Throwable) -> Unit) =
        path
            .runCatching {
                createIntentForOpeningFile(this)?.run { context.startActivity(this) }
                    ?: throw Exception()
            }
            .onFailure { onFailureCallback(it) }

    private fun createIntentForFile(path: String?): Intent? {
        if (path == null) return null

        val uri =
            path
                .runCatching {
                    val parsed = Uri.parse(path)
                    if (path.startsWith("content://")) {
                        val docExists = DocumentFile.fromSingleUri(context, parsed)?.exists() == true
                        val hasType = context.contentResolver.getType(parsed) != null
                        if (docExists || hasType) parsed else null
                    } else if (File(path).exists()) {
                        FileProvider.getUriForFile(
                            context,
                            context.getFileProvider(),
                            File(path),
                        )
                    } else {
                        null
                    }
                }
                .getOrNull() ?: return null

        val mimeType =
            context.contentResolver.getType(uri)
                ?: MimeTypeMap.getSingleton()
                    .getMimeTypeFromExtension(File(path).extension.lowercase())
                ?: "*/*"

        return Intent().apply {
            flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
            setDataAndType(uri, mimeType)
        }
    }

    fun createIntentForOpeningFile(path: String?): Intent? =
        createIntentForFile(path)?.let {
            it.apply {
                action = (Intent.ACTION_VIEW)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }

    fun createIntentForSharingFile(path: String?): Intent? =
        createIntentForFile(path)?.apply {
            action = Intent.ACTION_SEND
            putExtra(Intent.EXTRA_STREAM, data)
            val mimeType = data?.let { context.contentResolver.getType(it) } ?: "media/*"
            setDataAndType(this.data, mimeType)
            clipData = ClipData(null, arrayOf(mimeType), ClipData.Item(data))
        }

    fun Context.getFileProvider() = "$packageName.provider"

    fun String.getFileSize(): Long =
        this.run {
            val length = File(this).length()
            if (length > 0L) return@run length
            if (!startsWith("content://")) return@run 0L
            val uri = Uri.parse(this)
            val docLen = runCatching { DocumentFile.fromSingleUri(context, uri)?.length() }.getOrNull() ?: 0L
            if (docLen > 0L) return@run docLen
            runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        val idx = c.getColumnIndex(OpenableColumns.SIZE)
                        if (idx >= 0) c.getLong(idx) else 0L
                    } else 0L
                } ?: 0L
            }.getOrDefault(0L)
        }

    fun String.getFileName(): String =
        this.run {
            if (!startsWith("content://")) {
                return@run File(this).nameWithoutExtension.ifEmpty { "video" }
            }
            val uri = Uri.parse(this)
            val queried =
                runCatching {
                    context.contentResolver.query(
                        uri,
                        arrayOf(OpenableColumns.DISPLAY_NAME),
                        null,
                        null,
                        null,
                    )?.use { c ->
                        if (c.moveToFirst()) {
                            val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            if (idx >= 0) c.getString(idx) else null
                        } else null
                    }
                }.getOrNull()
            val rawName =
                queried?.takeIf { it.isNotBlank() }
                    ?: runCatching { DocumentFile.fromSingleUri(context, uri)?.name }.getOrNull()
                    ?: uri.lastPathSegment
                    ?: "media"
            rawName.substringBeforeLast('.', rawName).ifBlank { "media" }
        }

    fun deleteFile(path: String) =
        path.runCatching {
            if (File(path).delete()) return@runCatching true
            if (path.startsWith("content://")) {
                val uri = Uri.parse(path)
                val deletedDoc =
                    runCatching { DocumentFile.fromSingleUri(context, uri)?.delete() == true }
                        .getOrDefault(false)
                if (deletedDoc) return@runCatching true
                return@runCatching runCatching {
                    context.contentResolver.delete(uri, null, null) > 0
                }.getOrDefault(false)
            }
            false
        }

    @CheckResult
    fun scanFileToMediaLibraryPostDownload(
        title: String,
        downloadDir: String,
        videoId: String = "",
        minModifiedMs: Long = 0L,
    ): List<String> {
        val dirFile = File(downloadDir)
        if (!dirFile.exists()) return emptyList()

        val allMediaFiles =
            dirFile
                .walkTopDown()
                .filter { file ->
                    file.isFile &&
                        !file.name.startsWith(".") &&
                        !file.name.endsWith(".part", ignoreCase = true) &&
                        !file.name.endsWith(".ytdl", ignoreCase = true) &&
                        !file.name.endsWith(".temp", ignoreCase = true) &&
                        !file.absolutePath.contains(Regex(THUMBNAIL_REGEX)) &&
                        !file.absolutePath.contains(Regex(SUBTITLE_REGEX))
                }
                .toList()

        val titleTrimmed = title.trim()
        val idBracket = videoId.trim().takeIf { it.isNotBlank() }?.let { "[$it]" }
        val sanitizedStem =
            titleTrimmed
                .replace(Regex("""[/\\:*?"<>|\n\r\t]"""), "_")
                .replace(Regex("""_+"""), "_")
                .trim('_', ' ', '.')
        val shortPrefix =
            sanitizedStem
                .takeIf { it.length >= 8 }
                ?.take(24)

        val matchedFiles =
            allMediaFiles.filter { it.absolutePath.contains(titleTrimmed) }
                .ifEmpty {
                    allMediaFiles.filter { file ->
                        val name = file.name
                        (idBracket != null && name.contains(idBracket, ignoreCase = true)) ||
                            (sanitizedStem.isNotBlank() && name.contains(sanitizedStem, ignoreCase = true)) ||
                            (shortPrefix != null && name.contains(shortPrefix, ignoreCase = true))
                    }
                }
                .ifEmpty {
                    if (minModifiedMs > 0L) {
                        val cutoff = minModifiedMs - 5_000L
                        allMediaFiles
                            .filter { it.lastModified() >= cutoff }
                            .sortedByDescending { it.lastModified() }
                            .take(1)
                    } else {
                        emptyList()
                    }
                }

        val paths = matchedFiles.map { it.absolutePath }
        if (paths.isNotEmpty()) {
            MediaScannerConnection.scanFile(context, paths.toTypedArray(), null, null)
        }
        return paths
    }

    fun scanDownloadDirectoryToMediaLibrary(downloadDir: String) =
        File(downloadDir)
            .walkTopDown()
            .filter { it.isFile }
            .map { it.absolutePath }
            .run {
                MediaScannerConnection.scanFile(context, this.toList().toTypedArray(), null, null)
            }

    @CheckResult
    fun moveFilesToSdcard(tempPath: File, sdcardUri: String): Result<List<String>> {
        val uriList = mutableListOf<String>()
        val destDir =
            Uri.parse(sdcardUri).run {
                DocumentsContract.buildDocumentUriUsingTree(
                    this,
                    DocumentsContract.getTreeDocumentId(this),
                )
            }
        val res =
            tempPath.runCatching {
                walkTopDown().forEach {
                    if (it.isDirectory) return@forEach
                    val mimeType =
                        MimeTypeMap.getSingleton().getMimeTypeFromExtension(it.extension) ?: "*/*"

                    val destUri =
                        DocumentsContract.createDocument(
                            context.contentResolver,
                            destDir,
                            mimeType,
                            it.name,
                        ) ?: return@forEach

                    val inputStream = it.inputStream()
                    val outputStream =
                        context.contentResolver.openOutputStream(destUri) ?: return@forEach
                    inputStream.copyTo(outputStream)
                    inputStream.closeQuietly()
                    outputStream.closeQuietly()
                    uriList.add(destUri.toString())
                }
                uriList
            }
        tempPath.deleteRecursively()
        return res
    }

    fun clearTempFiles(downloadDir: File): Int {
        var count = 0
        downloadDir.walkTopDown().forEach {
            if (it.isFile && !it.isHidden) {
                if (it.delete()) count++
            }
        }
        return count
    }

    fun Context.getConfigDirectory(): File = cacheDir

    fun Context.getConfigFile(suffix: String = "") = File(getConfigDirectory(), "config$suffix.txt")

    fun Context.getCookiesFile() = File(getConfigDirectory(), "cookies.txt")

    fun getExternalTempDir() =
        File(getExternalDownloadDirectory(), "tmp").apply {
            mkdirs()
            createEmptyFile(".nomedia")
        }

    fun Context.getSdcardTempDir(child: String?): File =
        getExternalTempDir().run { child?.let { resolve(it) } ?: this }

    fun Context.getArchiveFile(): File = filesDir.createEmptyFile("archive.txt").getOrThrow()

    fun Context.getInternalTempDir() = File(filesDir, "tmp")

    internal fun getExternalDownloadDirectory() =
        File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "BetterTube",
            )
            .also { it.mkdir() }

    internal fun getExternalPrivateDownloadDirectory() =
        File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            PRIVATE_DIRECTORY_SUFFIX,
        )

    fun File.createEmptyFile(fileName: String): Result<File> =
        this.runCatching {
                mkdirs()
                resolve(fileName).apply { this@apply.createNewFile() }
            }
            .onFailure { it.printStackTrace() }

    fun writeContentToFile(content: String, file: File): File = file.apply { writeText(content) }

    fun getRealPath(treeUri: Uri): String {
        val path: String = treeUri.path.toString()
        Log.d(TAG, path)
        if (!path.contains("primary:")) {
            ToastUtil.makeToast("This directory is not supported")
            return getExternalDownloadDirectory().absolutePath
        }
        val last: String = path.split("primary:").last()
        return Environment.getExternalStorageDirectory().absolutePath + "/$last"
    }

    private const val TAG = "FileUtil"
}
