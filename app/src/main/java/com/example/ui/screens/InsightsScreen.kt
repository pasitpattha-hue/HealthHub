package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.BodyCompEntity
import com.example.data.local.SleepEntity
import com.example.data.local.WorkoutEntity
import com.example.data.health.DriveActivityFile
import com.example.data.model.DailySummary
import com.example.data.remote.StravaActivityItem
import com.example.domain.curve.ActivityDateGrouping
import com.example.domain.curve.CurveMatching
import com.example.ui.theme.TextOnCrystal
import com.example.ui.viewmodel.WorkoutCurveUiState
import com.example.ui.components.CrystalButton
import com.example.ui.components.CrystalPill
import com.example.ui.components.CrystalSectionHeader
import com.example.ui.components.CrystalSurfaceWell
import com.example.ui.theme.ChillaxRoundedDisplayFamily
import com.example.ui.theme.CrystalDivider
import com.example.ui.theme.CrystalIce
import com.example.ui.theme.CrystalIceLight
import com.example.ui.theme.CrystalViolet
import com.example.ui.theme.EmeraldMist
import com.example.ui.theme.OutfitBodyFamily
import com.example.ui.theme.SoftCoralRose
import com.example.ui.theme.TextOnCrystal
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.WarmChampagne
import com.example.ui.theme.tr
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 3-Tab Crystal Performance & Recovery Lab exposing all internal datasets:
 * - Tab 0: Running, Trail & Workout Biomechanics (Distance, D+, Cadence, GCT, Active Burn)
 * - Tab 1: Multi-Device Body Composition & 3D Pelvis APT (Visbody, Evolt 360, Huawei Scale)
 * - Tab 2: Sleep Architecture & HRV Recovery (Score, HRV, Deep Sleep %, Avg Sleep HR)
 */
