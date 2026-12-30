package app.rynpace.github

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.rynpace.github.data.local.CoreMetricDatabase
import app.rynpace.github.data.preferences.UserPreferencesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.assertTrue
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** JVM only. The fixture resets the synthetic Robolectric database before and after each run. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-mdpi")
class DraftRotationQa {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var appContext: Context

    @Before
    fun setUp() {
        appContext = ApplicationProvider.getApplicationContext()
        resetLocalState()
    }

    @After
    fun tearDown() {
        resetLocalState()
    }

    private fun resetLocalState() {
        runBlocking(Dispatchers.IO) {
            val prefsRepo = UserPreferencesRepository(appContext)
            prefsRepo.setPrivacyLock(enabled = false, pinPlaintext = null)
            prefsRepo.restoreFromBackupJson(
                JSONObject().apply {
                    put("hasCompletedOnboarding", false)
                }
            )
            CoreMetricDatabase.getInstance(appContext).clearAllTables()
        }
    }


    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun pendingRecipeSurvivesActivityRecreation() {
        val prefs = UserPreferencesRepository(appContext)

        runBlocking(Dispatchers.IO) {
            prefs.completeOnboarding(useImperial=false)
        }
        ActivityScenario.launch(app.rynpace.github.MainActivity::class.java).use { scenario ->
            composeRule.waitUntil(45000) { composeRule.onAllNodesWithTag("nav_today").fetchSemanticsNodes().isNotEmpty() }
            fun waitTag(tag:String) {
                composeRule.waitUntil(24000) { composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
            }
            fun tap(tag:String) {
                waitTag(tag)
                val node = composeRule.onNodeWithTag(tag)
                node.performClick()
                composeRule.waitForIdle()
            }

            tap("nav_fuel")
            tap("fuel_tab_2")
            composeRule.onNodeWithTag("paste_recipe").performScrollTo().performClick()
            composeRule.onNodeWithTag("paste_ingredients").performTextInput("100 g oats\nsalt to taste")
            composeRule.onNodeWithText("Review lines").performClick()

            fun enter(label: String, value: String) {
                composeRule.onNodeWithText(label).performScrollTo().performTextReplacement(value)
            }
            composeRule.onNodeWithText("Save recipe").assertIsNotEnabled()
            composeRule.onAllNodesWithText("Quantity, unit and name")[1].performScrollTo().performTextReplacement("100 ml water")
            enter("Recipe name", "Kitchen sample")
            enter("Servings (1–24)", "2")

            composeRule.onNodeWithText("Kitchen sample").assertExists()
            println("ROTATE review entered")
            scenario.recreate()
            composeRule.waitUntil(20000) { composeRule.onAllNodesWithTag("nav_today").fetchSemanticsNodes().isNotEmpty() }
            composeRule.waitForIdle()
            val names=listOf("Kitchen sample", "Review ingredients", "100 ml water", "Paste ingredients")
            val count=names.associateWith { composeRule.onAllNodesWithText(it).fetchSemanticsNodes().size }
            println("ROTATE after recreation "+count)
            assertTrue("Draft should survive recreation: "+count,count.getValue("Kitchen sample")==1 && count.getValue("100 ml water")==1)
        }
    }
}
