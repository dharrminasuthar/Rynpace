package app.rynpace.github.data

import app.rynpace.github.data.local.NutritionProfileEntity
import app.rynpace.github.data.local.WorkoutSessionWithSets
import app.rynpace.github.data.preferences.StreakPauseWindow
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt
import kotlin.random.Random

enum class MealSlot(val key: String, val label: String) {
    BREAKFAST("BREAKFAST", "Breakfast"),
    LUNCH("LUNCH", "Lunch"),
    DINNER("DINNER", "Dinner"),
    SNACKS("SNACKS", "Snacks");

    companion object {
        fun fromKey(raw: String): MealSlot =
            entries.firstOrNull { it.key.equals(raw, ignoreCase = true) } ?: SNACKS
    }
}

enum class BiologicalSex(val key: String, val label: String) {
    MALE("MALE", "Male"),
    FEMALE("FEMALE", "Female");

    companion object {
        fun fromKey(raw: String): BiologicalSex =
            entries.firstOrNull { it.key == raw } ?: MALE
    }
}

enum class ActivityLevel(val key: String, val label: String, val multiplier: Double) {
    SEDENTARY("SEDENTARY", "Sedentary (desk job)", 1.2),
    LIGHT("LIGHT", "Light (1-3 workouts/wk)", 1.375),
    MODERATE("MODERATE", "Moderate (3-5 workouts/wk)", 1.55),
    ACTIVE("ACTIVE", "Very Active (6-7 workouts/wk)", 1.725),
    ATHLETE("ATHLETE", "Athlete (2x/day training)", 1.9);

    companion object {
        fun fromKey(raw: String): ActivityLevel =
            entries.firstOrNull { it.key == raw } ?: MODERATE
    }
}

enum class FitnessGoal(val key: String, val label: String, val calorieDelta: Int) {
    CUT("CUT", "Fat Loss (-400 kcal)", -400),
    MAINTAIN("MAINTAIN", "Maintenance (0 kcal)", 0),
    BULK("BULK", "Lean Bulk (+300 kcal)", 300);

    companion object {
        fun fromKey(raw: String): FitnessGoal =
            entries.firstOrNull { it.key == raw } ?: MAINTAIN
    }
}

data class ExerciseTemplate(
    val name: String,
    val muscleGroup: String
)

data class RoutineExerciseSpec(
    val name: String,
    val muscleGroup: String,
    val targetSets: Int = 3
)

data class BuiltInRoutinePreset(
    val name: String,
    val splitTag: String,
    val exercises: List<RoutineExerciseSpec>
)

data class BarbellPlateBreakdown(
    val targetWeightKg: Double,
    val barWeightKg: Double,
    val achievableWeightKg: Double,
    val platesPerSideKg: List<Double>
)

data class MuscleRecoveryStatus(
    val muscleGroup: String,
    val recoveryPercent: Int, // 0..100
    val statusLabel: String,  // Fresh, Recovering, Fatigued
    val recentSetsCount: Int
)

data class MobilityStep(
    val name: String,
    val durationSeconds: Int,
    val cue: String
)

data class MobilityRoutine(
    val id: String,
    val title: String,
    val focusTag: String,
    val steps: List<MobilityStep>
) {
    val totalMinutes: Int
        get() = ((steps.sumOf { it.durationSeconds } + 59) / 60).coerceAtLeast(1)
}

data class CalculatedNutritionTargets(
    val bmrKcal: Int,
    val tdeeKcal: Int,
    val targetCalories: Int,
    val proteinG: Int,
    val carbsG: Int,
    val fatG: Int,
    val waterMl: Int
)

object CoreMetricDomain {

