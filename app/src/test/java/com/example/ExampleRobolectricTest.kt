package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.echomusic.data.local.AppDatabase
import com.example.echomusic.data.local.PlaylistEntity
import com.example.echomusic.data.local.SongEntity
import com.example.echomusic.service.EchoDataSourceFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExampleRobolectricTest {

    private lateinit var database: AppDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("SlimMusic", appName)
    }

    @Test
    fun `room song and playlist dao persist tracks in order`() = runTest {
        val songDao = database.songDao()
        val playlistDao = database.playlistDao()

        val firstSong = SongEntity(
            id = "track_1",
            title = "Midnight Echo",
            artist = "Echo Artist",
            album = "Nightfall",
            durationMs = 210_000L,
            artworkUrl = null,
            sourceType = "STREAM",
            localUri = null,
            liked = true
        )
        val secondSong = SongEntity(
            id = "track_2",
            title = "Emerald Glow",
            artist = "Synth Lab",
            album = "Pure Black",
            durationMs = 185_000L,
            artworkUrl = null,
            sourceType = "LOCAL",
            localUri = "content://media/external/audio/media/42"
        )

        songDao.upsertSongs(listOf(firstSong, secondSong))
        playlistDao.upsertPlaylist(
            PlaylistEntity(
                id = "pl_favorites",
                name = "Late Night Mix"
            )
        )
        playlistDao.replacePlaylistTracks("pl_favorites", listOf("track_1", "track_2"))

        val liked = songDao.observeLikedSongs().first()
        assertEquals(listOf("track_1"), liked.map { it.id })

        val playlists = playlistDao.observePlaylistsWithCount().first()
        assertEquals(1, playlists.size)
        assertEquals(2, playlists.first().trackCount)

        val tracks = playlistDao.observePlaylistSongs("pl_favorites").first()
        assertTrue(tracks.map { it.id } == listOf("track_1", "track_2"))
    }

    @Test
    fun `streamUri preserves track id and encodes title artist and video flag`() {
        val uri = EchoDataSourceFactory.streamUri(
            videoId = "yt_abc123",
            title = "Blinding Lights",
            artist = "The Weeknd",
            isVideo = true
        )
        assertEquals("echo", uri.scheme)
        assertEquals("stream", uri.host)
        assertEquals("yt_abc123", uri.pathSegments.firstOrNull())
        assertEquals("Blinding Lights", uri.getQueryParameter("title"))
        assertEquals("The Weeknd", uri.getQueryParameter("artist"))
        assertEquals("1", uri.getQueryParameter("video"))
    }
}
