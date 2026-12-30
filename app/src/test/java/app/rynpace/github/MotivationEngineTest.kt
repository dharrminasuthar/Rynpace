package app.rynpace.github

import app.rynpace.github.ui.progress.MotivationEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class MotivationEngineTest {

    @Test
    fun forgivingWeeklyStreak_countsConsecutiveWeeksAndEarnsFreezes() {
        val today = LocalDate.of(2026, 12, 29) // Tuesday
        val activeDates = buildSet {
            // Current week: 3 active days
            add(today.toString())
            add(today.minusDays(1).toString())
            add(today.plusDays(1).toString())
            // Previous 3 weeks: 3 active days each (rest days skipped!)
            for (w in 1..3) {
                val base = today.minusWeeks(w.toLong())
                add(base.toString())
                add(base.minusDays(1).toString())
                add(base.plusDays(1).toString())
            }
        }
        val streak = MotivationEngine.computeForgivingWeeklyStreak(activeDates, today = today, weeklyGoalDays = 3)
        assertEquals(4, streak.currentWeeks)
        assertEquals(2, streak.freezesAvailable)
    }

    @Test
    fun relatableTonnageComparison_scalesAcrossRealWorldLandmarks() {
        assertTrue(MotivationEngine.relatableTonnageComparison(150_000.0).contains("blue whale"))
        assertTrue(MotivationEngine.relatableTonnageComparison(45_000.0).contains("Boeing 737"))
        assertTrue(MotivationEngine.relatableTonnageComparison(12_000.0).contains("elephant"))
        assertTrue(MotivationEngine.relatableTonnageComparison(2_000.0).contains("compact car"))
    }
}
