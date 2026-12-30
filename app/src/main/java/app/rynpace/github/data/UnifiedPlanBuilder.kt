package app.rynpace.github.data

import app.rynpace.github.data.local.SavedRecipeEntity
import app.rynpace.github.data.preferences.UserPreferencesRepository
import app.rynpace.github.ui.workout.PlanRoutine
import app.rynpace.github.ui.workout.PlanSlot
import app.rynpace.github.ui.workout.TrainingKit
import app.rynpace.github.ui.workout.TrainingPlan
import java.time.LocalDate
import kotlin.math.roundToInt

enum class TrainingEnvironment(val key: String, val label: String, val subtitle: String) {
    FULL_GYM("full_gym", "Full Gym", "Barbells, cables & machines"),
    HOME_DUMBBELLS("home_dumbbells", "Home Dumbbells", "Dumbbells & bench at home"),
    BODYWEIGHT("bodyweight", "Bodyweight", "No equipment needed")
}

enum class DietStyle(val key: String, val label: String, val subtitle: String) {
    BALANCED("balanced", "Balanced", "Whole foods & steady energy"),
    HIGH_PROTEIN("high_protein", "High Protein", "Lean meats, eggs & dairy"),
    VEGETARIAN("vegetarian", "Vegetarian", "Plant + dairy protein meals"),
    LOW_CARB("low_carb", "Low Carb", "Protein, greens & healthy fats")
}

data class UnifiedPlanSpec(
    val goal: FitnessGoal,
    val environment: TrainingEnvironment = TrainingEnvironment.FULL_GYM,
    val daysPerWeek: Int = 4,
    val dietStyle: DietStyle = DietStyle.BALANCED,
    val targets: CalculatedNutritionTargets
)

data class GeneratedWorkoutDay(
    val dayOfWeek: String,
    val title: String,
    val focusSummary: String,
    val exercises: List<RoutineExerciseSpec>
)

data class GeneratedMealSlot(
    val slot: MealSlot,
    val recipe: SavedRecipeEntity,
    val portions: Double
) {
    val calories: Int get() = (recipe.caloriesPerServing * portions).roundToInt()
    val proteinG: Int get() = (recipe.proteinPerServingG * portions).roundToInt()
    val carbsG: Int get() = (recipe.carbsPerServingG * portions).roundToInt()
    val fatG: Int get() = (recipe.fatPerServingG * portions).roundToInt()
}

data class GeneratedUnifiedPlan(
    val splitName: String,
    val environment: TrainingEnvironment,
    val daysPerWeek: Int,
    val dietStyle: DietStyle,
    val workoutDays: List<GeneratedWorkoutDay>,
    val mealSlots: List<GeneratedMealSlot>,
    val totalMealCalories: Int,
    val totalMealProteinG: Int
)

/**
 * Deterministic, 100% offline-first Unified Workout + Nutrition Plan Builder.
 *
 * Every exercise name matches our bundled 682-exercise TalktoFit 3D catalog so every
 * generated workout launches real native 3D animations immediately. Every meal includes
 * structured ingredient quantities so Fuel's weekly shopping list works out of the box.
 */
object UnifiedPlanBuilder {

    fun build(spec: UnifiedPlanSpec): GeneratedUnifiedPlan {
        val clampedDays = spec.daysPerWeek.coerceIn(3, 6)
        val baseSets = when (spec.goal) {
            FitnessGoal.BULK -> 4
            FitnessGoal.CUT -> 3
            FitnessGoal.MAINTAIN -> 3
        }
        val accessorySets = if (spec.goal == FitnessGoal.BULK) 3 else 3

        val (splitName, workoutDays) = buildWorkoutSplit(
            environment = spec.environment,
            daysPerWeek = clampedDays,
            compoundSets = baseSets,
            accessorySets = accessorySets
        )
        val mealSlots = buildMealPlan(spec.dietStyle, spec.targets)
        return GeneratedUnifiedPlan(
            splitName = splitName,
            environment = spec.environment,
            daysPerWeek = clampedDays,
            dietStyle = spec.dietStyle,
            workoutDays = workoutDays,
            mealSlots = mealSlots,
            totalMealCalories = mealSlots.sumOf { it.calories },
            totalMealProteinG = mealSlots.sumOf { it.proteinG }
        )
    }

