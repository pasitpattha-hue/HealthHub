package com.example.domain.curve

import com.example.data.health.CurveSummary
import com.example.data.local.BodyCompEntity
import com.example.data.local.MealEntity
import com.example.data.local.SleepEntity
import com.example.data.local.WorkoutEntity
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.roundToInt

enum class CompanionCsvMetricKind(val wire: String) {
    HR("hr"),
    STEPS("steps"),
    SPO2("spo2"),
    STRESS("stress"),
    CALORIES("calories"),
    SLEEP("sleep"),
    WEIGHT("weight"),
    ACTIVITY("activity")
}

data class DriveCompanionCsvFile(
    val id: String,
    val name: String,
    val sizeBytes: Long?,
    val modifiedTime: String,
    val metricKind: CompanionCsvMetricKind
)

data class CompanionCsvContent(
    val fileName: String,
    val metricKind: CompanionCsvMetricKind,
    val text: String
)

data class DriveCompanionMetrics(
    val windowAvgHr: Int? = null,
    val windowMaxHr: Int? = null,
    val windowMinHr: Int? = null,
    val windowSteps: Int? = null,
    val dailyTotalSteps: Int? = null,
    val windowAvgSpo2: Double? = null,
    val windowMinSpo2: Double? = null,
    val windowAvgStress: Int? = null,
    val windowCaloriesKcal: Int? = null,
    val sources: List<String> = emptyList()
)

data class MatchedSheetWorkoutSummary(
    val type: String,
    val calories: Int,
    val avgHr: Int = 0,
    val cadence: Int = 0,
    val gctMs: Int = 0
)

data class ConcurrentSleepSummary(
    val durationHours: Double,
    val score: Int,
    val avgHrvMs: Int,
    val avgHr: Int,
    val deepSleepPct: Int
)

data class ConcurrentNutritionSummary(
    val intakeKcal: Int,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
    val sodiumMg: Int,
    val mealsCount: Int
)

data class ConcurrentBodyCompSummary(
    val weightKg: Double,
    val bodyFatPct: Double,
    val smmKg: Double
)

data class ConcurrentMetricsContext(
    val activityCategory: ActivityCategory,
    val dateIso: String,
    val matchedSheetWorkout: MatchedSheetWorkoutSummary? = null,
    val sameDaySleep: ConcurrentSleepSummary? = null,
    val sameDayNutrition: ConcurrentNutritionSummary? = null,
    val latestBodyComp: ConcurrentBodyCompSummary? = null,
    val driveCompanion: DriveCompanionMetrics? = null
)

/**
 * Discovers, parses, and merges concurrent Health Sync Drive CSV exports and Room telemetry
 * overlapping the same date/time window as a workout or daily walk.
 * Keeps `hh.curve.v1` JSON untouched.
 */
object HealthSyncCompanionMetrics {

    private val BANGKOK: ZoneId = ZoneId.of("Asia/Bangkok")
    private const val WINDOW_PAD_MS = 15L * 60L * 1000L

    fun classifyCompanionCsvKind(name: String): CompanionCsvMetricKind? {
        val n = name.trim().lowercase()
        if (!n.endsWith(".csv")) return null
        return when {
            Regex("heart|hr_|bpm|pulse").containsMatchIn(n) -> CompanionCsvMetricKind.HR
            n.contains("step") -> CompanionCsvMetricKind.STEPS
            n.contains("oxygen") || n.contains("spo2") -> CompanionCsvMetricKind.SPO2
            n.contains("stress") -> CompanionCsvMetricKind.STRESS
            n.contains("calor") || n.contains("energy") -> CompanionCsvMetricKind.CALORIES
            n.contains("sleep") -> CompanionCsvMetricKind.SLEEP
            n.contains("weight") || n.contains("body") -> CompanionCsvMetricKind.WEIGHT
            n.contains("activit") || n.contains("workout") || n.contains("health sync") -> CompanionCsvMetricKind.ACTIVITY
            else -> null
        }
    }

