package app.rynpace.github

import app.rynpace.github.data.CalculatedNutritionTargets
import app.rynpace.github.data.DietStyle
import app.rynpace.github.data.FitnessGoal
import app.rynpace.github.data.MealRepeat
import app.rynpace.github.data.PlannedMeal
import app.rynpace.github.data.TrainingEnvironment
import app.rynpace.github.data.UnifiedPlanBuilder
import app.rynpace.github.data.UnifiedPlanSpec
import app.rynpace.github.data.weeklyShopping
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class UnifiedPlanBuilderTest {

    private val defaultTargets = CalculatedNutritionTargets(
        bmrKcal = 1750,
        tdeeKcal = 2400,
        targetCalories = 2300,
        proteinG = 170,
        carbsG = 245,
        fatG = 70,
        waterMl = 2800
    )

    @Test
    fun generatesValidWorkoutSplitsAcrossAllEnvironmentsAndDays() {
        for (env in TrainingEnvironment.entries) {
            for (days in listOf(3, 4, 5, 6)) {
                val plan = UnifiedPlanBuilder.build(
                    UnifiedPlanSpec(
                        goal = FitnessGoal.BULK,
                        environment = env,
                        daysPerWeek = days,
                        dietStyle = DietStyle.BALANCED,
                        targets = defaultTargets
                    )
                )
                assertEquals("Expected $days workout days for $env", days, plan.workoutDays.size)
                assertTrue(plan.workoutDays.all { it.exercises.size >= 4 })
                assertTrue(plan.workoutDays.map { it.dayOfWeek }.distinct().size == days)
            }
        }
    }

    @Test
    fun generatesMacroScaledMealPlansAndWeeklyShoppingLinesForAllDietStyles() {
        val monday = LocalDate.of(2026, 12, 28)
        for (style in DietStyle.entries) {
            val plan = UnifiedPlanBuilder.build(
                UnifiedPlanSpec(
                    goal = FitnessGoal.CUT,
                    environment = TrainingEnvironment.HOME_DUMBBELLS,
                    daysPerWeek = 4,
                    dietStyle = style,
                    targets = defaultTargets
                )
            )
            assertEquals("Expected 4 daily meal slots for $style", 4, plan.mealSlots.size)
            assertTrue("Expected realistic scaled calories for $style (${plan.totalMealCalories})",
                plan.totalMealCalories in 1600..3000)
            assertTrue("Expected meaningful protein for $style (${plan.totalMealProteinG})",
                plan.totalMealProteinG >= 100)

            val plannedMeals = plan.mealSlots.map { slot ->
                PlannedMeal(
                    start = monday,
                    slot = slot.slot,
                    recipe = slot.recipe,
                    portions = slot.portions,
                    repeat = MealRepeat.WEEKDAYS
                )
            }
            val shopping = weeklyShopping(plannedMeals, monday)
            assertTrue("Expected non-empty weekly shopping list for $style", shopping.size >= 8)
        }
    }
}
