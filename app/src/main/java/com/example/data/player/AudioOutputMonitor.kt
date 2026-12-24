package com.example.data.player

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import com.example.data.model.AudioOutputRoute
import com.example.data.model.AudioRouteKind
import com.example.data.model.sanitizeFirestoreId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/**
 * Monitors real connected Android audio output routes (speaker, wired headset,
 * Bluetooth A2DP/LE Audio, USB, HDMI) using permission-free AudioManager APIs,
 * manages local media volume, and persists a stable device identity for pairing.
 */
class AudioOutputMonitor(context: Context) {
  private val appContext = context.applicationContext
  private val audioManager = appContext.getSystemService(AudioManager::class.java)
  private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
  private val mainHandler = Handler(Looper.getMainLooper())

  val localDeviceId: String = prefs.getString(KEY_DEVICE_ID, null)?.takeIf { it.isNotBlank() }
    ?: sanitizeFirestoreId("dev_${UUID.randomUUID().toString().replace("-", "").take(16)}")
      .also { prefs.edit().putString(KEY_DEVICE_ID, it).apply() }

  val localDeviceType: String =
    if (appContext.resources.configuration.smallestScreenWidthDp >= 600) "tablet" else "phone"

  private val _localDeviceName = MutableStateFlow(loadDeviceName())
  val localDeviceName: StateFlow<String> = _localDeviceName.asStateFlow()

  private val _routes = MutableStateFlow<List<AudioOutputRoute>>(emptyList())
  val routes: StateFlow<List<AudioOutputRoute>> = _routes.asStateFlow()

  private val _volumePercent = MutableStateFlow(readSystemVolumePercent())
  val volumePercent: StateFlow<Int> = _volumePercent.asStateFlow()

  private var registered = false

  private val deviceCallback = object : AudioDeviceCallback() {
    override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
      refreshOutputs()
    }

