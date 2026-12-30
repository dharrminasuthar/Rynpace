package app.rynpace.github

import androidx.compose.ui.test.isDisplayed

import app.rynpace.github.ui.progress.chartInk
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.core.app.ActivityOptionsCompat
import app.rynpace.github.ui.settings.DataTransferViewModel
import app.rynpace.github.ui.settings.rememberSettingsDocuments
import androidx.compose.ui.test.performScrollToKey
import app.rynpace.github.ui.settings.SettingsSwitchRow
import app.rynpace.github.ui.settings.PermissionStatusRow
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import app.rynpace.github.ui.components.SegmentedSubTabBar
import app.rynpace.github.ui.components.WeeklyCalendarStrip
import app.rynpace.github.ui.components.AiCoachNudgePill
import app.rynpace.github.ui.components.FoodProductThumbnail
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.rynpace.github.ui.settings.PrivacyCenter
import app.rynpace.github.data.ai.AiVaultState
import androidx.compose.ui.test.assertIsNotEnabled
import app.rynpace.github.data.local.WorkoutSessionEntity
import app.rynpace.github.data.local.WorkoutSetEntity
import app.rynpace.github.data.local.WorkoutSessionWithSets
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.semantics.SemanticsProperties
import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.rynpace.github.data.CoreMetricRepository
import app.rynpace.github.data.MealSlot
import app.rynpace.github.data.local.CoreMetricDatabase
import app.rynpace.github.data.local.NutritionProfileEntity
import app.rynpace.github.data.network.ScannedFoodProduct
import app.rynpace.github.data.platform.HealthConnectManager
import app.rynpace.github.data.platform.NotificationHelper
import app.rynpace.github.data.platform.StepSensorManager
import app.rynpace.github.data.preferences.UserPreferences
import app.rynpace.github.data.preferences.UserPreferencesRepository
import app.rynpace.github.data.preferences.WeightUnit
import app.rynpace.github.ui.components.PermissionPromptHelper
import app.rynpace.github.ui.family.FamilyScreen
import app.rynpace.github.ui.family.FamilyViewModel
import app.rynpace.github.ui.nutrition.FoodDatabaseSearchSheet
import app.rynpace.github.ui.nutrition.FoodSearchState
import app.rynpace.github.ui.settings.OnboardingPermissionsScreen
import app.rynpace.github.ui.settings.SettingsScreen
import app.rynpace.github.ui.theme.CoreMetricTheme
import app.rynpace.github.ui.wellness.WellnessScreen
import app.rynpace.github.ui.wellness.WellnessViewModel
import app.rynpace.github.ui.workout.WorkoutScreen
import app.rynpace.github.ui.workout.WorkoutViewModel
import kotlinx.coroutines.flow.first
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

