package com.example.data.health

import com.example.data.local.LabResultEntity
import com.example.data.local.MedicalVisitEntity
import com.example.data.local.MedicationEntity
import com.example.data.local.NutritionEntryEntity
import com.example.data.local.VaccineEntity
import com.example.util.DateNormalizer

/**
 * Tombstone entry representing a user-initiated delete that has not yet been confirmed
 * removed from Google Sheets (e.g. offline, expired token, or transient API failure).
 * Pure Kotlin with zero Android / `org.json` dependencies so JVM unit tests run directly.
 */
data class PendingSheetDelete(
    val tabName: String,
    val key: String,
    val dateIso: String = "",
    val mealType: String = "",
    val name: String = "",
    val calories: Int = 0,
    val recordId: String = "",
    val count: Int = 1,
)

object PendingSheetDeletes {
    const val SETTING_KEY = "pending_sheet_deletes_v1"
    const val TAB_NUTRITION = "🥗 NUTRITION"
    const val TAB_MEDICAL_VISITS = "🏥 MEDICAL_VISITS"
    const val TAB_MEDICATIONS = "💊 MEDICATIONS"
    const val TAB_VACCINES = "💉 VACCINES"
    const val TAB_LAB_RESULTS = "🧪 LAB_RESULTS"

    private const val RECORD_SEP = "\n"
    private const val FIELD_SEP = "\t"

    fun mealKey(date: String, name: String, calories: Int): String {
        val iso = DateNormalizer.normalizeToIsoDate(date).ifBlank { date.trim() }
        val normName = HealthConnectNutritionMapper.normalizeMealName(name)
        return "$TAB_NUTRITION|$iso|$normName|$calories"
    }

    fun medicalKey(tabName: String, recordId: String): String =
        "$tabName|${recordId.trim().lowercase()}"

    fun forMeal(meal: NutritionEntryEntity): PendingSheetDelete {
        val iso = DateNormalizer.normalizeToIsoDate(meal.date).ifBlank { meal.date.trim() }
        return PendingSheetDelete(
            tabName = TAB_NUTRITION,
            key = mealKey(meal.date, meal.name, meal.calories),
            dateIso = iso,
            mealType = meal.mealType,
            name = meal.name,
            calories = meal.calories,
            count = 1,
        )
    }

    fun forMedicalRecord(tabName: String, recordId: String): PendingSheetDelete =
        PendingSheetDelete(
            tabName = tabName,
            key = medicalKey(tabName, recordId),
            recordId = recordId.trim(),
            count = 1,
        )

    fun enqueue(
        existing: List<PendingSheetDelete>,
        item: PendingSheetDelete,
    ): List<PendingSheetDelete> {
        val idx = existing.indexOfFirst { it.tabName == item.tabName && it.key == item.key }
        if (idx < 0) return existing + item.copy(count = item.count.coerceAtLeast(1))
        return existing.mapIndexed { i, cur ->
            if (i == idx) cur.copy(count = cur.count + item.count.coerceAtLeast(1)) else cur
        }
    }

    fun consumeOne(
        existing: List<PendingSheetDelete>,
        tabName: String,
        key: String,
    ): List<PendingSheetDelete> {
        val idx = existing.indexOfFirst { it.tabName == tabName && it.key == key }
        if (idx < 0) return existing
        val target = existing[idx]
        return if (target.count <= 1) {
            existing.filterIndexed { i, _ -> i != idx }
        } else {
            existing.mapIndexed { i, cur ->
                if (i == idx) cur.copy(count = cur.count - 1) else cur
            }
        }
    }

    fun filterMeals(
        meals: List<NutritionEntryEntity>,
        pending: List<PendingSheetDelete>,
    ): List<NutritionEntryEntity> {
        val remaining = pending
            .filter { it.tabName == TAB_NUTRITION && it.count > 0 }
            .associate { it.key to it.count }
            .toMutableMap()
        if (remaining.isEmpty()) return meals

        // Scan from last to first so newest matching duplicate rows are suppressed first
        val keep = BooleanArray(meals.size) { true }
        for (i in meals.lastIndex downTo 0) {
            val m = meals[i]
            val key = mealKey(m.date, m.name, m.calories)
            val left = remaining[key] ?: 0
            if (left > 0) {
                keep[i] = false
                remaining[key] = left - 1
            }
        }
        return meals.filterIndexed { i, _ -> keep[i] }
    }

