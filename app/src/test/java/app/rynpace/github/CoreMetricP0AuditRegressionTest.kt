package app.rynpace.github

import app.rynpace.github.data.ai.AiTransferReview
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.withTimeout
import android.content.Context
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.CoreMetricRepository
import app.rynpace.github.data.ai.AgentApprovalCoordinator
import app.rynpace.github.data.ai.AiCoachOrchestrator
import app.rynpace.github.data.ai.AiContextOptions
import app.rynpace.github.data.ai.AiProviderProfile
import app.rynpace.github.data.ai.AiProviderType
import app.rynpace.github.data.ai.BridgeIncomingRequest
import app.rynpace.github.data.ai.ExternalMcpClient
import app.rynpace.github.data.ai.LocalBridgeConfig
import app.rynpace.github.data.ai.LocalMcpRestBridgeServer
import app.rynpace.github.data.ai.UnifiedAiProviderClient
import app.rynpace.github.data.local.BiometricLogEntity
import app.rynpace.github.data.local.CoreMetricDatabase
import app.rynpace.github.data.local.FoodLogEntity
import app.rynpace.github.data.local.NutritionProfileEntity
import app.rynpace.github.data.local.ProgressPhotoEntity
import app.rynpace.github.data.local.ReadinessLogEntity
import app.rynpace.github.data.local.WorkoutSessionEntity
import app.rynpace.github.data.local.WorkoutSessionWithSets
import app.rynpace.github.data.local.WorkoutSetEntity
import app.rynpace.github.data.network.ScannedFoodProduct
import app.rynpace.github.data.platform.BackupFileKind
import app.rynpace.github.data.platform.BackupRestoreManager
import app.rynpace.github.data.platform.EmptyBackupConfirmationRequiredException
import app.rynpace.github.data.platform.HealthConnectHeartRateSample
import app.rynpace.github.data.platform.HealthConnectManager
import app.rynpace.github.data.platform.HealthConnectSnapshot
import app.rynpace.github.data.platform.HealthConnectWeightMeasurement
import app.rynpace.github.data.platform.StepSensorManager
import androidx.health.connect.client.records.SleepSessionRecord
import app.rynpace.github.data.preferences.AvatarGender
import app.rynpace.github.data.preferences.PinHashHelper
import app.rynpace.github.data.preferences.ThemeMode
import app.rynpace.github.data.preferences.UserPreferencesRepository
import app.rynpace.github.data.preferences.WeightUnit
import app.rynpace.github.ui.nutrition.NutritionViewModel
import app.rynpace.github.ui.progress.ProgressViewModel
import app.rynpace.github.ui.settings.OnboardingResult
import app.rynpace.github.ui.wellness.TodayCrossTabSummary
import app.rynpace.github.ui.wellness.WellnessViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import java.time.Duration
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CoreMetricP0AuditRegressionTest {

    private lateinit var context: Context
    private lateinit var db: CoreMetricDatabase
    private lateinit var prefsRepo: UserPreferencesRepository
    private lateinit var repo: CoreMetricRepository
    private lateinit var initialPrefsSnapshot: JSONObject

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, CoreMetricDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        prefsRepo = UserPreferencesRepository(context)
        initialPrefsSnapshot = kotlinx.coroutines.runBlocking { prefsRepo.exportBackupJson() }
        repo = CoreMetricRepository(db, FakeOpenFoodFactsApi(), prefsRepo)
    }

    @After
    fun tearDown() {
        kotlinx.coroutines.runBlocking {
            prefsRepo.restoreFromBackupJson(initialPrefsSnapshot)
        }
        db.close()
    }

    // =========================================================================
    // Issue #93 — Privacy PIN hashing, toggle preservation, and recovery
    // =========================================================================

    @Test
    fun issue93_pinSetToggleChangeAndDeviceRecoveryPreserveUsabilityAndData() = runTest {
        val photoFile = File(context.filesDir, "test_pin_photo_${System.nanoTime()}.jpg").apply {
            writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xD9.toByte()))
        }
        try {
            repo.addProgressPhoto(
                ProgressPhotoEntity(
                    dateKey = "2026-06-01",
                    filePath = photoFile.absolutePath,
                    pose = "Front"
                )
            )

            // 1. Set 4-digit PIN once
            prefsRepo.setPrivacyPin("2468", enableLock = true)
            val afterSet = prefsRepo.preferencesFlow.first()
            assertTrue(afterSet.privacyLockEnabled)
            assertTrue(PinHashHelper.verifyPin("2468", afterSet.privacyPinHash))
            assertFalse(PinHashHelper.verifyPin("1234", afterSet.privacyPinHash))
            val originalHash = afterSet.privacyPinHash

            // 2. Toggle OFF and ON repeatedly — must NEVER re-hash the stored hash
            prefsRepo.setPrivacyLockEnabled(false)
            prefsRepo.setPrivacyLockEnabled(true)
            prefsRepo.setPrivacyLockEnabled(false)
            prefsRepo.setPrivacyLockEnabled(true)
            val afterToggles = prefsRepo.preferencesFlow.first()
            assertTrue(afterToggles.privacyLockEnabled)
            assertEquals(originalHash, afterToggles.privacyPinHash)
            assertTrue(PinHashHelper.verifyPin("2468", afterToggles.privacyPinHash))
            assertFalse(PinHashHelper.verifyPin("9999", afterToggles.privacyPinHash))

            // 3. Attempting to pass a stored hash into setPrivacyLock must be rejected and NEVER double-hash
            try {
                prefsRepo.setPrivacyLock(enabled = true, pinPlaintext = originalHash)
                fail("Expected setPrivacyLock to reject a non-4-digit hash string")
            } catch (_: IllegalArgumentException) {
                // expected — prevents double-hashing regressions
            }
            val afterLegacyCall = prefsRepo.preferencesFlow.first()
            assertEquals(originalHash, afterLegacyCall.privacyPinHash)
            assertTrue(PinHashHelper.verifyPin("2468", afterLegacyCall.privacyPinHash))

            // 4. Change PIN: old PIN stops working, new PIN works
            prefsRepo.setPrivacyPin("7531", enableLock = true)
            val afterChange = prefsRepo.preferencesFlow.first()
            assertFalse(PinHashHelper.verifyPin("2468", afterChange.privacyPinHash))
            assertTrue(PinHashHelper.verifyPin("7531", afterChange.privacyPinHash))

            // 5. Device-credential recovery replaces PIN without deleting progress photos
            prefsRepo.setPrivacyPin("8080", enableLock = true)
            val afterRecovery = prefsRepo.preferencesFlow.first()
            assertTrue(PinHashHelper.verifyPin("8080", afterRecovery.privacyPinHash))
            assertEquals(1, db.nutritionDao().getAllProgressPhotosOnce().size)
            assertTrue(photoFile.exists())
        } finally {
            photoFile.delete()
        }
    }

    // =========================================================================
    // Issue #1 — Backup validation, Family Pack rejection, and atomic rollback
    // =========================================================================

    @Test
    fun issue01_restoreRejectsFamilyPackMalformedFutureVersionAndRollsBackOnFailure() = runTest {
        val today = "2026-06-10"
        val photoFile = File(context.filesDir, "existing_photo_${System.nanoTime()}.jpg").apply {
            writeBytes(byteArrayOf(1, 2, 3, 4))
        }
        try {
            repo.addBiometricLog(BiometricLogEntity(dateKey = today, weightKg = 78.5, sourceType = "MANUAL"))
            repo.addFoodLog(
                FoodLogEntity(
                    dateKey = today,
                    mealSlot = "LUNCH",
                    name = "Grilled Chicken Bowl",
                    servingGrams = 300.0,
                    calories = 620.0,
                    proteinG = 52.0,
                    carbsG = 55.0,
                    fatG = 18.0
                )
            )
            repo.addProgressPhoto(
                ProgressPhotoEntity(dateKey = today, filePath = photoFile.absolutePath, pose = "Front")
            )
            val groupId = repo.createFamilyGroup("Household Squad", "Alex").getOrThrow().id
            prefsRepo.setThemeMode(ThemeMode.DARK)

            // 1. Export a Family Pack and attempt to pass it into full restore -> MUST reject without erasing data
            val familyPackJson = BackupRestoreManager.exportFamilyGroupPackJson(db, groupId)
            val familyInspection = BackupRestoreManager.inspectBackupJson(familyPackJson)
            assertEquals(BackupFileKind.FAMILY_PACK, familyInspection.kind)

            try {
                BackupRestoreManager.restoreFullBackupJson(db, familyPackJson, context)
                fail("Expected restoreFullBackupJson to reject a Family Pack")
            } catch (expected: IllegalArgumentException) {
                assertTrue(expected.message.orEmpty().contains("Family Pack", ignoreCase = true))
            }
            assertEquals(1, db.nutritionDao().getAllFoodLogsOnce().size)
            assertEquals(1, db.nutritionDao().getAllBiometricsOnce().size)
            assertEquals(1, db.nutritionDao().getAllProgressPhotosOnce().size)
            assertEquals(ThemeMode.DARK, prefsRepo.preferencesFlow.first().themeMode)

            // 2. Truncated / malformed JSON -> reject without modifying DB
            try {
                BackupRestoreManager.restoreFullBackupJson(
                    db = db,
                    jsonString = """{"app":"CoreMetric","version":2,"workouts":[""",
                    context = context
                )
                fail("Expected restoreFullBackupJson to reject malformed JSON")
            } catch (_: IllegalArgumentException) {
                // expected
            }
            assertEquals(1, db.nutritionDao().getAllFoodLogsOnce().size)

            // 3. Unsupported future schema version -> reject without modifying DB
            val futureJson = JSONObject().apply {
                put("app", "CoreMetric")
                put("type", "CoreMetricFullBackup")
                put("version", 99)
                put("workouts", JSONArray())
                put("foodLogs", JSONArray())
                put("biometrics", JSONArray())
                put("familyGroups", JSONArray())
            }.toString()
            assertEquals(BackupFileKind.UNSUPPORTED_VERSION, BackupRestoreManager.inspectBackupJson(futureJson).kind)
            try {
                BackupRestoreManager.restoreFullBackupJson(db, futureJson, context)
                fail("Expected restoreFullBackupJson to reject future schema version")
            } catch (_: IllegalArgumentException) {
                // expected
            }
            assertEquals(1, db.nutritionDao().getAllFoodLogsOnce().size)

            // 4. Valid empty backup -> requires explicit allowEmptyBackup = true
            val emptyDb = Room.inMemoryDatabaseBuilder(context, CoreMetricDatabase::class.java)
                .allowMainThreadQueries()
                .build()
            val emptyBackupJson = try {
                BackupRestoreManager.exportFullBackupJson(emptyDb, context)
            } finally {
                emptyDb.close()
            }
            val emptyInspection = BackupRestoreManager.inspectBackupJson(emptyBackupJson)
            assertEquals(BackupFileKind.FULL_BACKUP, emptyInspection.kind)
            assertTrue(emptyInspection.isEmptyValidBackup)
            try {
                BackupRestoreManager.restoreFullBackupJson(
                    db = db,
                    jsonString = emptyBackupJson,
                    context = context,
                    allowEmptyBackup = false
                )
                fail("Expected EmptyBackupConfirmationRequiredException")
            } catch (_: EmptyBackupConfirmationRequiredException) {
                // expected
            }
            assertEquals(1, db.nutritionDao().getAllFoodLogsOnce().size)

            // 5. Simulated mid-transaction failure -> MUST roll back DB & prefs cleanly!
            val validBackupJson = BackupRestoreManager.exportFullBackupJson(db, context)
            prefsRepo.setThemeMode(ThemeMode.LIGHT)
            try {
                BackupRestoreManager.restoreFullBackupJson(
                    db = db,
                    jsonString = validBackupJson,
                    context = context,
                    onAfterTransactionBeforeCommitForTest = {
                        throw IllegalStateException("Simulated disk write failure mid-transaction")
                    }
                )
                fail("Expected simulated failure to propagate")
            } catch (_: IllegalStateException) {
                // expected
            }
            assertEquals(1, db.nutritionDao().getAllFoodLogsOnce().size)
            assertEquals(ThemeMode.LIGHT, prefsRepo.preferencesFlow.first().themeMode)

            // 6. Plain & encrypted valid full backup round-trip succeeds cleanly
            val encrypted = BackupRestoreManager.encryptBackupJson(validBackupJson, "StrongPass#2026")
            assertEquals(BackupFileKind.ENCRYPTED_BACKUP, BackupRestoreManager.inspectBackupJson(encrypted).kind)
            val decrypted = BackupRestoreManager.decryptBackupJson(encrypted, "StrongPass#2026")
            val targetDb = Room.inMemoryDatabaseBuilder(context, CoreMetricDatabase::class.java)
                .allowMainThreadQueries()
                .build()
            try {
                val restoredSummary = BackupRestoreManager.restoreFullBackupJson(targetDb, decrypted, context)
                assertEquals(1, restoredSummary.foodLogsRestored)
                val restoredBios = targetDb.nutritionDao().getAllBiometricsOnce()
                assertEquals(1, restoredBios.size)
                assertEquals("MANUAL", restoredBios.first().sourceType)
            } finally {
                targetDb.close()
            }
        } finally {
            photoFile.delete()
        }
    }

    // =========================================================================
    // Issues #2 & #7 — Onboarding Skip & Guest Nutrition Experience
    // =========================================================================

    @Test
    fun issues02And07_skipOnboardingRecordsNoFictionalBaselineAndEnablesGuestLogging() = kotlinx.coroutines.runBlocking {
        // Simulate MainActivity Skip branch
        prefsRepo.skipOnboarding(
            themeMode = ThemeMode.SYSTEM,
            dynamicColorEnabled = true
        )

        val prefs = prefsRepo.preferencesFlow.first()
        assertTrue(prefs.hasCompletedOnboarding)
        assertFalse(prefs.hasConfiguredProfile)

        // ZERO nutrition profile row and ZERO fictional 74.0 kg biometric row exist!
        assertNull(db.nutritionDao().getProfileOnce())
        assertTrue(db.nutritionDao().getAllBiometricsOnce().isEmpty())

        // Guest food logs must survive the first configuration of targets.
        val today = CoreMetricDomain.todayDateKey()
        repo.addFoodLog(
            FoodLogEntity(
                dateKey = today,
                mealSlot = "BREAKFAST",
                name = "Oatmeal & Berries",
                servingGrams = 250.0,
                calories = 410.0,
                proteinG = 14.0,
                carbsG = 68.0,
                fatG = 8.0
            )
        )

        // Persisted guest nutrition profile remains null across restarts
        assertNull(repo.observeConfiguredNutritionProfile().first())
        val loggedMeals = db.nutritionDao().getAllFoodLogsOnce()
        assertEquals(1, loggedMeals.size)
        assertEquals(410.0, loggedMeals.first().calories, 0.01)

        // Use the real save path exactly once. Room and DataStore finish on worker
        // threads and the ViewModel resumes on Robolectric's paused main looper.
        val nutritionVm = NutritionViewModel(repo, prefsRepo)
        try {
            nutritionVm.updateCustomTargets(
                calorieTarget = 2150,
                proteinTargetG = 155,
                carbsTargetG = 220,
                fatTargetG = 70,
                waterTargetMl = 2600
            )
            val main = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
            withTimeout(10_000L) {
                while (nutritionVm.statusMessage.value == null) {
                    main.idle()
                    kotlinx.coroutines.delay(10)
                }
            }
        } finally {
            nutritionVm.viewModelScope.cancel()
        }
        val configured = requireNotNull(repo.observeConfiguredNutritionProfile().first())
        assertEquals(2150, configured.calorieTarget)
        assertEquals(155, configured.proteinTargetG)
        assertEquals(220, configured.carbsTargetG)
        assertEquals(70, configured.fatTargetG)
        assertEquals(2600, configured.waterTargetMl)
        assertTrue(prefsRepo.preferencesFlow.first().hasConfiguredProfile)
        assertEquals(1, db.nutritionDao().getAllFoodLogsOnce().size)

        // Explicit confirmed 74.0 kg during onboarding DOES record a single ONBOARDING baseline
        repo.addBiometricLog(
            BiometricLogEntity(
                dateKey = today,
                weightKg = 74.0,
                notes = "Onboarding baseline",
                sourceType = "ONBOARDING"
            )
        )
        val biometrics = db.nutritionDao().getAllBiometricsOnce()
        assertEquals(1, biometrics.size)
        assertEquals(74.0, biometrics.first().weightKg ?: 0.0, 0.01)
        assertEquals("ONBOARDING", biometrics.first().sourceType)
    }

    // =========================================================================
    // Issue #3 — Readiness advice withheld when recovery data is missing
    // =========================================================================

    @Test
    fun issue03_readinessWithholdsGreenLightWithoutRecentRecoveryEvidence() {
        val today = "2026-06-15"
        val emptySummary = TodayCrossTabSummary(hasNutritionTargets = false)

        // 1. Fresh/empty profile (no check-in, no sleep, 0 sets, 0 water) -> NEVER GREEN LIGHT / PRs!
        val missingVerdict = WellnessViewModel.computeReadinessVerdict(
            dayKey = today,
            checkIn = null,
            summary = emptySummary,
            workouts = emptyList(),
            biometrics = emptyList(),
            hcSnap = null
        )
        assertFalse(missingVerdict.hasSufficientData)
        assertNull(missingVerdict.score)
        assertEquals("CHECK-IN NEEDED", missingVerdict.tierTag.resolve(context.resources))
        assertNotEquals("GREEN LIGHT", missingVerdict.tierTag.resolve(context.resources))
        assertFalse(missingVerdict.verdictHeadline.resolve(context.resources).contains("Push PRs", ignoreCase = true))

        // 2. Stale sleep from 5 days ago must NOT unlock readiness
        val staleSleep = BiometricLogEntity(
            dateKey = CoreMetricDomain.shiftDateKey(today, -5),
            sleepHours = 8.5
        )
        val staleVerdict = WellnessViewModel.computeReadinessVerdict(
            dayKey = today,
            checkIn = null,
            summary = emptySummary,
            workouts = emptyList(),
            biometrics = listOf(staleSleep),
            hcSnap = null
        )
        assertFalse(staleVerdict.hasSufficientData)
        assertNull(staleVerdict.score)

        // 3. Valid recent sleep (7.8h today) with fresh load unlocks GREEN LIGHT
        val recentSleep = BiometricLogEntity(dateKey = today, sleepHours = 7.8)
        val goodSleepVerdict = WellnessViewModel.computeReadinessVerdict(
            dayKey = today,
            checkIn = null,
            summary = TodayCrossTabSummary(hasNutritionTargets = true, waterMl = 2200, waterTargetMl = 2800),
            workouts = emptyList(),
            biometrics = listOf(recentSleep),
            hcSnap = null
        )
        assertTrue(goodSleepVerdict.hasSufficientData)
        assertNotNull(goodSleepVerdict.score)
        assertTrue((goodSleepVerdict.score ?: 0) >= 78)
        assertEquals("GREEN LIGHT", goodSleepVerdict.tierTag.resolve(context.resources))
        assertEquals("LIMITED DATA", goodSleepVerdict.displayTier.resolve(context.resources))
        assertFalse(goodSleepVerdict.verdictHeadline.resolve(context.resources).contains("PRs"))
        assertTrue(goodSleepVerdict.evidence.resolve(context.resources).contains("No check-in today"))

        // 4. Recent sleep (6.8h) with moderate 48h load sits below 78 -> TRAIN SMART (boundary check)
        val moderateWorkouts = listOf(
            WorkoutSessionWithSets(
                session = WorkoutSessionEntity(
                    id = 1,
                    title = "Upper",
                    dateKey = today,
                    startedAtEpochMs = System.currentTimeMillis(),
                    durationMinutes = 45
                ),
                sets = (1..12).map { idx ->
                    WorkoutSetEntity(
                        sessionId = 1,
                        exerciseName = "Bench Press",
                        muscleGroup = "Chest",
                        setOrder = idx,
                        weightKg = 80.0,
                        reps = 8,
                        completed = true
                    )
                }
            )
        )
        val moderateVerdict = WellnessViewModel.computeReadinessVerdict(
            dayKey = today,
            checkIn = null,
            summary = emptySummary,
            workouts = moderateWorkouts,
            biometrics = listOf(BiometricLogEntity(dateKey = today, sleepHours = 6.8)),
            hcSnap = null
        )
        assertTrue(moderateVerdict.hasSufficientData)
        assertTrue((moderateVerdict.score ?: 0) in 55..77)
        assertEquals("TRAIN SMART", moderateVerdict.tierTag.resolve(context.resources))

        // 5. Completing a morning check-in immediately unlocks an authoritative score
        val checkIn = ReadinessLogEntity(
            dateKey = today,
            sleepQuality = 5,
            energyLevel = 5,
            sorenessLevel = 1,
            stressLevel = 1,
            readinessScore = 94
        )
        val checkInVerdict = WellnessViewModel.computeReadinessVerdict(
            dayKey = today,
            checkIn = checkIn,
            summary = emptySummary,
            workouts = emptyList(),
            biometrics = emptyList(),
            hcSnap = null
        )
        assertTrue(checkInVerdict.hasSufficientData)
        assertTrue(checkInVerdict.hasManualCheckIn)
        assertEquals("GREEN LIGHT", checkInVerdict.tierTag.resolve(context.resources))
        assertTrue((checkInVerdict.score ?: 0) >= 85)

        val hydrated = emptySummary.copy(hasNutritionTargets = true, waterMl = 1700, waterTargetMl = 2000)
        val connected = HealthConnectSnapshot(todaySteps = 1000, lastNightSleepHours = 8.0, sleepDateKey = today)
        fun evaluate(date: String, hours: Double) = WellnessViewModel.computeReadinessVerdict(
            dayKey = today, checkIn = checkIn, summary = hydrated, workouts = moderateWorkouts,
            biometrics = listOf(BiometricLogEntity(dateKey = date, sleepHours = hours)), hcSnap = connected
        )
        val mismatch = evaluate(today, 4.0)
        assertTrue(mismatch.limitedEvidence)
        assertTrue(mismatch.evidence.resolve(context.resources).contains("disagree"))
        assertEquals("LIMITED DATA", mismatch.displayTier.resolve(context.resources))
        val yesterday = evaluate(CoreMetricDomain.shiftDateKey(today, -1), 4.0)
        assertTrue(yesterday.evidence.resolve(context.resources).contains("Health Connect"))
        assertFalse(yesterday.limitedEvidence)
        assertEquals(evaluate(today, 8.0).score, yesterday.score)
    }

    // =========================================================================
    // Issue #4 — Health Connect weight timestamp preservation in both directions
    // =========================================================================

    @Test
    fun issue04_healthConnectWeightPreservesTimestampsTimezonesMultiSameDayAndExportFilter() = runTest {
        val today = "2026-06-20"
        val fifteenDaysAgoInstant = Instant.parse("2026-06-05T14:30:00Z")
        val oldWeightMeasurement = HealthConnectWeightMeasurement(
            recordId = "hc-scale-001",
            weightKg = 81.2,
            measuredAtEpochMs = fifteenDaysAgoInstant.toEpochMilli(),
            zoneOffsetSeconds = 0,
            localDateKey = HealthConnectManager.deriveLocalDateKey(
                fifteenDaysAgoInstant.toEpochMilli(),
                zoneOffsetSeconds = 0
            ),
            sourcePackage = "com.withings.scale"
        )
        assertEquals("2026-06-05", oldWeightMeasurement.localDateKey)

        // Sync the same 15-day-old measurement on Day 1 and again on Day 2 -> ONE row on 2026-06-05, NEVER today!
        val wellnessVm = WellnessViewModel(
            repository = repo,
            stepSensorManager = StepSensorManager(context),
            healthConnectManager = HealthConnectManager(context),
            prefsRepo = prefsRepo
        )
        val snap = HealthConnectSnapshot(
            todaySteps = 6400,
            weightMeasurements = listOf(oldWeightMeasurement)
        )
        wellnessVm.applyHealthConnectSnapshot(today, snap)
        wellnessVm.applyHealthConnectSnapshot("2026-06-21", snap)

        val rowsAfterTwoSyncs = db.nutritionDao().getAllBiometricsOnce()
        assertEquals(1, rowsAfterTwoSyncs.size)
        assertEquals("2026-06-05", rowsAfterTwoSyncs.first().dateKey)
        assertEquals(fifteenDaysAgoInstant.toEpochMilli(), rowsAfterTwoSyncs.first().recordedAtEpochMs)
        assertEquals("HEALTH_CONNECT", rowsAfterTwoSyncs.first().sourceType)

        // Timezone offset boundary check: 2026-06-10T02:30:00Z is 2026-06-09 in UTC-8 and 2026-06-10 in UTC+9
        val boundaryInstant = Instant.parse("2026-06-10T02:30:00Z").toEpochMilli()
        assertEquals(
            "2026-06-09",
            HealthConnectManager.deriveLocalDateKey(boundaryInstant, ZoneOffset.ofHours(-8).totalSeconds)
        )
        assertEquals(
            "2026-06-10",
            HealthConnectManager.deriveLocalDateKey(boundaryInstant, ZoneOffset.ofHours(9).totalSeconds)
        )

        // Multiple distinct Health Connect weigh-ins on the same day + a manual weigh-in all coexist cleanly
        val morningMs = Instant.parse("2026-06-20T07:00:00Z").toEpochMilli()
        val eveningMs = Instant.parse("2026-06-20T20:00:00Z").toEpochMilli()
        repo.addBiometricLog(
            BiometricLogEntity(
                dateKey = today,
                weightKg = 80.5,
                recordedAtEpochMs = morningMs + 1000,
                sourceType = "MANUAL"
            )
        )
        repo.upsertHealthConnectWeight(
            HealthConnectWeightMeasurement("hc-am", 80.1, morningMs, 0, today)
        )
        repo.upsertHealthConnectWeight(
            HealthConnectWeightMeasurement("hc-pm", 80.9, eveningMs, 0, today)
        )
        val todayRows = db.nutritionDao().getBiometricsByDateOnce(today)
        assertEquals(3, todayRows.size)

        // Export selection:
        // - Must NEVER re-export HEALTH_CONNECT imported records
        // - Today-only export excludes older local manual weights (prevents stamping old weights as today!)
        val oldManualMs = Instant.parse("2026-06-01T08:15:00Z").toEpochMilli()
        repo.addBiometricLog(
            BiometricLogEntity(
                dateKey = "2026-06-01",
                weightKg = 82.0,
                recordedAtEpochMs = oldManualMs,
                sourceType = "MANUAL"
            )
        )
        val allBiometrics = db.nutritionDao().getAllBiometricsOnce()
        val todayExportable = HealthConnectManager.selectExportableLocalWeights(
            biometrics = allBiometrics,
            todayDateKey = today,
            includeHistory = false
        )
        assertEquals(1, todayExportable.size)
        assertEquals(today, todayExportable.first().dateKey)
        assertEquals("MANUAL", todayExportable.first().sourceType)

        val historyExportable = HealthConnectManager.selectExportableLocalWeights(
            biometrics = allBiometrics,
            todayDateKey = today,
            includeHistory = true
        )
        assertEquals(2, historyExportable.size)
        assertTrue(historyExportable.none { it.sourceType == "HEALTH_CONNECT" })

        // Verify WeightRecord export builder preserves original timestamp (not Instant.now())
        val exportRecord = HealthConnectManager.buildWeightExportRecord(
            weightKg = 82.0,
            measuredAtEpochMs = oldManualMs,
            clientRecordId = "coremetric_weight_hist_1",
            zoneId = ZoneId.of("UTC")
        )
        assertEquals(Instant.ofEpochMilli(oldManualMs), exportRecord.time)
        assertEquals(82.0, exportRecord.weight.inKilograms, 0.001)
    }

    // =========================================================================
    // Issue #5 — Separate ordinary HeartRateRecord from RestingHeartRateRecord
    // =========================================================================

    @Test
    fun issue05_restingHeartRateNeverReadsOrdinaryHeartRateAndHandlesMissingPermission() = runTest {
        val hcManager = HealthConnectManager(context)
        assertTrue(
            "READ_RESTING_HEART_RATE must be requested in requiredPermissions",
            HealthPermission.getReadPermission(RestingHeartRateRecord::class) in hcManager.requiredPermissions
        )

        val today = "2026-06-20"
        val morningRhrInstant = Instant.parse("2026-06-20T06:30:00Z")
        val workoutHrInstant = Instant.parse("2026-06-20T17:45:00Z")

        val rhrRecord = RestingHeartRateRecord(
            time = morningRhrInstant,
            zoneOffset = ZoneOffset.UTC,
            beatsPerMinute = 58L,
            metadata = Metadata.unknownRecordingMethod(
                clientRecordId = "rhr-morning-58"
            )
        )
        val workoutHrRecord = HeartRateRecord(
            startTime = workoutHrInstant.minusSeconds(60),
            startZoneOffset = ZoneOffset.UTC,
            endTime = workoutHrInstant,
            endZoneOffset = ZoneOffset.UTC,
            samples = listOf(
                HeartRateRecord.Sample(time = workoutHrInstant.minusSeconds(30), beatsPerMinute = 138L),
                HeartRateRecord.Sample(time = workoutHrInstant, beatsPerMinute = 145L)
            ),
            metadata = Metadata.unknownRecordingMethod(
                clientRecordId = "hr-workout-145"
            )
        )

        val mappedRhr = HealthConnectManager.mapRestingHeartRate(
            records = listOf(rhrRecord),
            fallbackZoneId = ZoneId.of("UTC")
        )
        val mappedGeneralHr = HealthConnectManager.mapLatestGeneralHeartRate(
            records = listOf(workoutHrRecord)
        )
        assertEquals(58, mappedRhr?.bpm)
        assertEquals(145, mappedGeneralHr?.bpm)

        val wellnessVm = WellnessViewModel(
            repository = repo,
            stepSensorManager = StepSensorManager(context),
            healthConnectManager = hcManager,
            prefsRepo = prefsRepo
        )

        // Scenario A: Both RestingHeartRateRecord (58 bpm) and exercise HeartRateRecord (145 bpm) exist
        // -> restingHrBpm MUST be 58, NEVER 145!
        wellnessVm.applyHealthConnectSnapshot(
            dayKey = today,
            snap = HealthConnectSnapshot(
                todaySteps = 9200,
                latestRestingHr = mappedRhr,
                restingHrPermissionGranted = true,
                latestGeneralHeartRate = mappedGeneralHr,
                lastNightSleepHours = 7.4
            )
        )
        val storedRhrValues = db.nutritionDao().getAllBiometricsOnce().mapNotNull { it.restingHrBpm }
        assertEquals(listOf(58), storedRhrValues)

        // Scenario B: Resting HR permission denied / absent while ordinary HR (145 bpm), steps, weight & sleep exist
        // -> restingHrBpm MUST remain absent/null while steps, weight, and sleep still sync cleanly!
        val isolatedDb = Room.inMemoryDatabaseBuilder(context, CoreMetricDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val isolatedRepo = CoreMetricRepository(isolatedDb, FakeOpenFoodFactsApi(), prefsRepo)
            val isolatedVm = WellnessViewModel(
                repository = isolatedRepo,
                stepSensorManager = StepSensorManager(context),
                healthConnectManager = hcManager,
                prefsRepo = prefsRepo
            )
            isolatedVm.applyHealthConnectSnapshot(
                dayKey = today,
                snap = HealthConnectSnapshot(
                    todaySteps = 8100,
                    weightMeasurements = listOf(
                        HealthConnectWeightMeasurement("w-1", 75.3, morningRhrInstant.toEpochMilli(), 0, today)
                    ),
                    latestRestingHr = null,
                    restingHrPermissionGranted = false,
                    latestGeneralHeartRate = HealthConnectHeartRateSample(145, workoutHrInstant.toEpochMilli()),
                    lastNightSleepHours = 7.2
                )
            )
            val isolatedBiometrics = isolatedDb.nutritionDao().getAllBiometricsOnce()
            assertTrue("Ordinary 145 bpm must never populate restingHrBpm", isolatedBiometrics.all { it.restingHrBpm == null })
            assertEquals(75.3, isolatedBiometrics.firstNotNullOf { it.weightKg }, 0.01)
            assertEquals(7.2, isolatedBiometrics.firstNotNullOf { it.sleepHours }, 0.01)
            assertEquals(8100, isolatedDb.wellnessDao().observeStepsForDate(today).first()?.steps)
        } finally {
            isolatedDb.close()
        }
    }

    // =========================================================================
    // Regression #1 — Failed backup restore never retains imported nutrition profile
    // =========================================================================

    @Test
    fun issue01_postCommitRestoreFailureRollsBackImportedNutritionProfileForGuestAndConfiguredUsers() = runTest {
        // Prepare an incoming backup that contains a configured nutrition profile (2950 kcal)
        val sourceDb = Room.inMemoryDatabaseBuilder(context, CoreMetricDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val incomingBackupJson = try {
            sourceDb.nutritionDao().upsertProfile(
                NutritionProfileEntity(
                    id = 1,
                    heightCm = 186.0,
                    weightKg = 88.0,
                    ageYears = 33,
                    sex = "MALE",
                    activityLevel = "ACTIVE",
                    goalType = "BULK",
                    calorieTarget = 2950,
                    proteinTargetG = 190,
                    carbsTargetG = 340,
                    fatTargetG = 90,
                    waterTargetMl = 3200
                )
            )
            BackupRestoreManager.exportFullBackupJson(sourceDb, context = null)
        } finally {
            sourceDb.close()
        }

        // Case A: Guest device (no nutrition_profile row) experiences a post-DB-commit failure during restore
        prefsRepo.skipOnboarding()
        assertNull(db.nutritionDao().getProfileOnce())

        try {
            BackupRestoreManager.restoreFullBackupJson(
                db = db,
                jsonString = incomingBackupJson,
                context = context,
                onBeforeRestoreCommitForTest = {
                    throw IllegalStateException("Simulated post-transaction preferences/photo failure")
                }
            )
            fail("Expected simulated post-commit failure to propagate")
        } catch (_: IllegalStateException) {
            // expected
        }
        assertNull(
            "Failed restore on guest device MUST roll back and not retain imported nutrition_profile",
            db.nutritionDao().getProfileOnce()
        )
        assertFalse(prefsRepo.preferencesFlow.first().hasConfiguredProfile)

        // Case B: Configured device (2050 kcal) experiences a post-DB-commit failure -> retains 2050, not 2950
        db.nutritionDao().upsertProfile(
            NutritionProfileEntity(id = 1, calorieTarget = 2050, proteinTargetG = 150)
        )
        try {
            BackupRestoreManager.restoreFullBackupJson(
                db = db,
                jsonString = incomingBackupJson,
                context = context,
                onBeforeRestoreCommitForTest = {
                    throw IllegalStateException("Simulated post-transaction failure")
                }
            )
            fail("Expected simulated post-commit failure to propagate")
        } catch (_: IllegalStateException) {
            // expected
        }
        assertEquals(2050, db.nutritionDao().getProfileOnce()?.calorieTarget)

        // Case C: Valid restore of a guest backup (no nutritionProfile) clears existing nutrition_profile
        val guestSourceDb = Room.inMemoryDatabaseBuilder(context, CoreMetricDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val guestBackupJson = try {
            guestSourceDb.nutritionDao().insertFoodLog(
                FoodLogEntity(
                    dateKey = "2026-06-20",
                    mealSlot = "LUNCH",
                    name = "Guest Salad",
                    servingGrams = 200.0,
                    calories = 320.0,
                    proteinG = 24.0,
                    carbsG = 20.0,
                    fatG = 14.0
                )
            )
            BackupRestoreManager.exportFullBackupJson(guestSourceDb, context = null)
        } finally {
            guestSourceDb.close()
        }
        BackupRestoreManager.restoreFullBackupJson(db, guestBackupJson, context = null)
        assertNull(
            "Restoring a guest backup without nutritionProfile must clear any prior nutrition_profile row",
            db.nutritionDao().getProfileOnce()
        )
    }

    // =========================================================================
    // Regression #2 — Guest backup exports zero fictional personal data
    // =========================================================================

    @Test
    fun issue02_guestBackupOmitsAllFictionalPersonalDefaultsAndClearsThemOnRestore() = runTest {
        // First configure a real profile, then skip onboarding as a guest
        prefsRepo.completeOnboarding(
            useImperial = false,
            avatarGender = AvatarGender.FEMALE,
            goalWeightKg = 64.0,
            primaryGoal = "LOSE_FAT",
            biometricSex = "FEMALE",
            biometricAgeYears = 31,
            biometricHeightCm = 168.0,
            biometricWeightKg = 68.0,
            biometricActivityLevel = "ACTIVE"
        )
        prefsRepo.skipOnboarding(themeMode = ThemeMode.DARK, dynamicColorEnabled = false)

        val guestBackupRaw = BackupRestoreManager.exportFullBackupJson(db, context)
        val root = JSONObject(guestBackupRaw)
        assertFalse("Guest backup must not contain nutritionProfile", root.has("nutritionProfile"))
        assertEquals("Guest backup must have 0 biometrics", 0, root.getJSONArray("biometrics").length())

        val userPrefs = root.getJSONObject("userPreferences")
        assertFalse(userPrefs.getBoolean("hasConfiguredProfile"))
        val forbiddenPersonalKeys = listOf(
            "primaryGoal",
            "biometricSex",
            "biometricAgeYears",
            "biometricHeightCm",
            "biometricWeightKg",
            "biometricActivityLevel",
            "goalWeightKg",
            "avatarGender"
        )
        forbiddenPersonalKeys.forEach { key ->
            assertFalse("Guest backup userPreferences must NOT export fictional '$key'", userPrefs.has(key))
        }

        // Restoring a guest backup over a configured device must clear prior personal preference keys
        prefsRepo.completeOnboarding(
            useImperial = false,
            avatarGender = AvatarGender.MALE,
            goalWeightKg = 78.0,
            primaryGoal = "BUILD_MUSCLE",
            biometricSex = "MALE",
            biometricAgeYears = 29,
            biometricHeightCm = 180.0,
            biometricWeightKg = 82.0,
            biometricActivityLevel = "MODERATE"
        )
        BackupRestoreManager.restoreFullBackupJson(
            db = db,
            jsonString = guestBackupRaw,
            context = context,
            allowEmptyBackup = true
        )
        val reExportedGuestPrefs = JSONObject(BackupRestoreManager.exportFullBackupJson(db, context))
            .getJSONObject("userPreferences")
        assertFalse(reExportedGuestPrefs.getBoolean("hasConfiguredProfile"))
        forbiddenPersonalKeys.forEach { key ->
            assertFalse("Re-exported guest backup must NOT leak '$key' from previous user", reExportedGuestPrefs.has(key))
        }

        // Configured onboarding still exports real personal data accurately
        prefsRepo.completeOnboarding(
            useImperial = false,
            avatarGender = AvatarGender.FEMALE,
            goalWeightKg = 62.0,
            primaryGoal = "LOSE_FAT",
            biometricSex = "FEMALE",
            biometricAgeYears = 30,
            biometricHeightCm = 167.0,
            biometricWeightKg = 66.5,
            biometricActivityLevel = "ACTIVE"
        )
        val configuredPrefs = JSONObject(BackupRestoreManager.exportFullBackupJson(db, context))
            .getJSONObject("userPreferences")
        assertTrue(configuredPrefs.getBoolean("hasConfiguredProfile"))
        assertEquals("LOSE_FAT", configuredPrefs.getString("primaryGoal"))
        assertEquals("FEMALE", configuredPrefs.getString("biometricSex"))
        assertEquals(30, configuredPrefs.getInt("biometricAgeYears"))
        assertEquals(167.0, configuredPrefs.getDouble("biometricHeightCm"), 0.01)
        assertEquals(66.5, configuredPrefs.getDouble("biometricWeightKg"), 0.01)
        assertEquals("ACTIVE", configuredPrefs.getString("biometricActivityLevel"))
        assertEquals(62.0, configuredPrefs.getDouble("goalWeightKg"), 0.01)
    }

    // =========================================================================
    // Regression #3 — Week-old sleep data never produces a green readiness score of 84
    // =========================================================================

    @Test
    fun issue03_weekOldSleepFromBiometricsOrHealthConnectNeverProducesGreenReadiness84() = runTest {
        // The diary and record offsets must share a zone. Just after 02:00 UTC a UTC
        // record from two hours ago can look like tomorrow on an American device.
        val zone = ZoneId.systemDefault()
        val nowInstant = Instant.parse("2026-06-15T02:05:00Z")
        val today = nowInstant.atZone(zone).toLocalDate().toString()
        val weekAgoInstant = nowInstant.atZone(zone).minusDays(7).toInstant()
        val weekAgoKey = CoreMetricDomain.shiftDateKey(today, -7)
        val emptySummary = TodayCrossTabSummary(hasNutritionTargets = false)

        // 1. Week-old HealthConnectSnapshot (syncedAtEpochMs = 7 days ago, 8.0h sleep) -> MUST NOT score 84 / GREEN LIGHT
        val weekOldHcSnap = HealthConnectSnapshot(
            todaySteps = 6000,
            lastNightSleepHours = 8.0,
            syncedAtEpochMs = weekAgoInstant.toEpochMilli()
        )
        val verdictFromWeekOldHc = WellnessViewModel.computeReadinessVerdict(
            dayKey = today,
            checkIn = null,
            summary = emptySummary,
            workouts = emptyList(),
            biometrics = emptyList(),
            hcSnap = weekOldHcSnap
        )
        assertFalse("Week-old HC sleep must not unlock readiness", verdictFromWeekOldHc.hasSufficientData)
        assertNull("Week-old HC sleep must not produce score 84", verdictFromWeekOldHc.score)
        assertEquals("CHECK-IN NEEDED", verdictFromWeekOldHc.tierTag.resolve(context.resources))
        assertNotEquals("GREEN LIGHT", verdictFromWeekOldHc.tierTag.resolve(context.resources))

        // 2. Week-old sleep via explicit sleepDateKey even with recent syncedAtEpochMs -> rejected
        val staleDateSnap = HealthConnectSnapshot(
            todaySteps = 6000,
            lastNightSleepHours = 8.2,
            sleepDateKey = weekAgoKey,
            syncedAtEpochMs = nowInstant.toEpochMilli()
        )
        val verdictFromStaleDateKey = WellnessViewModel.computeReadinessVerdict(
            dayKey = today,
            checkIn = null,
            summary = emptySummary,
            workouts = emptyList(),
            biometrics = emptyList(),
            hcSnap = staleDateSnap
        )
        assertFalse(verdictFromStaleDateKey.hasSufficientData)
        assertNull(verdictFromStaleDateKey.score)

        // 3. applyHealthConnectSnapshot with week-old snapshot must NOT stamp sleep onto today's dateKey
        val wellnessVm = WellnessViewModel(
            repository = repo,
            stepSensorManager = StepSensorManager(context),
            healthConnectManager = HealthConnectManager(context),
            prefsRepo = prefsRepo
        )
        wellnessVm.applyHealthConnectSnapshot(today, weekOldHcSnap)
        val storedSleepRows = db.nutritionDao().getAllBiometricsOnce().filter { it.sleepHours != null }
        assertTrue(
            "Week-old HC sleep must never be stamped onto today ($today)",
            storedSleepRows.none { it.dateKey == today }
        )
        assertTrue(
            "Week-old HC sleep should retain its original date ($weekAgoKey)",
            storedSleepRows.any { it.dateKey == weekAgoKey }
        )
        val verdictAfterApply = WellnessViewModel.computeReadinessVerdict(
            dayKey = today,
            checkIn = null,
            summary = emptySummary,
            workouts = emptyList(),
            biometrics = db.nutritionDao().getAllBiometricsOnce(),
            hcSnap = weekOldHcSnap
        )
        assertFalse(verdictAfterApply.hasSufficientData)
        assertNull(verdictAfterApply.score)

        // 4. HealthConnectManager.mapRecentSleep filters out week-old SleepSessionRecord
        val weekOldSleepRecord = SleepSessionRecord(
            startTime = weekAgoInstant.minus(Duration.ofHours(8)),
            startZoneOffset = ZoneOffset.UTC,
            endTime = weekAgoInstant,
            endZoneOffset = ZoneOffset.UTC,
            metadata = Metadata.unknownRecordingMethod(clientRecordId = "sleep-old-7d")
        )
        assertNull(
            "Week-old SleepSessionRecord must be rejected by mapRecentSleep",
            HealthConnectManager.mapRecentSleep(
                records = listOf(weekOldSleepRecord),
                now = nowInstant,
                fallbackZoneId = ZoneId.of("UTC")
            )
        )

        // 5. Last night's SleepSessionRecord maps accurately and unlocks readiness
        val lastNightEnd = nowInstant.minus(Duration.ofHours(2))
        val lastNightRecord = SleepSessionRecord(
            startTime = lastNightEnd.minus(Duration.ofHours(8)),
            startZoneOffset = zone.rules.getOffset(lastNightEnd.minus(Duration.ofHours(8))),
            endTime = lastNightEnd,
            endZoneOffset = zone.rules.getOffset(lastNightEnd),
            metadata = Metadata.unknownRecordingMethod(clientRecordId = "sleep-recent")
        )
        val mappedRecent = HealthConnectManager.mapRecentSleep(
            records = listOf(lastNightRecord),
            now = nowInstant,
            fallbackZoneId = zone
        )
        assertNotNull(mappedRecent)
        assertEquals(lastNightEnd.atZone(zone).toLocalDate().toString(), mappedRecent!!.localDateKey)
        assertEquals(8.0, mappedRecent.hours, 0.05)
        val freshHcSnap = HealthConnectSnapshot(
            todaySteps = 6000,
            lastNightSleepHours = mappedRecent.hours,
            sleepDateKey = mappedRecent.localDateKey,
            sleepEndedAtEpochMs = mappedRecent.endedAtEpochMs,
            syncedAtEpochMs = nowInstant.toEpochMilli()
        )
        val freshVerdict = WellnessViewModel.computeReadinessVerdict(
            dayKey = today,
            checkIn = null,
            summary = emptySummary,
            workouts = emptyList(),
            biometrics = emptyList(),
            hcSnap = freshHcSnap
        )
        assertTrue(freshVerdict.hasSufficientData)
        assertEquals(84, freshVerdict.score)
        assertEquals("GREEN LIGHT", freshVerdict.tierTag.resolve(context.resources))
    }

    // =========================================================================
    // Regression #7 — Guest Stats never displays an assumed 2,400 kcal target
    // =========================================================================

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun issue07_guestProgressStatsWithholdsAssumed2400KcalTargetUntilConfigured() = kotlinx.coroutines.runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        var activeVm: ProgressViewModel? = null
        try {
            prefsRepo.skipOnboarding()
            assertNull(db.nutritionDao().getProfileOnce())

            // Guest logs a meal so 7-Day Avg Intake is populated
            val today = CoreMetricDomain.todayDateKey()
            repo.addFoodLog(
                FoodLogEntity(
                    dateKey = today,
                    mealSlot = "LUNCH",
                    name = "Turkey Sandwich",
                    servingGrams = 220.0,
                    calories = 540.0,
                    proteinG = 38.0,
                    carbsG = 48.0,
                    fatG = 16.0
                )
            )

            val progressVm = ProgressViewModel(repo).also { activeVm = it }
            val guestState = kotlinx.coroutines.withTimeout(5_000L) {
                progressVm.uiState.first { it.avgDailyCalories == 540 }
            }
            assertFalse("Guest Stats must report hasNutritionTargets = false", guestState.hasNutritionTargets)
            assertNull("Guest Stats must NOT assume a 2400 kcal target", guestState.calorieTarget)

            val guestReport = progressVm.buildCoachPtReport(WeightUnit.KG)
            assertTrue(guestReport.contains("Active Target: Not configured"))
            assertFalse("Guest PT report must not fabricate 2400 kcal", guestReport.contains("2400 kcal"))

            // Once user configures real targets (e.g. 2150 kcal), Stats reflects the configured target
            repo.saveNutritionProfile(
                NutritionProfileEntity(
                    id = 1,
                    calorieTarget = 2150,
                    proteinTargetG = 160,
                    carbsTargetG = 230,
                    fatTargetG = 65,
                    waterTargetMl = 2700
                )
            )
            val configuredState = kotlinx.coroutines.withTimeout(5_000L) {
                progressVm.uiState.first { it.hasNutritionTargets && it.calorieTarget == 2150 }
            }
            assertTrue(configuredState.hasNutritionTargets)
            assertEquals(2150, configuredState.calorieTarget)

            val configuredReport = progressVm.buildCoachPtReport(WeightUnit.KG)
            assertTrue(configuredReport.contains("Active Target: 2150 kcal / 160g P"))
        } finally {
            activeVm?.viewModelScope?.cancel()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun issue7_guestAiCoachMealPlanBarcodeAdvisorAndMcpBridgeNeverAssumeDefaultTargets() = runTest {
        // Guest skips onboarding -> no NutritionProfileEntity row exists in Room
        prefsRepo.skipOnboarding()
        assertNull(db.nutritionDao().getProfileOnce())

        val today = CoreMetricDomain.todayDateKey()
        repo.addFoodLog(
            FoodLogEntity(
                dateKey = today,
                mealSlot = "LUNCH",
                name = "Turkey Sandwich",
                servingGrams = 220.0,
                calories = 540.0,
                proteinG = 38.0,
                carbsG = 48.0,
                fatG = 16.0
            )
        )
        repo.addHydration(today, 500)

        val capturedPayloads = mutableListOf<String>()
        var nextModelReply = "Logged 540 kcal today."
        val capturingHttpClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val buf = Buffer()
                req.body?.writeTo(buf)
                capturedPayloads.add(buf.readUtf8())
                val responseJson = JSONObject().put(
                    "candidates",
                    JSONArray().put(
                        JSONObject().put(
                            "content",
                            JSONObject().put(
                                "parts",
                                JSONArray().put(JSONObject().put("text", nextModelReply))
                            )
                        )
                    )
                ).toString()
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(responseJson.toResponseBody("application/json; charset=utf-8".toMediaType()))
                    .build()
            }
            .build()

        val providerClient = UnifiedAiProviderClient(httpClient = capturingHttpClient)
        val coordinator = AgentApprovalCoordinator(repo, prefsRepo)
        val orchestrator = AiCoachOrchestrator(
            context = context,
            repository = repo,
            providerClient = providerClient,
            externalMcpClient = ExternalMcpClient(),
            approvalCoordinator = coordinator
        )
        val prefs = prefsRepo.preferencesFlow.first()
        val aiProfile = AiProviderProfile(
            id = "test-gemini",
            name = "Test Gemini",
            providerType = AiProviderType.GEMINI,
            baseUrl = "https://generativelanguage.googleapis.com/v1beta",
            modelId = "gemini-2.5-flash",
            apiKey = "test-key"
        )
        val scannedProduct = ScannedFoodProduct(
            barcode = "0011223344556",
            name = "Greek Yogurt Cup",
            brand = "PureDairy",
            defaultServingG = 150.0,
            kcalPer100g = 90.0,
            proteinPer100g = 10.0,
            carbsPer100g = 6.0,
            fatPer100g = 2.5,
            measuredKcalPer100g = 90.0,
            measuredProteinPer100g = 10.0,
            measuredCarbsPer100g = 6.0,
            measuredFatPer100g = 2.5,
            hasSufficientRatingData = true,
            healthScore = 84,
            healthRating = "Excellent"
        )

        try {
            // 1) AI Coach live snapshot & chat turn must NOT fabricate 2400 kcal / 160g P / 260g C / 75g F / 2800 mL
            val guestSnapshot = orchestrator.buildLiveFitnessContext(prefs, AiContextOptions(includeTodaySummary = true))
            assertTrue("Guest snapshot must state targets are not configured", guestSnapshot.contains("Nutrition Targets: Not configured"))
            assertTrue("Guest snapshot must preserve logged intake", guestSnapshot.contains("Today Fuel Logged: 540 kcal | Protein 38g | Carbs 48g | Fat 16g"))
            assertTrue("Guest snapshot must preserve logged water", guestSnapshot.contains("Today Water Logged: 500 mL"))
            assertFalse("Guest snapshot must not contain 2400", guestSnapshot.contains("2400"))
            assertFalse("Guest snapshot must not contain 2,400", guestSnapshot.contains("2,400"))
            assertFalse("Guest snapshot must not contain 160g", guestSnapshot.contains("160g"))
            assertFalse("Guest snapshot must not contain 260g", guestSnapshot.contains("260g"))
            assertFalse("Guest snapshot must not contain 75g", guestSnapshot.contains("75g"))
            assertFalse("Guest snapshot must not contain 2800", guestSnapshot.contains("2800"))

            val coachRes = orchestrator.sendCoachTurn(
                profile = aiProfile,
                history = emptyList(),
                userMessage = "How am I doing on calories today?",
                prefs = prefs,
                contextOptions = AiContextOptions(includeTodaySummary = true),
                externalServers = emptyList()
            )
            assertTrue(coachRes.isSuccess)
            val coachPromptPayload = capturedPayloads.last()
            assertTrue(coachPromptPayload.contains("Nutrition Targets: Not configured"))
            assertFalse(coachPromptPayload.contains("2400"))
            assertFalse(coachPromptPayload.contains("2800"))

            // 2) Weekly deep review must also omit fabricated guest targets
            val reviewRes = orchestrator.generateWeeklyDeepReview(aiProfile, prefs, AiContextOptions(includeTodaySummary = true))
            assertTrue(reviewRes.isSuccess)
            val reviewPromptPayload = capturedPayloads.last()
            assertTrue(reviewPromptPayload.contains("Nutrition Targets: Not configured"))
            assertFalse(reviewPromptPayload.contains("2400"))
            assertFalse(reviewPromptPayload.contains("2800"))

            // 3) Tomorrow Meal Planner must NOT inject assumed 2400 kcal / 160g P targets for guests
            nextModelReply = """{"title":"Balanced Sample Day","summary":"Balanced meals without preset targets.","meals":[{"name":"Oat Bowl","servingGrams":280,"calories":420,"proteinG":25,"carbsG":55,"fatG":10,"fiberG":7,"sugarG":8,"sodiumMg":150,"mealSlot":"BREAKFAST"}],"groceryIngredients":["Oats"]}"""
            val guestMealPlanRes = orchestrator.generateTomorrowMealPlan(aiProfile, prefs, "Balanced", options = AiContextOptions(includeTodaySummary = true))
            assertTrue(guestMealPlanRes.isSuccess)
            val mealPlanPayload = capturedPayloads.last()
            assertTrue(mealPlanPayload.contains("Daily Targets: Not configured"))
            assertFalse("Guest meal plan prompt must not contain 2400", mealPlanPayload.contains("2400"))
            assertFalse("Guest meal plan prompt must not contain 160g", mealPlanPayload.contains("160g"))
            assertFalse("Guest meal plan prompt must not contain 260g", mealPlanPayload.contains("260g"))
            assertFalse("Guest meal plan prompt must not contain 75g", mealPlanPayload.contains("75g"))

            // 4) Barcode Advisor must NOT inject assumed remaining budget for guests (even if non-null numbers are passed)
            nextModelReply = "• Verdict: High-protein yogurt choice."
            val guestBarcodeRes = orchestrator.analyzeBarcodeProduct(
                options = AiContextOptions(includeTodaySummary = true),
                profile = aiProfile,
                product = scannedProduct,
                prefs = prefs,
                remainingCalories = 2400,
                remainingProteinG = 160
            )
            assertTrue(guestBarcodeRes.isSuccess)
            val guestBarcodePayload = capturedPayloads.last()
            assertTrue(guestBarcodePayload.contains("no personal daily calorie or protein targets are configured"))
            assertFalse("Guest barcode prompt must not contain 2400", guestBarcodePayload.contains("2400"))
            assertFalse("Guest barcode prompt must not contain 160g", guestBarcodePayload.contains("160g"))

            // 5) Local MCP / REST bridge summary & nutrition must expose null targets for guests
            val bridge = LocalMcpRestBridgeServer(repo, coordinator)
            bridge.applyConfig(LocalBridgeConfig(enabled = false, bearerToken = "test-bridge-token"))
            val summaryResp = bridge.dispatchHttpRequest(
                BridgeIncomingRequest(
                    method = "GET",
                    path = "/api/v1/summary/today",
                    headers = mapOf("authorization" to "Bearer test-bridge-token"),
                    body = ""
                )
            )
            val summaryJson = JSONObject(summaryResp.body)
            assertFalse(summaryJson.getBoolean("hasNutritionTargets"))
            assertTrue(summaryJson.isNull("calorieTarget"))
            assertTrue(summaryJson.isNull("proteinTargetG"))
            assertTrue(summaryJson.isNull("waterTargetMl"))

            val nutritionResp = bridge.dispatchHttpRequest(
                BridgeIncomingRequest(
                    method = "GET",
                    path = "/api/v1/nutrition",
                    headers = mapOf("authorization" to "Bearer test-bridge-token"),
                    body = ""
                )
            )
            val nutritionJson = JSONObject(nutritionResp.body)
            assertFalse(nutritionJson.getBoolean("hasNutritionTargets"))
            assertTrue(nutritionJson.isNull("targets"))
            bridge.shutdown()

            // 6) Once user configures real targets, AI Coach, Meal Planner, and Barcode Advisor all use them accurately
            repo.saveNutritionProfile(
                NutritionProfileEntity(
                    id = 1,
                    calorieTarget = 2150,
                    proteinTargetG = 155,
                    carbsTargetG = 230,
                    fatTargetG = 65,
                    waterTargetMl = 2700
                )
            )
            // Issues 44/45/48. Actual serialized provider body, with a transport that never goes online.
            val review = AiTransferReview()
            val reviewedClient = UnifiedAiProviderClient(httpClient = capturingHttpClient, transferReview = review)
            val reviewed = AiCoachOrchestrator(context = context, repository = repo,
                providerClient = reviewedClient, externalMcpClient = ExternalMcpClient(), approvalCoordinator = coordinator)
            val sensitivePrefs = prefs.copy(dietaryAlerts = setOf("test-allergy-591"), goalWeightKg = 77.7)
            val before = capturedPayloads.size
            // Room and the review producer use real background threads. A virtual
            // timeout can expire before either gets a chance to publish the preview.
            suspend fun nextPreview() = kotlinx.coroutines.withContext(Dispatchers.Default) {
                withTimeout(15_000L) { review.pending.filterNotNull().first() }
            }
            val cancelled = async { reviewed.generateWeeklyDeepReview(aiProfile, sensitivePrefs) }
            val draft = nextPreview()
            assertTrue(draft.data.destination.contains("generativelanguage.googleapis.com"))
            assertFalse(draft.data.destination.contains(aiProfile.apiKey))
            assertNotNull(draft.data.policyUrl)
            review.respond(draft, false)
            review.respond(draft, true)
            assertTrue(cancelled.await().isFailure)
            assertEquals(before, capturedPayloads.size)
            for (share in listOf(false, true, false)) {
                val options = AiContextOptions(includeTodaySummary = share, includeDietaryAlerts = share)
                val result = async { reviewed.generateWeeklyDeepReview(aiProfile, sensitivePrefs, options) }
                val preview = nextPreview()
                val visible = preview.data.instructions + preview.data.messages.joinToString { it.text }
                assertEquals(share, visible.contains("test-allergy-591"))
                assertEquals(share, visible.contains("2150"))
                assertFalse(visible.contains("Goal Weight:"))
                review.respond(draft, true)
                assertEquals(preview, review.pending.value)
                review.respond(preview, true)
                assertTrue(result.await().isSuccess)
                val body = JSONObject(capturedPayloads.last())
                assertTrue(visible.contains("Missing logs are unknown"))
                assertEquals(preview.data.instructions, body.getJSONObject("systemInstruction")
                    .getJSONArray("parts").getJSONObject(0).getString("text"))
                val sent = body.getJSONArray("contents")
                assertEquals(preview.data.messages.size, sent.length())
                preview.data.messages.forEachIndexed { idx, message ->
                    assertEquals(message.text, sent.getJSONObject(idx).getJSONArray("parts").getJSONObject(0).getString("text"))
                }
            }
            assertEquals(before + 3, capturedPayloads.size)
            assertNull(app.rynpace.github.data.ai.providerPolicy("models.example.test"))
            val configuredSnapshot = orchestrator.buildLiveFitnessContext(prefs, AiContextOptions(includeTodaySummary = true))
            assertTrue(configuredSnapshot.contains("Today Fuel: 540 / 2150 kcal | Protein 38/155g | Carbs 48/230g | Fat 16/65g"))
            assertTrue(configuredSnapshot.contains("Today Water: 500 / 2700 mL"))

            nextModelReply = """{"title":"Target-Matched Day","summary":"Matches 2150 kcal.","meals":[{"name":"Oat Bowl","servingGrams":280,"calories":420,"proteinG":25,"carbsG":55,"fatG":10,"fiberG":7,"sugarG":8,"sodiumMg":150,"mealSlot":"BREAKFAST"}],"groceryIngredients":["Oats"]}"""
            val configuredMealRes = orchestrator.generateTomorrowMealPlan(aiProfile, prefs, "High Protein", options = AiContextOptions(includeTodaySummary = true))
            assertTrue(configuredMealRes.isSuccess)
            assertTrue(capturedPayloads.last().contains("Daily Targets: 2150 kcal | Protein 155g | Carbs 230g | Fat 65g"))

            nextModelReply = "• Verdict: Fits remaining macros."
            val configuredBarcodeRes = orchestrator.analyzeBarcodeProduct(
                options = AiContextOptions(includeTodaySummary = true),
                profile = aiProfile,
                product = scannedProduct,
                prefs = prefs,
                remainingCalories = 1610,
                remainingProteinG = 117
            )
            assertTrue(configuredBarcodeRes.isSuccess)
            assertTrue(capturedPayloads.last().contains("1610 kcal, 117g protein"))
        } finally {
            coordinator.shutdown()
        }
    }
}