/**
 * Compose UI regression tests covering visual & interaction criteria for P2 Audits:
 * - Audit 06: Onboarding completes without requesting bundled optional permissions
 * - Audit 08: Search meal slot selector is visible, editable, and passes chosen slot once
 * - Audit 11: FamilyScreen Manage/Delete group dialog Cancel preserves groups; Confirm removes active group
 * - Audit 16: Today screen essentials (log water, remaining calories, start workout) discoverable on compact width + large font + empty data
 * - Audit 17: Settings search queries ('pounds', 'backup', 'reminders') find target sections without auto-activating
 * - Audit 18: Compact 320dp workout set row renders two-line layout with reachable Complete/Delete & persists values across resize
 * - Audit 19: RPE glossary help opens plain-language dialog and dismissing preserves typed weight/reps draft values
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w640dp-h840dp-xhdpi")
class CoreMetricP2AuditsComposeTest {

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
        vmStore = ViewModelStore()
        db = Room.inMemoryDatabaseBuilder(context, CoreMetricDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = CoreMetricRepository(db, FakeOpenFoodFactsApi())
        prefsRepo = UserPreferencesRepository(context)
        PermissionPromptHelper.clearHistoryForTests(context)
        runBlocking {
            prefsRepo.setActiveWorkoutDraftJson("")
        }
    }

    @After
    fun tearDown() {
        // Cancel all ViewModel scopes BEFORE closing Room database to prevent coroutine leaks across tests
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
        PermissionPromptHelper.clearHistoryForTests(context)
        runBlocking {
            prefsRepo.setActiveWorkoutDraftJson("")
        }
        db.close()
    }

    private inline fun <reified T : ViewModel> createScopedVm(crossinline create: () -> T): T {
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <VM : ViewModel> create(modelClass: Class<VM>): VM = create() as VM
        }
        return ViewModelProvider(vmStore, factory)[T::class.java].also { vm ->
            scopeJobs += checkNotNull(vm.viewModelScope.coroutineContext[Job])
        }
    }

    @Test
    fun issue73_largeTextCanFinishGoBackAndSkip() {
        var finishes = 0
        var scale by mutableStateOf(1.5f)
        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale)) {
                CoreMetricTheme { OnboardingPermissionsScreen(onFinishOnboarding = { finishes++ }) }
            }
        }
        fun tap(tag: String) {
            composeRule.onNodeWithTag("onboarding_$tag").performScrollTo().assertIsDisplayed().performClick()
            composeRule.mainClock.advanceTimeBy(600)
        }
        composeRule.onNodeWithTag("choose_goal").performScrollTo().performClick()
        tap("skip_button")
        for (size in listOf(1.5f, 2f)) {
            scale = size
            tap("next_button")
            composeRule.onNodeWithTag("onboarding_step_dot_0").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
            tap("back_button")
            repeat(3) { tap("next_button") }
            tap("start_without_perms_button")
            tap("step_dot_0")
        }
        assertEquals(3, finishes)
    }

    @Test
    @Config(sdk = [29], qualifiers = "w480dp-h320dp-land")
    fun issue143_compactWorkoutSummaryActionsAtDoubleText() = checkSummaryActions()

    @Test
    @Config(sdk = [34], qualifiers = "w800dp-h1280dp")
    fun issue143_expandedWorkoutSummaryActionsAtDoubleText() = checkSummaryActions()

    private fun checkSummaryActions() {
        val session = app.rynpace.github.data.local.WorkoutSessionEntity(
            title = "Long workout name ".repeat(8), dateKey = "2026-04-01",
            startedAtEpochMs = 1L, durationMinutes = 85, totalVolumeKg = 12345.0
        )
        val summary = app.rynpace.github.ui.workout.CompletedWorkoutSummary(
            app.rynpace.github.data.local.WorkoutSessionWithSets(session, emptyList()),
            listOf("Bench press", "Deadlift"), 230, false
        )
        var shared = 0
        var dismissed = 0
        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                CoreMetricTheme {
                    app.rynpace.github.ui.workout.PostWorkoutSummaryDialog(
                        summary, UserPreferences(), onShareCard = { shared++ }, onDismiss = { dismissed++ }
                    )
                }
            }
        }
        composeRule.onNodeWithTag("post_workout_share_card_button").performScrollTo().assertIsDisplayed().performClick()
        composeRule.runOnIdle { assertEquals(0, shared) }
        composeRule.onNodeWithTag("confirm_share_workout").assertIsDisplayed().performClick()
        composeRule.runOnIdle {
            assertEquals(1, shared)
            assertEquals(0, dismissed)
        }
        composeRule.onNodeWithTag("post_workout_done_button").performScrollTo().assertIsDisplayed().performClick()
        composeRule.runOnIdle {
            assertEquals(1, shared)
            assertEquals(1, dismissed)
        }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w480dp-h320dp-land")
    fun issue143_manualFoodAndSundayReachableAtDoubleText() {
        var days by mutableStateOf(setOf(1))
        var showDialog by mutableStateOf(false)
        var saved = false
        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                CoreMetricTheme {
                    app.rynpace.github.ui.reminders.ReminderWeekdaySelectorRow(days, { days = it }, Modifier.width(240.dp))
                    if (showDialog) {
                        app.rynpace.github.ui.nutrition.AddManualFoodDialog(MealSlot.entries.first(), { showDialog = false }) {
                            name, _, _, _, _, _, _, _, sodium -> saved = name == "Oats" && sodium == 12.0
                        }
                    }
                }
            }
        }
        composeRule.onNodeWithTag("reminder_day_7").assertIsDisplayed().performClick()
        assertTrue(7 in days)
        showDialog = true
        composeRule.onNodeWithText("Food Name").performScrollTo().performTextInput("Oats")
        composeRule.onNodeWithTag("manual_food_details").performScrollTo().performClick()
        composeRule.onNodeWithText("Sodium (mg)").performScrollTo().performTextInput("12")
        composeRule.onNodeWithText("Cancel").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Save food note").performScrollTo().assertIsDisplayed().performClick()
        assertTrue(saved)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w320dp-h600dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun issue144_longPlateStackHasScrollableEndAndLegend() {
        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                CoreMetricTheme { app.rynpace.github.ui.workout.BarbellPlateCalculatorDialog(initialWeightKg = 420.0, onDismiss = {}) }
            }
        }
        composeRule.onNodeWithTag("plate_7").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Each side:", substring = true).performScrollTo().assertIsDisplayed()
        recordScreenshot("plate-stack") {
            checkNotNull(org.robolectric.shadows.ShadowDialog.getLatestDialog().window).decorView
        }
        composeRule.onNodeWithText("Done").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("plate_calc_weight_input").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("plate_calc_weight_input").performTextInput("999999999999")
        composeRule.onNodeWithText("Enter 20 to 5000", substring = true).assertExists()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h760dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun issue144_allProductBadgesWrapBelowALongTitle() {
        lateinit var view: android.view.View
        composeRule.setContent {
            view = androidx.compose.ui.platform.LocalView.current
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.5f)) {
                CoreMetricTheme(dynamicColor = false) {
                    Box(Modifier.width(360.dp).verticalScroll(rememberScrollState())) {
                        app.rynpace.github.ui.nutrition.YukaProductInspectionView(
                            product = ScannedFoodProduct("0123456789012", "Whole grain almond & oat breakfast", "Example Foods",
                                40.0, 340.0, 10.0, 50.0, 7.0, nutriScoreGrade = "B", novaGroup = 3, isOrganic = true),
                            alternatives = emptyList(), loadingAlternatives = false, dietaryAlerts = emptySet(),
                            initialMealSlot = MealSlot.BREAKFAST, onSelectAlternative = {}, returningToSearch = false,
                            onScanAnother = {}, onConfirmLog = { _, _, _ -> })
                    }
                }
            }
        }
        composeRule.onNodeWithText("Nutri-Score B").assertIsDisplayed()
        composeRule.onNodeWithText("NOVA 3").assertIsDisplayed()
        recordScreenshot("food-badges") { view }
        composeRule.onNodeWithText("136 kcal").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Calories").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [29, 34], qualifiers = "w432dp-h880dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun issue71_142_145_textWeightsAndThemePairsFollowLiveSelection() {
        var mode by mutableStateOf(0)
        lateinit var root: android.view.View
        lateinit var palette: androidx.compose.material3.ColorScheme
        composeRule.setContent {
            root = androidx.compose.ui.platform.LocalView.current
            CoreMetricTheme(darkTheme = mode % 2 == 1, dynamicColor = mode >= 2) {
                palette = MaterialTheme.colorScheme
                Surface(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text("Weekly activity", style = MaterialTheme.typography.headlineLarge)
                        SegmentedSubTabBar(listOf("Overview", "Details"), 0, {})
                        WeeklyCalendarStrip("2026-03-04", onSelectDateKey = {})
                        AiCoachNudgePill("AI Coach", "Review your sharing preferences", {})
                        FoodProductThumbnail(null, "Food")
                        Text("No weight recorded", color = palette.onSurfaceVariant)
                        Text("Enter a valid serving", color = palette.error)
                        androidx.compose.material3.Button(onClick = {}, enabled = false) { Text("Save changes") }
                        for (font in listOf(app.rynpace.github.ui.theme.DisplayFontFamily,
                            app.rynpace.github.ui.theme.BodyFontFamily, app.rynpace.github.ui.theme.TelemetryMonoFontFamily)) {
                            for (weight in listOf(400, 500, 600, 700)) {
                                Text("$weight   CoreMetric 012345 kg", fontWeight = FontWeight(weight),
                                    fontFamily = font, fontSize = 18.sp, lineHeight = 24.sp)
                            }
                        }
                    }
                }
            }
        }
        val sdk = android.os.Build.VERSION.SDK_INT
        val modes = if (sdk >= 31) listOf("light", "dark", "dynamic-light", "dynamic-dark") else listOf("light", "dark")
        val failures = mutableListOf<String>()
        for ((index, label) in modes.withIndex()) {
            composeRule.runOnIdle { mode = index }
            composeRule.waitForIdle()
            recordScreenshot("theme-$sdk-$label") { root }
            with(palette) {
                fun measure(role: String, ink: androidx.compose.ui.graphics.Color,
                    paper: androidx.compose.ui.graphics.Color, min: Double = 4.5) {
                    val bg = paper.compositeOver(surface).toArgb()
                    val fg = ink.compositeOver(paper.compositeOver(surface)).toArgb()
                    val ratio = androidx.core.graphics.ColorUtils.calculateContrast(fg, bg)
                    println("PAIR $sdk $label $role ${fg.toUInt().toString(16)} ${bg.toUInt().toString(16)} $ratio")
                    if (ratio < min) failures.add("$sdk $label $role $ratio")
                }
                measure("body", onSurface, surface)
                measure("muted", onSurfaceVariant, surface)
                measure("dock", onSurfaceVariant, surfaceContainer)
                measure("selection", onPrimary, primary)
                measure("subtab", onSurfaceVariant, surfaceVariant.copy(alpha = 0.85f))
                measure("coach", onPrimaryContainer, primaryContainer)
                measure("placeholder", onSurfaceVariant, surfaceVariant, 3.0)
                measure("error", error, surface)
                measure("outline", outline, surface, 3.0)
                measure("accent", primary, surface)
                measure("secondary", secondary, surface)
                measure("tertiary", tertiary, surface)
                measure("chart-weight-target", chartInk(tertiary), surface)
                measure("chart-active-volume", chartInk(secondary), surface)
                measure("chart-inactive-volume", chartInk(secondary).copy(alpha = 0.88f), surface, 3.0)
                measure("chart-active-calories", chartInk(primary), surface)
                measure("chart-inactive-calories", chartInk(primary).copy(alpha = 0.88f), surface, 3.0)
                measure("chart-focus", surface, chartInk(primary), 3.0)
                measure("chart-grid", outline, surface, 3.0)
            }
        }
        assertTrue(failures.joinToString(), failures.isEmpty())
    }

    @Test
    @Config(sdk = [34], qualifiers = "ar-rXB-w360dp-h720dp")
    fun issue74_weekNavigationRespectsDirectionAndDecimalComma() {
        var direction by mutableStateOf(LayoutDirection.Rtl)
        var selected by mutableStateOf("2026-03-02")
        composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction,
                LocalDensity provides Density(LocalDensity.current.density, 1.5f)) {
                CoreMetricTheme {
                    Column {
                        WeeklyCalendarStrip(selected, onSelectDateKey = { selected = it })
                        SegmentedSubTabBar(listOf("Longer meal diary label", "Extended settings"), 0, {})
                    }
                }
            }
        }
        for (d in listOf(LayoutDirection.Rtl, LayoutDirection.Ltr)) {
            composeRule.runOnIdle { direction = d }
            composeRule.waitForIdle()
            val first = composeRule.onNodeWithTag("week_strip_2026-03-02")
            val last = composeRule.onNodeWithTag("week_strip_2026-03-08")
            assertEquals(d == LayoutDirection.Rtl, first.fetchSemanticsNode().boundsInRoot.left >
                last.fetchSemanticsNode().boundsInRoot.left)
            last.assertIsDisplayed().performClick()
            composeRule.runOnIdle { assertEquals("2026-03-08", selected) }
            first.performClick()
        }
        assertEquals(app.rynpace.github.ui.workout.WorkoutDraftMath.parseCompleteWeightToKg("72.5", WeightUnit.KG),
            app.rynpace.github.ui.workout.WorkoutDraftMath.parseCompleteWeightToKg("72,5", WeightUnit.KG))
        assertEquals(1.5, app.rynpace.github.ui.nutrition.recipePortion("1,5")!!, 0.0)
    }

    @Test
    @Config(qualifiers = "en-rXA-w360dp-h700dp")
    fun issue74_expandedWeekUsesStableDatesAndCanSelectEveryDay() {
        var selected by mutableStateOf("2026-03-04")
        composeRule.setContent {
            CoreMetricTheme {
                Column {
                    WeeklyCalendarStrip(selected, onSelectDateKey = { selected = it })
                    SegmentedSubTabBar(listOf("[!! Extended meal history !!]", "[!! Previous entries !!]"), 0, {})
                }
            }
        }
        for (day in 2..8) {
            val date = "2026-03-0$day"
            composeRule.onNodeWithTag("week_strip_$date").assertIsDisplayed().performClick()
            composeRule.runOnIdle { assertEquals(date, selected) }
        }
        assertEquals("2026-03-09", app.rynpace.github.data.CoreMetricDomain.shiftDateKey(selected, 1))
    }

    @Test
    @Config(qualifiers = "fr-rFR-w360dp-h720dp")
    fun issue74_decimalCommaFoodAndWeightUseCanonicalValues() {
        var grams = 0.0
        var salt = 0.0
        composeRule.setContent {
            CoreMetricTheme {
                app.rynpace.github.ui.nutrition.AddManualFoodDialog(MealSlot.entries.first(), {}) {
                    _, serving, _, _, _, _, _, _, sodium ->
                    grams = serving
                    salt = sodium
                }
            }
        }
        composeRule.onNodeWithText("Food Name").performScrollTo().performTextInput("Crème brûlée")
        composeRule.onNodeWithText("Portion in grams (optional)").performScrollTo().performTextClearance()
        composeRule.onNodeWithText("Portion in grams (optional)").performScrollTo().performTextInput("123,5")
        composeRule.onNodeWithTag("manual_food_details").performScrollTo().performClick()
        composeRule.onNodeWithText("Sodium (mg)").performScrollTo().performTextInput("12,75")
        composeRule.onNodeWithText("Save food note").performScrollTo().performClick()
        assertEquals(123.5, grams, 0.0)
        assertEquals(12.75, salt, 0.0)
        assertEquals(app.rynpace.github.ui.workout.WorkoutDraftMath.parseCompleteWeightToKg("72.5", WeightUnit.KG),
            app.rynpace.github.ui.workout.WorkoutDraftMath.parseCompleteWeightToKg("72,5", WeightUnit.KG))
    }

    private fun recordScreenshot(name: String, root: () -> android.view.View) {
        val dir = System.getenv("COREMETRIC_SCREENSHOT_DIR") ?: return
        composeRule.runOnIdle {
            val view = root()
            val image = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
            try {
                view.draw(android.graphics.Canvas(image))
                java.io.File(dir, "$name.png").outputStream().use { out ->
                    check(image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out))
                }
            } finally {
                image.recycle()
            }
        }
    }

    @Test
    fun issue69_onboardingStillCompletesWithMotionDisabled() {
        val key = android.provider.Settings.Global.ANIMATOR_DURATION_SCALE
        val old = android.provider.Settings.Global.getFloat(context.contentResolver, key, 1f)
        try {
            android.provider.Settings.Global.putFloat(context.contentResolver, key, 0f)
            audit06_onboardingCompletesWithoutRequestingOptionalPermissions()
        } finally {
            android.provider.Settings.Global.putFloat(context.contentResolver, key, old)
        }
    }

    @Test
    fun audit06_onboardingCompletesWithoutRequestingOptionalPermissions() {
        var finished = false
        composeRule.setContent {
            CoreMetricTheme(darkTheme = true, dynamicColor = false) {
                OnboardingPermissionsScreen(
                    onFinishOnboarding = { finished = true }
                )
            }
        }

        // Step 1 -> Step 2 -> Step 3 -> Step 4
        composeRule.onNodeWithTag("choose_goal").performScrollTo().performClick()
        composeRule.onNodeWithTag("onboarding_next_button").performClick()
        composeRule.onNodeWithTag("onboarding_next_button").performClick()
        composeRule.onNodeWithTag("onboarding_next_button").performClick()

        composeRule.onNodeWithTag("onboarding_jit_permissions_note").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("onboarding_start_without_perms_button").performClick()

        assertTrue("Onboarding must finish cleanly without optional runtime permissions", finished)
    }

    @Test
    fun audit08_searchSheetShowsEditableMealSlotAndSavesSelectedSlot() {
        val sampleProduct = ScannedFoodProduct(
            barcode = "0123456789012",
            name = "Wild Salmon Fillet",
            brand = "NordicCatch",
            defaultServingG = 100.0,
            kcalPer100g = 208.0,
            proteinPer100g = 20.0,
            carbsPer100g = 0.0,
            fatPer100g = 13.0
        )
        var capturedSlot: MealSlot? = null
        var callbackCount = 0

        composeRule.setContent {
            CoreMetricTheme(darkTheme = true, dynamicColor = false) {
                FoodDatabaseSearchSheet(
                    searchState = FoodSearchState.Results("salmon", listOf(sampleProduct)),
                    initialMealSlot = MealSlot.BREAKFAST,
                    onSearch = {},
                    onInspectProduct = { _, slot ->
                        capturedSlot = slot
                        callbackCount++
                    }
                )
            }
        }

        composeRule.onNodeWithTag("search_selected_meal_slot_label")
            .assertTextContains("Breakfast", substring = true)

        composeRule.onNodeWithTag("search_meal_slot_chip_dinner").performClick()
        composeRule.onNodeWithTag("search_selected_meal_slot_label")
            .assertTextContains("Dinner", substring = true)

        composeRule.onNodeWithText("Wild Salmon Fillet", substring = true).performClick()

        assertEquals(MealSlot.DINNER, capturedSlot)
        assertEquals(1, callbackCount)
    }

    @Test
    fun audit11_familyScreenManageGroupCancelPreservesAndConfirmDeletes() {
        runBlocking {
            repository.createFamilyGroup("House Alpha", "Alex").getOrThrow()
            repository.createFamilyGroup("House Beta", "Sam").getOrThrow()
        }
        val vm = createScopedVm { FamilyViewModel(repository) }

        composeRule.setContent {
            CoreMetricTheme(darkTheme = true, dynamicColor = false) {
                FamilyScreen(
                    viewModel = vm,
                    onOpenSettings = {},
                    onShowMessage = {}
                )
            }
        }

        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("family_transfer_help").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("family_transfer_help")
            .assertTextContains("Codes work only on this device", substring = true)
            .assertTextContains("Changes do not sync", substring = true)
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("manage_family_group_button").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onAllNodes(hasScrollAction()).onFirst()
            .performScrollToNode(hasTestTag("manage_family_group_button"))
        composeRule.onNodeWithTag("manage_family_group_button").performClick()
        composeRule.onNodeWithTag("family_manage_group_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("family_delete_group_name").assertIsDisplayed()
        composeRule.onNodeWithTag("family_delete_members_count").assertIsDisplayed()
        composeRule.onNodeWithTag("family_delete_export_first_button").assertExists()
        composeRule.onNodeWithTag("cancel_delete_family_group_button").performClick()

        assertEquals(2, runBlocking { repository.observeFamilyGroups().first().size })

        composeRule.onNodeWithTag("manage_family_group_button").performClick()
        composeRule.onNodeWithTag("confirm_delete_family_group_button").performClick()

        composeRule.waitUntil(5_000) {
            runBlocking { repository.observeFamilyGroups().first().size == 1 }
        }
        assertEquals(1, runBlocking { repository.observeFamilyGroups().first().size })
    }

    @Test
    fun audit16_todayScreenEssentialsDiscoverableOnCompactWidthAndLargeFontWithEmptyData() {
        val wellnessVm = createScopedVm {
            WellnessViewModel(
                repository = repository,
                stepSensorManager = StepSensorManager(context),
                healthConnectManager = HealthConnectManager(context),
                prefsRepo = prefsRepo
            )
        }

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density = baseDensity.density, fontScale = 1.35f)) {
                CoreMetricTheme(darkTheme = true, dynamicColor = false) {
                    Box(modifier = Modifier.width(320.dp)) {
                        WellnessScreen(
                            viewModel = wellnessVm,
                            muscleRecovery = emptyList(),
                            prefs = UserPreferences(),
                            onOpenSettings = {},
                            onJumpToTrain = {},
                            onJumpToFuel = {},
                            onShowMessage = {}
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithTag("today_essentials_card").assertIsDisplayed()
        val cardBounds = composeRule.onNodeWithTag("today_essentials_card").fetchSemanticsNode().boundsInRoot
        val calNode = composeRule.onNodeWithTag("today_remaining_calories_text", useUnmergedTree = true).fetchSemanticsNode()
        assertTrue(
            "today_remaining_calories_text must have visible bounds inside card (card=$cardBounds, cal=${calNode.boundsInRoot})",
            calNode.boundsInRoot.width > 0f && calNode.boundsInRoot.height > 0f && calNode.boundsInRoot.top < cardBounds.bottom
        )
        composeRule.onNodeWithTag("today_remaining_calories_text", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("today_summary_workout_tile").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("today_quick_log_meal_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("today_quick_add_water_button").performScrollTo().assertIsDisplayed()
        composeRule.onAllNodes(hasScrollAction()).onFirst()
            .performScrollToNode(hasTestTag("today_insights_expand_toggle"))
        composeRule.onNodeWithTag("today_insights_expand_toggle").assertIsDisplayed()
    }

    @Test
    fun issue140_rapidConfirmationCanOnlyDeleteTheCurrentSelectionOnce() {
        var id by mutableStateOf(7)
        val calls = mutableListOf<Int>()
        composeRule.setContent {
            CoreMetricTheme {
                val current = id
                val request = app.rynpace.github.ui.confirmRemoval(current, "Record $current") { calls.add(current) }
                androidx.compose.material3.Button(onClick = request) { Text("Remove entry") }
            }
        }
        composeRule.onNodeWithText("Remove entry").performClick()
        composeRule.onNodeWithText("Remove Record 7?").assertIsDisplayed()
        composeRule.runOnIdle { id = 8 }
        composeRule.onNodeWithTag("removal_confirm").assertDoesNotExist()
        composeRule.onNodeWithText("Remove entry").performClick()
        val confirm = composeRule.onNodeWithTag("removal_confirm").fetchSemanticsNode()
            .config[androidx.compose.ui.semantics.SemanticsActions.OnClick].action!!
        composeRule.runOnIdle {
            confirm()
            confirm()
        }
        composeRule.waitForIdle()
        assertEquals(listOf(8), calls)
    }

    @Test
    fun issue52_settingsRowsPresentStatusAndExposeOneSwitchAction() {
        var enabled by mutableStateOf(false)
        var calls = 0
        composeRule.setContent {
            CoreMetricTheme {
                Column {
                    PermissionStatusRow("Steps", enabled)
                    SettingsSwitchRow("Step tracking", "Count on this device", enabled, testTag = "isolated_switch") {
                        calls++
                        enabled = it
                    }
                }
            }
        }
        composeRule.onNodeWithText("Not granted").assertIsDisplayed()
        composeRule.onNodeWithTag("isolated_switch").performClick()
        composeRule.onNodeWithText("Allowed").assertIsDisplayed()
        assertEquals(1, calls)
    }

    @Test
    fun issue131_resultDeliveredWhileSettingsLockedWritesOnceAfterReturn() {
        val coordinator = createScopedVm { DataTransferViewModel() }
        val helper = NotificationHelper(context)
        var locked by mutableStateOf(false)
        val writes = java.util.concurrent.atomic.AtomicInteger()
        var requests = 0
        var request = -1
        val registry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>,
                input: I, options: ActivityOptionsCompat?) {
                check(contract.createIntent(context, input).action == android.content.Intent.ACTION_CREATE_DOCUMENT)
                request = requestCode
                requests++
            }
        }
        val owner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry: ActivityResultRegistry = registry
        }
        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                val picker = rememberSettingsDocuments(coordinator) {}
                if (!locked) {
                    CoreMetricTheme {
                        SettingsScreen(
                            prefs = UserPreferences(), prefsRepo = prefsRepo, notificationHelper = helper,
                            nutritionProfile = NutritionProfileEntity(), stepGoal = 10_000,
                            onSaveNutritionTargets = { _, _, _, _, _ -> }, onSaveStepGoal = {},
                            onExportBackupJson = { Result.success("{}") },
                            onRestoreBackupJson = { _, _ -> Result.failure(UnsupportedOperationException()) },
                            transferCoordinator = coordinator, documentPicker = picker, onBack = {}
                        )
                    }
                }
            }
        }
        val uri = android.net.Uri.parse("content://synthetic/fixture.csv")
        composeRule.runOnIdle {
            check(coordinator.exportCsv("Fixture", "fixture.csv", { "abc" }, null) { destination, text ->
                check(destination == uri && text == "abc")
                writes.incrementAndGet()
            })
        }
        composeRule.waitUntil(20000) { request >= 0 }
        composeRule.runOnIdle { locked = true }
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            registry.dispatchResult(request, android.app.Activity.RESULT_OK, android.content.Intent().setData(uri))
        }
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            assertEquals(0, writes.get())
            assertEquals(uri, coordinator.documents.result?.uri)
            locked = false
        }
        // Flush the restored composition and the main-dispatcher continuation
        // of the suspended destination request, independent of the frame clock.
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            org.junit.Assert.assertNull(coordinator.documents.result)
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
        }
        composeRule.waitUntil(30000) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            !coordinator.isBusy
        }
        assertEquals(coordinator.state.value.toString(), 1, writes.get())
        composeRule.runOnIdle { locked = true }
        composeRule.waitForIdle()
        composeRule.runOnIdle { locked = false }
        composeRule.waitForIdle()
        assertEquals(1, writes.get())
        assertEquals(1, requests)
    }

    @Test
    fun issue47_resetRequiresConfirmationAndCanRetryRefusal() {
        var requests = 0
        composeRule.setContent {
            CoreMetricTheme(darkTheme = true, dynamicColor = false) {
                PrivacyCenter(false, 0, false, AiVaultState(), 0, {}, {}, {}, {},
                    clearLocal = { requests++; false })
            }
        }
        fun press(tag: String) { composeRule.onNodeWithTag(tag).performScrollTo().performClick() }
        press("reset_open")
        composeRule.onNodeWithTag("reset_submit").assertIsNotEnabled()
        press("reset_cancel")
        assertEquals(0, requests)
        press("reset_open")
        repeat(2) {
            composeRule.onNodeWithTag("reset_phrase").performScrollTo().performTextInput("DELETE")
            press("reset_submit")
            composeRule.onNodeWithTag("reset_submit").assertIsNotEnabled()
        }
        assertEquals(2, requests)
    }

    @Test
    fun audit17_settingsSearchFindsSynonymsAndNavigatesWithoutAutoActivating() {
        val notificationHelper = NotificationHelper(context)
        val initialPrefs = UserPreferences(weightUnit = WeightUnit.KG, notificationsEnabled = true)

        composeRule.setContent {
            CoreMetricTheme(darkTheme = true, dynamicColor = false) {
                SettingsScreen(
                    prefs = initialPrefs,
                    prefsRepo = prefsRepo,
                    notificationHelper = notificationHelper,
                    nutritionProfile = NutritionProfileEntity(),
                    stepGoal = 10_000,
                    onSaveNutritionTargets = { _, _, _, _, _ -> },
                    onSaveStepGoal = {},
                    onExportBackupJson = { Result.success("{}") },
                    onRestoreBackupJson = { _, _ -> Result.failure(UnsupportedOperationException()) },
                    onBack = {}
                )
            }
        }

        composeRule.onNodeWithTag("privacy_open").performClick()
        composeRule.onNodeWithTag("privacy_app_info").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("privacy_backup_restore").performScrollTo().performClick()
        composeRule.onNodeWithTag("settings_section_backup_restore").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_back_button").performClick()
        composeRule.onNodeWithTag("settings_search_input").performTextInput("pounds")
        composeRule.onNodeWithTag("settings_search_result_units_weight").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("settings_section_units_measurements").assertIsDisplayed()
        assertEquals(WeightUnit.KG, runBlocking { prefsRepo.preferencesFlow.first().weightUnit })

        composeRule.onNodeWithTag("settings_back_button").performClick()
        composeRule.onNodeWithTag("settings_search_input").performTextClearance()
        composeRule.onNodeWithTag("settings_search_input").performTextInput("backup")
        composeRule.onNodeWithTag("settings_search_result_backup_restore").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("settings_section_backup_restore").assertIsDisplayed()

        composeRule.onNodeWithTag("settings_back_button").performClick()
        composeRule.onNodeWithTag("settings_search_input").performTextClearance()
        composeRule.onNodeWithTag("settings_search_input").performTextInput("reminders")
        composeRule.onNodeWithTag("settings_search_result_reminders_notifications").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("settings_section_notifications_reminders").assertIsDisplayed()
    }

    @Test
    fun audit18And19_compactTwoLineSetLayoutPreservesDraftAcrossResizeAndGlossaryHelp() {
        val workoutVm = createScopedVm { WorkoutViewModel(repository, prefsRepo, draftDebounceMs = 0L) }
        // Build a real editable draft synchronously, without waiting on a history query
        // while driving the paused animation clock. Prefill is covered in the ViewModel tests.
        workoutVm.clonePastWorkout(
            WorkoutSessionWithSets(
                WorkoutSessionEntity(1, "Push Session", "2026-04-05", 1L, 30),
                listOf(WorkoutSetEntity(1, 1, "Bench Press", "Chest", 1, 60.0, 10))
            ),
            WeightUnit.KG
        )
        val exerciseId = workoutVm.activeWorkout.value.exercises.first().localId
        val setId = workoutVm.activeWorkout.value.exercises.first().sets.first().localId

        var simple by mutableStateOf(false)
        var containerWidth by mutableStateOf(320.dp)
        var textScale by mutableStateOf(1f)

        // Pause autoAdvance so active workout's elapsed timer ticker does not block Compose idling
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CoreMetricTheme(darkTheme = true, dynamicColor = false) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, textScale)) {
                    Box(modifier = Modifier.width(containerWidth).fillMaxSize()) {
                        WorkoutScreen(
                            viewModel = workoutVm,
                            prefs = UserPreferences(weightUnit = WeightUnit.KG, simpleSetEntry = simple),
                            onOpenSettings = {},
                            onToggleRestVibration = {},
                            onToggleVoiceCues = {},
                            onVibrateTap = {},
                            onShowMessage = {}
                        )
                    }
                }
            }
        }
        composeRule.mainClock.advanceTimeByFrame()

        // Scroll directly to the keyed lazy item. With the test clock paused a
        // scroll-to-descendant loop can request the same frame indefinitely.
        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToKey(exerciseId)
        composeRule.mainClock.advanceTimeBy(500)
        // Scroll to the compact set row and verify two-line layout + decimal weight + 3-digit reps + RPE + Complete/Delete
        composeRule.onNodeWithTag("compact_set_row_$setId").performScrollTo()
        composeRule.mainClock.advanceTimeBy(250)

        composeRule.onNodeWithTag("compact_set_row_$setId").assertIsDisplayed()
        composeRule.onNodeWithTag("set_weight_input_$setId").performTextClearance()
        composeRule.onNodeWithTag("set_weight_input_$setId").performTextInput("102.5")
        composeRule.onNodeWithTag("set_reps_input_$setId").performTextClearance()
        composeRule.onNodeWithTag("set_reps_input_$setId").performTextInput("100")
        composeRule.mainClock.advanceTimeByFrame()

        composeRule.onNodeWithTag("set_rpe_button_$setId").assertIsDisplayed()
        composeRule.onNodeWithTag("set_complete_button_$setId").assertIsDisplayed()
        composeRule.onNodeWithTag("set_delete_button_$setId").assertIsDisplayed()

        composeRule.onNodeWithTag("set_weight_input_$setId")
            .assertContentDescriptionContains("Bench Press, set 1, weight in kilograms", substring = true)
        composeRule.onNodeWithTag("set_reps_input_$setId")
            .assertContentDescriptionContains("Bench Press, set 1, repetitions")
        val kind = composeRule.onNodeWithTag("set_type_badge_$setId")
        for (name in listOf("Normal", "Warm-up", "Drop set", "To failure")) {
            assertEquals(name, kind.fetchSemanticsNode().config[SemanticsProperties.StateDescription])
            kind.performClick()
            composeRule.mainClock.advanceTimeByFrame()
        }
        // Audit 19: Tap RPE glossary help button -> dialog shows plain-language definition & dismissing preserves typed draft
        composeRule.onNodeWithTag("workout_glossary_help_rpe_$exerciseId").performScrollTo()
        composeRule.mainClock.advanceTimeBy(250)
        composeRule.onNodeWithTag("workout_glossary_help_rpe_$exerciseId").assertIsDisplayed().performClick()
        // A dialog gets its own root. One frame does not guarantee it has been placed.
        composeRule.waitUntil(5_000) {
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.onNodeWithTag("fitness_glossary_dialog").isDisplayed()
        }
        composeRule.onNodeWithTag("fitness_glossary_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("glossary_selected_term_title").assertTextContains("Rate of Perceived Exertion", substring = true)
        composeRule.onNodeWithTag("glossary_dismiss_button").performClick()
        composeRule.mainClock.advanceTimeByFrame()

        val setAfterGlossary = workoutVm.activeWorkout.value.exercises.first().sets.first()
        assertEquals("102.5", setAfterGlossary.weightKg)
        assertEquals("100", setAfterGlossary.reps)
        assertFalse(setAfterGlossary.rpe.isNotBlank())

        simple = true
        composeRule.mainClock.advanceTimeBy(500)
        composeRule.onNodeWithText("Show set types and effort").assertExists()
        composeRule.onNodeWithTag("set_rpe_button_$setId").assertDoesNotExist()
        composeRule.onNodeWithTag("set_type_badge_$setId").assertDoesNotExist()
        composeRule.onNodeWithTag("set_reps_input_$setId").performScrollTo()
        composeRule.mainClock.advanceTimeBy(250)
        composeRule.onNodeWithTag("set_reps_input_$setId").assertIsDisplayed()
        composeRule.onNodeWithTag("set_weight_input_$setId").assertIsDisplayed()
        simple = false
        composeRule.mainClock.advanceTimeBy(500)
        composeRule.onNodeWithText("Use simple set entry").assertExists()
        composeRule.onNodeWithTag("set_rpe_button_$setId").assertExists()
        composeRule.onNodeWithTag("set_type_badge_$setId").assertExists()
        assertEquals(setAfterGlossary, workoutVm.activeWorkout.value.exercises.first().sets.first())

        // Verify the actual clickable bounds and keep all inputs reachable at 150% and 200%.
        for (scale in listOf(1f, 1.5f, 2f)) {
            textScale = scale
            composeRule.mainClock.advanceTimeBy(500)
            for (target in listOf("type_badge", "rpe_button", "complete_button", "delete_button")) {
                val control = composeRule.onNodeWithTag("set_${target}_$setId")
                control.performScrollTo()
                composeRule.mainClock.advanceTimeBy(150)
                control.assertIsDisplayed().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
            }
            composeRule.onNodeWithTag("set_weight_input_$setId").performScrollTo().assertTextContains("102.5")
            composeRule.onNodeWithTag("set_reps_input_$setId").performScrollTo().assertTextContains("100")
        }
        val complete = composeRule.onNodeWithTag("set_complete_button_$setId")
        complete.performScrollTo()
        composeRule.mainClock.advanceTimeBy(300)
        complete.performTouchInput { click(Offset(width - 2f, height / 2f)) }
        composeRule.mainClock.advanceTimeBy(300)
        complete.assertIsOn().performClick()
        composeRule.mainClock.advanceTimeBy(300)
        complete.assertIsOff()
        textScale = 1f
        // Audit 18: Resize to 600.dp expanded width -> switches to expanded row and preserves entered values
        containerWidth = 600.dp
        // Finish the dialog exit and resize before resolving the same exercise card.
        composeRule.mainClock.advanceTimeBy(500)
        composeRule.onNodeWithTag("expanded_set_row_$setId").performScrollTo()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.onNodeWithTag("expanded_set_row_$setId").assertIsDisplayed()
        workoutVm.addSet(exerciseId)
        composeRule.mainClock.advanceTimeByFrame()
        val second = workoutVm.activeWorkout.value.exercises.first().sets.last().localId
        composeRule.mainClock.advanceTimeBy(300)
        composeRule.onNodeWithTag("set_weight_input_$second").performScrollTo()
        composeRule.onNodeWithTag("set_weight_input_$second")
            .assertContentDescriptionContains("Bench Press, set 2, weight in kilograms", substring = true)
        composeRule.onNodeWithTag("set_complete_button_$second")
            .assertIsOff()
            .assertContentDescriptionContains("Bench Press, set 2, completed")
        assertEquals("102.5", workoutVm.activeWorkout.value.exercises.first().sets.first().weightKg)
        assertEquals("100", workoutVm.activeWorkout.value.exercises.first().sets.first().reps)
    }
}
