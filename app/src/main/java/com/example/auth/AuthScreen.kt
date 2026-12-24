package com.example.auth

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import com.example.R
import com.example.ui.theme.AuroraCyan
import com.example.ui.theme.AuroraIndigo
import com.example.ui.theme.ErrorCoral
import com.example.ui.theme.FossYellow
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun AuthScreen(
  onAuthSuccess: () -> Unit,
  onSkip: () -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val credentialManager = remember(context) { CredentialManager.create(context) }

  var isLoading by remember { mutableStateOf(false) }
  var errorMessage by remember { mutableStateOf<String?>(null) }

  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(ObsidianVoid),
  ) {
    Image(
      painter = painterResource(id = R.drawable.img_auth_hero_1798075459750),
      contentDescription = null,
      modifier = Modifier.fillMaxSize(),
      contentScale = ContentScale.Crop,
      alpha = 0.82f,
    )

    Box(
      modifier = Modifier
        .fillMaxSize()
        .background(
          Brush.verticalGradient(
            colors = listOf(
              ObsidianVoid.copy(alpha = 0.55f),
              ObsidianVoid.copy(alpha = 0.28f),
              ObsidianVoid.copy(alpha = 0.85f),
              ObsidianVoid,
            )
          )
        ),
    )

    Column(
      modifier = Modifier
        .fillMaxSize()
        .windowInsetsPadding(WindowInsets.safeDrawing)
        .padding(horizontal = 28.dp, vertical = 28.dp)
        .widthIn(max = 520.dp)
        .align(Alignment.Center),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.SpaceBetween,
    ) {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(top = 12.dp),
      ) {
        Text(
          text = "noxtone",
          style = MaterialTheme.typography.headlineLarge,
          color = TextPrimary,
          fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(2.dp))
        Text(
          text = stringResource(R.string.foss_license_label),
          style = MaterialTheme.typography.labelMedium,
          color = FossYellow,
          fontWeight = FontWeight.SemiBold,
          modifier = Modifier.testTag("auth_foss_label"),
        )
      }

      Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Text(
          text = "Sound and vision,\nstripped to essentials.",
          style = MaterialTheme.typography.displayMedium,
          color = TextPrimary,
          textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(12.dp))
        Text(
          text = "Play music in the background, watch videos, or sign in with Google to sync your library.",
          style = MaterialTheme.typography.bodyLarge,
          color = TextSecondary,
          textAlign = TextAlign.Center,
        )

        Spacer(Modifier.height(24.dp))

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          AuthFeaturePill(
            icon = Icons.Rounded.GraphicEq,
            label = "Background",
            modifier = Modifier.weight(1f),
          )
          AuthFeaturePill(
            icon = Icons.Rounded.PlayCircle,
            label = "Videos",
            modifier = Modifier.weight(1f),
          )
          AuthFeaturePill(
            icon = Icons.Rounded.CloudDone,
            label = "Synced",
            modifier = Modifier.weight(1f),
          )
        }

        Spacer(Modifier.height(28.dp))

        AnimatedVisibility(visible = errorMessage != null) {
          Surface(
            color = ErrorCoral.copy(alpha = 0.14f),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
              .fillMaxWidth()
              .padding(bottom = 14.dp)
              .border(1.dp, ErrorCoral.copy(alpha = 0.35f), RoundedCornerShape(14.dp)),
          ) {
            Text(
              text = errorMessage.orEmpty(),
              style = MaterialTheme.typography.bodySmall,
              color = TextPrimary,
              textAlign = TextAlign.Center,
              modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            )
          }
        }

        Button(
          onClick = {
            errorMessage = null
            isLoading = true
            onGoogleSignInClicked(
              context = context,
              credentialManager = credentialManager,
              onAuthSuccess = {
                isLoading = false
                onAuthSuccess()
              },
              onAuthError = { msg ->
                isLoading = false
                errorMessage = msg
              },
              scope = scope,
              onAuthCancelled = {
                isLoading = false
              },
            )
          },
          enabled = !isLoading,
          shape = RoundedCornerShape(28.dp),
          colors = ButtonDefaults.buttonColors(
            containerColor = Color.Transparent,
            contentColor = ObsidianVoid,
            disabledContainerColor = Color.Transparent,
          ),
          modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(
              Brush.horizontalGradient(
                colors = listOf(AuroraCyan, Color(0xFF7FA6FF), AuroraIndigo)
              )
            )
            .testTag("google_sign_in_button"),
        ) {
          if (isLoading) {
            CircularProgressIndicator(
              modifier = Modifier.size(22.dp),
              color = ObsidianVoid,
              strokeWidth = 2.4.dp,
            )
          } else {
            Box(
              modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(ObsidianVoid.copy(alpha = 0.14f)),
              contentAlignment = Alignment.Center,
            ) {
              Text(
                text = "G",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = ObsidianVoid,
              )
            }
            Spacer(Modifier.width(12.dp))
            Text(
              text = "Continue with Google",
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.Bold,
              color = ObsidianVoid,
            )
          }
        }

        Spacer(Modifier.height(12.dp))

        OutlinedButton(
          onClick = onSkip,
          enabled = !isLoading,
          shape = RoundedCornerShape(28.dp),
          border = BorderStroke(1.dp, ObsidianBorder.copy(alpha = 0.9f)),
          colors = ButtonDefaults.outlinedButtonColors(
            containerColor = Color.White.copy(alpha = 0.05f),
            contentColor = TextPrimary,
          ),
          modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .testTag("skip_sign_in_button"),
        ) {
          Text(
            text = "Skip for now",
            style = MaterialTheme.typography.labelLarge,
            color = TextPrimary,
          )
        }

        Spacer(Modifier.height(14.dp))

        Text(
          text = "Browse and stream freely without an account. Sign in anytime from Library to sync across devices.",
          style = MaterialTheme.typography.bodySmall,
          color = TextSecondary.copy(alpha = 0.78f),
          textAlign = TextAlign.Center,
        )
      }
    }
  }
}

@Composable
private fun AuthFeaturePill(
  icon: ImageVector,
  label: String,
  modifier: Modifier = Modifier,
) {
  Surface(
    color = Color.White.copy(alpha = 0.06f),
    shape = RoundedCornerShape(16.dp),
    modifier = modifier.border(1.dp, ObsidianBorder.copy(alpha = 0.7f), RoundedCornerShape(16.dp)),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
      horizontalArrangement = Arrangement.Center,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = AuroraCyan,
        modifier = Modifier.size(16.dp),
      )
      Spacer(Modifier.width(5.dp))
      Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = TextPrimary,
        maxLines = 1,
      )
    }
  }
}
