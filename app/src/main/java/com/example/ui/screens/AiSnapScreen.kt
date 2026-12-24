package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import com.example.util.ImageDecodeUtil
import com.example.util.TakePictureWithReadWriteGrant
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.data.model.CategoryType
import com.example.data.remote.GeminiService
import com.example.domain.ReconciliationMergeStrategy
import com.example.ui.components.CrystalButton
import com.example.ui.components.CrystalCard
import com.example.ui.components.CrystalIconButton
import com.example.ui.components.CrystalPill
import com.example.ui.theme.ChillaxRoundedDisplayFamily
import com.example.ui.theme.CrystalGlassElevated
import com.example.ui.theme.CrystalGlassWell
import com.example.ui.theme.CrystalIce
import com.example.ui.theme.EmeraldMist
import com.example.ui.theme.LanguageTogglePill
import com.example.ui.theme.SoftCoralRose
import com.example.ui.theme.SpecularBorder
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ThemeTogglePill
import com.example.ui.theme.WarmChampagne
import com.example.ui.theme.tr
import com.example.ui.viewmodel.AiSnapFormState
import com.example.ui.viewmodel.ScanItemStatus
import com.example.ui.viewmodel.ScanQueueItem
import java.io.File
import java.util.Locale

@Composable
fun AiSnapScreen(
    formState: AiSnapFormState,
    activeGeminiModel: String = GeminiService.DEFAULT_GEMINI_MODEL,
    availableGeminiModels: List<GeminiService.Companion.AiModelOption> = GeminiService.SUPPORTED_MODELS,
    onSelectGeminiModel: (String) -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onImageSelected: (Bitmap) -> Unit,
    onMultipleImagesSelected: (List<Bitmap>) -> Unit = { bmps -> bmps.forEach(onImageSelected) },
    onLaunchCamera: (() -> Unit)? = null,
    onLaunchGallery: (() -> Unit)? = null,
    onLaunchMultiGallery: (() -> Unit)? = null,
    onToggleMultiScanMode: (Boolean) -> Unit = {},
    onToggleSavePhotosToDevice: (Boolean) -> Unit = {},
    onSelectQueueItem: (String) -> Unit = {},
    onRetryQueueItem: (String) -> Unit = {},
    onRemoveQueueItem: (String) -> Unit = {},
    onClearSavedQueueItems: () -> Unit = {},
    onSaveAllQueueItems: () -> Unit = {},
    onClearImage: () -> Unit = {},
    onLoadPreset: (CategoryType, Bitmap) -> Unit = { _, _ -> },
    onAnalyze: () -> Unit,
    onReanalyzeTitle: () -> Unit = onAnalyze,
    onRecalculateMacros: () -> Unit = {},
    onCategoryChanged: (CategoryType) -> Unit,
    onFieldChanged: AiSnapFieldChangeCallback,
    onExtraFieldChanged: (AiSnapExtraPatch) -> Unit = {},
    isPullingWatchTelemetry: Boolean = false,
    onPullWatchTelemetry: () -> Unit = {},
    onSelectMergeStrategy: (ReconciliationMergeStrategy) -> Unit = {},
    onSaveAndSync: () -> Unit
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val coroutineScope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var permissionDeniedNotice by remember { mutableStateOf<String?>(null) }
    var pendingCameraFilePath by rememberSaveable { mutableStateOf<String?>(null) }
    var modelMenuExpanded by remember { mutableStateOf(false) }
    val shouldAutoExpandMore = formState.multiScanMode || formState.scanQueue.isNotEmpty()
    var showMoreOptions by remember { mutableStateOf(shouldAutoExpandMore) }
    LaunchedEffect(shouldAutoExpandMore) { if (shouldAutoExpandMore) showMoreOptions = true }

    val imageDecodeErrorMsg = tr("ไม่สามารถอ่านไฟล์รูปภาพที่เลือกได้ กรุณาลองใหม่", "Unable to load selected image.")
    val cameraLaunchErrorMsg = tr("ไม่สามารถเปิดกล้องได้ กรุณาลองใหม่", "Unable to launch camera.")
    val cameraPermRequiredMsg = tr(
        "กรุณาอนุญาตสิทธิ์กล้องเพื่อถ่ายรูปอาหาร",
        "Camera permission is required to capture food or workout telemetry."
    )

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = TakePictureWithReadWriteGrant()
    ) { success ->
        val filePath = pendingCameraFilePath
        pendingCameraFilePath = null
        val file = filePath?.let { File(it) }
        val hasBytes = file != null && file.exists() && file.length() > 0L
        if ((success || hasBytes) && file != null) {
            coroutineScope.launch {
                val bmp = try {
                    ImageDecodeUtil.decodeScaledBitmap(context, file, maxDim = 1024)
                } finally {
                    runCatching { file.delete() }
                }
                if (bmp != null) {
                    permissionDeniedNotice = null
                    onImageSelected(bmp)
                } else {
                    permissionDeniedNotice = imageDecodeErrorMsg
                }
            }
        } else {
            runCatching { file?.delete() }
            if (success) {
                permissionDeniedNotice = imageDecodeErrorMsg
            }
        }
    }

    fun launchCameraCapture() {
        try {
            val imgDir = File(context.cacheDir, "images").apply { mkdirs() }
            val photoFile = File.createTempFile("meal_snap_", ".jpg", imgDir)
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                photoFile
            )
            pendingCameraFilePath = photoFile.absolutePath
            takePictureLauncher.launch(uri)
        } catch (_: Exception) {
            permissionDeniedNotice = cameraLaunchErrorMsg
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            permissionDeniedNotice = null
            launchCameraCapture()
        } else {
            permissionDeniedNotice = cameraPermRequiredMsg
        }
    }

    fun openFoodCamera() {
        if (onLaunchCamera != null) {
            permissionDeniedNotice = null
            onLaunchCamera()
            return
        }
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            permissionDeniedNotice = null
            launchCameraCapture()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            coroutineScope.launch {
                val bmp = ImageDecodeUtil.decodeScaledBitmap(context, uri, maxDim = 1024)
                if (bmp != null) {
                    permissionDeniedNotice = null
                    onImageSelected(bmp)
                } else {
                    permissionDeniedNotice = imageDecodeErrorMsg
                }
            }
        }
    }

    val multiPhotoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10)
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            coroutineScope.launch {
                val decoded = uris.mapNotNull { ImageDecodeUtil.decodeScaledBitmap(context, it, maxDim = 1024) }
                if (decoded.isNotEmpty()) {
                    permissionDeniedNotice = null
                    onMultipleImagesSelected(decoded)
                } else {
                    permissionDeniedNotice = imageDecodeErrorMsg
                }
            }
        }
    }

    var wasAnalyzing by remember { mutableStateOf(false) }
    LaunchedEffect(formState.isAnalyzing, formState.imageBitmap) {
        if (wasAnalyzing && !formState.isAnalyzing && formState.imageBitmap != null && formState.title.isNotBlank() && formState.scanQueue.isEmpty()) {
            listState.animateScrollToItem(index = 3)
        }
        wasAnalyzing = formState.isAnalyzing
    }

    val infiniteTransition = rememberInfiniteTransition(label = "scan_laser")
    val laserOffset by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "laser_y"
    )

    val modelLabel = GeminiService.resolveModelLabel(activeGeminiModel)
    val modelOptions = remember(availableGeminiModels, activeGeminiModel) {
        if (availableGeminiModels.any { it.id == activeGeminiModel }) {
            availableGeminiModels
        } else {
            listOf(
                GeminiService.Companion.AiModelOption(
                    id = activeGeminiModel,
                    label = modelLabel,
                    badgeTh = "เลือกอยู่",
                    badgeEn = "Active",
                    descTh = "",
                    descEn = ""
                )
            ) + availableGeminiModels
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .testTag("ai_logger_screen"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Header with dedicated Settings / OTA button
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = tr("ตัวช่วยบันทึกสุขภาพ", "HEALTH SNAP"),
                        color = CrystalIce,
                        fontFamily = ChillaxRoundedDisplayFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        letterSpacing = 0.8.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = tr("ถ่ายรูปอาหาร & กล้อง AI", "Food Camera & AI Scanner"),
                        color = TextPrimary,
                        fontFamily = ChillaxRoundedDisplayFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 19.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = tr(
                            "เลือกหมวด → ถ่ายรูป/คิวหลายรูป → ยืนยันบันทึก",
                            "Pick category → Capture/batch → Save"
                        ),
                        color = TextSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ThemeTogglePill()
                    LanguageTogglePill()
                    CrystalIconButton(
                        icon = Icons.Filled.Settings,
                        contentDescription = tr("ตั้งค่า & อัปเดตแอป OTA", "Settings & OTA Update"),
                        onClick = onOpenSettings,
                        tint = CrystalIce,
                        accentBorder = CrystalIce.copy(alpha = 0.45f),
                        sizeDp = 40.dp,
                        testTag = "open_settings_button"
                    )
                }
            }
        }

        // 2. Classification Domain at Top + 1-tap Health Connect watch pull
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CategoryType.entries.forEach { cat ->
                        CategoryChip(
                            category = cat,
                            isSelected = formState.category == cat,
                            onClick = { onCategoryChanged(cat) },
                            modifier = Modifier.weight(1f),
                            testTag = "cat_btn_${cat.name.lowercase()}"
                        )
                    }
                }
                CrystalButton(
                    text = if (isPullingWatchTelemetry) {
                        tr("กำลังดึงข้อมูลจากนาฬิกา...", "Syncing watch data...")
                    } else {
                        tr("ดึงข้อมูลล่าสุดจากนาฬิกา", "Sync Latest Watch Data")
                    },
                    icon = if (isPullingWatchTelemetry) null else Icons.Default.Refresh,
                    isPrimary = false,
                    enabled = !isPullingWatchTelemetry,
                    onClick = onPullWatchTelemetry,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "pull_watch_telemetry_button"
                )
            }
        }

        // 3. Viewfinder + Primary Camera / Gallery + Collapsible More Options (Model / Batch / Save)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CrystalButton(
                        text = tr("ถ่ายรูป", "Camera Snap"),
                        icon = Icons.Default.CameraAlt,
                        onClick = { openFoodCamera() },
                        modifier = Modifier.weight(1f),
                        testTag = "camera_snap_button"
                    )
                    CrystalButton(
                        text = tr("เลือกรูป", "Gallery"),
                        icon = Icons.Default.PhotoLibrary,
                        isPrimary = false,
                        onClick = {
                            if (onLaunchGallery != null) {
                                permissionDeniedNotice = null
                                onLaunchGallery()
                            } else {
                                photoPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            }
                        },
                        modifier = Modifier.weight(1f),
                        testTag = "photo_picker_button"
                    )
                }

                // Progressive disclosure: hide advanced model picker / batch mode / save toggle behind 1 calm pill
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(CrystalGlassWell)
                        .border(1.dp, SpecularBorder, RoundedCornerShape(12.dp))
                        .clickable { showMoreOptions = !showMoreOptions }
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag("ai_snap_more_options_toggle"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = tr("ตัวเลือกเพิ่มเติม (เลือกหลายรูป / โมเดล AI)", "More options (Batch / AI model)"),
                        color = TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = if (showMoreOptions) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                androidx.compose.animation.AnimatedVisibility(visible = showMoreOptions) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(CrystalGlassElevated)
                                        .border(1.dp, CrystalIce.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                        .clickable { modelMenuExpanded = true }
                                        .padding(horizontal = 10.dp, vertical = 8.dp)
                                        .testTag("scanner_model_selector"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.AutoAwesome,
                                        contentDescription = null,
                                        tint = EmeraldMist,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = modelLabel,
                                        color = TextPrimary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                DropdownMenu(
                                    expanded = modelMenuExpanded,
                                    onDismissRequest = { modelMenuExpanded = false },
                                    modifier = Modifier.heightIn(max = 300.dp)
                                ) {
                                    modelOptions.forEach { opt ->
                                        val selected = opt.id == activeGeminiModel
                                        DropdownMenuItem(
                                            text = {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = opt.label,
                                                            color = if (selected) EmeraldMist else TextPrimary,
                                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                            fontSize = 12.sp
                                                        )
                                                        Text(
                                                            text = opt.id,
                                                            color = TextSecondary,
                                                            fontSize = 11.sp
                                                        )
                                                    }
                                                    if (selected) {
                                                        Icon(
                                                            imageVector = Icons.Filled.CheckCircle,
                                                            contentDescription = null,
                                                            tint = EmeraldMist,
                                                            modifier = Modifier.size(14.dp)
                                                        )
                                                    }
                                                }
                                            },
                                            onClick = {
                                                modelMenuExpanded = false
                                                onSelectGeminiModel(opt.id)
                                            }
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (formState.multiScanMode) CrystalIce.copy(alpha = 0.22f) else CrystalGlassWell
                                    )
                                    .border(
                                        1.dp,
                                        if (formState.multiScanMode) CrystalIce else SpecularBorder,
                                        RoundedCornerShape(12.dp)
                                    )
                                    .clickable { onToggleMultiScanMode(!formState.multiScanMode) }
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                                    .testTag("toggle_multi_scan_mode"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Collections,
                                    contentDescription = null,
                                    tint = if (formState.multiScanMode) CrystalIce else TextSecondary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = tr("สแกนหลายรูป", "Batch"),
                                    color = if (formState.multiScanMode) CrystalIce else TextSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                            }

                            Row(
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (formState.savePhotosToDevice) EmeraldMist.copy(alpha = 0.18f) else CrystalGlassWell
                                    )
                                    .border(
                                        1.dp,
                                        if (formState.savePhotosToDevice) EmeraldMist else SpecularBorder,
                                        RoundedCornerShape(12.dp)
                                    )
                                    .clickable { onToggleSavePhotosToDevice(!formState.savePhotosToDevice) }
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                                    .testTag("toggle_save_photos_device"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Save,
                                    contentDescription = null,
                                    tint = if (formState.savePhotosToDevice) EmeraldMist else TextSecondary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = tr("บันทึกรูป", "Save"),
                                    color = if (formState.savePhotosToDevice) EmeraldMist else TextSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                            }
                        }

                        CrystalButton(
                            text = tr("เลือกหลายรูป (สูงสุด 10)", "Batch Pick (Max 10)"),
                            icon = Icons.Filled.Collections,
                            isPrimary = false,
                            onClick = {
                                if (onLaunchMultiGallery != null) {
                                    permissionDeniedNotice = null
                                    onLaunchMultiGallery()
                                } else {
                                    multiPhotoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "multi_photo_picker_button"
                        )
                    }
                }

                if (permissionDeniedNotice != null) {
                    Text(text = "⚠️ $permissionDeniedNotice", color = SoftCoralRose, fontSize = 11.sp)
                }

                // Batch Processing Queue Card
                if (formState.scanQueue.isNotEmpty()) {
                    ScanQueueCard(
                        queue = formState.scanQueue,
                        activeQueueItemId = formState.activeQueueItemId,
                        isSavingQueue = formState.isSavingQueue,
                        onSelectItem = onSelectQueueItem,
                        onRetryItem = onRetryQueueItem,
                        onRemoveItem = onRemoveQueueItem,
                        onClearSaved = onClearSavedQueueItems,
                        onSaveAll = onSaveAllQueueItems
                    )
                }

                AiSnapViewfinderCard(
                    formState = formState,
                    laserOffset = laserOffset,
                    activeGeminiModel = activeGeminiModel,
                    onClearImage = onClearImage,
                    onLoadPreset = onLoadPreset,
                    onAnalyze = onAnalyze
                )
            }
        }

        // 4. Review & Confirm Form (stacked header to avoid text crowding)
        item {
            CrystalCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = tr("ตรวจสอบ & แก้ไขก่อนบันทึก", "REVIEW & EDIT BEFORE SAVING"),
                                color = CrystalIce,
                                fontFamily = ChillaxRoundedDisplayFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                letterSpacing = 0.5.sp
                            )
                            if (formState.autoClassified) {
                                CrystalPill(
                                    text = tr("✨ AI แยกหมวดอัตโนมัติ", "✨ Auto-Classified"),
                                    accentColor = EmeraldMist
                                )
                            }
                        }
                        Text(
                            text = tr("แก้ชื่อ/วันที่/ค่าตัวเลขได้ก่อนกดบันทึก", "Edit title, date, or values prior to saving"),
                            color = TextSecondary,
                            fontSize = 10.sp
                        )
                    }

                    TelemetryField(
                        label = tr("ชื่อเมนู / รายการ", "Meal or Entry Name"),
                        value = formState.title,
                        onValueChange = {
                            onFieldChanged(it, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null)
                        },
                        testTag = "ai_title_input",
                        imeAction = ImeAction.Search,
                        onImeAction = {
                            focusManager.clearFocus()
                            onReanalyzeTitle()
                        }
                    )

                    TelemetryField(
                        label = tr("วันที่ (เช่น 2026-12-23)", "Date (YYYY-MM-DD)"),
                        value = formState.entryDate,
                        onValueChange = { onExtraFieldChanged(AiSnapExtraPatch(entryDate = it)) },
                        testTag = "ai_entry_date_input"
                    )

                    if (formState.reconciliation != null && formState.category != CategoryType.NUTRITION) {
                        TelemetryReconciliationCard(
                            report = formState.reconciliation,
                            selectedStrategy = formState.mergeStrategy,
                            onSelectStrategy = onSelectMergeStrategy
                        )
                    }

                    if (formState.category == CategoryType.NUTRITION && (formState.title.isNotBlank() || formState.imageBitmap != null)) {
                        CrystalButton(
                            text = if (formState.isAnalyzing) {
                                tr("กำลังคำนวณโภชนาการ...", "Re-evaluating nutrition...")
                            } else {
                                tr("ให้ AI คำนวณใหม่จากชื่อเมนู", "Re-calculate from name")
                            },
                            icon = if (formState.isAnalyzing) null else Icons.Default.AutoAwesome,
                            enabled = !formState.isAnalyzing,
                            isPrimary = formState.hasUnprocessedTitleChange,
                            onClick = {
                                focusManager.clearFocus()
                                onReanalyzeTitle()
                            },
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "reanalyze_title_nutrition_button"
                        )
                    }

                    when (formState.category) {
                        CategoryType.NUTRITION -> NutritionFormSection(formState, onRecalculateMacros, onFieldChanged, activeGeminiModel)
                        CategoryType.WORKOUT -> WorkoutFormSection(formState, onFieldChanged, onExtraFieldChanged)
                        CategoryType.BODYCOMP -> BodyCompFormSection(formState, onFieldChanged, onExtraFieldChanged)
                        CategoryType.SLEEP -> SleepFormSection(formState, onFieldChanged, onExtraFieldChanged)
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    CrystalButton(
                        text = if (formState.category == CategoryType.NUTRITION) {
                            tr("ยืนยัน & บันทึกมื้ออาหาร", "Confirm & Save Meal")
                        } else {
                            tr("บันทึกข้อมูล & ซิงค์", "Save & Sync")
                        },
                        icon = Icons.Default.CloudUpload,
                        enabled = !formState.isSavingQueue,
                        onClick = onSaveAndSync,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "save_and_sync_button"
                    )
                }
            }
        }
    }
}

