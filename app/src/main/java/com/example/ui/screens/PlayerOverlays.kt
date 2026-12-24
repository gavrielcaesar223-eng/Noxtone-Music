package com.example.ui.screens

import android.net.Uri
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.PlaylistAdd
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.example.data.model.PlayerState
import com.example.data.model.RepeatMode
import com.example.data.model.Track
import com.example.data.model.formatDuration
import com.example.ui.theme.AuroraCyan
import com.example.ui.theme.AuroraIndigo
import com.example.ui.theme.AuroraRose
import com.example.ui.theme.AuroraViolet
import com.example.ui.theme.ErrorCoral
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianCardElevated
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.SonoraPlayButtonGradient
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.accentPaletteFor
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.abs
import kotlin.math.sin

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingScreen(
  playerState: PlayerState,
  isLiked: Boolean,
  activeDeviceLabel: String = "",
  isControllingRemote: Boolean = false,
  onCollapse: () -> Unit,
  onTogglePlayPause: () -> Unit,
  onSeekTo: (Long) -> Unit,
  onSkipNext: () -> Unit,
  onSkipPrevious: () -> Unit,
  onToggleShuffle: () -> Unit,
  onCycleRepeat: () -> Unit,
  onToggleVideoMode: (Boolean) -> Unit,
  onVideoProgress: (posMs: Long, durMs: Long, isPlaying: Boolean) -> Unit,
  onVideoCompleted: () -> Unit,
  onLikeClick: () -> Unit,
  onAddToPlaylistClick: () -> Unit,
  onDevicesClick: () -> Unit = {},
  onArtistClick: (Track) -> Unit,
  onSelectQueueTrack: (Track) -> Unit,
) {
  BackHandler(onBack = onCollapse)
  val track = playerState.currentTrack ?: return
  var showQueueSheet by remember { mutableStateOf(false) }

  val palette = accentPaletteFor(track.artist.hashCode())
  val canSwitchToVideo = playerState.pairedVideoTrack != null || track.isVideo
  val videoUrl = (playerState.pairedVideoTrack?.previewUrl ?: track.previewUrl)

  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(
        Brush.verticalGradient(
          colors = listOf(
            palette.start.copy(alpha = 0.72f),
            Color(0xFF121524),
            ObsidianVoid,
          )
        )
      ),
  ) {
    Column(
      modifier = Modifier
        .fillMaxSize()
        .windowInsetsPadding(WindowInsets.safeDrawing)
        .widthIn(max = 560.dp)
        .align(Alignment.Center)
        .padding(horizontal = 24.dp, vertical = 10.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.SpaceBetween,
    ) {
      // Top bar with collapse + Song/Video segmented switcher
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(
          onClick = onCollapse,
          modifier = Modifier.testTag("player_collapse_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.KeyboardArrowDown,
            contentDescription = "Minimize player",
            tint = TextPrimary,
            modifier = Modifier.size(30.dp),
          )
        }

        // YouTube Music-style Song / Video toggle pill
        Surface(
          color = ObsidianVoid.copy(alpha = 0.55f),
          shape = RoundedCornerShape(24.dp),
          modifier = Modifier.border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(24.dp)),
        ) {
          Row(modifier = Modifier.padding(3.dp)) {
            ModeSwitchPill(
              label = "Song",
              icon = Icons.Rounded.GraphicEq,
              selected = !playerState.isVideoMode,
              onClick = { onToggleVideoMode(false) },
            )
            ModeSwitchPill(
              label = "Video",
              icon = Icons.Rounded.Videocam,
              selected = playerState.isVideoMode,
              enabled = canSwitchToVideo,
              onClick = { onToggleVideoMode(true) },
            )
          }
        }

        IconButton(
          onClick = { showQueueSheet = true },
          modifier = Modifier.testTag("player_queue_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.QueueMusic,
            contentDescription = "Up next queue",
            tint = TextPrimary,
          )
        }
      }

      // Visual Center: Square album art OR real streaming VideoView
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .padding(vertical = 12.dp),
        contentAlignment = Alignment.Center,
      ) {
        if (playerState.isVideoMode && videoUrl.isNotBlank()) {
          MusicVideoPlayerBox(
            videoUrl = videoUrl,
            isPlaying = playerState.isPlaying,
            seekTargetMs = playerState.positionMs,
            onProgress = onVideoProgress,
            onCompleted = onVideoCompleted,
            onTogglePlay = onTogglePlayPause,
          )
        } else {
          Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
              modifier = Modifier
                .fillMaxWidth(0.86f)
                .aspectRatio(1f)
                .shadow(28.dp, RoundedCornerShape(26.dp), ambientColor = palette.start)
                .clip(RoundedCornerShape(26.dp))
                .background(ObsidianCardElevated)
                .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(26.dp)),
            ) {
              AsyncImage(
                model = track.artworkUrl,
                contentDescription = "${track.title} album art",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
              )
            }
            Spacer(Modifier.height(18.dp))
            MinimalWaveformVisualizer(isPlaying = playerState.isPlaying)
          }
        }
      }

      // Bottom controls block
      Column(modifier = Modifier.fillMaxWidth()) {
        if (playerState.playbackError != null) {
          Surface(
            color = ErrorCoral.copy(alpha = 0.16f),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
              .fillMaxWidth()
              .padding(bottom = 10.dp),
          ) {
            Text(
              text = playerState.playbackError,
              style = MaterialTheme.typography.bodySmall,
              color = TextPrimary,
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(
            modifier = Modifier
              .weight(1f)
              .clickable { onArtistClick(track) },
          ) {
            Text(
              text = track.title,
              style = MaterialTheme.typography.headlineLarge,
              color = TextPrimary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
              text = track.artist,
              style = MaterialTheme.typography.titleMedium,
              color = TextSecondary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          IconButton(
            onClick = onLikeClick,
            modifier = Modifier.testTag("player_like_button"),
          ) {
            Icon(
              imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
              contentDescription = if (isLiked) "Unlike" else "Like",
              tint = if (isLiked) AuroraRose else TextSecondary,
              modifier = Modifier.size(26.dp),
            )
          }
          IconButton(
            onClick = onAddToPlaylistClick,
            modifier = Modifier.testTag("player_add_playlist_button"),
          ) {
            Icon(
              imageVector = Icons.Outlined.PlaylistAdd,
              contentDescription = "Add to playlist",
              tint = TextSecondary,
              modifier = Modifier.size(26.dp),
            )
          }
        }

        Spacer(Modifier.height(10.dp))

        val duration = playerState.durationMs.coerceAtLeast(1L)
        val fraction = (playerState.positionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
        Slider(
          value = fraction,
          onValueChange = { onSeekTo((it * duration).toLong()) },
          colors = SliderDefaults.colors(
            thumbColor = AuroraCyan,
            activeTrackColor = AuroraCyan,
            inactiveTrackColor = Color.White.copy(alpha = 0.18f),
          ),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("player_seek_slider"),
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = formatDuration(playerState.positionMs),
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
          )
          Text(
            text = "Preview · ${formatDuration(duration)}",
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
          )
        }

        Spacer(Modifier.height(12.dp))

        // Transport controls
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          IconButton(
            onClick = onToggleShuffle,
            modifier = Modifier.testTag("player_shuffle_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Shuffle,
              contentDescription = "Shuffle",
              tint = if (playerState.shuffleEnabled) AuroraCyan else TextSecondary,
              modifier = Modifier.size(24.dp),
            )
          }

          IconButton(
            onClick = onSkipPrevious,
            modifier = Modifier.testTag("player_previous_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.SkipPrevious,
              contentDescription = "Previous",
              tint = TextPrimary,
              modifier = Modifier.size(34.dp),
            )
          }

          Box(
            modifier = Modifier
              .size(68.dp)
              .clip(CircleShape)
              .background(SonoraPlayButtonGradient)
              .clickable(onClick = onTogglePlayPause)
              .testTag("player_play_pause_button"),
            contentAlignment = Alignment.Center,
          ) {
            if (playerState.isBuffering) {
              CircularProgressIndicator(
                modifier = Modifier.size(26.dp),
                color = ObsidianVoid,
                strokeWidth = 2.6.dp,
              )
            } else {
              Icon(
                imageVector = if (playerState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (playerState.isPlaying) "Pause" else "Play",
                tint = ObsidianVoid,
                modifier = Modifier.size(36.dp),
              )
            }
          }

          IconButton(
            onClick = onSkipNext,
            modifier = Modifier.testTag("player_next_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.SkipNext,
              contentDescription = "Next",
              tint = TextPrimary,
              modifier = Modifier.size(34.dp),
            )
          }

          IconButton(
            onClick = onCycleRepeat,
            modifier = Modifier.testTag("player_repeat_button"),
          ) {
            Icon(
              imageVector = if (playerState.repeatMode == RepeatMode.ONE) {
                Icons.Rounded.RepeatOne
              } else {
                Icons.Rounded.Repeat
              },
              contentDescription = "Repeat mode",
              tint = if (playerState.repeatMode != RepeatMode.OFF) AuroraCyan else TextSecondary,
              modifier = Modifier.size(24.dp),
            )
          }
        }

        Spacer(Modifier.height(6.dp))

        // Spotify Connect-style minimalist device picker trigger
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onDevicesClick)
            .padding(horizontal = 8.dp, vertical = 12.dp)
            .testTag("player_devices_button"),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.Center,
        ) {
          Icon(
            imageVector = Icons.Rounded.Devices,
            contentDescription = "Devices and audio output",
            tint = if (isControllingRemote) AuroraCyan else TextSecondary,
            modifier = Modifier.size(18.dp),
          )
          Spacer(Modifier.width(8.dp))
          Text(
            text = when {
              isControllingRemote && activeDeviceLabel.isNotBlank() -> "Listening on $activeDeviceLabel"
              activeDeviceLabel.isNotBlank() -> activeDeviceLabel
              else -> "Devices"
            },
            style = MaterialTheme.typography.labelLarge,
            color = if (isControllingRemote) AuroraCyan else TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }

  if (showQueueSheet) {
    ModalBottomSheet(
      onDismissRequest = { showQueueSheet = false },
      sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
      containerColor = ObsidianCard,
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 18.dp)
          .padding(bottom = 28.dp),
      ) {
        Text(
          text = "Up next",
          style = MaterialTheme.typography.headlineMedium,
          color = TextPrimary,
        )
        Spacer(Modifier.height(12.dp))
        LazyColumn(
          modifier = Modifier.height((playerState.queue.size * 64).coerceAtMost(360).dp),
        ) {
          itemsIndexed(playerState.queue, key = { idx, t -> "${idx}_${t.trackId}" }) { idx, qTrack ->
            val active = idx == playerState.queueIndex
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(if (active) AuroraIndigo.copy(alpha = 0.2f) else Color.Transparent)
                .clickable {
                  onSelectQueueTrack(qTrack)
                  showQueueSheet = false
                }
                .padding(8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              AsyncImage(
                model = qTrack.artworkUrl,
                contentDescription = qTrack.title,
                modifier = Modifier
                  .size(44.dp)
                  .clip(RoundedCornerShape(8.dp)),
                contentScale = ContentScale.Crop,
              )
              Spacer(Modifier.width(12.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = qTrack.title,
                  style = MaterialTheme.typography.titleMedium,
                  color = if (active) AuroraCyan else TextPrimary,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text = qTrack.artist,
                  style = MaterialTheme.typography.bodySmall,
                  color = TextSecondary,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun ModeSwitchPill(
  label: String,
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  selected: Boolean,
  enabled: Boolean = true,
  onClick: () -> Unit,
) {
  Row(
    modifier = Modifier
      .clip(RoundedCornerShape(20.dp))
      .background(if (selected) AuroraCyan else Color.Transparent)
      .clickable(enabled = enabled, onClick = onClick)
      .padding(horizontal = 12.dp, vertical = 7.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = when {
        selected -> ObsidianVoid
        enabled -> TextPrimary
        else -> TextSecondary.copy(alpha = 0.4f)
      },
      modifier = Modifier.size(15.dp),
    )
    Spacer(Modifier.width(5.dp))
    Text(
      text = label,
      style = MaterialTheme.typography.labelMedium,
      fontWeight = FontWeight.SemiBold,
      color = when {
        selected -> ObsidianVoid
        enabled -> TextPrimary
        else -> TextSecondary.copy(alpha = 0.4f)
      },
    )
  }
}

@Composable
private fun MinimalWaveformVisualizer(isPlaying: Boolean) {
  val transition = rememberInfiniteTransition(label = "wave")
  val phase by transition.animateFloat(
    initialValue = 0f,
    targetValue = (Math.PI * 2).toFloat(),
    animationSpec = infiniteRepeatable(
      animation = tween(1600, easing = LinearEasing),
      repeatMode = androidx.compose.animation.core.RepeatMode.Restart,
    ),
    label = "wavePhase",
  )

  Canvas(
    modifier = Modifier
      .fillMaxWidth(0.75f)
      .height(26.dp),
  ) {
    val barCount = 24
    val step = size.width / barCount
    val barW = step * 0.48f
    for (i in 0 until barCount) {
      val baseEnv = 1f - abs(i - barCount / 2f) / (barCount / 2f)
      val wave = if (isPlaying) {
        0.25f + 0.75f * ((sin(phase + i * 0.55f) + 1f) / 2f)
      } else {
        0.22f
      }
      val h = (size.height * (0.2f + 0.8f * baseEnv * wave)).coerceAtLeast(4f)
      drawRoundRect(
        brush = Brush.verticalGradient(listOf(AuroraCyan, AuroraViolet)),
        topLeft = Offset(i * step + (step - barW) / 2f, (size.height - h) / 2f),
        size = Size(barW, h),
        cornerRadius = CornerRadius(barW / 2f, barW / 2f),
      )
    }
  }
}

@Composable
private fun MusicVideoPlayerBox(
  videoUrl: String,
  isPlaying: Boolean,
  seekTargetMs: Long,
  onProgress: (Long, Long, Boolean) -> Unit,
  onCompleted: () -> Unit,
  onTogglePlay: () -> Unit,
) {
  var videoViewRef by remember { mutableStateOf<VideoView?>(null) }
  var isBuffering by remember { mutableStateOf(true) }
  var lastReportedSeek by remember { mutableStateOf(0L) }

  LaunchedEffect(isPlaying, videoViewRef) {
    val vv = videoViewRef ?: return@LaunchedEffect
    runCatching {
      if (isPlaying && !vv.isPlaying) vv.start()
      else if (!isPlaying && vv.isPlaying) vv.pause()
    }
  }

  LaunchedEffect(seekTargetMs, videoViewRef) {
    val vv = videoViewRef ?: return@LaunchedEffect
    if (abs(seekTargetMs - lastReportedSeek) > 1500L) {
      runCatching { vv.seekTo(seekTargetMs.toInt()) }
    }
  }

  LaunchedEffect(videoViewRef) {
    val vv = videoViewRef ?: return@LaunchedEffect
    while (isActive) {
      val pos = runCatching { vv.currentPosition.toLong() }.getOrDefault(0L)
      val dur = runCatching { vv.duration.toLong() }.getOrDefault(30_000L).coerceAtLeast(1L)
      val playing = runCatching { vv.isPlaying }.getOrDefault(false)
      if (dur > 100L) {
        lastReportedSeek = pos
        onProgress(pos, dur, playing)
      }
      delay(300L)
    }
  }

  DisposableEffect(Unit) {
    onDispose {
      runCatching { videoViewRef?.stopPlayback() }
      videoViewRef = null
    }
  }

  Box(
    modifier = Modifier
      .fillMaxWidth()
      .aspectRatio(16f / 9f)
      .clip(RoundedCornerShape(20.dp))
      .background(Color.Black)
      .border(1.dp, ObsidianBorder, RoundedCornerShape(20.dp))
      .clickable(onClick = onTogglePlay),
    contentAlignment = Alignment.Center,
  ) {
    AndroidView(
      factory = { context ->
        VideoView(context).apply {
          setOnPreparedListener { mp ->
            isBuffering = false
            mp.isLooping = false
            start()
          }
          setOnCompletionListener {
            onCompleted()
          }
          setOnErrorListener { _, _, _ ->
            isBuffering = false
            true
          }
          setVideoURI(Uri.parse(videoUrl))
          videoViewRef = this
        }
      },
      update = { vv ->
        if (vv.tag != videoUrl) {
          vv.tag = videoUrl
          isBuffering = true
          vv.setVideoURI(Uri.parse(videoUrl))
        }
      },
      modifier = Modifier.fillMaxSize(),
    )

    if (isBuffering) {
      CircularProgressIndicator(color = AuroraCyan, strokeWidth = 2.5.dp)
    }
  }
}
