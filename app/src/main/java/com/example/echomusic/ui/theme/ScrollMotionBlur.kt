package com.example.echomusic.ui.theme

import android.animation.ValueAnimator
import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.PowerManager
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.abs

@Immutable
data class MotionCapabilities(
    val animatorsEnabled: Boolean = true,
    val lowRam: Boolean = false,
    val powerSave: Boolean = false
)

/**
 * Reads the system "Remove animations" setting (animator duration scale), low-RAM state
 * and battery saver, and keeps them fresh when the app returns to the foreground or the
 * power saver mode changes.
 */
@Composable
fun rememberMotionCapabilities(): MotionCapabilities {
    val context = LocalContext.current
    val lowRam = remember(context) {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        am?.isLowRamDevice == true
    }
    var animatorsEnabled by remember { mutableStateOf(ValueAnimator.areAnimatorsEnabled()) }
    var powerSave by remember { mutableStateOf(false) }

    LifecycleResumeEffect(Unit) {
        animatorsEnabled = ValueAnimator.areAnimatorsEnabled()
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        powerSave = pm?.isPowerSaveMode == true
        onPauseOrDispose { }
    }

    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                val pm = (c ?: context).getSystemService(Context.POWER_SERVICE) as? PowerManager
                powerSave = pm?.isPowerSaveMode == true
            }
        }
        runCatching {
            ContextCompat.registerReceiver(
                context,
                receiver,
                IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
        }
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }

    return remember(animatorsEnabled, lowRam, powerSave) {
        MotionCapabilities(animatorsEnabled = animatorsEnabled, lowRam = lowRam, powerSave = powerSave)
    }
}

private class ScrollBlurHolder {
    var blur by mutableFloatStateOf(0f)
    var lastRadius = -1f
    var effect: RenderEffect? = null
    var effectApiMissing = false
}

private data class ScrollSample(
    val scrolling: Boolean,
    val index: Int,
    val offset: Int,
    val itemSize: Float
)

/**
 * Subtle motion blur for vertical scrolling lists. Blur starts at 0 at rest, ramps up to
 * [maxBlurDp] when the list scrolls fast and fades back to 0 quickly when scrolling slows
 * or stops. It runs on the list's own render layer (API 31+), so items do not recompose
 * per frame. On older Android versions, low-RAM phones, in battery saver, or when the
 * system "Remove animations" setting is on, this modifier does nothing.
 */
@Composable
fun Modifier.scrollMotionBlur(
    listState: LazyListState,
    maxBlurDp: Float = 2.2f
): Modifier {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return this
    val tokens = LocalSlimTheme.current
    if (!tokens.scrollMotionBlur) return this

    val density = LocalDensity.current
    val maxBlurPx = remember(density, maxBlurDp) { with(density) { maxBlurDp.dp.toPx() } }
    val holder = remember { ScrollBlurHolder() }

    LaunchedEffect(listState, maxBlurPx) {
        var lastPos = 0f
        var lastTime = 0L
        var smoothed = 0f
        var decayJob: Job? = null

        snapshotFlow {
            val info = listState.layoutInfo
            val visible = info.visibleItemsInfo
            val avgSize = if (visible.isEmpty()) {
                160f
            } else {
                var total = 0L
                for (item in visible) total += item.size
                (total.toFloat() / visible.size).coerceAtLeast(1f)
            }
            ScrollSample(
                scrolling = listState.isScrollInProgress,
                index = listState.firstVisibleItemIndex,
                offset = listState.firstVisibleItemScrollOffset,
                itemSize = avgSize
            )
        }
            .distinctUntilChanged()
            .collect { sample ->
                val now = System.nanoTime()
                val pos = sample.index * sample.itemSize + sample.offset
                if (sample.scrolling && lastTime != 0L) {
                    val dtSec = (now - lastTime) / 1_000_000_000f
                    if (dtSec in 0.0004f..0.09f) {
                        val speed = abs(pos - lastPos) / dtSec
                        smoothed = smoothed * 0.30f + speed * 0.70f
                        val norm = ((smoothed - 220f) / 3200f).coerceIn(0f, 1f)
                        val target = norm * maxBlurPx
                        val current = holder.blur
                        holder.blur = if (target > current) target else current + (target - current) * 0.35f
                    }
                }
                lastPos = pos
                lastTime = now
                if (!sample.scrolling) {
                    smoothed = 0f
                    decayJob?.cancel()
                    val start = holder.blur
                    if (start > 0.05f) {
                        decayJob = launch {
                            var startFrame = -1L
                            var done = false
                            while (!done) {
                                withInfiniteAnimationFrameNanos { frame ->
                                    if (startFrame < 0L) startFrame = frame
                                    val f = ((frame - startFrame) / 110_000_000f).coerceIn(0f, 1f)
                                    holder.blur = start * (1f - f) * (1f - f)
                                    if (f >= 1f) done = true
                                }
                            }
                            holder.blur = 0f
                        }
                    }
                }
            }
    }

    return this.graphicsLayer {
        applyScrollBlur(holder)
    }
}

private fun GraphicsLayerScope.applyScrollBlur(holder: ScrollBlurHolder) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    val radius = holder.blur
    if (holder.effectApiMissing) return
    if (radius <= 0.08f) {
        if (holder.effect != null) {
            renderEffect = null
            holder.effect = null
            holder.lastRadius = 0f
        }
        return
    }
    if (abs(radius - holder.lastRadius) > 0.08f) {
        val created: RenderEffect? = runCatching {
            BlurEffect(0f, radius) as RenderEffect
        }.getOrNull()
        if (created == null) {
            holder.effectApiMissing = true
            return
        }
        holder.effect = created
        holder.lastRadius = radius
        renderEffect = created
    }
}
