package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.health.CurveSummary
import com.example.data.local.MealEntity
import com.example.data.model.DailySummary
import com.example.ui.components.CrystalCard
import com.example.ui.components.CrystalProgressBar
import com.example.ui.theme.ChillaxRoundedDisplayFamily
import com.example.ui.theme.CrystalDivider
import com.example.ui.theme.CrystalGlassElevated
import com.example.ui.theme.CrystalGlassSurface
import com.example.ui.theme.GotoincAmber
import com.example.ui.theme.GotoincIndigo
import com.example.ui.theme.GotoincLime
import com.example.ui.theme.GotoincOrange
import com.example.ui.theme.GotoincRose
import com.example.ui.theme.GotoincSky
import com.example.ui.theme.GotoincSparkAmberBottom
import com.example.ui.theme.GotoincSparkAmberTop
import com.example.ui.theme.GotoincSparkBlueBottom
import com.example.ui.theme.GotoincSparkBlueTop
import com.example.ui.theme.GotoincSparkPinkBottom
import com.example.ui.theme.GotoincSparkPinkTop
import com.example.ui.theme.OutfitBodyFamily
import com.example.ui.theme.SpecularBorder
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.tr
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Gotoinc 3-Card Real-Time KPI Sparkline Bento Strip (Calories, Protein, Heart Rate / Burn).
 */
@Composable
internal fun GotoincKpiSparklineStrip(
    dailySummaries: List<DailySummary>,
    exactIntake: Int,
    exactTdee: Int,
    exactProtein: Double,
    proteinTarget: Double,
    currentSummary: DailySummary,
    latestCurveSummary: CurveSummary?,
    onNavigateToNutrition: () -> Unit,
    onOpenWorkoutCurve: () -> Unit
) {
    val history = dailySummaries.take(7).reversed()
    val calPoints = history.map { it.intakeKcal.toFloat() }.ifEmpty { listOf(1650f, 1820f, 1740f, exactIntake.toFloat()) }
    val proteinPoints = history.map { it.proteinG.toFloat() }.ifEmpty { listOf(95f, 110f, 118f, exactProtein.toFloat()) }
    val hrVal = latestCurveSummary?.session?.avgHr
        ?: if (currentSummary.sleepHrvMs > 0) currentSummary.sleepHrvMs else currentSummary.activeBurnKcal
    val hrUnit = when {
        latestCurveSummary?.session?.avgHr != null -> "bpm"
        currentSummary.sleepHrvMs > 0 -> "ms HRV"
        else -> "kcal"
    }
    val hrTitle = when {
        latestCurveSummary?.session?.avgHr != null -> tr("หัวใจเฉลี่ย", "Heart rate")
        currentSummary.sleepHrvMs > 0 -> tr("การฟื้นตัว HRV", "Sleep HRV")
        else -> tr("เผาผลาญกิจกรรม", "Active burn")
    }
    val hrPoints = history.map {
        when {
            it.sleepHrvMs > 0 -> it.sleepHrvMs.toFloat()
            it.activeBurnKcal > 0 -> it.activeBurnKcal.toFloat()
            else -> 65f
        }
    }.ifEmpty { listOf(64f, 70f, 68f, hrVal.toFloat()) }

    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("gotoinc_kpi_sparkline_strip"),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            GotoincSparklineKpiCard(
                title = tr("แคลอรี่", "Calories"),
                value = "$exactIntake",
                unit = "kcal",
                subLabel = tr("เป้า $exactTdee", "of $exactTdee"),
                icon = Icons.Filled.LocalFireDepartment,
                lineColor = GotoincSky,
                topColor = GotoincSparkBlueTop,
                bottomColor = GotoincSparkBlueBottom,
                points = calPoints,
                onClick = onNavigateToNutrition
            )
        }
        item {
            GotoincSparklineKpiCard(
                title = tr("โปรตีน", "Protein"),
                value = "${exactProtein.roundToInt()}",
                unit = "g",
                subLabel = tr("เป้า ${proteinTarget.roundToInt()}g", "of ${proteinTarget.roundToInt()}g"),
                icon = Icons.Filled.Bolt,
                lineColor = GotoincOrange,
                topColor = GotoincSparkAmberTop,
                bottomColor = GotoincSparkAmberBottom,
                points = proteinPoints,
                onClick = onNavigateToNutrition
            )
        }
        item {
            GotoincSparklineKpiCard(
                title = hrTitle,
                value = "$hrVal",
                unit = hrUnit,
                subLabel = latestCurveSummary?.session?.distM?.let {
                    String.format(Locale.US, "%.1f km run", it / 1000.0)
                } ?: currentSummary.workoutTitle,
                icon = Icons.Filled.Favorite,
                lineColor = GotoincRose,
                topColor = GotoincSparkPinkTop,
                bottomColor = GotoincSparkPinkBottom,
                points = hrPoints,
                onClick = onOpenWorkoutCurve
            )
        }
    }
}

