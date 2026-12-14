package com.example.echomusic.data.repository

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.example.echomusic.data.local.SongDao
import com.example.echomusic.data.local.toDomain
import com.example.echomusic.data.local.toEntity
import com.example.echomusic.domain.model.Song
import com.example.echomusic.domain.model.SourceType
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LocalMediaRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val songDao: SongDao
) {
    fun hasAudioPermission(): Boolean {
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }

    fun observeLocalSongs(): Flow<List<Song>> =
        songDao.observeLocalSongs().map { list -> list.map { it.toDomain() } }

    suspend fun searchLocalSongs(query: String): List<Song> = withContext(Dispatchers.IO) {
        if (query.isBlank()) emptyList()
        else songDao.searchLocalSongs(query.trim()).map { it.toDomain() }
    }

    suspend fun scanDeviceAudio(): Result<List<Song>> = withContext(Dispatchers.IO) {
        runCatching {
            if (!hasAudioPermission()) {
                return@runCatching emptyList()
            }

            val scanned = mutableListOf<Song>()
            val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
            } else {
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            }

            val projection = arrayOf(
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.ALBUM,
                MediaStore.Audio.Media.DURATION,
                MediaStore.Audio.Media.ALBUM_ID
            )
            val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= 10000"
            val sortOrder = "${MediaStore.Audio.Media.TITLE} ASC"

            context.contentResolver.query(
                collection,
                projection,
                selection,
                null,
                sortOrder
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)

                while (cursor.moveToNext()) {
                    val mediaId = cursor.getLong(idCol)
                    val contentUri = ContentUris.withAppendedId(
                        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                        mediaId
                    )
                    val albumId = cursor.getLong(albumIdCol)
                    val artUri = ContentUris.withAppendedId(
                        "content://media/external/audio/albumart".toUri(),
                        albumId
                    ).toString()

                    val songId = "local_$mediaId"
                    val existing = songDao.getSongById(songId)
                    scanned += Song(
                        id = songId,
                        title = cursor.getString(titleCol)?.takeIf { it.isNotBlank() } ?: "Local Track",
                        artist = cursor.getString(artistCol)
                            ?.takeIf { it.isNotBlank() && it != "<unknown>" } ?: "Unknown Artist",
                        album = cursor.getString(albumCol).orEmpty(),
                        durationMs = cursor.getLong(durationCol).coerceAtLeast(0L),
                        artworkUrl = artUri,
                        sourceType = SourceType.LOCAL,
                        localUri = contentUri.toString(),
                        liked = existing?.liked ?: false,
                        downloaded = true,
                        downloadProgress = 1f,
                        playCount = existing?.playCount ?: 0,
                        lastPlayedAt = existing?.lastPlayedAt
                    )
                }
            }

            if (scanned.isNotEmpty()) {
                songDao.upsertSongs(scanned.map { it.toEntity() })
                songDao.pruneMissingLocalSongs(scanned.map { it.id })
            } else {
                songDao.clearLocalSongs()
            }

            scanned
        }
    }
}
