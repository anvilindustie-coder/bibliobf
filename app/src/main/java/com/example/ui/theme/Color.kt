package com.example.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

// =========================================================================
// CLEAN, STUDENT-FRIENDLY LIGHT BLUE & CRISP SLATE PALETTE
// Pure light blue, high contrast, non-glare, eye-safe for students
// Balanced, soothing dark mode (Slate 900 / Slate 800) without murky dark blues
// =========================================================================

// Core Light Blue Palette (Pure Light Sky Blue & Education Focused)
val AcademicBluePrimary = Color(0xFF0EA5E9) // Luminous, pure Sky Blue (light, vibrant, friendly)
val RoyalBluePrimary = Color(0xFF38BDF8)   // Brilliant Light Blue Accent
val SkyBlueLight = Color(0xFF38BDF8)       // Glowing Sky Blue
val SkyBlueContainer = Color(0xFFE0F2FE)   // Soft Light Blue Container
val SkyBlueOnContainer = Color(0xFF0369A1) // Readable Blue text on light container
val IndigoDark = Color(0xFF0F172A)         // Slate 900 Dark Neutral Background (comfortable, eye-safe)

// Backgrounds & Card Surfaces (Balanced for non-glare Light & Deep Dark)
val LightBackground = Color(0xFFF8FAFC)    // Clean, crisp, eye-safe canvas
val LightGlassBackground = LightBackground
val LightGlassSurface = Color(0xFFFFFFFF)  // Pure clean card
val LightGlassSurfaceCard = Color(0xFFFFFFFF)
val LightGlassBorder = Color(0xFFE2E8F0)   // Crisp subtle border
val LightGlassBorderHighlight = Color(0xFFBAE6FD) // Light blue highlight

val DarkBackground = Color(0xFF0F172A)     // Clean slate 900 (soothing, readable, never muddy or pitch black)
val DarkGlassBackground = DarkBackground
val DarkGlassSurface = Color(0xFF1E293B)   // Slate 800 card surface
val DarkGlassSurfaceCard = Color(0xFF1E293B)
val DarkGlassBorder = Color(0xFF334155)    // Clean defined border
val DarkGlassBorderHighlight = Color(0xFF38BDF8)

val SlateSurfaceLight = LightGlassSurface
val SlateSurfaceDark = DarkGlassSurface

// Aliases for seamless compatibility
val SlateBluePrimary = AcademicBluePrimary
val SlateBlueContainer = Color(0xFFE0F2FE)
val SlateBlueDark = IndigoDark
val SlateBlueGlow = Color(0xFF38BDF8)
val SlateBlueBorder = Color(0xFFE2E8F0)

val ElectricBluePrimary = AcademicBluePrimary
val ElectricBlueGlow = Color(0xFF38BDF8)
val DeepSapphireNight = IndigoDark
val MidnightCobalt = Color(0xFF1E293B)
val SoftSkyGlow = Color(0xFFE0F2FE)

val BibliobfGreenPrimary = AcademicBluePrimary
val BibliobfGreenDark = IndigoDark
val BibliobfGreenLight = SoftSkyGlow
val BibliobfGreenContainer = Color(0xFF1E293B)
val BibliobfOnGreenContainer = Color(0xFFF8FAFC)

val BibliobfBluePrimary = AcademicBluePrimary
val BibliobfBlueDark = IndigoDark
val BibliobfBlueLight = SoftSkyGlow
val BibliobfBlueContainer = Color(0xFF1E293B)
val BibliobfOnBlueContainer = Color(0xFFE0F2FE)

// Purposeful accents (sober & clean)
val BibliobfGreen = Color(0xFF10B981)
val BibliobfRed = Color(0xFFEF4444)
val BibliobfRedContainer = Color(0xFFFEE2E2)
val BibliobfRedDark = Color(0xFFB91C1C)

val BibliobfYellow = Color(0xFFF59E0B) // Warm Amber Gold for stars and trophies
val AmberGlow = Color(0xFFF59E0B)
val BibliobfYellowContainer = Color(0xFFFEF3C7)
val BibliobfYellowDark = Color(0xFFD97706)

val BibliobfBlue = Color(0xFF0EA5E9)
val BibliobfCyan = Color(0xFF06B6D4)
val BibliobfPurple = Color(0xFF6366F1)
val BibliobfPurpleContainer = Color(0xFFEEF2FF)
val BibliobfPurpleDark = Color(0xFF4338CA)
val BibliobfPurpleGradient = Brush.linearGradient(listOf(Color(0xFF38BDF8), Color(0xFF0EA5E9)))

val BibliobfOrange = Color(0xFFF97316)
val BibliobfOrangeContainer = Color(0xFFFFEDD5)

val BibliobfTeal = Color(0xFF14B8A6)
val BibliobfTealContainer = Color(0xFFCCFBF1)

// Typography Colors
val DarkTextPrimary = Color(0xFFF8FAFC)
val DarkTextSecondary = Color(0xFF94A3B8)
val DarkTextTertiary = Color(0xFF64748B)

val LightTextPrimary = Color(0xFF0F172A)
val LightTextSecondary = Color(0xFF475569)
val LightTextTertiary = Color(0xFF94A3B8)

val SurfaceLight = LightGlassBackground
val SurfaceCard = LightGlassSurfaceCard
val SurfaceSubtle = Color(0xFFF1F5F9)
val SurfacePane = Color(0xFFF8FAFC)
val BorderSubtle = Color(0xFFE2E8F0)
val BorderInput = Color(0xFFCBD5E1)
val TextPrimary = DarkTextPrimary
val TextSecondary = DarkTextSecondary
val TextTertiary = DarkTextTertiary

val DeepSapphireDark = IndigoDark
val ElectricBlueDark = Color(0xFF0EA5E9)
val LiquidBlueGradientColor = Color(0xFF0EA5E9)
val DarkCardBg = Color(0xFF1E293B)

val LightSurface = LightGlassSurface
val LightSurfaceCard = LightGlassSurfaceCard
val LightBorder = LightGlassBorder

val LiquidBlueGradient = Brush.linearGradient(
    listOf(Color(0xFF38BDF8), Color(0xFF0EA5E9))
)

val LiquidPurpleBlueGradient = Brush.linearGradient(
    listOf(Color(0xFF38BDF8), Color(0xFF0EA5E9))
)

val GlassFrostDarkGradient = Brush.linearGradient(
    listOf(Color(0xFF1E293B), Color(0xFF0F172A))
)

val GlassFrostLightGradient = Brush.linearGradient(
    listOf(Color(0xFFFFFFFF), Color(0xFFF8FAFC))
)
