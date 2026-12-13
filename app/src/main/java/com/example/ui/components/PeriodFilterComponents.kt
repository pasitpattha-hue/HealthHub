package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.MealEntity
import com.example.data.model.DailySummary
import com.example.data.model.EnergyStatus
import com.example.data.model.HealthConstants
import com.example.ui.theme.ChillaxRoundedDisplayFamily
import com.example.ui.theme.CrystalGlassElevated
import com.example.ui.theme.CrystalGlassWell
import com.example.ui.theme.CrystalIce
import com.example.ui.theme.CrystalIceLight
import com.example.ui.theme.CrystalRimBottom
import com.example.ui.theme.CrystalRimTop
import com.example.ui.theme.EmeraldMist
import com.example.ui.theme.OutfitBodyFamily
import com.example.ui.theme.SoftCoralRose
import com.example.ui.theme.TextOnCrystal
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.WarmChampagne
import com.example.ui.theme.tr
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.Locale
import kotlin.math.round
import kotlin.math.roundToInt

enum class TelemetryPeriodMode {
    DAILY,
    WEEKLY,
    MONTHLY
}

data class PeriodOption(
    val key: String,
    val labelTh: String,
    val labelEn: String,
    val shortLabel: String,
    val subLabel: String,
    val dates: List<String>,
    val status: EnergyStatus
)

data class PeriodEnergyNutritionSummary(
    val mode: TelemetryPeriodMode,
    val periodTitleTh: String,
    val periodTitleEn: String,
    val daysCount: Int,
    val mealsCount: Int,
    val calIn: Int,
    val calOut: Int,
    val calDeficit: Int,
    val avgCalIn: Int,
    val avgCalOut: Int,
    val avgCalDeficit: Int,
    val activeBurn: Int,
    val tef: Int,
    val estFatKg: Double,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
    val sugarG: Double,
    val fiberG: Double,
    val sodiumMg: Int,
    val avgProteinG: Double,
    val avgCarbsG: Double,
    val avgFatG: Double,
    val avgSugarG: Double,
    val avgFiberG: Double,
    val avgSodiumMg: Int,
    val proteinGoalDays: Int,
    val status: EnergyStatus,
    val mealsInPeriod: List<MealEntity>
)

private val THAI_MONTHS_SHORT = listOf(
    "ม.ค.", "ก.พ.", "มี.ค.", "เม.ย.", "พ.ค.", "มิ.ย.",
    "ก.ค.", "ส.ค.", "ก.ย.", "ต.ค.", "พ.ย.", "ธ.ค."
)

private val EN_MONTHS_SHORT = listOf(
    "Jan", "Feb", "Mar", "Apr", "May", "Jun",
    "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
)

fun buildWeeklyPeriods(
    summaries: List<DailySummary>,
    allMeals: List<MealEntity> = emptyList()
): List<PeriodOption> {
    val allDates = (summaries.map { it.date } + allMeals.map { it.date }).distinct().sortedDescending()
    if (allDates.isEmpty()) return emptyList()

    val summaryMap = summaries.associateBy { it.date }
    val grouped = linkedMapOf<LocalDate, MutableList<String>>()
    for (iso in allDates) {
        val parsed = runCatching { LocalDate.parse(iso) }.getOrNull() ?: continue
        val monday = parsed.with(DayOfWeek.MONDAY)
        grouped.getOrPut(monday) { mutableListOf() }.add(iso)
    }

    return grouped.entries
        .sortedByDescending { it.key }
        .map { (monday, dates) ->
            val sunday = monday.plusDays(6)
            val shortStart = String.format(Locale.US, "%02d/%02d", monday.dayOfMonth, monday.monthValue)
            val shortEnd = String.format(Locale.US, "%02d/%02d", sunday.dayOfMonth, sunday.monthValue)
            val avgNet = dates.mapNotNull { summaryMap[it]?.netBalance }.let { nets ->
                if (nets.isEmpty()) 0 else nets.average().roundToInt()
            }
            val status = when {
                avgNet < -150 -> EnergyStatus.DEFICIT
                avgNet > 150 -> EnergyStatus.SURPLUS
                else -> EnergyStatus.MAINTENANCE
            }
            PeriodOption(
                key = monday.toString(),
                labelTh = "สัปดาห์ $shortStart–$shortEnd (${dates.size} วัน)",
                labelEn = "Week $shortStart–$shortEnd (${dates.size}d)",
                shortLabel = "$shortStart–$shortEnd",
                subLabel = "${dates.size}d • ${if (avgNet > 0) "+" else ""}$avgNet",
                dates = dates.sortedDescending(),
                status = status
            )
        }
}