    internal suspend fun applyToApp(
        repository: CoreMetricRepository,
        preferencesRepository: UserPreferencesRepository?,
        plan: GeneratedUnifiedPlan,
        startDate: LocalDate = LocalDate.now()
    ) {
        // 1. Upsert generated routines (reusing existing routine IDs when titles match)
        val existingByTitle = repository.getAllRoutinesOnce().associateBy { it.name.lowercase() }
        val routineSlotByTitle = mutableMapOf<String, PlanSlot>()
        for (day in plan.workoutDays.distinctBy { it.title }) {
            val existing = existingByTitle[day.title.lowercase()]
            val routineId = existing?.id ?: repository.saveRoutine(
                name = day.title,
                splitTag = plan.splitName,
                exercises = day.exercises
            )
            val savedRoutine = PlanRoutine("saved:$routineId", day.title, day.exercises, routineId)
            routineSlotByTitle[day.title] = savedRoutine.ref.copy(override = day.exercises)
        }

        // 2. Write 7-day weekly split schedule into TrainingPlan
        val template = mutableMapOf<String, PlanSlot>()
        for (weekDay in listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")) {
            val match = plan.workoutDays.firstOrNull { it.dayOfWeek == weekDay }
            template[weekDay] = match?.let { routineSlotByTitle[it.title] } ?: PlanSlot()
        }
        val trainingPlan = TrainingPlan(template = template)
        preferencesRepository?.setWeeklySplitScheduleJson(trainingPlan.encode())

        // 3. Sync Training Kit (Home vs Gym)
        val currentKit = TrainingKit.read("")
        val updatedKit = currentKit.copy(atHome = plan.environment != TrainingEnvironment.FULL_GYM)
        preferencesRepository?.setTrainingKit(updatedKit.encode())

        // 4. Write starter 7-day meal plan (weekdays + Saturday + Sunday so every day is covered)
        val monday = startDate.minusDays(startDate.dayOfWeek.value - 1L)
        val saturday = monday.plusDays(5)
        val sunday = monday.plusDays(6)
        val plannedMeals = buildList {
            plan.mealSlots.forEach { slot ->
                val baseKey = "plan:starter_${slot.slot.key.lowercase()}"
                add(
                    PlannedMeal(
                        start = monday,
                        slot = slot.slot,
                        recipe = slot.recipe,
                        portions = slot.portions,
                        repeat = MealRepeat.WEEKDAYS,
                        id = "${baseKey}_wd"
                    )
                )
                add(
                    PlannedMeal(
                        start = saturday,
                        slot = slot.slot,
                        recipe = slot.recipe,
                        portions = slot.portions,
                        repeat = MealRepeat.WEEKLY,
                        id = "${baseKey}_sat"
                    )
                )
                add(
                    PlannedMeal(
                        start = sunday,
                        slot = slot.slot,
                        recipe = slot.recipe,
                        portions = slot.portions,
                        repeat = MealRepeat.WEEKLY,
                        id = "${baseKey}_sun"
                    )
                )
            }
        }
        repository.replaceStarterPlannedMeals(plannedMeals)
    }

