package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoGraph
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.health.CurveSummary
import com.example.data.local.MealEntity
import com.example.data.model.DailySummary
import com.example.data.model.EnergyStatus
import com.example.data.model.HealthConstants
import com.example.ui.components.BodyCompTrendChart
import com.example.ui.components.CrystalBadge
import com.example.ui.components.CrystalCard
import com.example.ui.components.CrystalPill
import com.example.ui.components.CrystalProgressBar
import com.example.ui.components.CrystalSectionHeader
import com.example.ui.components.CrystalSurfaceWell
import com.example.ui.components.PeriodEnergyNutritionSummary
import com.example.ui.components.SleepRecoveryTrendChart
import com.example.ui.components.TelemetryPeriodMode
import com.example.ui.components.WeeklyEnergyBalanceChart
import com.example.ui.components.WeeklyMacronutrientChart
import com.example.ui.components.formatNutrientNumber
import com.example.ui.theme.ChillaxRoundedDisplayFamily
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

@Composable
internal fun HeroEnergyBalanceCard(
    activePeriodSummary: PeriodEnergyNutritionSummary,
    currentSummary: DailySummary,
    isMultiPeriod: Boolean,
    exactIntake: Int,
    exactCarbs: Double,
    exactFat: Double,
    exactSugar: Double,
    exactSodium: Int,
    exactTef: Int,
    exactTdee: Int,
    exactNetBalance: Int,
    exactStatus: EnergyStatus,
    statusAccent: Color
) {
    CrystalCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("energy_balance_card"),
        cornerRadius = 26.dp,
        accentGlow = statusAccent
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = tr(
                            "CAL DEFICIT / สุทธิ • ${activePeriodSummary.periodTitleTh}",
                            "CAL DEFICIT / NET • ${activePeriodSummary.periodTitleEn}"
                        ),
                        color = TextSecondary,
                        fontFamily = OutfitBodyFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.4.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = if (exactNetBalance > 0) "+$exactNetBalance" else "$exactNetBalance",
                            color = statusAccent,
                            fontFamily = ChillaxRoundedDisplayFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 36.sp,
                            lineHeight = 38.sp
                        )
                        Text(
                            text = "kcal",
                            color = TextSecondary,
                            fontFamily = OutfitBodyFamily,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(bottom = 5.dp)
                        )
                    }
                    if (isMultiPeriod) {
                        val fatStr = String.format(Locale.US, "%+.2f kg", activePeriodSummary.estFatKg)
                        Text(
                            text = tr(
                                "เฉลี่ย ${if (activePeriodSummary.avgCalDeficit > 0) "+" else ""}${activePeriodSummary.avgCalDeficit} kcal/วัน • Est. Fat $fatStr",
                                "Avg ${if (activePeriodSummary.avgCalDeficit > 0) "+" else ""}${activePeriodSummary.avgCalDeficit} kcal/d • Est. Fat $fatStr"
                            ),
                            color = statusAccent.copy(alpha = 0.9f),
                            fontFamily = OutfitBodyFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                CrystalBadge(status = exactStatus)
            }

            val intakeRatio = if (exactTdee > 0) (exactIntake.toFloat() / exactTdee.toFloat()).coerceIn(0f, 1.3f) else 0f
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                CrystalProgressBar(
                    progress = intakeRatio.coerceIn(0f, 1f),
                    accentColor = statusAccent,
                    height = 8.dp
                )
                Text(
                    text = if (isMultiPeriod) {
                        tr(
                            "รวม ${activePeriodSummary.daysCount} วัน • Active ${activePeriodSummary.activeBurn} + TEF $exactTef kcal • ${activePeriodSummary.mealsCount} มื้อ",
                            "${activePeriodSummary.daysCount} days • Active ${activePeriodSummary.activeBurn} + TEF $exactTef kcal • ${activePeriodSummary.mealsCount} meals"
                        )
                    } else {
                        tr(
                            "BMR ${currentSummary.bmrKcal} + NEAT ${HealthConstants.NEAT_KCAL} + TEF $exactTef + Active ${currentSummary.activeBurnKcal} kcal",
                            "BMR ${currentSummary.bmrKcal} + NEAT ${HealthConstants.NEAT_KCAL} + TEF $exactTef + Active ${currentSummary.activeBurnKcal} kcal"
                        )
                    },
                    color = TextTertiary,
                    fontFamily = OutfitBodyFamily,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HeroMetricWell(
                    label = tr("Cal In (รับเข้า)", "Cal In"),
                    value = "$exactIntake",
                    sub = if (isMultiPeriod) {
                        tr("เฉลี่ย ${activePeriodSummary.avgCalIn}/วัน", "avg ${activePeriodSummary.avgCalIn}/d")
                    } else {
                        "C ${formatNutrientNumber(exactCarbs)} • F ${formatNutrientNumber(exactFat)}"
                    },
                    accent = CrystalIceLight,
                    modifier = Modifier.weight(1f)
                )
                HeroMetricWell(
                    label = tr("Cal Out (เผาผลาญ)", "Cal Out"),
                    value = "$exactTdee",
                    sub = if (isMultiPeriod) {
                        tr("เฉลี่ย ${activePeriodSummary.avgCalOut}/วัน", "avg ${activePeriodSummary.avgCalOut}/d")
                    } else {
                        "TEF +$exactTef kcal"
                    },
                    accent = WarmChampagne,
                    modifier = Modifier.weight(1f)
                )
                HeroMetricWell(
                    label = if (isMultiPeriod) tr("โซเดียม/วัน", "Na / day") else tr("โซเดียม", "Sodium"),
                    value = "$exactSodium",
                    sub = "mg • ${tr("น้ำตาล", "Sug")} ${formatNutrientNumber(exactSugar)}g",
                    accent = if (exactSodium > HealthConstants.MAX_SODIUM_MG) SoftCoralRose else EmeraldMist,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
internal fun BentoMetricsRow(
    isMultiPeriod: Boolean,
    exactProtein: Double,
    proteinTarget: Double,
    proteinPct: Float,
    proteinRemaining: Double,
    activePeriodSummary: PeriodEnergyNutritionSummary,
    currentSummary: DailySummary,
    onNavigateToNutrition: () -> Unit,
    onOpenInsights: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CrystalCard(
            modifier = Modifier.weight(1f),
            cornerRadius = 22.dp,
            accentGlow = if (exactProtein >= proteinTarget) EmeraldMist else CrystalIce,
            onClick = onNavigateToNutrition
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isMultiPeriod) tr("โปรตีนเฉลี่ย/วัน", "Avg Protein/d") else tr("โปรตีนวันนี้", "Protein"),
                        color = TextSecondary,
                        fontFamily = OutfitBodyFamily,
                        fontSize = 11.sp
                    )
                    CrystalPill(
                        text = "${(proteinPct * 100).toInt()}%",
                        accentColor = if (exactProtein >= proteinTarget) EmeraldMist else CrystalIce
                    )
                }
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = formatNutrientNumber(exactProtein),
                        color = if (exactProtein >= proteinTarget) EmeraldMist else CrystalIceLight,
                        fontFamily = ChillaxRoundedDisplayFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 24.sp
                    )
                    Text(
                        text = "/ ${HealthConstants.TARGET_PROTEIN_G}g",
                        color = TextTertiary,
                        fontFamily = OutfitBodyFamily,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(bottom = 3.dp)
                    )
                }
                CrystalProgressBar(
                    progress = proteinPct,
                    accentColor = if (exactProtein >= proteinTarget) EmeraldMist else CrystalIce,
                    height = 7.dp
                )
                Text(
                    text = if (isMultiPeriod) {
                        tr(
                            "ถึงเป้า ${activePeriodSummary.proteinGoalDays}/${activePeriodSummary.daysCount} วัน • รวม ${formatNutrientNumber(activePeriodSummary.proteinG)}g",
                            "Goal ${activePeriodSummary.proteinGoalDays}/${activePeriodSummary.daysCount}d • Total ${formatNutrientNumber(activePeriodSummary.proteinG)}g"
                        )
                    } else if (proteinRemaining <= 0.5) {
                        tr("ถึงเป้ากล้ามเนื้อแล้ว", "Daily target achieved")
                    } else {
                        tr("ขาดอีก ${formatNutrientNumber(proteinRemaining)}g", "${formatNutrientNumber(proteinRemaining)}g remaining")
                    },
                    color = if (proteinRemaining <= 0.5) EmeraldMist else TextSecondary,
                    fontFamily = OutfitBodyFamily,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        CrystalCard(
            modifier = Modifier
                .weight(1f)
                .testTag("weight_kpi_card"),
            cornerRadius = 22.dp,
            accentGlow = CrystalViolet,
            onClick = onOpenInsights
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = tr("ร่างกาย & APT", "Body & APT"),
                        color = TextSecondary,
                        fontFamily = OutfitBodyFamily,
                        fontSize = 11.sp
                    )
                    Box(modifier = Modifier.testTag("apt_kpi_card")) {
                        CrystalPill(
                            text = "APT ${String.format(Locale.US, "%.1f", currentSummary.aptCm)}",
                            accentColor = CrystalViolet
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = String.format(Locale.US, "%.1f", currentSummary.weightKg),
                        color = TextPrimary,
                        fontFamily = ChillaxRoundedDisplayFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 24.sp
                    )
                    Text(
                        text = "kg",
                        color = TextTertiary,
                        fontFamily = OutfitBodyFamily,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(bottom = 3.dp)
                    )
                }
                Text(
                    text = "Fat ${String.format(Locale.US, "%.1f", currentSummary.bodyFatPct)}% • SMM ${String.format(Locale.US, "%.1f", currentSummary.smmKg)}kg",
                    color = TextSecondary,
                    fontFamily = OutfitBodyFamily,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "HRV ${currentSummary.sleepHrvMs}ms • Sleep ${currentSummary.sleepScore}",
                    color = CrystalViolet,
                    fontFamily = OutfitBodyFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
internal fun MedicalQuickAccessBanner(
    onOpenMedical: () -> Unit
) {
    CrystalCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("medical_quick_access_card"),
        cornerRadius = 20.dp,
        accentGlow = SoftCoralRose,
        onClick = onOpenMedical
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f).padding(end = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = tr("🏥 ประวัติแพทย์ ยา วัคซีน แล็บ & บัตรฉุกเฉิน ICE", "🏥 Medical, Meds, Vaccines, Labs & 2-Sec ICE"),
                    color = TextPrimary,
                    fontFamily = ChillaxRoundedDisplayFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = tr("แตะเพื่อดูประวัติรักษา เคลมประกัน & ข้อมูลฉุกเฉินออฟไลน์", "Tap for clinical visits, insurance claims & offline ICE card"),
                    color = TextSecondary,
                    fontFamily = OutfitBodyFamily,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            CrystalPill(
                text = tr("เปิดดู", "Open"),
                accentColor = SoftCoralRose
            )
        }
    }
}

