package com.example.echomusic.data.repository

import com.example.echomusic.di.FirebaseClients
import com.example.echomusic.domain.model.Playlist
import com.example.echomusic.domain.model.Song
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CloudSyncRepository @Inject constructor(
    private val firebaseClients: FirebaseClients
) {
    private val db: FirebaseFirestore?
        get() = firebaseClients.firestore

    private val auth: FirebaseAuth?
        get() = firebaseClients.auth

    val isSignedIn: Boolean
        get() = auth?.currentUser != null

    fun observeAuthSignedIn(): Flow<Boolean> = callbackFlow {
        val firebaseAuth = auth
        if (firebaseAuth == null) {
            trySend(false)
            awaitClose {}
            return@callbackFlow
        }
        val listener = FirebaseAuth.AuthStateListener { stateAuth ->
            trySend(stateAuth.currentUser != null)
        }
        trySend(firebaseAuth.currentUser != null)
        firebaseAuth.addAuthStateListener(listener)
        awaitClose { firebaseAuth.removeAuthStateListener(listener) }
    }

    private fun requireUserId(): String {
        val uid = auth?.currentUser?.uid
        check(!uid.isNullOrBlank()) { "User must be signed in with Google before accessing Firestore." }
        return uid
    }

    fun sanitizeFirestoreId(rawId: String): String {
        val cleaned = rawId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(128)
        return cleaned.ifBlank { "item_${rawId.hashCode().toUInt()}" }
    }

    fun observeLikedSongs(userId: String): Flow<List<Song>> = flow {
        val firestore = db
        val firebaseAuth = auth
        if (firestore == null || firebaseAuth == null || userId.isBlank() || firebaseAuth.currentUser?.uid != userId) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/likedSongs"
        emitAll(
            firestore.collection("users").document(userId).collection("likedSongs")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CloudSongDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).map { it.toDomain(liked = true) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth?.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observePlaylists(userId: String): Flow<List<Playlist>> = flow {
        val firestore = db
        val firebaseAuth = auth
        if (firestore == null || firebaseAuth == null || userId.isBlank() || firebaseAuth.currentUser?.uid != userId) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/playlists"
        emitAll(
            firestore.collection("users").document(userId).collection("playlists")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CloudPlaylistDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).map { it.toDomain() }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && firebaseAuth.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observePlaylistTracks(userId: String, playlistId: String): Flow<List<Song>> = flow {
        val firestore = db
        val firebaseAuth = auth
        val safePlaylistId = sanitizeFirestoreId(playlistId)
        if (firestore == null || firebaseAuth == null || userId.isBlank() || firebaseAuth.currentUser?.uid != userId) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/playlists/$safePlaylistId/tracks"
        emitAll(
            firestore.collection("users").document(userId)
                .collection("playlists").document(safePlaylistId)
                .collection("tracks")
                .orderBy("position", Query.Direction.ASCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CloudPlaylistTrackDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).map { it.toDomain() }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && firebaseAuth.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeHistory(userId: String): Flow<List<Song>> = flow {
        val firestore = db
        val firebaseAuth = auth
        if (firestore == null || firebaseAuth == null || userId.isBlank() || firebaseAuth.currentUser?.uid != userId) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/history"
        emitAll(
            firestore.collection("users").document(userId).collection("history")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .limit(25)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CloudHistoryDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).map { it.toDomain() }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && firebaseAuth.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun syncLikedSong(song: Song, liked: Boolean): Result<Unit> {
        val safeId = sanitizeFirestoreId(song.id)
        var docPath = "users/${auth?.currentUser?.uid ?: "unauthenticated"}/likedSongs/$safeId"
        return try {
            val firestore = db ?: return Result.failure(IllegalStateException("Cloud sync is not configured in this build."))
            val uid = requireUserId()
            val docRef = firestore.collection("users").document(uid).collection("likedSongs").document(safeId)
            docPath = docRef.path
            if (!liked) {
                docRef.delete().await()
                return Result.success(Unit)
            }
            val exists = docRef.get().await().exists()
            if (exists) {
                docRef.update(buildMutableTrackMap(song)).await()
            } else {
                val payload = buildMutableTrackMap(song).toMutableMap().apply {
                    put("createdAt", FieldValue.serverTimestamp())
                }
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (liked) OperationType.WRITE else OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun createPlaylist(
        playlistId: String,
        name: String,
        description: String? = null,
        artworkUrl: String? = null
    ): Result<Unit> {
        val safeId = sanitizeFirestoreId(playlistId)
        val trimmedName = name.trim().take(120)
        require(trimmedName.isNotEmpty()) { "Playlist name must not be blank" }
        var docPath = "users/${auth?.currentUser?.uid ?: "unauthenticated"}/playlists/$safeId"
        return try {
            val firestore = db ?: return Result.failure(IllegalStateException("Cloud sync is not configured in this build."))
            val uid = requireUserId()
            val docRef = firestore.collection("users").document(uid).collection("playlists").document(safeId)
            docPath = docRef.path
            val payload = mapOf(
                "name" to trimmedName,
                "description" to description?.trim()?.take(500)?.takeIf { it.isNotEmpty() },
                "artworkUrl" to artworkUrl?.take(1000)?.takeIf { it.isNotEmpty() },
                "trackCount" to 0L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updatePlaylist(
        playlistId: String,
        name: String,
        trackCount: Int,
        artworkUrl: String? = null
    ): Result<Unit> {
        val safeId = sanitizeFirestoreId(playlistId)
        val trimmedName = name.trim().take(120)
        require(trimmedName.isNotEmpty()) { "Playlist name must not be blank" }
        var docPath = "users/${auth?.currentUser?.uid ?: "unauthenticated"}/playlists/$safeId"
        return try {
            val firestore = db ?: return Result.failure(IllegalStateException("Cloud sync is not configured in this build."))
            val uid = requireUserId()
            val docRef = firestore.collection("users").document(uid).collection("playlists").document(safeId)
            docPath = docRef.path
            val updates = mapOf(
                "name" to trimmedName,
                "trackCount" to trackCount.coerceIn(0, 5000).toLong(),
                "artworkUrl" to artworkUrl?.take(1000)?.takeIf { it.isNotEmpty() },
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deletePlaylist(playlistId: String): Result<Unit> {
        val safeId = sanitizeFirestoreId(playlistId)
        var docPath = "users/${auth?.currentUser?.uid ?: "unauthenticated"}/playlists/$safeId"
        return try {
            val firestore = db ?: return Result.failure(IllegalStateException("Cloud sync is not configured in this build."))
            val uid = requireUserId()
            val docRef = firestore.collection("users").document(uid).collection("playlists").document(safeId)
            docPath = docRef.path
            val tracks = docRef.collection("tracks").get().await()
            tracks.documents.forEach { it.reference.delete().await() }
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun addTrackToPlaylist(
        playlistId: String,
        song: Song,
        position: Int,
        newTrackCount: Int
    ): Result<Unit> {
        val safePlaylistId = sanitizeFirestoreId(playlistId)
        val safeSongId = sanitizeFirestoreId(song.id)
        var docPath = "users/${auth?.currentUser?.uid ?: "unauthenticated"}/playlists/$safePlaylistId/tracks/$safeSongId"
        return try {
            val firestore = db ?: return Result.failure(IllegalStateException("Cloud sync is not configured in this build."))
            val uid = requireUserId()
            val playlistRef = firestore.collection("users").document(uid).collection("playlists").document(safePlaylistId)
            val trackRef = playlistRef.collection("tracks").document(safeSongId)
            docPath = trackRef.path
            val exists = trackRef.get().await().exists()
            val trackMap = buildMutableTrackMap(song).toMutableMap().apply {
                put("position", position.coerceIn(0, 5000).toLong())
            }
            if (exists) {
                trackRef.update(trackMap).await()
            } else {
                trackMap["createdAt"] = FieldValue.serverTimestamp()
                trackRef.set(trackMap).await()
            }
            val playlistUpdates = mutableMapOf<String, Any>(
                "trackCount" to newTrackCount.coerceIn(0, 5000).toLong(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            song.artworkUrl?.take(1000)?.takeIf { it.isNotEmpty() }?.let {
                playlistUpdates["artworkUrl"] = it
            }
            playlistRef.update(playlistUpdates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun removeTrackFromPlaylist(
        playlistId: String,
        songId: String,
        newTrackCount: Int
    ): Result<Unit> {
        val safePlaylistId = sanitizeFirestoreId(playlistId)
        val safeSongId = sanitizeFirestoreId(songId)
        var docPath = "users/${auth?.currentUser?.uid ?: "unauthenticated"}/playlists/$safePlaylistId/tracks/$safeSongId"
        return try {
            val firestore = db ?: return Result.failure(IllegalStateException("Cloud sync is not configured in this build."))
            val uid = requireUserId()
            val playlistRef = firestore.collection("users").document(uid).collection("playlists").document(safePlaylistId)
            val trackRef = playlistRef.collection("tracks").document(safeSongId)
            docPath = trackRef.path
            trackRef.delete().await()
            playlistRef.update(
                mapOf(
                    "trackCount" to newTrackCount.coerceIn(0, 5000).toLong(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun recordPlayHistory(song: Song): Result<Unit> {
        val safeId = sanitizeFirestoreId(song.id)
        var docPath = "users/${auth?.currentUser?.uid ?: "unauthenticated"}/history/$safeId"
        return try {
            val firestore = db ?: return Result.failure(IllegalStateException("Cloud sync is not configured in this build."))
            val uid = requireUserId()
            val docRef = firestore.collection("users").document(uid).collection("history").document(safeId)
            docPath = docRef.path
            val snapshot = docRef.get().await()
            if (snapshot.exists()) {
                val updates = buildMutableTrackMap(song).toMutableMap().apply {
                    put("playCount", FieldValue.increment(1L))
                }
                docRef.update(updates).await()
            } else {
                val payload = buildMutableTrackMap(song).toMutableMap().apply {
                    put("playCount", 1L)
                    put("createdAt", FieldValue.serverTimestamp())
                }
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    private fun buildMutableTrackMap(song: Song): Map<String, Any> {
        val title = song.title.trim().take(200).ifBlank { "Untitled Track" }
        val artist = song.artist.trim().take(200).ifBlank { "Unknown Artist" }
        val album = song.album.trim().take(200).takeIf { it.isNotEmpty() }
        val artwork = song.artworkUrl?.trim()?.take(1000)?.takeIf { it.isNotEmpty() }
        return mapOf(
            "title" to title,
            "artist" to artist,
            "album" to album,
            "durationMs" to song.durationMs.coerceIn(0L, 86_400_000L),
            "artworkUrl" to artwork,
            "sourceType" to song.sourceType.name,
            "updatedAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null }.mapValues { it.value!! }
    }
}
