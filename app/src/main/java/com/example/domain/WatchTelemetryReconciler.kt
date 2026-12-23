package com.example.domain

import com.example.data.local.BodyCompEntity
import com.example.data.local.SleepEntity
import com.example.data.local.WorkoutEntity
import com.example.util.DateNormalizer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

enum class ReconciliationStatus {
    MATCH,
    CONFLICT,
    NEW_ONLY,
}

enum class ReconciliationMergeStrategy(val labelTh: String, val labelEn: String) {
    SMART_MERGE("รวมค่า (แนะนำ)", "Smart merge"),
    PREFER_INCOMING("ใช้จากรูปใหม่", "Use image"),
    PREFER_EXISTING("ใช้ข้อมูลเดิม", "Use existing"),
}

data class MetricDiff(
    val labelTh: String,
    val incomingDisplay: String,
    val existingDisplay: String,
    val isConflict: Boolean,
)

data class TelemetryReconciliationReport(
    val status: ReconciliationStatus,
    val sourceLabelTh: String,
    val summaryTh: String,
    val diffs: List<MetricDiff>,
    val existingWorkout: WorkoutEntity? = null,
    val existingBodyComp: BodyCompEntity? = null,
    val existingSleep: SleepEntity? = null,
)

/**
 * Pure Kotlin cross-source reconciler comparing incoming Watch/Scale AI screenshots
 * (or Health Connect pulls) against existing Room / Health Sync records.
 * Keeps `hh.curve.v1` untouched and requires zero Android SDK imports.
 */
object WatchTelemetryReconciler {

    private fun fmt1(v: Double): String = String.format(Locale.US, "%.1f", v)

    private fun normalizeType(raw: String): String =
        raw.trim().lowercase().replace(Regex("\\s+"), " ")

    internal fun areWorkoutTypesCompatible(a: String, b: String): Boolean {
        val na = normalizeType(a)
        val nb = normalizeType(b)
        if (na.isBlank() || nb.isBlank()) return true
        if (na == nb || na.contains(nb) || nb.contains(na)) return true
        val runWords = listOf("run", "trail", "jog", "วิ่ง", "เทรล")
        val walkWords = listOf("walk", "hike", "เดิน", "เขา")
        val cycleWords = listOf("bike", "cycl", "ride", "จักรยาน", "ปั่น")
        val strengthWords = listOf("strength", "gym", "weight", "เวท")
        val swimWords = listOf("swim", "ว่าย")
        val yogaWords = listOf("yoga", "pilates", "โยคะ", "พิลาทิส")
        fun group(s: String): String = when {
            runWords.any { s.contains(it) } -> "run"
            walkWords.any { s.contains(it) } -> "walk"
            cycleWords.any { s.contains(it) } -> "cycle"
            strengthWords.any { s.contains(it) } -> "strength"
            swimWords.any { s.contains(it) } -> "swim"
            yogaWords.any { s.contains(it) } -> "yoga"
            else -> s
        }
        return group(na) == group(nb)
    }

    internal fun areWorkoutMetricsClose(
        distA: Double,
        durA: Int,
        distB: Double,
        durB: Int,
    ): Boolean {
        val bothDist = distA > 0.0 && distB > 0.0
        val bothDur = durA > 0 && durB > 0
        if (bothDist && abs(distA - distB) > 0.5) return false
        if (bothDur && abs(durA - durB) > 10) return false
        return true
    }

    private fun isGenericHealthConnectSource(source: String): Boolean {
        val s = normalizeType(source)
        return s.isBlank() || s == "health connect" || s == "smart scale" || s == "ai logged workout"
    }

