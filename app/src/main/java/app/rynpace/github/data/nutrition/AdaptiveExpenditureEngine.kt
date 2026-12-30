package app.rynpace.github.data.nutrition

import app.rynpace.github.data.MealSlot
import app.rynpace.github.data.local.FoodLogEntity
import app.rynpace.github.data.local.WorkoutSessionWithSets
import app.rynpace.github.data.workout.ProgressionEngine
import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt

data class TrendWeightPoint(
    val dateKey: String,
    val scaleKg: Double,
    val trendKg: Double
)

data class StrengthDietCorrelation(
    val e1RmChangePct: Double,
    val avgDailyDeficitOrSurplusKcal: Int,
    val statusBadge: String,
    val plainEnglishInsight: String,
    val recommendedKcalAdjustment: Int
)

data class ProteinFeedingStatus(
    val slotsHit: Int,
    val totalSlots: Int,
    val perSlotProteinG: Map<MealSlot, Int>,
    val thresholdG: Int = 25
)

data class BehavioralPatternsReport(
    val weekdayAvgKcal: Int,
    val weekendAvgKcal: Int,
    val weekendDeltaKcal: Int,
    val breakfastProteinSharePct: Int,
    val avgDailyFiberG: Double,
    val topCalorieFoods: List<Pair<String, Int>>,
    val highlights: List<String>
)

data class GoodSourceRecommendation(
    val foodName: String,
    val amountPer100gLabel: String,
    val fromUserHistory: Boolean
)

/**
 * Adaptive Expenditure, Strength-on-This-Diet correlation (Rynpace's unified advantage),
 * 4-dot Protein Feeding Distribution, Elemental Mineral Converter, and 8-Week Behavioral Patterns.
 */
object AdaptiveExpenditureEngine {

    /** Exponentially smoothed trend weight (alpha = 0.14) so water-weight spikes never mislead. */
    fun computeTrendWeightSeries(
        scaleEntriesByDateAsc: List<Pair<String, Double>>,
        alpha: Double = 0.14
    ): List<TrendWeightPoint> {
        if (scaleEntriesByDateAsc.isEmpty()) return emptyList()
        val out = mutableListOf<TrendWeightPoint>()
        var ema = scaleEntriesByDateAsc.first().second
        scaleEntriesByDateAsc.forEachIndexed { idx, (dateKey, kg) ->
            ema = if (idx == 0) kg else alpha * kg + (1.0 - alpha) * ema
            out.add(TrendWeightPoint(dateKey, round2(kg), round2(ema)))
        }
        return out
    }

    /**
     * Soft-landing taper: eases weekly rate of weight change as user gets within 2 kg of goal weight.
     */
    fun softLandingDailyAdjustmentKcal(
        currentTrendKg: Double,
        goalWeightKg: Double?,
        baseDailyAdjustmentKcal: Int
    ): Int {
        if (goalWeightKg == null) return baseDailyAdjustmentKcal
        val remainingKg = abs(currentTrendKg - goalWeightKg)
        return when {
            remainingKg <= 0.5 -> (baseDailyAdjustmentKcal * 0.25).roundToInt()
            remainingKg <= 1.2 -> (baseDailyAdjustmentKcal * 0.55).roundToInt()
            remainingKg <= 2.0 -> (baseDailyAdjustmentKcal * 0.75).roundToInt()
            else -> baseDailyAdjustmentKcal
        }
    }

