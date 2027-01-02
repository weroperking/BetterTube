package com.bettertube.app.util

import android.content.Context
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.bettertube.app.database.objects.DownloadedVideoInfo
import com.bettertube.app.util.PreferenceUtil.getBoolean
import com.bettertube.app.util.PreferenceUtil.getString
import com.bettertube.app.util.PreferenceUtil.updateString
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.security.KeyStore
import java.security.SecureRandom
import java.util.Locale
import java.util.UUID
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class WrongVaultPinException(message: String = "Incorrect Vault PIN") : SecurityException(message)

@Serializable
data class VaultKeyEnvelope(
    val version: Int = 1,
    val kdfIterations: Int = 120_000,
    val saltBase64: String,
    val wrappedKeyNonceBase64: String,
    val wrappedKeyCiphertextBase64: String,
)

@Serializable
data class VaultIndexEntry(
    val blobFileName: String,
    val thumbBlobFileName: String = "",
    val videoTitle: String,
    val videoAuthor: String = "",
    val videoUrl: String = "",
    val extractor: String = "Local",
    val durationSeconds: Int = 0,
    val fileSizeBytes: Long = 0L,
    val qualityTag: String = "",
    val hasSubtitles: Boolean = false,
    val originalPath: String = "",
)

data class BtSecHeader(
    val chunkSize: Int,
    val plaintextSize: Long,
    val baseNonce: ByteArray,
)

object VaultCryptoEngine {
    const val SECRETS_DIR_NAME = ".secrets"
    const val VAULT_KEY_FILENAME = "vault.key"
    const val VAULT_INDEX_FILENAME = "vault_index.sec"
    const val ENCRYPTED_BLOB_EXTENSION = "sec"
    const val DEFAULT_CHUNK_SIZE = 64 * 1024
    const val FAST_CHUNK_SIZE = 512 * 1024
    private const val IO_BUFFER_BYTES = 256 * 1024

    private val MAGIC = byteArrayOf('B'.code.toByte(), 'T'.code.toByte(), 'S'.code.toByte(), 'E'.code.toByte(), 'C'.code.toByte(), '1'.code.toByte())
    private const val FORMAT_VERSION: Short = 1
    private const val HEADER_SIZE = 32
    private const val GCM_TAG_BITS = 128
    private const val GCM_TAG_BYTES = 16
    private const val NONCE_BYTES = 12
    private const val VMK_BYTES = 32
    private const val KEYSTORE_ALIAS = "bettertube_vault_bio_wrap_v1"

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val keyLock = Any()
    private val indexLock = Any()
    private val mirrorScheduleLock = Any()
    private val mirrorScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pendingMirrorJob: Job? = null

    @Volatile
    private var activeVmkBytes: ByteArray? = null

    fun getSecretsDir(context: Context): File =
        File(context.filesDir, SECRETS_DIR_NAME).apply {
            if (!exists()) mkdirs()
            val nomedia = File(this, ".nomedia")
            if (!nomedia.exists()) runCatching { nomedia.createNewFile() }
        }

    fun getVaultKeyFile(context: Context): File = File(getSecretsDir(context), VAULT_KEY_FILENAME)

    fun getVaultIndexFile(context: Context): File = File(getSecretsDir(context), VAULT_INDEX_FILENAME)

    fun isEncryptedVaultPath(path: String?): Boolean {
        if (path.isNullOrBlank()) return false
        val normalized = path.replace('\\', '/')
        return normalized.contains("/$SECRETS_DIR_NAME/") &&
            normalized.endsWith(".$ENCRYPTED_BLOB_EXTENSION", ignoreCase = true)
    }

    fun hasMasterKeyConfigured(context: Context): Boolean {
        val f = getVaultKeyFile(context)
        return f.isFile && f.length() > 0L
    }

    fun isUnlocked(): Boolean = activeVmkBytes != null

    fun lockVaultInMemory() {
        synchronized(keyLock) {
            activeVmkBytes?.fill(0)
            activeVmkBytes = null
        }
    }

    fun getActiveKeyIfUnlocked(): SecretKey? {
        val raw = activeVmkBytes ?: return null
        return SecretKeySpec(raw.copyOf(), "AES")
    }

    internal fun getActiveRawKeyCopy(): ByteArray? =
        synchronized(keyLock) { activeVmkBytes?.copyOf() }

    internal fun restoreUnlockedVmk(context: Context, vmkBytes: ByteArray) {
        require(vmkBytes.size == VMK_BYTES) { "Invalid VMK length" }
        synchronized(keyLock) {
            activeVmkBytes?.fill(0)
            activeVmkBytes = vmkBytes.copyOf()
            persistDeviceKeystoreWrappedVmk(vmkBytes)
        }
    }

