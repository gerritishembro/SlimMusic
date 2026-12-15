package com.example.echomusic.data.remote

import android.util.Log
import com.example.echomusic.domain.model.AudioQuality
import com.example.echomusic.domain.model.CollectionType
import com.example.echomusic.domain.model.RemoteCollection
import com.example.echomusic.domain.model.SearchFilter
import com.example.echomusic.domain.model.SearchResults
import com.example.echomusic.domain.model.Song
import com.example.echomusic.domain.model.SourceType
import com.example.echomusic.domain.model.StreamResolution
import com.example.echomusic.domain.model.upgradeArtworkUrl
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.StreamingService
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.services.youtube.YoutubeJavaScriptPlayerManager
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * BravePipe (NewPipe) multi-service extraction engine supporting YouTube, SoundCloud
 * (including SoundCloud v2 API fallback), and Bandcamp via NewPipeExtractor.
 */
@Singleton
class BravePipeNewPipeEngine @Inject constructor(
    private val downloader: NewPipeDownloader,
    okHttpClient: OkHttpClient,
    private val youTubeFallbackExtractor: YouTubeFallbackExtractor
) {
    private val initialized = AtomicBoolean(false)
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }
    private val scApiClient: OkHttpClient = okHttpClient.newBuilder()
        .connectTimeout(3200, TimeUnit.MILLISECONDS)
        .readTimeout(4800, TimeUnit.MILLISECONDS)
        .followRedirects(true)
        .build()

    @Volatile
    private var cachedScClientId: String? = null

    @Volatile
    private var scClientIdFetchedAtMs: Long = 0L

    val youtubeService: StreamingService = ServiceList.YouTube
    val soundCloudService: StreamingService = ServiceList.SoundCloud
    val bandcampService: StreamingService = ServiceList.Bandcamp

    fun ensureInitialized() {
        if (initialized.compareAndSet(false, true)) {
            synchronized(BravePipeNewPipeEngine::class.java) {
                if (runCatching { NewPipe.getDownloader() }.getOrNull() == null) {
                    NewPipe.init(downloader, Localization.DEFAULT, ContentCountry.DEFAULT)
                }
            }
        }
    }

    fun resolveYouTube(
        videoId: String,
        quality: AudioQuality,
        preferVideo: Boolean,
        fallbackToAudioIfNoVideo: Boolean,
        excludeUrls: Set<String>,
        allowHls: Boolean
    ): StreamResolution? {
        ensureInitialized()
        return runCatching {
            val watchUrl = if (videoId.startsWith("http")) videoId else "https://www.youtube.com/watch?v=$videoId"
            val info = StreamInfo.getInfo(youtubeService, watchUrl)
            val highlightMs = computeHighlightStartMs(info)

            val stereoAudioStreams = selectStreamsForQuality(
                info.audioStreams.filter {
                    it.content.isNotBlank() &&
                        YouTubeFallbackExtractor.isPlayableStereoAudioMime(it.format?.mimeType) &&
                        !it.content.contains("manifest", ignoreCase = true)
                },
                quality
            )
            val bestCompanionAudio = stereoAudioStreams.firstOrNull {
                val url = deobfuscateIfNeeded(videoId, it.content)
                url !in excludeUrls &&
                    (it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP || it.deliveryMethod == DeliveryMethod.DASH)
            }?.let { deobfuscateIfNeeded(videoId, it.content) }

            if (preferVideo) {
                val progressiveVideoCandidates = info.videoStreams
                    .filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.content.isNotBlank() }
                    .sortedByDescending { parseResolutionHeight(it.resolution) }
                    .map {
                        val url = deobfuscateIfNeeded(videoId, it.content)
                        YouTubeFallbackExtractor.StreamCandidate(
                            url = url,
                            mimeType = it.format?.mimeType ?: "video/mp4",
                            bitrate = it.bitrate,
                            isHls = false,
                            hasVideo = true
                        )
                    }
                val adaptivePairedCandidates = if (bestCompanionAudio != null) {
                    info.videoOnlyStreams
                        .filter {
                            val mime = it.format?.mimeType?.lowercase().orEmpty()
                            val h = parseResolutionHeight(it.resolution)
                            it.content.isNotBlank() &&
                                (it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP || it.deliveryMethod == DeliveryMethod.DASH) &&
                                !it.content.contains("manifest", ignoreCase = true) &&
                                !mime.contains("av01") &&
                                h >= 144
                        }
                        .sortedByDescending {
                            val h = parseResolutionHeight(it.resolution)
                            val mime = it.format?.mimeType?.lowercase().orEmpty()
                            val h264Bonus = if (mime.contains("mp4") || mime.contains("avc")) 150 else 0
                            h * 1000 + h264Bonus
                        }
                        .take(4)
                        .map {
                            val url = deobfuscateIfNeeded(videoId, it.content)
                            YouTubeFallbackExtractor.StreamCandidate(
                                url = url,
                                mimeType = it.format?.mimeType ?: "video/mp4",
                                bitrate = it.bitrate,
                                isHls = false,
                                hasVideo = true,
                                companionAudioUrl = bestCompanionAudio
                            )
                        }
                } else emptyList()

                val hlsVideoCandidates = if (allowHls) {
                    val hlsStreams = info.videoStreams
                        .filter { it.deliveryMethod == DeliveryMethod.HLS && it.content.isNotBlank() }
                        .sortedByDescending { parseResolutionHeight(it.resolution) }
                        .map {
                            YouTubeFallbackExtractor.StreamCandidate(
                                url = it.content,
                                mimeType = "application/x-mpegURL",
                                bitrate = it.bitrate,
                                isHls = true,
                                hasVideo = true
                            )
                        }
                    val manifest = info.hlsUrl?.takeIf { it.isNotBlank() }?.let {
                        listOf(
                            YouTubeFallbackExtractor.StreamCandidate(
                                url = it,
                                mimeType = "application/x-mpegURL",
                                bitrate = 1_500_000,
                                isHls = true,
                                hasVideo = true
                            )
                        )
                    }.orEmpty()
                    hlsStreams + manifest
                } else emptyList()

                // Prefer progressive muxed <=720p, then HLS (single adaptive connection), then adaptive paired video+audio
                youTubeFallbackExtractor.pickBestCandidate(
                    candidates = progressiveVideoCandidates + hlsVideoCandidates + adaptivePairedCandidates,
                    excludeUrls = excludeUrls,
                    highlightStartMs = highlightMs
                )?.let { return@runCatching it.copy(engineUsed = "BravePipe (NewPipe)") }

                if (!fallbackToAudioIfNoVideo) return@runCatching null
            }

            val progressiveAudio = info.audioStreams
                .filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.content.isNotBlank() }
            val orderedAudioCandidates = selectStreamsForQuality(progressiveAudio, quality).map {
                val url = deobfuscateIfNeeded(videoId, it.content)
                YouTubeFallbackExtractor.StreamCandidate(
                    url = url,
                    mimeType = it.format?.mimeType,
                    bitrate = it.averageBitrate,
                    isHls = false,
                    hasVideo = false
                )
            }

            val dashDirectAudio = info.audioStreams
                .filter {
                    it.deliveryMethod == DeliveryMethod.DASH &&
                        it.content.isNotBlank() &&
                        it.content.startsWith("http", ignoreCase = true) &&
                        !it.content.contains("manifest", ignoreCase = true)
                }
                .let { selectStreamsForQuality(it, quality) }
                .map {
                    val url = deobfuscateIfNeeded(videoId, it.content)
                    YouTubeFallbackExtractor.StreamCandidate(
                        url = url,
                        mimeType = it.format?.mimeType,
                        bitrate = it.averageBitrate,
                        isHls = false,
                        hasVideo = false
                    )
                }

            val muxedCandidates = info.videoStreams
                .filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.content.isNotBlank() }
                .sortedBy { it.bitrate }
                .map {
                    val url = deobfuscateIfNeeded(videoId, it.content)
                    YouTubeFallbackExtractor.StreamCandidate(
                        url = url,
                        mimeType = it.format?.mimeType ?: "video/mp4",
                        bitrate = it.bitrate,
                        isHls = false,
                        hasVideo = true
                    )
                }

            val hlsCandidates = if (allowHls) {
                val audioHls = selectStreamsForQuality(
                    info.audioStreams.filter { it.deliveryMethod == DeliveryMethod.HLS && it.content.isNotBlank() },
                    quality
                ).map {
                    YouTubeFallbackExtractor.StreamCandidate(
                        url = it.content,
                        mimeType = "application/x-mpegURL",
                        bitrate = it.averageBitrate,
                        isHls = true,
                        hasVideo = false
                    )
                }
                val masterHls = info.hlsUrl?.takeIf { it.isNotBlank() }?.let {
                    listOf(
                        YouTubeFallbackExtractor.StreamCandidate(
                            url = it,
                            mimeType = "application/x-mpegURL",
                            bitrate = 256_000,
                            isHls = true,
                            hasVideo = preferVideo
                        )
                    )
                }.orEmpty()
                audioHls + masterHls
            } else emptyList()

            youTubeFallbackExtractor.pickBestCandidate(
                candidates = orderedAudioCandidates + dashDirectAudio + muxedCandidates + hlsCandidates,
                excludeUrls = excludeUrls,
                highlightStartMs = highlightMs
            )?.copy(engineUsed = "BravePipe (NewPipe)")
        }.onFailure {
            Log.d(TAG, "BravePipe/NewPipe YouTube extraction failed for $videoId: ${it.message}")
        }.getOrNull()
    }

    fun resolveSoundCloud(
        scUrl: String,
        quality: AudioQuality,
        excludeUrls: Set<String>,
        allowHls: Boolean
    ): StreamResolution? {
        ensureInitialized()
        val newPipeRes = runCatching {
            val info = StreamInfo.getInfo(soundCloudService, scUrl)
            val progressive = info.audioStreams
                .filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.content.isNotBlank() }
            val orderedProg = selectStreamsForQuality(progressive, quality)
                .sortedBy { if (it.content.contains("/preview/", ignoreCase = true)) 1 else 0 }
                .map {
                    YouTubeFallbackExtractor.StreamCandidate(
                        url = it.content,
                        mimeType = it.format?.mimeType ?: "audio/mpeg",
                        bitrate = it.averageBitrate,
                        isHls = false,
                        hasVideo = false
                    )
                }

            youTubeFallbackExtractor.pickBestCandidate(orderedProg, excludeUrls)
                ?.let { return@runCatching it.copy(engineUsed = "BravePipe SoundCloud") }

            if (allowHls) {
                val hlsStreams = selectStreamsForQuality(
                    info.audioStreams.filter { it.deliveryMethod == DeliveryMethod.HLS && it.content.isNotBlank() },
                    quality
                ).sortedBy { if (it.content.contains("/preview/", ignoreCase = true)) 1 else 0 }
                    .map {
                        YouTubeFallbackExtractor.StreamCandidate(
                            url = it.content,
                            mimeType = "application/x-mpegURL",
                            bitrate = it.averageBitrate,
                            isHls = true,
                            hasVideo = false
                        )
                    }
                val masterHls = info.hlsUrl?.takeIf { it.isNotBlank() }?.let {
                    listOf(
                        YouTubeFallbackExtractor.StreamCandidate(
                            url = it,
                            mimeType = "application/x-mpegURL",
                            bitrate = 128_000,
                            isHls = true,
                            hasVideo = false
                        )
                    )
                }.orEmpty()

                youTubeFallbackExtractor.pickBestCandidate(hlsStreams + masterHls, excludeUrls)
                    ?.let { return@runCatching it.copy(engineUsed = "BravePipe SoundCloud HLS") }
            }
            null
        }.onFailure {
            Log.d(TAG, "NewPipe SoundCloud extraction failed for $scUrl: ${it.message}")
        }.getOrNull()

        if (newPipeRes != null) return newPipeRes
        return resolveSoundCloudViaApiV2(scUrl, excludeUrls, allowHls)
    }

    fun resolveBandcampUrl(
        bcUrl: String,
        quality: AudioQuality,
        excludeUrls: Set<String>
    ): StreamResolution? {
        ensureInitialized()
        return runCatching {
            val info = StreamInfo.getInfo(bandcampService, bcUrl)
            val progressive = info.audioStreams
                .filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.content.isNotBlank() }
            val candidates = selectStreamsForQuality(progressive, quality).map {
                YouTubeFallbackExtractor.StreamCandidate(
                    url = it.content,
                    mimeType = it.format?.mimeType ?: "audio/mpeg",
                    bitrate = it.averageBitrate.takeIf { b -> b > 0 } ?: 128_000,
                    isHls = false,
                    hasVideo = false
                )
            }
            youTubeFallbackExtractor.pickBestCandidate(candidates, excludeUrls)
                ?.copy(engineUsed = "BravePipe Bandcamp")
        }.onFailure {
            Log.d(TAG, "Bandcamp extraction failed for $bcUrl: ${it.message}")
        }.getOrNull()
    }

    fun searchBandcamp(query: String): List<Pair<Song, String>> {
        ensureInitialized()
        return runCatching {
            val qh = bandcampService.searchQHFactory.fromQuery(query, listOf("tracks"), "")
            val info = SearchInfo.getInfo(bandcampService, qh)
            info.relatedItems.filterIsInstance<StreamInfoItem>().mapNotNull { item ->
                val url = item.url?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val encodedBc = java.util.Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(url.toByteArray(Charsets.UTF_8))
                val song = Song(
                    id = "bc_$encodedBc",
                    title = item.name.ifBlank { "Untitled Track" },
                    artist = item.uploaderName?.takeIf { it.isNotBlank() } ?: "Bandcamp Artist",
                    album = "",
                    durationMs = if (item.duration > 0) item.duration * 1000L else 0L,
                    artworkUrl = upgradeArtworkUrl(
                        item.thumbnails.maxByOrNull { it.width.coerceAtLeast(1) * it.height.coerceAtLeast(1) }?.url
                    ),
                    sourceType = SourceType.STREAM,
                    isVideo = false
                )
                song to url
            }
        }.getOrDefault(emptyList())
    }

    private fun resolveSoundCloudViaApiV2(
        scUrl: String,
        excludeUrls: Set<String>,
        allowHls: Boolean
    ): StreamResolution? {
        val clientId = getOrFetchSoundCloudClientId() ?: return null
        return runCatching {
            val encodedUrl = URLEncoder.encode(scUrl, Charsets.UTF_8.name())
            val resolveReq = Request.Builder()
                .url("https://api-v2.soundcloud.com/resolve?url=$encodedUrl&client_id=$clientId")
                .header("User-Agent", StreamRequestHeaders.CHROME_USER_AGENT)
                .get()
                .build()
            scApiClient.newCall(resolveReq).execute().use { resp ->
                if (!resp.isSuccessful) {
                    if (resp.code == 401 || resp.code == 403) cachedScClientId = null
                    return@use null
                }
                val track = json.decodeFromString<ScV2Track>(resp.body?.string().orEmpty())
                val transcodings = track.media?.transcodings.orEmpty()
                    .filter { !it.url.isNullOrBlank() }
                    .sortedBy { tc ->
                        val isProg = tc.format?.protocol == "progressive"
                        val isPreview = tc.snipped == true
                        (if (isPreview) 10 else 0) + (if (isProg) 0 else 2)
                    }

                val candidates = mutableListOf<YouTubeFallbackExtractor.StreamCandidate>()
                for (tc in transcodings) {
                    val isHls = tc.format?.protocol?.contains("hls", ignoreCase = true) == true
                    if (isHls && !allowHls) continue
                    val tcUrl = tc.url ?: continue
                    val sep = if (tcUrl.contains("?")) "&" else "?"
                    val mediaReq = Request.Builder()
                        .url("$tcUrl${sep}client_id=$clientId")
                        .header("User-Agent", StreamRequestHeaders.CHROME_USER_AGENT)
                        .get()
                        .build()
                    val resolvedMediaUrl = runCatching {
                        scApiClient.newCall(mediaReq).execute().use { mResp ->
                            if (!mResp.isSuccessful) return@use null
                            json.decodeFromString<ScV2MediaUrl>(mResp.body?.string().orEmpty()).url
                        }
                    }.getOrNull()?.takeIf { it.isNotBlank() } ?: continue

                    candidates += YouTubeFallbackExtractor.StreamCandidate(
                        url = resolvedMediaUrl,
                        mimeType = if (isHls) "application/x-mpegURL" else tc.format?.mimeType ?: "audio/mpeg",
                        bitrate = 128_000,
                        isHls = isHls,
                        hasVideo = false
                    )
                }

                youTubeFallbackExtractor.pickBestCandidate(candidates, excludeUrls)
                    ?.copy(engineUsed = "BravePipe SoundCloud v2")
            }
        }.onFailure {
            Log.d(TAG, "SoundCloud v2 fallback failed for $scUrl: ${it.message}")
        }.getOrNull()
    }

    private fun getOrFetchSoundCloudClientId(): String? {
        val now = System.currentTimeMillis()
        val cached = cachedScClientId
        if (!cached.isNullOrBlank() && now - scClientIdFetchedAtMs < SC_CLIENT_ID_TTL_MS) {
            return cached
        }
        val fetched = runCatching {
            val pageReq = Request.Builder()
                .url("https://soundcloud.com/")
                .header("User-Agent", StreamRequestHeaders.CHROME_USER_AGENT)
                .get()
                .build()
            val html = scApiClient.newCall(pageReq).execute().use { it.body?.string().orEmpty() }
            val scriptUrls = Regex("https://a-v2\\.sndcdn\\.com/assets/[^\"']+\\.js")
                .findAll(html)
                .map { it.value }
                .toList()
                .reversed()
                .take(4)

            for (scriptUrl in scriptUrls) {
                val jsReq = Request.Builder()
                    .url(scriptUrl)
                    .header("User-Agent", StreamRequestHeaders.CHROME_USER_AGENT)
                    .get()
                    .build()
                val jsBody = runCatching {
                    scApiClient.newCall(jsReq).execute().use { it.body?.string().orEmpty() }
                }.getOrNull().orEmpty()
                val match = Regex("client_id\\s*:\\s*\"([a-zA-Z0-9]{24,40})\"").find(jsBody)
                    ?: Regex("client_id=([a-zA-Z0-9]{24,40})").find(jsBody)
                val cid = match?.groupValues?.getOrNull(1)
                if (!cid.isNullOrBlank()) return@runCatching cid
            }
            null
        }.getOrNull()

        if (!fetched.isNullOrBlank()) {
            cachedScClientId = fetched
            scClientIdFetchedAtMs = now
            return fetched
        }
        return cached
    }

    private fun deobfuscateIfNeeded(videoId: String, url: String): String {
        if (!url.contains("googlevideo.com", ignoreCase = true) || !url.contains("n=")) {
            return url
        }
        return runCatching {
            YoutubeJavaScriptPlayerManager.getUrlWithThrottlingParameterDeobfuscated(videoId, url)
                ?.takeIf { it.isNotBlank() }
                ?: url
        }.getOrDefault(url)
    }

    private fun selectStreamsForQuality(
        streams: List<AudioStream>,
        quality: AudioQuality
    ): List<AudioStream> {
        if (streams.isEmpty()) return emptyList()
        val stereoOnly = streams.filter { YouTubeFallbackExtractor.isPlayableStereoAudioMime(it.format?.mimeType) }
        val pool = stereoOnly.ifEmpty { streams }
        val ranked = pool.sortedWith(
            compareByDescending<AudioStream> { YouTubeFallbackExtractor.audioCodecPreferenceScore(it.format?.mimeType) }
                .thenByDescending { it.averageBitrate }
        )
        val targetKbps = quality.maxBitrateBps / 1000
        return when (quality) {
            AudioQuality.HIGH -> ranked
            AudioQuality.MEDIUM, AudioQuality.LOW -> {
                val withinCap = ranked.filter { it.averageBitrate in 1..targetKbps }
                if (withinCap.isNotEmpty()) withinCap + (ranked - withinCap.toSet())
                else ranked.reversed()
            }
        }
    }

    private fun computeHighlightStartMs(info: StreamInfo): Long {
        val segments = runCatching { info.streamSegments }.getOrNull().orEmpty()
        val chorusRegex = Regex("(chorus|hook|drop|refrain|best|climax|main|refrein)", RegexOption.IGNORE_CASE)
        val matchedSegment = segments.firstOrNull { seg ->
            val title = seg.title.orEmpty()
            chorusRegex.containsMatchIn(title) && seg.startTimeSeconds > 5
        }
        if (matchedSegment != null) {
            return matchedSegment.startTimeSeconds.toLong() * 1000L
        }
        val secondSegment = segments.getOrNull(1)?.takeIf { it.startTimeSeconds in 15..120 }
        if (secondSegment != null) {
            return secondSegment.startTimeSeconds.toLong() * 1000L
        }
        val durationSec = info.duration
        return if (durationSec > 45) {
            ((durationSec * 1000L) * 0.34).toLong().coerceIn(20_000L, 85_000L)
        } else 0L
    }

    private fun parseResolutionHeight(res: String?): Int {
        if (res.isNullOrBlank()) return 0
        return Regex("(\\d+)").find(res)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
    }

    companion object {
        private const val TAG = "BravePipeEngine"
        private const val SC_CLIENT_ID_TTL_MS = 30L * 60L * 1000L
    }
}

@Serializable
private data class ScV2Track(
    val media: ScV2Media? = null
)

@Serializable
private data class ScV2Media(
    val transcodings: List<ScV2Transcoding> = emptyList()
)

@Serializable
private data class ScV2Transcoding(
    val url: String? = null,
    val snipped: Boolean? = null,
    val format: ScV2Format? = null
)

@Serializable
private data class ScV2Format(
    val protocol: String? = null,
    @kotlinx.serialization.SerialName("mime_type")
    val mimeType: String? = null
)

@Serializable
private data class ScV2MediaUrl(
    val url: String? = null
)
