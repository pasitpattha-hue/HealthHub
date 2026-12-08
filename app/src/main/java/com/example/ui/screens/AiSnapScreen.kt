package com.example.ui.screens

import android.Manifest
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.MealEntity
import com.example.data.model.CategoryType
import com.example.data.model.DailySummary
import com.example.ui.components.AddCustomMealDialog
import com.example.ui.components.CrystalButton
import com.example.ui.components.CrystalCard
import com.example.ui.components.SwipeableDailyMealsCarousel
import com.example.ui.components.WeeklyMacronutrientChart
import com.example.ui.theme.ChillaxRoundedDisplayFamily
import com.example.ui.theme.CrystalIce
import com.example.ui.theme.LanguageTogglePill
import com.example.ui.theme.SoftCoralRose
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.tr
import com.example.ui.viewmodel.AiSnapFormState

@Composable
fun AiSnapScreen(
    formState: AiSnapFormState,
    dailySummaries: List<DailySummary> = emptyList(),
    todayMeals: List<MealEntity> = emptyList(),
    allMeals: List<MealEntity> = emptyList(),
    selectedDate: String? = null,
    onSelectDate: (String) -> Unit = {},
    onAddMeal: (name: String, calories: Int, protein: Double, carbs: Double, fat: Double, sodium: Int, mealType: String) -> Unit = { _, _, _, _, _, _, _ -> },
    onDeleteMeal: (Long) -> Unit = {},
    onImageSelected: (Bitmap) -> Unit,
    onClearImage: () -> Unit = {},
    onLoadPreset: (CategoryType, Bitmap) -> Unit = { _, _ -> },
    onAnalyze: () -> Unit,
    onRecalculateMacros: () -> Unit = {},
    onCategoryChanged: (CategoryType) -> Unit,
    onFieldChanged: AiSnapFieldChangeCallback,
    onSaveAndSync: () -> Unit
) {
    val context = LocalContext.current
    var permissionDeniedNotice by remember { mutableStateOf<String?>(null) }
    var showAddMealDialog by remember { mutableStateOf(false) }
    val activeDate = selectedDate ?: dailySummaries.firstOrNull()?.date ?: "2026-10-23"

    if (showAddMealDialog) {
        AddCustomMealDialog(
            selectedDate = activeDate,
            onDismiss = { showAddMealDialog = false },
            onSaveMeal = { name, cal, p, c, f, na, type ->
                onAddMeal(name, cal, p, c, f, na, type)
            }
        )
    }

    val cameraPreviewLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bmp ->
        if (bmp != null) onImageSelected(bmp)
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            permissionDeniedNotice = null
            cameraPreviewLauncher.launch(null)
        } else {
            permissionDeniedNotice = "Camera permission is required to capture food or workout telemetry."
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    val bmp = BitmapFactory.decodeStream(stream)
                    if (bmp != null) onImageSelected(bmp)
                }
            } catch (_: Exception) {
                onImageSelected(SampleTelemetryGenerators.generateSample(formState.category))
            }
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "scan_laser")
    val laserOffset by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "laser_y"
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("ai_logger_screen"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "GEMINI 3.8 VISION LOGGER",
                        color = CrystalIce,
                        fontFamily = ChillaxRoundedDisplayFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        letterSpacing = 1.2.sp
                    )
                    Text(
                        text = tr("เพิ่มอาหาร & กล้อง AI", "Add Meal & AI Scanner"),
                        color = TextPrimary,
                        fontFamily = ChillaxRoundedDisplayFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp
                    )
                    Text(
                        text = tr(
                            "กรอกเอง • เพิ่มเมนูด่วน • หรือถ่ายภาพวิเคราะห์มาโครอัตโนมัติ",
                            "Manual log, 1-tap quick meals, or Gemini AI camera analysis"
                        ),
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                }
                LanguageTogglePill()
            }
        }

        item {
            AiSnapQuickMealsCard(
                activeDate = activeDate,
                todayMealsCount = todayMeals.size,
                onOpenCustomMealDialog = { showAddMealDialog = true },
                onAddMeal = onAddMeal
            )
        }

        if (todayMeals.isNotEmpty()) {
            item {
                CrystalCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 22.dp) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = tr(
                                "📋 รายการอาหารที่บันทึกแล้ว (${todayMeals.size} มื้อ • รวม ${todayMeals.sumOf { it.calories }} kcal)",
                                "📋 Logged Meals (${todayMeals.size} items • ${todayMeals.sumOf { it.calories }} kcal)"
                            ),
                            color = CrystalIce,
                            fontFamily = ChillaxRoundedDisplayFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                        SwipeableDailyMealsCarousel(meals = todayMeals, onDeleteMeal = onDeleteMeal)
                    }
                }
            }
        }

        item {
            CrystalCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CrystalButton(
                            text = "Camera Snap",
                            icon = Icons.Default.CameraAlt,
                            onClick = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
                            modifier = Modifier.weight(1f),
                            testTag = "camera_snap_button"
                        )
                        CrystalButton(
                            text = "Photo Gallery",
                            icon = Icons.Default.PhotoLibrary,
                            isPrimary = false,
                            onClick = {
                                photoPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            modifier = Modifier.weight(1f),
                            testTag = "photo_picker_button"
                        )
                    }

                    if (permissionDeniedNotice != null) {
                        Text(text = "⚠️ $permissionDeniedNotice", color = SoftCoralRose, fontSize = 11.sp)
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0x200284C7))
                            .border(1.dp, Color(0x350284C7), RoundedCornerShape(16.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "🍽️ ตัวอย่างภาพถ่ายจานอาหาร & เทเลเมทรี (แตะเพื่อส่งให้ Gemini ประเมินทันที):",
                            color = CrystalIce,
                            fontFamily = ChillaxRoundedDisplayFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            PresetPill("🥗 Salmon Bowl", { onLoadPreset(CategoryType.NUTRITION, SampleTelemetryGenerators.generateNutritionSample()) }, Modifier.weight(1f), "preset_food_btn")
                            PresetPill("🍗 ข้าวมันไก่ต้มลีน", { onLoadPreset(CategoryType.NUTRITION, SampleTelemetryGenerators.generateThaiChickenRiceSample()) }, Modifier.weight(1f), "preset_chicken_rice_btn")
                            PresetPill("🍳 กะเพราอกไก่", { onLoadPreset(CategoryType.NUTRITION, SampleTelemetryGenerators.generateThaiKapraoChickenSample()) }, Modifier.weight(1f), "preset_kaprao_btn")
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            PresetPill("🏃 Huawei Run", { onLoadPreset(CategoryType.WORKOUT, SampleTelemetryGenerators.generateWorkoutSample()) }, Modifier.weight(1f), "preset_run_btn")
                            PresetPill("⚖️ Visbody 3D", { onLoadPreset(CategoryType.BODYCOMP, SampleTelemetryGenerators.generateBodyCompSample()) }, Modifier.weight(1f), "preset_visbody_btn")
                            PresetPill("😴 Sleep TruSleep", { onLoadPreset(CategoryType.SLEEP, SampleTelemetryGenerators.generateSleepSample()) }, Modifier.weight(1f), "preset_sleep_btn")
                        }
                    }
                }
            }
        }

        item {
            AiSnapViewfinderCard(
                formState = formState,
                laserOffset = laserOffset,
                onClearImage = onClearImage,
                onLoadPreset = onLoadPreset,
                onAnalyze = onAnalyze
            )
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "CLASSIFICATION DOMAIN",
                    color = TextSecondary,
                    fontFamily = ChillaxRoundedDisplayFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    letterSpacing = 1.sp
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CategoryType.entries.forEach { cat ->
                        CategoryChip(
                            category = cat,
                            isSelected = formState.category == cat,
                            onClick = { onCategoryChanged(cat) },
                            modifier = Modifier.weight(1f),
                            testTag = "cat_btn_${cat.name.lowercase()}"
                        )
                    }
                }
            }
        }

        item {
            CrystalCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "PARSED TELEMETRY ATTRIBUTES",
                            color = CrystalIce,
                            fontFamily = ChillaxRoundedDisplayFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            letterSpacing = 0.5.sp
                        )
                        Text(text = "Edit values prior to saving", color = TextSecondary, fontSize = 10.sp)
                    }

                    TelemetryField(
                        label = "Entry Title / Meal / Workout Name",
                        value = formState.title,
                        onValueChange = {
                            onFieldChanged(it, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null)
                        },
                        testTag = "ai_title_input"
                    )

                    when (formState.category) {
                        CategoryType.NUTRITION -> NutritionFormSection(formState, onRecalculateMacros, onFieldChanged)
                        CategoryType.WORKOUT -> WorkoutFormSection(formState, onFieldChanged)
                        CategoryType.BODYCOMP -> BodyCompFormSection(formState, onFieldChanged)
                        CategoryType.SLEEP -> SleepFormSection(formState, onFieldChanged)
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    CrystalButton(
                        text = "💾 Save to Room DB & Sync GAS v4.0",
                        icon = Icons.Default.CloudUpload,
                        onClick = onSaveAndSync,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "save_and_sync_button"
                    )
                }
            }
        }

        if (formState.category == CategoryType.NUTRITION && dailySummaries.isNotEmpty()) {
            item {
                WeeklyMacronutrientChart(
                    summaries = dailySummaries,
                    allMeals = allMeals,
                    selectedDate = selectedDate,
                    onSelectDate = onSelectDate
                )
            }
        }
    }
}
