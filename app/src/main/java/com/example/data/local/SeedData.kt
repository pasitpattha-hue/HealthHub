package com.example.data.local

/**
 * Synthetic dummy dataset for initial preview and unit tests.
 */
object SeedData {
    val initialDailySummaries = listOf(
        DailyLogEntity(
            date = "2026-10-23",
            intakeKcal = 2030,
            carbsG = 210,
            fatG = 65,
            proteinG = 135,
            sodiumMg = 1950,
            sugarG = 22.0,
            activeBurnKcal = 250,
            workoutTitle = "Zone 2 Run (Demo)",
            weightKg = 70.0,
            weightSource = "Smart Scale",
            smmKg = 30.5,
            bodyFatPct = 18.5,
            aptCm = 8.0,
            sleepHrvMs = 75,
            sleepScore = 85
        ),
        DailyLogEntity(
            date = "2026-10-22",
            intakeKcal = 2100,
            carbsG = 220,
            fatG = 68,
            proteinG = 140,
            sodiumMg = 2050,
            sugarG = 18.0,
            activeBurnKcal = 300,
            workoutTitle = "Strength Training (Demo)",
            weightKg = 70.1,
            weightSource = "Smart Scale",
            smmKg = 30.5,
            bodyFatPct = 18.6,
            aptCm = 8.0,
            sleepHrvMs = 74,
            sleepScore = 84
        ),
        DailyLogEntity(
            date = "2026-10-21",
            intakeKcal = 1950,
            carbsG = 200,
            fatG = 60,
            proteinG = 130,
            sodiumMg = 1800,
            sugarG = 15.0,
            activeBurnKcal = 0,
            workoutTitle = "พัก (Rest Day)",
            weightKg = 70.2,
            weightSource = "Smart Scale",
            smmKg = 30.4,
            bodyFatPct = 18.7,
            aptCm = 8.1,
            sleepHrvMs = 76,
            sleepScore = 86
        ),
        DailyLogEntity(
            date = "2026-10-20",
            intakeKcal = 2200,
            carbsG = 235,
            fatG = 70,
            proteinG = 145,
            sodiumMg = 2100,
            sugarG = 24.0,
            activeBurnKcal = 320,
            workoutTitle = "Mobility & Core (Demo)",
            weightKg = 70.3,
            weightSource = "Smart Scale",
            smmKg = 30.4,
            bodyFatPct = 18.7,
            aptCm = 8.1,
            sleepHrvMs = 73,
            sleepScore = 83
        ),
        DailyLogEntity(
            date = "2026-10-19",
            intakeKcal = 2050,
            carbsG = 215,
            fatG = 64,
            proteinG = 138,
            sodiumMg = 1900,
            sugarG = 20.0,
            activeBurnKcal = 410,
            workoutTitle = "Tempo Run (Demo)",
            weightKg = 70.4,
            weightSource = "Smart Scale",
            smmKg = 30.3,
            bodyFatPct = 18.8,
            aptCm = 8.2,
            sleepHrvMs = 77,
            sleepScore = 88
        ),
        DailyLogEntity(
            date = "2026-10-18",
            intakeKcal = 1980,
            carbsG = 205,
            fatG = 62,
            proteinG = 132,
            sodiumMg = 1850,
            sugarG = 19.0,
            activeBurnKcal = 0,
            workoutTitle = "พัก (Rest Day)",
            weightKg = 70.5,
            weightSource = "Smart Scale",
            smmKg = 30.3,
            bodyFatPct = 18.9,
            aptCm = 8.2,
            sleepHrvMs = 75,
            sleepScore = 85
        ),
        DailyLogEntity(
            date = "2026-10-17",
            intakeKcal = 2300,
            carbsG = 250,
            fatG = 72,
            proteinG = 142,
            sodiumMg = 2200,
            sugarG = 25.0,
            activeBurnKcal = 480,
            workoutTitle = "Long Run (Demo)",
            weightKg = 70.6,
            weightSource = "Smart Scale",
            smmKg = 30.2,
            bodyFatPct = 19.0,
            aptCm = 8.2,
            sleepHrvMs = 72,
            sleepScore = 82
        )
    )

