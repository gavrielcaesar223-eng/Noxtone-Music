package com.example.data.player

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.model.PlayerState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

class BackgroundPlaybackService : Service() {

  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private var stateJob: Job? = null
  private var artJob: Job? = null
  private var mediaSession: MediaSession? = null
  private var cachedArtworkUrl: String? = null
  private var cachedArtworkBitmap: Bitmap? = null

  override fun onCreate() {
    super.onCreate()
    createNotificationChannel()
    mediaSession = MediaSession(this, "NoxtoneMediaSession").apply {
      setCallback(object : MediaSession.Callback() {
        override fun onPlay() {
          SharedPlaybackEngine.togglePlayPause()
        }

        override fun onPause() {
          SharedPlaybackEngine.togglePlayPause()
        }

        override fun onSkipToNext() {
          SharedPlaybackEngine.skipNext()
        }

        override fun onSkipToPrevious() {
          SharedPlaybackEngine.skipPrevious()
        }

        override fun onSeekTo(pos: Long) {
          SharedPlaybackEngine.seekTo(pos)
        }

        override fun onStop() {
          SharedPlaybackEngine.dismissPlayer()
          stopPlaybackService()
        }
      })
      isActive = true
    }

    stateJob = serviceScope.launch {
      SharedPlaybackEngine.state.collectLatest { state ->
        val track = state.currentTrack
        if (track == null) {
          stopPlaybackService()
          return@collectLatest
        }
        updateMediaSession(state)
        val notification = buildNotification(state, cachedArtworkBitmap)
        startOrUpdateForeground(notification)

        if (track.artworkUrl.isNotBlank() && track.artworkUrl != cachedArtworkUrl) {
          cachedArtworkUrl = track.artworkUrl
          loadArtworkAndRefresh(track.artworkUrl)
        }
      }
    }
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    when (intent?.action) {
      ACTION_PLAY_PAUSE -> SharedPlaybackEngine.togglePlayPause()
      ACTION_NEXT -> SharedPlaybackEngine.skipNext()
      ACTION_PREV -> SharedPlaybackEngine.skipPrevious()
      ACTION_STOP -> {
        SharedPlaybackEngine.dismissPlayer()
        stopPlaybackService()
      }
      else -> {
        val current = SharedPlaybackEngine.state.value
        if (current.currentTrack != null) {
          updateMediaSession(current)
          startOrUpdateForeground(buildNotification(current, cachedArtworkBitmap))
        } else {
          // Ensure foreground contract is satisfied if started briefly before state emits
          startOrUpdateForeground(buildPlaceholderNotification())
        }
      }
    }
    return START_NOT_STICKY
  }

