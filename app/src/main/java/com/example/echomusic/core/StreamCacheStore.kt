package com.example.echomusic.core

import java.util.concurrent.ConcurrentHashMap

/**
 * Cached stream resolution for one track/variant. Moved from EchoDataSourceFactory so
 * both the native Rust cache and the Kotlin fallback share the same shape.
 */
data class CachedStreamEntry(
    val urls: List<String>,
    val resolvedAtMs: Long,
    val isHls: Boolean,
    val hasVideo: Boolean = false,
    val highlightStartMs: Long = 0L,
    val companionAudioUrl: String? = null
)

sealed interface CacheResolveDecision {
    data class Direct(val url: String) : CacheResolveDecision
    data class HlsRedirect(val url: String) : CacheResolveDecision
    data class CompanionRedirect(val videoUrl: String, val audioUrl: String) : CacheResolveDecision
    data class CompanionAudioUrl(val url: String) : CacheResolveDecision
    data object ResolveFresh : CacheResolveDecision
}

data class AdvanceFallbackResult(
    val nextUrl: String?,
    val staleUrls: List<String>
)

/**
 * Stream URL cache + failed URL table + fallback/expiry policy.
 * Backed by the Rust core when the native library is loaded, otherwise by the
 * behaviour-identical [KotlinStreamCacheStore].
 */
interface StreamCacheStore {
    fun put(key: String, entry: CachedStreamEntry): String?
    fun getValidEntry(videoId: String, preferVideo: Boolean, nowMs: Long, safetyBufferMs: Long): CachedStreamEntry?
    fun resolve(
        videoId: String,
        preferVideo: Boolean,
        allowHlsRedirect: Boolean,
        isCompanionAudio: Boolean,
        nowMs: Long,
        safetyBufferMs: Long
    ): CacheResolveDecision
    fun failedUrls(videoId: String, nowMs: Long): Set<String>
    fun recordFailed(videoId: String, url: String, nowMs: Long)
    fun advanceFallback(videoId: String, preferVideo: Boolean, nowMs: Long, safetyBufferMs: Long): AdvanceFallbackResult
    fun invalidate(videoId: String, nowMs: Long): List<String>

    companion object {
        const val URL_TTL_MS = 15L * 60L * 1000L
        const val EXPIRY_SAFETY_BUFFER_MS = 90L * 1000L
        const val FAILED_URL_TTL_MS = 2L * 60L * 1000L

        fun create(): StreamCacheStore {
            if (RustCore.isAvailable) {
                runCatching { NativeStreamCacheStore() }.getOrNull()?.let { return it }
            }
            return KotlinStreamCacheStore()
        }

        fun cacheKey(videoId: String, preferVideo: Boolean): String =
            if (preferVideo) "${videoId}_v" else videoId
    }
}

private fun isExpired(url: String, nowMs: Long, safetyBufferMs: Long): Boolean {
    val expireMs = CoreBridge.urlExpiryMs(url)
    return expireMs >= 0L && nowMs + safetyBufferMs >= expireMs
}

/** JNI-backed implementation of [StreamCacheStore]. All policy runs in Rust. */
class NativeStreamCacheStore : StreamCacheStore {
    private val handle: Long = RustCore.streamCacheCreate()
    private val lock = Any()

    init {
        require(handle != 0L) { "Stream cache handle unavailable" }
    }

    override fun put(key: String, entry: CachedStreamEntry): String? {
        synchronized(lock) {
            val previous = RustCore.streamCachePut(
                handle,
                key,
                entry.urls.toTypedArray(),
                entry.resolvedAtMs,
                entry.isHls,
                entry.hasVideo,
                entry.highlightStartMs,
                entry.companionAudioUrl
            )
            return previous.ifEmpty { null }
        }
    }

    override fun getValidEntry(videoId: String, preferVideo: Boolean, nowMs: Long, safetyBufferMs: Long): CachedStreamEntry? {
        synchronized(lock) {
            val fields = RustCore.streamCacheGetEntry(handle, videoId, preferVideo, nowMs, safetyBufferMs)
                ?: return null
            if (fields.size < 2) return null
            val meta = fields[0].split('|')
            if (meta.size < 4) return null
            return CachedStreamEntry(
                urls = fields.drop(2),
                resolvedAtMs = meta[0].toLongOrNull() ?: return null,
                isHls = meta[1] == "1",
                hasVideo = meta[2] == "1",
                highlightStartMs = meta[3].toLongOrNull() ?: 0L,
                companionAudioUrl = fields[1].ifEmpty { null }
            )
        }
    }

