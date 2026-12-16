package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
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
import com.example.ui.theme.SoftCoralRose
import com.example.ui.theme.SpecularBorder
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarmChampagne
import com.example.ui.viewmodel.AiSnapFormState

@Composable
internal fun NutritionFormSection(
    formState: AiSnapFormState,
    onRecalculateMacros: () -> Unit = {},
    onFieldChanged: AiSnapFieldChangeCallback
) {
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
                            text = "🤖 GEMINI 3.8 FLASH AUTO-MACRO ENGINE",
                            color = CrystalIce,
                            fontFamily = ChillaxRoundedDisplayFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            letterSpacing = 0.8.sp
                        )
                        Text(
                            text = "$cal kcal",
                            color = TextPrimary,
                            fontFamily = ChillaxRoundedDisplayFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 26.sp,
                            modifier = Modifier.testTag("ai_estimated_calories_readout")
                        )
                        Text(
                            text = "4P (${calcSummary.proteinKcal}) + 4C (${calcSummary.carbsKcal}) + 9F (${calcSummary.fatKcal}) = ${calcSummary.totalKcalFromMacros} kcal",
                            color = TextSecondary,
                            fontSize = 10.sp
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
                        Box(modifier = Modifier.weight(proteinPct.toFloat().coerceAtLeast(1f)).fillMaxSize().background(EmeraldMist))
                    }
                    if (carbsPct > 0) {
                        Box(modifier = Modifier.weight(carbsPct.toFloat().coerceAtLeast(1f)).fillMaxSize().background(CrystalIce))
                    }
                    if (fatPct > 0) {
                        Box(modifier = Modifier.weight(fatPct.toFloat().coerceAtLeast(1f)).fillMaxSize().background(WarmChampagne))
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(text = "🥩 โปรตีน ${pGrams.toInt()}g ($proteinPct%)", color = EmeraldMist, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                    Text(text = "🍚 คาร์บ ${cGrams.toInt()}g ($carbsPct%)", color = CrystalIce, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                    Text(text = "🥑 ไขมัน ${fGrams.toInt()}g ($fatPct%)", color = WarmChampagne, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "🧂 โซเดียม: $naMg mg • 🌾 ไฟเบอร์: ${fiberGrams.toInt()}g (Net C: ${calcSummary.netCarbsG.toInt()}g)",
                        color = if (naMg > 800) SoftCoralRose else TextSecondary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "🍬 น้ำตาล: ${sugarGrams.toInt()}g • 🔥 TEF +$tef",
                        color = TextSecondary,
                        fontSize = 10.sp
                    )
                }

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
                            text = "🍽️ สัดส่วนสารอาหารรายองค์ประกอบในจาน (Itemized Macro Calculation):",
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
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }
                } else if (formState.detectedIngredients.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(text = "🔍 วัตถุดิบที่ Gemini ตรวจพบในจาน:", color = CrystalIce, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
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
                label = "Calories (kcal)",
                value = formState.calories,
                onValueChange = { onFieldChanged(null, it, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null) },
                modifier = Modifier.weight(1f),
                testTag = "ai_calories_input"
            )
            TelemetryField(
                label = "Protein (g)",
                value = formState.protein,
                onValueChange = { onFieldChanged(null, null, it, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null) },
                modifier = Modifier.weight(1f),
                testTag = "ai_protein_input"
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TelemetryField(
                label = "Carbs (g)",
                value = formState.carbs,
                onValueChange = { onFieldChanged(null, null, null, it, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null) },
                modifier = Modifier.weight(1f),
                testTag = "ai_carbs_input"
            )
            TelemetryField(
                label = "Fat (g)",
                value = formState.fat,
                onValueChange = { onFieldChanged(null, null, null, null, it, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null) },
                modifier = Modifier.weight(1f),
                testTag = "ai_fat_input"
            )
            TelemetryField(
                label = "Sodium (mg)",
                value = formState.sodium,
                onValueChange = { onFieldChanged(null, null, null, null, null, it, null, null, null, null, null, null, null, null, null, null, null, null, null, null) },
                modifier = Modifier.weight(1f),
                testTag = "ai_sodium_input"
            )
        }

        CrystalButton(
            text = "🔄 คำนวณแคลอรี่อัตโนมัติจากแมโคร (4P + 4C + 9F = ${calcSummary.totalKcalFromMacros} kcal)",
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
                .background(Color(0x1810B981))
                .border(1.dp, Color(0x3510B981), RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = "⚡ GAS v4.0 TEF Engine Impact:", color = EmeraldMist, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
                Text(text = "+$tef kcal TEF (10% thermic burn)", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 11.sp)
            }
        }
    }
}

