package com.example.echomusic.data.remote

import android.util.Log
import com.example.echomusic.domain.model.AudioQuality
import com.example.echomusic.domain.model.CollectionType
import com.example.echomusic.domain.model.HomeFeed
import com.example.echomusic.domain.model.RemoteCollection
import com.example.echomusic.domain.model.SearchFilter
import com.example.echomusic.domain.model.SearchResults
import com.example.echomusic.domain.model.Song
import com.example.echomusic.domain.model.SourceType
import com.example.echomusic.domain.model.StreamEngine
import com.example.echomusic.domain.model.StreamResolution
import com.example.echomusic.domain.model.upgradeArtworkUrl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.kiosk.KioskInfo
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NewPipeMusicSourceProvider @Inject constructor(
    private val downloader: NewPipeDownloader,
    private val audiusApiService: AudiusApiService,
    private val youTubeFallbackExtractor: YouTubeFallbackExtractor,
    private val bravePipeEngine: BravePipeNewPipeEngine
) : MusicSourceProvider {

    constructor(
        downloader: NewPipeDownloader,
        audiusApiService: AudiusApiService,
        youTubeFallbackExtractor: YouTubeFallbackExtractor
    ) : this(
        downloader = downloader,
        audiusApiService = audiusApiService,
        youTubeFallbackExtractor = youTubeFallbackExtractor,
        bravePipeEngine = BravePipeNewPipeEngine(downloader, OkHttpClient(), youTubeFallbackExtractor)
    )

    private val initialized = AtomicBoolean(false)
    private val youtubeService = ServiceList.YouTube
    private val soundCloudService = ServiceList.SoundCloud
    private val soundCloudUrlMap = ConcurrentHashMap<String, String>()
    private val bandcampUrlMap = ConcurrentHashMap<String, String>()

    private data class CachedEntry<T>(val value: T, val cachedAtMs: Long)
    private val feedCache = ConcurrentHashMap<String, CachedEntry<HomeFeed>>()
    private val searchCache = ConcurrentHashMap<String, CachedEntry<SearchResults>>()
    private val raceExecutor = java.util.concurrent.Executors.newCachedThreadPool { r ->
        Thread(r, "EchoEngineRace-${System.nanoTime()}").apply { isDaemon = true }
    }

    private fun ensureInitialized() {
        if (initialized.compareAndSet(false, true)) {
            synchronized(NewPipeMusicSourceProvider::class.java) {
                if (runCatching { NewPipe.getDownloader() }.getOrNull() == null) {
                    NewPipe.init(downloader, Localization.DEFAULT, ContentCountry.DEFAULT)
                }
            }
        }
        bravePipeEngine.ensureInitialized()
    }

    override suspend fun search(query: String, filter: SearchFilter): Result<SearchResults> =
        withContext(Dispatchers.IO) {
            runCatching {
                ensureInitialized()
                val trimmed = query.trim()
                if (trimmed.isBlank() || filter == SearchFilter.LOCAL) {
                    return@runCatching SearchResults()
                }

                val cacheKey = "${trimmed.lowercase()}|${filter.name}"
                val now = System.currentTimeMillis()
                searchCache[cacheKey]?.takeIf { now - it.cachedAtMs < CACHE_TTL_MS }?.let {
                    return@runCatching it.value
                }

                val searchResults = coroutineScope {
                    val wantSongs = filter == SearchFilter.ALL || filter == SearchFilter.SONGS
                    val wantVideos = filter == SearchFilter.ALL || filter == SearchFilter.VIDEOS

                    val audiusTracksDeferred = async {
                        if (wantSongs) {
                            withTimeoutOrNull(SOURCE_TIMEOUT_MS) {
                                audiusApiService.searchTracks(trimmed, limit = 18)
                            }.orEmpty()
                        } else emptyList()
                    }
                    val audiusCollectionsDeferred = async {
                        withTimeoutOrNull(SOURCE_TIMEOUT_MS) {
                            when (filter) {
                                SearchFilter.ALBUMS -> audiusApiService.searchPlaylists(trimmed, albumsOnly = true, limit = 10)
                                SearchFilter.PLAYLISTS -> audiusApiService.searchPlaylists(trimmed, albumsOnly = false, limit = 10)
                                SearchFilter.ALL -> audiusApiService.searchPlaylists(trimmed, albumsOnly = null, limit = 8)
                                else -> emptyList()
                            }
                        }.orEmpty()
                    }
                    val soundCloudDeferred = async {
                        if (filter == SearchFilter.VIDEOS) SearchResults()
                        else {
                            withTimeoutOrNull(SOURCE_TIMEOUT_MS) {
                                runInterruptible { searchSoundCloud(trimmed, filter) }
                            } ?: SearchResults()
                        }
                    }

                    val ytSongsDeferred = async {
                        if (wantSongs) {
                            withTimeoutOrNull(SOURCE_TIMEOUT_MS) {
                                runInterruptible { searchYouTubeCategory(trimmed, "music_songs", isVideo = false, collectionType = CollectionType.PLAYLIST) }
                            } ?: SearchResults()
                        } else SearchResults()
                    }
                    val ytVideosDeferred = async {
                        if (wantVideos) {
                            withTimeoutOrNull(SOURCE_TIMEOUT_MS) {
                                runInterruptible { searchYouTubeCategory(trimmed, "videos", isVideo = true, collectionType = CollectionType.PLAYLIST) }
                            } ?: SearchResults()
                        } else SearchResults()
                    }
                    val ytAlbumsDeferred = async {
                        if (filter == SearchFilter.ALL || filter == SearchFilter.ALBUMS) {
                            withTimeoutOrNull(SOURCE_TIMEOUT_MS) {
                                runInterruptible { searchYouTubeCategory(trimmed, "music_albums", isVideo = false, collectionType = CollectionType.ALBUM) }
                            } ?: SearchResults()
                        } else SearchResults()
                    }
                    val ytArtistsDeferred = async {
                        if (filter == SearchFilter.ALL || filter == SearchFilter.ARTISTS) {
                            withTimeoutOrNull(SOURCE_TIMEOUT_MS) {
                                runInterruptible { searchYouTubeCategory(trimmed, "music_artists", isVideo = false, collectionType = CollectionType.ARTIST) }
                            } ?: SearchResults()
                        } else SearchResults()
                    }
                    val ytPlaylistsDeferred = async {
                        if (filter == SearchFilter.ALL || filter == SearchFilter.PLAYLISTS) {
                            withTimeoutOrNull(SOURCE_TIMEOUT_MS) {
                                runInterruptible { searchYouTubeCategory(trimmed, "music_playlists", isVideo = false, collectionType = CollectionType.PLAYLIST) }
                            } ?: SearchResults()
                        } else SearchResults()
                    }

                    val audiusTracks = audiusTracksDeferred.await()
                    val audiusCols = audiusCollectionsDeferred.await()
                    val scRes = soundCloudDeferred.await()
                    val ytSongsRes = ytSongsDeferred.await()
                    val ytVideosRes = ytVideosDeferred.await()
                    val ytAlbumsRes = ytAlbumsDeferred.await()
                    val ytArtistsRes = ytArtistsDeferred.await()
                    val ytPlaylistsRes = ytPlaylistsDeferred.await()

                    val combinedSongs = if (wantSongs) {
                        rankSongsByPopularity(
                            query = trimmed,
                            youtubeSongs = ytSongsRes.songs,
                            soundCloudSongs = scRes.songs,
                            audiusSongs = audiusTracks
                        )
                    } else emptyList()

                    val combinedVideos = if (wantVideos) {
                        rankVideosByPopularity(trimmed, ytVideosRes.videos)
                    } else emptyList()

                    val combinedCols = (
                        ytAlbumsRes.collections +
                            ytArtistsRes.collections +
                            ytPlaylistsRes.collections +
                            scRes.collections +
                            audiusCols
                        ).distinctBy { "${it.type}_${it.id}" }

                    SearchResults(
                        songs = combinedSongs,
                        videos = combinedVideos,
                        collections = combinedCols
                    )
                }
                if (searchResults.songs.isNotEmpty() || searchResults.videos.isNotEmpty() || searchResults.collections.isNotEmpty()) {
                    if (searchCache.size > 30) searchCache.clear()
                    searchCache[cacheKey] = CachedEntry(searchResults, now)
                }
                searchResults
            }.onFailure { err ->
                if (err is CancellationException) throw err
                Log.w(TAG, "Multi-source search failed for query=$query filter=$filter", err)
            }
        }

    override suspend fun resolveStream(
        videoId: String,
        quality: AudioQuality,
        titleHint: String?,
        artistHint: String?,
        preferVideo: Boolean,
        fallbackToAudioIfNoVideo: Boolean,
        excludeUrls: Set<String>,
        allowHls: Boolean,
        preferredEngine: StreamEngine,
        allowCrossSourceFallback: Boolean
    ): Result<StreamResolution> = withContext(Dispatchers.IO) {
        runCatching {
            ensureInitialized()
            val requireVideoOnly = preferVideo && !fallbackToAudioIfNoVideo

            if (!requireVideoOnly && videoId.startsWith(AudiusApiService.AUDIUS_TRACK_PREFIX)) {
                audiusApiService.resolveStreamUrl(videoId, excludeUrls)?.let { return@runCatching it }
            }

            if (!requireVideoOnly && videoId.startsWith(SOUNDCLOUD_PREFIX)) {
                val scUrl = decodeSoundCloudUrl(videoId)
                if (scUrl != null) {
                    bravePipeEngine.resolveSoundCloud(scUrl, quality, excludeUrls, allowHls)
                        ?.let { return@runCatching it }
                }
            }

            if (!requireVideoOnly && videoId.startsWith(BANDCAMP_PREFIX)) {
                val bcUrl = bandcampUrlMap[videoId]
                if (bcUrl != null) {
                    bravePipeEngine.resolveBandcampUrl(bcUrl, quality, excludeUrls)
                        ?.let { return@runCatching it }
                }
            }

            if (!videoId.startsWith(AudiusApiService.AUDIUS_TRACK_PREFIX) &&
                !videoId.startsWith(SOUNDCLOUD_PREFIX) &&
                !videoId.startsWith(BANDCAMP_PREFIX)
            ) {
                val ytStream = resolveYouTubeStream(
                    videoId = videoId,
                    quality = quality,
                    preferVideo = preferVideo,
                    fallbackToAudioIfNoVideo = fallbackToAudioIfNoVideo,
                    excludeUrls = excludeUrls,
                    allowHls = allowHls,
                    preferredEngine = preferredEngine
                )
                if (ytStream != null) {
                    return@runCatching ytStream
                }
            }

            if (!allowCrossSourceFallback) {
                error(
                    if (requireVideoOnly) "No playable video stream available for video $videoId"
                    else "No playable audio stream available for track $videoId"
                )
            }

            val fallbackQuery = buildFallbackQuery(titleHint, artistHint)

            if (requireVideoOnly) {
                if (fallbackQuery.isNotBlank()) {
                    val altVideos = withTimeoutOrNull(5500L) {
                        runInterruptible {
                            searchYouTubeCategory(fallbackQuery, "videos", isVideo = true, collectionType = CollectionType.PLAYLIST).videos
                        }
                    }.orEmpty().filter { it.id != videoId }
                    for (candidate in rankFallbackCandidates(altVideos, titleHint, artistHint).take(3)) {
                        resolveYouTubeStream(
                            videoId = candidate.id,
                            quality = quality,
                            preferVideo = true,
                            fallbackToAudioIfNoVideo = false,
                            excludeUrls = excludeUrls,
                            allowHls = allowHls,
                            preferredEngine = preferredEngine
                        )?.let { return@runCatching it }
                    }
                }
                error("No playable video stream available for video $videoId")
            }

            if (fallbackQuery.isNotBlank()) {
                coroutineScope {
                    val ytAltDeferred = async {
                        withTimeoutOrNull(6000L) {
                            runInterruptible {
                                val songs = searchYouTubeCategory(
                                    fallbackQuery,
                                    "music_songs",
                                    isVideo = false,
                                    collectionType = CollectionType.PLAYLIST
                                ).songs
                                val vids = if (preferVideo) {
                                    searchYouTubeCategory(
                                        fallbackQuery,
                                        "videos",
                                        isVideo = true,
                                        collectionType = CollectionType.PLAYLIST
                                    ).videos
                                } else {
                                    searchYouTubeCategory(
                                        fallbackQuery,
                                        "videos",
                                        isVideo = false,
                                        collectionType = CollectionType.PLAYLIST
                                    ).songs.take(4)
                                }
                                (songs + vids).filter { it.id != videoId }
                            }
                        }.orEmpty()
                    }
                    val scDeferred = async {
                        withTimeoutOrNull(5500L) {
                            runInterruptible {
                                searchSoundCloud(fallbackQuery, SearchFilter.SONGS).songs
                                    .filter { it.id != videoId }
                            }
                        }.orEmpty()
                    }
                    val audiusDeferred = async {
                        withTimeoutOrNull(5500L) {
                            audiusApiService.searchTracks(fallbackQuery, limit = 6)
                                .filter { it.id != videoId }
                        }.orEmpty()
                    }
                    val bcDeferred = async {
                        withTimeoutOrNull(4500L) {
                            runInterruptible {
                                bravePipeEngine.searchBandcamp(fallbackQuery).map { (song, url) ->
                                    bandcampUrlMap[song.id] = url
                                    song
                                }
                            }
                        }.orEmpty()
                    }

                    val ytCandidates = rankFallbackCandidates(ytAltDeferred.await(), titleHint, artistHint)
                    val scCandidates = rankFallbackCandidates(scDeferred.await(), titleHint, artistHint)
                    val audiusCandidates = rankFallbackCandidates(audiusDeferred.await(), titleHint, artistHint)
                    val bcCandidates = rankFallbackCandidates(bcDeferred.await(), titleHint, artistHint)

                    // 1. Try best matching YouTube Music / Video alternate upload via selected engine cascade
                    for (candidate in ytCandidates.take(4)) {
                        resolveYouTubeStream(
                            videoId = candidate.id,
                            quality = quality,
                            preferVideo = preferVideo,
                            fallbackToAudioIfNoVideo = true,
                            excludeUrls = excludeUrls,
                            allowHls = allowHls,
                            preferredEngine = preferredEngine
                        )?.let { return@coroutineScope it }
                    }

                    // 2. Try matching SoundCloud tracks (NewPipe + SoundCloud v2 API)
                    for (candidate in scCandidates.take(3)) {
                        val scUrl = decodeSoundCloudUrl(candidate.id) ?: continue
                        bravePipeEngine.resolveSoundCloud(scUrl, quality, excludeUrls, allowHls)
                            ?.let { return@coroutineScope it }
                    }

                    // 3. Try matching Audius tracks
                    for (candidate in audiusCandidates.take(3)) {
                        audiusApiService.resolveStreamUrl(candidate.id, excludeUrls)?.let { return@coroutineScope it }
                    }

                    // 4. Try matching Bandcamp tracks via BravePipe (NewPipe)
                    for (candidate in bcCandidates.take(2)) {
                        val bcUrl = bandcampUrlMap[candidate.id] ?: continue
                        bravePipeEngine.resolveBandcampUrl(bcUrl, quality, excludeUrls)
                            ?.let { return@coroutineScope it }
                    }

                    // 5. Title-only / Unicode-safe broad retry if query had extra artist/remix/featuring text
                    val cleanTitleOnly = buildFallbackQuery(titleHint, null)
                    val shortKeyword = fallbackQuery
                        .replace(Regex("[^\\p{L}\\p{N} ]"), " ")
                        .split(Regex("\\s+"))
                        .filter { it.length >= 2 }
                        .take(4)
                        .joinToString(" ")
                    val broadQuery = listOf(cleanTitleOnly, shortKeyword)
                        .firstOrNull { it.isNotBlank() && !it.equals(fallbackQuery, ignoreCase = true) }

                    if (!broadQuery.isNullOrBlank()) {
                        val ytBroad = withTimeoutOrNull(5000L) {
                            runInterruptible {
                                searchYouTubeCategory(broadQuery, "music_songs", isVideo = false, collectionType = CollectionType.PLAYLIST).songs
                            }
                        }.orEmpty().filter { it.id != videoId }
                        for (candidate in rankFallbackCandidates(ytBroad, titleHint, artistHint).take(2)) {
                            resolveYouTubeStream(
                                videoId = candidate.id,
                                quality = quality,
                                preferVideo = preferVideo,
                                fallbackToAudioIfNoVideo = true,
                                excludeUrls = excludeUrls,
                                allowHls = allowHls,
                                preferredEngine = preferredEngine
                            )?.let { return@coroutineScope it }
                        }
                        val audiusBroad = withTimeoutOrNull(4000L) {
                            audiusApiService.searchTracks(broadQuery, limit = 4)
                        }.orEmpty().filter { it.id != videoId }
                        for (candidate in rankFallbackCandidates(audiusBroad, titleHint, artistHint).take(2)) {
                            audiusApiService.resolveStreamUrl(candidate.id, excludeUrls)?.let { return@coroutineScope it }
                        }
                    }
                    null
                }?.let { return@runCatching it }
            }

            error("No playable audio stream available for track $videoId")
        }.onFailure {
            if (it is CancellationException) throw it
            Log.w(TAG, "resolveStream failed for id=$videoId engine=$preferredEngine preferVideo=$preferVideo title=$titleHint", it)
        }
    }

    override suspend fun getHomeFeed(mood: String?): Result<HomeFeed> =
        withContext(Dispatchers.IO) {
            runCatching {
                ensureInitialized()
                val feedKey = mood?.takeIf { it.isNotBlank() } ?: "All"
                val now = System.currentTimeMillis()
                feedCache[feedKey]?.takeIf { now - it.cachedAtMs < CACHE_TTL_MS }?.let {
                    return@runCatching it.value
                }

                val feed = coroutineScope {
                    val tracksDeferred = async {
                        withTimeoutOrNull(SOURCE_TIMEOUT_MS) {
                            if (mood.isNullOrBlank() || mood == "All") {
                                audiusApiService.getTrendingTracks(limit = 16)
                            } else {
                                audiusApiService.searchTracks(mood, limit = 14).ifEmpty {
                                    audiusApiService.getTrendingTracks(genre = mood, limit = 14)
                                }
                            }
                        }.orEmpty()
                    }
                    val playlistsDeferred = async {
                        withTimeoutOrNull(SOURCE_TIMEOUT_MS) {
                            if (mood.isNullOrBlank() || mood == "All") {
                                audiusApiService.getTrendingPlaylists(limit = 10)
                            } else {
                                audiusApiService.searchPlaylists(mood, limit = 10)
                            }
                        }.orEmpty()
                    }
                    val scDeferred = async {
                        withTimeoutOrNull(SOURCE_TIMEOUT_MS) {
                            val q = if (mood.isNullOrBlank() || mood == "All") "electronic chill beats" else "$mood music"
                            searchSoundCloud(q, SearchFilter.SONGS).songs.take(8)
                        }.orEmpty()
                    }

                    val audiusTracks = tracksDeferred.await()
                    val audiusPlaylists = playlistsDeferred.await()
                    val scTracks = scDeferred.await()

                    var quickPicks = (audiusTracks + scTracks).distinctBy { it.id }
                    var collections = audiusPlaylists

                    if (quickPicks.isEmpty()) {
                        val ytFallback = withTimeoutOrNull(SOURCE_TIMEOUT_MS) {
                            searchYouTubeCategory(
                                if (mood.isNullOrBlank() || mood == "All") "lofi chill beats" else "$mood music",
                                "music_songs",
                                isVideo = false,
                                collectionType = CollectionType.PLAYLIST
                            )
                        } ?: SearchResults()
                        quickPicks = ytFallback.songs
                        if (collections.isEmpty()) collections = ytFallback.collections
                    }

                    if (quickPicks.isEmpty()) {
                        val kioskExtractor = youtubeService.kioskList.defaultKioskExtractor
                        val kioskInfo = KioskInfo.getInfo(youtubeService, kioskExtractor.url)
                        quickPicks = kioskInfo.relatedItems.filterIsInstance<StreamInfoItem>()
                            .mapNotNull { it.toYouTubeSongOrNull(isVideo = false) }
                    }

                    HomeFeed(
                        quickPicks = quickPicks.take(20),
                        recommendedPlaylists = collections.take(12)
                    )
                }
                if (feed.quickPicks.isNotEmpty() || feed.recommendedPlaylists.isNotEmpty()) {
                    feedCache[feedKey] = CachedEntry(feed, now)
                }
                feed
            }.onFailure {
                Log.w(TAG, "getHomeFeed failed", it)
            }
        }

    override suspend fun getTasteRecommendations(
        seedArtists: List<String>,
        seedSongs: List<Song>,
        excludeIds: Set<String>
    ): Result<List<Song>> = withContext(Dispatchers.IO) {
        runCatching {
            ensureInitialized()
            val cleanArtists = seedArtists
                .map { it.trim() }
                .filter {
                    it.isNotBlank() &&
                        !it.equals("Unknown Artist", ignoreCase = true) &&
                        !it.equals("Independent Artist", ignoreCase = true)
                }
                .distinct()
                .take(3)

            if (cleanArtists.isEmpty() && seedSongs.isEmpty()) {
                return@runCatching emptyList()
            }

            coroutineScope {
                val relatedDeferred = async {
                    val primarySeed = seedSongs.firstOrNull { !it.id.startsWith("local_") }
                    if (primarySeed != null) {
                        withTimeoutOrNull(SOURCE_TIMEOUT_MS) {
                            getRelatedSongs(primarySeed.id).getOrNull().orEmpty()
                        }.orEmpty()
                    } else emptyList()
                }

                val artistDeferreds = cleanArtists.take(2).map { artist ->
                    async {
                        val yt = withTimeoutOrNull(SOURCE_TIMEOUT_MS) {
                            searchYouTubeCategory(artist, "music_songs", isVideo = false, collectionType = CollectionType.PLAYLIST).songs.take(6)
                        }.orEmpty()
                        val audius = withTimeoutOrNull(SOURCE_TIMEOUT_MS) {
                            audiusApiService.searchTracks(artist, limit = 6)
                        }.orEmpty()
                        yt + audius
                    }
                }

                val candidates = (relatedDeferred.await() + artistDeferreds.flatMap { it.await() })
                    .distinctBy { it.id }

                val fresh = candidates.filterNot { it.id in excludeIds }
                val finalPool = if (fresh.size >= 6) fresh else candidates
                finalPool
                    .sortedByDescending { it.popularityScore }
                    .take(15)
            }
        }.onFailure {
            Log.w(TAG, "getTasteRecommendations failed", it)
        }
    }

    override suspend fun getDiscoveryPool(
        seedArtists: List<String>,
        exploreQueries: List<String>,
        includeVideos: Boolean
    ): Result<List<Song>> = withContext(Dispatchers.IO) {
        runCatching {
            ensureInitialized()
            val cleanArtists = seedArtists
                .map { it.trim() }
                .filter {
                    it.isNotBlank() &&
                        !it.equals("Unknown Artist", ignoreCase = true) &&
                        !it.equals("Independent Artist", ignoreCase = true)
                }
                .distinct()
                .take(2)
            val queries = exploreQueries
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .distinct()
                .take(3)

            coroutineScope {
                val artistJobs = cleanArtists.map { artist ->
                    async {
                        val ytSongs = withTimeoutOrNull(SOURCE_TIMEOUT_MS) {
                            searchYouTubeCategory("$artist mix", "music_songs", isVideo = false, collectionType = CollectionType.PLAYLIST).songs.take(8)
                        }.orEmpty()
                        val ytVideos = if (includeVideos) {
                            withTimeoutOrNull(SOURCE_TIMEOUT_MS) {
                                searchYouTubeCategory(artist, "music_videos", isVideo = true, collectionType = CollectionType.PLAYLIST).videos.take(4)
                            }.orEmpty()
                        } else emptyList()
                        val audius = withTimeoutOrNull(SOURCE_TIMEOUT_MS) {
                            audiusApiService.searchTracks(artist, limit = 6)
                        }.orEmpty()
                        ytSongs + ytVideos + audius
                    }
                }

                val exploreJobs = queries.map { query ->
                    async {
                        val ytSongs = withTimeoutOrNull(SOURCE_TIMEOUT_MS) {
                            searchYouTubeCategory(query, "music_songs", isVideo = false, collectionType = CollectionType.PLAYLIST).songs.take(8)
                        }.orEmpty()
                        val ytVideos = if (includeVideos) {
                            withTimeoutOrNull(SOURCE_TIMEOUT_MS) {
                                searchYouTubeCategory("$query official music video", "music_videos", isVideo = true, collectionType = CollectionType.PLAYLIST).videos.take(4)
                            }.orEmpty()
                        } else emptyList()
                        val audius = withTimeoutOrNull(SOURCE_TIMEOUT_MS) {
                            audiusApiService.searchTracks(query, limit = 8)
                        }.orEmpty()
                        val sc = withTimeoutOrNull(SOURCE_TIMEOUT_MS) {
                            searchSoundCloud(query, SearchFilter.SONGS).songs.take(5)
                        }.orEmpty()
                        ytSongs + ytVideos + audius + sc
                    }
                }

                val trendingFallback = async {
                    if (cleanArtists.isEmpty() && queries.isEmpty()) {
                        withTimeoutOrNull(SOURCE_TIMEOUT_MS) {
                            audiusApiService.getTrendingTracks(limit = 16)
                        }.orEmpty()
                    } else emptyList()
                }

                (artistJobs.flatMap { it.await() } +
                    exploreJobs.flatMap { it.await() } +
                    trendingFallback.await())
                    .distinctBy { it.id }
                    .shuffled()
            }
        }.onFailure {
            Log.w(TAG, "getDiscoveryPool failed", it)
        }
    }

    override suspend fun getPlaylistTracks(urlOrId: String): Result<List<Song>> =
        getPlaylistDetails(urlOrId).map { it.tracks }

    override suspend fun getPlaylistDetails(urlOrId: String): Result<RemotePlaylistDetails> =
        withContext(Dispatchers.IO) {
            runCatching {
                ensureInitialized()
                when {
                    urlOrId.startsWith(AudiusApiService.AUDIUS_PLAYLIST_PREFIX) -> {
                        val tracks = audiusApiService.getPlaylistTracks(urlOrId)
                        RemotePlaylistDetails(
                            id = urlOrId,
                            title = "Playlist",
                            artworkUrl = tracks.firstOrNull()?.artworkUrl,
                            tracks = tracks
                        )
                    }
                    urlOrId.contains("soundcloud.com", ignoreCase = true) -> {
                        val info = PlaylistInfo.getInfo(soundCloudService, urlOrId)
                        val tracks = mutableListOf<Song>()
                        info.relatedItems.mapNotNullTo(tracks) { it.toSoundCloudSongOrNull() }
                        var nextPage = info.nextPage
                        var pages = 0
                        while (nextPage != null && pages < 30) {
                            val more = runCatching { PlaylistInfo.getMoreItems(soundCloudService, urlOrId, nextPage) }.getOrNull()
                                ?: break
                            more.items.mapNotNullTo(tracks) { it.toSoundCloudSongOrNull() }
                            nextPage = more.nextPage
                            pages++
                        }
                        val deduped = tracks.distinctBy { it.id }
                        RemotePlaylistDetails(
                            id = info.id,
                            title = info.name.ifBlank { "Playlist" },
                            artworkUrl = bestThumbnailUrl(info.thumbnails) ?: deduped.firstOrNull()?.artworkUrl,
                            tracks = deduped
                        )
                    }
                    else -> {
                        val cleanId = urlOrId
                            .removePrefix(YouTubeAccountService.YT_PLAYLIST_PREFIX)
                            .let { raw ->
                                Regex("[?&]list=([a-zA-Z0-9_-]+)").find(raw)?.groupValues?.getOrNull(1) ?: raw
                            }
                        val url = if (cleanId.startsWith("http")) cleanId
                        else "https://www.youtube.com/playlist?list=$cleanId"
                        val playlistInfo = PlaylistInfo.getInfo(youtubeService, url)
                        val tracks = mutableListOf<Song>()
                        playlistInfo.relatedItems.mapNotNullTo(tracks) { it.toYouTubeSongOrNull(isVideo = false) }
                        var nextPage = playlistInfo.nextPage
                        var pages = 0
                        while (nextPage != null && pages < 35) {
                            val more = runCatching { PlaylistInfo.getMoreItems(youtubeService, url, nextPage) }.getOrNull()
                                ?: break
                            more.items.mapNotNullTo(tracks) { it.toYouTubeSongOrNull(isVideo = false) }
                            nextPage = more.nextPage
                            pages++
                        }
                        val deduped = tracks.distinctBy { it.id }
                        RemotePlaylistDetails(
                            id = playlistInfo.id.ifBlank { cleanId },
                            title = playlistInfo.name.ifBlank { "YouTube Playlist" },
                            artworkUrl = bestThumbnailUrl(playlistInfo.thumbnails) ?: deduped.firstOrNull()?.artworkUrl,
                            tracks = deduped
                        )
                    }
                }
            }.onFailure {
                Log.w(TAG, "getPlaylistDetails failed for $urlOrId", it)
            }
        }

    override suspend fun getRelatedSongs(videoId: String): Result<List<Song>> =
        withContext(Dispatchers.IO) {
            runCatching {
                ensureInitialized()
                if (videoId.startsWith(AudiusApiService.AUDIUS_TRACK_PREFIX)) {
                    val trending = audiusApiService.getTrendingTracks(limit = 16)
                    return@runCatching trending.filterNot { it.id == videoId }.take(15)
                }
                if (videoId.startsWith(SOUNDCLOUD_PREFIX)) {
                    val scUrl = decodeSoundCloudUrl(videoId)
                    if (scUrl != null) {
                        val info = StreamInfo.getInfo(soundCloudService, scUrl)
                        val scRelated = info.relatedItems.filterIsInstance<StreamInfoItem>()
                            .mapNotNull { it.toSoundCloudSongOrNull() }
                            .filterNot { it.id == videoId }
                        if (scRelated.isNotEmpty()) return@runCatching scRelated.take(15)
                        val artistQuery = info.uploaderName?.takeIf { it.isNotBlank() } ?: info.name
                        if (!artistQuery.isNullOrBlank()) {
                            return@runCatching searchSoundCloud(artistQuery, SearchFilter.SONGS).songs
                                .filterNot { it.id == videoId }
                                .take(15)
                        }
                    }
                }
                if (videoId.startsWith(BANDCAMP_PREFIX)) {
                    val bcUrl = bandcampUrlMap[videoId]
                    if (bcUrl != null) {
                        val info = StreamInfo.getInfo(bravePipeEngine.bandcampService, bcUrl)
                        val q = listOfNotNull(info.uploaderName, info.name).firstOrNull { it.isNotBlank() }
                        if (!q.isNullOrBlank()) {
                            return@runCatching searchYouTubeCategory(q, "music_songs", isVideo = false, collectionType = CollectionType.PLAYLIST)
                                .songs.filterNot { it.id == videoId }.take(15)
                        }
                    }
                }
                val watchUrl = "https://www.youtube.com/watch?v=$videoId"
                val info = StreamInfo.getInfo(youtubeService, watchUrl)
                val directRelated = info.relatedItems.filterIsInstance<StreamInfoItem>()
                    .mapNotNull { it.toYouTubeSongOrNull(isVideo = false) }
                    .filterNot { it.id == videoId }
                if (directRelated.size >= 4) {
                    return@runCatching directRelated.take(15)
                }
                val artistQuery = info.uploaderName
                    ?.removeSuffix(" - Topic")
                    ?.takeIf { it.isNotBlank() }
                val fallbackSongs = if (!artistQuery.isNullOrBlank()) {
                    searchYouTubeCategory(
                        "$artistQuery mix",
                        "music_songs",
                        isVideo = false,
                        collectionType = CollectionType.PLAYLIST
                    ).songs.filterNot { it.id == videoId }
                } else emptyList()
                (directRelated + fallbackSongs).distinctBy { it.id }.take(15)
            }.onFailure {
                Log.w(TAG, "getRelatedSongs failed for $videoId", it)
            }
        }

    private fun resolveYouTubeStream(
        videoId: String,
        quality: AudioQuality,
        preferVideo: Boolean,
        fallbackToAudioIfNoVideo: Boolean = true,
        excludeUrls: Set<String> = emptySet(),
        allowHls: Boolean = true,
        preferredEngine: StreamEngine = StreamEngine.AUTO
    ): StreamResolution? {
        return when (preferredEngine) {
            StreamEngine.EXTENDED_INNERTUBE -> {
                youTubeFallbackExtractor.resolveExtendedInnertube(
                    videoId = videoId,
                    quality = quality,
                    preferVideo = preferVideo,
                    fallbackToAudioIfNoVideo = fallbackToAudioIfNoVideo,
                    excludeUrls = excludeUrls,
                    allowHls = allowHls
                )
                    ?: bravePipeEngine.resolveYouTube(
                        videoId = videoId,
                        quality = quality,
                        preferVideo = preferVideo,
                        fallbackToAudioIfNoVideo = fallbackToAudioIfNoVideo,
                        excludeUrls = excludeUrls,
                        allowHls = allowHls
                    )
                    ?: youTubeFallbackExtractor.resolveProxyMirrors(
                        videoId = videoId,
                        quality = quality,
                        preferVideo = preferVideo,
                        fallbackToAudioIfNoVideo = fallbackToAudioIfNoVideo,
                        excludeUrls = excludeUrls,
                        allowHls = allowHls
                    )
            }

            StreamEngine.BRAVE_PIPE -> {
                bravePipeEngine.resolveYouTube(
                    videoId = videoId,
                    quality = quality,
                    preferVideo = preferVideo,
                    fallbackToAudioIfNoVideo = fallbackToAudioIfNoVideo,
                    excludeUrls = excludeUrls,
                    allowHls = allowHls
                )
                    ?: youTubeFallbackExtractor.resolveExtendedInnertube(
                        videoId = videoId,
                        quality = quality,
                        preferVideo = preferVideo,
                        fallbackToAudioIfNoVideo = fallbackToAudioIfNoVideo,
                        excludeUrls = excludeUrls,
                        allowHls = allowHls
                    )
                    ?: youTubeFallbackExtractor.resolveProxyMirrors(
                        videoId = videoId,
                        quality = quality,
                        preferVideo = preferVideo,
                        fallbackToAudioIfNoVideo = fallbackToAudioIfNoVideo,
                        excludeUrls = excludeUrls,
                        allowHls = allowHls
                    )
            }

            StreamEngine.AUTO -> {
                // Race fast native eXtended InnerTube clients & BravePipe (NewPipe) concurrently —
                // whichever returns a verified playable stream first wins for fastest possible startup!
                val raceWinner = runCatching {
                    val completion = java.util.concurrent.ExecutorCompletionService<StreamResolution?>(raceExecutor)
                    val tasks = listOf(
                        completion.submit {
                            youTubeFallbackExtractor.resolveDirectInnertube(
                                videoId = videoId,
                                quality = quality,
                                preferVideo = preferVideo,
                                fallbackToAudioIfNoVideo = fallbackToAudioIfNoVideo,
                                excludeUrls = excludeUrls,
                                allowHls = allowHls
                            )
                        },
                        completion.submit {
                            bravePipeEngine.resolveYouTube(
                                videoId = videoId,
                                quality = quality,
                                preferVideo = preferVideo,
                                fallbackToAudioIfNoVideo = fallbackToAudioIfNoVideo,
                                excludeUrls = excludeUrls,
                                allowHls = allowHls
                            )
                        }
                    )
                    var winner: StreamResolution? = null
                    try {
                        repeat(tasks.size) {
                            val finished = completion.poll(9500L, java.util.concurrent.TimeUnit.MILLISECONDS) ?: return@repeat
                            val candidate = runCatching { finished.get() }.getOrNull()
                            if (candidate != null) {
                                winner = candidate
                                return@repeat
                            }
                        }
                    } finally {
                        tasks.forEach { it.cancel(true) }
                    }
                    winner
                }.getOrNull()

                raceWinner
                    ?: youTubeFallbackExtractor.resolveDecipheredInnertube(
                        videoId = videoId,
                        quality = quality,
                        preferVideo = preferVideo,
                        fallbackToAudioIfNoVideo = fallbackToAudioIfNoVideo,
                        excludeUrls = excludeUrls,
                        allowHls = allowHls
                    )
                    ?: youTubeFallbackExtractor.resolveProxyMirrors(
                        videoId = videoId,
                        quality = quality,
                        preferVideo = preferVideo,
                        fallbackToAudioIfNoVideo = fallbackToAudioIfNoVideo,
                        excludeUrls = excludeUrls,
                        allowHls = allowHls
                    )
            }
        }
    }

    private fun searchSoundCloud(query: String, filter: SearchFilter): SearchResults {
        return runCatching {
            val contentFilter = when (filter) {
                SearchFilter.PLAYLISTS, SearchFilter.ALBUMS -> listOf("playlists")
                SearchFilter.ARTISTS -> listOf("users")
                else -> listOf("tracks")
            }
            val qh = soundCloudService.searchQHFactory.fromQuery(query, contentFilter, "")
            val searchInfo = SearchInfo.getInfo(soundCloudService, qh)
            val songs = mutableListOf<Song>()
            val collections = mutableListOf<RemoteCollection>()

            searchInfo.relatedItems.forEach { item ->
                when (item) {
                    is StreamInfoItem -> item.toSoundCloudSongOrNull()?.let(songs::add)
                    is PlaylistInfoItem -> collections += item.toRemoteCollection(
                        soundCloudService,
                        if (filter == SearchFilter.ALBUMS) CollectionType.ALBUM else CollectionType.PLAYLIST
                    )
                    is ChannelInfoItem -> collections += item.toRemoteCollection(soundCloudService)
                }
            }
            SearchResults(songs = songs, collections = collections)
        }.getOrDefault(SearchResults())
    }

    private fun searchYouTubeCategory(
        query: String,
        contentFilter: String,
        isVideo: Boolean,
        collectionType: CollectionType
    ): SearchResults {
        return runCatching {
            val qh = youtubeService.searchQHFactory.fromQuery(query, listOf(contentFilter), "")
            val searchInfo = SearchInfo.getInfo(youtubeService, qh)
            val songs = mutableListOf<Song>()
            val videos = mutableListOf<Song>()
            val collections = mutableListOf<RemoteCollection>()

            searchInfo.relatedItems.forEach { item ->
                when (item) {
                    is StreamInfoItem -> item.toYouTubeSongOrNull(isVideo = isVideo)?.let {
                        if (isVideo) videos += it else songs += it
                    }
                    is PlaylistInfoItem -> collections += item.toRemoteCollection(youtubeService, collectionType)
                    is ChannelInfoItem -> collections += item.toRemoteCollection(youtubeService)
                }
            }
            SearchResults(songs = songs, videos = videos, collections = collections)
        }.getOrDefault(SearchResults())
    }

    private fun rankFallbackCandidates(
        candidates: List<Song>,
        titleHint: String?,
        artistHint: String?
    ): List<Song> {
        if (candidates.isEmpty()) return emptyList()
        val normRegex = Regex("[^\\p{L}\\p{N} ]")
        val cleanTitle = titleHint?.lowercase()?.replace(normRegex, " ")?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
        val titleTokens = cleanTitle.split(" ").filter { it.length >= 2 }
        val cleanArtist = artistHint?.lowercase()
            ?.takeUnless {
                it == "unknown artist" || it == "independent artist" ||
                    it == "youtube music" || it == "soundcloud artist"
            }
            ?.replace(normRegex, " ")?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
        val noiseKeywords = listOf("karaoke", "instrumental", "8d audio", "nightcore", "slowed", "type beat")

        return candidates
            .distinctBy { it.id }
            .mapNotNull { song ->
                val sTitle = song.title.lowercase().replace(normRegex, " ").replace(Regex("\\s+"), " ").trim()
                val sArtist = song.artist.lowercase().replace(normRegex, " ").replace(Regex("\\s+"), " ").trim()
                var score = 0.0
                if (cleanTitle.isNotEmpty()) {
                    val exactMatch = sTitle == cleanTitle
                    val substringMatch = sTitle.contains(cleanTitle)
                    val matchedTokenRatio = if (titleTokens.isNotEmpty()) {
                        titleTokens.count { sTitle.contains(it) }.toDouble() / titleTokens.size
                    } else 0.0

                    if (!exactMatch && !substringMatch && matchedTokenRatio < 0.65) {
                        return@mapNotNull null
                    }
                    if (exactMatch) score += 200.0
                    else if (substringMatch) score += 120.0
                    score += matchedTokenRatio * 100.0
                    for (noise in noiseKeywords) {
                        if (sTitle.contains(noise) && !cleanTitle.contains(noise)) score -= 180.0
                    }
                }
                if (cleanArtist.isNotEmpty() && (sArtist.contains(cleanArtist) || sTitle.contains(cleanArtist))) {
                    score += 80.0
                }
                if (song.durationMs > 45_000L) score += 30.0
                if (cleanTitle.isNotEmpty() && score < 65.0) return@mapNotNull null
                song to score
            }
            .sortedByDescending { it.second }
            .map { it.first }
    }

    private fun buildFallbackQuery(titleHint: String?, artistHint: String?): String {
        val cleanTitle = titleHint?.trim().orEmpty()
            .replace(Regex("\\((official|music|audio|video|lyric|lyrics|hd|4k|visualizer).*?\\)", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\[(official|music|audio|video|lyric|lyrics|hd|4k|visualizer).*?]", RegexOption.IGNORE_CASE), "")
            .trim()
        val cleanArtist = artistHint?.trim().orEmpty()
            .removeSuffix(" - Topic")
            .replace(Regex("\\s*(VEVO|Official)$", RegexOption.IGNORE_CASE), "")
            .trim()
            .takeIf {
                it.isNotBlank() &&
                    !it.equals("Unknown Artist", ignoreCase = true) &&
                    !it.equals("Independent Artist", ignoreCase = true) &&
                    !it.equals("YouTube Music", ignoreCase = true) &&
                    !it.equals("SoundCloud Artist", ignoreCase = true)
            }
            .orEmpty()
        return listOf(cleanTitle, cleanArtist).filter { it.isNotBlank() }.joinToString(" ").trim()
    }

    internal fun encodeSoundCloudId(url: String): String {
        val encoded = Base64.getUrlEncoder().withoutPadding()
            .encodeToString(url.toByteArray(Charsets.UTF_8))
        val id = "$SOUNDCLOUD_PREFIX$encoded"
        soundCloudUrlMap[id] = url
        return id
    }

    internal fun decodeSoundCloudUrl(songId: String): String? {
        soundCloudUrlMap[songId]?.let { return it }
        if (!songId.startsWith(SOUNDCLOUD_PREFIX)) return null
        val payload = songId.removePrefix(SOUNDCLOUD_PREFIX)
        if (payload.startsWith("h_")) return null
        return runCatching {
            String(Base64.getUrlDecoder().decode(payload), Charsets.UTF_8)
        }.getOrNull()?.takeIf { it.startsWith("http") }
    }

    private fun rankSongsByPopularity(
        query: String,
        youtubeSongs: List<Song>,
        soundCloudSongs: List<Song>,
        audiusSongs: List<Song>
    ): List<Song> {
        val normQuery = query.lowercase().replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()
        val queryTokens = normQuery.split(' ').filter { it.length >= 2 }
        val noiseKeywords = listOf("karaoke", "instrumental", "slowed", "reverb", "nightcore", "8d audio", "type beat", "cover", "live")

        val ytChartRank = youtubeSongs.mapIndexed { idx, song -> song.id to idx }.toMap()
        val scChartRank = soundCloudSongs.mapIndexed { idx, song -> song.id to idx }.toMap()

        fun relevanceScore(song: Song): Double {
            val titleNorm = song.title.lowercase().replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()
            val artistNorm = song.artist.lowercase().replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()
            val combinedText = "$titleNorm $artistNorm"

            var relevance = 0.0
            if (normQuery.isNotEmpty()) {
                when {
                    titleNorm == normQuery -> relevance += 320.0
                    titleNorm.startsWith(normQuery) -> relevance += 220.0
                    titleNorm.contains(normQuery) -> relevance += 160.0
                    combinedText.contains(normQuery) -> relevance += 120.0
                }
                if (queryTokens.isNotEmpty()) {
                    val matchedTokens = queryTokens.count { combinedText.contains(it) }
                    val ratio = matchedTokens.toDouble() / queryTokens.size.toDouble()
                    relevance += ratio * 160.0
                }
                for (noise in noiseKeywords) {
                    if (titleNorm.contains(noise) && !normQuery.contains(noise)) {
                        relevance -= 220.0
                    }
                }
            }
            return relevance
        }

        fun popularityScore(song: Song): Double {
            return if (song.popularityScore > 0L) {
                kotlin.math.log10(song.popularityScore.toDouble() + 1.0) * 140.0
            } else {
                val ytPos = ytChartRank[song.id]
                val scPos = scChartRank[song.id]
                when {
                    ytPos != null -> (20 - ytPos).coerceAtLeast(1) * 58.0
                    scPos != null -> (12 - scPos).coerceAtLeast(1) * 28.0
                    else -> 0.0
                }
            }
        }

        return (youtubeSongs + soundCloudSongs + audiusSongs)
            .distinctBy { it.id }
            .sortedWith(
                compareByDescending<Song> { popularityScore(it) + relevanceScore(it) }
                    .thenByDescending { it.popularityScore }
            )
    }

    private fun rankVideosByPopularity(query: String, videos: List<Song>): List<Song> {
        val normQuery = query.lowercase().replace(Regex("[^a-z0-9 ]"), " ").trim()
        return videos
            .distinctBy { it.id }
            .sortedWith(
                compareByDescending<Song> { it.popularityScore }
                    .thenByDescending {
                        val titleNorm = it.title.lowercase()
                        if (normQuery.isNotEmpty() && titleNorm.contains(normQuery)) 1 else 0
                    }
            )
    }

    private fun bestThumbnailUrl(thumbnails: List<Image>): String? {
        val raw = thumbnails
            .maxByOrNull { it.width.coerceAtLeast(1).toLong() * it.height.coerceAtLeast(1).toLong() }
            ?.url
            ?: thumbnails.firstOrNull()?.url
        return upgradeArtworkUrl(raw)
    }

    private fun StreamInfoItem.toYouTubeSongOrNull(isVideo: Boolean): Song? {
        val rawId = extractYouTubeId(url) ?: return null
        val bestThumb = bestThumbnailUrl(thumbnails)
        val safeDurationMs = if (duration > 0) duration * 1000L else 0L
        return Song(
            id = rawId,
            title = name.ifBlank { "Untitled Track" },
            artist = uploaderName?.takeIf { it.isNotBlank() } ?: "Unknown Artist",
            album = if (isVideo) "YouTube Video" else "",
            durationMs = safeDurationMs,
            artworkUrl = bestThumb,
            sourceType = SourceType.STREAM,
            popularityScore = viewCount.coerceAtLeast(0L),
            isVideo = isVideo
        )
    }

    private fun StreamInfoItem.toSoundCloudSongOrNull(): Song? {
        if (url.isNullOrBlank()) return null
        val bestThumb = bestThumbnailUrl(thumbnails)
        val safeDurationMs = if (duration > 0) duration * 1000L else 0L
        return Song(
            id = encodeSoundCloudId(url),
            title = name.ifBlank { "Untitled Track" },
            artist = uploaderName?.takeIf { it.isNotBlank() } ?: "SoundCloud Artist",
            album = "",
            durationMs = safeDurationMs,
            artworkUrl = bestThumb,
            sourceType = SourceType.STREAM,
            popularityScore = viewCount.coerceAtLeast(0L),
            isVideo = false
        )
    }

    private fun PlaylistInfoItem.toRemoteCollection(
        service: org.schabi.newpipe.extractor.StreamingService,
        type: CollectionType
    ): RemoteCollection {
        val id = runCatching { service.playlistLHFactory.fromUrl(url).id }.getOrDefault(url.hashCode().toString())
        val bestThumb = bestThumbnailUrl(thumbnails)
        return RemoteCollection(
            id = id,
            title = name.ifBlank { "Playlist" },
            subtitle = uploaderName?.takeIf { it.isNotBlank() } ?: "$streamCount tracks",
            artworkUrl = bestThumb,
            type = type,
            url = url
        )
    }

    private fun ChannelInfoItem.toRemoteCollection(
        service: org.schabi.newpipe.extractor.StreamingService
    ): RemoteCollection {
        val id = runCatching { service.channelLHFactory.fromUrl(url).id }.getOrDefault(url.hashCode().toString())
        val bestThumb = bestThumbnailUrl(thumbnails)
        return RemoteCollection(
            id = id,
            title = name.ifBlank { "Artist" },
            subtitle = "Artist",
            artworkUrl = bestThumb,
            type = CollectionType.ARTIST,
            url = url
        )
    }

    private fun extractYouTubeId(url: String): String? {
        return runCatching {
            youtubeService.streamLHFactory.fromUrl(url).id
        }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: Regex("(?:v=|youtu\\.be/|shorts/)([a-zA-Z0-9_-]{11})")
                .find(url)?.groupValues?.getOrNull(1)
    }

    private companion object {
        const val TAG = "NewPipeSource"
        const val SOUNDCLOUD_PREFIX = "sc_"
        const val BANDCAMP_PREFIX = "bc_"
        const val CACHE_TTL_MS = 5L * 60L * 1000L
        const val SOURCE_TIMEOUT_MS = 4500L
    }
}
