package app.rynpace.github.shared

import app.rynpace.github.data.DailyEnergy
import app.rynpace.github.data.nutrition.MealTextParser
import app.rynpace.github.data.nutrition.ParsedMealItem
import app.rynpace.github.data.preferences.WeightUnit
import app.rynpace.github.data.workout.BarbellPlateBreakdown
import app.rynpace.github.data.workout.Ensemble1RmResult
import app.rynpace.github.data.workout.ProgressionEngine
import kotlin.math.roundToInt

/**
 * Clean cross-platform facade exposing Rynpace's shared Kotlin engines cleanly to Swift/iOS
 * and Android callers alike.
 */
object RynpaceSharedApi {
    const val APP_VERSION: String = "1.0.0"

    fun platformSummary(): String = "Rynpace $APP_VERSION · ${rynpacePlatformName()}"

    fun estimateOneRepMax(weightKg: Double, reps: Int): Ensemble1RmResult =
        ProgressionEngine.estimateEnsemble1Rm(weightKg = weightKg, reps = reps)

    fun calculateBarbellPlates(
        targetWeightKg: Double,
        barWeightKg: Double = 20.0,
        usePounds: Boolean = false,
    ): BarbellPlateBreakdown = ProgressionEngine.calculatePlates(
        totalWeightKg = targetWeightKg,
        unit = if (usePounds) WeightUnit.LB else WeightUnit.KG,
        barWeightKg = barWeightKg,
    )

    fun parseOfflineMeal(description: String): List<ParsedMealItem> =
        MealTextParser.parseMealDescription(description)

    fun offlineFoodCount(): Int = MealTextParser.CATALOG.size

    fun dailyEnergySummary(
        baseKcal: Int,
        strengthMinutes: Int,
        strengthVolumeKg: Double,
        cardioKcal: Int,
        steps: Int,
        consumedKcal: Int,
    ): DailyEnergySnapshot {
        val strengthKcal = DailyEnergy.strengthKcal(strengthMinutes, strengthVolumeKg)
        val activityKcal = DailyEnergy.activityKcal(strengthKcal, cardioKcal, steps)
        val budget = DailyEnergy.budget(
            baseKcal = baseKcal,
            extraKcal = 0,
            activityKcal = activityKcal,
            consumedKcal = consumedKcal,
        )
        return DailyEnergySnapshot(
            strengthKcal = strengthKcal,
            stepKcal = DailyEnergy.stepKcal(steps),
            activityKcal = activityKcal,
            targetKcal = budget?.total ?: baseKcal,
            consumedKcal = consumedKcal,
            remainingKcal = budget?.remaining ?: (baseKcal - consumedKcal),
        )
    }
}

data class DailyEnergySnapshot(
    val strengthKcal: Int,
    val stepKcal: Int,
    val activityKcal: Int,
    val targetKcal: Int,
    val consumedKcal: Int,
    val remainingKcal: Int,
) {
    val progressFraction: Double
        get() = if (targetKcal <= 0) 0.0 else (consumedKcal.toDouble() / targetKcal.toDouble()).coerceIn(0.0, 1.0)

    val percentComplete: Int
        get() = (progressFraction * 100.0).roundToInt()
}
