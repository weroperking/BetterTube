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

    inline fun openFile(
        path: String,
        hintTitle: String? = null,
        hintQualityTag: String? = null,
        onFailureCallback: (Throwable) -> Unit,
    ) =
        path
            .runCatching {
                createIntentForOpeningFile(this, hintTitle, hintQualityTag)?.run {
                    context.startActivity(this)
                } ?: throw Exception()
            }
            .onFailure { onFailureCallback(it) }

    private fun createIntentForFile(
        path: String?,
        hintTitle: String? = null,
        hintQualityTag: String? = null,
    ): Intent? {
        if (path == null) return null

        val plainFile = File(path)
        if (
            !path.startsWith("content://") &&
                plainFile.isFile &&
                (VaultCryptoEngine.isEncryptedVaultPath(path) ||
                    VaultCryptoEngine.isBtSecFile(plainFile))
        ) {
            val tempFile = decryptVaultFileToShareCache(plainFile, hintTitle, hintQualityTag)
                ?: return null
            val uri =
                runCatching {
                        FileProvider.getUriForFile(context, context.getFileProvider(), tempFile)
                    }
                    .getOrNull() ?: return null
            val mimeType =
                context.contentResolver.getType(uri)
                    ?: MimeTypeMap.getSingleton()
                        .getMimeTypeFromExtension(tempFile.extension.lowercase())
                    ?: "*/*"
            return Intent().apply {
                flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
                setDataAndType(uri, mimeType)
            }
        }

        val uri =
            path
                .runCatching {
                    val parsed = Uri.parse(path)
                    if (path.startsWith("content://")) {
                        val docExists = DocumentFile.fromSingleUri(context, parsed)?.exists() == true
                        val hasType = context.contentResolver.getType(parsed) != null
                        if (docExists || hasType) parsed else null
                    } else if (plainFile.exists()) {
                        FileProvider.getUriForFile(
                            context,
                            context.getFileProvider(),
                            plainFile,
                        )
                    } else {
                        null
                    }
                }
                .getOrNull() ?: return null

        val mimeType =
            context.contentResolver.getType(uri)
                ?: MimeTypeMap.getSingleton()
                    .getMimeTypeFromExtension(plainFile.extension.lowercase())
                ?: "*/*"

        return Intent().apply {
            flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
            setDataAndType(uri, mimeType)
        }
    }

    fun createIntentForOpeningFile(
        path: String?,
        hintTitle: String? = null,
        hintQualityTag: String? = null,
    ): Intent? =
        createIntentForFile(path, hintTitle, hintQualityTag)?.let {
            it.apply {
                action = (Intent.ACTION_VIEW)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }

    fun createIntentForSharingFile(
        path: String?,
        hintTitle: String? = null,
        hintQualityTag: String? = null,
    ): Intent? =
        createIntentForFile(path, hintTitle, hintQualityTag)?.apply {
            action = Intent.ACTION_SEND
            putExtra(Intent.EXTRA_STREAM, data)
            val mimeType = data?.let { context.contentResolver.getType(it) } ?: "media/*"
            setDataAndType(this.data, mimeType)
            clipData = ClipData(null, arrayOf(mimeType), ClipData.Item(data))
        }

    private fun decryptVaultFileToShareCache(
        secFile: File,
        hintTitle: String?,
        hintQualityTag: String?,
    ): File? {
        val key =
            VaultCryptoEngine.getActiveKeyIfUnlocked()
                ?: run {
                    if (VaultCryptoEngine.unlockIfNoLockRequired(context)) {
                        VaultCryptoEngine.getActiveKeyIfUnlocked()
                    } else {
                        null
                    }
                }
                ?: return null

        val shareDir = File(context.cacheDir, "vault_share").apply { mkdirs() }
        val cutoff = System.currentTimeMillis() - 30L * 60_000L
        shareDir.listFiles()?.forEach { old ->
            if (old.isFile && old.lastModified() < cutoff) runCatching { old.delete() }
        }

        val firstChunk =
            runCatching {
                    java.io.RandomAccessFile(secFile, "r").use { raf ->
                        val header = VaultCryptoEngine.readHeaderFromRaf(raf)
                        if (header.plaintextSize <= 0L) ByteArray(0)
                        else VaultCryptoEngine.decryptChunk(raf, header, 0L, key)
                    }
                }
                .getOrNull() ?: return null

        val ext = inferExtensionFromHeaderAndHint(firstChunk, hintQualityTag)
        val safeStem =
            (hintTitle ?: secFile.nameWithoutExtension)
                .trim()
                .replace(Regex("""[/\\:*?"<>|]"""), "_")
                .ifBlank { "vault_media" }
                .take(80)
        val outFile = File(shareDir, "$safeStem.$ext")
        return runCatching {
                outFile.outputStream().use { out ->
                    VaultCryptoEngine.decryptFileToStream(secFile, out, key)
                }
                outFile
            }
            .getOrNull()
    }

    internal fun inferExtensionFromHeaderAndHint(prefix: ByteArray, hintQualityTag: String?): String {
        val hintLower = hintQualityTag?.trim()?.lowercase(java.util.Locale.US).orEmpty()
        if (hintLower in setOf("mp3", "m4a", "opus", "aac", "flac", "wav", "ogg", "mp4", "mkv", "webm", "mov", "jpg", "jpeg", "png", "webp", "gif")) {
            return hintLower
        }
        if (prefix.size >= 3 && prefix[0] == 0xFF.toByte() && prefix[1] == 0xD8.toByte() && prefix[2] == 0xFF.toByte()) return "jpg"
        if (prefix.size >= 4 && prefix[0] == 0x89.toByte() && prefix[1] == 0x50.toByte() && prefix[2] == 0x4E.toByte() && prefix[3] == 0x47.toByte()) return "png"
        if (prefix.size >= 4 && prefix[0] == 'G'.code.toByte() && prefix[1] == 'I'.code.toByte() && prefix[2] == 'F'.code.toByte()) return "gif"
        if (prefix.size >= 12 && prefix[0] == 'R'.code.toByte() && prefix[1] == 'I'.code.toByte() && prefix[8] == 'W'.code.toByte() && prefix[9] == 'E'.code.toByte()) return "webp"
        if (prefix.size >= 3 && prefix[0] == 'I'.code.toByte() && prefix[1] == 'D'.code.toByte() && prefix[2] == '3'.code.toByte()) return "mp3"
        if (prefix.size >= 2 && prefix[0] == 0xFF.toByte() && (prefix[1].toInt() and 0xE0) == 0xE0) return "mp3"
        if (prefix.size >= 4 && prefix[0] == 'O'.code.toByte() && prefix[1] == 'g'.code.toByte() && prefix[2] == 'g'.code.toByte() && prefix[3] == 'S'.code.toByte()) return "ogg"
        if (prefix.size >= 4 && prefix[0] == 'f'.code.toByte() && prefix[1] == 'L'.code.toByte() && prefix[2] == 'a'.code.toByte() && prefix[3] == 'C'.code.toByte()) return "flac"
        if (prefix.size >= 4 && prefix[0] == 0x1A.toByte() && prefix[1] == 0x45.toByte() && prefix[2] == 0xDF.toByte() && prefix[3] == 0xA3.toByte()) return "webm"
        if (prefix.size >= 12 && prefix[4] == 'f'.code.toByte() && prefix[5] == 't'.code.toByte() && prefix[6] == 'y'.code.toByte() && prefix[7] == 'p'.code.toByte()) {
            val brand = String(prefix, 8, 4, Charsets.US_ASCII)
            if (brand.startsWith("M4A")) return "m4a"
            return "mp4"
        }
        return "mp4"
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

    fun resolveDisplayFileName(pathOrUri: String): String {
        if (pathOrUri.isBlank()) return ""
        if (!pathOrUri.startsWith("content://")) {
            return File(pathOrUri).name
        }
        val uri = Uri.parse(pathOrUri)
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
                    } else {
                        null
                    }
                }
            }.getOrNull()
        return queried?.takeIf { it.isNotBlank() }
            ?: runCatching { DocumentFile.fromSingleUri(context, uri)?.name }.getOrNull()
            ?: uri.lastPathSegment?.substringAfterLast('/').orEmpty()
    }

    fun copyFileToBetterTubeSafTree(
        treeUriString: String,
        sourceFile: File,
        subfolder: String,
        displayName: String,
        mimeType: String,
    ): String? {
        if (treeUriString.isBlank() || !sourceFile.exists() || sourceFile.length() <= 0L) return null
        return runCatching {
            val treeUri = Uri.parse(treeUriString)
            val rootDoc = DocumentFile.fromTreeUri(context, treeUri) ?: return null
            if (!rootDoc.exists() || !rootDoc.canWrite()) return null

            val rootName = rootDoc.name.orEmpty()
            val btRoot =
                if (rootName.equals(BETTERTUBE_ROOT_FOLDER, ignoreCase = true)) {
                    rootDoc
                } else {
                    rootDoc.findFile(BETTERTUBE_ROOT_FOLDER)?.takeIf { it.isDirectory }
                        ?: rootDoc.createDirectory(BETTERTUBE_ROOT_FOLDER)
                        ?: return null
                }
            val targetFolder =
                if (subfolder.isBlank()) {
                    btRoot
                } else {
                    btRoot.findFile(subfolder)?.takeIf { it.isDirectory }
                        ?: btRoot.createDirectory(subfolder)
                        ?: return null
                }

            val baseStem = displayName.substringBeforeLast('.', displayName).ifBlank { "media" }
            val ext = displayName.substringAfterLast('.', "").lowercase(java.util.Locale.US)
            var candidateName = displayName
            var counter = 1
            while (targetFolder.findFile(candidateName) != null) {
                candidateName =
                    if (ext.isNotBlank()) "${baseStem}_$counter.$ext" else "${baseStem}_$counter"
                counter++
            }

            val created = targetFolder.createFile(mimeType, candidateName) ?: return null
            val wrote =
                context.contentResolver.openOutputStream(created.uri)?.use { out ->
                    sourceFile.inputStream().use { input -> input.copyTo(out) }
                    true
                } ?: false
            if (!wrote) {
                runCatching { created.delete() }
                return null
            }
            created.uri.toString()
        }.getOrNull()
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

    const val BETTERTUBE_ROOT_FOLDER = "BetterTube"
    const val BETTERTUBE_VIDEOS_FOLDER = "Videos"
    const val BETTERTUBE_AUDIOS_FOLDER = "Audios"
    const val BETTERTUBE_IMAGES_FOLDER = "Images"
    const val BETTERTUBE_SUBTITLES_FOLDER = "Subtitles"
    const val BETTERTUBE_VAULT_MIRROR_FOLDER = ".vault"
    const val BETTERTUBE_VAULT_MIRROR_MEDIASTORE_FOLDER = "VaultBackup"
    const val LEGACY_VIDEOS_FOLDER = "BetterTubeVideos"
    const val LEGACY_AUDIOS_FOLDER = "BetterTubeAudios"
    const val LEGACY_IMAGES_FOLDER = "BetterTubeImages"

    fun isWritableDirectory(dir: File): Boolean =
        runCatching {
            if (!dir.exists()) dir.mkdirs()
            if (!dir.isDirectory) return@runCatching false
            val probe = File(dir, ".bettertube_write_probe")
            probe.createNewFile().also { created -> if (created) probe.delete() }
        }.getOrDefault(false)

    fun getExternalTempDir(): File {
        val appFallback = context.getExternalFilesDir("tmp") ?: File(context.cacheDir, "tmp")
        if (isWritableDirectory(appFallback)) {
            appFallback.createEmptyFile(".nomedia")
            return appFallback
        }
        val cacheFallback = File(context.cacheDir, "tmp")
        return cacheFallback.apply {
            mkdirs()
            createEmptyFile(".nomedia")
        }
    }

    fun Context.getSdcardTempDir(child: String?): File =
        getExternalTempDir().run { child?.let { resolve(it) } ?: this }

    fun Context.getArchiveFile(): File = filesDir.createEmptyFile("archive.txt").getOrThrow()

    fun Context.getInternalTempDir() = File(filesDir, "tmp")

    fun getBetterTubeRootDirectory(ensureExists: Boolean = true): File {
        @Suppress("DEPRECATION")
        val downloadsDir =
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        return File(downloadsDir, BETTERTUBE_ROOT_FOLDER).also {
            if (ensureExists) runCatching { it.mkdirs() }
        }
    }

    fun getLegacyBetterTubeRootDirectory(): File =
        File(Environment.getExternalStorageDirectory(), BETTERTUBE_ROOT_FOLDER)

    fun getBetterTubeVideosDirectory(ensureExists: Boolean = true): File =
        File(getBetterTubeRootDirectory(ensureExists), BETTERTUBE_VIDEOS_FOLDER).also {
            if (ensureExists) runCatching { it.mkdirs() }
        }

    fun getBetterTubeAudiosDirectory(ensureExists: Boolean = true): File =
        File(getBetterTubeRootDirectory(ensureExists), BETTERTUBE_AUDIOS_FOLDER).also {
            if (ensureExists) runCatching { it.mkdirs() }
        }

    fun getBetterTubeImagesDirectory(ensureExists: Boolean = true): File =
        File(getBetterTubeRootDirectory(ensureExists), BETTERTUBE_IMAGES_FOLDER).also {
            if (ensureExists) runCatching { it.mkdirs() }
        }

    fun getVideoSubtitlesDirectory(ensureExists: Boolean = true): File =
        File(getBetterTubeVideosDirectory(ensureExists), BETTERTUBE_SUBTITLES_FOLDER).also {
            if (ensureExists) runCatching { it.mkdirs() }
        }

    fun getAudioSubtitlesDirectory(ensureExists: Boolean = true): File =
        File(getBetterTubeAudiosDirectory(ensureExists), BETTERTUBE_SUBTITLES_FOLDER).also {
            if (ensureExists) runCatching { it.mkdirs() }
        }

    internal fun getExternalDownloadDirectory(): File = getBetterTubeRootDirectory()

    internal fun getExternalPrivateDownloadDirectory(): File =
        File(getBetterTubeRootDirectory(), PRIVATE_DIRECTORY_SUFFIX).also {
            runCatching { it.mkdirs() }
        }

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