fun buildMonthlyPeriods(
    summaries: List<DailySummary>,
    allMeals: List<MealEntity> = emptyList()
): List<PeriodOption> {
    val allDates = (summaries.map { it.date } + allMeals.map { it.date }).distinct().sortedDescending()
    if (allDates.isEmpty()) return emptyList()

    val summaryMap = summaries.associateBy { it.date }
    val grouped = linkedMapOf<String, MutableList<String>>()
    for (iso in allDates) {
        if (iso.length >= 7) {
            val ym = iso.substring(0, 7)
            grouped.getOrPut(ym) { mutableListOf() }.add(iso)
        }
    }

    return grouped.entries
        .sortedByDescending { it.key }
        .map { (ym, dates) ->
            val parts = ym.split("-")
            val year = parts.getOrNull(0) ?: ""
            val monthIdx = (parts.getOrNull(1)?.toIntOrNull() ?: 1).coerceIn(1, 12) - 1
            val thName = "${THAI_MONTHS_SHORT[monthIdx]} $year"
            val enName = "${EN_MONTHS_SHORT[monthIdx]} $year"
            val avgNet = dates.mapNotNull { summaryMap[it]?.netBalance }.let { nets ->
                if (nets.isEmpty()) 0 else nets.average().roundToInt()
            }
            val status = when {
                avgNet < -150 -> EnergyStatus.DEFICIT
                avgNet > 150 -> EnergyStatus.SURPLUS
                else -> EnergyStatus.MAINTENANCE
            }
            PeriodOption(
                key = ym,
                labelTh = "เดือน $thName (${dates.size} วัน)",
                labelEn = "$enName (${dates.size}d)",
                shortLabel = thName,
                subLabel = "${dates.size}d • ${if (avgNet > 0) "+" else ""}$avgNet",
                dates = dates.sortedDescending(),
                status = status
            )
        }
}

