package app.rynpace.github

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.aggregate.AggregationResult
import androidx.health.connect.client.aggregate.AggregationResultGroupedByDuration
import androidx.health.connect.client.aggregate.AggregationResultGroupedByPeriod
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.AggregateGroupByDurationRequest
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ChangesTokenRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.response.ChangesResponse
import androidx.health.connect.client.response.InsertRecordsResponse
import androidx.health.connect.client.response.ReadRecordResponse
import androidx.health.connect.client.response.ReadRecordsResponse
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.health.connect.client.units.Mass
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.rynpace.github.data.CardioModality
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.CoreMetricRepository
import app.rynpace.github.data.CsvExportHelper
import app.rynpace.github.data.CsvExportScope
import app.rynpace.github.data.FitnessMigrationImporter
import app.rynpace.github.data.UnifiedFitnessIntelligence
import app.rynpace.github.data.local.BiometricLogEntity
import app.rynpace.github.data.local.CardioSessionEntity
import app.rynpace.github.data.local.CoreMetricDatabase
import app.rynpace.github.data.local.FoodLogEntity
import app.rynpace.github.data.local.WorkoutSessionEntity
import app.rynpace.github.data.local.WorkoutSessionWithSets
import app.rynpace.github.data.local.WorkoutSetEntity
import app.rynpace.github.data.network.AdditiveRiskLevel
import app.rynpace.github.data.network.OpenFoodFactsNutriments
import app.rynpace.github.data.network.OpenFoodFactsProduct
import app.rynpace.github.data.network.ScannedFoodProduct
import app.rynpace.github.data.network.YukaHealthScorer
import app.rynpace.github.data.platform.HealthConnectManager
import app.rynpace.github.data.platform.StepSensorManager
import app.rynpace.github.data.preferences.DistanceUnit
import app.rynpace.github.data.preferences.UserPreferencesRepository
import app.rynpace.github.data.platform.HealthConnectRestingHrMeasurement
import app.rynpace.github.data.platform.HealthConnectWeightMeasurement
import app.rynpace.github.ui.nutrition.DietaryAlertEvaluator
import app.rynpace.github.ui.nutrition.DietaryWarningSeverity
import app.rynpace.github.ui.wellness.WellnessViewModel
import app.rynpace.github.ui.workout.IntervalTimerMath
import app.rynpace.github.ui.workout.IntervalTimerState
import app.rynpace.github.ui.workout.WorkoutClock
import app.rynpace.github.ui.workout.WorkoutViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import kotlin.reflect.KClass

