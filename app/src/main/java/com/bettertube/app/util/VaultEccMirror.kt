package com.bettertube.app.util

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import androidx.documentfile.provider.DocumentFile
import com.bettertube.app.database.objects.DownloadedVideoInfo
import com.bettertube.app.util.PreferenceUtil.getString
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class EciesSealedPayload(
    val curve: String = "secp256r1",
    val ephemeralPublicKeyBase64: String,
    val saltBase64: String,
    val ivBase64: String,
    val ciphertextBase64: String,
)

@Serializable
data class VaultEccIdentity(
    val version: Int = 1,
    val curve: String = "secp256r1",
    val ecPublicKeyBase64: String,
    val wrappedEcPrivateKey: VaultKeyEnvelope,
)

@Serializable
data class VaultEccSecretSnapshot(
    val version: Int = 1,
    val updatedAtMillis: Long = System.currentTimeMillis(),
    val vmkBase64: String,
    val vaultKeyEnvelope: VaultKeyEnvelope? = null,
    val items: List<VaultIndexEntry> = emptyList(),
)

@Serializable
data class VaultEccManifest(
    val version: Int = 1,
    val updatedAtMillis: Long = System.currentTimeMillis(),
    val itemCount: Int = 0,
    val ecPublicKeyBase64: String,
    val wrappedEcPrivateKey: VaultKeyEnvelope,
    val sealedSnapshot: EciesSealedPayload,
    val vaultKeyEnvelope: VaultKeyEnvelope? = null,
    val blobFileNames: List<String> = emptyList(),
)

enum class VaultEccMirrorSourceType {
    ExternalDirectory,
    NoBackupDirectory,
    MediaStoreDownloads,
    SafTree,
}

data class VaultEccMirrorCandidate(
    val manifest: VaultEccManifest,
    val sourceType: VaultEccMirrorSourceType,
    val directoryPath: String? = null,
    val manifestFilePath: String? = null,
    val treeUriString: String? = null,
    val folderDocUriString: String? = null,
    val mediaStoreManifestUriString: String? = null,
)

data class VaultEccMirrorStatus(
    val hasMirror: Boolean = false,
    val itemCount: Int = 0,
    val updatedAtMillis: Long = 0L,
    val sourceType: VaultEccMirrorSourceType? = null,
    val candidate: VaultEccMirrorCandidate? = null,
)

object VaultEccMirror {
    private const val EC_CURVE = "secp256r1"
    private const val IDENTITY_FILENAME = "vault_ecc_identity.json"
    private const val NOBACKUP_DIR_NAME = ".vault_ecc"
    private const val MANIFEST_FILENAME = "vault_ecc_manifest.btecc"
    private const val MEDIASTORE_MANIFEST_FILENAME = "bettertube_vault_ecc.btecc"
    private const val MEDIASTORE_BLOB_SUFFIX = ".btsec"
    private const val HKDF_INFO_PREFIX = "BetterTube-Vault-ECIES-v1"
    private const val GCM_TAG_BITS = 128
    private const val GCM_IV_BYTES = 12
    private const val HKDF_SALT_BYTES = 16

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val mirrorMutex = Mutex()
    private val random = SecureRandom()

    private val _mirrorStatus = MutableStateFlow<VaultEccMirrorStatus?>(null)
    val mirrorStatus: StateFlow<VaultEccMirrorStatus?> = _mirrorStatus.asStateFlow()

    fun getIdentityFile(context: Context): File =
        File(VaultCryptoEngine.getSecretsDir(context), IDENTITY_FILENAME)

    fun getNoBackupMirrorDir(context: Context): File =
        File(context.noBackupFilesDir, NOBACKUP_DIR_NAME).apply {
            if (!exists()) runCatching { mkdirs() }
        }

    fun getExternalMirrorDir(): File =
        File(
            FileUtil.getBetterTubeRootDirectory(ensureExists = false),
            FileUtil.BETTERTUBE_VAULT_MIRROR_FOLDER,
        )

    fun getLegacyExternalMirrorDir(): File =
        File(FileUtil.getLegacyBetterTubeRootDirectory(), FileUtil.BETTERTUBE_VAULT_MIRROR_FOLDER)

    // ==================== ECC P-256 + ECIES (ECDH + HKDF-SHA256 + AES-GCM) ====================

    internal fun generateEcIdentity(pin: String, iterations: Int = 120_000): VaultEccIdentity {
        val gen = KeyPairGenerator.getInstance("EC")
        gen.initialize(ECGenParameterSpec(EC_CURVE), random)
        val kp = gen.generateKeyPair()
        val pubB64 = Base64.encodeToString(kp.public.encoded, Base64.NO_WRAP)
        val privBytes = kp.private.encoded
        val wrappedPriv =
            try {
                VaultCryptoEngine.createPinWrappedEnvelope(privBytes, pin, iterations)
            } finally {
                privBytes.fill(0)
            }
        return VaultEccIdentity(
            ecPublicKeyBase64 = pubB64,
            wrappedEcPrivateKey = wrappedPriv,
        )
    }

