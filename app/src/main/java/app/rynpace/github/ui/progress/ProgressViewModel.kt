package app.rynpace.github.ui.progress

import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.CoreMetricRepository
import app.rynpace.github.data.CsvExportHelper
import app.rynpace.github.data.CsvExportScope
import app.rynpace.github.data.UnifiedFitnessIntelligence
import app.rynpace.github.data.local.BiometricLogEntity
import app.rynpace.github.data.local.ProgressPhotoEntity
import app.rynpace.github.data.platform.BackupRestoreManager
import app.rynpace.github.data.preferences.LengthUnit
import app.rynpace.github.data.preferences.UnitFormatters
import app.rynpace.github.data.preferences.WeightUnit
import android.os.SystemClock
import app.rynpace.github.ui.components.BoundedUndoQueue
import app.rynpace.github.ui.components.PendingUndoEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

data class ChartPoint(
    val label: String,
    val value: Float,
    // Display labels can repeat for multiple workouts on the same day.
    val recordKey: String = label,
    val recorded: Boolean = true
)

data class ExercisePrRecord(
    val exerciseName: String,
    val bestEstimated1RmKg: Double,
    val bestWeightKg: Double,
    val bestReps: Int
)

data class ActivityHeatmapDay(
    val dateKey: String,
    val intensity: Int, // 0..4
    val summary: String,
    val stepMark: String = ""
)

data class MuscleWeeklyVolume(
    val muscleGroup: String,
    val workingSets7d: Int,
    val mevTarget: Int,
    val optimalMax: Int,
    val mrvCap: Int
)

data class ProgressUiState(
    val currentStepGoal: Int? = null,
    val totalSessions: Int = 0,
    val totalSets: Int = 0,
    val totalVolumeKg: Double = 0.0,
    val avgDailyCalories: Int = 0,
    val hasNutritionTargets: Boolean = false,
    val calorieTarget: Int? = null,
    val calorieSeriesKcal: List<ChartPoint> = emptyList(),
    val personalRecords: List<ExercisePrRecord> = emptyList(),
    // Weekly hypertrophy volume landmarks (sets per muscle group over last 7 days)
    val weeklyMuscleVolumes: List<MuscleWeeklyVolume> = emptyList(),
    // Biometrics & full tape measurements
    val biometrics: List<BiometricLogEntity> = emptyList(),
    val latestWeightKg: Double? = null,
    val latestBodyFatPct: Double? = null,
    val weightWeeklyRateKg: Double? = null,
    // 91-day (13 weeks) activity consistency heatmap
    val activityHeatmap90Days: List<ActivityHeatmapDay> = emptyList(),
    // Visual progress photos
    val progressPhotos: List<ProgressPhotoEntity> = emptyList()
)

data class BiometricFormInput(
    val weight: String = "",
    val bodyFat: String = "",
    val waist: String = "",
    val chest: String = "",
    val arms: String = "",
    val thighs: String = "",
    val shoulders: String = "",
    val rhr: String = "",
    val sleep: String = "",
    val notes: String = ""
)

data class BiometricValidatedValues(
    val weightKg: Double?,
    val bodyFatPct: Double?,
    val waistCm: Double?,
    val chestCm: Double?,
    val armsCm: Double?,
    val thighsCm: Double?,
    val shouldersCm: Double?,
    val restingHrBpm: Int?,
    val sleepHours: Double?,
    val notes: String
)

data class BiometricFormValidationResult(
    val values: BiometricValidatedValues? = null,
    val fieldErrors: Map<String, String> = emptyMap(),
    val generalError: String? = null
) {
    val isValid: Boolean
        get() = values != null && fieldErrors.isEmpty() && generalError == null
}

/**
 * Strict biometric form validation (#117):
 * - Validates every non-blank numeric field (supporting '.' and ',' decimal separators).
 * - Rejects mixed valid + invalid submissions instead of silently dropping malformed values.
 * - Requires at least one valid measurement before allowing persistence.
 */
