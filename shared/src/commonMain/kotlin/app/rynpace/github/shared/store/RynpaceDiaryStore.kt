package app.rynpace.github.shared.store

import app.rynpace.github.data.DailyEnergy
import app.rynpace.github.data.nutrition.MealTextParser
import app.rynpace.github.data.preferences.ThemeMode
import app.rynpace.github.data.preferences.WeightUnit
import app.rynpace.github.data.workout.ProgressionEngine
import app.rynpace.github.shared.engines.AdaptiveTdeeResult
import app.rynpace.github.shared.engines.GoalMode
import app.rynpace.github.shared.engines.SharedAdaptiveTdeeEngine
import app.rynpace.github.shared.engines.SharedCsvImportResult
import app.rynpace.github.shared.engines.SharedCsvMigrationParser
import app.rynpace.github.shared.platform.BarcodeScanOutcome
import app.rynpace.github.shared.platform.HealthSyncSummary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.roundToInt

@Serializable
data class SharedFoodLog(
    val id: Long,
    val name: String,
    val mealSlot: String,
    val quantityLabel: String,
    val calories: Int,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
    val fiberG: Double = 0.0,
)

@Serializable
data class SharedWorkoutSet(
    val id: Long,
    val exerciseId: String,
    val exerciseName: String,
    val weightKg: Double,
    val reps: Int,
    val rpe: Double = 8.0,
    val estimated1RmKg: Double,
)

@Serializable
data class SharedWeightLog(
    val id: Long,
    val label: String,
    val weightKg: Double,
)

@Serializable
data class SharedRoutine(
    val id: Long,
    val name: String,
    val dayLabel: String,
    val exerciseIds: List<String>,
)

@Serializable
data class SharedCardioLog(
    val id: Long,
    val modality: String,
    val durationMinutes: Int,
    val distanceKm: Double = 0.0,
    val caloriesKcal: Int = 0,
    val intervals: Int = 0,
)

@Serializable
data class RynpaceDiaryState(
    val nextId: Long = 100L,
    val calorieTarget: Int = 2250,
    val proteinTargetG: Int = 165,
    val carbsTargetG: Int = 240,
    val fatTargetG: Int = 70,
    val waterTargetMl: Int = 3000,
    val stepTarget: Int = 10_000,
    val waterMl: Int = 0,
    val stepsToday: Int = 0,
    val sleepHours: Double = 7.5,
    val restingHrBpm: Int = 56,
    val readinessScore: Int = 84,
    val darkTheme: Boolean = true,
    val usePounds: Boolean = false,
    val vaultLockEnabled: Boolean = false,
    val healthSyncEnabled: Boolean = false,
    val healthSourceLabel: String = "Local device",
    val goalMode: GoalMode = GoalMode.MAINTAIN,
    val onboardingCompleted: Boolean = true,
    val lastPrBanner: String = "",
    val aiProviderName: String = "GEMINI",
    val aiBaseUrl: String = "",
    val aiModelId: String = "",
    val aiShareToday: Boolean = true,
    val aiShareWorkouts: Boolean = true,
    val aiShareBiometrics: Boolean = false,
    val foods: List<SharedFoodLog> = emptyList(),
    val workoutSets: List<SharedWorkoutSet> = emptyList(),
    val weightHistory: List<SharedWeightLog> = emptyList(),
    val dailyCalorieHistory: List<Int> = emptyList(),
    val routines: List<SharedRoutine> = DEFAULT_SHARED_ROUTINES,
    val cardioLogs: List<SharedCardioLog> = emptyList(),
) {
    val consumedCalories: Int get() = foods.sumOf { it.calories }
    val consumedProteinG: Double get() = foods.sumOf { it.proteinG }
    val consumedCarbsG: Double get() = foods.sumOf { it.carbsG }
    val consumedFatG: Double get() = foods.sumOf { it.fatG }
    val consumedFiberG: Double get() = foods.sumOf { it.fiberG }

    val totalVolumeKg: Double get() = workoutSets.sumOf { it.weightKg * it.reps }
    val cardioKcal: Int get() = cardioLogs.sumOf { it.caloriesKcal }
    val cardioMinutes: Int get() = cardioLogs.sumOf { it.durationMinutes }
    val estimatedWorkoutMinutes: Int get() = if (workoutSets.isEmpty()) 0 else (workoutSets.size * 3).coerceIn(10, 180)
    val strengthKcal: Int
        get() = if (workoutSets.isEmpty()) 0 else DailyEnergy.strengthKcal(estimatedWorkoutMinutes, totalVolumeKg)
    val activityKcal: Int get() = DailyEnergy.activityKcal(strengthKcal, cardioKcal, stepsToday)
    val effectiveCalorieTarget: Int
        get() = DailyEnergy.budget(calorieTarget, 0, activityKcal, consumedCalories)?.total ?: calorieTarget
    val remainingCalories: Int get() = effectiveCalorieTarget - consumedCalories

    val weightUnit: WeightUnit get() = if (usePounds) WeightUnit.LB else WeightUnit.KG
    val themeMode: ThemeMode get() = if (darkTheme) ThemeMode.DARK else ThemeMode.LIGHT

    val latestWeightKg: Double? get() = weightHistory.lastOrNull()?.weightKg
    val bestSet1RmKg: Double get() = workoutSets.maxOfOrNull { it.estimated1RmKg } ?: 0.0

    val frequentFoods: List<SharedFoodLog>
        get() = foods.distinctBy { it.name.lowercase() }.take(8)

    val best1RmByExercise: Map<String, Double>
        get() = workoutSets.groupBy { it.exerciseName }
            .mapValues { (_, sets) -> sets.maxOfOrNull { it.estimated1RmKg } ?: 0.0 }

    val adaptiveTdee: AdaptiveTdeeResult
        get() {
            val allIntake = if (consumedCalories >= 400) {
                dailyCalorieHistory + consumedCalories
            } else {
                dailyCalorieHistory
            }
            return SharedAdaptiveTdeeEngine.estimate(
                weighInsAsc = weightHistory.map { it.label to it.weightKg },
                dailyCaloriesAsc = allIntake,
                goalMode = goalMode,
                fallbackCalorieTarget = calorieTarget,
            )
        }
}