    override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
      refreshOutputs()
    }
  }

  fun start() {
    if (!registered) {
      runCatching {
        audioManager?.registerAudioDeviceCallback(deviceCallback, mainHandler)
        registered = true
      }
    }
    refreshOutputs()
  }

  fun stop() {
    if (registered) {
      runCatching { audioManager?.unregisterAudioDeviceCallback(deviceCallback) }
      registered = false
    }
  }

  fun refreshOutputs() {
    val am = audioManager
    if (am == null) {
      _routes.value = listOf(fallbackSpeakerRoute(true))
      return
    }
    val rawDevices = runCatching {
      am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList()
    }.getOrDefault(emptyList())

    val candidates = mutableListOf<AudioOutputRoute>()
    var hasExternalActive = false
    val seenKeys = mutableSetOf<String>()

    // Prefer external connected devices first so Bluetooth / wired / USB show as active
    val sorted = rawDevices.sortedByDescending { priorityForType(it.type) }
    for (dev in sorted) {
      val mapped = mapAudioDevice(dev) ?: continue
      val dedupeKey = "${mapped.kind.name}_${mapped.name.lowercase()}"
      if (!seenKeys.add(dedupeKey)) continue
      val isExternal = mapped.kind != AudioRouteKind.SPEAKER
      val selected = when {
        isExternal && !hasExternalActive -> {
          hasExternalActive = true
          true
        }
        else -> false
      }
      candidates += mapped.copy(isSelected = selected)
    }

    val finalRoutes = if (candidates.isEmpty()) {
      listOf(fallbackSpeakerRoute(true))
    } else if (!hasExternalActive) {
      candidates.mapIndexed { idx, r -> r.copy(isSelected = idx == 0) }
    } else {
      candidates
    }

    _routes.value = finalRoutes
    _volumePercent.value = readSystemVolumePercent()
  }

  fun setVolumePercent(percent: Int): Int {
    val clamped = percent.coerceIn(0, 100)
    val am = audioManager
    if (am != null) {
      val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
      val targetIndex = ((clamped / 100f) * max).toInt().coerceIn(0, max)
      runCatching {
        am.setStreamVolume(AudioManager.STREAM_MUSIC, targetIndex, 0)
      }
    }
    _volumePercent.value = clamped
    return clamped
  }

  fun readSystemVolumePercent(): Int {
    val am = audioManager ?: return 50
    return runCatching {
      val current = am.getStreamVolume(AudioManager.STREAM_MUSIC)
      val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
      ((current.toFloat() / max.toFloat()) * 100f).toInt().coerceIn(0, 100)
    }.getOrDefault(50)
  }

  fun renameLocalDevice(newName: String): String {
    val cleaned = newName.trim().ifBlank { defaultHardwareName() }.take(60)
    prefs.edit().putString(KEY_DEVICE_NAME, cleaned).apply()
    _localDeviceName.value = cleaned
    return cleaned
  }

  /**
   * Opens Android's native media output switcher (Android 11+) or falls back to
   * the system volume panel or Bluetooth settings so users can pair speakers/buds
   * without requesting sensitive runtime Bluetooth scan permissions.
   */
  fun openSystemOutputSwitcher(context: Context): Boolean {
    val pm = context.packageManager
    val intents = buildList {
      // SystemUI native Media Output dialog (used by Spotify / Android OS)
      add(
        Intent("com.android.systemui.action.LAUNCH_MEDIA_OUTPUT_DIALOG").apply {
          setPackage("com.android.systemui")
          putExtra("package_name", context.packageName)
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      )
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        add(
          Intent(Settings.Panel.ACTION_VOLUME).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
          }
        )
      }
      add(
        Intent(Settings.ACTION_BLUETOOTH_SETTINGS).apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      )
      add(
        Intent(Settings.ACTION_SOUND_SETTINGS).apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      )
    }

    for (intent in intents) {
      val resolvable = pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY) != null
      if (resolvable) {
        val launched = runCatching { context.startActivity(intent) }.isSuccess
        if (launched) return true
      }
    }
    return false
  }

  private fun loadDeviceName(): String {
    return prefs.getString(KEY_DEVICE_NAME, null)?.trim()?.takeIf { it.isNotBlank() }
      ?: defaultHardwareName()
  }

  private fun defaultHardwareName(): String {
    val manufacturer = Build.MANUFACTURER.orEmpty().trim()
    val model = Build.MODEL.orEmpty().trim()
    val combined = when {
      model.isBlank() -> if (localDeviceType == "tablet") "This tablet" else "This phone"
      manufacturer.isNotBlank() && !model.startsWith(manufacturer, ignoreCase = true) -> {
        "${manufacturer.replaceFirstChar { it.uppercase() }} $model"
      }
      else -> model
    }
    return combined.take(60)
  }

  private fun priorityForType(type: Int): Int = when (type) {
    AudioDeviceInfo.TYPE_BLE_HEADSET,
    AudioDeviceInfo.TYPE_BLE_SPEAKER,
    AudioDeviceInfo.TYPE_BLE_BROADCAST -> 100
    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
    AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> 90
    AudioDeviceInfo.TYPE_WIRED_HEADSET,
    AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> 80
    AudioDeviceInfo.TYPE_USB_HEADSET,
    AudioDeviceInfo.TYPE_USB_DEVICE -> 70
    AudioDeviceInfo.TYPE_HDMI,
    AudioDeviceInfo.TYPE_HDMI_ARC,
    AudioDeviceInfo.TYPE_HDMI_EARC -> 60
    AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> 10
    else -> 0
  }

  private fun mapAudioDevice(dev: AudioDeviceInfo): AudioOutputRoute? {
    val product = dev.productName?.toString()?.trim().orEmpty()
    val cleanProduct = product.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
    return when (dev.type) {
      AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
      AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> AudioOutputRoute(
        id = dev.id,
        name = cleanProduct ?: "Bluetooth audio",
        subtitle = "Bluetooth",
        kind = AudioRouteKind.BLUETOOTH,
        isSelected = false,
      )
      AudioDeviceInfo.TYPE_BLE_HEADSET,
      AudioDeviceInfo.TYPE_BLE_SPEAKER,
      AudioDeviceInfo.TYPE_BLE_BROADCAST -> AudioOutputRoute(
        id = dev.id,
        name = cleanProduct ?: "Bluetooth LE audio",
        subtitle = "Bluetooth LE",
        kind = AudioRouteKind.BLUETOOTH,
        isSelected = false,
      )
      AudioDeviceInfo.TYPE_WIRED_HEADSET,
      AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> AudioOutputRoute(
        id = dev.id,
        name = "Wired headphones",
        subtitle = "3.5mm audio",
        kind = AudioRouteKind.WIRED_HEADSET,
        isSelected = false,
      )
      AudioDeviceInfo.TYPE_USB_HEADSET,
      AudioDeviceInfo.TYPE_USB_DEVICE -> AudioOutputRoute(
        id = dev.id,
        name = cleanProduct ?: "USB audio",
        subtitle = "USB output",
        kind = AudioRouteKind.USB,
        isSelected = false,
      )
      AudioDeviceInfo.TYPE_HDMI,
      AudioDeviceInfo.TYPE_HDMI_ARC,
      AudioDeviceInfo.TYPE_HDMI_EARC -> AudioOutputRoute(
        id = dev.id,
        name = cleanProduct ?: "External display",
        subtitle = "HDMI",
        kind = AudioRouteKind.HDMI,
        isSelected = false,
      )
      AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> AudioOutputRoute(
        id = dev.id,
        name = if (localDeviceType == "tablet") "Tablet speaker" else "Phone speaker",
        subtitle = "This device",
        kind = AudioRouteKind.SPEAKER,
        isSelected = false,
      )
      else -> null
    }
  }

  private fun fallbackSpeakerRoute(selected: Boolean) = AudioOutputRoute(
    id = -1,
    name = if (localDeviceType == "tablet") "Tablet speaker" else "Phone speaker",
    subtitle = "This device",
    kind = AudioRouteKind.SPEAKER,
    isSelected = selected,
  )

  private companion object {
    const val PREFS_NAME = "noxtone_device_identity"
    const val KEY_DEVICE_ID = "local_device_id"
    const val KEY_DEVICE_NAME = "local_device_name"
  }
}
