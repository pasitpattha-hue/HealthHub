package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.data.health.HuaweiHealthStatus
import com.example.data.health.NutritionSyncDestination
import com.example.data.local.MealEntity
import com.example.data.model.DailySummary
import com.example.ui.components.AddCustomMealDialog
import com.example.ui.components.CrystalButton
import com.example.ui.components.CrystalCard
import com.example.ui.components.CrystalIconButton
import com.example.ui.components.CrystalPeriodModeSelector
import com.example.ui.components.CrystalPeriodOptionRibbon
import com.example.ui.components.CrystalPill
import com.example.ui.components.CrystalSectionHeader
import com.example.ui.components.CrystalSurfaceWell
import com.example.ui.components.DailyNutrientLineByLineCard
import com.example.ui.components.TelemetryPeriodMode
import com.example.ui.components.WeeklyMacronutrientChart
import com.example.ui.components.buildMonthlyPeriods
import com.example.ui.components.buildWeeklyPeriods
import com.example.ui.components.computePeriodEnergyNutritionSummary
import com.example.ui.theme.ChillaxRoundedDisplayFamily
import com.example.ui.theme.CrystalDivider
import com.example.ui.theme.CrystalGlassElevated
import com.example.ui.theme.CrystalGlassWell
import com.example.ui.theme.CrystalIce
import com.example.ui.theme.CrystalIceDark
import com.example.ui.theme.CrystalIceLight
import com.example.ui.theme.CrystalRimBottom
import com.example.ui.theme.CrystalRimTop
import com.example.ui.theme.EmeraldMist
import com.example.ui.theme.GotoincOrange
import com.example.ui.theme.LanguageTogglePill
import com.example.ui.theme.OutfitBodyFamily
import com.example.ui.theme.SpecularBorder
import com.example.ui.theme.TextOnCrystal
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.ThemeTogglePill
import com.example.ui.theme.WarmChampagne
import com.example.ui.theme.tr

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NutritionScreen(
    currentSummary: DailySummary,
    todayMeals: List<MealEntity>,
    allMeals: List<MealEntity> = todayMeals,
    dailySummaries: List<DailySummary> = emptyList(),
    selectedDate: String = currentSummary.date,
    onSelectDate: (String) -> Unit = {},
    isGoogleHealthSyncing: Boolean = false,
    googleHealthSyncStatus: String = "Ready to sync with Google Health",
    lastGoogleHealthSyncTime: String? = null,
    autoSyncGoogleHealth: Boolean = true,
    nutritionSyncDestination: NutritionSyncDestination = NutritionSyncDestination.HEALTH_CONNECT_ONLY,
    onSelectNutritionSyncDestination: (NutritionSyncDestination) -> Unit = {},
    onCleanupDuplicateHealthConnectMeals: () -> Unit = {},
    isHealthConnectAvailable: Boolean = false,
    hasHealthConnectPermission: Boolean = false,
    onSyncToGoogleHealth: () -> Unit = {},
    onReadExpenditureFromHealthConnect: () -> Unit = {},
    onToggleAutoSyncGoogleHealth: () -> Unit = {},
    onRequestHealthPermissions: () -> Unit = {},
    onSyncFullHistory: () -> Unit = {},
    huaweiHealthStatus: HuaweiHealthStatus = HuaweiHealthStatus(),
    isHuaweiHealthSyncing: Boolean = false,
    onConnectHuaweiHealth: () -> Unit = {},
    onSyncHuaweiHistory: () -> Unit = {},
    onCaptureMealPhotoWithGemini: (Bitmap) -> Unit = {},
    onOpenAiMealScanner: () -> Unit = {},
    onAddMeal: (name: String, calories: Int, protein: Double, carbs: Double, fat: Double, sodium: Int, mealType: String) -> Unit,
    onDeleteMeal: (Long) -> Unit,
    waterIntakeMl: Int = 2250,
    onAddWater: (Int) -> Unit = {},
    isSheetSyncing: Boolean = false,
    onSyncGoogleSheet: () -> Unit = {},
    expandHealthSyncInitial: Boolean = false,
    onOpenSettings: () -> Unit = {}
) {
    val context = LocalContext.current
    var showAddMealDialog by remember { mutableStateOf(false) }
    var periodMode by remember { mutableStateOf(TelemetryPeriodMode.DAILY) }
    var selectedMealFilter by remember { mutableStateOf(GotoincMealFilter.ALL) }
    var showNutrientMatrix by remember { mutableStateOf(false) }
    var showHealthSyncCard by remember(expandHealthSyncInitial, hasHealthConnectPermission, isHealthConnectAvailable) {
        mutableStateOf(expandHealthSyncInitial || (isHealthConnectAvailable && !hasHealthConnectPermission))
    }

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
                periodTitleEn = "Daily • ${currentSummary.date}",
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

    val activeMeals = if (isMultiPeriod) activePeriodSummary.mealsInPeriod else todayMeals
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

    if (showAddMealDialog) {
        AddCustomMealDialog(
            selectedDate = selectedDate,
            onDismiss = { showAddMealDialog = false },
            onSaveMeal = { name, cal, p, c, f, na, type ->
                onAddMeal(name, cal, p, c, f, na, type)
            }
        )
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap: Bitmap? ->
        if (bitmap != null) {
            onCaptureMealPhotoWithGemini(bitmap)
        }
    }
    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted: Boolean ->
        if (isGranted) {
            cameraLauncher.launch(null)
        }
    }

    PullToRefreshBox(
        isRefreshing = isSheetSyncing,
        onRefresh = onSyncGoogleSheet,
        modifier = Modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("nutrition_screen"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 118.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Gotoinc Header: Date + Theme/Language + "Your nutrition plan" + circular '+' CTA
            item {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = selectedDate,
                            color = TextSecondary,
                            fontFamily = OutfitBodyFamily,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ThemeTogglePill()
                            LanguageTogglePill()
                            CrystalIconButton(
                                icon = Icons.Filled.Settings,
                                contentDescription = tr("ตั้งค่า & อัปเดตแอป OTA", "Settings & OTA Update"),
                                onClick = onOpenSettings,
                                tint = CrystalIce,
                                accentBorder = CrystalIce.copy(alpha = 0.45f),
                                sizeDp = 34.dp,
                                testTag = "open_settings_button"
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = tr("แผนโภชนาการของคุณ", "Your nutrition plan"),
                                color = TextPrimary,
                                fontFamily = ChillaxRoundedDisplayFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 24.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = tr(
                                    "ดึงจอลงเพื่อซิงค์จาก 2026_HealthHub",
                                    "Pull down to sync from 2026_HealthHub"
                                ),
                                color = TextSecondary,
                                fontFamily = OutfitBodyFamily,
                                fontSize = 11.sp
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(GotoincOrange.copy(alpha = 0.12f))
                                .border(1.25.dp, GotoincOrange, CircleShape)
                                .clickable { showAddMealDialog = true },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = tr("เพิ่มมื้ออาหาร", "Add Meal"),
                                tint = GotoincOrange,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            // Gotoinc "Daily goals" 3-Ring Bento Grid (Calories, Protein, Water)
            item {
                val calTarget = if (isMultiPeriod) activePeriodSummary.avgCalOut.coerceAtLeast(1800) else activePeriodSummary.calOut.coerceAtLeast(1800)
                val calActual = if (isMultiPeriod) activePeriodSummary.avgCalIn else activePeriodSummary.calIn
                val protActual = if (isMultiPeriod) activePeriodSummary.avgProteinG else activePeriodSummary.proteinG
                GotoincDailyGoalsRingsRow(
                    caloriesIn = calActual,
                    caloriesTarget = calTarget,
                    proteinG = protActual,
                    waterIntakeMl = waterIntakeMl,
                    onAddWater = onAddWater
                )
            }

            // Compact 1-Row Capture Strip (Camera AI + AI Scanner + Custom Meal)
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CrystalButton(
                        text = tr("ถ่ายรูป", "Camera"),
                        icon = Icons.Default.CameraAlt,
                        isPrimary = true,
                        onClick = {
                            val hasPerm = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.CAMERA
                            ) == PackageManager.PERMISSION_GRANTED
                            if (hasPerm) {
                                cameraLauncher.launch(null)
                            } else {
                                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            }
                        },
                        modifier = Modifier.weight(1f),
                        testTag = "nutrition_camera_snap_button"
                    )
                    CrystalButton(
                        text = tr("AI สแกน", "AI Scan"),
                        icon = Icons.Default.AutoAwesome,
                        isPrimary = false,
                        onClick = onOpenAiMealScanner,
                        modifier = Modifier.weight(1f),
                        testTag = "nutrition_open_ai_snap_button"
                    )
                    CrystalButton(
                        text = tr("+ กรอกเอง", "+ Custom"),
                        icon = Icons.Default.Add,
                        isPrimary = false,
                        onClick = { showAddMealDialog = true },
                        modifier = Modifier.weight(1f),
                        testTag = "nutrition_open_custom_meal_dialog_button"
                    )
                }
            }

            // Crystal Period Mode Filter (Daily / Weekly / Monthly) + Selector Ribbon
            if (dailySummaries.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        CrystalPeriodModeSelector(
                            selectedMode = periodMode,
                            onSelectMode = { periodMode = it }
                        )

                        when (periodMode) {
                            TelemetryPeriodMode.DAILY -> {
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    items(dailySummaries, key = { it.date }) { day ->
                                        val isSelected = day.date == selectedDate
                                        val parts = day.date.split("-")
                                        val shortLabel = if (parts.size == 3) "${parts[2]}/${parts[1]}" else day.date
                                        val shape = RoundedCornerShape(14.dp)
                                        Column(
                                            modifier = Modifier
                                                .defaultMinSize(minWidth = 70.dp, minHeight = 50.dp)
                                                .clip(shape)
                                                .background(
                                                    if (isSelected) Brush.linearGradient(listOf(CrystalIceLight, CrystalIce))
                                                    else Brush.verticalGradient(listOf(CrystalGlassElevated, CrystalGlassWell))
                                                )
                                                .border(
                                                    1.dp,
                                                    if (isSelected) Color.White.copy(alpha = 0.65f) else CrystalRimTop.copy(alpha = 0.25f),
                                                    shape
                                                )
                                                .clickable { onSelectDate(day.date) }
                                                .padding(horizontal = 12.dp, vertical = 8.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.Center
                                        ) {
                                            Text(
                                                text = shortLabel,
                                                color = if (isSelected) TextOnCrystal else TextPrimary,
                                                fontFamily = ChillaxRoundedDisplayFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp
                                            )
                                            Text(
                                                text = "${day.intakeKcal} kcal",
                                                color = if (isSelected) TextOnCrystal.copy(alpha = 0.8f) else TextTertiary,
                                                fontFamily = OutfitBodyFamily,
                                                fontSize = 10.sp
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

            // Logged Meals Section (Gotoinc Filter Chips + Categorized Cards)
            item {
                CrystalSectionHeader(
                    title = when (periodMode) {
                        TelemetryPeriodMode.DAILY -> tr("มื้ออาหารวันนี้ (${activeMeals.size})", "Meal (${activeMeals.size})")
                        TelemetryPeriodMode.WEEKLY -> tr("มื้ออาหารในสัปดาห์ (${activeMeals.size})", "Weekly Meals (${activeMeals.size})")
                        TelemetryPeriodMode.MONTHLY -> tr("มื้ออาหารในเดือน (${activeMeals.size})", "Monthly Meals (${activeMeals.size})")
                    },
                    subtitle = tr(activePeriodSummary.periodTitleTh, activePeriodSummary.periodTitleEn),
                    icon = Icons.Filled.Restaurant,
                    accentColor = GotoincOrange,
                    trailing = {
                        CrystalPill(
                            text = "${activeMeals.sumOf { it.calories }} kcal",
                            accentColor = GotoincOrange
                        )
                    }
                )
            }

            if (activeMeals.isNotEmpty()) {
                item {
                    GotoincMealFilterChipsRow(
                        selected = selectedMealFilter,
                        onSelect = { selectedMealFilter = it }
                    )
                }
            }

            val filteredMeals = if (selectedMealFilter == GotoincMealFilter.ALL) {
                activeMeals
            } else {
                activeMeals.filter { resolveMealCategory(it.mealType) == selectedMealFilter }
            }

            if (filteredMeals.isEmpty()) {
                item {
                    CrystalCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("nutrition_empty_state_card"),
                        cornerRadius = 22.dp
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = tr(
                                    "ยังไม่มีรายการอาหารสำหรับช่วง ${activePeriodSummary.periodTitleTh}",
                                    "No meals logged for ${activePeriodSummary.periodTitleEn}"
                                ),
                                color = TextPrimary,
                                fontFamily = ChillaxRoundedDisplayFamily,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = tr(
                                    "ดึงจอลงเพื่อซิงค์จาก Google Sheet หรือกดถ่ายรูป/เพิ่มมื้อด้านบน",
                                    "Pull down to sync from Google Sheet or log a meal above"
                                ),
                                color = TextSecondary,
                                fontFamily = OutfitBodyFamily,
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            } else {
                item {
                    GotoincCategorizedMealsList(
                        meals = filteredMeals.take(30),
                        onDeleteMeal = onDeleteMeal
                    )
                }
            }

            // Period Macronutrient Breakdown Chart
            if (chartSummaries.isNotEmpty()) {
                item {
                    WeeklyMacronutrientChart(
                        summaries = chartSummaries,
                        allMeals = allMeals,
                        selectedDate = selectedDate,
                        onSelectDate = onSelectDate,
                        onOpenCameraTracker = onOpenAiMealScanner
                    )
                }
            }

            // Collapsible Deep Nutrient Matrix
            item {
                CrystalCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 22.dp) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clickable { showNutrientMatrix = !showNutrientMatrix },
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CrystalSectionHeader(
                                title = tr("สารอาหารเชิงลึก (มาโคร & โซเดียม)", "Deep Nutrient Matrix"),
                                subtitle = tr(activePeriodSummary.periodTitleTh, activePeriodSummary.periodTitleEn),
                                icon = Icons.Default.Restaurant,
                                accentColor = EmeraldMist,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = if (showNutrientMatrix) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = null,
                                tint = TextSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        AnimatedVisibility(visible = showNutrientMatrix) {
                            DailyNutrientLineByLineCard(
                                summary = currentSummary,
                                todayMeals = todayMeals,
                                periodSummary = activePeriodSummary
                            )
                        }
                    }
                }
            }

            // Collapsible Google Health Connect & Huawei HMS Sync Card
            item {
                CrystalCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("google_health_sync_card"),
                    cornerRadius = 22.dp,
                    accentGlow = EmeraldMist
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        val connLabel = when {
                            !isHealthConnectAvailable -> tr("ไม่พบ HC", "HC Missing")
                            hasHealthConnectPermission -> tr("เชื่อมต่อแล้ว", "Connected")
                            else -> tr("รอขอสิทธิ์", "Needs Auth")
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clickable { showHealthSyncCard = !showHealthSyncCard },
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CrystalSectionHeader(
                                title = tr("ซิงค์ Health Connect & Huawei", "Health Connect & Huawei Sync"),
                                subtitle = if (autoSyncGoogleHealth) "Auto 15m • $connLabel" else connLabel,
                                icon = Icons.Default.Favorite,
                                accentColor = EmeraldMist,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = if (showHealthSyncCard) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = null,
                                tint = TextSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        AnimatedVisibility(visible = showHealthSyncCard) {
                            GoogleHealthSyncCard(
                                intakeKcal = currentSummary.intakeKcal,
                                activeBurnKcal = currentSummary.activeBurnKcal,
                                totalBurnKcal = currentSummary.tdee,
                                proteinG = currentSummary.proteinG,
                                carbsG = currentSummary.carbsG,
                                fatG = currentSummary.fatG,
                                sodiumMg = currentSummary.sodiumMg,
                                isSyncing = isGoogleHealthSyncing,
                                syncStatus = googleHealthSyncStatus,
                                lastSyncTime = lastGoogleHealthSyncTime,
                                autoSyncEnabled = autoSyncGoogleHealth,
                                nutritionSyncDestination = nutritionSyncDestination,
                                onSelectNutritionSyncDestination = onSelectNutritionSyncDestination,
                                onCleanupDuplicateMeals = onCleanupDuplicateHealthConnectMeals,
                                isHealthConnectAvailable = isHealthConnectAvailable,
                                hasHealthConnectPermission = hasHealthConnectPermission,
                                onSyncNow = onSyncToGoogleHealth,
                                onReadExpenditure = onReadExpenditureFromHealthConnect,
                                onToggleAutoSync = onToggleAutoSyncGoogleHealth,
                                onRequestPermissions = onRequestHealthPermissions,
                                onSyncFullHistory = onSyncFullHistory,
                                huaweiHealthStatus = huaweiHealthStatus,
                                isHuaweiHealthSyncing = isHuaweiHealthSyncing,
                                onConnectHuaweiHealth = onConnectHuaweiHealth,
                                onSyncHuaweiHistory = onSyncHuaweiHistory
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Dark Obsidian Crystal Card for bidirectional Google Health Connect sync.
 */
@Composable
private fun GoogleHealthSyncCard(
    intakeKcal: Int,
    activeBurnKcal: Int = 0,
    totalBurnKcal: Int = 2211,
    proteinG: Int = 89,
    carbsG: Int = 226,
    fatG: Int = 86,
    sodiumMg: Int = 3190,
    isSyncing: Boolean,
    syncStatus: String,
    lastSyncTime: String?,
    autoSyncEnabled: Boolean,
    nutritionSyncDestination: NutritionSyncDestination = NutritionSyncDestination.HEALTH_CONNECT_ONLY,
    onSelectNutritionSyncDestination: (NutritionSyncDestination) -> Unit = {},
    onCleanupDuplicateMeals: () -> Unit = {},
    isHealthConnectAvailable: Boolean,
    hasHealthConnectPermission: Boolean = false,
    onSyncNow: () -> Unit,
    onReadExpenditure: () -> Unit = {},
    onToggleAutoSync: () -> Unit,
    onRequestPermissions: () -> Unit = {},
    onSyncFullHistory: () -> Unit = {},
    huaweiHealthStatus: HuaweiHealthStatus = HuaweiHealthStatus(),
    isHuaweiHealthSyncing: Boolean = false,
    onConnectHuaweiHealth: () -> Unit = {},
    onSyncHuaweiHistory: () -> Unit = {}
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
            val connectionLabel = when {
                !isHealthConnectAvailable -> tr("ไม่พบ HC", "HC Missing")
                hasHealthConnectPermission -> tr("เชื่อมต่อแล้ว", "Connected")
                else -> tr("รอขอสิทธิ์", "Needs Auth")
            }
            val connectionColor = when {
                !isHealthConnectAvailable -> WarmChampagne
                hasHealthConnectPermission -> EmeraldMist
                else -> CrystalIceLight
            }

            CrystalSectionHeader(
                title = tr("ซิงค์ Health Connect สองทาง", "Health Connect Sync"),
                subtitle = if (autoSyncEnabled) "Google Health SDK • Auto 15m" else "Google Health SDK",
                icon = Icons.Default.Favorite,
                accentColor = EmeraldMist,
                trailing = {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CrystalPill(
                            text = connectionLabel,
                            accentColor = connectionColor
                        )
                        CrystalPill(
                            text = if (autoSyncEnabled) tr("อัตโนมัติ: เปิด", "Auto: ON") else tr("กำหนดเอง", "Manual"),
                            accentColor = if (autoSyncEnabled) EmeraldMist else TextSecondary
                        )
                    }
                }
            )

            // Side-by-side Crystal Surface Wells: Push vs Read
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CrystalSurfaceWell(
                    modifier = Modifier.weight(1f),
                    cornerRadius = 15.dp,
                    accentColor = CrystalIce
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = tr("ส่งสารอาหารออก", "Nutrient Push"),
                            color = CrystalIceLight,
                            fontFamily = OutfitBodyFamily,
                            fontSize = 10.sp
                        )
                        Text(
                            text = "$intakeKcal kcal",
                            color = TextPrimary,
                            fontFamily = ChillaxRoundedDisplayFamily,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.testTag("google_health_calorie_readout")
                        )
                        Text(
                            text = "P:${proteinG} C:${carbsG} F:${fatG}",
                            color = TextSecondary,
                            fontFamily = OutfitBodyFamily,
                            fontSize = 10.sp,
                            maxLines = 1
                        )
                    }
                }

                CrystalSurfaceWell(
                    modifier = Modifier.weight(1f),
                    cornerRadius = 15.dp,
                    accentColor = WarmChampagne
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = tr("อ่านการเผาผลาญ", "Expenditure Read"),
                            color = WarmChampagne,
                            fontFamily = OutfitBodyFamily,
                            fontSize = 10.sp
                        )
                        Text(
                            text = "$totalBurnKcal kcal",
                            color = EmeraldMist,
                            fontFamily = ChillaxRoundedDisplayFamily,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.testTag("google_health_expenditure_readout")
                        )
                        Text(
                            text = "Active ${activeBurnKcal} • ${lastSyncTime ?: tr("รอซิงค์", "Pending")}",
                            color = TextSecondary,
                            fontFamily = OutfitBodyFamily,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Status Strip
            CrystalSurfaceWell(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 12.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CloudDone,
                        contentDescription = null,
                        tint = EmeraldMist,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = syncStatus,
                        color = TextSecondary,
                        fontFamily = OutfitBodyFamily,
                        fontSize = 11.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Primary Sync + Secondary Controls
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isHealthConnectAvailable && !hasHealthConnectPermission) {
                    CrystalButton(
                        text = tr("ขอสิทธิ์ส่งอาหารเข้า Health Connect", "Grant Health Connect Access"),
                        icon = Icons.Default.LockOpen,
                        onClick = onRequestPermissions,
                        isPrimary = false,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "request_health_connect_permission_button"
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 46.dp)
                        .testTag("sync_google_health_button")
                        .clip(RoundedCornerShape(14.dp))
                        .background(Brush.linearGradient(listOf(CrystalIceLight, CrystalIce, CrystalIceDark)))
                        .border(1.dp, Color.White.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                        .clickable(enabled = !isSyncing, onClick = onSyncNow)
                        .padding(vertical = 11.dp, horizontal = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        if (isSyncing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = TextOnCrystal,
                                strokeWidth = 2.dp
                            )
                            Text(
                                text = tr("กำลังซิงค์...", "Syncing..."),
                                color = TextOnCrystal,
                                fontFamily = ChillaxRoundedDisplayFamily,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Sync,
                                contentDescription = null,
                                tint = TextOnCrystal,
                                modifier = Modifier.size(17.dp)
                            )
                            Text(
                                text = tr("ซิงค์รับเข้า & เผาผลาญ", "Sync Intake & Burn"),
                                color = TextOnCrystal,
                                fontFamily = ChillaxRoundedDisplayFamily,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 42.dp)
                            .testTag("read_health_connect_expenditure_button")
                            .clip(RoundedCornerShape(12.dp))
                            .background(CrystalGlassElevated)
                            .border(1.dp, WarmChampagne.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                            .clickable(enabled = !isSyncing, onClick = onReadExpenditure)
                            .padding(vertical = 10.dp, horizontal = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = tr("อ่านค่าเผาผลาญ", "Read Burn"),
                            color = WarmChampagne,
                            fontFamily = ChillaxRoundedDisplayFamily,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 42.dp)
                            .testTag("toggle_google_health_autosync")
                            .clip(RoundedCornerShape(12.dp))
                            .background(CrystalGlassElevated)
                            .border(
                                1.dp,
                                if (autoSyncEnabled) EmeraldMist.copy(alpha = 0.45f) else SpecularBorder,
                                RoundedCornerShape(12.dp)
                            )
                            .clickable(onClick = onToggleAutoSync)
                            .padding(vertical = 10.dp, horizontal = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (autoSyncEnabled) tr("ซิงค์อัตโนมัติ: เปิด", "Auto-Sync: ON") else tr("ซิงค์อัตโนมัติ: ปิด", "Auto-Sync: OFF"),
                            color = if (autoSyncEnabled) EmeraldMist else TextSecondary,
                            fontFamily = ChillaxRoundedDisplayFamily,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                CrystalButton(
                    text = tr("ซิงค์ย้อนหลังทั้งหมด (ทุกวัน)", "Sync Full History"),
                    icon = Icons.Default.CloudSync,
                    onClick = onSyncFullHistory,
                    enabled = !isSyncing,
                    isPrimary = false,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "sync_full_history_button"
                )

                // Anti-duplicate routing selector (prevents echo loop with Health Sync)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = tr("ปลายทางส่งอาหาร (ป้องกันข้อมูลซ้อน)", "Meal Sync Target (Anti-Duplicate)"),
                        color = TextSecondary,
                        fontFamily = ChillaxRoundedDisplayFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val options = listOf(
                            NutritionSyncDestination.HEALTH_CONNECT_ONLY to tr("HC (แนะนำ)", "HC (Rec.)"),
                            NutritionSyncDestination.HUAWEI_ONLY to tr("Huawei เท่านั้น", "Huawei Only"),
                            NutritionSyncDestination.OFF to tr("ปิดส่งอาหาร", "Off")
                        )
                        options.forEach { (dest, label) ->
                            val selected = nutritionSyncDestination == dest
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 40.dp)
                                    .testTag("nutrition_dest_${dest.wire}")
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) EmeraldMist.copy(alpha = 0.18f) else CrystalGlassElevated)
                                    .border(
                                        1.dp,
                                        if (selected) EmeraldMist else SpecularBorder,
                                        RoundedCornerShape(10.dp)
                                    )
                                    .clickable { onSelectNutritionSyncDestination(dest) }
                                    .padding(horizontal = 6.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    color = if (selected) EmeraldMist else TextSecondary,
                                    fontFamily = OutfitBodyFamily,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    Text(
                        text = tr(
                            "หากใช้แอป Health Sync อยู่ แนะนำส่งทางเดียว (หรือปิดส่งอาหารใน Health Sync) เพื่อกันข้อมูลซ้อนกัน",
                            "When using Health Sync, pick one destination (or disable nutrition sync in Health Sync) to avoid duplicates."
                        ),
                        color = TextTertiary,
                        fontFamily = OutfitBodyFamily,
                        fontSize = 10.sp
                    )
                    CrystalButton(
                        text = tr("ล้างอาหารซ้ำใน HC", "Clean Duplicate Meals in HC"),
                        icon = Icons.Default.Sync,
                        onClick = onCleanupDuplicateMeals,
                        enabled = !isSyncing,
                        isPrimary = false,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "cleanup_duplicate_hc_meals_button"
                    )
                }

                val huaweiReady = huaweiHealthStatus.isAuthorized
                val huaweiActionText = when {
                    isHuaweiHealthSyncing -> tr("Huawei HMS: กำลังซิงค์...", "Huawei HMS: Syncing...")
                    huaweiReady -> tr("ซิงค์อาหารเข้า Huawei Health", "Sync Meals to Huawei Health")
                    else -> tr("เชื่อมต่อ Huawei Health (HMS)", "Connect Huawei Health (HMS)")
                }
                CrystalButton(
                    text = huaweiActionText,
                    icon = Icons.Default.Favorite,
                    onClick = if (huaweiReady) onSyncHuaweiHistory else onConnectHuaweiHealth,
                    enabled = !isHuaweiHealthSyncing,
                    isPrimary = false,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "nutrition_huawei_health_button"
                )
            }
    }
}
