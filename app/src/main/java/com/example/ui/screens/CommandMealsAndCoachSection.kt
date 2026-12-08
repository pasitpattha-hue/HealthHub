package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.MealEntity
import com.example.data.model.GeminiChatMessage
import com.example.data.model.TomorrowPlanSummary
import com.example.ui.components.CrystalCard
import com.example.ui.components.CrystalPill
import com.example.ui.components.CrystalSectionHeader
import com.example.ui.components.CrystalSurfaceWell
import com.example.ui.components.SwipeableDailyMealsCarousel
import com.example.ui.theme.ChillaxRoundedDisplayFamily
import com.example.ui.theme.CrystalDivider
import com.example.ui.theme.CrystalGlassElevated
import com.example.ui.theme.CrystalGlassWell
import com.example.ui.theme.CrystalIce
import com.example.ui.theme.CrystalIceLight
import com.example.ui.theme.CrystalViolet
import com.example.ui.theme.EmeraldMist
import com.example.ui.theme.OutfitBodyFamily
import com.example.ui.theme.SpecularBorder
import com.example.ui.theme.TextOnCrystal
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.WarmChampagne
import com.example.ui.theme.tr

@Composable
internal fun DailyMealsHealthConnectCard(
    todayMeals: List<MealEntity>,
    currentDate: String,
    exactIntake: Int,
    exactTdee: Int,
    isGoogleHealthSyncing: Boolean,
    onDeleteMeal: (Long) -> Unit,
    onOpenAiSnap: () -> Unit,
    onSyncToGoogleHealth: () -> Unit,
    onOpenEcosystemGuide: () -> Unit
) {
    CrystalCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("daily_meals_and_health_sync_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CrystalSectionHeader(
                title = tr(
                    "มื้ออาหารวันนี้ (${todayMeals.size})",
                    "Today's Meals (${todayMeals.size})"
                ),
                subtitle = currentDate,
                icon = Icons.Filled.Restaurant,
                accentColor = EmeraldMist,
                trailing = {
                    CrystalPill(text = "$exactIntake kcal", accentColor = CrystalIce)
                }
            )

            if (todayMeals.isNotEmpty()) {
                SwipeableDailyMealsCarousel(
                    meals = todayMeals,
                    onDeleteMeal = onDeleteMeal
                )
            } else {
                CrystalSurfaceWell(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onOpenAiSnap
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = tr(
                                "ยังไม่ได้บันทึกมื้ออาหาร แตะเพื่อสแกนด้วย AI",
                                "No meals logged yet. Tap to snap with AI."
                            ),
                            color = TextSecondary,
                            fontFamily = OutfitBodyFamily,
                            fontSize = 12.sp
                        )
                        CrystalPill(text = tr("+ เพิ่ม", "+ Add"), accentColor = CrystalIce)
                    }
                }
            }

            CrystalSurfaceWell(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 14.dp,
                accentColor = EmeraldMist
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = "Health Connect",
                            tint = EmeraldMist,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Health Connect • TDEE $exactTdee",
                            color = EmeraldMist,
                            fontFamily = ChillaxRoundedDisplayFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("dashboard_health_connect_expenditure_readout")
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(EmeraldMist.copy(alpha = 0.18f))
                                .border(1.dp, EmeraldMist.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                                .clickable(enabled = !isGoogleHealthSyncing) { onSyncToGoogleHealth() }
                                .padding(horizontal = 9.dp, vertical = 5.dp)
                                .testTag("dashboard_sync_google_health_button"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Sync,
                                contentDescription = null,
                                tint = EmeraldMist,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = tr("ซิงค์", "Sync"),
                                color = EmeraldMist,
                                fontFamily = ChillaxRoundedDisplayFamily,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.testTag("dashboard_health_connect_nutrient_push_readout")
                            )
                        }
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(CrystalGlassElevated)
                                .border(1.dp, CrystalDivider, RoundedCornerShape(10.dp))
                                .clickable { onOpenEcosystemGuide() }
                                .padding(horizontal = 9.dp, vertical = 5.dp)
                                .testTag("open_ecosystem_guide_button"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Hub,
                                contentDescription = null,
                                tint = CrystalIceLight,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = tr("แอป", "Apps"),
                                color = CrystalIceLight,
                                fontFamily = ChillaxRoundedDisplayFamily,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.testTag("dashboard_read_expenditure_button")
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun TomorrowActionPlanCard(
    tomorrowPlan: TomorrowPlanSummary,
    onToggleTomorrowSlot: (String) -> Unit
) {
    CrystalCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("tomorrow_action_plan_card"),
        accentGlow = WarmChampagne
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CrystalSectionHeader(
                title = tr("แผนปฏิบัติการพรุ่งนี้", "Tomorrow's Action Plan"),
                subtitle = tomorrowPlan.targetDateLabel,
                icon = Icons.Filled.EventAvailable,
                accentColor = WarmChampagne,
                trailing = {
                    CrystalPill(
                        text = "${tomorrowPlan.recommendedIntakeKcal} kcal",
                        accentColor = WarmChampagne
                    )
                }
            )

            CrystalSurfaceWell(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 14.dp,
                accentColor = WarmChampagne
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    tomorrowPlan.keyFocusPoints.forEach { point ->
                        Text(
                            text = point,
                            color = TextPrimary,
                            fontFamily = OutfitBodyFamily,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                tomorrowPlan.scheduleSlots.forEach { slot ->
                    CrystalSurfaceWell(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("tomorrow_slot_${slot.id}"),
                        cornerRadius = 14.dp,
                        accentColor = if (slot.isCompleted) EmeraldMist else null,
                        onClick = { onToggleTomorrowSlot(slot.id) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = slot.timeBlock,
                                        color = CrystalIceLight,
                                        fontFamily = ChillaxRoundedDisplayFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp,
                                        maxLines = 1
                                    )
                                    CrystalPill(text = slot.targetMetric, accentColor = EmeraldMist)
                                }
                                Text(
                                    text = slot.title,
                                    color = if (slot.isCompleted) EmeraldMist else TextPrimary,
                                    fontFamily = ChillaxRoundedDisplayFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp
                                )
                            }
                            Checkbox(
                                checked = slot.isCompleted,
                                onCheckedChange = { onToggleTomorrowSlot(slot.id) },
                                modifier = Modifier.size(36.dp),
                                colors = CheckboxDefaults.colors(
                                    checkedColor = EmeraldMist,
                                    checkmarkColor = TextOnCrystal,
                                    uncheckedColor = TextSecondary
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun GeminiCoachChatCard(
    geminiChatMessages: List<GeminiChatMessage>,
    isGeminiTyping: Boolean,
    chatInput: String,
    onChatInputChange: (String) -> Unit,
    onSendGeminiMessage: (String) -> Unit
) {
    CrystalCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("gemini_coach_chat_card"),
        accentGlow = CrystalViolet
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CrystalSectionHeader(
                title = tr("โค้ชสุขภาพ Gemini AI", "Gemini AI Coach"),
                subtitle = tr("วิเคราะห์จากข้อมูลโภชนาการและการซ้อมจริง", "Context-aware metabolic guidance"),
                icon = Icons.Filled.AutoAwesome,
                accentColor = CrystalViolet,
                trailing = {
                    CrystalPill(text = "Gemini 3.8", accentColor = CrystalViolet)
                }
            )

            val quickPrompts = listOf(
                tr("พรุ่งนี้ควรกินอะไรดี?", "What should I eat tomorrow?"),
                tr("วิเคราะห์มื้ออาหารและโซเดียมวันนี้", "Analyze today's meals & sodium"),
                tr("สรุปแนวโน้ม 7 วันจากชีต", "Summarize my 7-day trend")
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(quickPrompts) { prompt ->
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 36.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(CrystalViolet.copy(alpha = 0.14f))
                            .border(1.dp, CrystalViolet.copy(alpha = 0.36f), RoundedCornerShape(12.dp))
                            .clickable { onSendGeminiMessage(prompt) }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = prompt,
                            color = TextPrimary,
                            fontFamily = OutfitBodyFamily,
                            fontSize = 11.sp
                        )
                    }
                }
            }

            CrystalSurfaceWell(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 16.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    geminiChatMessages.takeLast(3).forEach { msg ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (msg.isUser) CrystalIce.copy(alpha = 0.14f)
                                    else CrystalGlassElevated
                                )
                                .border(
                                    0.75.dp,
                                    if (msg.isUser) CrystalIce.copy(alpha = 0.32f) else CrystalDivider,
                                    RoundedCornerShape(12.dp)
                                )
                                .padding(11.dp)
                        ) {
                            Text(
                                text = if (msg.isUser) {
                                    "${tr("คุณ", "You")} • ${msg.timestampLabel}"
                                } else {
                                    "${tr("โค้ช Gemini", "Gemini Coach")} • ${msg.timestampLabel}"
                                },
                                color = if (msg.isUser) CrystalIceLight else CrystalViolet,
                                fontFamily = ChillaxRoundedDisplayFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = msg.message,
                                color = TextPrimary,
                                fontFamily = OutfitBodyFamily,
                                fontSize = 12.sp,
                                lineHeight = 18.sp
                            )
                        }
                    }

                    if (isGeminiTyping) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = CrystalViolet,
                                strokeWidth = 2.dp
                            )
                            Text(
                                text = tr("โค้ช Gemini กำลังวิเคราะห์...", "Gemini Coach is thinking..."),
                                color = TextSecondary,
                                fontFamily = OutfitBodyFamily,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = chatInput,
                    onValueChange = onChatInputChange,
                    placeholder = {
                        Text(
                            tr("พิมพ์ถามโค้ช Gemini...", "Ask Gemini Coach..."),
                            color = TextTertiary,
                            fontSize = 12.sp
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("gemini_chat_input"),
                    singleLine = true,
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
                IconButton(
                    onClick = {
                        if (chatInput.isNotBlank()) {
                            onSendGeminiMessage(chatInput)
                            onChatInputChange("")
                        }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Brush.linearGradient(listOf(CrystalIceLight, CrystalIce)))
                        .testTag("gemini_chat_send_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = tr("ส่งข้อความ", "Send to Gemini"),
                        tint = TextOnCrystal
                    )
                }
            }
        }
    }
}
