package app.rynpace.github.ui.workout

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.CoreMetricRepository
import app.rynpace.github.data.ExerciseTemplate
import app.rynpace.github.data.MuscleRecoveryStatus
import app.rynpace.github.data.RoutineExerciseSpec
import app.rynpace.github.data.UnifiedFitnessIntelligence
import app.rynpace.github.data.local.CardioSessionEntity
import app.rynpace.github.data.local.CustomExerciseEntity
import app.rynpace.github.data.local.InjuryPainLogEntity
import app.rynpace.github.data.local.WorkoutRoutineEntity
import app.rynpace.github.data.local.WorkoutSessionEntity
import app.rynpace.github.data.local.WorkoutSessionWithSets
import app.rynpace.github.data.local.WorkoutSetEntity
import app.rynpace.github.data.preferences.UnitFormatters
import app.rynpace.github.data.preferences.AvatarGender
import app.rynpace.github.data.preferences.DistanceUnit
import app.rynpace.github.data.preferences.UserPreferencesRepository
import app.rynpace.github.data.preferences.WeightUnit
import kotlin.math.roundToInt
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Locale
import java.util.UUID
import kotlin.math.abs

interface WorkoutClock {
    fun wallTimeMs(): Long
    fun elapsedRealtimeMs(): Long
}

object SystemWorkoutClock : WorkoutClock {
    override fun wallTimeMs(): Long = System.currentTimeMillis()
    override fun elapsedRealtimeMs(): Long = SystemClock.elapsedRealtime()
}

enum class DurationAnomalyReason {
    UNUSUALLY_LONG,
    CLOCK_MOVED_BACKWARD
}

data class ElapsedDurationEvaluation(
    val resolvedMinutes: Int,
    val suggestedMinutes: Int,
    val isAnomalous: Boolean,
    val reason: DurationAnomalyReason? = null,
    val message: String? = null
)

data class DurationAnomalyPrompt(
    val detectedMinutes: Int,
    val suggestedMinutes: Int,
    val reason: DurationAnomalyReason,
    val message: String,
    val includeUncheckedSets: Boolean,
    val weightUnit: WeightUnit
)

object WorkoutDraftMath {
    const val MAX_NORMAL_WORKOUT_MINUTES = 180
    private val COMPLETE_NUMBER_REGEX = Regex("^\\d+([.,]\\d+)?$")

    fun isCompleteNumericWeight(raw: String): Boolean =
        COMPLETE_NUMBER_REGEX.matches(raw.trim())

    fun parseCompleteWeightToKg(raw: String, unit: WeightUnit): Double? {
        val trimmed = raw.trim()
        if (!isCompleteNumericWeight(trimmed)) return null
        val value = trimmed.replace(",", ".").toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 } ?: return null
        return UnitFormatters.displayToKg(value, unit)
    }

    fun parseLenientWeightToKg(raw: String, unit: WeightUnit): Double? {
        val normalized = raw.trim().replace(",", ".")
        val value = normalized.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 } ?: return null
        return UnitFormatters.displayToKg(value, unit)
    }

    fun formatCanonicalWeight(kg: Double, unit: WeightUnit): String {
        val display = UnitFormatters.kgToDisplay(kg, unit)
        val rounded2 = (display * 100.0).roundToInt() / 100.0
        val raw = String.format(Locale.US, "%.2f", rounded2)
        return raw.trimEnd('0').trimEnd('.')
    }

    fun formatDurationLabel(minutes: Int): String {
        val safe = minutes.coerceAtLeast(1)
        val hours = safe / 60
        val mins = safe % 60
        return when {
            hours > 0 && mins > 0 -> "${hours}h ${mins}m"
            hours > 0 -> "${hours}h"
            else -> "${mins}m"
        }
    }

    const val RECOVERY_PROMPT_ABSENCE_THRESHOLD_MS = 30L * 60_000L

    fun shouldPromptDraftRecovery(
        restored: ActiveWorkoutState,
        nowWallMs: Long
    ): DraftRecoveryPrompt? {
        if (!restored.isActive || restored.editingSessionId != null) return null
        val anchorWallMs = restored.lastActivityEpochMs.takeIf { it > 0L }
            ?: restored.startedAtMs.takeIf { it > 0L }
            ?: return null
        val absenceMs = (nowWallMs - anchorWallMs).coerceAtLeast(0L)
        if (!restored.isPaused && absenceMs < RECOVERY_PROMPT_ABSENCE_THRESHOLD_MS) {
            return null
        }
        val absenceMin = (absenceMs / 60_000L).toInt().coerceAtLeast(0)
        val totalSets = restored.exercises.sumOf { it.sets.size }
        val completedSets = restored.exercises.sumOf { ex -> ex.sets.count { it.completed } }
        val elapsedFromStartMin = if (restored.startedAtMs > 0L) {
            ((nowWallMs - restored.startedAtMs).coerceAtLeast(0L) / 60_000L).toInt().coerceAtLeast(1)
        } else {
            (restored.accumulatedActiveMs / 60_000L).toInt().coerceAtLeast(1)
        }
        val suggested = restored.adjustedDurationMinutes
            ?: (restored.accumulatedActiveMs / 60_000L).toInt().takeIf { it in 1..MAX_NORMAL_WORKOUT_MINUTES }
            ?: ((completedSets.coerceAtLeast(1) * 3).coerceIn(10, 90))
        return DraftRecoveryPrompt(
            workoutTitle = restored.title,
            exerciseCount = restored.exercises.size,
            completedSetCount = completedSets,
            totalSetCount = totalSets,
            absenceMinutes = absenceMin,
            elapsedMinutes = elapsedFromStartMin,
            suggestedDurationMinutes = suggested,
            wasPaused = restored.isPaused
        )
    }

    fun evaluateElapsedDuration(
        draft: ActiveWorkoutState,
        nowWallMs: Long,
        nowRealtimeMs: Long,
        validSetCount: Int
    ): ElapsedDurationEvaluation {
        draft.adjustedDurationMinutes?.let { adjusted ->
            val clamped = adjusted.coerceIn(1, 720)
            return ElapsedDurationEvaluation(
                resolvedMinutes = clamped,
                suggestedMinutes = clamped,
                isAnomalous = false
            )
        }
        val suggested = (validSetCount * 3).coerceIn(15, 90)
        val activeSegmentMs = if (draft.isPaused) {
            0L
        } else {
            draft.activeSegmentRealtimeMs?.let { anchor ->
                val delta = nowRealtimeMs - anchor
                if (delta >= 0L) delta else null
            }
        }
        val hasMonotonic = activeSegmentMs != null || draft.accumulatedActiveMs > 0L
        if (hasMonotonic) {
            val totalMonotonicMs = draft.accumulatedActiveMs.coerceAtLeast(0L) + (activeSegmentMs ?: 0L)
            val monotonicMinutes = (totalMonotonicMs / 60_000L).toInt().coerceAtLeast(1)
            if (monotonicMinutes > MAX_NORMAL_WORKOUT_MINUTES) {
                return ElapsedDurationEvaluation(
                    resolvedMinutes = monotonicMinutes,
                    suggestedMinutes = suggested,
                    isAnomalous = true,
                    reason = DurationAnomalyReason.UNUSUALLY_LONG,
                    message = "This workout has been open for ${formatDurationLabel(monotonicMinutes)}. Confirm or adjust the duration before saving history and calories."
                )
            }
            return ElapsedDurationEvaluation(
                resolvedMinutes = monotonicMinutes,
                suggestedMinutes = monotonicMinutes,
                isAnomalous = false
            )
        }

        // Fallback when monotonic anchor is unavailable (e.g., restored after process/device restart)
        val wallDeltaMs = if (draft.startedAtMs > 0L) nowWallMs - draft.startedAtMs else 0L
        if (wallDeltaMs < -60_000L) {
            return ElapsedDurationEvaluation(
                resolvedMinutes = suggested,
                suggestedMinutes = suggested,
                isAnomalous = true,
                reason = DurationAnomalyReason.CLOCK_MOVED_BACKWARD,
                message = "The device clock moved backward since this workout started. Please confirm the actual workout duration."
            )
        }
        val wallMinutes = (wallDeltaMs / 60_000L).toInt().coerceAtLeast(1)
        if (wallMinutes > MAX_NORMAL_WORKOUT_MINUTES) {
            return ElapsedDurationEvaluation(
                resolvedMinutes = wallMinutes,
                suggestedMinutes = suggested,
                isAnomalous = true,
                reason = DurationAnomalyReason.UNUSUALLY_LONG,
                message = "This workout appears to have lasted ${formatDurationLabel(wallMinutes)}. Confirm or adjust the duration before saving history and calories."
            )
        }
        return ElapsedDurationEvaluation(
            resolvedMinutes = wallMinutes,
            suggestedMinutes = wallMinutes,
            isAnomalous = false
        )
    }
}

data class DraftSet(
    val localId: Long,
    val weightKg: String = "60",
    val reps: String = "8",
    val completed: Boolean = false,
    val setType: String = "NORMAL", // NORMAL, WARMUP, DROP, FAILURE
    val rpe: String = "",
    val canonicalWeightKg: Double? = null,
    val inputUnit: WeightUnit = WeightUnit.KG
)

data class DraftExercise(
    val localId: Long,
    val name: String,
    val muscleGroup: String,
    val sets: List<DraftSet>,
    val overloadHint: String? = null,
    val targetWeightDisplay: String? = null,
    val targetReps: Int? = null,
    val supersetGroup: String? = null,
    val targetWeightKg: Double? = null
)

data class CompletedWorkoutSummary(
    val sessionWithSets: WorkoutSessionWithSets,
    val newPrExercises: List<String>,
    val estimatedCaloriesBurned: Int,
    val isEdited: Boolean
)

data class ActiveWorkoutState(
    val isActive: Boolean = false,
    val title: String = "Strength Session",
    val notes: String = "",
    val startedAtMs: Long = 0L,
    val exercises: List<DraftExercise> = emptyList(),
    val editingSessionId: Long? = null,
    val editingDateKey: String? = null,
    val editingDurationMinutes: Int? = null,
    val sessionUuid: String = UUID.randomUUID().toString(),
    val draftUnit: WeightUnit = WeightUnit.KG,
    val hasAmbiguousLegacyUnit: Boolean = false,
    val accumulatedActiveMs: Long = 0L,
    val activeSegmentRealtimeMs: Long? = null,
    val lastActivityEpochMs: Long = 0L,
    val isPaused: Boolean = false,
    val adjustedDurationMinutes: Int? = null
)

data class DraftRecoveryPrompt(
    val workoutTitle: String,
    val exerciseCount: Int,
    val completedSetCount: Int,
    val totalSetCount: Int,
    val absenceMinutes: Int,
    val elapsedMinutes: Int,
    val suggestedDurationMinutes: Int,
    val wasPaused: Boolean
)

data class RestTimerState(
    val secondsLeft: Int = 0,
    val totalSeconds: Int = 0,
    val isRunning: Boolean = false,
    val isPaused: Boolean = false,
    val exerciseLabel: String? = null,
    val completed: Boolean = false
) {
    val isActive: Boolean get() = secondsLeft > 0
    val progress: Float
        get() = if (totalSeconds > 0) (secondsLeft.toFloat() / totalSeconds.toFloat()).coerceIn(0f, 1f) else 0f
}

data class StopwatchLap(
    val lapNumber: Int,
    val lapDurationMs: Long,
    val totalElapsedMs: Long
)

data class StopwatchState(
    val elapsedMs: Long = 0L,
    val isRunning: Boolean = false,
    val alertIntervalSeconds: Int = 0,
    val laps: List<StopwatchLap> = emptyList()
)