    /**
     * Unified Strength-on-This-Diet correlation:
     * Compares compound lift e1RM change across the last 28 days against calorie balance.
     */
    fun correlateStrengthOnDiet(
        sessions: List<WorkoutSessionWithSets>,
        avgDailyIntakeKcal: Int,
        estimatedTdeeKcal: Int,
        nowEpochMs: Long = System.currentTimeMillis()
    ): StrengthDietCorrelation {
        val balance = avgDailyIntakeKcal - estimatedTdeeKcal
        val fourteenDaysMs = 14L * 86_400_000L
        val twentyEightDaysMs = 28L * 86_400_000L

        val recentBests = mutableMapOf<String, Double>()
        val priorBests = mutableMapOf<String, Double>()

        sessions.forEach { sws ->
            val age = nowEpochMs - sws.session.startedAtEpochMs
            if (age < 0L || age > twentyEightDaysMs) return@forEach
            val targetMap = if (age <= fourteenDaysMs) recentBests else priorBests
            sws.sets.forEach { set ->
                if (!set.completed || set.setType.equals("WARMUP", ignoreCase = true) || set.weightKg <= 0.0) return@forEach
                val e1rm = ProgressionEngine.estimateEnsemble1Rm(set.weightKg, set.reps.coerceIn(1, 15)).estimated1RmKg
                val key = set.exerciseName.lowercase().trim()
                val prev = targetMap[key] ?: 0.0
                if (e1rm > prev) targetMap[key] = e1rm
            }
        }

        val commonLifts = recentBests.keys.intersect(priorBests.keys)
        if (commonLifts.isEmpty()) {
            return StrengthDietCorrelation(
                e1RmChangePct = 0.0,
                avgDailyDeficitOrSurplusKcal = balance,
                statusBadge = "Building Baseline",
                plainEnglishInsight = "Log at least 2 weeks of repeated lifts to unlock Strength-on-This-Diet tracking.",
                recommendedKcalAdjustment = 0
            )
        }

        val pctChanges = commonLifts.mapNotNull { lift ->
            val oldVal = priorBests[lift] ?: return@mapNotNull null
            val newVal = recentBests[lift] ?: return@mapNotNull null
            if (oldVal > 1.0) ((newVal - oldVal) / oldVal) * 100.0 else null
        }
        val avgChangePct = if (pctChanges.isNotEmpty()) round1(pctChanges.average()) else 0.0

        return when {
            balance <= -250 && avgChangePct <= -3.0 -> StrengthDietCorrelation(
                e1RmChangePct = avgChangePct,
                avgDailyDeficitOrSurplusKcal = balance,
                statusBadge = "Deficit Too Steep",
                plainEnglishInsight = "Your compound lift e1RM dipped ${avgChangePct}% while averaging ${balance} kcal/day. Add +150 kcal (carbs pre-workout) to protect muscle.",
                recommendedKcalAdjustment = +150
            )
            balance <= -150 && avgChangePct >= -1.5 -> StrengthDietCorrelation(
                e1RmChangePct = avgChangePct,
                avgDailyDeficitOrSurplusKcal = balance,
                statusBadge = "Cutting Cleanly",
                plainEnglishInsight = "Strength held steady (${if (avgChangePct >= 0) "+" else ""}${avgChangePct}% e1RM) across ${commonLifts.size} lifts in a ${abs(balance)} kcal deficit. Great muscle retention!",
                recommendedKcalAdjustment = 0
            )
            balance >= 150 && avgChangePct >= 1.5 -> StrengthDietCorrelation(
                e1RmChangePct = avgChangePct,
                avgDailyDeficitOrSurplusKcal = balance,
                statusBadge = "Lean Gain Working",
                plainEnglishInsight = "Lifts rose +${avgChangePct}% e1RM on a +${balance} kcal surplus — fuel is driving productive strength gains.",
                recommendedKcalAdjustment = 0
            )
            else -> StrengthDietCorrelation(
                e1RmChangePct = avgChangePct,
                avgDailyDeficitOrSurplusKcal = balance,
                statusBadge = "Balanced",
                plainEnglishInsight = "Lift strength shifted ${if (avgChangePct >= 0) "+" else ""}${avgChangePct}% across ${commonLifts.size} tracked exercises with ${if (balance >= 0) "+" else ""}$balance kcal/day energy balance.",
                recommendedKcalAdjustment = 0
            )
        }
    }

