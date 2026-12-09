package com.bettertube.app.util

import android.content.ContentUris
import android.content.Context
import android.content.IntentSender
import android.graphics.Bitmap
import android.media.MediaDataSource
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.documentfile.provider.DocumentFile
import com.bettertube.app.App
import com.bettertube.app.database.objects.DownloadedVideoInfo
import com.bettertube.app.util.FileUtil.createEmptyFile
import com.bettertube.app.util.FileUtil.getFileSize
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.util.Locale
import javax.crypto.SecretKey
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

data class VaultImportOutcome(
    val importedCount: Int,
    val pendingDeleteUris: List<Uri> = emptyList(),
)

data class VaultMoveOutcome(
    val moved: Boolean,
    val pendingDeleteUri: Uri? = null,
)

object MediaLibraryActions {
    private val videoExtensions = setOf("mp4", "mkv", "webm", "mov", "avi", "flv", "3gp", "m4v", "ts")
    private val audioExtensions = setOf("mp3", "m4a", "opus", "aac", "flac", "wav", "ogg", "wma")
    private val imageExtensions = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "avif")
    private val subtitleExtensions = setOf("srt", "vtt", "ass", "ssa", "lrc", "ttml")

    fun DownloadedVideoInfo.mediaCategory(): MediaItemCategory {
        val ext = extractExtension(videoPath)
        val origExt = extractExtension(originalPath)
        val tagLower = qualityTag.trim().lowercase(Locale.US)
        return when {
            ext in audioExtensions -> MediaItemCategory.Music
            ext in imageExtensions -> MediaItemCategory.Picture
            tagLower in audioExtensions -> MediaItemCategory.Music
            tagLower in imageExtensions -> MediaItemCategory.Picture
            origExt in audioExtensions -> MediaItemCategory.Music
            origExt in imageExtensions -> MediaItemCategory.Picture
            VaultCryptoEngine.isEncryptedVaultPath(videoPath) &&
                thumbnailUrl.isNotBlank() &&
                thumbnailUrl == videoPath -> MediaItemCategory.Picture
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
        val origExt = extractExtension(originalPath)
        val tagLower = qualityTag.trim().lowercase(Locale.US)
        return when {
            ext in audioExtensions -> RecoverItemCategory.Audio
            ext in imageExtensions -> RecoverItemCategory.Photo
            ext in videoExtensions -> RecoverItemCategory.Video
            tagLower in audioExtensions -> RecoverItemCategory.Audio
            tagLower in imageExtensions -> RecoverItemCategory.Photo
            origExt in audioExtensions -> RecoverItemCategory.Audio
            origExt in imageExtensions -> RecoverItemCategory.Photo
            origExt in videoExtensions -> RecoverItemCategory.Video
            videoPath.startsWith("content://") -> {
                val mime = runCatching { App.context.contentResolver.getType(Uri.parse(videoPath)) }.getOrNull().orEmpty()
                when {
                    mime.startsWith("audio/") -> RecoverItemCategory.Audio
                    mime.startsWith("image/") -> RecoverItemCategory.Photo
                    else -> RecoverItemCategory.Video
                }
            }
            ext.isBlank() || ext == VaultCryptoEngine.ENCRYPTED_BLOB_EXTENSION -> RecoverItemCategory.Video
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
            val file = File(item.videoPath)
            val isEncrypted =
                file.isFile &&
                    (VaultCryptoEngine.isEncryptedVaultPath(item.videoPath) ||
                        VaultCryptoEngine.isBtSecFile(file))

            val size =
                item.fileSizeBytes.takeIf { it > 0L }
                    ?: if (isEncrypted) {
                        runCatching { VaultCryptoEngine.readHeader(file).plaintextSize }.getOrDefault(0L)
                    } else {
                        item.videoPath.getFileSize()
                    }

            var durationSec = item.durationSeconds
            var qualityTag = item.qualityTag
            var hasSubtitles = item.hasSubtitles

            if (!hasSubtitles && !isEncrypted && file.exists()) {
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
                        when {
                            isEncrypted -> {
                                val key = resolveUnlockedKey(context) ?: return@runCatching
                                retriever.setDataSource(VaultMediaDataSource(file, key))
                            }
                            file.exists() -> retriever.setDataSource(file.absolutePath)
                            item.videoPath.startsWith("content://") ->
                                retriever.setDataSource(context, Uri.parse(item.videoPath))
                            else -> return@runCatching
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
                                qualityTag =
                                    extractExtension(item.originalPath.ifBlank { item.videoPath })
                                        .uppercase(Locale.US)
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

    suspend fun migratePlaintextVaultIfNeeded(context: Context): Int =
        withContext(Dispatchers.IO) {
            val key = VaultCryptoEngine.getActiveKeyIfUnlocked() ?: return@withContext 0
            val vaulted = DatabaseUtil.getVaultItems()
            var migrated = 0
            vaulted.forEach { item ->
                val srcFile = File(item.videoPath)
                val alreadyEncrypted =
                    VaultCryptoEngine.isEncryptedVaultPath(item.videoPath) ||
                        VaultCryptoEngine.isBtSecFile(srcFile)
                if (alreadyEncrypted || !srcFile.isFile) return@forEach

                val blobFile = VaultCryptoEngine.newEncryptedBlobFile(context, isThumb = false)
                val encryptedOk =
                    runCatching {
                            BufferedInputStream(srcFile.inputStream(), 256 * 1024).use { input ->
                                VaultCryptoEngine.encryptStreamToFile(input, blobFile, key)
                            }
                            true
                        }
                        .getOrDefault(false)
                if (!encryptedOk) {
                    blobFile.delete()
                    return@forEach
                }

                val category = item.mediaCategory()
                val newThumbUrl =
                    if (category == MediaItemCategory.Picture) {
                        blobFile.absolutePath
                    } else {
                        val oldThumb = item.thumbnailUrl
                        val oldThumbFile = oldThumb.takeIf { it.isNotBlank() && !it.startsWith("http") }?.let(::File)
                        if (oldThumbFile != null && oldThumbFile.isFile && !VaultCryptoEngine.isBtSecFile(oldThumbFile)) {
                            val thumbBlob = VaultCryptoEngine.newEncryptedBlobFile(context, isThumb = true)
                            val ok =
                                runCatching {
                                        BufferedInputStream(oldThumbFile.inputStream(), 64 * 1024).use { tIn ->
                                            VaultCryptoEngine.encryptStreamToFile(tIn, thumbBlob, key)
                                        }
                                        oldThumbFile.delete()
                                        true
                                    }
                                    .getOrDefault(false)
                            if (ok) thumbBlob.absolutePath else oldThumb
                        } else {
                            oldThumb
                        }
                    }

                val plainSize = srcFile.length()
                val origRef = item.originalPath.ifBlank { srcFile.name }
                srcFile.delete()
                DatabaseUtil.updateInfo(
                    item.copy(
                        videoPath = blobFile.absolutePath,
                        thumbnailUrl = newThumbUrl,
                        originalPath = origRef,
                        fileSizeBytes = item.fileSizeBytes.takeIf { it > 0L } ?: plainSize,
                    )
                )
                migrated++
            }
            if (migrated > 0) {
                VaultCryptoEngine.syncVaultIndexFromDatabase(context)
            }
            migrated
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
            var touchedVault = false

            items.forEach { item ->
                val srcFile = File(item.videoPath)
                val isEncrypted =
                    srcFile.isFile &&
                        (VaultCryptoEngine.isEncryptedVaultPath(item.videoPath) ||
                            VaultCryptoEngine.isBtSecFile(srcFile))

                val movedPath =
                    if (isEncrypted) {
                        touchedVault = true
                        decryptVaultBlobToDirectory(context, item, srcFile, trashDir)
                    } else {
                        moveItemToDirectory(context, item.videoPath, trashDir, item.videoTitle)
                    }

                val cleanedThumb =
                    if (isEncrypted && VaultCryptoEngine.isEncryptedVaultPath(item.thumbnailUrl)) {
                        if (item.thumbnailUrl != item.videoPath) {
                            runCatching { File(item.thumbnailUrl).delete() }
                        }
                        ""
                    } else {
                        item.thumbnailUrl
                    }

                if (movedPath != null && !item.videoPath.startsWith("content://") && !isEncrypted) {
                    pathsToRescan += item.videoPath
                }
                updatedItems +=
                    item.copy(
                        originalPath = item.originalPath.ifBlank { item.videoPath },
                        videoPath = movedPath ?: item.videoPath,
                        thumbnailUrl = cleanedThumb,
                        isTrashed = true,
                        trashedAtMillis = now,
                    )
            }
            DatabaseUtil.updateInfoList(updatedItems)
            if (touchedVault) {
                VaultCryptoEngine.syncVaultIndexFromDatabase(context)
            }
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
    ): VaultMoveOutcome =
        withContext(Dispatchers.IO) {
            val key = VaultCryptoEngine.ensureActiveKeyForWrite(context)
            val blobFile = VaultCryptoEngine.newEncryptedBlobFile(context, isThumb = false)
            val category = item.mediaCategory()
            val enrichedMeta = extractLocalMediaMetadata(context, item)

            var pendingDeleteUri: Uri? = null
            var encryptedPlaintextSize = 0L

            val srcFile = File(item.videoPath)
            val encryptedOk =
                when {
                    srcFile.isFile && VaultCryptoEngine.isBtSecFile(srcFile) -> {
                        // Already encrypted outside or re-homing
                        blobFile.delete()
                        false
                    }
                    srcFile.isFile -> {
                        runCatching {
                                BufferedInputStream(srcFile.inputStream(), 256 * 1024).use { input ->
                                    encryptedPlaintextSize =
                                        VaultCryptoEngine.encryptStreamToFile(input, blobFile, key)
                                }
                                true
                            }
                            .getOrDefault(false)
                    }
                    item.videoPath.startsWith("content://") -> {
                        val uri = Uri.parse(item.videoPath)
                        runCatching {
                                context.contentResolver.openInputStream(uri)?.use { raw ->
                                    BufferedInputStream(raw, 256 * 1024).use { input ->
                                        encryptedPlaintextSize =
                                            VaultCryptoEngine.encryptStreamToFile(input, blobFile, key)
                                    }
                                } ?: return@runCatching false
                                true
                            }
                            .getOrDefault(false)
                    }
                    else -> false
                }

            val finalBlobPath: String
            val finalThumbPath: String

            if (encryptedOk && blobFile.isFile) {
                finalBlobPath = blobFile.absolutePath
                finalThumbPath =
                    when {
                        category == MediaItemCategory.Picture -> finalBlobPath
                        item.thumbnailUrl.isNotBlank() &&
                            !item.thumbnailUrl.startsWith("http") &&
                            File(item.thumbnailUrl).isFile -> {
                            val localThumb = File(item.thumbnailUrl)
                            val thumbBlob = VaultCryptoEngine.newEncryptedBlobFile(context, isThumb = true)
                            val tOk =
                                runCatching {
                                        BufferedInputStream(localThumb.inputStream(), 64 * 1024).use { tIn ->
                                            VaultCryptoEngine.encryptStreamToFile(tIn, thumbBlob, key)
                                        }
                                        true
                                    }
                                    .getOrDefault(false)
                            if (tOk) {
                                runCatching { localThumb.delete() }
                                thumbBlob.absolutePath
                            } else {
                                item.thumbnailUrl
                            }
                        }
                        item.thumbnailUrl.isBlank() && category == MediaItemCategory.Video -> {
                            extractEncryptedThumbnailFromFileOrUri(
                                context = context,
                                encryptedBlobFile = blobFile,
                                fallbackSourceUri = null,
                                key = key,
                            ) ?: ""
                        }
                        else -> item.thumbnailUrl
                    }

                // Remove original plaintext file from public phone storage
                if (srcFile.isFile) {
                    val deleted = runCatching { srcFile.delete() }.getOrDefault(false)
                    if (deleted) {
                        MediaScannerConnection.scanFile(
                            context,
                            arrayOf(item.videoPath),
                            null,
                            null,
                        )
                    }
                } else if (item.videoPath.startsWith("content://")) {
                    val srcUri = Uri.parse(item.videoPath)
                    val deletedDirect = deleteUriDirectly(context, srcUri)
                    if (!deletedDirect) {
                        pendingDeleteUri = resolveDeletableMediaStoreUri(context, srcUri)
                    }
                }
            } else {
                blobFile.delete()
                finalBlobPath = item.videoPath
                finalThumbPath = item.thumbnailUrl
            }

            val ext =
                extractExtension(item.videoPath)
                    .ifBlank { extractExtension(item.originalPath) }
                    .ifBlank {
                        when (category) {
                            MediaItemCategory.Video -> "mp4"
                            MediaItemCategory.Music -> "mp3"
                            MediaItemCategory.Picture -> "jpg"
                        }
                    }
            val origRef =
                item.originalPath.ifBlank {
                    if (item.videoPath.startsWith("content://")) "${sanitizeFileName(item.videoTitle)}.$ext"
                    else item.videoPath
                }

            DatabaseUtil.updateInfo(
                item.copy(
                    originalPath = origRef,
                    videoPath = finalBlobPath,
                    thumbnailUrl = finalThumbPath,
                    durationSeconds =
                        enrichedMeta.durationSeconds.takeIf { it > 0 } ?: item.durationSeconds,
                    fileSizeBytes =
                        encryptedPlaintextSize.takeIf { it > 0L }
                            ?: enrichedMeta.fileSizeBytes.takeIf { it > 0L }
                            ?: item.fileSizeBytes,
                    qualityTag = enrichedMeta.qualityTag.ifBlank { item.qualityTag },
                    hasSubtitles = enrichedMeta.hasSubtitles || item.hasSubtitles,
                    isVaulted = true,
                )
            )
            VaultCryptoEngine.syncVaultIndexFromDatabase(context)
            VaultMoveOutcome(moved = true, pendingDeleteUri = pendingDeleteUri)
        }

    suspend fun importMediaIntoVault(
        context: Context,
        uris: List<Uri>,
        category: MediaItemCategory,
    ): VaultImportOutcome =
        withContext(Dispatchers.IO) {
            if (uris.isEmpty()) return@withContext VaultImportOutcome(0)
            val key = VaultCryptoEngine.ensureActiveKeyForWrite(context)

            var importedCount = 0
            val pendingDeleteUris = mutableListOf<Uri>()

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
                val blobFile = VaultCryptoEngine.newEncryptedBlobFile(context, isThumb = false)

                var plaintextSize = 0L
                val encrypted =
                    runCatching {
                            context.contentResolver.openInputStream(uri)?.use { raw ->
                                BufferedInputStream(raw, 256 * 1024).use { buffered ->
                                    plaintextSize =
                                        VaultCryptoEngine.encryptStreamToFile(buffered, blobFile, key)
                                }
                            } ?: return@runCatching false
                            true
                        }
                        .getOrDefault(false)

                if (!encrypted || !blobFile.isFile) {
                    blobFile.delete()
                    return@forEach
                }

                val thumbPath =
                    when (category) {
                        MediaItemCategory.Picture -> blobFile.absolutePath
                        MediaItemCategory.Video ->
                            extractEncryptedThumbnailFromFileOrUri(
                                context = context,
                                encryptedBlobFile = blobFile,
                                fallbackSourceUri = uri,
                                key = key,
                            ) ?: ""
                        MediaItemCategory.Music -> ""
                    }

                val initialInfo =
                    DownloadedVideoInfo(
                        id = 0,
                        videoTitle = safeTitle,
                        videoAuthor = "",
                        videoUrl = "",
                        thumbnailUrl = thumbPath,
                        videoPath = blobFile.absolutePath,
                        extractor = "Local",
                        durationSeconds = 0,
                        fileSizeBytes = plaintextSize,
                        qualityTag =
                            if (category == MediaItemCategory.Music) ext.uppercase(Locale.US) else "",
                        hasSubtitles = false,
                        isTrashed = false,
                        trashedAtMillis = 0L,
                        isVaulted = true,
                        originalPath = "$safeTitle.$ext",
                    )

                val meta = extractLocalMediaMetadata(context, initialInfo)
                DatabaseUtil.insertInfoReturning(
                    initialInfo.copy(
                        durationSeconds = meta.durationSeconds,
                        fileSizeBytes = plaintextSize.takeIf { it > 0L } ?: meta.fileSizeBytes,
                        qualityTag = meta.qualityTag.ifBlank { initialInfo.qualityTag },
                        hasSubtitles = meta.hasSubtitles,
                    )
                )

                // Delete original file directly if permitted; otherwise queue for MediaStore confirmation
                val deletedDirectly = deleteUriDirectly(context, uri)
                if (!deletedDirectly) {
                    resolveDeletableMediaStoreUri(context, uri)?.let { deletable ->
                        pendingDeleteUris += deletable
                    }
                }
                importedCount++
            }

            if (importedCount > 0) {
                VaultCryptoEngine.syncVaultIndexFromDatabase(context)
            }
            VaultImportOutcome(
                importedCount = importedCount,
                pendingDeleteUris = pendingDeleteUris.distinctBy { it.toString() },
            )
        }

    fun createMediaStoreDeleteIntentSender(
        context: Context,
        uris: List<Uri>,
    ): IntentSender? {
        if (uris.isEmpty() || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val distinct = uris.distinctBy { it.toString() }
        return runCatching {
            MediaStore.createDeleteRequest(context.contentResolver, distinct).intentSender
        }.getOrNull()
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
                val srcFile = File(item.videoPath)
                val isEncrypted =
                    srcFile.isFile &&
                        (VaultCryptoEngine.isEncryptedVaultPath(item.videoPath) ||
                            VaultCryptoEngine.isBtSecFile(srcFile))

                val movedPath =
                    if (isEncrypted) {
                        decryptVaultBlobToDirectory(context, item, srcFile, destDir)
                    } else {
                        moveItemToDirectory(context, item.videoPath, destDir, item.videoTitle)
                    } ?: item.videoPath

                if (!movedPath.startsWith("content://")) {
                    scanPaths += movedPath
                }

                val cleanedThumb =
                    if (isEncrypted && VaultCryptoEngine.isEncryptedVaultPath(item.thumbnailUrl)) {
                        if (item.thumbnailUrl != item.videoPath) {
                            runCatching { File(item.thumbnailUrl).delete() }
                        }
                        if (item.mediaCategory() == MediaItemCategory.Picture) movedPath else ""
                    } else {
                        item.thumbnailUrl
                    }

                updated +=
                    item.copy(
                        videoPath = movedPath,
                        thumbnailUrl = cleanedThumb,
                        isVaulted = false,
                        originalPath = "",
                    )
            }
            DatabaseUtil.updateInfoList(updated)
            VaultCryptoEngine.syncVaultIndexFromDatabase(context)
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
            val secretsRoot = VaultCryptoEngine.getSecretsDir(context).absolutePath
            items.forEach { item ->
                if (
                    item.thumbnailUrl.startsWith(thumbsRoot) ||
                        item.thumbnailUrl.startsWith(secretsRoot)
                ) {
                    runCatching { File(item.thumbnailUrl).delete() }
                }
            }
            DatabaseUtil.deleteInfoList(items, deleteFile = true)
            VaultCryptoEngine.syncVaultIndexFromDatabase(context)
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
            if (srcFile.exists() && VaultCryptoEngine.isEncryptedVaultPath(item.videoPath)) {
                val updated = item.copy(videoTitle = sanitized)
                DatabaseUtil.updateInfo(updated)
                VaultCryptoEngine.syncVaultIndexFromDatabase(context)
                return@withContext Result.success(updated)
            }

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
                val rawFile = File(item.videoPath)
                val inputFile =
                    when {
                        rawFile.exists() && VaultCryptoEngine.isBtSecFile(rawFile) -> {
                            val key = resolveUnlockedKey(context) ?: error("Vault is locked")
                            val ext =
                                extractExtension(item.originalPath)
                                    .ifBlank { "mp4" }
                            val tmp = File.createTempFile("ffmpeg_sec_", ".$ext", context.cacheDir)
                            tmp.outputStream().use { out ->
                                VaultCryptoEngine.decryptFileToStream(rawFile, out, key)
                            }
                            tempInput = tmp
                            tmp
                        }
                        rawFile.exists() -> rawFile
                        else -> {
                            val uri = Uri.parse(item.videoPath)
                            val ext = extractExtension(item.videoPath).ifBlank { "mp4" }
                            val tmp = File.createTempFile("ffmpeg_in_", ".$ext", context.cacheDir)
                            context.contentResolver.openInputStream(uri)?.use { input ->
                                tmp.outputStream().use { output -> input.copyTo(output) }
                            } ?: error("Source media file is unavailable")
                            tempInput = tmp
                            tmp
                        }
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

    private fun resolveUnlockedKey(context: Context): SecretKey? =
        VaultCryptoEngine.getActiveKeyIfUnlocked()
            ?: if (VaultCryptoEngine.unlockIfNoLockRequired(context)) {
                VaultCryptoEngine.getActiveKeyIfUnlocked()
            } else {
                null
            }

    private fun decryptVaultBlobToDirectory(
        context: Context,
        item: DownloadedVideoInfo,
        secFile: File,
        destDir: File,
    ): String? {
        val key = resolveUnlockedKey(context) ?: return null
        val extFromOriginal = extractExtension(item.originalPath)
        val ext =
            if (extFromOriginal.isNotBlank() && extFromOriginal != VaultCryptoEngine.ENCRYPTED_BLOB_EXTENSION) {
                extFromOriginal
            } else {
                val firstChunk =
                    runCatching {
                            RandomAccessFile(secFile, "r").use { raf ->
                                val hdr = VaultCryptoEngine.readHeaderFromRaf(raf)
                                if (hdr.plaintextSize <= 0L) ByteArray(0)
                                else VaultCryptoEngine.decryptChunk(raf, hdr, 0L, key)
                            }
                        }
                        .getOrDefault(ByteArray(0))
                FileUtil.inferExtensionFromHeaderAndHint(firstChunk, item.qualityTag)
            }
        val destFile = uniqueFile(destDir, sanitizeFileName(item.videoTitle), ext)
        return runCatching {
                destFile.outputStream().use { out ->
                    VaultCryptoEngine.decryptFileToStream(secFile, out, key)
                }
                secFile.delete()
                destFile.absolutePath
            }
            .onFailure { destFile.delete() }
            .getOrNull()
    }

    private fun extractEncryptedThumbnailFromFileOrUri(
        context: Context,
        encryptedBlobFile: File,
        fallbackSourceUri: Uri?,
        key: SecretKey,
    ): String? {
        val retriever = MediaMetadataRetriever()
        return try {
            val dataSourceReady =
                runCatching {
                        retriever.setDataSource(VaultMediaDataSource(encryptedBlobFile, key))
                        true
                    }
                    .getOrDefault(false)
            if (!dataSourceReady && fallbackSourceUri != null) {
                retriever.setDataSource(context, fallbackSourceUri)
            } else if (!dataSourceReady) {
                return null
            }

            val frame =
                retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.frameAtTime
                    ?: return null
            val baos = ByteArrayOutputStream(32 * 1024)
            frame.compress(Bitmap.CompressFormat.JPEG, 82, baos)
            frame.recycle()
            val thumbBlob = VaultCryptoEngine.newEncryptedBlobFile(context, isThumb = true)
            VaultCryptoEngine.encryptBytesToFile(baos.toByteArray(), thumbBlob, key)
            thumbBlob.absolutePath
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun deleteUriDirectly(context: Context, uri: Uri): Boolean {
        val scheme = uri.scheme?.lowercase(Locale.US)
        if (scheme == "file") {
            val path = uri.path ?: return false
            return runCatching { File(path).delete() }.getOrDefault(false)
        }
        val deletedDoc =
            runCatching {
                    val doc = DocumentFile.fromSingleUri(context, uri)
                    doc != null && doc.canWrite() && doc.delete()
                }
                .getOrDefault(false)
        if (deletedDoc) return true

        return runCatching { context.contentResolver.delete(uri, null, null) > 0 }.getOrDefault(false)
    }

    private fun resolveDeletableMediaStoreUri(context: Context, uri: Uri): Uri? {
        if (uri.scheme != "content") return null
        if (uri.authority == MediaStore.AUTHORITY) {
            // Picker URIs require MediaStore.getMediaUri on Android 13+ before createDeleteRequest
            val isPickerUri = uri.pathSegments.firstOrNull()?.equals("picker", ignoreCase = true) == true
            if (!isPickerUri) return uri
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolved = runCatching { MediaStore.getMediaUri(context, uri) }.getOrNull()
            if (resolved != null) return resolved
        }
        if (uri.authority == "com.android.providers.media.documents") {
            val docId = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull().orEmpty()
            val parts = docId.split(':')
            if (parts.size == 2) {
                val id = parts[1].toLongOrNull()
                if (id != null) {
                    val base =
                        when (parts[0]) {
                            "image" -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                            "video" -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                            "audio" -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                            else -> null
                        }
                    if (base != null) return ContentUris.withAppendedId(base, id)
                }
            }
        }
        return null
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
        if (
            original.isNotBlank() &&
                !original.startsWith("content://") &&
                !original.startsWith(filesRoot) &&
                original.contains('/')
        ) {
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

private class VaultMediaDataSource(
    secFile: File,
    private val key: SecretKey,
) : MediaDataSource() {
    private val raf = RandomAccessFile(secFile, "r")
    private val header = VaultCryptoEngine.readHeaderFromRaf(raf)
    private var cachedChunkIndex = -1L
    private var cachedChunkData: ByteArray? = null

    @Synchronized
    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (position < 0L || position >= header.plaintextSize) return -1
        if (size <= 0) return 0
        val chunkSizeLong = header.chunkSize.toLong()
        val chunkIndex = position / chunkSizeLong
        val offsetInChunk = (position % chunkSizeLong).toInt()
        val chunkBytes =
            if (cachedChunkIndex == chunkIndex && cachedChunkData != null) {
                cachedChunkData!!
            } else {
                VaultCryptoEngine.decryptChunk(raf, header, chunkIndex, key).also {
                    cachedChunkIndex = chunkIndex
                    cachedChunkData = it
                }
            }
        val available = chunkBytes.size - offsetInChunk
        if (available <= 0) return -1
        val toRead = minOf(size, available)
        System.arraycopy(chunkBytes, offsetInChunk, buffer, offset, toRead)
        return toRead
    }

    override fun getSize(): Long = header.plaintextSize

    @Synchronized
    override fun close() {
        cachedChunkData = null
        raf.close()
    }
}