  private fun startOrUpdateForeground(notification: Notification) {
    runCatching {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        startForeground(
          NOTIFICATION_ID,
          notification,
          ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
        )
      } else {
        startForeground(NOTIFICATION_ID, notification)
      }
    }
  }

  private fun updateMediaSession(state: PlayerState) {
    val track = state.currentTrack ?: return
    val session = mediaSession ?: return

    val metadataBuilder = MediaMetadata.Builder()
      .putString(MediaMetadata.METADATA_KEY_TITLE, track.title)
      .putString(MediaMetadata.METADATA_KEY_ARTIST, track.artist)
      .putString(MediaMetadata.METADATA_KEY_ALBUM, track.album.ifBlank { "Noxtone" })
      .putLong(MediaMetadata.METADATA_KEY_DURATION, state.durationMs.coerceAtLeast(1L))

    cachedArtworkBitmap?.let { bmp ->
      metadataBuilder.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, bmp)
    }
    session.setMetadata(metadataBuilder.build())

    val pbState = when {
      state.isBuffering -> PlaybackState.STATE_BUFFERING
      state.isPlaying -> PlaybackState.STATE_PLAYING
      else -> PlaybackState.STATE_PAUSED
    }
    val actions = PlaybackState.ACTION_PLAY or
      PlaybackState.ACTION_PAUSE or
      PlaybackState.ACTION_PLAY_PAUSE or
      PlaybackState.ACTION_SKIP_TO_NEXT or
      PlaybackState.ACTION_SKIP_TO_PREVIOUS or
      PlaybackState.ACTION_SEEK_TO or
      PlaybackState.ACTION_STOP

    session.setPlaybackState(
      PlaybackState.Builder()
        .setActions(actions)
        .setState(pbState, state.positionMs, if (state.isPlaying) 1.0f else 0f)
        .build()
    )
  }

  private fun buildNotification(state: PlayerState, artwork: Bitmap?): Notification {
    val track = state.currentTrack
    val openIntent = Intent(this, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val contentPendingIntent = PendingIntent.getActivity(
      this,
      10,
      openIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    val prevAction = Notification.Action.Builder(
      android.R.drawable.ic_media_previous,
      "Previous",
      serviceActionPendingIntent(ACTION_PREV, 11),
    ).build()

    val playPauseAction = Notification.Action.Builder(
      if (state.isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
      if (state.isPlaying) "Pause" else "Play",
      serviceActionPendingIntent(ACTION_PLAY_PAUSE, 12),
    ).build()

    val nextAction = Notification.Action.Builder(
      android.R.drawable.ic_media_next,
      "Next",
      serviceActionPendingIntent(ACTION_NEXT, 13),
    ).build()

    val closeAction = Notification.Action.Builder(
      android.R.drawable.ic_menu_close_clear_cancel,
      "Close",
      serviceActionPendingIntent(ACTION_STOP, 14),
    ).build()

    val style = Notification.MediaStyle()
      .setMediaSession(mediaSession?.sessionToken)
      .setShowActionsInCompactView(0, 1, 2)

    val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      Notification.Builder(this, CHANNEL_ID)
    } else {
      @Suppress("DEPRECATION")
      Notification.Builder(this)
    }

    builder
      .setSmallIcon(R.mipmap.ic_launcher)
      .setContentTitle(track?.title ?: "Noxtone")
      .setContentText(track?.artist ?: "Ready to play")
      .setSubText(if (state.isVideoMode) "Video mode" else "Playing in background")
      .setContentIntent(contentPendingIntent)
      .setDeleteIntent(serviceActionPendingIntent(ACTION_STOP, 15))
      .setVisibility(Notification.VISIBILITY_PUBLIC)
      .setOngoing(state.isPlaying)
      .setOnlyAlertOnce(true)
      .setStyle(style)
      .addAction(prevAction)
      .addAction(playPauseAction)
      .addAction(nextAction)
      .addAction(closeAction)

    if (artwork != null) {
      builder.setLargeIcon(artwork)
    }

    return builder.build()
  }

  private fun buildPlaceholderNotification(): Notification {
    val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      Notification.Builder(this, CHANNEL_ID)
    } else {
      @Suppress("DEPRECATION")
      Notification.Builder(this)
    }
    return builder
      .setSmallIcon(R.mipmap.ic_launcher)
      .setContentTitle("Noxtone")
      .setContentText("Preparing playback...")
      .setOnlyAlertOnce(true)
      .build()
  }

  private fun serviceActionPendingIntent(action: String, requestCode: Int): PendingIntent {
    val intent = Intent(this, BackgroundPlaybackService::class.java).apply {
      this.action = action
    }
    return PendingIntent.getService(
      this,
      requestCode,
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
  }

  private fun loadArtworkAndRefresh(url: String) {
    artJob?.cancel()
    artJob = serviceScope.launch {
      val bmp = withContext(Dispatchers.IO) {
        runCatching {
          val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 6000
            readTimeout = 6000
            doInput = true
          }
          conn.inputStream.use { BitmapFactory.decodeStream(it) }
        }.getOrNull()
      }
      if (bmp != null && url == cachedArtworkUrl) {
        cachedArtworkBitmap = bmp
        val current = SharedPlaybackEngine.state.value
        if (current.currentTrack != null) {
          updateMediaSession(current)
          val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
          nm.notify(NOTIFICATION_ID, buildNotification(current, bmp))
        }
      }
    }
  }

  private fun createNotificationChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val channel = NotificationChannel(
        CHANNEL_ID,
        "Media Playback",
        NotificationManager.IMPORTANCE_LOW,
      ).apply {
        description = "Controls for background music playback"
        setShowBadge(false)
      }
      val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
      nm.createNotificationChannel(channel)
    }
  }

  private fun stopPlaybackService() {
    runCatching {
      stopForeground(STOP_FOREGROUND_REMOVE)
    }
    stopSelf()
  }

  override fun onTaskRemoved(rootIntent: Intent?) {
    // Keep playing in background if actively playing; stop only if paused/idle.
    if (!SharedPlaybackEngine.state.value.isPlaying) {
      stopPlaybackService()
    }
  }

  override fun onDestroy() {
    stateJob?.cancel()
    artJob?.cancel()
    serviceScope.cancel()
    mediaSession?.isActive = false
    mediaSession?.release()
    mediaSession = null
    super.onDestroy()
  }

  override fun onBind(intent: Intent?): IBinder? = null

  companion object {
    private const val CHANNEL_ID = "noxtone_playback_channel"
    private const val NOTIFICATION_ID = 1001

    const val ACTION_PLAY_PAUSE = "com.example.action.PLAY_PAUSE"
    const val ACTION_NEXT = "com.example.action.NEXT"
    const val ACTION_PREV = "com.example.action.PREV"
    const val ACTION_STOP = "com.example.action.STOP"

    fun ensureStarted(context: Context) {
      val intent = Intent(context, BackgroundPlaybackService::class.java)
      runCatching {
        ContextCompat.startForegroundService(context, intent)
      }
    }

    fun stop(context: Context) {
      val intent = Intent(context, BackgroundPlaybackService::class.java).apply {
        action = ACTION_STOP
      }
      runCatching {
        context.startService(intent)
      }
    }
  }
}
