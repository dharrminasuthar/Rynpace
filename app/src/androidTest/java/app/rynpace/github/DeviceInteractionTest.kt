package app.rynpace.github

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Activity
import android.content.Intent
import android.graphics.Rect
import android.os.SystemClock
import android.speech.RecognizerIntent
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityWindowInfo
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.width
import androidx.core.app.ActivityOptionsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.rynpace.github.data.MealSlot
import app.rynpace.github.ui.ai.rememberVoiceDictationLauncher
import app.rynpace.github.ui.ai.speechInputIntent
import app.rynpace.github.ui.nutrition.AddManualFoodDialog
import app.rynpace.github.ui.progress.ChartPoint
import app.rynpace.github.ui.progress.MetricBarChart
import app.rynpace.github.ui.reminders.ReminderWeekdaySelectorRow
import app.rynpace.github.ui.theme.CoreMetricTheme
import app.rynpace.github.ui.workout.GymTimerPanelSheetContent
import app.rynpace.github.ui.workout.RestTimerState
import app.rynpace.github.ui.workout.StopwatchState
import java.util.Locale
import kotlin.math.roundToInt
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Disposable test device only. Use an English UI and enable the soft keyboard even with a hardware keyboard. */
@RunWith(AndroidJUnit4::class)
class DeviceInteractionTest {
    @get:Rule val compose = createComposeRule()

