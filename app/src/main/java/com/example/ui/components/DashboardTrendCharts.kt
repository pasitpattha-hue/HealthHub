package com.example.ui.components

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.DailySummary
import com.example.ui.theme.ChillaxRoundedDisplayFamily
import com.example.ui.theme.ClayLavender
import com.example.ui.theme.ClaySurfaceBottom
import com.example.ui.theme.CrystalGlassWell
import com.example.ui.theme.CrystalIce
import com.example.ui.theme.EmeraldMist
import com.example.ui.theme.OutfitBodyFamily
import com.example.ui.theme.SoftCoralRose
import com.example.ui.theme.SpecularBorder
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarmChampagne
import com.example.ui.theme.tr
import java.util.Locale

/**
 * กราฟแนวโน้ม น้ำหนักตัว (Weight kg) เทียบ มวลกล้ามเนื้อ (SMM kg) และ เปอร์เซ็นต์ไขมัน (Body Fat %)
 */
@Composable
fun BodyCompTrendChart(
    summaries: List<DailySummary>,
    selectedDate: String,
    onSelectDate: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val points = remember(summaries) {
        summaries.filter { it.weightKg > 0.0 }.take(7).reversed()
    }
    if (points.isEmpty()) return

    val selectedIdxFromDate = points.indexOfFirst { it.date == selectedDate }
    var selectedIdx by remember(points, selectedDate) {
        mutableIntStateOf(if (selectedIdxFromDate >= 0) selectedIdxFromDate else points.lastIndex)
    }
    val activePoint = points.getOrNull(selectedIdx) ?: points.last()
    val firstPoint = points.first()
    val lastPoint = points.last()

    val weightDelta = lastPoint.weightKg - firstPoint.weightKg
    val smmDelta = lastPoint.smmKg - firstPoint.smmKg
    val fatDelta = lastPoint.bodyFatPct - firstPoint.bodyFatPct

    CrystalCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("body_comp_trend_chart"),
        cornerRadius = 24.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = tr("⚖️ BODY RECOMPOSITION TREND", "⚖️ BODY RECOMPOSITION TREND"),
                        color = CrystalIce,
                        fontFamily = ChillaxRoundedDisplayFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                    Text(
                        text = tr(
                            "กราฟน้ำหนัก เทียบกล้ามเนื้อ (SMM) & ไขมัน",
                            "Weight vs Muscle (SMM) & Body Fat %"
                        ),
                        color = TextPrimary,
                        fontFamily = ChillaxRoundedDisplayFamily,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                CrystalPill(
                    text = activePoint.weightSource.title,
                    accentColor = ClayLavender
                )
            }

            // 3 Delta Summary Pills (Weight, SMM, Body Fat %)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DeltaMetricBox(
                    label = tr("น้ำหนัก (Weight)", "Weight"),
                    currentValue = String.format(Locale.US, "%.1f kg", activePoint.weightKg),
                    deltaValue = formatSignedDelta(weightDelta, "kg"),
                    accentColor = CrystalIce,
                    isGoodWhenDown = true,
                    rawDelta = weightDelta,
                    modifier = Modifier.weight(1f)
                )
                DeltaMetricBox(
                    label = tr("กล้ามเนื้อ (SMM)", "Muscle (SMM)"),
                    currentValue = String.format(Locale.US, "%.1f kg", activePoint.smmKg),
                    deltaValue = formatSignedDelta(smmDelta, "kg"),
                    accentColor = EmeraldMist,
                    isGoodWhenDown = false,
                    rawDelta = smmDelta,
                    modifier = Modifier.weight(1f)
                )
                DeltaMetricBox(
                    label = tr("ไขมัน (Fat %)", "Body Fat %"),
                    currentValue = String.format(Locale.US, "%.1f%%", activePoint.bodyFatPct),
                    deltaValue = formatSignedDelta(fatDelta, "%"),
                    accentColor = WarmChampagne,
                    isGoodWhenDown = true,
                    rawDelta = fatDelta,
                    modifier = Modifier.weight(1f)
                )
            }

            // Legend
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SmallLegendDot(label = tr("น้ำหนัก (kg)", "Weight (kg)"), color = CrystalIce)
                SmallLegendDot(label = tr("กล้ามเนื้อ SMM (kg)", "SMM (kg)"), color = EmeraldMist)
                SmallLegendDot(label = tr("ไขมัน (%)", "Body Fat (%)"), color = SoftCoralRose)
            }

            // Multi-Line + Bar Canvas
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(ClaySurfaceBottom.copy(alpha = 0.75f))
                    .border(1.dp, SpecularBorder.copy(alpha = 0.2f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 12.dp, vertical = 14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val gridLineColor = SpecularBorder
                    val selectedNodeCenterColor = CrystalGlassWell
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(145.dp)
                    ) {
                        val w = size.width
                        val h = size.height
                        if (points.isEmpty() || w <= 0f || h <= 0f) return@Canvas

                        // Draw horizontal grid lines
                        val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
                        listOf(0.2f, 0.5f, 0.8f).forEach { frac ->
                            drawLine(
                                color = gridLineColor,
                                start = Offset(0f, h * frac),
                                end = Offset(w, h * frac),
                                strokeWidth = 1.dp.toPx(),
                                pathEffect = dash
                            )
                        }

                        val minWeight = (points.minOf { it.weightKg } - 1.5).coerceAtLeast(40.0)
                        val maxWeight = (points.maxOf { it.weightKg } + 1.5).coerceAtLeast(minWeight + 2.0)

                        val minSmm = (points.minOf { it.smmKg } - 1.5).coerceAtLeast(15.0)
                        val maxSmm = (points.maxOf { it.smmKg } + 1.5).coerceAtLeast(minSmm + 2.0)

                        val minFat = (points.minOf { it.bodyFatPct } - 2.0).coerceAtLeast(5.0)
                        val maxFat = (points.maxOf { it.bodyFatPct } + 2.0).coerceAtLeast(minFat + 3.0)

                        val slotWidth = w / points.size.coerceAtLeast(1)

                        val weightOffsets = mutableListOf<Offset>()
                        val smmOffsets = mutableListOf<Offset>()
                        val fatOffsets = mutableListOf<Offset>()

                        points.forEachIndexed { idx, pt ->
                            val cx = slotWidth * idx + slotWidth / 2f

                            // Highlight selected column
                            if (idx == selectedIdx) {
                                drawRoundRect(
                                    color = CrystalIce.copy(alpha = 0.12f),
                                    topLeft = Offset(cx - slotWidth * 0.42f, 0f),
                                    size = Size(slotWidth * 0.84f, h),
                                    cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                                )
                            }

                            // Weight normalized in top band (0.08 .. 0.42)
                            val wNorm = ((pt.weightKg - minWeight) / (maxWeight - minWeight)).toFloat().coerceIn(0f, 1f)
                            val wy = h * (0.42f - wNorm * 0.32f)
                            weightOffsets.add(Offset(cx, wy))

                            // SMM normalized in middle band (0.45 .. 0.72)
                            val sNorm = ((pt.smmKg - minSmm) / (maxSmm - minSmm)).toFloat().coerceIn(0f, 1f)
                            val sy = h * (0.72f - sNorm * 0.25f)
                            smmOffsets.add(Offset(cx, sy))

                            // Body Fat % normalized in lower band (0.65 .. 0.92)
                            val fNorm = ((pt.bodyFatPct - minFat) / (maxFat - minFat)).toFloat().coerceIn(0f, 1f)
                            val fy = h * (0.92f - fNorm * 0.24f)
                            fatOffsets.add(Offset(cx, fy))
                        }

                        fun drawSmoothLineAndDots(offsets: List<Offset>, lineColor: Color) {
                            if (offsets.size > 1) {
                                val path = Path().apply {
                                    moveTo(offsets.first().x, offsets.first().y)
                                    for (i in 1 until offsets.size) {
                                        lineTo(offsets[i].x, offsets[i].y)
                                    }
                                }
                                drawPath(
                                    path = path,
                                    color = lineColor,
                                    style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round)
                                )
                            }
                            offsets.forEachIndexed { idx, pt ->
                                val isSel = idx == selectedIdx
                                drawCircle(
                                    color = if (isSel) selectedNodeCenterColor else lineColor,
                                    radius = if (isSel) 5.5.dp.toPx() else 3.8.dp.toPx(),
                                    center = pt
                                )
                                if (isSel) {
                                    drawCircle(
                                        color = lineColor,
                                        radius = 3.2.dp.toPx(),
                                        center = pt
                                    )
                                }
                            }
                        }

                        drawSmoothLineAndDots(weightOffsets, CrystalIce)
                        drawSmoothLineAndDots(smmOffsets, EmeraldMist)
                        drawSmoothLineAndDots(fatOffsets, SoftCoralRose)
                    }

                    // Interactive X-Axis Date Selector Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        points.forEachIndexed { idx, pt ->
                            val isSel = idx == selectedIdx
                            val parts = pt.date.split("-")
                            val shortDate = if (parts.size == 3) "${parts[2]}/${parts[1]}" else pt.date.takeLast(5)
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isSel) CrystalIce.copy(alpha = 0.2f) else Color.Transparent)
                                    .clickable {
                                        selectedIdx = idx
                                        onSelectDate(pt.date)
                                    }
                                    .padding(vertical = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = shortDate,
                                    color = if (isSel) CrystalIce else TextSecondary,
                                    fontFamily = ChillaxRoundedDisplayFamily,
                                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 10.sp,
                                    maxLines = 1
                                )
                                Text(
                                    text = "${pt.weightKg}",
                                    color = if (isSel) TextPrimary else TextSecondary.copy(alpha = 0.75f),
                                    fontFamily = OutfitBodyFamily,
                                    fontSize = 9.sp,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // Selected Day Summary Footer
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "📅 ${activePoint.date}: ${activePoint.weightKg}kg • SMM ${activePoint.smmKg}kg • Fat ${activePoint.bodyFatPct}%",
                    color = TextPrimary,
                    fontFamily = OutfitBodyFamily,
                    fontSize = 11.sp,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "APT ${activePoint.aptCm}cm",
                    color = CrystalIce,
                    fontFamily = ChillaxRoundedDisplayFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp
                )
            }
        }
    }
}

