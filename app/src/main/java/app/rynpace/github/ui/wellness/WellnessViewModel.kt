package app.rynpace.github.ui.wellness
import app.rynpace.github.data.local.MacroField
import app.rynpace.github.data.local.hasEnergy
import app.rynpace.github.data.local.completeEnergy

import app.rynpace.github.ui.components.BoundedUndoQueue
import app.rynpace.github.ui.components.PendingUndoEntry
import app.rynpace.github.R
import app.rynpace.github.ui.nutrition.FuelAdjustments
import app.rynpace.github.data.DailyEnergy
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.CoreMetricRepository
import app.rynpace.github.data.HybridLoadReport
import app.rynpace.github.data.RootCauseDiagnostic
import app.rynpace.github.data.UnifiedFitnessIntelligence
import app.rynpace.github.data.local.BiometricLogEntity
import app.rynpace.github.data.local.CycleLogEntity
import app.rynpace.github.data.local.DailyStepEntity
import app.rynpace.github.data.local.HabitEntity
import app.rynpace.github.data.local.InjuryPainLogEntity
import app.rynpace.github.data.local.MobilityRomLogEntity
import app.rynpace.github.data.local.ReadinessLogEntity
import app.rynpace.github.data.platform.HealthConnectAvailability
import app.rynpace.github.data.platform.HealthConnectManager
import app.rynpace.github.data.platform.HealthConnectSnapshot
import app.rynpace.github.data.platform.StepSensorManager
import app.rynpace.github.data.preferences.UnitFormatters
import app.rynpace.github.data.preferences.UserPreferences
import app.rynpace.github.data.preferences.UserPreferencesRepository
import app.rynpace.github.data.preferences.WaterUnit
import app.rynpace.github.data.preferences.WeightUnit
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

data class HabitWithStatus(
    val habit: HabitEntity,
    val completedToday: Boolean,
    val streakDays: Int
)

data class TodayCrossTabSummary(
    val missingEnergy: Boolean = false,
    val hasNutritionTargets: Boolean = false,
    val consumedCalories: Int = 0,
    val calorieTarget: Int = 0,
    val consumedProteinG: Int = 0,
    val proteinTargetG: Int = 0,
    val waterMl: Int = 0,
    val waterTargetMl: Int = 0,
    val workoutsTodayCount: Int = 0,
    val workoutVolumeTodayKg: Double = 0.0,
    val restingHrBpm: Int? = null,
    val carbsG: Int? = null,
    val fatG: Int? = null,
    val carbsTargetG: Int = 0,
    val fatTargetG: Int = 0,
    val missingProtein: Boolean = false,
    val hasMeasuredEnergy: Boolean = false
)

data class WeeklyReviewSummary(
    val hasNutritionTargets: Boolean = false,
    val consistencyScore: Int = 0,
    val workoutsThisWeek: Int = 0,
    val totalVolumeWeekKg: Double = 0.0,
    val avgCalories7d: Int = 0,
    val calorieTarget: Int = 0,
    val avgSteps7d: Int = 0,
    val weightDeltaKg: Double? = null,
    val coachingInsights: List<WeeklyInsight> = emptyList(),
    val calorieDays: Int = 0,
    val stepDays: Int = 0,
    val totalSteps: Int = 0,
    val cardioCount: Int = 0,
    val activeDays: Int = 0,
    val endDate: String = ""
)

data class AchievementBadge(
    val id: String,
    @androidx.annotation.StringRes val title: Int,
    @androidx.annotation.StringRes val subtitle: Int,
    val earned: Boolean
)

data class CompositeReadinessVerdict(
    val score: Int? = null,
    val hasSufficientData: Boolean = false,
    val tierTag: WellnessNotice = WellnessNotice.Label(R.string.wellness_check_in_needed),
    val verdictHeadline: WellnessNotice = WellnessNotice.Label(R.string.wellness_log_recovery_to_unlock_readiness),
    val guidance: WellnessNotice = WellnessNotice.Label(R.string.wellness_complete_a_10_second_morning_check),
    val sleepHours: Double? = null,
    val sleepDateKey: String? = null,
    val sleepFactor: WellnessNotice = WellnessNotice.Label(R.string.wellness_sleep_missing),
    val loadFactor: WellnessNotice = WellnessNotice.Label(R.string.wellness_48h_load_fresh),
    val hydrationFactor: WellnessNotice = WellnessNotice.Label(R.string.wellness_water),
    val hasManualCheckIn: Boolean = false,
    val limitedEvidence: Boolean = true,
    val evidence: WellnessNotice = WellnessNotice.Value("")
) {
    val displayTier: WellnessNotice get() = if (hasSufficientData && limitedEvidence) WellnessNotice.Label(R.string.wellness_limited_data) else tierTag
}

enum class HealthConnectFeedbackTone {
    INFO,
    SUCCESS,
    WARNING,
    ERROR
}

data class HealthConnectFeedback(
    val id: Long = System.nanoTime(),
    val title: WellnessNotice,
    val detail: WellnessNotice,
    val tone: HealthConnectFeedbackTone
)

data class WellnessUiState(
    val todayDateKey: String = CoreMetricDomain.todayDateKey(),
    val todaySteps: DailyStepEntity = DailyStepEntity(dateKey = CoreMetricDomain.todayDateKey(), steps = 0, goalSteps = 10000),
    val hasHardwareStepSensor: Boolean = false,
    val hasActivityPermission: Boolean = false,
    val habits: List<HabitWithStatus> = emptyList(),
    val todayReadiness: ReadinessLogEntity? = null,
    val healthConnectAvailability: HealthConnectAvailability = HealthConnectAvailability.UNAVAILABLE,
    val healthConnectPermissionsGranted: Boolean = false,
    val healthConnectGrantedCount: Int = 0,
    val healthConnectTotalPermissions: Int = 0,
    val healthConnectSnapshot: HealthConnectSnapshot? = null,
    val isSyncingHealthConnect: Boolean = false,
    val healthConnectFeedback: HealthConnectFeedback? = null
) {
    val estimatedStepKcal: Int get() = app.rynpace.github.data.DailyEnergy.stepKcal(todaySteps.steps)
    val estimatedStepKm: Double get() = todaySteps.steps * 0.00076
    val completedHabitsCount: Int get() = habits.count { it.completedToday }
    val hasAnyHealthConnectPermissions: Boolean get() = healthConnectPermissionsGranted || healthConnectGrantedCount > 0
}

sealed interface WellnessNotice {
    fun resolve(resources: android.content.res.Resources): String

    class Label(@androidx.annotation.StringRes private val id: Int, private vararg val values: Any?) : WellnessNotice {
        override fun resolve(resources: android.content.res.Resources): String =
            if (values.isEmpty()) resources.getString(id)
            else resources.getString(id, *values.map { it.render(resources) }.toTypedArray())
    }

    class Count(
        @androidx.annotation.PluralsRes private val id: Int,
        private val count: Int,
        private vararg val values: Any
    ) : WellnessNotice {
        override fun resolve(resources: android.content.res.Resources) =
            resources.getQuantityString(id, count, count, *values.map { it.render(resources) }.toTypedArray())
    }

    class Joined(private val parts: List<WellnessNotice>, private val separator: String) : WellnessNotice {
        override fun resolve(resources: android.content.res.Resources) =
            parts.joinToString(separator) { it.resolve(resources) }
    }

    data class Value(val text: String) : WellnessNotice {
        override fun resolve(resources: android.content.res.Resources) = text
    }
}

private fun Any?.render(resources: android.content.res.Resources): Any? =
    if (this is WellnessNotice) resolve(resources) else this

private fun metricLabel(key: String): WellnessNotice = when (key) {
    "Steps" -> WellnessNotice.Label(R.string.wellness_steps)
    "Weight" -> WellnessNotice.Label(R.string.wellness_weight)
    "Resting HR" -> WellnessNotice.Label(R.string.wellness_resting_hr)
    "Heart Rate" -> WellnessNotice.Label(R.string.wellness_heart_rate)
    "Sleep" -> WellnessNotice.Label(R.string.wellness_sleep)
    else -> WellnessNotice.Value(key)

}

