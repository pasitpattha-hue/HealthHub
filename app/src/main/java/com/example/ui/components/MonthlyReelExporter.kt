package com.example.ui.components

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.data.local.WorkoutEntity
import com.example.data.model.DailySummary
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlin.math.roundToInt

data class ModalityStat(
    val type: String,
    val count: Int,
    val durationMin: Int,
    val caloriesKcal: Int,
    val iconEmoji: String
)

data class MonthlyShowcaseData(
    val monthCode: String,      // e.g. "2026-10"
    val monthTitleTh: String,   // e.g. "ตุลาคม 2026"
    val totalWorkoutDurationMin: Int,
    val totalIntakeKcal: Int,
    val totalBurnKcal: Int,     // Outtake (TDEE)
    val netBalanceKcal: Int,
    val runDistanceKm: Double,
    val runElevationGainM: Int,
    val runDurationMin: Int,
    val runSessionsCount: Int,
    val modalityStats: List<ModalityStat>
)

object MonthlyReelExporter {

    /**
     * Aggregates daily summaries and workouts into monthly showcase data.
     */
    fun computeMonthlyData(
        monthCode: String,
        dailySummaries: List<DailySummary>,
        allWorkouts: List<WorkoutEntity>
    ): MonthlyShowcaseData {
        val monthWorkouts = allWorkouts.filter { it.date.startsWith(monthCode) }
        val monthSummaries = dailySummaries.filter { it.date.startsWith(monthCode) }

        // Total training duration
        val totalDurationMin = monthWorkouts.sumOf { it.durationMin }

        // Intake & Outtake (TDEE)
        val totalIntake = monthSummaries.sumOf { it.intakeKcal }
        val totalTdee = monthSummaries.sumOf { it.tdee }
        val netBalance = totalIntake - totalTdee

        // Running breakdown
        val runningWorkouts = monthWorkouts.filter {
            it.type.contains("Run", ignoreCase = true) ||
            it.title.contains("Run", ignoreCase = true) ||
            it.type.contains("วิ่ง", ignoreCase = true)
        }
        val runDistance = runningWorkouts.sumOf { it.distanceKm }
        val runElevation = runningWorkouts.sumOf { it.elevationDPlus }
        val runDuration = runningWorkouts.sumOf { it.durationMin }
        val runSessions = runningWorkouts.size

        // Modalities breakdown
        val grouped = monthWorkouts.groupBy {
            val t = it.type.trim()
            when {
                t.contains("Run", ignoreCase = true) -> "วิ่ง (Run)"
                t.contains("Pilates", ignoreCase = true) -> "พิลาทิส (Pilates)"
                t.contains("Yoga", ignoreCase = true) -> "โยคะ (Yoga)"
                t.contains("Strength", ignoreCase = true) || t.contains("Weight", ignoreCase = true) || t.contains("Gym", ignoreCase = true) -> "ยกเวท (Strength)"
                else -> t.ifBlank { "ออกกำลังกาย" }
            }
        }

        val modalityStats = grouped.map { (type, list) ->
            val emoji = when {
                type.contains("วิ่ง") -> "🏃"
                type.contains("พิลาทิส") -> "🧘"
                type.contains("โยคะ") -> "🧘"
                type.contains("เวท") -> "🏋️"
                else -> "⚡"
            }
            ModalityStat(
                type = type,
                count = list.size,
                durationMin = list.sumOf { it.durationMin },
                caloriesKcal = list.sumOf { it.activeBurnKcal },
                iconEmoji = emoji
            )
        }.sortedByDescending { it.durationMin }

        val monthNameTh = formatMonthTitleTh(monthCode)

        return MonthlyShowcaseData(
            monthCode = monthCode,
            monthTitleTh = monthNameTh,
            totalWorkoutDurationMin = totalDurationMin,
            totalIntakeKcal = totalIntake,
            totalBurnKcal = totalTdee,
            netBalanceKcal = netBalance,
            runDistanceKm = runDistance,
            runElevationGainM = runElevation,
            runDurationMin = runDuration,
            runSessionsCount = runSessions,
            modalityStats = modalityStats
        )
    }

