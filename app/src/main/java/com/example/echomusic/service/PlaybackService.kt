package com.example.echomusic.service

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.util.LruCache
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.example.MainActivity
import com.example.echomusic.data.local.DataStoreManager
import com.example.echomusic.data.repository.MusicRepository
import com.example.echomusic.domain.model.Song
import com.example.echomusic.domain.model.SourceType
import com.example.echomusic.domain.model.StreamResolution
import com.example.echomusic.domain.model.upgradeArtworkUrl
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import kotlin.math.abs

@OptIn(UnstableApi::class)
@AndroidEntryPoint
class PlaybackService : MediaSessionService() {

    @Inject
    lateinit var dataSourceFactory: EchoDataSourceFactory

    @Inject
    lateinit var dataStoreManager: DataStoreManager

    @Inject
    lateinit var sharedPlayerHolder: SharedPlayerHolder

    @Inject
    lateinit var musicRepository: MusicRepository

    @Inject
    lateinit var baseOkHttpClient: OkHttpClient

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaSession: MediaSession? = null
    private lateinit var player: ExoPlayer
    private var fadeOutPlayer: ExoPlayer? = null
    private var crossfadeMonitorJob: Job? = null
    private var activeCrossfadeAnimJob: Job? = null
    private var servicePreloadJob: Job? = null
    private var serviceErrorRecoveryJob: Job? = null
    @Volatile
    private var recoveringSongId: String? = null
    private var skipAppendJob: Job? = null
    private var crossfadeSeconds: Int = 0
    private var lastCrossfadedMediaId: String? = null
    private var lastRecordedMediaId: String? = null
    @Volatile
    private var preventKillingEnabled: Boolean = true

    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    private val retryAttemptsByMediaId = ConcurrentHashMap<String, Int>()
    private val servicePreloadedHlsUrls = ConcurrentHashMap<String, String>()

    // Audio health watchdog: detects when the player position keeps moving while the audio
    // sink renders nothing (silent playback) and recovers by restarting the audio pipeline.
    private val audioSinkStats = AudioSinkStats()
    private val audioHealthMonitor = AudioHealthMonitor()
    @Volatile
    private var watchdogMediaId: String? = null

