package com.example.ui.components

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.EventRepeat
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.data.model.HealthConstants
import com.example.data.remote.GeminiService
import com.example.data.remote.GoogleAppsScriptService
import com.example.data.remote.GoogleAuthRequestResult
import com.example.data.remote.HealthHubGoogleAuthManager
import com.example.data.remote.HealthHubOtaUpdater
import com.example.data.remote.OtaReleaseInfo
import com.example.data.remote.StravaCredentials
import com.example.data.remote.StravaCurveClient
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale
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

internal fun shouldAutoCollapseAdvancedSettings(
    googleSignedIn: Boolean,
    spreadsheetId: String
): Boolean {
    val trimmed = spreadsheetId.trim()
    val extracted = GoogleAppsScriptService.extractSpreadsheetId(trimmed)
    val isSheetConfigured = trimmed.isNotBlank() &&
        trimmed != HealthConstants.DEFAULT_SPREADSHEET_ID &&
        extracted != HealthConstants.DEFAULT_SPREADSHEET_ID
    return googleSignedIn || isSheetConfigured
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsDialog(
    currentWebhookUrl: String,
    currentSpreadsheetId: String = HealthConstants.DEFAULT_SPREADSHEET_ID,
    isSyncing: Boolean = false,
    lastSyncTime: String? = null,
    syncStatus: String? = null,
    activeYear: Int = 2026,
    googleSignedIn: Boolean = false,
    googleAccountEmail: String = "",
    googleAccountName: String = "",
    isGoogleAuthBusy: Boolean = false,
    currentGeminiApiKey: String = "",
    currentGeminiModel: String = GeminiService.DEFAULT_GEMINI_MODEL,
    availableGeminiModels: List<GeminiService.Companion.AiModelOption> = GeminiService.SUPPORTED_MODELS,
    isLoadingGeminiModels: Boolean = false,
    hasBuiltInGeminiKey: Boolean = false,
    isTestingAi: Boolean = false,
    aiConnectionStatus: String? = null,
    onSetGoogleAuthBusy: (Boolean) -> Unit = {},
    onCompleteGoogleSignIn: (String) -> Unit = {},
    onReportGoogleAuthError: (String) -> Unit = {},
    onSignOutGoogle: () -> Unit = {},
    onSyncNow: () -> Unit = {},
    onSaveConfig: (String, String) -> Unit = { _, _ -> },
    onSaveAiConfig: (String, String) -> Unit = { _, _ -> },
    onRefreshGeminiModels: (String) -> Unit = {},
    onTestAiConnection: (String, String) -> Unit = { _, _ -> },
    onResetToDefault: () -> Unit = {},
    onExecuteRollover: ((Int) -> Unit)? = null,
    onSaveUrl: ((String) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sheetIdInput by remember(currentSpreadsheetId) { mutableStateOf(currentSpreadsheetId) }
    var webhookUrlInput by remember(currentWebhookUrl) { mutableStateOf(currentWebhookUrl) }
    var geminiKeyInput by remember(currentGeminiApiKey) { mutableStateOf(currentGeminiApiKey) }
    var geminiModelInput by remember(currentGeminiModel) {
        mutableStateOf(GeminiService.normalizeModelId(currentGeminiModel))
    }
    var modelDropdownExpanded by remember { mutableStateOf(false) }
    var showApiKey by remember { mutableStateOf(false) }
    val initialStrava = remember { StravaCurveClient.readCredentials(context) }
    var stravaClientIdInput by remember { mutableStateOf(initialStrava.clientId) }
    var stravaSecretInput by remember { mutableStateOf(initialStrava.clientSecret) }
    var stravaRefreshInput by remember { mutableStateOf(initialStrava.refreshToken) }
    var stravaShowSecret by remember { mutableStateOf(false) }
    val autoCollapse = shouldAutoCollapseAdvancedSettings(googleSignedIn, currentSpreadsheetId)
    var showAdvanced by remember(googleSignedIn, currentSpreadsheetId) {
        mutableStateOf(!autoCollapse)
    }

    var isCheckingOta by remember { mutableStateOf(false) }
    var otaReleaseInfo by remember { mutableStateOf<OtaReleaseInfo?>(null) }
    var otaError by remember { mutableStateOf<String?>(null) }
    var isDownloadingOta by remember { mutableStateOf(false) }
    var otaDownloadBytes by remember { mutableStateOf(0L) }
    var otaTotalBytes by remember { mutableStateOf(0L) }
    var downloadedOtaApk by remember {
        mutableStateOf<File?>(
            HealthHubOtaUpdater.getCachedUpdateApkFile(context).takeIf { it.exists() && it.length() > 0L }
        )
    }

    val googleAuthConsentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { activityResult ->
        val parsed = HealthHubGoogleAuthManager.parseAuthorizationResult(context, activityResult.data)
        parsed
            .onSuccess { token -> onCompleteGoogleSignIn(token) }
            .onFailure { err -> onReportGoogleAuthError(err.message ?: "ยกเลิกการเข้าสู่ระบบ Gmail") }
    }

    fun launchGoogleDriveSignIn() {
        onSetGoogleAuthBusy(true)
        scope.launch {
            when (val res = HealthHubGoogleAuthManager.requestAuthorization(context)) {
                is GoogleAuthRequestResult.Authorized -> onCompleteGoogleSignIn(res.accessToken)
                is GoogleAuthRequestResult.NeedsConsent -> {
                    runCatching {
                        googleAuthConsentLauncher.launch(
                            IntentSenderRequest.Builder(res.intentSender).build()
                        )
                    }.onFailure { err ->
                        onReportGoogleAuthError("เปิดหน้ายืนยันบัญชี Google ไม่ได้: ${err.message}")
                    }
                }
                is GoogleAuthRequestResult.Failed -> onReportGoogleAuthError(res.message)
            }
        }
    }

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
            backgroundColor = com.example.ui.theme.CrystalGlassSurface,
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
                    title = tr("การตั้งค่า & ซิงค์ข้อมูล", "Settings & Cloud Sync"),
                    subtitle = tr("ฐานข้อมูล ${activeYear}_HealthHub • Google Drive & OTA", "${activeYear}_HealthHub • Google Drive & OTA"),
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

                // PRIMARY CONTROL 1: Gmail OAuth & 1-Tap Google Drive Sync
                CrystalSurfaceWell(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 16.dp,
                    accentColor = if (googleSignedIn) EmeraldMist else CrystalIce
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = if (googleSignedIn) Icons.Filled.CloudDone else Icons.Filled.AccountCircle,
                                    contentDescription = null,
                                    tint = if (googleSignedIn) EmeraldMist else CrystalIceLight,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = tr(
                                        "บัญชี Gmail & ซิงค์ Google Drive (1-Tap Sync)",
                                        "Gmail & Google Drive (1-Tap Sync)"
                                    ),
                                    color = TextPrimary,
                                    fontFamily = ChillaxRoundedDisplayFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                            }
                            CrystalPill(
                                text = when {
                                    googleSignedIn -> tr("เชื่อมต่อแล้ว", "Signed In")
                                    !isMasterSheet -> tr("โหมดชีตสำรอง", "Sheet Mode")
                                    else -> tr("ยังไม่เชื่อมต่อ", "Offline")
                                },
                                accentColor = if (googleSignedIn || !isMasterSheet) EmeraldMist else WarmChampagne
                            )
                        }

                        if (googleSignedIn) {
                            val displayAccount = buildString {
                                if (googleAccountName.isNotBlank()) append(googleAccountName)
                                if (googleAccountEmail.isNotBlank()) {
                                    if (isNotEmpty()) append(" • ")
                                    append(googleAccountEmail)
                                }
                            }.ifBlank { tr("เชื่อมต่อบัญชี Gmail แล้ว", "Gmail Connected") }

                            Text(
                                text = displayAccount,
                                color = EmeraldMist,
                                fontFamily = OutfitBodyFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp
                            )
                            Text(
                                text = tr(
                                    "กู้คืนและซิงค์ ${activeYear}_HealthHub ผ่าน Google Drive & Sheets v4 อัตโนมัติ",
                                    "Auto-syncs ${activeYear}_HealthHub via Google Drive & Sheets API v4"
                                ),
                                color = TextSecondary,
                                fontFamily = OutfitBodyFamily,
                                fontSize = 11.sp
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CrystalButton(
                                    text = if (isGoogleAuthBusy || isSyncing) tr("กำลังซิงค์...", "Syncing...") else tr("ซิงค์ Drive", "Sync"),
                                    icon = Icons.Filled.Sync,
                                    onClick = {
                                        onSaveConfig(sheetIdInput, webhookUrlInput)
                                        onSyncNow()
                                    },
                                    enabled = !isGoogleAuthBusy && !isSyncing,
                                    isPrimary = true,
                                    modifier = Modifier.weight(1f),
                                    testTag = "settings_google_sync_drive_button"
                                )
                                CrystalButton(
                                    text = tr("ออกจากระบบ", "Sign Out"),
                                    icon = Icons.AutoMirrored.Filled.Logout,
                                    onClick = onSignOutGoogle,
                                    enabled = !isGoogleAuthBusy && !isSyncing,
                                    isPrimary = false,
                                    modifier = Modifier.weight(1f),
                                    testTag = "settings_google_sign_out_button"
                                )
                            }
                        } else {
                            Text(
                                text = tr(
                                    "เข้าสู่ระบบด้วย Gmail ครั้งเดียว เพื่อดึงไฟล์ ${activeYear}_HealthHub และค่าตั้งจาก Google Drive อัตโนมัติ ไม่ต้องวางลิงก์ชีตเอง",
                                    "Sign in with Gmail once to auto-restore ${activeYear}_HealthHub & config directly from Google Drive."
                                ),
                                color = TextSecondary,
                                fontFamily = OutfitBodyFamily,
                                fontSize = 11.sp
                            )
                            CrystalButton(
                                text = if (isGoogleAuthBusy) tr("กำลังเชื่อมต่อ Gmail...", "Connecting Gmail...") else tr("เข้าสู่ระบบด้วย Gmail (1-Tap Sync)", "Sign in with Gmail (1-Tap Sync)"),
                                icon = Icons.Filled.AccountCircle,
                                onClick = { launchGoogleDriveSignIn() },
                                enabled = !isGoogleAuthBusy && !isSyncing,
                                isPrimary = true,
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "settings_google_sign_in_button"
                            )
                        }

                        // Compact Live Sync Status Row
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                if (isSyncing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        strokeWidth = 2.dp,
                                        color = CrystalIceLight
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = null,
                                        tint = EmeraldMist,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Column {
                                    Text(
                                        text = if (isSyncing) {
                                            tr("กำลังซิงค์ข้อมูล...", "Syncing...")
                                        } else {
                                            syncStatus ?: tr("พร้อมซิงค์ข้อมูล", "Ready to sync")
                                        },
                                        color = if (isSyncing) CrystalIceLight else TextSecondary,
                                        fontFamily = OutfitBodyFamily,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (!lastSyncTime.isNullOrBlank()) {
                                        Text(
                                            text = tr("ล่าสุด: $lastSyncTime", "Last: $lastSyncTime"),
                                            color = TextTertiary,
                                            fontFamily = OutfitBodyFamily,
                                            fontSize = 10.sp
                                        )
                                    }
                                }
                            }
                            if (!googleSignedIn && !isMasterSheet) {
                                Spacer(modifier = Modifier.width(8.dp))
                                CrystalButton(
                                    text = if (isSyncing) tr("กำลังซิงค์...", "Syncing...") else tr("ซิงค์ชีต", "Sync Now"),
                                    icon = Icons.Filled.Sync,
                                    onClick = {
                                        onSaveConfig(sheetIdInput, webhookUrlInput)
                                        onSyncNow()
                                    },
                                    enabled = !isSyncing,
                                    isPrimary = false,
                                    testTag = "settings_sync_now_button"
                                )
                            }
                        }
                    }
                }

                // PRIMARY CONTROL 2: GitHub Releases OTA Updater Card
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
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.SystemUpdate,
                                    contentDescription = null,
                                    tint = CrystalIceLight,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = tr(
                                        "อัปเดตแอป OTA",
                                        "App OTA Updater"
                                    ),
                                    color = TextPrimary,
                                    fontFamily = ChillaxRoundedDisplayFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                            }
                            CrystalPill(
                                text = "v${BuildConfig.VERSION_NAME}",
                                accentColor = EmeraldMist
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CrystalButton(
                                text = if (isCheckingOta) tr("กำลังเช็ก...", "Checking...") else tr("เช็กอัปเดต", "Check OTA"),
                                icon = Icons.Filled.Sync,
                                onClick = {
                                    isCheckingOta = true
                                    otaError = null
                                    scope.launch {
                                        val res = HealthHubOtaUpdater.checkLatestRelease(BuildConfig.VERSION_NAME)
                                        isCheckingOta = false
                                        res.onSuccess { otaReleaseInfo = it }
                                            .onFailure { otaError = it.message ?: "เช็กอัปเดตไม่สำเร็จ" }
                                    }
                                },
                                enabled = !isCheckingOta && !isDownloadingOta,
                                isPrimary = false,
                                modifier = Modifier.weight(1f),
                                testTag = "settings_check_ota_button"
                            )
                            CrystalButton(
                                text = "GitHub",
                                icon = Icons.AutoMirrored.Filled.OpenInNew,
                                onClick = {
                                    runCatching {
                                        val url = otaReleaseInfo?.htmlUrl ?: HealthHubOtaUpdater.RELEASES_HTML_URL
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                    }
                                },
                                isPrimary = false,
                                modifier = Modifier.weight(1f),
                                testTag = "settings_open_releases_button"
                            )
                        }

                        if (!otaError.isNullOrBlank()) {
                            Text(
                                text = "⚠️ $otaError",
                                color = WarmChampagne,
                                fontFamily = OutfitBodyFamily,
                                fontSize = 11.sp
                            )
                        }

                        otaReleaseInfo?.let { info ->
                            Text(
                                text = when {
                                    info.noReleasePublishedYet -> tr(
                                        "ยังไม่มี Release ที่เผยแพร่บน GitHub (ปัจจุบัน v${info.currentVersionName})",
                                        "No GitHub release published yet (current v${info.currentVersionName})"
                                    )
                                    info.isUpdateAvailable -> tr(
                                        "พบเวอร์ชันใหม่ ${info.tagName}!",
                                        "New version available: ${info.tagName}!"
                                    )
                                    else -> tr(
                                        "แอปเป็นเวอร์ชันล่าสุดแล้ว (${info.tagName})",
                                        "You are on the latest version (${info.tagName})"
                                    )
                                },
                                color = if (info.isUpdateAvailable) EmeraldMist else TextPrimary,
                                fontFamily = OutfitBodyFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp
                            )
                            Text(
                                text = info.changelog,
                                color = TextSecondary,
                                fontFamily = OutfitBodyFamily,
                                fontSize = 11.sp,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis
                            )

                            val apkUrl = info.apkDownloadUrl
                            if (!apkUrl.isNullOrBlank()) {
                                val sizeMb = if (info.apkSizeBytes > 0L) {
                                    String.format(Locale.US, " (%.1f MB)", info.apkSizeBytes / (1024.0 * 1024.0))
                                } else {
                                    ""
                                }
                                CrystalButton(
                                    text = if (isDownloadingOta) {
                                        tr("กำลังดาวน์โหลด APK...", "Downloading APK...")
                                    } else {
                                        tr("ดาวน์โหลด ${info.tagName}$sizeMb", "Download ${info.tagName}$sizeMb")
                                    },
                                    icon = Icons.Filled.Download,
                                    onClick = {
                                        isDownloadingOta = true
                                        otaError = null
                                        otaDownloadBytes = 0L
                                        otaTotalBytes = info.apkSizeBytes
                                        scope.launch {
                                            val res = HealthHubOtaUpdater.downloadApkToCache(
                                                context = context,
                                                downloadUrl = apkUrl,
                                                onProgress = { dl, total ->
                                                    otaDownloadBytes = dl
                                                    if (total > 0L) otaTotalBytes = total
                                                },
                                            )
                                            isDownloadingOta = false
                                            res.onSuccess { file ->
                                                downloadedOtaApk = file
                                                Toast.makeText(
                                                    context,
                                                    "ดาวน์โหลด ${info.apkFileName ?: "APK"} สำเร็จ",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }.onFailure { err ->
                                                otaError = err.message ?: "ดาวน์โหลดไม่สำเร็จ"
                                            }
                                        }
                                    },
                                    enabled = !isDownloadingOta,
                                    isPrimary = true,
                                    modifier = Modifier.fillMaxWidth(),
                                    testTag = "settings_download_ota_button"
                                )
                            }
                        }

                        if (isDownloadingOta) {
                            val progress = if (otaTotalBytes > 0L) {
                                (otaDownloadBytes.toFloat() / otaTotalBytes.toFloat()).coerceIn(0f, 1f)
                            } else {
                                0f
                            }
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp),
                                color = CrystalIceLight,
                                trackColor = CrystalGlassWell
                            )
                            Text(
                                text = if (otaTotalBytes > 0L) {
                                    String.format(
                                        Locale.US,
                                        "ดาวน์โหลดแล้ว %.1f / %.1f MB",
                                        otaDownloadBytes / (1024.0 * 1024.0),
                                        otaTotalBytes / (1024.0 * 1024.0),
                                    )
                                } else {
                                    String.format(Locale.US, "ดาวน์โหลดแล้ว %.1f MB", otaDownloadBytes / (1024.0 * 1024.0))
                                },
                                color = CrystalIceLight,
                                fontFamily = OutfitBodyFamily,
                                fontSize = 11.sp
                            )
                        }

                        downloadedOtaApk?.takeIf { it.exists() }?.let { apkFile ->
                            CrystalButton(
                                text = tr(
                                    "ติดตั้งอัปเดตทันที (${String.format(Locale.US, "%.1f MB", apkFile.length() / (1024.0 * 1024.0))})",
                                    "Install Downloaded Update (${String.format(Locale.US, "%.1f MB", apkFile.length() / (1024.0 * 1024.0))})"
                                ),
                                icon = Icons.Filled.SystemUpdate,
                                onClick = {
                                    HealthHubOtaUpdater.launchDirectSystemInstall(context, apkFile)
                                        .onFailure { err -> otaError = err.message }
                                },
                                isPrimary = true,
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "settings_install_ota_button"
                            )
                        }
                    }
                }

                // PRIMARY CONTROL 3: AI Coach / Dynamic Live Gemini Model Picker
                val aiConfigured = geminiKeyInput.isNotBlank() || hasBuiltInGeminiKey
                LaunchedEffect(aiConfigured) {
                    if (aiConfigured && availableGeminiModels.size <= 1) {
                        onRefreshGeminiModels(geminiKeyInput)
                    }
                }
                val modelOptions = remember(availableGeminiModels, geminiModelInput) {
                    if (availableGeminiModels.any { it.id == geminiModelInput }) {
                        availableGeminiModels
                    } else {
                        listOf(
                            GeminiService.Companion.AiModelOption(
                                id = geminiModelInput,
                                label = geminiModelInput,
                                badgeTh = "เลือกอยู่",
                                badgeEn = "Selected",
                                descTh = "",
                                descEn = ""
                            )
                        ) + availableGeminiModels
                    }
                }
                val selectedModelOption = remember(modelOptions, geminiModelInput) {
                    modelOptions.firstOrNull { it.id == geminiModelInput } ?: modelOptions.first()
                }
                CrystalSurfaceWell(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 16.dp,
                    accentColor = if (aiConfigured) EmeraldMist else CrystalIce
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AutoAwesome,
                                    contentDescription = null,
                                    tint = EmeraldMist,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = tr("AI Coach / เลือกโมเดล Gemini 4", "AI Coach / Gemini 4 Models"),
                                    color = TextPrimary,
                                    fontFamily = ChillaxRoundedDisplayFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                            }
                            CrystalPill(
                                text = when {
                                    availableGeminiModels.size > 1 -> tr("${availableGeminiModels.size} โมเดล", "${availableGeminiModels.size} models")
                                    geminiKeyInput.isNotBlank() -> tr("คีย์กำหนดเอง", "Custom Key")
                                    hasBuiltInGeminiKey -> tr("พร้อมใช้ (.env)", ".env Active")
                                    else -> tr("โค้ชออฟไลน์", "Offline Coach")
                                },
                                accentColor = if (aiConfigured) EmeraldMist else CrystalIce
                            )
                        }

                        ExposedDropdownMenuBox(
                            expanded = modelDropdownExpanded,
                            onExpandedChange = { modelDropdownExpanded = !modelDropdownExpanded },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedTextField(
                                value = "${selectedModelOption.label} (${selectedModelOption.id})",
                                onValueChange = {},
                                readOnly = true,
                                singleLine = true,
                                label = {
                                    Text(
                                        tr("โมเดล Gemini ที่ใช้งาน", "Active Gemini Model"),
                                        color = TextSecondary,
                                        fontSize = 11.sp
                                    )
                                },
                                trailingIcon = {
                                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = modelDropdownExpanded)
                                },
                                modifier = Modifier
                                    .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                    .fillMaxWidth()
                                    .testTag("settings_ai_model_dropdown"),
                                shape = RoundedCornerShape(14.dp),
                                colors = fieldColors
                            )
                            ExposedDropdownMenu(
                                expanded = modelDropdownExpanded,
                                onDismissRequest = { modelDropdownExpanded = false },
                                modifier = Modifier.heightIn(max = 320.dp)
                            ) {
                                modelOptions.forEach { option ->
                                    val isSelected = geminiModelInput == option.id
                                    DropdownMenuItem(
                                        text = {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = option.label,
                                                        color = if (isSelected) EmeraldMist else TextPrimary,
                                                        fontFamily = OutfitBodyFamily,
                                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                        fontSize = 13.sp,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = option.id,
                                                        color = TextTertiary,
                                                        fontFamily = FontFamily.Monospace,
                                                        fontSize = 10.sp,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                CrystalPill(
                                                    text = tr(option.badgeTh, option.badgeEn),
                                                    accentColor = if (option.id.startsWith("gemini-4") || option.id == GeminiService.DEFAULT_GEMINI_MODEL) EmeraldMist else CrystalIce
                                                )
                                                if (isSelected) {
                                                    Icon(
                                                        imageVector = Icons.Filled.CheckCircle,
                                                        contentDescription = null,
                                                        tint = EmeraldMist,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }
                                            }
                                        },
                                        onClick = {
                                            geminiModelInput = option.id
                                            modelDropdownExpanded = false
                                            onSaveAiConfig(geminiKeyInput, option.id)
                                        },
                                        modifier = Modifier.testTag("settings_ai_model_${option.id}")
                                    )
                                }
                            }
                        }

                        val activeDesc = tr(selectedModelOption.descTh, selectedModelOption.descEn)
                        if (activeDesc.isNotBlank()) {
                            Text(
                                text = activeDesc,
                                color = TextSecondary,
                                fontFamily = OutfitBodyFamily,
                                fontSize = 11.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (!aiConnectionStatus.isNullOrBlank()) {
                            Text(
                                text = aiConnectionStatus,
                                color = if (aiConnectionStatus.startsWith("⚠️")) WarmChampagne else EmeraldMist,
                                fontFamily = OutfitBodyFamily,
                                fontSize = 11.sp
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CrystalButton(
                                text = if (isLoadingGeminiModels) tr("กำลังค้นหา...", "Fetching...") else tr("ค้นหาโมเดล", "Fetch Models"),
                                icon = Icons.Filled.Sync,
                                onClick = {
                                    if (!aiConfigured) {
                                        showAdvanced = true
                                    } else {
                                        onRefreshGeminiModels(geminiKeyInput)
                                    }
                                },
                                enabled = !isLoadingGeminiModels && !isTestingAi,
                                isPrimary = false,
                                modifier = Modifier.weight(1f),
                                testTag = "settings_fetch_models_button"
                            )
                            CrystalButton(
                                text = if (isTestingAi) tr("กำลังทดสอบ...", "Testing...") else tr("ทดสอบ AI", "Test AI"),
                                icon = Icons.Filled.AutoAwesome,
                                onClick = {
                                    onSaveAiConfig(geminiKeyInput, geminiModelInput)
                                    onTestAiConnection(geminiKeyInput, geminiModelInput)
                                },
                                enabled = !isTestingAi && !isLoadingGeminiModels,
                                isPrimary = false,
                                modifier = Modifier.weight(1f),
                                testTag = "settings_test_ai_button"
                            )
                        }
                    }
                }

                // PROGRESSIVE DISCLOSURE: Advanced Manual Fallback, API Key & Yearly Rollover
                CrystalSurfaceWell(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 16.dp
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 52.dp)
                                .clickable { showAdvanced = !showAdvanced }
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                                .testTag("settings_advanced_toggle"),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    text = tr(
                                        "ตั้งค่าขั้นสูง & สำรองข้อมูล (Advanced)",
                                        "Advanced Settings & Rollover"
                                    ),
                                    color = TextPrimary,
                                    fontFamily = ChillaxRoundedDisplayFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                                Text(
                                    text = tr(
                                        "Spreadsheet ID, Apps Script URL, API Key & Rollover ข้ามปี",
                                        "Spreadsheet ID, GAS URL, Custom API Key & Year Rollover"
                                    ),
                                    color = TextTertiary,
                                    fontFamily = OutfitBodyFamily,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                imageVector = if (showAdvanced) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                contentDescription = if (showAdvanced) tr("ซ่อน", "Collapse") else tr("แสดง", "Expand"),
                                tint = TextSecondary,
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        if (showAdvanced) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                // Manual Sheet & GAS Fallback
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
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = tr("Spreadsheet ID & Apps Script สำรอง", "Manual Spreadsheet & GAS Bridge"),
                                            color = TextPrimary,
                                            fontFamily = ChillaxRoundedDisplayFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp
                                        )
                                    }
                                    CrystalPill(
                                        text = if (isMasterSheet) tr("ค่าเริ่มต้น", "Default") else tr("ชีตส่วนตัว", "Custom"),
                                        accentColor = if (isMasterSheet) WarmChampagne else EmeraldMist
                                    )
                                }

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
                                        onValueChange = { pasted ->
                                            val trimmed = pasted.trim()
                                            if (trimmed.contains("script.google.com", ignoreCase = true) || trimmed.startsWith("AKfycb")) {
                                                webhookUrlInput = trimmed
                                            } else {
                                                sheetIdInput = pasted
                                            }
                                        },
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
                                        text = tr("GAS Web App URL (สำหรับส่งข้อมูลสำรอง)", "GAS Web App URL (Optional Write Bridge)"),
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

                                // Custom Gemini API Key Override
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Key,
                                            contentDescription = null,
                                            tint = EmeraldMist,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = tr(
                                                "ตั้งค่า Gemini API Key ขั้นสูง (เว้นว่างเพื่อใช้ .env)",
                                                "Custom Gemini API Key (Blank uses built-in .env)"
                                            ),
                                            color = TextSecondary,
                                            fontFamily = ChillaxRoundedDisplayFamily,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    OutlinedTextField(
                                        value = geminiKeyInput,
                                        onValueChange = { geminiKeyInput = it },
                                        placeholder = {
                                            Text(
                                                if (hasBuiltInGeminiKey) tr("ใช้ Key จาก .env อัตโนมัติ", "Using built-in .env key")
                                                else "AIza... หรือ AQ....",
                                                color = TextTertiary,
                                                fontSize = 12.sp
                                            )
                                        },
                                        visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                                        trailingIcon = {
                                            IconButton(
                                                onClick = { showApiKey = !showApiKey },
                                                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                            ) {
                                                Icon(
                                                    imageVector = if (showApiKey) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                                    contentDescription = tr("สลับการแสดงคีย์", "Toggle key visibility"),
                                                    tint = TextSecondary
                                                )
                                            }
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("settings_gemini_api_key_input"),
                                        singleLine = true,
                                        shape = RoundedCornerShape(14.dp),
                                        colors = fieldColors
                                    )
                                }

                                // Strava Direct Sync API v3 (Auto-restored from Drive appDataFolder when signed in)
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = tr("Strava Direct Sync (API v3)", "Strava Direct Sync (API v3)"),
                                            color = TextSecondary,
                                            fontFamily = ChillaxRoundedDisplayFamily,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        CrystalPill(
                                            text = if (stravaClientIdInput.isNotBlank() && stravaSecretInput.isNotBlank() && stravaRefreshInput.isNotBlank()) {
                                                tr("พร้อมซิงก์", "Ready")
                                            } else {
                                                tr("ยังไม่ตั้งค่า", "Not Set")
                                            },
                                            accentColor = if (stravaClientIdInput.isNotBlank() && stravaSecretInput.isNotBlank() && stravaRefreshInput.isNotBlank()) EmeraldMist else WarmChampagne
                                        )
                                    }
                                    OutlinedTextField(
                                        value = stravaClientIdInput,
                                        onValueChange = { stravaClientIdInput = it },
                                        placeholder = { Text("Strava Client ID", color = TextTertiary, fontSize = 12.sp) },
                                        modifier = Modifier.fillMaxWidth().testTag("settings_strava_client_id"),
                                        singleLine = true,
                                        shape = RoundedCornerShape(14.dp),
                                        colors = fieldColors
                                    )
                                    OutlinedTextField(
                                        value = stravaSecretInput,
                                        onValueChange = { stravaSecretInput = it },
                                        placeholder = { Text("Strava Client Secret", color = TextTertiary, fontSize = 12.sp) },
                                        visualTransformation = if (stravaShowSecret) VisualTransformation.None else PasswordVisualTransformation(),
                                        trailingIcon = {
                                            IconButton(
                                                onClick = { stravaShowSecret = !stravaShowSecret },
                                                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                            ) {
                                                Icon(
                                                    imageVector = if (stravaShowSecret) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                                    contentDescription = tr("สลับการแสดงคีย์", "Toggle key visibility"),
                                                    tint = TextSecondary
                                                )
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth().testTag("settings_strava_client_secret"),
                                        singleLine = true,
                                        shape = RoundedCornerShape(14.dp),
                                        colors = fieldColors
                                    )
                                    OutlinedTextField(
                                        value = stravaRefreshInput,
                                        onValueChange = { stravaRefreshInput = it },
                                        placeholder = { Text("Strava Refresh Token", color = TextTertiary, fontSize = 12.sp) },
                                        visualTransformation = if (stravaShowSecret) VisualTransformation.None else PasswordVisualTransformation(),
                                        modifier = Modifier.fillMaxWidth().testTag("settings_strava_refresh_token"),
                                        singleLine = true,
                                        shape = RoundedCornerShape(14.dp),
                                        colors = fieldColors
                                    )
                                    Text(
                                        text = tr(
                                            "หมายเหตุ: Strava เปิดให้สร้าง API Key เฉพาะบัญชี Subscriber บัญชีฟรีใช้ Health Sync → Google Drive หรือเปิดไฟล์ Export Original (.fit) ได้ครบทุกค่า",
                                            "Note: Strava restricts API keys to Subscribers. Free accounts can use Health Sync -> Google Drive or Export Original (.fit)."
                                        ),
                                        color = TextTertiary,
                                        fontFamily = OutfitBodyFamily,
                                        fontSize = 10.sp
                                    )
                                }

                                // Backup & Yearly Rollover
                                val nextYear = activeYear + 1
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = tr(
                                            "สำรองข้อมูลอัตโนมัติบน Drive appDataFolder • Rollover ข้ามปีสู่ ${nextYear}_HealthHub",
                                            "Auto-backed up to Drive appDataFolder • Rollover to ${nextYear}_HealthHub"
                                        ),
                                        color = TextTertiary,
                                        fontFamily = OutfitBodyFamily,
                                        fontSize = 11.sp
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        CrystalButton(
                                            text = tr("รีเซ็ตค่าเริ่มต้น", "Reset Default"),
                                            onClick = {
                                                sheetIdInput = HealthConstants.DEFAULT_SPREADSHEET_ID
                                                onResetToDefault()
                                            },
                                            isPrimary = false,
                                            modifier = Modifier.weight(1f),
                                            testTag = "settings_reset_button"
                                        )
                                        if (onExecuteRollover != null) {
                                            CrystalButton(
                                                text = tr("Rollover ปี $nextYear", "Rollover $nextYear"),
                                                icon = Icons.Filled.EventRepeat,
                                                onClick = {
                                                    onExecuteRollover(nextYear)
                                                    onDismiss()
                                                },
                                                isPrimary = false,
                                                modifier = Modifier.weight(1f),
                                                testTag = "settings_rollover_button"
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Bottom Action Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CrystalButton(
                        text = tr("ปิดหน้าต่าง", "Close"),
                        onClick = onDismiss,
                        isPrimary = false,
                        modifier = Modifier.weight(1f),
                        testTag = "settings_cancel_button"
                    )
                    CrystalButton(
                        text = tr("บันทึก & ปิด", "Save & Close"),
                        onClick = {
                            onSaveConfig(sheetIdInput, webhookUrlInput)
                            onSaveAiConfig(geminiKeyInput, geminiModelInput)
                            if (stravaClientIdInput.isNotBlank() && stravaSecretInput.isNotBlank() && stravaRefreshInput.isNotBlank()) {
                                StravaCurveClient.saveCredentials(
                                    context,
                                    StravaCredentials(
                                        clientId = stravaClientIdInput.trim(),
                                        clientSecret = stravaSecretInput.trim(),
                                        refreshToken = stravaRefreshInput.trim(),
                                        athleteName = initialStrava.athleteName
                                    )
                                )
                            } else if (stravaClientIdInput.isBlank() && stravaSecretInput.isBlank() && stravaRefreshInput.isBlank()) {
                                StravaCurveClient.clearCredentials(context)
                            }
                            onSaveUrl?.invoke(webhookUrlInput)
                            onDismiss()
                        },
                        isPrimary = true,
                        modifier = Modifier.weight(1f),
                        testTag = "settings_save_button"
                    )
                }
            }
        }
    }
}
