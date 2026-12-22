package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

@Composable
fun MyApplicationTheme(
    themeMode: AppThemeMode = AppThemeController.currentMode,
    content: @Composable () -> Unit
) {
    AppThemeController.currentMode = themeMode
    val scheme = if (themeMode == AppThemeMode.LIGHT) {
        lightColorScheme(
            primary = GotoincOrange,
            onPrimary = Color.White,
            primaryContainer = Color(0xFFFFE7D1),
            onPrimaryContainer = Color(0xFF2E1D12),
            secondary = Color(0xFF059669),
            onSecondary = Color.White,
            secondaryContainer = Color(0xFFCBF0D2),
            onSecondaryContainer = Color(0xFF10231C),
            tertiary = Color(0xFF2563EB),
            onTertiary = Color.White,
            tertiaryContainer = Color(0xFFDCEEFF),
            onTertiaryContainer = Color(0xFF0F2540),
            background = Color(0xFFF5F8F6),
            onBackground = Color(0xFF10231C),
            surface = Color(0xFFFFFFFF),
            onSurface = Color(0xFF10231C),
            surfaceVariant = Color(0xFFEDF3EF),
            onSurfaceVariant = Color(0xFF476356),
            outline = Color(0xFFDCE7E0),
            outlineVariant = Color(0xFFDCE7E0),
            error = Color(0xFFE11D48),
            onError = Color.White
        )
    } else {
        darkColorScheme(
            primary = GotoincOrange,
            onPrimary = Color.White,
            primaryContainer = Color(0xFF2A1D17),
            onPrimaryContainer = Color(0xFFFFEDD5),
            secondary = Color(0xFF34D399),
            onSecondary = Color(0xFF06251B),
            secondaryContainer = Color(0xFF13362A),
            onSecondaryContainer = Color(0xFFECFDF5),
            tertiary = Color(0xFF38BDF8),
            onTertiary = Color(0xFF062032),
            tertiaryContainer = Color(0xFF102438),
            onTertiaryContainer = Color(0xFFE0F2FE),
            background = Color(0xFF09100E),
            onBackground = Color(0xFFECFDF5),
            surface = Color(0xFF121C19),
            onSurface = Color(0xFFECFDF5),
            surfaceVariant = Color(0xFF172420),
            onSurfaceVariant = Color(0xFFA7C4B6),
            outline = Color(0xFF23332C),
            outlineVariant = Color(0xFF23332C),
            error = Color(0xFFF43F5E),
            onError = Color.White
        )
    }

    MaterialTheme(
        colorScheme = scheme,
        typography = Typography,
        content = content
    )
}