object BiometricFormValidator {
    private fun parseOptionalDecimal(raw: String): Pair<Double?, Boolean> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null to true
        val normalized = trimmed.replace(",", ".")
        val parsed = normalized.toDoubleOrNull()
        if (parsed == null || !parsed.isFinite()) return null to false
        return parsed to true
    }

    private fun parseOptionalInt(raw: String): Pair<Int?, Boolean> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null to true
        val parsed = trimmed.toIntOrNull()
        if (parsed == null) return null to false
        return parsed to true
    }

    fun validate(
        input: BiometricFormInput,
        weightUnit: WeightUnit,
        lengthUnit: LengthUnit
    ): BiometricFormValidationResult {
        val errors = linkedMapOf<String, String>()

        val (weightDisplay, weightOk) = parseOptionalDecimal(input.weight)
        val weightKg = when {
            !weightOk -> {
                errors["weight"] = "Enter a valid number"
                null
            }
            weightDisplay != null -> {
                val kg = UnitFormatters.displayToKg(weightDisplay, weightUnit)
                if (kg !in 20.0..400.0) {
                    val minD = UnitFormatters.kgToDisplay(20.0, weightUnit).toInt()
                    val maxD = UnitFormatters.kgToDisplay(400.0, weightUnit).toInt()
                    errors["weight"] = "Must be $minD–$maxD ${weightUnit.label}"
                    null
                } else kg
            }
            else -> null
        }

        val (bfVal, bfOk) = parseOptionalDecimal(input.bodyFat)
        val bodyFatPct = when {
            !bfOk -> {
                errors["bodyFat"] = "Enter a valid number"
                null
            }
            bfVal != null && bfVal !in 2.0..75.0 -> {
                errors["bodyFat"] = "Must be 2–75%"
                null
            }
            else -> bfVal
        }

        fun validateLength(fieldKey: String, raw: String, minCm: Double, maxCm: Double): Double? {
            val (displayVal, ok) = parseOptionalDecimal(raw)
            if (!ok) {
                errors[fieldKey] = "Enter a valid number"
                return null
            }
            if (displayVal == null) return null
            val cm = UnitFormatters.displayToCm(displayVal, lengthUnit)
            if (cm !in minCm..maxCm) {
                val minD = UnitFormatters.cmToDisplay(minCm, lengthUnit).toInt()
                val maxD = UnitFormatters.cmToDisplay(maxCm, lengthUnit).toInt()
                errors[fieldKey] = "Must be $minD–$maxD ${lengthUnit.label}"
                return null
            }
            return cm
        }

        val waistCm = validateLength("waist", input.waist, 30.0, 250.0)
        val chestCm = validateLength("chest", input.chest, 40.0, 250.0)
        val armsCm = validateLength("arms", input.arms, 12.0, 100.0)
        val thighsCm = validateLength("thighs", input.thighs, 25.0, 150.0)
        val shouldersCm = validateLength("shoulders", input.shoulders, 50.0, 250.0)

        val (rhrVal, rhrOk) = parseOptionalInt(input.rhr)
        val restingHrBpm = when {
            !rhrOk -> {
                errors["rhr"] = "Enter a whole number"
                null
            }
            rhrVal != null && rhrVal !in 25..220 -> {
                errors["rhr"] = "Must be 25–220 bpm"
                null
            }
            else -> rhrVal
        }

        val (sleepVal, sleepOk) = parseOptionalDecimal(input.sleep)
        val sleepHours = when {
            !sleepOk -> {
                errors["sleep"] = "Enter a valid number"
                null
            }
            sleepVal != null && sleepVal !in 0.25..24.0 -> {
                errors["sleep"] = "Must be 0.25–24 hrs"
                null
            }
            else -> sleepVal
        }

        if (errors.isNotEmpty()) {
            return BiometricFormValidationResult(
                values = null,
                fieldErrors = errors,
                generalError = "Fix highlighted fields before saving."
            )
        }

        val hasAnyMetric = weightKg != null || bodyFatPct != null || waistCm != null ||
            chestCm != null || armsCm != null || thighsCm != null ||
            shouldersCm != null || restingHrBpm != null || sleepHours != null
        if (!hasAnyMetric) {
            return BiometricFormValidationResult(
                values = null,
                fieldErrors = emptyMap(),
                generalError = "Enter at least one valid biometric measurement."
            )
        }

        return BiometricFormValidationResult(
            values = BiometricValidatedValues(
                weightKg = weightKg,
                bodyFatPct = bodyFatPct,
                waistCm = waistCm,
                chestCm = chestCm,
                armsCm = armsCm,
                thighsCm = thighsCm,
                shouldersCm = shouldersCm,
                restingHrBpm = restingHrBpm,
                sleepHours = sleepHours,
                notes = input.notes.trim()
            )
        )
    }
}