    private fun splitCsvLine(line: String, delimiter: Char): List<String> {
        val out = mutableListOf<String>()
        val sb = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                        sb.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                ch == delimiter && !inQuotes -> {
                    out.add(sb.toString().trim())
                    sb.setLength(0)
                }
                else -> sb.append(ch)
            }
            i++
        }
        out.add(sb.toString().trim())
        return out
    }

    private fun parseFlexibleTimestamp(raw: String): Pair<Long, String>? {
        val t = raw.trim()
        if (t.isEmpty()) return null
        if (Regex("^\\d{10,13}$").matches(t)) {
            val n = t.toLongOrNull() ?: return null
            val ms = if (t.length == 10) n * 1000L else n
            val d = Instant.ofEpochMilli(ms).atZone(BANGKOK).toLocalDate().toString()
            return ms to d
        }
        Regex("^(\\d{4})[.\\-/](\\d{1,2})[.\\-/](\\d{1,2})(?:[ T](\\d{1,2}):(\\d{2})(?::(\\d{2}))?(Z|[+-]\\d{2}:?\\d{2})?)?")
            .find(t)?.let { m ->
                val tz = m.groupValues[7]
                if (tz.isNotBlank()) {
                    val inst = runCatching { Instant.parse(t) }.getOrNull()
                    if (inst != null) {
                        val d = inst.atZone(BANGKOK).toLocalDate().toString()
                        return inst.toEpochMilli() to d
                    }
                }
                val y = m.groupValues[1].toIntOrNull() ?: return null
                val mo = m.groupValues[2].toIntOrNull() ?: return null
                val da = m.groupValues[3].toIntOrNull() ?: return null
                val hh = m.groupValues[4].toIntOrNull() ?: 0
                val mm = m.groupValues[5].toIntOrNull() ?: 0
                val ss = m.groupValues[6].toIntOrNull() ?: 0
                val inst = runCatching {
                    LocalDateTime.of(y, mo, da, hh, mm, ss).atZone(BANGKOK).toInstant()
                }.getOrNull() ?: return null
                val d = "%04d-%02d-%02d".format(y, mo, da)
                return inst.toEpochMilli() to d
            }
        Regex("^(\\d{1,2})[.\\-/](\\d{1,2})[.\\-/](\\d{4})(?:[ T](\\d{1,2}):(\\d{2})(?::(\\d{2}))?)?")
            .find(t)?.let { m ->
                val da = m.groupValues[1].toIntOrNull() ?: return null
                val mo = m.groupValues[2].toIntOrNull() ?: return null
                var y = m.groupValues[3].toIntOrNull() ?: return null
                if (y > 2400) y -= 543
                val hh = m.groupValues[4].toIntOrNull() ?: 0
                val mm = m.groupValues[5].toIntOrNull() ?: 0
                val ss = m.groupValues[6].toIntOrNull() ?: 0
                val inst = runCatching {
                    LocalDateTime.of(y, mo, da, hh, mm, ss).atZone(BANGKOK).toInstant()
                }.getOrNull() ?: return null
                val d = "%04d-%02d-%02d".format(y, mo, da)
                return inst.toEpochMilli() to d
            }
        return null
    }

    private fun parseNum(raw: String?): Double? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.replace(",", "").replace(Regex("[^\\d.\\-]"), "").trim()
        return cleaned.toDoubleOrNull()?.takeIf { it.isFinite() }
    }

    private fun findCol(headers: List<String>, patterns: List<Regex>): Int {
        for (p in patterns) {
            val idx = headers.indexOfFirst { p.containsMatchIn(it) }
            if (idx >= 0) return idx
        }
        return -1
    }

    fun extractDriveCsvMetricsForWindow(
        csvFiles: List<CompanionCsvContent>,
        startMs: Long,
        endMs: Long,
        dateIso: String
    ): DriveCompanionMetrics? {
        if (csvFiles.isEmpty()) return null
        val winStart = startMs - WINDOW_PAD_MS
        val winEnd = endMs + WINDOW_PAD_MS

        val hrVals = mutableListOf<Double>()
        val spo2Vals = mutableListOf<Double>()
        val stressVals = mutableListOf<Double>()
        var winSteps = 0.0
        var hasWinSteps = false
        var dailySteps = 0.0
        var hasDailySteps = false
        var winCal = 0.0
        var hasWinCal = false
        val sources = linkedSetOf<String>()

        for (file in csvFiles) {
            val lines = file.text.removePrefix("\uFEFF")
                .lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toList()
            if (lines.size < 2) continue

            val first = lines[0]
            val delim = if (first.count { it == ';' } > first.count { it == ',' }) ';' else ','
            val headers = splitCsvLine(first, delim).map { it.lowercase() }
            val tsIdx = findCol(headers, listOf(Regex("^date.?time$"), Regex("timestamp"), Regex("^start"), Regex("^date$"), Regex("^time$")))
            if (tsIdx < 0) continue

            val hrIdx = findCol(headers, listOf(Regex("heart\\s*rate"), Regex("\\bbpm\\b"), Regex("\\bhr\\b"), Regex("pulse")))
            val stepsIdx = findCol(headers, listOf(Regex("step")))
            val spo2Idx = findCol(headers, listOf(Regex("spo2"), Regex("oxygen"), Regex("saturation")))
            val stressIdx = findCol(headers, listOf(Regex("stress")))
            val calIdx = findCol(headers, listOf(Regex("calor"), Regex("kcal"), Regex("energy")))

            var matched = false
            for (i in 1 until lines.size) {
                val cols = splitCsvLine(lines[i], delim)
                val (epochMs, rowDate) = parseFlexibleTimestamp(cols.getOrNull(tsIdx).orEmpty()) ?: continue
                val sameDay = rowDate == dateIso
                val inWindow = epochMs in winStart..winEnd

                if (sameDay && stepsIdx >= 0 && (file.metricKind == CompanionCsvMetricKind.STEPS || file.metricKind == CompanionCsvMetricKind.ACTIVITY)) {
                    val v = parseNum(cols.getOrNull(stepsIdx))
                    if (v != null && v >= 0.0 && v < 200_000.0) {
                        dailySteps += v
                        hasDailySteps = true
                        matched = true
                    }
                }
                if (!inWindow) continue

                if (hrIdx >= 0 && (file.metricKind == CompanionCsvMetricKind.HR || file.metricKind == CompanionCsvMetricKind.ACTIVITY)) {
                    val v = parseNum(cols.getOrNull(hrIdx))
                    if (v != null && v in 30.0..230.0) { hrVals.add(v); matched = true }
                }
                if (stepsIdx >= 0 && (file.metricKind == CompanionCsvMetricKind.STEPS || file.metricKind == CompanionCsvMetricKind.ACTIVITY)) {
                    val v = parseNum(cols.getOrNull(stepsIdx))
                    if (v != null && v >= 0.0 && v < 100_000.0) { winSteps += v; hasWinSteps = true; matched = true }
                }
                if (spo2Idx >= 0 && (file.metricKind == CompanionCsvMetricKind.SPO2 || file.metricKind == CompanionCsvMetricKind.ACTIVITY)) {
                    val v = parseNum(cols.getOrNull(spo2Idx))
                    if (v != null && v in 70.0..100.0) { spo2Vals.add(v); matched = true }
                }
                if (stressIdx >= 0 && (file.metricKind == CompanionCsvMetricKind.STRESS || file.metricKind == CompanionCsvMetricKind.ACTIVITY)) {
                    val v = parseNum(cols.getOrNull(stressIdx))
                    if (v != null && v in 0.0..100.0) { stressVals.add(v); matched = true }
                }
                if (calIdx >= 0 && (file.metricKind == CompanionCsvMetricKind.CALORIES || file.metricKind == CompanionCsvMetricKind.ACTIVITY)) {
                    val v = parseNum(cols.getOrNull(calIdx))
                    if (v != null && v >= 0.0 && v <= 10_000.0) { winCal += v; hasWinCal = true; matched = true }
                }
            }
            if (matched) sources.add(file.fileName)
        }

        if (sources.isEmpty()) return null
        return DriveCompanionMetrics(
            windowAvgHr = hrVals.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
            windowMaxHr = hrVals.maxOrNull()?.roundToInt(),
            windowMinHr = hrVals.minOrNull()?.roundToInt(),
            windowSteps = if (hasWinSteps) winSteps.roundToInt() else null,
            dailyTotalSteps = if (hasDailySteps) dailySteps.roundToInt() else null,
            windowAvgSpo2 = spo2Vals.takeIf { it.isNotEmpty() }?.average()?.let { (it * 10.0).roundToInt() / 10.0 },
            windowMinSpo2 = spo2Vals.minOrNull()?.let { (it * 10.0).roundToInt() / 10.0 },
            windowAvgStress = stressVals.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
            windowCaloriesKcal = if (hasWinCal) winCal.roundToInt() else null,
            sources = sources.toList()
        )
    }

    fun buildContext(
        summary: CurveSummary,
        workouts: List<WorkoutEntity> = emptyList(),
        sleepRecords: List<SleepEntity> = emptyList(),
        meals: List<MealEntity> = emptyList(),
        bodyComps: List<BodyCompEntity> = emptyList(),
        companionCsvFiles: List<CompanionCsvContent> = emptyList()
    ): ConcurrentMetricsContext {
        val dateIso = ActivityDateGrouping.extractIsoDateBangkok(summary.session.startIso)
            .ifBlank { summary.session.startIso.take(10) }
        val startMs = runCatching { Instant.parse(summary.session.startIso).toEpochMilli() }.getOrNull()
        val endMs = startMs?.let { it + maxOf(summary.session.elapsedSec, summary.session.movingSec, 0) * 1000L }

        val matched = workouts.firstOrNull { w ->
            CurveMatching.matchesWorkout(summary.session.startIso, summary.session.distM, w.date, w.distanceKm)
        }
        val category = ActivityDateGrouping.classifyParsedSession(summary, matched)
        val sleep = sleepRecords.firstOrNull { ActivityDateGrouping.normalizeWorkoutDateIso(it.date) == dateIso }
        val dayMeals = meals.filter { ActivityDateGrouping.normalizeWorkoutDateIso(it.date) == dateIso }
        val body = bodyComps.firstOrNull { ActivityDateGrouping.normalizeWorkoutDateIso(it.date) <= dateIso }
            ?: bodyComps.firstOrNull()
        val companion = if (startMs != null && endMs != null && companionCsvFiles.isNotEmpty()) {
            extractDriveCsvMetricsForWindow(companionCsvFiles, startMs, endMs, dateIso)
        } else null

        return ConcurrentMetricsContext(
            activityCategory = category,
            dateIso = dateIso,
            matchedSheetWorkout = matched?.let {
                MatchedSheetWorkoutSummary(it.type, it.activeBurnKcal, it.avgHr, it.cadence, it.gctMs)
            },
            sameDaySleep = sleep?.let {
                ConcurrentSleepSummary(it.durationHours, it.sleepScore, it.avgHrvMs, it.avgHr, it.deepSleepPct)
            },
            sameDayNutrition = dayMeals.takeIf { it.isNotEmpty() }?.let { list ->
                ConcurrentNutritionSummary(
                    intakeKcal = list.sumOf { it.calories },
                    proteinG = (list.sumOf { it.proteinG } * 10.0).roundToInt() / 10.0,
                    carbsG = (list.sumOf { it.carbsG } * 10.0).roundToInt() / 10.0,
                    fatG = (list.sumOf { it.fatG } * 10.0).roundToInt() / 10.0,
                    sodiumMg = list.sumOf { it.sodiumMg },
                    mealsCount = list.size
                )
            },
            latestBodyComp = body?.let {
                ConcurrentBodyCompSummary(it.weightKg, it.bodyFatPct, it.smmKg)
            },
            driveCompanion = companion
        )
    }

    private fun jsonStr(s: String): String = buildString(s.length + 2) {
        append('"')
        for (ch in s) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (ch.code < 0x20) {
                    append("\\u")
                    append(ch.code.toString(16).padStart(4, '0'))
                } else {
                    append(ch)
                }
            }
        }
        append('"')
    }

    private fun jsonArr(items: List<String>): String =
        items.joinToString(prefix = "[", postfix = "]") { jsonStr(it) }

    private fun jsonObj(build: MutableList<Pair<String, String>>.() -> Unit): String {
        val entries = mutableListOf<Pair<String, String>>()
        entries.build()
        return entries.joinToString(prefix = "{", postfix = "}") { (k, v) -> "${jsonStr(k)}:$v" }
    }

    fun toJsonString(ctx: ConcurrentMetricsContext): String = jsonObj {
        add("activityCategory" to jsonStr(ctx.activityCategory.wire))
        add("dateIso" to jsonStr(ctx.dateIso))
        ctx.matchedSheetWorkout?.let { w ->
            add("matchedSheetWorkout" to jsonObj {
                add("type" to jsonStr(w.type))
                add("calories" to w.calories.toString())
                if (w.avgHr > 0) add("avgHr" to w.avgHr.toString())
                if (w.cadence > 0) add("cadence" to w.cadence.toString())
                if (w.gctMs > 0) add("gctMs" to w.gctMs.toString())
            })
        }
        ctx.sameDaySleep?.let { s ->
            add("sameDaySleep" to jsonObj {
                add("durationHours" to s.durationHours.toString())
                add("score" to s.score.toString())
                add("avgHrvMs" to s.avgHrvMs.toString())
                add("avgHr" to s.avgHr.toString())
                add("deepSleepPct" to s.deepSleepPct.toString())
            })
        }
        ctx.sameDayNutrition?.let { n ->
            add("sameDayNutrition" to jsonObj {
                add("intakeKcal" to n.intakeKcal.toString())
                add("proteinG" to n.proteinG.toString())
                add("carbsG" to n.carbsG.toString())
                add("fatG" to n.fatG.toString())
                add("sodiumMg" to n.sodiumMg.toString())
                add("mealsCount" to n.mealsCount.toString())
            })
        }
        ctx.latestBodyComp?.let { b ->
            add("latestBodyComp" to jsonObj {
                add("weightKg" to b.weightKg.toString())
                add("bodyFatPct" to b.bodyFatPct.toString())
                add("smmKg" to b.smmKg.toString())
            })
        }
        ctx.driveCompanion?.let { d ->
            add("driveCompanion" to jsonObj {
                d.windowAvgHr?.let { add("windowAvgHr" to it.toString()) }
                d.windowMaxHr?.let { add("windowMaxHr" to it.toString()) }
                d.windowMinHr?.let { add("windowMinHr" to it.toString()) }
                d.windowSteps?.let { add("windowSteps" to it.toString()) }
                d.dailyTotalSteps?.let { add("dailyTotalSteps" to it.toString()) }
                d.windowAvgSpo2?.let { add("windowAvgSpo2" to it.toString()) }
                d.windowMinSpo2?.let { add("windowMinSpo2" to it.toString()) }
                d.windowAvgStress?.let { add("windowAvgStress" to it.toString()) }
                d.windowCaloriesKcal?.let { add("windowCaloriesKcal" to it.toString()) }
                if (d.sources.isNotEmpty()) add("sources" to jsonArr(d.sources))
            })
        }
    }
}
