package com.example.echomusic.service

import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.compose.runtime.Immutable
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

@Immutable
data class AudioReactiveMetrics(
    val intensity: Float = 0f,
    val bass: Float = 0f,
    val bassHit: Float = 0f
)

data class UnsupportedAudioSignal(
    val mediaId: String,
    val timestampMs: Long
)

/**
 * Pure Kotlin dual-stage 4th-order Butterworth sub-bass (~105 Hz) DSP & kick-onset detector.
 * Processes every consecutive PCM sample (zero sub-sampling aliasing) in ~12ms windows so kicks,
 * 808s, and bass drops stay crisp without false triggers from vocals or hi-hats.
 */
internal class BassSpectrumAnalyzer {
    private var sampleRateHz: Int = 44_100

    // Biquad LPF stage 1 & 2 state (4th-order -24 dB/oct @ 105 Hz)
    private var b0 = 0f
    private var b1 = 0f
    private var b2 = 0f
    private var a1 = 0f
    private var a2 = 0f
    private var lp1X1 = 0f
    private var lp1X2 = 0f
    private var lp1Y1 = 0f
    private var lp1Y2 = 0f
    private var lp2X1 = 0f
    private var lp2X2 = 0f
    private var lp2Y1 = 0f
    private var lp2Y2 = 0f

    // Adaptive envelope state per ~12ms window
    private var peakFloor: Float = 0.16f
    private var slowBassAvg: Float = 0.05f
    private var shortBassAvg: Float = 0.02f
    private var prevSubRms: Float = 0f
    private var smoothedIntensity: Float = 0f
    private var smoothedBass: Float = 0f
    private var kickEnvelope: Float = 0f

    // Current accumulating ~12ms analysis window
    private var targetWindowFrames: Int = 529
    private var accumFrames: Int = 0
    private var sumTotalSq: Double = 0.0
    private var sumSubSq: Double = 0.0

    init {
        configure(44_100)
    }

    fun configure(newSampleRateHz: Int) {
        val sr = newSampleRateHz.coerceIn(8_000, 192_000)
        sampleRateHz = sr
        targetWindowFrames = (sr * 12 / 1000).coerceIn(192, 2048)

        val cutoffHz = 105.0.coerceAtMost(sr * 0.22)
        val w0 = 2.0 * PI * cutoffHz / sr
        val cosW0 = cos(w0)
        val sinW0 = sin(w0)
        val alpha = sinW0 / (2.0 * 0.70710678)
        val a0 = 1.0 + alpha
        b0 = ((1.0 - cosW0) * 0.5 / a0).toFloat()
        b1 = ((1.0 - cosW0) / a0).toFloat()
        b2 = b0
        a1 = (-2.0 * cosW0 / a0).toFloat()
        a2 = ((1.0 - alpha) / a0).toFloat()

        resetFilters()
    }

    fun resetFilters() {
        lp1X1 = 0f; lp1X2 = 0f; lp1Y1 = 0f; lp1Y2 = 0f
        lp2X1 = 0f; lp2X2 = 0f; lp2Y1 = 0f; lp2Y2 = 0f
        accumFrames = 0
        sumTotalSq = 0.0
        sumSubSq = 0.0
        prevSubRms = 0f
        smoothedIntensity = 0f
        smoothedBass = 0f
        kickEnvelope = 0f
        shortBassAvg = 0.02f
    }

    fun feedSample(monoSample: Float, onWindowReady: (framesInWindow: Int, metrics: AudioReactiveMetrics) -> Unit) {
        // Biquad stage 1
        val y1 = b0 * monoSample + b1 * lp1X1 + b2 * lp1X2 - a1 * lp1Y1 - a2 * lp1Y2
        lp1X2 = lp1X1; lp1X1 = monoSample
        lp1Y2 = lp1Y1; lp1Y1 = y1

        // Biquad stage 2 (cascaded 4th-order)
        val sub = b0 * y1 + b1 * lp2X1 + b2 * lp2X2 - a1 * lp2Y1 - a2 * lp2Y2
        lp2X2 = lp2X1; lp2X1 = y1
        lp2Y2 = lp2Y1; lp2Y1 = sub

        sumTotalSq += monoSample.toDouble() * monoSample.toDouble()
        sumSubSq += sub.toDouble() * sub.toDouble()
        accumFrames++

        if (accumFrames >= targetWindowFrames) {
            val metrics = finalizeWindow(accumFrames)
            val framesCount = accumFrames
            accumFrames = 0
            sumTotalSq = 0.0
            sumSubSq = 0.0
            onWindowReady(framesCount, metrics)
        }
    }

