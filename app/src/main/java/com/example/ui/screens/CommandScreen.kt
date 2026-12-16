package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.MealEntity
import com.example.data.local.SeedData
import com.example.data.model.DailySummary
import com.example.data.model.DeviceSource
import com.example.data.model.EnergyStatus
import com.example.data.model.GeminiChatMessage
import com.example.data.model.HealthConstants
import com.example.data.model.TomorrowPlanSummary
import com.example.ui.components.AddCustomMealDialog
import com.example.ui.components.HabitStreakItem
import com.example.ui.components.HydrationCircularWidget
import com.example.ui.components.TelemetryPeriodMode
import com.example.ui.components.buildMonthlyPeriods
import com.example.ui.components.buildWeeklyPeriods
import com.example.ui.components.computePeriodEnergyNutritionSummary
import com.example.ui.theme.EmeraldMist
import com.example.ui.theme.SoftCoralRose
import com.example.ui.theme.WarmChampagne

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
    onOpenMedical: () -> Unit = {},
    onOpenIceCard: () -> Unit = onOpenMedical,
    isSheetSyncing: Boolean = false,
    sheetSyncStatus: String? = null,
    lastSheetSyncTime: String? = null,
    onSyncGoogleSheet: () -> Unit = {},
    latestCurveSummary: com.example.data.health.CurveSummary? = null,
    onOpenWorkoutCurve: () -> Unit = {},
    userName: String = ""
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
    var showQuickAddMealDialog by remember { mutableStateOf(false) }

    val weeklyPeriods = remember(dailySummaries, allMeals) { buildWeeklyPeriods(dailySummaries, allMeals) }
    val monthlyPeriods = remember(dailySummaries, allMeals) { buildMonthlyPeriods(dailySummaries, allMeals) }
    var selectedWeekKey by remember(weeklyPeriods) { mutableStateOf(weeklyPeriods.firstOrNull()?.key ?: "") }
    var selectedMonthKey by remember(monthlyPeriods) { mutableStateOf(monthlyPeriods.firstOrNull()?.key ?: "") }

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

    if (showQuickAddMealDialog) {
        AddCustomMealDialog(
            selectedDate = currentSummary.date,
            onDismiss = { showQuickAddMealDialog = false },
            onSaveMeal = { name, calories, protein, carbs, fat, sodium, mealType ->
                onAddMeal(name, calories, protein, carbs, fat, sodium, mealType)
                showQuickAddMealDialog = false
            }
        )
    }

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
            item {
                CommandTopBar(
                    onOpenMedical = onOpenMedical,
                    onOpenReelShowcase = onOpenReelShowcase,
                    onOpenInsights = onOpenInsights,
                    onOpenSettings = onOpenSettings,
                    selectedDate = currentSummary.date,
                    userName = userName
                )
            }

            item {
                GotoincKpiSparklineStrip(
                    dailySummaries = dailySummaries,
                    exactIntake = exactIntake,
                    exactTdee = exactTdee,
                    exactProtein = exactProtein,
                    proteinTarget = proteinTarget,
                    currentSummary = currentSummary,
                    latestCurveSummary = latestCurveSummary,
                    onNavigateToNutrition = onNavigateToNutrition,
                    onOpenWorkoutCurve = onOpenWorkoutCurve
                )
            }

            item {
                CommandQuickActionStrip(
                    onOpenAiSnap = onOpenAiSnap,
                    onOpenQuickAddMeal = { showQuickAddMealDialog = true },
                    onOpenWorkoutCurve = onOpenWorkoutCurve,
                    onOpenIceCard = onOpenIceCard
                )
            }

            if (dailySummaries.isNotEmpty()) {
                item {
                    CommandPeriodFilterSection(
                        periodMode = periodMode,
                        onSelectMode = { periodMode = it },
                        dailySummaries = dailySummaries,
                        currentDate = currentSummary.date,
                        onSelectDate = onSelectDate,
                        weeklyPeriods = weeklyPeriods,
                        selectedWeekKey = activeWeek?.key ?: "",
                        onSelectWeekKey = { selectedWeekKey = it },
                        monthlyPeriods = monthlyPeriods,
                        selectedMonthKey = activeMonth?.key ?: "",
                        onSelectMonthKey = { selectedMonthKey = it }
                    )
                }
            }

            item {
                HeroEnergyBalanceCard(
                    activePeriodSummary = activePeriodSummary,
                    currentSummary = currentSummary,
                    isMultiPeriod = isMultiPeriod,
                    exactIntake = exactIntake,
                    exactProtein = exactProtein,
                    proteinRemaining = proteinRemaining,
                    exactCarbs = exactCarbs,
                    exactFat = exactFat,
                    exactSugar = exactSugar,
                    exactSodium = exactSodium,
                    exactTef = exactTef,
                    exactTdee = exactTdee,
                    exactNetBalance = exactNetBalance,
                    exactStatus = exactStatus,
                    statusAccent = statusAccent
                )
            }

            item {
                GotoincDailyScheduleCard(
                    waterIntakeMl = waterIntakeMl,
                    exactProtein = exactProtein,
                    proteinTarget = proteinTarget,
                    exactIntake = exactIntake,
                    exactTdee = exactTdee,
                    todayMeals = todayMeals,
                    currentSummary = currentSummary,
                    latestCurveSummary = latestCurveSummary,
                    onAddWater = onAddWater,
                    onOpenQuickAddMeal = { showQuickAddMealDialog = true },
                    onOpenAiSnap = onOpenAiSnap,
                    onNavigateToNutrition = onNavigateToNutrition,
                    onOpenWorkoutCurve = onOpenWorkoutCurve
                )
            }

            item {
                BentoMetricsRow(
                    isMultiPeriod = isMultiPeriod,
                    exactProtein = exactProtein,
                    proteinTarget = proteinTarget,
                    proteinPct = proteinPct,
                    proteinRemaining = proteinRemaining,
                    activePeriodSummary = activePeriodSummary,
                    currentSummary = currentSummary,
                    onNavigateToNutrition = onNavigateToNutrition,
                    onOpenInsights = onOpenInsights
                )
            }

            if (latestCurveSummary != null) {
                item {
                    WorkoutCurveQuickBanner(
                        latestSummary = latestCurveSummary,
                        onOpenWorkoutCurve = onOpenWorkoutCurve
                    )
                }
            }

            item {
                AnalyticsHubSection(
                    periodMode = periodMode,
                    selectedChartTab = selectedChartTab,
                    onSelectChartTab = { selectedChartTab = it },
                    chartSummaries = chartSummaries,
                    allMeals = allMeals,
                    selectedDate = selectedDate,
                    onSelectDate = onSelectDate,
                    onOpenAiSnap = onOpenAiSnap
                )
            }

            item {
                DailyMealsHealthConnectCard(
                    todayMeals = todayMeals,
                    currentDate = currentSummary.date,
                    exactIntake = exactIntake,
                    exactTdee = exactTdee,
                    isGoogleHealthSyncing = isGoogleHealthSyncing,
                    onDeleteMeal = onDeleteMeal,
                    onOpenAiSnap = onOpenAiSnap,
                    onSyncToGoogleHealth = onSyncToGoogleHealth,
                    onOpenEcosystemGuide = onOpenEcosystemGuide
                )
            }

            item {
                HydrationCircularWidget(
                    waterIntakeMl = waterIntakeMl,
                    targetMl = 3000,
                    streakDays = habitItems.firstOrNull { it.id == "habit_hydration" }?.streakDays ?: 6,
                    onAddWater = onAddWater,
                    onResetWater = onResetWater
                )
            }

            if (tomorrowPlan != null) {
                item {
                    TomorrowActionPlanCard(
                        tomorrowPlan = tomorrowPlan,
                        onToggleTomorrowSlot = onToggleTomorrowSlot
                    )
                }
            }

            item {
                GeminiCoachChatCard(
                    geminiChatMessages = geminiChatMessages,
                    isGeminiTyping = isGeminiTyping,
                    chatInput = chatInput,
                    onChatInputChange = { chatInput = it },
                    onSendGeminiMessage = onSendGeminiMessage
                )
            }
        }
    }
}
