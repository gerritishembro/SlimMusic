package com.example.echomusic.service

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import com.example.echomusic.data.remote.StreamRequestHeaders
import com.example.echomusic.data.repository.MusicRepository
import com.example.echomusic.domain.model.Song
import com.example.echomusic.domain.model.SourceType
import com.example.echomusic.domain.model.StreamResolution
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

enum class TrackDownloadStatus {
    QUEUED,
    DOWNLOADING,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELLED
}

data class TrackDownloadInfo(
    val song: Song,
    val status: TrackDownloadStatus,
    val progress: Float = 0f,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val activeLines: Int = 0,
    val errorMessage: String? = null
)

data class BatchDownloadSummary(
    val totalCount: Int,
    val completedCount: Int,
    val activeCount: Int,
    val queuedCount: Int,
    val pausedCount: Int,
    val failedCount: Int,
    val overallProgress: Float
) {
    val isFinished: Boolean get() = totalCount > 0 && activeCount == 0 && queuedCount == 0 && pausedCount == 0
    val hasWorkRemaining: Boolean get() = activeCount > 0 || queuedCount > 0 || pausedCount > 0
}

@Serializable
private data class DownloadSegmentMeta(
    val index: Int,
    val start: Long,
    val cursor: Long,
    val end: Long
)

@Serializable
private data class DownloadResumeMeta(
    val songId: String,
    val totalBytes: Long,
    val extension: String,
    val streamUrl: String,
    val segments: List<DownloadSegmentMeta>
)

/**
 * Prism-style high-speed offline downloader:
 * - Processes up to 3 tracks concurrently in a prioritized worker pool (newly tapped / active track jumps to front)
 * - Splits each progressive track into 8 concurrent HTTP Range lines ("8 lijnen tegelijk")
 * - Reuses contiguous pre-cached prefix bytes already stored in Media3 SimpleCache
 * - Streams 32KB buffers directly via FileChannel to disk without full in-memory buffering
 * - Supports pause, resume, cancel, prioritization, and automatic URL fallback retries
 */
