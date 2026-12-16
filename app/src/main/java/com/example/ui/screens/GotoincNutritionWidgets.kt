package com.example.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.MealEntity
import com.example.data.model.HealthConstants
import com.example.ui.theme.ChillaxRoundedDisplayFamily
import com.example.ui.theme.CrystalDivider
import com.example.ui.theme.CrystalGlassElevated
import com.example.ui.theme.CrystalGlassSurface
import com.example.ui.theme.GotoincIndigo
import com.example.ui.theme.GotoincLime
import com.example.ui.theme.GotoincOrange
import com.example.ui.theme.GotoincPastelCalories
import com.example.ui.theme.GotoincPastelProtein
import com.example.ui.theme.GotoincPastelWater
import com.example.ui.theme.LocalAppLanguage
import com.example.ui.theme.OutfitBodyFamily
import com.example.ui.theme.SoftCoralRose
import com.example.ui.theme.SpecularBorder
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.tr
import com.example.ui.theme.translateMealType
import kotlin.math.roundToInt

/**
 * Gotoinc "Daily goals" — 3 Donut Progress Ring Bento Cards (Calories, Protein, Water).
 */
@Composable
internal fun GotoincDailyGoalsRingsRow(
    caloriesIn: Int,
    caloriesTarget: Int,
    proteinG: Double,
    proteinTargetG: Int = HealthConstants.TARGET_PROTEIN_G,
    waterIntakeMl: Int,
    waterTargetMl: Int = 3000,
    onAddWater: (Int) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("nutrition_daily_goals_rings"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = tr("เป้าหมายรายวัน", "Daily goals"),
            color = TextPrimary,
            fontFamily = ChillaxRoundedDisplayFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GotoincDonutGoalTile(
                label = tr("แคลอรี่", "Calories"),
                unit = "kcal",
                current = caloriesIn,
                target = caloriesTarget.coerceAtLeast(1),
                icon = Icons.Filled.LocalFireDepartment,
                ringColor = GotoincLime,
                surfaceColor = GotoincPastelCalories,
                modifier = Modifier.weight(1f)
            )
            GotoincDonutGoalTile(
                label = tr("โปรตีน", "Protein"),
                unit = "g",
                current = proteinG.roundToInt(),
                target = proteinTargetG.coerceAtLeast(1),
                icon = Icons.Filled.Bolt,
                ringColor = GotoincOrange,
                surfaceColor = GotoincPastelProtein,
                modifier = Modifier.weight(1f)
            )
            GotoincDonutGoalTile(
                label = tr("น้ำดื่ม +250", "Water +250"),
                unit = "ml",
                current = waterIntakeMl,
                target = waterTargetMl.coerceAtLeast(1),
                icon = Icons.Filled.WaterDrop,
                ringColor = GotoincIndigo,
                surfaceColor = GotoincPastelWater,
                onClick = { onAddWater(250) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun GotoincDonutGoalTile(
    label: String,
    unit: String,
    current: Int,
    target: Int,
    icon: ImageVector,
    ringColor: Color,
    surfaceColor: Color,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val shape = RoundedCornerShape(20.dp)
    val tnum = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
    val targetFraction = (current.toFloat() / target.toFloat()).coerceIn(0f, 1f)
    val animatedSweep by animateFloatAsState(
        targetValue = targetFraction * 360f,
        animationSpec = tween(550),
        label = "donut_sweep"
    )

    Column(
        modifier = modifier
            .clip(shape)
            .background(surfaceColor)
            .border(1.dp, ringColor.copy(alpha = 0.25f), shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 10.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                color = TextPrimary,
                fontFamily = OutfitBodyFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = ringColor,
                modifier = Modifier.size(14.dp)
            )
        }

        Box(
            modifier = Modifier.size(84.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val stroke = 7.dp.toPx()
                drawArc(
                    color = CrystalDivider.copy(alpha = 0.7f),
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
                if (animatedSweep > 1f) {
                    drawArc(
                        color = ringColor,
                        startAngle = -90f,
                        sweepAngle = animatedSweep,
                        useCenter = false,
                        style = Stroke(width = stroke, cap = StrokeCap.Round)
                    )
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "$current",
                    color = TextPrimary,
                    fontFamily = ChillaxRoundedDisplayFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    style = tnum
                )
                Text(
                    text = tr("จาก $target", "of $target"),
                    color = TextSecondary,
                    fontFamily = OutfitBodyFamily,
                    fontSize = 9.sp,
                    maxLines = 1
                )
                Text(
                    text = unit,
                    color = TextTertiary,
                    fontFamily = OutfitBodyFamily,
                    fontSize = 8.sp
                )
            }
        }
    }
}

internal enum class GotoincMealFilter(val key: String, val labelTh: String, val labelEn: String) {
    ALL("all", "ทั้งหมด", "All"),
    BREAKFAST("breakfast", "มื้อเช้า", "Breakfast"),
    LUNCH("lunch", "มื้อกลางวัน", "Lunch"),
    DINNER("dinner", "มื้อเย็น", "Dinner"),
    SNACK("snack", "อาหารว่าง", "Snack")
}

internal fun resolveMealCategory(mealType: String): GotoincMealFilter {
    val t = mealType.trim().lowercase()
    return when {
        t.contains("เช้า") || t.contains("breakfast") -> GotoincMealFilter.BREAKFAST
        t.contains("กลางวัน") || t.contains("เที่ยง") || t.contains("lunch") -> GotoincMealFilter.LUNCH
        t.contains("เย็น") || t.contains("ค่ำ") || t.contains("dinner") -> GotoincMealFilter.DINNER
        else -> GotoincMealFilter.SNACK
    }
}

@Composable
internal fun GotoincMealFilterChipsRow(
    selected: GotoincMealFilter,
    onSelect: (GotoincMealFilter) -> Unit
) {
    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("gotoinc_meal_filter_row"),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(GotoincMealFilter.entries) { filter ->
            val isSelected = filter == selected
            val shape = RoundedCornerShape(12.dp)
            Box(
                modifier = Modifier
                    .clip(shape)
                    .background(if (isSelected) GotoincOrange.copy(alpha = 0.14f) else CrystalGlassElevated)
                    .border(
                        width = if (isSelected) 1.25.dp else 1.dp,
                        color = if (isSelected) GotoincOrange else SpecularBorder,
                        shape = shape
                    )
                    .clickable { onSelect(filter) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = tr(filter.labelTh, filter.labelEn),
                    color = if (isSelected) GotoincOrange else TextSecondary,
                    fontFamily = OutfitBodyFamily,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    fontSize = 12.sp,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
internal fun GotoincCategorizedMealsList(
    meals: List<MealEntity>,
    onDeleteMeal: (Long) -> Unit
) {
    val lang = LocalAppLanguage.current
    val grouped = meals.groupBy { resolveMealCategory(it.mealType) }
    val orderedGroups = listOf(
        GotoincMealFilter.BREAKFAST,
        GotoincMealFilter.LUNCH,
        GotoincMealFilter.DINNER,
        GotoincMealFilter.SNACK
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        orderedGroups.forEach { group ->
            val groupMeals = grouped[group].orEmpty()
            if (groupMeals.isNotEmpty()) {
                Text(
                    text = tr(group.labelTh, group.labelEn),
                    color = TextSecondary,
                    fontFamily = ChillaxRoundedDisplayFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    groupMeals.forEach { meal ->
                        GotoincMealItemRow(
                            meal = meal,
                            categoryLabel = translateMealType(meal.mealType, lang),
                            emoji = when (group) {
                                GotoincMealFilter.BREAKFAST -> "🍳"
                                GotoincMealFilter.LUNCH -> "🥗"
                                GotoincMealFilter.DINNER -> "🍱"
                                GotoincMealFilter.SNACK -> "🍎"
                                GotoincMealFilter.ALL -> "🍽️"
                            },
                            onDelete = { onDeleteMeal(meal.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GotoincMealItemRow(
    meal: MealEntity,
    categoryLabel: String,
    emoji: String,
    onDelete: () -> Unit
) {
    val shape = RoundedCornerShape(18.dp)
    val tnum = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(CrystalGlassSurface)
            .border(1.dp, SpecularBorder, shape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(GotoincPastelProtein)
                .border(1.dp, GotoincOrange.copy(alpha = 0.2f), RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(text = emoji, fontSize = 22.sp)
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = meal.name,
                color = TextPrimary,
                fontFamily = ChillaxRoundedDisplayFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "$categoryLabel • ${meal.date}",
                color = TextTertiary,
                fontFamily = OutfitBodyFamily,
                fontSize = 11.sp,
                maxLines = 1
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "P: ${meal.proteinG.roundToInt()}g",
                    color = GotoincOrange,
                    fontFamily = OutfitBodyFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp
                )
                Text(
                    text = "C: ${meal.carbsG.roundToInt()}g",
                    color = TextSecondary,
                    fontFamily = OutfitBodyFamily,
                    fontSize = 11.sp
                )
                Text(
                    text = "F: ${meal.fatG.roundToInt()}g",
                    color = TextSecondary,
                    fontFamily = OutfitBodyFamily,
                    fontSize = 11.sp
                )
            }
        }

        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = "${meal.calories} kcal",
                color = TextPrimary,
                fontFamily = ChillaxRoundedDisplayFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                style = tnum
            )
            Spacer(modifier = Modifier.height(2.dp))
            IconButton(
                onClick = onDelete,
                modifier = Modifier.size(30.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = tr("ลบมื้ออาหาร", "Delete meal"),
                    tint = SoftCoralRose.copy(alpha = 0.8f),
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}