@Composable
private fun GotoincSparklineKpiCard(
    title: String,
    value: String,
    unit: String,
    subLabel: String,
    icon: ImageVector,
    lineColor: Color,
    topColor: Color,
    bottomColor: Color,
    points: List<Float>,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(22.dp)
    val tnum = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")

    Box(
        modifier = Modifier
            .width(142.dp)
            .height(142.dp)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(topColor, bottomColor)))
            .border(1.dp, lineColor.copy(alpha = 0.28f), shape)
            .clickable(onClick = onClick)
    ) {
        // Smooth Bezier area sparkline behind KPI values
        val normalized = normalizeSparkPoints(points)
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 42.dp, bottom = 26.dp)
        ) {
            if (normalized.size < 2 || size.width <= 1f || size.height <= 1f) return@Canvas
            val w = size.width
            val h = size.height
            val stepX = w / (normalized.size - 1).coerceAtLeast(1)
            val coords = normalized.mapIndexed { idx, v ->
                Offset(
                    x = idx * stepX,
                    y = h * (1f - v.coerceIn(0.08f, 0.92f))
                )
            }
            val linePath = Path().apply {
                moveTo(coords.first().x, coords.first().y)
                for (i in 1 until coords.size) {
                    val prev = coords[i - 1]
                    val cur = coords[i]
                    val midX = (prev.x + cur.x) / 2f
                    cubicTo(midX, prev.y, midX, cur.y, cur.x, cur.y)
                }
            }
            val fillPath = Path().apply {
                addPath(linePath)
                lineTo(coords.last().x, h)
                lineTo(coords.first().x, h)
                close()
            }
            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(lineColor.copy(alpha = 0.34f), lineColor.copy(alpha = 0.02f))
                )
            )
            drawPath(
                path = linePath,
                color = lineColor,
                style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    color = TextPrimary.copy(alpha = 0.88f),
                    fontFamily = OutfitBodyFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(lineColor.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = lineColor,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            Column {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = value,
                        color = TextPrimary,
                        fontFamily = ChillaxRoundedDisplayFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 23.sp,
                        lineHeight = 25.sp,
                        style = tnum
                    )
                    Text(
                        text = unit,
                        color = TextSecondary,
                        fontFamily = OutfitBodyFamily,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(bottom = 2.dp)
                    )
                }
                Text(
                    text = subLabel,
                    color = TextSecondary,
                    fontFamily = OutfitBodyFamily,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private fun normalizeSparkPoints(raw: List<Float>): List<Float> {
    val safe = if (raw.size >= 2) raw else listOf(1f, 1.2f, 1.1f, 1.3f)
    val min = safe.minOrNull() ?: 0f
    val max = safe.maxOrNull() ?: 1f
    val span = (max - min).takeIf { it > 0.001f } ?: 1f
    return safe.map { ((it - min) / span) * 0.72f + 0.16f }
}

/**
 * Gotoinc "Your schedule • In progress" Interactive Daily Checklist Card.
 */
@Composable
internal fun GotoincDailyScheduleCard(
    waterIntakeMl: Int,
    exactProtein: Double,
    proteinTarget: Double,
    exactIntake: Int,
    exactTdee: Int,
    todayMeals: List<MealEntity>,
    currentSummary: DailySummary,
    latestCurveSummary: CurveSummary?,
    onAddWater: (Int) -> Unit,
    onOpenQuickAddMeal: () -> Unit,
    onOpenAiSnap: () -> Unit,
    onNavigateToNutrition: () -> Unit,
    onOpenWorkoutCurve: () -> Unit
) {
    CrystalCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("gotoinc_schedule_card"),
        cornerRadius = 24.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("เป้าหมายประจำวัน", "Your schedule"),
                        color = TextPrimary,
                        fontFamily = ChillaxRoundedDisplayFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Schedule,
                            contentDescription = null,
                            tint = GotoincOrange,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = tr("กำลังดำเนินการวันนี้", "In progress"),
                            color = TextSecondary,
                            fontFamily = OutfitBodyFamily,
                            fontSize = 11.sp
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(GotoincOrange.copy(alpha = 0.12f))
                        .border(1.25.dp, GotoincOrange, CircleShape)
                        .clickable(onClick = onOpenQuickAddMeal),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = tr("เพิ่มรายการ", "Quick Add"),
                        tint = GotoincOrange,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            GotoincScheduleTaskRow(
                icon = Icons.Filled.WaterDrop,
                iconTint = GotoincIndigo,
                title = tr("ดื่มน้ำ (+250 ml)", "Drink water (+250 ml)"),
                progress = (waterIntakeMl / 3000f).coerceIn(0f, 1f),
                progressText = "$waterIntakeMl",
                targetText = tr("จาก 3,000 ml", "of 3,000 ml"),
                onClick = { onAddWater(250) }
            )

            GotoincScheduleTaskRow(
                icon = Icons.Filled.Bolt,
                iconTint = GotoincOrange,
                title = tr("โปรตีนวันนี้", "Protein intake"),
                progress = (exactProtein / proteinTarget.coerceAtLeast(1.0)).toFloat().coerceIn(0f, 1f),
                progressText = "${exactProtein.roundToInt()}",
                targetText = tr("จาก ${proteinTarget.roundToInt()} g", "of ${proteinTarget.roundToInt()} g"),
                onClick = onOpenAiSnap
            )

            GotoincScheduleTaskRow(
                icon = Icons.Filled.LocalFireDepartment,
                iconTint = GotoincLime,
                title = tr("งบแคลอรี่วันนี้", "Calorie target"),
                progress = (exactIntake / exactTdee.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f),
                progressText = "$exactIntake",
                targetText = tr("จาก $exactTdee kcal", "of $exactTdee kcal"),
                onClick = onNavigateToNutrition
            )

            GotoincScheduleTaskRow(
                icon = Icons.Filled.Restaurant,
                iconTint = GotoincAmber,
                title = tr("บันทึกมื้ออาหาร", "Log meals"),
                progress = (todayMeals.size / 4f).coerceIn(0f, 1f),
                progressText = "${todayMeals.size}",
                targetText = tr("จาก 4 มื้อ", "of 4 meals"),
                onClick = onOpenQuickAddMeal
            )

            val runDistLabel = latestCurveSummary?.session?.distM?.let {
                String.format(Locale.US, "%.1f km", it / 1000.0)
            }
            GotoincScheduleTaskRow(
                icon = Icons.AutoMirrored.Filled.DirectionsRun,
                iconTint = GotoincSky,
                title = tr("ฝึกซ้อม & วิ่ง", "Training & Run"),
                progress = if (currentSummary.activeBurnKcal > 0) (currentSummary.activeBurnKcal / 450f).coerceIn(0f, 1f) else 0f,
                progressText = "${currentSummary.activeBurnKcal} kcal",
                targetText = runDistLabel ?: currentSummary.workoutTitle.take(18),
                onClick = onOpenWorkoutCurve
            )
        }
    }
}

@Composable
private fun GotoincScheduleTaskRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    progress: Float,
    progressText: String,
    targetText: String,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    val tnum = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(CrystalGlassElevated)
            .border(1.dp, SpecularBorder, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(CrystalGlassSurface)
                        .border(1.dp, iconTint.copy(alpha = 0.35f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Text(
                    text = title,
                    color = TextPrimary,
                    fontFamily = OutfitBodyFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = progressText,
                    color = TextPrimary,
                    fontFamily = ChillaxRoundedDisplayFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    style = tnum
                )
                Text(
                    text = targetText,
                    color = TextTertiary,
                    fontFamily = OutfitBodyFamily,
                    fontSize = 11.sp,
                    maxLines = 1
                )
            }
        }

        CrystalProgressBar(
            progress = progress,
            accentColor = iconTint,
            height = 4.dp,
            trackColor = CrystalDivider
        )
    }
}