    internal fun decodeEcPublicKey(base64: String): PublicKey {
        val raw = Base64.decode(base64, Base64.NO_WRAP)
        return KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(raw))
    }

    internal fun unwrapEcPrivateKey(wrapped: VaultKeyEnvelope, pin: String): PrivateKey? {
        val privBytes = VaultCryptoEngine.unwrapArbitraryBytesWithPin(wrapped, pin) ?: return null
        return try {
            KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(privBytes))
        } catch (_: Throwable) {
            null
        } finally {
            privBytes.fill(0)
        }
    }

    internal fun eciesEncrypt(plaintext: ByteArray, recipientPublicKey: PublicKey): EciesSealedPayload {
        val gen = KeyPairGenerator.getInstance("EC")
        gen.initialize(ECGenParameterSpec(EC_CURVE), random)
        val ephemeral = gen.generateKeyPair()
        val ephPubEncoded = ephemeral.public.encoded

        val ka = KeyAgreement.getInstance("ECDH")
        ka.init(ephemeral.private)
        ka.doPhase(recipientPublicKey, true)
        val sharedSecret = ka.generateSecret()

        val salt = ByteArray(HKDF_SALT_BYTES).apply { random.nextBytes(this) }
        val aesKey = deriveEciesAesKey(sharedSecret, salt, ephPubEncoded)
        sharedSecret.fill(0)

        val iv = ByteArray(GCM_IV_BYTES).apply { random.nextBytes(this) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, aesKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD(ephPubEncoded)
        val ciphertext = cipher.doFinal(plaintext)

        return EciesSealedPayload(
            curve = EC_CURVE,
            ephemeralPublicKeyBase64 = Base64.encodeToString(ephPubEncoded, Base64.NO_WRAP),
            saltBase64 = Base64.encodeToString(salt, Base64.NO_WRAP),
            ivBase64 = Base64.encodeToString(iv, Base64.NO_WRAP),
            ciphertextBase64 = Base64.encodeToString(ciphertext, Base64.NO_WRAP),
        )
    }

    internal fun eciesDecrypt(payload: EciesSealedPayload, recipientPrivateKey: PrivateKey): ByteArray {
        val ephPubEncoded = Base64.decode(payload.ephemeralPublicKeyBase64, Base64.NO_WRAP)
        val ephPublicKey =
            KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(ephPubEncoded))

        val ka = KeyAgreement.getInstance("ECDH")
        ka.init(recipientPrivateKey)
        ka.doPhase(ephPublicKey, true)
        val sharedSecret = ka.generateSecret()

        val salt = Base64.decode(payload.saltBase64, Base64.NO_WRAP)
        val aesKey = deriveEciesAesKey(sharedSecret, salt, ephPubEncoded)
        sharedSecret.fill(0)

        val iv = Base64.decode(payload.ivBase64, Base64.NO_WRAP)
        val ciphertext = Base64.decode(payload.ciphertextBase64, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, aesKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD(ephPubEncoded)
        return cipher.doFinal(ciphertext)
    }

    private fun deriveEciesAesKey(
        sharedSecret: ByteArray,
        salt: ByteArray,
        ephemeralPubEncoded: ByteArray,
    ): SecretKey {
        // HKDF-Extract: PRK = HMAC-SHA256(salt, IKM)
        val extractMac = Mac.getInstance("HmacSHA256")
        extractMac.init(SecretKeySpec(salt, "HmacSHA256"))
        val prk = extractMac.doFinal(sharedSecret)

        // HKDF-Expand (1 block = 32 bytes): T(1) = HMAC-SHA256(PRK, info || 0x01)
        val infoPrefix = HKDF_INFO_PREFIX.toByteArray(Charsets.UTF_8)
        val expandInput = ByteBuffer.allocate(infoPrefix.size + ephemeralPubEncoded.size + 1)
            .put(infoPrefix)
            .put(ephemeralPubEncoded)
            .put(0x01.toByte())
            .array()
        val expandMac = Mac.getInstance("HmacSHA256")
        expandMac.init(SecretKeySpec(prk, "HmacSHA256"))
        val okm = expandMac.doFinal(expandInput)
        prk.fill(0)
        return SecretKeySpec(okm, "AES")
    }

    // ==================== Identity & Mirror Sync ====================

    fun ensureIdentityWithPin(context: Context, pin: String) {
        if (pin.length != 4 || !pin.all { it.isDigit() }) return
        val identityFile = getIdentityFile(context)
        val existing = readIdentity(identityFile)
        val updated =
            if (existing != null) {
                val unwrappedPriv = VaultCryptoEngine.unwrapArbitraryBytesWithPin(existing.wrappedEcPrivateKey, pin)
                if (unwrappedPriv != null) {
                    unwrappedPriv.fill(0)
                    return
                }
                // PIN was changed — re-wrap the existing private key if already unlocked? No,
                // keep the same EC public keypair if we generated fresh or try existing; wait:
                // on PIN change, VaultCryptoEngine initializes/rewraps VMK, and if private key
                // wasn't unwrapped with new PIN, rotate identity cleanly.
                generateEcIdentity(pin)
            } else {
                generateEcIdentity(pin)
            }
        writeIdentity(identityFile, updated)
    }

    fun rewrapOrRotateIdentityOnPinChange(
        context: Context,
        oldPin: String?,
        newPin: String,
    ) {
        val identityFile = getIdentityFile(context)
        val existing = readIdentity(identityFile)
        val existingPrivBytes =
            if (existing != null && !oldPin.isNullOrBlank()) {
                VaultCryptoEngine.unwrapArbitraryBytesWithPin(existing.wrappedEcPrivateKey, oldPin)
            } else {
                null
            }
        val nextIdentity =
            if (existing != null && existingPrivBytes != null) {
                try {
                    VaultEccIdentity(
                        ecPublicKeyBase64 = existing.ecPublicKeyBase64,
                        wrappedEcPrivateKey =
                            VaultCryptoEngine.createPinWrappedEnvelope(existingPrivBytes, newPin),
                    )
                } finally {
                    existingPrivBytes.fill(0)
                }
            } else {
                generateEcIdentity(newPin)
            }
        writeIdentity(identityFile, nextIdentity)
    }

    suspend fun syncMirror(context: Context): Boolean =
        withContext(Dispatchers.IO) {
            mirrorMutex.withLock {
                syncMirrorLocked(context)
            }
        }

    internal suspend fun syncMirrorLocked(context: Context): Boolean {
        val vmkBytes = VaultCryptoEngine.getActiveRawKeyCopy() ?: return false
        val identity = readIdentity(getIdentityFile(context)) ?: return false
        val pubKey = runCatching { decodeEcPublicKey(identity.ecPublicKeyBase64) }.getOrNull()
            ?: return false

        val secretsDir = VaultCryptoEngine.getSecretsDir(context)
        val activeKey = SecretKeySpec(vmkBytes, "AES")
        val vaultedItems =
            runCatching { DatabaseUtil.getVaultItems() }
                .getOrDefault(emptyList())
                .filter { it.isVaulted && !it.isTrashed }

        val entries =
            if (vaultedItems.isNotEmpty()) {
                vaultedItems.mapNotNull { info ->
                    val blobFile = File(info.videoPath)
                    if (!blobFile.isFile || !VaultCryptoEngine.isBtSecFile(blobFile)) return@mapNotNull null
                    val thumbName =
                        info.thumbnailUrl
                            .takeIf {
                                it.isNotBlank() &&
                                    VaultCryptoEngine.isEncryptedVaultPath(it) &&
                                    File(it).isFile
                            }
                            ?.let { File(it).name }
                            .orEmpty()
                    VaultIndexEntry(
                        blobFileName = blobFile.name,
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
            } else {
                VaultCryptoEngine.loadVaultIndex(context, activeKey)
            }

        val blobNames =
            entries
                .flatMap { entry ->
                    listOfNotNull(
                        entry.blobFileName.takeIf { it.isNotBlank() },
                        entry.thumbBlobFileName.takeIf { it.isNotBlank() },
                    )
                }
                .distinct()

        val keyEnvelope =
            VaultCryptoEngine.getVaultKeyFile(context)
                .takeIf { it.isFile }
                ?.let { file ->
                    runCatching {
                        json.decodeFromString<VaultKeyEnvelope>(file.readText(Charsets.UTF_8))
                    }.getOrNull()
                }

        val now = System.currentTimeMillis()
        val snapshot =
            VaultEccSecretSnapshot(
                updatedAtMillis = now,
                vmkBase64 = Base64.encodeToString(vmkBytes, Base64.NO_WRAP),
                vaultKeyEnvelope = keyEnvelope,
                items = entries,
            )
        vmkBytes.fill(0)

        val snapshotBytes = json.encodeToString(snapshot).toByteArray(Charsets.UTF_8)
        val sealedSnapshot = eciesEncrypt(snapshotBytes, pubKey)
        snapshotBytes.fill(0)

        val manifest =
            VaultEccManifest(
                updatedAtMillis = now,
                itemCount = entries.size,
                ecPublicKeyBase64 = identity.ecPublicKeyBase64,
                wrappedEcPrivateKey = identity.wrappedEcPrivateKey,
                sealedSnapshot = sealedSnapshot,
                vaultKeyEnvelope = keyEnvelope,
                blobFileNames = blobNames,
            )
        val manifestJson = json.encodeToString(manifest)

        var syncedAny = false

        // 1. No-backup private mirror (survives APK updates seamlessly)
        runCatching {
            val noBackupDir = getNoBackupMirrorDir(context)
            writeMirrorToLocalDirectory(
                mirrorDir = noBackupDir,
                secretsDir = secretsDir,
                manifestJson = manifestJson,
                manifestName = MANIFEST_FILENAME,
                blobNames = blobNames,
            )
            syncedAny = true
        }

        // 2. External Downloads/BetterTube/.vault direct directory (survives uninstall & reinstall)
        val extDir = getExternalMirrorDir()
        if (FileUtil.isWritableDirectory(extDir)) {
            runCatching {
                writeMirrorToLocalDirectory(
                    mirrorDir = extDir,
                    secretsDir = secretsDir,
                    manifestJson = manifestJson,
                    manifestName = MANIFEST_FILENAME,
                    blobNames = blobNames,
                )
                syncedAny = true
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // 3. Android 10+ MediaStore.Downloads fallback in Download/BetterTube/VaultBackup
            runCatching {
                syncMirrorToMediaStore(
                    context = context,
                    secretsDir = secretsDir,
                    manifestJson = manifestJson,
                    blobNames = blobNames,
                )
                syncedAny = true
            }
        }

        // 4. Persisted SAF trees (survives uninstall/reinstall once re-picked or already granted)
        val treeUris = collectPersistedTreeUris()
        treeUris.forEach { rawUri ->
            runCatching {
                syncMirrorToSafTree(
                    context = context,
                    treeUri = Uri.parse(rawUri),
                    secretsDir = secretsDir,
                    manifestJson = manifestJson,
                    blobNames = blobNames,
                )
                syncedAny = true
            }
        }

        detectAndCacheMirrorLocked(context)
        return syncedAny
    }

    private fun writeMirrorToLocalDirectory(
        mirrorDir: File,
        secretsDir: File,
        manifestJson: String,
        manifestName: String,
        blobNames: List<String>,
    ) {
        if (!mirrorDir.exists()) mirrorDir.mkdirs()
        val nomedia = File(mirrorDir, ".nomedia")
        if (!nomedia.exists()) runCatching { nomedia.createNewFile() }

        val activeSet = blobNames.toSet()
        mirrorDir.listFiles()?.forEach { existing ->
            if (
                existing.isFile &&
                    existing.name != ".nomedia" &&
                    existing.name != manifestName &&
                    existing.name.endsWith(".${VaultCryptoEngine.ENCRYPTED_BLOB_EXTENSION}", ignoreCase = true) &&
                    existing.name !in activeSet
            ) {
                runCatching { existing.delete() }
            }
        }

        blobNames.forEach { name ->
            val src = File(secretsDir, name)
            val dest = File(mirrorDir, name)
            if (src.isFile && (!dest.isFile || dest.length() != src.length())) {
                val tmp = File(mirrorDir, "$name.tmp")
                src.inputStream().use { input ->
                    tmp.outputStream().use { output -> input.copyTo(output, bufferSize = 256 * 1024) }
                }
                if (dest.exists()) dest.delete()
                tmp.renameTo(dest)
            }
        }

        val manifestFile = File(mirrorDir, manifestName)
        val tmpManifest = File(mirrorDir, "$manifestName.tmp")
        tmpManifest.writeText(manifestJson, Charsets.UTF_8)
        if (manifestFile.exists()) manifestFile.delete()
        tmpManifest.renameTo(manifestFile)
    }

    private fun syncMirrorToMediaStore(
        context: Context,
        secretsDir: File,
        manifestJson: String,
        blobNames: List<String>,
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val resolver = context.contentResolver
        val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val relPath =
            "${Environment.DIRECTORY_DOWNLOADS}/${FileUtil.BETTERTUBE_ROOT_FOLDER}/${FileUtil.BETTERTUBE_VAULT_MIRROR_MEDIASTORE_FOLDER}"

        // Map existing files owned by our app inside VaultBackup
        val existingByName = HashMap<String, Pair<Uri, Long>>()
        val projection =
            arrayOf(
                MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.SIZE,
                MediaStore.MediaColumns.RELATIVE_PATH,
            )
        resolver.query(
            collection,
            projection,
            "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?",
            arrayOf("%${FileUtil.BETTERTUBE_ROOT_FOLDER}/${FileUtil.BETTERTUBE_VAULT_MIRROR_MEDIASTORE_FOLDER}%"),
            null,
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndex(MediaStore.MediaColumns._ID)
            val nameIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
            val sizeIdx = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
            while (cursor.moveToNext()) {
                if (idIdx < 0 || nameIdx < 0) continue
                val id = cursor.getLong(idIdx)
                val name = cursor.getString(nameIdx).orEmpty()
                val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L
                existingByName[name] = ContentUris.withAppendedId(collection, id) to size
            }
        }

        val desiredBlobMsNames = blobNames.associateBy { "$it$MEDIASTORE_BLOB_SUFFIX" }

        // Remove stale mirrored blobs
        existingByName.forEach { (name, pair) ->
            if (name.endsWith(MEDIASTORE_BLOB_SUFFIX, ignoreCase = true) && !desiredBlobMsNames.containsKey(name)) {
                runCatching { resolver.delete(pair.first, null, null) }
            }
        }

        // Write missing or size-mismatched blobs
        desiredBlobMsNames.forEach { (msName, srcName) ->
            val srcFile = File(secretsDir, srcName)
            if (!srcFile.isFile) return@forEach
            val existing = existingByName[msName]
            if (existing != null && existing.second == srcFile.length()) {
                return@forEach
            }
            existing?.let { runCatching { resolver.delete(it.first, null, null) } }
            val values =
                ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, msName)
                    put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
            val uri = resolver.insert(collection, values) ?: return@forEach
            runCatching {
                resolver.openOutputStream(uri)?.use { out ->
                    srcFile.inputStream().use { input -> input.copyTo(out, bufferSize = 256 * 1024) }
                } ?: error("Cannot open MediaStore blob stream")
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }.onFailure {
                runCatching { resolver.delete(uri, null, null) }
            }
        }

        // Write manifest last (delete old manifest first so it stays single-copy)
        existingByName[MEDIASTORE_MANIFEST_FILENAME]?.let { (uri, _) ->
            runCatching { resolver.delete(uri, null, null) }
        }
        val manifestValues =
            ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, MEDIASTORE_MANIFEST_FILENAME)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
                put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        val manifestUri = resolver.insert(collection, manifestValues) ?: return
        runCatching {
            resolver.openOutputStream(manifestUri)?.use { out ->
                out.write(manifestJson.toByteArray(Charsets.UTF_8))
            } ?: error("Cannot open MediaStore manifest stream")
            manifestValues.clear()
            manifestValues.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(manifestUri, manifestValues, null, null)
        }.onFailure {
            runCatching { resolver.delete(manifestUri, null, null) }
        }
    }

    private fun syncMirrorToSafTree(
        context: Context,
        treeUri: Uri,
        secretsDir: File,
        manifestJson: String,
        blobNames: List<String>,
    ) {
        val rootDoc = DocumentFile.fromTreeUri(context, treeUri) ?: return
        if (!rootDoc.exists() || !rootDoc.canWrite()) return
        val btRoot =
            if (rootDoc.name.equals(FileUtil.BETTERTUBE_ROOT_FOLDER, ignoreCase = true)) {
                rootDoc
            } else {
                rootDoc.findFile(FileUtil.BETTERTUBE_ROOT_FOLDER)?.takeIf { it.isDirectory }
                    ?: rootDoc.createDirectory(FileUtil.BETTERTUBE_ROOT_FOLDER)
                    ?: return
            }
        val vaultDoc =
            btRoot.findFile(FileUtil.BETTERTUBE_VAULT_MIRROR_FOLDER)?.takeIf { it.isDirectory }
                ?: btRoot.createDirectory(FileUtil.BETTERTUBE_VAULT_MIRROR_FOLDER)
                ?: return

        if (vaultDoc.findFile(".nomedia") == null) {
            vaultDoc.createFile("application/octet-stream", ".nomedia")
        }

        val activeSet = blobNames.toSet()
        vaultDoc.listFiles().forEach { existing ->
            val name = existing.name.orEmpty()
            if (
                existing.isFile &&
                    name != ".nomedia" &&
                    name != MANIFEST_FILENAME &&
                    name.endsWith(".${VaultCryptoEngine.ENCRYPTED_BLOB_EXTENSION}", ignoreCase = true) &&
                    name !in activeSet
            ) {
                runCatching { existing.delete() }
            }
        }

        blobNames.forEach { blobName ->
            val src = File(secretsDir, blobName)
            if (!src.isFile) return@forEach
            val existing = vaultDoc.findFile(blobName)
            if (existing != null && existing.length() == src.length()) return@forEach
            existing?.delete()
            val created = vaultDoc.createFile("application/octet-stream", blobName) ?: return@forEach
            context.contentResolver.openOutputStream(created.uri)?.use { out ->
                src.inputStream().use { input -> input.copyTo(out, bufferSize = 256 * 1024) }
            }
        }

        vaultDoc.findFile(MANIFEST_FILENAME)?.delete()
        val createdManifest = vaultDoc.createFile("application/octet-stream", MANIFEST_FILENAME) ?: return
        context.contentResolver.openOutputStream(createdManifest.uri)?.use { out ->
            out.write(manifestJson.toByteArray(Charsets.UTF_8))
        }
    }

    // ==================== Detection, Startup Self-Heal & Reinstall Restore ====================

    suspend fun detectAndHealOnStartup(context: Context): VaultEccMirrorStatus? =
        withContext(Dispatchers.IO) {
            mirrorMutex.withLock {
                // 1. Always refresh external/local mirror detection first
                val detected = detectAndCacheMirrorLocked(context)

                // 2. If app was updated and Vault wasn't locked by PIN or can auto-unlock via Keystore, heal missing blobs/DB rows
                val secretsDir = VaultCryptoEngine.getSecretsDir(context)
                if (!VaultSecurityUtil.isFirstOpen() && !VaultSecurityUtil.isLockRequired()) {
                    if (VaultCryptoEngine.unlockIfNoLockRequired(context)) {
                        healMissingBlobsFromMirrorIfAny(context, secretsDir, detected.candidate)
                        VaultCryptoEngine.recoverMissingDatabaseEntriesFromIndex(context)
                    }
                } else if (VaultCryptoEngine.isUnlocked()) {
                    healMissingBlobsFromMirrorIfAny(context, secretsDir, detected.candidate)
                    VaultCryptoEngine.recoverMissingDatabaseEntriesFromIndex(context)
                } else if (
                    VaultSecurityUtil.isFirstOpen() &&
                        detected.hasMirror &&
                        detected.itemCount == 0
                ) {
                    // Even a 0-item mirror shouldn't force restore prompt unless items exist,
                    // though having key continuity is optional. Keep candidate available!
                }

                detected
            }
        }

    suspend fun detectAndCacheMirror(context: Context): VaultEccMirrorStatus =
        withContext(Dispatchers.IO) {
            mirrorMutex.withLock {
                detectAndCacheMirrorLocked(context)
            }
        }

    suspend fun scanAndCacheFromTreeUri(context: Context, treeUri: Uri): VaultEccMirrorStatus =
        withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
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
            detectAndCacheMirror(context)
        }

    private fun detectAndCacheMirrorLocked(context: Context): VaultEccMirrorStatus {
        val candidates = mutableListOf<VaultEccMirrorCandidate>()

        val dirCandidates =
            listOf(
                VaultEccMirrorSourceType.ExternalDirectory to getExternalMirrorDir(),
                VaultEccMirrorSourceType.ExternalDirectory to
                    File(
                        FileUtil.getBetterTubeRootDirectory(ensureExists = false),
                        FileUtil.BETTERTUBE_VAULT_MIRROR_MEDIASTORE_FOLDER,
                    ),
                VaultEccMirrorSourceType.ExternalDirectory to getLegacyExternalMirrorDir(),
                VaultEccMirrorSourceType.NoBackupDirectory to getNoBackupMirrorDir(context),
            )
        dirCandidates.forEach { (sourceType, dir) ->
            if (!dir.isDirectory || !dir.canRead()) return@forEach
            val manifestFile =
                File(dir, MANIFEST_FILENAME).takeIf { it.isFile && it.canRead() }
                    ?: File(dir, MEDIASTORE_MANIFEST_FILENAME).takeIf { it.isFile && it.canRead() }
                    ?: return@forEach
            val parsed =
                runCatching {
                    json.decodeFromString<VaultEccManifest>(manifestFile.readText(Charsets.UTF_8))
                }.getOrNull() ?: return@forEach
            candidates +=
                VaultEccMirrorCandidate(
                    manifest = parsed,
                    sourceType = sourceType,
                    directoryPath = dir.absolutePath,
                    manifestFilePath = manifestFile.absolutePath,
                )
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            queryMediaStoreMirrorCandidate(context)?.let { candidates += it }
        }

        collectPersistedTreeUris().forEach { rawUri ->
            runCatching { Uri.parse(rawUri) }.getOrNull()?.let { uri ->
                inspectSafTreeForMirror(context, uri)?.let { candidates += it }
            }
        }

        val best =
            candidates
                .sortedWith(
                    compareByDescending<VaultEccMirrorCandidate> { it.manifest.itemCount > 0 }
                        .thenByDescending { it.manifest.updatedAtMillis }
                        .thenByDescending { it.manifest.blobFileNames.size }
                )
                .firstOrNull()

        val status =
            if (best != null) {
                VaultEccMirrorStatus(
                    hasMirror = true,
                    itemCount = best.manifest.itemCount,
                    updatedAtMillis = best.manifest.updatedAtMillis,
                    sourceType = best.sourceType,
                    candidate = best,
                )
            } else {
                VaultEccMirrorStatus(hasMirror = false)
            }
        _mirrorStatus.value = status
        return status
    }

    private fun queryMediaStoreMirrorCandidate(context: Context): VaultEccMirrorCandidate? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val resolver = context.contentResolver
        val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val projection =
            arrayOf(
                MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.DATE_MODIFIED,
            )
        return runCatching {
            resolver.query(
                collection,
                projection,
                "${MediaStore.MediaColumns.DISPLAY_NAME} = ?",
                arrayOf(MEDIASTORE_MANIFEST_FILENAME),
                "${MediaStore.MediaColumns.DATE_MODIFIED} DESC",
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(MediaStore.MediaColumns._ID)
                while (cursor.moveToNext()) {
                    if (idIdx < 0) continue
                    val uri = ContentUris.withAppendedId(collection, cursor.getLong(idIdx))
                    val rawText =
                        resolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
                            ?: continue
                    val parsed =
                        runCatching { json.decodeFromString<VaultEccManifest>(rawText) }.getOrNull()
                            ?: continue
                    return@runCatching VaultEccMirrorCandidate(
                        manifest = parsed,
                        sourceType = VaultEccMirrorSourceType.MediaStoreDownloads,
                        mediaStoreManifestUriString = uri.toString(),
                    )
                }
                null
            }
        }.getOrNull()
    }

    private fun inspectSafTreeForMirror(
        context: Context,
        treeUri: Uri,
    ): VaultEccMirrorCandidate? {
        val rootDoc = runCatching { DocumentFile.fromTreeUri(context, treeUri) }.getOrNull() ?: return null
        if (!rootDoc.exists() || !rootDoc.canRead()) return null
        val searchDirs =
            buildList {
                add(rootDoc)
                rootDoc.findFile(FileUtil.BETTERTUBE_VAULT_MIRROR_FOLDER)?.takeIf { it.isDirectory }?.let(::add)
                rootDoc.findFile(FileUtil.BETTERTUBE_VAULT_MIRROR_MEDIASTORE_FOLDER)?.takeIf { it.isDirectory }?.let(::add)
                val btFolder =
                    rootDoc.findFile(FileUtil.BETTERTUBE_ROOT_FOLDER)?.takeIf { it.isDirectory }
                if (btFolder != null) {
                    add(btFolder)
                    btFolder.findFile(FileUtil.BETTERTUBE_VAULT_MIRROR_FOLDER)?.takeIf { it.isDirectory }?.let(::add)
                    btFolder.findFile(FileUtil.BETTERTUBE_VAULT_MIRROR_MEDIASTORE_FOLDER)?.takeIf { it.isDirectory }?.let(::add)
                }
            }
        searchDirs.forEach { dir ->
            val manifestDoc =
                dir.findFile(MANIFEST_FILENAME)?.takeIf { it.isFile }
                    ?: dir.findFile(MEDIASTORE_MANIFEST_FILENAME)?.takeIf { it.isFile }
                    ?: return@forEach
            val parsed =
                runCatching {
                    context.contentResolver.openInputStream(manifestDoc.uri)?.use {
                        json.decodeFromString<VaultEccManifest>(it.readBytes().toString(Charsets.UTF_8))
                    }
                }.getOrNull() ?: return@forEach
            return VaultEccMirrorCandidate(
                manifest = parsed,
                sourceType = VaultEccMirrorSourceType.SafTree,
                treeUriString = treeUri.toString(),
                folderDocUriString = dir.uri.toString(),
            )
        }
        return null
    }

    suspend fun restoreFromMirrorWithPin(
        context: Context,
        pin: String,
    ): Result<Int> =
        withContext(Dispatchers.IO) {
            mirrorMutex.withLock {
                runCatching {
                    require(pin.length == 4 && pin.all { it.isDigit() }) { "PIN must be 4 digits" }
                    val status =
                        _mirrorStatus.value?.takeIf { it.candidate != null }
                            ?: detectAndCacheMirrorLocked(context)
                    val candidate =
                        status.candidate
                            ?: error("No encrypted Vault mirror found on device storage")
                    val manifest = candidate.manifest

                    val ecPrivKey =
                        unwrapEcPrivateKey(manifest.wrappedEcPrivateKey, pin)
                            ?: throw WrongVaultPinException()

                    val snapshotJson =
                        try {
                            eciesDecrypt(manifest.sealedSnapshot, ecPrivKey).toString(Charsets.UTF_8)
                        } catch (_: Throwable) {
                            throw WrongVaultPinException("Failed to decrypt ECC Vault snapshot")
                        }
                    val snapshot = json.decodeFromString<VaultEccSecretSnapshot>(snapshotJson)
                    val vmkBytes = Base64.decode(snapshot.vmkBase64, Base64.NO_WRAP)
                    require(vmkBytes.size == 32) { "Corrupted Vault master key in ECC mirror" }
                    val restoredKey = SecretKeySpec(vmkBytes, "AES")

                    val secretsDir = VaultCryptoEngine.getSecretsDir(context)

                    // Save EC identity locally so future Vault updates continue sealing with the same keypair
                    writeIdentity(
                        getIdentityFile(context),
                        VaultEccIdentity(
                            ecPublicKeyBase64 = manifest.ecPublicKeyBase64,
                            wrappedEcPrivateKey = manifest.wrappedEcPrivateKey,
                        ),
                    )

                    // Restore vault.key envelope
                    val keyEnvelope =
                        snapshot.vaultKeyEnvelope
                            ?: manifest.vaultKeyEnvelope
                            ?: VaultCryptoEngine.createPinWrappedEnvelope(vmkBytes, pin)
                    VaultCryptoEngine.getVaultKeyFile(context).writeText(
                        json.encodeToString(keyEnvelope),
                        Charsets.UTF_8,
                    )

                    // Copy all mirrored blobs back into filesDir/.secrets/
                    val requiredBlobs =
                        (manifest.blobFileNames +
                            snapshot.items.flatMap {
                                listOfNotNull(
                                    it.blobFileName.takeIf { s -> s.isNotBlank() },
                                    it.thumbBlobFileName.takeIf { s -> s.isNotBlank() },
                                )
                            })
                            .distinct()

                    requiredBlobs.forEach { blobName ->
                        val destBlob = File(secretsDir, blobName)
                        if (destBlob.isFile && VaultCryptoEngine.isBtSecFile(destBlob)) return@forEach
                        copyBlobFromCandidate(context, candidate, blobName, destBlob)
                    }

                    // Activate VMK in VaultCryptoEngine and save encrypted vault_index.sec
                    VaultCryptoEngine.restoreUnlockedVmk(context, vmkBytes)
                    VaultSecurityUtil.recordRestoredPinVerifier(pin)

                    val existingPaths = DatabaseUtil.getAllDownloadRecords().mapTo(HashSet()) { it.videoPath }
                    var restoredCount = 0

                    snapshot.items.forEach { entry ->
                        val blobFile = File(secretsDir, entry.blobFileName)
                        if (!blobFile.isFile || !VaultCryptoEngine.isBtSecFile(blobFile)) return@forEach
                        val absPath = blobFile.absolutePath
                        if (absPath !in existingPaths) {
                            val thumbPath =
                                entry.thumbBlobFileName
                                    .takeIf { it.isNotBlank() }
                                    ?.let { File(secretsDir, it) }
                                    ?.takeIf { it.isFile && VaultCryptoEngine.isBtSecFile(it) }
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
                            restoredCount++
                        } else {
                            restoredCount++
                        }
                    }

                    val recoveredExtra = VaultCryptoEngine.recoverMissingDatabaseEntriesFromIndex(context)
                    val activeVaulted = DatabaseUtil.getVaultItems()
                    VaultCryptoEngine.saveVaultIndex(context, activeVaulted, restoredKey)
                    syncMirrorLocked(context)
                    maxOf(restoredCount, activeVaulted.size, recoveredExtra)
                }
            }
        }

    private fun healMissingBlobsFromMirrorIfAny(
        context: Context,
        secretsDir: File,
        candidate: VaultEccMirrorCandidate?,
    ) {
        if (candidate == null) return
        candidate.manifest.blobFileNames.forEach { blobName ->
            val dest = File(secretsDir, blobName)
            if (!dest.isFile) {
                runCatching { copyBlobFromCandidate(context, candidate, blobName, dest) }
            }
        }
    }

    private fun copyBlobFromCandidate(
        context: Context,
        candidate: VaultEccMirrorCandidate,
        blobName: String,
        destFile: File,
    ): Boolean {
        val dirPath = candidate.directoryPath
        if (!dirPath.isNullOrBlank()) {
            val directSrc =
                File(dirPath, blobName).takeIf { it.isFile && it.canRead() }
                    ?: File(dirPath, "$blobName$MEDIASTORE_BLOB_SUFFIX").takeIf { it.isFile && it.canRead() }
            if (directSrc != null) {
                directSrc.inputStream().use { input ->
                    destFile.outputStream().use { out -> input.copyTo(out) }
                }
                return true
            }
        }

        if (
            candidate.sourceType == VaultEccMirrorSourceType.SafTree &&
                !candidate.treeUriString.isNullOrBlank()
        ) {
            val rootDoc =
                runCatching {
                    DocumentFile.fromTreeUri(context, Uri.parse(candidate.treeUriString))
                }.getOrNull()
            if (rootDoc != null) {
                val searchDirs =
                    buildList {
                        add(rootDoc)
                        rootDoc.findFile(FileUtil.BETTERTUBE_VAULT_MIRROR_FOLDER)?.takeIf { it.isDirectory }?.let(::add)
                        rootDoc.findFile(FileUtil.BETTERTUBE_VAULT_MIRROR_MEDIASTORE_FOLDER)?.takeIf { it.isDirectory }?.let(::add)
                        val btFolder =
                            rootDoc.findFile(FileUtil.BETTERTUBE_ROOT_FOLDER)?.takeIf { it.isDirectory }
                        if (btFolder != null) {
                            add(btFolder)
                            btFolder.findFile(FileUtil.BETTERTUBE_VAULT_MIRROR_FOLDER)?.takeIf { it.isDirectory }?.let(::add)
                            btFolder.findFile(FileUtil.BETTERTUBE_VAULT_MIRROR_MEDIASTORE_FOLDER)?.takeIf { it.isDirectory }?.let(::add)
                        }
                    }
                val srcDoc =
                    searchDirs.firstNotNullOfOrNull { dir ->
                        dir.findFile(blobName)?.takeIf { it.isFile }
                            ?: dir.findFile("$blobName$MEDIASTORE_BLOB_SUFFIX")?.takeIf { it.isFile }
                    }
                if (srcDoc != null) {
                    context.contentResolver.openInputStream(srcDoc.uri)?.use { input ->
                        destFile.outputStream().use { out -> input.copyTo(out) }
                    }
                    return true
                }
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val msUri = findMediaStoreBlobUri(context, blobName)
            if (msUri != null) {
                context.contentResolver.openInputStream(msUri)?.use { input ->
                    destFile.outputStream().use { out -> input.copyTo(out) }
                }
                return true
            }
        }

        return false
    }

    private fun findMediaStoreBlobUri(context: Context, blobName: String): Uri? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val msName = "$blobName$MEDIASTORE_BLOB_SUFFIX"
        return runCatching {
            context.contentResolver.query(
                collection,
                arrayOf(MediaStore.MediaColumns._ID),
                "${MediaStore.MediaColumns.DISPLAY_NAME} = ? OR ${MediaStore.MediaColumns.DISPLAY_NAME} = ?",
                arrayOf(msName, blobName),
                null,
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(MediaStore.MediaColumns._ID)
                if (idIdx >= 0 && cursor.moveToFirst()) {
                    ContentUris.withAppendedId(collection, cursor.getLong(idIdx))
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    private fun collectPersistedTreeUris(): List<String> =
        buildList {
            DOWNLOAD_TREE_URI.getString().takeIf { it.isNotBlank() }?.let(::add)
            SDCARD_URI.getString().takeIf { it.isNotBlank() }?.let(::add)
            addAll(PreferenceUtil.getRestoredTreeUris())
        }.distinct()

    private fun readIdentity(file: File): VaultEccIdentity? =
        if (!file.isFile) null
        else runCatching { json.decodeFromString<VaultEccIdentity>(file.readText(Charsets.UTF_8)) }.getOrNull()

    private fun writeIdentity(file: File, identity: VaultEccIdentity) {
        file.parentFile?.mkdirs()
        file.writeText(json.encodeToString(identity), Charsets.UTF_8)
    }
}
