package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val SonoraDarkColorScheme = darkColorScheme(
  primary = AuroraCyan,
  onPrimary = Color(0xFF04201E),
  primaryContainer = Color(0xFF133A3B),
  onPrimaryContainer = Color(0xFFA7F7EE),
  secondary = AuroraIndigo,
  onSecondary = Color(0xFFF6F5FF),
  secondaryContainer = Color(0xFF252447),
  onSecondaryContainer = Color(0xFFDCD8FF),
  tertiary = AuroraRose,
  onTertiary = Color(0xFF2A0710),
  tertiaryContainer = Color(0xFF421A26),
  onTertiaryContainer = Color(0xFFFFD6DF),
  background = ObsidianVoid,
  onBackground = TextPrimary,
  surface = ObsidianSurface,
  onSurface = TextPrimary,
  surfaceVariant = ObsidianSurfaceVariant,
  onSurfaceVariant = TextSecondary,
  surfaceContainerLowest = ObsidianVoid,
  surfaceContainerLow = ObsidianSurface,
  surfaceContainer = ObsidianCard,
  surfaceContainerHigh = ObsidianCardElevated,
  surfaceContainerHighest = Color(0xFF23283A),
  outline = ObsidianBorder,
  outlineVariant = Color(0xFF1D2231),
  error = ErrorCoral,
  onError = Color(0xFF2B050B),
)

val SonoraShapes = Shapes(
  extraSmall = RoundedCornerShape(6.dp),
  small = RoundedCornerShape(10.dp),
  medium = RoundedCornerShape(16.dp),
  large = RoundedCornerShape(22.dp),
  extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun SonoraTheme(
  content: @Composable () -> Unit,
) {
  MaterialTheme(
    colorScheme = SonoraDarkColorScheme,
    typography = SonoraTypography,
    shapes = SonoraShapes,
    content = content,
  )
}
