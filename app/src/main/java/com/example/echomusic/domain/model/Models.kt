package com.example.echomusic.domain.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

@Serializable
enum class SourceType {
    STREAM,
    LOCAL;

    companion object {
        fun fromRaw(raw: String?): SourceType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: STREAM
    }
}

enum class AudioQuality(val label: String, val maxBitrateBps: Int) {
    LOW("Low (64 kbps)", 64_000),
    MEDIUM("Medium (128 kbps)", 128_000),
    HIGH("High (Best Available)", 512_000);

    companion object {
        fun fromRaw(raw: String?): AudioQuality =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: HIGH
    }
}

enum class SearchFilter(val label: String) {
    ALL("All"),
    SONGS("Songs"),
    ALBUMS("Albums"),
    ARTISTS("Artists"),
    PLAYLISTS("Playlists"),
    VIDEOS("Videos"),
    LOCAL("Local")
}

@Serializable
enum class CollectionType {
    ALBUM,
    PLAYLIST,
    ARTIST
}

@Immutable
@Serializable
data class Song(
    val id: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val durationMs: Long = 0L,
    val artworkUrl: String? = null,
    val sourceType: SourceType = SourceType.STREAM,
    val localUri: String? = null,
    val liked: Boolean = false,
    val downloaded: Boolean = false,
    val downloadProgress: Float = 0f,
    val playCount: Int = 0,
    val lastPlayedAt: Long? = null,
    val popularityScore: Long = 0L,
    val isVideo: Boolean = false,
    val disliked: Boolean = false
)

@Immutable
@Serializable
data class Playlist(
    val id: String,
    val name: String,
    val description: String = "",
    val artworkUrl: String? = null,
    val trackCount: Int = 0,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    val source: String = SOURCE_LOCAL,
    val externalUrl: String? = null,
    val sortOrder: Int = 0
) {
    companion object {
        const val SOURCE_LOCAL = "LOCAL"
        const val SOURCE_YTMUSIC = "YTMUSIC"
    }
}

@Immutable
@Serializable
data class RemoteCollection(
    val id: String,
    val title: String,
    val subtitle: String,
    val artworkUrl: String?,
    val type: CollectionType,
    val url: String
)

@Immutable
@Serializable
data class SearchResults(
    val songs: List<Song> = emptyList(),
    val videos: List<Song> = emptyList(),
    val collections: List<RemoteCollection> = emptyList()
)

enum class ThemePreset(
    val displayName: String,
    val accentHex: Long,
    val secondaryHex: Long,
    val surfaceTintHex: Long
) {
    BOTANICAL_SAGE("Botanical Sage", 0xFF95D4B3, 0xFFB9F3D2, 0xFF1B2921),
    MONOCHROME("Monochrome", 0xFFFFFFFF, 0xFFD4D4D8, 0xFF1C1C1E),
    IOS_BLUE("System Blue", 0xFF0A84FF, 0xFF409CFF, 0xFF1C1C1E),
    EMERALD_MINT("Emerald", 0xFF30D158, 0xFF34C759, 0xFF1C1C1E),
    CRIMSON_VELVET("Crimson", 0xFFFF375F, 0xFFFF453A, 0xFF1C1C1E),
    AMBER_SUNSET("Amber", 0xFFFF9F0A, 0xFFFFD60A, 0xFF1C1C1E),
    GLACIER_CYAN("Cyan", 0xFF64D2FF, 0xFF5AC8FA, 0xFF1C1C1E);

    companion object {
        fun fromRaw(raw: String?): ThemePreset =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: BOTANICAL_SAGE
    }
}

enum class StreamEngine(val displayName: String, val subtitle: String) {
    AUTO(
        displayName = "Auto Cascade",
        subtitle = "Smart cascade across eXtended InnerTube, BravePipe (NewPipe), Piped & Invidious"
    ),
    EXTENDED_INNERTUBE(
        displayName = "eXtended InnerTube",
        subtitle = "Multi-client YouTube & YT Music engine with visitorData & cipher decoding"
    ),
    BRAVE_PIPE(
        displayName = "BravePipe (NewPipe)",
        subtitle = "BravePipe & NewPipe multi-service extractor (YouTube, SoundCloud, Bandcamp)"
    );

    companion object {
        fun fromRaw(raw: String?): StreamEngine =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: AUTO
    }
}

@Immutable
data class StreamResolution(
    val streamUrl: String,
    val mimeType: String?,
    val bitrate: Int,
    val fallbackUrls: List<String> = emptyList(),
    val isHls: Boolean = false,
    val highlightStartMs: Long = 0L,
    val hasVideo: Boolean = false,
    val requestHeaders: Map<String, String> = emptyMap(),
    val engineUsed: String = "",
    val companionAudioUrl: String? = null,
    val companionAudioHeaders: Map<String, String> = emptyMap()
)

@Immutable
@Serializable
data class HomeFeed(
    val forYouSongs: List<Song> = emptyList(),
    val tasteReason: String = "",
    val quickPicks: List<Song> = emptyList(),
    val recommendedPlaylists: List<RemoteCollection> = emptyList(),
    val moodPlaylists: Map<String, List<Song>> = emptyMap()
)

@Immutable
data class LyricLine(
    val timeMs: Long,
    val text: String
)

@Immutable
data class LyricsResult(
    val trackId: String,
    val syncedLines: List<LyricLine> = emptyList(),
    val plainLyrics: String? = null,
    val instrumental: Boolean = false
)

@Immutable
sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

private val googleThumbSizeRegex = Regex("=w\\d+-h\\d+[^?&#]*")
private val googleThumbSquareRegex = Regex("=s\\d+[^?&#]*")

fun upgradeArtworkUrl(rawUrl: String?): String? {
    val trimmed = rawUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return when {
        trimmed.contains("googleusercontent.com", ignoreCase = true) ||
            trimmed.contains("ggpht.com", ignoreCase = true) -> {
            trimmed
                .replace(googleThumbSizeRegex, "=w1080-h1080-l90-rj")
                .replace(googleThumbSquareRegex, "=s1080")
        }
        trimmed.contains("sndcdn.com", ignoreCase = true) -> {
            trimmed
                .replace("-large.", "-t500x500.")
                .replace("-t200x200.", "-t500x500.")
                .replace("-t300x300.", "-t500x500.")
        }
        trimmed.contains("i.ytimg.com/vi/", ignoreCase = true) ||
            trimmed.contains("img.youtube.com/vi/", ignoreCase = true) -> {
            trimmed
                .replace("/default.jpg", "/hqdefault.jpg")
                .replace("/mqdefault.jpg", "/hqdefault.jpg")
                .replace("/default.webp", "/hqdefault.webp")
                .replace("/mqdefault.webp", "/hqdefault.webp")
        }
        else -> trimmed
    }
}

