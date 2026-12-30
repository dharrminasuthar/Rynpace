package app.rynpace.github

import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextReplacement
import app.rynpace.github.data.preferences.ThemeMode
import app.rynpace.github.data.preferences.UserPreferencesRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Layer 5 (Full Application Compose UI Critical User Journey E2E Tests):
 * Launches the real MainActivity in Robolectric (SDK 36, realistic phone viewport)
 * and drives end-to-end user flows across Onboarding, Bottom Navigation, Quick Log FAB,
 * Live Workouts, Settings, and AI Hub.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-xxhdpi")
class CoreMetricComposeUiE2ETest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private fun completeOnboardingIfShown() {
        composeRule.waitUntil(timeoutMillis = 8_000) {
            composeRule.onAllNodesWithTag("choose_goal").fetchSemanticsNodes().isNotEmpty() ||
                composeRule.onAllNodesWithTag("nav_today").fetchSemanticsNodes().isNotEmpty()
        }
        if (composeRule.onAllNodesWithTag("choose_goal").fetchSemanticsNodes().isNotEmpty()) {
            composeRule.onNodeWithTag("choose_goal").performScrollTo().performClick()
            // Step 1: Goal selection + animated step dots & 25% progress bar
            composeRule.onNodeWithTag("onboarding_step_dots").assertIsDisplayed()
            composeRule.onNodeWithTag("onboarding_progress_bar").assertIsDisplayed()
            composeRule.onNodeWithTag("onboarding_progress_percent").assertTextContains("25%", substring = true)
            if (composeRule.onAllNodesWithTag("onboarding_goal_lose_fat").fetchSemanticsNodes().isNotEmpty()) {
                composeRule.onNodeWithTag("onboarding_goal_lose_fat").performScrollTo().performClick()
            }
            composeRule.onNodeWithTag("onboarding_next_button").performClick()

            // Step 2: Biometric setup (sex, weight adjustment, live calibrated blueprint, 50% progress)
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("onboarding_female_chip").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("onboarding_progress_percent").assertTextContains("50%", substring = true)
        composeRule.onNode(hasText("exact daily calories", substring = true)).assertDoesNotExist()
            composeRule.onNodeWithTag("onboarding_female_chip").performScrollTo().performClick()
            composeRule.onNodeWithTag("onboarding_weight_plus").performScrollTo().performClick()
            composeRule.onNodeWithTag("onboarding_live_blueprint_card").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("onboarding_next_button").performClick()

            // Step 3: Theme preferences & live dashboard preview (75% progress)
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("onboarding_theme_preview").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("onboarding_progress_percent").assertTextContains("75%", substring = true)
            composeRule.onNodeWithTag("onboarding_theme_preview").assertIsDisplayed()
            composeRule.onNodeWithTag("onboarding_theme_dark").performScrollTo().performClick()
            composeRule.onNodeWithTag("onboarding_next_button").performClick()

            // Step 4: Launch summary (100% progress) & enter dashboard without requiring runtime permission dialogs
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("onboarding_start_without_perms_button").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("onboarding_progress_percent").assertTextContains("100%", substring = true)
            composeRule.onNodeWithTag("onboarding_launch_summary_card").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("onboarding_start_without_perms_button").performClick()

            composeRule.waitUntil(timeoutMillis = 8_000) {
                composeRule.onAllNodesWithTag("nav_today").fetchSemanticsNodes().isNotEmpty()
            }

            // Verify DataStore persisted onboarding completion, goal, theme mode, and biometric profile
            val persisted = runBlocking {
                UserPreferencesRepository(composeRule.activity.applicationContext).preferencesFlow.first()
            }
            assertTrue(persisted.hasCompletedOnboarding)
            assertEquals("LOSE_FAT", persisted.primaryGoal)
            assertEquals(ThemeMode.DARK, persisted.themeMode)
            assertEquals("FEMALE", persisted.biometricSex)
        }
    }

    @Test
    fun cuj1_onboardingToMainTabsAndOptionalRecoveryCheckIn() {
        completeOnboardingIfShown()

        // Family remains available from Profile and can be pinned explicitly.
        composeRule.onNodeWithTag("nav_today").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_train").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_fuel").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_stats").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_family").assertDoesNotExist()
        composeRule.onNodeWithTag("wellness_list").performScrollToNode(hasTestTag("today_check_prompt"))
        composeRule.onNodeWithTag("today_check_prompt").assertIsDisplayed()
        composeRule.onNodeWithTag("subtab_recovery").performClick()
        composeRule.onNodeWithTag("readiness_verdict_card").assertIsDisplayed()
    }

    @Test
    fun cuj2_navigateAllTabsSettingsAndAiHubWithoutCrash() {
        completeOnboardingIfShown()

        // Switch to Train tab
        composeRule.onNodeWithTag("nav_train").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("start_workout_button").fetchSemanticsNodes().isNotEmpty()
        }

        fun await(tag: String) {
            composeRule.waitUntil(timeoutMillis = 15_000) {
                composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
            }
        }
        fun profile(tag: String) {
            await("settings_list")
            composeRule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag(tag))
            composeRule.onNodeWithTag(tag).performClick()
        }

        composeRule.onNodeWithTag("nav_fuel").performClick()
        await("nutrition_diary_list")
        composeRule.onNodeWithTag("nutrition_diary_list").performScrollToNode(hasTestTag("search_foods_button"))
        composeRule.onNodeWithTag("search_foods_button").performClick()
        await("scan_barcode_button")
        composeRule.onNodeWithTag("scan_barcode_button").assertIsDisplayed()
        composeRule.onNodeWithTag("manual_food_button").assertIsDisplayed()
        composeRule.onNodeWithTag("close_add_food").performClick()
        composeRule.waitUntil(10_000) { composeRule.onAllNodesWithTag("food_search_input").fetchSemanticsNodes().isEmpty() }

        composeRule.onNodeWithTag("nav_stats").performClick()
        await("stats_list")
        composeRule.waitUntil(15_000) {
            composeRule.onAllNodesWithText("Your progress").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("stats_list").performScrollToKey("explorer_OVERVIEW")
        await("stats_coverage")
        composeRule.onNodeWithTag("stats_coverage").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("stats_tab_1").performClick().assertIsSelected()
        // The navigation journey does not own a fresh workout database. Verify the
        // selected page here. StatsJourneyTest owns the empty-history assertion.
        composeRule.waitUntil(15_000) {
            composeRule.onAllNodesWithText("Your progress").fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithTag("stats_tab_1").assertIsSelected()

        composeRule.onNodeWithTag("open_settings_button").performClick()
        await("settings_search_input")
        composeRule.onNodeWithTag("settings_search_input").performTextReplacement("family")
        await("settings_search_result_family_groups")
        composeRule.onNodeWithTag("settings_search_result_family_groups").assertIsDisplayed().performClick()
        await("family_pin")
        composeRule.runOnIdle { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        await("settings_search_result_family_groups")
        composeRule.onNodeWithTag("settings_search_input").assertTextContains("family")
        composeRule.onNodeWithTag("settings_search_clear_button").performClick()
        profile("profile_family")
        await("family_pin")
        composeRule.onNodeWithTag("family_pin").performClick()
        await("nav_family")
        composeRule.onNodeWithTag("nav_family").assertIsDisplayed().assertIsSelected()
        composeRule.onNodeWithTag("open_settings_button").performClick()
        profile("profile_ai")
        composeRule.onNodeWithTag("assistant_setup").performScrollTo().performClick()
        composeRule.onNodeWithTag("assistant_handoff").performScrollTo().performClick()
        await("handoff_picker")
        composeRule.onNodeWithTag("handoff_review_CHATGPT").performScrollTo().performClick()
        await("ai_transfer_cancel")
        composeRule.onNodeWithTag("ai_transfer_send").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_transfer_cancel").assertIsDisplayed().performClick()
        composeRule.waitUntil(10_000) {
            composeRule.onAllNodesWithTag("ai_transfer_send").fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithTag("wizard_enable_bridge_button").assertDoesNotExist()
        composeRule.onNodeWithTag("ai_hub_back_button").performClick()
        await("assistant_setup")
        composeRule.onNodeWithTag("assistant_setup").performScrollTo().performClick()
        composeRule.onNodeWithTag("assistant_key").performScrollTo().performClick()
        await("ai_hub_back_button")
        composeRule.onNodeWithTag("ai_hub_back_button").performClick()
        await("assistant_setup")
        composeRule.onNodeWithTag("settings_back_button").performClick()
        profile("profile_coach")
        await("ai_hub_back_button")
        composeRule.onNodeWithTag("ai_hub_back_button").performClick()
        await("settings_back_button")
        composeRule.onNodeWithTag("settings_back_button").performClick()
    }

    @Test
    fun cuj3_globalQuickLogFabOpensSheetAndLogsWater() {
        completeOnboardingIfShown()

        // Global Quick Log FAB should be displayed when no workout is active!
        composeRule.onNodeWithTag("global_quick_log_fab").assertIsDisplayed().performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("quick_water_250").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("quick_water_250").performClick()
    }

    @Test
    fun cuj4_liveWorkoutStartAddExerciseFinishAndPostWorkoutSummary() {
        completeOnboardingIfShown()

        composeRule.onNodeWithTag("nav_train").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("start_workout_button").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("start_workout_button").performScrollTo().performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("add_exercise_button").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("add_exercise_button").performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Barbell Bench Press").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodesWithText("Barbell Bench Press").onFirst().performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("finish_workout_button").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("session_options").performClick()
        composeRule.onNodeWithTag("session_view_week").assertIsDisplayed()
        composeRule.onNodeWithTag("session_options").performClick()
        composeRule.onNodeWithTag("finish_workout_button").performClick()

        // Since sets were left unchecked, the confirmation prompt must remind the user
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("unchecked_sets_finish_dialog").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("finish_complete_all_sets_btn").performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("post_workout_done_button").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("post_workout_done_button").performClick()
    }
}
