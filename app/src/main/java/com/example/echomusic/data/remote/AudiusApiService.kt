package com.example.echomusic.data.remote

import android.util.Log
import com.example.echomusic.domain.model.CollectionType
import com.example.echomusic.domain.model.RemoteCollection
import com.example.echomusic.domain.model.Song
import com.example.echomusic.domain.model.SourceType
import com.example.echomusic.domain.model.StreamResolution
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AudiusApiService @Inject constructor(
    private val httpClient: HttpClient,
    private val okHttpClient: OkHttpClient
) {
    suspend fun getTrendingTracks(genre: String? = null, limit: Int = 20): List<Song> =
        withContext(Dispatchers.IO) {
            runCatching {
                val resp: AudiusTracksResponse = httpClient.get("$BASE_URL/tracks/trending") {
                    parameter("limit", limit)
                    parameter("app_name", APP_NAME)
                    if (!genre.isNullOrBlank()) {
                        parameter("genre", genre)
                    }
                }.body()
                resp.data.mapNotNull { it.toSongOrNull() }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                Log.w(TAG, "Audius getTrendingTracks failed", err)
            }.getOrDefault(emptyList())
        }

    suspend fun searchTracks(query: String, limit: Int = 20): List<Song> =
        withContext(Dispatchers.IO) {
            runCatching {
                val resp: AudiusTracksResponse = httpClient.get("$BASE_URL/tracks/search") {
                    parameter("query", query)
                    parameter("limit", limit)
                    parameter("app_name", APP_NAME)
                }.body()
                resp.data.mapNotNull { it.toSongOrNull() }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                Log.w(TAG, "Audius searchTracks failed for query=$query", err)
            }.getOrDefault(emptyList())
        }

    suspend fun getTrendingPlaylists(limit: Int = 10): List<RemoteCollection> =
        withContext(Dispatchers.IO) {
            runCatching {
                val resp: AudiusPlaylistsResponse = httpClient.get("$BASE_URL/playlists/trending") {
                    parameter("limit", limit)
                    parameter("app_name", APP_NAME)
                }.body()
                resp.data.mapNotNull { it.toRemoteCollection() }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                Log.w(TAG, "Audius getTrendingPlaylists failed", err)
            }.getOrDefault(emptyList())
        }

    suspend fun searchPlaylists(
        query: String,
        albumsOnly: Boolean? = null,
        limit: Int = 10
    ): List<RemoteCollection> = withContext(Dispatchers.IO) {
        runCatching {
            val resp: AudiusPlaylistsResponse = httpClient.get("$BASE_URL/playlists/search") {
                parameter("query", query)
                parameter("limit", limit)
                parameter("app_name", APP_NAME)
            }.body()
            resp.data
                .filter { albumsOnly == null || it.isAlbum == albumsOnly }
                .mapNotNull { it.toRemoteCollection() }
        }.onFailure { err ->
            if (err is CancellationException) throw err
            Log.w(TAG, "Audius searchPlaylists failed for query=$query", err)
        }.getOrDefault(emptyList())
    }

    suspend fun getPlaylistTracks(playlistId: String): List<Song> =
        withContext(Dispatchers.IO) {
            val rawId = playlistId.removePrefix(AUDIUS_PLAYLIST_PREFIX)
            runCatching {
                val resp: AudiusTracksResponse = httpClient.get("$BASE_URL/playlists/$rawId/tracks") {
                    parameter("app_name", APP_NAME)
                }.body()
                resp.data.mapNotNull { it.toSongOrNull() }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                Log.w(TAG, "Audius getPlaylistTracks failed for id=$rawId", err)
            }.getOrDefault(emptyList())
        }

    @Volatile
    private var cachedDiscoveryHosts: List<String> = emptyList()
    @Volatile
    private var discoveryHostsCachedAtMs: Long = 0L

    private suspend fun getBackupDiscoveryHosts(): List<String> {
        val now = System.currentTimeMillis()
        val current = cachedDiscoveryHosts
        if (current.isNotEmpty() && now - discoveryHostsCachedAtMs < DISCOVERY_HOST_TTL_MS) {
            return current
        }
        return runCatching {
            val resp: AudiusDiscoveryHostsResponse = httpClient.get("https://api.audius.co").body()
            resp.data.map { it.trimEnd('/') }.filter { it.startsWith("http") }.take(3).also {
                if (it.isNotEmpty()) {
                    cachedDiscoveryHosts = it
                    discoveryHostsCachedAtMs = now
                }
            }
        }.getOrDefault(current)
    }

    suspend fun resolveStreamUrl(
        rawOrPrefixedId: String,
        excludeUrls: Set<String> = emptySet()
    ): StreamResolution? =
        withContext(Dispatchers.IO) {
            val trackId = rawOrPrefixedId.removePrefix(AUDIUS_TRACK_PREFIX)
            if (trackId.isBlank()) return@withContext null
            val primaryEndpoint = "$BASE_URL/tracks/$trackId/stream?app_name=$APP_NAME"
            val backupEndpoints = getBackupDiscoveryHosts()
                .map { host -> "$host/v1/tracks/$trackId/stream?app_name=$APP_NAME" }
                .filterNot { it in excludeUrls }
            val candidates = (listOf(primaryEndpoint) + backupEndpoints)
                .distinct()
                .filterNot { it in excludeUrls }

            for (endpoint in candidates) {
                var hardMissing = false
                val probed = runCatching {
                    val req = Request.Builder()
                        .url(endpoint)
                        .header("User-Agent", StreamRequestHeaders.CHROME_USER_AGENT)
                        .header("Range", "bytes=0-1023")
                        .build()
                    okHttpClient.newCall(req).execute().use { resp ->
                        val finalUrl = resp.request.url.toString()
                        when {
                            resp.code in 200..299 && finalUrl !in excludeUrls -> {
                                val contentType = resp.header("Content-Type") ?: "audio/mpeg"
                                StreamResolution(
                                    streamUrl = finalUrl,
                                    mimeType = contentType,
                                    bitrate = 320_000,
                                    fallbackUrls = candidates.filter { it != finalUrl && it != endpoint } + endpoint,
                                    isHls = false
                                )
                            }
                            resp.code == 404 || resp.code == 410 || resp.code == 403 -> {
                                hardMissing = true
                                Log.w(TAG, "Audius stream returned ${resp.code} for $trackId")
                                null
                            }
                            else -> {
                                // Non-fatal HTTP status (e.g., 405/416/5xx on Range probe); return direct URL for ExoPlayer
                                StreamResolution(
                                    streamUrl = finalUrl.takeIf { it !in excludeUrls } ?: endpoint,
                                    mimeType = "audio/mpeg",
                                    bitrate = 320_000,
                                    fallbackUrls = candidates.filter { it != endpoint },
                                    isHls = false
                                )
                            }
                        }
                    }
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                    Log.w(TAG, "Audius resolveStreamUrl probe warning for $trackId ($endpoint)", err)
                }.getOrNull()

                if (probed != null) return@withContext probed
                if (!hardMissing && endpoint !in excludeUrls) {
                    return@withContext StreamResolution(
                        streamUrl = endpoint,
                        mimeType = "audio/mpeg",
                        bitrate = 320_000,
                        fallbackUrls = candidates.filter { it != endpoint },
                        isHls = false
                    )
                }
            }
            null
        }

    private fun AudiusTrackDto.toSongOrNull(): Song? {
        if (id.isBlank() || title.isNullOrBlank()) return null
        val popularity = (playCount ?: 0L).coerceAtLeast(0L) +
            (favoriteCount ?: 0L).coerceAtLeast(0L) * 10L
        return Song(
            id = "$AUDIUS_TRACK_PREFIX$id",
            title = title.trim(),
            artist = user?.name?.takeIf { it.isNotBlank() } ?: "Independent Artist",
            album = genre?.takeIf { it.isNotBlank() }.orEmpty(),
            durationMs = (duration ?: 0L) * 1000L,
            artworkUrl = artwork?.bestUrl(),
            sourceType = SourceType.STREAM,
            popularityScore = popularity
        )
    }

    private fun AudiusPlaylistDto.toRemoteCollection(): RemoteCollection? {
        if (id.isBlank() || playlistName.isNullOrBlank()) return null
        val collectionId = "$AUDIUS_PLAYLIST_PREFIX$id"
        return RemoteCollection(
            id = collectionId,
            title = playlistName.trim(),
            subtitle = user?.name?.takeIf { it.isNotBlank() } ?: "Playlist",
            artworkUrl = artwork?.bestUrl(),
            type = if (isAlbum == true) CollectionType.ALBUM else CollectionType.PLAYLIST,
            url = collectionId
        )
    }

    companion object {
        private const val TAG = "AudiusApi"
        private const val BASE_URL = "https://api.audius.co/v1"
        private const val APP_NAME = "SlimMusic"
        private const val DISCOVERY_HOST_TTL_MS = 10L * 60L * 1000L
        const val AUDIUS_TRACK_PREFIX = "aud_"
        const val AUDIUS_PLAYLIST_PREFIX = "aud_pl_"
    }
}

