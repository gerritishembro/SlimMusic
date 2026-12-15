package com.example.echomusic.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.echomusic.domain.model.Song
import com.example.echomusic.service.AudioReactiveMetrics
import com.example.echomusic.ui.theme.CadenceMotion
import com.example.echomusic.ui.theme.HairlineBorder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

enum class MascotMood(val badgeLabel: String) {
    IDLE("Chill"),
    HAPPY("Vibing"),
    SAD("In Feels"),
    HYPE("Hype"),
    CHILL("Lofi"),
    LOVE("In Love")
}

fun classifySongMood(song: Song?, isPlaying: Boolean): MascotMood {
    if (song == null) return if (isPlaying) MascotMood.HAPPY else MascotMood.IDLE
    val hay = "${song.title} ${song.artist} ${song.album}".lowercase()
    return when {
        SAD_KEYWORDS.any { it in hay } -> MascotMood.SAD
        LOVE_KEYWORDS.any { it in hay } -> MascotMood.LOVE
        HYPE_KEYWORDS.any { it in hay } -> MascotMood.HYPE
        CHILL_KEYWORDS.any { it in hay } -> MascotMood.CHILL
        isPlaying -> MascotMood.HAPPY
        else -> MascotMood.IDLE
    }
}

private val SAD_KEYWORDS = listOf(
    "sad", "verdriet", "cry", "tears", "traan", "broken", "heartbreak", "lonely", "eenzaam",
    "miss you", "missen", "pain", "pijn", "grief", "sorrow", "hurt", "sorry", "goodbye",
    "afscheid", "alone", "depress", "melancholy", "heartache", "crying", "blues"
)

private val LOVE_KEYWORDS = listOf(
    "love", "liefde", "romance", "romantic", "kiss", "zoen", "crush", "heart", "hart",
    "darling", "forever", "schat", "hou van", "sweetheart", "valentine", "adore"
)

private val HYPE_KEYWORDS = listOf(
    "phonk", "hardstyle", "bass", "remix", "club", "party", "feest", "hype", "rage",
    "drill", "trap", "metal", "workout", "gym", "techno", "rave", "dubstep", "hyper",
    "turbo", "banger", "brazilian"
)

private val CHILL_KEYWORDS = listOf(
    "chill", "lofi", "lo-fi", "sleep", "slaap", "calm", "rustig", "ambient", "rain",
    "regen", "night", "nacht", "study", "acoustic", "akoestisch", "piano", "jazz",
    "soft", "dream", "droom", "slowed", "reverb"
)

/**
 * Non-recomposing pointer state holder read directly inside 60fps withFrameNanos loops
 * so dragging or scrolling lists never triggers root Compose recomposition.
 */
@Stable
class PointerFocusHolder {
    @Volatile
    var offset: Offset? = null
    @Volatile
    var lastInteractionElapsedNanos: Long = System.nanoTime()

    fun recordPointer(pos: Offset) {
        offset = pos
        lastInteractionElapsedNanos = System.nanoTime()
    }

    fun recordActivity() {
        lastInteractionElapsedNanos = System.nanoTime()
    }
}

val LocalPointerFocusHolder = compositionLocalOf { PointerFocusHolder() }
val LocalMascotIsPlaying = compositionLocalOf { false }
val LocalAudioReactiveMetrics = compositionLocalOf { AudioReactiveMetrics() }
val LocalAudioMetricsSampler = compositionLocalOf<() -> AudioReactiveMetrics> { { AudioReactiveMetrics() } }
val LocalMascotMood = compositionLocalOf { MascotMood.IDLE }
val LocalBenSearchTrigger = compositionLocalOf<(() -> Unit)?> { null }
val LocalBenHomeCenterReporter = compositionLocalOf<(Offset) -> Unit> { {} }
val LocalHideInlineBen = compositionLocalOf { false }

private class MascotParticle(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var age: Float,
    val maxAge: Float,
    val sizePx: Float,
    val isNote: Boolean,
    val tintSecondary: Boolean
)

/**
 * 60fps interactive Ben mascot Canvas scaling smoothly from 40dp (dock/roaming) up to 220dp
 * (fullscreen dance stage) with live audio bass/intensity physics, walking stride, eye tracking,
 * blink cycles, mood expressions, and particle bursts.
 */
