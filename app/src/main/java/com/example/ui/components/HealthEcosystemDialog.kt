package com.example.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.health.connect.client.HealthConnectClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.health.HuaweiHealthStatus
import com.example.ui.theme.ChillaxRoundedDisplayFamily
import com.example.ui.theme.CrystalDivider
import com.example.ui.theme.CrystalIce
import com.example.ui.theme.CrystalIceLight
import com.example.ui.theme.EmeraldMist
import com.example.ui.theme.ObsidianDeep
import com.example.ui.theme.OutfitBodyFamily
import com.example.ui.theme.SoftCoralRose
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarmChampagne
import com.example.ui.theme.tr

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HealthEcosystemDialog(
    isSyncing: Boolean,
    syncStatusMessage: String,
    isHealthConnectAvailable: Boolean = true,
    hasHealthConnectPermission: Boolean = false,
    healthConnectSdkStatus: Int = HealthConnectClient.SDK_AVAILABLE,
    onRequestPermissions: () -> Unit = {},
    onSyncAll: () -> Unit,
    onSyncFullHistory: () -> Unit = {},
    huaweiHealthStatus: HuaweiHealthStatus = HuaweiHealthStatus(),
    isHuaweiHealthSyncing: Boolean = false,
    huaweiHealthSyncMessage: String = "",
    onConnectHuaweiHealth: () -> Unit = {},
    onSyncHuaweiHistory: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val infoColor = when {
        !isHealthConnectAvailable -> SoftCoralRose
        hasHealthConnectPermission -> EmeraldMist
        else -> WarmChampagne
    }
    val connectionSummaryText = when {
        healthConnectSdkStatus == HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED ->
            tr(
                "⚠️ ยังไม่ได้ติดตั้งหรืออัปเดต Google Health Connect กรุณากด 'ขอสิทธิ์เข้าถึง' หรือติดตั้งจาก Play Store",
                "⚠️ Google Health Connect requires installation or update from Play Store before syncing."
            )
        !isHealthConnectAvailable ->
            tr(
                "⚠️ อุปกรณ์นี้ยังไม่รองรับ Google Health Connect",
                "⚠️ Google Health Connect is not available on this device."
            )
        hasHealthConnectPermission ->
            tr(
                "✅ เชื่อมต่อ Google Health Connect แล้ว! รายการอาหารและน้ำหนักที่บันทึกจะซิงค์ไปยัง Google Fit และ Samsung Health อัตโนมัติ",
                "✅ Health Connect connected! Logged meals and weight sync across Google Fit and Samsung Health."
            )
        else ->
            tr(
                "🔐 Health Connect พร้อมใช้งานแล้ว แต่ยังไม่ได้อนุญาตสิทธิ์ — กด 'ขอสิทธิ์เข้าถึง' เพื่อเปิดส่งรายการอาหาร",
                "🔐 Health Connect is available. Tap 'Grant Access' to authorize meal & nutrition sync."
            )
    }

    BasicAlertDialog(onDismissRequest = onDismiss) {
        CrystalCard(
            modifier = Modifier
                .imePadding()
                .fillMaxWidth()
                .heightIn(max = 680.dp),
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
                    title = tr("ศูนย์เชื่อมต่อระบบสุขภาพ", "Health Ecosystem Hub"),
                    subtitle = tr("สะพานซิงค์ผ่าน Android Health Connect", "Unified bridge via Android Health Connect"),
                    icon = Icons.Filled.Hub,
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

                CrystalSurfaceWell(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 15.dp,
                    accentColor = infoColor
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = infoColor,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = connectionSummaryText,
                            color = TextSecondary,
                            fontFamily = OutfitBodyFamily,
                            fontSize = 11.sp,
                            lineHeight = 16.sp
                        )
                    }
                }

                EcosystemAppCard(
                    title = "Samsung Health",
                    badgeText = "Native Sync",
                    badgeColor = CrystalIceLight,
                    description = tr(
                        "ซิงค์สารอาหารและน้ำหนักตัวเข้า Samsung Health & Galaxy Watch",
                        "Syncs calories, macros, sodium, and weight with Samsung Health"
                    ),
                    steps = listOf(
                        tr("1. เปิด Samsung Health > การตั้งค่า > Health Connect", "1. Open Samsung Health > Settings > Health Connect"),
                        tr("2. เปิดสิทธิ์ 'อาหาร' และ 'น้ำหนัก' ทั้งหมด", "2. Enable Nutrition & Weight permissions")
                    )
                )

                EcosystemAppCard(
                    title = "MyFitnessPal",
                    badgeText = "Food Bridge",
                    badgeColor = WarmChampagne,
                    description = tr(
                        "ส่งมื้ออาหารจากกล้อง Gemini AI เข้าไดอารี่ MyFitnessPal อัตโนมัติ",
                        "Pushes AI-logged meals directly to MyFitnessPal Food Diary"
                    ),
                    steps = listOf(
                        tr("1. เปิด MyFitnessPal > More > Apps & Devices > Health Connect", "1. Open MyFitnessPal > More > Apps & Devices > Health Connect"),
                        tr("2. กด Connect และอนุญาตข้อมูลสารอาหาร", "2. Connect and authorize Nutrition access")
                    )
                )

                EcosystemAppCard(
                    title = "Google Health / Fit",
                    badgeText = "Central Hub",
                    badgeColor = EmeraldMist,
                    description = tr(
                        "ซิงค์สองทาง: อ่านแคลอรี่เผาผลาญ (TDEE/Active) และส่งโภชนาการ",
                        "Bidirectional sync for Active Burn expenditure and Nutrition records"
                    ),
                    steps = listOf(
                        tr("1. กดปุ่ม 'ขอสิทธิ์เข้าถึง' ด้านล่างเพื่อเชื่อม Health Connect", "1. Tap 'Grant Access' below to connect Health Connect"),
                        tr("2. เปิด Google Fit > โปรไฟล์ > การตั้งค่า > ซิงค์ Fit กับ Health Connect เพื่อดูรายการอาหาร", "2. Open Google Fit > Profile > Settings > Sync Fit with Health Connect to view meals")
                    )
                )

                HuaweiHealthKitCard(
                    status = huaweiHealthStatus,
                    isSyncing = isHuaweiHealthSyncing,
                    statusMessage = huaweiHealthSyncMessage,
                    onConnect = onConnectHuaweiHealth,
                    onSyncHistory = onSyncHuaweiHistory
                )

                if (syncStatusMessage.isNotBlank()) {
                    CrystalSurfaceWell(modifier = Modifier.fillMaxWidth(), cornerRadius = 12.dp) {
                        Text(
                            text = syncStatusMessage,
                            color = TextPrimary,
                            fontFamily = OutfitBodyFamily,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(11.dp)
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CrystalButton(
                        text = if (isSyncing) {
                            tr("กำลังซิงค์เข้า Health Ecosystem...", "Syncing to Health Ecosystem...")
                        } else {
                            tr("ซิงค์ข้อมูลเข้า Health Ecosystem", "Sync All to Health Ecosystem")
                        },
                        icon = Icons.Default.CloudSync,
                        onClick = onSyncAll,
                        enabled = !isSyncing,
                        isPrimary = true,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "ecosystem_sync_all_button"
                    )

                    CrystalButton(
                        text = tr("ซิงค์ข้อมูลย้อนหลังทั้งหมดเข้า Health Connect", "Backfill Full History"),
                        icon = Icons.Default.CloudSync,
                        onClick = onSyncFullHistory,
                        enabled = !isSyncing,
                        isPrimary = false,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "ecosystem_sync_full_history_button"
                    )

                    CrystalButton(
                        text = if (hasHealthConnectPermission) {
                            tr("ตรวจสอบ / ขอสิทธิ์ Health Connect อีกครั้ง", "Manage / Re-request Access")
                        } else {
                            tr("ขอสิทธิ์เข้าถึง", "Grant Access")
                        },
                        icon = Icons.Default.LockOpen,
                        onClick = {
                            if (healthConnectSdkStatus == HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED) {
                                openHealthConnectPlayStore(context)
                            } else {
                                onRequestPermissions()
                            }
                        },
                        isPrimary = false,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "request_health_connect_permissions_dialog_button"
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CrystalButton(
                            text = tr("ตั้งค่าสิทธิ์", "Permissions"),
                            icon = Icons.Default.Settings,
                            onClick = { openHealthConnectSettings(context) },
                            isPrimary = false,
                            modifier = Modifier.weight(1f),
                            testTag = "open_health_connect_settings_button"
                        )
                        CrystalButton(
                            text = tr("ปิด", "Close"),
                            onClick = onDismiss,
                            isPrimary = false,
                            modifier = Modifier.weight(1f),
                            testTag = "ecosystem_dismiss_button"
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HuaweiHealthKitCard(
    status: HuaweiHealthStatus,
    isSyncing: Boolean,
    statusMessage: String,
    onConnect: () -> Unit,
    onSyncHistory: () -> Unit
) {
    val accent = when {
        status.isAuthorized -> EmeraldMist
        status.isAgConnectConfigured && status.isHmsCoreInstalled && status.isHuaweiHealthInstalled -> CrystalIceLight
        else -> SoftCoralRose
    }
    val badge = when {
        status.isAuthorized -> "HMS Connected"
        status.isAgConnectConfigured -> "Ready to Auth"
        else -> "HMS Setup"
    }

    CrystalSurfaceWell(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 16.dp,
        accentColor = accent
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(accent)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Huawei Health (HMS Kit)",
                        color = TextPrimary,
                        fontFamily = ChillaxRoundedDisplayFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
                CrystalPill(text = badge, accentColor = accent)
            }

            Text(
                text = tr(
                    "ส่งรายการอาหาร (DT_INSTANTANEOUS_NUTRITION_FACTS) และน้ำหนักเข้า Huawei Health & นาฬิกา Huawei โดยตรง",
                    "Push meals (DT_INSTANTANEOUS_NUTRITION_FACTS) & weight directly to Huawei Health & Huawei Watch"
                ),
                color = TextSecondary,
                fontFamily = OutfitBodyFamily,
                fontSize = 11.sp,
                lineHeight = 15.sp
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                HuaweiCheckPill("AGC JSON", status.isAgConnectConfigured, Modifier.weight(1f))
                HuaweiCheckPill("HMS Core", status.isHmsCoreInstalled, Modifier.weight(1f))
                HuaweiCheckPill("HW Health", status.isHuaweiHealthInstalled, Modifier.weight(1f))
                HuaweiCheckPill("Auth", status.isAuthorized, Modifier.weight(1f))
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(ObsidianDeep.copy(alpha = 0.72f))
                    .border(0.75.dp, CrystalDivider, RoundedCornerShape(10.dp))
                    .padding(9.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = "Package: com.aistudio.healthhub.kxmpzq",
                    color = TextSecondary,
                    fontFamily = OutfitBodyFamily,
                    fontSize = 10.sp
                )
                Text(
                    text = "SHA-256: 08:E7:40:21:B0:2D:B1:89:AF:44:DA:3F:5E:C3:A0:F8:D6:04:C5:E3:B0:B7:76:80:2C:4D:5A:CE:B9:2D:0C:DD",
                    color = TextSecondary,
                    fontFamily = OutfitBodyFamily,
                    fontSize = 9.sp,
                    lineHeight = 13.sp
                )
                Text(
                    text = tr(
                        "นำไฟล์ agconnect-services.json จาก AppGallery Connect ใส่ใน app/ และเปิดสิทธิ์ Nutrition Read/Write",
                        "Place agconnect-services.json in app/ and enable Nutrition Read/Write scopes in AppGallery Connect"
                    ),
                    color = TextSecondary,
                    fontFamily = OutfitBodyFamily,
                    fontSize = 10.sp,
                    lineHeight = 14.sp
                )
                if (statusMessage.isNotBlank()) {
                    Text(
                        text = statusMessage,
                        color = accent,
                        fontFamily = OutfitBodyFamily,
                        fontSize = 10.sp,
                        lineHeight = 14.sp
                    )
                }
            }

            CrystalButton(
                text = if (status.isAuthorized) {
                    tr("เชื่อมต่อ Huawei Health แล้ว • ตรวจสอบสิทธิ์", "Huawei Health Authorized")
                } else {
                    tr("เชื่อมต่อ Huawei Health (HMS)", "Connect Huawei Health (HMS)")
                },
                icon = Icons.Default.LockOpen,
                onClick = onConnect,
                enabled = !isSyncing,
                isPrimary = false,
                modifier = Modifier.fillMaxWidth(),
                testTag = "connect_huawei_health_button"
            )

            CrystalButton(
                text = if (isSyncing) {
                    tr("กำลังซิงค์เข้า Huawei Health...", "Syncing to Huawei Health...")
                } else {
                    tr("ซิงค์อาหารทั้งหมดเข้า Huawei Health", "Sync All Meals to Huawei Health")
                },
                icon = Icons.Default.CloudSync,
                onClick = onSyncHistory,
                enabled = !isSyncing,
                isPrimary = false,
                modifier = Modifier.fillMaxWidth(),
                testTag = "sync_huawei_health_history_button"
            )
        }
    }
}

@Composable
private fun HuaweiCheckPill(
    label: String,
    ok: Boolean,
    modifier: Modifier = Modifier
) {
    val color = if (ok) EmeraldMist else SoftCoralRose
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = 0.14f))
            .border(0.75.dp, color.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
            .padding(vertical = 4.dp, horizontal = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "${if (ok) "✓" else "✕"} $label",
            color = color,
            fontFamily = OutfitBodyFamily,
            fontSize = 9.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
private fun EcosystemAppCard(
    title: String,
    badgeText: String,
    badgeColor: Color,
    description: String,
    steps: List<String>
) {
    CrystalSurfaceWell(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 16.dp,
        accentColor = badgeColor
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(badgeColor)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = title,
                        color = TextPrimary,
                        fontFamily = ChillaxRoundedDisplayFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
                CrystalPill(text = badgeText, accentColor = badgeColor)
            }

            Text(
                text = description,
                color = TextSecondary,
                fontFamily = OutfitBodyFamily,
                fontSize = 11.sp,
                lineHeight = 15.sp
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(ObsidianDeep.copy(alpha = 0.72f))
                    .border(0.75.dp, CrystalDivider, RoundedCornerShape(10.dp))
                    .padding(9.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                steps.forEach { step ->
                    Text(
                        text = step,
                        color = TextSecondary,
                        fontFamily = OutfitBodyFamily,
                        fontSize = 10.sp,
                        lineHeight = 14.sp
                    )
                }
            }
        }
    }
}

private fun openHealthConnectPlayStore(context: Context) {
    try {
        val intent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("market://details?id=com.google.android.apps.healthdata")
        )
        context.startActivity(intent)
    } catch (_: Exception) {
        try {
            val webIntent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://play.google.com/store/apps/details?id=com.google.android.apps.healthdata")
            )
            context.startActivity(webIntent)
        } catch (_: Exception) {}
    }
}

private fun openHealthConnectSettings(context: Context) {
    try {
        val intent = Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS)
        context.startActivity(intent)
    } catch (_: Exception) {
        try {
            openHealthConnectPlayStore(context)
        } catch (_: Exception) {
            try {
                context.startActivity(Intent(Settings.ACTION_SETTINGS))
            } catch (_: Exception) {}
        }
    }
}
