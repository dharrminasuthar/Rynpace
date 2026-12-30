package app.rynpace.github

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.core.app.ActivityOptionsCompat
import app.rynpace.github.data.ai.AiVaultState
import app.rynpace.github.ui.ai.rememberDictationDraft
import app.rynpace.github.ui.ai.rememberVoiceDictationLauncher
import app.rynpace.github.ui.nutrition.NutritionUiState
import app.rynpace.github.ui.progress.ChartPoint
import app.rynpace.github.ui.progress.MetricBarChart
import app.rynpace.github.ui.progress.StrengthLineChart
import app.rynpace.github.ui.rememberShellTracking
import app.rynpace.github.ui.settings.PrivacyCenter
import app.rynpace.github.ui.theme.CoreMetricTheme
import app.rynpace.github.ui.wellness.WellnessUiState
import app.rynpace.github.ui.workout.RestCompletionHost
import app.rynpace.github.ui.workout.RestTimerState
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RemainingDeviceChecksTest {
    @get:Rule val rule = createComposeRule()

    @Test fun issue63_duplicateWorkoutsKeepDistinctSpokenPositionsAfterRecreation() {
        val restore = StateRestorationTester(rule)
        var line by mutableStateOf(false)
        val data = listOf(ChartPoint("Mon", 8f, "first"), ChartPoint("Mon", 8f, "second"))
        val format: (Float) -> String = { "${it.toInt()} kg" }
        restore.setContent {
            CoreMetricTheme {
                if (line) StrengthLineChart(data, Color.Blue, Color.Gray, valueFormatter = format)
                else MetricBarChart(data, Color.Blue, Color.Gray, valueFormatter = format)
            }
        }
        for (isLine in listOf(false, true)) {
            rule.runOnIdle { line = isLine }
            val prefix = if (isLine) "strength_chart" else "bar_chart"
            fun position(i: Int) = rule.onNodeWithContentDescription("Mon, reading $i of 2, 8 kg")
            rule.onNodeWithTag("${prefix}_point_strip").performScrollToIndex(1)
            position(2).assertIsSelected()
            rule.onNodeWithTag("${prefix}_point_strip").performScrollToIndex(0)
            position(1).performClick().assertIsSelected()
            restore.emulateSavedInstanceStateRestore()
            position(1).assertIsSelected()
            rule.onNodeWithTag("${prefix}_selected_readout")
                .assertTextContains("Mon, reading 1 of 2", substring = true)
        }
    }

    @Test fun issue72_completionSurvivesSurfaceChangesAndDismissalPreservesEditorFocus() {
        val timer = MutableStateFlow(RestTimerState())
        var page by mutableStateOf("Settings")
        var draft by mutableStateOf("")
        rule.setContent {
            CoreMetricTheme {
                RestCompletionHost(timer, false, { timer.value = RestTimerState() }) {
                    Column {
                        Text(page)
                        OutlinedTextField(draft, { draft = it }, Modifier.testTag("field"))
                    }
                }
            }
        }
        val field = rule.onNodeWithTag("field")
        field.performClick().performTextInput("82.5")
        rule.runOnIdle { timer.value = RestTimerState(completed = true) }
        rule.onNodeWithTag("rest_completed").assertIsDisplayed()
        field.assertIsFocused()
        rule.runOnIdle { page = "Coach" }
        rule.onNodeWithText("Coach").assertIsDisplayed()
        rule.onAllNodesWithTag("rest_completed").assertCountEquals(1)
        rule.onNodeWithTag("rest_complete_dismiss").performClick()
        rule.onNodeWithTag("rest_completed").assertDoesNotExist()
        field.assertTextContains("82.5")
    }

    @Test fun issue82_shellIgnoresMealAndStepTicksButUpdatesForTargetsAndPermissions() {
        val food = MutableStateFlow(NutritionUiState())
        val wellness = MutableStateFlow(WellnessUiState())
        var commits = 0
        rule.setContent {
            val summary by rememberShellTracking(food, wellness)
            Text("${summary.stepGoal} / ${summary.hasConfiguredTargets} / ${summary.healthConnectGrantedCount}")
            SideEffect { commits++ }
        }
        val start = rule.runOnIdle { commits }
        repeat(10) { n ->
            rule.runOnIdle {
                val w = wellness.value
                wellness.value = w.copy(todaySteps = w.todaySteps.copy(steps = n + 1))
                food.value = food.value.copy(consumedCalories = 100 + n)
            }
            rule.waitForIdle()
        }
        rule.runOnIdle {
            assertEquals(start, commits)
            val w = wellness.value
            wellness.value = w.copy(todaySteps = w.todaySteps.copy(goalSteps = 8700), healthConnectGrantedCount = 3)
            food.value = food.value.copy(hasConfiguredTargets = true)
        }
        rule.onNodeWithText("8700 / true / 3").assertIsDisplayed()
    }

    @Test fun issue125_cancelAndRecognizerErrorKeepRestoredDraftAndManualEditing() {
        var code = -1
        var error by mutableStateOf("")
        val owner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>,
                    input: I, options: ActivityOptionsCompat?) {
                    code = requestCode
                }
            }
        }
        val restore = StateRestorationTester(rule)
        restore.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                var draft by rememberDictationDraft()
                val launch = rememberVoiceDictationLauncher("Meal", { draft = it }, { error = it })
                Column {
                    OutlinedTextField(draft, { draft = it }, Modifier.testTag("draft"))
                    Button(onClick = launch) { Text("Speak") }
                    Text(error)
                }
            }
        }
        val field = rule.onNodeWithTag("draft")
        field.performTextInput("Oats")
        rule.onNodeWithText("Speak").performClick()
        restore.emulateSavedInstanceStateRestore()
        rule.runOnIdle {
            assertTrue(owner.activityResultRegistry.dispatchResult(code, Activity.RESULT_CANCELED, Intent()))
            assertEquals("", error)
        }
        field.assertTextContains("Oats")
        rule.onNodeWithText("Speak").performClick()
        rule.runOnIdle {
            assertTrue(owner.activityResultRegistry.dispatchResult(code, Activity.RESULT_FIRST_USER, Intent()))
        }
        rule.onNodeWithText("keep typing", substring = true).assertExists()
        field.assertTextContains("Oats").performTextReplacement("Oats 80 g")
        field.assertTextContains("Oats 80 g")
    }

    @Test fun issue51_privacyDetailsExplainTransferAndRecipientsWithoutInvokingAnAction() {
        val unexpected = { error("Information-only review triggered an action") }
        rule.setContent {
            CoreMetricTheme {
                PrivacyCenter(false, 0, false, AiVaultState(), 0, { unexpected() },
                    { unexpected() }, unexpected, unexpected, clearLocal = { unexpected() })
            }
        }
        rule.onNodeWithText("How Rynpace uses your data").performScrollTo().performClick()
        for (message in listOf("Disconnecting stops future syncs", "speech service", "Open Food Facts",
            "bridge clients", "phone transfers")) {
            rule.onNodeWithText(message, substring = true).performScrollTo().assertIsDisplayed()
        }
        rule.onNodeWithText("Hide data use details").performScrollTo().performClick()
        rule.onNodeWithText("phone transfers", substring = true).assertDoesNotExist()
    }
}