    private fun buildWorkoutSplit(
        environment: TrainingEnvironment,
        daysPerWeek: Int,
        compoundSets: Int,
        accessorySets: Int
    ): Pair<String, List<GeneratedWorkoutDay>> {
        val push = when (environment) {
            TrainingEnvironment.FULL_GYM -> listOf(
                RoutineExerciseSpec("Barbell Bench Press", "Chest", compoundSets),
                RoutineExerciseSpec("Incline Dumbbell Press", "Chest", accessorySets),
                RoutineExerciseSpec("Barbell Overhead Press", "Shoulders", compoundSets),
                RoutineExerciseSpec("Dumbbell Lateral Raise", "Shoulders", accessorySets),
                RoutineExerciseSpec("Cable Rope Pushdown", "Arms", accessorySets)
            )
            TrainingEnvironment.HOME_DUMBBELLS -> listOf(
                RoutineExerciseSpec("Dumbbell Bench Press", "Chest", compoundSets),
                RoutineExerciseSpec("Incline Dumbbell Press", "Chest", accessorySets),
                RoutineExerciseSpec("Dumbbell Shoulder Press", "Shoulders", compoundSets),
                RoutineExerciseSpec("Dumbbell Lateral Raise", "Shoulders", accessorySets),
                RoutineExerciseSpec("Dumbbell Triceps Extension", "Arms", accessorySets)
            )
            TrainingEnvironment.BODYWEIGHT -> listOf(
                RoutineExerciseSpec("Push-Up", "Chest", compoundSets),
                RoutineExerciseSpec("Incline Push-Up", "Chest", accessorySets),
                RoutineExerciseSpec("Pike Push-Up", "Shoulders", compoundSets),
                RoutineExerciseSpec("Parallel Bar Dips", "Arms", accessorySets),
                RoutineExerciseSpec("Plank", "Core", 3)
            )
        }

        val pull = when (environment) {
            TrainingEnvironment.FULL_GYM -> listOf(
                RoutineExerciseSpec("Pull-Ups", "Back", compoundSets),
                RoutineExerciseSpec("Barbell Bent-Over Row", "Back", compoundSets),
                RoutineExerciseSpec("Lat Pulldown", "Back", accessorySets),
                RoutineExerciseSpec("Cable Face Pull", "Shoulders", accessorySets),
                RoutineExerciseSpec("Barbell Curl", "Arms", accessorySets)
            )
            TrainingEnvironment.HOME_DUMBBELLS -> listOf(
                RoutineExerciseSpec("Dumbbell Bent-Over Row", "Back", compoundSets),
                RoutineExerciseSpec("One-Arm Dumbbell Row", "Back", accessorySets),
                RoutineExerciseSpec("Dumbbell Rear Delt Fly", "Shoulders", accessorySets),
                RoutineExerciseSpec("Hammer Curl", "Arms", accessorySets),
                RoutineExerciseSpec("Dumbbell Bicep Curl", "Arms", accessorySets)
            )
            TrainingEnvironment.BODYWEIGHT -> listOf(
                RoutineExerciseSpec("Pull-Ups", "Back", compoundSets),
                RoutineExerciseSpec("Inverted Row", "Back", compoundSets),
                RoutineExerciseSpec("Superman", "Back", accessorySets),
                RoutineExerciseSpec("Chin-Up", "Arms", accessorySets),
                RoutineExerciseSpec("Dead Bug", "Core", 3)
            )
        }

        val legs = when (environment) {
            TrainingEnvironment.FULL_GYM -> listOf(
                RoutineExerciseSpec("Barbell Back Squat", "Legs", compoundSets),
                RoutineExerciseSpec("Romanian Deadlift", "Legs", compoundSets),
                RoutineExerciseSpec("Leg Press", "Legs", accessorySets),
                RoutineExerciseSpec("Lying Leg Curl", "Legs", accessorySets),
                RoutineExerciseSpec("Standing Calf Raise", "Calves", accessorySets)
            )
            TrainingEnvironment.HOME_DUMBBELLS -> listOf(
                RoutineExerciseSpec("Dumbbell Goblet Squat", "Legs", compoundSets),
                RoutineExerciseSpec("Dumbbell Romanian Deadlift", "Legs", compoundSets),
                RoutineExerciseSpec("Dumbbell Bulgarian Split Squat", "Legs", accessorySets),
                RoutineExerciseSpec("Dumbbell Lunges", "Legs", accessorySets),
                RoutineExerciseSpec("Calf Raise", "Calves", accessorySets)
            )
            TrainingEnvironment.BODYWEIGHT -> listOf(
                RoutineExerciseSpec("Bodyweight Squat", "Legs", compoundSets),
                RoutineExerciseSpec("Walking Lunge", "Legs", compoundSets),
                RoutineExerciseSpec("Glute Bridge", "Glutes", accessorySets),
                RoutineExerciseSpec("Single-Leg Glute Bridge", "Glutes", accessorySets),
                RoutineExerciseSpec("Calf Raise", "Calves", accessorySets)
            )
        }

        val upper = listOf(push[0], pull[1], push[2], pull[0], push[3], pull[4])
        val lower = legs
        val fullA = listOf(legs[0], push[0], pull[1], push[3], legs[4])
        val fullB = listOf(legs[1], push[2], pull[0], legs[2], push[4])
        val fullC = listOf(legs[0], push[1], pull[2], pull[4], RoutineExerciseSpec("Plank", "Core", 3))

        return when (daysPerWeek) {
            3 -> "3-Day Full Body (${environment.label})" to listOf(
                GeneratedWorkoutDay("Mon", "Full Body A", "Squat, Push & Row", fullA),
                GeneratedWorkoutDay("Wed", "Full Body B", "Hinge, Overhead & Pull", fullB),
                GeneratedWorkoutDay("Fri", "Full Body C", "Hypertrophy & Core", fullC)
            )
            4 -> "4-Day Upper / Lower (${environment.label})" to listOf(
                GeneratedWorkoutDay("Mon", "Upper Body A", "Chest, Back & Shoulders", upper),
                GeneratedWorkoutDay("Tue", "Lower Body A", "Quads, Hamstrings & Calves", lower),
                GeneratedWorkoutDay("Thu", "Upper Body B", "Push & Pull Volume", upper),
                GeneratedWorkoutDay("Fri", "Lower Body B", "Glutes, Legs & Core", lower)
            )
            5 -> "5-Day PPL + Upper/Lower (${environment.label})" to listOf(
                GeneratedWorkoutDay("Mon", "Push Day", "Chest, Shoulders & Triceps", push),
                GeneratedWorkoutDay("Tue", "Pull Day", "Back, Rear Delts & Biceps", pull),
                GeneratedWorkoutDay("Wed", "Leg Day", "Quads, Hamstrings & Calves", legs),
                GeneratedWorkoutDay("Fri", "Upper Body", "Strength & Hypertrophy", upper),
                GeneratedWorkoutDay("Sat", "Lower Body", "Glutes & Posterior Chain", lower)
            )
            else -> "6-Day Push / Pull / Legs (${environment.label})" to listOf(
                GeneratedWorkoutDay("Mon", "Push Day A", "Chest, Shoulders & Triceps", push),
                GeneratedWorkoutDay("Tue", "Pull Day A", "Back & Biceps", pull),
                GeneratedWorkoutDay("Wed", "Leg Day A", "Quads, Glutes & Calves", legs),
                GeneratedWorkoutDay("Thu", "Push Day B", "Upper Chest & Delts", push),
                GeneratedWorkoutDay("Fri", "Pull Day B", "Lats, Traps & Arms", pull),
                GeneratedWorkoutDay("Sat", "Leg Day B", "Posterior Chain & Legs", legs)
            )
        }
    }

