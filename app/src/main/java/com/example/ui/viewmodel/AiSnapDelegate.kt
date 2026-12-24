package com.example.ui.viewmodel

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.example.util.ImageDecodeUtil
import java.io.File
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
import com.example.domain.ReconciliationMergeStrategy
import com.example.domain.TelemetryReconciliationReport
import com.example.domain.WatchTelemetryReconciler
import com.example.util.DateNormalizer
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
    val autoClassify: Boolean = false,
    val hint: String = "",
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
    val isSavingQueue: Boolean = false,
    val imageBitmap: Bitmap? = null,
    val category: CategoryType = CategoryType.NUTRITION,
    val entryDate: String = "",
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
    val cadence: String = "",
    val gctMs: String = "",
    val sourceDevice: String = "Huawei Scale",
    val weightKg: String = "",
    val bodyFatPct: String = "",
    val smmKg: String = "",
    val waterPct: String = "",
    val aptCm: String = "",
    val visceralFat: String = "",
    val sleepDurationHours: String = "",
    val sleepScore: String = "",
    val deepSleepPct: String = "",
    val avgSleepHr: String = "",
    val sleepHrvMs: String = "",
    val notes: String = "",
    val statusMessage: String? = null,
    val autoClassified: Boolean = false,
    val reconciliation: TelemetryReconciliationReport? = null,
    val mergeStrategy: ReconciliationMergeStrategy = ReconciliationMergeStrategy.SMART_MERGE,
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
    private var reconcileJob: Job? = null
    @Volatile
    private var isSavingQueue: Boolean = false

    private val scannerPrefs by lazy {
        application.getSharedPreferences(SCANNER_PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun prepareCameraCaptureFile(forceNutritionCategory: Boolean = false): File {
        val imgDir = File(application.cacheDir, "images").apply { mkdirs() }
        val photoFile = File.createTempFile("meal_snap_", ".jpg", imgDir)
        scannerPrefs.edit()
            .putString(KEY_PENDING_CAMERA_PATH, photoFile.absolutePath)
            .putBoolean(KEY_PENDING_FORCE_NUTRITION, forceNutritionCategory)
            .apply()
        return photoFile
    }

    fun peekPendingCameraForceNutrition(): Boolean =
        scannerPrefs.getBoolean(KEY_PENDING_FORCE_NUTRITION, false)

    fun consumePendingCameraFilePath(): String? {
        val path = scannerPrefs.getString(KEY_PENDING_CAMERA_PATH, null)
        scannerPrefs.edit()
            .remove(KEY_PENDING_CAMERA_PATH)
            .remove(KEY_PENDING_FORCE_NUTRITION)
            .apply()
        return path
    }

    fun onCameraCaptureResult(
        success: Boolean,
        explicitFilePath: String? = null,
        forceNutritionCategory: Boolean = false,
        onLoaded: (() -> Unit)? = null
    ) {
        val persistedForce = peekPendingCameraForceNutrition()
        val filePath = explicitFilePath ?: consumePendingCameraFilePath()
        if (explicitFilePath != null) {
            consumePendingCameraFilePath()
        }
        if (filePath.isNullOrBlank()) {
            if (success) {
                val msg = "⚠️ ไม่พบไฟล์รูปที่ถ่าย กรุณาลองถ่ายใหม่อีกครั้ง"
                _aiSnapForm.value = _aiSnapForm.value.copy(statusMessage = msg)
                showSnackbar(msg)
            }
            return
        }

        val file = File(filePath)
        val hasWrittenBytes = file.exists() && file.length() > 0L
        if (!success && !hasWrittenBytes) {
            runCatching { file.delete() }
            return
        }

        val shouldForceNutrition = forceNutritionCategory || persistedForce
        _aiSnapForm.value = _aiSnapForm.value.copy(
            isAnalyzing = true,
            statusMessage = "📸 กำลังโหลดรูปภาพที่ถ่าย..."
        )
        scope.launch {
            val bmp = try {
                ImageDecodeUtil.decodeScaledBitmap(application, file, maxDim = 1024)
            } finally {
                runCatching { file.delete() }
            }
            if (bmp != null) {
                if (shouldForceNutrition && !_aiSnapForm.value.multiScanMode) {
                    _aiSnapForm.value = _aiSnapForm.value.copy(category = CategoryType.NUTRITION)
                }
                onLoaded?.invoke()
                onImageSelected(bmp)
            } else {
                val msg = "⚠️ ไม่สามารถอ่านรูปที่ถ่ายได้ กรุณาลองถ่ายใหม่อีกครั้ง"
                _aiSnapForm.value = _aiSnapForm.value.copy(
                    isAnalyzing = false,
                    statusMessage = msg
                )
                showSnackbar(msg)
            }
        }
    }

    fun onGalleryUriSelected(uri: Uri, onLoaded: (() -> Unit)? = null) {
        _aiSnapForm.value = _aiSnapForm.value.copy(
            isAnalyzing = true,
            statusMessage = "📸 กำลังโหลดรูปภาพที่เลือก..."
        )
        scope.launch {
            val bmp = ImageDecodeUtil.decodeScaledBitmap(application, uri, maxDim = 1024)
            if (bmp != null) {
                onLoaded?.invoke()
                onImageSelected(bmp)
            } else {
                val msg = "⚠️ ไม่สามารถอ่านไฟล์รูปภาพที่เลือกได้ กรุณาลองเลือกรูปอื่น"
                _aiSnapForm.value = _aiSnapForm.value.copy(
                    isAnalyzing = false,
                    statusMessage = msg
                )
                showSnackbar(msg)
            }
        }
    }

    fun onMultipleGalleryUrisSelected(uris: List<Uri>, onLoaded: (() -> Unit)? = null) {
        if (uris.isEmpty()) return
        _aiSnapForm.value = _aiSnapForm.value.copy(
            statusMessage = "📸 กำลังโหลดรูปภาพ ${uris.size} รูป..."
        )
        scope.launch {
            val decoded = uris.mapNotNull {
                ImageDecodeUtil.decodeScaledBitmap(application, it, maxDim = 1024)
            }
            val failedCount = uris.size - decoded.size
            if (decoded.isNotEmpty()) {
                onLoaded?.invoke()
                enqueueBatchImages(decoded, _aiSnapForm.value.category)
                if (failedCount > 0) {
                    showSnackbar("⚠️ อ่านรูปไม่ได้ $failedCount รูป (โหลดสำเร็จ ${decoded.size} รูป)")
                }
            } else {
                val msg = "⚠️ ไม่สามารถอ่านไฟล์รูปภาพที่เลือกได้ (${uris.size} รูป)"
                _aiSnapForm.value = _aiSnapForm.value.copy(statusMessage = msg)
                showSnackbar(msg)
            }
        }
    }

    companion object {
        private const val SCANNER_PREFS_NAME = "healthhub_scanner_prefs"
        private const val KEY_PENDING_CAMERA_PATH = "pending_camera_file_path"
        private const val KEY_PENDING_FORCE_NUTRITION = "pending_camera_force_nutrition"
    }

    private fun markQueueItemFailed(itemId: String, savedPath: String?, error: Throwable) {
        _aiSnapForm.value = _aiSnapForm.value.copy(
            scanQueue = _aiSnapForm.value.scanQueue.map {
                if (it.id == itemId) {
                    it.copy(
                        savedPhotoPath = savedPath,
                        status = ScanItemStatus.FAILED,
                        errorMessage = error.message ?: "วิเคราะห์ไม่สำเร็จ"
                    )
                } else it
            }
        )
    }

    private fun markQueueItemDone(
        itemId: String,
        savedPath: String?,
        category: CategoryType,
        modelUsed: String,
        elapsedMs: Long,
        estimate: MealPhotoEstimate? = null,
        healthData: AiExtractedHealthData? = null
    ) {
        val updatedQueue = _aiSnapForm.value.scanQueue.map {
            if (it.id == itemId) {
                it.copy(
                    category = category,
                    savedPhotoPath = savedPath,
                    status = ScanItemStatus.DONE,
                    estimate = estimate ?: it.estimate,
                    healthData = healthData ?: it.healthData,
                    modelUsed = modelUsed,
                    elapsedMs = elapsedMs
                )
            } else it
        }
        _aiSnapForm.value = _aiSnapForm.value.copy(
            scanQueue = updatedQueue,
            lastSavedPhotoPath = savedPath ?: _aiSnapForm.value.lastSavedPhotoPath
        )
        if (_aiSnapForm.value.activeQueueItemId == null) {
            selectQueueItem(itemId)
        }
    }

    private fun resolveEffectiveDate(formDate: String): String {
        val normalized = DateNormalizer.normalizeToIsoDate(formDate)
        return normalized.ifBlank { selectedDateProvider() }
    }

    private fun buildWorkoutDraft(state: AiSnapFormState, date: String): WorkoutEntity = WorkoutEntity(
        date = date,
        type = state.workoutType.trim().ifBlank { "Workout" },
        title = state.title.trim().ifBlank { state.workoutType.trim().ifBlank { "AI Logged Workout" } },
        distanceKm = state.distanceKm.toDoubleOrNull() ?: 0.0,
        durationMin = state.durationMin.toIntOrNull() ?: 0,
        activeBurnKcal = state.activeBurnKcal.toIntOrNull() ?: 0,
        avgHr = state.avgHr.toIntOrNull() ?: 0,
        elevationDPlus = state.elevationDPlus.toIntOrNull() ?: 0,
        cadence = state.cadence.toIntOrNull() ?: 0,
        gctMs = state.gctMs.toIntOrNull() ?: 0,
        isSynced = false
    )

    private fun buildBodyCompDraft(state: AiSnapFormState, date: String): BodyCompEntity = BodyCompEntity(
        date = date,
        sourceDevice = state.sourceDevice.trim().ifBlank { "Smart Scale" },
        weightKg = state.weightKg.toDoubleOrNull() ?: 0.0,
        bodyFatPct = state.bodyFatPct.toDoubleOrNull() ?: 0.0,
        smmKg = state.smmKg.toDoubleOrNull() ?: 0.0,
        waterPct = state.waterPct.toDoubleOrNull() ?: 0.0,
        aptCm = state.aptCm.toDoubleOrNull() ?: 0.0,
        visceralFat = state.visceralFat.toIntOrNull() ?: 0,
        isSynced = false
    )

    private fun buildSleepDraft(state: AiSnapFormState, date: String): SleepEntity = SleepEntity(
        date = date,
        durationHours = state.sleepDurationHours.toDoubleOrNull() ?: 0.0,
        sleepScore = state.sleepScore.toIntOrNull() ?: 0,
        deepSleepPct = state.deepSleepPct.toIntOrNull() ?: 0,
        avgHr = state.avgSleepHr.toIntOrNull() ?: 0,
        avgHrvMs = state.sleepHrvMs.toIntOrNull() ?: 0,
        isSynced = false
    )

    fun setMergeStrategy(strategy: ReconciliationMergeStrategy) {
        _aiSnapForm.value = _aiSnapForm.value.copy(mergeStrategy = strategy)
    }

    private fun runReconciliationForCurrentForm() {
        reconcileJob?.cancel()
        val snapshot = _aiSnapForm.value
        if (snapshot.category == CategoryType.NUTRITION) {
            if (snapshot.reconciliation != null) {
                _aiSnapForm.value = snapshot.copy(reconciliation = null)
            }
            return
        }
        val effDate = resolveEffectiveDate(snapshot.entryDate)
        reconcileJob = scope.launch {
            val report = when (snapshot.category) {
                CategoryType.WORKOUT -> WatchTelemetryReconciler.reconcileWorkout(
                    incoming = buildWorkoutDraft(snapshot, effDate),
                    existingList = repository.getAllWorkoutsOnce()
                )
                CategoryType.BODYCOMP -> WatchTelemetryReconciler.reconcileBodyComp(
                    incoming = buildBodyCompDraft(snapshot, effDate),
                    existingList = repository.getAllBodyCompOnce()
                )
                CategoryType.SLEEP -> WatchTelemetryReconciler.reconcileSleep(
                    incoming = buildSleepDraft(snapshot, effDate),
                    existingList = repository.getAllSleepOnce()
                )
                CategoryType.NUTRITION -> null
            }
            val live = _aiSnapForm.value
            if (live.category == snapshot.category && live.entryDate == snapshot.entryDate) {
                _aiSnapForm.value = live.copy(reconciliation = report)
            }
        }
    }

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
        category: CategoryType = _aiSnapForm.value.category,
        autoClassify: Boolean = false,
        hint: String = ""
    ) {
        if (bitmaps.isEmpty()) return
        val newItems = bitmaps.map { bmp ->
            ScanQueueItem(
                bitmap = bmp,
                category = category,
                autoClassify = autoClassify,
                hint = hint,
                status = ScanItemStatus.QUEUED
            )
        }
        val current = _aiSnapForm.value
        val updatedQueue = current.scanQueue + newItems
        _aiSnapForm.value = current.copy(
            scanQueue = updatedQueue,
            statusMessage = if (autoClassify) {
                "📚 เพิ่ม ${newItems.size} รูปเข้าคิวแยกหมวดอัตโนมัติแล้ว (ทั้งหมด ${updatedQueue.size} รายการ)"
            } else {
                "📚 เพิ่ม ${newItems.size} รูปเข้าคิวประมวลผลแล้ว (ทั้งหมด ${updatedQueue.size} รายการ)"
            }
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

                if (nextItem.autoClassify) {
                    val result = geminiService.autoClassifyAndAnalyzeImage(nextItem.bitmap, nextItem.hint)
                    result.onSuccess { data ->
                        markQueueItemDone(
                            itemId = nextItem.id,
                            savedPath = savedPath,
                            category = data.category,
                            modelUsed = data.modelUsed,
                            elapsedMs = data.elapsedMs,
                            healthData = data
                        )
                    }.onFailure { err ->
                        markQueueItemFailed(nextItem.id, savedPath, err)
                    }
                } else if (nextItem.category == CategoryType.NUTRITION) {
                    val result = geminiService.estimateMealFromCameraPhoto(nextItem.bitmap, nextItem.hint)
                    result.onSuccess { est ->
                        markQueueItemDone(
                            itemId = nextItem.id,
                            savedPath = savedPath,
                            category = CategoryType.NUTRITION,
                            modelUsed = est.modelUsed,
                            elapsedMs = est.elapsedMs,
                            estimate = est
                        )
                    }.onFailure { err ->
                        markQueueItemFailed(nextItem.id, savedPath, err)
                    }
                } else {
                    val result = geminiService.analyzeHealthImage(nextItem.bitmap, nextItem.category, nextItem.hint)
                    result.onSuccess { data ->
                        markQueueItemDone(
                            itemId = nextItem.id,
                            savedPath = savedPath,
                            category = data.category,
                            modelUsed = data.modelUsed,
                            elapsedMs = data.elapsedMs,
                            healthData = data
                        )
                    }.onFailure { err ->
                        markQueueItemFailed(nextItem.id, savedPath, err)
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
            autoClassified = item.autoClassify,
            activeQueueItemId = item.id,
            lastSavedPhotoPath = item.savedPhotoPath ?: _aiSnapForm.value.lastSavedPhotoPath
        )
        _aiSnapForm.value = when {
            item.estimate != null -> HealthTelemetryFormatter.applyMealEstimateToForm(
                current = base,
                est = item.estimate,
                statusMessage = "✅ ${item.estimate.mealName} (${item.estimate.calories} kcal)${formatTimingSuffix(item.modelUsed, item.elapsedMs)}"
            ).copy(reconciliation = null)
            item.healthData != null -> HealthTelemetryFormatter.applyHealthImageToForm(base, item.healthData)
                .copy(autoClassified = item.autoClassify)
            else -> base
        }
        runReconciliationForCurrentForm()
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
        if (isSavingQueue) return
        isSavingQueue = true
        _aiSnapForm.value = _aiSnapForm.value.copy(isSavingQueue = true)
        val date = selectedDateProvider()
        val webhookUrl = gasWebhookUrlProvider()
        val strategySnapshot = _aiSnapForm.value.mergeStrategy
        scope.launch {
            try {
                activeAnalysisJob?.let { job ->
                    if (job.isActive) job.join()
                }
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
                    // Skip items removed or already saved mid-loop
                    if (_aiSnapForm.value.scanQueue.none { it.id == item.id && it.status == ScanItemStatus.DONE }) {
                        continue
                    }
                    val formSnapshot = _aiSnapForm.value
                    val isActiveEdited = formSnapshot.activeQueueItemId == item.id
                    val effectiveCategory = if (isActiveEdited) formSnapshot.category else item.category
                    when (effectiveCategory) {
                        CategoryType.NUTRITION -> {
                            val est = item.estimate
                            val data = item.healthData
                            val itemDate = if (isActiveEdited) {
                                resolveEffectiveDate(formSnapshot.entryDate)
                            } else {
                                DateNormalizer.normalizeToIsoDate(data?.dateIso ?: est?.dateIso).ifBlank { date }
                            }
                            val meal = when {
                                isActiveEdited -> MealEntity(
                                    date = itemDate,
                                    mealType = GoogleAppsScriptService.normalizeMealTypeToThai(formSnapshot.mealType),
                                    name = formSnapshot.title.trim().ifBlank { est?.mealName ?: data?.title ?: "AI Logged Meal" },
                                    calories = formSnapshot.calories.toIntOrNull() ?: 0,
                                    proteinG = formSnapshot.protein.toDoubleOrNull() ?: 0.0,
                                    carbsG = formSnapshot.carbs.toDoubleOrNull() ?: 0.0,
                                    fatG = formSnapshot.fat.toDoubleOrNull() ?: 0.0,
                                    sugarG = formSnapshot.sugar.toDoubleOrNull() ?: 0.0,
                                    fiberG = formSnapshot.fiber.toDoubleOrNull() ?: 0.0,
                                    sodiumMg = formSnapshot.sodium.toIntOrNull() ?: 0,
                                    note = formSnapshot.coachRecommendation.ifBlank { formSnapshot.notes }.ifBlank { "-" },
                                    isSynced = false
                                )
                                est != null -> MealEntity(
                                    date = itemDate,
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
                                data != null -> MealEntity(
                                    date = itemDate,
                                    mealType = GoogleAppsScriptService.normalizeMealTypeToThai(data.mealType),
                                    name = data.title.trim().ifBlank { "AI Logged Meal" },
                                    calories = data.calories,
                                    proteinG = data.proteinG,
                                    carbsG = data.carbsG,
                                    fatG = data.fatG,
                                    sugarG = data.sugarG,
                                    fiberG = data.fiberG,
                                    sodiumMg = data.sodiumMg,
                                    note = data.coachRecommendation.ifBlank { data.notes }.ifBlank { "-" },
                                    isSynced = false
                                )
                                else -> continue
                            }
                            val insertedId = repository.addMealAndRecalculate(meal)
                            val savedMeal = meal.copy(id = insertedId)
                            healthSyncDelegate.syncSingleMealIfEnabled(savedMeal)
                            repository.syncMealToGoogleSheet(webhookUrl, savedMeal)
                            savedCount += 1
                        }
                        CategoryType.WORKOUT -> {
                            val incoming = if (isActiveEdited) {
                                buildWorkoutDraft(formSnapshot, resolveEffectiveDate(formSnapshot.entryDate))
                            } else {
                                val data = item.healthData ?: continue
                                val itemDate = DateNormalizer.normalizeToIsoDate(data.dateIso).ifBlank { date }
                                WorkoutEntity(
                                    date = itemDate,
                                    type = data.workoutType.trim().ifBlank { "Workout" },
                                    title = data.title.trim().ifBlank { data.workoutType.ifBlank { "AI Logged Workout" } },
                                    distanceKm = data.distanceKm,
                                    durationMin = data.durationMin,
                                    activeBurnKcal = data.activeBurnKcal,
                                    avgHr = data.avgHr,
                                    elevationDPlus = data.elevationDPlus,
                                    cadence = data.cadence,
                                    gctMs = data.gctMs,
                                    isSynced = false
                                )
                            }
                            val existing = WatchTelemetryReconciler.findMatchingWorkout(incoming, repository.getAllWorkoutsOnce())
                            val merged = WatchTelemetryReconciler.mergeWorkout(incoming, existing, strategySnapshot)
                            val savedId = repository.addWorkoutAndRecalculate(merged)
                            repository.syncWorkoutToGoogleSheet(webhookUrl, merged.copy(id = savedId))
                            savedCount += 1
                        }
                        CategoryType.BODYCOMP -> {
                            val incoming = if (isActiveEdited) {
                                buildBodyCompDraft(formSnapshot, resolveEffectiveDate(formSnapshot.entryDate))
                            } else {
                                val data = item.healthData ?: continue
                                val itemDate = DateNormalizer.normalizeToIsoDate(data.dateIso).ifBlank { date }
                                BodyCompEntity(
                                    date = itemDate,
                                    sourceDevice = data.sourceDevice.trim().ifBlank { "Smart Scale" },
                                    weightKg = data.weightKg,
                                    bodyFatPct = data.bodyFatPct,
                                    smmKg = data.smmKg,
                                    waterPct = data.waterPct,
                                    aptCm = data.aptCm,
                                    visceralFat = data.visceralFat,
                                    isSynced = false
                                )
                            }
                            val existing = WatchTelemetryReconciler.findMatchingBodyComp(incoming, repository.getAllBodyCompOnce())
                            val merged = WatchTelemetryReconciler.mergeBodyComp(incoming, existing, strategySnapshot)
                            val savedId = repository.addBodyCompAndRecalculate(merged)
                            if (healthSyncDelegate.autoSyncGoogleHealth.value && merged.weightKg > 0.0) {
                                try { googleHealthSyncManager.syncWeight(application, merged.weightKg, merged.date) } catch (_: Exception) {}
                                if (healthSyncDelegate.huaweiHealthStatus.value.isAuthorized) {
                                    try { huaweiHealthSyncManager.syncWeight(application, merged.weightKg, merged.date) } catch (_: Exception) {}
                                }
                            }
                            repository.syncBodyCompToGoogleSheet(webhookUrl, merged.copy(id = savedId))
                            savedCount += 1
                        }
                        CategoryType.SLEEP -> {
                            val incoming = if (isActiveEdited) {
                                buildSleepDraft(formSnapshot, resolveEffectiveDate(formSnapshot.entryDate))
                            } else {
                                val data = item.healthData ?: continue
                                val itemDate = DateNormalizer.normalizeToIsoDate(data.dateIso).ifBlank { date }
                                SleepEntity(
                                    date = itemDate,
                                    durationHours = data.sleepDurationHours,
                                    sleepScore = data.sleepScore,
                                    deepSleepPct = data.deepSleepPct,
                                    avgHr = data.avgSleepHr,
                                    avgHrvMs = data.avgSleepHrvMs,
                                    isSynced = false
                                )
                            }
                            val existing = WatchTelemetryReconciler.findMatchingSleep(incoming, repository.getAllSleepOnce())
                            val merged = WatchTelemetryReconciler.mergeSleep(incoming, existing, strategySnapshot)
                            val savedId = repository.addSleepAndRecalculate(merged)
                            repository.syncSleepToGoogleSheet(webhookUrl, merged.copy(id = savedId))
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
            } finally {
                isSavingQueue = false
                _aiSnapForm.value = _aiSnapForm.value.copy(isSavingQueue = false)
            }
        }
    }

    fun onImageSelected(bitmap: Bitmap) {
        if (_aiSnapForm.value.multiScanMode) {
            enqueueBatchImages(listOf(bitmap), _aiSnapForm.value.category)
            return
        }
        titleDebounceJob?.cancel()
        activeAnalysisJob?.cancel()
        reconcileJob?.cancel()
        val prev = _aiSnapForm.value
        _aiSnapForm.value = AiSnapFormState(
            imageBitmap = bitmap,
            category = prev.category,
            savePhotosToDevice = prev.savePhotosToDevice,
            multiScanMode = prev.multiScanMode,
            mergeStrategy = prev.mergeStrategy,
            scanQueue = prev.scanQueue,
            statusMessage = "โหลดรูปภาพแล้ว กำลังวิเคราะห์ด้วย ${GeminiService.resolveModelLabel(geminiService.getSelectedModel())}..."
        )
        if (prev.category == CategoryType.NUTRITION) {
            captureMealPhotoAndEstimateWithGemini(bitmap)
        } else {
            scope.launch { maybeSavePhotoToDevice(bitmap, prev.category) }
            analyzeImage()
        }
    }

    fun onSharedImageReceived(bitmap: Bitmap, mealHint: String = "") {
        onSharedImagesReceived(listOf(bitmap), mealHint)
    }

    fun onSharedImagesReceived(bitmaps: List<Bitmap>, hint: String = "") {
        if (bitmaps.isEmpty()) return
        titleDebounceJob?.cancel()
        val cleanHint = hint.trim()
        if (bitmaps.size == 1) {
            analyzeAutoClassifiedImage(bitmaps.first(), cleanHint)
        } else {
            enqueueBatchImages(
                bitmaps = bitmaps,
                category = _aiSnapForm.value.category,
                autoClassify = true,
                hint = cleanHint
            )
            showSnackbar("📲 เพิ่ม ${bitmaps.size} รูปเข้าคิวให้ AI แยกหมวดอัตโนมัติแล้ว")
        }
    }

    fun analyzeAutoClassifiedImage(bitmap: Bitmap, hint: String = "") {
        titleDebounceJob?.cancel()
        activeAnalysisJob?.cancel()
        reconcileJob?.cancel()
        val cleanHint = hint.trim()
        val activeModelLabel = GeminiService.resolveModelLabel(geminiService.getSelectedModel())
        activeAnalysisJob = scope.launch {
            val prev = _aiSnapForm.value
            _aiSnapForm.value = AiSnapFormState(
                imageBitmap = bitmap,
                category = prev.category,
                title = cleanHint,
                isAnalyzing = true,
                autoClassified = true,
                savePhotosToDevice = prev.savePhotosToDevice,
                multiScanMode = prev.multiScanMode,
                scanQueue = prev.scanQueue,
                activeQueueItemId = prev.activeQueueItemId,
                lastSavedPhotoPath = prev.lastSavedPhotoPath,
                statusMessage = "✨ $activeModelLabel กำลังแยกหมวดภาพอัตโนมัติ (อาหาร / ออกกำลังกาย / สรีระ / การนอน)..."
            )
            val result = geminiService.autoClassifyAndAnalyzeImage(bitmap, cleanHint)
            result.onSuccess { data ->
                maybeSavePhotoToDevice(bitmap, data.category)
                val timing = formatTimingSuffix(data.modelUsed, data.elapsedMs)
                val applied = HealthTelemetryFormatter.applyHealthImageToForm(_aiSnapForm.value, data)
                _aiSnapForm.value = applied.copy(
                    autoClassified = true,
                    statusMessage = if (data.modelUsed == "offline-fallback") {
                        "⚠️ ยังไม่ได้ตั้งค่า Gemini API Key — ค่านี้เป็นการประมาณเบื้องต้น"
                    } else {
                        "✅ แยกหมวดเป็น ${data.category.displayName} แล้ว$timing"
                    }
                )
                runReconciliationForCurrentForm()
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
        activeAnalysisJob?.cancel()
        reconcileJob?.cancel()
        _aiSnapForm.value = _aiSnapForm.value.copy(
            isAnalyzing = false,
            imageBitmap = null,
            detectedIngredients = emptyList(),
            itemizedMacros = emptyList(),
            coachRecommendation = "",
            statusMessage = null
        )
    }

    fun setAiCategory(category: CategoryType) {
        titleDebounceJob?.cancel()
        activeAnalysisJob?.cancel()
        reconcileJob?.cancel()
        val current = _aiSnapForm.value
        val activeId = current.activeQueueItemId
        _aiSnapForm.value = current.copy(
            category = category,
            isAnalyzing = false,
            autoClassified = false,
            reconciliation = null,
            scanQueue = if (activeId != null) {
                current.scanQueue.map { if (it.id == activeId) it.copy(category = category) else it }
            } else current.scanQueue
        )
        if (category != CategoryType.NUTRITION) {
            runReconciliationForCurrentForm()
        }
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
        sleepHrvMs: String? = null,
        entryDate: String? = null,
        deepSleepPct: String? = null,
        avgSleepHr: String? = null,
        waterPct: String? = null,
        visceralFat: String? = null,
        cadence: String? = null,
        gctMs: String? = null
    ) {
        val current = _aiSnapForm.value
        val next = current.copy(
            entryDate = entryDate ?: current.entryDate,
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
            cadence = cadence ?: current.cadence,
            gctMs = gctMs ?: current.gctMs,
            sourceDevice = sourceDevice ?: current.sourceDevice,
            weightKg = weightKg ?: current.weightKg,
            bodyFatPct = bodyFatPct ?: current.bodyFatPct,
            smmKg = smmKg ?: current.smmKg,
            waterPct = waterPct ?: current.waterPct,
            aptCm = aptCm ?: current.aptCm,
            visceralFat = visceralFat ?: current.visceralFat,
            sleepDurationHours = sleepDurationHours ?: current.sleepDurationHours,
            sleepScore = sleepScore ?: current.sleepScore,
            deepSleepPct = deepSleepPct ?: current.deepSleepPct,
            avgSleepHr = avgSleepHr ?: current.avgSleepHr,
            sleepHrvMs = sleepHrvMs ?: current.sleepHrvMs
        )
        _aiSnapForm.value = next

        if (
            next.category != CategoryType.NUTRITION &&
            (entryDate != null || workoutType != null || distanceKm != null || durationMin != null ||
                activeBurnKcal != null || avgHr != null || elevationDPlus != null ||
                cadence != null || gctMs != null || sourceDevice != null ||
                weightKg != null || bodyFatPct != null || smmKg != null || waterPct != null ||
                aptCm != null || visceralFat != null ||
                sleepDurationHours != null || sleepScore != null || deepSleepPct != null ||
                avgSleepHr != null || sleepHrvMs != null)
        ) {
            runReconciliationForCurrentForm()
        }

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
        activeAnalysisJob?.cancel()
        val activeModelLabel = GeminiService.resolveModelLabel(geminiService.getSelectedModel())
        activeAnalysisJob = scope.launch {
            _aiSnapForm.value = _aiSnapForm.value.copy(
                isAnalyzing = true,
                statusMessage = "✨ $activeModelLabel กำลังวิเคราะห์ข้อมูลจากรูปภาพ..."
            )
            val result = geminiService.analyzeHealthImage(bmp, targetCat, snapshot.title.trim())
            result.onSuccess { data ->
                if (data.modelUsed == "offline-fallback") {
                    _aiSnapForm.value = HealthTelemetryFormatter.applyHealthImageToForm(_aiSnapForm.value, data).copy(
                        statusMessage = "⚠️ ยังไม่ได้ตั้งค่า Gemini API Key — ค่านี้เป็นการประมาณเบื้องต้น"
                    )
                } else {
                    _aiSnapForm.value = HealthTelemetryFormatter.applyHealthImageToForm(_aiSnapForm.value, data)
                }
                runReconciliationForCurrentForm()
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

    fun saveAiSnapToDatabaseAndSync(
        googleHealthSyncManager: GoogleHealthSyncManager,
        huaweiHealthSyncManager: HuaweiHealthSyncManager
    ) {
        if (isSavingQueue) return
        isSavingQueue = true
        _aiSnapForm.value = _aiSnapForm.value.copy(isSavingQueue = true)
        titleDebounceJob?.cancel()
        val webhookUrl = gasWebhookUrlProvider()
        scope.launch {
            try {
            // Wait for any in-flight analysis, or re-process immediately if the user edited the title and hit Save right away!
            activeAnalysisJob?.let { job ->
                if (job.isActive) job.join()
            }
            if (_aiSnapForm.value.category == CategoryType.NUTRITION && _aiSnapForm.value.hasUnprocessedTitleChange) {
                reanalyzeNutritionFromTitleInternal(preserveUserTitle = true)
            }

            val state = _aiSnapForm.value
            val effectiveDate = resolveEffectiveDate(state.entryDate)
            when (state.category) {
                CategoryType.NUTRITION -> {
                    val calVal = state.calories.toIntOrNull() ?: 0
                    val pVal = state.protein.toDoubleOrNull() ?: 0.0
                    val cVal = state.carbs.toDoubleOrNull() ?: 0.0
                    val fVal = state.fat.toDoubleOrNull() ?: 0.0
                    val cleanTitle = state.title.trim()
                    if (cleanTitle.isBlank() && calVal == 0 && pVal == 0.0 && cVal == 0.0 && fVal == 0.0) {
                        showSnackbar("⚠️ กรุณาใส่ชื่ออาหารหรือข้อมูลโภชนาการก่อนบันทึก")
                        return@launch
                    }
                    val meal = MealEntity(
                        date = effectiveDate,
                        mealType = GoogleAppsScriptService.normalizeMealTypeToThai(state.mealType),
                        name = cleanTitle.ifBlank { "AI Logged Meal" },
                        calories = calVal,
                        proteinG = pVal,
                        carbsG = cVal,
                        fatG = fVal,
                        sugarG = state.sugar.toDoubleOrNull() ?: 0.0,
                        fiberG = state.fiber.toDoubleOrNull() ?: 0.0,
                        sodiumMg = state.sodium.toIntOrNull() ?: 0,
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
                    val incoming = buildWorkoutDraft(state, effectiveDate)
                    val existing = WatchTelemetryReconciler.findMatchingWorkout(incoming, repository.getAllWorkoutsOnce())
                    val merged = WatchTelemetryReconciler.mergeWorkout(incoming, existing, state.mergeStrategy)
                    val savedId = repository.addWorkoutAndRecalculate(merged)
                    val synced = repository.syncWorkoutToGoogleSheet(webhookUrl, merged.copy(id = savedId))
                    val actionWord = if (existing != null) "รวมข้อมูลออกกำลังกาย" else "บันทึกการออกกำลังกาย"
                    val msg = if (synced) "✅ ${actionWord} ($effectiveDate) และส่งเข้า Google Sheet แล้ว!"
                    else "💾 ${actionWord} ($effectiveDate) ในแอปแล้ว (รอซิงค์เข้า Google Sheet)"
                    _aiSnapForm.value = AiSnapFormState(
                        category = CategoryType.WORKOUT,
                        statusMessage = msg,
                        savePhotosToDevice = state.savePhotosToDevice,
                        multiScanMode = state.multiScanMode,
                        mergeStrategy = state.mergeStrategy,
                        scanQueue = state.scanQueue.map {
                            if (state.activeQueueItemId != null && it.id == state.activeQueueItemId) it.copy(status = ScanItemStatus.SAVED) else it
                        }
                    )
                    showSnackbar(msg)
                }
                CategoryType.BODYCOMP -> {
                    val incoming = buildBodyCompDraft(state, effectiveDate)
                    val existing = WatchTelemetryReconciler.findMatchingBodyComp(incoming, repository.getAllBodyCompOnce())
                    val merged = WatchTelemetryReconciler.mergeBodyComp(incoming, existing, state.mergeStrategy)
                    val savedId = repository.addBodyCompAndRecalculate(merged)
                    if (healthSyncDelegate.autoSyncGoogleHealth.value && merged.weightKg > 0.0) {
                        try { googleHealthSyncManager.syncWeight(application, merged.weightKg, effectiveDate) } catch (_: Exception) {}
                        if (healthSyncDelegate.huaweiHealthStatus.value.isAuthorized) {
                            try { huaweiHealthSyncManager.syncWeight(application, merged.weightKg, effectiveDate) } catch (_: Exception) {}
                        }
                    }
                    val synced = repository.syncBodyCompToGoogleSheet(webhookUrl, merged.copy(id = savedId))
                    val actionWord = if (existing != null) "รวมข้อมูลสรีระ" else "บันทึกข้อมูลสรีระ"
                    val msg = if (synced) "✅ ${actionWord} ($effectiveDate) และส่งเข้า Google Sheet แล้ว!"
                    else "💾 ${actionWord} ($effectiveDate) ในแอปแล้ว (รอซิงค์เข้า Google Sheet)"
                    _aiSnapForm.value = AiSnapFormState(
                        category = CategoryType.BODYCOMP,
                        statusMessage = msg,
                        savePhotosToDevice = state.savePhotosToDevice,
                        multiScanMode = state.multiScanMode,
                        mergeStrategy = state.mergeStrategy,
                        scanQueue = state.scanQueue.map {
                            if (state.activeQueueItemId != null && it.id == state.activeQueueItemId) it.copy(status = ScanItemStatus.SAVED) else it
                        }
                    )
                    showSnackbar(msg)
                }
                CategoryType.SLEEP -> {
                    val incoming = buildSleepDraft(state, effectiveDate)
                    val existing = WatchTelemetryReconciler.findMatchingSleep(incoming, repository.getAllSleepOnce())
                    val merged = WatchTelemetryReconciler.mergeSleep(incoming, existing, state.mergeStrategy)
                    val savedId = repository.addSleepAndRecalculate(merged)
                    val synced = repository.syncSleepToGoogleSheet(webhookUrl, merged.copy(id = savedId))
                    val actionWord = if (existing != null) "รวมข้อมูลการนอน" else "บันทึกข้อมูลการนอน"
                    val msg = if (synced) "✅ ${actionWord} ($effectiveDate) และส่งเข้า Google Sheet แล้ว!"
                    else "💾 ${actionWord} ($effectiveDate) ในแอปแล้ว (รอซิงค์เข้า Google Sheet)"
                    _aiSnapForm.value = AiSnapFormState(
                        category = CategoryType.SLEEP,
                        statusMessage = msg,
                        savePhotosToDevice = state.savePhotosToDevice,
                        multiScanMode = state.multiScanMode,
                        mergeStrategy = state.mergeStrategy,
                        scanQueue = state.scanQueue.map {
                            if (state.activeQueueItemId != null && it.id == state.activeQueueItemId) it.copy(status = ScanItemStatus.SAVED) else it
                        }
                    )
                    showSnackbar(msg)
                }
            }
            } finally {
                isSavingQueue = false
                _aiSnapForm.value = _aiSnapForm.value.copy(isSavingQueue = false)
            }
        }
    }
}
