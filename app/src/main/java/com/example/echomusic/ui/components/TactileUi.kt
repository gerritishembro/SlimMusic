package com.example.echomusic.ui.components

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.echomusic.domain.model.Song
import com.example.echomusic.service.AudioReactiveMetrics
import com.example.echomusic.ui.theme.HairlineBorder
import com.example.echomusic.ui.theme.LocalSlimTheme
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

enum class MascotMood {
    IDLE,
    HAPPY,
    SAD,
    HYPE,
    CHILL,
    LOVE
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

val LocalPointerFocusOffset = compositionLocalOf<Offset?> { null }
val LocalMascotIsPlaying = compositionLocalOf { false }
val LocalAudioReactiveMetrics = compositionLocalOf { AudioReactiveMetrics() }
val LocalAudioMetricsSampler = compositionLocalOf<() -> AudioReactiveMetrics> { { AudioReactiveMetrics() } }
val LocalMascotMood = compositionLocalOf { MascotMood.IDLE }

@Immutable
class AppHaptics(
    private val view: View,
    private val composeHaptics: HapticFeedback,
    private val enabled: Boolean = true
) {
    fun tap() {
        if (!enabled) return
        val performed = view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        if (!performed) {
            composeHaptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    fun tick() {
        if (!enabled) return
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            HapticFeedbackConstants.TEXT_HANDLE_MOVE
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        val performed = view.performHapticFeedback(constant)
        if (!performed) {
            composeHaptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    fun confirm() {
        if (!enabled) return
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.CONTEXT_CLICK
        }
        val performed = view.performHapticFeedback(constant)
        if (!performed) {
            composeHaptics.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }
}

@Composable
fun rememberAppHaptics(): AppHaptics {
    val view = LocalView.current
    val composeHaptics = LocalHapticFeedback.current
    val enabled = LocalSlimTheme.current.hapticsEnabled
    return remember(view, composeHaptics, enabled) { AppHaptics(view, composeHaptics, enabled) }
}

/**
 * Signature chamfered octagonal badge shape used by SlimMusic transport buttons & brand emblem.
 */
val SlimOctagonShape: Shape = GenericShape { size, _ ->
    val w = size.width
    val h = size.height
    val c = min(w, h) * 0.22f
    moveTo(c, 0f)
    lineTo(w - c, 0f)
    lineTo(w, c)
    lineTo(w, h - c)
    lineTo(w - c, h)
    lineTo(c, h)
    lineTo(0f, h - c)
    lineTo(0f, c)
    close()
}

/**
 * Signature SlimMusic chamfered play/pause badge with crisp high-contrast icon,
 * dark-tinted translucent fill, dynamic hairline border, and press scale/glow feedback.
 * Never shows a buffering spinner on seek/skip.
 */
@Composable
fun SlimPlayPauseButton(
    isPlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 64.dp,
    iconSize: Dp = 30.dp,
    accentColor: Color = MaterialTheme.colorScheme.primary
) {
    val haptics = rememberAppHaptics()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.92f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "slim_play_scale"
    )
    val glowAlpha by animateFloatAsState(
        targetValue = when {
            isPressed -> 0.42f
            isPlaying -> 0.26f
            else -> 0.14f
        },
        animationSpec = tween(140),
        label = "slim_play_glow"
    )
    val fillColor by animateColorAsState(
        targetValue = lerp(
            MaterialTheme.colorScheme.surfaceContainerHigh,
            accentColor,
            if (isPlaying) 0.28f else 0.18f
        ),
        animationSpec = tween(180),
        label = "slim_play_fill"
    )
    val borderColor by animateColorAsState(
        targetValue = accentColor.copy(alpha = if (isPlaying) 0.78f else 0.48f),
        animationSpec = tween(180),
        label = "slim_play_border"
    )

    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .drawBehind {
                // Subtle tactile radial glow anchored tightly to the octagonal badge
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            accentColor.copy(alpha = glowAlpha),
                            Color.Transparent
                        ),
                        center = center,
                        radius = this.size.maxDimension * 0.75f
                    ),
                    radius = this.size.maxDimension * 0.75f,
                    center = center
                )
            }
            .clip(SlimOctagonShape)
            .background(fillColor)
            .border(1.2.dp, borderColor, SlimOctagonShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClickLabel = if (isPlaying) "Pause" else "Play"
            ) {
                haptics.confirm()
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            contentDescription = if (isPlaying) "Pause" else "Play",
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(iconSize)
        )
    }
}

