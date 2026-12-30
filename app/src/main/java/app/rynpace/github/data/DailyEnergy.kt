package app.rynpace.github.data

import kotlin.math.roundToInt

/** Reproduces the existing strength estimate for saved, edited and imported workouts.
 * This is an app heuristic, not a measured energy expenditure. Stored values stay intact.
 * Examples in minutes, kg lifted, kcal: (1,0,25), (30,2000,225), (60,5000,465), (300,0,1800).
 * For context, the 2024 Adult Compendium of Physical Activities lists different METs by
 * resistance training intensity. This log does not capture continuous effort or rest intensity.
 * https://pacompendium.com/conditioning-exercise/
 */
object DailyEnergy {
    fun strengthKcal(minutes: Int, volumeKg: Double): Int {
        val volume = volumeKg.takeIf { it.isFinite() && it > 0 } ?: 0.0
        return (minutes.coerceAtLeast(1) * 6.5 + volume * 0.015).roundToInt().coerceIn(25, 1800)
    }

    // Cap only the energy estimate for unusually large sensor totals. Preserve the raw record.
    fun stepKcal(steps: Int?): Int = ((steps ?: 0).coerceIn(0, 100_000) * 0.04).roundToInt()

    fun activityKcal(strength: Int, cardio: Int, steps: Int?): Int {
        val sessions = strength.coerceAtLeast(0).toLong() + cardio.coerceAtLeast(0)
        // Daily step totals have no time intervals. Do not stack them with session energy.
        return if (sessions == 0L) stepKcal(steps) else sessions.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }

    fun budget(baseKcal: Int?, extraKcal: Int, activityKcal: Int, consumedKcal: Int): Budget? {
        if (baseKcal == null || baseKcal <= 0) return null
        val goal = (baseKcal.toLong() + extraKcal).coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
        val total = (goal.toLong() + activityKcal.coerceAtLeast(0)).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        return Budget(goal, total, total - consumedKcal.coerceAtLeast(0))
    }

    data class Budget(val goal: Int, val total: Int, val remaining: Int)
}
