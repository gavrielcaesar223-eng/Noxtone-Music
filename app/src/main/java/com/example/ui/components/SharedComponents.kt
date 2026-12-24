package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.PlaylistAdd
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.MoodShelfItem
import com.example.data.model.PlayerState
import com.example.data.model.PlaylistDoc
import com.example.data.model.Track
import com.example.data.model.formatDuration
import com.example.ui.theme.AuroraCyan
import com.example.ui.theme.AuroraIndigo
import com.example.ui.theme.AuroraRose
import com.example.ui.theme.AuroraViolet
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianCardElevated
import com.example.ui.theme.ObsidianSurfaceVariant
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.SonoraAccentPalettes
import com.example.ui.theme.SonoraBrandGradient
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.accentPaletteFor
import kotlin.math.sin

@Composable
fun EqualizerBars(
  isPlaying: Boolean,
  barColor: Color = AuroraCyan,
  modifier: Modifier = Modifier,
) {
  val transition = rememberInfiniteTransition(label = "eq")
  val phase by transition.animateFloat(
    initialValue = 0f,
    targetValue = (Math.PI * 2).toFloat(),
    animationSpec = infiniteRepeatable(
      animation = tween(durationMillis = 1200, easing = LinearEasing),
      repeatMode = RepeatMode.Restart,
    ),
    label = "eqPhase",
  )

  Canvas(modifier = modifier.size(width = 18.dp, height = 16.dp)) {
    val barCount = 3
    val barW = size.width / (barCount * 2f - 1f)
    for (i in 0 until barCount) {
      val frac = if (isPlaying) {
        0.3f + 0.65f * ((sin(phase + i * 1.4f) + 1f) / 2f)
      } else {
        0.25f + (i % 2) * 0.25f
      }
      val h = size.height * frac
      drawRoundRect(
        color = barColor,
        topLeft = Offset(i * barW * 2f, size.height - h),
        size = Size(barW, h),
        cornerRadius = CornerRadius(barW / 2f, barW / 2f),
      )
    }
  }
}

@Composable
fun TrackRowItem(
  track: Track,
  isCurrentTrack: Boolean,
  isPlaying: Boolean,
  isLiked: Boolean,
  onClick: () -> Unit,
  onLikeClick: () -> Unit,
  onAddToPlaylistClick: () -> Unit,
  modifier: Modifier = Modifier,
  trailingContent: (@Composable () -> Unit)? = null,
) {
  val rowBg = if (isCurrentTrack) {
    AuroraIndigo.copy(alpha = 0.12f)
  } else {
    Color.Transparent
  }

  Row(
    modifier = modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(10.dp))
      .background(rowBg)
      .clickable(onClick = onClick)
      .padding(start = 8.dp, end = 4.dp, top = 7.dp, bottom = 7.dp)
      .testTag("track_row_${track.trackId}"),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(
      modifier = Modifier
        .size(48.dp)
        .clip(RoundedCornerShape(8.dp))
        .background(ObsidianSurfaceVariant),
      contentAlignment = Alignment.Center,
    ) {
      if (track.artworkUrl.isNotBlank()) {
        AsyncImage(
          model = track.artworkUrl,
          contentDescription = "${track.title} artwork",
          modifier = Modifier.fillMaxSize(),
          contentScale = ContentScale.Crop,
        )
      } else {
        Icon(
          imageVector = if (track.isVideo) Icons.Rounded.Videocam else Icons.Rounded.MusicNote,
          contentDescription = null,
          tint = TextSecondary,
          modifier = Modifier.size(20.dp),
        )
      }

      if (isCurrentTrack) {
        Box(
          modifier = Modifier
            .fillMaxSize()
            .background(ObsidianVoid.copy(alpha = 0.55f)),
          contentAlignment = Alignment.Center,
        ) {
          EqualizerBars(isPlaying = isPlaying, barColor = AuroraCyan)
        }
      }
    }

    Spacer(Modifier.width(14.dp))

    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = track.title,
        style = MaterialTheme.typography.titleMedium,
        color = if (isCurrentTrack) AuroraCyan else TextPrimary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Spacer(Modifier.height(2.dp))
      Text(
        text = track.artist,
        style = MaterialTheme.typography.bodySmall,
        color = TextSecondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }

    IconButton(
      onClick = onLikeClick,
      modifier = Modifier.testTag("like_button_${track.trackId}"),
    ) {
      Icon(
        imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
        contentDescription = if (isLiked) "Remove from liked" else "Save to liked",
        tint = if (isLiked) AuroraRose else TextTertiary,
        modifier = Modifier.size(19.dp),
      )
    }

    if (trailingContent != null) {
      trailingContent()
    } else {
      IconButton(
        onClick = onAddToPlaylistClick,
        modifier = Modifier.testTag("add_playlist_button_${track.trackId}"),
      ) {
        Icon(
          imageVector = Icons.Outlined.PlaylistAdd,
          contentDescription = "Add to playlist",
          tint = TextTertiary,
          modifier = Modifier.size(20.dp),
        )
      }
    }
  }
}

