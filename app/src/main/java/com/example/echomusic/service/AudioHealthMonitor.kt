package com.example.echomusic.service

import kotlin.math.abs

/** Snapshot of the player and audio sink used to detect silent playback. */
data class AudioHealthSnapshot(
    val wallMs: Long,
    val positionMs: Long,
    val sinkPositionMs: Long,
    val buffersRendered: Long,
    val volume: Float,
    val crossfading: Boolean,
    val playing: Boolean,
    val ready: Boolean
)

sealed interface AudioHealthAction {
    data object Healthy : AudioHealthAction
    data object RestoreVolume : AudioHealthAction
    data class RestartAudio(val positionMs: Long) : AudioHealthAction
    data class RefetchStream(val positionMs: Long) : AudioHealthAction
}

/**
 * Shared counters written by the audio sink wrapper and read by the playback watchdog.
 * [buffersHandled] counts decoded PCM buffers handed to the sink; [sinkPositionUs] is the
 * last hardware playhead position reported by the sink. Both stay frozen when the audio
 * renderer stops producing sound (video-only stream, failed companion audio track,
 * lost AudioTrack or a stalled decoder) even if ExoPlayer's position clock keeps running.
 */
class AudioSinkStats {
    @Volatile
    var buffersHandled: Long = 0L

    @Volatile
    var sinkPositionUs: Long = 0L

    val sinkPositionMs: Long
        get() = (sinkPositionUs / 1000L).coerceAtLeast(0L)
}

/**
 * Pure decision logic for silent-playback recovery. Kept free of Android/ExoPlayer types
 * so it can be unit tested.
 *
 * A track is treated as stalled when, over [stallWindowMs], the player position advanced by
 * at least [minPositionAdvanceMs] while the audio sink did not render (no new PCM buffers
 * and/or no playhead movement). The first stall restarts the audio pipeline at the current
 * position; a second stall on the same media item asks for a fresh stream.
 */
class AudioHealthMonitor(
    private val stallWindowMs: Long = 2_500L,
    private val minPositionAdvanceMs: Long = 1_500L,
    private val cooldownMs: Long = 5_000L,
    private val restartsBeforeRefetch: Int = 1
) {
    private var windowStartWallMs = -1L
    private var windowStartPositionMs = 0L
    private var windowStartSinkPositionMs = 0L
    private var windowStartBuffers = 0L
    private var lastActionWallMs = Long.MIN_VALUE
    private var lastSampleWallMs = -1L
    private var lastSamplePositionMs = 0L
    private var restartsSinceMediaChange = 0
    private var inCooldown = false

    val restartCount: Int
        get() = restartsSinceMediaChange

    fun onMediaItemChanged(mediaId: String?) {
        restartsSinceMediaChange = 0
        lastActionWallMs = Long.MIN_VALUE
        lastSampleWallMs = -1L
        inCooldown = false
        resetWindow()
    }

    fun sample(snapshot: AudioHealthSnapshot): AudioHealthAction {
        if (!snapshot.playing || !snapshot.ready) {
            resetWindow()
            lastSampleWallMs = -1L
            return AudioHealthAction.Healthy
        }
        if (lastActionWallMs != Long.MIN_VALUE && snapshot.wallMs - lastActionWallMs < cooldownMs) {
            inCooldown = true
            anchor(snapshot)
            rememberSample(snapshot)
            return AudioHealthAction.Healthy
        }
        if (inCooldown) {
            // First sample after the recovery cooldown: start a fresh measurement window.
            inCooldown = false
            anchor(snapshot)
            rememberSample(snapshot)
            return AudioHealthAction.Healthy
        }
        if (!snapshot.crossfading && snapshot.volume < 0.5f) {
            lastActionWallMs = snapshot.wallMs
            inCooldown = true
            anchor(snapshot)
            rememberSample(snapshot)
            return AudioHealthAction.RestoreVolume
        }
        // A seek jumps far ahead of wall time; start a new measurement window.
        if (lastSampleWallMs >= 0L) {
            val wallDelta = snapshot.wallMs - lastSampleWallMs
            val posJump = abs(snapshot.positionMs - lastSamplePositionMs)
            if (wallDelta <= 2_000L && posJump > wallDelta * 2L + 1_000L) {
                anchor(snapshot)
                rememberSample(snapshot)
                return AudioHealthAction.Healthy
            }
        }
        if (windowStartWallMs < 0L ||
            snapshot.positionMs < windowStartPositionMs ||
            snapshot.wallMs < windowStartWallMs
        ) {
            anchor(snapshot)
            rememberSample(snapshot)
            return AudioHealthAction.Healthy
        }
        val elapsed = snapshot.wallMs - windowStartWallMs
        if (elapsed >= stallWindowMs) {
            val positionAdvanced = snapshot.positionMs - windowStartPositionMs
            val buffersAdvanced = snapshot.buffersRendered > windowStartBuffers
            val sinkAdvanced = snapshot.sinkPositionMs > windowStartSinkPositionMs
            if (positionAdvanced >= minPositionAdvanceMs && !(buffersAdvanced && sinkAdvanced)) {
                val position = snapshot.positionMs
                restartsSinceMediaChange++
                val action = if (restartsSinceMediaChange <= restartsBeforeRefetch) {
                    AudioHealthAction.RestartAudio(position)
                } else {
                    AudioHealthAction.RefetchStream(position)
                }
                lastActionWallMs = snapshot.wallMs
                inCooldown = true
                anchor(snapshot)
                rememberSample(snapshot)
                return action
            }
            anchor(snapshot)
        }
        rememberSample(snapshot)
        return AudioHealthAction.Healthy
    }

    private fun anchor(snapshot: AudioHealthSnapshot) {
        windowStartWallMs = snapshot.wallMs
        windowStartPositionMs = snapshot.positionMs
        windowStartSinkPositionMs = snapshot.sinkPositionMs
        windowStartBuffers = snapshot.buffersRendered
    }

    private fun rememberSample(snapshot: AudioHealthSnapshot) {
        lastSampleWallMs = snapshot.wallMs
        lastSamplePositionMs = snapshot.positionMs
    }

    private fun resetWindow() {
        windowStartWallMs = -1L
        windowStartPositionMs = 0L
        windowStartSinkPositionMs = 0L
        windowStartBuffers = 0L
    }
}
