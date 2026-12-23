package com.example.domain

import com.example.data.health.BidirectionalHealthSyncResult
import com.example.data.local.BodyCompEntity
import com.example.data.local.SleepEntity
import com.example.data.model.CategoryType
import com.example.data.model.DailySummary
import com.example.data.model.HealthConstants
import com.example.data.model.TomorrowPlanSummary
import com.example.data.model.TomorrowScheduleSlot
import com.example.data.remote.AiExtractedHealthData
import com.example.data.remote.GeminiService
import com.example.data.remote.MealPhotoEstimate
import com.example.ui.components.HabitStreakItem
import com.example.ui.theme.AppLanguage
import com.example.ui.theme.ClayLavender
import com.example.ui.theme.CrystalIce
import com.example.ui.theme.EmeraldMist
import com.example.ui.theme.SoftCoralRose
import com.example.ui.theme.WarmChampagne
import com.example.ui.viewmodel.AiSnapFormState
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Pure telemetry formatting, summary generation, and calculation helpers extracted from
 * [com.example.ui.viewmodel.HealthHubViewModel] to keep the ViewModel focused on state orchestration.
 */
object HealthTelemetryFormatter {

    fun buildHabitStreakItems(
        summaries: List<DailySummary>,
        sleeps: List<SleepEntity>,
        waterIntakeMl: Int,
        overrides: Map<String, Boolean>
    ): List<HabitStreakItem> {
        val currentSummary = summaries.firstOrNull()
        val latestSleep = sleeps.firstOrNull()

        val isWaterDone = overrides["habit_hydration"] ?: (waterIntakeMl >= 3000)
        val isSleepDone = overrides["habit_sleep"] ?: (
            (latestSleep?.durationHours ?: 8.2) >= 7.5 ||
                (currentSummary?.sleepScore ?: 88) >= 80
            )
        val isProteinDone = overrides["habit_protein"] ?: ((currentSummary?.proteinG ?: 138) >= HealthConstants.TARGET_PROTEIN_G)
        val isPelvisDone = overrides["habit_pelvis"] ?: true
        val isBurnDone = overrides["habit_burn"] ?: ((currentSummary?.activeBurnKcal ?: 590) >= 500)

        return listOf(
            HabitStreakItem(
                id = "habit_hydration",
                title = "Hydration Target",
                category = "Fluid & Osmotic Balance",
                iconEmoji = "💧",
                currentVal = waterIntakeMl.toFloat(),
                targetVal = 3000f,
                unit = "ml",
                streakDays = if (isWaterDone) 7 else 6,
                isCompleted = isWaterDone,
                accentColor = CrystalIce,
                detailSubtitle = "$waterIntakeMl / 3,000 ml • Flush sodium and keep hydration high",
                weeklyHistory = listOf(true, true, true, true, true, true, isWaterDone)
            ),
            HabitStreakItem(
                id = "habit_sleep",
                title = "Sleep & Parasympathetic Recovery",
                category = "Circadian Rhythm",
                iconEmoji = "😴",
                currentVal = (latestSleep?.durationHours ?: 8.2).toFloat(),
                targetVal = 7.5f,
                unit = "hrs",
                streakDays = if (isSleepDone) 19 else 18,
                isCompleted = isSleepDone,
                accentColor = WarmChampagne,
                detailSubtitle = "${latestSleep?.durationHours ?: 8.2} hrs • HRV ${currentSummary?.sleepHrvMs ?: 84} ms • Score ${currentSummary?.sleepScore ?: 88}",
                weeklyHistory = listOf(true, true, true, true, true, true, isSleepDone)
            ),
            HabitStreakItem(
                id = "habit_protein",
                title = "120g Daily Protein Pace",
                category = "Metabolic MPS",
                iconEmoji = "🥩",
                currentVal = (currentSummary?.proteinG ?: 138).toFloat(),
                targetVal = HealthConstants.TARGET_PROTEIN_G.toFloat(),
                unit = "g",
                streakDays = if (isProteinDone) 14 else 13,
                isCompleted = isProteinDone,
                accentColor = EmeraldMist,
                detailSubtitle = "${currentSummary?.proteinG ?: 138}g / 120g reached • Muscle mass protection",
                weeklyHistory = listOf(true, true, true, true, true, true, isProteinDone)
            ),
            HabitStreakItem(
                id = "habit_pelvis",
                title = "Pelvis APT Reset Mobility",
                category = "Biomechanics & Posture",
                iconEmoji = "🧘",
                currentVal = 10f,
                targetVal = 10f,
                unit = "min",
                streakDays = if (isPelvisDone) 9 else 8,
                isCompleted = isPelvisDone,
                accentColor = ClayLavender,
                detailSubtitle = "Visbody APT: ${currentSummary?.aptCm ?: 11.7} cm • 10m Posture & Glute Routine",
                weeklyHistory = listOf(true, true, true, true, true, true, isPelvisDone)
            ),
            HabitStreakItem(
                id = "habit_burn",
                title = "500 kcal Active Energy Burn",
                category = "Cardiorespiratory",
                iconEmoji = "🏃",
                currentVal = (currentSummary?.activeBurnKcal ?: 590).toFloat(),
                targetVal = 500f,
                unit = "kcal",
                streakDays = if (isBurnDone) 11 else 10,
                isCompleted = isBurnDone,
                accentColor = SoftCoralRose,
                detailSubtitle = "${currentSummary?.activeBurnKcal ?: 590} kcal • ${currentSummary?.workoutTitle ?: "Zone 2 + Microcycle"}",
                weeklyHistory = listOf(true, true, true, true, true, true, isBurnDone)
            )
        )
    }