    val initialMeals = listOf(
        NutritionEntryEntity(
            date = "2026-10-23",
            mealType = "มื้อเช้า",
            name = "ข้าวโอ๊ต + ไข่ต้ม + นมถั่วเหลือง (Demo)",
            calories = 480,
            proteinG = 28.0,
            carbsG = 58.0,
            fatG = 14.0,
            sodiumMg = 380,
            note = "ตัวอย่างมื้อเช้า"
        ),
        NutritionEntryEntity(
            date = "2026-10-23",
            mealType = "มื้อกลางวัน",
            name = "ข้าวกล้องอกไก่ย่าง + ผักต้ม (Demo)",
            calories = 650,
            proteinG = 48.0,
            carbsG = 74.0,
            fatG = 16.0,
            sodiumMg = 620,
            note = "ตัวอย่างมื้อกลางวัน"
        ),
        NutritionEntryEntity(
            date = "2026-10-23",
            mealType = "มื้อเย็น",
            name = "สลัดปลาแซลมอนย่าง + ขนมปังโฮลวีต (Demo)",
            calories = 600,
            proteinG = 42.0,
            carbsG = 48.0,
            fatG = 24.0,
            sodiumMg = 650,
            note = "ตัวอย่างมื้อเย็น"
        ),
        NutritionEntryEntity(
            date = "2026-10-23",
            mealType = "มื้อว่าง",
            name = "กรีกโยเกิร์ต + ผลไม้รวม (Demo)",
            calories = 300,
            proteinG = 17.0,
            carbsG = 30.0,
            fatG = 11.0,
            sodiumMg = 300,
            note = "ตัวอย่างมื้อว่าง"
        )
    )

    val initialGymExercises = listOf(
        MicrocycleWorkoutEntity(
            dayCode = "P-01",
            dayName = "Day 1 (Upper + Core)",
            sessionTitle = "Upper Push + Core Stability (Demo)",
            exerciseName = "Incline Dumbbell Press",
            setsReps = "3 Sets × 10 Reps",
            topWeightKg = 20.0,
            targetRpe = 7.5,
            restSeconds = 90,
            completedSets = 0,
            totalSets = 3,
            isCompleted = false
        ),
        MicrocycleWorkoutEntity(
            dayCode = "P-01",
            dayName = "Day 1 (Upper + Core)",
            sessionTitle = "Upper Push + Core Stability (Demo)",
            exerciseName = "Dead Bug Core Stability",
            setsReps = "3 Sets × 12 Reps/side",
            topWeightKg = 0.0,
            targetRpe = 7.0,
            restSeconds = 60,
            completedSets = 0,
            totalSets = 3,
            isCompleted = false
        )
    )

    val initialWorkouts = listOf(
        WorkoutEntity(
            date = "2026-10-23",
            type = "Zone 2 Run",
            title = "Easy Aerobic Run (Demo)",
            distanceKm = 4.5,
            durationMin = 32,
            activeBurnKcal = 250,
            avgHr = 138,
            elevationDPlus = 20,
            cadence = 166,
            gctMs = 230
        ),
        WorkoutEntity(
            date = "2026-10-22",
            type = "Strength Training",
            title = "Full Body Strength (Demo)",
            distanceKm = 0.0,
            durationMin = 45,
            activeBurnKcal = 300,
            avgHr = 124,
            elevationDPlus = 0,
            cadence = 0,
            gctMs = 0
        )
    )

    val initialBodyComp = listOf(
        BodyCompEntity(
            date = "2026-10-23",
            sourceDevice = "Smart Scale (Demo)",
            weightKg = 70.0,
            bodyFatPct = 18.5,
            smmKg = 30.5,
            waterPct = 58.0,
            aptCm = 8.0,
            visceralFat = 5
        ),
        BodyCompEntity(
            date = "2026-10-18",
            sourceDevice = "Smart Scale (Demo)",
            weightKg = 70.5,
            bodyFatPct = 18.9,
            smmKg = 30.3,
            waterPct = 57.6,
            aptCm = 8.2,
            visceralFat = 5
        )
    )

    val initialSleep = listOf(
        SleepEntity(
            date = "2026-10-23",
            durationHours = 7.5,
            sleepScore = 85,
            deepSleepPct = 22,
            avgHr = 54,
            avgHrvMs = 75
        ),
        SleepEntity(
            date = "2026-10-22",
            durationHours = 7.3,
            sleepScore = 84,
            deepSleepPct = 21,
            avgHr = 55,
            avgHrvMs = 74
        )
    )