    override fun resolve(
        videoId: String,
        preferVideo: Boolean,
        allowHlsRedirect: Boolean,
        isCompanionAudio: Boolean,
        nowMs: Long,
        safetyBufferMs: Long
    ): CacheResolveDecision {
        val encoded = synchronized(lock) {
            RustCore.streamCacheResolve(
                handle,
                videoId,
                preferVideo,
                allowHlsRedirect,
                isCompanionAudio,
                nowMs,
                safetyBufferMs
            )
        }
        if (encoded.isEmpty() || encoded[0] == 'R') return CacheResolveDecision.ResolveFresh
        val rest = encoded.substring(1).removePrefix("\u001f")
        return when (encoded[0]) {
            'D' -> CacheResolveDecision.Direct(rest)
            'H' -> CacheResolveDecision.HlsRedirect(rest)
            'U' -> CacheResolveDecision.CompanionAudioUrl(rest)
            'C' -> {
                val split = rest.split('\u001f', limit = 2)
                if (split.size == 2) {
                    CacheResolveDecision.CompanionRedirect(split[0], split[1])
                } else {
                    CacheResolveDecision.ResolveFresh
                }
            }
            else -> CacheResolveDecision.ResolveFresh
        }
    }

    override fun failedUrls(videoId: String, nowMs: Long): Set<String> {
        val urls = synchronized(lock) {
            RustCore.streamCacheFailedUrls(handle, videoId, nowMs)
        }
        return urls.toSet()
    }

    override fun recordFailed(videoId: String, url: String, nowMs: Long) {
        synchronized(lock) {
            RustCore.streamCacheRecordFailed(handle, videoId, url, nowMs)
        }
    }

    override fun advanceFallback(videoId: String, preferVideo: Boolean, nowMs: Long, safetyBufferMs: Long): AdvanceFallbackResult {
        val fields = synchronized(lock) {
            RustCore.streamCacheAdvanceFallback(handle, videoId, preferVideo, nowMs, safetyBufferMs)
        }
        return AdvanceFallbackResult(
            nextUrl = fields.firstOrNull()?.ifEmpty { null },
            staleUrls = if (fields.size > 1) fields.drop(1) else emptyList()
        )
    }

    override fun invalidate(videoId: String, nowMs: Long): List<String> {
        val stale = synchronized(lock) {
            RustCore.streamCacheInvalidate(handle, videoId, nowMs)
        }
        return stale.toList()
    }

    fun close() {
        if (handle != 0L) {
            runCatching { RustCore.streamCacheDestroy(handle) }
        }
    }
}

/** Kotlin fallback with the same cache, expiry and fallback rules as the Rust core. */
class KotlinStreamCacheStore : StreamCacheStore {
    private val entries = ConcurrentHashMap<String, CachedStreamEntry>()
    private val failed = ConcurrentHashMap<String, MutableList<Pair<String, Long>>>()
    private val lock = Any()

    override fun put(key: String, entry: CachedStreamEntry): String? = synchronized(lock) {
        val previous = entries.put(key, entry)?.urls?.firstOrNull()
        val newPrimary = entry.urls.firstOrNull()
        if (previous != null && newPrimary != null && previous != newPrimary) previous else null
    }

    override fun getValidEntry(videoId: String, preferVideo: Boolean, nowMs: Long, safetyBufferMs: Long): CachedStreamEntry? = synchronized(lock) {
        val key = StreamCacheStore.cacheKey(videoId, preferVideo)
        val entry = entries[key] ?: if (preferVideo) entries[StreamCacheStore.cacheKey(videoId, false)] else null
        entry?.takeIf { valid(it, nowMs, safetyBufferMs) }
    }

    private fun valid(entry: CachedStreamEntry, nowMs: Long, safetyBufferMs: Long): Boolean {
        if (nowMs - entry.resolvedAtMs >= StreamCacheStore.URL_TTL_MS) return false
        val primary = entry.urls.firstOrNull() ?: return false
        return !isExpired(primary, nowMs, safetyBufferMs)
    }

