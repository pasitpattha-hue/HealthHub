package com.example.ui.viewmodel

import android.app.Application
import android.graphics.Bitmap
import com.example.data.health.GoogleHealthSyncManager
import com.example.data.health.HuaweiHealthSyncManager
import com.example.data.health.HuaweiSyncResult
import com.example.data.local.BodyCompEntity
import com.example.data.local.MealEntity
import com.example.data.local.SleepEntity
import com.example.data.local.WorkoutEntity
import com.example.data.model.CategoryType
import com.example.data.remote.FoodComponentMacro
import com.example.data.remote.GeminiService
import com.example.data.repository.HealthHubRepository
import com.example.domain.HealthTelemetryFormatter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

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

/**
 * Encapsulates Gemini Vision / AI Snap form state, image analysis, macro recalculation,
 * and persisting extracted nutrition, workout, body composition, or sleep telemetry.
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

    fun onImageSelected(bitmap: Bitmap) {
        _aiSnapForm.value = _aiSnapForm.value.copy(
            imageBitmap = bitmap,
            statusMessage = "📸 โหลดรูปภาพแล้ว! กดปุ่มวิเคราะห์ด้วย Gemini 3.5 Flash เพื่อประเมินแคลอรี่และสารอาหาร"
        )
        if (_aiSnapForm.value.category == CategoryType.NUTRITION) {
            captureMealPhotoAndEstimateWithGemini(bitmap)
        }
    }

    fun captureMealPhotoAndEstimateWithGemini(bitmap: Bitmap, mealHint: String = "") {
        scope.launch {
            _aiSnapForm.value = _aiSnapForm.value.copy(
                imageBitmap = bitmap,
                category = CategoryType.NUTRITION,
                isAnalyzing = true,
                statusMessage = "📸 กำลังส่งรูปอาหารไปยัง Gemini API เพื่อคำนวณแคลอรี่และสารอาหารหลักอัตโนมัติ..."
            )
            val result = geminiService.estimateMealFromCameraPhoto(bitmap, mealHint)
            result.onSuccess { est ->
                _aiSnapForm.value = HealthTelemetryFormatter.applyMealEstimateToForm(
                    current = _aiSnapForm.value,
                    est = est,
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

    fun analyzeAndAutoLogMealFromCamera(bitmap: Bitmap, mealHint: String = "") {
        val date = selectedDateProvider()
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
                healthSyncDelegate.syncSingleMealIfEnabled(meal.copy(id = insertedId))
                showSnackbar("📸 Gemini บันทึก '${est.mealName}' (${est.calories} kcal • P:${est.proteinG.toInt()}g C:${est.carbsG.toInt()}g F:${est.fatG.toInt()}g) เรียบร้อย!")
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
        scope.launch {
            _aiSnapForm.value = _aiSnapForm.value.copy(
                isAnalyzing = true,
                statusMessage = "✨ Gemini 3.5 Flash analyzing visual telemetry..."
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
        val state = _aiSnapForm.value
        val date = selectedDateProvider()
        val webhookUrl = gasWebhookUrlProvider()
        scope.launch {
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
                    healthSyncDelegate.syncSingleMealIfEnabled(savedMeal)
                    repository.syncMealToGoogleSheet(webhookUrl, savedMeal)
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
                    if (healthSyncDelegate.autoSyncGoogleHealth.value && weightKg > 0.0) {
                        try { googleHealthSyncManager.syncWeight(application, weightKg, date) } catch (_: Exception) {}
                        if (healthSyncDelegate.huaweiHealthStatus.value.isAuthorized) {
                            try { huaweiHealthSyncManager.syncWeight(application, weightKg, date) } catch (_: Exception) {}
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
                webhookUrl = webhookUrl,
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
}
