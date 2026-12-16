package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ChillaxRoundedDisplayFamily
import com.example.ui.theme.CrystalDivider
import com.example.ui.theme.CrystalGlassElevated
import com.example.ui.theme.CrystalGlassWell
import com.example.ui.theme.CrystalIce
import com.example.ui.theme.CrystalIceDark
import com.example.ui.theme.CrystalIceLight
import com.example.ui.theme.CrystalRimBottom
import com.example.ui.theme.CrystalRimTop
import com.example.ui.theme.CrystalTeal
import com.example.ui.theme.EmeraldMist
import com.example.ui.theme.OutfitBodyFamily
import com.example.ui.theme.SoftCoralRose
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.WarmChampagne
import com.example.ui.theme.tr
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

/**
 * Common glass / vessel size configuration for the quick-add buttons.
 */
data class GlassPreset(
    val amountMl: Int,
    val name: String,
    val vesselType: String,
    val iconEmoji: String,
    val testTag: String
)

val DEFAULT_GLASS_PRESETS = listOf(
    GlassPreset(
        amountMl = 150,
        name = "+150 ml",
        vesselType = "Cup / Sip",
        iconEmoji = "☕",
        testTag = "quick_add_150"
    ),
    GlassPreset(
        amountMl = 250,
        name = "+250 ml",
        vesselType = "Glass",
        iconEmoji = "🥛",
        testTag = "quick_add_250"
    ),
    GlassPreset(
        amountMl = 500,
        name = "+500 ml",
        vesselType = "Shaker",
        iconEmoji = "🍶",
        testTag = "quick_add_500"
    ),
    GlassPreset(
        amountMl = 750,
        name = "+750 ml",
        vesselType = "Bottle",
        iconEmoji = "🧴",
        testTag = "quick_add_750"
    )
)

/**
 * Compact Dark Obsidian Crystal Hydration Gauge Widget.
 * Preserves all public presets, callbacks, and testTags while reducing vertical footprint
 * and supporting full bilingual TH/EN copy.
 */
