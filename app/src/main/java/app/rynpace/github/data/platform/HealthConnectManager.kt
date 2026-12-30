package app.rynpace.github.data.platform

import android.content.Context
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import android.content.Intent
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.health.connect.client.units.Mass
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.local.BiometricLogEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.reflect.KClass

enum class HealthConnectAvailability {
    AVAILABLE,
    UPDATE_REQUIRED,
    UNAVAILABLE
}

/** Allow manual tracking when the provider or its permission activity is missing. */
class SafeHealthConnectPermissionContract(
    private val delegateFactory: () -> ActivityResultContract<Set<String>, Set<String>> = {
        PermissionController.createRequestPermissionResultContract()
    }
) : ActivityResultContract<Set<String>, Set<String>>() {

    private val delegate: ActivityResultContract<Set<String>, Set<String>>? by lazy {
        runCatching { delegateFactory() }.getOrNull()
    }

    fun canResolvePermissionActivity(context: Context, permissions: Set<String>): Boolean {
        if (permissions.isEmpty()) return false
        val activeDelegate = delegate ?: return false
        val intent = runCatching { activeDelegate.createIntent(context, permissions) }.getOrNull() ?: return false
        if (isInProcessPermissionRequestAction(intent.action)) return true
        return runCatching { intent.resolveActivity(context.packageManager) != null }.getOrDefault(false)
    }

    companion object {
        /**
         * On Android 14+ (API 34+), HealthPermissionsRequestModuleContract delegates to
         * ActivityResultContracts.RequestMultiplePermissions, whose synthetic ACTION_REQUEST_PERMISSIONS
         * intent is intercepted in-process by ComponentActivity rather than PackageManager.
         */
        fun isInProcessPermissionRequestAction(action: String?): Boolean =
            action == ActivityResultContracts.RequestMultiplePermissions.ACTION_REQUEST_PERMISSIONS
    }

    override fun createIntent(context: Context, input: Set<String>): Intent {
        val activeDelegate = delegate
            ?: throw UnsupportedOperationException("Health Connect permission activity is unavailable.")
        return activeDelegate.createIntent(context, input)
    }

    override fun parseResult(resultCode: Int, intent: Intent?): Set<String> {
        val activeDelegate = delegate ?: return emptySet()
        return runCatching { activeDelegate.parseResult(resultCode, intent) }.getOrDefault(emptySet())
    }
}

data class HealthConnectWeightMeasurement(
    val recordId: String,
    val weightKg: Double,
    val measuredAtEpochMs: Long,
    val zoneOffsetSeconds: Int?,
    val localDateKey: String,
    val sourcePackage: String = ""
)

data class HealthConnectRestingHrMeasurement(
    val recordId: String,
    val bpm: Int,
    val measuredAtEpochMs: Long,
    val zoneOffsetSeconds: Int?,
    val localDateKey: String,
    val sourcePackage: String = ""
)

data class HealthConnectHeartRateSample(
    val bpm: Int,
    val measuredAtEpochMs: Long,
    val sourcePackage: String = ""
)