fun computePeriodEnergyNutritionSummary(
    mode: TelemetryPeriodMode,
    periodTitleTh: String,
    periodTitleEn: String,
    targetDates: List<String>,
    summaries: List<DailySummary>,
    allMeals: List<MealEntity>
): PeriodEnergyNutritionSummary {
    val uniqueDates = targetDates.distinct()
    val summaryMap = summaries.associateBy { it.date }
    val mealsByDate = allMeals.groupBy { it.date }
    val activeBmr = summaries.firstOrNull()?.bmrKcal ?: HealthConstants.BMR_KCAL
    val baseMetabolic = activeBmr + HealthConstants.NEAT_KCAL

    var totalCalIn = 0
    var totalCalOut = 0
    var totalActiveBurn = 0
    var totalTef = 0
    var totalProtein = 0.0
    var totalCarbs = 0.0
    var totalFat = 0.0
    var totalSugar = 0.0
    var totalFiber = 0.0
    var totalSodium = 0
    var proteinGoalDays = 0
    val periodMeals = mutableListOf<MealEntity>()

    for (date in uniqueDates) {
        val dayMeals = mealsByDate[date].orEmpty()
        val daySummary = summaryMap[date]
        periodMeals.addAll(dayMeals)

        val dayIntake = if (dayMeals.isNotEmpty()) dayMeals.sumOf { it.calories } else (daySummary?.intakeKcal ?: 0)
        val dayProtein = if (dayMeals.isNotEmpty()) dayMeals.sumOf { it.proteinG } else (daySummary?.proteinG?.toDouble() ?: 0.0)
        val dayCarbs = if (dayMeals.isNotEmpty()) dayMeals.sumOf { it.carbsG } else (daySummary?.carbsG?.toDouble() ?: 0.0)
        val dayFat = if (dayMeals.isNotEmpty()) dayMeals.sumOf { it.fatG } else (daySummary?.fatG?.toDouble() ?: 0.0)
        val daySugar = if (dayMeals.isNotEmpty()) dayMeals.sumOf { it.sugarG } else (daySummary?.sugarG ?: 0.0)
        val dayFiber = if (dayMeals.isNotEmpty()) dayMeals.sumOf { it.fiberG } else (daySummary?.fiberG ?: 0.0)
        val daySodium = if (dayMeals.isNotEmpty()) dayMeals.sumOf { it.sodiumMg } else (daySummary?.sodiumMg ?: 0)
        val dayActiveBurn = daySummary?.activeBurnKcal ?: 0
        val dayTef = round(dayIntake * HealthConstants.TEF_FACTOR + 1e-9).toInt()
        val dayTdee = baseMetabolic + dayActiveBurn + dayTef

        totalCalIn += dayIntake
        totalCalOut += dayTdee
        totalActiveBurn += dayActiveBurn
        totalTef += dayTef
        totalProtein += dayProtein
        totalCarbs += dayCarbs
        totalFat += dayFat
        totalSugar += daySugar
        totalFiber += dayFiber
        totalSodium += daySodium
        if (dayProtein >= HealthConstants.TARGET_PROTEIN_G) proteinGoalDays++
    }

    val days = uniqueDates.size.coerceAtLeast(1)
    val calDeficit = totalCalIn - totalCalOut
    val avgDeficit = (calDeficit.toDouble() / days).roundToInt()
    val status = when {
        avgDeficit < -150 -> EnergyStatus.DEFICIT
        avgDeficit > 150 -> EnergyStatus.SURPLUS
        else -> EnergyStatus.MAINTENANCE
    }

    return PeriodEnergyNutritionSummary(
        mode = mode,
        periodTitleTh = periodTitleTh,
        periodTitleEn = periodTitleEn,
        daysCount = uniqueDates.size,
        mealsCount = periodMeals.size,
        calIn = totalCalIn,
        calOut = totalCalOut,
        calDeficit = calDeficit,
        avgCalIn = (totalCalIn.toDouble() / days).roundToInt(),
        avgCalOut = (totalCalOut.toDouble() / days).roundToInt(),
        avgCalDeficit = avgDeficit,
        activeBurn = totalActiveBurn,
        tef = totalTef,
        estFatKg = calDeficit / 7700.0,
        proteinG = totalProtein,
        carbsG = totalCarbs,
        fatG = totalFat,
        sugarG = totalSugar,
        fiberG = totalFiber,
        sodiumMg = totalSodium,
        avgProteinG = totalProtein / days,
        avgCarbsG = totalCarbs / days,
        avgFatG = totalFat / days,
        avgSugarG = totalSugar / days,
        avgFiberG = totalFiber / days,
        avgSodiumMg = (totalSodium.toDouble() / days).roundToInt(),
        proteinGoalDays = proteinGoalDays,
        status = status,
        mealsInPeriod = periodMeals.sortedByDescending { it.date }
    )
}

