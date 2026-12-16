package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.GeminiChatMessage
import com.example.ui.components.CrystalCard
import com.example.ui.components.CrystalPill
import com.example.ui.components.CrystalSectionHeader
import com.example.ui.components.CrystalSurfaceWell
import com.example.ui.theme.ChillaxRoundedDisplayFamily
import com.example.ui.theme.CrystalDivider
import com.example.ui.theme.CrystalGlassElevated
import com.example.ui.theme.CrystalGlassWell
import com.example.ui.theme.CrystalIce
import com.example.ui.theme.CrystalIceLight
import com.example.ui.theme.CrystalViolet
import com.example.ui.theme.OutfitBodyFamily
import com.example.ui.theme.SpecularBorder
import com.example.ui.theme.TextOnCrystal
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.tr

@Composable
internal fun GeminiCoachChatCard(
    geminiChatMessages: List<GeminiChatMessage>,
    isGeminiTyping: Boolean,
    chatInput: String,
    onChatInputChange: (String) -> Unit,
    onSendGeminiMessage: (String) -> Unit
) {
    var expanded by remember {
        mutableStateOf(isGeminiTyping || geminiChatMessages.any { it.isUser })
    }
    val effectiveExpanded = expanded || isGeminiTyping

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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    CrystalSectionHeader(
                        title = tr("โค้ชสุขภาพ Gemini AI", "Gemini AI Coach"),
                        subtitle = tr(
                            "แตะเพื่อถามหรือวิเคราะห์แนวโน้มจากชีต",
                            "Tap to ask or analyze trends"
                        ),
                        icon = Icons.Filled.AutoAwesome,
                        accentColor = CrystalViolet,
                        trailing = {
                            CrystalPill(text = "Gemini", accentColor = CrystalViolet)
                        }
                    )
                }
                Icon(
                    imageVector = if (effectiveExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = if (effectiveExpanded) tr("ย่อ", "Collapse") else tr("ขยาย", "Expand"),
                    tint = TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }

            AnimatedVisibility(visible = effectiveExpanded) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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

                    if (geminiChatMessages.isNotEmpty() || isGeminiTyping) {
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
    }
}
