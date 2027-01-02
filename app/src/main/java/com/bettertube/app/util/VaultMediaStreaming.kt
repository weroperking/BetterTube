package com.bettertube.app.util

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.TransferListener
import coil.ImageLoader
import coil.decode.DataSource as CoilDataSource
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.decode.ImageSource
import coil.disk.DiskCache
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.fetch.SourceResult
import coil.memory.MemoryCache
import coil.request.Options
import com.bettertube.app.player.AudioStreamCache
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import javax.crypto.SecretKey
import kotlin.math.absoluteValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okio.Buffer

object VaultMediaStreaming {
    private const val STREAM_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

    @Volatile private var cachedImageLoader: ImageLoader? = null

    fun getVaultImageLoader(context: Context): ImageLoader {
        cachedImageLoader?.let { return it }
        return synchronized(this) {
            cachedImageLoader
                ?: run {
                    val appCtx = context.applicationContext
                    ImageLoader.Builder(appCtx)
                        .okHttpClient { FastMediaExtractor.httpClient }
                        .fetcherDispatcher(Dispatchers.IO)
                        .decoderDispatcher(Dispatchers.Default)
                        .memoryCache {
                            MemoryCache.Builder(appCtx)
                                .maxSizePercent(0.20)
                                .build()
                        }
                        .diskCache {
                            DiskCache.Builder()
                                .directory(File(appCtx.cacheDir, "image_cache"))
                                .maxSizeBytes(128L * 1024L * 1024L)
                                .build()
                        }
                        .respectCacheHeaders(false)
                        .crossfade(120)
                        .components {
                            add(VaultEncryptedCoilFetcher.Factory(appCtx))
                            add(LocalVideoThumbnailFetcher.Factory(appCtx))
                            if (Build.VERSION.SDK_INT >= 28) {
                                add(ImageDecoderDecoder.Factory())
                            } else {
                                add(GifDecoder.Factory())
                            }
                        }
                        .build()
                }.also { cachedImageLoader = it }
        }
    }

    @OptIn(UnstableApi::class)
    fun createDataSourceFactory(context: Context): DataSource.Factory {
        val appCtx = context.applicationContext
        val httpFactory =
            DefaultHttpDataSource.Factory()
                .setUserAgent(STREAM_USER_AGENT)
                .setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(15_000)
                .setReadTimeoutMs(20_000)
        val defaultFactory = DefaultDataSource.Factory(appCtx, httpFactory)
        return DataSource.Factory { VaultAwareDataSource(appCtx, defaultFactory) }
    }

    @OptIn(UnstableApi::class)
    fun createPlaybackDataSourceFactory(context: Context): DataSource.Factory {
        val upstream = createDataSourceFactory(context)
        return ResolvingDataSource.Factory(upstream) { dataSpec ->
            val uri = dataSpec.uri
            when (uri.scheme?.lowercase()) {
                "btmusic" -> {
                    val watchUrl = uri.getQueryParameter("url").orEmpty()
                    val resolved =
                        AudioStreamCache.resolveBlocking(watchUrl)
                            ?: throw IOException("Unable to resolve audio stream for $watchUrl")
                    dataSpec.buildUpon()
                        .setUri(Uri.parse(resolved.url))
                        .let { builder ->
                            if (resolved.headers.isNotEmpty()) {
                                builder.setHttpRequestHeaders(resolved.headers)
                            } else {
                                builder
                            }
                        }
                        .build()
                }
                "http", "https" -> {
                    val headers = AudioStreamCache.getHeadersForStreamUrl(uri.toString())
                    if (headers.isNotEmpty()) {
                        dataSpec.withAdditionalHeaders(headers)
                    } else {
                        dataSpec
                    }
                }
                else -> dataSpec
            }
        }
    }

    suspend fun resolveOrExtractLocalArtworkFile(
        context: Context,
        mediaPath: String,
    ): File? =
        withContext(Dispatchers.IO) {
            val source = mediaPath.trim()
            if (source.isBlank() ||
                source.startsWith("http://") ||
                source.startsWith("https://") ||
                source.startsWith("btmusic://") ||
                source.endsWith(".sec", ignoreCase = true)
            ) {
                return@withContext null
            }
            val cacheKey = "vthumb_${source.hashCode().absoluteValue}.jpg"
            val cacheFile = File(context.cacheDir, "vthumbs/$cacheKey")
            if (cacheFile.exists() && cacheFile.length() > 0L) {
                return@withContext cacheFile
            }
            val retriever = MediaMetadataRetriever()
            try {
                if (source.startsWith("content://")) {
                    retriever.setDataSource(context, Uri.parse(source))
                } else {
                    val file = File(source)
                    if (!file.isFile) return@withContext null
                    retriever.setDataSource(file.absolutePath)
                }
                val embedded = retriever.embeddedPicture
                val bytes =
                    if (embedded != null && embedded.isNotEmpty()) {
                        embedded
                    } else {
                        val frame =
                            retriever.getFrameAtTime(
                                1_000_000L,
                                MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                            ) ?: retriever.frameAtTime
                        if (frame != null) {
                            ByteArrayOutputStream().use { bos ->
                                frame.compress(Bitmap.CompressFormat.JPEG, 85, bos)
                                bos.toByteArray()
                            }
                        } else {
                            null
                        }
                    } ?: return@withContext null

                cacheFile.parentFile?.mkdirs()
                cacheFile.writeBytes(bytes)
                cacheFile
            } catch (_: Throwable) {
                null
            } finally {
                runCatching { retriever.release() }
            }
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
            val resolvedFile =
                VaultMediaStreaming.resolveOrExtractLocalArtworkFile(context, key.pathOrUri)
                    ?: return@withContext null
            val bytes = runCatching { resolvedFile.readBytes() }.getOrNull()
                ?.takeIf { it.isNotEmpty() } ?: return@withContext null
            val buffer = Buffer().apply { write(bytes) }
            SourceResult(
                source = ImageSource(source = buffer, context = context),
                mimeType = "image/jpeg",
                dataSource = CoilDataSource.DISK,
            )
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