/**
 * Draws sharp razor-thin 1.5dp geometric corner brackets on active SlimMusic cards.
 */
fun Modifier.slimCornerAccents(
    accentColor: Color,
    enabled: Boolean = true,
    length: Dp = 10.dp,
    strokeWidth: Dp = 1.5.dp
): Modifier = composed {
    val showAccents = enabled && LocalSlimTheme.current.slimLineAccents
    if (!showAccents) return@composed this
    this.drawBehind {
        val lenPx = length.toPx()
        val strokePx = strokeWidth.toPx()
        val inset = strokePx * 0.5f
        val w = size.width
        val h = size.height
        val color = accentColor.copy(alpha = 0.85f)

        // Top-left L bracket
        drawLine(color, Offset(inset, inset), Offset(inset + lenPx, inset), strokeWidth = strokePx, cap = StrokeCap.Square)
        drawLine(color, Offset(inset, inset), Offset(inset, inset + lenPx), strokeWidth = strokePx, cap = StrokeCap.Square)

        // Bottom-right L bracket
        drawLine(color, Offset(w - inset - lenPx, h - inset), Offset(w - inset, h - inset), strokeWidth = strokePx, cap = StrokeCap.Square)
        drawLine(color, Offset(w - inset, h - inset - lenPx), Offset(w - inset, h - inset), strokeWidth = strokePx, cap = StrokeCap.Square)
    }
}

/**
 * Ultra-clean 2dp razor-thin "Slim Line" progress indicator.
 */
@Composable
fun SlimLineProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    activeColor: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = Color.White.copy(alpha = 0.12f)
) {
    val clamped = progress.coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(2.dp)
            .background(trackColor)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = clamped
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                }
                .background(activeColor)
        )
    }
}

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
 * Signature SlimMusic wordmark paired with a 60fps glossy animated square mascot that:
 * - smoothly tracks taps with continuous eyelid blinks and leans toward where you click
 * - reacts in real time to live music loudness (mouth equalizer bars) and bass hits (body shake)
 * - shifts mood & facial expression based on the active track (Sad, Love, Hype, Chill, Happy)
 * - emits unclipped floating particles and plays a random recommended track when tapped
 */
