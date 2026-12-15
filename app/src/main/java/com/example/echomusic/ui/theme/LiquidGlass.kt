package com.example.echomusic.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Liquid Glass surface: a soft, frosted, translucent glass look with a light top
 * highlight, a faint accent tint and a gentle outer glow. Used only on floating
 * surfaces (mini player, queue sheet) when the Liquid Glass style is enabled.
 */
fun Modifier.liquidGlass(
    shape: Shape,
    accent: Color,
    enabled: Boolean = true,
    glow: Dp = 18.dp
): Modifier {
    if (!enabled) return this
    return this
        .shadow(
            elevation = glow,
            shape = shape,
            clip = false,
            ambientColor = accent.copy(alpha = 0.55f),
            spotColor = accent.copy(alpha = 0.35f)
        )
        .clip(shape)
        .background(Color(0xFF0D1318).copy(alpha = 0.52f))
        .background(
            Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.20f),
                    Color.White.copy(alpha = 0.06f),
                    accent.copy(alpha = 0.12f)
                )
            )
        )
        .border(
            width = 1.dp,
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.55f),
                    accent.copy(alpha = 0.28f),
                    Color.White.copy(alpha = 0.10f)
                )
            ),
            shape = shape
        )
}
