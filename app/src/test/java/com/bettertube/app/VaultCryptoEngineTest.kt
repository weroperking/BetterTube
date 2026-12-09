package com.bettertube.app.util

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import javax.crypto.spec.SecretKeySpec
import kotlin.random.Random
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class VaultCryptoEngineTest {

    @Test
    fun pinWrapping_unwrapsWithCorrectPinAndRejectsWrongPin() {
        val vmk = ByteArray(32).apply { Random(7).nextBytes(this) }
        val envelope = VaultCryptoEngine.createPinWrappedEnvelope(vmk, "2580", iterations = 20_000)

        val unwrapped = VaultCryptoEngine.unwrapWithPin(envelope, "2580")
        assertNotNull(unwrapped)
        assertArrayEquals(vmk, unwrapped)

        assertNull(VaultCryptoEngine.unwrapWithPin(envelope, "0000"))
        assertNull(VaultCryptoEngine.unwrapWithPin(envelope, "2581"))
    }

    @Test
    fun chunkedBtSec1_encryptsMultiChunkAndSupportsRandomAccessSeekDecrypt() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val secretsDir = File(context.filesDir, VaultCryptoEngine.SECRETS_DIR_NAME).apply { mkdirs() }
        val secFile = File(secretsDir, "sample_blob.sec")
        secFile.delete()

        val keyBytes = ByteArray(32).apply { Random(11).nextBytes(this) }
        val key = SecretKeySpec(keyBytes, "AES")

        // 190 KB covers 3 chunks of 64 KB (64KB, 64KB, 62KB)
        val plaintext = ByteArray(190 * 1024).apply { Random(13).nextBytes(this) }
        val written =
            plaintext.inputStream().use { input ->
                VaultCryptoEngine.encryptStreamToFile(input, secFile, key)
            }

        assertEquals(plaintext.size.toLong(), written)
        assertTrue(VaultCryptoEngine.isBtSecFile(secFile))
        assertTrue(VaultCryptoEngine.isEncryptedVaultPath(secFile.absolutePath))

        val header = VaultCryptoEngine.readHeader(secFile)
        assertEquals(VaultCryptoEngine.DEFAULT_CHUNK_SIZE, header.chunkSize)
        assertEquals(plaintext.size.toLong(), header.plaintextSize)

        // Verify random-access decryption directly of chunk #2 (skipping chunks #0 and #1)
        RandomAccessFile(secFile, "r").use { raf ->
            val chunk2 = VaultCryptoEngine.decryptChunk(raf, header, 2L, key)
            val expectedSlice = plaintext.copyOfRange(2 * 64 * 1024, plaintext.size)
            assertArrayEquals(expectedSlice, chunk2)
        }

        // Verify full decryption integrity
        val decryptedAll = VaultCryptoEngine.decryptFileToBytes(secFile, key)
        assertArrayEquals(
            MessageDigest.getInstance("SHA-256").digest(plaintext),
            MessageDigest.getInstance("SHA-256").digest(decryptedAll),
        )

        // Wrong key must fail authentication tag check
        val wrongKey = SecretKeySpec(ByteArray(32).apply { Random(99).nextBytes(this) }, "AES")
        val wrongResult = runCatching { VaultCryptoEngine.decryptFileToBytes(secFile, wrongKey) }
        assertTrue(wrongResult.isFailure)
    }

    @Test
    fun backupExportAndRestore_survivesSecretsWipeWithCorrectPinAndRejectsWrongPin() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val secretsDir = VaultCryptoEngine.getSecretsDir(context)
        secretsDir.deleteRecursively()
        secretsDir.mkdirs()

        val vmk = ByteArray(32).apply { Random(21).nextBytes(this) }
        val key = SecretKeySpec(vmk, "AES")
        val envelope = VaultCryptoEngine.createPinWrappedEnvelope(vmk, "4321", iterations = 20_000)
        VaultCryptoEngine.getVaultKeyFile(context).writeText(
            kotlinx.serialization.json.Json.encodeToString(VaultKeyEnvelope.serializer(), envelope)
        )

        val mediaPayload = ByteArray(90 * 1024).apply { Random(31).nextBytes(this) }
        val blobFile = File(secretsDir, "testitem123.sec")
        mediaPayload.inputStream().use { input ->
            VaultCryptoEngine.encryptStreamToFile(input, blobFile, key)
        }
        VaultCryptoEngine.saveVaultIndex(
            context,
            listOf(
                com.bettertube.app.database.objects.DownloadedVideoInfo(
                    id = 1,
                    videoTitle = "Secret Clip",
                    videoAuthor = "",
                    videoUrl = "",
                    thumbnailUrl = "",
                    videoPath = blobFile.absolutePath,
                    extractor = "Local",
                    durationSeconds = 12,
                    fileSizeBytes = mediaPayload.size.toLong(),
                    qualityTag = "1080P",
                    isVaulted = true,
                    originalPath = "Secret Clip.mp4",
                )
            ),
            key,
        )

        // Package .btvault backup file manually using exported format check (vault.key + vault_index.sec + blobs/*)
        val backupFile = File(context.cacheDir, "test_backup.btvault")
        java.util.zip.ZipOutputStream(backupFile.outputStream()).use { zip ->
            listOf(
                VaultCryptoEngine.VAULT_KEY_FILENAME to VaultCryptoEngine.getVaultKeyFile(context),
                VaultCryptoEngine.VAULT_INDEX_FILENAME to VaultCryptoEngine.getVaultIndexFile(context),
                "blobs/${blobFile.name}" to blobFile,
            ).forEach { (entryName, src) ->
                zip.putNextEntry(java.util.zip.ZipEntry(entryName))
                zip.write(src.readBytes())
                zip.closeEntry()
            }
        }

        // Wipe .secrets directory simulating full uninstall
        secretsDir.deleteRecursively()
        VaultCryptoEngine.lockVaultInMemory()
        assertFalse(VaultCryptoEngine.hasMasterKeyConfigured(context))

        // Attempting restore key unwrap with wrong PIN must fail
        val wrongEnvelope = VaultKeyEnvelope.serializer().let {
            val zis = java.util.zip.ZipInputStream(backupFile.inputStream())
            var keyText = ""
            while (true) {
                val e = zis.nextEntry ?: break
                if (e.name == VaultCryptoEngine.VAULT_KEY_FILENAME) {
                    keyText = zis.readBytes().toString(Charsets.UTF_8)
                    break
                }
            }
            kotlinx.serialization.json.Json.decodeFromString(it, keyText)
        }
        assertNull(VaultCryptoEngine.unwrapWithPin(wrongEnvelope, "9999"))
        val restoredVmk = VaultCryptoEngine.unwrapWithPin(wrongEnvelope, "4321")
        assertNotNull(restoredVmk)
        assertArrayEquals(vmk, restoredVmk)

        // Verify URI helper extension inference
        assertEquals(
            "jpg",
            FileUtil.inferExtensionFromHeaderAndHint(
                byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte()),
                "",
            ),
        )
        assertEquals(
            "mp3",
            FileUtil.inferExtensionFromHeaderAndHint(byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte()), ""),
        )
        assertEquals(
            "m4a",
            FileUtil.inferExtensionFromHeaderAndHint(
                byteArrayOf(0, 0, 0, 24, 'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte(), 'M'.code.toByte(), '4'.code.toByte(), 'A'.code.toByte(), ' '.code.toByte()),
                "",
            ),
        )
        assertEquals(Uri.fromFile(backupFile).scheme, "file")
    }
}