    fun defaultTomorrowPlanSummary(): TomorrowPlanSummary = TomorrowPlanSummary(
        targetDateLabel = "24/10/2026 (พรุ่งนี้)",
        basedOnDateLabel = "2026-10-23",
        headlineRecommendation = "เติมโปรตีนเพิ่มอีก +31g ให้ถึงเป้า 120g • ดื่มน้ำระบายโซเดียมส่วนเกิน +890mg • ซ้อม Strength + แก้ APT",
        proteinGapG = 31,
        sodiumExcessMg = 890,
        recommendedIntakeKcal = 2050,
        recommendedProteinG = 125,
        recommendedBurnKcal = 350,
        recommendedWaterMl = 3000,
        keyFocusPoints = listOf(
            "🥩 เสริมโปรตีนอีก +31g (วันนี้ได้ 89g/120g)",
            "🧂 ลดบวมโซเดียม: วันนี้รับโซเดียม 3,190 mg พรุ่งนี้เลี่ยงน้ำซุปข้น",
            "🏃 ตารางซ้อมพรุ่งนี้: Upper Push + Pelvis APT Reset (350 kcal)"
        ),
        scheduleSlots = emptyList()
    )

    fun buildTomorrowPlanSummary(
        summaries: List<DailySummary>,
        selectedDate: String,
        completedIds: Set<String>,
        language: AppLanguage
    ): TomorrowPlanSummary {
        val isTh = language == AppLanguage.TH
        val current = summaries.firstOrNull { it.date == selectedDate } ?: summaries.firstOrNull()
        val proteinToday = current?.proteinG ?: 89
        val sodiumToday = current?.sodiumMg ?: 3190
        val burnToday = current?.activeBurnKcal ?: 0
        val proteinGap = (HealthConstants.TARGET_PROTEIN_G - proteinToday).coerceAtLeast(0)
        val sodiumExcess = (sodiumToday - HealthConstants.MAX_SODIUM_MG).coerceAtLeast(0)

        val nextDateLabel = try {
            val nextDate = LocalDate.parse(selectedDate).plusDays(1)
            val formatted = nextDate.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
            val latestDate = summaries.firstOrNull()?.date ?: "2026-10-23"
            if (selectedDate == latestDate || selectedDate == "2026-10-23") {
                if (isTh) "$formatted (พรุ่งนี้)" else "$formatted (Tomorrow)"
            } else {
                formatted
            }
        } catch (_: Exception) {
            if (isTh) "วันถัดไป" else "Next Day"
        }

        val headline = if (isTh) {
            when {
                proteinGap > 0 && burnToday == 0 ->
                    "เติมโปรตีนเพิ่มอีก +${proteinGap}g ให้ถึงเป้า 120g • ดื่มน้ำระบายโซเดียมส่วนเกิน +${sodiumExcess}mg • กลับมาซ้อม Strength + แก้ APT"
                sodiumExcess > 500 ->
                    "โปรตีนผ่านเกณฑ์แล้ว! พรุ่งนี้โฟกัสดื่มน้ำ ≥3,000ml ลดโซเดียมสะสม และคุมแคลอรี่ ~2,050 kcal"
                else ->
                    "รักษาวินัย Calorie Deficit ต่อเนื่อง คุมโปรตีน ≥125g และฝึก Pelvis APT Reset 10 นาที"
            }
        } else {
            when {
                proteinGap > 0 && burnToday == 0 ->
                    "Add +${proteinGap}g protein to hit 120g target • Flush +${sodiumExcess}mg excess sodium • Strength + APT Reset"
                sodiumExcess > 500 ->
                    "Protein goal reached! Focus on ≥3,000ml water to flush sodium and keep intake ~2,050 kcal"
                else ->
                    "Maintain steady Calorie Deficit, keep protein ≥125g, and complete 10m Pelvis APT Reset"
            }
        }

        val focusPoints = if (isTh) {
            listOf(
                if (proteinGap > 0) "🥩 เสริมโปรตีนอีก +${proteinGap}g (วันนี้ได้ ${proteinToday}g/120g) แนะนำอกไก่ย่าง/ปลาลีน หรือเวย์ไอโซเลท 1.5 สกู๊ป"
                else "🥩 รักษาระดับโปรตีน ≥125g/วัน เพื่อรักษามวลกล้ามเนื้อ SMM 32.2 kg",
                if (sodiumExcess > 0) "🧂 ลดบวมโซเดียม: วันนี้รับโซเดียม ${sodiumToday} mg (เกินเกณฑ์ +${sodiumExcess} mg) พรุ่งนี้เลี่ยงน้ำซุปข้น/น้ำจิ้ม และดื่มน้ำ 3,000 ml"
                else "💧 รักษาสมดุลน้ำและโซเดียม ดื่มน้ำเปล่า 3,000 ml ตลอดวัน",
                if (burnToday == 0) "🏃 ตารางซ้อมพรุ่งนี้: วันนี้เป็นวันพัก (0 kcal) พรุ่งนี้จัดตาราง Upper Push + Pelvis APT Reset (เป้าเผาผลาญ 350 kcal)"
                else "🧘 ฟื้นฟูร่างกาย: วันนี้ซ้อมไป ${burnToday} kcal พรุ่งนี้เน้น Zone 2 เบาๆ หรือยืดเหยียดแก้ APT 11.7 cm"
            )
        } else {
            listOf(
                if (proteinGap > 0) "🥩 Add +${proteinGap}g protein (today: ${proteinToday}g/120g) via grilled chicken breast, lean fish, or 1.5 scoops whey isolate"
                else "🥩 Maintain ≥125g/day protein to preserve 32.2 kg Skeletal Muscle Mass (SMM)",
                if (sodiumExcess > 0) "🧂 Sodium flush: Today's sodium is ${sodiumToday} mg (+${sodiumExcess} mg over limit). Avoid heavy broth/sauces & drink 3,000 ml water"
                else "💧 Maintain hydration & electrolyte balance with 3,000 ml water throughout the day",
                if (burnToday == 0) "🏃 Tomorrow's Training: Rest day today (0 kcal). Schedule Upper Push + Pelvis APT Reset (Target ≥350 kcal)"
                else "🧘 Active Recovery: Burned ${burnToday} kcal today. Focus on light Zone 2 cardio & 10m APT mobility tomorrow"
            )
        }

        val slots = buildTomorrowScheduleSlots(isTh = isTh, burnToday = burnToday, completedIds = completedIds)

        return TomorrowPlanSummary(
            targetDateLabel = nextDateLabel,
            basedOnDateLabel = selectedDate,
            headlineRecommendation = headline,
            proteinGapG = proteinGap,
            sodiumExcessMg = sodiumExcess,
            recommendedIntakeKcal = 2050,
            recommendedProteinG = 125,
            recommendedBurnKcal = if (burnToday == 0) 350 else 250,
            recommendedWaterMl = 3000,
            keyFocusPoints = focusPoints,
            scheduleSlots = slots
        )
    }

