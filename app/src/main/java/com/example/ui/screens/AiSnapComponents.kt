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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.CategoryType
import com.example.ui.components.CrystalButton
import com.example.ui.components.CrystalCard
import com.example.ui.components.CrystalPill
import com.example.ui.theme.ChillaxRoundedDisplayFamily
import com.example.ui.theme.ClaySurfaceBottom
import com.example.ui.theme.ClaySurfaceTop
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

@Composable
internal fun AiSnapQuickMealsCard(
    activeDate: String,
    todayMealsCount: Int,
    onOpenCustomMealDialog: () -> Unit,
    onAddMeal: (name: String, calories: Int, protein: Double, carbs: Double, fat: Double, sodium: Int, mealType: String) -> Unit
) {
    CrystalCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("add_meal_hub_card"),
        cornerRadius = 22.dp
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = tr("🍽️ เพิ่มมื้ออาหารเข้าวันที่ $activeDate", "🍽️ Log Meal for $activeDate"),
                    color = EmeraldMist,
                    fontFamily = ChillaxRoundedDisplayFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                CrystalPill(
                    text = tr("วันนี้ $todayMealsCount มื้อ", "$todayMealsCount Meals"),
                    accentColor = CrystalIce
                )
            }

            CrystalButton(
                text = tr("✍️ กรอกเพิ่มมื้ออาหารเอง (ชื่อเมนู + P/C/F)", "✍️ Add Custom Meal (Manual Entry)"),
                icon = Icons.Default.Add,
                isPrimary = true,
                onClick = onOpenCustomMealDialog,
                modifier = Modifier.fillMaxWidth(),
                testTag = "ai_hub_open_custom_meal_dialog_button"
            )

            Text(
                text = tr("⚡ กดเพิ่มเมนูยอดฮิตใน 1 แตะ:", "⚡ 1-Tap Quick Add Favorites:"),
                color = TextSecondary,
                fontSize = 11.sp
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CrystalButton(
                    text = tr("+ อกไก่ลีน (320)", "+ Lean Chicken (320)"),
                    icon = Icons.Default.Add,
                    isPrimary = false,
                    onClick = {
                        onAddMeal("อกไก่ย่างลีน + ไข่ต้ม 2 ฟอง", 320, 42.0, 4.0, 9.0, 380, "มื้อเสริมโปรตีน")
                    },
                    modifier = Modifier.weight(1f)
                )
                CrystalButton(
                    text = tr("+ ข้าวมันไก่ต้ม (530)", "+ Chicken Rice (530)"),
                    icon = Icons.Default.Add,
                    isPrimary = false,
                    onClick = {
                        onAddMeal("ข้าวมันไก่ต้มลีน (ไม่หนัง)", 530, 34.0, 62.0, 15.0, 780, "มื้อกลางวัน")
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CrystalButton(
                    text = "+ Salmon Bowl (580)",
                    icon = Icons.Default.Add,
                    isPrimary = false,
                    onClick = {
                        onAddMeal("Grilled Salmon Quinoa Bowl", 580, 44.0, 52.0, 18.0, 490, "มื้อเย็น")
                    },
                    modifier = Modifier.weight(1f)
                )
                CrystalButton(
                    text = tr("+ เวย์โปรตีน (130)", "+ Whey Shake (130)"),
                    icon = Icons.Default.Add,
                    isPrimary = false,
                    onClick = {
                        onAddMeal("Whey Protein Isolate 1.5 Scoop", 130, 27.0, 2.0, 1.0, 95, "อาหารว่าง")
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
internal fun AiSnapViewfinderCard(
    formState: AiSnapFormState,
    laserOffset: Float,
    onClearImage: () -> Unit,
    onLoadPreset: (CategoryType, Bitmap) -> Unit,
    onAnalyze: () -> Unit
) {
    val bmp = formState.imageBitmap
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
                        text = if (bmp != null) "LIVE TELEMETRY TARGET LOADED" else "TARGET VIEWFINDER (STANDBY)",
                        color = if (bmp != null) EmeraldMist else TextSecondary,
                        fontFamily = ChillaxRoundedDisplayFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp
                    )
                }

                if (bmp != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "${bmp.width}×${bmp.height}",
                            color = TextSecondary,
                            fontSize = 10.sp
                        )
                        IconButton(
                            onClick = onClearImage,
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(CrystalGlassElevated)
                                .border(1.dp, SpecularBorder, CircleShape)
                                .testTag("clear_image_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Clear Target Image",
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
                                .background(Color(0x380284C7))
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
                            text = tr("พร้อมถ่ายภาพหรือโหลดตัวอย่างวิเคราะห์", "Ready to Capture or Load Telemetry"),
                            color = TextPrimary,
                            fontFamily = ChillaxRoundedDisplayFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                        Text(
                            text = tr("ใช้กล้อง AI ด้านบน หรือเลือกตัวอย่างเมนูเพื่อทดสอบ", "Use Camera Snap or tap any preset above"),
                            color = TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                }
            }

            CrystalButton(
                text = if (formState.isAnalyzing) {
                    tr("Gemini 3.8 Flash กำลังประเมินแคลอรี่ & แมโคร...", "Gemini 3.8 Flash analyzing macros...")
                } else {
                    tr("ประเมินแคลอรี่ & แมโครด้วย Gemini 3.8 Flash", "Analyze Calories & Macros (Gemini 3.8)")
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
                            .background(if (isErr) Color(0x25F43F5E) else Color(0x2510B981))
                            .border(
                                1.dp,
                                if (isErr) SoftCoralRose.copy(alpha = 0.4f) else EmeraldMist.copy(alpha = 0.4f),
                                RoundedCornerShape(12.dp)
                            )
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (msg.contains("error", ignoreCase = true)) Icons.Default.Close else Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = if (msg.contains("error", ignoreCase = true)) SoftCoralRose else EmeraldMist,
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
        Brush.verticalGradient(listOf(Color(0xFF38BDF8).copy(alpha = 0.35f), Color(0xFF0284C7).copy(alpha = 0.18f)))
    } else {
        Brush.verticalGradient(listOf(ClaySurfaceTop.copy(alpha = 0.6f), ClaySurfaceBottom.copy(alpha = 0.5f)))
    }

    Box(
        modifier = modifier
            .testTag(testTag)
            .height(44.dp)
            .shadow(if (isSelected) 8.dp else 2.dp, RoundedCornerShape(18.dp), spotColor = CrystalIce.copy(alpha = 0.3f))
            .clip(RoundedCornerShape(18.dp))
            .background(bgBrush)
            .border(1.5.dp, if (isSelected) CrystalIce else SpecularBorder, RoundedCornerShape(18.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(color = CrystalIce),
                onClick = onClick
            )
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "${category.iconEmoji} ${category.displayName}",
            color = if (isSelected) CrystalIce else TextSecondary,
            fontFamily = ChillaxRoundedDisplayFamily,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            fontSize = 11.sp,
            maxLines = 1
        )
    }
}

@Composable
internal fun PresetPill(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String
) {
    Box(
        modifier = modifier
            .testTag(testTag)
            .height(34.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(CrystalGlassElevated)
            .border(1.dp, SpecularBorder, RoundedCornerShape(12.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(color = CrystalIce),
                onClick = onClick
            )
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = title,
            color = TextPrimary,
            fontFamily = ChillaxRoundedDisplayFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 11.sp,
            maxLines = 1
        )
    }
}

@Composable
internal fun TelemetryField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    testTag: String,
    imeAction: ImeAction = ImeAction.Default,
    onImeAction: (() -> Unit)? = null
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, color = TextSecondary, fontSize = 11.sp) },
        modifier = modifier
            .fillMaxWidth()
            .testTag(testTag),
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = imeAction),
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
