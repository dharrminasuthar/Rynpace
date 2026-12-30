package app.rynpace.github

import kotlinx.coroutines.flow.first

import android.app.KeyguardManager
import android.content.Context
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performScrollToIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import app.rynpace.github.data.MealSlot
import app.rynpace.github.data.local.GroceryItemEntity
import app.rynpace.github.data.network.BarcodeLookupFailureReason
import app.rynpace.github.data.preferences.PinHashHelper
import app.rynpace.github.data.preferences.WaterUnit
import app.rynpace.github.ui.components.SleepWaveformBentoCard
import app.rynpace.github.ui.components.WaterDotGridBentoCard
import app.rynpace.github.ui.nutrition.BarcodeLookupState
import app.rynpace.github.ui.nutrition.BarcodeScannerDialog
import app.rynpace.github.ui.nutrition.GroceryListSheet
import app.rynpace.github.ui.settings.PrivacyLockOverlay
import app.rynpace.github.ui.theme.CoreMetricTheme
import app.rynpace.github.ui.theme.PlasmaCrimsonDeep
import app.rynpace.github.ui.theme.PlasmaCrimsonLight
import app.rynpace.github.ui.theme.PlasmaDarkContainer
import app.rynpace.github.ui.theme.PlasmaIce
import app.rynpace.github.ui.theme.PlasmaMagenta
import app.rynpace.github.ui.workout.GymTimerPanelSheetContent
import app.rynpace.github.ui.workout.RestTimerState
import app.rynpace.github.ui.workout.StopwatchState
import app.rynpace.github.widget.CoreMetricWidgetProvider
import app.rynpace.github.widget.WidgetLayoutMode
import app.rynpace.github.widget.WidgetTelemetrySnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

// Each observer must be a separate restartable composable. Local functions
// would share the parent scope and both run whenever the direct reader changes.
@androidx.compose.runtime.Composable
private fun ObserveAllTicks(timer: kotlinx.coroutines.flow.StateFlow<RestTimerState>, onCommit: () -> Unit) {
    val state by timer.collectAsStateWithLifecycle()
    val visible = state.completed
    androidx.compose.runtime.SideEffect(onCommit)
    if (visible) androidx.compose.material3.Text("Direct")
}

