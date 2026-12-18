package com.bettertube.app.ui.components.player

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import com.bettertube.app.R
import com.bettertube.app.database.objects.DownloadedVideoInfo
import com.bettertube.app.util.DatabaseUtil
import com.bettertube.app.util.FileUtil
import com.bettertube.app.util.MediaItemCategory
import com.bettertube.app.util.MediaLibraryActions
import com.bettertube.app.util.PreferenceUtil
import com.bettertube.app.util.PreferenceUtil.AppSettings
import com.tencent.mmkv.MMKV
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class VideoAspectMode(@StringRes val labelRes: Int) {
    Fit(R.string.player_aspect_fit),
    WideFill(R.string.player_aspect_fill),
    Ratio16x9(R.string.player_aspect_16_9),
    Ratio4x3(R.string.player_aspect_4_3);

    fun next(): VideoAspectMode =
        when (this) {
            Fit -> WideFill
            WideFill -> Ratio16x9
            Ratio16x9 -> Ratio4x3
            Ratio4x3 -> Fit
        }
}

enum class PlayerRepeatMode(@StringRes val labelRes: Int) {
    Off(R.string.player_repeat_off),
    One(R.string.player_repeat_one),
    All(R.string.player_repeat_all);

    fun next(): PlayerRepeatMode =
        when (this) {
            Off -> All
            All -> One
            One -> Off
        }
}

enum class SleepTimerPreset(val durationMinutes: Int, @StringRes val labelRes: Int) {
    Off(0, R.string.player_sleep_timer_off),
    Min15(15, R.string.player_sleep_timer_15),
    Min30(30, R.string.player_sleep_timer_30),
    Min45(45, R.string.player_sleep_timer_45),
    Min60(60, R.string.player_sleep_timer_60),
    EndOfTrack(-1, R.string.player_sleep_timer_end),
}

val AVAILABLE_PLAYBACK_SPEEDS = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)
val LARK_PLAYBACK_SPEEDS = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
val LARK_SLEEP_MINUTE_OPTIONS = listOf(10, 20, 30, 60)

object LarkPalette {
    val SheetBackground = Color(0xFF121214)
    val SheetSurface = Color(0xFF1C1C1F)
    val SheetBorder = Color(0xFF28282C)
    val AudioGradientTop = Color(0xFF1C120D)
    val AudioGradientBottom = Color(0xFF000000)
    val AudioGoldTitle = Color(0xFFF5A623)
    val AccentOrange = Color(0xFFFF5A00)
    val SoftOrange = Color(0xFFFF8A47)
    val DarkButtonBg = Color(0xFF161618)
    val DarkButtonBorder = Color(0xFF262629)
    val PowerSavingOverlay = Color(0xF5000000)
}

sealed interface GestureHudOverlay {
    data object None : GestureHudOverlay
    data class Volume(val percent: Int) : GestureHudOverlay
    data class Brightness(val percent: Int) : GestureHudOverlay
    data class Seek(val currentMs: Long, val targetMs: Long, val deltaSec: Int) : GestureHudOverlay
}

data class DoubleTapSeekFeedback(
    val isForward: Boolean,
    val token: Long = System.currentTimeMillis(),
)

object PlayerRuntimeBridge {
    fun isStoreReady(): Boolean =
        runCatching { !MMKV.getRootDir().isNullOrBlank() }.getOrDefault(false)

    fun currentSettings(): AppSettings =
        if (isStoreReady()) PreferenceUtil.AppSettingsStateFlow.value else AppSettings()

    fun isFavorite(mediaPath: String): Boolean =
        if (isStoreReady()) PreferenceUtil.isMediaFavorite(mediaPath) else false

    fun toggleFavorite(mediaPath: String): Boolean =
        if (isStoreReady()) PreferenceUtil.toggleFavoriteMedia(mediaPath) else false

    fun updateEqualizerEnabled(enabled: Boolean) {
        if (isStoreReady()) PreferenceUtil.modifyEqualizerEnabled(enabled)
    }

    fun updateEqualizerPreset(presetIndex: Int, customBands: List<Int>? = null) {
        if (isStoreReady()) PreferenceUtil.modifyEqualizerPreset(presetIndex, customBands)
    }

    fun updateSleepEndOfTrack(enabled: Boolean) {
        if (isStoreReady()) PreferenceUtil.modifySleepEndOfTrack(enabled)
    }

    fun recordPlaytime(isAudio: Boolean, deltaSeconds: Int, title: String, creator: String) {
        if (isStoreReady()) {
            PreferenceUtil.recordPlaytimeSeconds(isAudio, deltaSeconds.toLong(), title, creator)
        }
    }

    fun incrementSessions() {
        if (isStoreReady()) PreferenceUtil.incrementPlaytimeSessions()
    }

    suspend fun findMatchingRecord(mediaPath: String, idHint: String): DownloadedVideoInfo? =
        withContext(Dispatchers.IO) {
            if (!isStoreReady()) return@withContext null
            val numericId =
                idHint.removePrefix("play_").removePrefix("vault_").toIntOrNull()
            runCatching {
                    val all = DatabaseUtil.getAllDownloadRecords()
                    all.firstOrNull { numericId != null && it.id == numericId }
                        ?: all.firstOrNull { it.videoPath == mediaPath }
                }
                .getOrNull()
        }

