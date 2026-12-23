package com.example.ui.viewmodel

import android.app.Application
import android.content.Intent
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.NutritionRecord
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
import com.example.data.health.NutritionSyncDestination
import com.example.data.local.MealEntity
import com.example.data.model.DailySummary
import com.example.data.repository.HealthHubRepository
import com.example.domain.HealthTelemetryFormatter
import com.example.domain.WatchTelemetryReconciler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale

/**
 * Encapsulates Google Health Connect and Huawei Health Kit permissions,
 * bidirectional expenditure/nutrient sync, and history backfill.
 */
class HealthConnectSyncDelegate(
    private val application: Application,
    private val scope: CoroutineScope,
    private val repository: HealthHubRepository,
    val googleHealthSyncManager: GoogleHealthSyncManager = GoogleHealthSyncManager(),
    val huaweiHealthSyncManager: HuaweiHealthSyncManager = HuaweiHealthSyncManager(),
    private val selectedDateProvider: () -> String,
    private val waterIntakeProvider: () -> Int,
    private val dailySummariesProvider: () -> List<DailySummary>,
    private val gasWebhookUrlProvider: () -> String,
    private val showSnackbar: (String) -> Unit
) {
    private val _huaweiHealthStatus = MutableStateFlow(HuaweiHealthStatus())
    val huaweiHealthStatus: StateFlow<HuaweiHealthStatus> = _huaweiHealthStatus.asStateFlow()

    private val _isHuaweiHealthSyncing = MutableStateFlow(false)
    val isHuaweiHealthSyncing: StateFlow<Boolean> = _isHuaweiHealthSyncing.asStateFlow()

    private val _huaweiHealthSyncMessage = MutableStateFlow("ยังไม่ได้ตรวจสอบ Huawei Health Kit")
    val huaweiHealthSyncMessage: StateFlow<String> = _huaweiHealthSyncMessage.asStateFlow()

    private val _pendingHuaweiAuthIntent = MutableStateFlow<Intent?>(null)
    val pendingHuaweiAuthIntent: StateFlow<Intent?> = _pendingHuaweiAuthIntent.asStateFlow()

    private val _googleHealthSyncStatus = MutableStateFlow("พร้อมซิงค์รายการอาหารเข้า Google Health Connect")
    val googleHealthSyncStatus: StateFlow<String> = _googleHealthSyncStatus.asStateFlow()

    private val _isGoogleHealthSyncing = MutableStateFlow(false)
    val isGoogleHealthSyncing: StateFlow<Boolean> = _isGoogleHealthSyncing.asStateFlow()

    private val _isPullingWatchTelemetry = MutableStateFlow(false)
    val isPullingWatchTelemetry: StateFlow<Boolean> = _isPullingWatchTelemetry.asStateFlow()

    private val _lastGoogleHealthSyncTime = MutableStateFlow<String?>("23/10/2026, 20:15")
    val lastGoogleHealthSyncTime: StateFlow<String?> = _lastGoogleHealthSyncTime.asStateFlow()

    private val _autoSyncGoogleHealth = MutableStateFlow(true)
    val autoSyncGoogleHealth: StateFlow<Boolean> = _autoSyncGoogleHealth.asStateFlow()

    private val _nutritionSyncDestination = MutableStateFlow(NutritionSyncDestination.HEALTH_CONNECT_ONLY)
    val nutritionSyncDestination: StateFlow<NutritionSyncDestination> = _nutritionSyncDestination.asStateFlow()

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
            totalProteinG = 135.0,
            totalCarbsG = 210.0,
            totalFatG = 65.0,
            totalSodiumMg = 1950,
            recordIds = emptyList(),
            isPushedToSystemHealthConnect = false
        )
    )
    val lastNutrientPushSummary: StateFlow<NutrientPushSummary?> = _lastNutrientPushSummary.asStateFlow()

    suspend fun initializeState(isRobolectric: Boolean) {
        _isHealthConnectAvailable.value = googleHealthSyncManager.isHealthConnectAvailable(application)
        refreshHealthConnectStatus()
        refreshHuaweiHealthStatus()
        repository.getSetting("google_health_auto_sync")?.let { _autoSyncGoogleHealth.value = it.toBoolean() }
        repository.getSetting("nutrition_sync_destination")?.let {
            _nutritionSyncDestination.value = NutritionSyncDestination.fromWire(it)
        }
        repository.getSetting("last_google_health_sync_time")?.let { _lastGoogleHealthSyncTime.value = it }
        if (!isRobolectric && _autoSyncGoogleHealth.value) {
            HealthConnectSyncScheduler.ensurePeriodicSyncScheduled(application)
        }
    }

    fun refreshHealthConnectStatus() {
        scope.launch {
            val sdkStatus = googleHealthSyncManager.getSdkStatus(application)
            val available = sdkStatus == HealthConnectClient.SDK_AVAILABLE
            _healthConnectSdkStatus.value = sdkStatus
            _isHealthConnectAvailable.value = available

            val hasPerm = if (available) googleHealthSyncManager.hasNutritionWritePermission(application) else false
            _hasHealthConnectPermission.value = hasPerm

            if (!_isGoogleHealthSyncing.value) {
                _googleHealthSyncStatus.value = when {
                    sdkStatus == HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED ->
                        "⚠️ กรุณาติดตั้ง/อัปเดต Google Health Connect จาก Play Store"
                    !available -> "⚠️ อุปกรณ์นี้ยังไม่รองรับ Google Health Connect"
                    !hasPerm -> "🔐 ยังไม่ได้อนุญาตสิทธิ์ส่งอาหารเข้า Google Health Connect (แตะเพื่อเชื่อมต่อ)"
                    else -> {
                        val current = _googleHealthSyncStatus.value
                        if (current.startsWith("⚠️") || current.startsWith("🔐")) {
                            "✅ เชื่อมต่อ Google Health Connect แล้ว • พร้อมส่งรายการอาหาร"
                        } else current
                    }
                }
            }
        }
    }

    fun requestHealthConnectPermissions(onGranted: (() -> Unit)? = null) {
        val sdkStatus = googleHealthSyncManager.getSdkStatus(application)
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

    fun onHealthConnectPermissionsResult(granted: Set<String>) {
        scope.launch {
            val nutritionWritePerm = HealthPermission.getWritePermission(NutritionRecord::class)
            val hasPerm = granted.contains(nutritionWritePerm) ||
                (granted.isEmpty() && googleHealthSyncManager.hasNutritionWritePermission(application))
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

    fun refreshHuaweiHealthStatus() {
        scope.launch {
            val status = huaweiHealthSyncManager.checkStatus(application)
            _huaweiHealthStatus.value = status
            if (!_isHuaweiHealthSyncing.value) {
                _huaweiHealthSyncMessage.value = status.summaryMessage
            }
        }
    }

    fun connectHuaweiHealth() {
        scope.launch {
            val status = huaweiHealthSyncManager.checkStatus(application)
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
            val authIntent = huaweiHealthSyncManager.createAuthorizationIntent(application)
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
        scope.launch {
            val parsed = huaweiHealthSyncManager.parseAuthorizationResult(application, data)
            val status = huaweiHealthSyncManager.checkStatus(application)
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
        scope.launch {
            _isHuaweiHealthSyncing.value = true
            _huaweiHealthSyncMessage.value = "กำลังซิงค์ข้อมูลอาหารและน้ำหนักเข้า Huawei Health..."
            try {
                val allMeals = repository.getAllMeals().first()
                val bodyComps = repository.getAllBodyComp().first()
                val summaries = repository.getRecentSummaries().first()
                val weightsByDate = HealthTelemetryFormatter.buildWeightsByDateMap(summaries, bodyComps)

                when (val res = huaweiHealthSyncManager.syncHistory(application, allMeals, weightsByDate)) {
                    is HuaweiSyncResult.Success -> {
                        _huaweiHealthStatus.value = huaweiHealthSyncManager.checkStatus(application)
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

    fun setNutritionSyncDestination(destination: NutritionSyncDestination) {
        _nutritionSyncDestination.value = destination
        scope.launch { repository.saveSetting("nutrition_sync_destination", destination.wire) }
        val msg = when (destination) {
            NutritionSyncDestination.HEALTH_CONNECT_ONLY -> "ส่งอาหารเข้า Health Connect ทางเดียว (แนะนำสำหรับใช้คู่ Health Sync)"
            NutritionSyncDestination.HUAWEI_ONLY -> "ส่งอาหารเข้า Huawei Health ทางเดียว"
            NutritionSyncDestination.BOTH -> "ส่งอาหารทั้ง Health Connect และ Huawei (ระวังข้อมูลซ้อนหากเปิด Health Sync)"
            NutritionSyncDestination.OFF -> "ปิดการส่งอาหารออกจาก HealthHub แล้ว"
        }
        _googleHealthSyncStatus.value = msg
        showSnackbar(msg)
    }

    fun cleanupDuplicateHealthConnectMeals(daysBack: Long = 30L) {
        if (_isGoogleHealthSyncing.value) return
        scope.launch {
            _isGoogleHealthSyncing.value = true
            _googleHealthSyncStatus.value = "กำลังตรวจสอบและล้างรายการอาหารซ้ำใน Health Connect..."
            try {
                when (val res = googleHealthSyncManager.cleanupDuplicateOwnNutritionRecords(application, daysBack)) {
                    is HealthSyncResult.Success -> {
                        _googleHealthSyncStatus.value = res.message
                        showSnackbar(res.message)
                    }
                    is HealthSyncResult.PermissionRequired -> {
                        _googleHealthSyncStatus.value = "🔐 กรุณาอนุญาตสิทธิ์อ่าน/เขียนอาหารใน Health Connect เพื่อล้างรายการซ้ำ"
                        requestHealthConnectPermissions(onGranted = { cleanupDuplicateHealthConnectMeals(daysBack) })
                    }
                    is HealthSyncResult.Unavailable -> {
                        _googleHealthSyncStatus.value = "⚠️ ไม่พบ Google Health Connect บนเครื่องนี้"
                        showSnackbar(_googleHealthSyncStatus.value)
                    }
                    is HealthSyncResult.Error -> {
                        val msg = "❌ ล้างรายการซ้ำไม่สำเร็จ: ${res.message}"
                        _googleHealthSyncStatus.value = msg
                        showSnackbar(msg)
                    }
                }
            } finally {
                _isGoogleHealthSyncing.value = false
            }
        }
    }

    suspend fun syncSingleMealIfEnabled(savedMeal: MealEntity) {
        if (!_autoSyncGoogleHealth.value) return
        val dest = _nutritionSyncDestination.value
        if (dest == NutritionSyncDestination.OFF) return
        if (dest.pushesToHealthConnect) {
            val dayMeals = runCatching { repository.getMealsForDate(savedMeal.date).first() }.getOrDefault(listOf(savedMeal))
            val syncResult = googleHealthSyncManager.syncMeal(application, savedMeal, dayMeals)
            handleSingleMealHealthSyncResult(savedMeal, syncResult)
        }
        if (dest.pushesToHuawei && _huaweiHealthStatus.value.isAuthorized) {
            try {
                val hRes = huaweiHealthSyncManager.syncMeal(application, savedMeal)
                if (hRes is HuaweiSyncResult.Success) _huaweiHealthSyncMessage.value = hRes.message
            } catch (_: Exception) {}
        }
    }

    private fun handleSingleMealHealthSyncResult(meal: MealEntity, result: HealthSyncResult) {
        when (result) {
            is HealthSyncResult.Success -> {
                _hasHealthConnectPermission.value = true
                val nowFormatted = SimpleDateFormat("hh:mm a", Locale.US).format(Date())
                _lastGoogleHealthSyncTime.value = "Today, $nowFormatted"
                _googleHealthSyncStatus.value = "✅ ส่ง '${meal.name}' (${meal.calories} kcal) เข้า Health Connect แล้ว"
                scope.launch { repository.saveSetting("last_google_health_sync_time", "Today, $nowFormatted") }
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
        scope.launch { repository.saveSetting("google_health_auto_sync", next.toString()) }
        if (!isRobolectric) {
            if (next) HealthConnectSyncScheduler.ensurePeriodicSyncScheduled(application)
            else HealthConnectSyncScheduler.cancelPeriodicSync(application)
        }
        if (next && _isHealthConnectAvailable.value && !_hasHealthConnectPermission.value) {
            requestHealthConnectPermissions()
        }
        showSnackbar(if (next) "⚡ Google Health Auto-Sync enabled" else "⏸️ Google Health Auto-Sync paused")
    }

    fun syncAllHistoryToHealthConnect(replaceExisting: Boolean = true, silent: Boolean = false) {
        scope.launch {
            syncHistoryInternal(
                daysLimit = null,
                replaceExisting = replaceExisting,
                silent = silent,
                oneTimeBackfillFlagKey = GoogleHealthSyncManager.FULL_BACKFILL_FLAG_V3
            )
        }
    }

    suspend fun syncHistoryInternal(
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
            val weightsByDate = HealthTelemetryFormatter.buildWeightsByDateMap(summaries, bodyComps)

            val (targetMeals, targetWeights) = if (daysLimit != null) {
                val cutoff = LocalDate.now().minusDays(daysLimit).toString()
                allMeals.filter { it.date >= cutoff } to weightsByDate.filterKeys { it >= cutoff }
            } else {
                allMeals to weightsByDate
            }

            val dest = _nutritionSyncDestination.value
            if (dest == NutritionSyncDestination.OFF) {
                val msg = "⏸️ ปิดการส่งอาหารอยู่ (เปลี่ยนปลายทางได้ด้านล่าง)"
                _googleHealthSyncStatus.value = msg
                if (!silent) showSnackbar(msg)
                return
            }

            if (dest.pushesToHuawei && _huaweiHealthStatus.value.isAuthorized) {
                try {
                    when (val hRes = huaweiHealthSyncManager.syncHistory(application, targetMeals, targetWeights)) {
                        is HuaweiSyncResult.Success -> _huaweiHealthSyncMessage.value = hRes.message
                        is HuaweiSyncResult.Error -> _huaweiHealthSyncMessage.value = "❌ ซิงค์เข้า Huawei Health ไม่สำเร็จ: ${hRes.message}"
                        else -> {}
                    }
                } catch (_: Exception) {}
            }

            if (!dest.pushesToHealthConnect) {
                val nowFormatted = SimpleDateFormat("hh:mm a", Locale.US).format(Date())
                _lastGoogleHealthSyncTime.value = "Today, $nowFormatted"
                repository.saveSetting("last_google_health_sync_time", "Today, $nowFormatted")
                _googleHealthSyncStatus.value = _huaweiHealthSyncMessage.value
                if (!silent) showSnackbar(_huaweiHealthSyncMessage.value)
                return
            }

            val res: HistoryBackfillResult = googleHealthSyncManager.syncHistoryToHealthConnect(
                context = application,
                meals = allMeals,
                weightsByDate = weightsByDate,
                replaceExistingNutrition = replaceExisting,
                oneTimeBackfillFlagKey = oneTimeBackfillFlagKey,
                incrementalDaysLimit = daysLimit
            )

            when (val syncResult = res.syncResult) {
                is HealthSyncResult.Success -> {
                    _hasHealthConnectPermission.value = true
                    val nowFormatted = SimpleDateFormat("hh:mm a", Locale.US).format(Date())
                    _lastGoogleHealthSyncTime.value = "Today, $nowFormatted"
                    repository.saveSetting("last_google_health_sync_time", "Today, $nowFormatted")
                    val msg = "✅ ซิงค์ย้อนหลังครบ ${res.mealsSynced} มื้อ (${res.mealDaysCount} วัน) + น้ำหนัก ${res.weightsSynced} วัน เข้า Health Connect แล้ว!"
                    _googleHealthSyncStatus.value = msg
                    if (!silent) showSnackbar(msg)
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

    fun pullWatchTelemetryFromHealthConnect(daysBack: Long = 7L) {
        if (_isPullingWatchTelemetry.value) return
        scope.launch {
            if (!googleHealthSyncManager.isHealthConnectAvailable(application)) {
                val msg = "⚠️ อุปกรณ์นี้ยังไม่รองรับ Google Health Connect"
                _googleHealthSyncStatus.value = msg
                showSnackbar(msg)
                return@launch
            }
            if (!googleHealthSyncManager.hasAnyWatchReadPermission(application)) {
                requestHealthConnectPermissions(onGranted = { pullWatchTelemetryFromHealthConnect(daysBack) })
                showSnackbar("🔐 กรุณาอนุญาตสิทธิ์อ่านข้อมูลการนอน / ร่างกาย / ออกกำลังกาย จาก Health Connect")
                return@launch
            }
            _isPullingWatchTelemetry.value = true
            _googleHealthSyncStatus.value = "กำลังดึงข้อมูลนาฬิกา (นอน / ร่างกาย / ออกกำลังกาย) จาก Health Connect..."
            try {
                val pulled = googleHealthSyncManager.pullWatchTelemetryFromHealthConnect(application, daysBack)
                val counts = repository.reconcileAndPersistHealthConnectWatchPull(pulled, gasWebhookUrlProvider())
                val summary = if (counts.totalUpdated > 0) {
                    "✅ ดึงและอัปเดตข้อมูลนาฬิกาแล้ว: นอน ${counts.sleepUpdated} • ร่างกาย ${counts.bodyUpdated} • ออกกำลังกาย ${counts.workoutUpdated} รายการ"
                } else {
                    pulled.summaryMessage.ifBlank { "ข้อมูลนาฬิกาเป็นปัจจุบันแล้ว (ไม่มีรายการใหม่ในช่วง $daysBack วัน)" }
                }
                _googleHealthSyncStatus.value = summary
                showSnackbar(summary)
            } catch (e: Exception) {
                val msg = "❌ ดึงข้อมูลนาฬิกาไม่สำเร็จ: ${e.message ?: e::class.java.simpleName}"
                _googleHealthSyncStatus.value = msg
                showSnackbar(msg)
            } finally {
                _isPullingWatchTelemetry.value = false
            }
        }
    }

    fun readDailyCaloricExpenditureFromHealthConnect(date: String? = null) {
        val targetDate = date ?: selectedDateProvider()
        scope.launch {
            _isGoogleHealthSyncing.value = true
            val summaries = dailySummariesProvider()
            val summary = summaries.firstOrNull { it.date == targetDate } ?: summaries.firstOrNull()
            val fallbackActive = summary?.activeBurnKcal ?: 0
            val fallbackTotal = summary?.tdee ?: 2211

            val expenditure = googleHealthSyncManager.readDailyCaloricExpenditure(
                context = application,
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
        val targetDate = date ?: selectedDateProvider()
        scope.launch {
            _isGoogleHealthSyncing.value = true
            _googleHealthSyncStatus.value = "กำลังซิงค์ข้อมูล 2 ทางกับ Health Connect (ดึงเผาผลาญ + ส่งสารอาหาร)..."

            val meals = repository.getMealsForDate(targetDate).first()
            val summaries = dailySummariesProvider()
            val summary = summaries.firstOrNull { it.date == targetDate } ?: summaries.firstOrNull()
            val totalKcal = if (meals.isNotEmpty()) meals.sumOf { it.calories } else (summary?.intakeKcal ?: 2030)
            val fallbackActiveBurn = summary?.activeBurnKcal ?: 0
            val fallbackTotalBurn = summary?.tdee ?: HealthTelemetryFormatter.estimateFallbackTdee(totalKcal, fallbackActiveBurn)

            val dest = _nutritionSyncDestination.value
            val mealsForPush = if (dest.pushesToHealthConnect) meals else emptyList()
            val bidirectionalResult: BidirectionalHealthSyncResult = googleHealthSyncManager.synchronizeDailyHealthData(
                context = application,
                dateStr = targetDate,
                meals = mealsForPush,
                fallbackActiveBurnKcal = fallbackActiveBurn,
                fallbackTotalBurnKcal = fallbackTotalBurn,
                fallbackIntakeKcal = if (dest.pushesToHealthConnect) totalKcal else 0
            )

            _lastSyncedExpenditure.value = bidirectionalResult.expenditure
            _lastNutrientPushSummary.value = bidirectionalResult.nutrientPush

            repository.syncDailyCaloricExpenditureFromHealthConnect(
                date = targetDate,
                activeBurnKcal = bidirectionalResult.expenditure.activeCaloriesBurnedKcal,
                totalBurnKcal = bidirectionalResult.expenditure.totalCaloriesBurnedKcal,
                isFromSystemHealthConnect = bidirectionalResult.expenditure.isFromSystemHealthConnect
            )

            if (summary != null && summary.weightKg > 0.0) {
                try { googleHealthSyncManager.syncWeight(application, summary.weightKg, targetDate) } catch (_: Exception) {}
            }
            val waterMl = waterIntakeProvider()
            if (waterMl > 0) {
                try { googleHealthSyncManager.syncHydration(application, waterMl, targetDate) } catch (_: Exception) {}
            }
            if (dest.pushesToHuawei && _huaweiHealthStatus.value.isAuthorized) {
                try {
                    val weightMap = if (summary != null && summary.weightKg > 0.0) mapOf(targetDate to summary.weightKg) else emptyMap()
                    val hRes = huaweiHealthSyncManager.syncHistory(application, meals, weightMap)
                    if (hRes is HuaweiSyncResult.Success) _huaweiHealthSyncMessage.value = hRes.message
                } catch (_: Exception) {}
            }

            val details = HealthTelemetryFormatter.buildHealthConnectSyncDetails(
                targetDate = targetDate,
                totalKcal = totalKcal,
                mealsCount = meals.size,
                bidirectionalResult = bidirectionalResult
            )
            repository.syncToGoogleSheets(
                webhookUrl = gasWebhookUrlProvider(),
                category = "HEALTH_CONNECT_BIDIRECTIONAL_SYNC",
                title = "Health Connect Sync (Intake $totalKcal kcal / Burn ${bidirectionalResult.expenditure.totalCaloriesBurnedKcal} kcal)",
                details = details
            )

            val nowFormatted = SimpleDateFormat("hh:mm a", Locale.US).format(Date())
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
}
