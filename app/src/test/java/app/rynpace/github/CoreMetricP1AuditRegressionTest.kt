package app.rynpace.github

import app.rynpace.github.ui.nutrition.recipePortion
import app.rynpace.github.ui.nutrition.asFavorite
import app.rynpace.github.ui.nutrition.matches
import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.CoreMetricRepository
import app.rynpace.github.data.CsvDateOrder
import app.rynpace.github.data.CsvExportHelper
import app.rynpace.github.data.CsvExportScope
import app.rynpace.github.data.ExerciseTemplate
import app.rynpace.github.data.FitnessMigrationImporter
import app.rynpace.github.data.MealSlot
import app.rynpace.github.data.ParsedCsvDateResult
import app.rynpace.github.data.local.CoreMetricDatabase
import app.rynpace.github.data.local.FoodLogEntity
import app.rynpace.github.data.local.ScannedProductHistoryEntity
import app.rynpace.github.data.local.WorkoutSessionEntity
import app.rynpace.github.data.local.WorkoutSessionWithSets
import app.rynpace.github.data.local.WorkoutSetEntity
import app.rynpace.github.data.network.OpenFoodFactsApi
import app.rynpace.github.data.network.OpenFoodFactsNutriments
import app.rynpace.github.data.network.OpenFoodFactsProduct
import app.rynpace.github.data.network.OpenFoodFactsResponse
import app.rynpace.github.data.network.OpenFoodFactsSearchResponse
import app.rynpace.github.data.network.ScannedFoodProduct
import app.rynpace.github.data.network.YukaHealthScorer
import app.rynpace.github.data.platform.BackupRestoreManager
import kotlin.math.roundToInt
import app.rynpace.github.data.preferences.UserPreferencesRepository
import app.rynpace.github.data.preferences.WeightUnit
import app.rynpace.github.ui.nutrition.BarcodeLookupState
import app.rynpace.github.ui.nutrition.FoodSearchState
import app.rynpace.github.ui.nutrition.NutritionViewModel
import app.rynpace.github.ui.workout.DurationAnomalyReason
import app.rynpace.github.ui.workout.WorkoutClock
import app.rynpace.github.ui.workout.WorkoutDraftCodec
import app.rynpace.github.ui.workout.WorkoutDraftMath
import app.rynpace.github.ui.workout.WorkoutViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.TimeZone

