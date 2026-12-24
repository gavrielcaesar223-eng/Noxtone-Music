package com.example.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

// Core Obsidian Minimalist Surfaces
val ObsidianVoid = Color(0xFF090A0F)
val ObsidianSurface = Color(0xFF10121A)
val ObsidianSurfaceVariant = Color(0xFF171A25)
val ObsidianCard = Color(0xFF151823)
val ObsidianCardElevated = Color(0xFF1C2030)
val ObsidianBorder = Color(0xFF262B3D)

// Crisp Typography Colors
val TextPrimary = Color(0xFFF4F6FB)
val TextSecondary = Color(0xFF9AA3B8)
val TextTertiary = Color(0xFF636C85)

// Luminous Minimalist Accents
val AuroraCyan = Color(0xFF2EE6D6)
val AuroraIndigo = Color(0xFF6C63FF)
val AuroraViolet = Color(0xFF9C6CFF)
val AuroraRose = Color(0xFFFF6B8B)
val AuroraAmber = Color(0xFFFFB86C)
val AuroraMint = Color(0xFF34D399)
val AuroraSky = Color(0xFF38BDF8)
val FossYellow = Color(0xFFFACC15)

val ErrorCoral = Color(0xFFFF5C75)

// Curated Gradient Palettes for Minimalist Atmosphere
val SonoraBrandGradient = Brush.linearGradient(
  colors = listOf(AuroraCyan, AuroraIndigo, AuroraViolet)
)

val SonoraPlayButtonGradient = Brush.linearGradient(
  colors = listOf(AuroraCyan, Color(0xFF4F8BFF))
)

val SonoraAmbientHeaderGradient = Brush.verticalGradient(
  colors = listOf(
    Color(0xFF1A1F38),
    Color(0xFF10131F),
    ObsidianVoid
  )
)

val SonoraGlassGradient = Brush.verticalGradient(
  colors = listOf(
    Color(0xE61A1E2E),
    Color(0xF5111420)
  )
)

data class AccentPalette(
  val start: Color,
  val end: Color,
) {
  val brush: Brush
    get() = Brush.linearGradient(listOf(start, end))
}

val SonoraAccentPalettes = listOf(
  AccentPalette(Color(0xFF0F766E), Color(0xFF4F46E5)), // Teal -> Indigo
  AccentPalette(Color(0xFF312E81), Color(0xFF9333EA)), // Deep Indigo -> Violet
  AccentPalette(Color(0xFF9F1239), Color(0xFFEA580C)), // Rose -> Amber
  AccentPalette(Color(0xFF0369A1), Color(0xFF0D9488)), // Sky -> Teal
  AccentPalette(Color(0xFF4338CA), Color(0xFFEC4899)), // Indigo -> Pink
  AccentPalette(Color(0xFF1E293B), Color(0xFF334155)), // Slate Minimal
)

fun accentPaletteFor(index: Int): AccentPalette {
  val safeIndex = ((index % SonoraAccentPalettes.size) + SonoraAccentPalettes.size) % SonoraAccentPalettes.size
  return SonoraAccentPalettes[safeIndex]
}