@Serializable
private data class AudiusDiscoveryHostsResponse(
    val data: List<String> = emptyList()
)

@Serializable
private data class AudiusTracksResponse(
    val data: List<AudiusTrackDto> = emptyList()
)

@Serializable
private data class AudiusPlaylistsResponse(
    val data: List<AudiusPlaylistDto> = emptyList()
)

@Serializable
private data class AudiusTrackDto(
    val id: String = "",
    val title: String? = null,
    val duration: Long? = null,
    val genre: String? = null,
    @SerialName("play_count")
    val playCount: Long? = null,
    @SerialName("favorite_count")
    val favoriteCount: Long? = null,
    val user: AudiusUserDto? = null,
    val artwork: AudiusArtworkDto? = null
)

@Serializable
private data class AudiusPlaylistDto(
    val id: String = "",
    @SerialName("playlist_name")
    val playlistName: String? = null,
    @SerialName("is_album")
    val isAlbum: Boolean? = null,
    val user: AudiusUserDto? = null,
    val artwork: AudiusArtworkDto? = null
)

@Serializable
private data class AudiusUserDto(
    val name: String? = null
)

@Serializable
private data class AudiusArtworkDto(
    @SerialName("150x150")
    val small: String? = null,
    @SerialName("480x480")
    val medium: String? = null,
    @SerialName("1000x1000")
    val large: String? = null
) {
    fun bestUrl(): String? = large ?: medium ?: small
}
