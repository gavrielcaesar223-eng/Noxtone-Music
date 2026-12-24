package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.model.PlayerState
import com.example.data.model.PlaylistDoc
import com.example.data.model.Track
import com.example.data.model.UiState
import com.example.data.model.sanitizeFirestoreId
import com.example.ui.ArtistDetailState
import com.example.ui.PaginationState
import com.example.ui.components.CreatePlaylistDialog
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.PlaylistCoverArt
import com.example.ui.components.TrackRowItem
import com.example.ui.components.VideoCardItem
import com.example.ui.theme.AuroraCyan
import com.example.ui.theme.ErrorCoral
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianCardElevated
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.accentPaletteFor

@Composable
fun PlaylistDetailScreen(
  playlist: PlaylistDoc,
  tracksState: UiState<List<Track>>,
  tracksPagination: PaginationState = PaginationState(),
  playerState: PlayerState,
  likedIds: Set<String>,
  onBack: () -> Unit,
  onPlayTrack: (Track, List<Track>) -> Unit,
  onShufflePlay: (List<Track>) -> Unit,
  onLikeTrack: (Track) -> Unit,
  onRemoveTrack: (String) -> Unit,
  onEditPlaylist: (title: String, description: String) -> Unit,
  onDeletePlaylist: () -> Unit,
  onLoadMoreTracks: () -> Unit = {},
  contentPadding: PaddingValues,
) {
  BackHandler(onBack = onBack)
  var showEditDialog by remember { mutableStateOf(false) }
  var showDeleteConfirm by remember { mutableStateOf(false) }
  val palette = accentPaletteFor(playlist.accentIndex.toInt())
  val tracks = (tracksState as? UiState.Success)?.data.orEmpty()

  LazyColumn(
    modifier = Modifier
      .fillMaxSize()
      .background(ObsidianVoid),
    contentPadding = contentPadding,
  ) {
    item {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .background(
            Brush.verticalGradient(
              listOf(palette.start.copy(alpha = 0.65f), palette.end.copy(alpha = 0.25f), ObsidianVoid)
            )
          )
          .padding(horizontal = 18.dp, vertical = 12.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          IconButton(onClick = onBack, modifier = Modifier.testTag("playlist_back_button")) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
              contentDescription = "Back",
              tint = TextPrimary,
            )
          }
          Row {
            IconButton(onClick = { showEditDialog = true }) {
              Icon(
                imageVector = Icons.Rounded.Edit,
                contentDescription = "Edit playlist",
                tint = TextPrimary,
              )
            }
            IconButton(onClick = { showDeleteConfirm = true }) {
              Icon(
                imageVector = Icons.Rounded.DeleteOutline,
                contentDescription = "Delete playlist",
                tint = ErrorCoral,
              )
            }
          }
        }

        Spacer(Modifier.height(10.dp))

        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          PlaylistCoverArt(
            coverUrl = playlist.coverUrl.ifBlank { tracks.firstOrNull()?.artworkUrl.orEmpty() },
            accentIndex = playlist.accentIndex.toInt(),
            size = 112.dp,
            cornerRadius = 18.dp,
          )
          Spacer(Modifier.width(16.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = playlist.title,
              style = MaterialTheme.typography.headlineLarge,
              color = TextPrimary,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
            if (playlist.description.isNotBlank()) {
              Spacer(Modifier.height(4.dp))
              Text(
                text = playlist.description,
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
            }
            Spacer(Modifier.height(6.dp))
            val displayCount = maxOf(playlist.trackCount.toInt(), tracks.size)
            Text(
              text = if (displayCount == 1) "1 track" else "$displayCount tracks",
              style = MaterialTheme.typography.labelMedium,
              color = AuroraCyan,
            )
          }
        }

        Spacer(Modifier.height(18.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          Button(
            onClick = { tracks.firstOrNull()?.let { onPlayTrack(it, tracks) } },
            enabled = tracks.isNotEmpty(),
            colors = ButtonDefaults.buttonColors(containerColor = AuroraCyan, contentColor = ObsidianVoid),
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier.weight(1f).height(48.dp),
          ) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(6.dp))
            Text("Play all", style = MaterialTheme.typography.labelLarge)
          }
          OutlinedButton(
            onClick = { onShufflePlay(tracks) },
            enabled = tracks.isNotEmpty(),
            shape = RoundedCornerShape(24.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary),
            modifier = Modifier.weight(1f).height(48.dp),
          ) {
            Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Shuffle", style = MaterialTheme.typography.labelLarge)
          }
        }
      }
    }

    when (tracksState) {
      is UiState.Loading -> {
        item {
          Box(
            modifier = Modifier.fillMaxWidth().height(180.dp),
            contentAlignment = Alignment.Center,
          ) {
            CircularProgressIndicator(color = AuroraCyan, strokeWidth = 2.5.dp)
          }
        }
      }
      is UiState.Error -> {
        item {
          EmptyStatePanel(Icons.Rounded.MusicNote, "Couldn't load tracks", tracksState.message)
        }
      }
      is UiState.Success -> {
        if (tracks.isEmpty()) {
          item {
            EmptyStatePanel(
              icon = Icons.Rounded.MusicNote,
              title = "Playlist is empty",
              subtitle = "Use the add-to-playlist icon on any song or video to fill it up.",
            )
          }
        } else {
          items(tracks, key = { "plt_${it.trackId}" }) { track ->
            TrackRowItem(
              track = track,
              isCurrentTrack = playerState.currentTrack?.trackId == track.trackId,
              isPlaying = playerState.isPlaying,
              isLiked = likedIds.contains(sanitizeFirestoreId(track.trackId)),
              onClick = { onPlayTrack(track, tracks) },
              onLikeClick = { onLikeTrack(track) },
              onAddToPlaylistClick = {},
              trailingContent = {
                IconButton(onClick = { onRemoveTrack(track.trackId) }) {
                  Icon(
                    imageVector = Icons.Rounded.RemoveCircleOutline,
                    contentDescription = "Remove from playlist",
                    tint = TextSecondary,
                    modifier = Modifier.size(20.dp),
                  )
                }
              },
              modifier = Modifier.padding(horizontal = 10.dp),
            )
          }
          if (tracksPagination.hasMore) {
            item {
              LoadMoreFooter(
                isLoading = tracksPagination.isLoadingMore,
                onClick = onLoadMoreTracks,
                testTag = "playlist_load_more_tracks",
              )
            }
          }
        }
      }
    }

    item { Spacer(Modifier.height(24.dp)) }
  }

  if (showEditDialog) {
    CreatePlaylistDialog(
      initialTitle = playlist.title,
      initialDescription = playlist.description,
      dialogTitle = "Edit playlist",
      confirmLabel = "Save",
      onDismiss = { showEditDialog = false },
      onConfirm = { t, d, _ ->
        showEditDialog = false
        onEditPlaylist(t, d)
      },
    )
  }

  if (showDeleteConfirm) {
    AlertDialog(
      onDismissRequest = { showDeleteConfirm = false },
      containerColor = ObsidianCardElevated,
      title = { Text("Delete playlist?", color = TextPrimary) },
      text = {
        Text(
          "\"${playlist.title}\" will be removed from your synced library.",
          color = TextSecondary,
        )
      },
      confirmButton = {
        Button(
          onClick = {
            showDeleteConfirm = false
            onDeletePlaylist()
          },
          colors = ButtonDefaults.buttonColors(containerColor = ErrorCoral, contentColor = Color.White),
        ) { Text("Delete") }
      },
      dismissButton = {
        TextButton(onClick = { showDeleteConfirm = false }) {
          Text("Cancel", color = TextSecondary)
        }
      },
    )
  }
}

