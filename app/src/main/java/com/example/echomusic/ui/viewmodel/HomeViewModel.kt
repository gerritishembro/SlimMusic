package com.example.echomusic.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.echomusic.data.repository.MusicRepository
import com.example.echomusic.domain.model.HomeFeed
import com.example.echomusic.domain.model.Song
import com.example.echomusic.domain.model.UiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(FlowPreview::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val musicRepository: MusicRepository
) : ViewModel() {

    val moods: List<String> = listOf("All", "Focus", "Chill", "Workout", "Late Night", "Electronic", "Acoustic")

    private val _selectedMood = MutableStateFlow("All")
    val selectedMood: StateFlow<String> = _selectedMood.asStateFlow()

    private val _rawFeedState = MutableStateFlow<UiState<HomeFeed>>(UiState.Loading)

    private val _surpriseLoading = MutableStateFlow(false)
    val surpriseLoading: StateFlow<Boolean> = _surpriseLoading.asStateFlow()

    private val _surpriseMessage = MutableStateFlow<String?>(null)
    val surpriseMessage: StateFlow<String?> = _surpriseMessage.asStateFlow()

    val recentHistory: StateFlow<List<Song>> = musicRepository.observeRecentHistory(15)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val likedSongs: StateFlow<List<Song>> = musicRepository.observeLikedSongs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val feedState: StateFlow<UiState<HomeFeed>> = combine(
        _rawFeedState,
        musicRepository.observeSongStatusesMap()
    ) { state, statusMap ->
        when (state) {
            is UiState.Success -> {
                fun List<Song>.applyStatuses() = map { song ->
                    val status = statusMap[song.id]
                    if (status == null) {
                        song.copy(liked = false, downloaded = false, downloadProgress = 0f)
                    } else {
                        song.copy(
                            liked = status.liked,
                            downloaded = status.downloaded,
                            downloadProgress = status.downloadProgress
                        )
                    }
                }
                UiState.Success(
                    state.data.copy(
                        tasteReason = "",
                        forYouSongs = state.data.forYouSongs.filterNot { it.isVideo }.applyStatuses(),
                        quickPicks = emptyList()
                    )
                )
            }
            else -> state
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    init {
        loadMoodWithSwr(mood = null)
        viewModelScope.launch {
            combine(
                musicRepository.observeAuthSignedIn(),
                musicRepository.observeTasteSeedCount()
            ) { signedIn, seedCount -> signedIn to (seedCount > 0) to seedCount }
                .distinctUntilChanged()
                .drop(1)
                .debounce(450L)
                .collect {
                    refreshFeed(showLoader = false)
                }
        }
    }

    fun clearSurpriseMessage() {
        _surpriseMessage.value = null
    }

    fun selectMood(mood: String) {
        if (_selectedMood.value == mood) return
        _selectedMood.value = mood
        val normalizedMood = mood.takeIf { it != "All" }
        loadMoodWithSwr(normalizedMood)
    }

    private fun loadMoodWithSwr(mood: String?) {
        viewModelScope.launch {
            // Disk JSON decode runs off the main thread so app start stays smooth.
            val cached = withContext(Dispatchers.IO) { musicRepository.getCachedHomeFeed(mood) }
            if (cached != null) {
                _rawFeedState.value = UiState.Success(cached.value)
                refreshFeed(showLoader = false)
            } else {
                refreshFeed(showLoader = true)
            }
        }
    }

    fun refreshFeed(showLoader: Boolean = true) {
        viewModelScope.launch {
            val mood = _selectedMood.value.takeIf { it != "All" }
            if (showLoader && _rawFeedState.value !is UiState.Success) {
                val cached = withContext(Dispatchers.IO) { musicRepository.getCachedHomeFeed(mood) }
                if (cached != null) {
                    _rawFeedState.value = UiState.Success(cached.value)
                } else {
                    _rawFeedState.value = UiState.Loading
                }
            } else if (showLoader && _rawFeedState.value !is UiState.Success) {
                _rawFeedState.value = UiState.Loading
            }
            musicRepository.getHomeFeed(mood)
                .onSuccess { feed -> _rawFeedState.value = UiState.Success(feed) }
                .onFailure { error ->
                    if (_rawFeedState.value !is UiState.Success) {
                        _rawFeedState.value = UiState.Error(
                            error.localizedMessage ?: "Offline or unable to reach streaming source"
                        )
                    }
                }
        }
    }

    fun playSurpriseMix(onReady: (Song, List<Song>) -> Unit) {
        if (_surpriseLoading.value) return
        viewModelScope.launch {
            _surpriseLoading.value = true
            musicRepository.getSmartRandomDiscovery(limit = 20)
                .onSuccess { tracks ->
                    val first = tracks.firstOrNull()
                    if (first != null) {
                        onReady(first, tracks)
                    } else {
                        _surpriseMessage.value = "Geen nieuwe unheard nummers gevonden, probeer opnieuw"
                    }
                }
                .onFailure { err ->
                    _surpriseMessage.value = err.localizedMessage ?: "Kon geen random mix laden"
                }
            _surpriseLoading.value = false
        }
    }

    fun playRandomRecommended(onReady: (Song) -> Unit) {
        if (_surpriseLoading.value) return
        viewModelScope.launch {
            _surpriseLoading.value = true
            val pick = runCatching { musicRepository.pickRandomRecommendedSong() }.getOrNull()
            if (pick != null) {
                _surpriseMessage.value = "Slim pick: ${pick.title} — ${pick.artist}"
                onReady(pick)
            } else {
                _surpriseMessage.value = "Geen aanbevolen nummer gevonden, probeer opnieuw"
            }
            _surpriseLoading.value = false
        }
    }
}
