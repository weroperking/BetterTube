package com.bettertube.app.util

import androidx.room.Room
import com.bettertube.app.App.Companion.applicationScope
import com.bettertube.app.App.Companion.context
import com.bettertube.app.database.AppDatabase
import com.bettertube.app.database.backup.Backup
import com.bettertube.app.database.backup.BackupUtil.BackupType
import com.bettertube.app.database.backup.BackupUtil.decodeToBackup
import com.bettertube.app.database.objects.CommandTemplate
import com.bettertube.app.database.objects.CookieProfile
import com.bettertube.app.database.objects.DownloadedVideoInfo
import com.bettertube.app.database.objects.OptionShortcut
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

object DatabaseUtil {
    private const val DATABASE_NAME = "app_database"
    private val db = Room.databaseBuilder(context, AppDatabase::class.java, DATABASE_NAME).build()
    private val dao = db.videoInfoDao()
    private val insertMutex = Mutex()

    fun insertInfo(vararg infoList: DownloadedVideoInfo) {
        applicationScope.launch(Dispatchers.IO) {
            infoList.forEach { insertInfoReturning(it) }
        }
    }

    suspend fun insertInfoReturning(info: DownloadedVideoInfo): DownloadedVideoInfo =
        insertMutex.withLock {
            val active =
                if (!info.isTrashed && !info.isVaulted) {
                    dao.getDownloadHistory().filter { !it.isTrashed && !it.isVaulted }
                } else {
                    emptyList()
                }
            if (active.isNotEmpty()) {
                val candCanon = normalizePathKey(info.videoPath)
                val candName = resolveFileNameKey(info.videoPath)
                val candSize = info.fileSizeBytes
                val duplicate =
                    active.firstOrNull { existing ->
                        val exCanon = normalizePathKey(existing.videoPath)
                        (candCanon.isNotBlank() && exCanon == candCanon) ||
                            (candSize > 0L &&
                                existing.fileSizeBytes == candSize &&
                                candName.isNotBlank() &&
                                resolveFileNameKey(existing.videoPath) == candName)
                    }
                if (duplicate != null) {
                    if (duplicate.extractor == "Local" && info.extractor != "Local") {
                        val upgraded =
                            duplicate.copy(
                                videoTitle = info.videoTitle.ifBlank { duplicate.videoTitle },
                                videoAuthor = info.videoAuthor.ifBlank { duplicate.videoAuthor },
                                videoUrl = info.videoUrl.ifBlank { duplicate.videoUrl },
                                thumbnailUrl = info.thumbnailUrl.ifBlank { duplicate.thumbnailUrl },
                                videoPath = info.videoPath.ifBlank { duplicate.videoPath },
                                extractor = info.extractor,
                                durationSeconds =
                                    info.durationSeconds.takeIf { it > 0 }
                                        ?: duplicate.durationSeconds,
                                qualityTag = info.qualityTag.ifBlank { duplicate.qualityTag },
                                hasSubtitles = duplicate.hasSubtitles || info.hasSubtitles,
                            )
                        dao.updateInfo(upgraded)
                        return@withLock upgraded
                    }
                    return@withLock duplicate
                }
            }
            dao.insertInfoDistinctByPath(info)
        }

    suspend fun deduplicateActiveLibraryRecords(): Int =
        insertMutex.withLock {
            val active =
                dao.getDownloadHistory()
                    .filter { !it.isTrashed && !it.isVaulted }
                    .sortedWith(
                        compareByDescending<DownloadedVideoInfo> { it.extractor != "Local" }
                            .thenByDescending { it.thumbnailUrl.isNotBlank() }
                            .thenByDescending { it.videoUrl.isNotBlank() }
                            .thenByDescending { !it.videoPath.startsWith("content://") }
                            .thenByDescending { it.id }
                    )
            val seenPaths = HashSet<String>(active.size * 2)
            val seenNameSizes = HashSet<Pair<String, Long>>(active.size)
            val toDelete = mutableListOf<DownloadedVideoInfo>()

            active.forEach { item ->
                val canonPath = normalizePathKey(item.videoPath)
                val nameKey = resolveFileNameKey(item.videoPath)
                val size = item.fileSizeBytes
                val isPathDup = canonPath.isNotBlank() && !seenPaths.add(canonPath)
                val isNameSizeDup =
                    size > 0L && nameKey.isNotBlank() && !seenNameSizes.add(nameKey to size)

                if (isPathDup || isNameSizeDup) {
                    toDelete += item
                }
            }

            if (toDelete.isNotEmpty()) {
                dao.deleteInfoList(toDelete)
            }
            toDelete.size
        }

    private fun normalizePathKey(path: String): String {
        if (path.isBlank()) return ""
        if (path.startsWith("content://")) return path.trim()
        return runCatching { File(path).canonicalPath }.getOrElse { path.trim() }
    }

