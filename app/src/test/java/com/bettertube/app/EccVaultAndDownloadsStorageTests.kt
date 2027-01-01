package com.bettertube.app

import android.app.Application
import android.os.Environment
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.bettertube.app.database.objects.DownloadedVideoInfo
import com.bettertube.app.ui.page.tools.VaultRouteScreen
import com.bettertube.app.ui.page.tools.VaultStage
import com.bettertube.app.ui.page.tools.VaultViewModel
import com.bettertube.app.ui.theme.BetterTubeTheme
import com.bettertube.app.util.DatabaseUtil
import com.bettertube.app.util.FileUtil
import com.bettertube.app.util.MediaLibraryRestoreUtil
import com.bettertube.app.util.PreferenceUtil.updateBoolean
import com.bettertube.app.util.PreferenceUtil.updateString
import com.bettertube.app.util.VAULT_BIO_WRAPPED_KEY
import com.bettertube.app.util.VAULT_BIO_WRAP_IV
import com.bettertube.app.util.VAULT_ONBOARDING_COMPLETED
import com.bettertube.app.util.VAULT_PASSWORD_ENABLED
import com.bettertube.app.util.VAULT_PIN_HASH
import com.bettertube.app.util.VAULT_PIN_SALT
import com.bettertube.app.util.VaultCryptoEngine
import com.bettertube.app.util.VaultEccMirror
import com.bettertube.app.util.VaultEccMirrorSourceType
import com.bettertube.app.util.VaultSecurityUtil
import com.bettertube.app.util.WrongVaultPinException
import java.io.File
import java.security.MessageDigest
import javax.crypto.AEADBadTagException
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
class EccVaultAndDownloadsStorageTests {

    @get:Rule val composeTestRule = createComposeRule()

    private lateinit var app: Application

    @Before
    fun setup() {
        app = ApplicationProvider.getApplicationContext()
        App.context = app
        App.applicationScope = CoroutineScope(SupervisorJob())
        App.videoDownloadDir = FileUtil.getBetterTubeVideosDirectory(ensureExists = false).absolutePath
        App.audioDownloadDir = FileUtil.getBetterTubeAudiosDirectory(ensureExists = false).absolutePath
        App.imageDownloadDir = FileUtil.getBetterTubeImagesDirectory(ensureExists = false).absolutePath
        runCatching { com.tencent.mmkv.MMKV.initialize(app) }
        cleanVaultAndStorageState()
    }

    @After
    fun tearDown() {
        cleanVaultAndStorageState()
    }

    private fun cleanVaultAndStorageState() {
        runBlocking {
            val all = DatabaseUtil.getAllDownloadRecords()
            if (all.isNotEmpty()) {
                DatabaseUtil.deleteInfoList(all, deleteFile = false)
            }
        }
        VaultCryptoEngine.getSecretsDir(app).deleteRecursively()
        VaultEccMirror.getNoBackupMirrorDir(app).deleteRecursively()
        VaultEccMirror.getExternalMirrorDir().deleteRecursively()
        FileUtil.getBetterTubeRootDirectory(ensureExists = false).deleteRecursively()
        VaultCryptoEngine.lockVaultInMemory()
        VAULT_PIN_HASH.updateString("")
        VAULT_PIN_SALT.updateString("")
        VAULT_BIO_WRAPPED_KEY.updateString("")
        VAULT_BIO_WRAP_IV.updateString("")
        VAULT_PASSWORD_ENABLED.updateBoolean(false)
        VAULT_ONBOARDING_COMPLETED.updateBoolean(false)
        VaultSecurityUtil.refresh()
    }

    @Test
    fun fileUtil_standardizesDownloadsBetterTubeFoldersAndKeepsTempOutside() {
        val downloadsDir =
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val rootDir = FileUtil.getBetterTubeRootDirectory(ensureExists = true)
        val videosDir = FileUtil.getBetterTubeVideosDirectory(ensureExists = true)
        val audiosDir = FileUtil.getBetterTubeAudiosDirectory(ensureExists = true)
        val imagesDir = FileUtil.getBetterTubeImagesDirectory(ensureExists = true)
        val vidSubsDir = FileUtil.getVideoSubtitlesDirectory(ensureExists = true)
        val audSubsDir = FileUtil.getAudioSubtitlesDirectory(ensureExists = true)
        val tempDir = FileUtil.getExternalTempDir()

        assertEquals(File(downloadsDir, "BetterTube").absolutePath, rootDir.absolutePath)
        assertEquals(File(rootDir, "Videos").absolutePath, videosDir.absolutePath)
        assertEquals(File(rootDir, "Audios").absolutePath, audiosDir.absolutePath)
        assertEquals(File(rootDir, "Images").absolutePath, imagesDir.absolutePath)
        assertEquals(File(videosDir, "Subtitles").absolutePath, vidSubsDir.absolutePath)
        assertEquals(File(audiosDir, "Subtitles").absolutePath, audSubsDir.absolutePath)
        assertFalse(
            "Temp directory must not be inside Downloads/BetterTube",
            tempDir.absolutePath.startsWith(rootDir.absolutePath),
        )
    }

