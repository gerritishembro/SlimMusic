package com.example.echomusic.ui.theme

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import kotlin.math.roundToInt

internal val GlassBaseColor = Color(0xFF0B1116)

private fun Outline.toGlassPath(): Path = when (this) {
    is Outline.Rectangle -> Path().apply { addRect(rect) }
    is Outline.Rounded -> Path().apply { addRoundRect(roundRect) }
    is Outline.Generic -> path
}

/**
 * Liquid Glass surface with real Android effects:
 *
 *  - API 31+: blurs the content behind the surface using a RenderEffect blur on a cached
 *    backdrop layer (real backdrop blur, not just a translucent tint).
 *  - API 33+: runs an AGSL RuntimeShader over the blurred backdrop that bends the
 *    background near the rounded rim like a lens, adds a thin bright specular rim on the
 *    top/left, a soft fresnel edge glow, a subtle inner shadow and a faint tilt-driven
 *    sheen.
 *  - Older Android, low-RAM phones, battery saver, or "Remove animations": falls back to a
 *    frosted scrim with the same rim/fresnel highlight and no GPU blur.
 *
 * [progress] (0..1) animates the glass in and out without allocating brushes per frame.
 */
@Composable
fun Modifier.liquidGlass(
    shape: Shape,
    accent: Color,
    enabled: Boolean = true,
    glow: Dp = 18.dp,
    progress: () -> Float = { if (enabled) 1f else 0f }
): Modifier {
    if (!enabled) return this
    val tokens = LocalSlimTheme.current
    val backdrop = LocalGlassBackdrop.current
    val sheen = LocalGlassSheen.current
    val layer = rememberGraphicsLayer()
    val effectHolder = remember { GlassEffectHolder() }
    val glassOn = tokens.liquidGlass
    val reduceEffects = !tokens.glassBlurAllowed
    var originInRoot by remember { mutableStateOf(Offset.Zero) }

    DisposableEffect(backdrop, glassOn) {
        if (glassOn && backdrop != null) backdrop.activeSurfaces += 1
        onDispose {
            if (glassOn && backdrop != null) backdrop.activeSurfaces = (backdrop.activeSurfaces - 1).coerceAtLeast(0)
        }
    }

    return this
        .onGloballyPositioned { originInRoot = it.positionInRoot() }
        .graphicsLayer {
            val p = progress().coerceIn(0f, 1f)
            shadowElevation = glow.toPx() * p * if (reduceEffects) 0.6f else 1f
            this.shape = shape
            ambientShadowColor = accent.copy(alpha = 0.50f)
            spotShadowColor = accent.copy(alpha = 0.32f)
            clip = false
        }
        .drawWithCache {
            val outline = shape.createOutline(size, layoutDirection, this)
            val path = outline.toGlassPath()
            val strokeW = 1.dp.toPx()
            val innerStrokeW = 4.dp.toPx()
            val blurPx = 16.dp.toPx()
            val pad = blurPx * 2f
            val rimBrush = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.62f),
                    Color.White.copy(alpha = 0.10f),
                    accent.copy(alpha = 0.34f)
                )
            )
            val tintBrush = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.15f),
                    Color.White.copy(alpha = 0.04f),
                    accent.copy(alpha = 0.10f)
                )
            )
            onDrawBehind {
                val p = progress().coerceIn(0f, 1f)
                if (p <= 0.004f) return@onDrawBehind
                val w = size.width
                val h = size.height
                if (w < 1f || h < 1f) return@onDrawBehind
                val sheenPos = sheen.position()
                val bd = backdrop
                val canSampleBackdrop = glassOn && !reduceEffects &&
                    bd != null && bd.hasBackdrop && !bd.recording &&
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                if (canSampleBackdrop && bd != null) {
                    val layerW = (w + pad * 2f).roundToInt().coerceAtLeast(1)
                    val layerH = (h + pad * 2f).roundToInt().coerceAtLeast(1)
                    val offset = originInRoot - bd.positionInRoot
                    val useShader = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                    val effect = effectHolder.obtain(
                        layerWidth = layerW,
                        layerHeight = layerH,
                        pad = pad,
                        blurPx = blurPx,
                        accent = accent,
                        useShader = useShader,
                        useBlur = true
                    )
                    if (effect != null) {
                        effectHolder.updateShader(accent, sheenPos, p)
                        layer.renderEffect = effect
                        layer.record(size = IntSize(layerW, layerH)) {
                            translate(left = pad - offset.x, top = pad - offset.y) {
                                drawLayer(bd.layer)
                            }
                            drawRect(color = GlassBaseColor.copy(alpha = 0.40f * p))
                            translate(left = pad, top = pad) {
                                drawPath(path = path, brush = tintBrush, alpha = p)
                            }
                        }
                        clipPath(path) {
                            translate(left = -pad, top = -pad) {
                                drawLayer(layer)
                            }
                        }
                        if (!effectHolder.shaderActive) {
                            drawGlassRim(path, rimBrush, accent, p, strokeW, innerStrokeW)
                        }
                    } else {
                        drawGlassFallback(path, tintBrush, rimBrush, accent, p, strokeW, innerStrokeW, sheenPos)
                    }
                } else {
                    drawGlassFallback(path, tintBrush, rimBrush, accent, p, strokeW, innerStrokeW, sheenPos)
                }
            }
        }
}