    fun newEncryptedBlobFile(context: Context, isThumb: Boolean = false): File {
        val id = UUID.randomUUID().toString().replace("-", "")
        val suffix = if (isThumb) "_th.$ENCRYPTED_BLOB_EXTENSION" else ".$ENCRYPTED_BLOB_EXTENSION"
        return File(getSecretsDir(context), "$id$suffix")
    }

    fun ensureActiveKeyForWrite(context: Context): SecretKey {
        synchronized(keyLock) {
            activeVmkBytes?.let { return SecretKeySpec(it.copyOf(), "AES") }

            if (unlockWithDeviceKeystoreLocked(context)) {
                activeVmkBytes?.let { return SecretKeySpec(it.copyOf(), "AES") }
            }

            if (!hasMasterKeyConfigured(context)) {
                val fresh = ByteArray(VMK_BYTES).apply { SecureRandom().nextBytes(this) }
                activeVmkBytes = fresh
                persistDeviceKeystoreWrappedVmk(fresh)
                return SecretKeySpec(fresh.copyOf(), "AES")
            }

            error("Vault is locked. Unlock Vault with your PIN or biometrics first.")
        }
    }

    fun initializeOrRewrapWithPin(context: Context, pin: String) {
        synchronized(keyLock) {
            val vmk =
                activeVmkBytes
                    ?: run {
                        unlockWithDeviceKeystoreLocked(context)
                        activeVmkBytes
                    }
                    ?: ByteArray(VMK_BYTES).apply { SecureRandom().nextBytes(this) }

            activeVmkBytes = vmk
            val envelope = createPinWrappedEnvelope(vmk, pin)
            writeKeyEnvelope(getVaultKeyFile(context), envelope)
            persistDeviceKeystoreWrappedVmk(vmk)
        }
    }

    fun unlockWithPin(context: Context, pin: String): Boolean {
        synchronized(keyLock) {
            val keyFile = getVaultKeyFile(context)
            if (!keyFile.isFile) return false
            val envelope = readKeyEnvelope(keyFile) ?: return false
            val unwrapped = unwrapWithPin(envelope, pin) ?: return false
            activeVmkBytes?.fill(0)
            activeVmkBytes = unwrapped
            persistDeviceKeystoreWrappedVmk(unwrapped)
            return true
        }
    }

    fun unlockWithDeviceKeystore(context: Context): Boolean {
        synchronized(keyLock) {
            return unlockWithDeviceKeystoreLocked(context)
        }
    }

    fun unlockIfNoLockRequired(context: Context): Boolean {
        synchronized(keyLock) {
            if (activeVmkBytes != null) return true
            val passwordEnabled = VAULT_PASSWORD_ENABLED.getBoolean(true)
            val hasPin = VAULT_PIN_HASH.getString().isNotBlank()
            if (!hasPin || !passwordEnabled) {
                return unlockWithDeviceKeystoreLocked(context)
            }
            return false
        }
    }

    fun syncKeystoreConvenienceState(biometricEnabled: Boolean, passwordEnabled: Boolean) {
        synchronized(keyLock) {
            val vmk = activeVmkBytes ?: return
            if (biometricEnabled || !passwordEnabled) {
                persistDeviceKeystoreWrappedVmk(vmk)
            }
        }
    }

    internal fun createPinWrappedEnvelope(
        vmk: ByteArray,
        pin: String,
        iterations: Int = 120_000,
    ): VaultKeyEnvelope {
        val salt = ByteArray(16).apply { SecureRandom().nextBytes(this) }
        val kek = deriveKek(pin, salt, iterations)
        val nonce = ByteArray(NONCE_BYTES).apply { SecureRandom().nextBytes(this) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, kek, GCMParameterSpec(GCM_TAG_BITS, nonce))
        val wrapped = cipher.doFinal(vmk)
        return VaultKeyEnvelope(
            version = 1,
            kdfIterations = iterations,
            saltBase64 = Base64.encodeToString(salt, Base64.NO_WRAP),
            wrappedKeyNonceBase64 = Base64.encodeToString(nonce, Base64.NO_WRAP),
            wrappedKeyCiphertextBase64 = Base64.encodeToString(wrapped, Base64.NO_WRAP),
        )
    }

    internal fun unwrapWithPin(envelope: VaultKeyEnvelope, pin: String): ByteArray? =
        unwrapArbitraryBytesWithPin(envelope, pin)?.takeIf { it.size == VMK_BYTES }

