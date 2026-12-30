package app.rynpace.github.data.workout

import app.rynpace.github.data.preferences.WeightUnit
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Auditable strength progression rules, 8-formula ensemble 1RM estimator,
 * barbell plate math, PR proximity whispers, and Pro Strength Calculators.
 * All formulas are deterministic, offline, and explain themselves in plain English.
 */
enum class ProgressionRule(
    val displayName: String,
    val shortSummary: String
) {
    LINEAR_LOAD("Linear Load", "Add weight once every work set hits the rep target."),
    DOUBLE_PROGRESSION("Double Progression", "Build reps across a range, then bump load and reset reps."),
    TRIPLE_PROGRESSION("Triple Progression", "Add sets, then reps, then jump load."),
    GREYSKULL_LP("Greyskull LP", "AMRAP last set: +2.5 kg on success, +5 kg on 10+ reps, -10% on miss."),
    WENDLER_531("5/3/1 Wave", "4-week wave (5s, 3s, 5/3/1, deload) off 90% Training Max."),
    DUP_WAVE("DUP Wave", "Rotate Hypertrophy (3x10), Power (4x6), and Strength (5x3)."),
    DENSITY_REST("Density (Rest Shave)", "Keep weight and reps fixed while cutting rest down to 45s."),
    SKILL_LADDER("Skill Ladder", "Bodyweight rep ladder (3 -> 5 -> 8 -> 12) before harder variation."),
    ADD_TIME("Add Time", "Isometrics and carries: add +5s to +10s per completed session.")
}

data class BarbellPlateBreakdown(
    val barWeightDisplay: Double,
    val unitLabel: String,
    val perSidePlates: List<Double>,
    val achievedTotalDisplay: Double,
    val isExact: Boolean
) {
    fun formatPerSide(): String {
        if (perSidePlates.isEmpty()) return "Bar only (${trimNumber(barWeightDisplay)} $unitLabel)"
        val grouped = perSidePlates
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedByDescending { it.key }
            .joinToString(" + ") { (plate, count) ->
                if (count > 1) "${count}x${trimNumber(plate)}" else trimNumber(plate)
            }
        return "$grouped $unitLabel / side"
    }

    private fun trimNumber(v: Double): String {
        val r = (v * 100.0).roundToInt() / 100.0
        return if (r == r.toLong().toDouble()) r.toLong().toString() else r.toString()
    }
}

data class PrProximityHint(
    val headline: String,
    val detail: String,
    val isNewPrNow: Boolean
)

data class ProgressionRecommendation(
    val rule: ProgressionRule,
    val nextWeightKg: Double,
    val nextReps: Int,
    val nextSets: Int,
    val nextRestSeconds: Int,
    val plainEnglishReason: String,
    val plateBreakdown: BarbellPlateBreakdown,
    val prProximity: PrProximityHint?
)

data class Ensemble1RmResult(
    val estimated1RmKg: Double,
    val lowKg: Double,
    val highKg: Double,
    val formulaBreakdownKg: Map<String, Double>,
    val repMaxTableKg: List<Pair<Int, Double>>,
    val explanation: String
)

data class PowerliftingScores(
    val dots: Double,
    val wilks: Double,
    val ipfGl: Double,
    val classification: String
)

data class BodyCompMetrics(
    val bmi: Double,
    val ffmi: Double,
    val normalizedFfmi: Double,
    val navyBodyFatPct: Double?,
    val interpretation: String
)

data class StructuralBalanceCheck(
    val liftName: String,
    val actualRatioPct: Int,
    val targetRatioPct: Int,
    val status: String
)

data class RunningPaceResult(
    val paceMinPerKm: String,
    val paceMinPerMile: String,
    val speedKmh: Double,
    val predicted5k: String,
    val predicted10k: String,
    val predictedHalf: String,
    val predictedMarathon: String
)

object ProgressionEngine {

    private val KG_PLATES = listOf(25.0, 20.0, 15.0, 10.0, 5.0, 2.5, 1.25)
    private val LB_PLATES = listOf(45.0, 35.0, 25.0, 10.0, 5.0, 2.5)

