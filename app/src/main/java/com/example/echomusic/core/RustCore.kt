package com.example.echomusic.core

/**
 * JNI bindings to the Rust core (`rust/slimcore`). The native library is packaged in
 * `jniLibs`; when it cannot be loaded (for example in JVM unit tests or on an ABI that
 * is not shipped) [isAvailable] is false and [CoreBridge] uses identical Kotlin code.
 */
object RustCore {
    private const val LIB_NAME = "slimcore"

    val isAvailable: Boolean = runCatching {
        System.loadLibrary(LIB_NAME)
        nativeVersion().isNotBlank()
    }.getOrDefault(false)

    @JvmStatic external fun nativeVersion(): String

    @JvmStatic external fun normalizeArtistKey(artist: String): String

    @JvmStatic external fun urlExpiryMs(url: String): Long

    @JvmStatic external fun computeByteRanges(startOffset: Long, totalBytes: Long, lineCount: Int): LongArray

    @JvmStatic external fun recoveryDelaysMs(): LongArray

    @JvmStatic external fun mergeSearchOrder(
        localIds: Array<String>,
        localTitles: Array<String>,
        remoteIds: Array<String>,
        query: String
    ): Array<String>

    @JvmStatic external fun streamCacheCreate(): Long

    @JvmStatic external fun streamCacheDestroy(handle: Long)

    @JvmStatic external fun streamCachePut(
        handle: Long,
        key: String,
        urls: Array<String>,
        resolvedAtMs: Long,
        isHls: Boolean,
        hasVideo: Boolean,
        highlightStartMs: Long,
        companionAudioUrl: String?
    ): String

    @JvmStatic external fun streamCacheGetEntry(
        handle: Long,
        videoId: String,
        preferVideo: Boolean,
        nowMs: Long,
        safetyBufferMs: Long
    ): Array<String>?

    @JvmStatic external fun streamCacheResolve(
        handle: Long,
        videoId: String,
        preferVideo: Boolean,
        allowHlsRedirect: Boolean,
        isCompanionAudio: Boolean,
        nowMs: Long,
        safetyBufferMs: Long
    ): String

    @JvmStatic external fun streamCacheFailedUrls(
        handle: Long,
        videoId: String,
        nowMs: Long
    ): Array<String>

    @JvmStatic external fun streamCacheRecordFailed(
        handle: Long,
        videoId: String,
        url: String,
        nowMs: Long
    )

    @JvmStatic external fun streamCacheAdvanceFallback(
        handle: Long,
        videoId: String,
        preferVideo: Boolean,
        nowMs: Long,
        safetyBufferMs: Long
    ): Array<String>

    @JvmStatic external fun streamCacheInvalidate(
        handle: Long,
        videoId: String,
        nowMs: Long
    ): Array<String>
}
