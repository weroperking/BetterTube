package com.bettertube.app.util

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import com.bettertube.app.App
import com.bettertube.app.database.objects.DownloadedVideoInfo
import com.bettertube.app.util.FileUtil.createEmptyFile
import com.bettertube.app.util.PreferenceUtil.getString
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class RestoreScanResult(
    val scannedCount: Int,
    val restoredCount: Int,
    val skippedDuplicates: Int,
)

internal data class DiscoveredMediaEntry(
    val parentKey: String,
    val fileName: String,
    val stemLower: String,
    val extensionLower: String,
    val pathOrUri: String,
    val fileSizeBytes: Long,
    val isLocalFile: Boolean,
)

object MediaLibraryRestoreUtil {
    private val scanMutex = Mutex()

    private val videoExtensions = setOf("mp4", "mkv", "webm", "mov", "avi", "flv", "3gp", "m4v", "ts")
    private val audioExtensions = setOf("mp3", "m4a", "opus", "aac", "flac", "wav", "ogg", "wma")
    private val imageExtensions = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "avif")
    private val subtitleExtensions = setOf("srt", "vtt", "ass", "ssa", "lrc", "ttml", "json3")
    private val tempSuffixes = listOf(".part", ".ytdl", ".temp", ".tmp", ".crdownload")

    internal fun isSupportedMediaFileName(name: String): Boolean {
        val trimmed = name.trim()
        if (trimmed.isEmpty() || trimmed.startsWith(".")) return false
        val lower = trimmed.lowercase(Locale.US)
        if (lower == ".nomedia") return false
        if (tempSuffixes.any { lower.endsWith(it) }) return false
        val ext = lower.substringAfterLast('.', "")
        if (ext in subtitleExtensions) return false
        return ext in videoExtensions || ext in audioExtensions || ext in imageExtensions
    }

    internal fun isSubtitleFileName(name: String): Boolean {
        val trimmed = name.trim()
        if (trimmed.isEmpty() || trimmed.startsWith(".")) return false
        val ext = trimmed.substringAfterLast('.', "").lowercase(Locale.US)
        return ext in subtitleExtensions
    }

    internal fun buildDedupeKeys(existing: List<DownloadedVideoInfo>): Pair<HashSet<String>, HashSet<Pair<String, Long>>> {
        val paths = HashSet<String>(existing.size * 3)
        val nameSizePairs = HashSet<Pair<String, Long>>(existing.size * 2)
        existing.forEach { info ->
            if (info.videoPath.isNotBlank()) {
                paths += info.videoPath
                if (!info.videoPath.startsWith("content://")) {
                    runCatching { File(info.videoPath).canonicalPath }.getOrNull()?.let { paths += it }
                }
            }
            if (!info.isTrashed && info.originalPath.isNotBlank()) {
                paths += info.originalPath
                if (!info.originalPath.startsWith("content://")) {
                    runCatching { File(info.originalPath).canonicalPath }.getOrNull()?.let { paths += it }
                }
            }
            if (!info.isTrashed) {
                val pathName = extractFileName(info.videoPath)
                if (pathName.isNotBlank() && info.fileSizeBytes > 0L) {
                    nameSizePairs += pathName.lowercase(Locale.US) to info.fileSizeBytes
                }
                if (info.videoTitle.isNotBlank() && info.fileSizeBytes > 0L) {
                    val ext = extractExtension(info.videoPath).ifBlank {
                        extractExtension(pathName)
                    }
                    if (ext.isNotBlank()) {
                        nameSizePairs += "${info.videoTitle.lowercase(Locale.US)}.$ext" to info.fileSizeBytes
                    }
                }
            }
        }
        return paths to nameSizePairs
    }

    internal fun filterAndAttachSidecars(
        discovered: List<DiscoveredMediaEntry>,
        subtitleEntriesByParent: Map<String, List<String>>,
    ): List<Pair<DiscoveredMediaEntry, Pair<String?, Boolean>>> {
        val avByParentAndStem = HashMap<Pair<String, String>, DiscoveredMediaEntry>()
        val sidecarImagesByParentAndStem = HashMap<Pair<String, String>, DiscoveredMediaEntry>()
        val results = mutableListOf<Pair<DiscoveredMediaEntry, Pair<String?, Boolean>>>()

        discovered.forEach { entry ->
            if (entry.extensionLower in videoExtensions || entry.extensionLower in audioExtensions) {
                avByParentAndStem.putIfAbsent(entry.parentKey to entry.stemLower, entry)
            }
        }

        discovered.forEach { entry ->
            if (entry.extensionLower in imageExtensions) {
                val key = entry.parentKey to entry.stemLower
                if (avByParentAndStem.containsKey(key)) {
                    sidecarImagesByParentAndStem.putIfAbsent(key, entry)
                }
            }
        }

        discovered.forEach { entry ->
            val key = entry.parentKey to entry.stemLower
            if (entry.extensionLower in imageExtensions && sidecarImagesByParentAndStem[key] === entry) {
                return@forEach
            }
            val sidecarThumb =
                when {
                    entry.extensionLower in imageExtensions -> entry.pathOrUri
                    else -> sidecarImagesByParentAndStem[key]?.pathOrUri
                }
            val hasSubs =
                subtitleEntriesByParent[entry.parentKey]?.any { subName ->
                    val subLower = subName.lowercase(Locale.US)
                    subLower.startsWith("${entry.stemLower}.") || subLower == entry.stemLower
                } == true
            results += entry to (sidecarThumb to hasSubs)
        }
        return results
    }

    suspend fun scanAndRestoreExistingMedia(context: Context): RestoreScanResult =
        withContext(Dispatchers.IO) {
            scanMutex.withLock {
                runCatching { DatabaseUtil.deduplicateActiveLibraryRecords() }
                val discovered = mutableListOf<DiscoveredMediaEntry>()
                val subtitlesByParent = HashMap<String, MutableList<String>>()
                val seenCandidatePaths = HashSet<String>()

                collectLocalDirectoryEntries(
                    context = context,
                    discovered = discovered,
                    subtitlesByParent = subtitlesByParent,
                    seenCandidatePaths = seenCandidatePaths,
                )

                collectMediaStoreEntries(
                    context = context,
                    discovered = discovered,
                    seenCandidatePaths = seenCandidatePaths,
                )

                val treeUris =
                    buildSet {
                        DOWNLOAD_TREE_URI.getString().takeIf { it.isNotBlank() }?.let(::add)
                        SDCARD_URI.getString().takeIf { it.isNotBlank() }?.let(::add)
                        addAll(PreferenceUtil.getRestoredTreeUris())
                    }
                treeUris.forEach { rawUri ->
                    runCatching { Uri.parse(rawUri) }.getOrNull()?.let { uri ->
                        collectDocumentTreeEntries(
                            context = context,
                            treeUri = uri,
                            discovered = discovered,
                            subtitlesByParent = subtitlesByParent,
                            seenCandidatePaths = seenCandidatePaths,
                        )
                    }
                }

                persistDiscoveredEntries(context, discovered, subtitlesByParent)
            }
        }

    suspend fun restoreFromTreeUri(context: Context, treeUri: Uri): RestoreScanResult =
        withContext(Dispatchers.IO) {
            scanMutex.withLock {
                runCatching { DatabaseUtil.deduplicateActiveLibraryRecords() }
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        treeUri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or
                            Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                    )
                }.onFailure {
                    runCatching {
                        context.contentResolver.takePersistableUriPermission(
                            treeUri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION,
                        )
                    }
                }
                PreferenceUtil.addRestoredTreeUri(treeUri.toString())

                val discovered = mutableListOf<DiscoveredMediaEntry>()
                val subtitlesByParent = HashMap<String, MutableList<String>>()
                val seenCandidatePaths = HashSet<String>()

                collectDocumentTreeEntries(
                    context = context,
                    treeUri = treeUri,
                    discovered = discovered,
                    subtitlesByParent = subtitlesByParent,
                    seenCandidatePaths = seenCandidatePaths,
                )

                persistDiscoveredEntries(context, discovered, subtitlesByParent)
            }
        }

    private suspend fun persistDiscoveredEntries(
        context: Context,
        discovered: List<DiscoveredMediaEntry>,
        subtitlesByParent: Map<String, List<String>>,
    ): RestoreScanResult {
        if (discovered.isEmpty()) {
            return RestoreScanResult(scannedCount = 0, restoredCount = 0, skippedDuplicates = 0)
        }
        val existingRecords = DatabaseUtil.getAllDownloadRecords()
        val (existingPaths, existingNameSizePairs) = buildDedupeKeys(existingRecords)

        val thumbsDir =
            File(context.filesDir, "restored_thumbs").apply {
                mkdirs()
                createEmptyFile(".nomedia")
            }

        val candidates = filterAndAttachSidecars(discovered, subtitlesByParent)
        var restored = 0
        var skipped = 0

        candidates.forEach { (entry, sidecarPair) ->
            val (sidecarThumb, hasSubtitles) = sidecarPair
            val nameSizeKey = entry.fileName.lowercase(Locale.US) to entry.fileSizeBytes
            if (
                existingPaths.contains(entry.pathOrUri) ||
                    (entry.fileSizeBytes > 0L && existingNameSizePairs.contains(nameSizeKey))
            ) {
                skipped++
                return@forEach
            }

            val isVideo = entry.extensionLower in videoExtensions
            val isAudio = entry.extensionLower in audioExtensions
            val baseTitle = entry.fileName.substringBeforeLast('.', entry.fileName).ifBlank { entry.fileName }
            val probeInfo =
                DownloadedVideoInfo(
                    id = 0,
                    videoTitle = baseTitle,
                    videoAuthor = "",
                    videoUrl = "",
                    thumbnailUrl = sidecarThumb.orEmpty(),
                    videoPath = entry.pathOrUri,
                    extractor = "Local",
                    durationSeconds = 0,
                    fileSizeBytes = entry.fileSizeBytes,
                    qualityTag = if (isAudio) entry.extensionLower.uppercase(Locale.US) else "",
                    hasSubtitles = hasSubtitles,
                )
            val meta = MediaLibraryActions.extractLocalMediaMetadata(context, probeInfo)
            val resolvedThumb =
                when {
                    !sidecarThumb.isNullOrBlank() -> sidecarThumb
                    isVideo -> extractLocalVideoThumb(context, entry.pathOrUri, baseTitle, thumbsDir).orEmpty()
                    else -> ""
                }

            val finalInfo =
                probeInfo.copy(
                    thumbnailUrl = resolvedThumb,
                    durationSeconds = meta.durationSeconds,
                    fileSizeBytes = meta.fileSizeBytes.takeIf { it > 0L } ?: entry.fileSizeBytes,
                    qualityTag = meta.qualityTag.ifBlank { probeInfo.qualityTag },
                    hasSubtitles = hasSubtitles || meta.hasSubtitles,
                )

            DatabaseUtil.insertInfoReturning(finalInfo)
            existingPaths += entry.pathOrUri
            if (finalInfo.fileSizeBytes > 0L) {
                existingNameSizePairs += entry.fileName.lowercase(Locale.US) to finalInfo.fileSizeBytes
            }
            restored++
        }

        return RestoreScanResult(
            scannedCount = candidates.size,
            restoredCount = restored,
            skippedDuplicates = skipped,
        )
    }

    private fun collectLocalDirectoryEntries(
        context: Context,
        discovered: MutableList<DiscoveredMediaEntry>,
        subtitlesByParent: MutableMap<String, MutableList<String>>,
        seenCandidatePaths: MutableSet<String>,
    ) {
        val privateRoot = runCatching { context.filesDir.canonicalPath }.getOrNull().orEmpty()
        val candidateRoots =
            listOfNotNull(
                FileUtil.getBetterTubeRootDirectory(ensureExists = false),
                FileUtil.getBetterTubeVideosDirectory(ensureExists = false),
                FileUtil.getBetterTubeAudiosDirectory(ensureExists = false),
                FileUtil.getBetterTubeImagesDirectory(ensureExists = false),
                FileUtil.getLegacyBetterTubeRootDirectory(),
                runCatching { App.videoDownloadDir }.getOrNull()?.takeIf { it.isNotBlank() }?.let(::File),
                runCatching { App.audioDownloadDir }.getOrNull()?.takeIf { it.isNotBlank() }?.let(::File),
                runCatching { App.imageDownloadDir }.getOrNull()?.takeIf { it.isNotBlank() }?.let(::File),
                File(
                    context.getExternalFilesDir(null) ?: context.filesDir,
                    FileUtil.BETTERTUBE_ROOT_FOLDER,
                ),
                File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "BetterTube",
                ),
                File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
                    "BetterTube",
                ),
                File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),
                    "BetterTube",
                ),
                File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                    "BetterTube",
                ),
            )

        val visitedCanonicalDirs = HashSet<String>()
        candidateRoots.forEach { root ->
            val canonical = runCatching { root.canonicalPath }.getOrNull() ?: return@forEach
            if (privateRoot.isNotBlank() && canonical.startsWith(privateRoot)) return@forEach
            if (!visitedCanonicalDirs.add(canonical)) return@forEach
            if (!root.exists() || !root.isDirectory || !root.canRead()) return@forEach

            root.walkTopDown()
                .onEnter { dir ->
                    val name = dir.name
                    !name.startsWith(".") &&
                        !name.equals(FileUtil.BETTERTUBE_VAULT_MIRROR_MEDIASTORE_FOLDER, ignoreCase = true) &&
                        !name.equals("tmp", ignoreCase = true) &&
                        dir.canRead()
                }
                .filter { it.isFile && it.canRead() && it.length() > 0L }
                .forEach { file ->
                    val abs = file.absolutePath
                    val parentKey = file.parentFile?.absolutePath ?: canonical
                    if (isSubtitleFileName(file.name)) {
                        subtitlesByParent.getOrPut(parentKey) { mutableListOf() }.add(file.name)
                        val parentDir = file.parentFile
                        if (
                            parentDir != null &&
                                parentDir.name.equals(FileUtil.BETTERTUBE_SUBTITLES_FOLDER, ignoreCase = true)
                        ) {
                            parentDir.parentFile?.absolutePath?.let { mediaParentKey ->
                                subtitlesByParent.getOrPut(mediaParentKey) { mutableListOf() }.add(file.name)
                            }
                        }
                        return@forEach
                    }
                    if (!isSupportedMediaFileName(file.name)) return@forEach
                    if (!seenCandidatePaths.add(abs)) return@forEach

                    val ext = file.extension.lowercase(Locale.US)
                    discovered +=
                        DiscoveredMediaEntry(
                            parentKey = parentKey,
                            fileName = file.name,
                            stemLower = file.nameWithoutExtension.lowercase(Locale.US),
                            extensionLower = ext,
                            pathOrUri = abs,
                            fileSizeBytes = file.length(),
                            isLocalFile = true,
                        )
                }
        }
    }

    private fun collectDocumentTreeEntries(
        context: Context,
        treeUri: Uri,
        discovered: MutableList<DiscoveredMediaEntry>,
        subtitlesByParent: MutableMap<String, MutableList<String>>,
        seenCandidatePaths: MutableSet<String>,
    ) {
        val rootDoc = runCatching { DocumentFile.fromTreeUri(context, treeUri) }.getOrNull() ?: return
        if (!rootDoc.exists() || !rootDoc.canRead()) return
        val stack = ArrayDeque<Pair<String, DocumentFile>>()
        stack.add(treeUri.toString() to rootDoc)
        var visitedDirs = 0

        while (stack.isNotEmpty() && visitedDirs < 64) {
            val (parentKey, dir) = stack.removeFirst()
            visitedDirs++
            val children = runCatching { dir.listFiles() }.getOrNull() ?: continue
            children.forEach { child ->
                val name = child.name.orEmpty()
                if (
                    name.startsWith(".") ||
                        name.equals(FileUtil.BETTERTUBE_VAULT_MIRROR_MEDIASTORE_FOLDER, ignoreCase = true) ||
                        name.equals("tmp", ignoreCase = true)
                ) {
                    return@forEach
                }
                if (child.isDirectory) {
                    stack.add((parentKey + "/" + name) to child)
                    return@forEach
                }
                if (!child.isFile) return@forEach
                if (isSubtitleFileName(name)) {
                    subtitlesByParent.getOrPut(parentKey) { mutableListOf() }.add(name)
                    if (parentKey.endsWith("/${FileUtil.BETTERTUBE_SUBTITLES_FOLDER}", ignoreCase = true)) {
                        val grandParentKey = parentKey.substringBeforeLast('/')
                        if (grandParentKey.isNotBlank()) {
                            subtitlesByParent.getOrPut(grandParentKey) { mutableListOf() }.add(name)
                        }
                    }
                    return@forEach
                }
                if (!isSupportedMediaFileName(name)) return@forEach
                val size = child.length().coerceAtLeast(0L)
                if (size <= 0L) return@forEach
                val uriStr = child.uri.toString()
                if (!seenCandidatePaths.add(uriStr)) return@forEach
                val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
                discovered +=
                    DiscoveredMediaEntry(
                        parentKey = parentKey,
                        fileName = name,
                        stemLower = name.substringBeforeLast('.', name).lowercase(Locale.US),
                        extensionLower = ext,
                        pathOrUri = uriStr,
                        fileSizeBytes = size,
                        isLocalFile = false,
                    )
            }
        }
    }

    private fun collectMediaStoreEntries(
        context: Context,
        discovered: MutableList<DiscoveredMediaEntry>,
        seenCandidatePaths: MutableSet<String>,
    ) {
        val uris =
            buildList {
                add(MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
                add(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI)
                add(MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    add(MediaStore.Downloads.EXTERNAL_CONTENT_URI)
                }
            }

        uris.forEach { collectionUri ->
            runCatching {
                val useRelativePath = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                val projection =
                    buildList {
                        add(MediaStore.MediaColumns._ID)
                        add(MediaStore.MediaColumns.DISPLAY_NAME)
                        add(MediaStore.MediaColumns.SIZE)
                        add(MediaStore.MediaColumns.DATA)
                        if (useRelativePath) add(MediaStore.MediaColumns.RELATIVE_PATH)
                    }.toTypedArray()

                val selection =
                    if (useRelativePath) {
                        "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? OR ${MediaStore.MediaColumns.DATA} LIKE ?"
                    } else {
                        "${MediaStore.MediaColumns.DATA} LIKE ?"
                    }
                val args =
                    if (useRelativePath) {
                        arrayOf("%BetterTube%", "%BetterTube%")
                    } else {
                        arrayOf("%BetterTube%")
                    }

                context.contentResolver.query(collectionUri, projection, selection, args, null)?.use { cursor ->
                    val idIdx = cursor.getColumnIndex(MediaStore.MediaColumns._ID)
                    val nameIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
                    val dataIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                    val relIdx =
                        if (useRelativePath) cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                        else -1

                    while (cursor.moveToNext()) {
                        if (idIdx < 0) continue
                        val id = cursor.getLong(idIdx)
                        val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                        if (!isSupportedMediaFileName(name)) continue
                        val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L
                        if (size <= 0L) continue
                        val dataPath = if (dataIdx >= 0) cursor.getString(dataIdx).orEmpty() else ""
                        val relPath = if (relIdx >= 0) cursor.getString(relIdx).orEmpty() else ""
                        if (isExcludedMirrorPath(relPath) || isExcludedMirrorPath(dataPath)) continue

                        val localFile = dataPath.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.exists() && it.canRead() }
                        val itemUri = ContentUris.withAppendedId(collectionUri, id)
                        val canOpenStream =
                            localFile != null ||
                                runCatching {
                                    context.contentResolver.openInputStream(itemUri)?.use { true } ?: false
                                }.getOrDefault(false)
                        if (!canOpenStream) continue

                        val resolvedPathOrUri = localFile?.absolutePath ?: itemUri.toString()
                        if (!seenCandidatePaths.add(resolvedPathOrUri)) continue
                        val parentKey =
                            localFile?.parentFile?.absolutePath
                                ?: relPath.ifBlank { collectionUri.toString() }
                        val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
                        discovered +=
                            DiscoveredMediaEntry(
                                parentKey = parentKey,
                                fileName = name,
                                stemLower = name.substringBeforeLast('.', name).lowercase(Locale.US),
                                extensionLower = ext,
                                pathOrUri = resolvedPathOrUri,
                                fileSizeBytes = localFile?.length() ?: size,
                                isLocalFile = localFile != null,
                            )
                    }
                }
            }
        }
    }

    private fun extractLocalVideoThumb(
        context: Context,
        pathOrUri: String,
        baseTitle: String,
        thumbsDir: File,
    ): String? {
        val safeName = baseTitle.replace(Regex("""[^A-Za-z0-9._-]"""), "_").take(80).ifBlank { "thumb" }
        val hashSuffix = (pathOrUri.hashCode().toUInt()).toString(16)
        val outFile = File(thumbsDir, "${safeName}_${hashSuffix}.jpg")
        if (outFile.exists() && outFile.length() > 0L) {
            return outFile.absolutePath
        }
        val retriever = MediaMetadataRetriever()
        return try {
            if (pathOrUri.startsWith("content://")) {
                retriever.setDataSource(context, Uri.parse(pathOrUri))
            } else {
                retriever.setDataSource(pathOrUri)
            }
            val frame =
                retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.frameAtTime
                    ?: return null
            FileOutputStream(outFile).use { out ->
                frame.compress(Bitmap.CompressFormat.JPEG, 80, out)
            }
            frame.recycle()
            outFile.absolutePath
        } catch (_: Throwable) {
            outFile.delete()
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun extractFileName(pathOrUri: String): String {
        if (pathOrUri.isBlank()) return ""
        return if (pathOrUri.startsWith("content://")) {
            runCatching { FileUtil.resolveDisplayFileName(pathOrUri) }.getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: Uri.parse(pathOrUri).lastPathSegment?.substringAfterLast('/').orEmpty()
        } else {
            File(pathOrUri).name
        }
    }

    private fun extractExtension(pathOrUri: String): String {
        val clean = pathOrUri.substringBefore('?').substringBefore('#')
        return clean.substringAfterLast('.', "").lowercase(Locale.US)
    }

    private fun isExcludedMirrorPath(path: String): Boolean {
        if (path.isBlank()) return false
        val normalized = path.replace('\\', '/')
        return normalized.contains("/.") ||
            normalized.split('/').any { seg ->
                seg.equals(FileUtil.BETTERTUBE_VAULT_MIRROR_FOLDER, ignoreCase = true) ||
                    seg.equals(FileUtil.BETTERTUBE_VAULT_MIRROR_MEDIASTORE_FOLDER, ignoreCase = true) ||
                    seg.equals("tmp", ignoreCase = true)
            }
    }
}