data class HealthConnectSnapshot(
    val todaySteps: Int?,
    val weightMeasurements: List<HealthConnectWeightMeasurement> = emptyList(),
    val latestRestingHr: HealthConnectRestingHrMeasurement? = null,
    val restingHrPermissionGranted: Boolean = true,
    val latestGeneralHeartRate: HealthConnectHeartRateSample? = null,
    val lastNightSleepHours: Double? = null,
    val napSleepHours: Double? = null,
    val rolling24hSleepHours: Double? = null,
    val sleepEpisodeCount: Int = 0,
    val sleepDateKey: String? = null,
    val sleepStartedAtEpochMs: Long? = null,
    val sleepEndedAtEpochMs: Long? = null,
    val sleepSourcePackage: String? = null,
    val resolvedSourceSummary: String = "Auto Deduplicated",
    val syncedAtEpochMs: Long = System.currentTimeMillis(),
    val deniedMetrics: Set<String> = emptySet(),
    val metricErrors: Map<String, String> = emptyMap(),
    val stepOrigins: Set<String> = emptySet(),
    val usedStepFallback: Boolean = false
) {
    val latestWeightKg: Double? get() = weightMeasurements.firstOrNull()?.weightKg
    val latestRestingHrBpm: Int? get() = latestRestingHr?.bpm
    val latestGeneralHeartRateBpm: Int? get() = latestGeneralHeartRate?.bpm
    val hasMetricIssues: Boolean get() = deniedMetrics.isNotEmpty() || metricErrors.isNotEmpty()

    fun effectiveSleepDateKey(zoneId: ZoneId = ZoneId.systemDefault()): String {
        if (!sleepDateKey.isNullOrBlank()) return sleepDateKey
        if (sleepEndedAtEpochMs != null) {
            return HealthConnectManager.deriveLocalDateKey(sleepEndedAtEpochMs, null, zoneId)
        }
        return HealthConnectManager.deriveLocalDateKey(syncedAtEpochMs, null, zoneId)
    }

    fun resolvedSleepDateKeyForStorage(
        fallbackDayKey: String,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String {
        if (!sleepDateKey.isNullOrBlank()) return sleepDateKey
        if (sleepEndedAtEpochMs != null) {
            return HealthConnectManager.deriveLocalDateKey(sleepEndedAtEpochMs, null, zoneId)
        }
        val syncedDateKey = HealthConnectManager.deriveLocalDateKey(syncedAtEpochMs, null, zoneId)
        return if (syncedDateKey < fallbackDayKey) syncedDateKey else fallbackDayKey
    }

    fun freshSleepHoursFor(
        dayKey: String,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Double? {
        val hours = lastNightSleepHours?.takeIf { it > 0.0 } ?: return null
        val recent48hKeys = setOf(dayKey, CoreMetricDomain.shiftDateKey(dayKey, -1))
        return if (effectiveSleepDateKey(zoneId) in recent48hKeys) hours else null
    }

    fun isFreshForDate(
        dayKey: String,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Boolean {
        val recent48hKeys = setOf(dayKey, CoreMetricDomain.shiftDateKey(dayKey, -1))
        return HealthConnectManager.deriveLocalDateKey(syncedAtEpochMs, null, zoneId) in recent48hKeys
    }
}

class HealthConnectManager(
    private val context: Context,
    private val clientOverride: HealthConnectClient? = null,
    private val availabilityOverride: HealthConnectAvailability? = null,
    private val revokesOnProcessExit: Boolean =
        clientOverride == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
) {
    // Android 14+ schedules self-revocation when the process can be stopped safely.
    // Block all local reads and writes immediately, even if the OS still lists a grant.
    private val accessMutex = Mutex()
    private val pendingRevocation = MutableStateFlow(false)
    private val disconnectStore by lazy {
        context.applicationContext.getSharedPreferences("health_connection", Context.MODE_PRIVATE)
    }
    val revocationPending = pendingRevocation.asStateFlow()

    /** Minimum-scope read permissions requested for initial Health Connect sync (#269). */
    val readPermissions: Set<String> by lazy {
        runCatching {
            setOf(
                HealthPermission.getReadPermission(StepsRecord::class),
                HealthPermission.getReadPermission(SleepSessionRecord::class),
                HealthPermission.getReadPermission(HeartRateRecord::class),
                HealthPermission.getReadPermission(RestingHeartRateRecord::class),
                HealthPermission.getReadPermission(WeightRecord::class)
            )
        }.getOrDefault(emptySet())
    }

    /** Opt-in write permissions requested lazily only when the user chooses to export to Health Connect (#269). */
    val writePermissions: Set<String> by lazy {
        runCatching {
            setOf(
                HealthPermission.getWritePermission(StepsRecord::class),
                HealthPermission.getWritePermission(WeightRecord::class)
            )
        }.getOrDefault(emptySet())
    }

    val requiredPermissions: Set<String> by lazy { readPermissions + writePermissions }

    fun permissionsForConnect(includeWrite: Boolean = false): Set<String> =
        if (includeWrite) requiredPermissions else readPermissions

    val stepsWritePermission: String
        get() = HealthPermission.getWritePermission(StepsRecord::class)

    val weightWritePermission: String
        get() = HealthPermission.getWritePermission(WeightRecord::class)

    fun checkAvailability(): HealthConnectAvailability {
        availabilityOverride?.let { return it }
        if (clientOverride != null) return HealthConnectAvailability.AVAILABLE
        return runCatching {
            when (HealthConnectClient.getSdkStatus(context)) {
                HealthConnectClient.SDK_AVAILABLE -> HealthConnectAvailability.AVAILABLE
                HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> HealthConnectAvailability.UPDATE_REQUIRED
                else -> HealthConnectAvailability.UNAVAILABLE
            }
        }.getOrDefault(HealthConnectAvailability.UNAVAILABLE)
    }

    private fun providerOrNull(): HealthConnectClient? {
        if (availabilityOverride != null && availabilityOverride != HealthConnectAvailability.AVAILABLE) return null
        clientOverride?.let { return it }
        if (checkAvailability() != HealthConnectAvailability.AVAILABLE) return null
        return runCatching { HealthConnectClient.getOrCreate(context) }.getOrNull()
    }

    // A quick process restart can still see the previous ONE_TIME permission.
    // Never infer completed revocation from an unavailable provider or a failed read.
    private suspend fun isBlocked(): Boolean {
        if (!revokesOnProcessExit) return false
        if (pendingRevocation.value) return true
        return withContext(Dispatchers.IO) {
            disconnectStore.getBoolean("pending_removal", false).also { pendingRevocation.value = it }
        }
    }

    @android.annotation.SuppressLint("UseKtx") // SharedPreferences.edit { } drops the commit result.
    private suspend fun setBlocked(block: Boolean) = withContext(Dispatchers.IO) {
        if (block) pendingRevocation.value = true
        // KTX edit(commit = true) discards the result. Stay blocked on a failed write.
        val editor = disconnectStore.edit()
        editor.putBoolean("pending_removal", block)
        check(editor.commit()) { "Could not persist the Health Connect disconnect state" }
        pendingRevocation.value = block
    }

    private suspend fun getClientOrNull(): HealthConnectClient? = accessMutex.withLock {
        if (isBlocked()) null else providerOrNull()
    }

    suspend fun getGrantedPermissions(): Set<String> = accessMutex.withLock {
        val blocked = isBlocked()
        val client = providerOrNull() ?: return@withLock emptySet()
        try {
            val actual = client.permissionController.getGrantedPermissions()
            if (blocked && actual.isEmpty()) setBlocked(false)
            if (blocked) emptySet() else actual
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptySet()
        }
    }

    suspend fun revokeAccess(): Unit = accessMutex.withLock {
        val controller = checkNotNull(providerOrNull()).permissionController
        // Persist before requesting OS removal. Android may end this process at any point.
        if (revokesOnProcessExit) setBlocked(true)
        controller.revokeAllPermissions()
        if (!revokesOnProcessExit) check(controller.getGrantedPermissions().isEmpty())
    }

    suspend fun hasAllPermissions(): Boolean {
        val req = requiredPermissions
        if (req.isEmpty()) return false
        val granted = getGrantedPermissions()
        return granted.containsAll(req)
    }

    /**
     * Reads all pages for a Health Connect record query by following [pageToken] until null,
     * with coroutine cancellation checks, cycle detection, and optional cap enforcement (#128).
     * Never silently truncates remaining pages.
     */
    internal suspend fun <T : Record> readAllRecords(
        client: HealthConnectClient,
        recordType: KClass<T>,
        timeRangeFilter: TimeRangeFilter,
        maxPages: Int = Int.MAX_VALUE
    ): List<T> {
        require(maxPages >= 1) { "maxPages must be at least 1." }
        val all = mutableListOf<T>()
        var pageToken: String? = null
        val seenTokens = mutableSetOf<String>()
        var pagesRead = 0
        do {
            currentCoroutineContext().ensureActive()
            val response = client.readRecords(
                ReadRecordsRequest(
                    recordType = recordType,
                    timeRangeFilter = timeRangeFilter,
                    pageToken = pageToken
                )
            )
            all.addAll(response.records)
            val nextToken = response.pageToken
            pagesRead++
            if (nextToken.isNullOrBlank()) {
                break
            }
            if (!seenTokens.add(nextToken)) {
                throw IllegalStateException(
                    "Health Connect pagination returned a repeated pageToken for ${recordType.simpleName}."
                )
            }
            if (pagesRead >= maxPages) {
                throw IllegalStateException(
                    "Health Connect pagination exceeded $maxPages pages for ${recordType.simpleName}."
                )
            }
            pageToken = nextToken
        } while (true)
        return all
    }

    suspend fun readTodaySnapshot(
        preferredPackageHint: String = ""
    ): Result<HealthConnectSnapshot> {
        when (checkAvailability()) {
            HealthConnectAvailability.UPDATE_REQUIRED ->
                return Result.failure(IllegalStateException("Health Connect provider update is required before syncing."))
            HealthConnectAvailability.UNAVAILABLE ->
                return Result.failure(IllegalStateException("Health Connect is not installed or unavailable on this device."))
            HealthConnectAvailability.AVAILABLE -> Unit
        }
        val client = getClientOrNull()
            ?: return Result.failure(IllegalStateException("Health Connect is not installed or unavailable on this device."))
        return readTodaySnapshotWithClient(
            client = client,
            preferredPackageHint = preferredPackageHint
        )
    }

    internal suspend fun readTodaySnapshotWithClient(
        client: HealthConnectClient,
        preferredPackageHint: String = "",
        now: Instant = Instant.now(),
        zone: ZoneId = ZoneId.systemDefault()
    ): Result<HealthConnectSnapshot> = try {
        currentCoroutineContext().ensureActive()
        val startOfToday = now.atZone(zone).toLocalDate().atStartOfDay(zone).toInstant()
        val past24h = now.minus(Duration.ofHours(24))
        val past7d = now.minus(Duration.ofDays(7))
        val past30d = now.minus(Duration.ofDays(30))
        val useSourceFilter = preferredPackageHint.isNotBlank()

        val granted = try {
            client.permissionController.getGrantedPermissions()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            return Result.failure(IllegalStateException("Failed to verify Health Connect permissions: ${e.localizedMessage ?: e.javaClass.simpleName}", e))
        }

        val stepsPerm = HealthPermission.getReadPermission(StepsRecord::class)
        val weightPerm = HealthPermission.getReadPermission(WeightRecord::class)
        val rhrPerm = HealthPermission.getReadPermission(RestingHeartRateRecord::class)
        val hrPerm = HealthPermission.getReadPermission(HeartRateRecord::class)
        val sleepPerm = HealthPermission.getReadPermission(SleepSessionRecord::class)

        val deniedMetrics = linkedSetOf<String>()
        val metricErrors = linkedMapOf<String, String>()
        val stepOrigins = linkedSetOf<String>()
        var usedStepFallback = false

        suspend fun <R> runMetricRead(metricName: String, perm: String, block: suspend () -> R): R? {
            currentCoroutineContext().ensureActive()
            if (perm !in granted) {
                deniedMetrics.add(metricName)
                return null
            }
            return try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: SecurityException) {
                deniedMetrics.add(metricName)
                null
            } catch (e: Throwable) {
                metricErrors[metricName] = e.localizedMessage ?: e.javaClass.simpleName
                null
            }
        }

        // 1. Steps Today — preserves deduplicated platform aggregation; when preferred source has matching
        // origins, aggregates with dataOriginFilter; when preferred source is absent, falls back to
        // platform deduplicated aggregate (NEVER sums raw overlapping records across sources).
        val stepsToday: Int? = runMetricRead("Steps", stepsPerm) {
            if (useSourceFilter) {
                val rawSteps = readAllRecords(
                    client = client,
                    recordType = StepsRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(startOfToday, now)
                )
                val matchingOrigins: Set<DataOrigin> = rawSteps
                    .map { it.metadata.dataOrigin }
                    .filter { it.packageName.contains(preferredPackageHint, ignoreCase = true) }
                    .toSet()
                if (matchingOrigins.isNotEmpty()) {
                    val agg = client.aggregate(
                        AggregateRequest(
                            metrics = setOf(StepsRecord.COUNT_TOTAL),
                            timeRangeFilter = TimeRangeFilter.between(startOfToday, now),
                            dataOriginFilter = matchingOrigins
                        )
                    )
                    agg[StepsRecord.COUNT_TOTAL]?.toInt()?.also { stepOrigins += agg.dataOrigins.map { it.packageName } }
                } else {
                    usedStepFallback = true
                    val agg = client.aggregate(
                        AggregateRequest(
                            metrics = setOf(StepsRecord.COUNT_TOTAL),
                            timeRangeFilter = TimeRangeFilter.between(startOfToday, now)
                        )
                    )
                    agg[StepsRecord.COUNT_TOTAL]?.toInt()?.also { stepOrigins += agg.dataOrigins.map { it.packageName } }
                }
            } else {
                val agg = client.aggregate(
                    AggregateRequest(
                        metrics = setOf(StepsRecord.COUNT_TOTAL),
                        timeRangeFilter = TimeRangeFilter.between(startOfToday, now)
                    )
                )
                agg[StepsRecord.COUNT_TOTAL]?.toInt()?.also { stepOrigins += agg.dataOrigins.map { it.packageName } }
            }
        }

        // 2. Weight measurements in last 30 days (all pages)
        val weightRecords = runMetricRead("Weight", weightPerm) {
            readAllRecords(
                client = client,
                recordType = WeightRecord::class,
                timeRangeFilter = TimeRangeFilter.between(past30d, now)
            )
        }.orEmpty()
        val weightMeasurements = mapWeightMeasurements(
            records = weightRecords,
            preferredPackageHint = preferredPackageHint,
            fallbackZoneId = zone
        )

        // 3. Dedicated Resting Heart Rate (all pages) — NEVER falls back to ordinary HeartRateRecord
        val restingHrGranted = rhrPerm in granted
        val rhrRecords = runMetricRead("Resting HR", rhrPerm) {
            readAllRecords(
                client = client,
                recordType = RestingHeartRateRecord::class,
                timeRangeFilter = TimeRangeFilter.between(past7d, now)
            )
        }.orEmpty()
        val latestRestingHr = mapRestingHeartRate(
            records = rhrRecords,
            preferredPackageHint = preferredPackageHint,
            fallbackZoneId = zone
        )

        // 4. Latest ordinary Heart Rate sample in last 24h (all pages)
        val hrRecords = runMetricRead("Heart Rate", hrPerm) {
            readAllRecords(
                client = client,
                recordType = HeartRateRecord::class,
                timeRangeFilter = TimeRangeFilter.between(past24h, now)
            )
        }.orEmpty()
        val latestGeneralHr = mapLatestGeneralHeartRate(
            records = hrRecords,
            preferredPackageHint = preferredPackageHint
        )

        // 5. Recent sleep episodes across 36h window (all pages) so full primary sleep is never clipped (#87)
        val past36h = now.minus(Duration.ofHours(36))
        val sleepRecords = runMetricRead("Sleep", sleepPerm) {
            readAllRecords(
                client = client,
                recordType = SleepSessionRecord::class,
                timeRangeFilter = TimeRangeFilter.between(past36h, now)
            )
        }.orEmpty()
        val mappedSleep = mapRecentSleep(
            records = sleepRecords,
            now = now,
            preferredPackageHint = preferredPackageHint,
            fallbackZoneId = zone
        )

        val totalRequestedMetrics = 5
        if (deniedMetrics.size + metricErrors.size >= totalRequestedMetrics) {
            val detail = buildList {
                if (deniedMetrics.isNotEmpty()) add("permissions denied: ${deniedMetrics.joinToString(", ")}")
                if (metricErrors.isNotEmpty()) add("read errors: ${metricErrors.entries.joinToString(", ") { "${it.key} (${it.value})" }}")
            }.joinToString("; ")
            Result.failure(IllegalStateException("Health Connect sync failed — $detail"))
        } else {
            val sourceLabel = when {
                useSourceFilter && usedStepFallback -> "Auto Deduplicated (fallback: $preferredPackageHint unavailable)"
                useSourceFilter -> "Priority: $preferredPackageHint"
                else -> "Auto Deduplicated"
            }
            Result.success(
                HealthConnectSnapshot(
                    todaySteps = stepsToday,
                    weightMeasurements = weightMeasurements,
                    latestRestingHr = latestRestingHr,
                    restingHrPermissionGranted = restingHrGranted,
                    latestGeneralHeartRate = latestGeneralHr,
                    lastNightSleepHours = mappedSleep?.primarySleepHours,
                    napSleepHours = mappedSleep?.napHours?.takeIf { it > 0.0 },
                    rolling24hSleepHours = mappedSleep?.rolling24hTotalHours,
                    sleepEpisodeCount = mappedSleep?.episodeCount ?: 0,
                    sleepDateKey = mappedSleep?.localDateKey,
                    sleepStartedAtEpochMs = mappedSleep?.primaryStartEpochMs,
                    sleepEndedAtEpochMs = mappedSleep?.endedAtEpochMs,
                    sleepSourcePackage = mappedSleep?.primarySourcePackage,
                    resolvedSourceSummary = sourceLabel,
                    stepOrigins = stepOrigins,
                    syncedAtEpochMs = now.toEpochMilli(),
                    deniedMetrics = deniedMetrics.toSet(),
                    metricErrors = metricErrors.toMap(),
                    usedStepFallback = usedStepFallback
                )
            )
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Result.failure(e)
    }

    companion object {
        private val DATE_KEY_FORMATTER: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE

        /**
         * Creates an Android 13 & Android 14+ compatible Intent to open Health Connect management/settings,
         * adding FLAG_ACTIVITY_NEW_TASK automatically when launched from an Application Context.
         */
        fun createManageSettingsIntent(context: Context): Intent {
            val intent = runCatching {
                HealthConnectClient.getHealthConnectManageDataIntent(context)
            }.getOrElse {
                Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS)
            }
            if (context !is android.app.Activity) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return intent
        }

        /**
         * Derives the local calendar date key (yyyy-MM-dd) from a measurement's own timestamp
         * and recorded zone offset when present, falling back to [fallbackZoneId].
         */
        fun deriveLocalDateKey(
            measuredAtEpochMs: Long,
            zoneOffsetSeconds: Int?,
            fallbackZoneId: ZoneId = ZoneId.systemDefault()
        ): String {
            val instant = Instant.ofEpochMilli(measuredAtEpochMs)
            val zone: ZoneId = zoneOffsetSeconds?.let { ZoneOffset.ofTotalSeconds(it) } ?: fallbackZoneId
            return instant.atZone(zone).toLocalDate().format(DATE_KEY_FORMATTER)
        }

        /**
         * Maps Health Connect [WeightRecord] entries into timestamp-preserving measurements
         * sorted newest-first, retaining each record's unique id and original local calendar day.
         */
        fun mapWeightMeasurements(
            records: List<WeightRecord>,
            preferredPackageHint: String = "",
            fallbackZoneId: ZoneId = ZoneId.systemDefault()
        ): List<HealthConnectWeightMeasurement> {
            if (records.isEmpty()) return emptyList()
            val prioritized = if (preferredPackageHint.isNotBlank()) {
                records.filter {
                    it.metadata.dataOrigin.packageName.contains(preferredPackageHint, ignoreCase = true)
                }.ifEmpty { records }
            } else {
                records
            }
            return prioritized
                .sortedByDescending { it.time }
                .map { record ->
                    val epochMs = record.time.toEpochMilli()
                    val offsetSeconds = record.zoneOffset?.totalSeconds
                    val stableId = record.metadata.id.takeIf { it.isNotBlank() }
                        ?: record.metadata.clientRecordId?.takeIf { it.isNotBlank() }
                        ?: "${record.metadata.dataOrigin.packageName}_$epochMs"
                    HealthConnectWeightMeasurement(
                        recordId = stableId,
                        weightKg = record.weight.inKilograms,
                        measuredAtEpochMs = epochMs,
                        zoneOffsetSeconds = offsetSeconds,
                        localDateKey = deriveLocalDateKey(epochMs, offsetSeconds, fallbackZoneId),
                        sourcePackage = record.metadata.dataOrigin.packageName
                    )
                }
        }

        /**
         * Maps Health Connect [RestingHeartRateRecord] entries into the most recent true resting
         * heart rate measurement. Ordinary [HeartRateRecord] samples must never be passed here.
         */
        fun mapRestingHeartRate(
            records: List<RestingHeartRateRecord>,
            preferredPackageHint: String = "",
            fallbackZoneId: ZoneId = ZoneId.systemDefault()
        ): HealthConnectRestingHrMeasurement? {
            if (records.isEmpty()) return null
            val prioritized = if (preferredPackageHint.isNotBlank()) {
                records.filter {
                    it.metadata.dataOrigin.packageName.contains(preferredPackageHint, ignoreCase = true)
                }.ifEmpty { records }
            } else {
                records
            }
            val latest = prioritized.maxByOrNull { it.time } ?: return null
            val epochMs = latest.time.toEpochMilli()
            val offsetSeconds = latest.zoneOffset?.totalSeconds
            val stableId = latest.metadata.id.takeIf { it.isNotBlank() }
                ?: latest.metadata.clientRecordId?.takeIf { it.isNotBlank() }
                ?: "${latest.metadata.dataOrigin.packageName}_$epochMs"
            return HealthConnectRestingHrMeasurement(
                recordId = stableId,
                bpm = latest.beatsPerMinute.toInt(),
                measuredAtEpochMs = epochMs,
                zoneOffsetSeconds = offsetSeconds,
                localDateKey = deriveLocalDateKey(epochMs, offsetSeconds, fallbackZoneId),
                sourcePackage = latest.metadata.dataOrigin.packageName
            )
        }

        /**
         * Maps ordinary [HeartRateRecord] samples into a general heart rate sample kept strictly
         * distinct from resting heart rate.
         */
        fun mapLatestGeneralHeartRate(
            records: List<HeartRateRecord>,
            preferredPackageHint: String = ""
        ): HealthConnectHeartRateSample? {
            if (records.isEmpty()) return null
            val prioritized = if (preferredPackageHint.isNotBlank()) {
                records.filter {
                    it.metadata.dataOrigin.packageName.contains(preferredPackageHint, ignoreCase = true)
                }.ifEmpty { records }
            } else {
                records
            }
            val bestPair = prioritized
                .flatMap { rec -> rec.samples.map { sample -> rec.metadata.dataOrigin.packageName to sample } }
                .maxByOrNull { (_, sample) -> sample.time }
                ?: return null
            return HealthConnectHeartRateSample(
                bpm = bestPair.second.beatsPerMinute.toInt(),
                measuredAtEpochMs = bestPair.second.time.toEpochMilli(),
                sourcePackage = bestPair.first
            )
        }

        /**
         * Selects local weight records eligible for export to Health Connect.
         * - Always excludes records imported from Health Connect to prevent re-export loops.
         * - When [includeHistory] is false (default "Export Today"), only exports weights
         *   recorded on [todayDateKey], preventing stale historical weights from being stamped as today.
         */
        fun selectExportableLocalWeights(
            biometrics: List<BiometricLogEntity>,
            todayDateKey: String,
            includeHistory: Boolean = false
        ): List<BiometricLogEntity> {
            return biometrics
                .filter { entry ->
                    entry.weightKg != null &&
                        !entry.sourceType.equals("HEALTH_CONNECT", ignoreCase = true) &&
                        (entry.externalRecordId == null || !entry.externalRecordId.startsWith("hc_")) &&
                        (includeHistory || entry.dateKey == todayDateKey)
                }
                .sortedBy { it.recordedAtEpochMs }
        }

        /**
         * Builds a Health Connect [WeightRecord] preserving the measurement's actual timestamp,
         * zone offset, and stable [clientRecordId].
         */
        fun buildWeightExportRecord(
            weightKg: Double,
            measuredAtEpochMs: Long,
            clientRecordId: String,
            zoneId: ZoneId = ZoneId.systemDefault()
        ): WeightRecord {
            val instant = Instant.ofEpochMilli(measuredAtEpochMs)
            val offset: ZoneOffset = zoneId.rules.getOffset(instant)
            return WeightRecord(
                time = instant,
                zoneOffset = offset,
                weight = Mass.kilograms(weightKg),
                metadata = Metadata.manualEntry(
                    clientRecordId = clientRecordId,
                    clientRecordVersion = measuredAtEpochMs
                )
            )
        }

        data class SleepEpisode(
            val startEpochMs: Long,
            val endEpochMs: Long,
            val asleepMinutes: Long
        ) {
            val hours: Double get() = asleepMinutes / 60.0
        }

        data class MappedSleepSummary(
            val hours: Double,
            val localDateKey: String,
            val endedAtEpochMs: Long,
            val primarySleepHours: Double? = hours.takeIf { it > 0.0 },
            val napHours: Double = 0.0,
            val rolling24hTotalHours: Double = hours,
            val primaryStartEpochMs: Long? = null,
            val primarySourcePackage: String? = null,
            val episodeCount: Int = 1
        )

        private const val EPISODE_GAP_THRESHOLD_MS = 90L * 60_000L // 90 min brief-awakening bridge
        private const val PRIMARY_SLEEP_MIN_MINUTES = 180L // >= 3h qualifies as primary sleep (overnight or shift work)

        /**
         * Maps Health Connect [SleepSessionRecord] entries from the recent recovery window (#87):
         * - Excludes stale sessions ending >36h before [now].
         * - Deduplicates overlapping wearable recordings using exact UTC epoch milliseconds (DST-safe).
         * - Consolidates brief mid-sleep awakenings (<= 90 min gap) into single episodes without counting awake gaps.
         * - Distinguishes the primary sleep episode (longest >= 3h episode, supporting both overnight & shift workers)
         *   from separate naps and the rolling 24-hour total.
         */
        fun mapRecentSleep(
            records: List<SleepSessionRecord>,
            now: Instant = Instant.now(),
            preferredPackageHint: String = "",
            fallbackZoneId: ZoneId = ZoneId.systemDefault()
        ): MappedSleepSummary? {
            if (records.isEmpty()) return null
            val freshnessCutoff = now.minus(Duration.ofHours(36))
            val window24hStartMs = now.minus(Duration.ofHours(24)).toEpochMilli()
            val nowMs = now.toEpochMilli()
            val freshRecords = records.filter { rec ->
                rec.endTime.isAfter(rec.startTime) &&
                    !rec.endTime.isBefore(freshnessCutoff) &&
                    !rec.endTime.isAfter(now.plus(Duration.ofMinutes(15)))
            }
            if (freshRecords.isEmpty()) return null
            val prioritized = if (preferredPackageHint.isNotBlank()) {
                freshRecords.filter {
                    it.metadata.dataOrigin.packageName.contains(preferredPackageHint, ignoreCase = true)
                }.ifEmpty { freshRecords }
            } else {
                freshRecords
            }

            // 1. Rolling 24-hour deduplicated total (clipped to [now - 24h, now])
            val clipped24hIntervals = prioritized.mapNotNull { rec ->
                val startMs = maxOf(rec.startTime.toEpochMilli(), window24hStartMs)
                val endMs = minOf(rec.endTime.toEpochMilli(), nowMs)
                if (endMs > startMs) startMs to endMs else null
            }
            val rolling24hMinutes = mergeOverlappingSleepMinutes(clipped24hIntervals)

            // 2. Full unclipped disjoint intervals for accurate episode consolidation (no clipping of overnight starts)
            val fullIntervals = prioritized.mapNotNull { rec ->
                val startMs = rec.startTime.toEpochMilli()
                val endMs = minOf(rec.endTime.toEpochMilli(), nowMs)
                if (endMs > startMs) startMs to endMs else null
            }
            val disjointIntervals = mergeOverlappingIntervals(fullIntervals)
            if (disjointIntervals.isEmpty()) return null

            // 3. Group disjoint intervals separated by <= 90 min into consolidated episodes
            val episodes = mutableListOf<SleepEpisode>()
            var epStart = disjointIntervals.first().first
            var epEnd = disjointIntervals.first().second
            var epAsleepMs = epEnd - epStart
            for (i in 1 until disjointIntervals.size) {
                val (s, e) = disjointIntervals[i]
                if (s - epEnd <= EPISODE_GAP_THRESHOLD_MS) {
                    epEnd = maxOf(epEnd, e)
                    epAsleepMs += (e - s)
                } else {
                    episodes += SleepEpisode(epStart, epEnd, (epAsleepMs / 60_000L).coerceAtLeast(0L))
                    epStart = s
                    epEnd = e
                    epAsleepMs = e - s
                }
            }
            episodes += SleepEpisode(epStart, epEnd, (epAsleepMs / 60_000L).coerceAtLeast(0L))

            // 4. Separate episodes that overlap the current rolling 24h window (endEpochMs > window24hStartMs)
            //    from older historical episodes within the 36h freshness window.
            //    Rolling 24h total is derived EXCLUSIVELY from the merged, clipped 24h intervals (preserving true 0.0).
            val inWindowEpisodes = episodes.filter { it.endEpochMs > window24hStartMs }
            val rolling24hTotalHours = rolling24hMinutes / 60.0

            val primaryScope = inWindowEpisodes.ifEmpty { listOf(episodes.last()) }
            val primaryCandidates = primaryScope.filter { it.asleepMinutes >= PRIMARY_SLEEP_MIN_MINUTES }
            val primaryEpisode = primaryCandidates
                .maxWithOrNull(compareBy<SleepEpisode> { it.asleepMinutes }.thenBy { it.endEpochMs })

            val napMinutes = inWindowEpisodes
                .filter { it !== primaryEpisode }
                .sumOf { it.asleepMinutes }

            val anchorEpisode = primaryEpisode ?: primaryScope.maxByOrNull { it.endEpochMs } ?: return null
            val anchorRecord = prioritized
                .filter { rec ->
                    val rStart = rec.startTime.toEpochMilli()
                    val rEnd = minOf(rec.endTime.toEpochMilli(), nowMs)
                    rEnd > anchorEpisode.startEpochMs && rStart < anchorEpisode.endEpochMs
                }
                .maxByOrNull { it.endTime }
                ?: prioritized.maxByOrNull { it.endTime }
                ?: return null

            val endedAtMs = anchorEpisode.endEpochMs
            val offsetSeconds = anchorRecord.endZoneOffset?.totalSeconds
            val primaryHours = primaryEpisode?.hours

            return MappedSleepSummary(
                hours = primaryHours ?: 0.0,
                localDateKey = deriveLocalDateKey(endedAtMs, offsetSeconds, fallbackZoneId),
                endedAtEpochMs = endedAtMs,
                primarySleepHours = primaryHours,
                napHours = napMinutes / 60.0,
                rolling24hTotalHours = rolling24hTotalHours,
                primaryStartEpochMs = primaryEpisode?.startEpochMs,
                primarySourcePackage = anchorRecord.metadata.dataOrigin.packageName.takeIf { it.isNotBlank() },
                episodeCount = primaryScope.size
            )
        }

        /**
         * Merges overlapping [startMs, endMs] intervals into sorted disjoint ranges.
         */
        fun mergeOverlappingIntervals(intervalsMs: List<Pair<Long, Long>>): List<Pair<Long, Long>> {
            val valid = intervalsMs.filter { it.second > it.first }.sortedBy { it.first }
            if (valid.isEmpty()) return emptyList()
            val merged = mutableListOf<Pair<Long, Long>>()
            var curStart = valid.first().first
            var curEnd = valid.first().second
            for (i in 1 until valid.size) {
                val (s, e) = valid[i]
                if (s <= curEnd) {
                    if (e > curEnd) curEnd = e
                } else {
                    merged += curStart to curEnd
                    curStart = s
                    curEnd = e
                }
            }
            merged += curStart to curEnd
            return merged
        }

        /**
         * Merges overlapping [startMs, endMs] sleep intervals so multiple wearables
         * (e.g., a smart ring and a smartwatch) never double-count sleep hours.
         */
        fun mergeOverlappingSleepMinutes(intervalsMs: List<Pair<Long, Long>>): Long {
            val merged = mergeOverlappingIntervals(intervalsMs)
            val totalMs = merged.sumOf { (s, e) -> e - s }
            return (totalMs / 60_000L).coerceAtLeast(0L)
        }
    }

    suspend fun writeWeightKg(
        weightKg: Double,
        measuredAtEpochMs: Long = System.currentTimeMillis(),
        clientRecordId: String? = null
    ): Result<Unit> {
        val client = getClientOrNull()
            ?: return Result.failure(IllegalStateException("Health Connect unavailable."))

        return try {
            val resolvedClientId = clientRecordId?.takeIf { it.isNotBlank() }
                ?: "coremetric_weight_$measuredAtEpochMs"
            val record = buildWeightExportRecord(
                weightKg = weightKg,
                measuredAtEpochMs = measuredAtEpochMs,
                clientRecordId = resolvedClientId,
                zoneId = ZoneId.systemDefault()
            )
            client.insertRecords(listOf(record))
            Result.success(Unit)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    suspend fun writeStepsSample(steps: Int): Result<Unit> {
        if (steps <= 0) {
            return Result.failure(IllegalArgumentException("Steps must be positive."))
        }
        val client = getClientOrNull()
            ?: return Result.failure(IllegalStateException("Health Connect unavailable."))

        return try {
            val zone = ZoneId.systemDefault()
            val today = LocalDate.now(zone)
            val now = Instant.now()
            val startOfToday = today.atStartOfDay(zone).toInstant()
            val start = if (startOfToday.isBefore(now)) startOfToday else now.minus(Duration.ofMinutes(1))
            val startOffset: ZoneOffset = zone.rules.getOffset(start)
            val endOffset: ZoneOffset = zone.rules.getOffset(now)
            val record = StepsRecord(
                count = steps.toLong(),
                startTime = start,
                endTime = now,
                startZoneOffset = startOffset,
                endZoneOffset = endOffset,
                metadata = Metadata.manualEntry(
                    clientRecordId = "coremetric_steps_$today",
                    clientRecordVersion = now.toEpochMilli()
                )
            )
            client.insertRecords(listOf(record))
            Result.success(Unit)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }
}
