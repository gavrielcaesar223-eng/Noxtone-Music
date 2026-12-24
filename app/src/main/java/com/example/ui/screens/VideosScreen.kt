package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.model.SubscriptionDoc
import com.example.data.model.Track
import com.example.data.model.UiState
import com.example.data.model.sanitizeFirestoreId
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.SectionHeader
import com.example.ui.components.VideoCardItem
import com.example.ui.theme.AuroraCyan
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.SonoraAmbientHeaderGradient
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.accentPaletteFor

@Composable
fun VideosScreen(
  selectedGenre: String,
  videosState: UiState<List<Track>>,
  subscriptionsState: UiState<List<SubscriptionDoc>>,
  likedIds: Set<String>,
  onGenreSelected: (String) -> Unit,
  onPlayVideo: (Track, List<Track>) -> Unit,
  onArtistClick: (artistName: String, artistId: String, genre: String, artworkUrl: String) -> Unit,
  onLikeTrack: (Track) -> Unit,
  onAddToPlaylist: (Track) -> Unit,
  contentPadding: PaddingValues,
) {
  val genres = listOf("All", "Pop", "Electronic", "Hip-Hop", "Indie", "R&B", "Rock")
  val subscriptions = (subscriptionsState as? UiState.Success)?.data.orEmpty()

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
        Text(
          text = "Videos",
          style = MaterialTheme.typography.displayMedium,
          color = TextPrimary,
          modifier = Modifier.padding(horizontal = 18.dp),
        )
        Spacer(Modifier.height(14.dp))
        LazyRow(
          contentPadding = PaddingValues(horizontal = 18.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          items(genres) { genre ->
            val selected = selectedGenre == genre
            FilterChip(
              selected = selected,
              onClick = { onGenreSelected(genre) },
              label = { Text(genre, style = MaterialTheme.typography.labelLarge) },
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
              modifier = Modifier.testTag("video_genre_$genre"),
            )
          }
        }
      }
    }

    if (subscriptions.isNotEmpty()) {
      item {
        Spacer(Modifier.height(6.dp))
        SectionHeader(title = "Following")
        LazyRow(
          contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp),
          horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
          items(subscriptions, key = { it.artistId }) { sub ->
            Column(
              horizontalAlignment = Alignment.CenterHorizontally,
              modifier = Modifier
                .width(68.dp)
                .clickable {
                  onArtistClick(sub.artistName, sub.artistId, sub.genre, sub.artworkUrl)
                },
            ) {
              Box(
                modifier = Modifier
                  .size(56.dp)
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
              Spacer(Modifier.height(6.dp))
              Text(
                text = sub.artistName,
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
      }
    }

    when (videosState) {
      is UiState.Loading -> {
        item {
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .height(260.dp),
            contentAlignment = Alignment.Center,
          ) {
            CircularProgressIndicator(color = AuroraCyan, strokeWidth = 2.5.dp)
          }
        }
      }

      is UiState.Error -> {
        item {
          EmptyStatePanel(
            icon = Icons.Rounded.VideoLibrary,
            title = "Couldn't load videos",
            subtitle = videosState.message,
            actionLabel = "Retry",
            onActionClick = { onGenreSelected(selectedGenre) },
          )
        }
      }

      is UiState.Success -> {
        val list = videosState.data
        if (list.isEmpty()) {
          item {
            EmptyStatePanel(
              icon = Icons.Rounded.VideoLibrary,
              title = "No videos found",
              subtitle = "Try switching to another genre above.",
            )
          }
        } else {
          items(list, key = { it.trackId }) { video ->
            VideoCardItem(
              track = video,
              isLiked = likedIds.contains(sanitizeFirestoreId(video.trackId)),
              onPlayClick = { onPlayVideo(video, list) },
              onArtistClick = {
                onArtistClick(video.artist, video.safeArtistId, video.genre, video.artworkUrl)
              },
              onLikeClick = { onLikeTrack(video) },
              onAddToPlaylistClick = { onAddToPlaylist(video) },
              modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
            )
          }
        }
      }
    }

    item { Spacer(Modifier.height(24.dp)) }
  }
}