    fun estimateEnsemble1Rm(weightKg: Double, reps: Int): Ensemble1RmResult {
        val w = weightKg.coerceAtLeast(0.0)
        val r = reps.coerceIn(1, 20)
        if (w <= 0.0) {
            return Ensemble1RmResult(
                estimated1RmKg = 0.0,
                lowKg = 0.0,
                highKg = 0.0,
                formulaBreakdownKg = emptyMap(),
                repMaxTableKg = emptyList(),
                explanation = "Enter a working weight above 0 to estimate 1RM."
            )
        }
        if (r == 1) {
            val table = buildRepMaxTable(w)
            return Ensemble1RmResult(
                estimated1RmKg = round1(w),
                lowKg = round1(w),
                highKg = round1(w),
                formulaBreakdownKg = mapOf("Actual 1RM" to round1(w)),
                repMaxTableKg = table,
                explanation = "1-rep set equals your tested 1RM directly."
            )
        }

        val epley = w * (1.0 + r / 30.0)
        val brzycki = if (r < 37) w * (36.0 / (37.0 - r)) else epley
        val lombardi = w * r.toDouble().pow(0.10)
        val mayhew = (100.0 * w) / (52.2 + 41.9 * exp(-0.055 * r))
        val oconner = w * (1.0 + 0.025 * r)
        val wathan = (100.0 * w) / (48.8 + 53.8 * exp(-0.075 * r))
        val landers = (100.0 * w) / (101.3 - 2.67123 * r).coerceAtLeast(10.0)
        val adams = w / (1.0 - 0.02 * r).coerceAtLeast(0.25)

        val map = linkedMapOf(
            "Epley" to round1(epley),
            "Brzycki" to round1(brzycki),
            "Lombardi" to round1(lombardi),
            "Mayhew" to round1(mayhew),
            "O'Conner" to round1(oconner),
            "Wathan" to round1(wathan),
            "Landers" to round1(landers),
            "Adams" to round1(adams)
        )

        // Weight Brzycki/Wathan slightly higher for 2-10 reps; Epley/Mayhew for 11+ reps
        val weighted = if (r <= 10) {
            (epley * 1.2 + brzycki * 1.4 + lombardi * 0.8 + mayhew * 1.0 +
                oconner * 0.9 + wathan * 1.4 + landers * 1.0 + adams * 0.8) / 8.5
        } else {
            (epley * 1.4 + brzycki * 0.8 + lombardi * 1.1 + mayhew * 1.3 +
                oconner * 1.1 + wathan * 1.2 + landers * 0.8 + adams * 0.8) / 8.5
        }

        val vals = map.values
        val low = vals.minOrNull() ?: weighted
        val high = vals.maxOrNull() ?: weighted
        val est = round1(weighted)

        return Ensemble1RmResult(
            estimated1RmKg = est,
            lowKg = round1(low),
            highKg = round1(high),
            formulaBreakdownKg = map,
            repMaxTableKg = buildRepMaxTable(est),
            explanation = "8-formula weighted ensemble across Epley, Brzycki, Wathan, Mayhew, Lombardi, O'Conner, Landers & Adams (spread ${round1(low)}-${round1(high)} kg)."
        )
    }

    private fun buildRepMaxTable(oneRmKg: Double): List<Pair<Int, Double>> {
        val pctByReps = listOf(
            1 to 1.00,
            2 to 0.95,
            3 to 0.93,
            4 to 0.90,
            5 to 0.87,
            6 to 0.85,
            8 to 0.80,
            10 to 0.75,
            12 to 0.70
        )
        return pctByReps.map { (reps, pct) -> reps to roundHalfKg(oneRmKg * pct) }
    }

    fun calculatePlates(
        totalWeightKg: Double,
        unit: WeightUnit,
        barWeightKg: Double = 20.0
    ): BarbellPlateBreakdown {
        val isLb = unit == WeightUnit.LB
        val unitLabel = if (isLb) "lb" else "kg"
        val barDisplay = if (isLb) 45.0 else barWeightKg.coerceIn(5.0, 30.0)
        val totalDisplay = if (isLb) totalWeightKg * 2.2046226218 else totalWeightKg
        val available = if (isLb) LB_PLATES else KG_PLATES

        if (totalDisplay <= barDisplay + 0.01) {
            return BarbellPlateBreakdown(
                barWeightDisplay = barDisplay,
                unitLabel = unitLabel,
                perSidePlates = emptyList(),
                achievedTotalDisplay = barDisplay,
                isExact = abs(totalDisplay - barDisplay) < 0.5
            )
        }

        var remainingPerSide = (totalDisplay - barDisplay) / 2.0
        val picked = mutableListOf<Double>()
        for (plate in available) {
            while (remainingPerSide + 0.001 >= plate) {
                picked.add(plate)
                remainingPerSide -= plate
            }
        }
        val achieved = barDisplay + picked.sum() * 2.0
        return BarbellPlateBreakdown(
            barWeightDisplay = barDisplay,
            unitLabel = unitLabel,
            perSidePlates = picked,
            achievedTotalDisplay = round1(achieved),
            isExact = abs(achieved - totalDisplay) < 0.6
        )
    }

