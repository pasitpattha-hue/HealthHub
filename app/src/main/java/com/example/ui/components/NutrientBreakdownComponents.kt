package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.LocalDining
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import com.example.data.model.HealthConstants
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
import com.example.ui.theme.LocalAppLanguage
import com.example.ui.theme.OutfitBodyFamily
import com.example.ui.theme.SoftCoralRose
import com.example.ui.theme.SpecularBorder
import com.example.ui.theme.TextOnCrystal
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.WarmChampagne
import com.example.ui.theme.tr
import com.example.ui.theme.translateMealType
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Compact Crystal Google Sheet Live Sync Banner.
 */
@Composable
fun GoogleSheetLiveSyncBanner(
    selectedDate: String,
    isSyncing: Boolean,
    syncStatus: String?,
    lastSyncTime: String?,
    onSyncNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    CrystalSurfaceWell(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 16.dp,
        accentColor = CrystalIce
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Filled.CloudSync,
                    contentDescription = "Google Sheet Sync",
                    tint = CrystalIceLight,
                    modifier = Modifier.size(18.dp)
                )
                Column {
                    Text(
                        text = tr("ชีต 2026_HealthHub • $selectedDate", "2026_HealthHub Sheet • $selectedDate"),
                        color = TextPrimary,
                        fontFamily = ChillaxRoundedDisplayFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = syncStatus ?: lastSyncTime?.let {
                            tr("ซิงค์ล่าสุด: $it", "Last synced: $it")
                        } ?: tr("พร้อมซิงค์ฐานข้อมูลเรียลไทม์", "Live database ready"),
                        color = TextSecondary,
                        fontFamily = OutfitBodyFamily,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                modifier = Modifier
                    .testTag("top_sync_google_sheet_button")
                    .clip(RoundedCornerShape(12.dp))
                    .background(CrystalIce.copy(alpha = 0.18f))
                    .border(1.dp, CrystalIce.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                    .clickable(enabled = !isSyncing, onClick = onSyncNow)
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (isSyncing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        color = CrystalIceLight,
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.Sync,
                        contentDescription = null,
                        tint = CrystalIceLight,
                        modifier = Modifier.size(14.dp)
                    )
                }
                Text(
                    text = if (isSyncing) tr("กำลังซิงค์", "Syncing") else tr("ซิงค์", "Sync"),
                    color = CrystalIceLight,
                    fontFamily = ChillaxRoundedDisplayFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp
                )
            }
        }
    }
}

/**
 * Daily / Weekly / Monthly Nutrient Breakdown Card in Dark Obsidian Crystal.
 */
