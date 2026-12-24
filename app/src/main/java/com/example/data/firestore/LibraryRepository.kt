package com.example.data.firestore

import com.example.data.model.PlaylistDoc
import com.example.data.model.SavedTrackDoc
import com.example.data.model.SubscriptionDoc
import com.example.data.model.Track
import com.example.data.model.sanitizeFirestoreId
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

data class PagedResult<T>(
  val items: List<T>,
  val hasMore: Boolean,
  val lastSnapshot: DocumentSnapshot? = null,
)

class LibraryRepository(
  private val db: FirebaseFirestore,
  private val auth: FirebaseAuth = Firebase.auth,
) {
  companion object {
    const val DEFAULT_PAGE_SIZE = 25
    const val MAX_PAGE_SIZE = 100
    const val MAX_PLAYLIST_TRACKS = 500L
    private const val DELETE_CHUNK_SIZE = 100L
  }

  private fun requireUserId(expectedUserId: String): String {
    val uid = auth.currentUser?.uid
      ?: throw IllegalStateException("User must be signed in with Google before accessing library.")
    check(uid == expectedUserId) { "Signed-in account changed; refusing cross-user operation." }
    return uid
  }

  private fun userDoc(userId: String) = db.collection("users").document(userId)

  private fun safePageLimit(pageSize: Int): Int = pageSize.coerceIn(1, MAX_PAGE_SIZE)

  private fun normalizeHttpsUrl(raw: String, maxLen: Int = 500): String {
    val trimmed = raw.trim()
    if (trimmed.isBlank()) return ""
    val normalized = when {
      trimmed.startsWith("https://") -> trimmed
      trimmed.startsWith("http://") -> "https://" + trimmed.removePrefix("http://")
      else -> return ""
    }
    return normalized.take(maxLen)
  }

  private fun <T> QuerySnapshot.toPagedResult(
    pageSize: Int,
    mapper: (DocumentSnapshot) -> T?,
  ): PagedResult<T> {
    val docs = documents
    val hasMore = docs.size > pageSize
    val pageDocs = if (hasMore) docs.take(pageSize) else docs
    val items = pageDocs.mapNotNull(mapper)
    return PagedResult(
      items = items,
      hasMore = hasMore,
      lastSnapshot = pageDocs.lastOrNull(),
    )
  }

  private fun <T> observePagedQuery(
    userId: String,
    path: String,
    query: Query,
    pageSize: Int,
    mapper: (DocumentSnapshot) -> T?,
  ): Flow<PagedResult<T>> = flow {
    val safeSize = safePageLimit(pageSize)
    emitAll(
      query
        .limit(safeSize.toLong() + 1L)
        .snapshots()
        .map { snapshot -> snapshot.toPagedResult(safeSize, mapper) }
        .catch { error ->
          val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
          if (firestoreError == null && error is CancellationException) throw error
          val toLog = firestoreError ?: (error as? Exception)
          if (toLog != null && auth.currentUser?.uid == userId) {
            handleFirestoreError(toLog, OperationType.LIST, path)
          }
          throw error
        }
    )
  }

  private suspend fun <T> fetchNextPage(
    userId: String,
    path: String,
    query: Query,
    cursor: DocumentSnapshot,
    pageSize: Int,
    mapper: (DocumentSnapshot) -> T?,
  ): Result<PagedResult<T>> = try {
    requireUserId(userId)
    val safeSize = safePageLimit(pageSize)
    val snapshot = query
      .startAfter(cursor)
      .limit(safeSize.toLong() + 1L)
      .get()
      .await()
    Result.success(snapshot.toPagedResult(safeSize, mapper))
  } catch (e: CancellationException) {
    throw e
  } catch (e: Exception) {
    handleFirestoreError(e, OperationType.LIST, path)
    Result.failure(e)
  }

  private fun mapPlaylist(doc: DocumentSnapshot): PlaylistDoc? =
    doc.toObject(PlaylistDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)

  private fun mapTrack(doc: DocumentSnapshot): Track? =
    doc.toObject(SavedTrackDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
      ?.toTrack()

  private fun mapSubscription(doc: DocumentSnapshot): SubscriptionDoc? =
    doc.toObject(SubscriptionDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)

  private fun playlistsQuery(userId: String): Query =
    userDoc(userId).collection("playlists").orderBy("updatedAt", Query.Direction.DESCENDING)

  private fun playlistTracksQuery(userId: String, playlistId: String): Query =
    userDoc(userId).collection("playlists").document(playlistId).collection("tracks")
      .orderBy("addedAt", Query.Direction.DESCENDING)

  private fun likedTracksQuery(userId: String): Query =
    userDoc(userId).collection("liked_tracks").orderBy("likedAt", Query.Direction.DESCENDING)

  private fun historyQuery(userId: String): Query =
    userDoc(userId).collection("history").orderBy("playedAt", Query.Direction.DESCENDING)

  private fun subscriptionsQuery(userId: String): Query =
    userDoc(userId).collection("subscriptions").orderBy("followedAt", Query.Direction.DESCENDING)

  fun observePlaylists(
    userId: String,
    pageSize: Int = DEFAULT_PAGE_SIZE,
  ): Flow<PagedResult<PlaylistDoc>> = observePagedQuery(
    userId = userId,
    path = "users/$userId/playlists",
    query = playlistsQuery(userId),
    pageSize = pageSize,
    mapper = ::mapPlaylist,
  )

  suspend fun fetchNextPlaylistsPage(
    userId: String,
    cursor: DocumentSnapshot,
    pageSize: Int = DEFAULT_PAGE_SIZE,
  ): Result<PagedResult<PlaylistDoc>> = fetchNextPage(
    userId = userId,
    path = "users/$userId/playlists",
    query = playlistsQuery(userId),
    cursor = cursor,
    pageSize = pageSize,
    mapper = ::mapPlaylist,
  )

  fun observePlaylistTracks(
    userId: String,
    playlistId: String,
    pageSize: Int = DEFAULT_PAGE_SIZE,
  ): Flow<PagedResult<Track>> = observePagedQuery(
    userId = userId,
    path = "users/$userId/playlists/$playlistId/tracks",
    query = playlistTracksQuery(userId, playlistId),
    pageSize = pageSize,
    mapper = ::mapTrack,
  )

  suspend fun fetchNextPlaylistTracksPage(
    userId: String,
    playlistId: String,
    cursor: DocumentSnapshot,
    pageSize: Int = DEFAULT_PAGE_SIZE,
  ): Result<PagedResult<Track>> = fetchNextPage(
    userId = userId,
    path = "users/$userId/playlists/$playlistId/tracks",
    query = playlistTracksQuery(userId, playlistId),
    cursor = cursor,
    pageSize = pageSize,
    mapper = ::mapTrack,
  )

  fun observeLikedTracks(
    userId: String,
    pageSize: Int = DEFAULT_PAGE_SIZE,
  ): Flow<PagedResult<Track>> = observePagedQuery(
    userId = userId,
    path = "users/$userId/liked_tracks",
    query = likedTracksQuery(userId),
    pageSize = pageSize,
    mapper = ::mapTrack,
  )

  suspend fun fetchNextLikedTracksPage(
    userId: String,
    cursor: DocumentSnapshot,
    pageSize: Int = DEFAULT_PAGE_SIZE,
  ): Result<PagedResult<Track>> = fetchNextPage(
    userId = userId,
    path = "users/$userId/liked_tracks",
    query = likedTracksQuery(userId),
    cursor = cursor,
    pageSize = pageSize,
    mapper = ::mapTrack,
  )

  fun observeHistory(
    userId: String,
    pageSize: Int = DEFAULT_PAGE_SIZE,
  ): Flow<PagedResult<Track>> = observePagedQuery(
    userId = userId,
    path = "users/$userId/history",
    query = historyQuery(userId),
    pageSize = pageSize,
    mapper = ::mapTrack,
  )

  suspend fun fetchNextHistoryPage(
    userId: String,
    cursor: DocumentSnapshot,
    pageSize: Int = DEFAULT_PAGE_SIZE,
  ): Result<PagedResult<Track>> = fetchNextPage(
    userId = userId,
    path = "users/$userId/history",
    query = historyQuery(userId),
    cursor = cursor,
    pageSize = pageSize,
    mapper = ::mapTrack,
  )

  fun observeSubscriptions(
    userId: String,
    pageSize: Int = DEFAULT_PAGE_SIZE,
  ): Flow<PagedResult<SubscriptionDoc>> = observePagedQuery(
    userId = userId,
    path = "users/$userId/subscriptions",
    query = subscriptionsQuery(userId),
    pageSize = pageSize,
    mapper = ::mapSubscription,
  )

  suspend fun fetchNextSubscriptionsPage(
    userId: String,
    cursor: DocumentSnapshot,
    pageSize: Int = DEFAULT_PAGE_SIZE,
  ): Result<PagedResult<SubscriptionDoc>> = fetchNextPage(
    userId = userId,
    path = "users/$userId/subscriptions",
    query = subscriptionsQuery(userId),
    cursor = cursor,
    pageSize = pageSize,
    mapper = ::mapSubscription,
  )

  /**
   * Creates a playlist and optionally adds its initial track atomically in one WriteBatch.
   */
  suspend fun createPlaylist(
    userId: String,
    title: String,
    description: String = "",
    accentIndex: Int = 0,
    initialTrack: Track? = null,
  ): Result<String> {
    var path = "users/$userId/playlists"
    return try {
      requireUserId(userId)
      val cleanTitle = title.trim().take(80)
      require(cleanTitle.isNotBlank()) { "Playlist name cannot be empty." }
      val cleanDesc = description.trim().take(200)
      val safeAccent = accentIndex.coerceIn(0, 5)
      val playlistRef = userDoc(userId).collection("playlists").document()
      path = playlistRef.path

      val initialCover = initialTrack?.let { normalizeHttpsUrl(it.artworkUrl) }.orEmpty()
      val playlistPayload = buildMap<String, Any> {
        put("title", cleanTitle)
        if (cleanDesc.isNotBlank()) put("description", cleanDesc)
        if (initialCover.isNotBlank()) put("coverUrl", initialCover)
        put("trackCount", if (initialTrack != null) 1L else 0L)
        put("accentIndex", safeAccent.toLong())
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
      }

      if (initialTrack == null) {
        playlistRef.set(playlistPayload).await()
      } else {
        val safeTrackId = sanitizeFirestoreId(initialTrack.trackId)
        val trackRef = playlistRef.collection("tracks").document(safeTrackId)
        val batch = db.batch()
        batch.set(playlistRef, playlistPayload)
        batch.set(trackRef, buildMediaMap(initialTrack, safeTrackId, "addedAt"))
        batch.commit().await()
      }
      Result.success(playlistRef.id)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, path)
      Result.failure(e)
    }
  }

  suspend fun updatePlaylistMeta(
    userId: String,
    playlistId: String,
    title: String,
    description: String,
  ): Result<Unit> {
    val path = "users/$userId/playlists/$playlistId"
    return try {
      requireUserId(userId)
      val cleanTitle = title.trim().take(80)
      require(cleanTitle.isNotBlank()) { "Playlist name cannot be empty." }
      val cleanDesc = description.trim().take(200)
      userDoc(userId).collection("playlists").document(playlistId)
        .update(
          mapOf(
            "title" to cleanTitle,
            "description" to cleanDesc,
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        )
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  /**
   * Deletes all tracks inside the playlist in bounded batches (<= 100/page) so no
   * subcollection documents are orphaned, deleting the playlist doc in the final atomic batch.
   */
  suspend fun deletePlaylist(userId: String, playlistId: String): Result<Unit> {
    val path = "users/$userId/playlists/$playlistId"
    return try {
      requireUserId(userId)
      val playlistRef = userDoc(userId).collection("playlists").document(playlistId)
      val tracksCol = playlistRef.collection("tracks")
      while (true) {
        val page = tracksCol.limit(DELETE_CHUNK_SIZE).get().await()
        if (page.isEmpty) {
          playlistRef.delete().await()
          break
        }
        val isLastPage = page.size() < DELETE_CHUNK_SIZE.toInt()
        val batch = db.batch()
        page.documents.forEach { batch.delete(it.reference) }
        if (isLastPage) {
          batch.delete(playlistRef)
        }
        batch.commit().await()
        if (isLastPage) break
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, path)
      Result.failure(e)
    }
  }

  /**
   * Atomically adds a track and updates playlist trackCount/coverUrl/updatedAt inside one transaction.
   */
  suspend fun addTrackToPlaylist(
    userId: String,
    playlist: PlaylistDoc,
    track: Track,
  ): Result<Unit> {
    val safeTrackId = sanitizeFirestoreId(track.trackId)
    val trackPath = "users/$userId/playlists/${playlist.id}/tracks/$safeTrackId"
    return try {
      requireUserId(userId)
      require(playlist.id.isNotBlank()) { "Invalid playlist ID" }
      val playlistRef = userDoc(userId).collection("playlists").document(playlist.id)
      val trackRef = playlistRef.collection("tracks").document(safeTrackId)
      val mediaMap = buildMediaMap(track, safeTrackId, "addedAt")
      val safeArtwork = normalizeHttpsUrl(track.artworkUrl)

      db.runTransaction { transaction ->
        val playlistSnap = transaction.get(playlistRef)
        check(playlistSnap.exists()) { "Playlist no longer exists." }
        val trackSnap = transaction.get(trackRef)
        val currentCount = (playlistSnap.getLong("trackCount") ?: 0L).coerceIn(0L, MAX_PLAYLIST_TRACKS)
        val existsAlready = trackSnap.exists()
        if (!existsAlready && currentCount >= MAX_PLAYLIST_TRACKS) {
          throw IllegalStateException("Playlist is full ($MAX_PLAYLIST_TRACKS tracks max).")
        }
        val nextCount = if (existsAlready) currentCount else currentCount + 1L
        val existingCover = playlistSnap.getString("coverUrl").orEmpty()

        val updates = mutableMapOf<String, Any>(
          "trackCount" to nextCount,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
        if (existingCover.isBlank() && safeArtwork.isNotBlank()) {
          updates["coverUrl"] = safeArtwork
        }

        transaction.set(trackRef, mediaMap)
        transaction.update(playlistRef, updates)
      }.await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, trackPath)
      Result.failure(e)
    }
  }

  /**
   * Atomically removes a track and decrements playlist trackCount only if the track existed.
   */
  suspend fun removeTrackFromPlaylist(
    userId: String,
    playlist: PlaylistDoc,
    trackId: String,
  ): Result<Unit> {
    val safeTrackId = sanitizeFirestoreId(trackId)
    val trackPath = "users/$userId/playlists/${playlist.id}/tracks/$safeTrackId"
    return try {
      requireUserId(userId)
      val playlistRef = userDoc(userId).collection("playlists").document(playlist.id)
      val trackRef = playlistRef.collection("tracks").document(safeTrackId)

      db.runTransaction { transaction ->
        val playlistSnap = transaction.get(playlistRef)
        if (!playlistSnap.exists()) return@runTransaction
        val trackSnap = transaction.get(trackRef)
        if (!trackSnap.exists()) return@runTransaction

        val currentCount = (playlistSnap.getLong("trackCount") ?: 0L).coerceIn(0L, MAX_PLAYLIST_TRACKS)
        val nextCount = (currentCount - 1L).coerceAtLeast(0L)

        transaction.delete(trackRef)
        transaction.update(
          playlistRef,
          mapOf(
            "trackCount" to nextCount,
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        )
      }.await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, trackPath)
      Result.failure(e)
    }
  }

  suspend fun toggleLike(
    userId: String,
    track: Track,
    currentlyLiked: Boolean,
  ): Result<Boolean> {
    val safeTrackId = sanitizeFirestoreId(track.trackId)
    val path = "users/$userId/liked_tracks/$safeTrackId"
    return try {
      requireUserId(userId)
      val ref = userDoc(userId).collection("liked_tracks").document(safeTrackId)
      if (currentlyLiked) {
        ref.delete().await()
        Result.success(false)
      } else {
        ref.set(buildMediaMap(track, safeTrackId, "likedAt")).await()
        Result.success(true)
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, if (currentlyLiked) OperationType.DELETE else OperationType.CREATE, path)
      Result.failure(e)
    }
  }

  suspend fun recordPlayHistory(userId: String, track: Track): Result<Unit> {
    val safeTrackId = sanitizeFirestoreId(track.trackId)
    val path = "users/$userId/history/$safeTrackId"
    return try {
      requireUserId(userId)
      userDoc(userId).collection("history").document(safeTrackId)
        .set(buildMediaMap(track, safeTrackId, "playedAt"))
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
      Result.failure(e)
    }
  }

  /**
   * Loops in bounded chunks (<= 100/page) deleting history documents via WriteBatch until empty.
   */
  suspend fun clearHistory(userId: String): Result<Unit> {
    val path = "users/$userId/history"
    return try {
      requireUserId(userId)
      val col = userDoc(userId).collection("history")
      while (true) {
        val docs = col.limit(DELETE_CHUNK_SIZE).get().await()
        if (docs.isEmpty) break
        val batch = db.batch()
        docs.documents.forEach { batch.delete(it.reference) }
        batch.commit().await()
        if (docs.size() < DELETE_CHUNK_SIZE.toInt()) break
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, path)
      Result.failure(e)
    }
  }

  suspend fun toggleSubscription(
    userId: String,
    artistId: String,
    artistName: String,
    genre: String,
    artworkUrl: String,
    currentlyFollowing: Boolean,
  ): Result<Boolean> {
    val safeArtistId = sanitizeFirestoreId(artistId)
    val path = "users/$userId/subscriptions/$safeArtistId"
    return try {
      requireUserId(userId)
      val ref = userDoc(userId).collection("subscriptions").document(safeArtistId)
      if (currentlyFollowing) {
        ref.delete().await()
        Result.success(false)
      } else {
        val safeArtwork = normalizeHttpsUrl(artworkUrl)
        val payload = buildMap<String, Any> {
          put("artistId", safeArtistId)
          put("artistName", artistName.trim().ifBlank { "Artist" }.take(160))
          if (genre.isNotBlank()) put("genre", genre.trim().take(80))
          if (safeArtwork.isNotBlank()) put("artworkUrl", safeArtwork)
          put("followedAt", FieldValue.serverTimestamp())
        }
        ref.set(payload).await()
        Result.success(true)
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, if (currentlyFollowing) OperationType.DELETE else OperationType.CREATE, path)
      Result.failure(e)
    }
  }

  private fun buildMediaMap(
    track: Track,
    safeTrackId: String,
    timestampKey: String,
  ): Map<String, Any> = buildMap {
    val safeArtwork = normalizeHttpsUrl(track.artworkUrl)
    val safePreview = normalizeHttpsUrl(track.previewUrl)
    put("trackId", safeTrackId)
    put("title", track.title.trim().ifBlank { "Untitled" }.take(160))
    put("artist", track.artist.trim().ifBlank { "Unknown Artist" }.take(160))
    if (track.album.isNotBlank()) put("album", track.album.trim().take(160))
    if (safeArtwork.isNotBlank()) put("artworkUrl", safeArtwork)
    if (safePreview.isNotBlank()) put("previewUrl", safePreview)
    put("mediaType", track.mediaType.wireValue)
    if (track.genre.isNotBlank()) put("genre", track.genre.trim().take(80))
    put("durationMs", track.durationMs.toLong().coerceIn(0L, 3_600_000L))
    put(timestampKey, FieldValue.serverTimestamp())
  }
}
