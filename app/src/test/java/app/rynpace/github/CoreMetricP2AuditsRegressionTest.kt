package app.rynpace.github

import app.rynpace.github.ui.wellness.WellnessNotice
import app.rynpace.github.ui.categoryLabel
import app.rynpace.github.ui.labelRes
import app.rynpace.github.ui.settings.labelRes

import app.rynpace.github.ui.wellness.weeklyCoachingInsights
import app.rynpace.github.data.local.NutritionProfileEntity
import app.rynpace.github.data.preferences.WeightUnit

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.rynpace.github.data.CoreMetricRepository
import app.rynpace.github.data.CsvColumnMappingOverride
import app.rynpace.github.data.CsvDateOrder
import app.rynpace.github.data.CsvDuplicateHandling
import app.rynpace.github.data.CsvWeightUnitAssumption
import app.rynpace.github.data.FitnessMigrationImporter
import app.rynpace.github.data.MealSlot
import app.rynpace.github.data.local.CoreMetricDatabase
import app.rynpace.github.data.local.FoodLogEntity
import app.rynpace.github.data.local.SharedMealPlanEntity
import app.rynpace.github.data.local.SharedWorkoutGoalEntity
import app.rynpace.github.data.local.WorkoutSessionEntity
import app.rynpace.github.data.local.WorkoutSetEntity
import app.rynpace.github.data.platform.BackupFileKind
import app.rynpace.github.data.platform.BackupRestoreManager
import app.rynpace.github.data.preferences.UserPreferencesRepository
import app.rynpace.github.ui.components.FeaturePermissionAction
import app.rynpace.github.ui.components.FitnessGlossary
import app.rynpace.github.ui.components.FitnessTerm
import app.rynpace.github.ui.components.PermissionPromptHelper
import app.rynpace.github.ui.family.FamilyViewModel
import app.rynpace.github.ui.nutrition.MealSlotSelector
import app.rynpace.github.ui.settings.SettingsCategory
import app.rynpace.github.ui.settings.SettingsSearchIndex
import app.rynpace.github.ui.settings.SettingsSectionKeys
import app.rynpace.github.ui.workout.ActiveWorkoutState
import app.rynpace.github.ui.workout.DraftExercise
import app.rynpace.github.ui.workout.DraftSet
import app.rynpace.github.ui.workout.WorkoutClock
import app.rynpace.github.ui.workout.WorkoutDraftCodec
import app.rynpace.github.ui.workout.WorkoutDraftMath
import app.rynpace.github.ui.workout.WorkoutViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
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

