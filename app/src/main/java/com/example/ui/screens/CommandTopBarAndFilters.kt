package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.MovieFilter
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.DailySummary
import com.example.data.model.EnergyStatus
import com.example.ui.components.CrystalIconButton
import com.example.ui.components.CrystalPeriodModeSelector
import com.example.ui.components.CrystalPeriodOptionRibbon
import com.example.ui.components.CrystalSurfaceWell
import com.example.ui.components.PeriodOption
import com.example.ui.components.TelemetryPeriodMode
import com.example.ui.theme.ChillaxRoundedDisplayFamily
import com.example.ui.theme.CrystalGlassElevated
import com.example.ui.theme.CrystalGlassWell
import com.example.ui.theme.CrystalIce
import com.example.ui.theme.CrystalIceDark
import com.example.ui.theme.CrystalIceLight
import com.example.ui.theme.CrystalRimBottom
import com.example.ui.theme.CrystalRimTop
import com.example.ui.theme.EmeraldMist
import com.example.ui.theme.GotoincOrange
import com.example.ui.theme.GotoincOrangeLight
import com.example.ui.theme.LanguageTogglePill
import com.example.ui.theme.OutfitBodyFamily
import com.example.ui.theme.SoftCoralRose
import com.example.ui.theme.SpecularBorder
import com.example.ui.theme.TextOnCrystal
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.ThemeTogglePill
import com.example.ui.theme.WarmChampagne
import com.example.ui.theme.tr

private fun formatGotoincTopDate(isoDate: String): String {
    val parts = isoDate.split("-")
    if (parts.size != 3) return isoDate.ifBlank { "Today" }
    val monthNames = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    val m = parts[1].toIntOrNull()?.coerceIn(1, 12) ?: return isoDate
    val d = parts[2].toIntOrNull() ?: return isoDate
    return "${monthNames[m - 1]} $d, ${parts[0]}"
}