    val exerciseCatalog: List<ExerciseTemplate> = listOf(
        ExerciseTemplate("Barbell Back Squat", "Legs"),
        ExerciseTemplate("Romanian Deadlift", "Legs"),
        ExerciseTemplate("Leg Press", "Legs"),
        ExerciseTemplate("Bulgarian Split Squat", "Legs"),
        ExerciseTemplate("Barbell Bench Press", "Chest"),
        ExerciseTemplate("Incline Dumbbell Press", "Chest"),
        ExerciseTemplate("Cable Chest Fly", "Chest"),
        ExerciseTemplate("Conventional Deadlift", "Back"),
        ExerciseTemplate("Barbell Bent-Over Row", "Back"),
        ExerciseTemplate("Pull-Ups", "Back"),
        ExerciseTemplate("Lat Pulldown", "Back"),
        ExerciseTemplate("Overhead Barbell Press", "Shoulders"),
        ExerciseTemplate("Dumbbell Lateral Raise", "Shoulders"),
        ExerciseTemplate("Face Pull", "Shoulders"),
        ExerciseTemplate("Barbell Bicep Curl", "Arms"),
        ExerciseTemplate("Tricep Rope Pushdown", "Arms"),
        ExerciseTemplate("Hanging Leg Raise", "Core"),
        ExerciseTemplate("Weighted Plank", "Core")
    )

    val builtInRoutines: List<BuiltInRoutinePreset> = listOf(
        BuiltInRoutinePreset(
            name = "Push Day (Chest & Shoulders)",
            splitTag = "PPL",
            exercises = listOf(
                RoutineExerciseSpec("Barbell Bench Press", "Chest", 4),
                RoutineExerciseSpec("Incline Dumbbell Press", "Chest", 3),
                RoutineExerciseSpec("Overhead Barbell Press", "Shoulders", 3),
                RoutineExerciseSpec("Dumbbell Lateral Raise", "Shoulders", 3),
                RoutineExerciseSpec("Tricep Rope Pushdown", "Arms", 3)
            )
        ),
        BuiltInRoutinePreset(
            name = "Pull Day (Back & Biceps)",
            splitTag = "PPL",
            exercises = listOf(
                RoutineExerciseSpec("Conventional Deadlift", "Back", 3),
                RoutineExerciseSpec("Pull-Ups", "Back", 3),
                RoutineExerciseSpec("Barbell Bent-Over Row", "Back", 3),
                RoutineExerciseSpec("Face Pull", "Shoulders", 3),
                RoutineExerciseSpec("Barbell Bicep Curl", "Arms", 3)
            )
        ),
        BuiltInRoutinePreset(
            name = "Leg Day Strength",
            splitTag = "PPL",
            exercises = listOf(
                RoutineExerciseSpec("Barbell Back Squat", "Legs", 4),
                RoutineExerciseSpec("Romanian Deadlift", "Legs", 3),
                RoutineExerciseSpec("Bulgarian Split Squat", "Legs", 3),
                RoutineExerciseSpec("Hanging Leg Raise", "Core", 3)
            )
        ),
        BuiltInRoutinePreset(
            name = "Full Body 5×5 Metric",
            splitTag = "Full Body",
            exercises = listOf(
                RoutineExerciseSpec("Barbell Back Squat", "Legs", 5),
                RoutineExerciseSpec("Barbell Bench Press", "Chest", 5),
                RoutineExerciseSpec("Barbell Bent-Over Row", "Back", 5)
            )
        )
    )

    val cardioActivityTypes: List<String> = listOf(
        "Running", "Cycling", "HIIT", "Rowing", "Walking", "Swimming"
    )

    val groceryAisles: List<String> = listOf(
        "Produce", "Protein & Dairy", "Grains & Pantry", "Other"
    )

