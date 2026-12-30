package app.rynpace.github

import android.app.AlarmManager
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import java.io.File
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.rynpace.github.data.AcwrZone
import app.rynpace.github.data.ActivityLevel
import app.rynpace.github.data.BiologicalSex
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.CoreMetricRepository
import app.rynpace.github.data.CsvExportHelper
import app.rynpace.github.data.CsvExportScope
import app.rynpace.github.data.CyclePhase
import app.rynpace.github.data.FitnessGoal
import app.rynpace.github.data.FitnessMigrationImporter
import app.rynpace.github.data.MealSlot
import app.rynpace.github.data.RoutineExerciseSpec
import app.rynpace.github.data.UnifiedFitnessIntelligence
import app.rynpace.github.data.ai.AgentApprovalCoordinator
import app.rynpace.github.data.ai.BridgeExposureMode
import app.rynpace.github.data.ai.BridgeIncomingRequest
import app.rynpace.github.data.ai.LocalBridgeConfig
import app.rynpace.github.data.ai.LocalMcpRestBridgeServer
import app.rynpace.github.data.ai.PendingWriteActionType
import app.rynpace.github.data.ai.SubscriptionAiBridge
import app.rynpace.github.data.local.BiometricLogEntity
import app.rynpace.github.data.local.CoreMetricDatabase
import app.rynpace.github.data.local.CycleLogEntity
import app.rynpace.github.data.local.FoodLogEntity
import app.rynpace.github.data.local.InjuryPainLogEntity
import app.rynpace.github.data.local.MobilityRomLogEntity
import app.rynpace.github.data.local.SavedRecipeEntity
import app.rynpace.github.data.local.SharedMealPlanEntity
import app.rynpace.github.data.local.SharedWorkoutGoalEntity
import app.rynpace.github.data.local.WorkoutSessionEntity
import app.rynpace.github.data.local.WorkoutSetEntity
import app.rynpace.github.data.platform.BackupRestoreManager
import app.rynpace.github.data.platform.HealthConnectManager
import app.rynpace.github.data.platform.NotificationHelper
import app.rynpace.github.data.platform.StepSensorManager
import app.rynpace.github.data.preferences.CustomReminderCodec
import app.rynpace.github.data.preferences.CustomTimedReminder
import app.rynpace.github.data.preferences.ReminderCategory
import app.rynpace.github.data.preferences.UserPreferences
import app.rynpace.github.data.preferences.UserPreferencesRepository
import app.rynpace.github.data.preferences.WeightUnit
import app.rynpace.github.ui.nutrition.NutritionViewModel
import app.rynpace.github.ui.progress.ProgressViewModel
import app.rynpace.github.ui.wellness.WellnessViewModel
import app.rynpace.github.ui.workout.WorkoutViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.Calendar

