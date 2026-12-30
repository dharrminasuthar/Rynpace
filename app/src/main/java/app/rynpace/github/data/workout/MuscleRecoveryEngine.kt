package app.rynpace.github.data.workout

import app.rynpace.github.data.local.WorkoutSessionWithSets
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

enum class MuscleAnalyticsMode(val label: String) {
    VOLUME_SETS("Sets (MEV/MRV)"),
    FATIGUE_RECOVERY("Recovery %"),
    RETAINED_STRENGTH("Strength Decay")
}

data class MuscleGroupAnalytics(
    val muscle: String,
    val weeklyHardSets: Int,
    val mevSets: Int,
    val mrvSets: Int,
    val volumeZone: String,
    val recoveryPercent: Int,
    val hoursToFullRecovery: Int,
    val recoveryStatus: String,
    val daysSinceTrained: Int?,
    val retainedStrengthPercent: Int,
    val plainEnglishAdvice: String
)

/**
 * 3-Mode Muscle Analytics Engine inspired by OpenGym:
 * 1) Weekly hard sets vs evidence-based MEV / MRV landmarks
 * 2) Exponential fatigue recovery % + hours-to-ready ETA by muscle size half-life
 * 3) Retained strength decay after 14+ days untrained
 */
object MuscleRecoveryEngine {

    private data class MuscleProfile(
        val name: String,
        val mev: Int,
        val mrv: Int,
        val halfLifeHours: Double,
        val keywords: List<String>
    )

    private val PROFILES = listOf(
        MuscleProfile("Chest", 8, 20, 32.0, listOf("chest", "pec", "bench", "fly", "push-up", "pushup", "dip")),
        MuscleProfile("Back", 10, 22, 42.0, listOf("back", "lat", "row", "pull-up", "pullup", "chin", "pulldown", "deadlift")),
        MuscleProfile("Quads", 8, 20, 48.0, listOf("quad", "squat", "lunge", "leg press", "leg extension", "split squat")),
        MuscleProfile("Hamstrings", 6, 16, 46.0, listOf("hamstring", "rdl", "romanian", "leg curl", "hip hinge", "deadlift")),
        MuscleProfile("Glutes", 6, 18, 44.0, listOf("glute", "hip thrust", "bridge", "squat", "lunge", "rdl")),
        MuscleProfile("Shoulders", 8, 20, 30.0, listOf("shoulder", "delt", "overhead", "ohp", "lateral raise", "arnold", "face pull")),
        MuscleProfile("Biceps", 6, 18, 24.0, listOf("bicep", "curl", "chin-up", "hammer")),
        MuscleProfile("Triceps", 6, 18, 24.0, listOf("tricep", "pushdown", "skull", "extension", "dip", "close-grip")),
        MuscleProfile("Calves", 6, 16, 24.0, listOf("calf", "calves", "raise")),
        MuscleProfile("Core", 6, 18, 24.0, listOf("core", "ab", "plank", "crunch", "leg raise", "pallof", "dead bug"))
    )

    fun analyze(
        sessions: List<WorkoutSessionWithSets>,
        nowEpochMs: Long = System.currentTimeMillis()
    ): List<MuscleGroupAnalytics> {
        val sevenDaysMs = 7L * 24L * 3600L * 1000L
        val fourteenDaysMs = 14L * 24L * 3600L * 1000L

        return PROFILES.map { profile ->
            var weeklySets = 0
            var fatigueLoad = 0.0
            var latestTrainedMs: Long? = null

            sessions.forEach { sws ->
                val sessionTime = sws.session.startedAtEpochMs
                if (sessionTime > nowEpochMs + 3600_000L) return@forEach
                val ageMs = (nowEpochMs - sessionTime).coerceAtLeast(0L)
                val ageHours = ageMs / 3_600_000.0

                val matchingSets = sws.sets.count { set ->
                    val isWarmup = set.setType.equals("WARMUP", ignoreCase = true)
                    !isWarmup && matchesMuscle(set.muscleGroup, set.exerciseName, profile.keywords)
                }
                if (matchingSets > 0) {
                    val prev = latestTrainedMs
                    if (prev == null || sessionTime > prev) {
                        latestTrainedMs = sessionTime
                    }
                    if (ageMs <= sevenDaysMs) {
                        weeklySets += matchingSets
                    }
                    if (ageMs <= fourteenDaysMs) {
                        // Each working set contributes ~9% acute fatigue that decays with the muscle's half-life
                        val acute = (matchingSets * 9.5).coerceAtMost(95.0)
                        val decayed = acute * exp(-ln(2.0) * (ageHours / profile.halfLifeHours))
                        fatigueLoad += decayed
                    }
                }
            }

            val clampedFatigue = fatigueLoad.coerceIn(0.0, 98.0)
            val recoveryPct = (100.0 - clampedFatigue).roundToInt().coerceIn(5, 100)

            // Estimate hours until fatigue drops below 8% (~92% recovered = Fresh)
            val hoursToFresh = if (clampedFatigue <= 8.0) {
                0
            } else {
                val hrs = profile.halfLifeHours * (ln(clampedFatigue / 8.0) / ln(2.0))
                hrs.roundToInt().coerceIn(1, 96)
            }

            val recoveryStatus = when {
                recoveryPct >= 88 -> "Fresh"
                recoveryPct >= 65 -> "Recovering"
                else -> "Fatigued"
            }

            val volumeZone = when {
                weeklySets == 0 -> "Untrained"
                weeklySets < profile.mev -> "Below MEV"
                weeklySets <= profile.mrv -> "Optimal (MEV-MRV)"
                else -> "Above MRV"
            }

            val daysSince = latestTrainedMs?.let { ((nowEpochMs - it).coerceAtLeast(0L) / 86_400_000L).toInt() }
            val retainedPct = when {
                daysSince == null -> 85
                daysSince <= 14 -> 100
                else -> {
                    // Evidence-based gentle strength detraining: ~0.6% per day past 14 days, floor 70%
                    val extraDays = daysSince - 14
                    (100.0 - extraDays * 0.65).roundToInt().coerceIn(70, 100)
                }
            }

            val advice = when {
                recoveryPct < 65 -> "Still fatigued (~${hoursToFresh}h to fresh). Give ${profile.name} another day before heavy sets."
                daysSince != null && daysSince >= 18 -> "${daysSince}d since last ${profile.name} session — ease back at ~85% working load."
                weeklySets < profile.mev -> "Add ${profile.mev - weeklySets} more hard sets this week to hit ${profile.name} growth threshold."
                weeklySets > profile.mrv -> "High weekly volume ($weeklySets sets). Consider tapering or deloading ${profile.name}."
                else -> "${profile.name} is primed ($recoveryPct% recovered) and inside optimal weekly volume."
            }

            MuscleGroupAnalytics(
                muscle = profile.name,
                weeklyHardSets = weeklySets,
                mevSets = profile.mev,
                mrvSets = profile.mrv,
                volumeZone = volumeZone,
                recoveryPercent = recoveryPct,
                hoursToFullRecovery = hoursToFresh,
                recoveryStatus = recoveryStatus,
                daysSinceTrained = daysSince,
                retainedStrengthPercent = retainedPct,
                plainEnglishAdvice = advice
            )
        }
    }

    private fun matchesMuscle(muscleGroup: String, exerciseName: String, keywords: List<String>): Boolean {
        val combined = "$muscleGroup $exerciseName".lowercase()
        return keywords.any { combined.contains(it) }
    }
}