@Composable
fun SlimMusicWordmark(
    modifier: Modifier = Modifier,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    isPlaying: Boolean = LocalMascotIsPlaying.current,
    audioMetricsSampler: () -> AudioReactiveMetrics = LocalAudioMetricsSampler.current,
    mood: MascotMood = LocalMascotMood.current,
    onMascotClick: (() -> Unit)? = null
) {
    val haptics = rememberAppHaptics()
    val pointerRootOffset = LocalPointerFocusOffset.current
    var mascotCenterInRoot by remember { mutableStateOf<Offset?>(null) }
    var burstSequence by remember { mutableIntStateOf(0) }

    val latestIsPlaying by rememberUpdatedState(isPlaying)
    val latestPointerOffset by rememberUpdatedState(pointerRootOffset)
    val latestMascotCenter by rememberUpdatedState(mascotCenterInRoot)
    val latestAudioSampler by rememberUpdatedState(audioMetricsSampler)
    val latestMood by rememberUpdatedState(mood)

    var dancePhase by remember { mutableFloatStateOf(0f) }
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

    LaunchedEffect(burstSequence) {
        if (burstSequence > 0) {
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

    // Never key this effect on pointerRootOffset or isPlaying so 60fps physics never resets/teleports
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

                val targetEnergy = if (playing) 1f else 0f
                danceEnergy += (targetEnergy - danceEnergy) * (dt * 7.0f).coerceAtMost(1f)
                val tempoScale = when (activeMood) {
                    MascotMood.SAD -> 0.55f
                    MascotMood.CHILL -> 0.72f
                    MascotMood.HYPE -> 1.35f
                    else -> 1.0f
                }
                if (danceEnergy > 0.01f) {
                    dancePhase = (dancePhase + dt * 8.4f * tempoScale) % (4f * PI.toFloat())
                }
                if (happyTimer > 0f) {
                    happyTimer = (happyTimer - dt).coerceAtLeast(0f)
                }

                // Hardware-synced 60fps loudness, sub-bass & snappy kick recoil physics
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
                // High-frequency crisp sub-bass shake clock modulated by actual bass/kick
                bassShakePhase = (bassShakePhase + dt * 92f) % (4f * PI.toFloat())

                // Glossy sheen sweep + sad teardrop cycle
                shinePhase = (shinePhase + dt * 0.42f) % 1f
                if (activeMood == MascotMood.SAD) {
                    tearPhase = (tearPhase + dt * 0.65f) % 1f
                }

                // Continuous smooth eyelid blink (0 -> 1 -> 0 over 0.18s)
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

                // Smooth eye & head lean tracking without teleporting on taps
                val ptr = latestPointerOffset
                if (ptr != null && ptr != lastSeenTap) {
                    lastSeenTap = ptr
                    tapLeanImpulse = 1f
                }
                if (tapLeanImpulse > 0f) {
                    tapLeanImpulse = (tapLeanImpulse - dt * 1.45f).coerceAtLeast(0f)
                }

                val center = latestMascotCenter
                val targetLook = if (center != null && ptr != null) {
                    val dx = ptr.x - center.x
                    val dy = ptr.y - center.y
                    val dist = hypot(dx, dy).coerceAtLeast(1f)
                    val strength = (dist / 220f).coerceIn(0f, 1f)
                    Offset((dx / dist) * strength, (dy / dist) * strength)
                } else {
                    Offset.Zero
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

                // Emit particles cleanly (and extra bass hit bursts!)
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

    val mascotInteractiveModifier = if (onMascotClick != null) {
        Modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .graphicsLayer { clip = false }
            .clickable(
                role = Role.Button,
                onClickLabel = "Play random recommended song"
            ) {
                haptics.confirm()
                burstSequence++
                onMascotClick()
            }
            .testTag("slim_mascot_logo_button")
    } else {
        Modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .graphicsLayer { clip = false }
            .clickable(
                role = Role.Button,
                onClickLabel = "Bounce SlimMusic mascot"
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
            Canvas(
                modifier = Modifier
                    .size(40.dp)
                    .graphicsLayer { clip = false }
                    .onGloballyPositioned { coords ->
                        mascotCenterInRoot = coords.boundsInRoot().center
                    }
            ) {
                val tickRead = frameTick
                if (tickRead < 0L) return@Canvas

                val w = size.width
                val h = size.height
                val activeMood = latestMood
                val moodAccent = when (activeMood) {
                    MascotMood.SAD -> lerp(accentColor, Color(0xFF5FA8FF), 0.55f)
                    MascotMood.LOVE -> lerp(accentColor, Color(0xFFFF5C93), 0.45f)
                    MascotMood.HYPE -> lerp(accentColor, Color(0xFFFF8F3F), 0.35f)
                    MascotMood.CHILL -> lerp(accentColor, Color(0xFF5CE1E6), 0.35f)
                    else -> accentColor
                }

                // Synced bass shake: quiet verses stay calm; kick hits thump & snap; bass drops rumble!
                val heavyBass = ((smoothBass - 0.16f) / 0.84f).coerceIn(0f, 1f)
                val rumbleMagnitude = (heavyBass * heavyBass * 3.1f).dp.toPx() * danceEnergy
                val kickSnapMagnitude = (kickEnvelope * kickEnvelope * 3.6f).dp.toPx() * danceEnergy
                val bassShakeX = (sin(bassShakePhase) * rumbleMagnitude) +
                    (kickImpulseDirX * cos(bassShakePhase * 0.65f) * kickSnapMagnitude)
                val bassShakeY = (cos(bassShakePhase * 1.37f) * (rumbleMagnitude * 0.55f)) +
                    (kickEnvelope * 2.4.dp.toPx() * danceEnergy)
                val leanX = headOffset.x * 3.4.dp.toPx()
                val leanY = headOffset.y * 2.6.dp.toPx()

                val bounceScale = when (activeMood) {
                    MascotMood.SAD -> 0.45f
                    MascotMood.CHILL -> 0.65f
                    MascotMood.HYPE -> 1.25f
                    else -> 1.0f
                }
                val bobOffsetPx = -sin(dancePhase) * 1.9.dp.toPx() * danceEnergy * bounceScale -
                    (if (happyTimer > 0f) sin((happyTimer / 0.72f) * PI.toFloat()) * 4.2.dp.toPx() else 0f)
                val tiltDeg = (sin(dancePhase * 0.5f) * 5.5f * danceEnergy * bounceScale) +
                    (headOffset.x * 5.5f) +
                    (kickImpulseDirX * kickEnvelope * 7.5f * danceEnergy)
                val bassPunch = 1f + (kickEnvelope * 0.16f * danceEnergy) + (heavyBass * 0.04f * danceEnergy)
                val squash = (cos(dancePhase) * 0.04f + kickEnvelope * 0.11f) * danceEnergy

                // 1. Unclipped floating music & sparkle particles around mascot
                for (p in particles) {
                    val progress = (p.age / p.maxAge).coerceIn(0f, 1f)
                    val alpha = (1f - progress).coerceIn(0f, 1f)
                    val px = p.x * w + p.vx * p.age
                    val py = (p.y * h + p.vy * p.age).coerceAtLeast(-16.dp.toPx())
                    val pColor = (if (p.tintSecondary) Color.White else moodAccent).copy(alpha = alpha * 0.92f)
                    if (p.isNote) {
                        val r = p.sizePx.dp.toPx() * 0.52f
                        drawCircle(color = pColor, radius = r, center = Offset(px, py))
                        drawLine(
                            color = pColor,
                            start = Offset(px + r * 0.7f, py),
                            end = Offset(px + r * 0.7f, py - r * 2.3f),
                            strokeWidth = 1.2.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                        drawLine(
                            color = pColor,
                            start = Offset(px + r * 0.7f, py - r * 2.3f),
                            end = Offset(px + r * 1.8f, py - r * 1.8f),
                            strokeWidth = 1.2.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    } else {
                        val sq = p.sizePx.dp.toPx()
                        drawRoundRect(
                            color = pColor,
                            topLeft = Offset(px - sq * 0.5f, py - sq * 0.5f),
                            size = Size(sq, sq),
                            cornerRadius = CornerRadius(sq * 0.25f, sq * 0.25f)
                        )
                    }
                }

                // 2. Square mascot body reacting to bass shake, tap lean, gloss & mood
                val bodyCenterPivot = Offset(w * 0.5f + leanX + bassShakeX, h * 0.62f + bobOffsetPx + leanY + bassShakeY)
                rotate(degrees = tiltDeg, pivot = bodyCenterPivot) {
                    val bodyW = w * 0.68f * (1f + squash) * bassPunch
                    val bodyH = h * 0.62f * (1f - squash) * bassPunch
                    val bodyLeft = (w - bodyW) * 0.5f + leanX + bassShakeX
                    val bodyTop = h * 0.27f + bobOffsetPx + leanY + bassShakeY + (h * 0.62f - bodyH)

                    // Top bouncing antenna stem + glowing bulb
                    val antBaseX = bodyLeft + bodyW * 0.5f
                    val antX = antBaseX + sin(dancePhase * 0.5f) * 1.6.dp.toPx() * danceEnergy + headOffset.x * 1.8.dp.toPx()
                    val antTopY = bodyTop - 4.4.dp.toPx()
                    drawLine(
                        color = moodAccent,
                        start = Offset(antBaseX, bodyTop),
                        end = Offset(antX, antTopY + 1.4.dp.toPx()),
                        strokeWidth = 1.5.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    drawCircle(
                        color = moodAccent,
                        radius = (2.0f + kickEnvelope * 0.9f).dp.toPx(),
                        center = Offset(antX, antTopY)
                    )

                    // Bass kick shockwave ring + soft aura halo scaling cleanly with actual bass
                    if (kickRippleAge < 0.98f && danceEnergy > 0.1f) {
                        val ringCenter = Offset(bodyLeft + bodyW * 0.5f, bodyTop + bodyH * 0.5f)
                        val ringRadius = w * (0.34f + kickRippleAge * 0.34f)
                        val ringAlpha = (1f - kickRippleAge) * 0.42f * danceEnergy
                        drawCircle(
                            color = moodAccent.copy(alpha = ringAlpha),
                            radius = ringRadius,
                            center = ringCenter,
                            style = Stroke(width = (1.6f * (1f - kickRippleAge * 0.5f)).dp.toPx())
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

                    // Stubby dancing feet
                    val leftFootLift = if (danceEnergy > 0.05f) (-sin(dancePhase).coerceAtLeast(0f) * 1.8.dp.toPx() * danceEnergy) else 0f
                    val rightFootLift = if (danceEnergy > 0.05f) (sin(dancePhase).coerceAtMost(0f) * 1.8.dp.toPx() * danceEnergy) else 0f
                    val footY = bodyTop + bodyH
                    drawLine(
                        color = moodAccent,
                        start = Offset(bodyLeft + bodyW * 0.28f, footY),
                        end = Offset(bodyLeft + bodyW * 0.28f, footY + 2.2.dp.toPx() + leftFootLift),
                        strokeWidth = 1.9.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = moodAccent,
                        start = Offset(bodyLeft + bodyW * 0.72f, footY),
                        end = Offset(bodyLeft + bodyW * 0.72f, footY + 2.2.dp.toPx() + rightFootLift),
                        strokeWidth = 1.9.dp.toPx(),
                        cap = StrokeCap.Round
                    )

                    // Rounded square torso with glossy fill + diagonal animated shine sweep
                    val crPx = 7.dp.toPx()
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
                        val sweepX = bodyLeft + (-0.4f + shinePhase * 1.8f) * bodyW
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
                            topLeft = Offset(bodyLeft + 1.5.dp.toPx(), bodyTop + 1.2.dp.toPx()),
                            size = Size(bodyW - 3.dp.toPx(), bodyH * 0.42f),
                            cornerRadius = CornerRadius(crPx * 0.7f, crPx * 0.7f)
                        )
                    }

                    // Crisp outer border + top-right sparkle glint
                    drawRoundRect(
                        color = lerp(moodAccent, Color.White, 0.22f),
                        topLeft = Offset(bodyLeft, bodyTop),
                        size = Size(bodyW, bodyH),
                        cornerRadius = cr,
                        style = Stroke(width = 1.45.dp.toPx())
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = 0.72f),
                        radius = 1.05.dp.toPx(),
                        center = Offset(bodyLeft + bodyW * 0.84f, bodyTop + bodyH * 0.17f)
                    )

                    // Mood cheek blush for LOVE or HAPPY click burst
                    if (activeMood == MascotMood.LOVE || happyTimer > 0.15f) {
                        val blushColor = Color(0xFFFF6B9E).copy(alpha = 0.45f)
                        drawCircle(blushColor, radius = 2.0.dp.toPx(), center = Offset(bodyLeft + bodyW * 0.21f, bodyTop + bodyH * 0.59f))
                        drawCircle(blushColor, radius = 2.0.dp.toPx(), center = Offset(bodyLeft + bodyW * 0.79f, bodyTop + bodyH * 0.59f))
                    }

                    // Eyes with smooth blink, continuous tracking, and mood-specific brows/tear
                    val eyeY = bodyTop + bodyH * 0.42f
                    val leftEyeCenter = Offset(bodyLeft + bodyW * 0.33f, eyeY)
                    val rightEyeCenter = Offset(bodyLeft + bodyW * 0.67f, eyeY)
                    val blinkFraction = if (isBlinkingNow) sin(blinkProgress * PI.toFloat()).coerceIn(0f, 1f) else 0f
                    val maxPupilShiftX = 1.7.dp.toPx()
                    val maxPupilShiftY = 1.3.dp.toPx()
                    val pupilShift = Offset(lookOffset.x * maxPupilShiftX, lookOffset.y * maxPupilShiftY)

                    // Mood eyebrows
                    when (activeMood) {
                        MascotMood.SAD -> {
                            drawLine(Color.White.copy(alpha = 0.9f), Offset(leftEyeCenter.x - 2.3.dp.toPx(), eyeY - 3.2.dp.toPx()), Offset(leftEyeCenter.x + 1.8.dp.toPx(), eyeY - 4.3.dp.toPx()), strokeWidth = 1.2.dp.toPx(), cap = StrokeCap.Round)
                            drawLine(Color.White.copy(alpha = 0.9f), Offset(rightEyeCenter.x - 1.8.dp.toPx(), eyeY - 4.3.dp.toPx()), Offset(rightEyeCenter.x + 2.3.dp.toPx(), eyeY - 3.2.dp.toPx()), strokeWidth = 1.2.dp.toPx(), cap = StrokeCap.Round)
                        }
                        MascotMood.HYPE -> {
                            drawLine(Color.White.copy(alpha = 0.9f), Offset(leftEyeCenter.x - 2.1.dp.toPx(), eyeY - 4.4.dp.toPx()), Offset(leftEyeCenter.x + 2.0.dp.toPx(), eyeY - 3.3.dp.toPx()), strokeWidth = 1.3.dp.toPx(), cap = StrokeCap.Round)
                            drawLine(Color.White.copy(alpha = 0.9f), Offset(rightEyeCenter.x - 2.0.dp.toPx(), eyeY - 3.3.dp.toPx()), Offset(rightEyeCenter.x + 2.1.dp.toPx(), eyeY - 4.4.dp.toPx()), strokeWidth = 1.3.dp.toPx(), cap = StrokeCap.Round)
                        }
                        else -> Unit
                    }

                    if (happyTimer > 0.15f) {
                        val arcW = 2.4.dp.toPx()
                        val arcH = 1.7.dp.toPx()
                        listOf(leftEyeCenter, rightEyeCenter).forEach { ec ->
                            val happyPath = Path().apply {
                                moveTo(ec.x - arcW, ec.y + arcH * 0.4f)
                                lineTo(ec.x, ec.y - arcH)
                                lineTo(ec.x + arcW, ec.y + arcH * 0.4f)
                            }
                            drawPath(
                                path = happyPath,
                                color = Color.White,
                                style = Stroke(width = 1.45.dp.toPx(), cap = StrokeCap.Round)
                            )
                        }
                    } else {
                        val baseScleraR = 2.65.dp.toPx()
                        val chillScaleY = if (activeMood == MascotMood.CHILL) 0.65f else 1f
                        val eyeOpenness = ((1f - blinkFraction) * chillScaleY).coerceIn(0.08f, 1f)
                        val eyeW = baseScleraR * 2f
                        val eyeH = (baseScleraR * 2f * eyeOpenness).coerceAtLeast(1.3.dp.toPx())
                        val pupilR = 1.35.dp.toPx() * eyeOpenness.coerceIn(0.4f, 1f)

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
                                    radius = (pupilR * 0.34f).coerceAtLeast(0.45.dp.toPx()),
                                    center = Offset(shifted.x - pupilR * 0.35f, shifted.y - pupilR * 0.35f)
                                )
                            }
                        }

                        // Sad glistening teardrop rolling down cheek
                        if (activeMood == MascotMood.SAD) {
                            val tearY = rightEyeCenter.y + 2.5.dp.toPx() + tearPhase * 4.5.dp.toPx()
                            val tearAlpha = (1f - tearPhase).coerceIn(0.2f, 0.95f)
                            drawCircle(
                                color = Color(0xFF8FD3FF).copy(alpha = tearAlpha),
                                radius = 1.15.dp.toPx(),
                                center = Offset(rightEyeCenter.x + 1.3.dp.toPx(), tearY)
                            )
                        }
                    }

                    // Audio-reactive mouth (driven by live loudness intensity + mood shape)
                    val mouthY = bodyTop + bodyH * 0.74f
                    val midX = bodyLeft + bodyW * 0.5f
                    if (danceEnergy > 0.12f) {
                        val liveEnergy = if (smoothIntensity > 0.02f) smoothIntensity
                        else (0.25f + 0.3f * abs(sin(dancePhase))) * danceEnergy
                        if (activeMood == MascotMood.SAD) {
                            val tremble = sin(dancePhase * 2.2f) * (0.3f + liveEnergy * 0.8f).dp.toPx()
                            val sadMouth = Path().apply {
                                moveTo(midX - 3.2.dp.toPx(), mouthY + 1.2.dp.toPx())
                                quadraticTo(midX, mouthY - 1.4.dp.toPx() + tremble, midX + 3.2.dp.toPx(), mouthY + 1.2.dp.toPx())
                            }
                            drawPath(
                                path = sadMouth,
                                color = Color.White.copy(alpha = 0.9f),
                                style = Stroke(width = 1.3.dp.toPx(), cap = StrokeCap.Round)
                            )
                        } else {
                            val barCount = if (activeMood == MascotMood.HYPE) 5 else 3
                            val spacing = if (barCount == 5) 2.2.dp.toPx() else 3.1.dp.toPx()
                            val barW = if (barCount == 5) 1.15.dp.toPx() else 1.45.dp.toPx()
                            val startX = -((barCount - 1) * 0.5f) * spacing
                            for (i in 0 until barCount) {
                                val xOff = startX + i * spacing
                                val waveMod = 0.65f + 0.35f * abs(sin(dancePhase * 1.4f + i * 0.95f))
                                val amp = (liveEnergy * waveMod).coerceIn(0.05f, 1.15f)
                                val halfH = (0.9f + amp * 2.7f).dp.toPx() * danceEnergy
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
                                moveTo(midX - 3.dp.toPx(), mouthY + 1.dp.toPx())
                                quadraticTo(midX, mouthY - 1.5.dp.toPx(), midX + 3.dp.toPx(), mouthY + 1.dp.toPx())
                            } else {
                                moveTo(midX - 3.dp.toPx(), mouthY - 0.5.dp.toPx())
                                quadraticTo(midX, mouthY + 2.dp.toPx(), midX + 3.dp.toPx(), mouthY - 0.5.dp.toPx())
                            }
                        }
                        drawPath(
                            path = mouthPath,
                            color = Color.White.copy(alpha = 0.9f),
                            style = Stroke(width = 1.3.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }
                }
            }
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
 * Borderless transparent icon button with clean 48dp minimum touch target and tactile press feedback.
 */
@Composable
fun TransparentIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    content: @Composable () -> Unit
) {
    HapticIconButton(
        onClick = onClick,
        enabled = enabled,
        containerColor = Color.Transparent,
        contentColor = contentColor,
        modifier = modifier.minimumInteractiveComponentSize(),
        content = content
    )
}

fun Modifier.tactilePress(
    interactionSource: MutableInteractionSource
): Modifier = composed {
    val isPressed by interactionSource.collectIsPressedAsState()
    val alpha by animateFloatAsState(
        targetValue = if (isPressed) 0.70f else 1f,
        animationSpec = tween(durationMillis = 70),
        label = "press_alpha"
    )
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.975f else 1f,
        animationSpec = tween(durationMillis = 70),
        label = "press_scale"
    )
    this.graphicsLayer {
        this.alpha = alpha
        this.scaleX = scale
        this.scaleY = scale
    }
}

fun Modifier.tactileClickable(
    enabled: Boolean = true,
    onClick: () -> Unit
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val haptics = rememberAppHaptics()
    this
        .tactilePress(interactionSource)
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled
        ) {
            haptics.tap()
            onClick()
        }
}

@Composable
fun HapticIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color = Color.Transparent,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    content: @Composable () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val haptics = rememberAppHaptics()
    IconButton(
        onClick = {
            haptics.tap()
            onClick()
        },
        enabled = enabled,
        interactionSource = interactionSource,
        colors = IconButtonDefaults.iconButtonColors(
            containerColor = containerColor,
            contentColor = contentColor,
            disabledContentColor = contentColor.copy(alpha = 0.35f)
        ),
        modifier = modifier.tactilePress(interactionSource),
        content = content
    )
}

@Composable
fun FlatSolidButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = RoundedCornerShape(12.dp),
    containerColor: Color = MaterialTheme.colorScheme.primary,
    contentColor: Color = MaterialTheme.colorScheme.onPrimary,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val haptics = rememberAppHaptics()
    Button(
        onClick = {
            haptics.tap()
            onClick()
        },
        enabled = enabled,
        shape = shape,
        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor,
            disabledContainerColor = containerColor.copy(alpha = 0.3f),
            disabledContentColor = contentColor.copy(alpha = 0.4f)
        ),
        contentPadding = contentPadding,
        interactionSource = interactionSource,
        modifier = modifier.tactilePress(interactionSource),
        content = content
    )
}

@Composable
fun FlatOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = RoundedCornerShape(12.dp),
    borderColor: Color = HairlineBorder,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val haptics = rememberAppHaptics()
    OutlinedButton(
        onClick = {
            haptics.tap()
            onClick()
        },
        enabled = enabled,
        shape = shape,
        border = BorderStroke(1.dp, borderColor),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = contentColor
        ),
        contentPadding = contentPadding,
        interactionSource = interactionSource,
        modifier = modifier.tactilePress(interactionSource),
        content = content
    )
}

@Composable
fun HairlineDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier,
        thickness = 0.5.dp,
        color = HairlineBorder
    )
}
