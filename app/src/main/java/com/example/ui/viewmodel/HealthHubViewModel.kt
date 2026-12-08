package com.example.ui.viewmodel

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.NutritionRecord
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.BodyCompEntity
import com.example.data.local.GymExerciseEntity
import com.example.data.local.MealEntity
import com.example.data.local.SleepEntity
import com.example.data.local.WorkoutEntity
import com.example.data.model.CategoryType
import com.example.data.model.DailySummary
import com.example.data.model.GeminiChatMessage
import com.example.data.model.HealthConstants
import com.example.data.model.TomorrowPlanSummary
import com.example.data.model.TomorrowScheduleSlot
import com.example.data.remote.GeminiService
import com.example.data.repository.HealthHubRepository
import com.example.di.DatabaseModule
import com.example.ui.components.HabitStreakItem
import com.example.data.health.BidirectionalHealthSyncResult
import com.example.data.health.CaloricExpenditureSnapshot
import com.example.data.health.GoogleHealthSyncManager
import com.example.data.health.HealthConnectSyncScheduler
import com.example.data.health.HealthSyncResult
import com.example.data.health.HistoryBackfillResult
import com.example.data.health.HuaweiHealthStatus
import com.example.data.health.HuaweiHealthSyncManager
import com.example.data.health.HuaweiSyncResult
import com.example.data.health.NutrientPushSummary
import com.example.ui.theme.AppLanguage
import com.example.ui.theme.ClayLavender
import com.example.ui.theme.CrystalIce
import com.example.ui.theme.EmeraldMist
import com.example.ui.theme.SoftCoralRose
import com.example.ui.theme.WarmChampagne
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

import com.example.data.remote.FoodComponentMacro
import com.example.data.remote.GoogleAppsScriptService

data class AiSnapFormState(
    val isAnalyzing: Boolean = false,
    val imageBitmap: Bitmap? = null,
    val category: CategoryType = CategoryType.NUTRITION,
    val title: String = "",
    val calories: String = "",
    val protein: String = "",
    val carbs: String = "",
    val fat: String = "",
    val sodium: String = "",
    val sugar: String = "",
    val fiber: String = "",
    val mealType: String = "มื้อหลัก",
    val portionGrams: String = "350",
    val confidencePct: Int = 94,
    val macroQualityGrade: String = "A+ High-Protein Lean",
    val detectedIngredients: List<String> = emptyList(),
    val itemizedMacros: List<FoodComponentMacro> = emptyList(),
    val coachRecommendation: String = "",
    val workoutType: String = "",
    val distanceKm: String = "",
    val durationMin: String = "",
    val activeBurnKcal: String = "",
    val avgHr: String = "",
    val elevationDPlus: String = "",
    val sourceDevice: String = "Huawei Scale",
    val weightKg: String = "",
    val bodyFatPct: String = "",
    val smmKg: String = "",
    val waterPct: String = "",
    val aptCm: String = "",
    val sleepDurationHours: String = "",
    val sleepScore: String = "",
    val sleepHrvMs: String = "",
    val notes: String = "",
    val statusMessage: String? = null
)