    override fun resolve(
        videoId: String,
        preferVideo: Boolean,
        allowHlsRedirect: Boolean,
        isCompanionAudio: Boolean,
        nowMs: Long,
        safetyBufferMs: Long
    ): CacheResolveDecision = synchronized(lock) {
        val cached = entries[StreamCacheStore.cacheKey(videoId, preferVideo)]
        if (cached != null) {
            val fresh = nowMs - cached.resolvedAtMs < StreamCacheStore.URL_TTL_MS
            if (isCompanionAudio && fresh) {
                val companion = cached.companionAudioUrl
                if (!companion.isNullOrEmpty() && !isExpired(companion, nowMs, safetyBufferMs)) {
                    return CacheResolveDecision.CompanionAudioUrl(companion)
                }
            }
            if (fresh && (!cached.isHls || allowHlsRedirect)) {
                val url = cached.urls.firstOrNull()
                if (url != null && !isExpired(url, nowMs, safetyBufferMs)) {
                    if (cached.isHls && allowHlsRedirect) return CacheResolveDecision.HlsRedirect(url)
                    val companion = cached.companionAudioUrl
                    if (!companion.isNullOrEmpty() && allowHlsRedirect) {
                        return CacheResolveDecision.CompanionRedirect(url, companion)
                    }
                    return CacheResolveDecision.Direct(url)
                }
            }
        }
        CacheResolveDecision.ResolveFresh
    }

    override fun failedUrls(videoId: String, nowMs: Long): Set<String> = synchronized(lock) {
        val list = failed[videoId] ?: return emptySet()
        list.removeAll { nowMs - it.second > StreamCacheStore.FAILED_URL_TTL_MS }
        list.map { it.first }.toSet()
    }

    override fun recordFailed(videoId: String, url: String, nowMs: Long) {
        if (url.isEmpty()) return
        synchronized(lock) {
            val list = failed.getOrPut(videoId) { mutableListOf() }
            list.removeAll { nowMs - it.second > StreamCacheStore.FAILED_URL_TTL_MS }
            if (list.none { it.first == url }) list.add(url to nowMs)
        }
    }

    override fun advanceFallback(videoId: String, preferVideo: Boolean, nowMs: Long, safetyBufferMs: Long): AdvanceFallbackResult = synchronized(lock) {
        val key = StreamCacheStore.cacheKey(videoId, preferVideo)
        val entry = entries[key] ?: entries[StreamCacheStore.cacheKey(videoId, false)]
        val staleUrls = ArrayList<String>()
        if (entry != null) {
            val failedUrl = entry.urls.firstOrNull()
            if (!failedUrl.isNullOrEmpty()) {
                recordFailed(videoId, failedUrl, nowMs)
                staleUrls.add(failedUrl)
            }
            val remaining = entry.urls.drop(1).filter { it.isNotBlank() && !isExpired(it, nowMs, safetyBufferMs) }
            if (remaining.isNotEmpty() && !entry.isHls && entry.companionAudioUrl == null &&
                nowMs - entry.resolvedAtMs < StreamCacheStore.URL_TTL_MS
            ) {
                entries[key] = entry.copy(urls = remaining)
                return AdvanceFallbackResult(remaining.first(), staleUrls)
            }
        }
        val invalidated = invalidate(videoId, nowMs)
        AdvanceFallbackResult(null, invalidated)
    }

    override fun invalidate(videoId: String, nowMs: Long): List<String> = synchronized(lock) {
        val stale = ArrayList<String>()
        listOf(
            StreamCacheStore.cacheKey(videoId, false),
            StreamCacheStore.cacheKey(videoId, true)
        ).forEach { key ->
            entries.remove(key)?.let { entry ->
                entry.urls.firstOrNull()?.takeIf { it.isNotEmpty() }?.let { first ->
                    recordFailed(videoId, first, nowMs)
                    stale.add(first)
                }
                entry.companionAudioUrl?.takeIf { it.isNotEmpty() }?.let { companion ->
                    recordFailed(videoId, companion, nowMs)
                    stale.add(companion)
                }
            }
        }
        stale
    }
}
