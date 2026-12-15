package com.example

import com.example.echomusic.data.remote.LrcParser
import com.example.echomusic.domain.model.AudioQuality
import com.example.echomusic.domain.model.SearchFilter
import com.example.echomusic.domain.model.SourceType
import com.example.echomusic.domain.model.StreamResolution
import com.example.echomusic.domain.model.ThemePreset
import com.example.echomusic.domain.model.upgradeArtworkUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun `lrc parser extracts timestamps and tracks active line`() {
        val rawLrc = """
            [ti:Echoes]
            [00:10.50]First verse begins
            [00:15.20][00:30.00]Chorus line
            [00:22.000]Second verse line
        """.trimIndent()

        val lines = LrcParser.parse(rawLrc)
        assertEquals(4, lines.size)
        assertEquals(10_500L, lines[0].timeMs)
        assertEquals("First verse begins", lines[0].text)
        assertEquals(15_200L, lines[1].timeMs)
        assertEquals(22_000L, lines[2].timeMs)
        assertEquals(30_000L, lines[3].timeMs)

        assertEquals(-1, LrcParser.activeLineIndex(lines, 5_000L))
        assertEquals(0, LrcParser.activeLineIndex(lines, 10_500L))
        assertEquals(1, LrcParser.activeLineIndex(lines, 18_000L))
        assertEquals(3, LrcParser.activeLineIndex(lines, 45_000L))
    }

    @Test
    fun `enums safely fallback on unknown raw values`() {
        assertEquals(SourceType.STREAM, SourceType.fromRaw("unknown"))
        assertEquals(SourceType.LOCAL, SourceType.fromRaw("local"))
        assertEquals(AudioQuality.HIGH, AudioQuality.fromRaw(null))
        assertEquals(AudioQuality.MEDIUM, AudioQuality.fromRaw("medium"))
        assertEquals(ThemePreset.BOTANICAL_SAGE, ThemePreset.fromRaw(null))
        assertEquals(ThemePreset.BOTANICAL_SAGE, ThemePreset.fromRaw("bad_theme"))
        assertEquals(ThemePreset.CRIMSON_VELVET, ThemePreset.fromRaw("CRIMSON_VELVET"))
        val res = StreamResolution("https://example.com/master.m3u8", "application/x-mpegURL", 128_000, isHls = true)
        assertTrue(res.isHls)
    }

    @Test
    fun `upgradeArtworkUrl upgrades low-res covers to max resolution`() {
        assertEquals(
            "https://lh3.googleusercontent.com/abc=w1080-h1080-l90-rj",
            upgradeArtworkUrl("https://lh3.googleusercontent.com/abc=w120-h120-l90-rj")
        )
        assertEquals(
            "https://i1.sndcdn.com/artworks-123-t500x500.jpg",
            upgradeArtworkUrl("https://i1.sndcdn.com/artworks-123-large.jpg")
        )
        assertEquals(
            "https://i.ytimg.com/vi/xyz/hqdefault.jpg",
            upgradeArtworkUrl("https://i.ytimg.com/vi/xyz/mqdefault.jpg")
        )
        assertTrue(SearchFilter.VIDEOS in SearchFilter.entries)
    }
}
