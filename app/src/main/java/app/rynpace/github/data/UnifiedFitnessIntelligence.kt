package app.rynpace.github.data

import app.rynpace.github.data.local.completeEnergy
import app.rynpace.github.data.local.hasEnergy
import app.rynpace.github.data.local.MacroField
import app.rynpace.github.data.local.BiometricLogEntity
import app.rynpace.github.data.local.CardioSessionEntity
import app.rynpace.github.data.local.CycleLogEntity
import app.rynpace.github.data.local.FoodLogEntity
import app.rynpace.github.data.local.InjuryPainLogEntity
import app.rynpace.github.data.local.MobilityRomLogEntity
import app.rynpace.github.data.local.NutritionProfileEntity
import app.rynpace.github.data.local.ReadinessLogEntity
import app.rynpace.github.data.local.WorkoutSessionWithSets
import app.rynpace.github.data.local.WorkoutSetEntity
import app.rynpace.github.data.preferences.UnitFormatters
import app.rynpace.github.data.preferences.WeightUnit
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

enum class CardioModality {
    HIIT,
    RUNNING,
    CYCLING,
    ROWING,
    SWIMMING,
    WALKING,
    OTHER
}

// ============================================================================
// 1. Unified Hybrid Load & ACWR (Acute:Chronic Workload Ratio) Engine
// ============================================================================

enum class AcwrZone(val label: String, val guidance: String) {
    BUILDING("Building Base", "Safe room to ramp up sets or aerobic volume gradually."),
    SWEET_SPOT("Sweet Spot (0.8–1.3)", "Optimal balance of stimulus and recovery for steady gains."),
    CAUTION("Elevated Load (1.3–1.5)", "Monitor soreness & sleep closely before adding top-end intensity."),
    OVERREACH("Overreach Risk (>1.5)", "High fatigue spike — take a guilt-free recovery day or deload.")
}

data class HybridLoadReport(
    val acute7dLoad: Double = 0.0,
    val chronicWeeklyAvgLoad: Double = 0.0,
    val strength7dLoad: Double = 0.0,
    val cardio7dLoad: Double = 0.0,
    val acwr: Double = 1.0,
    val zone: AcwrZone = AcwrZone.BUILDING,
    val interferenceWarning: String? = null,
    val permissionToRestMessage: String? = null
)

// ============================================================================
// 2. Adaptive Weekly TDEE Coach (Empirical Expenditure)
// ============================================================================

data class AdaptiveTdeeReport(
    val estimatedTdeeKcal: Int,
    val recommendedCalorieTarget: Int,
    val currentCalorieTarget: Int,
    val deltaKcal: Int,
    val trendWeightKg: Double?,
    val weeklyWeightRateKg: Double?,
    val loggedFoodDays14d: Int,
    val weighInDays14d: Int,
    val confidenceLabel: String, // High, Medium, Building
    val explanation: String,
    val proteinTargetG: Int,
    val carbsTargetG: Int,
    val fatTargetG: Int
)

// ============================================================================
// 3. Injury / Pain Smart Exercise Swapper & 5-Min PT Pre-Hab Engine
// ============================================================================

data class PainSwapSuggestion(
    val injuryRegion: String,
    val painScale: Int,
    val warningTitle: String,
    val saferAlternatives: List<Pair<String, String>>, // Exercise Name -> Muscle Group
    val preHabRoutineTitle: String,
    val preHabSteps: List<String>
)

// ============================================================================
// 4. Cycle-Synced Physiology & Training Context Engine
// ============================================================================

enum class CyclePhase(
    val key: String,
    val label: String,
    val trainingGuidance: String,
    val nutritionGuidance: String,
    val intensityMultiplier: Double,
    val lutealKcalBuffer: Int
) {
    MENSTRUAL(
        key = "MENSTRUAL",
        label = "Menstrual Phase",
        trainingGuidance = "Permission to scale top-end intensity 10–15%. Prioritize technique, tempo, and mobility.",
        nutritionGuidance = "Focus on iron-rich proteins, hydration, and anti-inflammatory omega-3s.",
        intensityMultiplier = 0.88,
        lutealKcalBuffer = 0
    ),
    FOLLICULAR(
        key = "FOLLICULAR",
        label = "Follicular Phase",
        trainingGuidance = "Rising estrogen boosts recovery & pain tolerance — prime window for progressive overload.",
        nutritionGuidance = "Great carb utilization window; fuel heavy sessions with complex carbs.",
        intensityMultiplier = 1.02,
        lutealKcalBuffer = 0
    ),
    OVULATORY(
        key = "OVULATORY",
        label = "Ovulatory Peak",
        trainingGuidance = "Peak neuromuscular output & PR window. Warm up joints thoroughly before heavy singles.",
        nutritionGuidance = "Hit protein and electrolyte targets around peak strength sessions.",
        intensityMultiplier = 1.05,
        lutealKcalBuffer = 0
    ),
    LUTEAL(
        key = "LUTEAL",
        label = "Luteal Phase",
        trainingGuidance = "Higher core temp & resting HR can make RPE feel heavier. Favor steady sets & aerobic base.",
        nutritionGuidance = "Resting metabolic rate rises ~100–150 kcal; magnesium & steady protein curb cravings.",
        intensityMultiplier = 0.94,
        lutealKcalBuffer = 120
    )
}

