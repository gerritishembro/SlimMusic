package com.example.echomusic.data.repository

import com.example.echomusic.data.local.ArtistAffinityDao
import com.example.echomusic.data.local.ArtistAffinityEntity
import com.example.echomusic.data.local.DataStoreManager
import com.example.echomusic.data.local.PlaylistDao
import com.example.echomusic.data.local.PlaylistEntity
import com.example.echomusic.data.local.PlaylistSongCrossRef
import com.example.echomusic.data.local.SearchHistoryDao
import com.example.echomusic.data.local.SearchHistoryEntity
import com.example.echomusic.data.local.SlimDiskCache
import com.example.echomusic.data.local.SongDao
import com.example.echomusic.data.local.SongStatusRow
import com.example.echomusic.data.local.SwrCacheEntry
import com.example.echomusic.data.local.toDomain
import com.example.echomusic.data.local.toEntity
import com.example.echomusic.data.remote.MusicSourceProvider
import com.example.echomusic.data.remote.SyncedYouTubeLibrary
import com.example.echomusic.data.remote.SyncedYouTubePlaylist
import com.example.echomusic.domain.model.AudioQuality
import com.example.echomusic.domain.model.HomeFeed
import com.example.echomusic.domain.model.Playlist
import com.example.echomusic.domain.model.SearchFilter
import com.example.echomusic.domain.model.SearchResults
import com.example.echomusic.domain.model.Song
import com.example.echomusic.domain.model.StreamResolution
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class SwipeAdaptationResult(
    val artistBlocked: Boolean,
    val blockedArtistKey: String,
    val artistName: String
)

