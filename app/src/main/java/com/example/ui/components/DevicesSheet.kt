package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.TabletAndroid
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.VolumeDown
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.AudioOutputRoute
import com.example.data.model.AudioRouteKind
import com.example.data.model.DeviceConnectUiState
import com.example.data.model.PairedDeviceDoc
import com.example.ui.theme.AuroraCyan
import com.example.ui.theme.AuroraIndigo
import com.example.ui.theme.ErrorCoral
import com.example.ui.theme.FossYellow
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianCardElevated
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DevicesBottomSheet(
  state: DeviceConnectUiState,
  isGuest: Boolean,
  onDismiss: () -> Unit,
  onRefreshOutputs: () -> Unit,
  onOpenSystemOutputSwitcher: () -> Unit,
  onVolumeChange: (Int) -> Unit,
  onTransferToDevice: (PairedDeviceDoc) -> Unit,
  onRenameLocalDevice: (String) -> Unit,
  onRemoveDevice: (PairedDeviceDoc) -> Unit,
  onSignInClick: () -> Unit,
) {
  var showRenameDialog by remember { mutableStateOf(false) }
  var renameText by remember(state.localDeviceName) { mutableStateOf(state.localDeviceName) }
  var sliderVolume by remember(state.volumePercent) { mutableFloatStateOf(state.volumePercent.toFloat()) }

  LaunchedEffect(Unit) {
    onRefreshOutputs()
  }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    containerColor = ObsidianCard,
    modifier = Modifier.testTag("devices_sheet"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 20.dp)
        .padding(bottom = 28.dp),
    ) {
      // Header row
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Devices",
            style = MaterialTheme.typography.headlineMedium,
            color = TextPrimary,
          )
          Text(
            text = if (state.isControllingRemote) {
              "Controlling ${state.remoteDeviceName}"
            } else {
              "Listening on ${state.activeLabel}"
            },
            style = MaterialTheme.typography.bodySmall,
            color = AuroraCyan,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        IconButton(
          onClick = onRefreshOutputs,
          modifier = Modifier.testTag("devices_refresh_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Refresh,
            contentDescription = "Refresh devices",
            tint = TextSecondary,
          )
        }
      }

      Spacer(Modifier.height(14.dp))

      // Subtle gradient volume bar (controls local or remote paired device)
      Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color.Transparent,
        modifier = Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(16.dp))
          .background(
            Brush.horizontalGradient(
              listOf(ObsidianCardElevated, ObsidianCard.copy(alpha = 0.9f))
            )
          ),
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector = Icons.Rounded.VolumeDown,
            contentDescription = null,
            tint = TextSecondary,
            modifier = Modifier.size(20.dp),
          )
          Slider(
            value = sliderVolume,
            onValueChange = { sliderVolume = it },
            onValueChangeFinished = { onVolumeChange(sliderVolume.toInt()) },
            valueRange = 0f..100f,
            colors = SliderDefaults.colors(
              thumbColor = AuroraCyan,
              activeTrackColor = AuroraCyan,
              inactiveTrackColor = Color.White.copy(alpha = 0.14f),
            ),
            modifier = Modifier
              .weight(1f)
              .padding(horizontal = 6.dp)
              .testTag("devices_volume_slider"),
          )
          Icon(
            imageVector = Icons.Rounded.VolumeUp,
            contentDescription = null,
            tint = TextPrimary,
            modifier = Modifier.size(20.dp),
          )
        }
      }

      Spacer(Modifier.height(18.dp))

      LazyColumn(
        modifier = Modifier
          .fillMaxWidth()
          .height(320.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        item {
          Text(
            text = "Audio output",
            style = MaterialTheme.typography.labelLarge,
            color = TextSecondary,
            modifier = Modifier.padding(bottom = 4.dp),
          )
        }

        items(state.audioOutputs, key = { "route_${it.id}_${it.name}" }) { route ->
          val activeHere = route.isSelected && !state.isControllingRemote
          AudioOutputRow(
            route = route,
            isActive = activeHere,
            onClick = {
              if (state.isControllingRemote) {
                val selfDoc = PairedDeviceDoc(
                  id = state.localDeviceId,
                  deviceId = state.localDeviceId,
                  deviceName = state.localDeviceName.ifBlank { "This device" },
                  deviceType = state.localDeviceType,
                  online = true,
                  activePlayer = false,
                  volumePercent = state.volumePercent.toLong(),
                )
                onTransferToDevice(selfDoc)
              } else {
                onOpenSystemOutputSwitcher()
              }
            },
          )
        }

        item {
          Spacer(Modifier.height(10.dp))
          HorizontalDivider(color = ObsidianBorder.copy(alpha = 0.55f))
          Spacer(Modifier.height(10.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = "Paired devices",
              style = MaterialTheme.typography.labelLarge,
              color = TextSecondary,
            )
            TextButton(
              onClick = {
                renameText = state.localDeviceName
                showRenameDialog = true
              },
              modifier = Modifier.testTag("devices_rename_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.Edit,
                contentDescription = null,
                tint = AuroraCyan,
                modifier = Modifier.size(16.dp),
              )
              Spacer(Modifier.width(4.dp))
              Text(
                text = "Rename this device",
                style = MaterialTheme.typography.labelMedium,
                color = AuroraCyan,
              )
            }
          }
        }

        if (isGuest) {
          item {
            Surface(
              color = ObsidianCardElevated.copy(alpha = 0.7f),
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Text(
                  text = "Pair phones, tablets, and desktops signed into your Google account to hand off playback instantly.",
                  style = MaterialTheme.typography.bodySmall,
                  color = TextSecondary,
                )
                TextButton(
                  onClick = {
                    onDismiss()
                    onSignInClick()
                  },
                  modifier = Modifier.testTag("devices_sign_in_prompt"),
                ) {
                  Text(
                    text = "Sign in with Google",
                    style = MaterialTheme.typography.labelLarge,
                    color = FossYellow,
                    fontWeight = FontWeight.SemiBold,
                  )
                }
              }
            }
          }
        } else {
          val devices = state.pairedDevices
          if (devices.isEmpty()) {
            item {
              Text(
                text = "Registering ${state.localDeviceName.ifBlank { "this device" }}...",
                style = MaterialTheme.typography.bodySmall,
                color = TextTertiary,
                modifier = Modifier.padding(vertical = 8.dp),
              )
            }
          } else {
            items(devices, key = { "dev_${it.deviceId}" }) { device ->
              val isSelf = device.deviceId == state.localDeviceId
              val isPlayingTarget = if (state.isControllingRemote) {
                state.activeSession?.activeDeviceId == device.deviceId
              } else {
                isSelf
              }
              PairedDeviceRow(
                device = device,
                isSelf = isSelf,
                isActiveTarget = isPlayingTarget,
                onClick = { onTransferToDevice(device) },
                onRemoveClick = if (!isSelf) {
                  { onRemoveDevice(device) }
                } else null,
              )
            }
          }
        }
      }

      Spacer(Modifier.height(14.dp))

      OutlinedButton(
        onClick = onOpenSystemOutputSwitcher,
        shape = RoundedCornerShape(24.dp),
        border = BorderStroke(1.dp, AuroraCyan.copy(alpha = 0.45f)),
        colors = ButtonDefaults.outlinedButtonColors(
          containerColor = AuroraCyan.copy(alpha = 0.08f),
          contentColor = TextPrimary,
        ),
        modifier = Modifier
          .fillMaxWidth()
          .height(50.dp)
          .testTag("open_system_audio_output_button"),
      ) {
        Icon(
          imageVector = Icons.Rounded.Bluetooth,
          contentDescription = null,
          tint = AuroraCyan,
          modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
          text = "Pair Bluetooth or switch output",
          style = MaterialTheme.typography.labelLarge,
        )
      }
    }
  }

  if (showRenameDialog) {
    AlertDialog(
      onDismissRequest = { showRenameDialog = false },
      containerColor = ObsidianCard,
      title = {
        Text(
          text = "Rename this device",
          style = MaterialTheme.typography.titleLarge,
          color = TextPrimary,
        )
      },
      text = {
        OutlinedTextField(
          value = renameText,
          onValueChange = { renameText = it.take(60) },
          singleLine = true,
          label = { Text("Device name") },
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
            .testTag("rename_device_input"),
        )
      },
      confirmButton = {
        Button(
          onClick = {
            if (renameText.isNotBlank()) {
              onRenameLocalDevice(renameText)
            }
            showRenameDialog = false
          },
          colors = ButtonDefaults.buttonColors(
            containerColor = AuroraCyan,
            contentColor = ObsidianVoid,
          ),
          modifier = Modifier.testTag("rename_device_confirm"),
        ) {
          Text("Save", fontWeight = FontWeight.SemiBold)
        }
      },
      dismissButton = {
        TextButton(onClick = { showRenameDialog = false }) {
          Text("Cancel", color = TextSecondary)
        }
      },
    )
  }
}

