package com.example.ui.viewmodel

import android.app.Application
import android.graphics.Bitmap
import com.example.data.health.GoogleHealthSyncManager
import com.example.data.health.HuaweiHealthSyncManager
import com.example.data.local.BodyCompEntity
import com.example.data.local.MealEntity
import com.example.data.local.SleepEntity
import com.example.data.local.WorkoutEntity
import com.example.data.model.CategoryType
import com.example.data.remote.AiExtractedHealthData
import com.example.data.remote.FoodComponentMacro
import com.example.data.remote.GeminiService
import com.example.data.remote.GoogleAppsScriptService
import com.example.data.remote.MealPhotoEstimate
import com.example.data.repository.HealthHubRepository
import com.example.domain.HealthTelemetryFormatter
import com.example.util.MediaStoreImageSaver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

enum class ScanItemStatus { QUEUED, ANALYZING, DONE, SAVED, FAILED }

data class ScanQueueItem(
    val id: String = "scan_${UUID.randomUUID().toString().take(8)}",
    val bitmap: Bitmap,
    val category: CategoryType = CategoryType.NUTRITION,
    val savedPhotoPath: String? = null,
    val status: ScanItemStatus = ScanItemStatus.QUEUED,
    val estimate: MealPhotoEstimate? = null,
    val healthData: AiExtractedHealthData? = null,
    val modelUsed: String = "",
    val elapsedMs: Long = 0L,
    val errorMessage: String? = null
)

data class AiSnapFormState(
    val isAnalyzing: Boolean = false,
    val imageBitmap: Bitmap? = null,
    val category: CategoryType = CategoryType.NUTRITION,
    val title: String = "",
    val lastAnalyzedTitle: String = "",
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
    val statusMessage: String? = null,
    val savePhotosToDevice: Boolean = true,
    val multiScanMode: Boolean = false,
    val scanQueue: List<ScanQueueItem> = emptyList(),
    val activeQueueItemId: String? = null,
    val lastSavedPhotoPath: String? = null
) {
    val hasUnprocessedTitleChange: Boolean
        get() = category == CategoryType.NUTRITION &&
            title.trim().length >= 2 &&
            title.trim() != lastAnalyzedTitle.trim()
}

/**
 * Encapsulates Gemini Vision / AI Snap form state, image analysis, title-driven macro
 * re-estimation, and persisting + pushing extracted telemetry to Google Sheets.
 */
