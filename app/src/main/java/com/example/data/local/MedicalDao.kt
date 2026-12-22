package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MedicalDao {
    // Medical Visits
    @Query("SELECT * FROM medical_visits ORDER BY date DESC, id DESC")
    fun getAllMedicalVisits(): Flow<List<MedicalVisitEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMedicalVisit(visit: MedicalVisitEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMedicalVisits(visits: List<MedicalVisitEntity>)

    @Query("SELECT * FROM medical_visits WHERE id = :id LIMIT 1")
    suspend fun getMedicalVisitById(id: Long): MedicalVisitEntity?

    @Query("DELETE FROM medical_visits WHERE id = :id")
    suspend fun deleteMedicalVisitById(id: Long)

    @Query("DELETE FROM medical_visits")
    suspend fun deleteAllMedicalVisits()

    // Medications
    @Query("SELECT * FROM medications ORDER BY isOngoing DESC, startDate DESC, id DESC")
    fun getAllMedications(): Flow<List<MedicationEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMedication(med: MedicationEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMedications(meds: List<MedicationEntity>)

    @Query("SELECT * FROM medications WHERE id = :id LIMIT 1")
    suspend fun getMedicationById(id: Long): MedicationEntity?

    @Query("DELETE FROM medications WHERE id = :id")
    suspend fun deleteMedicationById(id: Long)

    @Query("DELETE FROM medications")
    suspend fun deleteAllMedications()

    // Vaccines
    @Query("SELECT * FROM vaccines ORDER BY dateAdministered DESC, id DESC")
    fun getAllVaccines(): Flow<List<VaccineEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVaccine(vaccine: VaccineEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVaccines(vaccines: List<VaccineEntity>)

    @Query("SELECT * FROM vaccines WHERE id = :id LIMIT 1")
    suspend fun getVaccineById(id: Long): VaccineEntity?

    @Query("DELETE FROM vaccines WHERE id = :id")
    suspend fun deleteVaccineById(id: Long)

    @Query("DELETE FROM vaccines")
    suspend fun deleteAllVaccines()

    @Query("DELETE FROM vaccines WHERE vaccineId LIKE '%DEMO%'")
    suspend fun deleteDemoVaccines()

    // Lab Results
    @Query("SELECT * FROM lab_results ORDER BY date DESC, id DESC")
    fun getAllLabResults(): Flow<List<LabResultEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLabResult(lab: LabResultEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLabResults(labs: List<LabResultEntity>)

    @Query("SELECT * FROM lab_results WHERE id = :id LIMIT 1")
    suspend fun getLabResultById(id: Long): LabResultEntity?

    @Query("DELETE FROM lab_results WHERE id = :id")
    suspend fun deleteLabResultById(id: Long)

    @Query("DELETE FROM lab_results")
    suspend fun deleteAllLabResults()

    // ICE Profile (2-Sec Offline Emergency Card)
    @Query("SELECT * FROM ice_profile WHERE id = 1 LIMIT 1")
    fun getIceProfile(): Flow<IceProfileEntity?>

    @Query("SELECT * FROM ice_profile WHERE id = 1 LIMIT 1")
    suspend fun getIceProfileOnce(): IceProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertIceProfile(profile: IceProfileEntity)
}
