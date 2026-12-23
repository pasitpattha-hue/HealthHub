package com.example.ui.screens

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.CategoryType
import com.example.data.remote.GeminiService
import com.example.domain.ReconciliationMergeStrategy
import com.example.domain.ReconciliationStatus
import com.example.domain.TelemetryReconciliationReport
import com.example.ui.components.CrystalButton
import com.example.ui.components.CrystalCard
import com.example.ui.components.CrystalPill
import com.example.ui.theme.ChillaxRoundedDisplayFamily
import com.example.ui.theme.CrystalDivider
import com.example.ui.theme.CrystalGlassElevated
import com.example.ui.theme.CrystalGlassWell
import com.example.ui.theme.CrystalIce
import com.example.ui.theme.EmeraldMist
import com.example.ui.theme.SoftCoralRose
import com.example.ui.theme.SpecularBorder
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarmChampagne
import com.example.ui.theme.tr
import com.example.ui.viewmodel.AiSnapFormState

typealias AiSnapFieldChangeCallback = (
    title: String?,
    calories: String?,
    protein: String?,
    carbs: String?,
    fat: String?,
    sodium: String?,
    workoutType: String?,
    distanceKm: String?,
    durationMin: String?,
    activeBurnKcal: String?,
    avgHr: String?,
    elevationDPlus: String?,
    sourceDevice: String?,
    weightKg: String?,
    bodyFatPct: String?,
    smmKg: String?,
    aptCm: String?,
    sleepDurationHours: String?,
    sleepScore: String?,
    sleepHrvMs: String?
) -> Unit

data class AiSnapExtraPatch(
    val entryDate: String? = null,
    val deepSleepPct: String? = null,
    val avgSleepHr: String? = null,
    val waterPct: String? = null,
    val visceralFat: String? = null,
    val cadence: String? = null,
    val gctMs: String? = null
)

