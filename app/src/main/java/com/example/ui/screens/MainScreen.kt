package com.example.ui.screens

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoGraph
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.local.GymExerciseEntity
import com.example.data.local.MealEntity
import com.example.data.local.SeedData
import com.example.data.model.CategoryType
import com.example.data.model.DailySummary
import com.example.data.model.DeviceSource
import com.example.di.DatabaseModule
import com.example.ui.components.BottomBarItem
import com.example.ui.components.BottomNavigationBar
import com.example.ui.components.CrystalCard
import com.example.ui.components.CrystalIconButton
import com.example.ui.components.HabitStreakItem
import com.example.ui.components.HealthEcosystemDialog
import com.example.ui.components.MonthlyReelShowcaseDialog
import com.example.ui.components.SettingsDialog
import com.example.ui.theme.CausticEmeraldGlow
import com.example.ui.theme.CausticSapphireGlow
import com.example.ui.theme.CausticVioletGlow
import com.example.ui.theme.ChillaxRoundedDisplayFamily
import com.example.ui.theme.CrystalGlassElevated
import com.example.ui.theme.CrystalGlassSurface
import com.example.ui.theme.CrystalIce
import com.example.ui.theme.CrystalIceLight
import com.example.ui.theme.CrystalRimTop
import com.example.ui.theme.LocalAppLanguage
import com.example.ui.theme.LocalAppThemeMode
import com.example.ui.theme.LocalOnLanguageChange
import com.example.ui.theme.LocalOnThemeModeChange
import com.example.ui.theme.ObsidianDeep
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.tr
import com.example.ui.viewmodel.AiSnapFormState
import com.example.ui.viewmodel.HealthHubViewModel

const val ROUTE_DASHBOARD = "dashboard"
const val ROUTE_AI_LOGGER = "ai_logger"
const val ROUTE_NUTRITION = "nutrition"
const val ROUTE_MICROCYCLE = "microcycle"

