package app.rynpace.github

import android.content.Context
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.CoreMetricRepository
import app.rynpace.github.data.local.*
import app.rynpace.github.data.platform.HealthConnectManager
import app.rynpace.github.data.platform.StepSensorManager
import app.rynpace.github.data.platform.WeeklyShareReport
import app.rynpace.github.data.preferences.UserPreferences
import app.rynpace.github.data.preferences.UserPreferencesRepository
import app.rynpace.github.ui.theme.CoreMetricTheme
import app.rynpace.github.ui.wellness.*
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], qualifiers = "w390dp-h845dp-mdpi")
class RynpaceBatchOneTest {
    @get:Rule val compose = createComposeRule()
    private val today get() = CoreMetricDomain.todayDateKey()
    private lateinit var db: CoreMetricDatabase
    private lateinit var prefs: UserPreferencesRepository
    private lateinit var vm: WellnessViewModel

    @Before fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, CoreMetricDatabase::class.java).allowMainThreadQueries().build()
        prefs = UserPreferencesRepository(context)
        vm = WellnessViewModel(CoreMetricRepository(db, FakeOpenFoodFactsApi(), prefs),
            StepSensorManager(context), HealthConnectManager(context), prefs)
    }

    @After fun tearDown() {
        vm.viewModelScope.cancel()
        db.close()
    }

    @Test fun pinsSurviveRecreationAndNeverHideOrExecuteAnotherAction() {
        val calls = mutableListOf<String>()
        var pins by mutableStateOf("water,workout")
        compose.setContent {
            CoreMetricTheme(darkTheme = false) {
                QuickLogSheetContent("250 mL", { calls.add("water") }, { calls.add("workout") },
                    { calls.add("food") }, { calls.add("stats") }, { calls.add("ai_meal") },
                    { calls.add("ai_coach") }, pins = pins, active = true, onSavePins = { pins = it })
            }
        }
        fun tap(tag: String) = compose.onNodeWithTag(tag).performScrollTo().performClick()
        tap("quick_customize")
        tap("quick_log_workout_btn")
        tap("quick_log_food_btn")
        tap("quick_customize")
        compose.waitForIdle()
        assertEquals("water,food", pins)
        assertTrue(calls.isEmpty())
        runBlocking {
            prefs.setQuickPins(pins)
            assertEquals(pins, UserPreferencesRepository(ApplicationProvider.getApplicationContext())
                .preferencesFlow.first().quickPins)
        }
        val keys = listOf("water", "food", "workout", "stats", "ai_meal", "ai_coach")
        assertEquals(keys.take(2), pinnedShortcuts("bad,water,water,food,workout", keys))
        keys.take(4).forEach { tap("quick_log_${it}_btn") }
        compose.onNodeWithTag("quick_log_ai_meal_btn").assertDoesNotExist()
        compose.onNodeWithTag("quick_log_ai_coach_btn").assertDoesNotExist()
        tap("quick_customize")
        listOf("water", "food", "ai_meal", "ai_coach").forEach { tap("quick_log_${it}_btn") }
        tap("quick_customize")
        keys.takeLast(2).forEach { tap("quick_log_${it}_btn") }
        compose.runOnIdle { assertEquals(keys, calls) }
    }

    @Test fun hidingEverythingKeepsAnActiveSessionAndRestoreReachable() {
        var resumed = 0
        var user by mutableStateOf(UserPreferences(todayCardHiddenCsv =
            TodayCardLayoutCodec.encodeHidden(TodayCardId.DEFAULT_ORDER.toSet())))
        compose.setContent {
            CoreMetricTheme {
                WellnessScreen(vm, emptyList(), user, {}, { resumed++ }, {}, {},
                    activeTrainingTitle = "Still lifting",
                    onUpdateTodayCardLayout = { order, hidden ->
                        user = user.copy(todayCardOrderCsv = order, todayCardHiddenCsv = hidden)
                    })
            }
        }
        compose.onNodeWithTag("today_summary_workout_tile").performClick()
        compose.runOnIdle { assertEquals(1, resumed) }
        compose.onNodeWithTag("today_essentials_card").assertDoesNotExist()
        compose.onNodeWithTag("today_all_hidden_restore_button").performScrollTo().performClick()
        compose.onNodeWithTag("today_essentials_card").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("today_set_targets").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("today_customize_layout_button").assertIsDisplayed()
    }

    @Test fun selectedDayDistinguishesMissingFromZeroAndIncludesTheRightCheckIn() {
        val day = "2026-03-08"
        runBlocking {
            db.nutritionDao().insertFoodLog(FoodLogEntity(dateKey = day, mealSlot = "BREAKFAST",
                name = "Tea", servingGrams = 180.0, calories = 0.0, proteinG = 0.0, carbsG = 0.0, fatG = 0.0))
            db.nutritionDao().insertHydration(HydrationLogEntity(dateKey = day, amountMl = 250, timeLabel = "08:15"))
            db.wellnessDao().upsertReadiness(ReadinessLogEntity(day, 4, 4, 3, 2, 70))
            db.workoutDao().insertCardioSession(CardioSessionEntity(dateKey = day, activityType = "Run", durationMinutes = 18))
            val result = vm.historyFor(day).first()
            assertEquals(0, result.calories)
            assertEquals(250, result.water)
            assertEquals("Tea", result.meals.single().second)
            assertEquals("Run" to 18, result.workouts.single())
            assertEquals(4, result.check?.energyLevel)
            assertNull(result.steps)
            val empty = vm.historyFor(CoreMetricDomain.shiftDateKey(day, 1)).first()
            assertNull(empty.calories)
            assertNull(empty.water)
            assertTrue(empty.workouts.isEmpty())
            assertNull(empty.check)
            val meal = db.nutritionDao().getFoodLogsByDateOnce(day).single()
            db.nutritionDao().insertFoodLog(meal.copy(calories = 27.0))
            assertEquals(27, vm.historyFor(day).first().calories)
            assertNull(vm.historyFor(CoreMetricDomain.shiftDateKey(day, 1)).first().calories)
        }
        var opened = ""
        compose.setContent { CoreMetricTheme { WeekBrowser(day, setOf(day), vm, UserPreferences().waterUnit, day, {}) { opened = it } } }
        compose.onNodeWithTag("week_strip_$day").performScrollTo().performClick()
        compose.onNodeWithTag("today_history").assertExists()
        compose.onNodeWithTag("history_fuel").performClick()
        compose.runOnIdle { assertEquals(day, opened) }
    }

    @Test fun manualStepsAndOverlappingSourcesUseTheLastCommittedRow() {
        runBlocking { db.wellnessDao().upsertDailySteps(DailyStepEntity(today, 6500, 7000)) }
        val result = compose.runOnIdle {
            vm.addManualSteps(100)
            vm.addManualSteps(500)
            vm.viewModelScope.async {
                // Queue behind both deltas on the same mutex. Blocking the main thread
                // here would prevent the Room writer from resuming to release its lock.
                assertEquals(7100, vm.reconcileHardwareSteps(today, 7000))
                assertEquals(7200, vm.reconcileHardwareSteps(today, 7200))
                assertEquals(7200, vm.reconcileHardwareSteps(today, 7200))
                assertEquals(7000, db.wellnessDao().observeStepsForDate(today).first()?.goalSteps)
            }
        }
        compose.waitUntil(15000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            result.isCompleted
        }
        runBlocking { result.await() }
    }

    @Test fun noteOnlyDayAgreesWithDiaryAndAnExplicitZeroAddsMeasurementEvidence() {
        val note = FoodLogEntity(dateKey = today, mealSlot = "BREAKFAST", name = "Tea",
            servingGrams = 180.0, calories = 0.0, proteinG = 0.0, carbsG = 0.0, fatG = 0.0,
            missingFields = MacroField.CALORIES)
        runBlocking { db.nutritionDao().insertFoodLog(note) }
        val verdict = WellnessViewModel.computeReadinessVerdict(
            today, null, TodayCrossTabSummary(), emptyList(), emptyList(), null)
        var diary by mutableStateOf(emptyList<FoodLogEntity>())
        compose.setContent {
            CoreMetricTheme {
                if (diary.isEmpty()) {
                    val summary by vm.todaySummary.collectAsState()
                    TodayDashboard(WellnessUiState(), summary, verdict, UserPreferences(), {}, {}, {}, {}, {}, {})
                } else {
                    app.rynpace.github.ui.nutrition.DailyMacroSummaryCard(
                        app.rynpace.github.ui.nutrition.NutritionUiState(foodLogs = diary))
                }
            }
        }
        fun awaitText(label: String) = compose.waitUntil(15_000) {
            compose.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty()
        }
        awaitText("Energy unknown")
        compose.onNodeWithText("0 kcal measured · incomplete").assertDoesNotExist()
        runBlocking { db.nutritionDao().insertFoodLog(note.copy(name = "Water", missingFields = null)) }
        awaitText("0 kcal measured · incomplete")
        compose.runOnIdle { diary = listOf(note) }
        compose.onNodeWithText("Energy unknown").assertExists()
        compose.onNodeWithText("1 incomplete entry").assertExists()
        compose.runOnIdle { diary = listOf(note, note.copy(name = "Soup")) }
        compose.onNodeWithText("2 incomplete entries").assertExists()
    }

    @Test fun readinessRequiresRealEvidenceAndDoesNotTreatAStaleNightAsToday() {
        val day = "2026-03-08"
        val old = BiometricLogEntity(dateKey = "2026-03-01", sleepHours = 9.0)
        fun verdict(logs: List<BiometricLogEntity>) = WellnessViewModel.computeReadinessVerdict(
            day, null, TodayCrossTabSummary(), emptyList(), logs, null)
        assertNull(verdict(listOf(old)).score)
        assertNull(verdict(emptyList()).score)
        assertNull(verdict(listOf(old.copy(dateKey = day, sleepHours = 0.0))).score)
        val fresh = verdict(listOf(old.copy(dateKey = day, sleepHours = 7.0)))
        assertEquals(day, fresh.sleepDateKey)
        assertEquals(7.0, fresh.sleepHours)
        assertNull(scheduledLift("", day))
        assertEquals("Pull", scheduledLift("""{"Sun":"Pull"}""", day))
        assertNull(scheduledLift("""{"Sun":"Rest"}""", day))
        compose.setContent {
            CoreMetricTheme {
                TodayDashboard(WellnessUiState(), TodayCrossTabSummary(), verdict(listOf(old)),
                    UserPreferences(), {}, {}, {}, {}, {}, {})
            }
        }
        compose.onNodeWithTag("today_dial").assertDoesNotExist()
        compose.onNodeWithTag("today_set_targets").assertIsDisplayed()
    }

    @Test fun previewPreservesUnknownVersusZeroAndRequiresConfirmation() {
        val empty = WeeklyShareReport(0, 0, 0.0, 0, 0, 0, null, "Synthetic insight")
        assertEquals("—", empty.calorieLabel)
        assertEquals("—", empty.stepLabel)
        val guest = empty.copy(calorieDays = 1, stepDays = 1)
        assertEquals("0 kcal", guest.calorieLabel)
        assertEquals("0 steps / day", guest.stepLabel)
        assertEquals("0 / 1900", guest.copy(calorieTarget = 1900).calorieLabel)
        var shares = 0
        var cancelled = false
        compose.setContent {
            CoreMetricTheme { RecapPreview(guest, UserPreferences(), { cancelled = true }) { shares++ } }
        }
        compose.onNodeWithTag("cancel_recap").performClick()
        compose.runOnIdle { assertTrue(cancelled); assertEquals(0, shares) }
        compose.onNodeWithTag("share_recap").performClick()
        compose.runOnIdle { assertEquals(1, shares) }
    }

    @Test fun historicalReviewCountsOnlyTheSelectedSevenLocalDatesAndKeepsHabitHistory() {
        val sunday = "2026-03-08"
        val monday = "2026-03-09"
        val repo = CoreMetricRepository(db, FakeOpenFoodFactsApi(), prefs)
        runBlocking {
            val dao = db.wellnessDao()
            val id = dao.upsertHabit(HabitEntity(name = "Stretch"))
            listOf("2026-03-07", sunday, sunday, monday).forEach {
                repo.toggleHabitCompletion(id, it, currentlyCompleted = false)
            }
            prefs.setStreakPause("Travel", "2026-03-13", "2026-03-10")
            prefs.clearStreakPause("2026-03-12")
            repo.toggleHabitCompletion(id, monday, currentlyCompleted = true)
            assertEquals(listOf("2026-03-07", sunday),
                dao.getAllHabitCompletionsOnce().filter { it.habitId == id }.map { it.dateKey }.sorted())
            dao.upsertDailySteps(DailyStepEntity("2026-03-01", 9000))
            dao.upsertDailySteps(DailyStepEntity("2026-03-02", 0))
            dao.upsertDailySteps(DailyStepEntity(sunday, 4000))
            // Newer data must not evict the requested week from the result set.
            for (offset in 1..18) {
                dao.upsertDailySteps(DailyStepEntity(CoreMetricDomain.shiftDateKey(sunday, offset), 7000))
            }
            listOf(sunday, sunday, monday).forEach {
                db.workoutDao().insertCardioSession(CardioSessionEntity(dateKey = it, activityType = "Run", durationMinutes = 18))
            }
            val week = vm.reviewEndingOn(sunday).first()
            assertEquals("2026-03-02 – 2026-03-08", week.period(ApplicationProvider.getApplicationContext<Context>().resources))
            assertEquals(4000, week.totalSteps)
            assertEquals(2, week.stepDays)
            assertEquals(2000, week.avgSteps7d)
            assertEquals(2, week.cardioCount)
            assertEquals(1, week.activeDays)
            assertEquals(0, week.calorieDays)
        }
    }

    @Test fun resolvingPainKeepsTheOtherSideAndFinishingMobilityOnlyFiresOnce() {
        val repo = CoreMetricRepository(db, FakeOpenFoodFactsApi(), prefs)
        runBlocking {
            val left = repo.saveInjuryLog(InjuryPainLogEntity(dateKey = today, bodyRegion = "Knee", side = "Left"))
            repo.saveInjuryLog(InjuryPainLogEntity(dateKey = today, bodyRegion = "Knee", side = "Right"))
            repo.setInjuryActive(left, false)
            assertEquals("Right", CoreMetricRepository(db, FakeOpenFoodFactsApi(), prefs)
                .observeActiveInjuries().first().single().side)
        }
        val routine = app.rynpace.github.data.MobilityRoutine("test", "Stretch", "Recovery",
            listOf(app.rynpace.github.data.MobilityStep("Shoulder circles", 15, "Small circles")))
        var completions = 0
        compose.setContent {
            CoreMetricTheme { MobilityRoutinePlayerSheet(routine, { completions++ }, {}) }
        }
        compose.onNodeWithText("Next").performClick()
        val finish = compose.onNodeWithText("Finish & Check Off Mobility Habit")
        finish.performClick()
        finish.assertIsNotEnabled()
        compose.runOnIdle { assertEquals(1, completions) }
    }

    @Test fun disablingCycleModeRemovesTheCurrentPhaseWithoutDeletingTheLog() {
        val repo = CoreMetricRepository(db, FakeOpenFoodFactsApi(), prefs)
        runBlocking { repo.addCycleLog(CycleLogEntity(dateKey = today, isPeriodStart = true)) }
        var enabled by mutableStateOf(true)
        compose.setContent {
            CoreMetricTheme {
                WellnessScreen(vm, emptyList(), UserPreferences(cycleTrackingEnabled = enabled), {}, {}, {}, {})
            }
        }
        compose.onNodeWithText("Recovery").performClick()
        val list = compose.onNodeWithTag("wellness_list")
        list.performScrollToNode(hasTestTag("recovery_tools"))
        compose.onNodeWithTag("recovery_tools").performClick()
        list.performScrollToNode(hasTestTag("cycle_checkin_button"))
        val phase = hasText("Day 1/", substring = true)
        compose.waitUntil(10_000) { compose.onAllNodes(phase).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("cycle_checkin_button").assertExists()
        compose.runOnIdle { enabled = false }
        compose.onNode(phase).assertDoesNotExist()
        compose.onNodeWithTag("cycle_checkin_button").assertDoesNotExist()
        compose.onNodeWithTag("enable_cycle_mode_button").assertExists()
        compose.onNodeWithText("Overview").performClick()
        compose.onNodeWithTag("today_essentials_card").assertExists()
        runBlocking { assertEquals(1, repo.getAllCycleLogsOnce().size) }
    }
}
