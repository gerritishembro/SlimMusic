package com.example

import com.example.echomusic.core.CacheResolveDecision
import com.example.echomusic.core.CachedStreamEntry
import com.example.echomusic.core.CoreBridge
import com.example.echomusic.core.KotlinStreamCacheStore
import com.example.echomusic.core.StreamCacheStore
import com.example.echomusic.domain.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies the Kotlin fallback side of the Rust core has the same behaviour as the
 * Rust unit tests in rust/slimcore (which run on the host with `cargo test`).
 */
class CoreLogicTest {

    private fun entry(urls: List<String>, resolvedAt: Long, isHls: Boolean = false): CachedStreamEntry =
        CachedStreamEntry(urls = urls, resolvedAtMs = resolvedAt, isHls = isHls)

    @Test
    fun `normalizeArtistKey matches rust rules`() {
        assertEquals("the weeknd", CoreBridge.normalizeArtistKey("The Weeknd"))
        assertEquals("daft punk", CoreBridge.normalizeArtistKey("Daft Punk feat. Pharrell"))
        assertEquals("calvin harris", CoreBridge.normalizeArtistKey("Calvin Harris ft. Rihanna"))
        assertEquals("chase", CoreBridge.normalizeArtistKey("Chase & Status"))
        assertEquals("tyler", CoreBridge.normalizeArtistKey("Tyler, The Creator"))
        assertEquals("a b c d", CoreBridge.normalizeArtistKey("  A.B-C_D  "))
    }

    @Test
    fun `urlExpiryMs reads query and path expire values`() {
        assertEquals(
            1_900_000_000_000L,
            CoreBridge.urlExpiryMs("https://rr1.googlevideo.com/videoplayback?itag=140&expire=1900000000&x=1")
        )
        assertEquals(
            1_900_000_000_000L,
            CoreBridge.urlExpiryMs("https://manifest.googlevideo.com/api/manifest/hls_playlist/expire/1900000000/c/IOS/index.m3u8")
        )
        assertEquals(-1L, CoreBridge.urlExpiryMs("https://cdn.example.com/a.mp3?xexpire=123"))
        assertEquals(-1L, CoreBridge.urlExpiryMs("https://cdn.example.com/a.mp3"))
        assertEquals(-1L, CoreBridge.urlExpiryMs("https://cdn.example.com/a?expire=12345"))
    }

    @Test
    fun `computeByteRanges splits files and respects cached prefix`() {
        val ranges = CoreBridge.computeByteRanges(0, 10_000_003L, 8)
        assertEquals(8, ranges.size)
        assertEquals(0L, ranges.first().first)
        assertEquals(10_000_002L, ranges.last().last)
        for (i in 0 until ranges.lastIndex) {
            assertEquals(ranges[i].last + 1L, ranges[i + 1].first)
        }
        val prefixed = CoreBridge.computeByteRanges(262_144L, 8_000_000L, 8)
        assertEquals(262_144L, prefixed.first().first)
        assertTrue(CoreBridge.computeByteRanges(512, 512, 8).isEmpty())
        assertTrue(CoreBridge.computeByteRanges(0, 0, 8).isEmpty())
        assertEquals(listOf(0L..0L, 1L..1L, 2L..2L), CoreBridge.computeByteRanges(0, 3, 8))
        assertEquals(64, CoreBridge.computeByteRanges(0, 10_000, 200).size)
    }

    @Test
    fun `recovery delays are immediate then linear backoff`() {
        assertEquals(listOf(0L, 500L, 1000L), CoreBridge.recoveryDelaysMs().toList())
    }

    @Test
    fun `mergeSearchOrder puts matching local songs first then remote then other local`() {
        val local = listOf(
            Song(id = "local_other", title = "Some Other Song", artist = "A"),
            Song(id = "local_exact", title = "Blinding Lights", artist = "B"),
            Song(id = "local_prefix", title = "Blinding Lights Remix", artist = "C")
        )
        val remote = listOf(
            Song(id = "yt_1", title = "Blinding Lights", artist = "B"),
            Song(id = "yt_2", title = "Blinding Lights Live", artist = "B")
        )
        val merged = CoreBridge.mergeSearchOrder(local, remote, "blinding lights")
        assertEquals(listOf("local_exact", "local_prefix", "yt_1", "yt_2", "local_other"), merged.map { it.id })
    }

