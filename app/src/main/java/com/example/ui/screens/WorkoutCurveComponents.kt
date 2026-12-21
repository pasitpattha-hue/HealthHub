package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoGraph
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Sync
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.health.ChartPoint
import com.example.data.health.CurveCritique
import com.example.data.health.CurveSummary
import com.example.data.health.DriveActivityFile
import com.example.data.health.MetricStatus
import com.example.data.health.TerrainBucket
import com.example.data.remote.StravaActivityItem
import com.example.domain.curve.ActivityCategory
import com.example.domain.curve.ActivityDateGrouping
import com.example.domain.curve.ConcurrentMetricsContext
import com.example.ui.components.CrystalButton
import com.example.ui.components.CrystalCard
import com.example.ui.components.CrystalPill
import com.example.ui.components.CrystalSectionHeader
import com.example.ui.components.CrystalSurfaceWell
import com.example.ui.theme.ChillaxRoundedDisplayFamily
import com.example.ui.theme.CrystalDivider
import com.example.ui.theme.CrystalIce
import com.example.ui.theme.CrystalTeal
import com.example.ui.theme.CrystalViolet
import com.example.ui.theme.EmeraldMist
import com.example.ui.theme.OutfitBodyFamily
import com.example.ui.theme.SoftCoralRose
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.WarmChampagne
import com.example.ui.theme.tr
import com.example.ui.viewmodel.CurveLoadStatus
import com.example.ui.viewmodel.WorkoutCurveUiState
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

// ------------------------------------------------------------------------------------------------
// Formatting helpers (pure)
// ------------------------------------------------------------------------------------------------

internal fun curveFmtPace(p: Double?): String {
    if (p == null) return "—"
    val m = p.toInt()
    var s = Math.round((p - m) * 60).toInt()
    var mm = m
    if (s == 60) { mm += 1; s = 0 }
    return "$mm:${s.toString().padStart(2, '0')}"
}

internal fun curveFmtDuration(sec: Double): String {
    val total = sec.toInt().coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s) else String.format(Locale.US, "%02d:%02d", m, s)
}

internal fun curveSigned(v: Double?, suffix: String): String {
    if (v == null) return "—"
    val sign = if (v > 0) "+" else ""
    return sign + String.format(Locale.US, "%.1f", v) + suffix
}

/** Compact dashboard subtitle: `Drift +6.4% • Cad -4.2% • HRR -21 bpm` (null -> —). */
internal fun curveBannerSubtitle(s: CurveSummary): String {
    val drift = if (s.cardiacDrift.status == MetricStatus.OK) curveSigned(s.cardiacDrift.pct, "%") else "—"
    val cad = if (s.cadenceDecay.status == MetricStatus.OK && s.cadenceDecay.pct != null) {
        curveSigned(-s.cadenceDecay.pct, "%")
    } else "—"
    val hrr = s.hrRecovery60s.dropBpm?.let { if (it >= 0) "-$it bpm" else "+${-it} bpm" } ?: "—"
    return "Drift $drift • Cad $cad • HRR $hrr"
}

// ------------------------------------------------------------------------------------------------
// Lab card
// ------------------------------------------------------------------------------------------------

