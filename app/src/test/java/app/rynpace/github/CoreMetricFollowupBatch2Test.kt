package app.rynpace.github

import androidx.compose.ui.test.isDisplayed

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import app.rynpace.github.ui.wellness.CycleCheckInDialog
import app.rynpace.github.ui.progress.progressPhotoDescription
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import app.rynpace.github.data.network.ScannedFoodProduct
import androidx.compose.ui.test.onNodeWithContentDescription
import android.content.Context
import android.provider.Settings
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Job
import org.robolectric.shadows.ShadowLooper
import app.rynpace.github.data.CoreMetricRepository
import app.rynpace.github.data.MealSlot
import app.rynpace.github.data.ai.BridgeExposureMode
import app.rynpace.github.data.ai.BridgeRuntimeState
import app.rynpace.github.data.ai.LocalBridgeConfig
import app.rynpace.github.data.local.CoreMetricDatabase
import app.rynpace.github.data.local.ProgressPhotoEntity
import app.rynpace.github.data.platform.BackupRestoreManager
import app.rynpace.github.data.preferences.AvatarGender
import app.rynpace.github.data.preferences.CustomTimedReminder
import app.rynpace.github.data.preferences.ReminderCategory
import app.rynpace.github.data.preferences.UnitFormatters
import app.rynpace.github.data.preferences.UserPreferences
import app.rynpace.github.data.preferences.UserPreferencesRepository
import app.rynpace.github.data.preferences.WeightUnit
import app.rynpace.github.ui.ai.McpAgentBridgeTab
import app.rynpace.github.ui.components.SegmentedSubTabBar
import app.rynpace.github.ui.nutrition.NutritionScreen
import app.rynpace.github.ui.nutrition.NutritionViewModel
import app.rynpace.github.ui.progress.ChartCoordinateModel
import app.rynpace.github.ui.progress.ChartGeometryMode
import app.rynpace.github.ui.progress.ChartPoint
import app.rynpace.github.ui.progress.MetricBarChart
import app.rynpace.github.ui.progress.ProgressPhotosCard
import app.rynpace.github.ui.progress.StrengthLineChart
import app.rynpace.github.ui.reminders.ReminderWeekdaySelectorRow
import app.rynpace.github.ui.settings.OnboardingPermissionsScreen
import app.rynpace.github.ui.theme.CoreMetricTheme
import app.rynpace.github.ui.workout.Exercise3DAnimationPlayer
import app.rynpace.github.ui.workout.ExerciseMotionPattern
import app.rynpace.github.ui.workout.ExercisePickerModalContent
import app.rynpace.github.ui.workout.MuscleZone
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h892dp-xhdpi")
class CoreMetricFollowupBatch2Test {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: CoreMetricDatabase
    private lateinit var repository: CoreMetricRepository
    private lateinit var prefsRepo: UserPreferencesRepository
    private lateinit var vmStore: ViewModelStore
    private val scopeJobs = mutableListOf<Job>()

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, CoreMetricDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = CoreMetricRepository(db, FakeOpenFoodFactsApi())
        prefsRepo = UserPreferencesRepository(context)
        vmStore = ViewModelStore()
    }

    @After
    fun tearDown() {
        vmStore.clear()
        composeRule.waitUntil(5_000) {
            ShadowLooper.idleMainLooper()
            scopeJobs.all { it.isCompleted }
        }
        db.close()
    }

    private fun <T : ViewModel> createVm(clazz: Class<T>, factory: () -> T): T {
        val provider = ViewModelProvider(
            vmStore,
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <V : ViewModel> create(modelClass: Class<V>): V = factory() as V
            }
        )
        return provider[clazz].also { vm ->
            vm.viewModelScope.coroutineContext[Job]?.let { scopeJobs.add(it) }
        }
    }

    @Test
    fun mobilityClockCrossesMinuteWithoutChangingDuration() {
        val seconds = listOf(-1, 0, 59, 60, 61, 120)
        assertEquals(listOf("0:00", "0:00", "0:59", "1:00", "1:01", "2:00"),
            seconds.map { app.rynpace.github.ui.wellness.mobilityClock(it) })
    }

    @Test
    fun scrubRoundTripKeepsStrokeDirection() {
        for (reverse in listOf(false, true)) {
            for (percent in 0..100) {
                val phase = percent / 100f
                val cycle = app.rynpace.github.ui.workout.cycleForRepPhase(phase, reverse)
                assertEquals(phase, app.rynpace.github.ui.workout.smoothPhaseFromCycle(cycle), 0.00001f)
                if (percent in 1..99) assertEquals(reverse, cycle > 1f)
            }
        }
    }

    private fun hasRole(expected: Role) = SemanticsMatcher.expectValue(SemanticsProperties.Role, expected)

    // -------------------------------------------------------------------------
    // Issue 1: Navigation tabs, weekday toggles, onboarding dots & switches
    // -------------------------------------------------------------------------

    @Test
    fun dynamicColorHasOneNamedSwitchAndOneCallbackPerTap() {
        var enabled by mutableStateOf(false)
        var calls = 0
        composeRule.setContent {
            CoreMetricTheme {
                app.rynpace.github.ui.settings.ThemePreferencesStep(
                    selectedThemeMode = app.rynpace.github.data.preferences.ThemeMode.SYSTEM,
                    dynamicColorEnabled = enabled,
                    liveTargets = app.rynpace.github.data.CalculatedNutritionTargets(1700, 2200, 2200, 130, 270, 66, 2400),
                    onSelectThemeMode = {},
                    onToggleDynamicColor = { enabled = it; calls++ }
                )
            }
        }
        val control = composeRule.onNodeWithTag("onboarding_dynamic_color_switch")
        control.assert(hasRole(Role.Switch)).assertTextContains("Material You Dynamic Color")
        assertEquals(1, composeRule.onAllNodes(hasRole(Role.Switch), useUnmergedTree = true)
            .fetchSemanticsNodes().size)
        control.assertIsOff().performClick()
        control.assertIsOn().performClick()
        control.assertIsOff()
        assertEquals(2, calls)
    }

    @Test
    fun issue1_segmentedSubTabBarExposesTabRoleAndSelectedState() {
        var selected by mutableStateOf(0)
        composeRule.setContent {
            CoreMetricTheme {
                SegmentedSubTabBar(
                    tabs = listOf("Diary", "Micros & Fast", "Recipes & Shop"),
                    selectedIndex = selected,
                    onSelect = { selected = it }
                )
            }
        }

        composeRule.onNodeWithTag("subtab_diary")
            .assert(hasRole(Role.Tab))
            .assertIsSelected()
        composeRule.onNodeWithTag("subtab_micros_&_fast")
            .assert(hasRole(Role.Tab))
            .assertIsNotSelected()
            .performClick()

        composeRule.onNodeWithTag("subtab_micros_&_fast").assertIsSelected()
        composeRule.onNodeWithTag("subtab_diary").assertIsNotSelected()
    }

    @Test
    fun issue1_weekdayTogglesSpeakDistinctTuesdayAndThursdayWithCheckboxRole() {
        var selectedDays by mutableStateOf(setOf(1, 2, 5)) // Mon, Tue, Fri selected; Thu unselected
        composeRule.setContent {
            CoreMetricTheme {
                ReminderWeekdaySelectorRow(
                    daysOfWeek = selectedDays,
                    onDaysChanged = { selectedDays = it }
                )
            }
        }

        composeRule.onNodeWithTag("reminder_day_2")
            .assert(hasRole(Role.Checkbox))
            .assertContentDescriptionEquals("Tuesday")
            .assertIsOn()

        composeRule.onNodeWithTag("reminder_day_4")
            .assert(hasRole(Role.Checkbox))
            .assertContentDescriptionEquals("Thursday")
            .assertIsOff()
            .performClick()

        composeRule.onNodeWithTag("reminder_day_4").assertIsOn()
        assertTrue(4 in selectedDays)
    }

    @Test
    fun issue1_onboardingStepDotsExposeStepPositionSemantics() {
        composeRule.setContent {
            CoreMetricTheme {
                OnboardingPermissionsScreen(
                    onFinishOnboarding = {}
                )
            }
        }

        composeRule.onNodeWithTag("choose_goal").performScrollTo().performClick()
        composeRule.onNodeWithTag("onboarding_step_dot_0")
            .assertContentDescriptionEquals("Step 1 of 4, current")
        composeRule.onNodeWithTag("onboarding_step_dot_1")
            .assertContentDescriptionEquals("Step 2 of 4, upcoming")
    }

    @Test
    fun issue1_mcpBridgeSwitchAndExposureTabsExposeClearSemantics() {
        var bridgeConfig by mutableStateOf(LocalBridgeConfig(enabled = false, exposureMode = BridgeExposureMode.LOOPBACK))

        composeRule.setContent {
            CoreMetricTheme {
                McpAgentBridgeTab(
                    bridgeConfig = bridgeConfig,
                    bridgeRuntime = BridgeRuntimeState(),
                    externalServers = emptyList(),
                    pendingWrites = emptyList(),
                    auditLog = emptyList(),
                    isDiscoveringMcp = false,
                    mcpDiscoveryStatus = null,
                    isRunningSelfTest = false,
                    selfTestStatus = null,
                    diagnosticReport = null,
                    onUpdateBridge = { transform -> bridgeConfig = transform(bridgeConfig) },
                    onSelectExposureMode = { mode -> bridgeConfig = bridgeConfig.copy(exposureMode = mode) },
                    onSaveDomainSettings = { _, _, _, _, _, _ -> },
                    onReconnectTunnel = {},
                    onRunSelfTest = {},
                    onRotateToken = {},
                    onApproveWrite = {},
                    onRejectWrite = {},
                    onSaveExternalMcp = {},
                    onToggleExternalMcp = { _, _ -> },
                    onDeleteExternalMcp = {},
                    onShowMessage = {}
                )
            }
        }

        composeRule.onNodeWithTag("toggle_local_mcp_bridge")
            .assert(hasRole(Role.Switch))
            .assertIsOff()
            .assertTextContains("Phone Bridge Stopped", substring = true)
            .performClick()

        assertTrue(bridgeConfig.enabled)
        composeRule.onNodeWithTag("bridge_mode_loopback")
            .assert(hasRole(Role.Tab))
            .assertIsSelected()
        composeRule.onNodeWithTag("bridge_mode_wifi_lan").assertDoesNotExist()
        composeRule.onNodeWithTag("bridge_mode_cloud_domain")
            .assert(hasRole(Role.Tab))
            .assertIsNotSelected()
            .performClick()
        assertEquals(BridgeExposureMode.CLOUD_DOMAIN, bridgeConfig.exposureMode)
    }

    // -------------------------------------------------------------------------
    // Issue 2: Progress photos exact pose filter, enlarged detail note & safe deletion
    // -------------------------------------------------------------------------

    @Test
    fun issue115_symptomsCanBeSavedWithoutAClaimOrWithAnExplicitRating() {
        val captured = mutableListOf<Int>()
        composeRule.setContent {
            CoreMetricTheme {
                Box(Modifier.fillMaxSize()) {
                    CycleCheckInDialog(onDismiss = {}, onSave = { _, _, _, value, _ -> captured.add(value) })
                }
            }
        }
        composeRule.onNodeWithText("Cramps").performScrollTo().performClick()
        composeRule.onNodeWithText("Save Check-In").performClick()
        for (value in listOf(2, 5, 0)) {
            composeRule.onNodeWithTag("cycle_energy_$value").performScrollTo().performClick()
            composeRule.onNodeWithText("Save Check-In").performClick()
        }
        assertEquals(listOf(0, 2, 5, 0), captured)
    }

    @Test
    fun issue2_progressPhotosExactPoseFilterDetailNotesAndSafeDeletion() {
        val dir = BackupRestoreManager.managedProgressPhotosDir(context)
        val f1 = File(dir, "test_front_1.jpg").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        val f2 = File(dir, "test_front_2.jpg").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        val s1 = File(dir, "test_side_1.jpg").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }

        var photoList by mutableStateOf(
            listOf(
                ProgressPhotoEntity(id = 1L, dateKey = "2026-04-01", filePath = f1.absolutePath, pose = "Front", weightKg = 80.0, note = "Week 1 morning check-in", createdAtEpochMs = 1000L),
                ProgressPhotoEntity(id = 2L, dateKey = "2026-04-15", filePath = f2.absolutePath, pose = "Front", weightKg = 78.5, note = "Week 3 leaner midsection", createdAtEpochMs = 2000L),
                ProgressPhotoEntity(id = 3L, dateKey = "2026-04-16", filePath = s1.absolutePath, pose = "Side", weightKg = 78.4, note = "Side posture note", createdAtEpochMs = 3000L)
            )
        )

        try {
            composeRule.setContent {
                CoreMetricTheme {
                    ProgressPhotosCard(
                        photos = photoList,
                        latestWeightKg = 78.4,
                        weightUnit = WeightUnit.KG,
                        onPhotoAdded = { _, _, _, _ -> },
                        onDeletePhoto = { target -> photoList = photoList.filterNot { it.id == target.id } },
                        onShowMessage = {}
                    )
                }
            }

            // Open enlarged detail for photo 1 and verify saved note is displayed
            composeRule.onNodeWithTag("progress_photo_open_1").performClick()
            composeRule.onNodeWithTag("progress_photo_detail_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("photo_detail_note_text").assertTextContains("Week 1 morning check-in")
            composeRule.onNodeWithTag("photo_detail_close_button").performClick()

            // Open enlarged detail for photo 3 and verify its distinct saved note
            composeRule.onNodeWithTag("progress_photo_open_3").performClick()
            composeRule.onNodeWithTag("photo_detail_note_text").assertTextContains("Side posture note")
            composeRule.onNodeWithTag("photo_detail_close_button").performClick()

            // Open Compare dialog -> select Side pose (only 1 Side photo exists!)
            composeRule.onNodeWithTag("compare_progress_photos_button").performClick()
            composeRule.onNodeWithTag("photo_compare_pose_side").performClick()

            // Must NOT fall back silently to Front photos: shortfall notice + explicit Switch to All Poses button shown
            composeRule.onNodeWithTag("photo_compare_shortfall_notice").assertIsDisplayed()
            composeRule.onNodeWithText("Need 1 more Side photo", substring = true).assertIsDisplayed()
            composeRule.onAllNodesWithTag("photo_compare_before_col").fetchSemanticsNodes().let {
                assertTrue("Side filter must not silently display Front photos", it.isEmpty())
            }

            // Explicit switch back to All Poses restores comparison columns
            composeRule.onNodeWithTag("photo_compare_switch_all_poses_btn").performClick()
            composeRule.onNodeWithTag("photo_compare_before_col").assertIsDisplayed()
            composeRule.onNodeWithTag("photo_compare_after_col").assertIsDisplayed()

            // Keep the surviving selection distinct when either side disappears from Room.
            val original = photoList
            fun checkPhoto(side: String, note: String) {
                composeRule.onNode(
                    hasText(note) and hasAnyAncestor(hasTestTag("photo_compare_${side}_col"))
                ).assertExists()
            }
            composeRule.onAllNodesWithText("Switch photo")[0].performClick()
            composeRule.runOnIdle { photoList = original.take(2) }
            checkPhoto("before", "Week 3 leaner midsection")
            checkPhoto("after", "Week 1 morning check-in")
            assertEquals("After photo, pose unknown, date unknown, image unavailable",
                progressPhotoDescription("After", original.first().copy(pose = "", dateKey = ""), false))
            composeRule.onNodeWithContentDescription("Before photo, Front, 2026-04-15").assertExists()
            composeRule.onNodeWithText("Drag Slider").performClick()
            composeRule.onNodeWithContentDescription("After photo, Front, 2026-04-01").assertExists()
            composeRule.onNodeWithText("Switch After").performClick()
            composeRule.onNodeWithContentDescription("After photo, Front, 2026-04-15").assertExists()
            composeRule.onNodeWithText("Side-by-Side").performClick()
            checkPhoto("before", "Week 1 morning check-in")
            checkPhoto("after", "Week 3 leaner midsection")
            composeRule.runOnIdle { photoList = original.drop(1) }
            checkPhoto("before", "Side posture note")
            checkPhoto("after", "Week 3 leaner midsection")
            composeRule.runOnIdle { photoList = original }

            // Close compare and test deleting inspected photo dismisses detail cleanly without crash
            composeRule.onNodeWithText("Close").performClick()
            composeRule.onNodeWithTag("progress_photo_open_2").performClick()
            composeRule.onNodeWithTag("photo_detail_delete_button").performClick()
            composeRule.onNodeWithTag("removal_cancel").performClick()
            assertEquals(3, photoList.size)
            composeRule.onNodeWithTag("photo_detail_delete_button").performClick()
            composeRule.onNodeWithTag("removal_confirm").performClick()
            composeRule.onAllNodesWithTag("progress_photo_detail_dialog").fetchSemanticsNodes().let {
                assertTrue("Detail dialog must dismiss cleanly after deleting photo", it.isEmpty())
            }
            assertEquals(2, photoList.size)
        } finally {
            f1.delete()
            f2.delete()
            s1.delete()
        }
    }

    // -------------------------------------------------------------------------
    // Issue 3: Progress charts coordinate alignment, Y-axis ticks & point inspection
    // -------------------------------------------------------------------------

    @Test
    fun issue63_lineGapsNeverBecomeMeasurementsOrConnectAcrossMissingDays() {
        val samples = listOf(ChartPoint("Mon", 0f), ChartPoint("Tue", 900f, recorded = false),
            ChartPoint("Wed", 8f), ChartPoint("Thu", 6f), ChartPoint("Fri", 970f, recorded = false))
        assertEquals(listOf(0..0, 2..3), app.rynpace.github.ui.progress.recordedRuns(samples))
        var unit by mutableStateOf("kg")
        composeRule.setContent {
            CoreMetricTheme {
                StrengthLineChart(samples, Color.Green, Color.Gray, peakTestTag = "gap_peak_label",
                    latestTestTag = "gap_latest_label", seriesDescription = "Load",
                    valueFormatter = { kg ->
                        app.rynpace.github.data.preferences.UnitFormatters.formatWeight(kg.toDouble(),
                            if (unit == "kg") WeightUnit.KG else WeightUnit.LB)
                    })
            }
        }
        composeRule.onNodeWithTag("gap_peak_label").assertTextContains("Peak 8 kg")
        composeRule.onNodeWithTag("gap_latest_label").assertTextContains("Latest No record")
        composeRule.onNodeWithTag("gap_selected_readout").assertTextContains("No record", substring = true)
        composeRule.onNodeWithTag("gap_point_chip_0").assertContentDescriptionContains("Mon, 0 kg")
        composeRule.onNodeWithTag("gap_point_chip_1").assertContentDescriptionContains("Tue, No record").performClick()
        composeRule.onNodeWithTag("gap_selected_readout").assertTextContains("No record", substring = true)
        composeRule.runOnIdle { unit = "lb" }
        composeRule.onNodeWithTag("gap_peak_label").assertTextContains("Peak 17.6 lb")
        composeRule.onNodeWithTag("gap_point_chip_1").assertIsSelected()
        composeRule.onNodeWithContentDescription("Peak 17.6 lb. Latest No record. Tue: No record.", substring = true).assertExists()
    }

    @Test
    fun issue63_barChartIgnoresMissingPeaksAndDescribesEmptyOrSinglePointSeries() {
        var samples by mutableStateOf(emptyList<ChartPoint>())
        composeRule.setContent {
            CoreMetricTheme {
                MetricBarChart(samples, Color.Green, Color.Gray, seriesDescription = "Energy",
                    valueFormatter = { "${it.toInt()} kcal" })
            }
        }
        composeRule.onNodeWithText("Energy · No record").assertExists()
        composeRule.runOnIdle { samples = listOf(ChartPoint("Mon", 0f)) }
        composeRule.onNodeWithContentDescription("Too few recorded values", substring = true).assertExists()
        composeRule.onNodeWithTag("bar_chart_peak_label").assertTextContains("Peak 0 kcal")
        composeRule.runOnIdle { samples = samples + ChartPoint("Tue", 1100f, recorded = false) }
        composeRule.onNodeWithTag("bar_chart_peak_label").assertTextContains("Peak 0 kcal")
        composeRule.onNodeWithTag("bar_chart_latest_label").assertTextContains("Latest No record")
        composeRule.runOnIdle { samples = listOf(ChartPoint("Wed", 0f, recorded = false)) }
        composeRule.onNodeWithTag("bar_chart_peak_label").assertTextContains("Peak No record")
    }

    @Test
    fun issue63_summarySeparatesUnrecordedDaysFromMeasuredZero() {
        composeRule.setContent {
            CoreMetricTheme {
                MetricBarChart(
                    points = listOf(ChartPoint("Mon", 0f), ChartPoint("Tue", 0f, recorded = false), ChartPoint("Wed", 3f)),
                    barColor = Color.Green, gridColor = Color.Gray, valueFormatter = { "${it.toInt()} kcal" },
                    seriesDescription = "Energy", peakTestTag = "energy_peak_label"
                )
            }
        }
        composeRule.onNodeWithContentDescription("Increasing", substring = true).assertExists()
        composeRule.onNodeWithTag("energy_point_chip_0").assertContentDescriptionContains("Mon, 0 kcal")
        composeRule.onNodeWithTag("energy_point_chip_1").assertContentDescriptionContains("Tue, No record").performClick()
        composeRule.onNodeWithContentDescription("Wed, 3 kcal").assertExists()
    }

    @Test
    fun issue3_chartCoordinateModelAlignsSingleAndMultiPointMarksAndLabels() {
        val singleLine = ChartCoordinateModel(pointCount = 1, mode = ChartGeometryMode.LINE, minValue = 60f, maxValue = 100f)
        assertEquals(0.5f, singleLine.normalizedX(0), 0.0001f)
        assertEquals(150f, singleLine.xPx(0, plotLeftPx = 50f, plotWidthPx = 200f), 0.01f)

        val multiBar = ChartCoordinateModel(pointCount = 4, mode = ChartGeometryMode.BAR, minValue = 0f, maxValue = 2000f)
        assertEquals(0.125f, multiBar.normalizedX(0), 0.0001f)
        assertEquals(0.375f, multiBar.normalizedX(1), 0.0001f)
        assertEquals(0.625f, multiBar.normalizedX(2), 0.0001f)
        assertEquals(0.875f, multiBar.normalizedX(3), 0.0001f)
        assertEquals(1, multiBar.nearestIndexForX(xPx = 10f + 200f * 0.375f, plotLeftPx = 10f, plotWidthPx = 200f))
        assertEquals(listOf(2000f, 1000f, 0f), multiBar.yAxisTicks())
    }

    @Test
    fun issue3_chartsRenderNumericalYAxisTicksAndInspectMiddleBarInMetricAndImperial() {
        var unit by mutableStateOf(WeightUnit.KG)
        val rawKgPoints = listOf(
            ChartPoint("Apr 1", 80f),
            ChartPoint("Apr 5", 85.5f),
            ChartPoint("Apr 10", 82f)
        )

        composeRule.setContent {
            val displayPoints = rawKgPoints.map {
                ChartPoint(it.label, UnitFormatters.kgToDisplay(it.value.toDouble(), unit).toFloat())
            }
            val fmt: (Float) -> String = { v -> String.format(Locale.US, "%.1f %s", v, unit.label) }
            CoreMetricTheme {
                androidx.compose.foundation.layout.Column {
                    StrengthLineChart(
                        points = displayPoints,
                        lineColor = Color.Blue,
                        gridColor = Color.Gray,
                        valueFormatter = fmt,
                        peakTestTag = "test_line_peak_label",
                        latestTestTag = "test_line_latest_label"
                    )
                    MetricBarChart(
                        points = displayPoints,
                        barColor = Color.Green,
                        gridColor = Color.Gray,
                        valueFormatter = fmt,
                        peakTestTag = "test_bar_peak_label",
                        latestTestTag = "test_bar_latest_label"
                    )
                }
            }
        }

        // Y-axis numerical ticks are rendered for both line and bar charts
        composeRule.onNodeWithTag("test_line_y_tick_0").assertIsDisplayed().assertTextContains("kg", substring = true)
        composeRule.onNodeWithTag("test_bar_y_tick_0").assertIsDisplayed().assertTextContains("kg", substring = true)

        // Inspect middle bar (index 1: Apr 5, 85.5 kg)
        composeRule.onNodeWithTag("test_bar_point_chip_1").performClick()
        composeRule.onNodeWithTag("test_bar_selected_readout")
            .assertTextContains("Apr 5", substring = true)
            .assertTextContains("85.5 kg", substring = true)

        composeRule.onNodeWithTag("test_line_point_chip_1").performClick()
        // Switch to imperial (lb) — ticks and inspected value both update consistently to lb
        unit = WeightUnit.LB
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_bar_y_tick_0").assertTextContains("lb", substring = true)
        for (prefix in listOf("test_bar", "test_line")) {
            composeRule.onNodeWithTag("${prefix}_selected_readout")
                .assertTextContains("Selected: Apr 5")
                .assertTextContains("188.5 lb")
        }
    }

    @Test
    fun axisDatesMatchTapsInBothLayoutDirections() {
        var direction by mutableStateOf(LayoutDirection.Ltr)
        val points = listOf(ChartPoint("Apr 1", 80f), ChartPoint("Apr 5", 85.5f), ChartPoint("Apr 22", 82f))
        composeRule.setContent {
            CoreMetricTheme {
                CompositionLocalProvider(LocalLayoutDirection provides direction) {
                    MetricBarChart(
                        points = points, barColor = Color.Green, gridColor = Color.Gray,
                        valueFormatter = { "$it kg" }, peakTestTag = "dates_peak_label"
                    )
                }
            }
        }
        for (layout in listOf(LayoutDirection.Ltr, LayoutDirection.Rtl)) {
            direction = layout
            composeRule.waitForIdle()
            val canvas = composeRule.onNodeWithTag("dates_canvas")
            val plot = canvas.fetchSemanticsNode().boundsInRoot
            for (point in listOf(points.first(), points.last())) {
                // The axis label is the matching text closest to the bottom of the plot.
                val label = composeRule.onAllNodesWithText(point.label, useUnmergedTree = true)
                    .fetchSemanticsNodes().minBy { kotlin.math.abs(it.boundsInRoot.top - plot.bottom) }
                val x = label.boundsInRoot.center.x - plot.left
                canvas.performTouchInput { click(Offset(x, center.y)) }
                composeRule.onNodeWithTag("dates_selected_readout")
                    .assertTextContains("Selected: ${point.label}")
                    .assertTextContains("${point.value} kg")
            }
        }
    }

    // -------------------------------------------------------------------------
    // Issue 4: Single-modal Exercise Picker -> Guide -> Back & 3D Camera Controls
    // -------------------------------------------------------------------------

    @Test
    fun issue4_exercisePickerGuideBackPreservesSearchAndFilterUnderOneModal() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        try {
            composeRule.setContent {
                CoreMetricTheme {
                    ExercisePickerModalContent(
                        customExercises = emptyList(),
                        avatarGender = AvatarGender.MALE,
                        onSelectAvatarGender = {},
                        onSelectExercise = {},
                        onCreateCustomClick = {},
                        onDismissSheet = {}
                    )
                }
            }

            // Filter picker with search query "Bench"
            composeRule.onNodeWithTag("exercise_search_input").performTextInput("Bench")
            composeRule.waitForIdle()

            // Inspect first matching exercise guide inside the SAME modal container
            composeRule.onNodeWithTag("inspect_exercise_barbell_bench_press").performClick()
            composeRule.onNodeWithTag("exercise_form_guide_content").assertIsDisplayed()
            composeRule.onAllNodesWithTag("exercise_picker_sheet_content").fetchSemanticsNodes().let {
                assertTrue("Picker should yield to guide in a single modal view", it.isEmpty())
            }

            // Navigate back from guide -> returns to picker with "Bench" search intact
            composeRule.onNodeWithTag("guide_back_to_picker_button").performClick()
            composeRule.onNodeWithTag("exercise_picker_sheet_content").assertIsDisplayed()
            composeRule.onNodeWithTag("exercise_search_input").assertTextContains("Bench")
        } finally {
            Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }
    }

    @Test
    fun issue4_3dViewportExposesExplicitCameraOrbitAndResetControls() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        try {
            composeRule.setContent {
                CoreMetricTheme {
                    Exercise3DAnimationPlayer(
                        pattern = ExerciseMotionPattern.BENCH_PRESS,
                        primaryZones = listOf(MuscleZone.CHEST),
                        secondaryZones = listOf(MuscleZone.TRICEPS)
                    )
                }
            }

        composeRule.onNodeWithTag("guide_controls").performClick()
            val initialYaw = composeRule.onNodeWithTag("exercise_3d_yaw_readout")
                .fetchSemanticsNode().config[SemanticsProperties.Text].joinToString { it.text }

            for (view in listOf("front", "side", "back", "three_quarter")) {
                composeRule.onNodeWithTag("exercise_3d_angle_$view").performClick().assertIsSelected()
            }
            composeRule.onNodeWithTag("exercise_3d_tilt_up").performClick()
            composeRule.onNodeWithTag("exercise_3d_tilt_down").performClick()
            composeRule.mainClock.autoAdvance = false
            try {
                // With a paused clock, input, recomposition and layout can require
                // different frames. Wait for the actual accessible control in each state.
                fun awaitControl(description: String) {
                    composeRule.waitUntil(5_000) {
                        composeRule.mainClock.advanceTimeByFrame()
                        composeRule.onNodeWithContentDescription(description).isDisplayed()
                    }
                }
                composeRule.onNodeWithTag("exercise_3d_play_pause").assertIsDisplayed().performClick()
                awaitControl("Pause 3D animation")
                composeRule.onNodeWithContentDescription("Pause 3D animation").performClick()
                awaitControl("Play 3D animation")
                composeRule.onNodeWithContentDescription("Play 3D animation").assertIsDisplayed()
            } finally {
                composeRule.mainClock.autoAdvance = true
            }
            composeRule.onNodeWithTag("exercise_3d_camera_controls").assertExists()
            composeRule.onNodeWithTag("exercise_3d_rotate_right").performClick()
            composeRule.waitForIdle()

            val rotatedYaw = composeRule.onNodeWithTag("exercise_3d_yaw_readout")
                .fetchSemanticsNode().config[SemanticsProperties.Text].joinToString { it.text }
            assertNotEquals("Rotate right button should change 3D camera yaw angle", initialYaw, rotatedYaw)

            composeRule.onNodeWithTag("exercise_3d_reset_camera").performClick()
            composeRule.waitForIdle()
            val resetYaw = composeRule.onNodeWithTag("exercise_3d_yaw_readout")
                .fetchSemanticsNode().config[SemanticsProperties.Text].joinToString { it.text }
            assertEquals("Reset camera button should restore default yaw angle", initialYaw, resetYaw)
        } finally {
            Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }
    }

    // -------------------------------------------------------------------------
    // Issue 5: Nutrition diary quick meal access & collapsible secondary insights
    // -------------------------------------------------------------------------

    @Test
    fun issue134_backFromDetailsKeepsResultsAndLogsSecondProductOnce() {
        val oats = ScannedFoodProduct("123456789", "Test Oats", "Demo", 40.0, 380.0, 10.0, 70.0, 5.0)
        var requests = 0
        val vm = createVm(NutritionViewModel::class.java) {
            NutritionViewModel(repository, prefsRepo, searchFoodsFetcher = {
                requests++
                Result.success(listOf(oats, oats.copy(name = "Other Oats", barcode = "987654321")))
            })
        }
        composeRule.setContent {
            CoreMetricTheme {
                NutritionScreen(viewModel = vm, prefs = UserPreferences(), onOpenSettings = {}, onShowMessage = {})
            }
        }
        composeRule.onNodeWithTag("nutrition_diary_list")
            .performScrollToNode(hasTestTag("search_foods_button"))
        composeRule.onNodeWithTag("search_foods_button").performClick()
        composeRule.onNodeWithTag("food_search_input").performTextInput("oats")
        composeRule.onNodeWithTag("food_search_input").performImeAction()
        composeRule.onNodeWithText("Test Oats").performClick()
        composeRule.onNodeWithContentDescription("Back to results").performClick()
        composeRule.onNodeWithTag("food_search_input").assertTextContains("oats")
        composeRule.onNodeWithText("Other Oats").performClick()
        composeRule.onNode(androidx.compose.ui.test.hasText("Log to ", substring = true) and
            androidx.compose.ui.test.hasClickAction()).performScrollTo().performClick()
        assertEquals(1, requests)
        assertEquals("", vm.searchQuery.value)
        composeRule.waitUntil(5000) {
            ShadowLooper.idleMainLooper()
            db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM food_logs").use { row ->
                row.moveToFirst() && row.getInt(0) > 0
            }
        }
        val persisted = kotlinx.coroutines.runBlocking { db.nutritionDao().getAllFoodLogsOnce() }
        assertEquals("Other Oats", persisted.single().name)
        assertEquals("987654321", persisted.single().barcode)
    }

    @Test
    fun issue5_nutritionDiaryExposesEveryMealAndCollapsesSecondaryInsights() {
        val nutritionVm = createVm(NutritionViewModel::class.java) {
            NutritionViewModel(repository, prefsRepo)
        }

        composeRule.setContent {
            CoreMetricTheme {
                NutritionScreen(
                    viewModel = nutritionVm,
                    prefs = UserPreferences(),
                    onOpenSettings = {},
                    onShowMessage = {}
                )
            }
        }

        // Each meal has one direct addition route, including when the meal is empty.
        listOf("breakfast", "lunch", "dinner", "snacks").forEach { slot ->
            composeRule.onNodeWithTag("nutrition_diary_list").performScrollToNode(hasTestTag("add_food_$slot"))
            composeRule.onNodeWithTag("add_food_$slot").assertExists()
        }

        // Secondary AI Vision hero & AI meal planner are collapsed by default
        composeRule.onNodeWithTag("nutrition_diary_list")
            .performScrollToNode(hasTestTag("nutrition_secondary_insights_toggle"))
        assertTrue(
            "Secondary AI Vision hero should be collapsed by default",
            composeRule.onAllNodesWithTag("pulsemind_ai_plate_hero").fetchSemanticsNodes().isEmpty()
        )

        // Expanding secondary insights makes AI Vision & AI Meal Planner discoverable
        composeRule.onNodeWithTag("nutrition_secondary_insights_toggle").performClick()
        composeRule.onNodeWithTag("nutrition_diary_list")
            .performScrollToNode(hasTestTag("pulsemind_ai_plate_hero"))
        composeRule.onNodeWithTag("pulsemind_ai_plate_hero").assertIsDisplayed()
        composeRule.onNodeWithTag("nutrition_diary_list")
            .performScrollToNode(hasTestTag("fuel_ai_plan_tomorrow_button"))
        composeRule.onNodeWithTag("fuel_ai_plan_tomorrow_button").assertIsDisplayed()
    }
}