    fun flushTail(onWindowReady: (framesInWindow: Int, metrics: AudioReactiveMetrics) -> Unit) {
        if (accumFrames >= 32) {
            val metrics = finalizeWindow(accumFrames)
            val framesCount = accumFrames
            accumFrames = 0
            sumTotalSq = 0.0
            sumSubSq = 0.0
            onWindowReady(framesCount, metrics)
        }
    }

    private fun finalizeWindow(frames: Int): AudioReactiveMetrics {
        val rawRms = sqrt((sumTotalSq / frames).toFloat().coerceAtLeast(0f))
        val rawSub = sqrt((sumSubSq / frames).toFloat().coerceAtLeast(0f))

        if (rawRms < 0.002f && rawSub < 0.0012f) {
            prevSubRms = 0f
            shortBassAvg *= 0.85f
            smoothedIntensity *= 0.72f
            smoothedBass *= 0.72f
            kickEnvelope *= 0.65f
            return AudioReactiveMetrics(
                intensity = smoothedIntensity,
                bass = smoothedBass,
                bassHit = kickEnvelope
            )
        }

        // Track full-band dynamic floor for expressive mouth animation
        peakFloor = maxOf(0.11f, peakFloor * 0.9965f)
        if (rawRms > peakFloor) {
            peakFloor += (rawRms - peakFloor) * 0.24f
        }
        val normIntensity = (rawRms / peakFloor).coerceIn(0f, 1.35f).pow(0.72f).coerceIn(0f, 1f)
        smoothedIntensity += (normIntensity - smoothedIntensity) * if (normIntensity > smoothedIntensity) 0.62f else 0.26f

        // Dual timescale EMAs for bass contrast & kick onset detection (~12ms per step)
        shortBassAvg += (rawSub - shortBassAvg) * 0.14f
        slowBassAvg = maxOf(0.028f, slowBassAvg + (rawSub - slowBassAvg) * 0.015f)

        val flux = (rawSub - prevSubRms).coerceAtLeast(0f)
        val jumpOverShort = (rawSub - shortBassAvg * 1.12f).coerceAtLeast(0f)
        val refScale = maxOf(0.042f, slowBassAvg * 0.68f)
        val rawOnset = ((jumpOverShort / refScale) * 0.65f + (flux / (refScale * 0.50f)) * 0.35f)
            .coerceIn(0f, 1.5f)
        val gatedKick = if (rawOnset > 0.18f) {
            ((rawOnset - 0.18f) / 0.88f).coerceIn(0f, 1f).pow(0.72f)
        } else {
            0f
        }
        // Prevent tiny quiet room noise thuds from producing giant shakes
        val amplitudeGate = (rawSub / 0.055f).coerceIn(0.15f, 1f)
        val kickStrike = (gatedKick * amplitudeGate).coerceIn(0f, 1f)
        kickEnvelope = maxOf(kickStrike, kickEnvelope * 0.76f)

        // Heavy sustained bass drop vs quiet verse separation
        val absBass = (rawSub / 0.30f).coerceIn(0f, 1.35f)
        val relBass = (rawSub / maxOf(0.055f, slowBassAvg * 1.15f)).coerceIn(0f, 1.25f)
        val targetBass = (absBass * 0.62f + relBass * 0.38f)
            .coerceIn(0f, 1f)
            .let { if (rawSub < 0.015f) it * (rawSub / 0.015f) else it }
            .pow(1.30f)
            .coerceIn(0f, 1f)

        smoothedBass += (targetBass - smoothedBass) * if (targetBass > smoothedBass) 0.58f else 0.24f
        prevSubRms = rawSub

        return AudioReactiveMetrics(
            intensity = smoothedIntensity.coerceIn(0f, 1f),
            bass = smoothedBass.coerceIn(0f, 1f),
            bassHit = kickEnvelope.coerceIn(0f, 1f)
        )
    }
}

@Singleton
class SharedPlayerHolder @Inject constructor() {
    private val _exoPlayer = MutableStateFlow<ExoPlayer?>(null)
    val exoPlayer: StateFlow<ExoPlayer?> = _exoPlayer.asStateFlow()