    fun evaluatePrProximity(
        currentWeightKg: Double,
        currentReps: Int,
        historicalBest1RmKg: Double
    ): PrProximityHint? {
        if (currentWeightKg <= 0.0 || currentReps <= 0 || historicalBest1RmKg <= 0.0) return null
        val currentEst = estimateEnsemble1Rm(currentWeightKg, currentReps).estimated1RmKg
        if (currentEst > historicalBest1RmKg + 0.2) {
            val delta = round1(currentEst - historicalBest1RmKg)
            return PrProximityHint(
                headline = "New e1RM PR (+${delta} kg)",
                detail = "Estimated 1RM ${currentEst} kg beats your previous ${round1(historicalBest1RmKg)} kg best.",
                isNewPrNow = true
            )
        }
        val nextRepEst = estimateEnsemble1Rm(currentWeightKg, currentReps + 1).estimated1RmKg
        if (nextRepEst > historicalBest1RmKg + 0.2) {
            return PrProximityHint(
                headline = "1 rep away from PR",
                detail = "Hit ${currentReps + 1} reps here to reach ${nextRepEst} kg e1RM (beats ${round1(historicalBest1RmKg)} kg).",
                isNewPrNow = false
            )
        }
        val bumpWeightEst = estimateEnsemble1Rm(currentWeightKg + 2.5, currentReps).estimated1RmKg
        if (bumpWeightEst > historicalBest1RmKg + 0.2) {
            return PrProximityHint(
                headline = "+2.5 kg sets a new PR",
                detail = "${round1(currentWeightKg + 2.5)} kg x $currentReps projects ${bumpWeightEst} kg e1RM.",
                isNewPrNow = false
            )
        }
        return null
    }