    fun findMatchingWorkout(
        incoming: WorkoutEntity,
        existingList: List<WorkoutEntity>,
    ): WorkoutEntity? {
        val targetDate = DateNormalizer.normalizeToIsoDate(incoming.date).ifBlank { incoming.date.trim() }
        val sameDay = existingList.filter {
            DateNormalizer.normalizeToIsoDate(it.date).ifBlank { it.date.trim() } == targetDate
        }
        if (sameDay.isEmpty()) return null
        val compatible = sameDay.filter { existing ->
            areWorkoutTypesCompatible(existing.type, incoming.type) &&
                areWorkoutMetricsClose(existing.distanceKm, existing.durationMin, incoming.distanceKm, incoming.durationMin)
        }
        if (compatible.isEmpty()) return null
        return compatible.minByOrNull { existing ->
            val distPenalty = if (incoming.distanceKm > 0 && existing.distanceKm > 0) {
                abs(existing.distanceKm - incoming.distanceKm) * 10.0
            } else 0.0
            val durPenalty = if (incoming.durationMin > 0 && existing.durationMin > 0) {
                abs(existing.durationMin - incoming.durationMin).toDouble()
            } else 0.0
            distPenalty + durPenalty
        }
    }

    fun findMatchingBodyComp(
        incoming: BodyCompEntity,
        existingList: List<BodyCompEntity>,
    ): BodyCompEntity? {
        val targetDate = DateNormalizer.normalizeToIsoDate(incoming.date).ifBlank { incoming.date.trim() }
        val sameDay = existingList.filter {
            DateNormalizer.normalizeToIsoDate(it.date).ifBlank { it.date.trim() } == targetDate
        }
        if (sameDay.isEmpty()) return null
        val normSrc = normalizeType(incoming.sourceDevice)
        return sameDay.firstOrNull { normalizeType(it.sourceDevice) == normSrc }
            ?: sameDay.firstOrNull()
    }

    fun findMatchingSleep(
        incoming: SleepEntity,
        existingList: List<SleepEntity>,
    ): SleepEntity? {
        val targetDate = DateNormalizer.normalizeToIsoDate(incoming.date).ifBlank { incoming.date.trim() }
        return existingList.firstOrNull {
            DateNormalizer.normalizeToIsoDate(it.date).ifBlank { it.date.trim() } == targetDate
        }
    }

    fun reconcileWorkout(
        incoming: WorkoutEntity,
        existingList: List<WorkoutEntity>,
    ): TelemetryReconciliationReport {
        val existing = findMatchingWorkout(incoming, existingList)
            ?: return TelemetryReconciliationReport(
                status = ReconciliationStatus.NEW_ONLY,
                sourceLabelTh = "รายการใหม่",
                summaryTh = "ยังไม่พบข้อมูลออกกำลังกายวันที่ ${incoming.date} ในเครื่อง บันทึกเป็นรายการใหม่ได้เลย",
                diffs = emptyList(),
            )

        val diffs = buildList {
            if (incoming.distanceKm > 0.0 && existing.distanceKm > 0.0) {
                val conflict = abs(incoming.distanceKm - existing.distanceKm) > 0.3
                add(MetricDiff("ระยะทาง", "${fmt1(incoming.distanceKm)} กม.", "${fmt1(existing.distanceKm)} กม.", conflict))
            }
            if (incoming.durationMin > 0 && existing.durationMin > 0) {
                val conflict = abs(incoming.durationMin - existing.durationMin) > 5
                add(MetricDiff("เวลา", "${incoming.durationMin} นาที", "${existing.durationMin} นาที", conflict))
            }
            if (incoming.activeBurnKcal > 0 && existing.activeBurnKcal > 0) {
                val maxCal = maxOf(incoming.activeBurnKcal, existing.activeBurnKcal).coerceAtLeast(1)
                val conflict = abs(incoming.activeBurnKcal - existing.activeBurnKcal) > (maxCal * 0.12)
                add(MetricDiff("แคลอรี่เผาผลาญ", "${incoming.activeBurnKcal} kcal", "${existing.activeBurnKcal} kcal", conflict))
            }
            if (incoming.avgHr > 0 && existing.avgHr > 0) {
                val conflict = abs(incoming.avgHr - existing.avgHr) > 6
                add(MetricDiff("HR เฉลี่ย", "${incoming.avgHr} bpm", "${existing.avgHr} bpm", conflict))
            }
            if (incoming.elevationDPlus > 0 && existing.elevationDPlus > 0) {
                val conflict = abs(incoming.elevationDPlus - existing.elevationDPlus) > 30
                add(MetricDiff("ความชันสะสม", "+${incoming.elevationDPlus} ม.", "+${existing.elevationDPlus} ม.", conflict))
            }
        }
        val hasConflict = diffs.any { it.isConflict }
        return TelemetryReconciliationReport(
            status = if (hasConflict) ReconciliationStatus.CONFLICT else ReconciliationStatus.MATCH,
            sourceLabelTh = existing.title.ifBlank { existing.type },
            summaryTh = if (hasConflict) {
                "พบข้อมูลออกกำลังกายวันเดียวกันที่มีค่าต่างกัน เลือกวิธีรวมข้อมูลก่อนบันทึก"
            } else {
                "ตรงกับข้อมูลเดิมวันเดียวกัน — ระบบจะรวมค่าให้สมบูรณ์โดยไม่บันทึกซ้ำ"
            },
            diffs = diffs,
            existingWorkout = existing,
        )
    }

