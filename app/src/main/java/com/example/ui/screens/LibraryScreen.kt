package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.PeopleOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import com.example.data.model.SubscriptionDoc
import com.example.data.model.Track
import com.example.data.model.UiState
import com.example.data.model.sanitizeFirestoreId
import com.example.ui.PaginationState
import com.example.ui.components.CreatePlaylistDialog
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.PlaylistCoverArt
import com.example.ui.components.TrackRowItem
import com.example.ui.components.UserAvatar
import com.example.ui.theme.AuroraCyan
import com.example.ui.theme.AuroraIndigo
import com.example.ui.theme.AuroraRose
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.SonoraAmbientHeaderGradient
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.accentPaletteFor

@Composable
fun LibraryScreen(
  isGuest: Boolean,
  userDisplayName: String,
  userPhotoUrl: String,
  playlistsState: UiState<List<PlaylistDoc>>,
  likedState: UiState<List<Track>>,
  historyState: UiState<List<Track>>,
  subscriptionsState: UiState<List<SubscriptionDoc>>,
  playlistsPagination: PaginationState = PaginationState(),
  likedPagination: PaginationState = PaginationState(),
  historyPagination: PaginationState = PaginationState(),
  subscriptionsPagination: PaginationState = PaginationState(),
  playerState: PlayerState,
  likedIds: Set<String>,
  onCreatePlaylist: (String, String, Int) -> Unit,
  onOpenPlaylist: (PlaylistDoc) -> Unit,
  onPlayTrack: (Track, List<Track>, Boolean) -> Unit,
  onLikeTrack: (Track) -> Unit,
  onAddToPlaylist: (Track) -> Unit,
  onClearHistory: () -> Unit,
  onOpenArtist: (SubscriptionDoc) -> Unit,
  onUnfollowArtist: (SubscriptionDoc) -> Unit,
  onLoadMorePlaylists: () -> Unit = {},
  onLoadMoreLiked: () -> Unit = {},
  onLoadMoreHistory: () -> Unit = {},
  onLoadMoreSubscriptions: () -> Unit = {},
  onSignOutClick: () -> Unit,
  contentPadding: PaddingValues,
) {
  var selectedSection by remember { mutableStateOf("Playlists") }
  var showCreateDialog by remember { mutableStateOf(false) }

  val sections = listOf("Playlists", "Liked", "History", "Following")
  val likedCount = (likedState as? UiState.Success)?.data?.size ?: 0
  val likedCountLabel = if (likedPagination.hasMore) "${likedCount}+" else "$likedCount"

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
          .background(SonoraAmbientHeaderGradient)
          .padding(top = 14.dp, bottom = 10.dp),
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "Library",
            style = MaterialTheme.typography.displayMedium,
            color = TextPrimary,
          )
          Row {
            IconButton(
              onClick = { showCreateDialog = true },
              modifier = Modifier.testTag("library_create_playlist_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = "Create playlist",
                tint = AuroraCyan,
                modifier = Modifier.size(28.dp),
              )
            }
            IconButton(
              onClick = onSignOutClick,
              modifier = Modifier.testTag("library_sign_out_button"),
            ) {
              UserAvatar(
                photoUrl = userPhotoUrl,
                displayName = userDisplayName,
                isGuest = isGuest,
                size = 32.dp,
                ringWidth = 2.dp,
              )
            }
          }
        }
        Spacer(Modifier.height(12.dp))
        LazyRow(
          contentPadding = PaddingValues(horizontal = 18.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          items(sections) { section ->
            val selected = selectedSection == section
            FilterChip(
              selected = selected,
              onClick = { selectedSection = section },
              label = { Text(section, style = MaterialTheme.typography.labelLarge) },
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
              modifier = Modifier.testTag("library_filter_$section"),
            )
          }
        }
      }
    }

    when (selectedSection) {
      "Playlists" -> {
        // Minimal dark-gradient Liked row
        item {
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 18.dp, vertical = 8.dp)
              .clip(RoundedCornerShape(12.dp))
              .background(
                Brush.horizontalGradient(
                  listOf(AuroraIndigo.copy(alpha = 0.34f), ObsidianCard)
                )
              )
              .clickable { selectedSection = "Liked" }
              .padding(horizontal = 14.dp, vertical = 14.dp)
              .testTag("liked_tracks_card"),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                imageVector = Icons.Rounded.Favorite,
                contentDescription = null,
                tint = AuroraRose,
                modifier = Modifier.size(22.dp),
              )
              Spacer(Modifier.width(14.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = "Liked",
                  style = MaterialTheme.typography.titleMedium,
                  color = TextPrimary,
                  fontWeight = FontWeight.SemiBold,
                )
                Text(
                  text = if (isGuest) "$likedCountLabel saved · Local"
                  else "$likedCountLabel saved",
                  style = MaterialTheme.typography.bodySmall,
                  color = TextSecondary,
                )
              }
              Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = TextSecondary,
              )
            }
          }
        }

        when (playlistsState) {
          is UiState.Loading -> {
            item {
              Box(
                modifier = Modifier
                  .fillMaxWidth()
                  .height(160.dp),
                contentAlignment = Alignment.Center,
              ) {
                CircularProgressIndicator(color = AuroraCyan, strokeWidth = 2.5.dp)
              }
            }
          }
          is UiState.Error -> {
            item {
              EmptyStatePanel(
                icon = Icons.Rounded.LibraryMusic,
                title = "Couldn't load playlists",
                subtitle = playlistsState.message,
              )
            }
          }
          is UiState.Success -> {
            val playlists = playlistsState.data
            if (playlists.isEmpty()) {
              item {
                EmptyStatePanel(
                  icon = Icons.Rounded.LibraryMusic,
                  title = "Create your first playlist",
                  subtitle = "Collect songs and music videos into custom mood mixes.",
                  actionLabel = "New playlist",
                  onActionClick = { showCreateDialog = true },
                )
              }
            } else {
              items(playlists, key = { it.id }) { pl ->
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onOpenPlaylist(pl) }
                    .padding(horizontal = 4.dp, vertical = 6.dp)
                    .testTag("playlist_row_${pl.id}"),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  PlaylistCoverArt(
                    coverUrl = pl.coverUrl,
                    accentIndex = pl.accentIndex.toInt(),
                    size = 56.dp,
                  )
                  Spacer(Modifier.width(14.dp))
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = pl.title,
                      style = MaterialTheme.typography.titleMedium,
                      color = TextPrimary,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                      text = buildString {
                        append("${pl.trackCount} tracks")
                        if (pl.description.isNotBlank()) {
                          append(" · ")
                          append(pl.description)
                        }
                      },
                      style = MaterialTheme.typography.bodySmall,
                      color = TextSecondary,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                  Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = TextSecondary,
                  )
                }
              }
              if (playlistsPagination.hasMore) {
                item {
                  LoadMoreFooter(
                    isLoading = playlistsPagination.isLoadingMore,
                    onClick = onLoadMorePlaylists,
                    testTag = "library_load_more_playlists",
                  )
                }
              }
            }
          }
        }
      }

      "Liked" -> {
        when (likedState) {
          is UiState.Loading -> item { CenteredLoader() }
          is UiState.Error -> item {
            EmptyStatePanel(Icons.Rounded.Favorite, "Couldn't load likes", likedState.message)
          }
          is UiState.Success -> {
            val tracks = likedState.data
            if (tracks.isEmpty()) {
              item {
                EmptyStatePanel(
                  icon = Icons.Rounded.Favorite,
                  title = "No liked tracks yet",
                  subtitle = "Tap the heart on any song or video to keep it here.",
                )
              }
            } else {
              items(tracks, key = { "lk_${it.trackId}" }) { track ->
                TrackRowItem(
                  track = track,
                  isCurrentTrack = playerState.currentTrack?.trackId == track.trackId,
                  isPlaying = playerState.isPlaying,
                  isLiked = true,
                  onClick = { onPlayTrack(track, tracks, track.isVideo) },
                  onLikeClick = { onLikeTrack(track) },
                  onAddToPlaylistClick = { onAddToPlaylist(track) },
                  modifier = Modifier.padding(horizontal = 10.dp),
                )
              }
              if (likedPagination.hasMore) {
                item {
                  LoadMoreFooter(
                    isLoading = likedPagination.isLoadingMore,
                    onClick = onLoadMoreLiked,
                    testTag = "library_load_more_liked",
                  )
                }
              }
            }
          }
        }
      }

      "History" -> {
        when (historyState) {
          is UiState.Loading -> item { CenteredLoader() }
          is UiState.Error -> item {
            EmptyStatePanel(Icons.Rounded.History, "Couldn't load history", historyState.message)
          }
          is UiState.Success -> {
            val tracks = historyState.data
            if (tracks.isEmpty()) {
              item {
                EmptyStatePanel(
                  icon = Icons.Rounded.History,
                  title = "Nothing played yet",
                  subtitle = "Your recently played songs and videos will appear here.",
                )
              }
            } else {
              item {
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 4.dp),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(
                    text = "Recently played",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextSecondary,
                  )
                  TextButton(onClick = onClearHistory) {
                    Icon(
                      imageVector = Icons.Rounded.DeleteOutline,
                      contentDescription = null,
                      tint = TextSecondary,
                      modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("Clear", color = TextSecondary)
                  }
                }
              }
              items(tracks, key = { "hist_${it.trackId}" }) { track ->
                TrackRowItem(
                  track = track,
                  isCurrentTrack = playerState.currentTrack?.trackId == track.trackId,
                  isPlaying = playerState.isPlaying,
                  isLiked = likedIds.contains(sanitizeFirestoreId(track.trackId)),
                  onClick = { onPlayTrack(track, tracks, track.isVideo) },
                  onLikeClick = { onLikeTrack(track) },
                  onAddToPlaylistClick = { onAddToPlaylist(track) },
                  modifier = Modifier.padding(horizontal = 10.dp),
                )
              }
              if (historyPagination.hasMore) {
                item {
                  LoadMoreFooter(
                    isLoading = historyPagination.isLoadingMore,
                    onClick = onLoadMoreHistory,
                    testTag = "library_load_more_history",
                  )
                }
              }
            }
          }
        }
      }

      "Following" -> {
        when (subscriptionsState) {
          is UiState.Loading -> item { CenteredLoader() }
          is UiState.Error -> item {
            EmptyStatePanel(
              Icons.Rounded.PeopleOutline,
              "Couldn't load subscriptions",
              subscriptionsState.message,
            )
          }
          is UiState.Success -> {
            val subs = subscriptionsState.data
            if (subs.isEmpty()) {
              item {
                EmptyStatePanel(
                  icon = Icons.Rounded.PeopleOutline,
                  title = "Not following any artists",
                  subtitle = "Open an artist from any video or player screen to follow them.",
                )
              }
            } else {
              items(subs, key = { it.artistId }) { sub ->
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 5.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(ObsidianCard)
                    .clickable { onOpenArtist(sub) }
                    .padding(12.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Box(
                    modifier = Modifier
                      .size(50.dp)
                      .clip(CircleShape)
                      .background(accentPaletteFor(sub.artistName.hashCode()).brush),
                    contentAlignment = Alignment.Center,
                  ) {
                    if (sub.artworkUrl.isNotBlank()) {
                      AsyncImage(
                        model = sub.artworkUrl,
                        contentDescription = sub.artistName,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                      )
                    } else {
                      Text(
                        text = sub.artistName.take(1).uppercase(),
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary,
                      )
                    }
                  }
                  Spacer(Modifier.width(12.dp))
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = sub.artistName,
                      style = MaterialTheme.typography.titleMedium,
                      color = TextPrimary,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                      text = sub.genre.ifBlank { "Artist" },
                      style = MaterialTheme.typography.bodySmall,
                      color = TextSecondary,
                    )
                  }
                  TextButton(onClick = { onUnfollowArtist(sub) }) {
                    Text("Following", color = AuroraCyan)
                  }
                }
              }
              if (subscriptionsPagination.hasMore) {
                item {
                  LoadMoreFooter(
                    isLoading = subscriptionsPagination.isLoadingMore,
                    onClick = onLoadMoreSubscriptions,
                    testTag = "library_load_more_subscriptions",
                  )
                }
              }
            }
          }
        }
      }
    }

    item { Spacer(Modifier.height(24.dp)) }
  }

  if (showCreateDialog) {
    CreatePlaylistDialog(
      onDismiss = { showCreateDialog = false },
      onConfirm = { title, desc, accent ->
        showCreateDialog = false
        onCreatePlaylist(title, desc, accent)
      },
    )
  }
}

@Composable
private fun CenteredLoader() {
  Box(
    modifier = Modifier
      .fillMaxWidth()
      .height(160.dp),
    contentAlignment = Alignment.Center,
  ) {
    CircularProgressIndicator(color = AuroraCyan, strokeWidth = 2.5.dp)
  }
}

@Composable
internal fun LoadMoreFooter(
  isLoading: Boolean,
  onClick: () -> Unit,
  testTag: String,
) {
  Box(
    modifier = Modifier
      .fillMaxWidth()
      .padding(vertical = 12.dp),
    contentAlignment = Alignment.Center,
  ) {
    if (isLoading) {
      CircularProgressIndicator(
        color = AuroraCyan,
        strokeWidth = 2.dp,
        modifier = Modifier.size(24.dp),
      )
    } else {
      TextButton(
        onClick = onClick,
        modifier = Modifier.testTag(testTag),
      ) {
        Text(
          text = "Load more",
          style = MaterialTheme.typography.labelLarge,
          color = AuroraCyan,
        )
      }
    }
  }
}
