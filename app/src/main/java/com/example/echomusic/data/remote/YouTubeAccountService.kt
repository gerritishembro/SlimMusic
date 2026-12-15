package com.example.echomusic.data.remote

import android.accounts.Account
import android.app.Activity
import android.app.PendingIntent
import android.content.Intent
import android.util.Log
import com.example.echomusic.domain.model.Playlist
import com.example.echomusic.domain.model.Song
import com.example.echomusic.domain.model.SourceType
import com.example.echomusic.domain.model.upgradeArtworkUrl
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import javax.inject.Inject
import javax.inject.Singleton

sealed interface YouTubeAuthResult {
    data class Authorized(val accessToken: String) : YouTubeAuthResult
    data class NeedsConsent(val pendingIntent: PendingIntent) : YouTubeAuthResult
    data class Failed(val message: String) : YouTubeAuthResult
}

data class SyncedYouTubePlaylist(
    val playlist: Playlist,
    val tracks: List<Song>
)

data class SyncedYouTubeLibrary(
    val playlists: List<SyncedYouTubePlaylist>,
    val likedTracks: List<Song>
)

@Singleton
class YouTubeAccountService @Inject constructor(
    private val httpClient: HttpClient
) {
    suspend fun requestYouTubeAuthorization(activity: Activity): YouTubeAuthResult {
        return try {
            val builder = AuthorizationRequest.builder()
                .setRequestedScopes(listOf(Scope(YOUTUBE_READONLY_SCOPE)))
            runCatching { Firebase.auth.currentUser?.email }.getOrNull()?.takeIf { it.isNotBlank() }?.let { email ->
                builder.setAccount(Account(email, "com.google"))
            }
            val result = Identity.getAuthorizationClient(activity)
                .authorize(builder.build())
                .await()
            val pending = if (result.hasResolution()) result.pendingIntent else null
            val token = result.accessToken
            when {
                pending != null -> YouTubeAuthResult.NeedsConsent(pending)
                !token.isNullOrBlank() -> YouTubeAuthResult.Authorized(token)
                else -> YouTubeAuthResult.Failed(
                    "Geen YouTube toestemming ontvangen. Controleer OAuth client & Test Users in Google Cloud ($GCP_PROJECT_ID)."
                )
            }
        } catch (e: ApiException) {
            Log.w(TAG, "YouTube OAuth ApiException status=${e.statusCode}", e)
            val detail = when (e.statusCode) {
                10 -> "Developer error (10): voeg SHA-1 & Android OAuth client toe in Google Cloud ($GCP_PROJECT_ID)."
                7 -> "Geen netwerkverbinding tijdens YouTube toestemming."
                else -> e.localizedMessage ?: "YouTube OAuth fout (${e.statusCode})"
            }
            YouTubeAuthResult.Failed(detail)
        } catch (e: Exception) {
            Log.w(TAG, "YouTube OAuth authorization failed", e)
            YouTubeAuthResult.Failed(e.localizedMessage ?: "YouTube account authorization failed")
        }
    }

    fun extractTokenFromIntent(activity: Activity, resultCode: Int, data: Intent?): Result<String> = runCatching {
        if (resultCode != Activity.RESULT_OK || data == null) {
            error("YouTube toestemming geannuleerd")
        }
        val result = Identity.getAuthorizationClient(activity)
            .getAuthorizationResultFromIntent(data)
        result.accessToken?.takeIf { it.isNotBlank() }
            ?: error("YouTube toestemming is niet verleend. Voeg youtube.readonly toe in Google Cloud.")
    }

    suspend fun fetchUserLibrary(accessToken: String): Result<SyncedYouTubeLibrary> =
        withContext(Dispatchers.IO) {
            runCatching {
                val playlists = fetchUserPlaylists(accessToken).getOrThrow()
                val liked = fetchLikedTracksInternal(accessToken)
                SyncedYouTubeLibrary(playlists = playlists, likedTracks = liked)
            }
        }

    suspend fun fetchUserPlaylists(accessToken: String): Result<List<SyncedYouTubePlaylist>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val allPlaylistItems = mutableListOf<YtPlaylistItemDto>()
                var pageToken: String? = null
                var pages = 0
                do {
                    val response = httpClient.get("$YT_API_BASE/playlists") {
                        header(HttpHeaders.Authorization, "Bearer $accessToken")
                        parameter("part", "snippet,contentDetails")
                        parameter("mine", "true")
                        parameter("maxResults", 50)
                        if (!pageToken.isNullOrBlank()) {
                            parameter("pageToken", pageToken)
                        }
                    }
                    if (!response.status.isSuccess()) {
                        val code = response.status.value
                        error("YouTube Data API error ($code). Schakel YouTube Data API v3 in voor project $GCP_PROJECT_ID en verleen toestemming.")
                    }
                    val parsed: YtPlaylistsResponse = response.body()
                    allPlaylistItems += parsed.items
                    pageToken = parsed.nextPageToken?.takeIf { it.isNotBlank() }
                    pages++
                } while (pageToken != null && pages < MAX_PLAYLIST_PAGES)

                val now = System.currentTimeMillis()
                allPlaylistItems.mapNotNull { item ->
                    val title = item.snippet?.title?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                    val thumb = upgradeArtworkUrl(item.snippet.thumbnails?.bestUrl())
                    val tracks = fetchPlaylistItemsInternal(accessToken, item.id)
                    val playlistId = "$YT_PLAYLIST_PREFIX${item.id}"
                    SyncedYouTubePlaylist(
                        playlist = Playlist(
                            id = playlistId,
                            name = title,
                            description = item.snippet.description.orEmpty().trim(),
                            artworkUrl = thumb ?: tracks.firstOrNull()?.artworkUrl,
                            trackCount = tracks.size.takeIf { it > 0 } ?: (item.contentDetails?.itemCount ?: 0),
                            createdAt = now,
                            updatedAt = now,
                            source = Playlist.SOURCE_YTMUSIC,
                            externalUrl = "https://music.youtube.com/playlist?list=${item.id}"
                        ),
                        tracks = tracks
                    )
                }
            }
        }

    private suspend fun fetchLikedTracksInternal(accessToken: String): List<Song> {
        return runCatching {
            val collected = mutableListOf<Song>()
            var pageToken: String? = null
            var pages = 0
            do {
                val response = httpClient.get("$YT_API_BASE/videos") {
                    header(HttpHeaders.Authorization, "Bearer $accessToken")
                    parameter("part", "snippet,contentDetails,statistics")
                    parameter("myRating", "like")
                    parameter("maxResults", 50)
                    if (!pageToken.isNullOrBlank()) {
                        parameter("pageToken", pageToken)
                    }
                }
                if (!response.status.isSuccess()) break
                val body: YtVideosResponse = response.body()
                body.items.mapNotNullTo(collected) { item ->
                    val title = item.snippet?.title?.trim().orEmpty()
                    if (title.isBlank()) return@mapNotNullTo null
                    val channel = (item.snippet?.channelTitle ?: item.snippet?.videoOwnerChannelTitle)
                        ?.removeSuffix(" - Topic")
                        ?.trim()
                        ?.takeIf { it.isNotBlank() }
                        ?: "YouTube Music"
                    Song(
                        id = item.id,
                        title = title,
                        artist = channel,
                        album = "YouTube Likes",
                        durationMs = parseIso8601DurationMs(item.contentDetails?.duration),
                        artworkUrl = upgradeArtworkUrl(item.snippet?.thumbnails?.bestUrl()),
                        sourceType = SourceType.STREAM,
                        liked = true,
                        popularityScore = item.statistics?.viewCount?.toLongOrNull() ?: 0L,
                        isVideo = false
                    )
                }
                pageToken = body.nextPageToken?.takeIf { it.isNotBlank() }
                pages++
            } while (pageToken != null && pages < MAX_LIKED_PAGES)
            collected.distinctBy { it.id }
        }.getOrDefault(emptyList())
    }

    private suspend fun fetchPlaylistItemsInternal(
        accessToken: String,
        youtubePlaylistId: String
    ): List<Song> {
        return runCatching {
            val rawSongs = mutableListOf<Song>()
            var pageToken: String? = null
            var pages = 0
            do {
                val response = httpClient.get("$YT_API_BASE/playlistItems") {
                    header(HttpHeaders.Authorization, "Bearer $accessToken")
                    parameter("part", "snippet,contentDetails")
                    parameter("playlistId", youtubePlaylistId)
                    parameter("maxResults", 50)
                    if (!pageToken.isNullOrBlank()) {
                        parameter("pageToken", pageToken)
                    }
                }
                if (!response.status.isSuccess()) break
                val body: YtPlaylistItemsResponse = response.body()
                body.items.mapNotNullTo(rawSongs) { item ->
                    val videoId = item.contentDetails?.videoId
                        ?: item.snippet?.resourceId?.videoId
                        ?: return@mapNotNullTo null
                    val title = item.snippet?.title?.trim().orEmpty()
                    if (title.isBlank() || title.equals("Private video", true) || title.equals("Deleted video", true)) {
                        return@mapNotNullTo null
                    }
                    val channel = item.snippet?.videoOwnerChannelTitle
                        ?.removeSuffix(" - Topic")
                        ?.trim()
                        ?.takeIf { it.isNotBlank() }
                        ?: "YouTube Music"
                    val art = upgradeArtworkUrl(item.snippet?.thumbnails?.bestUrl())
                    Song(
                        id = videoId,
                        title = title,
                        artist = channel,
                        album = "YouTube Music",
                        durationMs = 0L,
                        artworkUrl = art,
                        sourceType = SourceType.STREAM,
                        isVideo = false
                    )
                }
                pageToken = body.nextPageToken?.takeIf { it.isNotBlank() }
                pages++
            } while (pageToken != null && pages < MAX_PLAYLIST_ITEMS_PAGES)
            enrichDurations(accessToken, rawSongs.distinctBy { it.id })
        }.getOrDefault(emptyList())
    }

    private suspend fun enrichDurations(accessToken: String, songs: List<Song>): List<Song> {
        if (songs.isEmpty()) return songs
        return runCatching {
            val byId = mutableMapOf<String, YtVideoDto>()
            songs.chunked(50).forEach { batch ->
                val ids = batch.joinToString(",") { it.id }
                val resp = httpClient.get("$YT_API_BASE/videos") {
                    header(HttpHeaders.Authorization, "Bearer $accessToken")
                    parameter("part", "contentDetails,statistics")
                    parameter("id", ids)
                }
                if (resp.status.isSuccess()) {
                    val videoResp: YtVideosResponse = resp.body()
                    videoResp.items.forEach { dto -> byId[dto.id] = dto }
                }
            }
            songs.map { song ->
                val meta = byId[song.id]
                val durMs = parseIso8601DurationMs(meta?.contentDetails?.duration)
                val views = meta?.statistics?.viewCount?.toLongOrNull() ?: 0L
                song.copy(
                    durationMs = if (durMs > 0L) durMs else song.durationMs,
                    popularityScore = views
                )
            }
        }.getOrDefault(songs)
    }

    private fun parseIso8601DurationMs(raw: String?): Long {
        if (raw.isNullOrBlank()) return 0L
        val match = Regex("^PT(?:(\\d+)H)?(?:(\\d+)M)?(?:(\\d+)S)?$").matchEntire(raw.trim()) ?: return 0L
        val h = match.groupValues[1].toLongOrNull() ?: 0L
        val m = match.groupValues[2].toLongOrNull() ?: 0L
        val s = match.groupValues[3].toLongOrNull() ?: 0L
        return ((h * 3600L) + (m * 60L) + s) * 1000L
    }

    companion object {
        private const val TAG = "YouTubeAccount"
        private const val YT_API_BASE = "https://www.googleapis.com/youtube/v3"
        private const val MAX_PLAYLIST_PAGES = 10
        private const val MAX_LIKED_PAGES = 10
        private const val MAX_PLAYLIST_ITEMS_PAGES = 50
        const val GCP_PROJECT_ID = "gen-lang-client-0382140483"
        const val YOUTUBE_READONLY_SCOPE = "https://www.googleapis.com/auth/youtube.readonly"
        const val YT_PLAYLIST_PREFIX = "ytpl_"
    }
}