class AiSnapDelegate(
    private val application: Application,
    private val scope: CoroutineScope,
    private val repository: HealthHubRepository,
    private val geminiService: GeminiService,
    private val healthSyncDelegate: HealthConnectSyncDelegate,
    private val selectedDateProvider: () -> String,
    private val gasWebhookUrlProvider: () -> String,
    private val showSnackbar: (String) -> Unit
) {
    private val _aiSnapForm = MutableStateFlow(AiSnapFormState())
    val aiSnapForm: StateFlow<AiSnapFormState> = _aiSnapForm.asStateFlow()

    private var titleDebounceJob: Job? = null
    private var activeAnalysisJob: Job? = null
    private var queueProcessorJob: Job? = null

    private fun formatTimingSuffix(modelUsed: String, elapsedMs: Long): String {
        val parts = mutableListOf<String>()
        if (modelUsed.isNotBlank()) parts.add(GeminiService.resolveModelLabel(modelUsed))
        if (elapsedMs > 0L) parts.add(String.format(java.util.Locale.US, "%.1fs", elapsedMs / 1000.0))
        return if (parts.isEmpty()) "" else " • ${parts.joinToString(" ")}"
    }

    private suspend fun maybeSavePhotoToDevice(bitmap: Bitmap, category: CategoryType): String? {
        if (!_aiSnapForm.value.savePhotosToDevice) return null
        val path = withContext(Dispatchers.IO) {
            MediaStoreImageSaver.saveBitmapToDeviceGallery(
                context = application,
                bitmap = bitmap,
                prefix = "HealthHub_${category.name}"
            )
        }
        if (path != null) {
            _aiSnapForm.value = _aiSnapForm.value.copy(lastSavedPhotoPath = path)
        }
        return path
    }

    fun setSavePhotosToDevice(enabled: Boolean) {
        _aiSnapForm.value = _aiSnapForm.value.copy(savePhotosToDevice = enabled)
    }

    fun setMultiScanMode(enabled: Boolean) {
        _aiSnapForm.value = _aiSnapForm.value.copy(multiScanMode = enabled)
    }

    fun enqueueBatchImages(
        bitmaps: List<Bitmap>,
        category: CategoryType = _aiSnapForm.value.category
    ) {
        if (bitmaps.isEmpty()) return
        val newItems = bitmaps.map { bmp ->
            ScanQueueItem(bitmap = bmp, category = category, status = ScanItemStatus.QUEUED)
        }
        val current = _aiSnapForm.value
        val updatedQueue = current.scanQueue + newItems
        _aiSnapForm.value = current.copy(
            scanQueue = updatedQueue,
            statusMessage = "📚 เพิ่ม ${newItems.size} รูปเข้าคิวประมวลผลแล้ว (ทั้งหมด ${updatedQueue.size} รายการ)"
        )
        processScanQueueIfNeeded()
    }

    private fun processScanQueueIfNeeded() {
        if (queueProcessorJob?.isActive == true) return
        queueProcessorJob = scope.launch {
            while (true) {
                val nextItem = _aiSnapForm.value.scanQueue.firstOrNull { it.status == ScanItemStatus.QUEUED }
                    ?: break

                _aiSnapForm.value = _aiSnapForm.value.copy(
                    scanQueue = _aiSnapForm.value.scanQueue.map {
                        if (it.id == nextItem.id) it.copy(status = ScanItemStatus.ANALYZING, errorMessage = null) else it
                    }
                )

                val savedPath = nextItem.savedPhotoPath ?: maybeSavePhotoToDevice(nextItem.bitmap, nextItem.category)

                if (nextItem.category == CategoryType.NUTRITION) {
                    val result = geminiService.estimateMealFromCameraPhoto(nextItem.bitmap)
                    result.onSuccess { est ->
                        val updatedQueue = _aiSnapForm.value.scanQueue.map {
                            if (it.id == nextItem.id) {
                                it.copy(
                                    savedPhotoPath = savedPath,
                                    status = ScanItemStatus.DONE,
                                    estimate = est,
                                    modelUsed = est.modelUsed,
                                    elapsedMs = est.elapsedMs
                                )
                            } else it
                        }
                        _aiSnapForm.value = _aiSnapForm.value.copy(
                            scanQueue = updatedQueue,
                            lastSavedPhotoPath = savedPath ?: _aiSnapForm.value.lastSavedPhotoPath
                        )
                        if (_aiSnapForm.value.activeQueueItemId == null) {
                            selectQueueItem(nextItem.id)
                        }
                    }.onFailure { err ->
                        _aiSnapForm.value = _aiSnapForm.value.copy(
                            scanQueue = _aiSnapForm.value.scanQueue.map {
                                if (it.id == nextItem.id) {
                                    it.copy(
                                        savedPhotoPath = savedPath,
                                        status = ScanItemStatus.FAILED,
                                        errorMessage = err.message ?: "วิเคราะห์ไม่สำเร็จ"
                                    )
                                } else it
                            }
                        )
                    }
                } else {
                    val result = geminiService.analyzeHealthImage(nextItem.bitmap, nextItem.category)
                    result.onSuccess { data ->
                        val updatedQueue = _aiSnapForm.value.scanQueue.map {
                            if (it.id == nextItem.id) {
                                it.copy(
                                    savedPhotoPath = savedPath,
                                    status = ScanItemStatus.DONE,
                                    healthData = data,
                                    modelUsed = data.modelUsed,
                                    elapsedMs = data.elapsedMs
                                )
                            } else it
                        }
                        _aiSnapForm.value = _aiSnapForm.value.copy(
                            scanQueue = updatedQueue,
                            lastSavedPhotoPath = savedPath ?: _aiSnapForm.value.lastSavedPhotoPath
                        )
                        if (_aiSnapForm.value.activeQueueItemId == null) {
                            selectQueueItem(nextItem.id)
                        }
                    }.onFailure { err ->
                        _aiSnapForm.value = _aiSnapForm.value.copy(
                            scanQueue = _aiSnapForm.value.scanQueue.map {
                                if (it.id == nextItem.id) {
                                    it.copy(
                                        savedPhotoPath = savedPath,
                                        status = ScanItemStatus.FAILED,
                                        errorMessage = err.message ?: "วิเคราะห์ไม่สำเร็จ"
                                    )
                                } else it
                            }
                        )
                    }
                }
            }
        }
    }

    fun selectQueueItem(itemId: String) {
        val item = _aiSnapForm.value.scanQueue.firstOrNull { it.id == itemId } ?: return
        val base = _aiSnapForm.value.copy(
            imageBitmap = item.bitmap,
            category = item.category,
            activeQueueItemId = item.id,
            lastSavedPhotoPath = item.savedPhotoPath ?: _aiSnapForm.value.lastSavedPhotoPath
        )
        _aiSnapForm.value = when {
            item.estimate != null -> HealthTelemetryFormatter.applyMealEstimateToForm(
                current = base,
                est = item.estimate,
                statusMessage = "✅ ${item.estimate.mealName} (${item.estimate.calories} kcal)${formatTimingSuffix(item.modelUsed, item.elapsedMs)}"
            )
            item.healthData != null -> HealthTelemetryFormatter.applyHealthImageToForm(base, item.healthData)
            else -> base
        }
    }

    fun retryQueueItem(itemId: String) {
        _aiSnapForm.value = _aiSnapForm.value.copy(
            scanQueue = _aiSnapForm.value.scanQueue.map {
                if (it.id == itemId) it.copy(status = ScanItemStatus.QUEUED, errorMessage = null) else it
            }
        )
        processScanQueueIfNeeded()
    }

    fun removeQueueItem(itemId: String) {
        val current = _aiSnapForm.value
        val nextQueue = current.scanQueue.filterNot { it.id == itemId }
        _aiSnapForm.value = current.copy(
            scanQueue = nextQueue,
            activeQueueItemId = if (current.activeQueueItemId == itemId) null else current.activeQueueItemId
        )
    }

    fun clearSavedQueueItems() {
        val current = _aiSnapForm.value
        val nextQueue = current.scanQueue.filterNot { it.status == ScanItemStatus.SAVED }
        val activeStillPresent = current.activeQueueItemId != null && nextQueue.any { it.id == current.activeQueueItemId }
        _aiSnapForm.value = current.copy(
            scanQueue = nextQueue,
            activeQueueItemId = if (activeStillPresent) current.activeQueueItemId else null
        )
    }

    fun saveAllQueueItems(
        googleHealthSyncManager: GoogleHealthSyncManager,
        huaweiHealthSyncManager: HuaweiHealthSyncManager
    ) {
        val date = selectedDateProvider()
        val webhookUrl = gasWebhookUrlProvider()
        scope.launch {
            queueProcessorJob?.let { job ->
                if (job.isActive) {
                    _aiSnapForm.value = _aiSnapForm.value.copy(
                        statusMessage = "⏳ กำลังรอให้คิวประมวลผลเสร็จก่อนบันทึกทั้งหมด..."
                    )
                    job.join()
                }
            }
            val doneItems = _aiSnapForm.value.scanQueue.filter { it.status == ScanItemStatus.DONE }
            if (doneItems.isEmpty()) {
                showSnackbar("ยังไม่มีรายการที่ประมวลผลเสร็จพร้อมบันทึก")
                return@launch
            }
            var savedCount = 0
            for (item in doneItems) {
                when (item.category) {
                    CategoryType.NUTRITION -> {
                        val est = item.estimate ?: continue
                        val meal = MealEntity(
                            date = date,
                            mealType = GoogleAppsScriptService.normalizeMealTypeToThai(est.mealType),
                            name = est.mealName.trim().ifBlank { "AI Logged Meal" },
                            calories = est.calories,
                            proteinG = est.proteinG,
                            carbsG = est.carbsG,
                            fatG = est.fatG,
                            sugarG = est.sugarG,
                            fiberG = est.fiberG,
                            sodiumMg = est.sodiumMg,
                            note = est.coachRecommendation.ifBlank { "-" },
                            isSynced = false
                        )
                        val insertedId = repository.addMealAndRecalculate(meal)
                        val savedMeal = meal.copy(id = insertedId)
                        healthSyncDelegate.syncSingleMealIfEnabled(savedMeal)
                        repository.syncMealToGoogleSheet(webhookUrl, savedMeal)
                        savedCount += 1
                    }
                    CategoryType.WORKOUT -> {
                        val data = item.healthData ?: continue
                        val workout = WorkoutEntity(
                            date = date,
                            type = data.workoutType.ifBlank { "Trail Run" },
                            title = data.title.ifBlank { "AI Logged Workout" },
                            distanceKm = data.distanceKm.takeIf { it > 0.0 } ?: 5.0,
                            durationMin = data.durationMin.takeIf { it > 0 } ?: 35,
                            activeBurnKcal = data.activeBurnKcal.takeIf { it > 0 } ?: 420,
                            avgHr = data.avgHr.takeIf { it > 0 } ?: 148,
                            elevationDPlus = data.elevationDPlus.takeIf { it > 0 } ?: 80,
                            isSynced = false
                        )
                        repository.addWorkoutAndRecalculate(workout)
                        repository.syncWorkoutToGoogleSheet(webhookUrl, workout)
                        savedCount += 1
                    }
                    CategoryType.BODYCOMP -> {
                        val data = item.healthData ?: continue
                        val weightKg = data.weightKg.takeIf { it > 0.0 } ?: 68.4
                        val bodyComp = BodyCompEntity(
                            date = date,
                            sourceDevice = data.sourceDevice,
                            weightKg = weightKg,
                            bodyFatPct = data.bodyFatPct.takeIf { it > 0.0 } ?: 13.8,
                            smmKg = data.smmKg.takeIf { it > 0.0 } ?: 32.8,
                            aptCm = data.aptCm.takeIf { it > 0.0 } ?: 11.7,
                            isSynced = false
                        )
                        repository.addBodyCompAndRecalculate(bodyComp)
                        if (healthSyncDelegate.autoSyncGoogleHealth.value && weightKg > 0.0) {
                            try { googleHealthSyncManager.syncWeight(application, weightKg, date) } catch (_: Exception) {}
                            if (healthSyncDelegate.huaweiHealthStatus.value.isAuthorized) {
                                try { huaweiHealthSyncManager.syncWeight(application, weightKg, date) } catch (_: Exception) {}
                            }
                        }
                        repository.syncBodyCompToGoogleSheet(webhookUrl, bodyComp)
                        savedCount += 1
                    }
                    CategoryType.SLEEP -> {
                        val data = item.healthData ?: continue
                        val sleep = SleepEntity(
                            date = date,
                            durationHours = data.sleepDurationHours.takeIf { it > 0.0 } ?: 7.8,
                            sleepScore = data.sleepScore.takeIf { it > 0 } ?: 88,
                            deepSleepPct = data.deepSleepPct.takeIf { it > 0 } ?: 24,
                            avgHr = data.avgSleepHr.takeIf { it > 0 } ?: 48,
                            avgHrvMs = data.avgSleepHrvMs.takeIf { it > 0 } ?: 84,
                            isSynced = false
                        )
                        repository.addSleepAndRecalculate(sleep)
                        repository.syncSleepToGoogleSheet(webhookUrl, sleep)
                        savedCount += 1
                    }
                }
                _aiSnapForm.value = _aiSnapForm.value.copy(
                    scanQueue = _aiSnapForm.value.scanQueue.map {
                        if (it.id == item.id) it.copy(status = ScanItemStatus.SAVED) else it
                    }
                )
            }
            val msg = "✅ บันทึกครบทั้ง $savedCount รายการจากคิวสแกนเรียบร้อยแล้ว!"
            _aiSnapForm.value = _aiSnapForm.value.copy(statusMessage = msg)
            showSnackbar(msg)
        }
    }

    fun onImageSelected(bitmap: Bitmap) {
        if (_aiSnapForm.value.multiScanMode) {
            enqueueBatchImages(listOf(bitmap), _aiSnapForm.value.category)
            return
        }
        titleDebounceJob?.cancel()
        _aiSnapForm.value = _aiSnapForm.value.copy(
            imageBitmap = bitmap,
            title = "",
            lastAnalyzedTitle = "",
            statusMessage = "📸 โหลดรูปภาพแล้ว! กำลังวิเคราะห์ด้วย ${GeminiService.resolveModelLabel(geminiService.getSelectedModel())}..."
        )
        if (_aiSnapForm.value.category == CategoryType.NUTRITION) {
            captureMealPhotoAndEstimateWithGemini(bitmap)
        } else {
            scope.launch { maybeSavePhotoToDevice(bitmap, _aiSnapForm.value.category) }
        }
    }

    fun onSharedImageReceived(bitmap: Bitmap, mealHint: String = "") {
        titleDebounceJob?.cancel()
        val cleanHint = mealHint.trim()
        _aiSnapForm.value = AiSnapFormState(
            imageBitmap = bitmap,
            category = CategoryType.NUTRITION,
            title = cleanHint,
            statusMessage = "📲 รับรูปภาพเข้า HealthHub แล้ว กำลังประเมินโภชนาการด้วย Gemini AI..."
        )
        captureMealPhotoAndEstimateWithGemini(bitmap, cleanHint)
    }

    fun captureMealPhotoAndEstimateWithGemini(bitmap: Bitmap, mealHint: String = "") {
        titleDebounceJob?.cancel()
        activeAnalysisJob?.cancel()
        val cleanHint = mealHint.trim()
        val activeModelLabel = GeminiService.resolveModelLabel(geminiService.getSelectedModel())
        activeAnalysisJob = scope.launch {
            _aiSnapForm.value = _aiSnapForm.value.copy(
                imageBitmap = bitmap,
                category = CategoryType.NUTRITION,
                isAnalyzing = true,
                statusMessage = if (cleanHint.isNotBlank()) {
                    "🔄 $activeModelLabel กำลังประมวลผลใหม่ตามชื่อ '$cleanHint'..."
                } else {
                    "📸 กำลังส่งรูปไปยัง $activeModelLabel เพื่อคำนวณแคลอรี่และสารอาหาร..."
                }
            )
            val savedPath = maybeSavePhotoToDevice(bitmap, CategoryType.NUTRITION)
            val result = geminiService.estimateMealFromCameraPhoto(bitmap, cleanHint)
            result.onSuccess { est ->
                val savedNote = if (savedPath != null) " • 💾 เซฟรูปแล้ว" else ""
                val msg = if (est.modelUsed == "offline-fallback") {
                    "⚠️ ยังไม่ได้ตั้งค่า Gemini API Key — ค่านี้เป็นการประมาณเบื้องต้น กรุณาใส่ API Key ในตั้งค่า$savedNote"
                } else {
                    "✅ คำนวณแมโครสำเร็จ: ${cleanHint.ifBlank { est.mealName }} (${est.calories} kcal • P:${est.proteinG.toInt()}g C:${est.carbsG.toInt()}g F:${est.fatG.toInt()}g)${formatTimingSuffix(est.modelUsed, est.elapsedMs)}$savedNote"
                }
                _aiSnapForm.value = HealthTelemetryFormatter.applyMealEstimateToForm(
                    current = _aiSnapForm.value,
                    est = est,
                    overrideTitle = cleanHint.takeIf { it.isNotBlank() },
                    statusMessage = msg
                )
            }.onFailure { err ->
                val errMsg = "⚠️ ${err.message ?: "วิเคราะห์รูปไม่สำเร็จ"}"
                _aiSnapForm.value = _aiSnapForm.value.copy(
                    isAnalyzing = false,
                    statusMessage = errMsg
                )
                showSnackbar(errMsg)
            }
        }
    }

    fun reanalyzeNutritionFromTitle(preserveUserTitle: Boolean = true) {
        titleDebounceJob?.cancel()
        activeAnalysisJob?.cancel()
        activeAnalysisJob = scope.launch {
            reanalyzeNutritionFromTitleInternal(preserveUserTitle = preserveUserTitle)
        }
    }

    private suspend fun reanalyzeNutritionFromTitleInternal(preserveUserTitle: Boolean = true) {
        val snapshot = _aiSnapForm.value
        val targetTitle = snapshot.title.trim()
        if (targetTitle.isBlank() && snapshot.imageBitmap == null) {
            showSnackbar("✍️ กรุณาใส่ชื่อเมนูอาหารหรือเลือกรูปภาพก่อนประมวลผล")
            return
        }
        _aiSnapForm.value = snapshot.copy(
            category = CategoryType.NUTRITION,
            isAnalyzing = true,
            statusMessage = if (targetTitle.isNotBlank()) {
                "🔄 กำลังประมวลผลโภชนาการใหม่ตามชื่อ '$targetTitle'..."
            } else {
                "📸 กำลังวิเคราะห์รูปอาหารด้วย Gemini API..."
            }
        )
        val result = geminiService.estimateMealFromCameraPhoto(snapshot.imageBitmap, targetTitle)
        result.onSuccess { est ->
            val currentLiveTitle = _aiSnapForm.value.title.trim()
            val titleToKeep = when {
                preserveUserTitle && currentLiveTitle.isNotBlank() -> currentLiveTitle
                preserveUserTitle && targetTitle.isNotBlank() -> targetTitle
                else -> est.mealName
            }
            val msg = if (est.modelUsed == "offline-fallback") {
                "⚠️ ยังไม่ได้ตั้งค่า Gemini API Key — ค่านี้เป็นการประมาณเบื้องต้น กรุณาใส่ API Key ในตั้งค่า"
            } else {
                "✅ ประมวลผลโภชนาการใหม่แล้ว: $titleToKeep (${est.calories} kcal • P:${est.proteinG.toInt()}g C:${est.carbsG.toInt()}g F:${est.fatG.toInt()}g)${formatTimingSuffix(est.modelUsed, est.elapsedMs)}"
            }
            _aiSnapForm.value = HealthTelemetryFormatter.applyMealEstimateToForm(
                current = _aiSnapForm.value,
                est = est,
                overrideTitle = titleToKeep,
                statusMessage = msg
            )
            // Keep lastAnalyzedTitle equal to the title we actually analyzed so concurrent typing stays tracked accurately
            if (currentLiveTitle != targetTitle && currentLiveTitle.isNotBlank()) {
                _aiSnapForm.value = _aiSnapForm.value.copy(lastAnalyzedTitle = targetTitle)
            }
        }.onFailure { err ->
            _aiSnapForm.value = _aiSnapForm.value.copy(
                isAnalyzing = false,
                statusMessage = "⚠️ ไม่สามารถคำนวณโภชนาการใหม่ได้: ${err.message}"
            )
        }
    }

    fun analyzeAndAutoLogMealFromCamera(bitmap: Bitmap, mealHint: String = "") {
        val date = selectedDateProvider()
        val webhookUrl = gasWebhookUrlProvider()
        scope.launch {
            _aiSnapForm.value = _aiSnapForm.value.copy(
                imageBitmap = bitmap,
                category = CategoryType.NUTRITION,
                isAnalyzing = true,
                statusMessage = "📸 กำลังวิเคราะห์รูปอาหารด้วย Gemini API และบันทึกสารอาหารอัตโนมัติ..."
            )
            val result = geminiService.estimateMealFromCameraPhoto(bitmap, mealHint)
            result.onSuccess { est ->
                val calc = est.calculatedMacros
                _aiSnapForm.value = HealthTelemetryFormatter.applyMealEstimateToForm(
                    current = _aiSnapForm.value,
                    est = est,
                    statusMessage = "✅ Gemini คำนวณและบันทึกมื้ออาหารแล้ว: ${est.mealName} (${est.calories} kcal)"
                )
                val meal = MealEntity(
                    date = date,
                    mealType = GoogleAppsScriptService.normalizeMealTypeToThai(est.mealType),
                    name = est.mealName,
                    calories = est.calories,
                    proteinG = est.proteinG,
                    carbsG = est.carbsG,
                    fatG = est.fatG,
                    sugarG = est.sugarG,
                    fiberG = est.fiberG,
                    sodiumMg = est.sodiumMg,
                    note = "${est.coachRecommendation} [Grade: ${calc.macroQualityGrade}]",
                    isSynced = false
                )
                val insertedId = repository.addMealAndRecalculate(meal)
                val savedMeal = meal.copy(id = insertedId)
                healthSyncDelegate.syncSingleMealIfEnabled(savedMeal)
                val synced = repository.syncMealToGoogleSheet(webhookUrl, savedMeal)
                showSnackbar(
                    if (synced) {
                        "📸 บันทึก '${est.mealName}' (${est.calories} kcal) และส่งเข้า Google Sheet แล้ว!"
                    } else {
                        "📸 บันทึก '${est.mealName}' (${est.calories} kcal) ในแอปแล้ว (รอซิงค์เข้าชีต)"
                    }
                )
            }.onFailure { err ->
                _aiSnapForm.value = _aiSnapForm.value.copy(
                    isAnalyzing = false,
                    statusMessage = "⚠️ ไม่สามารถวิเคราะห์รูปอาหารได้: ${err.message}"
                )
            }
        }
    }

    fun recalculateCaloriesFromMacros() {
        _aiSnapForm.value = HealthTelemetryFormatter.recalculateAiFormMacros(_aiSnapForm.value)
    }

    fun loadPresetSample(category: CategoryType, bitmap: Bitmap) {
        titleDebounceJob?.cancel()
        _aiSnapForm.value = _aiSnapForm.value.copy(
            imageBitmap = bitmap,
            category = category,
            title = "",
            lastAnalyzedTitle = "",
            statusMessage = "🎯 โหลดภาพตัวอย่าง ${category.displayName} แล้ว! กำลังวิเคราะห์ด้วย Gemini API..."
        )
        if (category == CategoryType.NUTRITION) {
            captureMealPhotoAndEstimateWithGemini(bitmap)
        }
    }

    fun clearAiImage() {
        titleDebounceJob?.cancel()
        _aiSnapForm.value = _aiSnapForm.value.copy(
            imageBitmap = null,
            detectedIngredients = emptyList(),
            itemizedMacros = emptyList(),
            coachRecommendation = "",
            statusMessage = null
        )
    }

    fun setAiCategory(category: CategoryType) {
        titleDebounceJob?.cancel()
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
        val next = current.copy(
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
        _aiSnapForm.value = next

        // When user edits the dish/photo title on a Nutrition entry that has an image or previous AI analysis,
        // automatically debounce-reprocess nutrition for the new name after they pause typing (900ms).
        if (
            title != null &&
            next.category == CategoryType.NUTRITION &&
            (next.imageBitmap != null || next.lastAnalyzedTitle.isNotBlank())
        ) {
            titleDebounceJob?.cancel()
            val trimmedTitle = title.trim()
            if (trimmedTitle.length >= 2 && trimmedTitle != next.lastAnalyzedTitle.trim()) {
                titleDebounceJob = scope.launch {
                    delay(900)
                    if (_aiSnapForm.value.title.trim() == trimmedTitle && _aiSnapForm.value.hasUnprocessedTitleChange) {
                        reanalyzeNutritionFromTitleInternal(preserveUserTitle = true)
                    }
                }
            }
        }
    }

    fun analyzeImage() {
        val snapshot = _aiSnapForm.value
        val targetCat = snapshot.category
        if (targetCat == CategoryType.NUTRITION) {
            val hint = snapshot.title.trim()
            val bmp = snapshot.imageBitmap
            if (bmp != null) {
                captureMealPhotoAndEstimateWithGemini(bmp, hint)
            } else if (hint.isNotBlank()) {
                reanalyzeNutritionFromTitle(preserveUserTitle = true)
            } else {
                showSnackbar("📸 กรุณาถ่ายรูป เลือกรูปภาพ หรือพิมพ์ชื่อเมนูอาหารก่อนวิเคราะห์")
            }
            return
        }

        val bmp = snapshot.imageBitmap ?: run {
            showSnackbar("📸 กรุณาถ่ายรูปหรือเลือกรูปภาพก่อนวิเคราะห์")
            return
        }
        scope.launch {
            _aiSnapForm.value = _aiSnapForm.value.copy(
                isAnalyzing = true,
                statusMessage = "✨ Gemini AI กำลังวิเคราะห์ข้อมูลจากรูปภาพ..."
            )
            val result = geminiService.analyzeHealthImage(bmp, targetCat)
            result.onSuccess { data ->
                _aiSnapForm.value = HealthTelemetryFormatter.applyHealthImageToForm(_aiSnapForm.value, data)
            }.onFailure { err ->
                _aiSnapForm.value = _aiSnapForm.value.copy(
                    isAnalyzing = false,
                    statusMessage = "⚠️ Analysis error: ${err.message}"
                )
            }
        }
    }

    fun saveAiSnapToDatabaseAndSync(
        googleHealthSyncManager: GoogleHealthSyncManager,
        huaweiHealthSyncManager: HuaweiHealthSyncManager
    ) {
        titleDebounceJob?.cancel()
        val date = selectedDateProvider()
        val webhookUrl = gasWebhookUrlProvider()
        scope.launch {
            // Wait for any in-flight analysis, or re-process immediately if the user edited the title and hit Save right away!
            activeAnalysisJob?.let { job ->
                if (job.isActive) job.join()
            }
            if (_aiSnapForm.value.category == CategoryType.NUTRITION && _aiSnapForm.value.hasUnprocessedTitleChange) {
                reanalyzeNutritionFromTitleInternal(preserveUserTitle = true)
            }

            val state = _aiSnapForm.value
            when (state.category) {
                CategoryType.NUTRITION -> {
                    val meal = MealEntity(
                        date = date,
                        mealType = GoogleAppsScriptService.normalizeMealTypeToThai(state.mealType),
                        name = state.title.trim().ifBlank { "AI Logged Meal" },
                        calories = state.calories.toIntOrNull() ?: 450,
                        proteinG = state.protein.toDoubleOrNull() ?: 35.0,
                        carbsG = state.carbs.toDoubleOrNull() ?: 45.0,
                        fatG = state.fat.toDoubleOrNull() ?: 14.0,
                        sugarG = state.sugar.toDoubleOrNull() ?: 0.0,
                        fiberG = state.fiber.toDoubleOrNull() ?: 0.0,
                        sodiumMg = state.sodium.toIntOrNull() ?: 480,
                        note = state.coachRecommendation.ifBlank { state.notes }.ifBlank { "-" },
                        isSynced = false
                    )
                    val insertedId = repository.addMealAndRecalculate(meal)
                    val savedMeal = meal.copy(id = insertedId)
                    healthSyncDelegate.syncSingleMealIfEnabled(savedMeal)
                    val synced = repository.syncMealToGoogleSheet(webhookUrl, savedMeal)
                    val msg = if (synced) {
                        "✅ บันทึก '${meal.name}' (${meal.calories} kcal) และส่งเข้า Google Sheet เรียบร้อยแล้ว!"
                    } else {
                        "💾 บันทึก '${meal.name}' (${meal.calories} kcal) ในแอปแล้ว (รอซิงค์เข้า Google Sheet)"
                    }
                    _aiSnapForm.value = AiSnapFormState(
                        category = CategoryType.NUTRITION,
                        statusMessage = msg,
                        savePhotosToDevice = state.savePhotosToDevice,
                        multiScanMode = state.multiScanMode,
                        scanQueue = state.scanQueue.map {
                            if (state.activeQueueItemId != null && it.id == state.activeQueueItemId) {
                                it.copy(status = ScanItemStatus.SAVED)
                            } else it
                        }
                    )
                    showSnackbar(msg)
                }
                CategoryType.WORKOUT -> {
                    val workout = WorkoutEntity(
                        date = date,
                        type = state.workoutType.ifBlank { "Trail Run" },
                        title = state.title.ifBlank { "AI Logged Workout" },
                        distanceKm = state.distanceKm.toDoubleOrNull() ?: 5.0,
                        durationMin = state.durationMin.toIntOrNull() ?: 35,
                        activeBurnKcal = state.activeBurnKcal.toIntOrNull() ?: 420,
                        avgHr = state.avgHr.toIntOrNull() ?: 148,
                        elevationDPlus = state.elevationDPlus.toIntOrNull() ?: 80,
                        isSynced = false
                    )
                    repository.addWorkoutAndRecalculate(workout)
                    val synced = repository.syncWorkoutToGoogleSheet(webhookUrl, workout)
                    showSnackbar(
                        if (synced) "✅ บันทึกการออกกำลังกายและส่งเข้า Google Sheet แล้ว!"
                        else "💾 บันทึกการออกกำลังกายในแอปแล้ว (รอซิงค์เข้า Google Sheet)"
                    )
                }
                CategoryType.BODYCOMP -> {
                    val weightKg = state.weightKg.toDoubleOrNull() ?: 68.4
                    val bodyComp = BodyCompEntity(
                        date = date,
                        sourceDevice = state.sourceDevice,
                        weightKg = weightKg,
                        bodyFatPct = state.bodyFatPct.toDoubleOrNull() ?: 13.8,
                        smmKg = state.smmKg.toDoubleOrNull() ?: 32.8,
                        aptCm = state.aptCm.toDoubleOrNull() ?: 11.7,
                        isSynced = false
                    )
                    repository.addBodyCompAndRecalculate(bodyComp)
                    if (healthSyncDelegate.autoSyncGoogleHealth.value && weightKg > 0.0) {
                        try { googleHealthSyncManager.syncWeight(application, weightKg, date) } catch (_: Exception) {}
                        if (healthSyncDelegate.huaweiHealthStatus.value.isAuthorized) {
                            try { huaweiHealthSyncManager.syncWeight(application, weightKg, date) } catch (_: Exception) {}
                        }
                    }
                    val synced = repository.syncBodyCompToGoogleSheet(webhookUrl, bodyComp)
                    showSnackbar(
                        if (synced) "✅ บันทึกข้อมูลสรีระและส่งเข้า Google Sheet แล้ว!"
                        else "💾 บันทึกข้อมูลสรีระในแอปแล้ว (รอซิงค์เข้า Google Sheet)"
                    )
                }
                CategoryType.SLEEP -> {
                    val sleep = SleepEntity(
                        date = date,
                        durationHours = state.sleepDurationHours.toDoubleOrNull() ?: 7.8,
                        sleepScore = state.sleepScore.toIntOrNull() ?: 88,
                        deepSleepPct = 24,
                        avgHr = 48,
                        avgHrvMs = state.sleepHrvMs.toIntOrNull() ?: 84,
                        isSynced = false
                    )
                    repository.addSleepAndRecalculate(sleep)
                    val synced = repository.syncSleepToGoogleSheet(webhookUrl, sleep)
                    showSnackbar(
                        if (synced) "✅ บันทึกข้อมูลการนอนและส่งเข้า Google Sheet แล้ว!"
                        else "💾 บันทึกข้อมูลการนอนในแอปแล้ว (รอซิงค์เข้า Google Sheet)"
                    )
                }
            }
        }
    }
}
