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
    private val resolvedCache = ConcurrentHashMap<String, CachedStreamEntry>()
    private val failedUrlsByTrack = ConcurrentHashMap<String, MutableList<FailedUrlEntry>>()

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
        val key = cacheKey(videoId, preferVideo)
        val previousPrimary = resolvedCache[key]?.urls?.firstOrNull()
        val diskKey = trackMediaCacheKey(videoId, preferVideo)
        if (previousPrimary != null && previousPrimary != urls.first()) {
            // Never stitch bytes from a new stream URL/codec onto cached prefix from a previous URL
            cacheManager.removeTrackCache(diskKey)
        }
        resolvedCache[key] = CachedStreamEntry(
            urls = urls,
            resolvedAtMs = System.currentTimeMillis(),
            isHls = resolution.isHls,
            hasVideo = resolution.hasVideo,
            highlightStartMs = resolution.highlightStartMs,
            companionAudioUrl = compAudio
        )
    }

    fun getCachedResolution(videoId: String, preferVideo: Boolean = false): String? =
        getCachedEntry(videoId, preferVideo)?.urls?.firstOrNull()

    fun getCachedEntry(videoId: String, preferVideo: Boolean = false): CachedStreamEntry? {
        val now = System.currentTimeMillis()
        val entry = resolvedCache[cacheKey(videoId, preferVideo)]
            ?: (if (!preferVideo) null else resolvedCache[cacheKey(videoId, false)])
            ?: return null
        if (now - entry.resolvedAtMs >= URL_TTL_MS) return null
        val primaryUrl = entry.urls.firstOrNull() ?: return null
        if (isUrlExpiredOrNearExpiry(primaryUrl, now)) return null
        return entry
    }

    fun getFailedUrls(videoId: String): Set<String> {
        val now = System.currentTimeMillis()
        val list = failedUrlsByTrack[videoId] ?: return emptySet()
        synchronized(list) {
            list.removeAll { now - it.failedAtMs > FAILED_URL_TTL_MS }
            return list.map { it.url }.toSet()
        }
    }

    fun clearTrackCache(videoId: String) {
        cacheManager.removeTrackCache(trackMediaCacheKey(videoId, false))
        cacheManager.removeTrackCache(trackMediaCacheKey(videoId, true))
        cacheManager.removeTrackCache("${videoId}_ca")
    }

    fun advanceFallbackOrInvalidate(videoId: String, preferVideo: Boolean = false): String? {
        val now = System.currentTimeMillis()
        val key = cacheKey(videoId, preferVideo)
        val entry = resolvedCache[key] ?: resolvedCache[cacheKey(videoId, false)]
        clearTrackCache(videoId)
        if (entry != null) {
            val failedUrl = entry.urls.firstOrNull()
            if (!failedUrl.isNullOrBlank()) {
                recordFailedUrl(videoId, failedUrl, now)
                StreamRequestHeaders.clearUrlHeaders(failedUrl)
            }
            val remaining = entry.urls.drop(1).filter {
                it.isNotBlank() && !isUrlExpiredOrNearExpiry(it, now)
            }
            if (remaining.isNotEmpty() && !entry.isHls && entry.companionAudioUrl == null && now - entry.resolvedAtMs < URL_TTL_MS) {
                resolvedCache[key] = entry.copy(urls = remaining)
                return remaining.first()
            }
        }
        invalidateResolvedUrl(videoId)
        return null
    }

    fun invalidateResolvedUrl(videoId: String) {
        val now = System.currentTimeMillis()
        clearTrackCache(videoId)
        listOf(cacheKey(videoId, false), cacheKey(videoId, true)).forEach { key ->
            resolvedCache.remove(key)?.let { entry ->
                entry.urls.firstOrNull()?.let { firstUrl ->
                    recordFailedUrl(videoId, firstUrl, now)
                    StreamRequestHeaders.clearUrlHeaders(firstUrl)
                }
                entry.companionAudioUrl?.let { compUrl ->
                    recordFailedUrl(videoId, compUrl, now)
                    StreamRequestHeaders.clearUrlHeaders(compUrl)
                }
            }
        }
    }

    private fun recordFailedUrl(videoId: String, url: String, nowMs: Long) {
        val list = failedUrlsByTrack.getOrPut(videoId) { mutableListOf() }
        synchronized(list) {
            list.removeAll { nowMs - it.failedAtMs > FAILED_URL_TTL_MS }
            if (list.none { it.url == url }) {
                list.add(FailedUrlEntry(url, nowMs))
            }
        }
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
        val key = cacheKey(videoId, preferVideo)
        val diskKey = if (isCompanionAudio) "${videoId}_ca" else trackMediaCacheKey(videoId, preferVideo)

        val now = System.currentTimeMillis()
        val cached = resolvedCache[key]
        val resolvedUrl: String = if (
            isCompanionAudio &&
            cached != null &&
            now - cached.resolvedAtMs < URL_TTL_MS &&
            !cached.companionAudioUrl.isNullOrBlank() &&
            !isUrlExpiredOrNearExpiry(cached.companionAudioUrl, now)
        ) {
            cached.companionAudioUrl
        } else if (
            cached != null &&
            now - cached.resolvedAtMs < URL_TTL_MS &&
            (!cached.isHls || allowHlsRedirect)
        ) {
            val url = cached.urls.firstOrNull()?.takeUnless { isUrlExpiredOrNearExpiry(it, now) }
            if (url != null) {
                if (cached.isHls && allowHlsRedirect) {
                    throw HlsStreamRedirectException(videoId, url)
                }
                if (cached.companionAudioUrl != null && allowHlsRedirect) {
                    throw CompanionAudioRedirectException(videoId, url, cached.companionAudioUrl)
                }
                url
            } else {
                resolveFreshUrl(videoId, titleHint, artistHint, preferVideo, allowHlsRedirect)
            }
        } else {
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

    private fun isUrlExpiredOrNearExpiry(url: String, nowMs: Long): Boolean {
        val expireSec = EXPIRE_PARAM_REGEX.find(url)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: return false
        val expireMs = expireSec * 1000L
        return nowMs + EXPIRY_SAFETY_BUFFER_MS >= expireMs
    }

    private fun cacheKey(videoId: String, preferVideo: Boolean): String =
        if (preferVideo) "${videoId}_v" else videoId

    class HlsStreamRedirectException(
        val videoId: String,
        val hlsUrl: String
    ) : IOException("Track $videoId requires HLS playback")

    class CompanionAudioRedirectException(
        val videoId: String,
        val videoUrl: String,
        val audioUrl: String
    ) : IOException("Track $videoId requires merged video + audio playback")

    data class CachedStreamEntry(
        val urls: List<String>,
        val resolvedAtMs: Long,
        val isHls: Boolean,
        val hasVideo: Boolean = false,
        val highlightStartMs: Long = 0L,
        val companionAudioUrl: String? = null
    )

    private data class FailedUrlEntry(
        val url: String,
        val failedAtMs: Long
    )

    companion object {
        const val ECHO_SCHEME = "echo"
        const val ECHO_STREAM_HOST = "stream"
        private const val PARAM_TITLE = "title"
        private const val PARAM_ARTIST = "artist"
        private const val PARAM_VIDEO = "video"
        private const val PARAM_AUDIO_ONLY = "ca"
        private const val TAG = "EchoDataSource"
        private const val URL_TTL_MS = 15L * 60L * 1000L
        private const val EXPIRY_SAFETY_BUFFER_MS = 90L * 1000L
        private const val FAILED_URL_TTL_MS = 2L * 60L * 1000L
        private const val PRELOAD_BYTES = 256L * 1024L
        private const val PRELOAD_MIN_READY_BYTES = 64L * 1024L
        private val EXPIRE_PARAM_REGEX = Regex("(?:[?&]expire=|/expire/)(\\d{9,12})")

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