@Composable
private fun ScanQueueCard(
    queue: List<ScanQueueItem>,
    activeQueueItemId: String?,
    isSavingQueue: Boolean = false,
    onSelectItem: (String) -> Unit,
    onRetryItem: (String) -> Unit,
    onRemoveItem: (String) -> Unit,
    onClearSaved: () -> Unit,
    onSaveAll: () -> Unit
) {
    val doneCount = queue.count { it.status == ScanItemStatus.DONE || it.status == ScanItemStatus.SAVED }
    val pendingCount = queue.count { it.status == ScanItemStatus.QUEUED || it.status == ScanItemStatus.ANALYZING }
    val savedCount = queue.count { it.status == ScanItemStatus.SAVED }
    val readyToSaveCount = queue.count { it.status == ScanItemStatus.DONE }

    CrystalCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("คิวสแกนหลายรายการ ($doneCount/${queue.size})", "Batch Scan Queue ($doneCount/${queue.size})"),
                        color = TextPrimary,
                        fontFamily = ChillaxRoundedDisplayFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                    Text(
                        text = if (pendingCount > 0) {
                            tr("กำลังประมวลผล $pendingCount รายการ • แตะเพื่อดูตัวอย่าง", "Processing $pendingCount item(s)...")
                        } else {
                            tr("ประมวลผลเสร็จแล้ว • แตะรายการเพื่อแก้ไขหรือบันทึกทั้งหมด", "All processed • Tap to review or save all")
                        },
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                }
                if (savedCount > 0) {
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onClearSaved)
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = tr("ล้างที่บันทึกแล้ว", "Clear saved"),
                            color = CrystalIce,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                queue.forEach { item ->
                    val isSelected = item.id == activeQueueItemId
                    val borderColor = when {
                        isSelected -> CrystalIce
                        item.status == ScanItemStatus.DONE -> EmeraldMist.copy(alpha = 0.55f)
                        item.status == ScanItemStatus.FAILED -> SoftCoralRose.copy(alpha = 0.55f)
                        else -> SpecularBorder
                    }
                    val statusLabel = when (item.status) {
                        ScanItemStatus.QUEUED -> tr("รอคิว", "Queued")
                        ScanItemStatus.ANALYZING -> tr("กำลังวิเคราะห์...", "Analyzing...")
                        ScanItemStatus.DONE -> tr("เสร็จแล้ว", "Ready")
                        ScanItemStatus.SAVED -> tr("✓ บันทึกแล้ว", "✓ Saved")
                        ScanItemStatus.FAILED -> tr("ล้มเหลว", "Failed")
                    }
                    val statusColor = when (item.status) {
                        ScanItemStatus.QUEUED -> WarmChampagne
                        ScanItemStatus.ANALYZING -> CrystalIce
                        ScanItemStatus.DONE, ScanItemStatus.SAVED -> EmeraldMist
                        ScanItemStatus.FAILED -> SoftCoralRose
                    }
                    val title = item.estimate?.mealName
                        ?: item.healthData?.title
                        ?: tr("รูปภาพ ${item.category.displayName}", "${item.category.displayName} photo")
                    val subtitle = buildString {
                        item.estimate?.let { append("${it.calories} kcal • P:${it.proteinG.toInt()}g") }
                        if (item.elapsedMs > 0L) {
                            if (isNotEmpty()) append(" • ")
                            append(String.format(Locale.US, "%.1fs", item.elapsedMs / 1000.0))
                        }
                        if (item.savedPhotoPath != null) {
                            if (isNotEmpty()) append(" • ")
                            append("💾")
                        }
                        if (item.errorMessage != null) {
                            if (isNotEmpty()) append(" ")
                            append(item.errorMessage)
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isSelected) CrystalIce.copy(alpha = 0.14f) else CrystalGlassWell)
                            .border(1.dp, borderColor, RoundedCornerShape(12.dp))
                            .clickable { onSelectItem(item.id) }
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Image(
                            bitmap = item.bitmap.asImageBitmap(),
                            contentDescription = null,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(8.dp)),
                            contentScale = ContentScale.Crop
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = title,
                                color = TextPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (item.status == ScanItemStatus.ANALYZING) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(10.dp),
                                        strokeWidth = 1.5.dp,
                                        color = CrystalIce
                                    )
                                }
                                CrystalPill(text = statusLabel, accentColor = statusColor)
                                if (subtitle.isNotBlank()) {
                                    Text(
                                        text = subtitle,
                                        color = TextSecondary,
                                        fontSize = 10.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        if (item.status == ScanItemStatus.FAILED) {
                            IconButton(
                                onClick = { onRetryItem(item.id) },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = tr("ลองใหม่", "Retry"),
                                    tint = CrystalIce,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        IconButton(
                            onClick = { onRemoveItem(item.id) },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = tr("ลบออกจากคิว", "Remove"),
                                tint = TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            if (readyToSaveCount > 0 || pendingCount > 0) {
                CrystalButton(
                    text = if (pendingCount > 0) {
                        tr("รอประมวลผล & บันทึก ($readyToSaveCount พร้อม)", "Wait & Save All ($readyToSaveCount ready)")
                    } else {
                        tr("บันทึกทั้งหมด ($readyToSaveCount รายการ)", "Save All ($readyToSaveCount items)")
                    },
                    icon = Icons.Default.CloudUpload,
                    enabled = !isSavingQueue,
                    onClick = onSaveAll,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "save_all_queue_button"
                )
            }
        }
    }
}