    @Test
    fun mediaLibraryRestoreUtil_autoDiscoversUserPlacedFilesInDownloadsBetterTubeAndIgnoresVaultMirror(): Unit =
        runBlocking {
            val videosDir = FileUtil.getBetterTubeVideosDirectory(ensureExists = true)
            val audiosDir = FileUtil.getBetterTubeAudiosDirectory(ensureExists = true)
            val imagesDir = FileUtil.getBetterTubeImagesDirectory(ensureExists = true)
            val videoSubsDir = FileUtil.getVideoSubtitlesDirectory(ensureExists = true)

            val userVideo = File(videosDir, "user_clip.mp4").apply { writeBytes(ByteArray(4096) { 0x1A }) }
            val userSubtitle = File(videoSubsDir, "user_clip.en.srt").apply {
                writeText("1\n00:00:00,000 --> 00:00:02,000\nHello BetterTube\n")
            }
            val userAudio = File(audiosDir, "user_song.mp3").apply { writeBytes(ByteArray(2048) { 0x2B }) }
            val userImage = File(imagesDir, "user_photo.jpg").apply { writeBytes(ByteArray(1024) { 0x3C }) }

            // Decoy files inside .vault, VaultBackup, and .part temp files that must be skipped
            val hiddenVaultDir = File(FileUtil.getBetterTubeRootDirectory(), ".vault").apply { mkdirs() }
            val decoyVaultBlob = File(hiddenVaultDir, "secret123.sec").apply { writeBytes(ByteArray(512)) }
            val msVaultDir = File(FileUtil.getBetterTubeRootDirectory(), "VaultBackup").apply { mkdirs() }
            val decoyMsBlob = File(msVaultDir, "secret123.sec.btsec").apply { writeBytes(ByteArray(512)) }
            val decoyPart = File(videosDir, "incomplete.mp4.part").apply { writeBytes(ByteArray(512)) }

            // Simulate an older expired/trashed DB record with the same originalPath; must NOT block new user placement!
            DatabaseUtil.insertInfoReturning(
                DownloadedVideoInfo(
                    id = 0,
                    videoTitle = "Old Trashed Clip",
                    videoAuthor = "",
                    videoUrl = "",
                    thumbnailUrl = "",
                    videoPath = "/old/trash/user_clip.mp4",
                    extractor = "Local",
                    fileSizeBytes = userVideo.length(),
                    isTrashed = true,
                    trashedAtMillis = System.currentTimeMillis(),
                    isVaulted = false,
                    originalPath = userVideo.absolutePath,
                )
            )

            val result = MediaLibraryRestoreUtil.scanAndRestoreExistingMedia(app)
            assertEquals(3, result.restoredCount)

            val active =
                DatabaseUtil.getAllDownloadRecords().filter { !it.isTrashed && !it.isVaulted }
            assertEquals(3, active.size)

            val activePaths = active.map { it.videoPath }.toSet()
            assertTrue(userVideo.absolutePath in activePaths)
            assertTrue(userAudio.absolutePath in activePaths)
            assertTrue(userImage.absolutePath in activePaths)
            assertFalse(decoyVaultBlob.absolutePath in activePaths)
            assertFalse(decoyMsBlob.absolutePath in activePaths)
            assertFalse(decoyPart.absolutePath in activePaths)
            assertFalse(userSubtitle.absolutePath in activePaths)

            val restoredVideo = active.first { it.videoPath == userVideo.absolutePath }
            assertTrue("Subtitle in Videos/Subtitles should be linked", restoredVideo.hasSubtitles)
        }

