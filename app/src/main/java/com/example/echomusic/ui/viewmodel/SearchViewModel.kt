package com.example.echomusic.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.echomusic.data.repository.MusicRepository
import com.example.echomusic.domain.model.SearchFilter
import com.example.echomusic.domain.model.SearchResults
import com.example.echomusic.domain.model.Song
import com.example.echomusic.domain.model.UiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val musicRepository: MusicRepository
) : ViewModel() {

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _selectedFilter = MutableStateFlow(SearchFilter.ALL)
    val selectedFilter: StateFlow<SearchFilter> = _selectedFilter.asStateFlow()

    val searchHistory: StateFlow<List<String>> = musicRepository.observeSearchHistory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val quickResults: StateFlow<List<Song>> = combine(
        musicRepository.observeRecentHistory(6),
        musicRepository.observeLibrarySongs()
    ) { recent, library ->
        (recent + library).distinctBy { it.id }.filterNot { it.isVideo }.take(5)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val rawSearchState = combine(
        _query.debounce(280L).distinctUntilChanged { old, new ->
            old.trim().equals(new.trim(), ignoreCase = true)
        },
        _selectedFilter
    ) { q, filter -> q to filter }
        .flatMapLatest { (q, filter) ->
            flow {
                val trimmed = q.trim()
                if (trimmed.isEmpty()) {
                    emit(UiState.Success(SearchResults()))
                } else {
                    val cached = musicRepository.getCachedSearch(trimmed, filter)
                    if (cached != null) {
                        val enriched = musicRepository.enrichCachedSearch(trimmed, filter, cached.value)
                        emit(UiState.Success(enriched))
                        if (!cached.isStale) return@flow
                    } else {
                        emit(UiState.Loading)
                    }
                    musicRepository.search(trimmed, filter)
                        .onSuccess { results -> emit(UiState.Success(results)) }
                        .onFailure { error ->
                            if (cached == null) {
                                emit(UiState.Error(error.localizedMessage ?: "Search failed"))
                            }
                        }
                }
            }
        }

    val searchState: StateFlow<UiState<SearchResults>> = combine(
        rawSearchState,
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
                        songs = state.data.songs.applyStatuses(),
                        videos = state.data.videos.applyStatuses()
                    )
                )
            }
            else -> state
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Success(SearchResults()))

    fun onQueryChange(newQuery: String) {
        _query.value = newQuery
    }

    fun selectFilter(filter: SearchFilter) {
        _selectedFilter.value = filter
    }

    fun submitSearch(queryText: String = _query.value) {
        val trimmed = queryText.trim()
        if (trimmed.isNotEmpty()) {
            _query.value = trimmed
            viewModelScope.launch {
                musicRepository.saveSearchQuery(trimmed)
            }
        }
    }

    fun deleteHistoryItem(queryText: String) {
        viewModelScope.launch {
            musicRepository.removeSearchQuery(queryText)
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            musicRepository.clearSearchHistory()
        }
    }
}