/**
 * Comprehensive JVM / Robolectric regression test suite covering CoreMetric P2 Audits:
 * - Audit 06: Just-in-time feature permissions & permanent denial/OS version routing
 * - Audit 08: Shared smart meal slot selection across time of day, historical dates & explicit overrides
 * - Audit 11: Family group deletion scope & clean empty-state creation/import afterward
 * - Audit 12: Typed CSV migration preview (zero DB writes), header/unit overrides, reconciled totals & commit reuse
 * - Audit 13: Validated backup manifest, local snapshot diff, empty-section wipe warnings & invalid format blocking
 * - Audit 15: Workout draft abandonment/pause recovery prompt (>=30 min vs silent resume <30 min) & duration adjustment persistence
 * - Audit 17: Searchable Settings index with synonyms & categories
 * - Audit 19: Shared localized plain-language fitness terminology glossary
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class CoreMetricP2AuditsRegressionTest {

    private lateinit var context: Context
    private lateinit var db: CoreMetricDatabase
    private lateinit var repository: CoreMetricRepository
    private lateinit var prefsRepo: UserPreferencesRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        context = ApplicationProvider.getApplicationContext()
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
        PermissionPromptHelper.clearHistoryForTests(context)
        runBlocking {
            prefsRepo.setActiveWorkoutDraftJson("")
        }
        db.close()
        Dispatchers.resetMain()
    }

    // -------------------------------------------------------------------------
    // Audit 06: Just-in-time permission resolution & OS/denial handling
    // -------------------------------------------------------------------------

    @Test
    fun audit06_permissionResolutionHandlesOsVersionsAndPermanentDenialWithoutPromptLoop() {
        assertEquals(
            FeaturePermissionAction.NOT_REQUIRED_ON_OS,
            PermissionPromptHelper.resolveAction(
                sdkInt = Build.VERSION_CODES.S_V2,
                requiredMinSdk = Build.VERSION_CODES.TIRAMISU,
                isGranted = false,
                hasAskedBefore = false,
                hasBeenDeniedBefore = false,
                shouldShowRationale = false
            )
        )
        assertEquals(
            FeaturePermissionAction.REQUEST_RUNTIME_PERMISSION,
            PermissionPromptHelper.resolveAction(
                sdkInt = Build.VERSION_CODES.Q,
                requiredMinSdk = Build.VERSION_CODES.Q,
                isGranted = false,
                hasAskedBefore = false,
                hasBeenDeniedBefore = false,
                shouldShowRationale = false
            )
        )

        assertEquals(
            FeaturePermissionAction.REQUEST_RUNTIME_PERMISSION,
            PermissionPromptHelper.resolveAction(
                sdkInt = Build.VERSION_CODES.TIRAMISU,
                requiredMinSdk = Build.VERSION_CODES.TIRAMISU,
                isGranted = false,
                hasAskedBefore = false,
                hasBeenDeniedBefore = false,
                shouldShowRationale = false
            )
        )

        assertEquals(
            FeaturePermissionAction.OPEN_APP_SETTINGS,
            PermissionPromptHelper.resolveAction(
                sdkInt = Build.VERSION_CODES.TIRAMISU,
                requiredMinSdk = Build.VERSION_CODES.TIRAMISU,
                isGranted = false,
                hasAskedBefore = true,
                hasBeenDeniedBefore = true,
                shouldShowRationale = false
            )
        )

        PermissionPromptHelper.recordPromptResult(context, Manifest.permission.CAMERA, granted = false)
        assertTrue(PermissionPromptHelper.wasAskedBefore(context, Manifest.permission.CAMERA))
        assertTrue(PermissionPromptHelper.wasDeniedBefore(context, Manifest.permission.CAMERA))
    }

    // -------------------------------------------------------------------------
    // Audit 08: Shared MealSlotSelector across morning, evening, historical dates & overrides
    // -------------------------------------------------------------------------

    @Test
    fun audit08_mealSlotSelectorHandlesTimeOfDayHistoricalDatesAndExplicitOverrides() {
        val today = "2026-04-20"
        val yesterday = "2026-04-19"

        assertEquals(
            MealSlot.BREAKFAST,
            MealSlotSelector.resolveInitialSlot(selectedDateKey = today, todayDateKey = today, hourOfDay = 8)
        )
        assertEquals(
            MealSlot.LUNCH,
            MealSlotSelector.resolveInitialSlot(selectedDateKey = today, todayDateKey = today, hourOfDay = 13)
        )
        assertEquals(
            MealSlot.DINNER,
            MealSlotSelector.resolveInitialSlot(selectedDateKey = today, todayDateKey = today, hourOfDay = 19)
        )
        assertEquals(
            MealSlot.SNACKS,
            MealSlotSelector.resolveInitialSlot(selectedDateKey = today, todayDateKey = today, hourOfDay = 22)
        )

        assertEquals(
            MealSlot.BREAKFAST,
            MealSlotSelector.resolveInitialSlot(selectedDateKey = yesterday, todayDateKey = today, hourOfDay = 19)
        )

        assertEquals(
            MealSlot.SNACKS,
            MealSlotSelector.resolveInitialSlot(
                userSelectedSlot = MealSlot.SNACKS,
                selectedDateKey = today,
                todayDateKey = today,
                hourOfDay = 8
            )
        )

        assertEquals(
            MealSlot.DINNER,
            MealSlotSelector.resolveInitialSlot(
                explicitSlot = MealSlot.DINNER,
                userSelectedSlot = MealSlot.BREAKFAST,
                selectedDateKey = yesterday,
                todayDateKey = today,
                hourOfDay = 8
            )
        )
    }

    // -------------------------------------------------------------------------
    // Audit 11: Family group scoped deletion & empty-state recovery
    // -------------------------------------------------------------------------

    @Test
    fun audit11_deletingOneLocalGroupRemovesOnlyItsRecordsAndFinalDeleteAllowsReCreation() = runBlocking {
        val vm = FamilyViewModel(repository)

        val group1Id = repository.createFamilyGroup(groupName = "Alpha Home", creatorName = "Alex").getOrThrow().id
        val group2Id = repository.createFamilyGroup(groupName = "Beta Crew", creatorName = "Sam").getOrThrow().id

        repository.saveSharedMealPlan(
            SharedMealPlanEntity(
                groupId = group1Id,
                dayOfWeek = "Mon",
                mealSlot = MealSlot.DINNER.key,
                title = "Alpha Salmon Bowl",
                calories = 620,
                proteinG = 45,
                updatedByName = "Alex"
            )
        )
        repository.saveSharedWorkoutGoal(
            SharedWorkoutGoalEntity(
                groupId = group1Id,
                title = "Alpha 50k Steps",
                category = "CARDIO",
                targetValue = 50000.0,
                currentValue = 12000.0,
                unit = "steps",
                updatedByName = "Alex"
            )
        )
        repository.saveSharedMealPlan(
            SharedMealPlanEntity(
                groupId = group2Id,
                dayOfWeek = "Tue",
                mealSlot = MealSlot.LUNCH.key,
                title = "Beta Chicken Wrap",
                calories = 510,
                proteinG = 42,
                updatedByName = "Sam"
            )
        )

        // Select group 1 and delete it via FamilyViewModel
        vm.selectGroup(group1Id)
        withTimeout(5_000L) { vm.uiState.first { it.activeGroup?.id == group1Id && it.mealPlans.size == 1 } }
        vm.deleteActiveGroup()

        // Group 1 and its dependent plans/goals are gone; Group 2 and its meal plan remain intact
        val remainingGroups = withTimeout(5_000L) { repository.observeFamilyGroups().first { it.size == 1 } }
        assertEquals(group2Id, remainingGroups.single().id)
        assertTrue(repository.observeSharedMealPlans(group1Id).first().isEmpty())
        assertTrue(repository.observeSharedWorkoutGoals(group1Id).first().isEmpty())
        assertEquals(1, repository.observeSharedMealPlans(group2Id).first().size)

        // Delete final remaining group -> leaves empty state with working creation
        vm.selectGroup(group2Id)
        withTimeout(5_000L) { vm.uiState.first { it.activeGroup?.id == group2Id } }
        vm.deleteActiveGroup()
        val afterFinalDelete = withTimeout(5_000L) { repository.observeFamilyGroups().first { it.isEmpty() } }
        assertTrue(afterFinalDelete.isEmpty())

        // Creating a fresh group afterward works cleanly
        val recreatedId = repository.createFamilyGroup("Fresh Group", "Jordan").getOrThrow().id
        assertTrue(recreatedId > 0L)
        assertEquals(1, repository.observeFamilyGroups().first().size)
    }

    // -------------------------------------------------------------------------
    // Audit 12: Typed CSV preview (zero writes), mapping/unit override & commit reuse
    // -------------------------------------------------------------------------

    @Test
    fun audit12_typedCsvPreviewPerformsZeroWritesReconcilesRowsAndCommitsExactOverrides() = runBlocking {
        val mixedCsv = """
            Date,Workout,Exercise,Load,Reps
            2026-04-10,Push Day,Bench Press,225,5
            2026-04-10,Push Day,Bench Press,185,abc
            ,Push Day,Bench Press,135,10
        """.trimIndent()

        // 1. Auto-preview flags unmapped weight column ("Load"), reconciles totals, and writes ZERO records to DB
        val initialPreview = FitnessMigrationImporter.previewWorkoutsCsvTyped(
            repository = repository,
            csvText = mixedCsv
        ).getOrThrow()

        assertEquals(3, initialPreview.totalDataRows)
        assertEquals(
            initialPreview.totalDataRows,
            initialPreview.acceptedRowCount + initialPreview.duplicateRowCount + initialPreview.rejectedRowCount
        )
        assertEquals(1, initialPreview.acceptedRowCount)
        assertEquals(2, initialPreview.rejectedRowCount)
        assertNull("Renamed 'Load' column should show as unmapped initially", initialPreview.mappedColumns["Weight"])
        assertTrue(initialPreview.warnings.any { it.contains("Weight column", ignoreCase = true) })
        assertTrue("Blank date rejection must be explained", initialPreview.rejectedRows.any { it.reason.contains("date", ignoreCase = true) })
        assertTrue("Invalid reps rejection must be explained", initialPreview.rejectedRows.any { it.reason.contains("rep", ignoreCase = true) })
        assertEquals("Preview must NOT mutate database", 0, db.workoutDao().getAllSessionsWithSetsOnce().size)

        // 2. Apply explicit column mapping (Weight -> Load) and LB unit override -> converts 225 lb to ~102.06 kg
        val correctedPreview = FitnessMigrationImporter.previewWorkoutsCsvTyped(
            repository = repository,
            csvText = mixedCsv,
            mappingOverride = CsvColumnMappingOverride(weightColumn = "Load"),
            weightUnitAssumption = CsvWeightUnitAssumption.LB,
            dateOrder = CsvDateOrder.AUTO_REJECT_AMBIGUOUS
        ).getOrThrow()

        assertEquals("Load", correctedPreview.mappedColumns["Weight"])
        assertEquals("Pounds (lb → converted to kg)", correctedPreview.assumedWeightUnit)
        assertEquals(1, correctedPreview.acceptedRowCount)
        assertEquals(2, correctedPreview.rejectedRowCount)
        assertEquals("Corrected preview still must NOT mutate database", 0, db.workoutDao().getAllSessionsWithSetsOnce().size)

        // 3. Commit reuses exact previewed data
        val summary = FitnessMigrationImporter.commitTypedPreview(
            repository = repository,
            preview = correctedPreview,
            duplicateHandling = CsvDuplicateHandling.SKIP_DUPLICATES
        ).getOrThrow()

        assertEquals(1, summary.sessionsOrDaysImported)
        assertEquals(1, summary.rowsImported)
        val savedSessions = db.workoutDao().getAllSessionsWithSetsOnce()
        assertEquals(1, savedSessions.size)
        val savedSets = savedSessions.single().sets
        assertEquals(1, savedSets.size)
        assertEquals(102.06, savedSets.single().weightKg, 0.25)
        assertEquals(5, savedSets.single().reps)
    }

    // -------------------------------------------------------------------------
    // Audit 13: Backup manifest, local diff, empty-section loss warning & invalid format blocking
    // -------------------------------------------------------------------------

    @Test
    fun audit13_backupManifestAndDiffHighlightEmptySectionWipeAndBlockInvalidFormats() = runBlocking {
        val sessionId = db.workoutDao().insertSession(
            WorkoutSessionEntity(
                title = "Upper Strength",
                dateKey = "2026-04-20",
                startedAtEpochMs = 1_710_000_000_000L,
                durationMinutes = 50,
                totalVolumeKg = 4500.0,
                notes = ""
            )
        )
        db.workoutDao().insertSets(
            listOf(
                WorkoutSetEntity(
                    sessionId = sessionId,
                    exerciseName = "Bench Press",
                    muscleGroup = "Chest",
                    setOrder = 1,
                    weightKg = 100.0,
                    reps = 5,
                    completed = true
                )
            )
        )
        db.nutritionDao().insertFoodLog(
            FoodLogEntity(
                dateKey = "2026-04-20",
                mealSlot = MealSlot.BREAKFAST.key,
                name = "Greek Yogurt",
                servingGrams = 170.0,
                calories = 220.0,
                proteinG = 22.0,
                carbsG = 14.0,
                fatG = 6.0
            )
        )

        val otherDb = Room.inMemoryDatabaseBuilder(context, CoreMetricDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            otherDb.nutritionDao().insertFoodLog(
                FoodLogEntity(
                    dateKey = "2026-04-20",
                    mealSlot = MealSlot.LUNCH.key,
                    name = "Chicken Salad",
                    servingGrams = 250.0,
                    calories = 450.0,
                    proteinG = 40.0,
                    carbsG = 20.0,
                    fatG = 18.0
                )
            )
            val plainBackup = BackupRestoreManager.exportFullBackupJson(otherDb, context)
            val encryptedBackup = BackupRestoreManager.encryptBackupJson(plainBackup, "audit13pass")

            val decryptedPreview = BackupRestoreManager.decryptAndInspectBackupJson(encryptedBackup, "audit13pass")
            val inspection = decryptedPreview.inspection
            assertEquals(BackupFileKind.FULL_BACKUP, inspection.kind)
            assertTrue("Schema version must be populated", inspection.version >= 1)
            assertNotNull("Creation timestamp must be populated", inspection.exportedAtEpochMs)
            assertEquals(0, inspection.workoutsCount)
            assertEquals(1, inspection.foodLogsCount)

            val localSnapshot = BackupRestoreManager.inspectLocalDataSnapshot(db)
            val diff = BackupRestoreManager.buildRestoreDiff(localSnapshot, inspection)
            assertTrue("Populated local workouts with 0 incoming workouts must trigger loss risk", diff.hasDataLossRisk)
            assertTrue(diff.sectionsAtRiskOfWipe.contains("Workouts"))
            assertFalse(diff.sectionsAtRiskOfWipe.contains("Food Logs"))

            // Verify preview performed zero mutations to local DB
            assertEquals(1, db.workoutDao().getAllSessionsWithSetsOnce().size)
            assertEquals(1, db.nutritionDao().getAllFoodLogsOnce().size)

            // Verify invalid / wrong-format files cannot reach confirmation
            val invalidInspection = BackupRestoreManager.inspectBackupJson("{not-valid-json")
            assertEquals(BackupFileKind.INVALID, invalidInspection.kind)
            assertNotNull(invalidInspection.errorMessage)
        } finally {
            otherDb.close()
        }
    }

    // -------------------------------------------------------------------------
    // Audit 15: Workout draft recovery (>=30 min prompt vs <30 min silent resume) & duration persistence
    // -------------------------------------------------------------------------

    @Test
    fun audit15_workoutDraftRecoveryPromptThresholdAndAdjustedDurationPersistence() = runBlocking {
        val baseTime = 1_750_000_000_000L
        var fakeNow = baseTime
        val fakeClock = object : WorkoutClock {
            override fun wallTimeMs(): Long = fakeNow
            override fun elapsedRealtimeMs(): Long = fakeNow
        }

        val shortGapDraft = ActiveWorkoutState(
            isActive = true,
            title = "Leg Day",
            startedAtMs = baseTime,
            lastActivityEpochMs = baseTime + 10 * 60_000L,
            exercises = listOf(
                DraftExercise(
                    localId = 1L,
                    name = "Barbell Back Squat",
                    muscleGroup = "Legs",
                    sets = listOf(DraftSet(10L, weightKg = "100", reps = "5", completed = true))
                )
            )
        )

        // Brief interruption (10 min gap) should NOT prompt
        assertNull(
            WorkoutDraftMath.shouldPromptDraftRecovery(shortGapDraft, nowWallMs = baseTime + 20 * 60_000L)
        )

        // Long interruption (45 min gap >= 30 min) MUST prompt without discarding sets
        val longGapPrompt = WorkoutDraftMath.shouldPromptDraftRecovery(
            shortGapDraft,
            nowWallMs = baseTime + 55 * 60_000L
        )
        assertNotNull(longGapPrompt)

        // Persist draft, advance clock by 90 minutes, hydrate a new WorkoutViewModel
        val encoded = WorkoutDraftCodec.encode(shortGapDraft)
        prefsRepo.setActiveWorkoutDraftJson(encoded)
        fakeNow = baseTime + 90 * 60_000L

        val vm = WorkoutViewModel(repository, prefsRepo, clock = fakeClock, draftDebounceMs = 0L)
        val prompt = withTimeout(5_000L) { vm.draftRecoveryPrompt.first { it != null } }
        assertNotNull("Abandoned draft >= 30 min must trigger recovery prompt", prompt)
        assertEquals(1, prompt!!.completedSetCount)
        assertEquals(1, prompt.totalSetCount)
        assertTrue("Sets must never be silently discarded", vm.activeWorkout.value.isActive)

        // Adjust duration to 42 min -> persists into codec and feeds save-time calculation
        vm.adjustRecoveredDuration(42)
        assertNull("Recovery prompt dismisses after duration adjustment", vm.draftRecoveryPrompt.value)
        assertEquals(42, vm.activeWorkout.value.adjustedDurationMinutes)

        // Verify persisted draft round-trips adjustedDurationMinutes across restart
        val decoded = withTimeout(5_000L) {
            prefsRepo.preferencesFlow
                .map { WorkoutDraftCodec.decode(it.activeWorkoutDraftJson) }
                .first { it?.adjustedDurationMinutes == 42 }
        }
        assertNotNull(decoded)
        assertEquals(42, decoded?.adjustedDurationMinutes)

        // Verify save-time duration calculation honors adjustedDurationMinutes
        val durationEval = WorkoutDraftMath.evaluateElapsedDuration(
            draft = vm.activeWorkout.value,
            nowWallMs = fakeNow,
            nowRealtimeMs = fakeNow,
            validSetCount = 1
        )
        assertEquals(42, durationEval.resolvedMinutes)
        assertFalse(durationEval.isAnomalous)
    }

    // -------------------------------------------------------------------------
    // Audit 17: Searchable Settings index with synonyms
    // -------------------------------------------------------------------------

    @Test
    fun audit17_settingsSearchResolvesSynonymsAndCategoriesAccurately() {
        val family = SettingsSearchIndex.search(context.resources, "family")
        assertEquals("family_groups", family.first().id)
        assertTrue(family.any { it.sectionKey == SettingsSectionKeys.NAVIGATION })
        assertFalse(family.any { it.sectionKey == SettingsSectionKeys.UNITS_MEASUREMENTS })
        val poundsMatches = SettingsSearchIndex.search(context.resources, "pounds")
        assertTrue("Query 'pounds' must find weight units", poundsMatches.isNotEmpty())
        assertEquals(SettingsSectionKeys.UNITS_MEASUREMENTS, poundsMatches.first().sectionKey)

        val backupMatches = SettingsSearchIndex.search(context.resources, "backup")
        assertTrue("Query 'backup' must find backup & restore", backupMatches.isNotEmpty())
        assertEquals(SettingsSectionKeys.BACKUP_RESTORE, backupMatches.first().sectionKey)
        assertTrue("Destructive backup/restore retains confirmation metadata", backupMatches.first().requiresConfirmation)

        val reminderMatches = SettingsSearchIndex.search(context.resources, "reminders")
        assertTrue("Query 'reminders' must find notifications & reminders", reminderMatches.isNotEmpty())
        assertEquals(SettingsSectionKeys.NOTIFICATIONS_REMINDERS, reminderMatches.first().sectionKey)

        SettingsCategory.entries.forEach { category ->
            assertTrue(
                "Category ${context.getString(category.label)} must contain entries",
                SettingsSearchIndex.entriesForCategory(category).isNotEmpty()
            )
        }
    }

    // -------------------------------------------------------------------------
    // Audit 19: Shared localized fitness terminology glossary
    // -------------------------------------------------------------------------

    @Test
    fun audit19_fitnessGlossaryCoversCoreTermsWithLocalizedDefinitionsExamplesAndUnits() {
        val requiredTerms = listOf(
            FitnessTerm.RPE,
            FitnessTerm.ONE_RM,
            FitnessTerm.ROM,
            FitnessTerm.TDEE,
            FitnessTerm.BMR,
            FitnessTerm.ACWR,
            FitnessTerm.PR,
            FitnessTerm.RHR
        )
        requiredTerms.forEach { term ->
            val def = FitnessGlossary.resolve(context, term)
            assertTrue("${term.abbreviation} full name must not be blank", def.fullName.isNotBlank())
            assertTrue("${term.abbreviation} summary must not be blank", def.plainSummary.isNotBlank())
            assertTrue("${term.abbreviation} example must not be blank", def.example.isNotBlank())
            assertTrue("${term.abbreviation} unit hint must not be blank", def.unitHint.isNotBlank())
        }
    }


    @Test fun issue59_localizedTransferAndServiceFeedbackPreservesCountsAndArguments() {
        val resources = context.resources
        fun quantity(id: Int, count: Int) = resources.getQuantityString(id, count, count)
        assertEquals("1 workout", quantity(R.plurals.settings_ui_workouts, 1))
        assertEquals("0 workouts", quantity(R.plurals.settings_ui_workouts, 0))
        assertEquals("1 food entry", quantity(R.plurals.settings_ui_entries, 1))
        assertEquals("2 food entries", quantity(R.plurals.settings_ui_entries, 2))
        assertEquals("1 pending approval", quantity(R.plurals.settings_ui_pending, 1))
        assertEquals("3 pending approvals", quantity(R.plurals.settings_ui_pending, 3))
        val source = "CSV %1\$s 100% 🍏 ".repeat(16)
        assertEquals("No new records. Skipped 1 duplicate from $source.",
            resources.getQuantityString(R.plurals.settings_ui_skip_duplicates, 1, 1, source))
        assertEquals("Sent preview alert for $source",
            resources.getString(R.string.settings_ui_sent_preview_alert_for, source))
        assertTrue(quantity(R.plurals.settings_ui_unavailable_photos, 1).contains("1 progress photo cannot"))
        assertTrue(quantity(R.plurals.settings_ui_unavailable_photos, 2).contains("2 progress photos cannot"))
        assertTrue(resources.getString(R.string.settings_ui_partial_restore, "Restored.").contains("unavailable"))
    }

    @Test fun issue59_resolveNestedReadinessAndSyncMessagesInTheCurrentLocale() {
        val config = android.content.res.Configuration(context.resources.configuration)
        config.setLocale(java.util.Locale.GERMANY)
        val german = context.createConfigurationContext(config).resources
        val sleep = WellnessNotice.Label(R.string.wellness_sleep_and_naps, 7.5, 0.5, 8.0)
        val summary = WellnessNotice.Joined(listOf(WellnessNotice.Count(R.plurals.wellness_steps_count, 1), sleep), " • ")
        val feedback = WellnessNotice.Label(R.string.wellness_sync_with_issues, summary,
            WellnessNotice.Label(R.string.wellness_permissions_needed, WellnessNotice.Label(R.string.wellness_resting_hr)))
        val expected = "Synced from Health Connect: 1 step • 7.5 h sleep + 0.5 h naps (8.0 h in 24 h) (Permissions needed: Resting HR)"
        assertEquals(expected, feedback.resolve(context.resources))
        assertEquals(expected.replace('.', ','), feedback.resolve(german))
        assertEquals("Water: 72%", WellnessNotice.Label(R.string.wellness_water_percent, 72).resolve(german))
        assertEquals("2-day load: Light (1 set)", WellnessNotice.Count(R.plurals.wellness_load_light, 1).resolve(german))
        assertTrue(WellnessNotice.Count(R.plurals.wellness_working_sets, 2, "2026-06-10", "2026-06-11")
            .resolve(german).contains("2 completed working sets logged from 2026-06-10 through 2026-06-11"))
    }

    @Test fun issue59_displayLabelsPreserveStoredKeysAndCustomNames() {
        val keys = listOf("BREAKFAST", "LUNCH", "DINNER", "SNACKS")
        app.rynpace.github.data.MealSlot.entries.forEachIndexed { index, meal ->
            assertEquals(keys[index], meal.key)
            assertEquals(meal.label, context.getString(meal.labelRes()))
            assertEquals(meal, app.rynpace.github.data.MealSlot.fromKey(meal.key))
        }
        val scope = app.rynpace.github.data.CsvExportScope.NUTRITION
        assertEquals("rynpace_nutrition", scope.filePrefix)
        assertEquals("Food, Macros & Micros", context.getString(scope.labelRes()))
        assertEquals("Chest", context.resources.categoryLabel("Chest"))
        val ownCategory = "Full Body 100% • दौड़"
        assertEquals(ownCategory, context.resources.categoryLabel(ownCategory))
        val backup = SettingsSearchIndex.entries.first { it.sectionKey == SettingsSectionKeys.BACKUP_RESTORE }
        assertTrue(backup in SettingsSearchIndex.search(context.resources, context.getString(backup.title)))
    }

    @Test fun issue59_trackingLabelsKeepNamesUnitsAndSpokenTargets() {
        fun localized(locale: java.util.Locale) = context.createConfigurationContext(
            android.content.res.Configuration(context.resources.configuration).apply { setLocale(locale) }
        ).resources
        val res = localized(java.util.Locale.US)
        val name = "100% " + "ماء".repeat(50)
        assertEquals("Save $name to favorites", res.getString(R.string.tracking_add_favorite, name))
        assertEquals(" • 102 bpm", res.getString(R.string.tracking_heart_rate, 102))
        assertEquals("Readiness score: 78 out of 100, Limited", res.getString(R.string.tracking_readiness, 78, "Limited"))
        fun kcal(value: Int) = res.getQuantityString(R.plurals.tracking_kilocalories, value, value)
        assertEquals("Calories: 250 kilocalories consumed. Tap to log.", res.getString(R.string.tracking_calories_guest, kcal(250)))
        assertEquals("Calories: 1 kilocalorie consumed. Tap to log.", res.getString(R.string.tracking_calories_guest, kcal(1)))
        assertEquals("Calories: 1 kilocalorie left, 1799 of 1800 kilocalories consumed. Open Fuel.",
            res.getString(R.string.tracking_calories, kcal(1), 1799, kcal(1800)))
        assertEquals("0 kilocalories", kcal(0))
        assertEquals("25 percent of daily target", res.getString(R.string.tracking_daily_percent, 25))
        val preview = localized(java.util.Locale.FRANCE).getString(R.string.tracking_serving_preview, 193, 7.5, 23.0, 5.0)
        assertTrue(preview, preview.contains("7,5g"))
    }

    @Test fun issue59_weeklyReviewResolvesCountsAndKeepsGuestAndTargetAdviceSeparate() {
        val resources = context.createConfigurationContext(android.content.res.Configuration(
            context.resources.configuration).apply { setLocale(java.util.Locale.US) }).resources
        val profile = NutritionProfileEntity(calorieTarget = 1850, proteinTargetG = 90)
        fun review(days: Int, workouts: Int, cal: Int, protein: Int, saved: Boolean = false,
                   delta: Double? = null, unit: WeightUnit = WeightUnit.KG) =
            weeklyCoachingInsights(days, cal, protein, profile.takeIf { saved }, workouts, delta, unit)
                .map { it.resolve(resources) }

        assertTrue(review(0, 0, 0, 0).first().startsWith("Log meals"))
        val guest = review(1, 1, 1400, 63)
        assertTrue(guest.first().contains("1 day of meals averaging 1400 kcal and 63 g protein"))
        assertTrue(guest.last().startsWith("1 workout logged"))
        assertFalse(guest.any { "1850" in it || "2400" in it })
        val multiple = review(3, 2, 1100, 60, delta = -1.0, unit = WeightUnit.LB)
        assertTrue(multiple.first().contains("3 days of meals"))
        assertTrue(multiple[1].startsWith("2 workouts"))
        assertTrue("decreased" in multiple.last() && "lb" in multiple.last())
        val configured = review(7, 4, 1700, 77, saved = true, delta = 1.0)
        assertTrue("1700 kcal" in configured[0] && "1850 kcal" in configured[0])
        assertTrue("90 g goal" in configured[1])
        assertTrue("4 sessions" in configured[2])
        assertTrue("increased" in configured.last() && "kg" in configured.last())
        val below = review(1, 0, 1699, 76, saved = true, delta = 0.1)
        assertEquals(3, below.size)
        assertTrue("151 kcal under" in below[0] && "14 g below" in below[1])
        assertTrue("151 kcal above" in review(1, 0, 2001, 85, saved = true).first())
    }

    @Test fun issue59_localizedPermissionCountsAndLongLabelsKeepFormatting() {
        val res = context.createConfigurationContext(android.content.res.Configuration(
            context.resources.configuration).apply { setLocale(java.util.Locale.US) }).resources
        fun grantMessage(granted: Int, total: Int) = app.rynpace.github.ui.wellness.WellnessNotice.Count(
            R.plurals.wellness_granted, total, granted
        ).resolve(res)
        assertEquals("Granted 1 of 1 permission. Syncing permitted metrics…", grantMessage(1, 1))
        assertEquals("Granted 1 of 3 permissions. Syncing permitted metrics…", grantMessage(1, 3))
        assertEquals("Health Connect · 1 permission",
            res.getQuantityString(app.rynpace.github.R.plurals.privacy_health_grants, 1, 1))
        assertEquals("Health Connect · 3 permissions",
            res.getQuantityString(app.rynpace.github.R.plurals.privacy_health_grants, 3, 3))
        val item = "A %1" + "$" + "s sample · " + "ماء".repeat(100)
        assertEquals("Remove $item?", res.getString(app.rynpace.github.R.string.removal_title, item))
        val notice = app.rynpace.github.ui.wellness.WellnessNotice.Label(app.rynpace.github.R.string.wellness_notice_added_habit, item)
        assertEquals("Added habit \"$item\".", notice.resolve(res))
        assertEquals("Remove $item from favorites", res.getString(app.rynpace.github.R.string.a11y_remove_from_favorites, item))
        assertEquals("Could not read selected CSV file.", res.getString(app.rynpace.github.R.string.settings_notice_could_not_read_selected_csv_file))
        assertEquals("78% of budget", res.getString(app.rynpace.github.R.string.feature_budget_percent, 78))
        assertEquals("Copied 1 item from $item", res.getQuantityString(app.rynpace.github.R.plurals.feature_copy_count, 1, 1, item))
        assertEquals("Copied 3 items from $item", res.getQuantityString(app.rynpace.github.R.plurals.feature_copy_count, 3, 3, item))
        assertEquals("3 cards hidden", res.getQuantityString(app.rynpace.github.R.plurals.feature_hidden_cards, 3, 3))
        assertEquals("4g protein • 1 item", res.getQuantityString(app.rynpace.github.R.plurals.feature_protein_items, 1, 4, 1))
        assertEquals("4g protein • 2 items", res.getQuantityString(app.rynpace.github.R.plurals.feature_protein_items, 2, 4, 2))
        assertEquals("10 min • 1 movement", res.getQuantityString(app.rynpace.github.R.plurals.feature_routine_duration, 1, 10, 1))
        assertEquals("10 min • 5 movements", res.getQuantityString(app.rynpace.github.R.plurals.feature_routine_duration, 5, 10, 5))
        assertEquals("1 New 1RM Personal Record!", res.getQuantityString(app.rynpace.github.R.plurals.feature_personal_records, 1, 1))
        assertEquals("2 New 1RM Personal Records!", res.getQuantityString(app.rynpace.github.R.plurals.feature_personal_records, 2, 2))
        assertEquals("\"$item\" has 1 exercise. Completed sets 1/2.",
            res.getQuantityString(app.rynpace.github.R.plurals.feature_recovery_summary, 1, item, 1, 1, 2))
    }
}