    @Test
    fun vaultEccMirror_eciesCryptoRoundtripTamperAndWrongPinRejection() {
        val identity = VaultEccMirror.generateEcIdentity(pin = "4829", iterations = 10_000)
        assertEquals("secp256r1", identity.curve)

        val pubKey = VaultEccMirror.decodeEcPublicKey(identity.ecPublicKeyBase64)
        assertNull(VaultEccMirror.unwrapEcPrivateKey(identity.wrappedEcPrivateKey, "0000"))

        val privKey = VaultEccMirror.unwrapEcPrivateKey(identity.wrappedEcPrivateKey, "4829")
        assertNotNull(privKey)

        val secretPayload = "BetterTube-Vault-ECIES-Master-Key-Snapshot-2027".toByteArray(Charsets.UTF_8)
        val sealed = VaultEccMirror.eciesEncrypt(secretPayload, pubKey)
        val decrypted = VaultEccMirror.eciesDecrypt(sealed, privKey!!)
        assertArrayEquals(secretPayload, decrypted)

        // Tampering with ciphertext must fail GCM authentication tag verification
        val tamperedCipher =
            android.util.Base64.decode(sealed.ciphertextBase64, android.util.Base64.NO_WRAP).apply {
                this[0] = (this[0].toInt() xor 0xFF).toByte()
            }
        val tamperedPayload =
            sealed.copy(
                ciphertextBase64 =
                    android.util.Base64.encodeToString(tamperedCipher, android.util.Base64.NO_WRAP)
            )
        val tamperAttempt = runCatching { VaultEccMirror.eciesDecrypt(tamperedPayload, privKey) }
        assertTrue(tamperAttempt.exceptionOrNull() is AEADBadTagException)
    }

    @Test
    fun vaultEccMirror_survivesFullUninstallWipeAndRestoresBytesAndDatabaseWithOriginalPin(): Unit =
        runBlocking {
            VaultSecurityUtil.savePin("4829")
            val activeKey = VaultCryptoEngine.getActiveKeyIfUnlocked()
            assertNotNull(activeKey)

            val originalMedia = ByteArray(128 * 1024).apply { Random(2027).nextBytes(this) }
            val originalSha = MessageDigest.getInstance("SHA-256").digest(originalMedia)

            val blobFile = VaultCryptoEngine.newEncryptedBlobFile(app, isThumb = false)
            originalMedia.inputStream().use { input ->
                VaultCryptoEngine.encryptStreamToFile(input, blobFile, activeKey!!)
            }

            DatabaseUtil.insertInfoReturning(
                DownloadedVideoInfo(
                    id = 0,
                    videoTitle = "Confidential Vacation Reel",
                    videoAuthor = "Camera",
                    videoUrl = "",
                    thumbnailUrl = "",
                    videoPath = blobFile.absolutePath,
                    extractor = "Vault",
                    durationSeconds = 95,
                    fileSizeBytes = originalMedia.size.toLong(),
                    qualityTag = "1080P",
                    hasSubtitles = false,
                    isVaulted = true,
                    originalPath = "DCIM/vacation_reel.mp4",
                )
            )

            VaultCryptoEngine.syncVaultIndexFromDatabase(app)

            val extManifest = File(VaultEccMirror.getExternalMirrorDir(), "vault_ecc_manifest.btecc")
            val extBlob = File(VaultEccMirror.getExternalMirrorDir(), blobFile.name)
            val noBackupManifest =
                File(VaultEccMirror.getNoBackupMirrorDir(app), "vault_ecc_manifest.btecc")
            assertTrue("External ECC manifest must be written", extManifest.isFile)
            assertTrue("External ECC mirrored .sec blob must exist", extBlob.isFile)
            assertTrue("No-backup ECC manifest must be written", noBackupManifest.isFile)

            // Simulate FULL app uninstall & reinstall: wipe app filesDir/.secrets, noBackupFilesDir, Room DB, and MMKV
            VaultCryptoEngine.getSecretsDir(app).deleteRecursively()
            VaultEccMirror.getNoBackupMirrorDir(app).deleteRecursively()
            DatabaseUtil.deleteInfoList(DatabaseUtil.getAllDownloadRecords(), deleteFile = false)
            VAULT_PIN_HASH.updateString("")
            VAULT_PIN_SALT.updateString("")
            VAULT_BIO_WRAPPED_KEY.updateString("")
            VAULT_BIO_WRAP_IV.updateString("")
            VAULT_PASSWORD_ENABLED.updateBoolean(false)
            VAULT_ONBOARDING_COMPLETED.updateBoolean(false)
            VaultCryptoEngine.lockVaultInMemory()
            VaultSecurityUtil.refresh()

            assertTrue(VaultSecurityUtil.isFirstOpen())
            assertTrue(DatabaseUtil.getVaultItems().isEmpty())

            // Reinstall startup scan detects Downloads/BetterTube/.vault
            val detected = VaultEccMirror.detectAndHealOnStartup(app)
            assertNotNull(detected)
            assertTrue(detected!!.hasMirror)
            assertEquals(1, detected.itemCount)
            assertEquals(VaultEccMirrorSourceType.ExternalDirectory, detected.sourceType)

            // Wrong PIN must be rejected cleanly
            val wrongRestore = VaultEccMirror.restoreFromMirrorWithPin(app, "1111")
            assertTrue(wrongRestore.isFailure)
            assertTrue(wrongRestore.exceptionOrNull() is WrongVaultPinException)

            // Correct PIN restores EC private key, VMK, Room DB entry, and .sec media blob
            val okRestore = VaultEccMirror.restoreFromMirrorWithPin(app, "4829")
            assertTrue(okRestore.isSuccess)
            assertEquals(1, okRestore.getOrThrow())
            assertFalse(VaultSecurityUtil.isFirstOpen())

            val restoredItems = DatabaseUtil.getVaultItems()
            assertEquals(1, restoredItems.size)
            assertEquals("Confidential Vacation Reel", restoredItems.first().videoTitle)

            val restoredBlob = File(restoredItems.first().videoPath)
            assertTrue(restoredBlob.isFile)
            val unlockedKey = VaultCryptoEngine.getActiveKeyIfUnlocked()
            assertNotNull(unlockedKey)
            val decryptedBytes = VaultCryptoEngine.decryptFileToBytes(restoredBlob, unlockedKey!!)
            assertArrayEquals(
                originalSha,
                MessageDigest.getInstance("SHA-256").digest(decryptedBytes),
            )
        }