    val initialMedicalVisits = listOf(
        MedicalVisitEntity(
            visitId = "MV-DEMO-01",
            date = "2026-10-12",
            hospital = "คลินิกเวชศาสตร์การกีฬา (Demo)",
            doctor = "นพ.ตัวอย่าง สุขภาพดี",
            symptoms = "ตรวจเช็กอาการปวดเข่าหลังวิ่งเทรล",
            diagnosis = "Mild Patellofemoral Strain",
            totalCost = 1850.0,
            insuranceClaimStatus = "approved",
            claimAmount = 1500.0,
            netOutOfPocket = 350.0,
            claimReceivedDate = "2026-10-20",
            externalRefId = "hh_visit_MV-DEMO-01",
            claimRefId = "hh_claim_MV-DEMO-01",
            followUpDate = "2027-01-15",
            notes = "กายภาพบำบัดและเสริมกล้ามเนื้อ Glute/VMO"
        )
    )

    val initialMedications = listOf(
        MedicationEntity(
            medId = "MED-DEMO-01",
            name = "Vitamin D3 2000 IU (Demo)",
            dosage = "1 แคปซูล",
            schedule = "วันละ 1 ครั้ง หลังอาหารเช้า",
            startDate = "2026-09-01",
            endDate = "",
            isOngoing = true,
            linkedVisitId = "",
            cost = 450.0,
            notes = "บำรุงกระดูกและภูมิคุ้มกัน"
        )
    )

    val initialVaccines = listOf(
        VaccineEntity(
            vaccineId = "VAX-DEMO-01",
            name = "Influenza 4 Strains (Demo)",
            doseNumber = 1,
            dateAdministered = "2026-10-01",
            hospital = "รพ.ตัวอย่าง เมดิคอล",
            nextBoosterDate = "2027-10-01",
            lotNumber = "DEMO-LOT-2026",
            cost = 890.0,
            externalRefId = "hh_vax_VAX-DEMO-01"
        )
    )

    val initialLabResults = listOf(
        LabResultEntity(
            labId = "LAB-DEMO-01",
            date = "2026-10-05",
            facility = "ศูนย์ตรวจสุขภาพ (Demo)",
            metricName = "HbA1c",
            value = 5.3,
            unit = "%",
            refMin = 4.0,
            refMax = 5.6,
            status = "normal"
        ),
        LabResultEntity(
            labId = "LAB-DEMO-02",
            date = "2026-10-05",
            facility = "ศูนย์ตรวจสุขภาพ (Demo)",
            metricName = "LDL",
            value = 112.0,
            unit = "mg/dL",
            refMin = 0.0,
            refMax = 130.0,
            status = "normal"
        ),
        LabResultEntity(
            labId = "LAB-DEMO-03",
            date = "2026-10-05",
            facility = "ศูนย์ตรวจสุขภาพ (Demo)",
            metricName = "HDL",
            value = 62.0,
            unit = "mg/dL",
            refMin = 40.0,
            refMax = 100.0,
            status = "normal"
        ),
        LabResultEntity(
            labId = "LAB-DEMO-04",
            date = "2026-10-05",
            facility = "ศูนย์ตรวจสุขภาพ (Demo)",
            metricName = "FBS",
            value = 88.0,
            unit = "mg/dL",
            refMin = 70.0,
            refMax = 99.0,
            status = "normal"
        )
    )

    val initialIceProfile = IceProfileEntity(
        id = 1,
        bloodType = "O+",
        drugAllergies = "ไม่มีประวัติแพ้ยา (None known)",
        foodAllergies = "ไม่มี (None)",
        chronicConditions = "ไม่มีโรคประจำตัว (None)",
        emergencyContactName = "ผู้ติดต่อฉุกเฉิน (Demo Contact)",
        emergencyContactPhone = "080-000-0000",
        insurancePolicyNo = "HEALTH-DEMO-2026",
        insuranceHotline = "1766",
        socialSecurityHospital = "โรงพยาบาลตามสิทธิ (Demo Hospital)"
    )
}