data class CycleGuidanceSnapshot(
    val phase: CyclePhase,
    val dayOfCycle: Int,
    val cycleLengthDays: Int,
    val recentSymptoms: List<String>
)

// ============================================================================
// 5. Cross-Domain Root-Cause Diagnostic ("Why Am I Stalling?")
// ============================================================================

data class RootCauseDiagnostic(
    val title: String,
    val detail: String,
    val severity: String // Positive, Info, Caution
)

// ============================================================================
// 6. Quiet Shorthand Set Parser ("bench 185x6 rpe 8" / "80kg 8")
// ============================================================================

data class ParsedQuickSet(
    val exerciseQuery: String?,
    val weightKg: Double,
    val reps: Int,
    val rpe: Double?
)

object UnifiedFitnessIntelligence {

    val INJURY_BODY_REGIONS = listOf(
        "Knee", "Lower Back", "Shoulder", "Wrist/Elbow", "Hip", "Ankle", "Neck"
    )

    val PAIN_TYPES = listOf("Sharp", "Dull Ache", "Tightness", "Soreness")

    val CYCLE_SYMPTOMS = listOf(
        "Cramps", "Fatigue", "Bloating", "Headache", "Low Mood", "High Energy", "Strong Lifts"
    )

    val MOBILITY_ROM_PRESETS = listOf(
        Triple("Ankle Dorsiflexion", "cm", "Knee-to-wall distance"),
        Triple("Hip Internal Rotation", "deg", "Seated 90/90 angle"),
        Triple("Overhead Shoulder Reach", "deg", "Wall slide flexion"),
        Triple("Hamstring Sit-and-Reach", "cm", "Past-toes reach"),
        Triple("Thoracic Rotation", "deg", "Open-book rotation")
    )

    fun normalizeCardioModality(activityType: String): CardioModality {
        val low = activityType.trim().lowercase(Locale.US)
        return when {
            low.contains("hiit") || low.contains("sprint") || low.contains("tabata") || low.contains("interval") ->
                CardioModality.HIIT
            low.contains("run") || low.contains("jog") || low.contains("treadmill") ->
                CardioModality.RUNNING
            low.contains("cycl") || low.contains("bike") || low.contains("spin") || low.contains("peloton") ->
                CardioModality.CYCLING
            low.contains("row") || low.contains("erg") ->
                CardioModality.ROWING
            low.contains("swim") ->
                CardioModality.SWIMMING
            low.contains("walk") || low.contains("hike") ->
                CardioModality.WALKING
            else -> CardioModality.OTHER
        }
    }

    fun isCompletedWorkingSet(set: WorkoutSetEntity): Boolean =
        set.completed && !set.setType.equals("WARMUP", ignoreCase = true)

