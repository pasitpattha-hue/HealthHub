package com.example

import com.example.data.health.PendingSheetDeletes
import com.example.data.local.MedicalVisitEntity
import com.example.data.local.NutritionEntryEntity
import com.example.data.remote.HealthHubGoogleDriveClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SheetDeleteSyncTest {

    private fun meal(id: Long, date: String, type: String, name: String, cal: Int) =
        NutritionEntryEntity(
            id = id,
            date = date,
            mealType = type,
            name = name,
            calories = cal,
            proteinG = 20.0,
            carbsG = 30.0,
            fatG = 10.0,
            isSynced = true,
        )

    @Test
    fun pendingDeletesRoundTripAndFilterExactDuplicateCounts() {
        val m1 = meal(1L, "2026-12-22", "Breakfast", "Boiled Eggs", 150)
        val m2 = meal(2L, "22/12/2026", "Breakfast", "  boiled   eggs ", 150)
        val m3 = meal(3L, "2026-12-22", "Lunch", "Chicken Rice", 550)

        val enqueued = PendingSheetDeletes.enqueue(emptyList(), PendingSheetDeletes.forMeal(m1))
        val serialized = PendingSheetDeletes.serialize(enqueued)
        val roundTripped = PendingSheetDeletes.deserialize(serialized)

        assertEquals(1, roundTripped.size)
        assertEquals(1, roundTripped[0].count)

        val filtered = PendingSheetDeletes.filterMeals(listOf(m1, m2, m3), roundTripped)
        assertEquals(listOf(1L, 3L), filtered.map { it.id })

        val enqueuedTwice = PendingSheetDeletes.enqueue(roundTripped, PendingSheetDeletes.forMeal(m2))
        assertEquals(2, enqueuedTwice[0].count)
        val filteredAllGone = PendingSheetDeletes.filterMeals(listOf(m1, m2, m3), enqueuedTwice)
        assertEquals(listOf(3L), filteredAllGone.map { it.id })

        val consumedOnce = PendingSheetDeletes.consumeOne(
            enqueuedTwice,
            PendingSheetDeletes.TAB_NUTRITION,
            PendingSheetDeletes.mealKey("22/12/2569", "Boiled Eggs", 150),
        )
        assertEquals(1, consumedOnce[0].count)
        val consumedAll = PendingSheetDeletes.consumeOne(
            consumedOnce,
            PendingSheetDeletes.TAB_NUTRITION,
            PendingSheetDeletes.mealKey("2026-12-22", "Boiled Eggs", 150),
        )
        assertTrue(consumedAll.isEmpty())
    }

    @Test
    fun pendingMedicalDeleteFiltersByRecordId() {
        val v1 = MedicalVisitEntity(id = 1L, visitId = "MV-100", date = "2026-12-01", hospital = "H1")
        val v2 = MedicalVisitEntity(id = 2L, visitId = "MV-200", date = "2026-12-02", hospital = "H2")
        val pending = PendingSheetDeletes.enqueue(
            emptyList(),
            PendingSheetDeletes.forMedicalRecord(PendingSheetDeletes.TAB_MEDICAL_VISITS, "mv-100"),
        )
        val roundTripped = PendingSheetDeletes.deserialize(PendingSheetDeletes.serialize(pending))
        val filtered = PendingSheetDeletes.filterMedicalVisits(listOf(v1, v2), roundTripped)
        assertEquals(listOf("MV-200"), filtered.map { it.visitId })
    }

    @Test
    fun rowMatcherMatchesMixedDatesBottomUpAndNeverDeletesHeader() {
        val rows = listOf(
            listOf("Date", "Meal", "Menu", "Calories"),
            listOf("22/12/2026", "มื้อเช้า", "Boiled Eggs", "150"),
            listOf("2026-12-22", "มื้อเย็น", "Boiled Eggs", "150"),
            listOf("22/12/2569", "มื้อกลางวัน", "Boiled Eggs", "150"),
        )
        // Prefers matching meal type ("Dinner" -> "มื้อเย็น")
        assertEquals(
            2,
            HealthHubGoogleDriveClient.findMatchingNutritionRowIndex(
                rows = rows,
                dateIso = "2026-12-22",
                normalizedName = "boiled eggs",
                calories = 150,
                mealType = "Dinner",
            )
        )
        // Without mealType match, picks bottom-most matching row (BE year 2569)
        assertEquals(
            3,
            HealthHubGoogleDriveClient.findMatchingNutritionRowIndex(
                rows = rows,
                dateIso = "2026-12-22",
                normalizedName = "Boiled   Eggs",
                calories = 150,
                mealType = "",
            )
        )
        // Never matches header row 0
        assertEquals(
            -1,
            HealthHubGoogleDriveClient.findMatchingNutritionRowIndex(
                rows = listOf(listOf("Date", "Meal", "Menu", "Calories")),
                dateIso = "Date",
                normalizedName = "Menu",
                calories = 0,
            )
        )
        // ID matcher works case-insensitively and ignores header
        assertEquals(
            1,
            HealthHubGoogleDriveClient.findMatchingIdRowIndex(
                rows = listOf(listOf("visitId", "date"), listOf("MV-99", "2026-12-22")),
                recordId = "mv-99",
            )
        )
    }
}
