package com.example.echomusic.ui.viewmodel

import android.app.Activity
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.echomusic.data.local.DataStoreManager
import com.example.echomusic.data.remote.YouTubeAccountService
import com.example.echomusic.data.remote.YouTubeAuthResult
import com.example.echomusic.data.repository.MusicRepository
import com.example.echomusic.domain.model.AudioQuality
import com.example.echomusic.domain.model.StreamEngine
import com.example.echomusic.domain.model.ThemePreset
import com.example.echomusic.service.EchoCacheManager
import com.example.echomusic.service.PlayerConnection
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val dataStoreManager: DataStoreManager,
    private val cacheManager: EchoCacheManager,
    private val playerConnection: PlayerConnection,
    private val youTubeAccountService: YouTubeAccountService,
    private val musicRepository: MusicRepository
) : ViewModel() {

    val audioQuality: StateFlow<AudioQuality> = dataStoreManager.audioQuality
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), AudioQuality.HIGH)

    val themePreset: StateFlow<ThemePreset> = dataStoreManager.themePreset
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), ThemePreset.IOS_BLUE)

    val dynamicArtworkAccent: StateFlow<Boolean> = dataStoreManager.dynamicArtworkAccent
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), true)

    val pureAmoledBlack: StateFlow<Boolean> = dataStoreManager.pureAmoledBlack
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), false)

    val gaplessPlayback: StateFlow<Boolean> = dataStoreManager.gaplessPlayback
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), true)

    val crossfadeSeconds: StateFlow<Int> = dataStoreManager.crossfadeSeconds
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), 0)

    val playbackSpeed: StateFlow<Float> = dataStoreManager.playbackSpeed
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), 1.0f)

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

    val maxCacheSizeMb: StateFlow<Int> = dataStoreManager.maxCacheSizeMb
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), 512)

    val streamEngine: StateFlow<StreamEngine> = dataStoreManager.streamEngine
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), StreamEngine.AUTO)

    val crossSourceFallback: StateFlow<Boolean> = dataStoreManager.crossSourceFallback
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), true)

    val preventKilling: StateFlow<Boolean> = dataStoreManager.preventKilling
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), true)

    val liquidGlass: StateFlow<Boolean> = dataStoreManager.liquidGlass
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), false)

    val scrollMotionBlur: StateFlow<Boolean> = dataStoreManager.scrollMotionBlur
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), true)

    val sleepTimerRemainingMs: StateFlow<Long?> = playerConnection.sleepTimerRemainingMs
    val audioSessionId: StateFlow<Int> = playerConnection.audioSessionId

    private val _cacheSizeBytes = MutableStateFlow(0L)
    val cacheSizeBytes: StateFlow<Long> = _cacheSizeBytes.asStateFlow()

    private val _isSyncingYouTube = MutableStateFlow(false)
    val isSyncingYouTube: StateFlow<Boolean> = _isSyncingYouTube.asStateFlow()

    private val _isImportingPlaylist = MutableStateFlow(false)
    val isImportingPlaylist: StateFlow<Boolean> = _isImportingPlaylist.asStateFlow()

    private val _ytSyncMessage = MutableStateFlow<String?>(null)
    val ytSyncMessage: StateFlow<String?> = _ytSyncMessage.asStateFlow()

    init {
        refreshCacheSize()
    }

    fun clearYtSyncMessage() {
        _ytSyncMessage.value = null
    }

    fun importPlaylistByUrl(urlOrId: String) {
        val trimmed = urlOrId.trim()
        if (trimmed.isEmpty() || _isImportingPlaylist.value) return
        viewModelScope.launch {
            _isImportingPlaylist.value = true
            musicRepository.importYouTubePlaylistByUrl(trimmed)
                .onSuccess { playlist ->
                    _ytSyncMessage.value = "Imported ${playlist.name} (${playlist.trackCount} tracks)"
                }
                .onFailure { err ->
                    _ytSyncMessage.value = err.localizedMessage ?: "Could not load playlist"
                }
            _isImportingPlaylist.value = false
        }
    }

    fun syncYouTubeMusic(
        activity: Activity,
        onNeedConsent: (android.app.PendingIntent) -> Unit
    ) {
        if (_isSyncingYouTube.value) return
        viewModelScope.launch {
            _isSyncingYouTube.value = true
            when (val res = youTubeAccountService.requestYouTubeAuthorization(activity)) {
                is YouTubeAuthResult.Authorized -> fetchAndSaveYouTubeLibrary(res.accessToken)
                is YouTubeAuthResult.NeedsConsent -> {
                    _isSyncingYouTube.value = false
                    onNeedConsent(res.pendingIntent)
                }
                is YouTubeAuthResult.Failed -> {
                    _isSyncingYouTube.value = false
                    _ytSyncMessage.value = res.message
                }
            }
        }
    }

    fun onYouTubeConsentResult(activity: Activity, resultCode: Int, data: Intent?) {
        if (resultCode != Activity.RESULT_OK) {
            _isSyncingYouTube.value = false
            _ytSyncMessage.value = "YouTube toestemming geannuleerd"
            return
        }
        viewModelScope.launch {
            _isSyncingYouTube.value = true
            youTubeAccountService.extractTokenFromIntent(activity, resultCode, data)
                .onSuccess { token -> fetchAndSaveYouTubeLibrary(token) }
                .onFailure { err ->
                    _isSyncingYouTube.value = false
                    _ytSyncMessage.value = err.localizedMessage ?: "YouTube toestemming niet verleend"
                }
        }
    }

    private suspend fun fetchAndSaveYouTubeLibrary(accessToken: String) {
        youTubeAccountService.fetchUserLibrary(accessToken)
            .onSuccess { library ->
                musicRepository.importSyncedYouTubeLibrary(library)
                _ytSyncMessage.value = "Synced ${library.playlists.size} playlists & ${library.likedTracks.size} liked tracks"
            }
            .onFailure { err ->
                _ytSyncMessage.value = err.localizedMessage ?: "YouTube sync mislukt"
            }
        _isSyncingYouTube.value = false
    }

    fun refreshCacheSize() {
        viewModelScope.launch(Dispatchers.IO) {
            _cacheSizeBytes.value = cacheManager.currentCacheSizeBytes()
        }
    }

    fun setAudioQuality(quality: AudioQuality) {
        viewModelScope.launch { dataStoreManager.setAudioQuality(quality) }
    }

    fun setThemePreset(preset: ThemePreset) {
        viewModelScope.launch {
            dataStoreManager.setThemePreset(preset)
            dataStoreManager.setDynamicArtworkAccent(false)
        }
    }

    fun setDynamicArtworkAccent(enabled: Boolean) {
        viewModelScope.launch { dataStoreManager.setDynamicArtworkAccent(enabled) }
    }

    fun setPureAmoledBlack(enabled: Boolean) {
        viewModelScope.launch { dataStoreManager.setPureAmoledBlack(enabled) }
    }

    fun setGaplessPlayback(enabled: Boolean) {
        viewModelScope.launch { dataStoreManager.setGaplessPlayback(enabled) }
    }

    fun setCrossfadeSeconds(seconds: Int) {
        viewModelScope.launch { dataStoreManager.setCrossfadeSeconds(seconds) }
    }

    fun setPlaybackSpeed(speed: Float) {
        viewModelScope.launch { dataStoreManager.setPlaybackSpeed(speed) }
    }

    fun setAmbientGlowIntensity(intensity: Float) {
        viewModelScope.launch { dataStoreManager.setAmbientGlowIntensity(intensity) }
    }

    fun setSlimLineAccents(enabled: Boolean) {
        viewModelScope.launch { dataStoreManager.setSlimLineAccents(enabled) }
    }

    fun setCompactRows(enabled: Boolean) {
        viewModelScope.launch { dataStoreManager.setCompactRows(enabled) }
    }

    fun setAutoPlayVideo(enabled: Boolean) {
        viewModelScope.launch { dataStoreManager.setAutoPlayVideo(enabled) }
    }

    fun setHapticsEnabled(enabled: Boolean) {
        viewModelScope.launch { dataStoreManager.setHapticsEnabled(enabled) }
    }

    fun setMaxCacheSizeMb(sizeMb: Int) {
        viewModelScope.launch { dataStoreManager.setMaxCacheSizeMb(sizeMb) }
    }

    fun setStreamEngine(engine: StreamEngine) {
        viewModelScope.launch { dataStoreManager.setStreamEngine(engine) }
    }

    fun setCrossSourceFallback(enabled: Boolean) {
        viewModelScope.launch { dataStoreManager.setCrossSourceFallback(enabled) }
    }

    fun setPreventKilling(enabled: Boolean) {
        viewModelScope.launch { dataStoreManager.setPreventKilling(enabled) }
    }

    fun setLiquidGlass(enabled: Boolean) {
        viewModelScope.launch { dataStoreManager.setLiquidGlass(enabled) }
    }

    fun setScrollMotionBlur(enabled: Boolean) {
        viewModelScope.launch { dataStoreManager.setScrollMotionBlur(enabled) }
    }

    fun clearCache() {
        viewModelScope.launch(Dispatchers.IO) {
            cacheManager.clearAllCache()
            _cacheSizeBytes.value = cacheManager.currentCacheSizeBytes()
        }
    }

    fun clearFypAndDiscovery(onCompleted: () -> Unit) {
        viewModelScope.launch {
            musicRepository.clearFypAndDiscovery()
            onCompleted()
        }
    }

    fun startSleepTimer(minutes: Int) {
        playerConnection.startSleepTimer(minutes)
    }

    fun cancelSleepTimer() {
        playerConnection.cancelSleepTimer()
    }
}
