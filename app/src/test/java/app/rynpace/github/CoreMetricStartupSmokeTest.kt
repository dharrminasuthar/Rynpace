package app.rynpace.github

import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.assertIsSelected
import app.rynpace.github.widget.CoreMetricWidgetProvider
import androidx.compose.ui.test.assertContentDescriptionEquals
import app.rynpace.github.data.preferences.ThemeMode
import kotlinx.coroutines.flow.first
import android.content.Intent
import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.local.CoreMetricDatabase
import app.rynpace.github.data.local.FoodLogEntity
import app.rynpace.github.data.preferences.UserPreferencesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Application startup smoke suite verifying variant identity, fresh-install onboarding routing,
 * and returning-user launch with persisted synthetic diary data without external services.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-xxhdpi")
class CoreMetricStartupSmokeTest {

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
    fun rynpace_restoresBrandAndThemeAndOpensMealSearchWithoutOpeningCamera() {
        val prefs = UserPreferencesRepository(appContext)
        runBlocking(Dispatchers.IO) {
            prefs.skipOnboarding(themeMode = ThemeMode.DARK, dynamicColorEnabled = false)
        }
        fun awaitTag(tag: String) {
            composeRule.waitUntil(20_000) {
                composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.waitForIdle()
        }
        ActivityScenario.launch(app.rynpace.github.MainActivity::class.java).use { scenario ->
            awaitTag("rynpace_brand")
            composeRule.onNodeWithTag("rynpace_brand").assertIsDisplayed().performClick()
            awaitTag("rynpace_close_brand")
            composeRule.onNodeWithTag("rynpace_close_brand").performClick()
            composeRule.onNodeWithTag("rynpace_theme_toggle").performClick()
            composeRule.waitUntil(15_000) {
                runBlocking(Dispatchers.IO) { prefs.preferencesFlow.first().themeMode } == ThemeMode.LIGHT
            }
            scenario.recreate()
            awaitTag("rynpace_theme_toggle")
            composeRule.onNodeWithTag("rynpace_theme_toggle")
                .assertContentDescriptionEquals(appContext.getString(R.string.rynpace_dark))
            composeRule.onNodeWithTag("today_quick_log_meal_button").performScrollTo().performClick()
            awaitTag("food_search_input")
            composeRule.onNodeWithTag("food_search_input").assertIsDisplayed()
            composeRule.onNodeWithTag("camera_permission_rationale_card").assertDoesNotExist()
        }
    }

    @Test
    fun applicationIdentity_matchesConfiguredPackageAndLauncherLabel() {
        assertEquals(BuildConfig.APPLICATION_ID, appContext.packageName)
        assertTrue(
            "Expected Rynpace package identity, got ${appContext.packageName}",
            appContext.packageName.startsWith("app.rynpace.github")
        )
        assertEquals("Rynpace", appContext.getString(R.string.app_name))
    }

    @Test
    fun freshInstallLaunch_rendersOnboardingAndWithholdsMainNavigation() {
        ActivityScenario.launch(app.rynpace.github.MainActivity::class.java).use {
            composeRule.waitUntil(timeoutMillis = 8_000) {
                composeRule.onAllNodesWithTag("first_WORKOUT")
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("first_MEAL").assertExists()
            composeRule.onNodeWithTag("first_CHECK_IN").assertExists()
            composeRule.onNodeWithTag("first_EXPLORE").assertExists()
            composeRule.onNodeWithTag("onboarding_next_button").assertDoesNotExist()
            composeRule.onNodeWithTag("choose_goal").performScrollTo().performClick()
            composeRule.onNodeWithTag("onboarding_step_dots").assertIsDisplayed()
            composeRule.onNodeWithTag("onboarding_progress_bar").assertIsDisplayed()
            composeRule.onNodeWithTag("onboarding_progress_percent")
                .assertTextContains("25%", substring = true)
            composeRule.onNodeWithTag("onboarding_next_button").assertIsDisplayed()
            assertTrue(
                "Main navigation should not render before onboarding completes",
                composeRule.onAllNodesWithTag("nav_today").fetchSemanticsNodes().isEmpty()
            )
        }
    }

    @Test
    fun issue141_widgetWaitsForUnlockAcrossRecreationAndCannotReplay() {
        runBlocking(Dispatchers.IO) {
            val prefs = UserPreferencesRepository(appContext)
            prefs.completeOnboarding(useImperial = false)
            prefs.setPrivacyLock(enabled = true, pinPlaintext = "4512")
        }
        fun visible(tag: String) = composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
        fun waitFor(tag: String) = composeRule.waitUntil(timeoutMillis = 30_000) { visible(tag) }
        fun unlock() {
            "4512".forEach {
                composeRule.onNodeWithTag("pin_key_$it").performScrollTo().performClick()
            }
            waitFor("nav_train")
            composeRule.waitForIdle()
        }
        val intent = Intent(appContext, app.rynpace.github.MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(CoreMetricWidgetProvider.EXTRA_WIDGET_LAUNCH_ACTION, CoreMetricWidgetProvider.LAUNCH_ACTION_TRAIN)
        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            waitFor("pin_key_4")
            assertTrue(!visible("nav_train"))
            scenario.recreate()
            waitFor("pin_key_4")
            assertTrue(!visible("nav_train"))
            unlock()
            composeRule.onNodeWithTag("nav_train").assertIsSelected()
            composeRule.onNodeWithTag("nav_today").performClick()
            composeRule.onNodeWithTag("nav_today").assertIsSelected()
            scenario.recreate()
            composeRule.waitUntil(timeoutMillis = 30_000) { visible("pin_key_4") || visible("nav_today") }
            if (visible("pin_key_4")) unlock()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("nav_today").assertIsSelected()
        }
    }

    @Test
    fun returningUserLaunch_skipsOnboardingShowsTodayAndPersistedDiaryEntry() {
        val syntheticMealName = "Smoke Test Protein Oats"
        runBlocking(Dispatchers.IO) {
            UserPreferencesRepository(appContext).completeOnboarding(useImperial = false)
            CoreMetricDatabase.getInstance(appContext).nutritionDao().insertFoodLog(
                FoodLogEntity(
                    dateKey = CoreMetricDomain.todayDateKey(),
                    mealSlot = "BREAKFAST",
                    name = syntheticMealName,
                    brand = "Synthetic Kitchen",
                    servingGrams = 100.0,
                    calories = 420.0,
                    proteinG = 32.0,
                    carbsG = 48.0,
                    fatG = 11.0
                )
            )
        }

        ActivityScenario.launch(app.rynpace.github.MainActivity::class.java).use {
            composeRule.waitUntil(timeoutMillis = 8_000) {
                composeRule.onAllNodesWithTag("nav_today")
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
            composeRule.waitForIdle()

            assertTrue(
                "Onboarding should be skipped for returning users",
                composeRule.onAllNodesWithTag("choose_goal")
                    .fetchSemanticsNodes()
                    .isEmpty()
            )
            composeRule.onNodeWithTag("nav_today").assertIsDisplayed()
            composeRule.onNodeWithTag("nav_train").assertIsDisplayed()
            composeRule.onNodeWithTag("nav_fuel").assertIsDisplayed()
            composeRule.onNodeWithTag("nav_stats").assertIsDisplayed()
            composeRule.onNodeWithTag("nav_family").assertDoesNotExist()

            // Navigate to Fuel and confirm persisted synthetic food entry is rendered
            composeRule.onNodeWithTag("nav_fuel").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodes(hasScrollAction()).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.waitForIdle()
            val diary = composeRule.onNodeWithTag("nutrition_diary_list")
            diary.performScrollToNode(androidx.compose.ui.test.hasTestTag("expand_meal_breakfast"))
            composeRule.onNodeWithTag("expand_meal_breakfast").performClick()
            diary.performScrollToNode(hasText(syntheticMealName, substring = true))
                .performScrollToNode(hasText(syntheticMealName, substring = true))
            composeRule.waitForIdle()
            composeRule.onAllNodesWithText(syntheticMealName, substring = true)
                .onFirst()
                .assertIsDisplayed()
        }
    }
}
