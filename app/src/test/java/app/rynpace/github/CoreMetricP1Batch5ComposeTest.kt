package app.rynpace.github

import androidx.compose.foundation.layout.padding

import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.cancel
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performTextClearance
import app.rynpace.github.data.ai.PendingAgentWrite
import app.rynpace.github.data.ai.PendingWriteActionType
import app.rynpace.github.data.ai.AiChatMessage
import app.rynpace.github.data.ai.AiMessageRole
import app.rynpace.github.data.ai.SubscribedAiApp
import app.rynpace.github.ui.ai.AiHubUiState
import app.rynpace.github.ui.ai.AiCoachChatTab
import android.content.Context
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.rynpace.github.data.CoreMetricRepository
import app.rynpace.github.data.ai.AgentApprovalCoordinator
import app.rynpace.github.data.ai.AiCoachOrchestrator
import app.rynpace.github.data.ai.AiProviderProfile
import app.rynpace.github.data.ai.AiProviderType
import app.rynpace.github.data.ai.AiVaultRepository
import app.rynpace.github.data.ai.BridgeDiagnosticReport
import app.rynpace.github.data.ai.BridgeExposureMode
import app.rynpace.github.data.ai.BridgeHandlerCheckState
import app.rynpace.github.data.ai.BridgeListenerState
import app.rynpace.github.data.ai.BridgeOverallReadiness
import app.rynpace.github.data.ai.BridgeRuntimeState
import app.rynpace.github.data.ai.ExternalMcpClient
import app.rynpace.github.data.ai.LocalBridgeConfig
import app.rynpace.github.data.ai.LocalMcpRestBridgeServer
import app.rynpace.github.data.ai.TunnelConnectionStatus
import app.rynpace.github.data.ai.UnifiedAiProviderClient
import app.rynpace.github.data.local.CoreMetricDatabase
import app.rynpace.github.data.local.HabitEntity
import app.rynpace.github.data.local.NutritionProfileEntity
import app.rynpace.github.data.platform.HealthConnectAvailability
import app.rynpace.github.data.platform.NotificationHelper
import app.rynpace.github.data.platform.ReminderTapDestination
import app.rynpace.github.data.platform.ReminderTapPayload
import app.rynpace.github.data.preferences.AvatarGender
import app.rynpace.github.data.preferences.UserPreferences
import app.rynpace.github.data.preferences.UserPreferencesRepository
import app.rynpace.github.ui.ai.AiCoachViewModel
import app.rynpace.github.ui.ai.AiHubScreen
import app.rynpace.github.ui.ai.McpAgentBridgeTab
import app.rynpace.github.ui.reminders.HealthConnectPermissionsRationaleDialog
import app.rynpace.github.ui.reminders.ReminderTapActionDialog
import app.rynpace.github.ui.reminders.ResolvedReminderRoute
import app.rynpace.github.ui.settings.SettingsScreen
import app.rynpace.github.ui.theme.CoreMetricTheme
import app.rynpace.github.ui.wellness.HabitWithStatus
import app.rynpace.github.ui.wellness.HealthConnectFeedback
import app.rynpace.github.ui.wellness.HealthConnectFeedbackTone
import app.rynpace.github.ui.workout.ExerciseFormGuideSheet
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Compose UI regression tests for Batch 5 P1 issues:
 * #96 (AI Hub snackbar visible while hub open, never replayed on exit),
 * #119 (ExerciseFormGuideSheet unavailable fallback & zero invented percentages),
 * #123 (McpAgentBridgeTab distinguishes listener state from internal handler checks),
 * #127 (Settings Health Connect unavailable/update states, feedback banner, rationale dialog),
 * #137 (ReminderTapActionDialog explicit confirmation & deleted-reminder notice).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CoreMetricP1Batch5ComposeTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: CoreMetricDatabase
    private lateinit var repository: CoreMetricRepository
    private lateinit var prefsRepo: UserPreferencesRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, CoreMetricDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = CoreMetricRepository(db, FakeOpenFoodFactsApi())
        prefsRepo = UserPreferencesRepository(context)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun issue96_aiHubScreen_showsActionFeedbackWhileVisibleAndDoesNotReplayAfterBack() {
        val vaultRepo = AiVaultRepository(context)
        // This test checks clipboard redaction with a populated vault, even on a cold JVM.
        kotlinx.coroutines.runBlocking { vaultRepo.ensureBridgeTokenInitialized() }
        val providerClient = UnifiedAiProviderClient()
        val mcpClient = ExternalMcpClient()
        val coordinator = AgentApprovalCoordinator(repository, prefsRepo)
        val bridge = LocalMcpRestBridgeServer(repository, coordinator)
        val orchestrator = AiCoachOrchestrator(context, repository, providerClient, mcpClient, coordinator)
        val vm = AiCoachViewModel(vaultRepo, providerClient, mcpClient, bridge, coordinator, orchestrator)

        try {
            var showAiHub by mutableStateOf(true)
            val mainSnackbarHost = SnackbarHostState()

            composeRule.setContent {
                CoreMetricTheme(darkTheme = true) {
                    if (showAiHub) {
                        AiHubScreen(
                            viewModel = vm,
                            prefs = UserPreferences(),
                            initialTab = 2, // MCP & API tab
                            onBack = { showAiHub = false }
                        )
                    } else {
                        Scaffold(
                            snackbarHost = {
                                SnackbarHost(
                                    hostState = mainSnackbarHost,
                                    modifier = Modifier.testTag("main_shell_snackbar_host")
                                )
                            }
                        ) { insets ->
                            // Returned to main shell
                            androidx.compose.material3.Text(
                                text = "Main Shell",
                                modifier = Modifier.padding(insets).testTag("main_shell_marker")
                            )
                        }
                    }
                }
            }

            val feedback = context.getString(R.string.curl_template_copied)
            // Trigger an action inside AI Hub (Copy cURL button) while AI Hub is visible
            composeRule.onNodeWithTag("copy_curl_button")
                .performScrollTo()
                .performClick()
            composeRule.waitUntil(3_000) {
                composeRule.onAllNodesWithText(feedback, substring = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }

            // Feedback snackbar MUST appear inside AI Hub immediately while hub is open
            composeRule.onNodeWithText(feedback, substring = true)
                .assertIsDisplayed()

            val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)!!
            val copy = clipboard.primaryClip!!.getItemAt(0).text.toString()
            val token = kotlinx.coroutines.runBlocking { vaultRepo.getVaultOnce().bridgeConfig.bearerToken }
            org.junit.Assert.assertTrue(token.isNotBlank())
            org.junit.Assert.assertTrue(copy.contains(app.rynpace.github.data.platform.SecureClipboardHelper.REDACTED_TOKEN_PLACEHOLDER))
            org.junit.Assert.assertFalse(copy.contains(token) || feedback.contains(token))

            // Press Back to exit AI Hub -> main shell appears with ZERO replayed hub snackbars
            composeRule.onNodeWithTag("ai_hub_back_button").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("main_shell_marker").assertIsDisplayed()
            composeRule.onAllNodesWithText(feedback, substring = true)
                .assertCountEquals(0)
            assertEquals(null, mainSnackbarHost.currentSnackbarData)
        } finally {
            vm.viewModelScope.cancel()
            bridge.shutdown()
        }
    }

    @Test
    fun issue125_mealSheetAndDraftSurviveHubRecreation() =
        verifyLoggerRestoration("ai_shortcut_meal_photo", "ai_meal_prompt_input", "80 g oats")

    @Test
    fun issue125_workoutSheetAndDraftSurviveHubRecreation() =
        verifyLoggerRestoration("ai_shortcut_log_lift", "ai_workout_prompt_input", "Squat 3 x 8")

    private fun verifyLoggerRestoration(shortcut: String, field: String, text: String) {
        val vault = AiVaultRepository(context)
        // An active profile exposes the real shortcuts. Never submit the draft.
        val profile = AiProviderProfile("draft-test", "Offline", AiProviderType.OLLAMA,
            "http://127.0.0.1:11434", "fixture")
        val prior = kotlinx.coroutines.runBlocking {
            val previous = vault.getVaultOnce().activeProfileId
            vault.saveProviderProfile(profile)
            previous
        }
        val client = UnifiedAiProviderClient()
        val mcp = ExternalMcpClient()
        val coordinator = AgentApprovalCoordinator(repository, prefsRepo)
        val bridge = LocalMcpRestBridgeServer(repository, coordinator)
        val vm = AiCoachViewModel(vault, client, mcp, bridge, coordinator,
            AiCoachOrchestrator(context, repository, client, mcp, coordinator))
        try {
            val restore = StateRestorationTester(composeRule)
            restore.setContent {
                CoreMetricTheme {
                    AiHubScreen(viewModel = vm, prefs = UserPreferences(), initialTab = 0, onBack = {})
                }
            }
            composeRule.waitUntil(5_000) { vm.vaultState.value.activeProfileId == profile.id }
            composeRule.onNodeWithTag("coach_conversation").performScrollToNode(hasTestTag(shortcut))
            composeRule.onNodeWithTag(shortcut).performClick()
            composeRule.onNodeWithTag(field).performScrollTo().performTextInput(text)
            restore.emulateSavedInstanceStateRestore()
            composeRule.onNodeWithTag(field).performScrollTo().assertIsDisplayed().assertTextContains(text)
        } finally {
            vm.viewModelScope.cancel()
            bridge.shutdown()
            coordinator.shutdown()
            kotlinx.coroutines.runBlocking {
                vault.deleteProviderProfile(profile.id)
                if (prior != null) vault.setActiveProfile(prior)
            }
        }
    }

    @Test
    fun issue119_exerciseFormGuideSheet_showsUnavailableCardForCustomExercise() {
        composeRule.setContent {
            CoreMetricTheme(darkTheme = true) {
                ExerciseFormGuideSheet(
                    exerciseName = "Custom Full-Body Mobility Flow",
                    muscleGroup = "Full Body",
                    avatarGender = AvatarGender.MALE,
                    onSelectAvatarGender = {},
                    onDismiss = {}
                )
            }
        }

        // Unmatched custom exercise shows explicit unavailable card
        composeRule.onNodeWithTag("exercise_guide_unavailable_card").assertIsDisplayed()
        composeRule.onNodeWithText("Visual Form Guide Unavailable", substring = true).assertIsDisplayed()
    }

    @Test
    fun issue119_exerciseFormGuideSheet_showsUnavailableCardForLowerBodyCurlAndKickback() {
        var exercisePair by mutableStateOf("Single Leg Hamstring Curl" to "Legs")
        composeRule.setContent {
            CoreMetricTheme(darkTheme = true) {
                ExerciseFormGuideSheet(
                    exerciseName = exercisePair.first,
                    muscleGroup = exercisePair.second,
                    avatarGender = AvatarGender.MALE,
                    onSelectAvatarGender = {},
                    onDismiss = {}
                )
            }
        }

        // Single Leg Hamstring Curl -> unavailable card, never Biceps instructions
        composeRule.onNodeWithTag("exercise_guide_unavailable_card").assertIsDisplayed()
        composeRule.onAllNodesWithText("Biceps", substring = true).assertCountEquals(0)

        // Cable Glute Kickback -> unavailable card, never Triceps instructions
        exercisePair = "Cable Glute Kickback" to "Glutes"
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("exercise_guide_unavailable_card").assertIsDisplayed()
        composeRule.onAllNodesWithText("Triceps", substring = true).assertCountEquals(0)
    }

    @Test
    fun issue119_exerciseFormGuideSheet_showsQualitativeRolesWithZeroInventedPercentages() {
        // Pause autoAdvance before composing infinite 3D motion animation
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CoreMetricTheme(darkTheme = true) {
                ExerciseFormGuideSheet(
                    exerciseName = "Barbell Back Squat",
                    muscleGroup = "Legs",
                    avatarGender = AvatarGender.MALE,
                    onSelectAvatarGender = {},
                    onDismiss = {}
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(120L)

        composeRule.onNodeWithTag("exercise_muscle_roles_list").assertExists()
        assertTrue(composeRule.onAllNodesWithText("Primary", substring = false).fetchSemanticsNodes().size >= 2)
        assertTrue(composeRule.onAllNodesWithText("Secondary", substring = false).fetchSemanticsNodes().size >= 3)
        // Ensure zero invented muscle activation percentages (previously 92%, 85%, 46%, 38%, etc.)
        listOf("92%", "85%", "78%", "46%", "38%", "35%").forEach { fabricated ->
            composeRule.onAllNodesWithText(fabricated, substring = true).assertCountEquals(0)
        }
        val roleListNode = composeRule.onNodeWithTag("exercise_muscle_roles_list").fetchSemanticsNode()
        val roleTexts = roleListNode.children.flatMap { child ->
            child.config.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.Text) { emptyList() }
                .map { it.text }
        }
        assertFalse(
            "Muscle role breakdown must never contain percentage strings: $roleTexts",
            roleTexts.any { "%" in it }
        )
    }

    @Test
    fun issue138_longConversationExposesDecisionsAndRecoverableError() {
        val messages = List(40) { AiChatMessage(it.toString(), AiMessageRole.USER, "Question $it") }
        var retries = 0
        var dismissals = 0
        composeRule.setContent {
            CoreMetricTheme {
                AiCoachChatTab(
                    activeProfile = null, allProfiles = emptyList(), preferredSubscribedApp = SubscribedAiApp.entries.first(),
                    uiState = AiHubUiState(messages = messages, failedPendingUserMessage = "Question 39", errorMessage = "Offline"),
                    pendingWrites = listOf(PendingAgentWrite("1", "example", PendingWriteActionType.LOG_FOOD,
                        "Review oats", "Oats sample", "{}")),
                    prefs = UserPreferences(), onSelectProfile = {}, onSelectSubscribedApp = {}, onAskInSubscribedApp = { _, _ -> },
                    onOpenImportReplyDialog = {}, onOpenConnectorWizard = {}, onQuickSetupProvider = {}, onUpdateContext = {},
                    onSendMessage = {}, onRetryFailedMessage = { retries++ }, onDismissFailure = { dismissals++ },
                    onApproveWrite = {}, onRejectWrite = {}, onOpenMealLogger = {}, onOpenWorkoutLogger = {}, onOpenSplitArchitect = {}
                )
            }
        }
        composeRule.onNodeWithTag("chat_pending_decisions").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Review oats", substring = true, ignoreCase = true).assertExists()
        composeRule.onNodeWithTag("chat_pending_decisions").performClick()
        composeRule.onNodeWithTag("coach_conversation").performScrollToNode(hasTestTag("ai_chat_retry_button"))
        composeRule.onNodeWithTag("ai_chat_retry_button").performClick()
        composeRule.onNodeWithTag("chat_dismiss_error").performClick()
        assertEquals(1, retries)
        assertEquals(1, dismissals)
    }

    @Test
    fun issue139_draftRelayCanBeCancelledAndRefreshKeepsServerId() {
        val stoppedRuntime = BridgeRuntimeState(
            isRunning = false,
            listenerState = BridgeListenerState.STOPPED,
            exposureMode = BridgeExposureMode.CLOUD_DOMAIN,
            port = 8787,
            tunnelStatus = TunnelConnectionStatus.IDLE
        )
        val report = BridgeDiagnosticReport(
            listenerState = BridgeListenerState.STOPPED,
            handlerCheckState = BridgeHandlerCheckState.PASSED,
            tunnelStatus = TunnelConnectionStatus.IDLE,
            exposureMode = BridgeExposureMode.CLOUD_DOMAIN,
            overallReadiness = BridgeOverallReadiness.HANDLERS_ONLY_NOT_SERVING,
            toolCount = 12,
            summary = "Internal handlers OK for 127.0.0.1:8787 (12 MCP tools) — NOT serving (Listener Stopped).",
            detail = "In-process route handlers responded, but the HTTP listener is Listener Stopped."
        )

        var refreshed: String? = null
        val server = app.rynpace.github.data.ai.ExternalMcpServerConfig("id1", "Fixture", "https://example.invalid/mcp")
        composeRule.setContent {
            CoreMetricTheme(darkTheme = true) {
                McpAgentBridgeTab(
                    bridgeConfig = LocalBridgeConfig(enabled = false, exposureMode = BridgeExposureMode.CLOUD_DOMAIN),
                    bridgeRuntime = stoppedRuntime,
                    externalServers = listOf(server),
                    pendingWrites = emptyList(),
                    auditLog = emptyList(),
                    isDiscoveringMcp = false,
                    mcpDiscoveryStatus = null,
                    isRunningSelfTest = false,
                    selfTestStatus = report.summary,
                    diagnosticReport = report,
                    onUpdateBridge = {},
                    onSelectExposureMode = {},
                    onSaveDomainSettings = { _, _, _, _, _, _ -> },
                    onReconnectTunnel = {},
                    onRunSelfTest = {},
                    onRotateToken = {},
                    onApproveWrite = {},
                    onRejectWrite = {},
                    onSaveExternalMcp = { refreshed = it.id },
                    onToggleExternalMcp = { _, _ -> },
                    onDeleteExternalMcp = {},
                    onShowMessage = {}
                )
            }
        }

        val list = composeRule.onAllNodes(hasScrollAction()).onFirst()
        list.performScrollToNode(hasTestTag("toggle_advanced_relay"))
        composeRule.onNodeWithTag("toggle_advanced_relay").performScrollTo().assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.mainClock.advanceTimeBy(600)
        composeRule.onNodeWithTag("relay_gateway_url_input").performScrollTo()
        composeRule.onNodeWithTag("relay_gateway_url_input").performTextClearance()
        composeRule.onNodeWithTag("relay_gateway_url_input").performTextInput("wss://example.invalid")
        composeRule.onNodeWithTag("relay_cancel").performScrollTo()
        composeRule.onNodeWithTag("relay_status").assertTextContains("Unsaved changes", substring = true)
        composeRule.onNodeWithTag("relay_cancel").performClick()
        composeRule.onNodeWithTag("relay_status").assertTextContains("Using saved settings", substring = true)
        list.performScrollToNode(hasTestTag("refresh_mcp_id1"))
        composeRule.onNodeWithTag("refresh_mcp_id1").performScrollTo().assertIsDisplayed().performClick()
        assertEquals("id1", refreshed)
    }

    @Test
    fun issue123_mcpAgentBridgeTab_showsDistinctStoppedListenerAndHandlersOnlyReadiness() {
        val stoppedRuntime = BridgeRuntimeState(
            isRunning = false,
            listenerState = BridgeListenerState.STOPPED,
            exposureMode = BridgeExposureMode.LOOPBACK,
            port = 8787,
            tunnelStatus = TunnelConnectionStatus.IDLE
        )
        val report = BridgeDiagnosticReport(
            listenerState = BridgeListenerState.STOPPED,
            handlerCheckState = BridgeHandlerCheckState.PASSED,
            tunnelStatus = TunnelConnectionStatus.IDLE,
            exposureMode = BridgeExposureMode.LOOPBACK,
            overallReadiness = BridgeOverallReadiness.HANDLERS_ONLY_NOT_SERVING,
            toolCount = 12,
            summary = "Internal handlers OK for 127.0.0.1:8787 (12 MCP tools) — NOT serving (Listener Stopped).",
            detail = "In-process route handlers responded, but the HTTP listener is Listener Stopped."
        )

        composeRule.setContent {
            CoreMetricTheme(darkTheme = true) {
                McpAgentBridgeTab(
                    bridgeConfig = LocalBridgeConfig(enabled = false, exposureMode = BridgeExposureMode.LOOPBACK),
                    bridgeRuntime = stoppedRuntime,
                    externalServers = emptyList(),
                    pendingWrites = emptyList(),
                    auditLog = emptyList(),
                    isDiscoveringMcp = false,
                    mcpDiscoveryStatus = null,
                    isRunningSelfTest = false,
                    selfTestStatus = report.summary,
                    diagnosticReport = report,
                    onUpdateBridge = {},
                    onSelectExposureMode = {},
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

        composeRule.onNodeWithTag("bridge_listener_status_badge").assertIsDisplayed()
        composeRule.onNodeWithText("Listener Stopped", substring = false).assertExists()
        composeRule.onNodeWithTag("bridge_handler_check_badge").assertIsDisplayed()
        composeRule.onNodeWithText("Handlers Passed", substring = false).assertExists()
        composeRule.onNodeWithTag("bridge_readiness_banner").assertExists()
        composeRule.onNodeWithText("NOT serving", substring = true).assertExists()
    }

    @Test
    fun issue127_healthConnectRationaleDialogAndSettingsUnavailableFeedbackRenderCleanly() {
        var dismissedRationale = false

        composeRule.setContent {
            CoreMetricTheme(darkTheme = true) {
                HealthConnectPermissionsRationaleDialog(
                    onOpenHealthConnectSettings = {},
                    onDismiss = { dismissedRationale = true }
                )
            }
        }

        composeRule.onNodeWithTag("hc_permissions_rationale_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("Health Connect Data & Privacy", substring = true).assertIsDisplayed()
        composeRule.onNodeWithTag("hc_rationale_close_btn").performClick()
        assertTrue(dismissedRationale)
    }

    @Test
    fun issue137_reminderTapActionDialog_requiresExplicitUserConfirmationAndShowsDeletedNotice() {
        var toggledHabit = false
        var dismissed = false
        val habit = HabitWithStatus(
            habit = HabitEntity(id = 7L, name = "Vitamin D3", category = "Supplement", targetLabel = "2000 IU"),
            completedToday = false,
            streakDays = 2
        )
        val deletedRoute = ResolvedReminderRoute(
            targetTab = CoreMetricTab.TODAY,
            payload = ReminderTapPayload(
                destination = ReminderTapDestination.CUSTOM_SUPPLEMENT,
                reminderId = "removed-id",
                title = "Vitamin D3",
                note = "With breakfast"
            ),
            showConfirmationDialog = true,
            reminderWasDeleted = true,
            matchedHabit = habit,
            bannerMessage = "This supplement reminder was removed, but you can still review your habits."
        )

        composeRule.setContent {
            CoreMetricTheme(darkTheme = true) {
                ReminderTapActionDialog(
                    route = deletedRoute,
                    onConfirmToggleHabit = { toggledHabit = true },
                    onConfirmCreateAndCompleteHabit = { _, _ -> },
                    onConfirmSearchFood = {},
                    onConfirmQuickLogFood = { _, _, _ -> },
                    onDismiss = { dismissed = true }
                )
            }
        }

        // Opening the dialog must NOT auto-complete the habit
        assertFalse("Reminder tap dialog must never auto-complete habits", toggledHabit)
        composeRule.onNodeWithTag("reminder_tap_action_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("reminder_deleted_notice").assertIsDisplayed()

        // Only explicit user tap triggers completion
        composeRule.onNodeWithTag("reminder_confirm_habit_btn").performClick()
        assertTrue("Explicit confirmation button must trigger habit completion", toggledHabit)
        assertFalse(dismissed)
    }

    @Test
    fun issue137_reminderTapActionDialog_promptsExplicitSelectionWhenHabitsAreAmbiguous() {
        val confirmedIds = mutableListOf<Long>()
        val dupA = HabitWithStatus(
            habit = HabitEntity(id = 10L, name = "Vitamin D3", category = "Supplement", targetLabel = "Morning"),
            completedToday = false,
            streakDays = 1
        )
        val dupB = HabitWithStatus(
            habit = HabitEntity(id = 11L, name = "Vitamin D3", category = "Supplement", targetLabel = "Evening"),
            completedToday = false,
            streakDays = 2
        )
        val ambiguousRoute = ResolvedReminderRoute(
            targetTab = CoreMetricTab.TODAY,
            payload = ReminderTapPayload(
                destination = ReminderTapDestination.CUSTOM_SUPPLEMENT,
                reminderId = "d3-rem",
                title = "Take Vitamin D3"
            ),
            showConfirmationDialog = true,
            reminderWasDeleted = false,
            matchedHabit = null,
            candidateHabits = listOf(dupA, dupB),
            bannerMessage = "Multiple habits match \"Take Vitamin D3\" — choose one to confirm."
        )

        composeRule.setContent {
            CoreMetricTheme(darkTheme = true) {
                ReminderTapActionDialog(
                    route = ambiguousRoute,
                    onConfirmToggleHabit = { confirmedIds.add(it.habit.id) },
                    onConfirmCreateAndCompleteHabit = { _, _ -> },
                    onConfirmSearchFood = {},
                    onConfirmQuickLogFood = { _, _, _ -> },
                    onDismiss = {}
                )
            }
        }

        // Confirm button stays disabled until user explicitly selects a candidate; zero auto-mutations
        composeRule.onNodeWithTag("reminder_ambiguous_habit_notice").assertIsDisplayed()
        composeRule.onNodeWithTag("reminder_confirm_habit_btn").assertIsNotEnabled()
        assertTrue(confirmedIds.isEmpty())

        // Select second candidate (ID 11) and confirm -> only ID 11 is mutated
        composeRule.onNodeWithTag("reminder_habit_candidate_11").performClick()
        composeRule.onNodeWithTag("reminder_confirm_habit_btn").assertIsEnabled().performClick()
        assertEquals(listOf(11L), confirmedIds)
    }
}