@Composable
fun BenMascotCanvas(
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    isPlaying: Boolean = LocalMascotIsPlaying.current,
    audioMetricsSampler: () -> AudioReactiveMetrics = LocalAudioMetricsSampler.current,
    mood: MascotMood = LocalMascotMood.current,
    happyBurstKey: Int = 0,
    walkSpeed: Float = 0f,
    walkFacingX: Float = 0f,
    isFullscreenDance: Boolean = false,
    overrideLookOffset: Offset? = null,
    onCenterPositioned: ((Offset) -> Unit)? = null
) {
    val pointerHolder = LocalPointerFocusHolder.current
    var mascotCenterInRoot by remember { mutableStateOf<Offset?>(null) }

    val latestIsPlaying by rememberUpdatedState(isPlaying)
    val latestAudioSampler by rememberUpdatedState(audioMetricsSampler)
    val latestMood by rememberUpdatedState(mood)
    val latestWalkSpeed by rememberUpdatedState(walkSpeed)
    val latestWalkFacingX by rememberUpdatedState(walkFacingX)
    val latestOverrideLook by rememberUpdatedState(overrideLookOffset)

    var dancePhase by remember { mutableFloatStateOf(0f) }
    var walkPhase by remember { mutableFloatStateOf(0f) }
    var danceEnergy by remember { mutableFloatStateOf(0f) }
    var happyTimer by remember { mutableFloatStateOf(0f) }
    var blinkCooldown by remember { mutableFloatStateOf(2.4f) }
    var blinkProgress by remember { mutableFloatStateOf(0f) }
    var isBlinkingNow by remember { mutableStateOf(false) }
    var lookOffset by remember { mutableStateOf(Offset.Zero) }
    var headOffset by remember { mutableStateOf(Offset.Zero) }
    var tapLeanImpulse by remember { mutableFloatStateOf(0f) }
    var lastSeenTap by remember { mutableStateOf<Offset?>(null) }
    var shinePhase by remember { mutableFloatStateOf(0f) }
    var tearPhase by remember { mutableFloatStateOf(0f) }
    var smoothIntensity by remember { mutableFloatStateOf(0f) }
    var smoothBass by remember { mutableFloatStateOf(0f) }
    var kickEnvelope by remember { mutableFloatStateOf(0f) }
    var prevRawBassHit by remember { mutableFloatStateOf(0f) }
    var kickImpulseDirX by remember { mutableFloatStateOf(1f) }
    var kickRippleAge by remember { mutableFloatStateOf(1f) }
    var bassShakePhase by remember { mutableFloatStateOf(0f) }
    var frameTick by remember { mutableLongStateOf(0L) }
    var emitAccumulator by remember { mutableFloatStateOf(0f) }
    val particles = remember { mutableStateListOf<MascotParticle>() }

    LaunchedEffect(happyBurstKey) {
        if (happyBurstKey > 0) {
            happyTimer = 0.72f
            repeat(12) { idx ->
                val angle = (idx / 12f) * (2f * PI.toFloat()) + Random.nextFloat() * 0.35f
                val speed = 36f + Random.nextFloat() * 48f
                particles.add(
                    MascotParticle(
                        x = 0.5f,
                        y = 0.42f,
                        vx = cos(angle) * speed,
                        vy = sin(angle) * speed - 26f,
                        age = 0f,
                        maxAge = 0.75f + Random.nextFloat() * 0.35f,
                        sizePx = 2.5f + Random.nextFloat() * 2.0f,
                        isNote = idx % 3 == 0,
                        tintSecondary = idx % 2 == 0
                    )
                )
            }
        }
    }

    LaunchedEffect(Unit) {
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                val dt = if (lastNanos == 0L) 0.016f
                else ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                lastNanos = frameNanos

                val playing = latestIsPlaying
                val metrics = if (playing) latestAudioSampler() else AudioReactiveMetrics()
                val activeMood = latestMood
                val wSpeed = latestWalkSpeed.coerceIn(0f, 3f)

                val targetEnergy = if (playing) 1f else 0f
                danceEnergy += (targetEnergy - danceEnergy) * (dt * 7.5f).coerceAtMost(1f)
                val tempoScale = when (activeMood) {
                    MascotMood.SAD -> 0.55f
                    MascotMood.CHILL -> 0.72f
                    MascotMood.HYPE -> 1.35f
                    else -> 1.0f
                }
                if (danceEnergy > 0.01f) {
                    dancePhase = (dancePhase + dt * 8.4f * tempoScale) % (4f * PI.toFloat())
                }
                if (wSpeed > 0.03f) {
                    walkPhase = (walkPhase + dt * (9.5f + wSpeed * 5.5f)) % (4f * PI.toFloat())
                }
                if (happyTimer > 0f) {
                    happyTimer = (happyTimer - dt).coerceAtLeast(0f)
                }

                val targetIntensity = if (playing) metrics.intensity.coerceIn(0f, 1f) else 0f
                val targetBass = if (playing) metrics.bass.coerceIn(0f, 1f) else 0f
                val targetBassHit = if (playing) metrics.bassHit.coerceIn(0f, 1f) else 0f

                val intRate = if (targetIntensity > smoothIntensity) 36f else 15f
                val bassRate = if (targetBass > smoothBass) 38f else 13f
                smoothIntensity += (targetIntensity - smoothIntensity) * (dt * intRate).coerceAtMost(1f)
                smoothBass += (targetBass - smoothBass) * (dt * bassRate).coerceAtMost(1f)

                if (targetBassHit > kickEnvelope) {
                    if (targetBassHit - prevRawBassHit > 0.14f && targetBassHit > 0.34f) {
                        kickImpulseDirX = if (kickImpulseDirX >= 0f) -1f else 1f
                        if (kickRippleAge >= 0.45f) {
                            kickRippleAge = 0f
                        }
                    }
                    kickEnvelope = targetBassHit
                } else {
                    kickEnvelope = (kickEnvelope - dt * 6.8f).coerceAtLeast(0f)
                }
                prevRawBassHit = targetBassHit
                if (kickRippleAge < 1f) {
                    kickRippleAge = (kickRippleAge + dt * 3.4f).coerceAtMost(1f)
                }
                bassShakePhase = (bassShakePhase + dt * 92f) % (4f * PI.toFloat())

                shinePhase = (shinePhase + dt * 0.42f) % 1f
                if (activeMood == MascotMood.SAD) {
                    tearPhase = (tearPhase + dt * 0.65f) % 1f
                }

                if (!isBlinkingNow) {
                    blinkCooldown -= dt
                    if (blinkCooldown <= 0f) {
                        isBlinkingNow = true
                        blinkProgress = 0f
                    }
                } else {
                    blinkProgress += dt / 0.18f
                    if (blinkProgress >= 1f) {
                        isBlinkingNow = false
                        blinkProgress = 0f
                        blinkCooldown = 2.4f + Random.nextFloat() * 2.6f
                    }
                }

                val ptr = pointerHolder.offset
                if (ptr != null && ptr != lastSeenTap) {
                    lastSeenTap = ptr
                    tapLeanImpulse = 1f
                }
                if (tapLeanImpulse > 0f) {
                    tapLeanImpulse = (tapLeanImpulse - dt * 1.45f).coerceAtLeast(0f)
                }

                val forcedLook = latestOverrideLook
                val center = mascotCenterInRoot
                val targetLook = when {
                    forcedLook != null -> Offset(
                        forcedLook.x.coerceIn(-1f, 1f),
                        forcedLook.y.coerceIn(-1f, 1f)
                    )
                    wSpeed > 0.08f -> Offset(latestWalkFacingX.coerceIn(-1f, 1f) * 0.85f, 0.1f)
                    center != null && ptr != null -> {
                        val dx = ptr.x - center.x
                        val dy = ptr.y - center.y
                        val dist = hypot(dx, dy).coerceAtLeast(1f)
                        val strength = (dist / 220f).coerceIn(0f, 1f)
                        Offset((dx / dist) * strength, (dy / dist) * strength)
                    }
                    else -> Offset.Zero
                }
                val eyeSpeed = (dt * 12f).coerceAtMost(1f)
                lookOffset = Offset(
                    x = lookOffset.x + (targetLook.x - lookOffset.x) * eyeSpeed,
                    y = lookOffset.y + (targetLook.y - lookOffset.y) * eyeSpeed
                )

                val leanTarget = Offset(
                    x = targetLook.x * (0.35f + 0.65f * tapLeanImpulse),
                    y = targetLook.y * (0.35f + 0.65f * tapLeanImpulse)
                )
                val headSpeed = (dt * 7.5f).coerceAtMost(1f)
                headOffset = Offset(
                    x = headOffset.x + (leanTarget.x - headOffset.x) * headSpeed,
                    y = headOffset.y + (leanTarget.y - headOffset.y) * headSpeed
                )

                if (playing) {
                    val emitInterval = (0.28f - smoothBass * 0.14f).coerceIn(0.11f, 0.30f)
                    emitAccumulator += dt
                    if (emitAccumulator >= emitInterval) {
                        emitAccumulator = 0f
                        particles.add(
                            MascotParticle(
                                x = 0.25f + Random.nextFloat() * 0.5f,
                                y = 0.20f,
                                vx = (Random.nextFloat() - 0.5f) * (32f + smoothBass * 28f),
                                vy = -(22f + Random.nextFloat() * 24f + smoothBass * 14f),
                                age = 0f,
                                maxAge = 0.72f + Random.nextFloat() * 0.28f,
                                sizePx = 2.0f + Random.nextFloat() * 1.7f,
                                isNote = Random.nextFloat() < 0.48f,
                                tintSecondary = Random.nextBoolean()
                            )
                        )
                    }
                    if (targetBassHit > 0.55f && particles.size < 22) {
                        particles.add(
                            MascotParticle(
                                x = if (Random.nextBoolean()) 0.2f else 0.8f,
                                y = 0.45f,
                                vx = (Random.nextFloat() - 0.5f) * 58f,
                                vy = -18f - Random.nextFloat() * 24f,
                                age = 0f,
                                maxAge = 0.52f,
                                sizePx = 2.4f + Random.nextFloat() * 1.6f,
                                isNote = false,
                                tintSecondary = true
                            )
                        )
                    }
                } else {
                    emitAccumulator = 0f
                }

                if (particles.isNotEmpty()) {
                    val iter = particles.listIterator()
                    while (iter.hasNext()) {
                        val p = iter.next()
                        p.age += dt
                        if (p.age >= p.maxAge) {
                            iter.remove()
                        } else {
                            p.vy -= 8f * dt
                        }
                    }
                    while (particles.size > 28) {
                        particles.removeAt(0)
                    }
                }

                frameTick = frameNanos
            }
        }
    }

    Canvas(
        modifier = modifier
            .size(size)
            .graphicsLayer { clip = false }
            .onGloballyPositioned { coords ->
                val center = coords.boundsInRoot().center
                mascotCenterInRoot = center
                onCenterPositioned?.invoke(center)
            }
    ) {
        val tickRead = frameTick
        if (tickRead < 0L) return@Canvas

        val w = this.size.width
        val h = this.size.height
        val s = (w / 40.dp.toPx()).coerceAtLeast(0.5f)
        fun u(dpVal: Float): Float = dpVal.dp.toPx() * s

        val activeMood = latestMood
        val moodAccent = when (activeMood) {
            MascotMood.SAD -> lerp(accentColor, Color(0xFF5FA8FF), 0.55f)
            MascotMood.LOVE -> lerp(accentColor, Color(0xFFFF5C93), 0.45f)
            MascotMood.HYPE -> lerp(accentColor, Color(0xFFFF8F3F), 0.35f)
            MascotMood.CHILL -> lerp(accentColor, Color(0xFF5CE1E6), 0.35f)
            else -> accentColor
        }

        val wSpeed = latestWalkSpeed.coerceIn(0f, 3f)
        val walkBlend = (wSpeed * 1.5f).coerceIn(0f, 1f)

        val heavyBass = ((smoothBass - 0.16f) / 0.84f).coerceIn(0f, 1f)
        val rumbleMagnitude = heavyBass * heavyBass * u(3.1f) * danceEnergy
        val kickSnapMagnitude = kickEnvelope * kickEnvelope * u(3.6f) * danceEnergy
        val bassShakeX = (sin(bassShakePhase) * rumbleMagnitude) +
            (kickImpulseDirX * cos(bassShakePhase * 0.65f) * kickSnapMagnitude)
        val bassShakeY = (cos(bassShakePhase * 1.37f) * (rumbleMagnitude * 0.55f)) +
            (kickEnvelope * u(2.4f) * danceEnergy)
        val leanX = headOffset.x * u(3.4f)
        val leanY = headOffset.y * u(2.6f)

        val bounceScale = when (activeMood) {
            MascotMood.SAD -> 0.45f
            MascotMood.CHILL -> 0.65f
            MascotMood.HYPE -> 1.25f
            else -> 1.0f
        }
        val walkHopPx = if (walkBlend > 0.02f) -abs(sin(walkPhase)) * u(2.4f) * walkBlend else 0f
        val bobOffsetPx = -sin(dancePhase) * u(1.9f) * danceEnergy * bounceScale + walkHopPx -
            (if (happyTimer > 0f) sin((happyTimer / 0.72f) * PI.toFloat()) * u(4.2f) else 0f)
        val walkTilt = latestWalkFacingX.coerceIn(-1f, 1f) * 8f * walkBlend +
            sin(walkPhase * 0.5f) * 4.5f * walkBlend
        val tiltDeg = (sin(dancePhase * 0.5f) * 5.5f * danceEnergy * bounceScale) +
            (headOffset.x * 5.5f) +
            (kickImpulseDirX * kickEnvelope * 7.5f * danceEnergy) +
            walkTilt
        val bassPunch = 1f + (kickEnvelope * 0.16f * danceEnergy) + (heavyBass * 0.04f * danceEnergy)
        val squash = (cos(dancePhase) * 0.04f + kickEnvelope * 0.11f) * danceEnergy

        // 1. Unclipped floating music & sparkle particles around mascot
        for (p in particles) {
            val progress = (p.age / p.maxAge).coerceIn(0f, 1f)
            val alpha = (1f - progress).coerceIn(0f, 1f)
            val px = p.x * w + p.vx * p.age * s
            val py = (p.y * h + p.vy * p.age * s).coerceAtLeast(-u(16f))
            val pColor = (if (p.tintSecondary) Color.White else moodAccent).copy(alpha = alpha * 0.92f)
            if (p.isNote) {
                val r = u(p.sizePx) * 0.52f
                drawCircle(color = pColor, radius = r, center = Offset(px, py))
                drawLine(
                    color = pColor,
                    start = Offset(px + r * 0.7f, py),
                    end = Offset(px + r * 0.7f, py - r * 2.3f),
                    strokeWidth = u(1.2f),
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = pColor,
                    start = Offset(px + r * 0.7f, py - r * 2.3f),
                    end = Offset(px + r * 1.8f, py - r * 1.8f),
                    strokeWidth = u(1.2f),
                    cap = StrokeCap.Round
                )
            } else {
                val sq = u(p.sizePx)
                drawRoundRect(
                    color = pColor,
                    topLeft = Offset(px - sq * 0.5f, py - sq * 0.5f),
                    size = Size(sq, sq),
                    cornerRadius = CornerRadius(sq * 0.25f, sq * 0.25f)
                )
            }
        }

        // 2. Square mascot body reacting to bass shake, walking, tap lean, gloss & mood
        // Keep the body itself vertically centered in the canvas; the antenna on top is extra
        // decoration, so offsetting the body for it made Ben look lower than the surrounding bar.
        val bodyCenterPivot = Offset(w * 0.5f + leanX + bassShakeX, h * 0.5f + bobOffsetPx + leanY + bassShakeY)
        rotate(degrees = tiltDeg, pivot = bodyCenterPivot) {
            val bodyW = w * 0.68f * (1f + squash) * bassPunch
            val bodyH = h * 0.62f * (1f - squash) * bassPunch
            val bodyLeft = (w - bodyW) * 0.5f + leanX + bassShakeX
            val bodyTop = h * 0.19f + bobOffsetPx + leanY + bassShakeY + (h * 0.62f - bodyH)

            // Top bouncing antenna stem + glowing bulb
            val antBaseX = bodyLeft + bodyW * 0.5f
            val antX = antBaseX + sin(dancePhase * 0.5f) * u(1.6f) * danceEnergy + headOffset.x * u(1.8f)
            val antTopY = bodyTop - u(4.4f)
            drawLine(
                color = moodAccent,
                start = Offset(antBaseX, bodyTop),
                end = Offset(antX, antTopY + u(1.4f)),
                strokeWidth = u(1.5f),
                cap = StrokeCap.Round
            )
            drawCircle(
                color = moodAccent,
                radius = u(2.0f + kickEnvelope * 0.9f),
                center = Offset(antX, antTopY)
            )

            // Bass kick shockwave ring + soft aura halo scaling cleanly with actual bass
            if (kickRippleAge < 0.98f && danceEnergy > 0.1f) {
                val rippleEase = 1f - (1f - kickRippleAge) * (1f - kickRippleAge)
                val ringCenter = Offset(bodyLeft + bodyW * 0.5f, bodyTop + bodyH * 0.5f)
                val ringRadius = w * (0.34f + rippleEase * 0.34f)
                val ringAlpha = (1f - rippleEase) * 0.42f * danceEnergy
                drawCircle(
                    color = moodAccent.copy(alpha = ringAlpha),
                    radius = ringRadius,
                    center = ringCenter,
                    style = Stroke(width = u(1.6f * (1f - rippleEase * 0.5f)))
                )
            }
            if (danceEnergy > 0.05f || happyTimer > 0f) {
                val auraStrength = maxOf(danceEnergy * (0.28f + 0.52f * smoothBass + 0.38f * kickEnvelope), happyTimer)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            moodAccent.copy(alpha = (0.36f * auraStrength).coerceIn(0f, 0.55f)),
                            Color.Transparent
                        ),
                        center = Offset(bodyLeft + bodyW * 0.5f, bodyTop + bodyH * 0.5f),
                        radius = w * (0.54f + smoothBass * 0.14f + kickEnvelope * 0.10f)
                    ),
                    radius = w * (0.54f + smoothBass * 0.14f + kickEnvelope * 0.10f),
                    center = Offset(bodyLeft + bodyW * 0.5f, bodyTop + bodyH * 0.5f)
                )
            }

            // Stubby dancing & walking feet
            val walkLeftLift = if (walkBlend > 0.02f) (-sin(walkPhase).coerceAtLeast(0f) * u(2.8f) * walkBlend) else 0f
            val walkRightLift = if (walkBlend > 0.02f) (-sin(walkPhase + PI.toFloat()).coerceAtLeast(0f) * u(2.8f) * walkBlend) else 0f
            val walkLeftStrideX = if (walkBlend > 0.02f) cos(walkPhase) * u(2.2f) * walkBlend else 0f
            val walkRightStrideX = if (walkBlend > 0.02f) -cos(walkPhase) * u(2.2f) * walkBlend else 0f
            val leftFootLift = (if (danceEnergy > 0.05f) (-sin(dancePhase).coerceAtLeast(0f) * u(1.8f) * danceEnergy) else 0f) + walkLeftLift
            val rightFootLift = (if (danceEnergy > 0.05f) (sin(dancePhase).coerceAtMost(0f) * u(1.8f) * danceEnergy) else 0f) + walkRightLift
            val footY = bodyTop + bodyH
            drawLine(
                color = moodAccent,
                start = Offset(bodyLeft + bodyW * 0.28f, footY),
                end = Offset(bodyLeft + bodyW * 0.28f + walkLeftStrideX, footY + u(2.2f) + leftFootLift),
                strokeWidth = u(1.9f),
                cap = StrokeCap.Round
            )
            drawLine(
                color = moodAccent,
                start = Offset(bodyLeft + bodyW * 0.72f, footY),
                end = Offset(bodyLeft + bodyW * 0.72f + walkRightStrideX, footY + u(2.2f) + rightFootLift),
                strokeWidth = u(1.9f),
                cap = StrokeCap.Round
            )

            // Rounded square torso with glossy fill + diagonal animated shine sweep
            val crPx = u(7f)
            val cr = CornerRadius(crPx, crPx)
            val bodyPath = Path().apply {
                addRoundRect(RoundRect(Rect(bodyLeft, bodyTop, bodyLeft + bodyW, bodyTop + bodyH), cr))
            }
            drawRoundRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        moodAccent.copy(alpha = 0.44f),
                        moodAccent.copy(alpha = 0.20f),
                        moodAccent.copy(alpha = 0.30f)
                    ),
                    start = Offset(bodyLeft, bodyTop),
                    end = Offset(bodyLeft + bodyW, bodyTop + bodyH)
                ),
                topLeft = Offset(bodyLeft, bodyTop),
                size = Size(bodyW, bodyH),
                cornerRadius = cr
            )

            // Glossy shine sweep + specular top-left glass rim
            clipPath(bodyPath) {
                val easedShine = shinePhase * shinePhase * (3f - 2f * shinePhase)
                val sweepX = bodyLeft + (-0.4f + easedShine * 1.8f) * bodyW
                drawLine(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.White.copy(alpha = 0.28f),
                            Color.Transparent
                        ),
                        start = Offset(sweepX - bodyW * 0.22f, bodyTop),
                        end = Offset(sweepX + bodyW * 0.22f, bodyTop + bodyH)
                    ),
                    start = Offset(sweepX - bodyW * 0.15f, bodyTop - 2f),
                    end = Offset(sweepX + bodyW * 0.25f, bodyTop + bodyH + 2f),
                    strokeWidth = bodyW * 0.36f
                )
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.24f),
                            Color.Transparent
                        )
                    ),
                    topLeft = Offset(bodyLeft + u(1.5f), bodyTop + u(1.2f)),
                    size = Size(bodyW - u(3f), bodyH * 0.42f),
                    cornerRadius = CornerRadius(crPx * 0.7f, crPx * 0.7f)
                )
            }

            // Crisp outer border + top-right sparkle glint
            drawRoundRect(
                color = lerp(moodAccent, Color.White, 0.22f),
                topLeft = Offset(bodyLeft, bodyTop),
                size = Size(bodyW, bodyH),
                cornerRadius = cr,
                style = Stroke(width = u(1.45f))
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.72f),
                radius = u(1.05f),
                center = Offset(bodyLeft + bodyW * 0.84f, bodyTop + bodyH * 0.17f)
            )

            // Mood cheek blush for LOVE or HAPPY click burst
            if (activeMood == MascotMood.LOVE || happyTimer > 0.15f) {
                val blushColor = Color(0xFFFF6B9E).copy(alpha = 0.45f)
                drawCircle(blushColor, radius = u(2.0f), center = Offset(bodyLeft + bodyW * 0.21f, bodyTop + bodyH * 0.59f))
                drawCircle(blushColor, radius = u(2.0f), center = Offset(bodyLeft + bodyW * 0.79f, bodyTop + bodyH * 0.59f))
            }

            // Eyes with smooth blink, continuous tracking, and mood-specific brows/tear
            val eyeY = bodyTop + bodyH * 0.42f
            val leftEyeCenter = Offset(bodyLeft + bodyW * 0.33f, eyeY)
            val rightEyeCenter = Offset(bodyLeft + bodyW * 0.67f, eyeY)
            val blinkFraction = if (isBlinkingNow) sin(blinkProgress * PI.toFloat()).coerceIn(0f, 1f) else 0f
            val maxPupilShiftX = u(1.7f)
            val maxPupilShiftY = u(1.3f)
            val pupilShift = Offset(lookOffset.x * maxPupilShiftX, lookOffset.y * maxPupilShiftY)

            when (activeMood) {
                MascotMood.SAD -> {
                    drawLine(Color.White.copy(alpha = 0.9f), Offset(leftEyeCenter.x - u(2.3f), eyeY - u(3.2f)), Offset(leftEyeCenter.x + u(1.8f), eyeY - u(4.3f)), strokeWidth = u(1.2f), cap = StrokeCap.Round)
                    drawLine(Color.White.copy(alpha = 0.9f), Offset(rightEyeCenter.x - u(1.8f), eyeY - u(4.3f)), Offset(rightEyeCenter.x + u(2.3f), eyeY - u(3.2f)), strokeWidth = u(1.2f), cap = StrokeCap.Round)
                }
                MascotMood.HYPE -> {
                    drawLine(Color.White.copy(alpha = 0.9f), Offset(leftEyeCenter.x - u(2.1f), eyeY - u(4.4f)), Offset(leftEyeCenter.x + u(2.0f), eyeY - u(3.3f)), strokeWidth = u(1.3f), cap = StrokeCap.Round)
                    drawLine(Color.White.copy(alpha = 0.9f), Offset(rightEyeCenter.x - u(2.0f), eyeY - u(3.3f)), Offset(rightEyeCenter.x + u(2.1f), eyeY - u(4.4f)), strokeWidth = u(1.3f), cap = StrokeCap.Round)
                }
                else -> Unit
            }

            if (happyTimer > 0.15f) {
                val arcW = u(2.4f)
                val arcH = u(1.7f)
                listOf(leftEyeCenter, rightEyeCenter).forEach { ec ->
                    val happyPath = Path().apply {
                        moveTo(ec.x - arcW, ec.y + arcH * 0.4f)
                        lineTo(ec.x, ec.y - arcH)
                        lineTo(ec.x + arcW, ec.y + arcH * 0.4f)
                    }
                    drawPath(
                        path = happyPath,
                        color = Color.White,
                        style = Stroke(width = u(1.45f), cap = StrokeCap.Round)
                    )
                }
            } else {
                val baseScleraR = u(2.65f)
                val chillScaleY = if (activeMood == MascotMood.CHILL) 0.65f else 1f
                val eyeOpenness = ((1f - blinkFraction) * chillScaleY).coerceIn(0.08f, 1f)
                val eyeW = baseScleraR * 2f
                val eyeH = (baseScleraR * 2f * eyeOpenness).coerceAtLeast(u(1.3f))
                val pupilR = u(1.35f) * eyeOpenness.coerceIn(0.4f, 1f)

                listOf(leftEyeCenter, rightEyeCenter).forEach { ec ->
                    drawOval(
                        color = Color.White,
                        topLeft = Offset(ec.x - eyeW * 0.5f, ec.y - eyeH * 0.5f),
                        size = Size(eyeW, eyeH)
                    )
                    if (eyeOpenness > 0.24f) {
                        val shifted = Offset(
                            x = ec.x + pupilShift.x,
                            y = ec.y + pupilShift.y * eyeOpenness
                        )
                        drawCircle(
                            color = Color(0xFF0E1016),
                            radius = pupilR,
                            center = shifted
                        )
                        drawCircle(
                            color = Color.White.copy(alpha = 0.85f),
                            radius = (pupilR * 0.34f).coerceAtLeast(u(0.45f)),
                            center = Offset(shifted.x - pupilR * 0.35f, shifted.y - pupilR * 0.35f)
                        )
                    }
                }

                if (activeMood == MascotMood.SAD) {
                    val tearY = rightEyeCenter.y + u(2.5f) + tearPhase * u(4.5f)
                    val tearAlpha = (1f - tearPhase).coerceIn(0.2f, 0.95f)
                    drawCircle(
                        color = Color(0xFF8FD3FF).copy(alpha = tearAlpha),
                        radius = u(1.15f),
                        center = Offset(rightEyeCenter.x + u(1.3f), tearY)
                    )
                }
            }

            // Audio-reactive mouth
            val mouthY = bodyTop + bodyH * 0.74f
            val midX = bodyLeft + bodyW * 0.5f
            if (danceEnergy > 0.12f) {
                val liveEnergy = if (smoothIntensity > 0.02f) smoothIntensity
                else (0.25f + 0.3f * abs(sin(dancePhase))) * danceEnergy
                if (activeMood == MascotMood.SAD) {
                    val tremble = sin(dancePhase * 2.2f) * u(0.3f + liveEnergy * 0.8f)
                    val sadMouth = Path().apply {
                        moveTo(midX - u(3.2f), mouthY + u(1.2f))
                        quadraticTo(midX, mouthY - u(1.4f) + tremble, midX + u(3.2f), mouthY + u(1.2f))
                    }
                    drawPath(
                        path = sadMouth,
                        color = Color.White.copy(alpha = 0.9f),
                        style = Stroke(width = u(1.3f), cap = StrokeCap.Round)
                    )
                } else {
                    val barCount = if (activeMood == MascotMood.HYPE) 5 else 3
                    val spacing = if (barCount == 5) u(2.2f) else u(3.1f)
                    val barW = if (barCount == 5) u(1.15f) else u(1.45f)
                    val startX = -((barCount - 1) * 0.5f) * spacing
                    for (i in 0 until barCount) {
                        val xOff = startX + i * spacing
                        val waveMod = 0.65f + 0.35f * abs(sin(dancePhase * 1.4f + i * 0.95f))
                        val amp = (liveEnergy * waveMod).coerceIn(0.05f, 1.15f)
                        val halfH = u(0.9f + amp * 2.7f) * danceEnergy
                        val isCenter = i == barCount / 2
                        drawLine(
                            color = if (isCenter) Color.White else moodAccent,
                            start = Offset(midX + xOff, mouthY - halfH),
                            end = Offset(midX + xOff, mouthY + halfH),
                            strokeWidth = barW,
                            cap = StrokeCap.Round
                        )
                    }
                }
            } else {
                val mouthPath = Path().apply {
                    if (activeMood == MascotMood.SAD) {
                        moveTo(midX - u(3f), mouthY + u(1f))
                        quadraticTo(midX, mouthY - u(1.5f), midX + u(3f), mouthY + u(1f))
                    } else {
                        moveTo(midX - u(3f), mouthY - u(0.5f))
                        quadraticTo(midX, mouthY + u(2f), midX + u(3f), mouthY - u(0.5f))
                    }
                }
                drawPath(
                    path = mouthPath,
                    color = Color.White.copy(alpha = 0.9f),
                    style = Stroke(width = u(1.3f), cap = StrokeCap.Round)
                )
            }
        }
    }
}

