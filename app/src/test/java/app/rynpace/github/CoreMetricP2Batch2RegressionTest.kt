package app.rynpace.github

import app.rynpace.github.ui.settings.PendingDocument
import app.rynpace.github.ui.settings.SettingsFile
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.CoreMetricRepository
import app.rynpace.github.data.CsvColumnMappingOverride
import app.rynpace.github.data.CsvDateOrder
import app.rynpace.github.data.CsvDuplicateHandling
import app.rynpace.github.data.CsvDurationParseResult
import app.rynpace.github.data.CsvDurationParser
import app.rynpace.github.data.CsvExportHelper
import app.rynpace.github.data.CsvFormatException
import app.rynpace.github.data.CsvRecordReader
import app.rynpace.github.data.FitnessMigrationImporter
import app.rynpace.github.data.MealSlot
import app.rynpace.github.data.WorkoutDurationProvenance
import app.rynpace.github.data.local.CoreMetricDatabase
import app.rynpace.github.data.local.FoodLogEntity
import app.rynpace.github.data.local.FoodServingType
import app.rynpace.github.data.local.WorkoutSessionEntity
import app.rynpace.github.data.local.WorkoutSetEntity
import app.rynpace.github.data.local.isCalorieOnly
import app.rynpace.github.data.network.OpenFoodFactsApi
import app.rynpace.github.data.network.OpenFoodFactsNutriments
import app.rynpace.github.data.network.OpenFoodFactsProduct
import app.rynpace.github.data.network.OpenFoodFactsResponse
import app.rynpace.github.data.network.OpenFoodFactsSearchResponse
import app.rynpace.github.data.platform.BackupRestoreManager
import app.rynpace.github.data.preferences.UserPreferencesRepository
import app.rynpace.github.ui.nutrition.FoodSearchState
import app.rynpace.github.ui.nutrition.NutritionCopyDateHelper
import app.rynpace.github.ui.nutrition.NutritionViewModel
import app.rynpace.github.ui.settings.DataTransferCompletion
import app.rynpace.github.ui.settings.DataTransferKind
import app.rynpace.github.ui.settings.DataTransferOutcome
import app.rynpace.github.ui.settings.DataTransferStage
import app.rynpace.github.ui.settings.DataTransferUiState
import app.rynpace.github.ui.settings.DataTransferViewModel
import app.rynpace.github.ui.wellness.TodayCardId
import app.rynpace.github.ui.wellness.TodayCardLayout
import app.rynpace.github.ui.wellness.TodayCardLayoutCodec
import app.rynpace.github.ui.workout.WorkoutViewModel
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/**
 * Comprehensive JVM / Robolectric regression test suite covering CoreMetric P2 Audits (Batch 2):
 * - Audit 21: Food search query/result lifecycle, dismissal reset, and in-flight cancellation
 * - Audit 22: Historical copy date labels & messages across month/year boundaries
 * - Audit 23: Lifecycle-aware DataTransferViewModel single-flight guard, phases, cancellation & partial completion
 * - Audit 24: Customizable Today card layout persistence, defaults & forward-compatible new card placement
 * - Audit 33: Preserved workout CSV durations (units, clock, timestamps/overnight, invalid disclosure, overrides & history edit)
 * - Audit 34: RFC 4180 multiline quoted CSV reader, BOM, logical-record section banners & unterminated quote error
 * - Audit 37: Chronological PR calculation & recomputation across backfill, edits, deletions, warm-ups & CSV imports
 * - Audit 40: Calorie-only Quick Add entries without synthetic 100g weight (DB, v11->v12 migration, copy, JSON & CSV)
 * - Audit 41: Accurate, scoped privacy & data-flow copy across all disclosure string resources
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class CoreMetricP2Batch2RegressionTest {

    private lateinit var context: Context
    private lateinit var db: CoreMetricDatabase
    private lateinit var repository: CoreMetricRepository
    private lateinit var prefsRepo: UserPreferencesRepository
    private lateinit var vmStore: ViewModelStore

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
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
        db.close()
        Dispatchers.resetMain()
    }

    private fun <T : ViewModel> createVm(clazz: Class<T>, factory: () -> T): T {
        val provider = ViewModelProvider(
            vmStore,
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <V : ViewModel> create(modelClass: Class<V>): V = factory() as V
            }
        )
        return provider[clazz]
    }

    // -------------------------------------------------------------------------
    // AUDIT 21: Food search query/result lifecycle & in-flight cancellation
    // -------------------------------------------------------------------------

    private class ControlledSearchApi(
        private val gate: CompletableDeferred<Unit>? = null
    ) : OpenFoodFactsApi {
        override suspend fun getProductByBarcode(barcode: String, fields: String): OpenFoodFactsResponse =
            OpenFoodFactsResponse(status = 0, code = barcode, product = null)

        override suspend fun searchProducts(
            query: String,
            searchSimple: Int,
            action: String,
            json: Int,
            pageSize: Int,
            fields: String
        ): OpenFoodFactsSearchResponse {
            gate?.await()
            return OpenFoodFactsSearchResponse(
                count = 1,
                products = listOf(
                    OpenFoodFactsProduct(
                        code = "1234567890123",
                        productName = "Organic Rolled Oats ($query)",
                        brands = "CoreHarvest",
                        nutriments = OpenFoodFactsNutriments(
                            energyKcal100g = 380.0,
                            proteins100g = 13.0,
                            carbohydrates100g = 67.0,
                            fat100g = 7.0
                        )
                    )
                )
            )
        }

        override suspend fun findHealthierAlternatives(
            categoryTag: String,
            grades: String,
            sortBy: String,
            pageSize: Int,
            fields: String
        ): OpenFoodFactsSearchResponse = OpenFoodFactsSearchResponse(count = 0, products = emptyList())
    }

    @Test
    fun issue131_resultsWaitForAnUnlockedConsumerAndCannotBeReplayed() {
        val uri = android.net.Uri.parse("content://synthetic/backup")
        for (kind in SettingsFile.entries) {
            val documents = PendingDocument()
            assertTrue(documents.begin(kind, "fixture"))
            assertFalse(documents.begin(kind, "other"))
            documents.receive(uri)
            val selected = documents.result!!
            documents.receive(null)
            assertEquals(uri, selected.uri)
            assertEquals(kind, selected.kind)
            var calls = 0
            repeat(2) { documents.claim(selected) { calls++; assertEquals("fixture", it) } }
            assertEquals(1, calls)
            assertTrue(documents.begin(kind, "temporary"))
            documents.receive(null)
            documents.claim(documents.result!!) { assertTrue(it == null) }
        }
        val restarted = PendingDocument()
        restarted.receive(uri)
        assertTrue(restarted.result!!.failure)
        restarted.claim(restarted.result!!) { assertTrue(it == null) }
    }

    @Test
    fun audit21_foodSearchDismissClearsQueryAndResultsAndCancelsInFlightRequest() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val controlledRepo = CoreMetricRepository(db, ControlledSearchApi(gate))
        val vm = createVm(NutritionViewModel::class.java) {
            NutritionViewModel(controlledRepo, prefsRepo)
        }

        // Start an in-flight search for "oats"
        vm.updateSearchQuery("oats")
        vm.searchFoods("oats")
        assertEquals("oats", vm.searchQuery.value)
        assertTrue(vm.searchState.value is FoodSearchState.Loading)

        // Dismiss sheet while request is still in flight
        vm.clearFoodSearch()
        assertEquals("", vm.searchQuery.value)
        assertEquals(FoodSearchState.Idle, vm.searchState.value)

        // Complete the old gate — cancelled job must NOT overwrite Idle state with stale results
        gate.complete(Unit)
        delay(50)
        assertEquals("", vm.searchQuery.value)
        assertEquals(FoodSearchState.Idle, vm.searchState.value)

        // Perform a fresh completed search and verify clearing query resets stale results
        val fastRepo = CoreMetricRepository(db, ControlledSearchApi(null))
        val fastVm = NutritionViewModel(fastRepo, prefsRepo)
        fastVm.updateSearchQuery("oats")
        fastVm.searchFoods("oats")
        val found = fastVm.searchState.value
        assertTrue(found is FoodSearchState.Results)
        assertEquals("oats", (found as FoodSearchState.Results).query)
        assertEquals(1, found.items.size)

        // Blank query must immediately clear unrelated previous results
        fastVm.updateSearchQuery("")
        assertEquals(FoodSearchState.Idle, fastVm.searchState.value)
    }

    // -------------------------------------------------------------------------
    // AUDIT 22: Historical copy date labels across month & year boundaries
    // -------------------------------------------------------------------------

    @Test
    fun audit22_copyDateHelperFormatsBoundariesAndReservesRelativeWordingForToday() = runBlocking {
        val today = "2026-03-01"
        val yesterday = "2026-02-28"

        // Unambiguous today -> relative "Yesterday" allowed
        assertEquals(
            "Copy Yesterday",
            NutritionCopyDateHelper.copyFullDayButtonLabel(today, isCopying = false, todayDateKey = today, locale = Locale.US)
        )
        assertTrue(
            NutritionCopyDateHelper.emptySourceMessage(yesterday, today, null, today, Locale.US)
                .contains("Yesterday")
        )

        // Historical month boundary (2026-03-01 viewed from later date 2026-03-10): must NOT say "Yesterday"
        val currentLater = "2026-03-10"
        val monthBoundaryLabel = NutritionCopyDateHelper.copyFullDayButtonLabel("2026-03-01", isCopying = false, todayDateKey = currentLater, locale = Locale.US)
        assertFalse(monthBoundaryLabel.contains("Yesterday", ignoreCase = true))
        assertTrue(monthBoundaryLabel.contains("Feb 28"))

        // Year boundary (2025-12-31 -> 2026-01-01): must include year when crossing year boundary
        val yearBoundaryLabel = NutritionCopyDateHelper.copyFullDayButtonLabel("2026-01-01", isCopying = false, todayDateKey = currentLater, locale = Locale.US)
        assertFalse(yearBoundaryLabel.contains("Yesterday", ignoreCase = true))
        assertTrue(yearBoundaryLabel.contains("Dec 31") && yearBoundaryLabel.contains("2025"))

        val mealSuccess = NutritionCopyDateHelper.copiedSuccessMessage(
            fromDateKey = "2025-12-31",
            toDateKey = "2026-01-01",
            mealSlot = MealSlot.BREAKFAST.key,
            insertedCount = 2,
            todayDateKey = currentLater,
            locale = Locale.US
        )
        assertTrue(mealSuccess.contains("breakfast", ignoreCase = true))
        assertTrue(mealSuccess.contains("Dec 31, 2025"))
        assertTrue(mealSuccess.contains("Jan 1"))

        // End-to-end ViewModel copy on historical year boundary matches written DB rows
        repository.addFoodLog(
            FoodLogEntity(
                dateKey = "2025-12-31",
                mealSlot = MealSlot.DINNER.key,
                name = "New Year Eve Salmon",
                servingGrams = 180.0,
                calories = 370.0,
                proteinG = 38.0,
                carbsG = 0.0,
                fatG = 22.0
            )
        )
        val vm = createVm(NutritionViewModel::class.java) {
            NutritionViewModel(repository, prefsRepo)
        }
        vm.selectDate("2026-01-01")
        val batch = vm.requestCopyFromDateSuspend("2025-12-31", "2026-01-01", MealSlot.DINNER.key)
        assertNotNull(batch)
        assertEquals(1, batch!!.insertedIds.size)
        val written = db.nutritionDao().getFoodLogsByDateOnce("2026-01-01")
        assertEquals(1, written.size)
        assertEquals("New Year Eve Salmon", written.first().name)
        val status = vm.statusMessage.value.orEmpty()
        assertTrue("Expected status to name Dec 31, 2025 -> Jan 1, got: $status", status.contains("Dec 31") && status.contains("Jan 1"))
    }

    // -------------------------------------------------------------------------
    // AUDIT 23: Lifecycle-aware DataTransferViewModel single-flight & states
    // -------------------------------------------------------------------------

    @Test
    fun audit23_dataTransferCoordinatorEnforcesSingleFlightCancellationAndTerminalOutcomes() = runBlocking {
        val vm = createVm(DataTransferViewModel::class.java) { DataTransferViewModel() }
        val gate = CompletableDeferred<Unit>()
        var secondInvocationRan = false

        val started1 = vm.launchTransfer(
            kind = DataTransferKind.BACKUP_EXPORT,
            initialMessage = "Preparing JSON backup..."
        ) {
            updateStage(DataTransferStage.TRANSFERRING, "Writing records...", 0.4f)
            gate.await()
            updateStage(DataTransferStage.VALIDATING, "Verifying JSON...", 0.9f)
            DataTransferCompletion(
                outcome = DataTransferOutcome.PARTIAL,
                headline = "Backup exported with 1 skipped photo.",
                sectionCounts = listOf("4 workouts", "12 food logs")
            )
        }
        assertTrue(started1)
        assertTrue(vm.isBusy)
        assertTrue(vm.state.value is DataTransferUiState.InProgress)

        // Duplicate tap while running must be rejected
        val started2 = vm.launchTransfer(
            kind = DataTransferKind.BACKUP_EXPORT,
            initialMessage = "Duplicate tap"
        ) {
            secondInvocationRan = true
            DataTransferCompletion(DataTransferOutcome.SUCCESS, "Should not run")
        }
        assertFalse(started2)
        assertFalse(secondInvocationRan)

        // Complete first operation -> Partial terminal state with per-section counts
        gate.complete(Unit)
        delay(40)
        val partialState = vm.state.value as DataTransferUiState.Terminal
        assertEquals(DataTransferOutcome.PARTIAL, partialState.outcome)
        assertEquals(2, partialState.sectionCounts.size)
        assertTrue(partialState.sectionCounts.contains("4 workouts"))

        // Test safe cancellation on a new operation
        val cancelGate = CompletableDeferred<Unit>()
        assertTrue(
            vm.launchTransfer(DataTransferKind.CSV_WORKOUT_IMPORT, initialMessage = "Reading CSV...") {
                cancelGate.await()
                DataTransferCompletion(DataTransferOutcome.SUCCESS, "Never reached")
            }
        )
        assertTrue(vm.isBusy)
        vm.cancelActiveTransfer()
        delay(40)
        val cancelled = vm.state.value as DataTransferUiState.Terminal
        assertEquals(DataTransferOutcome.CANCELLED, cancelled.outcome)
        assertFalse(vm.isBusy)

        // Test failure state exposes retry guidance
        assertTrue(
            vm.launchTransfer(DataTransferKind.BACKUP_RESTORE, initialMessage = "Validating backup...") {
                throw IllegalStateException("Disk full")
            }
        )
        delay(40)
        val failed = vm.state.value as DataTransferUiState.Terminal
        assertEquals(DataTransferOutcome.FAILED, failed.outcome)
        assertTrue(failed.headline.contains("Disk full"))
        assertFalse(failed.retryHint.isNullOrBlank())
    }

    // -------------------------------------------------------------------------
    // AUDIT 24: Customizable Today card layout persistence & new-card safety
    // -------------------------------------------------------------------------

    @Test
    fun audit24_todayCardLayoutPersistsReorderingHidingResetAndAppendsNewCardsPredictably() = runBlocking {
        // Default layout has all known cards visible
        val defaults = TodayCardLayout()
        assertEquals(TodayCardId.DEFAULT_ORDER, defaults.orderedIds)
        assertTrue(defaults.hiddenIds.isEmpty())

        // Reorder: move HABITS up and hide INSIGHTS
        val reordered = TodayCardLayoutCodec.setCardVisible(
            TodayCardLayoutCodec.moveUp(defaults, TodayCardId.HABITS),
            TodayCardId.INSIGHTS,
            visible = false
        )
        assertEquals(TodayCardId.HABITS, reordered.orderedIds[defaults.orderedIds.indexOf(TodayCardId.HABITS) - 1])
        assertTrue(TodayCardId.INSIGHTS in reordered.hiddenIds)

        // Persist through UserPreferencesRepository & verify round-trip
        prefsRepo.setTodayCardLayout(
            orderCsv = TodayCardLayoutCodec.encodeOrder(reordered.orderedIds),
            hiddenCsv = TodayCardLayoutCodec.encodeHidden(reordered.hiddenIds)
        )
        val loadedPrefs = prefsRepo.preferencesFlow.first()
        val decoded = TodayCardLayoutCodec.decode(loadedPrefs.todayCardOrderCsv, loadedPrefs.todayCardHiddenCsv)
        assertEquals(reordered.orderedIds, decoded.orderedIds)
        assertEquals(reordered.hiddenIds, decoded.hiddenIds)

        // Forward compatibility: stored legacy order missing newer cards inserts them predictably without duplicates
        val legacyPartialCsv = "${TodayCardId.STEPS.stableKey},${TodayCardId.ESSENTIALS.stableKey},UNKNOWN_FUTURE_CARD"
        val upgraded = TodayCardLayoutCodec.decode(legacyPartialCsv, "${TodayCardId.INSIGHTS.stableKey},UNKNOWN_HIDDEN")
        assertEquals(TodayCardId.DEFAULT_ORDER.size, upgraded.orderedIds.size)
        assertEquals(TodayCardId.DEFAULT_ORDER.toSet(), upgraded.orderedIds.toSet())
        assertTrue(upgraded.orderedIds.indexOf(TodayCardId.STEPS) < upgraded.orderedIds.indexOf(TodayCardId.ESSENTIALS))
        assertEquals(setOf(TodayCardId.INSIGHTS), upgraded.hiddenIds)

        // Reset restores defaults cleanly
        prefsRepo.resetTodayCardLayout()
        val afterReset = prefsRepo.preferencesFlow.first()
        assertEquals(TodayCardLayout(), TodayCardLayoutCodec.decode(afterReset.todayCardOrderCsv, afterReset.todayCardHiddenCsv))
    }

    // -------------------------------------------------------------------------
    // AUDIT 33: Preserve workout CSV durations, timestamps, disclosures & edits
    // -------------------------------------------------------------------------

    @Test
    fun audit33_workoutCsvPreservesDurationsParsesUnitsAndOvernightTimestampsAndAllowsEdits() = runBlocking {
        // Unit & format parsing checks
        assertEquals(45, (CsvDurationParser.parseDurationValue("45", "Duration (min)") as CsvDurationParseResult.Valid).minutes)
        assertEquals(45, (CsvDurationParser.parseDurationValue("2700", "Duration (sec)") as CsvDurationParseResult.Valid).minutes)
        assertEquals(90, (CsvDurationParser.parseDurationValue("1.5", "Duration (hours)") as CsvDurationParseResult.Valid).minutes)
        assertEquals(75, (CsvDurationParser.parseDurationValue("1h 15m", "Duration") as CsvDurationParseResult.Valid).minutes)
        assertEquals(66, (CsvDurationParser.parseDurationValue("01:05:30", "Duration") as CsvDurationParseResult.Valid).minutes)
        assertTrue(CsvDurationParser.parseDurationValue("-10", "Duration") is CsvDurationParseResult.Invalid)
        assertTrue(CsvDurationParser.parseDurationValue("99999", "Duration") is CsvDurationParseResult.Invalid)

        // End-to-end CSV preview with:
        // 1) Recorded duration (52m)
        // 2) Overnight start/end timestamps (23:30 -> 00:45 = 75 min) with blank Duration
        // 3) Invalid negative duration falling back to set-count estimation with disclosure
        val csv = """
            Date,End Time,Workout Name,Duration,Exercise Name,Weight,Reps
            2026-02-01 09:00:00,,Morning Push,52m,Bench Press,80,8
            2026-02-01 09:00:00,,Morning Push,52m,Bench Press,80,8
            2026-02-02 23:30:00,2026-02-03 00:45:00,Late Night Pull,,Barbell Row,70,10
            2026-02-03 18:00:00,,Quick Legs,-15m,Back Squat,100,5
        """.trimIndent()

        val preview = FitnessMigrationImporter.previewWorkoutsCsvTyped(
            repository = repository,
            csvText = csv,
            dateOrder = CsvDateOrder.AUTO_REJECT_AMBIGUOUS
        ).getOrThrow()

        assertEquals(3, preview.preparedWorkouts.size)
        val push = preview.preparedWorkouts.first { it.session.title == "Morning Push" }
        val pull = preview.preparedWorkouts.first { it.session.title == "Late Night Pull" }
        val legs = preview.preparedWorkouts.first { it.session.title == "Quick Legs" }

        assertEquals(52, push.session.durationMinutes)
        assertEquals(WorkoutDurationProvenance.RECORDED_DURATION, push.durationProvenance)

        assertEquals(75, pull.session.durationMinutes)
        assertEquals(WorkoutDurationProvenance.START_END_TIMESTAMPS, pull.durationProvenance)

        assertEquals(WorkoutDurationProvenance.ESTIMATED_FROM_SETS, legs.durationProvenance)
        assertNotNull(legs.durationDisclosure)
        assertTrue(legs.session.notes.contains("estimated from set count", ignoreCase = true))
        assertTrue(preview.durationSummaryNote.orEmpty().contains("preserved"))
        assertTrue(preview.durationSummaryNote.orEmpty().contains("timestamps"))
        assertTrue(preview.durationSummaryNote.orEmpty().contains("estimated"))

        // Preview duration override corrects estimated duration before commit
        val overriddenPreview = FitnessMigrationImporter.previewWorkoutsCsvTyped(
            repository = repository,
            csvText = """
                Date,Workout Name,Exercise Name,Weight,Reps
                2026-02-04,Estimated Arms,Bicep Curl,20,12
            """.trimIndent(),
            dateOrder = CsvDateOrder.AUTO_REJECT_AMBIGUOUS,
            mappingOverride = CsvColumnMappingOverride(durationOverrideMinutes = 38)
        ).getOrThrow()
        assertEquals(38, overriddenPreview.preparedWorkouts.single().session.durationMinutes)
        assertEquals(WorkoutDurationProvenance.USER_CORRECTED, overriddenPreview.preparedWorkouts.single().durationProvenance)

        // Commit and verify history edit adjusts duration persistently via WorkoutViewModel
        FitnessMigrationImporter.commitTypedPreview(repository, overriddenPreview).getOrThrow()
        val saved = repository.getWorkoutsOnce().single()
        assertEquals(38, saved.session.durationMinutes)

        val workoutVm = createVm(WorkoutViewModel::class.java) {
            WorkoutViewModel(repository, prefsRepo)
        }
        workoutVm.editPastWorkout(saved, app.rynpace.github.data.preferences.WeightUnit.KG)
        workoutVm.updateEditingDurationMinutes(64)
        workoutVm.finishAndSaveWorkout(app.rynpace.github.data.preferences.WeightUnit.KG)
        delay(60)
        val reloaded = repository.getWorkoutsOnce().single()
        assertEquals(saved.session.id, reloaded.session.id)
        assertEquals(64, reloaded.session.durationMinutes)
    }

    // -------------------------------------------------------------------------
    // AUDIT 34: RFC 4180 multiline quoted CSV, BOM, logical banners & errors
    // -------------------------------------------------------------------------

    @Test
    fun audit34_csvRecordReaderHandlesMultilineQuotesEscapesBomAndRejectsUnterminatedQuotes() = runBlocking {
        // Multiline quoted workout notes containing commas, escaped quotes "", CRLF, and a fake "# CoreMetric" banner line inside quotes
        val multilineCsv = "\uFEFF" +
            "Date,Workout Name,Duration,Exercise Name,Weight,Reps,Notes\r\n" +
            "2026-02-10,Upper \"Heavy\",45m,Bench Press,100,5,\"Felt strong, paused 2s\r\n" +
            "# CoreMetric Nutrition Export\r\n" +
            "Next time: \"\"102.5kg\"\"\"\r\n" +
            "\r\n"

        val parsed = CsvRecordReader.readRecords(multilineCsv)
        assertEquals(2, parsed.size)
        assertEquals("Date", parsed[0].fields[0]) // UTF-8 BOM stripped cleanly
        assertEquals("Upper \"Heavy\"", parsed[1].fields[1])
        assertTrue(parsed[1].fields[6].contains("# CoreMetric Nutrition Export"))
        assertTrue(parsed[1].fields[6].contains("\"102.5kg\""))

        // Importer must NOT split the quoted "# CoreMetric Nutrition Export" line into a separate section
        val preview = FitnessMigrationImporter.previewWorkoutsCsvTyped(
            repository = repository,
            csvText = multilineCsv,
            dateOrder = CsvDateOrder.AUTO_REJECT_AMBIGUOUS
        ).getOrThrow()
        assertEquals(1, preview.preparedWorkouts.size)
        assertEquals("Upper \"Heavy\"", preview.preparedWorkouts.single().session.title)
        assertTrue(preview.preparedWorkouts.single().session.notes.contains("102.5kg"))
        assertEquals(0, preview.rejectedRowCount)

        // Unterminated quote must fail cleanly with CsvFormatException and ZERO database writes
        val malformedCsv = """
            Date,Workout Name,Exercise Name,Weight,Reps,Notes
            2026-02-11,Broken Workout,Squat,100,5,"Unclosed note line 1
            still inside quote without closing
        """.trimIndent()
        val failed = FitnessMigrationImporter.importWorkoutsCsv(
            repository = repository,
            csvText = malformedCsv,
            dateOrder = CsvDateOrder.AUTO_REJECT_AMBIGUOUS
        )
        assertTrue(failed.isFailure)
        assertTrue(failed.exceptionOrNull() is CsvFormatException)
        assertTrue(repository.getWorkoutsOnce().isEmpty())
    }

    // -------------------------------------------------------------------------
    // AUDIT 37: Chronological PR calculation & recomputation across backfill/edit/delete
    // -------------------------------------------------------------------------

    @Test
    fun audit37_chronologicalPrRecomputesAcrossBackfillEditDeleteWarmupsAndCsvImport() = runBlocking {
        // 1. Save Day 3 first (100 kg x 5 -> baseline, 0 PRs)
        val day3Ms = CoreMetricDomain.dateKeyToMiddayEpochMs("2026-02-10")
        val day3Id = repository.saveWorkout(
            title = "Day 3 Bench",
            dateKey = "2026-02-10",
            durationMinutes = 40,
            notes = "",
            startedAtEpochMs = day3Ms,
            sets = listOf(
                // Warm-up with heavier weight must be ignored for PRs
                WorkoutSetEntity(sessionId = 0, exerciseName = "Bench Press", muscleGroup = "Chest", setOrder = 0, weightKg = 140.0, reps = 5, completed = true, setType = "WARMUP"),
                // Incomplete heavy set must be ignored for PRs
                WorkoutSetEntity(sessionId = 0, exerciseName = "Bench Press", muscleGroup = "Chest", setOrder = 1, weightKg = 150.0, reps = 5, completed = false, setType = "NORMAL"),
                // Real working set: 100 kg x 5
                WorkoutSetEntity(sessionId = 0, exerciseName = "Bench Press", muscleGroup = "Chest", setOrder = 2, weightKg = 100.0, reps = 5, completed = true, setType = "NORMAL")
            )
        ).sessionId
        assertEquals(0, repository.getWorkoutsOnce().first { it.session.id == day3Id }.session.prCount)

        // 2. Backfill Day 1 earlier with LOWER weight (90 kg x 5):
        // Now Day 1 is baseline (0 PR), and Day 3 (100 kg x 5) MUST retroactively become 1 PR!
        val day1Ms = CoreMetricDomain.dateKeyToMiddayEpochMs("2026-02-01")
        val day1Id = repository.saveWorkout(
            title = "Day 1 Bench",
            dateKey = "2026-02-01",
            durationMinutes = 40,
            notes = "",
            startedAtEpochMs = day1Ms,
            sets = listOf(
                WorkoutSetEntity(sessionId = 0, exerciseName = "Bench Press", muscleGroup = "Chest", setOrder = 0, weightKg = 90.0, reps = 5, completed = true, setType = "NORMAL")
            )
        ).sessionId
        var byId = repository.getWorkoutsOnce().associateBy { it.session.id }
        assertEquals(0, byId[day1Id]!!.session.prCount)
        assertEquals(1, byId[day3Id]!!.session.prCount)

        // 3. Backfill Day 2 via CSV import with HIGHER weight (110 kg x 5):
        // Now Day 1 (90) = 0 PR, Day 2 (110) = 1 PR, and Day 3 (100) MUST drop back to 0 PR!
        val csvBackfill = """
            Date,Workout Name,Duration,Exercise Name,Weight,Reps
            2026-02-05,Day 2 CSV Peak,45m,Bench Press,110,5
        """.trimIndent()
        FitnessMigrationImporter.importWorkoutsCsv(
            repository = repository,
            csvText = csvBackfill,
            dateOrder = CsvDateOrder.AUTO_REJECT_AMBIGUOUS
        ).getOrThrow()

        val allAfterCsv = repository.getWorkoutsOnce()
        val day2Session = allAfterCsv.first { it.session.title == "Day 2 CSV Peak" }
        byId = allAfterCsv.associateBy { it.session.id }
        assertEquals(0, byId[day1Id]!!.session.prCount)
        assertEquals(1, byId[day2Session.session.id]!!.session.prCount)
        assertEquals(0, byId[day3Id]!!.session.prCount)

        // 4. Edit Day 2 in-place down to 95 kg x 5 (preserving its ID):
        // Now Day 1 (90) = 0 PR, Day 2 (95) = 1 PR, Day 3 (100) = 1 PR!
        val editedDay2Id = repository.saveWorkout(
            title = day2Session.session.title,
            dateKey = day2Session.session.dateKey,
            durationMinutes = day2Session.session.durationMinutes,
            notes = day2Session.session.notes,
            startedAtEpochMs = day2Session.session.startedAtEpochMs,
            sets = listOf(
                WorkoutSetEntity(sessionId = day2Session.session.id, exerciseName = "Bench Press", muscleGroup = "Chest", setOrder = 0, weightKg = 95.0, reps = 5, completed = true, setType = "NORMAL")
            ),
            replacingSessionId = day2Session.session.id
        ).sessionId
        assertEquals(day2Session.session.id, editedDay2Id)
        byId = repository.getWorkoutsOnce().associateBy { it.session.id }
        assertEquals(0, byId[day1Id]!!.session.prCount)
        assertEquals(1, byId[day2Session.session.id]!!.session.prCount)
        assertEquals(1, byId[day3Id]!!.session.prCount)

        // 5. Delete Day 1: Day 2 (95) becomes baseline (0 PR) and Day 3 (100) remains 1 PR
        repository.deleteWorkout(day1Id)
        byId = repository.getWorkoutsOnce().associateBy { it.session.id }
        assertEquals(0, byId[day2Session.session.id]!!.session.prCount)
        assertEquals(1, byId[day3Id]!!.session.prCount)
    }

    // -------------------------------------------------------------------------
    // AUDIT 40: Calorie-only Quick Add entries + v11->v12 migration preservation
    // -------------------------------------------------------------------------

    @Test
    fun audit40_calorieOnlyQuickAddAvoidsFakeWeightAndRoundTripsCopyJsonCsvAndMigration() = runBlocking {
        val vm = createVm(NutritionViewModel::class.java) {
            NutritionViewModel(repository, prefsRepo)
        }
        vm.selectDate("2026-02-20")

        // 1. Log a calorie-only Quick Add entry -> must store servingGrams = 0.0 and CALORIE_ONLY
        vm.logFood(
            mealSlot = MealSlot.LUNCH,
            name = "Quick Add Calories",
            brand = "Quick Entry",
            servingGrams = 0.0,
            calories = 450.0,
            proteinG = 30.0,
            carbsG = 40.0,
            fatG = 15.0,
            servingType = FoodServingType.CALORIE_ONLY
        )
        // Log a genuine 100g measured food alongside it
        vm.logFood(
            mealSlot = MealSlot.LUNCH,
            name = "Chicken Breast",
            brand = "Fresh",
            servingGrams = 100.0,
            calories = 165.0,
            proteinG = 31.0,
            carbsG = 0.0,
            fatG = 3.6
        )

        var logs = emptyList<FoodLogEntity>()
        val deadline1 = System.currentTimeMillis() + 3_000L
        while (System.currentTimeMillis() < deadline1) {
            ShadowLooper.idleMainLooper()
            logs = db.nutritionDao().getFoodLogsByDateOnce("2026-02-20")
            if (logs.size == 2) break
            kotlinx.coroutines.delay(25)
        }
        assertEquals(2, logs.size)
        val quickAdd = logs.first { it.name == "Quick Add Calories" }
        val chicken = logs.first { it.name == "Chicken Breast" }
        assertTrue(quickAdd.isCalorieOnly)
        assertEquals(0.0, quickAdd.servingGrams, 0.001)
        assertFalse(chicken.isCalorieOnly)
        assertEquals(100.0, chicken.servingGrams, 0.001)

        // 2. Direct edit of calorie-only entry preserves CALORIE_ONLY and zero weight
        vm.updateCalorieOnlyFood(quickAdd, calories = 520.0, proteinG = 35.0, carbsG = 45.0, fatG = 18.0, assignedWeightGrams = null)
        var editedQuick = quickAdd
        val deadline2 = System.currentTimeMillis() + 3_000L
        while (System.currentTimeMillis() < deadline2) {
            ShadowLooper.idleMainLooper()
            editedQuick = db.nutritionDao().getFoodLogsByDateOnce("2026-02-20").first { it.id == quickAdd.id }
            if (editedQuick.calories == 520.0) break
            kotlinx.coroutines.delay(25)
        }
        assertTrue(editedQuick.isCalorieOnly)
        assertEquals(0.0, editedQuick.servingGrams, 0.001)
        assertEquals(520.0, editedQuick.calories, 0.01)

        // 3. Day-to-day copy preserves CALORIE_ONLY without inventing weight
        repository.copyFoodsFromDateTracked("2026-02-20", "2026-02-21", MealSlot.LUNCH.key)
        val copiedQuick = db.nutritionDao().getFoodLogsByDateOnce("2026-02-21").first { it.name == "Quick Add Calories" }
        assertTrue(copiedQuick.isCalorieOnly)
        assertEquals(0.0, copiedQuick.servingGrams, 0.001)

        // 4. CSV export omits fake ServingGrams for CALORIE_ONLY and CSV import preserves it
        val nutritionCsv = CsvExportHelper.buildNutritionCsvForTest(listOf(editedQuick, chicken))
        assertTrue(nutritionCsv.contains("CALORIE_ONLY,,520"))
        assertTrue(nutritionCsv.contains("MEASURED_GRAMS,100.0,165"))

        val reimportDb = Room.inMemoryDatabaseBuilder(context, CoreMetricDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val reimportRepo = CoreMetricRepository(reimportDb, FakeOpenFoodFactsApi())
            FitnessMigrationImporter.importNutritionCsv(reimportRepo, nutritionCsv, CsvDateOrder.AUTO_REJECT_AMBIGUOUS).getOrThrow()
            val imported = reimportRepo.getAllFoodLogsOnce()
            assertEquals(2, imported.size)
            val impQuick = imported.first { it.name == "Quick Add Calories" }
            val impChicken = imported.first { it.name == "Chicken Breast" }
            assertTrue(impQuick.isCalorieOnly)
            assertEquals(0.0, impQuick.servingGrams, 0.001)
            assertFalse(impChicken.isCalorieOnly)
            assertEquals(100.0, impChicken.servingGrams, 0.001)

            // 5. JSON backup/restore round-trip preserves CALORIE_ONLY and MEASURED_GRAMS
            val json = BackupRestoreManager.exportFullBackupJson(db, context, embedPhotos = false)
            BackupRestoreManager.restoreFullBackupJson(reimportDb, json, context)
            val restoredQuick = reimportRepo.getAllFoodLogsOnce().first { it.dateKey == "2026-02-20" && it.name == "Quick Add Calories" }
            val restoredChicken = reimportRepo.getAllFoodLogsOnce().first { it.dateKey == "2026-02-20" && it.name == "Chicken Breast" }
            assertTrue(restoredQuick.isCalorieOnly)
            assertEquals(0.0, restoredQuick.servingGrams, 0.001)
            assertFalse(restoredChicken.isCalorieOnly)
            assertEquals(100.0, restoredChicken.servingGrams, 0.001)
        } finally {
            reimportDb.close()
        }

        // 6. Assigning weight converts CALORIE_ONLY -> MEASURED_GRAMS without multiplying calories by grams
        vm.updateCalorieOnlyFood(editedQuick, calories = 520.0, proteinG = 35.0, carbsG = 45.0, fatG = 18.0, assignedWeightGrams = 250.0)
        // updateCalorieOnlyFood launches a write in viewModelScope. Wait for Room to
        // publish that conversion rather than racing it with an immediate snapshot.
        val converted = kotlinx.coroutines.withTimeout(5_000L) {
            db.nutritionDao().observeFoodLogsByDate("2026-02-20")
                .first { rows -> rows.any { it.id == quickAdd.id && !it.isCalorieOnly } }
                .single { it.id == quickAdd.id }
        }
        assertFalse(converted.isCalorieOnly)
        assertEquals(250.0, converted.servingGrams, 0.001)
        assertEquals(520.0, converted.calories, 0.01)

        // 7. Room v11 -> v12 migration preserves existing genuine 100g measured foods untouched
        val dbFile = File(context.cacheDir, "audit40_v11_to_v12_${System.nanoTime()}.db")
        try {
            val rawDb = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
            rawDb.version = 11
            rawDb.execSQL(
                """
                CREATE TABLE `food_logs` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `dateKey` TEXT NOT NULL,
                    `mealSlot` TEXT NOT NULL,
                    `name` TEXT NOT NULL,
                    `brand` TEXT NOT NULL,
                    `barcode` TEXT,
                    `servingGrams` REAL NOT NULL,
                    `calories` REAL NOT NULL,
                    `proteinG` REAL NOT NULL,
                    `carbsG` REAL NOT NULL,
                    `fatG` REAL NOT NULL,
                    `fiberG` REAL NOT NULL,
                    `sugarG` REAL NOT NULL,
                    `satFatG` REAL NOT NULL,
                    `sodiumMg` REAL NOT NULL,
                    `vitaminAMcg` REAL NOT NULL,
                    `vitaminCMg` REAL NOT NULL,
                    `vitaminDMcg` REAL NOT NULL,
                    `vitaminB12Mcg` REAL NOT NULL,
                    `calciumMg` REAL NOT NULL,
                    `ironMg` REAL NOT NULL,
                    `potassiumMg` REAL NOT NULL,
                    `magnesiumMg` REAL NOT NULL,
                    `zincMg` REAL NOT NULL,
                    `healthScore` INTEGER,
                    `imageUrl` TEXT,
                    `createdAtEpochMs` INTEGER NOT NULL
                )
                """.trimIndent()
            )
            rawDb.execSQL(
                """
                INSERT INTO `food_logs` (
                    `dateKey`,`mealSlot`,`name`,`brand`,`barcode`,`servingGrams`,`calories`,`proteinG`,`carbsG`,`fatG`,
                    `fiberG`,`sugarG`,`satFatG`,`sodiumMg`,`vitaminAMcg`,`vitaminCMg`,`vitaminDMcg`,`vitaminB12Mcg`,
                    `calciumMg`,`ironMg`,`potassiumMg`,`magnesiumMg`,`zincMg`,`healthScore`,`imageUrl`,`createdAtEpochMs`
                ) VALUES (
                    '2026-01-15','BREAKFAST','Oatmeal','Quaker',NULL,100.0,375.0,13.0,67.0,7.0,
                    10.0,1.0,1.2,5.0,0.0,0.0,0.0,0.0,50.0,4.0,350.0,130.0,3.0,88,NULL,1736900000000
                )
                """.trimIndent()
            )
            rawDb.close()

            val migratedDb = Room.databaseBuilder(context, CoreMetricDatabase::class.java, dbFile.absolutePath)
                .openHelperFactory(FrameworkSQLiteOpenHelperFactory())
                .addMigrations(*CoreMetricDatabase.ALL_MIGRATIONS)
                .allowMainThreadQueries()
                .build()
            try {
                val migratedRow = migratedDb.nutritionDao().getAllFoodLogsOnce().single()
                assertEquals("Oatmeal", migratedRow.name)
                assertEquals(100.0, migratedRow.servingGrams, 0.001)
                assertEquals(FoodServingType.MEASURED_GRAMS, migratedRow.servingType)
                assertFalse(migratedRow.isCalorieOnly)
            } finally {
                migratedDb.close()
            }
        } finally {
            dbFile.delete()
        }
    }

    // -------------------------------------------------------------------------
    // AUDIT 41: Scoped privacy & data-flow disclosures (no blanket claims)
    // -------------------------------------------------------------------------

    @Test
    fun audit41_privacyDisclosuresAreScopedAccurateAndFreeOfBlanketClaims() {
        val backupDisclosure = context.getString(R.string.privacy_backup_storage_disclosure)
        val onboardingDisclosure = context.getString(R.string.privacy_onboarding_disclosure)
        val aiModelsDisclosure = context.getString(R.string.privacy_ai_models_disclosure)
        val aiProviderOutbound = context.getString(R.string.privacy_ai_provider_outbound_note)
        val mcpDisclosure = context.getString(R.string.privacy_mcp_bridge_disclosure)
        val foodLookupFlow = context.getString(R.string.privacy_data_flow_food_lookup)
        val aiRequestsFlow = context.getString(R.string.privacy_data_flow_ai_requests)
        val manualBackupFlow = context.getString(R.string.privacy_data_flow_manual_backups)

        val allCopy = listOf(
            backupDisclosure,
            onboardingDisclosure,
            aiModelsDisclosure,
            aiProviderOutbound,
            mcpDisclosure,
            foodLookupFlow,
            aiRequestsFlow,
            manualBackupFlow
        )

        // No blanket "never uploads" or "100% ... stay strictly on this phone" claims
        allCopy.forEach { text ->
            assertFalse("Found blanket 'never uploads' in: $text", text.contains("never uploads", ignoreCase = true))
            assertFalse("Found blanket 'stay strictly on this phone' in: $text", text.contains("stay strictly on this phone", ignoreCase = true))
        }

        // Verify all external data flows are accurately disclosed
        assertTrue(backupDisclosure.contains("Open Food Facts"))
        assertTrue(backupDisclosure.contains("AI"))
        assertTrue(backupDisclosure.contains("locally", ignoreCase = true))
        assertTrue(onboardingDisclosure.contains("Open Food Facts"))
        assertTrue(onboardingDisclosure.contains("AI"))
        assertTrue(aiModelsDisclosure.contains("provider endpoint", ignoreCase = true))
        assertTrue(aiModelsDisclosure.contains("fitness snapshot", ignoreCase = true))
        assertTrue(aiProviderOutbound.contains("endpoint", ignoreCase = true))
        assertTrue(mcpDisclosure.contains("exposure mode", ignoreCase = true))
        assertTrue(foodLookupFlow.contains("Open Food Facts"))
        assertTrue(aiRequestsFlow.contains("fitness snapshot", ignoreCase = true))
        assertTrue(manualBackupFlow.contains("JSON", ignoreCase = true))
    }

    @Test
    fun csvPickerSurvivesReattachmentAndAllowsRetryAfterCancellationOrWriteFailure() = runBlocking {
        val vm = createVm(DataTransferViewModel::class.java) { DataTransferViewModel() }
        var writes = 0
        fun start() = vm.exportCsv("Meals", "meals.csv", { "prepared" }, null) { _, csv ->
            assertEquals("prepared", csv)
            writes++
            if (writes == 1) error("Disk full")
        }
        suspend fun checkAttempt(uri: android.net.Uri?, expected: DataTransferOutcome) {
            assertTrue(start())
            val request = kotlinx.coroutines.withTimeout(3000) { vm.csvRequest.first { it != null }!! }
            assertTrue(vm.claimCsvRequest(request))
            assertFalse(vm.claimCsvRequest(request))
            assertFalse(start())
            vm.completeCsvRequest(uri)
            val terminal = kotlinx.coroutines.withTimeout(3000) {
                vm.state.first { it is DataTransferUiState.Terminal } as DataTransferUiState.Terminal
            }
            assertEquals(expected, terminal.outcome)
        }
        checkAttempt(null, DataTransferOutcome.CANCELLED)
        val uri = android.net.Uri.parse("content://example/meals.csv")
        checkAttempt(uri, DataTransferOutcome.FAILED)
        checkAttempt(uri, DataTransferOutcome.SUCCESS)
        assertEquals(2, writes)
    }
}
