package com.example.echomusic.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.exoplayer.ExoPlayer
import com.example.echomusic.data.repository.MusicRepository
import com.example.echomusic.domain.model.Song
import com.example.echomusic.service.PlayerConnection
import com.example.echomusic.service.SharedPlayerHolder
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class DiscoverViewModel @Inject constructor(
    private val musicRepository: MusicRepository,
    val playerConnection: PlayerConnection,
    sharedPlayerHolder: SharedPlayerHolder
) : ViewModel() {

    val sharedExoPlayer: StateFlow<ExoPlayer?> = sharedPlayerHolder.exoPlayer
    val isPlaying: StateFlow<Boolean> = playerConnection.isPlaying
    val isBuffering: StateFlow<Boolean> = playerConnection.isBuffering
    val positionMs: StateFlow<Long> = playerConnection.positionMs
    val durationMs: StateFlow<Long> = playerConnection.durationMs
    val hasActiveVideo: StateFlow<Boolean> = playerConnection.hasActiveVideo
    val previewHighlightMs: StateFlow<Long> = playerConnection.previewHighlightMs

    private val _rawCards = MutableStateFlow<List<Song>>(emptyList())
    val cards: StateFlow<List<Song>> = combine(
        _rawCards,
        musicRepository.observeSongStatusesMap()
    ) { list, statuses ->
        list.map { song ->
            val row = statuses[song.id]
            if (row == null) song else song.copy(
                liked = row.liked,
                downloaded = row.downloaded,
                downloadProgress = row.downloadProgress
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _lastLikedSong = MutableStateFlow<Song?>(null)
    val lastLikedSong: StateFlow<Song?> = combine(
        _lastLikedSong,
        musicRepository.observeSongStatusesMap()
    ) { song, statuses ->
        song?.let { target ->
            val row = statuses[target.id]
            if (row == null) target else target.copy(
                liked = row.liked,
                downloaded = row.downloaded,
                downloadProgress = row.downloadProgress
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    private val _fypAdaptedNotice = MutableStateFlow<String?>(null)
    val fypAdaptedNotice: StateFlow<String?> = _fypAdaptedNotice.asStateFlow()

    private val _startAtBestPart = MutableStateFlow(true)
    val startAtBestPart: StateFlow<Boolean> = _startAtBestPart.asStateFlow()

    private val _showVideoWhenAvailable = MutableStateFlow(true)
    val showVideoWhenAvailable: StateFlow<Boolean> = _showVideoWhenAvailable.asStateFlow()

    private val seenIds = mutableSetOf<String>()
    private var activePreviewId: String? = null
    private var consecutiveLeftSwipes = 0

    fun ensureDeckLoadedAndPlaying() {
        val currentTop = _rawCards.value.firstOrNull()
        if (currentTop == null) {
            if (!_isLoading.value) {
                loadDeck(pivotFresh = false, autoPlayTop = true)
            }
        } else if (activePreviewId != currentTop.id ||
            playerConnection.currentSong.value?.id != currentTop.id
        ) {
            playCard(currentTop)
        }
    }

    fun reloadDeck(pivotFresh: Boolean = true) {
        activePreviewId = null
        loadDeck(pivotFresh = pivotFresh, autoPlayTop = true, replaceExisting = true)
    }

    private fun loadDeck(
        pivotFresh: Boolean,
        autoPlayTop: Boolean,
        replaceExisting: Boolean = false
    ) {
        if (_isLoading.value) return
        viewModelScope.launch {
            _isLoading.value = true
            _errorMessage.value = null
            musicRepository.getDiscoverDeck(
                limit = 18,
                sessionExcludeIds = seenIds.toSet(),
                pivotFresh = pivotFresh
            ).onSuccess { newTracks ->
                val filtered = newTracks.filterNot { it.id in seenIds }
                val updated = if (replaceExisting) filtered else (_rawCards.value + filtered).distinctBy { it.id }
                _rawCards.value = updated
                if (autoPlayTop) {
                    updated.firstOrNull()?.let { playCard(it) }
                }
                if (updated.isEmpty()) {
                    _errorMessage.value = "Kon geen nieuwe nummers vinden. Tik op vernieuwen."
                }
            }.onFailure { err ->
                if (_rawCards.value.isEmpty()) {
                    _errorMessage.value = err.localizedMessage ?: "Geen verbinding met streambron"
                }
            }
            _isLoading.value = false
        }
    }

    private fun playCard(song: Song) {
        activePreviewId = song.id
        playerConnection.playPreviewAtBestPart(song, startAtHighlight = _startAtBestPart.value)
        val upcoming = _rawCards.value.drop(1).take(3)
        if (upcoming.isNotEmpty()) {
            playerConnection.prefetchUpcomingSwipeCards(upcoming)
        }
    }

    fun swipeRight(song: Song) {
        seenIds += song.id
        consecutiveLeftSwipes = 0
        _lastLikedSong.value = song.copy(liked = true, disliked = false)
        advanceDeckAfterSwipe(song.id)

        viewModelScope.launch {
            musicRepository.recordSwipeFeedback(song, liked = true)
        }
    }

    fun swipeLeft(song: Song) {
        seenIds += song.id
        consecutiveLeftSwipes += 1
        advanceDeckAfterSwipe(song.id)

        viewModelScope.launch {
            val adaptation = musicRepository.recordSwipeFeedback(song, liked = false)
            if (adaptation.artistBlocked) {
                val filtered = _rawCards.value.filterNot {
                    musicRepository.normalizeArtistKey(it.artist) == adaptation.blockedArtistKey
                }
                _rawCards.value = filtered
                _fypAdaptedNotice.value = "Minder ${adaptation.artistName} — FYP aangepast"
                loadDeck(pivotFresh = true, autoPlayTop = filtered.isEmpty())
            } else if (consecutiveLeftSwipes >= 3) {
                consecutiveLeftSwipes = 0
                _fypAdaptedNotice.value = "FYP aangepast naar nieuwe stijlen"
                loadDeck(pivotFresh = true, autoPlayTop = _rawCards.value.isEmpty())
            }
        }
    }

    private fun advanceDeckAfterSwipe(swipedId: String) {
        val remaining = _rawCards.value.filterNot { it.id == swipedId }
        _rawCards.value = remaining
        val next = remaining.firstOrNull()
        if (next != null) {
            playCard(next)
        } else {
            activePreviewId = null
        }
        if (remaining.size <= 6 && !_isLoading.value) {
            loadDeck(pivotFresh = consecutiveLeftSwipes >= 2, autoPlayTop = next == null)
        }
    }

    fun togglePlayPause() {
        val top = _rawCards.value.firstOrNull() ?: return
        if (playerConnection.currentSong.value?.id != top.id) {
            playCard(top)
        } else {
            playerConnection.togglePlayPause()
        }
    }

    fun toggleHighlightStartMode() {
        val nextMode = !_startAtBestPart.value
        _startAtBestPart.value = nextMode
        val top = _rawCards.value.firstOrNull() ?: return
        if (nextMode) {
            val target = previewHighlightMs.value.takeIf { it > 0L }
                ?: if (durationMs.value > 45_000L) (durationMs.value * 0.34).toLong() else 0L
            playerConnection.seekTo(target)
        } else {
            playerConnection.seekTo(0L)
        }
    }

    fun toggleVideoOrCover() {
        _showVideoWhenAvailable.value = !_showVideoWhenAvailable.value
    }

    fun downloadSong(song: Song) {
        if (song.downloaded) {
            playerConnection.removeDownload(song)
        } else {
            playerConnection.downloadSong(song)
        }
    }

    fun dismissFypNotice() {
        _fypAdaptedNotice.value = null
    }

    fun dismissLikedBanner() {
        _lastLikedSong.value = null
    }
}
