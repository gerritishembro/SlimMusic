package com.example.echomusic.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.echomusic.domain.model.AudioQuality
import com.example.echomusic.domain.model.StreamEngine
import com.example.echomusic.domain.model.ThemePreset
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.echoDataStore: DataStore<Preferences> by preferencesDataStore(name = "echo_settings")

@Singleton
class DataStoreManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private object Keys {
        val AUDIO_QUALITY = stringPreferencesKey("audio_quality")
        val THEME_PRESET = stringPreferencesKey("theme_preset")
        val DYNAMIC_ARTWORK_ACCENT = booleanPreferencesKey("dynamic_artwork_accent")
        val PURE_AMOLED_BLACK = booleanPreferencesKey("pure_amoled_black")
        val GAPLESS_PLAYBACK = booleanPreferencesKey("gapless_playback")
        val MAX_CACHE_MB = intPreferencesKey("max_cache_mb")
        val SLEEP_TIMER_END_MS = longPreferencesKey("sleep_timer_end_ms")
        val CROSSFADE_SECONDS = intPreferencesKey("crossfade_seconds")
        val PLAYBACK_SPEED_X100 = intPreferencesKey("playback_speed_x100")
        val AMBIENT_GLOW_PERCENT = intPreferencesKey("ambient_glow_percent")
        val SLIM_LINE_ACCENTS = booleanPreferencesKey("slim_line_accents")
        val COMPACT_ROWS = booleanPreferencesKey("compact_rows")
        val AUTO_PLAY_VIDEO = booleanPreferencesKey("auto_play_video")
        val HAPTICS_ENABLED = booleanPreferencesKey("haptics_enabled")
        val STREAM_ENGINE = stringPreferencesKey("stream_engine")
        val CROSS_SOURCE_FALLBACK = booleanPreferencesKey("cross_source_fallback")
        val PREVENT_KILLING = booleanPreferencesKey("prevent_killing")
        val LIQUID_GLASS = booleanPreferencesKey("liquid_glass")
        val SCROLL_MOTION_BLUR = booleanPreferencesKey("scroll_motion_blur")
    }

    val audioQuality: Flow<AudioQuality> = context.echoDataStore.data.map { prefs ->
        AudioQuality.fromRaw(prefs[Keys.AUDIO_QUALITY])
    }

    val themePreset: Flow<ThemePreset> = context.echoDataStore.data.map { prefs ->
        ThemePreset.fromRaw(prefs[Keys.THEME_PRESET])
    }

    val dynamicArtworkAccent: Flow<Boolean> = context.echoDataStore.data.map { prefs ->
        prefs[Keys.DYNAMIC_ARTWORK_ACCENT] ?: true
    }

    val pureAmoledBlack: Flow<Boolean> = context.echoDataStore.data.map { prefs ->
        prefs[Keys.PURE_AMOLED_BLACK] ?: false
    }

    val gaplessPlayback: Flow<Boolean> = context.echoDataStore.data.map { prefs ->
        prefs[Keys.GAPLESS_PLAYBACK] ?: true
    }

    val maxCacheSizeMb: Flow<Int> = context.echoDataStore.data.map { prefs ->
        prefs[Keys.MAX_CACHE_MB] ?: 512
    }

    val sleepTimerEndMs: Flow<Long?> = context.echoDataStore.data.map { prefs ->
        prefs[Keys.SLEEP_TIMER_END_MS]?.takeIf { it > 0L }
    }

    val crossfadeSeconds: Flow<Int> = context.echoDataStore.data.map { prefs ->
        (prefs[Keys.CROSSFADE_SECONDS] ?: 0).coerceIn(0, 12)
    }

    val playbackSpeed: Flow<Float> = context.echoDataStore.data.map { prefs ->
        ((prefs[Keys.PLAYBACK_SPEED_X100] ?: 100).coerceIn(50, 200)) / 100f
    }

    val ambientGlowIntensity: Flow<Float> = context.echoDataStore.data.map { prefs ->
        ((prefs[Keys.AMBIENT_GLOW_PERCENT] ?: 65).coerceIn(0, 100)) / 100f
    }

    val slimLineAccents: Flow<Boolean> = context.echoDataStore.data.map { prefs ->
        prefs[Keys.SLIM_LINE_ACCENTS] ?: true
    }

    val compactRows: Flow<Boolean> = context.echoDataStore.data.map { prefs ->
        prefs[Keys.COMPACT_ROWS] ?: false
    }

    val autoPlayVideo: Flow<Boolean> = context.echoDataStore.data.map { prefs ->
        prefs[Keys.AUTO_PLAY_VIDEO] ?: true
    }

    val hapticsEnabled: Flow<Boolean> = context.echoDataStore.data.map { prefs ->
        prefs[Keys.HAPTICS_ENABLED] ?: true
    }

    val streamEngine: Flow<StreamEngine> = context.echoDataStore.data.map { prefs ->
        StreamEngine.fromRaw(prefs[Keys.STREAM_ENGINE])
    }

    val crossSourceFallback: Flow<Boolean> = context.echoDataStore.data.map { prefs ->
        prefs[Keys.CROSS_SOURCE_FALLBACK] ?: true
    }

    val preventKilling: Flow<Boolean> = context.echoDataStore.data.map { prefs ->
        prefs[Keys.PREVENT_KILLING] ?: true
    }

    val liquidGlass: Flow<Boolean> = context.echoDataStore.data.map { prefs ->
        prefs[Keys.LIQUID_GLASS] ?: false
    }

    val scrollMotionBlur: Flow<Boolean> = context.echoDataStore.data.map { prefs ->
        prefs[Keys.SCROLL_MOTION_BLUR] ?: true
    }

    suspend fun setAudioQuality(quality: AudioQuality) {
        context.echoDataStore.edit { it[Keys.AUDIO_QUALITY] = quality.name }
    }

    suspend fun setThemePreset(preset: ThemePreset) {
        context.echoDataStore.edit { it[Keys.THEME_PRESET] = preset.name }
    }

    suspend fun setDynamicArtworkAccent(enabled: Boolean) {
        context.echoDataStore.edit { it[Keys.DYNAMIC_ARTWORK_ACCENT] = enabled }
    }

    suspend fun setPureAmoledBlack(enabled: Boolean) {
        context.echoDataStore.edit { it[Keys.PURE_AMOLED_BLACK] = enabled }
    }

    suspend fun setGaplessPlayback(enabled: Boolean) {
        context.echoDataStore.edit { it[Keys.GAPLESS_PLAYBACK] = enabled }
    }

    suspend fun setMaxCacheSizeMb(sizeMb: Int) {
        context.echoDataStore.edit { it[Keys.MAX_CACHE_MB] = sizeMb.coerceIn(128, 4096) }
    }

    suspend fun setSleepTimerEndMs(endMs: Long?) {
        context.echoDataStore.edit { prefs ->
            if (endMs == null) prefs.remove(Keys.SLEEP_TIMER_END_MS)
            else prefs[Keys.SLEEP_TIMER_END_MS] = endMs
        }
    }

    suspend fun setCrossfadeSeconds(seconds: Int) {
        context.echoDataStore.edit { it[Keys.CROSSFADE_SECONDS] = seconds.coerceIn(0, 12) }
    }

    suspend fun setPlaybackSpeed(speed: Float) {
        context.echoDataStore.edit { it[Keys.PLAYBACK_SPEED_X100] = (speed * 100f).toInt().coerceIn(50, 200) }
    }

    suspend fun setAmbientGlowIntensity(intensity: Float) {
        context.echoDataStore.edit { it[Keys.AMBIENT_GLOW_PERCENT] = (intensity * 100f).toInt().coerceIn(0, 100) }
    }

    suspend fun setSlimLineAccents(enabled: Boolean) {
        context.echoDataStore.edit { it[Keys.SLIM_LINE_ACCENTS] = enabled }
    }

    suspend fun setCompactRows(enabled: Boolean) {
        context.echoDataStore.edit { it[Keys.COMPACT_ROWS] = enabled }
    }

    suspend fun setAutoPlayVideo(enabled: Boolean) {
        context.echoDataStore.edit { it[Keys.AUTO_PLAY_VIDEO] = enabled }
    }

    suspend fun setHapticsEnabled(enabled: Boolean) {
        context.echoDataStore.edit { it[Keys.HAPTICS_ENABLED] = enabled }
    }

    suspend fun setStreamEngine(engine: StreamEngine) {
        context.echoDataStore.edit { it[Keys.STREAM_ENGINE] = engine.name }
    }

    suspend fun setCrossSourceFallback(enabled: Boolean) {
        context.echoDataStore.edit { it[Keys.CROSS_SOURCE_FALLBACK] = enabled }
    }

    suspend fun setPreventKilling(enabled: Boolean) {
        context.echoDataStore.edit { it[Keys.PREVENT_KILLING] = enabled }
    }

    suspend fun setLiquidGlass(enabled: Boolean) {
        context.echoDataStore.edit { it[Keys.LIQUID_GLASS] = enabled }
    }

    suspend fun setScrollMotionBlur(enabled: Boolean) {
        context.echoDataStore.edit { it[Keys.SCROLL_MOTION_BLUR] = enabled }
    }
}
