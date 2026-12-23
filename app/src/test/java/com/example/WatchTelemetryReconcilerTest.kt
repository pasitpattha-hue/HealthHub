package com.example

import com.example.data.local.BodyCompEntity
import com.example.data.local.SleepEntity
import com.example.data.local.WorkoutEntity
import com.example.data.remote.HealthHubGoogleDriveClient
import com.example.domain.ReconciliationMergeStrategy
import com.example.domain.ReconciliationStatus
import com.example.domain.WatchTelemetryReconciler
import com.example.util.DateNormalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchTelemetryReconcilerTest {

    @Test
    fun reconcileWorkout_returnsNewOnly_whenNoSameDayRecord() {
        val incoming = WorkoutEntity(
            id = 0,
            date = "2026-12-24",
            type = "Trail Run",
            title = "Morning Run",
            distanceKm = 10.0,
            durationMin = 55,
            activeBurnKcal = 600,
            avgHr = 152,
        )
        val report = WatchTelemetryReconciler.reconcileWorkout(incoming, emptyList())
        assertEquals(ReconciliationStatus.NEW_ONLY, report.status)
        assertNull(report.existingWorkout)
    }

    @Test
    fun reconcileWorkout_detectsMatch_whenWithinTolerance() {
        val existing = WorkoutEntity(
            id = 7,
            date = "2026-12-24",
            type = "Running",
            title = "Health Connect Run",
            distanceKm = 10.1,
            durationMin = 56,
            activeBurnKcal = 590,
            avgHr = 151,
        )
        val incoming = WorkoutEntity(
            id = 0,
            date = "24/12/2026",
            type = "Trail Run",
            title = "Huawei Watch Trail Run",
            distanceKm = 10.2,
            durationMin = 55,
            activeBurnKcal = 610,
            avgHr = 153,
            cadence = 176,
            gctMs = 218,
        )
        val report = WatchTelemetryReconciler.reconcileWorkout(incoming, listOf(existing))
        assertEquals(ReconciliationStatus.MATCH, report.status)
        assertEquals(7L, report.existingWorkout?.id)

        val merged = WatchTelemetryReconciler.mergeWorkout(incoming, existing, ReconciliationMergeStrategy.SMART_MERGE)
        assertEquals(7L, merged.id)
        assertEquals(176, merged.cadence)
        assertEquals(218, merged.gctMs)
    }

    @Test
    fun reconcileWorkout_detectsConflict_whenSameSessionMetricsDiverge() {
        val existing = WorkoutEntity(
            id = 9,
            date = "2026-12-24",
            type = "Running",
            title = "HC Run",
            distanceKm = 10.0,
            durationMin = 52,
            activeBurnKcal = 480,
            avgHr = 145,
        )
        val incoming = existing.copy(
            id = 0,
            distanceKm = 10.4,
            durationMin = 58,
            activeBurnKcal = 650,
            avgHr = 162,
        )
        val report = WatchTelemetryReconciler.reconcileWorkout(incoming, listOf(existing))
        assertEquals(ReconciliationStatus.CONFLICT, report.status)
        assertTrue(report.diffs.any { it.isConflict })
    }

    @Test
    fun findMatchingWorkout_returnsNull_forDifferentWorkoutTypesSameDay() {
        val morningRun = WorkoutEntity(
            id = 1,
            date = "2026-12-24",
            type = "Running",
            title = "Morning Run",
            distanceKm = 10.0,
            durationMin = 55,
            activeBurnKcal = 600,
        )
        val strength = WorkoutEntity(
            id = 0,
            date = "2026-12-24",
            type = "Strength Training",
            title = "Evening Gym",
            distanceKm = 0.0,
            durationMin = 55,
            activeBurnKcal = 320,
        )
        assertNull(WatchTelemetryReconciler.findMatchingWorkout(strength, listOf(morningRun)))
        assertEquals(ReconciliationStatus.NEW_ONLY, WatchTelemetryReconciler.reconcileWorkout(strength, listOf(morningRun)).status)
    }

    @Test
    fun findMatchingWorkout_returnsNull_forTwoRunsOfDifferentDistancesSameDay() {
        val longRun = WorkoutEntity(
            id = 1,
            date = "2026-12-24",
            type = "Running",
            title = "Morning 10K",
            distanceKm = 10.0,
            durationMin = 55,
        )
        val shortRun = WorkoutEntity(
            id = 0,
            date = "2026-12-24",
            type = "Running",
            title = "Evening 5K",
            distanceKm = 5.0,
            durationMin = 30,
        )
        assertNull(WatchTelemetryReconciler.findMatchingWorkout(shortRun, listOf(longRun)))
        assertEquals(ReconciliationStatus.NEW_ONLY, WatchTelemetryReconciler.reconcileWorkout(shortRun, listOf(longRun)).status)
    }

    @Test
    fun smartMerge_preservesRicherExistingSource_whilePreferIncomingOverrides() {
        val existingVisbody = BodyCompEntity(
            id = 15,
            date = "2026-12-24",
            sourceDevice = "Visbody 3D",
            weightKg = 68.4,
            bodyFatPct = 13.8,
            smmKg = 32.8,
            waterPct = 0.0,
            aptCm = 11.7,
            visceralFat = 4,
        )
        val incomingHc = BodyCompEntity(
            id = 0,
            date = "2026-12-24",
            sourceDevice = "Health Connect",
            weightKg = 69.1,
            bodyFatPct = 15.0,
            smmKg = 0.0,
            waterPct = 56.2,
            aptCm = 0.0,
            visceralFat = 0,
        )

        val smart = WatchTelemetryReconciler.mergeBodyComp(incomingHc, existingVisbody, ReconciliationMergeStrategy.SMART_MERGE)
        assertEquals(68.4, smart.weightKg, 0.001)
        assertEquals(13.8, smart.bodyFatPct, 0.001)
        assertEquals("Visbody 3D", smart.sourceDevice)
        assertEquals(56.2, smart.waterPct, 0.001) // fills missing value

        val preferIncoming = WatchTelemetryReconciler.mergeBodyComp(incomingHc, existingVisbody, ReconciliationMergeStrategy.PREFER_INCOMING)
        assertEquals(69.1, preferIncoming.weightKg, 0.001)
        assertEquals(15.0, preferIncoming.bodyFatPct, 0.001)
        assertEquals("Health Connect", preferIncoming.sourceDevice)
        assertEquals(32.8, preferIncoming.smmKg, 0.001)
    }

    @Test
    fun mergeBodyComp_preservesRicherExistingFields_onHealthConnectPull() {
        val existing = BodyCompEntity(
            id = 12,
            date = "2026-12-24",
            sourceDevice = "Visbody 3D",
            weightKg = 68.4,
            bodyFatPct = 13.8,
            smmKg = 32.8,
            waterPct = 56.4,
            aptCm = 11.7,
            visceralFat = 4,
        )
        val hcIncoming = BodyCompEntity(
            id = 0,
            date = "2026-12-24",
            sourceDevice = "Health Connect",
            weightKg = 68.6,
            bodyFatPct = 14.1,
            smmKg = 0.0,
            waterPct = 56.0,
            aptCm = 0.0,
            visceralFat = 0,
        )
        val merged = WatchTelemetryReconciler.mergeHealthConnectBodyComp(hcIncoming, existing)
        assertEquals(12L, merged.id)
        assertEquals(68.4, merged.weightKg, 0.001)
        assertEquals(32.8, merged.smmKg, 0.001)
        assertEquals(11.7, merged.aptCm, 0.001)
        assertEquals(4, merged.visceralFat)
        assertEquals("Visbody 3D", merged.sourceDevice)
    }

    @Test
    fun mergeSleep_fillsMissingMetrics_andClampsPercentages() {
        val existing = SleepEntity(
            id = 21,
            date = "2026-12-24",
            durationHours = 7.5,
            sleepScore = 88,
            deepSleepPct = 0,
            avgHr = 0,
            avgHrvMs = 0,
        )
        val hcIncoming = SleepEntity(
            id = 0,
            date = "2026-12-24",
            durationHours = 7.8,
            sleepScore = 120,
            deepSleepPct = 140,
            avgHr = 49,
            avgHrvMs = 82,
        )
        val merged = WatchTelemetryReconciler.mergeHealthConnectSleep(hcIncoming, existing)
        assertEquals(21L, merged.id)
        assertEquals(7.5, merged.durationHours, 0.001)
        assertEquals(88, merged.sleepScore)
        assertEquals(100, merged.deepSleepPct)
        assertEquals(49, merged.avgHr)
        assertEquals(82, merged.avgHrvMs)
    }

    @Test
    fun dateNormalizer_convertsThaiBuddhistEraDateToIso() {
        assertEquals("2026-12-24", DateNormalizer.normalizeToIsoDate("24/12/2569"))
        assertEquals("2026-12-24", DateNormalizer.normalizeToIsoDate("2569-12-24"))
    }

    @Test
    fun parseDurationMinutesCell_parsesMmSsAndHhMmSsProperly() {
        assertEquals(46, HealthHubGoogleDriveClient.parseDurationMinutesCell("45:30"))
        assertEquals(55, HealthHubGoogleDriveClient.parseDurationMinutesCell("00:55:00"))
        assertEquals(95, HealthHubGoogleDriveClient.parseDurationMinutesCell("1h 35m"))
        assertEquals(90, HealthHubGoogleDriveClient.parseDurationMinutesCell("1.5h"))
        assertEquals(30, HealthHubGoogleDriveClient.parseDurationMinutesCell("30"))
    }

    @Test
    fun genericWorkoutDoesNotMatchStrengthTraining_andStrictBodyCompProtectsRicherDevice() {
        val strength = WorkoutEntity(
            id = 1, date = "2026-12-24", type = "Strength Training", title = "Gym", durationMin = 45
        )
        val generic = WorkoutEntity(
            id = 0, date = "2026-12-24", type = "Workout", title = "Session", durationMin = 45
        )
        assertNull(WatchTelemetryReconciler.findMatchingWorkout(generic, listOf(strength)))

        val localVisbody = BodyCompEntity(
            id = 5, date = "2026-12-24", sourceDevice = "Visbody 3D",
            weightKg = 68.4, bodyFatPct = 13.8, smmKg = 32.8, aptCm = 11.7, visceralFat = 4
        )
        val sheetHc = BodyCompEntity(
            id = 6, date = "2026-12-24", sourceDevice = "Health Connect",
            weightKg = 68.6, bodyFatPct = 14.0, smmKg = 0.0
        )
        assertNull(WatchTelemetryReconciler.findStrictMatchingBodyComp(localVisbody, listOf(sheetHc)))
        assertEquals(false, WatchTelemetryReconciler.isBodyCompCoveredBy(localVisbody, sheetHc))
    }

    @Test
    fun sheetsMatchingHelpers_findExistingRowsWithRealColumnOrderAndNoUnrelatedFallback() {
        val sleepRows = listOf(
            listOf("Date", "Bedtime", "Wake", "Duration", "Score", "Deep%"),
            listOf("23/12/2026", "-", "-", "7h 30m", "85", "22%"),
        )
        val sleepIdx = HealthHubGoogleDriveClient.findMatchingSleepRowIndex(sleepRows, "2026-12-23")
        assertEquals(1, sleepIdx)

        val bodyRows = listOf(
            listOf("Date", "Source", "Weight", "BF%", "SMM", "Water%", "APT", "Visceral"),
            listOf("2026-12-23", "Visbody 3D", "68.4", "13.8", "32.8", "", "11.7", ""),
        )
        val bodyIdx = HealthHubGoogleDriveClient.findMatchingBodyCompRowIndex(bodyRows, "23/12/2026", "Visbody 3D")
        assertEquals(1, bodyIdx)

        // Real buildWorkoutSheetRow column order: col0=Date, col1=Type, col2=Distance, col3=Duration (HH:MM:SS)
        val workoutRows = listOf(
            listOf("Date", "Type", "Distance", "Duration", "Burn", "Pace", "Elev", "-", "AvgHR"),
            listOf("2026-12-23", "Trail Run", "10.0", "00:55:00", "590", "5'30\"", "180", "-", "152"),
            listOf("2026-12-23", "Strength Training", "-", "00:45:00", "310", "-", "-", "-", "128"),
        )
        val runIdx = HealthHubGoogleDriveClient.findMatchingWorkoutRowIndex(
            rows = workoutRows,
            dateIso = "2026-12-23",
            type = "Running",
            distanceKm = 10.2,
            durationMin = 56,
        )
        assertEquals(1, runIdx)

        // Must NOT fall back to Strength row for a 5K run on same day
        val missingRunIdx = HealthHubGoogleDriveClient.findMatchingWorkoutRowIndex(
            rows = workoutRows,
            dateIso = "2026-12-23",
            type = "Running",
            distanceKm = 5.0,
            durationMin = 30,
        )
        assertEquals(-1, missingRunIdx)

        // Must NOT fall back to Trail Run for an unrelated Cycling session
        val missingCycleIdx = HealthHubGoogleDriveClient.findMatchingWorkoutRowIndex(
            rows = workoutRows,
            dateIso = "2026-12-23",
            type = "Cycling",
            distanceKm = 10.0,
            durationMin = 55,
        )
        assertEquals(-1, missingCycleIdx)

        val mergedRow = HealthHubGoogleDriveClient.mergeSheetRowCells(
            existingRow = listOf("2026-12-23", "Visbody 3D", "68.4", "13.8", "32.8", "", "11.7", ""),
            incomingRow = listOf("2026-12-23", "Visbody 3D", "68.5", "", "0", "56.4", "", "4"),
        )
        assertNotNull(mergedRow)
        assertEquals("68.5", mergedRow[2])
        assertEquals("13.8", mergedRow[3])
        assertEquals("32.8", mergedRow[4])
        assertEquals("56.4", mergedRow[5])
        assertEquals("11.7", mergedRow[6])
        assertEquals("4", mergedRow[7])
    }
}
