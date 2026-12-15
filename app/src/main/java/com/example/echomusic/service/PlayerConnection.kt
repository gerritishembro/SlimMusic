package com.example.echomusic.service

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.size.Precision
import com.example.echomusic.data.local.DataStoreManager
import com.example.echomusic.data.repository.MusicRepository
import com.example.echomusic.domain.model.Song
import com.example.echomusic.domain.model.SourceType
import com.example.echomusic.domain.model.StreamResolution
import com.example.echomusic.domain.model.upgradeArtworkUrl
import com.example.echomusic.ui.theme.PaletteExtractor
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@OptIn(UnstableApi::class)
@Singleton
class PlayerConnection @Inject constructor(
    @ApplicationContext private val context: Context,
    private val musicRepository: MusicRepository,
    private val dataStoreManager: DataStoreManager,
    private val dataSourceFactory: EchoDataSourceFactory,
    private val sharedPlayerHolder: SharedPlayerHolder,
    private val fastDownloadManager: FastDownloadManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var positionTickerJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var preloadJob: Job? = null
    private var swipePreloadJob: Job? = null
    private var playRequestJob: Job? = null
    private var errorRecoveryJob: Job? = null
    private var similarQueueJob: Job? = null
    private var lastRecordedSongId: String? = null
    private val retryAttemptsByMediaId = ConcurrentHashMap<String, Int>()
    private val preloadedHlsUrls = ConcurrentHashMap<String, String>()

    private val _currentSong = MutableStateFlow<Song?>(null)
    val currentSong: StateFlow<Song?> = _currentSong.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _isActuallyPlaying = MutableStateFlow(false)
    val isActuallyPlaying: StateFlow<Boolean> = _isActuallyPlaying.asStateFlow()

    private val _isBuffering = MutableStateFlow(false)
    val isBuffering: StateFlow<Boolean> = _isBuffering.asStateFlow()

    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    private val _durationMs = MutableStateFlow(0L)
    val durationMs: StateFlow<Long> = _durationMs.asStateFlow()

    private val _queue = MutableStateFlow<List<Song>>(emptyList())
    val queue: StateFlow<List<Song>> = _queue.asStateFlow()

    private val _currentIndex = MutableStateFlow(-1)
    val currentIndex: StateFlow<Int> = _currentIndex.asStateFlow()

    private val _shuffleEnabled = MutableStateFlow(false)
    val shuffleEnabled: StateFlow<Boolean> = _shuffleEnabled.asStateFlow()

    private val _repeatMode = MutableStateFlow(Player.REPEAT_MODE_OFF)
    val repeatMode: StateFlow<Int> = _repeatMode.asStateFlow()

    private val _playbackError = MutableStateFlow<String?>(null)
    val playbackError: StateFlow<String?> = _playbackError.asStateFlow()

    private val _audioSessionId = MutableStateFlow(0)
    val audioSessionId: StateFlow<Int> = _audioSessionId.asStateFlow()

    private val _sleepTimerRemainingMs = MutableStateFlow<Long?>(null)
    val sleepTimerRemainingMs: StateFlow<Long?> = _sleepTimerRemainingMs.asStateFlow()

    private val _hasActiveVideo = MutableStateFlow(false)
    val hasActiveVideo: StateFlow<Boolean> = _hasActiveVideo.asStateFlow()

    private val _previewHighlightMs = MutableStateFlow(0L)
    val previewHighlightMs: StateFlow<Long> = _previewHighlightMs.asStateFlow()

    private var pendingHighlightSeekSongId: String? = null
    private var pendingHighlightMs: Long = 0L

    private val pendingActions = mutableListOf<(MediaController) -> Unit>()

    val downloadTrackStates: StateFlow<Map<String, TrackDownloadInfo>> = fastDownloadManager.trackStates
    val batchDownloadSummary: StateFlow<BatchDownloadSummary?> = fastDownloadManager.batchSummary

    init {
        connect()
        observeUnsupportedAudioSignals()
        observeServicePlaybackErrors()
    }

    private fun observeServicePlaybackErrors() {
        scope.launch {
            sharedPlayerHolder.playbackError.collect { msg ->
                if (!msg.isNullOrBlank()) {
                    _isBuffering.value = false
                    _playbackError.value = msg
                }
            }
        }
    }

    private fun observeUnsupportedAudioSignals() {
        scope.launch {
            sharedPlayerHolder.unsupportedAudioSignal
                .filterNotNull()
                .collect { signal ->
                    val player = controller ?: return@collect
                    val idx = (0 until player.mediaItemCount).firstOrNull {
                        player.getMediaItemAt(it).mediaId == signal.mediaId
                    } ?: return@collect
                    val isCurrent = idx == player.currentMediaItemIndex
                    if (!isCurrent) return@collect
                    val attempt = retryAttemptsByMediaId[signal.mediaId] ?: 0
                    if (attempt >= 3) return@collect
                    retryAttemptsByMediaId[signal.mediaId] = attempt + 1
                    val song = _currentSong.value?.takeIf { it.id == signal.mediaId }
                        ?: player.getMediaItemAt(idx).toSong()
                    val pos = player.currentPosition.coerceAtLeast(0L)
                    val nextFallback = dataSourceFactory.advanceFallbackOrInvalidate(song.id, song.isVideo)
                    if (nextFallback != null && song.sourceType == SourceType.STREAM && !song.downloaded) {
                        player.replaceMediaItem(idx, song.toMediaItem())
                        if (pos > 1500L) player.seekTo(idx, pos)
                        player.prepare()
                        player.play()
                    } else {
                        recoverStreamAsync(player, song, pos)
                    }
                }
        }
    }

    private fun connect() {
        val sessionToken = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, sessionToken).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                runCatching { future.get() }.onSuccess { mediaController ->
                    controller = mediaController
                    attachPlayerListener(mediaController)
                    syncAllState(mediaController)
                    pendingActions.forEach { action -> action(mediaController) }
                    pendingActions.clear()
                }
            },
            ContextCompat.getMainExecutor(context)
        )
    }

    private fun attachPlayerListener(player: MediaController) {
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _isPlaying.value = isPlaying
                _isActuallyPlaying.value = isPlaying && player.playbackState == Player.STATE_READY
                updateTicker(isPlaying)
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                _hasActiveVideo.value = videoSize.width > 0 && videoSize.height > 0
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                _isBuffering.value = playbackState == Player.STATE_BUFFERING
                _isActuallyPlaying.value = playbackState == Player.STATE_READY && player.isPlaying
                if (playbackState == Player.STATE_READY) {
                    _playbackError.value = null
                    val currentId = player.currentMediaItem?.mediaId
                    if (currentId != null && currentId == pendingHighlightSeekSongId) {
                        pendingHighlightSeekSongId = null
                        val dur = player.duration
                        val target = when {
                            pendingHighlightMs > 0L && (dur <= 0L || pendingHighlightMs < dur - 12_000L) -> pendingHighlightMs
                            dur > 45_000L -> (dur * 0.34).toLong().coerceIn(18_000L, 85_000L)
                            else -> 0L
                        }
                        if (target > 0L) {
                            _previewHighlightMs.value = target
                            _positionMs.value = target
                            player.seekTo(target)
                        }
                    }
                }
                syncDurationAndPosition(player)
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                errorRecoveryJob?.cancel()
                mediaItem?.mediaId?.let { retryAttemptsByMediaId.remove(it) }
                _playbackError.value = null
                _hasActiveVideo.value = false
                syncQueueAndCurrent(player)
                scheduleNextTrackPreload(player)
                val song = mediaItem?.toSong()
                if (song != null && song.id != lastRecordedSongId) {
                    lastRecordedSongId = song.id
                    scope.launch {
                        musicRepository.recordPlay(song)
                    }
                }
            }

            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
                syncQueueAndCurrent(player)
            }

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                _shuffleEnabled.value = shuffleModeEnabled
                scheduleNextTrackPreload(player)
            }

            override fun onRepeatModeChanged(repeatMode: Int) {
                _repeatMode.value = repeatMode
                scheduleNextTrackPreload(player)
            }

            override fun onPlayerError(error: PlaybackException) {
                // PlaybackService handles fallback advancement & stream re-resolution authoritatively
                // so lockscreen/background skips recover cleanly without Activity-Service duplicate races.
                val isServiceRedirect = generateSequence(error.cause) { it.cause }
                    .any {
                        it is EchoDataSourceFactory.HlsStreamRedirectException ||
                            it is EchoDataSourceFactory.CompanionAudioRedirectException
                    }
                if (isServiceRedirect) return
                _isActuallyPlaying.value = false
                _isBuffering.value = false
            }
        })
    }

    private fun recoverStreamAsync(
        player: MediaController,
        song: Song,
        resumePositionMs: Long,
        originError: PlaybackException? = null
    ) {
        errorRecoveryJob?.cancel()
        errorRecoveryJob = scope.launch {
            val reResolved = withContext(Dispatchers.IO) {
                musicRepository.resolveStream(
                    videoId = song.id,
                    titleHint = song.title,
                    artistHint = song.artist,
                    preferVideo = song.isVideo,
                    fallbackToAudioIfNoVideo = true,
                    excludeUrls = dataSourceFactory.getFailedUrls(song.id)
                )
            }
            reResolved.onSuccess { res ->
                val idx = (0 until player.mediaItemCount).firstOrNull {
                    player.getMediaItemAt(it).mediaId == song.id
                } ?: -1
                if (idx >= 0) {
                    dataSourceFactory.putCachedResolution(song.id, res, song.isVideo)
                    when {
                        res.isHls -> {
                            preloadedHlsUrls[song.id] = res.streamUrl
                            player.replaceMediaItem(
                                idx,
                                song.toMediaItem(
                                    overrideUrl = res.streamUrl,
                                    overrideMimeType = MimeTypes.APPLICATION_M3U8
                                )
                            )
                        }
                        res.companionAudioUrl != null -> {
                            player.replaceMediaItem(
                                idx,
                                song.toMediaItem(
                                    overrideUrl = res.streamUrl,
                                    companionAudioUrl = res.companionAudioUrl
                                )
                            )
                        }
                        else -> {
                            player.replaceMediaItem(idx, song.toMediaItem())
                        }
                    }
                    if (resumePositionMs > 1500L) {
                        player.seekTo(idx, resumePositionMs)
                    }
                    player.prepare()
                    player.play()
                    return@launch
                }
            }
            _isPlaying.value = false
            _isBuffering.value = false
            withController { mc -> runCatching { mc.pause() } }
            _playbackError.value = originError?.let { formatFriendlyError(it) }
                ?: "Could not play this track. Tap Play to retry or skip it."
        }
    }

    private fun formatFriendlyError(error: PlaybackException): String {
        val msg = error.localizedMessage.orEmpty()
        return if (msg.contains("Source error", ignoreCase = true) || msg.contains("Response code", ignoreCase = true)) {
            "Stream connection dropped or expired — tap Skip or retry."
        } else {
            msg.ifBlank { "Unable to play this track" }
        }
    }

    private fun syncAllState(player: MediaController) {
        _isPlaying.value = player.isPlaying
        _isBuffering.value = player.playbackState == Player.STATE_BUFFERING
        _isActuallyPlaying.value = player.playbackState == Player.STATE_READY && player.isPlaying
        _shuffleEnabled.value = player.shuffleModeEnabled
        _repeatMode.value = player.repeatMode
        _audioSessionId.value = player.sessionExtras.getInt(PlaybackService.EXTRA_AUDIO_SESSION_ID, 0)
        syncQueueAndCurrent(player)
        syncDurationAndPosition(player)
        updateTicker(player.isPlaying)
    }

    private fun syncQueueAndCurrent(player: MediaController) {
        val items = (0 until player.mediaItemCount).map { idx ->
            player.getMediaItemAt(idx).toSong()
        }
        _queue.value = items
        val idx = player.currentMediaItemIndex
        _currentIndex.value = idx
        _currentSong.value = items.getOrNull(idx)
        _audioSessionId.value = player.sessionExtras.getInt(PlaybackService.EXTRA_AUDIO_SESSION_ID, _audioSessionId.value)
        syncDurationAndPosition(player)
    }

    private fun syncDurationAndPosition(player: MediaController) {
        val rawDuration = player.duration
        val fallbackDuration = _currentSong.value?.durationMs ?: 0L
        val nextDuration = if (rawDuration > 0L) rawDuration else fallbackDuration
        if (_durationMs.value != nextDuration) {
            _durationMs.value = nextDuration
        }
        val nextPos = player.currentPosition.coerceAtLeast(0L)
        if (_positionMs.value != nextPos) {
            _positionMs.value = nextPos
        }
    }

    private fun updateTicker(playing: Boolean) {
        positionTickerJob?.cancel()
        if (!playing) return
        positionTickerJob = scope.launch {
            while (isActive) {
                controller?.let { syncDurationAndPosition(it) }
                delay(250L)
            }
        }
    }

    private inline fun withController(crossinline block: (MediaController) -> Unit) {
        val current = controller
        if (current != null) {
            block(current)
        } else {
            pendingActions.add { mc -> block(mc) }
        }
    }

    fun playSong(song: Song, queue: List<Song> = listOf(song)) {
        val normalizedQueue = if (queue.any { it.id == song.id }) queue else listOf(song) + queue
        val startIndex = normalizedQueue.indexOfFirst { it.id == song.id }.coerceAtLeast(0)
        playQueue(normalizedQueue, startIndex)
    }

    /**
     * Plays a single clicked track immediately while automatically building a matching queue
     * of similar songs in the background so upcoming tracks match the user's pick.
     */
    fun playSingleSongWithSimilar(song: Song) {
        similarQueueJob?.cancel()
        playQueue(listOf(song), 0)
        similarQueueJob = scope.launch {
            val similar = withContext(Dispatchers.IO) {
                musicRepository.getSimilarSongsForSinglePlay(song, limit = 18)
            }
            if (similar.isEmpty()) return@launch
            if (_currentSong.value?.id != song.id) return@launch
            withController { mc ->
                val currentItem = mc.currentMediaItem
                if (currentItem?.mediaId == song.id) {
                    val existingIds = (0 until mc.mediaItemCount).map { mc.getMediaItemAt(it).mediaId }.toSet()
                    val fresh = similar.filterNot { it.id in existingIds }
                    if (fresh.isNotEmpty()) {
                        mc.addMediaItems(fresh.map { buildResolvedMediaItem(it) })
                        scheduleNextTrackPreload(mc)
                    }
                }
            }
        }
    }

    fun playRandomRecommended(onPicked: (Song) -> Unit = {}) {
        scope.launch {
            val excludeId = _currentSong.value?.id
            val pick = withContext(Dispatchers.IO) {
                musicRepository.pickRandomRecommendedSong(excludeId = excludeId)
            } ?: return@launch
            onPicked(pick)
            playSingleSongWithSimilar(pick)
        }
    }

    suspend fun pickRecommendedSongForBen(): Song? = withContext(Dispatchers.IO) {
        val excludeId = _currentSong.value?.id
        musicRepository.pickRandomRecommendedSong(excludeId = excludeId)
    }

    suspend fun pickAndPreloadRecommendedSongForBen(): Song? = withContext(Dispatchers.IO) {
        val excludeId = _currentSong.value?.id
        val pick = musicRepository.pickRandomRecommendedSong(excludeId = excludeId) ?: return@withContext null
        preloadSongForBen(pick)
        pick
    }

    suspend fun preloadSongForBen(song: Song) = withContext(Dispatchers.IO) {
        runCatching { musicRepository.cacheSongMetadata(song) }
        runCatching { prefetchArtworkAndPalette(song) }
        if (song.sourceType == SourceType.STREAM && !song.downloaded) {
            if (!preloadedHlsUrls.containsKey(song.id) && dataSourceFactory.getCachedEntry(song.id, song.isVideo) == null) {
                val resolved = musicRepository.resolveStream(
                    videoId = song.id,
                    titleHint = song.title,
                    artistHint = song.artist,
                    preferVideo = song.isVideo,
                    fallbackToAudioIfNoVideo = true,
                    excludeUrls = dataSourceFactory.getFailedUrls(song.id)
                ).getOrNull()
                if (resolved != null) {
                    if (resolved.isHls) {
                        preloadedHlsUrls[song.id] = resolved.streamUrl
                    } else {
                        dataSourceFactory.putCachedResolution(song.id, resolved, song.isVideo)
                        if (resolved.companionAudioUrl == null) {
                            dataSourceFactory.preloadProgressiveHead(song.id, resolved.streamUrl, song.isVideo)
                        }
                    }
                }
            }
        }
    }

    fun playQueue(songs: List<Song>, startIndex: Int = 0) {
        if (songs.isEmpty()) return
        val safeStart = startIndex.coerceIn(0, songs.lastIndex)
        val targetSong = songs[safeStart]

        playRequestJob?.cancel()
        errorRecoveryJob?.cancel()
        if (fastDownloadManager.trackStates.value[targetSong.id]?.status == TrackDownloadStatus.QUEUED) {
            fastDownloadManager.prioritizeTrack(targetSong)
        }
        if (songs.size > 1) {
            similarQueueJob?.cancel()
        }
        pendingHighlightSeekSongId = null
        pendingHighlightMs = 0L
        retryAttemptsByMediaId.remove(targetSong.id)
        _hasActiveVideo.value = false
        _previewHighlightMs.value = 0L
        _playbackError.value = null
        _isActuallyPlaying.value = false
        _isPlaying.value = true
        _positionMs.value = 0L
        _durationMs.value = targetSong.durationMs
        withController { mc ->
            mc.pause()
            mc.stop()
        }
        _currentSong.value = targetSong
        _queue.value = songs
        _currentIndex.value = safeStart
        _isBuffering.value = true

        playRequestJob = scope.launch {
            launch(Dispatchers.IO) {
                songs.take(25).forEach { musicRepository.cacheSongMetadata(it) }
                prefetchArtworkAndPalette(targetSong)
            }

            var startingResolution: StreamResolution? = null
            val alreadyCachedHls = preloadedHlsUrls[targetSong.id]
            val alreadyCachedEntry = dataSourceFactory.getCachedEntry(targetSong.id, targetSong.isVideo)

            if (targetSong.sourceType == SourceType.STREAM &&
                !targetSong.downloaded &&
                alreadyCachedHls == null &&
                alreadyCachedEntry == null
            ) {
                val resolved = withContext(Dispatchers.IO) {
                    musicRepository.resolveStream(
                        videoId = targetSong.id,
                        titleHint = targetSong.title,
                        artistHint = targetSong.artist,
                        preferVideo = targetSong.isVideo,
                        fallbackToAudioIfNoVideo = true,
                        excludeUrls = dataSourceFactory.getFailedUrls(targetSong.id)
                    )
                }
                resolved.onSuccess { res ->
                    startingResolution = res
                    if (res.isHls) {
                        preloadedHlsUrls[targetSong.id] = res.streamUrl
                    } else {
                        dataSourceFactory.putCachedResolution(targetSong.id, res, targetSong.isVideo)
                    }
                }.onFailure { err ->
                    _isPlaying.value = false
                    _isBuffering.value = false
                    // Drop any previous queue so pressing Play cannot resume an unrelated old track.
                    _queue.value = listOf(targetSong)
                    _currentIndex.value = 0
                    withController { mc ->
                        mc.stop()
                        mc.clearMediaItems()
                    }
                    val rawMsg = err.localizedMessage.orEmpty()
                    _playbackError.value = if (rawMsg.contains("No playable", ignoreCase = true)) {
                        "Could not play \"${targetSong.title}\". No stream was found for this track."
                    } else {
                        rawMsg.ifBlank { "Unable to resolve stream" }
                    }
                    return@launch
                }
            }

            val mediaItems = songs.mapIndexed { idx, song ->
                if (idx == safeStart && startingResolution != null) {
                    val res = startingResolution!!
                    when {
                        res.isHls -> song.toMediaItem(
                            overrideUrl = res.streamUrl,
                            overrideMimeType = MimeTypes.APPLICATION_M3U8
                        )
                        res.companionAudioUrl != null -> song.toMediaItem(
                            overrideUrl = res.streamUrl,
                            companionAudioUrl = res.companionAudioUrl
                        )
                        else -> song.toMediaItem()
                    }
                } else {
                    buildResolvedMediaItem(song)
                }
            }

            withController { mc ->
                _playbackError.value = null
                mc.setMediaItems(mediaItems, safeStart, 0L)
                mc.prepare()
                mc.play()
                scheduleNextTrackPreload(mc)
            }
        }
    }

    fun playPreviewAtBestPart(song: Song, startAtHighlight: Boolean = true) {
        playRequestJob?.cancel()
        errorRecoveryJob?.cancel()
        similarQueueJob?.cancel()
        retryAttemptsByMediaId.remove(song.id)
        pendingHighlightSeekSongId = null
        pendingHighlightMs = 0L
        _hasActiveVideo.value = false
        _playbackError.value = null
        _isActuallyPlaying.value = false
        _isPlaying.value = false
        _positionMs.value = 0L
        _previewHighlightMs.value = if (song.durationMs > 45_000L) {
            (song.durationMs * 0.34).toLong().coerceIn(18_000L, 85_000L)
        } else 0L

        withController { mc ->
            mc.pause()
            mc.stop()
        }
        _currentSong.value = song
        _queue.value = listOf(song)
        _currentIndex.value = 0
        _isBuffering.value = true

        playRequestJob = scope.launch {
            launch(Dispatchers.IO) {
                musicRepository.cacheSongMetadata(song)
            }

            var startingHlsUrl: String? = preloadedHlsUrls[song.id]
            var companionAudioUrl: String? = null
            var resolvedStreamUrl: String? = null
            var resolvedHighlightMs = _previewHighlightMs.value
            var resolvedHasVideo = song.isVideo

            if (song.sourceType == SourceType.STREAM && !song.downloaded) {
                val cachedEntry = dataSourceFactory.getCachedEntry(song.id, preferVideo = true)
                if (startingHlsUrl != null) {
                    resolvedHasVideo = true
                } else if (cachedEntry != null && cachedEntry.urls.isNotEmpty()) {
                    resolvedHasVideo = cachedEntry.hasVideo
                    if (cachedEntry.highlightStartMs > 0L) {
                        resolvedHighlightMs = cachedEntry.highlightStartMs
                    }
                    if (cachedEntry.isHls) {
                        startingHlsUrl = cachedEntry.urls.first()
                    } else {
                        resolvedStreamUrl = cachedEntry.urls.first()
                        companionAudioUrl = cachedEntry.companionAudioUrl
                    }
                } else {
                    val resolved = withContext(Dispatchers.IO) {
                        musicRepository.resolveStream(
                            videoId = song.id,
                            titleHint = song.title,
                            artistHint = song.artist,
                            preferVideo = true,
                            fallbackToAudioIfNoVideo = true,
                            excludeUrls = dataSourceFactory.getFailedUrls(song.id)
                        )
                    }
                    resolved.onSuccess { res ->
                        resolvedHasVideo = res.hasVideo
                        if (res.highlightStartMs > 0L) {
                            resolvedHighlightMs = res.highlightStartMs
                        }
                        if (res.isHls) {
                            startingHlsUrl = res.streamUrl
                            preloadedHlsUrls[song.id] = res.streamUrl
                        } else {
                            resolvedStreamUrl = res.streamUrl
                            companionAudioUrl = res.companionAudioUrl
                            dataSourceFactory.putCachedResolution(song.id, res, preferVideo = true)
                            dataSourceFactory.putCachedResolution(song.id, res, preferVideo = false)
                        }
                    }.onFailure { err ->
                        _isPlaying.value = false
                        _isBuffering.value = false
                        _queue.value = listOf(song)
                        _currentIndex.value = 0
                        withController { mc ->
                            mc.stop()
                            mc.clearMediaItems()
                        }
                        _playbackError.value = err.localizedMessage ?: "Unable to preview track"
                        return@launch
                    }
                }
            }

            _hasActiveVideo.value = resolvedHasVideo
            _previewHighlightMs.value = resolvedHighlightMs

            val initialSeekMs = if (startAtHighlight && resolvedHighlightMs > 0L) resolvedHighlightMs else 0L
            if (startAtHighlight && initialSeekMs == 0L) {
                pendingHighlightSeekSongId = song.id
                pendingHighlightMs = 0L
            }

            val mediaItem = when {
                startingHlsUrl != null -> song.toMediaItem(
                    overrideUrl = startingHlsUrl,
                    overrideMimeType = MimeTypes.APPLICATION_M3U8
                )
                companionAudioUrl != null && resolvedStreamUrl != null -> song.toMediaItem(
                    overrideUrl = resolvedStreamUrl,
                    companionAudioUrl = companionAudioUrl
                )
                else -> song.toMediaItem()
            }

            withController { mc ->
                _playbackError.value = null
                _positionMs.value = initialSeekMs
                mc.setMediaItems(listOf(mediaItem), 0, initialSeekMs)
                mc.prepare()
                mc.play()
            }
        }
    }

    private suspend fun prefetchArtworkAndPalette(song: Song) {
        val artUrl = upgradeArtworkUrl(song.artworkUrl) ?: return
        val imageLoader = SingletonImageLoader.get(context)
        runCatching {
            val req = ImageRequest.Builder(context)
                .data(artUrl)
                .allowHardware(true)
                .precision(Precision.INEXACT)
                .build()
            imageLoader.enqueue(req)
        }
        PaletteExtractor.prefetchPalette(context, imageLoader, artUrl)
    }

    fun prefetchSongPreview(song: Song) {
        prefetchUpcomingSwipeCards(listOf(song))
    }

    /**
     * Concurrently resolves + pre-caches metadata, artwork, and 160KB stream chunks for
     * up to the next 3 swipe cards so swiping feels instantaneous.
     */
    fun prefetchUpcomingSwipeCards(songs: List<Song>) {
        val targets = songs.distinctBy { it.id }.take(3)
        if (targets.isEmpty()) return
        swipePreloadJob?.cancel()
        swipePreloadJob = scope.launch(Dispatchers.IO) {
            targets.map { song ->
                async {
                    prefetchArtworkAndPalette(song)
                    if (song.sourceType != SourceType.STREAM || song.downloaded) return@async
                    if (preloadedHlsUrls.containsKey(song.id)) return@async
                    val existing = dataSourceFactory.getCachedEntry(song.id, preferVideo = true)
                    if (existing != null && existing.urls.isNotEmpty()) {
                        if (!existing.isHls && existing.companionAudioUrl == null) {
                            dataSourceFactory.preloadProgressiveHead(song.id, existing.urls.first(), preferVideo = true)
                        }
                        return@async
                    }
                    val resolved = musicRepository.resolveStream(
                        videoId = song.id,
                        titleHint = song.title,
                        artistHint = song.artist,
                        preferVideo = true,
                        fallbackToAudioIfNoVideo = true
                    ).getOrNull() ?: return@async
                    if (resolved.isHls) {
                        preloadedHlsUrls[song.id] = resolved.streamUrl
                    } else {
                        dataSourceFactory.putCachedResolution(song.id, resolved, preferVideo = true)
                        if (resolved.companionAudioUrl == null) {
                            dataSourceFactory.preloadProgressiveHead(song.id, resolved.streamUrl, preferVideo = true)
                        }
                    }
                }
            }.awaitAll()
        }
    }

    private fun scheduleNextTrackPreload(player: MediaController) {
        val nextIndices = mutableListOf<Int>()
        val nextIdx = player.nextMediaItemIndex
        if (nextIdx != C.INDEX_UNSET && nextIdx in 0 until player.mediaItemCount) {
            nextIndices += nextIdx
        }
        val curr = player.currentMediaItemIndex
        if (curr >= 0) {
            for (offset in 1..3) {
                val cand = curr + offset
                if (cand in 0 until player.mediaItemCount && cand !in nextIndices) {
                    nextIndices += cand
                }
            }
        }
        if (nextIndices.isEmpty()) return

        val targets = nextIndices.take(3).mapNotNull { idx ->
            val item = player.getMediaItemAt(idx)
            idx to item.toSong()
        }
        if (targets.isEmpty()) return

        preloadJob?.cancel()
        preloadJob = scope.launch(Dispatchers.IO) {
            for ((idx, song) in targets) {
                prefetchArtworkAndPalette(song)
                if (song.sourceType != SourceType.STREAM || song.downloaded) continue
                if (preloadedHlsUrls.containsKey(song.id)) continue
                val existingEntry = dataSourceFactory.getCachedEntry(song.id, song.isVideo)
                if (existingEntry != null && existingEntry.urls.isNotEmpty()) {
                    when {
                        existingEntry.isHls -> {
                            preloadedHlsUrls[song.id] = existingEntry.urls.first()
                            withContext(Dispatchers.Main.immediate) {
                                val mc = controller ?: return@withContext
                                if (idx in 0 until mc.mediaItemCount &&
                                    mc.getMediaItemAt(idx).mediaId == song.id &&
                                    mc.getMediaItemAt(idx).localConfiguration?.uri?.scheme == EchoDataSourceFactory.ECHO_SCHEME
                                ) {
                                    mc.replaceMediaItem(
                                        idx,
                                        song.toMediaItem(
                                            overrideUrl = existingEntry.urls.first(),
                                            overrideMimeType = MimeTypes.APPLICATION_M3U8
                                        )
                                    )
                                }
                            }
                        }
                        existingEntry.companionAudioUrl != null -> {
                            withContext(Dispatchers.Main.immediate) {
                                val mc = controller ?: return@withContext
                                if (idx in 0 until mc.mediaItemCount &&
                                    mc.getMediaItemAt(idx).mediaId == song.id &&
                                    mc.getMediaItemAt(idx).localConfiguration?.uri?.scheme == EchoDataSourceFactory.ECHO_SCHEME
                                ) {
                                    mc.replaceMediaItem(
                                        idx,
                                        song.toMediaItem(
                                            overrideUrl = existingEntry.urls.first(),
                                            companionAudioUrl = existingEntry.companionAudioUrl
                                        )
                                    )
                                }
                            }
                        }
                        else -> {
                            dataSourceFactory.preloadProgressiveHead(song.id, existingEntry.urls.first(), song.isVideo)
                        }
                    }
                    continue
                }
                val resolved = musicRepository.resolveStream(
                    videoId = song.id,
                    titleHint = song.title,
                    artistHint = song.artist,
                    preferVideo = song.isVideo,
                    fallbackToAudioIfNoVideo = true,
                    excludeUrls = dataSourceFactory.getFailedUrls(song.id)
                ).getOrNull() ?: continue

                dataSourceFactory.putCachedResolution(song.id, resolved, song.isVideo)
                if (resolved.isHls) {
                    preloadedHlsUrls[song.id] = resolved.streamUrl
                    withContext(Dispatchers.Main.immediate) {
                        val mc = controller ?: return@withContext
                        if (idx in 0 until mc.mediaItemCount && mc.getMediaItemAt(idx).mediaId == song.id) {
                            mc.replaceMediaItem(
                                idx,
                                song.toMediaItem(
                                    overrideUrl = resolved.streamUrl,
                                    overrideMimeType = MimeTypes.APPLICATION_M3U8
                                )
                            )
                        }
                    }
                } else if (resolved.companionAudioUrl != null) {
                    withContext(Dispatchers.Main.immediate) {
                        val mc = controller ?: return@withContext
                        if (idx in 0 until mc.mediaItemCount && mc.getMediaItemAt(idx).mediaId == song.id) {
                            mc.replaceMediaItem(
                                idx,
                                song.toMediaItem(
                                    overrideUrl = resolved.streamUrl,
                                    companionAudioUrl = resolved.companionAudioUrl
                                )
                            )
                        }
                    }
                } else {
                    dataSourceFactory.preloadProgressiveHead(song.id, resolved.streamUrl, song.isVideo)
                }
            }
        }
    }

    fun togglePlayPause() {
        val nextPlaying = !_isPlaying.value
        _isPlaying.value = nextPlaying
        if (!nextPlaying) {
            _isActuallyPlaying.value = false
        }
        updateTicker(nextPlaying)
        withController { mc ->
            if (mc.isPlaying) {
                mc.pause()
            } else {
                _playbackError.value = null
                if (mc.playbackState == Player.STATE_IDLE || mc.playerError != null) {
                    mc.prepare()
                }
                mc.play()
            }
        }
    }

    fun seekTo(positionMs: Long) {
        val clamped = positionMs.coerceAtLeast(0L)
        _positionMs.value = clamped
        withController { mc -> mc.seekTo(clamped) }
    }

    fun seekToNext() {
        errorRecoveryJob?.cancel()
        _playbackError.value = null
        withController { mc ->
            val targetIdx = mc.nextMediaItemIndex
            if (targetIdx != C.INDEX_UNSET && targetIdx in 0 until mc.mediaItemCount) {
                val targetSong = mc.getMediaItemAt(targetIdx).toSong()
                retryAttemptsByMediaId.remove(targetSong.id)
                _currentIndex.value = targetIdx
                _currentSong.value = targetSong
                _positionMs.value = 0L
                _durationMs.value = targetSong.durationMs
                _isActuallyPlaying.value = false
                _isPlaying.value = true
                mc.seekToDefaultPosition(targetIdx)
                if (mc.playbackState == Player.STATE_IDLE || mc.playerError != null) {
                    mc.prepare()
                }
                mc.play()
            } else if (mc.hasNextMediaItem()) {
                _isActuallyPlaying.value = false
                mc.seekToNextMediaItem()
                if (mc.playbackState == Player.STATE_IDLE || mc.playerError != null) {
                    mc.prepare()
                }
                mc.play()
            }
        }
    }

    fun seekToPrevious() {
        errorRecoveryJob?.cancel()
        _playbackError.value = null
        withController { mc ->
            if (_positionMs.value > 3500L) {
                _positionMs.value = 0L
                mc.seekTo(0L)
                if (mc.playbackState == Player.STATE_IDLE || mc.playerError != null) {
                    mc.prepare()
                    mc.play()
                }
            } else {
                val prevIdx = mc.previousMediaItemIndex
                if (prevIdx != C.INDEX_UNSET && prevIdx in 0 until mc.mediaItemCount) {
                    val prevSong = mc.getMediaItemAt(prevIdx).toSong()
                    retryAttemptsByMediaId.remove(prevSong.id)
                    _currentIndex.value = prevIdx
                    _currentSong.value = prevSong
                    _positionMs.value = 0L
                    _durationMs.value = prevSong.durationMs
                    _isActuallyPlaying.value = false
                    _isPlaying.value = true
                    mc.seekToDefaultPosition(prevIdx)
                    if (mc.playbackState == Player.STATE_IDLE || mc.playerError != null) {
                        mc.prepare()
                    }
                    mc.play()
                } else if (mc.hasPreviousMediaItem()) {
                    _isActuallyPlaying.value = false
                    mc.seekToPreviousMediaItem()
                    if (mc.playbackState == Player.STATE_IDLE || mc.playerError != null) {
                        mc.prepare()
                    }
                    mc.play()
                } else {
                    _positionMs.value = 0L
                    mc.seekTo(0L)
                    if (mc.playbackState == Player.STATE_IDLE || mc.playerError != null) {
                        mc.prepare()
                        mc.play()
                    }
                }
            }
        }
    }

    fun skipToQueueIndex(index: Int) {
        errorRecoveryJob?.cancel()
        _playbackError.value = null
        withController { mc ->
            if (index in 0 until mc.mediaItemCount) {
                val targetSong = mc.getMediaItemAt(index).toSong()
                retryAttemptsByMediaId.remove(targetSong.id)
                _currentIndex.value = index
                _currentSong.value = targetSong
                _positionMs.value = 0L
                _durationMs.value = targetSong.durationMs
                _isActuallyPlaying.value = false
                _isPlaying.value = true
                mc.seekToDefaultPosition(index)
                if (mc.playbackState == Player.STATE_IDLE || mc.playerError != null) {
                    mc.prepare()
                }
                mc.play()
            }
        }
    }

    fun toggleShuffle() {
        val next = !_shuffleEnabled.value
        _shuffleEnabled.value = next
        withController { mc ->
            mc.shuffleModeEnabled = next
        }
    }

    fun cycleRepeatMode() {
        val next = when (_repeatMode.value) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        _repeatMode.value = next
        withController { mc ->
            mc.repeatMode = next
        }
    }

    fun addToQueue(song: Song) {
        scope.launch { musicRepository.cacheSongMetadata(song) }
        withController { mc ->
            if (mc.mediaItemCount == 0) {
                playSingleSongWithSimilar(song)
            } else {
                mc.addMediaItem(buildResolvedMediaItem(song))
                scheduleNextTrackPreload(mc)
            }
        }
    }

    fun playNext(song: Song) {
        scope.launch { musicRepository.cacheSongMetadata(song) }
        withController { mc ->
            if (mc.mediaItemCount == 0) {
                playSingleSongWithSimilar(song)
            } else {
                val insertIdx = (mc.currentMediaItemIndex + 1).coerceAtMost(mc.mediaItemCount)
                mc.addMediaItem(insertIdx, buildResolvedMediaItem(song))
                scheduleNextTrackPreload(mc)
            }
        }
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        withController { mc ->
            if (fromIndex in 0 until mc.mediaItemCount && toIndex in 0 until mc.mediaItemCount && fromIndex != toIndex) {
                mc.moveMediaItem(fromIndex, toIndex)
                scheduleNextTrackPreload(mc)
            }
        }
    }

    fun removeQueueItem(index: Int) {
        withController { mc ->
            if (index in 0 until mc.mediaItemCount) {
                mc.removeMediaItem(index)
                scheduleNextTrackPreload(mc)
            }
        }
    }

    fun clearQueue() {
        playRequestJob?.cancel()
        errorRecoveryJob?.cancel()
        similarQueueJob?.cancel()
        _isActuallyPlaying.value = false
        _isPlaying.value = false
        _isBuffering.value = false
        withController { mc ->
            mc.stop()
            mc.clearMediaItems()
        }
    }

    fun downloadSong(song: Song, prioritize: Boolean = true) {
        if (song.sourceType == SourceType.LOCAL || song.downloaded) return
        val activeState = fastDownloadManager.trackStates.value[song.id]
        when (activeState?.status) {
            TrackDownloadStatus.DOWNLOADING -> fastDownloadManager.pauseTrack(song.id)
            TrackDownloadStatus.PAUSED, TrackDownloadStatus.FAILED -> fastDownloadManager.resumeTrack(song)
            TrackDownloadStatus.QUEUED -> if (prioritize) fastDownloadManager.prioritizeTrack(song)
            else -> fastDownloadManager.enqueueTrack(song, prioritize = prioritize)
        }
    }

    fun downloadPlaylist(songs: List<Song>) {
        fastDownloadManager.enqueuePlaylist(songs)
    }

    fun pauseDownload(songId: String) {
        fastDownloadManager.pauseTrack(songId)
    }

    fun resumeDownload(song: Song) {
        fastDownloadManager.resumeTrack(song)
    }

    fun cancelDownload(songId: String) {
        fastDownloadManager.cancelTrack(songId)
    }

    fun pauseAllDownloads() {
        fastDownloadManager.pauseAll()
    }

    fun resumeAllDownloads() {
        fastDownloadManager.resumeAll()
    }

    fun cancelAllDownloads() {
        fastDownloadManager.cancelAll()
    }

    fun dismissDownloadSummary() {
        fastDownloadManager.dismissBatchSummary()
    }

    fun removeDownload(song: Song) {
        fastDownloadManager.removeDownload(song)
    }

    fun startSleepTimer(minutes: Int) {
        sleepTimerJob?.cancel()
        if (minutes <= 0) {
            cancelSleepTimer()
            return
        }
        val endTime = System.currentTimeMillis() + (minutes * 60_000L)
        scope.launch { dataStoreManager.setSleepTimerEndMs(endTime) }
        sleepTimerJob = scope.launch {
            while (isActive) {
                val remaining = endTime - System.currentTimeMillis()
                if (remaining <= 0L) {
                    _sleepTimerRemainingMs.value = null
                    dataStoreManager.setSleepTimerEndMs(null)
                    withController { it.pause() }
                    break
                }
                _sleepTimerRemainingMs.value = remaining
                delay(1000L)
            }
        }
    }

    fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        _sleepTimerRemainingMs.value = null
        scope.launch { dataStoreManager.setSleepTimerEndMs(null) }
    }

    fun dismissError() {
        _playbackError.value = null
    }

    private fun buildResolvedMediaItem(song: Song): MediaItem {
        val knownHls = preloadedHlsUrls[song.id]
        if (knownHls != null) {
            return song.toMediaItem(overrideUrl = knownHls, overrideMimeType = MimeTypes.APPLICATION_M3U8)
        }
        val cachedEntry = dataSourceFactory.getCachedEntry(song.id, song.isVideo)
        if (cachedEntry != null && cachedEntry.companionAudioUrl != null && cachedEntry.urls.isNotEmpty()) {
            return song.toMediaItem(
                overrideUrl = cachedEntry.urls.first(),
                companionAudioUrl = cachedEntry.companionAudioUrl
            )
        }
        return song.toMediaItem()
    }

    private fun Song.toMediaItem(
        overrideUrl: String? = null,
        overrideMimeType: String? = null,
        companionAudioUrl: String? = null
    ): MediaItem {
        val validOfflineUri = localUri?.takeIf { raw ->
            downloaded && (raw.startsWith("content://") || (raw.startsWith("file://") && File(raw.toUri().path.orEmpty()).exists()))
        }
        val uri = when {
            !overrideUrl.isNullOrBlank() -> overrideUrl.toUri()
            sourceType == SourceType.LOCAL && !localUri.isNullOrBlank() -> localUri.toUri()
            validOfflineUri != null -> validOfflineUri.toUri()
            else -> EchoDataSourceFactory.streamUri(id, title, artist, isVideo)
        }
        val isLocalDirectFile = overrideUrl.isNullOrBlank() && (sourceType == SourceType.LOCAL || validOfflineUri != null)
        val isHls = overrideMimeType == MimeTypes.APPLICATION_M3U8 ||
            uri.toString().contains(".m3u8", ignoreCase = true) ||
            uri.toString().contains("manifest.googlevideo.com", ignoreCase = true)
        val extras = Bundle().apply {
            putString(KEY_ALBUM, album)
            putLong(KEY_DURATION_MS, durationMs)
            putString(KEY_SOURCE_TYPE, sourceType.name)
            putString(KEY_LOCAL_URI, localUri)
            putString(KEY_ARTWORK_URL, artworkUrl)
            putBoolean(KEY_IS_VIDEO, isVideo)
            if (!companionAudioUrl.isNullOrBlank()) {
                putString(PlaybackService.EXTRA_COMPANION_AUDIO_URL, companionAudioUrl)
            }
        }
        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album.takeIf { it.isNotBlank() })
            .setArtworkUri(artworkUrl?.toUri())
            .setExtras(extras)
            .build()

        return MediaItem.Builder()
            .setMediaId(id)
            .setUri(uri)
            .apply {
                if (isHls) {
                    setMimeType(MimeTypes.APPLICATION_M3U8)
                } else {
                    if (!overrideMimeType.isNullOrBlank()) setMimeType(overrideMimeType)
                    if (!isLocalDirectFile) {
                        setCustomCacheKey(EchoDataSourceFactory.trackMediaCacheKey(id, isVideo))
                    }
                }
            }
            .setMediaMetadata(metadata)
            .build()
    }

    private fun MediaItem.toSong(): Song {
        val meta = mediaMetadata
        val extras = meta.extras
        val sourceRaw = extras?.getString(KEY_SOURCE_TYPE)
        val art = extras?.getString(KEY_ARTWORK_URL) ?: meta.artworkUri?.toString()
        return Song(
            id = mediaId,
            title = meta.title?.toString().orEmpty().ifBlank { "Untitled Track" },
            artist = meta.artist?.toString().orEmpty().ifBlank { "Unknown Artist" },
            album = extras?.getString(KEY_ALBUM) ?: meta.albumTitle?.toString().orEmpty(),
            durationMs = extras?.getLong(KEY_DURATION_MS, 0L) ?: 0L,
            artworkUrl = art,
            sourceType = SourceType.fromRaw(sourceRaw),
            localUri = extras?.getString(KEY_LOCAL_URI),
            isVideo = extras?.getBoolean(KEY_IS_VIDEO, false) ?: false
        )
    }

    companion object {
        private const val KEY_ALBUM = "echo_album"
        private const val KEY_DURATION_MS = "echo_duration_ms"
        private const val KEY_SOURCE_TYPE = "echo_source_type"
        private const val KEY_LOCAL_URI = "echo_local_uri"
        private const val KEY_ARTWORK_URL = "echo_artwork_url"
        private const val KEY_IS_VIDEO = "echo_is_video"
    }
}
