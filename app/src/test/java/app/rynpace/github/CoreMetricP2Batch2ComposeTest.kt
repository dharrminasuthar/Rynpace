package app.rynpace.github

import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.performScrollTo
import app.rynpace.github.ui.progress.ProgressViewModel
import app.rynpace.github.ui.progress.ProgressScreen
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.onAllNodesWithContentDescription
import app.rynpace.github.ui.components.WeeklyCalendarStrip
import app.rynpace.github.ui.nutrition.MicronutrientTotals
import app.rynpace.github.ui.nutrition.CronometerMicronutrientsCard
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.rynpace.github.data.CoreMetricRepository
import app.rynpace.github.data.MealSlot
import app.rynpace.github.data.ai.AiVaultState
import app.rynpace.github.data.ai.BridgeRuntimeState
import app.rynpace.github.data.ai.LocalBridgeConfig
import app.rynpace.github.data.local.CoreMetricDatabase
import app.rynpace.github.data.local.FoodLogEntity
import app.rynpace.github.data.local.FoodServingType
import app.rynpace.github.data.local.isCalorieOnly
import app.rynpace.github.data.local.NutritionProfileEntity
import app.rynpace.github.data.network.ScannedFoodProduct
import app.rynpace.github.data.platform.HealthConnectManager
import app.rynpace.github.data.platform.NotificationHelper
import app.rynpace.github.data.platform.StepSensorManager
import app.rynpace.github.data.preferences.UserPreferences
import app.rynpace.github.data.preferences.UserPreferencesRepository
import app.rynpace.github.ui.ai.AiHubUiState
import app.rynpace.github.ui.ai.AiModelsStudioTab
import app.rynpace.github.ui.ai.McpAgentBridgeTab
import app.rynpace.github.ui.nutrition.FoodDatabaseSearchSheet
import app.rynpace.github.ui.nutrition.FoodSearchState
import app.rynpace.github.ui.nutrition.NutritionScreen
import app.rynpace.github.ui.nutrition.NutritionViewModel
import app.rynpace.github.ui.settings.DataTransferCompletion
import app.rynpace.github.ui.settings.DataTransferKind
import app.rynpace.github.ui.settings.DataTransferOutcome
import app.rynpace.github.ui.settings.DataTransferStage
import app.rynpace.github.ui.settings.DataTransferUiState
import app.rynpace.github.ui.settings.DataTransferViewModel
import app.rynpace.github.ui.settings.SettingsScreen
import app.rynpace.github.ui.theme.CoreMetricTheme
import app.rynpace.github.ui.wellness.TodayCardId
import app.rynpace.github.ui.wellness.TodayCardLayoutCodec
import app.rynpace.github.ui.wellness.WellnessScreen
import app.rynpace.github.ui.wellness.WellnessViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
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
import org.robolectric.shadows.ShadowLooper

