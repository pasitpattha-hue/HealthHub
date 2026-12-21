package com.example

import androidx.health.connect.client.records.MealType
import com.example.data.health.ExistingHcNutritionSnapshot
import com.example.data.health.HealthConnectNutritionMapper
import com.example.data.health.NutritionSyncDestination
import com.example.data.local.NutritionEntryEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HealthConnectDedupeTest {

    private val selfPkg = "com.aistudio.healthhub.kxmpzq"
    private val hsPkg = "nl.appyhapps.healthsync"

    @Test
    fun nutritionSyncDestinationDefaultsToHealthConnectOnlyAndRoutesCorrectly() {
        assertEquals(NutritionSyncDestination.HEALTH_CONNECT_ONLY, NutritionSyncDestination.fromWire(null))
        assertEquals(NutritionSyncDestination.HEALTH_CONNECT_ONLY, NutritionSyncDestination.fromWire("unknown"))
        assertTrue(NutritionSyncDestination.HEALTH_CONNECT_ONLY.pushesToHealthConnect)
        assertFalse(NutritionSyncDestination.HEALTH_CONNECT_ONLY.pushesToHuawei)

        val huaweiOnly = NutritionSyncDestination.fromWire("huawei_only")
        assertFalse(huaweiOnly.pushesToHealthConnect)
        assertTrue(huaweiOnly.pushesToHuawei)

        val both = NutritionSyncDestination.fromWire("both")
        assertTrue(both.pushesToHealthConnect)
        assertTrue(both.pushesToHuawei)

        val off = NutritionSyncDestination.fromWire("off")
        assertFalse(off.pushesToHealthConnect)
        assertFalse(off.pushesToHuawei)
    }

    @Test
    fun fingerprintNormalizesWhitespaceCaseAndDecimalPrecision() {
        val m1 = NutritionEntryEntity(
            id = 1L, date = "2026-12-20", mealType = "มื้อกลางวัน",
            name = "  ข้าวมันไก่   ต้ม ", calories = 520, proteinG = 32.0, carbsG = 55.04, fatG = 14.0, sodiumMg = 780
        )
        val m2 = m1.copy(id = 2L, name = "ข้าวมันไก่ ต้ม", carbsG = 55.02)
        assertEquals(
            HealthConnectNutritionMapper.buildMealContentFingerprint(m1),
            HealthConnectNutritionMapper.buildMealContentFingerprint(m2)
        )
    }

    @Test
    fun dedupeSkipsExternalHealthSyncDuplicateAndMarksOwnDuplicateForCleanup() {
        val meal = NutritionEntryEntity(
            id = 10L, date = "2026-12-20", mealType = "Lunch",
            name = "Chicken Rice", calories = 520, proteinG = 32.0, carbsG = 55.0, fatG = 14.0
        )
        val desired = HealthConnectNutritionMapper.assignStableMealClientRecordIds(listOf(meal))
        val clientId = desired.first().second

        val existing = listOf(
            ExistingHcNutritionSnapshot(
                recordId = "ext_hs_1", clientRecordId = "hs_1", dataOriginPackage = hsPkg,
                name = "Chicken Rice (Huawei)", mealType = MealType.MEAL_TYPE_LUNCH,
                calories = 522, proteinG = 31.5, startTimeEpochMs = 1_760_000_000_000L
            ),
            ExistingHcNutritionSnapshot(
                recordId = "own_dup_1", clientRecordId = "healthhub_meal_2026-12-20_9", dataOriginPackage = selfPkg,
                name = "Chicken Rice", mealType = MealType.MEAL_TYPE_LUNCH,
                calories = 520, proteinG = 32.0, startTimeEpochMs = 1_760_000_000_000L
            )
        )

        val plan = HealthConnectNutritionMapper.planHealthConnectDedupe(desired, existing, selfPkg)
        assertTrue(plan.toInsert.isEmpty())
        assertEquals(1, plan.skippedExternalCount)
        assertEquals(listOf("own_dup_1"), plan.obsoleteOwnRecordIds)
        assertEquals(listOf(clientId), plan.ledgerMatchedExternal.map { it.second })
    }

    @Test
    fun dedupeConsumesEachExternalRecordOnceForTwoIdenticalSnacks() {
        val s1 = NutritionEntryEntity(id = 1L, date = "2026-12-20", mealType = "Snack", name = "Boiled Egg", calories = 75, proteinG = 6.5)
        val s2 = NutritionEntryEntity(id = 2L, date = "2026-12-20", mealType = "Snack", name = "Boiled Egg", calories = 75, proteinG = 6.5)
        val desired = HealthConnectNutritionMapper.assignStableMealClientRecordIds(listOf(s1, s2))

        val oneExternal = listOf(
            ExistingHcNutritionSnapshot(
                recordId = "ext_egg_1", clientRecordId = "hs_egg_1", dataOriginPackage = hsPkg,
                name = "Boiled Egg", mealType = MealType.MEAL_TYPE_SNACK,
                calories = 75, proteinG = 6.5, startTimeEpochMs = 1_760_000_000_000L
            )
        )

        val plan = HealthConnectNutritionMapper.planHealthConnectDedupe(desired, oneExternal, selfPkg)
        assertEquals(1, plan.skippedExternalCount)
        assertEquals(1, plan.toInsert.size)
    }
}