    private fun formatMonthTitleTh(monthCode: String): String {
        val parts = monthCode.split("-")
        if (parts.size < 2) return monthCode
        val year = parts[0]
        val monthNames = arrayOf(
            "", "มกราคม", "กุมภาพันธ์", "มีนาคม", "เมษายน", "พฤษภาคม", "มิถุนายน",
            "กรกฎาคม", "สิงหาคม", "กันยายน", "ตุลาคม", "พฤศจิกายน", "ธันวาคม"
        )
        val mIdx = parts[1].toIntOrNull() ?: 1
        val mName = if (mIdx in 1..12) monthNames[mIdx] else parts[1]
        return "$mName $year"
    }

    /**
     * Generates a 1080x1920 (9:16 Instagram Reel / Story) high-resolution bitmap.
     * Uses the user's custom photo as background with a sleek dark gradient overlay and crystal telemetry.
     */
    fun generateReelBitmap(
        context: Context,
        data: MonthlyShowcaseData,
        userPhoto: Bitmap? = null
    ): Bitmap {
        val width = 1080
        val height = 1920
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // 1. Draw User Photo or Dark Obsidian Gradient
        if (userPhoto != null) {
            // Scale and center-crop the photo to 1080x1920
            val srcRect = calculateCenterCropRect(userPhoto.width, userPhoto.height, width, height)
            val destRect = Rect(0, 0, width, height)
            canvas.drawBitmap(userPhoto, srcRect, destRect, null)

            // Dimming gradient overlay for readability
            val overlayPaint = Paint().apply {
                shader = LinearGradient(
                    0f, 0f, 0f, height.toFloat(),
                    intArrayOf(
                        Color.argb(160, 7, 10, 16),
                        Color.argb(110, 7, 10, 16),
                        Color.argb(220, 7, 10, 16),
                        Color.argb(250, 7, 10, 16)
                    ),
                    floatArrayOf(0.0f, 0.35f, 0.70f, 1.0f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), overlayPaint)
        } else {
            // Elegant background pattern
            val bgPaint = Paint().apply {
                shader = LinearGradient(
                    0f, 0f, 0f, height.toFloat(),
                    intArrayOf(Color.rgb(7, 10, 16), Color.rgb(13, 19, 31), Color.rgb(5, 7, 11)),
                    null,
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)
        }

        // 2. Header: App Brand Pill & Month Title
        val cyanColor = Color.rgb(0, 240, 255)
        val emeraldColor = Color.rgb(16, 185, 129)
        val champagneColor = Color.rgb(245, 158, 11)
        val roseColor = Color.rgb(244, 63, 94)

        var y = 140f

        // Brand Pill
        val pillPaint = Paint().apply {
            color = Color.argb(160, 13, 19, 31)
            style = Paint.Style.FILL
        }
        val pillStroke = Paint().apply {
            color = cyanColor
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        val pillRect = RectF(100f, y, 980f, y + 70f)
        canvas.drawRoundRect(pillRect, 35f, 35f, pillPaint)
        canvas.drawRoundRect(pillRect, 35f, 35f, pillStroke)

        val brandTextPaint = Paint().apply {
            color = cyanColor
            textSize = 28f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            isAntiAlias = true
        }
        canvas.drawText("⚡ HEALTHHUB • MONTHLY PERFORMANCE", 540f, y + 46f, brandTextPaint)

        y += 130f

        // Month Title (Giant & Bold)
        val titlePaint = Paint().apply {
            color = Color.WHITE
            textSize = 68f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.LEFT
            isAntiAlias = true
        }
        canvas.drawText(data.monthTitleTh.uppercase(Locale.getDefault()), 80f, y, titlePaint)

        y += 50f
        val subtitlePaint = Paint().apply {
            color = Color.rgb(148, 163, 184)
            textSize = 28f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            textAlign = Paint.Align.LEFT
            isAntiAlias = true
        }
        canvas.drawText("สรุปผลงานโภชนาการ การวิ่ง และการออกกำลังกายตลอดทั้งเดือน", 80f, y, subtitlePaint)

        y += 80f

        // 3. Highlight 1: 🏃 RUNNING SPOTLIGHT (Big Stat Card)
        val cardPaint = Paint().apply {
            color = Color.argb(200, 13, 19, 31)
            style = Paint.Style.FILL
        }
        val cardBorder = Paint().apply {
            color = Color.argb(90, 0, 240, 255)
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }

        val runCardRect = RectF(80f, y, 1000f, y + 360f)
        canvas.drawRoundRect(runCardRect, 32f, 32f, cardPaint)
        canvas.drawRoundRect(runCardRect, 32f, 32f, cardBorder)

        val runTagPaint = Paint().apply {
            color = cyanColor
            textSize = 30f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }
        canvas.drawText("🏃 RUNNING SPOTLIGHT (สถิติการวิ่ง)", 120f, y + 60f, runTagPaint)

        // Giant Distance
        val distancePaint = Paint().apply {
            color = Color.WHITE
            textSize = 105f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }
        val distStr = if (data.runDistanceKm > 0) "%.1f".format(data.runDistanceKm) else "0.0"
        canvas.drawText(distStr, 120f, y + 175f, distancePaint)

        val kmPaint = Paint().apply {
            color = cyanColor
            textSize = 42f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }
        val distWidth = distancePaint.measureText(distStr)
        canvas.drawText("KM", 135f + distWidth, y + 175f, kmPaint)

        // Sub metrics: Elevation & Run Time & Sessions
        val runSubPaint = Paint().apply {
            color = Color.rgb(203, 213, 225)
            textSize = 32f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            isAntiAlias = true
        }
        val hours = data.runDurationMin / 60
        val mins = data.runDurationMin % 60
        val elevStr = "▲ Elevation Gain: ${data.runElevationGainM} m"
        val timeStr = "⏱️ เวลาวิ่ง: ${hours}h ${mins}m (${data.runSessionsCount} ครั้ง)"
        canvas.drawText(elevStr, 120f, y + 250f, runSubPaint)
        canvas.drawText(timeStr, 120f, y + 305f, runSubPaint)

        y += 400f

        // 4. Highlight 2: ⚖️ METABOLIC ENGINE (INTAKE vs OUTTAKE)
        val metaCardRect = RectF(80f, y, 1000f, y + 320f)
        canvas.drawRoundRect(metaCardRect, 32f, 32f, cardPaint)
        val metaBorder = Paint().apply {
            color = Color.argb(90, 16, 185, 129)
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        canvas.drawRoundRect(metaCardRect, 32f, 32f, metaBorder)

        val metaTagPaint = Paint().apply {
            color = emeraldColor
            textSize = 30f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }
        canvas.drawText("⚖️ METABOLIC BALANCE (สมดุลพลังงานทั้งเดือน)", 120f, y + 60f, metaTagPaint)

        // Intake & Outtake columns
        val colLabelPaint = Paint().apply {
            color = Color.rgb(148, 163, 184)
            textSize = 26f
            isAntiAlias = true
        }
        val colValPaint = Paint().apply {
            color = Color.WHITE
            textSize = 48f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }

        // Intake
        canvas.drawText("🍽️ Intake (รับเข้า)", 120f, y + 120f, colLabelPaint)
        canvas.drawText("${data.totalIntakeKcal.formatComma()} kcal", 120f, y + 175f, colValPaint)

        // Outtake (TDEE)
        canvas.drawText("🔥 Outtake (เผาผลาญรวม)", 580f, y + 120f, colLabelPaint)
        canvas.drawText("${data.totalBurnKcal.formatComma()} kcal", 580f, y + 175f, colValPaint)

        // Net Balance Pill
        val netDeficit = data.netBalanceKcal
        val netColor = if (netDeficit < 0) emeraldColor else champagneColor
        val netText = if (netDeficit < 0) {
            "🔥 Calorie Deficit รวม: ${netDeficit.formatComma()} kcal (ลดไขมันต่อเนื่อง)"
        } else {
            "⚡ Calorie Surplus รวม: +${netDeficit.formatComma()} kcal (สร้างกล้ามเนื้อ)"
        }
        val netPaint = Paint().apply {
            color = netColor
            textSize = 30f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }
        canvas.drawText(netText, 120f, y + 260f, netPaint)

        y += 360f

        // 5. Highlight 3: ⏱️ ALL WORKOUT MODALITIES & TOTAL TIME
        val modeCardRect = RectF(80f, y, 1000f, y + 340f)
        canvas.drawRoundRect(modeCardRect, 32f, 32f, cardPaint)
        val modeBorder = Paint().apply {
            color = Color.argb(90, 245, 158, 11)
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        canvas.drawRoundRect(modeCardRect, 32f, 32f, modeBorder)

        val totalHours = data.totalWorkoutDurationMin / 60
        val totalMins = data.totalWorkoutDurationMin % 60
        val modeTagPaint = Paint().apply {
            color = champagneColor
            textSize = 30f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }
        canvas.drawText("⏱️ เวลาออกกำลังกายรวมทั้งหมด: ${totalHours} ชม. ${totalMins} นาที", 120f, y + 60f, modeTagPaint)

        // Modalities List
        var modeY = y + 120f
        val modeTextPaint = Paint().apply {
            color = Color.WHITE
            textSize = 28f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            isAntiAlias = true
        }
        val modeHoursPaint = Paint().apply {
            color = cyanColor
            textSize = 28f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
            isAntiAlias = true
        }

        data.modalityStats.take(4).forEach { stat ->
            val h = stat.durationMin / 60
            val m = stat.durationMin % 60
            val timeLabel = if (h > 0) "${h}h ${m}m" else "${m}m"
            canvas.drawText("${stat.iconEmoji} ${stat.type} (${stat.count} เซสชัน)", 120f, modeY, modeTextPaint)
            canvas.drawText(timeLabel, 960f, modeY, modeHoursPaint)
            modeY += 50f
        }

        // 6. Footer: Brand Verification
        y = 1830f
        val footerPaint = Paint().apply {
            color = Color.rgb(100, 116, 139)
            textSize = 24f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
            isAntiAlias = true
        }
        canvas.drawText("POWERED BY 2026_HEALTHHUB COMMAND CENTER", 540f, y, footerPaint)

        return bitmap
    }

    private fun Int.formatComma(): String = String.format("%,d", this)

    private fun calculateCenterCropRect(srcW: Int, srcH: Int, dstW: Int, dstH: Int): Rect {
        val srcRatio = srcW.toFloat() / srcH.toFloat()
        val dstRatio = dstW.toFloat() / dstH.toFloat()

        return if (srcRatio > dstRatio) {
            val targetW = (srcH * dstRatio).roundToInt()
            val left = (srcW - targetW) / 2
            Rect(left, 0, left + targetW, srcH)
        } else {
            val targetH = (srcW / dstRatio).roundToInt()
            val top = (srcH - targetH) / 2
            Rect(0, top, srcW, top + targetH)
        }
    }

    /**
     * Shares the generated Reel bitmap directly to Instagram Stories/Reels or Android Share Sheet.
     */
    fun shareToInstagram(context: Context, bitmap: Bitmap): Boolean {
        return try {
            val cachePath = File(context.cacheDir, "images")
            cachePath.mkdirs()
            val file = File(cachePath, "HealthHub_Reel_${System.currentTimeMillis()}.png")
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }

            val contentUri: Uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )

            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, contentUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                // Hint for Instagram Story if available
                putExtra("interactive_asset_uri", contentUri)
                setPackage("com.instagram.android")
            }

            // Fallback to normal chooser if Instagram app isn't installed
            try {
                context.startActivity(shareIntent)
            } catch (_: Exception) {
                val genericChooser = Intent.createChooser(
                    Intent(Intent.ACTION_SEND).apply {
                        type = "image/png"
                        putExtra(Intent.EXTRA_STREAM, contentUri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    },
                    "แชร์สถิติสิ้นเดือนไปยัง Instagram หรือโซเชียล..."
                )
                genericChooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(genericChooser)
            }
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    /**
     * Saves the 1080x1920 Reel image into user's device photo gallery (Pictures/HealthHub).
     */
    fun saveToGallery(context: Context, bitmap: Bitmap): Boolean {
        return try {
            val filename = "HealthHub_Reel_${System.currentTimeMillis()}.png"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, filename)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/HealthHub")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }

                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return false

                resolver.openOutputStream(uri)?.use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                }

                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } else {
                val imagesDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES).toString() + "/HealthHub"
                val fileDir = File(imagesDir)
                if (!fileDir.exists()) fileDir.mkdirs()
                val image = File(fileDir, filename)
                FileOutputStream(image).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
            }
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }
}
