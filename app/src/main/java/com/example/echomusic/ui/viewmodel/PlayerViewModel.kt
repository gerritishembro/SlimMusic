package com.example.echomusic.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.echomusic.data.local.SongDao
import com.example.echomusic.data.remote.LrcParser
import com.example.echomusic.data.repository.LyricsRepository
import com.example.echomusic.data.repository.MusicRepository
import com.example.echomusic.domain.model.LyricsResult
import com.example.echomusic.domain.model.Playlist
import com.example.echomusic.domain.model.Song
import com.example.echomusic.domain.model.UiState
import androidx.media3.exoplayer.ExoPlayer
import com.example.echomusic.service.AudioReactiveMetrics
import com.example.echomusic.service.PlayerConnection
import com.example.echomusic.service.SharedPlayerHolder
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class PlayerViewModel @Inject constructor(
    val playerConnection: PlayerConnection,
    private val sharedPlayerHolder: SharedPlayerHolder,
    private val musicRepository: MusicRepository,
    private val lyricsRepository: LyricsRepository,
    private val songDao: SongDao
) : ViewModel() {

    val sharedExoPlayer: StateFlow<ExoPlayer?> = sharedPlayerHolder.exoPlayer
    val audioMetrics: StateFlow<AudioReactiveMetrics> = sharedPlayerHolder.audioMetrics

    fun sampleSyncedAudioMetrics(): AudioReactiveMetrics {
        if (!isActuallyPlaying.value || isBuffering.value) return AudioReactiveMetrics()
        return sharedPlayerHolder.sampleSyncedMetrics()
    }

    val currentSong: StateFlow<Song?> = combine(
        playerConnection.currentSong.flatMapLatest { track ->
            if (track == null) flowOf(null)
            else songDao.observeSongById(track.id).map { entity ->
                if (entity == null) track
                else track.copy(
                    liked = entity.liked,
                    downloaded = entity.downloaded,
                    downloadProgress = entity.downloadProgress,
                    isVideo = track.isVideo || entity.isVideo
                )
            }
        },
        musicRepository.optimisticLikes
    ) { song, optimisticLikes ->
        song?.let { target ->
            val override = optimisticLikes[target.id]
            if (override != null) target.copy(liked = override) else target
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val isPlaying: StateFlow<Boolean> = playerConnection.isPlaying
    val isActuallyPlaying: StateFlow<Boolean> = playerConnection.isActuallyPlaying
    val isBuffering: StateFlow<Boolean> = playerConnection.isBuffering
    val positionMs: StateFlow<Long> = playerConnection.positionMs
    val durationMs: StateFlow<Long> = playerConnection.durationMs
    val queue: StateFlow<List<Song>> = playerConnection.queue
    val currentIndex: StateFlow<Int> = playerConnection.currentIndex
    val shuffleEnabled: StateFlow<Boolean> = playerConnection.shuffleEnabled
    val repeatMode: StateFlow<Int> = playerConnection.repeatMode
    val playbackError: StateFlow<String?> = playerConnection.playbackError
    val audioSessionId: StateFlow<Int> = playerConnection.audioSessionId
    val sleepTimerRemainingMs: StateFlow<Long?> = playerConnection.sleepTimerRemainingMs
    val hasActiveVideo: StateFlow<Boolean> = playerConnection.hasActiveVideo
    val previewHighlightMs: StateFlow<Long> = playerConnection.previewHighlightMs

    val playlists: StateFlow<List<Playlist>> = musicRepository.observePlaylists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val _lyricsState = MutableStateFlow<UiState<LyricsResult>>(UiState.Loading)
    val lyricsState: StateFlow<UiState<LyricsResult>> = _lyricsState.asStateFlow()

    val activeLyricIndex: StateFlow<Int> = combine(
        _lyricsState,
        playerConnection.positionMs
    ) { state, pos ->
        val lines = (state as? UiState.Success)?.data?.syncedLines.orEmpty()
        LrcParser.activeLineIndex(lines, pos)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), -1)

    init {
        viewModelScope.launch {
            playerConnection.currentSong
                .distinctUntilChangedBy { it?.id }
                .collect { song ->
                    if (song == null) {
                        _lyricsState.value = UiState.Success(LyricsResult(trackId = ""))
                    } else {
                        loadLyrics(song)
                    }
                }
        }
    }

    fun loadLyrics(song: Song) {
        viewModelScope.launch {
            _lyricsState.value = UiState.Loading
            runCatching {
                lyricsRepository.fetchLyrics(song)
            }.onSuccess { result ->
                _lyricsState.value = UiState.Success(result)
            }.onFailure { error ->
                _lyricsState.value = UiState.Error(error.localizedMessage ?: "Failed to load lyrics")
            }
        }
    }

    fun toggleLike(song: Song) {
        musicRepository.toggleLikeOptimistic(song)
    }

    fun toggleDownload(song: Song) {
        if (song.downloaded) {
            playerConnection.removeDownload(song)
        } else {
            playerConnection.downloadSong(song)
        }
    }

    fun addSongToPlaylist(playlistId: String, song: Song) {
        viewModelScope.launch {
            musicRepository.addSongToPlaylist(playlistId, song)
        }
    }

    fun createPlaylistWithSongs(name: String, songs: List<Song>) {
        viewModelScope.launch {
            musicRepository.createPlaylist(name, songs)
        }
    }
}
