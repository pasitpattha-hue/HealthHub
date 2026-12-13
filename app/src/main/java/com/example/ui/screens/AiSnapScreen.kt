package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.File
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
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
    onReanalyzeTitle: () -> Unit = onAnalyze,
    onRecalculateMacros: () -> Unit = {},
    onCategoryChanged: (CategoryType) -> Unit,
    onFieldChanged: AiSnapFieldChangeCallback,
    onSaveAndSync: () -> Unit
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val listState = rememberLazyListState()
    var permissionDeniedNotice by remember { mutableStateOf<String?>(null) }
    var showAddMealDialog by remember { mutableStateOf(false) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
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

    fun decodeScaledBitmapFromUri(uri: Uri, maxDim: Int = 1024): Bitmap? {
        return try {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, boundsOpts)
            }
            var sampleSize = 1
            val maxSide = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
            if (maxSide > maxDim) {
                while ((maxSide / sampleSize) > maxDim) {
                    sampleSize *= 2
                }
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, decodeOpts)
            }
        } catch (_: Exception) {
            null
        }
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        if (success && uri != null) {
            val bmp = decodeScaledBitmapFromUri(uri)
            if (bmp != null) {
                onCategoryChanged(CategoryType.NUTRITION)
                onImageSelected(bmp)
            }
        }
    }

    val cameraLaunchErrorMsg = tr("ไม่สามารถเปิดกล้องได้ กรุณาลองใหม่", "Unable to launch camera.")
    val cameraPermRequiredMsg = tr(
        "กรุณาอนุญาตสิทธิ์กล้องเพื่อถ่ายรูปอาหาร",
        "Camera permission is required to capture food or workout telemetry."
    )

    fun launchCameraCapture() {
        try {
            val imgDir = File(context.cacheDir, "images").apply { mkdirs() }
            val photoFile = File.createTempFile("meal_snap_", ".jpg", imgDir)
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                photoFile
            )
            pendingCameraUri = uri
            takePictureLauncher.launch(uri)
        } catch (_: Exception) {
            permissionDeniedNotice = cameraLaunchErrorMsg
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            permissionDeniedNotice = null
            launchCameraCapture()
        } else {
            permissionDeniedNotice = cameraPermRequiredMsg
        }
    }

    fun openFoodCamera() {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            permissionDeniedNotice = null
            launchCameraCapture()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            val bmp = decodeScaledBitmapFromUri(uri)
            if (bmp != null) {
                onCategoryChanged(CategoryType.NUTRITION)
                onImageSelected(bmp)
            } else {
                onImageSelected(SampleTelemetryGenerators.generateSample(formState.category))
            }
        }
    }

    // Auto-scroll to review/edit form when AI finishes analyzing a captured photo
    var wasAnalyzing by remember { mutableStateOf(false) }
    LaunchedEffect(formState.isAnalyzing, formState.imageBitmap) {
        if (wasAnalyzing && !formState.isAnalyzing && formState.imageBitmap != null && formState.title.isNotBlank()) {
            listState.animateScrollToItem(index = 3)
        }
        wasAnalyzing = formState.isAnalyzing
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
        state = listState,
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
                        text = "GEMINI AI VISION LOGGER",
                        color = CrystalIce,
                        fontFamily = ChillaxRoundedDisplayFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        letterSpacing = 1.2.sp
                    )
                    Text(
                        text = tr("ถ่ายรูปอาหาร & กล้อง AI", "Food Camera & AI Scanner"),
                        color = TextPrimary,
                        fontFamily = ChillaxRoundedDisplayFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp
                    )
                    Text(
                        text = tr(
                            "ถ่ายรูปอาหาร → AI วิเคราะห์ให้ → แก้ไขชื่อ/สารอาหาร → กดบันทึก",
                            "Snap food → AI analyzes → Edit details → Save meal"
                        ),
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                }
                LanguageTogglePill()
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
                            text = tr("📸 ถ่ายรูปอาหาร", "Camera Snap"),
                            icon = Icons.Default.CameraAlt,
                            onClick = { openFoodCamera() },
                            modifier = Modifier.weight(1f),
                            testTag = "camera_snap_button"
                        )
                        CrystalButton(
                            text = tr("เลือกรูปภาพ", "Photo Gallery"),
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
                            text = tr("ตรวจสอบ & แก้ไขก่อนบันทึก", "REVIEW & EDIT BEFORE SAVING"),
                            color = CrystalIce,
                            fontFamily = ChillaxRoundedDisplayFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            letterSpacing = 0.5.sp
                        )
                        Text(
                            text = tr("แก้ชื่อ/แคลอรี่ได้ก่อนกดบันทึก", "Edit values prior to saving"),
                            color = TextSecondary,
                            fontSize = 10.sp
                        )
                    }

                    TelemetryField(
                        label = tr("ชื่ออาหาร / รายการ (แก้ชื่อเพื่อประมวลผลโภชนาการใหม่)", "Entry Title / Meal Name (Edit to re-evaluate macros)"),
                        value = formState.title,
                        onValueChange = {
                            onFieldChanged(it, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null)
                        },
                        testTag = "ai_title_input",
                        imeAction = ImeAction.Search,
                        onImeAction = {
                            focusManager.clearFocus()
                            onReanalyzeTitle()
                        }
                    )

                    if (formState.category == CategoryType.NUTRITION && (formState.title.isNotBlank() || formState.imageBitmap != null)) {
                        CrystalButton(
                            text = when {
                                formState.isAnalyzing -> tr(
                                    "⏳ กำลังประมวลผลโภชนาการใหม่ตามชื่อเมนู...",
                                    "⏳ Re-evaluating nutrition from title..."
                                )
                                formState.hasUnprocessedTitleChange -> tr(
                                    "✨ ประมวลผลโภชนาการใหม่ตามชื่อ '${formState.title.take(24)}'",
                                    "✨ Re-calculate Nutrition for '${formState.title.take(24)}'"
                                )
                                else -> tr(
                                    "🔄 ประมวลผลโภชนาการใหม่จากชื่อเมนูด้วย AI",
                                    "🔄 Re-evaluate Nutrition from Title with AI"
                                )
                            },
                            icon = if (formState.isAnalyzing) null else Icons.Default.AutoAwesome,
                            enabled = !formState.isAnalyzing,
                            isPrimary = formState.hasUnprocessedTitleChange,
                            onClick = {
                                focusManager.clearFocus()
                                onReanalyzeTitle()
                            },
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "reanalyze_title_nutrition_button"
                        )
                    }

                    when (formState.category) {
                        CategoryType.NUTRITION -> NutritionFormSection(formState, onRecalculateMacros, onFieldChanged)
                        CategoryType.WORKOUT -> WorkoutFormSection(formState, onFieldChanged)
                        CategoryType.BODYCOMP -> BodyCompFormSection(formState, onFieldChanged)
                        CategoryType.SLEEP -> SleepFormSection(formState, onFieldChanged)
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    CrystalButton(
                        text = if (formState.category == CategoryType.NUTRITION) {
                            tr("✅ ยืนยัน & บันทึกมื้ออาหาร", "✅ Confirm & Save Meal")
                        } else {
                            tr("💾 บันทึกข้อมูล & ซิงค์", "💾 Save to Room DB & Sync")
                        },
                        icon = Icons.Default.CloudUpload,
                        onClick = onSaveAndSync,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "save_and_sync_button"
                    )
                }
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
