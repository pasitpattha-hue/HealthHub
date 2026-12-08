package com.example.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.HealthConstants
import com.example.data.remote.GoogleAppsScriptService
import com.example.ui.theme.ChillaxRoundedDisplayFamily
import com.example.ui.theme.CrystalGlassWell
import com.example.ui.theme.CrystalIce
import com.example.ui.theme.CrystalIceLight
import com.example.ui.theme.EmeraldMist
import com.example.ui.theme.OutfitBodyFamily
import com.example.ui.theme.SpecularBorder
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.WarmChampagne
import com.example.ui.theme.tr

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsDialog(
    currentWebhookUrl: String,
    currentSpreadsheetId: String = HealthConstants.DEFAULT_SPREADSHEET_ID,
    isSyncing: Boolean = false,
    lastSyncTime: String? = null,
    syncStatus: String? = null,
    onSyncNow: () -> Unit = {},
    onSaveConfig: (String, String) -> Unit = { _, _ -> },
    onResetToDefault: () -> Unit = {},
    onSaveUrl: ((String) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var sheetIdInput by remember { mutableStateOf(currentSpreadsheetId) }
    var webhookUrlInput by remember { mutableStateOf(currentWebhookUrl) }

    val isMasterSheet = sheetIdInput.trim() == HealthConstants.DEFAULT_SPREADSHEET_ID ||
        GoogleAppsScriptService.extractSpreadsheetId(sheetIdInput) == HealthConstants.DEFAULT_SPREADSHEET_ID

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = TextPrimary,
        unfocusedTextColor = TextPrimary,
        focusedBorderColor = CrystalIce,
        unfocusedBorderColor = SpecularBorder,
        focusedContainerColor = CrystalGlassWell,
        unfocusedContainerColor = CrystalGlassWell
    )

    BasicAlertDialog(onDismissRequest = onDismiss) {
        CrystalCard(
            modifier = Modifier
                .imePadding()
                .fillMaxWidth()
                .heightIn(max = 650.dp),
            cornerRadius = 26.dp,
            backgroundColor = Color(0xF50B1222),
            accentGlow = CrystalIce
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Header
                CrystalSectionHeader(
                    title = tr("การตั้งค่า Google Sheets", "Google Sheets Settings"),
                    subtitle = tr("ซิงค์ฐานข้อมูลเรียลไทม์และ Apps Script", "Live spreadsheet & webhook bridge"),
                    icon = Icons.Filled.Tune,
                    accentColor = CrystalIce,
                    trailing = {
                        CrystalIconButton(
                            icon = Icons.Filled.Close,
                            contentDescription = tr("ปิด", "Close"),
                            onClick = onDismiss,
                            tint = TextSecondary,
                            sizeDp = 36.dp
                        )
                    }
                )

                // Active Sheet Card
                CrystalSurfaceWell(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 16.dp,
                    accentColor = if (isMasterSheet) EmeraldMist else WarmChampagne
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.TableChart,
                                    contentDescription = null,
                                    tint = CrystalIceLight,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = tr("ฐานข้อมูลที่ใช้งานอยู่", "Active Database"),
                                    color = TextPrimary,
                                    fontFamily = ChillaxRoundedDisplayFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                            }
                            CrystalPill(
                                text = if (isMasterSheet) "Master Hub" else "Custom Sheet",
                                accentColor = if (isMasterSheet) EmeraldMist else WarmChampagne
                            )
                        }

                        Text(
                            text = sheetIdInput.ifBlank { HealthConstants.DEFAULT_SPREADSHEET_ID },
                            color = CrystalIceLight,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CrystalButton(
                                text = tr("เปิดชีต", "Open Sheet"),
                                icon = Icons.AutoMirrored.Filled.OpenInNew,
                                onClick = {
                                    try {
                                        val resolved = GoogleAppsScriptService.extractSpreadsheetId(sheetIdInput)
                                        val url = "https://docs.google.com/spreadsheets/d/$resolved/edit"
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                    } catch (_: Exception) {}
                                },
                                isPrimary = false,
                                modifier = Modifier.weight(1f),
                                testTag = "settings_open_sheet_browser"
                            )
                            CrystalButton(
                                text = tr("สร้างชีตใหม่", "Make Copy"),
                                icon = Icons.Filled.ContentCopy,
                                onClick = {
                                    try {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(HealthConstants.TEMPLATE_COPY_URL)))
                                    } catch (_: Exception) {}
                                },
                                isPrimary = false,
                                modifier = Modifier.weight(1f),
                                testTag = "settings_make_copy_button"
                            )
                        }
                    }
                }

                // Configuration Inputs
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = tr("Google Sheet URL หรือ ID", "Google Sheet URL or ID"),
                            color = TextSecondary,
                            fontFamily = ChillaxRoundedDisplayFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                        OutlinedTextField(
                            value = sheetIdInput,
                            onValueChange = { sheetIdInput = it },
                            placeholder = {
                                Text("https://docs.google.com/spreadsheets/d/...", color = TextTertiary, fontSize = 12.sp)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_sheet_id_input"),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = fieldColors
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = tr("GAS Web App URL (สำหรับส่งข้อมูล)", "GAS Web App URL (Optional Write Bridge)"),
                            color = TextSecondary,
                            fontFamily = ChillaxRoundedDisplayFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                        OutlinedTextField(
                            value = webhookUrlInput,
                            onValueChange = { webhookUrlInput = it },
                            placeholder = {
                                Text("https://script.google.com/macros/s/.../exec", color = TextTertiary, fontSize = 12.sp)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("gas_webhook_url_input"),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = fieldColors
                        )
                    }
                }

                // Live Sync Control
                CrystalSurfaceWell(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 16.dp,
                    accentColor = CrystalIce
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (isSyncing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = CrystalIceLight
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = EmeraldMist,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isSyncing) {
                                        tr("กำลังดึงข้อมูลจาก Google Sheet...", "Syncing Google Sheet...")
                                    } else {
                                        syncStatus ?: tr("พร้อมเชื่อมต่อ", "Ready to sync")
                                    },
                                    color = if (isSyncing) CrystalIceLight else TextPrimary,
                                    fontFamily = OutfitBodyFamily,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (!lastSyncTime.isNullOrBlank()) {
                                    Text(
                                        text = tr("ซิงค์ล่าสุด: $lastSyncTime", "Last synced: $lastSyncTime"),
                                        color = TextTertiary,
                                        fontFamily = OutfitBodyFamily,
                                        fontSize = 10.sp
                                    )
                                }
                            }
                        }

                        CrystalButton(
                            text = if (isSyncing) tr("กำลังซิงค์...", "Syncing...") else tr("ซิงค์ข้อมูลเดี๋ยวนี้", "Sync Now"),
                            icon = Icons.Filled.Sync,
                            onClick = {
                                onSaveConfig(sheetIdInput, webhookUrlInput)
                                onSyncNow()
                            },
                            enabled = !isSyncing,
                            isPrimary = true,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "settings_sync_now_button"
                        )
                    }
                }

                // Bottom Action Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CrystalButton(
                        text = tr("รีเซ็ต Master", "Reset Master"),
                        onClick = {
                            sheetIdInput = HealthConstants.DEFAULT_SPREADSHEET_ID
                            onResetToDefault()
                        },
                        isPrimary = false,
                        modifier = Modifier.weight(1f),
                        testTag = "settings_reset_button"
                    )
                    CrystalButton(
                        text = tr("บันทึก & ปิด", "Save & Close"),
                        onClick = {
                            onSaveConfig(sheetIdInput, webhookUrlInput)
                            onSaveUrl?.invoke(webhookUrlInput)
                            onDismiss()
                        },
                        isPrimary = true,
                        modifier = Modifier.weight(1f),
                        testTag = "settings_save_button"
                    )
                }

                CrystalButton(
                    text = tr("ปิดหน้าต่าง", "Close"),
                    onClick = onDismiss,
                    isPrimary = false,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "settings_cancel_button"
                )
            }
        }
    }
}