    fun reconcileBodyComp(
        incoming: BodyCompEntity,
        existingList: List<BodyCompEntity>,
    ): TelemetryReconciliationReport {
        val existing = findMatchingBodyComp(incoming, existingList)
            ?: return TelemetryReconciliationReport(
                status = ReconciliationStatus.NEW_ONLY,
                sourceLabelTh = "รายการใหม่",
                summaryTh = "ยังไม่พบค่าน้ำหนักและร่างกายวันที่ ${incoming.date} บันทึกเป็นรายการใหม่ได้เลย",
                diffs = emptyList(),
            )

        val diffs = buildList {
            if (incoming.weightKg > 0.0 && existing.weightKg > 0.0) {
                val conflict = abs(incoming.weightKg - existing.weightKg) > 0.25
                add(MetricDiff("น้ำหนัก", "${fmt1(incoming.weightKg)} กก.", "${fmt1(existing.weightKg)} กก.", conflict))
            }
            if (incoming.bodyFatPct > 0.0 && existing.bodyFatPct > 0.0) {
                val conflict = abs(incoming.bodyFatPct - existing.bodyFatPct) > 0.8
                add(MetricDiff("ไขมันร่างกาย", "${fmt1(incoming.bodyFatPct)}%", "${fmt1(existing.bodyFatPct)}%", conflict))
            }
            if (incoming.smmKg > 0.0 && existing.smmKg > 0.0) {
                val conflict = abs(incoming.smmKg - existing.smmKg) > 0.5
                add(MetricDiff("มวลกล้ามเนื้อ", "${fmt1(incoming.smmKg)} กก.", "${fmt1(existing.smmKg)} กก.", conflict))
            }
            if (incoming.waterPct > 0.0 && existing.waterPct > 0.0) {
                val conflict = abs(incoming.waterPct - existing.waterPct) > 1.5
                add(MetricDiff("น้ำในร่างกาย", "${fmt1(incoming.waterPct)}%", "${fmt1(existing.waterPct)}%", conflict))
            }
        }
        val hasConflict = diffs.any { it.isConflict }
        return TelemetryReconciliationReport(
            status = if (hasConflict) ReconciliationStatus.CONFLICT else ReconciliationStatus.MATCH,
            sourceLabelTh = existing.sourceDevice.ifBlank { "ข้อมูลในแอป" },
            summaryTh = if (hasConflict) {
                "มีข้อมูลร่างกายวันนี้จาก ${existing.sourceDevice.ifBlank { "ข้อมูลเดิม" }} อยู่แล้ว แต่ค่าไม่ตรงกัน เลือกอันที่ต้องการใช้"
            } else {
                "ตรงกับข้อมูลเดิมวันเดียวกัน — ระบบจะรวมค่าละเอียดเพิ่มให้โดยไม่บันทึกซ้ำ"
            },
            diffs = diffs,
            existingBodyComp = existing,
        )
    }

