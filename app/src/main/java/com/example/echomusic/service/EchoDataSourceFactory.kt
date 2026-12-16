package com.example.echomusic.service

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.okhttp.OkHttpDataSource
import com.example.echomusic.core.CacheResolveDecision
import com.example.echomusic.core.CachedStreamEntry
import com.example.echomusic.core.StreamCacheStore
import com.example.echomusic.data.remote.StreamRequestHeaders
import com.example.echomusic.data.repository.MusicRepository
import com.example.echomusic.domain.model.StreamResolution
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@OptIn(UnstableApi::class)
@Singleton
class EchoDataSourceFactory @Inject constructor(
    @ApplicationContext context: Context,
    okHttpClient: OkHttpClient,
    private val cacheManager: EchoCacheManager,
    private val musicRepository: MusicRepository
) {
    // Stream cache, failed-URL table, expiry and fallback policy run in the Rust core
    // (with an identical Kotlin fallback when the native library is unavailable).
    private val streamCache: StreamCacheStore = StreamCacheStore.create()

    private val streamOkHttpClient: OkHttpClient = okHttpClient.newBuilder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(22, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .followRedirects(true)
        .addInterceptor(StreamRequestHeaders.createPlaybackInterceptor())
        .build()

    private val httpFactory: OkHttpDataSource.Factory = OkHttpDataSource.Factory(streamOkHttpClient)
        .setUserAgent(StreamRequestHeaders.CHROME_USER_AGENT)

    private val upstreamFactory: DataSource.Factory = DefaultDataSource.Factory(context, httpFactory)

    private val resolvingPlaybackFactory = ResolvingDataSource.Factory(upstreamFactory) { dataSpec ->
        resolveDataSpec(dataSpec, allowHlsRedirect = true)
    }

    private val resolvingDownloadFactory = ResolvingDataSource.Factory(upstreamFactory) { dataSpec ->
        resolveDataSpec(dataSpec, allowHlsRedirect = false)
    }

    private val playbackCacheFactory: CacheDataSource.Factory = CacheDataSource.Factory()
        .setCache(cacheManager.simpleCache)
        .setUpstreamDataSourceFactory(resolvingPlaybackFactory)
        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

    val cacheDataSourceFactory: CacheDataSource.Factory = CacheDataSource.Factory()
        .setCache(cacheManager.simpleCache)
        .setUpstreamDataSourceFactory(resolvingPlaybackFactory)
        .setCacheWriteDataSinkFactory(null)
        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

    fun createPlaybackDataSourceFactory(): DataSource.Factory = playbackCacheFactory

    /**
     * HLS playlists and segments MUST bypass SimpleCache so segment URLs and playlists
     * don't collide in disk cache or serve stale expired manifest responses.
     */
    fun createHlsDataSourceFactory(): DataSource.Factory = resolvingPlaybackFactory

    fun createDownloadDataSourceFactory(): CacheDataSource.Factory {
        return CacheDataSource.Factory()
            .setCache(cacheManager.simpleCache)
            .setUpstreamDataSourceFactory(resolvingDownloadFactory)
            .setCacheWriteDataSinkFactory(null)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }

    fun putCachedResolution(videoId: String, streamUrl: String, preferVideo: Boolean = false) {
        putCachedResolution(
            videoId = videoId,
            resolution = StreamResolution(
                streamUrl = streamUrl,
                mimeType = null,
                bitrate = 0,
                fallbackUrls = emptyList(),
                isHls = false
            ),
            preferVideo = preferVideo
        )
    }

    fun putCachedResolution(videoId: String, resolution: StreamResolution, preferVideo: Boolean = false) {
        val urls = (listOf(resolution.streamUrl) + resolution.fallbackUrls)
            .filter { it.isNotBlank() }
            .distinct()
        if (urls.isEmpty()) return
        if (resolution.requestHeaders.isNotEmpty()) {
            urls.forEach { url ->
                StreamRequestHeaders.registerUrlHeaders(url, resolution.requestHeaders)
            }
        }
        val compAudio = resolution.companionAudioUrl?.takeIf { it.isNotBlank() }
        if (compAudio != null && resolution.companionAudioHeaders.isNotEmpty()) {
            StreamRequestHeaders.registerUrlHeaders(compAudio, resolution.companionAudioHeaders)
        }
        val key = StreamCacheStore.cacheKey(videoId, preferVideo)
        if (compAudio != null) {
            // A fresh resolution can point at a different companion audio URL/codec.
            // Drop old companion audio bytes so they are never stitched onto the new stream.
            cacheManager.removeTrackCache("${videoId}_ca")
        }
        val diskKey = trackMediaCacheKey(videoId, preferVideo)
        val previousPrimary = streamCache.put(
            key = key,
            entry = CachedStreamEntry(
                urls = urls,
                resolvedAtMs = System.currentTimeMillis(),
                isHls = resolution.isHls,
                hasVideo = resolution.hasVideo,
                highlightStartMs = resolution.highlightStartMs,
                companionAudioUrl = compAudio
            )
        )
        if (previousPrimary != null && previousPrimary != urls.first()) {
            // Never stitch bytes from a new stream URL/codec onto cached prefix from a previous URL
            cacheManager.removeTrackCache(diskKey)
        }
    }

    fun getCachedResolution(videoId: String, preferVideo: Boolean = false): String? =
        getCachedEntry(videoId, preferVideo)?.urls?.firstOrNull()

    fun getCachedEntry(videoId: String, preferVideo: Boolean = false): CachedStreamEntry? =
        streamCache.getValidEntry(
            videoId,
            preferVideo,
            System.currentTimeMillis(),
            EXPIRY_SAFETY_BUFFER_MS
        )

    fun getFailedUrls(videoId: String): Set<String> =
        streamCache.failedUrls(videoId, System.currentTimeMillis())

    fun recordFailedUrl(videoId: String, url: String) {
        if (url.isBlank()) return
        streamCache.recordFailed(videoId, url, System.currentTimeMillis())
    }

    fun clearTrackCache(videoId: String) {
        cacheManager.removeTrackCache(trackMediaCacheKey(videoId, false))
        cacheManager.removeTrackCache(trackMediaCacheKey(videoId, true))
        cacheManager.removeTrackCache("${videoId}_ca")
    }

    fun advanceFallbackOrInvalidate(videoId: String, preferVideo: Boolean = false): String? {
        clearTrackCache(videoId)
        val outcome = streamCache.advanceFallback(
            videoId,
            preferVideo,
            System.currentTimeMillis(),
            EXPIRY_SAFETY_BUFFER_MS
        )
        outcome.staleUrls.forEach { StreamRequestHeaders.clearUrlHeaders(it) }
        return outcome.nextUrl
    }

    fun invalidateResolvedUrl(videoId: String) {
        clearTrackCache(videoId)
        val stale = streamCache.invalidate(videoId, System.currentTimeMillis())
        stale.forEach { StreamRequestHeaders.clearUrlHeaders(it) }
    }

    fun preloadProgressiveHead(
        videoId: String,
        resolvedUrl: String,
        preferVideo: Boolean = false,
        startByteOffset: Long = 0L
    ) {
        if (getCachedResolution(videoId, preferVideo) == null) {
            putCachedResolution(videoId, resolvedUrl, preferVideo)
        }
        val diskKey = trackMediaCacheKey(videoId, preferVideo)
        val safeOffset = startByteOffset.coerceAtLeast(0L)
        val cachedBytes = runCatching {
            cacheManager.simpleCache.getCachedBytes(diskKey, safeOffset, PRELOAD_BYTES)
        }.getOrDefault(0L)
        if (cachedBytes >= PRELOAD_MIN_READY_BYTES) return

        runCatching {
            val dataSource = playbackCacheFactory.createDataSource()
            val dataSpec = DataSpec.Builder()
                .setUri(resolvedUrl.toUri())
                .setKey(diskKey)
                .setPosition(safeOffset)
                .setLength(PRELOAD_BYTES)
                .build()
            CacheWriter(dataSource, dataSpec, null, null).cache()
        }.onFailure {
            Log.d(TAG, "Preload head skipped/stopped for $videoId: ${it.message}")
        }
    }

    /**
     * Copies any contiguous cached prefix bytes from SimpleCache into [targetPartFile] if the cached
     * resolution matches [expectedStreamUrl], so fast downloads reuse already-streamed/preloaded chunks
     * without corrupting mixed streams.
     */
    fun copyCachedPrefixToFile(
        videoId: String,
        preferVideo: Boolean,
        expectedStreamUrl: String,
        totalBytes: Long,
        targetPartFile: java.io.File
    ): Long {
        if (totalBytes <= 0L) return 0L
        val cachedEntry = getCachedEntry(videoId, preferVideo) ?: return 0L
        if (cachedEntry.urls.firstOrNull() != expectedStreamUrl) return 0L
        val diskKey = trackMediaCacheKey(videoId, preferVideo)
        return runCatching {
            val contiguous = cacheManager.simpleCache.getCachedBytes(diskKey, 0L, totalBytes)
            if (contiguous <= 0L) return@runCatching 0L
            val spec = DataSpec.Builder()
                .setUri(expectedStreamUrl.toUri())
                .setKey(diskKey)
                .setPosition(0L)
                .setLength(contiguous)
                .build()
            val readOnlyCache = CacheDataSource.Factory()
                .setCache(cacheManager.simpleCache)
                .setUpstreamDataSourceFactory(null)
                .setCacheWriteDataSinkFactory(null)
                .createDataSource()
            var copied = 0L
            try {
                readOnlyCache.open(spec)
                java.io.RandomAccessFile(targetPartFile, "rw").use { raf ->
                    raf.seek(0L)
                    val buffer = ByteArray(32 * 1024)
                    while (copied < contiguous) {
                        val toRead = minOf(buffer.size.toLong(), contiguous - copied).toInt()
                        val n = readOnlyCache.read(buffer, 0, toRead)
                        if (n <= 0) break
                        raf.write(buffer, 0, n)
                        copied += n
                    }
                }
            } finally {
                runCatching { readOnlyCache.close() }
            }
            copied
        }.getOrDefault(0L)
    }

    private fun resolveDataSpec(dataSpec: DataSpec, allowHlsRedirect: Boolean): DataSpec {
        val uri = dataSpec.uri
        if (uri.scheme != ECHO_SCHEME) {
            return dataSpec
        }

        val videoId = uri.pathSegments.firstOrNull()?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.takeIf { it.isNotBlank() }
            ?: throw IOException("Invalid echo stream URI: $uri")
        val titleHint = uri.getQueryParameter(PARAM_TITLE)
        val artistHint = uri.getQueryParameter(PARAM_ARTIST)
        val preferVideo = uri.getQueryParameter(PARAM_VIDEO) == "1"
        val isCompanionAudio = uri.getQueryParameter(PARAM_AUDIO_ONLY) == "1"
        val diskKey = if (isCompanionAudio) "${videoId}_ca" else trackMediaCacheKey(videoId, preferVideo)

        val decision = streamCache.resolve(
            videoId = videoId,
            preferVideo = preferVideo,
            allowHlsRedirect = allowHlsRedirect,
            isCompanionAudio = isCompanionAudio,
            nowMs = System.currentTimeMillis(),
            safetyBufferMs = EXPIRY_SAFETY_BUFFER_MS
        )
        val resolvedUrl: String = when (decision) {
            is CacheResolveDecision.Direct -> decision.url
            is CacheResolveDecision.CompanionAudioUrl -> decision.url
            is CacheResolveDecision.HlsRedirect -> throw HlsStreamRedirectException(videoId, decision.url)
            is CacheResolveDecision.CompanionRedirect -> throw CompanionAudioRedirectException(
                videoId,
                decision.videoUrl,
                decision.audioUrl
            )
            CacheResolveDecision.ResolveFresh ->
                resolveFreshUrl(videoId, titleHint, artistHint, preferVideo, allowHlsRedirect)
        }

        return dataSpec.buildUpon()
            .setUri(resolvedUrl.toUri())
            .setKey(dataSpec.key ?: diskKey)
            .build()
    }

    private fun resolveFreshUrl(
        videoId: String,
        titleHint: String?,
        artistHint: String?,
        preferVideo: Boolean,
        allowHlsRedirect: Boolean
    ): String {
        val excluded = getFailedUrls(videoId)
        val result = runBlocking {
            musicRepository.resolveStream(
                videoId = videoId,
                titleHint = titleHint,
                artistHint = artistHint,
                preferVideo = preferVideo,
                fallbackToAudioIfNoVideo = true,
                excludeUrls = excluded,
                allowHls = allowHlsRedirect
            )
        }
        val stream = result.getOrElse { error ->
            Log.w(TAG, "Stream resolution failed for $videoId", error)
            throw IOException("Failed to resolve stream for $videoId", error)
        }
        putCachedResolution(videoId, stream, preferVideo)
        if (stream.isHls && allowHlsRedirect) {
            throw HlsStreamRedirectException(videoId, stream.streamUrl)
        }
        if (stream.companionAudioUrl != null && allowHlsRedirect) {
            throw CompanionAudioRedirectException(videoId, stream.streamUrl, stream.companionAudioUrl)
        }
        return stream.streamUrl
    }

    class HlsStreamRedirectException(
        val videoId: String,
        val hlsUrl: String
    ) : IOException("Track $videoId requires HLS playback")

    class CompanionAudioRedirectException(
        val videoId: String,
        val videoUrl: String,
        val audioUrl: String
    ) : IOException("Track $videoId requires merged video + audio playback")

    companion object {
        const val ECHO_SCHEME = "echo"
        const val ECHO_STREAM_HOST = "stream"
        private const val PARAM_TITLE = "title"
        private const val PARAM_ARTIST = "artist"
        private const val PARAM_VIDEO = "video"
        private const val PARAM_AUDIO_ONLY = "ca"
        private const val TAG = "EchoDataSource"
        private const val EXPIRY_SAFETY_BUFFER_MS = StreamCacheStore.EXPIRY_SAFETY_BUFFER_MS
        private const val PRELOAD_BYTES = 256L * 1024L
        private const val PRELOAD_MIN_READY_BYTES = 64L * 1024L

        fun trackMediaCacheKey(videoId: String, preferVideo: Boolean): String =
            if (preferVideo) "${videoId}_v" else videoId

        fun streamUri(
            videoId: String,
            title: String? = null,
            artist: String? = null,
            isVideo: Boolean = false
        ): Uri {
            val builder = Uri.Builder()
                .scheme(ECHO_SCHEME)
                .authority(ECHO_STREAM_HOST)
                .appendPath(videoId)
            if (!title.isNullOrBlank()) builder.appendQueryParameter(PARAM_TITLE, title)
            if (!artist.isNullOrBlank()) builder.appendQueryParameter(PARAM_ARTIST, artist)
            if (isVideo) builder.appendQueryParameter(PARAM_VIDEO, "1")
            return builder.build()
        }
    }
}