@Serializable
private data class YtPlaylistsResponse(
    val items: List<YtPlaylistItemDto> = emptyList(),
    val nextPageToken: String? = null
)

@Serializable
private data class YtPlaylistItemDto(
    val id: String = "",
    val snippet: YtSnippetDto? = null,
    val contentDetails: YtPlaylistContentDetailsDto? = null
)

@Serializable
private data class YtPlaylistContentDetailsDto(
    val itemCount: Int? = null
)

@Serializable
private data class YtPlaylistItemsResponse(
    val items: List<YtPlaylistEntryDto> = emptyList(),
    val nextPageToken: String? = null
)

@Serializable
private data class YtPlaylistEntryDto(
    val snippet: YtSnippetDto? = null,
    val contentDetails: YtVideoContentDetailsDto? = null
)

@Serializable
private data class YtSnippetDto(
    val title: String? = null,
    val description: String? = null,
    val thumbnails: YtThumbnailsDto? = null,
    val resourceId: YtResourceIdDto? = null,
    val channelTitle: String? = null,
    val videoOwnerChannelTitle: String? = null
)

@Serializable
private data class YtResourceIdDto(
    val videoId: String? = null
)

@Serializable
private data class YtVideoContentDetailsDto(
    val videoId: String? = null,
    val duration: String? = null
)

@Serializable
private data class YtThumbnailsDto(
    val maxres: YtThumbnailDto? = null,
    val standard: YtThumbnailDto? = null,
    val high: YtThumbnailDto? = null,
    val medium: YtThumbnailDto? = null,
    val default: YtThumbnailDto? = null
) {
    fun bestUrl(): String? = maxres?.url ?: standard?.url ?: high?.url ?: medium?.url ?: default?.url
}

@Serializable
private data class YtThumbnailDto(
    val url: String? = null
)

@Serializable
private data class YtVideosResponse(
    val items: List<YtVideoDto> = emptyList(),
    val nextPageToken: String? = null
)

@Serializable
private data class YtVideoDto(
    val id: String = "",
    val snippet: YtSnippetDto? = null,
    val contentDetails: YtVideoContentDetailsDto? = null,
    val statistics: YtVideoStatsDto? = null
)

@Serializable
private data class YtVideoStatsDto(
    @SerialName("viewCount")
    val viewCount: String? = null
)
