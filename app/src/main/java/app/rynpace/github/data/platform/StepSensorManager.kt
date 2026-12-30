package app.rynpace.github.data.platform

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import app.rynpace.github.data.CoreMetricDomain
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

data class StepSensorReadingResult(
    val dailySteps: Int,
    val resetDetected: Boolean = false,
    val gapDays: Int = 0,
    val reanchoredAfterGap: Boolean = false,
    val persistedCheckpoint: Boolean = false
)

class StepSensorManager(
    private val context: Context,
    private val clockMs: () -> Long = { SystemClock.elapsedRealtime() }
) {

    private val sensorManager: SensorManager? =
        context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager

    private val stepCounterSensor: Sensor? =
        sensorManager?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)

    private val prefs by lazy {
        context.getSharedPreferences("coremetric_step_sensor_prefs", Context.MODE_PRIVATE)
    }

    // In-memory state cache to coalesce redundant hardware sensor bursts and avoid writing
    // SharedPreferences on every single step event (Gemini report follow-up #5).
    private val stateLock = Any()
    private var cacheLoaded: Boolean = false
    private var cachedDate: String? = null
    private var cachedBaseline: Int = -1
    private var cachedLastSeen: Int = -1
    private var cachedCompletedSegments: Int = 0
    private var lastPersistedCumulative: Int = -1
    private var lastPersistedElapsedMs: Long = Long.MIN_VALUE
    private var hasDirtyCheckpoint: Boolean = false

    @Volatile
    internal var persistedWriteCountForTest: Int = 0
        private set

    fun hasHardwareStepSensor(): Boolean = stepCounterSensor != null

    fun hasActivityRecognitionPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACTIVITY_RECOGNITION
        ) == PackageManager.PERMISSION_GRANTED
    }

    /**
     * Streams real hardware step counts for the current calendar day using Sensor.TYPE_STEP_COUNTER.
     * Uses [SensorManager.SENSOR_DELAY_NORMAL] with hardware batching latency instead of high-frequency
     * UI polling, suppresses duplicate step emissions, and flushes pending checkpoints on close.
     */
    fun observeHardwareDailySteps(): Flow<Int> = callbackFlow {
        val manager = sensorManager
        val sensor = stepCounterSensor
        if (manager == null || sensor == null || !hasActivityRecognitionPermission()) {
            close()
            return@callbackFlow
        }

        var lastEmittedDailySteps = Int.MIN_VALUE
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val cumulative = event.values.firstOrNull()?.toInt() ?: return
                val today = CoreMetricDomain.todayDateKey()
                val dailySteps = recordCumulativeReading(today, cumulative)
                if (dailySteps != lastEmittedDailySteps) {
                    lastEmittedDailySteps = dailySteps
                    trySend(dailySteps)
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        val sensorThread = HandlerThread("StepSensorThread").apply { start() }
        val sensorHandler = Handler(sensorThread.looper)

        val registered = manager.registerListener(
            listener,
            sensor,
            SensorManager.SENSOR_DELAY_NORMAL,
            HARDWARE_BATCH_LATENCY_US,
            sensorHandler
        )
        if (!registered) {
            sensorThread.quitSafely()
            close()
            return@callbackFlow
        }

        awaitClose {
            manager.unregisterListener(listener)
            flushCheckpoint()
            sensorThread.quitSafely()
        }
    }

    /**
     * Flushes any coalesced in-memory step reading to SharedPreferences immediately
     * (called on lifecycle pause/stop and sensor flow close so no steps are lost).
     */
    fun flushCheckpoint(): Boolean = synchronized(stateLock) {
        if (!cacheLoaded || !hasDirtyCheckpoint) return false
        val date = cachedDate ?: return false
        if (cachedBaseline < 0 || cachedLastSeen < 0) return false
        persistStateLocked(
            dateKey = date,
            baseline = cachedBaseline,
            lastSeen = cachedLastSeen,
            completedSegments = cachedCompletedSegments
        )
        true
    }

    /**
     * Converts a cumulative hardware TYPE_STEP_COUNTER reading into daily steps.
     * - Same day with mid-day reboot/reset (cumulative < lastSeen): banks completed steps from
     *   before the reset into completed_segments_total and resets baseline to 0 so earlier
     *   today steps are preserved (persisted immediately).
     * - Same day normal increments: coalesces redundant readings and checkpoints preferences
     *   only when step delta >= [CHECKPOINT_STEP_DELTA] or elapsed >= [CHECKPOINT_INTERVAL_MS].
     * - Consecutive next day (gapDays == 1): preserves morning steps since yesterday's last reading
     *   (or treats an overnight reboot as baseline = 0), persisted immediately.
     * - Multi-day gap (gapDays > 1) or backward clock jump: re-anchors baseline to the current
     *   cumulative counter so multi-day unattributed steps are never dumped onto today (#104).
     */
    internal fun recordCumulativeReading(todayDateKey: String, cumulative: Int): Int =
        recordCumulativeReadingDetailed(todayDateKey, cumulative).dailySteps

    internal fun recordCumulativeReadingDetailed(
        todayDateKey: String,
        cumulative: Int
    ): StepSensorReadingResult = synchronized(stateLock) {
        ensureCacheLoadedLocked()
        val safeCumulative = cumulative.coerceAtLeast(0)
        val storedDate = cachedDate
        val storedBaseline = cachedBaseline
        val storedLastSeen = cachedLastSeen
        val storedCompletedSegments = cachedCompletedSegments.coerceAtLeast(0)

        // First-ever initialization -> persist immediately
        if (storedDate == null || storedBaseline < 0 || storedLastSeen < 0) {
            updateAndPersistLocked(
                dateKey = todayDateKey,
                baseline = safeCumulative,
                lastSeen = safeCumulative,
                completedSegments = 0,
                forcePersist = true
            )
            return StepSensorReadingResult(dailySteps = 0, persistedCheckpoint = true)
        }

        // Same calendar day
        if (storedDate == todayDateKey) {
            // Redundant identical burst reading -> zero disk writes
            if (safeCumulative == storedLastSeen) {
                return StepSensorReadingResult(
                    dailySteps = (storedCompletedSegments + (safeCumulative - storedBaseline).coerceAtLeast(0))
                        .coerceAtLeast(0),
                    resetDetected = false,
                    gapDays = 0,
                    persistedCheckpoint = false
                )
            }

            return if (safeCumulative < storedLastSeen) {
                // Hardware step counter reset after mid-day reboot (even if safeCumulative >= storedBaseline)
                val priorSegment = (storedLastSeen - storedBaseline).coerceAtLeast(0)
                val updatedCompletedSegments = storedCompletedSegments + priorSegment
                updateAndPersistLocked(
                    dateKey = todayDateKey,
                    baseline = 0,
                    lastSeen = safeCumulative,
                    completedSegments = updatedCompletedSegments,
                    forcePersist = true
                )
                StepSensorReadingResult(
                    dailySteps = (updatedCompletedSegments + safeCumulative).coerceAtLeast(0),
                    resetDetected = true,
                    gapDays = 0,
                    persistedCheckpoint = true
                )
            } else {
                val now = clockMs()
                val deltaSincePersist = (safeCumulative - lastPersistedCumulative).coerceAtLeast(0)
                val elapsedSincePersist = if (lastPersistedElapsedMs == Long.MIN_VALUE) {
                    Long.MAX_VALUE
                } else {
                    (now - lastPersistedElapsedMs).coerceAtLeast(0L)
                }
                val shouldCheckpoint = deltaSincePersist >= CHECKPOINT_STEP_DELTA ||
                    elapsedSincePersist >= CHECKPOINT_INTERVAL_MS

                val persisted = updateAndPersistLocked(
                    dateKey = todayDateKey,
                    baseline = storedBaseline,
                    lastSeen = safeCumulative,
                    completedSegments = storedCompletedSegments,
                    forcePersist = shouldCheckpoint
                )
                StepSensorReadingResult(
                    dailySteps = (storedCompletedSegments + (safeCumulative - storedBaseline).coerceAtLeast(0))
                        .coerceAtLeast(0),
                    resetDetected = false,
                    gapDays = 0,
                    persistedCheckpoint = persisted
                )
            }
        }

        // Different calendar day: calculate exact calendar gap -> persist transition immediately
        val gapDays = computeCalendarGapDays(storedDate, todayDateKey)
        return when {
            gapDays == 1 -> {
                if (safeCumulative >= storedLastSeen) {
                    val newBaseline = storedLastSeen
                    updateAndPersistLocked(
                        dateKey = todayDateKey,
                        baseline = newBaseline,
                        lastSeen = safeCumulative,
                        completedSegments = 0,
                        forcePersist = true
                    )
                    StepSensorReadingResult(
                        dailySteps = (safeCumulative - newBaseline).coerceAtLeast(0),
                        resetDetected = false,
                        gapDays = 1,
                        persistedCheckpoint = true
                    )
                } else {
                    // Overnight reboot across midnight rollover
                    updateAndPersistLocked(
                        dateKey = todayDateKey,
                        baseline = 0,
                        lastSeen = safeCumulative,
                        completedSegments = 0,
                        forcePersist = true
                    )
                    StepSensorReadingResult(
                        dailySteps = safeCumulative,
                        resetDetected = true,
                        gapDays = 1,
                        persistedCheckpoint = true
                    )
                }
            }
            else -> {
                // Multi-day gap (> 1 day) or backward clock jump (< 0) or invalid stored date:
                // re-anchor cleanly at current cumulative reading instead of dumping missed days onto today.
                updateAndPersistLocked(
                    dateKey = todayDateKey,
                    baseline = safeCumulative,
                    lastSeen = safeCumulative,
                    completedSegments = 0,
                    forcePersist = true
                )
                StepSensorReadingResult(
                    dailySteps = 0,
                    resetDetected = safeCumulative < storedLastSeen,
                    gapDays = gapDays ?: 0,
                    reanchoredAfterGap = true,
                    persistedCheckpoint = true
                )
            }
        }
    }

    private fun ensureCacheLoadedLocked() {
        if (cacheLoaded) return
        cachedDate = prefs.getString(KEY_BASELINE_DATE, null)
        cachedBaseline = prefs.getInt(KEY_BASELINE_VALUE, -1)
        cachedLastSeen = prefs.getInt(KEY_LAST_SEEN_CUMULATIVE, -1)
        cachedCompletedSegments = prefs.getInt(KEY_COMPLETED_SEGMENTS_TOTAL, 0).coerceAtLeast(0)
        lastPersistedCumulative = cachedLastSeen
        lastPersistedElapsedMs = if (cachedDate != null) clockMs() else Long.MIN_VALUE
        hasDirtyCheckpoint = false
        cacheLoaded = true
    }

    private fun updateAndPersistLocked(
        dateKey: String,
        baseline: Int,
        lastSeen: Int,
        completedSegments: Int,
        forcePersist: Boolean
    ): Boolean {
        cachedDate = dateKey
        cachedBaseline = baseline.coerceAtLeast(0)
        cachedLastSeen = lastSeen.coerceAtLeast(0)
        cachedCompletedSegments = completedSegments.coerceAtLeast(0)
        if (forcePersist) {
            persistStateLocked(
                dateKey = dateKey,
                baseline = cachedBaseline,
                lastSeen = cachedLastSeen,
                completedSegments = cachedCompletedSegments
            )
            return true
        }
        hasDirtyCheckpoint = true
        return false
    }

    private fun persistStateLocked(
        dateKey: String,
        baseline: Int,
        lastSeen: Int,
        completedSegments: Int
    ) {
        prefs.edit {
            putString(KEY_BASELINE_DATE, dateKey)
            putInt(KEY_BASELINE_VALUE, baseline.coerceAtLeast(0))
            putInt(KEY_LAST_SEEN_CUMULATIVE, lastSeen.coerceAtLeast(0))
            putInt(KEY_COMPLETED_SEGMENTS_TOTAL, completedSegments.coerceAtLeast(0))
        }
        lastPersistedCumulative = lastSeen.coerceAtLeast(0)
        lastPersistedElapsedMs = clockMs()
        hasDirtyCheckpoint = false
        persistedWriteCountForTest++
    }

    private fun computeCalendarGapDays(fromDateKey: String, toDateKey: String): Int? = try {
        val from = LocalDate.parse(fromDateKey)
        val to = LocalDate.parse(toDateKey)
        ChronoUnit.DAYS.between(from, to).toInt()
    } catch (_: Exception) {
        null
    }

    companion object {
        private const val KEY_BASELINE_DATE = "baseline_date"
        private const val KEY_BASELINE_VALUE = "baseline_value"
        private const val KEY_LAST_SEEN_CUMULATIVE = "last_seen_cumulative"
        private const val KEY_COMPLETED_SEGMENTS_TOTAL = "completed_segments_total"

        /** Hardware sensor FIFO batching interval (2 seconds) for low-power step delivery. */
        internal const val HARDWARE_BATCH_LATENCY_US = 2_000_000
        /** Minimum same-day step increment before checkpointing SharedPreferences. */
        internal const val CHECKPOINT_STEP_DELTA = 25
        /** Maximum elapsed time before checkpointing a dirty same-day step increment. */
        internal const val CHECKPOINT_INTERVAL_MS = 30_000L
    }
}
