package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.remote.GeminiService
import com.example.ui.components.CrystalButton
import com.example.ui.components.CrystalPill
import com.example.ui.theme.ChillaxRoundedDisplayFamily
import com.example.ui.theme.ClaySurfaceBottom
import com.example.ui.theme.CrystalGlassWell
import com.example.ui.theme.CrystalIce
import com.example.ui.theme.EmeraldMist
import com.example.ui.theme.MacroCarbs
import com.example.ui.theme.MacroFat
import com.example.ui.theme.MacroProtein
import com.example.ui.theme.SoftCoralRose
import com.example.ui.theme.SpecularBorder
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarmChampagne
import com.example.ui.theme.tr
import com.example.ui.viewmodel.AiSnapFormState

@Composable
private fun AdvancedDetailsToggle(
    label: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    testTag: String = "ai_form_advanced_toggle"
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(CrystalGlassWell)
            .border(1.dp, SpecularBorder, RoundedCornerShape(12.dp))
            .clickable(onClick = onToggle)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag(testTag),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = TextSecondary,
            fontFamily = ChillaxRoundedDisplayFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp
        )
        Icon(
            imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
            contentDescription = null,
            tint = TextSecondary,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
internal fun NutritionFormSection(
    formState: AiSnapFormState,
    onRecalculateMacros: () -> Unit = {},
    onFieldChanged: AiSnapFieldChangeCallback,
    activeGeminiModel: String = GeminiService.DEFAULT_GEMINI_MODEL
) {
    var showAdvanced by remember { mutableStateOf(false) }
    val cal = formState.calories.toIntOrNull() ?: 0
    val pGrams = formState.protein.toDoubleOrNull() ?: 0.0
    val cGrams = formState.carbs.toDoubleOrNull() ?: 0.0
    val fGrams = formState.fat.toDoubleOrNull() ?: 0.0
    val naMg = formState.sodium.toIntOrNull() ?: 0
    val sugarGrams = formState.sugar.toDoubleOrNull() ?: 0.0
    val fiberGrams = formState.fiber.toDoubleOrNull() ?: 0.0

    val calcSummary = GeminiService.calculateMacronutrientMetrics(
        proteinG = pGrams,
        carbsG = cGrams,
        fatG = fGrams,
        fiberG = fiberGrams,
        sodiumMg = naMg,
        declaredCalories = cal
    )
    val proteinPct = calcSummary.proteinCaloriePct
    val carbsPct = calcSummary.carbsCaloriePct
    val fatPct = calcSummary.fatCaloriePct
    val tef = calcSummary.tefKcal

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (cal > 0) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ai_macro_estimation_card")
                    .clip(RoundedCornerShape(16.dp))
                    .background(ClaySurfaceBottom.copy(alpha = 0.85f))
                    .border(1.dp, CrystalIce.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = tr("🤖 AI สรุปโภชนาการให้แล้ว", "🤖 AI Nutrition Summary"),
                            color = CrystalIce,
                            fontFamily = ChillaxRoundedDisplayFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp
                        )
                        Text(
                            text = "$cal kcal",
                            color = TextPrimary,
                            fontFamily = ChillaxRoundedDisplayFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 26.sp,
                            modifier = Modifier.testTag("ai_estimated_calories_readout")
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        CrystalPill(
                            text = formState.macroQualityGrade.ifBlank { calcSummary.macroQualityGrade },
                            accentColor = EmeraldMist
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "AI ${formState.confidencePct}% • ~${formState.portionGrams.ifBlank { "350" }}g • ${formState.mealType}",
                            color = TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(RoundedCornerShape(50))
                        .background(CrystalGlassWell)
                ) {
                    if (proteinPct > 0) {
                        Box(modifier = Modifier.weight(proteinPct.toFloat().coerceAtLeast(1f)).fillMaxSize().background(MacroProtein))
                    }
                    if (carbsPct > 0) {
                        Box(modifier = Modifier.weight(carbsPct.toFloat().coerceAtLeast(1f)).fillMaxSize().background(MacroCarbs))
                    }
                    if (fatPct > 0) {
                        Box(modifier = Modifier.weight(fatPct.toFloat().coerceAtLeast(1f)).fillMaxSize().background(MacroFat))
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = tr("โปรตีน ${pGrams.toInt()}g ($proteinPct%)", "P ${pGrams.toInt()}g ($proteinPct%)"),
                        color = MacroProtein, fontWeight = FontWeight.Bold, fontSize = 11.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = tr("คาร์บ ${cGrams.toInt()}g ($carbsPct%)", "C ${cGrams.toInt()}g ($carbsPct%)"),
                        color = MacroCarbs, fontWeight = FontWeight.Bold, fontSize = 11.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = tr("ไขมัน ${fGrams.toInt()}g ($fatPct%)", "F ${fGrams.toInt()}g ($fatPct%)"),
                        color = MacroFat, fontWeight = FontWeight.Bold, fontSize = 11.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                    )
                }

                Text(
                    text = tr(
                        "โซเดียม $naMg mg • ใยอาหาร ${fiberGrams.toInt()}g • น้ำตาล ${sugarGrams.toInt()}g",
                        "Sodium $naMg mg • Fiber ${fiberGrams.toInt()}g • Sugar ${sugarGrams.toInt()}g"
                    ),
                    color = if (naMg > 800) SoftCoralRose else TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )

                if (formState.itemizedMacros.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ai_itemized_macros_list")
                            .clip(RoundedCornerShape(12.dp))
                            .background(CrystalGlassWell)
                            .border(1.dp, SpecularBorder.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = tr("🍽️ แยกส่วนประกอบในจานนี้", "🍽️ Breakdown in this dish"),
                            color = CrystalIce,
                            fontFamily = ChillaxRoundedDisplayFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp
                        )
                        formState.itemizedMacros.forEach { comp ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(text = "• ${comp.name} (${comp.portionGrams}g)", color = TextPrimary, fontSize = 11.sp, modifier = Modifier.weight(1f))
                                Text(
                                    text = "${comp.calories} kcal | P:${comp.proteinG.toInt()}g C:${comp.carbsG.toInt()}g F:${comp.fatG.toInt()}g",
                                    color = EmeraldMist,
                                    fontFamily = ChillaxRoundedDisplayFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                } else if (formState.detectedIngredients.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(text = tr("🔍 วัตถุดิบที่เจอในจาน", "🔍 Detected ingredients"), color = CrystalIce, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
                        formState.detectedIngredients.forEach { ingredient ->
                            Text(text = "• $ingredient", color = TextPrimary, fontSize = 11.sp)
                        }
                    }
                }

                if (formState.coachRecommendation.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(EmeraldMist.copy(alpha = 0.14f))
                            .border(1.dp, EmeraldMist.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = "💡 คำแนะนำโค้ช: ${formState.coachRecommendation}",
                            color = TextPrimary,
                            fontSize = 11.sp,
                            lineHeight = 15.sp
                        )
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TelemetryField(
                label = tr("แคลอรี่ (kcal)", "Calories (kcal)"),
                value = formState.calories,
                onValueChange = { onFieldChanged(null, it, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null) },
                modifier = Modifier.weight(1f),
                keyboardType = KeyboardType.Number,
                testTag = "ai_calories_input"
            )
            TelemetryField(
                label = "Protein (g)",
                value = formState.protein,
                onValueChange = { onFieldChanged(null, null, it, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null) },
                modifier = Modifier.weight(1f),
                keyboardType = KeyboardType.Decimal,
                testTag = "ai_protein_input"
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TelemetryField(
                label = "Carbs (g)",
                value = formState.carbs,
                onValueChange = { onFieldChanged(null, null, null, it, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null) },
                modifier = Modifier.weight(1f),
                keyboardType = KeyboardType.Decimal,
                testTag = "ai_carbs_input"
            )
            TelemetryField(
                label = "Fat (g)",
                value = formState.fat,
                onValueChange = { onFieldChanged(null, null, null, null, it, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null) },
                modifier = Modifier.weight(1f),
                keyboardType = KeyboardType.Decimal,
                testTag = "ai_fat_input"
            )
        }

        AdvancedDetailsToggle(
            label = tr("รายละเอียดขั้นสูง (โซเดียม / คำนวณ kcal)", "Advanced (Sodium & Recalc)"),
            expanded = showAdvanced,
            onToggle = { showAdvanced = !showAdvanced }
        )

        AnimatedVisibility(visible = showAdvanced) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TelemetryField(
                    label = tr("โซเดียม (mg)", "Sodium (mg)"),
                    value = formState.sodium,
                    onValueChange = { onFieldChanged(null, null, null, null, null, it, null, null, null, null, null, null, null, null, null, null, null, null, null, null) },
                    modifier = Modifier.fillMaxWidth(),
                    keyboardType = KeyboardType.Number,
                    testTag = "ai_sodium_input"
                )
                Text(
                    text = tr(
                        "คิดจากสารอาหาร: โปรตีน + คาร์บ + ไขมัน = ${calcSummary.totalKcalFromMacros} kcal • Net Carbs ${calcSummary.netCarbsG.toInt()}g",
                        "From macros (4P + 4C + 9F) = ${calcSummary.totalKcalFromMacros} kcal • Net Carbs ${calcSummary.netCarbsG.toInt()}g"
                    ),
                    color = TextSecondary,
                    fontSize = 11.sp
                )
                CrystalButton(
                    text = tr(
                        "อัปเดต kcal จากตัวเลขที่แก้ (${calcSummary.totalKcalFromMacros} kcal)",
                        "Update kcal (${calcSummary.totalKcalFromMacros} kcal)"
                    ),
                    icon = Icons.Default.AutoAwesome,
                    isPrimary = false,
                    onClick = onRecalculateMacros,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "recalculate_macro_kcal_button"
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(EmeraldMist.copy(alpha = 0.12f))
                        .border(1.dp, EmeraldMist.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = tr("พลังงานที่ใช้ย่อยมื้อนี้ (โดยประมาณ):", "Est. digestion burn:"),
                            color = EmeraldMist,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp
                        )
                        Text(text = "+$tef kcal", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

@Composable
internal fun WorkoutFormSection(
    formState: AiSnapFormState,
    onFieldChanged: AiSnapFieldChangeCallback,
    onExtraChanged: (AiSnapExtraPatch) -> Unit = {}
) {
    val hasAdvanced = formState.elevationDPlus.isNotBlank() || formState.cadence.isNotBlank() || formState.gctMs.isNotBlank()
    var showAdvanced by remember { mutableStateOf(hasAdvanced) }
    LaunchedEffect(hasAdvanced) { if (hasAdvanced) showAdvanced = true }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TelemetryField(
                label = tr("ประเภทกีฬา", "Workout Type"),
                value = formState.workoutType,
                onValueChange = { onFieldChanged(null, null, null, null, null, null, it, null, null, null, null, null, null, null, null, null, null, null, null, null) },
                modifier = Modifier.weight(1.2f),
                testTag = "ai_workout_type_input"
            )
            TelemetryField(
                label = tr("ระยะทาง (กม.)", "Distance (km)"),
                value = formState.distanceKm,
                onValueChange = { onFieldChanged(null, null, null, null, null, null, null, it, null, null, null, null, null, null, null, null, null, null, null, null) },
                modifier = Modifier.weight(1f),
                keyboardType = KeyboardType.Decimal,
                testTag = "ai_distance_input"
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TelemetryField(
                label = tr("เวลา (นาที)", "Duration (min)"),
                value = formState.durationMin,
                onValueChange = { onFieldChanged(null, null, null, null, null, null, null, null, it, null, null, null, null, null, null, null, null, null, null, null) },
                modifier = Modifier.weight(1f),
                keyboardType = KeyboardType.Number,
                testTag = "ai_duration_input"
            )
            TelemetryField(
                label = tr("เผาผลาญ (kcal)", "Active Burn (kcal)"),
                value = formState.activeBurnKcal,
                onValueChange = { onFieldChanged(null, null, null, null, null, null, null, null, null, it, null, null, null, null, null, null, null, null, null, null) },
                modifier = Modifier.weight(1f),
                keyboardType = KeyboardType.Number,
                testTag = "ai_burn_input"
            )
        }
        TelemetryField(
            label = tr("HR เฉลี่ย (bpm)", "Avg HR (bpm)"),
            value = formState.avgHr,
            onValueChange = { onFieldChanged(null, null, null, null, null, null, null, null, null, null, it, null, null, null, null, null, null, null, null, null) },
            modifier = Modifier.fillMaxWidth(),
            keyboardType = KeyboardType.Number,
            testTag = "ai_avg_hr_input"
        )

        AdvancedDetailsToggle(
            label = tr("รายละเอียดการวิ่งขั้นสูง (ความชัน / รอบขา)", "Advanced Running Metrics"),
            expanded = showAdvanced,
            onToggle = { showAdvanced = !showAdvanced }
        )

        AnimatedVisibility(visible = showAdvanced) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TelemetryField(
                    label = tr("ความสูงสะสม / D+ (ม.)", "Elevation D+ (m)"),
                    value = formState.elevationDPlus,
                    onValueChange = { onFieldChanged(null, null, null, null, null, null, null, null, null, null, null, it, null, null, null, null, null, null, null, null) },
                    modifier = Modifier.fillMaxWidth(),
                    keyboardType = KeyboardType.Number,
                    testTag = "ai_elevation_input"
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TelemetryField(
                        label = tr("รอบขา (ก้าว/นาที)", "Cadence (spm)"),
                        value = formState.cadence,
                        onValueChange = { onExtraChanged(AiSnapExtraPatch(cadence = it)) },
                        modifier = Modifier.weight(1f),
                        keyboardType = KeyboardType.Number,
                        testTag = "ai_cadence_input"
                    )
                    TelemetryField(
                        label = tr("เวลาแตะพื้น / GCT (ms)", "GCT (ms)"),
                        value = formState.gctMs,
                        onValueChange = { onExtraChanged(AiSnapExtraPatch(gctMs = it)) },
                        modifier = Modifier.weight(1f),
                        keyboardType = KeyboardType.Number,
                        testTag = "ai_gct_input"
                    )
                }
            }
        }

        val dist = formState.distanceKm.toDoubleOrNull() ?: 0.0
        val dur = formState.durationMin.toIntOrNull() ?: 0
        if (dist > 0.0 && dur > 0) {
            val paceMinPerKm = dur / dist
            val paceM = paceMinPerKm.toInt()
            val paceS = ((paceMinPerKm - paceM) * 60).toInt()
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(CrystalIce.copy(alpha = 0.12f))
                    .border(1.dp, CrystalIce.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(text = "🏃 Running Cadence / Pace:", color = CrystalIce, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
                    Text(text = "Est. Pace: $paceM'${paceS.toString().padStart(2, '0')}\" /km", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
internal fun BodyCompFormSection(
    formState: AiSnapFormState,
    onFieldChanged: AiSnapFieldChangeCallback,
    onExtraChanged: (AiSnapExtraPatch) -> Unit = {}
) {
    val hasAdvanced = formState.smmKg.isNotBlank() || formState.waterPct.isNotBlank() ||
        formState.aptCm.isNotBlank() || formState.visceralFat.isNotBlank()
    var showAdvanced by remember { mutableStateOf(hasAdvanced) }
    LaunchedEffect(hasAdvanced) { if (hasAdvanced) showAdvanced = true }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TelemetryField(
                label = tr("น้ำหนัก (กก.)", "Weight (kg)"),
                value = formState.weightKg,
                onValueChange = { onFieldChanged(null, null, null, null, null, null, null, null, null, null, null, null, null, it, null, null, null, null, null, null) },
                modifier = Modifier.weight(1f),
                keyboardType = KeyboardType.Decimal,
                testTag = "ai_weight_input"
            )
            TelemetryField(
                label = tr("ไขมันร่างกาย (%)", "Body Fat (%)"),
                value = formState.bodyFatPct,
                onValueChange = { onFieldChanged(null, null, null, null, null, null, null, null, null, null, null, null, null, null, it, null, null, null, null, null) },
                modifier = Modifier.weight(1f),
                keyboardType = KeyboardType.Decimal,
                testTag = "ai_bf_input"
            )
        }

        AdvancedDetailsToggle(
            label = tr("รายละเอียดขั้นสูงจากเครื่องชั่ง", "Advanced Scale Metrics"),
            expanded = showAdvanced,
            onToggle = { showAdvanced = !showAdvanced }
        )

        AnimatedVisibility(visible = showAdvanced) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = tr("ไม่จำเป็นต้องกรอกทุกช่อง ใส่เฉพาะค่าที่เครื่องชั่งวัดได้", "Optional — fill only metrics your scale measures"),
                    color = TextSecondary,
                    fontSize = 11.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TelemetryField(
                        label = tr("ชื่อเครื่องชั่ง", "Source Device"),
                        value = formState.sourceDevice,
                        onValueChange = { onFieldChanged(null, null, null, null, null, null, null, null, null, null, null, null, it, null, null, null, null, null, null, null) },
                        modifier = Modifier.weight(1f),
                        testTag = "ai_source_device_input"
                    )
                    TelemetryField(
                        label = tr("มวลกล้ามเนื้อ (กก.)", "SMM (kg)"),
                        value = formState.smmKg,
                        onValueChange = { onFieldChanged(null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, it, null, null, null, null) },
                        modifier = Modifier.weight(1f),
                        keyboardType = KeyboardType.Decimal,
                        testTag = "ai_smm_input"
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TelemetryField(
                        label = tr("น้ำในร่างกาย (%)", "Water (%)"),
                        value = formState.waterPct,
                        onValueChange = { onExtraChanged(AiSnapExtraPatch(waterPct = it)) },
                        modifier = Modifier.weight(1f),
                        keyboardType = KeyboardType.Decimal,
                        testTag = "ai_water_pct_input"
                    )
                    TelemetryField(
                        label = tr("ไขมันในช่องท้อง", "Visceral Fat"),
                        value = formState.visceralFat,
                        onValueChange = { onExtraChanged(AiSnapExtraPatch(visceralFat = it)) },
                        modifier = Modifier.weight(1f),
                        keyboardType = KeyboardType.Number,
                        testTag = "ai_visceral_fat_input"
                    )
                }
                TelemetryField(
                    label = tr("มุมเชิงกราน / APT (ซม.)", "Pelvic Tilt / APT (cm)"),
                    value = formState.aptCm,
                    onValueChange = { onFieldChanged(null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, it, null, null, null) },
                    modifier = Modifier.fillMaxWidth(),
                    keyboardType = KeyboardType.Decimal,
                    testTag = "ai_apt_input"
                )
            }
        }

        val apt = formState.aptCm.toDoubleOrNull() ?: 0.0
        if (apt > 10.0) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SoftCoralRose.copy(alpha = 0.12f))
                    .border(1.dp, SoftCoralRose.copy(alpha = 0.40f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text(
                    text = tr(
                        "⚠️ แนวหลังล่างแอ่นกว่าปกติ ($apt ซม.) ลองเน้นท่าบริหารแกนกลางลำตัวและสะโพกเพิ่ม",
                        "⚠️ Pelvic tilt ($apt cm) is above 10.0 cm — try extra core & glute stability work."
                    ),
                    color = SoftCoralRose,
                    fontSize = 11.sp,
                    lineHeight = 15.sp
                )
            }
        }
    }
}

@Composable
internal fun SleepFormSection(
    formState: AiSnapFormState,
    onFieldChanged: AiSnapFieldChangeCallback,
    onExtraChanged: (AiSnapExtraPatch) -> Unit = {}
) {
    val hasAdvanced = formState.sleepHrvMs.isNotBlank() || formState.deepSleepPct.isNotBlank() || formState.avgSleepHr.isNotBlank()
    var showAdvanced by remember { mutableStateOf(hasAdvanced) }
    LaunchedEffect(hasAdvanced) { if (hasAdvanced) showAdvanced = true }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TelemetryField(
                label = tr("ชั่วโมงนอน (ชม.)", "Sleep (hrs)"),
                value = formState.sleepDurationHours,
                onValueChange = { onFieldChanged(null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, it, null, null) },
                modifier = Modifier.weight(1f),
                keyboardType = KeyboardType.Decimal,
                testTag = "ai_sleep_dur_input"
            )
            TelemetryField(
                label = tr("คะแนนการนอน (1-100)", "Score (1-100)"),
                value = formState.sleepScore,
                onValueChange = { onFieldChanged(null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, it, null) },
                modifier = Modifier.weight(1f),
                keyboardType = KeyboardType.Number,
                testTag = "ai_sleep_score_input"
            )
        }

        AdvancedDetailsToggle(
            label = tr("รายละเอียดการนอนขั้นสูง (HRV / หลับลึก)", "Advanced Sleep Metrics"),
            expanded = showAdvanced,
            onToggle = { showAdvanced = !showAdvanced }
        )

        AnimatedVisibility(visible = showAdvanced) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TelemetryField(
                        label = "HRV (ms)",
                        value = formState.sleepHrvMs,
                        onValueChange = { onFieldChanged(null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, it) },
                        modifier = Modifier.weight(1f),
                        keyboardType = KeyboardType.Number,
                        testTag = "ai_hrv_input"
                    )
                    TelemetryField(
                        label = tr("หลับลึก (%)", "Deep (%)"),
                        value = formState.deepSleepPct,
                        onValueChange = { onExtraChanged(AiSnapExtraPatch(deepSleepPct = it)) },
                        modifier = Modifier.weight(1f),
                        keyboardType = KeyboardType.Number,
                        testTag = "ai_deep_sleep_input"
                    )
                }
                TelemetryField(
                    label = tr("HR เฉลี่ยตอนนอน (bpm)", "Avg Sleep HR (bpm)"),
                    value = formState.avgSleepHr,
                    onValueChange = { onExtraChanged(AiSnapExtraPatch(avgSleepHr = it)) },
                    modifier = Modifier.fillMaxWidth(),
                    keyboardType = KeyboardType.Number,
                    testTag = "ai_avg_sleep_hr_input"
                )
            }
        }

        val hrv = formState.sleepHrvMs.toIntOrNull() ?: 0
        if (hrv > 0) {
            val isHighRecovery = hrv >= 75
            val recColor = if (isHighRecovery) EmeraldMist else WarmChampagne
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(recColor.copy(alpha = 0.12f))
                    .border(1.dp, recColor.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text(
                    text = if (isHighRecovery)
                        tr("⚡ ร่างกายฟื้นตัวดีมาก พร้อมออกกำลังกายหนักได้ (HRV $hrv ms)", "⚡ Great recovery — ready for a strong workout (HRV $hrv ms)")
                    else
                        tr("💤 ฟื้นตัวปานกลาง วันนี้เน้นเดินเร็ว ยืดเหยียด หรือออกเบาๆ (HRV $hrv ms)", "💤 Moderate recovery — stick to light cardio or mobility (HRV $hrv ms)"),
                    color = if (isHighRecovery) EmeraldMist else WarmChampagne,
                    fontSize = 11.sp,
                    lineHeight = 15.sp
                )
            }
        }
    }
}