    @Test
    fun `kotlin stream cache caches, expires, redirects and falls back like rust`() {
        val cache: StreamCacheStore = KotlinStreamCacheStore()
        val now = 10_000L
        val safety = StreamCacheStore.EXPIRY_SAFETY_BUFFER_MS

        assertEquals(
            CacheResolveDecision.ResolveFresh,
            cache.resolve("id", false, true, false, now, safety)
        )
        cache.put("id", entry(listOf("https://a", "https://b", "https://c"), now))
        assertEquals("https://a", cache.getValidEntry("id", false, now + 5_000, safety)?.urls?.first())
        assertEquals(
            CacheResolveDecision.Direct("https://a"),
            cache.resolve("id", false, true, false, now + 5_000, safety)
        )

        val first = cache.advanceFallback("id", false, now + 6_000, safety)
        assertEquals("https://b", first.nextUrl)
        assertEquals(listOf("https://a"), first.staleUrls)
        assertEquals(setOf("https://a"), cache.failedUrls("id", now + 6_000))
        assertEquals(
            CacheResolveDecision.Direct("https://b"),
            cache.resolve("id", false, true, false, now + 6_001, safety)
        )

        val second = cache.advanceFallback("id", false, now + 7_000, safety)
        assertEquals("https://c", second.nextUrl)
        val third = cache.advanceFallback("id", false, now + 8_000, safety)
        assertNull(third.nextUrl)
        assertEquals(listOf("https://c"), third.staleUrls)
        assertNull(cache.getValidEntry("id", false, now + 8_000, safety))

        // TTL expiry
        cache.put("ttl", entry(listOf("https://x"), now))
        assertNull(cache.getValidEntry("ttl", false, now + StreamCacheStore.URL_TTL_MS, safety))

        // preferVideo falls back to base entry
        cache.put("base", entry(listOf("https://base"), now))
        assertEquals("https://base", cache.getValidEntry("base", true, now + 1_000, safety)?.urls?.first())

        // HLS and companion decisions
        cache.put("hls", entry(listOf("https://hls"), now, isHls = true))
        assertEquals(
            CacheResolveDecision.HlsRedirect("https://hls"),
            cache.resolve("hls", false, true, false, now + 1_000, safety)
        )
        assertEquals(
            CacheResolveDecision.ResolveFresh,
            cache.resolve("hls", false, false, false, now + 1_000, safety)
        )
        cache.put(
            "comp",
            CachedStreamEntry(
                urls = listOf("https://video", "https://backup"),
                resolvedAtMs = now,
                isHls = false,
                companionAudioUrl = "https://audio"
            )
        )
        assertEquals(
            CacheResolveDecision.CompanionAudioUrl("https://audio"),
            cache.resolve("comp", false, true, true, now + 1_000, safety)
        )
        assertEquals(
            CacheResolveDecision.CompanionRedirect("https://video", "https://audio"),
            cache.resolve("comp", false, true, false, now + 1_000, safety)
        )
        assertEquals(
            CacheResolveDecision.Direct("https://video"),
            cache.resolve("comp", false, false, false, now + 1_000, safety)
        )
        val compAdvance = cache.advanceFallback("comp", false, now + 2_000, safety)
        assertNull(compAdvance.nextUrl)
        assertTrue(compAdvance.staleUrls.contains("https://video"))
        assertTrue(compAdvance.staleUrls.contains("https://audio"))

        // Failed URL TTL pruning and invalidation
        cache.recordFailed("prune", "https://bad", 1_000)
        assertFalse(cache.failedUrls("prune", 1_001).isEmpty())
        assertTrue(cache.failedUrls("prune", 1_000 + StreamCacheStore.FAILED_URL_TTL_MS + 1).isEmpty())
        cache.put("inv", entry(listOf("https://one"), now))
        assertEquals(listOf("https://one"), cache.invalidate("inv", now + 1_000))
        assertNull(cache.getValidEntry("inv", false, now + 1_000, safety))
    }
}
