package com.bettertube.app.data

import com.tencent.mmkv.MMKV
import java.util.concurrent.ConcurrentHashMap
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Stale-While-Revalidate (SWR) multi-tier cache for Search, YouTube, Music, Subscriptions,
 * and Account Library feeds.
 *
 * Layer 1: In-memory ConcurrentHashMap for 0ms tab-switch hydration.
 * Layer 2: MMKV binary store for instant cold-launch hydration before network completes.
 */
object FeedCacheStore {
    private const val MMKV_ID = "bettertube_feed_cache"
    private const val SEARCH_TTL_MS = 5L * 60L * 1000L
    @PublishedApi internal const val FEED_FRESH_MS = 3L * 60L * 1000L
    @PublishedApi internal const val FEED_MAX_STALE_MS = 24L * 60L * 60L * 1000L
    private const val SUGGESTIONS_TTL_MS = 10L * 60L * 1000L

    @PublishedApi
    internal val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    @PublishedApi
    internal val memoryCache = ConcurrentHashMap<String, Pair<Long, Any>>()

    private val mmkv: MMKV? by lazy {
        runCatching { MMKV.mmkvWithID(MMKV_ID, MMKV.SINGLE_PROCESS_MODE) }.getOrNull()
    }

    @Serializable
    @PublishedApi
    internal data class CacheEnvelope<T>(
        val timestampMs: Long,
        val data: T,
    )

    data class CachedResult<T>(
        val data: T,
        val isFresh: Boolean,
    )

    fun authScopeKey(isSignedIn: Boolean, restrictedMode: Boolean): String =
        authScopeKey(isSignedIn = isSignedIn, restrictedMode = restrictedMode, regionCode = "US")

    fun authScopeKey(
        isSignedIn: Boolean,
        restrictedMode: Boolean,
        regionCode: String,
    ): String {
        val cleanRegion = regionCode.trim().uppercase().ifBlank { "US" }
        return "${if (isSignedIn) "signedin" else "guest"}_${if (restrictedMode) "r1" else "r0"}_$cleanRegion"
    }

    inline fun <reified T : Any> get(
        key: String,
        freshTtlMs: Long = FEED_FRESH_MS,
        maxStaleMs: Long = FEED_MAX_STALE_MS,
    ): CachedResult<T>? {
        val now = System.currentTimeMillis()
        getFromMemory<T>(key)?.let { (ts, value) ->
            val age = now - ts
            if (age <= maxStaleMs) {
                return CachedResult(value, age <= freshTtlMs)
            }
        }
        val raw = runCatching { readRawString(key) }.getOrNull() ?: return null
        val envelope =
            runCatching { decodeEnvelope<T>(raw) }.getOrNull() ?: return null
        val age = now - envelope.timestampMs
        if (age > maxStaleMs) return null
        putMemory(key, envelope.timestampMs, envelope.data)
        return CachedResult(envelope.data, age <= freshTtlMs)
    }

    inline fun <reified T : Any> put(key: String, value: T) {
        val now = System.currentTimeMillis()
        putMemory(key, now, value)
        runCatching {
            val encoded = encodeEnvelope(now, value)
            writeRawString(key, encoded)
        }
    }

    fun getHotSearches(): CachedResult<List<String>>? =
        get("hot_searches", freshTtlMs = 30L * 60L * 1000L)

    fun putHotSearches(list: List<String>) {
        if (list.isNotEmpty()) put("hot_searches", list)
    }

    fun getSearchSuggestions(query: String): List<String>? {
        val clean = query.trim().lowercase()
        if (clean.isEmpty()) return null
        return get<List<String>>(
            key = "suggest_${clean.hashCode().toUInt()}",
            freshTtlMs = SUGGESTIONS_TTL_MS,
            maxStaleMs = SUGGESTIONS_TTL_MS,
        )?.data
    }

    fun putSearchSuggestions(query: String, list: List<String>) {
        val clean = query.trim().lowercase()
        if (clean.isEmpty() || list.isEmpty()) return
        put("suggest_${clean.hashCode().toUInt()}", list)
    }

    fun getSearchResults(query: String): CachedResult<List<FeedVideoItem>>? {
        val clean = query.trim().lowercase()
        if (clean.isEmpty()) return null
        return get(
            key = "search_${clean.hashCode().toUInt()}",
            freshTtlMs = SEARCH_TTL_MS,
            maxStaleMs = 30L * 60L * 1000L,
        )
    }

    fun putSearchResults(query: String, items: List<FeedVideoItem>) {
        val clean = query.trim().lowercase()
        if (clean.isEmpty()) return
        put("search_${clean.hashCode().toUInt()}", items)
    }

    fun clearSessionScopedFeeds() {
        val keys = memoryCache.keys.filter {
            it.startsWith("yt_feed_") ||
                it.startsWith("music_feed_") ||
                it.startsWith("sub_feed_") ||
                it.startsWith("yt_hist_") ||
                it.startsWith("yt_wl_") ||
                it.startsWith("yt_pl_")
        }
        keys.forEach { memoryCache.remove(it) }
    }

    fun clearRegionScopedFeeds() {
        val keys = memoryCache.keys.filter {
            it.startsWith("yt_feed_") || it.startsWith("music_feed_")
        }
        keys.forEach { memoryCache.remove(it) }
    }

    @PublishedApi
    internal inline fun <reified T : Any> getFromMemory(key: String): Pair<Long, T>? {
        val entry = memoryCache[key] ?: return null
        val typed = entry.second as? T ?: return null
        return entry.first to typed
    }

    @PublishedApi
    internal fun putMemory(key: String, timestampMs: Long, value: Any) {
        memoryCache[key] = timestampMs to value
    }

    @PublishedApi
    internal fun readRawString(key: String): String? = mmkv?.decodeString(key)

    @PublishedApi
    internal fun writeRawString(key: String, value: String) {
        mmkv?.encode(key, value)
    }

    @PublishedApi
    internal inline fun <reified T> decodeEnvelope(raw: String): CacheEnvelope<T> =
        json.decodeFromString(raw)

    @PublishedApi
    internal inline fun <reified T> encodeEnvelope(timestampMs: Long, value: T): String =
        json.encodeToString(CacheEnvelope(timestampMs, value))
}
