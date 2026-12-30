package app.rynpace.github

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import org.junit.Rule
import org.junit.rules.TemporaryFolder

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.CoreMetricRepository
import app.rynpace.github.data.ExerciseTemplate
import app.rynpace.github.data.MealSlot
import app.rynpace.github.data.local.BiometricLogEntity
import app.rynpace.github.data.local.CoreMetricDatabase
import app.rynpace.github.data.local.WorkoutSetEntity
import app.rynpace.github.data.platform.HealthConnectManager
import app.rynpace.github.data.platform.StepSensorManager
import app.rynpace.github.data.preferences.UserPreferencesRepository
import app.rynpace.github.data.preferences.WeightUnit
import app.rynpace.github.ui.family.FamilyViewModel
import app.rynpace.github.ui.nutrition.BarcodeLookupState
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
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Layer 3 (Feature & ViewModel E2E Tests):
 * Exercises WorkoutViewModel, NutritionViewModel, WellnessViewModel, ProgressViewModel,
 * and FamilyViewModel end-to-end against real Room DB + DataStore + FakeOpenFoodFactsApi.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CoreMetricViewModelsE2ETest {

    private lateinit var context: Context
    private lateinit var db: CoreMetricDatabase
    private lateinit var repo: CoreMetricRepository
    private lateinit var prefsRepo: UserPreferencesRepository
    @get:Rule val folder = TemporaryFolder()
    private val storeJob = SupervisorJob()
    private val scopes = mutableListOf<Job>()

    private fun <V : androidx.lifecycle.ViewModel> V.track(): V = also {
        scopes += it.viewModelScope.coroutineContext.job
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, CoreMetricDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        // Workout completion reads the active draft before publishing its summary.
        // A shared file can still have a writer from a previous Robolectric sandbox.
        prefsRepo = UserPreferencesRepository(context, PreferenceDataStoreFactory.create(
            scope = CoroutineScope(Dispatchers.IO + storeJob),
            produceFile = { folder.root.resolve("viewmodels.preferences_pb") }
        ))
        repo = CoreMetricRepository(db, FakeOpenFoodFactsApi(), prefsRepo)
    }

    @After
    fun tearDown() {
        try {
            runBlocking {
                withTimeout(10_000) {
                    scopes.forEach { it.cancelAndJoin() }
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

    @Test
    fun workoutViewModel_fullSessionWarmupsSupersetOverloadAndPrFlow() = runBlocking {
        val vm = WorkoutViewModel(repo, prefsRepo).track()

        // Session 1: Bench Press 100kg x 5 @ RPE 8.0 + Superset A + Warm-up Ramp
        vm.startWorkout("Push A")
        vm.addExercise(ExerciseTemplate("Barbell Bench Press", "Chest"), WeightUnit.KG)
        val bench = vm.activeWorkout.awaitMatching { it.exercises.size == 1 }.exercises.first()

        vm.updateSet(bench.localId, bench.sets.first().localId, weightInput = "100", reps = "5")
        vm.updateSetRpe(bench.localId, bench.sets.first().localId, "8")
        vm.cycleSupersetGroup(bench.localId) // null -> "A"
        vm.generateWarmupSets(bench.localId, WeightUnit.KG) // prepends 45/65/85% warm-up sets

        val prepared = vm.activeWorkout.value.exercises.first()
        assertEquals("A", prepared.supersetGroup)
        assertEquals(4, prepared.sets.size)
        assertEquals(3, prepared.sets.count { it.setType == "WARMUP" })
        // 45% of 100 = 45, 65% = 65, 85% = 85 (exact 2.5kg snaps)
        assertEquals(listOf("45", "65", "85"), prepared.sets.take(3).map { it.weightKg })

        // Mark working set completed and save
        vm.toggleSetCompleted(prepared.localId, prepared.sets.last().localId)
        vm.finishAndSaveWorkout(WeightUnit.KG)

        val summary1 = vm.completedSummary.awaitMatching { it != null }!!
        assertEquals(1, summary1.sessionWithSets.sets.count { it.setType == "NORMAL" })
        assertEquals(500.0, summary1.sessionWithSets.session.totalVolumeKg, 0.01)
        vm.dismissCompletedSummary()

        // Session 2: Adding Bench Press should auto-compute +2.5kg overload target (since RPE 8 < 9)
        vm.startWorkout("Push B")
        vm.addExercise(ExerciseTemplate("Barbell Bench Press", "Chest"), WeightUnit.KG)
        val bench2 = vm.activeWorkout.awaitMatching { it.exercises.size == 1 }.exercises.first()
        assertNotNull(bench2.overloadHint)
        assertEquals("102.5", bench2.targetWeightDisplay)
        assertEquals(5, bench2.targetReps)

        vm.applyProgressiveOverload(bench2.localId)
        val overloadedSet = vm.activeWorkout.value.exercises.first().sets.first { it.setType != "WARMUP" }
        assertEquals("102.5", overloadedSet.weightKg)
        assertEquals("5", overloadedSet.reps)

        vm.toggleSetCompleted(bench2.localId, overloadedSet.localId)
        vm.finishAndSaveWorkout(WeightUnit.KG)
        val summary2 = vm.completedSummary.awaitMatching { it != null }!!
        assertTrue(
            "Overloaded session should register Bench Press 1RM PR",
            summary2.newPrExercises.contains("Barbell Bench Press")
        )
    }

    @Test
    fun workoutViewModel_shouldNotSaveUncheckedIncompleteSetsAsCompleted() = runBlocking {
        val vm = WorkoutViewModel(repo, prefsRepo).track()
        vm.startWorkout("Partial Session")
        vm.addExercise(ExerciseTemplate("Barbell Back Squat", "Legs"), WeightUnit.KG)
        val squat = vm.activeWorkout.awaitMatching { it.exercises.size == 1 }.exercises.first()
        vm.addSet(squat.localId)
        val twoSets = vm.activeWorkout.value.exercises.first().sets
        assertEquals(2, twoSets.size)

        // User completes ONLY set 1 and leaves set 2 UNCHECKED
        vm.toggleSetCompleted(squat.localId, twoSets[0].localId)
        assertTrue(vm.activeWorkout.value.exercises.first().sets[0].completed)
        assertFalse(vm.activeWorkout.value.exercises.first().sets[1].completed)

        vm.finishAndSaveWorkout(WeightUnit.KG)
        val saved = vm.completedSummary.awaitMatching { it != null }!!
        val savedCompletedCount = saved.sessionWithSets.sets.count { it.completed }
        assertEquals(
            "Finishing a workout with 1 completed set and 1 unchecked set should NOT save the unchecked set as completed",
            1,
            savedCompletedCount
        )
    }

    @Test
    fun nutritionViewModel_logsFoodEditsServingSupplementsFastingAndBarcodeSwaps() = runBlocking {
        repo.ensureDefaultHabitsSeeded()
        val vm = NutritionViewModel(repo, prefsRepo).track()

        // Log food & edit serving size (100g -> 200g doubles calories & macros)
        vm.logFood(
            mealSlot = MealSlot.BREAKFAST,
            name = "Greek Yogurt",
            servingGrams = 100.0,
            calories = 100.0,
            proteinG = 10.0,
            carbsG = 4.0,
            fatG = 5.0
        )
        val afterLog = vm.uiState.awaitMatching { it.foodLogs.size == 1 }
        assertEquals(100, afterLog.consumedCalories)

        vm.updateFoodServing(afterLog.foodLogs.first(), 200.0)
        val afterScale = vm.uiState.awaitMatching { it.consumedCalories == 200 }
        assertEquals(20.0, afterScale.consumedProteinG, 0.01)

        // Hydration + Supplements
        vm.addHydration(500)
        val afterWater = vm.uiState.awaitMatching { it.totalWaterMl == 500 }
        assertEquals(500, afterWater.totalWaterMl)

        val supps = vm.supplements.awaitMatching { it.isNotEmpty() }
        val creatine = supps.first { it.habit.name.contains("Creatine", ignoreCase = true) }
        assertFalse(creatine.completedToday)
        vm.toggleSupplement(creatine)
        val afterToggle = vm.supplements.awaitMatching { list ->
            list.first { it.habit.id == creatine.habit.id }.completedToday
        }
        assertEquals(1, afterToggle.first { it.habit.id == creatine.habit.id }.streakDays)

        // Fasting start & end
        vm.startFasting("16:8", 16)
        val fastingActive = vm.uiState.awaitMatching { it.activeFasting != null }
        assertEquals("16:8", fastingActive.activeFasting?.protocolLabel)
        vm.endActiveFasting()
        vm.uiState.awaitMatching { it.activeFasting == null }

        // Barcode lookup with hazardous soda should load healthier alternative
        vm.lookupBarcode(FakeOpenFoodFactsApi.BARCODE_HAZARDOUS_SODA)
        val found = vm.barcodeState.awaitMatching {
            it is BarcodeLookupState.Found && !it.loadingAlternatives
        } as BarcodeLookupState.Found
        assertTrue(found.product.healthScore <= 49)
        assertEquals(1, found.alternatives.size)
        assertEquals("Sparkling Lemon Water", found.alternatives.first().name)
    }

    @Test
    fun wellnessViewModel_readinessVerdictAndStaleSleepCheck() = runBlocking {
        val vm = WellnessViewModel(
            repository = repo,
            stepSensorManager = StepSensorManager(context),
            healthConnectManager = HealthConnectManager(context),
            prefsRepo = prefsRepo
        ).track()

        // Seed default habits explicitly (WellnessViewModel starts clean for new users)
        repo.ensureDefaultHabitsSeeded()
        val initial = vm.uiState.awaitMatching { it.habits.size >= 5 }
        assertTrue(initial.habits.any { it.habit.name.contains("Creatine") })

        // Steps & Badges
        vm.addManualSteps(10_500)
        vm.uiState.awaitMatching { it.todaySteps.steps == 10_500 }
        val badges = vm.badges.awaitMatching { list -> list.any { it.id == "ten_k_steps" && it.earned } }
        assertTrue(badges.first { it.id == "ten_k_steps" }.earned)

        // Manual check-in with high fatigue should drop verdict to ACTIVE RECOVERY
        vm.saveReadiness(sleepQuality = 1, energy = 1, soreness = 5, stress = 5, notes = "Exhausted")
        val lowVerdict = vm.readinessVerdict.awaitMatching { it.hasManualCheckIn && (it.score ?: 100) < 55 }
        assertEquals("ACTIVE RECOVERY", lowVerdict.tierTag.resolve(context.resources))

        // High readiness check-in -> GREEN LIGHT
        vm.saveReadiness(sleepQuality = 5, energy = 5, soreness = 1, stress = 1, notes = "Peak")
        val highVerdict = vm.readinessVerdict.awaitMatching { it.hasSufficientData && (it.score ?: 0) >= 78 }
        assertEquals("GREEN LIGHT", highVerdict.tierTag.resolve(context.resources))

        // Verify whether a 21-day-old stale biometric sleep entry (3.0h) erroneously affects today's readiness!
        val threeWeeksAgo = CoreMetricDomain.shiftDateKey(CoreMetricDomain.todayDateKey(), -21)
        repo.addBiometricLog(
            BiometricLogEntity(
                dateKey = threeWeeksAgo,
                sleepHours = 3.0,
                notes = "Stale old log"
            )
        )
        // Wait for Room invalidation tracker to propagate into WellnessViewModel.readinessVerdict
        kotlinx.coroutines.delay(250)
        val afterStale = vm.readinessVerdict.value
        assertFalse(
            "A 21-day-old sleep entry should NOT appear as today's Sleep factor in readiness verdict (got: ${afterStale.sleepFactor.resolve(context.resources)})",
            afterStale.sleepFactor.resolve(context.resources).contains("3.0h")
        )
    }

    @Test
    fun progressViewModel_excludesWarmupSetsFromPersonalRecords() = runBlocking {
        val today = CoreMetricDomain.todayDateKey()
        repo.saveWorkout(
            title = "Warmup PR Check",
            dateKey = today,
            durationMinutes = 30,
            notes = "",
            sets = listOf(
                WorkoutSetEntity(0, 0, "Leg Press", "Legs", 1, 100.0, 25, true, "WARMUP"),
                WorkoutSetEntity(0, 0, "Barbell Bench Press", "Chest", 2, 80.0, 8, true, "NORMAL")
            )
        )
        val vm = ProgressViewModel(repo).track()
        val state = vm.uiState.awaitMatching { it.totalSessions == 1 }
        assertEquals(91, state.activityHeatmap90Days.size)
        assertFalse(
            "WARMUP sets must be excluded from ProgressViewModel personalRecords leaderboard",
            state.personalRecords.any { it.exerciseName == "Leg Press" }
        )
    }

    @Test
    fun progressViewModel_doesNotDumpFullBodyExercisesIntoBackVolume() = runBlocking {
        val today = CoreMetricDomain.todayDateKey()
        repo.saveWorkout(
            title = "Custom Muscle Check",
            dateKey = today,
            durationMinutes = 30,
            notes = "",
            sets = listOf(
                WorkoutSetEntity(0, 0, "Barbell Bench Press", "Chest", 1, 80.0, 8, true, "NORMAL"),
                WorkoutSetEntity(0, 0, "Kettlebell Swing", "Full Body", 2, 24.0, 15, true, "NORMAL")
            )
        )
        val vm = ProgressViewModel(repo).track()
        val state = vm.uiState.awaitMatching { it.totalSessions == 1 }
        val chestVol = state.weeklyMuscleVolumes.first { it.muscleGroup == "Chest" }
        assertEquals(1, chestVol.workingSets7d)

        val backVol = state.weeklyMuscleVolumes.first { it.muscleGroup == "Back" }
        assertEquals(
            "Unrecognized/Full Body muscle groups should not silently inflate Back weekly working sets",
            0,
            backVol.workingSets7d
        )
        val otherVol = state.weeklyMuscleVolumes.first { it.muscleGroup == "Full Body / Other" }
        assertEquals(1, otherVol.workingSets7d)
    }

    @Test
    fun familyViewModel_groupLifecycleMealPlansGrocerySyncAndToggleGoalUncheck() = runBlocking {
        val vm = FamilyViewModel(repo).track()
        vm.createGroup("Smith Family", "Jordan")
        val withGroup = vm.uiState.awaitMatching { it.activeGroup != null }
        assertEquals("Smith Family", withGroup.activeGroup?.name)
        assertEquals("Jordan", withGroup.activeMemberName)

        vm.addMember("Taylor")
        val withTwoMembers = vm.uiState.awaitMatching { it.members.size == 2 && it.activeMemberName == "Taylor" }
        assertEquals("Taylor", withTwoMembers.activeMemberName)

        vm.saveMealPlan(
            dayOfWeek = "Tue",
            mealSlot = "DINNER",
            title = "Turkey Stir Fry",
            description = "Ground Turkey, Broccoli, Brown Rice",
            calories = 580,
            proteinG = 44,
            carbsG = 52,
            fatG = 16
        )
        vm.uiState.awaitMatching { it.mealPlans.size == 1 }
        vm.generateGroceriesFromFamilyPlans()
        val groceries = vm.groceryItems.awaitMatching { it.size == 3 }
        assertTrue(groceries.any { it.name == "Broccoli" && it.aisle == "Produce" })

        // Create goal -> increment to target -> auto-completes -> try toggling back to incomplete!
        vm.saveWorkoutGoal(
            title = "Weekly Pushups",
            category = "STRENGTH",
            targetValue = 100.0,
            currentValue = 80.0,
            unit = "reps",
            assignedToName = "Everyone"
        )
        val goal = vm.uiState.awaitMatching { it.workoutGoals.size == 1 }.workoutGoals.first()
        assertFalse(goal.completed)

        vm.incrementWorkoutGoal(goal, 20.0)
        val completedGoal = vm.uiState.awaitMatching { it.workoutGoals.first().completed }.workoutGoals.first()
        assertEquals(100.0, completedGoal.currentValue, 0.01)

        // Now user taps checkbox to UNCOMPLETE the goal
        vm.toggleGoalCompleted(completedGoal)
        // Wait for DB roundtrip
        kotlinx.coroutines.delay(300)
        val afterUncheck = vm.uiState.value.workoutGoals.first()
        assertFalse(
            "Tapping toggleGoalCompleted on a completed goal at targetValue must actually unmark it as completed!",
            afterUncheck.completed
        )
    }
}