    fun reconcileSleep(
        incoming: SleepEntity,
        existingList: List<SleepEntity>,
    ): TelemetryReconciliationReport {
        val existing = findMatchingSleep(incoming, existingList)
            ?: return TelemetryReconciliationReport(
                status = ReconciliationStatus.NEW_ONLY,
                sourceLabelTh = "รายการใหม่",
                summaryTh = "ยังไม่พบข้อมูลการนอนวันที่ ${incoming.date} บันทึกเป็นรายการใหม่ได้เลย",
                diffs = emptyList(),
            )

        val diffs = buildList {
            if (incoming.durationHours > 0.0 && existing.durationHours > 0.0) {
                val conflict = abs(incoming.durationHours - existing.durationHours) > 0.25
                add(MetricDiff("ชั่วโมงนอน", "${fmt1(incoming.durationHours)} ชม.", "${fmt1(existing.durationHours)} ชม.", conflict))
            }
            if (incoming.sleepScore > 0 && existing.sleepScore > 0) {
                val conflict = abs(incoming.sleepScore - existing.sleepScore) > 5
                add(MetricDiff("คะแนนการนอน", "${incoming.sleepScore}", "${existing.sleepScore}", conflict))
            }
            if (incoming.deepSleepPct > 0 && existing.deepSleepPct > 0) {
                val conflict = abs(incoming.deepSleepPct - existing.deepSleepPct) > 5
                add(MetricDiff("หลับลึก", "${incoming.deepSleepPct}%", "${existing.deepSleepPct}%", conflict))
            }
            if (incoming.avgHr > 0 && existing.avgHr > 0) {
                val conflict = abs(incoming.avgHr - existing.avgHr) > 5
                add(MetricDiff("HR ขณะนอน", "${incoming.avgHr} bpm", "${existing.avgHr} bpm", conflict))
            }
            if (incoming.avgHrvMs > 0 && existing.avgHrvMs > 0) {
                val conflict = abs(incoming.avgHrvMs - existing.avgHrvMs) > 8
                add(MetricDiff("HRV", "${incoming.avgHrvMs} ms", "${existing.avgHrvMs} ms", conflict))
            }
        }
        val hasConflict = diffs.any { it.isConflict }
        return TelemetryReconciliationReport(
            status = if (hasConflict) ReconciliationStatus.CONFLICT else ReconciliationStatus.MATCH,
            sourceLabelTh = "บันทึกการนอนเดิม",
            summaryTh = if (hasConflict) {
                "พบข้อมูลการนอนคืนเดียวกันที่มีค่าต่างกัน เลือกวิธีรวมข้อมูลก่อนบันทึก"
            } else {
                "ตรงกับข้อมูลการนอนเดิม — ระบบจะเติมค่าที่ขาดให้ครบในรายการเดียว"
            },
            diffs = diffs,
            existingSleep = existing,
        )
    }

    private fun pickInt(
        inc: Int,
        ext: Int,
        strategy: ReconciliationMergeStrategy,
        preferExistingOnSmartMerge: Boolean = false
    ): Int = when (strategy) {
        ReconciliationMergeStrategy.PREFER_INCOMING -> if (inc > 0) inc else ext
        ReconciliationMergeStrategy.PREFER_EXISTING -> if (ext > 0) ext else inc
        ReconciliationMergeStrategy.SMART_MERGE -> when {
            preferExistingOnSmartMerge && ext > 0 -> ext
            inc > 0 -> inc
            else -> ext
        }
    }

