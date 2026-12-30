package app.rynpace.github

import app.rynpace.github.data.MealSlot
import app.rynpace.github.data.local.BiometricLogEntity
import app.rynpace.github.data.local.FoodLogEntity
import app.rynpace.github.data.local.ReadinessLogEntity
import app.rynpace.github.data.nutrition.FoodQualityAndMicrosEngine
import app.rynpace.github.data.wellness.VitalTrendTone
import app.rynpace.github.data.wellness.VitalsAndHealthInsightsEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VitalsAndFoodQualityEngineTest {

    @Test
    fun vitalsEngine_flagsElevatedStrainWhenRhrSpikesAndSleepDrops() {
        val biometrics = listOf(
            BiometricLogEntity(dateKey = "2026-12-29", restingHrBpm = 64, sleepHours = 5.2),
            BiometricLogEntity(dateKey = "2026-12-28", restingHrBpm = 56, sleepHours = 7.6),
            BiometricLogEntity(dateKey = "2026-12-27", restingHrBpm = 55, sleepHours = 7.8),
            BiometricLogEntity(dateKey = "2026-12-26", restingHrBpm = 57, sleepHours = 7.5)
        )
        val readinessLogs = listOf(
            ReadinessLogEntity(
                dateKey = "2026-12-29",
                sleepQuality = 2,
                energyLevel = 2,
                sorenessLevel = 4,
                stressLevel = 4,
                readinessScore = 45
            )
        )

        val summary = VitalsAndHealthInsightsEngine.computeVitalsSummary(
            biometrics = biometrics,
            readinessLogs = readinessLogs,
            todaySteps = 9500,
            workoutsTodayCount = 1
        )
        assertEquals(VitalTrendTone.STRAIN, summary.symptomRadar.tone)
        assertEquals("Elevated Strain", summary.symptomRadar.level)
        assertTrue(summary.dailyStrainScore in 10.0..20.0)
        assertTrue((summary.rhrDeltaBpm ?: 0) >= 6)
    }

    @Test
    fun foodQualityEngine_capsUltraProcessedFoodsAndComputesElectrolyteRatios() {
        val ultraProcessedScore = FoodQualityAndMicrosEngine.scorePackagedOrWholeFood(
            nutriScoreGrade = "B",
            novaGroup = 4,
            additivesCount = 5
        )
        assertTrue("NOVA 4 with 5 additives must be capped <= 55", ultraProcessedScore <= 55)

        val logs = listOf(
            FoodLogEntity(
                id = 1L,
                dateKey = "2026-12-29",
                mealSlot = MealSlot.LUNCH.name,
                name = "Salmon, Spinach & Sweet Potato",
                servingGrams = 350.0,
                calories = 520.0,
                proteinG = 38.0,
                carbsG = 42.0,
                fatG = 18.0,
                fiberG = 11.0,
                potassiumMg = 1600.0,
                sodiumMg = 600.0,
                calciumMg = 400.0,
                magnesiumMg = 190.0,
                ironMg = 6.0,
                healthScore = 92
            )
        )
        val report = FoodQualityAndMicrosEngine.analyzeDailyDietQuality(logs)
        assertTrue(report.score >= 85)
        assertEquals("Excellent", report.ratingLabel)
        assertEquals(2, report.ratios.size)
        assertTrue(report.ratios.all { it.isBalanced })
    }
}
