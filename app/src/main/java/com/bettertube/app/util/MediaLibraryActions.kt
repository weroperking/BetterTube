package com.bettertube.app.util

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Environment
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.documentfile.provider.DocumentFile
import com.bettertube.app.App
import com.bettertube.app.database.objects.DownloadedVideoInfo
import com.bettertube.app.util.FileUtil.createEmptyFile
import com.bettertube.app.util.FileUtil.getFileSize
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class MediaItemCategory {
    Video,
    Music,
    Picture,
}

enum class RecoverItemCategory {
    Video,
    Audio,
    Photo,
    Other,
}

data class LocalMediaMetadata(
    val durationSeconds: Int,
    val fileSizeBytes: Long,
    val qualityTag: String,
    val hasSubtitles: Boolean,
)

object MediaLibraryActions {
    private val videoExtensions = setOf("mp4", "mkv", "webm", "mov", "avi", "flv", "3gp", "m4v", "ts")
    private val audioExtensions = setOf("mp3", "m4a", "opus", "aac", "flac", "wav", "ogg", "wma")
    private val imageExtensions = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "avif")
    private val subtitleExtensions = setOf("srt", "vtt", "ass", "ssa", "lrc", "ttml")

    fun DownloadedVideoInfo.mediaCategory(): MediaItemCategory {
        val ext = extractExtension(videoPath)
        val tagLower = qualityTag.trim().lowercase(Locale.US)
        return when {
            ext in audioExtensions -> MediaItemCategory.Music
            ext in imageExtensions -> MediaItemCategory.Picture
            tagLower in audioExtensions -> MediaItemCategory.Music
            tagLower in imageExtensions -> MediaItemCategory.Picture
            videoPath.startsWith("content://") -> {
                val mime = runCatching { App.context.contentResolver.getType(Uri.parse(videoPath)) }.getOrNull().orEmpty()
                when {
                    mime.startsWith("image/") -> MediaItemCategory.Picture
                    mime.startsWith("audio/") -> MediaItemCategory.Music
                    else -> MediaItemCategory.Video
                }
            }
            else -> MediaItemCategory.Video
        }
    }

    fun DownloadedVideoInfo.recoverCategory(): RecoverItemCategory {
        val ext = extractExtension(videoPath)
        val tagLower = qualityTag.trim().lowercase(Locale.US)
        return when {
            ext in audioExtensions -> RecoverItemCategory.Audio
            ext in imageExtensions -> RecoverItemCategory.Photo
            ext in videoExtensions -> RecoverItemCategory.Video
            tagLower in audioExtensions -> RecoverItemCategory.Audio
            tagLower in imageExtensions -> RecoverItemCategory.Photo
            videoPath.startsWith("content://") -> {
                val mime = runCatching { App.context.contentResolver.getType(Uri.parse(videoPath)) }.getOrNull().orEmpty()
                when {
                    mime.startsWith("audio/") -> RecoverItemCategory.Audio
                    mime.startsWith("image/") -> RecoverItemCategory.Photo
                    else -> RecoverItemCategory.Video
                }
            }
            ext.isBlank() -> RecoverItemCategory.Video
            else -> RecoverItemCategory.Other
        }
    }

    fun extractDomainLabel(url: String): String {
        val parsedHost = runCatching { Uri.parse(url).host }.getOrNull().orEmpty()
        return parsedHost.removePrefix("www.").ifBlank { "" }
    }

    fun formatDurationText(totalSeconds: Int): String {
        if (totalSeconds <= 0) return "--:--"
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun formatFileSizeText(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        val gb = mb / 1024.0
        return when {
            gb >= 1.0 -> String.format(Locale.US, "%.2fGB", gb)
            mb >= 1.0 -> String.format(Locale.US, "%.1fMB", mb)
            kb >= 1.0 -> String.format(Locale.US, "%.0fKB", kb)
            else -> "$bytes B"
        }
    }

    suspend fun extractLocalMediaMetadata(
        context: Context,
        item: DownloadedVideoInfo,
    ): LocalMediaMetadata =
        withContext(Dispatchers.IO) {
            val size =
                item.fileSizeBytes.takeIf { it > 0L }
                    ?: item.videoPath.getFileSize()

            var durationSec = item.durationSeconds
            var qualityTag = item.qualityTag
            var hasSubtitles = item.hasSubtitles

            val file = File(item.videoPath)
            if (!hasSubtitles && file.exists()) {
                val parent = file.parentFile
                val base = file.nameWithoutExtension
                hasSubtitles =
                    parent?.listFiles()?.any { sibling ->
                        sibling.isFile &&
                            sibling.name.startsWith(base) &&
                            sibling.extension.lowercase(Locale.US) in subtitleExtensions
                    } == true
            }

            if (durationSec <= 0 || qualityTag.isBlank()) {
                val category = item.mediaCategory()
                if (category != MediaItemCategory.Picture) {
                    val retriever = MediaMetadataRetriever()
                    runCatching {
                        if (file.exists()) {
                            retriever.setDataSource(file.absolutePath)
                        } else if (item.videoPath.startsWith("content://")) {
                            retriever.setDataSource(context, Uri.parse(item.videoPath))
                        } else {
                            return@runCatching
                        }
                        if (durationSec <= 0) {
                            val ms =
                                retriever
                                    .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                                    ?.toLongOrNull() ?: 0L
                            durationSec = (ms / 1000L).toInt().coerceAtLeast(0)
                        }
                        if (qualityTag.isBlank()) {
                            if (category == MediaItemCategory.Music) {
                                qualityTag = extractExtension(item.videoPath).uppercase(Locale.US)
                            } else {
                                val height =
                                    retriever
                                        .extractMetadata(
                                            MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT
                                        )
                                        ?.toIntOrNull()
                                if (height != null && height > 0) {
                                    qualityTag =
                                        when {
                                            height >= 2160 -> "4K"
                                            height >= 1440 -> "2K"
                                            else -> "${height}P"
                                        }
                                }
                            }
                        }
                    }
                    runCatching { retriever.release() }
                }
            }

            LocalMediaMetadata(
                durationSeconds = durationSec,
                fileSizeBytes = size,
                qualityTag = qualityTag,
                hasSubtitles = hasSubtitles,
            )
        }

    suspend fun moveItemsToTrash(
        context: Context,
        items: List<DownloadedVideoInfo>,
    ): Int =
        withContext(Dispatchers.IO) {
            if (items.isEmpty()) return@withContext 0
            val trashDir =
                File(context.filesDir, "trash").apply {
                    mkdirs()
                    createEmptyFile(".nomedia")
                }
            val now = System.currentTimeMillis()
            val updatedItems = mutableListOf<DownloadedVideoInfo>()
            val pathsToRescan = mutableListOf<String>()

            items.forEach { item ->
                val movedPath = moveItemToDirectory(context, item.videoPath, trashDir, item.videoTitle)
                if (movedPath != null && !item.videoPath.startsWith("content://")) {
                    pathsToRescan += item.videoPath
                }
                updatedItems +=
                    item.copy(
                        originalPath = item.originalPath.ifBlank { item.videoPath },
                        videoPath = movedPath ?: item.videoPath,
                        isTrashed = true,
                        trashedAtMillis = now,
                    )
            }
            DatabaseUtil.updateInfoList(updatedItems)
            if (pathsToRescan.isNotEmpty()) {
                MediaScannerConnection.scanFile(
                    context,
                    pathsToRescan.toTypedArray(),
                    null,
                    null,
                )
            }
            updatedItems.size
        }

    suspend fun moveItemToVault(
        context: Context,
        item: DownloadedVideoInfo,
    ): Boolean =
        withContext(Dispatchers.IO) {
            val vaultDir =
                File(context.filesDir, "vault").apply {
                    mkdirs()
                    createEmptyFile(".nomedia")
                }
            val movedPath = moveItemToDirectory(context, item.videoPath, vaultDir, item.videoTitle)
            if (movedPath != null && !item.videoPath.startsWith("content://")) {
                MediaScannerConnection.scanFile(
                    context,
                    arrayOf(item.videoPath),
                    null,
                    null,
                )
            }
            DatabaseUtil.updateInfo(
                item.copy(
                    originalPath = item.originalPath.ifBlank { item.videoPath },
                    videoPath = movedPath ?: item.videoPath,
                    isVaulted = true,
                )
            )
            true
        }

    suspend fun importMediaIntoVault(
        context: Context,
        uris: List<Uri>,
        category: MediaItemCategory,
    ): Int =
        withContext(Dispatchers.IO) {
            if (uris.isEmpty()) return@withContext 0
            val vaultDir =
                File(context.filesDir, "vault").apply {
                    mkdirs()
                    createEmptyFile(".nomedia")
                }
            val thumbsDir =
                File(context.filesDir, "vault_thumbs").apply {
                    mkdirs()
                    createEmptyFile(".nomedia")
                }

            var importedCount = 0
            uris.forEach { uri ->
                val rawName = resolveDisplayName(context, uri)
                val extFromName = rawName.substringAfterLast('.', "").lowercase(Locale.US)
                val mimeExt =
                    context.contentResolver.getType(uri)?.let { mime ->
                        MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
                    }
                val defaultExt =
                    when (category) {
                        MediaItemCategory.Video -> "mp4"
                        MediaItemCategory.Music -> "mp3"
                        MediaItemCategory.Picture -> "jpg"
                    }
                val ext = extFromName.ifBlank { mimeExt.orEmpty() }.ifBlank { defaultExt }
                val baseTitle =
                    rawName.substringBeforeLast('.', "").ifBlank {
                        when (category) {
                            MediaItemCategory.Video -> "Vault video"
                            MediaItemCategory.Music -> "Vault audio"
                            MediaItemCategory.Picture -> "Vault photo"
                        }
                    }
                val safeTitle = sanitizeFileName(baseTitle).ifBlank { "media" }
                val destFile = uniqueFile(vaultDir, safeTitle, ext)

                val copied =
                    runCatching {
                            context.contentResolver.openInputStream(uri)?.use { input ->
                                destFile.outputStream().use { output -> input.copyTo(output) }
                            } ?: return@runCatching false
                            true
                        }
                        .getOrDefault(false)

                if (!copied || !destFile.exists()) {
                    destFile.delete()
                    return@forEach
                }

                // Attempt to remove source if document provider allows writable delete (SAF),
                // otherwise safely keep copied version inside private Vault without failing.
                runCatching {
                    val doc = DocumentFile.fromSingleUri(context, uri)
                    if (doc != null && doc.canWrite()) {
                        doc.delete()
                    }
                }

                val initialInfo =
                    DownloadedVideoInfo(
                        id = 0,
                        videoTitle = destFile.nameWithoutExtension,
                        videoAuthor = "",
                        videoUrl = "",
                        thumbnailUrl =
                            if (category == MediaItemCategory.Picture) {
                                destFile.absolutePath
                            } else {
                                extractVideoThumbnailFile(destFile, thumbsDir)
                                    ?.absolutePath
                                    .orEmpty()
                            },
                        videoPath = destFile.absolutePath,
                        extractor = "Local",
                        durationSeconds = 0,
                        fileSizeBytes = destFile.length(),
                        qualityTag =
                            if (category == MediaItemCategory.Music) ext.uppercase(Locale.US) else "",
                        hasSubtitles = false,
                        isTrashed = false,
                        trashedAtMillis = 0L,
                        isVaulted = true,
                        originalPath = "",
                    )

                val meta = extractLocalMediaMetadata(context, initialInfo)
                DatabaseUtil.insertInfoReturning(
                    initialInfo.copy(
                        durationSeconds = meta.durationSeconds,
                        fileSizeBytes = meta.fileSizeBytes,
                        qualityTag = meta.qualityTag.ifBlank { initialInfo.qualityTag },
                        hasSubtitles = meta.hasSubtitles,
                    )
                )
                importedCount++
            }
            importedCount
        }

    suspend fun unlockVaultItems(
        context: Context,
        items: List<DownloadedVideoInfo>,
    ): Int =
        withContext(Dispatchers.IO) {
            if (items.isEmpty()) return@withContext 0
            val updated = mutableListOf<DownloadedVideoInfo>()
            val scanPaths = mutableListOf<String>()

            items.forEach { item ->
                val destDir = resolveRestoreDirectory(context, item)
                val movedPath =
                    moveItemToDirectory(context, item.videoPath, destDir, item.videoTitle)
                        ?: item.videoPath
                if (!movedPath.startsWith("content://")) {
                    scanPaths += movedPath
                }
                updated +=
                    item.copy(
                        videoPath = movedPath,
                        isVaulted = false,
                        originalPath = "",
                    )
            }
            DatabaseUtil.updateInfoList(updated)
            if (scanPaths.isNotEmpty()) {
                MediaScannerConnection.scanFile(context, scanPaths.toTypedArray(), null, null)
            }
            updated.size
        }

    suspend fun recoverTrashedItems(
        context: Context,
        items: List<DownloadedVideoInfo>,
    ): Int =
        withContext(Dispatchers.IO) {
            if (items.isEmpty()) return@withContext 0
            val updated = mutableListOf<DownloadedVideoInfo>()
            val scanPaths = mutableListOf<String>()

            items.forEach { item ->
                val destDir = resolveRestoreDirectory(context, item)
                val movedPath =
                    moveItemToDirectory(context, item.videoPath, destDir, item.videoTitle)
                        ?: item.videoPath
                if (!movedPath.startsWith("content://")) {
                    scanPaths += movedPath
                }
                updated +=
                    item.copy(
                        videoPath = movedPath,
                        isTrashed = false,
                        trashedAtMillis = 0L,
                    )
            }
            DatabaseUtil.updateInfoList(updated)
            if (scanPaths.isNotEmpty()) {
                MediaScannerConnection.scanFile(context, scanPaths.toTypedArray(), null, null)
            }
            updated.size
        }

    suspend fun permanentlyDeleteTrashedItems(
        context: Context,
        items: List<DownloadedVideoInfo>,
    ): Int =
        withContext(Dispatchers.IO) {
            if (items.isEmpty()) return@withContext 0
            val thumbsRoot = File(context.filesDir, "vault_thumbs").absolutePath
            items.forEach { item ->
                if (item.thumbnailUrl.startsWith(thumbsRoot)) {
                    runCatching { File(item.thumbnailUrl).delete() }
                }
            }
            DatabaseUtil.deleteInfoList(items, deleteFile = true)
            items.size
        }

    suspend fun purgeExpiredTrash(
        context: Context,
        maxAgeDays: Int = 30,
    ): Int =
        withContext(Dispatchers.IO) {
            val cutoffMillis = System.currentTimeMillis() - maxAgeDays * 86_400_000L
            val expiredDbItems = DatabaseUtil.getExpiredTrashedItems(cutoffMillis)
            val deleted = permanentlyDeleteTrashedItems(context, expiredDbItems)

            val trashDir = File(context.filesDir, "trash")
            if (trashDir.exists()) {
                trashDir.listFiles()?.forEach { file ->
                    if (file.isFile && file.name != ".nomedia" && file.lastModified() <= cutoffMillis) {
                        runCatching { file.delete() }
                    }
                }
            }
            deleted
        }

    suspend fun renameDownloadedItem(
        context: Context,
        item: DownloadedVideoInfo,
        newName: String,
    ): Result<DownloadedVideoInfo> =
        withContext(Dispatchers.IO) {
            val sanitized = sanitizeFileName(newName)
            if (sanitized.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Blank file name"))
            }

            val srcFile = File(item.videoPath)
            if (srcFile.exists()) {
                val ext = srcFile.extension
                val targetName = if (ext.isNotBlank()) "$sanitized.$ext" else sanitized
                val parent = srcFile.parentFile
                val targetFile =
                    if (parent != null) uniqueFile(parent, sanitized, ext)
                    else File(targetName)
                val renamed =
                    if (srcFile.absolutePath == targetFile.absolutePath) true
                    else srcFile.renameTo(targetFile)
                if (!renamed) {
                    return@withContext Result.failure(IllegalStateException("Rename failed"))
                }
                MediaScannerConnection.scanFile(
                    context,
                    arrayOf(srcFile.absolutePath, targetFile.absolutePath),
                    null,
                    null,
                )
                val updated =
                    item.copy(
                        videoTitle = sanitized,
                        videoPath = targetFile.absolutePath,
                    )
                DatabaseUtil.updateInfo(updated)
                return@withContext Result.success(updated)
            }

            if (item.videoPath.startsWith("content://")) {
                val doc = DocumentFile.fromSingleUri(context, Uri.parse(item.videoPath))
                if (doc != null && doc.exists()) {
                    val currentName = doc.name.orEmpty()
                    val ext = currentName.substringAfterLast('.', "")
                    val targetName = if (ext.isNotBlank()) "$sanitized.$ext" else sanitized
                    val renamed = doc.renameTo(targetName)
                    if (!renamed) {
                        return@withContext Result.failure(IllegalStateException("Rename failed"))
                    }
                    val updated = item.copy(videoTitle = sanitized, videoPath = doc.uri.toString())
                    DatabaseUtil.updateInfo(updated)
                    return@withContext Result.success(updated)
                }
            }

            val updated = item.copy(videoTitle = sanitized)
            DatabaseUtil.updateInfo(updated)
            Result.success(updated)
        }

    suspend fun convertToAudioWithFfmpeg(
        context: Context,
        item: DownloadedVideoInfo,
    ): Result<DownloadedVideoInfo> =
        withContext(Dispatchers.IO) {
            runCatching {
                App.awaitEngineReady()

                val ffmpegBin = File(context.applicationInfo.nativeLibraryDir, "libffmpeg.so")
                check(ffmpegBin.exists()) { "FFmpeg binary not found" }

                val usrLibDir =
                    File(context.noBackupFilesDir, "youtubedl-android/packages/ffmpeg/usr/lib")
                val ldLibraryPath =
                    listOf(usrLibDir.absolutePath, context.applicationInfo.nativeLibraryDir)
                        .joinToString(":")

                var tempInput: File? = null
                val inputFile =
                    File(item.videoPath).takeIf { it.exists() }
                        ?: run {
                            val uri = Uri.parse(item.videoPath)
                            val ext = extractExtension(item.videoPath).ifBlank { "mp4" }
                            val tmp = File.createTempFile("ffmpeg_in_", ".$ext", context.cacheDir)
                            context.contentResolver.openInputStream(uri)?.use { input ->
                                tmp.outputStream().use { output -> input.copyTo(output) }
                            } ?: error("Source media file is unavailable")
                            tempInput = tmp
                            tmp
                        }

                try {
                    val outputDir = File(App.audioDownloadDir).apply { mkdirs() }
                    val baseTitle = sanitizeFileName(item.videoTitle).ifBlank { "audio" }

                    val mp3Out = uniqueFile(outputDir, baseTitle, "mp3")
                    val mp3Exit =
                        runFfmpegCommand(
                            ffmpegBin = ffmpegBin,
                            ldLibraryPath = ldLibraryPath,
                            args =
                                listOf(
                                    "-y",
                                    "-i",
                                    inputFile.absolutePath,
                                    "-vn",
                                    "-c:a",
                                    "libmp3lame",
                                    "-q:a",
                                    "2",
                                    mp3Out.absolutePath,
                                ),
                        )

                    val (finalFile, finalTag) =
                        if (mp3Exit == 0 && mp3Out.exists() && mp3Out.length() > 0L) {
                            mp3Out to "MP3"
                        } else {
                            mp3Out.delete()
                            val m4aOut = uniqueFile(outputDir, baseTitle, "m4a")
                            val m4aExit =
                                runFfmpegCommand(
                                    ffmpegBin = ffmpegBin,
                                    ldLibraryPath = ldLibraryPath,
                                    args =
                                        listOf(
                                            "-y",
                                            "-i",
                                            inputFile.absolutePath,
                                            "-vn",
                                            "-c:a",
                                            "aac",
                                            "-b:a",
                                            "192k",
                                            m4aOut.absolutePath,
                                        ),
                                )
                            check(m4aExit == 0 && m4aOut.exists() && m4aOut.length() > 0L) {
                                "FFmpeg conversion failed (code $m4aExit)"
                            }
                            m4aOut to "M4A"
                        }

                    MediaScannerConnection.scanFile(
                        context,
                        arrayOf(finalFile.absolutePath),
                        null,
                        null,
                    )

                    val newInfo =
                        DownloadedVideoInfo(
                            id = 0,
                            videoTitle = finalFile.nameWithoutExtension,
                            videoAuthor = item.videoAuthor,
                            videoUrl = item.videoUrl,
                            thumbnailUrl = item.thumbnailUrl,
                            videoPath = finalFile.absolutePath,
                            extractor = item.extractor,
                            durationSeconds = item.durationSeconds,
                            fileSizeBytes = finalFile.length(),
                            qualityTag = finalTag,
                            hasSubtitles = false,
                        )
                    DatabaseUtil.insertInfoReturning(newInfo)
                } finally {
                    tempInput?.delete()
                }
            }
        }

    private fun runFfmpegCommand(
        ffmpegBin: File,
        ldLibraryPath: String,
        args: List<String>,
    ): Int {
        val process =
            ProcessBuilder(listOf(ffmpegBin.absolutePath) + args)
                .apply {
                    environment()["LD_LIBRARY_PATH"] = ldLibraryPath
                    redirectErrorStream(true)
                }
                .start()
        process.inputStream.bufferedReader().use { reader ->
            while (reader.readLine() != null) {
                // Drain output so process never blocks on full stdout/stderr buffer.
            }
        }
        return process.waitFor()
    }

    private fun moveItemToDirectory(
        context: Context,
        sourcePath: String,
        destDir: File,
        fallbackTitle: String,
    ): String? {
        val srcFile = File(sourcePath)
        if (srcFile.exists()) {
            val destFile =
                uniqueFile(destDir, srcFile.nameWithoutExtension, srcFile.extension)
            if (srcFile.renameTo(destFile)) {
                return destFile.absolutePath
            }
            return runCatching {
                    srcFile.inputStream().use { input ->
                        destFile.outputStream().use { output -> input.copyTo(output) }
                    }
                    srcFile.delete()
                    destFile.absolutePath
                }
                .getOrNull()
        }

        if (sourcePath.startsWith("content://")) {
            val uri = Uri.parse(sourcePath)
            val resolvedName = resolveDisplayName(context, uri)
            val base = resolvedName.substringBeforeLast('.', fallbackTitle).ifBlank { fallbackTitle.ifBlank { "media" } }
            val extFromName = resolvedName.substringAfterLast('.', "")
            val extFromMime =
                context.contentResolver.getType(uri)?.let { mime ->
                    MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
                }.orEmpty()
            val ext = extFromName.ifBlank { extFromMime }
            val destFile = uniqueFile(destDir, sanitizeFileName(base), ext)
            return runCatching {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        destFile.outputStream().use { output -> input.copyTo(output) }
                    } ?: return null
                    FileUtil.deleteFile(sourcePath)
                    destFile.absolutePath
                }
                .getOrNull()
        }

        return null
    }

    private fun resolveRestoreDirectory(
        context: Context,
        item: DownloadedVideoInfo,
    ): File {
        val original = item.originalPath
        val filesRoot = context.filesDir.absolutePath
        if (original.isNotBlank() && !original.startsWith("content://") && !original.startsWith(filesRoot)) {
            val parent = File(original).parentFile
            if (parent != null && (parent.exists() || parent.mkdirs()) && parent.canWrite()) {
                return parent
            }
        }
        val categoryDir =
            when (item.mediaCategory()) {
                MediaItemCategory.Music -> File(App.audioDownloadDir)
                MediaItemCategory.Picture ->
                    File(
                        Environment.getExternalStoragePublicDirectory(
                            Environment.DIRECTORY_PICTURES
                        ),
                        "BetterTube",
                    )
                MediaItemCategory.Video -> File(App.videoDownloadDir)
            }
        if ((categoryDir.exists() || categoryDir.mkdirs()) && categoryDir.canWrite()) {
            return categoryDir
        }
        val downloadFallback = File(App.videoDownloadDir)
        if ((downloadFallback.exists() || downloadFallback.mkdirs()) && downloadFallback.canWrite()) {
            return downloadFallback
        }
        return (context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir)
            .apply { mkdirs() }
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String {
        val docName = runCatching { DocumentFile.fromSingleUri(context, uri)?.name }.getOrNull()
        if (!docName.isNullOrBlank()) return docName
        val queried =
            runCatching {
                    context.contentResolver.query(
                        uri,
                        arrayOf(OpenableColumns.DISPLAY_NAME),
                        null,
                        null,
                        null,
                    )?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            if (idx >= 0) cursor.getString(idx) else null
                        } else {
                            null
                        }
                    }
                }
                .getOrNull()
        return queried?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment.orEmpty()
    }

    private fun extractVideoThumbnailFile(videoFile: File, thumbsDir: File): File? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(videoFile.absolutePath)
            val frame = retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.frameAtTime
                ?: return null
            val thumbFile = uniqueFile(thumbsDir, videoFile.nameWithoutExtension, "jpg")
            FileOutputStream(thumbFile).use { out ->
                frame.compress(Bitmap.CompressFormat.JPEG, 82, out)
            }
            frame.recycle()
            thumbFile
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun uniqueFile(dir: File, baseName: String, extension: String): File {
        val cleanBase = baseName.ifBlank { "file" }
        val extSuffix = if (extension.isNotBlank()) ".$extension" else ""
        var candidate = File(dir, "$cleanBase$extSuffix")
        var counter = 1
        while (candidate.exists()) {
            candidate = File(dir, "$cleanBase ($counter)$extSuffix")
            counter++
        }
        return candidate
    }

    private fun extractExtension(path: String): String {
        val clean = path.substringBefore('?').substringBefore('#')
        return clean.substringAfterLast('.', "").lowercase(Locale.US)
    }

    private fun sanitizeFileName(raw: String): String =
        raw.trim().replace(Regex("""[/\\:*?"<>|]"""), "_").take(180)
}
