package com.example.ui.viewmodel

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.health.CaloricExpenditureSnapshot
import com.example.data.health.GoogleHealthSyncManager
import com.example.data.health.HuaweiHealthStatus
import com.example.data.health.NutrientPushSummary
import com.example.data.health.NutritionSyncDestination
import com.example.data.local.BodyCompEntity
import com.example.data.local.GymExerciseEntity
import com.example.data.local.IceProfileEntity
import com.example.data.local.LabResultEntity
import com.example.data.local.MealEntity
import com.example.data.local.MedicalVisitEntity
import com.example.data.local.MedicationEntity
import com.example.data.local.SleepEntity
import com.example.data.local.VaccineEntity
import com.example.data.local.WorkoutEntity
import com.example.data.model.CategoryType
import com.example.data.model.DailySummary
import com.example.data.model.GeminiChatMessage
import com.example.data.model.HealthConstants
import com.example.data.model.TomorrowPlanSummary
import com.example.data.remote.GeminiService
import com.example.data.remote.GoogleAppsScriptService
import com.example.data.remote.HealthHubGoogleAuthManager
import com.example.data.repository.HealthHubRepository
import com.example.di.DatabaseModule
import com.example.domain.HealthTelemetryFormatter
import com.example.domain.HubLedgerEvent
import com.example.domain.UpcomingObligation
import com.example.ui.components.HabitStreakItem
import com.example.ui.theme.AppLanguage
import com.example.ui.theme.AppThemeController
import com.example.ui.theme.AppThemeMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class HealthHubViewModel @JvmOverloads constructor(
    application: Application,
    private val repository: HealthHubRepository = DatabaseModule.provideHealthHubRepository(application),
    private val geminiService: GeminiService = DatabaseModule.provideGeminiService()
) : AndroidViewModel(application) {

    private val _selectedTabIndex = MutableStateFlow(0)
    val selectedTabIndex: StateFlow<Int> = _selectedTabIndex.asStateFlow()

    private val _appLanguage = MutableStateFlow(AppLanguage.TH)
    val appLanguage: StateFlow<AppLanguage> = _appLanguage.asStateFlow()

    private val _appThemeMode = MutableStateFlow(AppThemeMode.DARK)
    val appThemeMode: StateFlow<AppThemeMode> = _appThemeMode.asStateFlow()

    private val _selectedDate = MutableStateFlow("2026-10-23")
    val selectedDate: StateFlow<String> = _selectedDate.asStateFlow()

    private val _selectedGymDay = MutableStateFlow("P-01")
    val selectedGymDay: StateFlow<String> = _selectedGymDay.asStateFlow()

    private val _showSettingsDialog = MutableStateFlow(false)
    val showSettingsDialog: StateFlow<Boolean> = _showSettingsDialog.asStateFlow()

    private val _showMedicalScreen = MutableStateFlow(false)
    val showMedicalScreen: StateFlow<Boolean> = _showMedicalScreen.asStateFlow()

    private val _spreadsheetId = MutableStateFlow(HealthConstants.resolveDefaultSpreadsheetId())
    val spreadsheetId: StateFlow<String> = _spreadsheetId.asStateFlow()

    private val _isSheetSyncing = MutableStateFlow(false)
    val isSheetSyncing: StateFlow<Boolean> = _isSheetSyncing.asStateFlow()

    private val _lastSheetSyncTime = MutableStateFlow<String?>(null)
    val lastSheetSyncTime: StateFlow<String?> = _lastSheetSyncTime.asStateFlow()

    private val _sheetSyncStatus = MutableStateFlow<String?>("พร้อมซิงค์ฐานข้อมูล Google Sheet")
    val sheetSyncStatus: StateFlow<String?> = _sheetSyncStatus.asStateFlow()

    private val _gasWebhookUrl = MutableStateFlow(HealthConstants.resolveDefaultGasUrl())
    val gasWebhookUrl: StateFlow<String> = _gasWebhookUrl.asStateFlow()

    private val _googleSignedIn = MutableStateFlow(false)
    val googleSignedIn: StateFlow<Boolean> = _googleSignedIn.asStateFlow()

    private val _googleAccountEmail = MutableStateFlow("")
    val googleAccountEmail: StateFlow<String> = _googleAccountEmail.asStateFlow()

    private val _googleAccountName = MutableStateFlow("")
    val googleAccountName: StateFlow<String> = _googleAccountName.asStateFlow()

    private val _isGoogleAuthBusy = MutableStateFlow(false)
    val isGoogleAuthBusy: StateFlow<Boolean> = _isGoogleAuthBusy.asStateFlow()

    private val _geminiApiKey = MutableStateFlow("")
    val geminiApiKey: StateFlow<String> = _geminiApiKey.asStateFlow()

    private val _geminiModel = MutableStateFlow(GeminiService.DEFAULT_GEMINI_MODEL)
    val geminiModel: StateFlow<String> = _geminiModel.asStateFlow()

    private val _availableGeminiModels = MutableStateFlow(GeminiService.SUPPORTED_MODELS)
    val availableGeminiModels: StateFlow<List<GeminiService.Companion.AiModelOption>> =
        _availableGeminiModels.asStateFlow()

    private val _isLoadingGeminiModels = MutableStateFlow(false)
    val isLoadingGeminiModels: StateFlow<Boolean> = _isLoadingGeminiModels.asStateFlow()

    private val _isTestingAi = MutableStateFlow(false)
    val isTestingAi: StateFlow<Boolean> = _isTestingAi.asStateFlow()

    private val _aiConnectionStatus = MutableStateFlow<String?>(null)
    val aiConnectionStatus: StateFlow<String?> = _aiConnectionStatus.asStateFlow()

    val hasBuiltInGeminiKey: Boolean
        get() = geminiService.hasBuiltInApiKey()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _waterIntakeMl = MutableStateFlow(2250)
    val waterIntakeMl: StateFlow<Int> = _waterIntakeMl.asStateFlow()

    private val _completedTomorrowSlots = MutableStateFlow<Set<String>>(emptySet())

    private val _geminiChatMessages = MutableStateFlow(
        listOf(
            GeminiChatMessage(
                id = "welcome_msg",
                isUser = false,
                message = "สวัสดีครับ! 🤖 ผมโหลดฐานข้อมูลตัวอย่าง **2026_HealthHub** เรียบร้อยแล้ว:\n" +
                    "• **ภาพรวม:** ติดตามพลังงานรับเข้า, TDEE, โปรตีน, โซเดียม และคะแนนการนอน\n" +
                    "• เชื่อมต่อ Google Sheets หรือกดปุ่มคำถามด่วนเพื่อดูคำแนะนำได้เลยครับ!",
                timestampLabel = "AI Coach Ready"
            )
        )
    )
    val geminiChatMessages: StateFlow<List<GeminiChatMessage>> = _geminiChatMessages.asStateFlow()

    private val _isGeminiTyping = MutableStateFlow(false)
    val isGeminiTyping: StateFlow<Boolean> = _isGeminiTyping.asStateFlow()

    val dailySummaries: StateFlow<List<DailySummary>> = repository.getRecentSummaries()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val todayMeals: StateFlow<List<MealEntity>> = _selectedDate
        .flatMapLatest { date -> repository.getMealsForDate(date) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allMeals: StateFlow<List<MealEntity>> = repository.getAllMeals()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allWorkouts: StateFlow<List<WorkoutEntity>> = repository.getAllWorkouts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allBodyComp: StateFlow<List<BodyCompEntity>> = repository.getAllBodyComp()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allSleep: StateFlow<List<SleepEntity>> = repository.getAllSleep()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val currentGymExercises: StateFlow<List<GymExerciseEntity>> = _selectedGymDay
        .flatMapLatest { dayCode -> repository.getGymExercisesForDay(dayCode) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val healthSyncDelegate = HealthConnectSyncDelegate(
        application = application,
        scope = viewModelScope,
        repository = repository,
        selectedDateProvider = { _selectedDate.value },
        waterIntakeProvider = { _waterIntakeMl.value },
        dailySummariesProvider = { dailySummaries.value },
        gasWebhookUrlProvider = { _gasWebhookUrl.value },
        showSnackbar = ::showSnackbar
    )

    private val aiSnapDelegate = AiSnapDelegate(
        application = application,
        scope = viewModelScope,
        repository = repository,
        geminiService = geminiService,
        healthSyncDelegate = healthSyncDelegate,
        selectedDateProvider = { _selectedDate.value },
        gasWebhookUrlProvider = { _gasWebhookUrl.value },
        showSnackbar = ::showSnackbar
    )

    private val medicalDelegate = MedicalRecordsDelegate(
        application = application,
        scope = viewModelScope,
        repository = repository,
        gasWebhookUrlProvider = { _gasWebhookUrl.value },
        showSnackbar = ::showSnackbar
    )

    private val workoutCurveDelegate = WorkoutCurveDelegate(
        app = application,
        scope = viewModelScope,
        geminiService = geminiService,
        language = { _appLanguage.value },
        isSignedIn = { _googleSignedIn.value },
        workoutsProvider = { allWorkouts.value },
        sleepProvider = { allSleep.value },
        mealsProvider = { allMeals.value },
        bodyCompProvider = { allBodyComp.value }
    )

    val workoutCurveState: StateFlow<WorkoutCurveUiState> = workoutCurveDelegate.state

    fun syncWorkoutCurvesFromDrive() = workoutCurveDelegate.syncFromDrive()
    fun selectWorkoutCurveFile(file: com.example.data.health.DriveActivityFile) = workoutCurveDelegate.selectFile(file)
    fun loadLocalWorkoutCurveUri(uri: android.net.Uri, displayName: String? = null) = workoutCurveDelegate.loadLocalUri(uri, displayName)
    fun syncWorkoutCurvesFromStrava() = workoutCurveDelegate.syncFromStrava()
    fun selectStravaActivity(item: com.example.data.remote.StravaActivityItem) = workoutCurveDelegate.selectStravaActivity(item)
    fun reanalyzeWorkoutCurve() = workoutCurveDelegate.reanalyze()

    val activeYear: StateFlow<Int> = medicalDelegate.activeYear
    val medicalVisits: StateFlow<List<MedicalVisitEntity>> = medicalDelegate.medicalVisits
    val medications: StateFlow<List<MedicationEntity>> = medicalDelegate.medications
    val vaccines: StateFlow<List<VaccineEntity>> = medicalDelegate.vaccines
    val labResults: StateFlow<List<LabResultEntity>> = medicalDelegate.labResults
    val iceProfile: StateFlow<IceProfileEntity?> = medicalDelegate.iceProfile
    val hubOutboxEvents: StateFlow<List<HubLedgerEvent>> = medicalDelegate.hubOutboxEvents
    val upcomingObligations: StateFlow<List<UpcomingObligation>> = medicalDelegate.upcomingObligations

    val aiSnapForm: StateFlow<AiSnapFormState> = aiSnapDelegate.aiSnapForm
    val huaweiHealthStatus: StateFlow<HuaweiHealthStatus> = healthSyncDelegate.huaweiHealthStatus
    val isHuaweiHealthSyncing: StateFlow<Boolean> = healthSyncDelegate.isHuaweiHealthSyncing
    val huaweiHealthSyncMessage: StateFlow<String> = healthSyncDelegate.huaweiHealthSyncMessage
    val pendingHuaweiAuthIntent: StateFlow<Intent?> = healthSyncDelegate.pendingHuaweiAuthIntent
    val googleHealthSyncStatus: StateFlow<String> = healthSyncDelegate.googleHealthSyncStatus
    val isGoogleHealthSyncing: StateFlow<Boolean> = healthSyncDelegate.isGoogleHealthSyncing
    val isPullingWatchTelemetry: StateFlow<Boolean> = healthSyncDelegate.isPullingWatchTelemetry
    val lastGoogleHealthSyncTime: StateFlow<String?> = healthSyncDelegate.lastGoogleHealthSyncTime
    val autoSyncGoogleHealth: StateFlow<Boolean> = healthSyncDelegate.autoSyncGoogleHealth
    val nutritionSyncDestination: StateFlow<NutritionSyncDestination> = healthSyncDelegate.nutritionSyncDestination
    val isHealthConnectAvailable: StateFlow<Boolean> = healthSyncDelegate.isHealthConnectAvailable
    val hasHealthConnectPermission: StateFlow<Boolean> = healthSyncDelegate.hasHealthConnectPermission
    val healthConnectSdkStatus: StateFlow<Int> = healthSyncDelegate.healthConnectSdkStatus
    val pendingHealthPermissionRequest: StateFlow<Set<String>?> = healthSyncDelegate.pendingHealthPermissionRequest
    val lastSyncedExpenditure: StateFlow<CaloricExpenditureSnapshot?> = healthSyncDelegate.lastSyncedExpenditure
    val lastNutrientPushSummary: StateFlow<NutrientPushSummary?> = healthSyncDelegate.lastNutrientPushSummary

    private val _manualHabitOverrides = MutableStateFlow(
        mapOf(
            "habit_sleep" to true,
            "habit_protein" to true,
            "habit_pelvis" to true,
            "habit_burn" to true
        )
    )

    val habitStreakItems: StateFlow<List<HabitStreakItem>> = combine(
        dailySummaries,
        allSleep,
        _waterIntakeMl,
        _manualHabitOverrides
    ) { summaries, sleeps, water, overrides ->
        HealthTelemetryFormatter.buildHabitStreakItems(summaries, sleeps, water, overrides)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val tomorrowPlan: StateFlow<TomorrowPlanSummary> = combine(
        dailySummaries,
        _selectedDate,
        _completedTomorrowSlots,
        _appLanguage
    ) { summaries, selDate, completedIds, lang ->
        HealthTelemetryFormatter.buildTomorrowPlanSummary(summaries, selDate, completedIds, lang)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        HealthTelemetryFormatter.defaultTomorrowPlanSummary()
    )

    init {
        viewModelScope.launch {
            repository.ensureSeeded()
            _spreadsheetId.value = repository.getSpreadsheetId()
            _lastSheetSyncTime.value = repository.getLastSheetSyncTime()
            _gasWebhookUrl.value = repository.getGasWebhookUrl(HealthConstants.resolveDefaultGasUrl())
            val savedGeminiKey = repository.getSetting("gemini_api_key").orEmpty()
            val rawSavedModel = repository.getSetting("gemini_model")
            val savedGeminiModel = GeminiService.normalizeModelId(rawSavedModel)
            if (!rawSavedModel.isNullOrBlank() && rawSavedModel.trim() != savedGeminiModel) {
                repository.saveSetting("gemini_model", savedGeminiModel)
            }
            val cachedModels = GeminiService.deserializeModelOptionsJson(
                repository.getSetting("gemini_models_cache")
            )
            if (cachedModels.isNotEmpty()) {
                _availableGeminiModels.value = cachedModels
            }
            _geminiApiKey.value = savedGeminiKey
            _geminiModel.value = savedGeminiModel
            geminiService.setRuntimeConfig(savedGeminiKey, savedGeminiModel)
            _aiConnectionStatus.value = when {
                savedGeminiKey.isNotBlank() -> "ใช้ Custom API Key • $savedGeminiModel"
                geminiService.hasBuiltInApiKey() -> "เชื่อมต่อ Key จาก .env แล้ว • $savedGeminiModel"
                else -> "ยังไม่ได้ตั้งค่า API Key"
            }
            repository.getSetting("water_intake_ml")?.toIntOrNull()?.let { _waterIntakeMl.value = it }

            val isRobolectric = android.os.Build.FINGERPRINT.equals("robolectric", ignoreCase = true)
            healthSyncDelegate.initializeState(isRobolectric)
            medicalDelegate.initialize(isRobolectric)
            workoutCurveDelegate.initialize(isRobolectric)
            if (!isRobolectric) {
                val authState = HealthHubGoogleAuthManager.readAuthState(getApplication())
                _googleSignedIn.value = authState.isSignedIn
                _googleAccountEmail.value = authState.email
                _googleAccountName.value = authState.name
            }

            when (repository.getSetting("app_language")) {
                "EN" -> _appLanguage.value = AppLanguage.EN
                "TH" -> _appLanguage.value = AppLanguage.TH
            }

            when (repository.getSetting("app_theme_mode")) {
                "LIGHT" -> _appThemeMode.value = AppThemeMode.LIGHT
                else -> _appThemeMode.value = AppThemeMode.DARK
            }
            AppThemeController.currentMode = _appThemeMode.value

            if (!isRobolectric) {
                if (cachedModels.isEmpty() && (savedGeminiKey.isNotBlank() || geminiService.hasBuiltInApiKey())) {
                    refreshGeminiModels(silent = true)
                }
                val todayIso = java.time.LocalDate.now().toString()
                val latestLocal = repository.getLatestSyncedDate()
                _selectedDate.value = if (latestLocal.isNullOrBlank() || todayIso >= latestLocal) {
                    todayIso
                } else {
                    latestLocal
                }
                syncWithGoogleSheet(silentOnError = true)
            }
        }
    }

    fun selectTab(index: Int) {
        _selectedTabIndex.value = index.coerceIn(0, 3)
    }

    fun setAppLanguage(lang: AppLanguage) {
        _appLanguage.value = lang
        viewModelScope.launch { repository.saveSetting("app_language", lang.code) }
    }

    fun setAppThemeMode(mode: AppThemeMode) {
        _appThemeMode.value = mode
        AppThemeController.currentMode = mode
        viewModelScope.launch { repository.saveSetting("app_theme_mode", mode.code) }
    }

    fun toggleAppThemeMode() {
        val next = if (_appThemeMode.value == AppThemeMode.DARK) AppThemeMode.LIGHT else AppThemeMode.DARK
        setAppThemeMode(next)
    }

    fun selectTodayForDirectCapture() {
        val isRobolectric = android.os.Build.FINGERPRINT.equals("robolectric", ignoreCase = true)
        if (!isRobolectric) {
            selectDate(java.time.LocalDate.now().toString())
        }
    }

    fun selectDate(date: String) {
        _selectedDate.value = date
        viewModelScope.launch {
            repository.getSetting("water_intake_ml_$date")?.toIntOrNull()?.let { _waterIntakeMl.value = it }
        }
    }

    fun toggleTomorrowScheduleSlot(slotId: String) {
        val current = _completedTomorrowSlots.value.toMutableSet()
        val added = if (current.contains(slotId)) {
            current.remove(slotId); false
        } else {
            current.add(slotId); true
        }
        _completedTomorrowSlots.value = current
        showSnackbar(if (added) "✅ บันทึกแผนพรุ่งนี้เรียบร้อย!" else "↩️ ยกเลิกสถานะแผนพรุ่งนี้")
    }

    fun sendGeminiChatMessage(prompt: String) {
        val trimmed = prompt.trim()
        if (trimmed.isEmpty()) return
        val nowLabel = SimpleDateFormat("HH:mm", Locale.US).format(Date())
        _geminiChatMessages.value = _geminiChatMessages.value + GeminiChatMessage(
            id = "user_${System.currentTimeMillis()}",
            isUser = true,
            message = trimmed,
            timestampLabel = nowLabel
        )
        _isGeminiTyping.value = true

        viewModelScope.launch {
            val replyText = geminiService.chatWithHealthCoach(
                userMessage = trimmed,
                sheetContextMarkdown = generate14DayContextMarkdown()
            )
            _geminiChatMessages.value = _geminiChatMessages.value + GeminiChatMessage(
                id = "ai_${System.currentTimeMillis()}",
                isUser = false,
                message = replyText,
                timestampLabel = "Gemini Coach • $nowLabel"
            )
            _isGeminiTyping.value = false
        }
    }

    fun selectGymDay(dayCode: String) { _selectedGymDay.value = dayCode }
    fun openSettingsDialog() { _showSettingsDialog.value = true }
    fun closeSettingsDialog() { _showSettingsDialog.value = false }
    fun openMedicalScreen() { _showMedicalScreen.value = true }
    fun closeMedicalScreen() { _showMedicalScreen.value = false }

    fun updateGasUrl(url: String) {
        viewModelScope.launch {
            _gasWebhookUrl.value = url
            repository.saveGasWebhookUrl(url)
            showSnackbar("✅ GAS v4.0 Webhook URL saved!")
        }
    }

    fun updateSpreadsheetConfig(spreadsheetIdOrUrl: String, webhookUrl: String) {
        val resolvedId = GoogleAppsScriptService.extractSpreadsheetId(spreadsheetIdOrUrl)
        viewModelScope.launch {
            _spreadsheetId.value = resolvedId
            _gasWebhookUrl.value = webhookUrl
            repository.saveSpreadsheetId(resolvedId)
            repository.saveGasWebhookUrl(webhookUrl)
            showSnackbar("✅ บันทึกการเชื่อมต่อ Google Sheet เรียบร้อยแล้ว")
        }
    }

    fun updateAiConfig(apiKey: String, modelId: String) {
        val cleanKey = apiKey.trim()
        val resolvedModel = GeminiService.normalizeModelId(modelId)
        viewModelScope.launch {
            _geminiApiKey.value = cleanKey
            _geminiModel.value = resolvedModel
            geminiService.setRuntimeConfig(cleanKey, resolvedModel)
            repository.saveSetting("gemini_api_key", cleanKey)
            repository.saveSetting("gemini_model", resolvedModel)
            _aiConnectionStatus.value = when {
                cleanKey.isNotBlank() -> "ใช้ Custom API Key • $resolvedModel"
                geminiService.hasBuiltInApiKey() -> "เชื่อมต่อ Key จาก .env แล้ว • $resolvedModel"
                else -> "ยังไม่ได้ตั้งค่า API Key"
            }
            showSnackbar("🤖 บันทึกการตั้งค่า AI ($resolvedModel) เรียบร้อยแล้ว")
            if (cleanKey.isNotBlank()) {
                refreshGeminiModels(apiKeyOverride = cleanKey, silent = true)
            }
        }
    }

    fun refreshGeminiModels(apiKeyOverride: String = "", silent: Boolean = false) {
        if (_isLoadingGeminiModels.value) return
        viewModelScope.launch {
            _isLoadingGeminiModels.value = true
            val res = geminiService.fetchAvailableModels(apiKeyOverride.trim())
            _isLoadingGeminiModels.value = false
            res.onSuccess { models ->
                _availableGeminiModels.value = models
                repository.saveSetting("gemini_models_cache", GeminiService.serializeModelOptionsJson(models))
                if (models.none { it.id == _geminiModel.value }) {
                    val fallback = models.first().id
                    _geminiModel.value = fallback
                    geminiService.setRuntimeConfig(_geminiApiKey.value, fallback)
                    repository.saveSetting("gemini_model", fallback)
                }
                _aiConnectionStatus.value = "✅ พบ ${models.size} โมเดลจาก Google AI"
                if (!silent) {
                    showSnackbar("🤖 พบ ${models.size} โมเดลจาก Google AI แล้ว")
                }
            }.onFailure { err ->
                val msg = err.message ?: "ค้นหาโมเดลไม่สำเร็จ"
                if (!silent) {
                    _aiConnectionStatus.value = "⚠️ $msg"
                    showSnackbar("⚠️ $msg")
                }
            }
        }
    }

    fun testAiConnection(apiKeyOverride: String, modelId: String) {
        if (_isTestingAi.value) return
        val resolvedModel = GeminiService.normalizeModelId(modelId)
        viewModelScope.launch {
            _isTestingAi.value = true
            _aiConnectionStatus.value = "กำลังทดสอบเชื่อมต่อ $resolvedModel..."
            val res = geminiService.testConnection(
                apiKeyOverride = apiKeyOverride.trim(),
                modelOverride = resolvedModel
            )
            _isTestingAi.value = false
            if (res.isSuccess) {
                val msg = res.getOrNull() ?: "เชื่อมต่อสำเร็จ ($resolvedModel)"
                _aiConnectionStatus.value = "✅ $msg"
                showSnackbar("✅ $msg")
            } else {
                val err = res.exceptionOrNull()?.message ?: "เชื่อมต่อไม่สำเร็จ"
                _aiConnectionStatus.value = "⚠️ $err"
                showSnackbar("⚠️ $err")
            }
        }
    }

    fun resetToDefaultSpreadsheet() {
        viewModelScope.launch {
            val defaultId = HealthConstants.resolveDefaultSpreadsheetId()
            val defaultGas = HealthConstants.resolveDefaultGasUrl()
            _spreadsheetId.value = defaultId
            _gasWebhookUrl.value = defaultGas
            repository.saveSpreadsheetId(defaultId)
            repository.saveGasWebhookUrl(defaultGas)
            showSnackbar("🔄 รีเซ็ตเป็น Master HealthHub Sheet แล้ว กำลังดึงข้อมูล...")
            syncWithGoogleSheet()
        }
    }

    fun setGoogleAuthBusy(busy: Boolean) {
        _isGoogleAuthBusy.value = busy
    }

    fun reportGoogleAuthError(message: String) {
        _isGoogleAuthBusy.value = false
        showSnackbar("⚠️ $message")
    }

    fun completeGoogleSignIn(accessToken: String) {
        viewModelScope.launch {
            _isGoogleAuthBusy.value = true
            try {
                val profile = HealthHubGoogleAuthManager.fetchUserProfile(accessToken)
                val email = profile?.email.orEmpty()
                val name = profile?.name.orEmpty().ifBlank { email }
                HealthHubGoogleAuthManager.saveGoogleAuth(
                    context = getApplication(),
                    email = email,
                    name = name,
                    accessToken = accessToken,
                )
                _googleSignedIn.value = true
                _googleAccountEmail.value = email
                _googleAccountName.value = name
                syncWithGoogleSheetInternal(
                    silentOnError = false,
                    preferDriveRestore = true,
                    accessTokenOverride = accessToken,
                )
            } finally {
                _isGoogleAuthBusy.value = false
            }
        }
    }

    fun signOutGoogle() {
        viewModelScope.launch {
            _isGoogleAuthBusy.value = true
            try {
                HealthHubGoogleAuthManager.signOut(getApplication())
                _googleSignedIn.value = false
                _googleAccountEmail.value = ""
                _googleAccountName.value = ""
                _sheetSyncStatus.value = "ออกจากระบบ Google แล้ว (ใช้ GAS/GViz เดิมได้)"
                showSnackbar("ออกจากระบบบัญชี Google แล้ว")
            } finally {
                _isGoogleAuthBusy.value = false
            }
        }
    }

    fun syncWithGoogleSheet(silentOnError: Boolean = false) {
        if (_isSheetSyncing.value) return
        viewModelScope.launch {
            syncWithGoogleSheetInternal(silentOnError = silentOnError)
        }
    }

    private suspend fun syncWithGoogleSheetInternal(
        silentOnError: Boolean = false,
        preferDriveRestore: Boolean = false,
        accessTokenOverride: String? = null,
    ) {
        if (_isSheetSyncing.value) return
        _isSheetSyncing.value = true
        val isRobolectric = android.os.Build.FINGERPRINT.equals("robolectric", ignoreCase = true)
        val token = when {
            !accessTokenOverride.isNullOrBlank() -> accessTokenOverride
            !isRobolectric && _googleSignedIn.value ->
                HealthHubGoogleAuthManager.getValidAccessTokenSilently(getApplication())
            else -> null
        }
        _sheetSyncStatus.value = if (!token.isNullOrBlank()) {
            "กำลังซิงค์ผ่าน Google Drive & Sheets API..."
        } else {
            "กำลังดึงข้อมูลจาก Google Sheet..."
        }
        val result = repository.syncWithGoogleDriveOrGas(
            spreadsheetId = _spreadsheetId.value,
            webhookUrl = _gasWebhookUrl.value,
            accessToken = token,
            activeYear = activeYear.value,
            preferDriveRestore = preferDriveRestore,
        )
        _isSheetSyncing.value = false
        if (result.isSuccess) {
            val outcome = result.getOrThrow()
            val count = outcome.itemCount
            _spreadsheetId.value = outcome.resolvedSpreadsheetId
            if (!outcome.restoredGasUrl.isNullOrBlank()) {
                _gasWebhookUrl.value = outcome.restoredGasUrl
            }
            if (outcome.restoredActiveYear != null && outcome.restoredActiveYear != activeYear.value) {
                medicalDelegate.switchActiveYear(outcome.restoredActiveYear)
            }
            val syncedGeminiKey = repository.getSetting("gemini_api_key").orEmpty().trim()
            val syncedGeminiModel = GeminiService.normalizeModelId(
                repository.getSetting("gemini_model").orEmpty().trim()
                    .ifBlank { _geminiModel.value }
            )
            if (syncedGeminiKey.isNotBlank() && syncedGeminiKey != _geminiApiKey.value) {
                _geminiApiKey.value = syncedGeminiKey
            }
            if (syncedGeminiModel != _geminiModel.value) {
                _geminiModel.value = syncedGeminiModel
                repository.saveSetting("gemini_model", syncedGeminiModel)
            }
            if (syncedGeminiKey.isNotBlank()) {
                geminiService.setRuntimeConfig(syncedGeminiKey, syncedGeminiModel)
            }
            _lastSheetSyncTime.value = repository.getLastSheetSyncTime()
            val latest = repository.getLatestSyncedDate()
            val todayIso = java.time.LocalDate.now().toString()
            if (!isRobolectric && (latest.isNullOrBlank() || todayIso >= latest)) {
                _selectedDate.value = todayIso
            } else if (!latest.isNullOrBlank()) {
                _selectedDate.value = latest
            }
            val viaLabel = if (outcome.usedDirectSheetsApi) "Google Drive" else "Google Sheet"
            _sheetSyncStatus.value = "ซิงค์สำเร็จ via $viaLabel ($count รายการ • ล่าสุด ${latest ?: todayIso})"
            showSnackbar("✅ ซิงค์สำเร็จ $count รายการจาก $viaLabel!")

            if (!isRobolectric &&
                autoSyncGoogleHealth.value &&
                !isGoogleHealthSyncing.value &&
                healthSyncDelegate.googleHealthSyncManager.hasNutritionWritePermission(getApplication())
            ) {
                healthSyncDelegate.syncHistoryInternal(
                    daysLimit = 14L,
                    replaceExisting = false,
                    silent = true,
                    oneTimeBackfillFlagKey = GoogleHealthSyncManager.FULL_BACKFILL_FLAG_V3
                )
            }
        } else {
            val err = result.exceptionOrNull()?.message ?: "ไม่สามารถเชื่อมต่อ Google Sheet ได้"
            _sheetSyncStatus.value = "โหมดออฟไลน์ / รอซิงค์ ($err)"
            if (!silentOnError) showSnackbar("⚠️ เกิดข้อผิดพลาดในการซิงค์: $err")
        }
    }

    fun showSnackbar(message: String) { _snackbarMessage.value = message }
    fun clearSnackbarMessage() { _snackbarMessage.value = null }

    fun addWater(amountMl: Int) {
        val newAmount = (_waterIntakeMl.value + amountMl).coerceAtLeast(0)
        _waterIntakeMl.value = newAmount
        val currentDate = _selectedDate.value
        val isRobolectric = android.os.Build.FINGERPRINT.equals("robolectric", ignoreCase = true)
        viewModelScope.launch {
            repository.saveSetting("water_intake_ml", newAmount.toString())
            repository.saveSetting("water_intake_ml_$currentDate", newAmount.toString())
            if (autoSyncGoogleHealth.value && !isRobolectric && newAmount > 0) {
                try { healthSyncDelegate.googleHealthSyncManager.syncHydration(getApplication(), newAmount, currentDate) } catch (_: Exception) {}
            }
        }
        showSnackbar(
            if (newAmount >= 3000) "💧 Hydration target crushed ($newAmount / 3,000 ml)! Streak +1 🔥"
            else "💧 Logged +${amountMl}ml ($newAmount / 3,000 ml)"
        )
    }

    fun resetWater() {
        _waterIntakeMl.value = 0
        val currentDate = _selectedDate.value
        viewModelScope.launch {
            repository.saveSetting("water_intake_ml", "0")
            repository.saveSetting("water_intake_ml_$currentDate", "0")
        }
        showSnackbar("💧 Hydration log reset for today")
    }

    fun toggleHabit(habitId: String) {
        val currentOverrides = _manualHabitOverrides.value.toMutableMap()
        val currentHabit = habitStreakItems.value.firstOrNull { it.id == habitId }
        val newStatus = !(currentHabit?.isCompleted ?: false)
        currentOverrides[habitId] = newStatus
        _manualHabitOverrides.value = currentOverrides
        val label = currentHabit?.title ?: "Habit"
        showSnackbar("$label ${if (newStatus) "completed! Streak maintained 🔥" else "marked pending"}")
    }

    fun refreshHealthConnectStatus() = healthSyncDelegate.refreshHealthConnectStatus()
    fun requestHealthConnectPermissions(onGranted: (() -> Unit)? = null) = healthSyncDelegate.requestHealthConnectPermissions(onGranted)
    fun consumePendingHealthPermissionRequest() = healthSyncDelegate.consumePendingHealthPermissionRequest()
    fun onHealthConnectPermissionsResult(granted: Set<String>) = healthSyncDelegate.onHealthConnectPermissionsResult(granted)
    fun refreshHuaweiHealthStatus() = healthSyncDelegate.refreshHuaweiHealthStatus()
    fun connectHuaweiHealth() = healthSyncDelegate.connectHuaweiHealth()
    fun consumePendingHuaweiAuthIntent() = healthSyncDelegate.consumePendingHuaweiAuthIntent()
    fun onHuaweiHealthAuthResult(data: Intent?) = healthSyncDelegate.onHuaweiHealthAuthResult(data)
    fun syncAllHistoryToHuaweiHealth(silent: Boolean = false) = healthSyncDelegate.syncAllHistoryToHuaweiHealth(silent)
    fun toggleGoogleHealthAutoSync() = healthSyncDelegate.toggleGoogleHealthAutoSync()
    fun setNutritionSyncDestination(destination: NutritionSyncDestination) =
        healthSyncDelegate.setNutritionSyncDestination(destination)
    fun cleanupDuplicateHealthConnectMeals(daysBack: Long = 30L) =
        healthSyncDelegate.cleanupDuplicateHealthConnectMeals(daysBack)
    fun syncAllHistoryToHealthConnect(replaceExisting: Boolean = true, silent: Boolean = false) =
        healthSyncDelegate.syncAllHistoryToHealthConnect(replaceExisting, silent)
    fun readDailyCaloricExpenditureFromHealthConnect(date: String? = null) =
        healthSyncDelegate.readDailyCaloricExpenditureFromHealthConnect(date)
    fun pullWatchTelemetryFromHealthConnect(daysBack: Long = 7L) =
        healthSyncDelegate.pullWatchTelemetryFromHealthConnect(daysBack)
    fun syncIntakeCaloriesToGoogleHealth(date: String? = null) =
        healthSyncDelegate.syncIntakeCaloriesToGoogleHealth(date)

    fun addQuickMeal(
        name: String,
        calories: Int,
        protein: Double,
        carbs: Double,
        fat: Double,
        sodium: Int,
        mealType: String,
        sugar: Double = 0.0,
        fiber: Double = 0.0,
        note: String = ""
    ) {
        viewModelScope.launch {
            val entity = MealEntity(
                date = _selectedDate.value,
                mealType = mealType,
                name = name,
                calories = calories,
                proteinG = protein,
                carbsG = carbs,
                fatG = fat,
                sugarG = sugar,
                fiberG = fiber,
                sodiumMg = sodium,
                note = note,
                isSynced = false
            )
            val insertedId = repository.addMealAndRecalculate(entity)
            val savedMeal = entity.copy(id = insertedId)
            healthSyncDelegate.syncSingleMealIfEnabled(savedMeal)
            repository.syncMealToGoogleSheet(_gasWebhookUrl.value, savedMeal)
            showSnackbar("🍽️ Logged $name ($calories kcal • ${protein.toInt()}g P)")
        }
    }

    fun deleteMeal(id: Long) {
        viewModelScope.launch {
            val meal = repository.getMealById(id)
            val targetDate = meal?.date?.takeIf { it.isNotBlank() } ?: _selectedDate.value
            val dayMeals = repository.getMealsForDate(targetDate).first()
            val stableClientId = GoogleHealthSyncManager.assignStableMealClientRecordIds(dayMeals)
                .firstOrNull { it.first.id == id }
                ?.second
            repository.deleteMealAndRecalculate(id, targetDate)
            if (autoSyncGoogleHealth.value) {
                if (stableClientId != null) {
                    healthSyncDelegate.googleHealthSyncManager.deleteMealRecordByClientId(getApplication(), stableClientId)
                }
                healthSyncDelegate.googleHealthSyncManager.deleteMealRecord(getApplication(), targetDate, id)
            }
            val sheetRes = if (meal != null) {
                repository.deleteMealFromSheetOrQueue(meal)
            } else {
                com.example.data.remote.SheetRowDeleteResult.NOT_FOUND
            }
            val msg = if (sheetRes == com.example.data.remote.SheetRowDeleteResult.FAILED) {
                "🗑️ ลบในเครื่องแล้ว (จะลบใน Google Sheets อัตโนมัติเมื่อซิงค์)"
            } else {
                "🗑️ ลบมื้ออาหารออกจากเครื่องและ Google Sheets แล้ว"
            }
            showSnackbar(msg)
        }
    }

    fun toggleGymExercise(exercise: GymExerciseEntity) {
        viewModelScope.launch { repository.toggleGymExercise(exercise) }
    }

    fun updateGymSetCount(exercise: GymExerciseEntity, count: Int) {
        viewModelScope.launch { repository.updateGymSetCount(exercise, count) }
    }

    fun selectGeminiModel(modelId: String) {
        updateAiConfig(_geminiApiKey.value, modelId)
    }

    fun onImageSelected(bitmap: Bitmap) = aiSnapDelegate.onImageSelected(bitmap)
    fun prepareCameraCaptureFile(forceNutritionCategory: Boolean = false) =
        aiSnapDelegate.prepareCameraCaptureFile(forceNutritionCategory)
    fun onCameraCaptureResult(
        success: Boolean,
        explicitFilePath: String? = null,
        forceNutritionCategory: Boolean = false,
        onLoaded: (() -> Unit)? = null
    ) = aiSnapDelegate.onCameraCaptureResult(success, explicitFilePath, forceNutritionCategory, onLoaded)
    fun onGalleryUriSelected(uri: android.net.Uri, onLoaded: (() -> Unit)? = null) =
        aiSnapDelegate.onGalleryUriSelected(uri, onLoaded)
    fun onMultipleGalleryUrisSelected(uris: List<android.net.Uri>, onLoaded: (() -> Unit)? = null) =
        aiSnapDelegate.onMultipleGalleryUrisSelected(uris, onLoaded)
    fun enqueueBatchImages(bitmaps: List<Bitmap>, category: CategoryType = aiSnapForm.value.category) =
        aiSnapDelegate.enqueueBatchImages(bitmaps, category)
    fun setSavePhotosToDevice(enabled: Boolean) = aiSnapDelegate.setSavePhotosToDevice(enabled)
    fun setMultiScanMode(enabled: Boolean) = aiSnapDelegate.setMultiScanMode(enabled)
    fun selectQueueItem(itemId: String) = aiSnapDelegate.selectQueueItem(itemId)
    fun retryQueueItem(itemId: String) = aiSnapDelegate.retryQueueItem(itemId)
    fun removeQueueItem(itemId: String) = aiSnapDelegate.removeQueueItem(itemId)
    fun clearSavedQueueItems() = aiSnapDelegate.clearSavedQueueItems()
    fun saveAllQueueItems() = aiSnapDelegate.saveAllQueueItems(
        healthSyncDelegate.googleHealthSyncManager,
        healthSyncDelegate.huaweiHealthSyncManager
    )
    fun onSharedImageReceived(bitmap: Bitmap, mealHint: String = "") =
        aiSnapDelegate.onSharedImageReceived(bitmap, mealHint)
    fun onSharedImagesReceived(bitmaps: List<Bitmap>, hint: String = "") =
        aiSnapDelegate.onSharedImagesReceived(bitmaps, hint)
    fun setMergeStrategy(strategy: com.example.domain.ReconciliationMergeStrategy) =
        aiSnapDelegate.setMergeStrategy(strategy)
    fun captureMealPhotoAndEstimateWithGemini(bitmap: Bitmap, mealHint: String = "") =
        aiSnapDelegate.captureMealPhotoAndEstimateWithGemini(bitmap, mealHint)
    fun reanalyzeNutritionFromTitle(preserveUserTitle: Boolean = true) =
        aiSnapDelegate.reanalyzeNutritionFromTitle(preserveUserTitle)
    fun analyzeAndAutoLogMealFromCamera(bitmap: Bitmap, mealHint: String = "") =
        aiSnapDelegate.analyzeAndAutoLogMealFromCamera(bitmap, mealHint)
    fun recalculateCaloriesFromMacros() = aiSnapDelegate.recalculateCaloriesFromMacros()
    fun loadPresetSample(category: CategoryType, bitmap: Bitmap) = aiSnapDelegate.loadPresetSample(category, bitmap)
    fun clearAiImage() = aiSnapDelegate.clearAiImage()
    fun setAiCategory(category: CategoryType) = aiSnapDelegate.setAiCategory(category)

    fun updateAiFormField(
        title: String? = null,
        calories: String? = null,
        protein: String? = null,
        carbs: String? = null,
        fat: String? = null,
        sodium: String? = null,
        workoutType: String? = null,
        distanceKm: String? = null,
        durationMin: String? = null,
        activeBurnKcal: String? = null,
        avgHr: String? = null,
        elevationDPlus: String? = null,
        sourceDevice: String? = null,
        weightKg: String? = null,
        bodyFatPct: String? = null,
        smmKg: String? = null,
        aptCm: String? = null,
        sleepDurationHours: String? = null,
        sleepScore: String? = null,
        sleepHrvMs: String? = null,
        entryDate: String? = null,
        deepSleepPct: String? = null,
        avgSleepHr: String? = null,
        waterPct: String? = null,
        visceralFat: String? = null,
        cadence: String? = null,
        gctMs: String? = null
    ) = aiSnapDelegate.updateAiFormField(
        title, calories, protein, carbs, fat, sodium,
        workoutType, distanceKm, durationMin, activeBurnKcal, avgHr, elevationDPlus,
        sourceDevice, weightKg, bodyFatPct, smmKg, aptCm,
        sleepDurationHours, sleepScore, sleepHrvMs,
        entryDate, deepSleepPct, avgSleepHr, waterPct, visceralFat, cadence, gctMs
    )

    fun analyzeImage() = aiSnapDelegate.analyzeImage()
    fun saveAiSnapToDatabaseAndSync() = aiSnapDelegate.saveAiSnapToDatabaseAndSync(
        healthSyncDelegate.googleHealthSyncManager,
        healthSyncDelegate.huaweiHealthSyncManager
    )

    fun generate14DayContextMarkdown(): String =
        HealthTelemetryFormatter.format14DayContextMarkdown(dailySummaries.value)

    fun addMedicalVisit(visit: MedicalVisitEntity) = medicalDelegate.addMedicalVisit(visit)
    fun deleteMedicalVisit(id: Long) = medicalDelegate.deleteMedicalVisit(id)
    fun addMedication(med: MedicationEntity) = medicalDelegate.addMedication(med)
    fun deleteMedication(id: Long) = medicalDelegate.deleteMedication(id)
    fun addVaccine(vaccine: VaccineEntity) = medicalDelegate.addVaccine(vaccine)
    fun deleteVaccine(id: Long) = medicalDelegate.deleteVaccine(id)
    fun addLabResult(lab: LabResultEntity) = medicalDelegate.addLabResult(lab)
    fun deleteLabResult(id: Long) = medicalDelegate.deleteLabResult(id)
    fun saveIceProfile(profile: IceProfileEntity) = medicalDelegate.saveIceProfile(profile)
    fun switchActiveYear(year: Int) = medicalDelegate.switchActiveYear(year)
    fun executeYearlyRollover(targetYear: Int) = medicalDelegate.executeYearlyRollover(targetYear)
}
