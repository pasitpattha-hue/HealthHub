package com.example.domain

import com.example.data.local.LabResultEntity
import com.example.data.local.MedicalVisitEntity
import com.example.data.local.MedicationEntity
import com.example.data.local.MicrocycleWorkoutEntity
import com.example.data.local.VaccineEntity

data class YearlyRolloverPlan(
    val fromYear: Int,
    val toYear: Int,
    val targetWorkbookName: String,
    val carriedGymTemplates: List<MicrocycleWorkoutEntity>,
    val carriedOngoingMeds: List<MedicationEntity>,
    val carriedVaccines: List<VaccineEntity>,
    val carriedLabBaselines: List<LabResultEntity>,
    val targetYearMedicalVisits: List<MedicalVisitEntity>
)

/**
 * Manages HealthHub Yearly Rollover (`YYYY_HealthHub` -> `(YYYY+1)_HealthHub`),
 * carrying over WeeklyPlan templates, ongoing Medications, Vaccine history,
 * ICE Profile, and latest Lab Baselines while starting fresh daily logs.
 */
object YearlyRolloverManager {

    fun workbookNameForYear(year: Int): String = "${year}_HealthHub"

    fun extractLatestLabBaselines(labResults: List<LabResultEntity>): List<LabResultEntity> {
        val latest = LinkedHashMap<String, LabResultEntity>()
        for (lab in labResults) {
            val key = lab.metricName.trim().lowercase()
            if (key.isBlank()) continue
            val existing = latest[key]
            if (existing == null || lab.date >= existing.date) {
                latest[key] = lab
            }
        }
        return latest.values.toList()
    }

    fun buildRolloverPlan(
        fromYear: Int,
        toYear: Int,
        gymExercises: List<MicrocycleWorkoutEntity>,
        medications: List<MedicationEntity>,
        vaccines: List<VaccineEntity>,
        labResults: List<LabResultEntity>,
        medicalVisits: List<MedicalVisitEntity>
    ): YearlyRolloverPlan {
        val targetPrefix = "$toYear-"
        val resetGymTemplates = gymExercises.map {
            it.copy(completedSets = 0, isCompleted = false)
        }
        val ongoingMeds = medications.filter { it.isOngoing }
        val labBaselines = extractLatestLabBaselines(labResults)
        val targetVisits = medicalVisits.filter { it.date.startsWith(targetPrefix) }

        return YearlyRolloverPlan(
            fromYear = fromYear,
            toYear = toYear,
            targetWorkbookName = workbookNameForYear(toYear),
            carriedGymTemplates = resetGymTemplates,
            carriedOngoingMeds = ongoingMeds,
            carriedVaccines = vaccines,
            carriedLabBaselines = labBaselines,
            targetYearMedicalVisits = targetVisits
        )
    }
}
