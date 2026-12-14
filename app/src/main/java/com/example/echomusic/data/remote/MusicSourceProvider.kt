package com.example.echomusic.data.remote

import com.example.echomusic.domain.model.AudioQuality
import com.example.echomusic.domain.model.HomeFeed
import com.example.echomusic.domain.model.SearchFilter
import com.example.echomusic.domain.model.SearchResults
import com.example.echomusic.domain.model.Song
import com.example.echomusic.domain.model.StreamEngine
import com.example.echomusic.domain.model.StreamResolution

data class RemotePlaylistDetails(
    val id: String,
    val title: String,
    val artworkUrl: String?,
    val tracks: List<Song>
)

interface MusicSourceProvider {
    suspend fun search(query: String, filter: SearchFilter): Result<SearchResults>
    suspend fun resolveStream(
        videoId: String,
        quality: AudioQuality,
        titleHint: String? = null,
        artistHint: String? = null,
        preferVideo: Boolean = false,
        fallbackToAudioIfNoVideo: Boolean = false,
        excludeUrls: Set<String> = emptySet(),
        allowHls: Boolean = true,
        preferredEngine: StreamEngine = StreamEngine.AUTO,
        allowCrossSourceFallback: Boolean = true
    ): Result<StreamResolution>
    suspend fun getHomeFeed(mood: String? = null): Result<HomeFeed>
    suspend fun getTasteRecommendations(
        seedArtists: List<String>,
        seedSongs: List<Song>,
        excludeIds: Set<String>
    ): Result<List<Song>>
    suspend fun getDiscoveryPool(
        seedArtists: List<String>,
        exploreQueries: List<String>,
        includeVideos: Boolean = true
    ): Result<List<Song>>
    suspend fun getPlaylistTracks(urlOrId: String): Result<List<Song>>
    suspend fun getPlaylistDetails(urlOrId: String): Result<RemotePlaylistDetails>
    suspend fun getRelatedSongs(videoId: String): Result<List<Song>>
}
