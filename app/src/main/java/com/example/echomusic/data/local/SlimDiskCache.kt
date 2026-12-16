package com.example.echomusic.data.local

import android.content.Context
import android.util.LruCache
import com.example.echomusic.domain.model.HomeFeed
import com.example.echomusic.domain.model.SearchFilter
import com.example.echomusic.domain.model.SearchResults
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
private data class CachedHomeFeedPayload(
    val cachedAtMs: Long,
    val feed: HomeFeed
)

@Serializable
private data class CachedSearchPayload(
    val cachedAtMs: Long,
    val results: SearchResults
)

data class SwrCacheEntry<T>(
    val value: T,
    val isStale: Boolean
)

/**
 * Fast two-tier (in-memory LRU + persistent disk JSON) cache enabling
 * Stale-While-Revalidate (SWR) launches for Home feeds and recent searches.
 */
@Singleton
class SlimDiskCache @Inject constructor(
    @ApplicationContext context: Context
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val searchDir = File(context.cacheDir, "slim_swr_search").apply { mkdirs() }

    private val homeMemCache = LruCache<String, CachedHomeFeedPayload>(12)
    private val searchMemCache = LruCache<String, CachedSearchPayload>(32)
    // Disk writes and JSON encoding happen on one background thread, never on the UI thread.
    private val writeExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "slim-cache-write").apply { isDaemon = true }
    }

    fun getHomeFeed(mood: String?): SwrCacheEntry<HomeFeed>? {
        val key = homeKey(mood)
        val now = System.currentTimeMillis()
        homeMemCache.get(key)?.let { mem ->
            return SwrCacheEntry(
                value = mem.feed,
                isStale = now - mem.cachedAtMs > HOME_STALE_MS
            )
        }
        val raw = prefs.getString(key, null) ?: return null
        val payload = runCatching { json.decodeFromString<CachedHomeFeedPayload>(raw) }.getOrNull()
            ?: return null
        homeMemCache.put(key, payload)
        return SwrCacheEntry(
            value = payload.feed,
            isStale = now - payload.cachedAtMs > HOME_STALE_MS
        )
    }

    fun putHomeFeed(mood: String?, feed: HomeFeed) {
        if (feed.forYouSongs.isEmpty() && feed.quickPicks.isEmpty() && feed.recommendedPlaylists.isEmpty()) return
        val key = homeKey(mood)
        val payload = CachedHomeFeedPayload(
            cachedAtMs = System.currentTimeMillis(),
            feed = feed
        )
        homeMemCache.put(key, payload)
        writeExecutor.execute {
            runCatching {
                prefs.edit().putString(key, json.encodeToString(payload)).apply()
            }
        }
    }

    fun getSearchResults(query: String, filter: SearchFilter): SwrCacheEntry<SearchResults>? {
        val key = searchKey(query, filter)
        val now = System.currentTimeMillis()
        searchMemCache.get(key)?.let { mem ->
            if (now - mem.cachedAtMs > SEARCH_EXPIRE_MS) return null
            return SwrCacheEntry(
                value = mem.results,
                isStale = now - mem.cachedAtMs > SEARCH_STALE_MS
            )
        }
        val file = File(searchDir, "$key.json")
        if (!file.exists()) return null
        val payload = runCatching {
            json.decodeFromString<CachedSearchPayload>(file.readText())
        }.getOrNull() ?: return null
        if (now - payload.cachedAtMs > SEARCH_EXPIRE_MS) {
            runCatching { file.delete() }
            return null
        }
        searchMemCache.put(key, payload)
        return SwrCacheEntry(
            value = payload.results,
            isStale = now - payload.cachedAtMs > SEARCH_STALE_MS
        )
    }

    fun putSearchResults(query: String, filter: SearchFilter, results: SearchResults) {
        if (results.songs.isEmpty() && results.videos.isEmpty() && results.collections.isEmpty()) return
        val key = searchKey(query, filter)
        val payload = CachedSearchPayload(
            cachedAtMs = System.currentTimeMillis(),
            results = results
        )
        searchMemCache.put(key, payload)
        writeExecutor.execute {
            runCatching {
                val files = searchDir.listFiles()
                if (files != null && files.size > 40) {
                    files.sortedBy { it.lastModified() }.take(files.size - 30).forEach { it.delete() }
                }
                File(searchDir, "$key.json").writeText(json.encodeToString(payload))
            }
        }
    }

    fun clearDiscoveryCache() {
        homeMemCache.evictAll()
        writeExecutor.execute {
            prefs.edit().clear().apply()
            runCatching { searchDir.deleteRecursively(); searchDir.mkdirs() }
        }
    }

    private fun homeKey(mood: String?): String {
        val norm = mood?.trim()?.lowercase()?.ifEmpty { "all" } ?: "all"
        return "home_feed_$norm"
    }

    private fun searchKey(query: String, filter: SearchFilter): String {
        val norm = "${query.trim().lowercase()}|${filter.name}"
        return norm.hashCode().toUInt().toString(16)
    }

    private companion object {
        const val PREFS_NAME = "slim_swr_cache"
        const val HOME_STALE_MS = 5L * 60L * 1000L
        const val SEARCH_STALE_MS = 3L * 60L * 1000L
        const val SEARCH_EXPIRE_MS = 24L * 60L * 60L * 1000L
    }
}