@Composable
internal fun WorkoutCurveLabCard(
    state: WorkoutCurveUiState,
    onSync: () -> Unit,
    onSelectFile: (DriveActivityFile) -> Unit,
    onReanalyze: () -> Unit,
    onSyncStrava: () -> Unit = {},
    onSelectStravaActivity: (StravaActivityItem) -> Unit = {},
    onPickLocalUri: (android.net.Uri, String?) -> Unit = { _, _ -> },
    selectedDateIso: String? = null,
    onSelectDateIso: ((String?) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val busy = state.status == CurveLoadStatus.LISTING || state.status == CurveLoadStatus.DOWNLOADING
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onPickLocalUri(uri, null)
    }
    val consolidated = remember(state.files) { ActivityDateGrouping.consolidateDriveActivities(state.files) }
    val driveSessions = consolidated.allGroups
    var categoryFilter by remember { mutableStateOf("all") }
    var expandedWalkDates by remember { mutableStateOf(setOf<String>()) }
    val filteredWorkouts = remember(consolidated.workouts, selectedDateIso) {
        val d = selectedDateIso
        if (d == null) consolidated.workouts else consolidated.workouts.filter { it.meta.dateIso == d }
    }
    val filteredWalkRollups = remember(consolidated.dailyWalkRollups, selectedDateIso) {
        val d = selectedDateIso
        if (d == null) consolidated.dailyWalkRollups else consolidated.dailyWalkRollups.filter { it.dateIso == d }
    }
    val filteredDriveSessions = remember(driveSessions, selectedDateIso) {
        val d = selectedDateIso
        if (d == null) driveSessions else driveSessions.filter { it.meta.dateIso == d }
    }
    val filteredStrava = remember(state.stravaActivities, selectedDateIso) {
        val d = selectedDateIso
        if (d == null) state.stravaActivities else state.stravaActivities.filter {
            ActivityDateGrouping.extractIsoDateBangkok(it.startDateIso) == d
        }
    }
    CrystalCard(
        modifier = modifier.fillMaxWidth().testTag("workout_curve_card"),
        cornerRadius = 22.dp,
        accentGlow = CrystalTeal
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            CrystalSectionHeader(
                title = tr("กราฟวิ่งเชิงลึก (.fit / .tcx / .gpx / Strava)", "Workout Curve Intelligence (.fit / .tcx / .gpx / Strava)"),
                icon = Icons.Filled.AutoGraph,
                accentColor = CrystalTeal
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CrystalButton(
                    text = if (busy) tr("กำลังซิงค์...", "Syncing...") else tr("ซิงค์ Drive", "Sync Drive"),
                    icon = Icons.Filled.Sync,
                    onClick = onSync,
                    enabled = !busy,
                    isPrimary = !state.stravaConnected,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    testTag = "workout_curve_sync_button"
                )
                CrystalButton(
                    text = if (busy) tr("กำลังซิงค์...", "Syncing...") else tr("ซิงค์ Strava", "Sync Strava"),
                    icon = Icons.Filled.AutoGraph,
                    onClick = onSyncStrava,
                    enabled = !busy,
                    isPrimary = state.stravaConnected,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    testTag = "workout_curve_strava_sync_button"
                )
            }

            CrystalButton(
                text = tr("เลือกไฟล์ในเครื่อง (.fit / .tcx / .gpx)", "Open local file (.fit / .tcx / .gpx)"),
                icon = Icons.Filled.FolderOpen,
                onClick = { filePicker.launch(arrayOf("*/*")) },
                enabled = !busy,
                isPrimary = false,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                testTag = "workout_curve_local_file_button"
            )

            CurveStatusLine(state)

            if (state.stravaActivities.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = tr(
                            "กิจกรรม Strava (${filteredStrava.size}/${state.stravaActivities.size})",
                            "Strava activities (${filteredStrava.size}/${state.stravaActivities.size})"
                        ),
                        color = TextTertiary,
                        fontFamily = OutfitBodyFamily,
                        fontSize = 11.sp
                    )
                    if (selectedDateIso != null && onSelectDateIso != null) {
                        Text(
                            text = tr("ดูทุกวัน", "Show all"),
                            color = CrystalIce,
                            fontFamily = ChillaxRoundedDisplayFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            modifier = Modifier
                                .clickable { onSelectDateIso(null) }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                    }
                }
                if (filteredStrava.isEmpty()) {
                    Text(
                        text = tr(
                            "ไม่พบกิจกรรม Strava ของวันที่เลือก — กด 'ดูทุกวัน' หรือ 'เลือกไฟล์ในเครื่อง'",
                            "No Strava activities for this date — tap 'Show all' or pick a local file"
                        ),
                        color = TextTertiary,
                        fontFamily = OutfitBodyFamily,
                        fontSize = 11.sp
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        filteredStrava.take(12).forEach { a ->
                            val selected = a.id == state.selectedStravaId
                            val timeLabel = ActivityDateGrouping.extractTimeBangkok(a.startDateIso)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (selected) WarmChampagne.copy(alpha = 0.2f) else CrystalDivider.copy(alpha = 0.45f))
                                    .border(1.dp, if (selected) WarmChampagne else CrystalDivider, RoundedCornerShape(14.dp))
                                    .clickable { onSelectStravaActivity(a) }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (timeLabel.isNotBlank()) {
                                    Text(
                                        text = timeLabel,
                                        color = TextTertiary,
                                        fontFamily = OutfitBodyFamily,
                                        fontSize = 11.sp
                                    )
                                }
                                Text(
                                    text = a.name,
                                    color = if (selected) TextPrimary else TextSecondary,
                                    fontFamily = ChillaxRoundedDisplayFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                CrystalPill(
                                    text = "${String.format(Locale.US, "%.2f", a.distanceM / 1000.0)}km",
                                    accentColor = WarmChampagne
                                )
                            }
                        }
                    }
                }
            }

            if (driveSessions.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (state.searchedWholeDrive) {
                            CrystalPill(text = tr("ค้นหาทั้งไดรฟ์", "Whole Drive"), accentColor = CrystalTeal)
                        }
                        Text(
                            text = tr(
                                "กิจกรรมจาก Drive (${filteredDriveSessions.size}/${driveSessions.size})",
                                "Drive sessions (${filteredDriveSessions.size}/${driveSessions.size})"
                            ),
                            color = TextTertiary,
                            fontFamily = OutfitBodyFamily,
                            fontSize = 11.sp
                        )
                    }
                    if (selectedDateIso != null && onSelectDateIso != null) {
                        Text(
                            text = tr("ดูทุกวัน", "Show all"),
                            color = CrystalIce,
                            fontFamily = ChillaxRoundedDisplayFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            modifier = Modifier
                                .clickable { onSelectDateIso(null) }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        "all" to tr("ทั้งหมด (${filteredDriveSessions.size})", "All (${filteredDriveSessions.size})"),
                        "workout" to tr("ออกกำลังกาย (${filteredWorkouts.size})", "Workouts (${filteredWorkouts.size})"),
                        "daily_walk" to tr("เดินระหว่างวัน (${filteredWalkRollups.sumOf { it.segmentCount }})", "Walks (${filteredWalkRollups.sumOf { it.segmentCount }})")
                    ).forEach { (id, label) ->
                        val active = categoryFilter == id
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) EmeraldMist.copy(alpha = 0.2f) else CrystalDivider.copy(alpha = 0.4f))
                                .border(1.dp, if (active) EmeraldMist else CrystalDivider, RoundedCornerShape(10.dp))
                                .clickable { categoryFilter = id }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = label,
                                color = if (active) EmeraldMist else TextSecondary,
                                fontFamily = OutfitBodyFamily,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 10.sp
                            )
                        }
                    }
                }
                if (filteredDriveSessions.isEmpty()) {
                    Text(
                        text = tr(
                            "ไม่พบไฟล์กราฟของวันที่เลือก — กด 'ดูทุกวัน' หรือ 'เลือกไฟล์ในเครื่อง'",
                            "No Drive files for this date — tap 'Show all' or pick a local file"
                        ),
                        color = TextTertiary,
                        fontFamily = OutfitBodyFamily,
                        fontSize = 11.sp
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (categoryFilter != "daily_walk") {
                            filteredWorkouts.take(12).forEach { session ->
                                val f = session.primary
                                val meta = session.meta
                                val selected = f.id == state.selectedFileId
                                val sportAccent = when (meta.priority) {
                                    0 -> EmeraldMist
                                    1 -> WarmChampagne
                                    else -> CrystalTeal
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(if (selected) CrystalIce.copy(alpha = 0.2f) else CrystalDivider.copy(alpha = 0.45f))
                                        .border(1.dp, if (selected) CrystalIce else CrystalDivider, RoundedCornerShape(14.dp))
                                        .clickable { onSelectFile(f) }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    CrystalPill(
                                        text = tr(meta.sportLabelTh, meta.sportLabelEn),
                                        accentColor = sportAccent
                                    )
                                    if (meta.timeLabel.isNotBlank()) {
                                        Text(
                                            text = meta.timeLabel,
                                            color = TextTertiary,
                                            fontFamily = OutfitBodyFamily,
                                            fontSize = 11.sp
                                        )
                                    }
                                    Text(
                                        text = f.name,
                                        color = if (selected) TextPrimary else TextSecondary,
                                        fontFamily = OutfitBodyFamily,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    CrystalPill(
                                        text = f.format.name + if (f.gzipped) ".GZ" else "",
                                        accentColor = CrystalIce
                                    )
                                    session.alternates.firstOrNull()?.let { alt ->
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(CrystalDivider.copy(alpha = 0.65f))
                                                .clickable { onSelectFile(alt) }
                                                .padding(horizontal = 6.dp, vertical = 4.dp)
                                        ) {
                                            Text(
                                                text = alt.format.name,
                                                color = TextSecondary,
                                                fontFamily = OutfitBodyFamily,
                                                fontSize = 10.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (categoryFilter != "workout") {
                            filteredWalkRollups.take(10).forEach { rollup ->
                                val isOpen = rollup.dateIso in expandedWalkDates
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(CrystalDivider.copy(alpha = 0.35f))
                                        .border(1.dp, CrystalDivider, RoundedCornerShape(14.dp))
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clickable {
                                                    expandedWalkDates = if (isOpen) expandedWalkDates - rollup.dateIso else expandedWalkDates + rollup.dateIso
                                                },
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            CrystalPill(text = tr("เดินระหว่างวัน", "Daily Walk"), accentColor = CrystalTeal)
                                            Text(
                                                text = "${rollup.shortLabel} • ${rollup.segmentCount} ช่วง (${rollup.timeRangeLabel})",
                                                color = TextSecondary,
                                                fontFamily = OutfitBodyFamily,
                                                fontSize = 11.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Text(
                                            text = tr("เปิด", "Open"),
                                            color = CrystalIce,
                                            fontFamily = ChillaxRoundedDisplayFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 11.sp,
                                            modifier = Modifier
                                                .clickable { onSelectFile(rollup.primaryFile) }
                                                .padding(horizontal = 6.dp, vertical = 4.dp)
                                        )
                                    }
                                    if (isOpen) {
                                        rollup.segments.forEach { seg ->
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable { onSelectFile(seg.primary) }
                                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Text(seg.meta.timeLabel, color = TextTertiary, fontFamily = OutfitBodyFamily, fontSize = 11.sp)
                                                Text(seg.primary.name, color = TextSecondary, fontFamily = OutfitBodyFamily, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            val summary = state.summary
            if (summary != null) {
                CurveChartSection(state.chart, summary)
                state.concurrentMetrics?.let { ctx ->
                    ConcurrentMetricsSummaryCard(ctx)
                }
                CurveBadgesRow(summary)
                Text(
                    text = tr(
                        "ค่าเชิงพฤติกรรมฝึกซ้อม ไม่ใช่คำวินิจฉัยทางการแพทย์",
                        "Training behavior metric only, not medical advice"
                    ),
                    color = TextTertiary,
                    fontFamily = OutfitBodyFamily,
                    fontSize = 10.sp
                )
                if (state.warnings.isNotEmpty()) {
                    Text(
                        text = tr("คำเตือนไฟล์: ", "File warnings: ") + state.warnings.joinToString(", "),
                        color = WarmChampagne,
                        fontFamily = OutfitBodyFamily,
                        fontSize = 10.sp
                    )
                }
                CurveTerrainAndSplits(summary)
                CurveCritiqueCard(state, onReanalyze)
            }
        }
    }
}

@Composable
private fun CurveStatusLine(state: WorkoutCurveUiState) {
    val text: String? = when (state.status) {
        CurveLoadStatus.AUTH_REQUIRED -> tr("กรุณาเข้าสู่ระบบ Gmail เพื่อดึงไฟล์จาก Google Drive", "Sign in with Gmail to fetch files from Google Drive")
        CurveLoadStatus.AUTH_EXPIRED -> tr("สิทธิ์เข้าถึง Google หมดอายุ กรุณาเข้าสู่ระบบใหม่", "Google sign-in expired. Please sign in again")
        CurveLoadStatus.EMPTY_FOLDER -> tr("ไม่พบไฟล์ .fit/.tcx ในโฟลเดอร์ Health Sync Activities", "No .fit/.tcx files found in Health Sync Activities")
        CurveLoadStatus.LISTING -> tr("กำลังค้นหาไฟล์ใน Drive...", "Looking for files on Drive...")
        CurveLoadStatus.DOWNLOADING -> tr("กำลังดาวน์โหลดและวิเคราะห์...", "Downloading and analysing...")
        CurveLoadStatus.ERROR -> when (state.errorCode) {
            "STRAVA_NOT_CONFIGURED" -> tr(
                "ยังไม่ได้ตั้งค่า Strava API (Strava เปิดให้สร้าง API Key เฉพาะบัญชี Subscriber — บัญชีฟรีใช้ปุ่ม ซิงค์ Drive ผ่าน Health Sync หรือเลือกไฟล์ Export Original (.fit) จากเครื่องได้เลย)",
                "Strava API is not configured (Strava restricts new API apps to Subscribers — Free accounts can use Sync Drive via Health Sync or open a local Export Original (.fit) file)"
            )
            "NETWORK" -> tr("เชื่อมต่อ Google Drive ไม่ได้ ตรวจสอบอินเทอร์เน็ต", "Cannot reach Google Drive. Check your connection")
            "TOO_LARGE" -> tr("ไฟล์ใหญ่เกิน 50 MB", "File is larger than 50 MB")
            "NOT_FOUND" -> tr("ไม่พบไฟล์นี้ใน Drive (อาจถูกลบแล้ว)", "File not found on Drive (it may have been removed)")
            "EMPTY_FILE", "UNSUPPORTED_FORMAT", "CORRUPT_HEADER", "XML_INVALID", "NO_RECORDS", "GZIP_FAILED" ->
                state.errorDetailTh ?: tr("อ่านไฟล์ไม่ได้", "Could not read the file")
            else -> state.errorDetailTh ?: tr("เกิดข้อผิดพลาด ลองใหม่อีกครั้ง", "Something went wrong. Please try again")
        }
        else -> null
    }
    if (text != null) {
        val isError = state.status == CurveLoadStatus.ERROR || state.status == CurveLoadStatus.AUTH_EXPIRED ||
            state.status == CurveLoadStatus.AUTH_REQUIRED
        Text(
            text = text,
            color = if (isError) WarmChampagne else TextSecondary,
            fontFamily = OutfitBodyFamily,
            fontSize = 11.sp,
            modifier = Modifier.fillMaxWidth().testTag("workout_curve_status")
        )
    }
}

// ------------------------------------------------------------------------------------------------
// Chart
// ------------------------------------------------------------------------------------------------

private data class SeriesToggles(val elev: Boolean = true, val hr: Boolean = true, val pace: Boolean = true, val cad: Boolean = true)

@Composable
private fun CurveChartSection(points: List<ChartPoint>, summary: CurveSummary) {
    if (points.isEmpty()) return
    var toggles by remember { mutableStateOf(SeriesToggles()) }
    var selected by remember(points) { mutableIntStateOf(-1) }

    val t0 = points.first().t
    val t1 = points.last().t
    val span = max(1.0, t1 - t0)

    fun nearest(x: Float, width: Int): Int {
        if (width <= 0) return -1
        val t = t0 + (x / width) * span
        var best = -1
        var bestD = Double.MAX_VALUE
        for (i in points.indices) {
            val p = points[i]
            if (p.hr == null && p.pace == null && p.cad == null && p.alt == null) continue
            val d = abs(p.t - t)
            if (d < bestD) { bestD = d; best = i }
        }
        return best
    }

    val sel = points.getOrNull(selected)
    val readout = if (sel == null) {
        tr("แตะหรือลากบนกราฟเพื่อดูค่า", "Tap or drag the chart to inspect")
    } else {
        listOfNotNull(
            curveFmtDuration(sel.t),
            sel.dKm?.let { String.format(Locale.US, "%.1fkm", it) },
            sel.grade?.let { curveSigned(it, "%") },
            sel.hr?.let { "HR $it" },
            sel.pace?.let { "${curveFmtPace(it)}/km" },
            sel.cad?.let { "$it spm" },
            sel.alt?.let { "${it.toInt()}m" }
        ).joinToString(" • ")
    }

    CrystalSurfaceWell(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
        Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = readout,
                color = TextSecondary,
                fontFamily = OutfitBodyFamily,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().testTag("workout_curve_readout")
            )
            val gridColor = CrystalDivider.copy(alpha = 0.6f)
            val hairline = TextSecondary.copy(alpha = 0.5f)
            val peakHr = summary.hrRecovery60s.peakHr
            val peakAt = summary.hrRecovery60s.peakAtSec
            androidx.compose.foundation.Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(190.dp)
                    .testTag("workout_curve_canvas")
                    .pointerInput(points) {
                        detectTapGestures { off -> selected = nearest(off.x, size.width) }
                    }
                    .pointerInput(points) {
                        detectHorizontalDragGestures(
                            onDragStart = { off -> selected = nearest(off.x, size.width) }
                        ) { change, _ -> selected = nearest(change.position.x, size.width) }
                    }
            ) {
                val w = size.width
                val h = size.height
                val pad = 8.dp.toPx()
                for (i in 0..3) {
                    val y = pad + (h - 2 * pad) * i / 3f
                    drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
                }
                fun xOf(p: ChartPoint): Float = (((p.t - t0) / span) * w).toFloat()

                fun rangeOf(sel: (ChartPoint) -> Double?): Pair<Double, Double>? {
                    var lo = Double.MAX_VALUE
                    var hi = -Double.MAX_VALUE
                    for (p in points) {
                        val v = sel(p) ?: continue
                        lo = min(lo, v); hi = max(hi, v)
                    }
                    if (lo == Double.MAX_VALUE) return null
                    if (hi - lo < 1e-6) { lo -= 1; hi += 1 }
                    return lo to hi
                }

                fun yOf(v: Double, lo: Double, hi: Double, invert: Boolean): Float {
                    val f = ((v - lo) / (hi - lo)).toFloat().coerceIn(0f, 1f)
                    val usable = h - 2 * pad
                    return if (invert) pad + f * usable else pad + (1f - f) * usable
                }

                if (toggles.elev) {
                    val r = rangeOf { it.alt }
                    if (r != null) drawElevationArea(points, ::xOf, { v -> yOf(v, r.first, r.second, false) }, h - pad)
                }
                val peakIdx = if (peakAt != null) points.indices.minByOrNull { abs(points[it].t - peakAt) } else null
                if (toggles.pace) {
                    val r = rangeOf { it.pace?.let { p -> min(p, 15.0) } }
                    if (r != null) drawSeries(points, ::xOf, { it.pace?.let { p -> min(p, 15.0) } }, { v -> yOf(v, r.first, r.second, true) }, CrystalTeal, 2.dp.toPx(), false)
                }
                if (toggles.cad) {
                    val r = rangeOf { it.cad?.toDouble() }
                    if (r != null) drawSeries(points, ::xOf, { it.cad?.toDouble() }, { v -> yOf(v, r.first, r.second, false) }, CrystalViolet, 1.5.dp.toPx(), true)
                }
                if (toggles.hr) {
                    val r = rangeOf { it.hr?.toDouble() }
                    if (r != null) {
                        drawSeries(points, ::xOf, { it.hr?.toDouble() }, { v -> yOf(v, r.first, r.second, false) }, SoftCoralRose, 2.dp.toPx(), false)
                        if (peakIdx != null && peakHr != null) {
                            val pp = points[peakIdx]
                            val c = Offset(xOf(pp), yOf(peakHr.toDouble(), r.first, r.second, false))
                            drawCircle(SoftCoralRose, radius = 4.5.dp.toPx(), center = c)
                            drawCircle(Color.White, radius = 4.5.dp.toPx(), center = c, style = Stroke(width = 1.5.dp.toPx()))
                        }
                    }
                }
                if (sel != null) {
                    val x = xOf(sel)
                    drawLine(hairline, Offset(x, 0f), Offset(x, h), strokeWidth = 1.dp.toPx())
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SeriesChip(tr("ความสูง", "Elev"), EmeraldMist, toggles.elev, Modifier.weight(1f)) { toggles = toggles.copy(elev = !toggles.elev) }
                SeriesChip("HR", SoftCoralRose, toggles.hr, Modifier.weight(1f)) { toggles = toggles.copy(hr = !toggles.hr) }
                SeriesChip(tr("เพซ", "Pace"), CrystalTeal, toggles.pace, Modifier.weight(1f)) { toggles = toggles.copy(pace = !toggles.pace) }
                SeriesChip(tr("จังหวะ", "Cad"), CrystalViolet, toggles.cad, Modifier.weight(1f)) { toggles = toggles.copy(cad = !toggles.cad) }
            }
        }
    }
}

private fun DrawScope.drawSeries(
    points: List<ChartPoint>,
    xOf: (ChartPoint) -> Float,
    valueOf: (ChartPoint) -> Double?,
    yOf: (Double) -> Float,
    color: Color,
    strokeWidth: Float,
    dashed: Boolean
) {
    val path = Path()
    var started = false
    for (p in points) {
        val v = valueOf(p)
        if (v == null) { started = false; continue }   // gap honesty: never bridge nulls
        val x = xOf(p)
        val y = yOf(v)
        if (!started) { path.moveTo(x, y); started = true } else path.lineTo(x, y)
    }
    drawPath(
        path = path,
        color = color,
        style = Stroke(
            width = strokeWidth,
            pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(10f, 6f)) else null
        )
    )
}

private fun DrawScope.drawElevationArea(
    points: List<ChartPoint>,
    xOf: (ChartPoint) -> Float,
    yOf: (Double) -> Float,
    baseY: Float
) {
    val fill = Path()
    val line = Path()
    var runStartX = 0f
    var lastX = 0f
    var inRun = false
    fun closeRun() {
        if (inRun) {
            fill.lineTo(lastX, baseY)
            fill.lineTo(runStartX, baseY)
            fill.close()
            inRun = false
        }
    }
    for (p in points) {
        val v = p.alt
        if (v == null) { closeRun(); continue }
        val x = xOf(p)
        val y = yOf(v)
        if (!inRun) {
            fill.moveTo(x, y); line.moveTo(x, y)
            runStartX = x; inRun = true
        } else {
            fill.lineTo(x, y); line.lineTo(x, y)
        }
        lastX = x
    }
    closeRun()
    drawPath(fill, EmeraldMist.copy(alpha = 0.18f))
    drawPath(line, EmeraldMist.copy(alpha = 0.6f), style = Stroke(width = 1.2.dp.toPx()))
}

@Composable
private fun SeriesChip(label: String, color: Color, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (on) color.copy(alpha = 0.18f) else Color.Transparent)
            .border(1.dp, if (on) color else CrystalDivider, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = (if (on) "✓ " else "") + label,
            color = if (on) TextPrimary else TextTertiary,
            fontFamily = ChillaxRoundedDisplayFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            maxLines = 1
        )
    }
}

// ------------------------------------------------------------------------------------------------
// Badges
// ------------------------------------------------------------------------------------------------

@Composable
private fun ConcurrentMetricsSummaryCard(ctx: ConcurrentMetricsContext) {
    val isWorkout = ctx.activityCategory == ActivityCategory.WORKOUT
    CrystalSurfaceWell(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp, accentColor = if (isWorkout) EmeraldMist else CrystalTeal) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = tr("ประเภท & ค่าสุขภาพช่วงเวลาเดียวกัน (${ctx.dateIso})", "Type & Concurrent Metrics (${ctx.dateIso})"),
                    color = TextPrimary,
                    fontFamily = ChillaxRoundedDisplayFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp
                )
                CrystalPill(
                    text = if (isWorkout) tr("ออกกำลังกาย", "Workout") else tr("เดินระหว่างวัน", "Daily Walk"),
                    accentColor = if (isWorkout) EmeraldMist else CrystalTeal
                )
            }
            val lines = buildList {
                ctx.matchedSheetWorkout?.let { w ->
                    add("Sheet: ${w.calories} kcal" + (if (w.avgHr > 0) " • HR ${w.avgHr}" else "") + (if (w.gctMs > 0) " • GCT ${w.gctMs}ms" else ""))
                }
                ctx.driveCompanion?.let { d ->
                    val parts = buildList {
                        d.windowAvgHr?.let { add("HR $it/${d.windowMaxHr ?: "—"}") }
                        d.windowAvgSpo2?.let { add("SpO2 $it%") }
                        d.windowAvgStress?.let { add("Stress $it") }
                        d.windowSteps?.let { add("ช่วงนี้ $it ก้าว") }
                        d.dailyTotalSteps?.let { add("ทั้งวัน $it ก้าว") }
                    }
                    if (parts.isNotEmpty()) add("Health Sync CSV: ${parts.joinToString(" • ")}")
                }
                ctx.sameDaySleep?.let { s ->
                    add(tr("การนอน: ${s.durationHours}h", "Sleep: ${s.durationHours}h") + (if (s.score > 0) " (${s.score})" else "") + (if (s.avgHrvMs > 0) " • HRV ${s.avgHrvMs}ms" else ""))
                }
                ctx.sameDayNutrition?.let { n ->
                    add(tr("โภชนาการ: ${n.intakeKcal} kcal • P ${n.proteinG}g", "Nutrition: ${n.intakeKcal} kcal • P ${n.proteinG}g"))
                }
                ctx.latestBodyComp?.let { b ->
                    add(tr("น้ำหนัก: ${b.weightKg} kg (${b.bodyFatPct}%)", "Weight: ${b.weightKg} kg (${b.bodyFatPct}%)"))
                }
            }
            if (lines.isEmpty()) {
                Text(
                    text = tr("ไม่พบค่าสุขภาพเสริมในช่วงเวลาเดียวกัน", "No concurrent companion metrics found"),
                    color = TextTertiary,
                    fontFamily = OutfitBodyFamily,
                    fontSize = 10.sp
                )
            } else {
                lines.forEach { line ->
                    Text(text = "• $line", color = TextSecondary, fontFamily = OutfitBodyFamily, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun CurveBadgesRow(s: CurveSummary) {
    val d = s.cardiacDrift
    val c = s.cadenceDecay
    val r = s.hrRecovery60s

    val driftPct = d.pct?.takeIf { d.status == MetricStatus.OK }
    val driftLabel = when {
        driftPct == null -> tr("ไม่พอข้อมูล", "N/A")
        driftPct < 5 -> tr("คุมได้ดี", "Good")
        driftPct <= 10 -> tr("ปานกลาง", "Moderate")
        else -> tr("ดริฟต์สูง", "High Drift")
    }
    val driftColor = when {
        driftPct == null -> TextTertiary
        driftPct < 5 -> EmeraldMist
        driftPct <= 10 -> WarmChampagne
        else -> SoftCoralRose
    }

    val cadPct = c.pct?.takeIf { c.status == MetricStatus.OK }
    val cadLabel = when {
        cadPct == null -> tr("ไม่พอข้อมูล", "N/A")
        cadPct <= 3 -> tr("คงที่", "Stable")
        cadPct <= 7 -> tr("ล้าเล็กน้อย", "Mild")
        else -> tr("ตกชัด", "Notable")
    }
    val cadColor = when {
        cadPct == null -> TextTertiary
        cadPct <= 3 -> EmeraldMist
        cadPct <= 7 -> WarmChampagne
        else -> SoftCoralRose
    }

    val drop = r.dropBpm?.takeIf { r.status == MetricStatus.OK }
    val hrrLabel = when {
        drop == null -> tr("ไม่พอข้อมูล", "N/A")
        drop >= 25 -> tr("ฟื้นตัวดี", "Good")
        drop >= 12 -> tr("พอใช้", "Fair")
        else -> tr("ลดลงน้อย", "Low")
    }
    val hrrColor = when {
        drop == null -> TextTertiary
        drop >= 25 -> EmeraldMist
        drop >= 12 -> WarmChampagne
        else -> SoftCoralRose
    }

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BadgeCard(
            title = "Cardiac Drift",
            value = if (driftPct != null) curveSigned(driftPct, "%") else "—",
            pill = driftLabel, color = driftColor,
            tag = if (d.terrainConfounded) tr("มีผลจากความชัน", "Terrain factor") else null,
            tag2 = null,
            modifier = Modifier.weight(1f).testTag("workout_curve_badge_drift")
        )
        BadgeCard(
            title = "Cadence Decay",
            value = if (cadPct != null) curveSigned(-cadPct, "%") else "—",
            pill = cadLabel, color = cadColor,
            tag = if (c.overstride.flag) tr("ก้าวลงเขายาว", "Overstride") else null,
            tag2 = null,
            modifier = Modifier.weight(1f).testTag("workout_curve_badge_cadence")
        )
        BadgeCard(
            title = "60s HR Recovery",
            value = if (drop != null) (if (drop >= 0) "-$drop bpm" else "+${-drop} bpm") else "—",
            pill = hrrLabel, color = hrrColor,
            tag = if ("peak_near_end" in s.flags) tr("ยอดอยู่ใกล้ท้าย", "Peak near end") else null,
            tag2 = null,
            modifier = Modifier.weight(1f).testTag("workout_curve_badge_hrr")
        )
    }
}

@Composable
private fun BadgeCard(
    title: String, value: String, pill: String, color: Color, tag: String?, tag2: String?, modifier: Modifier
) {
    CrystalSurfaceWell(modifier = modifier, cornerRadius = 16.dp, accentColor = color) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = title, color = TextSecondary, fontFamily = OutfitBodyFamily, fontSize = 10.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value, color = color, fontFamily = ChillaxRoundedDisplayFamily,
                fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1
            )
            CrystalPill(text = pill, accentColor = color)
            if (tag != null) {
                Text(text = "• $tag", color = WarmChampagne, fontFamily = OutfitBodyFamily, fontSize = 10.sp, maxLines = 2)
            }
            if (tag2 != null) {
                Text(text = "• $tag2", color = WarmChampagne, fontFamily = OutfitBodyFamily, fontSize = 10.sp, maxLines = 2)
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------
// Terrain + splits
// ------------------------------------------------------------------------------------------------

@Composable
private fun CurveTerrainAndSplits(s: CurveSummary) {
    var showAll by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    CrystalSurfaceWell(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Terrain",
                color = TextPrimary, fontFamily = ChillaxRoundedDisplayFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp
            )
            val t = s.terrain
            if (t.status != MetricStatus.OK) {
                Text(
                    text = if (t.status == MetricStatus.NO_ALTITUDE) {
                        tr("ไม่มีข้อมูลความสูงที่เชื่อถือได้", "No reliable altitude data")
                    } else {
                        tr("ไม่มีข้อมูลระยะทางพอ", "Not enough distance data")
                    },
                    color = TextTertiary, fontFamily = OutfitBodyFamily, fontSize = 11.sp
                )
            } else {
                val buckets = listOf(
                    Triple(tr("ขึ้น", "Up"), t.up, SoftCoralRose),
                    Triple(tr("ราบ", "Flat"), t.flat, EmeraldMist),
                    Triple(tr("ลง", "Down"), t.down, CrystalTeal)
                )
                Row(
                    modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).testTag("workout_curve_terrain_bar")
                ) {
                    val present = buckets.filter { it.second != null }
                    if (present.isEmpty()) {
                        Box(modifier = Modifier.weight(1f).height(10.dp).background(CrystalDivider))
                    } else {
                        present.forEach { (_, b, color) ->
                            Box(
                                modifier = Modifier
                                    .weight(max(0.5f, (b?.pctTime ?: 0.0).toFloat()))
                                    .height(10.dp)
                                    .background(color)
                            )
                        }
                    }
                }
                buckets.forEach { (label, b, color) ->
                    TerrainLine(label, b, color)
                }
            }

            Spacer(modifier = Modifier.height(2.dp))
            val flag = when {
                "positive_split" in s.flags -> tr("Positive Split", "Positive Split") to WarmChampagne
                "negative_split" in s.flags -> tr("Negative Split", "Negative Split") to EmeraldMist
                else -> null
            }
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable { expanded = !expanded },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Splits (${s.splits.size}) " + if (expanded) "▲" else "▼",
                    color = TextPrimary, fontFamily = ChillaxRoundedDisplayFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp
                )
                if (flag != null) CrystalPill(text = flag.first, accentColor = flag.second)
            }
            if (expanded) {
                val shown = if (showAll) s.splits else s.splits.take(4)
                shown.forEach { sp ->
                    val label = if (sp.kind == "quarter") "Q${sp.i}" else "#${sp.i}"
                    val parts = listOfNotNull(
                        sp.pace?.let { "${curveFmtPace(it)}/km" },
                        sp.hr?.let { "HR $it" },
                        sp.cad?.let { "$it spm" },
                        "+${sp.gainM}/-${sp.lossM}m"
                    ).joinToString(" • ")
                    Text(
                        text = "$label${if (sp.partial) "*" else ""}  $parts",
                        color = TextSecondary, fontFamily = OutfitBodyFamily, fontSize = 11.sp
                    )
                }
                if (s.splits.size > 4) {
                    Box(
                        modifier = Modifier.heightIn(min = 44.dp).clickable { showAll = !showAll },
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Text(
                            text = if (showAll) tr("ย่อ", "Show less") else tr("ดูทั้งหมด", "Show all"),
                            color = CrystalIce, fontFamily = ChillaxRoundedDisplayFamily, fontWeight = FontWeight.Bold, fontSize = 11.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TerrainLine(label: String, b: TerrainBucket?, color: Color) {
    val text = if (b == null) "—" else listOfNotNull(
        "${String.format(Locale.US, "%.0f", b.pctTime)}%",
        b.pace?.let { "${curveFmtPace(it)}/km" },
        b.hr?.let { "HR $it" }
    ).joinToString(" • ")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = Modifier.width(8.dp).height(8.dp).clip(RoundedCornerShape(4.dp)).background(color))
        Text(text = label, color = TextPrimary, fontFamily = ChillaxRoundedDisplayFamily, fontWeight = FontWeight.Bold, fontSize = 11.sp, modifier = Modifier.width(36.dp))
        Text(text = text, color = TextSecondary, fontFamily = OutfitBodyFamily, fontSize = 11.sp)
    }
}

// ------------------------------------------------------------------------------------------------
// Critique
// ------------------------------------------------------------------------------------------------

@Composable
private fun CurveCritiqueCard(state: WorkoutCurveUiState, onReanalyze: () -> Unit) {
    val critique: CurveCritique? = state.critique
    CrystalCard(
        modifier = Modifier.fillMaxWidth().testTag("workout_curve_critique_card"),
        cornerRadius = 20.dp,
        accentGlow = CrystalViolet
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CrystalSectionHeader(
                    title = tr("โค้ช AI วิเคราะห์กราฟ", "AI Curve Coach"),
                    icon = Icons.Filled.AutoAwesome,
                    accentColor = CrystalViolet,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (critique != null) {
                    val pillText = when {
                        critique.source == "gemini" -> critique.model ?: "Gemini"
                        critique.aiIncomplete -> tr("ออฟไลน์ (AI ตอบไม่สมบูรณ์)", "Offline (AI incomplete)")
                        else -> tr("ออฟไลน์", "Offline")
                    }
                    CrystalPill(text = pillText, accentColor = if (critique.source == "gemini") CrystalViolet else WarmChampagne)
                }
                Box(
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(enabled = !state.critiqueLoading, onClick = onReanalyze)
                        .padding(horizontal = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CrystalPill(text = tr("วิเคราะห์ใหม่", "Re-analyze"), accentColor = CrystalIce)
                }
            }
            when {
                state.critiqueLoading -> Text(
                    text = tr("กำลังวิเคราะห์...", "Analysing..."),
                    color = TextSecondary, fontFamily = OutfitBodyFamily, fontSize = 12.sp
                )
                critique != null -> {
                    Text(
                        text = critique.headlineTh, color = TextPrimary, fontFamily = ChillaxRoundedDisplayFamily,
                        fontWeight = FontWeight.Bold, fontSize = 13.sp
                    )
                    CritiqueLine("Pacing", critique.pacingTh)
                    CritiqueLine("Terrain", critique.terrainTh)
                    CritiqueLine("Fatigue", critique.fatigueTh)
                    critique.recommendationsTh.forEachIndexed { i, rec ->
                        Text(
                            text = "${i + 1}. $rec", color = TextPrimary, fontFamily = OutfitBodyFamily, fontSize = 12.sp
                        )
                    }
                }
                else -> Text(
                    text = tr("ยังไม่มีผลวิเคราะห์", "No analysis yet"),
                    color = TextTertiary, fontFamily = OutfitBodyFamily, fontSize = 12.sp
                )
            }
        }
    }
}

@Composable
private fun CritiqueLine(label: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(text = label, color = CrystalViolet, fontFamily = ChillaxRoundedDisplayFamily, fontWeight = FontWeight.Bold, fontSize = 11.sp)
        Text(text = body, color = TextSecondary, fontFamily = OutfitBodyFamily, fontSize = 12.sp)
    }
}
