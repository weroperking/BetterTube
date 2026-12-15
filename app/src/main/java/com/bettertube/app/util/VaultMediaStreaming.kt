package com.bettertube.app.util

import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.TransferListener
import coil.ImageLoader
import coil.decode.DataSource as CoilDataSource
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.decode.ImageSource
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.fetch.SourceResult
import coil.request.Options
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import javax.crypto.SecretKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okio.Buffer

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import java.io.ByteArrayOutputStream
import kotlin.math.absoluteValue

object VaultMediaStreaming {
    @Volatile private var cachedImageLoader: ImageLoader? = null

    fun getVaultImageLoader(context: Context): ImageLoader {
        cachedImageLoader?.let { return it }
        return synchronized(this) {
            cachedImageLoader
                ?: ImageLoader.Builder(context.applicationContext)
                    .components {
                        add(VaultEncryptedCoilFetcher.Factory(context.applicationContext))
                        add(LocalVideoThumbnailFetcher.Factory(context.applicationContext))
                        if (Build.VERSION.SDK_INT >= 28) {
                            add(ImageDecoderDecoder.Factory())
                        } else {
                            add(GifDecoder.Factory())
                        }
                    }
                    .build()
                    .also { cachedImageLoader = it }
        }
    }

    @OptIn(UnstableApi::class)
    fun createDataSourceFactory(context: Context): DataSource.Factory {
        val appCtx = context.applicationContext
        val defaultFactory = DefaultDataSource.Factory(appCtx)
        return DataSource.Factory { VaultAwareDataSource(appCtx, defaultFactory) }
    }
}