    internal fun unwrapArbitraryBytesWithPin(envelope: VaultKeyEnvelope, pin: String): ByteArray? =
        runCatching {
            val salt = Base64.decode(envelope.saltBase64, Base64.NO_WRAP)
            val nonce = Base64.decode(envelope.wrappedKeyNonceBase64, Base64.NO_WRAP)
            val wrapped = Base64.decode(envelope.wrappedKeyCiphertextBase64, Base64.NO_WRAP)
            val kek = deriveKek(pin, salt, envelope.kdfIterations.coerceAtLeast(10_000))
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, kek, GCMParameterSpec(GCM_TAG_BITS, nonce))
            cipher.doFinal(wrapped)
        }.getOrNull()

    private fun deriveKek(pin: String, salt: ByteArray, iterations: Int): SecretKey {
        val spec = PBEKeySpec(pin.toCharArray(), salt, iterations, 256)
        val raw = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return SecretKeySpec(raw, "AES")
    }

    private fun readKeyEnvelope(file: File): VaultKeyEnvelope? =
        runCatching { json.decodeFromString<VaultKeyEnvelope>(file.readText(Charsets.UTF_8)) }.getOrNull()

    private fun writeKeyEnvelope(file: File, envelope: VaultKeyEnvelope) {
        file.parentFile?.mkdirs()
        file.writeText(json.encodeToString(envelope), Charsets.UTF_8)
    }

    private fun unlockWithDeviceKeystoreLocked(context: Context): Boolean {
        val encB64 = VAULT_BIO_WRAPPED_KEY.getString("")
        val ivB64 = VAULT_BIO_WRAP_IV.getString("")
        if (encB64.isBlank() || ivB64.isBlank()) return false
        val unwrapped =
            runCatching {
                val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
                val ksKey = ks.getKey(KEYSTORE_ALIAS, null) as? SecretKey ?: return@runCatching null
                val iv = Base64.decode(ivB64, Base64.NO_WRAP)
                val ciphertext = Base64.decode(encB64, Base64.NO_WRAP)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, ksKey, GCMParameterSpec(GCM_TAG_BITS, iv))
                cipher.doFinal(ciphertext).takeIf { it.size == VMK_BYTES }
            }.getOrNull() ?: return false
        activeVmkBytes?.fill(0)
        activeVmkBytes = unwrapped
        return true
    }

    private fun persistDeviceKeystoreWrappedVmk(vmk: ByteArray) {
        runCatching {
            val ksKey = getOrCreateKeystoreWrapKey() ?: return
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, ksKey)
            val encrypted = cipher.doFinal(vmk)
            val iv = cipher.iv
            VAULT_BIO_WRAPPED_KEY.updateString(Base64.encodeToString(encrypted, Base64.NO_WRAP))
            VAULT_BIO_WRAP_IV.updateString(Base64.encodeToString(iv, Base64.NO_WRAP))
        }
    }

    private fun getOrCreateKeystoreWrapKey(): SecretKey? =
        runCatching {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            (ks.getKey(KEYSTORE_ALIAS, null) as? SecretKey)?.let { return@runCatching it }
            val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            val spec =
                KeyGenParameterSpec.Builder(
                    KEYSTORE_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .setUserAuthenticationRequired(false)
                    .build()
            gen.init(spec)
            gen.generateKey()
        }.getOrNull()

    // ==================== Chunked AES-256-GCM Media Format (BTSEC1) ====================

    fun encryptStreamToFile(
        input: InputStream,
        destSecFile: File,
        key: SecretKey,
        chunkSize: Int = DEFAULT_CHUNK_SIZE,
    ): Long {
        destSecFile.parentFile?.mkdirs()
        val baseNonce = ByteArray(NONCE_BYTES).apply { SecureRandom().nextBytes(this) }
        val inBuf = ByteArray(chunkSize)
        val outBuf = ByteArray(chunkSize + GCM_TAG_BYTES)
        val chunkNonce = ByteArray(NONCE_BYTES)
        val aadBuf = ByteArray(8)
        var totalPlaintext = 0L
        var chunkIndex = 0L

        val tmpOut = File(destSecFile.parentFile, "${destSecFile.name}.tmp")
        try {
            val headerBuf = ByteBuffer.allocate(HEADER_SIZE).apply {
                put(MAGIC)
                putShort(FORMAT_VERSION)
                putInt(chunkSize)
                putLong(0L)
                put(baseNonce)
            }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            BufferedOutputStream(FileOutputStream(tmpOut), IO_BUFFER_BYTES).use { out ->
                out.write(headerBuf.array())
                while (true) {
                    var filled = 0
                    while (filled < chunkSize) {
                        val read = input.read(inBuf, filled, chunkSize - filled)
                        if (read == -1) break
                        filled += read
                    }
                    if (filled == 0) break

                    writeLongBigEndian(chunkIndex, aadBuf)
                    deriveChunkNonceInto(baseNonce, aadBuf, chunkNonce)
                    cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, chunkNonce))
                    cipher.updateAAD(aadBuf)
                    val written = cipher.doFinal(inBuf, 0, filled, outBuf, 0)
                    out.write(outBuf, 0, written)

                    totalPlaintext += filled
                    chunkIndex++
                    if (filled < chunkSize) break
                }
                out.flush()
            }

            RandomAccessFile(tmpOut, "rw").use { raf ->
                raf.seek(12L)
                raf.writeLong(totalPlaintext)
            }
            if (destSecFile.exists()) destSecFile.delete()
            check(tmpOut.renameTo(destSecFile)) { "Failed to finalize encrypted vault file" }
            return totalPlaintext
        } catch (t: Throwable) {
            tmpOut.delete()
            throw t
        }
    }

    fun encryptBytesToFile(
        plaintext: ByteArray,
        destSecFile: File,
        key: SecretKey,
        chunkSize: Int = DEFAULT_CHUNK_SIZE,
    ): Long = plaintext.inputStream().use { encryptStreamToFile(it, destSecFile, key, chunkSize) }

    fun decryptFileToBytes(secFile: File, key: SecretKey): ByteArray {
        val header = readHeader(secFile)
        val estSize = header.plaintextSize.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
        val out = ByteArrayOutputStream(estSize)
        decryptFileToStream(secFile, out, key)
        return out.toByteArray()
    }

    fun decryptFileToStream(secFile: File, output: OutputStream, key: SecretKey): Long {
        val header = readHeader(secFile)
        if (header.plaintextSize == 0L) return 0L
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val chunkCount = ((header.plaintextSize + header.chunkSize - 1L) / header.chunkSize)
        val encBuf = ByteArray(header.chunkSize + GCM_TAG_BYTES)
        val plainBuf = ByteArray(header.chunkSize)
        val chunkNonce = ByteArray(NONCE_BYTES)
        val aadBuf = ByteArray(8)
        var remaining = header.plaintextSize
        var totalWritten = 0L

        BufferedInputStream(FileInputStream(secFile), IO_BUFFER_BYTES).use { input ->
            var skipped = 0L
            while (skipped < HEADER_SIZE.toLong()) {
                val s = input.skip(HEADER_SIZE.toLong() - skipped)
                if (s > 0L) {
                    skipped += s
                } else {
                    if (input.read() == -1) error("Unexpected EOF reading vault header")
                    skipped++
                }
            }
            val bufferedOut =
                if (output is BufferedOutputStream || output is ByteArrayOutputStream) {
                    output
                } else {
                    BufferedOutputStream(output, IO_BUFFER_BYTES)
                }
            for (c in 0L until chunkCount) {
                val expectedPlain = minOf(header.chunkSize.toLong(), remaining).toInt()
                val encLen = expectedPlain + GCM_TAG_BYTES
                var readTotal = 0
                while (readTotal < encLen) {
                    val r = input.read(encBuf, readTotal, encLen - readTotal)
                    if (r == -1) error("Unexpected EOF decrypting vault chunk $c")
                    readTotal += r
                }
                writeLongBigEndian(c, aadBuf)
                deriveChunkNonceInto(header.baseNonce, aadBuf, chunkNonce)
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, chunkNonce))
                cipher.updateAAD(aadBuf)
                val plainLen = cipher.doFinal(encBuf, 0, encLen, plainBuf, 0)
                bufferedOut.write(plainBuf, 0, plainLen)
                totalWritten += plainLen
                remaining -= plainLen
            }
            if (bufferedOut !== output) {
                bufferedOut.flush()
            }
        }
        return totalWritten
    }

    fun readHeader(secFile: File): BtSecHeader {
        RandomAccessFile(secFile, "r").use { raf ->
            return readHeaderFromRaf(raf)
        }
    }

    fun isBtSecFile(file: File): Boolean {
        if (!file.isFile || file.length() < HEADER_SIZE) return false
        return runCatching {
            FileInputStream(file).use { fis ->
                val head = ByteArray(MAGIC.size)
                fis.read(head) == MAGIC.size && head.contentEquals(MAGIC)
            }
        }.getOrDefault(false)
    }

    internal fun readHeaderFromRaf(raf: RandomAccessFile): BtSecHeader {
        raf.seek(0L)
        val raw = ByteArray(HEADER_SIZE)
        raf.readFully(raw)
        val buf = ByteBuffer.wrap(raw)
        val magic = ByteArray(MAGIC.size)
        buf.get(magic)
        require(magic.contentEquals(MAGIC)) { "Invalid vault file format" }
        val version = buf.getShort()
        require(version == FORMAT_VERSION) { "Unsupported vault file version: $version" }
        val chunkSize = buf.getInt()
        require(chunkSize > 0) { "Invalid chunk size" }
        val plaintextSize = buf.getLong()
        require(plaintextSize >= 0L) { "Invalid plaintext size" }
        val baseNonce = ByteArray(NONCE_BYTES)
        buf.get(baseNonce)
        return BtSecHeader(chunkSize = chunkSize, plaintextSize = plaintextSize, baseNonce = baseNonce)
    }

    fun decryptChunk(
        raf: RandomAccessFile,
        header: BtSecHeader,
        chunkIndex: Long,
        key: SecretKey,
    ): ByteArray {
        val startPlain = chunkIndex * header.chunkSize.toLong()
        require(startPlain < header.plaintextSize) { "Chunk index $chunkIndex out of bounds" }
        val expectedPlain = minOf(header.chunkSize.toLong(), header.plaintextSize - startPlain).toInt()
        val encChunkSize = expectedPlain + GCM_TAG_BYTES
        val encOffset = HEADER_SIZE.toLong() + chunkIndex * (header.chunkSize.toLong() + GCM_TAG_BYTES)

        val encBuf = ByteArray(encChunkSize)
        raf.seek(encOffset)
        raf.readFully(encBuf)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val chunkNonce = deriveChunkNonce(header.baseNonce, chunkIndex)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, chunkNonce))
        cipher.updateAAD(longToBytes(chunkIndex))
        return cipher.doFinal(encBuf)
    }

    internal fun deriveChunkNonce(baseNonce: ByteArray, chunkIndex: Long): ByteArray {
        val out = ByteArray(baseNonce.size)
        val idxBytes = longToBytes(chunkIndex)
        deriveChunkNonceInto(baseNonce, idxBytes, out)
        return out
    }

    private fun deriveChunkNonceInto(baseNonce: ByteArray, idxBytes: ByteArray, out: ByteArray) {
        System.arraycopy(baseNonce, 0, out, 0, baseNonce.size)
        for (i in 0 until 8) {
            out[4 + i] = (out[4 + i].toInt() xor idxBytes[i].toInt()).toByte()
        }
    }

    private fun writeLongBigEndian(value: Long, dest: ByteArray) {
        var v = value
        for (i in 7 downTo 0) {
            dest[i] = (v and 0xFFL).toByte()
            v = v ushr 8
        }
    }

    private fun longToBytes(value: Long): ByteArray =
        ByteArray(8).also { writeLongBigEndian(value, it) }

    // ==================== Encrypted Metadata Index ====================

    fun saveVaultIndex(context: Context, items: List<DownloadedVideoInfo>, key: SecretKey) {
        synchronized(indexLock) {
            val secretsDir = getSecretsDir(context).absolutePath
            val entries =
                items
                    .filter { it.isVaulted && !it.isTrashed }
                    .map { info ->
                        val blobName = File(info.videoPath).name
                        val thumbName =
                            info.thumbnailUrl
                                .takeIf { it.isNotBlank() && isEncryptedVaultPath(it) && File(it).parentFile?.absolutePath == secretsDir }
                                ?.let { File(it).name }
                                .orEmpty()
                        VaultIndexEntry(
                            blobFileName = blobName,
                            thumbBlobFileName = thumbName,
                            videoTitle = info.videoTitle,
                            videoAuthor = info.videoAuthor,
                            videoUrl = info.videoUrl,
                            extractor = info.extractor,
                            durationSeconds = info.durationSeconds,
                            fileSizeBytes = info.fileSizeBytes,
                            qualityTag = info.qualityTag,
                            hasSubtitles = info.hasSubtitles,
                            originalPath = info.originalPath,
                        )
                    }
            val payload = json.encodeToString(entries).toByteArray(Charsets.UTF_8)
            encryptBytesToFile(payload, getVaultIndexFile(context), key)
        }
    }

    fun loadVaultIndex(context: Context, key: SecretKey): List<VaultIndexEntry> {
        synchronized(indexLock) {
            val indexFile = getVaultIndexFile(context)
            if (!indexFile.isFile || !isBtSecFile(indexFile)) return emptyList()
            return runCatching {
                val raw = decryptFileToBytes(indexFile, key).toString(Charsets.UTF_8)
                json.decodeFromString<List<VaultIndexEntry>>(raw)
            }.getOrDefault(emptyList())
        }
    }

    suspend fun syncVaultIndexFromDatabase(context: Context) {
        withContext(Dispatchers.IO) {
            val key = getActiveKeyIfUnlocked() ?: return@withContext
            val vaulted = DatabaseUtil.getVaultItems()
            saveVaultIndex(context, vaulted, key)
            VaultEccMirror.syncMirror(context)
        }
    }

    /**
     * Persists the lightweight encrypted index immediately (<5ms) and coalesces the heavy ECC
     * mirror sync (EC P-256 + MediaStore/SAF blob copies) onto a background coroutine so Vault
     * lock, share, delete, unlock, and rename actions complete instantly.
     */
    suspend fun syncVaultIndexAndScheduleMirror(context: Context) {
        withContext(Dispatchers.IO) {
            val key = getActiveKeyIfUnlocked() ?: return@withContext
            val vaulted = DatabaseUtil.getVaultItems()
            saveVaultIndex(context, vaulted, key)
            scheduleAsyncMirrorSync(context.applicationContext)
        }
    }

    fun scheduleAsyncMirrorSync(appContext: Context, debounceMs: Long = 250L) {
        synchronized(mirrorScheduleLock) {
            pendingMirrorJob?.cancel()
            pendingMirrorJob =
                mirrorScope.launch {
                    delay(debounceMs)
                    runCatching { VaultEccMirror.syncMirror(appContext) }
                }
        }
    }

    /**
     * Self-heals missing Room rows after an APK update, backup restore, or schema migration by
     * reconciling `vault_index.sec` and any orphan `.sec` blobs inside `.secrets/`.
     */
    suspend fun recoverMissingDatabaseEntriesFromIndex(context: Context): Int =
        withContext(Dispatchers.IO) {
            val key = getActiveKeyIfUnlocked() ?: return@withContext 0
            val secretsDir = getSecretsDir(context)
            val existingPaths = DatabaseUtil.getAllDownloadRecords().mapTo(HashSet()) { it.videoPath }
            var recoveredCount = 0

            val entries = loadVaultIndex(context, key)
            entries.forEach { entry ->
                val blobFile = File(secretsDir, entry.blobFileName)
                if (!blobFile.isFile || !isBtSecFile(blobFile)) return@forEach
                val absPath = blobFile.absolutePath
                if (absPath in existingPaths) return@forEach

                val thumbPath =
                    entry.thumbBlobFileName
                        .takeIf { it.isNotBlank() }
                        ?.let { File(secretsDir, it) }
                        ?.takeIf { it.isFile && isBtSecFile(it) }
                        ?.absolutePath
                        .orEmpty()

                DatabaseUtil.insertInfoReturning(
                    DownloadedVideoInfo(
                        id = 0,
                        videoTitle = entry.videoTitle.ifBlank { blobFile.nameWithoutExtension },
                        videoAuthor = entry.videoAuthor,
                        videoUrl = entry.videoUrl,
                        thumbnailUrl = thumbPath,
                        videoPath = absPath,
                        extractor = entry.extractor.ifBlank { "Vault" },
                        durationSeconds = entry.durationSeconds,
                        fileSizeBytes = entry.fileSizeBytes,
                        qualityTag = entry.qualityTag,
                        hasSubtitles = entry.hasSubtitles,
                        isTrashed = false,
                        trashedAtMillis = 0L,
                        isVaulted = true,
                        originalPath = entry.originalPath,
                    )
                )
                existingPaths += absPath
                recoveredCount++
            }

            secretsDir.listFiles()?.forEach { blob ->
                if (
                    blob.isFile &&
                        blob.name.endsWith(".$ENCRYPTED_BLOB_EXTENSION", ignoreCase = true) &&
                        !blob.name.endsWith("_th.$ENCRYPTED_BLOB_EXTENSION", ignoreCase = true) &&
                        blob.name != VAULT_INDEX_FILENAME &&
                        blob.absolutePath !in existingPaths &&
                        isBtSecFile(blob)
                ) {
                    val header = runCatching { readHeader(blob) }.getOrNull() ?: return@forEach
                    DatabaseUtil.insertInfoReturning(
                        DownloadedVideoInfo(
                            id = 0,
                            videoTitle = blob.nameWithoutExtension,
                            videoAuthor = "",
                            videoUrl = "",
                            thumbnailUrl = "",
                            videoPath = blob.absolutePath,
                            extractor = "Vault",
                            durationSeconds = 0,
                            fileSizeBytes = header.plaintextSize,
                            qualityTag = "",
                            hasSubtitles = false,
                            isTrashed = false,
                            trashedAtMillis = 0L,
                            isVaulted = true,
                            originalPath = "",
                        )
                    )
                    existingPaths += blob.absolutePath
                    recoveredCount++
                }
            }

            if (recoveredCount > 0) {
                syncVaultIndexFromDatabase(context)
            }
            recoveredCount
        }

    // ==================== .btvault Encrypted Backup Export & Restore ====================

    suspend fun exportEncryptedBackup(context: Context, destUri: Uri): Result<Int> =
        runCatching {
            val secretsDir = getSecretsDir(context)
            val keyFile = getVaultKeyFile(context)
            require(keyFile.isFile && keyFile.length() > 0L) {
                "Set a Vault PIN before exporting an encrypted backup."
            }

            syncVaultIndexFromDatabase(context)

            val mediaBlobs =
                secretsDir
                    .listFiles()
                    ?.filter { file ->
                        file.isFile &&
                            file.name.endsWith(".$ENCRYPTED_BLOB_EXTENSION", ignoreCase = true) &&
                            file.name != VAULT_INDEX_FILENAME
                    }
                    .orEmpty()

            val os =
                context.contentResolver.openOutputStream(destUri)
                    ?: error("Unable to open backup destination")

            ZipOutputStream(BufferedOutputStream(os, 256 * 1024)).use { zip ->
                zip.setLevel(Deflater.NO_COMPRESSION)
                writeFileToZip(zip, VAULT_KEY_FILENAME, keyFile)
                val indexFile = getVaultIndexFile(context)
                if (indexFile.isFile) {
                    writeFileToZip(zip, VAULT_INDEX_FILENAME, indexFile)
                }
                mediaBlobs.forEach { blob ->
                    writeFileToZip(zip, "blobs/${blob.name}", blob)
                }
            }
            mediaBlobs.count { !it.name.endsWith("_th.$ENCRYPTED_BLOB_EXTENSION") }
        }

    suspend fun restoreEncryptedBackup(
        context: Context,
        srcUri: Uri,
        pin: String,
    ): Result<Int> =
        runCatching {
            require(pin.length == 4 && pin.all { it.isDigit() }) { "PIN must be 4 digits" }
            val stagingDir = File(context.cacheDir, "btvault_restore_${System.currentTimeMillis()}")
            val stagingBlobsDir = File(stagingDir, "blobs").apply { mkdirs() }
            try {
                val inputStream =
                    context.contentResolver.openInputStream(srcUri)
                        ?: error("Unable to open backup file")

                ZipInputStream(BufferedInputStream(inputStream, 256 * 1024)).use { zip ->
                    val buffer = ByteArray(128 * 1024)
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        if (entry.isDirectory) {
                            zip.closeEntry()
                            continue
                        }
                        val name = entry.name.replace('\\', '/')
                        if (name.contains("..") || name.startsWith("/")) {
                            zip.closeEntry()
                            continue
                        }
                        val outFile: File? =
                            when {
                                name == VAULT_KEY_FILENAME -> File(stagingDir, VAULT_KEY_FILENAME)
                                name == VAULT_INDEX_FILENAME -> File(stagingDir, VAULT_INDEX_FILENAME)
                                name.startsWith("blobs/") -> {
                                    val simple = name.removePrefix("blobs/")
                                    if (simple.isNotBlank() && !simple.contains('/')) {
                                        File(stagingBlobsDir, simple)
                                    } else {
                                        null
                                    }
                                }
                                else -> null
                            }
                        if (outFile != null) {
                            outFile.parentFile?.mkdirs()
                            outFile.outputStream().use { out ->
                                while (true) {
                                    val read = zip.read(buffer)
                                    if (read == -1) break
                                    out.write(buffer, 0, read)
                                }
                            }
                        }
                        zip.closeEntry()
                    }
                }

                val stagedKeyFile = File(stagingDir, VAULT_KEY_FILENAME)
                if (!stagedKeyFile.isFile) {
                    error("Selected file is not a valid BetterTube Vault backup")
                }
                val envelope =
                    readKeyEnvelope(stagedKeyFile)
                        ?: error("Backup key envelope is corrupted")
                val vmkBytes =
                    unwrapWithPin(envelope, pin)
                        ?: throw WrongVaultPinException()
                val restoredKey = SecretKeySpec(vmkBytes, "AES")

                val secretsDir = getSecretsDir(context)
                stagedKeyFile.copyTo(getVaultKeyFile(context), overwrite = true)

                val stagedIndex = File(stagingDir, VAULT_INDEX_FILENAME)
                if (stagedIndex.isFile) {
                    stagedIndex.copyTo(getVaultIndexFile(context), overwrite = true)
                }

                stagingBlobsDir.listFiles()?.forEach { blob ->
                    if (blob.isFile && blob.name.endsWith(".$ENCRYPTED_BLOB_EXTENSION", ignoreCase = true)) {
                        val destBlob = File(secretsDir, blob.name)
                        blob.copyTo(destBlob, overwrite = true)
                    }
                }

                synchronized(keyLock) {
                    activeVmkBytes?.fill(0)
                    activeVmkBytes = vmkBytes
                    persistDeviceKeystoreWrappedVmk(vmkBytes)
                }

                // Sync PIN verifier & Vault unlock preferences on restored app install
                VaultSecurityUtil.recordRestoredPinVerifier(pin)

                val existingPaths = DatabaseUtil.getVaultItems().map { it.videoPath }.toHashSet()
                val entries = loadVaultIndex(context, restoredKey)
                var restoredCount = 0

                if (entries.isNotEmpty()) {
                    entries.forEach { entry ->
                        val blobFile = File(secretsDir, entry.blobFileName)
                        if (!blobFile.isFile) return@forEach
                        val absPath = blobFile.absolutePath
                        if (absPath in existingPaths) return@forEach

                        val thumbPath =
                            entry.thumbBlobFileName
                                .takeIf { it.isNotBlank() }
                                ?.let { File(secretsDir, it) }
                                ?.takeIf { it.isFile }
                                ?.absolutePath
                                .orEmpty()

                        DatabaseUtil.insertInfoReturning(
                            DownloadedVideoInfo(
                                id = 0,
                                videoTitle = entry.videoTitle,
                                videoAuthor = entry.videoAuthor,
                                videoUrl = entry.videoUrl,
                                thumbnailUrl = thumbPath,
                                videoPath = absPath,
                                extractor = entry.extractor,
                                durationSeconds = entry.durationSeconds,
                                fileSizeBytes = entry.fileSizeBytes,
                                qualityTag = entry.qualityTag,
                                hasSubtitles = entry.hasSubtitles,
                                isTrashed = false,
                                trashedAtMillis = 0L,
                                isVaulted = true,
                                originalPath = entry.originalPath,
                            )
                        )
                        existingPaths += absPath
                        restoredCount++
                    }
                } else {
                    // Fallback: recover orphaned encrypted blobs even if index was absent
                    secretsDir.listFiles()?.forEach { blob ->
                        if (
                            blob.isFile &&
                                blob.name.endsWith(".$ENCRYPTED_BLOB_EXTENSION", ignoreCase = true) &&
                                !blob.name.endsWith("_th.$ENCRYPTED_BLOB_EXTENSION", ignoreCase = true) &&
                                blob.name != VAULT_INDEX_FILENAME &&
                                blob.absolutePath !in existingPaths
                        ) {
                            val header = runCatching { readHeader(blob) }.getOrNull()
                            DatabaseUtil.insertInfoReturning(
                                DownloadedVideoInfo(
                                    id = 0,
                                    videoTitle = blob.nameWithoutExtension,
                                    videoAuthor = "",
                                    videoUrl = "",
                                    thumbnailUrl = "",
                                    videoPath = blob.absolutePath,
                                    extractor = "Vault",
                                    durationSeconds = 0,
                                    fileSizeBytes = header?.plaintextSize ?: blob.length(),
                                    qualityTag = "",
                                    hasSubtitles = false,
                                    isTrashed = false,
                                    trashedAtMillis = 0L,
                                    isVaulted = true,
                                    originalPath = "",
                                )
                            )
                            existingPaths += blob.absolutePath
                            restoredCount++
                        }
                    }
                }

                syncVaultIndexFromDatabase(context)
                restoredCount
            } finally {
                stagingDir.deleteRecursively()
            }
        }

    private fun writeFileToZip(zip: ZipOutputStream, entryName: String, file: File) {
        val entry = ZipEntry(entryName)
        zip.putNextEntry(entry)
        val buf = ByteArray(256 * 1024)
        file.inputStream().use { input ->
            while (true) {
                val read = input.read(buf)
                if (read == -1) break
                zip.write(buf, 0, read)
            }
        }
        zip.closeEntry()
    }
}
