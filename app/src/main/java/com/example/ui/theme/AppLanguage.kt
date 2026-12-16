package com.example.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class AppLanguage(val code: String, val label: String) {
    TH("TH", "ไทย"),
    EN("EN", "ENG")
}

val LocalAppLanguage = compositionLocalOf { AppLanguage.TH }
val LocalOnLanguageChange = compositionLocalOf<(AppLanguage) -> Unit> { {} }

@Composable
fun tr(th: String, en: String): String {
    return if (LocalAppLanguage.current == AppLanguage.TH) th else en
}

fun AppLanguage.tr(th: String, en: String): String {
    return if (this == AppLanguage.TH) th else en
}

fun translateMealType(mealType: String, lang: AppLanguage): String {
    val trimmed = mealType.trim()
    return if (lang == AppLanguage.EN) {
        when {
            trimmed.contains("เช้า") || trimmed.equals("Breakfast", ignoreCase = true) -> "Breakfast"
            trimmed.contains("กลางวัน") || trimmed.contains("เที่ยง") || trimmed.equals("Lunch", ignoreCase = true) -> "Lunch"
            trimmed.contains("เย็น") || trimmed.contains("ค่ำ") || trimmed.equals("Dinner", ignoreCase = true) -> "Dinner"
            trimmed.contains("ว่าง") || trimmed.contains("เสริม") || trimmed.equals("Snack", ignoreCase = true) -> "Snack"
            trimmed.contains("ก่อนซ้อม") -> "Pre-Workout"
            trimmed.contains("หลังซ้อม") -> "Post-Workout"
            else -> trimmed
        }
    } else {
        when {
            trimmed.equals("Breakfast", ignoreCase = true) -> "มื้อเช้า"
            trimmed.equals("Lunch", ignoreCase = true) -> "มื้อกลางวัน"
            trimmed.equals("Dinner", ignoreCase = true) -> "มื้อเย็น"
            trimmed.equals("Snack", ignoreCase = true) -> "อาหารว่าง"
            else -> trimmed
        }
    }
}

@Composable
fun LanguageTogglePill(
    modifier: Modifier = Modifier,
    language: AppLanguage = LocalAppLanguage.current,
    onLanguageChange: (AppLanguage) -> Unit = LocalOnLanguageChange.current
) {
    val pillShape = RoundedCornerShape(50)
    Row(
        modifier = modifier
            .clip(pillShape)
            .background(CrystalGlassWell)
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(listOf(CrystalRimTop, CrystalRimBottom)),
                shape = pillShape
            )
            .padding(3.dp)
            .testTag("language_toggle_pill"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        AppLanguage.entries.forEach { option ->
            val isSelected = option == language
            val bgColor by animateColorAsState(
                targetValue = if (isSelected) CrystalIce else Color.Transparent,
                animationSpec = tween(200),
                label = "lang_pill_bg"
            )
            val txtColor by animateColorAsState(
                targetValue = if (isSelected) TextOnCrystal else TextSecondary,
                animationSpec = tween(200),
                label = "lang_pill_text"
            )
            Box(
                modifier = Modifier
                    .defaultMinSize(minHeight = 30.dp)
                    .clip(pillShape)
                    .background(bgColor)
                    .clickable { onLanguageChange(option) }
                    .padding(horizontal = 10.dp, vertical = 5.dp)
                    .testTag("lang_option_${option.code.lowercase()}"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = option.code,
                    color = txtColor,
                    fontFamily = ChillaxRoundedDisplayFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
fun ThemeTogglePill(
    modifier: Modifier = Modifier,
    themeMode: AppThemeMode = LocalAppThemeMode.current,
    onThemeModeChange: (AppThemeMode) -> Unit = LocalOnThemeModeChange.current
) {
    val nextMode = if (themeMode == AppThemeMode.DARK) AppThemeMode.LIGHT else AppThemeMode.DARK
    val isLight = themeMode == AppThemeMode.LIGHT
    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(CircleShape)
            .clickable { onThemeModeChange(nextMode) }
            .testTag("theme_toggle_pill"),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(CrystalGlassWell)
                .border(1.dp, SpecularBorder, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isLight) Icons.Filled.DarkMode else Icons.Filled.LightMode,
                contentDescription = if (isLight) "Switch to Dark Mode" else "Switch to Light Mode",
                tint = GotoincOrange,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