    @Test
    fun vaultRouteScreen_freshInstallWithDetectedEccMirrorShowsRestoreCardAndPinPrompt(): Unit =
        runBlocking {
            // Prepare valid Vault + 1 item synced to Downloads/BetterTube/.vault
            VaultSecurityUtil.savePin("7391")
            val activeKey = VaultCryptoEngine.getActiveKeyIfUnlocked()!!
            val blob = VaultCryptoEngine.newEncryptedBlobFile(app, isThumb = false)
            ByteArray(2048) { 0x77 }.inputStream().use { input ->
                VaultCryptoEngine.encryptStreamToFile(input, blob, activeKey)
            }
            DatabaseUtil.insertInfoReturning(
                DownloadedVideoInfo(
                    id = 0,
                    videoTitle = "Reinstall Survivable Clip",
                    videoAuthor = "",
                    videoUrl = "",
                    thumbnailUrl = "",
                    videoPath = blob.absolutePath,
                    extractor = "Vault",
                    fileSizeBytes = 2048L,
                    qualityTag = "720P",
                    isVaulted = true,
                    originalPath = "clip.mp4",
                )
            )
            VaultCryptoEngine.syncVaultIndexFromDatabase(app)

            // Wipe local app data to simulate fresh reinstall
            VaultCryptoEngine.getSecretsDir(app).deleteRecursively()
            VaultEccMirror.getNoBackupMirrorDir(app).deleteRecursively()
            DatabaseUtil.deleteInfoList(DatabaseUtil.getAllDownloadRecords(), deleteFile = false)
            VAULT_PIN_HASH.updateString("")
            VAULT_PIN_SALT.updateString("")
            VAULT_PASSWORD_ENABLED.updateBoolean(false)
            VAULT_ONBOARDING_COMPLETED.updateBoolean(false)
            VaultCryptoEngine.lockVaultInMemory()
            VaultSecurityUtil.refresh()

            VaultEccMirror.detectAndCacheMirror(app)

            val vm = VaultViewModel(app)
            assertEquals(VaultStage.OnboardingIntro, vm.stage.value)

            composeTestRule.setContent {
                BetterTubeTheme(darkTheme = true) {
                    VaultRouteScreen(
                        onNavigateBack = {},
                        viewModel = vm,
                    )
                }
            }
            withTimeout(5_000L) {
                while (vm.eccMirrorStatus.value?.hasMirror != true) {
                    Shadows.shadowOf(Looper.getMainLooper()).idle()
                    delay(20L)
                }
            }
            composeTestRule.waitForIdle()

            composeTestRule.onNodeWithTag("vault_ecc_mirror_card").assertIsDisplayed()
            composeTestRule.onNodeWithText("Encrypted local Vault detected").assertIsDisplayed()
            composeTestRule.onNodeWithTag("vault_ecc_scan_folder_button").performScrollTo().assertIsDisplayed()
            composeTestRule.onNodeWithTag("vault_ecc_restore_button").performScrollTo().assertIsDisplayed().performClick()
            composeTestRule.waitForIdle()

            composeTestRule.onNodeWithTag("vault_restore_pin_input").assertIsDisplayed()
            composeTestRule.onNodeWithTag("vault_restore_confirm_button").assertIsDisplayed()
        }
}
