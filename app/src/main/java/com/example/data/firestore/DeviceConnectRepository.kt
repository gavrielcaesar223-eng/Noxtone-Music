package com.example.data.firestore

import com.example.data.model.PairedDeviceDoc
import com.example.data.model.PlaybackSessionDoc
import com.example.data.model.PlayerState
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
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

/**
 * Syncs paired devices and Spotify Connect-style playback handoff/remote control
 * strictly under the signed-in user's private Firestore subtree.
 */
class DeviceConnectRepository(
  private val db: FirebaseFirestore,
  private val auth: FirebaseAuth = Firebase.auth,
) {
  companion object {
    const val MAX_DEVICES_QUERY = 25L
    private const val ACTIVE_SESSION_ID = "active"
  }

  private fun requireUserId(expectedUserId: String): String {
    val uid = auth.currentUser?.uid
      ?: throw IllegalStateException("Sign in with Google to pair devices.")
    check(uid == expectedUserId) { "Signed-in account changed; refusing cross-user operation." }
    return uid
  }

  private fun devicesCollection(userId: String) =
    db.collection("users").document(userId).collection("devices")

  private fun activeSessionDoc(userId: String) =
    db.collection("users").document(userId).collection("playback_session").document(ACTIVE_SESSION_ID)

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

  fun observeDevices(userId: String): Flow<List<PairedDeviceDoc>> = flow {
    val path = "users/$userId/devices"
    emitAll(
      devicesCollection(userId)
        .orderBy("lastSeenAt", Query.Direction.DESCENDING)
        .limit(MAX_DEVICES_QUERY)
        .snapshots()
        .map { snap ->
          snap.documents.mapNotNull { doc ->
            doc.toObject(PairedDeviceDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
          }
        }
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

  fun observeActiveSession(userId: String): Flow<PlaybackSessionDoc?> = flow {
    val path = "users/$userId/playback_session/$ACTIVE_SESSION_ID"
    emitAll(
      activeSessionDoc(userId)
        .snapshots()
        .map { snap ->
          if (!snap.exists()) null
          else snap.toObject(PlaybackSessionDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        }
        .catch { error ->
          val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
          if (firestoreError == null && error is CancellationException) throw error
          val toLog = firestoreError ?: (error as? Exception)
          if (toLog != null && auth.currentUser?.uid == userId) {
            handleFirestoreError(toLog, OperationType.GET, path)
          }
          throw error
        }
    )
  }

  suspend fun registerOrHeartbeatDevice(
    userId: String,
    deviceId: String,
    deviceName: String,
    deviceType: String,
    online: Boolean,
    isActivePlayer: Boolean,
    volumePercent: Int,
  ): Result<Unit> {
    val safeId = sanitizeFirestoreId(deviceId)
    val path = "users/$userId/devices/$safeId"
    val safeType = if (deviceType in setOf("phone", "tablet", "desktop", "speaker", "tv")) deviceType else "phone"
    return try {
      requireUserId(userId)
      val payload = mapOf(
        "deviceId" to safeId,
        "deviceName" to deviceName.trim().ifBlank { "This device" }.take(60),
        "deviceType" to safeType,
        "online" to online,
        "isActivePlayer" to isActivePlayer,
        "volumePercent" to volumePercent.coerceIn(0, 100).toLong(),
        "lastSeenAt" to FieldValue.serverTimestamp(),
      )
      devicesCollection(userId).document(safeId).set(payload).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
      Result.failure(e)
    }
  }

  suspend fun renameDevice(
    userId: String,
    deviceId: String,
    newName: String,
  ): Result<Unit> {
    val safeId = sanitizeFirestoreId(deviceId)
    val path = "users/$userId/devices/$safeId"
    return try {
      requireUserId(userId)
      val clean = newName.trim().take(60)
      require(clean.isNotBlank()) { "Device name cannot be empty." }
      devicesCollection(userId).document(safeId)
        .update(
          mapOf(
            "deviceName" to clean,
            "lastSeenAt" to FieldValue.serverTimestamp(),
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

  suspend fun removeDevice(userId: String, deviceId: String): Result<Unit> {
    val safeId = sanitizeFirestoreId(deviceId)
    val path = "users/$userId/devices/$safeId"
    return try {
      requireUserId(userId)
      devicesCollection(userId).document(safeId).delete().await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, path)
      Result.failure(e)
    }
  }

  suspend fun publishPlaybackSession(
    userId: String,
    deviceId: String,
    deviceName: String,
    playerState: PlayerState,
    volumePercent: Int,
    commandType: String = "none",
    commandTargetDeviceId: String = "",
    commandSeq: Long = 0L,
    commandSeekMs: Long = 0L,
    commandVolumePercent: Int = volumePercent,
  ): Result<Unit> {
    val path = "users/$userId/playback_session/$ACTIVE_SESSION_ID"
    return try {
      requireUserId(userId)
      val safeDeviceId = sanitizeFirestoreId(deviceId)
      val payload = buildSessionMap(
        activeDeviceId = safeDeviceId,
        activeDeviceName = deviceName,
        track = playerState.currentTrack,
        positionMs = playerState.positionMs,
        isPlaying = playerState.isPlaying,
        shuffleEnabled = playerState.shuffleEnabled,
        repeatMode = playerState.repeatMode.name,
        commandType = commandType,
        commandTargetDeviceId = commandTargetDeviceId,
        commandSeq = commandSeq,
        commandSeekMs = commandSeekMs,
        commandVolumePercent = commandVolumePercent,
      )
      activeSessionDoc(userId).set(payload).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
      Result.failure(e)
    }
  }

  suspend fun sendRemoteCommand(
    userId: String,
    currentSession: PlaybackSessionDoc,
    targetDeviceId: String,
    commandType: String,
    nextActiveDeviceId: String = currentSession.activeDeviceId,
    nextActiveDeviceName: String = currentSession.activeDeviceName,
    seekMs: Long = currentSession.positionMs,
    volumePercent: Int = currentSession.commandVolumePercent.toInt(),
    isPlayingOverride: Boolean? = null,
    trackOverride: Track? = null,
  ): Result<Unit> {
    val path = "users/$userId/playback_session/$ACTIVE_SESSION_ID"
    return try {
      requireUserId(userId)
      val nextSeq = (currentSession.commandSeq + 1L).coerceIn(1L, 1_000_000_000L)
      val track = trackOverride ?: currentSession.toTrackOrNull()
      val payload = buildSessionMap(
        activeDeviceId = sanitizeFirestoreId(nextActiveDeviceId),
        activeDeviceName = nextActiveDeviceName,
        track = track,
        positionMs = seekMs,
        isPlaying = isPlayingOverride ?: currentSession.playing,
        shuffleEnabled = currentSession.shuffleEnabled,
        repeatMode = currentSession.repeatMode.ifBlank { "OFF" },
        commandType = commandType,
        commandTargetDeviceId = sanitizeFirestoreId(targetDeviceId),
        commandSeq = nextSeq,
        commandSeekMs = seekMs,
        commandVolumePercent = volumePercent,
      )
      activeSessionDoc(userId).set(payload).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
      Result.failure(e)
    }
  }

  private fun buildSessionMap(
    activeDeviceId: String,
    activeDeviceName: String,
    track: Track?,
    positionMs: Long,
    isPlaying: Boolean,
    shuffleEnabled: Boolean,
    repeatMode: String,
    commandType: String,
    commandTargetDeviceId: String,
    commandSeq: Long,
    commandSeekMs: Long,
    commandVolumePercent: Int,
  ): Map<String, Any> = buildMap {
    put("activeDeviceId", activeDeviceId)
    put("activeDeviceName", activeDeviceName.trim().ifBlank { "This device" }.take(60))
    if (track != null) {
      put("trackId", sanitizeFirestoreId(track.trackId))
      put("title", track.title.trim().take(160))
      put("artist", track.artist.trim().take(160))
      if (track.album.isNotBlank()) put("album", track.album.trim().take(160))
      val safeArt = normalizeHttpsUrl(track.artworkUrl)
      val safePrev = normalizeHttpsUrl(track.previewUrl)
      if (safeArt.isNotBlank()) put("artworkUrl", safeArt)
      if (safePrev.isNotBlank()) put("previewUrl", safePrev)
      put("mediaType", track.mediaType.wireValue)
      if (track.genre.isNotBlank()) put("genre", track.genre.trim().take(80))
      put("durationMs", track.durationMs.toLong().coerceIn(0L, 3_600_000L))
    }
    put("positionMs", positionMs.coerceIn(0L, 3_600_000L))
    put("isPlaying", isPlaying)
    put("shuffleEnabled", shuffleEnabled)
    put("repeatMode", if (repeatMode in setOf("OFF", "ALL", "ONE")) repeatMode else "OFF")
    put(
      "commandType",
      if (commandType in setOf("none", "play", "pause", "toggle", "next", "previous", "seek", "transfer", "volume")) {
        commandType
      } else {
        "none"
      },
    )
    put("commandTargetDeviceId", commandTargetDeviceId.take(128))
    put("commandSeq", commandSeq.coerceIn(0L, 1_000_000_000L))
    put("commandSeekMs", commandSeekMs.coerceIn(0L, 3_600_000L))
    put("commandVolumePercent", commandVolumePercent.coerceIn(0, 100).toLong())
    put("updatedAt", FieldValue.serverTimestamp())
  }
}
