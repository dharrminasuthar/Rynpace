package app.rynpace.github

import app.rynpace.github.data.local.WorkoutSessionEntity
import org.junit.Assert.*
import org.junit.Test

import app.rynpace.github.ui.workout.DeviceSession
import app.rynpace.github.ui.workout.EnergyChoice
import app.rynpace.github.ui.workout.overlapReviews

/** Synthetic records exercise the same local comparison as Train → History. */
class WearableOverlapRehearsalTest {
    @Test fun previewAcrossMidnightAndRepeatedPagesKeepsManualEstimateUntilDecision() {
        val start = java.time.Instant.parse("2026-01-01T23:45:00Z").toEpochMilli()
        val session = WorkoutSessionEntity(9, "Rows", "2026-01-01", start, 30, estimatedCaloriesBurned = 180)
        val watch = DeviceSession("companion", "1", start + 60_000, start + 1_680_000, 165)
        val next = DeviceSession("other", "1", start + 1_800_000, start + 2_100_000, null)
        val manual = listOf(session)
        val plan = overlapReviews(manual, listOf(watch, watch, next))
        assertEquals(listOf(watch, next), plan.map { it.entry })
        assertEquals(listOf(session), plan.first().matches)
        assertTrue(plan.last().matches.isEmpty())
        assertEquals(plan, overlapReviews(manual, listOf(watch, next)))
        assertEquals(180, plan.first().preview(EnergyChoice.KEEP_LOCAL))
        assertEquals(165, plan.first().preview(EnergyChoice.DEVICE))
        assertNull(plan.last().entry.kcal)
    }
}
