package com.example.echomusic.data.remote

import android.util.Log
import com.example.echomusic.domain.model.AudioQuality
import com.example.echomusic.domain.model.StreamResolution
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

enum class StreamProbeOutcome {
    CONFIRMED_OK,
    REJECTED,
    UNKNOWN
}

@Singleton
class YouTubeFallbackExtractor @Inject constructor(
    okHttpClient: OkHttpClient
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val extendedInnertubeExtractor = ExtendedInnertubeExtractor(okHttpClient)

    private val probeExecutor = Executors.newCachedThreadPool { r ->
        Thread(r, "EchoProbe-${System.nanoTime()}").apply { isDaemon = true }
    }

    private val apiClient: OkHttpClient = okHttpClient.newBuilder()
        .connectTimeout(2500, TimeUnit.MILLISECONDS)
        .readTimeout(3800, TimeUnit.MILLISECONDS)
        .retryOnConnectionFailure(true)
        .followRedirects(true)
        .build()

    private val probeClient: OkHttpClient = okHttpClient.newBuilder()
        .connectTimeout(2000, TimeUnit.MILLISECONDS)
        .readTimeout(2400, TimeUnit.MILLISECONDS)
        .retryOnConnectionFailure(true)
        .followRedirects(true)
        .build()

    private val candidateSelector = ExtendedInnertubeExtractor.CandidateSelector { candidates, excludeUrls, highlightMs ->
        pickBestCandidate(candidates, excludeUrls, highlightMs)
    }

    fun resolveDirectInnertube(
        videoId: String,
        quality: AudioQuality,
        preferVideo: Boolean,
        fallbackToAudioIfNoVideo: Boolean,
        excludeUrls: Set<String> = emptySet(),
        allowHls: Boolean = true
    ): StreamResolution? {
        val cleanId = extractCleanVideoId(videoId) ?: return null
        return extendedInnertubeExtractor.resolveDirectClients(
            videoId = cleanId,
            quality = quality,
            preferVideo = preferVideo,
            fallbackToAudioIfNoVideo = fallbackToAudioIfNoVideo,
            excludeUrls = excludeUrls,
            allowHls = allowHls,
            candidateSelector = candidateSelector
        )
    }

    fun resolveDecipheredInnertube(
        videoId: String,
        quality: AudioQuality,
        preferVideo: Boolean,
        fallbackToAudioIfNoVideo: Boolean,
        excludeUrls: Set<String> = emptySet(),
        allowHls: Boolean = true
    ): StreamResolution? {
        val cleanId = extractCleanVideoId(videoId) ?: return null
        return extendedInnertubeExtractor.resolveDecipheredClients(
            videoId = cleanId,
            quality = quality,
            preferVideo = preferVideo,
            fallbackToAudioIfNoVideo = fallbackToAudioIfNoVideo,
            excludeUrls = excludeUrls,
            allowHls = allowHls,
            candidateSelector = candidateSelector
        )
    }

    fun resolveExtendedInnertube(
        videoId: String,
        quality: AudioQuality,
        preferVideo: Boolean,
        fallbackToAudioIfNoVideo: Boolean,
        excludeUrls: Set<String> = emptySet(),
        allowHls: Boolean = true
    ): StreamResolution? {
        val cleanId = extractCleanVideoId(videoId) ?: return null
        return extendedInnertubeExtractor.resolveAllClients(
            videoId = cleanId,
            quality = quality,
            preferVideo = preferVideo,
            fallbackToAudioIfNoVideo = fallbackToAudioIfNoVideo,
            excludeUrls = excludeUrls,
            allowHls = allowHls,
            candidateSelector = candidateSelector
        )
    }

    fun invalidateInnertubeSession() {
        extendedInnertubeExtractor.invalidateVisitorData()
    }

    fun lastFailureReason(videoId: String): String? {
        val cleanId = extractCleanVideoId(videoId) ?: return null
        return extendedInnertubeExtractor.lastFailureReason(cleanId)
    }

    fun resolveFallbackStream(
        videoId: String,
        quality: AudioQuality,
        preferVideo: Boolean,
        fallbackToAudioIfNoVideo: Boolean,
        excludeUrls: Set<String> = emptySet(),
        allowHls: Boolean = true
    ): StreamResolution? {
        val cleanId = extractCleanVideoId(videoId) ?: return null

        extendedInnertubeExtractor.resolveAllClients(
            videoId = cleanId,
            quality = quality,
            preferVideo = preferVideo,
            fallbackToAudioIfNoVideo = fallbackToAudioIfNoVideo,
            excludeUrls = excludeUrls,
            allowHls = allowHls,
            candidateSelector = candidateSelector
        )?.let { return it }

        return resolveProxyMirrors(
            videoId = cleanId,
            quality = quality,
            preferVideo = preferVideo,
            fallbackToAudioIfNoVideo = fallbackToAudioIfNoVideo,
            excludeUrls = excludeUrls,
            allowHls = allowHls
        )
    }

    fun resolveProxyMirrors(
        videoId: String,
        quality: AudioQuality,
        preferVideo: Boolean,
        fallbackToAudioIfNoVideo: Boolean,
        excludeUrls: Set<String> = emptySet(),
        allowHls: Boolean = true
    ): StreamResolution? {
        val cleanId = extractCleanVideoId(videoId) ?: return null
        resolveViaPiped(
            videoId = cleanId,
            quality = quality,
            preferVideo = preferVideo,
            fallbackToAudioIfNoVideo = fallbackToAudioIfNoVideo,
            excludeUrls = excludeUrls,
            allowHls = allowHls
        )?.let { return it }

        return resolveViaInvidious(
            videoId = cleanId,
            quality = quality,
            preferVideo = preferVideo,
            fallbackToAudioIfNoVideo = fallbackToAudioIfNoVideo,
            excludeUrls = excludeUrls,
            allowHls = allowHls
        )
    }

    fun probeStreamUrl(
        url: String,
        explicitHeaders: Map<String, String> = emptyMap()
    ): StreamProbeOutcome {
        if (url.isBlank()) return StreamProbeOutcome.REJECTED
        val httpUrl = url.toHttpUrlOrNull() ?: return StreamProbeOutcome.REJECTED
        return runCatching {
            val reqBuilder = Request.Builder()
                .url(httpUrl)
                .header("Range", "bytes=0-1023")
            StreamRequestHeaders.applyPlaybackHeaders(reqBuilder, httpUrl, explicitHeaders)
            probeClient.newCall(reqBuilder.build()).execute().use { resp ->
                val contentType = resp.header("Content-Type").orEmpty().lowercase()
                when {
                    contentType.contains("text/html") || contentType.contains("application/json") ->
                        StreamProbeOutcome.REJECTED
                    resp.code in 200..299 -> StreamProbeOutcome.CONFIRMED_OK
                    resp.code == 401 || resp.code == 403 || resp.code == 404 || resp.code == 410 || resp.code == 416 ->
                        StreamProbeOutcome.REJECTED
                    else -> StreamProbeOutcome.UNKNOWN
                }
            }
        }.getOrDefault(StreamProbeOutcome.UNKNOWN)
    }

    data class StreamCandidate(
        val url: String,
        val mimeType: String?,
        val bitrate: Int,
        val isHls: Boolean = false,
        val hasVideo: Boolean = false,
        val requestHeaders: Map<String, String> = emptyMap(),
        val companionAudioUrl: String? = null,
        val companionAudioHeaders: Map<String, String> = emptyMap()
    )

    fun pickBestCandidate(
        candidates: List<StreamCandidate>,
        excludeUrls: Set<String>,
        highlightStartMs: Long = 0L
    ): StreamResolution? {
        val filtered = candidates
            .filter { candidate ->
                candidate.url.isNotBlank() &&
                    candidate.url !in excludeUrls &&
                    (candidate.companionAudioUrl == null || candidate.companionAudioUrl !in excludeUrls)
            }
            .distinctBy { it.url to it.companionAudioUrl }
        if (filtered.isEmpty()) return null

        val probeBatch = filtered.take(6)
        val probeResults: List<Pair<StreamCandidate, StreamProbeOutcome>> = if (probeBatch.size == 1) {
            listOf(probeBatch[0] to probeCandidate(probeBatch[0]))
        } else {
            runCatching {
                val tasks = probeBatch.map { cand ->
                    Callable { cand to probeCandidate(cand) }
                }
                val futures = probeExecutor.invokeAll(tasks, 2600L, TimeUnit.MILLISECONDS)
                probeBatch.mapIndexed { idx, cand ->
                    val f = futures[idx]
                    if (f.isDone && !f.isCancelled) {
                        runCatching { f.get() }.getOrDefault(cand to StreamProbeOutcome.UNKNOWN)
                    } else {
                        f.cancel(true)
                        cand to StreamProbeOutcome.UNKNOWN
                    }
                }
            }.getOrElse {
                probeBatch.map { it to StreamProbeOutcome.UNKNOWN }
            }
        }

        val rejectedUrls = HashSet<String>()
        var firstConfirmed: StreamCandidate? = null
        var firstUnrejected: StreamCandidate? = null

        for ((cand, outcome) in probeResults) {
            when (outcome) {
                StreamProbeOutcome.CONFIRMED_OK -> {
                    if (firstConfirmed == null) firstConfirmed = cand
                }
                StreamProbeOutcome.UNKNOWN -> {
                    if (firstUnrejected == null) firstUnrejected = cand
                }
                StreamProbeOutcome.REJECTED -> {
                    rejectedUrls += cand.url
                }
            }
        }

        val chosen = firstConfirmed
            ?: firstUnrejected
            ?: filtered.drop(6).firstOrNull { it.url !in rejectedUrls }
            ?: return null

        registerCandidateHeaders(filtered, rejectedUrls)
        val fallbacks = filtered
            .filter {
                it.url != chosen.url &&
                    it.url !in rejectedUrls &&
                    it.companionAudioUrl == null &&
                    !it.isHls
            }
            .map { it.url }

        return StreamResolution(
            streamUrl = chosen.url,
            mimeType = chosen.mimeType ?: if (chosen.isHls) "application/x-mpegURL" else null,
            bitrate = chosen.bitrate,
            fallbackUrls = fallbacks,
            isHls = chosen.isHls,
            highlightStartMs = highlightStartMs,
            hasVideo = chosen.hasVideo,
            requestHeaders = chosen.requestHeaders,
            companionAudioUrl = chosen.companionAudioUrl,
            companionAudioHeaders = chosen.companionAudioHeaders
        )
    }

    private fun probeCandidate(candidate: StreamCandidate): StreamProbeOutcome {
        val primaryOutcome = if (candidate.isHls) {
            probeHlsManifest(candidate.url, candidate.requestHeaders)
        } else {
            probeStreamUrl(candidate.url, candidate.requestHeaders)
        }
        if (primaryOutcome == StreamProbeOutcome.REJECTED) return StreamProbeOutcome.REJECTED
        val audioUrl = candidate.companionAudioUrl
        if (!audioUrl.isNullOrBlank()) {
            val audioOutcome = probeStreamUrl(audioUrl, candidate.companionAudioHeaders.ifEmpty { candidate.requestHeaders })
            if (audioOutcome == StreamProbeOutcome.REJECTED) return StreamProbeOutcome.REJECTED
            if (primaryOutcome == StreamProbeOutcome.CONFIRMED_OK && audioOutcome == StreamProbeOutcome.CONFIRMED_OK) {
                return StreamProbeOutcome.CONFIRMED_OK
            }
            return StreamProbeOutcome.UNKNOWN
        }
        return primaryOutcome
    }

    private fun registerCandidateHeaders(
        candidates: List<StreamCandidate>,
        rejectedUrls: Set<String>
    ) {
        candidates.forEach { candidate ->
            if (candidate.url !in rejectedUrls && candidate.requestHeaders.isNotEmpty()) {
                StreamRequestHeaders.registerUrlHeaders(candidate.url, candidate.requestHeaders)
            }
            if (!candidate.companionAudioUrl.isNullOrBlank() && candidate.companionAudioHeaders.isNotEmpty()) {
                StreamRequestHeaders.registerUrlHeaders(candidate.companionAudioUrl, candidate.companionAudioHeaders)
            }
        }
    }

    private fun probeHlsManifest(
        url: String,
        explicitHeaders: Map<String, String> = emptyMap()
    ): StreamProbeOutcome {
        val httpUrl = url.toHttpUrlOrNull() ?: return StreamProbeOutcome.REJECTED
        return runCatching {
            val reqBuilder = Request.Builder().url(httpUrl).get()
            StreamRequestHeaders.applyPlaybackHeaders(reqBuilder, httpUrl, explicitHeaders)
            probeClient.newCall(reqBuilder.build()).execute().use { resp ->
                val ct = resp.header("Content-Type").orEmpty().lowercase()
                when {
                    resp.code in 200..299 && !ct.contains("text/html") -> {
                        val preview = resp.body?.string()?.take(512).orEmpty()
                        if (preview.contains("#EXTM3U")) StreamProbeOutcome.CONFIRMED_OK
                        else StreamProbeOutcome.REJECTED
                    }
                    resp.code == 401 || resp.code == 403 || resp.code == 404 || resp.code == 410 ->
                        StreamProbeOutcome.REJECTED
                    else -> StreamProbeOutcome.UNKNOWN
                }
            }
        }.getOrDefault(StreamProbeOutcome.UNKNOWN)
    }

    private fun resolveViaPiped(
        videoId: String,
        quality: AudioQuality,
        preferVideo: Boolean,
        fallbackToAudioIfNoVideo: Boolean,
        excludeUrls: Set<String>,
        allowHls: Boolean
    ): StreamResolution? {
        for (batch in PIPED_INSTANCES.chunked(3)) {
            val result = raceMirrorBatch(batch) { base ->
                fetchFromPipedInstance(
                    base = base,
                    videoId = videoId,
                    quality = quality,
                    preferVideo = preferVideo,
                    fallbackToAudioIfNoVideo = fallbackToAudioIfNoVideo,
                    excludeUrls = excludeUrls,
                    allowHls = allowHls
                )
            }
            if (result != null) return result.copy(engineUsed = "Piped Mirror")
        }
        return null
    }

    private fun fetchFromPipedInstance(
        base: String,
        videoId: String,
        quality: AudioQuality,
        preferVideo: Boolean,
        fallbackToAudioIfNoVideo: Boolean,
        excludeUrls: Set<String>,
        allowHls: Boolean
    ): StreamResolution? {
        return runCatching {
            val req = Request.Builder()
                .url("$base/streams/$videoId")
                .header("User-Agent", StreamRequestHeaders.CHROME_USER_AGENT)
                .get()
                .build()
            apiClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val bodyStr = resp.body?.string().orEmpty()
                if (bodyStr.isBlank()) return@use null
                val parsed = json.decodeFromString<PipedStreamsResponse>(bodyStr)
                val highlightMs = if ((parsed.duration ?: 0L) > 45L) {
                    ((parsed.duration!! * 1000L) * 0.34).toLong().coerceIn(20_000L, 85_000L)
                } else 0L

                val proxyHeaders = mapOf("User-Agent" to StreamRequestHeaders.CHROME_USER_AGENT)
                val muxed = parsed.videoStreams
                    .filter { !it.url.isNullOrBlank() && it.videoOnly != true }
                val videoOnly = parsed.videoStreams
                    .filter { !it.url.isNullOrBlank() && it.videoOnly == true }
                val audio = parsed.audioStreams
                    .filter { !it.url.isNullOrBlank() && isPlayableStereoAudioMime(it.mimeType) }
                    .ifEmpty { parsed.audioStreams.filter { !it.url.isNullOrBlank() } }
                val hlsUrl = parsed.hls?.takeIf { it.isNotBlank() }

                val sortedAudioDesc = audio.sortedByDescending {
                    audioCodecPreferenceScore(it.mimeType) * 1_000_000L + (it.bitrate ?: 0)
                }

                if (preferVideo) {
                    val muxedCandidates = muxed
                        .sortedByDescending { it.height ?: 0 }
                        .map {
                            StreamCandidate(
                                url = it.url!!,
                                mimeType = cleanMimeType(it.mimeType) ?: "video/mp4",
                                bitrate = it.bitrate ?: 500_000,
                                isHls = false,
                                hasVideo = true,
                                requestHeaders = proxyHeaders
                            )
                        }
                    val pairedAdaptive = sortedAudioDesc.firstOrNull()?.url?.let { bestAudioUrl ->
                        videoOnly
                            .filter { (it.height ?: 0) >= 144 }
                            .sortedByDescending { it.height ?: 0 }
                            .take(3)
                            .map { vid ->
                                StreamCandidate(
                                    url = vid.url!!,
                                    mimeType = cleanMimeType(vid.mimeType) ?: "video/mp4",
                                    bitrate = vid.bitrate ?: 1_200_000,
                                    isHls = false,
                                    hasVideo = true,
                                    requestHeaders = proxyHeaders,
                                    companionAudioUrl = bestAudioUrl,
                                    companionAudioHeaders = proxyHeaders
                                )
                            }
                    }.orEmpty()
                    val hlsList = if (allowHls && hlsUrl != null) {
                        listOf(
                            StreamCandidate(
                                url = hlsUrl,
                                mimeType = "application/x-mpegURL",
                                bitrate = 1_200_000,
                                isHls = true,
                                hasVideo = true,
                                requestHeaders = proxyHeaders
                            )
                        )
                    } else emptyList()

                    pickBestCandidate(muxedCandidates + hlsList + pairedAdaptive, excludeUrls, highlightMs)?.let {
                        return@use it
                    }
                    if (!fallbackToAudioIfNoVideo) return@use null
                }

                val targetKbps = quality.maxBitrateBps / 1000
                val prioritizedAudio = when (quality) {
                    AudioQuality.HIGH -> sortedAudioDesc
                    AudioQuality.MEDIUM, AudioQuality.LOW -> {
                        val cap = sortedAudioDesc.filter { (it.bitrate ?: 0) in 1..(targetKbps * 1000) }
                        if (cap.isNotEmpty()) cap + (sortedAudioDesc - cap.toSet()) else sortedAudioDesc.reversed()
                    }
                }

                val candidates = prioritizedAudio.map {
                    StreamCandidate(
                        url = it.url!!,
                        mimeType = cleanMimeType(it.mimeType) ?: "audio/mp4",
                        bitrate = it.bitrate ?: 128_000,
                        isHls = false,
                        hasVideo = false,
                        requestHeaders = proxyHeaders
                    )
                } + muxed.sortedBy { it.bitrate ?: Int.MAX_VALUE }.map {
                    StreamCandidate(
                        url = it.url!!,
                        mimeType = cleanMimeType(it.mimeType) ?: "video/mp4",
                        bitrate = it.bitrate ?: 350_000,
                        isHls = false,
                        hasVideo = true,
                        requestHeaders = proxyHeaders
                    )
                } + if (allowHls && hlsUrl != null) {
                    listOf(
                        StreamCandidate(
                            url = hlsUrl,
                            mimeType = "application/x-mpegURL",
                            bitrate = 256_000,
                            isHls = true,
                            hasVideo = preferVideo,
                            requestHeaders = proxyHeaders
                        )
                    )
                } else emptyList()

                pickBestCandidate(candidates, excludeUrls, highlightMs)
            }
        }.onFailure {
            Log.d(TAG, "Piped $base failed for $videoId: ${it.message}")
        }.getOrNull()
    }

    @Volatile
    private var liveInvidiousBases: List<String> = emptyList()

    @Volatile
    private var liveInvidiousFetchedAtMs: Long = 0L

    private val mirrorListLock = Any()

    /**
     * Fetches the current public Invidious API instances (many of the hardcoded ones are offline),
     * and falls back to the static list when the index cannot be reached.
     */
    private fun invidiousInstanceBases(): List<String> {
        val now = System.currentTimeMillis()
        val cached = liveInvidiousBases
        if (cached.isNotEmpty() && now - liveInvidiousFetchedAtMs < MIRROR_LIST_TTL_MS) {
            return (cached + INVIDIOUS_INSTANCES).distinct()
        }
        synchronized(mirrorListLock) {
            val now2 = System.currentTimeMillis()
            if (liveInvidiousBases.isNotEmpty() && now2 - liveInvidiousFetchedAtMs < MIRROR_LIST_TTL_MS) {
                return (liveInvidiousBases + INVIDIOUS_INSTANCES).distinct()
            }
            val fetched = runCatching {
                val req = Request.Builder()
                    .url("https://api.invidious.io/instances.json?sort_by=type,users")
                    .header("User-Agent", StreamRequestHeaders.CHROME_USER_AGENT)
                    .get()
                    .build()
                apiClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use emptyList()
                    val body = resp.body?.string().orEmpty()
                    if (body.isBlank()) return@use emptyList()
                    json.parseToJsonElement(body).jsonArray.mapNotNull { entry ->
                        val info = entry.jsonArray.getOrNull(1)?.jsonObject ?: return@mapNotNull null
                        val type = info["type"]?.jsonPrimitive?.contentOrNull
                        val api = info["api"]?.jsonPrimitive?.booleanOrNull
                        val uri = info["uri"]?.jsonPrimitive?.contentOrNull
                        uri?.trim()?.trimEnd('/')?.takeIf {
                            type == "https" && api != false && it.startsWith("https://")
                        }
                    }.distinct().take(8)
                }
            }.getOrDefault(emptyList())
            if (fetched.isNotEmpty()) {
                liveInvidiousBases = fetched
                liveInvidiousFetchedAtMs = now2
            }
            return (liveInvidiousBases + INVIDIOUS_INSTANCES).distinct()
        }
    }

    private fun resolveViaInvidious(
        videoId: String,
        quality: AudioQuality,
        preferVideo: Boolean,
        fallbackToAudioIfNoVideo: Boolean,
        excludeUrls: Set<String>,
        allowHls: Boolean
    ): StreamResolution? {
        for (batch in invidiousInstanceBases().chunked(3)) {
            val result = raceMirrorBatch(batch) { base ->
                fetchFromInvidiousInstance(
                    base = base,
                    videoId = videoId,
                    quality = quality,
                    preferVideo = preferVideo,
                    fallbackToAudioIfNoVideo = fallbackToAudioIfNoVideo,
                    excludeUrls = excludeUrls,
                    allowHls = allowHls
                )
            }
            if (result != null) return result.copy(engineUsed = "Invidious Proxy")
        }
        return null
    }

    private fun fetchFromInvidiousInstance(
        base: String,
        videoId: String,
        quality: AudioQuality,
        preferVideo: Boolean,
        fallbackToAudioIfNoVideo: Boolean,
        excludeUrls: Set<String>,
        allowHls: Boolean
    ): StreamResolution? {
        return runCatching {
            val req = Request.Builder()
                .url("$base/api/v1/videos/$videoId?local=true")
                .header("User-Agent", StreamRequestHeaders.CHROME_USER_AGENT)
                .get()
                .build()
            apiClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val bodyStr = resp.body?.string().orEmpty()
                if (bodyStr.isBlank()) return@use null
                val parsed = json.decodeFromString<InvidiousVideoResponse>(bodyStr)
                val highlightMs = if ((parsed.lengthSeconds ?: 0L) > 45L) {
                    ((parsed.lengthSeconds!! * 1000L) * 0.34).toLong().coerceIn(20_000L, 85_000L)
                } else 0L

                val proxyHeaders = mapOf("User-Agent" to StreamRequestHeaders.CHROME_USER_AGENT)

                fun normalizeUrl(raw: String?): String? {
                    val u = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
                    val abs = if (u.startsWith("/")) "$base$u" else u
                    return if (abs.startsWith(base, ignoreCase = true) && !abs.contains("local=true")) {
                        val sep = if (abs.contains("?")) "&" else "?"
                        "$abs${sep}local=true"
                    } else abs
                }

                fun toInvidiousProxyFallback(itag: String?): String? {
                    if (itag.isNullOrBlank()) return null
                    return "$base/latest_version?id=$videoId&itag=$itag&local=true"
                }

                val muxed = parsed.formatStreams.flatMap { fmt ->
                    val direct = normalizeUrl(fmt.url)
                    val proxied = toInvidiousProxyFallback(fmt.itag)
                    listOfNotNull(proxied, direct).distinct().map { u ->
                        StreamCandidate(
                            url = u,
                            mimeType = cleanMimeType(fmt.type) ?: "video/mp4",
                            bitrate = fmt.bitrate?.toIntOrNull() ?: 500_000,
                            isHls = false,
                            hasVideo = true,
                            requestHeaders = proxyHeaders
                        )
                    }
                }
                val rawAudioFormats = parsed.adaptiveFormats
                    .filter { it.type?.startsWith("audio/", ignoreCase = true) == true }
                val filteredAudioFormats = rawAudioFormats
                    .filter { isPlayableStereoAudioMime(it.type) }
                    .ifEmpty { rawAudioFormats }
                    .sortedByDescending { audioCodecPreferenceScore(it.type) * 1_000_000L + (it.bitrate?.toIntOrNull() ?: 0) }

                val audio = filteredAudioFormats.flatMap { fmt ->
                    val direct = normalizeUrl(fmt.url)
                    val proxied = toInvidiousProxyFallback(fmt.itag)
                    listOfNotNull(proxied, direct).distinct().map { u ->
                        StreamCandidate(
                            url = u,
                            mimeType = cleanMimeType(fmt.type) ?: "audio/mp4",
                            bitrate = fmt.bitrate?.toIntOrNull() ?: 128_000,
                            isHls = false,
                            hasVideo = false,
                            requestHeaders = proxyHeaders
                        )
                    }
                }
                val videoOnly = parsed.adaptiveFormats
                    .filter { it.type?.startsWith("video/mp4", ignoreCase = true) == true }
                    .sortedByDescending { it.bitrate?.toIntOrNull() ?: 0 }
                    .flatMap { fmt ->
                        val proxied = toInvidiousProxyFallback(fmt.itag)
                        val direct = normalizeUrl(fmt.url)
                        listOfNotNull(proxied, direct).distinct().map { u ->
                            StreamCandidate(
                                url = u,
                                mimeType = cleanMimeType(fmt.type) ?: "video/mp4",
                                bitrate = fmt.bitrate?.toIntOrNull() ?: 1_000_000,
                                isHls = false,
                                hasVideo = true,
                                requestHeaders = proxyHeaders,
                                companionAudioUrl = audio.firstOrNull()?.url,
                                companionAudioHeaders = proxyHeaders
                            )
                        }
                    }

                val hlsUrl = normalizeUrl(parsed.hlsUrl)

                if (preferVideo) {
                    val vCandidates = muxed.sortedByDescending { it.bitrate } +
                        (if (allowHls && hlsUrl != null) {
                            listOf(
                                StreamCandidate(
                                    url = hlsUrl,
                                    mimeType = "application/x-mpegURL",
                                    bitrate = 1_200_000,
                                    isHls = true,
                                    hasVideo = true,
                                    requestHeaders = proxyHeaders
                                )
                            )
                        } else emptyList()) +
                        videoOnly.take(3)
                    pickBestCandidate(vCandidates, excludeUrls, highlightMs)?.let { return@use it }
                    if (!fallbackToAudioIfNoVideo) return@use null
                }

                val sortedAudio = audio.sortedByDescending { it.bitrate }
                val orderedAudio = when (quality) {
                    AudioQuality.HIGH -> sortedAudio
                    AudioQuality.MEDIUM, AudioQuality.LOW -> {
                        val cap = sortedAudio.filter { it.bitrate in 1..quality.maxBitrateBps }
                        if (cap.isNotEmpty()) cap + (sortedAudio - cap.toSet()) else sortedAudio.reversed()
                    }
                }
                val allCandidates = orderedAudio + muxed.sortedBy { it.bitrate } +
                    if (allowHls && hlsUrl != null) {
                        listOf(
                            StreamCandidate(
                                url = hlsUrl,
                                mimeType = "application/x-mpegURL",
                                bitrate = 256_000,
                                isHls = true,
                                hasVideo = preferVideo,
                                requestHeaders = proxyHeaders
                            )
                        )
                    } else emptyList()

                pickBestCandidate(allCandidates, excludeUrls, highlightMs)
            }
        }.onFailure {
            Log.d(TAG, "Invidious $base failed for $videoId: ${it.message}")
        }.getOrNull()
    }

    private fun raceMirrorBatch(
        batch: List<String>,
        worker: (String) -> StreamResolution?
    ): StreamResolution? {
        if (batch.isEmpty()) return null
        if (batch.size == 1) return worker(batch[0])
        return runCatching {
            val service = java.util.concurrent.ExecutorCompletionService<StreamResolution?>(probeExecutor)
            val futures = batch.map { base -> service.submit { worker(base) } }
            var winner: StreamResolution? = null
            try {
                repeat(futures.size) {
                    val f = service.poll(4200L, TimeUnit.MILLISECONDS) ?: return@repeat
                    val res = runCatching { f.get() }.getOrNull()
                    if (res != null) {
                        winner = res
                        return@repeat
                    }
                }
            } finally {
                futures.forEach { it.cancel(true) }
            }
            winner
        }.getOrNull()
    }

    private fun cleanMimeType(raw: String?): String? =
        raw?.substringBefore(';')?.trim()?.takeIf { it.isNotBlank() }

    private fun extractCleanVideoId(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return null
        if (!trimmed.startsWith("http", ignoreCase = true) && trimmed.length in 10..14) {
            return trimmed
        }
        return Regex("(?:v=|youtu\\.be/|shorts/|embed/)([a-zA-Z0-9_-]{11})")
            .find(trimmed)?.groupValues?.getOrNull(1)
            ?: trimmed.takeIf { it.matches(Regex("[a-zA-Z0-9_-]{11}")) }
    }

    companion object {
        private const val TAG = "YTFallbackExtractor"
        private const val MIRROR_LIST_TTL_MS = 30L * 60L * 1000L

        fun isPlayableStereoAudioMime(rawMime: String?): Boolean {
            val lower = rawMime?.lowercase().orEmpty()
            if (lower.isBlank()) return true
            return !lower.contains("iamf") &&
                !lower.contains("ec-3") &&
                !lower.contains("ac-3") &&
                !lower.contains("eac3") &&
                !lower.contains("dtsc") &&
                !lower.contains("dtse") &&
                !lower.contains("mlpa")
        }

        fun audioCodecPreferenceScore(rawMime: String?): Int {
            val lower = rawMime?.lowercase().orEmpty()
            return when {
                !isPlayableStereoAudioMime(lower) -> -100
                lower.contains("mp4a.40.2") || lower.contains("mp4a.40") -> 20
                lower.contains("opus") -> 15
                lower.contains("audio/mp4") -> 14
                lower.contains("audio/webm") -> 12
                lower.contains("audio/mpeg") || lower.contains("mp3") -> 11
                else -> 5
            }
        }

        private val PIPED_INSTANCES = listOf(
            "https://pipedapi.kavin.rocks",
            "https://api.piped.private.coffee",
            "https://pipedapi.adminforge.de",
            "https://pipedapi.darkness.services",
            "https://pipedapi.drgns.space",
            "https://pipedapi.nosebs.ru"
        )

        private val INVIDIOUS_INSTANCES = listOf(
            "https://inv.nadeko.net",
            "https://yewtu.be",
            "https://invidious.nerdvpn.de",
            "https://inv.tux.pizza",
            "https://invidious.privacyredirect.com"
        )
    }
}

@Serializable
private data class PipedStreamsResponse(
    val duration: Long? = null,
    val hls: String? = null,
    val audioStreams: List<PipedStreamItem> = emptyList(),
    val videoStreams: List<PipedStreamItem> = emptyList()
)

@Serializable
private data class PipedStreamItem(
    val url: String? = null,
    val mimeType: String? = null,
    val bitrate: Int? = null,
    val videoOnly: Boolean? = null,
    val height: Int? = null
)

@Serializable
private data class InvidiousVideoResponse(
    val lengthSeconds: Long? = null,
    val hlsUrl: String? = null,
    val adaptiveFormats: List<InvidiousFormatItem> = emptyList(),
    val formatStreams: List<InvidiousFormatItem> = emptyList()
)

@Serializable
private data class InvidiousFormatItem(
    val itag: String? = null,
    val url: String? = null,
    val type: String? = null,
    val bitrate: String? = null
)