enum class MainScreenTab(
    val index: Int,
    val title: String,
    val titleTh: String,
    val route: String,
    val iconEmoji: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    DASHBOARD(
        index = 0,
        title = "Dashboard",
        titleTh = "แดชบอร์ด",
        route = ROUTE_DASHBOARD,
        iconEmoji = "📊",
        selectedIcon = Icons.Filled.Dashboard,
        unselectedIcon = Icons.Outlined.Dashboard,
        testTag = "tab_dashboard"
    ),
    AI_LOGGER(
        index = 1,
        title = "AI Logger",
        titleTh = "กล้อง AI",
        route = ROUTE_AI_LOGGER,
        iconEmoji = "📸",
        selectedIcon = Icons.Filled.CameraAlt,
        unselectedIcon = Icons.Outlined.CameraAlt,
        testTag = "tab_ai_logger"
    ),
    NUTRITION(
        index = 2,
        title = "Nutrition",
        titleTh = "โภชนาการ",
        route = ROUTE_NUTRITION,
        iconEmoji = "🥗",
        selectedIcon = Icons.Filled.Restaurant,
        unselectedIcon = Icons.Outlined.Restaurant,
        testTag = "tab_nutrition"
    ),
    MICROCYCLE(
        index = 3,
        title = "Microcycle",
        titleTh = "ตารางเวท",
        route = ROUTE_MICROCYCLE,
        iconEmoji = "💪",
        selectedIcon = Icons.Filled.FitnessCenter,
        unselectedIcon = Icons.Outlined.FitnessCenter,
        testTag = "tab_microcycle"
    );

    fun toBottomBarItem(): BottomBarItem = BottomBarItem(
        title = title,
        titleTh = titleTh,
        iconEmoji = iconEmoji,
        testTag = testTag,
        route = route,
        selectedIcon = selectedIcon,
        unselectedIcon = unselectedIcon
    )

    companion object {
        fun fromIndex(index: Int): MainScreenTab =
            entries.find { it.index == index } ?: DASHBOARD
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    openEcosystemOnStart: Boolean = false,
    viewModel: HealthHubViewModel = viewModel(
        factory = DatabaseModule.provideViewModelFactory(
            LocalContext.current.applicationContext as Application
        )
    )
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    var showInsightsModal by remember { mutableStateOf(false) }
    var medicalInitialSubTab by remember { mutableIntStateOf(0) }

    val selectedTabIndex by viewModel.selectedTabIndex.collectAsState()
    val appLanguage by viewModel.appLanguage.collectAsState()
    val appThemeMode by viewModel.appThemeMode.collectAsState()
    val selectedDate by viewModel.selectedDate.collectAsState()
    val dailySummaries by viewModel.dailySummaries.collectAsState()
    val todayMeals by viewModel.todayMeals.collectAsState()
    val allMeals by viewModel.allMeals.collectAsState()
    val tomorrowPlan by viewModel.tomorrowPlan.collectAsState()
    val geminiChatMessages by viewModel.geminiChatMessages.collectAsState()
    val isGeminiTyping by viewModel.isGeminiTyping.collectAsState()
    val allWorkouts by viewModel.allWorkouts.collectAsState()
    val allBodyComp by viewModel.allBodyComp.collectAsState()
    val allSleep by viewModel.allSleep.collectAsState()
    val selectedGymDay by viewModel.selectedGymDay.collectAsState()
    val currentGymExercises by viewModel.currentGymExercises.collectAsState()
    val aiSnapForm by viewModel.aiSnapForm.collectAsState()
    val showSettingsDialog by viewModel.showSettingsDialog.collectAsState()
    val showEcosystemDialog by viewModel.showEcosystemDialog.collectAsState()
    val showReelShowcaseDialog by viewModel.showReelShowcaseDialog.collectAsState()
    val showMedicalScreen by viewModel.showMedicalScreen.collectAsState()
    val activeYear by viewModel.activeYear.collectAsState()
    val medicalVisits by viewModel.medicalVisits.collectAsState()
    val medications by viewModel.medications.collectAsState()
    val vaccines by viewModel.vaccines.collectAsState()
    val labResults by viewModel.labResults.collectAsState()
    val iceProfile by viewModel.iceProfile.collectAsState()
    val hubOutboxEvents by viewModel.hubOutboxEvents.collectAsState()
    val upcomingObligations by viewModel.upcomingObligations.collectAsState()
    val gasWebhookUrl by viewModel.gasWebhookUrl.collectAsState()
    val spreadsheetId by viewModel.spreadsheetId.collectAsState()
    val isSheetSyncing by viewModel.isSheetSyncing.collectAsState()
    val lastSheetSyncTime by viewModel.lastSheetSyncTime.collectAsState()
    val sheetSyncStatus by viewModel.sheetSyncStatus.collectAsState()
    val googleSignedIn by viewModel.googleSignedIn.collectAsState()
    val googleAccountEmail by viewModel.googleAccountEmail.collectAsState()
    val googleAccountName by viewModel.googleAccountName.collectAsState()
    val isGoogleAuthBusy by viewModel.isGoogleAuthBusy.collectAsState()
    val workoutCurveState by viewModel.workoutCurveState.collectAsState()
    val geminiApiKey by viewModel.geminiApiKey.collectAsState()
    val geminiModel by viewModel.geminiModel.collectAsState()
    val isTestingAi by viewModel.isTestingAi.collectAsState()
    val aiConnectionStatus by viewModel.aiConnectionStatus.collectAsState()
    val snackbarMessage by viewModel.snackbarMessage.collectAsState()
    val habitItems by viewModel.habitStreakItems.collectAsState()
    val waterIntakeMl by viewModel.waterIntakeMl.collectAsState()
    val isGoogleHealthSyncing by viewModel.isGoogleHealthSyncing.collectAsState()
    val googleHealthSyncStatus by viewModel.googleHealthSyncStatus.collectAsState()
    val lastGoogleHealthSyncTime by viewModel.lastGoogleHealthSyncTime.collectAsState()
    val autoSyncGoogleHealth by viewModel.autoSyncGoogleHealth.collectAsState()
    val isHealthConnectAvailable by viewModel.isHealthConnectAvailable.collectAsState()
    val hasHealthConnectPermission by viewModel.hasHealthConnectPermission.collectAsState()
    val healthConnectSdkStatus by viewModel.healthConnectSdkStatus.collectAsState()
    val pendingHealthPermissionRequest by viewModel.pendingHealthPermissionRequest.collectAsState()
    val huaweiHealthStatus by viewModel.huaweiHealthStatus.collectAsState()
    val isHuaweiHealthSyncing by viewModel.isHuaweiHealthSyncing.collectAsState()
    val huaweiHealthSyncMessage by viewModel.huaweiHealthSyncMessage.collectAsState()
    val pendingHuaweiAuthIntent by viewModel.pendingHuaweiAuthIntent.collectAsState()

    val healthConnectPermissionLauncher = rememberLauncherForActivityResult(
        contract = PermissionController.createRequestPermissionResultContract()
    ) { granted ->
        viewModel.onHealthConnectPermissionsResult(granted)
    }

    val huaweiAuthLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        viewModel.onHuaweiHealthAuthResult(result.data)
    }

    LaunchedEffect(openEcosystemOnStart) {
        if (openEcosystemOnStart) {
            viewModel.openEcosystemDialog()
        }
    }

    LaunchedEffect(pendingHealthPermissionRequest) {
        val permissions = pendingHealthPermissionRequest ?: return@LaunchedEffect
        viewModel.consumePendingHealthPermissionRequest()
        try {
            healthConnectPermissionLauncher.launch(permissions)
        } catch (_: Exception) {
            try {
                context.startActivity(Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS))
            } catch (_: Exception) {
                try {
                    context.startActivity(Intent(Settings.ACTION_SETTINGS))
                } catch (_: Exception) {}
            }
        }
    }

    LaunchedEffect(pendingHuaweiAuthIntent) {
        val intent = pendingHuaweiAuthIntent ?: return@LaunchedEffect
        viewModel.consumePendingHuaweiAuthIntent()
        try {
            huaweiAuthLauncher.launch(intent)
        } catch (_: Exception) {
            viewModel.showSnackbar("⚠️ ไม่สามารถเปิดหน้ายืนยันตัวตน Huawei Health ได้")
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshHealthConnectStatus()
                viewModel.refreshHuaweiHealthStatus()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    BackHandler(enabled = showMedicalScreen || selectedTabIndex != MainScreenTab.DASHBOARD.index) {
        if (showMedicalScreen) {
            viewModel.closeMedicalScreen()
        } else {
            viewModel.selectTab(MainScreenTab.DASHBOARD.index)
        }
    }

    LaunchedEffect(snackbarMessage) {
        val msg = snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbarMessage()
        }
    }

    val bottomNavItems = remember {
        MainScreenTab.entries.map { it.toBottomBarItem() }
    }

    CompositionLocalProvider(
        LocalAppLanguage provides appLanguage,
        LocalOnLanguageChange provides { viewModel.setAppLanguage(it) },
        LocalAppThemeMode provides appThemeMode,
        LocalOnThemeModeChange provides { viewModel.setAppThemeMode(it) }
    ) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .testTag("main_screen_scaffold"),
            containerColor = ObsidianDeep,
            contentWindowInsets = WindowInsets.statusBars,
            snackbarHost = {
                SnackbarHost(snackbarHostState) { data ->
                    Snackbar(
                        snackbarData = data,
                        containerColor = CrystalGlassElevated,
                        contentColor = TextPrimary,
                        actionColor = CrystalIceLight,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .padding(horizontal = 16.dp)
                            .border(1.dp, CrystalRimTop, RoundedCornerShape(16.dp))
                    )
                }
            },
            bottomBar = {
                BottomNavigationBar(
                    selectedIndex = selectedTabIndex,
                    onTabSelected = {
                        viewModel.closeMedicalScreen()
                        viewModel.selectTab(it)
                    },
                    items = bottomNavItems,
                    onOpenTrends = { showInsightsModal = true }
                )
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(ObsidianDeep)
                    .drawBehind {
                        // Subtle Obsidian Crystal Ambient Caustics
                        val topRadius = (size.width * 0.95f).coerceAtLeast(1f)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    CausticSapphireGlow,
                                    Color.Transparent
                                ),
                                center = Offset(size.width * 0.18f, size.height * 0.04f),
                                radius = topRadius
                            ),
                            radius = topRadius,
                            center = Offset(size.width * 0.18f, size.height * 0.04f)
                        )
                        val midRadius = (size.width * 0.78f).coerceAtLeast(1f)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    CausticEmeraldGlow,
                                    Color.Transparent
                                ),
                                center = Offset(size.width * 0.88f, size.height * 0.34f),
                                radius = midRadius
                            ),
                            radius = midRadius,
                            center = Offset(size.width * 0.88f, size.height * 0.34f)
                        )
                        val bottomRadius = (size.width * 0.85f).coerceAtLeast(1f)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    CausticVioletGlow,
                                    Color.Transparent
                                ),
                                center = Offset(size.width * 0.25f, size.height * 0.82f),
                                radius = bottomRadius
                            ),
                            radius = bottomRadius,
                            center = Offset(size.width * 0.25f, size.height * 0.82f)
                        )
                    }
                    .padding(innerPadding)
            ) {
                if (showMedicalScreen) {
                    MedicalScreen(
                        activeYear = activeYear,
                        visits = medicalVisits,
                        medications = medications,
                        vaccines = vaccines,
                        labResults = labResults,
                        iceProfile = iceProfile,
                        hubOutbox = hubOutboxEvents,
                        upcomingObligations = upcomingObligations,
                        initialSubTab = medicalInitialSubTab,
                        onBack = { viewModel.closeMedicalScreen() },
                        onSwitchYear = { viewModel.switchActiveYear(it) },
                        onExecuteRollover = { viewModel.executeYearlyRollover(it) },
                        onAddVisit = { viewModel.addMedicalVisit(it) },
                        onDeleteVisit = { viewModel.deleteMedicalVisit(it) },
                        onAddMedication = { viewModel.addMedication(it) },
                        onDeleteMedication = { viewModel.deleteMedication(it) },
                        onAddVaccine = { viewModel.addVaccine(it) },
                        onDeleteVaccine = { viewModel.deleteVaccine(it) },
                        onAddLabResult = { viewModel.addLabResult(it) },
                        onDeleteLabResult = { viewModel.deleteLabResult(it) },
                        onSaveIceProfile = { viewModel.saveIceProfile(it) }
                    )
                } else AnimatedContent(
                    targetState = MainScreenTab.fromIndex(selectedTabIndex),
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "main_screen_tab_transition"
                ) { activeTab ->
                    when (activeTab) {
                        MainScreenTab.DASHBOARD -> DashboardScreen(
                            dailySummaries = dailySummaries,
                            todayMeals = todayMeals,
                            allMeals = allMeals,
                            selectedDate = selectedDate,
                            onSelectDate = { viewModel.selectDate(it) },
                            tomorrowPlan = tomorrowPlan,
                            onToggleTomorrowSlot = { viewModel.toggleTomorrowScheduleSlot(it) },
                            geminiChatMessages = geminiChatMessages,
                            isGeminiTyping = isGeminiTyping,
                            onSendGeminiMessage = { viewModel.sendGeminiChatMessage(it) },
                            isGoogleHealthSyncing = isGoogleHealthSyncing,
                            googleHealthSyncStatus = googleHealthSyncStatus,
                            lastGoogleHealthSyncTime = lastGoogleHealthSyncTime,
                            onSyncToGoogleHealth = { viewModel.syncIntakeCaloriesToGoogleHealth(selectedDate) },
                            onReadExpenditureFromHealthConnect = { viewModel.readDailyCaloricExpenditureFromHealthConnect(selectedDate) },
                            habitItems = habitItems,
                            waterIntakeMl = waterIntakeMl,
                            onAddWater = { viewModel.addWater(it) },
                            onResetWater = { viewModel.resetWater() },
                            onToggleHabit = { viewModel.toggleHabit(it) },
                            onAddMeal = { name, cal, p, c, f, na, type ->
                                viewModel.addQuickMeal(name, cal, p, c, f, na, type)
                            },
                            onDeleteMeal = { id -> viewModel.deleteMeal(id) },
                            onOpenSettings = { viewModel.openSettingsDialog() },
                            onOpenInsights = { showInsightsModal = true },
                            onOpenAiSnap = { viewModel.selectTab(MainScreenTab.AI_LOGGER.index) },
                            onOpenEcosystemGuide = { viewModel.openEcosystemDialog() },
                            onOpenReelShowcase = { viewModel.openReelShowcaseDialog() },
                            onNavigateToNutrition = { viewModel.selectTab(MainScreenTab.NUTRITION.index) },
                            onOpenMedical = {
                                medicalInitialSubTab = 0
                                viewModel.openMedicalScreen()
                            },
                            onOpenIceCard = {
                                medicalInitialSubTab = 4
                                viewModel.openMedicalScreen()
                            },
                            isSheetSyncing = isSheetSyncing,
                            sheetSyncStatus = sheetSyncStatus,
                            lastSheetSyncTime = lastSheetSyncTime,
                            onSyncGoogleSheet = { viewModel.syncWithGoogleSheet() },
                            latestCurveSummary = workoutCurveState.summary,
                            onOpenWorkoutCurve = { showInsightsModal = true },
                            userName = googleAccountName
                        )

                        MainScreenTab.AI_LOGGER -> AiLoggerScreen(
                            formState = aiSnapForm,
                            dailySummaries = dailySummaries,
                            todayMeals = todayMeals,
                            allMeals = allMeals,
                            selectedDate = selectedDate,
                            onSelectDate = { viewModel.selectDate(it) },
                            onAddMeal = { name, cal, p, c, f, na, type ->
                                viewModel.addQuickMeal(name, cal, p, c, f, na, type)
                            },
                            onDeleteMeal = { id -> viewModel.deleteMeal(id) },
                            onImageSelected = { viewModel.onImageSelected(it) },
                            onClearImage = { viewModel.clearAiImage() },
                            onLoadPreset = { cat, bmp -> viewModel.loadPresetSample(cat, bmp) },
                            onAnalyze = { viewModel.analyzeImage() },
                            onReanalyzeTitle = { viewModel.reanalyzeNutritionFromTitle() },
                            onRecalculateMacros = { viewModel.recalculateCaloriesFromMacros() },
                            onCategoryChanged = { viewModel.setAiCategory(it) },
                            onFieldChanged = { title, cal, p, c, f, na, wType, dist, dur, act, hr, elev, src, w, bf, smm, apt, sDur, sScore, sHrv ->
                                viewModel.updateAiFormField(
                                    title = title,
                                    calories = cal,
                                    protein = p,
                                    carbs = c,
                                    fat = f,
                                    sodium = na,
                                    workoutType = wType,
                                    distanceKm = dist,
                                    durationMin = dur,
                                    activeBurnKcal = act,
                                    avgHr = hr,
                                    elevationDPlus = elev,
                                    sourceDevice = src,
                                    weightKg = w,
                                    bodyFatPct = bf,
                                    smmKg = smm,
                                    aptCm = apt,
                                    sleepDurationHours = sDur,
                                    sleepScore = sScore,
                                    sleepHrvMs = sHrv
                                )
                            },
                            onSaveAndSync = { viewModel.saveAiSnapToDatabaseAndSync() }
                        )

                        MainScreenTab.NUTRITION -> NutritionScreen(
                            currentSummary = dailySummaries.firstOrNull { it.date == selectedDate }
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
                                },
                            todayMeals = todayMeals,
                            allMeals = allMeals,
                            dailySummaries = dailySummaries,
                            selectedDate = selectedDate,
                            onSelectDate = { viewModel.selectDate(it) },
                            isGoogleHealthSyncing = isGoogleHealthSyncing,
                            googleHealthSyncStatus = googleHealthSyncStatus,
                            lastGoogleHealthSyncTime = lastGoogleHealthSyncTime,
                            autoSyncGoogleHealth = autoSyncGoogleHealth,
                            isHealthConnectAvailable = isHealthConnectAvailable,
                            hasHealthConnectPermission = hasHealthConnectPermission,
                            onSyncToGoogleHealth = { viewModel.syncIntakeCaloriesToGoogleHealth(selectedDate) },
                            onReadExpenditureFromHealthConnect = { viewModel.readDailyCaloricExpenditureFromHealthConnect(selectedDate) },
                            onToggleAutoSyncGoogleHealth = { viewModel.toggleGoogleHealthAutoSync() },
                            onRequestHealthPermissions = { viewModel.requestHealthConnectPermissions() },
                            onSyncFullHistory = { viewModel.syncAllHistoryToHealthConnect(replaceExisting = true, silent = false) },
                            huaweiHealthStatus = huaweiHealthStatus,
                            isHuaweiHealthSyncing = isHuaweiHealthSyncing,
                            onConnectHuaweiHealth = { viewModel.connectHuaweiHealth() },
                            onSyncHuaweiHistory = { viewModel.syncAllHistoryToHuaweiHealth(silent = false) },
                            onCaptureMealPhotoWithGemini = { bitmap ->
                                viewModel.captureMealPhotoAndEstimateWithGemini(bitmap)
                                viewModel.selectTab(MainScreenTab.AI_LOGGER.index)
                            },
                            onOpenAiMealScanner = {
                                viewModel.setAiCategory(CategoryType.NUTRITION)
                                viewModel.selectTab(MainScreenTab.AI_LOGGER.index)
                            },
                            onAddMeal = { name, cal, p, c, f, na, type ->
                                viewModel.addQuickMeal(name, cal, p, c, f, na, type)
                            },
                            onDeleteMeal = { id -> viewModel.deleteMeal(id) },
                            waterIntakeMl = waterIntakeMl,
                            onAddWater = { viewModel.addWater(it) },
                            isSheetSyncing = isSheetSyncing,
                            sheetSyncStatus = sheetSyncStatus,
                            lastSheetSyncTime = lastSheetSyncTime,
                            onSyncGoogleSheet = { viewModel.syncWithGoogleSheet() }
                        )

                        MainScreenTab.MICROCYCLE -> MicrocycleScreen(
                            selectedDayCode = selectedGymDay,
                            exercises = currentGymExercises,
                            onSelectDay = { viewModel.selectGymDay(it) },
                            onToggleExercise = { viewModel.toggleGymExercise(it) },
                            onUpdateSetCount = { ex, count -> viewModel.updateGymSetCount(ex, count) },
                            isSheetSyncing = isSheetSyncing,
                            onSyncGoogleSheet = { viewModel.syncWithGoogleSheet() }
                        )
                    }
                }
            }

            if (showInsightsModal) {
                BasicAlertDialog(
                    onDismissRequest = { showInsightsModal = false }
                ) {
                    CrystalCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 640.dp),
                        cornerRadius = 26.dp,
                        backgroundColor = CrystalGlassSurface,
                        accentGlow = CrystalIce
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(18.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(CrystalIce.copy(alpha = 0.16f))
                                            .border(1.dp, CrystalIce.copy(alpha = 0.4f), RoundedCornerShape(10.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.AutoGraph,
                                            contentDescription = null,
                                            tint = CrystalIceLight,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Text(
                                        text = tr("ศูนย์วิเคราะห์วิ่ง สรีระ & การนอน", "Performance & Recovery Lab"),
                                        color = TextPrimary,
                                        fontFamily = ChillaxRoundedDisplayFamily,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                CrystalIconButton(
                                    icon = Icons.Default.Close,
                                    contentDescription = tr("ปิด", "Close"),
                                    onClick = { showInsightsModal = false },
                                    tint = TextSecondary,
                                    sizeDp = 38.dp
                                )
                            }

                            Spacer(modifier = Modifier.height(14.dp))

                            InsightsScreen(
                                dailySummaries = dailySummaries,
                                workouts = allWorkouts,
                                bodyComps = allBodyComp,
                                sleepRecords = allSleep,
                                onCopyContext = {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    val clip = ClipData.newPlainText(
                                        "HealthHub 14-Day Context",
                                        viewModel.generate14DayContextMarkdown()
                                    )
                                    clipboard.setPrimaryClip(clip)
                                    viewModel.showSnackbar("14-Day Performance Context copied to clipboard for Gemini")
                                },
                                curveState = workoutCurveState,
                                onSyncCurve = { viewModel.syncWorkoutCurvesFromDrive() },
                                onSelectCurveFile = { viewModel.selectWorkoutCurveFile(it) },
                                onReanalyzeCurve = { viewModel.reanalyzeWorkoutCurve() },
                                onSyncStrava = { viewModel.syncWorkoutCurvesFromStrava() },
                                onSelectStravaActivity = { viewModel.selectStravaActivity(it) },
                                onPickLocalCurveUri = { uri, name -> viewModel.loadLocalWorkoutCurveUri(uri, name) }
                            )
                        }
                    }
                }
            }

            if (showSettingsDialog) {
                SettingsDialog(
                    currentSpreadsheetId = spreadsheetId,
                    currentWebhookUrl = gasWebhookUrl,
                    isSyncing = isSheetSyncing,
                    lastSyncTime = lastSheetSyncTime,
                    syncStatus = sheetSyncStatus,
                    activeYear = activeYear,
                    googleSignedIn = googleSignedIn,
                    googleAccountEmail = googleAccountEmail,
                    googleAccountName = googleAccountName,
                    isGoogleAuthBusy = isGoogleAuthBusy,
                    currentGeminiApiKey = geminiApiKey,
                    currentGeminiModel = geminiModel,
                    hasBuiltInGeminiKey = viewModel.hasBuiltInGeminiKey,
                    isTestingAi = isTestingAi,
                    aiConnectionStatus = aiConnectionStatus,
                    onSetGoogleAuthBusy = { viewModel.setGoogleAuthBusy(it) },
                    onCompleteGoogleSignIn = { viewModel.completeGoogleSignIn(it) },
                    onReportGoogleAuthError = { viewModel.reportGoogleAuthError(it) },
                    onSignOutGoogle = { viewModel.signOutGoogle() },
                    onSyncNow = { viewModel.syncWithGoogleSheet() },
                    onSaveConfig = { sheetId, webhookUrl ->
                        viewModel.updateSpreadsheetConfig(sheetId, webhookUrl)
                    },
                    onSaveAiConfig = { apiKey, modelId ->
                        viewModel.updateAiConfig(apiKey, modelId)
                    },
                    onTestAiConnection = { apiKey, modelId ->
                        viewModel.testAiConnection(apiKey, modelId)
                    },
                    onResetToDefault = { viewModel.resetToDefaultSpreadsheet() },
                    onExecuteRollover = { viewModel.executeYearlyRollover(it) },
                    onSaveUrl = { viewModel.updateGasUrl(it) },
                    onDismiss = { viewModel.closeSettingsDialog() }
                )
            }

            if (showEcosystemDialog) {
                HealthEcosystemDialog(
                    isSyncing = isGoogleHealthSyncing,
                    syncStatusMessage = googleHealthSyncStatus,
                    isHealthConnectAvailable = isHealthConnectAvailable,
                    hasHealthConnectPermission = hasHealthConnectPermission,
                    healthConnectSdkStatus = healthConnectSdkStatus,
                    onRequestPermissions = { viewModel.requestHealthConnectPermissions() },
                    onSyncAll = { viewModel.syncIntakeCaloriesToGoogleHealth(selectedDate) },
                    onSyncFullHistory = { viewModel.syncAllHistoryToHealthConnect(replaceExisting = true, silent = false) },
                    huaweiHealthStatus = huaweiHealthStatus,
                    isHuaweiHealthSyncing = isHuaweiHealthSyncing,
                    huaweiHealthSyncMessage = huaweiHealthSyncMessage,
                    onConnectHuaweiHealth = { viewModel.connectHuaweiHealth() },
                    onSyncHuaweiHistory = { viewModel.syncAllHistoryToHuaweiHealth(silent = false) },
                    onDismiss = { viewModel.closeEcosystemDialog() }
                )
            }

            if (showReelShowcaseDialog) {
                MonthlyReelShowcaseDialog(
                    dailySummaries = dailySummaries,
                    allWorkouts = allWorkouts,
                    onDismiss = { viewModel.closeReelShowcaseDialog() }
                )
            }
        }
    }
}