    private val _audioMetrics = MutableStateFlow(AudioReactiveMetrics())
    val audioMetrics: StateFlow<AudioReactiveMetrics> = _audioMetrics.asStateFlow()

    private val _unsupportedAudioSignal = MutableStateFlow<UnsupportedAudioSignal?>(null)
    val unsupportedAudioSignal: StateFlow<UnsupportedAudioSignal?> = _unsupportedAudioSignal.asStateFlow()

    private val _playbackError = MutableStateFlow<String?>(null)
    val playbackError: StateFlow<String?> = _playbackError.asStateFlow()

    // Lock-free/lightweight-synchronized 256-slot timeline ring buffer (~3s lookahead at 12ms/slot)
    private val ringLock = Any()
    private val ringCapacity = 256
    private val slotStartPtsUs = LongArray(ringCapacity) { C.TIME_UNSET }
    private val slotEndPtsUs = LongArray(ringCapacity) { C.TIME_UNSET }
    private val slotIntensity = FloatArray(ringCapacity)
    private val slotBass = FloatArray(ringCapacity)
    private val slotBassHit = FloatArray(ringCapacity)
    private var ringWriteCursor = 0
    private var ringCount = 0

    // Hardware AudioSink playhead clock anchor
    @Volatile
    private var pendingInputPtsUs: Long = C.TIME_UNSET
    @Volatile
    private var clockAnchorPtsUs: Long = C.TIME_UNSET
    @Volatile
    private var clockAnchorWallNanos: Long = 0L
    @Volatile
    private var clockPlaybackSpeed: Float = 1f
    @Volatile
    private var lastSampledAtMs: Long = 0L

    internal var nanoClock: () -> Long = { SystemClock.elapsedRealtimeNanos() }

    internal fun pushWindowMetricsForTest(startUs: Long, endUs: Long, metrics: AudioReactiveMetrics) {
        pushRingSlot(startUs, endUs, metrics)
    }

    fun attach(player: ExoPlayer) {
        _exoPlayer.value = player
    }

    fun detach(player: ExoPlayer) {
        if (_exoPlayer.value === player) {
            _exoPlayer.value = null
            clearAudioMetrics()
        }
    }

    fun clearAudioMetrics() {
        synchronized(ringLock) {
            ringCount = 0
            ringWriteCursor = 0
        }
        clockAnchorPtsUs = C.TIME_UNSET
        pendingInputPtsUs = C.TIME_UNSET
        _audioMetrics.value = AudioReactiveMetrics()
    }

    fun beginAudioBuffer(presentationTimeUs: Long) {
        if (presentationTimeUs != C.TIME_UNSET) {
            pendingInputPtsUs = presentationTimeUs
        }
    }

    fun updateAudioClock(positionUs: Long, playbackSpeed: Float) {
        if (positionUs != C.TIME_UNSET && positionUs >= 0L) {
            clockAnchorPtsUs = positionUs
            clockAnchorWallNanos = nanoClock()
            clockPlaybackSpeed = playbackSpeed.coerceIn(0.25f, 4f)
        }
    }

    fun onAudioDiscontinuityOrFlush() {
        synchronized(ringLock) {
            ringCount = 0
            ringWriteCursor = 0
        }
        clockAnchorPtsUs = C.TIME_UNSET
        pendingInputPtsUs = C.TIME_UNSET
        _audioMetrics.value = AudioReactiveMetrics()
    }

    fun notifyUnsupportedAudioTrack(mediaId: String) {
        _unsupportedAudioSignal.value = UnsupportedAudioSignal(
            mediaId = mediaId,
            timestampMs = System.currentTimeMillis()
        )
    }

    fun postPlaybackError(message: String?) {
        _playbackError.value = message
    }

    fun clearPlaybackError() {
        _playbackError.value = null
    }

