package com.example.echomusic.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface SongDao {
    @Query("SELECT * FROM songs WHERE id = :id")
    suspend fun getSongById(id: String): SongEntity?

    @Query("SELECT * FROM songs WHERE id = :id")
    fun observeSongById(id: String): Flow<SongEntity?>

    @Query("SELECT * FROM songs WHERE liked = 1 ORDER BY addedAt DESC")
    fun observeLikedSongs(): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs WHERE downloaded = 1 ORDER BY addedAt DESC")
    fun observeDownloadedSongs(): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs WHERE sourceType = 'LOCAL' ORDER BY title ASC")
    fun observeLocalSongs(): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs WHERE sourceType = 'LOCAL' AND (title LIKE '%' || :query || '%' OR artist LIKE '%' || :query || '%' OR album LIKE '%' || :query || '%') ORDER BY title ASC")
    suspend fun searchLocalSongs(query: String): List<SongEntity>

    @Query("SELECT * FROM songs WHERE lastPlayedAt IS NOT NULL AND disliked = 0 ORDER BY lastPlayedAt DESC LIMIT :limit")
    fun observeRecentHistory(limit: Int = 25): Flow<List<SongEntity>>

    @Query(
        """
        SELECT * FROM songs
        WHERE liked = 1 OR downloaded = 1 OR sourceType = 'LOCAL'
           OR lastPlayedAt IS NOT NULL
           OR id IN (SELECT songId FROM playlist_songs)
        ORDER BY addedAt DESC
        """
    )
    fun observeLibrarySongs(): Flow<List<SongEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSong(song: SongEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSongs(songs: List<SongEntity>)

    @Query("UPDATE songs SET liked = :liked WHERE id = :id")
    suspend fun setLiked(id: String, liked: Boolean)

    @Query("UPDATE songs SET downloaded = :downloaded, downloadProgress = :progress WHERE id = :id")
    suspend fun setDownloadState(id: String, downloaded: Boolean, progress: Float)

    @Query("UPDATE songs SET downloaded = :downloaded, downloadProgress = :progress, localUri = :localUri WHERE id = :id")
    suspend fun setDownloadedWithUri(id: String, downloaded: Boolean, progress: Float, localUri: String?)

    @Query("UPDATE songs SET downloadProgress = 0 WHERE downloaded = 0 AND downloadProgress > 0")
    suspend fun resetIncompleteDownloadProgress()

    @Query("UPDATE songs SET lastPlayedAt = :timestamp, playCount = playCount + 1 WHERE id = :id")
    suspend fun recordPlay(id: String, timestamp: Long)

    @Query("DELETE FROM songs WHERE sourceType = 'LOCAL' AND id NOT IN (:activeIds)")
    suspend fun pruneMissingLocalSongs(activeIds: List<String>)

    @Query("DELETE FROM songs WHERE sourceType = 'LOCAL'")
    suspend fun clearLocalSongs()

    @Query("SELECT id, liked, downloaded, downloadProgress FROM songs WHERE liked = 1 OR downloaded = 1 OR downloadProgress > 0")
    fun observeSongStatuses(): Flow<List<SongStatusRow>>

    @Query("UPDATE songs SET disliked = :disliked, liked = CASE WHEN :disliked = 1 THEN 0 ELSE liked END WHERE id = :id")
    suspend fun setDisliked(id: String, disliked: Boolean)

    @Query("SELECT id FROM songs WHERE disliked = 1")
    suspend fun getDislikedSongIds(): List<String>

    @Query("UPDATE songs SET disliked = 0")
    suspend fun clearDislikedSongs()

    @Query("SELECT id FROM songs WHERE lastPlayedAt IS NOT NULL OR liked = 1 OR disliked = 1 OR id IN (SELECT songId FROM playlist_songs)")
    suspend fun getAllKnownSongIds(): List<String>

    @Query(
        """
        SELECT * FROM songs
        WHERE disliked = 0
          AND (lastPlayedAt IS NOT NULL OR liked = 1 OR id IN (SELECT songId FROM playlist_songs))
        ORDER BY liked DESC, playCount DESC, COALESCE(lastPlayedAt, addedAt) DESC
        LIMIT :limit
        """
    )
    suspend fun getTasteSeedSongs(limit: Int = 35): List<SongEntity>

    @Query(
        """
        SELECT COUNT(*) FROM songs
        WHERE disliked = 0
          AND (lastPlayedAt IS NOT NULL OR liked = 1 OR id IN (SELECT songId FROM playlist_songs))
        """
    )
    fun observeTasteSeedCount(): Flow<Int>
}

data class SongStatusRow(
    val id: String,
    val liked: Boolean,
    val downloaded: Boolean,
    val downloadProgress: Float
)

data class PlaylistWithCountRow(
    val id: String,
    val name: String,
    val description: String,
    val artworkUrl: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val source: String,
    val externalUrl: String?,
    val sortOrder: Int,
    val trackCount: Int
)

@Dao
interface PlaylistDao {
    @Query(
        """
        SELECT p.id, p.name, p.description, p.artworkUrl, p.createdAt, p.updatedAt,
               p.source, p.externalUrl, p.sortOrder, COUNT(ps.songId) AS trackCount
        FROM playlists p
        LEFT JOIN playlist_songs ps ON p.id = ps.playlistId
        GROUP BY p.id
        ORDER BY p.sortOrder ASC, p.updatedAt DESC
        """
    )
    fun observePlaylistsWithCount(): Flow<List<PlaylistWithCountRow>>

    @Query("SELECT * FROM playlists WHERE id = :playlistId")
    fun observePlaylist(playlistId: String): Flow<PlaylistEntity?>

    @Query("SELECT * FROM playlists WHERE id = :playlistId")
    suspend fun getPlaylistById(playlistId: String): PlaylistEntity?

    @Query("UPDATE playlists SET sortOrder = :sortOrder WHERE id = :playlistId")
    suspend fun updateSortOrder(playlistId: String, sortOrder: Int)

    @Query("UPDATE playlists SET artworkUrl = :artworkUrl WHERE id = :playlistId")
    suspend fun updateArtwork(playlistId: String, artworkUrl: String?)

    @Query(
        """
        SELECT s.* FROM songs s
        INNER JOIN playlist_songs ps ON s.id = ps.songId
        WHERE ps.playlistId = :playlistId
        ORDER BY ps.position ASC
        """
    )
    fun observePlaylistSongs(playlistId: String): Flow<List<SongEntity>>

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM playlist_songs WHERE playlistId = :playlistId")
    suspend fun getNextPosition(playlistId: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaylist(playlist: PlaylistEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCrossRef(crossRef: PlaylistSongCrossRef)

    @Query("DELETE FROM playlist_songs WHERE playlistId = :playlistId AND songId = :songId")
    suspend fun removeSongFromPlaylist(playlistId: String, songId: String)

    @Query("DELETE FROM playlist_songs WHERE playlistId = :playlistId")
    suspend fun clearPlaylistSongs(playlistId: String)

    @Query("DELETE FROM playlists WHERE id = :playlistId")
    suspend fun deletePlaylistById(playlistId: String)

    @Transaction
    suspend fun replacePlaylistTracks(playlistId: String, songIds: List<String>) {
        clearPlaylistSongs(playlistId)
        songIds.forEachIndexed { index, songId ->
            upsertCrossRef(
                PlaylistSongCrossRef(
                    playlistId = playlistId,
                    songId = songId,
                    position = index
                )
            )
        }
    }
}

@Dao
interface SearchHistoryDao {
    @Query("SELECT * FROM search_history ORDER BY timestamp DESC LIMIT :limit")
    fun observeHistory(limit: Int = 15): Flow<List<SearchHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertQuery(entry: SearchHistoryEntity)

    @Query("DELETE FROM search_history WHERE `query` = :query")
    suspend fun deleteQuery(query: String)

    @Query("DELETE FROM search_history")
    suspend fun clearAll()
}

@Dao
interface ArtistAffinityDao {
    @Query("SELECT * FROM artist_affinity WHERE artistKey = :artistKey")
    suspend fun getAffinity(artistKey: String): ArtistAffinityEntity?

    @Query("SELECT * FROM artist_affinity ORDER BY score DESC, updatedAt DESC")
    suspend fun getAllAffinities(): List<ArtistAffinityEntity>

    @Query("SELECT artistKey FROM artist_affinity WHERE score <= -3 OR negativeStreak >= 2")
    suspend fun getBlockedArtistKeys(): List<String>

    @Query("SELECT artistName FROM artist_affinity WHERE score > 0 ORDER BY score DESC, updatedAt DESC LIMIT :limit")
    suspend fun getTopPositiveArtists(limit: Int = 6): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAffinity(entity: ArtistAffinityEntity)

    @Query("DELETE FROM artist_affinity")
    suspend fun clearAll()
}