    fun computeHybridLoadReport(
        workouts: List<WorkoutSessionWithSets>,
        cardioSessions: List<CardioSessionEntity>,
        todayKey: String = CoreMetricDomain.todayDateKey(),
        readinessScore: Int? = null
    ): HybridLoadReport {
        val last7 = (0..6).map { CoreMetricDomain.shiftDateKey(todayKey, -it) }.toSet()
        val last28 = (0..27).map { CoreMetricDomain.shiftDateKey(todayKey, -it) }.toSet()
        val recent48h = setOf(todayKey, CoreMetricDomain.shiftDateKey(todayKey, -1))

        fun strengthSessionLoad(s: WorkoutSessionWithSets): Double {
            if (s.sets.isEmpty()) return (s.session.durationMinutes * 4.0)
            val workingSets = s.sets.filter(::isCompletedWorkingSet)
            if (workingSets.isEmpty()) return 0.0
            return workingSets.sumOf { set ->
                val intensityFactor = ((set.rpe ?: 7.5) / 8.0).coerceIn(0.6, 1.35)
                18.0 * intensityFactor
            }
        }

        fun cardioSessionLoad(c: CardioSessionEntity): Double {
            val modalityFactor = when (normalizeCardioModality(c.activityType)) {
                CardioModality.HIIT -> 9.5
                CardioModality.RUNNING -> 8.0
                CardioModality.CYCLING, CardioModality.ROWING, CardioModality.SWIMMING -> 7.0
                CardioModality.WALKING -> 4.0
                CardioModality.OTHER -> 4.5
            }
            return c.durationMinutes * modalityFactor
        }

        val strength7d = workouts.filter { it.session.dateKey in last7 }.sumOf(::strengthSessionLoad)
        val cardio7d = cardioSessions.filter { it.dateKey in last7 }.sumOf(::cardioSessionLoad)
        val acute7d = strength7d + cardio7d

        val strength28d = workouts.filter { it.session.dateKey in last28 }.sumOf(::strengthSessionLoad)
        val cardio28d = cardioSessions.filter { it.dateKey in last28 }.sumOf(::cardioSessionLoad)
        val activeDates28 = buildList {
            workouts.filter { it.session.dateKey in last28 }.forEach { add(it.session.dateKey) }
            cardioSessions.filter { it.dateKey in last28 }.forEach { add(it.dateKey) }
        }
        val earliestDaysAgo = activeDates28.maxOfOrNull { daysBetween(it, todayKey).coerceAtLeast(0) } ?: 0
        val activeWeeks = ((earliestDaysAgo / 7) + 1).coerceIn(1, 4).toDouble()
        val chronicWeekly = ((strength28d + cardio28d) / activeWeeks).coerceAtLeast(180.0)

        val acwr = if (acute7d <= 0.0) 0.0 else (acute7d / chronicWeekly)
        val rawZone = when {
            acute7d < 120.0 || acwr < 0.8 -> AcwrZone.BUILDING
            acwr <= 1.3 -> AcwrZone.SWEET_SPOT
            acwr <= 1.5 -> AcwrZone.CAUTION
            else -> AcwrZone.OVERREACH
        }
        // During an athlete's initial baseline window (<10 days of history), avoid false OVERREACH flags
        val zone = if (earliestDaysAgo < 10 && rawZone.ordinal > AcwrZone.SWEET_SPOT.ordinal) {
            AcwrZone.SWEET_SPOT
        } else {
            rawZone
        }

        // Cross-modality interference check (Heavy legs + running within 48h)
        val recentLowerSets = workouts
            .filter { it.session.dateKey in recent48h }
            .flatMap { it.sets }
            .count {
                isCompletedWorkingSet(it) &&
                    (it.muscleGroup.contains("Leg", ignoreCase = true) ||
                        it.muscleGroup.contains("Quad", ignoreCase = true) ||
                        it.muscleGroup.contains("Glute", ignoreCase = true) ||
                        it.muscleGroup.contains("Hamstring", ignoreCase = true))
            }
        val recentRun = cardioSessions.any {
            val modality = normalizeCardioModality(it.activityType)
            it.dateKey in recent48h && (modality == CardioModality.RUNNING || modality == CardioModality.HIIT)
        }

        val interference = when {
            recentLowerSets >= 8 && recentRun ->
                "Cross-modality interference detected: $recentLowerSets heavy lower-body sets paired with recent run/HIIT within 48h. Prioritize Zone-2 recovery or upper body next."
            recentLowerSets >= 10 ->
                "Heavy leg fatigue active ($recentLowerSets working sets in 48h) — swap tomorrow's speed run for an easy aerobic jog or upper-body session."
            else -> null
        }

        val permissionToRest = when {
            zone == AcwrZone.OVERREACH ->
                "Permission to Rest: Your 7-day hybrid load spiked (${String.format(Locale.US, "%.2f", acwr)}x baseline). Taking a recovery day protects long-term PRs."
            (readinessScore ?: 75) < 55 ->
                "Permission to Rest: Readiness is low ($readinessScore/100). Activate Recovery Pause so your streak stays protected while your CNS rebounds."
            else -> null
        }

        return HybridLoadReport(
            acute7dLoad = acute7d,
            chronicWeeklyAvgLoad = chronicWeekly,
            strength7dLoad = strength7d,
            cardio7dLoad = cardio7d,
            acwr = acwr,
            zone = zone,
            interferenceWarning = interference,
            permissionToRestMessage = permissionToRest
        )
    }

