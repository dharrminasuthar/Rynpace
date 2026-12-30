package app.rynpace.github

import android.content.Context
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.text.TextRange
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.local.CoreMetricDatabase
import app.rynpace.github.data.preferences.ThemeMode
import app.rynpace.github.data.preferences.UserPreferencesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w411dp-h1040dp-mdpi")
class RynpaceBatchOneJourneyTest {
    @get:Rule val ui = createEmptyComposeRule()

    private fun tap(tag: String) {
        ui.waitUntil(20_000) { ui.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
        val node = ui.onNodeWithTag(tag)
        if (tag.startsWith("quick_log_")) node.performScrollTo()
        node.performClick()
        ui.waitForIdle()
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun activeSetSurvivesWaterAndResumeFromEveryDestination() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = UserPreferencesRepository(context)
        val db = CoreMetricDatabase.getInstance(context)
        runBlocking(Dispatchers.IO) {
            db.clearAllTables()
            prefs.setActiveWorkoutDraftJson("")
            prefs.skipOnboarding(themeMode = ThemeMode.DARK, dynamicColorEnabled = false)
            prefs.setShowFamilyTab(false)
        }
        ActivityScenario.launch(app.rynpace.github.MainActivity::class.java).use {
            tap("global_quick_log_fab")
            tap("quick_log_workout_btn")
            tap("add_exercise_button")
            ui.waitUntil(20_000) { ui.onAllNodesWithTag("exercise_search_input").fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithTag("exercise_search_input").performTextInput("Barbell Bench Press")
            ui.waitUntil(20_000) { ui.onAllNodesWithContentDescription("Add Barbell Bench Press").fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithContentDescription("Add Barbell Bench Press").performClick()
            val input = SemanticsMatcher("weight input") {
                it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("set_weight_input_") == true
            }
            ui.waitUntil(20_000) { ui.onAllNodes(input).fetchSemanticsNodes().isNotEmpty() }
            val field = ui.onAllNodes(input).onFirst()
            field.performScrollTo().performTextReplacement("42.5")
            field.performTextInputSelection(TextRange(2))
            ui.waitForIdle()
            tap("global_quick_log_fab")
            tap("quick_water_250")
            listOf("today", "fuel", "stats", "train").forEach { tab ->
                tap("nav_$tab")
                tap("global_quick_log_fab")
                tap("quick_log_workout_btn")
                ui.waitUntil(20_000) { ui.onAllNodes(input).fetchSemanticsNodes().isNotEmpty() }
                val node = ui.onAllNodes(input).onFirst().fetchSemanticsNode()
                assertEquals("42.5", node.config[SemanticsProperties.EditableText].text)
                assertEquals(TextRange(2), node.config[SemanticsProperties.TextSelectionRange])
            }
            val water = runBlocking(Dispatchers.IO) {
                db.nutritionDao().observeHydrationByDate(CoreMetricDomain.todayDateKey()).first()
            }
            assertEquals(250, water.single().amountMl)
        }
    }
}