/**
 * Signature SlimMusic wordmark paired with Ben (hidden cleanly in-place when Ben lifts off to roam).
 */
@Composable
fun SlimMusicWordmark(
    modifier: Modifier = Modifier,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    isPlaying: Boolean = LocalMascotIsPlaying.current,
    audioMetricsSampler: () -> AudioReactiveMetrics = LocalAudioMetricsSampler.current,
    mood: MascotMood = LocalMascotMood.current,
    reportHomeAnchor: Boolean = false,
    onMascotClick: (() -> Unit)? = null
) {
    val haptics = rememberAppHaptics()
    val benSearchTrigger = LocalBenSearchTrigger.current
    val homeCenterReporter = LocalBenHomeCenterReporter.current
    val hideInlineBen = LocalHideInlineBen.current && reportHomeAnchor
    var burstSequence by remember { mutableIntStateOf(0) }

    val clickAction = onMascotClick ?: benSearchTrigger

    val mascotInteractiveModifier = if (clickAction != null) {
        Modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .graphicsLayer { clip = false }
            .clickable(
                role = Role.Button,
                onClickLabel = "Ask Ben to pick and search a song"
            ) {
                haptics.confirm()
                burstSequence++
                clickAction()
            }
            .testTag("slim_mascot_logo_button")
    } else {
        Modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .graphicsLayer { clip = false }
            .clickable(
                role = Role.Button,
                onClickLabel = "Bounce SlimMusic mascot Ben"
            ) {
                haptics.tap()
                burstSequence++
            }
            .testTag("slim_mascot_logo_button")
    }

    Row(
        modifier = modifier.graphicsLayer { clip = false },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = mascotInteractiveModifier,
            contentAlignment = Alignment.Center
        ) {
            BenMascotCanvas(
                size = 40.dp,
                accentColor = accentColor,
                isPlaying = isPlaying,
                audioMetricsSampler = audioMetricsSampler,
                mood = mood,
                happyBurstKey = burstSequence,
                onCenterPositioned = { center ->
                    if (reportHomeAnchor) {
                        homeCenterReporter(center)
                    }
                },
                modifier = Modifier.graphicsLayer {
                    alpha = if (hideInlineBen) 0f else 1f
                }
            )
        }

        Text(
            text = "SlimMusic",
            style = MaterialTheme.typography.titleLarge.copy(
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.3).sp
            ),
            color = MaterialTheme.colorScheme.onBackground
        )
    }
}

