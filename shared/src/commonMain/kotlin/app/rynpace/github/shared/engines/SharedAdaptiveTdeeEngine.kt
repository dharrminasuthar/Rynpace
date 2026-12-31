package app.rynpace.github.shared.engines

import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.roundToInt

@Serializable
enum class GoalMode(val label: String, val dailyKcalDelta: Int) {
    CUT("Cut (-350 kcal)", -350),
    MAINTAIN("Maintain", 0),
    BULK("Lean Bulk (+250 kcal)", 250),
}

enum class TdeeConfidence(val label: String) {
    INSUFFICIENT("Need 4+ weigh-ins & food logs"),
    LOW("Early estimate (4–6 days)"),
    MEDIUM("Solid trend (7–11 days)"),
    HIGH("High confidence (12+ days)"),
}

data class SharedTrendPoint(
    val label: String,
    val scaleKg: Double,
    val trendKg: Double,
)

data class AdaptiveTdeeResult(
    val estimatedTdeeKcal: Int,
    val avgLoggedIntakeKcal: Int,
    val trendStartKg: Double,
    val trendEndKg: Double,
    val weeklyWeightDeltaKg: Double,
    val confidence: TdeeConfidence,
    val recommendedCalories: Int,
    val recommendedProteinG: Int,
    val recommendedCarbsG: Int,
    val recommendedFatG: Int,
    val summary: String,
    val trendSeries: List<SharedTrendPoint>,
)

data class WarmupSetSuggestion(
    val setNumber: Int,
    val weightKg: Double,
    val reps: Int,
    val percentOfWorking: Int,
    val note: String,
)

/**
 * Pure-Kotlin offline Adaptive Expenditure (MacroFactor-style TDEE) and Warm-up Set engine
 * shared across Android and iOS with zero network or API key requirements.
 */
object SharedAdaptiveTdeeEngine {
    private const val KCAL_PER_KG_BODY_TISSUE = 7700.0

    fun computeTrendSeries(
        weighInsAsc: List<Pair<String, Double>>,
        alpha: Double = 0.18,
    ): List<SharedTrendPoint> {
        if (weighInsAsc.isEmpty()) return emptyList()
        var ema = weighInsAsc.first().second
        return weighInsAsc.mapIndexed { index, (label, scaleKg) ->
            if (index > 0) {
                ema = alpha * scaleKg + (1.0 - alpha) * ema
            }
            SharedTrendPoint(
                label = label,
                scaleKg = roundOneDecimal(scaleKg),
                trendKg = roundOneDecimal(ema),
            )
        }
    }

