package com.example.echomusic.ui.theme

import android.content.Context
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.view.Window
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RenderEffect as ComposeRenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import kotlin.math.abs

/**
 * Shared backdrop recorded by screen content and sampled by glass surfaces floating above
 * it (mini player, now-playing sheet). Glass surfaces draw a blurred, refracted copy of
 * this layer, which is what makes the glass show blurry content instead of a flat tint.
 */
@Stable
class GlassBackdropState(val layer: GraphicsLayer) {
    var positionInRoot: Offset = Offset.Zero
    var hasBackdrop: Boolean = false
    var activeSurfaces by mutableIntStateOf(0)
    var recording: Boolean = false
}

val LocalGlassBackdrop = compositionLocalOf<GlassBackdropState?> { null }

@Composable
fun rememberGlassBackdropState(): GlassBackdropState {
    val layer = rememberGraphicsLayer()
    return remember(layer) { GlassBackdropState(layer) }
}

/**
 * Records this content into the shared backdrop layer while a glass surface is visible.
 * When no glass surface is active it draws straight through with no extra layer cost.
 */
fun Modifier.glassBackdropSource(state: GlassBackdropState): Modifier =
    this
        .onGloballyPositioned { coords ->
            state.positionInRoot = coords.positionInRoot()
            state.hasBackdrop = coords.size.width > 0 && coords.size.height > 0
        }
        .drawWithContent {
            if (state.activeSurfaces <= 0) {
                drawContent()
                return@drawWithContent
            }
            state.recording = true
            try {
                state.layer.record {
                    this@drawWithContent.drawContent()
                }
            } finally {
                state.recording = false
            }
            drawLayer(state.layer)
        }

/**
 * Very subtle sheen driver: the highlight shifts with device tilt (no permission needed,
 * low-rate accelerometer with a smoothing filter). When the phone is flat the highlight
 * stays near the top-left.
 */
@Stable
class GlassSheenState {
    var tiltX by mutableFloatStateOf(0f)
    var tiltY by mutableFloatStateOf(0f)

    fun position(): Float = (0.36f + tiltX * 0.30f + tiltY * 0.14f).coerceIn(0.08f, 0.92f)
}

val LocalGlassSheen = staticCompositionLocalOf { GlassSheenState() }

@Composable
fun rememberGlassSheenState(enabled: Boolean): GlassSheenState {
    val state = remember { GlassSheenState() }
    val context = LocalContext.current
    DisposableEffect(enabled, context) {
        if (!enabled) {
            state.tiltX = 0f
            state.tiltY = 0f
            onDispose { }
        } else {
            val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            val sensor = sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            var smoothX = 0f
            var smoothY = 0f
            val listener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent?) {
                    val values = event?.values ?: return
                    if (values.size < 2) return
                    val nx = (-values[0] / SensorManager.GRAVITY_EARTH).coerceIn(-1f, 1f)
                    val ny = (values[1] / SensorManager.GRAVITY_EARTH).coerceIn(-1f, 1f)
                    smoothX += (nx - smoothX) * 0.16f
                    smoothY += (ny - smoothY) * 0.16f
                    if (abs(smoothX - state.tiltX) > 0.025f) state.tiltX = smoothX
                    if (abs(smoothY - state.tiltY) > 0.025f) state.tiltY = smoothY
                }

                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            }
            val registered = if (sensor != null) {
                runCatching {
                    sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
                }.getOrDefault(false)
            } else false
            onDispose {
                if (registered) runCatching { sm?.unregisterListener(listener) }
            }
        }
    }
    return state
}

/**
 * AGSL runtime shader for the Liquid Glass lens effect (API 33+).
 *
 * Given the blurred backdrop as `content`, it bends the samples near the rounded rim
 * (refraction), adds a bright specular rim on the top/left edge, a soft fresnel accent
 * glow around the edge, a subtle inner shadow on the bottom/right, and a faint moving
 * sheen band.
 */
internal const val AGSL_GLASS = """
uniform shader content;
uniform float2 uSize;
uniform float2 uOrigin;
uniform float3 uAccent;
uniform float2 uSheen;
uniform float uProgress;

float sdRoundBox(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + r;
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
}

half4 main(float2 coord) {
    float2 p = coord - uOrigin;
    float2 halfSize = uSize * 0.5;
    float2 centered = p - halfSize;
    float corner = min(uSize.x, uSize.y) * 0.30;
    float sdf = sdRoundBox(centered, halfSize, corner);
    float inside = -sdf;

    float e = 1.5;
    float gx = sdRoundBox(centered + float2(e, 0.0), halfSize, corner) - sdRoundBox(centered - float2(e, 0.0), halfSize, corner);
    float gy = sdRoundBox(centered + float2(0.0, e), halfSize, corner) - sdRoundBox(centered - float2(0.0, e), halfSize, corner);
    float2 n = normalize(float2(gx, gy) + float2(0.0001, 0.0001));

    float rimWidth = 24.0;
    float edge = clamp(inside / rimWidth, 0.0, 1.0);
    float rim = (1.0 - edge) * (1.0 - edge);

    float bend = 13.0 * rim;
    float2 samplePos = coord + n * bend;
    half4 base = content.eval(samplePos);
    float3 col = float3(base.rgb);

    float3 lightDir = normalize(float3(-0.45, -0.85, 0.0));
    float topLeft = clamp(dot(float3(n, 0.0), lightDir), 0.0, 1.0);
    float spec = pow(topLeft, 2.5) * rim;
    float fresnel = rim * (0.35 + 0.65 * clamp(dot(float3(n, 0.0), lightDir) * 0.5 + 0.5, 0.0, 1.0));

    float3 shadeDir = normalize(float3(0.5, 0.85, 0.0));
    float shadeSide = clamp(dot(float3(n, 0.0), shadeDir) * 0.5 + 0.5, 0.0, 1.0);
    float innerShade = rim * shadeSide * 0.32;

    col = col * (1.0 - innerShade);
    col += uAccent * fresnel * 0.22;
    col += float3(1.0) * spec * 0.62;

    float diag = (p.x + p.y) / max(uSize.x + uSize.y, 1.0);
    float band = (diag - uSheen.x) * 7.0;
    float sheen = exp(-band * band) * 0.065 * (0.35 + 0.65 * rim) * uProgress;
    col += float3(1.0) * sheen;

    return half4(half3(col), base.a);
}
"""

