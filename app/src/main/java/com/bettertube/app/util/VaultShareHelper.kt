package com.bettertube.app.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.IntentCompat
import java.util.Locale

data class VaultShareImportResult(
    val lockedCount: Int,
    val primaryCategory: MediaItemCategory,
    val pendingDeleteUris: List<Uri> = emptyList(),
    val importedRecordIds: List<Int> = emptyList(),
    val unresolvedUris: List<Uri> = emptyList(),
    val resolvedOriginalPaths: List<String> = emptyList(),
    val deletedDirectlyCount: Int = 0,
)

object VaultShareHelper {
    private val imageExtensions =
        setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "avif")
    private val audioExtensions =
        setOf("mp3", "m4a", "opus", "aac", "flac", "wav", "ogg", "wma", "amr", "mid")
    private val videoExtensions =
        setOf("mp4", "mkv", "webm", "mov", "avi", "flv", "3gp", "m4v", "ts")

    fun extractSharedMediaUris(intent: Intent?): List<Uri> {
        if (intent == null) return emptyList()
        val action = intent.action
        if (action != Intent.ACTION_SEND && action != Intent.ACTION_SEND_MULTIPLE) {
            return emptyList()
        }

        val collected = LinkedHashMap<String, Uri>()

        fun addUri(uri: Uri?) {
            if (uri != null) {
                collected.putIfAbsent(uri.toString(), uri)
            }
        }

        if (action == Intent.ACTION_SEND) {
            addUri(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
        } else {
            IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                ?.forEach(::addUri)
        }

        val clipData = intent.clipData
        if (clipData != null) {
            for (index in 0 until clipData.itemCount) {
                addUri(clipData.getItemAt(index).uri)
            }
        }

        return collected.values.toList()
    }

    fun resolveCategory(
        context: Context,
        uri: Uri,
        intentMimeType: String? = null,
    ): MediaItemCategory = resolveCategoryOrNull(context, uri, intentMimeType) ?: MediaItemCategory.Video

    fun resolveCategoryOrNull(
        context: Context,
        uri: Uri,
        intentMimeType: String? = null,
    ): MediaItemCategory? {
        val resolverMime =
            runCatching { context.contentResolver.getType(uri) }
                .getOrNull()
                ?.trim()
                ?.lowercase(Locale.US)
        categoryFromMime(resolverMime)?.let { return it }

        val extension = extractUriExtension(context, uri)
        categoryFromExtension(extension)?.let { return it }

        categoryFromMime(intentMimeType?.trim()?.lowercase(Locale.US))?.let { return it }

        return null
    }

    fun categoryFromMime(mimeType: String?): MediaItemCategory? {
        val normalized = mimeType?.trim()?.lowercase(Locale.US).orEmpty()
        return when {
            normalized.startsWith("image/") -> MediaItemCategory.Picture
            normalized.startsWith("audio/") -> MediaItemCategory.Music
            normalized.startsWith("video/") -> MediaItemCategory.Video
            else -> null
        }
    }

    fun categoryFromExtension(extension: String): MediaItemCategory? {
        val normalized = extension.trim().lowercase(Locale.US)
        return when {
            normalized in imageExtensions -> MediaItemCategory.Picture
            normalized in audioExtensions -> MediaItemCategory.Music
            normalized in videoExtensions -> MediaItemCategory.Video
            else -> null
        }
    }

    suspend fun importSharedMediaToVault(
        context: Context,
        intent: Intent?,
    ): VaultShareImportResult {
        val uris = extractSharedMediaUris(intent)
        if (uris.isEmpty()) {
            return VaultShareImportResult(lockedCount = 0, primaryCategory = MediaItemCategory.Video)
        }

        val grouped = LinkedHashMap<MediaItemCategory, MutableList<Uri>>()
        uris.forEach { uri ->
            val category = resolveCategoryOrNull(context, uri, intent?.type) ?: return@forEach
            grouped.getOrPut(category) { mutableListOf() }.add(uri)
        }

        if (grouped.isEmpty()) {
            return VaultShareImportResult(lockedCount = 0, primaryCategory = MediaItemCategory.Video)
        }

        var totalLocked = 0
        var totalDeletedDirectly = 0
        var bestCategory: MediaItemCategory? = null
        var bestCount = -1
        val allPendingDeletes = mutableListOf<Uri>()
        val allImportedIds = mutableListOf<Int>()
        val allUnresolvedUris = mutableListOf<Uri>()
        val allResolvedOriginalPaths = mutableListOf<String>()

        grouped.forEach { (category, groupUris) ->
            val outcome =
                MediaLibraryActions.importMediaIntoVault(
                    context = context,
                    uris = groupUris,
                    category = category,
                    syncIndexAtEnd = false,
                )
            val imported = outcome.importedCount
            totalLocked += imported
            totalDeletedDirectly += outcome.deletedDirectlyCount
            allPendingDeletes += outcome.pendingDeleteUris
            allImportedIds += outcome.importedRecordIds
            allUnresolvedUris += outcome.unresolvedUris
            allResolvedOriginalPaths += outcome.resolvedOriginalPaths
            if (imported > bestCount) {
                bestCount = imported
                bestCategory = category
            }
        }
        if (totalLocked > 0) {
            VaultCryptoEngine.syncVaultIndexAndScheduleMirror(context)
        }

        val fallbackCategory = grouped.keys.firstOrNull() ?: MediaItemCategory.Video
        return VaultShareImportResult(
            lockedCount = totalLocked,
            primaryCategory = if (totalLocked > 0) bestCategory ?: fallbackCategory else fallbackCategory,
            pendingDeleteUris = allPendingDeletes.distinctBy { it.toString() },
            importedRecordIds = allImportedIds,
            unresolvedUris = allUnresolvedUris.distinctBy { it.toString() },
            resolvedOriginalPaths = allResolvedOriginalPaths.distinct(),
            deletedDirectlyCount = totalDeletedDirectly,
        )
    }

    private fun extractUriExtension(context: Context, uri: Uri): String {
        val displayName =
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
        val fromName = displayName?.substringAfterLast('.', "").orEmpty()
        if (fromName.isNotBlank()) return fromName.lowercase(Locale.US)
        return uri.lastPathSegment
            ?.substringBefore('?')
            ?.substringAfterLast('.', "")
            ?.lowercase(Locale.US)
            .orEmpty()
    }
}