    /**
     * Computes adaptive daily expenditure from recent scale weigh-ins and daily calorie logs.
     * Falls back cleanly to a body-weight-based baseline when fewer than 4 points exist.
     */
    fun estimate(
        weighInsAsc: List<Pair<String, Double>>,
        dailyCaloriesAsc: List<Int>,
        goalMode: GoalMode,
        fallbackCalorieTarget: Int = 2250,
    ): AdaptiveTdeeResult {
        val validWeights = weighInsAsc.filter { it.second in 25.0..350.0 }.takeLast(21)
        val validCals = dailyCaloriesAsc.filter { it in 400..8500 }.takeLast(21)
        val series = computeTrendSeries(validWeights)
        val latestKg = series.lastOrNull()?.trendKg ?: 75.0

        if (series.size < 4 || validCals.size < 3) {
            val baseline = fallbackCalorieTarget.coerceIn(1300, 4800)
            val recs = computeMacroSplit(baseline + goalMode.dailyKcalDelta, latestKg, goalMode)
            return AdaptiveTdeeResult(
                estimatedTdeeKcal = baseline,
                avgLoggedIntakeKcal = if (validCals.isEmpty()) 0 else validCals.average().roundToInt(),
                trendStartKg = series.firstOrNull()?.trendKg ?: latestKg,
                trendEndKg = latestKg,
                weeklyWeightDeltaKg = 0.0,
                confidence = TdeeConfidence.INSUFFICIENT,
                recommendedCalories = recs.calories,
                recommendedProteinG = recs.proteinG,
                recommendedCarbsG = recs.carbsG,
                recommendedFatG = recs.fatG,
                summary = "Log at least 4 weigh-ins and 3 days of meals to calibrate your real adaptive TDEE.",
                trendSeries = series,
            )
        }

        val startKg = series.first().trendKg
        val endKg = series.last().trendKg
        val spanDays = (series.size - 1).coerceAtLeast(3).toDouble()
        val deltaKg = endKg - startKg
        val weeklyDeltaKg = (deltaKg / spanDays) * 7.0
        val avgIntake = validCals.average()

        // Positive weight change means intake > TDEE, so TDEE = intake - dailySurplus.
        val dailyEnergyBalance = (deltaKg * KCAL_PER_KG_BODY_TISSUE) / spanDays
        val rawTdee = (avgIntake - dailyEnergyBalance).roundToInt()
        val safeTdee = rawTdee.coerceIn(1200, 5200)

        val sampleCount = minOf(series.size, validCals.size)
        val confidence = when {
            sampleCount >= 12 -> TdeeConfidence.HIGH
            sampleCount >= 7 -> TdeeConfidence.MEDIUM
            else -> TdeeConfidence.LOW
        }

        val targetKcal = (safeTdee + goalMode.dailyKcalDelta).coerceIn(1250, 5400)
        val recs = computeMacroSplit(targetKcal, endKg, goalMode)
        val roundedWeekly = roundTwoDecimals(weeklyDeltaKg)
        val direction = when {
            abs(roundedWeekly) < 0.08 -> "holding steady"
            roundedWeekly > 0 -> "trending +${roundedWeekly} kg/wk"
            else -> "trending ${roundedWeekly} kg/wk"
        }
        val summary = "Trend weight is $direction on ~${avgIntake.roundToInt()} kcal/day. " +
            "Estimated maintenance is $safeTdee kcal/day → aim for ${recs.calories} kcal for ${goalMode.label}."

        return AdaptiveTdeeResult(
            estimatedTdeeKcal = safeTdee,
            avgLoggedIntakeKcal = avgIntake.roundToInt(),
            trendStartKg = startKg,
            trendEndKg = endKg,
            weeklyWeightDeltaKg = roundedWeekly,
            confidence = confidence,
            recommendedCalories = recs.calories,
            recommendedProteinG = recs.proteinG,
            recommendedCarbsG = recs.carbsG,
            recommendedFatG = recs.fatG,
            summary = summary,
            trendSeries = series,
        )
    }

    /**
     * Generates a progressive 3-set warm-up ramp for a target working load.
     */
    fun generateWarmupSets(workingWeightKg: Double, usePounds: Boolean = false): List<WarmupSetSuggestion> {
        if (workingWeightKg <= 20.0) {
            return listOf(
                WarmupSetSuggestion(1, (workingWeightKg * 0.5).coerceAtLeast(0.0), 10, 50, "Groove pattern & tempo"),
            )
        }
        val stepKg = if (usePounds) 2.26796 else 2.5
        fun snap(kg: Double): Double {
            val minBar = if (workingWeightKg >= 40.0) 20.0 else 5.0
            val snapped = ((kg / stepKg).roundToInt() * stepKg).coerceAtLeast(minBar)
            return roundOneDecimal(snapped)
        }
        return listOf(
            WarmupSetSuggestion(1, snap(workingWeightKg * 0.45), 8, 45, "Blood flow & range of motion"),
            WarmupSetSuggestion(2, snap(workingWeightKg * 0.65), 5, 65, "Dial in bar path & bracing"),
            WarmupSetSuggestion(3, snap(workingWeightKg * 0.82), 2, 82, "CNS primer — keep crisp"),
        )
    }

    private data class MacroTargets(val calories: Int, val proteinG: Int, val carbsG: Int, val fatG: Int)

    private fun computeMacroSplit(calories: Int, weightKg: Double, goalMode: GoalMode): MacroTargets {
        val proteinPerKg = if (goalMode == GoalMode.CUT) 2.0 else 1.8
        val proteinG = (weightKg * proteinPerKg).roundToInt().coerceIn(80, 260)
        val fatG = ((calories * 0.25) / 9.0).roundToInt().coerceIn(40, 140)
        val remainingKcal = (calories - proteinG * 4 - fatG * 9).coerceAtLeast(120)
        val carbsG = (remainingKcal / 4.0).roundToInt().coerceIn(30, 750)
        val adjustedCalories = proteinG * 4 + fatG * 9 + carbsG * 4
        return MacroTargets(adjustedCalories, proteinG, carbsG, fatG)
    }

    private fun roundOneDecimal(v: Double): Double = (v * 10.0).roundToInt() / 10.0
    private fun roundTwoDecimals(v: Double): Double = (v * 100.0).roundToInt() / 100.0
}