/** Whole category names only. A lateral deltoid is not a lat and an abductor is not an ab. */
internal fun normalizeMuscleBucket(raw: String): String =
    when (raw.trim().lowercase().replace('-', ' ').replace('_', ' ').replace(Regex(" +"), " ")) {
        "chest", "pec", "pecs", "pectorals", "upper chest", "lower chest" -> "Chest"
        "back", "upper back", "lower back", "mid back", "lat", "lats", "latissimus dorsi",
        "trap", "traps", "trapezius", "rhomboids" -> "Back"
        "leg", "legs", "quads", "quad", "quadriceps", "hamstring", "hamstrings", "glutes", "glute",
        "calf", "calves", "abductor", "abductors", "hip abductors", "adductors", "hip adductors" -> "Legs"
        "shoulder", "shoulders", "delts", "delt", "deltoid", "deltoids", "lateral delts",
        "lateral deltoids", "rear delts", "front delts", "side delts", "lateral delt", "lateral deltoid" -> "Shoulders"
        "arm", "arms", "biceps", "bicep", "triceps", "tricep", "forearms", "forearm" -> "Arms"
        "ab", "abs", "abdominals", "abdominal", "core", "obliques", "oblique", "rectus abdominis" -> "Core"
        else -> "Full Body / Other"
    }

/** Keep unsaved measurements only for this process. Never put them in a saved-state bundle. */
internal class MeasurementDraft {
    val weight = androidx.compose.runtime.mutableStateOf("")
    val bodyFat = androidx.compose.runtime.mutableStateOf("")
    val waist = androidx.compose.runtime.mutableStateOf("")
    val chest = androidx.compose.runtime.mutableStateOf("")
    val arms = androidx.compose.runtime.mutableStateOf("")
    val thighs = androidx.compose.runtime.mutableStateOf("")
    val shoulders = androidx.compose.runtime.mutableStateOf("")
    val rhr = androidx.compose.runtime.mutableStateOf("")
    val sleep = androidx.compose.runtime.mutableStateOf("")
    val notes = androidx.compose.runtime.mutableStateOf("")
}