    private fun buildTomorrowScheduleSlots(
        isTh: Boolean,
        burnToday: Int,
        completedIds: Set<String>
    ): List<TomorrowScheduleSlot> = if (isTh) {
        listOf(
            TomorrowScheduleSlot(
                id = "slot_morning",
                timeBlock = "07:30 - 09:00 (เช้า)",
                title = "ดื่มน้ำ 500ml หลังตื่น + มื้อเช้าโปรตีนสูงโซเดียมต่ำ",
                subtitle = "แนะนำ: ไข่ต้ม 3 ฟอง + อกไก่/ธัญพืช ไม่ใส่น้ำตาล + เวย์ 1 สกู๊ป",
                targetMetric = "480 kcal • 42g P",
                iconEmoji = "🌅",
                isCompleted = completedIds.contains("slot_morning")
            ),
            TomorrowScheduleSlot(
                id = "slot_lunch",
                timeBlock = "12:00 - 13:30 (กลางวัน)",
                title = "มื้อหลักลีนโปรตีน (งดของทอด/เลี่ยงซุปต้มยำ)",
                subtitle = "แนะนำ: ข้าวมันไก่ต้มล้วนไม่หนัง หรือเกาเหลาเนื้อน้ำใส",
                targetMetric = "620 kcal • 40g P",
                iconEmoji = "☀️",
                isCompleted = completedIds.contains("slot_lunch")
            ),
            TomorrowScheduleSlot(
                id = "slot_workout",
                timeBlock = "17:00 - 18:00 (เย็น - ซ้อม)",
                title = if (burnToday == 0) "ซ้อม Strength Training + Pelvis APT Reset" else "Pilates / Zone 2 Recovery & Mobility",
                subtitle = "โฟกัส Incline Press + Dead Bug Pelvis Lock แก้เอียงเชิงกราน",
                targetMetric = "Burn ≥350 kcal",
                iconEmoji = "🏋️",
                isCompleted = completedIds.contains("slot_workout")
            ),
            TomorrowScheduleSlot(
                id = "slot_dinner",
                timeBlock = "19:00 - 20:30 (มื้อเย็น)",
                title = "มื้อเย็นย่อยง่ายโปรตีนครบ 120g + ปิดจบน้ำดื่ม 3,000 ml",
                subtitle = "แนะนำ: ปลากะพงลวกจิ้ม/สเต็กอกไก่ + ผักลวก",
                targetMetric = "550 kcal • 43g P",
                iconEmoji = "🌙",
                isCompleted = completedIds.contains("slot_dinner")
            )
        )
    } else {
        listOf(
            TomorrowScheduleSlot(
                id = "slot_morning",
                timeBlock = "07:30 - 09:00 (Morning)",
                title = "500ml Morning Hydration + High-Protein Low-Sodium Breakfast",
                subtitle = "3 Boiled Eggs + Lean Chicken / Whole Grains + 1 Scoop Whey",
                targetMetric = "480 kcal • 42g P",
                iconEmoji = "🌅",
                isCompleted = completedIds.contains("slot_morning")
            ),
            TomorrowScheduleSlot(
                id = "slot_lunch",
                timeBlock = "12:00 - 13:30 (Lunch)",
                title = "Lean Protein Lunch (Low Sodium / No Fried Food)",
                subtitle = "Skinless Steamed Chicken Rice or Clear Beef Soup",
                targetMetric = "620 kcal • 40g P",
                iconEmoji = "☀️",
                isCompleted = completedIds.contains("slot_lunch")
            ),
            TomorrowScheduleSlot(
                id = "slot_workout",
                timeBlock = "17:00 - 18:00 (Workout)",
                title = if (burnToday == 0) "Strength Training + Pelvis APT Reset" else "Pilates / Zone 2 Recovery & Mobility",
                subtitle = "Focus on Incline Press + Dead Bug Pelvis Lock for APT correction",
                targetMetric = "Burn ≥350 kcal",
                iconEmoji = "🏋️",
                isCompleted = completedIds.contains("slot_workout")
            ),
            TomorrowScheduleSlot(
                id = "slot_dinner",
                timeBlock = "19:00 - 20:30 (Dinner)",
                title = "Light High-Protein Dinner + Hit 3,000 ml Water Goal",
                subtitle = "Steamed Seabass or Grilled Chicken Breast + Steamed Veggies",
                targetMetric = "550 kcal • 43g P",
                iconEmoji = "🌙",
                isCompleted = completedIds.contains("slot_dinner")
            )
        )
    }