    fun computeAdaptiveTdee(
        profile: NutritionProfileEntity,
        allFoodLogs: List<FoodLogEntity>,
        biometrics: List<BiometricLogEntity>,
        todayKey: String = CoreMetricDomain.todayDateKey(),
        weightUnit: WeightUnit = WeightUnit.KG
    ): AdaptiveTdeeReport {
        val last14Keys = (0..13).map { CoreMetricDomain.shiftDateKey(todayKey, -it) }.toSet()
        val foodsByDay = allFoodLogs
            .filter { it.dateKey in last14Keys }
            .groupBy { it.dateKey }
            .filterValues { items -> items.all { it.hasEnergy } }
            .mapValues { (_, items) -> items.sumOf { it.calories } }
            .filterValues { it >= 500.0 } // ignore incomplete single-snack logs

        // Deduplicate multiple weigh-ins on the same calendar date (take latest entry per day)
        val dailyWeights = biometrics
            .filter { it.weightKg != null && it.weightKg > 25.0 }
            .groupBy { it.dateKey }
            .mapValues { (_, entries) -> entries.maxByOrNull { it.recordedAtEpochMs } ?: entries.last() }
            .toSortedMap()

        // Exponential Moving Average (EMA) smooths daily water fluctuations
        var ema: Double? = null
        val emaByDate = mutableMapOf<String, Double>()
        dailyWeights.forEach { (dateKey, entry) ->
            val w = entry.weightKg ?: return@forEach
            val nextEma = ema?.let { it * 0.72 + w * 0.28 } ?: w
            ema = nextEma
            emaByDate[dateKey] = nextEma
        }

        val recentWeights = dailyWeights.filterKeys { it in last14Keys }.values.toList()
        val latestTrend = ema ?: profile.weightKg
        val formulaTargets = CoreMetricDomain.calculateTargets(
            weightKg = latestTrend,
            heightCm = profile.heightCm,
            ageYears = profile.ageYears,
            sex = BiologicalSex.fromKey(profile.sex),
            activity = ActivityLevel.fromKey(profile.activityLevel),
            goal = FitnessGoal.fromKey(profile.goalType)
        )

        val goal = FitnessGoal.fromKey(profile.goalType)
        val actualDaySpan = if (recentWeights.size >= 2) {
            daysBetween(recentWeights.first().dateKey, recentWeights.last().dateKey)
        } else 0
        val canComputeEmpirical = foodsByDay.size >= 5 && recentWeights.size >= 2 && actualDaySpan >= 3

        val (estimatedTdee, weeklyRateKg, confidence, explanation) = if (canComputeEmpirical) {
            val avgIntake = foodsByDay.values.average()
            val firstDate = recentWeights.first().dateKey
            val lastDate = recentWeights.last().dateKey
            val daySpan = actualDaySpan.coerceAtLeast(3)
            val startTrend = emaByDate[firstDate] ?: recentWeights.first().weightKg ?: latestTrend
            val endTrend = emaByDate[lastDate] ?: recentWeights.last().weightKg ?: latestTrend
            val weightDeltaKg = endTrend - startTrend
            val ratePerWeek = (weightDeltaKg / daySpan.toDouble()) * 7.0
            // 1 kg body mass ≈ 7700 kcal energy reserve; clamp daily implied delta to prevent noisy spikes
            val impliedDailyEnergyDelta = ((weightDeltaKg * 7700.0) / daySpan.toDouble()).coerceIn(-750.0, 750.0)
            val rawEmpiricalTdee = (avgIntake - impliedDailyEnergyDelta).roundToInt()
            // Blend empirical with formula for stability when under 10 days logged
            val blendWeight = if (foodsByDay.size >= 10 && recentWeights.size >= 4) 0.85 else 0.65
            val blendedTdee = ((rawEmpiricalTdee * blendWeight) + (formulaTargets.tdeeKcal * (1.0 - blendWeight)))
                .roundToInt()
                .coerceIn(1350, 5200)
            val conf = if (foodsByDay.size >= 10 && recentWeights.size >= 4) "High" else "Medium"
            val displayRate = UnitFormatters.kgToDisplay(ratePerWeek, weightUnit)
            val rateDir = if (displayRate >= 0) "+%.2f".format(Locale.US, displayRate) else "%.2f".format(Locale.US, displayRate)
            val unitSuffix = if (weightUnit == WeightUnit.LB) "lb" else "kg"
            Quad(
                blendedTdee,
                ratePerWeek,
                conf,
                "Based on ${foodsByDay.size} logged food days (avg ${avgIntake.roundToInt()} kcal) & $rateDir $unitSuffix/wk trend weight."
            )
        } else {
            Quad(
                formulaTargets.tdeeKcal,
                null,
                "Building",
                "Log 5+ food days and 2+ weigh-ins at least 3 days apart over 14 days to shift from Mifflin-St Jeor baseline to empirical TDEE."
            )
        }

        val recommendedCal = (estimatedTdee + goal.calorieDelta).coerceAtLeast(1250)
        val deltaFromCurrent = recommendedCal - profile.calorieTarget
        val proteinG = (latestTrend * 2.0).roundToInt().coerceIn(90, 260)
        val fatG = ((recommendedCal * 0.25) / 9.0).roundToInt().coerceAtLeast(45)
        val carbsG = (((recommendedCal - (proteinG * 4) - (fatG * 9)) / 4.0).roundToInt()).coerceAtLeast(75)

        return AdaptiveTdeeReport(
            estimatedTdeeKcal = estimatedTdee,
            recommendedCalorieTarget = recommendedCal,
            currentCalorieTarget = profile.calorieTarget,
            deltaKcal = deltaFromCurrent,
            trendWeightKg = latestTrend,
            weeklyWeightRateKg = weeklyRateKg,
            loggedFoodDays14d = foodsByDay.size,
            weighInDays14d = recentWeights.size,
            confidenceLabel = confidence,
            explanation = explanation,
            proteinTargetG = proteinG,
            carbsTargetG = carbsG,
            fatTargetG = fatG
        )
    }

