package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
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