@Composable
fun DailyNutrientLineByLineCard(
    summary: DailySummary,
    todayMeals: List<MealEntity>,
    modifier: Modifier = Modifier,
    periodSummary: PeriodEnergyNutritionSummary? = null
) {
    val isMulti = periodSummary != null && periodSummary.mode != TelemetryPeriodMode.DAILY
    val activeMeals = if (isMulti) periodSummary!!.mealsInPeriod else todayMeals
    val daysCount = if (isMulti) periodSummary!!.daysCount.coerceAtLeast(1) else 1

    val totalKcal = if (isMulti) periodSummary!!.calIn else if (todayMeals.isNotEmpty()) todayMeals.sumOf { it.calories } else summary.intakeKcal
    val totalProtein = if (isMulti) periodSummary!!.proteinG else if (todayMeals.isNotEmpty()) todayMeals.sumOf { it.proteinG } else summary.proteinG.toDouble()
    val totalCarbs = if (isMulti) periodSummary!!.carbsG else if (todayMeals.isNotEmpty()) todayMeals.sumOf { it.carbsG } else summary.carbsG.toDouble()
    val totalFat = if (isMulti) periodSummary!!.fatG else if (todayMeals.isNotEmpty()) todayMeals.sumOf { it.fatG } else summary.fatG.toDouble()
    val totalSugar = if (isMulti) periodSummary!!.sugarG else if (todayMeals.isNotEmpty()) todayMeals.sumOf { it.sugarG } else summary.sugarG
    val totalFiber = if (isMulti) periodSummary!!.fiberG else if (todayMeals.isNotEmpty()) todayMeals.sumOf { it.fiberG } else summary.fiberG
    val totalSodium = if (isMulti) periodSummary!!.sodiumMg else if (todayMeals.isNotEmpty()) todayMeals.sumOf { it.sodiumMg } else summary.sodiumMg

    val evalKcal = if (isMulti) periodSummary!!.avgCalIn else totalKcal
    val evalProtein = if (isMulti) periodSummary!!.avgProteinG else totalProtein
    val evalCarbs = if (isMulti) periodSummary!!.avgCarbsG else totalCarbs
    val evalFat = if (isMulti) periodSummary!!.avgFatG else totalFat
    val evalSugar = if (isMulti) periodSummary!!.avgSugarG else totalSugar
    val evalFiber = if (isMulti) periodSummary!!.avgFiberG else totalFiber
    val evalSodium = if (isMulti) periodSummary!!.avgSodiumMg else totalSodium

    val aggregatedMicros = remember(activeMeals, daysCount) {
        aggregateMicronutrients(activeMeals, daysCount = daysCount)
    }
    var showMicros by remember { mutableStateOf(false) }

    val targetKcal = (if (isMulti) periodSummary!!.avgCalOut else summary.tdee).coerceAtLeast(1800)
    val proteinGoal = HealthConstants.TARGET_PROTEIN_G.toDouble()
    val carbsGoal = HealthConstants.TARGET_CARBS_G.toDouble()
    val fatGoal = HealthConstants.TARGET_FAT_G.toDouble()
    val sugarLimit = HealthConstants.MAX_SUGAR_G.toDouble()
    val fiberGoal = HealthConstants.TARGET_FIBER_G.toDouble()
    val sodiumLimit = HealthConstants.MAX_SODIUM_MG.toDouble()

    val headerTitle = when (periodSummary?.mode) {
        TelemetryPeriodMode.WEEKLY -> tr("สรุปสารอาหารรายสัปดาห์", "Weekly Nutrient Matrix")
        TelemetryPeriodMode.MONTHLY -> tr("สรุปสารอาหารรายเดือน", "Monthly Nutrient Matrix")
        else -> tr("สรุปสารอาหารรายวัน", "Daily Nutrient Matrix")
    }
    val headerSubtitle = if (isMulti) {
        tr(
            "${periodSummary!!.periodTitleTh} • ${activeMeals.size} มื้อ",
            "${periodSummary.periodTitleEn} • ${activeMeals.size} meals"
        )
    } else {
        tr("วันที่ ${summary.date} • ${todayMeals.size} มื้อ", "${summary.date} • ${todayMeals.size} meals")
    }

    CrystalCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("daily_nutrient_line_by_line_card"),
        cornerRadius = 24.dp,
        accentGlow = CrystalIce
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CrystalSectionHeader(
                title = headerTitle,
                subtitle = headerSubtitle,
                icon = Icons.Filled.LocalDining,
                accentColor = CrystalIce,
                trailing = {
                    CrystalPill(
                        text = if (isMulti) "$evalKcal/d" else "$totalKcal kcal",
                        accentColor = CrystalIceLight
                    )
                }
            )

            SingleNutrientLineRow(
                emoji = "",
                name = tr("พลังงานรับเข้า (Cal In)", "Energy Intake (Cal In)"),
                valueText = if (isMulti) "$evalKcal / $targetKcal/d (${totalKcal} รวม)" else "$totalKcal / $targetKcal kcal",
                progress = (evalKcal.toFloat() / targetKcal.toFloat()).coerceIn(0f, 1f),
                accentColor = CrystalIce,
                badgeText = "${((evalKcal.toFloat() / targetKcal.toFloat()) * 100).toInt()}%"
            )

            SingleNutrientLineRow(
                emoji = "",
                name = tr("โปรตีน (Protein)", "Protein"),
                valueText = if (isMulti) "${formatNutrientNumber(evalProtein)} / ${HealthConstants.TARGET_PROTEIN_G}g/d (${formatNutrientNumber(totalProtein)}g)" else "${formatNutrientNumber(totalProtein)} / ${HealthConstants.TARGET_PROTEIN_G} g",
                progress = (evalProtein / proteinGoal).toFloat().coerceIn(0f, 1f),
                accentColor = EmeraldMist,
                badgeText = if (evalProtein >= proteinGoal) tr("ถึงเป้า", "Goal") else "${((evalProtein / proteinGoal) * 100).toInt()}%"
            )

            SingleNutrientLineRow(
                emoji = "",
                name = tr("คาร์โบไฮเดรต (Carbs)", "Carbohydrates"),
                valueText = if (isMulti) "${formatNutrientNumber(evalCarbs)} / ${carbsGoal.toInt()}g/d (${formatNutrientNumber(totalCarbs)}g)" else "${formatNutrientNumber(totalCarbs)} / ${carbsGoal.toInt()} g",
                progress = (evalCarbs / carbsGoal).toFloat().coerceIn(0f, 1f),
                accentColor = WarmChampagne,
                badgeText = "${((evalCarbs / carbsGoal) * 100).toInt()}%"
            )

            SingleNutrientLineRow(
                emoji = "",
                name = tr("ไขมัน (Fat)", "Fat"),
                valueText = if (isMulti) "${formatNutrientNumber(evalFat)} / ${fatGoal.toInt()}g/d (${formatNutrientNumber(totalFat)}g)" else "${formatNutrientNumber(totalFat)} / ${fatGoal.toInt()} g",
                progress = (evalFat / fatGoal).toFloat().coerceIn(0f, 1f),
                accentColor = CrystalViolet,
                badgeText = "${((evalFat / fatGoal) * 100).toInt()}%"
            )

            SingleNutrientLineRow(
                emoji = "",
                name = tr("น้ำตาล (Sugar)", "Sugar"),
                valueText = if (isMulti) "${formatNutrientNumber(evalSugar)} / ${sugarLimit.toInt()}g/d (${formatNutrientNumber(totalSugar)}g)" else "${formatNutrientNumber(totalSugar)} / ${sugarLimit.toInt()} g",
                progress = (evalSugar / sugarLimit).toFloat().coerceIn(0f, 1f),
                accentColor = if (evalSugar > sugarLimit) SoftCoralRose else CrystalIceLight,
                badgeText = if (evalSugar > sugarLimit) tr("เกินเกณฑ์", "High") else tr("ปกติ", "OK")
            )

            SingleNutrientLineRow(
                emoji = "",
                name = tr("ใยอาหาร (Fiber)", "Dietary Fiber"),
                valueText = if (isMulti) "${formatNutrientNumber(evalFiber)} / ${fiberGoal.toInt()}g/d (${formatNutrientNumber(totalFiber)}g)" else "${formatNutrientNumber(totalFiber)} / ${fiberGoal.toInt()} g",
                progress = (evalFiber / fiberGoal).toFloat().coerceIn(0f, 1f),
                accentColor = if (evalFiber >= fiberGoal) EmeraldMist else CrystalIce,
                badgeText = "${((evalFiber / fiberGoal) * 100).toInt()}%"
            )

            SingleNutrientLineRow(
                emoji = "",
                name = tr("โซเดียม (Sodium)", "Sodium"),
                valueText = if (isMulti) "$evalSodium / ${HealthConstants.MAX_SODIUM_MG}mg/d" else "$totalSodium / ${HealthConstants.MAX_SODIUM_MG} mg",
                progress = (evalSodium / sodiumLimit).toFloat().coerceIn(0f, 1f),
                accentColor = if (evalSodium > HealthConstants.MAX_SODIUM_MG) SoftCoralRose else EmeraldMist,
                badgeText = if (evalSodium > HealthConstants.MAX_SODIUM_MG) tr("เกิน 2.3g", "High") else tr("สมดุล", "OK")
            )

            if (aggregatedMicros.isNotEmpty()) {
                CrystalSurfaceWell(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 14.dp,
                    onClick = { showMicros = !showMicros }
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = tr(
                                    "วิตามินและแร่ธาตุ (${aggregatedMicros.size} รายการ)",
                                    "Micronutrients (${aggregatedMicros.size})"
                                ),
                                color = CrystalIceLight,
                                fontFamily = ChillaxRoundedDisplayFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                            Icon(
                                imageVector = if (showMicros) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                contentDescription = null,
                                tint = TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        AnimatedVisibility(visible = showMicros) {
                            Column(
                                modifier = Modifier.padding(top = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                aggregatedMicros.forEach { (name, valStr) ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = name,
                                            color = TextSecondary,
                                            fontFamily = OutfitBodyFamily,
                                            fontSize = 11.sp
                                        )
                                        Text(
                                            text = valStr,
                                            color = TextPrimary,
                                            fontFamily = ChillaxRoundedDisplayFamily,
                                            fontWeight = FontWeight.Bold,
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
    }
}

@Composable
fun SingleNutrientLineRow(
    emoji: String,
    name: String,
    valueText: String,
    progress: Float,
    accentColor: Color,
    badgeText: String
) {
    CrystalSurfaceWell(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 14.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(accentColor)
                    )
                    Text(
                        text = name,
                        color = TextPrimary,
                        fontFamily = ChillaxRoundedDisplayFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = valueText,
                        color = TextSecondary,
                        fontFamily = OutfitBodyFamily,
                        fontSize = 11.sp
                    )
                    CrystalPill(text = badgeText, accentColor = accentColor)
                }
            }
            CrystalProgressBar(
                progress = progress,
                accentColor = accentColor,
                height = 6.dp
            )
        }
    }
}

/**
 * Clean, streamlined Swipeable Daily Meals Carousel (eliminates redundant chrome layers).
 */
@Composable
fun SwipeableDailyMealsCarousel(
    meals: List<MealEntity>,
    onDeleteMeal: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    if (meals.isEmpty()) return
    val lang = LocalAppLanguage.current
    val pagerState = rememberPagerState(pageCount = { meals.size })
    val coroutineScope = rememberCoroutineScope()

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Sleek Meal Selector Pills
        if (meals.size > 1) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                itemsIndexed(meals) { index, meal ->
                    val isCurrent = pagerState.currentPage == index
                    val label = translateMealType(meal.mealType, lang)
                    val shape = RoundedCornerShape(12.dp)
                    Box(
                        modifier = Modifier
                            .clip(shape)
                            .background(
                                if (isCurrent) CrystalIce.copy(alpha = 0.22f)
                                else CrystalGlassWell
                            )
                            .border(
                                1.dp,
                                if (isCurrent) CrystalIce.copy(alpha = 0.55f) else CrystalDivider,
                                shape
                            )
                            .clickable {
                                coroutineScope.launch { pagerState.animateScrollToPage(index) }
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "${index + 1}. $label",
                            color = if (isCurrent) CrystalIceLight else TextSecondary,
                            fontFamily = ChillaxRoundedDisplayFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        HorizontalPager(
            state = pagerState,
            pageSpacing = 12.dp,
            contentPadding = PaddingValues(horizontal = 0.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("daily_meals_horizontal_pager")
        ) { page ->
            val meal = meals[page]
            StructuredMealItemCard(
                meal = meal,
                onDeleteMeal = onDeleteMeal,
                mealIndexBadge = "${page + 1}/${meals.size}"
            )
        }

        // Minimal Crystal Pagination Dots
        if (meals.size > 1) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(meals.size) { idx ->
                    val isCurrent = idx == pagerState.currentPage
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 3.dp)
                            .height(5.dp)
                            .width(if (isCurrent) 20.dp else 6.dp)
                            .clip(CircleShape)
                            .background(if (isCurrent) CrystalIceLight else CrystalDivider)
                    )
                }
            }
        }
    }
}

/**
 * Refined Dark Obsidian Crystal Meal Card with clean 4-column macro well.
 */
@Composable
fun StructuredMealItemCard(
    meal: MealEntity,
    onDeleteMeal: (Long) -> Unit,
    modifier: Modifier = Modifier,
    mealIndexBadge: String? = null
) {
    val lang = LocalAppLanguage.current
    val translatedType = translateMealType(meal.mealType, lang)
    val micros = remember(meal.micronutrientsJson) { parseSingleMealMicronutrients(meal.micronutrientsJson) }
    var expandedMicros by remember { mutableStateOf(false) }

    CrystalSurfaceWell(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 18.dp,
        accentColor = CrystalIce
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Top Row: Type pill + Index + Delete
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CrystalPill(text = translatedType, accentColor = EmeraldMist)
                    if (mealIndexBadge != null) {
                        Text(
                            text = mealIndexBadge,
                            color = TextTertiary,
                            fontFamily = OutfitBodyFamily,
                            fontSize = 11.sp
                        )
                    }
                }
                IconButton(
                    onClick = { onDeleteMeal(meal.id) },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.DeleteOutline,
                        contentDescription = tr("ลบมื้ออาหาร", "Delete meal"),
                        tint = SoftCoralRose.copy(alpha = 0.85f),
                        modifier = Modifier.size(19.dp)
                    )
                }
            }

            // Title + Hero Calories
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = meal.name,
                    color = TextPrimary,
                    fontFamily = ChillaxRoundedDisplayFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 10.dp)
                )
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "${meal.calories}",
                        color = CrystalIceLight,
                        fontFamily = ChillaxRoundedDisplayFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp
                    )
                    Text(
                        text = "kcal",
                        color = TextTertiary,
                        fontFamily = OutfitBodyFamily,
                        fontSize = 10.sp
                    )
                }
            }

            // 4-Column Macro Breakdown Strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MealMacroMiniCell(
                    label = tr("โปรตีน", "Protein"),
                    value = "${formatNutrientNumber(meal.proteinG)}g",
                    color = EmeraldMist,
                    modifier = Modifier.weight(1f)
                )
                MealMacroMiniCell(
                    label = tr("คาร์บ", "Carbs"),
                    value = "${formatNutrientNumber(meal.carbsG)}g",
                    color = WarmChampagne,
                    modifier = Modifier.weight(1f)
                )
                MealMacroMiniCell(
                    label = tr("ไขมัน", "Fat"),
                    value = "${formatNutrientNumber(meal.fatG)}g",
                    color = CrystalViolet,
                    modifier = Modifier.weight(1f)
                )
                MealMacroMiniCell(
                    label = tr("โซเดียม", "Na"),
                    value = "${meal.sodiumMg}mg",
                    color = if (meal.sodiumMg > 900) SoftCoralRose else TextSecondary,
                    modifier = Modifier.weight(1f)
                )
            }

            if (meal.note.isNotBlank()) {
                Text(
                    text = meal.note,
                    color = TextSecondary,
                    fontFamily = OutfitBodyFamily,
                    fontSize = 11.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (micros.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { expandedMicros = !expandedMicros }
                        .padding(top = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = tr("สารอาหารย่อย (${micros.size})", "Micronutrients (${micros.size})"),
                        color = CrystalIce,
                        fontFamily = ChillaxRoundedDisplayFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp
                    )
                    Icon(
                        imageVector = if (expandedMicros) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
                AnimatedVisibility(visible = expandedMicros) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        micros.forEach { (k, v) ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(text = k, color = TextSecondary, fontSize = 11.sp)
                                Text(text = v, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MealMacroMiniCell(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF070C17))
            .border(0.75.dp, CrystalDivider, RoundedCornerShape(10.dp))
            .padding(horizontal = 6.dp, vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = label,
            color = TextTertiary,
            fontFamily = OutfitBodyFamily,
            fontSize = 9.sp,
            maxLines = 1
        )
        Text(
            text = value,
            color = color,
            fontFamily = ChillaxRoundedDisplayFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            maxLines = 1
        )
    }
}

fun formatNutrientNumber(value: Double): String {
    return if (value % 1.0 == 0.0) {
        value.toInt().toString()
    } else {
        String.format(Locale.US, "%.1f", value)
    }
}

fun parseSingleMealMicronutrients(raw: String): List<Pair<String, String>> {
    if (raw.isBlank()) return emptyList()
    return raw.split("|").mapNotNull { token ->
        val idx = token.indexOf('=')
        if (idx <= 0) return@mapNotNull null
        val header = token.substring(0, idx).trim()
        val numStr = token.substring(idx + 1).trim()
        val unitMatch = Regex("\\((.*?)\\)").find(header)
        val unit = unitMatch?.groupValues?.getOrNull(1) ?: ""
        val cleanName = header.replace(Regex("\\s*\\(.*?\\)"), "").trim()
        val displayVal = if (unit.isNotBlank()) "$numStr $unit" else numStr
        cleanName to displayVal
    }
}

fun aggregateMicronutrients(
    meals: List<MealEntity>,
    daysCount: Int = 1
): List<Pair<String, String>> {
    val sums = linkedMapOf<String, Double>()
    val units = mutableMapOf<String, String>()

    meals.forEach { meal ->
        if (meal.micronutrientsJson.isNotBlank()) {
            meal.micronutrientsJson.split("|").forEach { token ->
                val idx = token.indexOf('=')
                if (idx > 0) {
                    val header = token.substring(0, idx).trim()
                    val numVal = token.substring(idx + 1).trim().toDoubleOrNull() ?: 0.0
                    if (numVal > 0.0) {
                        val unitMatch = Regex("\\((.*?)\\)").find(header)
                        val unit = unitMatch?.groupValues?.getOrNull(1) ?: ""
                        val cleanName = header.replace(Regex("\\s*\\(.*?\\)"), "").trim()
                        sums[cleanName] = (sums[cleanName] ?: 0.0) + numVal
                        if (unit.isNotBlank()) units[cleanName] = unit
                    }
                }
            }
        }
    }

    val safeDays = daysCount.coerceAtLeast(1)
    return sums.entries.map { (name, total) ->
        val unit = units[name] ?: ""
        val formattedTotal = formatNutrientNumber(total)
        val unitSuffix = if (unit.isNotBlank()) " $unit" else ""
        if (safeDays > 1) {
            val formattedAvg = formatNutrientNumber(total / safeDays)
            name to "$formattedTotal$unitSuffix (${formattedAvg}/d)"
        } else {
            name to "$formattedTotal$unitSuffix"
        }
    }
}

/**
 * Scrollable, keyboard-safe Dark Obsidian Crystal Custom Meal Dialog.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddCustomMealDialog(
    selectedDate: String,
    onDismiss: () -> Unit,
    onSaveMeal: (
        name: String,
        calories: Int,
        protein: Double,
        carbs: Double,
        fat: Double,
        sodium: Int,
        mealType: String
    ) -> Unit
) {
    var menuName by remember { mutableStateOf("") }
    var selectedMealType by remember { mutableStateOf("มื้อกลางวัน") }
    var caloriesStr by remember { mutableStateOf("") }
    var proteinStr by remember { mutableStateOf("") }
    var carbsStr by remember { mutableStateOf("") }
    var fatStr by remember { mutableStateOf("") }
    var sodiumStr by remember { mutableStateOf("") }

    val mealTypes = listOf(
        "มื้อเช้า" to tr("มื้อเช้า", "Breakfast"),
        "มื้อกลางวัน" to tr("มื้อกลางวัน", "Lunch"),
        "มื้อเย็น" to tr("มื้อเย็น", "Dinner"),
        "อาหารว่าง" to tr("อาหารว่าง", "Snack")
    )

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = TextPrimary,
        unfocusedTextColor = TextPrimary,
        focusedBorderColor = CrystalIce,
        unfocusedBorderColor = SpecularBorder,
        focusedContainerColor = CrystalGlassWell,
        unfocusedContainerColor = CrystalGlassWell,
        focusedLabelColor = CrystalIceLight,
        unfocusedLabelColor = TextSecondary
    )

    BasicAlertDialog(onDismissRequest = onDismiss) {
        CrystalCard(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 640.dp)
                .imePadding(),
            cornerRadius = 26.dp,
            backgroundColor = com.example.ui.theme.CrystalGlassSurface,
            accentGlow = CrystalIce
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CrystalSectionHeader(
                    title = tr("เพิ่มมื้ออาหารด้วยตนเอง", "Log Custom Meal"),
                    subtitle = tr("วันที่ $selectedDate", "Date: $selectedDate"),
                    icon = Icons.Filled.LocalDining,
                    accentColor = EmeraldMist
                )

                // Meal Type Chips
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(mealTypes) { _, (value, label) ->
                        val isSelected = selectedMealType == value
                        val shape = RoundedCornerShape(12.dp)
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minHeight = 38.dp)
                                .clip(shape)
                                .background(
                                    if (isSelected) Brush.linearGradient(listOf(CrystalIceLight, CrystalIce))
                                    else Brush.verticalGradient(listOf(CrystalGlassElevated, CrystalGlassWell))
                                )
                                .border(
                                    1.dp,
                                    if (isSelected) Color.White.copy(alpha = 0.6f) else CrystalRimTop.copy(alpha = 0.25f),
                                    shape
                                )
                                .clickable { selectedMealType = value }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                color = if (isSelected) TextOnCrystal else TextSecondary,
                                fontFamily = ChillaxRoundedDisplayFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = menuName,
                    onValueChange = { menuName = it },
                    label = { Text(tr("ชื่อเมนูอาหาร", "Meal Name"), fontSize = 12.sp) },
                    placeholder = { Text(tr("เช่น ข้าวอกไก่ย่าง + ไข่ต้ม", "e.g., Grilled Chicken & Rice"), color = TextTertiary, fontSize = 12.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                    colors = fieldColors
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = proteinStr,
                        onValueChange = { proteinStr = it },
                        label = { Text(tr("โปรตีน (g)", "Protein (g)"), fontSize = 11.sp) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f),
                        colors = fieldColors
                    )
                    OutlinedTextField(
                        value = carbsStr,
                        onValueChange = { carbsStr = it },
                        label = { Text(tr("คาร์บ (g)", "Carbs (g)"), fontSize = 11.sp) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f),
                        colors = fieldColors
                    )
                    OutlinedTextField(
                        value = fatStr,
                        onValueChange = { fatStr = it },
                        label = { Text(tr("ไขมัน (g)", "Fat (g)"), fontSize = 11.sp) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f),
                        colors = fieldColors
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = caloriesStr,
                        onValueChange = { caloriesStr = it },
                        label = { Text(tr("พลังงาน (kcal)", "Calories (kcal)"), fontSize = 11.sp) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f),
                        colors = fieldColors
                    )
                    OutlinedTextField(
                        value = sodiumStr,
                        onValueChange = { sodiumStr = it },
                        label = { Text(tr("โซเดียม (mg)", "Sodium (mg)"), fontSize = 11.sp) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f),
                        colors = fieldColors
                    )
                }

                // Auto-calc 4-4-9 button
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(WarmChampagne.copy(alpha = 0.12f))
                        .border(1.dp, WarmChampagne.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                        .clickable {
                            val p = proteinStr.toDoubleOrNull() ?: 0.0
                            val c = carbsStr.toDoubleOrNull() ?: 0.0
                            val f = fatStr.toDoubleOrNull() ?: 0.0
                            val calcKcal = Math.round(p * 4.0 + c * 4.0 + f * 9.0).toInt()
                            if (calcKcal > 0) caloriesStr = calcKcal.toString()
                        }
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Bolt,
                        contentDescription = null,
                        tint = WarmChampagne,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = tr("คำนวณ kcal อัตโนมัติ (4P + 4C + 9F)", "Auto-calculate kcal (4P + 4C + 9F)"),
                        color = WarmChampagne,
                        fontFamily = ChillaxRoundedDisplayFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp
                    )
                }

                val defaultMealName = tr("อาหารมื้อหลัก", "Main Meal")
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(
                            text = tr("ยกเลิก", "Cancel"),
                            color = TextSecondary,
                            fontFamily = ChillaxRoundedDisplayFamily
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    CrystalButton(
                        text = tr("บันทึกมื้ออาหาร", "Save Meal"),
                        onClick = {
                            val p = proteinStr.toDoubleOrNull() ?: 0.0
                            val c = carbsStr.toDoubleOrNull() ?: 0.0
                            val f = fatStr.toDoubleOrNull() ?: 0.0
                            val autoKcal = Math.round(p * 4.0 + c * 4.0 + f * 9.0).toInt()
                            val cal = caloriesStr.toIntOrNull() ?: if (autoKcal > 0) autoKcal else 350
                            val na = sodiumStr.toIntOrNull() ?: 350
                            val finalName = menuName.trim().ifBlank { defaultMealName }
                            onSaveMeal(finalName, cal, p, c, f, na, selectedMealType)
                            onDismiss()
                        }
                    )
                }
            }
        }
    }
}
