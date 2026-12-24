package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.PropertyName
import com.google.firebase.firestore.ServerTimestamp

enum class MediaType(val wireValue: String) {
  SONG("song"),
  MUSIC_VIDEO("musicVideo");

  companion object {
    fun fromWire(raw: String?): MediaType =
      entries.firstOrNull { it.wireValue == raw } ?: SONG
  }
}

enum class RepeatMode {
  OFF,
  ALL,
  ONE,
}

enum class AppTab {
  HOME,
  SEARCH,
  VIDEOS,
  LIBRARY,
}

data class Track(
  val trackId: String,
  val title: String,
  val artist: String,
  val album: String = "",
  val artworkUrl: String = "",
  val previewUrl: String = "",
  val mediaType: MediaType = MediaType.SONG,
  val genre: String = "",
  val durationMs: Int = 30000,
  val artistId: String = "",
) {
  val isVideo: Boolean
    get() = mediaType == MediaType.MUSIC_VIDEO

  val safeArtistId: String
    get() {
      val candidate = artistId.ifBlank {
        artist.lowercase()
          .replace(Regex("[^a-z0-9]+"), "_")
          .trim('_')
          .take(48)
      }
      return candidate.ifBlank { "artist_${trackId.take(12)}" }
    }
}

@Keep
@IgnoreExtraProperties
data class PlaylistDoc(
  @DocumentId val id: String = "",
  val title: String = "",
  val description: String = "",
  val trackCount: Long = 0L,
  val coverUrl: String = "",
  val accentIndex: Long = 0L,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class SavedTrackDoc(
  @DocumentId val id: String = "",
  val trackId: String = "",
  val title: String = "",
  val artist: String = "",
  val album: String = "",
  val artworkUrl: String = "",
  val previewUrl: String = "",
  val mediaType: String = "song",
  val genre: String = "",
  val durationMs: Long = 0L,
  @ServerTimestamp val addedAt: Timestamp? = null,
  @ServerTimestamp val likedAt: Timestamp? = null,
  @ServerTimestamp val playedAt: Timestamp? = null,
) {
  fun toTrack(): Track = Track(
    trackId = trackId.ifBlank { id },
    title = title,
    artist = artist,
    album = album,
    artworkUrl = artworkUrl,
    previewUrl = previewUrl,
    mediaType = MediaType.fromWire(mediaType),
    genre = genre,
    durationMs = durationMs.toInt().coerceIn(0, 3_600_000),
  )
}

@Keep
@IgnoreExtraProperties
data class SubscriptionDoc(
  @DocumentId val id: String = "",
  val artistId: String = "",
  val artistName: String = "",
  val genre: String = "",
  val artworkUrl: String = "",
  @ServerTimestamp val followedAt: Timestamp? = null,
)

data class PlayerState(
  val currentTrack: Track? = null,
  val queue: List<Track> = emptyList(),
  val queueIndex: Int = -1,
  val isPlaying: Boolean = false,
  val isBuffering: Boolean = false,
  val positionMs: Long = 0L,
  val durationMs: Long = 0L,
  val shuffleEnabled: Boolean = false,
  val repeatMode: RepeatMode = RepeatMode.OFF,
  val isVideoMode: Boolean = false,
  val pairedVideoTrack: Track? = null,
  val isExpanded: Boolean = false,
  val playbackError: String? = null,
)

sealed interface UiState<out T> {
  data object Loading : UiState<Nothing>
  data class Success<T>(val data: T) : UiState<T>
  data class Error(val message: String) : UiState<Nothing>
}

data class MoodShelfItem(
  val id: String,
  val title: String,
  val subtitle: String,
  val query: String,
  val drawableResName: String,
)

data class BrowseCategory(
  val id: String,
  val title: String,
  val query: String,
  val accentIndex: Int,
)

@Keep
@IgnoreExtraProperties
data class PairedDeviceDoc(
  @DocumentId val id: String = "",
  val deviceId: String = "",
  val deviceName: String = "",
  val deviceType: String = "phone",
  val online: Boolean = false,
  @get:PropertyName("isActivePlayer")
  @PropertyName("isActivePlayer")
  val activePlayer: Boolean = false,
  val volumePercent: Long = 50L,
  @ServerTimestamp val lastSeenAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class PlaybackSessionDoc(
  @DocumentId val id: String = "",
  val activeDeviceId: String = "",
  val activeDeviceName: String = "",
  val trackId: String = "",
  val title: String = "",
  val artist: String = "",
  val album: String = "",
  val artworkUrl: String = "",
  val previewUrl: String = "",
  val mediaType: String = "song",
  val genre: String = "",
  val durationMs: Long = 0L,
  val positionMs: Long = 0L,
  @get:PropertyName("isPlaying")
  @PropertyName("isPlaying")
  val playing: Boolean = false,
  val shuffleEnabled: Boolean = false,
  val repeatMode: String = "OFF",
  val commandType: String = "none",
  val commandTargetDeviceId: String = "",
  val commandSeq: Long = 0L,
  val commandSeekMs: Long = 0L,
  val commandVolumePercent: Long = 50L,
  @ServerTimestamp val updatedAt: Timestamp? = null,
) {
  fun toTrackOrNull(): Track? {
    if (trackId.isBlank() || title.isBlank() || artist.isBlank()) return null
    return Track(
      trackId = trackId,
      title = title,
      artist = artist,
      album = album,
      artworkUrl = artworkUrl,
      previewUrl = previewUrl,
      mediaType = MediaType.fromWire(mediaType),
      genre = genre,
      durationMs = durationMs.toInt().coerceIn(0, 3_600_000),
    )
  }
}

enum class AudioRouteKind {
  SPEAKER,
  BLUETOOTH,
  WIRED_HEADSET,
  USB,
  HDMI,
  CAST,
}

data class AudioOutputRoute(
  val id: Int,
  val name: String,
  val subtitle: String,
  val kind: AudioRouteKind,
  val isSelected: Boolean,
)

data class DeviceConnectUiState(
  val localDeviceId: String = "",
  val localDeviceName: String = "",
  val localDeviceType: String = "phone",
  val volumePercent: Int = 50,
  val audioOutputs: List<AudioOutputRoute> = emptyList(),
  val pairedDevices: List<PairedDeviceDoc> = emptyList(),
  val activeSession: PlaybackSessionDoc? = null,
  val isControllingRemote: Boolean = false,
  val remoteDeviceName: String = "",
  val syncError: String? = null,
) {
  val activeRoute: AudioOutputRoute?
    get() = audioOutputs.firstOrNull { it.isSelected } ?: audioOutputs.firstOrNull()

  val activeLabel: String
    get() = if (isControllingRemote && remoteDeviceName.isNotBlank()) {
      remoteDeviceName
    } else {
      activeRoute?.name ?: localDeviceName.ifBlank { "This device" }
    }
}

fun sanitizeFirestoreId(raw: String): String {
  val cleaned = raw.trim()
    .replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
    .trim('_')
    .take(64)
  return cleaned.ifBlank { "id_${kotlin.math.abs(raw.hashCode())}" }
}

fun formatDuration(ms: Long): String {
  val totalSeconds = (ms.coerceAtLeast(0L) / 1000L)
  val minutes = totalSeconds / 60L
  val seconds = totalSeconds % 60L
  return "%d:%02d".format(minutes, seconds)
}