    fun findPainSwapForExercise(
        exerciseName: String,
        muscleGroup: String,
        activeInjuries: List<InjuryPainLogEntity>
    ): PainSwapSuggestion? {
        if (activeInjuries.isEmpty()) return null
        val lowerEx = exerciseName.lowercase()
        val lowerMuscle = muscleGroup.lowercase()

        for (injury in activeInjuries.sortedByDescending { it.painScale }) {
            val region = injury.bodyRegion
            val stressed = when (region.lowercase()) {
                "knee" -> lowerEx.contains("squat") || lowerEx.contains("lunge") ||
                    lowerEx.contains("leg press") || lowerEx.contains("extension") ||
                    lowerEx.contains("jump") || lowerMuscle.contains("leg")
                "lower back" -> lowerEx.contains("deadlift") || lowerEx.contains("squat") ||
                    lowerEx.contains("barbell row") || lowerEx.contains("good morning") ||
                    lowerEx.contains("bent")
                "shoulder" -> lowerEx.contains("bench") || lowerEx.contains("overhead") ||
                    lowerEx.contains("press") || lowerEx.contains("dip") ||
                    lowerEx.contains("fly") || lowerEx.contains("lateral") ||
                    lowerMuscle.contains("shoulder")
                "wrist/elbow" -> lowerEx.contains("curl") || lowerEx.contains("skull") ||
                    lowerEx.contains("pushdown") || lowerEx.contains("bench") ||
                    lowerEx.contains("front squat")
                "hip" -> lowerEx.contains("squat") || lowerEx.contains("deadlift") ||
                    lowerEx.contains("lunge") || lowerEx.contains("split")
                "ankle" -> lowerEx.contains("calf") || lowerEx.contains("squat") ||
                    lowerEx.contains("lunge") || lowerEx.contains("run")
                "neck" -> lowerEx.contains("shrug") || lowerEx.contains("overhead") ||
                    lowerEx.contains("barbell squat")
                else -> false
            }
            if (stressed) {
                return buildSwapSuggestion(region, injury.painScale, injury.side)
            }
        }
        return null
    }

    fun buildSwapSuggestion(region: String, painScale: Int, side: String = "Both"): PainSwapSuggestion {
        val sidePrefix = if (side.equals("Both", ignoreCase = true)) "" else "$side "
        return when (region.lowercase()) {
            "knee" -> PainSwapSuggestion(
                injuryRegion = region,
                painScale = painScale,
                warningTitle = "${sidePrefix}Knee pain ($painScale/10) — swap high shear load",
                saferAlternatives = listOf(
                    "Box Squat (Controlled Depth)" to "Legs",
                    "Barbell Hip Thrust" to "Legs",
                    "Romanian Deadlift" to "Legs"
                ),
                preHabRoutineTitle = "5-Min Knee Tendon Pre-Hab",
                preHabSteps = listOf(
                    "Spanish Squat Isometric Hold — 3 x 30s",
                    "Terminal Knee Extensions (Band) — 2 x 15",
                    "Glute Bridge March — 2 x 12"
                )
            )
            "lower back" -> PainSwapSuggestion(
                injuryRegion = region,
                painScale = painScale,
                warningTitle = "Lower Back pain ($painScale/10) — reduce spinal axial load",
                saferAlternatives = listOf(
                    "Chest-Supported Row" to "Back",
                    "Bulgarian Split Squat" to "Legs",
                    "Leg Press (Neutral Pelvis)" to "Legs"
                ),
                preHabRoutineTitle = "5-Min McGill Big-3 Spine Stability",
                preHabSteps = listOf(
                    "Bird-Dog Controlled Reach — 2 x 8/side",
                    "Side Plank (Knees or Full) — 2 x 25s/side",
                    "Cat-Cow + 90/90 Diaphragmatic Breaths — 60s"
                )
            )
            "shoulder" -> PainSwapSuggestion(
                injuryRegion = region,
                painScale = painScale,
                warningTitle = "${sidePrefix}Shoulder pain ($painScale/10) — protect anterior capsule",
                saferAlternatives = listOf(
                    "Neutral-Grip Dumbbell Press" to "Chest",
                    "Dumbbell Floor Press" to "Chest",
                    "Landmine Press" to "Shoulders"
                ),
                preHabRoutineTitle = "5-Min Rotator Cuff & Scapular Pre-Hab",
                preHabSteps = listOf(
                    "Band External Rotations — 2 x 15/side",
                    "Scapular Wall Slides — 2 x 10",
                    "Face Pulls (Light Band) — 2 x 15"
                )
            )
            "wrist/elbow" -> PainSwapSuggestion(
                injuryRegion = region,
                painScale = painScale,
                warningTitle = "${sidePrefix}Wrist/Elbow pain ($painScale/10) — use neutral grip",
                saferAlternatives = listOf(
                    "Hammer Dumbbell Curl" to "Arms",
                    "Cable Rope Pushdown" to "Arms",
                    "Machine Chest Press" to "Chest"
                ),
                preHabRoutineTitle = "5-Min Tendon Glide & Forearm Pre-Hab",
                preHabSteps = listOf(
                    "Eccentric Wrist Extensions (Light DB) — 2 x 15",
                    "Pronation / Supination Rotations — 2 x 12",
                    "Gentle Forearm Flexor Stretch — 45s"
                )
            )
            "hip" -> PainSwapSuggestion(
                injuryRegion = region,
                painScale = painScale,
                warningTitle = "${sidePrefix}Hip pain ($painScale/10) — limit deep hip pinch",
                saferAlternatives = listOf(
                    "Glute Bridge" to "Legs",
                    "Cable Pull-Through" to "Legs",
                    "Hamstring Curl" to "Legs"
                ),
                preHabRoutineTitle = "5-Min 90/90 Hip Capsule Pre-Hab",
                preHabSteps = listOf(
                    "90/90 Hip Switches — 2 x 10",
                    "Clamshell Band Activation — 2 x 15/side",
                    "Hip Flexor Half-Kneeling Mobilization — 45s/side"
                )
            )
            else -> PainSwapSuggestion(
                injuryRegion = region,
                painScale = painScale,
                warningTitle = "${sidePrefix}$region discomfort ($painScale/10) — scale load safely",
                saferAlternatives = listOf(
                    "Seated Machine Variation" to "Full Body",
                    "Isometric Controlled Hold" to "Full Body",
                    "Zone-2 Low-Impact Bike" to "Cardio"
                ),
                preHabRoutineTitle = "5-Min Gentle Joint Mobility Reset",
                preHabSteps = listOf(
                    "Controlled Articular Rotations (CARs) — 60s",
                    "Light Isometric Activation — 2 x 20s",
                    "Full Breath Down-Regulation — 60s"
                )
            )
        }
    }

