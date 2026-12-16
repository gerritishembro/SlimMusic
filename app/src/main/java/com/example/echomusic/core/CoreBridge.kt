package com.example.echomusic.core

import com.example.echomusic.domain.model.Song

/**
 * Single entry point for the small pure functions that live in the Rust core.
 * Every function has a Kotlin fallback with the same behaviour so the app keeps working
 * if the native library is not available.
 */
object CoreBridge {
    val nativeAvailable: Boolean get() = RustCore.isAvailable

    // Precompiled once; the old code built these Regex objects on every call.
    private val artistFeatRegex = Regex("\\s*(feat\\.|ft\\.|featuring|&|,).*")
    private val artistInvalidRegex = Regex("[^a-z0-9 ]")
    private val artistSpaceRegex = Regex("\\s+")
    private val expiryRegex = Regex("(?:[?&]expire=|/expire/)(\\d{9,12})")

    fun normalizeArtistKey(artist: String): String {
        if (RustCore.isAvailable) {
            runCatching { RustCore.normalizeArtistKey(artist) }.getOrNull()?.let { return it }
        }
        return artist.lowercase()
            .replace(artistFeatRegex, "")
            .replace(artistInvalidRegex, " ")
            .replace(artistSpaceRegex, " ")
            .trim()
    }

    /** Returns the URL expiry time in ms, or -1 when the URL has no expiry timestamp. */
    fun urlExpiryMs(url: String): Long {
        if (RustCore.isAvailable) {
            runCatching { RustCore.urlExpiryMs(url) }.getOrNull()?.let { return it }
        }
        val expireSec = expiryRegex.find(url)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: return -1L
        return expireSec * 1000L
    }

    fun computeByteRanges(
        startOffset: Long,
        totalBytes: Long,
        lineCount: Int = 8
    ): List<LongRange> {
        if (RustCore.isAvailable) {
            val flat = runCatching {
                RustCore.computeByteRanges(startOffset, totalBytes, lineCount)
            }.getOrNull()
            if (flat != null) {
                val count = flat.size / 2
                val result = ArrayList<LongRange>(count)
                for (i in 0 until count) {
                    result.add(flat[i * 2]..flat[i * 2 + 1])
                }
                return result
            }
        }
        val safeStart = startOffset.coerceAtLeast(0L)
        if (totalBytes <= 0L || safeStart >= totalBytes) return emptyList()
        val remaining = totalBytes - safeStart
        val segments = lineCount.coerceIn(1, remaining.coerceAtMost(64L).toInt().coerceAtLeast(1))
        val chunkSize = remaining / segments
        val remainder = remaining % segments
        val result = ArrayList<LongRange>(segments)
        var cursor = safeStart
        for (i in 0 until segments) {
            val extra = if (i < remainder) 1L else 0L
            val segLen = chunkSize + extra
            if (segLen <= 0L) continue
            val segEnd = (cursor + segLen - 1L).coerceAtMost(totalBytes - 1L)
            result.add(cursor..segEnd)
            cursor = segEnd + 1L
        }
        return result
    }

    /** Milliseconds to wait before each of the 3 stream-recovery attempts. */
    fun recoveryDelaysMs(): LongArray {
        if (RustCore.isAvailable) {
            val native = runCatching { RustCore.recoveryDelaysMs() }.getOrNull()
            if (native != null && native.isNotEmpty()) return native
        }
        return longArrayOf(0L, 500L, 1000L)
    }

    /**
     * Merge order for search results: local songs whose title matches the query first,
     * then remote songs, then the remaining local songs, with duplicate ids removed.
     */
    fun mergeSearchOrder(localSongs: List<Song>, remoteSongs: List<Song>, query: String): List<Song> {
        if (localSongs.isEmpty() && remoteSongs.isEmpty()) return emptyList()
        if (RustCore.isAvailable) {
            val ids = runCatching {
                RustCore.mergeSearchOrder(
                    localSongs.map { it.id }.toTypedArray(),
                    localSongs.map { it.title }.toTypedArray(),
                    remoteSongs.map { it.id }.toTypedArray(),
                    query
                )
            }.getOrNull()
            if (ids != null) {
                val byId = HashMap<String, Song>(localSongs.size + remoteSongs.size)
                localSongs.forEach { byId.putIfAbsent(it.id, it) }
                remoteSongs.forEach { byId.putIfAbsent(it.id, it) }
                val out = ArrayList<Song>(ids.size)
                ids.forEach { id -> byId[id]?.let { out.add(it) } }
                return out
            }
        }
        val trimmed = query.trim()
        val exactLocal = if (trimmed.isEmpty()) {
            emptyList()
        } else {
            localSongs.filter {
                it.title.equals(trimmed, ignoreCase = true) ||
                    it.title.startsWith(trimmed, ignoreCase = true)
            }
        }
        val otherLocal = localSongs.filterNot { it in exactLocal }
        val seen = HashSet<String>(localSongs.size + remoteSongs.size)
        val out = ArrayList<Song>(localSongs.size + remoteSongs.size)
        for (song in exactLocal + remoteSongs + otherLocal) {
            if (seen.add(song.id)) out.add(song)
        }
        return out
    }
}
