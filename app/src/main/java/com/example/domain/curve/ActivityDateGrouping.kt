package com.example.domain.curve

import com.example.data.health.ActivityFileFormat
import com.example.data.health.DriveActivityFile
import com.example.data.local.WorkoutEntity
import com.example.data.remote.StravaActivityItem
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class DriveActivityMeta(
    val dateIso: String,
    val timeLabel: String,
    val sportTag: String,
    val sportLabelTh: String,
    val sportLabelEn: String,
    val stemKey: String,
    val priority: Int
)

data class DriveActivitySessionGroup(
    val meta: DriveActivityMeta,
    val primary: DriveActivityFile,
    val alternates: List<DriveActivityFile>
)

data class ActivityDateSummary(
    val dateIso: String,
    val shortLabel: String,
    val workoutCount: Int,
    val driveSessionCount: Int,
    val stravaCount: Int
) {
    val totalCount: Int get() = workoutCount + driveSessionCount + stravaCount
}

/**
 * Pure date-first indexing & session deduplication helpers for Drive, Strava, and Room workout rows.
 */
object ActivityDateGrouping {

    private val BANGKOK: ZoneId = ZoneId.of("Asia/Bangkok")
    private val DATE_FMT: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE
    private val TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
    private val SHORT_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM", Locale.US)

    private val HEALTH_SYNC_REGEX = Regex(
        """^(\d{4})[.\-_](\d{2})[.\-_](\d{2})[\s_T](\d{2})[.\-_:](\d{2})(?:-(.+?))?(?:\.(?:fit|tcx|gpx)(?:\.gz)?)?$""",
        RegexOption.IGNORE_CASE
    )
    private val ISO_IN_NAME_REGEX = Regex("""(\d{4})[.\-_](\d{2})[.\-_](\d{2})""")
    private val COMPACT_IN_NAME_REGEX = Regex("""(\d{4})(0[1-9]|1[0-2])([0-2]\d|3[01])""")
    private val STRIP_EXT_REGEX = Regex("""\.(fit|tcx|gpx)(?:\.gz)?$""", RegexOption.IGNORE_CASE)

    private data class SportClassification(
        val tag: String,
        val labelTh: String,
        val labelEn: String,
        val priority: Int
    )

    private fun classifySport(raw: String): SportClassification {
        val u = raw.trim().uppercase(Locale.US)
        return when {
            u.contains("RUN") || u.contains("JOG") || u.contains("TRAIL") || u.contains("MARATHON") || u.contains("TREADMILL") ->
                SportClassification(u.ifBlank { "RUNNING" }, "วิ่ง", "Run", 0)
            u.contains("CYCL") || u.contains("BIKE") || u.contains("RIDING") || u.contains("SPIN") ->
                SportClassification(u.ifBlank { "CYCLING" }, "ปั่นจักรยาน", "Ride", 0)
            u.contains("TRAIN") || u.contains("STRENGTH") || u.contains("GYM") || u.contains("WORKOUT") ||
                u.contains("WEIGHT") || u.contains("YOGA") || u.contains("PILATES") || u.contains("CORE") || u.contains("HIIT") ->
                SportClassification(u.ifBlank { "TRAINING" }, "ฝึกซ้อม", "Training", 1)
            u.contains("WALK") || u.contains("HIKE") ->
                SportClassification(u.ifBlank { "WALKING" }, "เดิน", "Walk", 2)
            else ->
                SportClassification(u.ifBlank { "ACTIVITY" }, "กิจกรรม", "Activity", 3)
        }
    }

    private fun formatRank(file: DriveActivityFile): Int {
        val base = when (file.format) {
            ActivityFileFormat.FIT -> 0
            ActivityFileFormat.TCX -> 2
            ActivityFileFormat.GPX -> 4
            ActivityFileFormat.STRAVA -> 6
        }
        return base + if (file.gzipped) 1 else 0
    }

    fun extractIsoDateBangkok(isoTimestamp: String): String {
        val inst = runCatching { Instant.parse(isoTimestamp.trim()) }.getOrNull() ?: return ""
        return DATE_FMT.format(inst.atZone(BANGKOK))
    }

    fun extractTimeBangkok(isoTimestamp: String): String {
        val inst = runCatching { Instant.parse(isoTimestamp.trim()) }.getOrNull() ?: return ""
        return TIME_FMT.format(inst.atZone(BANGKOK))
    }

    fun normalizeWorkoutDateIso(raw: String): String {
        val t = raw.trim()
        if (Regex("""^\d{4}-\d{2}-\d{2}""").containsMatchIn(t)) return t.take(10)
        val dmy = Regex("""^(\d{1,2})/(\d{1,2})/(\d{4})""").find(t) ?: return ""
        var year = dmy.groupValues[3].toIntOrNull() ?: return ""
        if (year > 2400) year -= 543
        val month = dmy.groupValues[2].padStart(2, '0')
        val day = dmy.groupValues[1].padStart(2, '0')
        return "$year-$month-$day"
    }