    fun format14DayContextMarkdown(summaries: List<DailySummary>): String {
        val sb = StringBuilder()
        sb.appendLine("# 2026_HealthHub 14-Day Telemetry Context")
        summaries.forEach { s ->
            sb.appendLine(
                "- **${s.date}**: Intake ${s.intakeKcal} kcal | TDEE ${s.tdee} kcal | Net ${s.netBalance} kcal (${s.status.labelEn}) | " +
                    "P:${s.proteinG}g C:${s.carbsG}g F:${s.fatG}g Na:${s.sodiumMg}mg | " +
                    "Weight:${s.weightKg}kg (${s.weightSource.title}) | BF:${s.bodyFatPct}% | APT:${s.aptCm}cm | HRV:${s.sleepHrvMs}ms"
            )
        }
        return sb.toString()
    }

    fun buildWeightsByDateMap(
        summaries: List<DailySummary>,
        bodyComps: List<BodyCompEntity>
    ): Map<String, Double> {
        val weightsByDate = linkedMapOf<String, Double>()
        summaries.filter { it.weightKg > 0.0 }.forEach { weightsByDate[it.date] = it.weightKg }
        bodyComps.filter { it.weightKg > 0.0 }.forEach { weightsByDate[it.date] = it.weightKg }
        return weightsByDate
    }

