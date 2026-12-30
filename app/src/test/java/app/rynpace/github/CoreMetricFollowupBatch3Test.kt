package app.rynpace.github

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.font.FontListFontFamily
import androidx.compose.ui.text.font.ResourceFont
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.CoreMetricRepository
import app.rynpace.github.data.MealSlot
import app.rynpace.github.data.local.BiometricLogEntity
import app.rynpace.github.data.local.CoreMetricDatabase
import app.rynpace.github.data.local.HabitCompletionEntity
import app.rynpace.github.data.local.HabitEntity
import app.rynpace.github.data.local.ProgressPhotoEntity
import app.rynpace.github.data.local.SharedMealPlanEntity
import app.rynpace.github.data.local.SharedWorkoutGoalEntity
import app.rynpace.github.data.local.WorkoutSessionEntity
import app.rynpace.github.data.local.WorkoutSessionWithSets
import app.rynpace.github.data.local.WorkoutSetEntity
import app.rynpace.github.data.network.AdditiveInfo
import app.rynpace.github.data.network.AdditiveRiskLevel
import app.rynpace.github.data.network.HealthFactorItem
import app.rynpace.github.data.network.ScannedFoodProduct
import app.rynpace.github.data.platform.HealthConnectManager
import app.rynpace.github.data.platform.StepSensorManager
import app.rynpace.github.data.preferences.LengthUnit
import app.rynpace.github.data.preferences.PinHashHelper
import app.rynpace.github.data.preferences.UserPreferences
import app.rynpace.github.data.preferences.WeightUnit
import app.rynpace.github.ui.components.DestructiveConfirmDialog
import app.rynpace.github.ui.family.FamilyViewModel
import app.rynpace.github.ui.nutrition.AddManualFoodDialog
import app.rynpace.github.ui.nutrition.YukaProductInspectionView
import app.rynpace.github.ui.progress.LogBiometricDialog
import app.rynpace.github.ui.progress.ProgressViewModel
import app.rynpace.github.ui.reminders.ReminderWeekdaySelectorRow
import app.rynpace.github.ui.settings.PrivacyLockOverlay
import app.rynpace.github.ui.theme.CoreMetricTheme
import app.rynpace.github.ui.theme.CoreMetricTypography
import app.rynpace.github.ui.theme.DisplayFontFamily
import app.rynpace.github.ui.theme.BodyFontFamily
import app.rynpace.github.ui.theme.TelemetryMonoFontFamily
import app.rynpace.github.ui.progress.MeasurementDraft
import app.rynpace.github.ui.wellness.LogInjuryPainDialog
import app.rynpace.github.ui.wellness.WellnessViewModel
import app.rynpace.github.ui.workout.BarbellPlateCalculatorDialog
import app.rynpace.github.ui.workout.CompletedWorkoutSummary
import app.rynpace.github.ui.workout.PostWorkoutSummaryDialog
import app.rynpace.github.ui.workout.plateLabelContrastColor
import app.rynpace.github.widget.CoreMetricWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h892dp-xhdpi")
class CoreMetricFollowupBatch3Test {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: CoreMetricDatabase
    private lateinit var repository: CoreMetricRepository
    private lateinit var vmStore: ViewModelStore
    private val scopeJobs = mutableListOf<Job>()

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, CoreMetricDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = CoreMetricRepository(db, FakeOpenFoodFactsApi())
        vmStore = ViewModelStore()
    }

    @After
    fun tearDown() {
        vmStore.clear()
        composeRule.waitUntil(5_000) {
            ShadowLooper.idleMainLooper()
            scopeJobs.all { it.isCompleted }
        }
        db.close()
    }

    private fun <T : ViewModel> createVm(clazz: Class<T>, factory: () -> T): T {
        val provider = ViewModelProvider(
            vmStore,
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <VM : ViewModel> create(modelClass: Class<VM>): VM = factory() as VM
            }
        )
        return provider[clazz].also { vm ->
            vm.viewModelScope.coroutineContext[Job]?.let { scopeJobs.add(it) }
        }
    }

    // =========================================================================
    // TASK 1: Narrow-screen navigation, barbell plates, and product badges
    // =========================================================================

    @Test
    fun narrow320dp_bottomNavDock_longLabels_usesScrollableDockAndReachesAllDestinations() {
        var selected by mutableStateOf(CoreMetricTab.TODAY)
        val longLabels = mapOf(
            CoreMetricTab.TODAY to "Aujourd'hui",
            CoreMetricTab.TRAIN to "Entraînement",
            CoreMetricTab.FUEL to "Nutrition",
            CoreMetricTab.STATS to "Statistiques",
            CoreMetricTab.FAMILY to "Communauté"
        )

        composeRule.setContent {
            CoreMetricTheme(darkTheme = true, dynamicColor = false) {
                CompositionLocalProvider(LocalDensity provides Density(density = 2f, fontScale = 1.4f)) {
                    Box(modifier = Modifier.width(320.dp)) {
                        RynpaceDock(
                            tabs = CoreMetricTab.entries, selected = selected,
                            onSelect = { selected = it },
                            showQuickLog = false,
                            onQuickLog = {},
                            label = { longLabels.getValue(it) }
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithTag("bottom_nav_dock_scrollable").assertExists()
        CoreMetricTab.entries.forEach { tab ->
            composeRule.onNodeWithTag("nav_${tab.route}")
                .performScrollTo()
                .assertExists()
                .performClick()
            assertEquals(tab, selected)
        }
    }

    @Test
    fun narrow320dp_barbellPlateCalculator_sixPlusPlates_scrollableWithLegendAndLightPlateContrast() {
        // Verify legibility on the actual rendered backgrounds, including bright red.
        for (plate in listOf(Color(0xFFCBD5E1), Color(0xFFEF4444), Color(0xFF334155))) {
            val contrast = androidx.core.graphics.ColorUtils.calculateContrast(
                plateLabelContrastColor(plate).toArgb(), plate.toArgb())
            assertTrue("Plate contrast $contrast", contrast >= 4.5)
        }

        composeRule.setContent {
            CoreMetricTheme(darkTheme = true, dynamicColor = false) {
                CompositionLocalProvider(LocalDensity provides Density(density = 2f, fontScale = 1.4f)) {
                    Box(modifier = Modifier.width(320.dp)) {
                        BarbellPlateCalculatorDialog(
                            weightUnit = WeightUnit.LB,
                            defaultBarWeightKg = 20.0,
                            onDismiss = {}
                        )
                    }
                }
            }
        }

        // 650 lb on 45 lb bar -> 302.5 lb per side -> 6x45 + 1x25 + 1x5 + 1x2.5 = 9 plates per side
        composeRule.onNodeWithTag("plate_calc_weight_input").performTextClearance()
        composeRule.onNodeWithTag("plate_calc_weight_input").performTextInput("650")

        composeRule.onNodeWithTag("plate_stack_scroll_row").assertExists()
        composeRule.onNodeWithTag("plate_scroll_hint").assertExists()
        composeRule.onNodeWithTag("plate_each_side_summary").assertExists()
        composeRule.onNodeWithTag("plate_breakdown_legend").assertExists()
        composeRule.onNodeWithText("6 × 45 lb", substring = true).assertExists()
        composeRule.onNodeWithText("1 × 2.5 lb", substring = true).assertExists()
    }

    @Test
    fun narrow320dp_yukaProductInspection_multipleBadgesAndMacrosWrapCleanly() {
        val syntheticProduct = ScannedFoodProduct(
            barcode = "5449000000996",
            name = "Organic High-Protein Hazelnut Oat Crunch Granola",
            brand = "Nordic Harvest Co.",
            defaultServingG = 100.0,
            kcalPer100g = 435.0,
            proteinPer100g = 18.5,
            carbsPer100g = 52.0,
            fatPer100g = 15.2,
            fiberPer100g = 9.4,
            sugarPer100g = 11.2,
            satFatPer100g = 2.1,
            sodiumMgPer100g = 210.0,
            nutriScoreGrade = "B",
            novaGroup = 3,
            isOrganic = true,
            additives = listOf(
                AdditiveInfo(
                    code = "E322",
                    name = "Lecithins",
                    risk = AdditiveRiskLevel.RISK_FREE,
                    note = "Plant emulsifier"
                )
            ),
            healthScore = 76,
            healthRating = "Good",
            negatives = listOf(
                HealthFactorItem(
                    title = "Moderate sugar",
                    detail = "11.2 g / 100g",
                    isPositive = false,
                    severity = 1
                )
            ),
            positives = listOf(
                HealthFactorItem(
                    title = "High fiber",
                    detail = "9.4 g / 100g",
                    isPositive = true,
                    severity = 0
                ),
                HealthFactorItem(
                    title = "High protein",
                    detail = "18.5 g / 100g",
                    isPositive = true,
                    severity = 0
                )
            )
        )

        composeRule.setContent {
            CoreMetricTheme(darkTheme = true, dynamicColor = false) {
                CompositionLocalProvider(LocalDensity provides Density(density = 2f, fontScale = 1.5f)) {
                    Box(modifier = Modifier.width(320.dp)) {
                        YukaProductInspectionView(
                            product = syntheticProduct,
                            returningToSearch = false,
                            alternatives = emptyList(),
                            loadingAlternatives = false,
                            dietaryAlerts = emptySet(),
                            initialMealSlot = MealSlot.BREAKFAST,
                            onSelectAlternative = {},
                            onScanAnother = {},
                            onConfirmLog = { _, _, _ -> }
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithTag("product_badges_flow_row").assertExists()
        composeRule.onNodeWithText("Nutri-Score B").assertExists()
        composeRule.onNodeWithText("NOVA 3").assertExists()
        composeRule.onNodeWithText("Organic").assertExists()
        composeRule.onNodeWithText("Calories").assertExists()
        composeRule.onNodeWithText("Protein").assertExists()
    }

    // =========================================================================
    // TASK 2: Small landscape, 200% font scale, and keyboard-open reachability
    // =========================================================================

    @Test
    fun narrow200PercentFont_reminderWeekdaysWrapAndReachSunday() {
        var selectedDays by mutableStateOf(setOf(1, 2, 3, 4, 5))

        composeRule.setContent {
            CoreMetricTheme(darkTheme = true, dynamicColor = false) {
                CompositionLocalProvider(LocalDensity provides Density(density = 2f, fontScale = 2.0f)) {
                    Box(modifier = Modifier.width(320.dp)) {
                        ReminderWeekdaySelectorRow(
                            daysOfWeek = selectedDays,
                            onDaysChanged = { selectedDays = it }
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithTag("reminder_weekday_flow_row").assertExists()
        composeRule.onNodeWithTag("reminder_day_7")
            .assertIsDisplayed()
            .assertIsOff()
            .performClick()
        assertTrue(7 in selectedDays)
        composeRule.onNodeWithTag("reminder_day_7").assertIsOn()
    }

    @Test
    fun landscape200PercentFont_quickLogSheetReachesAllControls() {
        var clickedAction: String? = null

        composeRule.setContent {
            CoreMetricTheme(darkTheme = true, dynamicColor = false) {
                CompositionLocalProvider(LocalDensity provides Density(density = 2f, fontScale = 2.0f)) {
                    Box(modifier = Modifier.width(520.dp).height(300.dp)) {
                        QuickLogSheetContent(
                            pins = "water,ai_coach",
                            quickWaterLabel = "+250 ml Water",
                            onLogWater = { clickedAction = "water" },
                            onStartWorkout = { clickedAction = "workout" },
                            onOpenFood = { clickedAction = "food" },
                            onOpenStats = { clickedAction = "stats" },
                            onOpenAiMeal = { clickedAction = "ai_meal" },
                            onOpenAiCoach = { clickedAction = "ai" }
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithTag("quick_log_sheet_scroll_container").assertExists()
        composeRule.onNodeWithTag("quick_log_ai_coach_btn")
            .performScrollTo()
            .performClick()
        assertEquals("ai", clickedAction)
    }

    @Test
    fun landscape200PercentFont_privacyLockOverlayReachesAllDigitsAndUnlocks() {
        val pinHash = PinHashHelper.hashPin("2468")
        var unlocked = false

        composeRule.setContent {
            CoreMetricTheme(darkTheme = true, dynamicColor = false) {
                CompositionLocalProvider(LocalDensity provides Density(density = 2f, fontScale = 2.0f)) {
                    Box(modifier = Modifier.width(520.dp).height(300.dp)) {
                        PrivacyLockOverlay(
                            expectedPinHash = pinHash,
                            onUnlocked = { unlocked = true }
                        )
                    }
                }
            }
        }

        listOf("2", "4", "6", "8").forEach { digit ->
            composeRule.onNodeWithTag("pin_key_$digit")
                .performScrollTo()
                .performClick()
        }
        assertTrue("Entering valid PIN in 200% landscape must unlock", unlocked)
    }

    @Test
    fun landscape200PercentFont_manualFoodDialogReachesLastFieldsAndSaves() {
        var savedName: String? = null

        composeRule.setContent {
            CoreMetricTheme(darkTheme = true, dynamicColor = false) {
                CompositionLocalProvider(LocalDensity provides Density(density = 2f, fontScale = 2.0f)) {
                    Box(modifier = Modifier.width(340.dp).height(300.dp)) {
                        AddManualFoodDialog(
                            slot = MealSlot.LUNCH,
                            onDismiss = {},
                            onSave = { name, _, _, _, _, _, _, _, _ -> savedName = name }
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithTag("manual_food_name_input")
            .performScrollTo()
            .performTextInput("Grilled Salmon Bowl")
        composeRule.onNodeWithTag("manual_food_details").performScrollTo().performClick()
        composeRule.onNodeWithTag("manual_food_sodium_input")
            .performScrollTo()
            .performTextInput("420")
        composeRule.onNodeWithTag("manual_food_save_btn").performScrollTo().assertIsDisplayed().performClick()
        assertEquals("Grilled Salmon Bowl", savedName)
    }

    @Test
    fun landscape200PercentFont_injuryDialogReachesNotesAndSaves() {
        var savedInjuryNotes: String? = null
        composeRule.setContent {
            CoreMetricTheme(darkTheme = true, dynamicColor = false) {
                CompositionLocalProvider(LocalDensity provides Density(density = 2f, fontScale = 2.0f)) {
                    Box(modifier = Modifier.width(340.dp).height(300.dp)) {
                        LogInjuryPainDialog(
                            onDismiss = {},
                            onSave = { _, _, _, _, notes -> savedInjuryNotes = notes }
                        )
                    }
                }
            }
        }
        composeRule.onNodeWithTag("injury_notes_input")
            .performScrollTo()
            .performTextInput("Mild tightness on lockout")
        composeRule.onNodeWithTag("save_pain_log_button").performScrollTo().assertIsDisplayed().performClick()
        assertEquals("Mild tightness on lockout", savedInjuryNotes)
    }

    @Test
    fun landscape200PercentFont_postWorkoutSummaryDialogReachesDone() {
        var summaryDismissed = false
        val syntheticSummary = CompletedWorkoutSummary(
            sessionWithSets = WorkoutSessionWithSets(
                session = WorkoutSessionEntity(
                    id = 1L,
                    title = "Upper Push Hypertrophy",
                    dateKey = "2026-12-23",
                    startedAtEpochMs = 1_766_500_000_000L,
                    durationMinutes = 54,
                    totalVolumeKg = 8420.0,
                    estimatedCaloriesBurned = 410
                ),
                sets = listOf(
                    WorkoutSetEntity(
                        sessionId = 1L,
                        exerciseName = "Bench Press",
                        muscleGroup = "Chest",
                        setOrder = 1,
                        weightKg = 100.0,
                        reps = 6,
                        completed = true
                    )
                )
            ),
            newPrExercises = listOf("Bench Press"),
            estimatedCaloriesBurned = 410,
            isEdited = false
        )
        composeRule.setContent {
            CoreMetricTheme(darkTheme = true, dynamicColor = false) {
                CompositionLocalProvider(LocalDensity provides Density(density = 2f, fontScale = 2.0f)) {
                    Box(modifier = Modifier.width(340.dp).height(300.dp)) {
                        PostWorkoutSummaryDialog(
                            summary = syntheticSummary,
                            prefs = UserPreferences(),
                            onShareCard = {},
                            onDismiss = { summaryDismissed = true }
                        )
                    }
                }
            }
        }
        composeRule.onNodeWithText("Done").performScrollTo().assertIsDisplayed().performClick()
        assertTrue(summaryDismissed)
    }

    // =========================================================================
    // TASK 3: Font weights & typography metadata verification
    // =========================================================================

    @Test
    fun bundledFontFiles_bindAllFourStaticWeightsInAllThreeFamilies() {
        // This Android 10+ build ships individually instantiated TTF files.
        val families = mapOf("outfit" to DisplayFontFamily, "plus_jakarta_sans" to BodyFontFamily,
            "jetbrains_mono" to TelemetryMonoFontFamily)
        val dir = listOf(File("src/main/res/font"), File("app/src/main/res/font")).first { it.isDirectory }
        families.forEach { (base, family) ->
            val fonts = (family as FontListFontFamily).fonts.filterIsInstance<ResourceFont>()
            assertEquals(listOf(400, 500, 600, 700), fonts.map { it.weight.weight })
            fonts.forEach { font ->
                val weight = font.weight.weight
                val name = if (weight == 400) base else "${base}_$weight"
                assertEquals(name, context.resources.getResourceEntryName(font.resId))
                val bytes = File(dir, "$name.ttf").readBytes()
                val buf = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
                val count = buf.getShort(4).toInt() and 0xffff
                val os2 = (0 until count).map { 12 + it * 16 }.first {
                    String(bytes, it, 4, Charsets.US_ASCII) == "OS/2"
                }
                assertEquals(name, weight, buf.getShort(buf.getInt(os2 + 8) + 4).toInt())
            }
        }

        // Verify heading lineHeight >= fontSize across typography scale
        assertTrue(CoreMetricTypography.displayLarge.lineHeight > CoreMetricTypography.displayLarge.fontSize)
        assertTrue(CoreMetricTypography.headlineLarge.lineHeight > CoreMetricTypography.headlineLarge.fontSize)
        assertTrue(CoreMetricTypography.labelSmall.lineHeight > CoreMetricTypography.labelSmall.fontSize)

        // Render headings at 200% font scale to ensure no runtime font/layout crash
        composeRule.setContent {
            CoreMetricTheme(darkTheme = true, dynamicColor = false) {
                CompositionLocalProvider(LocalDensity provides Density(density = 2f, fontScale = 2.0f)) {
                    Text(
                        text = "Rynpace 123.4 kg / 85% • PR!",
                        style = CoreMetricTypography.displayMedium
                    )
                }
            }
        }
        composeRule.onNodeWithText("Rynpace 123.4 kg / 85% • PR!").assertIsDisplayed()
    }

    // =========================================================================
    // TASK 4: State survival across rotation/recreation & one-shot widget actions
    // =========================================================================

    @Test
    fun biometricDialogDraft_survivesStateRestoration() {
        // As in ProgressScreen the ViewModel retains the sensitive draft during rotation.
        // No health measurements go in Android's saved state.
        val vm = createVm(ProgressViewModel::class.java) { ProgressViewModel(repository) }
        vm.measurementDraft = MeasurementDraft()
        val restorationTester = StateRestorationTester(composeRule)
        restorationTester.setContent {
            CoreMetricTheme(darkTheme = true, dynamicColor = false) {
                LogBiometricDialog(
                    draft = requireNotNull(vm.measurementDraft), restarting = false,
                    weightUnit = WeightUnit.KG,
                    lengthUnit = LengthUnit.CM,
                    onDismiss = {},
                    onSave = { Result.success(1L) },
                    onSaveConfirmed = {}
                )
            }
        }

        composeRule.onNodeWithTag("biometric_weight_input").performTextInput("78.4")
        composeRule.onNodeWithTag("biometric_notes_input")
            .performScrollTo()
            .performTextInput("Morning fasted check-in")

        // Recreate the composition while retaining the Activity ViewModel
        restorationTester.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithTag("biometric_weight_input").assertTextContains("78.4")
        composeRule.onNodeWithTag("biometric_notes_input")
            .performScrollTo()
            .assertTextContains("Morning fasted check-in")
    }

    @Test
    fun familyViewModel_selectedGroupSurvivesProcessRecreation_andRevalidatesDeletedGroup() {
        val (groupA, groupB) = runBlocking {
            val a = repository.createFamilyGroup("Alpha Crew", "Alex").getOrThrow()
            val b = repository.createFamilyGroup("Beta Squad", "Sam").getOrThrow()
            a to b
        }

        fun awaitUiState(vm: FamilyViewModel, predicate: (app.rynpace.github.ui.family.FamilyUiState) -> Boolean): app.rynpace.github.ui.family.FamilyUiState {
            val collectorScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            val latest = java.util.concurrent.atomic.AtomicReference(vm.uiState.value)
            val job = collectorScope.launch {
                vm.uiState.collect { latest.set(it) }
            }
            try {
                composeRule.waitUntil(5_000) {
                    ShadowLooper.idleMainLooper()
                    predicate(latest.get())
                }
                return latest.get()
            } finally {
                job.cancel()
                collectorScope.cancel()
            }
        }

        // First process instance: select non-default Group B
        val originalHandle = SavedStateHandle()
        val store1 = ViewModelStore()
        val vm1 = ViewModelProvider(
            store1,
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    FamilyViewModel(repository, originalHandle) as T
            }
        )[FamilyViewModel::class.java]
        vm1.selectGroup(groupB.id)
        val selectedBeforeDeath = awaitUiState(vm1) { it.activeGroup?.id == groupB.id }
        assertEquals(groupB.id, selectedBeforeDeath.activeGroup?.id)
        store1.clear()
        ShadowLooper.idleMainLooper()

        // Simulate Android process death & SavedStateHandle parcel restoration
        val persistedGroupId = originalHandle.get<Long>(FamilyViewModel.KEY_SELECTED_GROUP_ID)
        assertEquals(groupB.id, persistedGroupId)
        val restoredHandle = SavedStateHandle(mapOf(FamilyViewModel.KEY_SELECTED_GROUP_ID to persistedGroupId))

        // Second process instance: brand-new ViewModel restores Group B cleanly
        val store2 = ViewModelStore()
        val vm2 = ViewModelProvider(
            store2,
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    FamilyViewModel(repository, restoredHandle) as T
            }
        )[FamilyViewModel::class.java]
        val restoredState = awaitUiState(vm2) { it.activeGroup?.id == groupB.id }
        assertEquals(groupB.id, restoredState.activeGroup?.id)
        store2.clear()
        ShadowLooper.idleMainLooper()

        // Delete Group B in DB, then simulate recreation with stale SavedStateHandle
        runBlocking { repository.deleteFamilyGroup(groupB.id) }
        val staleHandle = SavedStateHandle(mapOf(FamilyViewModel.KEY_SELECTED_GROUP_ID to groupB.id))
        val vm3 = createVm(FamilyViewModel::class.java) { FamilyViewModel(repository, staleHandle) }
        val fallbackState = awaitUiState(vm3) { it.activeGroup != null }
        assertEquals(
            "Deleted saved group ID must fall back cleanly to remaining group",
            groupA.id,
            fallbackState.activeGroup?.id
        )
        assertNull(
            "Stale deleted group ID should be cleared from SavedStateHandle",
            staleHandle.get<Long>(FamilyViewModel.KEY_SELECTED_GROUP_ID)
        )
    }

    @Test
    fun widgetLaunchCoordinator_defersWhileLocked_survivesRecreation_executesOnce_andNeverReplays() {
        val coordinator1 = WidgetLaunchRequestCoordinator()
        val launchIntent = Intent().apply {
            putExtra(CoreMetricWidgetProvider.EXTRA_WIDGET_LAUNCH_ACTION, CoreMetricWidgetProvider.LAUNCH_ACTION_AI_MEAL)
            putExtra(CoreMetricWidgetProvider.EXTRA_WIDGET_REQUEST_ID, "widget_req_42")
        }

        assertTrue(coordinator1.enqueueFromIntent(launchIntent, consumeExtra = true))
        // Extra stripped from intent after enqueue
        assertNull(launchIntent.getStringExtra(CoreMetricWidgetProvider.EXTRA_WIDGET_LAUNCH_ACTION))

        // App Lock is active -> action is deferred (not dropped, not consumed)
        assertNull(coordinator1.consumeIfReady(isAppLocked = true))
        assertEquals(CoreMetricWidgetProvider.LAUNCH_ACTION_AI_MEAL, coordinator1.pendingRequest.value?.action)

        // Simulate rotation or process recreation while STILL locked
        val savedBundle = Bundle()
        coordinator1.saveToBundle(savedBundle)
        val coordinator2 = WidgetLaunchRequestCoordinator()
        coordinator2.restoreFromBundle(savedBundle)
        assertEquals(CoreMetricWidgetProvider.LAUNCH_ACTION_AI_MEAL, coordinator2.pendingRequest.value?.action)

        // User unlocks -> executes exactly once
        val consumed = coordinator2.consumeIfReady(isAppLocked = false)
        assertNotNull(consumed)
        assertEquals(CoreMetricWidgetProvider.LAUNCH_ACTION_AI_MEAL, consumed!!.action)
        assertNull(coordinator2.pendingRequest.value)

        // Subsequent consume, bundle restore, or redelivered intent with same requestId NEVER replays
        assertNull(coordinator2.consumeIfReady(isAppLocked = false))
        val postUnlockBundle = Bundle()
        coordinator2.saveToBundle(postUnlockBundle)
        val coordinator3 = WidgetLaunchRequestCoordinator()
        coordinator3.restoreFromBundle(postUnlockBundle)
        assertNull(coordinator3.pendingRequest.value)

        val redeliveredIntent = Intent().apply {
            putExtra(CoreMetricWidgetProvider.EXTRA_WIDGET_LAUNCH_ACTION, CoreMetricWidgetProvider.LAUNCH_ACTION_AI_MEAL)
            putExtra(CoreMetricWidgetProvider.EXTRA_WIDGET_REQUEST_ID, "widget_req_42")
        }
        assertFalse(
            "Redelivered intent with already-consumed requestId must not replay",
            coordinator3.enqueueFromIntent(redeliveredIntent, consumeExtra = true)
        )
        assertNull(coordinator3.pendingRequest.value)
    }

    // =========================================================================
    // TASK 5: Consistent destructive-action confirmation & bounded Undo recovery
    // =========================================================================

    @Test
    fun progressPhotoDelete_cancelPreservesRowAndFile_confirmDeletesBoth() {
        val photosDir = File(context.filesDir, "progress_photos").apply { mkdirs() }
        val photoFile = File(photosDir, "synthetic_front_pose.jpg").apply {
            writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xD9.toByte()))
        }
        val savedPhoto = runBlocking {
            val photoId = repository.addProgressPhoto(
                ProgressPhotoEntity(
                    dateKey = "2026-12-23",
                    filePath = photoFile.absolutePath,
                    pose = "Front",
                    weightKg = 78.0,
                    note = "Synthetic check-in"
                )
            )
            db.nutritionDao().getAllProgressPhotosOnce().first { it.id == photoId }
        }
        val progressVm = createVm(ProgressViewModel::class.java) { ProgressViewModel(repository) }

        var showDialog by mutableStateOf(true)
        var confirmed by mutableStateOf(false)

        composeRule.setContent {
            CoreMetricTheme(darkTheme = true, dynamicColor = false) {
                if (showDialog) {
                    DestructiveConfirmDialog(
                        title = "Delete progress photo?",
                        recordName = "Front photo • Dec 23, 2026",
                        impactSummary = "Permanently deletes this photo entry and private vault file.",
                        confirmLabel = "Delete Photo",
                        dialogTag = "confirm_delete_photo_dialog",
                        confirmButtonTag = "confirm_delete_photo_button",
                        cancelButtonTag = "cancel_delete_photo_button",
                        onConfirm = {
                            showDialog = false
                            confirmed = true
                        },
                        onDismiss = { showDialog = false }
                    )
                }
            }
        }

        // Cancel preserves both DB row and backing file
        composeRule.onNodeWithTag("cancel_delete_photo_button").performClick()
        assertFalse(confirmed)
        assertTrue(photoFile.exists())
        assertEquals(1, runBlocking { db.nutritionDao().getAllProgressPhotosOnce().size })

        // Re-open and confirm -> deletes DB row AND backing managed file
        showDialog = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("confirm_delete_photo_button").performClick()
        assertTrue(confirmed)

        val deleteResult = runBlocking { progressVm.deleteProgressPhotoChecked(savedPhoto, context) }
        assertTrue(deleteResult.isSuccess)
        assertTrue("Managed photo file must be deleted only after confirmation", deleteResult.getOrThrow())
        assertFalse(photoFile.exists())
        assertTrue(runBlocking { db.nutritionDao().getAllProgressPhotosOnce().isEmpty() })
    }

    @Test
    fun wellnessHabitUndo_restoresHabitAndDependentCompletions_handlesRapidDeletesAndExpiry() = runBlocking {
        var fakeClockMs = 1_000_000L
        val habit1Id = db.wellnessDao().upsertHabit(
            HabitEntity(name = "Cold Plunge", category = "Recovery", targetLabel = "3 min")
        )
        val habit2Id = db.wellnessDao().upsertHabit(
            HabitEntity(name = "Zone 2 Walk", category = "Cardio", targetLabel = "30 min")
        )
        // Dependent completion rows attached to habit1
        db.wellnessDao().insertHabitCompletion(HabitCompletionEntity(habitId = habit1Id, dateKey = "2026-12-21"))
        db.wellnessDao().insertHabitCompletion(HabitCompletionEntity(habitId = habit1Id, dateKey = "2026-12-22"))
        db.wellnessDao().insertHabitCompletion(HabitCompletionEntity(habitId = habit1Id, dateKey = "2026-12-23"))

        val wellnessVm = createVm(WellnessViewModel::class.java) {
            WellnessViewModel(
                repository = repository,
                stepSensorManager = StepSensorManager(context),
                healthConnectManager = HealthConnectManager(context),
                deleteUndoWindowMs = 5_000L,
                wallClockNowMs = { fakeClockMs },
                monotonicNowMs = { fakeClockMs }
            )
        }

        // Rapid repeated deletions enqueue both items without dropping the earlier one
        val entry1 = wellnessVm.deleteHabitSuspend(habit1Id)
        val entry2 = wellnessVm.deleteHabitSuspend(habit2Id)
        assertNotNull(entry1)
        assertNotNull(entry2)
        assertEquals(2, wellnessVm.pendingUndoDeletions.value.size)
        assertTrue(db.wellnessDao().getAllHabitsOnce().isEmpty())
        assertTrue(db.wellnessDao().getAllHabitCompletionsOnce().isEmpty())

        // Undo habit1 -> restores habit1 AND all 3 dependent completion rows!
        assertTrue(wellnessVm.undoDeletionSuspend(entry1!!.token))
        val restoredHabits = db.wellnessDao().getAllHabitsOnce()
        val restoredCompletions = db.wellnessDao().getAllHabitCompletionsOnce()
        assertEquals(1, restoredHabits.size)
        assertEquals("Cold Plunge", restoredHabits.first().name)
        assertEquals(3, restoredCompletions.count { it.habitId == habit1Id })

        // Advance synthetic clock past 5s window -> habit2 undo expires and returns false
        fakeClockMs += 6_000L
        assertFalse(
            "Expired undo entry must not restore after window elapses",
            wellnessVm.undoDeletionSuspend(entry2!!.token)
        )
        assertEquals(1, db.wellnessDao().getAllHabitsOnce().size)
    }

    @Test
    fun biometricAndFamilyUndo_restoreDeletedRecordsCleanly() = runBlocking {
        var fakeClockMs = 2_000_000L
        val bioId = repository.addBiometricLog(
            BiometricLogEntity(dateKey = "2026-12-23", weightKg = 79.2, bodyFatPct = 14.8, notes = "DEXA baseline")
        )
        val progressVm = createVm(ProgressViewModel::class.java) {
            ProgressViewModel(
                repository = repository,
                deleteUndoWindowMs = 5_000L,
                wallClockNowMs = { fakeClockMs },
                monotonicNowMs = { fakeClockMs }
            )
        }

        val bioPending = progressVm.deleteBiometricSuspend(bioId)
        assertNotNull(bioPending)
        assertTrue(repository.getAllBiometricsOnce().isEmpty())
        assertTrue(progressVm.undoBiometricDeletionSuspend(bioPending!!.token))
        assertEquals(1, repository.getAllBiometricsOnce().size)
        assertEquals("DEXA baseline", repository.getAllBiometricsOnce().first().notes)

        // Family meal plan & workout goal Undo recovery
        val group = repository.createFamilyGroup("Household", "Dana").getOrThrow()
        repository.saveSharedMealPlan(
            SharedMealPlanEntity(
                groupId = group.id,
                dayOfWeek = "Mon",
                mealSlot = "Dinner",
                title = "Teriyaki Salmon",
                calories = 640,
                proteinG = 48,
                carbsG = 58,
                fatG = 20,
                updatedByName = "Dana"
            )
        )
        repository.saveSharedWorkoutGoal(
            SharedWorkoutGoalEntity(
                groupId = group.id,
                title = "100k Weekly Steps",
                category = "Cardio",
                targetValue = 100000.0,
                currentValue = 45000.0,
                unit = "steps",
                assignedToName = "Everyone",
                updatedByName = "Dana"
            )
        )
        val planId = db.familyDao().getMealPlansForGroupOnce(group.id).first().id
        val goalId = db.familyDao().getWorkoutGoalsForGroupOnce(group.id).first().id

        val familyVm = createVm(FamilyViewModel::class.java) {
            FamilyViewModel(
                repository = repository,
                deleteUndoWindowMs = 5_000L,
                wallClockNowMs = { fakeClockMs },
                monotonicNowMs = { fakeClockMs }
            )
        }

        val deletedPlan = familyVm.deleteMealPlanSuspend(planId)
        val deletedGoal = familyVm.deleteWorkoutGoalSuspend(goalId)
        assertNotNull(deletedPlan)
        assertNotNull(deletedGoal)
        assertTrue(db.familyDao().getMealPlansForGroupOnce(group.id).isEmpty())
        assertTrue(db.familyDao().getWorkoutGoalsForGroupOnce(group.id).isEmpty())

        assertTrue(familyVm.undoDeletionSuspend(deletedGoal!!.token))
        assertTrue(familyVm.undoDeletionSuspend(deletedPlan!!.token))
        assertEquals(1, db.familyDao().getMealPlansForGroupOnce(group.id).size)
        assertEquals(1, db.familyDao().getWorkoutGoalsForGroupOnce(group.id).size)
    }
}