    val mobilityRoutines: List<MobilityRoutine> = listOf(
        MobilityRoutine(
            id = "upper_warmup",
            title = "Upper Body Warm-Up",
            focusTag = "Pre-Workout",
            steps = listOf(
                MobilityStep("Arm Circles & Shoulder Rolls", 45, "Slow controlled circles forward and backward to lubricate shoulder joints."),
                MobilityStep("Band Pull-Aparts / Scapular Squeezes", 45, "Keep ribs down and pinch shoulder blades together smoothly."),
                MobilityStep("Thoracic Spine Open Books", 60, "Rotate upper back slowly while keeping knees grounded."),
                MobilityStep("Wrist & Elbow Mobilizations", 45, "Gently rock over palms and fingertips to prep for pressing.")
            )
        ),
        MobilityRoutine(
            id = "lower_warmup",
            title = "Lower Body Dynamic Prep",
            focusTag = "Pre-Workout",
            steps = listOf(
                MobilityStep("90/90 Hip Switches", 60, "Keep torso tall and smoothly rotate hips from side to side."),
                MobilityStep("World's Greatest Stretch", 60, "Deep lunge with elbow to instep, then rotate chest toward ceiling."),
                MobilityStep("Ankle Knee-to-Wall Rocks", 45, "Drive knee over toes while keeping heel flat on the floor."),
                MobilityStep("Bodyweight Glute Bridges", 45, "Squeeze glutes at the top for 2 seconds each rep.")
            )
        ),
        MobilityRoutine(
            id = "post_stretch",
            title = "Full-Body Recovery Stretch",
            focusTag = "Post-Workout",
            steps = listOf(
                MobilityStep("Child's Pose & Lat Reach", 60, "Breathe deeply into your rib cage and lengthen lats."),
                MobilityStep("Pigeon Pose Hip Opener", 60, "Relax hip flexors and glutes; switch sides halfway."),
                MobilityStep("Seated Hamstring Fold", 60, "Hinge from the hips with a neutral spine."),
                MobilityStep("Doorway Chest & Anterior Delt Stretch", 45, "Open chest gently without arching your lower back."),
                MobilityStep("Box Breathing Cooldown (4-4-4-4)", 60, "Inhale 4s, hold 4s, exhale 4s, hold 4s to lower heart rate.")
            )
        )
    )

    val daysOfWeek: List<String> = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

    val goalCategories: List<String> = listOf("STRENGTH", "CONSISTENCY", "CARDIO")

    val muscleGroupsTracked: List<String> = listOf("Chest", "Back", "Legs", "Shoulders", "Arms", "Core")

    fun encodeRoutineSpec(exercises: List<RoutineExerciseSpec>): String {
        val arr = JSONArray()
        exercises.forEach { ex ->
            arr.put(
                JSONObject()
                    .put("name", ex.name.trim())
                    .put("muscleGroup", ex.muscleGroup.trim().ifBlank { "Full Body" })
                    .put("targetSets", ex.targetSets.coerceIn(1, 10))
            )
        }
        return arr.toString()
    }