    fun evaluateProteinFeedings(todayLogs: List<FoodLogEntity>, thresholdG: Int = 25): ProteinFeedingStatus {
        val bySlot = MealSlot.entries.associateWith { slot ->
            todayLogs
                .filter { it.mealSlot.equals(slot.name, ignoreCase = true) }
                .sumOf { it.proteinG }
                .roundToInt()
        }
        val hit = bySlot.values.count { it >= thresholdG }
        return ProteinFeedingStatus(
            slotsHit = hit,
            totalSlots = MealSlot.entries.size,
            perSlotProteinG = bySlot,
            thresholdG = thresholdG
        )
    }

    /** Elemental mineral fraction converter for common supplement forms. */
    fun elementalMineralMg(compoundName: String, compoundDoseMg: Double): Pair<Double, String> {
        val lower = compoundName.lowercase()
        val (fraction, label) = when {
            lower.contains("magnesium glycinate") || lower.contains("bisglycinate") && lower.contains("mag") ->
                0.141 to "Magnesium Glycinate (~14.1% elemental Mg)"
            lower.contains("magnesium citrate") ->
                0.162 to "Magnesium Citrate (~16.2% elemental Mg)"
            lower.contains("magnesium oxide") ->
                0.603 to "Magnesium Oxide (~60.3% elemental Mg, lower absorption)"
            lower.contains("calcium carbonate") ->
                0.40 to "Calcium Carbonate (~40% elemental Ca)"
            lower.contains("calcium citrate") ->
                0.21 to "Calcium Citrate (~21% elemental Ca)"
            lower.contains("iron bisglycinate") ->
                0.20 to "Iron Bisglycinate (~20% elemental Fe)"
            lower.contains("ferrous sulfate") ->
                0.20 to "Ferrous Sulfate (~20% elemental Fe)"
            lower.contains("zinc picolinate") ->
                0.21 to "Zinc Picolinate (~21% elemental Zn)"
            lower.contains("zinc gluconate") ->
                0.143 to "Zinc Gluconate (~14.3% elemental Zn)"
            else -> 1.0 to "Pure / listed elemental dose"
        }
        return round1(compoundDoseMg.coerceAtLeast(0.0) * fraction) to label
    }

    /** Recommends micronutrient sources prioritizing foods the user already eats. */
    fun suggestGoodSources(
        nutrientKey: String,
        recentLoggedFoodNames: Set<String>,
        limit: Int = 5
    ): List<GoodSourceRecommendation> {
        val normalizedHistory = recentLoggedFoodNames.map { it.lowercase() }
        val extractor: (OfflineWholeFood) -> Pair<Double?, String> = when (nutrientKey.lowercase()) {
            "iron" -> { f -> f.ironMgPer100g to "mg iron" }
            "calcium" -> { f -> f.calciumMgPer100g to "mg calcium" }
            "potassium" -> { f -> f.potassiumMgPer100g to "mg potassium" }
            "vitamin c", "vitaminc" -> { f -> f.vitaminCMgPer100g to "mg Vit C" }
            "magnesium" -> { f -> f.magnesiumMgPer100g to "mg Mg" }
            else -> { f -> f.fiberPer100g to "g fiber" }
        }

        val scored = MealTextParser.CATALOG.mapNotNull { food ->
            val (amount, unit) = extractor(food)
            if (amount == null || amount <= 0.5) return@mapNotNull null
            val inHistory = normalizedHistory.any { hist ->
                hist.contains(food.name.lowercase()) || food.aliases.any { hist.contains(it) }
            }
            Triple(food, amount, unit) to inHistory
        }

        return scored
            .sortedWith(compareByDescending<Pair<Triple<OfflineWholeFood, Double, String>, Boolean>> { it.second }.thenByDescending { it.first.second })
            .take(limit)
            .map { (triple, fromHistory) ->
                GoodSourceRecommendation(
                    foodName = triple.first.name,
                    amountPer100gLabel = "${round1(triple.second)} ${triple.third} / 100g",
                    fromUserHistory = fromHistory
                )
            }
    }