    fun recommendNext(
        rule: ProgressionRule,
        lastWeightKg: Double,
        lastReps: Int,
        lastSets: Int = 3,
        repLow: Int = 8,
        repHigh: Int = 12,
        lastRestSeconds: Int = 90,
        allSetsHitTarget: Boolean = true,
        waveWeekIndex: Int = 0,
        unit: WeightUnit = WeightUnit.KG,
        historicalBest1RmKg: Double = 0.0
    ): ProgressionRecommendation {
        val w = lastWeightKg.coerceAtLeast(0.0)
        val r = lastReps.coerceAtLeast(1)
        val s = lastSets.coerceIn(1, 10)
        val stepKg = if (unit == WeightUnit.LB) 2.26796 else 2.5

        var nextW = w
        var nextR = r
        var nextS = s
        var nextRest = lastRestSeconds
        val reason: String

        when (rule) {
            ProgressionRule.LINEAR_LOAD -> {
                if (allSetsHitTarget) {
                    nextW = roundHalfKg(w + stepKg)
                    reason = "All $s sets hit $r reps cleanly -> add ${round1(stepKg)} kg next session."
                } else {
                    reason = "Hold ${round1(w)} kg until all $s x $r sets complete with solid form."
                }
            }
            ProgressionRule.DOUBLE_PROGRESSION -> {
                if (allSetsHitTarget && r >= repHigh) {
                    nextW = roundHalfKg(w + stepKg)
                    nextR = repLow
                    reason = "Topped out $repHigh reps -> bump load to ${round1(nextW)} kg and rebuild from $repLow reps."
                } else if (allSetsHitTarget) {
                    nextR = (r + 1).coerceAtMost(repHigh)
                    reason = "Keep ${round1(w)} kg and push from $r -> $nextR reps (target ceiling $repHigh)."
                } else {
                    reason = "Repeat ${round1(w)} kg x $r until every work set hits target reps."
                }
            }
            ProgressionRule.TRIPLE_PROGRESSION -> {
                if (allSetsHitTarget && s < 5 && r < repHigh) {
                    nextS = s + 1
                    reason = "Phase 1/3: add volume from $s -> $nextS sets at ${round1(w)} kg x $r."
                } else if (allSetsHitTarget && r < repHigh) {
                    nextR = (r + 1).coerceAtMost(repHigh)
                    reason = "Phase 2/3: keep $s sets and climb to $nextR reps."
                } else if (allSetsHitTarget) {
                    nextW = roundHalfKg(w + stepKg)
                    nextS = 3
                    nextR = repLow
                    reason = "Phase 3/3: max sets & reps reached -> jump to ${round1(nextW)} kg for 3 x $repLow."
                } else {
                    reason = "Consolidate $s x $r at ${round1(w)} kg before adding sets or load."
                }
            }
            ProgressionRule.GREYSKULL_LP -> {
                if (allSetsHitTarget && r >= 10) {
                    nextW = roundHalfKg(w + stepKg * 2.0)
                    nextR = 5
                    reason = "AMRAP hit $r reps (>=10) -> double jump +${round1(stepKg * 2.0)} kg to ${round1(nextW)} kg (3x5+)."
                } else if (allSetsHitTarget && r >= 5) {
                    nextW = roundHalfKg(w + stepKg)
                    nextR = 5
                    reason = "AMRAP cleared 5+ reps -> steady +${round1(stepKg)} kg to ${round1(nextW)} kg."
                } else {
                    nextW = roundHalfKg((w * 0.90).coerceAtLeast(0.0))
                    nextR = 5
                    reason = "Missed 5 reps -> 10% Greyskull reset to ${round1(nextW)} kg to build momentum and new rep PRs."
                }
            }
            ProgressionRule.WENDLER_531 -> {
                val est1Rm = estimateEnsemble1Rm(w.coerceAtLeast(20.0), r).estimated1RmKg
                val tm = est1Rm * 0.90
                when (waveWeekIndex % 4) {
                    0 -> {
                        nextW = roundHalfKg(tm * 0.85)
                        nextR = 5
                        nextS = 3
                        reason = "5/3/1 Week 1 (5s): top set at 85% of ${round1(tm)} kg Training Max (5+ AMRAP)."
                    }
                    1 -> {
                        nextW = roundHalfKg(tm * 0.90)
                        nextR = 3
                        nextS = 3
                        reason = "5/3/1 Week 2 (3s): top set at 90% of ${round1(tm)} kg Training Max (3+ AMRAP)."
                    }
                    2 -> {
                        nextW = roundHalfKg(tm * 0.95)
                        nextR = 1
                        nextS = 3
                        reason = "5/3/1 Week 3 (5/3/1): top set at 95% of ${round1(tm)} kg Training Max (1+ AMRAP)."
                    }
                    else -> {
                        nextW = roundHalfKg(tm * 0.60)
                        nextR = 5
                        nextS = 3
                        reason = "5/3/1 Week 4 (Deload): crisp 3x5 at 60% Training Max to shed fatigue."
                    }
                }
            }
            ProgressionRule.DUP_WAVE -> {
                val est1Rm = estimateEnsemble1Rm(w.coerceAtLeast(20.0), r).estimated1RmKg
                when (waveWeekIndex % 3) {
                    0 -> {
                        nextW = roundHalfKg(est1Rm * 0.72)
                        nextR = 10
                        nextS = 3
                        reason = "DUP Hypertrophy Day: 3x10 at ~72% e1RM for metabolic stimulus."
                    }
                    1 -> {
                        nextW = roundHalfKg(est1Rm * 0.80)
                        nextR = 6
                        nextS = 4
                        reason = "DUP Power Day: 4x6 at ~80% e1RM with explosive bar speed."
                    }
                    else -> {
                        nextW = roundHalfKg(est1Rm * 0.88)
                        nextR = 3
                        nextS = 5
                        reason = "DUP Strength Day: 5x3 at ~88% e1RM for peak neural output."
                    }
                }
            }
            ProgressionRule.DENSITY_REST -> {
                if (allSetsHitTarget && lastRestSeconds > 45) {
                    nextRest = (lastRestSeconds - 15).coerceAtLeast(45)
                    reason = "Density progression: keep ${round1(w)} kg x $r and trim rest from ${lastRestSeconds}s -> ${nextRest}s."
                } else if (allSetsHitTarget) {
                    nextW = roundHalfKg(w + stepKg)
                    nextRest = 90
                    reason = "Reached 45s rest floor -> jump to ${round1(nextW)} kg and reset rest to 90s."
                } else {
                    reason = "Hold ${lastRestSeconds}s rest until all sets finish cleanly."
                }
            }
            ProgressionRule.SKILL_LADDER -> {
                val ladder = listOf(3, 5, 8, 12)
                val nextStep = ladder.firstOrNull { it > r }
                if (allSetsHitTarget && nextStep != null) {
                    nextR = nextStep
                    reason = "Skill ladder rung unlocked -> target $nextStep clean reps before progressing leverage."
                } else if (allSetsHitTarget) {
                    nextR = 3
                    reason = "Mastered 12 clean reps -> advance to the next harder bodyweight variation at 3 reps."
                } else {
                    reason = "Own $r crisp reps with full ROM before climbing the ladder."
                }
            }
            ProgressionRule.ADD_TIME -> {
                nextR = if (allSetsHitTarget) r + 10 else r
                reason = if (allSetsHitTarget) {
                    "Isometric / carry progression: add +10s hold/carry time -> target ${nextR}s."
                } else {
                    "Hold ${r}s target until every set completes cleanly."
                }
            }
        }

        val plates = calculatePlates(nextW, unit)
        val prHint = evaluatePrProximity(nextW, nextR, historicalBest1RmKg)

        return ProgressionRecommendation(
            rule = rule,
            nextWeightKg = nextW,
            nextReps = nextR,
            nextSets = nextS,
            nextRestSeconds = nextRest,
            plainEnglishReason = reason,
            plateBreakdown = plates,
            prProximity = prHint
        )
    }