    fun formatShortDate(dateIso: String): String {
        val parsed = runCatching { LocalDate.parse(dateIso) }.getOrNull() ?: return dateIso
        return SHORT_FMT.format(parsed)
    }

    fun extractDriveMeta(file: DriveActivityFile): DriveActivityMeta {
        val trimmed = file.name.trim()
        val hs = HEALTH_SYNC_REGEX.matchEntire(trimmed)
        if (hs != null) {
            val dateIso = "${hs.groupValues[1]}-${hs.groupValues[2]}-${hs.groupValues[3]}"
            val timeLabel = "${hs.groupValues[4]}:${hs.groupValues[5]}"
            val sport = classifySport(hs.groupValues[6])
            return DriveActivityMeta(
                dateIso = dateIso,
                timeLabel = timeLabel,
                sportTag = sport.tag,
                sportLabelTh = sport.labelTh,
                sportLabelEn = sport.labelEn,
                stemKey = "$dateIso|$timeLabel|${sport.tag}",
                priority = sport.priority
            )
        }

        val fallbackDate = extractIsoDateBangkok(file.modifiedTime)
        val fallbackTime = extractTimeBangkok(file.modifiedTime)
        val isoInName = ISO_IN_NAME_REGEX.find(trimmed)
        val compactInName = COMPACT_IN_NAME_REGEX.find(trimmed)
        val dateIso = when {
            isoInName != null -> "${isoInName.groupValues[1]}-${isoInName.groupValues[2]}-${isoInName.groupValues[3]}"
            compactInName != null -> "${compactInName.groupValues[1]}-${compactInName.groupValues[2]}-${compactInName.groupValues[3]}"
            else -> fallbackDate
        }
        val baseStem = trimmed.replace(STRIP_EXT_REGEX, "").trim().lowercase(Locale.US).ifBlank { trimmed.lowercase(Locale.US) }
        val sport = classifySport(baseStem)
        return DriveActivityMeta(
            dateIso = dateIso,
            timeLabel = fallbackTime,
            sportTag = sport.tag,
            sportLabelTh = sport.labelTh,
            sportLabelEn = sport.labelEn,
            stemKey = "$dateIso|$baseStem",
            priority = sport.priority
        )
    }

    /**
     * Deduplicates `.fit` / `.tcx` / `.gpx` pairs sharing the same session stem (`.fit` wins as primary)
     * and orders newest-date first, then runs/rides before training/walking, then latest time first.
     */
    fun groupDriveSessions(files: List<DriveActivityFile>): List<DriveActivitySessionGroup> {
        val grouped = linkedMapOf<String, Pair<DriveActivityMeta, MutableList<DriveActivityFile>>>()
        for (file in files) {
            val meta = extractDriveMeta(file)
            val entry = grouped[meta.stemKey]
            if (entry != null) {
                entry.second.add(file)
            } else {
                grouped[meta.stemKey] = meta to mutableListOf(file)
            }
        }
        return grouped.values.map { (meta, members) ->
            val ordered = members.sortedBy { formatRank(it) }
            DriveActivitySessionGroup(
                meta = meta,
                primary = ordered.first(),
                alternates = ordered.drop(1)
            )
        }.sortedWith(
            compareByDescending<DriveActivitySessionGroup> { it.meta.dateIso }
                .thenBy { it.meta.priority }
                .thenByDescending { it.meta.timeLabel }
        )
    }

    fun pickPreferredInitialFile(files: List<DriveActivityFile>): DriveActivityFile? {
        val groups = groupDriveSessions(files)
        if (groups.isEmpty()) return null
        val firstPrimarySport = groups.firstOrNull { it.meta.priority == 0 }
        return (firstPrimarySport ?: groups.first()).primary
    }

    fun buildAvailableDates(
        workouts: List<WorkoutEntity>,
        driveFiles: List<DriveActivityFile>,
        stravaActivities: List<StravaActivityItem>
    ): List<ActivityDateSummary> {
        val counts = linkedMapOf<String, IntArray>() // [workouts, driveSessions, strava]
        fun slot(iso: String): IntArray? {
            if (!Regex("""^\d{4}-\d{2}-\d{2}$""").matches(iso)) return null
            return counts.getOrPut(iso) { IntArray(3) }
        }
        workouts.forEach { w -> slot(normalizeWorkoutDateIso(w.date))?.let { it[0] += 1 } }
        groupDriveSessions(driveFiles).forEach { g -> slot(g.meta.dateIso)?.let { it[1] += 1 } }
        stravaActivities.forEach { s -> slot(extractIsoDateBangkok(s.startDateIso))?.let { it[2] += 1 } }

        return counts.entries
            .sortedByDescending { it.key }
            .map { (dateIso, c) ->
                ActivityDateSummary(
                    dateIso = dateIso,
                    shortLabel = formatShortDate(dateIso),
                    workoutCount = c[0],
                    driveSessionCount = c[1],
                    stravaCount = c[2]
                )
            }
    }
}