    private fun pickDouble(
        inc: Double,
        ext: Double,
        strategy: ReconciliationMergeStrategy,
        preferExistingOnSmartMerge: Boolean = false
    ): Double = when (strategy) {
        ReconciliationMergeStrategy.PREFER_INCOMING -> if (inc > 0.0) inc else ext
        ReconciliationMergeStrategy.PREFER_EXISTING -> if (ext > 0.0) ext else inc
        ReconciliationMergeStrategy.SMART_MERGE -> when {
            preferExistingOnSmartMerge && ext > 0.0 -> ext
            inc > 0.0 -> inc
            else -> ext
        }
    }

    private fun pickString(
        inc: String,
        ext: String,
        strategy: ReconciliationMergeStrategy,
        preferExistingOnSmartMerge: Boolean = false
    ): String = when (strategy) {
        ReconciliationMergeStrategy.PREFER_INCOMING -> inc.trim().ifBlank { ext.trim() }
        ReconciliationMergeStrategy.PREFER_EXISTING -> ext.trim().ifBlank { inc.trim() }
        ReconciliationMergeStrategy.SMART_MERGE -> when {
            preferExistingOnSmartMerge && ext.trim().isNotBlank() -> ext.trim()
            inc.trim().isNotBlank() -> inc.trim()
            else -> ext.trim()
        }
    }

    private fun workoutDetailScore(w: WorkoutEntity): Int =
        listOf(w.distanceKm > 0.0, w.durationMin > 0, w.activeBurnKcal > 0, w.avgHr > 0,
            w.elevationDPlus > 0, w.cadence > 0, w.gctMs > 0).count { it }

    private fun bodyCompDetailScore(b: BodyCompEntity): Int =
        listOf(b.weightKg > 0.0, b.bodyFatPct > 0.0, b.smmKg > 0.0, b.waterPct > 0.0,
            b.aptCm > 0.0, b.visceralFat > 0).count { it } +
            (if (!isGenericHealthConnectSource(b.sourceDevice)) 2 else 0)

    private fun sleepDetailScore(s: SleepEntity): Int =
        listOf(s.durationHours > 0.0, s.sleepScore > 0, s.deepSleepPct > 0, s.avgHr > 0, s.avgHrvMs > 0).count { it }

    fun mergeWorkout(
        incoming: WorkoutEntity,
        existing: WorkoutEntity?,
        strategy: ReconciliationMergeStrategy = ReconciliationMergeStrategy.SMART_MERGE,
    ): WorkoutEntity {
        if (existing == null) return incoming
        val keepExistingRich = strategy == ReconciliationMergeStrategy.SMART_MERGE &&
            workoutDetailScore(existing) > workoutDetailScore(incoming)
        return existing.copy(
            date = DateNormalizer.normalizeToIsoDate(incoming.date).ifBlank { existing.date },
            type = pickString(incoming.type, existing.type, strategy, keepExistingRich),
            title = pickString(incoming.title, existing.title, strategy, keepExistingRich),
            distanceKm = pickDouble(incoming.distanceKm, existing.distanceKm, strategy, keepExistingRich),
            durationMin = pickInt(incoming.durationMin, existing.durationMin, strategy, keepExistingRich),
            activeBurnKcal = pickInt(incoming.activeBurnKcal, existing.activeBurnKcal, strategy, keepExistingRich),
            avgHr = pickInt(incoming.avgHr, existing.avgHr, strategy, keepExistingRich),
            elevationDPlus = pickInt(incoming.elevationDPlus, existing.elevationDPlus, strategy, keepExistingRich),
            cadence = pickInt(incoming.cadence, existing.cadence, strategy, keepExistingRich),
            gctMs = pickInt(incoming.gctMs, existing.gctMs, strategy, keepExistingRich),
            isSynced = false,
        )
    }