@Singleton
class MusicRepository @Inject constructor(
    private val sourceProvider: MusicSourceProvider,
    private val localMediaRepository: LocalMediaRepository,
    private val songDao: SongDao,
    private val playlistDao: PlaylistDao,
    private val searchHistoryDao: SearchHistoryDao,
    private val artistAffinityDao: ArtistAffinityDao,
    private val dataStoreManager: DataStoreManager,
    private val cloudSyncRepository: CloudSyncRepository,
    private val diskCache: SlimDiskCache
) {
    private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _optimisticLikes = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val optimisticLikes: StateFlow<Map<String, Boolean>> = _optimisticLikes.asStateFlow()

    fun observeSongStatusesMap(): Flow<Map<String, SongStatusRow>> = combine(
        songDao.observeSongStatuses(),
        _optimisticLikes
    ) { rows, optimistic ->
        val map = rows.associateBy { it.id }.toMutableMap()
        optimistic.forEach { (id, liked) ->
            val current = map[id]
            if (current != null) {
                map[id] = current.copy(liked = liked)
            } else if (liked) {
                map[id] = SongStatusRow(id = id, liked = true, downloaded = false, downloadProgress = 0f)
            }
        }
        map
    }

    fun observeTasteSeedCount(): Flow<Int> = songDao.observeTasteSeedCount()

    fun observeAuthSignedIn(): Flow<Boolean> = cloudSyncRepository.observeAuthSignedIn()

    fun observeLikedSongs(): Flow<List<Song>> =
        songDao.observeLikedSongs().map { list -> list.map { it.toDomain() } }

    fun observeDownloadedSongs(): Flow<List<Song>> =
        songDao.observeDownloadedSongs().map { list -> list.map { it.toDomain() } }

    fun observeRecentHistory(limit: Int = 20): Flow<List<Song>> =
        songDao.observeRecentHistory(limit).map { list -> list.map { it.toDomain() } }

    fun observeLibrarySongs(): Flow<List<Song>> =
        songDao.observeLibrarySongs().map { list -> list.map { it.toDomain() } }

    fun observePlaylists(): Flow<List<Playlist>> =
        playlistDao.observePlaylistsWithCount().map { rows ->
            rows.map { row ->
                Playlist(
                    id = row.id,
                    name = row.name,
                    description = row.description,
                    artworkUrl = com.example.echomusic.domain.model.upgradeArtworkUrl(row.artworkUrl),
                    trackCount = row.trackCount,
                    createdAt = row.createdAt,
                    updatedAt = row.updatedAt,
                    source = row.source,
                    externalUrl = row.externalUrl,
                    sortOrder = row.sortOrder
                )
            }
        }

    fun observePlaylist(playlistId: String): Flow<Playlist?> =
        playlistDao.observePlaylist(playlistId).map { it?.toDomain() }

    fun observePlaylistSongs(playlistId: String): Flow<List<Song>> =
        playlistDao.observePlaylistSongs(playlistId).map { list -> list.map { it.toDomain() } }

    fun observeSearchHistory(): Flow<List<String>> =
        searchHistoryDao.observeHistory().map { list -> list.map { it.query } }

    suspend fun saveSearchQuery(query: String) {
        val trimmed = query.trim()
        if (trimmed.isNotEmpty()) {
            searchHistoryDao.upsertQuery(SearchHistoryEntity(query = trimmed))
        }
    }

    suspend fun removeSearchQuery(query: String) = searchHistoryDao.deleteQuery(query)

    suspend fun clearSearchHistory() = searchHistoryDao.clearAll()

    suspend fun getCachedSearch(query: String, filter: SearchFilter): SwrCacheEntry<SearchResults>? {
        val trimmed = query.trim()
        if (trimmed.isBlank() || filter == SearchFilter.LOCAL) return null
        return diskCache.getSearchResults(trimmed, filter)
    }

    suspend fun search(query: String, filter: SearchFilter): Result<SearchResults> {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return Result.success(SearchResults())

        if (filter == SearchFilter.LOCAL) {
            val localMatches = localMediaRepository.searchLocalSongs(trimmed)
            return Result.success(SearchResults(songs = localMatches))
        }

        val remoteResult = sourceProvider.search(trimmed, filter)
        remoteResult.onSuccess { raw ->
            diskCache.putSearchResults(trimmed, filter, raw)
        }
        if (filter == SearchFilter.ALL) {
            val localMatches = localMediaRepository.searchLocalSongs(trimmed)
            return remoteResult.map { remote ->
                val enrichedRemote = remote.songs.map { mergeLocalFlags(it) }
                val enrichedVideos = remote.videos.map { mergeLocalFlags(it) }
                val exactLocal = localMatches.filter {
                    it.title.equals(trimmed, ignoreCase = true) ||
                        it.title.startsWith(trimmed, ignoreCase = true)
                }
                val otherLocal = localMatches.filterNot { it in exactLocal }
                remote.copy(
                    songs = (exactLocal + enrichedRemote + otherLocal).distinctBy { it.id },
                    videos = enrichedVideos
                )
            }
        }

        return remoteResult.map { remote ->
            remote.copy(
                songs = remote.songs.map { mergeLocalFlags(it) },
                videos = remote.videos.map { mergeLocalFlags(it) }
            )
        }
    }

    suspend fun enrichCachedSearch(trimmed: String, filter: SearchFilter, raw: SearchResults): SearchResults {
        val enrichedSongs = raw.songs.map { mergeLocalFlags(it) }
        val enrichedVideos = raw.videos.map { mergeLocalFlags(it) }
        return if (filter == SearchFilter.ALL) {
            val localMatches = localMediaRepository.searchLocalSongs(trimmed)
            val exactLocal = localMatches.filter {
                it.title.equals(trimmed, ignoreCase = true) ||
                    it.title.startsWith(trimmed, ignoreCase = true)
            }
            val otherLocal = localMatches.filterNot { it in exactLocal }
            raw.copy(
                songs = (exactLocal + enrichedSongs + otherLocal).distinctBy { it.id },
                videos = enrichedVideos
            )
        } else {
            raw.copy(songs = enrichedSongs, videos = enrichedVideos)
        }
    }

    fun getCachedHomeFeed(mood: String?): SwrCacheEntry<HomeFeed>? = diskCache.getHomeFeed(mood)

    suspend fun getHomeFeed(mood: String?): Result<HomeFeed> = coroutineScope {
        val dislikedIds = songDao.getDislikedSongIds().toSet()
        val blockedArtists = artistAffinityDao.getBlockedArtistKeys().toSet()
        val positiveArtists = artistAffinityDao.getTopPositiveArtists(4)
            .filterNot { normalizeArtistKey(it) in blockedArtists }
        val seedEntities = songDao.getTasteSeedSongs(35)
        val seedSongs = seedEntities.map { it.toDomain() }
        val seedArtists = seedSongs
            .groupBy { it.artist.trim() }
            .filterKeys {
                it.isNotBlank() &&
                    !it.equals("Unknown Artist", ignoreCase = true) &&
                    !it.equals("Independent Artist", ignoreCase = true) &&
                    normalizeArtistKey(it) !in blockedArtists
            }
            .entries
            .sortedByDescending { (_, group) ->
                group.sumOf { (if (it.liked) 5 else 1) + it.playCount * 2 }
            }
            .map { it.key }
        val topArtists = (positiveArtists + seedArtists).distinct().take(4)

        val feedDeferred = async { sourceProvider.getHomeFeed(mood) }
        val tasteDeferred = async {
            if (seedSongs.isNotEmpty() || topArtists.isNotEmpty()) {
                sourceProvider.getTasteRecommendations(
                    seedArtists = topArtists,
                    seedSongs = seedSongs,
                    excludeIds = dislikedIds + seedSongs.map { it.id }.toSet()
                ).getOrNull().orEmpty()
            } else if (cloudSyncRepository.isSignedIn) {
                sourceProvider.getDiscoveryPool(
                    seedArtists = emptyList(),
                    exploreQueries = listOf("top hits electronic pop", "melodic chill beats"),
                    includeVideos = false
                ).getOrNull().orEmpty().take(12)
            } else {
                emptyList()
            }
        }

        val baseFeedResult = feedDeferred.await()
        val rawTasteSongs = tasteDeferred.await()
            .filterNot { it.id in dislikedIds || normalizeArtistKey(it.artist) in blockedArtists }

        baseFeedResult.map { feed ->
            val filteredQuickPicks = feed.quickPicks
                .filterNot { it.id in dislikedIds || normalizeArtistKey(it.artist) in blockedArtists }
                .map { mergeLocalFlags(it) }
            val finalForYou = if (rawTasteSongs.isNotEmpty()) {
                rawTasteSongs
                    .filterNot { it.isVideo }
                    .map { mergeLocalFlags(it) }
            } else if (cloudSyncRepository.isSignedIn) {
                filteredQuickPicks
                    .filterNot { it.isVideo }
                    .take(8)
            } else {
                emptyList()
            }
            val finalFeed = feed.copy(
                forYouSongs = finalForYou,
                tasteReason = "",
                quickPicks = filteredQuickPicks
            )
            diskCache.putHomeFeed(mood, finalFeed)
            finalFeed
        }
    }

    suspend fun getSmartRandomDiscovery(limit: Int = 20): Result<List<Song>> = coroutineScope {
        val knownIds = songDao.getAllKnownSongIds().toSet()
        val blockedArtists = artistAffinityDao.getBlockedArtistKeys().toSet()
        val positiveArtists = artistAffinityDao.getTopPositiveArtists(5)
            .filterNot { normalizeArtistKey(it) in blockedArtists }
        val seedSongs = songDao.getTasteSeedSongs(25).map { it.toDomain() }
        val seedArtists = seedSongs
            .map { it.artist.trim() }
            .filter {
                it.isNotBlank() &&
                    !it.equals("Unknown Artist", ignoreCase = true) &&
                    !it.equals("Independent Artist", ignoreCase = true) &&
                    normalizeArtistKey(it) !in blockedArtists
            }
            .distinct()

        val selectedArtists = (positiveArtists + seedArtists).distinct().shuffled().take(2)
        val freshStyles = listOf(
            "indie synth electronic",
            "melodic hip hop",
            "neo soul groove",
            "dream pop acoustic",
            "future bass chill",
            "alt rnb vibes",
            "europop dance hits",
            "afrobeats groove"
        ).shuffled().take(2)

        sourceProvider.getDiscoveryPool(
            seedArtists = selectedArtists,
            exploreQueries = freshStyles,
            includeVideos = false
        ).map { pool ->
            pool.filter { song ->
                song.id !in knownIds &&
                    normalizeArtistKey(song.artist) !in blockedArtists &&
                    !song.isVideo
            }
                .distinctBy { it.id }
                .shuffled()
                .take(limit)
                .map { mergeLocalFlags(it) }
        }
    }

    suspend fun getDiscoverDeck(
        limit: Int = 18,
        sessionExcludeIds: Set<String> = emptySet(),
        pivotFresh: Boolean = false
    ): Result<List<Song>> = coroutineScope {
        val dislikedIds = songDao.getDislikedSongIds().toSet()
        val blockedArtists = artistAffinityDao.getBlockedArtistKeys().toSet()
        val positiveArtists = artistAffinityDao.getTopPositiveArtists(5)
            .filterNot { normalizeArtistKey(it) in blockedArtists }
        val seedSongs = songDao.getTasteSeedSongs(20).map { it.toDomain() }
        val seedArtists = if (pivotFresh) {
            positiveArtists
        } else {
            (positiveArtists + seedSongs.map { it.artist.trim() })
                .filter {
                    it.isNotBlank() &&
                        !it.equals("Unknown Artist", ignoreCase = true) &&
                        !it.equals("Independent Artist", ignoreCase = true) &&
                        normalizeArtistKey(it) !in blockedArtists
                }
                .distinct()
        }.shuffled().take(2)

        val freshGenres = if (pivotFresh) {
            listOf(
                "underground indie synthwave",
                "neo soul jazz groove",
                "chill deep house",
                "acoustic indie folk",
                "melodic lo-fi beats",
                "uk garage dance"
            )
        } else {
            listOf(
                "new music hits",
                "trending indie electronic",
                "melodic pop beats",
                "rnb soul tracks"
            )
        }.shuffled().take(2)

        val excludeAll = dislikedIds + sessionExcludeIds
        sourceProvider.getDiscoveryPool(
            seedArtists = seedArtists,
            exploreQueries = freshGenres,
            includeVideos = true
        ).map { pool ->
            pool.filter { song ->
                song.id !in excludeAll &&
                    normalizeArtistKey(song.artist) !in blockedArtists
            }
                .distinctBy { it.id }
                .shuffled()
                .take(limit)
                .map { mergeLocalFlags(it) }
        }
    }

    suspend fun recordSwipeFeedback(song: Song, liked: Boolean): SwipeAdaptationResult {
        val existing = songDao.getSongById(song.id)
        val updated = (existing?.toDomain() ?: song).copy(
            liked = liked,
            disliked = !liked
        )
        songDao.upsertSong(updated.toEntity(existingAddedAt = existing?.addedAt ?: System.currentTimeMillis()))
        if (liked && cloudSyncRepository.isSignedIn) {
            cloudSyncRepository.syncLikedSong(updated, true)
        }

        val artistName = song.artist.trim().ifBlank { "Unknown Artist" }
        val artistKey = normalizeArtistKey(artistName)
        if (artistKey.isBlank() || artistKey == "unknown artist" || artistKey == "independent artist") {
            return SwipeAdaptationResult(
                artistBlocked = false,
                blockedArtistKey = artistKey,
                artistName = artistName
            )
        }
        val current = artistAffinityDao.getAffinity(artistKey)
        val newScore = if (liked) {
            ((current?.score ?: 0) + 2).coerceAtMost(20)
        } else {
            ((current?.score ?: 0) - 2).coerceAtLeast(-10)
        }
        val newStreak = if (liked) 0 else ((current?.negativeStreak ?: 0) + 1)
        artistAffinityDao.upsertAffinity(
            ArtistAffinityEntity(
                artistKey = artistKey,
                artistName = artistName,
                score = newScore,
                negativeStreak = newStreak,
                updatedAt = System.currentTimeMillis()
            )
        )
        return SwipeAdaptationResult(
            artistBlocked = !liked && (newScore <= -3 || newStreak >= 2),
            blockedArtistKey = artistKey,
            artistName = artistName
        )
    }

    fun normalizeArtistKey(artist: String): String =
        artist.lowercase()
            .replace(Regex("\\s*(feat\\.|ft\\.|featuring|&|,).*"), "")
            .replace(Regex("[^a-z0-9 ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    suspend fun getRemotePlaylistTracks(urlOrId: String): Result<List<Song>> =
        sourceProvider.getPlaylistTracks(urlOrId).map { tracks ->
            tracks.map { mergeLocalFlags(it) }
        }

    suspend fun importSyncedYouTubePlaylists(synced: List<SyncedYouTubePlaylist>) {
        synced.forEach { entry ->
            val pl = entry.playlist
            val existing = playlistDao.getPlaylistById(pl.id)
            playlistDao.upsertPlaylist(
                PlaylistEntity(
                    id = pl.id,
                    name = pl.name,
                    description = pl.description,
                    artworkUrl = pl.artworkUrl ?: existing?.artworkUrl,
                    createdAt = existing?.createdAt ?: pl.createdAt,
                    updatedAt = pl.updatedAt,
                    source = Playlist.SOURCE_YTMUSIC,
                    externalUrl = pl.externalUrl
                )
            )
            entry.tracks.forEach { cacheSongMetadata(it) }
            if (entry.tracks.isNotEmpty()) {
                playlistDao.replacePlaylistTracks(pl.id, entry.tracks.map { it.id })
            }
        }
    }

    suspend fun importSyncedYouTubeLibrary(synced: SyncedYouTubeLibrary) {
        importSyncedYouTubePlaylists(synced.playlists)
        synced.likedTracks.forEach { likedSong ->
            val existing = songDao.getSongById(likedSong.id)
            val entity = if (existing != null) {
                existing.copy(liked = true)
            } else {
                likedSong.copy(liked = true).toEntity()
            }
            songDao.upsertSong(entity)
        }
    }

    suspend fun importYouTubePlaylistByUrl(urlOrId: String): Result<Playlist> {
        return sourceProvider.getPlaylistDetails(urlOrId).map { details ->
            val playlistId = "ytpl_${details.id.ifBlank { UUID.randomUUID().toString().take(12) }}"
            val now = System.currentTimeMillis()
            val entity = PlaylistEntity(
                id = playlistId,
                name = details.title,
                description = "Imported from YouTube Music",
                artworkUrl = details.artworkUrl ?: details.tracks.firstOrNull()?.artworkUrl,
                createdAt = now,
                updatedAt = now,
                source = Playlist.SOURCE_YTMUSIC,
                externalUrl = if (urlOrId.startsWith("http")) urlOrId else "https://music.youtube.com/playlist?list=${details.id}"
            )
            playlistDao.upsertPlaylist(entity)
            details.tracks.forEach { cacheSongMetadata(it) }
            if (details.tracks.isNotEmpty()) {
                playlistDao.replacePlaylistTracks(playlistId, details.tracks.map { it.id })
            }
            entity.toDomain(trackCount = details.tracks.size)
        }
    }

    suspend fun getRelatedSongs(videoId: String): Result<List<Song>> =
        sourceProvider.getRelatedSongs(videoId).map { tracks ->
            tracks.map { mergeLocalFlags(it) }
        }

    suspend fun getSimilarSongsForSinglePlay(seedSong: Song, limit: Int = 18): List<Song> = coroutineScope {
        val dislikedIds = songDao.getDislikedSongIds().toSet()
        val blockedArtists = artistAffinityDao.getBlockedArtistKeys().toSet()

        val relatedDeferred = async {
            if (!seedSong.id.startsWith("local_")) {
                getRelatedSongs(seedSong.id).getOrNull().orEmpty()
            } else emptyList()
        }
        val tasteDeferred = async {
            val artist = seedSong.artist.trim()
            val seeds = listOfNotNull(
                artist.takeIf {
                    it.isNotBlank() &&
                        !it.equals("Unknown Artist", ignoreCase = true) &&
                        !it.equals("Independent Artist", ignoreCase = true)
                }
            )
            sourceProvider.getTasteRecommendations(
                seedArtists = seeds,
                seedSongs = listOf(seedSong),
                excludeIds = dislikedIds + seedSong.id
            ).getOrNull().orEmpty()
        }

        val combined = (relatedDeferred.await() + tasteDeferred.await())
            .filter {
                it.id != seedSong.id &&
                    it.id !in dislikedIds &&
                    normalizeArtistKey(it.artist) !in blockedArtists
            }
            .distinctBy { it.id }

        if (combined.isNotEmpty()) {
            combined.take(limit).map { mergeLocalFlags(it) }
        } else {
            val fallbackFeed = sourceProvider.getHomeFeed(null).getOrNull()?.quickPicks.orEmpty()
            fallbackFeed
                .filter { it.id != seedSong.id && it.id !in dislikedIds }
                .distinctBy { it.id }
                .take(limit)
                .map { mergeLocalFlags(it) }
        }
    }

    suspend fun pickRandomRecommendedSong(excludeId: String? = null): Song? = coroutineScope {
        val dislikedIds = songDao.getDislikedSongIds().toSet()
        val blockedArtists = artistAffinityDao.getBlockedArtistKeys().toSet()
        val likedSongs = songDao.observeLikedSongs().first()
            .map { it.toDomain() }
            .filter {
                !it.isVideo &&
                    !it.disliked &&
                    it.id != excludeId &&
                    it.id !in dislikedIds &&
                    normalizeArtistKey(it.artist) !in blockedArtists
            }
        val seedSongs = songDao.getTasteSeedSongs(35)
            .map { it.toDomain() }
            .filter {
                !it.isVideo &&
                    !it.disliked &&
                    it.id != excludeId &&
                    it.id !in dislikedIds &&
                    normalizeArtistKey(it.artist) !in blockedArtists
            }
        val positiveArtists = artistAffinityDao.getTopPositiveArtists(6)
            .filterNot { normalizeArtistKey(it) in blockedArtists }
        val seedArtists = (positiveArtists + (likedSongs + seedSongs).map { it.artist.trim() })
            .filter {
                it.isNotBlank() &&
                    !it.equals("Unknown Artist", ignoreCase = true) &&
                    !it.equals("Independent Artist", ignoreCase = true) &&
                    normalizeArtistKey(it) !in blockedArtists
            }
            .distinct()
            .take(5)

        val tasteRelated = if (likedSongs.isNotEmpty() || seedSongs.isNotEmpty() || seedArtists.isNotEmpty()) {
            val anchor = (likedSongs + seedSongs).randomOrNull()
            val relatedDeferred = async {
                if (anchor != null && !anchor.id.startsWith("local_")) {
                    getRelatedSongs(anchor.id).getOrNull().orEmpty()
                } else emptyList()
            }
            val tasteDeferred = async {
                sourceProvider.getTasteRecommendations(
                    seedArtists = seedArtists,
                    seedSongs = (likedSongs + seedSongs).distinctBy { it.id }.take(15),
                    excludeIds = dislikedIds + setOfNotNull(excludeId)
                ).getOrNull().orEmpty()
            }
            (tasteDeferred.await() + relatedDeferred.await())
                .filter {
                    !it.isVideo &&
                        it.id != excludeId &&
                        it.id !in dislikedIds &&
                        normalizeArtistKey(it.artist) !in blockedArtists
                }
                .distinctBy { it.id }
                .map { mergeLocalFlags(it) }
        } else {
            emptyList()
        }

        // Strongly favor tracks aligned with the user's likes & taste matches (no unrelated random genres)
        val combinedPool = buildList {
            if (tasteRelated.isNotEmpty()) addAll(tasteRelated.shuffled().take(10))
            if (likedSongs.isNotEmpty()) addAll(likedSongs.shuffled().take(8))
            if (seedSongs.isNotEmpty()) addAll(seedSongs.shuffled().take(6))
        }.distinctBy { it.id }

        if (combinedPool.isNotEmpty()) {
            return@coroutineScope combinedPool.random()
        }

        val feed = getHomeFeed(null).getOrNull()
        val candidates = (feed?.forYouSongs.orEmpty() + feed?.quickPicks.orEmpty())
            .distinctBy { it.id }
            .filter {
                !it.isVideo &&
                    !it.disliked &&
                    it.id != excludeId &&
                    it.id !in dislikedIds &&
                    normalizeArtistKey(it.artist) !in blockedArtists
            }
        candidates.randomOrNull()
    }

    suspend fun resolveStream(
        videoId: String,
        titleHint: String? = null,
        artistHint: String? = null,
        preferVideo: Boolean = false,
        fallbackToAudioIfNoVideo: Boolean = false,
        excludeUrls: Set<String> = emptySet(),
        allowHls: Boolean = true
    ): Result<StreamResolution> {
        val quality = dataStoreManager.audioQuality.first()
        val engine = dataStoreManager.streamEngine.first()
        val crossSourceFallback = dataStoreManager.crossSourceFallback.first()
        val cachedSong = if (titleHint.isNullOrBlank()) songDao.getSongById(videoId) else null
        return sourceProvider.resolveStream(
            videoId = videoId,
            quality = quality,
            titleHint = titleHint ?: cachedSong?.title,
            artistHint = artistHint ?: cachedSong?.artist,
            preferVideo = preferVideo || (cachedSong?.isVideo == true),
            fallbackToAudioIfNoVideo = fallbackToAudioIfNoVideo,
            excludeUrls = excludeUrls,
            allowHls = allowHls,
            preferredEngine = engine,
            allowCrossSourceFallback = crossSourceFallback
        )
    }

    /**
     * Resolves an efficient, lightweight progressive audio stream for fast offline downloads
     * (preferring compact ~128kbps stereo AAC/Opus instead of oversized streams when available).
     */
    suspend fun resolveStreamForDownload(
        song: Song,
        excludeUrls: Set<String> = emptySet(),
        allowHls: Boolean = false
    ): Result<StreamResolution> {
        val configuredQuality = dataStoreManager.audioQuality.first()
        val downloadQuality = if (configuredQuality == AudioQuality.LOW) AudioQuality.LOW else AudioQuality.MEDIUM
        val engine = dataStoreManager.streamEngine.first()
        val crossSourceFallback = dataStoreManager.crossSourceFallback.first()
        return sourceProvider.resolveStream(
            videoId = song.id,
            quality = downloadQuality,
            titleHint = song.title,
            artistHint = song.artist,
            preferVideo = false,
            fallbackToAudioIfNoVideo = true,
            excludeUrls = excludeUrls,
            allowHls = allowHls,
            preferredEngine = engine,
            allowCrossSourceFallback = crossSourceFallback
        )
    }

    suspend fun getSongById(id: String): Song? = songDao.getSongById(id)?.toDomain()

    suspend fun cacheSongMetadata(song: Song) {
        val existing = songDao.getSongById(song.id)
        val merged = if (existing != null) {
            song.copy(
                liked = existing.liked,
                downloaded = existing.downloaded,
                downloadProgress = existing.downloadProgress,
                localUri = existing.localUri ?: song.localUri,
                playCount = existing.playCount,
                lastPlayedAt = existing.lastPlayedAt,
                isVideo = song.isVideo || existing.isVideo
            ).toEntity(existingAddedAt = existing.addedAt)
        } else {
            song.toEntity()
        }
        songDao.upsertSong(merged)
    }

    fun toggleLikeOptimistic(song: Song): Boolean {
        val currentOptimistic = _optimisticLikes.value[song.id]
        val newLiked = !(currentOptimistic ?: song.liked)
        _optimisticLikes.update { it + (song.id to newLiked) }

        backgroundScope.launch {
            runCatching {
                val existing = songDao.getSongById(song.id)
                val updated = (existing?.toDomain() ?: song).copy(liked = newLiked)
                songDao.upsertSong(updated.toEntity(existingAddedAt = existing?.addedAt ?: System.currentTimeMillis()))
                if (cloudSyncRepository.isSignedIn) {
                    cloudSyncRepository.syncLikedSong(updated, newLiked)
                }
            }
            _optimisticLikes.update { it - song.id }
        }
        return newLiked
    }

    suspend fun toggleLike(song: Song): Boolean {
        return toggleLikeOptimistic(song)
    }

    suspend fun recordPlay(song: Song) {
        cacheSongMetadata(song)
        songDao.recordPlay(song.id, System.currentTimeMillis())
        if (cloudSyncRepository.isSignedIn) {
            cloudSyncRepository.recordPlayHistory(song)
        }
    }

    suspend fun setDownloadState(song: Song, downloaded: Boolean, progress: Float) {
        cacheSongMetadata(song)
        songDao.setDownloadState(song.id, downloaded, progress)
    }

    suspend fun setDownloadedFile(song: Song, localUri: String?) {
        cacheSongMetadata(song)
        songDao.setDownloadedWithUri(song.id, downloaded = true, progress = 1f, localUri = localUri)
    }

    suspend fun clearDownloadedFile(song: Song) {
        cacheSongMetadata(song)
        val clearedLocal = if (song.sourceType == com.example.echomusic.domain.model.SourceType.LOCAL) song.localUri else null
        songDao.setDownloadedWithUri(song.id, downloaded = false, progress = 0f, localUri = clearedLocal)
    }

    suspend fun resetIncompleteDownloadProgress() {
        songDao.resetIncompleteDownloadProgress()
    }

    suspend fun createPlaylist(name: String, initialSongs: List<Song> = emptyList()): Result<Playlist> {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return Result.failure(IllegalArgumentException("Playlist name cannot be empty"))
        val id = "pl_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val now = System.currentTimeMillis()
        val artwork = initialSongs.firstOrNull()?.artworkUrl
        val entity = PlaylistEntity(
            id = id,
            name = trimmed,
            artworkUrl = artwork,
            createdAt = now,
            updatedAt = now
        )
        playlistDao.upsertPlaylist(entity)
        if (cloudSyncRepository.isSignedIn) {
            cloudSyncRepository.createPlaylist(id, trimmed, artworkUrl = artwork)
        }

        initialSongs.forEachIndexed { index, song ->
            cacheSongMetadata(song)
            playlistDao.upsertCrossRef(
                PlaylistSongCrossRef(
                    playlistId = id,
                    songId = song.id,
                    position = index
                )
            )
            if (cloudSyncRepository.isSignedIn) {
                cloudSyncRepository.addTrackToPlaylist(id, song, index, index + 1)
            }
        }

        return Result.success(entity.toDomain(trackCount = initialSongs.size))
    }

    suspend fun renamePlaylist(playlistId: String, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        val existing = playlistDao.getPlaylistById(playlistId) ?: return
        val songs = playlistDao.observePlaylistSongs(playlistId).first()
        playlistDao.upsertPlaylist(
            existing.copy(name = trimmed, updatedAt = System.currentTimeMillis())
        )
        if (cloudSyncRepository.isSignedIn) {
            cloudSyncRepository.updatePlaylist(playlistId, trimmed, songs.size, existing.artworkUrl)
        }
    }

    suspend fun deletePlaylist(playlistId: String) {
        playlistDao.clearPlaylistSongs(playlistId)
        playlistDao.deletePlaylistById(playlistId)
        if (cloudSyncRepository.isSignedIn) {
            cloudSyncRepository.deletePlaylist(playlistId)
        }
    }

    suspend fun updatePlaylistArtwork(playlistId: String, artworkUrl: String?) {
        val trimmed = artworkUrl?.trim()?.ifBlank { null }
        playlistDao.updateArtwork(playlistId, trimmed)
        if (cloudSyncRepository.isSignedIn) {
            val pl = playlistDao.getPlaylistById(playlistId)
            val songs = playlistDao.observePlaylistSongs(playlistId).first()
            if (pl != null) {
                cloudSyncRepository.updatePlaylist(playlistId, pl.name, songs.size, trimmed)
            }
        }
    }

    suspend fun updatePlaylistSortOrder(playlistId: String, sortOrder: Int) {
        playlistDao.updateSortOrder(playlistId, sortOrder)
    }

    suspend fun movePlaylist(playlistId: String, moveUp: Boolean) {
        val playlists = playlistDao.observePlaylistsWithCount().first()
        val index = playlists.indexOfFirst { it.id == playlistId }
        if (index == -1) return
        val targetIndex = if (moveUp) index - 1 else index + 1
        if (targetIndex < 0 || targetIndex >= playlists.size) return
        val current = playlists[index]
        val other = playlists[targetIndex]
        playlistDao.updateSortOrder(current.id, targetIndex)
        playlistDao.updateSortOrder(other.id, index)
    }

    suspend fun reorderPlaylists(orderedIds: List<String>) {
        orderedIds.forEachIndexed { index, id ->
            playlistDao.updateSortOrder(id, index)
        }
    }

    suspend fun clearFypAndDiscovery() {
        diskCache.clearDiscoveryCache()
        artistAffinityDao.clearAll()
        searchHistoryDao.clearAll()
        songDao.clearDislikedSongs()
    }

    suspend fun addSongToPlaylist(playlistId: String, song: Song) {
        cacheSongMetadata(song)
        val nextPos = playlistDao.getNextPosition(playlistId)
        playlistDao.upsertCrossRef(
            PlaylistSongCrossRef(
                playlistId = playlistId,
                songId = song.id,
                position = nextPos
            )
        )
        playlistDao.getPlaylistById(playlistId)?.let { pl ->
            playlistDao.upsertPlaylist(
                pl.copy(
                    artworkUrl = pl.artworkUrl ?: song.artworkUrl,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
        if (cloudSyncRepository.isSignedIn) {
            cloudSyncRepository.addTrackToPlaylist(playlistId, song, nextPos, nextPos + 1)
        }
    }

    suspend fun removeSongFromPlaylist(playlistId: String, songId: String) {
        playlistDao.removeSongFromPlaylist(playlistId, songId)
        val remaining = playlistDao.observePlaylistSongs(playlistId).first()
        if (cloudSyncRepository.isSignedIn) {
            cloudSyncRepository.removeTrackFromPlaylist(playlistId, songId, remaining.size)
        }
    }

    suspend fun applyCloudLikedSongs(songs: List<Song>) {
        songs.forEach { cloudSong ->
            val existing = songDao.getSongById(cloudSong.id)
            val entity = if (existing != null) {
                existing.copy(liked = true)
            } else {
                cloudSong.copy(liked = true).toEntity()
            }
            songDao.upsertSong(entity)
        }
    }

    suspend fun applyCloudPlaylists(playlists: List<Playlist>) {
        playlists.forEach { pl ->
            val existing = playlistDao.getPlaylistById(pl.id)
            if (existing == null || pl.updatedAt >= existing.updatedAt) {
                playlistDao.upsertPlaylist(
                    PlaylistEntity(
                        id = pl.id,
                        name = pl.name,
                        description = pl.description,
                        artworkUrl = pl.artworkUrl ?: existing?.artworkUrl,
                        createdAt = if (pl.createdAt > 0L) pl.createdAt else existing?.createdAt ?: System.currentTimeMillis(),
                        updatedAt = if (pl.updatedAt > 0L) pl.updatedAt else System.currentTimeMillis()
                    )
                )
            }
        }
    }

    suspend fun applyCloudHistory(songs: List<Song>) {
        songs.forEach { cloudSong ->
            val existing = songDao.getSongById(cloudSong.id)
            if (existing == null) {
                songDao.upsertSong(cloudSong.toEntity())
            } else if ((cloudSong.lastPlayedAt ?: 0L) > (existing.lastPlayedAt ?: 0L)) {
                songDao.upsertSong(
                    existing.copy(
                        lastPlayedAt = cloudSong.lastPlayedAt,
                        playCount = maxOf(existing.playCount, cloudSong.playCount)
                    )
                )
            }
        }
    }

    private suspend fun mergeLocalFlags(song: Song): Song {
        val existing = songDao.getSongById(song.id) ?: return song
        return song.copy(
            liked = existing.liked,
            downloaded = existing.downloaded,
            downloadProgress = existing.downloadProgress,
            playCount = existing.playCount,
            lastPlayedAt = existing.lastPlayedAt,
            disliked = existing.disliked
        )
    }
}