/**
 * Deterministic regression tests for all 10 [P1] audit issues:
 * - #27 Canonical workout weights across draft saves/restores
 * - #14 Display-unit changes while a workout draft is active
 * - #81 Prevent stale workout draft writes during finish and discard
 * - #36 Validate elapsed workout time before saving calories and history
 * - #31 Prevent earlier food searches from overwriting newer results
 * - #109 Prevent stale barcode lookups from replacing the active product
 * - #30 Distinguish unknown product nutrients from measured zero
 * - #28 Reject invalid CSV dates instead of assigning them to today
 * - #29 Preserve serving sizes and nutrients in CoreMetric CSV round trips
 * - #32 Keep separate same-day workouts distinct during CSV import
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CoreMetricP1AuditRegressionTest {

    private class FakeWorkoutClock(
        var wallMs: Long = 1_750_000_000_000L,
        var realtimeMs: Long = 10_000L
    ) : WorkoutClock {
        override fun wallTimeMs(): Long = wallMs
        override fun elapsedRealtimeMs(): Long = realtimeMs

        fun advanceMinutes(minutes: Long) {
            val deltaMs = minutes * 60_000L
            wallMs += deltaMs
            realtimeMs += deltaMs
        }
    }

    private lateinit var testDispatcher: kotlinx.coroutines.test.TestDispatcher
    private lateinit var context: Context
    private lateinit var db: CoreMetricDatabase
    private lateinit var repository: CoreMetricRepository
    private lateinit var prefsRepo: UserPreferencesRepository
    private lateinit var initialPrefsBackup: JSONObject
    private var initialDraftJson: String = ""

    private object StubOpenFoodFactsApi : OpenFoodFactsApi {
        override suspend fun getProductByBarcode(barcode: String, fields: String): OpenFoodFactsResponse =
            OpenFoodFactsResponse(status = 0, code = barcode, product = null)

        override suspend fun searchProducts(
            query: String,
            searchSimple: Int,
            action: String,
            json: Int,
            pageSize: Int,
            fields: String
        ): OpenFoodFactsSearchResponse = OpenFoodFactsSearchResponse(products = emptyList())

        override suspend fun findHealthierAlternatives(
            categoryTag: String,
            grades: String,
            sortBy: String,
            pageSize: Int,
            fields: String
        ): OpenFoodFactsSearchResponse = OpenFoodFactsSearchResponse(products = emptyList())
    }

    @Before
    fun setUp() {
        testDispatcher = UnconfinedTestDispatcher()
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, CoreMetricDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = CoreMetricRepository(db, StubOpenFoodFactsApi)
        prefsRepo = UserPreferencesRepository(context)
        runBlocking {
            initialPrefsBackup = prefsRepo.exportBackupJson()
            initialDraftJson = prefsRepo.preferencesFlow.first().activeWorkoutDraftJson
            prefsRepo.setWeightUnit(WeightUnit.KG)
            prefsRepo.setActiveWorkoutDraftJson("")
        }
    }

    @After
    fun tearDown() {
        runBlocking {
            prefsRepo.restoreFromBackupJson(initialPrefsBackup)
            prefsRepo.setActiveWorkoutDraftJson(initialDraftJson)
        }
        db.close()
        Dispatchers.resetMain()
    }

    private suspend fun awaitUntil(timeoutMs: Long = 2_000L, predicate: suspend () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!predicate()) {
            if (System.currentTimeMillis() >= deadline) break
            delay(15L)
        }
    }

    // =========================================================================
    // #27 & #14: Canonical Workout Weights & Active Draft Display-Unit Switches
    // =========================================================================

    @Test
    fun issue27_and_14_canonicalWeightsSurviveRepeatedUnitTogglesAndDraftRestoreWithZeroDrift() = runBlocking {
        val clock = FakeWorkoutClock()
        val vm = WorkoutViewModel(repository, prefsRepo, clock = clock, draftDebounceMs = 20L)
        delay(40L)
        vm.startWorkout("Push Strength", WeightUnit.KG)
        vm.addExercise(ExerciseTemplate("Barbell Bench Press", "Chest"), WeightUnit.KG)
        awaitUntil { vm.activeWorkout.value.exercises.isNotEmpty() }

        val ex = vm.activeWorkout.value.exercises.first()
        val setId = ex.sets.first().localId
        // Enter 100 kg and mark completed
        vm.updateSet(ex.localId, setId, weightInput = "100", reps = "5", weightUnit = WeightUnit.KG)
        vm.toggleSetCompleted(ex.localId, setId)
        vm.flushDraftNow()

        // Switch unit to LB while workout is active -> 100 kg converts to 220.46 lb
        prefsRepo.setWeightUnit(WeightUnit.LB)
        awaitUntil { vm.activeWorkout.value.draftUnit == WeightUnit.LB }
        val afterLb = vm.activeWorkout.value.exercises.first().sets.first()
        assertEquals("220.46", afterLb.weightKg)
        assertEquals(100.0, afterLb.canonicalWeightKg!!, 1e-6)
        assertEquals(WeightUnit.LB, afterLb.inputUnit)

        // Repeated kg <-> lb toggles must introduce zero cumulative drift
        repeat(4) {
            prefsRepo.setWeightUnit(WeightUnit.KG)
            awaitUntil { vm.activeWorkout.value.draftUnit == WeightUnit.KG }
            assertEquals("100", vm.activeWorkout.value.exercises.first().sets.first().weightKg)
            prefsRepo.setWeightUnit(WeightUnit.LB)
            awaitUntil { vm.activeWorkout.value.draftUnit == WeightUnit.LB }
            assertEquals("220.46", vm.activeWorkout.value.exercises.first().sets.first().weightKg)
        }
        vm.flushDraftNow()

        // Recreate ViewModel while preference is LB -> restored draft still preserves canonical 100.0 kg
        val restoredVm = WorkoutViewModel(repository, prefsRepo, clock = clock, draftDebounceMs = 20L)
        awaitUntil { restoredVm.activeWorkout.value.isActive && restoredVm.activeWorkout.value.exercises.isNotEmpty() }
        val restoredSet = restoredVm.activeWorkout.value.exercises.first().sets.first()
        assertEquals("220.46", restoredSet.weightKg)
        assertEquals(100.0, restoredSet.canonicalWeightKg!!, 1e-6)

        // Finish & save while in LB -> persisted Room weight MUST be 100.0 kg (not 45.36 kg!)
        restoredVm.finishAndSaveWorkout(WeightUnit.LB)
        awaitUntil { repository.getWorkoutsOnce().isNotEmpty() }
        val savedWorkouts = repository.getWorkoutsOnce()
        assertEquals(1, savedWorkouts.size)
        assertEquals(100.0, savedWorkouts.first().sets.first().weightKg, 1e-4)
    }

    @Test
    fun issue27_and_14_decimalCommaUnfinishedInputAndLegacyV1DraftHandledSafely() = runBlocking {
        val clock = FakeWorkoutClock()
        val vm = WorkoutViewModel(repository, prefsRepo, clock = clock, draftDebounceMs = 20L)
        delay(40L)
        vm.startWorkout("Squat Session", WeightUnit.KG)
        vm.addExercise(ExerciseTemplate("Barbell Back Squat", "Legs"), WeightUnit.KG)
        awaitUntil { vm.activeWorkout.value.exercises.isNotEmpty() }
        val exId = vm.activeWorkout.value.exercises.first().localId
        vm.addSet(exId)
        val sets = vm.activeWorkout.value.exercises.first().sets

        // Set 1: decimal comma input "102,5" -> canonical 102.5 kg
        vm.updateSet(exId, sets[0].localId, weightInput = "102,5", reps = "5", weightUnit = WeightUnit.KG)
        // Set 2: unfinished input "100." -> must NOT be discarded or reinterpreted as LB on unit switch
        vm.updateSet(exId, sets[1].localId, weightInput = "100.", reps = "5", weightUnit = WeightUnit.KG)

        prefsRepo.setWeightUnit(WeightUnit.LB)
        awaitUntil { vm.activeWorkout.value.draftUnit == WeightUnit.LB }

        val updatedSets = vm.activeWorkout.value.exercises.first().sets
        assertEquals(102.5, updatedSets[0].canonicalWeightKg!!, 1e-6)
        assertEquals(WeightUnit.LB, updatedSets[0].inputUnit)
        // Unfinished input preserved intact with its original KG inputUnit
        assertEquals("100.", updatedSets[1].weightKg)
        assertNull(updatedSets[1].canonicalWeightKg)
        assertEquals(WeightUnit.KG, updatedSets[1].inputUnit)

        // Legacy v1 JSON draft (no codecVersion / canonicalWeightKg) must flag hasAmbiguousLegacyUnit
        val legacyV1Json = """
            {
              "title": "Legacy Push",
              "notes": "",
              "startedAtMs": 1750000000000,
              "exercises": [
                {
                  "localId": 1,
                  "name": "Bench Press",
                  "muscleGroup": "Chest",
                  "sets": [
                    {"localId": 2, "weightKg": "225", "reps": "5", "completed": true, "setType": "NORMAL", "rpe": ""}
                  ]
                }
              ]
            }
        """.trimIndent()
        val decoded = WorkoutDraftCodec.decode(legacyV1Json)
        assertNotNull(decoded)
        assertTrue(decoded!!.hasAmbiguousLegacyUnit)
        assertNull(decoded.exercises.first().sets.first().canonicalWeightKg)
    }

    // =========================================================================
    // #81: Prevent Stale Workout Draft Writes During Finish and Discard
    // =========================================================================

    @Test
    fun issue81_rapidEditFollowedByDiscardOrFinishNeverResurrectsStaleDraft() = runBlocking {
        val clock = FakeWorkoutClock()
        val vm = WorkoutViewModel(repository, prefsRepo, clock = clock, draftDebounceMs = 150L)
        delay(40L)
        vm.startWorkout("Discard Race Session", WeightUnit.KG)
        vm.addExercise(ExerciseTemplate("Barbell Bench Press", "Chest"), WeightUnit.KG)
        awaitUntil { vm.activeWorkout.value.exercises.isNotEmpty() }
        val ex = vm.activeWorkout.value.exercises.first()
        val setId = ex.sets.first().localId

        // Rapid edits + immediate discard BEFORE 150ms debounce fires
        vm.updateSet(ex.localId, setId, weightInput = "90", reps = "8", weightUnit = WeightUnit.KG)
        vm.updateSet(ex.localId, setId, weightInput = "95", reps = "6", weightUnit = WeightUnit.KG)
        vm.discardWorkout()

        // Advance virtual scheduler well past 150ms debounce window AND wait for DataStore IO
        testDispatcher.scheduler.advanceTimeBy(400L)
        testDispatcher.scheduler.runCurrent()
        delay(80L)
        assertEquals("", prefsRepo.preferencesFlow.first().activeWorkoutDraftJson)
        val afterDiscardVm = WorkoutViewModel(repository, prefsRepo, clock = clock, draftDebounceMs = 150L)
        delay(50L)
        assertFalse("Discarded workout must never resurrect", afterDiscardVm.activeWorkout.value.isActive)

        // Now test rapid edits + immediate finish BEFORE debounce fires
        afterDiscardVm.startWorkout("Finish Race Session", WeightUnit.KG)
        afterDiscardVm.addExercise(ExerciseTemplate("Barbell Bench Press", "Chest"), WeightUnit.KG)
        awaitUntil { afterDiscardVm.activeWorkout.value.exercises.isNotEmpty() }
        val ex2 = afterDiscardVm.activeWorkout.value.exercises.first()
        val setId2 = ex2.sets.first().localId
        afterDiscardVm.updateSet(ex2.localId, setId2, weightInput = "110", reps = "5", weightUnit = WeightUnit.KG)
        afterDiscardVm.toggleSetCompleted(ex2.localId, setId2)
        afterDiscardVm.finishAndSaveWorkout(WeightUnit.KG)

        // Advance virtual scheduler well past 150ms debounce window
        awaitUntil { repository.getWorkoutsOnce().isNotEmpty() }
        testDispatcher.scheduler.advanceTimeBy(400L)
        testDispatcher.scheduler.runCurrent()
        delay(80L)
        assertEquals("", prefsRepo.preferencesFlow.first().activeWorkoutDraftJson)
        assertEquals(1, repository.getWorkoutsOnce().size)

        val afterFinishVm = WorkoutViewModel(repository, prefsRepo, clock = clock, draftDebounceMs = 150L)
        delay(50L)
        assertFalse("Finished workout must never resurrect", afterFinishVm.activeWorkout.value.isActive)
    }

    @Test
    fun issue81_discardThenImmediateNewSessionPreservesNewSessionDraftOnly() = runBlocking {
        val clock = FakeWorkoutClock()
        val vm = WorkoutViewModel(repository, prefsRepo, clock = clock, draftDebounceMs = 100L)
        delay(40L)
        vm.startWorkout("Old Session A", WeightUnit.KG)
        vm.addExercise(ExerciseTemplate("Barbell Bench Press", "Chest"), WeightUnit.KG)
        awaitUntil { vm.activeWorkout.value.exercises.isNotEmpty() }

        // Discard A and immediately start B within debounce window
        vm.discardWorkout()
        vm.startWorkout("Fresh Session B", WeightUnit.KG)
        vm.addExercise(ExerciseTemplate("Pull-Ups", "Back"), WeightUnit.KG)
        awaitUntil { vm.activeWorkout.value.exercises.isNotEmpty() }

        // Advance virtual scheduler past 100ms debounce so B's debounced save commits (and stale A never overwrites)
        awaitUntil {
            testDispatcher.scheduler.advanceTimeBy(150L)
            testDispatcher.scheduler.runCurrent()
            val decoded = WorkoutDraftCodec.decode(prefsRepo.preferencesFlow.first().activeWorkoutDraftJson)
            decoded?.title == "Fresh Session B" && decoded.exercises.isNotEmpty()
        }
        val persisted = WorkoutDraftCodec.decode(prefsRepo.preferencesFlow.first().activeWorkoutDraftJson)
        assertNotNull(persisted)
        assertEquals("Fresh Session B", persisted!!.title)
        assertEquals("Pull-Ups", persisted.exercises.first().name)
    }

    // =========================================================================
    // #36: Validate Elapsed Workout Time Before Saving Calories and History
    // =========================================================================

    @Test
    fun issue36_overnightForgottenWorkoutFlagsAnomalyWhileNormalMidnightCrossingSavesCleanly() = runBlocking {
        // Start at 2025-05-10 23:45:00 UTC
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(2025, Calendar.MAY, 10, 23, 45, 0)
        }
        val clock = FakeWorkoutClock(wallMs = cal.timeInMillis, realtimeMs = 100_000L)
        val vm = WorkoutViewModel(repository, prefsRepo, clock = clock, draftDebounceMs = 20L)
        delay(40L)

        // 1) Genuine short workout crossing midnight (23:45 -> 00:30 = 45 min) -> NO anomaly!
        vm.startWorkout("Late Night Pull", WeightUnit.KG)
        vm.addExercise(ExerciseTemplate("Barbell Row", "Back"), WeightUnit.KG)
        awaitUntil { vm.activeWorkout.value.exercises.isNotEmpty() }
        val ex1 = vm.activeWorkout.value.exercises.first()
        vm.updateSet(ex1.localId, ex1.sets.first().localId, weightInput = "80", reps = "8", weightUnit = WeightUnit.KG)
        vm.toggleSetCompleted(ex1.localId, ex1.sets.first().localId)
        clock.advanceMinutes(45)

        vm.finishAndSaveWorkout(WeightUnit.KG)
        awaitUntil { repository.getWorkoutsOnce().size == 1 }
        assertNull("Normal 45-min midnight crossing must not trigger anomaly", vm.durationAnomalyPrompt.value)
        val firstSaved = repository.getWorkoutsOnce().first()
        assertEquals(45, firstSaved.session.durationMinutes)

        // 2) Forgotten overnight workout (8 hours = 480 min) -> MUST flag anomaly instead of saving 480 min!
        vm.startWorkout("Forgotten Overnight", WeightUnit.KG)
        vm.addExercise(ExerciseTemplate("Barbell Bench Press", "Chest"), WeightUnit.KG)
        awaitUntil { vm.activeWorkout.value.exercises.isNotEmpty() }
        val ex2 = vm.activeWorkout.value.exercises.first()
        vm.updateSet(ex2.localId, ex2.sets.first().localId, weightInput = "80", reps = "8", weightUnit = WeightUnit.KG)
        vm.toggleSetCompleted(ex2.localId, ex2.sets.first().localId)
        clock.advanceMinutes(480)

        vm.finishAndSaveWorkout(WeightUnit.KG)
        delay(50L)
        val prompt = vm.durationAnomalyPrompt.value
        assertNotNull("8-hour elapsed workout must prompt for duration confirmation", prompt)
        assertEquals(DurationAnomalyReason.UNUSUALLY_LONG, prompt!!.reason)
        assertEquals(480, prompt.detectedMinutes)
        assertEquals(1, repository.getWorkoutsOnce().size) // Not saved yet!

        // Confirm with corrected 50 minutes -> both history duration AND calorie burn use 50 min
        vm.confirmDurationAnomalyAndSave(50)
        awaitUntil { repository.getWorkoutsOnce().size == 2 }
        assertNull(vm.durationAnomalyPrompt.value)
        val savedList = repository.getWorkoutsOnce()
        assertEquals(2, savedList.size)
        val correctedSession = savedList.first { it.session.title == "Forgotten Overnight" }.session
        assertEquals(50, correctedSession.durationMinutes)
        val expectedBurn50 = ((50 * 6.5) + (80.0 * 8 * 0.015)).roundToInt().coerceIn(25, 1800)
        val inflatedBurn480 = ((480 * 6.5) + (80.0 * 8 * 0.015)).roundToInt().coerceIn(25, 1800)
        assertEquals(expectedBurn50, correctedSession.estimatedCaloriesBurned)
        assertTrue(correctedSession.estimatedCaloriesBurned < inflatedBurn480 / 3)
    }

    @Test
    fun issue36_backwardClockJumpHandledSafelyAndEditedSessionPreservesDuration() = runBlocking {
        val clock = FakeWorkoutClock(wallMs = 1_750_000_000_000L, realtimeMs = 500_000L)
        val vm = WorkoutViewModel(repository, prefsRepo, clock = clock, draftDebounceMs = 20L)
        delay(40L)

        // Monotonic available while wall clock jumps backward 2 hours -> monotonic 35 min used cleanly!
        vm.startWorkout("Clock Shift Test", WeightUnit.KG)
        vm.addExercise(ExerciseTemplate("Barbell Back Squat", "Legs"), WeightUnit.KG)
        awaitUntil { vm.activeWorkout.value.exercises.isNotEmpty() }
        val ex = vm.activeWorkout.value.exercises.first()
        vm.updateSet(ex.localId, ex.sets.first().localId, weightInput = "100", reps = "5", weightUnit = WeightUnit.KG)
        vm.toggleSetCompleted(ex.localId, ex.sets.first().localId)
        clock.wallMs -= 120 * 60_000L // backward wall-clock jump
        clock.realtimeMs += 35 * 60_000L // monotonic progressed 35 min
        vm.finishAndSaveWorkout(WeightUnit.KG)
        awaitUntil { repository.getWorkoutsOnce().isNotEmpty() }
        assertNull(vm.durationAnomalyPrompt.value)
        val saved = repository.getWorkoutsOnce().first()
        assertEquals(35, saved.session.durationMinutes)

        // When monotonic anchor is unavailable (e.g., reboot) and wall clock moved backward -> flags anomaly!
        val rebootDraft = app.rynpace.github.ui.workout.ActiveWorkoutState(
            isActive = true,
            title = "Reboot Backward Clock",
            startedAtMs = 2_000_000_000_000L,
            accumulatedActiveMs = 0L,
            activeSegmentRealtimeMs = null
        )
        val eval = WorkoutDraftMath.evaluateElapsedDuration(
            draft = rebootDraft,
            nowWallMs = 1_999_000_000_000L,
            nowRealtimeMs = 50_000L,
            validSetCount = 10
        )
        assertTrue(eval.isAnomalous)
        assertEquals(DurationAnomalyReason.CLOCK_MOVED_BACKWARD, eval.reason)

        // Editing an existing session preserves its recorded duration (35 min) even hours later
        vm.editPastWorkout(saved, WeightUnit.KG)
        clock.advanceMinutes(600)
        vm.finishAndSaveWorkout(WeightUnit.KG)
        awaitUntil { !vm.activeWorkout.value.isActive }
        assertNull(vm.durationAnomalyPrompt.value)
        assertEquals(35, repository.getWorkoutsOnce().first().session.durationMinutes)
    }

    // =========================================================================
    // #31: Prevent Earlier Food Searches From Overwriting Newer Results
    // =========================================================================

    @Test
    fun issue90_simpleModeSurvivesReloadWithoutRewritingTheDraft(): Unit = runBlocking {
        val draft = """{"setType":"DROP","rpe":"8","reps":"10","weightKg":"20"}"""
        prefsRepo.setActiveWorkoutDraftJson(draft)
        for (mode in listOf(true, false)) {
            prefsRepo.setSimpleSetEntry(mode)
            val prefs = app.rynpace.github.data.preferences.UserPreferencesRepository(context).preferencesFlow.first()
            assertEquals(mode, prefs.simpleSetEntry)
            assertEquals(draft, prefs.activeWorkoutDraftJson)
        }
    }

    @Test
    fun issue25_familyNavigationPreferenceKeepsGroupsAndRestoresSelection() = runBlocking {
        val first = repository.createFamilyGroup("One", "Alex").getOrThrow()
        repository.createFamilyGroup("Two", "Sam").getOrThrow()
        val handle = androidx.lifecycle.SavedStateHandle()
        val family = app.rynpace.github.ui.family.FamilyViewModel(repository, handle)
        family.selectGroup(first.id)
        prefsRepo.setShowFamilyTab(false)
        assertFalse(prefsRepo.preferencesFlow.first().showFamilyTab)
        assertEquals(2, repository.observeFamilyGroups().first().size)
        prefsRepo.setShowFamilyTab(true)
        assertTrue(prefsRepo.preferencesFlow.first().showFamilyTab)
        val restored = app.rynpace.github.ui.family.FamilyViewModel(repository, handle)
        assertEquals(first.id, kotlinx.coroutines.withTimeout(5000) {
            restored.uiState.first { it.groups.isNotEmpty() }.activeGroup?.id
        })
    }

    @Test
    fun issue135_editKeepsPastLogAndFavoriteRemovalUsesWholeServing(): Unit = runBlocking {
        val vm = NutritionViewModel(repository, prefsRepo)
        for (v in listOf("0", "-1", "", "NaN", "Infinity", "101")) assertNull(recipePortion(v))
        val original = app.rynpace.github.data.local.SavedRecipeEntity(name = "Bowl", servingGrams = 240.0,
            caloriesPerServing = 300.0, proteinPerServingG = 18.0, carbsPerServingG = 35.0, fatPerServingG = 10.0)
        val saved = original.copy(id = repository.saveRecipe(original))
        vm.logSavedRecipe(saved, MealSlot.LUNCH, recipePortion("0,5")!!)
        awaitUntil { repository.getAllFoodLogsOnce().size == 1 }
        val past = repository.getAllFoodLogsOnce().single()
        assertEquals(120.0, past.servingGrams, 0.0)
        assertEquals(150.0, past.calories, 0.0)
        vm.editRecipe(saved.copy(caloriesPerServing = 350.0))
        awaitUntil { db.nutritionDao().getSavedRecipesOnce().single().caloriesPerServing == 350.0 }
        val edited = db.nutritionDao().getSavedRecipesOnce().single()
        assertEquals(saved.id, edited.id)
        vm.logSavedRecipe(edited, MealSlot.DINNER, recipePortion("2")!!)
        awaitUntil { repository.getAllFoodLogsOnce().size == 2 }
        val logs = repository.getAllFoodLogsOnce()
        assertTrue(past in logs)
        val newer = logs.first { it.id != past.id }
        assertEquals(700.0, newer.calories, 0.0)
        assertEquals(480.0, newer.servingGrams, 0.0)
        val other = past.copy(brand = "Another brand")
        vm.saveFoodAsFavorite(past)
        vm.saveFoodAsFavorite(other)
        awaitUntil { db.nutritionDao().getAllFavoriteFoodsOnce().size == 2 }
        val target = db.nutritionDao().getAllFavoriteFoodsOnce().single { it.matches(past.asFavorite()) }
        vm.deleteFavoriteFood(target.id)
        awaitUntil { vm.removedFavorite.value != null }
        assertTrue(db.nutritionDao().getAllFavoriteFoodsOnce().single().matches(other.asFavorite()))
        vm.undoFavorite(target)
        vm.undoFavorite(target)
        awaitUntil { db.nutritionDao().getAllFavoriteFoodsOnce().size == 2 }
        var now = 100L
        val delayed = NutritionViewModel(repository, prefsRepo, monotonicNowMs = { now })
        val restored = db.nutritionDao().getAllFavoriteFoodsOnce().single { it.matches(past.asFavorite()) }
        delayed.deleteFavoriteFood(restored.id)
        delayed.deleteFavoriteFood(restored.id)
        awaitUntil { delayed.removedFavorite.value != null }
        now += 8000L
        delayed.undoFavorite(restored)
        assertNull(delayed.removedFavorite.value)
        assertTrue(db.nutritionDao().getAllFavoriteFoodsOnce().single().matches(other.asFavorite()))
        assertEquals(2, repository.getAllFoodLogsOnce().size)
    }

    @Test
    fun issue111_mealPrepPersistsKnownMassOrUnweighedTotalsAndScalesOnce() = runBlocking {
        val vm = NutritionViewModel(repository, prefsRepo)
        fun batch(name: String, grams: Double?) = vm.logMealPrepBatchPortion(name, 2000.0, 100.0, 150.0,
            50.0, 5, MealSlot.LUNCH, true, "rice", false, grams)
        batch("Measured", 1000.0)
        batch("Unmeasured", null)
        awaitUntil { db.nutritionDao().getSavedRecipesOnce().size == 2 }
        val recipes = db.nutritionDao().getSavedRecipesOnce().associateBy { it.name }
        assertEquals(200.0, recipes.getValue("Measured").servingGrams, 0.0)
        assertEquals(0.0, recipes.getValue("Unmeasured").servingGrams, 0.0)
        vm.logSavedRecipe(recipes.getValue("Measured"), MealSlot.LUNCH, 2.0)
        vm.logSavedRecipe(recipes.getValue("Unmeasured"), MealSlot.LUNCH, 0.5)
        awaitUntil { repository.getAllFoodLogsOnce().size == 4 }
        val foods = repository.getAllFoodLogsOnce().associateBy { it.name }
        assertEquals(200.0, foods.getValue("Measured (1/5 batch)").servingGrams, 0.0)
        assertEquals(400.0, foods.getValue("Measured").servingGrams, 0.0)
        assertEquals(800.0, foods.getValue("Measured").calories, 0.0)
        assertEquals(200.0, foods.getValue("Unmeasured").calories, 0.0)
        assertEquals(0.0, foods.getValue("Unmeasured").servingGrams, 0.0)
        assertEquals("CALORIE_ONLY", foods.getValue("Unmeasured").servingType)
    }

    @Test
    fun issue79_requestsCancelOnEditAndDismissAndCoalesceWhileLoading() = runBlocking {
        val starts = mutableListOf<String>()
        val stops = mutableListOf<String>()
        val vm = NutritionViewModel(repository = repository, prefsRepo = prefsRepo,
            searchFoodsFetcher = { term ->
                starts += term
                try { kotlinx.coroutines.awaitCancellation() } finally { stops += term }
            })
        vm.searchFoods("oats")
        vm.searchFoods(" oats ")
        assertEquals(listOf("oats"), starts)
        vm.updateSearchQuery("apple")
        assertEquals(starts, stops)
        vm.searchFoods("apple")
        vm.searchFoods("milk")
        assertEquals(listOf("oats", "apple"), stops)
        vm.clearFoodSearch()
        assertEquals(listOf("oats", "apple", "milk"), stops)
        assertEquals(FoodSearchState.Idle, vm.searchState.value)
    }

    @Test
    fun issue88_explanationReconcilesWithGradesFallbackAndAdjustments() {
        fun score(raw: OpenFoodFactsProduct) = YukaHealthScorer.mapProduct(raw)
        val a = OpenFoodFactsProduct(nutriScoreGrade = "a", novaGroup = 4)
        val processed = score(a)
        assertEquals(86, processed.healthScore)
        assertTrue(processed.scoreExplanation!!.contains("92.0 rounds to 92"))
        assertTrue(processed.scoreExplanation!!.contains("subtracts 6"))
        val capped = score(a.copy(additivesTags = listOf("en:e102")))
        assertEquals(49, capped.healthScore)
        assertTrue(capped.scoreExplanation!!.contains("caps the result at 49"))
        val estimate = score(OpenFoodFactsProduct(nutriments = OpenFoodFactsNutriments(
            energyKcal100g = 60.0, sugars100g = 1.0, proteins100g = 2.0)))
        assertEquals(81, estimate.healthScore)
        assertTrue(estimate.scoreExplanation!!.contains("Fallback estimate"))
        assertTrue(estimate.scoreExplanation!!.contains("Missing"))
        assertTrue(estimate.scoreExplanation!!.contains("Final score 81/100"))
        val blank = score(OpenFoodFactsProduct())
        assertFalse(blank.hasSufficientRatingData)
        assertTrue(blank.scoreExplanation!!.contains("Insufficient"))
    }

    @Test
    fun issue31_staleFoodSearchResultsAndErrorsNeverOverwriteNewerQueryOrClearedState() = runBlocking {
        val deferreds = mutableMapOf<String, CompletableDeferred<Result<List<ScannedFoodProduct>>>>()
        val vm = NutritionViewModel(
            repository = repository,
            prefsRepo = prefsRepo,
            searchFoodsFetcher = { q ->
                deferreds.getOrPut(q) { CompletableDeferred() }.await()
            }
        )

        val oatsProduct = ScannedFoodProduct("111111", "Rolled Oats", "Quaker", 40.0, 389.0, 16.9, 66.3, 6.9)
        val milkProduct = ScannedFoodProduct("222222", "Whole Milk", "Dairy", 250.0, 61.0, 3.2, 4.8, 3.3)

        // Start "oats", then "milk"; resolve "milk" first, then late "oats"
        vm.searchFoods("oats")
        vm.searchFoods("milk")
        deferreds["milk"]!!.complete(Result.success(listOf(milkProduct)))
        val milkState = vm.searchState.value as FoodSearchState.Results
        assertEquals("milk", milkState.query)

        // Late "oats" success must NOT overwrite "milk"
        deferreds["oats"]!!.complete(Result.success(listOf(oatsProduct)))
        val afterLateSuccess = vm.searchState.value as FoodSearchState.Results
        assertEquals("milk", afterLateSuccess.query)
        assertEquals("Whole Milk", afterLateSuccess.items.first().name)

        // Now test late failure from earlier search not overwriting newer search
        deferreds.clear()
        vm.searchFoods("slowfail")
        vm.searchFoods("fresh")
        deferreds["fresh"]!!.complete(Result.success(listOf(milkProduct)))
        deferreds["slowfail"]!!.complete(Result.failure(RuntimeException("Timeout")))
        assertTrue(vm.searchState.value is FoodSearchState.Results)
        assertEquals("fresh", (vm.searchState.value as FoodSearchState.Results).query)

        // Clearing search while request is in flight -> stays Idle when late result arrives
        deferreds.clear()
        vm.searchFoods("dismissed")
        vm.clearFoodSearch()
        assertEquals(FoodSearchState.Idle, vm.searchState.value)
        deferreds["dismissed"]!!.complete(Result.success(listOf(oatsProduct)))
        assertEquals(FoodSearchState.Idle, vm.searchState.value)
    }

    // =========================================================================
    // #109: Prevent Stale Barcode Lookups From Replacing Active Product
    // =========================================================================

    @Test
    fun issue109_staleBarcodeLookupsNeverReplaceNewerScanDismissedModalOrDirectInspection() = runBlocking {
        val deferreds = mutableMapOf<String, CompletableDeferred<Result<ScannedFoodProduct>>>()
        val vm = NutritionViewModel(
            repository = repository,
            prefsRepo = prefsRepo,
            barcodeLookupFetcher = { code ->
                deferreds.getOrPut(code) { CompletableDeferred() }.await()
            },
            alternativesFetcher = { emptyList() }
        )

        val productA = ScannedFoodProduct("11111111", "Product A", "BrandA", 100.0, 200.0, 10.0, 20.0, 5.0)
        val productB = ScannedFoodProduct("22222222", "Product B", "BrandB", 100.0, 150.0, 15.0, 10.0, 3.0)
        val searchDirect = ScannedFoodProduct("33333333", "Direct Search Pick", "BrandC", 100.0, 120.0, 12.0, 12.0, 2.0)

        // 1) Scan A, then scan B; B resolves first, then A resolves late -> B must remain active!
        vm.lookupBarcode("11111111")
        vm.lookupBarcode("22222222")
        deferreds["22222222"]!!.complete(Result.success(productB))
        assertEquals("22222222", (vm.barcodeState.value as BarcodeLookupState.Found).product.barcode)

        deferreds["11111111"]!!.complete(Result.success(productA))
        assertEquals("22222222", (vm.barcodeState.value as BarcodeLookupState.Found).product.barcode)

        // 2) Delayed error from older barcode C must not replace active barcode B
        deferreds.clear()
        vm.lookupBarcode("44444444")
        vm.lookupBarcode("22222222")
        deferreds["22222222"]!!.complete(Result.success(productB))
        deferreds["44444444"]!!.complete(Result.failure(RuntimeException("Network timeout")))
        assertTrue(vm.barcodeState.value is BarcodeLookupState.Found)
        assertEquals("22222222", (vm.barcodeState.value as BarcodeLookupState.Found).product.barcode)

        // 3) Dismissing scanner (clearBarcodeState) invalidates in-flight lookup -> stays Idle
        deferreds.clear()
        vm.lookupBarcode("55555555")
        vm.clearBarcodeState()
        assertEquals(BarcodeLookupState.Idle, vm.barcodeState.value)
        deferreds["55555555"]!!.complete(Result.success(productA))
        assertEquals(BarcodeLookupState.Idle, vm.barcodeState.value)

        // 4) Directly inspecting a search product invalidates an in-flight barcode lookup
        deferreds.clear()
        vm.lookupBarcode("66666666")
        vm.inspectProductDirectly(searchDirect)
        deferreds["66666666"]!!.complete(Result.success(productA))
        assertEquals("33333333", (vm.barcodeState.value as BarcodeLookupState.Found).product.barcode)
    }

    // =========================================================================
    // #30: Distinguish Unknown Product Nutrients From Measured Zero
    // =========================================================================

    @Test
    fun issue30_unknownNutrientsStayNullAndSuppressFalseBadgesWhileExplicitZeroSurvivesScaling() = runBlocking {
        // 1) Missing nutrients payload -> null measured fields, incomplete data rating, NO false Low Sugar / Low Sodium badges
        val incompleteRaw = OpenFoodFactsProduct(
            code = "999000111",
            productName = "Mystery Snack",
            brands = "Unknown Brand",
            nutriments = OpenFoodFactsNutriments(
                energyKcal100g = null,
                energyKcal = null,
                proteins100g = null,
                carbohydrates100g = null,
                fat100g = null,
                sugars100g = null,
                saturatedFat100g = null,
                sodium100g = null,
                salt100g = null
            ),
            nutriScoreGrade = null
        )
        val mappedIncomplete = YukaHealthScorer.mapProduct(incompleteRaw)
        assertNull(mappedIncomplete.measuredKcalPer100g)
        assertNull(mappedIncomplete.measuredProteinPer100g)
        assertNull(mappedIncomplete.measuredCarbsPer100g)
        assertNull(mappedIncomplete.measuredFatPer100g)
        assertNull(mappedIncomplete.measuredSugarPer100g)
        assertTrue(mappedIncomplete.hasMissingCoreMacros)
        assertFalse(mappedIncomplete.hasSufficientRatingData)
        assertEquals("Incomplete Data", mappedIncomplete.healthRating)
        assertFalse(mappedIncomplete.positives.any { it.title == "Low Sugar" })
        assertFalse(mappedIncomplete.positives.any { it.title == "Low Saturated Fat" })
        assertFalse(mappedIncomplete.positives.any { it.title == "Low Sodium" })

        // 2) Explicit zero-calorie beverage (0.0 across macros) -> measured fields are 0.0 (NOT null!) and scale cleanly
        val zeroSodaRaw = OpenFoodFactsProduct(
            code = "999000222",
            productName = "Sparkling Water Zero",
            brands = "Pure",
            nutriments = OpenFoodFactsNutriments(
                energyKcal100g = 0.0,
                proteins100g = 0.0,
                carbohydrates100g = 0.0,
                fat100g = 0.0,
                sugars100g = 0.0,
                saturatedFat100g = 0.0,
                sodium100g = 0.0
            ),
            nutriScoreGrade = "a"
        )
        val mappedZero = YukaHealthScorer.mapProduct(zeroSodaRaw)
        assertEquals(0.0, mappedZero.measuredKcalPer100g!!, 1e-6)
        assertEquals(0.0, mappedZero.measuredSugarPer100g!!, 1e-6)
        assertFalse(mappedZero.hasMissingCoreMacros)
        assertTrue(mappedZero.hasSufficientRatingData)

        // Logging explicit zero product scales 250g -> 0.0 kcal cleanly
        val vm = NutritionViewModel(repository, prefsRepo)
        vm.logScannedProduct(MealSlot.SNACKS, mappedZero, 250.0)
        awaitUntil(timeoutMs = 10_000L) { repository.getAllFoodLogsOnce().any { it.barcode == "999000222" } }
        val loggedZero = repository.getAllFoodLogsOnce().single { it.barcode == "999000222" }
        assertEquals(250.0, loggedZero.servingGrams, 1e-6)
        assertEquals(0.0, loggedZero.calories, 1e-6)
    }

    // =========================================================================
    // #28: Reject Invalid CSV Dates Instead of Assigning Them to Today
    // =========================================================================

    @Test
    fun issue28_rejectsInvalidBlankAndAmbiguousCsvDatesWithoutCreatingTodayRecords() = runBlocking {
        val today = CoreMetricDomain.todayDateKey()

        // Unit checks on strict date parser
        assertTrue(FitnessMigrationImporter.parseStrictCsvDate("2025-02-31") is ParsedCsvDateResult.Invalid)
        assertTrue(FitnessMigrationImporter.parseStrictCsvDate("2025-02-29") is ParsedCsvDateResult.Invalid) // non-leap
        assertTrue(FitnessMigrationImporter.parseStrictCsvDate("") is ParsedCsvDateResult.Invalid)
        assertTrue(FitnessMigrationImporter.parseStrictCsvDate("not-a-date") is ParsedCsvDateResult.Invalid)

        val ambiguous = FitnessMigrationImporter.parseStrictCsvDate("04/05/2025", CsvDateOrder.AUTO_REJECT_AMBIGUOUS)
        assertTrue(ambiguous is ParsedCsvDateResult.Invalid && ambiguous.isAmbiguous)

        val explicitDayFirst = FitnessMigrationImporter.parseStrictCsvDate("04/05/2025", CsvDateOrder.DAY_FIRST)
        assertEquals("2025-05-04", (explicitDayFirst as ParsedCsvDateResult.Valid).dateKey)

        val explicitMonthFirst = FitnessMigrationImporter.parseStrictCsvDate("04/05/2025", CsvDateOrder.MONTH_FIRST)
        assertEquals("2025-04-05", (explicitMonthFirst as ParsedCsvDateResult.Valid).dateKey)

        // Valid leap day & named-month dates accepted
        assertEquals("2024-02-29", (FitnessMigrationImporter.parseStrictCsvDate("2024-02-29") as ParsedCsvDateResult.Valid).dateKey)
        assertEquals("2025-01-14", (FitnessMigrationImporter.parseStrictCsvDate("14 Jan 2025") as ParsedCsvDateResult.Valid).dateKey)
        assertEquals("2025-01-14", (FitnessMigrationImporter.parseStrictCsvDate("Jan 14, 2025") as ParsedCsvDateResult.Valid).dateKey)

        // Workout CSV with mixed valid + invalid/blank/ambiguous rows: only valid row imports, NO today fallback!
        val mixedWorkoutCsv = """
            Date,Workout Name,Exercise Name,Weight,Reps
            2025-02-31,Bad Feb,Bench Press,80,5
            ,Blank Date,Bench Press,80,5
            04/05/2025,Ambiguous Date,Bench Press,80,5
            2024-02-29,Leap Day Lift,Bench Press,90,5
        """.trimIndent()
        val workoutRes = FitnessMigrationImporter.importWorkoutsCsv(repository, mixedWorkoutCsv)
        assertTrue(workoutRes.isSuccess)
        val wSummary = workoutRes.getOrThrow()
        assertEquals(1, wSummary.sessionsOrDaysImported)
        assertEquals(3, wSummary.rejectedRows.size)
        val savedWorkouts = repository.getWorkoutsOnce()
        assertEquals(1, savedWorkouts.size)
        assertEquals("2024-02-29", savedWorkouts.first().session.dateKey)
        assertNotEquals(today, savedWorkouts.first().session.dateKey)

        // Nutrition CSV with ONLY invalid dates fails cleanly with row details & zero rows inserted
        val allBadFoodCsv = """
            Date,Meal,Food,Calories,Protein,Carbs,Fat
            2025-02-31,Lunch,Bad Date Salad,400,30,40,10
            ,Dinner,Blank Date Soup,350,20,30,8
        """.trimIndent()
        val badFoodRes = FitnessMigrationImporter.importNutritionCsv(repository, allBadFoodCsv)
        assertTrue("All-invalid nutrition CSV must fail", badFoodRes.isFailure)
        assertTrue(repository.getAllFoodLogsOnce().isEmpty())
    }

    // =========================================================================
    // #29: Preserve Serving Sizes and Nutrients in CoreMetric CSV Round Trips
    // =========================================================================

    @Test
    fun issue29_coreMetricNutritionCsvRoundTripPreservesServingsMicronutrientsAndScaling() = runBlocking {
        verifyNutritionRoundTrip(throughPreview = false)
    }

    @Test
    fun issue29_settingsPreviewPreservesAllNutrientsAndDetectsReimport() = runBlocking {
        verifyNutritionRoundTrip(throughPreview = true)
    }

    @Test
    fun issue12_previewRejectsInvalidNutrientsWithoutWritingAndCommitsOnlyValidRows() = runBlocking {
        val csv = """
            Date,MealSlot,FoodName,Brand,Barcode,ServingGrams,CaloriesKcal,ProteinG,CarbsG,FatG,FiberG,SugarG,SodiumMg
            2026-04-20,LUNCH,Oats,Test,001234,150,320,10,50,9,6.2,4,125
            2026-04-20,LUNCH,Bad sodium,Test,001235,150,320,10,50,9,6.2,4,-1
            2026-04-20,LUNCH,Bad fiber,Test,001236,150,320,10,50,9,abc,4,125
        """.trimIndent()
        val preview = FitnessMigrationImporter.previewNutritionCsvTyped(repository, csv).getOrThrow()
        assertEquals(3, preview.totalDataRows)
        assertEquals(1, preview.acceptedRowCount)
        assertEquals(2, preview.rejectedRowCount)
        assertTrue(preview.rejectedRows.any { it.reason.contains("sodium", ignoreCase = true) })
        assertTrue(preview.rejectedRows.any { it.reason.contains("fiber", ignoreCase = true) })
        assertTrue(repository.getAllFoodLogsOnce().isEmpty())

        FitnessMigrationImporter.commitTypedPreview(repository, preview).getOrThrow()
        val saved = repository.getAllFoodLogsOnce().single()
        assertEquals("001234", saved.barcode)
        assertEquals(6.2, saved.fiberG, 1e-4)
        assertEquals(4.0, saved.sugarG, 1e-4)
        assertEquals(125.0, saved.sodiumMg, 1e-4)
    }

    private suspend fun verifyNutritionRoundTrip(throughPreview: Boolean) {
        val originalMeal = FoodLogEntity(
            dateKey = "2025-05-12",
            mealSlot = MealSlot.LUNCH.key,
            name = "Greek \"Classic\" Bowl, 2%",
            brand = "Fage Farm",
            barcode = "0012345678905",
            servingGrams = 250.0,
            calories = 500.0,
            proteinG = 42.5,
            carbsG = 35.0,
            fatG = 14.5,
            fiberG = 6.2,
            sugarG = 8.4,
            satFatG = 3.1,
            sodiumMg = 420.0,
            vitaminAMcg = 180.0,
            vitaminCMg = 24.5,
            vitaminDMcg = 4.2,
            vitaminB12Mcg = 1.8,
            calciumMg = 310.0,
            ironMg = 2.4,
            potassiumMg = 540.0,
            magnesiumMg = 62.0,
            zincMg = 3.5,
            healthScore = 88
        )
        val blankOptionalsMeal = FoodLogEntity(
            dateKey = "2025-05-12",
            mealSlot = MealSlot.SNACKS.key,
            name = "Sparkling Water",
            brand = "",
            barcode = null,
            servingGrams = 330.0,
            calories = 0.0,
            proteinG = 0.0,
            carbsG = 0.0,
            fatG = 0.0,
            healthScore = null
        )

        val exportedCsv = CsvExportHelper.buildCsvContent(
            scope = CsvExportScope.NUTRITION,
            workouts = emptyList(),
            foodLogs = listOf(originalMeal, blankOptionalsMeal)
        )

        val importRes = if (throughPreview) {
            val preview = FitnessMigrationImporter.previewNutritionCsvTyped(repository, exportedCsv).getOrThrow()
            assertTrue(repository.getAllFoodLogsOnce().isEmpty())
            val prepared = preview.preparedNewFoods.first { it.name == originalMeal.name }
            assertEquals(originalMeal, prepared.copy(createdAtEpochMs = originalMeal.createdAtEpochMs))
            FitnessMigrationImporter.commitTypedPreview(repository, preview)
        } else {
            FitnessMigrationImporter.importNutritionCsv(repository, exportedCsv)
        }
        assertTrue("Round-trip import must succeed: ${importRes.exceptionOrNull()}", importRes.isSuccess)
        val summary = importRes.getOrThrow()
        assertEquals("Rynpace CSV", summary.sourceFormat)
        assertEquals(2, summary.rowsImported)

        val imported = repository.getAllFoodLogsOnce()
        val reimportedMeal = imported.first { it.name == "Greek \"Classic\" Bowl, 2%" }
        assertEquals("Fage Farm", reimportedMeal.brand)
        assertEquals("0012345678905", reimportedMeal.barcode)
        assertEquals(88, reimportedMeal.healthScore)
        assertEquals(250.0, reimportedMeal.servingGrams, 1e-4)
        assertEquals(500.0, reimportedMeal.calories, 1e-4)
        assertEquals(42.5, reimportedMeal.proteinG, 1e-4)
        assertEquals(35.0, reimportedMeal.carbsG, 1e-4)
        assertEquals(14.5, reimportedMeal.fatG, 1e-4)
        assertEquals(6.2, reimportedMeal.fiberG, 1e-4)
        assertEquals(8.4, reimportedMeal.sugarG, 1e-4)
        assertEquals(3.1, reimportedMeal.satFatG, 1e-4)
        assertEquals(420.0, reimportedMeal.sodiumMg, 1e-4)
        assertEquals(180.0, reimportedMeal.vitaminAMcg, 1e-4)
        assertEquals(24.5, reimportedMeal.vitaminCMg, 1e-4)
        assertEquals(4.2, reimportedMeal.vitaminDMcg, 1e-4)
        assertEquals(1.8, reimportedMeal.vitaminB12Mcg, 1e-4)
        assertEquals(310.0, reimportedMeal.calciumMg, 1e-4)
        assertEquals(2.4, reimportedMeal.ironMg, 1e-4)
        assertEquals(540.0, reimportedMeal.potassiumMg, 1e-4)
        assertEquals(62.0, reimportedMeal.magnesiumMg, 1e-4)
        assertEquals(3.5, reimportedMeal.zincMg, 1e-4)

        val reimportedWater = imported.first { it.name == "Sparkling Water" }
        assertEquals("", reimportedWater.brand)
        assertNull(reimportedWater.barcode)
        assertNull(reimportedWater.healthScore)
        assertEquals(330.0, reimportedWater.servingGrams, 1e-4)
        assertEquals(0.0, reimportedWater.calories, 1e-4)

        if (throughPreview) {
            val repeat = FitnessMigrationImporter.previewNutritionCsvTyped(repository, exportedCsv).getOrThrow()
            assertEquals(0, repeat.acceptedRowCount)
            assertEquals(2, repeat.duplicateRowCount)
            assertEquals(0, FitnessMigrationImporter.commitTypedPreview(repository, repeat).getOrThrow().rowsImported)
            assertEquals(2, repository.getAllFoodLogsOnce().size)
        }

        // Resizing the 250g / 500 kcal round-tripped meal to 125g MUST yield exact 250 kcal!
        val vm = NutritionViewModel(repository, prefsRepo)
        vm.updateFoodServing(reimportedMeal, 125.0)
        delay(50L)
        val resized = repository.getAllFoodLogsOnce().first { it.id == reimportedMeal.id }
        assertEquals(125.0, resized.servingGrams, 1e-4)
        assertEquals(250.0, resized.calories, 1e-4)
        assertEquals(210.0, resized.sodiumMg, 1e-4)
    }

    // =========================================================================
    // #32: Keep Separate Same-Day Workouts Distinct During CSV Import
    // =========================================================================

    @Test
    fun issue32_sameDaySameTitleWorkoutsStayDistinctByTimestampSessionIdAndWarnWhenAmbiguous() = runBlocking {
        // 1) Two same-day "Upper" workouts at 08:00 and 18:00 -> 2 distinct sessions with preserved timestamps
        val timestampedCsv = """
            Date,Workout Name,Exercise Name,Set Order,Weight,Reps
            2025-05-10 08:00:00,Upper,Barbell Bench Press,1,80,8
            2025-05-10 08:00:00,Upper,Barbell Bench Press,2,82.5,6
            2025-05-10 18:00:00,Upper,Barbell Bench Press,1,85,5
            2025-05-10 18:00:00,Upper,Barbell Bench Press,2,85,5
        """.trimIndent()
        val tsRes = FitnessMigrationImporter.importWorkoutsCsv(repository, timestampedCsv)
        assertTrue(tsRes.isSuccess)
        assertEquals(2, tsRes.getOrThrow().sessionsOrDaysImported)
        assertEquals(4, tsRes.getOrThrow().rowsImported)

        val importedTs = repository.getWorkoutsOnce().sortedBy { it.session.startedAtEpochMs }
        assertEquals(2, importedTs.size)
        assertEquals(2, importedTs[0].sets.size)
        assertEquals(2, importedTs[1].sets.size)
        assertTrue(
            "Evening workout timestamp must be strictly later than morning workout",
            importedTs[1].session.startedAtEpochMs > importedTs[0].session.startedAtEpochMs
        )
        assertEquals(listOf(0, 1), importedTs[0].sets.map { it.setOrder })
        assertEquals(listOf(0, 1), importedTs[1].sets.map { it.setOrder })

        // 2) CoreMetric export -> re-import of the 2 same-day sessions keeps both distinct via SessionId & StartedAtIso
        val coreMetricExport = CsvExportHelper.buildCsvContent(
            scope = CsvExportScope.WORKOUTS,
            workouts = importedTs,
            foodLogs = emptyList()
        )
        val cleanDb = Room.inMemoryDatabaseBuilder(context, CoreMetricDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val cleanRepo = CoreMetricRepository(cleanDb, StubOpenFoodFactsApi)
            val roundTripRes = FitnessMigrationImporter.importWorkoutsCsv(cleanRepo, coreMetricExport)
            assertTrue(roundTripRes.isSuccess)
            assertEquals(2, roundTripRes.getOrThrow().sessionsOrDaysImported)
            assertEquals(2, cleanRepo.getWorkoutsOnce().size)

            // 3) Day-only CSV with no timestamps or session IDs & set order reset (1, 2, 1, 2) emits ambiguity warning
            val dayOnlyAmbiguousCsv = """
                Date,Workout Name,Exercise Name,Set Order,Weight,Reps
                2025-05-15,Upper,Barbell Bench Press,1,80,8
                2025-05-15,Upper,Barbell Bench Press,2,80,8
                2025-05-15,Upper,Barbell Bench Press,1,85,5
                2025-05-15,Upper,Barbell Bench Press,2,85,5
            """.trimIndent()
            val ambiguousRes = FitnessMigrationImporter.importWorkoutsCsv(cleanRepo, dayOnlyAmbiguousCsv)
            assertTrue(ambiguousRes.isSuccess)
            assertEquals(2, ambiguousRes.getOrThrow().sessionsOrDaysImported)
            assertTrue(
                "Day-only same-title reset must warn about ambiguous grouping",
                ambiguousRes.getOrThrow().warnings.isNotEmpty()
            )
        } finally {
            cleanDb.close()
        }
    }

    // =========================================================================
    // Follow-up Regression #14: Unfinished weight input after unit switch
    // =========================================================================

    @Test
    fun issue14_unfinishedWeightInputCompletingAfterUnitSwitchPreservesOriginalUnitAndBlankAdoptsNewUnit() = runBlocking {
        val clock = FakeWorkoutClock()
        val vm = WorkoutViewModel(repository, prefsRepo, clock = clock, draftDebounceMs = 20L)
        delay(40L)
        vm.startWorkout("Unit Switch Edge", WeightUnit.KG)
        vm.addExercise(ExerciseTemplate("Barbell Back Squat", "Legs"), WeightUnit.KG)
        awaitUntil { vm.activeWorkout.value.exercises.isNotEmpty() }
        val exId = vm.activeWorkout.value.exercises.first().localId
        vm.addSet(exId)
        vm.addSet(exId)
        val sets = vm.activeWorkout.value.exercises.first().sets

        // Set 0: unfinished "100." in KG; Set 1: blank "" in KG; Set 2: complete "80" in KG
        vm.updateSet(exId, sets[0].localId, weightInput = "100.", reps = "5", weightUnit = WeightUnit.KG)
        vm.updateSet(exId, sets[1].localId, weightInput = "", reps = "5", weightUnit = WeightUnit.KG)
        vm.updateSet(exId, sets[2].localId, weightInput = "80", reps = "5", weightUnit = WeightUnit.KG)

        // Adding a set after an unfinished set must NOT fabricate canonicalWeightKg = 40.0
        vm.addSet(exId) // copies set 2 ("80") first; test unfinished addSet on a dedicated exercise
        vm.addExercise(ExerciseTemplate("Overhead Press", "Shoulders"), WeightUnit.KG)
        awaitUntil { vm.activeWorkout.value.exercises.size == 2 }
        val ohpEx = vm.activeWorkout.value.exercises[1]
        vm.updateSet(ohpEx.localId, ohpEx.sets.first().localId, weightInput = "55.", reps = "5", weightUnit = WeightUnit.KG)
        vm.addSet(ohpEx.localId)
        val ohpSets = vm.activeWorkout.value.exercises[1].sets
        assertEquals("55.", ohpSets[1].weightKg)
        assertNull("Cloned unfinished set must keep canonicalWeightKg == null", ohpSets[1].canonicalWeightKg)
        assertEquals(WeightUnit.KG, ohpSets[1].inputUnit)

        // Switch KG -> LB while Set 0 is still unfinished "100."
        prefsRepo.setWeightUnit(WeightUnit.LB)
        awaitUntil { vm.activeWorkout.value.draftUnit == WeightUnit.LB }

        val afterSwitch = vm.activeWorkout.value.exercises.first().sets
        assertEquals("100.", afterSwitch[0].weightKg)
        assertEquals(WeightUnit.KG, afterSwitch[0].inputUnit)
        assertNull(afterSwitch[0].canonicalWeightKg)
        // Blank set adopts the new LB display unit
        assertEquals("", afterSwitch[1].weightKg)
        assertEquals(WeightUnit.LB, afterSwitch[1].inputUnit)
        // Complete set converted accurately from 80 kg -> 176.37 lb
        assertEquals("176.37", afterSwitch[2].weightKg)
        assertEquals(80.0, afterSwitch[2].canonicalWeightKg!!, 1e-6)

        // User completes typing "5" into Set 0 ("100." -> "100.5") while UI passes prefs.weightUnit = LB
        vm.updateSet(exId, afterSwitch[0].localId, weightInput = "100.5", weightUnit = WeightUnit.LB)
        val completedSet0 = vm.activeWorkout.value.exercises.first().sets[0]
        assertEquals("100.5", completedSet0.weightKg)
        assertEquals(
            "Completing an unfinished KG input after switching to LB must NOT reinterpret it as 100.5 LB (45.59 kg)",
            100.5,
            completedSet0.canonicalWeightKg!!,
            1e-6
        )
        assertEquals(WeightUnit.KG, completedSet0.inputUnit)

        // Typing into the blank Set 1 after switching to LB uses LB cleanly
        vm.updateSet(exId, afterSwitch[1].localId, weightInput = "225", weightUnit = WeightUnit.LB)
        val typedBlankSet1 = vm.activeWorkout.value.exercises.first().sets[1]
        assertEquals(WeightUnit.LB, typedBlankSet1.inputUnit)
        assertEquals(225.0 / 2.20462262, typedBlankSet1.canonicalWeightKg!!, 1e-3)

        // Switching back LB -> KG must show "100.5" (NOT "45.59"!)
        prefsRepo.setWeightUnit(WeightUnit.KG)
        awaitUntil { vm.activeWorkout.value.draftUnit == WeightUnit.KG }
        val backInKg = vm.activeWorkout.value.exercises.first().sets[0]
        assertEquals("100.5", backInKg.weightKg)
        assertEquals(100.5, backInKg.canonicalWeightKg!!, 1e-6)
        assertEquals(WeightUnit.KG, backInKg.inputUnit)

        // Clearing an unconverted unfinished set resets it to the active unit
        vm.updateSet(exId, backInKg.localId, weightInput = "90.", weightUnit = WeightUnit.KG)
        prefsRepo.setWeightUnit(WeightUnit.LB)
        awaitUntil { vm.activeWorkout.value.draftUnit == WeightUnit.LB }
        vm.updateSet(exId, backInKg.localId, weightInput = "", weightUnit = WeightUnit.LB)
        assertEquals(WeightUnit.LB, vm.activeWorkout.value.exercises.first().sets[0].inputUnit)
        vm.updateSet(exId, backInKg.localId, weightInput = "135", weightUnit = WeightUnit.LB)
        assertEquals(135.0 / 2.20462262, vm.activeWorkout.value.exercises.first().sets[0].canonicalWeightKg!!, 1e-3)
    }

    // =========================================================================
    // Follow-up Regression #81: Previous workout completion never deletes new draft
    // =========================================================================

    @Test
    fun issue81_previousWorkoutFinishCompletingAfterNewSessionStartsNeverDeletesNewDraft() = runBlocking {
        val clock = FakeWorkoutClock()
        val finishReachedBarrier = CompletableDeferred<Unit>()
        val allowFinishCleanup = CompletableDeferred<Unit>()

        val vm = WorkoutViewModel(
            repository = repository,
            prefsRepo = prefsRepo,
            clock = clock,
            draftDebounceMs = 20L,
            onAfterSaveBeforeFinishCleanupForTest = {
                finishReachedBarrier.complete(Unit)
                allowFinishCleanup.await()
            }
        )
        delay(40L)

        // Start Workout A, log a completed set, and trigger finishAndSaveWorkout
        vm.startWorkout("Morning Push A", WeightUnit.KG)
        vm.addExercise(ExerciseTemplate("Barbell Bench Press", "Chest"), WeightUnit.KG)
        awaitUntil { vm.activeWorkout.value.exercises.isNotEmpty() }
        val exA = vm.activeWorkout.value.exercises.first()
        val setA = exA.sets.first()
        vm.updateSet(exA.localId, setA.localId, weightInput = "100", reps = "5", weightUnit = WeightUnit.KG)
        vm.toggleSetCompleted(exA.localId, setA.localId)
        vm.flushDraftNow()

        vm.finishAndSaveWorkout(WeightUnit.KG)
        finishReachedBarrier.await()

        // While Workout A's finish cleanup is still pending, user starts Workout B!
        vm.startWorkout("Evening Pull B", WeightUnit.KG)
        vm.addExercise(ExerciseTemplate("Pull-Ups", "Back"), WeightUnit.KG)
        awaitUntil { vm.activeWorkout.value.title == "Evening Pull B" && vm.activeWorkout.value.exercises.isNotEmpty() }
        vm.flushDraftNow()

        // Release Workout A's finish cleanup
        allowFinishCleanup.complete(Unit)
        delay(80L)
        testDispatcher.scheduler.advanceTimeBy(150L)
        testDispatcher.scheduler.runCurrent()
        delay(60L)

        // 1) Workout A was saved in Room history
        val savedWorkouts = repository.getWorkoutsOnce()
        assertEquals(1, savedWorkouts.size)
        assertEquals("Morning Push A", savedWorkouts.first().session.title)

        // 2) Workout B MUST still be active in memory and intact
        assertTrue("Previous workout completion must NOT close new workout B", vm.activeWorkout.value.isActive)
        assertEquals("Evening Pull B", vm.activeWorkout.value.title)
        assertEquals("Pull-Ups", vm.activeWorkout.value.exercises.first().name)

        // 3) Workout B MUST still be persisted in DataStore (never deleted!)
        val persistedJson = prefsRepo.preferencesFlow.first().activeWorkoutDraftJson
        val persistedDraft = WorkoutDraftCodec.decode(persistedJson)
        assertNotNull("Previous workout completion must NOT wipe new workout B from DataStore", persistedDraft)
        assertEquals("Evening Pull B", persistedDraft!!.title)
        assertEquals("Pull-Ups", persistedDraft.exercises.first().name)

        // 4) Recreating ViewModel recovers Workout B cleanly
        val relaunchedVm = WorkoutViewModel(repository, prefsRepo, clock = clock, draftDebounceMs = 20L)
        awaitUntil { relaunchedVm.activeWorkout.value.isActive }
        assertEquals("Evening Pull B", relaunchedVm.activeWorkout.value.title)
    }

    // =========================================================================
    // Follow-up Regression #30: Unknown calories never stored as measured zero
    // =========================================================================

    @Test
    fun issue30_unknownCaloriesNeverStoredAsMeasuredZeroInFoodLogOrScanHistory() = runBlocking {
        val incompleteRaw = OpenFoodFactsProduct(
            code = "999000111",
            productName = "Mystery Snack",
            brands = "Unknown Brand",
            nutriments = OpenFoodFactsNutriments(
                energyKcal100g = null,
                energyKcal = null,
                proteins100g = null,
                carbohydrates100g = null,
                fat100g = null
            ),
            nutriScoreGrade = null
        )
        val zeroWaterRaw = OpenFoodFactsProduct(
            code = "999000222",
            productName = "Sparkling Water Zero",
            brands = "Pure",
            nutriments = OpenFoodFactsNutriments(
                energyKcal100g = 0.0,
                proteins100g = 0.0,
                carbohydrates100g = 0.0,
                fat100g = 0.0,
                sugars100g = 0.0,
                saturatedFat100g = 0.0,
                sodium100g = 0.0
            ),
            nutriScoreGrade = "a"
        )
        val fakeApi = object : OpenFoodFactsApi {
            override suspend fun getProductByBarcode(barcode: String, fields: String): OpenFoodFactsResponse {
                return when (barcode) {
                    "999000111" -> OpenFoodFactsResponse(status = 1, code = barcode, product = incompleteRaw)
                    "999000222" -> OpenFoodFactsResponse(status = 1, code = barcode, product = zeroWaterRaw)
                    else -> OpenFoodFactsResponse(status = 0, code = barcode, product = null)
                }
            }

            override suspend fun searchProducts(
                query: String,
                searchSimple: Int,
                action: String,
                json: Int,
                pageSize: Int,
                fields: String
            ): OpenFoodFactsSearchResponse = OpenFoodFactsSearchResponse(0, emptyList())

            override suspend fun findHealthierAlternatives(
                categoryTag: String,
                grades: String,
                sortBy: String,
                pageSize: Int,
                fields: String
            ): OpenFoodFactsSearchResponse = OpenFoodFactsSearchResponse(0, emptyList())
        }

        val testRepo = CoreMetricRepository(db, fakeApi)

        // 1) Barcode lookup of incomplete product stores NULL (not 0.0) in scan history
        val incompleteLookup = testRepo.lookupBarcode("999000111")
        assertTrue(incompleteLookup.isSuccess)
        val mappedIncomplete = incompleteLookup.getOrThrow()

        val zeroLookup = testRepo.lookupBarcode("999000222")
        assertTrue(zeroLookup.isSuccess)
        val mappedZero = zeroLookup.getOrThrow()

        val history = db.nutritionDao().getAllScanHistoryOnce().associateBy { it.barcode }
        val incompleteHist = history.getValue("999000111")
        assertNull("Unknown calories must be stored as NULL in scan history, not 0.0", incompleteHist.kcalPer100g)
        assertNull(incompleteHist.proteinPer100g)
        assertNull(incompleteHist.carbsPer100g)
        assertNull(incompleteHist.fatPer100g)
        assertNull(incompleteHist.healthScore)

        val zeroHist = history.getValue("999000222")
        assertEquals("Explicit zero calories must remain measured 0.0", 0.0, zeroHist.kcalPer100g!!, 1e-6)
        assertNotNull(zeroHist.healthScore)

        // 2) Backup export & restore preserves null vs explicit 0.0 in scan history
        val backupJson = BackupRestoreManager.exportFullBackupJson(db, context = null)
        val restoreDb = Room.inMemoryDatabaseBuilder(context, CoreMetricDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            BackupRestoreManager.restoreFullBackupJson(restoreDb, backupJson, context = null)
            val restoredHist = restoreDb.nutritionDao().getAllScanHistoryOnce().associateBy { it.barcode }
            assertNull(restoredHist.getValue("999000111").kcalPer100g)
            assertEquals(0.0, restoredHist.getValue("999000222").kcalPer100g!!, 1e-6)
        } finally {
            restoreDb.close()
        }

        // 3) Attempting to log unknown-calorie product WITHOUT manual overrides must NOT store 0.0 in food_logs
        val vm = NutritionViewModel(testRepo, prefsRepo)
        vm.logScannedProduct(MealSlot.SNACKS, mappedIncomplete, 100.0)
        delay(50L)
        assertTrue(
            "Logging unknown calories without an override must NOT insert a 0.0 kcal FoodLogEntity",
            testRepo.getAllFoodLogsOnce().isEmpty()
        )
        assertTrue(vm.statusMessage.value.orEmpty().contains("Missing nutrition values", ignoreCase = true))

        // 3b) Supplying ONLY kcal override when protein/carbs/fat are still unknown must NOT store proteinG = 0.0 (#30)
        vm.logScannedProduct(MealSlot.SNACKS, mappedIncomplete, 150.0, overrideKcalPer100g = 220.0)
        delay(50L)
        assertTrue(
            "Missing protein must NOT be stored as measured 0.0 in food_logs",
            testRepo.getAllFoodLogsOnce().isEmpty()
        )
        assertTrue(vm.statusMessage.value.orEmpty().contains("protein", ignoreCase = true))

        // 3c) Product with known calories, carbs, and fat but missing protein must ALSO refuse storing proteinG = 0.0
        val missingProteinProduct = YukaHealthScorer.mapProduct(
            OpenFoodFactsProduct(
                code = "999000333",
                productName = "Mystery Snack Bar",
                brands = "TestBrand",
                nutriments = OpenFoodFactsNutriments(
                    energyKcal100g = 240.0,
                    proteins100g = null,
                    carbohydrates100g = 32.0,
                    fat100g = 8.0
                )
            ),
            fallbackBarcode = "999000333"
        )
        vm.logScannedProduct(MealSlot.SNACKS, missingProteinProduct, 100.0)
        delay(50L)
        assertTrue(
            "Product with known kcal but missing protein must NOT insert proteinG = 0.0",
            testRepo.getAllFoodLogsOnce().isEmpty()
        )

        // 4) Supplying explicit overrides for all missing core macros logs exact scaled values cleanly
        vm.logScannedProduct(
            mealSlot = MealSlot.SNACKS,
            product = mappedIncomplete,
            servingGrams = 150.0,
            overrideKcalPer100g = 220.0,
            overrideProteinPer100g = 12.0,
            overrideCarbsPer100g = 28.0,
            overrideFatPer100g = 6.0
        )
        delay(50L)
        val loggedWithOverride = testRepo.getAllFoodLogsOnce().first { it.barcode == "999000111" }
        assertEquals(330.0, loggedWithOverride.calories, 1e-6)
        assertEquals(18.0, loggedWithOverride.proteinG, 1e-6)
        assertEquals(42.0, loggedWithOverride.carbsG, 1e-6)
        assertEquals(9.0, loggedWithOverride.fatG, 1e-6)

        // 5) Explicit measured 0.0 kcal & 0.0 protein product logs 0.0 cleanly without needing override
        vm.logScannedProduct(MealSlot.SNACKS, mappedZero, 250.0)
        delay(50L)
        val loggedZero = testRepo.getAllFoodLogsOnce().first { it.barcode == "999000222" }
        assertEquals(0.0, loggedZero.calories, 1e-6)
        assertEquals(0.0, loggedZero.proteinG, 1e-6)
    }

    @Test
    fun issue30_legacyDatabaseMigrationConvertsIncompleteZeroPlaceholdersToNullWhilePreservingMeasuredZero() {
        val dbName = "legacy_v9_scan_history_migration_${System.nanoTime()}.db"
        val factory = FrameworkSQLiteOpenHelperFactory()
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(9) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `scanned_products_history` (
                            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            `barcode` TEXT NOT NULL,
                            `name` TEXT NOT NULL,
                            `brand` TEXT NOT NULL,
                            `healthScore` INTEGER NOT NULL,
                            `healthRating` TEXT NOT NULL,
                            `nutriScoreGrade` TEXT,
                            `novaGroup` INTEGER,
                            `additivesCount` INTEGER NOT NULL,
                            `kcalPer100g` REAL NOT NULL,
                            `proteinPer100g` REAL NOT NULL,
                            `carbsPer100g` REAL NOT NULL,
                            `fatPer100g` REAL NOT NULL,
                            `imageUrl` TEXT,
                            `scannedAtEpochMs` INTEGER NOT NULL
                        )
                        """.trimIndent()
                    )
                    db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_scanned_products_history_barcode` ON `scanned_products_history` (`barcode`)")
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()

        val helper = factory.create(config)
        val sqlite = helper.writableDatabase
        try {
            // Legacy v9 row 1: Incomplete scan stored as 0.0 across all macros
            sqlite.execSQL(
                "INSERT INTO scanned_products_history (barcode, name, brand, healthScore, healthRating, nutriScoreGrade, novaGroup, additivesCount, kcalPer100g, proteinPer100g, carbsPer100g, fatPer100g, imageUrl, scannedAtEpochMs) " +
                    "VALUES ('111000111', 'Unknown Tea', 'NoLabel', 0, 'Incomplete Data', NULL, NULL, 0, 0.0, 0.0, 0.0, 0.0, NULL, 1750000000000)"
            )
            // Legacy v9 row 2: Incomplete scan with known kcal (180.0) but missing macros stored as 0.0
            sqlite.execSQL(
                "INSERT INTO scanned_products_history (barcode, name, brand, healthScore, healthRating, nutriScoreGrade, novaGroup, additivesCount, kcalPer100g, proteinPer100g, carbsPer100g, fatPer100g, imageUrl, scannedAtEpochMs) " +
                    "VALUES ('111000222', 'Partial Snack', 'PartCo', 0, 'Incomplete Data', NULL, NULL, 0, 180.0, 0.0, 0.0, 0.0, NULL, 1750000001000)"
            )
            // Legacy v9 row 3: Real zero-calorie beverage with valid rating
            sqlite.execSQL(
                "INSERT INTO scanned_products_history (barcode, name, brand, healthScore, healthRating, nutriScoreGrade, novaGroup, additivesCount, kcalPer100g, proteinPer100g, carbsPer100g, fatPer100g, imageUrl, scannedAtEpochMs) " +
                    "VALUES ('111000333', 'Sparkling Water', 'PureCo', 78, 'Good', 'A', 1, 0, 0.0, 0.0, 0.0, 0.0, NULL, 1750000002000)"
            )

            // Apply v9 -> v10 -> v11 migrations
            CoreMetricDatabase.MIGRATION_9_10.migrate(sqlite)
            CoreMetricDatabase.MIGRATION_10_11.migrate(sqlite)

            // Verify row 1 (legacy incomplete) now has SQL NULL for healthScore, kcal, protein, carbs, fat
            sqlite.query("SELECT healthScore, kcalPer100g, proteinPer100g, carbsPer100g, fatPer100g FROM scanned_products_history WHERE barcode = '111000111'").use { c ->
                assertTrue(c.moveToFirst())
                assertTrue("Legacy incomplete healthScore must be NULL", c.isNull(0))
                assertTrue("Legacy incomplete kcalPer100g must be NULL, not 0.0", c.isNull(1))
                assertTrue("Legacy incomplete proteinPer100g must be NULL, not 0.0", c.isNull(2))
                assertTrue("Legacy incomplete carbsPer100g must be NULL, not 0.0", c.isNull(3))
                assertTrue("Legacy incomplete fatPer100g must be NULL, not 0.0", c.isNull(4))
            }

            // Verify row 2 preserves known 180.0 kcal while nulling placeholder 0.0 macros
            sqlite.query("SELECT healthScore, kcalPer100g, proteinPer100g, carbsPer100g, fatPer100g FROM scanned_products_history WHERE barcode = '111000222'").use { c ->
                assertTrue(c.moveToFirst())
                assertTrue(c.isNull(0))
                assertFalse(c.isNull(1))
                assertEquals(180.0, c.getDouble(1), 1e-6)
                assertTrue(c.isNull(2))
                assertTrue(c.isNull(3))
                assertTrue(c.isNull(4))
            }

            // Verify row 3 (genuine zero-calorie item) retains measured 0.0 kcal & macros + score 78
            sqlite.query("SELECT healthScore, kcalPer100g, proteinPer100g, carbsPer100g, fatPer100g FROM scanned_products_history WHERE barcode = '111000333'").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(78, c.getInt(0))
                assertFalse("Genuine zero-calorie item must retain 0.0 kcal", c.isNull(1))
                assertEquals(0.0, c.getDouble(1), 1e-6)
                assertFalse(c.isNull(2))
                assertEquals(0.0, c.getDouble(2), 1e-6)
            }

            // Also verify v10 -> v11 idempotent cleanup fixes a legacy v9 row copied verbatim into v10
            // (healthScore = 0, non-null) while PRESERVING a native v10 genuine zero-calorie row (healthScore = NULL).
            sqlite.execSQL(
                "INSERT INTO scanned_products_history (barcode, name, brand, healthScore, healthRating, nutriScoreGrade, novaGroup, additivesCount, kcalPer100g, proteinPer100g, carbsPer100g, fatPer100g, imageUrl, scannedAtEpochMs) " +
                    "VALUES ('111000444', 'Slipped V9-in-V10 Item', 'OldV9', 0, 'Incomplete Data', NULL, NULL, 0, 0.0, 0.0, 0.0, 0.0, NULL, 1750000003000)"
            )
            sqlite.execSQL(
                "INSERT INTO scanned_products_history (barcode, name, brand, healthScore, healthRating, nutriScoreGrade, novaGroup, additivesCount, kcalPer100g, proteinPer100g, carbsPer100g, fatPer100g, imageUrl, scannedAtEpochMs) " +
                    "VALUES ('111000555', 'Sparkling Water v10', 'ZeroCo', NULL, 'Incomplete Data', NULL, NULL, 0, 0.0, 0.0, 0.0, 0.0, NULL, 1750000004000)"
            )
            CoreMetricDatabase.MIGRATION_10_11.migrate(sqlite)
            sqlite.query("SELECT healthScore, kcalPer100g, proteinPer100g FROM scanned_products_history WHERE barcode = '111000444'").use { c ->
                assertTrue(c.moveToFirst())
                assertTrue("MIGRATION_10_11 must null legacy v9-in-v10 healthScore 0", c.isNull(0))
                assertTrue("MIGRATION_10_11 must null legacy v9-in-v10 unknown kcal 0.0", c.isNull(1))
                assertTrue("MIGRATION_10_11 must null legacy v9-in-v10 unknown protein 0.0", c.isNull(2))
            }
            sqlite.query("SELECT healthScore, kcalPer100g, proteinPer100g, carbsPer100g, fatPer100g FROM scanned_products_history WHERE barcode = '111000555'").use { c ->
                assertTrue(c.moveToFirst())
                assertTrue("Genuine v10 zero-calorie row keeps NULL healthScore", c.isNull(0))
                assertFalse("Genuine v10 zero-calorie kcal 0.0 must NOT be wiped to NULL", c.isNull(1))
                assertEquals(0.0, c.getDouble(1), 1e-6)
                assertFalse("Genuine v10 zero-calorie protein 0.0 must NOT be wiped to NULL", c.isNull(2))
                assertEquals(0.0, c.getDouble(2), 1e-6)
                assertFalse(c.isNull(3))
                assertEquals(0.0, c.getDouble(3), 1e-6)
                assertFalse(c.isNull(4))
                assertEquals(0.0, c.getDouble(4), 1e-6)
            }
        } finally {
            sqlite.close()
            helper.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun issue30_backupRoundTripPreservesGenuineZeroCalorieScanHistoryWhileCleaningLegacyZeroPlaceholders() = runBlocking {
        // 1) Genuine zero-calorie product with Incomplete Data (e.g. Sparkling Water without Nutri-Score/sodium)
        db.nutritionDao().upsertScanHistory(
            ScannedProductHistoryEntity(
                barcode = "000010001",
                name = "Unsweetened Sparkling Water",
                brand = "PureFizz",
                healthScore = null,
                healthRating = "Incomplete Data",
                nutriScoreGrade = null,
                novaGroup = null,
                additivesCount = 0,
                kcalPer100g = 0.0,
                proteinPer100g = 0.0,
                carbsPer100g = 0.0,
                fatPer100g = 0.0,
                scannedAtEpochMs = 1750000010000L
            )
        )
        // 2) Partial zero-calorie product (0 kcal measured, protein/fat unknown null)
        db.nutritionDao().upsertScanHistory(
            ScannedProductHistoryEntity(
                barcode = "000010002",
                name = "Herbal Tea",
                brand = "LeafCo",
                healthScore = null,
                healthRating = "Incomplete Data",
                nutriScoreGrade = null,
                novaGroup = null,
                additivesCount = 0,
                kcalPer100g = 0.0,
                proteinPer100g = null,
                carbsPer100g = 0.0,
                fatPer100g = null,
                scannedAtEpochMs = 1750000011000L
            )
        )

        val exportedJson = BackupRestoreManager.exportFullBackupJson(db)
        BackupRestoreManager.restoreFullBackupJson(db, exportedJson)

        val restoredAll = db.nutritionDao().getAllScanHistoryOnce().associateBy { it.barcode }
        val water = restoredAll["000010001"]
        assertNotNull(water)
        assertNull(water!!.healthScore)
        assertEquals(0.0, water.kcalPer100g!!, 1e-6)
        assertEquals(0.0, water.proteinPer100g!!, 1e-6)
        assertEquals(0.0, water.carbsPer100g!!, 1e-6)
        assertEquals(0.0, water.fatPer100g!!, 1e-6)

        val tea = restoredAll["000010002"]
        assertNotNull(tea)
        assertEquals(0.0, tea!!.kcalPer100g!!, 1e-6)
        assertNull(tea.proteinPer100g)
        assertEquals(0.0, tea.carbsPer100g!!, 1e-6)
        assertNull(tea.fatPer100g)

        // 3) Unflagged backup (exported prior to flag) with omitted healthScore (modern nullable) preserves 0.0,
        //    while legacy non-nullable entry with explicit healthScore=0 and Incomplete Data converts 0.0 -> NULL.
        val mixedBackup = JSONObject(exportedJson).apply {
            remove("scanHistoryNullableNutrients")
            val arr = getJSONArray("scanHistory")
            for (i in 0 until arr.length()) {
                arr.getJSONObject(i).remove("nutrientsNullable")
            }
            arr.put(
                JSONObject().apply {
                    put("barcode", "000010003")
                    put("name", "Legacy Unknown Snack")
                    put("brand", "OldBackup")
                    put("healthScore", 0)
                    put("healthRating", "Incomplete Data")
                    put("additivesCount", 0)
                    put("kcalPer100g", 0.0)
                    put("proteinPer100g", 0.0)
                    put("carbsPer100g", 0.0)
                    put("fatPer100g", 0.0)
                    put("scannedAtEpochMs", 1750000012000L)
                }
            )
        }.toString()

        BackupRestoreManager.restoreFullBackupJson(db, mixedBackup)
        val afterMixed = db.nutritionDao().getAllScanHistoryOnce().associateBy { it.barcode }
        assertEquals(0.0, afterMixed["000010001"]!!.kcalPer100g!!, 1e-6)
        assertEquals(0.0, afterMixed["000010001"]!!.proteinPer100g!!, 1e-6)
        val legacyUnknown = afterMixed["000010003"]!!
        assertNull(legacyUnknown.healthScore)
        assertNull(legacyUnknown.kcalPer100g)
        assertNull(legacyUnknown.proteinPer100g)
        assertNull(legacyUnknown.carbsPer100g)
        assertNull(legacyUnknown.fatPer100g)
    }

    // =========================================================================
    // Follow-up Regression #32: Same-day workouts never silently merged on CSV import
    // =========================================================================

    @Test
    fun issue32_sameDayWorkoutsNeverSilentlyMergedAcrossMultiExerciseResetsNonContiguousBlocksOrAmPmTimestamps() = runBlocking {
        // 1) Multi-exercise day-only CSV (Bench 1-2, Row 1-2, then evening Bench 1-2, Row 1-2) -> 2 distinct sessions!
        val multiExerciseSameDayCsv = """
            Date,Workout Name,Exercise Name,Set Order,Weight,Reps
            2025-05-15,Upper,Barbell Bench Press,1,80,8
            2025-05-15,Upper,Barbell Bench Press,2,80,8
            2025-05-15,Upper,Barbell Row,1,70,10
            2025-05-15,Upper,Barbell Row,2,70,10
            2025-05-15,Upper,Barbell Bench Press,1,85,5
            2025-05-15,Upper,Barbell Bench Press,2,85,5
            2025-05-15,Upper,Barbell Row,1,75,8
            2025-05-15,Upper,Barbell Row,2,75,8
        """.trimIndent()
        val multiRes = FitnessMigrationImporter.importWorkoutsCsv(repository, multiExerciseSameDayCsv)
        assertTrue(multiRes.isSuccess)
        assertEquals(2, multiRes.getOrThrow().sessionsOrDaysImported)
        assertEquals(8, multiRes.getOrThrow().rowsImported)
        assertTrue(multiRes.getOrThrow().warnings.isNotEmpty())
        val multiSessions = repository.getWorkoutsOnce().sortedBy { it.session.startedAtEpochMs }
        assertEquals(2, multiSessions.size)
        assertEquals(4, multiSessions[0].sets.size)
        assertEquals(4, multiSessions[1].sets.size)
        assertTrue(multiSessions[1].session.startedAtEpochMs > multiSessions[0].session.startedAtEpochMs)

        // 2) Single superset workout (Bench 1 -> Row 1 -> Bench 2 -> Row 2) must stay 1 single session with NO false split
        val supersetDb = Room.inMemoryDatabaseBuilder(context, CoreMetricDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val supersetRepo = CoreMetricRepository(supersetDb, StubOpenFoodFactsApi)
            val supersetCsv = """
                Date,Workout Name,Exercise Name,Set Order,Weight,Reps
                2025-05-16,Upper Superset,Barbell Bench Press,1,80,8
                2025-05-16,Upper Superset,Barbell Row,1,70,10
                2025-05-16,Upper Superset,Barbell Bench Press,2,80,8
                2025-05-16,Upper Superset,Barbell Row,2,70,10
            """.trimIndent()
            val supersetRes = FitnessMigrationImporter.importWorkoutsCsv(supersetRepo, supersetCsv)
            assertTrue(supersetRes.isSuccess)
            assertEquals(1, supersetRes.getOrThrow().sessionsOrDaysImported)
            assertTrue(supersetRes.getOrThrow().warnings.isEmpty())
            assertEquals(4, supersetRepo.getWorkoutsOnce().first().sets.size)

            // 3) Non-contiguous same-day same-title workouts (Upper -> Core -> Upper) with NO Set Order -> 3 sessions
            val nonContiguousCsv = """
                Date,Workout Name,Exercise Name,Weight,Reps
                2025-05-17,Upper,Barbell Bench Press,80,8
                2025-05-17,Core,Plank,0,60
                2025-05-17,Upper,Barbell Bench Press,85,5
            """.trimIndent()
            val ncRes = FitnessMigrationImporter.importWorkoutsCsv(supersetRepo, nonContiguousCsv)
            assertTrue(ncRes.isSuccess)
            assertEquals(3, ncRes.getOrThrow().sessionsOrDaysImported)

            // 4) 12-hour AM/PM same-day timestamps -> 2 distinct sessions with accurate morning < evening ordering
            val amPmCsv = """
                Date,Workout Name,Exercise Name,Set Order,Weight,Reps
                2025-05-18 8:00 AM,Full Body,Squat,1,100,5
                2025-05-18 6:00 PM,Full Body,Squat,1,105,5
            """.trimIndent()
            val amPmRes = FitnessMigrationImporter.importWorkoutsCsv(supersetRepo, amPmCsv)
            assertTrue(amPmRes.isSuccess)
            assertEquals(2, amPmRes.getOrThrow().sessionsOrDaysImported)
            val amPmSessions = supersetRepo.getWorkoutsOnce()
                .filter { it.session.dateKey == "2025-05-18" }
                .sortedBy { it.session.startedAtEpochMs }
            assertEquals(2, amPmSessions.size)
            assertTrue(amPmSessions[1].session.startedAtEpochMs > amPmSessions[0].session.startedAtEpochMs)
        } finally {
            supersetDb.close()
        }
    }

    @Test
    fun issue32_sameDayWorkoutsWithoutSetOrderColumnSplitCleanlyOnExerciseRestartsBlankLinesAndTimeColumns() = runBlocking {
        // 1) Multi-exercise same-day workouts with NO Set Order column -> 2 distinct sessions + warning
        val noSetOrderMultiCsv = """
            Date,Workout Name,Exercise Name,Weight,Reps
            2025-06-01,Upper,Barbell Bench Press,80,8
            2025-06-01,Upper,Barbell Bench Press,80,8
            2025-06-01,Upper,Barbell Row,70,10
            2025-06-01,Upper,Barbell Row,70,10
            2025-06-01,Upper,Barbell Bench Press,85,5
            2025-06-01,Upper,Barbell Bench Press,85,5
            2025-06-01,Upper,Barbell Row,75,8
            2025-06-01,Upper,Barbell Row,75,8
        """.trimIndent()
        val res1 = FitnessMigrationImporter.importWorkoutsCsv(repository, noSetOrderMultiCsv)
        assertTrue(res1.isSuccess)
        assertEquals(2, res1.getOrThrow().sessionsOrDaysImported)
        assertEquals(8, res1.getOrThrow().rowsImported)
        assertTrue(res1.getOrThrow().warnings.isNotEmpty())
        val sessions1 = repository.getWorkoutsOnce()
            .filter { it.session.dateKey == "2025-06-01" }
            .sortedBy { it.session.startedAtEpochMs }
        assertEquals(2, sessions1.size)
        assertEquals(4, sessions1[0].sets.size)
        assertEquals(4, sessions1[1].sets.size)

        // 2) Single-set-per-exercise morning & evening workouts with NO Set Order -> 2 distinct sessions
        val noSetOrderShortCsv = """
            Date,Workout Name,Exercise Name,Weight,Reps
            2025-06-02,Full Body,Bench Press,80,8
            2025-06-02,Full Body,Squat,100,5
            2025-06-02,Full Body,Bench Press,85,5
            2025-06-02,Full Body,Squat,105,5
        """.trimIndent()
        val res2 = FitnessMigrationImporter.importWorkoutsCsv(repository, noSetOrderShortCsv)
        assertTrue(res2.isSuccess)
        assertEquals(2, res2.getOrThrow().sessionsOrDaysImported)
        assertTrue(res2.getOrThrow().warnings.isNotEmpty())

        // 3) Blank-line separated same-day single-exercise workouts with NO Set Order -> 2 distinct sessions
        val blankSeparatedCsv = """
            Date,Workout Name,Exercise Name,Weight,Reps
            2025-06-03,Push,Bench Press,80,8
            2025-06-03,Push,Bench Press,80,8

            2025-06-03,Push,Bench Press,85,5
            2025-06-03,Push,Bench Press,85,5
        """.trimIndent()
        val res3 = FitnessMigrationImporter.importWorkoutsCsv(repository, blankSeparatedCsv)
        assertTrue(res3.isSuccess)
        assertEquals(2, res3.getOrThrow().sessionsOrDaysImported)
        assertTrue(res3.getOrThrow().warnings.isNotEmpty())

        // 4) Separate Date + Start Time columns with NO Set Order -> 2 distinct sessions ordered morning < evening
        val separateTimeCsv = """
            Date,Start Time,Workout Name,Exercise Name,Weight,Reps
            2025-06-04,08:00,Push,Bench Press,80,8
            2025-06-04,18:30,Push,Bench Press,85,5
        """.trimIndent()
        val res4 = FitnessMigrationImporter.importWorkoutsCsv(repository, separateTimeCsv)
        assertTrue(res4.isSuccess)
        assertEquals(2, res4.getOrThrow().sessionsOrDaysImported)
        val sessions4 = repository.getWorkoutsOnce()
            .filter { it.session.dateKey == "2025-06-04" }
            .sortedBy { it.session.startedAtEpochMs }
        assertEquals(2, sessions4.size)
        assertTrue(sessions4[1].session.startedAtEpochMs > sessions4[0].session.startedAtEpochMs)

        // 5) Normal single workout WITHOUT Set Order (contiguous exercises) must stay 1 session with 0 warnings
        val normalSingleCsv = """
            Date,Workout Name,Exercise Name,Weight,Reps
            2025-06-05,Upper,Bench Press,80,8
            2025-06-05,Upper,Bench Press,80,8
            2025-06-05,Upper,Barbell Row,70,10
            2025-06-05,Upper,Barbell Row,70,10
            2025-06-05,Upper,Overhead Press,50,8
        """.trimIndent()
        val res5 = FitnessMigrationImporter.importWorkoutsCsv(repository, normalSingleCsv)
        assertTrue(res5.isSuccess)
        assertEquals(1, res5.getOrThrow().sessionsOrDaysImported)
        assertTrue(res5.getOrThrow().warnings.isEmpty())
    }

    @Test
    fun issue32_csvImportHandlesStartTimePrecedingDateAndWorkoutTimeColumns() = runBlocking {
        // 1) "Start Time" column BEFORE "Date" with 24h times -> 2 distinct same-day sessions
        val startTimeBeforeDateCsv = """
            Start Time,Date,Workout Name,Exercise Name,Weight (kg),Reps
            08:00,2026-06-15,Push Day,Barbell Bench Press,80,8
            08:00,2026-06-15,Push Day,Barbell Bench Press,80,8
            18:30,2026-06-15,Push Day,Barbell Bench Press,85,5
        """.trimIndent()
        val res1 = FitnessMigrationImporter.importWorkoutsCsv(repository, startTimeBeforeDateCsv)
        assertTrue("Start Time before Date must succeed: ${res1.exceptionOrNull()}", res1.isSuccess)
        assertEquals(2, res1.getOrThrow().sessionsOrDaysImported)
        assertEquals(3, res1.getOrThrow().rowsImported)
        val sessions1 = repository.getWorkoutsOnce()
            .filter { it.session.dateKey == "2026-06-15" }
            .sortedBy { it.session.startedAtEpochMs }
        assertEquals(2, sessions1.size)
        assertEquals("Push Day", sessions1[0].session.title)
        assertTrue(sessions1[1].session.startedAtEpochMs > sessions1[0].session.startedAtEpochMs)

        // 2) "start_time" BEFORE "Date" with 12h AM/PM times + blank Start Time row on another day
        val snakeStartTimeBeforeDateCsv = """
            start_time,Date,Workout Name,Exercise Name,Weight (kg),Reps
            8:15 AM,2026-06-16,Legs,Squat,100,5
            6:45 PM,2026-06-16,Legs,Squat,105,5
            ,2026-06-17,Pull,Barbell Row,70,10
        """.trimIndent()
        val res2 = FitnessMigrationImporter.importWorkoutsCsv(repository, snakeStartTimeBeforeDateCsv)
        assertTrue("start_time before Date must succeed: ${res2.exceptionOrNull()}", res2.isSuccess)
        assertEquals(3, res2.getOrThrow().sessionsOrDaysImported)
        val day16 = repository.getWorkoutsOnce()
            .filter { it.session.dateKey == "2026-06-16" }
            .sortedBy { it.session.startedAtEpochMs }
        assertEquals(2, day16.size)
        assertTrue(day16[1].session.startedAtEpochMs > day16[0].session.startedAtEpochMs)

        // 3) "Workout Time" BEFORE "Date" and "Workout Name" -> must NOT steal titleIdx from "Workout Name"
        val workoutTimeBeforeDateCsv = """
            Workout Time,Date,Workout Name,Exercise Name,Weight (kg),Reps
            07:30,2026-06-18,Morning Upper,Overhead Press,50,8
            19:00,2026-06-18,Morning Upper,Overhead Press,52.5,6
        """.trimIndent()
        val res3 = FitnessMigrationImporter.importWorkoutsCsv(repository, workoutTimeBeforeDateCsv)
        assertTrue("Workout Time before Date must succeed: ${res3.exceptionOrNull()}", res3.isSuccess)
        val day18 = repository.getWorkoutsOnce()
            .filter { it.session.dateKey == "2026-06-18" }
            .sortedBy { it.session.startedAtEpochMs }
        assertEquals(2, day18.size)
        assertEquals("Morning Upper", day18[0].session.title)
        assertEquals("Morning Upper", day18[1].session.title)
        assertTrue(day18[1].session.startedAtEpochMs > day18[0].session.startedAtEpochMs)
    }
}
