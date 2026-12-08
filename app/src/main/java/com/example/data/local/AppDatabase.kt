package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        DailyLogEntity::class,
        NutritionEntryEntity::class,
        MicrocycleWorkoutEntity::class,
        WorkoutEntity::class,
        BodyCompEntity::class,
        SleepEntity::class,
        SettingEntity::class,
        MedicalVisitEntity::class,
        MedicationEntity::class,
        VaccineEntity::class,
        LabResultEntity::class,
        IceProfileEntity::class
    ],
    version = 7,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun dailyLogDao(): DailyLogDao
    abstract fun nutritionDao(): NutritionDao
    abstract fun workoutDao(): WorkoutDao
    abstract fun healthDao(): HealthDao
    abstract fun medicalDao(): MedicalDao

    companion object {
        const val DATABASE_NAME = "healthhub_database.db"

        @Volatile
        private var INSTANCE: AppDatabase? = null

        private fun getTableColumns(db: SupportSQLiteDatabase, tableName: String): Set<String> {
            val cols = mutableSetOf<String>()
            db.query("PRAGMA table_info(`$tableName`)").use { cursor ->
                val nameIndex = cursor.getColumnIndex("name")
                if (nameIndex >= 0) {
                    while (cursor.moveToNext()) {
                        cols.add(cursor.getString(nameIndex))
                    }
                }
            }
            return cols
        }

        private fun addColumnIfMissing(
            db: SupportSQLiteDatabase,
            tableName: String,
            columnName: String,
            columnDefinition: String
        ) {
            val existing = getTableColumns(db, tableName)
            if (existing.isNotEmpty() && !existing.contains(columnName)) {
                db.execSQL("ALTER TABLE `$tableName` ADD COLUMN `$columnName` $columnDefinition")
            }
        }

        private fun ensureSettingsTable(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `settings` (
                    `key` TEXT NOT NULL,
                    `value` TEXT NOT NULL,
                    PRIMARY KEY(`key`)
                )
                """.trimIndent()
            )
        }

        private fun migrateTablesToV5Schema(db: SupportSQLiteDatabase) {
            ensureSettingsTable(db)

            // 1. daily_logs: ensure sugarG is REAL and drop legacy waterPct column if present
            val dailyCols = getTableColumns(db, "daily_logs")
            if (dailyCols.isNotEmpty()) {
                val hasSugar = dailyCols.contains("sugarG")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `daily_logs_new` (
                        `date` TEXT NOT NULL,
                        `intakeKcal` INTEGER NOT NULL,
                        `carbsG` INTEGER NOT NULL,
                        `fatG` INTEGER NOT NULL,
                        `proteinG` INTEGER NOT NULL,
                        `sodiumMg` INTEGER NOT NULL,
                        `activeBurnKcal` INTEGER NOT NULL,
                        `workoutTitle` TEXT NOT NULL,
                        `weightKg` REAL NOT NULL,
                        `weightSource` TEXT NOT NULL,
                        `smmKg` REAL NOT NULL,
                        `bodyFatPct` REAL NOT NULL,
                        `aptCm` REAL NOT NULL,
                        `sleepHrvMs` INTEGER NOT NULL,
                        `sleepScore` INTEGER NOT NULL,
                        `sugarG` REAL NOT NULL,
                        `isSynced` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`date`)
                    )
                    """.trimIndent()
                )
                val sugarExpr = if (hasSugar) "CAST(`sugarG` AS REAL)" else "0.0"
                db.execSQL(
                    """
                    INSERT OR REPLACE INTO `daily_logs_new` (
                        `date`, `intakeKcal`, `carbsG`, `fatG`, `proteinG`, `sodiumMg`,
                        `activeBurnKcal`, `workoutTitle`, `weightKg`, `weightSource`,
                        `smmKg`, `bodyFatPct`, `aptCm`, `sleepHrvMs`, `sleepScore`,
                        `sugarG`, `isSynced`, `updatedAt`
                    )
                    SELECT
                        `date`, `intakeKcal`, `carbsG`, `fatG`, `proteinG`, `sodiumMg`,
                        `activeBurnKcal`, `workoutTitle`, `weightKg`, `weightSource`,
                        `smmKg`, `bodyFatPct`, `aptCm`, `sleepHrvMs`, `sleepScore`,
                        $sugarExpr, `isSynced`, `updatedAt`
                    FROM `daily_logs`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `daily_logs`")
                db.execSQL("ALTER TABLE `daily_logs_new` RENAME TO `daily_logs`")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_daily_logs_date` ON `daily_logs` (`date`)")
            }

            // 2. nutrition_entries: ensure mealType index and normalized v5 columns
            val nutritionCols = getTableColumns(db, "nutrition_entries")
            if (nutritionCols.isNotEmpty()) {
                val noteExpr = if (nutritionCols.contains("note")) "`note`" else "''"
                val tsExpr = if (nutritionCols.contains("timestamp")) "`timestamp`" else "0"
                val syncedExpr = if (nutritionCols.contains("isSynced")) "`isSynced`" else "1"
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `nutrition_entries_new` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `date` TEXT NOT NULL,
                        `mealType` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `calories` INTEGER NOT NULL,
                        `proteinG` REAL NOT NULL,
                        `carbsG` REAL NOT NULL,
                        `fatG` REAL NOT NULL,
                        `sodiumMg` INTEGER NOT NULL,
                        `note` TEXT NOT NULL,
                        `timestamp` INTEGER NOT NULL,
                        `isSynced` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `nutrition_entries_new` (
                        `id`, `date`, `mealType`, `name`, `calories`, `proteinG`,
                        `carbsG`, `fatG`, `sodiumMg`, `note`, `timestamp`, `isSynced`
                    )
                    SELECT
                        `id`, `date`, `mealType`, `name`, `calories`, `proteinG`,
                        `carbsG`, `fatG`, `sodiumMg`, $noteExpr, $tsExpr, $syncedExpr
                    FROM `nutrition_entries`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `nutrition_entries`")
                db.execSQL("ALTER TABLE `nutrition_entries_new` RENAME TO `nutrition_entries`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_nutrition_entries_date` ON `nutrition_entries` (`date`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_nutrition_entries_mealType` ON `nutrition_entries` (`mealType`)")
            }

            // 3. microcycle_workouts: map legacy columns (workingSets/rpe/coachCue) to v5 schema
            val microCols = getTableColumns(db, "microcycle_workouts")
            if (microCols.isNotEmpty() && !microCols.contains("setsReps")) {
                val setsRepsExpr = if (microCols.contains("workingSets")) "COALESCE(`workingSets`, '3 Sets × 10 Reps')" else "'3 Sets × 10 Reps'"
                val targetRpeExpr = if (microCols.contains("rpe")) "`rpe`" else "8.0"
                val notesExpr = if (microCols.contains("coachCue")) "COALESCE(`coachCue`, '')" else "''"
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `microcycle_workouts_new` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `dayCode` TEXT NOT NULL,
                        `dayName` TEXT NOT NULL,
                        `sessionTitle` TEXT NOT NULL,
                        `exerciseName` TEXT NOT NULL,
                        `setsReps` TEXT NOT NULL,
                        `topWeightKg` REAL NOT NULL,
                        `targetRpe` REAL NOT NULL,
                        `restSeconds` INTEGER NOT NULL,
                        `completedSets` INTEGER NOT NULL,
                        `totalSets` INTEGER NOT NULL,
                        `isCompleted` INTEGER NOT NULL,
                        `notes` TEXT NOT NULL,
                        `isSynced` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `microcycle_workouts_new` (
                        `id`, `dayCode`, `dayName`, `sessionTitle`, `exerciseName`,
                        `setsReps`, `topWeightKg`, `targetRpe`, `restSeconds`,
                        `completedSets`, `totalSets`, `isCompleted`, `notes`, `isSynced`
                    )
                    SELECT
                        `id`, `dayCode`, `dayName`, `sessionTitle`, `exerciseName`,
                        $setsRepsExpr, `topWeightKg`, $targetRpeExpr, 90,
                        `completedSets`, `totalSets`, `isCompleted`, $notesExpr, `isSynced`
                    FROM `microcycle_workouts`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `microcycle_workouts`")
                db.execSQL("ALTER TABLE `microcycle_workouts_new` RENAME TO `microcycle_workouts`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_microcycle_workouts_dayCode` ON `microcycle_workouts` (`dayCode`)")
            }

            // 4. workouts: map legacy category/activeKcal to type/activeBurnKcal
            val workoutCols = getTableColumns(db, "workouts")
            if (workoutCols.isNotEmpty() && !workoutCols.contains("activeBurnKcal")) {
                val typeExpr = if (workoutCols.contains("category")) "`category`" else "'Workout'"
                val burnExpr = if (workoutCols.contains("activeKcal")) "`activeKcal`" else "0"
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `workouts_new` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `date` TEXT NOT NULL,
                        `type` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `distanceKm` REAL NOT NULL,
                        `durationMin` INTEGER NOT NULL,
                        `activeBurnKcal` INTEGER NOT NULL,
                        `avgHr` INTEGER NOT NULL,
                        `elevationDPlus` INTEGER NOT NULL,
                        `cadence` INTEGER NOT NULL,
                        `gctMs` INTEGER NOT NULL,
                        `isSynced` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `workouts_new` (
                        `id`, `date`, `type`, `title`, `distanceKm`, `durationMin`,
                        `activeBurnKcal`, `avgHr`, `elevationDPlus`, `cadence`, `gctMs`, `isSynced`
                    )
                    SELECT
                        `id`, `date`, $typeExpr, `title`, `distanceKm`, `durationMin`,
                        $burnExpr, `avgHr`, `elevationDPlus`, `cadence`, `gctMs`, `isSynced`
                    FROM `workouts`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `workouts`")
                db.execSQL("ALTER TABLE `workouts_new` RENAME TO `workouts`")
            }

            // 5. body_comp: map legacy source -> sourceDevice
            val bodyCols = getTableColumns(db, "body_comp")
            if (bodyCols.isNotEmpty() && !bodyCols.contains("sourceDevice")) {
                val srcExpr = if (bodyCols.contains("source")) "`source`" else "'Scale'"
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `body_comp_new` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `date` TEXT NOT NULL,
                        `sourceDevice` TEXT NOT NULL,
                        `weightKg` REAL NOT NULL,
                        `bodyFatPct` REAL NOT NULL,
                        `smmKg` REAL NOT NULL,
                        `waterPct` REAL NOT NULL,
                        `aptCm` REAL NOT NULL,
                        `visceralFat` INTEGER NOT NULL,
                        `isSynced` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `body_comp_new` (
                        `id`, `date`, `sourceDevice`, `weightKg`, `bodyFatPct`,
                        `smmKg`, `waterPct`, `aptCm`, `visceralFat`, `isSynced`
                    )
                    SELECT
                        `id`, `date`, $srcExpr, `weightKg`, `bodyFatPct`,
                        `smmKg`, `waterPct`, `aptCm`, `visceralFat`, `isSynced`
                    FROM `body_comp`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `body_comp`")
                db.execSQL("ALTER TABLE `body_comp_new` RENAME TO `body_comp`")
            }

            // 6. sleep_records: map legacy score -> sleepScore
            val sleepCols = getTableColumns(db, "sleep_records")
            if (sleepCols.isNotEmpty() && !sleepCols.contains("sleepScore")) {
                val scoreExpr = if (sleepCols.contains("score")) "`score`" else "80"
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `sleep_records_new` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `date` TEXT NOT NULL,
                        `durationHours` REAL NOT NULL,
                        `sleepScore` INTEGER NOT NULL,
                        `deepSleepPct` INTEGER NOT NULL,
                        `avgHr` INTEGER NOT NULL,
                        `avgHrvMs` INTEGER NOT NULL,
                        `isSynced` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `sleep_records_new` (
                        `id`, `date`, `durationHours`, `sleepScore`,
                        `deepSleepPct`, `avgHr`, `avgHrvMs`, `isSynced`
                    )
                    SELECT
                        `id`, `date`, `durationHours`, $scoreExpr,
                        `deepSleepPct`, `avgHr`, `avgHrvMs`, `isSynced`
                    FROM `sleep_records`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `sleep_records`")
                db.execSQL("ALTER TABLE `sleep_records_new` RENAME TO `sleep_records`")
            }
        }

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                ensureSettingsTable(db)
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                ensureSettingsTable(db)
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_daily_logs_date` ON `daily_logs` (`date`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_nutrition_entries_date` ON `nutrition_entries` (`date`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_microcycle_workouts_dayCode` ON `microcycle_workouts` (`dayCode`)")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                migrateTablesToV5Schema(db)
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                migrateTablesToV5Schema(db)
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                addColumnIfMissing(db, "daily_logs", "fiberG", "REAL NOT NULL DEFAULT 0.0")
                addColumnIfMissing(db, "nutrition_entries", "sugarG", "REAL NOT NULL DEFAULT 0.0")
                addColumnIfMissing(db, "nutrition_entries", "fiberG", "REAL NOT NULL DEFAULT 0.0")
                addColumnIfMissing(db, "nutrition_entries", "micronutrientsJson", "TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `medical_visits` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `visitId` TEXT NOT NULL,
                        `date` TEXT NOT NULL,
                        `hospital` TEXT NOT NULL,
                        `doctor` TEXT NOT NULL,
                        `symptoms` TEXT NOT NULL,
                        `diagnosis` TEXT NOT NULL,
                        `totalCost` REAL NOT NULL,
                        `insuranceClaimStatus` TEXT NOT NULL,
                        `claimAmount` REAL NOT NULL,
                        `netOutOfPocket` REAL NOT NULL,
                        `claimReceivedDate` TEXT NOT NULL,
                        `externalRefId` TEXT NOT NULL,
                        `claimRefId` TEXT NOT NULL,
                        `attachmentDriveUrl` TEXT NOT NULL,
                        `followUpDate` TEXT NOT NULL,
                        `notes` TEXT NOT NULL,
                        `isSynced` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_medical_visits_date` ON `medical_visits` (`date`)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_medical_visits_visitId` ON `medical_visits` (`visitId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `medications` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `medId` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `dosage` TEXT NOT NULL,
                        `schedule` TEXT NOT NULL,
                        `startDate` TEXT NOT NULL,
                        `endDate` TEXT NOT NULL,
                        `isOngoing` INTEGER NOT NULL,
                        `linkedVisitId` TEXT NOT NULL,
                        `cost` REAL NOT NULL,
                        `notes` TEXT NOT NULL,
                        `isSynced` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_medications_medId` ON `medications` (`medId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `vaccines` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `vaccineId` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `doseNumber` INTEGER NOT NULL,
                        `dateAdministered` TEXT NOT NULL,
                        `hospital` TEXT NOT NULL,
                        `nextBoosterDate` TEXT NOT NULL,
                        `lotNumber` TEXT NOT NULL,
                        `cost` REAL NOT NULL,
                        `externalRefId` TEXT NOT NULL,
                        `isSynced` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_vaccines_vaccineId` ON `vaccines` (`vaccineId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_vaccines_nextBoosterDate` ON `vaccines` (`nextBoosterDate`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `lab_results` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `labId` TEXT NOT NULL,
                        `date` TEXT NOT NULL,
                        `facility` TEXT NOT NULL,
                        `metricName` TEXT NOT NULL,
                        `value` REAL NOT NULL,
                        `unit` TEXT NOT NULL,
                        `refMin` REAL NOT NULL,
                        `refMax` REAL NOT NULL,
                        `status` TEXT NOT NULL,
                        `isSynced` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_lab_results_labId` ON `lab_results` (`labId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_lab_results_date` ON `lab_results` (`date`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `ice_profile` (
                        `id` INTEGER NOT NULL,
                        `bloodType` TEXT NOT NULL,
                        `drugAllergies` TEXT NOT NULL,
                        `foodAllergies` TEXT NOT NULL,
                        `chronicConditions` TEXT NOT NULL,
                        `emergencyContactName` TEXT NOT NULL,
                        `emergencyContactPhone` TEXT NOT NULL,
                        `insurancePolicyNo` TEXT NOT NULL,
                        `insuranceHotline` TEXT NOT NULL,
                        `socialSecurityHospital` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
            }
        }

        val ALL_MIGRATIONS: Array<Migration> = arrayOf(
            MIGRATION_1_2,
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5,
            MIGRATION_5_6,
            MIGRATION_6_7
        )

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    DATABASE_NAME
                )
                    .addMigrations(*ALL_MIGRATIONS)
                    .build()
                INSTANCE = instance
                instance
            }
        }

        fun buildInMemory(context: Context): AppDatabase {
            return Room.inMemoryDatabaseBuilder(
                context.applicationContext,
                AppDatabase::class.java
            )
                .allowMainThreadQueries()
                .build()
        }
    }
}