    suspend fun renameMedia(
        context: Context,
        mediaPath: String,
        idHint: String,
        newName: String,
    ): Result<String> =
        withContext(Dispatchers.IO) {
            val trimmed = MediaLibraryActions.sanitizeFileName(newName)
            if (trimmed.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Blank file name"))
            }
            val dbItem = findMatchingRecord(mediaPath, idHint)
            if (dbItem != null) {
                return@withContext MediaLibraryActions.renameDownloadedItem(context, dbItem, trimmed)
                    .map { it.videoPath }
            }
            val file = File(mediaPath)
            if (file.exists()) {
                val ext = file.extension
                val parent = file.parentFile ?: return@withContext Result.failure(IllegalStateException("No parent"))
                val target = MediaLibraryActions.uniqueFile(parent, trimmed, ext)
                if (file.renameTo(target)) {
                    return@withContext Result.success(target.absolutePath)
                }
            }
            Result.failure(IllegalStateException("Unable to rename"))
        }

    suspend fun hideToVault(
        context: Context,
        mediaPath: String,
        idHint: String,
        title: String,
        category: MediaItemCategory,
    ): Result<Boolean> =
        withContext(Dispatchers.IO) {
            if (!isStoreReady()) return@withContext Result.failure(IllegalStateException("Vault unavailable"))
            val dbItem = findMatchingRecord(mediaPath, idHint)
            if (dbItem != null) {
                val outcome = MediaLibraryActions.moveItemToVault(context, dbItem)
                return@withContext Result.success(outcome.moved)
            }
            val synthetic =
                DownloadedVideoInfo(
                    id = 0,
                    videoTitle = title,
                    videoAuthor = "",
                    videoUrl = "",
                    thumbnailUrl = if (category == MediaItemCategory.Picture) mediaPath else "",
                    videoPath = mediaPath,
                    extractor = "Local",
                    durationSeconds = 0,
                    fileSizeBytes = File(mediaPath).takeIf { it.exists() }?.length() ?: 0L,
                    qualityTag = "",
                    hasSubtitles = false,
                )
            val outcome = MediaLibraryActions.moveItemToVault(context, synthetic)
            Result.success(outcome.moved)
        }

    suspend fun deleteToTrash(
        context: Context,
        mediaPath: String,
        idHint: String,
    ): Result<Boolean> =
        withContext(Dispatchers.IO) {
            val dbItem = findMatchingRecord(mediaPath, idHint)
            if (dbItem != null) {
                val count = MediaLibraryActions.moveItemsToTrash(context, listOf(dbItem))
                return@withContext Result.success(count > 0)
            }
            val deleted =
                if (mediaPath.startsWith("content://")) {
                    runCatching { context.contentResolver.delete(Uri.parse(mediaPath), null, null) > 0 }
                        .getOrDefault(false)
                } else {
                    FileUtil.deleteFile(mediaPath).getOrDefault(false)
                }
            Result.success(deleted)
        }

    suspend fun loadSidecarLyrics(mediaPath: String): String? =
        withContext(Dispatchers.IO) {
            if (mediaPath.startsWith("content://")) return@withContext null
            val mediaFile = File(mediaPath)
            val parent = mediaFile.parentFile ?: return@withContext null
            val base = mediaFile.nameWithoutExtension
            val candidate =
                listOf("lrc", "srt", "vtt", "txt").firstNotNullOfOrNull { ext ->
                    File(parent, "$base.$ext").takeIf { it.isFile && it.length() in 1L..512_000L }
                } ?: return@withContext null

            val raw = runCatching { candidate.readText() }.getOrNull() ?: return@withContext null
            val cleaned =
                raw.lineSequence()
                    .map { line ->
                        line.replace(Regex("\\[\\d{1,2}:\\d{2}(?:[.:]\\d{1,3})?\\]"), "").trim()
                    }
                    .filter { it.isNotBlank() && !it.all(Char::isDigit) && !it.contains("-->") }
                    .joinToString("\n")
                    .trim()
            cleaned.ifBlank { null }
        }

    suspend fun loadImageDimensionsLabel(context: Context, mediaPath: String): String? =
        withContext(Dispatchers.IO) {
            runCatching {
                    val file = File(mediaPath)
                    if (file.isFile) {
                        val size = MediaLibraryActions.formatFileSizeText(file.length())
                        size
                    } else if (mediaPath.startsWith("content://")) {
                        val retriever = MediaMetadataRetriever()
                        retriever.release()
                        null
                    } else {
                        null
                    }
                }
                .getOrNull()
        }
}

fun formatCompactSpeedLabel(speed: Float): String {
    val clean =
        if (speed == speed.toInt().toFloat()) {
            speed.toInt().toString()
        } else {
            String.format(Locale.US, "%.2f", speed).trimEnd('0').trimEnd('.')
        }
    return "${clean}x"
}

fun formatPlaytimeShort(totalSeconds: Long): String {
    if (totalSeconds <= 0L) return "0m"
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val secs = totalSeconds % 60L
    return when {
        hours > 0L -> "${hours}h ${minutes}m"
        minutes > 0L -> "${minutes}m ${secs}s"
        else -> "${secs}s"
    }
}