/**
 * Full-bleed glass panel (used by the now-playing sheet): blurs the screen content behind
 * it with a real RenderEffect blur and lays a dark glass scrim on top so text stays readable.
 * Falls back to a translucent scrim on older Android or reduced-effect devices.
 */
@Composable
fun Modifier.glassBackdropPanel(
    accent: Color,
    enabled: Boolean,
    scrimAlpha: Float = 0.68f
): Modifier {
    if (!enabled) return this
    val tokens = LocalSlimTheme.current
    val backdrop = LocalGlassBackdrop.current
    val layer = rememberGraphicsLayer()
    val effectHolder = remember { GlassEffectHolder() }
    val glassOn = tokens.liquidGlass
    var originInRoot by remember { mutableStateOf(Offset.Zero) }
    DisposableEffect(backdrop, glassOn) {
        if (glassOn && backdrop != null) backdrop.activeSurfaces += 1
        onDispose {
            if (glassOn && backdrop != null) backdrop.activeSurfaces = (backdrop.activeSurfaces - 1).coerceAtLeast(0)
        }
    }
    return this
        .onGloballyPositioned { originInRoot = it.positionInRoot() }
        .drawWithCache {
            val blurPx = 22.dp.toPx()
            val pad = blurPx * 2f
            onDrawBehind {
                val bd = backdrop
                val canBlur = glassOn && tokens.glassBlurAllowed && bd != null && bd.hasBackdrop &&
                    !bd.recording && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                if (canBlur && bd != null) {
                    val w = size.width.roundToInt().coerceAtLeast(1)
                    val h = size.height.roundToInt().coerceAtLeast(1)
                    val layerW = (w + pad * 2f).roundToInt().coerceAtLeast(1)
                    val layerH = (h + pad * 2f).roundToInt().coerceAtLeast(1)
                    val effect = effectHolder.obtain(
                        layerWidth = layerW,
                        layerHeight = layerH,
                        pad = pad,
                        blurPx = blurPx,
                        accent = accent,
                        useShader = false,
                        useBlur = true
                    )
                    if (effect != null) {
                        val offset = originInRoot - bd.positionInRoot
                        layer.renderEffect = effect
                        layer.record(size = IntSize(layerW, layerH)) {
                            // Opaque base first so the panel never lets sharp content behind it
                            // (for example the mini player cover) show through the glass.
                            drawRect(color = GlassBaseColor)
                            translate(left = pad - offset.x, top = pad - offset.y) {
                                drawLayer(bd.layer)
                            }
                            drawRect(color = GlassBaseColor.copy(alpha = (scrimAlpha * 0.55f).coerceIn(0f, 0.60f)))
                            drawRect(
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = 0.06f),
                                        Color.Transparent,
                                        accent.copy(alpha = 0.08f)
                                    )
                                )
                            )
                        }
                        clipRect {
                            translate(left = -pad, top = -pad) {
                                drawLayer(layer)
                            }
                        }
                    } else {
                        drawRect(color = GlassBaseColor)
                    }
                } else {
                    drawRect(color = GlassBaseColor)
                }
            }
        }
}