class WorkoutViewModel(
    private val repository: CoreMetricRepository,
    private val prefsRepo: UserPreferencesRepository,
    private val clock: WorkoutClock = SystemWorkoutClock,
    private val draftDebounceMs: Long = 350L,
    private val onAfterSaveBeforeFinishCleanupForTest: (suspend () -> Unit)? = null
) : ViewModel() {

    private var nextId = 1L
    // A new empty editor is transient. Only this editor can be abandoned automatically.
    // Restored and explicitly named sessions never enter this state.
    private var untouchedEditor: String? = null
    private val readyForEntry = kotlinx.coroutines.CompletableDeferred<Unit>()

    fun startEmptySession() {
        viewModelScope.launch {
            readyForEntry.await()
            if (!_activeWorkout.value.isActive) {
                startWorkout(transient = true)
            }
        }
    }

    private fun untouched(state: ActiveWorkoutState) =
        state.isActive && state.sessionUuid == untouchedEditor && state.exercises.isEmpty() &&
            state.notes.isEmpty() && state.editingSessionId == null && !state.isPaused &&
            state.adjustedDurationMinutes == null && !_restTimer.value.isActive &&
            !_stopwatch.value.isRunning && _stopwatch.value.elapsedMs == 0L

    fun leaveEmptyEditor() {
        val state = _activeWorkout.value
        if (untouched(state)) {
            ++draftGeneration
            pendingDraftSaveJob?.cancel()
            _activeWorkout.compareAndSet(state, ActiveWorkoutState())
        }
    }

    private var draftHydrated = false
    private var currentWeightUnit: WeightUnit = WeightUnit.KG
    // A warm DataStore can emit synchronously from init on Dispatchers.Main.immediate.
    private val _planUndo = MutableStateFlow<Pair<String, String>?>(null)
    internal val planUndo = _planUndo.asStateFlow()
    private val planMutex = Mutex()
    private val restWrites = Mutex()
    private val draftPersistMutex = Mutex()
    private var draftGeneration: Long = 0L
    private var pendingDraftSaveJob: Job? = null
    private var inFlightFinishSessionUuid: String? = null
    private var restTimerJob: Job? = null
    private var restTimerGeneration: Long = 0L
    private var restDeadlineRealtimeMs: Long? = null
    private var restPausedRemainingMs: Long? = null
    private var restLastAnnouncedCountdownSec: Int = Int.MAX_VALUE
    private var intervalTimerJob: Job? = null
    private var intervalLastSyncedRealtimeMs: Long? = null
    private var intervalAccumulatedRemainderMs: Long = 0L
    private var outdoorCardioJob: Job? = null
    private var outdoorLastSyncedRealtimeMs: Long? = null
    private var outdoorAccumulatedRemainderMs: Long = 0L
    private var stopwatchJob: Job? = null
    private var stopwatchBaseElapsedMs: Long = 0L
    private var stopwatchStartedRealtimeMs: Long = 0L
    private var lastStopwatchMilestoneIndex: Int = 0
    private var lastCompletedExerciseName: String? = null

    fun setAvatarGender(gender: AvatarGender) {
        viewModelScope.launch {
            prefsRepo.setAvatarGender(gender)
        }
    }

    val sessions: StateFlow<List<WorkoutSessionWithSets>> = repository.observeWorkouts()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val routines: StateFlow<List<WorkoutRoutineEntity>> = repository.observeRoutines()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val customExercises: StateFlow<List<CustomExerciseEntity>> = repository.observeCustomExercises()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val cardioSessions: StateFlow<List<CardioSessionEntity>> = repository.observeCardioSessions()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val muscleRecovery: StateFlow<List<MuscleRecoveryStatus>> = sessions
        .map { CoreMetricDomain.computeMuscleRecovery(it) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = CoreMetricDomain.computeMuscleRecovery(emptyList())
        )

    internal val recentCheckIns = repository.observeRecentReadiness()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeInjuries: StateFlow<List<InjuryPainLogEntity>> = repository.observeActiveInjuries()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    private val _activeWorkout = MutableStateFlow(ActiveWorkoutState())
    val activeWorkout: StateFlow<ActiveWorkoutState> = _activeWorkout.asStateFlow()

    private val _restTimer = MutableStateFlow(RestTimerState())
    val restTimer: StateFlow<RestTimerState> = _restTimer.asStateFlow()

    private val _intervalTimer = MutableStateFlow(IntervalTimerState())
    val intervalTimer: StateFlow<IntervalTimerState> = _intervalTimer.asStateFlow()

    private val _outdoorCardio = MutableStateFlow(OutdoorCardioState())
    val outdoorCardio: StateFlow<OutdoorCardioState> = _outdoorCardio.asStateFlow()

    private val _stopwatch = MutableStateFlow(StopwatchState())
    val stopwatch: StateFlow<StopwatchState> = _stopwatch.asStateFlow()

    // Single-delivery buffered channels so completion alerts survive tab changes (#98, #99)
    private val _restCompletedChannel = Channel<String?>(Channel.UNLIMITED)
    val restCompletedEvents: Flow<String?> = _restCompletedChannel.receiveAsFlow()

    private val _hiitCompletedChannel = Channel<String>(Channel.UNLIMITED)
    val hiitCompletedEvents: Flow<String> = _hiitCompletedChannel.receiveAsFlow()

    private val _intervalVoiceCueChannel = Channel<String>(Channel.UNLIMITED)
    val intervalVoiceCueEvents: Flow<String> = _intervalVoiceCueChannel.receiveAsFlow()

    private val _intervalPhaseHapticEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val intervalPhaseHapticEvents: SharedFlow<Unit> = _intervalPhaseHapticEvents.asSharedFlow()

    private val _restCountdownTickEvents = MutableSharedFlow<Int>(extraBufferCapacity = 4)
    val restCountdownTickEvents: SharedFlow<Int> = _restCountdownTickEvents.asSharedFlow()

    private val _stopwatchMilestoneEvents = MutableSharedFlow<Int>(extraBufferCapacity = 2)
    val stopwatchMilestoneEvents: SharedFlow<Int> = _stopwatchMilestoneEvents.asSharedFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _completedSummary = MutableStateFlow<CompletedWorkoutSummary?>(null)
    val completedSummary: StateFlow<CompletedWorkoutSummary?> = _completedSummary.asStateFlow()

    private val _durationAnomalyPrompt = MutableStateFlow<DurationAnomalyPrompt?>(null)
    val durationAnomalyPrompt: StateFlow<DurationAnomalyPrompt?> = _durationAnomalyPrompt.asStateFlow()

    private val _draftRecoveryPrompt = MutableStateFlow<DraftRecoveryPrompt?>(null)
    val draftRecoveryPrompt: StateFlow<DraftRecoveryPrompt?> = _draftRecoveryPrompt.asStateFlow()

    fun dismissCompletedSummary() {
        _completedSummary.value = null
    }

    fun dismissDurationAnomaly() {
        _durationAnomalyPrompt.value = null
    }

    fun pauseActiveWorkout() {
        val nowWall = clock.wallTimeMs()
        _activeWorkout.update { state ->
            if (!state.isActive || state.isPaused) state
            else snapshotWithAccumulatedTime(state).copy(
                isPaused = true,
                activeSegmentRealtimeMs = null,
                lastActivityEpochMs = nowWall
            )
        }
        _statusMessage.value = "Workout timer paused. Sets and exercises are safely preserved."
    }

    fun resumeRecoveredWorkout() {
        _draftRecoveryPrompt.value = null
        val nowWall = clock.wallTimeMs()
        val nowRt = clock.elapsedRealtimeMs()
        var updatedDraft: ActiveWorkoutState? = null
        _activeWorkout.update { state ->
            if (!state.isActive) state
            else state.copy(
                isPaused = false,
                activeSegmentRealtimeMs = nowRt,
                lastActivityEpochMs = nowWall
            ).also { updatedDraft = it }
        }
        updatedDraft?.let { updated ->
            if (draftHydrated && updated.isActive && !untouched(updated)) {
                scheduleActiveDraftPersist(updated)
            }
        }
    }

    fun adjustRecoveredDuration(durationMinutes: Int) {
        val clamped = durationMinutes.coerceIn(1, 720)
        _draftRecoveryPrompt.value = null
        val nowWall = clock.wallTimeMs()
        val nowRt = clock.elapsedRealtimeMs()
        var updatedDraft: ActiveWorkoutState? = null
        _activeWorkout.update { state ->
            if (!state.isActive) state
            else state.copy(
                adjustedDurationMinutes = clamped,
                accumulatedActiveMs = clamped * 60_000L,
                isPaused = false,
                activeSegmentRealtimeMs = nowRt,
                lastActivityEpochMs = nowWall
            ).also { updatedDraft = it }
        }
        updatedDraft?.let { updated ->
            if (draftHydrated && updated.isActive && !untouched(updated)) {
                scheduleActiveDraftPersist(updated)
            }
        }
        _statusMessage.value = "Workout duration adjusted to ${WorkoutDraftMath.formatDurationLabel(clamped)}. All exercises and sets preserved."
    }

    fun confirmDurationAnomalyAndSave(durationMinutes: Int) {
        val prompt = _durationAnomalyPrompt.value ?: return
        _durationAnomalyPrompt.value = null
        finishAndSaveWorkout(
            weightUnit = prompt.weightUnit,
            includeUncheckedSets = prompt.includeUncheckedSets,
            overrideDurationMinutes = durationMinutes.coerceIn(1, 720)
        )
    }

    init {
        viewModelScope.launch {
            val initialPrefs = prefsRepo.preferencesFlow.first()
            currentWeightUnit = initialPrefs.weightUnit
            val savedDraftJson = initialPrefs.activeWorkoutDraftJson
            val restored = WorkoutDraftCodec.decode(savedDraftJson)
            var pendingRecoveryPrompt: DraftRecoveryPrompt? = null
            var pendingStatusMessage: String? = null
            if (restored != null && restored.isActive && !_activeWorkout.value.isActive) {
                val maxExId = restored.exercises.maxOfOrNull { it.localId } ?: 0L
                val maxSetId = restored.exercises.flatMap { it.sets }.maxOfOrNull { it.localId } ?: 0L
                nextId = maxOf(nextId, maxExId, maxSetId) + 1L
                val recoveryPrompt = WorkoutDraftMath.shouldPromptDraftRecovery(restored, clock.wallTimeMs())
                val anchored = if (recoveryPrompt != null) {
                    restored.copy(
                        isPaused = true,
                        activeSegmentRealtimeMs = null
                    )
                } else {
                    restored.copy(
                        activeSegmentRealtimeMs = clock.elapsedRealtimeMs(),
                        lastActivityEpochMs = clock.wallTimeMs()
                    )
                }
                val normalized = if (!anchored.hasAmbiguousLegacyUnit && anchored.draftUnit != currentWeightUnit) {
                    convertDraftToDisplayUnit(anchored, currentWeightUnit)
                } else {
                    anchored
                }
                _activeWorkout.value = normalized
                pendingRecoveryPrompt = recoveryPrompt
                pendingStatusMessage = if (normalized.hasAmbiguousLegacyUnit) {
                    "Recovered an older workout draft. Confirm whether its weights are in kg or lb."
                } else if (recoveryPrompt != null) {
                    "Workout draft paused after break. Choose Resume, Adjust Duration, or Discard."
                } else {
                    "Recovered your active workout draft."
                }
            }
            if (restTimerGeneration == 0L) restoreRest(initialPrefs.restCheckpoint)
            val nowWall = clock.wallTimeMs()
            val restoredInterval = IntervalTimerMath.decode(initialPrefs.intervalTimerCheckpointJson, nowWall)
            if (restoredInterval != null && !_intervalTimer.value.hasSessionProgress) {
                _intervalTimer.value = restoredInterval
                if (restoredInterval.isRunning && !restoredInterval.isFinished) {
                    intervalLastSyncedRealtimeMs = clock.elapsedRealtimeMs()
                    intervalAccumulatedRemainderMs = 0L
                    launchIntervalTimerLoop()
                }
            }
            val restoredOutdoor = OutdoorCardioCodec.decode(initialPrefs.outdoorCardioCheckpointJson, nowWall)
            if (restoredOutdoor != null && !_outdoorCardio.value.hasSessionProgress) {
                _outdoorCardio.value = restoredOutdoor
                if (restoredOutdoor.isRunning) {
                    outdoorLastSyncedRealtimeMs = clock.elapsedRealtimeMs()
                    outdoorAccumulatedRemainderMs = 0L
                    launchOutdoorCardioLoop()
                }
            }
            val hydratedSnapshot = _activeWorkout.value
            draftHydrated = true
            readyForEntry.complete(Unit)
            launch {
                prefsRepo.preferencesFlow.map { it.weeklySplitScheduleJson }.distinctUntilChanged().collect { raw ->
                    if (raw.isBlank()) return@collect
                    planMutex.withLock {
                        val old = TrainingPlan.read(raw)
                        val bound = old.bind(PlanRoutine.catalog(repository.observeRoutines().first()))
                        if (old != bound) prefsRepo.replacePlan(raw, bound.encode())
                    }
                }
            }

            // Observe display-unit preference changes while a workout draft is active (#14)
            launch {
                prefsRepo.preferencesFlow
                    .map { it.weightUnit }
                    .distinctUntilChanged()
                    .collect { newUnit ->
                        currentWeightUnit = newUnit
                        val active = _activeWorkout.value
                        if (active.isActive && !active.hasAmbiguousLegacyUnit && active.draftUnit != newUnit) {
                            _activeWorkout.update { state ->
                                if (!state.isActive || state.hasAmbiguousLegacyUnit || state.draftUnit == newUnit) {
                                    state
                                } else {
                                    convertDraftToDisplayUnit(state, newUnit)
                                }
                            }
                        }
                    }
            }

            // Serialized, generation-guarded debounced persistence for active drafts (#81)
            launch {
                var skippedInitialHydration = false
                _activeWorkout.collect { draft ->
                    if (!draftHydrated) return@collect
                    if (!skippedInitialHydration) {
                        skippedInitialHydration = true
                        if (draft === hydratedSnapshot) return@collect
                    }
                    if (draft.isActive && !untouched(draft)) {
                        scheduleActiveDraftPersist(draft)
                    }
                }
            }

            if (pendingStatusMessage != null && _statusMessage.value == null) {
                _statusMessage.value = pendingStatusMessage
            }
            if (pendingRecoveryPrompt != null) {
                _draftRecoveryPrompt.value = pendingRecoveryPrompt
            }
        }
    }

    private fun snapshotWithAccumulatedTime(state: ActiveWorkoutState): ActiveWorkoutState {
        if (!state.isActive) return state
        if (state.isPaused) {
            return state.copy(activeSegmentRealtimeMs = null)
        }
        val nowRt = clock.elapsedRealtimeMs()
        val nowWall = clock.wallTimeMs()
        val delta = state.activeSegmentRealtimeMs?.let { anchor -> (nowRt - anchor).coerceAtLeast(0L) } ?: 0L
        return state.copy(
            accumulatedActiveMs = state.accumulatedActiveMs.coerceAtLeast(0L) + delta,
            activeSegmentRealtimeMs = nowRt,
            lastActivityEpochMs = nowWall
        )
    }

    private fun scheduleActiveDraftPersist(snapshot: ActiveWorkoutState, delayMs: Long = draftDebounceMs) {
        val gen = ++draftGeneration
        pendingDraftSaveJob?.cancel()
        pendingDraftSaveJob = viewModelScope.launch {
            if (delayMs > 0L) {
                delay(delayMs)
            }
            draftPersistMutex.withLock {
                val latest = _activeWorkout.value
                if (gen == draftGeneration && latest.isActive && !untouched(latest) && latest.sessionUuid == snapshot.sessionUuid) {
                    val stamped = snapshotWithAccumulatedTime(latest)
                    prefsRepo.setActiveWorkoutDraftJson(WorkoutDraftCodec.encode(stamped))
                }
            }
        }
    }

    suspend fun flushDraftNow() {
        syncTimersNow()
        if (draftHydrated || restTimerGeneration != 0L) persistRest()
        val gen = ++draftGeneration
        pendingDraftSaveJob?.cancel()
        draftPersistMutex.withLock {
            if (gen != draftGeneration) return
            val current = _activeWorkout.value
            if (current.isActive && !untouched(current)) {
                val stamped = snapshotWithAccumulatedTime(current)
                _activeWorkout.value = stamped
                prefsRepo.setActiveWorkoutDraftJson(WorkoutDraftCodec.encode(stamped))
            } else if (!current.isActive && draftHydrated) {
                prefsRepo.setActiveWorkoutDraftJson("")
            }
            val nowWall = clock.wallTimeMs()
            val interval = _intervalTimer.value
            if (interval.hasSessionProgress || draftHydrated) {
                prefsRepo.setIntervalTimerCheckpointJson(IntervalTimerMath.encode(interval, nowWall))
            }
            val outdoor = _outdoorCardio.value
            if (outdoor.hasSessionProgress || draftHydrated) {
                prefsRepo.setOutdoorCardioCheckpointJson(OutdoorCardioCodec.encode(outdoor, nowWall))
            }
        }
    }

    fun resolveLegacyDraftUnit(confirmedUnit: WeightUnit) {
        _activeWorkout.update { state ->
            if (!state.isActive || !state.hasAmbiguousLegacyUnit) return@update state
            val hydrated = state.copy(
                draftUnit = confirmedUnit,
                hasAmbiguousLegacyUnit = false,
                exercises = state.exercises.map { ex ->
                    ex.copy(
                        sets = ex.sets.map { s ->
                            val kg = WorkoutDraftMath.parseCompleteWeightToKg(s.weightKg, confirmedUnit)
                            s.copy(canonicalWeightKg = kg, inputUnit = confirmedUnit)
                        }
                    )
                }
            )
            if (confirmedUnit != currentWeightUnit) {
                convertDraftToDisplayUnit(hydrated, currentWeightUnit)
            } else {
                hydrated
            }
        }
        _statusMessage.value = "Confirmed recovered workout weights as ${confirmedUnit.label}."
    }

    private fun convertDraftToDisplayUnit(
        state: ActiveWorkoutState,
        targetUnit: WeightUnit
    ): ActiveWorkoutState {
        return state.copy(
            draftUnit = targetUnit,
            exercises = state.exercises.map { ex ->
                val updatedTargetDisplay = ex.targetWeightKg?.let {
                    WorkoutDraftMath.formatCanonicalWeight(it, targetUnit)
                } ?: ex.targetWeightDisplay
                val updatedSets = ex.sets.map { set ->
                    val canonical = set.canonicalWeightKg
                    if (canonical != null && WorkoutDraftMath.isCompleteNumericWeight(set.weightKg)) {
                        set.copy(
                            weightKg = WorkoutDraftMath.formatCanonicalWeight(canonical, targetUnit),
                            canonicalWeightKg = canonical,
                            inputUnit = targetUnit
                        )
                    } else if (set.weightKg.isBlank()) {
                        // Blank input adopts the new display unit so fresh entry uses targetUnit (#14)
                        set.copy(canonicalWeightKg = null, inputUnit = targetUnit)
                    } else {
                        // Preserve unfinished/partial text and its original inputUnit untouched (#14)
                        set
                    }
                }
                ex.copy(
                    sets = updatedSets,
                    targetWeightDisplay = updatedTargetDisplay
                )
            }
        )
    }

    fun consumeStatusMessage() {
        _statusMessage.value = null
    }

    internal fun applyPlan(expected: String, plan: TrainingPlan) {
        viewModelScope.launch {
            planMutex.withLock {
                val updated = plan.encode()
                if (prefsRepo.replacePlan(expected, updated)) _planUndo.value = expected to updated
                else _statusMessage.value = "Plan changed. Review it again."
            }
        }
    }

    internal fun undoPlan() {
        viewModelScope.launch {
            planMutex.withLock {
                val (before, after) = _planUndo.value ?: return@withLock
                if (!prefsRepo.replacePlan(after, before)) _statusMessage.value = "The newer schedule was kept."
                _planUndo.value = null
            }
        }
    }

    internal fun saveKit(kit: TrainingKit) {
        viewModelScope.launch { prefsRepo.setTrainingKit(kit.encode()) }
    }

    fun renameRoutine(id: Long, name: String) = changeRoutine(id, name.trim().take(100))
    fun deleteRoutine(id: Long) = changeRoutine(id, null)

    private fun changeRoutine(id: Long, name: String?) {
        if (name != null && name.isBlank()) return
        viewModelScope.launch {
            planMutex.withLock {
                val raw = prefsRepo.preferencesFlow.first().weeklySplitScheduleJson
                val existing = repository.observeRoutines().first()
                if (existing.none { it.id == id }) return@withLock
                val bound = TrainingPlan.read(raw).bind(PlanRoutine.catalog(existing))
                if (name == null) repository.deleteRoutine(id) else repository.renameRoutine(id, name)
                if (raw.isNotBlank()) {
                    val next = if (name == null) bound.without("saved:$id")
                        else bound.bind(PlanRoutine.catalog(repository.observeRoutines().first()))
                    prefsRepo.replacePlan(raw, next.encode())
                }
                _planUndo.value = null
                _statusMessage.value = if (name == null) "Routine deleted." else "Routine renamed."
            }
        }
    }

    fun startWorkout(initialTitle: String = "Strength Session", weightUnit: WeightUnit? = null, transient: Boolean = false) {
        val uuid = UUID.randomUUID().toString()
        untouchedEditor = if (transient) uuid else null
        val unit = weightUnit ?: currentWeightUnit
        ++draftGeneration
        pendingDraftSaveJob?.cancel()
        resetStopwatch()
        _durationAnomalyPrompt.value = null
        _activeWorkout.value = ActiveWorkoutState(
            isActive = true,
            title = initialTitle,
            notes = "",
            startedAtMs = clock.wallTimeMs(),
            exercises = emptyList(),
            sessionUuid = uuid,
            draftUnit = unit,
            hasAmbiguousLegacyUnit = false,
            accumulatedActiveMs = 0L,
            activeSegmentRealtimeMs = clock.elapsedRealtimeMs()
        )
    }

    fun clonePastWorkout(item: WorkoutSessionWithSets, weightUnit: WeightUnit) {
        val grouped = item.sets.sortedBy { it.setOrder }.groupBy { it.exerciseName }
        val built = grouped.map { (exName, exSets) ->
            DraftExercise(
                localId = nextId++,
                name = exName,
                muscleGroup = exSets.firstOrNull()?.muscleGroup ?: "Full Body",
                supersetGroup = exSets.firstOrNull()?.supersetGroup,
                sets = exSets.map { s ->
                    DraftSet(
                        localId = nextId++,
                        weightKg = WorkoutDraftMath.formatCanonicalWeight(s.weightKg, weightUnit),
                        reps = s.reps.toString(),
                        completed = false,
                        setType = s.setType,
                        rpe = s.rpe?.let { if (it % 1.0 == 0.0) it.toInt().toString() else it.toString() } ?: "",
                        canonicalWeightKg = s.weightKg,
                        inputUnit = weightUnit
                    )
                }
            )
        }
        ++draftGeneration
        pendingDraftSaveJob?.cancel()
        resetStopwatch()
        _durationAnomalyPrompt.value = null
        _activeWorkout.value = ActiveWorkoutState(
            isActive = true,
            title = item.session.title,
            notes = "",
            startedAtMs = clock.wallTimeMs(),
            exercises = built,
            sessionUuid = UUID.randomUUID().toString(),
            draftUnit = weightUnit,
            hasAmbiguousLegacyUnit = false,
            accumulatedActiveMs = 0L,
            activeSegmentRealtimeMs = clock.elapsedRealtimeMs()
        )
        _statusMessage.value = "Cloned \"${item.session.title}\" as a fresh workout!"
    }

    fun editPastWorkout(item: WorkoutSessionWithSets, weightUnit: WeightUnit) {
        val grouped = item.sets.sortedBy { it.setOrder }.groupBy { it.exerciseName }
        val built = grouped.map { (exName, exSets) ->
            DraftExercise(
                localId = nextId++,
                name = exName,
                muscleGroup = exSets.firstOrNull()?.muscleGroup ?: "Full Body",
                supersetGroup = exSets.firstOrNull()?.supersetGroup,
                sets = exSets.map { s ->
                    DraftSet(
                        localId = nextId++,
                        weightKg = WorkoutDraftMath.formatCanonicalWeight(s.weightKg, weightUnit),
                        reps = s.reps.toString(),
                        completed = true,
                        setType = s.setType,
                        rpe = s.rpe?.let { if (it % 1.0 == 0.0) it.toInt().toString() else it.toString() } ?: "",
                        canonicalWeightKg = s.weightKg,
                        inputUnit = weightUnit
                    )
                }
            )
        }
        ++draftGeneration
        pendingDraftSaveJob?.cancel()
        resetStopwatch()
        _durationAnomalyPrompt.value = null
        _activeWorkout.value = ActiveWorkoutState(
            isActive = true,
            title = item.session.title,
            notes = item.session.notes,
            startedAtMs = item.session.startedAtEpochMs,
            exercises = built,
            editingSessionId = item.session.id,
            editingDateKey = item.session.dateKey,
            editingDurationMinutes = item.session.durationMinutes,
            sessionUuid = UUID.randomUUID().toString(),
            draftUnit = weightUnit,
            hasAmbiguousLegacyUnit = false,
            accumulatedActiveMs = 0L,
            activeSegmentRealtimeMs = clock.elapsedRealtimeMs()
        )
        _statusMessage.value = "Editing \"${item.session.title}\" — tap Finish & Save to update."
    }

    fun startRoutineWorkout(
        routineTitle: String,
        specs: List<RoutineExerciseSpec>,
        weightUnit: WeightUnit = WeightUnit.KG
    ) {
        if (specs.isEmpty() || _activeWorkout.value.isActive) return
        val previous = _activeWorkout.value.sessionUuid
        viewModelScope.launch {
            readyForEntry.await()
            if (_activeWorkout.value.isActive || _activeWorkout.value.sessionUuid != previous) return@launch
            val builtExercises = specs.map { spec ->
                buildPrefilledExercise(
                    name = spec.name,
                    muscleGroup = spec.muscleGroup,
                    desiredSetCount = spec.targetSets,
                    weightUnit = weightUnit, exactCount = true
                )
            }
            if (_activeWorkout.value.isActive || _activeWorkout.value.sessionUuid != previous) return@launch
            ++draftGeneration
            pendingDraftSaveJob?.cancel()
            resetStopwatch()
            _durationAnomalyPrompt.value = null
            _activeWorkout.value = ActiveWorkoutState(
                isActive = true,
                title = routineTitle,
                notes = "",
                startedAtMs = clock.wallTimeMs(),
                exercises = builtExercises,
                sessionUuid = UUID.randomUUID().toString(),
                draftUnit = weightUnit,
                hasAmbiguousLegacyUnit = false,
                accumulatedActiveMs = 0L,
                activeSegmentRealtimeMs = clock.elapsedRealtimeMs()
            )
            _statusMessage.value = "Loaded \"$routineTitle\" with previous targets."
        }
    }

    fun saveCurrentWorkoutAsRoutine(splitTag: String = "Custom") {
        val draft = _activeWorkout.value
        if (draft.exercises.isEmpty()) {
            _statusMessage.value = "Add at least one exercise to save as a routine."
            return
        }
        val specs = draft.exercises.map { ex ->
            RoutineExerciseSpec(
                name = ex.name,
                muscleGroup = ex.muscleGroup,
                targetSets = ex.sets.size.coerceIn(1, 8)
            )
        }
        viewModelScope.launch {
            repository.saveRoutine(draft.title, splitTag, specs)
            _statusMessage.value = "Saved \"${draft.title}\" to Programs."
        }
    }

    fun updateWorkoutTitle(title: String) {
        untouchedEditor = null
        _activeWorkout.update { it.copy(title = title) }
    }

    fun updateWorkoutNotes(notes: String) {
        untouchedEditor = null
        _activeWorkout.update { it.copy(notes = notes) }
    }

    fun updateEditingDurationMinutes(minutes: Int) {
        val clamped = minutes.coerceIn(1, 1440)
        _activeWorkout.update { state ->
            if (state.editingSessionId != null) {
                state.copy(editingDurationMinutes = clamped)
            } else {
                state
            }
        }
    }

    fun addExercise(template: ExerciseTemplate, weightUnit: WeightUnit = WeightUnit.KG) {
        untouchedEditor = null
        viewModelScope.launch {
            val exercise = buildPrefilledExercise(
                name = template.name.trim(),
                muscleGroup = template.muscleGroup.trim().ifBlank { "Full Body" },
                desiredSetCount = 1,
                weightUnit = weightUnit
            )
            _activeWorkout.update { state ->
                state.copy(exercises = state.exercises + exercise)
            }
        }
    }

    private suspend fun buildPrefilledExercise(
        name: String,
        muscleGroup: String,
        desiredSetCount: Int,
        weightUnit: WeightUnit,
        exactCount: Boolean = false
    ): DraftExercise {
        val recentSets = repository.getRecentSetsForExercise(name)
        val lastSessionId = recentSets.firstOrNull()?.sessionId
        val lastSessionSets = if (lastSessionId != null) {
            recentSets.filter { it.sessionId == lastSessionId && UnifiedFitnessIntelligence.isCompletedWorkingSet(it) }.sortedBy { it.setOrder }
        } else {
            emptyList()
        }

        val defaultWeightKg = when (muscleGroup) {
            "Legs" -> 80.0
            "Back" -> 70.0
            "Chest" -> 60.0
            "Shoulders" -> 40.0
            "Arms" -> 20.0
            else -> 10.0
        }

        val setCount = if (exactCount) desiredSetCount.coerceIn(1, 12) else maxOf(desiredSetCount, lastSessionSets.size.coerceAtMost(5)).coerceIn(1, 6)
        val draftSets = if (lastSessionSets.isNotEmpty()) {
            (0 until setCount).map { idx ->
                val ref = lastSessionSets.getOrElse(idx) { lastSessionSets.last() }
                DraftSet(
                    localId = nextId++,
                    weightKg = WorkoutDraftMath.formatCanonicalWeight(ref.weightKg, weightUnit),
                    reps = ref.reps.toString(),
                    completed = false,
                    canonicalWeightKg = ref.weightKg,
                    inputUnit = weightUnit
                )
            }
        } else {
            val defaultStr = WorkoutDraftMath.formatCanonicalWeight(defaultWeightKg, weightUnit)
            (0 until setCount).map {
                DraftSet(
                    localId = nextId++,
                    weightKg = defaultStr,
                    reps = "8",
                    completed = false,
                    canonicalWeightKg = defaultWeightKg,
                    inputUnit = weightUnit
                )
            }
        }

        val topWorkingSet = lastSessionSets
            .filter(UnifiedFitnessIntelligence::isCompletedWorkingSet)
            .ifEmpty { lastSessionSets.filter { it.completed } }
            .maxByOrNull { it.weightKg * it.reps }

        var targetWeightDisplay: String? = null
        var targetWeightKg: Double? = null
        var targetReps: Int? = null
        val overloadHint = topWorkingSet?.let { top ->
            val lastRpe = top.rpe
            val incrementKg = if (weightUnit == WeightUnit.KG) 2.5 else UnitFormatters.displayToKg(5.0, WeightUnit.LB)
            if (lastRpe != null && lastRpe >= 9.0) {
                // High effort last time: hold weight and push +1 rep
                targetWeightKg = top.weightKg
                targetWeightDisplay = WorkoutDraftMath.formatCanonicalWeight(top.weightKg, weightUnit)
                targetReps = top.reps + 1
                "Last best: ${UnitFormatters.formatWeight(top.weightKg, weightUnit)} × ${top.reps} (@${if (lastRpe % 1.0 == 0.0) lastRpe.toInt() else lastRpe}) • Target: ${UnitFormatters.formatWeight(top.weightKg, weightUnit)} × ${top.reps + 1}"
            } else {
                // Solid reserve: bump load cleanly
                val nextKg = top.weightKg + incrementKg
                targetWeightKg = nextKg
                targetWeightDisplay = WorkoutDraftMath.formatCanonicalWeight(nextKg, weightUnit)
                targetReps = top.reps
                val rpeNote = lastRpe?.let { " (@${if (it % 1.0 == 0.0) it.toInt() else it})" }.orEmpty()
                "Last best: ${UnitFormatters.formatWeight(top.weightKg, weightUnit)} × ${top.reps}$rpeNote • Target: ${UnitFormatters.formatWeight(nextKg, weightUnit)} × ${top.reps}"
            }
        }

        return DraftExercise(
            localId = nextId++,
            name = name,
            muscleGroup = muscleGroup,
            sets = draftSets,
            overloadHint = overloadHint,
            targetWeightDisplay = targetWeightDisplay,
            targetReps = targetReps,
            targetWeightKg = targetWeightKg
        )
    }

    fun applyProgressiveOverload(exerciseLocalId: Long) {
        var appliedLabel: String? = null
        _activeWorkout.update { state ->
            state.copy(
                exercises = state.exercises.map { ex ->
                    if (ex.localId != exerciseLocalId) ex
                    else {
                        val nextW = ex.targetWeightDisplay ?: return@map ex
                        val nextKg = ex.targetWeightKg ?: WorkoutDraftMath.parseCompleteWeightToKg(nextW, state.draftUnit)
                        val nextR = ex.targetReps?.toString()
                        appliedLabel = "${ex.name}: $nextW × ${nextR ?: ex.sets.lastOrNull()?.reps.orEmpty()}"
                        ex.copy(
                            sets = ex.sets.map { s ->
                                if (s.completed || s.setType == "WARMUP") s
                                else s.copy(
                                    weightKg = nextW,
                                    reps = nextR ?: s.reps,
                                    canonicalWeightKg = nextKg,
                                    inputUnit = state.draftUnit
                                )
                            }
                        )
                    }
                }
            )
        }
        appliedLabel?.let { _statusMessage.value = "Applied overload target ($it)." }
    }

    fun generateWarmupSets(exerciseLocalId: Long, weightUnit: WeightUnit) {
        var feedback: String? = null
        _activeWorkout.update { state ->
            state.copy(
                exercises = state.exercises.map { ex ->
                    if (ex.localId != exerciseLocalId) ex
                    else {
                        val workingSets = ex.sets.filter { it.setType != "WARMUP" }
                        val topWorkingKg = workingSets
                            .mapNotNull { it.canonicalWeightKg ?: WorkoutDraftMath.parseLenientWeightToKg(it.weightKg, it.inputUnit) }
                            .maxOrNull() ?: 0.0
                        val topWorkingDisplay = UnitFormatters.kgToDisplay(topWorkingKg, weightUnit)
                        if (topWorkingDisplay <= 0.0) {
                            feedback = "Enter a working weight first to build a warm-up ramp."
                            ex
                        } else {
                            val step = if (weightUnit == WeightUnit.LB) 5.0 else 2.5
                            val minWeight = if (weightUnit == WeightUnit.LB) 45.0 else 20.0
                            fun snapDisplay(raw: Double): Double =
                                ((raw / step).roundToInt() * step).coerceAtLeast(minWeight.coerceAtMost(topWorkingDisplay))
                            val ramp = listOf(
                                Triple(0.45, "8", "WARMUP"),
                                Triple(0.65, "5", "WARMUP"),
                                Triple(0.85, "2", "WARMUP")
                            ).map { (pct, repsStr, type) ->
                                val snappedDisplay = snapDisplay(topWorkingDisplay * pct)
                                val canonicalKg = UnitFormatters.displayToKg(snappedDisplay, weightUnit)
                                DraftSet(
                                    localId = nextId++,
                                    weightKg = if (snappedDisplay % 1.0 == 0.0) snappedDisplay.toInt().toString() else String.format(Locale.US, "%.1f", snappedDisplay),
                                    reps = repsStr,
                                    completed = false,
                                    setType = type,
                                    canonicalWeightKg = canonicalKg,
                                    inputUnit = weightUnit
                                )
                            }
                            val existingNonWarmup = ex.sets.filterNot { it.setType == "WARMUP" && !it.completed }
                            feedback = "Added 3 warm-up ramp sets (45% / 65% / 85%) for ${ex.name}."
                            ex.copy(sets = ramp + existingNonWarmup)
                        }
                    }
                }
            )
        }
        feedback?.let { _statusMessage.value = it }
    }

    fun removeExercise(exerciseLocalId: Long) {
        _activeWorkout.update { state ->
            state.copy(exercises = state.exercises.filterNot { it.localId == exerciseLocalId })
        }
    }

    fun swapExerciseInActive(exerciseLocalId: Long, newName: String, newMuscleGroup: String) {
        val original = _activeWorkout.value
        val old = original.exercises.singleOrNull { it.localId == exerciseLocalId } ?: return
        val pending = old.sets.filterNot { it.completed }
        if (pending.isEmpty() || newName.equals(old.name, true)) return
        viewModelScope.launch {
            val unit = original.draftUnit
            val proposed = buildPrefilledExercise(newName, newMuscleGroup, pending.size, unit, exactCount = true)
            val replacement = proposed.copy(
                supersetGroup = old.supersetGroup,
                sets = pending.mapIndexed { i, row ->
                    val fresh = proposed.sets.getOrElse(i) { proposed.sets.last().copy(localId = nextId++) }
                    fresh.copy(setType = row.setType,
                        weightKg = if (row.setType == "WARMUP" || proposed.overloadHint == null) "" else fresh.weightKg,
                        canonicalWeightKg = if (row.setType == "WARMUP" || proposed.overloadHint == null) null else fresh.canonicalWeightKg)
                }
            )
            val state = _activeWorkout.value
            if (!state.isActive || state.sessionUuid != original.sessionUuid || state.draftUnit != unit ||
                state.exercises.singleOrNull { it.localId == exerciseLocalId } != old) return@launch
            val kept = old.sets.filter { it.completed }
            _activeWorkout.value = state.copy(exercises = state.exercises.flatMap { exercise ->
                if (exercise.localId != exerciseLocalId) listOf(exercise) else buildList {
                    if (kept.isNotEmpty()) add(old.copy(sets = kept))
                    add(replacement)
                }
            })
            _statusMessage.value = "Swapped ${old.name} → $newName. Check your working weight."
        }
    }

    fun logQuickShorthandSet(rawInput: String, weightUnit: WeightUnit, defaultRestSeconds: Int = 90) {
        val parsed = UnifiedFitnessIntelligence.parseQuickSetShorthand(rawInput, weightUnit)
        if (parsed == null) {
            _statusMessage.value = "Format tip: try \"185x6 rpe8\" or \"bench 80kg 8\"."
            return
        }
        val displayWeight = WorkoutDraftMath.formatCanonicalWeight(parsed.weightKg, weightUnit)
        val rpeText = parsed.rpe?.let { if (it % 1.0 == 0.0) it.toInt().toString() else it.toString() }.orEmpty()
        var loggedLabel = ""
        _activeWorkout.update { state ->
            val targetIndex = if (!parsed.exerciseQuery.isNullOrBlank()) {
                val q = parsed.exerciseQuery.lowercase()
                state.exercises.indexOfFirst { it.name.lowercase().contains(q) }
            } else {
                state.exercises.lastIndex
            }

            if (targetIndex >= 0) {
                val targetEx = state.exercises[targetIndex]
                loggedLabel = targetEx.name
                val updatedEx = targetEx.copy(
                    sets = targetEx.sets + DraftSet(
                        localId = nextId++,
                        weightKg = displayWeight,
                        reps = parsed.reps.toString(),
                        completed = true,
                        rpe = rpeText,
                        canonicalWeightKg = parsed.weightKg,
                        inputUnit = weightUnit
                    )
                )
                val nextList = state.exercises.toMutableList().apply { set(targetIndex, updatedEx) }
                state.copy(exercises = nextList)
            } else {
                val queryTitle = parsed.exerciseQuery?.trim().orEmpty()
                val catalogMatch = if (queryTitle.isNotBlank()) {
                    CoreMetricDomain.exerciseCatalog.firstOrNull {
                        it.name.lowercase().contains(queryTitle.lowercase())
                    }
                } else null
                val resolvedName = catalogMatch?.name ?: queryTitle.replaceFirstChar {
                    if (it.isLowerCase()) it.titlecase() else it.toString()
                }.ifBlank { "Quick Exercise" }
                val resolvedMuscle = catalogMatch?.muscleGroup ?: "Full Body"
                loggedLabel = resolvedName
                val newEx = DraftExercise(
                    localId = nextId++,
                    name = resolvedName,
                    muscleGroup = resolvedMuscle,
                    sets = listOf(
                        DraftSet(
                            localId = nextId++,
                            weightKg = displayWeight,
                            reps = parsed.reps.toString(),
                            completed = true,
                            rpe = rpeText,
                            canonicalWeightKg = parsed.weightKg,
                            inputUnit = weightUnit
                        )
                    )
                )
                state.copy(exercises = state.exercises + newEx)
            }
        }
        val rpeSuffix = if (rpeText.isNotBlank()) " @RPE $rpeText" else ""
        _statusMessage.value = "Logged $loggedLabel: $displayWeight ${weightUnit.label} × ${parsed.reps}$rpeSuffix"
        if (!_restTimer.value.isActive) {
            lastCompletedExerciseName = loggedLabel
            startRestTimer(defaultRestSeconds, loggedLabel)
        }
    }

    fun addSet(exerciseLocalId: Long) {
        _activeWorkout.update { state ->
            state.copy(
                exercises = state.exercises.map { ex ->
                    if (ex.localId != exerciseLocalId) ex
                    else {
                        val last = ex.sets.lastOrNull()
                        val newSet = if (last != null) {
                            DraftSet(
                                localId = nextId++,
                                weightKg = last.weightKg,
                                reps = last.reps,
                                completed = false,
                                canonicalWeightKg = last.canonicalWeightKg,
                                inputUnit = last.inputUnit
                            )
                        } else {
                            val defaultKg = 40.0
                            val unit = state.draftUnit
                            DraftSet(
                                localId = nextId++,
                                weightKg = WorkoutDraftMath.formatCanonicalWeight(defaultKg, unit),
                                reps = "8",
                                completed = false,
                                canonicalWeightKg = defaultKg,
                                inputUnit = unit
                            )
                        }
                        ex.copy(sets = ex.sets + newSet)
                    }
                }
            )
        }
    }

    fun updateSet(
        exerciseLocalId: Long,
        setLocalId: Long,
        weightInput: String? = null,
        reps: String? = null,
        weightUnit: WeightUnit? = null
    ) {
        _activeWorkout.update { state ->
            val effectiveUnit = weightUnit ?: state.draftUnit
            state.copy(
                exercises = state.exercises.map { ex ->
                    if (ex.localId != exerciseLocalId) ex
                    else ex.copy(
                        sets = ex.sets.map { s ->
                            if (s.localId != setLocalId) s
                            else if (weightInput != null) {
                                if (weightInput.isBlank()) {
                                    // Clearing the field resets it to the current active display unit (#14)
                                    s.copy(
                                        weightKg = "",
                                        reps = reps ?: s.reps,
                                        canonicalWeightKg = null,
                                        inputUnit = effectiveUnit
                                    )
                                } else {
                                    // If this set holds unconverted text from an earlier unit switch
                                    // (e.g. unfinished "100." entered in KG before switching draftUnit to LB),
                                    // keep its original inputUnit while the user finishes editing it (#14).
                                    val unitForParse = if (s.weightKg.isNotBlank() && s.inputUnit != state.draftUnit) {
                                        s.inputUnit
                                    } else {
                                        effectiveUnit
                                    }
                                    val canonical = WorkoutDraftMath.parseCompleteWeightToKg(weightInput, unitForParse)
                                    s.copy(
                                        weightKg = weightInput,
                                        reps = reps ?: s.reps,
                                        canonicalWeightKg = canonical,
                                        inputUnit = unitForParse
                                    )
                                }
                            } else {
                                s.copy(reps = reps ?: s.reps)
                            }
                        }
                    )
                }
            )
        }
    }

    fun toggleSetCompleted(exerciseLocalId: Long, setLocalId: Long, defaultRestSeconds: Int = 90) {
        var becameCompleted = false
        var exerciseName: String? = null
        var supersetPartnerPrompt: String? = null
        _activeWorkout.update { state ->
            val updatedExercises = state.exercises.map { ex ->
                if (ex.localId != exerciseLocalId) ex
                else {
                    exerciseName = ex.name
                    ex.copy(
                        sets = ex.sets.map { s ->
                            if (s.localId != setLocalId) s
                            else {
                                becameCompleted = !s.completed
                                s.copy(completed = !s.completed)
                            }
                        }
                    )
                }
            }
            if (becameCompleted) {
                val targetEx = updatedExercises.firstOrNull { it.localId == exerciseLocalId }
                val ssGroup = targetEx?.supersetGroup
                if (ssGroup != null) {
                    val completedCountHere = targetEx.sets.count { it.completed }
                    val partner = updatedExercises.firstOrNull {
                        it.localId != exerciseLocalId &&
                            it.supersetGroup == ssGroup &&
                            it.sets.count { s -> s.completed } < completedCountHere
                    }
                    if (partner != null) {
                        supersetPartnerPrompt = "Superset $ssGroup: jump straight to ${partner.name}!"
                    }
                }
            }
            state.copy(exercises = updatedExercises)
        }
        if (supersetPartnerPrompt != null) {
            _statusMessage.value = supersetPartnerPrompt
        } else if (becameCompleted && !_restTimer.value.isActive) {
            lastCompletedExerciseName = exerciseName
            startRestTimer(defaultRestSeconds, exerciseName)
        }
    }

    fun removeSet(exerciseLocalId: Long, setLocalId: Long) {
        _activeWorkout.update { state ->
            state.copy(
                exercises = state.exercises.map { ex ->
                    if (ex.localId != exerciseLocalId) ex
                    else ex.copy(sets = ex.sets.filterNot { it.localId == setLocalId })
                }
            )
        }
    }

    fun cycleSetType(exerciseLocalId: Long, setLocalId: Long) {
        val order = listOf("NORMAL", "WARMUP", "DROP", "FAILURE", "REST_PAUSE", "UNILATERAL")
        _activeWorkout.update { state ->
            state.copy(
                exercises = state.exercises.map { ex ->
                    if (ex.localId != exerciseLocalId) ex
                    else ex.copy(
                        sets = ex.sets.map { s ->
                            if (s.localId != setLocalId) s
                            else {
                                val nextIdx = (order.indexOf(s.setType) + 1) % order.size
                                s.copy(setType = order[nextIdx])
                            }
                        }
                    )
                }
            )
        }
    }

    fun setSetType(exerciseLocalId: Long, setLocalId: Long, setType: String) {
        _activeWorkout.update { state ->
            state.copy(
                exercises = state.exercises.map { ex ->
                    if (ex.localId != exerciseLocalId) ex
                    else ex.copy(
                        sets = ex.sets.map { s ->
                            if (s.localId != setLocalId) s else s.copy(setType = setType)
                        }
                    )
                }
            )
        }
    }

    fun updateSetRpe(exerciseLocalId: Long, setLocalId: Long, rpe: String) {
        _activeWorkout.update { state ->
            state.copy(
                exercises = state.exercises.map { ex ->
                    if (ex.localId != exerciseLocalId) ex
                    else ex.copy(
                        sets = ex.sets.map { s ->
                            if (s.localId != setLocalId) s else s.copy(rpe = rpe)
                        }
                    )
                }
            )
        }
    }

    fun cycleSupersetGroup(exerciseLocalId: Long) {
        val groups = listOf(null, "A", "B", "C")
        _activeWorkout.update { state ->
            state.copy(
                exercises = state.exercises.map { ex ->
                    if (ex.localId != exerciseLocalId) ex
                    else {
                        val nextIdx = (groups.indexOf(ex.supersetGroup) + 1) % groups.size
                        ex.copy(supersetGroup = groups[nextIdx])
                    }
                }
            )
        }
    }

    fun createCustomExercise(
        name: String,
        muscleGroup: String,
        equipment: String,
        notes: String = "",
        addToActiveWorkout: Boolean = false,
        weightUnit: WeightUnit = WeightUnit.KG
    ) {
        val clean = name.trim()
        if (clean.isBlank()) {
            _statusMessage.value = "Enter an exercise name."
            return
        }
        viewModelScope.launch {
            repository.addCustomExercise(clean, muscleGroup, equipment, notes)
            if (addToActiveWorkout && _activeWorkout.value.isActive) {
                addExercise(ExerciseTemplate(clean, muscleGroup), weightUnit)
            }
            _statusMessage.value = "Saved custom exercise \"$clean\"."
        }
    }

    fun deleteCustomExercise(id: Long) {
        viewModelScope.launch {
            repository.deleteCustomExercise(id)
            _statusMessage.value = "Custom exercise deleted."
        }
    }

    // Only transitions write a checkpoint. The dock, timer sheet and workout observe one clock.
    private suspend fun persistRest() {
        restWrites.withLock {
            val state = _restTimer.value
            val raw = if (!state.isActive) "" else {
                val now = clock.elapsedRealtimeMs()
                org.json.JSONObject().put("total", state.totalSeconds).put("label", state.exerciseLabel)
                    .put("paused", state.isPaused).put("elapsed", now).put("wall", clock.wallTimeMs())
                    .put("left", restPausedRemainingMs ?: ((restDeadlineRealtimeMs ?: now) - now)).toString()
            }
            prefsRepo.setRestCheckpoint(raw)
        }
    }
    private fun checkpointRest() { viewModelScope.launch { persistRest() } }

    private fun restoreRest(raw: String) {
        val obj = runCatching { org.json.JSONObject(raw) }.getOrNull() ?: return
        val saved = obj.optLong("left")
        if (saved !in 1L..600_000L) return
        val paused = obj.optBoolean("paused")
        val now = clock.elapsedRealtimeMs()
        val wallDelta = clock.wallTimeMs() - obj.optLong("wall")
        val elapsed = now - obj.optLong("elapsed")
        val remaining = if (paused) saved else saved - (if (elapsed >= 0L) elapsed else wallDelta.coerceAtLeast(0L))
        if (remaining <= 0L) {
            // Do not replay an expired alert after process death.
            if (wallDelta in 0L..3_600_000L) {
                _restTimer.value = RestTimerState(completed = true, exerciseLabel = obj.optString("label"))
            }
            checkpointRest()
            return
        }
        val seconds = ((remaining + 999) / 1000).toInt()
        _restTimer.value = RestTimerState(seconds, obj.optInt("total").coerceIn(seconds, 600),
            !paused, paused, obj.optString("label").ifBlank { null })
        val generation = ++restTimerGeneration
        if (paused) restPausedRemainingMs = remaining else {
            restDeadlineRealtimeMs = now + remaining
            launchRestCountdownLoop(generation)
        }
    }

    // Timer state changes independently of the workout flow. The first deliberate
    // timer action makes an otherwise untouched editor a recoverable workout.
    private fun keepTimerDraft() {
        val draft = _activeWorkout.value
        if (!draft.isActive || draft.sessionUuid != untouchedEditor) return
        untouchedEditor = null
        scheduleActiveDraftPersist(draft, delayMs = 0L)
    }

    fun startRestTimer(seconds: Int, exerciseLabel: String? = lastCompletedExerciseName) {
        keepTimerDraft()
        val safeSeconds = seconds.coerceIn(5, 600)
        val gen = ++restTimerGeneration
        restTimerJob?.cancel()
        restPausedRemainingMs = null
        restLastAnnouncedCountdownSec = Int.MAX_VALUE
        restDeadlineRealtimeMs = clock.elapsedRealtimeMs() + safeSeconds * 1_000L
        _restTimer.value = RestTimerState(
            secondsLeft = safeSeconds,
            totalSeconds = safeSeconds,
            isRunning = true,
            isPaused = false,
            exerciseLabel = exerciseLabel
        )
        launchRestCountdownLoop(gen)
        checkpointRest()
    }

    fun togglePauseRestTimer() {
        val current = _restTimer.value
        if (!current.isActive) return
        if (current.isPaused) {
            val remainingMs = (restPausedRemainingMs ?: (current.secondsLeft * 1_000L)).coerceAtLeast(1L)
            val gen = ++restTimerGeneration
            restDeadlineRealtimeMs = clock.elapsedRealtimeMs() + remainingMs
            restPausedRemainingMs = null
            _restTimer.update {
                it.copy(
                    secondsLeft = ((remainingMs + 999L) / 1_000L).toInt().coerceIn(1, 600),
                    isRunning = true,
                    isPaused = false
                )
            }
            launchRestCountdownLoop(gen)
        } else {
            val remainingMs = restDeadlineRealtimeMs?.let { (it - clock.elapsedRealtimeMs()).coerceAtLeast(0L) }
                ?: (current.secondsLeft * 1_000L)
            if (remainingMs <= 0L) {
                syncRestTimerNow(restTimerGeneration)
                return
            }
            ++restTimerGeneration
            restTimerJob?.cancel()
            restDeadlineRealtimeMs = null
            restPausedRemainingMs = remainingMs
            _restTimer.update {
                it.copy(
                    secondsLeft = ((remainingMs + 999L) / 1_000L).toInt().coerceIn(1, 600),
                    isRunning = false,
                    isPaused = true
                )
            }
        }
        checkpointRest()
    }

    fun adjustRestTimer(deltaSeconds: Int) {
        val current = _restTimer.value
        if (!current.isActive) {
            if (deltaSeconds > 0) startRestTimer(deltaSeconds, null)
            return
        }
        val currentRemainingMs = if (current.isPaused) {
            restPausedRemainingMs ?: (current.secondsLeft * 1_000L)
        } else {
            restDeadlineRealtimeMs?.let { (it - clock.elapsedRealtimeMs()).coerceAtLeast(0L) }
                ?: (current.secondsLeft * 1_000L)
        }
        val nextRemainingMs = (currentRemainingMs + deltaSeconds * 1_000L).coerceIn(0L, 600_000L)
        if (nextRemainingMs <= 0L) {
            stopRestTimer()
            return
        }
        val nextSeconds = ((nextRemainingMs + 999L) / 1_000L).toInt().coerceIn(1, 600)
        val nextTotal = maxOf(current.totalSeconds, nextSeconds)
        if (nextSeconds > 3) {
            restLastAnnouncedCountdownSec = Int.MAX_VALUE
        }
        if (current.isPaused) {
            restPausedRemainingMs = nextRemainingMs
        } else {
            restDeadlineRealtimeMs = clock.elapsedRealtimeMs() + nextRemainingMs
        }
        _restTimer.update { it.copy(secondsLeft = nextSeconds, totalSeconds = nextTotal) }
        checkpointRest()
    }

    fun setSimpleSetEntry(simple: Boolean) {
        viewModelScope.launch { prefsRepo.setSimpleSetEntry(simple) }
    }

    fun acknowledgeRest() {
        _restTimer.update { if (it.completed) RestTimerState() else it }
    }

    fun stopRestTimer() {
        ++restTimerGeneration
        restTimerJob?.cancel()
        restDeadlineRealtimeMs = null
        restPausedRemainingMs = null
        restLastAnnouncedCountdownSec = Int.MAX_VALUE
        _restTimer.value = RestTimerState()
        checkpointRest()
    }

    /**
     * Reconciles the running rest countdown against [clock.elapsedRealtimeMs()].
     * Returns true if the rest timer is still actively running, false if idle/paused/completed.
     */
    internal fun syncRestTimerNow(expectedGeneration: Long = restTimerGeneration): Boolean {
        if (expectedGeneration != restTimerGeneration) return false
        val current = _restTimer.value
        val deadline = restDeadlineRealtimeMs ?: return false
        if (!current.isActive || current.isPaused) return false

        val remainingMs = (deadline - clock.elapsedRealtimeMs()).coerceAtLeast(0L)
        val remainingSec = ((remainingMs + 999L) / 1_000L).toInt().coerceAtLeast(0)
        if (remainingMs <= 0L || remainingSec <= 0) {
            val label = current.exerciseLabel
            ++restTimerGeneration
            restTimerJob?.cancel()
            restDeadlineRealtimeMs = null
            restPausedRemainingMs = null
            restLastAnnouncedCountdownSec = Int.MAX_VALUE
            _restTimer.value = RestTimerState(exerciseLabel = label, completed = true)
            checkpointRest()
            _restCompletedChannel.trySend(label)
            return false
        }

        if (current.secondsLeft != remainingSec || !current.isRunning) {
            _restTimer.update {
                it.copy(
                    secondsLeft = remainingSec,
                    isRunning = true
                )
            }
        }
        if (remainingSec in 1..3 && remainingSec < restLastAnnouncedCountdownSec) {
            restLastAnnouncedCountdownSec = remainingSec
            _restCountdownTickEvents.tryEmit(remainingSec)
        }
        return true
    }

    private fun launchRestCountdownLoop(generation: Long) {
        restTimerJob?.cancel()
        restTimerJob = viewModelScope.launch {
            while (generation == restTimerGeneration && syncRestTimerNow(generation)) {
                val deadline = restDeadlineRealtimeMs ?: break
                val remainingMs = (deadline - clock.elapsedRealtimeMs()).coerceAtLeast(0L)
                if (remainingMs <= 0L) continue
                val stepMs = minOf(250L, remainingMs)
                delay(stepMs)
            }
        }
    }

    fun syncTimersNow() {
        syncRestTimerNow()
        syncIntervalTimerNow()
        syncOutdoorCardioNow()
    }

    // --- Hoisted HIIT / Tabata / EMOM Interval Timer (#99) ---

    fun selectIntervalPreset(label: String, workSec: Int, restSec: Int, totalRounds: Int) {
        intervalTimerJob?.cancel()
        intervalLastSyncedRealtimeMs = null
        intervalAccumulatedRemainderMs = 0L
        _intervalTimer.value = IntervalTimerState(
            modeLabel = label,
            workSec = workSec.coerceAtLeast(1),
            restSec = restSec.coerceAtLeast(0),
            totalRounds = totalRounds.coerceAtLeast(1),
            isRunning = false,
            isWorkPhase = true,
            currentRound = 1,
            secondsRemaining = workSec.coerceAtLeast(1),
            elapsedTotalSeconds = 0,
            isFinished = false
        )
        persistIntervalCheckpointAsync()
    }

    fun toggleIntervalTimer() {
        val current = _intervalTimer.value
        if (current.isFinished) {
            intervalTimerJob?.cancel()
            intervalLastSyncedRealtimeMs = clock.elapsedRealtimeMs()
            intervalAccumulatedRemainderMs = 0L
            _intervalTimer.value = IntervalTimerState(
                modeLabel = current.modeLabel,
                workSec = current.workSec,
                restSec = current.restSec,
                totalRounds = current.totalRounds,
                isRunning = true,
                isWorkPhase = true,
                currentRound = 1,
                secondsRemaining = current.workSec,
                elapsedTotalSeconds = 0,
                isFinished = false
            )
            persistIntervalCheckpointAsync()
            launchIntervalTimerLoop()
            return
        }

        if (current.isRunning) {
            syncIntervalTimerNow()
            intervalTimerJob?.cancel()
            intervalLastSyncedRealtimeMs = null
            _intervalTimer.update { it.copy(isRunning = false) }
            persistIntervalCheckpointAsync()
        } else {
            intervalLastSyncedRealtimeMs = clock.elapsedRealtimeMs()
            _intervalTimer.update { it.copy(isRunning = true) }
            persistIntervalCheckpointAsync()
            launchIntervalTimerLoop()
        }
    }

    fun resetIntervalTimer() {
        val current = _intervalTimer.value
        selectIntervalPreset(
            label = current.modeLabel,
            workSec = current.workSec,
            restSec = current.restSec,
            totalRounds = current.totalRounds
        )
    }

    fun saveIntervalSessionAndReset() {
        syncIntervalTimerNow()
        val current = _intervalTimer.value
        if (current.elapsedTotalSeconds < 10 && !current.isFinished) return
        val minsLogged = ((current.elapsedTotalSeconds + 59) / 60).coerceAtLeast(1)
        val estKcal = CoreMetricDomain.estimateCardioCalories("HIIT", minsLogged)
        logCardio(
            activityType = "HIIT",
            durationMinutes = minsLogged,
            distanceKm = 0.0,
            caloriesBurned = estKcal,
            notes = "${current.modeLabel} • ${current.currentRound}/${current.totalRounds} rounds"
        )
        resetIntervalTimer()
    }

    internal fun syncIntervalTimerNow(): Boolean {
        val current = _intervalTimer.value
        if (!current.isRunning || current.isFinished) return false
        val nowRt = clock.elapsedRealtimeMs()
        val anchor = intervalLastSyncedRealtimeMs ?: nowRt.also { intervalLastSyncedRealtimeMs = it }
        val deltaMs = (nowRt - anchor).coerceAtLeast(0L)
        intervalLastSyncedRealtimeMs = nowRt
        val totalMs = intervalAccumulatedRemainderMs + deltaMs
        val wholeSeconds = (totalMs / 1_000L).toInt()
        intervalAccumulatedRemainderMs = totalMs % 1_000L
        if (wholeSeconds <= 0) return true

        val outcome = IntervalTimerMath.advance(current, wholeSeconds)
        _intervalTimer.value = outcome.state
        if (outcome.phaseChanged) {
            _intervalPhaseHapticEvents.tryEmit(Unit)
        }
        outcome.voiceCues.forEach { cue ->
            _intervalVoiceCueChannel.trySend(cue)
        }
        if (outcome.completedNow) {
            intervalTimerJob?.cancel()
            intervalLastSyncedRealtimeMs = null
            intervalAccumulatedRemainderMs = 0L
            _hiitCompletedChannel.trySend(outcome.state.modeLabel)
            persistIntervalCheckpointAsync()
            return false
        }
        return outcome.state.isRunning && !outcome.state.isFinished
    }

    private fun launchIntervalTimerLoop() {
        intervalTimerJob?.cancel()
        intervalTimerJob = viewModelScope.launch {
            while (syncIntervalTimerNow()) {
                delay(250L)
            }
        }
    }

    private fun persistIntervalCheckpointAsync() {
        val snapshot = _intervalTimer.value
        val nowWall = clock.wallTimeMs()
        viewModelScope.launch {
            prefsRepo.setIntervalTimerCheckpointJson(IntervalTimerMath.encode(snapshot, nowWall))
        }
    }

    // --- Hoisted Live Outdoor Cardio Timer & Splits (#99) ---

    fun selectOutdoorCardioActivity(activity: String) {
        _outdoorCardio.update { it.copy(selectedActivity = activity) }
        persistOutdoorCardioCheckpointAsync()
    }

    fun toggleOutdoorCardioTimer() {
        val current = _outdoorCardio.value
        if (current.isRunning) {
            syncOutdoorCardioNow()
            outdoorCardioJob?.cancel()
            outdoorLastSyncedRealtimeMs = null
            _outdoorCardio.update { it.copy(isRunning = false) }
            _intervalVoiceCueChannel.trySend("Paused")
            persistOutdoorCardioCheckpointAsync()
        } else {
            outdoorLastSyncedRealtimeMs = clock.elapsedRealtimeMs()
            _outdoorCardio.update { it.copy(isRunning = true) }
            _intervalVoiceCueChannel.trySend("${current.selectedActivity} started")
            persistOutdoorCardioCheckpointAsync()
            launchOutdoorCardioLoop()
        }
    }

    fun addOutdoorCardioDistance(deltaKm: Double) {
        if (!deltaKm.isFinite() || deltaKm <= 0.0) return
        syncOutdoorCardioNow()
        _outdoorCardio.update { it.copy(distanceKm = (it.distanceKm + deltaKm).coerceAtLeast(0.0)) }
        persistOutdoorCardioCheckpointAsync()
    }

    fun recordOutdoorCardioSplit(unitIncrementKm: Double) {
        if (!unitIncrementKm.isFinite() || unitIncrementKm <= 0.0) return
        syncOutdoorCardioNow()
        var announcedSplit = 0
        _outdoorCardio.update { current ->
            val nextDist = (current.distanceKm + unitIncrementKm).coerceAtLeast(0.0)
            val prevSec = current.splits.firstOrNull()?.totalSeconds ?: 0
            val splitSec = (current.elapsedSeconds - prevSec).coerceAtLeast(1)
            val splitNum = current.splits.size + 1
            announcedSplit = splitNum
            current.copy(
                distanceKm = nextDist,
                splits = listOf(CardioSplitRecord(splitNum, current.elapsedSeconds, splitSec, nextDist)) + current.splits
            )
        }
        if (announcedSplit > 0) {
            _intervalVoiceCueChannel.trySend("Split $announcedSplit complete")
        }
        persistOutdoorCardioCheckpointAsync()
    }

    fun saveOutdoorCardioSessionAndReset(distanceUnit: DistanceUnit) {
        syncOutdoorCardioNow()
        val current = _outdoorCardio.value
        if (current.elapsedSeconds <= 0) return
        val mins = (current.elapsedSeconds / 60.0).toInt().coerceAtLeast(1)
        val displayDist = UnitFormatters.kmToDisplay(current.distanceKm, distanceUnit)
        val paceText = if (displayDist >= 0.05 && current.elapsedSeconds > 0) {
            val secPerUnit = Math.round(current.elapsedSeconds / displayDist).toInt()
            String.format(Locale.US, "%d:%02d /%s", secPerUnit / 60, secPerUnit % 60, distanceUnit.label)
        } else {
            "— /${distanceUnit.label}"
        }
        val splitNotes = if (current.splits.isNotEmpty()) {
            "Pace $paceText • ${current.splits.size} split(s)"
        } else {
            "Pace $paceText"
        }
        logCardio(
            activityType = current.selectedActivity,
            durationMinutes = mins,
            distanceKm = current.distanceKm,
            notes = splitNotes,
            elapsedSeconds = current.elapsedSeconds,
            splitTimeline = current.splits.asReversed().joinToString("|") {
                "${it.totalSeconds},${it.distanceKm}"
            }.ifBlank { null }
        )
        resetOutdoorCardioSession()
    }

    fun resetOutdoorCardioSession() {
        outdoorCardioJob?.cancel()
        outdoorLastSyncedRealtimeMs = null
        outdoorAccumulatedRemainderMs = 0L
        _outdoorCardio.update {
            OutdoorCardioState(selectedActivity = it.selectedActivity)
        }
        persistOutdoorCardioCheckpointAsync()
    }

    internal fun syncOutdoorCardioNow(): Boolean {
        val current = _outdoorCardio.value
        if (!current.isRunning) return false
        val nowRt = clock.elapsedRealtimeMs()
        val anchor = outdoorLastSyncedRealtimeMs ?: nowRt.also { outdoorLastSyncedRealtimeMs = it }
        val deltaMs = (nowRt - anchor).coerceAtLeast(0L)
        outdoorLastSyncedRealtimeMs = nowRt
        val totalMs = outdoorAccumulatedRemainderMs + deltaMs
        val wholeSeconds = (totalMs / 1_000L).toInt()
        outdoorAccumulatedRemainderMs = totalMs % 1_000L
        if (wholeSeconds > 0) {
            _outdoorCardio.update { it.copy(elapsedSeconds = it.elapsedSeconds + wholeSeconds) }
        }
        return _outdoorCardio.value.isRunning
    }

    private fun launchOutdoorCardioLoop() {
        outdoorCardioJob?.cancel()
        outdoorCardioJob = viewModelScope.launch {
            while (syncOutdoorCardioNow()) {
                delay(250L)
            }
        }
    }

    private fun persistOutdoorCardioCheckpointAsync() {
        val snapshot = _outdoorCardio.value
        val nowWall = clock.wallTimeMs()
        viewModelScope.launch {
            prefsRepo.setOutdoorCardioCheckpointJson(OutdoorCardioCodec.encode(snapshot, nowWall))
        }
    }

    fun toggleStopwatch() {
        keepTimerDraft()
        val current = _stopwatch.value
        if (current.isRunning) {
            stopwatchJob?.cancel()
            val finalElapsed = stopwatchBaseElapsedMs + (clock.elapsedRealtimeMs() - stopwatchStartedRealtimeMs).coerceAtLeast(0L)
            stopwatchBaseElapsedMs = finalElapsed
            _stopwatch.update { it.copy(elapsedMs = finalElapsed, isRunning = false) }
        } else {
            stopwatchStartedRealtimeMs = clock.elapsedRealtimeMs()
            val intervalSec = current.alertIntervalSeconds
            if (intervalSec > 0) {
                lastStopwatchMilestoneIndex = ((stopwatchBaseElapsedMs / 1000L) / intervalSec).toInt()
            }
            _stopwatch.update { it.copy(isRunning = true) }
            stopwatchJob?.cancel()
            stopwatchJob = viewModelScope.launch {
                while (_stopwatch.value.isRunning) {
                    val elapsed = stopwatchBaseElapsedMs + (clock.elapsedRealtimeMs() - stopwatchStartedRealtimeMs).coerceAtLeast(0L)
                    _stopwatch.update { it.copy(elapsedMs = elapsed) }
                    val interval = _stopwatch.value.alertIntervalSeconds
                    if (interval > 0) {
                        val milestoneIndex = ((elapsed / 1000L) / interval).toInt()
                        if (milestoneIndex > lastStopwatchMilestoneIndex) {
                            lastStopwatchMilestoneIndex = milestoneIndex
                            _stopwatchMilestoneEvents.tryEmit(milestoneIndex * interval)
                        }
                    }
                    delay(50L)
                }
            }
        }
    }

    fun recordStopwatchLap() {
        val current = _stopwatch.value
        if (current.elapsedMs <= 0L) return
        val previousTotal = current.laps.firstOrNull()?.totalElapsedMs ?: 0L
        val lapDuration = (current.elapsedMs - previousTotal).coerceAtLeast(0L)
        val lap = StopwatchLap(
            lapNumber = current.laps.size + 1,
            lapDurationMs = lapDuration,
            totalElapsedMs = current.elapsedMs
        )
        _stopwatch.update { it.copy(laps = listOf(lap) + it.laps) }
    }

    fun resetStopwatch() {
        stopwatchJob?.cancel()
        stopwatchBaseElapsedMs = 0L
        stopwatchStartedRealtimeMs = 0L
        lastStopwatchMilestoneIndex = 0
        _stopwatch.update {
            StopwatchState(
                elapsedMs = 0L,
                isRunning = false,
                alertIntervalSeconds = it.alertIntervalSeconds,
                laps = emptyList()
            )
        }
    }

    fun setStopwatchAlertInterval(intervalSeconds: Int) {
        val safe = intervalSeconds.coerceAtLeast(0)
        val currentElapsedSec = _stopwatch.value.elapsedMs / 1000L
        lastStopwatchMilestoneIndex = if (safe > 0) (currentElapsedSec / safe).toInt() else 0
        _stopwatch.update { it.copy(alertIntervalSeconds = safe) }
    }

    fun discardWorkout() {
        val discardingSessionUuid = _activeWorkout.value.sessionUuid
        val clearGen = ++draftGeneration
        pendingDraftSaveJob?.cancel()
        _durationAnomalyPrompt.value = null
        _draftRecoveryPrompt.value = null
        stopRestTimer()
        resetStopwatch()
        _activeWorkout.value = ActiveWorkoutState()
        viewModelScope.launch {
            draftPersistMutex.withLock {
                if (clearGen == draftGeneration && !_activeWorkout.value.isActive) {
                    val persistedUuid = WorkoutDraftCodec.decode(
                        prefsRepo.preferencesFlow.first().activeWorkoutDraftJson
                    )?.sessionUuid
                    if (persistedUuid == null || persistedUuid == discardingSessionUuid) {
                        prefsRepo.setActiveWorkoutDraftJson("")
                    }
                }
            }
        }
    }

    fun finishAndSaveWorkout(
        weightUnit: WeightUnit = WeightUnit.KG,
        includeUncheckedSets: Boolean = false,
        overrideDurationMinutes: Int? = null
    ) {
        val draft = _activeWorkout.value
        if (!draft.isActive) return
        val finishingSessionUuid = draft.sessionUuid
        if (inFlightFinishSessionUuid == finishingSessionUuid) return

        val validSets = mutableListOf<WorkoutSetEntity>()
        var order = 0
        draft.exercises.forEach { ex ->
            ex.sets.forEach { set ->
                if (!includeUncheckedSets && !set.completed) return@forEach
                val fallbackUnit = if (draft.hasAmbiguousLegacyUnit) weightUnit else set.inputUnit
                val weightInKg = set.canonicalWeightKg
                    ?: WorkoutDraftMath.parseLenientWeightToKg(set.weightKg, fallbackUnit)
                    ?: 0.0
                val reps = set.reps.toIntOrNull() ?: 0
                if (reps > 0 && weightInKg >= 0.0) {
                    validSets += WorkoutSetEntity(
                        sessionId = 0L,
                        exerciseName = ex.name,
                        muscleGroup = ex.muscleGroup,
                        setOrder = order++,
                        weightKg = weightInKg,
                        reps = reps,
                        completed = true,
                        setType = set.setType,
                        rpe = set.rpe.toDoubleOrNull(),
                        supersetGroup = ex.supersetGroup
                    )
                }
            }
        }

        if (validSets.isEmpty()) {
            _statusMessage.value = "Complete at least one set with reps before saving."
            return
        }

        val resolvedDateKey = draft.editingDateKey ?: CoreMetricDomain.todayDateKey()
        val isEditingExisting = draft.editingSessionId != null
        val nowWallMs = clock.wallTimeMs()
        val nowRealtimeMs = clock.elapsedRealtimeMs()
        val resolvedStartedAtMs = if (isEditingExisting && draft.startedAtMs > 0L) {
            draft.startedAtMs
        } else {
            draft.startedAtMs.takeIf { it > 0L } ?: nowWallMs
        }
        val resolvedDurationMin = if (isEditingExisting) {
            (overrideDurationMinutes ?: draft.editingDurationMinutes ?: 30).coerceAtLeast(1)
        } else if (overrideDurationMinutes != null) {
            overrideDurationMinutes.coerceIn(1, 720)
        } else {
            val evaluation = WorkoutDraftMath.evaluateElapsedDuration(
                draft = draft,
                nowWallMs = nowWallMs,
                nowRealtimeMs = nowRealtimeMs,
                validSetCount = validSets.size
            )
            if (evaluation.isAnomalous) {
                _durationAnomalyPrompt.value = DurationAnomalyPrompt(
                    detectedMinutes = evaluation.resolvedMinutes,
                    suggestedMinutes = evaluation.suggestedMinutes,
                    reason = evaluation.reason ?: DurationAnomalyReason.UNUSUALLY_LONG,
                    message = evaluation.message ?: "Please confirm your workout duration before saving.",
                    includeUncheckedSets = includeUncheckedSets,
                    weightUnit = weightUnit
                )
                return
            }
            evaluation.resolvedMinutes
        }

        // Invalidate and cancel any queued debounced draft save for THIS finishing session (#81)
        inFlightFinishSessionUuid = finishingSessionUuid
        ++draftGeneration
        pendingDraftSaveJob?.cancel()
        _durationAnomalyPrompt.value = null

        viewModelScope.launch {
            try {
                val saved = repository.saveWorkout(
                    title = draft.title,
                    dateKey = resolvedDateKey,
                    durationMinutes = resolvedDurationMin,
                    notes = draft.notes,
                    sets = validSets,
                    startedAtEpochMs = resolvedStartedAtMs,
                    replacingSessionId = draft.editingSessionId
                )
                onAfterSaveBeforeFinishCleanupForTest?.invoke()

                val totalVolumeKg = validSets
                    .filter { it.completed && it.setType != "WARMUP" }
                    .sumOf { it.weightKg * it.reps }
                val sessionWithSets = WorkoutSessionWithSets(
                    session = WorkoutSessionEntity(
                        id = saved.sessionId,
                        title = draft.title.trim().ifBlank { "Strength Session" },
                        dateKey = resolvedDateKey,
                        startedAtEpochMs = resolvedStartedAtMs,
                        durationMinutes = resolvedDurationMin,
                        notes = draft.notes.trim(),
                        totalVolumeKg = totalVolumeKg,
                        estimatedCaloriesBurned = saved.estimatedCaloriesBurned,
                        prCount = saved.newPrExercises.size
                    ),
                    sets = validSets.map { it.copy(sessionId = saved.sessionId) }
                )

                // Guard cleanup by sessionUuid so a previously finishing workout NEVER deletes
                // a newer workout draft started while the save was in flight (#81).
                val stillFinishingSameSession =
                    _activeWorkout.value.isActive && _activeWorkout.value.sessionUuid == finishingSessionUuid
                if (stillFinishingSameSession) {
                    stopRestTimer()
                    resetStopwatch()
                    val clearGen = ++draftGeneration
                    pendingDraftSaveJob?.cancel()
                    _activeWorkout.value = ActiveWorkoutState()
                    draftPersistMutex.withLock {
                        if (clearGen == draftGeneration && !_activeWorkout.value.isActive) {
                            val persistedUuid = WorkoutDraftCodec.decode(
                                prefsRepo.preferencesFlow.first().activeWorkoutDraftJson
                            )?.sessionUuid
                            if (persistedUuid == null || persistedUuid == finishingSessionUuid) {
                                prefsRepo.setActiveWorkoutDraftJson("")
                            }
                        }
                    }
                } else {
                    // Another session was started or this session was already discarded:
                    // only clear persisted JSON if no workout is active AND the stored draft still belongs to this session.
                    draftPersistMutex.withLock {
                        if (!_activeWorkout.value.isActive) {
                            val persistedUuid = WorkoutDraftCodec.decode(
                                prefsRepo.preferencesFlow.first().activeWorkoutDraftJson
                            )?.sessionUuid
                            if (persistedUuid == finishingSessionUuid) {
                                prefsRepo.setActiveWorkoutDraftJson("")
                            }
                        }
                    }
                }

                _completedSummary.value = CompletedWorkoutSummary(
                    sessionWithSets = sessionWithSets,
                    newPrExercises = saved.newPrExercises,
                    estimatedCaloriesBurned = saved.estimatedCaloriesBurned,
                    isEdited = isEditingExisting
                )
                _statusMessage.value = if (isEditingExisting) {
                    "Updated workout (${validSets.size} sets • ${saved.estimatedCaloriesBurned} kcal)."
                } else if (saved.newPrExercises.isNotEmpty()) {
                    val prNames = saved.newPrExercises.take(2).joinToString(", ")
                    "New 1RM PR on $prNames! Saved (${validSets.size} sets • ${saved.estimatedCaloriesBurned} kcal)."
                } else {
                    "Workout saved (${validSets.size} sets • ${saved.estimatedCaloriesBurned} kcal)."
                }
            } finally {
                if (inFlightFinishSessionUuid == finishingSessionUuid) {
                    inFlightFinishSessionUuid = null
                }
            }
        }
    }

    fun deleteSession(sessionId: Long) {
        viewModelScope.launch {
            repository.deleteWorkout(sessionId)
            _statusMessage.value = "Workout deleted."
        }
    }

    fun logCardio(
        activityType: String,
        durationMinutes: Int,
        distanceKm: Double,
        caloriesBurned: Int? = null,
        avgHeartRateBpm: Int? = null,
        notes: String = "",
        elapsedSeconds: Int? = null,
        splitTimeline: String? = null
    ) {
        viewModelScope.launch {
            repository.logCardioSession(
                activityType = activityType,
                durationMinutes = durationMinutes,
                distanceKm = distanceKm,
                caloriesBurned = caloriesBurned,
                avgHeartRateBpm = avgHeartRateBpm,
                elapsedSeconds = elapsedSeconds,
                splitTimeline = splitTimeline,
                notes = notes
            )
            val burn = caloriesBurned?.takeIf { it > 0 }
                ?: CoreMetricDomain.estimateCardioCalories(activityType, durationMinutes, distanceKm)
            _statusMessage.value = "Logged $activityType ($durationMinutes min • $burn kcal credited to Fuel)."
        }
    }

    fun deleteCardio(id: Long) {
        viewModelScope.launch {
            repository.deleteCardioSession(id)
            _statusMessage.value = "Cardio session deleted."
        }
    }

    companion object {
        fun factory(
            repository: CoreMetricRepository,
            prefsRepo: UserPreferencesRepository
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return WorkoutViewModel(repository, prefsRepo) as T
                }
            }
    }
}
