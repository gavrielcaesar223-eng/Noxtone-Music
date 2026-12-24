package com.example.ui

import android.content.Context
import android.util.Log
import com.example.data.firestore.DeviceConnectRepository
import com.example.data.model.DeviceConnectUiState
import com.example.data.model.PairedDeviceDoc
import com.example.data.model.PlaybackSessionDoc
import com.example.data.player.AudioOutputMonitor
import com.example.data.player.SharedPlaybackEngine
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Coordinates local Android audio output routing (speaker, wired, Bluetooth, USB)
 * and cross-device Firestore pairing / Spotify Connect-style playback handoff.
 */
class DeviceConnectCoordinator(
  private val audioMonitor: AudioOutputMonitor,
  private val repository: DeviceConnectRepository?,
  private val currentUserId: String,
  private val isGuest: Boolean,
  private val scope: CoroutineScope,
  private val onMessage: (String) -> Unit,
) {
  private val _state = MutableStateFlow(
    DeviceConnectUiState(
      localDeviceId = audioMonitor.localDeviceId,
      localDeviceName = audioMonitor.localDeviceName.value,
      localDeviceType = audioMonitor.localDeviceType,
      volumePercent = audioMonitor.volumePercent.value,
    )
  )
  val state: StateFlow<DeviceConnectUiState> = _state.asStateFlow()

  private var lastProcessedCommandSeq = -1L
  private var lastPublishedSignature = ""
  private var syncJob: Job? = null
  private var heartbeatJob: Job? = null
  private var statePushJob: Job? = null

  fun start() {
    audioMonitor.start()
    syncJob?.cancel()
    syncJob = scope.launch {
      combine(
        audioMonitor.routes,
        audioMonitor.localDeviceName,
        audioMonitor.volumePercent,
      ) { routes, name, vol ->
        Triple(routes, name, vol)
      }.collect { (routes, name, vol) ->
        _state.update {
          it.copy(
            localDeviceName = name,
            volumePercent = vol,
            audioOutputs = routes,
          )
        }
      }
    }

    if (isGuest || repository == null) return

    // Observe paired devices under the signed-in user's account
    scope.launch {
      repository.observeDevices(currentUserId)
        .retryWhen { cause, attempt ->
          val code = generateSequence(cause) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
            ?.code
          val transient = code == FirebaseFirestoreException.Code.PERMISSION_DENIED ||
            code == FirebaseFirestoreException.Code.UNAVAILABLE
          if (transient && attempt < 3L) {
            delay(2_000L * (attempt + 1L))
            true
          } else {
            false
          }
        }
        .catch { err ->
          if (err is CancellationException) throw err
          Log.w(TAG, "Error observing paired devices", err)
          _state.update { it.copy(syncError = err.localizedMessage ?: "Couldn't sync devices") }
        }
        .collect { devices ->
          _state.update { it.copy(pairedDevices = devices, syncError = null) }
        }
    }

    // Observe shared active playback session & handle incoming remote commands
    scope.launch {
      repository.observeActiveSession(currentUserId)
        .retryWhen { cause, attempt ->
          val code = generateSequence(cause) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
            ?.code
          val transient = code == FirebaseFirestoreException.Code.PERMISSION_DENIED ||
            code == FirebaseFirestoreException.Code.UNAVAILABLE
          if (transient && attempt < 3L) {
            delay(2_000L * (attempt + 1L))
            true
          } else {
            false
          }
        }
        .catch { err ->
          if (err is CancellationException) throw err
          Log.w(TAG, "Error observing playback session", err)
        }
        .collect { session ->
          handleIncomingSession(session)
        }
    }

    // Register this device immediately and send periodic presence heartbeats
    heartbeatJob?.cancel()
    heartbeatJob = scope.launch {
      while (isActive) {
        sendHeartbeat(online = true)
        delay(HEARTBEAT_INTERVAL_MS)
      }
    }

    // Publish local playback updates when this device is the active player
    statePushJob?.cancel()
    statePushJob = scope.launch {
      SharedPlaybackEngine.state.collect { player ->
        if (_state.value.isControllingRemote) return@collect
        val track = player.currentTrack ?: return@collect
        // Only publish on meaningful transitions (track, play/pause, shuffle, repeat)
        val signature = "${track.trackId}|${player.isPlaying}|${player.shuffleEnabled}|${player.repeatMode.name}"
        if (signature == lastPublishedSignature) return@collect
        lastPublishedSignature = signature
        repository.publishPlaybackSession(
          userId = currentUserId,
          deviceId = audioMonitor.localDeviceId,
          deviceName = audioMonitor.localDeviceName.value,
          playerState = player,
          volumePercent = audioMonitor.volumePercent.value,
        )
      }
    }
  }

  private fun handleIncomingSession(session: PlaybackSessionDoc?) {
    if (session == null) {
      _state.update { it.copy(activeSession = null, isControllingRemote = false, remoteDeviceName = "") }
      return
    }

    val isMeActive = session.activeDeviceId == audioMonitor.localDeviceId
    val controllingOther = session.activeDeviceId.isNotBlank() && !isMeActive

    // Check for new remote commands targeted at this device
    if (session.commandSeq > lastProcessedCommandSeq) {
      val isInitialSnapshot = lastProcessedCommandSeq == -1L
      lastProcessedCommandSeq = session.commandSeq

      if (!isInitialSnapshot && session.commandTargetDeviceId == audioMonitor.localDeviceId) {
        executeCommandOnLocalPlayer(session)
      }
    }

    // If another device took over active playback while we were playing locally, pause local audio
    if (controllingOther && SharedPlaybackEngine.state.value.isPlaying) {
      SharedPlaybackEngine.pauseLocal()
    }

    _state.update {
      it.copy(
        activeSession = session,
        isControllingRemote = controllingOther,
        remoteDeviceName = if (controllingOther) session.activeDeviceName else "",
      )
    }
  }

  private fun executeCommandOnLocalPlayer(session: PlaybackSessionDoc) {
    when (session.commandType) {
      "transfer" -> {
        val track = session.toTrackOrNull()
        if (track != null) {
          SharedPlaybackEngine.playTrack(
            track = track,
            queue = listOf(track),
            preferVideo = track.isVideo,
            expand = false,
          )
          if (session.commandSeekMs > 0L) {
            SharedPlaybackEngine.seekTo(session.commandSeekMs)
          }
          if (!session.playing) {
            SharedPlaybackEngine.pauseLocal()
          }
          onMessage("Playing on ${audioMonitor.localDeviceName.value}")
        }
      }
      "play" -> {
        if (!SharedPlaybackEngine.state.value.isPlaying) {
          SharedPlaybackEngine.togglePlayPause()
        }
      }
      "pause" -> SharedPlaybackEngine.pauseLocal()
      "toggle" -> SharedPlaybackEngine.togglePlayPause()
      "next" -> SharedPlaybackEngine.skipNext()
      "previous" -> SharedPlaybackEngine.skipPrevious()
      "seek" -> SharedPlaybackEngine.seekTo(session.commandSeekMs)
      "volume" -> {
        val vol = audioMonitor.setVolumePercent(session.commandVolumePercent.toInt())
        _state.update { it.copy(volumePercent = vol) }
      }
    }
  }

  fun refreshOutputs() {
    audioMonitor.refreshOutputs()
  }

  fun openSystemOutputSwitcher(context: Context) {
    val opened = audioMonitor.openSystemOutputSwitcher(context)
    if (!opened) {
      onMessage("Open Bluetooth settings to pair a speaker or earbuds")
    }
  }

  fun setVolume(percent: Int) {
    val st = _state.value
    val clamped = percent.coerceIn(0, 100)
    if (st.isControllingRemote && !isGuest && repository != null && st.activeSession != null) {
      _state.update { it.copy(volumePercent = clamped) }
      scope.launch {
        repository.sendRemoteCommand(
          userId = currentUserId,
          currentSession = st.activeSession,
          targetDeviceId = st.activeSession.activeDeviceId,
          commandType = "volume",
          volumePercent = clamped,
        )
      }
    } else {
      val updated = audioMonitor.setVolumePercent(clamped)
      _state.update { it.copy(volumePercent = updated) }
      if (!isGuest && repository != null) {
        scope.launch { sendHeartbeat(online = true) }
      }
    }
  }

  fun transferPlaybackTo(target: PairedDeviceDoc) {
    if (isGuest || repository == null) {
      onMessage("Sign in with Google to pair other devices")
      return
    }
    val localId = audioMonitor.localDeviceId
    val isTargetingSelf = target.deviceId == localId
    val session = _state.value.activeSession
    val player = SharedPlaybackEngine.state.value

    if (isTargetingSelf) {
      val wasControllingRemote = _state.value.isControllingRemote
      val track = session?.toTrackOrNull() ?: player.currentTrack
      _state.update { it.copy(isControllingRemote = false, remoteDeviceName = "") }
      if (track != null) {
        val seekPos = if (wasControllingRemote) session?.positionMs ?: 0L else player.positionMs
        SharedPlaybackEngine.playTrack(track, queue = listOf(track), preferVideo = track.isVideo, expand = false)
        if (seekPos > 0L) SharedPlaybackEngine.seekTo(seekPos)
      }
      scope.launch {
        repository.publishPlaybackSession(
          userId = currentUserId,
          deviceId = localId,
          deviceName = audioMonitor.localDeviceName.value,
          playerState = SharedPlaybackEngine.state.value,
          volumePercent = audioMonitor.volumePercent.value,
        )
        sendHeartbeat(online = true)
      }
      onMessage("Playing on ${audioMonitor.localDeviceName.value}")
      return
    }

    // Pause local audio immediately and transfer session to target paired device
    val trackToTransfer = player.currentTrack ?: session?.toTrackOrNull()
    val positionToTransfer = player.positionMs.takeIf { it > 0L } ?: session?.positionMs ?: 0L
    SharedPlaybackEngine.pauseLocal()

    _state.update {
      it.copy(
        isControllingRemote = true,
        remoteDeviceName = target.deviceName,
      )
    }

    scope.launch {
      val res = if (session != null) {
        repository.sendRemoteCommand(
          userId = currentUserId,
          currentSession = session,
          targetDeviceId = target.deviceId,
          commandType = "transfer",
          nextActiveDeviceId = target.deviceId,
          nextActiveDeviceName = target.deviceName,
          seekMs = positionToTransfer,
          volumePercent = target.volumePercent.toInt(),
          isPlayingOverride = true,
          trackOverride = trackToTransfer,
        )
      } else {
        repository.publishPlaybackSession(
          userId = currentUserId,
          deviceId = target.deviceId,
          deviceName = target.deviceName,
          playerState = player.copy(isPlaying = true, positionMs = positionToTransfer),
          volumePercent = target.volumePercent.toInt(),
          commandType = "transfer",
          commandTargetDeviceId = target.deviceId,
          commandSeq = 1L,
          commandSeekMs = positionToTransfer,
          commandVolumePercent = target.volumePercent.toInt(),
        )
      }
      res.onSuccess {
        onMessage("Transferred to ${target.deviceName}")
      }.onFailure { err ->
        _state.update { it.copy(isControllingRemote = false, remoteDeviceName = "") }
        onMessage(err.localizedMessage ?: "Couldn't transfer playback")
      }
      sendHeartbeat(online = true)
    }
  }

  fun sendControlIfRemote(commandType: String, seekMs: Long? = null): Boolean {
    val st = _state.value
    if (!st.isControllingRemote || isGuest || repository == null) return false
    val session = st.activeSession ?: return false
    scope.launch {
      repository.sendRemoteCommand(
        userId = currentUserId,
        currentSession = session,
        targetDeviceId = session.activeDeviceId,
        commandType = commandType,
        seekMs = seekMs ?: session.positionMs,
        isPlayingOverride = when (commandType) {
          "play" -> true
          "pause" -> false
          "toggle" -> !session.playing
          else -> session.playing
        },
      )
    }
    return true
  }

  fun renameLocalDevice(newName: String) {
    val clean = audioMonitor.renameLocalDevice(newName)
    _state.update { it.copy(localDeviceName = clean) }
    if (isGuest || repository == null) {
      onMessage("Device renamed to $clean")
      return
    }
    scope.launch {
      repository.renameDevice(currentUserId, audioMonitor.localDeviceId, clean)
        .onSuccess { onMessage("Device renamed to $clean") }
        .onFailure { err -> onMessage(err.localizedMessage ?: "Couldn't rename device") }
    }
  }

  fun removePairedDevice(device: PairedDeviceDoc) {
    if (isGuest || repository == null) return
    scope.launch {
      repository.removeDevice(currentUserId, device.deviceId)
        .onSuccess { onMessage("Removed ${device.deviceName}") }
        .onFailure { err -> onMessage(err.localizedMessage ?: "Couldn't remove device") }
    }
  }

  suspend fun markOfflineBeforeSignOut() {
    if (!isGuest && repository != null) {
      sendHeartbeat(online = false)
    }
  }

  private suspend fun sendHeartbeat(online: Boolean) {
    val repo = repository ?: return
    val isActivePlayer = online && !_state.value.isControllingRemote && SharedPlaybackEngine.state.value.currentTrack != null
    repo.registerOrHeartbeatDevice(
      userId = currentUserId,
      deviceId = audioMonitor.localDeviceId,
      deviceName = audioMonitor.localDeviceName.value,
      deviceType = audioMonitor.localDeviceType,
      online = online,
      isActivePlayer = isActivePlayer,
      volumePercent = audioMonitor.volumePercent.value,
    )
  }

  fun dispose() {
    syncJob?.cancel()
    heartbeatJob?.cancel()
    statePushJob?.cancel()
    audioMonitor.stop()
  }

  private companion object {
    const val TAG = "DeviceConnect"
    const val HEARTBEAT_INTERVAL_MS = 45_000L
  }
}