    fun calculatePowerliftingScores(
        totalKg: Double,
        bodyWeightKg: Double,
        isFemale: Boolean
    ): PowerliftingScores {
        val bw = bodyWeightKg.coerceIn(40.0, 210.0)
        val tot = totalKg.coerceAtLeast(0.0)

        // DOTS polynomial coefficients (official)
        val dDenom = if (isFemale) {
            -57.96288 + 13.6175032 * bw - 0.1126655495 * bw.pow(2) +
                0.0005158568 * bw.pow(3) - 0.0000010706 * bw.pow(4)
        } else {
            -307.75076 + 24.0900756 * bw - 0.1918759221 * bw.pow(2) +
                0.0007391293 * bw.pow(3) - 0.000001093 * bw.pow(4)
        }
        val dots = if (dDenom > 0.0) tot * (500.0 / dDenom) else 0.0

        // Classic Wilks coefficients
        val wDenom = if (isFemale) {
            594.31747775582 - 27.23842536447 * bw + 0.82112226871 * bw.pow(2) -
                0.00930733913 * bw.pow(3) + 0.00004731582 * bw.pow(4) - 0.00000009054 * bw.pow(5)
        } else {
            -216.0475144 + 16.2606339 * bw - 0.002388645 * bw.pow(2) -
                0.00113732 * bw.pow(3) + 0.00000701863 * bw.pow(4) - 0.00000001291 * bw.pow(5)
        }
        val wilks = if (wDenom > 0.0) tot * (500.0 / wDenom) else 0.0

        // IPF GL Classic Raw coefficients
        val ipfDenom = if (isFemale) {
            610.32796 - 1045.59282 * exp(-0.03048 * bw)
        } else {
            1199.72839 - 1025.18162 * exp(-0.00921 * bw)
        }
        val ipfGl = if (ipfDenom > 0.0) tot * (100.0 / ipfDenom) else 0.0

        val tier = when {
            dots >= 450 -> "Elite"
            dots >= 380 -> "Advanced"
            dots >= 300 -> "Intermediate"
            dots >= 220 -> "Novice"
            else -> "Foundation"
        }

        return PowerliftingScores(
            dots = round1(dots),
            wilks = round1(wilks),
            ipfGl = round1(ipfGl),
            classification = tier
        )
    }

