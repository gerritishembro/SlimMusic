package com.example.echomusic.data.remote

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.Request
import java.util.Collections

object StreamRequestHeaders {
    const val CHROME_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/135.0.0.0 Safari/537.36"
    const val IOS_USER_AGENT =
        "com.google.ios.youtube/20.14.2 (iPhone16,2; U; CPU iOS 18_4 like Mac OS X)"
    const val IOS_MUSIC_USER_AGENT =
        "com.google.ios.youtubemusic/7.04.0 (iPhone16,2; U; CPU iOS 18_4 like Mac OS X)"
    const val ANDROID_USER_AGENT =
        "com.google.android.youtube/20.10.38 (Linux; U; Android 14; en_US) gzip"
    const val ANDROID_VR_USER_AGENT =
        "com.google.android.apps.youtube.vr.oculus/1.61.48 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"
    const val ANDROID_MUSIC_USER_AGENT =
        "com.google.android.apps.youtube.music/7.02.52 (Linux; U; Android 14) gzip"
    const val ANDROID_TESTSUITE_USER_AGENT =
        "com.google.android.youtube/1.9 (Linux; U; Android 14; en_US) gzip"
    const val TVHTML5_USER_AGENT =
        "Mozilla/5.0 (ChromiumStylePlatform) Cobalt/Version"
    const val MWEB_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/135.0.0.0 Mobile Safari/537.36"

    private const val MAX_REGISTERED_URLS = 512

    private val registeredUrlHeaders: MutableMap<String, Map<String, String>> =
        Collections.synchronizedMap(
            object : LinkedHashMap<String, Map<String, String>>(128, 0.75f, true) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Map<String, String>>?): Boolean {
                    return size > MAX_REGISTERED_URLS
                }
            }
        )

    private val registeredVideoClientHeaders: MutableMap<String, Map<String, String>> =
        Collections.synchronizedMap(
            object : LinkedHashMap<String, Map<String, String>>(128, 0.75f, true) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Map<String, String>>?): Boolean {
                    return size > 256
                }
            }
        )

    private val PATH_CLIENT_REGEX = Regex("/c/([A-Za-z0-9_]+)(?:/|$)")
    private val ID_IN_URL_REGEX = Regex("(?:[?&]id=|/id/)([a-zA-Z0-9_-]{11})")

    fun registerUrlHeaders(url: String, headers: Map<String, String>) {
        if (url.isBlank() || headers.isEmpty()) return
        registeredUrlHeaders[url] = headers
        // Also index by video ID if present in googlevideo/manifest URLs so HLS sub-playlists & segments inherit headers
        extractVideoIdToken(url)?.let { idToken ->
            registeredVideoClientHeaders[idToken] = headers
        }
    }

    fun clearUrlHeaders(url: String) {
        if (url.isBlank()) return
        registeredUrlHeaders.remove(url)
        extractVideoIdToken(url)?.let { registeredVideoClientHeaders.remove(it) }
    }

    fun getRegisteredHeaders(url: String): Map<String, String>? {
        return registeredUrlHeaders[url]
            ?: extractVideoIdToken(url)?.let { registeredVideoClientHeaders[it] }
    }

    fun userAgentForUrl(url: String): String {
        getRegisteredHeaders(url)?.get("User-Agent")?.let { return it }
        val parsed = url.toHttpUrlOrNull() ?: return CHROME_USER_AGENT
        return userAgentForHttpUrl(parsed)
    }

    fun detectClientName(url: HttpUrl): String? {
        url.queryParameter("c")?.trim()?.takeIf { it.isNotEmpty() }?.let {
            return it.uppercase()
        }
        val pathMatch = PATH_CLIENT_REGEX.find(url.encodedPath)?.groupValues?.getOrNull(1)
        if (!pathMatch.isNullOrBlank()) {
            return pathMatch.uppercase()
        }
        return null
    }

    fun userAgentForHttpUrl(url: HttpUrl): String {
        getRegisteredHeaders(url.toString())?.get("User-Agent")?.let { return it }
        val host = url.host.lowercase()
        if (host.contains("googlevideo.com") || host.contains("youtube.com")) {
            return when (detectClientName(url)) {
                "IOS" -> IOS_USER_AGENT
                "IOS_MUSIC" -> IOS_MUSIC_USER_AGENT
                "IOS_PRODUCER" -> IOS_USER_AGENT
                "ANDROID_VR" -> ANDROID_VR_USER_AGENT
                "ANDROID_MUSIC" -> ANDROID_MUSIC_USER_AGENT
                "ANDROID_TESTSUITE" -> ANDROID_TESTSUITE_USER_AGENT
                "ANDROID", "ANDROID_EMBEDDED_PLAYER", "ANDROID_CREATOR" -> ANDROID_USER_AGENT
                "TVHTML5", "TVHTML5_SIMPLY_EMBEDDED_PLAYER" -> TVHTML5_USER_AGENT
                "MWEB" -> MWEB_USER_AGENT
                else -> CHROME_USER_AGENT
            }
        }
        return CHROME_USER_AGENT
    }

    fun isWebYouTubeClient(url: HttpUrl): Boolean {
        val host = url.host.lowercase()
        if (!host.contains("googlevideo.com") && !host.contains("youtube.com")) return false
        return when (detectClientName(url)) {
            null, "WEB", "WEB_REMIX", "WEB_EMBEDDED_PLAYER", "MWEB", "TVHTML5", "TVHTML5_SIMPLY_EMBEDDED_PLAYER" -> true
            else -> false
        }
    }

    fun applyPlaybackHeaders(
        builder: Request.Builder,
        url: HttpUrl,
        explicitHeaders: Map<String, String> = emptyMap()
    ): Request.Builder {
        val clientName = detectClientName(url)
        val registered = when {
            explicitHeaders.isNotEmpty() -> explicitHeaders
            registeredUrlHeaders[url.toString()] != null -> registeredUrlHeaders[url.toString()].orEmpty()
            clientName != null -> emptyMap() // URL explicitly specifies ?c= or /c/ client -> don't mix with another client's ID headers
            else -> extractVideoIdToken(url.toString())?.let { registeredVideoClientHeaders[it] }.orEmpty()
        }

        if (registered.isNotEmpty()) {
            registered.forEach { (key, value) ->
                if (key.isNotBlank() && value.isNotBlank()) {
                    builder.header(key, value)
                }
            }
            if (!registered.containsKey("User-Agent")) {
                builder.header("User-Agent", userAgentForHttpUrl(url))
            }
            return builder
        }

        builder.header("User-Agent", userAgentForHttpUrl(url))
        if (isWebYouTubeClient(url)) {
            val origin = if (clientName == "WEB_REMIX") {
                "https://music.youtube.com"
            } else {
                "https://www.youtube.com"
            }
            builder.header("Origin", origin)
            builder.header("Referer", "$origin/")
        }
        return builder
    }

    fun createPlaybackInterceptor(): Interceptor = Interceptor { chain ->
        val original = chain.request()
        val url = original.url
        val builder = original.newBuilder()
        applyPlaybackHeaders(builder, url)
        chain.proceed(builder.build())
    }

    private fun extractVideoIdToken(url: String): String? =
        ID_IN_URL_REGEX.find(url)?.groupValues?.getOrNull(1)
}
