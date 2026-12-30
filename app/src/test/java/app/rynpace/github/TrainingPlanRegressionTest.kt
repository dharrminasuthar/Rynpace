package app.rynpace.github

import android.content.Context
import android.os.Looper
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.rynpace.github.data.*
import app.rynpace.github.data.local.*
import app.rynpace.github.data.platform.BackupRestoreManager
import app.rynpace.github.data.preferences.*
import app.rynpace.github.ui.workout.*
import java.time.LocalDate
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class TrainingPlanRegressionTest {
    @get:Rule val folder = TemporaryFolder()
    private val storeJob = SupervisorJob()
    private lateinit var db: CoreMetricDatabase
    private lateinit var prefs: UserPreferencesRepository
    private lateinit var repo: CoreMetricRepository
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val sunday = LocalDate.parse("2026-05-31")
    private val monday = sunday.plusDays(1)
    private val presets = PlanRoutine.catalog(emptyList())
    private val bench = "Barbell Bench Press"
    private val incline = "Incline Dumbbell Press"
    private val models = mutableListOf<WorkoutViewModel>()
    private val clock = object : WorkoutClock {
        var time = 90000L
        override fun elapsedRealtimeMs() = time
        override fun wallTimeMs() = 1780000000000L + time
    }

    @Before fun open() {
        db = Room.inMemoryDatabaseBuilder(context, CoreMetricDatabase::class.java).allowMainThreadQueries().build()
        // A recreated workout needs the same file within the test. Other test methods
        // must never pick up a writer from an earlier Robolectric sandbox.
        prefs = UserPreferencesRepository(context, PreferenceDataStoreFactory.create(
            scope = CoroutineScope(Dispatchers.IO + storeJob),
            produceFile = { folder.root.resolve("training.preferences_pb") }
        ))
        repo = CoreMetricRepository(db, FakeOpenFoodFactsApi(), prefs)
    }
    @After fun close() {
        try {
            val jobs = models.map { it.viewModelScope.coroutineContext.job }
            jobs.forEach { it.cancel() }
            waitUntil { jobs.all { it.isCompleted } }
        } finally {
            try {
                runBlocking { withTimeout(10_000) { storeJob.cancelAndJoin() } }
            } finally {
                if (::db.isInitialized) db.close()
            }
        }
    }

    private fun model() = WorkoutViewModel(repo, prefs, clock).also { models.add(it) }
    private fun waitUntil(done: () -> Boolean) {
        val start = System.nanoTime()
        while (true) {
            shadowOf(Looper.getMainLooper()).idle()
            if (done()) return
            check(System.nanoTime() - start < 15_000_000_000) { "Timed out waiting for the workout model" }
            Thread.sleep(10)
        }
    }
    // DataStore edits can resume on the writer's main dispatcher. Keep the paused
    // Robolectric looper moving while the file is read, including during timer saves.
    private fun saved() = runBlocking {
        val read = async(Dispatchers.IO) {
            withTimeout(5_000) { prefs.preferencesFlow.first() }
        }
        waitUntil { read.isCompleted }
        read.await()
    }
    private fun set(name: String, kg: Double, order: Int = 1, kind: String = "NORMAL") =
        WorkoutSetEntity(sessionId = 0, exerciseName = name, muscleGroup = "Chest", setOrder = order,
            weightKg = kg, reps = 8, setType = kind)

    @Test fun restAloneCheckpointsAnEmptyEditorBeforeProcessDeath() {
        val vm = model()
        vm.startEmptySession()
        waitUntil { vm.activeWorkout.value.isActive }
        val session = vm.activeWorkout.value.sessionUuid
        vm.startRestTimer(90)
        waitUntil { vm.restTimer.value.isActive && saved().activeWorkoutDraftJson.isNotBlank() }
        // No flushDraftNow or lifecycle callback on abrupt termination.
        val job = vm.viewModelScope.coroutineContext.job
        job.cancel()
        waitUntil { job.isCompleted }
        val restored = model()
        waitUntil { restored.activeWorkout.value.isActive }
        assertEquals(session, restored.activeWorkout.value.sessionUuid)
        assertTrue(restored.activeWorkout.value.exercises.isEmpty())
    }

    @Test fun stopwatchPreservesAnExplicitEditorButNeverCreatesASessionByItself() {
        val vm = model()
        vm.toggleStopwatch()
        waitUntil { vm.stopwatch.value.isRunning }
        assertFalse(vm.activeWorkout.value.isActive)
        assertTrue(saved().activeWorkoutDraftJson.isBlank())
        vm.toggleStopwatch()
        vm.startEmptySession()
        waitUntil { vm.activeWorkout.value.isActive }
        vm.toggleStopwatch()
        waitUntil { vm.stopwatch.value.isRunning && saved().activeWorkoutDraftJson.isNotBlank() }
    }

    @Test fun oneWednesdayNeverChangesTheNextAndUntouchedEditorDoesNotResume() {
        val day = monday.plusDays(2)
        val base = TrainingPlan(emptyMap()).assign(day, presets[0].ref, true)
        val updated = TrainingPlan.read(base.assign(day, presets[1].ref, false).encode())
        assertEquals(presets[1], updated.session(day, presets))
        assertEquals(presets[0], updated.session(day.plusWeeks(1), presets))

        val vm = model()
        vm.startEmptySession()
        waitUntil { vm.activeWorkout.value.isActive }
        vm.leaveEmptyEditor()
        assertFalse(vm.activeWorkout.value.isActive)
        assertTrue(saved().activeWorkoutDraftJson.isBlank())
        vm.startEmptySession()
        waitUntil { vm.activeWorkout.value.isActive }
        vm.updateWorkoutNotes("Keep my session")
        vm.leaveEmptyEditor()
        assertEquals("Keep my session", vm.activeWorkout.value.notes)
        assertTrue(vm.activeWorkout.value.isActive)
    }

    @Test fun threeDaysShiftAcrossSundayAndLegacyAmbiguityNeverPicksFirst() {
        val wed = monday.plusDays(2)
        val thu = wed.plusDays(1)
        val plan = TrainingPlan(emptyMap()).assign(wed, presets[1].ref, true)
            .assign(thu, PlanSlot(), true).assign(sunday, presets[2].ref, true)
            .assign(monday, presets[0].ref, true)
        assertEquals(presets[1], plan.session(wed, presets))
        assertTrue(plan.slot(thu).rest)
        val shifted = TrainingPlan.read(plan.shift().encode())
        for (i in 0L..6L) assertEquals(plan.slot(sunday.plusDays(i)), shifted.slot(monday.plusDays(i)))
        val a = PlanRoutine("saved:14", "Upper", presets[0].specs, 14)
        val b = a.copy(key = "saved:18", title = "upper", savedId = 18)
        val legacy = TrainingPlan.read("""{"Sun":"Upper"}""")
        assertNull(legacy.session(sunday, listOf(a, b)))
        val bound = legacy.bind(listOf(a))
        assertEquals(a.key, bound.session(sunday, listOf(a, b))?.key)
        assertNull(bound.session(sunday, listOf(b)))
    }

    @Test fun oneDayEditMonthBoundarySwapAndRepeatingLighterWeekAreIndependent() {
        val plan = TrainingPlan(emptyMap()).assign(sunday, presets[0].ref, true)
            .assign(monday, presets[1].ref, true).assign(monday.plusDays(4), presets[3].ref, true)
        assertNull(plan.transfer(sunday, monday, presets, swap = false))
        assertEquals(presets[0], plan.session(sunday, presets))
        val swapped = TrainingPlan.read(plan.transfer(sunday, monday, presets, swap = true)!!.encode())
        assertEquals(presets[0], swapped.session(monday, presets))
        assertEquals(presets[1], swapped.session(sunday, presets))
        assertEquals(presets[0], swapped.session(sunday.plusWeeks(1), presets))
        val friday = monday.plusDays(4)
        val edited = swapped.assign(friday, presets[3].ref.copy(override = listOf(RoutineExerciseSpec(incline, "Chest", 2))), false)
        val reload = TrainingPlan.read(edited.copy(block = TrainingBlock(monday, 4, true, true)).encode())
        assertEquals(2, reload.session(friday, presets)!!.specs.single().targetSets)
        assertEquals(5, reload.session(friday.plusWeeks(1), presets)!!.specs.first().targetSets)
        for (week in listOf(3L, 7L)) assertEquals(4, reload.session(friday.plusWeeks(week), presets)!!.specs.first().targetSets)
        assertFalse(reload.block!!.copy(repeat = false).light(friday.plusWeeks(7)))
        val skipped = reload.assign(friday, PlanSlot(), false)
        assertTrue(skipped.slot(friday).rest)
        val settings = UserPreferences(weeklySplitScheduleJson = skipped.encode(), trainingDayBoostEnabled = true)
        assertFalse(app.rynpace.github.ui.nutrition.FuelAdjustments(friday.toString(), settings, emptyList(), false).training)
        assertNull(app.rynpace.github.ui.wellness.scheduledLift(skipped.encode(), friday.toString()))
    }

    @Test fun ninthRoutineSurvivesRenameUndoAndBackupThenDeletionKeepsHistory() {
        val savedRoutines = runBlocking(Dispatchers.IO) {
            repeat(9) { repo.saveRoutine("Routine ${it + 1}", "Custom", presets[1].specs) }
            repo.saveWorkout("Past", monday.toString(), 12, "", listOf(set(bench, 42.5)))
            repo.observeRoutines().first()
        }
        val ninth = PlanRoutine.catalog(savedRoutines).single { it.title == "Routine 9" }
        val vm = model()
        val plan = TrainingPlan(emptyMap()).assign(sunday, ninth.ref, true)
        vm.applyPlan("", plan)
        waitUntil { saved().weeklySplitScheduleJson == plan.encode() }
        vm.applyPlan(plan.encode(), plan.shift())
        waitUntil { saved().weeklySplitScheduleJson == plan.shift().encode() }
        vm.undoPlan()
        waitUntil { saved().weeklySplitScheduleJson == plan.encode() }
        vm.renameRoutine(ninth.savedId!!, "Sunday shoulders")
        waitUntil { TrainingPlan.read(saved().weeklySplitScheduleJson).slot(sunday).title == "Sunday shoulders" }
        vm.viewModelScope.cancel()
        runBlocking(Dispatchers.IO) {
            val backup = BackupRestoreManager.exportFullBackupJson(db, context, preferences = prefs)
            BackupRestoreManager.restoreFullBackupJson(db, backup, context, preferences = prefs)
            val records = PlanRoutine.catalog(repo.observeRoutines().first())
            val reloaded = TrainingPlan.read(prefs.preferencesFlow.first().weeklySplitScheduleJson)
            assertEquals(ninth.savedId, reloaded.session(sunday.plusWeeks(1), records)?.savedId)
        }
        val reopened = model()
        // Reopen with cached preferences and ensure the startup collector remains functional.
        waitUntil { saved().weeklySplitScheduleJson.isNotBlank() }
        reopened.deleteRoutine(ninth.savedId)
        waitUntil { TrainingPlan.read(saved().weeklySplitScheduleJson).slot(sunday).key == "missing" }
        assertNull(app.rynpace.github.ui.wellness.scheduledLift(saved().weeklySplitScheduleJson, sunday.toString()))
        runBlocking { assertEquals("Past", repo.getWorkoutsOnce().single().session.title) }
    }


    @Test fun substitutionUsesOwnHistoryKeepsCompletedSetsAndHonorsHomeRestrictions() {
        runBlocking(Dispatchers.IO) {
            repo.saveWorkout("History", monday.toString(), 25, "", listOf(set(bench, 60.0), set(incline, 16.0, 2)))
        }
        val vm = model()
        vm.startRoutineWorkout("Push", listOf(RoutineExerciseSpec(bench, "Chest", 3)), WeightUnit.KG)
        waitUntil { vm.activeWorkout.value.exercises.isNotEmpty() }
        val old = vm.activeWorkout.value.exercises.single()
        assertEquals(3, old.sets.size)
        vm.applyProgressiveOverload(old.localId)
        vm.updateSet(old.localId, old.sets.first().localId, "42.5", "8", WeightUnit.KG)
        vm.toggleSetCompleted(old.localId, old.sets.first().localId)
        vm.applyProgressiveOverload(old.localId)
        val original = vm.activeWorkout.value.exercises.single()
        val home = Kit(setOf(Gear.DUMBBELLS, Gear.BENCH), 10)
        val settings = TrainingKit(atHome = true, home = home)
        val saved = TrainingKit.read(settings.encode())
        assertEquals(settings, saved)
        assertEquals(listOf(incline), saved.active.alternatives(original, emptyList()).map { it.name })
        assertTrue(home.copy(minutes = 3).alternatives(original, emptyList()).isEmpty())
        assertTrue(home.copy(excluded = setOf(incline)).alternatives(original, emptyList()).isEmpty())
        val injury = InjuryPainLogEntity(dateKey = monday.toString(), bodyRegion = "Shoulder")
        assertTrue(home.alternatives(original, listOf(injury)).isEmpty())
        vm.swapExerciseInActive(old.localId, incline, "Chest")
        waitUntil { vm.activeWorkout.value.exercises.size == 2 }
        val (kept, next) = vm.activeWorkout.value.exercises
        assertEquals(bench, kept.name)
        assertTrue(kept.sets.single().completed)
        assertEquals("42.5", kept.sets.single().weightKg)
        assertEquals(incline, next.name)
        assertEquals(2, next.sets.size)
        assertEquals(16.0, next.sets.first().weightKg.toDouble(), 0.001)
        assertFalse(next.sets.any { it.completed })
    }

    @Test fun restSurvivesPauseAdjustmentReopenAndExpiration() {
        val vm = model()
        vm.startRestTimer(60, "Bench")
        clock.time += 25_000L
        vm.syncTimersNow()
        vm.togglePauseRestTimer()
        vm.adjustRestTimer(15)
        assertEquals(50, vm.restTimer.value.secondsLeft)
        waitUntil {
            val raw = saved().restCheckpoint
            raw.contains("\"paused\":true") && raw.contains("50000")
        }
        vm.viewModelScope.cancel()
        clock.time += 120_000L
        val other = model()
        waitUntil { other.restTimer.value.isPaused }
        assertEquals(50, other.restTimer.value.secondsLeft)
        assertEquals("Bench", other.restTimer.value.exerciseLabel)
        other.togglePauseRestTimer()
        clock.time += 51_000L
        other.syncTimersNow()
        assertTrue(other.restTimer.value.completed)
        other.startRestTimer(15)
        other.stopRestTimer()
        clock.time += 18_000L
        other.syncTimersNow()
        assertFalse(other.restTimer.value.completed)
    }

    @Test fun gymToolsManualRunAndTabataProduceSeparateLogs() {
        for ((unit, target, bar) in listOf(Triple(WeightUnit.KG, 100.0, 20.0), Triple(WeightUnit.LB, 225.0, 45.0))) {
            val plates = BarbellPlateCalculatorMath.calculatePlatesPerSide(target, bar, unit)
            assertEquals(target, plates.first.sum() * 2 + bar, 0.001)
        }
        val vm = model()
        vm.logCardio("Running", 25, 5.0, avgHeartRateBpm = 140)
        vm.selectIntervalPreset("Tabata", 20, 10, 8)
        vm.toggleIntervalTimer()
        clock.time += 70_000
        vm.saveIntervalSessionAndReset()
        fun sessions() = runBlocking(Dispatchers.IO) { repo.getAllCardioSessionsOnce() }
        waitUntil { sessions().size == 2 }
        val run = sessions().single { it.activityType == "Running" }
        assertEquals(5.0, run.distanceKm, 0.0)
        assertEquals(140, run.avgHeartRateBpm)
        assertEquals(2, sessions().single { it.activityType == "HIIT" }.durationMinutes)
    }

    @Test fun editSecondAndRepeatFirstPreservesWarmupAndWorkingTotals() {
        val day = monday.toString()
        val initial = runBlocking(Dispatchers.IO) {
            repo.saveWorkout("Morning", day, 25, "", listOf(set(bench, 20.0, 1, "WARMUP"),
                set(bench, 40.0, 2), set(bench, 40.0, 3)))
            repo.saveWorkout("Evening", day, 15, "", listOf(set(incline, 10.0)))
            repo.getWorkoutsOnce()
        }
        val morning = initial.single { it.session.title == "Morning" }
        val evening = initial.single { it.session.title == "Evening" }
        assertEquals(640.0, morning.session.totalVolumeKg, 0.0)
        assertEquals(3, morning.sets.size)
        val result = runBlocking(Dispatchers.IO) {
            repo.saveWorkout("Edited", day, 17, "", listOf(set(incline, 12.0)), replacingSessionId = evening.session.id)
            repo.getWorkoutsOnce()
        }
        assertEquals(2, result.size)
        assertEquals(morning, result.single { it.session.id == morning.session.id })
        assertEquals(96.0, result.single { it.session.id == evening.session.id }.session.totalVolumeKg, 0.0)
        val vm = model()
        vm.clonePastWorkout(morning, WeightUnit.KG)
        val copied = vm.activeWorkout.value.exercises.single()
        assertEquals(bench, copied.name)
        assertEquals("WARMUP", copied.sets.first().setType)
        assertFalse(copied.sets.any { it.completed })
    }
}