    fun computeCycleGuidance(
        cycleLogs: List<CycleLogEntity>,
        cycleLengthDays: Int,
        todayKey: String = CoreMetricDomain.todayDateKey()
    ): CycleGuidanceSnapshot? {
        if (cycleLogs.isEmpty()) return null
        val sorted = cycleLogs.sortedByDescending { it.dateKey }
        val latest = sorted.first()
        val lastPeriodStart = sorted.firstOrNull { it.isPeriodStart } ?: latest
        val daysSince = daysBetween(lastPeriodStart.dateKey, todayKey).coerceAtLeast(0)
        val safeLen = cycleLengthDays.coerceIn(21, 40)
        val dayOfCycle = (daysSince % safeLen) + 1

        // Manual phase overrides expire after 5 days so the cycle naturally advances
        val overrideAgeDays = daysBetween(latest.dateKey, todayKey)
        val overridePhase = if (overrideAgeDays in 0..5) {
            CyclePhase.entries.firstOrNull {
                it.key.equals(latest.phaseOverride, ignoreCase = true)
            }
        } else null
        val computedPhase = overridePhase ?: when {
            dayOfCycle <= 5 -> CyclePhase.MENSTRUAL
            dayOfCycle <= (safeLen * 0.46).roundToInt() -> CyclePhase.FOLLICULAR
            dayOfCycle <= (safeLen * 0.57).roundToInt() -> CyclePhase.OVULATORY
            else -> CyclePhase.LUTEAL
        }
        val symptoms = latest.symptomsCsv
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        return CycleGuidanceSnapshot(
            phase = computedPhase,
            dayOfCycle = dayOfCycle,
            cycleLengthDays = safeLen,
            recentSymptoms = symptoms
        )
    }

