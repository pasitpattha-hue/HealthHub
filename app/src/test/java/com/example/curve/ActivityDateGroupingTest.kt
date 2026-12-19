package com.example.curve

import com.example.data.health.ActivityFileFormat
import com.example.data.health.DriveActivityFile
import com.example.data.local.WorkoutEntity
import com.example.data.remote.StravaActivityItem
import com.example.domain.curve.ActivityDateGrouping
import org.junit.Assert.assertEquals
import org.junit.Test

class ActivityDateGroupingTest {

    private fun df(id: String, name: String, format: ActivityFileFormat, mod: String = "2026-12-17T15:57:00Z") =
        DriveActivityFile(
            id = id,
            name = name,
            mimeType = "application/octet-stream",
            sizeBytes = if (format == ActivityFileFormat.FIT) 1024L else 8192L,
            modifiedTime = mod,
            format = format,
            gzipped = false
        )

    @Test
    fun extractsDateAndDeduplicatesFitOverTcxAndPrefersRunningOnInitialPick() {
        val files = listOf(
            df("t1", "2026.12.17 20.06-TRAINING.tcx", ActivityFileFormat.TCX),
            df("f1", "2026.12.17 20.06-TRAINING.fit", ActivityFileFormat.FIT),
            df("w1", "2026.12.17 18.28-WALKING.tcx", ActivityFileFormat.TCX),
            df("r1", "2026.12.14 16.34-RUNNING.tcx", ActivityFileFormat.TCX),
            df("r0", "2026.12.14 16.34-RUNNING.fit", ActivityFileFormat.FIT)
        )

        val groups = ActivityDateGrouping.groupDriveSessions(files)
        assertEquals(3, groups.size)
        assertEquals("f1", groups[0].primary.id)
        assertEquals(listOf("t1"), groups[0].alternates.map { it.id })
        assertEquals("w1", groups[1].primary.id)
        assertEquals("r0", groups[2].primary.id)

        // Initial auto-pick skips Dec 17 TRAINING/WALKING and selects latest RUNNING .fit
        val preferred = ActivityDateGrouping.pickPreferredInitialFile(files)
        assertEquals("r0", preferred?.id)
    }

    @Test
    fun buildsUnifiedSortedDatesAcrossWorkoutsDriveAndStravaInBangkokTimezone() {
        val dates = ActivityDateGrouping.buildAvailableDates(
            workouts = listOf(
                WorkoutEntity(date = "2026-12-17", type = "Outdoor Run", title = "Evening Run", distanceKm = 4.5, durationMin = 46, activeBurnKcal = 321),
                WorkoutEntity(date = "2026-12-17", type = "Yoga", title = "Yoga", distanceKm = 0.0, durationMin = 51, activeBurnKcal = 128),
                WorkoutEntity(date = "14/12/2026", type = "Outdoor Run", title = "Doi Suthep", distanceKm = 9.07, durationMin = 117, activeBurnKcal = 729)
            ),
            driveFiles = listOf(
                df("f1", "2026.12.17 20.06-TRAINING.fit", ActivityFileFormat.FIT),
                df("t1", "2026.12.17 20.06-TRAINING.tcx", ActivityFileFormat.TCX)
            ),
            stravaActivities = listOf(
                StravaActivityItem(
                    id = 9000123456L,
                    name = "Night Jog",
                    type = "Run",
                    sportType = "Run",
                    startDateIso = "2026-12-15T18:30:00Z", // 2026-12-16 01:30 BKK
                    distanceM = 4000.0,
                    movingTimeSec = 1500,
                    elapsedTimeSec = 1550,
                    elevationGainM = 20.0,
                    avgHr = 145,
                    maxHr = 165,
                    avgCadence = 82,
                    hasHeartrate = true,
                    trainer = false
                )
            )
        )

        assertEquals(listOf("2026-12-17", "2026-12-16", "2026-12-14"), dates.map { it.dateIso })
        assertEquals(2, dates[0].workoutCount)
        assertEquals(1, dates[0].driveSessionCount)
        assertEquals("17/12", dates[0].shortLabel)
        assertEquals(1, dates[1].stravaCount)
    }
}