@Composable
fun ArtistDetailScreen(
  artistState: ArtistDetailState,
  isFollowing: Boolean,
  playerState: PlayerState,
  likedIds: Set<String>,
  onBack: () -> Unit,
  onToggleFollow: () -> Unit,
  onPlayTrack: (Track, List<Track>, Boolean) -> Unit,
  onLikeTrack: (Track) -> Unit,
  onAddToPlaylist: (Track) -> Unit,
  contentPadding: PaddingValues,
) {
  BackHandler(onBack = onBack)
  var selectedTab by remember { mutableStateOf("Songs") }

  LazyColumn(
    modifier = Modifier
      .fillMaxSize()
      .background(ObsidianVoid),
    contentPadding = contentPadding,
  ) {
    item {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .background(
            Brush.verticalGradient(
              listOf(
                accentPaletteFor(artistState.artistName.hashCode()).start.copy(alpha = 0.6f),
                ObsidianVoid,
              )
            )
          )
          .padding(horizontal = 18.dp, vertical = 12.dp),
      ) {
        IconButton(onClick = onBack, modifier = Modifier.testTag("artist_back_button")) {
          Icon(
            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = "Back",
            tint = TextPrimary,
          )
        }
        Spacer(Modifier.height(6.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Box(
            modifier = Modifier
              .size(88.dp)
              .clip(CircleShape)
              .background(accentPaletteFor(artistState.artistName.hashCode()).brush)
              .border(2.dp, AuroraCyan.copy(alpha = 0.45f), CircleShape),
            contentAlignment = Alignment.Center,
          ) {
            if (artistState.artworkUrl.isNotBlank()) {
              AsyncImage(
                model = artistState.artworkUrl,
                contentDescription = artistState.artistName,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
              )
            } else {
              Text(
                text = artistState.artistName.take(1).uppercase(),
                style = MaterialTheme.typography.displayMedium,
                color = TextPrimary,
              )
            }
          }
          Spacer(Modifier.width(16.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = artistState.artistName,
              style = MaterialTheme.typography.headlineLarge,
              color = TextPrimary,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
            if (artistState.genre.isNotBlank()) {
              Text(
                text = artistState.genre,
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
              )
            }
          }
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
          Button(
            onClick = {
              val first = artistState.songs.firstOrNull()
              if (first != null) onPlayTrack(first, artistState.songs, false)
            },
            enabled = artistState.songs.isNotEmpty(),
            colors = ButtonDefaults.buttonColors(containerColor = AuroraCyan, contentColor = ObsidianVoid),
            shape = RoundedCornerShape(24.dp),
          ) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text("Play", fontWeight = FontWeight.Bold)
          }
          OutlinedButton(
            onClick = onToggleFollow,
            shape = RoundedCornerShape(24.dp),
            colors = ButtonDefaults.outlinedButtonColors(
              contentColor = if (isFollowing) AuroraCyan else TextPrimary
            ),
            modifier = Modifier.testTag("artist_follow_button"),
          ) {
            Text(if (isFollowing) "Following" else "Follow")
          }
        }

        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          listOf("Songs", "Videos").forEach { tab ->
            val selected = selectedTab == tab
            FilterChip(
              selected = selected,
              onClick = { selectedTab = tab },
              label = { Text(tab) },
              shape = RoundedCornerShape(20.dp),
              colors = FilterChipDefaults.filterChipColors(
                containerColor = ObsidianCard,
                labelColor = TextSecondary,
                selectedContainerColor = AuroraCyan,
                selectedLabelColor = ObsidianVoid,
              ),
              border = FilterChipDefaults.filterChipBorder(
                enabled = true,
                selected = selected,
                borderColor = ObsidianBorder,
                selectedBorderColor = Color.Transparent,
              ),
            )
          }
        }
      }
    }

    if (artistState.isLoading) {
      item {
        Box(
          modifier = Modifier.fillMaxWidth().height(200.dp),
          contentAlignment = Alignment.Center,
        ) {
          CircularProgressIndicator(color = AuroraCyan, strokeWidth = 2.5.dp)
        }
      }
    } else if (selectedTab == "Songs") {
      items(artistState.songs, key = { "as_${it.trackId}" }) { track ->
        TrackRowItem(
          track = track,
          isCurrentTrack = playerState.currentTrack?.trackId == track.trackId,
          isPlaying = playerState.isPlaying,
          isLiked = likedIds.contains(sanitizeFirestoreId(track.trackId)),
          onClick = { onPlayTrack(track, artistState.songs, false) },
          onLikeClick = { onLikeTrack(track) },
          onAddToPlaylistClick = { onAddToPlaylist(track) },
          modifier = Modifier.padding(horizontal = 10.dp),
        )
      }
    } else {
      if (artistState.videos.isEmpty()) {
        item {
          EmptyStatePanel(
            icon = Icons.Rounded.MusicNote,
            title = "No videos listed",
            subtitle = "Switch to Songs to stream previews from ${artistState.artistName}.",
          )
        }
      } else {
        items(artistState.videos, key = { "av_${it.trackId}" }) { video ->
          VideoCardItem(
            track = video,
            isLiked = likedIds.contains(sanitizeFirestoreId(video.trackId)),
            onPlayClick = { onPlayTrack(video, artistState.videos, true) },
            onArtistClick = {},
            onLikeClick = { onLikeTrack(video) },
            onAddToPlaylistClick = { onAddToPlaylist(video) },
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
          )
        }
      }
    }

    item { Spacer(Modifier.height(24.dp)) }
  }
}