/**
 * Comprehensive regression test suite for P1 Batch 2 issues:
 * - #95  Preserve tape measurements when refreshing a synced biometric row
 * - #128 Read all Health Connect pages and preserve cancellation and source semantics
 * - #105 Distinguish allergen declarations from free-from marketing claims
 * - #108 Correct organic label matching and nutrient unit conversion in scanned products
 * - #104 Reconcile sensor resets and multi-day gaps without misdating steps
 * - #98  Keep rest countdowns accurate and deliver completion after tab changes
 * - #99  Preserve interval and outdoor cardio sessions when UI leaves composition
 * - #102 Recognize Cycling and exclude incomplete sets from training analytics
 * - #114 Handle native combined CSV sections and reject nonfinite imported values
 * - #162 Validate Room upgrades from historical versions and remove table assumptions
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CoreMetricP1Batch2RegressionTest {

    private lateinit var context: Context
    private lateinit var db: CoreMetricDatabase
    private lateinit var prefsRepo: UserPreferencesRepository
    private lateinit var repository: CoreMetricRepository
    private val testDispatcher = UnconfinedTestDispatcher()

    private class FakeWorkoutClock(
        var wallMs: Long = 1_750_000_000_000L,
        var realtimeMs: Long = 100_000L
    ) : WorkoutClock {
        override fun wallTimeMs(): Long = wallMs
        override fun elapsedRealtimeMs(): Long = realtimeMs
        fun advanceSeconds(seconds: Long) {
            wallMs += seconds * 1_000L
            realtimeMs += seconds * 1_000L
        }
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("coremetric_step_sensor_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        db = Room.inMemoryDatabaseBuilder(context, CoreMetricDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        prefsRepo = UserPreferencesRepository(context)
        repository = CoreMetricRepository(
            database = db,
            openFoodFactsApi = FakeOpenFoodFactsApi(),
            prefsRepo = prefsRepo
        )
    }

    @After
    fun tearDown() {
        runBlocking {
            prefsRepo.setIntervalTimerCheckpointJson("")
            prefsRepo.setOutdoorCardioCheckpointJson("")
            prefsRepo.setActiveWorkoutDraftJson("")
        }
        db.close()
        Dispatchers.resetMain()
    }

    // =========================================================================
    // #95: Preserve tape measurements when refreshing a synced biometric row
    // =========================================================================

    @Test
    fun issue95_healthConnectSyncPreservesTapeMeasurementsAndCustomNotes() = runBlocking {
        val dateKey = "2026-06-15"
        // 1) Synced weight row with user-added tape measurements, body fat, and notes
        repository.addBiometricLog(
            BiometricLogEntity(
                dateKey = dateKey,
                weightKg = 78.2,
                bodyFatPct = 14.5,
                waistCm = 81.0,
                chestCm = 104.5,
                armsCm = 38.2,
                thighsCm = 59.0,
                shouldersCm = 122.0,
                restingHrBpm = 56,
                notes = "Morning fasted tape check",
                sourceType = "HEALTH_CONNECT",
                externalRecordId = "hc_weight:w-1"
            )
        )
        repository.upsertHealthConnectWeight(
            HealthConnectWeightMeasurement(
                recordId = "w-1",
                weightKg = 77.6,
                measuredAtEpochMs = 1_750_000_000_000L,
                zoneOffsetSeconds = 0,
                localDateKey = dateKey,
                sourcePackage = "com.garmin.android.apps.connectmobile"
            )
        )
        val afterWeight = db.nutritionDao().getBiometricByExternalRecordId("hc_weight:w-1")
        assertNotNull(afterWeight)
        assertEquals(77.6, afterWeight!!.weightKg!!, 0.001)
        assertEquals(14.5, afterWeight.bodyFatPct!!, 0.001)
        assertEquals(81.0, afterWeight.waistCm!!, 0.001)
        assertEquals(104.5, afterWeight.chestCm!!, 0.001)
        assertEquals(38.2, afterWeight.armsCm!!, 0.001)
        assertEquals(59.0, afterWeight.thighsCm!!, 0.001)
        assertEquals(122.0, afterWeight.shouldersCm!!, 0.001)
        assertEquals(56, afterWeight.restingHrBpm)
        assertEquals("Morning fasted tape check", afterWeight.notes)

        // 2) Synced resting HR row with user-added tape measurements and notes
        repository.addBiometricLog(
            BiometricLogEntity(
                dateKey = dateKey,
                restingHrBpm = 58,
                waistCm = 80.5,
                chestCm = 104.0,
                notes = "Post-deload morning HR",
                sourceType = "HEALTH_CONNECT",
                externalRecordId = "hc_rhr:rhr-1"
            )
        )
        repository.upsertHealthConnectRestingHr(
            HealthConnectRestingHrMeasurement(
                recordId = "rhr-1",
                bpm = 52,
                measuredAtEpochMs = 1_750_000_100_000L,
                zoneOffsetSeconds = 0,
                localDateKey = dateKey,
                sourcePackage = "com.garmin.android.apps.connectmobile"
            )
        )
        val afterHr = db.nutritionDao().getBiometricByExternalRecordId("hc_rhr:rhr-1")
        assertNotNull(afterHr)
        assertEquals(52, afterHr!!.restingHrBpm)
        assertEquals(80.5, afterHr.waistCm!!, 0.001)
        assertEquals(104.0, afterHr.chestCm!!, 0.001)
        assertEquals("Post-deload morning HR", afterHr.notes)

        // 3) Synced daily snapshot row (sleep/weight/HR) with user-added tape measurements and notes
        repository.addBiometricLog(
            BiometricLogEntity(
                dateKey = dateKey,
                weightKg = 78.0,
                bodyFatPct = 14.2,
                waistCm = 81.2,
                armsCm = 38.5,
                thighsCm = 59.4,
                shouldersCm = 122.5,
                sleepHours = 7.2,
                notes = "Custom tape + sleep note",
                sourceType = "HEALTH_CONNECT",
                externalRecordId = null
            )
        )
        repository.upsertHealthConnectBiometric(
            dateKey = dateKey,
            weightKg = 77.9,
            restingHrBpm = 51,
            sleepHours = 8.1
        )
        val afterCombined = db.nutritionDao().getBiometricsByDateOnce(dateKey)
            .firstOrNull { it.externalRecordId == null && it.sourceType == "HEALTH_CONNECT" }
        assertNotNull(afterCombined)
        assertEquals(77.9, afterCombined!!.weightKg!!, 0.001)
        assertEquals(51, afterCombined.restingHrBpm)
        assertEquals(8.1, afterCombined.sleepHours!!, 0.001)
        assertEquals(14.2, afterCombined.bodyFatPct!!, 0.001)
        assertEquals(81.2, afterCombined.waistCm!!, 0.001)
        assertEquals(38.5, afterCombined.armsCm!!, 0.001)
        assertEquals(59.4, afterCombined.thighsCm!!, 0.001)
        assertEquals(122.5, afterCombined.shouldersCm!!, 0.001)
        assertEquals("Custom tape + sleep note", afterCombined.notes)
    }

    // =========================================================================
    // #128: Health Connect pagination, deduplicated source semantics, cancellation
    // =========================================================================

    private class FakePermissionController(
        private var granted: Set<String>
    ) : PermissionController {
        override suspend fun getGrantedPermissions(): Set<String> = granted
        var ignoreRevocation = false
        override suspend fun revokeAllPermissions() {
            if (!ignoreRevocation) granted = emptySet()
        }
        fun connect(permissions: Set<String>) { granted = permissions }
    }

    private class FakeHealthConnectClient(
        private val grantedPermissions: Set<String> = ALL_READ_PERMS,
        private val pagedResponses: Map<KClass<out Record>, List<ReadRecordsResponse<out Record>>> = emptyMap(),
        private val aggregateStepsHandler: (AggregateRequest, Set<DataOrigin>) -> Long? = { _, _ -> null },
        private val recordFailureByType: Map<KClass<out Record>, Throwable> = emptyMap(),
        private val aggregateFailure: Throwable? = null
    ) : HealthConnectClient {
        override val permissionController: PermissionController = FakePermissionController(grantedPermissions)

        val aggregateRequests = mutableListOf<AggregateRequest>()
        val readPageTokens = mutableListOf<String?>()

        @Suppress("UNCHECKED_CAST")
        override suspend fun <T : Record> readRecords(request: ReadRecordsRequest<T>): ReadRecordsResponse<T> {
            readPageTokens += request.pageToken
            recordFailureByType[request.recordType]?.let { throw it }
            val pages = pagedResponses[request.recordType]
                ?: return ReadRecordsResponse(emptyList(), null)
            val pageIndex = request.pageToken?.toIntOrNull() ?: 0
            return pages.getOrElse(pageIndex) { ReadRecordsResponse(emptyList(), null) } as ReadRecordsResponse<T>
        }

        @Suppress("UNCHECKED_CAST")
        override suspend fun aggregate(request: AggregateRequest): AggregationResult {
            aggregateRequests += request
            aggregateFailure?.let { throw it }
            val originField = AggregateRequest::class.java.getDeclaredField("dataOriginFilter").apply {
                isAccessible = true
            }
            val origins = (originField.get(request) as? Set<DataOrigin>).orEmpty()
            val steps = aggregateStepsHandler(request, origins)
            val ctor = AggregationResult::class.java.getDeclaredConstructor(
                Map::class.java,
                Map::class.java,
                Set::class.java
            )
            ctor.isAccessible = true
            val longValues = if (steps != null) mapOf(StepsRecord.COUNT_TOTAL.metricKey to steps) else emptyMap()
            return ctor.newInstance(longValues, emptyMap<String, Double>(), emptySet<DataOrigin>())
        }

        override suspend fun insertRecords(records: List<Record>): InsertRecordsResponse =
            throw UnsupportedOperationException()

        override suspend fun updateRecords(records: List<Record>) =
            throw UnsupportedOperationException()

        override suspend fun deleteRecords(
            recordType: KClass<out Record>,
            recordIdsList: List<String>,
            clientRecordIdsList: List<String>
        ) = throw UnsupportedOperationException()

        override suspend fun deleteRecords(
            recordType: KClass<out Record>,
            timeRangeFilter: TimeRangeFilter
        ) = throw UnsupportedOperationException()

        override suspend fun <T : Record> readRecord(recordType: KClass<T>, recordId: String): ReadRecordResponse<T> =
            throw UnsupportedOperationException()

        override suspend fun aggregateGroupByDuration(request: AggregateGroupByDurationRequest): List<AggregationResultGroupedByDuration> =
            throw UnsupportedOperationException()

        override suspend fun aggregateGroupByPeriod(request: AggregateGroupByPeriodRequest): List<AggregationResultGroupedByPeriod> =
            throw UnsupportedOperationException()

        override suspend fun getChangesToken(request: ChangesTokenRequest): String =
            throw UnsupportedOperationException()

        override suspend fun getChanges(changesToken: String): ChangesResponse =
            throw UnsupportedOperationException()

        companion object {
            val ALL_READ_PERMS: Set<String> = setOf(
                HealthPermission.getReadPermission(StepsRecord::class),
                HealthPermission.getReadPermission(WeightRecord::class),
                HealthPermission.getReadPermission(RestingHeartRateRecord::class),
                HealthPermission.getReadPermission(HeartRateRecord::class),
                HealthPermission.getReadPermission(SleepSessionRecord::class)
            )
        }
    }

    private fun testMetadata(pkg: String, id: String = "rec-${pkg.hashCode()}-${System.nanoTime()}"): Metadata {
        val ctor = Metadata::class.java.declaredConstructors.firstOrNull { it.parameterTypes.size == 7 }
            ?: error("Unable to find 7-arg Metadata constructor")
        ctor.isAccessible = true
        return ctor.newInstance(
            Metadata.RECORDING_METHOD_AUTOMATICALLY_RECORDED,
            id,
            DataOrigin(pkg),
            Instant.now(),
            null,
            0L,
            null
        ) as Metadata
    }

    @Test
    fun issue49_deferredRevocationBlocksSyncUntilFreshProcess(): Unit = runBlocking {
        val client = FakeHealthConnectClient()
        val grants = client.permissionController as FakePermissionController
        grants.ignoreRevocation = true
        val manager = HealthConnectManager(context, clientOverride = client, revokesOnProcessExit = true)
        assertTrue(manager.getGrantedPermissions().isNotEmpty())
        manager.revokeAccess()
        manager.revokeAccess()
        assertTrue(manager.revocationPending.value)
        assertTrue(grants.getGrantedPermissions().isNotEmpty())
        assertTrue(manager.getGrantedPermissions().isEmpty())
        assertTrue(manager.readTodaySnapshot().isFailure)
        assertTrue(manager.writeStepsSample(50).isFailure)
        assertTrue(manager.writeWeightKg(70.0).isFailure)
        val quickRestart = HealthConnectManager(context, clientOverride = client, revokesOnProcessExit = true)
        assertTrue(quickRestart.readTodaySnapshot().isFailure)
        assertTrue(quickRestart.getGrantedPermissions().isEmpty())
        assertTrue(quickRestart.revocationPending.value)
        assertTrue(quickRestart.writeStepsSample(42).isFailure)
        assertTrue(quickRestart.writeWeightKg(65.0).isFailure)
        grants.connect(emptySet())
        val reloaded = HealthConnectManager(context, clientOverride = client, revokesOnProcessExit = true)
        assertTrue(reloaded.getGrantedPermissions().isEmpty())
        assertFalse(reloaded.revocationPending.value)
        grants.connect(FakeHealthConnectClient.ALL_READ_PERMS)
        assertEquals(FakeHealthConnectClient.ALL_READ_PERMS, reloaded.getGrantedPermissions())
    }

    @Test
    fun issue49_revokeRechecksActualGrantsAndOnlyRestoresOnReconnect(): Unit = runBlocking {
        val client = FakeHealthConnectClient()
        val grants = client.permissionController as FakePermissionController
        val manager = HealthConnectManager(context, clientOverride = client)
        assertTrue(manager.getGrantedPermissions().isNotEmpty())
        grants.ignoreRevocation = true
        val failed = runCatching { manager.revokeAccess() }
        assertTrue(failed.isFailure)
        assertTrue(manager.getGrantedPermissions().isNotEmpty())
        grants.ignoreRevocation = false
        manager.revokeAccess()
        val reloaded = HealthConnectManager(context, clientOverride = client)
        assertTrue(reloaded.getGrantedPermissions().isEmpty())
        grants.connect(FakeHealthConnectClient.ALL_READ_PERMS)
        assertEquals(FakeHealthConnectClient.ALL_READ_PERMS, reloaded.getGrantedPermissions())
    }

    @Test
    fun issue128_healthConnectReadsAllPagesDeduplicatesStepsAndPreservesCancellationAndErrors() = runBlocking {
        val now = Instant.now()
        val garminPkg = "com.garmin.android.apps.connectmobile"
        val weightPage1 = WeightRecord(
            time = now.minusSeconds(3600),
            zoneOffset = ZoneOffset.UTC,
            weight = Mass.kilograms(75.0),
            metadata = testMetadata(garminPkg)
        )
        val weightPage2 = WeightRecord(
            time = now.minusSeconds(60),
            zoneOffset = ZoneOffset.UTC,
            weight = Mass.kilograms(74.4),
            metadata = testMetadata(garminPkg)
        )
        val hrPage1 = RestingHeartRateRecord(
            time = now.minusSeconds(7200),
            zoneOffset = ZoneOffset.UTC,
            beatsPerMinute = 58L,
            metadata = testMetadata(garminPkg)
        )
        val hrPage2 = RestingHeartRateRecord(
            time = now.minusSeconds(120),
            zoneOffset = ZoneOffset.UTC,
            beatsPerMinute = 51L,
            metadata = testMetadata(garminPkg)
        )
        val sleepPage1 = SleepSessionRecord(
            startTime = now.minusSeconds(28800),
            startZoneOffset = ZoneOffset.UTC,
            endTime = now.minusSeconds(14400),
            endZoneOffset = ZoneOffset.UTC,
            metadata = testMetadata(garminPkg)
        )
        val sleepPage2 = SleepSessionRecord(
            startTime = now.minusSeconds(14400),
            startZoneOffset = ZoneOffset.UTC,
            endTime = now.minusSeconds(3600),
            endZoneOffset = ZoneOffset.UTC,
            metadata = testMetadata(garminPkg)
        )

        // Preferred source has NO matching step records -> falls back to deduplicated platform aggregate!
        val pagedClient = FakeHealthConnectClient(
            pagedResponses = mapOf(
                StepsRecord::class to listOf(ReadRecordsResponse(emptyList(), pageToken = null)),
                WeightRecord::class to listOf(
                    ReadRecordsResponse(listOf(weightPage1), pageToken = "1"),
                    ReadRecordsResponse(listOf(weightPage2), pageToken = null)
                ),
                RestingHeartRateRecord::class to listOf(
                    ReadRecordsResponse(listOf(hrPage1), pageToken = "1"),
                    ReadRecordsResponse(listOf(hrPage2), pageToken = null)
                ),
                SleepSessionRecord::class to listOf(
                    ReadRecordsResponse(listOf(sleepPage1), pageToken = "1"),
                    ReadRecordsResponse(listOf(sleepPage2), pageToken = null)
                )
            ),
            aggregateStepsHandler = { _, origins ->
                if (origins.isEmpty()) 8450L else 0L
            }
        )

        val hcManager = HealthConnectManager(context, clientOverride = pagedClient)
        val snapResult = hcManager.readTodaySnapshotWithClient(
            client = pagedClient,
            preferredPackageHint = garminPkg,
            now = now
        )
        assertTrue(snapResult.isSuccess)
        val snap = snapResult.getOrThrow()
        assertEquals(74.4, snap.latestWeightKg!!, 0.01)
        assertEquals(51, snap.latestRestingHr?.bpm)
        assertEquals(7.0, snap.lastNightSleepHours!!, 0.05) // 4h + 3h across both pages
        assertEquals(8450, snap.todaySteps)
        assertTrue(snap.usedStepFallback)
        assertEquals(1, pagedClient.aggregateRequests.size)
        assertTrue(pagedClient.readPageTokens.contains("1"))

        // When preferred source HAS step records, aggregates using dataOriginFilter (deduplicated, never raw sum)
        val garminStep = StepsRecord(
            startTime = now.minusSeconds(1800),
            startZoneOffset = ZoneOffset.UTC,
            endTime = now.minusSeconds(600),
            endZoneOffset = ZoneOffset.UTC,
            count = 5000L,
            metadata = testMetadata(garminPkg)
        )
        val preferredStepsClient = FakeHealthConnectClient(
            pagedResponses = mapOf(
                StepsRecord::class to listOf(ReadRecordsResponse(listOf(garminStep), pageToken = null))
            ),
            aggregateStepsHandler = { _, origins ->
                assertTrue("Preferred origin filter must be passed to aggregate()", origins.any { it.packageName == garminPkg })
                4321L
            }
        )
        val prefSnap = hcManager.readTodaySnapshotWithClient(preferredStepsClient, garminPkg, now).getOrThrow()
        assertEquals(4321, prefSnap.todaySteps)
        assertFalse(prefSnap.usedStepFallback)

        // SecurityException on all 5 metrics must return failure instead of empty success
        val deniedClient = FakeHealthConnectClient(
            recordFailureByType = mapOf(
                WeightRecord::class to SecurityException("Weight denied"),
                RestingHeartRateRecord::class to SecurityException("RHR denied"),
                HeartRateRecord::class to SecurityException("HR denied"),
                SleepSessionRecord::class to SecurityException("Sleep denied")
            ),
            aggregateFailure = SecurityException("Steps denied")
        )
        val deniedResult = hcManager.readTodaySnapshotWithClient(deniedClient, "", now)
        assertTrue(deniedResult.isFailure)

        // CancellationException must be rethrown, never swallowed
        val cancellingClient = FakeHealthConnectClient(
            aggregateFailure = CancellationException("User cancelled sync")
        )
        var cancellationPropagated = false
        try {
            hcManager.readTodaySnapshotWithClient(cancellingClient, "", now)
        } catch (_: CancellationException) {
            cancellationPropagated = true
        }
        assertTrue("CancellationException must propagate", cancellationPropagated)

        // Partial denial should report deniedMetrics distinctly while keeping other metrics
        val partialClient = FakeHealthConnectClient(
            pagedResponses = mapOf(
                WeightRecord::class to listOf(ReadRecordsResponse(listOf(weightPage2), pageToken = null))
            ),
            recordFailureByType = mapOf(
                SleepSessionRecord::class to SecurityException("Sleep permission revoked")
            ),
            aggregateStepsHandler = { _, _ -> 4200L }
        )
        val partialSnap = hcManager.readTodaySnapshotWithClient(partialClient, "", now).getOrThrow()
        assertEquals(4200, partialSnap.todaySteps)
        assertEquals(74.4, partialSnap.latestWeightKg!!, 0.01)
        assertTrue("Sleep" in partialSnap.deniedMetrics)
        assertTrue(partialSnap.hasMetricIssues)
    }

    // =========================================================================
    // #105: Distinguish allergen declarations from free-from marketing claims
    // =========================================================================

    @Test
    fun issue105_freeFromClaimsDoNotTriggerFalseAlertsWhileContradictionsTracesAndMissingDataDo() {
        val glutenFreeCrackers = ScannedFoodProduct(
            barcode = "111",
            name = "Gluten-Free Rice Crackers",
            brand = "CleanCrunch",
            defaultServingG = 30.0,
            kcalPer100g = 380.0,
            proteinPer100g = 7.0,
            carbsPer100g = 80.0,
            fatPer100g = 3.0,
            allergens = emptyList(),
            traces = emptyList(),
            labelsTags = listOf("en:gluten-free"),
            ingredientsText = "Brown rice flour, sea salt, gluten-free oats"
        )
        assertTrue(
            "Gluten-Free product with clean ingredients must not trigger gluten alert",
            DietaryAlertEvaluator.evaluate(glutenFreeCrackers, setOf("GLUTEN")).isEmpty()
        )

        val nonDairyNutFreeBar = glutenFreeCrackers.copy(
            barcode = "112",
            name = "Peanut-Free Non-Dairy Oat Bar",
            ingredientsText = "Oats, maple syrup, sunflower seed butter (free of peanuts, without milk)"
        )
        assertTrue(
            "Peanut-free & non-dairy claims must not trigger false alerts",
            DietaryAlertEvaluator.evaluate(nonDairyNutFreeBar, setOf("NUTS", "DAIRY")).isEmpty()
        )

        // Contradiction: claims Gluten-Free in name, but allergens/ingredients declare wheat!
        val contradictoryProduct = glutenFreeCrackers.copy(
            barcode = "113",
            allergens = listOf("Wheat"),
            ingredientsText = "Rice flour, wheat starch, salt"
        )
        val contradictionWarnings = DietaryAlertEvaluator.evaluate(contradictoryProduct, setOf("GLUTEN"))
        assertEquals(1, contradictionWarnings.size)
        assertEquals(DietaryWarningSeverity.CONFIRMED, contradictionWarnings.first().severity)
        assertTrue(contradictionWarnings.first().reason.contains("conflicts with free-from claim", ignoreCase = true))

        // Traces / precautionary statement -> MAY_CONTAIN (distinct from CONFIRMED)
        val tracesProduct = glutenFreeCrackers.copy(
            barcode = "114",
            traces = listOf("Peanuts"),
            ingredientsText = "Rice flour, salt. May contain traces of milk."
        )
        val traceWarnings = DietaryAlertEvaluator.evaluate(tracesProduct, setOf("NUTS", "DAIRY"))
        assertEquals(2, traceWarnings.size)
        assertTrue(traceWarnings.all { it.severity == DietaryWarningSeverity.MAY_CONTAIN })

        // Missing ingredients & allergens + missing sodium/sugar -> UNCERTAIN (never green safe!)
        val missingDataProduct = ScannedFoodProduct(
            barcode = "115",
            name = "Mystery Imported Snack",
            brand = "Unknown",
            defaultServingG = 50.0,
            kcalPer100g = 0.0,
            proteinPer100g = 0.0,
            carbsPer100g = 0.0,
            fatPer100g = 0.0,
            allergens = emptyList(),
            traces = emptyList(),
            ingredientsText = "",
            measuredKcalPer100g = null,
            measuredProteinPer100g = null,
            measuredCarbsPer100g = null,
            measuredFatPer100g = null,
            measuredFiberPer100g = null,
            measuredSugarPer100g = null,
            measuredSatFatPer100g = null,
            measuredSodiumMgPer100g = null,
            hasSufficientRatingData = false
        )
        val uncertainWarnings = DietaryAlertEvaluator.evaluate(
            missingDataProduct,
            setOf("GLUTEN", "NUTS", "LOW_SODIUM", "LOW_SUGAR")
        )
        assertEquals(4, uncertainWarnings.size)
        assertTrue(uncertainWarnings.all { it.severity == DietaryWarningSeverity.UNCERTAIN })
    }

    // =========================================================================
    // #108: Organic label matching, continuous unit conversion, additive subcodes
    // =========================================================================

    @Test
    fun issue108_organicLabelsUnitConversionsEnergyKjAndAdditiveSubcodesAreAccurate() {
        // Non-organic labels containing "bio" or "organic" substrings must NOT get organic credit
        assertFalse(YukaHealthScorer.isCertifiedOrganicLabels(listOf("en:biodegradable-packaging")))
        assertFalse(YukaHealthScorer.isCertifiedOrganicLabels(listOf("en:probiotic", "en:antibiotic-free", "en:bio-packaging")))

        // Official organic certifications MUST match
        assertTrue(YukaHealthScorer.isCertifiedOrganicLabels(listOf("en:organic")))
        assertTrue(YukaHealthScorer.isCertifiedOrganicLabels(listOf("en:eu-organic")))
        assertTrue(YukaHealthScorer.isCertifiedOrganicLabels(listOf("en:usda-organic")))
        assertTrue(YukaHealthScorer.isCertifiedOrganicLabels(listOf("fr:ab-agriculture-biologique")))
        assertTrue(YukaHealthScorer.isCertifiedOrganicLabels(listOf("de:de-bio-001")))

        // Continuous exact g -> mg and g -> µg conversion (monotonic, no cliff jumps)
        val lowWarnings = mutableListOf<String>()
        val highWarnings = mutableListOf<String>()
        assertEquals(120.0, YukaHealthScorer.convertGramsToMilligrams(0.12, 3_000.0, "Calcium", lowWarnings), 0.001)
        assertTrue(lowWarnings.isEmpty())
        val cappedCalcium = YukaHealthScorer.convertGramsToMilligrams(5.2, 3_000.0, "Calcium", highWarnings)
        assertEquals(3_000.0, cappedCalcium, 0.001)
        assertTrue("Implausible calcium must record data quality warning", highWarnings.isNotEmpty())

        val mcgWarnings = mutableListOf<String>()
        assertEquals(10.0, YukaHealthScorer.convertGramsToMicrograms(0.00001, 200.0, "Vitamin D", mcgWarnings), 0.001)
        assertEquals(150.0, YukaHealthScorer.convertGramsToMicrograms(0.00015, 200.0, "Vitamin D", mcgWarnings), 0.001)
        assertTrue(mcgWarnings.isEmpty())
        val cliffWarnings = mutableListOf<String>()
        assertEquals(200.0, YukaHealthScorer.convertGramsToMicrograms(0.02, 200.0, "Vitamin D", cliffWarnings), 0.001)
        assertTrue(cliffWarnings.isNotEmpty())

        // Energy kJ -> kcal conversion without double-converting explicit kcal
        val kjOnlyProduct = OpenFoodFactsProduct(
            code = "9001",
            productNameEn = "Probiotic Drink",
            labelsTags = listOf("en:probiotic", "en:biodegradable-packaging"),
            additivesTags = listOf("en:e150a", "en:e150d", "en:e322i", "en:e450ix", "en:e322z"),
            tracesTags = listOf("en:peanuts"),
            nutriments = OpenFoodFactsNutriments(
                energyKj100g = 836.8,
                proteins100g = 3.5,
                carbohydrates100g = 12.0,
                fat100g = 1.5,
                sugars100g = 8.0,
                sodium100g = 0.05
            )
        )
        val mapped = YukaHealthScorer.mapProduct(kjOnlyProduct)
        assertFalse(mapped.isOrganic)
        assertEquals(200.0, mapped.kcalPer100g, 0.2)
        assertEquals(listOf("Peanuts"), mapped.traces)

        // Explicit kcal takes precedence over kJ (no double conversion)
        val bothUnits = OpenFoodFactsNutriments(energyKcal100g = 250.0, energyKj100g = 1046.0)
        assertEquals(250.0, YukaHealthScorer.convertEnergyToKcal(bothUnits)!!, 0.01)

        // Additive subcodes preserved & conservatively scored
        val byCode = mapped.additives.associateBy { it.code }
        assertEquals(AdditiveRiskLevel.RISK_FREE, byCode["E150A"]?.risk)
        assertEquals(AdditiveRiskLevel.MODERATE, byCode["E150D"]?.risk)
        assertEquals(AdditiveRiskLevel.RISK_FREE, byCode["E322I"]?.risk)
        assertEquals(AdditiveRiskLevel.MODERATE, byCode["E450IX"]?.risk)
        assertEquals(AdditiveRiskLevel.LIMITED, byCode["E322Z"]?.risk)
    }

    // =========================================================================
    // #104: Reconcile sensor resets and multi-day gaps without misdating steps
    // =========================================================================

    @Test
    fun issue104_stepSensorReconcilesMidDayRebootsAndMultiDayGapsWithoutMisdating() = runBlocking {
        val sensorManager = StepSensorManager(context)

        // Day 1 initial anchor: cumulative 10,000 -> daily 0
        assertEquals(0, sensorManager.recordCumulativeReading("2026-06-10", 10_000))
        // Walk 3,500 steps on Day 1 -> cumulative 13,500 -> daily 3,500
        assertEquals(3_500, sensorManager.recordCumulativeReading("2026-06-10", 13_500))

        // Mid-day reboot! Sensor resets to 0 and user walks 1,200 more steps -> cumulative 1,200
        val afterReboot1 = sensorManager.recordCumulativeReadingDetailed("2026-06-10", 1_200)
        assertTrue(afterReboot1.resetDetected)
        assertEquals(4_700, afterReboot1.dailySteps) // 3,500 banked + 1,200 post-reboot!

        // Walk 800 more steps -> cumulative 2,000 -> daily 5,500
        assertEquals(5_500, sensorManager.recordCumulativeReading("2026-06-10", 2_000))

        // Second mid-day reboot where new cumulative (500) is STILL >= baseline (0) but < lastSeen (2,000)!
        val afterReboot2 = sensorManager.recordCumulativeReadingDetailed("2026-06-10", 500)
        assertTrue(afterReboot2.resetDetected)
        assertEquals(6_000, afterReboot2.dailySteps) // 3,500 + 2,000 banked + 500 post-reboot!

        // Consecutive next day (gapDays == 1) without reboot: cumulative 1,400 (900 morning steps)
        val nextDay = sensorManager.recordCumulativeReadingDetailed("2026-06-11", 1_400)
        assertFalse(nextDay.reanchoredAfterGap)
        assertEquals(1, nextDay.gapDays)
        assertEquals(900, nextDay.dailySteps)

        // Multi-day gap (4 days later: 2026-06-15, cumulative jumped to 31,400 across missed days)
        val afterGap = sensorManager.recordCumulativeReadingDetailed("2026-06-15", 31_400)
        assertTrue(afterGap.reanchoredAfterGap)
        assertEquals(4, afterGap.gapDays)
        assertEquals(0, afterGap.dailySteps) // Must NOT dump 30,000 missed-day steps onto today!

        // Walking 750 new steps on 2026-06-15 counts accurately from new anchor
        assertEquals(750, sensorManager.recordCumulativeReading("2026-06-15", 32_150))

        // WellnessViewModel reconciliation never clobbers a higher Room / Health Connect step count
        val wellnessVm = WellnessViewModel(
            repository = repository,
            prefsRepo = prefsRepo,
            stepSensorManager = sensorManager,
            healthConnectManager = HealthConnectManager(context)
        )
        repository.updateDailySteps("2026-06-15", steps = 9_200)
        val reconciledLower = wellnessVm.reconcileHardwareSteps("2026-06-15", hardwareSteps = 750)
        assertEquals(9_200, reconciledLower)
        assertEquals(9_200, repository.observeStepsForDate("2026-06-15").first().steps)

        val reconciledHigher = wellnessVm.reconcileHardwareSteps("2026-06-15", hardwareSteps = 9_800)
        assertEquals(9_800, reconciledHigher)
        assertEquals(9_800, repository.observeStepsForDate("2026-06-15").first().steps)
    }

    // =========================================================================
    // #98: Monotonic rest countdowns & single-delivery completion across tabs
    // =========================================================================

    @Test
    fun issue98_restTimerUsesMonotonicClockAndDeliversCompletionExactlyOnceAfterTabSwitch() = runBlocking {
        val clock = FakeWorkoutClock(wallMs = 1_750_000_000_000L, realtimeMs = 50_000L)
        val vm = WorkoutViewModel(
            repository = repository,
            prefsRepo = prefsRepo,
            clock = clock,
            draftDebounceMs = 0L
        )

        // Start 60s rest timer for Bench Press
        vm.startRestTimer(seconds = 60, exerciseLabel = "Bench Press")
        assertEquals(60, vm.restTimer.value.secondsLeft)
        assertTrue(vm.restTimer.value.isRunning)

        // Simulate app/UI suspension where monotonic clock jumps forward 35s without coroutine ticks
        clock.advanceSeconds(35)
        assertTrue(vm.syncRestTimerNow())
        assertEquals(25, vm.restTimer.value.secondsLeft)

        // Pause for 40 seconds of elapsed realtime -> remaining time must stay frozen at 25s
        vm.togglePauseRestTimer()
        assertTrue(vm.restTimer.value.isPaused)
        clock.advanceSeconds(40)
        vm.syncRestTimerNow()
        assertEquals(25, vm.restTimer.value.secondsLeft)

        // Resume and add +15s -> 40s left
        vm.togglePauseRestTimer()
        vm.adjustRestTimer(+15)
        assertEquals(40, vm.restTimer.value.secondsLeft)

        // Advance clock past expiry while NO collector is attached (simulating tab unmount)
        clock.advanceSeconds(45)
        assertFalse(vm.syncRestTimerNow())
        assertFalse(vm.restTimer.value.isActive)

        assertTrue(vm.restTimer.value.completed)
        assertEquals("Bench Press", vm.restTimer.value.exerciseLabel)
        // Attaching collector AFTER expiry still receives the single buffered completion event
        val delivered = vm.restCompletedEvents.first()
        assertEquals("Bench Press", delivered)

        // Calling sync again must NOT emit a duplicate completion event
        assertFalse(vm.syncRestTimerNow())
        val duplicate = withTimeoutOrNull(100L) { vm.restCompletedEvents.first() }
        assertNull(duplicate)

        vm.acknowledgeRest()
        assertFalse(vm.restTimer.value.completed)
        // Explicit cancellation via stopRestTimer must NOT fire completion
        vm.startRestTimer(seconds = 30, exerciseLabel = "Squat")
        vm.stopRestTimer()
        assertFalse(vm.restTimer.value.completed)
        val cancelledDelivery = withTimeoutOrNull(100L) { vm.restCompletedEvents.first() }
        assertNull(cancelledDelivery)
    }

    // =========================================================================
    // #99: Preserve interval and outdoor cardio sessions across composition/restart
    // =========================================================================

    @Test
    fun issue99_intervalAndOutdoorCardioSessionsPersistAcrossUiUnmountAndViewModelRestart() = runBlocking {
        val clock = FakeWorkoutClock(wallMs = 1_750_000_000_000L, realtimeMs = 10_000L)
        val vm1 = WorkoutViewModel(
            repository = repository,
            prefsRepo = prefsRepo,
            clock = clock,
            draftDebounceMs = 0L
        )

        // Start Outdoor Run, advance 180s, record a 1km split, advance another 60s (240s elapsed)
        vm1.selectOutdoorCardioActivity("Outdoor Run")
        vm1.toggleOutdoorCardioTimer()
        clock.advanceSeconds(180)
        vm1.recordOutdoorCardioSplit(1.0)
        clock.advanceSeconds(60)
        assertTrue(vm1.syncOutdoorCardioNow())
        val outdoorMid = vm1.outdoorCardio.value
        assertEquals(240, outdoorMid.elapsedSeconds)
        assertEquals(1.0, outdoorMid.distanceKm, 0.001)
        assertEquals(1, outdoorMid.splits.size)

        // Start Tabata 20/10 x 4 rounds and advance 25s -> crosses work(20s) into Rest round 1 with 5s left
        // (Outdoor Run also advances +25s -> 265s total when synced at flush)
        vm1.selectIntervalPreset("Tabata", workSec = 20, restSec = 10, totalRounds = 4)
        vm1.toggleIntervalTimer()
        clock.advanceSeconds(25)
        assertTrue(vm1.syncIntervalTimerNow())
        val intervalMid = vm1.intervalTimer.value
        assertFalse("Should now be in REST phase", intervalMid.isWorkPhase)
        assertEquals(1, intervalMid.currentRound)
        assertEquals(5, intervalMid.secondsRemaining)
        assertEquals(25, intervalMid.elapsedTotalSeconds)

        // Flush checkpoints (e.g. ON_STOP / process kill)
        vm1.flushDraftNow()

        // Simulate 10 seconds passing before new ViewModel instance starts (process recreation)
        clock.advanceSeconds(10)
        val vm2 = WorkoutViewModel(
            repository = repository,
            prefsRepo = prefsRepo,
            clock = clock,
            draftDebounceMs = 0L
        )
        // Wait for async DataStore checkpoint hydration in vm2.init
        val deadlineMs = System.currentTimeMillis() + 2_000L
        while ((!vm2.intervalTimer.value.isRunning || !vm2.outdoorCardio.value.isRunning) &&
            System.currentTimeMillis() < deadlineMs
        ) {
            kotlinx.coroutines.delay(15L)
        }
        // Restored interval timer advanced +10s past 5s rest -> now round 2 WORK with 15s left, 35s elapsed!
        val restoredInterval = vm2.intervalTimer.value
        assertTrue(restoredInterval.isRunning)
        assertTrue(restoredInterval.isWorkPhase)
        assertEquals(2, restoredInterval.currentRound)
        assertEquals(15, restoredInterval.secondsRemaining)
        assertEquals(35, restoredInterval.elapsedTotalSeconds)

        // Restored outdoor cardio advanced +25s + 10s -> 275s elapsed, 1.0 km, 1 split intact!
        val restoredOutdoor = vm2.outdoorCardio.value
        assertTrue(restoredOutdoor.isRunning)
        assertEquals("Outdoor Run", restoredOutdoor.selectedActivity)
        assertEquals(275, restoredOutdoor.elapsedSeconds)
        assertEquals(1.0, restoredOutdoor.distanceKm, 0.001)
        assertEquals(1, restoredOutdoor.splits.size)

        // Saving outdoor cardio logs it and resets + clears checkpoint
        vm2.saveOutdoorCardioSessionAndReset(DistanceUnit.KM)
        assertEquals(0, vm2.outdoorCardio.value.elapsedSeconds)
        assertTrue(vm2.outdoorCardio.value.splits.isEmpty())
        val savedCardio = withTimeoutOrNull(2_000L) {
            repository.observeCardioSessions().first { it.isNotEmpty() }
        }
        assertNotNull("Saved outdoor cardio session should persist in Room", savedCardio)
        assertEquals(1, savedCardio!!.size)

        // Pure IntervalTimerMath completion check
        val finishing = IntervalTimerMath.advance(
            IntervalTimerState(modeLabel = "Tabata", workSec = 20, restSec = 0, totalRounds = 1, isRunning = true, secondsRemaining = 5),
            deltaWholeSeconds = 5
        )
        assertTrue(finishing.completedNow)
        assertTrue(finishing.state.isFinished)
        assertFalse(finishing.state.isRunning)
    }

    // =========================================================================
    // #102: Recognize Cycling & exclude incomplete/warmup sets from analytics
    // =========================================================================

    @Test
    fun issue102_cyclingNormalizedConsistentlyAndIncompleteOrWarmupSetsExcludedFromAnalytics() = runBlocking {
        assertEquals(CardioModality.CYCLING, UnifiedFitnessIntelligence.normalizeCardioModality("Cycling"))
        assertEquals(CardioModality.CYCLING, UnifiedFitnessIntelligence.normalizeCardioModality("Cycle"))
        assertEquals(CardioModality.CYCLING, UnifiedFitnessIntelligence.normalizeCardioModality("Indoor Bike"))
        assertEquals(CardioModality.CYCLING, UnifiedFitnessIntelligence.normalizeCardioModality("Spin Class"))
        assertEquals(CardioModality.OTHER, UnifiedFitnessIntelligence.normalizeCardioModality("Mobility"))

        val cyclingKcal = CoreMetricDomain.estimateCardioCalories("Cycling", 45, bodyWeightKg = 75.0)
        val bikeKcal = CoreMetricDomain.estimateCardioCalories("Bike", 45, bodyWeightKg = 75.0)
        val otherKcal = CoreMetricDomain.estimateCardioCalories("Mobility", 45, bodyWeightKg = 75.0)
        assertEquals(cyclingKcal, bikeKcal)
        assertNotEquals(cyclingKcal, otherKcal)

        val today = CoreMetricDomain.todayDateKey()
        val cyclingSession = CardioSessionEntity(
            id = 1,
            dateKey = today,
            activityType = "Cycling",
            durationMinutes = 40,
            distanceKm = 15.0,
            caloriesBurned = cyclingKcal,
            avgHeartRateBpm = 145
        )
        val bikeSession = cyclingSession.copy(activityType = "Bike")
        val otherSession = cyclingSession.copy(activityType = "Mobility")

        val reportCycling = UnifiedFitnessIntelligence.computeHybridLoadReport(emptyList(), listOf(cyclingSession))
        val reportBike = UnifiedFitnessIntelligence.computeHybridLoadReport(emptyList(), listOf(bikeSession))
        val reportOther = UnifiedFitnessIntelligence.computeHybridLoadReport(emptyList(), listOf(otherSession))
        assertEquals(reportCycling.cardio7dLoad, reportBike.cardio7dLoad, 0.001)
        assertTrue(
            "Cycling load (${reportCycling.cardio7dLoad}) should exceed generic fallback (${reportOther.cardio7dLoad})",
            reportCycling.cardio7dLoad > reportOther.cardio7dLoad
        )

        // Baseline prior workout with 100x5 Bench Press
        val baselineOutcome = repository.saveWorkout(
            title = "Baseline Chest",
            notes = "",
            durationMinutes = 30,
            sets = listOf(
                WorkoutSetEntity(sessionId = 0, exerciseName = "Bench Press", muscleGroup = "Chest", setOrder = 1, weightKg = 100.0, reps = 5, completed = true, setType = "NORMAL")
            ),
            dateKey = CoreMetricDomain.shiftDateKey(today, -3)
        )
        assertTrue(baselineOutcome.newPrExercises.isEmpty())

        val mixedSets = listOf(
            WorkoutSetEntity(sessionId = 1, exerciseName = "Bench Press", muscleGroup = "Chest", setOrder = 1, weightKg = 60.0, reps = 10, completed = true, setType = "WARMUP"),
            WorkoutSetEntity(sessionId = 1, exerciseName = "Bench Press", muscleGroup = "Chest", setOrder = 2, weightKg = 200.0, reps = 5, completed = false, setType = "NORMAL"),
            WorkoutSetEntity(sessionId = 1, exerciseName = "Bench Press", muscleGroup = "Chest", setOrder = 3, weightKg = 95.0, reps = 5, completed = true, setType = "NORMAL")
        )
        val unfinishedWorkout = WorkoutSessionWithSets(
            session = WorkoutSessionEntity(
                id = 1,
                title = "Chest",
                dateKey = today,
                startedAtEpochMs = System.currentTimeMillis(),
                durationMinutes = 45,
                totalVolumeKg = 0.0
            ),
            sets = mixedSets.take(2)
        )
        val reportNoWorking = UnifiedFitnessIntelligence.computeHybridLoadReport(listOf(unfinishedWorkout), emptyList())
        assertEquals(0.0, reportNoWorking.strength7dLoad, 0.001)

        // Save workout via repository: incomplete 200x5 must NOT trigger a PR over 100x5, and only 95x5 = 475 kg counts!
        val saveOutcome = repository.saveWorkout(
            title = "Chest Day",
            notes = "",
            durationMinutes = 45,
            sets = mixedSets,
            dateKey = today
        )
        assertTrue("Incomplete 200kg set must NOT produce a Bench Press PR", saveOutcome.newPrExercises.isEmpty())
        val savedSession = db.workoutDao().observeSessionsWithSets().first().first { it.session.id == saveOutcome.sessionId }
        assertEquals(475.0, savedSession.session.totalVolumeKg, 0.01)
    }

    // =========================================================================
    // #114: Native combined CSV sections & nonfinite numeric rejection
    // =========================================================================

    @Test
    fun issue114_nativeCombinedCsvIsolatesSectionsAndRejectsNonfiniteValues() = runBlocking {
        val combinedCsv = CsvExportHelper.buildCsvContent(
            scope = CsvExportScope.COMBINED,
            workouts = listOf(
                WorkoutSessionWithSets(
                    session = WorkoutSessionEntity(
                        id = 1,
                        title = "Upper A",
                        dateKey = "2026-06-10",
                        startedAtEpochMs = System.currentTimeMillis(),
                        durationMinutes = 50,
                        totalVolumeKg = 1000.0
                    ),
                    sets = listOf(
                        WorkoutSetEntity(sessionId = 1, exerciseName = "Bench Press", muscleGroup = "Chest", setOrder = 1, weightKg = 100.0, reps = 10, rpe = 8.0, completed = true)
                    )
                )
            ),
            foodLogs = listOf(
                FoodLogEntity(
                    id = 1,
                    dateKey = "2026-06-10",
                    mealSlot = "LUNCH",
                    name = "Chicken Rice Bowl",
                    servingGrams = 350.0,
                    calories = 620.0,
                    proteinG = 48.0,
                    carbsG = 68.0,
                    fatG = 14.0
                )
            ),
            biometrics = listOf(BiometricLogEntity(dateKey = "2026-06-10", weightKg = 76.5)),
            cardioSessions = emptyList()
        )

        // Workout import reads ONLY the Strength Workouts section and reports skipped sections
        val workoutRes = FitnessMigrationImporter.importWorkoutsCsv(repository, combinedCsv)
        assertTrue("Expected workout import success, got: ${workoutRes.exceptionOrNull()}", workoutRes.isSuccess)
        val wSummary = workoutRes.getOrThrow()
        assertEquals(1, wSummary.sessionsOrDaysImported)
        assertEquals(1, wSummary.rowsImported)
        assertTrue(wSummary.skippedSections.any { it.contains("Nutrition", ignoreCase = true) })
        assertTrue(wSummary.skippedSections.any { it.contains("Biometrics", ignoreCase = true) })

        // Nutrition import reads ONLY the Nutrition Logs section and reports skipped sections
        val nutritionRes = FitnessMigrationImporter.importNutritionCsv(repository, combinedCsv)
        assertTrue("Expected nutrition import success, got: ${nutritionRes.exceptionOrNull()}", nutritionRes.isSuccess)
        val nSummary = nutritionRes.getOrThrow()
        assertEquals(1, nSummary.rowsImported)
        assertTrue(nSummary.skippedSections.any { it.contains("Workout", ignoreCase = true) })

        // Bannered CSV missing the requested section fails cleanly
        val nutritionOnlyBannered = """
            === NUTRITION LOGS ===
            Date,Meal Slot,Food Name,Serving (g),Calories (kcal),Protein (g),Carbs (g),Fat (g)
            2026-06-11,BREAKFAST,Oats,80,300,10,54,5
        """.trimIndent()
        assertTrue(FitnessMigrationImporter.importWorkoutsCsv(repository, nutritionOnlyBannered).isFailure)

        // Nonfinite (NaN / Infinity / -Infinity) & negative values rejected per-row while valid rows succeed
        val workoutWithNonfinite = """
            Date,Workout Title,Duration (min),Exercise,Muscle Group,Set Order,Set Type,Weight (kg),Reps,RPE,Completed
            2026-06-12,Push,45,Bench Press,Chest,1,NORMAL,NaN,8,8.0,true
            2026-06-12,Push,45,Bench Press,Chest,2,NORMAL,Infinity,8,8.0,true
            2026-06-12,Push,45,Bench Press,Chest,3,NORMAL,-Infinity,8,8.0,true
            2026-06-12,Push,45,Bench Press,Chest,4,NORMAL,85.0,8,8.0,true
        """.trimIndent()
        val nfWorkout = FitnessMigrationImporter.importWorkoutsCsv(repository, workoutWithNonfinite).getOrThrow()
        assertEquals(1, nfWorkout.rowsImported)
        assertEquals(3, nfWorkout.rejectedRows.size)

        val nutritionWithNonfinite = """
            Date,Meal Slot,Food Name,Serving (g),Calories (kcal),Protein (g),Carbs (g),Fat (g)
            2026-06-12,LUNCH,Bad NaN Meal,200,NaN,30,40,10
            2026-06-12,LUNCH,Bad Inf Meal,200,500,Infinity,40,10
            2026-06-12,LUNCH,Bad Neg Meal,200,-150,20,30,5
            2026-06-12,LUNCH,Good Salmon,200,410,42,0,26
        """.trimIndent()
        val nfNutrition = FitnessMigrationImporter.importNutritionCsv(repository, nutritionWithNonfinite).getOrThrow()
        assertEquals(1, nfNutrition.rowsImported)
        assertEquals(3, nfNutrition.rejectedRows.size)
        val loggedFoods = db.nutritionDao().observeFoodLogsByDate("2026-06-12").first()
        assertEquals(1, loggedFoods.size)
        assertEquals("Good Salmon", loggedFoods.first().name)
        assertTrue(loggedFoods.first().calories.isFinite())
    }

    // =========================================================================
    // #162: Validate Room upgrades from historical versions without assumptions
    // =========================================================================

    @Test
    fun issue162_roomUpgradesFromHistoricalV1V5V7V8V9V10PassValidationAndPreserveData() = runBlocking {
        // Verify exported schema JSONs exist for versions 8..11
        val schemaDir = File("schemas/app.rynpace.github.data.local.CoreMetricDatabase")
        val altSchemaDir = File("app/schemas/app.rynpace.github.data.local.CoreMetricDatabase")
        val resolvedSchemaDir = if (schemaDir.exists()) schemaDir else altSchemaDir
        CoreMetricDatabase.EXPORTED_SCHEMA_VERSIONS.forEach { ver ->
            assertTrue(
                "Missing exported Room schema $ver.json in ${resolvedSchemaDir.absolutePath}",
                File(resolvedSchemaDir, "$ver.json").exists()
            )
        }

        val historicalVersions = listOf(1, 5, 7, 8, 9, 10)
        for (startVersion in historicalVersions) {
            val dbName = "coremetric_upgrade_test_v${startVersion}.db"
            context.deleteDatabase(dbName)
            val dbFile = context.getDatabasePath(dbName)
            dbFile.parentFile?.mkdirs()

            // Create a minimal legacy SQLite file at startVersion (intentionally missing later tables/columns!)
            val rawDb = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
            rawDb.version = startVersion
            rawDb.execSQL(
                """
                CREATE TABLE IF NOT EXISTS workout_sessions (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    title TEXT NOT NULL,
                    dateKey TEXT NOT NULL,
                    startedAtEpochMs INTEGER NOT NULL,
                    durationMinutes INTEGER NOT NULL,
                    notes TEXT NOT NULL,
                    totalVolumeKg REAL NOT NULL,
                    estimatedCaloriesBurned INTEGER NOT NULL,
                    prCount INTEGER NOT NULL
                )
                """.trimIndent()
            )
            rawDb.execSQL(
                """
                INSERT INTO workout_sessions (id, title, dateKey, startedAtEpochMs, durationMinutes, notes, totalVolumeKg, estimatedCaloriesBurned, prCount)
                VALUES (1, 'Legacy v$startVersion Session', '2026-01-10', 1700000000000, 45, 'Keep me', 3200.0, 320, 0)
                """.trimIndent()
            )
            if (startVersion in 7..10) {
                rawDb.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS scanned_products_history (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        barcode TEXT NOT NULL,
                        name TEXT NOT NULL,
                        brand TEXT NOT NULL,
                        healthScore INTEGER NOT NULL,
                        healthRating TEXT NOT NULL,
                        nutriScoreGrade TEXT,
                        novaGroup INTEGER,
                        additivesCount INTEGER NOT NULL,
                        kcalPer100g REAL NOT NULL,
                        proteinPer100g REAL NOT NULL,
                        carbsPer100g REAL NOT NULL,
                        fatPer100g REAL NOT NULL,
                        imageUrl TEXT,
                        scannedAtEpochMs INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                rawDb.execSQL(
                    """
                    INSERT INTO scanned_products_history
                    (id, barcode, name, brand, healthScore, healthRating, nutriScoreGrade, novaGroup, additivesCount, kcalPer100g, proteinPer100g, carbsPer100g, fatPer100g, imageUrl, scannedAtEpochMs)
                    VALUES (1, '000123', 'Legacy Zero-Unknown Product', 'Brand', 0, 'Incomplete Data', NULL, NULL, 0, 0.0, 0.0, 0.0, 0.0, NULL, 1700000000000)
                    """.trimIndent()
                )
            }
            rawDb.close()

            // Open with Room using ONLY ALL_MIGRATIONS (NO fallbackToDestructiveMigration!)
            val upgradedDb = Room.databaseBuilder(context, CoreMetricDatabase::class.java, dbName)
                .addMigrations(*CoreMetricDatabase.ALL_MIGRATIONS)
                .allowMainThreadQueries()
                .build()
            try {
                val migratedSessions = upgradedDb.workoutDao().observeSessionsWithSets().first()
                assertEquals(
                    "Legacy workout row must survive upgrade from v$startVersion",
                    1,
                    migratedSessions.size
                )
                assertEquals("Legacy v$startVersion Session", migratedSessions.first().session.title)

                // Verify later tables exist and are writable
                upgradedDb.nutritionDao().insertBiometric(
                    BiometricLogEntity(dateKey = "2026-06-15", weightKg = 75.0, waistCm = 80.0)
                )
                assertEquals(
                    80.0,
                    upgradedDb.nutritionDao().getBiometricsByDateOnce("2026-06-15").first().waistCm!!,
                    0.001
                )

                if (startVersion in 7..10) {
                    val scanned = upgradedDb.nutritionDao().getAllScanHistoryOnce().firstOrNull { it.barcode == "000123" }
                    assertNotNull("Legacy scanned product row must survive upgrade from v$startVersion", scanned)
                    assertNull(
                        "Legacy placeholder 0.0 kcal with Incomplete Data should migrate to NULL",
                        scanned!!.kcalPer100g
                    )
                }
            } finally {
                upgradedDb.close()
                context.deleteDatabase(dbName)
            }
        }
    }

    // =========================================================================
    // #128 Follow-up: Read all Health Connect pages beyond 50 pages without silent truncation
    // =========================================================================

    @Test
    fun issue128_healthConnectReadsAllRecordsBeyondFiftyPagesAndReportsCyclicTokens() = runBlocking {
        val now = Instant.now()
        val garminPkg = "com.garmin.android.apps.connectmobile"
        val totalPages = 65
        val weightPages = (0 until totalPages).map { pageIdx ->
            val rec = WeightRecord(
                time = now.minusSeconds((totalPages - pageIdx).toLong() * 60L),
                zoneOffset = ZoneOffset.UTC,
                weight = Mass.kilograms(70.0 + pageIdx * 0.1),
                metadata = testMetadata(garminPkg, id = "w-page-$pageIdx")
            )
            val nextToken = if (pageIdx + 1 < totalPages) (pageIdx + 1).toString() else null
            ReadRecordsResponse(listOf(rec), pageToken = nextToken)
        }
        val manyPagesClient = FakeHealthConnectClient(
            pagedResponses = mapOf(
                WeightRecord::class to weightPages
            ),
            aggregateStepsHandler = { _, _ -> 6500L }
        )
        val hcManager = HealthConnectManager(context, clientOverride = manyPagesClient)
        val snap = hcManager.readTodaySnapshotWithClient(manyPagesClient, "", now).getOrThrow()

        assertEquals(
            "All 65 pages of weight records must be read without stopping at page 50",
            totalPages,
            snap.weightMeasurements.size
        )
        assertEquals(
            "Latest weight from page 65 (76.4 kg) must not be skipped",
            76.4,
            snap.latestWeightKg!!,
            0.01
        )
        assertFalse("Valid >50 page sync must not record metric errors", snap.hasMetricIssues)

        // Cyclic pagination token must fail that metric explicitly rather than silently truncating
        val cyclicClient = FakeHealthConnectClient(
            pagedResponses = mapOf(
                WeightRecord::class to listOf(
                    ReadRecordsResponse(
                        listOf(
                            WeightRecord(
                                time = now.minusSeconds(120),
                                zoneOffset = ZoneOffset.UTC,
                                weight = Mass.kilograms(75.0),
                                metadata = testMetadata(garminPkg, id = "cyc-0")
                            )
                        ),
                        pageToken = "1"
                    ),
                    ReadRecordsResponse(
                        listOf(
                            WeightRecord(
                                time = now.minusSeconds(60),
                                zoneOffset = ZoneOffset.UTC,
                                weight = Mass.kilograms(75.2),
                                metadata = testMetadata(garminPkg, id = "cyc-1")
                            )
                        ),
                        pageToken = "1" // repeats previous token!
                    )
                )
            ),
            aggregateStepsHandler = { _, _ -> 5000L }
        )
        val cyclicSnap = hcManager.readTodaySnapshotWithClient(cyclicClient, "", now).getOrThrow()
        assertTrue(
            "Cyclic pageToken must be surfaced in metricErrors instead of silently returning truncated data",
            "Weight" in cyclicSnap.metricErrors
        )
    }

    // =========================================================================
    // #105 Follow-up: Coordinated free-from claims do not trigger false allergen warnings
    // =========================================================================

    @Test
    fun issue105_coordinatedFreeFromClaimsDoNotTriggerFalseWarningsWhileRealAllergensStillAlert() {
        val baseProduct = ScannedFoodProduct(
            barcode = "10501",
            name = "Gluten and Dairy Free Oat Cookies",
            brand = "PureBake",
            defaultServingG = 40.0,
            kcalPer100g = 410.0,
            proteinPer100g = 6.0,
            carbsPer100g = 62.0,
            fatPer100g = 15.0,
            allergens = emptyList(),
            traces = emptyList(),
            labelsTags = listOf("en:gluten-and-dairy-free"),
            ingredientsText = "Organic rolled oats, maple syrup, coconut oil (gluten and dairy free)"
        )
        assertTrue(
            "Coordinated 'gluten and dairy free' must not trigger GLUTEN or DAIRY alerts",
            DietaryAlertEvaluator.evaluate(baseProduct, setOf("GLUTEN", "DAIRY", "VEGAN")).isEmpty()
        )

        val multiCoordSuffix = baseProduct.copy(
            barcode = "10502",
            name = "Wheat, Soy & Dairy-Free Crackers",
            labelsTags = emptyList(),
            ingredientsText = "Brown rice flour, sea salt, olive oil. Certified wheat, soy, and dairy-free."
        )
        assertTrue(
            "Coordinated 'wheat, soy, and dairy-free' must not trigger GLUTEN, SOY, or DAIRY alerts",
            DietaryAlertEvaluator.evaluate(multiCoordSuffix, setOf("GLUTEN", "SOY", "DAIRY")).isEmpty()
        )

        val suspendedHyphenAndSlash = baseProduct.copy(
            barcode = "10503",
            name = "Gluten-, Dairy-, and Soy-Free Energy Bites",
            labelsTags = emptyList(),
            ingredientsText = "Dates, chia seeds, cocoa powder (gluten-, dairy-, and soy-free; peanut/tree nut free)"
        )
        assertTrue(
            "Suspended hyphen and slash coordinated claims must not trigger false alerts",
            DietaryAlertEvaluator.evaluate(suspendedHyphenAndSlash, setOf("GLUTEN", "DAIRY", "SOY", "NUTS")).isEmpty()
        )

        val prefixCoordClaims = baseProduct.copy(
            barcode = "10504",
            name = "Clean Granola",
            labelsTags = emptyList(),
            ingredientsText = "Buckwheat, pumpkin seeds, cinnamon. Free from dairy, gluten, and soy. Made without milk, eggs, or peanuts. Does not contain wheat or tree nuts. No added sugar, milk, or soy."
        )
        assertTrue(
            "Coordinated prefix free-from claims must not trigger false alerts",
            DietaryAlertEvaluator.evaluate(prefixCoordClaims, setOf("GLUTEN", "DAIRY", "SOY", "EGGS", "NUTS", "VEGAN")).isEmpty()
        )

        // Boundary safety: real allergen BEFORE a coordinated free-from ingredient MUST still alert!
        val realHoneyBeforeCoordClaim = baseProduct.copy(
            barcode = "10505",
            name = "Granola Bar",
            labelsTags = emptyList(),
            ingredientsText = "Oats, honey, gluten and dairy free chocolate chips"
        )
        val honeyWarnings = DietaryAlertEvaluator.evaluate(realHoneyBeforeCoordClaim, setOf("GLUTEN", "DAIRY", "VEGAN"))
        assertEquals(
            "Only VEGAN (honey) must alert; gluten and dairy free must not alert",
            listOf("Non-Vegan Alert"),
            honeyWarnings.map { it.flagLabel }
        )

        // Boundary safety: real allergen AFTER a coordinated free-from claim MUST still alert!
        val realAllergenAfterCoordClaim = baseProduct.copy(
            barcode = "10506",
            name = "Gluten and Dairy Free Protein Bar",
            labelsTags = emptyList(),
            ingredientsText = "Free from gluten and dairy, contains soy protein isolate"
        )
        val soyWarnings = DietaryAlertEvaluator.evaluate(realAllergenAfterCoordClaim, setOf("GLUTEN", "DAIRY", "SOY"))
        assertEquals(
            "SOY must still alert while coordinated gluten and dairy free do not",
            listOf("Soy-Free Alert"),
            soyWarnings.map { it.flagLabel }
        )

        // Contradiction detection: coordinated free-from claim in product name conflicts with declared Wheat allergen
        val contradictoryCoord = baseProduct.copy(
            barcode = "10507",
            name = "Gluten and Dairy Free Brownie",
            allergens = listOf("Wheat"),
            ingredientsText = "Sugar, wheat flour, cocoa powder"
        )
        val contradiction = DietaryAlertEvaluator.evaluate(contradictoryCoord, setOf("GLUTEN"))
        assertEquals(1, contradiction.size)
        assertTrue(
            "Coordinated free-from claim in product name must still flag conflict when allergen is declared",
            contradiction.first().reason.contains("conflicts with free-from claim", ignoreCase = true)
        )
    }

    // =========================================================================
    // #102 Follow-up: CSV export -> import round-trip preserves SetType & exact workout volume
    // =========================================================================

    @Test
    fun issue102_csvRoundTripPreservesWarmupSetTypeAndExactWorkoutVolumeWithoutInflation() = runBlocking {
        val workoutDate = "2026-06-14"
        // 1 warmup set (60kg x 10 = 600kg -> excluded) + 3 working sets (100kg x 5 = 1500kg) + 1 incomplete set (120kg x 5 -> excluded)
        // Without SetType preservation, warmup (600kg) inflated 1500kg -> 2100kg (+40%)!
        val saved = repository.saveWorkout(
            title = "Upper Push",
            notes = "Warmup + working + drop",
            durationMinutes = 50,
            dateKey = workoutDate,
            sets = listOf(
                WorkoutSetEntity(sessionId = 0, exerciseName = "Bench Press", muscleGroup = "Chest", setOrder = 0, weightKg = 60.0, reps = 10, completed = true, setType = "WARMUP", rpe = null),
                WorkoutSetEntity(sessionId = 0, exerciseName = "Bench Press", muscleGroup = "Chest", setOrder = 1, weightKg = 100.0, reps = 5, completed = true, setType = "NORMAL", rpe = 8.0),
                WorkoutSetEntity(sessionId = 0, exerciseName = "Bench Press", muscleGroup = "Chest", setOrder = 2, weightKg = 100.0, reps = 5, completed = true, setType = "NORMAL", rpe = 8.5),
                WorkoutSetEntity(sessionId = 0, exerciseName = "Bench Press", muscleGroup = "Chest", setOrder = 3, weightKg = 100.0, reps = 5, completed = true, setType = "DROP", rpe = 9.5),
                WorkoutSetEntity(sessionId = 0, exerciseName = "Bench Press", muscleGroup = "Chest", setOrder = 4, weightKg = 120.0, reps = 5, completed = false, setType = "NORMAL", rpe = null)
            )
        )
        val originalSession = db.workoutDao().observeSessionsWithSets().first().first { it.session.id == saved.sessionId }
        assertEquals(1500.0, originalSession.session.totalVolumeKg, 0.01)

        val exportedCsv = CsvExportHelper.buildCsvContent(
            scope = CsvExportScope.WORKOUTS,
            workouts = listOf(originalSession),
            foodLogs = emptyList()
        )
        assertTrue("Exported CSV header must include SetType column", exportedCsv.lineSequence().first().contains("SetType"))

        // Clear workouts and re-import the exported CSV
        repository.deleteWorkout(saved.sessionId)
        assertTrue(db.workoutDao().observeSessionsWithSets().first().isEmpty())

        val importResult = FitnessMigrationImporter.importWorkoutsCsv(repository, exportedCsv)
        assertTrue("CSV round-trip import must succeed: ${importResult.exceptionOrNull()}", importResult.isSuccess)
        val reimported = db.workoutDao().observeSessionsWithSets().first().single()

        assertEquals(
            "Re-imported workout volume must match original 1500.0 kg exactly (0% inflation)",
            originalSession.session.totalVolumeKg,
            reimported.session.totalVolumeKg,
            0.01
        )
        val sortedSets = reimported.sets.sortedBy { it.setOrder }
        assertEquals(5, sortedSets.size)
        assertEquals("WARMUP", sortedSets[0].setType)
        assertEquals("NORMAL", sortedSets[1].setType)
        assertEquals(8.0, sortedSets[1].rpe!!, 0.01)
        assertEquals("DROP", sortedSets[3].setType)
        assertFalse(sortedSets[4].completed)

        // Also verify Strong-style "W" set order and Hevy-style "warmup" set_type exclude warmup volume
        val strongAndHevyCsv = """
            Date,Workout Name,Exercise Name,Set Order,Weight (kg),Reps
            2026-06-15,Strong Push,Barbell Squat,W,60,10
            2026-06-15,Strong Push,Barbell Squat,1,100,5
            2026-06-15,Strong Push,Barbell Squat,2,100,5
            2026-06-15,Strong Push,Barbell Squat,3,100,5
        """.trimIndent()
        val strongImport = FitnessMigrationImporter.importWorkoutsCsv(repository, strongAndHevyCsv)
        assertTrue(strongImport.isSuccess)
        val strongSession = db.workoutDao().observeSessionsWithSets().first().first { it.session.title == "Strong Push" }
        assertEquals("Strong 'W' warmup set must be excluded from session volume", 1500.0, strongSession.session.totalVolumeKg, 0.01)
        assertEquals("WARMUP", strongSession.sets.sortedBy { it.setOrder }.first().setType)
    }
}