@Composable
internal fun WorkoutCurveQuickBanner(
    latestSummary: CurveSummary?,
    onOpenWorkoutCurve: () -> Unit
) {
    // Shown only once at least one curve has been synced/cached, so the dashboard stays uncluttered.
    if (latestSummary == null) return
    CrystalCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("workout_curve_quick_banner"),
        cornerRadius = 20.dp,
        accentGlow = CrystalIce,
        onClick = onOpenWorkoutCurve
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f).padding(end = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = tr("📈 วิเคราะห์กราฟวิ่งล่าสุด", "📈 Latest Workout Curve"),
                    color = TextPrimary,
                    fontFamily = ChillaxRoundedDisplayFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = curveBannerSubtitle(latestSummary),
                    color = TextSecondary,
                    fontFamily = OutfitBodyFamily,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            CrystalPill(
                text = tr("ดูกราฟ", "Inspect"),
                accentColor = CrystalIce
            )
        }
    }
}

@Composable
internal fun AnalyticsHubSection(
    periodMode: TelemetryPeriodMode,
    selectedChartTab: Int,
    onSelectChartTab: (Int) -> Unit,
    chartSummaries: List<DailySummary>,
    allMeals: List<MealEntity>,
    selectedDate: String,
    onSelectDate: (String) -> Unit,
    onOpenAiSnap: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        CrystalSectionHeader(
            title = when (periodMode) {
                TelemetryPeriodMode.WEEKLY -> tr("วิเคราะห์แนวโน้มรายสัปดาห์", "Weekly Telemetry Analytics")
                TelemetryPeriodMode.MONTHLY -> tr("วิเคราะห์แนวโน้มรายเดือน", "Monthly Telemetry Analytics")
                TelemetryPeriodMode.DAILY -> tr("วิเคราะห์แนวโน้ม 7 วัน", "7-Day Telemetry Analytics")
            },
            subtitle = tr("สลับดูกราฟพลังงาน มาโคร ร่างกาย และการนอน", "Switch between Energy, Macros, Body & Sleep"),
            icon = Icons.Filled.AutoGraph,
            accentColor = CrystalIce
        )

        val chartTabs = listOf(
            tr("พลังงาน", "Energy"),
            tr("มาโคร", "Macros"),
            tr("ร่างกาย", "Body"),
            tr("การนอน", "Sleep")
        )
        CrystalSurfaceWell(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 16.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                chartTabs.forEachIndexed { idx, label ->
                    val isActive = selectedChartTab == idx
                    val bg by animateColorAsState(
                        targetValue = if (isActive) CrystalIce else Color.Transparent,
                        animationSpec = tween(200),
                        label = "chart_tab_bg"
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(bg)
                            .clickable { onSelectChartTab(idx) }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            color = if (isActive) TextOnCrystal else TextSecondary,
                            fontFamily = ChillaxRoundedDisplayFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        AnimatedContent(
            targetState = selectedChartTab,
            transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(180)) },
            label = "dashboard_chart_switcher"
        ) { tab ->
            when (tab) {
                0 -> WeeklyEnergyBalanceChart(summaries = chartSummaries)
                1 -> WeeklyMacronutrientChart(
                    summaries = chartSummaries,
                    allMeals = allMeals,
                    selectedDate = selectedDate,
                    onSelectDate = onSelectDate,
                    onOpenCameraTracker = onOpenAiSnap
                )
                2 -> BodyCompTrendChart(
                    summaries = chartSummaries,
                    selectedDate = selectedDate,
                    onSelectDate = onSelectDate
                )
                else -> SleepRecoveryTrendChart(
                    summaries = chartSummaries,
                    selectedDate = selectedDate,
                    onSelectDate = onSelectDate
                )
            }
        }
    }
}
