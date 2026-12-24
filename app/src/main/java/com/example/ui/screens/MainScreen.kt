package com.example.ui.screens

import android.app.Application
import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.util.TakePictureWithReadWriteGrant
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.Restaurant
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
import com.example.data.local.MealEntity
import com.example.data.local.SeedData
import com.example.data.model.CategoryType
import com.example.data.model.DailySummary
import com.example.data.model.DeviceSource
import com.example.di.DatabaseModule
import com.example.ui.components.BottomBarItem
import com.example.ui.components.BottomNavigationBar
import com.example.ui.components.CrystalIconButton
import com.example.ui.components.SettingsDialog
import com.example.ui.theme.CausticEmeraldGlow
import com.example.ui.theme.CausticSapphireGlow
import com.example.ui.theme.CausticVioletGlow
import com.example.ui.theme.ChillaxRoundedDisplayFamily
import com.example.ui.theme.CrystalGlassElevated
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
    var showInsightsScreen by remember { mutableStateOf(false) }
    var medicalInitialSubTab by remember { mutableIntStateOf(0) }

    val selectedTabIndex by viewModel.selectedTabIndex.collectAsState()
    val appLanguage by viewModel.appLanguage.collectAsState()
    val appThemeMode by viewModel.appThemeMode.collectAsState()
    val selectedDate by viewModel.selectedDate.collectAsState()
    val dailySummaries by viewModel.dailySummaries.collectAsState()
    val todayMeals by viewModel.todayMeals.collectAsState()
    val allMeals by viewModel.allMeals.collectAsState()
    val geminiChatMessages by viewModel.geminiChatMessages.collectAsState()
    val isGeminiTyping by viewModel.isGeminiTyping.collectAsState()
    val allWorkouts by viewModel.allWorkouts.collectAsState()
    val allBodyComp by viewModel.allBodyComp.collectAsState()
    val allSleep by viewModel.allSleep.collectAsState()
    val selectedGymDay by viewModel.selectedGymDay.collectAsState()
    val currentGymExercises by viewModel.currentGymExercises.collectAsState()
    val aiSnapForm by viewModel.aiSnapForm.collectAsState()
    val showSettingsDialog by viewModel.showSettingsDialog.collectAsState()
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
    val availableGeminiModels by viewModel.availableGeminiModels.collectAsState()
    val isLoadingGeminiModels by viewModel.isLoadingGeminiModels.collectAsState()
    val isTestingAi by viewModel.isTestingAi.collectAsState()
    val aiConnectionStatus by viewModel.aiConnectionStatus.collectAsState()
    val snackbarMessage by viewModel.snackbarMessage.collectAsState()
    val waterIntakeMl by viewModel.waterIntakeMl.collectAsState()
    val isGoogleHealthSyncing by viewModel.isGoogleHealthSyncing.collectAsState()
    val isPullingWatchTelemetry by viewModel.isPullingWatchTelemetry.collectAsState()
    val googleHealthSyncStatus by viewModel.googleHealthSyncStatus.collectAsState()
    val lastGoogleHealthSyncTime by viewModel.lastGoogleHealthSyncTime.collectAsState()
    val autoSyncGoogleHealth by viewModel.autoSyncGoogleHealth.collectAsState()
    val nutritionSyncDestination by viewModel.nutritionSyncDestination.collectAsState()
    val isHealthConnectAvailable by viewModel.isHealthConnectAvailable.collectAsState()
    val hasHealthConnectPermission by viewModel.hasHealthConnectPermission.collectAsState()
    val pendingHealthPermissionRequest by viewModel.pendingHealthPermissionRequest.collectAsState()
    val huaweiHealthStatus by viewModel.huaweiHealthStatus.collectAsState()
    val isHuaweiHealthSyncing by viewModel.isHuaweiHealthSyncing.collectAsState()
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

    // Hoist camera & photo picker launchers at MainScreen scope so results survive
    // Activity recreation (e.g., low-memory camera launch on Samsung/Xiaomi/Android 14+).
    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = TakePictureWithReadWriteGrant()
    ) { success ->
        viewModel.onCameraCaptureResult(
            success = success,
            onLoaded = { viewModel.selectTab(MainScreenTab.AI_LOGGER.index) }
        )
    }

    var pendingLaunchForceNutrition by remember { mutableStateOf(false) }

    fun startFoodCameraCapture(forceNutrition: Boolean) {
        try {
            val photoFile = viewModel.prepareCameraCaptureFile(forceNutritionCategory = forceNutrition)
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                photoFile
            )
            takePictureLauncher.launch(uri)
        } catch (_: Exception) {
            viewModel.showSnackbar("⚠️ ไม่สามารถเปิดกล้องได้ กรุณาลองใหม่อีกครั้ง")
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            startFoodCameraCapture(forceNutrition = pendingLaunchForceNutrition)
        } else {
            viewModel.showSnackbar("⚠️ กรุณาอนุญาตสิทธิ์กล้องเพื่อถ่ายรูปอาหาร")
        }
    }

    fun requestOrLaunchFoodCamera(forceNutrition: Boolean) {
        pendingLaunchForceNutrition = forceNutrition
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            startFoodCameraCapture(forceNutrition = forceNutrition)
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    val singlePhotoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.onGalleryUriSelected(
                uri = uri,
                onLoaded = { viewModel.selectTab(MainScreenTab.AI_LOGGER.index) }
            )
        }
    }

    val fallbackGetContentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.onGalleryUriSelected(
                uri = uri,
                onLoaded = { viewModel.selectTab(MainScreenTab.AI_LOGGER.index) }
            )
        }
    }

    val multiPhotoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10)
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            viewModel.onMultipleGalleryUrisSelected(
                uris = uris,
                onLoaded = { viewModel.selectTab(MainScreenTab.AI_LOGGER.index) }
            )
        }
    }

    val fallbackMultiGetContentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            viewModel.onMultipleGalleryUrisSelected(
                uris = uris.take(10),
                onLoaded = { viewModel.selectTab(MainScreenTab.AI_LOGGER.index) }
            )
        }
    }

    fun launchSingleGalleryPicker() {
        try {
            singlePhotoPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        } catch (_: Exception) {
            try {
                fallbackGetContentLauncher.launch("image/*")
            } catch (_: Exception) {
                viewModel.showSnackbar("⚠️ ไม่สามารถเปิดคลังรูปภาพได้ กรุณาลองใหม่")
            }
        }
    }

    fun launchMultiGalleryPicker() {
        try {
            multiPhotoPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        } catch (_: Exception) {
            try {
                fallbackMultiGetContentLauncher.launch(arrayOf("image/*"))
            } catch (_: Exception) {
                viewModel.showSnackbar("⚠️ ไม่สามารถเปิดคลังรูปภาพแบบหลายรูปได้ กรุณาลองใหม่")
            }
        }
    }

    LaunchedEffect(openEcosystemOnStart) {
        if (openEcosystemOnStart) {
            viewModel.selectTab(MainScreenTab.NUTRITION.index)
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

    BackHandler(enabled = showMedicalScreen || showInsightsScreen || selectedTabIndex != MainScreenTab.DASHBOARD.index) {
        if (showMedicalScreen) {
            viewModel.closeMedicalScreen()
        } else if (showInsightsScreen) {
            showInsightsScreen = false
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
                    isTrendsSelected = showInsightsScreen && !showMedicalScreen,
                    onTabSelected = {
                        showInsightsScreen = false
                        viewModel.closeMedicalScreen()
                        viewModel.selectTab(it)
                    },
                    items = bottomNavItems,
                    onOpenTrends = {
                        viewModel.closeMedicalScreen()
                        showInsightsScreen = true
                    }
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
                } else if (showInsightsScreen) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CrystalIconButton(
                                icon = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = tr("กลับ", "Back"),
                                onClick = { showInsightsScreen = false },
                                tint = TextPrimary,
                                sizeDp = 44.dp
                            )
                            Text(
                                text = tr("ศูนย์วิเคราะห์วิ่ง สรีระ & การนอน", "Performance & Recovery Lab"),
                                color = TextPrimary,
                                fontFamily = ChillaxRoundedDisplayFamily,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            CrystalIconButton(
                                icon = Icons.Filled.Settings,
                                contentDescription = tr("ตั้งค่า & อัปเดตแอป OTA", "Settings & OTA Update"),
                                onClick = { viewModel.openSettingsDialog() },
                                tint = CrystalIceLight,
                                sizeDp = 40.dp,
                                testTag = "open_settings_button"
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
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
                        Spacer(modifier = Modifier.height(24.dp))
                    }
                } else AnimatedContent(
                    targetState = MainScreenTab.fromIndex(selectedTabIndex),
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "main_screen_tab_transition"
                ) { activeTab ->
                    when (activeTab) {
                        MainScreenTab.DASHBOARD -> CommandScreen(
                            dailySummaries = dailySummaries,
                            todayMeals = todayMeals,
                            allMeals = allMeals,
                            selectedDate = selectedDate,
                            onSelectDate = { viewModel.selectDate(it) },
                            geminiChatMessages = geminiChatMessages,
                            isGeminiTyping = isGeminiTyping,
                            onSendGeminiMessage = { viewModel.sendGeminiChatMessage(it) },
                            waterIntakeMl = waterIntakeMl,
                            onAddWater = { viewModel.addWater(it) },
                            onAddMeal = { name, cal, p, c, f, na, type ->
                                viewModel.addQuickMeal(name, cal, p, c, f, na, type)
                            },
                            onOpenSettings = { viewModel.openSettingsDialog() },
                            onOpenInsights = {
                                viewModel.closeMedicalScreen()
                                showInsightsScreen = true
                            },
                            onOpenAiSnap = { viewModel.selectTab(MainScreenTab.AI_LOGGER.index) },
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
                            onSyncGoogleSheet = { viewModel.syncWithGoogleSheet() },
                            latestCurveSummary = workoutCurveState.summary,
                            onOpenWorkoutCurve = {
                                viewModel.closeMedicalScreen()
                                showInsightsScreen = true
                            },
                            userName = googleAccountName
                        )

                        MainScreenTab.AI_LOGGER -> AiSnapScreen(
                            formState = aiSnapForm,
                            activeGeminiModel = geminiModel,
                            availableGeminiModels = availableGeminiModels,
                            onSelectGeminiModel = { viewModel.selectGeminiModel(it) },
                            onOpenSettings = { viewModel.openSettingsDialog() },
                            onImageSelected = { viewModel.onImageSelected(it) },
                            onMultipleImagesSelected = { viewModel.enqueueBatchImages(it) },
                            onLaunchCamera = { requestOrLaunchFoodCamera(forceNutrition = false) },
                            onLaunchGallery = { launchSingleGalleryPicker() },
                            onLaunchMultiGallery = { launchMultiGalleryPicker() },
                            onToggleMultiScanMode = { viewModel.setMultiScanMode(it) },
                            onToggleSavePhotosToDevice = { viewModel.setSavePhotosToDevice(it) },
                            onSelectQueueItem = { viewModel.selectQueueItem(it) },
                            onRetryQueueItem = { viewModel.retryQueueItem(it) },
                            onRemoveQueueItem = { viewModel.removeQueueItem(it) },
                            onClearSavedQueueItems = { viewModel.clearSavedQueueItems() },
                            onSaveAllQueueItems = { viewModel.saveAllQueueItems() },
                            onClearImage = { viewModel.clearAiImage() },
                            onAnalyze = { viewModel.analyzeImage() },
                            onReanalyzeTitle = { viewModel.reanalyzeNutritionFromTitle() },
                            onRecalculateMacros = { viewModel.recalculateCaloriesFromMacros() },
                            onCategoryChanged = { viewModel.setAiCategory(it) },
                            isPullingWatchTelemetry = isPullingWatchTelemetry,
                            onPullWatchTelemetry = { viewModel.pullWatchTelemetryFromHealthConnect() },
                            onSelectMergeStrategy = { viewModel.setMergeStrategy(it) },
                            onExtraFieldChanged = { patch ->
                                viewModel.updateAiFormField(
                                    entryDate = patch.entryDate,
                                    deepSleepPct = patch.deepSleepPct,
                                    avgSleepHr = patch.avgSleepHr,
                                    waterPct = patch.waterPct,
                                    visceralFat = patch.visceralFat,
                                    cadence = patch.cadence,
                                    gctMs = patch.gctMs
                                )
                            },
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
                            expandHealthSyncInitial = openEcosystemOnStart,
                            isGoogleHealthSyncing = isGoogleHealthSyncing,
                            googleHealthSyncStatus = googleHealthSyncStatus,
                            lastGoogleHealthSyncTime = lastGoogleHealthSyncTime,
                            autoSyncGoogleHealth = autoSyncGoogleHealth,
                            nutritionSyncDestination = nutritionSyncDestination,
                            onSelectNutritionSyncDestination = { viewModel.setNutritionSyncDestination(it) },
                            onCleanupDuplicateHealthConnectMeals = { viewModel.cleanupDuplicateHealthConnectMeals() },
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
                            onLaunchQuickCamera = { requestOrLaunchFoodCamera(forceNutrition = true) },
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
                            onSyncGoogleSheet = { viewModel.syncWithGoogleSheet() },
                            onOpenSettings = { viewModel.openSettingsDialog() }
                        )

                        MainScreenTab.MICROCYCLE -> GymPlanScreen(
                            selectedDayCode = selectedGymDay,
                            exercises = currentGymExercises,
                            onSelectDay = { viewModel.selectGymDay(it) },
                            onToggleExercise = { viewModel.toggleGymExercise(it) },
                            onUpdateSetCount = { ex, count -> viewModel.updateGymSetCount(ex, count) },
                            isSheetSyncing = isSheetSyncing,
                            onSyncGoogleSheet = { viewModel.syncWithGoogleSheet() },
                            onOpenSettings = { viewModel.openSettingsDialog() }
                        )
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
                    availableGeminiModels = availableGeminiModels,
                    isLoadingGeminiModels = isLoadingGeminiModels,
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
                    onRefreshGeminiModels = { apiKey ->
                        viewModel.refreshGeminiModels(apiKey)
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
        }
    }
}
