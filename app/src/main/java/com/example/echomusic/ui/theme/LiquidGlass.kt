package com.example.echomusic.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties

private val GlassBaseColor = Color(0xFF0D1318)

/**
 * Liquid Glass surface: a soft, frosted, translucent glass look with a light top
 * highlight, a faint accent tint and a gentle outer glow. Used on floating surfaces
 * (mini player, queue sheet, menus and floating sheets) when the Liquid Glass style
 * is enabled.
 *
 * The glass is painted in one cached draw pass. [progress] (0..1) lets callers animate
 * the glass in and out with a spring without allocating brushes on every frame.
 */
fun Modifier.liquidGlass(
    shape: Shape,
    accent: Color,
    enabled: Boolean = true,
    glow: Dp = 18.dp,
    progress: () -> Float = { if (enabled) 1f else 0f }
): Modifier {
    if (!enabled) return this
    return this
        .graphicsLayer {
            val p = progress().coerceIn(0f, 1f)
            shadowElevation = glow.toPx() * p
            this.shape = shape
            ambientShadowColor = accent.copy(alpha = 0.55f)
            spotShadowColor = accent.copy(alpha = 0.35f)
            clip = false
        }
        .clip(shape)
        .drawWithCache {
            val outline = shape.createOutline(size, layoutDirection, this)
            val path = when (outline) {
                is Outline.Rectangle -> Path().apply { addRect(outline.rect) }
                is Outline.Rounded -> Path().apply { addRoundRect(outline.roundRect) }
                is Outline.Generic -> outline.path
            }
            val strokePx = 1.dp.toPx()
            val tintBrush = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.20f),
                    Color.White.copy(alpha = 0.06f),
                    accent.copy(alpha = 0.12f)
                )
            )
            val borderBrush = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.55f),
                    accent.copy(alpha = 0.28f),
                    Color.White.copy(alpha = 0.10f)
                )
            )
            onDrawBehind {
                val p = progress().coerceIn(0f, 1f)
                if (p > 0.004f) {
                    drawPath(path = path, color = GlassBaseColor, alpha = 0.52f * p)
                    drawPath(path = path, brush = tintBrush, alpha = p)
                    drawPath(path = path, brush = borderBrush, alpha = p, style = Stroke(width = strokePx))
                }
            }
        }
}

/** Translucent alert-dialog surface when Liquid Glass is on, else the normal dialog color. */
@Composable
fun glassDialogColor(): Color {
    val glass = LocalSlimTheme.current.liquidGlass
    return if (glass) {
        MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
    } else {
        MaterialTheme.colorScheme.surface
    }
}

/**
 * Overflow / popup menu that turns into a frosted, translucent glass menu with a soft
 * border when Liquid Glass is enabled. Without glass it keeps the normal solid menu.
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
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        properties = properties,
        shape = if (glass) RoundedCornerShape(18.dp) else RoundedCornerShape(4.dp),
        containerColor = if (glass) {
            Color(0xFF0F161C).copy(alpha = 0.86f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        tonalElevation = if (glass) 0.dp else 3.dp,
        shadowElevation = if (glass) 10.dp else 0.dp,
        border = if (glass) BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)) else null,
        content = content
    )
}
