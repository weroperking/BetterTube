package com.bettertube.app.util

import android.app.RecoverableSecurityException
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaDataSource
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import java.nio.ByteBuffer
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
    val importedRecordIds: List<Int> = emptyList(),
    val unresolvedUris: List<Uri> = emptyList(),
    val resolvedOriginalPaths: List<String> = emptyList(),
    val deletedDirectlyCount: Int = 0,
)

data class VaultMoveOutcome(
    val moved: Boolean,
    val pendingDeleteUri: Uri? = null,
)

private data class ResolvedUriSource(
    val localPath: String? = null,
    val mediaStoreUri: Uri? = null,
    val displayName: String? = null,
    val sizeBytes: Long = -1L,
    val mimeType: String? = null,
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
                val subDirs =
                    listOfNotNull(
                        parent,
                        parent?.let { File(it, FileUtil.BETTERTUBE_SUBTITLES_FOLDER) }
                            ?.takeIf { it.isDirectory },
                    )
                hasSubtitles =
                    subDirs.any { dir ->
                        dir.listFiles()?.any { sibling ->
                            sibling.isFile &&
                                sibling.name.startsWith(base, ignoreCase = true) &&
                                sibling.extension.lowercase(Locale.US) in subtitleExtensions
                        } == true
                    }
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
                VaultCryptoEngine.syncVaultIndexAndScheduleMirror(context)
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
                VaultCryptoEngine.syncVaultIndexAndScheduleMirror(context)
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
            var pendingDeleteUri: Uri? = null
            var encryptedPlaintextSize = 0L
            val srcFile = File(item.videoPath)
            val srcUri = item.videoPath.takeIf { it.startsWith("content://") }?.let { Uri.parse(it) }
            val isAlreadyEncryptedSrc = srcFile.isFile && VaultCryptoEngine.isBtSecFile(srcFile)
            val needsMetaProbe =
                item.durationSeconds <= 0 ||
                    item.qualityTag.isBlank() ||
                    (item.thumbnailUrl.isBlank() && category == MediaItemCategory.Video)
            val singleProbe =
                if (!isAlreadyEncryptedSrc && needsMetaProbe && category != MediaItemCategory.Picture) {
                    probeAndEncryptPlaintextMedia(
                        context = context,
                        category = category,
                        localPath = srcFile.takeIf { it.isFile }?.absolutePath,
                        uri = srcUri,
                        key = key,
                        captureThumbnail = item.thumbnailUrl.isBlank() && category == MediaItemCategory.Video,
                    )
                } else {
                    PlaintextMediaProbe()
                }
            val precomputedVideoThumb = singleProbe.encryptedThumbPath.takeIf { it.isNotBlank() }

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
                                        VaultCryptoEngine.encryptStreamToFile(
                                            input,
                                            blobFile,
                                            key,
                                            chunkSize = VaultCryptoEngine.FAST_CHUNK_SIZE,
                                        )
                                }
                                true
                            }
                            .getOrDefault(false)
                    }
                    srcUri != null -> {
                        runCatching {
                                context.contentResolver.openInputStream(srcUri)?.use { raw ->
                                    BufferedInputStream(raw, 256 * 1024).use { input ->
                                        encryptedPlaintextSize =
                                            VaultCryptoEngine.encryptStreamToFile(
                                                input,
                                                blobFile,
                                                key,
                                                chunkSize = VaultCryptoEngine.FAST_CHUNK_SIZE,
                                            )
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
                        category == MediaItemCategory.Picture -> {
                            precomputedVideoThumb?.let { runCatching { File(it).delete() } }
                            finalBlobPath
                        }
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
                        precomputedVideoThumb != null -> precomputedVideoThumb
                        item.thumbnailUrl.isBlank() && category == MediaItemCategory.Video -> {
                            extractEncryptedThumbnailFromFileOrUri(
                                context = context,
                                encryptedBlobFile = blobFile,
                                fallbackSourceUri = srcUri,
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
                } else if (srcUri != null) {
                    val deletedDirect = deleteUriDirectly(context, srcUri)
                    if (!deletedDirect) {
                        pendingDeleteUri = resolveDeletableMediaStoreUri(context, srcUri)
                    }
                }
            } else {
                blobFile.delete()
                precomputedVideoThumb?.let { runCatching { File(it).delete() } }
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
                        singleProbe.durationSeconds.takeIf { it > 0 } ?: item.durationSeconds,
                    fileSizeBytes =
                        encryptedPlaintextSize.takeIf { it > 0L }
                            ?: item.fileSizeBytes,
                    qualityTag = singleProbe.qualityTag.ifBlank { item.qualityTag },
                    hasSubtitles = item.hasSubtitles,
                    isVaulted = true,
                )
            )
            VaultCryptoEngine.syncVaultIndexAndScheduleMirror(context)
            VaultMoveOutcome(moved = true, pendingDeleteUri = pendingDeleteUri)
        }

    suspend fun importMediaIntoVault(
        context: Context,
        uris: List<Uri>,
        category: MediaItemCategory,
        syncIndexAtEnd: Boolean = true,
    ): VaultImportOutcome =
        withContext(Dispatchers.IO) {
            if (uris.isEmpty()) return@withContext VaultImportOutcome(0)
            val key = VaultCryptoEngine.ensureActiveKeyForWrite(context)

            var importedCount = 0
            var deletedDirectlyCount = 0
            val pendingDeleteUris = mutableListOf<Uri>()
            val unresolvedUris = mutableListOf<Uri>()
            val importedRecordIds = mutableListOf<Int>()
            val resolvedOriginalPaths = mutableListOf<String>()

            uris.forEach { uri ->
                val source = resolveUriSource(context, uri, category)
                val rawName =
                    source.displayName?.takeIf { it.isNotBlank() }
                        ?: uri.lastPathSegment.orEmpty()
                val extFromName = rawName.substringAfterLast('.', "").lowercase(Locale.US)
                val mimeExt =
                    source.mimeType?.let { mime ->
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
                                        VaultCryptoEngine.encryptStreamToFile(
                                            buffered,
                                            blobFile,
                                            key,
                                            chunkSize = VaultCryptoEngine.FAST_CHUNK_SIZE,
                                        )
                                }
                            } ?: return@runCatching false
                            true
                        }
                        .getOrDefault(false)

                if (!encrypted || !blobFile.isFile) {
                    blobFile.delete()
                    return@forEach
                }

                // Single fast probe on the plaintext original (file or content URI) avoids double-decrypting the .sec blob
                val probed =
                    probeAndEncryptPlaintextMedia(
                        context = context,
                        category = category,
                        localPath = source.localPath,
                        uri = uri,
                        key = key,
                        captureThumbnail = category == MediaItemCategory.Video,
                    )

                val thumbPath =
                    when (category) {
                        MediaItemCategory.Picture -> blobFile.absolutePath
                        MediaItemCategory.Video ->
                            probed.encryptedThumbPath.ifBlank {
                                extractEncryptedThumbnailFromFileOrUri(
                                    context = context,
                                    encryptedBlobFile = blobFile,
                                    fallbackSourceUri = uri,
                                    key = key,
                                ) ?: ""
                            }
                        MediaItemCategory.Music -> ""
                    }

                val sourceOriginalRef = source.localPath?.takeIf { it.isNotBlank() } ?: "$safeTitle.$ext"
                val finalSize = plaintextSize.takeIf { it > 0L } ?: source.sizeBytes.coerceAtLeast(0L)
                val finalQuality =
                    when {
                        probed.qualityTag.isNotBlank() -> probed.qualityTag
                        category == MediaItemCategory.Music -> ext.uppercase(Locale.US)
                        else -> ""
                    }

                val inserted =
                    DatabaseUtil.insertInfoReturning(
                        DownloadedVideoInfo(
                            id = 0,
                            videoTitle = safeTitle,
                            videoAuthor = "",
                            videoUrl = "",
                            thumbnailUrl = thumbPath,
                            videoPath = blobFile.absolutePath,
                            extractor = "Local",
                            durationSeconds = probed.durationSeconds,
                            fileSizeBytes = finalSize,
                            qualityTag = finalQuality,
                            hasSubtitles = false,
                            isTrashed = false,
                            trashedAtMillis = 0L,
                            isVaulted = true,
                            originalPath = sourceOriginalRef,
                        )
                    )
                importedRecordIds += inserted.id
                source.localPath?.takeIf { it.isNotBlank() }?.let { resolvedOriginalPaths += it }

                // Delete original file directly if permitted; otherwise queue for MediaStore confirmation
                val deletedDirectly = deleteSourceDirectly(context, uri, source)
                if (deletedDirectly) {
                    deletedDirectlyCount++
                    cleanupDuplicateNonVaultedRecords(
                        localPath = source.localPath,
                        uriString = uri.toString(),
                        mediaStoreUriString = source.mediaStoreUri?.toString(),
                    )
                } else {
                    val deletable = source.mediaStoreUri ?: resolveDeletableMediaStoreUri(context, uri)
                    if (deletable != null) {
                        pendingDeleteUris += deletable
                    } else {
                        unresolvedUris += uri
                    }
                }
                importedCount++
            }

            if (importedCount > 0 && syncIndexAtEnd) {
                VaultCryptoEngine.syncVaultIndexAndScheduleMirror(context)
            }
            VaultImportOutcome(
                importedCount = importedCount,
                pendingDeleteUris = pendingDeleteUris.distinctBy { it.toString() },
                importedRecordIds = importedRecordIds,
                unresolvedUris = unresolvedUris.distinctBy { it.toString() },
                resolvedOriginalPaths = resolvedOriginalPaths.distinct(),
                deletedDirectlyCount = deletedDirectlyCount,
            )
        }

    suspend fun rollbackVaultImport(
        context: Context,
        recordIds: List<Int>,
    ): Int =
        withContext(Dispatchers.IO) {
            if (recordIds.isEmpty()) return@withContext 0
            val idSet = recordIds.toSet()
            val allRecords = DatabaseUtil.getAllDownloadRecords()
            val targets = allRecords.filter { it.id in idSet && it.isVaulted }
            if (targets.isEmpty()) return@withContext 0
            permanentlyDeleteTrashedItems(context, targets)
        }

    suspend fun cleanupNonVaultedRecordsAfterOriginalRemoval(
        paths: List<String>,
        uris: List<Uri> = emptyList(),
    ) = withContext(Dispatchers.IO) {
        if (paths.isEmpty() && uris.isEmpty()) return@withContext
        val pathSet = paths.filter { it.isNotBlank() }.toSet()
        val uriSet = uris.map { it.toString() }.toSet()
        val duplicates =
            DatabaseUtil.getAllDownloadRecords().filter { record ->
                !record.isVaulted &&
                    (record.videoPath in pathSet || record.videoPath in uriSet)
            }
        if (duplicates.isNotEmpty()) {
            DatabaseUtil.deleteInfoList(duplicates, deleteFile = false)
        }
    }

    fun createMediaStoreDeleteIntentSender(
        context: Context,
        uris: List<Uri>,
    ): IntentSender? {
        if (uris.isEmpty()) return null
        val distinct = uris.distinctBy { it.toString() }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return runCatching {
                MediaStore.createDeleteRequest(context.contentResolver, distinct).intentSender
            }.getOrNull()
        }
        if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) {
            for (uri in distinct) {
                try {
                    context.contentResolver.delete(uri, null, null)
                } catch (recoverable: RecoverableSecurityException) {
                    return recoverable.userAction.actionIntent.intentSender
                } catch (_: Throwable) {
                    // Continue trying remaining URIs.
                }
            }
        }
        return null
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
                    } else if (srcFile.isFile || item.videoPath.startsWith("content://")) {
                        moveItemToDirectory(context, item.videoPath, destDir, item.videoTitle)
                    } else {
                        null
                    }

                // Never mark an item un-vaulted or wipe its encrypted thumbnail if restore failed.
                if (movedPath.isNullOrBlank()) {
                    return@forEach
                }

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
            if (updated.isNotEmpty()) {
                DatabaseUtil.updateInfoList(updated)
                VaultCryptoEngine.syncVaultIndexAndScheduleMirror(context)
                if (scanPaths.isNotEmpty()) {
                    MediaScannerConnection.scanFile(context, scanPaths.toTypedArray(), null, null)
                }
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
                val srcFile = File(item.videoPath)
                val isEncrypted =
                    srcFile.isFile &&
                        (VaultCryptoEngine.isEncryptedVaultPath(item.videoPath) ||
                            VaultCryptoEngine.isBtSecFile(srcFile))

                val movedPath =
                    when {
                        isEncrypted -> decryptVaultBlobToDirectory(context, item, srcFile, destDir)
                        srcFile.isFile && srcFile.length() > 0L ->
                            moveItemToDirectory(context, item.videoPath, destDir, item.videoTitle)
                        item.videoPath.startsWith("content://") ->
                            moveItemToDirectory(context, item.videoPath, destDir, item.videoTitle)
                        else -> null
                    }

                if (movedPath.isNullOrBlank()) {
                    return@forEach
                }
                val isValidRestored =
                    if (movedPath.startsWith("content://")) {
                        runCatching {
                            context.contentResolver.openAssetFileDescriptor(Uri.parse(movedPath), "r")?.use { afd ->
                                afd.length != 0L
                            } ?: false
                        }.getOrDefault(false)
                    } else {
                        val restoredFile = File(movedPath)
                        restoredFile.isFile && restoredFile.length() > 0L
                    }
                if (!isValidRestored) {
                    return@forEach
                }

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
            if (updated.isNotEmpty()) {
                DatabaseUtil.updateInfoList(updated)
                if (scanPaths.isNotEmpty()) {
                    MediaScannerConnection.scanFile(context, scanPaths.toTypedArray(), null, null)
                }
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
            VaultCryptoEngine.syncVaultIndexAndScheduleMirror(context)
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
                VaultCryptoEngine.syncVaultIndexAndScheduleMirror(context)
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
        onProgress: (Float) -> Unit = {},
    ): Result<DownloadedVideoInfo> =
        withContext(Dispatchers.IO) {
            runCatching {
                onProgress(0.02f)

                var tempInput: File? = null
                val rawFile = File(item.videoPath)
                val inputFile =
                    when {
                        rawFile.exists() && VaultCryptoEngine.isBtSecFile(rawFile) -> {
                            val key = resolveUnlockedKey(context) ?: error("Vault is locked")
                            val ext = extractExtension(item.originalPath).ifBlank { "mp4" }
                            val tmp = File.createTempFile("ffmpeg_sec_", ".$ext", context.cacheDir)
                            tmp.outputStream().use { out ->
                                VaultCryptoEngine.decryptFileToStream(rawFile, out, key)
                            }
                            tempInput = tmp
                            tmp
                        }
                        rawFile.exists() && rawFile.length() > 0L -> rawFile
                        item.videoPath.startsWith("content://") -> {
                            val uri = Uri.parse(item.videoPath)
                            val ext = extractExtension(item.videoPath).ifBlank { "mp4" }
                            val tmp = File.createTempFile("ffmpeg_in_", ".$ext", context.cacheDir)
                            context.contentResolver.openInputStream(uri)?.use { input ->
                                tmp.outputStream().use { output -> input.copyTo(output) }
                            } ?: error("Source media file is unavailable")
                            tempInput = tmp
                            tmp
                        }
                        else -> error("Source media file is missing or empty")
                    }

                try {
                    val directAudioDir = FileUtil.getBetterTubeAudiosDirectory()
                    val canWriteDirectly = FileUtil.isWritableDirectory(directAudioDir)
                    val stagingAudioDir =
                        File(context.cacheDir, "convert_audio").apply { mkdirs() }
                    val outputDir = if (canWriteDirectly) directAudioDir else stagingAudioDir
                    val baseTitle = sanitizeFileName(item.videoTitle).ifBlank { "audio" }
                    val durationUs = resolveMediaDurationUs(inputFile, item.durationSeconds)

                    var finalFile: File? = null
                    var finalTag = "M4A"
                    var lastError = ""

                    val ffmpegBin = File(context.applicationInfo.nativeLibraryDir, "libffmpeg.so")
                    val ffmpegUsable =
                        ffmpegBin.exists() &&
                            runCatching {
                                App.awaitEngineReady()
                                true
                            }.getOrDefault(true)

                    if (ffmpegUsable) {
                        val usrLibDir =
                            File(context.noBackupFilesDir, "youtubedl-android/packages/ffmpeg/usr/lib")
                        val ldLibraryPath =
                            listOf(usrLibDir.absolutePath, context.applicationInfo.nativeLibraryDir)
                                .joinToString(":")

                        val mp3Out = uniqueFile(outputDir, baseTitle, "mp3")
                        val (mp3Exit, mp3Err) =
                            runCatching {
                                runFfmpegCommand(
                                    ffmpegBin = ffmpegBin,
                                    ldLibraryPath = ldLibraryPath,
                                    durationUs = durationUs,
                                    args =
                                        listOf(
                                            "-y",
                                            "-progress",
                                            "pipe:1",
                                            "-nostats",
                                            "-i",
                                            inputFile.absolutePath,
                                            "-vn",
                                            "-c:a",
                                            "libmp3lame",
                                            "-q:a",
                                            "2",
                                            mp3Out.absolutePath,
                                        ),
                                    onProgress = onProgress,
                                )
                            }.getOrElse { (-1) to (it.message ?: "FFmpeg launch failed") }

                        if (mp3Exit == 0 && mp3Out.exists() && mp3Out.length() > 0L) {
                            finalFile = mp3Out
                            finalTag = "MP3"
                        } else {
                            mp3Out.delete()
                            lastError = mp3Err
                            val m4aOut = uniqueFile(outputDir, baseTitle, "m4a")
                            val (m4aExit, m4aErr) =
                                runCatching {
                                    runFfmpegCommand(
                                        ffmpegBin = ffmpegBin,
                                        ldLibraryPath = ldLibraryPath,
                                        durationUs = durationUs,
                                        args =
                                            listOf(
                                                "-y",
                                                "-progress",
                                                "pipe:1",
                                                "-nostats",
                                                "-i",
                                                inputFile.absolutePath,
                                                "-vn",
                                                "-c:a",
                                                "aac",
                                                "-b:a",
                                                "192k",
                                                m4aOut.absolutePath,
                                            ),
                                        onProgress = onProgress,
                                    )
                                }.getOrElse { (-1) to (it.message ?: "FFmpeg launch failed") }
                            if (m4aExit == 0 && m4aOut.exists() && m4aOut.length() > 0L) {
                                finalFile = m4aOut
                                finalTag = "M4A"
                            } else {
                                m4aOut.delete()
                                lastError = m4aErr.ifBlank { "FFmpeg exit $m4aExit" }
                            }
                        }
                    }

                    // Native Android fallback: extract audio track losslessly to M4A via MediaExtractor + MediaMuxer.
                    if (finalFile == null) {
                        val nativeOut = uniqueFile(outputDir, baseTitle, "m4a")
                        val nativeResult =
                            convertAudioWithMediaExtractorMuxer(
                                inputFile = inputFile,
                                outputFile = nativeOut,
                                durationUs = durationUs,
                                onProgress = onProgress,
                            )
                        if (nativeResult.isSuccess && nativeOut.exists() && nativeOut.length() > 0L) {
                            finalFile = nativeOut
                            finalTag = "M4A"
                        } else {
                            nativeOut.delete()
                            val reason =
                                nativeResult.exceptionOrNull()?.message
                                    ?: lastError.ifBlank { "No compatible audio track found" }
                            error("Audio conversion failed: $reason")
                        }
                    }

                    onProgress(1f)
                    val produced = finalFile
                    val finalPath =
                        if (canWriteDirectly) {
                            MediaScannerConnection.scanFile(
                                context,
                                arrayOf(produced.absolutePath),
                                null,
                                null,
                            )
                            produced.absolutePath
                        } else {
                            val persisted =
                                DownloadUtil.persistFileToOrganizedStorage(
                                    sourceTempFile = produced,
                                    sanitizedTitle = baseTitle,
                                    ext = produced.extension.lowercase(Locale.US).ifBlank { "m4a" },
                                    isImageOrGif = false,
                                    mediaUrl = item.videoUrl,
                                    preferences =
                                        DownloadUtil.DownloadPreferences.createFromPreferences(),
                                )
                            runCatching { produced.delete() }
                            persisted
                        }
                    val resolvedSize =
                        if (finalPath.startsWith("content://")) {
                            finalPath.getFileSize().takeIf { it > 0L } ?: produced.length()
                        } else {
                            File(finalPath).length().takeIf { it > 0L } ?: produced.length()
                        }

                    val newInfo =
                        DownloadedVideoInfo(
                            id = 0,
                            videoTitle = baseTitle,
                            videoAuthor = item.videoAuthor,
                            videoUrl = item.videoUrl,
                            thumbnailUrl = item.thumbnailUrl,
                            videoPath = finalPath,
                            extractor = item.extractor,
                            durationSeconds = item.durationSeconds,
                            fileSizeBytes = resolvedSize,
                            qualityTag = finalTag,
                            hasSubtitles = false,
                        )
                    DatabaseUtil.insertInfoReturning(newInfo)
                } finally {
                    tempInput?.delete()
                }
            }
        }

    internal fun convertAudioWithMediaExtractorMuxer(
        inputFile: File,
        outputFile: File,
        durationUs: Long = 0L,
        onProgress: (Float) -> Unit = {},
    ): Result<File> =
        runCatching {
            val extractor = MediaExtractor()
            var muxer: MediaMuxer? = null
            try {
                extractor.setDataSource(inputFile.absolutePath)
                var audioTrackIndex = -1
                var audioFormat: MediaFormat? = null
                for (i in 0 until extractor.trackCount) {
                    val format = extractor.getTrackFormat(i)
                    val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                    if (mime.startsWith("audio/")) {
                        audioTrackIndex = i
                        audioFormat = format
                        break
                    }
                }
                check(audioTrackIndex >= 0 && audioFormat != null) {
                    "No audio track found in source video"
                }
                extractor.selectTrack(audioTrackIndex)
                val maxInputSize =
                    if (audioFormat.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                        audioFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE).coerceAtLeast(64 * 1024)
                    } else {
                        256 * 1024
                    }
                val trackDurationUs =
                    if (audioFormat.containsKey(MediaFormat.KEY_DURATION)) {
                        audioFormat.getLong(MediaFormat.KEY_DURATION).coerceAtLeast(0L)
                    } else {
                        durationUs
                    }

                val buffer = ByteBuffer.allocate(maxInputSize)
                val bufferInfo = MediaCodec.BufferInfo()
                muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                val muxTrackIndex = muxer.addTrack(audioFormat)
                muxer.start()

                var sampleCount = 0
                while (true) {
                    bufferInfo.offset = 0
                    bufferInfo.size = extractor.readSampleData(buffer, 0)
                    if (bufferInfo.size < 0) break
                    bufferInfo.presentationTimeUs = extractor.sampleTime.coerceAtLeast(0L)
                    bufferInfo.flags =
                        if ((extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                            MediaCodec.BUFFER_FLAG_KEY_FRAME
                        } else {
                            0
                        }
                    muxer.writeSampleData(muxTrackIndex, buffer, bufferInfo)
                    sampleCount++
                    if (trackDurationUs > 0L && sampleCount % 8 == 0) {
                        val frac = (bufferInfo.presentationTimeUs.toFloat() / trackDurationUs.toFloat())
                            .coerceIn(0.05f, 0.98f)
                        onProgress(frac)
                    }
                    extractor.advance()
                }
                check(sampleCount > 0) { "Source audio track contained no samples" }
                muxer.stop()
                outputFile
            } finally {
                runCatching { muxer?.release() }
                runCatching { extractor.release() }
            }
        }

    private fun resolveMediaDurationUs(file: File, fallbackSeconds: Int): Long {
        if (fallbackSeconds > 0) return fallbackSeconds * 1_000_000L
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L) * 1000L
        } catch (_: Throwable) {
            0L
        } finally {
            runCatching { retriever.release() }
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
        val expectedSize =
            runCatching {
                RandomAccessFile(secFile, "r").use { raf ->
                    VaultCryptoEngine.readHeaderFromRaf(raf).plaintextSize
                }
            }.getOrDefault(-1L)
        if (expectedSize < 0L) return null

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
        val cleanBase = sanitizeFileName(item.videoTitle).ifBlank { "media" }
        val destFile = uniqueFile(destDir, cleanBase, ext)
        val directResult =
            runCatching {
                java.io.BufferedOutputStream(destFile.outputStream(), 256 * 1024).use { out ->
                    VaultCryptoEngine.decryptFileToStream(secFile, out, key)
                }
                check(destFile.exists() && destFile.length() == expectedSize) {
                    "Decrypted file size mismatch"
                }
                secFile.delete()
                destFile.absolutePath
            }.onFailure {
                runCatching { destFile.delete() }
            }.getOrNull()
        if (directResult != null) return directResult

        // Android 10+ MediaStore fallback when destination directory is not directly writable.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val mimeType =
                MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.lowercase(Locale.US))
                    ?: when (item.mediaCategory()) {
                        MediaItemCategory.Picture -> "image/jpeg"
                        MediaItemCategory.Music -> "audio/mpeg"
                        MediaItemCategory.Video -> "video/mp4"
                    }
            val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val subfolder =
                when (item.mediaCategory()) {
                    MediaItemCategory.Picture -> FileUtil.BETTERTUBE_IMAGES_FOLDER
                    MediaItemCategory.Music -> FileUtil.BETTERTUBE_AUDIOS_FOLDER
                    MediaItemCategory.Video -> FileUtil.BETTERTUBE_VIDEOS_FOLDER
                }
            val relativePath =
                "${Environment.DIRECTORY_DOWNLOADS}/${FileUtil.BETTERTUBE_ROOT_FOLDER}/$subfolder"
            val values =
                ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, if (ext.isNotBlank()) "$cleanBase.$ext" else cleanBase)
                    put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
            var insertedUri: Uri? = null
            return runCatching {
                val uri = context.contentResolver.insert(collection, values) ?: return null
                insertedUri = uri
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    VaultCryptoEngine.decryptFileToStream(secFile, out, key)
                } ?: error("Cannot open MediaStore output stream")
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                context.contentResolver.update(uri, values, null, null)
                val verifiedSize =
                    context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
                check(verifiedSize == expectedSize || (expectedSize == 0L && verifiedSize == 0L)) {
                    "MediaStore decrypted file size mismatch"
                }
                secFile.delete()
                uri.toString()
            }.onFailure {
                insertedUri?.let { uri -> runCatching { context.contentResolver.delete(uri, null, null) } }
            }.getOrNull()
        }
        return null
    }

    private data class PlaintextMediaProbe(
        val durationSeconds: Int = 0,
        val qualityTag: String = "",
        val encryptedThumbPath: String = "",
    )

    private fun probeAndEncryptPlaintextMedia(
        context: Context,
        category: MediaItemCategory,
        localPath: String?,
        uri: Uri?,
        key: SecretKey,
        captureThumbnail: Boolean,
    ): PlaintextMediaProbe {
        if (category == MediaItemCategory.Picture) {
            return PlaintextMediaProbe()
        }
        val retriever = MediaMetadataRetriever()
        return try {
            val sourceReady =
                when {
                    !localPath.isNullOrBlank() && File(localPath).isFile ->
                        runCatching {
                            retriever.setDataSource(localPath)
                            true
                        }.getOrDefault(false)
                    else -> false
                } || (uri != null && runCatching {
                    retriever.setDataSource(context, uri)
                    true
                }.getOrDefault(false))

            if (!sourceReady) return PlaintextMediaProbe()

            val durationSec =
                ((retriever
                    .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L) / 1000L)
                    .toInt()
                    .coerceAtLeast(0)

            val qualityTag =
                if (category == MediaItemCategory.Video) {
                    val height =
                        retriever
                            .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                            ?.toIntOrNull()
                    if (height != null && height > 0) {
                        when {
                            height >= 2160 -> "4K"
                            height >= 1440 -> "2K"
                            else -> "${height}P"
                        }
                    } else ""
                } else ""

            val encryptedThumb =
                if (captureThumbnail && category == MediaItemCategory.Video) {
                    runCatching {
                        val frame =
                            retriever.getFrameAtTime(
                                1_000_000L,
                                MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                            ) ?: retriever.frameAtTime
                        if (frame != null) {
                            val baos = ByteArrayOutputStream(32 * 1024)
                            frame.compress(Bitmap.CompressFormat.JPEG, 82, baos)
                            frame.recycle()
                            val thumbBlob = VaultCryptoEngine.newEncryptedBlobFile(context, isThumb = true)
                            VaultCryptoEngine.encryptBytesToFile(baos.toByteArray(), thumbBlob, key)
                            thumbBlob.absolutePath
                        } else ""
                    }.getOrDefault("")
                } else ""

            PlaintextMediaProbe(
                durationSeconds = durationSec,
                qualityTag = qualityTag,
                encryptedThumbPath = encryptedThumb,
            )
        } catch (_: Throwable) {
            PlaintextMediaProbe()
        } finally {
            runCatching { retriever.release() }
        }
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
                (fallbackSourceUri != null &&
                    runCatching {
                        retriever.setDataSource(context, fallbackSourceUri)
                        true
                    }.getOrDefault(false)) ||
                    runCatching {
                        retriever.setDataSource(VaultMediaDataSource(encryptedBlobFile, key))
                        true
                    }.getOrDefault(false)
            if (!dataSourceReady) return null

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

    private suspend fun cleanupDuplicateNonVaultedRecords(
        localPath: String?,
        uriString: String,
        mediaStoreUriString: String? = null,
    ) {
        val cleanPath = localPath?.takeIf { it.isNotBlank() }
        val canonicalPath =
            cleanPath?.let { p -> runCatching { File(p).canonicalPath }.getOrNull() }
        val candidateRefs =
            listOfNotNull(
                cleanPath,
                canonicalPath,
                uriString.takeIf { it.isNotBlank() },
                mediaStoreUriString?.takeIf { it.isNotBlank() },
            ).toSet()
        if (candidateRefs.isEmpty()) return
        val duplicates =
            DatabaseUtil.getAllDownloadRecords().filter { record ->
                if (record.isVaulted) return@filter false
                val recCanonical =
                    if (record.videoPath.startsWith("/")) {
                        runCatching { File(record.videoPath).canonicalPath }.getOrNull()
                    } else null
                record.videoPath in candidateRefs || (recCanonical != null && recCanonical in candidateRefs)
            }
        if (duplicates.isNotEmpty()) {
            DatabaseUtil.deleteInfoList(duplicates, deleteFile = false)
        }
    }

    private fun resolveUriSource(
        context: Context,
        uri: Uri,
        category: MediaItemCategory,
    ): ResolvedUriSource {
        val scheme = uri.scheme?.lowercase(Locale.US)
        if (scheme == "file") {
            val localPath = uri.path
            val msUri = localPath?.let { findMediaStoreUriByPath(context, it, category) }
            return ResolvedUriSource(localPath = localPath, mediaStoreUri = msUri)
        }

        var displayName: String? = null
        var sizeBytes = -1L
        var dataPath: String? = null
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE, "_data"),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0) displayName = cursor.getString(nameIdx)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIdx >= 0) sizeBytes = cursor.getLong(sizeIdx)
                    val dataIdx = cursor.getColumnIndex("_data")
                    if (dataIdx >= 0) dataPath = cursor.getString(dataIdx)
                }
            }
        }.onFailure {
            runCatching {
                context.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIdx >= 0) displayName = cursor.getString(nameIdx)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (sizeIdx >= 0) sizeBytes = cursor.getLong(sizeIdx)
                    }
                }
            }
        }

        var localPath: String? = dataPath?.takeIf { it.startsWith("/") }
        if (localPath == null && uri.authority == "com.android.externalstorage.documents") {
            val docId = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull().orEmpty()
            if (docId.startsWith("primary:", ignoreCase = true)) {
                val rel = docId.substringAfter(':')
                localPath = File(Environment.getExternalStorageDirectory(), rel).absolutePath
            }
        }
        if (localPath == null && uri.authority == "com.android.providers.downloads.documents") {
            val docId = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull().orEmpty()
            if (docId.startsWith("raw:", ignoreCase = true)) {
                localPath = docId.removePrefix("raw:")
            }
        }

        var mediaStoreUri = resolveDeletableMediaStoreUri(context, uri)
        if (mediaStoreUri == null && !localPath.isNullOrBlank()) {
            mediaStoreUri = findMediaStoreUriByPath(context, localPath!!, category)
        }
        if (mediaStoreUri == null && !displayName.isNullOrBlank() && sizeBytes > 0L) {
            mediaStoreUri = findUniqueMediaStoreUriByNameAndSize(context, displayName!!, sizeBytes, category)
        }
        if (localPath == null && mediaStoreUri != null) {
            localPath =
                runCatching {
                    context.contentResolver.query(
                        mediaStoreUri,
                        arrayOf("_data"),
                        null,
                        null,
                        null,
                    )?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val idx = cursor.getColumnIndex("_data")
                            if (idx >= 0) cursor.getString(idx) else null
                        } else {
                            null
                        }
                    }
                }.getOrNull()
        }

        return ResolvedUriSource(
            localPath = localPath,
            mediaStoreUri = mediaStoreUri,
            displayName = displayName,
            sizeBytes = sizeBytes,
            mimeType = runCatching { context.contentResolver.getType(uri) }.getOrNull(),
        )
    }

    private fun deleteSourceDirectly(
        context: Context,
        uri: Uri,
        source: ResolvedUriSource,
    ): Boolean {
        val scheme = uri.scheme?.lowercase(Locale.US)
        if (scheme == "file") {
            val path = uri.path ?: return false
            val file = File(path)
            val deleted = !file.exists() || runCatching { file.delete() }.getOrDefault(false)
            if (deleted && !file.exists()) {
                MediaScannerConnection.scanFile(context, arrayOf(path), null, null)
                return true
            }
            return false
        }

        val deletedDoc =
            runCatching {
                    val doc = DocumentFile.fromSingleUri(context, uri)
                    doc != null && doc.canWrite() && doc.delete()
                }
                .getOrDefault(false)
        if (deletedDoc) {
            source.localPath?.let { MediaScannerConnection.scanFile(context, arrayOf(it), null, null) }
            return true
        }

        val deletedResolver =
            runCatching { context.contentResolver.delete(uri, null, null) > 0 }.getOrDefault(false)
        if (deletedResolver) {
            source.localPath?.let { MediaScannerConnection.scanFile(context, arrayOf(it), null, null) }
            return true
        }

        val localPath = source.localPath
        if (!localPath.isNullOrBlank()) {
            val localFile = File(localPath)
            val deletedFile =
                runCatching { localFile.exists() && localFile.delete() && !localFile.exists() }
                    .getOrDefault(false)
            if (deletedFile) {
                MediaScannerConnection.scanFile(context, arrayOf(localPath), null, null)
                return true
            }
        }

        val msUri = source.mediaStoreUri
        if (msUri != null && msUri != uri) {
            val deletedMs =
                runCatching { context.contentResolver.delete(msUri, null, null) > 0 }.getOrDefault(false)
            if (deletedMs) {
                localPath?.let { MediaScannerConnection.scanFile(context, arrayOf(it), null, null) }
                return true
            }
        }

        return false
    }

    private fun deleteUriDirectly(context: Context, uri: Uri): Boolean {
        val scheme = uri.scheme?.lowercase(Locale.US)
        if (scheme == "file") {
            val path = uri.path ?: return false
            val file = File(path)
            val deleted = !file.exists() || runCatching { file.delete() }.getOrDefault(false)
            if (deleted && !file.exists()) {
                MediaScannerConnection.scanFile(context, arrayOf(path), null, null)
                return true
            }
            return false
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
                            "document" -> MediaStore.Files.getContentUri("external")
                            else -> null
                        }
                    if (base != null) return ContentUris.withAppendedId(base, id)
                }
            }
        }
        if (uri.authority == "com.android.providers.downloads.documents" &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        ) {
            val docId = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull().orEmpty()
            val cleanId = docId.removePrefix("msf:").toLongOrNull()
            if (cleanId != null) {
                return ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cleanId)
            }
        }
        return null
    }

    private fun mediaStoreBasesForCategory(category: MediaItemCategory): List<Uri> =
        when (category) {
            MediaItemCategory.Picture ->
                listOf(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, MediaStore.Files.getContentUri("external"))
            MediaItemCategory.Video ->
                listOf(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, MediaStore.Files.getContentUri("external"))
            MediaItemCategory.Music ->
                listOf(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, MediaStore.Files.getContentUri("external"))
        }

    private fun findMediaStoreUriByPath(
        context: Context,
        localPath: String,
        category: MediaItemCategory,
    ): Uri? {
        for (base in mediaStoreBasesForCategory(category)) {
            val hit =
                runCatching {
                    context.contentResolver.query(
                        base,
                        arrayOf(MediaStore.MediaColumns._ID),
                        "${MediaStore.MediaColumns.DATA} = ?",
                        arrayOf(localPath),
                        null,
                    )?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val id = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID))
                            ContentUris.withAppendedId(base, id)
                        } else {
                            null
                        }
                    }
                }.getOrNull()
            if (hit != null) return hit
        }
        return null
    }

    private fun findUniqueMediaStoreUriByNameAndSize(
        context: Context,
        displayName: String,
        sizeBytes: Long,
        category: MediaItemCategory,
    ): Uri? {
        for (base in mediaStoreBasesForCategory(category)) {
            val match =
                runCatching {
                    context.contentResolver.query(
                        base,
                        arrayOf(MediaStore.MediaColumns._ID),
                        "${MediaStore.MediaColumns.DISPLAY_NAME} = ? AND ${MediaStore.MediaColumns.SIZE} = ?",
                        arrayOf(displayName, sizeBytes.toString()),
                        null,
                    )?.use { cursor ->
                        if (cursor.count == 1 && cursor.moveToFirst()) {
                            val id = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID))
                            ContentUris.withAppendedId(base, id)
                        } else {
                            null
                        }
                    }
                }.getOrNull()
            if (match != null) return match
        }
        return null
    }

    private fun runFfmpegCommand(
        ffmpegBin: File,
        ldLibraryPath: String,
        durationUs: Long,
        args: List<String>,
        onProgress: (Float) -> Unit,
    ): Pair<Int, String> {
        val process =
            ProcessBuilder(listOf(ffmpegBin.absolutePath) + args)
                .apply {
                    environment()["LD_LIBRARY_PATH"] = ldLibraryPath
                    redirectErrorStream(true)
                }
                .start()
        val tail = ArrayDeque<String>()
        process.inputStream.bufferedReader().use { reader ->
            var line: String?
            while (reader.readLine().also { line = it } != null) {
                val current = line ?: continue
                if (current.startsWith("out_time_us=") && durationUs > 0L) {
                    val outUs = current.substringAfter('=').trim().toLongOrNull()
                    if (outUs != null && outUs > 0L) {
                        val frac = (outUs.toFloat() / durationUs.toFloat()).coerceIn(0.02f, 0.98f)
                        onProgress(frac)
                    }
                } else if (current == "progress=end") {
                    onProgress(0.99f)
                } else if (current.isNotBlank() && !current.contains('=')) {
                    if (tail.size >= 6) tail.removeFirst()
                    tail.addLast(current.take(180))
                }
            }
        }
        return process.waitFor() to tail.joinToString(" | ")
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
                MediaItemCategory.Picture -> File(App.imageDownloadDir)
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

    fun uniqueFile(dir: File, baseName: String, extension: String): File {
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

    fun sanitizeFileName(raw: String): String =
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
