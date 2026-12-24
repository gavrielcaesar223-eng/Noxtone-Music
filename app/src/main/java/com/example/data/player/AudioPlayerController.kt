package com.example.data.player

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.PowerManager
import com.example.data.model.PlayerState
import com.example.data.model.RepeatMode
import com.example.data.model.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Process-wide audio playback engine shared between the UI ViewModel and
 * BackgroundPlaybackService so audio continues seamlessly when the app is
 * backgrounded or the screen turns off.
 */
object SharedPlaybackEngine {
  private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

  private val _state = MutableStateFlow(PlayerState())
  val state: StateFlow<PlayerState> = _state.asStateFlow()

  private var appContext: Context? = null
  private var onTrackStartedListener: ((Track) -> Unit)? = null
  private var mediaPlayer: MediaPlayer? = null
  private var progressJob: Job? = null
  private var isPrepared = false

  fun attach(context: Context, onTrackStarted: (Track) -> Unit) {
    appContext = context.applicationContext
    onTrackStartedListener = onTrackStarted
  }

  fun detachListener() {
    onTrackStartedListener = null
  }

  fun playTrack(
    track: Track,
    queue: List<Track> = listOf(track),
    preferVideo: Boolean = track.isVideo,
    expand: Boolean = preferVideo,
  ) {
    val cleanQueue = if (queue.isEmpty()) listOf(track) else queue
    val idx = cleanQueue.indexOfFirst { it.trackId == track.trackId }.takeIf { it >= 0 } ?: 0

    _state.update {
      it.copy(
        currentTrack = track,
        queue = cleanQueue,
        queueIndex = idx,
        isPlaying = false,
        isBuffering = !preferVideo,
        positionMs = 0L,
        durationMs = 30_000L,
        isVideoMode = preferVideo,
        pairedVideoTrack = if (track.isVideo) track else null,
        isExpanded = expand || it.isExpanded,
        playbackError = null,
      )
    }

    onTrackStartedListener?.invoke(track)

    // Start foreground service so playback & notification controls persist in background
    appContext?.let { BackgroundPlaybackService.ensureStarted(it) }

    if (preferVideo) {
      releaseMediaPlayer()
      _state.update { it.copy(isPlaying = true, isBuffering = false) }
    } else {
      startAudioStream(track.previewUrl)
    }
  }

  fun setPairedVideoTrack(video: Track?) {
    _state.update { current ->
      if (current.currentTrack == null) current
      else current.copy(pairedVideoTrack = video)
    }
  }

  fun setVideoMode(enabled: Boolean) {
    val current = _state.value
    val track = current.currentTrack ?: return
    if (current.isVideoMode == enabled) return

    if (enabled) {
      val videoTarget = current.pairedVideoTrack ?: if (track.isVideo) track else null
      if (videoTarget == null) {
        _state.update { it.copy(playbackError = "No music video preview available for this track") }
        return
      }
      releaseMediaPlayer()
      _state.update {
        it.copy(
          isVideoMode = true,
          isPlaying = true,
          isBuffering = false,
          playbackError = null,
        )
      }
    } else {
      _state.update {
        it.copy(
          isVideoMode = false,
          isBuffering = true,
          positionMs = 0L,
          playbackError = null,
        )
      }
      startAudioStream(track.previewUrl)
    }
  }

  fun togglePlayPause() {
    val current = _state.value
    val track = current.currentTrack ?: return

    if (current.isVideoMode) {
      _state.update { it.copy(isPlaying = !it.isPlaying) }
      return
    }

    val mp = mediaPlayer
    if (mp == null || !isPrepared) {
      startAudioStream(track.previewUrl)
      return
    }

    runCatching {
      if (mp.isPlaying) {
        mp.pause()
        _state.update { it.copy(isPlaying = false) }
      } else {
        mp.start()
        _state.update { it.copy(isPlaying = true, playbackError = null) }
        appContext?.let { BackgroundPlaybackService.ensureStarted(it) }
        startProgressTicker()
      }
    }.onFailure {
      startAudioStream(track.previewUrl)
    }
  }

  fun pauseLocal() {
    val current = _state.value
    if (current.isVideoMode) {
      _state.update { it.copy(isPlaying = false) }
      return
    }
    runCatching {
      if (isPrepared && mediaPlayer?.isPlaying == true) {
        mediaPlayer?.pause()
      }
    }
    _state.update { it.copy(isPlaying = false) }
  }

  fun seekTo(positionMs: Long) {
    val clamped = positionMs.coerceIn(0L, _state.value.durationMs.coerceAtLeast(1L))
    _state.update { it.copy(positionMs = clamped) }
    if (!_state.value.isVideoMode && isPrepared) {
      runCatching { mediaPlayer?.seekTo(clamped.toInt()) }
    }
  }

  fun updateVideoProgress(positionMs: Long, durationMs: Long, isPlaying: Boolean) {
    _state.update {
      it.copy(
        positionMs = positionMs.coerceAtLeast(0L),
        durationMs = durationMs.coerceAtLeast(1L),
        isPlaying = isPlaying,
        isBuffering = false,
      )
    }
  }