    /**
     * Samples the pre-analyzed bass/intensity metrics matching the EXACT microsecond currently
     * leaving the AudioSink hardware output, compensating completely for AudioTrack buffering!
     */
    fun sampleSyncedMetrics(): AudioReactiveMetrics {
        val nowNanos = nanoClock()
        val anchorPts = clockAnchorPtsUs
        val result: AudioReactiveMetrics = synchronized(ringLock) {
            if (ringCount == 0) {
                AudioReactiveMetrics()
            } else {
                val newestIdx = (ringWriteCursor - 1 + ringCapacity) % ringCapacity
                val newestEndPts = slotEndPtsUs[newestIdx]
                val targetPtsUs = if (anchorPts != C.TIME_UNSET && clockAnchorWallNanos > 0L) {
                    val elapsedNs = (nowNanos - clockAnchorWallNanos).coerceIn(0L, 250_000_000L)
                    anchorPts + ((elapsedNs / 1000.0) * clockPlaybackSpeed).toLong()
                } else {
                    // Brief startup fallback before AudioTrack reports first position:
                    // delay readback by ~180ms so we never spike ahead of audio start
                    (newestEndPts - 180_000L).coerceAtLeast(0L)
                }

                // Scan backwards from newest buffered slot to locate the exact window heard right now
                var matchIdx = -1
                var bestOlderIdx = -1
                var minAfterDistUs = Long.MAX_VALUE
                var bestAfterIdx = -1

                val steps = minOf(ringCount, ringCapacity)
                for (i in 0 until steps) {
                    val idx = (ringWriteCursor - 1 - i + ringCapacity) % ringCapacity
                    val start = slotStartPtsUs[idx]
                    val end = slotEndPtsUs[idx]
                    if (start == C.TIME_UNSET || end == C.TIME_UNSET) continue

                    if (targetPtsUs in start..end) {
                        matchIdx = idx
                        break
                    }
                    if (end < targetPtsUs) {
                        // Since we scan backwards in monotonic PTS order, first end < target is closest older slot
                        bestOlderIdx = idx
                        break
                    }
                    val dist = start - targetPtsUs
                    if (dist in 1L until minAfterDistUs) {
                        minAfterDistUs = dist
                        bestAfterIdx = idx
                    }
                }

                when {
                    matchIdx >= 0 -> AudioReactiveMetrics(
                        intensity = slotIntensity[matchIdx],
                        bass = slotBass[matchIdx],
                        bassHit = slotBassHit[matchIdx]
                    )
                    bestOlderIdx >= 0 -> {
                        val gapUs = targetPtsUs - slotEndPtsUs[bestOlderIdx]
                        if (gapUs <= 90_000L) {
                            AudioReactiveMetrics(
                                intensity = slotIntensity[bestOlderIdx],
                                bass = slotBass[bestOlderIdx],
                                bassHit = slotBassHit[bestOlderIdx]
                            )
                        } else {
                            // Past end of buffered audio (track ending/underrun) -> smooth decay
                            val decay = (1f - (gapUs - 90_000L) / 180_000f).coerceIn(0f, 1f)
                            AudioReactiveMetrics(
                                intensity = slotIntensity[bestOlderIdx] * decay,
                                bass = slotBass[bestOlderIdx] * decay,
                                bassHit = slotBassHit[bestOlderIdx] * decay
                            )
                        }
                    }
                    bestAfterIdx >= 0 && minAfterDistUs <= 80_000L -> {
                        val fade = (1f - minAfterDistUs / 80_000f).coerceIn(0f, 1f)
                        AudioReactiveMetrics(
                            intensity = slotIntensity[bestAfterIdx] * fade,
                            bass = slotBass[bestAfterIdx] * fade,
                            bassHit = slotBassHit[bestAfterIdx] * fade
                        )
                    }
                    else -> AudioReactiveMetrics()
                }
            }
        }

        val nowMs = nowNanos / 1_000_000L
        if (nowMs - lastSampledAtMs >= 16L) {
            lastSampledAtMs = nowMs
            _audioMetrics.value = result
        }
        return result
    }

    private fun pushRingSlot(startUs: Long, endUs: Long, metrics: AudioReactiveMetrics) {
        synchronized(ringLock) {
            // Detect backward PTS jump (implicit seek without flush) and clear stale future slots
            if (ringCount > 0) {
                val prevIdx = (ringWriteCursor - 1 + ringCapacity) % ringCapacity
                val prevStart = slotStartPtsUs[prevIdx]
                if (prevStart != C.TIME_UNSET && startUs + 120_000L < prevStart) {
                    ringCount = 0
                    ringWriteCursor = 0
                }
            }
            val idx = ringWriteCursor
            slotStartPtsUs[idx] = startUs
            slotEndPtsUs[idx] = endUs
            slotIntensity[idx] = metrics.intensity
            slotBass[idx] = metrics.bass
            slotBassHit[idx] = metrics.bassHit
            ringWriteCursor = (idx + 1) % ringCapacity
            if (ringCount < ringCapacity) ringCount++
        }
    }

