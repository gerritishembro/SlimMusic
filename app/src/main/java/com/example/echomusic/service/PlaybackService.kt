package com.example.echomusic.service

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import java.nio.ByteBuffer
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
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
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
import javax.inject.Inject

@OptIn(UnstableApi::class)
@AndroidEntryPoint
class PlaybackService : MediaSessionService() {

    @Inject
    lateinit var dataSourceFactory: EchoDataSourceFactory

    @Inject
    lateinit var dataStoreManager: DataStoreManager

    @Inject
    lateinit var sharedPlayerHolder: SharedPlayerHolder

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaSession: MediaSession? = null
    private lateinit var player: ExoPlayer
    private var fadeOutPlayer: ExoPlayer? = null
    private var crossfadeMonitorJob: Job? = null
    private var activeCrossfadeAnimJob: Job? = null
    private var crossfadeSeconds: Int = 0
    private var lastCrossfadedMediaId: String? = null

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
                return TimingAwareAudioSink(baseSink, sharedPlayerHolder)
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

        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                mediaSession?.setSessionExtras(
                    Bundle().apply { putInt(EXTRA_AUDIO_SESSION_ID, audioSessionId) }
                )
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_SEEK) {
                    lastCrossfadedMediaId = null
                }
                if (activeCrossfadeAnimJob?.isActive != true && player.volume < 0.99f) {
                    player.volume = 1f
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (!isPlaying) {
                    fadeOutPlayer?.pause()
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_IDLE || playbackState == Player.STATE_ENDED) {
                    cancelActiveCrossfade()
                    sharedPlayerHolder.clearAudioMetrics()
                }
                if (playbackState == Player.STATE_READY && activeCrossfadeAnimJob?.isActive != true && player.volume < 0.99f) {
                    player.volume = 1f
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                // Guarantee audio isn't silent because an unsupported surround/spatial track wasn't selected
                val audioGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
                if (audioGroups.isNotEmpty() && audioGroups.none { it.isSupported }) {
                    val currentItem = player.currentMediaItem
                    val failedId = currentItem?.mediaId
                    if (!failedId.isNullOrBlank()) {
                        dataSourceFactory.advanceFallbackOrInvalidate(
                            failedId,
                            currentItem.mediaMetadata.extras?.getBoolean("echo_is_video", false) == true
                        )
                        sharedPlayerHolder.notifyUnsupportedAudioTrack(failedId)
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
                        player.replaceMediaItem(targetIdx, hlsItem)
                        if (isCurrent) {
                            player.prepare()
                            player.play()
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
                        player.replaceMediaItem(targetIdx, mergedItem)
                        if (isCurrent) {
                            player.prepare()
                            player.play()
                        }
                        return
                    }
                }
                // Note: Let PlayerConnection.onPlayerError advance through fallbackUrls & clear corrupt partial disk cache atomically!
            }
        })

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionActivityPendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(sessionActivityPendingIntent)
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
            pause()
            clearMediaItems()
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val currentPlayer = mediaSession?.player
        if (currentPlayer == null || !currentPlayer.playWhenReady || currentPlayer.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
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
        private val sharedPlayerHolder: SharedPlayerHolder
    ) : ForwardingAudioSink(delegate) {

        override fun handleBuffer(
            buffer: ByteBuffer,
            presentationTimeUs: Long,
            encodedAccessUnitCount: Int
        ): Boolean {
            sharedPlayerHolder.beginAudioBuffer(presentationTimeUs)
            val consumed = super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
            val posUs = super.getCurrentPositionUs(false)
            if (posUs != C.TIME_END_OF_SOURCE) {
                sharedPlayerHolder.updateAudioClock(posUs, playbackParameters.speed)
            }
            return consumed
        }

        override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
            val posUs = super.getCurrentPositionUs(sourceEnded)
            if (posUs != C.TIME_END_OF_SOURCE) {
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
        const val EXTRA_AUDIO_SESSION_ID = "extra_audio_session_id"
        const val EXTRA_COMPANION_AUDIO_URL = "echo_companion_audio_url"
    }
}