  fun onVideoCompleted() {
    if (_state.value.repeatMode == RepeatMode.ONE) {
      _state.update { it.copy(positionMs = 0L, isPlaying = true) }
    } else {
      skipNext()
    }
  }

  fun skipNext() {
    val current = _state.value
    val queue = current.queue
    if (queue.isEmpty()) return

    val nextIndex = when {
      current.shuffleEnabled && queue.size > 1 -> {
        val candidates = queue.indices.filter { it != current.queueIndex }
        candidates.random()
      }
      current.queueIndex + 1 < queue.size -> current.queueIndex + 1
      current.repeatMode == RepeatMode.ALL -> 0
      else -> {
        _state.update { it.copy(isPlaying = false, positionMs = 0L) }
        return
      }
    }
    val nextTrack = queue[nextIndex]
    playTrack(nextTrack, queue = queue, preferVideo = nextTrack.isVideo, expand = current.isExpanded)
  }

  fun skipPrevious() {
    val current = _state.value
    if (current.positionMs > 4000L) {
      seekTo(0L)
      return
    }
    val queue = current.queue
    if (queue.isEmpty()) return
    val prevIndex = if (current.queueIndex - 1 >= 0) current.queueIndex - 1 else queue.lastIndex
    val prevTrack = queue[prevIndex]
    playTrack(prevTrack, queue = queue, preferVideo = prevTrack.isVideo, expand = current.isExpanded)
  }

  fun toggleShuffle() {
    _state.update { it.copy(shuffleEnabled = !it.shuffleEnabled) }
  }

  fun cycleRepeatMode() {
    _state.update {
      val next = when (it.repeatMode) {
        RepeatMode.OFF -> RepeatMode.ALL
        RepeatMode.ALL -> RepeatMode.ONE
        RepeatMode.ONE -> RepeatMode.OFF
      }
      it.copy(repeatMode = next)
    }
  }

  fun setExpanded(expanded: Boolean) {
    _state.update { it.copy(isExpanded = expanded) }
  }

  fun addToQueue(track: Track) {
    if (_state.value.currentTrack == null) {
      playTrack(track, queue = listOf(track), preferVideo = track.isVideo, expand = false)
      return
    }
    _state.update { current -> current.copy(queue = current.queue + track) }
  }

  fun dismissPlayer() {
    releaseMediaPlayer()
    _state.value = PlayerState()
  }

  fun clearError() {
    _state.update { it.copy(playbackError = null) }
  }

  private fun startAudioStream(url: String) {
    releaseMediaPlayer()
    if (url.isBlank()) {
      _state.update { it.copy(isBuffering = false, isPlaying = false, playbackError = "Preview unavailable") }
      return
    }

    isPrepared = false
    val mp = MediaPlayer().apply {
      setAudioAttributes(
        AudioAttributes.Builder()
          .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
          .setUsage(AudioAttributes.USAGE_MEDIA)
          .build()
      )
      appContext?.let { ctx ->
        runCatching { setWakeMode(ctx, PowerManager.PARTIAL_WAKE_LOCK) }
      }
      setOnPreparedListener { player ->
        isPrepared = true
        val dur = player.duration.takeIf { it > 0 }?.toLong() ?: 30_000L
        player.start()
        _state.update {
          it.copy(
            isPlaying = true,
            isBuffering = false,
            durationMs = dur,
            playbackError = null,
          )
        }
        startProgressTicker()
      }
      setOnCompletionListener {
        if (_state.value.repeatMode == RepeatMode.ONE) {
          runCatching {
            seekTo(0)
            start()
          }
        } else {
          skipNext()
        }
      }
      setOnErrorListener { _, _, _ ->
        isPrepared = false
        _state.update {
          it.copy(
            isPlaying = false,
            isBuffering = false,
            playbackError = "Unable to stream preview. Check connection.",
          )
        }
        true
      }
    }

    mediaPlayer = mp
    runCatching {
      mp.setDataSource(url)
      mp.prepareAsync()
    }.onFailure {
      _state.update {
        it.copy(
          isPlaying = false,
          isBuffering = false,
          playbackError = "Stream unavailable for this track.",
        )
      }
    }
  }

  private fun startProgressTicker() {
    progressJob?.cancel()
    progressJob = engineScope.launch {
      while (isActive) {
        val mp = mediaPlayer
        if (mp != null && isPrepared && !_state.value.isVideoMode) {
          val playing = runCatching { mp.isPlaying }.getOrDefault(false)
          if (playing) {
            val pos = runCatching { mp.currentPosition.toLong() }.getOrDefault(0L)
            val dur = runCatching { mp.duration.toLong() }.getOrDefault(30_000L).coerceAtLeast(1L)
            _state.update { it.copy(positionMs = pos, durationMs = dur, isPlaying = true) }
          }
        }
        delay(250L)
      }
    }
  }

  private fun releaseMediaPlayer() {
    progressJob?.cancel()
    progressJob = null
    isPrepared = false
    runCatching { mediaPlayer?.stop() }
    runCatching { mediaPlayer?.release() }
    mediaPlayer = null
  }
}