    private fun buildMealPlan(
        style: DietStyle,
        targets: CalculatedNutritionTargets
    ): List<GeneratedMealSlot> {
        val templates = when (style) {
            DietStyle.BALANCED -> listOf(
                MealSlot.BREAKFAST to SavedRecipeEntity(
                    name = "Protein Berry Oats",
                    ingredientsSummary = "80 g rolled oats, 30 g whey protein, 100 g mixed berries, 200 ml milk",
                    servings = 1, servingGrams = 410.0, caloriesPerServing = 510.0,
                    proteinPerServingG = 36.0, carbsPerServingG = 66.0, fatPerServingG = 10.0,
                    fiberPerServingG = 9.0, sugarPerServingG = 14.0, sodiumPerServingMg = 180.0
                ),
                MealSlot.LUNCH to SavedRecipeEntity(
                    name = "Grilled Chicken Rice Bowl",
                    ingredientsSummary = "180 g chicken breast, 180 g cooked jasmine rice, 120 g broccoli, 10 ml olive oil",
                    servings = 1, servingGrams = 490.0, caloriesPerServing = 620.0,
                    proteinPerServingG = 52.0, carbsPerServingG = 58.0, fatPerServingG = 17.0,
                    fiberPerServingG = 5.0, sugarPerServingG = 3.0, sodiumPerServingMg = 420.0
                ),
                MealSlot.DINNER to SavedRecipeEntity(
                    name = "Salmon, Sweet Potato & Greens",
                    ingredientsSummary = "170 g salmon fillet, 220 g sweet potato, 100 g green beans, 5 ml olive oil",
                    servings = 1, servingGrams = 495.0, caloriesPerServing = 610.0,
                    proteinPerServingG = 42.0, carbsPerServingG = 50.0, fatPerServingG = 24.0,
                    fiberPerServingG = 8.0, sugarPerServingG = 9.0, sodiumPerServingMg = 310.0
                ),
                MealSlot.SNACKS to SavedRecipeEntity(
                    name = "Greek Yogurt & Almond Crunch",
                    ingredientsSummary = "200 g Greek yogurt, 20 g almonds, 1 pc banana",
                    servings = 1, servingGrams = 320.0, caloriesPerServing = 340.0,
                    proteinPerServingG = 24.0, carbsPerServingG = 34.0, fatPerServingG = 12.0,
                    fiberPerServingG = 5.0, sugarPerServingG = 18.0, sodiumPerServingMg = 90.0
                )
            )
            DietStyle.HIGH_PROTEIN -> listOf(
                MealSlot.BREAKFAST to SavedRecipeEntity(
                    name = "Egg White & Turkey Scramble",
                    ingredientsSummary = "200 g egg whites, 2 pcs whole eggs, 90 g turkey breast, 2 pcs whole grain toast",
                    servings = 1, servingGrams = 430.0, caloriesPerServing = 500.0,
                    proteinPerServingG = 52.0, carbsPerServingG = 38.0, fatPerServingG = 14.0,
                    fiberPerServingG = 5.0, sugarPerServingG = 4.0, sodiumPerServingMg = 540.0
                ),
                MealSlot.LUNCH to SavedRecipeEntity(
                    name = "Double Chicken Quinoa Power Bowl",
                    ingredientsSummary = "220 g chicken breast, 160 g cooked quinoa, 100 g roasted peppers, 60 g black beans",
                    servings = 1, servingGrams = 540.0, caloriesPerServing = 640.0,
                    proteinPerServingG = 62.0, carbsPerServingG = 56.0, fatPerServingG = 15.0,
                    fiberPerServingG = 10.0, sugarPerServingG = 5.0, sodiumPerServingMg = 450.0
                ),
                MealSlot.DINNER to SavedRecipeEntity(
                    name = "Lean Steak & Baby Potatoes",
                    ingredientsSummary = "200 g sirloin steak, 220 g baby potatoes, 120 g asparagus, 5 ml olive oil",
                    servings = 1, servingGrams = 545.0, caloriesPerServing = 610.0,
                    proteinPerServingG = 54.0, carbsPerServingG = 44.0, fatPerServingG = 21.0,
                    fiberPerServingG = 6.0, sugarPerServingG = 4.0, sodiumPerServingMg = 380.0
                ),
                MealSlot.SNACKS to SavedRecipeEntity(
                    name = "Cottage Cheese & Whey Shake",
                    ingredientsSummary = "200 g low-fat cottage cheese, 30 g whey protein, 80 g blueberries",
                    servings = 1, servingGrams = 310.0, caloriesPerServing = 340.0,
                    proteinPerServingG = 48.0, carbsPerServingG = 22.0, fatPerServingG = 6.0,
                    fiberPerServingG = 2.0, sugarPerServingG = 12.0, sodiumPerServingMg = 360.0
                )
            )
            DietStyle.VEGETARIAN -> listOf(
                MealSlot.BREAKFAST to SavedRecipeEntity(
                    name = "High-Protein Greek Yogurt Parfait",
                    ingredientsSummary = "250 g Greek yogurt, 60 g granola, 30 g plant protein, 100 g strawberries",
                    servings = 1, servingGrams = 440.0, caloriesPerServing = 520.0,
                    proteinPerServingG = 42.0, carbsPerServingG = 58.0, fatPerServingG = 12.0,
                    fiberPerServingG = 7.0, sugarPerServingG = 18.0, sodiumPerServingMg = 160.0
                ),
                MealSlot.LUNCH to SavedRecipeEntity(
                    name = "Crispy Tofu & Edamame Rice Bowl",
                    ingredientsSummary = "220 g firm tofu, 160 g cooked brown rice, 100 g edamame, 100 g mixed greens",
                    servings = 1, servingGrams = 580.0, caloriesPerServing = 610.0,
                    proteinPerServingG = 38.0, carbsPerServingG = 64.0, fatPerServingG = 20.0,
                    fiberPerServingG = 11.0, sugarPerServingG = 4.0, sodiumPerServingMg = 390.0
                ),
                MealSlot.DINNER to SavedRecipeEntity(
                    name = "Lentil & Paneer Protein Curry",
                    ingredientsSummary = "180 g cooked red lentils, 120 g paneer, 150 g cooked basmati rice, 100 g spinach",
                    servings = 1, servingGrams = 550.0, caloriesPerServing = 630.0,
                    proteinPerServingG = 36.0, carbsPerServingG = 68.0, fatPerServingG = 22.0,
                    fiberPerServingG = 12.0, sugarPerServingG = 5.0, sodiumPerServingMg = 410.0
                ),
                MealSlot.SNACKS to SavedRecipeEntity(
                    name = "Roasted Chickpeas & Cottage Cheese",
                    ingredientsSummary = "150 g cottage cheese, 60 g roasted chickpeas, 1 pc apple",
                    servings = 1, servingGrams = 340.0, caloriesPerServing = 340.0,
                    proteinPerServingG = 24.0, carbsPerServingG = 44.0, fatPerServingG = 7.0,
                    fiberPerServingG = 8.0, sugarPerServingG = 19.0, sodiumPerServingMg = 290.0
                )
            )
            DietStyle.LOW_CARB -> listOf(
                MealSlot.BREAKFAST to SavedRecipeEntity(
                    name = "Avocado & Spinach 3-Egg Omelette",
                    ingredientsSummary = "3 pcs whole eggs, 100 g egg whites, 80 g avocado, 60 g spinach",
                    servings = 1, servingGrams = 390.0, caloriesPerServing = 490.0,
                    proteinPerServingG = 34.0, carbsPerServingG = 11.0, fatPerServingG = 34.0,
                    fiberPerServingG = 7.0, sugarPerServingG = 2.0, sodiumPerServingMg = 340.0
                ),
                MealSlot.LUNCH to SavedRecipeEntity(
                    name = "Mediterranean Chicken & Olive Salad",
                    ingredientsSummary = "200 g chicken breast, 120 g mixed greens, 40 g feta cheese, 15 ml olive oil",
                    servings = 1, servingGrams = 420.0, caloriesPerServing = 590.0,
                    proteinPerServingG = 54.0, carbsPerServingG = 12.0, fatPerServingG = 34.0,
                    fiberPerServingG = 5.0, sugarPerServingG = 4.0, sodiumPerServingMg = 620.0
                ),
                MealSlot.DINNER to SavedRecipeEntity(
                    name = "Garlic Butter Salmon & Zucchini",
                    ingredientsSummary = "200 g salmon fillet, 200 g zucchini, 120 g broccoli, 10 g butter",
                    servings = 1, servingGrams = 530.0, caloriesPerServing = 620.0,
                    proteinPerServingG = 46.0, carbsPerServingG = 14.0, fatPerServingG = 42.0,
                    fiberPerServingG = 6.0, sugarPerServingG = 5.0, sodiumPerServingMg = 320.0
                ),
                MealSlot.SNACKS to SavedRecipeEntity(
                    name = "Walnuts, Cheese & Protein Shake",
                    ingredientsSummary = "30 g whey protein, 25 g walnuts, 30 g cheddar cheese",
                    servings = 1, servingGrams = 285.0, caloriesPerServing = 390.0,
                    proteinPerServingG = 34.0, carbsPerServingG = 6.0, fatPerServingG = 26.0,
                    fiberPerServingG = 2.0, sugarPerServingG = 2.0, sodiumPerServingMg = 250.0
                )
            )
        }

        val baseCalories = templates.sumOf { it.second.caloriesPerServing }.coerceAtLeast(1.0)
        val rawScale = (targets.targetCalories.toDouble() / baseCalories).coerceIn(0.6, 1.85)
        // Round to clean 0.25 portion increments for human-friendly portions
        val portionScale = ((rawScale * 4.0).roundToInt() / 4.0).coerceIn(0.5, 2.0)

        return templates.map { (slot, recipe) ->
            GeneratedMealSlot(
                slot = slot,
                recipe = recipe,
                portions = portionScale
            )
        }
    }
}
