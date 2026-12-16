package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.GymExerciseEntity
import com.example.ui.components.CrystalButton
import com.example.ui.components.CrystalCard
import com.example.ui.components.CrystalPill
import com.example.ui.components.CrystalProgressBar
import com.example.ui.components.CrystalSurfaceWell
import com.example.ui.theme.ChillaxRoundedDisplayFamily
import com.example.ui.theme.CrystalDivider
import com.example.ui.theme.CrystalGlassElevated
import com.example.ui.theme.CrystalGlassWell
import com.example.ui.theme.CrystalIce
import com.example.ui.theme.CrystalIceLight
import com.example.ui.theme.CrystalRimBottom
import com.example.ui.theme.CrystalRimTop
import com.example.ui.theme.CrystalViolet
import com.example.ui.theme.EmeraldMist
import com.example.ui.theme.GotoincOrange
import com.example.ui.theme.GotoincOrangeDark
import com.example.ui.theme.GotoincOrangeLight
import com.example.ui.theme.LanguageTogglePill
import com.example.ui.theme.OutfitBodyFamily
import com.example.ui.theme.SpecularBorder
import com.example.ui.theme.TextOnCrystal
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.ThemeTogglePill
import com.example.ui.theme.WarmChampagne
import com.example.ui.theme.tr

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GymPlanScreen(
    selectedDayCode: String,
    exercises: List<GymExerciseEntity>,
    onSelectDay: (String) -> Unit,
    onToggleExercise: (GymExerciseEntity) -> Unit,
    onUpdateSetCount: (GymExerciseEntity, Int) -> Unit,
    isSheetSyncing: Boolean = false,
    onSyncGoogleSheet: () -> Unit = {}
) {
    val days = listOf(
        Triple("P-01", tr("อา.", "SUN"), "P-01"),
        Triple("P-02", tr("จ.", "MON"), "P-02"),
        Triple("P-03", tr("อ.", "TUE"), "P-03"),
        Triple("P-04", tr("พ.", "WED"), "P-04"),
        Triple("P-05", tr("พฤ.", "THU"), "P-05"),
        Triple("P-06", tr("ศ.", "FRI"), "P-06"),
        Triple("P-07", tr("ส.", "SAT"), "P-07")
    )
    val sessionTitle = exercises.firstOrNull()?.sessionTitle
        ?: tr("ตารางฝึกซ้อมประจำวัน", "Daily Training Session")
    val doneCount = exercises.count { it.isCompleted }
    val totalSetsDone = exercises.sumOf { it.completedSets }
    val totalSetsTarget = exercises.sumOf { it.totalSets }.coerceAtLeast(1)
    val sessionProgress = if (exercises.isEmpty()) 0f else (totalSetsDone.toFloat() / totalSetsTarget.toFloat()).coerceIn(0f, 1f)
    var focusedExerciseId by remember(selectedDayCode, exercises.size) {
        mutableLongStateOf(exercises.firstOrNull { !it.isCompleted }?.id ?: exercises.firstOrNull()?.id ?: -1L)
    }
    val focusedExercise = exercises.firstOrNull { it.id == focusedExerciseId }
        ?: exercises.firstOrNull { !it.isCompleted }
        ?: exercises.firstOrNull()

    PullToRefreshBox(
        isRefreshing = isSheetSyncing,
        onRefresh = onSyncGoogleSheet,
        modifier = Modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("microcycle_screen"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 116.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Crystal Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = tr("MICROCYCLE 7 DAYS", "7-DAY MICROCYCLE"),
                            color = CrystalIce,
                            fontFamily = ChillaxRoundedDisplayFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            letterSpacing = 1.2.sp
                        )
                        Text(
                            text = tr("ตารางเวท & แก้เชิงกราน APT", "Strength & APT Reset"),
                            color = TextPrimary,
                            fontFamily = ChillaxRoundedDisplayFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 21.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = tr(
                                "ดึงจอลงเพื่อซิงค์จาก GYM_CHECKLIST",
                                "Pull down to sync from GYM_CHECKLIST"
                            ),
                            color = TextSecondary,
                            fontFamily = OutfitBodyFamily,
                            fontSize = 11.sp
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ThemeTogglePill()
                        LanguageTogglePill()
                    }
                }
            }

            // Sleek Crystal Day Selector Ribbon
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(days, key = { it.first }) { (code, dayShort, codeLabel) ->
                        val isSelected = code == selectedDayCode
                        val bgColor by animateColorAsState(
                            targetValue = if (isSelected) CrystalIce else CrystalGlassWell,
                            animationSpec = tween(220),
                            label = "day_pill_bg"
                        )
                        val shape = RoundedCornerShape(16.dp)
                        Column(
                            modifier = Modifier
                                .testTag("day_selector_$code")
                                .defaultMinSize(minWidth = 58.dp, minHeight = 56.dp)
                                .clip(shape)
                                .background(
                                    if (isSelected) {
                                        Brush.linearGradient(listOf(CrystalIceLight, CrystalIce))
                                    } else {
                                        Brush.verticalGradient(listOf(CrystalGlassElevated, bgColor))
                                    }
                                )
                                .border(
                                    width = 1.dp,
                                    brush = Brush.linearGradient(
                                        if (isSelected) {
                                            listOf(Color.White.copy(alpha = 0.7f), CrystalIceLight)
                                        } else {
                                            listOf(CrystalRimTop.copy(alpha = 0.3f), CrystalRimBottom)
                                        }
                                    ),
                                    shape = shape
                                )
                                .clickable { onSelectDay(code) }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = dayShort,
                                color = if (isSelected) TextOnCrystal else TextSecondary,
                                fontFamily = ChillaxRoundedDisplayFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = codeLabel,
                                color = if (isSelected) TextOnCrystal.copy(alpha = 0.85f) else TextTertiary,
                                fontFamily = OutfitBodyFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 10.sp
                            )
                        }
                    }
                }
            }

            // Gotoinc "FitFusion" Spotlight Exercise Card (Upper Studio Hero + 3-Col Stat Grid + "Go!" CTA)
            if (focusedExercise != null) {
                item {
                    val idx = (exercises.indexOfFirst { it.id == focusedExercise.id }.coerceAtLeast(0)) + 1
                    CrystalCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("gotoinc_exercise_spotlight_card"),
                        cornerRadius = 24.dp,
                        accentGlow = GotoincOrange
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(132.dp)
                                    .background(
                                        Brush.horizontalGradient(
                                            colors = listOf(
                                                Color(0xFF1A120E),
                                                GotoincOrangeDark,
                                                GotoincOrangeLight,
                                                Color(0xFF12262A)
                                            )
                                        )
                                    )
                            ) {
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    drawCircle(
                                        brush = Brush.radialGradient(
                                            colors = listOf(
                                                Color(0x66FFCC80),
                                                Color(0x22FF6B2C),
                                                Color.Transparent
                                            ),
                                            center = Offset(size.width * 0.48f, size.height * 0.45f),
                                            radius = size.width * 0.42f
                                        ),
                                        radius = size.width * 0.42f,
                                        center = Offset(size.width * 0.48f, size.height * 0.45f)
                                    )
                                    // Subtle cyan studio rim light on right edge matching Dribbble hero
                                    drawLine(
                                        color = Color(0xAA22D3EE),
                                        start = Offset(size.width - 2.dp.toPx(), 10.dp.toPx()),
                                        end = Offset(size.width - 2.dp.toPx(), size.height - 10.dp.toPx()),
                                        strokeWidth = 3.dp.toPx()
                                    )
                                }
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(50))
                                                .background(Color.Black.copy(alpha = 0.36f))
                                                .padding(horizontal = 10.dp, vertical = 4.dp)
                                        ) {
                                            Text(
                                                text = "$selectedDayCode • $doneCount/${exercises.size} ${tr("เสร็จแล้ว", "Done")}",
                                                color = Color.White,
                                                fontFamily = OutfitBodyFamily,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                        Box(
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(CircleShape)
                                                .background(Color.White.copy(alpha = 0.18f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.FitnessCenter,
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = sessionTitle,
                                        color = Color.White.copy(alpha = 0.92f),
                                        fontFamily = OutfitBodyFamily,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(
                                        text = "FitFusion. ${tr("ท่าที่", "Exercise")} $idx: ${focusedExercise.exerciseName}",
                                        color = TextPrimary,
                                        fontFamily = ChillaxRoundedDisplayFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 18.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${focusedExercise.setsReps}  •  ${tr("ทำแล้ว", "Done")} ${focusedExercise.completedSets}/${focusedExercise.totalSets} ${tr("เซ็ต", "sets")}",
                                        color = TextSecondary,
                                        fontFamily = OutfitBodyFamily,
                                        fontSize = 12.sp
                                    )
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    GotoincSpotlightStatTile(
                                        value = "${(focusedExercise.totalSets * 3).coerceAtLeast(10)} min",
                                        label = tr("เวลาฝึก", "Total Time"),
                                        modifier = Modifier.weight(1f)
                                    )
                                    GotoincSpotlightStatTile(
                                        value = if (focusedExercise.topWeightKg > 0) "${focusedExercise.topWeightKg.toInt()} kg" else "Bodyweight",
                                        label = tr("น้ำหนัก", "Top Load"),
                                        modifier = Modifier.weight(1f)
                                    )
                                    GotoincSpotlightStatTile(
                                        value = "RPE ${focusedExercise.targetRpe}",
                                        label = tr("ความหนัก", "Intensity"),
                                        modifier = Modifier.weight(1f)
                                    )
                                }

                                val allSetsDone = focusedExercise.completedSets >= focusedExercise.totalSets || focusedExercise.isCompleted
                                CrystalButton(
                                    text = if (allSetsDone) tr("ครบแล้ว ✓", "Completed ✓") else tr("ลุยเลย! (+1 เซ็ต)", "Go! (+1 Set)"),
                                    isPrimary = true,
                                    onClick = {
                                        if (allSetsDone) {
                                            if (!focusedExercise.isCompleted) onToggleExercise(focusedExercise)
                                        } else {
                                            val nextSets = focusedExercise.completedSets + 1
                                            onUpdateSetCount(focusedExercise, nextSets)
                                            if (nextSets >= focusedExercise.totalSets && !focusedExercise.isCompleted) {
                                                onToggleExercise(focusedExercise)
                                            }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    testTag = "gotoinc_exercise_go_button"
                                )
                            }
                        }
                    }
                }
            }

            // Session Hero Crystal Card
            item {
                CrystalCard(
                    modifier = Modifier.fillMaxWidth(),
                    accentGlow = if (doneCount == exercises.size && exercises.isNotEmpty()) EmeraldMist else CrystalIce
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                CrystalPill(text = selectedDayCode, accentColor = CrystalIce)
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = sessionTitle,
                                    color = TextPrimary,
                                    fontFamily = ChillaxRoundedDisplayFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp
                                )
                            }
                            CrystalPill(
                                text = tr(
                                    "เสร็จ $doneCount/${exercises.size} ท่า",
                                    "$doneCount/${exercises.size} Done"
                                ),
                                accentColor = if (doneCount == exercises.size && exercises.isNotEmpty()) EmeraldMist else WarmChampagne
                            )
                        }

                        if (exercises.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = tr("ความคืบหน้าเซ็ตทั้งหมด", "Total Set Volume"),
                                        color = TextSecondary,
                                        fontFamily = OutfitBodyFamily,
                                        fontSize = 11.sp
                                    )
                                    Text(
                                        text = "$totalSetsDone / $totalSetsTarget ${tr("เซ็ต", "sets")}",
                                        color = CrystalIceLight,
                                        fontFamily = ChillaxRoundedDisplayFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp
                                    )
                                }
                                CrystalProgressBar(
                                    progress = sessionProgress,
                                    accentColor = if (sessionProgress >= 1f) EmeraldMist else CrystalIce,
                                    height = 8.dp
                                )
                            }
                        }
                    }
                }
            }

            if (exercises.isEmpty()) {
                item {
                    CrystalCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("gym_empty_state_card"),
                        cornerRadius = 24.dp
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(CrystalIce.copy(alpha = 0.14f))
                                    .border(1.dp, CrystalIce.copy(alpha = 0.35f), RoundedCornerShape(16.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.FitnessCenter,
                                    contentDescription = null,
                                    tint = CrystalIceLight,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                            Text(
                                text = tr("วันพักฟื้น / ไม่มีตารางฝึก", "Rest Day / No Workout"),
                                color = TextPrimary,
                                fontFamily = ChillaxRoundedDisplayFamily,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = tr(
                                    "ไม่พบรายการฝึกสำหรับรหัส $selectedDayCode ลองเลือกวันอื่น (P-01 ถึง P-07) จากแถบด้านบน",
                                    "No exercises scheduled for $selectedDayCode. Select another day code (P-01 to P-07) above."
                                ),
                                color = TextSecondary,
                                fontFamily = OutfitBodyFamily,
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            } else {
                items(exercises, key = { it.id }) { ex ->
                    val setProgress = if (ex.totalSets > 0) (ex.completedSets.toFloat() / ex.totalSets.toFloat()).coerceIn(0f, 1f) else 0f
                    CrystalCard(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 22.dp,
                        accentGlow = if (ex.isCompleted) EmeraldMist else if (ex.id == focusedExercise?.id) GotoincOrange else null,
                        onClick = { focusedExerciseId = ex.id },
                        testTag = "exercise_card_${ex.id}"
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(
                                        text = ex.exerciseName,
                                        color = if (ex.isCompleted) EmeraldMist else TextPrimary,
                                        fontFamily = ChillaxRoundedDisplayFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        ExerciseSpecChip(ex.setsReps, CrystalIce)
                                        ExerciseSpecChip(if (ex.topWeightKg > 0) "PR ${ex.topWeightKg}kg" else "BW", WarmChampagne)
                                        ExerciseSpecChip("RPE ${ex.targetRpe}", CrystalViolet)
                                    }
                                    if (ex.notes.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(5.dp))
                                        Text(
                                            text = ex.notes,
                                            color = TextSecondary,
                                            fontFamily = OutfitBodyFamily,
                                            fontSize = 11.sp,
                                            lineHeight = 15.sp,
                                            maxLines = 3,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Checkbox(
                                    checked = ex.isCompleted,
                                    onCheckedChange = { onToggleExercise(ex) },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("exercise_checkbox_${ex.id}"),
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = EmeraldMist,
                                        checkmarkColor = TextOnCrystal,
                                        uncheckedColor = TextSecondary
                                    )
                                )
                            }

                            CrystalProgressBar(
                                progress = setProgress,
                                accentColor = if (ex.isCompleted) EmeraldMist else CrystalIce,
                                height = 6.dp
                            )

                            // Recessed Glass Stepper Controls
                            CrystalSurfaceWell(
                                modifier = Modifier.fillMaxWidth(),
                                cornerRadius = 14.dp
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (ex.isCompleted) {
                                            Icon(
                                                imageVector = Icons.Filled.CheckCircle,
                                                contentDescription = null,
                                                tint = EmeraldMist,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                        Text(
                                            text = tr(
                                                "เซ็ต: ${ex.completedSets}/${ex.totalSets}",
                                                "Sets: ${ex.completedSets}/${ex.totalSets}"
                                            ),
                                            color = if (ex.isCompleted) EmeraldMist else TextPrimary,
                                            fontFamily = ChillaxRoundedDisplayFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp
                                        )
                                    }

                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        IconButton(
                                            onClick = { onUpdateSetCount(ex, ex.completedSets - 1) },
                                            enabled = ex.completedSets > 0,
                                            modifier = Modifier
                                                .size(44.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(CrystalGlassElevated)
                                                .border(1.dp, CrystalDivider, RoundedCornerShape(12.dp))
                                                .testTag("exercise_minus_set_${ex.id}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Remove,
                                                contentDescription = tr("ลด 1 เซ็ต", "Remove 1 set"),
                                                tint = if (ex.completedSets > 0) CrystalIceLight else TextTertiary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }

                                        IconButton(
                                            onClick = { onUpdateSetCount(ex, ex.completedSets + 1) },
                                            enabled = ex.completedSets < ex.totalSets,
                                            modifier = Modifier
                                                .size(44.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(
                                                    if (ex.completedSets < ex.totalSets) EmeraldMist.copy(alpha = 0.18f)
                                                    else CrystalGlassElevated
                                                )
                                                .border(
                                                    1.dp,
                                                    if (ex.completedSets < ex.totalSets) EmeraldMist.copy(alpha = 0.45f)
                                                    else CrystalDivider,
                                                    RoundedCornerShape(12.dp)
                                                )
                                                .testTag("exercise_plus_set_${ex.id}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Add,
                                                contentDescription = tr("เพิ่ม 1 เซ็ต", "Add 1 set"),
                                                tint = if (ex.completedSets < ex.totalSets) EmeraldMist else TextTertiary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GotoincSpotlightStatTile(
    value: String,
    label: String,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(CrystalGlassElevated)
            .border(1.dp, SpecularBorder, shape)
            .padding(horizontal = 8.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val c = Offset(size.width / 2f, size.height / 2f)
            val r = (size.minDimension * 0.42f).coerceAtLeast(1f)
            val lineCol = TextTertiary.copy(alpha = 0.14f)
            drawCircle(color = lineCol, radius = r, center = c, style = Stroke(width = 1.dp.toPx()))
            drawCircle(color = lineCol, radius = r * 0.58f, center = c, style = Stroke(width = 1.dp.toPx()))
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = value,
                color = TextPrimary,
                fontFamily = ChillaxRoundedDisplayFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = label,
                color = TextSecondary,
                fontFamily = OutfitBodyFamily,
                fontSize = 10.sp,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ExerciseSpecChip(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = 0.12f))
            .border(0.75.dp, color.copy(alpha = 0.28f), RoundedCornerShape(8.dp))
            .padding(horizontal = 7.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            color = color,
            fontFamily = OutfitBodyFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 10.sp,
            maxLines = 1
        )
    }
}
