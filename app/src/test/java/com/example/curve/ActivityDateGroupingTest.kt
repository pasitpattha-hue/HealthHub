package com.example.curve

import com.example.data.health.ActivityFileFormat
import com.example.data.health.DriveActivityFile
import com.example.data.local.BodyCompEntity
import com.example.data.local.MealEntity
import com.example.data.local.SleepEntity
import com.example.data.local.WorkoutEntity
import com.example.data.remote.StravaActivityItem
import com.example.domain.curve.ActivityCategory
import com.example.domain.curve.ActivityDateGrouping
import com.example.domain.curve.CompanionCsvContent
import com.example.domain.curve.CompanionCsvMetricKind
import com.example.domain.curve.CurveFeatureEngine
import com.example.domain.curve.HealthSyncCompanionMetrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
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

    @Test
    fun consolidatesJitteredExportsAndRollsUpDailyWalksSeparatelyFromWorkouts() {
        val files = listOf(
            df("r1", "2026.12.18 06.30-RUNNING.fit", ActivityFileFormat.FIT),
            df("r2", "2026.12.18 06.33-ACTIVITY.tcx", ActivityFileFormat.TCX),
            df("w1", "2026.12.18 08.15-WALKING.tcx", ActivityFileFormat.TCX),
            df("w2", "2026.12.18 12.40-WALKING.tcx", ActivityFileFormat.TCX),
            df("w3", "2026.12.18 17.50-WALKING.fit", ActivityFileFormat.FIT)
        )
        val feed = ActivityDateGrouping.consolidateDriveActivities(files)
        assertEquals(1, feed.workouts.size)
        assertEquals("r1", feed.workouts[0].primary.id)
        assertEquals(listOf("r2"), feed.workouts[0].alternates.map { it.id })
        assertEquals(ActivityCategory.WORKOUT, feed.workouts[0].meta.category)

        assertEquals(1, feed.dailyWalkRollups.size)
        assertEquals(3, feed.dailyWalkRollups[0].segmentCount)
        assertEquals("08:15 – 17:50", feed.dailyWalkRollups[0].timeRangeLabel)
    }

    @Test
    fun extractsCompanionCsvMetricsInWindowAndMergesRoomTelemetry() {
        val pts = CurveFixtures.points(1800, speed = { 2.8 })
        val summary = CurveFeatureEngine.build(CurveFixtures.parseOk(CurveFixtures.buildFit(pts)))
        val dateIso = ActivityDateGrouping.extractIsoDateBangkok(summary.session.startIso)
        val csv = CompanionCsvContent(
            fileName = "HeartRate_$dateIso.csv",
            metricKind = CompanionCsvMetricKind.HR,
            text = "DateTime,Heart Rate\n${summary.session.startIso},142\n${summary.session.startIso},158\n"
        )
        val ctx = HealthSyncCompanionMetrics.buildContext(
            summary = summary,
            sleepRecords = listOf(SleepEntity(date = dateIso, durationHours = 7.5, sleepScore = 84, deepSleepPct = 22, avgHr = 52, avgHrvMs = 71)),
            meals = listOf(MealEntity(date = dateIso, name = "Oats", calories = 420, proteinG = 28.0)),
            bodyComps = listOf(BodyCompEntity(date = dateIso, sourceDevice = "Scale", weightKg = 70.2, bodyFatPct = 18.5, smmKg = 31.0)),
            companionCsvFiles = listOf(csv)
        )
        assertNotNull(ctx.driveCompanion)
        assertEquals(150, ctx.driveCompanion?.windowAvgHr)
        assertEquals(84, ctx.sameDaySleep?.score)
        assertEquals(420, ctx.sameDayNutrition?.intakeKcal)
        assertEquals(70.2, ctx.latestBodyComp?.weightKg ?: 0.0, 0.01)
        val json = HealthSyncCompanionMetrics.toJsonString(ctx)
        assertTrue(json.contains("driveCompanion"))
    }
}
