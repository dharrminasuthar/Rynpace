package app.rynpace.github

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.rynpace.github.data.*
import app.rynpace.github.data.local.*
import app.rynpace.github.data.preferences.*
import app.rynpace.github.ui.progress.*
import app.rynpace.github.ui.theme.CoreMetricTheme
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-mdpi")
class StatsJourneyTest {
    @get:Rule val ui = createComposeRule()
    private lateinit var db: CoreMetricDatabase
    private lateinit var vm: ProgressViewModel
    private val prefs = mutableStateOf(UserPreferences())
    private val day = CoreMetricDomain.todayDateKey()

    @Before fun setup() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(),
            CoreMetricDatabase::class.java).allowMainThreadQueries().build()
        vm = ProgressViewModel(CoreMetricRepository(db, FakeOpenFoodFactsApi()))
    }

    @After fun close() {
        val scope = vm.viewModelScope
        scope.cancel()
        ui.waitUntil(15000) {
            ShadowLooper.idleMainLooper()
            scope.coroutineContext.job.isCompleted
        }
        db.close()
    }

    private fun awaitTag(tag: String) {
        ui.waitUntil(15000) { ui.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun show() {
        ui.setContent {
            CoreMetricTheme(dynamicColor = false) {
                ProgressScreen(vm, prefs.value, onOpenSettings = {}, onShowMessage = {})
            }
        }
        ui.waitUntil(15000) { ui.onAllNodesWithText("Your progress").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("stats_list").performScrollToKey("explorer_OVERVIEW")
        awaitTag("stats_coverage")
    }

    private fun tap(tag: String) {
        awaitTag(tag)
        val control = ui.onNodeWithTag(tag)
        control.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
    }

    @Test fun emptyMetricHasNoImaginaryGoalLineAndBenchmarksRequireRelevantData() {
        show()
        ui.onNodeWithTag("stats_coverage").assertTextContains("No readings", substring = true)
        ui.onNodeWithText("Dashed line", substring = true).assertDoesNotExist()
        ui.onNodeWithText("Average —", substring = true).assertDoesNotExist()
        val volume = MuscleWeeklyVolume("Chest", 2, 8, 16, 20)
        val goal = UserPreferences(hasConfiguredProfile = true, primaryGoal = "BUILD_MUSCLE")
        assertFalse(showMuscleBenchmarks(UserPreferences(), listOf(volume)))
        assertFalse(showMuscleBenchmarks(goal.copy(primaryGoal = "LOSE_FAT"), listOf(volume)))
        assertFalse(showMuscleBenchmarks(goal, listOf(volume.copy(workingSets7d = 0))))
        assertTrue(showMuscleBenchmarks(goal, listOf(volume)))

        // This Room database belongs only to this test, so there cannot be
        // working sets left over from an earlier end-to-end workout.
        tap("stats_tab_1")
        ui.onNodeWithTag("stats_tab_1").assertIsSelected()
        ui.waitUntil(15_000) {
            ui.onAllNodesWithText("No working sets in this period").fetchSemanticsNodes().isNotEmpty()
        }
        ui.onNodeWithText("No working sets in this period").performScrollTo().assertIsDisplayed()
        ui.onNodeWithTag("weekly_muscle_volume_card").assertDoesNotExist()
    }

    @Test fun previewRequiresExplicitReviewAndIsDiscardedOnLockOrEdit() {
        runBlocking {
            db.nutritionDao().insertBiometric(BiometricLogEntity(dateKey = day, weightKg = 72.0, notes = "PRIVATE-42"))
        }
        show()
        tap("share_coach_pt_report_btn")
        ui.onNodeWithTag("report_BODY").assertIsOff()
        ui.onNodeWithTag("report_share").assertDoesNotExist()
        tap("report_BODY")
        tap("report_review")
        awaitTag("report_preview")
        ui.onNodeWithTag("report_preview").assertTextContains("72 kg", substring = true)
        tap("report_back")
        ui.onNodeWithTag("report_preview").assertDoesNotExist()
        tap("report_BODY")
        tap("report_review")
        awaitTag("report_preview")
        ui.onNodeWithTag("report_preview").assert(hasText("72 kg", substring = true).not())
        ui.onNodeWithTag("report_preview").assertTextContains("Active Target: Not configured", substring = true)
        ui.runOnIdle { prefs.value = prefs.value.copy(privacyLockEnabled = true, privacyPinHash = "test") }
        ui.onNodeWithTag("report_preview").assertDoesNotExist()
        ui.onNodeWithTag("report_share").assertDoesNotExist()
    }

    @Test fun identicalSameDaySessionsKeepIdentityThroughUnitChangesAndResetOnNewPeriod() {
        runBlocking {
            repeat(2) { n ->
                db.workoutDao().insertWorkoutWithSets(WorkoutSessionEntity(title = "Workout $n", dateKey = day,
                    durationMinutes = 20, startedAtEpochMs = 1000L + n),
                    listOf(WorkoutSetEntity(0, 0, "Press", "Chest", 1, 25.0, 4)))
            }
        }
        show()
        tap("stats_tab_1")
        awaitTag("stats_point_strip")
        ui.onNodeWithTag("stats_point_strip").performScrollToIndex(6)
        tap("stats_point_chip_6")
        ui.runOnIdle { prefs.value = prefs.value.copy(weightUnit = WeightUnit.LB) }
        ui.waitUntil(10000) { ui.onAllNodesWithText("220.46 lb", substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("stats_point_chip_6").assertIsSelected()
        tap("stats_source")
        ui.onNodeWithText("Workout 0", substring = true).assertExists()
        ui.onNodeWithText("Close").performClick()
        ui.onNodeWithTag("stats_list").performScrollToIndex(0)
        ui.onNodeWithTag("stats_period_1").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        awaitTag("stats_coverage")
        ui.onNodeWithTag("stats_coverage").assertTextContains("1 of 30 days · 2 logs", substring = true)
        ui.onNodeWithTag("stats_point_strip").performScrollToIndex(30)
        ui.onNodeWithTag("stats_point_chip_30").assertIsSelected()
    }

    @Test fun customRangeAppliesBothBoundaries() {
        var result: StatsPeriod? = null
        val today = java.time.LocalDate.parse(day)
        ui.setContent {
            CoreMetricTheme(dynamicColor = false) {
                CustomStatsRange(StatsPeriod.ending(today, 7), today, {}, { result = it })
            }
        }
        repeat(2) {
            ui.runOnIdle {
                val picker = org.robolectric.shadows.ShadowDialog.getLatestDialog() as android.app.DatePickerDialog
                picker.updateDate(today.year, today.monthValue - 1, today.dayOfMonth)
                picker.getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick()
            }
            ui.waitForIdle()
        }
        ui.runOnIdle { assertEquals(listOf(day), result?.days) }
    }

    @Test fun missingDayAndSameDaySourcesHaveDistinctAccessibleValues() {
        runBlocking {
            db.wellnessDao().upsertDailySteps(DailyStepEntity(day, 6500, 6000))
            db.wellnessDao().upsertDailySteps(DailyStepEntity(CoreMetricDomain.shiftDateKey(day, -2), 0, 6000))
        }
        show()
        ui.onNodeWithTag("stats_point_strip").performScrollToIndex(4)
        ui.onNodeWithTag("stats_point_chip_4").assert(hasContentDescription("0 steps", substring = true))
        // The chip exposes a single formatted value. Its visual label must not
        // also survive as a second copy in the merged accessibility node.
        ui.onNodeWithTag("stats_point_chip_4").assert(
            SemanticsMatcher.keyNotDefined(androidx.compose.ui.semantics.SemanticsProperties.Text)
        )
        tap("stats_point_chip_5")
        ui.onNodeWithTag("stats_point_chip_5").assertIsSelected()
        ui.onNodeWithTag("stats_source").assertDoesNotExist()
        tap("stats_point_chip_6")
        tap("stats_source")
        ui.onNodeWithText("6500 steps · goal met · saved goal 6000").assertExists()
    }

    @Test fun relockingVaultDiscardsOpenImageAndReloadsOnlyCurrentRows() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = java.io.File(app.rynpace.github.data.platform.BackupRestoreManager.managedProgressPhotosDir(context), "vault-fixture.jpg")
        file.writeBytes(byteArrayOf(1, 2, 3))
        val locked = mutableStateOf(false)
        val rows = mutableStateOf(listOf(ProgressPhotoEntity(id = 100L, dateKey = day,
            filePath = file.absolutePath, pose = "Front", note = "Private vault note")))
        try {
            ui.setContent {
                CoreMetricTheme {
                    ProgressPhotosCard(rows.value, null, WeightUnit.KG, { _, _, _, _ -> }, {}, {}, locked = locked.value)
                }
            }
            tap("progress_photo_open_100")
            ui.onNodeWithTag("progress_photo_detail_dialog").assertExists()
            ui.runOnIdle { locked.value = true }
            ui.onNodeWithTag("progress_photo_detail_dialog").assertDoesNotExist()
            ui.onNodeWithTag("progress_photo_open_100").assertDoesNotExist()
            ui.runOnIdle { locked.value = false }
            ui.onNodeWithTag("progress_photo_detail_dialog").assertDoesNotExist()
            tap("progress_photo_open_100")
            ui.runOnIdle { rows.value = emptyList() }
            ui.onNodeWithTag("progress_photo_detail_dialog").assertDoesNotExist()
            ui.onNodeWithText("Private vault note").assertDoesNotExist()
        } finally { file.delete() }
    }
}
