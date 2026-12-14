package com.example.echomusic.service

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.DatabaseProvider
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@OptIn(UnstableApi::class)
@Singleton
class EchoCacheManager @Inject constructor(
    @ApplicationContext context: Context
) {
    val databaseProvider: DatabaseProvider = StandaloneDatabaseProvider(context)

    private val cacheDir = File(context.cacheDir, "echo_media_cache").apply {
        if (!exists()) mkdirs()
    }

    val simpleCache: SimpleCache = SimpleCache(
        cacheDir,
        LeastRecentlyUsedCacheEvictor(DEFAULT_MAX_CACHE_BYTES),
        databaseProvider
    )

    fun currentCacheSizeBytes(): Long = simpleCache.cacheSpace

    fun removeTrackCache(trackKey: String) {
        if (trackKey.isBlank()) return
        runCatching { simpleCache.removeResource(trackKey) }
    }

    fun clearAllCache() {
        val keys = simpleCache.keys.toList()
        keys.forEach { key ->
            runCatching { simpleCache.removeResource(key) }
        }
    }

    private companion object {
        const val DEFAULT_MAX_CACHE_BYTES = 512L * 1024L * 1024L
    }
}
