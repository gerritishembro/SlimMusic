package com.example.echomusic.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.echomusic.domain.model.ThemePreset

/**
 * Material 3 Emphasized curves (zero linear motion anywhere in the app).
 */
val EmphasizedEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
val EmphasizedDecelerateEasing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
val EmphasizedAccelerateEasing = CubicBezierEasing(0.3f, 0f, 1f, 1f)

object CadenceMotion {
    const val ThemeDurationMs = 350
    const val SheetEnterMs = 280
    const val SheetExitMs = 200
    const val MicroDurationMs = 160

    fun <T> emphasized(durationMillis: Int = ThemeDurationMs): FiniteAnimationSpec<T> =
        tween(durationMillis = durationMillis, easing = EmphasizedEasing)

    fun <T> sheetEnter(): FiniteAnimationSpec<T> =
        tween(durationMillis = SheetEnterMs, easing = EmphasizedEasing)

    fun <T> sheetExit(): FiniteAnimationSpec<T> =
        tween(durationMillis = SheetExitMs, easing = EmphasizedAccelerateEasing)

    fun floatSpring(): FiniteAnimationSpec<Float> =
        spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium)

    fun intOffsetSpring(): FiniteAnimationSpec<IntOffset> =
        spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)
}

@Immutable
data class SlimThemeTokens(
    val ambientColor: Color = SageBackground,
    val ambientGlowIntensity: Float = 0.65f,
    val slimLineAccents: Boolean = true,
    val compactRows: Boolean = false,
    val hapticsEnabled: Boolean = true,
    val pureAmoled: Boolean = false,
    val liquidGlass: Boolean = false,
    val scrollMotionBlur: Boolean = true,
    val motionEnabled: Boolean = true,
    val glassBlurAllowed: Boolean = true
)

val LocalSlimTheme = compositionLocalOf { SlimThemeTokens() }

val EchoShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun EchoMusicTheme(
    themePreset: ThemePreset = ThemePreset.BOTANICAL_SAGE,
    pureAmoledBlack: Boolean = false,
    songPalette: SongThemePalette? = null,
    ambientGlowIntensity: Float = 0.65f,
    slimLineAccents: Boolean = true,
    compactRows: Boolean = false,
    hapticsEnabled: Boolean = true,
    liquidGlass: Boolean = false,
    scrollMotionBlur: Boolean = true,
    content: @Composable () -> Unit
) {
    val motion = rememberMotionCapabilities()
    val targetPrimary = songPalette?.primary ?: Color(themePreset.accentHex)
    val targetAmbient = songPalette?.ambient ?: Color(themePreset.surfaceTintHex)
    val targetSecondary = songPalette?.secondary ?: Color(themePreset.secondaryHex)

    val tintIntensity = ambientGlowIntensity.coerceIn(0.15f, 1.0f)
    val targetBg = when {
        pureAmoledBlack -> AmoledBlack
        songPalette != null -> lerp(SageCanvasLowest, targetAmbient, 0.24f * tintIntensity)
        themePreset == ThemePreset.BOTANICAL_SAGE -> SageBackground
        else -> lerp(Color(0xFF0E1012), targetAmbient, 0.24f)
    }

    val targetLow = when {
        pureAmoledBlack -> lerp(Color(0xFF0A0B0D), targetPrimary, 0.05f)
        songPalette != null -> lerp(Color(0xFF141816), targetAmbient, 0.28f * tintIntensity)
        themePreset == ThemePreset.BOTANICAL_SAGE -> SageSurfaceLow
        else -> lerp(Color(0xFF15171A), targetPrimary, 0.08f)
    }
    val targetSurface = when {
        pureAmoledBlack -> lerp(Color(0xFF101215), targetPrimary, 0.07f)
        songPalette != null -> lerp(Color(0xFF181D1A), targetAmbient, 0.30f * tintIntensity)
        themePreset == ThemePreset.BOTANICAL_SAGE -> SageSurface
        else -> lerp(Color(0xFF1A1D21), targetPrimary, 0.10f)
    }
    val targetHigh = when {
        pureAmoledBlack -> lerp(Color(0xFF16181D), targetPrimary, 0.09f)
        songPalette != null -> lerp(Color(0xFF1D2320), targetAmbient, 0.33f * tintIntensity)
        themePreset == ThemePreset.BOTANICAL_SAGE -> SageSurfaceHigh
        else -> lerp(Color(0xFF21242A), targetPrimary, 0.12f)
    }
    val targetSecondaryContainer = when {
        pureAmoledBlack -> lerp(Color(0xFF191D20), targetPrimary, 0.20f)
        songPalette != null -> lerp(Color(0xFF222926), targetPrimary, 0.26f)
        themePreset == ThemePreset.BOTANICAL_SAGE -> SageSecondaryContainer
        else -> lerp(Color(0xFF232830), targetPrimary, 0.24f)
    }

    val animSpec = CadenceMotion.emphasized<Color>(CadenceMotion.ThemeDurationMs)
    val primary by animateColorAsState(targetPrimary, animSpec, label = "theme_primary")
    val ambient by animateColorAsState(targetAmbient, animSpec, label = "theme_ambient")
    val secondary by animateColorAsState(targetSecondary, animSpec, label = "theme_secondary")
    val background by animateColorAsState(targetBg, animSpec, label = "theme_bg")
    val surfaceLow by animateColorAsState(targetLow, animSpec, label = "theme_low")
    val surface by animateColorAsState(targetSurface, animSpec, label = "theme_surface")
    val surfaceHigh by animateColorAsState(targetHigh, animSpec, label = "theme_high")
    val secondaryContainer by animateColorAsState(targetSecondaryContainer, animSpec, label = "theme_sec_container")

    val onAccent = if (primary.luminance() > 0.42f) SageOnPrimary else TextPrimary
    val onSecContainer = if (secondaryContainer.luminance() > 0.55f) SageOnPrimary else lerp(TextPrimary, primary, 0.35f)
    val outlineColor = if (pureAmoledBlack) {
        Color(0xFF343A37)
    } else {
        lerp(OutlineVariant, primary, 0.18f).copy(alpha = 0.80f)
    }

    val colorScheme = darkColorScheme(
        primary = primary,
        onPrimary = onAccent,
        primaryContainer = secondaryContainer,
        onPrimaryContainer = onSecContainer,
        secondary = secondary,
        onSecondary = onAccent,
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = onSecContainer,
        tertiary = secondary,
        background = background,
        onBackground = TextPrimary,
        surface = surface,
        onSurface = TextPrimary,
        surfaceVariant = surfaceHigh,
        onSurfaceVariant = TextSecondary,
        surfaceContainerLowest = background,
        surfaceContainerLow = surfaceLow,
        surfaceContainer = surface,
        surfaceContainerHigh = surfaceHigh,
        surfaceContainerHighest = lerp(surfaceHigh, primary, 0.08f),
        outline = outlineColor,
        outlineVariant = outlineColor,
        error = ErrorCoral,
        onError = OnErrorCoral,
        errorContainer = ErrorContainerDark,
        onErrorContainer = TextPrimary
    )

    val glassBlurAllowed = motion.animatorsEnabled && !motion.lowRam && !motion.powerSave
    val slimTokens = SlimThemeTokens(
        ambientColor = ambient,
        ambientGlowIntensity = ambientGlowIntensity,
        slimLineAccents = slimLineAccents,
        compactRows = compactRows,
        hapticsEnabled = hapticsEnabled,
        pureAmoled = pureAmoledBlack,
        liquidGlass = liquidGlass,
        scrollMotionBlur = scrollMotionBlur && glassBlurAllowed,
        motionEnabled = motion.animatorsEnabled,
        glassBlurAllowed = glassBlurAllowed
    )
    val glassSheen = rememberGlassSheenState(enabled = liquidGlass && glassBlurAllowed)

    CompositionLocalProvider(
        LocalSlimTheme provides slimTokens,
        LocalContentColor provides TextPrimary,
        LocalGlassSheen provides glassSheen
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = EchoTypography,
            shapes = EchoShapes,
            content = content
        )
    }
}