@Composable
internal fun TelemetryReconciliationCard(
    report: TelemetryReconciliationReport,
    selectedStrategy: ReconciliationMergeStrategy,
    onSelectStrategy: (ReconciliationMergeStrategy) -> Unit
) {
    val accentColor = when (report.status) {
        ReconciliationStatus.MATCH -> EmeraldMist
        ReconciliationStatus.CONFLICT -> WarmChampagne
        ReconciliationStatus.NEW_ONLY -> CrystalIce
    }
    val statusBadge = when (report.status) {
        ReconciliationStatus.MATCH -> tr("ตรงกัน", "Match")
        ReconciliationStatus.CONFLICT -> tr("ต่างกัน", "Conflict")
        ReconciliationStatus.NEW_ONLY -> tr("รายการใหม่", "New")
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("telemetry_reconciliation_card")
            .clip(RoundedCornerShape(14.dp))
            .background(accentColor.copy(alpha = 0.10f))
            .border(1.dp, accentColor.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = tr("เทียบกับข้อมูลเดิม (${report.sourceLabelTh})", "Compare: ${report.sourceLabelTh}"),
                color = TextPrimary,
                fontFamily = ChillaxRoundedDisplayFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                modifier = Modifier.weight(1f).padding(end = 6.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            CrystalPill(text = statusBadge, accentColor = accentColor)
        }

        Text(
            text = report.summaryTh,
            color = TextSecondary,
            fontSize = 11.sp,
            lineHeight = 15.sp
        )

        if (report.diffs.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(CrystalGlassWell)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                report.diffs.forEach { diff ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = diff.labelTh,
                            color = TextSecondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        )
                        Text(
                            text = "${diff.existingDisplay} → ${diff.incomingDisplay}",
                            color = if (diff.isConflict) WarmChampagne else EmeraldMist,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        if (report.status != ReconciliationStatus.NEW_ONLY) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ReconciliationMergeStrategy.entries.forEach { strategy ->
                    val isSelected = strategy == selectedStrategy
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isSelected) accentColor.copy(alpha = 0.22f) else CrystalGlassElevated)
                            .border(
                                1.dp,
                                if (isSelected) accentColor else SpecularBorder,
                                RoundedCornerShape(12.dp)
                            )
                            .clickable { onSelectStrategy(strategy) }
                            .padding(horizontal = 6.dp, vertical = 8.dp)
                            .testTag("merge_strategy_${strategy.name.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = tr(strategy.labelTh, strategy.labelEn),
                            color = if (isSelected) TextPrimary else TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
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
internal fun AiSnapViewfinderCard(
    formState: AiSnapFormState,
    laserOffset: Float,
    activeGeminiModel: String = GeminiService.DEFAULT_GEMINI_MODEL,
    onClearImage: () -> Unit,
    onLoadPreset: (CategoryType, Bitmap) -> Unit,
    onAnalyze: () -> Unit
) {
    val bmp = formState.imageBitmap
    val modelLabel = GeminiService.resolveModelLabel(activeGeminiModel)
    CrystalCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (bmp != null) EmeraldMist else WarmChampagne)
                    )
                    Text(
                        text = if (bmp != null) {
                            tr("โหลดรูปเรียบร้อย พร้อมวิเคราะห์", "Photo ready to analyze")
                        } else {
                            tr("พร้อมถ่ายหรือเลือกรูป", "Ready for a photo")
                        },
                        color = if (bmp != null) EmeraldMist else TextSecondary,
                        fontFamily = ChillaxRoundedDisplayFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (bmp != null) {
                    IconButton(
                        onClick = onClearImage,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("clear_image_button")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(CrystalGlassElevated)
                                .border(1.dp, SpecularBorder, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = tr("ลบรูปภาพ", "Clear Target Image"),
                                tint = TextPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9.5f)
                    .clip(RoundedCornerShape(20.dp))
                    .background(CrystalGlassWell)
                    .border(
                        width = 1.dp,
                        brush = Brush.linearGradient(
                            listOf(
                                if (bmp != null) CrystalIce.copy(alpha = 0.65f) else CrystalIce.copy(alpha = 0.4f),
                                SpecularBorder,
                                CrystalDivider
                            )
                        ),
                        shape = RoundedCornerShape(20.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                val scanMaxDp = (maxHeight - 6.dp).coerceAtLeast(1.dp)
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Captured Telemetry Visual",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )

                    if (formState.isAnalyzing) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(CrystalIce.copy(alpha = 0.20f))
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .align(Alignment.TopCenter)
                                .padding(top = scanMaxDp * laserOffset)
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(
                                            Color.Transparent,
                                            CrystalIce,
                                            Color.White,
                                            CrystalIce,
                                            Color.Transparent
                                        )
                                    )
                                )
                        )
                    }
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(CrystalIce.copy(alpha = 0.14f))
                                .border(1.dp, CrystalIce.copy(alpha = 0.35f), RoundedCornerShape(16.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.CameraAlt,
                                contentDescription = null,
                                tint = CrystalIce,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = tr("ถ่ายรูปหรือเลือกรูปเพื่อเริ่มวิเคราะห์", "Ready to snap or pick a photo"),
                            color = TextPrimary,
                            fontFamily = ChillaxRoundedDisplayFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                        Text(
                            text = tr("กดถ่ายรูป เลือกรูปจากอัลบั้ม หรือแตะปุ่มด้านล่างเพื่อลองตัวอย่าง", "Tap Camera, Gallery, or try a sample below"),
                            color = TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                }
            }

            CrystalButton(
                text = if (formState.isAnalyzing) {
                    tr("$modelLabel กำลังประเมินแคลอรี่ & แมโคร...", "$modelLabel analyzing macros...")
                } else {
                    tr("ประเมินแคลอรี่ & แมโครด้วย $modelLabel", "Analyze Calories & Macros ($modelLabel)")
                },
                icon = if (formState.isAnalyzing) null else Icons.Default.AutoAwesome,
                enabled = !formState.isAnalyzing,
                onClick = {
                    if (formState.imageBitmap == null) {
                        onLoadPreset(formState.category, SampleTelemetryGenerators.generateSample(formState.category))
                    } else {
                        onAnalyze()
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                testTag = "analyze_gemini_button"
            )

            AnimatedVisibility(
                visible = formState.statusMessage != null,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                formState.statusMessage?.let { msg ->
                    val isErr = msg.contains("error", ignoreCase = true) || msg.contains("⚠️")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background((if (isErr) SoftCoralRose else EmeraldMist).copy(alpha = 0.12f))
                            .border(
                                1.dp,
                                if (isErr) SoftCoralRose.copy(alpha = 0.45f) else EmeraldMist.copy(alpha = 0.45f),
                                RoundedCornerShape(12.dp)
                            )
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (isErr) Icons.Default.Close else Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = if (isErr) SoftCoralRose else EmeraldMist,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = msg,
                            color = TextPrimary,
                            fontSize = 11.sp,
                            lineHeight = 15.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun CategoryChip(
    category: CategoryType,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String
) {
    val bgBrush = if (isSelected) {
        Brush.verticalGradient(listOf(CrystalIce.copy(alpha = 0.20f), CrystalIce.copy(alpha = 0.10f)))
    } else {
        Brush.verticalGradient(listOf(CrystalGlassElevated, CrystalGlassWell))
    }

    Box(
        modifier = modifier
            .testTag(testTag)
            .heightIn(min = 48.dp)
            .shadow(if (isSelected) 6.dp else 1.dp, RoundedCornerShape(14.dp), spotColor = CrystalIce.copy(alpha = 0.25f))
            .clip(RoundedCornerShape(14.dp))
            .background(bgBrush)
            .border(1.5.dp, if (isSelected) CrystalIce else SpecularBorder, RoundedCornerShape(14.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(color = CrystalIce),
                onClick = onClick
            )
            .padding(horizontal = 4.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(text = category.iconEmoji, fontSize = 14.sp)
            Text(
                text = category.displayName,
                color = if (isSelected) CrystalIce else TextSecondary,
                fontFamily = ChillaxRoundedDisplayFamily,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun TelemetryField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    testTag: String,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Default,
    onImeAction: (() -> Unit)? = null
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, color = TextSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        modifier = modifier
            .fillMaxWidth()
            .testTag(testTag),
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
        keyboardActions = KeyboardActions(
            onDone = { onImeAction?.invoke() },
            onSearch = { onImeAction?.invoke() },
            onGo = { onImeAction?.invoke() }
        ),
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = TextPrimary,
            unfocusedTextColor = TextPrimary,
            focusedBorderColor = CrystalIce,
            unfocusedBorderColor = SpecularBorder,
            focusedContainerColor = CrystalGlassWell,
            unfocusedContainerColor = CrystalGlassWell
        )
    )
}
