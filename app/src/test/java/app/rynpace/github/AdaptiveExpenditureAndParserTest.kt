package app.rynpace.github

import app.rynpace.github.data.MealSlot
import app.rynpace.github.data.local.FoodLogEntity
import app.rynpace.github.data.local.WorkoutSessionEntity
import app.rynpace.github.data.local.WorkoutSessionWithSets
import app.rynpace.github.data.local.WorkoutSetEntity
import app.rynpace.github.data.nutrition.AdaptiveExpenditureEngine
import app.rynpace.github.data.nutrition.MealTextParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveExpenditureAndParserTest {

    @Test
    fun mealTextParser_parsesMultiItemNaturalSentenceOffline() {
        val items = MealTextParser.parseMealDescription("2 eggs, a banana and 200g greek yogurt")
        assertEquals(3, items.size)
        assertEquals("egg", items[0].matchedFood.id)
        assertEquals(100.0, items[0].servingGrams, 0.5)
        assertEquals("banana", items[1].matchedFood.id)
        assertEquals("greek_yogurt", items[2].matchedFood.id)
        assertEquals(200.0, items[2].servingGrams, 0.5)
        assertTrue(items.sumOf { it.proteinG } > 30.0)
    }

    @Test
    fun whatFitsNow_sortsHighProteinDensityInsideBudget() {
        val picks = MealTextParser.whatFitsNow(remainingKcal = 220, remainingProteinG = 28, limit = 4)
        assertTrue(picks.isNotEmpty())
        picks.forEach { (food, grams) ->
            val kcal = food.kcalPer100g * (grams / 100.0)
            assertTrue("Should fit inside 220 kcal: ${food.name} ($kcal)", kcal <= 220.5)
        }
    }

    @Test
    fun strengthOnThisDiet_flagsSteepDeficitStrengthDrop() {
        val now = 1_750_000_000_000L
        val older = WorkoutSessionWithSets(
            session = WorkoutSessionEntity(1L, "Upper", "2026-12-08", now - 20L * 86_400_000L, 50),
            sets = listOf(WorkoutSetEntity(1L, 1L, "Bench Press", "Chest", 1, 100.0, 5, true))
        )
        val recent = WorkoutSessionWithSets(
            session = WorkoutSessionEntity(2L, "Upper", "2026-12-26", now - 2L * 86_400_000L, 50),
            sets = listOf(WorkoutSetEntity(2L, 2L, "Bench Press", "Chest", 1, 90.0, 5, true))
        )

        val report = AdaptiveExpenditureEngine.correlateStrengthOnDiet(
            sessions = listOf(older, recent),
            avgDailyIntakeKcal = 1800,
            estimatedTdeeKcal = 2500,
            nowEpochMs = now
        )
        assertEquals("Deficit Too Steep", report.statusBadge)
        assertEquals(150, report.recommendedKcalAdjustment)
    }

    @Test
    fun elementalMineralAndProteinFeedings_computeAccurately() {
        val (elemMg, _) = AdaptiveExpenditureEngine.elementalMineralMg("Magnesium Glycinate", 400.0)
        assertTrue(elemMg in 55.0..58.0)

        val logs = listOf(
            FoodLogEntity(id = 1L, dateKey = "2026-12-28", mealSlot = MealSlot.BREAKFAST.name, name = "Greek Yogurt", servingGrams = 200.0, calories = 120.0, proteinG = 30.0, carbsG = 8.0, fatG = 1.0),
            FoodLogEntity(id = 2L, dateKey = "2026-12-28", mealSlot = MealSlot.LUNCH.name, name = "Chicken Bowl", servingGrams = 200.0, calories = 480.0, proteinG = 42.0, carbsG = 45.0, fatG = 8.0),
            FoodLogEntity(id = 3L, dateKey = "2026-12-28", mealSlot = MealSlot.DINNER.name, name = "Salmon Plate", servingGrams = 200.0, calories = 520.0, proteinG = 35.0, carbsG = 30.0, fatG = 20.0)
        )
        val feedings = AdaptiveExpenditureEngine.evaluateProteinFeedings(logs)
        assertEquals(3, feedings.slotsHit)
        assertEquals(4, feedings.totalSlots)
    }
}
