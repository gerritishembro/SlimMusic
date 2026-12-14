package com.example.echomusic.data.remote

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.http.isSuccess
import kotlinx.serialization.Serializable
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class LrclibResponse(
    val id: Long = 0L,
    val trackName: String? = null,
    val artistName: String? = null,
    val albumName: String? = null,
    val duration: Double? = null,
    val instrumental: Boolean = false,
    val plainLyrics: String? = null,
    val syncedLyrics: String? = null
)

@Singleton
class LrclibService @Inject constructor(
    private val httpClient: HttpClient
) {
    suspend fun getLyrics(
        trackName: String,
        artistName: String,
        albumName: String?,
        durationMs: Long
    ): LrclibResponse? {
        val cleanTrack = cleanQueryToken(trackName)
        val cleanArtist = cleanQueryToken(artistName)
        if (cleanTrack.isBlank()) return null

        val direct = runCatching {
            val response = httpClient.get("https://lrclib.net/api/get") {
                parameter("track_name", cleanTrack)
                if (cleanArtist.isNotBlank()) parameter("artist_name", cleanArtist)
                if (!albumName.isNullOrBlank()) parameter("album_name", albumName.trim())
                if (durationMs > 0L) parameter("duration", (durationMs / 1000L).toInt())
            }
            if (response.status.isSuccess()) response.body<LrclibResponse>() else null
        }.getOrNull()

        if (direct != null && (!direct.syncedLyrics.isNullOrBlank() || !direct.plainLyrics.isNullOrBlank() || direct.instrumental)) {
            return direct
        }

        // Fallback to fuzzy search endpoint
        return runCatching {
            val response = httpClient.get("https://lrclib.net/api/search") {
                parameter("q", "$cleanTrack $cleanArtist".trim())
            }
            if (response.status.isSuccess()) {
                val results = response.body<List<LrclibResponse>>()
                results.firstOrNull { !it.syncedLyrics.isNullOrBlank() } ?: results.firstOrNull()
            } else {
                null
            }
        }.getOrNull()
    }

    private fun cleanQueryToken(raw: String): String {
        return raw
            .replace(Regex("\\s*[\\[(].*?(official|video|audio|lyrics|hd|4k|mv).*?[\\])]", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