@Composable
private fun AudioOutputRow(
  route: AudioOutputRoute,
  isActive: Boolean,
  onClick: () -> Unit,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(12.dp))
      .background(
        if (isActive) {
          Brush.horizontalGradient(listOf(AuroraCyan.copy(alpha = 0.16f), AuroraIndigo.copy(alpha = 0.08f)))
        } else {
          Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent))
        }
      )
      .clickable(onClick = onClick)
      .padding(horizontal = 10.dp, vertical = 10.dp)
      .testTag("audio_route_${route.kind.name.lowercase()}"),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
      imageVector = routeIcon(route.kind),
      contentDescription = null,
      tint = if (isActive) AuroraCyan else TextSecondary,
      modifier = Modifier.size(22.dp),
    )
    Spacer(Modifier.width(12.dp))
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = route.name,
        style = MaterialTheme.typography.titleMedium,
        color = if (isActive) AuroraCyan else TextPrimary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = if (isActive) "Active · ${route.subtitle}" else route.subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = if (isActive) AuroraCyan.copy(alpha = 0.85f) else TextSecondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun PairedDeviceRow(
  device: PairedDeviceDoc,
  isSelf: Boolean,
  isActiveTarget: Boolean,
  onClick: () -> Unit,
  onRemoveClick: (() -> Unit)?,
) {
  val statusText = when {
    isActiveTarget -> if (isSelf) "Playing here" else "Playing remotely"
    isSelf -> "This device"
    device.online -> "Available"
    else -> "Offline"
  }
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(12.dp))
      .background(
        if (isActiveTarget) {
          Brush.horizontalGradient(listOf(AuroraCyan.copy(alpha = 0.16f), AuroraIndigo.copy(alpha = 0.08f)))
        } else {
          Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent))
        }
      )
      .clickable(onClick = onClick)
      .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)
      .testTag("paired_device_${device.deviceId}"),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
      imageVector = deviceIcon(device.deviceType),
      contentDescription = null,
      tint = when {
        isActiveTarget -> AuroraCyan
        device.online -> TextPrimary
        else -> TextTertiary
      },
      modifier = Modifier.size(22.dp),
    )
    Spacer(Modifier.width(12.dp))
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = device.deviceName.ifBlank { "Device" },
        style = MaterialTheme.typography.titleMedium,
        color = if (isActiveTarget) AuroraCyan else TextPrimary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = "$statusText · ${device.volumePercent}%",
        style = MaterialTheme.typography.bodySmall,
        color = when {
          isActiveTarget -> AuroraCyan.copy(alpha = 0.85f)
          device.online -> TextSecondary
          else -> TextTertiary
        },
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    if (onRemoveClick != null) {
      IconButton(
        onClick = onRemoveClick,
        modifier = Modifier.testTag("remove_device_${device.deviceId}"),
      ) {
        Icon(
          imageVector = Icons.Rounded.DeleteOutline,
          contentDescription = "Remove ${device.deviceName}",
          tint = ErrorCoral.copy(alpha = 0.85f),
          modifier = Modifier.size(20.dp),
        )
      }
    } else {
      Box(modifier = Modifier.size(12.dp))
    }
  }
}

private fun routeIcon(kind: AudioRouteKind): ImageVector = when (kind) {
  AudioRouteKind.BLUETOOTH -> Icons.Rounded.Bluetooth
  AudioRouteKind.WIRED_HEADSET -> Icons.Rounded.Headphones
  AudioRouteKind.USB -> Icons.Rounded.Usb
  AudioRouteKind.HDMI -> Icons.Rounded.Tv
  AudioRouteKind.CAST -> Icons.Rounded.Cast
  AudioRouteKind.SPEAKER -> Icons.Rounded.Speaker
}

private fun deviceIcon(type: String): ImageVector = when (type) {
  "tablet" -> Icons.Rounded.TabletAndroid
  "desktop" -> Icons.Rounded.Devices
  "speaker" -> Icons.Rounded.Speaker
  "tv" -> Icons.Rounded.Tv
  else -> Icons.Rounded.PhoneAndroid
}