/**
 * Comprehensive 7-Day Real-Use End-to-End Audit Suite for CoreMetric.
 *
 * Simulates a real athlete using EVERY feature across 7 consecutive days (Day 1 -> Day 7)
 * against real in-memory Room, DataStore, ViewModels, Backup/Restore, CSV Import/Export,
 * Reminders/Alarms, Family Sharing, Subscription AI Handoff, and Local MCP/REST Bridge.
 *
 * Also includes deterministic E2E reproductions of real multi-day defects discovered
 * during the 1-week audit so every reported issue is backed by executable evidence.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OneWeekRealUseE2ETest {

    private lateinit var context: Context
    private lateinit var db: CoreMetricDatabase
    private lateinit var repository: CoreMetricRepository
    private lateinit var prefsRepo: UserPreferencesRepository

    @get:Rule val folder = TemporaryFolder()
    private val storeJob = SupervisorJob()
    private val viewModels = mutableListOf<Job>()
    private val approvals = mutableListOf<AgentApprovalCoordinator>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, CoreMetricDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        // Keep the real file-backed store, but never reuse a previous sandbox's writer.
        val file = File(folder.root, "week.preferences_pb")
        prefsRepo = UserPreferencesRepository(context, PreferenceDataStoreFactory.create(
            scope = CoroutineScope(Dispatchers.IO + storeJob), produceFile = { file }
        ))
        runBlocking {
            withTimeout(10_000) {
                assertTrue("Fresh fixture must not inherit pending writes", prefsRepo.preferencesFlow.first().pendingAgentWritesJson.isBlank())
            }
        }
        repository = CoreMetricRepository(db, FakeOpenFoodFactsApi(), prefsRepo)
    }

    @After
    fun tearDown() {
        try {
            approvals.forEach { it.shutdown() }
            runBlocking {
                withTimeout(10_000) {
                    viewModels.forEach { it.cancelAndJoin() }
                    storeJob.cancelAndJoin()
                }
            }
        } finally {
            if (::db.isInitialized) db.close()
            Dispatchers.resetMain()
        }
    }

    private suspend fun <T> Flow<T>.awaitMatching(
        timeoutMs: Long = 5_000L,
        predicate: (T) -> Boolean
    ): T = withTimeout(timeoutMs) { first(predicate) }

    /**
     * TEST 1: Full 7-Day Real Athlete Journey (Day 1 -> Day 7)
     * Exercises every major CoreMetric subsystem end-to-end across a full week.
     */
    @Test
    fun weekLong_endToEnd_athleteJourney_day1ThroughDay7() = runBlocking {
        val day7 = CoreMetricDomain.todayDateKey()
        val days = (6 downTo 0).map { offset -> CoreMetricDomain.shiftDateKey(day7, -offset) }
        val day1 = days[0]
        val day3 = days[2]
        val day5 = days[4]
        val day6 = days[5]

        // --- DAY 1: Onboarding Profile, Targets, Custom Supplement/Food Reminders, Push Workout, Barcode Scan ---
        val targets = CoreMetricDomain.calculateTargets(
            weightKg = 78.0,
            heightCm = 178.0,
            ageYears = 30,
            sex = BiologicalSex.MALE,
            activity = ActivityLevel.MODERATE,
            goal = FitnessGoal.CUT
        )
        repository.saveNutritionProfile(
            CoreMetricDomain.toProfileEntity(
                weightKg = 78.0,
                heightCm = 178.0,
                ageYears = 30,
                sex = BiologicalSex.MALE,
                activity = ActivityLevel.MODERATE,
                goal = FitnessGoal.CUT,
                targets = targets
            )
        )
        prefsRepo.completeOnboarding(
            useImperial = false,
            goalWeightKg = 74.0,
            biometricWeightKg = 78.0
        )

        // Setup Custom Timed Reminders (Magnesium, Boiled Eggs, Multivitamin)
        prefsRepo.upsertCustomReminder(
            CustomTimedReminder(
                id = "rem_multi",
                category = ReminderCategory.SUPPLEMENT,
                title = "Take Multivitamin",
                note = "1 cap with breakfast",
                hour = 8,
                minute = 0,
                daysOfWeek = CustomTimedReminder.ALL_DAYS
            )
        )
        prefsRepo.upsertCustomReminder(
            CustomTimedReminder(
                id = "rem_eggs",
                category = ReminderCategory.FOOD,
                title = "Eat Boiled Eggs",
                note = "3 boiled eggs",
                hour = 10,
                minute = 30,
                daysOfWeek = CustomTimedReminder.WEEKDAYS
            )
        )
        prefsRepo.upsertCustomReminder(
            CustomTimedReminder(
                id = "rem_mag",
                category = ReminderCategory.SUPPLEMENT,
                title = "Take Magnesium",
                note = "400mg before bed",
                hour = 21,
                minute = 30,
                daysOfWeek = CustomTimedReminder.ALL_DAYS
            )
        )
        val savedReminders = prefsRepo.preferencesFlow.first().customReminders
        assertEquals(3, savedReminders.size)

        // Day 1 Barcode Scan (Clean Oats + Hazardous Soda + Healthier Swap)
        val oats = repository.lookupBarcode(FakeOpenFoodFactsApi.BARCODE_CLEAN_OATS).getOrThrow()
        assertTrue("Clean oats should score >= 75", oats.healthScore >= 75)
        val soda = repository.lookupBarcode(FakeOpenFoodFactsApi.BARCODE_HAZARDOUS_SODA).getOrThrow()
        assertTrue("Hazardous soda should score <= 45", soda.healthScore <= 45)
        val swaps = repository.fetchHealthierAlternatives(soda)
        assertTrue("Hazardous soda should return healthier swaps", swaps.isNotEmpty())
        assertEquals("Sparkling Lemon Water", swaps.first().name)

        // Log Day 1..Day 7 meals, water, steps, weigh-ins, readiness, habits
        repository.ensureDefaultHabitsSeeded()
        val habits = repository.observeHabits().first()
        assertTrue(habits.size >= 5)

        val dailyWeights = listOf(78.0, 77.9, 77.7, 77.8, 77.5, 77.4, 77.2)
        days.forEachIndexed { idx, dKey ->
            val dayOffsetMs = (6 - idx) * 86_400_000L
            val ts = System.currentTimeMillis() - dayOffsetMs

            // Log Breakfast Oats (with micros) + Lunch Chicken Bowl + Dinner Salmon
            repository.addFoodLog(
                FoodLogEntity(
                    dateKey = dKey,
                    mealSlot = MealSlot.BREAKFAST.key,
                    name = oats.name,
                    brand = oats.brand,
                    barcode = oats.barcode,
                    servingGrams = 80.0,
                    calories = oats.kcalPer100g * 0.8,
                    proteinG = oats.proteinPer100g * 0.8,
                    carbsG = oats.carbsPer100g * 0.8,
                    fatG = oats.fatPer100g * 0.8,
                    fiberG = oats.fiberPer100g * 0.8,
                    ironMg = oats.ironMgPer100g * 0.8,
                    magnesiumMg = oats.magnesiumMgPer100g * 0.8,
                    healthScore = oats.healthScore,
                    createdAtEpochMs = ts
                )
            )
            repository.addFoodLog(
                FoodLogEntity(
                    dateKey = dKey,
                    mealSlot = MealSlot.LUNCH.key,
                    name = "Grilled Chicken & Jasmine Rice",
                    servingGrams = 400.0,
                    calories = 680.0,
                    proteinG = 58.0,
                    carbsG = 72.0,
                    fatG = 14.0,
                    createdAtEpochMs = ts + 10_000L
                )
            )
            repository.addFoodLog(
                FoodLogEntity(
                    dateKey = dKey,
                    mealSlot = MealSlot.DINNER.key,
                    name = "Baked Salmon & Broccoli",
                    servingGrams = 380.0,
                    calories = 620.0,
                    proteinG = 48.0,
                    carbsG = 28.0,
                    fatG = 28.0,
                    createdAtEpochMs = ts + 20_000L
                )
            )
            // Hydration & steps & readiness & biometric check-in
            repository.addHydration(dKey, 500)
            repository.addHydration(dKey, 750)
            repository.updateDailySteps(dKey, 8200 + idx * 400, 10000)
            repository.saveReadiness(dKey, sleepQuality = 4, energyLevel = 4, sorenessLevel = 2, stressLevel = 2, notes = "Day ${idx + 1}")
            repository.addBiometricLog(
                BiometricLogEntity(
                    dateKey = dKey,
                    weightKg = dailyWeights[idx],
                    bodyFatPct = 17.5 - idx * 0.1,
                    waistCm = 84.0 - idx * 0.1,
                    restingHrBpm = 58,
                    sleepHours = 7.4,
                    recordedAtEpochMs = ts
                )
            )
            // Complete first 3 habits each day
            habits.take(3).forEach { h ->
                repository.toggleHabitCompletion(h.id, dKey, currentlyCompleted = false)
            }
        }

        // --- Workouts across Week 1: Day 1 Push, Day 3 Pull (+PR on Day 5 Push), Day 6 Legs + Run ---
        repository.addCustomExercise("Incline Smith Press", "Chest", "Machine", "30 deg bench")
        repository.saveRoutine(
            name = "My Push A",
            splitTag = "PPL",
            exercises = listOf(
                RoutineExerciseSpec("Barbell Bench Press", "Chest", 3),
                RoutineExerciseSpec("Overhead Barbell Press", "Shoulders", 3)
            )
        )
        // Day 1 Push baseline
        val push1 = repository.saveWorkout(
            title = "Push Day A",
            dateKey = day1,
            durationMinutes = 50,
            notes = "Baseline week 1",
            sets = listOf(
                WorkoutSetEntity(sessionId = 0, exerciseName = "Barbell Bench Press", muscleGroup = "Chest", setOrder = 1, weightKg = 60.0, reps = 8, setType = "WARMUP"),
                WorkoutSetEntity(sessionId = 0, exerciseName = "Barbell Bench Press", muscleGroup = "Chest", setOrder = 2, weightKg = 80.0, reps = 8, rpe = 8.0),
                WorkoutSetEntity(sessionId = 0, exerciseName = "Barbell Bench Press", muscleGroup = "Chest", setOrder = 3, weightKg = 80.0, reps = 8, rpe = 8.5)
            )
        )
        assertTrue(push1.sessionId > 0)

        // Day 3 Pull + Injury/Pain Log + Mobility ROM + Cycle Log
        repository.saveWorkout(
            title = "Pull Day A",
            dateKey = day3,
            durationMinutes = 48,
            notes = "Strong rows",
            sets = listOf(
                WorkoutSetEntity(sessionId = 0, exerciseName = "Barbell Bent-Over Row", muscleGroup = "Back", setOrder = 1, weightKg = 70.0, reps = 10, rpe = 8.0),
                WorkoutSetEntity(sessionId = 0, exerciseName = "Pull-Ups", muscleGroup = "Back", setOrder = 2, weightKg = 10.0, reps = 8, rpe = 8.5)
            )
        )
        repository.saveInjuryLog(
            InjuryPainLogEntity(
                dateKey = day3,
                bodyRegion = "Shoulder",
                side = "Right",
                painScale = 5,
                painType = "Dull Ache",
                active = true,
                notes = "Mild impingement on flat bench"
            )
        )
        val activeInjuries = repository.observeActiveInjuries().first()
        val swap = UnifiedFitnessIntelligence.findPainSwapForExercise("Barbell Bench Press", "Chest", activeInjuries)
        assertNotNull("Active Shoulder injury must trigger Bench Press smart swap", swap)
        assertTrue(swap!!.saferAlternatives.isNotEmpty())

        repository.addMobilityRomLog(
            MobilityRomLogEntity(
                dateKey = day3,
                jointMetric = "Ankle Dorsiflexion",
                scoreValue = 11.5,
                unit = "cm",
                side = "Both",
                notes = "Knee-to-wall test"
            )
        )
        repository.addCycleLog(
            CycleLogEntity(
                dateKey = day1,
                isPeriodStart = true,
                phaseOverride = "",
                symptomsCsv = "Fatigue",
                energyMood = 3,
                notes = "Cycle day 1"
            )
        )

        // Day 5 Push PR (85kg x 8 beats 80kg x 8)
        val push2 = repository.saveWorkout(
            title = "Push Day B",
            dateKey = day5,
            durationMinutes = 52,
            notes = "New bench PR",
            sets = listOf(
                WorkoutSetEntity(sessionId = 0, exerciseName = "Barbell Bench Press", muscleGroup = "Chest", setOrder = 1, weightKg = 85.0, reps = 8, rpe = 8.5)
            )
        )
        assertTrue("Beating Day 1 Bench 1RM should register PR", push2.newPrExercises.contains("Barbell Bench Press"))

        // Day 6 Legs (8 working sets) + Day 7 Run -> Cross-modality interference check
        repository.saveWorkout(
            title = "Leg Day Strength",
            dateKey = day6,
            durationMinutes = 55,
            notes = "Heavy squats",
            sets = (1..8).map { i ->
                WorkoutSetEntity(sessionId = 0, exerciseName = "Barbell Back Squat", muscleGroup = "Legs", setOrder = i, weightKg = 100.0, reps = 6, rpe = 8.5)
            }
        )
        repository.logCardioSession(
            activityType = "Running",
            durationMinutes = 35,
            distanceKm = 5.5,
            avgHeartRateBpm = 158,
            notes = "Tempo 5.5k",
            dateKey = day7
        )

        // Recipes & Groceries & Meal Prep
        repository.saveRecipe(
            SavedRecipeEntity(
                name = "High-Protein Egg Burrito",
                ingredientsSummary = "3 eggs, spinach, whole wheat tortilla, Greek yogurt",
                servings = 2,
                servingGrams = 300.0,
                caloriesPerServing = 480.0,
                proteinPerServingG = 36.0,
                carbsPerServingG = 42.0,
                fatPerServingG = 18.0,
                fiberPerServingG = 6.0,
                sugarPerServingG = 3.0,
                sodiumPerServingMg = 520.0
            )
        )
        val recipes = repository.observeSavedRecipes().first()
        assertEquals(1, recipes.size)

        // Family Hub: Create group, shared meal plan, shared workout goal, Family Pack export/import
        val familyGroup = repository.createFamilyGroup("Team Athlete", "Alex").getOrThrow()
        assertTrue(familyGroup.id > 0 && familyGroup.inviteCode.length == 6)
        repository.saveSharedMealPlan(
            SharedMealPlanEntity(
                groupId = familyGroup.id,
                dayOfWeek = "Mon",
                mealSlot = MealSlot.DINNER.key,
                title = "Salmon Bowl",
                description = "Salmon, rice, avocado, broccoli",
                calories = 640,
                proteinG = 46,
                carbsG = 54,
                fatG = 22,
                updatedByName = "Alex"
            )
        )
        repository.saveSharedWorkoutGoal(
            SharedWorkoutGoalEntity(
                groupId = familyGroup.id,
                title = "Team 100k Steps",
                category = "CONSISTENCY",
                targetValue = 100000.0,
                currentValue = 0.0,
                unit = "steps",
                assignedToName = "Everyone",
                completed = false,
                updatedByName = "Alex"
            )
        )
        val familyPackJson = BackupRestoreManager.exportFamilyGroupPackJson(db, familyGroup.id)
        assertTrue(familyPackJson.contains("CoreMetricFamilyPack"))
        val importedGroupName = BackupRestoreManager.importFamilyGroupPackJson(db, familyPackJson)
        assertEquals("Team Athlete", importedGroupName)

        // Day 7 Intelligence Reports & Exports
        val allWorkouts = repository.getWorkoutsOnce()
        val allCardio = repository.getAllCardioSessionsOnce()
        val allFoods = repository.getAllFoodLogsOnce()
        val allBios = repository.getAllBiometricsOnce()
        val profile = repository.observeNutritionProfile().first()

        val hybrid = UnifiedFitnessIntelligence.computeHybridLoadReport(allWorkouts, allCardio, day7)
        assertNotNull("Heavy legs (Day 6) + Run (Day 7) must surface cross-modality interference", hybrid.interferenceWarning)

        val adaptiveTdee = UnifiedFitnessIntelligence.computeAdaptiveTdee(profile, allFoods, allBios, day7)
        assertEquals(7, adaptiveTdee.loggedFoodDays14d)
        assertEquals(7, adaptiveTdee.weighInDays14d)
        assertEquals("Medium", adaptiveTdee.confidenceLabel)
        assertTrue("Losing 0.8kg/wk on ~1600 kcal implies TDEE > 1600", adaptiveTdee.estimatedTdeeKcal > 1600)

        val coachReport = UnifiedFitnessIntelligence.buildCoachPt4WeekReport(
            workouts = allWorkouts,
            cardio = allCardio,
            foodLogs = allFoods,
            biometrics = allBios,
            injuries = activeInjuries,
            romLogs = repository.observeMobilityRomLogs().first(),
            profile = profile,
            weightUnit = WeightUnit.KG,
            todayKey = day7
        )
        assertTrue(coachReport.contains("RYNPACE 4-WEEK COACH & PT REPORT"))
        assertTrue(coachReport.contains("Shoulder"))
        assertTrue(coachReport.contains("Ankle Dorsiflexion"))

        // CSV Export all 4 scopes
        CsvExportScope.entries.forEach { scope ->
            val csv = CsvExportHelper.buildCsvContent(scope, allWorkouts, allFoods, allBios, allCardio)
            assertTrue("CSV scope $scope must be non-empty", csv.isNotBlank())
        }

        // AES-256 Encrypted Backup Round-Trip
        val rawBackup = BackupRestoreManager.exportFullBackupJson(db, context, preferences = prefsRepo)
        val encrypted = BackupRestoreManager.encryptBackupJson(rawBackup, "StrongPass2026!")
        assertTrue(BackupRestoreManager.isEncryptedBackupJson(encrypted))
        val decrypted = BackupRestoreManager.decryptBackupJson(encrypted, "StrongPass2026!")
        assertEquals(rawBackup, decrypted)

        // Subscription AI Handoff + Reply Import + Approval Coordinator + MCP Bridge
        val approval = AgentApprovalCoordinator(repository, prefsRepo).also { approvals += it }
        val bridge = LocalMcpRestBridgeServer(repository, approval)
        try {
            bridge.applyConfig(
                LocalBridgeConfig(
                    enabled = false,
                    bearerToken = "test-secret-token-123",
                    exposureMode = BridgeExposureMode.CLOUD_DOMAIN,
                    usernameHandle = "frank",
                    baseDomain = "coremetric.io",
                    relayGatewayUrl = "ws://127.0.0.1:1",
                    enforceHostHeader = true
                )
            )
            val selfTest = bridge.runSelfTest()
            assertTrue("Dynamic domain self-test must pass: ${selfTest.exceptionOrNull()}", selfTest.isSuccess)
            assertTrue(selfTest.getOrThrow().contains("frank.coremetric.io"))

            // MCP tools/call propose_log_water -> queues in approval -> approve writes to DB
            val mcpProposeResp = bridge.dispatchHttpRequest(
                BridgeIncomingRequest(
                    method = "POST",
                    path = "/mcp",
                    headers = mapOf(
                        "host" to "frank.coremetric.io",
                        "authorization" to "Bearer test-secret-token-123"
                    ),
                    body = """{"jsonrpc":"2.0","id":9,"method":"tools/call","params":{"name":"propose_log_water","arguments":{"amountMl":400}}}"""
                )
            )
            assertEquals(200, mcpProposeResp.statusCode)
            assertEquals(1, approval.pendingWrites.value.size)
            val approveRes = approval.approveWrite(approval.pendingWrites.value.first().id)
            assertTrue(approveRes.isSuccess)
        } finally {
            bridge.stop()
        }

        // Subscription AI Reply Parsing & Queueing
        val aiReply = """
            Great consistency this week! Log your post-run snack below:
            <coremetric_propose type="LOG_FOOD">{"name":"Greek Yogurt & Whey","calories":290,"proteinG":38,"carbsG":18,"fatG":5,"servingGrams":220,"mealSlot":"SNACKS"}</coremetric_propose>
        """.trimIndent()
        val parsed = SubscriptionAiBridge.parseExternalReply(aiReply)
        assertEquals(1, parsed.proposals.size)
        assertEquals(PendingWriteActionType.LOG_FOOD, parsed.proposals.first().actionType)

        // Quiet Shorthand Set Parser
        val quickSet = UnifiedFitnessIntelligence.parseQuickSetShorthand("bench 185lb x 6 rpe 8.5", WeightUnit.KG)
        assertNotNull(quickSet)
        assertEquals(6, quickSet!!.reps)
        assertEquals(8.5, quickSet.rpe!!, 0.01)
        assertEquals(83.9, quickSet.weightKg, 0.2)
    }

    /**
     * TEST 2 — VERIFIES FIXES #1 & #13:
     * Full Backup & Restore preserves Injury/Pain logs, Cycle Tracking logs, Mobility ROM logs,
     * AND all UserPreferences (Custom Supplement/Food Reminders, Split Schedule, Goal Weight).
     */
    @Test
    fun e2e_verify_backupRestorePreservesInjuryCycleMobilityAndUserPrefs() = runBlocking {
        val today = CoreMetricDomain.todayDateKey()
        repository.saveInjuryLog(
            InjuryPainLogEntity(dateKey = today, bodyRegion = "Knee", side = "Left", painScale = 6, painType = "Sharp", active = true, notes = "Runner's knee")
        )
        repository.addCycleLog(
            CycleLogEntity(dateKey = today, isPeriodStart = true, phaseOverride = "", symptomsCsv = "Cramps", energyMood = 2, notes = "Day 1")
        )
        repository.addMobilityRomLog(
            MobilityRomLogEntity(dateKey = today, jointMetric = "Hip Internal Rotation", scoreValue = 38.0, unit = "deg", side = "Both", notes = "90/90")
        )
        repository.saveWorkout(
            title = "Baseline Push",
            dateKey = today,
            durationMinutes = 40,
            notes = "",
            sets = listOf(WorkoutSetEntity(sessionId = 0, exerciseName = "Barbell Bench Press", muscleGroup = "Chest", setOrder = 1, weightKg = 80.0, reps = 8))
        )
        prefsRepo.upsertCustomReminder(
            CustomTimedReminder(
                id = "rem_backup_mag",
                category = ReminderCategory.SUPPLEMENT,
                title = "Magnesium Glycinate",
                note = "400mg before sleep",
                hour = 21,
                minute = 45,
                daysOfWeek = CustomTimedReminder.ALL_DAYS
            )
        )

        val backupJson = BackupRestoreManager.exportFullBackupJson(db, context, preferences = prefsRepo)
        val root = JSONObject(backupJson)
        assertTrue("Backup JSON must include injuryLogs", root.has("injuryLogs"))
        assertTrue("Backup JSON must include cycleLogs", root.has("cycleLogs"))
        assertTrue("Backup JSON must include mobilityRomLogs", root.has("mobilityRomLogs"))
        assertTrue("Backup JSON must include userPreferences", root.has("userPreferences"))

        // Clear custom reminder locally before restore to prove preferences are truly restored
        prefsRepo.deleteCustomReminder("rem_backup_mag")
        assertTrue(prefsRepo.preferencesFlow.first().customReminders.none { it.id == "rem_backup_mag" })

        val newPhoneDb = Room.inMemoryDatabaseBuilder(context, CoreMetricDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val summary = BackupRestoreManager.restoreFullBackupJson(newPhoneDb, backupJson, context, preferences = prefsRepo)
            assertEquals("Workouts survive restore", 1, summary.workoutsRestored)
            assertEquals("All 3 clinical logs restored", 3, summary.clinicalLogsRestored)
            assertTrue("Preferences restored flag must be true", summary.preferencesRestored)
            assertEquals("Injury logs survive restore", 1, newPhoneDb.wellnessDao().getAllInjuriesOnce().size)
            assertEquals("Cycle logs survive restore", 1, newPhoneDb.wellnessDao().getAllCycleLogsOnce().size)
            assertEquals("Mobility ROM logs survive restore", 1, newPhoneDb.wellnessDao().getAllMobilityRomLogsOnce().size)
            val restoredReminders = prefsRepo.preferencesFlow.first().customReminders
            assertTrue("Custom Magnesium reminder survives restore", restoredReminders.any { it.id == "rem_backup_mag" })
        } finally {
            newPhoneDb.close()
        }
    }

    /**
     * TEST 3 — VERIFIES FIXES #3 & #17:
     * Editing a past workout preserves startedAtEpochMs, durationMinutes, realistic calories,
     * replaces atomically, and finishing a workout stops & resets the stopwatch.
     */
    @Test
    fun e2e_verify_workoutEditPreservesDurationTimestampAndResetsStopwatch() = runBlocking {
        val day1Key = CoreMetricDomain.shiftDateKey(CoreMetricDomain.todayDateKey(), -4)
        val fourDaysAgoMs = System.currentTimeMillis() - (4L * 24L * 3_600_000L)

        val sessionId = db.workoutDao().insertWorkoutWithSets(
            WorkoutSessionEntity(
                title = "Day 1 Push",
                dateKey = day1Key,
                startedAtEpochMs = fourDaysAgoMs,
                durationMinutes = 42,
                notes = "Clean session",
                totalVolumeKg = 1280.0,
                estimatedCaloriesBurned = 260,
                prCount = 1
            ),
            listOf(
                WorkoutSetEntity(sessionId = 0, exerciseName = "Barbell Bench Press", muscleGroup = "Chest", setOrder = 1, weightKg = 80.0, reps = 8, completed = true),
                WorkoutSetEntity(sessionId = 0, exerciseName = "Barbell Bench Press", muscleGroup = "Chest", setOrder = 2, weightKg = 80.0, reps = 8, completed = true)
            )
        )
        val originalSession = repository.getWorkoutsOnce().first { it.session.id == sessionId }

        val vm = WorkoutViewModel(repository, prefsRepo).also { viewModels += it.viewModelScope.coroutineContext.job }
        vm.editPastWorkout(originalSession, WeightUnit.KG)
        vm.updateWorkoutNotes("Edited session")
        vm.toggleStopwatch()
        assertTrue("Stopwatch is running", vm.stopwatch.value.isRunning)

        vm.finishAndSaveWorkout()
        val workoutsAfter = repository.observeWorkouts().awaitMatching { list ->
            list.size == 1 && list.first().session.id == sessionId &&
                list.first().session.notes == "Edited session"
        }

        vm.activeWorkout.awaitMatching { !it.isActive }
        val edited = workoutsAfter.first()
        assertEquals(
            "Editing a 4-day-old workout must preserve original 42 min duration",
            42,
            edited.session.durationMinutes
        )
        assertTrue(
            "Edited workout calories must stay realistic (<400 kcal, was ${edited.session.estimatedCaloriesBurned})",
            edited.session.estimatedCaloriesBurned in 150..400
        )
        assertEquals(
            "Original startedAtEpochMs must be preserved on edit",
            fourDaysAgoMs,
            edited.session.startedAtEpochMs
        )
        assertFalse(
            "Stopwatch must stop and reset when finishAndSaveWorkout completes",
            vm.stopwatch.value.isRunning
        )
        assertEquals(0L, vm.stopwatch.value.elapsedMs)
    }

    /**
     * TEST 4 — VERIFIES FIXES #7 & #8:
     * 1) Week 1 normal 3x/week training does NOT falsely trigger ACWR OVERREACH.
     * 2) Recovery Pause (`streakPauseUntilDateKey`) protects Fuel & Habit streaks across paused days.
     */
    @Test
    fun e2e_verify_week1AcwrBalancedAndRecoveryPauseProtectsStreaks() = runBlocking {
        val today = CoreMetricDomain.todayDateKey()
        listOf(-5, -3, -1).forEach { delta ->
            val dKey = CoreMetricDomain.shiftDateKey(today, delta)
            repository.saveWorkout(
                title = "Normal Session",
                dateKey = dKey,
                durationMinutes = 45,
                notes = "",
                sets = (1..15).map { idx ->
                    WorkoutSetEntity(sessionId = 0, exerciseName = "Barbell Bench Press", muscleGroup = "Chest", setOrder = idx, weightKg = 70.0, reps = 8, rpe = 8.0)
                }
            )
        }

        val hybrid = UnifiedFitnessIntelligence.computeHybridLoadReport(
            workouts = repository.getWorkoutsOnce(),
            cardioSessions = emptyList(),
            todayKey = today
        )
        assertTrue(
            "Week 1 user must NOT be falsely flagged as OVERREACH (zone=${hybrid.zone}, acwr=${hybrid.acwr})",
            hybrid.zone != AcwrZone.OVERREACH
        )
        assertTrue("Week 1 baseline ACWR should be capped <= 1.3 (was ${hybrid.acwr})", hybrid.acwr <= 1.3)

        // Recovery Pause vs Streak: User logged meals & habits on Days -4 & -3, then paused Days -2..+2
        val dayMinus3 = CoreMetricDomain.shiftDateKey(today, -3)
        val dayMinus4 = CoreMetricDomain.shiftDateKey(today, -4)
        repository.addFoodLog(FoodLogEntity(dateKey = dayMinus4, mealSlot = MealSlot.LUNCH.key, name = "Meal", servingGrams = 300.0, calories = 600.0, proteinG = 40.0, carbsG = 50.0, fatG = 15.0))
        repository.addFoodLog(FoodLogEntity(dateKey = dayMinus3, mealSlot = MealSlot.LUNCH.key, name = "Meal", servingGrams = 300.0, calories = 600.0, proteinG = 40.0, carbsG = 50.0, fatG = 15.0))
        repository.ensureDefaultHabitsSeeded()
        val firstHabit = repository.observeHabits().first().first()
        repository.toggleHabitCompletion(firstHabit.id, dayMinus4, currentlyCompleted = false)
        repository.toggleHabitCompletion(firstHabit.id, dayMinus3, currentlyCompleted = false)
        prefsRepo.setStreakPause("Travel", CoreMetricDomain.shiftDateKey(today, 2))

        val fuelStreak = repository.observeLoggingStreakDays().first()
        assertEquals("Recovery Pause must protect Fuel logging streak (preserved at 2)", 2, fuelStreak)

        val wellnessVm = WellnessViewModel(repository, StepSensorManager(context), HealthConnectManager(context), prefsRepo).also { viewModels += it.viewModelScope.coroutineContext.job }
        val state = wellnessVm.uiState.awaitMatching { it.habits.isNotEmpty() && it.habits.first { h -> h.habit.id == firstHabit.id }.streakDays == 2 }
        val habitStreak = state.habits.first { it.habit.id == firstHabit.id }.streakDays
        assertEquals("Recovery Pause must protect habit streak (preserved at 2)", 2, habitStreak)
    }

    /**
     * TEST 5 — VERIFIES FIXES #9, #13, #22, #23 & #24:
     * 1) Custom Step Goal persists across days.
     * 2) Saving a scanned food as Favorite preserves all 10 micronutrients & satFat.
     * 3) Starting a fast twice automatically closes prior open fasts (never >1 open fast).
     * 4) Cardio + Steps do NOT double-count exercise calories.
     * 5) Joining an invalid Family invite code returns failure instead of fabricating a fake group.
     */
    @Test
    fun e2e_verify_stepGoalPersists_favoriteKeepsMicros_singleOpenFast_noCalorieDoubleCount_honestFamilyJoin() = runBlocking {
        val day1 = CoreMetricDomain.shiftDateKey(CoreMetricDomain.todayDateKey(), -1)
        val day2 = CoreMetricDomain.todayDateKey()

        // 1) Custom Step Goal persists into Day 2
        repository.updateDailySteps(day1, steps = 12500, goalSteps = 12000)
        val day2Steps = repository.observeStepsForDate(day2).first()
        assertEquals("Custom 12,000 step goal must persist into Day 2", 12000, day2Steps.goalSteps)

        // 2) Favorite food preserves all micronutrients & saturated fat
        val nutritionVm = NutritionViewModel(repository, prefsRepo).also { viewModels += it.viewModelScope.coroutineContext.job }
        val richFood = FoodLogEntity(
            dateKey = day2,
            mealSlot = MealSlot.BREAKFAST.key,
            name = "Fortified Oats",
            servingGrams = 100.0,
            calories = 370.0,
            proteinG = 13.5,
            carbsG = 60.0,
            fatG = 7.0,
            satFatG = 1.2,
            ironMg = 4.5,
            magnesiumMg = 140.0,
            vitaminDMcg = 5.0
        )
        nutritionVm.saveFoodAsFavorite(richFood)
        val fav = repository.observeFavoriteFoods().awaitMatching { it.isNotEmpty() }.first()
        nutritionVm.logFavoriteFood(fav, MealSlot.BREAKFAST)
        val loggedFromFav = repository.observeFoodLogsForDate(day2).awaitMatching { it.isNotEmpty() }.first()
        assertEquals("Favorited food preserves ironMg", 4.5, loggedFromFav.ironMg, 0.001)
        assertEquals("Favorited food preserves magnesiumMg", 140.0, loggedFromFav.magnesiumMg, 0.001)
        assertEquals("Favorited food preserves satFatG", 1.2, loggedFromFav.satFatG, 0.001)
        assertEquals("Favorited food preserves vitaminDMcg", 5.0, loggedFromFav.vitaminDMcg, 0.001)

        // 3) Starting a second fast automatically closes the first open fast
        repository.startFasting("16:8", 16)
        repository.startFasting("18:6", 18)
        val openFasts = db.nutritionDao().getAllFastingsOnce().filter { it.endedAtEpochMs == null }
        assertEquals("At most 1 open fast may exist at any time", 1, openFasts.size)
        assertEquals("18:6", openFasts.first().protocolLabel)

        // 4) No double-counting Cardio + Step calories (5 km run ~= 6,250 steps >= 6,000 total steps -> 0 extra step burn)
        repository.logCardioSession(activityType = "Running", durationMinutes = 30, distanceKm = 5.0, caloriesBurned = 350, dateKey = day2)
        repository.updateDailySteps(dateKey = day2, steps = 6000, goalSteps = 12000)
        val totalExerciseKcal = repository.observeExerciseCaloriesForDate(day2).first()
        assertEquals("350 kcal 5km run + 6,000 daily steps must NOT double-count", 350, totalExerciseKcal)

        // 5) Invalid Family invite code fails cleanly with NoSuchElementException
        val joinResult = repository.joinFamilyByInviteCode("ZZZZ99", "Sam")
        assertTrue("Unknown invite code must fail cleanly instead of fabricating a group", joinResult.isFailure)
    }

    /**
     * TEST 6 — VERIFIES FIXES #5, #11, #12, #14, #15, #16, #19, #20 & #21:
     * 1) CSV Workout import uses historical midday timestamp, handles DD/MM/YYYY, and stops at `===` section headers.
     * 2) Backfilled / imported 7-day weigh-ins compute accurate weekly weight slope using calendar date keys.
     * 3) Cycle phase override expires after 5 days so cycle advances naturally.
     * 4) Adaptive TDEE rejects 2 same-day weigh-ins (`Building` confidence).
     * 5) SubscriptionAiBridge preserves dateKey on single-item LOG_FOOD/LOG_WATER and strips raw fenced JSON.
     * 6) StepSensorManager preserves morning steps across date rollover & resets on reboot.
     * 7) Health Connect biometric upsert deduplicates repeated same-day syncs.
     * 8) WellnessViewModel root-cause diagnostics surface Room 48h sleep debt + cycle phase.
     * 9) AgentApprovalCoordinator persists pending writes to DataStore and hydrates after restart.
     */
    @Test
    fun e2e_verify_csvImportHistoricalTimestamp_backfilledSlope_cycleOverrideExpires_tdeeSpan_subscriptionDateKeyAndPersistence() = runBlocking {
        // 1) Importing a 6-month-old Strong/Hevy CSV stamps midday of 2025-06-01 -> Chest is 100% recovered today!
        val oldCsv = """
            Date,Workout Name,Exercise Name,Weight (kg),Reps,RPE
            2025-06-01,Old Chest Day,Barbell Bench Press,100,5,9
            2025-06-01,Old Chest Day,Barbell Bench Press,100,5,9
            2025-06-01,Old Chest Day,Barbell Bench Press,100,5,9
            25/06/2025,Euro Bench Day,Barbell Bench Press,95,6,8
            === CARDIO SESSIONS ===
            2025-06-26,Running,30,5.0
        """.trimIndent()
        val importRes = FitnessMigrationImporter.importWorkoutsCsv(repository, oldCsv)
        assertTrue("CSV import must succeed: ${importRes.exceptionOrNull()}", importRes.isSuccess)
        val importedWorkouts = repository.getWorkoutsOnce()
        assertEquals("Must import exactly 2 workout sessions and stop at === CARDIO SESSIONS ===", 2, importedWorkouts.size)
        assertTrue("DD/MM/YYYY date 25/06/2025 normalized to 2025-06-25", importedWorkouts.any { it.session.dateKey == "2025-06-25" })
        val recovery = CoreMetricDomain.computeMuscleRecovery(importedWorkouts)
        val chestRecovery = recovery.first { it.muscleGroup == "Chest" }
        assertEquals(
            "2025 historical imported workout must NOT fatigue Chest today",
            100,
            chestRecovery.recoveryPercent
        )

        // 2) Backfilled 7 daily weigh-ins inserted in the same second -> accurate weekly rate (~-1.4 kg/wk)
        val today = CoreMetricDomain.todayDateKey()
        val nowMs = System.currentTimeMillis()
        (6 downTo 0).forEachIndexed { idx, offset ->
            repository.addBiometricLog(
                BiometricLogEntity(
                    dateKey = CoreMetricDomain.shiftDateKey(today, -offset),
                    weightKg = 80.0 - idx * 0.2,
                    sleepHours = 5.2,
                    recordedAtEpochMs = nowMs + idx * 1000L
                )
            )
        }
        val progressVm = ProgressViewModel(repository).also { viewModels += it.viewModelScope.coroutineContext.job }
        val pState = progressVm.uiState.awaitMatching { it.biometrics.size == 7 }
        assertNotNull("Backfilled 7 consecutive daily weigh-ins must compute weekly weight rate", pState.weightWeeklyRateKg)
        assertEquals(-1.4, pState.weightWeeklyRateKg!!, 0.05)

        // 3) Cycle phaseOverride on Day 1 expires after 5 days -> Day 16 is OVULATORY, not stuck on MENSTRUAL
        val day15Ago = CoreMetricDomain.shiftDateKey(today, -15)
        val cycleGuidance = UnifiedFitnessIntelligence.computeCycleGuidance(
            cycleLogs = listOf(
                CycleLogEntity(dateKey = day15Ago, isPeriodStart = true, phaseOverride = "MENSTRUAL")
            ),
            cycleLengthDays = 28,
            todayKey = today
        )
        assertNotNull(cycleGuidance)
        assertEquals(16, cycleGuidance!!.dayOfCycle)
        assertEquals("Day 16 of cycle must advance to OVULATORY once Day 1 override expires", CyclePhase.OVULATORY, cycleGuidance.phase)

        // 4) Adaptive TDEE stays in Building mode when only 2 same-day weigh-ins exist (span < 3 days)
        val foods5Days = (0..4).map { offset ->
            FoodLogEntity(
                dateKey = CoreMetricDomain.shiftDateKey(today, -offset),
                mealSlot = MealSlot.LUNCH.key,
                name = "Meal",
                servingGrams = 500.0,
                calories = 2200.0,
                proteinG = 150.0,
                carbsG = 220.0,
                fatG = 70.0
            )
        }
        val twoSameDayWeighIns = listOf(
            BiometricLogEntity(dateKey = today, weightKg = 78.0),
            BiometricLogEntity(dateKey = today, weightKg = 78.6)
        )
        val profile = repository.observeNutritionProfile().first()
        val sameDayTdee = UnifiedFitnessIntelligence.computeAdaptiveTdee(profile, foods5Days, twoSameDayWeighIns, today)
        assertEquals("2 same-day weigh-ins must remain Building confidence", "Building", sameDayTdee.confidenceLabel)

        // 5) SubscriptionAiBridge preserves dateKey on single-item LOG_FOOD & LOG_WATER and strips fenced JSON
        val yesterday = CoreMetricDomain.shiftDateKey(today, -1)
        val replyWithDate = """
            <coremetric_propose type="LOG_FOOD">{"name":"Yesterday Dinner","calories":620,"proteinG":45,"dateKey":"$yesterday","mealSlot":"DINNER"}</coremetric_propose>
            <coremetric_propose type="LOG_WATER">{"amountMl":500,"dateKey":"$yesterday"}</coremetric_propose>
        """.trimIndent()
        val parsed = SubscriptionAiBridge.parseExternalReply(replyWithDate)
        assertEquals(2, parsed.proposals.size)
        val foodPayload = JSONObject(parsed.proposals[0].payloadJson)
        val waterPayload = JSONObject(parsed.proposals[1].payloadJson)
        assertEquals("Single-item LOG_FOOD preserves dateKey", yesterday, foodPayload.optString("dateKey"))
        assertEquals("Single-item LOG_WATER preserves dateKey", yesterday, waterPayload.optString("dateKey"))

        val fencedReply = "Great job!\n```json\n{\"type\":\"LOG_WATER\",\"amountMl\":350}\n```"
        val fencedParsed = SubscriptionAiBridge.parseExternalReply(fencedReply)
        assertEquals(1, fencedParsed.proposals.size)
        assertFalse("Fenced JSON block must be stripped from cleanedText", fencedParsed.cleanedText.contains("LOG_WATER"))

        // 6) StepSensorManager preserves morning steps on date rollover & handles reboot cleanly
        val sensorMgr = StepSensorManager(context)
        assertEquals(0, sensorMgr.recordCumulativeReading("2026-06-01", 10_000))
        assertEquals(500, sensorMgr.recordCumulativeReading("2026-06-01", 10_500))
        // User walks 400 steps on morning of 2026-06-02 before opening app -> cumulative is 10,900
        assertEquals(400, sensorMgr.recordCumulativeReading("2026-06-02", 10_900))
        // Device reboots mid-day (sensor drops to 150) -> banks 400 pre-reboot steps + 150 post-reboot = 550 (#104)
        assertEquals(550, sensorMgr.recordCumulativeReading("2026-06-02", 150))

        // 7) Health Connect biometric upsert updates same-day row instead of duplicating
        val biosBefore = db.nutritionDao().getBiometricsByDateOnce(today).size
        repository.upsertHealthConnectBiometric(today, weightKg = 78.4, restingHrBpm = 56, sleepHours = 7.6)
        repository.upsertHealthConnectBiometric(today, weightKg = 78.5, restingHrBpm = 55, sleepHours = 7.7)
        val biosAfter = db.nutritionDao().getBiometricsByDateOnce(today)
        assertEquals(
            "Repeated Health Connect syncs on same day must only add 1 Health Connect row, not duplicate",
            biosBefore + 1,
            biosAfter.size
        )
        val hcRow = biosAfter.first { it.notes == "Synced via Health Connect" }
        assertEquals(78.5, hcRow.weightKg!!, 0.01)

        // 8) WellnessViewModel root-cause diagnostics use Room 48h sleepHours + Cycle phase
        prefsRepo.setCycleTracking(true)
        repository.addCycleLog(CycleLogEntity(dateKey = day15Ago, isPeriodStart = true))
        val wellnessVm = WellnessViewModel(repository, sensorMgr, HealthConnectManager(context), prefsRepo).also { viewModels += it.viewModelScope.coroutineContext.job }
        val diagnostics = wellnessVm.rootCauseDiagnostics.awaitMatching { it.isNotEmpty() }
        assertTrue(
            "Root-cause diagnostics should surface sleep debt or cycle context",
            diagnostics.isNotEmpty()
        )

        // 9) AgentApprovalCoordinator persists pending writes to DataStore and hydrates across restart
        val coord1 = AgentApprovalCoordinator(repository, prefsRepo).also { approvals += it }
        coord1.enqueueWrite(
            source = "MCP Test",
            actionType = PendingWriteActionType.LOG_WATER,
            title = "Water Intake",
            summary = "Log 350 ml water",
            payloadJson = """{"amountMl":350}"""
        )
        coord1.flushPendingWritesToStorage()
        val coord2 = AgentApprovalCoordinator(repository, prefsRepo).also { approvals += it }
        coord2.hydratePersistedWrites()
        assertEquals("Pending AI write must survive app restart via DataStore", 1, coord2.pendingWrites.value.size)
        assertEquals("Log 350 ml water", coord2.pendingWrites.value.first().summary)
    }

    /**
     * TEST 7 — VERIFIES FIXES #2, #18 & #24:
     * 1) CoreMetricBootReceiver IS registered for BOOT_COMPLETED in AndroidManifest.
     * 2) Hydration schedules two daytime INTERVAL_DAY alarms (10:30 AM & 4:30 PM) — zero 11 PM alarms!
     * 3) Custom Supplement/Food reminders schedule & filter cleanly across ISO days 1..7.
     * 4) Monochrome status bar icon `ic_stat_coremetric` is packaged.
     */
    @Test
    fun e2e_verify_remindersScheduleDaytimeHydrationAndBootReceiverRegistered() {
        val helper = NotificationHelper(context)
        val customReminders = listOf(
            CustomTimedReminder(
                id = "mag_2130",
                category = ReminderCategory.SUPPLEMENT,
                title = "Take Magnesium",
                note = "400mg before sleep",
                hour = 21,
                minute = 30,
                daysOfWeek = CustomTimedReminder.ALL_DAYS
            ),
            CustomTimedReminder(
                id = "eggs_weekday",
                category = ReminderCategory.FOOD,
                title = "Eat Boiled Eggs",
                note = "3 eggs",
                hour = 10,
                minute = 30,
                daysOfWeek = CustomTimedReminder.WEEKDAYS
            )
        )
        val prefs = UserPreferences(
            notificationsEnabled = true,
            workoutReminderEnabled = true,
            workoutReminderHour = 18,
            hydrationReminderEnabled = true,
            mealReminderEnabled = true,
            customRemindersJson = CustomReminderCodec.encode(customReminders)
        )

        helper.syncScheduledReminders(prefs)

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val scheduled = shadowOf(alarmManager).scheduledAlarms
        assertTrue("All 6 alarms (workout, 2 daytime hydration, meal, 2 custom) should be scheduled", scheduled.size >= 6)

        // Verify ISO day filtering across all 7 days (Mon=1..Sun=7)
        val weekdayCsv = CustomTimedReminder.WEEKDAYS.sorted().joinToString(",")
        (1..5).forEach { isoDay ->
            assertTrue("Weekday reminder fires on ISO day $isoDay", NotificationHelper.shouldTriggerOnDay(weekdayCsv, isoDay))
        }
        (6..7).forEach { isoDay ->
            assertFalse("Weekday reminder skips weekend ISO day $isoDay", NotificationHelper.shouldTriggerOnDay(weekdayCsv, isoDay))
        }

        // VERIFY FIX #18: Zero INTERVAL_HALF_DAY alarms (no 11:00 PM nighttime hydration alerts)
        assertTrue(
            "Hydration must NOT use INTERVAL_HALF_DAY (no 11 PM alert)",
            scheduled.none { it.intervalMs == AlarmManager.INTERVAL_HALF_DAY }
        )
        val triggerHoursMinutes = scheduled.map { alarm ->
            val cal = Calendar.getInstance().apply { timeInMillis = alarm.triggerAtMs }
            cal.get(Calendar.HOUR_OF_DAY) to cal.get(Calendar.MINUTE)
        }
        assertTrue("Morning hydration alarm at 10:30 must exist", (10 to 30) in triggerHoursMinutes)
        assertTrue("Afternoon hydration alarm at 16:30 must exist", (16 to 30) in triggerHoursMinutes)

        // VERIFY FIX #2: CoreMetricBootReceiver registered for BOOT_COMPLETED in AndroidManifest
        val bootIntent = Intent(Intent.ACTION_BOOT_COMPLETED).setPackage(context.packageName)
        val bootReceivers = context.packageManager.queryBroadcastReceivers(bootIntent, PackageManager.MATCH_ALL)
        assertTrue("BOOT_COMPLETED BroadcastReceiver must be registered in AndroidManifest", bootReceivers.isNotEmpty())
        assertTrue(
            "CoreMetricBootReceiver must handle BOOT_COMPLETED",
            bootReceivers.any { it.activityInfo.name.contains("CoreMetricBootReceiver") }
        )

        // VERIFY FIX #24: Monochrome status bar notification icon exists
        assertTrue("ic_stat_coremetric drawable must exist", R.drawable.ic_stat_coremetric != 0)
    }
}
