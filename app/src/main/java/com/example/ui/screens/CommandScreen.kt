package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoGraph
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.filled.MovieFilter
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.example.data.local.MealEntity
import com.example.data.local.SeedData
import com.example.data.model.DailySummary
import com.example.data.model.DeviceSource
import com.example.data.model.EnergyStatus
import com.example.data.model.GeminiChatMessage
import com.example.data.model.HealthConstants
import com.example.data.model.TomorrowPlanSummary
import com.example.ui.components.BodyCompTrendChart
import com.example.ui.components.CrystalBadge
import com.example.ui.components.CrystalCard
import com.example.ui.components.CrystalIconButton
import com.example.ui.components.CrystalPeriodModeSelector
import com.example.ui.components.CrystalPeriodOptionRibbon
import com.example.ui.components.CrystalPill
import com.example.ui.components.CrystalProgressBar
import com.example.ui.components.CrystalSectionHeader
import com.example.ui.components.CrystalSurfaceWell
import com.example.ui.components.HabitStreakItem
import com.example.ui.components.HydrationCircularWidget
import com.example.ui.components.SleepRecoveryTrendChart
import com.example.ui.components.SwipeableDailyMealsCarousel
import com.example.ui.components.TelemetryPeriodMode
import com.example.ui.components.WeeklyEnergyBalanceChart
import com.example.ui.components.WeeklyMacronutrientChart
import com.example.ui.components.buildMonthlyPeriods
import com.example.ui.components.buildWeeklyPeriods
import com.example.ui.components.computePeriodEnergyNutritionSummary
import com.example.ui.components.formatNutrientNumber
import com.example.ui.theme.ChillaxRoundedDisplayFamily
import com.example.ui.theme.CrystalDivider
import com.example.ui.theme.CrystalGlassElevated
import com.example.ui.theme.CrystalGlassWell
import com.example.ui.theme.CrystalIce
import com.example.ui.theme.CrystalIceDark
import com.example.ui.theme.CrystalIceLight
import com.example.ui.theme.CrystalRimBottom
import com.example.ui.theme.CrystalRimTop
import com.example.ui.theme.CrystalViolet
import com.example.ui.theme.EmeraldMist
import com.example.ui.theme.LanguageTogglePill
import com.example.ui.theme.OutfitBodyFamily
import com.example.ui.theme.SoftCoralRose
import com.example.ui.theme.SpecularBorder
import com.example.ui.theme.TextOnCrystal
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.WarmChampagne
import com.example.ui.theme.tr
import java.util.Locale
import kotlin.math.round

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommandScreen(
    dailySummaries: List<DailySummary>,
    todayMeals: List<MealEntity>,
    allMeals: List<MealEntity> = todayMeals,
    selectedDate: String = "2026-10-23",
    onSelectDate: (String) -> Unit = {},
    tomorrowPlan: TomorrowPlanSummary? = null,
    onToggleTomorrowSlot: (String) -> Unit = {},
    geminiChatMessages: List<GeminiChatMessage> = emptyList(),
    isGeminiTyping: Boolean = false,
    onSendGeminiMessage: (String) -> Unit = {},
    isGoogleHealthSyncing: Boolean = false,
    googleHealthSyncStatus: String = "พร้อมซิงค์รายการอาหารเข้า Google Health Connect",
    lastGoogleHealthSyncTime: String? = "23/10/2026, 20:15",
    onSyncToGoogleHealth: () -> Unit = {},
    onReadExpenditureFromHealthConnect: () -> Unit = {},
    habitItems: List<HabitStreakItem> = emptyList(),
    waterIntakeMl: Int = 2250,
    onAddWater: (Int) -> Unit = {},
    onResetWater: () -> Unit = {},
    onToggleHabit: (String) -> Unit = {},
    onAddMeal: (name: String, calories: Int, protein: Double, carbs: Double, fat: Double, sodium: Int, mealType: String) -> Unit,
    onDeleteMeal: (Long) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenInsights: () -> Unit,
    onOpenAiSnap: () -> Unit = {},
    onOpenEcosystemGuide: () -> Unit = {},
    onOpenReelShowcase: () -> Unit = {},
    onNavigateToNutrition: () -> Unit = {},
    isSheetSyncing: Boolean = false,
    sheetSyncStatus: String? = null,
    lastSheetSyncTime: String? = null,
    onSyncGoogleSheet: () -> Unit = {}
) {
    val currentSummary = dailySummaries.firstOrNull { it.date == selectedDate }
        ?: dailySummaries.firstOrNull()
        ?: SeedData.initialDailySummaries.first().let {
            DailySummary(
                date = it.date,
                intakeKcal = it.intakeKcal,
                carbsG = it.carbsG,
                fatG = it.fatG,
                proteinG = it.proteinG,
                sodiumMg = it.sodiumMg,
                activeBurnKcal = it.activeBurnKcal,
                workoutTitle = it.workoutTitle,
                weightKg = it.weightKg,
                weightSource = DeviceSource.EVOLT_360,
                smmKg = it.smmKg,
                bodyFatPct = it.bodyFatPct,
                aptCm = it.aptCm,
                sleepHrvMs = it.sleepHrvMs,
                sleepScore = it.sleepScore,
                sugarG = it.sugarG
            )
        }

    var chatInput by remember { mutableStateOf("") }
    var selectedChartTab by remember { mutableIntStateOf(0) }
    var periodMode by remember { mutableStateOf(TelemetryPeriodMode.DAILY) }

    val weeklyPeriods = remember(dailySummaries, allMeals) {
        buildWeeklyPeriods(dailySummaries, allMeals)
    }
    val monthlyPeriods = remember(dailySummaries, allMeals) {
        buildMonthlyPeriods(dailySummaries, allMeals)
    }
    var selectedWeekKey by remember(weeklyPeriods) {
        mutableStateOf(weeklyPeriods.firstOrNull()?.key ?: "")
    }
    var selectedMonthKey by remember(monthlyPeriods) {
        mutableStateOf(monthlyPeriods.firstOrNull()?.key ?: "")
    }

    val activeWeek = weeklyPeriods.firstOrNull { it.key == selectedWeekKey } ?: weeklyPeriods.firstOrNull()
    val activeMonth = monthlyPeriods.firstOrNull { it.key == selectedMonthKey } ?: monthlyPeriods.firstOrNull()
    val isMultiPeriod = periodMode != TelemetryPeriodMode.DAILY

    val activePeriodSummary = remember(
        periodMode, currentSummary, todayMeals, dailySummaries, allMeals, activeWeek, activeMonth
    ) {
        when (periodMode) {
            TelemetryPeriodMode.DAILY -> computePeriodEnergyNutritionSummary(
                mode = TelemetryPeriodMode.DAILY,
                periodTitleTh = "รายวัน • ${currentSummary.date}",
                periodTitleEn = "DAILY • ${currentSummary.date}",
                targetDates = listOf(currentSummary.date),
                summaries = listOf(currentSummary),
                allMeals = todayMeals
            )
            TelemetryPeriodMode.WEEKLY -> computePeriodEnergyNutritionSummary(
                mode = TelemetryPeriodMode.WEEKLY,
                periodTitleTh = activeWeek?.labelTh ?: "รายสัปดาห์",
                periodTitleEn = activeWeek?.labelEn ?: "Weekly",
                targetDates = activeWeek?.dates ?: listOf(currentSummary.date),
                summaries = dailySummaries,
                allMeals = allMeals
            )
            TelemetryPeriodMode.MONTHLY -> computePeriodEnergyNutritionSummary(
                mode = TelemetryPeriodMode.MONTHLY,
                periodTitleTh = activeMonth?.labelTh ?: "รายเดือน",
                periodTitleEn = activeMonth?.labelEn ?: "Monthly",
                targetDates = activeMonth?.dates ?: listOf(currentSummary.date),
                summaries = dailySummaries,
                allMeals = allMeals
            )
        }
    }

    val chartSummaries = remember(periodMode, dailySummaries, activeWeek, activeMonth) {
        when (periodMode) {
            TelemetryPeriodMode.DAILY -> dailySummaries
            TelemetryPeriodMode.WEEKLY -> {
                val dateSet = activeWeek?.dates?.toSet().orEmpty()
                dailySummaries.filter { it.date in dateSet }.ifEmpty { dailySummaries }
            }
            TelemetryPeriodMode.MONTHLY -> {
                val dateSet = activeMonth?.dates?.toSet().orEmpty()
                dailySummaries.filter { it.date in dateSet }.ifEmpty { dailySummaries }
            }
        }
    }

    val exactIntake = activePeriodSummary.calIn
    val exactProtein = if (isMultiPeriod) activePeriodSummary.avgProteinG else activePeriodSummary.proteinG
    val exactCarbs = if (isMultiPeriod) activePeriodSummary.avgCarbsG else activePeriodSummary.carbsG
    val exactFat = if (isMultiPeriod) activePeriodSummary.avgFatG else activePeriodSummary.fatG
    val exactSugar = if (isMultiPeriod) activePeriodSummary.avgSugarG else activePeriodSummary.sugarG
    val exactSodium = if (isMultiPeriod) activePeriodSummary.avgSodiumMg else activePeriodSummary.sodiumMg
    val exactTef = activePeriodSummary.tef
    val exactTdee = activePeriodSummary.calOut
    val exactNetBalance = activePeriodSummary.calDeficit
    val exactStatus = activePeriodSummary.status
    val statusAccent = when (exactStatus) {
        EnergyStatus.DEFICIT -> EmeraldMist
        EnergyStatus.MAINTENANCE -> WarmChampagne
        EnergyStatus.SURPLUS -> SoftCoralRose
    }
    val proteinTarget = HealthConstants.TARGET_PROTEIN_G.toDouble()
    val proteinPct = (exactProtein / proteinTarget).toFloat().coerceIn(0f, 1f)
    val proteinRemaining = (proteinTarget - exactProtein).coerceAtLeast(0.0)

    PullToRefreshBox(
        isRefreshing = isSheetSyncing,
        onRefresh = onSyncGoogleSheet,
        modifier = Modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("dashboard_screen"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 118.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // =========================================================================
            // 1. CRYSTAL EXECUTIVE TOP BAR
            // =========================================================================
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    Brush.linearGradient(
                                        listOf(CrystalIceLight.copy(alpha = 0.25f), CrystalIceDark.copy(alpha = 0.35f))
                                    )
                                )
                                .border(
                                    1.dp,
                                    Brush.linearGradient(listOf(CrystalIceLight.copy(alpha = 0.65f), CrystalRimBottom)),
                                    RoundedCornerShape(12.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Bolt,
                                contentDescription = "HealthHub",
                                tint = CrystalIceLight,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "HEALTHHUB CRYSTAL",
                                color = CrystalIce,
                                fontFamily = ChillaxRoundedDisplayFamily,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.1.sp,
                                maxLines = 1
                            )
                            Text(
                                text = tr("ศูนย์ควบคุมสุขภาพ", "Command Center"),
                                color = TextPrimary,
                                fontFamily = ChillaxRoundedDisplayFamily,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LanguageTogglePill()
                        CrystalIconButton(
                            icon = Icons.Filled.MovieFilter,
                            contentDescription = tr("สรุปรายเดือน Reel", "Monthly Reel"),
                            onClick = onOpenReelShowcase,
                            tint = WarmChampagne,
                            accentBorder = WarmChampagne.copy(alpha = 0.45f),
                            sizeDp = 38.dp,
                            testTag = "open_reel_showcase_button"
                        )
                        CrystalIconButton(
                            icon = Icons.Filled.AutoGraph,
                            contentDescription = tr("อินไซต์", "Insights"),
                            onClick = onOpenInsights,
                            tint = CrystalIceLight,
                            sizeDp = 38.dp,
                            testTag = "open_insights_button"
                        )
                        CrystalIconButton(
                            icon = Icons.Filled.Tune,
                            contentDescription = tr("ตั้งค่า", "Settings"),
                            onClick = onOpenSettings,
                            tint = TextSecondary,
                            sizeDp = 38.dp,
                            testTag = "open_settings_button"
                        )
                    }
                }
            }

            // =========================================================================
            // 2. CRYSTAL PERIOD FILTER (DAILY / WEEKLY / MONTHLY) + SELECTOR RIBBON
            // =========================================================================
            if (dailySummaries.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        CrystalPeriodModeSelector(
                            selectedMode = periodMode,
                            onSelectMode = { periodMode = it }
                        )

                        when (periodMode) {
                            TelemetryPeriodMode.DAILY -> {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(dailySummaries.take(31), key = { it.date }) { daySummary ->
                                        val isSelected = daySummary.date == currentSummary.date
                                        val shortLabel = daySummary.date.takeLast(5).replace("-", "/")
                                        val dotColor = when (daySummary.status) {
                                            EnergyStatus.DEFICIT -> EmeraldMist
                                            EnergyStatus.MAINTENANCE -> WarmChampagne
                                            EnergyStatus.SURPLUS -> SoftCoralRose
                                        }
                                        val pillShape = RoundedCornerShape(14.dp)
                                        Row(
                                            modifier = Modifier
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
                                                .padding(horizontal = 12.dp, vertical = 8.dp),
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
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                            TelemetryPeriodMode.WEEKLY -> {
                                CrystalPeriodOptionRibbon(
                                    options = weeklyPeriods,
                                    selectedKey = activeWeek?.key ?: "",
                                    onSelectKey = { selectedWeekKey = it }
                                )
                            }
                            TelemetryPeriodMode.MONTHLY -> {
                                CrystalPeriodOptionRibbon(
                                    options = monthlyPeriods,
                                    selectedKey = activeMonth?.key ?: "",
                                    onSelectKey = { selectedMonthKey = it }
                                )
                            }
                        }
                    }
                }
            }

            // =========================================================================
            // 3. HERO ENERGY BALANCE CRYSTAL CARD (CAL IN • CAL OUT • CAL DEFICIT)
            // =========================================================================
            item {
                CrystalCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("energy_balance_card"),
                    cornerRadius = 26.dp,
                    accentGlow = statusAccent
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    text = tr(
                                        "CAL DEFICIT / สุทธิ • ${activePeriodSummary.periodTitleTh}",
                                        "CAL DEFICIT / NET • ${activePeriodSummary.periodTitleEn}"
                                    ),
                                    color = TextSecondary,
                                    fontFamily = OutfitBodyFamily,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    letterSpacing = 0.4.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(
                                    verticalAlignment = Alignment.Bottom,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = if (exactNetBalance > 0) "+$exactNetBalance" else "$exactNetBalance",
                                        color = statusAccent,
                                        fontFamily = ChillaxRoundedDisplayFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 36.sp,
                                        lineHeight = 38.sp
                                    )
                                    Text(
                                        text = "kcal",
                                        color = TextSecondary,
                                        fontFamily = OutfitBodyFamily,
                                        fontSize = 14.sp,
                                        modifier = Modifier.padding(bottom = 5.dp)
                                    )
                                }
                                if (isMultiPeriod) {
                                    val fatStr = String.format(Locale.US, "%+.2f kg", activePeriodSummary.estFatKg)
                                    Text(
                                        text = tr(
                                            "เฉลี่ย ${if (activePeriodSummary.avgCalDeficit > 0) "+" else ""}${activePeriodSummary.avgCalDeficit} kcal/วัน • Est. Fat $fatStr",
                                            "Avg ${if (activePeriodSummary.avgCalDeficit > 0) "+" else ""}${activePeriodSummary.avgCalDeficit} kcal/d • Est. Fat $fatStr"
                                        ),
                                        color = statusAccent.copy(alpha = 0.9f),
                                        fontFamily = OutfitBodyFamily,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                            CrystalBadge(status = exactStatus)
                        }

                        // Optical Intake vs TDEE Ratio Meter
                        val intakeRatio = if (exactTdee > 0) (exactIntake.toFloat() / exactTdee.toFloat()).coerceIn(0f, 1.3f) else 0f
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            CrystalProgressBar(
                                progress = intakeRatio.coerceIn(0f, 1f),
                                accentColor = statusAccent,
                                height = 8.dp
                            )
                            Text(
                                text = if (isMultiPeriod) {
                                    tr(
                                        "รวม ${activePeriodSummary.daysCount} วัน • Active ${activePeriodSummary.activeBurn} + TEF $exactTef kcal • ${activePeriodSummary.mealsCount} มื้อ",
                                        "${activePeriodSummary.daysCount} days • Active ${activePeriodSummary.activeBurn} + TEF $exactTef kcal • ${activePeriodSummary.mealsCount} meals"
                                    )
                                } else {
                                    tr(
                                        "BMR ${HealthConstants.BMR_KCAL} + NEAT ${HealthConstants.NEAT_KCAL} + TEF $exactTef + Active ${currentSummary.activeBurnKcal} kcal",
                                        "BMR ${HealthConstants.BMR_KCAL} + NEAT ${HealthConstants.NEAT_KCAL} + TEF $exactTef + Active ${currentSummary.activeBurnKcal} kcal"
                                    )
                                },
                                color = TextTertiary,
                                fontFamily = OutfitBodyFamily,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        // 3-Column Recessed Glass KPI Well Row: Cal In • Cal Out • Sodium/Sugar
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            HeroMetricWell(
                                label = tr("Cal In (รับเข้า)", "Cal In"),
                                value = "$exactIntake",
                                sub = if (isMultiPeriod) {
                                    tr("เฉลี่ย ${activePeriodSummary.avgCalIn}/วัน", "avg ${activePeriodSummary.avgCalIn}/d")
                                } else {
                                    "C ${formatNutrientNumber(exactCarbs)} • F ${formatNutrientNumber(exactFat)}"
                                },
                                accent = CrystalIceLight,
                                modifier = Modifier.weight(1f)
                            )
                            HeroMetricWell(
                                label = tr("Cal Out (เผาผลาญ)", "Cal Out"),
                                value = "$exactTdee",
                                sub = if (isMultiPeriod) {
                                    tr("เฉลี่ย ${activePeriodSummary.avgCalOut}/วัน", "avg ${activePeriodSummary.avgCalOut}/d")
                                } else {
                                    "TEF +$exactTef kcal"
                                },
                                accent = WarmChampagne,
                                modifier = Modifier.weight(1f)
                            )
                            HeroMetricWell(
                                label = if (isMultiPeriod) tr("โซเดียม/วัน", "Na / day") else tr("โซเดียม", "Sodium"),
                                value = "${exactSodium}",
                                sub = "mg • ${tr("น้ำตาล", "Sug")} ${formatNutrientNumber(exactSugar)}g",
                                accent = if (exactSodium > HealthConstants.MAX_SODIUM_MG) SoftCoralRose else EmeraldMist,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // =========================================================================
            // 4. BENTO ROW: PROTEIN PACE + BODY COMP & RECOVERY
            // =========================================================================
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Left Bento: Protein Pace
                    CrystalCard(
                        modifier = Modifier.weight(1f),
                        cornerRadius = 22.dp,
                        accentGlow = if (exactProtein >= proteinTarget) EmeraldMist else CrystalIce,
                        onClick = onNavigateToNutrition
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (isMultiPeriod) tr("โปรตีนเฉลี่ย/วัน", "Avg Protein/d") else tr("โปรตีนวันนี้", "Protein"),
                                    color = TextSecondary,
                                    fontFamily = OutfitBodyFamily,
                                    fontSize = 11.sp
                                )
                                CrystalPill(
                                    text = "${(proteinPct * 100).toInt()}%",
                                    accentColor = if (exactProtein >= proteinTarget) EmeraldMist else CrystalIce
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = formatNutrientNumber(exactProtein),
                                    color = if (exactProtein >= proteinTarget) EmeraldMist else CrystalIceLight,
                                    fontFamily = ChillaxRoundedDisplayFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 24.sp
                                )
                                Text(
                                    text = "/ ${HealthConstants.TARGET_PROTEIN_G}g",
                                    color = TextTertiary,
                                    fontFamily = OutfitBodyFamily,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(bottom = 3.dp)
                                )
                            }
                            CrystalProgressBar(
                                progress = proteinPct,
                                accentColor = if (exactProtein >= proteinTarget) EmeraldMist else CrystalIce,
                                height = 7.dp
                            )
                            Text(
                                text = if (isMultiPeriod) {
                                    tr(
                                        "ถึงเป้า ${activePeriodSummary.proteinGoalDays}/${activePeriodSummary.daysCount} วัน • รวม ${formatNutrientNumber(activePeriodSummary.proteinG)}g",
                                        "Goal ${activePeriodSummary.proteinGoalDays}/${activePeriodSummary.daysCount}d • Total ${formatNutrientNumber(activePeriodSummary.proteinG)}g"
                                    )
                                } else if (proteinRemaining <= 0.5) {
                                    tr("ถึงเป้ากล้ามเนื้อแล้ว", "Daily target achieved")
                                } else {
                                    tr("ขาดอีก ${formatNutrientNumber(proteinRemaining)}g", "${formatNutrientNumber(proteinRemaining)}g remaining")
                                },
                                color = if (proteinRemaining <= 0.5) EmeraldMist else TextSecondary,
                                fontFamily = OutfitBodyFamily,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Right Bento: Body Composition & Pelvis APT + Recovery
                    CrystalCard(
                        modifier = Modifier
                            .weight(1f)
                            .testTag("weight_kpi_card"),
                        cornerRadius = 22.dp,
                        accentGlow = CrystalViolet,
                        onClick = onOpenInsights
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = tr("ร่างกาย & APT", "Body & APT"),
                                    color = TextSecondary,
                                    fontFamily = OutfitBodyFamily,
                                    fontSize = 11.sp
                                )
                                Box(modifier = Modifier.testTag("apt_kpi_card")) {
                                    CrystalPill(
                                        text = "APT ${String.format(Locale.US, "%.1f", currentSummary.aptCm)}",
                                        accentColor = CrystalViolet
                                    )
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = String.format(Locale.US, "%.1f", currentSummary.weightKg),
                                    color = TextPrimary,
                                    fontFamily = ChillaxRoundedDisplayFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 24.sp
                                )
                                Text(
                                    text = "kg",
                                    color = TextTertiary,
                                    fontFamily = OutfitBodyFamily,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(bottom = 3.dp)
                                )
                            }
                            Text(
                                text = "Fat ${String.format(Locale.US, "%.1f", currentSummary.bodyFatPct)}% • SMM ${String.format(Locale.US, "%.1f", currentSummary.smmKg)}kg",
                                color = TextSecondary,
                                fontFamily = OutfitBodyFamily,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "HRV ${currentSummary.sleepHrvMs}ms • Sleep ${currentSummary.sleepScore}",
                                color = CrystalViolet,
                                fontFamily = OutfitBodyFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // =========================================================================
            // 5. UNIFIED CRYSTAL ANALYTICS HUB (DECLUTTERED SEGMENTED CHART SWITCHER)
            // =========================================================================
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    CrystalSectionHeader(
                        title = when (periodMode) {
                            TelemetryPeriodMode.WEEKLY -> tr("วิเคราะห์แนวโน้มรายสัปดาห์", "Weekly Telemetry Analytics")
                            TelemetryPeriodMode.MONTHLY -> tr("วิเคราะห์แนวโน้มรายเดือน", "Monthly Telemetry Analytics")
                            TelemetryPeriodMode.DAILY -> tr("วิเคราะห์แนวโน้ม 7 วัน", "7-Day Telemetry Analytics")
                        },
                        subtitle = tr("สลับดูกราฟพลังงาน มาโคร ร่างกาย และการนอน", "Switch between Energy, Macros, Body & Sleep"),
                        icon = Icons.Filled.AutoGraph,
                        accentColor = CrystalIce
                    )

                    val chartTabs = listOf(
                        tr("พลังงาน", "Energy"),
                        tr("มาโคร", "Macros"),
                        tr("ร่างกาย", "Body"),
                        tr("การนอน", "Sleep")
                    )
                    CrystalSurfaceWell(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 16.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            chartTabs.forEachIndexed { idx, label ->
                                val isActive = selectedChartTab == idx
                                val bg by animateColorAsState(
                                    targetValue = if (isActive) CrystalIce else Color.Transparent,
                                    animationSpec = tween(200),
                                    label = "chart_tab_bg"
                                )
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(bg)
                                        .clickable { selectedChartTab = idx }
                                        .padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = label,
                                        color = if (isActive) TextOnCrystal else TextSecondary,
                                        fontFamily = ChillaxRoundedDisplayFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    AnimatedContent(
                        targetState = selectedChartTab,
                        transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(180)) },
                        label = "dashboard_chart_switcher"
                    ) { tab ->
                        when (tab) {
                            0 -> WeeklyEnergyBalanceChart(summaries = chartSummaries)
                            1 -> WeeklyMacronutrientChart(
                                summaries = chartSummaries,
                                allMeals = allMeals,
                                selectedDate = selectedDate,
                                onSelectDate = onSelectDate,
                                onOpenCameraTracker = onOpenAiSnap
                            )
                            2 -> BodyCompTrendChart(
                                summaries = chartSummaries,
                                selectedDate = selectedDate,
                                onSelectDate = onSelectDate
                            )
                            else -> SleepRecoveryTrendChart(
                                summaries = chartSummaries,
                                selectedDate = selectedDate,
                                onSelectDate = onSelectDate
                            )
                        }
                    }
                }
            }

            // =========================================================================
            // 6. DAILY MEALS + HEALTH CONNECT CRYSTAL BRIDGE
            // =========================================================================
            item {
                CrystalCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("daily_meals_and_health_sync_card")
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CrystalSectionHeader(
                            title = tr(
                                "มื้ออาหารวันนี้ (${todayMeals.size})",
                                "Today's Meals (${todayMeals.size})"
                            ),
                            subtitle = currentSummary.date,
                            icon = Icons.Filled.Restaurant,
                            accentColor = EmeraldMist,
                            trailing = {
                                CrystalPill(text = "$exactIntake kcal", accentColor = CrystalIce)
                            }
                        )

                        if (todayMeals.isNotEmpty()) {
                            SwipeableDailyMealsCarousel(
                                meals = todayMeals,
                                onDeleteMeal = onDeleteMeal
                            )
                        } else {
                            CrystalSurfaceWell(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = onOpenAiSnap
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = tr(
                                            "ยังไม่ได้บันทึกมื้ออาหาร แตะเพื่อสแกนด้วย AI",
                                            "No meals logged yet. Tap to snap with AI."
                                        ),
                                        color = TextSecondary,
                                        fontFamily = OutfitBodyFamily,
                                        fontSize = 12.sp
                                    )
                                    CrystalPill(text = tr("+ เพิ่ม", "+ Add"), accentColor = CrystalIce)
                                }
                            }
                        }

                        // Compact Crystal Health Connect SDK Strip
                        CrystalSurfaceWell(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 14.dp,
                            accentColor = EmeraldMist
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = "Health Connect",
                                        tint = EmeraldMist,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "Health Connect • TDEE $exactTdee",
                                        color = EmeraldMist,
                                        fontFamily = ChillaxRoundedDisplayFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.testTag("dashboard_health_connect_expenditure_readout")
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(EmeraldMist.copy(alpha = 0.18f))
                                            .border(1.dp, EmeraldMist.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                                            .clickable(enabled = !isGoogleHealthSyncing) { onSyncToGoogleHealth() }
                                            .padding(horizontal = 9.dp, vertical = 5.dp)
                                            .testTag("dashboard_sync_google_health_button"),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Sync,
                                            contentDescription = null,
                                            tint = EmeraldMist,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = tr("ซิงค์", "Sync"),
                                            color = EmeraldMist,
                                            fontFamily = ChillaxRoundedDisplayFamily,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.testTag("dashboard_health_connect_nutrient_push_readout")
                                        )
                                    }
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(CrystalGlassElevated)
                                            .border(1.dp, CrystalDivider, RoundedCornerShape(10.dp))
                                            .clickable { onOpenEcosystemGuide() }
                                            .padding(horizontal = 9.dp, vertical = 5.dp)
                                            .testTag("open_ecosystem_guide_button"),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Hub,
                                            contentDescription = null,
                                            tint = CrystalIceLight,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = tr("แอป", "Apps"),
                                            color = CrystalIceLight,
                                            fontFamily = ChillaxRoundedDisplayFamily,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.testTag("dashboard_read_expenditure_button")
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // =========================================================================
            // 7. COMPACT CRYSTAL HYDRATION WIDGET
            // =========================================================================
            item {
                HydrationCircularWidget(
                    waterIntakeMl = waterIntakeMl,
                    targetMl = 3000,
                    streakDays = habitItems.firstOrNull { it.id == "habit_hydration" }?.streakDays ?: 6,
                    onAddWater = onAddWater,
                    onResetWater = onResetWater
                )
            }

            // =========================================================================
            // 8. TOMORROW ACTION PLAN
            // =========================================================================
            if (tomorrowPlan != null) {
                item {
                    CrystalCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("tomorrow_action_plan_card"),
                        accentGlow = WarmChampagne
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CrystalSectionHeader(
                                title = tr("แผนปฏิบัติการพรุ่งนี้", "Tomorrow's Action Plan"),
                                subtitle = tomorrowPlan.targetDateLabel,
                                icon = Icons.Filled.EventAvailable,
                                accentColor = WarmChampagne,
                                trailing = {
                                    CrystalPill(
                                        text = "${tomorrowPlan.recommendedIntakeKcal} kcal",
                                        accentColor = WarmChampagne
                                    )
                                }
                            )

                            CrystalSurfaceWell(
                                modifier = Modifier.fillMaxWidth(),
                                cornerRadius = 14.dp,
                                accentColor = WarmChampagne
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    tomorrowPlan.keyFocusPoints.forEach { point ->
                                        Text(
                                            text = point,
                                            color = TextPrimary,
                                            fontFamily = OutfitBodyFamily,
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                tomorrowPlan.scheduleSlots.forEach { slot ->
                                    CrystalSurfaceWell(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("tomorrow_slot_${slot.id}"),
                                        cornerRadius = 14.dp,
                                        accentColor = if (slot.isCompleted) EmeraldMist else null,
                                        onClick = { onToggleTomorrowSlot(slot.id) }
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .padding(end = 8.dp),
                                                verticalArrangement = Arrangement.spacedBy(3.dp)
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Text(
                                                        text = slot.timeBlock,
                                                        color = CrystalIceLight,
                                                        fontFamily = ChillaxRoundedDisplayFamily,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 11.sp,
                                                        maxLines = 1
                                                    )
                                                    CrystalPill(text = slot.targetMetric, accentColor = EmeraldMist)
                                                }
                                                Text(
                                                    text = slot.title,
                                                    color = if (slot.isCompleted) EmeraldMist else TextPrimary,
                                                    fontFamily = ChillaxRoundedDisplayFamily,
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontSize = 13.sp
                                                )
                                            }
                                            Checkbox(
                                                checked = slot.isCompleted,
                                                onCheckedChange = { onToggleTomorrowSlot(slot.id) },
                                                modifier = Modifier.size(36.dp),
                                                colors = CheckboxDefaults.colors(
                                                    checkedColor = EmeraldMist,
                                                    checkmarkColor = TextOnCrystal,
                                                    uncheckedColor = TextSecondary
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // =========================================================================
            // 9. GEMINI AI HEALTH COACH CRYSTAL CHAT
            // =========================================================================
            item {
                CrystalCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("gemini_coach_chat_card"),
                    accentGlow = CrystalViolet
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CrystalSectionHeader(
                            title = tr("โค้ชสุขภาพ Gemini AI", "Gemini AI Coach"),
                            subtitle = tr("วิเคราะห์จากข้อมูลโภชนาการและการซ้อมจริง", "Context-aware metabolic guidance"),
                            icon = Icons.Filled.AutoAwesome,
                            accentColor = CrystalViolet,
                            trailing = {
                                CrystalPill(text = "Gemini 3.8", accentColor = CrystalViolet)
                            }
                        )

                        val quickPrompts = listOf(
                            tr("พรุ่งนี้ควรกินอะไรดี?", "What should I eat tomorrow?"),
                            tr("วิเคราะห์มื้ออาหารและโซเดียมวันนี้", "Analyze today's meals & sodium"),
                            tr("สรุปแนวโน้ม 7 วันจากชีต", "Summarize my 7-day trend")
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(quickPrompts) { prompt ->
                                Box(
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 36.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(CrystalViolet.copy(alpha = 0.14f))
                                        .border(1.dp, CrystalViolet.copy(alpha = 0.36f), RoundedCornerShape(12.dp))
                                        .clickable { onSendGeminiMessage(prompt) }
                                        .padding(horizontal = 12.dp, vertical = 7.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = prompt,
                                        color = TextPrimary,
                                        fontFamily = OutfitBodyFamily,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }

                        CrystalSurfaceWell(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 16.dp
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                geminiChatMessages.takeLast(3).forEach { msg ->
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(
                                                if (msg.isUser) CrystalIce.copy(alpha = 0.14f)
                                                else CrystalGlassElevated
                                            )
                                            .border(
                                                0.75.dp,
                                                if (msg.isUser) CrystalIce.copy(alpha = 0.32f) else CrystalDivider,
                                                RoundedCornerShape(12.dp)
                                            )
                                            .padding(11.dp)
                                    ) {
                                        Text(
                                            text = if (msg.isUser) {
                                                "${tr("คุณ", "You")} • ${msg.timestampLabel}"
                                            } else {
                                                "${tr("โค้ช Gemini", "Gemini Coach")} • ${msg.timestampLabel}"
                                            },
                                            color = if (msg.isUser) CrystalIceLight else CrystalViolet,
                                            fontFamily = ChillaxRoundedDisplayFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 10.sp
                                        )
                                        Spacer(modifier = Modifier.height(3.dp))
                                        Text(
                                            text = msg.message,
                                            color = TextPrimary,
                                            fontFamily = OutfitBodyFamily,
                                            fontSize = 12.sp,
                                            lineHeight = 18.sp
                                        )
                                    }
                                }

                                if (isGeminiTyping) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            color = CrystalViolet,
                                            strokeWidth = 2.dp
                                        )
                                        Text(
                                            text = tr("โค้ช Gemini กำลังวิเคราะห์...", "Gemini Coach is thinking..."),
                                            color = TextSecondary,
                                            fontFamily = OutfitBodyFamily,
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = chatInput,
                                onValueChange = { chatInput = it },
                                placeholder = {
                                    Text(
                                        tr("พิมพ์ถามโค้ช Gemini...", "Ask Gemini Coach..."),
                                        color = TextTertiary,
                                        fontSize = 12.sp
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("gemini_chat_input"),
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = TextPrimary,
                                    unfocusedTextColor = TextPrimary,
                                    focusedBorderColor = CrystalIce,
                                    unfocusedBorderColor = SpecularBorder,
                                    focusedContainerColor = CrystalGlassWell,
                                    unfocusedContainerColor = CrystalGlassWell
                                )
                            )
                            IconButton(
                                onClick = {
                                    if (chatInput.isNotBlank()) {
                                        onSendGeminiMessage(chatInput)
                                        chatInput = ""
                                    }
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        Brush.linearGradient(listOf(CrystalIceLight, CrystalIce))
                                    )
                                    .testTag("gemini_chat_send_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Send,
                                    contentDescription = tr("ส่งข้อความ", "Send to Gemini"),
                                    tint = TextOnCrystal
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroMetricWell(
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
                maxLines = 1
            )
            Text(
                text = value,
                color = accent,
                fontFamily = ChillaxRoundedDisplayFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                maxLines = 1
            )
            Text(
                text = sub,
                color = TextSecondary,
                fontFamily = OutfitBodyFamily,
                fontSize = 9.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