    fun calculateBodyComp(
        weightKg: Double,
        heightCm: Double,
        bodyFatPct: Double? = null,
        isFemale: Boolean = false,
        neckCm: Double? = null,
        waistCm: Double? = null,
        hipCm: Double? = null
    ): BodyCompMetrics {
        val hMeters = (heightCm.coerceIn(120.0, 230.0)) / 100.0
        val w = weightKg.coerceIn(30.0, 250.0)
        val bmi = w / (hMeters * hMeters)

        val navyBf: Double? = if (neckCm != null && waistCm != null && neckCm > 20.0 && waistCm > neckCm) {
            val raw = if (isFemale && hipCm != null && hipCm > 40.0) {
                val sum = (waistCm + hipCm - neckCm).coerceAtLeast(1.0)
                (495.0 / (1.29579 - 0.35004 * log10(sum) + 0.22100 * log10(heightCm))) - 450.0
            } else {
                val diff = (waistCm - neckCm).coerceAtLeast(1.0)
                (495.0 / (1.0324 - 0.19077 * log10(diff) + 0.15456 * log10(heightCm))) - 450.0
            }
            round1(raw.coerceIn(4.0, 55.0))
        } else {
            null
        }

        val effectiveBf = (bodyFatPct ?: navyBf ?: if (isFemale) 24.0 else 16.0).coerceIn(4.0, 55.0)
        val leanMassKg = w * (1.0 - effectiveBf / 100.0)
        val ffmi = leanMassKg / (hMeters * hMeters)
        val normalizedFfmi = ffmi + 6.1 * (1.80 - hMeters)

        val interp = when {
            normalizedFfmi >= 23.0 -> "Superior muscularity (near natural ceiling)"
            normalizedFfmi >= 20.5 -> "Athletic / visibly muscular frame"
            normalizedFfmi >= 18.5 -> "Solid healthy lean mass"
            else -> "Building foundation lean mass"
        }

        return BodyCompMetrics(
            bmi = round1(bmi),
            ffmi = round1(ffmi),
            normalizedFfmi = round1(normalizedFfmi),
            navyBodyFatPct = navyBf,
            interpretation = interp
        )
    }

    fun evaluateStructuralBalance(
        squat1RmKg: Double,
        bench1RmKg: Double,
        deadlift1RmKg: Double,
        ohp1RmKg: Double,
        row1RmKg: Double
    ): List<StructuralBalanceCheck> {
        val anchor = squat1RmKg.coerceAtLeast(1.0)
        fun ratio(value: Double) = ((value / anchor) * 100.0).roundToInt()
        fun status(actual: Int, target: Int): String = when {
            actual < target - 10 -> "Lagging (prioritize)"
            actual > target + 12 -> "Dominant"
            else -> "Balanced"
        }
        return listOf(
            StructuralBalanceCheck("Bench vs Squat", ratio(bench1RmKg), 75, status(ratio(bench1RmKg), 75)),
            StructuralBalanceCheck("Deadlift vs Squat", ratio(deadlift1RmKg), 120, status(ratio(deadlift1RmKg), 120)),
            StructuralBalanceCheck("OHP vs Squat", ratio(ohp1RmKg), 50, status(ratio(ohp1RmKg), 50)),
            StructuralBalanceCheck("Barbell Row vs Squat", ratio(row1RmKg), 70, status(ratio(row1RmKg), 70))
        )
    }

    fun calculateRunningPace(distanceKm: Double, durationSeconds: Int): RunningPaceResult {
        val d = distanceKm.coerceAtLeast(0.1)
        val sec = durationSeconds.coerceAtLeast(10)
        val secPerKm = sec / d
        val secPerMile = secPerKm * 1.609344
        val speedKmh = round1(d / (sec / 3600.0))

        // Pete Riegel race time formula: T2 = T1 * (D2 / D1)^1.06
        fun predict(targetKm: Double): String {
            val tSec = (sec * (targetKm / d).pow(1.06)).roundToInt()
            return formatClock(tSec)
        }

        return RunningPaceResult(
            paceMinPerKm = formatPace(secPerKm),
            paceMinPerMile = formatPace(secPerMile),
            speedKmh = speedKmh,
            predicted5k = predict(5.0),
            predicted10k = predict(10.0),
            predictedHalf = predict(21.0975),
            predictedMarathon = predict(42.195)
        )
    }

    private fun formatPace(secondsPerUnit: Double): String {
        val total = secondsPerUnit.roundToInt().coerceAtLeast(0)
        val mins = total / 60
        val secs = total % 60
        return "$mins:${secs.toString().padStart(2, '0')}"
    }

    private fun formatClock(totalSeconds: Int): String {
        val s = totalSeconds.coerceAtLeast(0)
        val h = s / 3600
        val m = (s % 3600) / 60
        val rem = s % 60
        return if (h > 0) {
            "$h:${m.toString().padStart(2, '0')}:${rem.toString().padStart(2, '0')}"
        } else {
            "$m:${rem.toString().padStart(2, '0')}"
        }
    }

    private fun round1(v: Double): Double = (v * 10.0).roundToInt() / 10.0
    private fun roundHalfKg(v: Double): Double = (v * 2.0).roundToInt() / 2.0
}