    @OptIn(UnstableApi::class)
    fun createAudioBufferSink(): TeeAudioProcessor.AudioBufferSink = PcmMetricsSink()

    @OptIn(UnstableApi::class)
    private inner class PcmMetricsSink : TeeAudioProcessor.AudioBufferSink {
        @Volatile
        private var sampleRateHz: Int = 44_100
        @Volatile
        private var channelCount: Int = 2
        @Volatile
        private var encoding: Int = C.ENCODING_PCM_16BIT

        private val analyzer = BassSpectrumAnalyzer()
        private var lastAssignedBufferPtsUs: Long = C.TIME_UNSET
        private var streamCursorPtsUs: Long = 0L

        override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
            this.sampleRateHz = sampleRateHz.coerceAtLeast(8_000)
            this.channelCount = channelCount.coerceAtLeast(1)
            this.encoding = encoding
            analyzer.configure(this.sampleRateHz)
            lastAssignedBufferPtsUs = C.TIME_UNSET
            streamCursorPtsUs = 0L
        }

        override fun handleBuffer(buffer: ByteBuffer) {
            val dup = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
            val remaining = dup.remaining()
            if (remaining <= 0) return

            val sr = sampleRateHz.coerceAtLeast(8_000)
            val ch = channelCount.coerceAtLeast(1)
            val bytesPerSample = when (encoding) {
                C.ENCODING_PCM_FLOAT, C.ENCODING_PCM_32BIT -> 4
                C.ENCODING_PCM_24BIT -> 3
                C.ENCODING_PCM_8BIT -> 1
                else -> 2
            }
            val frameBytes = (bytesPerSample * ch).coerceAtLeast(1)
            val totalFrames = remaining / frameBytes
            if (totalFrames <= 0) return

            val incomingPts = pendingInputPtsUs
            if (incomingPts != C.TIME_UNSET && abs(incomingPts - lastAssignedBufferPtsUs) > 250L) {
                // Snap cursor cleanly to ExoPlayer's authoritative presentation timestamp for this buffer
                if (lastAssignedBufferPtsUs != C.TIME_UNSET && incomingPts + 120_000L < streamCursorPtsUs) {
                    analyzer.resetFilters()
                }
                streamCursorPtsUs = incomingPts
                lastAssignedBufferPtsUs = incomingPts
            }

            val basePos = dup.position()
            for (frame in 0 until totalFrames) {
                val byteIdx = basePos + frame * frameBytes
                val mono = readMonoMixSample(dup, byteIdx, ch, bytesPerSample)
                analyzer.feedSample(mono) { winFrames, metrics ->
                    val winDurationUs = (winFrames * 1_000_000L) / sr
                    val startUs = streamCursorPtsUs
                    val endUs = startUs + winDurationUs
                    streamCursorPtsUs = endUs
                    pushRingSlot(startUs, endUs, metrics)
                }
            }
            // Also refresh StateFlow if no visual component is currently polling
            sampleSyncedMetrics()
        }

        private fun readMonoMixSample(
            buf: ByteBuffer,
            offset: Int,
            channels: Int,
            bytesPerSample: Int
        ): Float {
            if (channels == 1) {
                return readChannelSample(buf, offset)
            }
            val left = readChannelSample(buf, offset)
            val right = readChannelSample(buf, offset + bytesPerSample)
            return (left + right) * 0.5f
        }

        private fun readChannelSample(buf: ByteBuffer, offset: Int): Float {
            return when (encoding) {
                C.ENCODING_PCM_FLOAT -> buf.getFloat(offset).coerceIn(-1f, 1f)
                C.ENCODING_PCM_32BIT -> (buf.getInt(offset) / 2147483648f).coerceIn(-1f, 1f)
                C.ENCODING_PCM_24BIT -> {
                    val b0 = buf.get(offset).toInt() and 0xFF
                    val b1 = buf.get(offset + 1).toInt() and 0xFF
                    val b2 = buf.get(offset + 2).toInt()
                    val v = (b2 shl 16) or (b1 shl 8) or b0
                    (v / 8388608f).coerceIn(-1f, 1f)
                }
                C.ENCODING_PCM_8BIT -> ((buf.get(offset).toInt() and 0xFF) - 128) / 128f
                else -> (buf.getShort(offset) / 32768f).coerceIn(-1f, 1f)
            }
        }
    }
}