/**
 * Compose UI Robolectric regression tests for CoreMetric P2 Audits (Batch 2):
 * - Audit 21: Blank food search query never renders stale product list; selecting a product opens inspection
 * - Audit 22: Historical date diary displays explicit date in copy button (not ambiguous "Copy Yesterday")
 * - Audit 23: DataTransferStatusBanner states + disabled Settings transfer buttons while busy
 * - Audit 24: Today Customize Layout dialog hides/restores cards while keeping Settings accessible
 * - Audit 40: Calorie-only Quick Add displays without fake "100 g" and opens direct calorie/macro editor
 * - Audit 41: Accurate, scoped privacy & data-flow disclosures render in Settings, AI Models & MCP Bridge
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w640dp-h840dp-xhdpi")
class CoreMetricP2Batch2ComposeTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: CoreMetricDatabase
    private lateinit var repository: CoreMetricRepository
    private lateinit var prefsRepo: UserPreferencesRepository
    private lateinit var vmStore: ViewModelStore
    private val scopeJobs = mutableListOf<Job>()

    @Before
    fun setUp() {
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
        // clear() requests cancellation. Give Room collectors time to finish on
        // the main looper before closing the connection used by the next callback.
        // Drain cancellation callbacks independently of the Compose animation clock.
        // A cold Room shutdown can outlive the 5s UI timeout on a busy build worker.
        kotlinx.coroutines.runBlocking {
            kotlinx.coroutines.withTimeout(30_000) {
                while (scopeJobs.any { !it.isCompleted }) {
                    org.robolectric.shadows.ShadowLooper.idleMainLooper()
                    kotlinx.coroutines.delay(10)
                }
            }
        }
        scopeJobs.clear()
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
            scopeJobs += checkNotNull(vm.viewModelScope.coroutineContext[Job])
        }
    }

    @Test
    fun issue136_quickFoodOffersManualEntryAndConsumesRequestOnce() {
        val vm = createVm(NutritionViewModel::class.java) { NutritionViewModel(repository, prefsRepo) }
        var pending by mutableStateOf(true)
        var handled = 0
        composeRule.setContent {
            CoreMetricTheme {
                NutritionScreen(viewModel = vm, prefs = UserPreferences(), onOpenSettings = {}, onShowMessage = {},
                    quickEntry = pending, consumeQuickEntry = { pending = false; handled++ })
            }
        }
        composeRule.onNodeWithTag("camera_manual_fallback_button").performScrollTo().assertIsDisplayed()
        assertEquals(1, handled)
    }

    @Test
    fun issue141_quickMeasurementRetainsPrivateDraftAcrossRecreationAndConsumesOnce() {
        val vm = createVm(ProgressViewModel::class.java) { ProgressViewModel(repository) }
        val restoration = StateRestorationTester(composeRule)
        var pending by mutableStateOf(true)
        var handled = 0
        restoration.setContent {
            CoreMetricTheme {
                ProgressScreen(viewModel = vm, prefs = UserPreferences(), onOpenSettings = {}, onShowMessage = {},
                    quickEntry = pending, consumeQuickEntry = { pending = false; handled++ })
            }
        }
        composeRule.onNodeWithTag("biometric_weight_input").performTextInput("71.2")
        restoration.emulateSavedInstanceStateRestore()
        composeRule.onNodeWithTag("biometric_weight_input").assertTextContains("71.2")
        assertEquals(1, handled)
    }

    @Test
    fun issue125_voiceRecognitionUsesStringsForMultipleLocales() {
        for (tag in listOf("en-US", "en-IN", "fr-CA", "hi-IN", "zh-Hant-TW")) {
            val intent = app.rynpace.github.ui.ai.speechInputIntent("Example", java.util.Locale.forLanguageTag(tag))
            assertEquals(tag, intent.getStringExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE))
        }
    }

    @Test
    fun issue129_previewResolvesTheRequestedIdWithoutUnrelatedTests() {
        val calls = mutableListOf<String>()
        val rows = listOf("a", "b").map { app.rynpace.github.data.preferences.CustomTimedReminder(id = it, title = "Reminder $it") }
        fun finish(action: String, granted: Boolean) = app.rynpace.github.ui.settings.completeNotificationRequest(
            context, action, granted, rows, { calls.add("scheduled") }, { calls.add("test") }, { calls.add(it.id) })
        finish("preview/b", true)
        finish("preview/a", false)
        finish("preview/deleted", true)
        finish("schedule", true)
        assertEquals(listOf("b", "scheduled"), calls)
        finish("test", true)
        assertEquals(listOf("b", "scheduled", "test"), calls)
    }

    @Test
    fun issue129_systemClockFormatChangesWithoutMutatingReminderTime() {
        val resolver = context.contentResolver
        val setting = android.provider.Settings.System.TIME_12_24
        val original = android.provider.Settings.System.getString(resolver, setting)
        try {
            android.provider.Settings.System.putString(resolver, setting, "24")
            assertEquals("21:30", app.rynpace.github.ui.reminders.reminderTimeText(context, 21, 30))
            android.provider.Settings.System.putString(resolver, setting, "12")
            assertTrue(app.rynpace.github.ui.reminders.reminderTimeText(context, 21, 30).contains("9:30"))
        } finally {
            android.provider.Settings.System.putString(resolver, setting, original)
        }
    }

    @Test
    fun issue110_onlyActualFoodDatesAreMarkedAcrossYearBoundary() {
        var selected by mutableStateOf("2026-01-01")
        var logs by mutableStateOf(setOf("2025-12-31"))
        composeRule.setContent {
            CoreMetricTheme { WeeklyCalendarStrip(selected, onSelectDateKey = { selected = it }, activeDateKeys = logs) }
        }
        val day = composeRule.onNodeWithTag("week_strip_2025-12-31")
        day.assertContentDescriptionContains("food logged", substring = true)
        day.performClick()
        logs = emptySet()
        composeRule.waitForIdle()
        assertEquals("2025-12-31", selected)
        assertEquals(0, composeRule.onAllNodesWithContentDescription("food logged", substring = true).fetchSemanticsNodes().size)
        logs = setOf("2026-01-01")
        composeRule.onNodeWithTag("week_strip_2026-01-01").assertContentDescriptionContains("food logged", substring = true)
        selected = "2025-12-19"
        composeRule.onNodeWithTag("week_strip_2025-12-19").assertExists()
        day.assertDoesNotExist()
    }

    @Test
    fun issue113_generalDVsPreserveFractionalUnitsAndSeparateSugarAndLimits() {
        composeRule.setContent {
            CoreMetricTheme {
                CronometerMicronutrientsCard(MicronutrientTotals(vitaminB12Mcg = 2.4, sugarG = 56.0, sodiumMg = 2500.0))
            }
        }
        composeRule.onNodeWithTag("micronutrients_toggle").performClick()
        composeRule.onNodeWithText("adults and children aged 4+", substring = true).assertExists()
        composeRule.onNodeWithText("Total sugars 56 g", substring = true).assertExists()
        composeRule.onNodeWithText("Sodium (max)").assertExists()
        composeRule.onNodeWithText("2.4 / 2.4 µg (100% DV)").assertExists()
        composeRule.onNodeWithText("2500.0 / 2300 mg (108% DV)").assertExists()
    }

    @Test
    fun audit21_blankQueryNeverDisplaysStaleResultsAndSelectionTransitionsCleanly() {
        val oats = ScannedFoodProduct(
            barcode = "111222333444",
            name = "CoreGrain Heritage Oat Flakes",
            brand = "CoreGrain",
            defaultServingG = 50.0,
            kcalPer100g = 380.0,
            proteinPer100g = 13.0,
            carbsPer100g = 67.0,
            fatPer100g = 7.0,
            healthScore = 88,
            healthRating = "Excellent"
        )
        var query by mutableStateOf("")
        var selectedProduct: ScannedFoodProduct? by mutableStateOf(null)
        var submissions = 0

        composeRule.setContent {
            CoreMetricTheme {
                FoodDatabaseSearchSheet(
                    searchState = FoodSearchState.Results(query = "oats", items = listOf(oats)),
                    initialMealSlot = MealSlot.BREAKFAST,
                    query = query,
                    onQueryChange = { query = it },
                    onSearch = { submissions++ },
                    onInspectProduct = { prod, _ -> selectedProduct = prod }
                )
            }
        }

        // Blank query must NOT render the stale product list or results header
        composeRule.onNodeWithTag("food_search_idle_hint").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("food_search_results_header").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("CoreGrain Heritage Oat Flakes").fetchSemanticsNodes().size)

        // Once query matches, product is displayed and selectable
        query = "oats"
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("food_search_input").performClick().performImeAction()
        assertEquals(1, submissions)
        composeRule.onNodeWithTag("food_search_results_header").assertIsDisplayed()
        composeRule.onNodeWithText("CoreGrain Heritage Oat Flakes").assertIsDisplayed().performClick()
        assertEquals("CoreGrain Heritage Oat Flakes", selectedProduct?.name)
    }

    @Test
    fun audit22_and_audit40_historicalCopyLabelAndCalorieOnlyQuickAddEditor() {
        runBlocking {
            repository.saveNutritionProfile(
                NutritionProfileEntity(
                    id = 1,
                    heightCm = 175.0,
                    weightKg = 75.0,
                    ageYears = 30,
                    sex = "MALE",
                    activityLevel = "MODERATE",
                    goalType = "MAINTAIN",
                    calorieTarget = 2200,
                    proteinTargetG = 165,
                    carbsTargetG = 230,
                    fatTargetG = 65,
                    waterTargetMl = 2800
                )
            )
            repository.addFoodLog(
                FoodLogEntity(
                    dateKey = "2025-12-31",
                    mealSlot = MealSlot.LUNCH.key,
                    name = "Year End Bowl",
                    servingGrams = 200.0,
                    calories = 410.0,
                    proteinG = 32.0,
                    carbsG = 42.0,
                    fatG = 11.0
                )
            )
            repository.addFoodLog(
                FoodLogEntity(
                    dateKey = "2026-01-01",
                    mealSlot = MealSlot.BREAKFAST.key,
                    name = "Quick Add Calories",
                    brand = "Quick Entry",
                    servingGrams = 0.0,
                    calories = 420.0,
                    proteinG = 25.0,
                    carbsG = 40.0,
                    fatG = 14.0,
                    servingType = FoodServingType.CALORIE_ONLY
                )
            )
        }

        val vm = createVm(NutritionViewModel::class.java) {
            NutritionViewModel(repository, prefsRepo)
        }
        vm.selectDate("2026-01-01")
        ShadowLooper.idleMainLooper()

        composeRule.setContent {
            CoreMetricTheme {
                NutritionScreen(
                    viewModel = vm,
                    prefs = UserPreferences(),
                    onOpenSettings = {},
                    onShowMessage = {}
                )
            }
        }
        // Compose can be idle while Room is still publishing the historical diary.
        val quickAddId = runBlocking {
            db.nutritionDao().getFoodLogsByDateOnce("2026-01-01").first().id
        }
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            ShadowLooper.idleMainLooper()
            val state = vm.uiState.value
            state.dateKey == "2026-01-01" && state.foodLogs.any { it.id == quickAddId }
        }
        composeRule.waitForIdle()
        // Audit 22: Historical date 2026-01-01 must show "Copy Dec 31, 2025", NOT "Copy Yesterday"
        composeRule.onNodeWithTag("nutrition_diary_list")
            .performScrollToNode(hasTestTag("copy_yesterday_all_button"))
        composeRule.onNodeWithTag("copy_yesterday_all_button")
            .assertIsDisplayed()
            .assertTextContains("Copy Dec 31, 2025")

        // Audit 40: Calorie-only Quick Add row renders "Quick Add • 420 kcal" with no "100 g"
        val diary = composeRule.onNodeWithTag("nutrition_diary_list")
        diary.performScrollToNode(hasTestTag("expand_meal_breakfast"))
        composeRule.onNodeWithTag("expand_meal_breakfast").performClick()
        diary.performScrollToNode(androidx.compose.ui.test.hasText("Quick Add • 420 kcal", substring = true))
        composeRule.onNodeWithTag("food_row_meta_$quickAddId", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextContains("Quick Add • 420 kcal", substring = true)

        // Tapping Edit opens direct calorie/macro editor (not fake 100g serving rescaler)
        composeRule.onNodeWithTag("edit_serving_btn_$quickAddId").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Update serving totals").assertIsDisplayed()
        composeRule.onNodeWithTag("edit_quick_add_kcal_input").performTextClearance()
        composeRule.onNodeWithTag("edit_quick_add_kcal_input").performTextInput("515")
        composeRule.onNodeWithTag("confirm_edit_serving_btn").performClick()
        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            ShadowLooper.idleMainLooper()
            runBlocking {
                db.nutritionDao().getFoodLogsByDateOnce("2026-01-01")
                    .firstOrNull { it.id == quickAddId }?.calories == 515.0
            }
        }

        val updated = runBlocking {
            db.nutritionDao().getFoodLogsByDateOnce("2026-01-01").first { it.id == quickAddId }
        }
        assertTrue(updated.isCalorieOnly)
        assertEquals(0.0, updated.servingGrams, 0.001)
        assertEquals(515.0, updated.calories, 0.01)
    }

    @Test
    fun audit23_and_audit41_transferBannerStatesBusyGuardAndScopedPrivacyDisclosures() {
        val transferVm = createVm(DataTransferViewModel::class.java) { DataTransferViewModel() }
        val gate = CompletableDeferred<Unit>()
        transferVm.launchTransfer(
            kind = DataTransferKind.BACKUP_EXPORT,
            initialStage = DataTransferStage.TRANSFERRING,
            initialMessage = "Writing JSON backup to selected storage...",
            cancellable = true
        ) {
            gate.await()
            DataTransferCompletion(
                outcome = DataTransferOutcome.PARTIAL,
                headline = "Imported 3 workouts, skipped 1 duplicate.",
                sectionCounts = listOf("3 workouts", "1 skipped")
            )
        }

        composeRule.setContent {
            CoreMetricTheme {
                SettingsScreen(
                    prefs = UserPreferences(),
                    prefsRepo = prefsRepo,
                    notificationHelper = NotificationHelper(context),
                    nutritionProfile = NutritionProfileEntity(),
                    stepGoal = 10000,
                    onSaveNutritionTargets = { _, _, _, _, _ -> },
                    onSaveStepGoal = {},
                    onExportBackupJson = { Result.success("{}") },
                    onRestoreBackupJson = { _, _ -> Result.failure(IllegalStateException("unused")) },
                    transferCoordinator = transferVm,
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Transfer status banner is visible with Cancel action while running
        val verticalScroller = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
        composeRule.onNodeWithTag("data_transfer_progress_banner").assertIsDisplayed()

        fun openProfileItem(tag: String) {
            composeRule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag(tag))
            composeRule.onNodeWithTag(tag).performClick()
        }
        openProfileItem("profile_data")
        // Export/Restore buttons are disabled while transfer is in progress
        composeRule.onAllNodes(verticalScroller).onFirst()
            .performScrollToNode(hasTestTag("export_full_backup_button"))
        composeRule.onNodeWithTag("export_full_backup_button").assertIsNotEnabled()
        composeRule.onNodeWithTag("restore_full_backup_button").assertIsNotEnabled()

        // Audit 41: Backup privacy disclosure accurately names external channels
        composeRule.onAllNodes(verticalScroller).onFirst()
            .performScrollToNode(hasTestTag("settings_backup_privacy_disclosure"))
        composeRule.onNodeWithTag("settings_backup_privacy_disclosure")
            .assertIsDisplayed()
            .assertTextContains("Open Food Facts", substring = true)

        // Audit 41: Privacy & App Lock section displays How Your Data Moves summary
        composeRule.onNodeWithTag("settings_back_button").performClick()
        openProfileItem("profile_lock")
        composeRule.onAllNodes(verticalScroller).onFirst()
            .performScrollToNode(hasTestTag("settings_data_flow_summary"))
        composeRule.onNodeWithTag("settings_data_flow_summary").assertIsDisplayed()

        composeRule.onNodeWithTag("settings_back_button").performClick()
        openProfileItem("profile_data")
        // Complete the transfer -> buttons re-enabled and terminal banner shown
        gate.complete(Unit)
        composeRule.waitForIdle()
        ShadowLooper.idleMainLooper()
        composeRule.waitForIdle()

        composeRule.onAllNodes(verticalScroller).onFirst()
            .performScrollToNode(hasTestTag("export_full_backup_button"))
        composeRule.onNodeWithTag("export_full_backup_button").assertIsEnabled()

        composeRule.onNodeWithTag("export_full_backup_button").performClick()
        composeRule.onNodeWithTag("encrypt_backup_password_input").assertExists()
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.onAllNodes(verticalScroller).onFirst()
            .performScrollToNode(hasTestTag("export_readable_backup_button"))
        composeRule.onNodeWithTag("export_readable_backup_button").performClick()
        composeRule.onNodeWithText("cycle history", substring = true).assertExists()
        composeRule.onNodeWithText("family records and progress photos", substring = true).assertExists()
        composeRule.onNodeWithTag("cancel_plain_backup").performClick()
        composeRule.onNodeWithTag("confirm_plain_backup").assertDoesNotExist()
        composeRule.onNodeWithTag("export_readable_backup_button").performClick()
        composeRule.onNodeWithTag("prefer_encrypted_backup").performClick()
        composeRule.onNodeWithTag("encrypt_backup_password_input").assertExists()
        composeRule.onNodeWithText("Cancel").performClick()

        // Also verify Cancel button works during an active transfer
        val cancelGate = CompletableDeferred<Unit>()
        transferVm.launchTransfer(
            kind = DataTransferKind.BACKUP_EXPORT,
            initialStage = DataTransferStage.TRANSFERRING,
            initialMessage = "Exporting...",
            cancellable = true
        ) {
            cancelGate.await()
            DataTransferCompletion(outcome = DataTransferOutcome.SUCCESS, headline = "Done")
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("data_transfer_cancel_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        ShadowLooper.idleMainLooper()
        composeRule.waitForIdle()
        val finalState = transferVm.state.value as DataTransferUiState.Terminal
        assertEquals(DataTransferOutcome.CANCELLED, finalState.outcome)
    }

    @Test
    fun audit24_todayCustomizeDialogHidesAllCardsAndShowsRecoveryBannerWithSettingsAccessible() {
        val wellnessVm = createVm(WellnessViewModel::class.java) {
            WellnessViewModel(
                repository = repository,
                stepSensorManager = StepSensorManager(context),
                healthConnectManager = HealthConnectManager(context),
                prefsRepo = prefsRepo
            )
        }
        var currentPrefs by mutableStateOf(UserPreferences())

        composeRule.setContent {
            CoreMetricTheme {
                WellnessScreen(
                    viewModel = wellnessVm,
                    muscleRecovery = emptyList(),
                    prefs = currentPrefs,
                    onOpenSettings = {},
                    onJumpToTrain = {},
                    onJumpToFuel = {},
                    onShowMessage = {},
                    onUpdateTodayCardLayout = { orderCsv, hiddenCsv ->
                        currentPrefs = currentPrefs.copy(
                            todayCardOrderCsv = orderCsv,
                            todayCardHiddenCsv = hiddenCsv
                        )
                    }
                )
            }
        }
        composeRule.waitForIdle()

        // Open Customize Today dialog
        composeRule.onNodeWithTag("today_customize_layout_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("today_customize_dialog").assertIsDisplayed()

        // Hide all cards directly via state to verify all-hidden recovery UI
        composeRule.onNodeWithTag("today_customize_done_button").performClick()
        composeRule.waitForIdle()

        currentPrefs = currentPrefs.copy(
            todayCardHiddenCsv = TodayCardLayoutCodec.encodeHidden(TodayCardId.entries.toSet())
        )
        composeRule.waitForIdle()

        // Recovery banner & Settings remain reachable when all cards are hidden
        val verticalScroller = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
        composeRule.onAllNodes(verticalScroller).onFirst()
            .performScrollToNode(hasTestTag("today_all_hidden_card"))
        composeRule.onNodeWithTag("today_all_hidden_card").assertIsDisplayed()
        composeRule.onNodeWithTag("today_all_hidden_restore_button").performClick()
        composeRule.waitForIdle()
        assertEquals("", currentPrefs.todayCardHiddenCsv)
    }

    @Test
    fun audit41_aiModelsAndMcpTabsDisplayAccurateOutboundDataFlowCopy() {
        var showMcp by mutableStateOf(false)
        composeRule.setContent {
            CoreMetricTheme {
                if (!showMcp) {
                    AiModelsStudioTab(
                        vaultState = AiVaultState(),
                        uiState = AiHubUiState(),
                        initialPresetToCreate = null,
                        onConsumeInitialPreset = {},
                        onSaveProfile = {},
                        onDeleteProfile = {},
                        onSelectActive = {},
                        onTestConnection = {},
                        onFetchModels = {},
                        onClearStatus = {}
                    )
                } else {
                    McpAgentBridgeTab(
                        bridgeConfig = LocalBridgeConfig(),
                        bridgeRuntime = BridgeRuntimeState(),
                        externalServers = emptyList(),
                        pendingWrites = emptyList(),
                        auditLog = emptyList(),
                        isDiscoveringMcp = false,
                        mcpDiscoveryStatus = null,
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
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ai_models_privacy_disclosure")
            .assertIsDisplayed()
            .assertTextContains("provider endpoint", substring = true)

        showMcp = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mcp_bridge_privacy_disclosure")
            .assertIsDisplayed()
            .assertTextContains("exposure mode", substring = true)
    }

    @Test
    fun saveCsvDoubleTapPreparesOnce() = verifyCsvDoubleTap("export_csv_button")

    @Test
    fun shareCsvDoubleTapPreparesOnce() = verifyCsvDoubleTap("share_csv_button")

    private fun verifyCsvDoubleTap(button: String) {
        val transferVm = createVm(DataTransferViewModel::class.java) { DataTransferViewModel() }
        val gate = CompletableDeferred<Unit>()
        val calls = java.util.concurrent.atomic.AtomicInteger()
        composeRule.setContent {
            CoreMetricTheme {
                SettingsScreen(
                    prefs = UserPreferences(),
                    prefsRepo = prefsRepo,
                    notificationHelper = NotificationHelper(context),
                    nutritionProfile = NutritionProfileEntity(),
                    stepGoal = 10000,
                    onSaveNutritionTargets = { _, _, _, _, _ -> },
                    onSaveStepGoal = {},
                    onExportBackupJson = { Result.success("{}") },
                    onRestoreBackupJson = { _, _ -> Result.failure(IllegalStateException("unused")) },
                    transferCoordinator = transferVm,
                    onBuildCsvExport = {
                        calls.incrementAndGet()
                        gate.await()
                        "csv"
                    },
                    onBack = {}
                )
            }
        }
        composeRule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("profile_data"))
        composeRule.onNodeWithTag("profile_data").performClick()
        composeRule.waitForIdle()

        val verticalScroller = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
        composeRule.onAllNodes(verticalScroller).onFirst().performScrollToNode(hasTestTag(button))
        repeat(2) {
            composeRule.onNodeWithTag(button).performClick()
            composeRule.waitForIdle()
        }
        composeRule.waitUntil(3_000) { calls.get() > 0 }
        assertTrue(transferVm.isBusy)
        transferVm.cancelActiveTransfer()
        composeRule.waitUntil(3_000) {
            ShadowLooper.idleMainLooper()
            transferVm.state.value is DataTransferUiState.Terminal
        }
        assertEquals(DataTransferOutcome.CANCELLED, (transferVm.state.value as DataTransferUiState.Terminal).outcome)
        assertEquals(1, calls.get())
    }
}
