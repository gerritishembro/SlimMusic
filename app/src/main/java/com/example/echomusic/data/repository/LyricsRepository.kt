package com.example.echomusic.data.repository

import com.example.echomusic.data.remote.LrcParser
import com.example.echomusic.data.remote.LrclibService
import com.example.echomusic.domain.model.LyricsResult
import com.example.echomusic.domain.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LyricsRepository @Inject constructor(
    private val lrclibService: LrclibService
) {
    private val cache = ConcurrentHashMap<String, LyricsResult>()

    suspend fun fetchLyrics(song: Song): LyricsResult = withContext(Dispatchers.IO) {
        cache[song.id]?.let { return@withContext it }

        val response = lrclibService.getLyrics(
            trackName = song.title,
            artistName = song.artist,
            albumName = song.album.takeIf { it.isNotBlank() },
            durationMs = song.durationMs
        )

        val result = if (response == null) {
            LyricsResult(trackId = song.id)
        } else {
            val parsedLines = LrcParser.parse(response.syncedLyrics)
            LyricsResult(
                trackId = song.id,
                syncedLines = parsedLines,
                plainLyrics = response.plainLyrics?.takeIf { it.isNotBlank() },
                instrumental = response.instrumental
            )
        }
        cache[song.id] = result
        result
    }
}
