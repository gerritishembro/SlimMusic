package com.example.echomusic.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import coil3.ImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Precision
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Immutable
data class SongThemePalette(
    val primary: Color,
    val ambient: Color,
    val secondary: Color = primary
)

object PaletteExtractor {
    private const val PREFS_NAME = "slim_palette_cache"
    private const val MAX_DISK_ENTRIES = 240
    private val memoryCache = LruCache<String, SongThemePalette>(128)

    fun getCachedPalette(context: Context, artworkUrl: String?): SongThemePalette? {
        val key = artworkUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        memoryCache.get(key)?.let { return it }

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(cacheKey(key), null) ?: return null
        val parts = raw.split('|')
        if (parts.size != 3) return null
        val primary = parts[0].toIntOrNull() ?: return null
        val ambient = parts[1].toIntOrNull() ?: return null
        val secondary = parts[2].toIntOrNull() ?: return null

        return SongThemePalette(
            primary = Color(primary),
            ambient = Color(ambient),
            secondary = Color(secondary)
        ).also { memoryCache.put(key, it) }
    }

    suspend fun extractSongPalette(
        context: Context,
        imageLoader: ImageLoader,
        artworkUrl: String?
    ): SongThemePalette? {
        val key = artworkUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        getCachedPalette(context, key)?.let { return it }

        return withContext(Dispatchers.IO) {
            getCachedPalette(context, key)?.let { return@withContext it }

            runCatching {
                val request = ImageRequest.Builder(context)
                    .data(key)
                    .allowHardware(false)
                    .size(32)
                    .precision(Precision.INEXACT)
                    .build()
                val result = imageLoader.execute(request) as? SuccessResult ?: return@runCatching null
                val rawBitmap: Bitmap = result.image.toBitmap()
                val tinyBitmap = if (rawBitmap.width > 32 || rawBitmap.height > 32) {
                    Bitmap.createScaledBitmap(rawBitmap, 32, 32, true)
                } else {
                    rawBitmap
                }
                val palette = Palette.from(tinyBitmap)
                    .maximumColorCount(12)
                    .generate()

                val primaryRaw = palette.vibrantSwatch?.rgb
                    ?: palette.lightVibrantSwatch?.rgb
                    ?: palette.dominantSwatch?.rgb
                    ?: palette.mutedSwatch?.rgb
                    ?: return@runCatching null

                val ambientRaw = palette.darkVibrantSwatch?.rgb
                    ?: palette.dominantSwatch?.rgb
                    ?: palette.darkMutedSwatch?.rgb
                    ?: primaryRaw

                val secondaryRaw = palette.lightVibrantSwatch?.rgb
                    ?: palette.mutedSwatch?.rgb
                    ?: primaryRaw

                val hslPrimary = FloatArray(3)
                ColorUtils.colorToHSL(primaryRaw, hslPrimary)
                hslPrimary[1] = hslPrimary[1].coerceIn(0.40f, 0.85f)
                hslPrimary[2] = hslPrimary[2].coerceIn(0.58f, 0.76f)

                val hslAmbient = FloatArray(3)
                ColorUtils.colorToHSL(ambientRaw, hslAmbient)
                hslAmbient[1] = hslAmbient[1].coerceIn(0.32f, 0.80f)
                hslAmbient[2] = hslAmbient[2].coerceIn(0.28f, 0.46f)

                val hslSecondary = FloatArray(3)
                ColorUtils.colorToHSL(secondaryRaw, hslSecondary)
                hslSecondary[1] = hslSecondary[1].coerceIn(0.30f, 0.72f)
                hslSecondary[2] = hslSecondary[2].coerceIn(0.52f, 0.72f)

                val extracted = SongThemePalette(
                    primary = Color(ColorUtils.HSLToColor(hslPrimary)),
                    ambient = Color(ColorUtils.HSLToColor(hslAmbient)),
                    secondary = Color(ColorUtils.HSLToColor(hslSecondary))
                )
                saveToCache(context, key, extracted)
                extracted
            }.getOrNull()
        }
    }

    suspend fun prefetchPalette(
        context: Context,
        imageLoader: ImageLoader,
        artworkUrl: String?
    ) {
        if (artworkUrl.isNullOrBlank()) return
        if (getCachedPalette(context, artworkUrl) != null) return
        extractSongPalette(context, imageLoader, artworkUrl)
    }

    private fun saveToCache(context: Context, url: String, palette: SongThemePalette) {
        memoryCache.put(url, palette)
        runCatching {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val editor = prefs.edit()
            if (prefs.all.size > MAX_DISK_ENTRIES) {
                prefs.all.keys.take(60).forEach { editor.remove(it) }
            }
            val encoded = "${palette.primary.toArgb()}|${palette.ambient.toArgb()}|${palette.secondary.toArgb()}"
            editor.putString(cacheKey(url), encoded).apply()
        }
    }

    private fun cacheKey(url: String): String = "pal_${url.hashCode().toUInt().toString(16)}"
}