    /** 8-Week Behavioral Patterns: weekend drift, breakfast protein share, top 3 foods, fiber vs 28g. */
    fun analyzeBehavioralPatterns(logs: List<FoodLogEntity>): BehavioralPatternsReport {
        if (logs.isEmpty()) {
            return BehavioralPatternsReport(
                weekdayAvgKcal = 0,
                weekendAvgKcal = 0,
                weekendDeltaKcal = 0,
                breakfastProteinSharePct = 0,
                avgDailyFiberG = 0.0,
                topCalorieFoods = emptyList(),
                highlights = listOf("Log a few days of meals to uncover your personal nutrition patterns.")
            )
        }

        val byDay = logs.groupBy { it.dateKey }
        val weekdayKcals = mutableListOf<Double>()
        val weekendKcals = mutableListOf<Double>()
        var totalFiber = 0.0
        var totalProtein = 0.0
        var breakfastProtein = 0.0
        val kcalByFood = mutableMapOf<String, Double>()

        byDay.forEach { (dateKey, dayLogs) ->
            val dayKcal = dayLogs.sumOf { it.calories }
            val dayFiber = dayLogs.sumOf { it.fiberG }
            totalFiber += dayFiber
            val dow = runCatching { LocalDate.parse(dateKey).dayOfWeek }.getOrNull()
            if (dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY) {
                weekendKcals.add(dayKcal)
            } else {
                weekdayKcals.add(dayKcal)
            }
            dayLogs.forEach { log ->
                totalProtein += log.proteinG
                if (log.mealSlot.equals(MealSlot.BREAKFAST.name, ignoreCase = true)) {
                    breakfastProtein += log.proteinG
                }
                kcalByFood[log.name] = (kcalByFood[log.name] ?: 0.0) + log.calories
            }
        }

        val wkday = if (weekdayKcals.isNotEmpty()) weekdayKcals.average().roundToInt() else 0
        val wkend = if (weekendKcals.isNotEmpty()) weekendKcals.average().roundToInt() else wkday
        val delta = wkend - wkday
        val bfShare = if (totalProtein > 1.0) ((breakfastProtein / totalProtein) * 100.0).roundToInt() else 0
        val avgFiber = round1(totalFiber / byDay.size.coerceAtLeast(1))
        val top3 = kcalByFood.entries
            .sortedByDescending { it.value }
            .take(3)
            .map { it.key to it.value.roundToInt() }

        val highlights = buildList {
            if (weekendKcals.isNotEmpty() && abs(delta) >= 120) {
                val sign = if (delta > 0) "+" else ""
                add("Weekend intake averages $sign$delta kcal/day vs weekdays ($wkend vs $wkday kcal).")
            }
            if (bfShare < 20) {
                add("Breakfast supplies $bfShare% of daily protein — bumping morning protein to 30g steadies afternoon hunger.")
            } else {
                add("Strong morning start: Breakfast supplies $bfShare% of your daily protein.")
            }
            if (avgFiber < 28.0) {
                add("Average fiber is ${avgFiber}g/day vs 28g goal — add oats, lentils, berries, or chia seeds.")
            } else {
                add("Great fiber consistency at ${avgFiber}g/day (meets 28g daily target).")
            }
        }

        return BehavioralPatternsReport(
            weekdayAvgKcal = wkday,
            weekendAvgKcal = wkend,
            weekendDeltaKcal = delta,
            breakfastProteinSharePct = bfShare,
            avgDailyFiberG = avgFiber,
            topCalorieFoods = top3,
            highlights = highlights
        )
    }

    private fun round1(v: Double): Double = (v * 10.0).roundToInt() / 10.0
    private fun round2(v: Double): Double = (v * 100.0).roundToInt() / 100.0
}