    @Test fun issue143_dialogActionsRemainReachableWithImeOpen() {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val previous = automation.serviceInfo
        val info = automation.serviceInfo
        info.flags = info.flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        automation.serviceInfo = info
        try {
            var selected by mutableStateOf(setOf(1))
            var dialog by mutableStateOf(false)
            var saves = 0
            compose.setContent {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                    CoreMetricTheme {
                        ReminderWeekdaySelectorRow(selected, { selected = it }, Modifier.width(240.dp))
                        if (dialog) {
                            AddManualFoodDialog(MealSlot.BREAKFAST, { dialog = false }) {
                                name, _, _, _, _, _, _, _, sodium ->
                                    assertEquals("Oats", name)
                                    assertEquals(12.0, sodium, 0.0)
                                    saves++
                            }
                        }
                    }
                }
            }
            // A reminder always needs at least one day. Test that rule first,
            // then select the other days before toggling Monday off.
            compose.onNodeWithTag("reminder_day_1").assertIsDisplayed().performClick()
            compose.runOnIdle { assertEquals(setOf(1), selected) }
            for (day in (2..7) + 1) {
                val prior = compose.runOnIdle { day in selected }
                compose.onNodeWithTag("reminder_day_$day").assertIsDisplayed().performClick()
                compose.runOnIdle { assertNotEquals(prior, day in selected) }
            }
            compose.runOnIdle { assertEquals((2..7).toSet(), selected) }
            fun keyboardBounds(): Rect? = automation.windows
                .firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
                ?.let { Rect().apply { it.getBoundsInScreen(this) } }
                ?.takeUnless { it.isEmpty }

            // A dialog has its own window. Compare the full target and IME in screen pixels.
            fun SemanticsNodeInteraction.screenBounds(): Rect {
                val node = fetchSemanticsNode()
                val position = node.positionOnScreen
                val x = position.x.roundToInt()
                val y = position.y.roundToInt()
                return Rect(x, y, x + node.size.width, y + node.size.height)
            }

            val tag = "manual_food_sodium_input"
            val viewport = compose.onNode(hasScrollAction() and hasAnyDescendant(hasTestTag(tag)))
            fun awaitResize() {
                // Window visibility alone can precede both the inset and the dialog remeasure.
                try {
                    compose.waitUntil(20_000) {
                        val ime = keyboardBounds() ?: return@waitUntil false
                        val area = viewport.screenBounds()
                        !area.isEmpty && area.bottom <= ime.top
                    }
                } catch (failure: ComposeTimeoutException) {
                    throw AssertionError(
                        "Dialog did not resize. Viewport=${viewport.screenBounds()}, IME=${keyboardBounds()}",
                        failure
                    )
                }
                compose.waitForIdle()
            }

            fun tapAboveKeyboard(target: SemanticsNodeInteraction, label: String) {
                val bounds = target.assertIsDisplayed().screenBounds()
                val ime = requireNotNull(keyboardBounds()) { "Keyboard closed before $label" }
                val area = viewport.screenBounds()
                val x = bounds.centerX()
                val y = bounds.centerY()
                val trace = "$label bounds=$bounds viewport=$area keyboard=$ime"
                android.util.Log.i("RynpaceIme", trace)
                assertTrue(trace, area.contains(x, y) && !Rect.intersects(bounds, ime))
                // A semantics click can activate a covered button. Send a single OS touch instead.
                val down = SystemClock.uptimeMillis()
                for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                    val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x.toFloat(), y.toFloat(), 0)
                    try {
                        event.source = InputDevice.SOURCE_TOUCHSCREEN
                        assertTrue(trace, automation.injectInputEvent(event, true))
                    } finally {
                        event.recycle()
                    }
                }
                compose.waitForIdle()
            }
            for (cancel in listOf(true, false)) {
                compose.runOnIdle { dialog = true }
            compose.onNodeWithTag("manual_food_details").performScrollTo().performClick()
                val name = compose.onNodeWithText("Food Name")
                name.performScrollTo().performTouchInput { click() }
                name.assertIsFocused().performTextInput("Oats")
                awaitResize()
                val sodium = compose.onNodeWithTag(tag)
                sodium.performScrollTo().assertIsDisplayed()
                val before = sodium.fetchSemanticsNode().boundsInWindow
                tapAboveKeyboard(sodium, "Sodium (mg)")
                try {
                    compose.waitUntil(10_000) {
                        compose.onAllNodes(hasTestTag(tag) and isFocused()).fetchSemanticsNodes().size == 1 &&
                            keyboardBounds() != null
                    }
                } catch (failure: androidx.compose.ui.test.ComposeTimeoutException) {
                    val bounds = automation.windows.map { window ->
                        val rect = android.graphics.Rect()
                        window.getBoundsInScreen(rect)
                        window.type to rect
                    }
                    throw AssertionError("Sodium focus or keyboard missing. Before=$before, " +
                        "after=${sodium.fetchSemanticsNode().boundsInWindow}, windows=$bounds", failure)
                }
                sodium.assertIsFocused().performTextInput("12")
                sodium.performScrollTo().assertIsDisplayed()
                awaitResize()
                val action = if (cancel) "Cancel" else "Save food note"
                tapAboveKeyboard(compose.onNodeWithText(action).performScrollTo(), action)
                compose.runOnIdle {
                    assertEquals(if (cancel) 0 else 1, saves)
                    if (cancel) assertFalse(dialog)
                }
                if (cancel) {
                    // Closing the first dialog schedules a separate platform IME hide. Let it
                    // finish before the next dialog requests a keyboard on a new window token.
                    compose.waitUntil(10_000) {
                        compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isEmpty() &&
                            keyboardBounds() == null
                    }
                }
            }
        } finally {
            automation.serviceInfo = previous
        }
    }

    @Test fun issue63_mixedReadingsExposeEachPointAndSelection() {
        compose.setContent {
            CoreMetricTheme {
                MetricBarChart(
                    listOf(ChartPoint("Mon", 0f), ChartPoint("Tue", 0f, recorded = false), ChartPoint("Wed", 3f)),
                    Color.Blue, Color.Gray, valueFormatter = { "${it.toInt()} kcal" }, seriesDescription = "Calories"
                )
            }
        }
        listOf("Mon, 0 kcal", "Tue, No record", "Wed, 3 kcal").forEachIndexed { index, label ->
            compose.onNodeWithTag("bar_chart_point_strip").performScrollToIndex(index)
            compose.onAllNodesWithContentDescription(label).assertCountEquals(1)
            compose.onNodeWithContentDescription(label).performClick().assertIsSelected()
        }
    }

    @Test fun issue63_lineChartPlatformSummaryFollowsSelectionAndUnits() {
        var unit by mutableStateOf(app.rynpace.github.data.preferences.WeightUnit.KG)
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val samples = listOf(ChartPoint("Mon", 0f), ChartPoint("Tue", 8f), ChartPoint("Wed", 500f, recorded = false))
        compose.setContent {
            CoreMetricTheme {
                app.rynpace.github.ui.progress.StrengthLineChart(
                    points = samples, lineColor = Color.Blue, gridColor = Color.Gray, seriesDescription = "Load",
                    valueFormatter = { app.rynpace.github.data.preferences.UnitFormatters.formatWeight(it.toDouble(), unit) }
                )
            }
        }
        fun assertPlatformSummary(unitText: String, selected: String) {
            fun describes(node: android.view.accessibility.AccessibilityNodeInfo?): Boolean {
                node ?: return false
                val text = node.contentDescription?.toString().orEmpty()
                if (text.startsWith("Load,") && text.contains("Peak $unitText") &&
                    text.contains("Latest No record") && text.contains(selected)) return true
                return (0 until node.childCount).any { describes(node.getChild(it)) }
            }
            compose.waitUntil(10_000) { describes(automation.rootInActiveWindow) }
        }
        assertPlatformSummary("8 kg", "Wed: No record")
        compose.onNodeWithContentDescription("Tue, 8 kg").performClick()
        assertPlatformSummary("8 kg", "Tue: 8 kg")
        compose.runOnIdle { unit = app.rynpace.github.data.preferences.WeightUnit.LB }
        assertPlatformSummary("17.6 lb", "Tue: 17.6 lb")
        compose.onNodeWithContentDescription("Tue, 17.6 lb").assertIsSelected()
        compose.onNodeWithContentDescription("Mon, 0 lb").assertExists()
    }

    @Test fun issue72_mutedTimerCancellationAndCompletion() {
        var rest by mutableStateOf(RestTimerState(secondsLeft = 4, totalSeconds = 4, isRunning = true))
        compose.setContent {
            CoreMetricTheme {
                GymTimerPanelSheetContent(
                    restTimer = rest, stopwatch = StopwatchState(), defaultRestSeconds = 60,
                    vibrationEnabled = false, onStartRest = {}, onTogglePauseRest = {}, onAdjustRest = {},
                    onStopRest = {}, onToggleStopwatch = {}, onLapStopwatch = {}, onResetStopwatch = {},
                    onSelectStopwatchAlertInterval = {}, onToggleVibration = {}
                )
            }
        }
        compose.runOnIdle { rest = rest.copy(isPaused = true, isRunning = false) }
        compose.onNodeWithTag("gym_timer_live_announcement")
            .assertContentDescriptionContains("Rest timer paused", substring = true)
        compose.runOnIdle { rest = RestTimerState() }
        compose.onNodeWithTag("gym_timer_live_announcement").assertDoesNotExist()
        compose.runOnIdle { rest = RestTimerState(secondsLeft = 1, totalSeconds = 4, isRunning = true) }
        compose.runOnIdle { rest = RestTimerState(completed = true, exerciseLabel = "Bench Press") }
        compose.onAllNodesWithTag("gym_timer_live_announcement").assertCountEquals(1)
        compose.onNodeWithTag("gym_timer_live_announcement")
            .assertContentDescriptionContains("Rest timer complete", substring = true)
    }

    @Test fun issue125_secondLocaleDictationAndMissingRecognizerKeepManualEntryAvailable() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val configuration = android.content.res.Configuration(context.resources.configuration).apply {
            setLocale(Locale.CANADA_FRENCH)
        }
        var draft by mutableStateOf("Oats 80 g")
        var error by mutableStateOf<String?>(null)
        var code = -1
        var available = false
        val owner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>,
                    input: I, options: ActivityOptionsCompat?) {
                    val intent = contract.createIntent(context, input)
                    assertEquals("fr-CA", intent.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE))
                    if (!available) throw android.content.ActivityNotFoundException()
                    code = requestCode
                }
            }
        }
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner,
                androidx.compose.ui.platform.LocalConfiguration provides configuration) {
                val launch = rememberVoiceDictationLauncher("Meal", { draft = it }, { error = it })
                Button(onClick = launch) { Text(draft) }
            }
        }
        compose.onNodeWithText("Oats 80 g").performClick()
        compose.runOnIdle {
            assertTrue(error.orEmpty().contains("typing"))
            assertEquals("Oats 80 g", draft)
            available = true
            error = null
        }
        compose.onNodeWithText("Oats 80 g").performClick()
        compose.runOnIdle {
            assertTrue(owner.activityResultRegistry.dispatchResult(code, Activity.RESULT_OK, Intent()))
        }
        compose.runOnIdle { assertTrue(error.orEmpty().contains("typing")) }
        compose.onNodeWithText("Oats 80 g").performClick()
        compose.runOnIdle {
            val data = Intent().putStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS, arrayListOf("  ", " Deux œufs "))
            assertTrue(owner.activityResultRegistry.dispatchResult(code, Activity.RESULT_OK, data))
        }
        compose.onNodeWithText("Deux œufs").assertIsDisplayed()
    }

    @Test fun issue125_languageTagAndCancelledDictationLeaveDraftIntact() {
        val prompt = "Add a meal"
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val french = speechInputIntent(prompt, Locale.CANADA_FRENCH)
        assertEquals("fr-CA", french.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE))
        var requestCodeSeen: Int? = null
        var draft by mutableStateOf("Oats 80 g")
        val owner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>,
                    input: I, options: ActivityOptionsCompat?) {
                    val intent = contract.createIntent(context, input)
                    assertEquals(RecognizerIntent.ACTION_RECOGNIZE_SPEECH, intent.action)
                    assertEquals(Locale.getDefault().toLanguageTag(), intent.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE))
                    requestCodeSeen = requestCode
                }
            }
        }
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                val launch = rememberVoiceDictationLauncher(prompt, { draft = it })
                Button(onClick = launch) { Text(draft) }
            }
        }
        compose.onNodeWithText(draft).performClick()
        compose.runOnIdle {
            assertTrue(owner.activityResultRegistry.dispatchResult(requireNotNull(requestCodeSeen), Activity.RESULT_CANCELED, Intent()))
        }
        compose.onNodeWithText("Oats 80 g").assertIsDisplayed()
    }
}