@OptIn(ExperimentalCoroutinesApi::class)
class WellnessViewModel(
    private val repository: CoreMetricRepository,
    private val stepSensorManager: StepSensorManager,
    val healthConnectManager: HealthConnectManager,
    private val prefsRepo: UserPreferencesRepository? = null,
    deleteUndoWindowMs: Long = BoundedUndoQueue.DEFAULT_UNDO_WINDOW_MS,
    wallClockNowMs: () -> Long = System::currentTimeMillis,
    monotonicNowMs: () -> Long = android.os.SystemClock::elapsedRealtime
) : ViewModel() {
    private val undoQueue = BoundedUndoQueue<app.rynpace.github.data.DeletedHabitSnapshot>(
        scope = viewModelScope, windowMs = deleteUndoWindowMs,
        wallClockNowMs = wallClockNowMs, monotonicNowMs = monotonicNowMs
    )
    val pendingUndoDeletions = undoQueue.entries

    fun undoDeletion(token: Long) { viewModelScope.launch { undoDeletionSuspend(token) } }
    fun dismissUndo(token: Long) { viewModelScope.launch { undoQueue.dismiss(token) } }

    suspend fun undoDeletionSuspend(token: Long): Boolean {
        val result = undoQueue.undo(token) { deleted ->
            repository.restoreHabitSnapshot(deleted)
        }
        if (result.isFailure) _statusMessage.value = WellnessNotice.Label(R.string.rynpace_restore_error)
        return result.getOrNull() != null
    }


    private val prefsFlow = prefsRepo?.preferencesFlow ?: flowOf(UserPreferences())

    private val _todayKeyFlow = MutableStateFlow(CoreMetricDomain.todayDateKey())
    private val currentTodayKey: String
        get() {
            val live = CoreMetricDomain.todayDateKey()
            if (_todayKeyFlow.value != live) {
                _todayKeyFlow.value = live
            }
            return live
        }

    private var sensorJob: Job? = null

    fun refreshDateIfChanged() {
        val live = CoreMetricDomain.todayDateKey()
        if (_todayKeyFlow.value != live) {
            _todayKeyFlow.value = live
            val cachedSnap = _hcSnapshot.value
            if (cachedSnap != null && !cachedSnap.isFreshForDate(live)) {
                _hcSnapshot.value = null
            }
        }
    }

    private val _hasActivityPermission = MutableStateFlow(stepSensorManager.hasActivityRecognitionPermission())
    private val _hcAvailability = MutableStateFlow(healthConnectManager.checkAvailability())
    private val _hcGranted = MutableStateFlow(false)
    private val _hcGrantedCount = MutableStateFlow(0)
    private val _hcSnapshot = MutableStateFlow<HealthConnectSnapshot?>(null)
    private val _isSyncingHc = MutableStateFlow(false)
    private val _hcFeedback = MutableStateFlow<HealthConnectFeedback?>(null)

    private val _statusMessage = MutableStateFlow<WellnessNotice?>(null)
    val statusMessage: StateFlow<WellnessNotice?> = _statusMessage.asStateFlow()

    val recentBiometrics: StateFlow<List<BiometricLogEntity>> = repository.observeBiometrics()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentReadinessLogs: StateFlow<List<ReadinessLogEntity>> = repository.observeRecentReadiness()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val hcStateFlow = combine(
        _hcAvailability,
        _hcGranted,
        _hcGrantedCount,
        _hcSnapshot,
        combine(_isSyncingHc, _hcFeedback) { syncing, feedback -> syncing to feedback }
    ) { avail, granted, grantedCount, snap, (syncing, feedback) ->
        HcTuple(
            availability = avail,
            granted = granted,
            grantedCount = grantedCount,
            totalPermissions = healthConnectManager.requiredPermissions.size,
            snapshot = snap,
            syncing = syncing,
            feedback = feedback
        )
    }

    private val habitsFlow = _todayKeyFlow.flatMapLatest { dayKey ->
        combine(
            repository.observeHabits(),
            repository.observeAllHabitCompletions(),
            prefsFlow.map { it.streakPauseUntilDateKey to it.streakPauseWindows }
        ) { habits, allCompletions, (pauseUntil, pauseWindows) ->
            val byHabit = allCompletions.groupBy { it.habitId }
            habits.map { habit ->
                val dates = byHabit[habit.id]?.map { it.dateKey }?.toSet().orEmpty()
                HabitWithStatus(
                    habit = habit,
                    completedToday = dayKey in dates,
                    streakDays = CoreMetricDomain.computeConsecutiveStreak(
                        loggedDates = dates,
                        anchorDateKey = dayKey,
                        pauseUntilDateKey = pauseUntil,
                        pauseWindows = pauseWindows
                    )
                )
            }
        }
    }

    internal fun historyFor(date: String) = combine(
        repository.observeFoodLogsForDate(date),
        repository.observeHydrationForDate(date),
        repository.observeLoggedSteps(date),
        repository.database.workoutDao().observeSessionsOnDay(date),
        repository.database.workoutDao().observeCardioOnDay(date)
    ) { food, water, steps, sessions, cardio ->
        DayHistory(
            date, food.map { it.mealSlot to it.name }, food.completeEnergy()?.roundToInt(),
            water.takeIf { it.isNotEmpty() }?.sumOf { it.amountMl }, steps?.steps,
            sessions.map { it.title to it.durationMinutes } + cardio.map { it.activityType to it.durationMinutes }
        )
    }.combine(repository.observeReadinessForDate(date)) { day, check -> day.copy(check = check) }

    val todaySummary: StateFlow<TodayCrossTabSummary> = _todayKeyFlow.flatMapLatest { dayKey ->
        combine(
            repository.observeFoodLogsForDate(dayKey),
            repository.observeConfiguredNutritionProfile(),
            repository.observeHydrationForDate(dayKey),
            repository.observeWorkouts(),
            combine(
                repository.observeExerciseCaloriesForDate(dayKey),
                repository.observeTrainingOnDate(dayKey),
                repository.observeCycleLogs(),
                prefsFlow
            ) { activity, trained, logs, prefs ->
                activity to FuelAdjustments(dayKey, prefs, logs, trained)
            }
        ) { todayFoods, configuredProfile, todayWater, workouts, fuel ->
            val todaysWorkouts = workouts.filter { it.session.dateKey == dayKey }
            val energy = DailyEnergy.budget(configuredProfile?.calorieTarget,
                fuel.second.kcal, fuel.first, todayFoods.sumOf { it.calories }.roundToInt())
            val hasTargets = energy != null
            TodayCrossTabSummary(
                missingEnergy = todayFoods.any { !it.hasEnergy },
                hasMeasuredEnergy = todayFoods.any { it.hasEnergy },
                hasNutritionTargets = hasTargets,
                consumedCalories = todayFoods.sumOf { it.calories }.roundToInt(),
                calorieTarget = energy?.total ?: 0,
                consumedProteinG = todayFoods.sumOf { it.proteinG }.roundToInt(),
                missingProtein = todayFoods.any { MacroField.PROTEIN in it.missingFields.orEmpty().split(',') },
                carbsG = todayFoods.takeIf { rows -> rows.none { MacroField.CARBS in it.missingFields.orEmpty().split(',') } }
                    ?.sumOf { it.carbsG }?.roundToInt(),
                fatG = todayFoods.takeIf { rows -> rows.none { MacroField.FAT in it.missingFields.orEmpty().split(',') } }
                    ?.sumOf { it.fatG }?.roundToInt(),
                carbsTargetG = configuredProfile?.carbsTargetG ?: 0,
                fatTargetG = configuredProfile?.fatTargetG ?: 0,
                proteinTargetG = configuredProfile?.proteinTargetG ?: 0,
                waterMl = todayWater.sumOf { it.amountMl },
                waterTargetMl = configuredProfile?.waterTargetMl ?: 0,
                workoutsTodayCount = todaysWorkouts.size,
                workoutVolumeTodayKg = todaysWorkouts.sumOf { it.session.totalVolumeKg }
            )
        }
        .combine(repository.observeBiometrics()) { summary, logs ->
            val pulse = logs.filter { it.dateKey == dayKey && it.restingHrBpm != null }
                .maxByOrNull { it.recordedAtEpochMs }?.restingHrBpm
            summary.copy(restingHrBpm = pulse)
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = TodayCrossTabSummary()
    )

    internal fun reviewEndingOn(dayKey: String): kotlinx.coroutines.flow.Flow<WeeklyReviewSummary> {
        val last7DateKeys = (0..6).map { CoreMetricDomain.shiftDateKey(dayKey, -it) }.toSet()
        return combine(
            combine(
                repository.observeWorkouts(),
                repository.observeFoodWindow(dayKey, 7),
                repository.observeConfiguredNutritionProfile()
            ) { w, f, p -> Triple(w, f, p) },
            repository.observeStepRange(CoreMetricDomain.shiftDateKey(dayKey, -6), dayKey),
            repository.observeBiometrics(),
            prefsFlow.map { it.weightUnit to it.dailyStepGoal },
            repository.observeCardioSessions()
        ) { (workouts, allFoods, configuredProfile), recentSteps, biometrics, (weightUnit, goal), cardio ->
            val weekCardio = cardio.filter { it.dateKey in last7DateKeys }
            val hasTargets = configuredProfile != null
            val weekWorkouts = workouts.filter { it.session.dateKey in last7DateKeys }
            val workoutsCount = weekWorkouts.size
            val weekVolumeKg = weekWorkouts.sumOf { it.session.totalVolumeKg }

            val weekFoodsByDay = allFoods
                .filter { it.dateKey in last7DateKeys }
                .groupBy { it.dateKey }
            val loggedDays = weekFoodsByDay.size
            val measuredDays = weekFoodsByDay.values.mapNotNull { it.completeEnergy() }
            val avgCal = measuredDays.takeIf { it.isNotEmpty() }?.average()?.roundToInt() ?: 0
            val avgProtein = averageProtein(weekFoodsByDay.values)

            val weekSteps = recentSteps.filter { it.dateKey in last7DateKeys }
            val avgSteps = if (weekSteps.isNotEmpty()) weekSteps.map { it.steps }.average().roundToInt() else 0

            val weightDeltaKg = computeSevenDayWeightDelta(biometrics, dayKey)

            // Composite 0–100 weekly consistency score
            val workoutScore = (workoutsCount.coerceAtMost(4) * 10) // up to 40
            val nutritionScore = (loggedDays.coerceAtMost(7) * 5) // up to 35
            val stepScore = ((avgSteps / goal.coerceAtLeast(1).toDouble()).coerceIn(0.0, 1.0) * 25.0).roundToInt() // up to 25
            val consistency = (workoutScore + nutritionScore + stepScore).coerceIn(0, 100)

            val insights = weeklyCoachingInsights(
                measuredDays.size, avgCal, avgProtein, configuredProfile, workoutsCount, weightDeltaKg, weightUnit
            )

            WeeklyReviewSummary(
                hasNutritionTargets = hasTargets,
                consistencyScore = consistency,
                workoutsThisWeek = workoutsCount,
                totalVolumeWeekKg = weekVolumeKg,
                avgCalories7d = avgCal,
                calorieTarget = configuredProfile?.calorieTarget ?: 0,
                avgSteps7d = avgSteps,
                weightDeltaKg = weightDeltaKg,
                endDate = dayKey,
                stepDays = weekSteps.size,
                totalSteps = weekSteps.sumOf { it.steps },
                calorieDays = measuredDays.size,
                cardioCount = weekCardio.size,
                activeDays = (weekWorkouts.map { it.session.dateKey } + weekCardio.map { it.dateKey }).distinct().size,
                coachingInsights = insights
            )
        }
    }

    val badges: StateFlow<List<AchievementBadge>> = _todayKeyFlow.flatMapLatest { dayKey ->
        combine(
            repository.observeWorkouts(),
            repository.observeLoggingStreakDays(anchorDateKey = dayKey),
            todaySummary,
            repository.observeStepsForDate(dayKey),
            habitsFlow
        ) { workouts, fuelStreak, summary, steps, habits ->
            val totalPrs = workouts.sumOf { it.session.prCount }
            val allHabitsDone = habits.isNotEmpty() && habits.all { it.completedToday }
            listOf(
                AchievementBadge(
                    id = "first_workout",
                    title = R.string.weekly_badge_first_workout_title,
                    subtitle = R.string.weekly_badge_first_workout_subtitle,
                    earned = workouts.isNotEmpty()
                ),
                AchievementBadge(
                    id = "fuel_streak",
                    title = R.string.weekly_badge_fuel_streak_title,
                    subtitle = R.string.weekly_badge_fuel_streak_subtitle,
                    earned = fuelStreak >= 3
                ),
                AchievementBadge(
                    id = "ten_k_steps",
                    title = R.string.weekly_badge_ten_k_steps_title,
                    subtitle = R.string.weekly_badge_ten_k_steps_subtitle,
                    earned = steps.steps >= 10000
                ),
                AchievementBadge(
                    id = "hydration_hero",
                    title = R.string.weekly_badge_hydration_hero_title,
                    subtitle = R.string.weekly_badge_hydration_hero_subtitle,
                    earned = summary.hasNutritionTargets && summary.waterTargetMl > 0 && summary.waterMl >= summary.waterTargetMl
                ),
                AchievementBadge(
                    id = "habit_sweep",
                    title = R.string.weekly_badge_habit_sweep_title,
                    subtitle = R.string.weekly_badge_habit_sweep_subtitle,
                    earned = allHabitsDone
                ),
                AchievementBadge(
                    id = "pr_crusher",
                    title = R.string.weekly_badge_pr_crusher_title,
                    subtitle = R.string.weekly_badge_pr_crusher_subtitle,
                    earned = totalPrs > 0
                )
            )
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val readinessVerdict: StateFlow<CompositeReadinessVerdict> = _todayKeyFlow.flatMapLatest { dayKey ->
        combine(
            repository.observeReadinessForDate(dayKey),
            todaySummary,
            repository.observeWorkouts(),
            repository.observeBiometrics(),
            _hcSnapshot
        ) { checkIn, summary, workouts, biometrics, hcSnap ->
            computeReadinessVerdict(
                dayKey = dayKey,
                checkIn = checkIn,
                summary = summary,
                workouts = workouts,
                biometrics = biometrics,
                hcSnap = hcSnap
            )
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = CompositeReadinessVerdict()
    )

    val allInjuries: StateFlow<List<InjuryPainLogEntity>> = repository.observeAllInjuries()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val activeInjuries: StateFlow<List<InjuryPainLogEntity>> = repository.observeActiveInjuries()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val cycleLogs: StateFlow<List<CycleLogEntity>> = repository.observeCycleLogs()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val mobilityRomLogs: StateFlow<List<MobilityRomLogEntity>> = repository.observeMobilityRomLogs()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val hybridLoad: StateFlow<HybridLoadReport> = _todayKeyFlow.flatMapLatest { dayKey ->
        combine(
            repository.observeWorkouts(),
            repository.observeCardioSessions(),
            readinessVerdict
        ) { workouts, cardio, verdict ->
            UnifiedFitnessIntelligence.computeHybridLoadReport(
                workouts = workouts,
                cardioSessions = cardio,
                todayKey = dayKey,
                readinessScore = verdict.score
            )
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = HybridLoadReport()
    )

    val rootCauseDiagnostics: StateFlow<List<RootCauseDiagnostic>> = _todayKeyFlow.flatMapLatest { dayKey ->
        val last7 = (0..6).map { CoreMetricDomain.shiftDateKey(dayKey, -it) }.toSet()
        val recent48h = setOf(dayKey, CoreMetricDomain.shiftDateKey(dayKey, -1))
        val coreDiagFlow = combine(
            hybridLoad,
            repository.observeReadinessForDate(dayKey),
            repository.observeFoodWindow(dayKey, 7),
            repository.observeConfiguredNutritionProfile(),
            activeInjuries
        ) { load, readiness, allFoods, profile, injuries ->
            DiagCoreTuple(load, readiness, allFoods, profile, injuries)
        }
        combine(
            coreDiagFlow,
            cycleLogs,
            repository.observeBiometrics(),
            _hcSnapshot,
            prefsFlow
        ) { core, cycles, biometrics, hcSnap, prefs ->
            val weekFoods = core.allFoods.filter { it.dateKey in last7 }.groupBy { it.dateKey }
            val avgCal = weekFoods.values.mapNotNull { it.completeEnergy() }.average().takeIf { it.isFinite() }?.roundToInt() ?: 0
            val avgPro = averageProtein(weekFoods.values)
            val cycleGuidance = if (prefs.cycleTrackingEnabled && cycles.isNotEmpty()) {
                UnifiedFitnessIntelligence.computeCycleGuidance(
                    cycleLogs = cycles,
                    cycleLengthDays = prefs.cycleLengthDays,
                    todayKey = dayKey
                )
            } else null
            val resolvedSleepHours = hcSnap?.freshSleepHoursFor(dayKey)
                ?: biometrics
                    .filter { it.sleepHours != null && it.sleepHours > 0.0 && it.dateKey in recent48h }
                    .maxWithOrNull(compareBy<BiometricLogEntity> { it.dateKey }.thenBy { it.recordedAtEpochMs })
                    ?.sleepHours
            UnifiedFitnessIntelligence.buildRootCauseDiagnostics(
                hybridLoad = core.load,
                readiness = core.readiness,
                avgCalories7d = avgCal,
                calorieTarget = core.profile?.calorieTarget ?: 0,
                avgProtein7d = avgPro,
                proteinTargetG = core.profile?.proteinTargetG ?: 0,
                activeInjuries = core.injuries,
                cycleGuidance = cycleGuidance,
                avgSleepHours = resolvedSleepHours,
                hasNutritionTargets = core.profile != null
            )
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val diaryDates = repository.observeDiaryDates()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val uiState: StateFlow<WellnessUiState> = _todayKeyFlow.flatMapLatest { dayKey ->
        combine(
            repository.observeStepsForDate(dayKey),
            _hasActivityPermission,
            habitsFlow,
            repository.observeReadinessForDate(dayKey),
            hcStateFlow
        ) { steps, hasPerm, habits, readiness, hc ->
            WellnessUiState(
                todayDateKey = dayKey,
                todaySteps = steps,
                hasHardwareStepSensor = stepSensorManager.hasHardwareStepSensor(),
                hasActivityPermission = hasPerm,
                habits = habits,
                todayReadiness = readiness,
                healthConnectAvailability = hc.availability,
                healthConnectPermissionsGranted = hc.granted,
                healthConnectGrantedCount = hc.grantedCount,
                healthConnectTotalPermissions = hc.totalPermissions,
                healthConnectSnapshot = hc.snapshot,
                isSyncingHealthConnect = hc.syncing,
                healthConnectFeedback = hc.feedback
            )
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = WellnessUiState(
            hasHardwareStepSensor = stepSensorManager.hasHardwareStepSensor(),
            hasActivityPermission = stepSensorManager.hasActivityRecognitionPermission(),
            healthConnectAvailability = healthConnectManager.checkAvailability(),
            healthConnectTotalPermissions = healthConnectManager.requiredPermissions.size
        )
    )

    private data class DiagCoreTuple(
        val load: HybridLoadReport,
        val readiness: ReadinessLogEntity?,
        val allFoods: List<app.rynpace.github.data.local.FoodLogEntity>,
        val profile: app.rynpace.github.data.local.NutritionProfileEntity?,
        val injuries: List<InjuryPainLogEntity>
    )

    private data class HcTuple(
        val availability: HealthConnectAvailability,
        val granted: Boolean,
        val grantedCount: Int,
        val totalPermissions: Int,
        val snapshot: HealthConnectSnapshot?,
        val syncing: Boolean,
        val feedback: HealthConnectFeedback?
    )

    init {
        viewModelScope.launch {
            refreshHealthConnectStatus()
        }
    }

    fun consumeStatusMessage() {
        _statusMessage.value = null
    }

    fun quickAddWater(amountMl: Int) {
        viewModelScope.launch {
            repository.addHydration(currentTodayKey, amountMl)
            val waterUnit = prefsRepo?.preferencesFlow?.first()?.waterUnit ?: WaterUnit.ML
            _statusMessage.value = WellnessNotice.Label(R.string.wellness_notice_logged_water, UnitFormatters.formatWater(amountMl, waterUnit))
        }
    }

    fun onActivityPermissionUpdated(granted: Boolean) {
        _hasActivityPermission.value = granted || stepSensorManager.hasActivityRecognitionPermission()
        if (_hasActivityPermission.value) {
            startHardwareStepTrackingIfPermitted()
            _statusMessage.value = if (stepSensorManager.hasHardwareStepSensor()) {
                WellnessNotice.Label(R.string.wellness_notice_live_hardware_step_counter_enabled)
            } else {
                WellnessNotice.Label(R.string.wellness_notice_permission_granted_hardware_step_sensor_not_detected_on)
            }
        } else {
            _statusMessage.value = WellnessNotice.Label(R.string.wellness_notice_activity_permission_denied_you_can_still_log_steps)
        }
    }

    fun setHardwareStepTrackingActive(active: Boolean) {
        if (active) {
            if (sensorJob?.isActive != true) {
                startHardwareStepTrackingIfPermitted()
            }
        } else {
            sensorJob?.cancel()
            sensorJob = null
            stepSensorManager.flushCheckpoint()
        }
    }

    private fun startHardwareStepTrackingIfPermitted() {
        sensorJob?.cancel()
        if (!stepSensorManager.hasHardwareStepSensor() || !stepSensorManager.hasActivityRecognitionPermission()) {
            return
        }
        sensorJob = viewModelScope.launch {
            stepSensorManager.observeHardwareDailySteps().collect { hardwareSteps ->
                reconcileHardwareSteps(currentTodayKey, hardwareSteps)
            }
        }
    }

    /**
     * Reconciles a hardware daily step reading against the persisted Room row for [dayKey]
     * (never relying on a potentially stale [uiState] snapshot) so Health Connect or earlier
     * persisted counts for that day are never overwritten downward (#104).
     */
    private val stepWrites = Mutex()

    // Manual changes are deltas. Sensor and Health Connect samples are overlapping daily totals.
    internal suspend fun reconcileHardwareSteps(dayKey: String, hardwareSteps: Int): Int =
        stepWrites.withLock {
            val saved = repository.observeStepsForDate(dayKey).first()
            if (hardwareSteps > saved.steps) {
                repository.updateDailySteps(dayKey, hardwareSteps, saved.goalSteps)
            }
            maxOf(hardwareSteps, saved.steps)
        }

    fun addManualSteps(delta: Int) {
        val dayKey = currentTodayKey
        viewModelScope.launch {
            stepWrites.withLock {
                val saved = repository.observeStepsForDate(dayKey).first()
                val next = (saved.steps.toLong() + delta).coerceIn(0, Int.MAX_VALUE.toLong())
                repository.updateDailySteps(dayKey, next.toInt(), saved.goalSteps)
            }
        }
    }

    fun updateStepGoal(goalSteps: Int) {
        val dayKey = currentTodayKey
        val clamped = goalSteps.coerceIn(1000, 50000)
        viewModelScope.launch {
            stepWrites.withLock {
                val saved = repository.observeStepsForDate(dayKey).first()
                repository.updateDailySteps(dayKey, saved.steps, clamped)
            }
            _statusMessage.value = WellnessNotice.Label(R.string.wellness_notice_daily_step_goal_updated_to, clamped)
        }
    }

    fun toggleHabit(item: HabitWithStatus) {
        val dayKey = currentTodayKey
        viewModelScope.launch {
            repository.toggleHabitCompletion(item.habit.id, dayKey, item.completedToday)
        }
    }

    fun addHabit(name: String, category: String, targetLabel: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            repository.addHabit(name, category, targetLabel)
            _statusMessage.value = WellnessNotice.Label(R.string.wellness_notice_added_habit, name.trim())
        }
    }

    fun addAndCompleteHabit(name: String, category: String, targetLabel: String) {
        if (name.isBlank()) return
        val dayKey = currentTodayKey
        viewModelScope.launch {
            repository.addAndCompleteHabit(name, category, targetLabel, dayKey)
            _statusMessage.value = WellnessNotice.Label(R.string.wellness_notice_added_habit, name.trim())
        }
    }

    fun deleteHabit(id: Long) {
        viewModelScope.launch { deleteHabitSuspend(id) }
    }

    suspend fun deleteHabitSuspend(id: Long): PendingUndoEntry<app.rynpace.github.data.DeletedHabitSnapshot>? {
        val item = repository.takeAndDeleteHabit(id) ?: return null
        return undoQueue.enqueue(label = item.habit.name, payload = item)
    }

    fun completeMobilityRoutine(routineTitle: String) {
        val dayKey = currentTodayKey
        viewModelScope.launch {
            val mobilityHabit = uiState.value.habits.firstOrNull {
                it.habit.name.contains("mobility", ignoreCase = true) ||
                    it.habit.name.contains("stretch", ignoreCase = true)
            }
            if (mobilityHabit != null && !mobilityHabit.completedToday) {
                repository.toggleHabitCompletion(mobilityHabit.habit.id, dayKey, currentlyCompleted = false)
            }
            _statusMessage.value = WellnessNotice.Label(R.string.wellness_notice_completed_daily_mobility_checked_off, routineTitle)
        }
    }

    fun saveReadiness(sleepQuality: Int, energy: Int, soreness: Int, stress: Int, notes: String) {
        val dayKey = currentTodayKey
        viewModelScope.launch {
            repository.saveReadiness(dayKey, sleepQuality, energy, soreness, stress, notes)
            _statusMessage.value = WellnessNotice.Label(R.string.ux_saved)
        }
    }

    // --- Android Health Connect ---
    private fun emitHealthConnectFeedback(
        title: WellnessNotice,
        detail: WellnessNotice,
        tone: HealthConnectFeedbackTone
    ) {
        _hcFeedback.value = HealthConnectFeedback(title = title, detail = detail, tone = tone)
        _statusMessage.value = detail
    }

    fun refreshHealthConnectStatus() {
        viewModelScope.launch {
            val availability = healthConnectManager.checkAvailability()
            _hcAvailability.value = availability
            if (availability != HealthConnectAvailability.AVAILABLE) {
                _hcGranted.value = false
                _hcGrantedCount.value = 0
                return@launch
            }
            val req = healthConnectManager.requiredPermissions
            val granted = healthConnectManager.getGrantedPermissions()
            val matchedCount = req.count { it in granted }
            val wasConnected = _hcGranted.value || _hcGrantedCount.value > 0
            _hcGrantedCount.value = matchedCount
            _hcGranted.value = req.isNotEmpty() && granted.containsAll(req)
            if (healthConnectManager.revocationPending.value) {
                _hcFeedback.value = null
            } else if (wasConnected && matchedCount == 0) {
                emitHealthConnectFeedback(
                    title = WellnessNotice.Label(R.string.wellness_health_connect_access_revoked),
                    detail = WellnessNotice.Label(R.string.wellness_health_connect_permissions_were_revoked_in),
                    tone = HealthConnectFeedbackTone.WARNING
                )
            }
        }
    }

    fun reportHealthConnectUnavailable(
        availability: HealthConnectAvailability,
        customDetail: WellnessNotice? = null
    ) {
        _hcAvailability.value = availability
        _hcGranted.value = false
        _hcGrantedCount.value = 0
        when (availability) {
            HealthConnectAvailability.UPDATE_REQUIRED -> emitHealthConnectFeedback(
                title = WellnessNotice.Label(R.string.wellness_health_connect_update_required),
                detail = customDetail ?: WellnessNotice.Label(R.string.wellness_update_or_install_the_health_connect),
                tone = HealthConnectFeedbackTone.WARNING
            )
            HealthConnectAvailability.UNAVAILABLE -> emitHealthConnectFeedback(
                title = WellnessNotice.Label(R.string.wellness_health_connect_unavailable),
                detail = customDetail ?: WellnessNotice.Label(R.string.wellness_health_connect_is_not_supported_or),
                tone = HealthConnectFeedbackTone.WARNING
            )
            HealthConnectAvailability.AVAILABLE -> emitHealthConnectFeedback(
                title = WellnessNotice.Label(R.string.wellness_permission_dialog_unavailable),
                detail = customDetail ?: WellnessNotice.Label(R.string.wellness_could_not_open_the_health_connect),
                tone = HealthConnectFeedbackTone.ERROR
            )
        }
    }

    fun onHealthConnectPermissionsResult(grantedPermissions: Set<String>) {
        val req = healthConnectManager.requiredPermissions
        val matchedCount = req.count { it in grantedPermissions }
        val allGranted = req.isNotEmpty() && grantedPermissions.containsAll(req)
        _hcGrantedCount.value = matchedCount
        _hcGranted.value = allGranted
        when {
            allGranted -> {
                emitHealthConnectFeedback(
                    title = WellnessNotice.Label(R.string.wellness_health_connect_connected),
                    detail = WellnessNotice.Count(R.plurals.wellness_all_permissions, req.size),
                    tone = HealthConnectFeedbackTone.SUCCESS
                )
                syncFromHealthConnect()
            }
            matchedCount > 0 -> {
                emitHealthConnectFeedback(
                    title = WellnessNotice.Label(R.string.wellness_partial_health_connect_access),
                    detail = WellnessNotice.Count(R.plurals.wellness_granted, req.size, matchedCount),
                    tone = HealthConnectFeedbackTone.WARNING
                )
                syncFromHealthConnect()
            }
            else -> {
                emitHealthConnectFeedback(
                    title = WellnessNotice.Label(R.string.wellness_permissions_not_granted),
                    detail = WellnessNotice.Label(R.string.wellness_health_connect_permissions_were_not_granted),
                    tone = HealthConnectFeedbackTone.WARNING
                )
            }
        }
    }

    fun addInjuryLog(
        bodyRegion: String,
        side: String,
        painScale: Int,
        painType: String,
        notes: String
    ) {
        val dayKey = currentTodayKey
        viewModelScope.launch {
            repository.saveInjuryLog(
                InjuryPainLogEntity(
                    dateKey = dayKey,
                    bodyRegion = bodyRegion,
                    side = side,
                    painScale = painScale.coerceIn(1, 10),
                    painType = painType,
                    active = true,
                    notes = notes.trim()
                )
            )
            _statusMessage.value = WellnessNotice.Label(R.string.wellness_notice_logged_pain_train_will_suggest_safe_swaps, bodyRegion, painScale)
        }
    }

    fun resolveInjury(id: Long) {
        viewModelScope.launch {
            repository.setInjuryActive(id, active = false)
            _statusMessage.value = WellnessNotice.Label(R.string.wellness_notice_marked_pain_flag_resolved)
        }
    }

    fun deleteInjury(id: Long) {
        viewModelScope.launch {
            repository.deleteInjuryLog(id)
            _statusMessage.value = WellnessNotice.Label(R.string.wellness_notice_removed_pain_log)
        }
    }

    fun addCycleLog(
        isPeriodStart: Boolean,
        phaseOverride: String,
        symptoms: List<String>,
        energyMood: Int,
        notes: String
    ) {
        val dayKey = currentTodayKey
        viewModelScope.launch {
            repository.addCycleLog(
                CycleLogEntity(
                    dateKey = dayKey,
                    isPeriodStart = isPeriodStart,
                    phaseOverride = phaseOverride,
                    symptomsCsv = symptoms.joinToString(","),
                    energyMood = energyMood.takeIf { it in 1..5 } ?: 0,
                    energyMoodRecorded = energyMood in 1..5,
                    notes = notes.trim()
                )
            )
            _statusMessage.value = WellnessNotice.Label(R.string.wellness_notice_saved_cycle_check_in)
        }
    }

    fun addMobilityRomLog(
        jointMetric: String,
        scoreValue: Double,
        unit: String,
        side: String,
        notes: String
    ) {
        val dayKey = currentTodayKey
        viewModelScope.launch {
            repository.addMobilityRomLog(
                MobilityRomLogEntity(
                    dateKey = dayKey,
                    jointMetric = jointMetric,
                    scoreValue = scoreValue,
                    unit = unit,
                    side = side,
                    notes = notes.trim()
                )
            )
            _statusMessage.value = WellnessNotice.Label(R.string.wellness_notice_logged_rom, jointMetric, scoreValue, unit)
        }
    }

    fun deleteMobilityRomLog(id: Long) {
        viewModelScope.launch {
            repository.deleteMobilityRomLog(id)
            _statusMessage.value = WellnessNotice.Label(R.string.wellness_notice_removed_rom_entry)
        }
    }

    /**
     * Persists a Health Connect snapshot into local Room tables:
     * - Weight measurements preserve each record's original dateKey and epoch timestamp via externalRecordId.
     * - Only dedicated RestingHeartRateRecord entries populate restingHrBpm (never ordinary HeartRateRecord).
     * - Sleep duration is upserted on [dayKey] without touching weight or resting HR rows.
     */
    suspend fun applyHealthConnectSnapshot(dayKey: String, snap: HealthConnectSnapshot) {
        val resolvedSleepKey = snap.lastNightSleepHours
            ?.takeIf { it > 0.0 }
            ?.let { snap.resolvedSleepDateKeyForStorage(fallbackDayKey = dayKey) }
        val normalizedSnap = if (resolvedSleepKey != null && snap.sleepDateKey.isNullOrBlank()) {
            snap.copy(sleepDateKey = resolvedSleepKey)
        } else {
            snap
        }
        _hcSnapshot.value = normalizedSnap
        normalizedSnap.todaySteps?.let { reconcileHardwareSteps(dayKey, it) }
        repository.upsertHealthConnectWeights(normalizedSnap.weightMeasurements)
        normalizedSnap.latestRestingHr?.let { rhr ->
            repository.upsertHealthConnectRestingHr(rhr)
        }
        if (resolvedSleepKey != null) {
            val sleepHrs = normalizedSnap.lastNightSleepHours ?: return
            repository.upsertHealthConnectBiometric(
                dateKey = resolvedSleepKey,
                weightKg = null,
                restingHrBpm = null,
                sleepHours = sleepHrs
            )
        }
    }

    fun syncFromHealthConnect(preferredPackageHint: String = "") {
        val dayKey = currentTodayKey
        viewModelScope.launch {
            _isSyncingHc.value = true
            try {
                val availability = healthConnectManager.checkAvailability()
                _hcAvailability.value = availability
                if (availability != HealthConnectAvailability.AVAILABLE) {
                    reportHealthConnectUnavailable(availability)
                    return@launch
                }

                // Refresh live permission grants before reading to detect mid-session revocation (#127)
                val req = healthConnectManager.requiredPermissions
                val grantedNow = healthConnectManager.getGrantedPermissions()
                val matchedCount = req.count { it in grantedNow }
                _hcGrantedCount.value = matchedCount
                _hcGranted.value = req.isNotEmpty() && grantedNow.containsAll(req)
                if (matchedCount == 0) {
                    emitHealthConnectFeedback(
                        title = WellnessNotice.Label(R.string.wellness_permissions_required),
                        detail = WellnessNotice.Label(R.string.wellness_health_connect_permissions_are_not_granted),
                        tone = HealthConnectFeedbackTone.WARNING
                    )
                    return@launch
                }

                val result = healthConnectManager.readTodaySnapshot(preferredPackageHint = preferredPackageHint)
                result.fold(
                    onSuccess = { snap ->
                        applyHealthConnectSnapshot(dayKey, snap)
                        prefsRepo?.markHealthSync(write = false)
                        val weightUnit = prefsRepo?.preferencesFlow?.first()?.weightUnit ?: WeightUnit.KG
                        val summaryParts = buildList {
                            snap.todaySteps?.let { add(WellnessNotice.Count(R.plurals.wellness_steps_count, it)) }
                            snap.latestWeightKg?.let { add(WellnessNotice.Value(UnitFormatters.formatWeight(it, weightUnit, 1))) }
                            snap.latestRestingHrBpm?.let { add(WellnessNotice.Label(R.string.wellness_resting_bpm, it)) }
                            val primarySleep = snap.lastNightSleepHours
                            val napSleep = snap.napSleepHours
                            when {
                                primarySleep != null && napSleep != null && napSleep > 0.0 -> {
                                    val total24h = snap.rolling24hSleepHours ?: (primarySleep + napSleep)
                                    add(WellnessNotice.Label(R.string.wellness_sleep_and_naps, primarySleep, napSleep, total24h))
                                }
                                primarySleep != null -> add(WellnessNotice.Label(R.string.wellness_hours_asleep, primarySleep))
                                napSleep != null && napSleep > 0.0 -> add(WellnessNotice.Label(R.string.wellness_hours_nap, napSleep))
                            }
                        }
                        val issueNotes = buildList {
                            if (snap.deniedMetrics.isNotEmpty()) {
                                add(WellnessNotice.Label(R.string.wellness_permissions_needed, WellnessNotice.Joined(snap.deniedMetrics.map(::metricLabel), ", ")))
                            } else if (!snap.restingHrPermissionGranted) {
                                add(WellnessNotice.Label(R.string.wellness_resting_hr_permission_not_granted))
                            }
                            if (snap.metricErrors.isNotEmpty()) {
                                add(WellnessNotice.Label(R.string.wellness_read_issues, WellnessNotice.Joined(snap.metricErrors.keys.map(::metricLabel), ", ")))
                            }
                        }
                        val issues = WellnessNotice.Joined(issueNotes, " • ")
                        val summary = WellnessNotice.Joined(summaryParts, " • ")
                        when {
                            summaryParts.isNotEmpty() && issueNotes.isEmpty() -> emitHealthConnectFeedback(
                                title = WellnessNotice.Label(R.string.wellness_sync_complete),
                                detail = WellnessNotice.Label(R.string.wellness_synced_from_health_connect, summary),
                                tone = HealthConnectFeedbackTone.SUCCESS
                            )
                            summaryParts.isNotEmpty() -> emitHealthConnectFeedback(
                                title = WellnessNotice.Label(R.string.wellness_partial_sync_complete),
                                detail = WellnessNotice.Label(R.string.wellness_sync_with_issues, summary, issues),
                                tone = HealthConnectFeedbackTone.WARNING
                            )
                            snap.metricErrors.isNotEmpty() -> emitHealthConnectFeedback(
                                title = WellnessNotice.Label(R.string.wellness_health_connect_read_error),
                                detail = WellnessNotice.Label(R.string.wellness_health_connect_sync_failed, issues),
                                tone = HealthConnectFeedbackTone.ERROR
                            )
                            issueNotes.isNotEmpty() -> emitHealthConnectFeedback(
                                title = WellnessNotice.Label(R.string.wellness_access_partially_denied),
                                detail = WellnessNotice.Label(R.string.wellness_health_connect_sync_incomplete, issues),
                                tone = HealthConnectFeedbackTone.WARNING
                            )
                            else -> emitHealthConnectFeedback(
                                title = WellnessNotice.Label(R.string.wellness_up_to_date_no_new_records),
                                detail = WellnessNotice.Label(R.string.wellness_connected_to_health_connect_no_wearable),
                                tone = HealthConnectFeedbackTone.INFO
                            )
                        }
                    },
                    onFailure = {
                        val msg = WellnessNotice.Label(R.string.wellness_check_health_connect_access_and_try)
                        emitHealthConnectFeedback(
                            title = WellnessNotice.Label(R.string.wellness_sync_failed_title),
                            detail = msg,
                            tone = HealthConnectFeedbackTone.ERROR
                        )
                    }
                )
            } finally {
                _isSyncingHc.value = false
            }
        }
    }

    fun pushTodayToHealthConnect() = pushTodayToHealthConnect(includeWeightHistory = false)

    fun pushTodayToHealthConnect(includeWeightHistory: Boolean) {
        val dayKey = currentTodayKey
        viewModelScope.launch {
            _isSyncingHc.value = true
            try {
                val availability = healthConnectManager.checkAvailability()
                _hcAvailability.value = availability
                if (availability != HealthConnectAvailability.AVAILABLE) {
                    reportHealthConnectUnavailable(availability)
                    return@launch
                }

                val grantedNow = healthConnectManager.getGrantedPermissions()
                val canWriteSteps = healthConnectManager.stepsWritePermission.let { it.isNotEmpty() && it in grantedNow }
                val canWriteWeight = healthConnectManager.weightWritePermission.let { it.isNotEmpty() && it in grantedNow }
                if (!canWriteSteps && !canWriteWeight) {
                    emitHealthConnectFeedback(
                        title = WellnessNotice.Label(R.string.wellness_write_permissions_required),
                        detail = WellnessNotice.Label(R.string.wellness_grant_steps_or_weight_write_permissions),
                        tone = HealthConnectFeedbackTone.WARNING
                    )
                    return@launch
                }

                val steps = uiState.value.todaySteps.steps
                val exportableWeights = HealthConnectManager.selectExportableLocalWeights(
                    biometrics = repository.getAllBiometricsOnce(),
                    todayDateKey = dayKey,
                    includeHistory = includeWeightHistory
                )
                if (steps <= 0 && exportableWeights.isEmpty()) {
                    emitHealthConnectFeedback(
                        title = WellnessNotice.Label(R.string.wellness_nothing_to_push_yet),
                        detail = WellnessNotice.Label(R.string.wellness_no_local_steps_or_body_weight),
                        tone = HealthConnectFeedbackTone.INFO
                    )
                    return@launch
                }

                var pushedCount = 0
                val writeErrors = mutableListOf<WellnessNotice>()
                if (steps > 0 && canWriteSteps) {
                    val stepRes = healthConnectManager.writeStepsSample(steps)
                    if (stepRes.isSuccess) pushedCount++
                    else writeErrors.add(WellnessNotice.Label(R.string.wellness_steps_write_failed_check_permissions_and))
                }
                if (canWriteWeight) {
                    exportableWeights.forEach { entry ->
                        val weight = entry.weightKg ?: return@forEach
                        val writeResult = healthConnectManager.writeWeightKg(
                            weightKg = weight,
                            measuredAtEpochMs = entry.recordedAtEpochMs,
                            clientRecordId = "coremetric_weight_${entry.id}_${entry.recordedAtEpochMs}"
                        )
                        if (writeResult.isSuccess) {
                            pushedCount++
                        } else {
                            writeErrors.add(WellnessNotice.Label(R.string.wellness_weight_write_failed_check_permissions_and))
                        }
                    }
                }
                if (pushedCount > 0) prefsRepo?.markHealthSync(write = true)
                when {
                    pushedCount > 0 && writeErrors.isEmpty() -> emitHealthConnectFeedback(
                        title = WellnessNotice.Label(R.string.wellness_exported_to_health_connect),
                        detail = WellnessNotice.Count(R.plurals.wellness_exported_count, pushedCount),
                        tone = HealthConnectFeedbackTone.SUCCESS
                    )
                    pushedCount > 0 -> emitHealthConnectFeedback(
                        title = WellnessNotice.Label(R.string.wellness_partial_export_to_health_connect),
                        detail = WellnessNotice.Count(R.plurals.wellness_partial_count, pushedCount, writeErrors.first()),
                        tone = HealthConnectFeedbackTone.WARNING
                    )
                    writeErrors.isNotEmpty() -> emitHealthConnectFeedback(
                        title = WellnessNotice.Label(R.string.wellness_push_to_health_connect_failed),
                        detail = WellnessNotice.Label(R.string.wellness_could_not_write_to_health_connect, writeErrors.first()),
                        tone = HealthConnectFeedbackTone.ERROR
                    )
                    else -> emitHealthConnectFeedback(
                        title = WellnessNotice.Label(R.string.wellness_write_permissions_required),
                        detail = WellnessNotice.Label(R.string.wellness_grant_write_access_for_the_logged),
                        tone = HealthConnectFeedbackTone.WARNING
                    )
                }
            } finally {
                _isSyncingHc.value = false
            }
        }
    }

    companion object {
        /**
         * Computes the 7-day weight delta strictly within the selected 7-day window ending at
         * [anchorDateKey] (#118):
         * - Only weigh-ins whose `dateKey` falls within the 7-day window are eligible.
         * - Deduplicates multiple same-day weigh-ins to the latest measurement per calendar day.
         * - Requires at least 2 distinct calendar days in the week; NEVER falls back to older
         *   historical records outside the 7-day window.
         */
        fun computeSevenDayWeightDelta(
            biometrics: List<BiometricLogEntity>,
            anchorDateKey: String
        ): Double? {
            val last7DateKeys = (0..6).map { CoreMetricDomain.shiftDateKey(anchorDateKey, -it) }.toSet()
            val dailyWeightsInWeek = biometrics
                .filter { it.weightKg != null && it.dateKey in last7DateKeys }
                .groupBy { it.dateKey }
                .values
                .mapNotNull { dayEntries ->
                    dayEntries.maxWithOrNull(
                        compareBy<BiometricLogEntity> { it.recordedAtEpochMs }.thenBy { it.id }
                    )
                }
                .sortedBy { it.dateKey }
            if (dailyWeightsInWeek.size < 2) return null
            val earliest = dailyWeightsInWeek.first().weightKg ?: return null
            val latest = dailyWeightsInWeek.last().weightKg ?: return null
            return latest - earliest
        }

        /**
         * Pure readiness verdict evaluator.
         * Never issues an authoritative score or "GREEN LIGHT / Primed to Push PRs" verdict
         * unless recent recovery evidence (today's morning check-in or sleep logged within 48h) exists.
         */
        fun computeReadinessVerdict(
            dayKey: String,
            checkIn: ReadinessLogEntity?,
            summary: TodayCrossTabSummary,
            workouts: List<app.rynpace.github.data.local.WorkoutSessionWithSets>,
            biometrics: List<BiometricLogEntity>,
            hcSnap: HealthConnectSnapshot?
        ): CompositeReadinessVerdict {
            val todayCheck = checkIn?.takeIf { it.dateKey == dayKey }
            val yesterdayKey = CoreMetricDomain.shiftDateKey(dayKey, -1)
            val recent48hKeys = setOf(dayKey, yesterdayKey)
            val recentSets = workouts
                .filter { it.session.dateKey in recent48hKeys }
                .sumOf { session -> session.sets.count(UnifiedFitnessIntelligence::isCompletedWorkingSet) }

            // Only factor in today's or yesterday's sleep logs (never stale days/weeks-old logs or stale HC snapshots)
            val sleepEntry = biometrics
                .filter { it.sleepHours != null && it.sleepHours > 0.0 && it.dateKey in recent48hKeys }
                .maxWithOrNull(compareBy<BiometricLogEntity> { it.dateKey }.thenBy { it.recordedAtEpochMs })
            val connected = hcSnap?.freshSleepHoursFor(dayKey)
            // Dates are canonical ISO local dates. Use the newest eligible night.
            // For a same-night disagreement retain the local diary and flag uncertainty.
            val connectedDate = if (connected != null) hcSnap.effectiveSleepDateKey() else null
            val useDevice = connectedDate != null && (sleepEntry == null || connectedDate > sleepEntry.dateKey)
            val sleepHrs = if (useDevice) connected else sleepEntry?.sleepHours
            val sleepDate = if (useDevice) connectedDate else sleepEntry?.dateKey
            val conflicting = connected != null && sleepEntry != null && sleepEntry.dateKey == connectedDate &&
                kotlin.math.abs(connected - (sleepEntry.sleepHours ?: 0.0)) >= 1.0

            val hydrationPct: Int? = if (summary.hasNutritionTargets && summary.waterTargetMl > 0) {
                ((summary.waterMl.toDouble() / summary.waterTargetMl.toDouble()) * 100.0)
                    .roundToInt()
                    .coerceIn(0, 120)
            } else {
                null
            }

            val loadText = when {
                recentSets == 0 -> WellnessNotice.Label(R.string.wellness_no_sets_logged)
                recentSets <= 18 -> WellnessNotice.Count(R.plurals.wellness_load_light, recentSets)
                recentSets <= 32 -> WellnessNotice.Count(R.plurals.wellness_load_mod, recentSets)
                else -> WellnessNotice.Count(R.plurals.wellness_load_heavy, recentSets)
            }
            val hydroText = hydrationPct?.let { WellnessNotice.Label(R.string.wellness_water_percent, it.coerceAtMost(100)) }
                ?: if (summary.waterMl > 0) WellnessNotice.Label(R.string.wellness_water_ml, summary.waterMl) else WellnessNotice.Label(R.string.wellness_water)

            val limited = conflicting || sleepDate != dayKey || todayCheck == null ||
                hydrationPct == null || summary.waterMl <= 0 || recentSets == 0
            val evidence = WellnessNotice.Joined(buildList {
                add(WellnessNotice.Label(R.string.wellness_estimate_for, dayKey))
                add(if (todayCheck == null) WellnessNotice.Label(R.string.wellness_no_check_in_today) else WellnessNotice.Label(R.string.wellness_check_in_weight))
                add(if (sleepDate == null) WellnessNotice.Label(R.string.wellness_no_recent_sleep_record) else WellnessNotice.Label(R.string.wellness_sleep_from, sleepDate))
                if (sleepDate != null) add(if (useDevice) WellnessNotice.Label(R.string.wellness_from_health_connect) else WellnessNotice.Label(R.string.wellness_from_the_diary))
                if (conflicting) add(WellnessNotice.Label(R.string.wellness_sleep_records_disagree_by_at_least))
                add(WellnessNotice.Count(R.plurals.wellness_working_sets, recentSets, yesterdayKey, dayKey))
                if (recentSets == 0) add(WellnessNotice.Label(R.string.wellness_missing_workouts_can_understate_fatigue))
                if (summary.waterMl <= 0) add(WellnessNotice.Label(R.string.wellness_no_water_logged_today))
                if (hydrationPct == null) add(WellnessNotice.Label(R.string.wellness_no_hydration_target))
                add(WellnessNotice.Label(R.string.wellness_logged_water_is_an_incomplete_measure))
            }, " ")

            val hasRecoveryEvidence = todayCheck != null || sleepHrs != null
            if (!hasRecoveryEvidence) {
                return CompositeReadinessVerdict(
                    score = null,
                    hasSufficientData = false,
                    tierTag = WellnessNotice.Label(R.string.wellness_check_in_needed),
                    verdictHeadline = WellnessNotice.Label(R.string.wellness_log_recovery_to_unlock_readiness),
                    guidance = WellnessNotice.Label(R.string.wellness_no_sleep_or_morning_check_in),
                    sleepFactor = WellnessNotice.Label(R.string.wellness_sleep_missing),
                    loadFactor = loadText,
                    hydrationFactor = hydroText,
                    hasManualCheckIn = false, evidence = evidence
                )
            }

            // Objective score (0-100) from 48h set fatigue, verified recent sleep, and hydration progress
            val fatiguePenalty = when {
                recentSets >= 36 -> 22
                recentSets >= 22 -> 12
                recentSets >= 10 -> 5
                else -> 0
            }
            val sleepBonus = when {
                sleepHrs == null -> 0
                sleepHrs >= 7.5 -> 12
                sleepHrs >= 6.5 -> 4
                sleepHrs >= 5.5 -> -8
                else -> -16
            }
            val hydrationBonus = when {
                hydrationPct == null -> 0
                hydrationPct >= 75 -> 6
                hydrationPct >= 40 -> 2
                else -> 0
            }
            val objectiveScore = (72 - fatiguePenalty + sleepBonus + hydrationBonus).coerceIn(25, 98)

            val finalScore = if (todayCheck != null) {
                ((todayCheck.readinessScore * 0.72) + (objectiveScore * 0.28)).roundToInt().coerceIn(10, 100)
            } else {
                objectiveScore
            }

            val (tier, headline, advice) = when {
                finalScore >= 78 -> Triple(
                    WellnessNotice.Label(R.string.wellness_green_light),
                    WellnessNotice.Label(R.string.wellness_recovery_signals_look_favorable),
                    WellnessNotice.Label(R.string.wellness_if_you_feel_well_during_warm)
                )
                finalScore >= 55 -> Triple(
                    WellnessNotice.Label(R.string.wellness_train_smart),
                    WellnessNotice.Label(R.string.wellness_moderate_load_rpe_7_8),
                    WellnessNotice.Label(R.string.wellness_solid_baseline_readiness_stick_to_planned)
                )
                else -> Triple(
                    WellnessNotice.Label(R.string.wellness_active_recovery),
                    WellnessNotice.Label(R.string.wellness_deload_mobility_steps),
                    WellnessNotice.Label(R.string.wellness_fatigue_is_elevated_swap_heavy_top)
                )
            }

            val sleepText = sleepHrs?.let { WellnessNotice.Label(R.string.wellness_sleep_hours, it) }
                ?: todayCheck?.let { WellnessNotice.Label(R.string.wellness_sleep_rating, it.sleepQuality) }
                ?: WellnessNotice.Label(R.string.wellness_sleep_missing)

            return CompositeReadinessVerdict(
                score = finalScore,
                hasSufficientData = true,
                tierTag = tier,
                verdictHeadline = if (limited) WellnessNotice.Label(R.string.wellness_check_how_you_feel_before_training) else headline,
                guidance = if (limited) WellnessNotice.Label(R.string.wellness_this_estimate_uses_incomplete_or_conflicting) else advice,
                sleepHours = sleepHrs,
                sleepDateKey = sleepDate,
                sleepFactor = sleepText,
                loadFactor = loadText,
                hydrationFactor = hydroText,
                hasManualCheckIn = todayCheck != null, limitedEvidence = limited, evidence = evidence
            )
        }

        fun factory(
            repository: CoreMetricRepository,
            stepSensorManager: StepSensorManager,
            healthConnectManager: HealthConnectManager,
            prefsRepo: UserPreferencesRepository? = null
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return WellnessViewModel(repository, stepSensorManager, healthConnectManager, prefsRepo) as T
            }
        }
    }
}

private fun averageProtein(days: Collection<List<app.rynpace.github.data.local.FoodLogEntity>>) =
    days.filter { foods -> foods.none { app.rynpace.github.data.local.MacroField.PROTEIN in it.missingFields.orEmpty().split(',') } }
        .map { foods -> foods.sumOf { it.proteinG } }.average().takeIf { it.isFinite() }?.roundToInt() ?: 0
