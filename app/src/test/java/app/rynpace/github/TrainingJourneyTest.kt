package app.rynpace.github

import android.content.Context
import android.provider.Settings
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.local.CoreMetricDatabase
import app.rynpace.github.data.preferences.ThemeMode
import app.rynpace.github.data.preferences.UserPreferencesRepository
import app.rynpace.github.ui.workout.WeeklySplitScheduleCodec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-mdpi")
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class TrainingJourneyTest {
    @get:Rule val ui = createEmptyComposeRule()

    private fun tap(tag: String) {
        ui.waitUntil(15_000) { ui.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag(tag).performClick()
        ui.waitForIdle()
    }

    private fun first(prefix: String): SemanticsNodeInteraction {
        val match = SemanticsMatcher(prefix) {
            it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith(prefix) == true
        }
        ui.waitUntil(15_000) { ui.onAllNodes(match).fetchSemanticsNodes().isNotEmpty() }
        return ui.onAllNodes(match).onFirst()
    }

    @Test fun guideFromLibraryAndLiveSetKeepsPartialInputAndSwapPreviewIsNonDestructive() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = UserPreferencesRepository(context)
        val key = WeeklySplitScheduleCodec.todayDayKey()
        val routine = CoreMetricDomain.builtInRoutines.first()
        val scale = Settings.Global.ANIMATOR_DURATION_SCALE
        val initial = Settings.Global.getFloat(context.contentResolver, scale, 1f)
        runBlocking(Dispatchers.IO) {
            CoreMetricDatabase.getInstance(context).clearAllTables()
            prefs.setActiveWorkoutDraftJson("")
            prefs.completeOnboarding(useImperial = false)
            prefs.setThemeMode(ThemeMode.DARK)
            prefs.setProfileConfigured(true)
            prefs.setShowFamilyTab(false)
            prefs.setWeeklySplitScheduleJson(JSONObject().put(key, routine.name).toString())
        }
        Settings.Global.putFloat(context.contentResolver, scale, 0f)
        try {
            ActivityScenario.launch(app.rynpace.github.MainActivity::class.java).use {
                tap("nav_train")
                tap("training_tab_2")
                ui.onNodeWithTag("train_library_search").performTextInput("Barbell Bench Press")
                tap("exercise_guide_barbell_bench_press")
                ui.onNodeWithTag("exercise_3d_viewport").assertExists()
                tap("close_exercise_guide_button")
                ui.onNodeWithTag("train_library_search").assertTextContains("Barbell Bench Press")
                tap("training_tab_0")
                tap("train_view_session")
                ui.onNodeWithTag("start_today_split_button").performScrollTo().performClick()
                first("set_weight_input_").performScrollTo().performTextReplacement("42.")
                first("active_guide_").performScrollTo().performClick()
                ui.onNodeWithTag("guide_controls").performScrollTo().performClick()
                ui.onNodeWithTag("exercise_3d_rotate_right").performScrollTo().performClick()
                tap("close_exercise_guide_button")
                first("set_weight_input_").assertTextContains("42.")
                first("swap_").performScrollTo().performClick()
                tap("replace_Incline Dumbbell Press")
                ui.onNodeWithTag("swap_guide").performScrollTo().performClick()
                ui.onNodeWithTag("exercise_3d_viewport").assertExists()
                tap("guide_back_to_picker_button")
                ui.onNodeWithTag("confirm_swap").assertExists()
                first("set_weight_input_").assertTextContains("42.")
            }
        } finally {
            Settings.Global.putFloat(context.contentResolver, scale, initial)
            runBlocking(Dispatchers.IO) {
                prefs.setActiveWorkoutDraftJson("")
                prefs.setWeeklySplitScheduleJson("")
            }
        }
    }
}
