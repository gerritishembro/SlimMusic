package com.example.echomusic.data.remote

import android.util.Log
import com.example.echomusic.domain.model.AudioQuality
import com.example.echomusic.domain.model.StreamResolution
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.services.youtube.YoutubeJavaScriptPlayerManager
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ExtendedInnertubeExtractor @Inject constructor(
    okHttpClient: OkHttpClient
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val raceExecutor = Executors.newCachedThreadPool { r ->
        Thread(r, "ExtInnerTube-${System.nanoTime()}").apply { isDaemon = true }
    }

    private val client: OkHttpClient = okHttpClient.newBuilder()
        .connectTimeout(2600, TimeUnit.MILLISECONDS)
        .readTimeout(4200, TimeUnit.MILLISECONDS)
        .retryOnConnectionFailure(true)
        .followRedirects(true)
        .build()

    @Volatile
    private var cachedVisitorData: String? = null

    @Volatile
    private var visitorDataFetchedAtMs: Long = 0L

    @Volatile
    private var cachedSignatureTimestamp: Int? = null

    @Volatile
    private var stsFetchedAtMs: Long = 0L

    private val failureReasons = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, String>>()

    private fun recordFailure(videoId: String, reason: String) {
        if (reason.isBlank()) return
        if (failureReasons.size > 256) failureReasons.clear()
        failureReasons[videoId] = System.currentTimeMillis() to reason
    }

    fun lastFailureReason(videoId: String): String? {
        val entry = failureReasons[videoId] ?: return null
        if (System.currentTimeMillis() - entry.first > FAILURE_REASON_TTL_MS) return null
        return entry.second
    }

    fun invalidateVisitorData() {
        cachedVisitorData = null
        visitorDataFetchedAtMs = 0L
    }

    fun resolveDirectClients(
        videoId: String,
        quality: AudioQuality,
        preferVideo: Boolean,
        fallbackToAudioIfNoVideo: Boolean,
        excludeUrls: Set<String>,
        allowHls: Boolean,
        candidateSelector: CandidateSelector
    ): StreamResolution? {
        // Race fastest native clients in parallel batches instead of waiting sequentially
        val batch1 = listOf(DIRECT_NATIVE_CLIENTS[0], DIRECT_NATIVE_CLIENTS[1], DIRECT_NATIVE_CLIENTS[3]) // ANDROID_VR, IOS, ANDROID_MUSIC
        raceClientBatch(
            clients = batch1,
            videoId = videoId,
            quality = quality,
            preferVideo = preferVideo,
            fallbackToAudioIfNoVideo = fallbackToAudioIfNoVideo,
            excludeUrls = excludeUrls,
            allowHls = allowHls,
            candidateSelector = candidateSelector
        )?.let { return it }

        val batch2 = listOf(DIRECT_NATIVE_CLIENTS[2], DIRECT_NATIVE_CLIENTS[4], DIRECT_NATIVE_CLIENTS[5]) // IOS_MUSIC, ANDROID, ANDROID_TESTSUITE
        return raceClientBatch(
            clients = batch2,
            videoId = videoId,
            quality = quality,
            preferVideo = preferVideo,
            fallbackToAudioIfNoVideo = fallbackToAudioIfNoVideo,
            excludeUrls = excludeUrls,
            allowHls = allowHls,
            candidateSelector = candidateSelector
        )
    }

    fun resolveDecipheredClients(
        videoId: String,
        quality: AudioQuality,
        preferVideo: Boolean,
        fallbackToAudioIfNoVideo: Boolean,
        excludeUrls: Set<String>,
        allowHls: Boolean,
        candidateSelector: CandidateSelector
    ): StreamResolution? {
        val batch1 = DECIPHERED_WEB_AND_EMBED_CLIENTS.take(3) // TVHTML5_SIMPLY_EMBEDDED_PLAYER, TVHTML5, WEB_REMIX
        raceClientBatch(
            clients = batch1,
            videoId = videoId,
            quality = quality,
            preferVideo = preferVideo,
            fallbackToAudioIfNoVideo = fallbackToAudioIfNoVideo,
            excludeUrls = excludeUrls,
            allowHls = allowHls,
            candidateSelector = candidateSelector
        )?.let { return it }

        val batch2 = DECIPHERED_WEB_AND_EMBED_CLIENTS.drop(3) // WEB_EMBEDDED_PLAYER, MWEB
        return raceClientBatch(
            clients = batch2,
            videoId = videoId,
            quality = quality,
            preferVideo = preferVideo,
            fallbackToAudioIfNoVideo = fallbackToAudioIfNoVideo,
            excludeUrls = excludeUrls,
            allowHls = allowHls,
            candidateSelector = candidateSelector
        )
    }

    fun resolveAllClients(
        videoId: String,
        quality: AudioQuality,
        preferVideo: Boolean,
        fallbackToAudioIfNoVideo: Boolean,
        excludeUrls: Set<String>,
        allowHls: Boolean,
        candidateSelector: CandidateSelector
    ): StreamResolution? {
        return resolveDirectClients(
            videoId = videoId,
            quality = quality,
            preferVideo = preferVideo,
            fallbackToAudioIfNoVideo = fallbackToAudioIfNoVideo,
            excludeUrls = excludeUrls,
            allowHls = allowHls,
            candidateSelector = candidateSelector
        ) ?: resolveDecipheredClients(
            videoId = videoId,
            quality = quality,
            preferVideo = preferVideo,
            fallbackToAudioIfNoVideo = fallbackToAudioIfNoVideo,
            excludeUrls = excludeUrls,
            allowHls = allowHls,
            candidateSelector = candidateSelector
        )
    }

    private fun raceClientBatch(
        clients: List<InnertubeClientProfile>,
        videoId: String,
        quality: AudioQuality,
        preferVideo: Boolean,
        fallbackToAudioIfNoVideo: Boolean,
        excludeUrls: Set<String>,
        allowHls: Boolean,
        candidateSelector: CandidateSelector
    ): StreamResolution? {
        if (clients.isEmpty()) return null
        val visitorData = getOrFetchVisitorData()
        if (clients.size == 1) {
            return resolveSingleClient(
                profile = clients[0],
                videoId = videoId,
                visitorData = visitorData,
                quality = quality,
                preferVideo = preferVideo,
                fallbackToAudioIfNoVideo = fallbackToAudioIfNoVideo,
                excludeUrls = excludeUrls,
                allowHls = allowHls,
                candidateSelector = candidateSelector
            )
        }

        val completion = ExecutorCompletionService<StreamResolution?>(raceExecutor)
        val futures = clients.map { profile ->
            completion.submit {
                resolveSingleClient(
                    profile = profile,
                    videoId = videoId,
                    visitorData = visitorData,
                    quality = quality,
                    preferVideo = preferVideo,
                    fallbackToAudioIfNoVideo = fallbackToAudioIfNoVideo,
                    excludeUrls = excludeUrls,
                    allowHls = allowHls,
                    candidateSelector = candidateSelector
                )
            }
        }
        var winner: StreamResolution? = null
        try {
            for (i in futures.indices) {
                val future = completion.poll(5500L, TimeUnit.MILLISECONDS) ?: break
                val res = runCatching { future.get() }.getOrNull()
                if (res != null) {
                    winner = res
                    break
                }
            }
        } finally {
            futures.forEach { it.cancel(true) }
        }
        return winner
    }

    private fun resolveSingleClient(
        profile: InnertubeClientProfile,
        videoId: String,
        visitorData: String?,
        quality: AudioQuality,
        preferVideo: Boolean,
        fallbackToAudioIfNoVideo: Boolean,
        excludeUrls: Set<String>,
        allowHls: Boolean,
        candidateSelector: CandidateSelector
    ): StreamResolution? {
        val res = runCatching {
            val sts = if (profile.requiresSts) getOrFetchSignatureTimestamp(videoId) else null
            val payload = buildPayload(videoId, profile, visitorData, sts)
            val reqBuilder = Request.Builder()
                .url("${profile.apiBaseUrl}/youtubei/v1/player?prettyPrint=false")
                .header("User-Agent", profile.userAgent)
                .header("X-YouTube-Client-Name", profile.clientId)
                .header("X-YouTube-Client-Version", profile.clientVersion)
                .header("Content-Type", "application/json; charset=utf-8")

            if (!visitorData.isNullOrBlank()) {
                reqBuilder.header("X-Goog-Visitor-Id", visitorData)
            }
            if (profile.isWebClient) {
                reqBuilder.header("Origin", profile.apiBaseUrl)
                reqBuilder.header("Referer", "${profile.apiBaseUrl}/watch?v=$videoId")
            } else if (profile.embedUrl != null) {
                reqBuilder.header("Origin", "https://www.youtube.com")
                reqBuilder.header("Referer", profile.embedUrl)
            }

            val req = reqBuilder
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            client.newCall(req).execute().use { resp ->
                if (resp.code == 403 || resp.code == 401) {
                    invalidateVisitorData()
                    Log.d(TAG, "eXtended InnerTube ${profile.clientName} HTTP ${resp.code} for $videoId")
                    return@use null
                }
                if (!resp.isSuccessful) {
                    Log.d(TAG, "eXtended InnerTube ${profile.clientName} HTTP ${resp.code} for $videoId")
                    return@use null
                }
                val bodyStr = resp.body?.string().orEmpty()
                if (bodyStr.isBlank()) return@use null
                val parsed = json.decodeFromString<ExtInnertubePlayerResponse>(bodyStr)
                val status = parsed.playabilityStatus?.status
                if (status != null &&
                    !status.equals("OK", ignoreCase = true) &&
                    parsed.streamingData == null
                ) {
                    if (status.equals("LOGIN_REQUIRED", ignoreCase = true) ||
                        status.equals("UNPLAYABLE", ignoreCase = true)
                    ) {
                        invalidateVisitorData()
                    }
                    Log.d(
                        TAG,
                        "eXtended InnerTube ${profile.clientName} status=$status reason=${parsed.playabilityStatus.reason} for $videoId"
                    )
                    recordFailure(videoId, parsed.playabilityStatus?.reason ?: status)
                    return@use null
                }
                val data = parsed.streamingData ?: return@use null
                val lengthSec = parsed.videoDetails?.lengthSeconds?.toLongOrNull() ?: 0L
                val highlightMs = if (lengthSec > 45L) {
                    ((lengthSec * 1000L) * 0.34).toLong().coerceIn(20_000L, 85_000L)
                } else 0L

                val playbackHeaders = buildPlaybackHeaders(profile)
                selectStreams(
                    videoId = videoId,
                    profile = profile,
                    data = data,
                    playbackHeaders = playbackHeaders,
                    quality = quality,
                    preferVideo = preferVideo,
                    fallbackToAudioIfNoVideo = fallbackToAudioIfNoVideo,
                    excludeUrls = excludeUrls,
                    allowHls = allowHls,
                    highlightStartMs = highlightMs,
                    candidateSelector = candidateSelector
                )
            }
        }.onFailure { err ->
            Log.d(TAG, "eXtended InnerTube ${profile.clientName} failed for $videoId: ${err.message}")
        }.getOrNull()

        return res?.copy(engineUsed = "eXtended InnerTube (${profile.clientName})")
    }

    private fun selectStreams(
        videoId: String,
        profile: InnertubeClientProfile,
        data: ExtInnertubeStreamingData,
        playbackHeaders: Map<String, String>,
        quality: AudioQuality,
        preferVideo: Boolean,
        fallbackToAudioIfNoVideo: Boolean,
        excludeUrls: Set<String>,
        allowHls: Boolean,
        highlightStartMs: Long,
        candidateSelector: CandidateSelector
    ): StreamResolution? {
        val muxedVideos = data.formats.mapNotNull { fmt ->
            val rawMime = fmt.mimeType?.trim()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val mime = cleanMimeType(rawMime) ?: return@mapNotNull null
            if (!mime.startsWith("video/", ignoreCase = true)) return@mapNotNull null
            val resolvedUrl = resolveFormatUrl(videoId, fmt, profile.deobfuscateThrottling) ?: return@mapNotNull null
            ResolvedInnertubeStream(
                url = resolvedUrl,
                mimeType = mime,
                rawMimeType = rawMime,
                bitrate = fmt.bitrate ?: 500_000,
                height = fmt.height ?: 0,
                hasVideo = true,
                codecScore = if (rawMime.contains("avc1", ignoreCase = true) || mime.equals("video/mp4", true)) 10 else 2
            )
        }

        val adaptiveVideoOnly = data.adaptiveFormats.mapNotNull { fmt ->
            val rawMime = fmt.mimeType?.trim()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val mime = cleanMimeType(rawMime) ?: return@mapNotNull null
            if (!mime.startsWith("video/", ignoreCase = true)) return@mapNotNull null
            val h = fmt.height ?: 0
            if (h !in 240..1080) return@mapNotNull null
            val resolvedUrl = resolveFormatUrl(videoId, fmt, profile.deobfuscateThrottling) ?: return@mapNotNull null
            val codecBonus = when {
                rawMime.contains("avc1", ignoreCase = true) -> 20
                rawMime.contains("vp9", ignoreCase = true) || rawMime.contains("vp09", ignoreCase = true) -> 12
                else -> 4 // av01 may lack hardware decoder on older devices
            }
            ResolvedInnertubeStream(
                url = resolvedUrl,
                mimeType = mime,
                rawMimeType = rawMime,
                bitrate = fmt.bitrate ?: 1_000_000,
                height = h,
                hasVideo = true,
                codecScore = codecBonus
            )
        }

        val rawAdaptiveAudio = data.adaptiveFormats.mapNotNull { fmt ->
            val rawMime = fmt.mimeType?.trim()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val mime = cleanMimeType(rawMime) ?: return@mapNotNull null
            if (!mime.startsWith("audio/", ignoreCase = true)) return@mapNotNull null
            val resolvedUrl = resolveFormatUrl(videoId, fmt, profile.deobfuscateThrottling) ?: return@mapNotNull null
            val isDefaultTrack = fmt.audioTrack?.audioIsDefault != false
            val channelsOk = (fmt.audioChannels ?: 2) <= 2
            val baseCodecScore = YouTubeFallbackExtractor.audioCodecPreferenceScore(rawMime)
            val trackBonus = (if (isDefaultTrack) 30 else 0) + (if (channelsOk) 15 else -40)
            ResolvedInnertubeStream(
                url = resolvedUrl,
                mimeType = mime,
                rawMimeType = rawMime,
                bitrate = fmt.averageBitrate ?: fmt.bitrate ?: 128_000,
                height = 0,
                hasVideo = false,
                codecScore = baseCodecScore + trackBonus
            )
        }

        // Exclude IAMF / AC-3 / EC-3 / multichannel audio whenever standard stereo AAC/Opus tracks exist
        val safeAdaptiveAudio = rawAdaptiveAudio
            .filter { YouTubeFallbackExtractor.isPlayableStereoAudioMime(it.rawMimeType) && it.codecScore > 0 }
            .ifEmpty { rawAdaptiveAudio }

        val sortedAudio = safeAdaptiveAudio.sortedWith(
            compareByDescending<ResolvedInnertubeStream> { it.codecScore }
                .thenByDescending { it.bitrate }
        )

        val hlsUrl = data.hlsManifestUrl?.takeIf { it.isNotBlank() }
        if (hlsUrl != null && playbackHeaders.isNotEmpty()) {
            StreamRequestHeaders.registerUrlHeaders(hlsUrl, playbackHeaders)
        }

        if (preferVideo) {
            val muxedCandidates = muxedVideos
                .sortedWith(
                    compareByDescending<ResolvedInnertubeStream> { it.codecScore }
                        .thenByDescending { it.height }
                )
                .map {
                    YouTubeFallbackExtractor.StreamCandidate(
                        url = it.url,
                        mimeType = it.mimeType,
                        bitrate = it.bitrate,
                        isHls = false,
                        hasVideo = true,
                        requestHeaders = playbackHeaders
                    )
                }

            val hlsCandidates = if (allowHls && hlsUrl != null) {
                listOf(
                    YouTubeFallbackExtractor.StreamCandidate(
                        url = hlsUrl,
                        mimeType = "application/x-mpegURL",
                        bitrate = 1_200_000,
                        isHls = true,
                        hasVideo = true,
                        requestHeaders = playbackHeaders
                    )
                )
            } else emptyList()

            val companionAudio = sortedAudio.firstOrNull()
            val pairedAdaptiveCandidates = if (companionAudio != null) {
                adaptiveVideoOnly
                    .sortedWith(
                        compareByDescending<ResolvedInnertubeStream> { it.codecScore }
                            .thenByDescending { it.height }
                    )
                    .take(4)
                    .map { vid ->
                        YouTubeFallbackExtractor.StreamCandidate(
                            url = vid.url,
                            mimeType = vid.mimeType,
                            bitrate = vid.bitrate,
                            isHls = false,
                            hasVideo = true,
                            requestHeaders = playbackHeaders,
                            companionAudioUrl = companionAudio.url,
                            companionAudioHeaders = playbackHeaders
                        )
                    }
            } else emptyList()

            // Try progressive muxed -> HLS -> paired 720p/1080p adaptive video+audio
            candidateSelector.pick(
                muxedCandidates + hlsCandidates + pairedAdaptiveCandidates,
                excludeUrls,
                highlightStartMs
            )?.let { return it }
            if (!fallbackToAudioIfNoVideo) return null
        }

        val orderedAudio = when (quality) {
            AudioQuality.HIGH -> sortedAudio
            AudioQuality.MEDIUM, AudioQuality.LOW -> {
                val cap = sortedAudio.filter { it.bitrate in 1..quality.maxBitrateBps }
                if (cap.isNotEmpty()) cap + (sortedAudio - cap.toSet()) else sortedAudio.reversed()
            }
        }

        val audioCandidates = orderedAudio.map {
            YouTubeFallbackExtractor.StreamCandidate(
                url = it.url,
                mimeType = it.mimeType,
                bitrate = it.bitrate,
                isHls = false,
                hasVideo = false,
                requestHeaders = playbackHeaders
            )
        }
        val muxedFallback = muxedVideos.sortedBy { it.bitrate }.map {
            YouTubeFallbackExtractor.StreamCandidate(
                url = it.url,
                mimeType = it.mimeType,
                bitrate = it.bitrate,
                isHls = false,
                hasVideo = true,
                requestHeaders = playbackHeaders
            )
        }
        val hlsFallback = if (allowHls && hlsUrl != null) {
            listOf(
                YouTubeFallbackExtractor.StreamCandidate(
                    url = hlsUrl,
                    mimeType = "application/x-mpegURL",
                    bitrate = 256_000,
                    isHls = true,
                    hasVideo = preferVideo,
                    requestHeaders = playbackHeaders
                )
            )
        } else emptyList()

        return candidateSelector.pick(
            audioCandidates + muxedFallback + hlsFallback,
            excludeUrls,
            highlightStartMs
        )
    }

    private fun resolveFormatUrl(
        videoId: String,
        format: ExtInnertubeFormat,
        deobfuscateThrottling: Boolean
    ): String? {
        val rawUrl = format.url?.takeIf { it.isNotBlank() } ?: run {
            val cipherRaw = format.signatureCipher?.takeIf { it.isNotBlank() }
                ?: format.cipher?.takeIf { it.isNotBlank() }
                ?: return null
            decipherSignatureCipher(videoId, cipherRaw) ?: return null
        }

        val shouldDeobfuscateN = (deobfuscateThrottling || rawUrl.contains("n=")) &&
            rawUrl.contains("googlevideo.com", ignoreCase = true)
        if (!shouldDeobfuscateN) return rawUrl

        return runCatching {
            YoutubeJavaScriptPlayerManager.getUrlWithThrottlingParameterDeobfuscated(videoId, rawUrl)
                ?.takeIf { it.isNotBlank() }
                ?: rawUrl
        }.getOrDefault(rawUrl)
    }

    private fun decipherSignatureCipher(videoId: String, rawCipher: String): String? {
        val params = parseFormParams(rawCipher)
        val baseUrl = params["url"]?.takeIf { it.isNotBlank() } ?: return null
        val obfuscatedSig = params["s"]?.takeIf { it.isNotBlank() } ?: return baseUrl
        val sigParam = params["sp"]?.takeIf { it.isNotBlank() } ?: "signature"

        val decipheredSig = runCatching {
            YoutubeJavaScriptPlayerManager.deobfuscateSignature(videoId, obfuscatedSig)
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: return null

        val encodedSig = URLEncoder.encode(decipheredSig, Charsets.UTF_8.name())
        val separator = if (baseUrl.contains("?")) "&" else "?"
        return "$baseUrl$separator$sigParam=$encodedSig"
    }

    private fun parseFormParams(query: String): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        for (pair in query.split('&')) {
            val idx = pair.indexOf('=')
            if (idx <= 0) continue
            val key = runCatching { URLDecoder.decode(pair.substring(0, idx), Charsets.UTF_8.name()) }.getOrNull()
                ?: continue
            val value = runCatching { URLDecoder.decode(pair.substring(idx + 1), Charsets.UTF_8.name()) }.getOrNull()
                ?: continue
            result[key] = value
        }
        return result
    }

    private fun getOrFetchVisitorData(): String? {
        val now = System.currentTimeMillis()
        val existing = cachedVisitorData
        if (!existing.isNullOrBlank() && now - visitorDataFetchedAtMs < VISITOR_DATA_TTL_MS) {
            return existing
        }

        val fetched = runCatching {
            val payload = """{"context":{"client":{"hl":"en","gl":"US","clientName":"WEB_REMIX","clientVersion":"1.20250310.01.00"}}}"""
            val req = Request.Builder()
                .url("https://music.youtube.com/youtubei/v1/visitor_id?prettyPrint=false")
                .header("User-Agent", StreamRequestHeaders.CHROME_USER_AGENT)
                .header("Origin", "https://music.youtube.com")
                .header("Referer", "https://music.youtube.com/")
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string().orEmpty()
                json.decodeFromString<VisitorIdResponse>(body)
                    .responseContext?.visitorData?.takeIf { it.isNotBlank() }
            }
        }.getOrNull() ?: runCatching {
            val req = Request.Builder()
                .url("https://www.youtube.com/sw.js_data")
                .header("User-Agent", StreamRequestHeaders.CHROME_USER_AGENT)
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val raw = resp.body?.string().orEmpty()
                Regex("\"visitorData\"\\s*:\\s*\"([^\"]+)\"")
                    .find(raw)?.groupValues?.getOrNull(1)
                    ?.takeIf { it.isNotBlank() }
            }
        }.getOrNull()

        if (!fetched.isNullOrBlank()) {
            cachedVisitorData = fetched
            visitorDataFetchedAtMs = now
            return fetched
        }
        return existing
    }

    private fun getOrFetchSignatureTimestamp(videoId: String): Int? {
        val now = System.currentTimeMillis()
        val existing = cachedSignatureTimestamp
        if (existing != null && now - stsFetchedAtMs < STS_TTL_MS) {
            return existing
        }
        val fetched = runCatching {
            YoutubeJavaScriptPlayerManager.getSignatureTimestamp(videoId)
        }.getOrNull()?.takeIf { it > 0 }
        if (fetched != null) {
            cachedSignatureTimestamp = fetched
            stsFetchedAtMs = now
            return fetched
        }
        return existing
    }

    private fun buildPlaybackHeaders(profile: InnertubeClientProfile): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        map["User-Agent"] = profile.userAgent
        if (profile.isWebClient) {
            map["Origin"] = profile.apiBaseUrl
            map["Referer"] = "${profile.apiBaseUrl}/"
        } else if (profile.embedUrl != null) {
            map["Origin"] = "https://www.youtube.com"
            map["Referer"] = profile.embedUrl
        }
        return map
    }

    private fun buildPayload(
        videoId: String,
        profile: InnertubeClientProfile,
        visitorData: String?,
        sts: Int?
    ): String {
        val clientFields = buildString {
            append(""""hl":"en","gl":"US","clientName":"${profile.clientName}","clientVersion":"${profile.clientVersion}"""")
            if (!visitorData.isNullOrBlank()) append(""","visitorData":"$visitorData"""")
            if (profile.deviceModel != null) append(""","deviceModel":"${profile.deviceModel}"""")
            if (profile.osName != null) append(""","osName":"${profile.osName}"""")
            if (profile.osVersion != null) append(""","osVersion":"${profile.osVersion}"""")
            if (profile.androidSdkVersion != null) append(""","androidSdkVersion":${profile.androidSdkVersion}""")
        }
        val thirdPartyBlock = if (profile.embedUrl != null) {
            ""","thirdParty":{"embedUrl":"${profile.embedUrl}"}"""
        } else ""
        val playbackContextBlock = if (sts != null) {
            ""","playbackContext":{"contentPlaybackContext":{"html5Preference":"HTML5_PREF_WANTS","signatureTimestamp":$sts}}"""
        } else ""
        return """{"videoId":"$videoId","contentCheckOk":true,"racyCheckOk":true,"context":{"client":{$clientFields}$thirdPartyBlock}$playbackContextBlock}"""
    }

    private fun cleanMimeType(raw: String?): String? =
        raw?.substringBefore(';')?.trim()?.takeIf { it.isNotBlank() }

    fun interface CandidateSelector {
        fun pick(
            candidates: List<YouTubeFallbackExtractor.StreamCandidate>,
            excludeUrls: Set<String>,
            highlightStartMs: Long
        ): StreamResolution?
    }

    private data class ResolvedInnertubeStream(
        val url: String,
        val mimeType: String,
        val rawMimeType: String,
        val bitrate: Int,
        val height: Int,
        val hasVideo: Boolean,
        val codecScore: Int
    )

    private data class InnertubeClientProfile(
        val clientName: String,
        val clientVersion: String,
        val clientId: String,
        val userAgent: String,
        val apiBaseUrl: String = "https://www.youtube.com",
        val deviceModel: String? = null,
        val osName: String? = null,
        val osVersion: String? = null,
        val androidSdkVersion: Int? = null,
        val embedUrl: String? = null,
        val isWebClient: Boolean = false,
        val requiresSts: Boolean = false,
        val deobfuscateThrottling: Boolean = false
    )

    companion object {
        private const val TAG = "ExtendedInnertube"
        private const val VISITOR_DATA_TTL_MS = 30L * 60L * 1000L
        private const val STS_TTL_MS = 6L * 60L * 60L * 1000L
        private const val FAILURE_REASON_TTL_MS = 5L * 60L * 1000L

        private val DIRECT_NATIVE_CLIENTS = listOf(
            InnertubeClientProfile(
                clientName = "ANDROID_VR",
                clientVersion = "1.61.48",
                clientId = "28",
                userAgent = StreamRequestHeaders.ANDROID_VR_USER_AGENT,
                deviceModel = "Quest 3",
                osName = "Android",
                osVersion = "12L",
                androidSdkVersion = 32
            ),
            InnertubeClientProfile(
                clientName = "IOS",
                clientVersion = "20.14.2",
                clientId = "5",
                userAgent = StreamRequestHeaders.IOS_USER_AGENT,
                deviceModel = "iPhone16,2",
                osName = "iPhone",
                osVersion = "18.4.0.22E240"
            ),
            InnertubeClientProfile(
                clientName = "IOS_MUSIC",
                clientVersion = "7.04.0",
                clientId = "26",
                userAgent = StreamRequestHeaders.IOS_MUSIC_USER_AGENT,
                apiBaseUrl = "https://music.youtube.com",
                deviceModel = "iPhone16,2",
                osName = "iPhone",
                osVersion = "18.4.0.22E240"
            ),
            InnertubeClientProfile(
                clientName = "ANDROID_MUSIC",
                clientVersion = "7.02.52",
                clientId = "21",
                userAgent = StreamRequestHeaders.ANDROID_MUSIC_USER_AGENT,
                apiBaseUrl = "https://music.youtube.com",
                osName = "Android",
                osVersion = "14",
                androidSdkVersion = 34
            ),
            InnertubeClientProfile(
                clientName = "ANDROID",
                clientVersion = "20.10.38",
                clientId = "3",
                userAgent = StreamRequestHeaders.ANDROID_USER_AGENT,
                osName = "Android",
                osVersion = "14",
                androidSdkVersion = 34
            ),
            InnertubeClientProfile(
                clientName = "ANDROID_TESTSUITE",
                clientVersion = "1.9",
                clientId = "30",
                userAgent = StreamRequestHeaders.ANDROID_TESTSUITE_USER_AGENT,
                osName = "Android",
                osVersion = "14",
                androidSdkVersion = 34
            )
        )

        private val DECIPHERED_WEB_AND_EMBED_CLIENTS = listOf(
            InnertubeClientProfile(
                clientName = "TVHTML5_SIMPLY_EMBEDDED_PLAYER",
                clientVersion = "2.0",
                clientId = "85",
                userAgent = StreamRequestHeaders.TVHTML5_USER_AGENT,
                embedUrl = "https://www.youtube.com/",
                requiresSts = true,
                deobfuscateThrottling = true
            ),
            InnertubeClientProfile(
                clientName = "TVHTML5",
                clientVersion = "7.20250312.16.00",
                clientId = "7",
                userAgent = StreamRequestHeaders.TVHTML5_USER_AGENT,
                isWebClient = true,
                requiresSts = true,
                deobfuscateThrottling = true
            ),
            InnertubeClientProfile(
                clientName = "WEB_REMIX",
                clientVersion = "1.20250310.01.00",
                clientId = "67",
                userAgent = StreamRequestHeaders.CHROME_USER_AGENT,
                apiBaseUrl = "https://music.youtube.com",
                isWebClient = true,
                requiresSts = true,
                deobfuscateThrottling = true
            ),
            InnertubeClientProfile(
                clientName = "WEB_EMBEDDED_PLAYER",
                clientVersion = "1.20250310.01.00",
                clientId = "56",
                userAgent = StreamRequestHeaders.CHROME_USER_AGENT,
                embedUrl = "https://www.youtube.com/",
                isWebClient = true,
                requiresSts = true,
                deobfuscateThrottling = true
            ),
            InnertubeClientProfile(
                clientName = "MWEB",
                clientVersion = "2.20250310.01.00",
                clientId = "2",
                userAgent = StreamRequestHeaders.MWEB_USER_AGENT,
                apiBaseUrl = "https://m.youtube.com",
                isWebClient = true,
                requiresSts = true,
                deobfuscateThrottling = true
            )
        )
    }
}

@Serializable
private data class VisitorIdResponse(
    val responseContext: VisitorResponseContext? = null
)

@Serializable
private data class VisitorResponseContext(
    val visitorData: String? = null
)

@Serializable
private data class ExtInnertubePlayerResponse(
    val playabilityStatus: ExtInnertubePlayability? = null,
    val streamingData: ExtInnertubeStreamingData? = null,
    val videoDetails: ExtInnertubeVideoDetails? = null
)

@Serializable
private data class ExtInnertubePlayability(
    val status: String? = null,
    val reason: String? = null
)

@Serializable
private data class ExtInnertubeVideoDetails(
    val lengthSeconds: String? = null
)

@Serializable
private data class ExtInnertubeStreamingData(
    val formats: List<ExtInnertubeFormat> = emptyList(),
    val adaptiveFormats: List<ExtInnertubeFormat> = emptyList(),
    val hlsManifestUrl: String? = null
)

@Serializable
private data class ExtInnertubeFormat(
    val url: String? = null,
    val signatureCipher: String? = null,
    val cipher: String? = null,
    val mimeType: String? = null,
    val bitrate: Int? = null,
    val averageBitrate: Int? = null,
    val height: Int? = null,
    val audioChannels: Int? = null,
    val audioTrack: ExtInnertubeAudioTrack? = null
)

@Serializable
private data class ExtInnertubeAudioTrack(
    val audioIsDefault: Boolean? = null,
    val displayName: String? = null
)
