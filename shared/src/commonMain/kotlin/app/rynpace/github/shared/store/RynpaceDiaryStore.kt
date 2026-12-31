package app.rynpace.github.shared.store

import app.rynpace.github.data.DailyEnergy
import app.rynpace.github.data.nutrition.MealTextParser
import app.rynpace.github.data.preferences.ThemeMode
import app.rynpace.github.data.preferences.WeightUnit
import app.rynpace.github.data.workout.ProgressionEngine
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
    val aiProviderName: String = "GEMINI",
    val aiBaseUrl: String = "",
    val aiModelId: String = "",
    val aiShareToday: Boolean = true,
    val aiShareWorkouts: Boolean = true,
    val aiShareBiometrics: Boolean = false,
    val foods: List<SharedFoodLog> = emptyList(),
    val workoutSets: List<SharedWorkoutSet> = emptyList(),
    val weightHistory: List<SharedWeightLog> = emptyList(),
) {
    val consumedCalories: Int get() = foods.sumOf { it.calories }
    val consumedProteinG: Double get() = foods.sumOf { it.proteinG }
    val consumedCarbsG: Double get() = foods.sumOf { it.carbsG }
    val consumedFatG: Double get() = foods.sumOf { it.fatG }
    val consumedFiberG: Double get() = foods.sumOf { it.fiberG }

    val totalVolumeKg: Double get() = workoutSets.sumOf { it.weightKg * it.reps }
    val estimatedWorkoutMinutes: Int get() = if (workoutSets.isEmpty()) 0 else (workoutSets.size * 3).coerceIn(10, 180)
    val strengthKcal: Int
        get() = if (workoutSets.isEmpty()) 0 else DailyEnergy.strengthKcal(estimatedWorkoutMinutes, totalVolumeKg)
    val activityKcal: Int get() = DailyEnergy.activityKcal(strengthKcal, 0, stepsToday)
    val effectiveCalorieTarget: Int
        get() = DailyEnergy.budget(calorieTarget, 0, activityKcal, consumedCalories)?.total ?: calorieTarget
    val remainingCalories: Int get() = effectiveCalorieTarget - consumedCalories

    val weightUnit: WeightUnit get() = if (usePounds) WeightUnit.LB else WeightUnit.KG
    val themeMode: ThemeMode get() = if (darkTheme) ThemeMode.DARK else ThemeMode.LIGHT

    val latestWeightKg: Double? get() = weightHistory.lastOrNull()?.weightKg
    val bestSet1RmKg: Double get() = workoutSets.maxOfOrNull { it.estimated1RmKg } ?: 0.0
}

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
            val set = SharedWorkoutSet(
                id = s.nextId,
                exerciseId = exerciseId,
                exerciseName = exerciseName,
                weightKg = safeWeight,
                reps = safeReps,
                rpe = rpe.coerceIn(5.0, 10.0),
                estimated1RmKg = est1Rm,
            )
            s.copy(nextId = s.nextId + 1, workoutSets = listOf(set) + s.workoutSets)
        }
    }

    fun deleteWorkoutSet(id: Long) {
        mutate { s -> s.copy(workoutSets = s.workoutSets.filterNot { it.id == id }) }
    }

    fun logBodyWeight(weightKg: Double, label: String = "Today") {
        val safe = weightKg.coerceIn(25.0, 350.0)
        mutate { s ->
            val entry = SharedWeightLog(
                id = s.nextId,
                label = label,
                weightKg = (safe * 10.0).roundToInt() / 10.0,
            )
            s.copy(
                nextId = s.nextId + 1,
                weightHistory = (s.weightHistory + entry).takeLast(30),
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
            s.copy(foods = emptyList(), workoutSets = emptyList(), waterMl = 0, stepsToday = 0)
        }
    }

    fun exportJsonBackup(): String = json.encodeToString(_state.value)
}
