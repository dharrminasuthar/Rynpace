package app.rynpace.github

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.rynpace.github.data.AcwrZone
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.CoreMetricRepository
import app.rynpace.github.data.CyclePhase
import app.rynpace.github.data.FitnessMigrationImporter
import app.rynpace.github.data.UnifiedFitnessIntelligence
import app.rynpace.github.data.local.BiometricLogEntity
import app.rynpace.github.data.local.CardioSessionEntity
import app.rynpace.github.data.local.CoreMetricDatabase
import app.rynpace.github.data.local.CycleLogEntity
import app.rynpace.github.data.local.FoodLogEntity
import app.rynpace.github.data.local.InjuryPainLogEntity
import app.rynpace.github.data.local.MobilityRomLogEntity
import app.rynpace.github.data.local.NutritionProfileEntity
import app.rynpace.github.data.local.WorkoutSessionEntity
import app.rynpace.github.data.local.WorkoutSessionWithSets
import app.rynpace.github.data.local.WorkoutSetEntity
import app.rynpace.github.data.platform.HealthConnectManager
import app.rynpace.github.data.preferences.WeightUnit
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UnifiedFitnessIntelligenceTest {

    private lateinit var database: CoreMetricDatabase
    private lateinit var repository: CoreMetricRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, CoreMetricDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = CoreMetricRepository(database, FakeOpenFoodFactsApi())
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun hybridLoadDetectsOverreachAndLowerBodyRunInterference() {
        val today = "2026-06-15"
        val yesterday = CoreMetricDomain.shiftDateKey(today, -1)

        val heavyLegSets = (1..10).map { idx ->
            WorkoutSetEntity(
                sessionId = 1L,
                exerciseName = "Barbell Back Squat",
                muscleGroup = "Legs",
                setOrder = idx,
                weightKg = 100.0,
                reps = 6,
                completed = true,
                rpe = 9.0
            )
        }
        val baselineWorkouts = listOf(-21, -14, -9).mapIndexed { idx, offset ->
            WorkoutSessionWithSets(
                session = WorkoutSessionEntity(
                    id = 100L + idx,
                    title = "Baseline Light Session",
                    dateKey = CoreMetricDomain.shiftDateKey(today, offset),
                    startedAtEpochMs = 1_780_000_000_000L + idx * 604_800_000L,
                    durationMinutes = 35
                ),
                sets = (1..6).map { setIdx ->
                    WorkoutSetEntity(
                        sessionId = 100L + idx,
                        exerciseName = "Dumbbell Row",
                        muscleGroup = "Back",
                        setOrder = setIdx,
                        weightKg = 24.0,
                        reps = 10,
                        completed = true,
                        rpe = 7.0
                    )
                }
            )
        }
        val workouts = baselineWorkouts + listOf(
            WorkoutSessionWithSets(
                session = WorkoutSessionEntity(
                    id = 1L,
                    title = "Heavy Legs",
                    dateKey = yesterday,
                    startedAtEpochMs = 1_781_500_000_000L,
                    durationMinutes = 60
                ),
                sets = heavyLegSets
            ),
            WorkoutSessionWithSets(
                session = WorkoutSessionEntity(
                    id = 2L,
                    title = "Upper Power",
                    dateKey = today,
                    startedAtEpochMs = 1_781_586_400_000L,
                    durationMinutes = 55
                ),
                sets = (1..12).map { idx ->
                    WorkoutSetEntity(
                        sessionId = 2L,
                        exerciseName = "Bench Press",
                        muscleGroup = "Chest",
                        setOrder = idx,
                        weightKg = 85.0,
                        reps = 6,
                        completed = true,
                        rpe = 8.5
                    )
                }
            )
        )
        val cardio = listOf(
            CardioSessionEntity(
                dateKey = today,
                activityType = "Running",
                durationMinutes = 45,
                distanceKm = 8.0,
                caloriesBurned = 520
            )
        )

        val report = UnifiedFitnessIntelligence.computeHybridLoadReport(
            workouts = workouts,
            cardioSessions = cardio,
            todayKey = today,
            readinessScore = 48
        )

        assertTrue("Expected positive acute 7d load", report.acute7dLoad > 600.0)
        assertTrue("Expected ACWR overreach spike when only 7d has heavy load", report.acwr > 1.5)
        assertEquals(AcwrZone.OVERREACH, report.zone)
        assertNotNull("Expected cross-modality leg+run warning", report.interferenceWarning)
        assertNotNull("Expected guilt-free permission to rest message", report.permissionToRestMessage)
    }

    @Test
    fun adaptiveTdeeShiftsEmpiricallyFrom14dIntakeAndWeightTrend() {
        val today = "2026-06-15"
        val profile = NutritionProfileEntity(
            weightKg = 80.0,
            heightCm = 178.0,
            ageYears = 30,
            calorieTarget = 2200,
            goalType = "CUT"
        )
        // Log 10 full days averaging 2400 kcal while weight drops ~1.0 kg over 10 days -> true TDEE > 2700
        val foods = (0..9).map { offset ->
            FoodLogEntity(
                dateKey = CoreMetricDomain.shiftDateKey(today, -offset),
                mealSlot = "LUNCH",
                name = "Daily Meals",
                servingGrams = 500.0,
                calories = 2400.0,
                proteinG = 170.0,
                carbsG = 250.0,
                fatG = 70.0
            )
        }
        val biometrics = listOf(
            BiometricLogEntity(dateKey = CoreMetricDomain.shiftDateKey(today, -10), weightKg = 80.8),
            BiometricLogEntity(dateKey = CoreMetricDomain.shiftDateKey(today, -6), weightKg = 80.4),
            BiometricLogEntity(dateKey = CoreMetricDomain.shiftDateKey(today, -3), weightKg = 80.0),
            BiometricLogEntity(dateKey = today, weightKg = 79.6)
        )

        val report = UnifiedFitnessIntelligence.computeAdaptiveTdee(profile, foods, biometrics, today)

        assertEquals("High", report.confidenceLabel)
        assertEquals(10, report.loggedFoodDays14d)
        assertEquals(4, report.weighInDays14d)
        assertNotNull(report.weeklyWeightRateKg)
        assertTrue("Expected negative weekly weight trend", report.weeklyWeightRateKg!! < 0.0)
        assertTrue("Expected empirical TDEE above average intake when losing weight", report.estimatedTdeeKcal > 2450)
    }

    @Test
    fun painSwapperFindsSafeAlternativesForActiveKneePain() {
        val kneeInjury = InjuryPainLogEntity(
            dateKey = "2026-06-15",
            bodyRegion = "Knee",
            side = "Right",
            painScale = 6,
            painType = "Sharp",
            active = true
        )

        val squatSwap = UnifiedFitnessIntelligence.findPainSwapForExercise(
            exerciseName = "Barbell Back Squat",
            muscleGroup = "Legs",
            activeInjuries = listOf(kneeInjury)
        )
        assertNotNull(squatSwap)
        assertEquals("Knee", squatSwap!!.injuryRegion)
        assertTrue(squatSwap.saferAlternatives.isNotEmpty())
        assertTrue(squatSwap.preHabSteps.isNotEmpty())

        val curlSwap = UnifiedFitnessIntelligence.findPainSwapForExercise(
            exerciseName = "Bicep Curl",
            muscleGroup = "Arms",
            activeInjuries = listOf(kneeInjury)
        )
        assertNull("Knee pain should not flag bicep curls", curlSwap)
    }

    @Test
    fun cycleGuidanceComputesPhaseAndLutealBuffer() {
        val today = "2026-06-22"
        val periodStart21DaysAgo = CoreMetricDomain.shiftDateKey(today, -20)
        val logs = listOf(
            CycleLogEntity(
                dateKey = periodStart21DaysAgo,
                isPeriodStart = true,
                symptomsCsv = "Fatigue, Cramps"
            )
        )

        val guidance = UnifiedFitnessIntelligence.computeCycleGuidance(logs, cycleLengthDays = 28, todayKey = today)
        assertNotNull(guidance)
        assertEquals(21, guidance!!.dayOfCycle)
        assertEquals(CyclePhase.LUTEAL, guidance.phase)
        assertTrue("Expected positive luteal calorie buffer", guidance.phase.lutealKcalBuffer > 0)
    }

    @Test
    fun shorthandSetParserHandlesLbsKgAndRpe() {
        val parsed1 = UnifiedFitnessIntelligence.parseQuickSetShorthand("bench 185 lb x 6 rpe 8", WeightUnit.KG)
        assertNotNull(parsed1)
        assertEquals("bench", parsed1!!.exerciseQuery)
        assertEquals(6, parsed1.reps)
        assertEquals(8.0, parsed1.rpe!!, 0.01)
        assertEquals(83.9, parsed1.weightKg, 0.2)

        val parsed2 = UnifiedFitnessIntelligence.parseQuickSetShorthand("80kg 8", WeightUnit.LB)
        assertNotNull(parsed2)
        assertNull(parsed2!!.exerciseQuery)
        assertEquals(80.0, parsed2.weightKg, 0.1)
        assertEquals(8, parsed2.reps)

        val parsed3 = UnifiedFitnessIntelligence.parseQuickSetShorthand("100 x 5 @8.5", WeightUnit.KG)
        assertNotNull(parsed3)
        assertEquals(100.0, parsed3!!.weightKg, 0.1)
        assertEquals(5, parsed3.reps)
        assertEquals(8.5, parsed3.rpe!!, 0.01)
    }

    @Test
    fun overlappingSleepIntervalsDeduplicateCleanly() {
        // Two wearables both record overlapping sleep windows:
        // Watch: 23:00 -> 06:30 (450 min)
        // Ring:  23:15 -> 07:00 (465 min)
        // Merged true sleep: 23:00 -> 07:00 = 480 min (not 915 min!)
        val base = Instant.parse("2026-06-14T23:00:00Z")
        val watchInterval = base.toEpochMilli() to base.plusSeconds(450 * 60L).toEpochMilli()
        val ringInterval = base.plusSeconds(15 * 60L).toEpochMilli() to base.plusSeconds(480 * 60L).toEpochMilli()

        val mergedMinutes = HealthConnectManager.mergeOverlappingSleepMinutes(
            listOf(ringInterval, watchInterval)
        )
        assertEquals(480L, mergedMinutes)
    }

    @Test
    fun migrationImportersImportStrongWorkoutsAndMyFitnessPalFoodsIntoRoom() = runBlocking {
        val strongCsv = """
            Date,Workout Name,Exercise Name,Set Order,Weight,Reps,RPE
            2026-06-10 08:30:00,Push Day,Barbell Bench Press,1,80,8,8
            2026-06-10 08:30:00,Push Day,Barbell Bench Press,2,82.5,6,9
            2026-06-12 09:00:00,Pull Day,Pull-Ups,1,10,10,8.5
        """.trimIndent()

        val workoutResult = FitnessMigrationImporter.importWorkoutsCsv(repository, strongCsv)
        assertTrue(workoutResult.isSuccess)
        val workoutSummary = workoutResult.getOrThrow()
        assertEquals(2, workoutSummary.sessionsOrDaysImported)
        assertEquals(3, workoutSummary.rowsImported)
        assertEquals(2, repository.getWorkoutsOnce().size)

        val mfpCsv = """
            Date,Meal,Food,Calories,Protein (g),Carbohydrates (g),Fat (g)
            2026-06-10,Breakfast,Greek Yogurt Bowl,420,38,45,8
            2026-06-10,Lunch,Grilled Chicken Rice,680,55,75,14
        """.trimIndent()

        val foodResult = FitnessMigrationImporter.importNutritionCsv(repository, mfpCsv)
        assertTrue(foodResult.isSuccess)
        val foodSummary = foodResult.getOrThrow()
        assertEquals(1, foodSummary.sessionsOrDaysImported)
        assertEquals(2, foodSummary.rowsImported)
        assertEquals(2, repository.getAllFoodLogsOnce().size)

        // Verify Coach & PT 4-week report includes imported data, injuries, and ROM logs
        repository.saveInjuryLog(InjuryPainLogEntity(dateKey = "2026-06-14", bodyRegion = "Shoulder", painScale = 4, active = true))
        repository.addMobilityRomLog(MobilityRomLogEntity(dateKey = "2026-06-14", jointMetric = "Ankle Dorsiflexion", scoreValue = 11.5, unit = "cm"))
        val report = UnifiedFitnessIntelligence.buildCoachPt4WeekReport(
            workouts = repository.getWorkoutsOnce(),
            cardio = emptyList(),
            foodLogs = repository.getAllFoodLogsOnce(),
            biometrics = emptyList(),
            injuries = repository.getAllInjuriesOnce(),
            romLogs = repository.getAllMobilityRomLogsOnce(),
            profile = NutritionProfileEntity(),
            weightUnit = WeightUnit.KG,
            todayKey = "2026-06-15"
        )
        assertTrue(report.contains("RYNPACE 4-WEEK COACH & PT REPORT"))
        assertTrue(report.contains("Shoulder"))
        assertTrue(report.contains("Ankle Dorsiflexion"))
    }
}