    fun decodeRoutineSpec(spec: String): List<RoutineExerciseSpec> {
        val trimmed = spec.trim()
        if (trimmed.isEmpty()) return emptyList()
        if (trimmed.startsWith("[")) {
            val parsedJson = runCatching {
                val arr = JSONArray(trimmed)
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val name = obj.optString("name").trim()
                        if (name.isNotEmpty()) {
                            add(
                                RoutineExerciseSpec(
                                    name = name,
                                    muscleGroup = obj.optString("muscleGroup").trim().ifBlank { "Full Body" },
                                    targetSets = obj.optInt("targetSets", 3).coerceIn(1, 10)
                                )
                            )
                        }
                    }
                }
            }.getOrNull()
            if (parsedJson != null) return parsedJson
        }
        // Legacy pipe-delimited fallback ("ExerciseName|MuscleGroup|TargetSets;...")
        return trimmed.split(";").mapNotNull { chunk ->
            val parts = chunk.split("|")
            if (parts.isEmpty() || parts[0].isBlank()) null
            else RoutineExerciseSpec(
                name = parts[0].trim(),
                muscleGroup = parts.getOrNull(1)?.trim().orEmpty().ifBlank { "Full Body" },
                targetSets = parts.getOrNull(2)?.toIntOrNull()?.coerceIn(1, 10) ?: 3
            )
        }
    }

    /**
     * Standard metric barbell plate loader calculator (25, 20, 15, 10, 5, 2.5, 1.25 kg plates)
     */
    fun calculateBarbellPlatesKg(
        targetWeightKg: Double,
        barWeightKg: Double = 20.0
    ): BarbellPlateBreakdown {
        val safeBar = barWeightKg.coerceAtLeast(0.0)
        val safeTarget = targetWeightKg.coerceAtLeast(safeBar)
        val availablePlates = listOf(25.0, 20.0, 15.0, 10.0, 5.0, 2.5, 1.25)
        var remainingPerSide = (safeTarget - safeBar) / 2.0
        val plates = mutableListOf<Double>()

        for (plate in availablePlates) {
            while (remainingPerSide + 0.001 >= plate) {
                plates.add(plate)
                remainingPerSide -= plate
            }
        }
        val achievable = safeBar + plates.sum() * 2.0
        return BarbellPlateBreakdown(
            targetWeightKg = safeTarget,
            barWeightKg = safeBar,
            achievableWeightKg = achievable,
            platesPerSideKg = plates
        )
    }

    /**
     * Computes muscle group recovery % based on workout history over the last 72 hours.
     */
    fun computeMuscleRecovery(
        sessions: List<WorkoutSessionWithSets>,
        nowMs: Long = System.currentTimeMillis()
    ): List<MuscleRecoveryStatus> {
        val window72hMs = 72L * 3_600_000L
        return muscleGroupsTracked.map { group ->
            var fatiguePoints = 0.0
            var setsInWindow = 0
            sessions.forEach { item ->
                val ageMs = (nowMs - item.session.startedAtEpochMs).coerceAtLeast(0L)
                if (ageMs <= window72hMs) {
                    val matchingSets = item.sets.count {
                        it.completed &&
                            !it.setType.equals("WARMUP", ignoreCase = true) &&
                            it.muscleGroup.equals(group, ignoreCase = true)
                    }
                    if (matchingSets > 0) {
                        setsInWindow += matchingSets
                        val hoursAgo = ageMs / 3_600_000.0
                        val recencyWeight = ((72.0 - hoursAgo) / 72.0).coerceIn(0.0, 1.0)
                        fatiguePoints += matchingSets * 9.0 * recencyWeight
                    }
                }
            }
            val recoveryPct = (100.0 - fatiguePoints).roundToInt().coerceIn(15, 100)
            val label = when {
                recoveryPct >= 80 -> "Fresh"
                recoveryPct >= 50 -> "Recovering"
                else -> "Fatigued"
            }
            MuscleRecoveryStatus(
                muscleGroup = group,
                recoveryPercent = recoveryPct,
                statusLabel = label,
                recentSetsCount = setsInWindow
            )
        }
    }

    fun estimateCardioCalories(
        activityType: String,
        durationMinutes: Int,
        distanceKm: Double = 0.0,
        bodyWeightKg: Double = 74.0
    ): Int {
        val modality = UnifiedFitnessIntelligence.normalizeCardioModality(activityType)
        val met = when (modality) {
            CardioModality.RUNNING -> 9.8
            CardioModality.HIIT -> 9.5
            CardioModality.SWIMMING -> 8.3
            CardioModality.CYCLING -> 7.5
            CardioModality.ROWING -> 7.8
            CardioModality.WALKING -> 3.8
            CardioModality.OTHER -> 6.5
        }
        val durationBurn = (met * 3.5 * bodyWeightKg / 200.0) * durationMinutes.coerceAtLeast(1)
        val distanceBonus = if (distanceKm > 0.0 && modality == CardioModality.RUNNING) {
            distanceKm * bodyWeightKg * 0.95
        } else 0.0
        val blended = if (distanceBonus > 0.0) (durationBurn + distanceBonus) / 2.0 else durationBurn
        return blended.roundToInt().coerceIn(15, 2500)
    }

    fun computeReadinessScore(
        sleepQuality: Int,
        energyLevel: Int,
        sorenessLevel: Int,
        stressLevel: Int
    ): Int {
        val s = sleepQuality.coerceIn(1, 5)
        val e = energyLevel.coerceIn(1, 5)
        val invSoreness = (6 - sorenessLevel.coerceIn(1, 5))
        val invStress = (6 - stressLevel.coerceIn(1, 5))
        // Weighted out of 100: Sleep 35%, Energy 30%, Freshness 20%, Calmness 15%
        val raw = (s / 5.0) * 35.0 + (e / 5.0) * 30.0 + (invSoreness / 5.0) * 20.0 + (invStress / 5.0) * 15.0
        return raw.roundToInt().coerceIn(10, 100)
    }

    fun classifyGroceryAisle(ingredient: String): String {
        val lower = ingredient.lowercase(Locale.US)
        val produceKeys = listOf("spinach", "broccoli", "apple", "banana", "berry", "berries", "avocado", "tomato", "onion", "garlic", "pepper", "lettuce", "salad", "potato", "carrot", "lemon", "lime", "cucumber", "kale", "fruit", "veg")
        val proteinKeys = listOf("chicken", "beef", "steak", "salmon", "tuna", "fish", "egg", "yogurt", "milk", "cheese", "whey", "tofu", "turkey", "pork", "shrimp", "cottage", "protein", "skyr")
        val grainKeys = listOf("oat", "rice", "bread", "pasta", "quinoa", "flour", "bean", "lentil", "chickpea", "almond", "peanut", "butter", "oil", "honey", "tortilla", "cereal", "wrap", "granola")
        return when {
            produceKeys.any { lower.contains(it) } -> "Produce"
            proteinKeys.any { lower.contains(it) } -> "Protein & Dairy"
            grainKeys.any { lower.contains(it) } -> "Grains & Pantry"
            else -> "Other"
        }
    }

    /**
     * Metric Mifflin-St Jeor BMR & TDEE calculation (kg, cm, years)
     */
    fun calculateTargets(
        weightKg: Double,
        heightCm: Double,
        ageYears: Int,
        sex: BiologicalSex,
        activity: ActivityLevel,
        goal: FitnessGoal,
        proteinPct: Int = 30,
        carbsPct: Int = 45,
        fatPct: Int = 25
    ): CalculatedNutritionTargets {
        val safeWeight = weightKg.coerceIn(30.0, 250.0)
        val safeHeight = heightCm.coerceIn(120.0, 240.0)
        val safeAge = ageYears.coerceIn(14, 100)

        val sexOffset = if (sex == BiologicalSex.MALE) 5.0 else -161.0
        val bmr = (10.0 * safeWeight + 6.25 * safeHeight - 5.0 * safeAge + sexOffset).roundToInt()
        val tdee = (bmr * activity.multiplier).roundToInt()
        val targetKcal = (tdee + goal.calorieDelta).coerceAtLeast(1200)

        val totalPct = (proteinPct + carbsPct + fatPct).coerceAtLeast(1)
        val normP = proteinPct.toDouble() / totalPct
        val normC = carbsPct.toDouble() / totalPct
        val normF = fatPct.toDouble() / totalPct

        val proteinG = ((targetKcal * normP) / 4.0).roundToInt()
        val carbsG = ((targetKcal * normC) / 4.0).roundToInt()
        val fatG = ((targetKcal * normF) / 9.0).roundToInt()

        val activityWaterBonus = when (activity) {
            ActivityLevel.SEDENTARY -> 0
            ActivityLevel.LIGHT -> 250
            ActivityLevel.MODERATE -> 450
            ActivityLevel.ACTIVE -> 650
            ActivityLevel.ATHLETE -> 900
        }
        val waterMl = (((safeWeight * 35.0) + activityWaterBonus) / 100.0).roundToInt() * 100

        return CalculatedNutritionTargets(
            bmrKcal = bmr,
            tdeeKcal = tdee,
            targetCalories = targetKcal,
            proteinG = proteinG,
            carbsG = carbsG,
            fatG = fatG,
            waterMl = waterMl.coerceIn(1500, 6000)
        )
    }

    fun toProfileEntity(
        weightKg: Double,
        heightCm: Double,
        ageYears: Int,
        sex: BiologicalSex,
        activity: ActivityLevel,
        goal: FitnessGoal,
        targets: CalculatedNutritionTargets
    ): NutritionProfileEntity = NutritionProfileEntity(
        id = 1,
        heightCm = heightCm,
        weightKg = weightKg,
        ageYears = ageYears,
        sex = sex.key,
        activityLevel = activity.key,
        goalType = goal.key,
        calorieTarget = targets.targetCalories,
        proteinTargetG = targets.proteinG,
        carbsTargetG = targets.carbsG,
        fatTargetG = targets.fatG,
        waterTargetMl = targets.waterMl
    )

    fun estimateOneRepMaxKg(weightKg: Double, reps: Int): Double {
        if (weightKg <= 0.0 || reps <= 0) return 0.0
        if (reps == 1) return weightKg
        return weightKg * (1.0 + reps / 30.0)
    }

    // Immutable thread-safe formatters paired with live system timezone resolution (#163)
    private val isoDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US)
    private val displayDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.US)
    private val shortDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", Locale.US)
    private val timeHmFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
    private val timeHmsFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.US)
    private val dayShortFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE", Locale.US)
    private val dayNumFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("d", Locale.US)

    private fun currentZoneId(): ZoneId = TimeZone.getDefault().toZoneId()

    fun formatDateKey(date: Date): String =
        Instant.ofEpochMilli(date.time).atZone(currentZoneId()).toLocalDate().format(isoDateFormatter)

    fun formatDayShort(date: Date): String =
        Instant.ofEpochMilli(date.time).atZone(currentZoneId()).format(dayShortFormatter)

    fun formatDayNumber(date: Date): String =
        Instant.ofEpochMilli(date.time).atZone(currentZoneId()).format(dayNumFormatter)

    fun formatTimeHms(epochMs: Long): String =
        Instant.ofEpochMilli(epochMs).atZone(currentZoneId()).format(timeHmsFormatter)

    fun todayDateKey(): String = LocalDate.now(currentZoneId()).format(isoDateFormatter)

    fun shiftDateKey(dateKey: String, deltaDays: Int): String {
        val base = runCatching { LocalDate.parse(dateKey.trim(), isoDateFormatter) }
            .getOrElse { LocalDate.now(currentZoneId()) }
        return base.plusDays(deltaDays.toLong()).format(isoDateFormatter)
    }

    /**
     * Parses a YYYY-MM-DD dateKey into midday local epoch ms (12:00:00) in the current
     * timezone so timestamps reflect the actual calendar day and are resilient to DST transitions.
     */
    fun dateKeyToMiddayEpochMs(dateKey: String): Long {
        val parsed = runCatching { LocalDate.parse(dateKey.trim(), isoDateFormatter) }.getOrNull()
        return parsed?.atTime(12, 0)?.atZone(currentZoneId())?.toInstant()?.toEpochMilli()
            ?: System.currentTimeMillis()
    }

    /**
     * Converts a YYYY-MM-DD dateKey to a UTC integer epoch-day index (100% DST-safe).
     */
    fun dateKeyToEpochDay(dateKey: String): Long? =
        runCatching { LocalDate.parse(dateKey.trim(), isoDateFormatter).toEpochDay() }.getOrNull()

    /**
     * Computes DST-safe calendar day difference (endDateKey - startDateKey).
     */
    fun daysBetweenDateKeys(startDateKey: String, endDateKey: String): Int {
        val startDay = dateKeyToEpochDay(startDateKey) ?: return 0
        val endDay = dateKeyToEpochDay(endDateKey) ?: return 0
        return (endDay - startDay).toInt()
    }

    /**
     * Computes a consecutive daily streak ending at [anchorDateKey] (or yesterday).
     * When Recovery/Travel Pause is active ([pauseUntilDateKey] >= [anchorDateKey]),
     * preserves the most recent streak logged before the pause began.
     */
    fun computeConsecutiveStreak(
        loggedDates: Set<String>,
        anchorDateKey: String = todayDateKey(),
        pauseUntilDateKey: String = "",
        pauseWindows: List<StreakPauseWindow> = emptyList()
    ): Int {
        if (loggedDates.isEmpty()) return 0
        val earliestLogged = loggedDates.minOrNull() ?: return 0
        if (earliestLogged > anchorDateKey) return 0

        val normalizedWindows = pauseWindows.mapNotNull { it.normalized() }.toMutableList()
        val isActivePauseOnAnchor = pauseUntilDateKey.isNotBlank() && anchorDateKey <= pauseUntilDateKey

        fun computeWithWindows(windows: List<StreakPauseWindow>): Int {
            fun isPausedDay(dateKey: String): Boolean =
                windows.any { it.containsDate(dateKey) }

            var cursor = if (anchorDateKey in loggedDates) {
                anchorDateKey
            } else {
                // Standard grace period: today isn't logged yet, so check yesterday (or skip through
                // contiguous approved paused days leading up to yesterday).
                shiftDateKey(anchorDateKey, -1)
            }

            var streak = 0
            var guardSteps = 0
            while (cursor >= earliestLogged && guardSteps < 4000) {
                guardSteps++
                when {
                    cursor in loggedDates -> {
                        streak++
                        cursor = shiftDateKey(cursor, -1)
                    }
                    isPausedDay(cursor) -> {
                        // Approved planned pause bridges consecutive logged days without awarding unearned completions.
                        cursor = shiftDateKey(cursor, -1)
                    }
                    else -> break
                }
            }
            return streak
        }

        val strictStreak = computeWithWindows(normalizedWindows)
        if (strictStreak > 0 || !isActivePauseOnAnchor) {
            return strictStreak
        }

        // If an active Recovery Pause is currently protecting today (anchorDateKey <= pauseUntilDateKey)
        // and the user activated it after a brief illness/travel gap (<= 30 days) with no prior expired
        // pause window broken in between, protect their prior earned streak while paused.
        val latestPriorLog = loggedDates
            .filter { it <= anchorDateKey && daysBetweenDateKeys(it, anchorDateKey) in 0..30 }
            .maxOrNull() ?: return 0
        val hasExpiredPauseSinceLog = normalizedWindows.any {
            it.endDateKey < anchorDateKey && it.endDateKey > latestPriorLog
        }
        if (hasExpiredPauseSinceLog) return 0

        val bridgedStart = shiftDateKey(latestPriorLog, 1)
        if (bridgedStart <= pauseUntilDateKey) {
            normalizedWindows.add(StreakPauseWindow(bridgedStart, pauseUntilDateKey))
        }
        return computeWithWindows(normalizedWindows)
    }

    fun formatDisplayDate(dateKey: String): String {
        val today = todayDateKey()
        if (dateKey == today) return "Today"
        if (dateKey == shiftDateKey(today, -1)) return "Yesterday"
        if (dateKey == shiftDateKey(today, 1)) return "Tomorrow"
        val parsed = runCatching { LocalDate.parse(dateKey.trim(), isoDateFormatter) }.getOrNull() ?: return dateKey
        return parsed.format(displayDateFormatter)
    }

    fun shortDateLabel(dateKey: String): String {
        val parsed = runCatching { LocalDate.parse(dateKey.trim(), isoDateFormatter) }.getOrNull() ?: return dateKey
        return parsed.format(shortDateFormatter)
    }

    fun currentTimeLabel(): String =
        Instant.now().atZone(currentZoneId()).format(timeHmFormatter)

    fun generateInviteCode(): String {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return (1..6).map { alphabet[Random.nextInt(alphabet.length)] }.joinToString("")
    }
}