/** Frosted fallback used on Android 11 and older, low-RAM phones, battery saver or no backdrop. */
private fun DrawScope.drawGlassFallback(
    path: Path,
    tintBrush: Brush,
    rimBrush: Brush,
    accent: Color,
    p: Float,
    strokeW: Float,
    innerStrokeW: Float,
    sheenPos: Float
) {
    drawPath(path = path, color = GlassBaseColor, alpha = 0.64f * p)
    drawPath(path = path, brush = tintBrush, alpha = p)
    val w = size.width
    val h = size.height
    val sheenBrush = Brush.linearGradient(
        colors = listOf(
            Color.Transparent,
            Color.White.copy(alpha = 0.09f),
            Color.Transparent
        ),
        start = Offset(w * (sheenPos - 0.20f), 0f),
        end = Offset(w * (sheenPos + 0.20f), h)
    )
    drawPath(path = path, brush = sheenBrush, alpha = p)
    drawGlassRim(path, rimBrush, accent, p, strokeW, innerStrokeW)
}

/** Compose-drawn inner shadow + fresnel glow + bright rim (used when AGSL shader is unavailable). */
private fun DrawScope.drawGlassRim(
    path: Path,
    rimBrush: Brush,
    accent: Color,
    p: Float,
    strokeW: Float,
    innerStrokeW: Float
) {
    clipPath(path) {
        drawPath(path = path, color = Color.Black.copy(alpha = 0.22f), alpha = p, style = Stroke(width = innerStrokeW))
    }
    drawPath(
        path = path,
        color = accent.copy(alpha = 0.22f),
        alpha = p,
        style = Stroke(width = strokeW * 3.0f)
    )
    drawPath(
        path = path,
        brush = rimBrush,
        alpha = p,
        style = Stroke(width = strokeW)
    )
}

/**
 * Rim, fresnel edge glow and inner shadow overlay for surfaces that live in their own
 * window (dropdown menus, sheets, dialogs) where the in-app backdrop layer cannot be
 * sampled. Drawn on top of the surface content.
 */
@Composable
fun Modifier.glassRimOverlay(
    shape: Shape,
    enabled: Boolean = LocalSlimTheme.current.liquidGlass
): Modifier {
    if (!enabled) return this
    val accent = MaterialTheme.colorScheme.primary
    val sheen = LocalGlassSheen.current
    return this.drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val path = outline.toGlassPath()
        val strokeW = 1.dp.toPx()
        val innerStrokeW = 4.dp.toPx()
        val rimBrush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.58f),
                Color.White.copy(alpha = 0.10f),
                accent.copy(alpha = 0.32f)
            )
        )
        val sheenBrush = Brush.linearGradient(
            colors = listOf(Color.Transparent, Color.White.copy(alpha = 0.06f), Color.Transparent),
            start = Offset(size.width * (sheen.position() - 0.22f), 0f),
            end = Offset(size.width * (sheen.position() + 0.22f), size.height)
        )
        onDrawWithContent {
            drawContent()
            drawRect(brush = sheenBrush)
            drawGlassRim(path, rimBrush, accent, 1f, strokeW, innerStrokeW)
        }
    }
}

/** Translucent alert-dialog surface when Liquid Glass is on, else the normal dialog color. */
@Composable
fun glassDialogColor(): Color {
    val glass = LocalSlimTheme.current.liquidGlass
    val canBlur = LocalSlimTheme.current.glassBlurAllowed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    return if (glass) {
        MaterialTheme.colorScheme.surface.copy(alpha = if (canBlur) 0.74f else 0.88f)
    } else {
        MaterialTheme.colorScheme.surface
    }
}

/**
 * Overflow / popup menu that becomes a frosted, translucent glass menu with a soft
 * border and specular rim when Liquid Glass is enabled.
 */
@Composable
fun GlassDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    properties: PopupProperties = PopupProperties(focusable = true),
    content: @Composable ColumnScope.() -> Unit
) {
    val glass = LocalSlimTheme.current.liquidGlass
    val shape = RoundedCornerShape(20.dp)
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier.then(if (glass) Modifier.glassRimOverlay(shape) else Modifier),
        properties = properties,
        shape = if (glass) shape else RoundedCornerShape(4.dp),
        containerColor = if (glass) {
            Color(0xFF0D141A).copy(alpha = 0.76f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        tonalElevation = if (glass) 0.dp else 3.dp,
        shadowElevation = if (glass) 12.dp else 0.dp,
        border = if (glass) BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)) else null,
        content = content
    )
}