    private fun resolveFileNameKey(pathOrUri: String): String {
        val raw =
            runCatching { FileUtil.resolveDisplayFileName(pathOrUri) }
                .getOrElse {
                    if (pathOrUri.startsWith("content://")) "" else File(pathOrUri).name
                }
        return raw.trim().lowercase(Locale.US)
    }

    init {
        applicationScope.launch {
            getTemplateFlow().collect {
                if (it.isEmpty()) PreferenceUtil.initializeTemplateSample()
            }
        }
    }

    fun getDownloadHistoryFlow() = dao.getDownloadHistoryFlow()

    fun getTrashedItemsFlow() = dao.getTrashedItemsFlow()

    fun getVaultItemsFlow() = dao.getVaultItemsFlow()

    suspend fun getVaultItems(): List<DownloadedVideoInfo> = dao.getVaultItems()

    suspend fun getExpiredTrashedItems(cutoffMillis: Long): List<DownloadedVideoInfo> =
        dao.getExpiredTrashedItems(cutoffMillis)

    suspend fun getAllDownloadRecords(): List<DownloadedVideoInfo> = dao.getDownloadHistory()

    private suspend fun getDownloadHistory() = dao.getDownloadHistory()

    suspend fun updateInfo(info: DownloadedVideoInfo) = dao.updateInfo(info)

    suspend fun updateInfoList(infoList: List<DownloadedVideoInfo>) = dao.updateInfoList(infoList)

    fun getTemplateFlow() = dao.getTemplateFlow()

    fun getCookiesFlow() = dao.getCookieProfileFlow()

    fun getShortcuts() = dao.getOptionShortcuts()

    suspend fun deleteShortcut(shortcut: OptionShortcut) = dao.deleteShortcut(shortcut)

    suspend fun insertShortcut(shortcut: OptionShortcut) = dao.insertShortcut(shortcut)

    suspend fun getCookieById(id: Int) = dao.getCookieById(id)

    suspend fun deleteCookieProfile(profile: CookieProfile) = dao.deleteCookieProfile(profile)

    suspend fun insertCookieProfile(profile: CookieProfile) = dao.insertCookieProfile(profile)

    suspend fun updateCookieProfile(profile: CookieProfile) = dao.updateCookieProfile(profile)

    suspend fun getTemplateList() = dao.getTemplateList()

    suspend fun getShortcutList() = dao.getShortcutList()

    suspend fun deleteInfoList(infoList: List<DownloadedVideoInfo>, deleteFile: Boolean = false) {
        dao.deleteInfoList(infoList)
        infoList.forEach { info -> if (deleteFile) FileUtil.deleteFile(info.videoPath) }
    }

    suspend fun getInfoById(id: Int): DownloadedVideoInfo = dao.getInfoById(id)

    suspend fun deleteInfoById(id: Int) = dao.deleteInfoById(id)

    suspend fun insertTemplate(commandTemplate: CommandTemplate) =
        dao.insertTemplate(commandTemplate)

    suspend fun updateTemplate(commandTemplate: CommandTemplate) {
        dao.updateTemplate(commandTemplate)
    }

    suspend fun importBackup(backup: Backup, types: Set<BackupType>): Int {
        var cnt = 0
        backup.run {
            if (types.contains(BackupType.DownloadHistory)) {
                val itemList = getDownloadHistory()

                if (!downloadHistory.isNullOrEmpty()) {
                    dao.insertAll(
                        downloadHistory
                            .filterNot { itemList.contains(it) }
                            .map { it.copy(id = 0) }
                            .also { cnt += it.size }
                    )
                }
            }
            if (types.contains(BackupType.CommandTemplate)) {
                if (templates != null) {
                    val templateList = getTemplateList()
                    dao.importTemplates(
                        templates
                            .filterNot { templateList.contains(it) }
                            .map { it.copy(id = 0) }
                            .also { cnt += it.size }
                    )
                }
            }
            if (types.contains(BackupType.CommandShortcut)) {
                val shortcutList = getShortcutList()
                if (shortcuts != null) {
                    dao.insertAllShortcuts(
                        shortcuts
                            .filterNot { shortcutList.contains(it) }
                            .map { it.copy(id = 0) }
                            .also { cnt += it.size }
                    )
                }
            }
        }
        return cnt
    }

    suspend fun importTemplatesFromJson(json: String): Int {
        json
            .decodeToBackup()
            .onSuccess { backup ->
                return importBackup(
                    backup = backup,
                    types = setOf(BackupType.CommandTemplate, BackupType.CommandShortcut),
                )
            }
            .onFailure { it.printStackTrace() }
        return 0
    }

    suspend fun deleteTemplateById(id: Int) = dao.deleteTemplateById(id)

    suspend fun deleteTemplates(templates: List<CommandTemplate>) = dao.deleteTemplates(templates)

    private const val TAG = "DatabaseUtil"
}
