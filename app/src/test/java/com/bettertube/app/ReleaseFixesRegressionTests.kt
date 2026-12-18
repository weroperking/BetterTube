package com.bettertube.app

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import com.bettertube.app.database.objects.DownloadedVideoInfo
import com.bettertube.app.ui.page.play.LibraryMediaFilter
import com.bettertube.app.ui.page.play.PlayTabContent
import com.bettertube.app.ui.page.tools.VaultStage
import com.bettertube.app.ui.page.tools.VaultViewModel
import com.bettertube.app.ui.theme.BetterTubeTheme
import android.os.Looper
import com.bettertube.app.util.BrokenSiteReportUtil
import com.bettertube.app.util.DatabaseUtil
import com.bettertube.app.util.FastSocialExtractors
import com.bettertube.app.util.FileUtil
import com.bettertube.app.util.NotificationUtil
import com.bettertube.app.util.PreferenceUtil.updateBoolean
import com.bettertube.app.util.PreferenceUtil.updateString
import com.bettertube.app.util.VAULT_BIO_WRAPPED_KEY
import com.bettertube.app.util.VAULT_BIO_WRAP_IV
import com.bettertube.app.util.VAULT_ONBOARDING_COMPLETED
import com.bettertube.app.util.VAULT_PASSWORD_ENABLED
import com.bettertube.app.util.VAULT_PIN_HASH
import com.bettertube.app.util.VAULT_PIN_SALT
import com.bettertube.app.util.VaultCryptoEngine
import com.bettertube.app.util.VaultKeyEnvelope
import com.bettertube.app.util.VaultSecurityUtil
import java.io.File
import javax.crypto.spec.SecretKeySpec
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class ReleaseFixesRegressionTests {

    @get:Rule val composeTestRule = createComposeRule()

    private lateinit var app: Application

    @Before
    fun setup() {
        app = ApplicationProvider.getApplicationContext()
        App.context = app
        App.applicationScope = CoroutineScope(SupervisorJob())
        runCatching { com.tencent.mmkv.MMKV.initialize(app) }
    }

    @Test
    fun brokenSiteReportUtil_filtersCancellationNoiseAndMapsMembersOnly() {
        val noise =
            """
            LazyStandaloneCoroutine{Cancelling}@12345
            DiagnosticCoroutineContextException: Job was cancelled
            kotlinx.coroutines.JobCancellationException
            """.trimIndent()
        assertTrue(BrokenSiteReportUtil.isCancellationNoise(noise))

        val excerpt = BrokenSiteReportUtil.sanitizeErrorExcerpt(noise, "music.youtube.com")
        assertFalse(excerpt.contains("LazyStandaloneCoroutine", ignoreCase = true))
        assertFalse(excerpt.contains("DiagnosticCoroutineContextException", ignoreCase = true))
        assertTrue(excerpt.isNotBlank())

        val membersOnlyRaw =
            "ERROR: [youtube] abcdef123: Join this channel to get access to members-only content like this video, and other exclusive perks."
        assertTrue(BrokenSiteReportUtil.isMembersOnlyError(membersOnlyRaw))
        assertEquals(
            app.getString(R.string.error_youtube_members_only),
            BrokenSiteReportUtil.formatUserFriendlyError(
                context = app,
                rawMessage = membersOnlyRaw,
                isDownload = true,
                url = "https://www.youtube.com/watch?v=abcdef123",
            ),
        )
    }

    @Test
    fun pinterestVideoDeduplication_keepsSingleBestMp4AcrossVariantsAndHls() {
        val hash = "a1b2c3d4e5f60718293a4b5c6d7e8f90"
        val variants =
            listOf(
                "https://v1.pinimg.com/videos/iht/720p/a1/b2/$hash.mp4",
                "https://v1.pinimg.com/videos/iht/hls/a1/b2/$hash.m3u8",
                "https://v1.pinimg.com/videos/mc/720p/a1/b2/$hash.mp4",
                "https://v1.pinimg.com/videos/expMp4/a1/b2/${hash}_t4.mp4",
                "https://v1.pinimg.com/videos/iht/480p/a1/b2/$hash.mp4",
            )
        val deduplicated = FastSocialExtractors.deduplicatePinterestVideoUrls(variants)
        assertEquals(1, deduplicated.size)
        assertTrue(deduplicated.first().endsWith(".mp4"))
        assertFalse(deduplicated.first().contains(".m3u8"))
    }

    @Test
    fun databaseUtil_deduplicatesActiveRecordsWhileKeepingRichestMetadata() = runBlocking {
        val existingAll = DatabaseUtil.getAllDownloadRecords()
        if (existingAll.isNotEmpty()) {
            DatabaseUtil.deleteInfoList(existingAll, deleteFile = false)
        }

        val mediaFile = File(app.cacheDir, "dedupe_test_clip_${System.currentTimeMillis()}.mp4")
        mediaFile.writeBytes(ByteArray(2048) { 0x11 })

        try {
            val localRow =
                DatabaseUtil.insertInfoReturning(
                    DownloadedVideoInfo(
                        id = 0,
                        videoTitle = "dedupe_test_clip",
                        videoAuthor = "",
                        videoUrl = "",
                        thumbnailUrl = "",
                        videoPath = mediaFile.absolutePath,
                        extractor = "Local",
                        fileSizeBytes = mediaFile.length(),
                    )
                )
            val richRow =
                DatabaseUtil.insertInfoReturning(
                    DownloadedVideoInfo(
                        id = 0,
                        videoTitle = "Awesome Clip",
                        videoAuthor = "Creator",
                        videoUrl = "https://youtube.com/watch?v=123",
                        thumbnailUrl = "https://img.example/thumb.jpg",
                        videoPath = mediaFile.absolutePath,
                        extractor = "Youtube",
                        fileSizeBytes = mediaFile.length(),
                        qualityTag = "1080P",
                    )
                )

            assertEquals(localRow.id, richRow.id)
            assertEquals("Youtube", richRow.extractor)
            assertEquals("Awesome Clip", richRow.videoTitle)

            val removed = DatabaseUtil.deduplicateActiveLibraryRecords()
            assertEquals(0, removed)
            val active =
                DatabaseUtil.getAllDownloadRecords().filter { !it.isTrashed && !it.isVaulted }
            assertEquals(1, active.size)
        } finally {
            mediaFile.delete()
        }
    }

    @Test
    fun vaultCryptoEngine_recoversMissingDbEntriesFromIndexAfterApkUpdate() = runBlocking {
        val secretsDir = VaultCryptoEngine.getSecretsDir(app)
        secretsDir.deleteRecursively()
        secretsDir.mkdirs()

        val vmk = ByteArray(32).apply { Random(77).nextBytes(this) }
        val key = SecretKeySpec(vmk, "AES")
        val envelope = VaultCryptoEngine.createPinWrappedEnvelope(vmk, "1357", iterations = 10_000)
        VaultCryptoEngine.getVaultKeyFile(app).writeText(
            Json.encodeToString(VaultKeyEnvelope.serializer(), envelope)
        )

        val blobFile = File(secretsDir, "survived_apk_update.sec")
        ByteArray(4096) { 0x42 }.inputStream().use { input ->
            VaultCryptoEngine.encryptStreamToFile(input, blobFile, key)
        }

        val info =
            DownloadedVideoInfo(
                id = 0,
                videoTitle = "Private Update Safe",
                videoAuthor = "",
                videoUrl = "",
                thumbnailUrl = "",
                videoPath = blobFile.absolutePath,
                extractor = "Vault",
                durationSeconds = 45,
                fileSizeBytes = 4096L,
                qualityTag = "1080P",
                isVaulted = true,
                originalPath = "Private Update Safe.mp4",
            )
        VaultCryptoEngine.saveVaultIndex(app, listOf(info), key)

        // Wipe DB rows to simulate Room schema / APK update disruption while .sec blobs survive
        val oldVaultItems = DatabaseUtil.getVaultItems()
        if (oldVaultItems.isNotEmpty()) {
            DatabaseUtil.deleteInfoList(oldVaultItems, deleteFile = false)
        }
        assertTrue(DatabaseUtil.getVaultItems().isEmpty())

        assertTrue(VaultCryptoEngine.unlockWithPin(app, "1357"))
        val recoveredCount = VaultCryptoEngine.recoverMissingDatabaseEntriesFromIndex(app)
        assertEquals(1, recoveredCount)

        val recoveredItems = DatabaseUtil.getVaultItems()
        assertEquals(1, recoveredItems.size)
        assertEquals("Private Update Safe", recoveredItems.first().videoTitle)
        assertEquals(blobFile.absolutePath, recoveredItems.first().videoPath)
    }

    @Test
    fun vaultViewModel_asyncPinSetupCompletesOffMainThreadAndUnlocks() = runBlocking {
        VaultCryptoEngine.getSecretsDir(app).deleteRecursively()
        VaultCryptoEngine.lockVaultInMemory()
        VAULT_PIN_HASH.updateString("")
        VAULT_PIN_SALT.updateString("")
        VAULT_BIO_WRAPPED_KEY.updateString("")
        VAULT_BIO_WRAP_IV.updateString("")
        VAULT_PASSWORD_ENABLED.updateBoolean(false)
        VAULT_ONBOARDING_COMPLETED.updateBoolean(false)
        VaultSecurityUtil.refresh()

        val vm = VaultViewModel(app)
        vm.startOnboardingPinSetup()
        assertEquals(VaultStage.CreatePin, vm.stage.value)

        listOf(2, 4, 6, 8).forEach { vm.onDigitPressed(it) }
        assertEquals(VaultStage.ConfirmCreatePin, vm.stage.value)

        listOf(2, 4, 6, 8).forEach { vm.onDigitPressed(it) }

        withTimeout(10_000L) {
            while (vm.stage.value != VaultStage.Unlocked) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                delay(25L)
            }
        }
        assertFalse(vm.isPinProcessing.value)
        assertTrue(VaultCryptoEngine.isUnlocked())
    }

    @Test
    fun playTabContent_removesHeaderRestoreFolderIconAndKeepsEmptyRestoreCta() {
        composeTestRule.setContent {
            BetterTubeTheme(darkTheme = true) {
                PlayTabContent(
                    downloadingItems = emptyList(),
                    libraryItems = emptyList(),
                    totalLibraryCount = 0,
                    activeFilter = LibraryMediaFilter.All,
                    isSearchExpanded = false,
                    searchQuery = "",
                    isMultiSelectMode = false,
                    selectedItemIds = emptySet(),
                    convertingItemId = null,
                    onDownloadingItemClick = {},
                    onFilterSelected = {},
                    onToggleSearch = {},
                    onSearchQueryChange = {},
                    onEnterMultiSelect = {},
                    onExitMultiSelect = {},
                    onToggleSelectAll = {},
                    onToggleItemSelection = {},
                    onDeleteSelected = {},
                    onDiscoverAndDownload = {},
                    onLibraryItemClick = {},
                    onLibraryItemMoreClick = {},
                )
            }
        }
        composeTestRule.waitForIdle()

        assertTrue(
            composeTestRule
                .onAllNodesWithTag("play_restore_folder_button")
                .fetchSemanticsNodes()
                .isEmpty()
        )
        composeTestRule.onNodeWithTag("play_empty_restore_button").assertIsDisplayed()
    }

    @Test
    fun notificationUtil_formatsBrandedProgressSpeedAndEta() {
        val withEta =
            NotificationUtil.formatCompactProgressStatus(
                progress = 42,
                rawLine = "[download] 42.0% of 10.00MiB at 2.40MiB/s ETA 00:18",
            )
        assertEquals("42% · 2.40MiB/s · ETA 00:18", withEta)

        val speedOnly =
            NotificationUtil.formatCompactProgressStatus(
                progress = 68,
                rawLine = "68% · 4.1MB/s",
            )
        assertEquals("68% · 4.1MB/s", speedOnly)

        val dir = FileUtil.getBetterTubeVideosDirectory(ensureExists = false)
        assertTrue(dir.path.endsWith("/BetterTube/BetterTubeVideos"))
    }
}