@Composable
fun DashboardScreen(
    dailySummaries: List<DailySummary>,
    todayMeals: List<MealEntity>,
    allMeals: List<MealEntity> = todayMeals,
    selectedDate: String = "2026-10-23",
    onSelectDate: (String) -> Unit = {},
    tomorrowPlan: com.example.data.model.TomorrowPlanSummary? = null,
    onToggleTomorrowSlot: (String) -> Unit = {},
    geminiChatMessages: List<com.example.data.model.GeminiChatMessage> = emptyList(),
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
    CommandScreen(
        dailySummaries = dailySummaries,
        todayMeals = todayMeals,
        allMeals = allMeals,
        selectedDate = selectedDate,
        onSelectDate = onSelectDate,
        tomorrowPlan = tomorrowPlan,
        onToggleTomorrowSlot = onToggleTomorrowSlot,
        geminiChatMessages = geminiChatMessages,
        isGeminiTyping = isGeminiTyping,
        onSendGeminiMessage = onSendGeminiMessage,
        isGoogleHealthSyncing = isGoogleHealthSyncing,
        googleHealthSyncStatus = googleHealthSyncStatus,
        lastGoogleHealthSyncTime = lastGoogleHealthSyncTime,
        onSyncToGoogleHealth = onSyncToGoogleHealth,
        onReadExpenditureFromHealthConnect = onReadExpenditureFromHealthConnect,
        habitItems = habitItems,
        waterIntakeMl = waterIntakeMl,
        onAddWater = onAddWater,
        onResetWater = onResetWater,
        onToggleHabit = onToggleHabit,
        onAddMeal = onAddMeal,
        onDeleteMeal = onDeleteMeal,
        onOpenSettings = onOpenSettings,
        onOpenInsights = onOpenInsights,
        onOpenAiSnap = onOpenAiSnap,
        onOpenEcosystemGuide = onOpenEcosystemGuide,
        onOpenReelShowcase = onOpenReelShowcase,
        onNavigateToNutrition = onNavigateToNutrition,
        onOpenMedical = onOpenMedical,
        onOpenIceCard = onOpenIceCard,
        isSheetSyncing = isSheetSyncing,
        sheetSyncStatus = sheetSyncStatus,
        lastSheetSyncTime = lastSheetSyncTime,
        onSyncGoogleSheet = onSyncGoogleSheet,
        latestCurveSummary = latestCurveSummary,
        onOpenWorkoutCurve = onOpenWorkoutCurve,
        userName = userName
    )
}