@Composable
fun CrystalPeriodModeSelector(
    selectedMode: TelemetryPeriodMode,
    onSelectMode: (TelemetryPeriodMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val options = listOf(
        Triple(TelemetryPeriodMode.DAILY, tr("รายวัน", "Daily"), "period_mode_daily"),
        Triple(TelemetryPeriodMode.WEEKLY, tr("รายสัปดาห์", "Weekly"), "period_mode_weekly"),
        Triple(TelemetryPeriodMode.MONTHLY, tr("รายเดือน", "Monthly"), "period_mode_monthly")
    )

    CrystalSurfaceWell(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 15.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            options.forEach { (mode, label, tag) ->
                val isSelected = selectedMode == mode
                val bg by animateColorAsState(
                    targetValue = if (isSelected) CrystalIce else Color.Transparent,
                    animationSpec = tween(200),
                    label = "period_mode_bg"
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .testTag(tag)
                        .clip(RoundedCornerShape(11.dp))
                        .background(bg)
                        .clickable { onSelectMode(mode) }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = if (isSelected) TextOnCrystal else TextSecondary,
                        fontFamily = ChillaxRoundedDisplayFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun CrystalPeriodOptionRibbon(
    options: List<PeriodOption>,
    selectedKey: String,
    onSelectKey: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (options.isEmpty()) return
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(options, key = { it.key }) { option ->
            val isSelected = option.key == selectedKey
            val dotColor = when (option.status) {
                EnergyStatus.DEFICIT -> EmeraldMist
                EnergyStatus.MAINTENANCE -> WarmChampagne
                EnergyStatus.SURPLUS -> SoftCoralRose
            }
            val shape = RoundedCornerShape(14.dp)
            Column(
                modifier = Modifier
                    .defaultMinSize(minWidth = 88.dp)
                    .testTag("period_option_${option.key}")
                    .clip(shape)
                    .background(
                        if (isSelected) Brush.linearGradient(listOf(CrystalIceLight, CrystalIce))
                        else Brush.verticalGradient(listOf(CrystalGlassElevated, CrystalGlassWell))
                    )
                    .border(
                        width = 1.dp,
                        brush = Brush.linearGradient(
                            if (isSelected) listOf(Color.White.copy(alpha = 0.7f), CrystalIceLight)
                            else listOf(CrystalRimTop.copy(alpha = 0.3f), CrystalRimBottom)
                        ),
                        shape = shape
                    )
                    .clickable { onSelectKey(option.key) }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(if (isSelected) TextOnCrystal else dotColor)
                    )
                    Text(
                        text = option.shortLabel,
                        color = if (isSelected) TextOnCrystal else TextPrimary,
                        fontFamily = ChillaxRoundedDisplayFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        maxLines = 1
                    )
                }
                Text(
                    text = option.subLabel,
                    color = if (isSelected) TextOnCrystal.copy(alpha = 0.8f) else TextTertiary,
                    fontFamily = OutfitBodyFamily,
                    fontSize = 10.sp,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun PeriodEnergySummaryStrip(
    periodSummary: PeriodEnergyNutritionSummary,
    modifier: Modifier = Modifier
) {
    val isMulti = periodSummary.mode != TelemetryPeriodMode.DAILY
    val deficitAccent = when (periodSummary.status) {
        EnergyStatus.DEFICIT -> EmeraldMist
        EnergyStatus.MAINTENANCE -> WarmChampagne
        EnergyStatus.SURPLUS -> SoftCoralRose
    }
    val fatDeltaStr = String.format(Locale.US, "%+.2f kg", periodSummary.estFatKg)

    CrystalCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("period_energy_summary_strip"),
        cornerRadius = 22.dp,
        accentGlow = deficitAccent
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr(
                            "พลังงาน: Cal In • Cal Out • Cal Deficit",
                            "ENERGY: CAL IN • CAL OUT • CAL DEFICIT"
                        ),
                        color = TextSecondary,
                        fontFamily = OutfitBodyFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.5.sp
                    )
                    Text(
                        text = tr(periodSummary.periodTitleTh, periodSummary.periodTitleEn),
                        color = TextPrimary,
                        fontFamily = ChillaxRoundedDisplayFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                CrystalPill(
                    text = if (isMulti) fatDeltaStr else periodSummary.status.labelTh,
                    accentColor = deficitAccent
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PeriodKpiCell(
                    label = tr("Cal In (รับเข้า)", "Cal In"),
                    value = "${periodSummary.calIn}",
                    sub = if (isMulti) tr("เฉลี่ย ${periodSummary.avgCalIn}/วัน", "avg ${periodSummary.avgCalIn}/d") else "${periodSummary.mealsCount} ${tr("มื้อ", "meals")}",
                    accent = CrystalIceLight,
                    modifier = Modifier.weight(1f)
                )
                PeriodKpiCell(
                    label = tr("Cal Out (เผาผลาญ)", "Cal Out"),
                    value = "${periodSummary.calOut}",
                    sub = if (isMulti) tr("เฉลี่ย ${periodSummary.avgCalOut}/วัน", "avg ${periodSummary.avgCalOut}/d") else "Active ${periodSummary.activeBurn}",
                    accent = WarmChampagne,
                    modifier = Modifier.weight(1f)
                )
                PeriodKpiCell(
                    label = tr("Cal Deficit", "Cal Deficit"),
                    value = "${if (periodSummary.calDeficit > 0) "+" else ""}${periodSummary.calDeficit}",
                    sub = if (isMulti) tr("เฉลี่ย ${if (periodSummary.avgCalDeficit > 0) "+" else ""}${periodSummary.avgCalDeficit}/วัน", "avg ${if (periodSummary.avgCalDeficit > 0) "+" else ""}${periodSummary.avgCalDeficit}/d") else fatDeltaStr,
                    accent = deficitAccent,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun PeriodKpiCell(
    label: String,
    value: String,
    sub: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    CrystalSurfaceWell(
        modifier = modifier,
        cornerRadius = 14.dp,
        accentColor = accent
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 9.dp),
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
                text = value,
                color = accent,
                fontFamily = ChillaxRoundedDisplayFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                maxLines = 1
            )
            Text(
                text = sub,
                color = TextTertiary,
                fontFamily = OutfitBodyFamily,
                fontSize = 9.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
