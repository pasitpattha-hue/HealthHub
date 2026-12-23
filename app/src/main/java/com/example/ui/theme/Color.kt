package com.example.ui.theme

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

// =============================================================================
// GOTOINC BENTO DUAL-THEME DESIGN SYSTEM (DARK CHARCOAL + TANGERINE / LIGHT PASTEL)
// Inspired by Anna Kapustina for Gotoinc (Dribbble #24639771)
// =============================================================================

enum class AppThemeMode(val code: String) {
    DARK("DARK"),
    LIGHT("LIGHT")
}

object AppThemeController {
    var currentMode by mutableStateOf(AppThemeMode.DARK)
    val isLight: Boolean get() = currentMode == AppThemeMode.LIGHT
}

val LocalAppThemeMode = compositionLocalOf { AppThemeMode.DARK }
val LocalOnThemeModeChange = compositionLocalOf<(AppThemeMode) -> Unit> { {} }

// Brand & Semantic Core Accents (Gotoinc)
val GotoincOrange = Color(0xFFFF6B2C)
val GotoincOrangeLight = Color(0xFFFF8552)
val GotoincOrangeDark = Color(0xFFE55317)
val GotoincSky = Color(0xFF4A90E2)
val GotoincRose = Color(0xFFE879A9)
val GotoincAmber = Color(0xFFF5A623)

val GotoincLime: Color
    get() = if (AppThemeController.isLight) Color(0xFF22C55E) else Color(0xFF4ADE80)
val GotoincIndigo: Color
    get() = if (AppThemeController.isLight) Color(0xFF635BFF) else Color(0xFF7C6BFF)

// Contrasting Gotoinc Floating Bottom Dock
val GotoincDockSurface: Color
    get() = if (AppThemeController.isLight) Color(0xFF161619) else Color(0xFFFFFFFF)
val GotoincDockInactive: Color
    get() = if (AppThemeController.isLight) Color(0xFF9A9AA2) else Color(0xFF26262B)
val GotoincDockBorder: Color
    get() = if (AppThemeController.isLight) Color(0xFF2C2C31) else Color(0xFFE5E7EB)

// Bento Pastel Surfaces (Unified Mintday Palette — Light pastel / Dark tinted glass)
val GotoincPastelCalories: Color
    get() = if (AppThemeController.isLight) Color(0xFFCBF0D2) else Color(0xFF13362A)
val GotoincPastelProtein: Color
    get() = if (AppThemeController.isLight) Color(0xFFFFE7D1) else Color(0xFF2A1D17)
val GotoincPastelWater: Color
    get() = if (AppThemeController.isLight) Color(0xFFDCEEFF) else Color(0xFF102438)

val GotoincSparkBlueTop: Color
    get() = if (AppThemeController.isLight) Color(0xFFEDF5FF) else Color(0xFF182232)
val GotoincSparkBlueBottom: Color
    get() = if (AppThemeController.isLight) Color(0xFFDCEBFF) else Color(0xFF1E2D44)

val GotoincSparkAmberTop: Color
    get() = if (AppThemeController.isLight) Color(0xFFFFF6EB) else Color(0xFF261E16)
val GotoincSparkAmberBottom: Color
    get() = if (AppThemeController.isLight) Color(0xFFFFE9D2) else Color(0xFF332619)

val GotoincSparkPinkTop: Color
    get() = if (AppThemeController.isLight) Color(0xFFFDF0F6) else Color(0xFF281A24)
val GotoincSparkPinkBottom: Color
    get() = if (AppThemeController.isLight) Color(0xFFFADCEB) else Color(0xFF382131)

// Unified Matte Canvas & Surfaces (Reactive across Dark & Light — Mintday Bento Parity)
val ObsidianDeep: Color
    get() = if (AppThemeController.isLight) Color(0xFFF5F8F6) else Color(0xFF09100E)
val ObsidianNavy: Color
    get() = if (AppThemeController.isLight) Color(0xFFFFFFFF) else Color(0xFF121C19)
val ObsidianCard: Color
    get() = if (AppThemeController.isLight) Color(0xFFFFFFFF) else Color(0xFF121C19)

val CrystalGlassSurface: Color
    get() = if (AppThemeController.isLight) Color(0xFFFFFFFF) else Color(0xFF121C19)
val CrystalGlassElevated: Color
    get() = if (AppThemeController.isLight) Color(0xFFEDF3EF) else Color(0xFF172420)
