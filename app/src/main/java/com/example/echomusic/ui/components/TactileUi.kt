package com.example.echomusic.ui.components

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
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
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.echomusic.ui.theme.CadenceMotion
import com.example.echomusic.ui.theme.HairlineBorder
import com.example.echomusic.ui.theme.LocalSlimTheme
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.abs
import kotlin.math.min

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
 * Triggers a light tactile tick vibration periodically while the user scrolls through lists
 * (calibrated to ~3 song rows / [stepDp] pixels of scroll travel).
 */
@Composable
fun rememberScrollTickHaptics(
    listState: LazyListState,
    stepDp: Dp = 192.dp
) {
    val haptics = rememberAppHaptics()
    val density = LocalDensity.current
    val stepPx = remember(density, stepDp) { with(density) { stepDp.toPx() }.coerceAtLeast(120f) }

    LaunchedEffect(listState, haptics, stepPx) {
        var prevIndex = listState.firstVisibleItemIndex
        var prevOffset = listState.firstVisibleItemScrollOffset
        var accumulatedPx = 0f

        snapshotFlow {
            Triple(
                listState.isScrollInProgress,
                listState.firstVisibleItemIndex,
                listState.firstVisibleItemScrollOffset
            )
        }
            .distinctUntilChanged()
            .collect { (scrolling, index, offset) ->
                if (!scrolling) {
                    prevIndex = index
                    prevOffset = offset
                    return@collect
                }
                val itemHeightPx = listState.layoutInfo.visibleItemsInfo
                    .firstOrNull()
                    ?.size
                    ?.toFloat()
                    ?.coerceAtLeast(48f)
                    ?: (stepPx / 3f)
                val delta = if (index == prevIndex) {
                    abs(offset - prevOffset).toFloat()
                } else {
                    val prevTotal = prevIndex * itemHeightPx + prevOffset
                    val currTotal = index * itemHeightPx + offset
                    abs(currTotal - prevTotal)
                }
                prevIndex = index
                prevOffset = offset
                if (delta in 1f..(stepPx * 4f)) {
                    accumulatedPx += delta
                    if (accumulatedPx >= stepPx) {
                        accumulatedPx %= stepPx
                        haptics.tick()
                    }
                }
            }
    }
}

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
 * Cadence Stitch rounded-square Play/Pause button with Material 3 spring press feedback.
 */
@Composable
fun SlimPlayPauseButton(
    isPlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 64.dp,
    iconSize: Dp = 30.dp,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    shape: Shape? = null,
    containerColor: Color = accentColor,
    contentColor: Color = MaterialTheme.colorScheme.onPrimary
) {
    val haptics = rememberAppHaptics()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val resolvedShape = shape ?: when {
        size >= 70.dp -> RoundedCornerShape(20.dp)
        size >= 46.dp -> RoundedCornerShape(16.dp)
        else -> RoundedCornerShape(14.dp)
    }

    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.93f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
        label = "stitch_play_scale"
    )
    val glowAlpha by animateFloatAsState(
        targetValue = when {
            isPressed -> 0.34f
            isPlaying -> 0.22f
            else -> 0.10f
        },
        animationSpec = CadenceMotion.emphasized(180),
        label = "stitch_play_glow"
    )
    val animatedFill by animateColorAsState(
        targetValue = containerColor,
        animationSpec = CadenceMotion.emphasized(200),
        label = "stitch_play_fill"
    )

    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .drawBehind {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            accentColor.copy(alpha = glowAlpha),
                            Color.Transparent
                        ),
                        center = center,
                        radius = this.size.maxDimension * 0.72f
                    ),
                    radius = this.size.maxDimension * 0.72f,
                    center = center
                )
            }
            .clip(resolvedShape)
            .background(animatedFill)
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
        AnimatedContent(
            targetState = isPlaying,
            transitionSpec = {
                (fadeIn(tween(130)) + scaleIn(
                    initialScale = 0.7f,
                    animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium)
                )) togetherWith (
                    fadeOut(tween(100)) + scaleOut(targetScale = 0.7f, animationSpec = tween(100))
                )
            },
            label = "play_pause_morph"
        ) { playing ->
            Icon(
                imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (playing) "Pause" else "Play",
                tint = contentColor,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

/**
 * Custom Cadence Stitch rounded-square switch (48x28dp track, 10dp corners; 20dp thumb, 6dp corners)
 * driven by spring physics.
 */
@Composable
fun StitchSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val haptics = rememberAppHaptics()
    val trackColor by animateColorAsState(
        targetValue = if (checked) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceContainerHighest
        },
        animationSpec = CadenceMotion.emphasized(220),
        label = "stitch_switch_track"
    )
    val trackBorder by animateColorAsState(
        targetValue = if (checked) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.outlineVariant
        },
        animationSpec = CadenceMotion.emphasized(220),
        label = "stitch_switch_border"
    )
    val thumbColor by animateColorAsState(
        targetValue = if (checked) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = CadenceMotion.emphasized(220),
        label = "stitch_switch_thumb_color"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 24.dp else 4.dp,
        animationSpec = spring(dampingRatio = 0.74f, stiffness = Spring.StiffnessMedium),
        label = "stitch_switch_offset"
    )

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .size(width = 48.dp, height = 28.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(trackColor.copy(alpha = if (enabled) 1f else 0.45f))
            .border(1.dp, trackBorder, RoundedCornerShape(16.dp))
            .clickable(
                enabled = enabled,
                role = Role.Switch,
                onClickLabel = if (checked) "Turn off" else "Turn on"
            ) {
                haptics.tick()
                onCheckedChange(!checked)
            },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(20.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(thumbColor)
        )
    }
}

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

        drawLine(color, Offset(inset, inset), Offset(inset + lenPx, inset), strokeWidth = strokePx, cap = StrokeCap.Square)
        drawLine(color, Offset(inset, inset), Offset(inset, inset + lenPx), strokeWidth = strokePx, cap = StrokeCap.Square)
        drawLine(color, Offset(w - inset - lenPx, h - inset), Offset(w - inset, h - inset), strokeWidth = strokePx, cap = StrokeCap.Square)
        drawLine(color, Offset(w - inset, h - inset - lenPx), Offset(w - inset, h - inset), strokeWidth = strokePx, cap = StrokeCap.Square)
    }
}

@Composable
fun SlimLineProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    activeColor: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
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
                    transformOrigin = TransformOrigin(0f, 0.5f)
                }
                .background(activeColor)
        )
    }
}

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
        targetValue = if (isPressed) 0.76f else 1f,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessHigh),
        label = "press_alpha"
    )
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.965f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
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
    shape: Shape = RoundedCornerShape(16.dp),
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
    shape: Shape = RoundedCornerShape(16.dp),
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
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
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
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    )
}