val DEFAULT_SHARED_ROUTINES: List<SharedRoutine> = listOf(
    SharedRoutine(
        id = 1L,
        name = "Push Strength",
        dayLabel = "Mon / Thu",
        exerciseIds = listOf(
            "barbell-bench-press",
            "dumbbell-incline-bench-press",
            "barbell-overhead-press",
            "dumbbell-lateral-raise",
            "cable-rope-pushdown",
        ),
    ),
    SharedRoutine(
        id = 2L,
        name = "Pull Hypertrophy",
        dayLabel = "Tue / Fri",
        exerciseIds = listOf(
            "pull-ups",
            "barbell-bent-over-row",
            "machine-seated-cable-row",
            "suspension-face-pull",
            "dumbbell-hammer-curl",
        ),
    ),
    SharedRoutine(
        id = 3L,
        name = "Legs & Core",
        dayLabel = "Wed / Sat",
        exerciseIds = listOf(
            "barbell-squat",
            "barbell-romanian-deadlift",
            "bulgarian-split-squat",
            "standing-calf-raise-machine",
            "hanging-leg-raise",
        ),
    ),
)

/**
 * Offline-first, reactive KMP diary store persisting locally on both Android/JVM and iOS.
 */
class RynpaceDiaryStore(
    private val storage: RynpaceFileStorage = createDefaultFileStorage(),
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    private val _state = MutableStateFlow(loadInitial())
    val state: StateFlow<RynpaceDiaryState> = _state.asStateFlow()

    private fun loadInitial(): RynpaceDiaryState {
        val raw = storage.read() ?: return RynpaceDiaryState()
        return runCatching { json.decodeFromString<RynpaceDiaryState>(raw) }
            .getOrElse { RynpaceDiaryState() }
    }

    private fun mutate(transform: (RynpaceDiaryState) -> RynpaceDiaryState) {
        var latest: RynpaceDiaryState? = null
        _state.update { current ->
            transform(current).also { latest = it }
        }
        latest?.let { updated ->
            try {
                storage.write(json.encodeToString(updated))
            } catch (_: Throwable) {
                // Keep in-memory state responsive if local disk is unavailable.
            }
        }
    }

    fun logMealFromText(description: String, mealSlot: String = "Lunch"): Int {
        val parsed = MealTextParser.parseMealDescription(description)
        if (parsed.isEmpty()) return 0
        mutate { s ->
            var id = s.nextId
            val added = parsed.map { item ->
                SharedFoodLog(
                    id = id++,
                    name = item.matchedFood.name,
                    mealSlot = mealSlot,
                    quantityLabel = item.quantityLabel,
                    calories = item.calories.roundToInt().coerceAtLeast(1),
                    proteinG = (item.proteinG * 10.0).roundToInt() / 10.0,
                    carbsG = (item.carbsG * 10.0).roundToInt() / 10.0,
                    fatG = (item.fatG * 10.0).roundToInt() / 10.0,
                    fiberG = (item.fiberG * 10.0).roundToInt() / 10.0,
                )
            }
            s.copy(nextId = id, foods = added + s.foods)
        }
        return parsed.size
    }

    fun logCustomFood(
        name: String,
        mealSlot: String,
        calories: Int,
        proteinG: Double,
        carbsG: Double,
        fatG: Double,
    ) {
        val cleanName = name.trim().ifEmpty { "Quick Entry" }
        mutate { s ->
            val entry = SharedFoodLog(
                id = s.nextId,
                name = cleanName,
                mealSlot = mealSlot,
                quantityLabel = "1 serving",
                calories = calories.coerceAtLeast(0),
                proteinG = proteinG.coerceAtLeast(0.0),
                carbsG = carbsG.coerceAtLeast(0.0),
                fatG = fatG.coerceAtLeast(0.0),
            )
            s.copy(nextId = s.nextId + 1, foods = listOf(entry) + s.foods)
        }
    }

    fun deleteFood(id: Long) {
        mutate { s -> s.copy(foods = s.foods.filterNot { it.id == id }) }
    }

    fun addWater(deltaMl: Int) {
        mutate { s -> s.copy(waterMl = (s.waterMl + deltaMl).coerceIn(0, 12_000)) }
    }

    fun logWorkoutSet(
        exerciseId: String,
        exerciseName: String,
        weightKg: Double,
        reps: Int,
        rpe: Double = 8.0,
    ) {
        val safeWeight = weightKg.coerceIn(0.0, 600.0)
        val safeReps = reps.coerceIn(1, 100)
        val est1Rm = if (safeWeight > 0.0) {
            ProgressionEngine.estimateEnsemble1Rm(safeWeight, safeReps).estimated1RmKg
        } else {
            0.0
        }
        mutate { s ->
            val priorBest = s.workoutSets
                .filter { it.exerciseId == exerciseId || it.exerciseName.equals(exerciseName, ignoreCase = true) }
                .maxOfOrNull { it.estimated1RmKg } ?: 0.0
            val isPr = priorBest > 0.0 && est1Rm > priorBest + 0.25
            val prBanner = if (isPr) {
                val formatted = ((est1Rm * 10.0).roundToInt() / 10.0)
                "New PR! $exerciseName est. 1RM $formatted kg"
            } else {
                s.lastPrBanner
            }
            val set = SharedWorkoutSet(
                id = s.nextId,
                exerciseId = exerciseId,
                exerciseName = exerciseName,
                weightKg = safeWeight,
                reps = safeReps,
                rpe = rpe.coerceIn(5.0, 10.0),
                estimated1RmKg = est1Rm,
            )
            s.copy(
                nextId = s.nextId + 1,
                workoutSets = listOf(set) + s.workoutSets,
                lastPrBanner = prBanner,
            )
        }
    }

    fun dismissPrBanner() {
        mutate { s -> s.copy(lastPrBanner = "") }
    }

    fun deleteWorkoutSet(id: Long) {
        mutate { s -> s.copy(workoutSets = s.workoutSets.filterNot { it.id == id }) }
    }

    fun addRoutine(name: String, dayLabel: String, exerciseIds: List<String>) {
        val cleanName = name.trim().ifBlank { "Custom Split" }
        val validIds = exerciseIds.distinct().take(12)
        if (validIds.isEmpty()) return
        mutate { s ->
            val routine = SharedRoutine(
                id = s.nextId,
                name = cleanName,
                dayLabel = dayLabel.trim().ifBlank { "Flexible" },
                exerciseIds = validIds,
            )
            s.copy(nextId = s.nextId + 1, routines = listOf(routine) + s.routines)
        }
    }

    fun deleteRoutine(id: Long) {
        mutate { s -> s.copy(routines = s.routines.filterNot { it.id == id }) }
    }

    fun logCardio(
        modality: String,
        durationMinutes: Int,
        distanceKm: Double = 0.0,
        intervals: Int = 0,
    ) {
        val safeMinutes = durationMinutes.coerceIn(1, 360)
        val safeDistance = distanceKm.coerceIn(0.0, 300.0)
        val met = when (modality.lowercase()) {
            "run", "running" -> 9.8
            "hiit", "intervals" -> 10.5
            "row", "rowing" -> 8.5
            "cycle", "cycling" -> 7.5
            "swim", "swimming" -> 8.0
            else -> 5.5
        }
        val bodyKg = _state.value.latestWeightKg ?: 75.0
        val estimatedKcal = ((met * 3.5 * bodyKg / 200.0) * safeMinutes).roundToInt().coerceAtLeast(10)
        mutate { s ->
            val entry = SharedCardioLog(
                id = s.nextId,
                modality = modality.trim().ifBlank { "Cardio" },
                durationMinutes = safeMinutes,
                distanceKm = (safeDistance * 100.0).roundToInt() / 100.0,
                caloriesKcal = estimatedKcal,
                intervals = intervals.coerceIn(0, 60),
            )
            s.copy(nextId = s.nextId + 1, cardioLogs = listOf(entry) + s.cardioLogs)
        }
    }

    fun deleteCardio(id: Long) {
        mutate { s -> s.copy(cardioLogs = s.cardioLogs.filterNot { it.id == id }) }
    }

    fun logBodyWeight(weightKg: Double, label: String = "Today") {
        val safe = weightKg.coerceIn(25.0, 350.0)
        mutate { s ->
            val entry = SharedWeightLog(
                id = s.nextId,
                label = label,
                weightKg = (safe * 10.0).roundToInt() / 10.0,
            )
            val updatedCalHistory = if (s.consumedCalories >= 400) {
                (s.dailyCalorieHistory + s.consumedCalories).takeLast(21)
            } else {
                s.dailyCalorieHistory
            }
            s.copy(
                nextId = s.nextId + 1,
                weightHistory = (s.weightHistory + entry).takeLast(30),
                dailyCalorieHistory = updatedCalHistory,
            )
        }
    }

    fun recordDailyCalorieLog(calories: Int) {
        val safe = calories.coerceIn(400, 8500)
        mutate { s ->
            s.copy(dailyCalorieHistory = (s.dailyCalorieHistory + safe).takeLast(21))
        }
    }

    fun setGoalMode(mode: GoalMode) {
        mutate { s -> s.copy(goalMode = mode) }
    }

    fun applyAdaptiveTargets() {
        mutate { s ->
            val rec = s.adaptiveTdee
            s.copy(
                calorieTarget = rec.recommendedCalories.coerceIn(1000, 6000),
                proteinTargetG = rec.recommendedProteinG.coerceIn(40, 400),
                carbsTargetG = rec.recommendedCarbsG.coerceIn(20, 800),
                fatTargetG = rec.recommendedFatG.coerceIn(20, 250),
            )
        }
    }

    fun completeOnboarding(
        usePounds: Boolean,
        goalMode: GoalMode,
        bodyWeightKg: Double,
        calorieTarget: Int,
        proteinTargetG: Int,
    ) {
        mutate { s ->
            val nextWeights = if (bodyWeightKg in 25.0..350.0 && s.weightHistory.isEmpty()) {
                listOf(SharedWeightLog(s.nextId, "Start", (bodyWeightKg * 10.0).roundToInt() / 10.0))
            } else {
                s.weightHistory
            }
            s.copy(
                nextId = s.nextId + 1,
                usePounds = usePounds,
                goalMode = goalMode,
                calorieTarget = calorieTarget.coerceIn(1000, 6000),
                proteinTargetG = proteinTargetG.coerceIn(40, 400),
                weightHistory = nextWeights,
                onboardingCompleted = true,
            )
        }
    }

    fun updateDailyVitals(
        steps: Int? = null,
        sleepHours: Double? = null,
        restingHrBpm: Int? = null,
        readinessScore: Int? = null,
    ) {
        mutate { s ->
            s.copy(
                stepsToday = (steps ?: s.stepsToday).coerceIn(0, 100_000),
                sleepHours = (sleepHours ?: s.sleepHours).coerceIn(0.0, 16.0),
                restingHrBpm = (restingHrBpm ?: s.restingHrBpm).coerceIn(32, 140),
                readinessScore = (readinessScore ?: s.readinessScore).coerceIn(1, 100),
            )
        }
    }

    fun updateTargets(
        calorieTarget: Int? = null,
        proteinTargetG: Int? = null,
        carbsTargetG: Int? = null,
        fatTargetG: Int? = null,
        waterTargetMl: Int? = null,
    ) {
        mutate { s ->
            s.copy(
                calorieTarget = (calorieTarget ?: s.calorieTarget).coerceIn(1000, 6000),
                proteinTargetG = (proteinTargetG ?: s.proteinTargetG).coerceIn(40, 400),
                carbsTargetG = (carbsTargetG ?: s.carbsTargetG).coerceIn(20, 800),
                fatTargetG = (fatTargetG ?: s.fatTargetG).coerceIn(20, 250),
                waterTargetMl = (waterTargetMl ?: s.waterTargetMl).coerceIn(1000, 8000),
            )
        }
    }

    fun setDarkTheme(enabled: Boolean) {
        mutate { s -> s.copy(darkTheme = enabled) }
    }

    fun setUsePounds(usePounds: Boolean) {
        mutate { s -> s.copy(usePounds = usePounds) }
    }

    fun setVaultLockEnabled(enabled: Boolean) {
        mutate { s -> s.copy(vaultLockEnabled = enabled) }
    }

    fun applyHealthSync(summary: HealthSyncSummary) {
        mutate { s ->
            val updatedSteps = if (summary.stepsToday > 0) summary.stepsToday.coerceIn(0, 100_000) else s.stepsToday
            val updatedSleep = if (summary.sleepHours > 0.0) summary.sleepHours.coerceIn(0.0, 16.0) else s.sleepHours
            val updatedHr = if (summary.restingHeartRateBpm in 32..140) summary.restingHeartRateBpm else s.restingHrBpm
            val sleepPts = ((updatedSleep / 8.0) * 55.0).coerceIn(15.0, 55.0)
            val hrPts = ((75 - updatedHr) * 1.1).coerceIn(5.0, 30.0)
            val stepPts = ((updatedSteps.toDouble() / 10_000.0) * 15.0).coerceIn(0.0, 15.0)
            val computedReadiness = (sleepPts + hrPts + stepPts).roundToInt().coerceIn(20, 100)

            var nextId = s.nextId
            var weights = s.weightHistory
            if (summary.latestWeightKg in 25.0..350.0) {
                val rounded = (summary.latestWeightKg * 10.0).roundToInt() / 10.0
                if (weights.lastOrNull()?.weightKg != rounded) {
                    weights = (weights + SharedWeightLog(nextId++, summary.sourceLabel, rounded)).takeLast(30)
                }
            }

            s.copy(
                nextId = nextId,
                stepsToday = updatedSteps,
                sleepHours = (updatedSleep * 10.0).roundToInt() / 10.0,
                restingHrBpm = updatedHr,
                readinessScore = computedReadiness,
                healthSyncEnabled = summary.authorized,
                healthSourceLabel = summary.sourceLabel.ifBlank { s.healthSourceLabel },
                weightHistory = weights,
            )
        }
    }

    fun logBarcodeFood(outcome: BarcodeScanOutcome, mealSlot: String = "Snack"): Boolean {
        if (!outcome.found || outcome.productName.isBlank()) return false
        val displayName = if (outcome.brand.isNotBlank()) {
            "${outcome.productName} (${outcome.brand})"
        } else {
            outcome.productName
        }
        mutate { s ->
            val entry = SharedFoodLog(
                id = s.nextId,
                name = displayName,
                mealSlot = mealSlot,
                quantityLabel = outcome.servingLabel.ifBlank { "1 serving" },
                calories = outcome.caloriesKcal.coerceAtLeast(0),
                proteinG = outcome.proteinG.coerceAtLeast(0.0),
                carbsG = outcome.carbsG.coerceAtLeast(0.0),
                fatG = outcome.fatG.coerceAtLeast(0.0),
                fiberG = outcome.fiberG.coerceAtLeast(0.0),
            )
            s.copy(nextId = s.nextId + 1, foods = listOf(entry) + s.foods)
        }
        return true
    }

    fun updateAiConfig(
        providerName: String? = null,
        baseUrl: String? = null,
        modelId: String? = null,
        shareToday: Boolean? = null,
        shareWorkouts: Boolean? = null,
        shareBiometrics: Boolean? = null,
    ) {
        mutate { s ->
            s.copy(
                aiProviderName = providerName?.trim()?.ifBlank { s.aiProviderName } ?: s.aiProviderName,
                aiBaseUrl = baseUrl?.trim() ?: s.aiBaseUrl,
                aiModelId = modelId?.trim() ?: s.aiModelId,
                aiShareToday = shareToday ?: s.aiShareToday,
                aiShareWorkouts = shareWorkouts ?: s.aiShareWorkouts,
                aiShareBiometrics = shareBiometrics ?: s.aiShareBiometrics,
            )
        }
    }

    fun clearTodayLogs() {
        mutate { s ->
            s.copy(
                foods = emptyList(),
                workoutSets = emptyList(),
                cardioLogs = emptyList(),
                waterMl = 0,
                stepsToday = 0,
                lastPrBanner = "",
            )
        }
    }

    fun exportJsonBackup(): String = json.encodeToString(_state.value)

    fun importJsonBackup(rawJson: String): Result<String> {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) return Result.failure(IllegalArgumentException("Backup JSON is empty."))
        return runCatching {
            val decoded = json.decodeFromString<RynpaceDiaryState>(trimmed)
            val safeNextId = maxOf(
                decoded.nextId,
                (decoded.foods.maxOfOrNull { it.id } ?: 0L) + 1L,
                (decoded.workoutSets.maxOfOrNull { it.id } ?: 0L) + 1L,
                (decoded.weightHistory.maxOfOrNull { it.id } ?: 0L) + 1L,
                (decoded.routines.maxOfOrNull { it.id } ?: 0L) + 1L,
                (decoded.cardioLogs.maxOfOrNull { it.id } ?: 0L) + 1L,
                100L,
            )
            val sanitized = decoded.copy(
                nextId = safeNextId,
                calorieTarget = decoded.calorieTarget.coerceIn(1000, 6000),
                proteinTargetG = decoded.proteinTargetG.coerceIn(40, 400),
                carbsTargetG = decoded.carbsTargetG.coerceIn(20, 800),
                fatTargetG = decoded.fatTargetG.coerceIn(20, 250),
                waterTargetMl = decoded.waterTargetMl.coerceIn(1000, 8000),
                routines = decoded.routines.ifEmpty { DEFAULT_SHARED_ROUTINES },
            )
            mutate { sanitized }
            "Restored ${sanitized.foods.size} meals, ${sanitized.workoutSets.size} sets, ${sanitized.weightHistory.size} weigh-ins."
        }
    }

    fun importCsv(rawCsv: String): SharedCsvImportResult {
        val parsed = SharedCsvMigrationParser.parseCsv(
            rawCsv = rawCsv,
            assumePoundsWhenAmbiguous = _state.value.usePounds,
        )
        if (parsed.errorMessage.isNotEmpty()) return parsed
        if (parsed.workouts.isNotEmpty()) {
            mutate { s ->
                var id = s.nextId
                val imported = parsed.workouts.take(200).map { row ->
                    val est1Rm = if (row.weightKg > 0.0) {
                        ProgressionEngine.estimateEnsemble1Rm(row.weightKg, row.reps).estimated1RmKg
                    } else {
                        0.0
                    }
                    SharedWorkoutSet(
                        id = id++,
                        exerciseId = row.exerciseName.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-'),
                        exerciseName = row.exerciseName,
                        weightKg = row.weightKg,
                        reps = row.reps,
                        rpe = row.rpe,
                        estimated1RmKg = est1Rm,
                    )
                }
                s.copy(nextId = id, workoutSets = imported + s.workoutSets)
            }
        }
        if (parsed.foods.isNotEmpty()) {
            mutate { s ->
                var id = s.nextId
                val imported = parsed.foods.take(200).map { row ->
                    SharedFoodLog(
                        id = id++,
                        name = row.name,
                        mealSlot = row.mealSlot,
                        quantityLabel = row.dateLabel,
                        calories = row.calories,
                        proteinG = row.proteinG,
                        carbsG = row.carbsG,
                        fatG = row.fatG,
                        fiberG = row.fiberG,
                    )
                }
                val dailyTotals = parsed.foods.groupBy { it.dateLabel }
                    .values
                    .map { rows -> rows.sumOf { it.calories } }
                    .filter { it in 400..8500 }
                s.copy(
                    nextId = id,
                    foods = imported + s.foods,
                    dailyCalorieHistory = (s.dailyCalorieHistory + dailyTotals).takeLast(21),
                )
            }
        }
        return parsed
    }
}
