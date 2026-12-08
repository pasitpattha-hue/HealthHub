package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "medical_visits",
    indices = [Index(value = ["date"]), Index(value = ["visitId"], unique = true)]
)
data class MedicalVisitEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val visitId: String,
    val date: String, // YYYY-MM-DD
    val hospital: String,
    val doctor: String = "",
    val symptoms: String = "",
    val diagnosis: String = "",
    val totalCost: Double = 0.0,
    val insuranceClaimStatus: String = "none", // none|pending|approved|rejected
    val claimAmount: Double = 0.0,
    val netOutOfPocket: Double = 0.0,
    val claimReceivedDate: String = "",
    val externalRefId: String = "",
    val claimRefId: String = "",
    val attachmentDriveUrl: String = "",
    val followUpDate: String = "",
    val notes: String = "",
    val isSynced: Boolean = true
)

@Entity(
    tableName = "medications",
    indices = [Index(value = ["medId"], unique = true)]
)
data class MedicationEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val medId: String,
    val name: String,
    val dosage: String = "",
    val schedule: String = "",
    val startDate: String = "",
    val endDate: String = "",
    val isOngoing: Boolean = true,
    val linkedVisitId: String = "",
    val cost: Double = 0.0,
    val notes: String = "",
    val isSynced: Boolean = true
)

@Entity(
    tableName = "vaccines",
    indices = [Index(value = ["vaccineId"], unique = true), Index(value = ["nextBoosterDate"])]
)
data class VaccineEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val vaccineId: String,
    val name: String,
    val doseNumber: Int = 1,
    val dateAdministered: String,
    val hospital: String = "",
    val nextBoosterDate: String = "",
    val lotNumber: String = "",
    val cost: Double = 0.0,
    val externalRefId: String = "",
    val isSynced: Boolean = true
)

@Entity(
    tableName = "lab_results",
    indices = [Index(value = ["labId"], unique = true), Index(value = ["date"])]
)
data class LabResultEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val labId: String,
    val date: String,
    val facility: String = "",
    val metricName: String,
    val value: Double,
    val unit: String = "",
    val refMin: Double = 0.0,
    val refMax: Double = 0.0,
    val status: String = "normal", // normal|borderline|abnormal
    val isSynced: Boolean = true
)

@Entity(tableName = "ice_profile")
data class IceProfileEntity(
    @PrimaryKey
    val id: Int = 1,
    val bloodType: String = "O+",
    val drugAllergies: String = "ไม่มีประวัติแพ้ยา (None known)",
    val foodAllergies: String = "ไม่มี (None)",
    val chronicConditions: String = "ไม่มีโรคประจำตัว (None)",
    val emergencyContactName: String = "ผู้ติดต่อฉุกเฉิน (Demo Contact)",
    val emergencyContactPhone: String = "080-000-0000",
    val insurancePolicyNo: String = "HEALTH-DEMO-2026",
    val insuranceHotline: String = "1766",
    val socialSecurityHospital: String = "โรงพยาบาลตามสิทธิ (Demo Hospital)",
    val updatedAt: Long = System.currentTimeMillis()
)