val CrystalGlassWell: Color
    get() = if (AppThemeController.isLight) Color(0xFFECF2EE) else Color(0xFF0D1613)
val CrystalGlassDock: Color
    get() = GotoincDockSurface
val CrystalSheenLight: Color
    get() = if (AppThemeController.isLight) Color(0x00FFFFFF) else Color(0x05FFFFFF)
val CrystalSheenIce: Color
    get() = Color(0x1AFF6B2C)

// Crisp Hairline Borders
val SpecularBorder: Color
    get() = if (AppThemeController.isLight) Color(0xFFDCE7E0) else Color(0xFF23332C)
val SpecularHighlight: Color
    get() = if (AppThemeController.isLight) Color(0x0D000000) else Color(0x1FFFFFFF)
val CrystalRimTop: Color
    get() = if (AppThemeController.isLight) Color(0x33FF6B2C) else Color(0x40FF6B2C)
val CrystalRimBottom: Color
    get() = if (AppThemeController.isLight) Color(0x12000000) else Color(0x12FFFFFF)
val CrystalDivider: Color
    get() = if (AppThemeController.isLight) Color(0xFFE6E8EF) else Color(0xFF2C2C31)

// Backwards-compatible aliases
val SmokedCrystal: Color get() = CrystalGlassSurface
val SmokedCrystalElevated: Color get() = CrystalGlassElevated
val ClaySurfaceTop: Color get() = CrystalGlassElevated
val ClaySurfaceBottom: Color get() = CrystalGlassWell
val ClayShadowDark: Color
    get() = if (AppThemeController.isLight) Color(0x14000000) else Color(0xFF09090B)
val ClayHighlightLight: Color
    get() = if (AppThemeController.isLight) Color(0x14000000) else Color(0x14FFFFFF)
val ClayHighlightIce: Color
    get() = Color(0x40FF6B2C)

// Semantic Accents mapped to Gotoinc Tokens
val CrystalIce: Color get() = GotoincOrange
val CrystalIceLight: Color get() = GotoincOrangeLight
val CrystalIceDark: Color get() = GotoincOrangeDark
val CrystalIceText: Color
    get() = if (AppThemeController.isLight) Color(0xFFC2410C) else Color(0xFFFF8552)
val EmeraldMist: Color
    get() = if (AppThemeController.isLight) Color(0xFF15803D) else Color(0xFF4ADE80)
val EmeraldMistDark: Color get() = Color(0xFF15803D)
val WarmChampagne: Color
    get() = if (AppThemeController.isLight) Color(0xFFB45309) else Color(0xFFF5A623)
val SoftCoralRose: Color
    get() = if (AppThemeController.isLight) Color(0xFFBE123C) else Color(0xFFF43F5E)
val CrystalViolet: Color
    get() = if (AppThemeController.isLight) Color(0xFF5B4EFF) else Color(0xFF7C6BFF)
val CrystalTeal: Color
    get() = if (AppThemeController.isLight) Color(0xFF0D9488) else Color(0xFF2DD4BF)
val ClayLavender: Color get() = CrystalViolet
val ClayPeach: Color get() = GotoincOrangeLight

// Canonical Macro Tokens (shared across AI Snap & Weekly Macro Chart)
val MacroProtein: Color get() = CrystalIce
val MacroCarbs: Color get() = EmeraldMist
val MacroFat: Color get() = WarmChampagne

// Subtle Matte Ambient Glows
val CausticSapphireGlow: Color
    get() = if (AppThemeController.isLight) Color(0x0AFF6B2C) else Color(0x0CFF6B2C)
val CausticEmeraldGlow: Color
    get() = if (AppThemeController.isLight) Color(0x084ADE80) else Color(0x064ADE80)
val CausticVioletGlow: Color
    get() = if (AppThemeController.isLight) Color(0x087C6BFF) else Color(0x067C6BFF)

// High-Contrast Typography Hierarchy (WCAG AA compliant in both Light & Dark)
val TextPrimary: Color
    get() = if (AppThemeController.isLight) Color(0xFF10231C) else Color(0xFFECFDF5)
val TextSecondary: Color
    get() = if (AppThemeController.isLight) Color(0xFF525660) else Color(0xFFA2ACA7)
val TextTertiary: Color
    get() = if (AppThemeController.isLight) Color(0xFF5E6470) else Color(0xFF8A928E)
val TextOnCrystal: Color = Color(0xFFFFFFFF)
