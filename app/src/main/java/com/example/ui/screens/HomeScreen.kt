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
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.MoodShelfItem
import com.example.data.model.PlayerState
import com.example.data.model.Track
import com.example.data.model.UiState
import com.example.data.model.formatDuration
import com.example.data.model.sanitizeFirestoreId
import com.example.data.remote.HomeFeedData
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.MoodBannerCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.TrackRowItem
import com.example.ui.components.UserAvatar
import com.example.ui.components.VideoCardItem
import com.example.ui.theme.AuroraCyan
import com.example.ui.theme.FossYellow
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianCardElevated
import com.example.ui.theme.ObsidianSurfaceVariant
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.SonoraAmbientHeaderGradient
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.util.Calendar

@Composable
fun HomeScreen(
  userDisplayName: String,
  userPhotoUrl: String,
  isGuest: Boolean,
  homeState: UiState<HomeFeedData>,
  activeFilter: String,
  moodShelves: List<MoodShelfItem>,
  playerState: PlayerState,
  likedIds: Set<String>,
  onFilterSelected: (String) -> Unit,
  onRetry: () -> Unit,
  onPlayTrack: (Track, List<Track>, Boolean) -> Unit,
  onLikeTrack: (Track) -> Unit,
  onAddToPlaylist: (Track) -> Unit,
  onMoodClick: (MoodShelfItem) -> Unit,
  onArtistClick: (Track) -> Unit,
  onSeeAllVideos: () -> Unit,
  onAccountClick: () -> Unit,
  contentPadding: PaddingValues,
) {
  val greeting = remember {
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    when (hour) {
      in 5..11 -> "Good morning"
      in 12..17 -> "Good afternoon"
      else -> "Good evening"
    }
  }
  val firstName = userDisplayName.trim().substringBefore(" ").takeIf { it.isNotBlank() }

  LazyColumn(
    modifier = Modifier
      .fillMaxSize()
      .background(ObsidianVoid),
    contentPadding = contentPadding,
  ) {
    // Ambient gradient header
    item {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .background(SonoraAmbientHeaderGradient)
          .padding(top = 12.dp, bottom = 10.dp),
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = if (firstName != null) "$greeting, $firstName" else greeting,
              style = MaterialTheme.typography.headlineMedium,
              color = TextPrimary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = stringResource(R.string.foss_label),
              style = MaterialTheme.typography.labelSmall,
              color = FossYellow,
              fontWeight = FontWeight.SemiBold,
              modifier = Modifier.testTag("home_foss_label"),
            )
          }
          IconButton(
            onClick = onAccountClick,
            modifier = Modifier.testTag("home_account_button"),
          ) {
            UserAvatar(
              photoUrl = userPhotoUrl,
              displayName = userDisplayName,
              isGuest = isGuest,
              size = 34.dp,
              ringWidth = 2.dp,
            )
          }
        }

        Spacer(Modifier.height(14.dp))

        LazyRow(
          contentPadding = PaddingValues(horizontal = 18.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          items(listOf("All", "Songs", "Videos")) { label ->
            val selected = activeFilter == label
            FilterChip(
              selected = selected,
              onClick = { onFilterSelected(label) },
              label = {
                Text(
                  text = label,
                  style = MaterialTheme.typography.labelLarge,
                )
              },
              shape = RoundedCornerShape(20.dp),
              colors = FilterChipDefaults.filterChipColors(
                containerColor = ObsidianCardElevated.copy(alpha = 0.7f),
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
              modifier = Modifier.testTag("home_filter_$label"),
            )
          }
        }
      }
    }

    when (homeState) {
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
            icon = Icons.Rounded.CloudOff,
            title = "Catalog unavailable",
            subtitle = homeState.message,
            actionLabel = "Retry",
            onActionClick = onRetry,
          )
        }
      }

      is UiState.Success -> {
        val data = homeState.data
        val showSongs = activeFilter == "All" || activeFilter == "Songs"
        val showVideos = activeFilter == "All" || activeFilter == "Videos"

        // Quick Picks 2-column minimal song tiles (artwork + title only)
        if (showSongs && data.curatedTracks.isNotEmpty()) {
          val picks = data.curatedTracks.take(6)
          item {
            Spacer(Modifier.height(6.dp))
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              picks.chunked(2).forEach { pair ->
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  pair.forEach { track ->
                    QuickPickTile(
                      track = track,
                      isActive = playerState.currentTrack?.trackId == track.trackId,
                      onClick = { onPlayTrack(track, picks, false) },
                      modifier = Modifier.weight(1f),
                    )
                  }
                  if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
              }
            }
          }
        }

        // Trending Music Videos carousel (YouTube vibe)
        if (showVideos && data.trendingVideos.isNotEmpty()) {
          item {
            Spacer(Modifier.height(20.dp))
            SectionHeader(
              title = "Music videos",
              actionLabel = if (activeFilter == "All") "See all" else null,
              onActionClick = onSeeAllVideos,
            )
          }
          if (activeFilter == "Videos") {
            items(data.trendingVideos, key = { "vid_${it.trackId}" }) { video ->
              VideoCardItem(
                track = video,
                isLiked = likedIds.contains(sanitizeFirestoreId(video.trackId)),
                onPlayClick = { onPlayTrack(video, data.trendingVideos, true) },
                onArtistClick = { onArtistClick(video) },
                onLikeClick = { onLikeTrack(video) },
                onAddToPlaylistClick = { onAddToPlaylist(video) },
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
              )
            }
          } else {
            item {
              LazyRow(
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                items(data.trendingVideos.take(10), key = { "hvid_${it.trackId}" }) { video ->
                  CompactVideoCarouselCard(
                    track = video,
                    onClick = { onPlayTrack(video, data.trendingVideos, true) },
                  )
                }
              }
            }
          }
        }

        // Top Charts Songs list
        if (showSongs && data.topTracks.isNotEmpty()) {
          item {
            Spacer(Modifier.height(20.dp))
            SectionHeader(title = "Top charts")
          }
          items(data.topTracks, key = { "top_${it.trackId}" }) { track ->
            TrackRowItem(
              track = track,
              isCurrentTrack = playerState.currentTrack?.trackId == track.trackId,
              isPlaying = playerState.isPlaying,
              isLiked = likedIds.contains(sanitizeFirestoreId(track.trackId)),
              onClick = { onPlayTrack(track, data.topTracks, false) },
              onLikeClick = { onLikeTrack(track) },
              onAddToPlaylistClick = { onAddToPlaylist(track) },
              modifier = Modifier.padding(horizontal = 10.dp),
            )
          }
        }
      }
    }

    item { Spacer(Modifier.height(24.dp)) }
  }
}

