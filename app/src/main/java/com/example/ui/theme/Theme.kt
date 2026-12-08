package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val DarkObsidianCrystalColorScheme = darkColorScheme(
    primary = CrystalIce,
    onPrimary = TextOnCrystal,
    primaryContainer = CrystalGlassElevated,
    onPrimaryContainer = CrystalIceLight,
    secondary = EmeraldMist,
    onSecondary = TextOnCrystal,
    secondaryContainer = CrystalGlassWell,
    onSecondaryContainer = EmeraldMist,
    tertiary = WarmChampagne,
    onTertiary = TextOnCrystal,
    background = ObsidianDeep,
    onBackground = TextPrimary,
    surface = ObsidianCard,
    onSurface = TextPrimary,
    surfaceVariant = CrystalGlassElevated,
    onSurfaceVariant = TextSecondary,
    outline = SpecularBorder,
    outlineVariant = CrystalDivider,
    error = SoftCoralRose,
    onError = TextOnCrystal
)

@Composable
fun MyApplicationTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = DarkObsidianCrystalColorScheme,
        typography = Typography,
        content = content
    )
}
