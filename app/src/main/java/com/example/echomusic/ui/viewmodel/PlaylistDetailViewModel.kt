package com.example.echomusic.ui.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.example.echomusic.data.repository.MusicRepository
import com.example.echomusic.domain.model.Playlist
import com.example.echomusic.domain.model.Song
import com.example.echomusic.domain.model.UiState
import com.example.echomusic.service.BatchDownloadSummary
import com.example.echomusic.service.PlayerConnection
import com.example.echomusic.service.TrackDownloadInfo
import com.example.echomusic.service.TrackDownloadStatus
import com.example.echomusic.ui.navigation.PlaylistDetailRoute
import com.example.echomusic.ui.navigation.RemoteCollectionRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class PlaylistDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val musicRepository: MusicRepository,
    private val playerConnection: PlayerConnection
) : ViewModel() {

    private val route = savedStateHandle.toRoute<PlaylistDetailRoute>()
    val playlistId: String = route.playlistId

    val playlist: StateFlow<Playlist?> = musicRepository.observePlaylist(playlistId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val batchDownloadSummary: StateFlow<BatchDownloadSummary?> = playerConnection.batchDownloadSummary
    val downloadTrackStates: StateFlow<Map<String, TrackDownloadInfo>> = playerConnection.downloadTrackStates

    val songs: StateFlow<List<Song>> = combine(
        musicRepository.observePlaylistSongs(playlistId),
        playerConnection.downloadTrackStates
    ) { list, dlStates ->
        list.map { song ->
            val dl = dlStates[song.id]
            if (dl != null) {
                when (dl.status) {
                    TrackDownloadStatus.COMPLETED -> song.copy(downloaded = true, downloadProgress = 1f)
                    TrackDownloadStatus.DOWNLOADING, TrackDownloadStatus.QUEUED, TrackDownloadStatus.PAUSED ->
                        song.copy(downloaded = false, downloadProgress = dl.progress.coerceAtLeast(0.02f))
                    TrackDownloadStatus.FAILED, TrackDownloadStatus.CANCELLED ->
                        song.copy(downloaded = false, downloadProgress = 0f)
                }
            } else song
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    fun downloadAll() {
        playerConnection.downloadPlaylist(songs.value)
    }

    fun pauseAllDownloads() {
        playerConnection.pauseAllDownloads()
    }

    fun resumeAllDownloads() {
        playerConnection.resumeAllDownloads()
    }

    fun cancelAllDownloads() {
        playerConnection.cancelAllDownloads()
    }

    fun renamePlaylist(newName: String) {
        viewModelScope.launch {
            musicRepository.renamePlaylist(playlistId, newName)
        }
    }

    fun updateArtwork(newArtworkUrl: String?) {
        viewModelScope.launch {
            musicRepository.updatePlaylistArtwork(playlistId, newArtworkUrl)
        }
    }

    fun removeSong(songId: String) {
        viewModelScope.launch {
            musicRepository.removeSongFromPlaylist(playlistId, songId)
        }
    }

    fun deletePlaylist(onDeleted: () -> Unit) {
        viewModelScope.launch {
            musicRepository.deletePlaylist(playlistId)
            onDeleted()
        }
    }
}

@HiltViewModel
class RemoteCollectionViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val musicRepository: MusicRepository,
    private val playerConnection: PlayerConnection
) : ViewModel() {

    private val route = savedStateHandle.toRoute<RemoteCollectionRoute>()
    val title: String = route.title
    private val url: String = route.url

    private val _rawTracksState = MutableStateFlow<UiState<List<Song>>>(UiState.Loading)

    val batchDownloadSummary: StateFlow<BatchDownloadSummary?> = playerConnection.batchDownloadSummary
    val downloadTrackStates: StateFlow<Map<String, TrackDownloadInfo>> = playerConnection.downloadTrackStates

    val tracksState: StateFlow<UiState<List<Song>>> = combine(
        _rawTracksState,
        musicRepository.observeSongStatusesMap(),
        playerConnection.downloadTrackStates
    ) { state, statusMap, dlStates ->
        when (state) {
            is UiState.Success -> UiState.Success(
                state.data.map { song ->
                    val status = statusMap[song.id]
                    val dl = dlStates[song.id]
                    val base = if (status == null) {
                        song.copy(liked = false, downloaded = false, downloadProgress = 0f)
                    } else {
                        song.copy(
                            liked = status.liked,
                            downloaded = status.downloaded,
                            downloadProgress = status.downloadProgress
                        )
                    }
                    if (dl != null) {
                        when (dl.status) {
                            TrackDownloadStatus.COMPLETED -> base.copy(downloaded = true, downloadProgress = 1f)
                            TrackDownloadStatus.DOWNLOADING, TrackDownloadStatus.QUEUED, TrackDownloadStatus.PAUSED ->
                                base.copy(downloaded = false, downloadProgress = dl.progress.coerceAtLeast(0.02f))
                            TrackDownloadStatus.FAILED, TrackDownloadStatus.CANCELLED ->
                                base.copy(downloaded = false, downloadProgress = 0f)
                        }
                    } else base
                }
            )
            else -> state
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _rawTracksState.value = UiState.Loading
            musicRepository.getRemotePlaylistTracks(url)
                .onSuccess { _rawTracksState.value = UiState.Success(it) }
                .onFailure {
                    _rawTracksState.value = UiState.Error(it.localizedMessage ?: "Unable to load collection")
                }
        }
    }

    fun downloadAll() {
        val current = (tracksState.value as? UiState.Success)?.data.orEmpty()
        playerConnection.downloadPlaylist(current)
    }

    fun pauseAllDownloads() {
        playerConnection.pauseAllDownloads()
    }

    fun resumeAllDownloads() {
        playerConnection.resumeAllDownloads()
    }

    fun cancelAllDownloads() {
        playerConnection.cancelAllDownloads()
    }

    fun saveAsLocalPlaylist(songs: List<Song>) {
        viewModelScope.launch {
            musicRepository.createPlaylist(title, songs)
        }
    }
}
