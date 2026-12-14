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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoGraph
import androidx.compose.material3.LocalTextStyle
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
import kotlin.math.abs

@Composable
internal fun HeroEnergyBalanceCard(
    activePeriodSummary: PeriodEnergyNutritionSummary,
    currentSummary: DailySummary,
    isMultiPeriod: Boolean,
    exactIntake: Int,
    exactProtein: Double,
    proteinRemaining: Double,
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
    val remainingBudget = exactTdee - exactIntake
    val tabularStyle = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")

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
            verticalArrangement = Arrangement.spacedBy(13.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = tr(
                            "งบแคลอรี่ & สุทธิ • ${activePeriodSummary.periodTitleTh}",
                            "CALORIE BUDGET & NET • ${activePeriodSummary.periodTitleEn}"
                        ),
                        color = TextSecondary,
                        fontFamily = OutfitBodyFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.3.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = if (remainingBudget >= 0) {
                                tr("เหลือ $remainingBudget", "$remainingBudget left")
                            } else {
                                tr("เกิน +${abs(remainingBudget)}", "+${abs(remainingBudget)} over")
                            },
                            color = statusAccent,
                            fontFamily = ChillaxRoundedDisplayFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 32.sp,
                            lineHeight = 36.sp,
                            style = tabularStyle
                        )
                        Text(
                            text = "kcal",
                            color = TextSecondary,
                            fontFamily = OutfitBodyFamily,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                    }
                    val netText = if (exactNetBalance > 0) "+$exactNetBalance" else "$exactNetBalance"
                    val fatStr = String.format(Locale.US, "%+.2f kg", activePeriodSummary.estFatKg)
                    Text(
                        text = if (isMultiPeriod) {
                            tr(
                                "สุทธิ $netText kcal (เฉลี่ย ${if (activePeriodSummary.avgCalDeficit > 0) "+" else ""}${activePeriodSummary.avgCalDeficit}/วัน) • ไขมัน $fatStr",
                                "Net $netText kcal (Avg ${activePeriodSummary.avgCalDeficit}/d) • Est. Fat $fatStr"
                            )
                        } else {
                            tr(
                                "แคลอรี่สุทธิ $netText kcal • คาดการณ์ไขมัน $fatStr",
                                "Net balance $netText kcal • Est. Fat $fatStr"
                            )
                        },
                        color = TextSecondary,
                        fontFamily = OutfitBodyFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        style = tabularStyle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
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
                            "TDEE รวม ${activePeriodSummary.daysCount} วัน = BMR + NEAT + TEF $exactTef + Active ${activePeriodSummary.activeBurn} kcal (${activePeriodSummary.mealsCount} มื้อ)",
                            "TDEE (${activePeriodSummary.daysCount}d) = BMR + NEAT + TEF $exactTef + Active ${activePeriodSummary.activeBurn} kcal (${activePeriodSummary.mealsCount} meals)"
                        )
                    } else {
                        tr(
                            "TDEE = BMR ${currentSummary.bmrKcal} + NEAT ${HealthConstants.NEAT_KCAL} + TEF $exactTef + Active ${currentSummary.activeBurnKcal} kcal",
                            "TDEE = BMR ${currentSummary.bmrKcal} + NEAT ${HealthConstants.NEAT_KCAL} + TEF $exactTef + Active ${currentSummary.activeBurnKcal} kcal"
                        )
                    },
                    color = TextTertiary,
                    fontFamily = OutfitBodyFamily,
                    fontSize = 10.sp,
                    style = tabularStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Primary Priority Trio: Cal In, Cal Out (TDEE), and Protein Target
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HeroMetricWell(
                    label = tr("รับเข้า (Cal In)", "Cal In"),
                    value = "$exactIntake",
                    sub = if (isMultiPeriod) {
                        tr("เฉลี่ย ${activePeriodSummary.avgCalIn}/วัน", "avg ${activePeriodSummary.avgCalIn}/d")
                    } else {
                        tr("${activePeriodSummary.mealsCount} มื้อวันนี้", "${activePeriodSummary.mealsCount} meals")
                    },
                    accent = CrystalIceLight,
                    modifier = Modifier.weight(1f)
                )
                HeroMetricWell(
                    label = tr("เผาผลาญ (TDEE)", "TDEE Out"),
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
                    label = tr("โปรตีนหลัก", "Protein"),
                    value = "${formatNutrientNumber(exactProtein)}g",
                    sub = if (proteinRemaining <= 0.5) {
                        tr("ครบ ${HealthConstants.TARGET_PROTEIN_G}g แล้ว", "Goal met")
                    } else {
                        tr("ขาดอีก ${formatNutrientNumber(proteinRemaining)}g", "${formatNutrientNumber(proteinRemaining)}g left")
                    },
                    accent = EmeraldMist,
                    modifier = Modifier.weight(1f)
                )
            }

            // Quiet Demoted Secondary Macros & Micronutrients
            Text(
                text = tr(
                    "สารอาหารรอง: คาร์บ ${formatNutrientNumber(exactCarbs)}g • ไขมัน ${formatNutrientNumber(exactFat)}g • น้ำตาล ${formatNutrientNumber(exactSugar)}g • โซเดียม $exactSodium mg",
                    "Secondary: Carbs ${formatNutrientNumber(exactCarbs)}g • Fat ${formatNutrientNumber(exactFat)}g • Sugar ${formatNutrientNumber(exactSugar)}g • Na $exactSodium mg"
                ),
                color = TextTertiary,
                fontFamily = OutfitBodyFamily,
                fontSize = 11.sp,
                style = tabularStyle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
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
    val tabularStyle = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CrystalCard(
            modifier = Modifier
                .weight(1f)
                .defaultMinSize(minHeight = 48.dp),
            cornerRadius = 22.dp,
            accentGlow = EmeraldMist,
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
                        text = if (isMultiPeriod) tr("โปรตีนเฉลี่ย/วัน", "Avg Protein/d") else tr("เป้าหมายโปรตีน", "Protein Target"),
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
                        color = EmeraldMist,
                        fontFamily = ChillaxRoundedDisplayFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 26.sp,
                        style = tabularStyle
                    )
                    Text(
                        text = "/ ${HealthConstants.TARGET_PROTEIN_G} g",
                        color = TextTertiary,
                        fontFamily = OutfitBodyFamily,
                        fontSize = 12.sp,
                        style = tabularStyle,
                        modifier = Modifier.padding(bottom = 3.dp)
                    )
                }
                CrystalProgressBar(
                    progress = proteinPct,
                    accentColor = EmeraldMist,
                    height = 8.dp
                )
                Text(
                    text = if (isMultiPeriod) {
                        tr(
                            "ถึงเป้า ${activePeriodSummary.proteinGoalDays}/${activePeriodSummary.daysCount} วัน • รวม ${formatNutrientNumber(activePeriodSummary.proteinG)}g",
                            "Goal ${activePeriodSummary.proteinGoalDays}/${activePeriodSummary.daysCount}d • Total ${formatNutrientNumber(activePeriodSummary.proteinG)}g"
                        )
                    } else if (proteinRemaining <= 0.5) {
                        tr("ครบเป้ากล้ามเนื้อวันนี้แล้ว", "Daily target achieved")
                    } else {
                        tr("ขาดอีก ${formatNutrientNumber(proteinRemaining)} g", "${formatNutrientNumber(proteinRemaining)}g remaining")
                    },
                    color = if (proteinRemaining <= 0.5) EmeraldMist else TextSecondary,
                    fontFamily = OutfitBodyFamily,
                    fontSize = 11.sp,
                    style = tabularStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        CrystalCard(
            modifier = Modifier
                .weight(1f)
                .defaultMinSize(minHeight = 48.dp)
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
                        fontSize = 24.sp,
                        style = tabularStyle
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
                    style = tabularStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "HRV ${currentSummary.sleepHrvMs}ms • Sleep ${currentSummary.sleepScore}",
                    color = CrystalViolet,
                    fontFamily = OutfitBodyFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.sp,
                    style = tabularStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
internal fun WorkoutCurveQuickBanner(
    latestSummary: CurveSummary?,
    onOpenWorkoutCurve: () -> Unit
) {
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
                    text = tr("📈 วิเคราะห์กราฟวิ่งล่าสุดในแคช", "📈 Latest Workout Curve"),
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
                    style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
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
                            .defaultMinSize(minHeight = 48.dp)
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