@Composable
fun VideoCardItem(
  track: Track,
  isLiked: Boolean,
  onPlayClick: () -> Unit,
  onArtistClick: () -> Unit,
  onLikeClick: () -> Unit,
  onAddToPlaylistClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(12.dp))
      .clickable(onClick = onPlayClick)
      .testTag("video_card_${track.trackId}"),
  ) {
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .aspectRatio(16f / 9f)
        .clip(RoundedCornerShape(12.dp))
        .background(ObsidianSurfaceVariant),
    ) {
      if (track.artworkUrl.isNotBlank()) {
        AsyncImage(
          model = track.artworkUrl,
          contentDescription = "${track.title} video thumbnail",
          modifier = Modifier.fillMaxSize(),
          contentScale = ContentScale.Crop,
        )
      }
      Box(
        modifier = Modifier
          .fillMaxSize()
          .background(
            Brush.verticalGradient(
              listOf(Color.Transparent, ObsidianVoid.copy(alpha = 0.42f))
            )
          ),
      )
      if (track.durationMs > 0) {
        Text(
          text = formatDuration(track.durationMs.toLong()),
          style = MaterialTheme.typography.labelSmall,
          color = TextPrimary,
          modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(8.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(ObsidianVoid.copy(alpha = 0.72f))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        )
      }
    }

    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(top = 10.dp, bottom = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(
        modifier = Modifier
          .weight(1f)
          .clickable(onClick = onArtistClick),
      ) {
        Text(
          text = track.title,
          style = MaterialTheme.typography.titleMedium,
          color = TextPrimary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Text(
          text = track.artist,
          style = MaterialTheme.typography.bodySmall,
          color = TextSecondary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      IconButton(onClick = onLikeClick) {
        Icon(
          imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
          contentDescription = if (isLiked) "Unlike video" else "Like video",
          tint = if (isLiked) AuroraRose else TextTertiary,
          modifier = Modifier.size(19.dp),
        )
      }
      IconButton(onClick = onAddToPlaylistClick) {
        Icon(
          imageVector = Icons.Outlined.PlaylistAdd,
          contentDescription = "Save video to playlist",
          tint = TextTertiary,
          modifier = Modifier.size(20.dp),
        )
      }
    }
  }
}

@Composable
fun MoodBannerCard(
  item: MoodShelfItem,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val imageRes = when (item.drawableResName) {
    "focus" -> R.drawable.img_mood_focus_1798075460593
    "night" -> R.drawable.img_mood_night_1798075459628
    else -> R.drawable.img_mood_energy_1798075460794
  }

  Box(
    modifier = modifier
      .width(210.dp)
      .height(132.dp)
      .clip(RoundedCornerShape(20.dp))
      .border(1.dp, ObsidianBorder.copy(alpha = 0.6f), RoundedCornerShape(20.dp))
      .clickable(onClick = onClick)
      .testTag("mood_card_${item.id}"),
  ) {
    Image(
      painter = painterResource(id = imageRes),
      contentDescription = item.title,
      modifier = Modifier.fillMaxSize(),
      contentScale = ContentScale.Crop,
    )
    Box(
      modifier = Modifier
        .fillMaxSize()
        .background(
          Brush.verticalGradient(
            listOf(Color.Transparent, ObsidianVoid.copy(alpha = 0.85f))
          )
        ),
    )
    Column(
      modifier = Modifier
        .align(Alignment.BottomStart)
        .padding(14.dp),
    ) {
      Text(
        text = item.title,
        style = MaterialTheme.typography.titleLarge,
        color = TextPrimary,
      )
      Text(
        text = item.subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = TextSecondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
fun PlaylistCoverArt(
  coverUrl: String,
  accentIndex: Int,
  size: Dp = 56.dp,
  cornerRadius: Dp = 12.dp,
  modifier: Modifier = Modifier,
) {
  Box(
    modifier = modifier
      .size(size)
      .clip(RoundedCornerShape(cornerRadius))
      .background(accentPaletteFor(accentIndex).brush),
    contentAlignment = Alignment.Center,
  ) {
    if (coverUrl.isNotBlank()) {
      AsyncImage(
        model = coverUrl,
        contentDescription = "Playlist cover",
        modifier = Modifier.fillMaxSize(),
        contentScale = ContentScale.Crop,
      )
    } else {
      Icon(
        imageVector = Icons.Rounded.QueueMusic,
        contentDescription = null,
        tint = Color.White.copy(alpha = 0.9f),
        modifier = Modifier.size(size * 0.44f),
      )
    }
  }
}

@Composable
fun MiniPlayerBar(
  playerState: PlayerState,
  isLiked: Boolean,
  activeDeviceLabel: String = "",
  isControllingRemote: Boolean = false,
  onExpandClick: () -> Unit,
  onPlayPauseClick: () -> Unit,
  onNextClick: () -> Unit,
  onLikeClick: () -> Unit,
  onDevicesClick: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val track = playerState.currentTrack ?: return
  val progress = if (playerState.durationMs > 0) {
    (playerState.positionMs.toFloat() / playerState.durationMs.toFloat()).coerceIn(0f, 1f)
  } else 0f

  Surface(
    color = Color.Transparent,
    shape = RoundedCornerShape(14.dp),
    shadowElevation = 0.dp,
    modifier = modifier
      .fillMaxWidth()
      .padding(horizontal = 12.dp)
      .clip(RoundedCornerShape(14.dp))
      .background(
        Brush.horizontalGradient(
          listOf(ObsidianCardElevated.copy(alpha = 0.96f), ObsidianCard.copy(alpha = 0.96f))
        )
      )
      .clickable(onClick = onExpandClick)
      .testTag("mini_player_bar"),
  ) {
    Column {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Box(
          modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(ObsidianSurfaceVariant),
          contentAlignment = Alignment.Center,
        ) {
          if (track.artworkUrl.isNotBlank()) {
            AsyncImage(
              model = track.artworkUrl,
              contentDescription = track.title,
              modifier = Modifier.fillMaxSize(),
              contentScale = ContentScale.Crop,
            )
          } else {
            Icon(
              imageVector = if (playerState.isVideoMode) Icons.Rounded.Videocam else Icons.Rounded.MusicNote,
              contentDescription = null,
              tint = AuroraCyan,
            )
          }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = track.title,
            style = MaterialTheme.typography.titleMedium,
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = when {
              isControllingRemote && activeDeviceLabel.isNotBlank() -> "Playing on $activeDeviceLabel"
              playerState.isBuffering -> "Buffering stream..."
              else -> track.artist
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (isControllingRemote || playerState.isBuffering) AuroraCyan else TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        IconButton(
          onClick = onDevicesClick,
          modifier = Modifier.testTag("mini_player_devices"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Devices,
            contentDescription = "Devices and audio output",
            tint = if (isControllingRemote) AuroraCyan else TextSecondary,
            modifier = Modifier.size(20.dp),
          )
        }
        IconButton(
          onClick = onLikeClick,
          modifier = Modifier.testTag("mini_player_like"),
        ) {
          Icon(
            imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
            contentDescription = if (isLiked) "Unlike" else "Like",
            tint = if (isLiked) AuroraRose else TextSecondary,
            modifier = Modifier.size(20.dp),
          )
        }
        IconButton(
          onClick = onPlayPauseClick,
          modifier = Modifier.testTag("mini_player_play_pause"),
        ) {
          if (playerState.isBuffering) {
            CircularProgressIndicator(
              modifier = Modifier.size(20.dp),
              color = AuroraCyan,
              strokeWidth = 2.dp,
            )
          } else {
            Icon(
              imageVector = if (playerState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
              contentDescription = if (playerState.isPlaying) "Pause" else "Play",
              tint = TextPrimary,
              modifier = Modifier.size(26.dp),
            )
          }
        }
        IconButton(
          onClick = onNextClick,
          modifier = Modifier.testTag("mini_player_next"),
        ) {
          Icon(
            imageVector = Icons.Rounded.SkipNext,
            contentDescription = "Next track",
            tint = TextPrimary,
            modifier = Modifier.size(24.dp),
          )
        }
      }
      // Subtle gradient progress hairline
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .height(2.5.dp)
          .background(Color.White.copy(alpha = 0.08f)),
      ) {
        Box(
          modifier = Modifier
            .fillMaxWidth(progress)
            .fillMaxHeight()
            .background(SonoraBrandGradient),
        )
      }
    }
  }
}

@Composable
fun SectionHeader(
  title: String,
  actionLabel: String? = null,
  onActionClick: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  Row(
    modifier = modifier
      .fillMaxWidth()
      .padding(horizontal = 18.dp, vertical = 6.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = title,
      style = MaterialTheme.typography.headlineMedium,
      color = TextPrimary,
    )
    if (actionLabel != null && onActionClick != null) {
      TextButton(onClick = onActionClick) {
        Text(
          text = actionLabel,
          style = MaterialTheme.typography.labelLarge,
          color = AuroraCyan,
        )
      }
    }
  }
}

@Composable
fun EmptyStatePanel(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  title: String,
  subtitle: String,
  actionLabel: String? = null,
  onActionClick: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier
      .fillMaxWidth()
      .padding(horizontal = 32.dp, vertical = 48.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Box(
      modifier = Modifier
        .size(68.dp)
        .clip(CircleShape)
        .background(ObsidianCardElevated)
        .border(1.dp, ObsidianBorder, CircleShape),
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = AuroraCyan,
        modifier = Modifier.size(30.dp),
      )
    }
    Spacer(Modifier.height(16.dp))
    Text(
      text = title,
      style = MaterialTheme.typography.titleLarge,
      color = TextPrimary,
    )
    Spacer(Modifier.height(6.dp))
    Text(
      text = subtitle,
      style = MaterialTheme.typography.bodyMedium,
      color = TextSecondary,
    )
    if (actionLabel != null && onActionClick != null) {
      Spacer(Modifier.height(18.dp))
      Button(
        onClick = onActionClick,
        colors = ButtonDefaults.buttonColors(
          containerColor = AuroraCyan,
          contentColor = ObsidianVoid,
        ),
        shape = RoundedCornerShape(24.dp),
      ) {
        Text(actionLabel, style = MaterialTheme.typography.labelLarge)
      }
    }
  }
}

@Composable
fun CreatePlaylistDialog(
  initialTitle: String = "",
  initialDescription: String = "",
  dialogTitle: String = "New playlist",
  confirmLabel: String = "Create",
  onDismiss: () -> Unit,
  onConfirm: (title: String, description: String, accentIndex: Int) -> Unit,
) {
  var title by remember { mutableStateOf(initialTitle) }
  var description by remember { mutableStateOf(initialDescription) }
  var accentIndex by remember { mutableIntStateOf(0) }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = ObsidianCardElevated,
    title = {
      Text(dialogTitle, style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
          value = title,
          onValueChange = { title = it.take(80) },
          label = { Text("Playlist name") },
          singleLine = true,
          colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = AuroraCyan,
            unfocusedBorderColor = ObsidianBorder,
            focusedTextColor = TextPrimary,
            unfocusedTextColor = TextPrimary,
            focusedLabelColor = AuroraCyan,
            unfocusedLabelColor = TextSecondary,
          ),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("playlist_title_input"),
        )
        OutlinedTextField(
          value = description,
          onValueChange = { description = it.take(200) },
          label = { Text("Description (optional)") },
          maxLines = 2,
          colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = AuroraCyan,
            unfocusedBorderColor = ObsidianBorder,
            focusedTextColor = TextPrimary,
            unfocusedTextColor = TextPrimary,
            focusedLabelColor = AuroraCyan,
            unfocusedLabelColor = TextSecondary,
          ),
          modifier = Modifier.fillMaxWidth(),
        )
        Text(
          text = "Cover gradient",
          style = MaterialTheme.typography.labelMedium,
          color = TextSecondary,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          SonoraAccentPalettes.forEachIndexed { idx, palette ->
            Box(
              modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(palette.brush)
                .then(
                  if (idx == accentIndex) Modifier.border(2.5.dp, AuroraCyan, CircleShape)
                  else Modifier
                )
                .clickable { accentIndex = idx },
            )
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = { if (title.isNotBlank()) onConfirm(title.trim(), description.trim(), accentIndex) },
        enabled = title.isNotBlank(),
        colors = ButtonDefaults.buttonColors(containerColor = AuroraCyan, contentColor = ObsidianVoid),
        modifier = Modifier.testTag("confirm_playlist_button"),
      ) {
        Text(confirmLabel)
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancel", color = TextSecondary)
      }
    },
  )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistPickerSheet(
  track: Track,
  playlists: List<PlaylistDoc>,
  onDismiss: () -> Unit,
  onSelectPlaylist: (PlaylistDoc) -> Unit,
  onCreateNewAndAdd: (title: String, desc: String, accentIndex: Int) -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var showCreateDialog by remember { mutableStateOf(false) }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = ObsidianCard,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 20.dp)
        .padding(bottom = 28.dp),
    ) {
      Text(
        text = "Add to playlist",
        style = MaterialTheme.typography.headlineMedium,
        color = TextPrimary,
      )
      Spacer(Modifier.height(4.dp))
      Text(
        text = "${track.title} · ${track.artist}",
        style = MaterialTheme.typography.bodySmall,
        color = TextSecondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Spacer(Modifier.height(16.dp))

      Row(
        modifier = Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(14.dp))
          .background(ObsidianCardElevated)
          .clickable { showCreateDialog = true }
          .padding(12.dp)
          .testTag("sheet_create_playlist_row"),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Box(
          modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(SonoraBrandGradient),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Rounded.Add,
            contentDescription = null,
            tint = ObsidianVoid,
          )
        }
        Spacer(Modifier.width(12.dp))
        Text(
          text = "Create new playlist",
          style = MaterialTheme.typography.titleMedium,
          color = TextPrimary,
        )
      }

      Spacer(Modifier.height(12.dp))

      if (playlists.isEmpty()) {
        Text(
          text = "No playlists yet. Create one above to organize your music and videos.",
          style = MaterialTheme.typography.bodySmall,
          color = TextTertiary,
          modifier = Modifier.padding(vertical = 12.dp),
        )
      } else {
        LazyColumn(
          verticalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier.height((playlists.size * 68).coerceAtMost(280).dp),
        ) {
          items(playlists, key = { it.id }) { pl ->
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable { onSelectPlaylist(pl) }
                .padding(8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              PlaylistCoverArt(
                coverUrl = pl.coverUrl,
                accentIndex = pl.accentIndex.toInt(),
                size = 44.dp,
                cornerRadius = 10.dp,
              )
              Spacer(Modifier.width(12.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = pl.title,
                  style = MaterialTheme.typography.titleMedium,
                  color = TextPrimary,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text = "${pl.trackCount} tracks",
                  style = MaterialTheme.typography.bodySmall,
                  color = TextSecondary,
                )
              }
            }
          }
        }
      }
    }
  }

  if (showCreateDialog) {
    CreatePlaylistDialog(
      onDismiss = { showCreateDialog = false },
      onConfirm = { title, desc, accent ->
        showCreateDialog = false
        onCreateNewAndAdd(title, desc, accent)
        onDismiss()
      },
    )
  }
}