class HealthHubViewModel @JvmOverloads constructor(
    application: Application,
    private val repository: HealthHubRepository = DatabaseModule.provideHealthHubRepository(application),
    private val geminiService: GeminiService = DatabaseModule.provideGeminiService()
) : AndroidViewModel(application) {

    private val _selectedTabIndex = MutableStateFlow(0)
    val selectedTabIndex: StateFlow<Int> = _selectedTabIndex.asStateFlow()

    private val _appLanguage = MutableStateFlow(AppLanguage.TH)
    val appLanguage: StateFlow<AppLanguage> = _appLanguage.asStateFlow()

    private val _selectedDate = MutableStateFlow("2026-10-23")
    val selectedDate: StateFlow<String> = _selectedDate.asStateFlow()

    private val _selectedGymDay = MutableStateFlow("P-01")
    val selectedGymDay: StateFlow<String> = _selectedGymDay.asStateFlow()

    private val _aiSnapForm = MutableStateFlow(AiSnapFormState())
    val aiSnapForm: StateFlow<AiSnapFormState> = _aiSnapForm.asStateFlow()

    private val _showSettingsDialog = MutableStateFlow(false)
    val showSettingsDialog: StateFlow<Boolean> = _showSettingsDialog.asStateFlow()

    private val _showEcosystemDialog = MutableStateFlow(false)
    val showEcosystemDialog: StateFlow<Boolean> = _showEcosystemDialog.asStateFlow()

    private val _showReelShowcaseDialog = MutableStateFlow(false)
    val showReelShowcaseDialog: StateFlow<Boolean> = _showReelShowcaseDialog.asStateFlow()

    private val _spreadsheetId = MutableStateFlow(HealthConstants.DEFAULT_SPREADSHEET_ID)
    val spreadsheetId: StateFlow<String> = _spreadsheetId.asStateFlow()

    private val _isSheetSyncing = MutableStateFlow(false)
    val isSheetSyncing: StateFlow<Boolean> = _isSheetSyncing.asStateFlow()

    private val _lastSheetSyncTime = MutableStateFlow<String?>(null)
    val lastSheetSyncTime: StateFlow<String?> = _lastSheetSyncTime.asStateFlow()

    private val _sheetSyncStatus = MutableStateFlow<String?>("พร้อมซิงค์ฐานข้อมูล Google Sheet")
    val sheetSyncStatus: StateFlow<String?> = _sheetSyncStatus.asStateFlow()

    private val _gasWebhookUrl = MutableStateFlow(HealthConstants.DEFAULT_GAS_URL)
    val gasWebhookUrl: StateFlow<String> = _gasWebhookUrl.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val googleHealthSyncManager = GoogleHealthSyncManager()
    private val huaweiHealthSyncManager = HuaweiHealthSyncManager()

    private val _huaweiHealthStatus = MutableStateFlow(HuaweiHealthStatus())
    val huaweiHealthStatus: StateFlow<HuaweiHealthStatus> = _huaweiHealthStatus.asStateFlow()

    private val _isHuaweiHealthSyncing = MutableStateFlow(false)
    val isHuaweiHealthSyncing: StateFlow<Boolean> = _isHuaweiHealthSyncing.asStateFlow()

    private val _huaweiHealthSyncMessage = MutableStateFlow("ยังไม่ได้ตรวจสอบ Huawei Health Kit")
    val huaweiHealthSyncMessage: StateFlow<String> = _huaweiHealthSyncMessage.asStateFlow()

    private val _pendingHuaweiAuthIntent = MutableStateFlow<Intent?>(null)
    val pendingHuaweiAuthIntent: StateFlow<Intent?> = _pendingHuaweiAuthIntent.asStateFlow()

    private val _googleHealthSyncStatus = MutableStateFlow<String>("พร้อมซิงค์รายการอาหารเข้า Google Health Connect")
    val googleHealthSyncStatus: StateFlow<String> = _googleHealthSyncStatus.asStateFlow()

    private val _isGoogleHealthSyncing = MutableStateFlow(false)
    val isGoogleHealthSyncing: StateFlow<Boolean> = _isGoogleHealthSyncing.asStateFlow()

    private val _lastGoogleHealthSyncTime = MutableStateFlow<String?>("23/10/2026, 20:15")
    val lastGoogleHealthSyncTime: StateFlow<String?> = _lastGoogleHealthSyncTime.asStateFlow()

    private val _autoSyncGoogleHealth = MutableStateFlow(true)
    val autoSyncGoogleHealth: StateFlow<Boolean> = _autoSyncGoogleHealth.asStateFlow()

    private val _isHealthConnectAvailable = MutableStateFlow(false)
    val isHealthConnectAvailable: StateFlow<Boolean> = _isHealthConnectAvailable.asStateFlow()

    private val _hasHealthConnectPermission = MutableStateFlow(false)
    val hasHealthConnectPermission: StateFlow<Boolean> = _hasHealthConnectPermission.asStateFlow()

    private val _healthConnectSdkStatus = MutableStateFlow(HealthConnectClient.SDK_UNAVAILABLE)
    val healthConnectSdkStatus: StateFlow<Int> = _healthConnectSdkStatus.asStateFlow()

    private val _pendingHealthPermissionRequest = MutableStateFlow<Set<String>?>(null)
    val pendingHealthPermissionRequest: StateFlow<Set<String>?> = _pendingHealthPermissionRequest.asStateFlow()

    private var pendingActionAfterPermission: (() -> Unit)? = null

    private val _lastSyncedExpenditure = MutableStateFlow<CaloricExpenditureSnapshot?>(
        CaloricExpenditureSnapshot(
            date = "2026-10-23",
            activeCaloriesBurnedKcal = 0,
            totalCaloriesBurnedKcal = 2211,
            activeRecordsCount = 1,
            totalRecordsCount = 1,
            isFromSystemHealthConnect = false,
            sourceLabel = "Health Connect & 2026_HealthHub Telemetry"
        )
    )
    val lastSyncedExpenditure: StateFlow<CaloricExpenditureSnapshot?> = _lastSyncedExpenditure.asStateFlow()

    private val _lastNutrientPushSummary = MutableStateFlow<NutrientPushSummary?>(
        NutrientPushSummary(
            date = "2026-10-23",
            pushedMealsCount = 4,
            totalEnergyKcal = 2030,
            totalProteinG = 89.0,
            totalCarbsG = 226.0,
            totalFatG = 86.0,
            totalSodiumMg = 3190,
            recordIds = emptyList(),
            isPushedToSystemHealthConnect = false
        )
    )
    val lastNutrientPushSummary: StateFlow<NutrientPushSummary?> = _lastNutrientPushSummary.asStateFlow()

    private val _completedTomorrowSlots = MutableStateFlow<Set<String>>(emptySet())

    private val _geminiChatMessages = MutableStateFlow<List<GeminiChatMessage>>(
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

    private val _waterIntakeMl = MutableStateFlow(2250)
    val waterIntakeMl: StateFlow<Int> = _waterIntakeMl.asStateFlow()

    private val _manualHabitOverrides = MutableStateFlow<Map<String, Boolean>>(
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
        val currentSummary = summaries.firstOrNull()
        val latestSleep = sleeps.firstOrNull()

        val isWaterDone = overrides["habit_hydration"] ?: (water >= 3000)
        val isSleepDone = overrides["habit_sleep"] ?: ((latestSleep?.durationHours ?: 8.2) >= 7.5 || (currentSummary?.sleepScore ?: 88) >= 80)
        val isProteinDone = overrides["habit_protein"] ?: ((currentSummary?.proteinG ?: 138) >= 120)
        val isPelvisDone = overrides["habit_pelvis"] ?: true
        val isBurnDone = overrides["habit_burn"] ?: ((currentSummary?.activeBurnKcal ?: 590) >= 500)

        listOf(
            HabitStreakItem(
                id = "habit_hydration",
                title = "Hydration Target",
                category = "Fluid & Osmotic Balance",
                iconEmoji = "💧",
                currentVal = water.toFloat(),
                targetVal = 3000f,
                unit = "ml",
                streakDays = if (isWaterDone) 7 else 6,
                isCompleted = isWaterDone,
                accentColor = CrystalIce,
                detailSubtitle = "$water / 3,000 ml • Flush sodium and keep hydration high",
                weeklyHistory = listOf(true, true, true, true, true, true, isWaterDone)
            ),
            HabitStreakItem(
                id = "habit_sleep",
                title = "Sleep & Parasympathetic Recovery",
                category = "Circadian Rhythm",
                iconEmoji = "😴",
                currentVal = (latestSleep?.durationHours ?: 8.2).toFloat(),
                targetVal = 7.5f,
                unit = "hrs",
                streakDays = if (isSleepDone) 19 else 18,
                isCompleted = isSleepDone,
                accentColor = WarmChampagne,
                detailSubtitle = "${latestSleep?.durationHours ?: 8.2} hrs • HRV ${currentSummary?.sleepHrvMs ?: 84} ms • Score ${currentSummary?.sleepScore ?: 88}",
                weeklyHistory = listOf(true, true, true, true, true, true, isSleepDone)
            ),
            HabitStreakItem(
                id = "habit_protein",
                title = "120g Daily Protein Pace",
                category = "Metabolic MPS",
                iconEmoji = "🥩",
                currentVal = (currentSummary?.proteinG ?: 138).toFloat(),
                targetVal = 120f,
                unit = "g",
                streakDays = if (isProteinDone) 14 else 13,
                isCompleted = isProteinDone,
                accentColor = EmeraldMist,
                detailSubtitle = "${currentSummary?.proteinG ?: 138}g / 120g reached • Muscle mass protection",
                weeklyHistory = listOf(true, true, true, true, true, true, isProteinDone)
            ),
            HabitStreakItem(
                id = "habit_pelvis",
                title = "Pelvis APT Reset Mobility",
                category = "Biomechanics & Posture",
                iconEmoji = "🧘",
                currentVal = 10f,
                targetVal = 10f,
                unit = "min",
                streakDays = if (isPelvisDone) 9 else 8,
                isCompleted = isPelvisDone,
                accentColor = ClayLavender,
                detailSubtitle = "Visbody APT: ${currentSummary?.aptCm ?: 11.7} cm • 10m Posture & Glute Routine",
                weeklyHistory = listOf(true, true, true, true, true, true, isPelvisDone)
            ),
            HabitStreakItem(
                id = "habit_burn",
                title = "500 kcal Active Energy Burn",
                category = "Cardiorespiratory",
                iconEmoji = "🏃",
                currentVal = (currentSummary?.activeBurnKcal ?: 590).toFloat(),
                targetVal = 500f,
                unit = "kcal",
                streakDays = if (isBurnDone) 11 else 10,
                isCompleted = isBurnDone,
                accentColor = SoftCoralRose,
                detailSubtitle = "${currentSummary?.activeBurnKcal ?: 590} kcal • ${currentSummary?.workoutTitle ?: "Zone 2 + Microcycle"}",
                weeklyHistory = listOf(true, true, true, true, true, true, isBurnDone)
            )
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val tomorrowPlan: StateFlow<TomorrowPlanSummary> = combine(
        dailySummaries,
        _selectedDate,
        _completedTomorrowSlots,
        _appLanguage
    ) { summaries, selDate, completedIds, lang ->
        val isTh = lang == AppLanguage.TH
        val current = summaries.firstOrNull { it.date == selDate } ?: summaries.firstOrNull()
        val proteinToday = current?.proteinG ?: 89
        val sodiumToday = current?.sodiumMg ?: 3190
        val burnToday = current?.activeBurnKcal ?: 0
        val proteinGap = (HealthConstants.TARGET_PROTEIN_G - proteinGapSafe(proteinToday)).coerceAtLeast(0)
        val sodiumExcess = (sodiumToday - HealthConstants.MAX_SODIUM_MG).coerceAtLeast(0)

        val nextDateLabel = try {
            val nextDate = java.time.LocalDate.parse(selDate).plusDays(1)
            val formatted = nextDate.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"))
            val latestDate = summaries.firstOrNull()?.date ?: "2026-10-23"
            if (selDate == latestDate || selDate == "2026-10-23") {
                if (isTh) "$formatted (พรุ่งนี้)" else "$formatted (Tomorrow)"
            } else formatted
        } catch (_: Exception) {
            if (isTh) "วันถัดไป" else "Next Day"
        }

        val headline = if (isTh) {
            if (proteinGap > 0 && burnToday == 0) {
                "เติมโปรตีนเพิ่มอีก +${proteinGap}g ให้ถึงเป้า 120g • ดื่มน้ำระบายโซเดียมส่วนเกิน +${sodiumExcess}mg • กลับมาซ้อม Strength + แก้ APT"
            } else if (sodiumExcess > 500) {
                "โปรตีนผ่านเกณฑ์แล้ว! พรุ่งนี้โฟกัสดื่มน้ำ ≥3,000ml ลดโซเดียมสะสม และคุมแคลอรี่ ~2,050 kcal"
            } else {
                "รักษาวินัย Calorie Deficit ต่อเนื่อง คุมโปรตีน ≥125g และฝึก Pelvis APT Reset 10 นาที"
            }
        } else {
            if (proteinGap > 0 && burnToday == 0) {
                "Add +${proteinGap}g protein to hit 120g target • Flush +${sodiumExcess}mg excess sodium • Strength + APT Reset"
            } else if (sodiumExcess > 500) {
                "Protein goal reached! Focus on ≥3,000ml water to flush sodium and keep intake ~2,050 kcal"
            } else {
                "Maintain steady Calorie Deficit, keep protein ≥125g, and complete 10m Pelvis APT Reset"
            }
        }

        val focusPoints = if (isTh) {
            listOf(
                if (proteinGap > 0) "🥩 เสริมโปรตีนอีก +${proteinGap}g (วันนี้ได้ ${proteinToday}g/120g) แนะนำอกไก่ย่าง/ปลาลีน หรือเวย์ไอโซเลท 1.5 สกู๊ป"
                else "🥩 รักษาระดับโปรตีน ≥125g/วัน เพื่อรักษามวลกล้ามเนื้อ SMM 32.2 kg",
                if (sodiumExcess > 0) "🧂 ลดบวมโซเดียม: วันนี้รับโซเดียม ${sodiumToday} mg (เกินเกณฑ์ +${sodiumExcess} mg) พรุ่งนี้เลี่ยงน้ำซุปข้น/น้ำจิ้ม และดื่มน้ำ 3,000 ml"
                else "💧 รักษาสมดุลน้ำและโซเดียม ดื่มน้ำเปล่า 3,000 ml ตลอดวัน",
                if (burnToday == 0) "🏃 ตารางซ้อมพรุ่งนี้: วันนี้เป็นวันพัก (0 kcal) พรุ่งนี้จัดตาราง Upper Push + Pelvis APT Reset (เป้าเผาผลาญ 350 kcal)"
                else "🧘 ฟื้นฟูร่างกาย: วันนี้ซ้อมไป ${burnToday} kcal พรุ่งนี้เน้น Zone 2 เบาๆ หรือยืดเหยียดแก้ APT 11.7 cm"
            )
        } else {
            listOf(
                if (proteinGap > 0) "🥩 Add +${proteinGap}g protein (today: ${proteinToday}g/120g) via grilled chicken breast, lean fish, or 1.5 scoops whey isolate"
                else "🥩 Maintain ≥125g/day protein to preserve 32.2 kg Skeletal Muscle Mass (SMM)",
                if (sodiumExcess > 0) "🧂 Sodium flush: Today's sodium is ${sodiumToday} mg (+${sodiumExcess} mg over limit). Avoid heavy broth/sauces & drink 3,000 ml water"
                else "💧 Maintain hydration & electrolyte balance with 3,000 ml water throughout the day",
                if (burnToday == 0) "🏃 Tomorrow's Training: Rest day today (0 kcal). Schedule Upper Push + Pelvis APT Reset (Target ≥350 kcal)"
                else "🧘 Active Recovery: Burned ${burnToday} kcal today. Focus on light Zone 2 cardio & 10m APT mobility tomorrow"
            )
        }

        val slots = if (isTh) {
            listOf(
                TomorrowScheduleSlot(
                    id = "slot_morning",
                    timeBlock = "07:30 - 09:00 (เช้า)",
                    title = "ดื่มน้ำ 500ml หลังตื่น + มื้อเช้าโปรตีนสูงโซเดียมต่ำ",
                    subtitle = "แนะนำ: ไข่ต้ม 3 ฟอง + อกไก่/ธัญพืช ไม่ใส่น้ำตาล + เวย์ 1 สกู๊ป",
                    targetMetric = "480 kcal • 42g P",
                    iconEmoji = "🌅",
                    isCompleted = completedIds.contains("slot_morning")
                ),
                TomorrowScheduleSlot(
                    id = "slot_lunch",
                    timeBlock = "12:00 - 13:30 (กลางวัน)",
                    title = "มื้อหลักลีนโปรตีน (งดของทอด/เลี่ยงซุปต้มยำ)",
                    subtitle = "แนะนำ: ข้าวมันไก่ต้มล้วนไม่หนัง หรือเกาเหลาเนื้อน้ำใส",
                    targetMetric = "620 kcal • 40g P",
                    iconEmoji = "☀️",
                    isCompleted = completedIds.contains("slot_lunch")
                ),
                TomorrowScheduleSlot(
                    id = "slot_workout",
                    timeBlock = "17:00 - 18:00 (เย็น - ซ้อม)",
                    title = if (burnToday == 0) "ซ้อม Strength Training + Pelvis APT Reset" else "Pilates / Zone 2 Recovery & Mobility",
                    subtitle = "โฟกัส Incline Press + Dead Bug Pelvis Lock แก้เอียงเชิงกราน",
                    targetMetric = "Burn ≥350 kcal",
                    iconEmoji = "🏋️",
                    isCompleted = completedIds.contains("slot_workout")
                ),
                TomorrowScheduleSlot(
                    id = "slot_dinner",
                    timeBlock = "19:00 - 20:30 (มื้อเย็น)",
                    title = "มื้อเย็นย่อยง่ายโปรตีนครบ 120g + ปิดจบน้ำดื่ม 3,000 ml",
                    subtitle = "แนะนำ: ปลากะพงลวกจิ้ม/สเต็กอกไก่ + ผักลวก",
                    targetMetric = "550 kcal • 43g P",
                    iconEmoji = "🌙",
                    isCompleted = completedIds.contains("slot_dinner")
                )
            )
        } else {
            listOf(
                TomorrowScheduleSlot(
                    id = "slot_morning",
                    timeBlock = "07:30 - 09:00 (Morning)",
                    title = "500ml Morning Hydration + High-Protein Low-Sodium Breakfast",
                    subtitle = "3 Boiled Eggs + Lean Chicken / Whole Grains + 1 Scoop Whey",
                    targetMetric = "480 kcal • 42g P",
                    iconEmoji = "🌅",
                    isCompleted = completedIds.contains("slot_morning")
                ),
                TomorrowScheduleSlot(
                    id = "slot_lunch",
                    timeBlock = "12:00 - 13:30 (Lunch)",
                    title = "Lean Protein Lunch (Low Sodium / No Fried Food)",
                    subtitle = "Skinless Steamed Chicken Rice or Clear Beef Soup",
                    targetMetric = "620 kcal • 40g P",
                    iconEmoji = "☀️",
                    isCompleted = completedIds.contains("slot_lunch")
                ),
                TomorrowScheduleSlot(
                    id = "slot_workout",
                    timeBlock = "17:00 - 18:00 (Workout)",
                    title = if (burnToday == 0) "Strength Training + Pelvis APT Reset" else "Pilates / Zone 2 Recovery & Mobility",
                    subtitle = "Focus on Incline Press + Dead Bug Pelvis Lock for APT correction",
                    targetMetric = "Burn ≥350 kcal",
                    iconEmoji = "🏋️",
                    isCompleted = completedIds.contains("slot_workout")
                ),
                TomorrowScheduleSlot(
                    id = "slot_dinner",
                    timeBlock = "19:00 - 20:30 (Dinner)",
                    title = "Light High-Protein Dinner + Hit 3,000 ml Water Goal",
                    subtitle = "Steamed Seabass or Grilled Chicken Breast + Steamed Veggies",
                    targetMetric = "550 kcal • 43g P",
                    iconEmoji = "🌙",
                    isCompleted = completedIds.contains("slot_dinner")
                )
            )
        }

        TomorrowPlanSummary(
            targetDateLabel = nextDateLabel,
            basedOnDateLabel = selDate,
            headlineRecommendation = headline,
            proteinGapG = proteinGap,
            sodiumExcessMg = sodiumExcess,
            recommendedIntakeKcal = 2050,
            recommendedProteinG = 125,
            recommendedBurnKcal = if (burnToday == 0) 350 else 250,
            recommendedWaterMl = 3000,
            keyFocusPoints = focusPoints,
            scheduleSlots = slots
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        TomorrowPlanSummary(
            targetDateLabel = "24/10/2026 (พรุ่งนี้)",
            basedOnDateLabel = "2026-10-23",
            headlineRecommendation = "เติมโปรตีนเพิ่มอีก +31g ให้ถึงเป้า 120g • ดื่มน้ำระบายโซเดียมส่วนเกิน +890mg • ซ้อม Strength + แก้ APT",
            proteinGapG = 31,
            sodiumExcessMg = 890,
            recommendedIntakeKcal = 2050,
            recommendedProteinG = 125,
            recommendedBurnKcal = 350,
            recommendedWaterMl = 3000,
            keyFocusPoints = listOf(
                "🥩 เสริมโปรตีนอีก +31g (วันนี้ได้ 89g/120g)",
                "🧂 ลดบวมโซเดียม: วันนี้รับโซเดียม 3,190 mg พรุ่งนี้เลี่ยงน้ำซุปข้น",
                "🏃 ตารางซ้อมพรุ่งนี้: Upper Push + Pelvis APT Reset (350 kcal)"
            ),
            scheduleSlots = emptyList()
        )
    )

    private fun proteinGapSafe(currentP: Int): Int = currentP

    init {
        viewModelScope.launch {
            repository.ensureSeeded()
            _spreadsheetId.value = repository.getSpreadsheetId()
            _lastSheetSyncTime.value = repository.getLastSheetSyncTime()
            _gasWebhookUrl.value = repository.getGasWebhookUrl(HealthConstants.DEFAULT_GAS_URL)
            val savedWater = repository.getSetting("water_intake_ml")?.toIntOrNull()
            if (savedWater != null) {
                _waterIntakeMl.value = savedWater
            }
            _isHealthConnectAvailable.value = googleHealthSyncManager.isHealthConnectAvailable(getApplication())
            refreshHealthConnectStatus()
            refreshHuaweiHealthStatus()
            val savedAutoSync = repository.getSetting("google_health_auto_sync")
            if (savedAutoSync != null) {
                _autoSyncGoogleHealth.value = savedAutoSync.toBoolean()
            }
            val savedSyncTime = repository.getSetting("last_google_health_sync_time")
            if (savedSyncTime != null) {
                _lastGoogleHealthSyncTime.value = savedSyncTime
            }
            val savedLang = repository.getSetting("app_language")
            if (savedLang == "EN") {
                _appLanguage.value = AppLanguage.EN
            } else if (savedLang == "TH") {
                _appLanguage.value = AppLanguage.TH
            }
            val isRobolectric = android.os.Build.FINGERPRINT.equals("robolectric", ignoreCase = true)
            if (!isRobolectric) {
                val latestLocal = repository.getLatestSyncedDate()
                if (!latestLocal.isNullOrBlank()) {
                    _selectedDate.value = latestLocal
                }
                if (_autoSyncGoogleHealth.value) {
                    HealthConnectSyncScheduler.ensurePeriodicSyncScheduled(getApplication())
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
        viewModelScope.launch {
            repository.saveSetting("app_language", lang.code)
        }
    }

    fun selectDate(date: String) {
        _selectedDate.value = date
        viewModelScope.launch {
            val dateWater = repository.getSetting("water_intake_ml_$date")?.toIntOrNull()
            if (dateWater != null) {
                _waterIntakeMl.value = dateWater
            }
        }
    }

    fun toggleTomorrowScheduleSlot(slotId: String) {
        val current = _completedTomorrowSlots.value.toMutableSet()
        val added = if (current.contains(slotId)) {
            current.remove(slotId)
            false
        } else {
            current.add(slotId)
            true
        }
        _completedTomorrowSlots.value = current
        showSnackbar(if (added) "✅ บันทึกแผนพรุ่งนี้เรียบร้อย!" else "↩️ ยกเลิกสถานะแผนพรุ่งนี้")
    }

    fun sendGeminiChatMessage(prompt: String) {
        val trimmed = prompt.trim()
        if (trimmed.isEmpty()) return

        val nowLabel = java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(java.util.Date())
        val userMsg = GeminiChatMessage(
            id = "user_${System.currentTimeMillis()}",
            isUser = true,
            message = trimmed,
            timestampLabel = nowLabel
        )
        _geminiChatMessages.value = _geminiChatMessages.value + userMsg
        _isGeminiTyping.value = true

        viewModelScope.launch {
            val contextMd = generate14DayContextMarkdown()
            val replyText = geminiService.chatWithHealthCoach(
                userMessage = trimmed,
                sheetContextMarkdown = contextMd
            )
            val aiMsg = GeminiChatMessage(
                id = "ai_${System.currentTimeMillis()}",
                isUser = false,
                message = replyText,
                timestampLabel = "Gemini Coach • $nowLabel"
            )
            _geminiChatMessages.value = _geminiChatMessages.value + aiMsg
            _isGeminiTyping.value = false
        }
    }

    fun selectGymDay(dayCode: String) {
        _selectedGymDay.value = dayCode
    }

    fun openSettingsDialog() {
        _showSettingsDialog.value = true
    }

    fun closeSettingsDialog() {
        _showSettingsDialog.value = false
    }

    fun openEcosystemDialog() {
        _showEcosystemDialog.value = true
    }

    fun closeEcosystemDialog() {
        _showEcosystemDialog.value = false
    }

    fun openReelShowcaseDialog() {
        _showReelShowcaseDialog.value = true
    }

    fun closeReelShowcaseDialog() {
        _showReelShowcaseDialog.value = false
    }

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

    fun resetToDefaultSpreadsheet() {
        viewModelScope.launch {
            val defaultId = HealthConstants.DEFAULT_SPREADSHEET_ID
            _spreadsheetId.value = defaultId
            repository.saveSpreadsheetId(defaultId)
            showSnackbar("🔄 รีเซ็ตเป็น Master HealthHub Sheet แล้ว กำลังดึงข้อมูล...")
            syncWithGoogleSheet()
        }
    }

    fun syncWithGoogleSheet(silentOnError: Boolean = false) {
        if (_isSheetSyncing.value) return
        viewModelScope.launch {
            _isSheetSyncing.value = true
            _sheetSyncStatus.value = "กำลังดึงข้อมูลจาก Google Sheet ทั้ง 6 แท็บ..."
            val result = repository.syncFromGoogleSheet(_spreadsheetId.value, _gasWebhookUrl.value)
            _isSheetSyncing.value = false
            if (result.isSuccess) {
                val count = result.getOrNull() ?: 0
                val nowTime = repository.getLastSheetSyncTime()
                _lastSheetSyncTime.value = nowTime
                val latest = repository.getLatestSyncedDate()
                if (!latest.isNullOrBlank()) {
                    _selectedDate.value = latest
                }
                _sheetSyncStatus.value = "ซิงค์สำเร็จ ($count รายการ • ล่าสุด ${latest ?: ""})"
                showSnackbar("✅ ซิงค์สำเร็จ $count รายการจาก Google Sheet!")

                val isRobolectric = android.os.Build.FINGERPRINT.equals("robolectric", ignoreCase = true)
                if (!isRobolectric &&
                    _autoSyncGoogleHealth.value &&
                    !_isGoogleHealthSyncing.value &&
                    googleHealthSyncManager.hasNutritionWritePermission(getApplication())
                ) {
                    syncHistoryInternal(
                        daysLimit = 14L,
                        replaceExisting = false,
                        silent = true,
                        oneTimeBackfillFlagKey = GoogleHealthSyncManager.FULL_BACKFILL_FLAG_V3
                    )
                }
            } else {
                val err = result.exceptionOrNull()?.message ?: "ไม่สามารถเชื่อมต่อ Google Sheet ได้"
                _sheetSyncStatus.value = "โหมดออฟไลน์ / รอซิงค์ ($err)"
                if (!silentOnError) {
                    showSnackbar("⚠️ เกิดข้อผิดพลาดในการซิงค์: $err")
                }
            }
        }
    }

    fun showSnackbar(message: String) {
        _snackbarMessage.value = message
    }

    fun clearSnackbarMessage() {
        _snackbarMessage.value = null
    }

    fun addWater(amountMl: Int) {
        val newAmount = (_waterIntakeMl.value + amountMl).coerceAtLeast(0)
        _waterIntakeMl.value = newAmount
        val currentDate = _selectedDate.value
        val isRobolectric = android.os.Build.FINGERPRINT.equals("robolectric", ignoreCase = true)
        viewModelScope.launch {
            repository.saveSetting("water_intake_ml", newAmount.toString())
            repository.saveSetting("water_intake_ml_$currentDate", newAmount.toString())
            if (_autoSyncGoogleHealth.value && !isRobolectric && newAmount > 0) {
                try {
                    googleHealthSyncManager.syncHydration(getApplication(), newAmount, currentDate)
                } catch (_: Exception) {}
            }
        }
        if (newAmount >= 3000) {
            showSnackbar("💧 Hydration target crushed ($newAmount / 3,000 ml)! Streak +1 🔥")
        } else {
            showSnackbar("💧 Logged +${amountMl}ml ($newAmount / 3,000 ml)")
        }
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
        val statusText = if (newStatus) "completed! Streak maintained 🔥" else "marked pending"
        showSnackbar("$label $statusText")
    }

    fun refreshHealthConnectStatus() {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val sdkStatus = googleHealthSyncManager.getSdkStatus(app)
            val available = sdkStatus == HealthConnectClient.SDK_AVAILABLE
            _healthConnectSdkStatus.value = sdkStatus
            _isHealthConnectAvailable.value = available

            val hasPerm = if (available) {
                googleHealthSyncManager.hasNutritionWritePermission(app)
            } else {
                false
            }
            _hasHealthConnectPermission.value = hasPerm

            if (!_isGoogleHealthSyncing.value) {
                _googleHealthSyncStatus.value = when {
                    sdkStatus == HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED ->
                        "⚠️ กรุณาติดตั้ง/อัปเดต Google Health Connect จาก Play Store"
                    !available ->
                        "⚠️ อุปกรณ์นี้ยังไม่รองรับ Google Health Connect"
                    !hasPerm ->
                        "🔐 ยังไม่ได้อนุญาตสิทธิ์ส่งอาหารเข้า Google Health Connect (แตะเพื่อเชื่อมต่อ)"
                    else -> {
                        val current = _googleHealthSyncStatus.value
                        if (current.startsWith("⚠️") || current.startsWith("🔐")) {
                            "✅ เชื่อมต่อ Google Health Connect แล้ว • พร้อมส่งรายการอาหาร"
                        } else {
                            current
                        }
                    }
                }
            }
        }
    }

    fun requestHealthConnectPermissions(onGranted: (() -> Unit)? = null) {
        val app = getApplication<Application>()
        val sdkStatus = googleHealthSyncManager.getSdkStatus(app)
        _healthConnectSdkStatus.value = sdkStatus
        val available = sdkStatus == HealthConnectClient.SDK_AVAILABLE
        _isHealthConnectAvailable.value = available

        if (!available) {
            val msg = if (sdkStatus == HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED) {
                "⚠️ กรุณาติดตั้งหรืออัปเดต Google Health Connect จาก Play Store ก่อนใช้งาน"
            } else {
                "⚠️ อุปกรณ์นี้ยังไม่รองรับ Google Health Connect"
            }
            _googleHealthSyncStatus.value = msg
            showSnackbar(msg)
            return
        }

        pendingActionAfterPermission = onGranted
        _pendingHealthPermissionRequest.value = GoogleHealthSyncManager.ECOSYSTEM_PERMISSIONS
    }

    fun consumePendingHealthPermissionRequest() {
        _pendingHealthPermissionRequest.value = null
    }

    fun refreshHuaweiHealthStatus() {
        viewModelScope.launch {
            val status = huaweiHealthSyncManager.checkStatus(getApplication())
            _huaweiHealthStatus.value = status
            if (!_isHuaweiHealthSyncing.value) {
                _huaweiHealthSyncMessage.value = status.summaryMessage
            }
        }
    }

    fun connectHuaweiHealth() {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val status = huaweiHealthSyncManager.checkStatus(app)
            _huaweiHealthStatus.value = status
            if (!status.isAgConnectConfigured || !status.isHmsCoreInstalled || !status.isHuaweiHealthInstalled) {
                _huaweiHealthSyncMessage.value = status.summaryMessage
                showSnackbar(status.summaryMessage)
                return@launch
            }
            if (status.isAuthorized) {
                syncAllHistoryToHuaweiHealth(silent = false)
                return@launch
            }
            val authIntent = huaweiHealthSyncManager.createAuthorizationIntent(app)
            if (authIntent == null) {
                val msg = "⚠️ ไม่สามารถเปิดหน้าขอสิทธิ์ Huawei Health Kit ได้ (ตรวจสอบ agconnect-services.json)"
                _huaweiHealthSyncMessage.value = msg
                showSnackbar(msg)
            } else {
                _pendingHuaweiAuthIntent.value = authIntent
            }
        }
    }

    fun consumePendingHuaweiAuthIntent() {
        _pendingHuaweiAuthIntent.value = null
    }

    fun onHuaweiHealthAuthResult(data: Intent?) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val parsed = huaweiHealthSyncManager.parseAuthorizationResult(app, data)
            val status = huaweiHealthSyncManager.checkStatus(app)
            _huaweiHealthStatus.value = status
            if (parsed.isSuccess || status.isAuthorized) {
                _huaweiHealthSyncMessage.value = "✅ เชื่อมต่อ Huawei Health Kit สำเร็จ! กำลังซิงค์ข้อมูลย้อนหลัง..."
                syncAllHistoryToHuaweiHealth(silent = false)
            } else {
                val msg = "⚠️ ยังไม่ได้อนุญาตสิทธิ์ Huawei Health: ${parsed.exceptionOrNull()?.message ?: "ถูกยกเลิก"}"
                _huaweiHealthSyncMessage.value = msg
                showSnackbar(msg)
            }
        }
    }

    fun syncAllHistoryToHuaweiHealth(silent: Boolean = false) {
        if (_isHuaweiHealthSyncing.value) return
        viewModelScope.launch {
            _isHuaweiHealthSyncing.value = true
            _huaweiHealthSyncMessage.value = "กำลังซิงค์ข้อมูลอาหารและน้ำหนักเข้า Huawei Health..."
            try {
                val allMeals = repository.getAllMeals().first()
                val bodyComps = repository.getAllBodyComp().first()
                val summaries = repository.getRecentSummaries().first()
                val weightsByDate = linkedMapOf<String, Double>()
                summaries.filter { it.weightKg > 0.0 }.forEach { weightsByDate[it.date] = it.weightKg }
                bodyComps.filter { it.weightKg > 0.0 }.forEach { weightsByDate[it.date] = it.weightKg }

                when (val res = huaweiHealthSyncManager.syncHistory(getApplication(), allMeals, weightsByDate)) {
                    is HuaweiSyncResult.Success -> {
                        _huaweiHealthStatus.value = huaweiHealthSyncManager.checkStatus(getApplication())
                        _huaweiHealthSyncMessage.value = res.message
                        if (!silent) showSnackbar(res.message)
                    }
                    is HuaweiSyncResult.NotConfigured -> {
                        _huaweiHealthSyncMessage.value = res.reason
                        if (!silent) showSnackbar(res.reason)
                    }
                    is HuaweiSyncResult.AuthRequired -> {
                        _huaweiHealthSyncMessage.value = res.message
                        if (!silent) {
                            showSnackbar(res.message)
                            connectHuaweiHealth()
                        }
                    }
                    is HuaweiSyncResult.Error -> {
                        val msg = "❌ ซิงค์เข้า Huawei Health ไม่สำเร็จ: ${res.message}"
                        _huaweiHealthSyncMessage.value = msg
                        if (!silent) showSnackbar(msg)
                    }
                }
            } finally {
                _isHuaweiHealthSyncing.value = false
            }
        }
    }

    fun onHealthConnectPermissionsResult(granted: Set<String>) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val nutritionWritePerm = HealthPermission.getWritePermission(NutritionRecord::class)
            val hasPerm = granted.contains(nutritionWritePerm) ||
                (granted.isEmpty() && googleHealthSyncManager.hasNutritionWritePermission(app))
            _hasHealthConnectPermission.value = hasPerm

            if (hasPerm) {
                val action = pendingActionAfterPermission
                pendingActionAfterPermission = null
                if (action != null) {
                    action.invoke()
                } else {
                    _googleHealthSyncStatus.value = "✅ เชื่อมต่อ Google Health Connect สำเร็จ พร้อมส่งรายการอาหารแล้ว"
                    showSnackbar("✅ เชื่อมต่อ Google Health Connect สำเร็จ!")
                }
            } else {
                pendingActionAfterPermission = null
                _googleHealthSyncStatus.value = "⚠️ ยังไม่ได้อนุญาตสิทธิ์บันทึกอาหารใน Google Health Connect"
                showSnackbar("⚠️ ยังไม่ได้อนุญาตสิทธิ์บันทึกอาหารใน Google Health Connect")
            }
        }
    }

    private fun handleSingleMealHealthSyncResult(meal: MealEntity, result: HealthSyncResult) {
        when (result) {
            is HealthSyncResult.Success -> {
                _hasHealthConnectPermission.value = true
                val nowFormatted = java.text.SimpleDateFormat("hh:mm a", java.util.Locale.US).format(java.util.Date())
                _lastGoogleHealthSyncTime.value = "Today, $nowFormatted"
                _googleHealthSyncStatus.value = "✅ ส่ง '${meal.name}' (${meal.calories} kcal) เข้า Health Connect แล้ว"
                viewModelScope.launch {
                    repository.saveSetting("last_google_health_sync_time", "Today, $nowFormatted")
                }
            }
            is HealthSyncResult.PermissionRequired -> {
                _hasHealthConnectPermission.value = false
                _googleHealthSyncStatus.value = "🔐 กรุณาอนุญาตสิทธิ์ Health Connect เพื่อส่ง '${meal.name}' อัตโนมัติ"
            }
            is HealthSyncResult.Unavailable -> {
                _googleHealthSyncStatus.value = "⚠️ ไม่พบ Health Connect: ${result.reason}"
            }
            is HealthSyncResult.Error -> {
                _googleHealthSyncStatus.value = "❌ ส่ง '${meal.name}' เข้า Health Connect ไม่สำเร็จ: ${result.message}"
            }
        }
    }

    fun toggleGoogleHealthAutoSync() {
        val next = !_autoSyncGoogleHealth.value
        _autoSyncGoogleHealth.value = next
        val isRobolectric = android.os.Build.FINGERPRINT.equals("robolectric", ignoreCase = true)
        viewModelScope.launch {
            repository.saveSetting("google_health_auto_sync", next.toString())
        }
        if (!isRobolectric) {
            if (next) {
                HealthConnectSyncScheduler.ensurePeriodicSyncScheduled(getApplication())
            } else {
                HealthConnectSyncScheduler.cancelPeriodicSync(getApplication())
            }
        }
        if (next && _isHealthConnectAvailable.value && !_hasHealthConnectPermission.value) {
            requestHealthConnectPermissions()
        }
        showSnackbar(if (next) "⚡ Google Health Auto-Sync enabled" else "⏸️ Google Health Auto-Sync paused")
    }

    fun syncAllHistoryToHealthConnect(replaceExisting: Boolean = true, silent: Boolean = false) {
        viewModelScope.launch {
            syncHistoryInternal(
                daysLimit = null,
                replaceExisting = replaceExisting,
                silent = silent,
                oneTimeBackfillFlagKey = GoogleHealthSyncManager.FULL_BACKFILL_FLAG_V3
            )
        }
    }

    private suspend fun syncHistoryInternal(
        daysLimit: Long?,
        replaceExisting: Boolean,
        silent: Boolean,
        oneTimeBackfillFlagKey: String? = null
    ) {
        if (_isGoogleHealthSyncing.value) return
        _isGoogleHealthSyncing.value = true
        _googleHealthSyncStatus.value = if (daysLimit == null) {
            "กำลังซิงค์ข้อมูลอาหารและน้ำหนักย้อนหลังทั้งหมดเข้า Health Connect..."
        } else {
            "กำลังอัปเดตข้อมูล $daysLimit วันล่าสุดเข้า Health Connect..."
        }
        try {
            val allMeals = repository.getAllMeals().first()
            val bodyComps = repository.getAllBodyComp().first()
            val summaries = repository.getRecentSummaries().first()

            val weightsByDate = linkedMapOf<String, Double>()
            summaries.filter { it.weightKg > 0.0 }.forEach { weightsByDate[it.date] = it.weightKg }
            bodyComps.filter { it.weightKg > 0.0 }.forEach { weightsByDate[it.date] = it.weightKg }

            val (targetMeals, targetWeights) = if (daysLimit != null) {
                val cutoff = java.time.LocalDate.now().minusDays(daysLimit).toString()
                allMeals.filter { it.date >= cutoff } to weightsByDate.filterKeys { it >= cutoff }
            } else {
                allMeals to weightsByDate
            }

            val res: HistoryBackfillResult = googleHealthSyncManager.syncHistoryToHealthConnect(
                context = getApplication(),
                meals = allMeals,
                weightsByDate = weightsByDate,
                replaceExistingNutrition = replaceExisting,
                oneTimeBackfillFlagKey = oneTimeBackfillFlagKey,
                incrementalDaysLimit = daysLimit
            )

            if (_huaweiHealthStatus.value.isAuthorized) {
                try {
                    when (val hRes = huaweiHealthSyncManager.syncHistory(getApplication(), targetMeals, targetWeights)) {
                        is HuaweiSyncResult.Success -> _huaweiHealthSyncMessage.value = hRes.message
                        is HuaweiSyncResult.Error -> _huaweiHealthSyncMessage.value = "❌ ซิงค์เข้า Huawei Health ไม่สำเร็จ: ${hRes.message}"
                        else -> {}
                    }
                } catch (_: Exception) {}
            }

            when (val syncResult = res.syncResult) {
                is HealthSyncResult.Success -> {
                    _hasHealthConnectPermission.value = true
                    val nowFormatted = java.text.SimpleDateFormat("hh:mm a", java.util.Locale.US).format(java.util.Date())
                    _lastGoogleHealthSyncTime.value = "Today, $nowFormatted"
                    repository.saveSetting("last_google_health_sync_time", "Today, $nowFormatted")
                    val msg = "✅ ซิงค์ย้อนหลังครบ ${res.mealsSynced} มื้อ (${res.mealDaysCount} วัน) + น้ำหนัก ${res.weightsSynced} วัน เข้า Health Connect แล้ว!"
                    _googleHealthSyncStatus.value = msg
                    if (!silent) {
                        showSnackbar(msg)
                    }
                }
                is HealthSyncResult.PermissionRequired -> {
                    _hasHealthConnectPermission.value = false
                    val msg = "🔐 กรุณาอนุญาตสิทธิ์ Health Connect เพื่อซิงค์ข้อมูลย้อนหลังทั้งหมด"
                    _googleHealthSyncStatus.value = msg
                    if (!silent) {
                        requestHealthConnectPermissions(
                            onGranted = { syncAllHistoryToHealthConnect(replaceExisting = replaceExisting, silent = false) }
                        )
                        showSnackbar(msg)
                    }
                }
                is HealthSyncResult.Unavailable -> {
                    val msg = "⚠️ ไม่พบ Google Health Connect บนเครื่องนี้"
                    _googleHealthSyncStatus.value = msg
                    if (!silent) showSnackbar(msg)
                }
                is HealthSyncResult.Error -> {
                    val msg = "❌ ซิงค์ย้อนหลังไม่สำเร็จ: ${syncResult.message}"
                    _googleHealthSyncStatus.value = msg
                    if (!silent) showSnackbar(msg)
                }
            }
        } finally {
            _isGoogleHealthSyncing.value = false
        }
    }

    fun readDailyCaloricExpenditureFromHealthConnect(date: String? = null) {
        val targetDate = date ?: _selectedDate.value
        viewModelScope.launch {
            _isGoogleHealthSyncing.value = true
            val summaries = dailySummaries.value
            val summary = summaries.firstOrNull { it.date == targetDate } ?: summaries.firstOrNull()
            val fallbackActive = summary?.activeBurnKcal ?: 0
            val fallbackTotal = summary?.tdee ?: 2211

            val expenditure = googleHealthSyncManager.readDailyCaloricExpenditure(
                context = getApplication(),
                dateStr = targetDate,
                fallbackActiveKcal = fallbackActive,
                fallbackTotalKcal = fallbackTotal
            )
            _lastSyncedExpenditure.value = expenditure

            repository.syncDailyCaloricExpenditureFromHealthConnect(
                date = targetDate,
                activeBurnKcal = expenditure.activeCaloriesBurnedKcal,
                totalBurnKcal = expenditure.totalCaloriesBurnedKcal,
                isFromSystemHealthConnect = expenditure.isFromSystemHealthConnect
            )

            _googleHealthSyncStatus.value =
                "🔥 ดึงแคลอรี่เผาผลาญ ($targetDate): TDEE ${expenditure.totalCaloriesBurnedKcal} kcal (Active ${expenditure.activeCaloriesBurnedKcal} kcal) จาก ${expenditure.sourceLabel}"
            showSnackbar("🔥 ดึงแคลอรี่เผาผลาญจาก Health Connect: ${expenditure.totalCaloriesBurnedKcal} kcal (Active ${expenditure.activeCaloriesBurnedKcal} kcal)")
            _isGoogleHealthSyncing.value = false
        }
    }

    fun syncIntakeCaloriesToGoogleHealth(date: String? = null) {
        val targetDate = date ?: _selectedDate.value
        viewModelScope.launch {
            _isGoogleHealthSyncing.value = true
            _googleHealthSyncStatus.value = "กำลังซิงค์ข้อมูล 2 ทางกับ Health Connect (ดึงเผาผลาญ + ส่งสารอาหาร)..."

            val meals = repository.getMealsForDate(targetDate).first()
            val summaries = dailySummaries.value
            val summary = summaries.firstOrNull { it.date == targetDate } ?: summaries.firstOrNull()
            val totalKcal = if (meals.isNotEmpty()) meals.sumOf { it.calories } else (summary?.intakeKcal ?: 2030)
            val fallbackActiveBurn = summary?.activeBurnKcal ?: 0
            val fallbackTotalBurn = summary?.tdee ?: (2008 + fallbackActiveBurn + (totalKcal * 0.10).toInt())

            // 1. Bidirectional sync with on-device Google Health Connect:
            //    - Read daily caloric expenditure (ActiveCaloriesBurnedRecord & TotalCaloriesBurnedRecord)
            //    - Push nutrient logs (NutritionRecord: Energy, Protein, Carbs, Fat, Sodium)
            val bidirectionalResult: BidirectionalHealthSyncResult = googleHealthSyncManager.synchronizeDailyHealthData(
                context = getApplication(),
                dateStr = targetDate,
                meals = meals,
                fallbackActiveBurnKcal = fallbackActiveBurn,
                fallbackTotalBurnKcal = fallbackTotalBurn,
                fallbackIntakeKcal = totalKcal
            )

            _lastSyncedExpenditure.value = bidirectionalResult.expenditure
            _lastNutrientPushSummary.value = bidirectionalResult.nutrientPush

            repository.syncDailyCaloricExpenditureFromHealthConnect(
                date = targetDate,
                activeBurnKcal = bidirectionalResult.expenditure.activeCaloriesBurnedKcal,
                totalBurnKcal = bidirectionalResult.expenditure.totalCaloriesBurnedKcal,
                isFromSystemHealthConnect = bidirectionalResult.expenditure.isFromSystemHealthConnect
            )

            // Push Weight & Hydration to Health Connect for Samsung Health & MyFitnessPal
            if (summary != null && summary.weightKg > 0.0) {
                try { googleHealthSyncManager.syncWeight(getApplication(), summary.weightKg, targetDate) } catch (_: Exception) {}
            }
            if (_waterIntakeMl.value > 0) {
                try { googleHealthSyncManager.syncHydration(getApplication(), _waterIntakeMl.value, targetDate) } catch (_: Exception) {}
            }
            if (_huaweiHealthStatus.value.isAuthorized) {
                try {
                    val weightMap = if (summary != null && summary.weightKg > 0.0) mapOf(targetDate to summary.weightKg) else emptyMap()
                    val hRes = huaweiHealthSyncManager.syncHistory(getApplication(), meals, weightMap)
                    if (hRes is HuaweiSyncResult.Success) {
                        _huaweiHealthSyncMessage.value = hRes.message
                    }
                } catch (_: Exception) {}
            }

            // 2. Dual-sync to Google Cloud / GAS Webhook for persistent Google Workspace Health log
            val details = mapOf(
                "date" to targetDate,
                "intakeKcal" to totalKcal,
                "activeCaloriesBurnedKcal" to bidirectionalResult.expenditure.activeCaloriesBurnedKcal,
                "totalCaloriesBurnedKcal" to bidirectionalResult.expenditure.totalCaloriesBurnedKcal,
                "netEnergyBalanceKcal" to bidirectionalResult.netEnergyBalanceKcal,
                "mealsCount" to meals.size,
                "proteinG" to bidirectionalResult.nutrientPush.totalProteinG.toInt(),
                "carbsG" to bidirectionalResult.nutrientPush.totalCarbsG.toInt(),
                "fatG" to bidirectionalResult.nutrientPush.totalFatG.toInt(),
                "sodiumMg" to bidirectionalResult.nutrientPush.totalSodiumMg,
                "syncSource" to "Health Connect SDK Bidirectional Sync & Cloud"
            )
            repository.syncToGoogleSheets(
                webhookUrl = _gasWebhookUrl.value,
                category = "HEALTH_CONNECT_BIDIRECTIONAL_SYNC",
                title = "Health Connect Sync (Intake $totalKcal kcal / Burn ${bidirectionalResult.expenditure.totalCaloriesBurnedKcal} kcal)",
                details = details
            )

            val nowFormatted = java.text.SimpleDateFormat("hh:mm a", java.util.Locale.US).format(java.util.Date())
            _lastGoogleHealthSyncTime.value = "Today, $nowFormatted"
            repository.saveSetting("last_google_health_sync_time", "Today, $nowFormatted")

            _googleHealthSyncStatus.value = bidirectionalResult.statusMessage

            when (bidirectionalResult.syncResult) {
                is HealthSyncResult.Success -> {
                    _hasHealthConnectPermission.value = true
                    showSnackbar("✅ ซิงค์ Health Connect สำเร็จ: ดึงเผาผลาญ ${bidirectionalResult.expenditure.totalCaloriesBurnedKcal} kcal & ส่งอาหาร ${meals.size} มื้อ ($totalKcal kcal)!")
                }
                is HealthSyncResult.PermissionRequired -> {
                    _hasHealthConnectPermission.value = false
                    requestHealthConnectPermissions(onGranted = { syncIntakeCaloriesToGoogleHealth(targetDate) })
                    showSnackbar("🔐 กรุณาอนุญาตสิทธิ์ Health Connect เพื่อส่งรายการอาหาร $totalKcal kcal")
                }
                is HealthSyncResult.Unavailable -> {
                    showSnackbar("⚠️ ไม่พบ Google Health Connect บนเครื่องนี้ (บันทึกขึ้น Google Sheet แล้ว)")
                }
                is HealthSyncResult.Error -> {
                    showSnackbar("❌ ซิงค์ Health Connect ไม่สำเร็จ: ${bidirectionalResult.syncResult.message}")
                }
            }

            _isGoogleHealthSyncing.value = false
        }
    }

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

            if (_autoSyncGoogleHealth.value) {
                val syncResult = googleHealthSyncManager.syncMeal(getApplication(), savedMeal)
                handleSingleMealHealthSyncResult(savedMeal, syncResult)
                if (_huaweiHealthStatus.value.isAuthorized) {
                    try {
                        val hRes = huaweiHealthSyncManager.syncMeal(getApplication(), savedMeal)
                        if (hRes is HuaweiSyncResult.Success) _huaweiHealthSyncMessage.value = hRes.message
                    } catch (_: Exception) {}
                }
            }

            // Push new meal to Google Sheet via GAS Webhook in background
            repository.syncMealToGoogleSheet(_gasWebhookUrl.value, savedMeal)

            showSnackbar("🍽️ Logged $name ($calories kcal • ${protein.toInt()}g P)")
        }
    }

    fun deleteMeal(id: Long) {
        val targetDate = _selectedDate.value
        viewModelScope.launch {
            val dayMeals = repository.getMealsForDate(targetDate).first()
            val stableClientId = GoogleHealthSyncManager.assignStableMealClientRecordIds(dayMeals)
                .firstOrNull { it.first.id == id }
                ?.second
            repository.deleteMealAndRecalculate(id, targetDate)
            if (_autoSyncGoogleHealth.value) {
                if (stableClientId != null) {
                    googleHealthSyncManager.deleteMealRecordByClientId(getApplication(), stableClientId)
                }
                googleHealthSyncManager.deleteMealRecord(getApplication(), targetDate, id)
            }
            showSnackbar("🗑️ Meal entry removed")
        }
    }

    fun toggleGymExercise(exercise: GymExerciseEntity) {
        viewModelScope.launch {
            repository.toggleGymExercise(exercise)
        }
    }

    fun updateGymSetCount(exercise: GymExerciseEntity, count: Int) {
        viewModelScope.launch {
            repository.updateGymSetCount(exercise, count)
        }
    }

    fun onImageSelected(bitmap: Bitmap) {
        _aiSnapForm.value = _aiSnapForm.value.copy(
            imageBitmap = bitmap,
            statusMessage = "📸 โหลดรูปภาพแล้ว! กดปุ่มวิเคราะห์ด้วย Gemini 3.5 Flash เพื่อประเมินแคลอรี่และสารอาหาร"
        )
        if (_aiSnapForm.value.category == CategoryType.NUTRITION) {
            captureMealPhotoAndEstimateWithGemini(bitmap)
        }
    }

    /**
     * Captures a meal photo from the camera (or meal preset) and immediately sends it to the
     * Gemini API (`gemini-3.8-flash`) to estimate calories, protein, carbs, fat, sodium, sugar,
     * fiber, itemized food component macros, and nutrition coaching feedback.
     */
    fun captureMealPhotoAndEstimateWithGemini(bitmap: Bitmap, mealHint: String = "") {
        viewModelScope.launch {
            _aiSnapForm.value = _aiSnapForm.value.copy(
                imageBitmap = bitmap,
                category = CategoryType.NUTRITION,
                isAnalyzing = true,
                statusMessage = "📸 กำลังส่งรูปอาหารไปยัง Gemini API เพื่อคำนวณแคลอรี่และสารอาหารหลักอัตโนมัติ..."
            )
            val result = geminiService.estimateMealFromCameraPhoto(bitmap, mealHint)
            result.onSuccess { est ->
                val calc = est.calculatedMacros
                _aiSnapForm.value = _aiSnapForm.value.copy(
                    isAnalyzing = false,
                    category = CategoryType.NUTRITION,
                    title = est.mealName,
                    calories = est.calories.toString(),
                    protein = est.proteinG.toString(),
                    carbs = est.carbsG.toString(),
                    fat = est.fatG.toString(),
                    sodium = est.sodiumMg.toString(),
                    sugar = est.sugarG.toString(),
                    fiber = est.fiberG.toString(),
                    mealType = est.mealType,
                    portionGrams = est.portionSizeGrams.toString(),
                    confidencePct = est.confidenceScorePct,
                    macroQualityGrade = calc.macroQualityGrade,
                    detectedIngredients = est.detectedIngredients,
                    itemizedMacros = est.itemizedMacros,
                    coachRecommendation = est.coachRecommendation,
                    notes = est.coachRecommendation,
                    statusMessage = "✅ Gemini คำนวณแมโครสำเร็จ: ${est.mealName} (${est.calories} kcal • P:${est.proteinG.toInt()}g C:${est.carbsG.toInt()}g F:${est.fatG.toInt()}g)"
                )
            }.onFailure { err ->
                _aiSnapForm.value = _aiSnapForm.value.copy(
                    isAnalyzing = false,
                    statusMessage = "⚠️ ไม่สามารถประเมินรูปอาหารได้: ${err.message}"
                )
            }
        }
    }

    /**
     * Analyzes a camera-captured food photo with Gemini API, automatically calculates macronutrient
     * content, and immediately logs the meal into Room DB and Health Connect.
     */
    fun analyzeAndAutoLogMealFromCamera(bitmap: Bitmap, mealHint: String = "") {
        val date = _selectedDate.value
        viewModelScope.launch {
            _aiSnapForm.value = _aiSnapForm.value.copy(
                imageBitmap = bitmap,
                category = CategoryType.NUTRITION,
                isAnalyzing = true,
                statusMessage = "📸 กำลังวิเคราะห์รูปอาหารด้วย Gemini API และบันทึกสารอาหารอัตโนมัติ..."
            )
            val result = geminiService.estimateMealFromCameraPhoto(bitmap, mealHint)
            result.onSuccess { est ->
                val calc = est.calculatedMacros
                _aiSnapForm.value = _aiSnapForm.value.copy(
                    isAnalyzing = false,
                    category = CategoryType.NUTRITION,
                    title = est.mealName,
                    calories = est.calories.toString(),
                    protein = est.proteinG.toString(),
                    carbs = est.carbsG.toString(),
                    fat = est.fatG.toString(),
                    sodium = est.sodiumMg.toString(),
                    sugar = est.sugarG.toString(),
                    fiber = est.fiberG.toString(),
                    mealType = est.mealType,
                    portionGrams = est.portionSizeGrams.toString(),
                    confidencePct = est.confidenceScorePct,
                    macroQualityGrade = calc.macroQualityGrade,
                    detectedIngredients = est.detectedIngredients,
                    itemizedMacros = est.itemizedMacros,
                    coachRecommendation = est.coachRecommendation,
                    notes = est.coachRecommendation,
                    statusMessage = "✅ Gemini คำนวณและบันทึกมื้ออาหารแล้ว: ${est.mealName} (${est.calories} kcal)"
                )
                val meal = MealEntity(
                    date = date,
                    mealType = est.mealType.ifBlank { "AI Camera" },
                    name = est.mealName,
                    calories = est.calories,
                    proteinG = est.proteinG,
                    carbsG = est.carbsG,
                    fatG = est.fatG,
                    sugarG = est.sugarG,
                    fiberG = est.fiberG,
                    sodiumMg = est.sodiumMg,
                    note = "${est.coachRecommendation} [Grade: ${calc.macroQualityGrade}]"
                )
                val insertedId = repository.addMealAndRecalculate(meal)
                val savedMeal = meal.copy(id = insertedId)
                if (_autoSyncGoogleHealth.value) {
                    val syncResult = googleHealthSyncManager.syncMeal(getApplication(), savedMeal)
                    handleSingleMealHealthSyncResult(savedMeal, syncResult)
                    if (_huaweiHealthStatus.value.isAuthorized) {
                        try {
                            val hRes = huaweiHealthSyncManager.syncMeal(getApplication(), savedMeal)
                            if (hRes is HuaweiSyncResult.Success) _huaweiHealthSyncMessage.value = hRes.message
                        } catch (_: Exception) {}
                    }
                }
                showSnackbar("📸 Gemini บันทึก '${est.mealName}' (${est.calories} kcal • P:${est.proteinG.toInt()}g C:${est.carbsG.toInt()}g F:${est.fatG.toInt()}g) เรียบร้อย!")
            }.onFailure { err ->
                _aiSnapForm.value = _aiSnapForm.value.copy(
                    isAnalyzing = false,
                    statusMessage = "⚠️ ไม่สามารถวิเคราะห์รูปอาหารได้: ${err.message}"
                )
            }
        }
    }

    /**
     * Automatically recalculates total calories and macro grade from the current Protein, Carbs, and Fat fields
     * using the Atwater 4-4-9 formula (4 kcal/g Protein, 4 kcal/g Carbs, 9 kcal/g Fat).
     */
    fun recalculateCaloriesFromMacros() {
        val current = _aiSnapForm.value
        val p = current.protein.toDoubleOrNull() ?: 0.0
        val c = current.carbs.toDoubleOrNull() ?: 0.0
        val f = current.fat.toDoubleOrNull() ?: 0.0
        val fib = current.fiber.toDoubleOrNull() ?: 0.0
        val na = current.sodium.toIntOrNull() ?: 0
        val calc = GeminiService.calculateMacronutrientMetrics(
            proteinG = p,
            carbsG = c,
            fatG = f,
            fiberG = fib,
            sodiumMg = na
        )
        _aiSnapForm.value = current.copy(
            calories = calc.totalKcalFromMacros.toString(),
            macroQualityGrade = calc.macroQualityGrade,
            statusMessage = "🔄 คำนวณพลังงานจากแมโครอัตโนมัติ (4P + 4C + 9F) = ${calc.totalKcalFromMacros} kcal"
        )
    }

    fun loadPresetSample(category: CategoryType, bitmap: Bitmap) {
        _aiSnapForm.value = _aiSnapForm.value.copy(
            imageBitmap = bitmap,
            category = category,
            statusMessage = "🎯 โหลดภาพตัวอย่าง ${category.displayName} แล้ว! กำลังวิเคราะห์ด้วย Gemini API..."
        )
        if (category == CategoryType.NUTRITION) {
            captureMealPhotoAndEstimateWithGemini(bitmap)
        }
    }

    fun clearAiImage() {
        _aiSnapForm.value = _aiSnapForm.value.copy(
            imageBitmap = null,
            detectedIngredients = emptyList(),
            itemizedMacros = emptyList(),
            coachRecommendation = "",
            statusMessage = null
        )
    }

    fun setAiCategory(category: CategoryType) {
        _aiSnapForm.value = _aiSnapForm.value.copy(category = category)
    }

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
        sleepHrvMs: String? = null
    ) {
        val current = _aiSnapForm.value
        _aiSnapForm.value = current.copy(
            title = title ?: current.title,
            calories = calories ?: current.calories,
            protein = protein ?: current.protein,
            carbs = carbs ?: current.carbs,
            fat = fat ?: current.fat,
            sodium = sodium ?: current.sodium,
            workoutType = workoutType ?: current.workoutType,
            distanceKm = distanceKm ?: current.distanceKm,
            durationMin = durationMin ?: current.durationMin,
            activeBurnKcal = activeBurnKcal ?: current.activeBurnKcal,
            avgHr = avgHr ?: current.avgHr,
            elevationDPlus = elevationDPlus ?: current.elevationDPlus,
            sourceDevice = sourceDevice ?: current.sourceDevice,
            weightKg = weightKg ?: current.weightKg,
            bodyFatPct = bodyFatPct ?: current.bodyFatPct,
            smmKg = smmKg ?: current.smmKg,
            aptCm = aptCm ?: current.aptCm,
            sleepDurationHours = sleepDurationHours ?: current.sleepDurationHours,
            sleepScore = sleepScore ?: current.sleepScore,
            sleepHrvMs = sleepHrvMs ?: current.sleepHrvMs
        )
    }

    fun analyzeImage() {
        val bmp = _aiSnapForm.value.imageBitmap ?: run {
            showSnackbar("📸 กรุณาถ่ายรูปหรือเลือกรูปภาพก่อนวิเคราะห์")
            return
        }
        val targetCat = _aiSnapForm.value.category
        if (targetCat == CategoryType.NUTRITION) {
            captureMealPhotoAndEstimateWithGemini(bmp)
            return
        }
        viewModelScope.launch {
            _aiSnapForm.value = _aiSnapForm.value.copy(
                isAnalyzing = true,
                statusMessage = "✨ Gemini 3.5 Flash analyzing visual telemetry..."
            )
            val result = geminiService.analyzeHealthImage(bmp, targetCat)
            result.onSuccess { data ->
                _aiSnapForm.value = _aiSnapForm.value.copy(
                    isAnalyzing = false,
                    category = data.category,
                    title = data.title,
                    calories = data.calories.toString(),
                    protein = data.proteinG.toString(),
                    carbs = data.carbsG.toString(),
                    fat = data.fatG.toString(),
                    sodium = data.sodiumMg.toString(),
                    sugar = data.sugarG.toString(),
                    mealType = data.mealType,
                    portionGrams = data.portionSizeGrams.toString(),
                    confidencePct = data.confidenceScorePct,
                    detectedIngredients = data.detectedIngredients,
                    coachRecommendation = data.coachRecommendation,
                    workoutType = data.workoutType,
                    distanceKm = data.distanceKm.toString(),
                    durationMin = data.durationMin.toString(),
                    activeBurnKcal = data.activeBurnKcal.toString(),
                    avgHr = data.avgHr.toString(),
                    elevationDPlus = data.elevationDPlus.toString(),
                    sourceDevice = data.sourceDevice,
                    weightKg = data.weightKg.toString(),
                    bodyFatPct = data.bodyFatPct.toString(),
                    smmKg = data.smmKg.toString(),
                    waterPct = data.waterPct.toString(),
                    aptCm = data.aptCm.toString(),
                    sleepDurationHours = data.sleepDurationHours.toString(),
                    sleepScore = data.sleepScore.toString(),
                    sleepHrvMs = data.avgSleepHrvMs.toString(),
                    notes = data.notes,
                    statusMessage = "✅ Extracted via Gemini 3.5 Flash (${data.category.displayName})"
                )
            }.onFailure { err ->
                _aiSnapForm.value = _aiSnapForm.value.copy(
                    isAnalyzing = false,
                    statusMessage = "⚠️ Analysis error: ${err.message}"
                )
            }
        }
    }

    fun saveAiSnapToDatabaseAndSync() {
        val state = _aiSnapForm.value
        val date = _selectedDate.value
        viewModelScope.launch {
            when (state.category) {
                CategoryType.NUTRITION -> {
                    val meal = MealEntity(
                        date = date,
                        mealType = state.mealType.ifBlank { "AI Snap" },
                        name = state.title.ifBlank { "AI Logged Meal" },
                        calories = state.calories.toIntOrNull() ?: 450,
                        proteinG = state.protein.toDoubleOrNull() ?: 35.0,
                        carbsG = state.carbs.toDoubleOrNull() ?: 45.0,
                        fatG = state.fat.toDoubleOrNull() ?: 14.0,
                        sugarG = state.sugar.toDoubleOrNull() ?: 0.0,
                        fiberG = state.fiber.toDoubleOrNull() ?: 0.0,
                        sodiumMg = state.sodium.toIntOrNull() ?: 480,
                        note = state.coachRecommendation.ifBlank { state.notes },
                        isSynced = false
                    )
                    val insertedId = repository.addMealAndRecalculate(meal)
                    val savedMeal = meal.copy(id = insertedId)
                    if (_autoSyncGoogleHealth.value) {
                        val syncResult = googleHealthSyncManager.syncMeal(getApplication(), savedMeal)
                        handleSingleMealHealthSyncResult(savedMeal, syncResult)
                        if (_huaweiHealthStatus.value.isAuthorized) {
                            try {
                                val hRes = huaweiHealthSyncManager.syncMeal(getApplication(), savedMeal)
                                if (hRes is HuaweiSyncResult.Success) _huaweiHealthSyncMessage.value = hRes.message
                            } catch (_: Exception) {}
                        }
                    }
                    repository.syncMealToGoogleSheet(_gasWebhookUrl.value, savedMeal)
                }
                CategoryType.WORKOUT -> {
                    repository.addWorkoutAndRecalculate(
                        WorkoutEntity(
                            date = date,
                            type = state.workoutType.ifBlank { "Trail Run" },
                            title = state.title.ifBlank { "AI Logged Workout" },
                            distanceKm = state.distanceKm.toDoubleOrNull() ?: 5.0,
                            durationMin = state.durationMin.toIntOrNull() ?: 35,
                            activeBurnKcal = state.activeBurnKcal.toIntOrNull() ?: 420,
                            avgHr = state.avgHr.toIntOrNull() ?: 148,
                            elevationDPlus = state.elevationDPlus.toIntOrNull() ?: 80
                        )
                    )
                }
                CategoryType.BODYCOMP -> {
                    val weightKg = state.weightKg.toDoubleOrNull() ?: 68.4
                    repository.addBodyCompAndRecalculate(
                        BodyCompEntity(
                            date = date,
                            sourceDevice = state.sourceDevice,
                            weightKg = weightKg,
                            bodyFatPct = state.bodyFatPct.toDoubleOrNull() ?: 13.8,
                            smmKg = state.smmKg.toDoubleOrNull() ?: 32.8,
                            aptCm = state.aptCm.toDoubleOrNull() ?: 11.7
                        )
                    )
                    if (_autoSyncGoogleHealth.value && weightKg > 0.0) {
                        try {
                            googleHealthSyncManager.syncWeight(getApplication(), weightKg, date)
                        } catch (_: Exception) {}
                        if (_huaweiHealthStatus.value.isAuthorized) {
                            try {
                                huaweiHealthSyncManager.syncWeight(getApplication(), weightKg, date)
                            } catch (_: Exception) {}
                        }
                    }
                }
                CategoryType.SLEEP -> {
                    repository.addSleepAndRecalculate(
                        SleepEntity(
                            date = date,
                            durationHours = state.sleepDurationHours.toDoubleOrNull() ?: 7.8,
                            sleepScore = state.sleepScore.toIntOrNull() ?: 88,
                            deepSleepPct = 24,
                            avgHr = 48,
                            avgHrvMs = state.sleepHrvMs.toIntOrNull() ?: 84
                        )
                    )
                }
            }

            val synced = repository.syncToGoogleSheets(
                webhookUrl = _gasWebhookUrl.value,
                category = state.category.name,
                title = state.title.ifBlank { "AI Telemetry Entry" },
                details = mapOf("date" to date)
            )
            showSnackbar(
                if (synced) "✅ Saved to Room DB & Synced to GAS v4.0!"
                else "💾 Saved to offline-first Room DB (queued for GAS sync)"
            )
        }
    }

    fun generate14DayContextMarkdown(): String {
        val summaries = dailySummaries.value
        val sb = StringBuilder()
        sb.appendLine("# 2026_HealthHub 14-Day Telemetry Context")
        summaries.forEach { s ->
            sb.appendLine("- **${s.date}**: Intake ${s.intakeKcal} kcal | TDEE ${s.tdee} kcal | Net ${s.netBalance} kcal (${s.status.labelEn}) | P:${s.proteinG}g C:${s.carbsG}g F:${s.fatG}g Na:${s.sodiumMg}mg | Weight:${s.weightKg}kg (${s.weightSource.title}) | BF:${s.bodyFatPct}% | APT:${s.aptCm}cm | HRV:${s.sleepHrvMs}ms")
        }
        return sb.toString()
    }
}