/**
 * Caches the RenderEffect chain (blur + AGSL refraction) for a glass layer and keeps
 * small per-frame uniforms (sheen, progress, accent) up to date without rebuilding it.
 */
internal class GlassEffectHolder {
    private var cachedKey: String = ""
    private var effect: ComposeRenderEffect? = null
    private var shader: RuntimeShader? = null
    private var shaderFailed = false
    var shaderActive: Boolean = false
        private set

    fun obtain(
        layerWidth: Int,
        layerHeight: Int,
        pad: Float,
        blurPx: Float,
        accent: Color,
        useShader: Boolean,
        useBlur: Boolean
    ): ComposeRenderEffect? {
        // Accent/sheen/progress update through shader uniforms, so they are not part of the key.
        val key = "$layerWidth|$layerHeight|${pad.toInt()}|${blurPx.toInt()}|$useShader|$useBlur"
        if (key == cachedKey) return effect
        cachedKey = key
        var built: ComposeRenderEffect? = null
        shaderActive = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            built = runCatching {
                val tile = Shader.TileMode.CLAMP
                val blur = if (useBlur) {
                    android.graphics.RenderEffect.createBlurEffect(blurPx, blurPx, tile)
                } else null
                var shaderEffect: android.graphics.RenderEffect? = null
                if (useShader && !shaderFailed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val runtime = runCatching {
                        val rs = RuntimeShader(AGSL_GLASS)
                        rs.setFloatUniform("uSize", layerWidth.toFloat(), layerHeight.toFloat())
                        rs.setFloatUniform("uOrigin", pad, pad)
                        rs.setFloatUniform("uAccent", accent.red, accent.green, accent.blue)
                        rs.setFloatUniform("uSheen", 0.36f, 0f)
                        rs.setFloatUniform("uProgress", 1f)
                        val eff = android.graphics.RenderEffect.createRuntimeShaderEffect(rs, "content")
                        rs to eff
                    }.onFailure { shaderFailed = true }.getOrNull()
                    if (runtime != null) {
                        shader = runtime.first
                        shaderEffect = runtime.second
                        shaderActive = true
                    }
                }
                val combined = when {
                    shaderEffect != null && blur != null ->
                        android.graphics.RenderEffect.createChainEffect(shaderEffect, blur)
                    shaderEffect != null -> shaderEffect
                    blur != null -> blur
                    else -> null
                }
                combined?.asComposeRenderEffect()
            }.getOrNull()
        }
        effect = built
        return built
    }

    fun updateShader(accent: Color, sheenPos: Float, progress: Float) {
        if (!shaderActive) return
        val rs = shader ?: return
        runCatching {
            rs.setFloatUniform("uAccent", accent.red, accent.green, accent.blue)
            rs.setFloatUniform("uSheen", sheenPos, 0f)
            rs.setFloatUniform("uProgress", progress)
        }
    }
}

/**
 * Applies real system background blur behind a dialog window (API 31+) so AlertDialogs
 * and other dialog windows show blurred app content through their translucent surface.
 * No-op on older Android or when the glass style is off.
 */
@Composable
fun Modifier.glassDialogWindow(blurDp: Dp = 28.dp): Modifier {
    val tokens = LocalSlimTheme.current
    if (!tokens.liquidGlass) return this
    val view = LocalView.current
    val density = LocalDensity.current
    val blurPx = with(density) { blurDp.roundToPx() }
    val allow = tokens.glassBlurAllowed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    DisposableEffect(view, blurPx, allow) {
        val window = if (allow) runCatching { findDialogWindow(view) }.getOrNull() else null
        val applied = if (window != null) {
            runCatching {
                window.setBackgroundBlurRadius(blurPx)
                true
            }.getOrDefault(false)
        } else false
        onDispose {
            if (applied) runCatching { window?.setBackgroundBlurRadius(0) }
        }
    }
    return this
}

private fun findDialogWindow(view: android.view.View): Window? {
    var parent: Any? = view.parent
    var guard = 0
    while (parent != null && guard < 32) {
        if (parent is DialogWindowProvider) return parent.window
        parent = (parent as? android.view.View)?.parent
        guard++
    }
    return null
}
