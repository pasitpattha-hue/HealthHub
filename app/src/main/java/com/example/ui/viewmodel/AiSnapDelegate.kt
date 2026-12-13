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
import com.example.data.remote.FoodComponentMacro
import com.example.data.remote.GeminiService
import com.example.data.remote.GoogleAppsScriptService
import com.example.data.repository.HealthHubRepository
import com.example.domain.HealthTelemetryFormatter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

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
    val statusMessage: String? = null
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

    fun onImageSelected(bitmap: Bitmap) {
        titleDebounceJob?.cancel()
        _aiSnapForm.value = _aiSnapForm.value.copy(
            imageBitmap = bitmap,
            title = "",
            lastAnalyzedTitle = "",
            statusMessage = "📸 โหลดรูปภาพแล้ว! กำลังวิเคราะห์ด้วย Gemini AI..."
        )
        if (_aiSnapForm.value.category == CategoryType.NUTRITION) {
            captureMealPhotoAndEstimateWithGemini(bitmap)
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
        activeAnalysisJob = scope.launch {
            _aiSnapForm.value = _aiSnapForm.value.copy(
                imageBitmap = bitmap,
                category = CategoryType.NUTRITION,
                isAnalyzing = true,
                statusMessage = if (cleanHint.isNotBlank()) {
                    "🔄 กำลังประมวลผลโภชนาการใหม่ตามชื่อ '$cleanHint'..."
                } else {
                    "📸 กำลังส่งรูปอาหารไปยัง Gemini API เพื่อคำนวณแคลอรี่และสารอาหารหลักอัตโนมัติ..."
                }
            )
            val result = geminiService.estimateMealFromCameraPhoto(bitmap, cleanHint)
            result.onSuccess { est ->
                _aiSnapForm.value = HealthTelemetryFormatter.applyMealEstimateToForm(
                    current = _aiSnapForm.value,
                    est = est,
                    overrideTitle = cleanHint.takeIf { it.isNotBlank() },
                    statusMessage = "✅ Gemini คำนวณแมโครสำเร็จ: ${cleanHint.ifBlank { est.mealName }} (${est.calories} kcal • P:${est.proteinG.toInt()}g C:${est.carbsG.toInt()}g F:${est.fatG.toInt()}g)"
                )
            }.onFailure { err ->
                _aiSnapForm.value = _aiSnapForm.value.copy(
                    isAnalyzing = false,
                    statusMessage = "⚠️ ไม่สามารถประเมินรูปอาหารได้: ${err.message}"
                )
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
            _aiSnapForm.value = HealthTelemetryFormatter.applyMealEstimateToForm(
                current = _aiSnapForm.value,
                est = est,
                overrideTitle = titleToKeep,
                statusMessage = "✅ ประมวลผลโภชนาการใหม่แล้ว: $titleToKeep (${est.calories} kcal • P:${est.proteinG.toInt()}g C:${est.carbsG.toInt()}g F:${est.fatG.toInt()}g)"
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
                        statusMessage = msg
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
