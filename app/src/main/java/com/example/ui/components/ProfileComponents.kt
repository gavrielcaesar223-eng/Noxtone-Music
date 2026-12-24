package com.example.ui.components

import android.util.Log
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.example.R
import com.example.auth.normalizeGooglePhotoUrl
import com.example.ui.theme.AuroraCyan
import com.example.ui.theme.AuroraIndigo
import com.example.ui.theme.AuroraViolet
import com.example.ui.theme.ErrorCoral
import com.example.ui.theme.FossYellow
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianCardElevated
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

/**
 * Displays the user's Google profile picture when signed in,
 * or a classic Google-style blank profile avatar silhouette when there is no account or photo.
 */
@Composable
fun UserAvatar(
  photoUrl: String,
  displayName: String,
  isGuest: Boolean,
  size: Dp = 36.dp,
  ringWidth: Dp = 2.dp,
  refreshKey: Int = 0,
  modifier: Modifier = Modifier,
  onLoadError: ((String?) -> Unit)? = null,
) {
  val context = LocalContext.current
  val normalizedUrl = remember(photoUrl) { normalizeGooglePhotoUrl(photoUrl) }
  val hasPhoto = !isGuest && normalizedUrl.isNotBlank()
  val imageRequest = remember(context, normalizedUrl, refreshKey) {
    if (normalizedUrl.isBlank()) {
      null
    } else {
      val bypassCache = refreshKey > 0
      ImageRequest.Builder(context)
        .data(normalizedUrl)
        // Avoid hardware-bitmap clipping artifacts on software-rendered Android emulators
        .allowHardware(false)
        .memoryCachePolicy(if (bypassCache) CachePolicy.WRITE_ONLY else CachePolicy.ENABLED)
        .diskCachePolicy(if (bypassCache) CachePolicy.WRITE_ONLY else CachePolicy.ENABLED)
        .crossfade(false)
        .build()
    }
  }

  val painter = if (hasPhoto && imageRequest != null) {
    rememberAsyncImagePainter(
      model = imageRequest,
      onSuccess = { onLoadError?.invoke(null) },
      onError = { state ->
        val msg = state.result.throwable.message ?: state.result.throwable.javaClass.simpleName
        Log.w("UserAvatar", "Failed to load Google avatar ($normalizedUrl): $msg")
        onLoadError?.invoke(msg)
      },
    )
  } else {
    null
  }

  val isLoaded = painter?.state is AsyncImagePainter.State.Success
  val ringBrush = if (isLoaded) {
    Brush.linearGradient(listOf(AuroraCyan, AuroraIndigo, AuroraViolet))
  } else {
    Brush.linearGradient(
      listOf(
        Color(0xFF9AA0A6).copy(alpha = 0.55f),
        Color(0xFF5F6368).copy(alpha = 0.55f),
      )
    )
  }

  Box(
    modifier = modifier
      .size(size)
      .clip(CircleShape)
      .background(ringBrush)
      .padding(ringWidth)
      .clip(CircleShape),
    contentAlignment = Alignment.Center,
  ) {
    // Always draw Google-style blank avatar underneath so there is never an empty flash.
    GoogleBlankAvatar(modifier = Modifier.fillMaxSize())

    if (painter != null) {
      Image(
        painter = painter,
        contentDescription = if (displayName.isNotBlank()) "$displayName profile picture" else "Google profile picture",
        modifier = Modifier.fillMaxSize(),
        contentScale = ContentScale.Crop,
      )
    }
  }
}

/**
 * Vector drawing matching Google's classic default blank profile avatar:
 * soft light-grey circle background with a centered head and clipped shoulders silhouette.
 */