@Composable
internal fun CommandTopBar(
    onOpenMedical: () -> Unit,
    onOpenReelShowcase: () -> Unit,
    @Suppress("UNUSED_PARAMETER") onOpenInsights: () -> Unit = {},
    onOpenSettings: () -> Unit,
    selectedDate: String = "",
    userName: String = ""
) {
    val firstName = rememberFirstName(userName)
    val initial = firstName.firstOrNull()?.uppercaseChar()?.toString() ?: "P"

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(CrystalGlassElevated)
                    .border(1.dp, SpecularBorder, RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.CalendarToday,
                    contentDescription = null,
                    tint = TextSecondary,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = formatGotoincTopDate(selectedDate),
                    color = TextSecondary,
                    fontFamily = OutfitBodyFamily,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ThemeTogglePill()
                LanguageTogglePill()
                CrystalIconButton(
                    icon = Icons.Filled.LocalHospital,
                    contentDescription = tr("สุขภาพและประวัติการแพทย์", "Medical & Records"),
                    onClick = onOpenMedical,
                    tint = SoftCoralRose,
                    accentBorder = SoftCoralRose.copy(alpha = 0.45f),
                    sizeDp = 34.dp,
                    testTag = "open_medical_button"
                )
                CrystalIconButton(
                    icon = Icons.Filled.MovieFilter,
                    contentDescription = tr("สรุปรายเดือน Reel", "Monthly Reel"),
                    onClick = onOpenReelShowcase,
                    tint = WarmChampagne,
                    accentBorder = WarmChampagne.copy(alpha = 0.45f),
                    sizeDp = 34.dp,
                    testTag = "open_reel_showcase_button"
                )
                CrystalIconButton(
                    icon = Icons.Filled.Tune,
                    contentDescription = tr("ตั้งค่า", "Settings"),
                    onClick = onOpenSettings,
                    tint = TextSecondary,
                    sizeDp = 34.dp,
                    testTag = "open_settings_button"
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(listOf(GotoincOrangeLight, GotoincOrange))
                    )
                    .border(2.dp, SpecularBorder, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = initial,
                    color = Color.White,
                    fontFamily = ChillaxRoundedDisplayFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 19.sp
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tr("สวัสดี, $firstName", "Hey, $firstName"),
                    color = TextPrimary,
                    fontFamily = ChillaxRoundedDisplayFamily,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = tr("พร้อมพิชิตเป้าแคลอรี่ & โปรตีนวันนี้หรือยัง!", "Ready for new wins? Crush it!"),
                    color = TextSecondary,
                    fontFamily = OutfitBodyFamily,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private fun rememberFirstName(rawName: String): String {
    val cleaned = rawName.trim().substringBefore('@').substringBefore(' ').trim()
    return if (cleaned.isNotBlank()) cleaned else "Pasit"
}

/**
 * 1-Tap Manual Quick Action Strip matching HealthHub manual workflows.
 * All 4 action tiles enforce >= 48.dp touch targets and clean Thai labels.
 */
@Composable
internal fun CommandQuickActionStrip(
    onOpenAiSnap: () -> Unit,
    onOpenQuickAddMeal: () -> Unit,
    onOpenWorkoutCurve: () -> Unit,
    onOpenIceCard: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("command_quick_action_strip"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            QuickActionTile(
                label = tr("📸 AI Snap ถ่ายรูปอาหาร", "📸 AI Snap Meal"),
                isPrimary = true,
                accent = CrystalIce,
                testTag = "quick_action_ai_snap",
                onClick = onOpenAiSnap,
                modifier = Modifier.weight(1f)
            )
            QuickActionTile(
                label = tr("+ เพิ่มมื้อด่วน", "+ Quick Add Meal"),
                isPrimary = false,
                accent = EmeraldMist,
                testTag = "quick_action_add_meal",
                onClick = onOpenQuickAddMeal,
                modifier = Modifier.weight(1f)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            QuickActionTile(
                label = tr("🏃 กราฟวิ่งล่าสุด", "🏃 Latest Run Curve"),
                isPrimary = false,
                accent = CrystalIceLight,
                testTag = "quick_action_workout_curve",
                onClick = onOpenWorkoutCurve,
                modifier = Modifier.weight(1f)
            )
            QuickActionTile(
                label = tr("🆘 บัตรฉุกเฉิน 2 วินาที", "🆘 2-Sec ICE Card"),
                isPrimary = false,
                accent = SoftCoralRose,
                testTag = "quick_action_ice_card",
                onClick = onOpenIceCard,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun QuickActionTile(
    label: String,
    isPrimary: Boolean,
    accent: Color,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(16.dp)
    val bgBrush = if (isPrimary) {
        Brush.linearGradient(listOf(CrystalIceLight, CrystalIce, CrystalIceDark))
    } else {
        Brush.verticalGradient(listOf(CrystalGlassElevated, CrystalGlassWell))
    }
    val borderBrush = if (isPrimary) {
        Brush.linearGradient(listOf(Color.White.copy(alpha = 0.65f), CrystalIceLight))
    } else {
        Brush.linearGradient(listOf(accent.copy(alpha = 0.42f), CrystalRimBottom))
    }

    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .testTag(testTag)
            .clip(shape)
            .background(bgBrush)
            .border(1.dp, borderBrush, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (isPrimary) TextOnCrystal else TextPrimary,
            fontFamily = ChillaxRoundedDisplayFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun CommandPeriodFilterSection(
    periodMode: TelemetryPeriodMode,
    onSelectMode: (TelemetryPeriodMode) -> Unit,
    dailySummaries: List<DailySummary>,
    currentDate: String,
    onSelectDate: (String) -> Unit,
    weeklyPeriods: List<PeriodOption>,
    selectedWeekKey: String,
    onSelectWeekKey: (String) -> Unit,
    monthlyPeriods: List<PeriodOption>,
    selectedMonthKey: String,
    onSelectMonthKey: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CrystalPeriodModeSelector(
            selectedMode = periodMode,
            onSelectMode = onSelectMode
        )

        when (periodMode) {
            TelemetryPeriodMode.DAILY -> {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(dailySummaries.take(31), key = { it.date }) { daySummary ->
                        val isSelected = daySummary.date == currentDate
                        val shortLabel = daySummary.date.takeLast(5).replace("-", "/")
                        val dotColor = when (daySummary.status) {
                            EnergyStatus.DEFICIT -> EmeraldMist
                            EnergyStatus.MAINTENANCE -> WarmChampagne
                            EnergyStatus.SURPLUS -> SoftCoralRose
                        }
                        val pillShape = RoundedCornerShape(14.dp)
                        Row(
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("date_selector_${daySummary.date}")
                                .clip(pillShape)
                                .background(
                                    if (isSelected) {
                                        Brush.linearGradient(listOf(CrystalIceLight, CrystalIce))
                                    } else {
                                        Brush.verticalGradient(listOf(CrystalGlassElevated, CrystalGlassWell))
                                    }
                                )
                                .border(
                                    width = 1.dp,
                                    brush = Brush.linearGradient(
                                        if (isSelected) listOf(Color.White.copy(alpha = 0.7f), CrystalIceLight)
                                        else listOf(CrystalRimTop.copy(alpha = 0.3f), CrystalRimBottom)
                                    ),
                                    shape = pillShape
                                )
                                .clickable { onSelectDate(daySummary.date) }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(if (isSelected) TextOnCrystal else dotColor)
                            )
                            Text(
                                text = shortLabel,
                                color = if (isSelected) TextOnCrystal else TextPrimary,
                                fontFamily = ChillaxRoundedDisplayFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
                                maxLines = 1
                            )
                        }
                    }
                }
            }
            TelemetryPeriodMode.WEEKLY -> {
                CrystalPeriodOptionRibbon(
                    options = weeklyPeriods,
                    selectedKey = selectedWeekKey,
                    onSelectKey = onSelectWeekKey
                )
            }
            TelemetryPeriodMode.MONTHLY -> {
                CrystalPeriodOptionRibbon(
                    options = monthlyPeriods,
                    selectedKey = selectedMonthKey,
                    onSelectKey = onSelectMonthKey
                )
            }
        }
    }
}

@Composable
internal fun HeroMetricWell(
    label: String,
    value: String,
    sub: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    CrystalSurfaceWell(
        modifier = modifier,
        cornerRadius = 15.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                color = TextTertiary,
                fontFamily = OutfitBodyFamily,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                color = accent,
                fontFamily = ChillaxRoundedDisplayFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = sub,
                color = TextSecondary,
                fontFamily = OutfitBodyFamily,
                fontSize = 9.sp,
                style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