    fun buildRootCauseDiagnostics(
        hybridLoad: HybridLoadReport,
        readiness: ReadinessLogEntity?,
        avgCalories7d: Int,
        calorieTarget: Int,
        avgProtein7d: Int,
        proteinTargetG: Int,
        activeInjuries: List<InjuryPainLogEntity>,
        cycleGuidance: CycleGuidanceSnapshot?,
        avgSleepHours: Double?,
        hasNutritionTargets: Boolean = true
    ): List<RootCauseDiagnostic> = buildList {
        if (hybridLoad.interferenceWarning != null) {
            add(
                RootCauseDiagnostic(
                    title = "Cross-Modality Interference",
                    detail = hybridLoad.interferenceWarning,
                    severity = "Caution"
                )
            )
        }
        if (hybridLoad.zone == AcwrZone.OVERREACH) {
            add(
                RootCauseDiagnostic(
                    title = "Cumulative Fatigue Spike (ACWR ${String.format(Locale.US, "%.2f", hybridLoad.acwr)})",
                    detail = "Your 7-day lifting + cardio load is well above your 4-week average. Stalling lifts are likely CNS fatigue—take 1–2 recovery days.",
                    severity = "Caution"
                )
            )
        }
        if (avgSleepHours != null && avgSleepHours < 6.5) {
            add(
                RootCauseDiagnostic(
                    title = "Sleep Debt Limiting Recovery (${String.format(Locale.US, "%.1fh", avgSleepHours)})",
                    detail = "Sleeping under 6.5h blunts muscle protein synthesis and elevates RPE. Aim for +45 min sleep tonight before increasing working weights.",
                    severity = "Caution"
                )
            )
        }
        if (hasNutritionTargets && avgCalories7d > 0 && avgProtein7d > 0) {
            if (avgProtein7d < (proteinTargetG * 0.82)) {
                add(
                    RootCauseDiagnostic(
                        title = "Protein Gap (${avgProtein7d}g vs ${proteinTargetG}g)",
                        detail = "Low daily protein slows recovery between sessions. Add one 30g protein serving (whey, Greek yogurt, or lean poultry).",
                        severity = "Caution"
                    )
                )
            } else if (avgCalories7d < calorieTarget - 350) {
                add(
                    RootCauseDiagnostic(
                        title = "Steep Caloric Deficit (${avgCalories7d} vs $calorieTarget kcal)",
                        detail = "Energy intake is significantly below target—flat gym performance may reflect low glycogen rather than lost strength.",
                        severity = "Info"
                    )
                )
            }
        }
        if (activeInjuries.isNotEmpty()) {
            val top = activeInjuries.first()
            add(
                RootCauseDiagnostic(
                    title = "Active Pain Flag: ${top.bodyRegion} (${top.painScale}/10)",
                    detail = "Live workouts will automatically highlight joint-friendly swaps and 5-min PT pre-hab for your ${top.bodyRegion.lowercase()}.",
                    severity = "Caution"
                )
            )
        }
        if (cycleGuidance != null) {
            add(
                RootCauseDiagnostic(
                    title = "${cycleGuidance.phase.label} (Day ${cycleGuidance.dayOfCycle})",
                    detail = cycleGuidance.phase.trainingGuidance,
                    severity = "Info"
                )
            )
        }
        if (isEmpty()) {
            add(
                RootCauseDiagnostic(
                    title = "All Systems Aligned",
                    detail = if (readiness != null) {
                        "Readiness (${readiness.readinessScore}/100), training load, and fuel signals show no hidden recovery bottlenecks."
                    } else {
                        "No fatigue spikes or injury flags detected. Log workouts, meals, and check-ins to surface deep cross-domain diagnostics."
                    },
                    severity = "Positive"
                )
            )
        }
    }