    private fun buildMediaSourceFactory(): MediaSource.Factory {
        val retryPolicy = EchoLoadErrorHandlingPolicy()
        val progressiveFactory = DefaultMediaSourceFactory(dataSourceFactory.createPlaybackDataSourceFactory())
            .setLoadErrorHandlingPolicy(retryPolicy)
        val hlsFactory = HlsMediaSource.Factory(dataSourceFactory.createHlsDataSourceFactory())
            .setAllowChunklessPreparation(true)
            .setLoadErrorHandlingPolicy(retryPolicy)

        return object : MediaSource.Factory {
            override fun setDrmSessionManagerProvider(drmSessionManagerProvider: DrmSessionManagerProvider): MediaSource.Factory {
                progressiveFactory.setDrmSessionManagerProvider(drmSessionManagerProvider)
                hlsFactory.setDrmSessionManagerProvider(drmSessionManagerProvider)
                return this
            }

            override fun setLoadErrorHandlingPolicy(loadErrorHandlingPolicy: LoadErrorHandlingPolicy): MediaSource.Factory {
                progressiveFactory.setLoadErrorHandlingPolicy(loadErrorHandlingPolicy)
                hlsFactory.setLoadErrorHandlingPolicy(loadErrorHandlingPolicy)
                return this
            }

            override fun getSupportedTypes(): IntArray = progressiveFactory.supportedTypes

            override fun createMediaSource(mediaItem: MediaItem): MediaSource {
                val uriStr = mediaItem.localConfiguration?.uri?.toString().orEmpty()
                val mime = mediaItem.localConfiguration?.mimeType
                val isHls = mime == MimeTypes.APPLICATION_M3U8 ||
                    uriStr.contains(".m3u8", ignoreCase = true) ||
                    uriStr.contains("manifest.googlevideo.com", ignoreCase = true)
                if (isHls) {
                    val cleanHlsItem = mediaItem.buildUpon()
                        .setMimeType(MimeTypes.APPLICATION_M3U8)
                        .setCustomCacheKey(null)
                        .build()
                    return hlsFactory.createMediaSource(cleanHlsItem)
                }

                val companionAudioUrl = mediaItem.mediaMetadata.extras?.getString(EXTRA_COMPANION_AUDIO_URL)
                if (!companionAudioUrl.isNullOrBlank()) {
                    val videoSource = progressiveFactory.createMediaSource(mediaItem)
                    val audioItem = mediaItem.buildUpon()
                        .setUri(companionAudioUrl.toUri())
                        .setCustomCacheKey("${mediaItem.mediaId}_ca")
                        .setMimeType(null)
                        .build()
                    val audioSource = progressiveFactory.createMediaSource(audioItem)
                    return MergingMediaSource(
                        /* adjustPeriodTimeOffsets = */ true,
                        /* clipDurations = */ true,
                        videoSource,
                        audioSource
                    )
                }

                return progressiveFactory.createMediaSource(mediaItem)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        // Fast-start streaming buffer: plays after ~250ms first chunk, buffers 15s-60s ahead while playing
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 15_000,
                /* maxBufferMs = */ 60_000,
                /* bufferForPlaybackMs = */ 250,
                /* bufferForPlaybackAfterRebufferMs = */ 1_000
            )
            .setBackBuffer(/* backBufferDurationMs = */ 10_000, /* retainBackBufferFromKeyframe = */ true)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val audioBufferSink = sharedPlayerHolder.createAudioBufferSink()
        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioOutputPlaybackParams: Boolean
            ): AudioSink {
                val baseSink = DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParams)
                    .setAudioProcessors(arrayOf(TeeAudioProcessor(audioBufferSink)))
                    .build()
                return TimingAwareAudioSink(baseSink, sharedPlayerHolder, audioSinkStats)
            }
        }
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
            .setEnableDecoderFallback(true)

        player = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(buildMediaSourceFactory())
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        sharedPlayerHolder.attach(player)

        // Silent-playback watchdog: runs while playback is active and restarts audio when
        // the position moves but nothing is rendered.
        serviceScope.launch {
            while (isActive) {
                delay(750L)
                // The watchdog is recovery code: it must never take playback down with it.
                runCatching { checkAudioHealth() }
                    .onFailure { Log.e(TAG, "Audio watchdog check failed", it) }
            }
        }

        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                mediaSession?.setSessionExtras(
                    Bundle().apply { putInt(EXTRA_AUDIO_SESSION_ID, audioSessionId) }
                )
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                // Our own stream-recovery replaceMediaItem also fires this callback. Do not cancel
                // the recovery job that is doing the replace, or playback stops mid-song.
                if (mediaItem?.mediaId == null || mediaItem.mediaId != recoveringSongId) {
                    serviceErrorRecoveryJob?.cancel()
                    mediaItem?.mediaId?.let { retryAttemptsByMediaId.remove(it) }
                }
                sharedPlayerHolder.clearPlaybackError()
                audioHealthMonitor.onMediaItemChanged(mediaItem?.mediaId)
                if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_SEEK) {
                    lastCrossfadedMediaId = null
                }
                if (activeCrossfadeAnimJob?.isActive != true && player.volume < 0.99f) {
                    player.volume = 1f
                }
                scheduleServiceNextTrackPreload()
                val song = mediaItem?.toSong()
                if (song != null && song.id != lastRecordedMediaId) {
                    lastRecordedMediaId = song.id
                    serviceScope.launch(Dispatchers.IO) {
                        runCatching { musicRepository.recordPlay(song) }
                    }
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (!isPlaying) {
                    fadeOutPlayer?.pause()
                }
                syncWakeAndWifiLocks(isPlaying)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_IDLE || playbackState == Player.STATE_ENDED) {
                    cancelActiveCrossfade()
                    sharedPlayerHolder.clearAudioMetrics()
                }
                if (playbackState == Player.STATE_READY) {
                    sharedPlayerHolder.clearPlaybackError()
                    if (activeCrossfadeAnimJob?.isActive != true && player.volume < 0.99f) {
                        player.volume = 1f
                    }
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                if (tracks.groups.isEmpty()) return
                val audioGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
                if (audioGroups.any { it.isSupported }) return
                val currentItem = player.currentMediaItem ?: return
                val failedId = currentItem.mediaId
                if (failedId.isBlank()) return
                val song = currentItem.toSong()
                if (audioGroups.isNotEmpty()) {
                    // The stream has an audio track, but this phone cannot decode it.
                    handleMissingAudioTrack(song, failedId, hadAudioTrackGroup = true)
                } else {
                    // A video-only stream reports only video tracks. Some sources add the audio
                    // group a moment after the first track update, so confirm before switching.
                    serviceScope.launch {
                        delay(1_200L)
                        runCatching {
                            if (player.currentMediaItem?.mediaId != failedId) return@launch
                            val liveGroups = player.currentTracks.groups
                            if (liveGroups.isEmpty()) return@launch
                            val liveAudio = liveGroups.filter { it.type == C.TRACK_TYPE_AUDIO }
                            if (liveAudio.any { it.isSupported }) return@launch
                            handleMissingAudioTrack(song, failedId, hadAudioTrackGroup = liveAudio.isNotEmpty())
                        }.onFailure { Log.e(TAG, "Audio track check failed for $failedId", it) }
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val hlsRedirect = generateSequence(error.cause) { it.cause }
                    .filterIsInstance<EchoDataSourceFactory.HlsStreamRedirectException>()
                    .firstOrNull()
                if (hlsRedirect != null) {
                    val targetIdx = (0 until player.mediaItemCount).firstOrNull { i ->
                        player.getMediaItemAt(i).mediaId == hlsRedirect.videoId
                    } ?: -1
                    if (targetIdx >= 0) {
                        val targetItem = player.getMediaItemAt(targetIdx)
                        val hlsItem = targetItem.buildUpon()
                            .setUri(hlsRedirect.hlsUrl.toUri())
                            .setMimeType(MimeTypes.APPLICATION_M3U8)
                            .setCustomCacheKey(null)
                            .build()
                        val isCurrent = targetIdx == player.currentMediaItemIndex
                        val resumePos = if (isCurrent) player.currentPosition.coerceAtLeast(0L) else 0L
                        recoveringSongId = hlsRedirect.videoId
                        try {
                            player.replaceMediaItem(targetIdx, hlsItem)
                            if (isCurrent) {
                                if (resumePos > 1500L) player.seekTo(targetIdx, resumePos)
                                player.prepare()
                                player.play()
                            }
                        } finally {
                            recoveringSongId = null
                        }
                        return
                    }
                }

                val companionRedirect = generateSequence(error.cause) { it.cause }
                    .filterIsInstance<EchoDataSourceFactory.CompanionAudioRedirectException>()
                    .firstOrNull()
                if (companionRedirect != null) {
                    val targetIdx = (0 until player.mediaItemCount).firstOrNull { i ->
                        player.getMediaItemAt(i).mediaId == companionRedirect.videoId
                    } ?: -1
                    if (targetIdx >= 0) {
                        val targetItem = player.getMediaItemAt(targetIdx)
                        val newExtras = Bundle(targetItem.mediaMetadata.extras ?: Bundle()).apply {
                            putString(EXTRA_COMPANION_AUDIO_URL, companionRedirect.audioUrl)
                        }
                        val mergedItem = targetItem.buildUpon()
                            .setUri(companionRedirect.videoUrl.toUri())
                            .setCustomCacheKey("${targetItem.mediaId}_v")
                            .setMediaMetadata(
                                targetItem.mediaMetadata.buildUpon().setExtras(newExtras).build()
                            )
                            .build()
                        val isCurrent = targetIdx == player.currentMediaItemIndex
                        val resumePos = if (isCurrent) player.currentPosition.coerceAtLeast(0L) else 0L
                        recoveringSongId = companionRedirect.videoId
                        try {
                            player.replaceMediaItem(targetIdx, mergedItem)
                            if (isCurrent) {
                                if (resumePos > 1500L) player.seekTo(targetIdx, resumePos)
                                player.prepare()
                                player.play()
                            }
                        } finally {
                            recoveringSongId = null
                        }
                        return
                    }
                }

                // Perform resilient service-side fallback + re-resolution so homescreen/lockscreen skips never stall when Activity is backgrounded
                val currentItem = player.currentMediaItem ?: return
                val currentId = currentItem.mediaId
                val resumePositionMs = player.currentPosition.coerceAtLeast(0L)
                val attempt = retryAttemptsByMediaId[currentId] ?: 0
                if (attempt < 4) {
                    retryAttemptsByMediaId[currentId] = attempt + 1
                    val song = currentItem.toSong()
                    val nextFallback = dataSourceFactory.advanceFallbackOrInvalidate(currentId, song.isVideo)
                    if (nextFallback != null && song.sourceType == SourceType.STREAM) {
                        val idx = player.currentMediaItemIndex
                        if (idx in 0 until player.mediaItemCount) {
                            recoveringSongId = currentId
                            try {
                                player.replaceMediaItem(idx, song.toServiceMediaItem())
                                if (resumePositionMs > 1500L) {
                                    player.seekTo(idx, resumePositionMs)
                                }
                                player.prepare()
                                player.play()
                            } finally {
                                recoveringSongId = null
                            }
                            return
                        }
                    }
                    servicePreloadedHlsUrls.remove(currentId)
                    if (song.sourceType == SourceType.STREAM) {
                        recoverStreamInService(song, resumePositionMs, error)
                        return
                    }
                }
                // Do not auto-advance or substitute another track when this one fails.
                runCatching { player.pause() }
                val msg = error.localizedMessage.orEmpty()
                sharedPlayerHolder.postPlaybackError(
                    if (msg.contains("Source error", ignoreCase = true) || msg.contains("Response code", ignoreCase = true)) {
                        "Stream connection dropped or expired — tap Skip or retry."
                    } else {
                        msg.ifBlank { "Unable to play this track" }
                    }
                )
            }
        })

        // Wrap ExoPlayer with a ForwardingPlayer so external lockscreen/homescreen/Dynamic Island skip controls
        // reliably prepare after errors/idle and auto-append similar tracks at queue end even when UI isn't foreground.
        val sessionPlayer = object : ForwardingPlayer(player) {
            override fun getAvailableCommands(): Player.Commands {
                val base = super.getAvailableCommands()
                if (mediaItemCount <= 0) return base
                return base.buildUpon()
                    .addAll(
                        Player.COMMAND_SEEK_TO_NEXT,
                        Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                        Player.COMMAND_SEEK_TO_PREVIOUS,
                        Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                        Player.COMMAND_PLAY_PAUSE
                    )
                    .build()
            }

            override fun isCommandAvailable(command: Int): Boolean {
                return when (command) {
                    Player.COMMAND_SEEK_TO_NEXT,
                    Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                    Player.COMMAND_SEEK_TO_PREVIOUS,
                    Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> mediaItemCount > 0 || super.isCommandAvailable(command)
                    else -> super.isCommandAvailable(command)
                }
            }

            override fun play() {
                if (player.playbackState == Player.STATE_IDLE || player.playerError != null) {
                    player.prepare()
                }
                super.play()
            }

            override fun seekToNext() {
                handleExternalSeekNext()
            }

            override fun seekToNextMediaItem() {
                handleExternalSeekNext()
            }

            override fun seekToPrevious() {
                handleExternalSeekPrevious()
            }

            override fun seekToPreviousMediaItem() {
                handleExternalSeekPrevious()
            }
        }

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionActivityPendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        mediaSession = MediaSession.Builder(this, sessionPlayer)
            .setSessionActivity(sessionActivityPendingIntent)
            .setBitmapLoader(SquareArtworkBitmapLoader(this, baseOkHttpClient, serviceScope))
            .setCallback(object : MediaSession.Callback {
                override fun onAddMediaItems(
                    mediaSession: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    mediaItems: MutableList<MediaItem>
                ): ListenableFuture<MutableList<MediaItem>> {
                    val updated = mediaItems.map { item ->
                        if (item.localConfiguration != null) item
                        else item.buildUpon()
                            .setUri(EchoDataSourceFactory.streamUri(item.mediaId))
                            .setCustomCacheKey(item.mediaId)
                            .build()
                    }.toMutableList()
                    return Futures.immediateFuture(updated)
                }
            })
            .build()

        mediaSession?.setSessionExtras(
            Bundle().apply { putInt(EXTRA_AUDIO_SESSION_ID, player.audioSessionId) }
        )

        serviceScope.launch {
            dataStoreManager.gaplessPlayback.collectLatest { gapless ->
                player.pauseAtEndOfMediaItems = !gapless
            }
        }

        serviceScope.launch {
            dataStoreManager.playbackSpeed.collectLatest { speed ->
                player.setPlaybackSpeed(speed)
            }
        }

        serviceScope.launch {
            dataStoreManager.crossfadeSeconds.collectLatest { seconds ->
                crossfadeSeconds = seconds
                if (seconds <= 0) {
                    crossfadeMonitorJob?.cancel()
                    cancelActiveCrossfade()
                } else {
                    startCrossfadeMonitor()
                }
            }
        }

        serviceScope.launch {
            dataStoreManager.preventKilling.collectLatest { enabled ->
                preventKillingEnabled = enabled
                syncWakeAndWifiLocks(::player.isInitialized && player.isPlaying)
            }
        }
    }

    private fun handleExternalSeekNext() {
        cancelActiveCrossfade()
        serviceErrorRecoveryJob?.cancel()
        sharedPlayerHolder.clearPlaybackError()
        val nextIdx = player.nextMediaItemIndex
        if (nextIdx != C.INDEX_UNSET && nextIdx in 0 until player.mediaItemCount) {
            retryAttemptsByMediaId.remove(player.getMediaItemAt(nextIdx).mediaId)
            player.seekToDefaultPosition(nextIdx)
            if (player.playbackState == Player.STATE_IDLE || player.playerError != null) {
                player.prepare()
            }
            player.play()
        } else if (player.hasNextMediaItem()) {
            player.seekToNextMediaItem()
            if (player.playbackState == Player.STATE_IDLE || player.playerError != null) {
                player.prepare()
            }
            player.play()
        } else {
            val currentItem = player.currentMediaItem ?: return
            val seedSong = currentItem.toSong()
            skipAppendJob?.cancel()
            skipAppendJob = serviceScope.launch {
                val similar = withContext(Dispatchers.IO) {
                    runCatching { musicRepository.getSimilarSongsForSinglePlay(seedSong, limit = 15) }
                        .getOrDefault(emptyList())
                }
                val existingIds = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }.toSet()
                val fresh = similar.filterNot { it.id in existingIds }
                if (fresh.isNotEmpty()) {
                    val insertStart = player.mediaItemCount
                    player.addMediaItems(fresh.map { it.toServiceMediaItem() })
                    player.seekToDefaultPosition(insertStart)
                    if (player.playbackState == Player.STATE_IDLE || player.playerError != null) {
                        player.prepare()
                    }
                    player.play()
                    scheduleServiceNextTrackPreload()
                } else if (player.mediaItemCount > 1) {
                    val wrapIdx = if (player.currentMediaItemIndex == 0) 1 else 0
                    player.seekToDefaultPosition(wrapIdx)
                    if (player.playbackState == Player.STATE_IDLE || player.playerError != null) {
                        player.prepare()
                    }
                    player.play()
                }
            }
        }
    }

    private fun handleExternalSeekPrevious() {
        cancelActiveCrossfade()
        serviceErrorRecoveryJob?.cancel()
        sharedPlayerHolder.clearPlaybackError()
        if (player.currentPosition > 3500L) {
            player.seekTo(0L)
            if (player.playbackState == Player.STATE_IDLE || player.playerError != null) {
                player.prepare()
            }
            player.play()
            return
        }
        val prevIdx = player.previousMediaItemIndex
        if (prevIdx != C.INDEX_UNSET && prevIdx in 0 until player.mediaItemCount) {
            retryAttemptsByMediaId.remove(player.getMediaItemAt(prevIdx).mediaId)
            player.seekToDefaultPosition(prevIdx)
            if (player.playbackState == Player.STATE_IDLE || player.playerError != null) {
                player.prepare()
            }
            player.play()
        } else if (player.hasPreviousMediaItem()) {
            player.seekToPreviousMediaItem()
            if (player.playbackState == Player.STATE_IDLE || player.playerError != null) {
                player.prepare()
            }
            player.play()
        } else {
            player.seekTo(0L)
            if (player.playbackState == Player.STATE_IDLE || player.playerError != null) {
                player.prepare()
            }
            player.play()
        }
    }

    /**
     * Switches to a stream that has a working audio track. Used when the current stream has
     * no supported audio track (for example video-only, or a broken companion audio URL).
     */
    private fun handleMissingAudioTrack(song: Song, failedId: String, hadAudioTrackGroup: Boolean) {
        if (player.currentMediaItem?.mediaId != failedId) return
        if (song.sourceType != SourceType.STREAM || song.downloaded) return
        val attempt = retryAttemptsByMediaId[failedId] ?: 0
        if (attempt >= 3) {
            Log.w(TAG, "No playable audio track for $failedId after $attempt retries")
            sharedPlayerHolder.notifyUnsupportedAudioTrack(failedId)
            return
        }
        retryAttemptsByMediaId[failedId] = attempt + 1
        val pos = player.currentPosition.coerceAtLeast(0L)
        Log.w(TAG, "No supported audio track for $failedId (audioGroup=$hadAudioTrackGroup attempt=$attempt pos=$pos); picking another stream")
        val nextFallback = dataSourceFactory.advanceFallbackOrInvalidate(failedId, song.isVideo)
        if (nextFallback != null) {
            val idx = player.currentMediaItemIndex
            if (idx in 0 until player.mediaItemCount) {
                recoveringSongId = failedId
                try {
                    player.replaceMediaItem(idx, song.toServiceMediaItem())
                    if (pos > 1500L) player.seekTo(idx, pos)
                    if (activeCrossfadeAnimJob?.isActive != true) player.volume = 1f
                    player.prepare()
                    player.play()
                } finally {
                    recoveringSongId = null
                }
                return
            }
        }
        servicePreloadedHlsUrls.remove(failedId)
        recoverStreamInService(song, pos)
    }

    private fun checkAudioHealth() {
        if (!::player.isInitialized) return
        val mediaId = player.currentMediaItem?.mediaId
        if (mediaId != watchdogMediaId) {
            watchdogMediaId = mediaId
            audioHealthMonitor.onMediaItemChanged(mediaId)
        }
        val snapshot = AudioHealthSnapshot(
            wallMs = SystemClock.elapsedRealtime(),
            positionMs = player.currentPosition.coerceAtLeast(0L),
            sinkPositionMs = audioSinkStats.sinkPositionMs,
            buffersRendered = audioSinkStats.buffersHandled,
            volume = player.volume,
            crossfading = activeCrossfadeAnimJob?.isActive == true,
            playing = player.isPlaying,
            ready = player.playbackState == Player.STATE_READY
        )
        when (val action = audioHealthMonitor.sample(snapshot)) {
            AudioHealthAction.Healthy -> Unit
            AudioHealthAction.RestoreVolume -> {
                Log.w(TAG, "Volume was ${player.volume} while playing; restoring full volume")
                activeCrossfadeAnimJob?.cancel()
                activeCrossfadeAnimJob = null
                fadeOutPlayer?.run {
                    runCatching { pause() }
                    runCatching { clearMediaItems() }
                }
                player.volume = 1f
            }
            is AudioHealthAction.RestartAudio -> {
                Log.w(TAG, "Audio sink silent while position advanced to ${action.positionMs}ms for $mediaId; restarting audio pipeline")
                restartAudioPipeline(action.positionMs)
            }
            is AudioHealthAction.RefetchStream -> {
                Log.w(TAG, "Audio still silent at ${action.positionMs}ms for $mediaId; fetching a fresh stream")
                refetchStreamForSilentPlayback(action.positionMs)
            }
        }
    }

    /**
     * Rebuilds the audio output at the current position: stops the player (which releases the
     * decoders and the AudioTrack), seeks back to where the user was and starts again. This also
     * drops any stale audio focus state and clears a half-finished crossfade.
     */
    private fun restartAudioPipeline(positionMs: Long) {
        if (!::player.isInitialized) return
        val idx = player.currentMediaItemIndex
        if (idx !in 0 until player.mediaItemCount) return
        runCatching { cancelActiveCrossfade() }
        player.volume = 1f
        runCatching {
            player.pause()
            player.stop()
            player.seekTo(idx, positionMs.coerceAtLeast(0L))
            player.prepare()
            player.play()
        }.onFailure { Log.w(TAG, "Audio pipeline restart failed", it) }
    }

    /** Marks the current stream URLs as failed and resolves a new stream at the same position. */
    private fun refetchStreamForSilentPlayback(positionMs: Long) {
        if (!::player.isInitialized) return
        val item = player.currentMediaItem ?: return
        val song = item.toSong()
        if (song.sourceType != SourceType.STREAM || song.downloaded) return
        cancelActiveCrossfade()
        player.volume = 1f
        runCatching { player.pause() }
        val currentUri = item.localConfiguration?.uri?.toString().orEmpty()
        if (currentUri.startsWith("http", ignoreCase = true)) {
            dataSourceFactory.recordFailedUrl(song.id, currentUri)
        }
        item.mediaMetadata.extras?.getString(EXTRA_COMPANION_AUDIO_URL)
            ?.takeIf { it.isNotBlank() }
            ?.let { companion -> dataSourceFactory.recordFailedUrl(song.id, companion) }
        dataSourceFactory.invalidateResolvedUrl(song.id)
        watchdogMediaId = null
        recoverStreamInService(song, positionMs.coerceAtLeast(0L))
    }

    private fun recoverStreamInService(
        song: Song,
        resumePositionMs: Long,
        originError: PlaybackException? = null
    ) {
        serviceErrorRecoveryJob?.cancel()
        serviceErrorRecoveryJob = serviceScope.launch {
            var resolved: StreamResolution? = null
            var lastError: Throwable? = originError
            // Short retry loop: refetch the stream URL a few times before giving up.
            val retryDelays = com.example.echomusic.core.CoreBridge.recoveryDelaysMs()
            for (attempt in 0 until 3) {
                val delayMs = retryDelays.getOrElse(attempt) { 500L * attempt }
                if (delayMs > 0L) delay(delayMs)
                val result = withContext(Dispatchers.IO) {
                    musicRepository.resolveStream(
                        videoId = song.id,
                        titleHint = song.title,
                        artistHint = song.artist,
                        preferVideo = song.isVideo,
                        fallbackToAudioIfNoVideo = true,
                        excludeUrls = dataSourceFactory.getFailedUrls(song.id)
                    )
                }
                val candidate = result.getOrNull()
                if (candidate != null) {
                    resolved = candidate
                    break
                }
                lastError = result.exceptionOrNull() ?: lastError
            }
            val res = resolved
            if (res != null) {
                val idx = (0 until player.mediaItemCount).firstOrNull {
                    player.getMediaItemAt(it).mediaId == song.id
                } ?: -1
                if (idx >= 0) {
                    recoveringSongId = song.id
                    try {
                        dataSourceFactory.putCachedResolution(song.id, res, song.isVideo)
                        when {
                            res.isHls -> {
                                servicePreloadedHlsUrls[song.id] = res.streamUrl
                                player.replaceMediaItem(
                                    idx,
                                    song.toServiceMediaItem(
                                        overrideUrl = res.streamUrl,
                                        overrideMimeType = MimeTypes.APPLICATION_M3U8
                                    )
                                )
                            }
                            res.companionAudioUrl != null -> {
                                player.replaceMediaItem(
                                    idx,
                                    song.toServiceMediaItem(
                                        overrideUrl = res.streamUrl,
                                        companionAudioUrl = res.companionAudioUrl
                                    )
                                )
                            }
                            else -> {
                                player.replaceMediaItem(idx, song.toServiceMediaItem())
                            }
                        }
                        if (resumePositionMs > 1500L) {
                            player.seekTo(idx, resumePositionMs)
                        }
                        player.prepare()
                        player.play()
                    } finally {
                        recoveringSongId = null
                    }
                    return@launch
                }
            }
            // Keep the failed track stopped instead of letting another item start playing.
            runCatching { player.pause() }
            val msg = originError?.localizedMessage.orEmpty()
            sharedPlayerHolder.postPlaybackError(
                if (msg.contains("Source error", ignoreCase = true) || msg.contains("Response code", ignoreCase = true)) {
                    "Stream connection dropped or expired — tap Skip or retry."
                } else {
                    msg.ifBlank {
                        lastError?.localizedMessage?.takeIf { it.isNotBlank() }
                            ?: "Could not play this track"
                    }
                }
            )
        }
    }

    private fun scheduleServiceNextTrackPreload() {
        val nextIndices = mutableListOf<Int>()
        val nextIdx = player.nextMediaItemIndex
        if (nextIdx != C.INDEX_UNSET && nextIdx in 0 until player.mediaItemCount) {
            nextIndices += nextIdx
        }
        val curr = player.currentMediaItemIndex
        if (curr >= 0) {
            for (offset in 1..2) {
                val cand = curr + offset
                if (cand in 0 until player.mediaItemCount && cand !in nextIndices) {
                    nextIndices += cand
                }
            }
        }
        if (nextIndices.isEmpty()) return
        val targets = nextIndices.take(2).mapNotNull { idx ->
            idx to player.getMediaItemAt(idx).toSong()
        }
        servicePreloadJob?.cancel()
        servicePreloadJob = serviceScope.launch(Dispatchers.IO) {
            for ((idx, song) in targets) {
                if (song.sourceType != SourceType.STREAM || song.downloaded) continue
                if (servicePreloadedHlsUrls.containsKey(song.id)) continue
                val existingEntry = dataSourceFactory.getCachedEntry(song.id, song.isVideo)
                if (existingEntry != null && existingEntry.urls.isNotEmpty()) {
                    if (!existingEntry.isHls && existingEntry.companionAudioUrl == null) {
                        dataSourceFactory.preloadProgressiveHead(song.id, existingEntry.urls.first(), song.isVideo)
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
                    servicePreloadedHlsUrls[song.id] = resolved.streamUrl
                    withContext(Dispatchers.Main.immediate) {
                        if (idx in 0 until player.mediaItemCount && player.getMediaItemAt(idx).mediaId == song.id) {
                            player.replaceMediaItem(
                                idx,
                                song.toServiceMediaItem(
                                    overrideUrl = resolved.streamUrl,
                                    overrideMimeType = MimeTypes.APPLICATION_M3U8
                                )
                            )
                        }
                    }
                } else if (resolved.companionAudioUrl != null) {
                    withContext(Dispatchers.Main.immediate) {
                        if (idx in 0 until player.mediaItemCount && player.getMediaItemAt(idx).mediaId == song.id) {
                            player.replaceMediaItem(
                                idx,
                                song.toServiceMediaItem(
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

    @Suppress("DEPRECATION")
    private fun syncWakeAndWifiLocks(playing: Boolean) {
        val shouldHold = preventKillingEnabled && playing
        if (shouldHold) {
            runCatching {
                if (wakeLock == null) {
                    val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                    wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SlimMusic:PlaybackWakeLock").apply {
                        setReferenceCounted(false)
                    }
                }
                if (wakeLock?.isHeld == false) {
                    wakeLock?.acquire(4 * 60 * 60 * 1000L)
                }
            }
            runCatching {
                if (wifiLock == null) {
                    val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
                    wifiLock = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "SlimMusic:PlaybackWifiLock").apply {
                        setReferenceCounted(false)
                    }
                }
                if (wifiLock?.isHeld == false) {
                    wifiLock?.acquire()
                }
            }
        } else {
            runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
            runCatching { if (wifiLock?.isHeld == true) wifiLock?.release() }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        return if (preventKillingEnabled) START_STICKY else START_NOT_STICKY
    }

    private fun ensureFadeOutPlayer(): ExoPlayer {
        fadeOutPlayer?.let { return it }
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        return ExoPlayer.Builder(this)
            .setMediaSourceFactory(buildMediaSourceFactory())
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ false)
            .build()
            .also { fadeOutPlayer = it }
    }

    private fun startCrossfadeMonitor() {
        crossfadeMonitorJob?.cancel()
        crossfadeMonitorJob = serviceScope.launch {
            while (isActive) {
                delay(150L)
                val fadeMs = crossfadeSeconds * 1000L
                if (fadeMs <= 0L || !player.isPlaying || !player.hasNextMediaItem()) continue
                if (player.repeatMode == Player.REPEAT_MODE_ONE) continue
                val currentItem = player.currentMediaItem ?: continue
                if (lastCrossfadedMediaId == currentItem.mediaId) continue
                val duration = player.duration
                val position = player.currentPosition
                if (duration <= fadeMs * 2L || position <= 0L) continue
                val remaining = duration - position
                if (remaining in 150L..fadeMs) {
                    lastCrossfadedMediaId = currentItem.mediaId
                    triggerCrossfade(currentItem, position, remaining)
                }
            }
        }
    }

    private fun triggerCrossfade(
        outgoingItem: MediaItem,
        outgoingPositionMs: Long,
        overlapDurationMs: Long
    ) {
        activeCrossfadeAnimJob?.cancel()
        val aux = ensureFadeOutPlayer()
        aux.setMediaItem(outgoingItem, outgoingPositionMs)
        aux.volume = player.volume
        aux.playbackParameters = player.playbackParameters
        aux.prepare()
        aux.play()

        player.volume = 0f
        player.seekToNextMediaItem()
        player.play()

        activeCrossfadeAnimJob = serviceScope.launch {
            val steps = (overlapDurationMs / 50L).coerceIn(10L, 240L).toInt()
            val stepDelay = (overlapDurationMs / steps).coerceAtLeast(30L)
            for (step in 1..steps) {
                val fraction = step.toFloat() / steps.toFloat()
                player.volume = fraction.coerceIn(0f, 1f)
                aux.volume = (1f - fraction).coerceIn(0f, 1f)
                delay(stepDelay)
            }
            player.volume = 1f
            aux.volume = 0f
            aux.pause()
            aux.clearMediaItems()
        }
    }

    private fun cancelActiveCrossfade() {
        activeCrossfadeAnimJob?.cancel()
        activeCrossfadeAnimJob = null
        if (::player.isInitialized) {
            player.volume = 1f
        }
        fadeOutPlayer?.run {
            runCatching { pause() }
            runCatching { clearMediaItems() }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val currentPlayer = mediaSession?.player
        val hasQueue = currentPlayer != null && currentPlayer.mediaItemCount > 0
        if (preventKillingEnabled && hasQueue) {
            // Keep background session alive when Prevent Killing is enabled so lockscreen/Dynamic Island continues working
            return
        }
        if (currentPlayer == null || !currentPlayer.playWhenReady || currentPlayer.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        syncWakeAndWifiLocks(false)
        serviceScope.cancel()
        cancelActiveCrossfade()
        fadeOutPlayer?.release()
        fadeOutPlayer = null
        if (::player.isInitialized) {
            sharedPlayerHolder.detach(player)
        }
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        super.onDestroy()
    }

    private fun MediaItem.toSong(): Song {
        val meta = mediaMetadata
        val extras = meta.extras
        val sourceRaw = extras?.getString("echo_source_type")
        val art = extras?.getString("echo_artwork_url") ?: meta.artworkUri?.toString()
        return Song(
            id = mediaId,
            title = meta.title?.toString().orEmpty().ifBlank { "Untitled Track" },
            artist = meta.artist?.toString().orEmpty().ifBlank { "Unknown Artist" },
            album = extras?.getString("echo_album") ?: meta.albumTitle?.toString().orEmpty(),
            durationMs = extras?.getLong("echo_duration_ms", 0L) ?: 0L,
            artworkUrl = art,
            sourceType = SourceType.fromRaw(sourceRaw),
            localUri = extras?.getString("echo_local_uri"),
            isVideo = extras?.getBoolean("echo_is_video", false) ?: false
        )
    }

    private fun Song.toServiceMediaItem(
        overrideUrl: String? = null,
        overrideMimeType: String? = null,
        companionAudioUrl: String? = null
    ): MediaItem {
        val uri = when {
            !overrideUrl.isNullOrBlank() -> overrideUrl.toUri()
            sourceType == SourceType.LOCAL && !localUri.isNullOrBlank() -> localUri.toUri()
            else -> EchoDataSourceFactory.streamUri(id, title, artist, isVideo)
        }
        val isHls = overrideMimeType == MimeTypes.APPLICATION_M3U8 ||
            uri.toString().contains(".m3u8", ignoreCase = true) ||
            uri.toString().contains("manifest.googlevideo.com", ignoreCase = true)
        val extras = Bundle().apply {
            putString("echo_album", album)
            putLong("echo_duration_ms", durationMs)
            putString("echo_source_type", sourceType.name)
            putString("echo_local_uri", localUri)
            putString("echo_artwork_url", artworkUrl)
            putBoolean("echo_is_video", isVideo)
            if (!companionAudioUrl.isNullOrBlank()) {
                putString(EXTRA_COMPANION_AUDIO_URL, companionAudioUrl)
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
                    if (overrideUrl.isNullOrBlank() && sourceType != SourceType.LOCAL) {
                        setCustomCacheKey(EchoDataSourceFactory.trackMediaCacheKey(id, isVideo))
                    }
                }
            }
            .setMediaMetadata(metadata)
            .build()
    }

    /**
     * Trims dark letterbox bars (e.g., 4:3 YouTube thumbnails) and center-crops into an exact
     * 512x512 1:1 square Bitmap so Dynamic Island / lockscreen compact views display edge-to-edge
     * artwork with zero darker rectangular letterbox padding.
     */
    private class SquareArtworkBitmapLoader(
        private val context: Context,
        private val okHttpClient: OkHttpClient,
        private val scope: CoroutineScope
    ) : BitmapLoader {
        private val cache = LruCache<String, Bitmap>(16)

        override fun supportsMimeType(mimeType: String): Boolean {
            return mimeType.startsWith("image/", ignoreCase = true)
        }

        override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> {
            val future = SettableFuture.create<Bitmap>()
            scope.launch(Dispatchers.IO) {
                runCatching {
                    val raw = BitmapFactory.decodeByteArray(data, 0, data.size)
                        ?: throw IllegalArgumentException("Could not decode artwork bytes")
                    normalizeToSquare(raw)
                }.onSuccess { future.set(it) }
                    .onFailure { future.setException(it) }
            }
            return future
        }

        override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> {
            val key = uri.toString()
            cache.get(key)?.let { cached ->
                return Futures.immediateFuture(cached)
            }
            val future = SettableFuture.create<Bitmap>()
            scope.launch(Dispatchers.IO) {
                runCatching {
                    val raw: Bitmap = when (uri.scheme?.lowercase()) {
                        "http", "https" -> {
                            val upgraded = upgradeArtworkUrl(key) ?: key
                            val req = Request.Builder().url(upgraded).build()
                            okHttpClient.newCall(req).execute().use { resp ->
                                if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
                                val bytes = resp.body?.bytes() ?: throw IllegalStateException("Empty body")
                                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                                    ?: throw IllegalStateException("Decode failed")
                            }
                        }
                        "file" -> {
                            val path = uri.path.orEmpty()
                            BitmapFactory.decodeFile(path)
                                ?: throw IllegalStateException("File decode failed: $path")
                        }
                        else -> {
                            context.contentResolver.openInputStream(uri)?.use { stream ->
                                BitmapFactory.decodeStream(stream)
                            } ?: throw IllegalStateException("ContentResolver decode failed: $uri")
                        }
                    }
                    val square = normalizeToSquare(raw)
                    cache.put(key, square)
                    square
                }.onSuccess { future.set(it) }
                    .onFailure { future.setException(it) }
            }
            return future
        }

        private fun normalizeToSquare(source: Bitmap): Bitmap {
            val trimmed = trimLetterboxBars(source)
            val w = trimmed.width
            val h = trimmed.height
            val side = minOf(w, h).coerceAtLeast(1)
            val left = ((w - side) / 2).coerceAtLeast(0)
            val top = ((h - side) / 2).coerceAtLeast(0)
            val squareCrop = if (w == side && h == side) {
                trimmed
            } else {
                Bitmap.createBitmap(trimmed, left, top, side, side)
            }
            val targetSize = 512
            return if (squareCrop.width == targetSize && squareCrop.height == targetSize) {
                squareCrop
            } else {
                Bitmap.createScaledBitmap(squareCrop, targetSize, targetSize, true)
            }
        }

        private fun trimLetterboxBars(bmp: Bitmap): Bitmap {
            val w = bmp.width
            val h = bmp.height
            if (w < 32 || h < 32) return bmp
            val stepX = (w / 16).coerceAtLeast(1)
            val maxTrimY = (h * 0.22f).toInt()
            var topCrop = 0
            while (topCrop < maxTrimY && isRowNearBlack(bmp, topCrop, w, stepX)) {
                topCrop++
            }
            var bottomCrop = h - 1
            while (bottomCrop > h - 1 - maxTrimY && isRowNearBlack(bmp, bottomCrop, w, stepX)) {
                bottomCrop--
            }
            val newH = bottomCrop - topCrop + 1
            if (topCrop == 0 && bottomCrop == h - 1) return bmp
            if (newH < (h * 0.5f).toInt()) return bmp
            return Bitmap.createBitmap(bmp, 0, topCrop, w, newH)
        }

        private fun isRowNearBlack(bmp: Bitmap, y: Int, w: Int, stepX: Int): Boolean {
            var x = 0
            while (x < w) {
                val p = bmp.getPixel(x, y)
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                if (r > 22 || g > 22 || b > 22) return false
                x += stepX
            }
            return true
        }
    }

    private class EchoLoadErrorHandlingPolicy : DefaultLoadErrorHandlingPolicy(6) {
        override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
            val cause = loadErrorInfo.exception
            val isRedirect = generateSequence<Throwable>(cause) { it.cause }
                .any {
                    it is EchoDataSourceFactory.HlsStreamRedirectException ||
                        it is EchoDataSourceFactory.CompanionAudioRedirectException
                }
            if (isRedirect) return C.TIME_UNSET
            return super.getRetryDelayMsFor(loadErrorInfo).let { delay ->
                if (delay == C.TIME_UNSET) C.TIME_UNSET else delay.coerceAtMost(3500L)
            }
        }
    }

    private class TimingAwareAudioSink(
        delegate: AudioSink,
        private val sharedPlayerHolder: SharedPlayerHolder,
        private val stats: AudioSinkStats
    ) : ForwardingAudioSink(delegate) {

        override fun handleBuffer(
            buffer: ByteBuffer,
            presentationTimeUs: Long,
            encodedAccessUnitCount: Int
        ): Boolean {
            sharedPlayerHolder.beginAudioBuffer(presentationTimeUs)
            stats.buffersHandled += 1L
            val consumed = super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
            val posUs = super.getCurrentPositionUs(false)
            if (posUs >= 0L && posUs != C.TIME_END_OF_SOURCE) {
                stats.sinkPositionUs = posUs
                sharedPlayerHolder.updateAudioClock(posUs, playbackParameters.speed)
            }
            return consumed
        }

        override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
            val posUs = super.getCurrentPositionUs(sourceEnded)
            if (posUs >= 0L && posUs != C.TIME_END_OF_SOURCE) {
                stats.sinkPositionUs = posUs
                sharedPlayerHolder.updateAudioClock(posUs, playbackParameters.speed)
            }
            return posUs
        }

        override fun handleDiscontinuity() {
            sharedPlayerHolder.onAudioDiscontinuityOrFlush()
            super.handleDiscontinuity()
        }

        override fun flush() {
            sharedPlayerHolder.onAudioDiscontinuityOrFlush()
            super.flush()
        }

        override fun reset() {
            sharedPlayerHolder.onAudioDiscontinuityOrFlush()
            super.reset()
        }
    }

    companion object {
        private const val TAG = "SlimPlayback"
        const val EXTRA_AUDIO_SESSION_ID = "extra_audio_session_id"
        const val EXTRA_COMPANION_AUDIO_URL = "echo_companion_audio_url"
    }
}
