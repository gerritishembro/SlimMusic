package com.example

import com.example.echomusic.data.remote.YouTubeAccountService
import com.example.echomusic.domain.model.Playlist
import com.example.echomusic.domain.model.Song
import com.example.echomusic.domain.model.SourceType
import com.example.echomusic.service.AudioReactiveMetrics
import com.example.echomusic.service.BassSpectrumAnalyzer
import com.example.echomusic.service.FastDownloadManager
import com.example.echomusic.service.SharedPlayerHolder
import kotlin.math.PI
import kotlin.math.sin
import com.example.echomusic.ui.components.MascotMood
import com.example.echomusic.ui.components.classifySongMood
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EchoEnhancementsTest {

    @Test
    fun `computeByteRanges splits full file into 8 contiguous lines without gaps or overlaps`() {
        val total = 10_000_003L
        val ranges = FastDownloadManager.computeByteRanges(startOffset = 0L, totalBytes = total, lineCount = 8)

        assertEquals(8, ranges.size)
        assertEquals(0L, ranges.first().first)
        assertEquals(total - 1L, ranges.last().last)

        for (i in 0 until ranges.lastIndex) {
            assertEquals(ranges[i].last + 1L, ranges[i + 1].first)
        }
        val summed = ranges.sumOf { it.last - it.first + 1L }
        assertEquals(total, summed)
    }

    @Test
    fun `computeByteRanges reuses cached prefix and splits remaining bytes cleanly`() {
        val prefix = 262_144L
        val total = 8_000_000L
        val ranges = FastDownloadManager.computeByteRanges(startOffset = prefix, totalBytes = total, lineCount = 8)

        assertEquals(8, ranges.size)
        assertEquals(prefix, ranges.first().first)
        assertEquals(total - 1L, ranges.last().last)
        for (i in 0 until ranges.lastIndex) {
            assertEquals(ranges[i].last + 1L, ranges[i + 1].first)
        }
        assertEquals(total - prefix, ranges.sumOf { it.last - it.first + 1L })
    }

    @Test
    fun `computeByteRanges handles small and boundary sizes safely`() {
        assertTrue(FastDownloadManager.computeByteRanges(startOffset = 512L, totalBytes = 512L, lineCount = 8).isEmpty())
        assertTrue(FastDownloadManager.computeByteRanges(startOffset = 0L, totalBytes = 0L, lineCount = 8).isEmpty())

        val tiny = FastDownloadManager.computeByteRanges(startOffset = 0L, totalBytes = 3L, lineCount = 8)
        assertEquals(3, tiny.size)
        assertEquals(0L..0L, tiny[0])
        assertEquals(1L..1L, tiny[1])
        assertEquals(2L..2L, tiny[2])
    }

    @Test
    fun `classifySongMood selects matching mascot emotions`() {
        val base = Song(
            id = "s1",
            title = "",
            artist = "Artist",
            album = "Album",
            durationMs = 180_000L,
            sourceType = SourceType.STREAM
        )
        assertEquals(MascotMood.SAD, classifySongMood(base.copy(title = "Heartbreak Goodbye"), isPlaying = true))
        assertEquals(MascotMood.LOVE, classifySongMood(base.copy(title = "Forever Valentine Love"), isPlaying = true))
        assertEquals(MascotMood.HYPE, classifySongMood(base.copy(title = "Phonk Bass Rage"), isPlaying = true))
        assertEquals(MascotMood.CHILL, classifySongMood(base.copy(title = "Midnight Lofi Chill"), isPlaying = true))
        assertEquals(MascotMood.HAPPY, classifySongMood(base.copy(title = "Track One"), isPlaying = true))
        assertEquals(MascotMood.IDLE, classifySongMood(base.copy(title = "Track One"), isPlaying = false))
        assertEquals(MascotMood.IDLE, classifySongMood(null, isPlaying = false))
    }

    @Test
    fun `youtube playlist sync paginates beyond 50 tracks using nextPageToken`() = runBlocking {
        val jsonMedia = "application/json; charset=utf-8".toMediaType()
        var videoDurationBatches = 0

        val okHttp = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val url = req.url
                val path = url.encodedPath
                val bodyJson = when {
                    path.endsWith("/playlists") -> """
                        {
                          "items": [
                            {
                              "id": "PL_BIG",
                              "snippet": {
                                "title": "Mega Mix",
                                "description": "Full playlist"
                              },
                              "contentDetails": { "itemCount": 55 }
                            }
                          ]
                        }
                    """.trimIndent()

                    path.endsWith("/playlistItems") -> {
                        val pageToken = url.queryParameter("pageToken")
                        if (pageToken == null) {
                            val items = (1..50).joinToString(",") { idx ->
                                """
                                {
                                  "snippet": {
                                    "title": "Song $idx",
                                    "videoOwnerChannelTitle": "Artist $idx",
                                    "resourceId": { "videoId": "vid_$idx" }
                                  },
                                  "contentDetails": { "videoId": "vid_$idx" }
                                }
                                """.trimIndent()
                            }
                            """{"nextPageToken":"PAGE_2","items":[$items]}"""
                        } else {
                            val items = (51..55).joinToString(",") { idx ->
                                """
                                {
                                  "snippet": {
                                    "title": "Song $idx",
                                    "videoOwnerChannelTitle": "Artist $idx",
                                    "resourceId": { "videoId": "vid_$idx" }
                                  },
                                  "contentDetails": { "videoId": "vid_$idx" }
                                }
                                """.trimIndent()
                            }
                            """{"items":[$items]}"""
                        }
                    }

                    path.endsWith("/videos") -> {
                        videoDurationBatches++
                        val ids = url.queryParameter("id").orEmpty().split(",").filter { it.isNotBlank() }
                        val items = ids.joinToString(",") { id ->
                            """
                            {
                              "id": "$id",
                              "contentDetails": { "duration": "PT3M10S" },
                              "statistics": { "viewCount": "1000" }
                            }
                            """.trimIndent()
                        }
                        """{"items":[$items]}"""
                    }

                    else -> """{"items":[]}"""
                }

                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .header("Content-Type", "application/json")
                    .body(bodyJson.toResponseBody(jsonMedia))
                    .build()
            }
            .build()

        val ktorClient = HttpClient(OkHttp) {
            engine { preconfigured = okHttp }
            install(ContentNegotiation) {
                json(Json { ignoreUnknownKeys = true; isLenient = true })
            }
        }

        val service = YouTubeAccountService(ktorClient)
        val result = service.fetchUserPlaylists("fake-token").getOrThrow()

        assertEquals(1, result.size)
        assertEquals(55, result.first().tracks.size)
        assertEquals("vid_1", result.first().tracks.first().id)
        assertEquals("vid_55", result.first().tracks.last().id)
        assertEquals(190_000L, result.first().tracks.last().durationMs)
        assertEquals(2, videoDurationBatches)
    }

    @Test
    fun `custom playlist order places specific playlist at top and respects sortOrder`() {
        val p1 = Playlist(id = "pl_1", name = "Chill Beats", sortOrder = 2)
        val p2 = Playlist(id = "pl_2", name = "Morning Focus", sortOrder = 0)
        val p3 = Playlist(id = "pl_3", name = "Late Night Phonk", sortOrder = 1)

        val list = listOf(p1, p2, p3)
        val sorted = list.sortedBy { it.sortOrder }

        assertEquals("pl_2", sorted[0].id)
        assertEquals("pl_3", sorted[1].id)
        assertEquals("pl_1", sorted[2].id)

        // Simulate "Move to top" for pl_1
        val movedToTop = listOf(p1.copy(sortOrder = 0)) +
            listOf(p2.copy(sortOrder = 1), p3.copy(sortOrder = 2))
        val reordered = movedToTop.sortedBy { it.sortOrder }
        assertEquals("pl_1", reordered[0].id)
        assertEquals("pl_2", reordered[1].id)
    }
}