@Composable
fun InsightsScreen(
    dailySummaries: List<DailySummary>,
    workouts: List<WorkoutEntity>,
    bodyComps: List<BodyCompEntity>,
    sleepRecords: List<SleepEntity>,
    onCopyContext: () -> Unit,
    curveState: WorkoutCurveUiState = WorkoutCurveUiState(),
    onSyncCurve: () -> Unit = {},
    onSelectCurveFile: (DriveActivityFile) -> Unit = {},
    onReanalyzeCurve: () -> Unit = {},
    onSyncStrava: () -> Unit = {},
    onSelectStravaActivity: (StravaActivityItem) -> Unit = {},
    onPickLocalCurveUri: (android.net.Uri, String?) -> Unit = { _, _ -> }
) {
    var activeLabTab by remember { mutableIntStateOf(0) }
    val recent7 = dailySummaries.take(7)
    val avgIntake = if (recent7.isNotEmpty()) recent7.map { it.intakeKcal }.average().roundToInt() else 0
    val avgNet = if (recent7.isNotEmpty()) recent7.map { it.netBalance }.average().roundToInt() else 0
    val avgProtein = if (recent7.isNotEmpty()) recent7.map { it.proteinG }.average().roundToInt() else 0

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 7-Day Executive Telemetry Pulse
        if (recent7.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                InsightMiniStat(
                    label = tr("เฉลี่ยรับเข้า", "7D Avg In"),
                    value = "$avgIntake",
                    unit = "kcal",
                    accentColor = CrystalIce,
                    modifier = Modifier.weight(1f)
                )
                InsightMiniStat(
                    label = tr("สุทธิเฉลี่ย", "7D Avg Net"),
                    value = if (avgNet > 0) "+$avgNet" else "$avgNet",
                    unit = "kcal",
                    accentColor = if (avgNet <= 0) EmeraldMist else SoftCoralRose,
                    modifier = Modifier.weight(1f)
                )
                InsightMiniStat(
                    label = tr("โปรตีนเฉลี่ย", "7D Protein"),
                    value = "${avgProtein}g",
                    unit = "/120g",
                    accentColor = if (avgProtein >= 120) EmeraldMist else WarmChampagne,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // 3-Tab Crystal Lab Switcher
        val tabs = listOf(
            tr("วิ่ง & ซ้อม (${workouts.size})", "Runs (${workouts.size})"),
            tr("สรีระ 3D (${bodyComps.size})", "Body (${bodyComps.size})"),
            tr("นอน & HRV (${sleepRecords.size})", "Sleep (${sleepRecords.size})")
        )
        CrystalSurfaceWell(modifier = Modifier.fillMaxWidth(), cornerRadius = 14.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                tabs.forEachIndexed { idx, label ->
                    val isSelected = activeLabTab == idx
                    val bg by animateColorAsState(
                        targetValue = if (isSelected) CrystalIce else Color.Transparent,
                        animationSpec = tween(200),
                        label = "insight_tab_bg"
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(bg)
                            .clickable { activeLabTab = idx }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            color = if (isSelected) TextOnCrystal else TextSecondary,
                            fontFamily = ChillaxRoundedDisplayFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        AnimatedContent(
            targetState = activeLabTab,
            transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(150)) },
            label = "insights_lab_content"
        ) { tab ->
            when (tab) {
                0 -> WorkoutBiomechanicsTab(
                    workouts = workouts,
                    curveState = curveState,
                    onSyncCurve = onSyncCurve,
                    onSelectCurveFile = onSelectCurveFile,
                    onReanalyzeCurve = onReanalyzeCurve,
                    onSyncStrava = onSyncStrava,
                    onSelectStravaActivity = onSelectStravaActivity,
                    onPickLocalCurveUri = onPickLocalCurveUri
                )
                1 -> BodyCompPostureTab(bodyComps = bodyComps)
                else -> SleepRecoveryTab(sleepRecords = sleepRecords)
            }
        }

        Spacer(modifier = Modifier.height(2.dp))

        CrystalButton(
            text = tr("คัดลอกบริบท 14 วันส่งให้ Gemini", "Copy 14-Day Context for Gemini"),
            icon = Icons.Default.ContentCopy,
            onClick = onCopyContext,
            modifier = Modifier.fillMaxWidth(),
            testTag = "copy_14day_context_button"
        )
    }
}

@Composable
private fun WorkoutBiomechanicsTab(
    workouts: List<WorkoutEntity>,
    curveState: WorkoutCurveUiState,
    onSyncCurve: () -> Unit,
    onSelectCurveFile: (DriveActivityFile) -> Unit,
    onReanalyzeCurve: () -> Unit,
    onSyncStrava: () -> Unit,
    onSelectStravaActivity: (StravaActivityItem) -> Unit,
    onPickLocalCurveUri: (android.net.Uri, String?) -> Unit
) {
    val availableDates = remember(workouts, curveState.files, curveState.stravaActivities) {
        ActivityDateGrouping.buildAvailableDates(workouts, curveState.files, curveState.stravaActivities)
    }
    var selectedDateIso by remember(availableDates) {
        mutableStateOf<String?>(availableDates.firstOrNull()?.dateIso)
    }
    val visibleWorkouts = remember(workouts, selectedDateIso) {
        val target = selectedDateIso
        if (target == null) workouts else workouts.filter {
            ActivityDateGrouping.normalizeWorkoutDateIso(it.date) == target
        }
    }
    val totalKm = workouts.sumOf { it.distanceKm }
    val totalElev = workouts.sumOf { it.elevationDPlus }
    val totalBurn = workouts.sumOf { it.activeBurnKcal }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        CrystalSectionHeader(
            title = tr("วิ่งเทรล & ชีวกลศาสตร์", "Trail & Running Biomechanics"),
            icon = Icons.AutoMirrored.Filled.DirectionsRun,
            accentColor = EmeraldMist
        )

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            InsightMiniStat(
                label = tr("ระยะสะสม", "Total Dist"),
                value = String.format(Locale.US, "%.1f", totalKm),
                unit = "km",
                accentColor = CrystalIceLight,
                modifier = Modifier.weight(1f)
            )
            InsightMiniStat(
                label = tr("ความชัน D+", "Elev Gain"),
                value = "+$totalElev",
                unit = "m",
                accentColor = EmeraldMist,
                modifier = Modifier.weight(1f)
            )
            InsightMiniStat(
                label = tr("เผาผลาญ", "Active Burn"),
                value = "$totalBurn",
                unit = "kcal",
                accentColor = WarmChampagne,
                modifier = Modifier.weight(1f)
            )
        }

        if (availableDates.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = tr("เลือกวันที่ดูกิจกรรม", "Select date for activities"),
                    color = TextSecondary,
                    fontFamily = ChillaxRoundedDisplayFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item(key = "all_dates") {
                        val isAll = selectedDateIso == null
                        Box(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (isAll) CrystalIce else CrystalDivider.copy(alpha = 0.45f))
                                .border(1.dp, if (isAll) CrystalIce else CrystalDivider, RoundedCornerShape(14.dp))
                                .clickable { selectedDateIso = null }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = tr("ทั้งหมด (${workouts.size})", "All (${workouts.size})"),
                                color = if (isAll) TextOnCrystal else TextSecondary,
                                fontFamily = ChillaxRoundedDisplayFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                    }
                    items(availableDates.take(14), key = { it.dateIso }) { d ->
                        val isSelected = selectedDateIso == d.dateIso
                        Box(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (isSelected) CrystalIce else CrystalDivider.copy(alpha = 0.45f))
                                .border(1.dp, if (isSelected) CrystalIce else CrystalDivider, RoundedCornerShape(14.dp))
                                .clickable { selectedDateIso = d.dateIso }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${d.shortLabel} (${d.totalCount})",
                                color = if (isSelected) TextOnCrystal else TextSecondary,
                                fontFamily = ChillaxRoundedDisplayFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        }

        WorkoutCurveLabCard(
            state = curveState,
            onSync = onSyncCurve,
            onSelectFile = onSelectCurveFile,
            onReanalyze = onReanalyzeCurve,
            onSyncStrava = onSyncStrava,
            onSelectStravaActivity = onSelectStravaActivity,
            onPickLocalUri = onPickLocalCurveUri,
            selectedDateIso = selectedDateIso,
            onSelectDateIso = { selectedDateIso = it }
        )

        CrystalSurfaceWell(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val activeIso = selectedDateIso
                Text(
                    text = if (activeIso != null) {
                        tr("กิจกรรมวันที่ $activeIso (${visibleWorkouts.size})", "Activities on $activeIso (${visibleWorkouts.size})")
                    } else {
                        tr("ประวัติกิจกรรมทั้งหมด (${visibleWorkouts.size})", "All logged activities (${visibleWorkouts.size})")
                    },
                    color = TextPrimary,
                    fontFamily = ChillaxRoundedDisplayFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
                if (visibleWorkouts.isEmpty()) {
                    Text(
                        text = if (activeIso != null) {
                            tr("ไม่พบบันทึกกิจกรรมในชีตของวันที่เลือก", "No logged workouts in Sheet for this date")
                        } else {
                            tr("ยังไม่มีบันทึกการออกกำลังกาย", "No workouts logged yet")
                        },
                        color = TextTertiary,
                        fontFamily = OutfitBodyFamily,
                        fontSize = 12.sp
                    )
                } else {
                    visibleWorkouts.take(12).forEach { w ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${w.date} • ${w.title}",
                                    color = TextPrimary,
                                    fontFamily = ChillaxRoundedDisplayFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    val curve = curveState.summary
                                    if (curve != null && CurveMatching.matchesWorkout(curve.session.startIso, curve.session.distM, w.date, w.distanceKm)) {
                                        CrystalPill(text = tr("มีกราฟ", "Curve"), accentColor = CrystalIceLight)
                                    }
                                    CrystalPill(text = "${w.activeBurnKcal} kcal", accentColor = EmeraldMist)
                                }
                            }
                            val metrics = buildList {
                                if (w.distanceKm > 0) add(String.format(Locale.US, "%.2f km", w.distanceKm))
                                if (w.durationMin > 0) add("${w.durationMin}m")
                                if (w.elevationDPlus > 0) add("D+${w.elevationDPlus}m")
                                if (w.avgHr > 0) add("HR ${w.avgHr}")
                                if (w.cadence > 0) add("${w.cadence} spm")
                                if (w.gctMs > 0) add("GCT ${w.gctMs}ms")
                            }.joinToString(" • ")
                            if (metrics.isNotBlank()) {
                                Text(
                                    text = metrics,
                                    color = TextSecondary,
                                    fontFamily = OutfitBodyFamily,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BodyCompPostureTab(bodyComps: List<BodyCompEntity>) {
    val latest = bodyComps.firstOrNull()
    val earliest = bodyComps.lastOrNull()
    val aptDelta = if (latest != null && earliest != null && latest.aptCm > 0 && earliest.aptCm > 0) {
        latest.aptCm - earliest.aptCm
    } else null

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        CrystalSectionHeader(
            title = tr("สรีระ 3D & มุมเชิงกราน APT", "Body Comp 3D & Pelvis APT"),
            icon = Icons.Filled.MonitorWeight,
            accentColor = CrystalIce,
            trailing = {
                if (aptDelta != null) {
                    val sign = if (aptDelta > 0) "+" else ""
                    CrystalPill(
                        text = "APT $sign${String.format(Locale.US, "%.1f", aptDelta)}cm",
                        accentColor = if (aptDelta <= 0) EmeraldMist else WarmChampagne
                    )
                }
            }
        )

        CrystalSurfaceWell(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (bodyComps.isEmpty()) {
                    Text(
                        text = tr("ยังไม่มีบันทึกองค์ประกอบร่างกาย", "No body composition scans logged yet"),
                        color = TextTertiary,
                        fontFamily = OutfitBodyFamily,
                        fontSize = 12.sp
                    )
                } else {
                    bodyComps.take(10).forEach { bc ->
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${bc.date} • ${bc.sourceDevice}",
                                    color = TextSecondary,
                                    fontFamily = OutfitBodyFamily,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                CrystalPill(text = "${bc.weightKg} kg", accentColor = CrystalIceLight)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                CrystalPill(text = "BF ${bc.bodyFatPct}%", accentColor = WarmChampagne)
                                CrystalPill(text = "SMM ${bc.smmKg}kg", accentColor = EmeraldMist)
                                CrystalPill(text = "APT ${bc.aptCm}cm", accentColor = CrystalViolet)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SleepRecoveryTab(sleepRecords: List<SleepEntity>) {
    val recent7 = sleepRecords.take(7)
    val avgScore = if (recent7.isNotEmpty()) recent7.map { it.sleepScore }.average().roundToInt() else 0
    val avgHrv = if (recent7.isNotEmpty()) recent7.map { it.avgHrvMs }.average().roundToInt() else 0
    val avgDeep = if (recent7.isNotEmpty()) recent7.map { it.deepSleepPct }.average().roundToInt() else 0

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        CrystalSectionHeader(
            title = tr("การนอนหลับ & ระบบประสาท HRV", "Sleep Architecture & HRV"),
            icon = Icons.Filled.NightsStay,
            accentColor = CrystalViolet
        )

        if (recent7.isNotEmpty()) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                InsightMiniStat(
                    label = tr("Score เฉลี่ย", "Avg Score"),
                    value = "$avgScore",
                    unit = "/100",
                    accentColor = CrystalViolet,
                    modifier = Modifier.weight(1f)
                )
                InsightMiniStat(
                    label = tr("HRV เฉลี่ย", "Avg HRV"),
                    value = "$avgHrv",
                    unit = "ms",
                    accentColor = CrystalIceLight,
                    modifier = Modifier.weight(1f)
                )
                InsightMiniStat(
                    label = tr("หลับลึก", "Deep %"),
                    value = "$avgDeep%",
                    unit = "avg",
                    accentColor = EmeraldMist,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        CrystalSurfaceWell(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (sleepRecords.isEmpty()) {
                    Text(
                        text = tr("ยังไม่มีบันทึกการนอน", "No sleep records logged yet"),
                        color = TextTertiary,
                        fontFamily = OutfitBodyFamily,
                        fontSize = 12.sp
                    )
                } else {
                    sleepRecords.take(12).forEach { s ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "${s.date} • ${String.format(Locale.US, "%.1f", s.durationHours)}h",
                                    color = TextPrimary,
                                    fontFamily = ChillaxRoundedDisplayFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp
                                )
                                Text(
                                    text = "Deep ${s.deepSleepPct}% • HR ${s.avgHr} bpm",
                                    color = TextSecondary,
                                    fontFamily = OutfitBodyFamily,
                                    fontSize = 10.sp
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                CrystalPill(text = "S ${s.sleepScore}", accentColor = CrystalViolet)
                                CrystalPill(text = "${s.avgHrvMs}ms", accentColor = CrystalIceLight)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InsightMiniStat(
    label: String,
    value: String,
    unit: String,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    CrystalSurfaceWell(
        modifier = modifier,
        cornerRadius = 16.dp,
        accentColor = accentColor
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.Start
        ) {
            Text(
                text = label,
                color = TextSecondary,
                fontFamily = OutfitBodyFamily,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                color = accentColor,
                fontFamily = ChillaxRoundedDisplayFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                maxLines = 1
            )
            Text(
                text = unit,
                color = TextTertiary,
                fontFamily = OutfitBodyFamily,
                fontSize = 10.sp,
                maxLines = 1
            )
        }
    }
}
