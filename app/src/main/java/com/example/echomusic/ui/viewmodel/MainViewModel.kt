package com.example.echomusic.ui.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil3.SingletonImageLoader
import com.example.echomusic.data.local.DataStoreManager
import com.example.echomusic.data.local.PlaylistDao
import com.example.echomusic.data.local.PlaylistSongCrossRef
import com.example.echomusic.data.repository.CloudSyncRepository
import com.example.echomusic.data.repository.MusicRepository
import com.example.echomusic.domain.model.Song
import com.example.echomusic.domain.model.ThemePreset
import com.example.echomusic.service.PlayerConnection
import com.example.echomusic.ui.theme.PaletteExtractor
import com.example.echomusic.ui.theme.SongThemePalette
import com.google.firebase.firestore.FirebaseFirestoreException
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MainViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val dataStoreManager: DataStoreManager,
    private val cloudSyncRepository: CloudSyncRepository,
    private val musicRepository: MusicRepository,
    private val playlistDao: PlaylistDao,
    val playerConnection: PlayerConnection
) : ViewModel() {

    val themePreset: StateFlow<ThemePreset> = dataStoreManager.themePreset
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), ThemePreset.IOS_BLUE)

    val dynamicArtworkAccentEnabled: StateFlow<Boolean> = dataStoreManager.dynamicArtworkAccent
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), true)

    val pureAmoledBlack: StateFlow<Boolean> = dataStoreManager.pureAmoledBlack
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), false)

    val ambientGlowIntensity: StateFlow<Float> = dataStoreManager.ambientGlowIntensity
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), 0.65f)

    val slimLineAccents: StateFlow<Boolean> = dataStoreManager.slimLineAccents
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), true)

    val compactRows: StateFlow<Boolean> = dataStoreManager.compactRows
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), false)

    val autoPlayVideo: StateFlow<Boolean> = dataStoreManager.autoPlayVideo
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), true)

    val hapticsEnabled: StateFlow<Boolean> = dataStoreManager.hapticsEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), true)

    val liquidGlass: StateFlow<Boolean> = dataStoreManager.liquidGlass
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), false)

    val scrollMotionBlur: StateFlow<Boolean> = dataStoreManager.scrollMotionBlur
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), true)

    private val _dynamicPalette = MutableStateFlow<SongThemePalette?>(null)
    val dynamicPalette: StateFlow<SongThemePalette?> = _dynamicPalette.asStateFlow()

    private val _syncError = MutableStateFlow<String?>(null)
    val syncError: StateFlow<String?> = _syncError.asStateFlow()

    private var syncJob: Job? = null
    private var activeUid: String? = null

    init {
        viewModelScope.launch {
            val imageLoader = SingletonImageLoader.get(appContext)
            playerConnection.currentSong
                .distinctUntilChangedBy { it?.id to it?.artworkUrl }
                .collectLatest { song: Song? ->
                    val artUrl = song?.artworkUrl
                    val cached = PaletteExtractor.getCachedPalette(appContext, artUrl)
                    if (cached != null) {
                        _dynamicPalette.value = cached
                    } else {
                        _dynamicPalette.value = PaletteExtractor.extractSongPalette(
                            context = appContext,
                            imageLoader = imageLoader,
                            artworkUrl = artUrl
                        )
                    }
                }
        }
    }

    fun startCloudSync(userId: String) {
        if (userId.isBlank() || (activeUid == userId && syncJob?.isActive == true)) return
        stopCloudSync()
        activeUid = userId

        syncJob = viewModelScope.launch {
            launch {
                cloudSyncRepository.observeLikedSongs(userId)
                    .catch { error -> handleSyncError("liked songs", error) }
                    .collectLatest { songs ->
                        musicRepository.applyCloudLikedSongs(songs)
                    }
            }
            launch {
                cloudSyncRepository.observePlaylists(userId)
                    .catch { error -> handleSyncError("playlists", error) }
                    .collectLatest { playlists ->
                        musicRepository.applyCloudPlaylists(playlists)
                        playlists.forEach { pl ->
                            launch {
                                cloudSyncRepository.observePlaylistTracks(userId, pl.id)
                                    .catch { error -> handleSyncError("playlist tracks", error) }
                                    .collectLatest { tracks ->
                                        tracks.forEach { track -> musicRepository.cacheSongMetadata(track) }
                                        playlistDao.replacePlaylistTracks(pl.id, tracks.map { it.id })
                                    }
                            }
                        }
                    }
            }
            launch {
                cloudSyncRepository.observeHistory(userId)
                    .catch { error -> handleSyncError("history", error) }
                    .collectLatest { history ->
                        musicRepository.applyCloudHistory(history)
                    }
            }
        }
    }

    fun stopCloudSync() {
        syncJob?.cancel()
        syncJob = null
        activeUid = null
    }

    fun clearSyncError() {
        _syncError.value = null
    }

    private fun handleSyncError(label: String, error: Throwable) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val root = firestoreError ?: error
        Log.w(TAG, "Cloud sync error for $label", root)
        _syncError.value = root.message ?: "Cloud sync paused"
    }

    override fun onCleared() {
        stopCloudSync()
        super.onCleared()
    }

    private companion object {
        const val TAG = "MainViewModel"
    }
}