    fun estimateFallbackTdee(intakeKcal: Int, activeBurnKcal: Int): Int {
        val tef = (intakeKcal * HealthConstants.TEF_FACTOR).toInt()
        return HealthConstants.BMR_KCAL + HealthConstants.NEAT_KCAL + activeBurnKcal + tef
    }

    fun buildHealthConnectSyncDetails(
        targetDate: String,
        totalKcal: Int,
        mealsCount: Int,
        bidirectionalResult: BidirectionalHealthSyncResult
    ): Map<String, Any> = mapOf(
        "date" to targetDate,
        "intakeKcal" to totalKcal,
        "activeCaloriesBurnedKcal" to bidirectionalResult.expenditure.activeCaloriesBurnedKcal,
        "totalCaloriesBurnedKcal" to bidirectionalResult.expenditure.totalCaloriesBurnedKcal,
        "netEnergyBalanceKcal" to bidirectionalResult.netEnergyBalanceKcal,
        "mealsCount" to mealsCount,
        "proteinG" to bidirectionalResult.nutrientPush.totalProteinG.toInt(),
        "carbsG" to bidirectionalResult.nutrientPush.totalCarbsG.toInt(),
        "fatG" to bidirectionalResult.nutrientPush.totalFatG.toInt(),
        "sodiumMg" to bidirectionalResult.nutrientPush.totalSodiumMg,
        "syncSource" to "Health Connect SDK Bidirectional Sync & Cloud"
    )

    fun applyMealEstimateToForm(
        current: AiSnapFormState,
        est: MealPhotoEstimate,
        statusMessage: String,
        overrideTitle: String? = null
    ): AiSnapFormState {
        val calc = est.calculatedMacros
        val resolvedTitle = overrideTitle?.trim()?.takeIf { it.isNotBlank() } ?: est.mealName
        return current.copy(
            isAnalyzing = false,
            category = CategoryType.NUTRITION,
            entryDate = est.dateIso,
            title = resolvedTitle,
            lastAnalyzedTitle = resolvedTitle,
            calories = est.calories.toString(),
            protein = est.proteinG.toString(),
            carbs = est.carbsG.toString(),
            fat = est.fatG.toString(),
            sodium = est.sodiumMg.toString(),
            sugar = est.sugarG.toString(),
            fiber = est.fiberG.toString(),
            mealType = est.mealType,
            portionGrams = est.portionSizeGrams.toString(),
            confidencePct = est.confidenceScorePct,
            macroQualityGrade = calc.macroQualityGrade,
            detectedIngredients = est.detectedIngredients,
            itemizedMacros = est.itemizedMacros,
            coachRecommendation = est.coachRecommendation,
            notes = est.coachRecommendation,
            statusMessage = statusMessage
        )
    }