@androidx.compose.runtime.Composable
private fun ObserveCompletion(timer: kotlinx.coroutines.flow.StateFlow<RestTimerState>, onCommit: () -> Unit) {
    val state by app.rynpace.github.ui.workout.rememberRestCompletion(timer)
    val visible = state != null
    androidx.compose.runtime.SideEffect(onCommit)
    if (visible) androidx.compose.material3.Text("Complete")
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CoreMetricAccessibilityAndWidgetTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    // =========================================================================
    // Follow-up A: Resource & Palette Token Cleanup Verification
    // =========================================================================

    @Test
    fun resourceCleanup_preservesThemeAndActiveResources_removesUnusedAssets() {
        // Unused inter.ttf font resource must be absent
        val interFontId = context.resources.getIdentifier("inter", "font", context.packageName)
        assertEquals("Unused inter.ttf font should be removed", 0, interFontId)

        // Active typography fonts remain intact
        assertTrue(context.resources.getIdentifier("outfit", "font", context.packageName) != 0)
        assertTrue(context.resources.getIdentifier("plus_jakarta_sans", "font", context.packageName) != 0)
        assertTrue(context.resources.getIdentifier("jetbrains_mono", "font", context.packageName) != 0)

        // Unused template colors removed; theme canvas preserved
        assertEquals(0, context.resources.getIdentifier("purple_200", "color", context.packageName))
        assertEquals(0, context.resources.getIdentifier("teal_200", "color", context.packageName))
        assertEquals(
            0xFF090A0E.toInt(),
            ContextCompat.getColor(context, R.color.forged_titanium_canvas)
        )

        // Unused nav_wellness string removed; active export/share/widget strings preserved
        assertEquals(0, context.resources.getIdentifier("nav_wellness", "string", context.packageName))
        assertEquals("Export CSV", context.getString(R.string.export_csv))
        assertEquals("Share CSV", context.getString(R.string.share_csv))

        // Stitch Titanium roles, including both highlight and contrast variants
        assertEquals(0xFFFF2A81.toInt(), PlasmaMagenta.value.shr(32).toInt())
        assertEquals(0xFFC6065B.toInt(), PlasmaCrimsonLight.value.shr(32).toInt())
        assertEquals(0xFF960039.toInt(), PlasmaCrimsonDeep.value.shr(32).toInt())
        assertEquals(0xFF6BCAFA.toInt(), PlasmaIce.value.shr(32).toInt())
        assertEquals(0xFF17181F.toInt(), app.rynpace.github.ui.theme.DarkSurface.value.shr(32).toInt())
        assertEquals(0xFF090A0E.toInt(), app.rynpace.github.ui.theme.DarkCanvas.value.shr(32).toInt())
        assertEquals(0xFF3A061B.toInt(), PlasmaDarkContainer.value.shr(32).toInt())
    }

    // =========================================================================
    @Test fun issue82_timerTicksLeaveCompletionBannerAndFocusedScrolledEditorAlone() {
        val timer = kotlinx.coroutines.flow.MutableStateFlow(RestTimerState())
        var direct = 0
        var completion = 0
        var draft by mutableStateOf("")
        val list = androidx.compose.foundation.lazy.LazyListState(0, 0)
        composeRule.setContent {
            CoreMetricTheme {
                androidx.compose.foundation.layout.Column {
                    ObserveAllTicks(timer) { direct++ }
                    ObserveCompletion(timer) { completion++ }
                    androidx.compose.foundation.lazy.LazyColumn(
                        modifier = androidx.compose.ui.Modifier.testTag("live_list"), state = list
                    ) {
                        items(40, key = { it }) { index ->
                            if (index == 20) {
                                androidx.compose.material3.OutlinedTextField(draft, { draft = it },
                                    modifier = androidx.compose.ui.Modifier.testTag("live_weight"))
                            } else androidx.compose.material3.Text("Set $index")
                        }
                    }
                }
            }
        }
        composeRule.onNodeWithTag("live_list").performScrollToIndex(20)
        val editor = composeRule.onNodeWithTag("live_weight")
        editor.performClick().performTextInput("82.5")
        val before = composeRule.runOnIdle { Triple(direct, completion, list.firstVisibleItemIndex) }
        for (seconds in 10 downTo 1) {
            composeRule.runOnIdle {
                timer.value = RestTimerState(secondsLeft = seconds, totalSeconds = 10, isRunning = true)
            }
            composeRule.waitForIdle()
        }
        composeRule.runOnIdle {
            assertTrue(direct - before.first >= 10)
            assertEquals(before.second, completion)
            assertEquals(before.third, list.firstVisibleItemIndex)
            timer.value = RestTimerState(completed = true)
        }
        editor.assertIsFocused().assertTextContains("82.5")
        composeRule.runOnIdle { assertEquals(before.second + 1, completion) }
    }

    @Test fun issue72_disabledOrBrokenChannelsNeverBlockRemainingAlerts() {
        val enabled = app.rynpace.github.data.preferences.UserPreferences(
            notificationsEnabled = true, restAlertEnabled = true, voiceCuesEnabled = true, restVibrationEnabled = true
        )
        val alerts = mutableListOf<String>()
        app.rynpace.github.ui.workout.deliverTimerAlerts(enabled, { false }, { error("no vibrator") },
            { alerts += "voice" }, { alerts += "notification" })
        assertEquals(listOf("voice"), alerts)
        alerts.clear()
        app.rynpace.github.ui.workout.deliverTimerAlerts(enabled, { true }, { alerts += "vibration" },
            { error("no voice engine") }, { alerts += "notification" })
        assertEquals(listOf("vibration", "notification"), alerts)
        alerts.clear()
        app.rynpace.github.ui.workout.deliverTimerAlerts(enabled.copy(restVibrationEnabled = false,
            voiceCuesEnabled = false, restAlertEnabled = false), { alerts += "checked"; true },
            { alerts += "vibration" }, { alerts += "voice" }, { alerts += "notification" })
        assertTrue(alerts.isEmpty())
    }

    @Test fun issue72_modalOwnsAnnouncementAndClosingItKeepsSilentBannerUntilDismissed() {
        val timer = kotlinx.coroutines.flow.MutableStateFlow(RestTimerState())
        var sheet by mutableStateOf(true)
        composeRule.setContent {
            CoreMetricTheme {
                app.rynpace.github.ui.workout.RestCompletionHost(timer, sheet, { timer.value = RestTimerState() }) {}
            }
        }
        fun banner() = composeRule.onNodeWithTag("rest_completed")
        composeRule.runOnIdle { timer.value = RestTimerState(secondsLeft = 2, totalSeconds = 20, isPaused = true) }
        banner().assertDoesNotExist()
        composeRule.runOnIdle { timer.value = RestTimerState() }
        banner().assertDoesNotExist()
        composeRule.runOnIdle { timer.value = RestTimerState(completed = true, exerciseLabel = "Row") }
        banner().assertIsDisplayed().assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.LiveRegion))
        composeRule.runOnIdle { sheet = false }
        banner().assertIsDisplayed().assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.LiveRegion))
        composeRule.onNodeWithTag("rest_complete_dismiss").performClick()
        banner().assertDoesNotExist()
        composeRule.runOnIdle { timer.value = RestTimerState(completed = true) }
        banner().assertIsDisplayed().assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
    }

    @Test fun issue47_refusedResetRestoresRealReminderAndKeepsDraft(): Unit = kotlinx.coroutines.runBlocking {
        val preferences = app.rynpace.github.data.preferences.UserPreferencesRepository(context)
        val helper = app.rynpace.github.data.platform.NotificationHelper(context)
        val alarm = android.content.Intent(context, app.rynpace.github.data.platform.CoreMetricReminderReceiver::class.java)
            .setData(app.rynpace.github.data.platform.NotificationHelper.buildBuiltinAlarmUri("workout", 4101))
        fun scheduled() = android.app.PendingIntent.getBroadcast(context, 4101, alarm,
            android.app.PendingIntent.FLAG_NO_CREATE or android.app.PendingIntent.FLAG_IMMUTABLE) != null

        val before = preferences.preferencesFlow.first()
        try {
            preferences.setActiveWorkoutDraftJson("issue47-draft")
            preferences.setNotificationsEnabled(true)
            preferences.setWorkoutReminder(true, 19)
            helper.syncScheduledReminders(preferences.preferencesFlow.first())
            assertTrue(scheduled())
            val started = app.rynpace.github.ui.settings.resetWithReminders(context) {
                check(!scheduled())
                false
            }
            assertFalse(started)
            assertTrue(scheduled())
            assertEquals("issue47-draft", preferences.preferencesFlow.first().activeWorkoutDraftJson)
        } finally {
            preferences.setNotificationsEnabled(before.notificationsEnabled)
            preferences.setWorkoutReminder(before.workoutReminderEnabled, before.workoutReminderHour)
            preferences.setActiveWorkoutDraftJson(before.activeWorkoutDraftJson)
            helper.syncScheduledReminders(before)
        }
    }

    @Test fun issue47_masksWidgetContentBeforeAndroidClearsTheProcess() {
        val manager = android.appwidget.AppWidgetManager.getInstance(context)
        val host = org.robolectric.Shadows.shadowOf(manager)
        val id = host.createWidget(app.rynpace.github.widget.CoreMetricWidgetProvider::class.java, android.R.layout.simple_list_item_1)
        val widget = android.widget.RemoteViews(context.packageName, android.R.layout.simple_list_item_1)
        widget.setTextViewText(android.R.id.text1, "Private test reading")
        manager.updateAppWidget(id, widget)
        fun displayed() = host.getViewFor(id).findViewById<android.widget.TextView>(android.R.id.text1).text.toString()
        assertEquals("Private test reading", displayed())
        try {
            CoreMetricWidgetProvider.clearForLocalReset(context)
            assertEquals("Rynpace", displayed())
        } finally {
            CoreMetricWidgetProvider.resumeWidgetUpdates(context)
        }
    }

    // Follow-up B: Home Screen AppWidget Sizing, Accessibility & Fictional Preview
    // =========================================================================

    @Test
    fun widgetAdaptiveBounds_compactStandardExpanded_andFictionalPreview() {
        assertEquals(WidgetLayoutMode.COMPACT, CoreMetricWidgetProvider.resolveLayoutMode(180, 110))
        assertEquals(WidgetLayoutMode.STANDARD, CoreMetricWidgetProvider.resolveLayoutMode(280, 120))
        assertEquals(WidgetLayoutMode.EXPANDED, CoreMetricWidgetProvider.resolveLayoutMode(300, 180))

        val snapshot = WidgetTelemetrySnapshot(
            caloriesConsumed = 1840,
            calorieTarget = 2400,
            waterMl = 1750,
            waterUnit = WaterUnit.ML,
            steps = 12450,
            readinessScore = 86
        )

        // 1) Compact bounds hide steps column, shorten action labels, retain TalkBack descriptions
        val compactViews = CoreMetricWidgetProvider.buildRemoteViews(
            context = context,
            snapshot = snapshot,
            minWidthDp = 180,
            minHeightDp = 110
        )
        val compactRoot = compactViews.apply(context, FrameLayout(context))
        assertEquals(View.GONE, compactRoot.findViewById<View>(R.id.widget_steps_col).visibility)
        assertEquals(View.GONE, compactRoot.findViewById<View>(R.id.widget_readiness_badge).visibility)
        assertEquals(View.GONE, compactRoot.findViewById<View>(R.id.widget_expanded_summary).visibility)
        assertEquals("+Water", compactRoot.findViewById<Button>(R.id.widget_add_water_btn).text.toString())
        assertEquals(
            context.getString(R.string.widget_action_add_water_cd),
            compactRoot.findViewById<Button>(R.id.widget_add_water_btn).contentDescription.toString()
        )
        assertTrue(
            compactRoot.findViewById<View>(R.id.widget_calories_col).contentDescription.toString()
                .contains("1840 of 2400 kilocalories")
        )
        assertEquals("12.5k", CoreMetricWidgetProvider.formatStepsForMode(12450, WidgetLayoutMode.COMPACT))

        // 2) Standard bounds show all 3 metrics + readiness, hide expanded summary
        val standardViews = CoreMetricWidgetProvider.buildRemoteViews(
            context = context,
            snapshot = snapshot,
            minWidthDp = 280,
            minHeightDp = 120
        )
        val standardRoot = standardViews.apply(context, FrameLayout(context))
        assertEquals(View.VISIBLE, standardRoot.findViewById<View>(R.id.widget_steps_col).visibility)
        assertEquals(View.VISIBLE, standardRoot.findViewById<View>(R.id.widget_readiness_badge).visibility)
        assertEquals(View.GONE, standardRoot.findViewById<View>(R.id.widget_expanded_summary).visibility)
        assertEquals("12,450", standardRoot.findViewById<TextView>(R.id.widget_steps_value).text.toString())

        // 3) Expanded bounds reveal summary row with remaining kcal and step count
        val expandedViews = CoreMetricWidgetProvider.buildRemoteViews(
            context = context,
            snapshot = snapshot,
            minWidthDp = 300,
            minHeightDp = 180
        )
        val expandedRoot = expandedViews.apply(context, FrameLayout(context))
        val expandedSummary = expandedRoot.findViewById<TextView>(R.id.widget_expanded_summary)
        assertEquals(View.VISIBLE, expandedSummary.visibility)
        assertTrue(expandedSummary.text.toString().contains("560 kcal left"))

        // 4) Fictional widget preview layout & fallback drawable inflate cleanly with sample data
        val previewView = android.view.LayoutInflater.from(context)
            .inflate(R.layout.widget_coremetric_preview, FrameLayout(context), false)
        assertNotNull(previewView)
        assertNotNull(ContextCompat.getDrawable(context, R.drawable.widget_preview_card))
        assertEquals("1,840 / 2,400", context.getString(R.string.widget_preview_calories))
        assertEquals("Ready 86/100", context.getString(R.string.widget_preview_readiness))
    }

    @Test
    @Config(qualifiers = "mdpi", sdk = [34])
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun widgetMeasuredBounds_keepMetricsAndActionsReadable() {
        val sample = WidgetTelemetrySnapshot(
            caloriesConsumed = 1840, calorieTarget = 2400, waterMl = 1750,
            waterUnit = WaterUnit.ML, steps = 12450, readinessScore = 86
        )
        val sizes = listOf(180 to 110, 220 to 110, 250 to 110, 280 to 120, 300 to 180, 360 to 220)
        for (scale in listOf(1f, 1.5f, 2f)) {
            val config = android.content.res.Configuration(context.resources.configuration).apply {
                fontScale = scale
            }
            val ctx = context.createConfigurationContext(config)
            val longValues = sample.copy(
                caloriesConsumed = 12500, waterMl = 4500, waterUnit = WaterUnit.OZ,
                steps = 103456, readinessScore = 100
            )
            for (snapshot in listOf(sample, longValues, sample.copy(calorieTarget = null))) {
                for ((width, height) in sizes) {
                    val views = CoreMetricWidgetProvider.buildRemoteViews(ctx, snapshot, width, height)
                    val root = views.apply(ctx, FrameLayout(ctx)) as android.view.ViewGroup
                    root.measure(
                        View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
                    )
                    root.layout(0, 0, width, height)
                    val case = "${width}x$height at $scale with $snapshot"
                    val visible = mutableSetOf<Int>()
                    fun inspect(view: View) {
                        if (view.visibility != View.VISIBLE) return
                        visible.add(view.id)
                        val rect = android.graphics.Rect()
                        view.getDrawingRect(rect)
                        root.offsetDescendantRectToMyCoords(view, rect)
                        val name = ctx.resources.getResourceEntryName(view.id)
                        assertTrue("$case $name outside root: $rect", rect.left >= 0 && rect.top >= 0 &&
                            rect.right <= width && rect.bottom <= height)
                        if (view is TextView) {
                            assertTrue("$case $name empty", view.text.isNotBlank() && view.lineCount == 1)
                            assertEquals("$case $name truncated: ${view.text}", 0, view.layout.getEllipsisCount(0))
                        }
                        if (view is Button) {
                            assertTrue("$case $name target: $rect", rect.width() >= 48 && rect.height() >= 48)
                            assertFalse(view.contentDescription.isNullOrBlank())
                        }
                        if (view is android.view.ViewGroup) {
                            for (index in 0 until view.childCount) inspect(view.getChildAt(index))
                        }
                    }
                    for (index in 0 until root.childCount) inspect(root.getChildAt(index))
                    assertTrue(case, visible.containsAll(listOf(
                        R.id.widget_calories_value, R.id.widget_water_value,
                        R.id.widget_add_water_btn, R.id.widget_ai_meal_btn, R.id.widget_train_btn
                    )))
                }
            }
        }
    }

    // =========================================================================
    // Follow-up C: Gauges, Timers, Scanner & Grocery Check-off Accessibility
    // =========================================================================

    @Test
    fun waterAndSleepBentoCards_exposeUnitsAndProgressRange_withoutNestedCollisions() {
        var quickAdds = 0
        var sleepClicks = 0

        composeRule.setContent {
            CoreMetricTheme(darkTheme = true) {
                androidx.compose.foundation.layout.Column {
                    WaterDotGridBentoCard(
                        waterConsumedLabel = "1,750 mL",
                        waterGoalLabel = "2,500 mL",
                        progress = 0.70f,
                        onQuickAddWater = { quickAdds++ }
                    )
                    SleepWaveformBentoCard(
                        sleepHours = 7.5f,
                        moodLabel = "Energized",
                        onCheckInClick = { sleepClicks++ },
                        modifier = androidx.compose.ui.Modifier.testTag("sleep_bento_card")
                    )
                }
            }
        }

        composeRule.onNodeWithTag("water_dot_grid_gauge_summary")
            .assert(hasProgressBarRangeInfo(ProgressBarRangeInfo(0.70f, 0f..1f)))
            .assertContentDescriptionContains("1,750 mL", substring = true)
            .assertContentDescriptionContains("70 percent", substring = true)

        composeRule.onNodeWithTag("sleep_bento_card")
            .assertContentDescriptionContains("7h 30m", substring = true)
            .assertContentDescriptionContains("Optimal", substring = true)
            .performClick()
        assertEquals(1, sleepClicks)

        composeRule.onNodeWithTag("bento_quick_add_water_btn").performClick()
        assertEquals(1, quickAdds)
    }

    @Test
    fun gymTimerSheet_exposesRingRange_andAnnouncesTransitionsOnly() {
        var restState by mutableStateOf(RestTimerState(secondsLeft = 0, totalSeconds = 60, isRunning = false))

        composeRule.setContent {
            CoreMetricTheme(darkTheme = true) {
                GymTimerPanelSheetContent(
                    restTimer = restState,
                    stopwatch = StopwatchState(),
                    defaultRestSeconds = 60,
                    vibrationEnabled = true,
                    onStartRest = {},
                    onTogglePauseRest = {},
                    onAdjustRest = {},
                    onStopRest = {},
                    onToggleStopwatch = {},
                    onLapStopwatch = {},
                    onResetStopwatch = {},
                    onSelectStopwatchAlertInterval = {},
                    onToggleVibration = {}
                )
            }
        }

        // Initial idle ring exposes progress range & zero live announcement spam
        composeRule.onNodeWithTag("rest_timer_ring_semantics")
            .assert(hasProgressBarRangeInfo(ProgressBarRangeInfo(1f, 0f..1f)))
            .assertContentDescriptionContains("01:00", substring = true)
        composeRule.onNodeWithTag("gym_timer_live_announcement").assertDoesNotExist()

        // Start timer -> polite transition announcement fires
        restState = RestTimerState(secondsLeft = 45, totalSeconds = 60, isRunning = true, isPaused = false)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("gym_timer_live_announcement")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
            .assertContentDescriptionContains("Rest timer started", substring = true)
        composeRule.onNodeWithTag("rest_timer_ring_semantics")
            .assert(hasProgressBarRangeInfo(ProgressBarRangeInfo(0.75f, 0f..1f)))

        // Ordinary 1-second tick does NOT overwrite the discrete announcement
        restState = RestTimerState(secondsLeft = 44, totalSeconds = 60, isRunning = true, isPaused = false)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("gym_timer_live_announcement")
            .assertContentDescriptionContains("Rest timer started", substring = true)

        // Pause transition updates announcement
        restState = RestTimerState(secondsLeft = 44, totalSeconds = 60, isRunning = false, isPaused = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("gym_timer_live_announcement")
            .assertContentDescriptionContains("Rest timer paused", substring = true)

        restState = RestTimerState()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("gym_timer_live_announcement").assertDoesNotExist()
        restState = RestTimerState(secondsLeft = 10, totalSeconds = 10, isRunning = true)
        composeRule.waitForIdle()
        restState = RestTimerState(completed = true, exerciseLabel = "Bench Press")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("gym_timer_live_announcement")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
            .assertContentDescriptionContains("Rest timer complete", substring = true)
    }

    @Test
    fun barcodeScanner_announcesDiscreteLookupTransitionsOnly() {
        var state by mutableStateOf<BarcodeLookupState>(BarcodeLookupState.Idle)

        composeRule.setContent {
            CoreMetricTheme(darkTheme = true) {
                BarcodeScannerDialog(
                    initialMealSlot = MealSlot.LUNCH,
                    lookupState = state,
                    scanHistory = emptyList(),
                    onBarcodeDetected = {},
                    onSelectAlternative = {},
                    onResetLookup = {},
                    onLogScannedProduct = { _, _, _ -> },
                    onDismiss = {}
                )
            }
        }

        // Idle has no live status spam
        composeRule.onNodeWithTag("barcode_scanner_live_status").assertDoesNotExist()

        // Loading announces barcode lookup politely
        state = BarcodeLookupState.Loading("3017620422003")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("barcode_scanner_live_status")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
            .assertContentDescriptionContains("Looking up barcode 3017620422003", substring = true)

        // Error announces failure cleanly
        state = BarcodeLookupState.Error(
            barcode = "3017620422003",
            reason = BarcodeLookupFailureReason.NOT_FOUND,
            message = "No matching product found."
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("barcode_scanner_live_status")
            .assertContentDescriptionContains("Barcode lookup failed", substring = true)
    }

    @Test
    fun groceryListSheet_checkOffFiresOnceWithCheckboxRole_andDeleteIsSeparate() {
        var toggleCalls = 0
        var lastCheckedValue: Boolean? = null
        var deletedId: Long? = null
        var deletions = 0
        val sampleItems = listOf(
            GroceryItemEntity(
                id = 42L,
                name = "Rolled Oats",
                quantityLabel = "1 kg",
                aisle = "Grains & Pantry",
                checked = false
            )
        )

        composeRule.setContent {
            CoreMetricTheme(darkTheme = true) {
                GroceryListSheet(
                    items = sampleItems,
                    onAddItem = { _, _, _ -> },
                    onToggleChecked = { _, checked ->
                        toggleCalls++
                        lastCheckedValue = checked
                    },
                    onDeleteItem = { deletedId = it; deletions++ },
                    onClearChecked = {},
                    onAutoGenerate = {}
                )
            }
        }

        composeRule.onNodeWithTag("grocery_item_toggle_42")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox))
            .performClick()

        assertEquals("Checking off a grocery item must fire exactly once", 1, toggleCalls)
        assertEquals(true, lastCheckedValue)

        composeRule.onNodeWithTag("grocery_item_delete_42").performClick()
        assertEquals(0, deletions)
        composeRule.onNodeWithTag("removal_cancel").performClick()
        assertEquals(0, deletions)
        composeRule.onNodeWithTag("grocery_item_delete_42").performClick()
        composeRule.onNodeWithTag("removal_confirm").performClick()
        assertEquals(1, deletions)
        assertEquals(42L, deletedId)
        assertEquals("Deleting an item must not fire toggle", 1, toggleCalls)
    }

    // =========================================================================
    // Follow-up D: Privacy Lock Overlay Masked PIN Accessibility
    // =========================================================================

    @Test
    fun privacyLockOverlay_exposesMaskedProgressOnly_neverLeaksDigits_andAnnouncesFailure() {
        val keyguardManager = context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        Shadows.shadowOf(keyguardManager).setIsDeviceSecure(true)

        val expectedHash = PinHashHelper.hashPin("1234")
        var unlocked = false

        composeRule.setContent {
            CoreMetricTheme(darkTheme = true) {
                PrivacyLockOverlay(
                    expectedPinHash = expectedHash,
                    onUnlocked = { unlocked = true }
                )
            }
        }

        // Initial state: 0 of 4 entered
        composeRule.onNodeWithTag("privacy_pin_progress")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
            .assertContentDescriptionContains("0 of 4 digits entered", substring = true)

        // Enter 3 digits: 9, 4, 2 -> masked progress says 3 of 4 and NEVER reveals "942"
        composeRule.onNodeWithTag("pin_key_9").performScrollTo().performClick()
        composeRule.onNodeWithTag("pin_key_4").performScrollTo().performClick()
        composeRule.onNodeWithTag("pin_key_2").performScrollTo().performClick()

        val progressNode = composeRule.onNodeWithTag("privacy_pin_progress").fetchSemanticsNode()
        val progressDesc = progressNode.config[SemanticsProperties.ContentDescription].joinToString(" ")
        assertTrue("Expected 3 of 4 digits entered, got: $progressDesc", progressDesc.contains("3 of 4 digits entered"))
        assertFalse("Entered PIN digits must NEVER appear in semantics", progressDesc.contains("942"))
        assertFalse("Entered PIN digit '9' must not leak", progressDesc.contains("9"))

        // Backspace decrements to 2 of 4
        composeRule.onNodeWithTag("pin_key_backspace").performScrollTo().performClick()
        composeRule.onNodeWithTag("privacy_pin_progress")
            .assertContentDescriptionContains("2 of 4 digits entered", substring = true)

        // Clear resets to 0 of 4
        composeRule.onNodeWithTag("pin_key_clear").performScrollTo().performClick()
        composeRule.onNodeWithTag("privacy_pin_progress")
            .assertContentDescriptionContains("0 of 4 digits entered", substring = true)

        // Wrong 4-digit PIN resets progress to 0 of 4 and announces failure assertively
        composeRule.onNodeWithTag("pin_key_9").performScrollTo().performClick()
        composeRule.onNodeWithTag("pin_key_9").performScrollTo().performClick()
        composeRule.onNodeWithTag("pin_key_9").performScrollTo().performClick()
        composeRule.onNodeWithTag("pin_key_9").performScrollTo().performClick()

        assertFalse(unlocked)
        composeRule.onNodeWithTag("privacy_pin_progress")
            .assertContentDescriptionContains("0 of 4 digits entered", substring = true)
        composeRule.onNodeWithTag("privacy_lock_error_announcement")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Assertive))
            .assertContentDescriptionContains("Incorrect PIN", substring = true)
        composeRule.onNodeWithTag("privacy_lock_feedback_text").performScrollTo().assertIsDisplayed()

        // Alternate biometric/device lock unlock and PIN recovery remain accessible
        composeRule.onNodeWithTag("unlock_device_credential_btn")
            .performScrollTo()
            .assertIsDisplayed()
            .assertIsEnabled()
        composeRule.onNodeWithTag("recover_pin_device_credential_btn")
            .performScrollTo()
            .assertIsDisplayed()
            .assertIsEnabled()

        // Correct PIN unlocks cleanly
        composeRule.onNodeWithTag("pin_key_1").performScrollTo().performClick()
        composeRule.onNodeWithTag("pin_key_2").performScrollTo().performClick()
        composeRule.onNodeWithTag("pin_key_3").performScrollTo().performClick()
        composeRule.onNodeWithTag("pin_key_4").performScrollTo().performClick()
        assertTrue(unlocked)
    }
}