@Composable
fun AiLoggerScreen(
    formState: AiSnapFormState,
    dailySummaries: List<DailySummary> = emptyList(),
    todayMeals: List<MealEntity> = emptyList(),
    allMeals: List<MealEntity> = emptyList(),
    selectedDate: String? = null,
    onSelectDate: (String) -> Unit = {},
    onAddMeal: (name: String, calories: Int, protein: Double, carbs: Double, fat: Double, sodium: Int, mealType: String) -> Unit = { _, _, _, _, _, _, _ -> },
    onDeleteMeal: (Long) -> Unit = {},
    onImageSelected: (android.graphics.Bitmap) -> Unit,
    onClearImage: () -> Unit = {},
    onLoadPreset: (CategoryType, android.graphics.Bitmap) -> Unit = { _, _ -> },
    onAnalyze: () -> Unit,
    onReanalyzeTitle: () -> Unit = onAnalyze,
    onRecalculateMacros: () -> Unit = {},
    onCategoryChanged: (CategoryType) -> Unit,
    onFieldChanged: (
        title: String?,
        calories: String?,
        protein: String?,
        carbs: String?,
        fat: String?,
        sodium: String?,
        workoutType: String?,
        distanceKm: String?,
        durationMin: String?,
        activeBurnKcal: String?,
        avgHr: String?,
        elevationDPlus: String?,
        sourceDevice: String?,
        weightKg: String?,
        bodyFatPct: String?,
        smmKg: String?,
        aptCm: String?,
        sleepDurationHours: String?,
        sleepScore: String?,
        sleepHrvMs: String?
    ) -> Unit,
    onSaveAndSync: () -> Unit
) {
    AiSnapScreen(
        formState = formState,
        dailySummaries = dailySummaries,
        todayMeals = todayMeals,
        allMeals = allMeals,
        selectedDate = selectedDate,
        onSelectDate = onSelectDate,
        onAddMeal = onAddMeal,
        onDeleteMeal = onDeleteMeal,
        onImageSelected = onImageSelected,
        onClearImage = onClearImage,
        onLoadPreset = onLoadPreset,
        onAnalyze = onAnalyze,
        onReanalyzeTitle = onReanalyzeTitle,
        onRecalculateMacros = onRecalculateMacros,
        onCategoryChanged = onCategoryChanged,
        onFieldChanged = onFieldChanged,
        onSaveAndSync = onSaveAndSync
    )
}

@Composable
fun MicrocycleScreen(
    selectedDayCode: String,
    exercises: List<GymExerciseEntity>,
    onSelectDay: (String) -> Unit,
    onToggleExercise: (GymExerciseEntity) -> Unit,
    onUpdateSetCount: (GymExerciseEntity, Int) -> Unit,
    isSheetSyncing: Boolean = false,
    onSyncGoogleSheet: () -> Unit = {}
) {
    GymPlanScreen(
        selectedDayCode = selectedDayCode,
        exercises = exercises,
        onSelectDay = onSelectDay,
        onToggleExercise = onToggleExercise,
        onUpdateSetCount = onUpdateSetCount,
        isSheetSyncing = isSheetSyncing,
        onSyncGoogleSheet = onSyncGoogleSheet
    )
}