/**
 * กราฟคะแนนการนอนหลับ & การฟื้นตัว HRV (Sleep Score & HRV Recovery 7-Day Trend)
 */
@Composable
fun SleepRecoveryTrendChart(
    summaries: List<DailySummary>,
    selectedDate: String,
    onSelectDate: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val points = remember(summaries) {
        summaries.take(7).reversed()
    }
    if (points.isEmpty()) return

    val activePoint = points.firstOrNull { it.date == selectedDate } ?: points.last()
    val avgHrv = points.map { it.sleepHrvMs }.average().toInt()
    val avgScore = points.map { it.sleepScore }.average().toInt()

    CrystalCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("sleep_recovery_trend_chart"),
        cornerRadius = 24.dp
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
                        text = "😴 RECOVERY & HRV TREND",
                        color = ClayLavender,
                        fontFamily = ChillaxRoundedDisplayFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                    Text(
                        text = tr(
                            "กราฟการนอนหลับ & ความแปรผันหัวใจ (HRV)",
                            "Sleep Score & HRV Recovery Trend"
                        ),
                        color = TextPrimary,
                        fontFamily = ChillaxRoundedDisplayFamily,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                CrystalPill(
                    text = "Avg HRV ${avgHrv}ms • Score $avgScore",
                    accentColor = ClayLavender
                )
            }

            // 7-Day Sleep Score & HRV Bar Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(ClaySurfaceBottom.copy(alpha = 0.75f))
                    .border(1.dp, SpecularBorder.copy(alpha = 0.2f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 10.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                points.forEach { pt ->
                    val isSelected = pt.date == activePoint.date
                    val parts = pt.date.split("-")
                    val shortDate = if (parts.size == 3) "${parts[2]}/${parts[1]}" else pt.date.takeLast(5)
                    val scoreRatio = (pt.sleepScore / 100f).coerceIn(0.2f, 1f)
                    val barColor = when {
                        pt.sleepScore >= 85 -> EmeraldMist
                        pt.sleepScore >= 75 -> CrystalIce
                        else -> WarmChampagne
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSelected) ClayLavender.copy(alpha = 0.16f) else Color.Transparent)
                            .clickable { onSelectDate(pt.date) }
                            .padding(vertical = 6.dp, horizontal = 2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "${pt.sleepHrvMs}ms",
                            color = ClayLavender,
                            fontFamily = OutfitBodyFamily,
                            fontSize = 9.sp,
                            maxLines = 1
                        )
                        Box(
                            modifier = Modifier
                                .height(64.dp)
                                .width(14.dp)
                                .clip(RoundedCornerShape(50))
                                .background(CrystalGlassWell),
                            contentAlignment = Alignment.BottomCenter
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height((64f * scoreRatio).dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(barColor)
                            )
                        }
                        Text(
                            text = "${pt.sleepScore}",
                            color = if (isSelected) TextPrimary else TextSecondary,
                            fontFamily = ChillaxRoundedDisplayFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp
                        )
                        Text(
                            text = shortDate,
                            color = if (isSelected) CrystalIce else TextSecondary,
                            fontFamily = OutfitBodyFamily,
                            fontSize = 9.sp,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DeltaMetricBox(
    label: String,
    currentValue: String,
    deltaValue: String,
    accentColor: Color,
    isGoodWhenDown: Boolean,
    rawDelta: Double,
    modifier: Modifier = Modifier
) {
    val deltaColor = when {
        kotlin.math.abs(rawDelta) < 0.05 -> TextSecondary
        isGoodWhenDown && rawDelta < 0 -> EmeraldMist
        !isGoodWhenDown && rawDelta > 0 -> EmeraldMist
        else -> WarmChampagne
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(ClaySurfaceBottom.copy(alpha = 0.85f))
            .border(1.dp, accentColor.copy(alpha = 0.3f), RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            color = TextSecondary,
            fontFamily = OutfitBodyFamily,
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = currentValue,
            color = accentColor,
            fontFamily = ChillaxRoundedDisplayFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            maxLines = 1
        )
        Text(
            text = "7d: $deltaValue",
            color = deltaColor,
            fontFamily = OutfitBodyFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 10.sp,
            maxLines = 1
        )
    }
}

@Composable
private fun SmallLegendDot(label: String, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            color = TextSecondary,
            fontFamily = OutfitBodyFamily,
            fontSize = 10.sp
        )
    }
}

private fun formatSignedDelta(delta: Double, unit: String): String {
    val sign = if (delta > 0.04) "+" else ""
    return String.format(Locale.US, "%s%.1f %s", sign, delta, unit)
}