    fun applyHealthImageToForm(
        current: AiSnapFormState,
        data: AiExtractedHealthData
    ): AiSnapFormState {
        fun fmtNum(v: Double): String = if (v > 0.0) v.toString() else ""
        fun fmtInt(v: Int): String = if (v > 0) v.toString() else ""
        val calc = if (data.category == CategoryType.NUTRITION) {
            GeminiService.calculateMacronutrientMetrics(
                proteinG = data.proteinG,
                carbsG = data.carbsG,
                fatG = data.fatG,
                fiberG = data.fiberG,
                sodiumMg = data.sodiumMg,
                declaredCalories = data.calories
            )
        } else null
        val modelLabel = if (data.modelUsed.isNotBlank()) GeminiService.resolveModelLabel(data.modelUsed) else "Gemini AI"
        return current.copy(
            isAnalyzing = false,
            category = data.category,
            entryDate = data.dateIso,
            title = data.title,
            lastAnalyzedTitle = data.title,
            calories = data.calories.toString(),
            protein = data.proteinG.toString(),
            carbs = data.carbsG.toString(),
            fat = data.fatG.toString(),
            sodium = data.sodiumMg.toString(),
            sugar = data.sugarG.toString(),
            fiber = data.fiberG.toString(),
            mealType = data.mealType,
            portionGrams = data.portionSizeGrams.toString(),
            confidencePct = data.confidenceScorePct,
            macroQualityGrade = calc?.macroQualityGrade ?: current.macroQualityGrade,
            detectedIngredients = data.detectedIngredients,
            itemizedMacros = if (data.category == CategoryType.NUTRITION) data.itemizedMacros else emptyList(),
            coachRecommendation = data.coachRecommendation,
            workoutType = data.workoutType,
            distanceKm = fmtNum(data.distanceKm),
            durationMin = fmtInt(data.durationMin),
            activeBurnKcal = fmtInt(data.activeBurnKcal),
            avgHr = fmtInt(data.avgHr),
            elevationDPlus = fmtInt(data.elevationDPlus),
            cadence = fmtInt(data.cadence),
            gctMs = fmtInt(data.gctMs),
            sourceDevice = if (data.category == CategoryType.BODYCOMP) {
                data.sourceDevice.ifBlank { "Smart Scale" }
            } else data.sourceDevice,
            weightKg = fmtNum(data.weightKg),
            bodyFatPct = fmtNum(data.bodyFatPct),
            smmKg = fmtNum(data.smmKg),
            waterPct = fmtNum(data.waterPct),
            aptCm = fmtNum(data.aptCm),
            visceralFat = fmtInt(data.visceralFat),
            sleepDurationHours = fmtNum(data.sleepDurationHours),
            sleepScore = fmtInt(data.sleepScore),
            deepSleepPct = fmtInt(data.deepSleepPct),
            avgSleepHr = fmtInt(data.avgSleepHr),
            sleepHrvMs = fmtInt(data.avgSleepHrvMs),
            notes = data.notes,
            statusMessage = "✅ แยกหมวดเป็น ${data.category.displayName} ด้วย $modelLabel"
        )
    }

    fun recalculateAiFormMacros(current: AiSnapFormState): AiSnapFormState {
        val calc = GeminiService.calculateMacronutrientMetrics(
            proteinG = current.protein.toDoubleOrNull() ?: 0.0,
            carbsG = current.carbs.toDoubleOrNull() ?: 0.0,
            fatG = current.fat.toDoubleOrNull() ?: 0.0,
            fiberG = current.fiber.toDoubleOrNull() ?: 0.0,
            sodiumMg = current.sodium.toIntOrNull() ?: 0
        )
        return current.copy(
            calories = calc.totalKcalFromMacros.toString(),
            macroQualityGrade = calc.macroQualityGrade,
            statusMessage = "🔄 คำนวณพลังงานจากแมโครอัตโนมัติ (4P + 4C + 9F) = ${calc.totalKcalFromMacros} kcal"
        )
    }

    // ---- Workout Curve Intelligence (hh.curve.v1): thin delegators to the pure domain/curve modules ----

    fun parseActivityFile(
        bytes: ByteArray?,
        fileName: String,
        source: com.example.data.health.ActivitySource? = null,
        driveFileId: String? = null,
        driveModifiedTime: String? = null
    ): com.example.data.health.ActivityParseResult =
        com.example.domain.curve.ActivityFileParser.parse(bytes, fileName, source, driveFileId, driveModifiedTime)

    fun buildCurveSummary(session: com.example.data.health.NormalizedSession): com.example.data.health.CurveSummary =
        com.example.domain.curve.CurveFeatureEngine.build(session)

    fun downsampleCurveForChart(
        session: com.example.data.health.NormalizedSession,
        maxPoints: Int = com.example.domain.curve.CURVE_CONSTANTS.CHART_MAX_POINTS_ANDROID
    ): List<com.example.data.health.ChartPoint> =
        com.example.domain.curve.CurveFeatureEngine.downsampleForChart(session, maxPoints)

    fun serializeCurveSummary(summary: com.example.data.health.CurveSummary): String =
        com.example.domain.curve.CurveSummaryJson.toJson(summary)

    fun buildOfflineCurveCritique(
        summary: com.example.data.health.CurveSummary,
        language: AppLanguage = AppLanguage.TH
    ): com.example.data.health.CurveCritique =
        com.example.domain.curve.CurveHeuristicCoach.critique(summary, language)
}