    /**
     * Parses quiet shorthand set entry like:
     * - "bench 185 x 6 rpe 8"
     * - "80kg 8"
     * - "100 x 5 @8.5"
     * - "225 for 5"
     */
    fun parseQuickSetShorthand(rawInput: String, defaultUnit: WeightUnit): ParsedQuickSet? {
        val cleaned = rawInput.trim()
        if (cleaned.isBlank()) return null

        val rpeRegex = Regex("""(?:rpe|@)\s*(\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)
        val rpeMatch = rpeRegex.find(cleaned)
        val parsedRpe = rpeMatch?.groupValues?.getOrNull(1)?.toDoubleOrNull()?.coerceIn(5.0, 10.0)
        val withoutRpe = rpeMatch?.let { cleaned.replace(it.value, " ") } ?: cleaned

        val setRegex = Regex(
            """^(.*?)\s*(\d+(?:\.\d+)?)\s*(kg|kgs|lb|lbs)?\s*(?:x|\*|for|reps|sets|\s)\s*(\d+)(?:\s*reps?)?$""",
            RegexOption.IGNORE_CASE
        )
        val match = setRegex.find(withoutRpe.trim()) ?: return null
        val exercisePart = match.groupValues[1].trim().takeIf { it.isNotBlank() }
        val rawWeight = match.groupValues[2].toDoubleOrNull() ?: return null
        val unitToken = match.groupValues[3].lowercase()
        val reps = match.groupValues[4].toIntOrNull()?.coerceIn(1, 200) ?: return null

        val weightKg = when {
            unitToken.startsWith("lb") -> UnitFormatters.displayToKg(rawWeight, WeightUnit.LB)
            unitToken.startsWith("kg") -> rawWeight
            else -> UnitFormatters.displayToKg(rawWeight, defaultUnit)
        }

        return ParsedQuickSet(
            exerciseQuery = exercisePart,
            weightKg = (weightKg * 10.0).roundToInt() / 10.0,
            reps = reps,
            rpe = parsedRpe
        )
    }

    fun buildCoachPt4WeekReport(
        workouts: List<WorkoutSessionWithSets>,
        cardio: List<CardioSessionEntity>,
        foodLogs: List<FoodLogEntity>,
        biometrics: List<BiometricLogEntity>,
        injuries: List<InjuryPainLogEntity>,
        romLogs: List<MobilityRomLogEntity>,
        profile: NutritionProfileEntity?,
        weightUnit: WeightUnit,
        todayKey: String = CoreMetricDomain.todayDateKey()
    ): String {
        val last28 = (0..27).map { CoreMetricDomain.shiftDateKey(todayKey, -it) }.toSet()
        val recentWorkouts = workouts.filter { it.session.dateKey in last28 }
        val recentCardio = cardio.filter { it.dateKey in last28 }
        val recentFoodsByDay = foodLogs.filter { it.dateKey in last28 }.groupBy { it.dateKey }
        val hybridLoad = computeHybridLoadReport(workouts, cardio, todayKey)
        val adaptiveTdee = profile?.let { computeAdaptiveTdee(it, foodLogs, biometrics, todayKey, weightUnit) }

        val totalVolumeKg = recentWorkouts.sumOf { it.session.totalVolumeKg }
        val totalPrs = recentWorkouts.sumOf { it.session.prCount }
        val energyDays = recentFoodsByDay.values.mapNotNull { it.completeEnergy() }
        val proteinDays = recentFoodsByDay.values.filter { rows ->
            rows.none { MacroField.PROTEIN in it.missingFields.orEmpty().split(',') }
        }.map { rows -> rows.sumOf { it.proteinG } }
        val avgKcal = energyDays.average().takeIf { it.isFinite() }?.let { "${it.roundToInt()} kcal" } ?: "Unknown"
        val avgProtein = proteinDays.average().takeIf { it.isFinite() }?.let { "${it.roundToInt()}g protein" } ?: "Protein unknown"

        val weights = biometrics.filter { it.weightKg != null }.sortedBy { it.dateKey }
        val latestWeight = weights.lastOrNull()?.weightKg
        val earliest28Weight = weights.firstOrNull { it.dateKey in last28 }?.weightKg
        val activeInjuries = injuries.filter { it.active }

        return buildString {
            appendLine("=== RYNPACE 4-WEEK COACH & PT REPORT ===")
            appendLine("Generated: $todayKey")
            appendLine()
            appendLine("1. TRAINING & HYBRID LOAD (28 DAYS)")
            appendLine("- Strength Sessions: ${recentWorkouts.size} | Total Volume: ${UnitFormatters.formatVolume(totalVolumeKg, weightUnit)} | PRs: $totalPrs")
            appendLine("- Cardio Sessions: ${recentCardio.size} (${recentCardio.sumOf { it.durationMinutes }} min total)")
            appendLine("- Hybrid ACWR: ${String.format(Locale.US, "%.2f", hybridLoad.acwr)} (${hybridLoad.zone.label})")
            hybridLoad.interferenceWarning?.let { appendLine("- Note: $it") }
            appendLine()
            appendLine("2. NUTRITION & ADAPTIVE EXPENDITURE")
            appendLine("- Logged Days (28d): ${recentFoodsByDay.size} | Avg Intake: $avgKcal / $avgProtein")
            appendLine("- Complete energy days: ${energyDays.size} | Complete protein days: ${proteinDays.size}")
            if (profile != null && adaptiveTdee != null) {
                appendLine("- Active Target: ${profile.calorieTarget} kcal / ${profile.proteinTargetG}g P")
                appendLine("- Empirical Adaptive TDEE: ${adaptiveTdee.estimatedTdeeKcal} kcal (${adaptiveTdee.confidenceLabel} confidence)")
            } else {
                appendLine("- Active Target: Not configured")
            }
            appendLine()
            appendLine("3. BIOMETRICS & WEIGHT TREND")
            if (latestWeight != null) {
                val deltaStr = if (earliest28Weight != null) {
                    val d = latestWeight - earliest28Weight
                    val sign = if (d >= 0) "+" else "-"
                    " (28d delta: $sign${UnitFormatters.formatWeight(abs(d), weightUnit, 1)})"
                } else ""
                appendLine("- Latest Weight: ${UnitFormatters.formatWeight(latestWeight, weightUnit, 1)}$deltaStr")
            } else {
                appendLine("- Latest Weight: Not logged")
            }
            appendLine()
            appendLine("4. ACTIVE PAIN / INJURY FLAGS")
            if (activeInjuries.isEmpty()) {
                appendLine("- None reported")
            } else {
                activeInjuries.forEach {
                    appendLine("- ${it.bodyRegion} (${it.side}): ${it.painScale}/10 ${it.painType}${if (it.notes.isNotBlank()) " — ${it.notes}" else ""}")
                }
            }
            appendLine()
            appendLine("5. MOBILITY ROM MILESTONES")
            if (romLogs.isEmpty()) {
                appendLine("- No ROM logs recorded yet")
            } else {
                romLogs.groupBy { it.jointMetric }.forEach { (metric, entries) ->
                    val latestRom = entries.first()
                    appendLine("- $metric: ${latestRom.scoreValue} ${latestRom.unit} (${latestRom.dateKey})")
                }
            }
        }.trim()
    }

    private fun daysBetween(startDateKey: String, endDateKey: String): Int =
        CoreMetricDomain.daysBetweenDateKeys(startDateKey, endDateKey)

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
}