    fun mergeBodyComp(
        incoming: BodyCompEntity,
        existing: BodyCompEntity?,
        strategy: ReconciliationMergeStrategy = ReconciliationMergeStrategy.SMART_MERGE,
    ): BodyCompEntity {
        if (existing == null) return incoming
        val keepExistingRich = strategy == ReconciliationMergeStrategy.SMART_MERGE &&
            (bodyCompDetailScore(existing) > bodyCompDetailScore(incoming) ||
                (!isGenericHealthConnectSource(existing.sourceDevice) && isGenericHealthConnectSource(incoming.sourceDevice)))
        return existing.copy(
            date = DateNormalizer.normalizeToIsoDate(incoming.date).ifBlank { existing.date },
            sourceDevice = pickString(incoming.sourceDevice, existing.sourceDevice, strategy, keepExistingRich),
            weightKg = pickDouble(incoming.weightKg, existing.weightKg, strategy, keepExistingRich),
            bodyFatPct = pickDouble(incoming.bodyFatPct, existing.bodyFatPct, strategy, keepExistingRich),
            smmKg = pickDouble(incoming.smmKg, existing.smmKg, strategy, keepExistingRich),
            waterPct = pickDouble(incoming.waterPct, existing.waterPct, strategy, keepExistingRich),
            aptCm = pickDouble(incoming.aptCm, existing.aptCm, strategy, keepExistingRich),
            visceralFat = pickInt(incoming.visceralFat, existing.visceralFat, strategy, keepExistingRich),
            isSynced = false,
        )
    }

    fun mergeSleep(
        incoming: SleepEntity,
        existing: SleepEntity?,
        strategy: ReconciliationMergeStrategy = ReconciliationMergeStrategy.SMART_MERGE,
    ): SleepEntity {
        if (existing == null) return incoming.copy(
            sleepScore = incoming.sleepScore.coerceIn(0, 100),
            deepSleepPct = incoming.deepSleepPct.coerceIn(0, 100),
        )
        val keepExistingRich = strategy == ReconciliationMergeStrategy.SMART_MERGE &&
            sleepDetailScore(existing) > sleepDetailScore(incoming)
        return existing.copy(
            date = DateNormalizer.normalizeToIsoDate(incoming.date).ifBlank { existing.date },
            durationHours = ((pickDouble(incoming.durationHours, existing.durationHours, strategy, keepExistingRich)) * 100.0).roundToInt() / 100.0,
            sleepScore = pickInt(incoming.sleepScore, existing.sleepScore, strategy, keepExistingRich).coerceIn(0, 100),
            deepSleepPct = pickInt(incoming.deepSleepPct, existing.deepSleepPct, strategy, keepExistingRich).coerceIn(0, 100),
            avgHr = pickInt(incoming.avgHr, existing.avgHr, strategy, keepExistingRich),
            avgHrvMs = pickInt(incoming.avgHrvMs, existing.avgHrvMs, strategy, keepExistingRich),
            isSynced = false,
        )
    }

    fun findStrictMatchingBodyComp(
        incoming: BodyCompEntity,
        existingList: List<BodyCompEntity>,
    ): BodyCompEntity? {
        val targetDate = DateNormalizer.normalizeToIsoDate(incoming.date).ifBlank { incoming.date.trim() }
        val normSrc = normalizeType(incoming.sourceDevice)
        if (normSrc.isBlank()) return null
        return existingList.firstOrNull {
            DateNormalizer.normalizeToIsoDate(it.date).ifBlank { it.date.trim() } == targetDate &&
                normalizeType(it.sourceDevice) == normSrc
        }
    }

    fun isWorkoutCoveredBy(local: WorkoutEntity, sheetRow: WorkoutEntity): Boolean =
        (local.distanceKm <= 0.0 || sheetRow.distanceKm > 0.0) &&
            (local.durationMin <= 0 || sheetRow.durationMin > 0) &&
            (local.activeBurnKcal <= 0 || sheetRow.activeBurnKcal > 0) &&
            (local.avgHr <= 0 || sheetRow.avgHr > 0) &&
            (local.elevationDPlus <= 0 || sheetRow.elevationDPlus > 0) &&
            (local.cadence <= 0 || sheetRow.cadence > 0) &&
            (local.gctMs <= 0 || sheetRow.gctMs > 0)

