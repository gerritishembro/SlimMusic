package com.example

import com.example.echomusic.service.AudioHealthAction
import com.example.echomusic.service.AudioHealthMonitor
import com.example.echomusic.service.AudioHealthSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioHealthMonitorTest {

    private fun snap(
        wallMs: Long,
        positionMs: Long,
        sinkPositionMs: Long = positionMs,
        buffers: Long = wallMs / 100L,
        volume: Float = 1f,
        crossfading: Boolean = false,
        playing: Boolean = true,
        ready: Boolean = true
    ) = AudioHealthSnapshot(
        wallMs = wallMs,
        positionMs = positionMs,
        sinkPositionMs = sinkPositionMs,
        buffersRendered = buffers,
        volume = volume,
        crossfading = crossfading,
        playing = playing,
        ready = ready
    )

    @Test
    fun `healthy playback renders audio and keeps position moving`() {
        val monitor = AudioHealthMonitor()
        monitor.onMediaItemChanged("song")
        var t = 0L
        var p = 0L
        repeat(12) {
            val action = monitor.sample(snap(t, p))
            assertEquals(AudioHealthAction.Healthy, action)
            t += 1_000L
            p += 1_000L
        }
    }

    @Test
    fun `position advancing without audio rendering triggers a pipeline restart`() {
        val monitor = AudioHealthMonitor()
        monitor.onMediaItemChanged("song")
        assertEquals(AudioHealthAction.Healthy, monitor.sample(snap(0, 0, sinkPositionMs = 0, buffers = 10)))
        // Position moves, but no PCM buffers and no sink playhead movement.
        assertEquals(AudioHealthAction.Healthy, monitor.sample(snap(1_000, 1_000, sinkPositionMs = 0, buffers = 10)))
        val action = monitor.sample(snap(2_600, 2_600, sinkPositionMs = 0, buffers = 10))
        assertEquals(AudioHealthAction.RestartAudio(2_600L), action)
    }

    @Test
    fun `a second stall on the same item asks for a fresh stream`() {
        val monitor = AudioHealthMonitor()
        monitor.onMediaItemChanged("song")
        monitor.sample(snap(0, 0, sinkPositionMs = 0, buffers = 10))
        val first = monitor.sample(snap(3_000, 3_000, sinkPositionMs = 0, buffers = 10))
        assertTrue(first is AudioHealthAction.RestartAudio)

        // After the cooldown the restarted pipeline still renders nothing.
        monitor.sample(snap(8_500, 8_500, sinkPositionMs = 0, buffers = 10))
        val second = monitor.sample(snap(11_100, 11_100, sinkPositionMs = 0, buffers = 10))
        assertEquals(AudioHealthAction.RefetchStream(11_100L), second)
        assertEquals(2, monitor.restartCount)
    }

    @Test
    fun `media item change resets the restart counter`() {
        val monitor = AudioHealthMonitor()
        monitor.onMediaItemChanged("a")
        monitor.sample(snap(0, 0, sinkPositionMs = 0, buffers = 10))
        assertTrue(monitor.sample(snap(3_000, 3_000, sinkPositionMs = 0, buffers = 10)) is AudioHealthAction.RestartAudio)

        monitor.onMediaItemChanged("b")
        monitor.sample(snap(20_000, 0, sinkPositionMs = 0, buffers = 10))
        val action = monitor.sample(snap(23_000, 3_000, sinkPositionMs = 0, buffers = 10))
        assertTrue(action is AudioHealthAction.RestartAudio)
    }

    @Test
    fun `zero volume outside crossfade restores volume`() {
        val monitor = AudioHealthMonitor()
        monitor.onMediaItemChanged("song")
        assertEquals(
            AudioHealthAction.RestoreVolume,
            monitor.sample(snap(0, 0, volume = 0f))
        )
    }

    @Test
    fun `volume during crossfade is not touched`() {
        val monitor = AudioHealthMonitor()
        monitor.onMediaItemChanged("song")
        var t = 0L
        var p = 0L
        repeat(5) {
            assertEquals(
                AudioHealthAction.Healthy,
                monitor.sample(snap(t, p, volume = 0f, crossfading = true))
            )
            t += 1_000L
            p += 1_000L
        }
    }

    @Test
    fun `paused or buffering playback never triggers recovery`() {
        val monitor = AudioHealthMonitor()
        monitor.onMediaItemChanged("song")
        monitor.sample(snap(0, 0, sinkPositionMs = 0, buffers = 0, playing = false))
        assertEquals(
            AudioHealthAction.Healthy,
            monitor.sample(snap(5_000, 5_000, sinkPositionMs = 0, buffers = 0, playing = false))
        )
        monitor.sample(snap(6_000, 0, sinkPositionMs = 0, buffers = 0, ready = false))
        assertEquals(
            AudioHealthAction.Healthy,
            monitor.sample(snap(10_000, 0, sinkPositionMs = 0, buffers = 0, ready = false))
        )
    }

    @Test
    fun `stalled position with no audio is not treated as silent playback`() {
        val monitor = AudioHealthMonitor()
        monitor.onMediaItemChanged("song")
        monitor.sample(snap(0, 1_000, sinkPositionMs = 1_000, buffers = 20))
        val action = monitor.sample(snap(5_000, 1_000, sinkPositionMs = 1_000, buffers = 20))
        assertEquals(AudioHealthAction.Healthy, action)
    }

    @Test
    fun `seek does not look like an audio stall`() {
        val monitor = AudioHealthMonitor()
        monitor.onMediaItemChanged("song")
        monitor.sample(snap(0, 0, sinkPositionMs = 0, buffers = 10))
        // User seeks forward 30s; sink restarts at the new position.
        assertEquals(
            AudioHealthAction.Healthy,
            monitor.sample(snap(500, 30_000, sinkPositionMs = 30_000, buffers = 12))
        )
        assertEquals(
            AudioHealthAction.Healthy,
            monitor.sample(snap(3_100, 32_600, sinkPositionMs = 32_600, buffers = 60))
        )
    }
}
