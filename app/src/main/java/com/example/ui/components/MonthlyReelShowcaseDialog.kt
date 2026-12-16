package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.WorkoutEntity
import com.example.data.model.DailySummary
import com.example.ui.theme.ChillaxRoundedDisplayFamily
import com.example.ui.theme.ClaySurfaceBottom
import com.example.ui.theme.CrystalIce
import com.example.ui.theme.EmeraldMist
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianDeep
import com.example.ui.theme.SoftCoralRose
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarmChampagne

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MonthlyReelShowcaseDialog(
    dailySummaries: List<DailySummary>,
    allWorkouts: List<WorkoutEntity>,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current

    // Extract unique available months from workouts and summaries
    val availableMonths = remember(dailySummaries, allWorkouts) {
        val set = mutableSetOf<String>()
        dailySummaries.forEach { if (it.date.length >= 7) set.add(it.date.take(7)) }
        allWorkouts.forEach { if (it.date.length >= 7) set.add(it.date.take(7)) }
        val sorted = set.sortedDescending()
        if (sorted.isNotEmpty()) sorted else listOf("2026-10")
    }

    var selectedMonthCode by remember { mutableStateOf(availableMonths.firstOrNull() ?: "2026-10") }
    var selectedUserPhoto by remember { mutableStateOf<Bitmap?>(null) }

    val monthlyData = remember(selectedMonthCode, dailySummaries, allWorkouts) {
        MonthlyReelExporter.computeMonthlyData(selectedMonthCode, dailySummaries, allWorkouts)
    }

    // Photo picker launcher
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                val bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val source = ImageDecoder.createSource(context.contentResolver, uri)
                    ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                        decoder.isMutableRequired = true
                    }
                } else {
                    @Suppress("DEPRECATION")
                    MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
                }
                selectedUserPhoto = bitmap
            } catch (e: Exception) {
                Toast.makeText(context, "ไม่สามารถโหลดรูปภาพได้: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    BasicAlertDialog(onDismissRequest = onDismiss) {
        CrystalCard(
            cornerRadius = 26.dp,
            backgroundColor = com.example.ui.theme.CrystalGlassSurface,
            accentGlow = WarmChampagne,
            modifier = Modifier
                .imePadding()
                .fillMaxWidth()
                .padding(horizontal = 4.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 720.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Dialog Header
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = "MONTHLY CRYSTAL REEL",
                            color = WarmChampagne,
                            fontFamily = ChillaxRoundedDisplayFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            letterSpacing = 1.sp
                        )
                        Text(
                            text = "สรุปสิ้นเดือนสำหรับ Reel / Story",
                            color = TextPrimary,
                            fontFamily = ChillaxRoundedDisplayFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                        Text(
                            text = "อวดระยะวิ่ง, Elevation, แคลอรี่ และรูปแบบการซ้อมลง IG",
                            color = TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                    CrystalIconButton(
                        icon = Icons.Default.Close,
                        contentDescription = "Close",
                        onClick = onDismiss,
                        tint = TextSecondary,
                        sizeDp = 38.dp
                    )
                }

                // Month Selector Chips
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(text = "เดือน:", color = TextSecondary, fontSize = 11.sp)
                    availableMonths.take(4).forEach { mCode ->
                        val isSelected = mCode == selectedMonthCode
                        val label = formatShortMonthName(mCode)
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isSelected) CrystalIce.copy(alpha = 0.2f) else ObsidianCard)
                                .border(1.dp, if (isSelected) CrystalIce else Color.Transparent, RoundedCornerShape(8.dp))
                                .clickable { selectedMonthCode = mCode }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = label,
                                color = if (isSelected) CrystalIce else TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }

                // 9:16 Instagram Reel Preview Card
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(9f / 16f)
                        .clip(RoundedCornerShape(20.dp))
                        .background(ObsidianCard)
                        .border(1.dp, CrystalIce.copy(alpha = 0.4f), RoundedCornerShape(20.dp))
                        .clickable {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                ) {
                    // 1. User photo background (if picked)
                    if (selectedUserPhoto != null) {
                        Image(
                            bitmap = selectedUserPhoto!!.asImageBitmap(),
                            contentDescription = "User photo background",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    // 2. Dark gradient overlay
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color(0xCC070A10),
                                        Color(0x77070A10),
                                        Color(0xDD070A10),
                                        Color(0xF5070A10)
                                    )
                                )
                            )
                    )

                    // 3. Stats & Content Overlay
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        // Top Header
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color(0x990D131F))
                                        .border(1.dp, CrystalIce.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        text = "⚡ HEALTHHUB",
                                        color = CrystalIce,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(0x990D131F))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.AddPhotoAlternate,
                                        contentDescription = null,
                                        tint = WarmChampagne,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text(
                                        text = if (selectedUserPhoto != null) "แตะเพื่อเปลี่ยนรูป" else "+ ใส่รูปของคุณ",
                                        color = WarmChampagne,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = monthlyData.monthTitleTh.uppercase(),
                                color = Color.White,
                                fontFamily = ChillaxRoundedDisplayFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp
                            )
                            Text(
                                text = "Monthly Performance & Running Recap",
                                color = Color(0xFF94A3B8),
                                fontSize = 9.sp
                            )
                        }

                        // Middle Section: 3 Stats Panels
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            // Panel 1: Running Spotlight
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color(0xCC0D131F))
                                    .border(1.dp, CrystalIce.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                                    .padding(10.dp)
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "🏃 RUNNING SPOTLIGHT",
                                        color = CrystalIce,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Row(verticalAlignment = Alignment.Bottom) {
                                        Text(
                                            text = if (monthlyData.runDistanceKm > 0) "%.1f".format(monthlyData.runDistanceKm) else "0.0",
                                            color = Color.White,
                                            fontFamily = ChillaxRoundedDisplayFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 32.sp,
                                            lineHeight = 34.sp
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = "KM",
                                            color = CrystalIce,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "▲ Elev Gain: ${monthlyData.runElevationGainM} m",
                                            color = Color(0xFFCBD5E1),
                                            fontSize = 10.sp
                                        )
                                        Text(
                                            text = "⏱️ ${monthlyData.runDurationMin / 60}h ${monthlyData.runDurationMin % 60}m (${monthlyData.runSessionsCount} ครั้ง)",
                                            color = Color(0xFFCBD5E1),
                                            fontSize = 10.sp
                                        )
                                    }
                                }
                            }

                            // Panel 2: Metabolic Engine (Intake vs Outtake)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color(0xCC0D131F))
                                    .border(1.dp, EmeraldMist.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                                    .padding(10.dp)
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "⚖️ METABOLIC INTAKE & OUTTAKE",
                                        color = EmeraldMist,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column {
                                            Text(text = "🍽️ รับเข้า (Intake)", color = Color(0xFF94A3B8), fontSize = 9.sp)
                                            Text(
                                                text = "${monthlyData.totalIntakeKcal} kcal",
                                                color = Color.White,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp
                                            )
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(text = "🔥 เผาผลาญ (TDEE)", color = Color(0xFF94A3B8), fontSize = 9.sp)
                                            Text(
                                                text = "${monthlyData.totalBurnKcal} kcal",
                                                color = Color.White,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp
                                            )
                                        }
                                    }
                                    val defSign = if (monthlyData.netBalanceKcal < 0) "Deficit" else "Surplus"
                                    Text(
                                        text = "🔥 Calorie $defSign: ${monthlyData.netBalanceKcal} kcal",
                                        color = if (monthlyData.netBalanceKcal < 0) EmeraldMist else WarmChampagne,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.sp
                                    )
                                }
                            }

                            // Panel 3: Total Training & Modalities
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color(0xCC0D131F))
                                    .border(1.dp, WarmChampagne.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                                    .padding(10.dp)
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(
                                        text = "⏱️ เวลาออกกำลังกายรวม: ${monthlyData.totalWorkoutDurationMin / 60}h ${monthlyData.totalWorkoutDurationMin % 60}m",
                                        color = WarmChampagne,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        monthlyData.modalityStats.take(3).forEach { stat ->
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(Color(0x88000000))
                                                    .padding(horizontal = 5.dp, vertical = 2.dp)
                                            ) {
                                                Text(
                                                    text = "${stat.iconEmoji} ${stat.type.split(" ").first()} ${stat.durationMin / 60}h",
                                                    color = Color.White,
                                                    fontSize = 8.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Bottom Footer
                        Text(
                            text = "2026_HEALTHHUB • COMMAND CENTER",
                            color = Color(0xFF64748B),
                            fontSize = 8.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                // Action Buttons: Share to IG Reel & Save to Gallery
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CrystalButton(
                        text = "📲 แชร์ลง IG Reel / Story",
                        icon = Icons.Default.Share,
                        onClick = {
                            val bitmap = MonthlyReelExporter.generateReelBitmap(context, monthlyData, selectedUserPhoto)
                            val shared = MonthlyReelExporter.shareToInstagram(context, bitmap)
                            if (shared) {
                                Toast.makeText(context, "กำลังเปิดแชร์ไปยัง Instagram...", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, "ไม่สามารถแชร์รูปภาพได้", Toast.LENGTH_SHORT).show()
                            }
                        },
                        isPrimary = true,
                        modifier = Modifier.weight(1.2f),
                        testTag = "share_reel_button"
                    )

                    CrystalButton(
                        text = "💾 บันทึกรูป",
                        icon = Icons.Default.Download,
                        isPrimary = false,
                        onClick = {
                            val bitmap = MonthlyReelExporter.generateReelBitmap(context, monthlyData, selectedUserPhoto)
                            val saved = MonthlyReelExporter.saveToGallery(context, bitmap)
                            if (saved) {
                                Toast.makeText(context, "✅ บันทึกรูปภาพ (1080x1920) ลง Pictures/HealthHub เรียบร้อย!", Toast.LENGTH_LONG).show()
                            } else {
                                Toast.makeText(context, "ไม่สามารถบันทึกรูปลงเครื่องได้", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.weight(0.8f),
                        testTag = "save_reel_button"
                    )
                }
            }
        }
    }
}

private fun formatShortMonthName(monthCode: String): String {
    val parts = monthCode.split("-")
    if (parts.size < 2) return monthCode
    val monthShorts = arrayOf(
        "", "ม.ค.", "ก.พ.", "มี.ค.", "เม.ย.", "พ.ค.", "มิ.ย.",
        "ก.ค.", "ส.ค.", "ก.ย.", "ต.ค.", "พ.ย.", "ธ.ค."
    )
    val mIdx = parts[1].toIntOrNull() ?: 1
    val sName = if (mIdx in 1..12) monthShorts[mIdx] else parts[1]
    return "$sName ${parts[0].takeLast(2)}"
}
