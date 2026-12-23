package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/**
 * DAO for Daily Logs (`daily_logs`).
 */
@Dao
interface DailyLogDao {
    @Query("SELECT * FROM daily_logs WHERE date LIKE '20__-__-__' ORDER BY date DESC LIMIT 60")
    fun getRecentDailyLogs(): Flow<List<DailyLogEntity>>

    @Query("SELECT * FROM daily_logs WHERE date = :date LIMIT 1")
    suspend fun getDailyLogByDate(date: String): DailyLogEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDailyLog(log: DailyLogEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDailyLogs(logs: List<DailyLogEntity>)

    @Query("DELETE FROM daily_logs")
    suspend fun deleteAllDailyLogs()

    @Query("SELECT * FROM daily_logs WHERE isSynced = 0")
    suspend fun getUnsyncedDailyLogs(): List<DailyLogEntity>

    @Query("UPDATE daily_logs SET isSynced = 1 WHERE date = :date")
    suspend fun markDailyLogSynced(date: String)
}

/**
 * DAO for Nutrition & Meal Entries (`nutrition_entries`).
 */
@Dao
interface NutritionDao {
    @Query("SELECT * FROM nutrition_entries WHERE date = :date ORDER BY timestamp DESC")
    fun getNutritionEntriesForDate(date: String): Flow<List<NutritionEntryEntity>>

    @Query("SELECT * FROM nutrition_entries ORDER BY date DESC, timestamp DESC")
    fun getAllNutritionEntries(): Flow<List<NutritionEntryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNutritionEntry(entry: NutritionEntryEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNutritionEntries(entries: List<NutritionEntryEntity>)

    @Query("SELECT * FROM nutrition_entries WHERE id = :id LIMIT 1")
    suspend fun getNutritionEntryById(id: Long): NutritionEntryEntity?

    @Query("DELETE FROM nutrition_entries WHERE id = :id")
    suspend fun deleteNutritionEntryById(id: Long)

    @Query("DELETE FROM nutrition_entries")
    suspend fun deleteAllNutritionEntries()

    @Query("DELETE FROM nutrition_entries WHERE isSynced = 1")
    suspend fun deleteSyncedNutritionEntries()

    @Query("SELECT * FROM nutrition_entries WHERE isSynced = 0")
    suspend fun getUnsyncedNutritionEntries(): List<NutritionEntryEntity>

    @Query("UPDATE nutrition_entries SET isSynced = 1 WHERE id = :id")
    suspend fun markNutritionEntrySynced(id: Long)
}

/**
 * DAO for Microcycle Workouts (`microcycle_workouts`) and Cardio/Telemetry Workouts (`workouts`).
 */
@Dao
interface WorkoutDao {
    @Query("SELECT * FROM microcycle_workouts WHERE dayCode = :dayCode ORDER BY id ASC")
    fun getMicrocycleWorkoutsForDay(dayCode: String): Flow<List<MicrocycleWorkoutEntity>>