    private fun pendingIdsForTab(pending: List<PendingSheetDelete>, tabName: String): Set<String> =
        pending
            .filter { it.tabName == tabName && it.count > 0 && it.recordId.isNotBlank() }
            .map { it.recordId.trim().lowercase() }
            .toSet()

    fun filterMedicalVisits(
        visits: List<MedicalVisitEntity>,
        pending: List<PendingSheetDelete>,
    ): List<MedicalVisitEntity> {
        val blocked = pendingIdsForTab(pending, TAB_MEDICAL_VISITS)
        if (blocked.isEmpty()) return visits
        return visits.filterNot { it.visitId.trim().lowercase() in blocked }
    }

    fun filterMedications(
        meds: List<MedicationEntity>,
        pending: List<PendingSheetDelete>,
    ): List<MedicationEntity> {
        val blocked = pendingIdsForTab(pending, TAB_MEDICATIONS)
        if (blocked.isEmpty()) return meds
        return meds.filterNot { it.medId.trim().lowercase() in blocked }
    }

    fun filterVaccines(
        vaccines: List<VaccineEntity>,
        pending: List<PendingSheetDelete>,
    ): List<VaccineEntity> {
        val blocked = pendingIdsForTab(pending, TAB_VACCINES)
        if (blocked.isEmpty()) return vaccines
        return vaccines.filterNot { it.vaccineId.trim().lowercase() in blocked }
    }

    fun filterLabResults(
        labs: List<LabResultEntity>,
        pending: List<PendingSheetDelete>,
    ): List<LabResultEntity> {
        val blocked = pendingIdsForTab(pending, TAB_LAB_RESULTS)
        if (blocked.isEmpty()) return labs
        return labs.filterNot { it.labId.trim().lowercase() in blocked }
    }

    private fun esc(value: String): String = buildString(value.length) {
        for (ch in value) {
            when (ch) {
                '\\' -> append("\\\\")
                '\t' -> append("\\t")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                else -> append(ch)
            }
        }
    }

    private fun unesc(value: String): String = buildString(value.length) {
        var i = 0
        while (i < value.length) {
            val ch = value[i]
            if (ch == '\\' && i + 1 < value.length) {
                when (value[i + 1]) {
                    '\\' -> append('\\')
                    't' -> append('\t')
                    'n' -> append('\n')
                    'r' -> append('\r')
                    else -> append(value[i + 1])
                }
                i += 2
            } else {
                append(ch)
                i += 1
            }
        }
    }

    fun serialize(list: List<PendingSheetDelete>): String {
        if (list.isEmpty()) return ""
        return list.joinToString(RECORD_SEP) { item ->
            listOf(
                esc(item.tabName),
                esc(item.key),
                esc(item.dateIso),
                esc(item.mealType),
                esc(item.name),
                item.calories.toString(),
                esc(item.recordId),
                item.count.coerceAtLeast(1).toString(),
            ).joinToString(FIELD_SEP)
        }
    }

    fun deserialize(raw: String?): List<PendingSheetDelete> {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isBlank()) return emptyList()
        val out = mutableListOf<PendingSheetDelete>()
        for (line in trimmed.split(RECORD_SEP)) {
            if (line.isBlank()) continue
            val parts = line.split(FIELD_SEP)
            if (parts.size < 8) continue
            val tabName = unesc(parts[0])
            val key = unesc(parts[1])
            if (tabName.isBlank() || key.isBlank()) continue
            out.add(
                PendingSheetDelete(
                    tabName = tabName,
                    key = key,
                    dateIso = unesc(parts[2]),
                    mealType = unesc(parts[3]),
                    name = unesc(parts[4]),
                    calories = parts[5].toIntOrNull() ?: 0,
                    recordId = unesc(parts[6]),
                    count = (parts[7].toIntOrNull() ?: 1).coerceAtLeast(1),
                )
            )
        }
        return out
    }
}
