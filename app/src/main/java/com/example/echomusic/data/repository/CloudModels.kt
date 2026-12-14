package com.example.echomusic.data.repository

import androidx.annotation.Keep
import com.example.echomusic.domain.model.Playlist
import com.example.echomusic.domain.model.Song
import com.example.echomusic.domain.model.SourceType
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class CloudSongDoc(
    @DocumentId val id: String = "",
    val title: String = "",
    val artist: String = "",
    val album: String? = null,
    val durationMs: Long = 0L,
    val artworkUrl: String? = null,
    val sourceType: String = SourceType.STREAM.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toDomain(liked: Boolean = false): Song = Song(
        id = id,
        title = title.ifBlank { "Untitled Track" },
        artist = artist.ifBlank { "Unknown Artist" },
        album = album.orEmpty(),
        durationMs = durationMs.coerceAtLeast(0L),
        artworkUrl = artworkUrl,
        sourceType = SourceType.fromRaw(sourceType),
        liked = liked
    )
}

@Keep
@IgnoreExtraProperties
data class CloudPlaylistDoc(
    @DocumentId val id: String = "",
    val name: String = "",
    val description: String? = null,
    val artworkUrl: String? = null,
    val trackCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toDomain(): Playlist = Playlist(
        id = id,
        name = name.ifBlank { "Playlist" },
        description = description.orEmpty(),
        artworkUrl = artworkUrl,
        trackCount = trackCount.toInt().coerceAtLeast(0),
        createdAt = createdAt?.toDate()?.time ?: 0L,
        updatedAt = updatedAt?.toDate()?.time ?: 0L
    )
}

@Keep
@IgnoreExtraProperties
data class CloudPlaylistTrackDoc(
    @DocumentId val id: String = "",
    val title: String = "",
    val artist: String = "",
    val album: String? = null,
    val durationMs: Long = 0L,
    val artworkUrl: String? = null,
    val sourceType: String = SourceType.STREAM.name,
    val position: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toDomain(): Song = Song(
        id = id,
        title = title.ifBlank { "Untitled Track" },
        artist = artist.ifBlank { "Unknown Artist" },
        album = album.orEmpty(),
        durationMs = durationMs.coerceAtLeast(0L),
        artworkUrl = artworkUrl,
        sourceType = SourceType.fromRaw(sourceType)
    )
}

@Keep
@IgnoreExtraProperties
data class CloudHistoryDoc(
    @DocumentId val id: String = "",
    val title: String = "",
    val artist: String = "",
    val album: String? = null,
    val durationMs: Long = 0L,
    val artworkUrl: String? = null,
    val sourceType: String = SourceType.STREAM.name,
    val playCount: Long = 1L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toDomain(): Song = Song(
        id = id,
        title = title.ifBlank { "Untitled Track" },
        artist = artist.ifBlank { "Unknown Artist" },
        album = album.orEmpty(),
        durationMs = durationMs.coerceAtLeast(0L),
        artworkUrl = artworkUrl,
        sourceType = SourceType.fromRaw(sourceType),
        playCount = playCount.toInt().coerceAtLeast(1),
        lastPlayedAt = updatedAt?.toDate()?.time ?: createdAt?.toDate()?.time
    )
}