    @Query("SELECT * FROM microcycle_workouts ORDER BY dayCode ASC, id ASC")
    fun getAllMicrocycleWorkouts(): Flow<List<MicrocycleWorkoutEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMicrocycleWorkout(workout: MicrocycleWorkoutEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMicrocycleWorkouts(workouts: List<MicrocycleWorkoutEntity>)

    @Update
    suspend fun updateMicrocycleWorkout(workout: MicrocycleWorkoutEntity)

    @Query("DELETE FROM microcycle_workouts")
    suspend fun deleteAllMicrocycleWorkouts()

    @Query("SELECT * FROM microcycle_workouts WHERE isSynced = 0")
    suspend fun getUnsyncedMicrocycleWorkouts(): List<MicrocycleWorkoutEntity>

    @Query("UPDATE microcycle_workouts SET isSynced = 1 WHERE id = :id")
    suspend fun markMicrocycleWorkoutSynced(id: Long)

    // Cardio / Watch Workout Telemetry
    @Query("SELECT * FROM workouts ORDER BY date DESC, id DESC")
    fun getAllWorkouts(): Flow<List<WorkoutEntity>>

    @Query("SELECT * FROM workouts WHERE date = :date ORDER BY id DESC")
    fun getWorkoutsForDate(date: String): Flow<List<WorkoutEntity>>

    @Query("SELECT * FROM workouts WHERE date = :date ORDER BY id DESC")
    suspend fun getWorkoutsForDateOnce(date: String): List<WorkoutEntity>

    @Query("SELECT * FROM workouts ORDER BY date DESC, id DESC")
    suspend fun getAllWorkoutsOnce(): List<WorkoutEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWorkout(workout: WorkoutEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWorkouts(workouts: List<WorkoutEntity>)

    @Query("DELETE FROM workouts")
    suspend fun deleteAllWorkouts()

    @Query("DELETE FROM workouts WHERE isSynced = 1")
    suspend fun deleteSyncedWorkouts()

    @Query("SELECT * FROM workouts WHERE isSynced = 0")
    suspend fun getUnsyncedWorkouts(): List<WorkoutEntity>

    @Query("UPDATE workouts SET isSynced = 1 WHERE id = :id")
    suspend fun markWorkoutSynced(id: Long)

    @Query("DELETE FROM workouts WHERE id = :id")
    suspend fun deleteWorkoutById(id: Long)
}

/**
 * Unified DAO for Body Composition, Sleep Telemetry, Settings, and cross-table access.
 */
@Dao
interface HealthDao {
    @Query("SELECT * FROM body_comp ORDER BY date DESC, id DESC")
    fun getAllBodyComp(): Flow<List<BodyCompEntity>>

    @Query("SELECT * FROM body_comp WHERE date = :date ORDER BY id DESC")
    suspend fun getBodyCompForDateOnce(date: String): List<BodyCompEntity>

    @Query("SELECT * FROM body_comp ORDER BY date DESC, id DESC")
    suspend fun getAllBodyCompOnce(): List<BodyCompEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBodyComp(entity: BodyCompEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBodyComps(entities: List<BodyCompEntity>)

    @Query("DELETE FROM body_comp")
    suspend fun deleteAllBodyComp()

    @Query("DELETE FROM body_comp WHERE isSynced = 1")
    suspend fun deleteSyncedBodyComp()

    @Query("SELECT * FROM body_comp WHERE isSynced = 0")
    suspend fun getUnsyncedBodyComp(): List<BodyCompEntity>

    @Query("UPDATE body_comp SET isSynced = 1 WHERE id = :id")
    suspend fun markBodyCompSynced(id: Long)

    @Query("DELETE FROM body_comp WHERE id = :id")
    suspend fun deleteBodyCompById(id: Long)

    @Query("SELECT * FROM sleep_records ORDER BY date DESC, id DESC")
    fun getAllSleep(): Flow<List<SleepEntity>>

    @Query("SELECT * FROM sleep_records WHERE date = :date ORDER BY id DESC LIMIT 1")
    suspend fun getSleepForDateOnce(date: String): SleepEntity?

    @Query("SELECT * FROM sleep_records ORDER BY date DESC, id DESC")
    suspend fun getAllSleepOnce(): List<SleepEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSleep(entity: SleepEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSleeps(entities: List<SleepEntity>)

    @Query("DELETE FROM sleep_records")
    suspend fun deleteAllSleep()

    @Query("DELETE FROM sleep_records WHERE isSynced = 1")
    suspend fun deleteSyncedSleep()

    @Query("SELECT * FROM sleep_records WHERE isSynced = 0")
    suspend fun getUnsyncedSleep(): List<SleepEntity>

    @Query("UPDATE sleep_records SET isSynced = 1 WHERE id = :id")
    suspend fun markSleepSynced(id: Long)

    @Query("DELETE FROM sleep_records WHERE id = :id")
    suspend fun deleteSleepById(id: Long)

    @Query("SELECT value FROM settings WHERE `key` = :key LIMIT 1")
    suspend fun getSetting(key: String): String?

    @Query("SELECT value FROM settings WHERE `key` = :key LIMIT 1")
    fun getSettingFlow(key: String): Flow<String?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun setSetting(setting: SettingEntity)
}