@Composable
private fun GoogleBlankAvatar(modifier: Modifier = Modifier) {
  Canvas(modifier = modifier.clip(CircleShape)) {
    val w = size.width
    val h = size.height

    drawRect(
      brush = Brush.verticalGradient(
        colors = listOf(Color(0xFFE8EAED), Color(0xFFDADCE0)),
      ),
    )

    val silhouetteColor = Color(0xFF80868B)

    // Head circle
    drawCircle(
      color = silhouetteColor,
      radius = w * 0.19f,
      center = Offset(x = w * 0.5f, y = h * 0.37f),
    )

    // Shoulders circle (clipped cleanly by the outer CircleShape)
    drawCircle(
      color = silhouetteColor,
      radius = w * 0.37f,
      center = Offset(x = w * 0.5f, y = h * 0.96f),
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UserProfileSheet(
  isGuest: Boolean,
  displayName: String,
  email: String,
  photoUrl: String,
  refreshKey: Int = 0,
  activeDeviceLabel: String = "",
  onDismiss: () -> Unit,
  onDevicesClick: () -> Unit = {},
  onRefreshPhoto: () -> Unit = {},
  onSignInClick: () -> Unit,
  onSignOutClick: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var avatarLoadError by remember(photoUrl, refreshKey) { mutableStateOf<String?>(null) }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = ObsidianCard,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 24.dp)
        .padding(bottom = 32.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(24.dp))
          .background(
            Brush.verticalGradient(
              listOf(
                if (isGuest) ObsidianCardElevated else AuroraIndigo.copy(alpha = 0.24f),
                ObsidianCardElevated,
              )
            )
          )
          .border(1.dp, ObsidianBorder.copy(alpha = 0.7f), RoundedCornerShape(24.dp))
          .padding(vertical = 28.dp, horizontal = 20.dp),
      ) {
        Column(
          modifier = Modifier.fillMaxWidth(),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          UserAvatar(
            photoUrl = photoUrl,
            displayName = displayName,
            isGuest = isGuest,
            size = 88.dp,
            ringWidth = 3.dp,
            refreshKey = refreshKey,
            onLoadError = { err -> avatarLoadError = err },
          )
          Spacer(Modifier.height(16.dp))
          Text(
            text = when {
              isGuest -> "No account"
              displayName.isNotBlank() -> displayName
              else -> "Google Account"
            },
            style = MaterialTheme.typography.headlineMedium,
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          if (!isGuest && email.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
              text = email,
              style = MaterialTheme.typography.bodyMedium,
              color = TextSecondary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          if (!isGuest && (photoUrl.isBlank() || avatarLoadError != null)) {
            Spacer(Modifier.height(8.dp))
            Text(
              text = if (photoUrl.isBlank()) {
                "Google didn't return a photo URL for this account yet."
              } else {
                "Couldn't load photo: $avatarLoadError"
              },
              style = MaterialTheme.typography.bodySmall,
              color = TextSecondary.copy(alpha = 0.85f),
              textAlign = TextAlign.Center,
            )
          }
          if (!isGuest) {
            Spacer(Modifier.height(4.dp))
            TextButton(
              onClick = onRefreshPhoto,
              modifier = Modifier.testTag("refresh_google_photo_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = null,
                tint = AuroraCyan,
                modifier = Modifier.size(16.dp),
              )
              Spacer(Modifier.width(6.dp))
              Text(
                text = "Refresh photo from Google",
                style = MaterialTheme.typography.labelMedium,
                color = AuroraCyan,
              )
            }
          }
        }
      }

      Spacer(Modifier.height(16.dp))

      OutlinedButton(
        onClick = {
          onDismiss()
          onDevicesClick()
        },
        shape = RoundedCornerShape(26.dp),
        border = BorderStroke(1.dp, ObsidianBorder),
        colors = ButtonDefaults.outlinedButtonColors(
          containerColor = ObsidianCardElevated.copy(alpha = 0.7f),
          contentColor = TextPrimary,
        ),
        modifier = Modifier
          .fillMaxWidth()
          .height(50.dp)
          .testTag("profile_devices_button"),
      ) {
        Icon(
          imageVector = Icons.Rounded.Devices,
          contentDescription = null,
          tint = AuroraCyan,
          modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
          text = if (activeDeviceLabel.isNotBlank()) "Devices · $activeDeviceLabel" else "Devices & pairing",
          style = MaterialTheme.typography.labelLarge,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      Spacer(Modifier.height(12.dp))

      if (isGuest) {
        Button(
          onClick = {
            onDismiss()
            onSignInClick()
          },
          shape = RoundedCornerShape(26.dp),
          colors = ButtonDefaults.buttonColors(
            containerColor = Color.Transparent,
            contentColor = ObsidianVoid,
          ),
          modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(Brush.horizontalGradient(listOf(AuroraCyan, AuroraIndigo)))
            .testTag("account_sign_in_button"),
        ) {
          Text(
            text = "Sign in with Google",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = ObsidianVoid,
          )
        }
      } else {
        OutlinedButton(
          onClick = {
            onDismiss()
            onSignOutClick()
          },
          shape = RoundedCornerShape(26.dp),
          border = BorderStroke(1.dp, ErrorCoral.copy(alpha = 0.5f)),
          colors = ButtonDefaults.outlinedButtonColors(
            containerColor = ErrorCoral.copy(alpha = 0.08f),
            contentColor = ErrorCoral,
          ),
          modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .testTag("confirm_sign_out_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Rounded.Logout,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(Modifier.width(8.dp))
          Text(
            text = "Sign out",
            style = MaterialTheme.typography.labelLarge,
          )
        }
      }

      Spacer(Modifier.height(14.dp))
      Text(
        text = stringResource(R.string.foss_license_label),
        style = MaterialTheme.typography.labelMedium,
        color = FossYellow,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.testTag("profile_foss_label"),
      )
    }
  }
}