/**
 * Borderless Ben dot-slot anchor inside the top-right header / player bar.
 * Sits directly where the Stitch accent dot belongs with zero enclosing box or border.
 */
@Composable
fun BenTopRightBadge(
    modifier: Modifier = Modifier,
    size: Dp = 26.dp,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    isPlaying: Boolean = LocalMascotIsPlaying.current,
    audioMetricsSampler: () -> AudioReactiveMetrics = LocalAudioMetricsSampler.current,
    mood: MascotMood = LocalMascotMood.current,
    reportHomeAnchor: Boolean = true,
    onMascotClick: (() -> Unit)? = null
) {
    val haptics = rememberAppHaptics()
    val benSearchTrigger = LocalBenSearchTrigger.current
    val homeCenterReporter = LocalBenHomeCenterReporter.current
    val hideInlineBen = LocalHideInlineBen.current && reportHomeAnchor
    var burstSequence by remember { mutableIntStateOf(0) }

    val clickAction = onMascotClick ?: benSearchTrigger

    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 24.dp, minHeight = 40.dp)
            .graphicsLayer { clip = false }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClickLabel = "Ask Ben to search and play a song"
            ) {
                haptics.confirm()
                burstSequence++
                clickAction?.invoke()
            }
            .testTag("slim_mascot_logo_button"),
        contentAlignment = Alignment.Center
    ) {
        BenMascotCanvas(
            size = size,
            accentColor = accentColor,
            isPlaying = isPlaying,
            audioMetricsSampler = audioMetricsSampler,
            mood = mood,
            happyBurstKey = burstSequence,
            onCenterPositioned = { center ->
                if (reportHomeAnchor) {
                    homeCenterReporter(center)
                }
            },
            modifier = Modifier.graphicsLayer {
                alpha = if (hideInlineBen) 0f else 1f
            }
        )
    }
}

