package com.example.echomusic.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.echomusic.domain.model.Playlist
import com.example.echomusic.domain.model.Song
import com.example.echomusic.domain.model.SourceType

@Entity(tableName = "songs")
data class SongEntity(
    @PrimaryKey val id: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val durationMs: Long = 0L,
    val artworkUrl: String? = null,
    val sourceType: String = SourceType.STREAM.name,
    val localUri: String? = null,
    val liked: Boolean = false,
    val downloaded: Boolean = false,
    val downloadProgress: Float = 0f,
    val addedAt: Long = System.currentTimeMillis(),
    val lastPlayedAt: Long? = null,
    val playCount: Int = 0,
    val isVideo: Boolean = false,
    val disliked: Boolean = false
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String = "",
    val artworkUrl: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val source: String = Playlist.SOURCE_LOCAL,
    val externalUrl: String? = null,
    val sortOrder: Int = 0
)

@Entity(
    tableName = "playlist_songs",
    primaryKeys = ["playlistId", "songId"],
    indices = [Index(value = ["playlistId"]), Index(value = ["songId"])]
)
data class PlaylistSongCrossRef(
    val playlistId: String,
    val songId: String,
    val position: Int,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "search_history")
data class SearchHistoryEntity(
    @PrimaryKey val query: String,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "artist_affinity")
data class ArtistAffinityEntity(
    @PrimaryKey val artistKey: String,
    val artistName: String,
    val score: Int = 0,
    val negativeStreak: Int = 0,
    val updatedAt: Long = System.currentTimeMillis()
)

fun SongEntity.toDomain(): Song = Song(
    id = id,
    title = title,
    artist = artist,
    album = album,
    durationMs = durationMs,
    artworkUrl = com.example.echomusic.domain.model.upgradeArtworkUrl(artworkUrl),
    sourceType = SourceType.fromRaw(sourceType),
    localUri = localUri,
    liked = liked,
    downloaded = downloaded,
    downloadProgress = downloadProgress,
    playCount = playCount,
    lastPlayedAt = lastPlayedAt,
    isVideo = isVideo,
    disliked = disliked
)

fun Song.toEntity(existingAddedAt: Long = System.currentTimeMillis()): SongEntity = SongEntity(
    id = id,
    title = title,
    artist = artist,
    album = album,
    durationMs = durationMs,
    artworkUrl = com.example.echomusic.domain.model.upgradeArtworkUrl(artworkUrl),
    sourceType = sourceType.name,
    localUri = localUri,
    liked = liked,
    downloaded = downloaded,
    downloadProgress = downloadProgress,
    addedAt = existingAddedAt,
    lastPlayedAt = lastPlayedAt,
    playCount = playCount,
    isVideo = isVideo,
    disliked = disliked
)

fun PlaylistEntity.toDomain(trackCount: Int = 0): Playlist = Playlist(
    id = id,
    name = name,
    description = description,
    artworkUrl = com.example.echomusic.domain.model.upgradeArtworkUrl(artworkUrl),
    trackCount = trackCount,
    createdAt = createdAt,
    updatedAt = updatedAt,
    source = source,
    externalUrl = externalUrl,
    sortOrder = sortOrder
)