class ProgressViewModel(
    private val repository: CoreMetricRepository,
    deleteUndoWindowMs: Long = BoundedUndoQueue.DEFAULT_UNDO_WINDOW_MS,
    wallClockNowMs: () -> Long = { System.currentTimeMillis() },
    monotonicNowMs: () -> Long = { SystemClock.elapsedRealtime() }
) : ViewModel() {
    internal fun statsFor(period: StatsPeriod) = repository.stats(period)
    internal val today = MutableStateFlow(java.time.LocalDate.now())
    internal var measurementDraft: MeasurementDraft? = null

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val biometricUndoQueue = BoundedUndoQueue<BiometricLogEntity>(
        scope = viewModelScope,
        windowMs = deleteUndoWindowMs,
        wallClockNowMs = wallClockNowMs,
        monotonicNowMs = monotonicNowMs
    )
    val pendingDeletedBiometrics: StateFlow<List<PendingUndoEntry<BiometricLogEntity>>> =
        biometricUndoQueue.entries

    fun consumeStatusMessage() {
        _statusMessage.value = null
    }

    private val _todayKeyFlow = MutableStateFlow(CoreMetricDomain.todayDateKey())
    private val biometricSaveInFlight = AtomicBoolean(false)

    fun refreshDateIfChanged() {
        today.value = java.time.LocalDate.now()
        val live = CoreMetricDomain.todayDateKey()
        if (_todayKeyFlow.value != live) {
            _todayKeyFlow.value = live
        }
    }

    // Only the 91-day heatmap and its final week consume diary energy.
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val energy = _todayKeyFlow.flatMapLatest { end ->
        repository.observeDailyEnergy(CoreMetricDomain.shiftDateKey(end, -90), end)
    }.distinctUntilChanged()

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val stepHistory = _todayKeyFlow.flatMapLatest { end ->
        combine(repository.observeStepRange(CoreMetricDomain.shiftDateKey(end, -90), end),
            repository.observeStepsForDate(end)) { rows, current -> rows to current.goalSteps }
    }

    private val baseFlow = combine(
        repository.observeWorkouts(),
        energy,
        repository.observeConfiguredNutritionProfile(),
        repository.observeBiometrics()
    ) { workouts, foodLogs, profile, biometrics ->
        BaseTuple(workouts, foodLogs, profile, biometrics)
    }

    val uiState: StateFlow<ProgressUiState> = combine(
        baseFlow,
        repository.observeProgressPhotos(),
        repository.observeCardioSessions(),
        stepHistory,
        _todayKeyFlow
    ) { base, photos, cardioSessions, (stepLogs, currentGoal), today ->
        val chronologicalWorkouts = base.workouts.sortedBy { it.session.startedAtEpochMs }
        val workingSets = chronologicalWorkouts
            .flatMap { it.sets }
            .filter(UnifiedFitnessIntelligence::isCompletedWorkingSet)
        val prList = workingSets
            .groupBy { it.exerciseName }
            .mapNotNull { (exName, exSets) ->
                val bestSet = exSets.maxByOrNull { CoreMetricDomain.estimateOneRepMaxKg(it.weightKg, it.reps) }
                    ?: return@mapNotNull null
                val est1Rm = CoreMetricDomain.estimateOneRepMaxKg(bestSet.weightKg, bestSet.reps)
                if (est1Rm <= 0.0) null
                else ExercisePrRecord(
                    exerciseName = exName,
                    bestEstimated1RmKg = est1Rm,
                    bestWeightKg = exSets.maxOf { it.weightKg },
                    bestReps = exSets.maxOf { it.reps }
                )
            }
            .sortedByDescending { it.bestEstimated1RmKg }

        val dailyCaloriesMap = base.foodLogs.filter { it.incomplete == 0 }.associate { it.dateKey to it.calories }

        val last7Days = (-6..0).map { offset -> CoreMetricDomain.shiftDateKey(today, offset) }
        val caloriePoints = last7Days.map { dateKey ->
            ChartPoint(
                label = CoreMetricDomain.shortDateLabel(dateKey),
                recordKey = dateKey,
                recorded = dateKey in dailyCaloriesMap,
                value = (dailyCaloriesMap[dateKey] ?: 0.0).toFloat()
            )
        }
        val loggedDays = caloriePoints.filter { it.recorded }
        val avgCalories = if (loggedDays.isEmpty()) 0
        else (loggedDays.sumOf { it.value.toDouble() } / loggedDays.size).toInt()

        // Sort & deduplicate weigh-ins by calendar dateKey (latest entry per day) so backfilled/imported logs chart accurately
        val dailyWeightsChronological = base.biometrics
            .filter { it.weightKg != null }
            .groupBy { it.dateKey }
            .values
            .map { dayList -> dayList.maxByOrNull { it.recordedAtEpochMs } ?: dayList.last() }
            .sortedBy { it.dateKey }

        // Linear regression weight rate (kg/week) across recent unique calendar weigh-in days
        val recentDailyWeights = dailyWeightsChronological.takeLast(14)

        val weightWeeklyRateKg: Double? = if (recentDailyWeights.size >= 2) {
            val dayNumbers = recentDailyWeights.mapNotNull { entry ->
                val weight = entry.weightKg ?: return@mapNotNull null
                CoreMetricDomain.dateKeyToEpochDay(entry.dateKey)?.let { day -> day to weight }
            }
            if (dayNumbers.size >= 2) {
                val firstDay = dayNumbers.first().first
                val spanDays = (dayNumbers.last().first - firstDay).toDouble()
                if (spanDays >= 1.0) {
                    val xs = dayNumbers.map { (it.first - firstDay).toDouble() }
                    val ys = dayNumbers.map { it.second }
                    val meanX = xs.average()
                    val meanY = ys.average()
                    var num = 0.0
                    var den = 0.0
                    for (i in xs.indices) {
                        val dx = xs[i] - meanX
                        num += dx * (ys[i] - meanY)
                        den += dx * dx
                    }
                    if (den > 1e-6) (num / den) * 7.0 else null
                } else null
            } else null
        } else null

        // 91-day (13-week) activity consistency heatmap combining strength, cardio, nutrition, steps
        val workoutDates = base.workouts.map { it.session.dateKey }.toSet()
        val cardioDates = cardioSessions.map { it.dateKey }.toSet()
        // Incomplete food notes are still activity, even when energy is unknown.
        val foodDates = base.foodLogs.map { it.dateKey }.toSet()
        val stepsByDate = stepLogs.associateBy { it.dateKey }

        val heatmap90 = (-90..0).map { offset ->
            val dk = CoreMetricDomain.shiftDateKey(today, offset)
            var score = 0
            val parts = mutableListOf<String>()
            if (dk in workoutDates) {
                score += 2
                parts.add("Strength workout")
            }
            if (dk in cardioDates) {
                score += 1
                parts.add("Cardio")
            }
            if (dk in foodDates) {
                score += 1
                parts.add("Nutrition logged")
            }
            val step = stepsByDate[dk]
            val goal = step?.goalSteps?.takeIf { it > 0 } ?: currentGoal
            val mark = when {
                step == null -> "·"
                step.steps == 0 -> "0"
                goal <= 0 -> "?"
                step.steps >= goal -> "✓"
                else -> "–"
            }
            if (mark == "✓") score++
            parts.add(stepLabel(step, currentGoal))
            ActivityHeatmapDay(
                dateKey = dk,
                intensity = score.coerceIn(0, 4),
                summary = parts.joinToString(" • "),
                stepMark = mark
            )
        }

        val last7Set = last7Days.toSet()
        val workingSetsByMuscle = mutableMapOf<String, Int>()
        base.workouts
            .filter { it.session.dateKey in last7Set }
            .flatMap { it.sets }
            .filter(UnifiedFitnessIntelligence::isCompletedWorkingSet)
            .forEach { set ->
                val bucket = normalizeMuscleBucket(set.muscleGroup)
                workingSetsByMuscle[bucket] = (workingSetsByMuscle[bucket] ?: 0) + 1
            }

        val weeklyVolumes = listOf(
            MuscleWeeklyVolume("Chest", workingSetsByMuscle["Chest"] ?: 0, mevTarget = 8, optimalMax = 16, mrvCap = 20),
            MuscleWeeklyVolume("Back", workingSetsByMuscle["Back"] ?: 0, mevTarget = 10, optimalMax = 18, mrvCap = 22),
            MuscleWeeklyVolume("Legs", workingSetsByMuscle["Legs"] ?: 0, mevTarget = 8, optimalMax = 16, mrvCap = 20),
            MuscleWeeklyVolume("Shoulders", workingSetsByMuscle["Shoulders"] ?: 0, mevTarget = 8, optimalMax = 16, mrvCap = 20),
            MuscleWeeklyVolume("Arms", workingSetsByMuscle["Arms"] ?: 0, mevTarget = 6, optimalMax = 14, mrvCap = 18),
            MuscleWeeklyVolume("Core", workingSetsByMuscle["Core"] ?: 0, mevTarget = 6, optimalMax = 12, mrvCap = 16),
            MuscleWeeklyVolume("Full Body / Other", workingSetsByMuscle["Full Body / Other"] ?: 0, mevTarget = 4, optimalMax = 10, mrvCap = 16)
        )

        ProgressUiState(
            currentStepGoal = currentGoal,
            totalSessions = base.workouts.size,
            totalSets = workingSets.size,
            totalVolumeKg = base.workouts.sumOf { it.volume },
            avgDailyCalories = avgCalories,
            hasNutritionTargets = base.profile != null,
            calorieTarget = base.profile?.calorieTarget,
            calorieSeriesKcal = caloriePoints,
            personalRecords = prList,
            weeklyMuscleVolumes = weeklyVolumes,
            biometrics = base.biometrics,
            latestWeightKg = dailyWeightsChronological.lastOrNull()?.weightKg,
            latestBodyFatPct = base.biometrics.firstOrNull { it.bodyFatPct != null }?.bodyFatPct,
            weightWeeklyRateKg = weightWeeklyRateKg,
            activityHeatmap90Days = heatmap90,
            progressPhotos = photos
        )
    }.flowOn(kotlinx.coroutines.Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ProgressUiState()
    )

    private data class BaseTuple(
        val workouts: List<app.rynpace.github.data.local.WorkoutSessionWithSets>,
        val foodLogs: List<app.rynpace.github.data.local.DailyFoodEnergy>,
        val profile: app.rynpace.github.data.local.NutritionProfileEntity?,
        val biometrics: List<BiometricLogEntity>
    )

    /**
     * Persists a pre-validated biometric record and returns the outcome only after
     * repository persistence completes (#117). Guards against duplicate in-flight saves.
     */
    suspend fun saveBiometric(values: BiometricValidatedValues): Result<Long> {
        if (!biometricSaveInFlight.compareAndSet(false, true)) {
            return Result.failure(IllegalStateException("A biometric save is already in progress."))
        }
        return try {
            val rowId = repository.addBiometricLog(
                BiometricLogEntity(
                    dateKey = CoreMetricDomain.todayDateKey(),
                    weightKg = values.weightKg,
                    bodyFatPct = values.bodyFatPct,
                    waistCm = values.waistCm,
                    chestCm = values.chestCm,
                    armsCm = values.armsCm,
                    thighsCm = values.thighsCm,
                    shouldersCm = values.shouldersCm,
                    restingHrBpm = values.restingHrBpm,
                    sleepHours = values.sleepHours,
                    notes = values.notes.trim()
                )
            )
            Result.success(rowId)
        } catch (ce: CancellationException) {
            if (!currentCoroutineContext().isActive) throw ce
            Result.failure(ce)
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            biometricSaveInFlight.set(false)
        }
    }

    /**
     * Validates raw form input and persists only when all filled fields are valid (#117).
     */
    suspend fun validateAndSaveBiometric(
        input: BiometricFormInput,
        weightUnit: WeightUnit,
        lengthUnit: LengthUnit
    ): Result<Long> {
        val validation = BiometricFormValidator.validate(input, weightUnit, lengthUnit)
        val valid = validation.values
            ?: return Result.failure(
                IllegalArgumentException(validation.generalError ?: "Invalid biometric measurements.")
            )
        return saveBiometric(valid)
    }

    fun logBiometric(
        weightKg: Double?,
        bodyFatPct: Double?,
        waistCm: Double?,
        chestCm: Double?,
        armsCm: Double?,
        thighsCm: Double?,
        shouldersCm: Double?,
        restingHrBpm: Int?,
        sleepHours: Double?,
        notes: String
    ) {
        if (weightKg == null && bodyFatPct == null && waistCm == null && chestCm == null &&
            armsCm == null && thighsCm == null && shouldersCm == null && restingHrBpm == null && sleepHours == null
        ) {
            return
        }
        viewModelScope.launch {
            saveBiometric(
                BiometricValidatedValues(
                    weightKg = weightKg,
                    bodyFatPct = bodyFatPct,
                    waistCm = waistCm,
                    chestCm = chestCm,
                    armsCm = armsCm,
                    thighsCm = thighsCm,
                    shouldersCm = shouldersCm,
                    restingHrBpm = restingHrBpm,
                    sleepHours = sleepHours,
                    notes = notes.trim()
                )
            )
        }
    }

    fun deleteBiometric(id: Long) {
        viewModelScope.launch {
            deleteBiometricSuspend(id)
        }
    }

    suspend fun deleteBiometricSuspend(id: Long): PendingUndoEntry<BiometricLogEntity>? {
        val removed = try {
            repository.takeAndDeleteBiometricLog(id)
        } catch (e: CancellationException) {
            throw e
        } catch (err: Throwable) {
            _statusMessage.value = "Could not delete biometric log (${err.localizedMessage ?: "storage error"})."
            return null
        } ?: return null
        val label = "Deleted biometric entry (${CoreMetricDomain.formatDisplayDate(removed.dateKey)})"
        return biometricUndoQueue.enqueue(label = label, payload = removed)
    }

    fun undoBiometricDeletion(token: Long? = null) {
        viewModelScope.launch {
            undoBiometricDeletionSuspend(token)
        }
    }

    suspend fun undoBiometricDeletionSuspend(token: Long? = null): Boolean {
        val outcome = biometricUndoQueue.undo(token) { entry ->
            repository.restoreBiometricLog(entry)
        }
        return outcome.fold(
            onSuccess = { restored ->
                if (restored != null) {
                    _statusMessage.value = "Restored biometric entry (${CoreMetricDomain.formatDisplayDate(restored.payload.dateKey)})."
                    true
                } else {
                    false
                }
            },
            onFailure = { err ->
                _statusMessage.value = "Could not restore biometric entry (${err.localizedMessage ?: "storage error"})."
                false
            }
        )
    }

    fun dismissBiometricUndo(token: Long? = null) {
        viewModelScope.launch {
            biometricUndoQueue.dismiss(token)
        }
    }

    fun addProgressPhoto(filePath: String, pose: String, weightKg: Double?, note: String) {
        viewModelScope.launch {
            repository.addProgressPhoto(
                ProgressPhotoEntity(
                    dateKey = CoreMetricDomain.todayDateKey(),
                    filePath = filePath,
                    pose = pose,
                    weightKg = weightKg,
                    note = note.trim()
                )
            )
        }
    }

    /**
     * Replaces an unavailable or outdated photo record with a newly copied app-managed file (#38, #165),
     * running filesystem canonicalization and old-file cleanup off the main thread.
     */
    suspend fun replaceProgressPhotoFileConfirmed(
        photo: ProgressPhotoEntity,
        newManagedFilePath: String,
        context: Context? = null,
        ioDispatcher: kotlinx.coroutines.CoroutineDispatcher = kotlinx.coroutines.Dispatchers.IO
    ): Boolean {
        val isNewManaged = kotlinx.coroutines.withContext(ioDispatcher) {
            BackupRestoreManager.isManagedProgressPhotoPath(context, newManagedFilePath)
        }
        if (!isNewManaged) {
            return false
        }
        repository.addProgressPhoto(photo.copy(filePath = newManagedFilePath))
        if (photo.filePath.isNotBlank() && photo.filePath != newManagedFilePath) {
            kotlinx.coroutines.withContext(ioDispatcher) {
                BackupRestoreManager.retireUnreferencedPhotos(repository.database, context, listOf(photo.filePath))
            }
        }
        return true
    }

    fun replaceProgressPhotoFile(
        photo: ProgressPhotoEntity,
        newManagedFilePath: String,
        context: Context? = null
    ) {
        viewModelScope.launch {
            replaceProgressPhotoFileConfirmed(photo, newManagedFilePath, context)
        }
    }

    /**
     * Deletes the progress photo DB row and ONLY deletes the backing file when it resides
     * inside CoreMetric's app-managed `progress_photos` directory (#165), performing all
     * filesystem checks and deletion off the main thread.
     */
    suspend fun deleteProgressPhotoConfirmed(
        photo: ProgressPhotoEntity,
        context: Context? = null,
        ioDispatcher: kotlinx.coroutines.CoroutineDispatcher = kotlinx.coroutines.Dispatchers.IO
    ): Boolean {
        repository.deleteProgressPhoto(photo.id)
        if (photo.filePath.isBlank()) return false
        return kotlinx.coroutines.withContext(ioDispatcher) {
            BackupRestoreManager.retireUnreferencedPhotos(repository.database, context, listOf(photo.filePath))
        }
    }

    suspend fun deleteProgressPhotoChecked(
        photo: ProgressPhotoEntity,
        context: Context? = null,
        ioDispatcher: kotlinx.coroutines.CoroutineDispatcher = kotlinx.coroutines.Dispatchers.IO
    ): Result<Boolean> {
        return try {
            val fileDeleted = deleteProgressPhotoConfirmed(photo, context, ioDispatcher)
            Result.success(fileDeleted)
        } catch (e: CancellationException) {
            throw e
        } catch (err: Throwable) {
            Result.failure(err)
        }
    }

    fun deleteProgressPhoto(
        photo: ProgressPhotoEntity,
        context: Context? = null,
        onResult: ((Result<Boolean>) -> Unit)? = null
    ) {
        viewModelScope.launch {
            val res = deleteProgressPhotoChecked(photo, context)
            res.fold(
                onSuccess = {
                    _statusMessage.value = "Removed ${photo.pose} progress photo."
                },
                onFailure = { err ->
                    _statusMessage.value = "Could not delete progress photo (${err.localizedMessage ?: "storage error"})."
                }
            )
            onResult?.invoke(res)
        }
    }

    suspend fun buildCsvExport(scope: CsvExportScope): String {
        val workouts = repository.getWorkoutsOnce()
        val foodLogs = repository.getAllFoodLogsOnce()
        val biometrics = repository.getAllBiometricsOnce()
        val cardio = repository.getAllCardioSessionsOnce()
        return CsvExportHelper.buildCsvContent(scope, workouts, foodLogs, biometrics, cardio)
    }

    internal suspend fun preview(filter: ReportFilter, prefs: app.rynpace.github.data.preferences.UserPreferences) =
        repository.report(filter, prefs)

    suspend fun buildCoachPtReport(weightUnit: WeightUnit): String = preview(
        ReportFilter(StatsPeriod.ending(java.time.LocalDate.now(), 28)),
        app.rynpace.github.data.preferences.UserPreferences(weightUnit = weightUnit)
    ).text

    companion object {
        fun factory(repository: CoreMetricRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return ProgressViewModel(repository) as T
                }
            }
    }
}