/**
 * Fullscreen Ben Dance Mode supporting both Portrait and Landscape orientations cleanly.
 * Displays Ben dancing live at 60fps to audio bass/loudness; tap anywhere to toggle minimal controls.
 */
@Composable
fun BenDanceFullscreenStage(
    song: Song?,
    isPlaying: Boolean,
    accentColor: Color,
    audioMetricsSampler: () -> AudioReactiveMetrics,
    mood: MascotMood,
    onTogglePlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit
) {
    BackHandler { onClose() }
    val haptics = rememberAppHaptics()
    var showHud by remember { mutableStateOf(true) }
    var burstSeq by remember { mutableIntStateOf(0) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                showHud = !showHud
            }
            .testTag("ben_dance_fullscreen_stage")
    ) {
        val isLandscape = maxWidth > maxHeight
        val benSize = if (isLandscape) {
            (maxHeight * 0.58f).coerceIn(136.dp, 210.dp)
        } else {
            (maxWidth * 0.56f).coerceIn(160.dp, 224.dp)
        }

        // Subtle ambient stage glow behind Ben
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            accentColor.copy(alpha = 0.22f),
                            accentColor.copy(alpha = 0.06f),
                            Color.Black
                        )
                    )
                )
        )

        // Centered Ben stage
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        haptics.confirm()
                        burstSeq++
                    },
                contentAlignment = Alignment.Center
            ) {
                BenMascotCanvas(
                    size = benSize,
                    accentColor = accentColor,
                    isPlaying = isPlaying,
                    audioMetricsSampler = audioMetricsSampler,
                    mood = mood,
                    happyBurstKey = burstSeq,
                    isFullscreenDance = true
                )
            }
        }

        // Top close + mood badge
        AnimatedVisibility(
            visible = showHud,
            enter = fadeIn(CadenceMotion.emphasized(240)),
            exit = fadeOut(CadenceMotion.sheetExit()),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "BEN STAGE · ${mood.badgeLabel.uppercase()}",
                    style = MaterialTheme.typography.labelMedium,
                    color = accentColor,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.10f))
                        .border(1.dp, HairlineBorder, CircleShape)
                        .clickable {
                            haptics.tap()
                            onClose()
                        }
                        .testTag("ben_dance_close_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Exit Ben Dance Mode",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // Bottom minimal track info & transport HUD
        AnimatedVisibility(
            visible = showHud,
            enter = fadeIn(CadenceMotion.emphasized(240)),
            exit = fadeOut(CadenceMotion.sheetExit()),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = if (isLandscape) 12.dp else 24.dp)
        ) {
            if (isLandscape) {
                Row(
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .border(1.dp, HairlineBorder, RoundedCornerShape(18.dp))
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = song?.title ?: "Tap Ben or press Play",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = song?.artist ?: "SlimMusic Stage",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.72f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HapticIconButton(onClick = onPrevious, contentColor = Color.White) {
                            Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", modifier = Modifier.size(26.dp))
                        }
                        SlimPlayPauseButton(
                            isPlaying = isPlaying,
                            onClick = onTogglePlayPause,
                            size = 48.dp,
                            iconSize = 24.dp,
                            accentColor = accentColor
                        )
                        HapticIconButton(onClick = onNext, contentColor = Color.White) {
                            Icon(Icons.Rounded.SkipNext, contentDescription = "Next", modifier = Modifier.size(26.dp))
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .widthIn(max = 460.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .border(1.dp, HairlineBorder, RoundedCornerShape(20.dp))
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = song?.title ?: "Tap Ben or press Play",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = song?.artist ?: "SlimMusic Stage",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(24.dp)
                    ) {
                        HapticIconButton(onClick = onPrevious, contentColor = Color.White) {
                            Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", modifier = Modifier.size(30.dp))
                        }
                        SlimPlayPauseButton(
                            isPlaying = isPlaying,
                            onClick = onTogglePlayPause,
                            size = 56.dp,
                            iconSize = 26.dp,
                            accentColor = accentColor
                        )
                        HapticIconButton(onClick = onNext, contentColor = Color.White) {
                            Icon(Icons.Rounded.SkipNext, contentDescription = "Next", modifier = Modifier.size(30.dp))
                        }
                    }
                }
            }
        }
    }
}
