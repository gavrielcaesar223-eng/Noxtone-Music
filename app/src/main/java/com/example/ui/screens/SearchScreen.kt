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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ElectricBolt
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NightlightRound
import androidx.compose.material.icons.rounded.Piano
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.BrowseCategory
import com.example.data.model.PlayerState
import com.example.data.model.Track
import com.example.data.model.sanitizeFirestoreId
import com.example.ui.SearchUiState
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.SectionHeader
import com.example.ui.components.TrackRowItem
import com.example.ui.components.VideoCardItem
import com.example.ui.theme.AuroraCyan
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianCardElevated
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.accentPaletteFor

@Composable
fun SearchScreen(
  searchState: SearchUiState,
  categories: List<BrowseCategory>,
  playerState: PlayerState,
  likedIds: Set<String>,
  onQueryChange: (String) -> Unit,
  onFilterChange: (String) -> Unit,
  onCategoryClick: (BrowseCategory) -> Unit,
  onPlayTrack: (Track, List<Track>, Boolean) -> Unit,
  onLikeTrack: (Track) -> Unit,
  onAddToPlaylist: (Track) -> Unit,
  onArtistClick: (Track) -> Unit,
  contentPadding: PaddingValues,
) {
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
          .padding(horizontal = 18.dp, vertical = 14.dp),
      ) {
        Text(
          text = "Search",
          style = MaterialTheme.typography.displayMedium,
          color = TextPrimary,
        )
        Spacer(Modifier.height(14.dp))

        OutlinedTextField(
          value = searchState.query,
          onValueChange = onQueryChange,
          placeholder = {
            Text(
              "Songs, artists, or music videos",
              color = TextSecondary,
              style = MaterialTheme.typography.bodyLarge,
            )
          },
          leadingIcon = {
            Icon(
              imageVector = Icons.Rounded.Search,
              contentDescription = "Search",
              tint = AuroraCyan,
            )
          },
          trailingIcon = {
            if (searchState.query.isNotEmpty()) {
              IconButton(
                onClick = { onQueryChange("") },
                modifier = Modifier.testTag("clear_search_button"),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Close,
                  contentDescription = "Clear search",
                  tint = TextSecondary,
                )
              }
            }
          },
          singleLine = true,
          shape = RoundedCornerShape(24.dp),
          colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = ObsidianCardElevated,
            unfocusedContainerColor = ObsidianCard,
            focusedBorderColor = AuroraCyan.copy(alpha = 0.7f),
            unfocusedBorderColor = ObsidianBorder,
            focusedTextColor = TextPrimary,
            unfocusedTextColor = TextPrimary,
            cursorColor = AuroraCyan,
          ),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("search_input"),
        )

        if (searchState.query.isNotBlank()) {
          Spacer(Modifier.height(12.dp))
          LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(listOf("All", "Songs", "Videos")) { label ->
              val selected = searchState.filter == label
              FilterChip(
                selected = selected,
                onClick = { onFilterChange(label) },
                label = { Text(label, style = MaterialTheme.typography.labelLarge) },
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
    }

    if (searchState.query.isBlank()) {
      item {
        Spacer(Modifier.height(6.dp))
        SectionHeader(title = "Browse genres")
        Spacer(Modifier.height(6.dp))
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          categories.chunked(2).forEach { pair ->
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              pair.forEach { category ->
                GenreCard(
                  category = category,
                  onClick = { onCategoryClick(category) },
                  modifier = Modifier.weight(1f),
                )
              }
              if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
          }
        }
      }
    } else if (searchState.isSearching) {
      item {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .height(220.dp),
          contentAlignment = Alignment.Center,
        ) {
          CircularProgressIndicator(color = AuroraCyan, strokeWidth = 2.5.dp)
        }
      }
    } else {
      val showSongs = searchState.filter == "All" || searchState.filter == "Songs"
      val showVideos = searchState.filter == "All" || searchState.filter == "Videos"
      val songs = if (showSongs) searchState.songs else emptyList()
      val videos = if (showVideos) searchState.videos else emptyList()

      if (searchState.hasSearched && songs.isEmpty() && videos.isEmpty()) {
        item {
          EmptyStatePanel(
            icon = Icons.Rounded.SearchOff,
            title = "No matches found",
            subtitle = "Try another song title, artist name, or genre.",
          )
        }
      }

      if (songs.isNotEmpty()) {
        item { SectionHeader(title = "Songs") }
        items(songs, key = { "ss_${it.trackId}" }) { track ->
          TrackRowItem(
            track = track,
            isCurrentTrack = playerState.currentTrack?.trackId == track.trackId,
            isPlaying = playerState.isPlaying,
            isLiked = likedIds.contains(sanitizeFirestoreId(track.trackId)),
            onClick = { onPlayTrack(track, songs, false) },
            onLikeClick = { onLikeTrack(track) },
            onAddToPlaylistClick = { onAddToPlaylist(track) },
            modifier = Modifier.padding(horizontal = 10.dp),
          )
        }
      }

      if (videos.isNotEmpty()) {
        item {
          Spacer(Modifier.height(14.dp))
          SectionHeader(title = "Music videos")
        }
        items(videos, key = { "sv_${it.trackId}" }) { video ->
          VideoCardItem(
            track = video,
            isLiked = likedIds.contains(sanitizeFirestoreId(video.trackId)),
            onPlayClick = { onPlayTrack(video, videos, true) },
            onArtistClick = { onArtistClick(video) },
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

@Composable
private fun GenreCard(
  category: BrowseCategory,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Box(
    modifier = modifier
      .height(58.dp)
      .clip(RoundedCornerShape(12.dp))
      .background(ObsidianCard)
      .clickable(onClick = onClick)
      .padding(horizontal = 16.dp)
      .testTag("genre_card_${category.id}"),
    contentAlignment = Alignment.CenterStart,
  ) {
    Text(
      text = category.title,
      style = MaterialTheme.typography.titleMedium,
      color = TextPrimary,
      fontWeight = FontWeight.Medium,
    )
  }
}