    fun isBodyCompCoveredBy(local: BodyCompEntity, sheetRow: BodyCompEntity): Boolean =
        (local.weightKg <= 0.0 || sheetRow.weightKg > 0.0) &&
            (local.bodyFatPct <= 0.0 || sheetRow.bodyFatPct > 0.0) &&
            (local.smmKg <= 0.0 || sheetRow.smmKg > 0.0) &&
            (local.waterPct <= 0.0 || sheetRow.waterPct > 0.0) &&
            (local.aptCm <= 0.0 || sheetRow.aptCm > 0.0) &&
            (local.visceralFat <= 0 || sheetRow.visceralFat > 0)

    fun isSleepCoveredBy(local: SleepEntity, sheetRow: SleepEntity): Boolean =
        (local.durationHours <= 0.0 || sheetRow.durationHours > 0.0) &&
            (local.sleepScore <= 0 || sheetRow.sleepScore > 0) &&
            (local.deepSleepPct <= 0 || sheetRow.deepSleepPct > 0) &&
            (local.avgHr <= 0 || sheetRow.avgHr > 0) &&
            (local.avgHrvMs <= 0 || sheetRow.avgHrvMs > 0)

    fun isSameWorkoutData(a: WorkoutEntity, b: WorkoutEntity): Boolean =
        DateNormalizer.normalizeToIsoDate(a.date) == DateNormalizer.normalizeToIsoDate(b.date) &&
            a.type == b.type && a.title == b.title &&
            abs(a.distanceKm - b.distanceKm) < 0.01 &&
            a.durationMin == b.durationMin && a.activeBurnKcal == b.activeBurnKcal &&
            a.avgHr == b.avgHr && a.elevationDPlus == b.elevationDPlus &&
            a.cadence == b.cadence && a.gctMs == b.gctMs

    fun isSameBodyCompData(a: BodyCompEntity, b: BodyCompEntity): Boolean =
        DateNormalizer.normalizeToIsoDate(a.date) == DateNormalizer.normalizeToIsoDate(b.date) &&
            a.sourceDevice == b.sourceDevice &&
            abs(a.weightKg - b.weightKg) < 0.01 &&
            abs(a.bodyFatPct - b.bodyFatPct) < 0.01 &&
            abs(a.smmKg - b.smmKg) < 0.01 &&
            abs(a.waterPct - b.waterPct) < 0.01 &&
            abs(a.aptCm - b.aptCm) < 0.01 &&
            a.visceralFat == b.visceralFat

    fun isSameSleepData(a: SleepEntity, b: SleepEntity): Boolean =
        DateNormalizer.normalizeToIsoDate(a.date) == DateNormalizer.normalizeToIsoDate(b.date) &&
            abs(a.durationHours - b.durationHours) < 0.01 &&
            a.sleepScore == b.sleepScore && a.deepSleepPct == b.deepSleepPct &&
            a.avgHr == b.avgHr && a.avgHrvMs == b.avgHrvMs

    /**
     * When auto-pulling from Health Connect, enrich missing metrics WITHOUT overwriting
     * richer Watch/Scale screenshot metrics (sleepScore, aptCm, smmKg, visceralFat, cadence, gctMs).
     */
    fun mergeHealthConnectWorkout(hc: WorkoutEntity, existing: WorkoutEntity?): WorkoutEntity =
        mergeWorkout(incoming = hc, existing = existing, strategy = ReconciliationMergeStrategy.PREFER_EXISTING)

    fun mergeHealthConnectBodyComp(hc: BodyCompEntity, existing: BodyCompEntity?): BodyCompEntity =
        mergeBodyComp(incoming = hc, existing = existing, strategy = ReconciliationMergeStrategy.PREFER_EXISTING)

    fun mergeHealthConnectSleep(hc: SleepEntity, existing: SleepEntity?): SleepEntity =
        mergeSleep(incoming = hc, existing = existing, strategy = ReconciliationMergeStrategy.PREFER_EXISTING)
}
