package com.example.echomusic.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.example.echomusic.domain.model.ThemePreset

@Immutable
data class SlimThemeTokens(
    val ambientColor: Color = CharcoalBase,
    val ambientGlowIntensity: Float = 0.65f,
    val slimLineAccents: Boolean = true,
    val compactRows: Boolean = false,
    val hapticsEnabled: Boolean = true,
    val pureAmoled: Boolean = false
)

val LocalSlimTheme = compositionLocalOf { SlimThemeTokens() }

val EchoShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun EchoMusicTheme(
    themePreset: ThemePreset = ThemePreset.IOS_BLUE,
    pureAmoledBlack: Boolean = false,
    songPalette: SongThemePalette? = null,
    ambientGlowIntensity: Float = 0.65f,
    slimLineAccents: Boolean = true,
    compactRows: Boolean = false,
    hapticsEnabled: Boolean = true,
    content: @Composable () -> Unit
) {
    val targetAccent = songPalette?.primary ?: Color(themePreset.accentHex)
    val targetAmbient = songPalette?.ambient ?: targetAccent
    val baseCanvas = if (pureAmoledBlack) AmoledBlack else CharcoalBase

    val animSpec = tween<Color>(durationMillis = 360)
    val accent by animateColorAsState(targetAccent, animSpec, label = "theme_primary")
    val ambient by animateColorAsState(targetAmbient, animSpec, label = "theme_ambient")
    val background by animateColorAsState(baseCanvas, animSpec, label = "theme_bg")

    val tintWeight = if (pureAmoledBlack) 0.04f else (0.05f + 0.07f * ambientGlowIntensity)
    val tintedSurface = lerp(ElevatedSurface, ambient, tintWeight)
    val tintedContainer = lerp(SurfaceContainer, ambient, tintWeight * 0.9f)
    val tintedContainerHigh = lerp(SurfaceContainerHigh, ambient, tintWeight * 1.1f)

    val onAccent = TextPrimary

    val colorScheme = darkColorScheme(
        primary = accent,
        onPrimary = onAccent,
        primaryContainer = tintedContainerHigh,
        onPrimaryContainer = TextPrimary,
        secondary = accent,
        onSecondary = onAccent,
        tertiary = songPalette?.secondary ?: accent,
        background = background,
        onBackground = TextPrimary,
        surface = tintedSurface,
        onSurface = TextPrimary,
        surfaceVariant = tintedContainerHigh,
        onSurfaceVariant = TextSecondary,
        surfaceContainerLowest = background,
        surfaceContainerLow = lerp(SurfaceContainerLow, ambient, tintWeight * 0.6f),
        surfaceContainer = tintedContainer,
        surfaceContainerHigh = tintedContainerHigh,
        outline = HairlineBorder,
        outlineVariant = HairlineBorder,
        error = ErrorCoral,
        onError = OnErrorCoral
    )

    val slimTokens = SlimThemeTokens(
        ambientColor = ambient,
        ambientGlowIntensity = ambientGlowIntensity,
        slimLineAccents = slimLineAccents,
        compactRows = compactRows,
        hapticsEnabled = hapticsEnabled,
        pureAmoled = pureAmoledBlack
    )

    CompositionLocalProvider(LocalSlimTheme provides slimTokens) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = EchoTypography,
            shapes = EchoShapes,
            content = content
        )
    }
}

