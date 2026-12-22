package com.example.ui.viewmodel

import android.app.Application
import com.example.data.health.PendingSheetDeletes
import com.example.data.health.VaccineReminderWorker
import com.example.data.remote.SheetRowDeleteResult
import com.example.data.local.IceProfileEntity
import com.example.data.local.LabResultEntity
import com.example.data.local.MedicalVisitEntity
import com.example.data.local.MedicationEntity
import com.example.data.local.VaccineEntity
import com.example.data.repository.HealthHubRepository
import com.example.domain.HubLedgerEvent
import com.example.domain.HubOutboxGenerator
import com.example.domain.UpcomingObligation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Manages Medical Visits, Medications, Vaccines (with WorkManager booster reminders),
 * Lab Results, 2-Sec Offline ICE Profile, Shared HUB_OUTBOX / UPCOMING_OBLIGATIONS,
 * and Yearly Rollover (`YYYY_HealthHub`).
 */
class MedicalRecordsDelegate(
    private val application: Application,
    private val scope: CoroutineScope,
    private val repository: HealthHubRepository,
    private val gasWebhookUrlProvider: () -> String,
    private val showSnackbar: (String) -> Unit
) {
    private val _activeYear = MutableStateFlow(2026)
    val activeYear: StateFlow<Int> = _activeYear.asStateFlow()

    val medicalVisits: StateFlow<List<MedicalVisitEntity>> = repository.getAllMedicalVisits()
        .stateIn(scope, SharingStarted.WhileSubscribed(5000), emptyList())

    val medications: StateFlow<List<MedicationEntity>> = repository.getAllMedications()
        .stateIn(scope, SharingStarted.WhileSubscribed(5000), emptyList())

    val vaccines: StateFlow<List<VaccineEntity>> = repository.getAllVaccines()
        .stateIn(scope, SharingStarted.WhileSubscribed(5000), emptyList())

    val labResults: StateFlow<List<LabResultEntity>> = repository.getAllLabResults()
        .stateIn(scope, SharingStarted.WhileSubscribed(5000), emptyList())

    val iceProfile: StateFlow<IceProfileEntity?> = repository.getIceProfile()
        .stateIn(scope, SharingStarted.WhileSubscribed(5000), null)

    val hubOutboxEvents: StateFlow<List<HubLedgerEvent>> = combine(
        medicalVisits,
        medications,
        vaccines,
        _activeYear
    ) { visits, meds, vax, year ->
        HubOutboxGenerator.buildHubOutbox(visits, meds, vax, sourceYear = year)
    }.stateIn(scope, SharingStarted.WhileSubscribed(5000), emptyList())

    val upcomingObligations: StateFlow<List<UpcomingObligation>> = combine(
        vaccines,
        medicalVisits
    ) { vax, visits ->
        HubOutboxGenerator.buildUpcomingObligations(vax, visits)
    }.stateIn(scope, SharingStarted.WhileSubscribed(5000), emptyList())

    suspend fun initialize(isRobolectric: Boolean) {
        repository.getSetting("active_year")?.toIntOrNull()?.let { _activeYear.value = it }
        if (!isRobolectric) {
            VaccineReminderWorker.scheduleDailyReminder(application)
        }
    }

    fun addMedicalVisit(visit: MedicalVisitEntity) {
        scope.launch {
            val net = HubOutboxGenerator.computeNetOutOfPocket(
                visit.totalCost,
                visit.insuranceClaimStatus,
                visit.claimAmount
            )
            val normalized = visit.copy(
                netOutOfPocket = net,
                externalRefId = visit.externalRefId.ifBlank { "hh_visit_${visit.visitId}" },
                claimRefId = visit.claimRefId.ifBlank { "hh_claim_${visit.visitId}" },
                isSynced = false
            )
            repository.saveMedicalVisit(normalized)
            repository.syncToGoogleSheets(
                webhookUrl = gasWebhookUrlProvider(),
                category = "MEDICAL_VISITS",
                title = normalized.hospital,
                details = mapOf(
                    "visitId" to normalized.visitId,
                    "date" to normalized.date,
                    "totalCost" to normalized.totalCost,
                    "claimStatus" to normalized.insuranceClaimStatus,
                    "claimAmount" to normalized.claimAmount,
                    "netOutOfPocket" to normalized.netOutOfPocket
                )
            )
            showSnackbar("🏥 บันทึกประวัติพบแพทย์: ${normalized.hospital}")
        }
    }

    fun deleteMedicalVisit(id: Long) {
        scope.launch {
            val entity = repository.getMedicalVisitById(id)
            repository.deleteMedicalVisit(id)
            val sheetRes = if (entity != null) {
                repository.deleteMedicalRowFromSheetOrQueue(PendingSheetDeletes.TAB_MEDICAL_VISITS, entity.visitId)
            } else {
                SheetRowDeleteResult.NOT_FOUND
            }
            showSnackbar(
                if (sheetRes == SheetRowDeleteResult.FAILED) {
                    "🗑️ ลบประวัติพบแพทย์ในเครื่องแล้ว (จะลบใน Google Sheets เมื่อซิงค์)"
                } else {
                    "🗑️ ลบประวัติพบแพทย์ออกจากเครื่องและ Google Sheets แล้ว"
                }
            )
        }
    }

    fun addMedication(med: MedicationEntity) {
        scope.launch {
            repository.saveMedication(med.copy(isSynced = false))
            showSnackbar("💊 บันทึกยา: ${med.name}")
        }
    }

    fun deleteMedication(id: Long) {
        scope.launch {
            val entity = repository.getMedicationById(id)
            repository.deleteMedication(id)
            val sheetRes = if (entity != null) {
                repository.deleteMedicalRowFromSheetOrQueue(PendingSheetDeletes.TAB_MEDICATIONS, entity.medId)
            } else {
                SheetRowDeleteResult.NOT_FOUND
            }
            showSnackbar(
                if (sheetRes == SheetRowDeleteResult.FAILED) {
                    "🗑️ ลบรายการยาในเครื่องแล้ว (จะลบใน Google Sheets เมื่อซิงค์)"
                } else {
                    "🗑️ ลบรายการยาออกจากเครื่องและ Google Sheets แล้ว"
                }
            )
        }
    }

    fun addVaccine(vaccine: VaccineEntity) {
        scope.launch {
            val normalized = vaccine.copy(
                externalRefId = vaccine.externalRefId.ifBlank { "hh_vax_${vaccine.vaccineId}" },
                isSynced = false
            )
            repository.saveVaccine(normalized)
            val isRobolectric = android.os.Build.FINGERPRINT.equals("robolectric", ignoreCase = true)
            if (!isRobolectric && normalized.nextBoosterDate.isNotBlank()) {
                VaccineReminderWorker.scheduleDailyReminder(application)
            }
            showSnackbar("💉 บันทึกวัคซีน: ${normalized.name}")
        }
    }

    fun deleteVaccine(id: Long) {
        scope.launch {
            val entity = repository.getVaccineById(id)
            repository.deleteVaccine(id)
            val sheetRes = if (entity != null) {
                repository.deleteMedicalRowFromSheetOrQueue(PendingSheetDeletes.TAB_VACCINES, entity.vaccineId)
            } else {
                SheetRowDeleteResult.NOT_FOUND
            }
            showSnackbar(
                if (sheetRes == SheetRowDeleteResult.FAILED) {
                    "🗑️ ลบรายการวัคซีนในเครื่องแล้ว (จะลบใน Google Sheets เมื่อซิงค์)"
                } else {
                    "🗑️ ลบรายการวัคซีนออกจากเครื่องและ Google Sheets แล้ว"
                }
            )
        }
    }

    fun addLabResult(lab: LabResultEntity) {
        scope.launch {
            repository.saveLabResult(lab.copy(isSynced = false))
            showSnackbar("🧪 บันทึกผลแล็บ: ${lab.metricName} = ${lab.value} ${lab.unit}")
        }
    }

    fun deleteLabResult(id: Long) {
        scope.launch {
            val entity = repository.getLabResultById(id)
            repository.deleteLabResult(id)
            val sheetRes = if (entity != null) {
                repository.deleteMedicalRowFromSheetOrQueue(PendingSheetDeletes.TAB_LAB_RESULTS, entity.labId)
            } else {
                SheetRowDeleteResult.NOT_FOUND
            }
            showSnackbar(
                if (sheetRes == SheetRowDeleteResult.FAILED) {
                    "🗑️ ลบผลตรวจแล็บในเครื่องแล้ว (จะลบใน Google Sheets เมื่อซิงค์)"
                } else {
                    "🗑️ ลบผลตรวจแล็บออกจากเครื่องและ Google Sheets แล้ว"
                }
            )
        }
    }

    fun saveIceProfile(profile: IceProfileEntity) {
        scope.launch {
            repository.saveIceProfile(profile.copy(id = 1, updatedAt = System.currentTimeMillis()))
            showSnackbar("🆘 บันทึกข้อมูลฉุกเฉิน ICE เรียบร้อยแล้ว (พร้อมใช้ออฟไลน์)")
        }
    }

    fun switchActiveYear(year: Int) {
        _activeYear.value = year
        scope.launch {
            repository.saveSetting("active_year", year.toString())
            showSnackbar("📅 เปลี่ยนปีฐานข้อมูลเป็น ${year}_HealthHub")
        }
    }

    fun executeYearlyRollover(targetYear: Int) {
        val fromYear = _activeYear.value
        scope.launch {
            val plan = repository.executeYearlyRollover(fromYear, targetYear)
            _activeYear.value = targetYear
            showSnackbar(
                "✅ Rollover สู่ ${plan.targetWorkbookName} สำเร็จ (ยาต่อเนื่อง ${plan.carriedOngoingMeds.size}, วัคซีน ${plan.carriedVaccines.size}, Lab Baselines ${plan.carriedLabBaselines.size})"
            )
        }
    }
}
