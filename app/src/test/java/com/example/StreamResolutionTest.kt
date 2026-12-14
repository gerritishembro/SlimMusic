package com.example

import com.example.echomusic.data.remote.AudiusApiService
import com.example.echomusic.data.remote.NewPipeDownloader
import com.example.echomusic.data.remote.NewPipeMusicSourceProvider
import com.example.echomusic.data.remote.StreamRequestHeaders
import com.example.echomusic.data.remote.YouTubeFallbackExtractor
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamResolutionTest {

    @Test
    fun `stream request headers match YouTube client parameters`() {
        assertEquals(
            StreamRequestHeaders.IOS_USER_AGENT,
            StreamRequestHeaders.userAgentForUrl("https://rr1---sn.googlevideo.com/videoplayback?c=IOS&itag=140")
        )
        assertEquals(
            StreamRequestHeaders.ANDROID_VR_USER_AGENT,
            StreamRequestHeaders.userAgentForUrl("https://rr1---sn.googlevideo.com/videoplayback?c=ANDROID_VR&itag=251")
        )
        assertEquals(
            StreamRequestHeaders.ANDROID_USER_AGENT,
            StreamRequestHeaders.userAgentForUrl("https://rr1---sn.googlevideo.com/videoplayback?c=ANDROID&itag=140")
        )
        assertEquals(
            StreamRequestHeaders.CHROME_USER_AGENT,
            StreamRequestHeaders.userAgentForUrl("https://cf-media.sndcdn.com/track.mp3")
        )
    }

    @Test
    fun `pickBestCandidate skips 403 and excluded URLs while accepting 200 or unknown timeouts`() {
        val mockClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val url = chain.request().url.toString()
                val code = when {
                    url.contains("forbidden") -> 403
                    url.contains("missing") -> 404
                    url.contains("slow_ok") -> 503
                    else -> 206
                }
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(code)
                    .message("Mock")
                    .body(ByteArray(0).toResponseBody())
                    .build()
            }
            .build()

        val extractor = YouTubeFallbackExtractor(mockClient)

        val picked = extractor.pickBestCandidate(
            candidates = listOf(
                YouTubeFallbackExtractor.StreamCandidate("https://cdn.example.com/excluded", "audio/mp4", 256_000),
                YouTubeFallbackExtractor.StreamCandidate("https://cdn.example.com/forbidden", "audio/mp4", 192_000),
                YouTubeFallbackExtractor.StreamCandidate("https://cdn.example.com/good", "audio/mp4", 128_000),
                YouTubeFallbackExtractor.StreamCandidate("https://cdn.example.com/backup", "audio/mp4", 96_000)
            ),
            excludeUrls = setOf("https://cdn.example.com/excluded"),
            highlightStartMs = 30_000L
        )

        assertNotNull(picked)
        assertEquals("https://cdn.example.com/good", picked!!.streamUrl)
        assertEquals(listOf("https://cdn.example.com/backup"), picked.fallbackUrls)
        assertEquals(30_000L, picked.highlightStartMs)

        // When all responses are non-fatal/slow (not 401/403/404/410), unrejected fallback is kept
        val softFallback = extractor.pickBestCandidate(
            candidates = listOf(
                YouTubeFallbackExtractor.StreamCandidate("https://cdn.example.com/missing", "audio/mp4", 256_000),
                YouTubeFallbackExtractor.StreamCandidate("https://cdn.example.com/slow_ok", "audio/mp4", 128_000)
            ),
            excludeUrls = emptySet()
        )
        assertNotNull(softFallback)
        assertEquals("https://cdn.example.com/slow_ok", softFallback!!.streamUrl)

        // When every URL returns 403/404, returns null so outer resolver moves to fallback search
        val allRejected = extractor.pickBestCandidate(
            candidates = listOf(
                YouTubeFallbackExtractor.StreamCandidate("https://cdn.example.com/forbidden", "audio/mp4", 256_000),
                YouTubeFallbackExtractor.StreamCandidate("https://cdn.example.com/missing", "audio/mp4", 128_000)
            ),
            excludeUrls = emptySet()
        )
        assertNull(allRejected)
    }

    @Test
    fun `long SoundCloud URLs encode and decode losslessly across restarts`() {
        val okHttp = OkHttpClient()
        val provider = NewPipeMusicSourceProvider(
            downloader = NewPipeDownloader(okHttp),
            audiusApiService = AudiusApiService(HttpClient(OkHttp), okHttp),
            youTubeFallbackExtractor = YouTubeFallbackExtractor(okHttp)
        )
        val longUrl =
            "https://soundcloud.com/very-long-electronic-artist-name/this-is-a-super-long-song-title-remix-feat-someone-special-edition-2026"
        val encoded = provider.encodeSoundCloudId(longUrl)
        assertFalse(encoded.startsWith("sc_h_"))
        assertEquals(longUrl, provider.decodeSoundCloudUrl(encoded))

        // Simulate a fresh provider instance (app restart with empty in-memory map)
        val freshProvider = NewPipeMusicSourceProvider(
            downloader = NewPipeDownloader(okHttp),
            audiusApiService = AudiusApiService(HttpClient(OkHttp), okHttp),
            youTubeFallbackExtractor = YouTubeFallbackExtractor(okHttp)
        )
        assertEquals(longUrl, freshProvider.decodeSoundCloudUrl(encoded))
    }

    @Test
    fun `registered client headers override default web headers for native streams`() {
        val streamUrl = "https://rr2---sn.googlevideo.com/videoplayback?itag=140&expire=1900000000"
        StreamRequestHeaders.registerUrlHeaders(
            streamUrl,
            mapOf("User-Agent" to StreamRequestHeaders.ANDROID_VR_USER_AGENT)
        )
        assertEquals(StreamRequestHeaders.ANDROID_VR_USER_AGENT, StreamRequestHeaders.userAgentForUrl(streamUrl))
        val built = StreamRequestHeaders.applyPlaybackHeaders(
            okhttp3.Request.Builder().url(streamUrl),
            okhttp3.HttpUrl.Builder().scheme("https").host("rr2---sn.googlevideo.com").addPathSegment("videoplayback").build(),
            StreamRequestHeaders.getRegisteredHeaders(streamUrl).orEmpty()
        ).build()
        assertEquals(StreamRequestHeaders.ANDROID_VR_USER_AGENT, built.header("User-Agent"))
        assertNull(built.header("Origin"))
    }

    @Test
    fun `extended innertube resolves direct native streams without origin header`() {
        var sawNativePlayerWithoutOrigin = false
        val mockClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val url = req.url.toString()
                when {
                    url.contains("visitor_id") -> {
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body("""{"responseContext":{"visitorData":"CgtTestVisitor123"}}""".toResponseBody())
                            .build()
                    }
                    url.contains("youtubei/v1/player") -> {
                        if (req.header("X-YouTube-Client-Name") == "28" && req.header("Origin") == null) {
                            sawNativePlayerWithoutOrigin = true
                        }
                        val jsonBody = """
                            {
                              "playabilityStatus": {"status": "OK"},
                              "videoDetails": {"lengthSeconds": "210"},
                              "streamingData": {
                                "adaptiveFormats": [
                                  {
                                    "url": "https://cdn.example.com/audio_140.m4a",
                                    "mimeType": "audio/mp4; codecs=\"mp4a.40.2\"",
                                    "averageBitrate": 128000
                                  }
                                ]
                              }
                            }
                        """.trimIndent()
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body(jsonBody.toResponseBody())
                            .build()
                    }
                    else -> {
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(206)
                            .message("Partial Content")
                            .body(ByteArray(0).toResponseBody())
                            .build()
                    }
                }
            }
            .build()

        val extractor = YouTubeFallbackExtractor(mockClient)
        val res = extractor.resolveDirectInnertube(
            videoId = "dQw4w9WgXcQ",
            quality = com.example.echomusic.domain.model.AudioQuality.HIGH,
            preferVideo = false,
            fallbackToAudioIfNoVideo = true
        )
        assertNotNull(res)
        assertTrue(sawNativePlayerWithoutOrigin)
        assertEquals("https://cdn.example.com/audio_140.m4a", res!!.streamUrl)
        assertTrue(res.engineUsed.contains("eXtended InnerTube"))
    }

    @Test
    fun `stream engine defaults to AUTO and parses saved values`() {
        assertEquals(
            com.example.echomusic.domain.model.StreamEngine.AUTO,
            com.example.echomusic.domain.model.StreamEngine.fromRaw(null)
        )
        assertEquals(
            com.example.echomusic.domain.model.StreamEngine.BRAVE_PIPE,
            com.example.echomusic.domain.model.StreamEngine.fromRaw("BRAVE_PIPE")
        )
        assertEquals(
            com.example.echomusic.domain.model.StreamEngine.EXTENDED_INNERTUBE,
            com.example.echomusic.domain.model.StreamEngine.fromRaw("EXTENDED_INNERTUBE")
        )
    }

    @Test
    fun `hls manifest path client segment selects native client headers without origin`() {
        val hlsSegment = "https://manifest.googlevideo.com/api/manifest/hls_playlist/expire/1900000000/c/IOS/id/abc/index.m3u8"
        assertEquals(StreamRequestHeaders.IOS_USER_AGENT, StreamRequestHeaders.userAgentForUrl(hlsSegment))
        val req = StreamRequestHeaders.applyPlaybackHeaders(
            okhttp3.Request.Builder().url(hlsSegment),
            okhttp3.HttpUrl.Builder().scheme("https").host("manifest.googlevideo.com")
                .addPathSegments("api/manifest/hls_playlist/c/IOS/index.m3u8").build(),
            StreamRequestHeaders.getRegisteredHeaders(hlsSegment).orEmpty()
        ).build()
        assertEquals(StreamRequestHeaders.IOS_USER_AGENT, req.header("User-Agent"))
        assertNull(req.header("Origin"))
    }

    @Test
    fun `spatial iamf and ec3 codecs are rejected in favor of stereo aac and opus`() {
        assertFalse(YouTubeFallbackExtractor.isPlayableStereoAudioMime("audio/mp4; codecs=\"iamf\""))
        assertFalse(YouTubeFallbackExtractor.isPlayableStereoAudioMime("audio/mp4; codecs=\"ec-3\""))
        assertFalse(YouTubeFallbackExtractor.isPlayableStereoAudioMime("audio/mp4; codecs=\"ac-3\""))
        assertTrue(YouTubeFallbackExtractor.isPlayableStereoAudioMime("audio/mp4; codecs=\"mp4a.40.2\""))
        assertTrue(YouTubeFallbackExtractor.isPlayableStereoAudioMime("audio/webm; codecs=\"opus\""))
        assertTrue(
            YouTubeFallbackExtractor.audioCodecPreferenceScore("audio/mp4; codecs=\"mp4a.40.2\"") >
                YouTubeFallbackExtractor.audioCodecPreferenceScore("audio/mp4; codecs=\"iamf\"")
        )
    }

    @Test
    fun `extended innertube pairs adaptive video with stereo companion audio when muxed missing`() {
        val mockClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val url = req.url.toString()
                when {
                    url.contains("visitor_id") -> {
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body("""{"responseContext":{"visitorData":"CgtVisitorTest"}}""".toResponseBody())
                            .build()
                    }
                    url.contains("youtubei/v1/player") -> {
                        val jsonBody = """
                            {
                              "playabilityStatus": {"status": "OK"},
                              "videoDetails": {"lengthSeconds": "180"},
                              "streamingData": {
                                "adaptiveFormats": [
                                  {
                                    "url": "https://cdn.example.com/video_720.mp4",
                                    "mimeType": "video/mp4; codecs=\"avc1.4d401f\"",
                                    "bitrate": 1200000,
                                    "height": 720
                                  },
                                  {
                                    "url": "https://cdn.example.com/audio_140.m4a",
                                    "mimeType": "audio/mp4; codecs=\"mp4a.40.2\"",
                                    "averageBitrate": 128000,
                                    "audioChannels": 2
                                  }
                                ]
                              }
                            }
                        """.trimIndent()
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body(jsonBody.toResponseBody())
                            .build()
                    }
                    else -> {
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(206)
                            .message("Partial Content")
                            .body(ByteArray(0).toResponseBody())
                            .build()
                    }
                }
            }
            .build()

        val extractor = YouTubeFallbackExtractor(mockClient)
        val res = extractor.resolveDirectInnertube(
            videoId = "dQw4w9WgXcQ",
            quality = com.example.echomusic.domain.model.AudioQuality.HIGH,
            preferVideo = true,
            fallbackToAudioIfNoVideo = false
        )
        assertNotNull(res)
        assertTrue(res!!.hasVideo)
        assertEquals("https://cdn.example.com/video_720.mp4", res.streamUrl)
        assertEquals("https://cdn.example.com/audio_140.m4a", res.companionAudioUrl)
    }
}