@OptIn(UnstableApi::class)
@Singleton
class FastDownloadManager @Inject constructor(
    @ApplicationContext private val context: Context,
    baseOkHttpClient: OkHttpClient,
    private val musicRepository: MusicRepository,
    private val dataSourceFactory: EchoDataSourceFactory
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }

    private val downloadOkHttp: OkHttpClient = baseOkHttpClient.newBuilder()
        .dispatcher(
            Dispatcher().apply {
                maxRequests = 48
                maxRequestsPerHost = 24
            }
        )
        .connectionPool(ConnectionPool(32, 2, TimeUnit.MINUTES))
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(24, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .followRedirects(true)
        .addInterceptor(StreamRequestHeaders.createPlaybackInterceptor())
        .build()

    private val downloadsDir: File by lazy {
        File(context.filesDir, "offline_tracks").apply { mkdirs() }
    }

    private val queueMutex = Mutex()
    private val pendingQueue = ArrayDeque<Song>()
    private val queuedSongsById = ConcurrentHashMap<String, Song>()
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val pauseFlags = ConcurrentHashMap<String, AtomicBoolean>()
    private val cancelFlags = ConcurrentHashMap<String, AtomicBoolean>()
    private val lastDbProgressMs = ConcurrentHashMap<String, Long>()
    private val lastDbProgressVal = ConcurrentHashMap<String, Float>()
    private val batchTrackIds = linkedSetOf<String>()

    private val _trackStates = MutableStateFlow<Map<String, TrackDownloadInfo>>(emptyMap())
    val trackStates: StateFlow<Map<String, TrackDownloadInfo>> = _trackStates.asStateFlow()

    private val _batchSummary = MutableStateFlow<BatchDownloadSummary?>(null)
    val batchSummary: StateFlow<BatchDownloadSummary?> = _batchSummary.asStateFlow()

    init {
        scope.launch {
            runCatching { musicRepository.resetIncompleteDownloadProgress() }
        }
    }

    fun enqueueTrack(song: Song, prioritize: Boolean = true) {
        if (song.sourceType == SourceType.LOCAL) return
        if (song.downloaded && hasValidLocalFile(song)) return
        scope.launch {
            enqueueInternal(listOf(song), prioritize = prioritize, trackAsBatch = false)
        }
    }

    fun enqueuePlaylist(songs: List<Song>) {
        val pending = songs.filter {
            it.sourceType == SourceType.STREAM && (!it.downloaded || !hasValidLocalFile(it))
        }
        if (pending.isEmpty()) return
        scope.launch {
            enqueueInternal(pending, prioritize = false, trackAsBatch = true)
        }
    }

    fun prioritizeTrack(song: Song) {
        if (song.sourceType == SourceType.LOCAL) return
        if (song.downloaded && hasValidLocalFile(song)) return
        scope.launch {
            var shouldKick = false
            queueMutex.withLock {
                if (activeJobs.containsKey(song.id)) return@withLock
                pendingQueue.removeAll { it.id == song.id }
                pendingQueue.addFirst(song)
                queuedSongsById[song.id] = song
                pauseFlags[song.id]?.set(false)
                cancelFlags[song.id]?.set(false)
                updateTrackStateLocked(
                    song.id,
                    TrackDownloadInfo(
                        song = song,
                        status = TrackDownloadStatus.QUEUED,
                        progress = _trackStates.value[song.id]?.progress ?: 0.02f
                    )
                )
                shouldKick = true
            }
            if (shouldKick) dispatchWorkers()
        }
    }

    fun pauseTrack(songId: String) {
        scope.launch {
            queueMutex.withLock {
                pauseFlags.getOrPut(songId) { AtomicBoolean(false) }.set(true)
                val queued = pendingQueue.firstOrNull { it.id == songId } ?: queuedSongsById[songId]
                pendingQueue.removeAll { it.id == songId }
                activeJobs[songId]?.cancel()
                val existing = _trackStates.value[songId]
                val song = existing?.song ?: queued
                if (song != null) {
                    updateTrackStateLocked(
                        songId,
                        TrackDownloadInfo(
                            song = song,
                            status = TrackDownloadStatus.PAUSED,
                            progress = existing?.progress ?: 0.04f,
                            downloadedBytes = existing?.downloadedBytes ?: 0L,
                            totalBytes = existing?.totalBytes ?: 0L,
                            activeLines = 0
                        )
                    )
                    musicRepository.setDownloadState(song, downloaded = false, progress = (existing?.progress ?: 0f))
                }
            }
            dispatchWorkers()
        }
    }

    fun resumeTrack(song: Song) {
        enqueueTrack(song, prioritize = true)
    }

    fun cancelTrack(songId: String) {
        scope.launch {
            var songToReset: Song? = null
            queueMutex.withLock {
                cancelFlags.getOrPut(songId) { AtomicBoolean(false) }.set(true)
                pauseFlags[songId]?.set(false)
                pendingQueue.removeAll { it.id == songId }
                val existing = _trackStates.value[songId]
                songToReset = existing?.song ?: queuedSongsById.remove(songId)
                activeJobs[songId]?.cancel()
                batchTrackIds.remove(songId)
                _trackStates.value = _trackStates.value - songId
                recomputeBatchSummaryLocked()
            }
            deleteLocalArtifacts(songId)
            DownloadService.sendRemoveDownload(
                context,
                MusicDownloadService::class.java,
                songId,
                false
            )
            songToReset?.let { musicRepository.clearDownloadedFile(it) }
            dispatchWorkers()
        }
    }

    fun pauseAll() {
        scope.launch {
            val pausedSongs = mutableListOf<Pair<Song, Float>>()
            queueMutex.withLock {
                val idsToPause = (_trackStates.value.values
                    .filter { it.status == TrackDownloadStatus.QUEUED || it.status == TrackDownloadStatus.DOWNLOADING }
                    .map { it.song.id } + pendingQueue.map { it.id }).distinct()

                pendingQueue.clear()
                idsToPause.forEach { id ->
                    pauseFlags.getOrPut(id) { AtomicBoolean(false) }.set(true)
                    activeJobs[id]?.cancel()
                    val prev = _trackStates.value[id]
                    val song = prev?.song ?: queuedSongsById[id]
                    if (song != null) {
                        val prog = prev?.progress ?: 0.02f
                        pausedSongs += song to prog
                        updateTrackStateLocked(
                            id,
                            TrackDownloadInfo(
                                song = song,
                                status = TrackDownloadStatus.PAUSED,
                                progress = prog,
                                downloadedBytes = prev?.downloadedBytes ?: 0L,
                                totalBytes = prev?.totalBytes ?: 0L,
                                activeLines = 0
                            )
                        )
                    }
                }
            }
            pausedSongs.forEach { (song, prog) ->
                musicRepository.setDownloadState(song, downloaded = false, progress = prog)
            }
        }
    }

    fun resumeAll() {
        scope.launch {
            val toResume = queueMutex.withLock {
                _trackStates.value.values
                    .filter { it.status == TrackDownloadStatus.PAUSED || it.status == TrackDownloadStatus.FAILED }
                    .map { it.song }
            }
            if (toResume.isNotEmpty()) {
                enqueueInternal(toResume, prioritize = false, trackAsBatch = false)
            }
        }
    }

    fun cancelAll() {
        scope.launch {
            val songsToReset = mutableListOf<Song>()
            queueMutex.withLock {
                val allIds = (_trackStates.value.keys + pendingQueue.map { it.id } + activeJobs.keys).distinct()
                pendingQueue.clear()
                allIds.forEach { id ->
                    cancelFlags.getOrPut(id) { AtomicBoolean(false) }.set(true)
                    pauseFlags[id]?.set(false)
                    activeJobs[id]?.cancel()
                    val song = _trackStates.value[id]?.song ?: queuedSongsById.remove(id)
                    if (song != null && _trackStates.value[id]?.status != TrackDownloadStatus.COMPLETED) {
                        songsToReset += song
                    }
                }
                batchTrackIds.clear()
                _trackStates.value = emptyMap()
                _batchSummary.value = null
            }
            songsToReset.forEach { song ->
                deleteLocalArtifacts(song.id)
                DownloadService.sendRemoveDownload(context, MusicDownloadService::class.java, song.id, false)
                musicRepository.clearDownloadedFile(song)
            }
        }
    }

    fun dismissBatchSummary() {
        scope.launch {
            queueMutex.withLock {
                if (_batchSummary.value?.hasWorkRemaining != true) {
                    batchTrackIds.clear()
                    _batchSummary.value = null
                }
            }
        }
    }

    fun removeDownload(song: Song) {
        scope.launch {
            queueMutex.withLock {
                cancelFlags.getOrPut(song.id) { AtomicBoolean(false) }.set(true)
                pendingQueue.removeAll { it.id == song.id }
                queuedSongsById.remove(song.id)
                activeJobs[song.id]?.cancel()
                batchTrackIds.remove(song.id)
                _trackStates.value = _trackStates.value - song.id
                recomputeBatchSummaryLocked()
            }
            deleteLocalArtifacts(song.id)
            DownloadService.sendRemoveDownload(
                context,
                MusicDownloadService::class.java,
                song.id,
                false
            )
            musicRepository.clearDownloadedFile(song)
        }
    }

    private fun hasValidLocalFile(song: Song): Boolean {
        val local = song.localUri ?: return true // legacy Media3 SimpleCache downloads without localUri
        if (!local.startsWith("file://")) return true
        val path = local.toUri().path ?: return false
        return File(path).let { it.exists() && it.length() > 16_384L }
    }

    private suspend fun enqueueInternal(
        songs: List<Song>,
        prioritize: Boolean,
        trackAsBatch: Boolean
    ) {
        val ordered = if (prioritize) songs.reversed() else songs
        val songsForDbInit = mutableListOf<Song>()
        queueMutex.withLock {
            if (_batchSummary.value?.hasWorkRemaining != true) {
                batchTrackIds.clear()
            }
            if (trackAsBatch) {
                batchTrackIds.clear()
                songs.forEach { batchTrackIds.add(it.id) }
            } else if (songs.size > 1) {
                songs.forEach { batchTrackIds.add(it.id) }
            } else {
                // Single track also joins batch if a batch is actively displayed
                if (_batchSummary.value?.hasWorkRemaining == true) {
                    songs.forEach { batchTrackIds.add(it.id) }
                }
            }

            ordered.forEach { song ->
                pauseFlags[song.id]?.set(false)
                cancelFlags[song.id]?.set(false)
                queuedSongsById[song.id] = song
                if (!activeJobs.containsKey(song.id)) {
                    pendingQueue.removeAll { it.id == song.id }
                    if (prioritize) {
                        pendingQueue.addFirst(song)
                    } else {
                        pendingQueue.addLast(song)
                    }
                    val prevProgress = _trackStates.value[song.id]?.progress?.coerceIn(0.02f, 0.99f) ?: 0.02f
                    updateTrackStateLocked(
                        song.id,
                        TrackDownloadInfo(
                            song = song,
                            status = TrackDownloadStatus.QUEUED,
                            progress = prevProgress
                        )
                    )
                    songsForDbInit += song
                }
            }
        }

        songsForDbInit.forEach { song ->
            musicRepository.setDownloadState(song, downloaded = false, progress = 0.03f)
        }
        dispatchWorkers()
    }

    private suspend fun dispatchWorkers() {
        val startedSongs = mutableListOf<Song>()
        queueMutex.withLock {
            while (activeJobs.size < MAX_CONCURRENT_TRACKS && pendingQueue.isNotEmpty()) {
                val next = pendingQueue.removeFirst()
                if (cancelFlags[next.id]?.get() == true || pauseFlags[next.id]?.get() == true) {
                    continue
                }
                if (activeJobs.containsKey(next.id)) continue
                val job = scope.launch {
                    runTrackDownloadWorker(next)
                }
                activeJobs[next.id] = job
                startedSongs += next
            }
        }
        if (startedSongs.isEmpty()) {
            queueMutex.withLock { recomputeBatchSummaryLocked() }
        }
    }

    private suspend fun runTrackDownloadWorker(song: Song) {
        val songId = song.id
        val isPaused = { pauseFlags[songId]?.get() == true }
        val isCancelled = { cancelFlags[songId]?.get() == true }

        try {
            updateTrackState(
                songId,
                TrackDownloadInfo(
                    song = song,
                    status = TrackDownloadStatus.DOWNLOADING,
                    progress = (_trackStates.value[songId]?.progress ?: 0.04f).coerceIn(0.04f, 0.99f),
                    activeLines = 1
                )
            )

            // 1. Resolve fastest/efficient audio stream (auto-picks compact bitrate for faster offline saving)
            val excludedUrls = dataSourceFactory.getFailedUrls(songId).toMutableSet()
            var resolution = musicRepository.resolveStreamForDownload(
                song = song,
                excludeUrls = excludedUrls,
                allowHls = true
            ).getOrNull()

            if (resolution == null) {
                throw IllegalStateException("No downloadable stream found")
            }

            if (isCancelled() || isPaused()) return

            // 2. HLS fallback to Media3 DownloadManager when only .m3u8 exists
            if (resolution.isHls) {
                dataSourceFactory.putCachedResolution(songId, resolution, song.isVideo)
                val req = DownloadRequest.Builder(songId, resolution.streamUrl.toUri())
                    .setMimeType(MimeTypes.APPLICATION_M3U8)
                    .build()
                DownloadService.sendAddDownload(context, MusicDownloadService::class.java, req, false)
                updateTrackState(
                    songId,
                    TrackDownloadInfo(
                        song = song,
                        status = TrackDownloadStatus.DOWNLOADING,
                        progress = 0.12f,
                        activeLines = 1
                    )
                )
                return
            }

            dataSourceFactory.putCachedResolution(songId, resolution, song.isVideo)

            // 3. Probe stream for Content-Length and HTTP Range capability, rotating fallback URLs if needed
            val candidateQueue = ArrayDeque<String>().apply {
                add(resolution.streamUrl)
                resolution.fallbackUrls.filter { it.isNotBlank() && it != resolution.streamUrl }.forEach { add(it) }
            }

            var activeUrl: String? = null
            var probe: ProbeResult? = null

            for (attemptRound in 0 until 2) {
                while (candidateQueue.isNotEmpty() && !isCancelled() && !isPaused()) {
                    val candidate = candidateQueue.removeFirst()
                    val result = probeStream(candidate)
                    if (result != null) {
                        activeUrl = candidate
                        probe = result
                        break
                    } else {
                        excludedUrls += candidate
                    }
                }
                if (probe != null || isCancelled() || isPaused()) break
                // Re-resolve fresh stream excluding failed URLs
                val fresh = musicRepository.resolveStreamForDownload(
                    song = song,
                    excludeUrls = excludedUrls,
                    allowHls = false
                ).getOrNull()
                if (fresh != null && !fresh.isHls) {
                    resolution = fresh
                    dataSourceFactory.putCachedResolution(songId, fresh, song.isVideo)
                    candidateQueue.add(fresh.streamUrl)
                    fresh.fallbackUrls.forEach { candidateQueue.add(it) }
                } else {
                    break
                }
            }

            if (isCancelled() || isPaused()) return
            val finalUrl = activeUrl ?: throw IllegalStateException("Stream URL unavailable")
            val streamProbe = probe ?: throw IllegalStateException("Unable to inspect stream size")

            val ext = inferExtension(resolution.mimeType, streamProbe.contentType, song.isVideo)
            val partFile = partFileFor(songId)
            val metaFile = metaFileFor(songId)
            val finalFile = finalFileFor(songId, ext)

            // 4. Resume existing partial segments OR salvage already-cached prefix from SimpleCache
            var totalBytes = streamProbe.totalBytes
            var segments = loadResumeSegments(metaFile, songId, totalBytes, partFile)

            if (segments == null) {
                if (partFile.exists()) partFile.delete()
                if (metaFile.exists()) metaFile.delete()
                partFile.parentFile?.mkdirs()

                var cachedPrefixBytes = 0L
                if (totalBytes > 0L) {
                    cachedPrefixBytes = dataSourceFactory.copyCachedPrefixToFile(
                        videoId = songId,
                        preferVideo = song.isVideo,
                        expectedStreamUrl = finalUrl,
                        totalBytes = totalBytes,
                        targetPartFile = partFile
                    ).coerceIn(0L, totalBytes)
                }

                if (totalBytes > 0L && cachedPrefixBytes >= totalBytes) {
                    finalizeDownloadFile(song, partFile, metaFile, finalFile)
                    return
                }

                segments = if (streamProbe.supportsRange && totalBytes >= MIN_PARALLEL_BYTES) {
                    val lineCount = LINE_COUNT
                    computeByteRanges(cachedPrefixBytes, totalBytes, lineCount).mapIndexed { idx, range ->
                        DownloadSegmentMeta(
                            index = idx,
                            start = range.first,
                            cursor = range.first,
                            end = range.last
                        )
                    }.toMutableList()
                } else {
                    val endByte = if (totalBytes > 0L) totalBytes - 1L else -1L
                    mutableListOf(
                        DownloadSegmentMeta(
                            index = 0,
                            start = 0L,
                            cursor = 0L,
                            end = endByte
                        )
                    )
                }
            } else if (totalBytes <= 0L) {
                totalBytes = segments.maxOfOrNull { it.end + 1L } ?: -1L
            }

            val lineCount = segments.size.coerceAtLeast(1)
            val initialDone = if (totalBytes > 0L) {
                val remaining = segments.sumOf { seg ->
                    if (seg.end >= seg.cursor) (seg.end - seg.cursor + 1L) else 0L
                }
                (totalBytes - remaining).coerceAtLeast(0L)
            } else {
                0L
            }

            if (totalBytes > 0L) {
                RandomAccessFile(partFile, "rw").use { raf ->
                    if (raf.length() != totalBytes) {
                        raf.setLength(totalBytes)
                    }
                }
            }

            val downloadedCounter = AtomicLong(initialDone)
            val progressMap = ConcurrentHashMap<Int, Long>().apply {
                segments.forEach { put(it.index, it.cursor) }
            }
            val activeUrlHolder = arrayOf(finalUrl)

            val saveMetaSnapshot = {
                if (totalBytes > 0L && partFile.exists()) {
                    val snapshot = DownloadResumeMeta(
                        songId = songId,
                        totalBytes = totalBytes,
                        extension = ext,
                        streamUrl = activeUrlHolder[0],
                        segments = segments.map { seg ->
                            val cur = progressMap[seg.index] ?: seg.cursor
                            seg.copy(cursor = cur)
                        }
                    )
                    runCatching {
                        metaFile.writeText(json.encodeToString(snapshot))
                    }
                }
            }

            val reportProgress = { forceDb: Boolean ->
                val done = downloadedCounter.get()
                val frac = if (totalBytes > 0L) {
                    (done.toFloat() / totalBytes.toFloat()).coerceIn(0.04f, 0.99f)
                } else {
                    0.35f
                }
                val info = TrackDownloadInfo(
                    song = song,
                    status = TrackDownloadStatus.DOWNLOADING,
                    progress = frac,
                    downloadedBytes = done,
                    totalBytes = totalBytes.coerceAtLeast(0L),
                    activeLines = lineCount
                )
                scope.launch {
                    updateActiveTrackState(songId, info)
                }
                throttledDbProgress(song, frac, force = forceDb)
            }

            updateTrackState(
                songId,
                TrackDownloadInfo(
                    song = song,
                    status = TrackDownloadStatus.DOWNLOADING,
                    progress = if (totalBytes > 0L) (downloadedCounter.get().toFloat() / totalBytes.toFloat()).coerceIn(0.04f, 0.99f) else 0.05f,
                    downloadedBytes = downloadedCounter.get(),
                    totalBytes = totalBytes.coerceAtLeast(0L),
                    activeLines = lineCount
                )
            )
            throttledDbProgress(song, _trackStates.value[songId]?.progress ?: 0.05f, force = true)

            // 5. Execute up to 8 concurrent HTTP Range lines writing directly via FileChannel
            RandomAccessFile(partFile, "rw").use { raf ->
                val channel = raf.channel
                coroutineScope {
                    val lineJobs = segments.filter { seg ->
                        seg.end < 0L || seg.cursor <= seg.end
                    }.map { seg ->
                        async(Dispatchers.IO) {
                            downloadSegmentWithRetries(
                                song = song,
                                segIndex = seg.index,
                                initialStart = seg.cursor,
                                endByte = seg.end,
                                supportsRange = streamProbe.supportsRange && totalBytes > 0L,
                                channel = channel,
                                activeUrlHolder = activeUrlHolder,
                                fallbackCandidates = candidateQueue,
                                excludedUrls = excludedUrls,
                                isPaused = isPaused,
                                isCancelled = isCancelled,
                                onCursorAdvance = { idx, nextPos, delta ->
                                    progressMap[idx] = nextPos
                                    val totalDone = downloadedCounter.addAndGet(delta)
                                    if (totalBytes > 0L && totalDone % (64 * 1024L) < 33 * 1024L) {
                                        reportProgress(false)
                                    }
                                },
                                onResetSegment = { prevDone ->
                                    downloadedCounter.addAndGet(-prevDone)
                                }
                            )
                        }
                    }
                    lineJobs.awaitAll()
                }
            }

            if (isCancelled()) {
                deleteLocalArtifacts(songId)
                return
            }

            if (isPaused()) {
                saveMetaSnapshot()
                return
            }

            // Verify completeness when totalBytes is known
            if (totalBytes > 0L) {
                val expectedEnd = segments.all { seg ->
                    val cur = progressMap[seg.index] ?: seg.cursor
                    cur > seg.end
                }
                if (!expectedEnd || partFile.length() < totalBytes) {
                    saveMetaSnapshot()
                    throw IllegalStateException("Download incomplete (${partFile.length()}/$totalBytes bytes)")
                }
            }

            finalizeDownloadFile(song, partFile, metaFile, finalFile)
        } catch (ce: CancellationException) {
            if (isPaused()) {
                Log.d(TAG, "Download paused for $songId")
            } else if (isCancelled()) {
                deleteLocalArtifacts(songId)
            }
            throw ce
        } catch (e: Exception) {
            if (isPaused() || isCancelled()) return
            Log.w(TAG, "Fast download failed for $songId (${song.title}): ${e.message}")
            val prevProgress = _trackStates.value[songId]?.progress ?: 0f
            updateTrackState(
                songId,
                TrackDownloadInfo(
                    song = song,
                    status = TrackDownloadStatus.FAILED,
                    progress = 0f,
                    downloadedBytes = 0L,
                    totalBytes = 0L,
                    activeLines = 0,
                    errorMessage = e.localizedMessage ?: "Download failed"
                )
            )
            if (prevProgress > 0f) {
                musicRepository.setDownloadState(song, downloaded = false, progress = 0f)
            }
        } finally {
            activeJobs.remove(songId)
            dispatchWorkers()
        }
    }

    private suspend fun finalizeDownloadFile(
        song: Song,
        partFile: File,
        metaFile: File,
        finalFile: File
    ) {
        if (finalFile.exists()) finalFile.delete()
        val moved = partFile.renameTo(finalFile)
        if (!moved) {
            partFile.copyTo(finalFile, overwrite = true)
            partFile.delete()
        }
        if (metaFile.exists()) metaFile.delete()

        val localUri = Uri.fromFile(finalFile).toString()
        musicRepository.setDownloadedFile(song, localUri)
        val completedBytes = finalFile.length()
        updateTrackState(
            song.id,
            TrackDownloadInfo(
                song = song.copy(downloaded = true, downloadProgress = 1f, localUri = localUri),
                status = TrackDownloadStatus.COMPLETED,
                progress = 1f,
                downloadedBytes = completedBytes,
                totalBytes = completedBytes,
                activeLines = 0
            )
        )
    }

    private suspend fun downloadSegmentWithRetries(
        song: Song,
        segIndex: Int,
        initialStart: Long,
        endByte: Long,
        supportsRange: Boolean,
        channel: java.nio.channels.FileChannel,
        activeUrlHolder: Array<String>,
        fallbackCandidates: ArrayDeque<String>,
        excludedUrls: MutableSet<String>,
        isPaused: () -> Boolean,
        isCancelled: () -> Boolean,
        onCursorAdvance: (Int, Long, Long) -> Unit,
        onResetSegment: (Long) -> Unit
    ) {
        var cursor = initialStart
        var lastError: Throwable? = null
        var attempts = 0
        val hasRange = supportsRange && endByte >= 0L

        while (attempts < MAX_SEGMENT_RETRIES * 2) {
            if (isPaused() || isCancelled()) return
            if (hasRange && cursor > endByte) return
            val url = activeUrlHolder[0]
            attempts++
            try {
                val reqBuilder = Request.Builder().url(url)
                if (hasRange) {
                    reqBuilder.header("Range", "bytes=$cursor-$endByte")
                } else if (cursor > 0L) {
                    // Single non-range stream retry must reset and start again from byte 0
                    val deltaWritten = cursor - initialStart
                    if (deltaWritten > 0L) {
                        onResetSegment(deltaWritten)
                    }
                    cursor = 0L
                    onCursorAdvance(segIndex, 0L, 0L)
                }
                downloadOkHttp.newCall(reqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw HttpSegmentException(resp.code, "HTTP ${resp.code}")
                    }
                    val body = resp.body ?: throw IllegalStateException("Empty stream body")
                    body.byteStream().use { input ->
                        val buffer = ByteArray(STREAM_BUFFER_BYTES)
                        while (coroutineContextActive() && !isPaused() && !isCancelled()) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            val maxAllowed = if (hasRange) {
                                minOf(read.toLong(), (endByte - cursor + 1L).coerceAtLeast(0L)).toInt()
                            } else {
                                read
                            }
                            if (maxAllowed <= 0) break
                            val byteBuf = ByteBuffer.wrap(buffer, 0, maxAllowed)
                            var writePos = cursor
                            while (byteBuf.hasRemaining()) {
                                val written = channel.write(byteBuf, writePos)
                                if (written <= 0) break
                                writePos += written
                            }
                            cursor += maxAllowed
                            onCursorAdvance(segIndex, cursor, maxAllowed.toLong())
                            if (hasRange && cursor > endByte) {
                                break
                            }
                        }
                    }
                }
                if (hasRange) {
                    if (cursor > endByte) return
                    // Connection closed cleanly before the range ended: retry the rest from the new cursor
                    lastError = IllegalStateException("Stream ended early at $cursor of $endByte")
                } else if (endByte >= 0L) {
                    if (cursor > endByte) return
                    lastError = IllegalStateException("Stream ended early at $cursor of $endByte")
                } else {
                    return
                }
                if (isPaused() || isCancelled()) return
                delay(200L)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                lastError = t
                if (isPaused() || isCancelled()) return
                rotateDownloadUrl(
                    song = song,
                    failedUrl = url,
                    activeUrlHolder = activeUrlHolder,
                    fallbackCandidates = fallbackCandidates,
                    excludedUrls = excludedUrls
                )
                delay(350L * attempts.coerceAtMost(3))
            }
        }
        throw lastError ?: IllegalStateException("Segment $segIndex failed")
    }

    private suspend fun rotateDownloadUrl(
        song: Song,
        failedUrl: String,
        activeUrlHolder: Array<String>,
        fallbackCandidates: ArrayDeque<String>,
        excludedUrls: MutableSet<String>
    ) {
        val needsFreshResolve = synchronized(activeUrlHolder) {
            if (activeUrlHolder[0] != failedUrl) {
                false
            } else {
                synchronized(excludedUrls) { excludedUrls += failedUrl }
                val next = synchronized(fallbackCandidates) {
                    if (fallbackCandidates.isNotEmpty()) fallbackCandidates.removeFirst() else null
                }
                if (next != null) {
                    activeUrlHolder[0] = next
                    false
                } else {
                    true
                }
            }
        }
        if (!needsFreshResolve) return
        val fresh = musicRepository.resolveStreamForDownload(
            song = song,
            excludeUrls = synchronized(excludedUrls) { excludedUrls.toSet() },
            allowHls = false
        ).getOrNull() ?: return
        if (fresh.isHls || fresh.streamUrl.isBlank()) return
        dataSourceFactory.putCachedResolution(song.id, fresh, song.isVideo)
        synchronized(activeUrlHolder) {
            if (activeUrlHolder[0] == failedUrl) {
                activeUrlHolder[0] = fresh.streamUrl
            }
        }
        synchronized(fallbackCandidates) {
            fresh.fallbackUrls.forEach { candidate ->
                val excluded = synchronized(excludedUrls) { candidate in excludedUrls }
                if (candidate.isNotBlank() && !excluded && candidate != activeUrlHolder[0]) {
                    fallbackCandidates.add(candidate)
                }
            }
        }
    }

    private fun coroutineContextActive(): Boolean = !Thread.currentThread().isInterrupted

    private fun probeStream(url: String): ProbeResult? {
        // Use a tiny Range GET 0-0 first so YouTube & CDNs reveal total bytes + 206 support in 1 round-trip
        runCatching {
            val req = Request.Builder()
                .url(url)
                .header("Range", "bytes=0-0")
                .build()
            downloadOkHttp.newCall(req).execute().use { resp ->
                if (resp.code in listOf(401, 403, 404, 410)) {
                    return null
                }
                val contentType = resp.header("Content-Type")
                val acceptRanges = resp.header("Accept-Ranges")?.contains("bytes", ignoreCase = true) == true
                val contentRange = resp.header("Content-Range")
                if (resp.code == 206 && contentRange != null) {
                    val total = parseContentRangeTotal(contentRange)
                    return ProbeResult(
                        totalBytes = total,
                        supportsRange = true,
                        contentType = contentType
                    )
                }
                if (resp.isSuccessful) {
                    val len = resp.header("Content-Length")?.toLongOrNull() ?: -1L
                    return ProbeResult(
                        totalBytes = len,
                        supportsRange = acceptRanges && len > 0L,
                        contentType = contentType
                    )
                }
            }
        }
        return null
    }

    private fun parseContentRangeTotal(header: String): Long {
        val slash = header.substringAfterLast('/', "").trim()
        return slash.toLongOrNull() ?: -1L
    }

    private fun inferExtension(resolvedMime: String?, probedType: String?, isVideo: Boolean): String {
        val mime = (resolvedMime ?: probedType).orEmpty().lowercase()
        return when {
            isVideo || mime.contains("video/mp4") -> "mp4"
            mime.contains("webm") -> "webm"
            mime.contains("ogg") -> "ogg"
            mime.contains("mpeg") || mime.contains("mp3") -> "mp3"
            else -> "m4a"
        }
    }

    private fun loadResumeSegments(
        metaFile: File,
        songId: String,
        totalBytes: Long,
        partFile: File
    ): MutableList<DownloadSegmentMeta>? {
        if (!metaFile.exists() || !partFile.exists()) return null
        val parsed = runCatching { json.decodeFromString<DownloadResumeMeta>(metaFile.readText()) }.getOrNull()
            ?: return null
        if (parsed.songId != songId) return null
        if (totalBytes > 0L && parsed.totalBytes > 0L && parsed.totalBytes != totalBytes) return null
        if (parsed.segments.isEmpty()) return null
        return parsed.segments.toMutableList()
    }

    private fun safeId(songId: String): String =
        songId.replace(Regex("[^A-Za-z0-9._-]"), "_")

    private fun partFileFor(songId: String): File =
        File(downloadsDir, "${safeId(songId)}.part")

    private fun metaFileFor(songId: String): File =
        File(downloadsDir, "${safeId(songId)}.meta")

    private fun finalFileFor(songId: String, ext: String): File =
        File(downloadsDir, "${safeId(songId)}.$ext")

    private fun deleteLocalArtifacts(songId: String) {
        val prefix = "${safeId(songId)}."
        downloadsDir.listFiles { f -> f.name.startsWith(prefix) }?.forEach { file ->
            runCatching { file.delete() }
        }
    }

    private suspend fun updateTrackState(songId: String, info: TrackDownloadInfo) {
        queueMutex.withLock {
            updateTrackStateLocked(songId, info)
        }
    }

    private suspend fun updateActiveTrackState(songId: String, info: TrackDownloadInfo) {
        queueMutex.withLock {
            val current = _trackStates.value[songId]?.status
            if (current == TrackDownloadStatus.DOWNLOADING || current == TrackDownloadStatus.QUEUED) {
                updateTrackStateLocked(songId, info)
            }
        }
    }

    private fun updateTrackStateLocked(songId: String, info: TrackDownloadInfo) {
        _trackStates.value = _trackStates.value + (songId to info)
        recomputeBatchSummaryLocked()
    }

    private fun recomputeBatchSummaryLocked() {
        val states = _trackStates.value
        val trackedIds = if (batchTrackIds.isNotEmpty()) {
            batchTrackIds.filter { it in states }
        } else {
            states.values
                .filter {
                    it.status == TrackDownloadStatus.QUEUED ||
                        it.status == TrackDownloadStatus.DOWNLOADING ||
                        it.status == TrackDownloadStatus.PAUSED
                }
                .map { it.song.id }
        }
        if (trackedIds.isEmpty()) {
            _batchSummary.value = null
            return
        }
        val items = trackedIds.mapNotNull { states[it] }
        val completed = items.count { it.status == TrackDownloadStatus.COMPLETED }
        val active = items.count { it.status == TrackDownloadStatus.DOWNLOADING }
        val queued = items.count { it.status == TrackDownloadStatus.QUEUED }
        val paused = items.count { it.status == TrackDownloadStatus.PAUSED }
        val failed = items.count { it.status == TrackDownloadStatus.FAILED }
        if (active == 0 && queued == 0 && paused == 0) {
            batchTrackIds.clear()
            _batchSummary.value = null
            return
        }
        val progressSum = items.sumOf { info ->
            when (info.status) {
                TrackDownloadStatus.COMPLETED -> 1.0
                TrackDownloadStatus.CANCELLED, TrackDownloadStatus.FAILED -> 0.0
                else -> info.progress.toDouble().coerceIn(0.0, 0.99)
            }
        }
        _batchSummary.value = BatchDownloadSummary(
            totalCount = items.size,
            completedCount = completed,
            activeCount = active,
            queuedCount = queued,
            pausedCount = paused,
            failedCount = failed,
            overallProgress = (progressSum / items.size.coerceAtLeast(1)).toFloat().coerceIn(0f, 1f)
        )
    }

    private fun throttledDbProgress(song: Song, progress: Float, force: Boolean) {
        val now = SystemClock.elapsedRealtime()
        val prevMs = lastDbProgressMs[song.id] ?: 0L
        val prevVal = lastDbProgressVal[song.id] ?: 0f
        if (force || now - prevMs >= DB_THROTTLE_MS || (progress - prevVal) >= 0.05f) {
            lastDbProgressMs[song.id] = now
            lastDbProgressVal[song.id] = progress
            scope.launch {
                musicRepository.setDownloadState(song, downloaded = false, progress = progress)
            }
        }
    }

    private data class ProbeResult(
        val totalBytes: Long,
        val supportsRange: Boolean,
        val contentType: String?
    )

    private class HttpSegmentException(val code: Int, message: String) : IllegalStateException(message)

    companion object {
        private const val TAG = "FastDownloadManager"
        const val MAX_CONCURRENT_TRACKS = 3
        const val LINE_COUNT = 8
        private const val MIN_PARALLEL_BYTES = 256L * 1024L
        private const val STREAM_BUFFER_BYTES = 32 * 1024
        private const val MAX_SEGMENT_RETRIES = 3
        private const val DB_THROTTLE_MS = 350L

        /**
         * Splits `[startOffset, totalBytes - 1]` evenly into [lineCount] contiguous inclusive byte ranges
         * for parallel HTTP Range downloads.
         */
        fun computeByteRanges(
            startOffset: Long,
            totalBytes: Long,
            lineCount: Int = LINE_COUNT
        ): List<LongRange> {
            val safeStart = startOffset.coerceAtLeast(0L)
            if (totalBytes <= 0L || safeStart >= totalBytes) return emptyList()
            val remaining = totalBytes - safeStart
            val segments = lineCount.coerceIn(1, remaining.coerceAtMost(64L).toInt())
            val chunkSize = remaining / segments
            val remainder = remaining % segments
            val result = ArrayList<LongRange>(segments)
            var cursor = safeStart
            for (i in 0 until segments) {
                val extra = if (i < remainder) 1L else 0L
                val segLen = chunkSize + extra
                if (segLen <= 0L) continue
                val segEnd = (cursor + segLen - 1L).coerceAtMost(totalBytes - 1L)
                result.add(cursor..segEnd)
                cursor = segEnd + 1L
            }
            return result
        }
    }
}
