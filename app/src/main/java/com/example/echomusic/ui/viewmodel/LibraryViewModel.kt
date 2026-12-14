package com.example.echomusic.ui.viewmodel

import android.app.Activity
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.echomusic.data.remote.YouTubeAccountService
import com.example.echomusic.data.remote.YouTubeAuthResult
import com.example.echomusic.data.repository.LocalMediaRepository
import com.example.echomusic.data.repository.MusicRepository
import com.example.echomusic.domain.model.Playlist
import com.example.echomusic.domain.model.Song
import com.example.echomusic.service.PlayerConnection
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val musicRepository: MusicRepository,
    private val localMediaRepository: LocalMediaRepository,
    private val youTubeAccountService: YouTubeAccountService,
    private val playerConnection: PlayerConnection
) : ViewModel() {

    val playlists: StateFlow<List<Playlist>> = musicRepository.observePlaylists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val likedSongs: StateFlow<List<Song>> = musicRepository.observeLikedSongs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val downloadedSongs: StateFlow<List<Song>> = musicRepository.observeDownloadedSongs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val localSongs: StateFlow<List<Song>> = localMediaRepository.observeLocalSongs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val allLibrarySongs: StateFlow<List<Song>> = musicRepository.observeLibrarySongs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val _hasAudioPermission = MutableStateFlow(localMediaRepository.hasAudioPermission())
    val hasAudioPermission: StateFlow<Boolean> = _hasAudioPermission.asStateFlow()

    private val _isScanningLocal = MutableStateFlow(false)
    val isScanningLocal: StateFlow<Boolean> = _isScanningLocal.asStateFlow()

    private val _isSyncingYouTube = MutableStateFlow(false)
    val isSyncingYouTube: StateFlow<Boolean> = _isSyncingYouTube.asStateFlow()

    private val _isImportingPlaylist = MutableStateFlow(false)
    val isImportingPlaylist: StateFlow<Boolean> = _isImportingPlaylist.asStateFlow()

    private val _downloadingPlaylistIds = MutableStateFlow<Set<String>>(emptySet())
    val downloadingPlaylistIds: StateFlow<Set<String>> = _downloadingPlaylistIds.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    init {
        if (_hasAudioPermission.value) {
            scanLocalAudio()
        }
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun onPermissionResult(granted: Boolean) {
        _hasAudioPermission.value = granted || localMediaRepository.hasAudioPermission()
        if (_hasAudioPermission.value) {
            scanLocalAudio()
        }
    }

    fun scanLocalAudio() {
        viewModelScope.launch {
            _hasAudioPermission.value = localMediaRepository.hasAudioPermission()
            if (!_hasAudioPermission.value) return@launch
            _isScanningLocal.value = true
            localMediaRepository.scanDeviceAudio()
            _isScanningLocal.value = false
        }
    }

    fun createPlaylist(name: String) {
        viewModelScope.launch {
            musicRepository.createPlaylist(name)
        }
    }

    fun movePlaylist(playlistId: String, moveUp: Boolean) {
        viewModelScope.launch {
            musicRepository.movePlaylist(playlistId, moveUp)
        }
    }

    fun movePlaylistToTop(playlistId: String) {
        viewModelScope.launch {
            val list = playlists.value
            val otherIds = list.filter { it.id != playlistId }.map { it.id }
            val reordered = listOf(playlistId) + otherIds
            musicRepository.reorderPlaylists(reordered)
        }
    }

    fun deletePlaylist(playlistId: String) {
        viewModelScope.launch {
            musicRepository.deletePlaylist(playlistId)
        }
    }

    fun downloadPlaylist(playlist: Playlist) {
        if (playlist.id in _downloadingPlaylistIds.value) return
        viewModelScope.launch {
            _downloadingPlaylistIds.value = _downloadingPlaylistIds.value + playlist.id
            try {
                var songs = musicRepository.observePlaylistSongs(playlist.id).first()
                if (songs.isEmpty() && !playlist.externalUrl.isNullOrBlank()) {
                    songs = musicRepository.getRemotePlaylistTracks(playlist.externalUrl).getOrNull().orEmpty()
                }
                if (songs.isEmpty()) {
                    _statusMessage.value = "No downloadable tracks in ${playlist.name}"
                } else {
                    playerConnection.downloadPlaylist(songs)
                    val count = songs.count { !it.downloaded }
                    _statusMessage.value = if (count > 0) {
                        "Downloading $count tracks from ${playlist.name}"
                    } else {
                        "All tracks in ${playlist.name} are already downloaded"
                    }
                }
            } finally {
                _downloadingPlaylistIds.value = _downloadingPlaylistIds.value - playlist.id
            }
        }
    }

    fun syncYouTubePlaylists(
        activity: Activity,
        onNeedConsent: (android.app.PendingIntent) -> Unit
    ) {
        if (_isSyncingYouTube.value) return
        viewModelScope.launch {
            _isSyncingYouTube.value = true
            when (val res = youTubeAccountService.requestYouTubeAuthorization(activity)) {
                is YouTubeAuthResult.Authorized -> {
                    fetchAndSaveYouTubePlaylists(res.accessToken)
                }
                is YouTubeAuthResult.NeedsConsent -> {
                    _isSyncingYouTube.value = false
                    onNeedConsent(res.pendingIntent)
                }
                is YouTubeAuthResult.Failed -> {
                    _isSyncingYouTube.value = false
                    _statusMessage.value = res.message
                }
            }
        }
    }

    fun onYouTubeConsentResult(activity: Activity, resultCode: Int, data: Intent?) {
        if (resultCode != Activity.RESULT_OK) {
            _isSyncingYouTube.value = false
            _statusMessage.value = "YouTube toestemming geannuleerd"
            return
        }
        viewModelScope.launch {
            _isSyncingYouTube.value = true
            val tokenRes = youTubeAccountService.extractTokenFromIntent(activity, resultCode, data)
            tokenRes.onSuccess { token ->
                fetchAndSaveYouTubePlaylists(token)
            }.onFailure { err ->
                _isSyncingYouTube.value = false
                _statusMessage.value = err.localizedMessage ?: "YouTube toestemming niet verleend"
            }
        }
    }

    private suspend fun fetchAndSaveYouTubePlaylists(accessToken: String) {
        youTubeAccountService.fetchUserLibrary(accessToken)
            .onSuccess { library ->
                musicRepository.importSyncedYouTubeLibrary(library)
                _statusMessage.value = if (library.playlists.isEmpty() && library.likedTracks.isEmpty()) {
                    "Geen playlists of likes gevonden op dit YouTube Music-account"
                } else {
                    "Synced ${library.playlists.size} playlists & ${library.likedTracks.size} liked tracks"
                }
            }
            .onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Unable to sync YouTube Music playlists"
            }
        _isSyncingYouTube.value = false
    }

    fun importPlaylistByUrl(urlOrId: String) {
        val trimmed = urlOrId.trim()
        if (trimmed.isEmpty() || _isImportingPlaylist.value) return
        viewModelScope.launch {
            _isImportingPlaylist.value = true
            musicRepository.importYouTubePlaylistByUrl(trimmed)
                .onSuccess { playlist ->
                    _statusMessage.value = "Imported ${playlist.name} (${playlist.trackCount} tracks)"
                }
                .onFailure { err ->
                    _statusMessage.value = err.localizedMessage ?: "Could not load playlist"
                }
            _isImportingPlaylist.value = false
        }
    }
}