@Composable
fun HydrationCircularWidget(
    waterIntakeMl: Int,
    targetMl: Int = 3000,
    streakDays: Int = 6,
    onAddWater: (Int) -> Unit,
    onResetWater: () -> Unit,
    modifier: Modifier = Modifier
) {
    val progress = if (targetMl > 0) (waterIntakeMl.toFloat() / targetMl).coerceIn(0f, 1.5f) else 0f
    val animatedProgress by animateFloatAsState(
        targetValue = progress,
        animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing),
        label = "hydration_progress"
    )
    val isGoalReached = waterIntakeMl >= targetMl
    val remainingMl = (targetMl - waterIntakeMl).coerceAtLeast(0)
    val pctDisplay = (progress * 100f).toInt().coerceAtMost(150)
    val targetLiters = String.format(Locale.US, "%.1fL", targetMl / 1000.0)
    val accent = if (isGoalReached) EmeraldMist else CrystalTeal

    var showResetConfirm by remember { mutableStateOf(false) }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            containerColor = CrystalGlassElevated,
            title = {
                Text(
                    text = tr("รีเซ็ตปริมาณน้ำวันนี้?", "Reset Today's Hydration?"),
                    color = TextPrimary,
                    fontFamily = ChillaxRoundedDisplayFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp
                )
            },
            text = {
                Text(
                    text = tr(
                        "ยืนยันล้างค่าน้ำดื่มปัจจุบัน ($waterIntakeMl ml) กลับเป็น 0 ml หรือไม่?",
                        "Clear today's logged hydration ($waterIntakeMl ml) back to 0 ml?"
                    ),
                    color = TextSecondary,
                    fontFamily = OutfitBodyFamily,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onResetWater()
                        showResetConfirm = false
                    },
                    modifier = Modifier.testTag("confirm_reset_water_button")
                ) {
                    Text(
                        text = tr("รีเซ็ตเป็น 0", "Reset to 0"),
                        color = SoftCoralRose,
                        fontFamily = ChillaxRoundedDisplayFamily,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showResetConfirm = false },
                    modifier = Modifier.testTag("cancel_reset_water_button")
                ) {
                    Text(
                        text = tr("ยกเลิก", "Cancel"),
                        color = TextSecondary,
                        fontFamily = ChillaxRoundedDisplayFamily
                    )
                }
            }
        )
    }

    CrystalCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("hydration_circular_widget"),
        cornerRadius = 24.dp,
        accentGlow = accent
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header Row
            CrystalSectionHeader(
                title = tr("สมดุลน้ำดื่มประจำวัน", "Daily Hydration"),
                subtitle = tr("เป้าหมาย $targetLiters • ต่อเนื่อง $streakDays วัน", "Target $targetLiters • ${streakDays}d streak"),
                icon = Icons.Filled.WaterDrop,
                accentColor = accent,
                trailing = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CrystalPill(
                            text = if (isGoalReached) tr("ครบเป้า!", "Goal Met") else "$pctDisplay%",
                            accentColor = accent
                        )
                        CrystalIconButton(
                            icon = Icons.Filled.Refresh,
                            contentDescription = tr("รีเซ็ตน้ำดื่ม", "Reset Hydration"),
                            onClick = { showResetConfirm = true },
                            tint = TextSecondary,
                            sizeDp = 36.dp,
                            testTag = "reset_water_button"
                        )
                    }
                }
            )

            // Compact Horizontal Gauge + Live Readout & Fine-Tuners
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Refractive Circular Ring Gauge
                val trackBg = CrystalGlassWell
                val trackDivider = CrystalDivider
                Box(
                    modifier = Modifier
                        .size(116.dp)
                        .testTag("hydration_circular_gauge"),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val strokeWidth = 11.dp.toPx()
                        val pad = strokeWidth / 2f + 4.dp.toPx()
                        val arcSize = Size(size.width - pad * 2, size.height - pad * 2)
                        val topLeft = Offset(pad, pad)

                        // Recessed track
                        drawArc(
                            color = trackBg,
                            startAngle = -90f,
                            sweepAngle = 360f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                        )
                        drawArc(
                            color = trackDivider,
                            startAngle = -90f,
                            sweepAngle = 360f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = 1.dp.toPx())
                        )

                        // Luminous refractive sweep
                        val sweep = (animatedProgress.coerceAtMost(1f) * 360f)
                        if (sweep > 1f) {
                            drawArc(
                                brush = Brush.sweepGradient(
                                    colors = listOf(CrystalIceDark, CrystalIce, accent, CrystalIceLight)
                                ),
                                startAngle = -90f,
                                sweepAngle = sweep,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                            )

                            // Specular tip glow dot
                            val angleRad = Math.toRadians((-90f + sweep).toDouble())
                            val radius = arcSize.width / 2f
                            val cx = center.x + radius * cos(angleRad).toFloat()
                            val cy = center.y + radius * sin(angleRad).toFloat()
                            drawCircle(
                                color = Color.White.copy(alpha = 0.9f),
                                radius = 4.dp.toPx(),
                                center = Offset(cx, cy)
                            )
                        }
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "$waterIntakeMl",
                            color = TextPrimary,
                            fontFamily = ChillaxRoundedDisplayFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 22.sp,
                            modifier = Modifier.testTag("hydration_current_text")
                        )
                        Text(
                            text = "ml / $targetLiters",
                            color = TextSecondary,
                            fontFamily = OutfitBodyFamily,
                            fontSize = 10.sp
                        )
                    }
                }

                // Right Column: Remaining Status + Fine-Tune Controls
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CrystalSurfaceWell(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 14.dp,
                        accentColor = accent
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = if (isGoalReached) {
                                    tr("เป้าหมายน้ำดื่มสำเร็จ", "Hydration Target Reached")
                                } else {
                                    tr("เหลืออีก $remainingMl ml", "$remainingMl ml remaining")
                                },
                                color = accent,
                                fontFamily = ChillaxRoundedDisplayFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = tr(
                                    "ช่วยขับโซเดียมและฟื้นฟูกล้ามเนื้อ",
                                    "Supports sodium flush & recovery"
                                ),
                                color = TextSecondary,
                                fontFamily = OutfitBodyFamily,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Fine-tune +/-100ml row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HydrationFineTuneChip(
                            label = "-100ml",
                            icon = Icons.Filled.Remove,
                            accent = TextSecondary,
                            enabled = waterIntakeMl > 0,
                            testTag = "fine_tune_minus_100",
                            onClick = { onAddWater(-100) },
                            modifier = Modifier.weight(1f)
                        )
                        HydrationFineTuneChip(
                            label = "+100ml",
                            icon = Icons.Filled.Add,
                            accent = CrystalIceLight,
                            enabled = true,
                            testTag = "fine_tune_add_100",
                            onClick = { onAddWater(100) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // 4-Column Quick-Add Glass Presets
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DEFAULT_GLASS_PRESETS.forEach { preset ->
                    val shape = RoundedCornerShape(14.dp)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .testTag(preset.testTag)
                            .defaultMinSize(minHeight = 54.dp)
                            .clip(shape)
                            .background(
                                Brush.verticalGradient(listOf(CrystalGlassElevated, CrystalGlassWell))
                            )
                            .border(
                                width = 1.dp,
                                brush = Brush.linearGradient(
                                    listOf(CrystalRimTop.copy(alpha = 0.35f), CrystalRimBottom)
                                ),
                                shape = shape
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = ripple(color = CrystalIce),
                                onClick = { onAddWater(preset.amountMl) }
                            )
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = "+${preset.amountMl}",
                            color = CrystalIceLight,
                            fontFamily = ChillaxRoundedDisplayFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            maxLines = 1
                        )
                        Spacer(modifier = Modifier.height(1.dp))
                        Text(
                            text = when (preset.amountMl) {
                                150 -> tr("จิบ", "Sip")
                                250 -> tr("แก้ว", "Glass")
                                500 -> tr("เชคเกอร์", "Shaker")
                                else -> tr("ขวด", "Bottle")
                            },
                            color = TextTertiary,
                            fontFamily = OutfitBodyFamily,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HydrationFineTuneChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    enabled: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = modifier
            .testTag(testTag)
            .defaultMinSize(minHeight = 40.dp)
            .clip(shape)
            .background(CrystalGlassWell)
            .border(
                1.dp,
                if (enabled) accent.copy(alpha = 0.35f) else CrystalDivider,
                shape
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (enabled) accent else TextTertiary.copy(alpha = 0.45f),
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = label,
            color = if (enabled) accent else TextTertiary.copy(alpha = 0.45f),
            fontFamily = ChillaxRoundedDisplayFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            maxLines = 1
        )
    }
}