@OptIn(UnstableApi::class)
private class VaultAwareDataSource(
    private val context: Context,
    private val defaultFactory: DefaultDataSource.Factory,
) : DataSource {
    private val transferListeners = mutableListOf<TransferListener>()
    private var activeDelegate: DataSource? = null

    override fun addTransferListener(transferListener: TransferListener) {
        transferListeners += transferListener
        activeDelegate?.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        val uri = dataSpec.uri
        val path = uri.path
        val isEncrypted =
            (uri.scheme.isNullOrEmpty() || uri.scheme == "file") &&
                !path.isNullOrBlank() &&
                (VaultCryptoEngine.isEncryptedVaultPath(path) ||
                    VaultCryptoEngine.isBtSecFile(File(path)))

        val delegate: DataSource =
            if (isEncrypted) {
                VaultEncryptedDataSource(context)
            } else {
                defaultFactory.createDataSource()
            }
        transferListeners.forEach { delegate.addTransferListener(it) }
        activeDelegate = delegate
        return delegate.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        activeDelegate?.read(buffer, offset, length) ?: C.RESULT_END_OF_INPUT

    override fun getUri(): Uri? = activeDelegate?.uri

    override fun getResponseHeaders(): Map<String, List<String>> =
        activeDelegate?.responseHeaders ?: emptyMap()

    override fun close() {
        try {
            activeDelegate?.close()
        } finally {
            activeDelegate = null
        }
    }
}

@OptIn(UnstableApi::class)
private class VaultEncryptedDataSource(
    private val context: Context,
) : BaseDataSource(/* isNetwork = */ false) {
    private var raf: RandomAccessFile? = null
    private var header: BtSecHeader? = null
    private var secretKey: SecretKey? = null
    private var currentUri: Uri? = null

    private var position: Long = 0L
    private var bytesRemaining: Long = 0L
    private var opened = false

    private var cachedChunkIndex: Long = -1L
    private var cachedChunkBytes: ByteArray? = null

    override fun open(dataSpec: DataSpec): Long {
        val uri = dataSpec.uri
        val path = uri.path ?: throw IOException("Missing file path for encrypted vault media")
        val file = File(path)
        if (!file.isFile) throw IOException("Encrypted vault file not found: $path")

        val key =
            VaultCryptoEngine.getActiveKeyIfUnlocked()
                ?: run {
                    if (VaultCryptoEngine.unlockIfNoLockRequired(context)) {
                        VaultCryptoEngine.getActiveKeyIfUnlocked()
                    } else {
                        null
                    }
                }
                ?: throw IOException("Vault is locked")

        currentUri = uri
        transferInitializing(dataSpec)

        val openedRaf = RandomAccessFile(file, "r")
        try {
            val secHeader = VaultCryptoEngine.readHeaderFromRaf(openedRaf)
            if (dataSpec.position > secHeader.plaintextSize) {
                throw IOException("Requested position beyond encrypted stream bounds")
            }

            raf = openedRaf
            header = secHeader
            secretKey = key
            position = dataSpec.position
            cachedChunkIndex = -1L
            cachedChunkBytes = null

            val available = secHeader.plaintextSize - dataSpec.position
            bytesRemaining =
                if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
                    minOf(dataSpec.length, available)
                } else {
                    available
                }

            opened = true
            transferStarted(dataSpec)
            return bytesRemaining
        } catch (t: Throwable) {
            runCatching { openedRaf.close() }
            throw if (t is IOException) t else IOException("Failed to open encrypted media", t)
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT

        val localRaf = raf ?: return C.RESULT_END_OF_INPUT
        val localHeader = header ?: return C.RESULT_END_OF_INPUT
        val localKey = secretKey ?: return C.RESULT_END_OF_INPUT

        val chunkSizeLong = localHeader.chunkSize.toLong()
        val chunkIndex = position / chunkSizeLong
        val offsetInChunk = (position % chunkSizeLong).toInt()

        val chunkBytes =
            if (cachedChunkIndex == chunkIndex && cachedChunkBytes != null) {
                cachedChunkBytes!!
            } else {
                try {
                    VaultCryptoEngine.decryptChunk(localRaf, localHeader, chunkIndex, localKey).also {
                        cachedChunkIndex = chunkIndex
                        cachedChunkBytes = it
                    }
                } catch (t: Throwable) {
                    throw IOException("Failed to decrypt chunk $chunkIndex", t)
                }
            }

        val availableInChunk = chunkBytes.size - offsetInChunk
        if (availableInChunk <= 0) return C.RESULT_END_OF_INPUT

        val toCopy = minOf(length.toLong(), bytesRemaining, availableInChunk.toLong()).toInt()
        System.arraycopy(chunkBytes, offsetInChunk, buffer, offset, toCopy)
        position += toCopy
        bytesRemaining -= toCopy
        bytesTransferred(toCopy)
        return toCopy
    }

    override fun getUri(): Uri? = currentUri

    override fun close() {
        currentUri = null
        cachedChunkBytes = null
        cachedChunkIndex = -1L
        secretKey = null
        header = null
        try {
            raf?.close()
        } finally {
            raf = null
            if (opened) {
                opened = false
                transferEnded()
            }
        }
    }
}

private class VaultEncryptedCoilFetcher(
    private val context: Context,
    private val file: File,
) : Fetcher {
    override suspend fun fetch(): FetchResult =
        withContext(Dispatchers.IO) {
            val key =
                VaultCryptoEngine.getActiveKeyIfUnlocked()
                    ?: run {
                        if (VaultCryptoEngine.unlockIfNoLockRequired(context)) {
                            VaultCryptoEngine.getActiveKeyIfUnlocked()
                        } else {
                            null
                        }
                    }
                    ?: error("Vault is locked")

            val plainBytes = VaultCryptoEngine.decryptFileToBytes(file, key)
            val buffer = Buffer().apply { write(plainBytes) }
            SourceResult(
                source = ImageSource(source = buffer, context = context),
                mimeType = null,
                dataSource = CoilDataSource.DISK,
            )
        }

    class Factory(private val context: Context) : Fetcher.Factory<Any> {
        override fun create(data: Any, options: Options, imageLoader: ImageLoader): Fetcher? {
            val file: File? =
                when (data) {
                    is File -> data
                    is Uri ->
                        if (data.scheme.isNullOrEmpty() || data.scheme == "file") {
                            data.path?.let(::File)
                        } else {
                            null
                        }
                    is String ->
                        if (data.startsWith("/") || data.startsWith("file://")) {
                            val cleanPath =
                                if (data.startsWith("file://")) Uri.parse(data).path else data
                            cleanPath?.let(::File)
                        } else {
                            null
                        }
                    else -> null
                }

            val resolved = file?.takeIf {
                it.isFile &&
                    (VaultCryptoEngine.isEncryptedVaultPath(it.absolutePath) ||
                        VaultCryptoEngine.isBtSecFile(it))
            } ?: return null

            return VaultEncryptedCoilFetcher(context, resolved)
        }
    }
}

data class LocalVideoThumbKey(val pathOrUri: String)

class LocalVideoThumbnailFetcher(
    private val context: Context,
    private val key: LocalVideoThumbKey,
) : Fetcher {
    override suspend fun fetch(): FetchResult? =
        withContext(Dispatchers.IO) {
            val source = key.pathOrUri.trim()
            if (source.isBlank()) return@withContext null
            val cacheKey = "vthumb_${source.hashCode().absoluteValue}.jpg"
            val cacheFile = File(context.cacheDir, "vthumbs/$cacheKey")
            if (cacheFile.exists() && cacheFile.length() > 0L) {
                val bytes = runCatching { cacheFile.readBytes() }.getOrNull()
                if (bytes != null && bytes.isNotEmpty()) {
                    val buffer = Buffer().apply { write(bytes) }
                    return@withContext SourceResult(
                        source = ImageSource(source = buffer, context = context),
                        mimeType = "image/jpeg",
                        dataSource = CoilDataSource.DISK,
                    )
                }
            }

            val retriever = MediaMetadataRetriever()
            try {
                if (source.startsWith("content://")) {
                    retriever.setDataSource(context, Uri.parse(source))
                } else {
                    val file = File(source)
                    if (!file.exists() || !file.isFile) return@withContext null
                    retriever.setDataSource(file.absolutePath)
                }

                val frameBitmap =
                    retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        ?: retriever.frameAtTime
                        ?: return@withContext null

                val bos = ByteArrayOutputStream()
                frameBitmap.compress(Bitmap.CompressFormat.JPEG, 85, bos)
                val bytes = bos.toByteArray()
                runCatching {
                    cacheFile.parentFile?.mkdirs()
                    cacheFile.writeBytes(bytes)
                }

                val buffer = Buffer().apply { write(bytes) }
                SourceResult(
                    source = ImageSource(source = buffer, context = context),
                    mimeType = "image/jpeg",
                    dataSource = CoilDataSource.DISK,
                )
            } catch (t: Throwable) {
                null
            } finally {
                runCatching { retriever.release() }
            }
        }

    class Factory(private val context: Context) : Fetcher.Factory<LocalVideoThumbKey> {
        override fun create(
            data: LocalVideoThumbKey,
            options: Options,
            imageLoader: ImageLoader,
        ): Fetcher {
            return LocalVideoThumbnailFetcher(context, data)
        }
    }
}