@Composable
internal fun WorkoutFormSection(
    formState: AiSnapFormState,
    onFieldChanged: AiSnapFieldChangeCallback
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TelemetryField(
                label = "Workout Type",
                value = formState.workoutType,
                onValueChange = { onFieldChanged(null, null, null, null, null, null, it, null, null, null, null, null, null, null, null, null, null, null, null, null) },
                modifier = Modifier.weight(1.2f),
                testTag = "ai_workout_type_input"
            )
            TelemetryField(
                label = "Distance (km)",
                value = formState.distanceKm,
                onValueChange = { onFieldChanged(null, null, null, null, null, null, null, it, null, null, null, null, null, null, null, null, null, null, null, null) },
                modifier = Modifier.weight(1f),
                testTag = "ai_distance_input"
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TelemetryField(
                label = "Duration (min)",
                value = formState.durationMin,
                onValueChange = { onFieldChanged(null, null, null, null, null, null, null, null, it, null, null, null, null, null, null, null, null, null, null, null) },
                modifier = Modifier.weight(1f),
                testTag = "ai_duration_input"
            )
            TelemetryField(
                label = "Active Burn (kcal)",
                value = formState.activeBurnKcal,
                onValueChange = { onFieldChanged(null, null, null, null, null, null, null, null, null, it, null, null, null, null, null, null, null, null, null, null) },
                modifier = Modifier.weight(1f),
                testTag = "ai_burn_input"
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TelemetryField(
                label = "Avg HR (bpm)",
                value = formState.avgHr,
                onValueChange = { onFieldChanged(null, null, null, null, null, null, null, null, null, null, it, null, null, null, null, null, null, null, null, null) },
                modifier = Modifier.weight(1f),
                testTag = "ai_avg_hr_input"
            )
            TelemetryField(
                label = "Elevation D+ (m)",
                value = formState.elevationDPlus,
                onValueChange = { onFieldChanged(null, null, null, null, null, null, null, null, null, null, null, it, null, null, null, null, null, null, null, null) },
                modifier = Modifier.weight(1f),
                testTag = "ai_elevation_input"
            )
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
                    .background(Color(0x180284C7))
                    .border(1.dp, Color(0x350284C7), RoundedCornerShape(12.dp))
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
    onFieldChanged: AiSnapFieldChangeCallback
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TelemetryField(
                label = "Source Device (Huawei / Visbody)",
                value = formState.sourceDevice,
                onValueChange = { onFieldChanged(null, null, null, null, null, null, null, null, null, null, null, null, it, null, null, null, null, null, null, null) },
                modifier = Modifier.weight(1.2f),
                testTag = "ai_source_device_input"
            )
            TelemetryField(
                label = "Weight (kg)",
                value = formState.weightKg,
                onValueChange = { onFieldChanged(null, null, null, null, null, null, null, null, null, null, null, null, null, it, null, null, null, null, null, null) },
                modifier = Modifier.weight(1f),
                testTag = "ai_weight_input"
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TelemetryField(
                label = "Body Fat (%)",
                value = formState.bodyFatPct,
                onValueChange = { onFieldChanged(null, null, null, null, null, null, null, null, null, null, null, null, null, null, it, null, null, null, null, null) },
                modifier = Modifier.weight(1f),
                testTag = "ai_bf_input"
            )
            TelemetryField(
                label = "SMM (kg)",
                value = formState.smmKg,
                onValueChange = { onFieldChanged(null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, it, null, null, null, null) },
                modifier = Modifier.weight(1f),
                testTag = "ai_smm_input"
            )
            TelemetryField(
                label = "APT Pelvis (cm)",
                value = formState.aptCm,
                onValueChange = { onFieldChanged(null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, it, null, null, null) },
                modifier = Modifier.weight(1f),
                testTag = "ai_apt_input"
            )
        }

        val apt = formState.aptCm.toDoubleOrNull() ?: 0.0
        if (apt > 10.0) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0x25F43F5E))
                    .border(1.dp, Color(0x45F43F5E), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "⚠️ Anterior Pelvic Tilt ($apt cm) is above 10.0cm threshold. Core/glute stabilization recommended in Microcycle gym plan.",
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
    onFieldChanged: AiSnapFieldChangeCallback
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TelemetryField(
                label = "Sleep Duration (hrs)",
                value = formState.sleepDurationHours,
                onValueChange = { onFieldChanged(null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, it, null, null) },
                modifier = Modifier.weight(1f),
                testTag = "ai_sleep_dur_input"
            )
            TelemetryField(
                label = "Sleep Score (1-100)",
                value = formState.sleepScore,
                onValueChange = { onFieldChanged(null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, it, null) },
                modifier = Modifier.weight(1f),
                testTag = "ai_sleep_score_input"
            )
            TelemetryField(
                label = "HRV (ms)",
                value = formState.sleepHrvMs,
                onValueChange = { onFieldChanged(null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, it) },
                modifier = Modifier.weight(1f),
                testTag = "ai_hrv_input"
            )
        }

        val hrv = formState.sleepHrvMs.toIntOrNull() ?: 0
        if (hrv > 0) {
            val isHighRecovery = hrv >= 75
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isHighRecovery) Color(0x1810B981) else Color(0x18F59E0B))
                    .border(1.dp, if (isHighRecovery) Color(0x3510B981) else Color(0x35F59E0B), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text(
                    text = if (isHighRecovery)
                        "⚡ Parasympathetic Recovery: Optimal ($hrv ms HRV). Body is ready for high intensity training."
                    else "💤 Moderate Recovery ($hrv ms HRV). Prioritize Zone 2 endurance or mobility work today.",
                    color = if (isHighRecovery) EmeraldMist else WarmChampagne,
                    fontSize = 11.sp,
                    lineHeight = 15.sp
                )
            }
        }
    }
}
