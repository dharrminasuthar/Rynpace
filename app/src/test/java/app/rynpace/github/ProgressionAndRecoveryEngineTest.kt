package app.rynpace.github

import app.rynpace.github.data.local.WorkoutSessionEntity
import app.rynpace.github.data.local.WorkoutSessionWithSets
import app.rynpace.github.data.local.WorkoutSetEntity
import app.rynpace.github.data.preferences.WeightUnit
import app.rynpace.github.data.workout.MuscleRecoveryEngine
import app.rynpace.github.data.workout.ProgressionEngine
import app.rynpace.github.data.workout.ProgressionRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressionAndRecoveryEngineTest {

    @Test
    fun ensemble1Rm_returnsOrderedSpreadAndRepMaxTable() {
        val res = ProgressionEngine.estimateEnsemble1Rm(weightKg = 100.0, reps = 5)
        assertTrue(res.estimated1RmKg in 112.0..118.0)
        assertTrue(res.lowKg <= res.estimated1RmKg)
        assertTrue(res.highKg >= res.estimated1RmKg)
        assertEquals(8, res.formulaBreakdownKg.size)
        assertTrue(res.repMaxTableKg.isNotEmpty())
    }

    @Test
    fun barbellPlates_calculatesExactStandardKgPlates() {
        val plates = ProgressionEngine.calculatePlates(100.0, WeightUnit.KG, barWeightKg = 20.0)
        assertTrue(plates.isExact)
        // 40 kg per side => 25 + 15
        assertEquals(listOf(25.0, 15.0), plates.perSidePlates)
        assertTrue(plates.formatPerSide().contains("25"))
    }

    @Test
    fun allNineProgressionRules_produceAuditableRecommendations() {
        ProgressionRule.entries.forEach { rule ->
            val rec = ProgressionEngine.recommendNext(
                rule = rule,
                lastWeightKg = 80.0,
                lastReps = 10,
                lastSets = 3,
                repLow = 8,
                repHigh = 10,
                lastRestSeconds = 90,
                allSetsHitTarget = true,
                unit = WeightUnit.KG,
                historicalBest1RmKg = 105.0
            )
            assertTrue("Missing reason for $rule", rec.plainEnglishReason.isNotBlank())
            assertTrue("Invalid sets for $rule", rec.nextSets >= 1)
            assertTrue("Invalid reps for $rule", rec.nextReps >= 1)
        }
    }

    @Test
    fun powerliftingAndBodyCompCalculators_produceSensibleScores() {
        val pl = ProgressionEngine.calculatePowerliftingScores(totalKg = 500.0, bodyWeightKg = 83.0, isFemale = false)
        assertTrue(pl.dots in 320.0..360.0)
        assertTrue(pl.wilks in 320.0..360.0)
        assertTrue(pl.ipfGl in 65.0..85.0)

        val comp = ProgressionEngine.calculateBodyComp(
            weightKg = 80.0,
            heightCm = 180.0,
            isFemale = false,
            neckCm = 39.0,
            waistCm = 82.0
        )
        assertNotNull(comp.navyBodyFatPct)
        assertTrue(comp.normalizedFfmi in 18.0..24.0)

        val pace = ProgressionEngine.calculateRunningPace(5.0, 25 * 60)
        assertEquals("5:00", pace.paceMinPerKm)
    }

    @Test
    fun muscleRecoveryEngine_computesFatigueAndVolumeZones() {
        val now = 1_750_000_000_000L
        val session = WorkoutSessionWithSets(
            session = WorkoutSessionEntity(
                id = 1L,
                title = "Push Day",
                dateKey = "2026-12-28",
                startedAtEpochMs = now - 6L * 3_600_000L, // 6 hours ago
                durationMinutes = 55
            ),
            sets = (1..8).map { idx ->
                WorkoutSetEntity(
                    id = idx.toLong(),
                    sessionId = 1L,
                    exerciseName = "Barbell Bench Press",
                    muscleGroup = "Chest",
                    setOrder = idx,
                    weightKg = 80.0,
                    reps = 8,
                    completed = true
                )
            }
        )

        val results = MuscleRecoveryEngine.analyze(listOf(session), nowEpochMs = now)
        val chest = results.first { it.muscle == "Chest" }
        val quads = results.first { it.muscle == "Quads" }

        assertEquals(8, chest.weeklyHardSets)
        assertEquals("Optimal (MEV-MRV)", chest.volumeZone)
        assertTrue("Chest trained 6h ago should show fatigue", chest.recoveryPercent < 70)
        assertTrue("Chest should have positive hours to full recovery", chest.hoursToFullRecovery > 0)
        assertEquals(100, quads.recoveryPercent)
    }
}
