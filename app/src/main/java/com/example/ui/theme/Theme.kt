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
            primaryContainer = Color(0xFFFFF3EB),
            onPrimaryContainer = GotoincOrangeDark,
            secondary = Color(0xFF16A34A),
            onSecondary = Color.White,
            secondaryContainer = Color(0xFFEFFAEF),
            onSecondaryContainer = Color(0xFF15803D),
            tertiary = Color(0xFFD97706),
            onTertiary = Color.White,
            background = Color(0xFFF7F8FA),
            onBackground = Color(0xFF141416),
            surface = Color(0xFFFFFFFF),
            onSurface = Color(0xFF141416),
            surfaceVariant = Color(0xFFF1F3F8),
            onSurfaceVariant = Color(0xFF686B75),
            outline = Color(0xFFE6E8EF),
            outlineVariant = Color(0xFFE6E8EF),
            error = Color(0xFFE11D48),
            onError = Color.White
        )
    } else {
        darkColorScheme(
            primary = GotoincOrange,
            onPrimary = Color.White,
            primaryContainer = Color(0xFF252529),
            onPrimaryContainer = GotoincOrangeLight,
            secondary = Color(0xFF4ADE80),
            onSecondary = Color(0xFF0A140E),
            secondaryContainer = Color(0xFF161619),
            onSecondaryContainer = Color(0xFF4ADE80),
            tertiary = Color(0xFFF5A623),
            onTertiary = Color.White,
            background = Color(0xFF121214),
            onBackground = Color(0xFFFFFFFF),
            surface = Color(0xFF1C1C1F),
            onSurface = Color(0xFFFFFFFF),
            surfaceVariant = Color(0xFF252529),
            onSurfaceVariant = Color(0xFF9A9AA2),
            outline = Color(0xFF2C2C31),
            outlineVariant = Color(0xFF2C2C31),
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