@Composable
private fun QuickPickTile(
  track: Track,
  isActive: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    color = if (isActive) ObsidianCardElevated else ObsidianCard,
    shape = RoundedCornerShape(10.dp),
    modifier = modifier
      .height(52.dp)
      .clip(RoundedCornerShape(10.dp))
      .clickable(onClick = onClick),
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      AsyncImage(
        model = track.artworkUrl,
        contentDescription = track.title,
        modifier = Modifier
          .size(52.dp)
          .background(ObsidianSurfaceVariant),
        contentScale = ContentScale.Crop,
      )
      Spacer(Modifier.width(10.dp))
      Text(
        text = track.title,
        style = MaterialTheme.typography.titleSmall,
        color = if (isActive) AuroraCyan else TextPrimary,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
          .weight(1f)
          .padding(end = 8.dp),
      )
    }
  }
}

@Composable
private fun CompactVideoCarouselCard(
  track: Track,
  onClick: () -> Unit,
) {
  Column(
    modifier = Modifier
      .width(220.dp)
      .clip(RoundedCornerShape(10.dp))
      .clickable(onClick = onClick),
  ) {
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .aspectRatio(16f / 9f)
        .clip(RoundedCornerShape(10.dp))
        .background(ObsidianSurfaceVariant),
    ) {
      AsyncImage(
        model = track.artworkUrl,
        contentDescription = track.title,
        modifier = Modifier.fillMaxSize(),
        contentScale = ContentScale.Crop,
      )
      if (track.durationMs > 0) {
        Text(
          text = formatDuration(track.durationMs.toLong()),
          style = MaterialTheme.typography.labelSmall,
          color = TextPrimary,
          modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(6.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(ObsidianVoid.copy(alpha = 0.72f))
            .padding(horizontal = 5.dp, vertical = 2.dp),
        )
      }
    }
    Spacer(Modifier.height(8.dp))
    Text(
      text = track.title,
      style = MaterialTheme.typography.titleSmall,
      color = TextPrimary,
      fontWeight = FontWeight.SemiBold,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    Text(
      text = track.artist,
      style = MaterialTheme.typography.bodySmall,
      color = TextSecondary,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}
