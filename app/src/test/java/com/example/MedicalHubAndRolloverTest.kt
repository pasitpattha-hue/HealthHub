package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.IceProfileEntity
import com.example.data.local.LabResultEntity
import com.example.data.local.MedicalVisitEntity
import com.example.data.local.MedicationEntity
import com.example.data.local.MicrocycleWorkoutEntity
import com.example.data.local.VaccineEntity
import com.example.data.remote.GoogleAppsScriptService
import com.example.domain.HubOutboxGenerator
import com.example.domain.YearlyRolloverManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MedicalHubAndRolloverTest {

    @Test
    fun medicalDaoStoresAndQueriesAllFiveClinicalTables() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = AppDatabase.buildInMemory(context)
        val dao = db.medicalDao()

        dao.insertMedicalVisit(
            MedicalVisitEntity(
                visitId = "MV-T1",
                date = "2026-12-05",
                hospital = "รพ.ตัวอย่าง",
                diagnosis = "Annual Checkup",
                totalCost = 2200.50,
                insuranceClaimStatus = "approved",
                claimAmount = 1700.25,
                netOutOfPocket = 500.25
            )
        )
        dao.insertMedication(
            MedicationEntity(
                medId = "MED-T1",
                name = "Omega-3",
                dosage = "1000mg",
                schedule = "Daily",
                startDate = "2026-11-01",
                isOngoing = true,
                cost = 350.0
            )
        )
        dao.insertVaccine(
            VaccineEntity(
                vaccineId = "VAX-T1",
                name = "Influenza",
                doseNumber = 1,
                dateAdministered = "2026-10-15",
                nextBoosterDate = "2027-10-15",
                cost = 890.0
            )
        )
        dao.insertLabResult(
            LabResultEntity(
                labId = "LAB-T1",
                date = "2026-12-01",
                facility = "Demo Lab",
                metricName = "HbA1c",
                value = 5.3,
                unit = "%",
                refMin = 4.0,
                refMax = 5.6,
                status = "normal"
            )
        )
        dao.upsertIceProfile(IceProfileEntity(id = 1, bloodType = "AB+", emergencyContactPhone = "081-111-2222"))

        assertEquals(1, dao.getAllMedicalVisits().first().size)
        assertEquals(1, dao.getAllMedications().first().size)
        assertEquals(1, dao.getAllVaccines().first().size)
        assertEquals(1, dao.getAllLabResults().first().size)
        val ice = dao.getIceProfileOnce()
        assertNotNull(ice)
        assertEquals("AB+", ice?.bloodType)

        db.close()
    }

    @Test
    fun hubOutboxAndUpcomingObligationsMatchSharedContract() {
        val visit = MedicalVisitEntity(
            visitId = "MV-99",
            date = "2026-12-05",
            hospital = "Demo Medical",
            diagnosis = "Physio",
            totalCost = 1500.5,
            insuranceClaimStatus = "approved",
            claimAmount = 1200.25,
            netOutOfPocket = HubOutboxGenerator.computeNetOutOfPocket(1500.5, "approved", 1200.25),
            claimReceivedDate = "2026-12-10",
            followUpDate = "2027-01-10"
        )
        assertEquals(300.25, visit.netOutOfPocket, 0.001)

        val vax = VaccineEntity(
            vaccineId = "VAX-99",
            name = "Tdap",
            doseNumber = 1,
            dateAdministered = "2026-11-01",
            nextBoosterDate = "2027-02-01",
            cost = 950.0
        )

        val events = HubOutboxGenerator.buildHubOutbox(listOf(visit), emptyList(), listOf(vax))
        assertEquals(3, events.size)
        val expenseEvent = events.first { it.externalRefId == "hh_visit_MV-99" }
        assertEquals("health_hub", expenseEvent.sourceApp)
        assertEquals("health_insurance", expenseEvent.taxCategory)
        assertEquals("pending_review", expenseEvent.status)
        assertEquals(1500.5, expenseEvent.amount, 0.001)

        val claimIncome = events.first { it.externalRefId == "hh_claim_MV-99" }
        assertEquals("income", claimIncome.type)
        assertEquals(1200.25, claimIncome.amount, 0.001)

        val obligations = HubOutboxGenerator.buildUpcomingObligations(
            vaccines = listOf(vax),
            visits = listOf(visit),
            todayIso = "2026-12-20"
        )
        assertEquals(2, obligations.size)
        assertEquals("hh_followup_MV-99", obligations[0].obligationId)
        assertEquals(21, obligations[0].remainingDays)
        assertEquals("hh_vax_booster_VAX-99", obligations[1].obligationId)
    }

    @Test
    fun yearlyRolloverCarriesOngoingMedsVaccinesGymTemplatesAndLabBaselines() {
        val plan = YearlyRolloverManager.buildRolloverPlan(
            fromYear = 2026,
            toYear = 2027,
            gymExercises = listOf(
                MicrocycleWorkoutEntity(dayCode = "P-01", dayName = "Sun", sessionTitle = "Push", exerciseName = "Press", completedSets = 3, isCompleted = true)
            ),
            medications = listOf(
                MedicationEntity(medId = "M1", name = "Ongoing", isOngoing = true),
                MedicationEntity(medId = "M2", name = "ShortCourse", isOngoing = false)
            ),
            vaccines = listOf(VaccineEntity(vaccineId = "V1", name = "Flu", dateAdministered = "2026-10-01")),
            labResults = listOf(
                LabResultEntity(labId = "L1", date = "2026-03-01", metricName = "LDL", value = 125.0),
                LabResultEntity(labId = "L2", date = "2026-11-01", metricName = "LDL", value = 108.0)
            ),
            medicalVisits = listOf(MedicalVisitEntity(visitId = "MV1", date = "2026-10-01", hospital = "Clinic"))
        )

        assertEquals("2027_HealthHub", plan.targetWorkbookName)
        assertEquals(1, plan.carriedGymTemplates.size)
        assertEquals(false, plan.carriedGymTemplates.first().isCompleted)
        assertEquals(1, plan.carriedOngoingMeds.size)
        assertEquals("M1", plan.carriedOngoingMeds.first().medId)
        assertEquals(1, plan.carriedVaccines.size)
        assertEquals(1, plan.carriedLabBaselines.size)
        assertEquals(108.0, plan.carriedLabBaselines.first().value, 0.001)
        assertEquals(0, plan.targetYearMedicalVisits.size)
    }

    @Test
    fun medicalCsvParsersHandleExcelSerialAndSlashDates() {
        val gas = GoogleAppsScriptService()
        val visitsCsv = "visitId,date,hospital,doctor,symptoms,diagnosis,totalCost,insuranceClaimStatus,claimAmount\n" +
            "MV-1,46361.0,รพ.ตัวอย่าง,นพ.บี,ตรวจสุขภาพ,ปกติ,2000.50,approved,1500.25"
        val visits = gas.parseMedicalVisitsCsv(visitsCsv)
        assertEquals(1, visits.size)
        assertEquals("2026-12-05", visits.first().date)
        assertEquals(500.25, visits.first().netOutOfPocket, 0.001)

        val labsCsv = "labId,date,facility,metricName,value,unit,refMin,refMax,status\n" +
            "LAB-1,05/12/2026,Demo Lab,HbA1c,5.4,%,4.0,5.6,normal"
        val labs = gas.parseLabResultsCsv(labsCsv)
        assertEquals(1, labs.size)
        assertEquals("2026-12-05", labs.first().date)
    }
}
