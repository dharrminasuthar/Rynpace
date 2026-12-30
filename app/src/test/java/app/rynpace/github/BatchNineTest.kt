package app.rynpace.github

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.rynpace.github.data.*
import app.rynpace.github.data.local.*
import app.rynpace.github.data.platform.BackupRestoreManager
import app.rynpace.github.ui.nutrition.*
import app.rynpace.github.ui.theme.CoreMetricTheme
import app.rynpace.github.ui.workout.*
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private val day = LocalDate.parse("2026-01-31")
private val oats = SavedRecipeEntity(name = "Porridge", ingredientsSummary = "200 g oats, 0.5 l water",
    servings = 2, servingGrams = 340.0, caloriesPerServing = 220.0, proteinPerServingG = 8.0,
    carbsPerServingG = 30.0, fatPerServingG = 6.0)
private fun stock(name: String, amount: Double, unit: String = "g") =
    PantryItem("stock:${UUID.randomUUID()}", name, unit, amount)

class BatchNineFoodTest {
    @Test fun measuredLinesRetainOriginalTextAndRequireCorrectionForAmbiguity() {
        val cases = mapOf("1/2 cup milk" to 0.5,"1 1/2 cups flour" to 1.5,"1½ tbsp honey" to 1.5,
            "5 g peanuts" to 5.0,"oats 2 kg" to 2.0,"¼ tsp salt" to 0.25,"2 pieces apple" to 2.0,
            "0.3 l water" to 0.3, "10ml oil" to 10.0,"100 grams oats" to 100.0,"- 1 oz cheese" to 1.0)
        cases.forEach { (source, amount) ->
            val parsed = parseIngredient(source)
            assertEquals(source, parsed.original)
            assertTrue(source, parsed.valid)
            assertEquals(amount, parsed.amount!!, 0.001)
        }
        listOf("salt to taste","1/0 cup oil","1 can beans","0 g oats","nuts","1 g rice; sugar").forEach {
            assertFalse(it,parseIngredient(it).valid)
        }
    }

    @Test fun noInventedTotalsAndServingYieldIsAppliedOnlyOnce() {
        val input = listOf(parseIngredient("1 1/2 cups peanuts"),parseIngredient("100 g oats"))
        val totals = listOf("200","320","21","30","10","4","1","22")
        assertNull(importedRecipe("Mix",2,input,totals.dropLast(1) + ""))
        assertNull(importedRecipe("Mix",2,input,totals.dropLast(1) + "NaN"))
        assertNull(importedRecipe("Mix",2,input + parseIngredient("salt"),totals))
        val result = requireNotNull(importedRecipe("Mix",2,input,totals))
        assertEquals(160.0,result.caloriesPerServing,0.0)
        assertEquals(11.0,result.sodiumPerServingMg,0.0)
        assertEquals("1.5 cup peanuts\n100 g oats", result.ingredientsSummary)
        val plan = PlannedMeal(day,MealSlot.LUNCH,result,1.0,MealRepeat.ONCE)
        assertEquals(0.75,weeklyShopping(listOf(plan),day).first().amount,0.0)
        assertEquals(160.0,plan.entry(day).calories,0.0)
    }

    @Test fun compatibleStockCanOnlyBeSpentOnceAndUnknownLinesRemain() {
        val rows = listOf(ShoppingLine("oats","g",90.0),ShoppingLine("Oats","g",60.0),
            ShoppingLine("Oats","ml",30.0),ShoppingLine("salt","batch share",1.0))
        val reduced = stillNeeded(rows,listOf(stock("OATS",100.0), stock("salt",50.0)))
        assertEquals(listOf(50.0,30.0,1.0), reduced.map { it.amount })
        assertEquals(emptyList<ShoppingLine>(),stillNeeded(rows.take(1),listOf(stock("oats",100.0))))
        assertTrue(runCatching { stock("oats",Double.NaN) }.isFailure)
    }

    @Test fun actualBudgetsPrioritizeStockAndKeepUncertainFoodOut() {
        val item = oats.copy(name = "with nuts", ingredientsSummary = "40 g peanuts")
        val state = NutritionUiState(dateKey=day.toString(),savedRecipes=listOf(item,oats),
            hasConfiguredTargets = true, profile = NutritionProfileEntity(carbsTargetG = 31))
        val have = listOf(stock("oats",150.0),stock("water",250.0,"ml"))
        fun suggest(s: NutritionUiState, kcal: Int? = 500, flags: Set<String> = emptySet()) =
            suggestMeals(s,kcal,0,flags,have)
        assertEquals(oats, suggest(state).first().recipe)
        assertEquals(2, suggest(state).first().covered)
        assertEquals(oats, suggest(state,flags=setOf("NUTS")).single().recipe)
        assertTrue(suggest(state.copy(hasConfiguredTargets=false)).isEmpty())
        assertTrue(suggest(state,0).isEmpty())
        assertTrue(suggest(state,-3).isEmpty())
        assertTrue(suggest(state.copy(consumedCarbsG = 30.75)).isEmpty())
        assertTrue(suggest(state.copy(consumedCarbsG = 31.0)).isEmpty())
        assertEquals(0.25,suggest(state.copy(consumedCarbsG=23.5)).first().portion,0.0)
        assertEquals(0.5,suggest(state,110).first().portion,0.0)
        val meal = FoodLogEntity(dateKey=day.toString(),mealSlot="LUNCH",name="A",servingGrams=1.0,
            calories=55.2,proteinG=0.0,carbsG=0.0,fatG=1.0)
        assertTrue(suggest(state.copy(foodLogs=listOf(meal)),110).isEmpty())
        assertTrue(suggest(state.copy(savedRecipes=listOf(oats.copy(fatPerServingG=Double.NaN)))).isEmpty())
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class BatchNinePlanningTest {
    @Test fun shoppingChecksStalePreviewAndUndoLeavesPersonalItemsAndStockAlone(): Unit = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(app,CoreMetricDatabase::class.java).allowMainThreadQueries().build()
        try {
            val store = FuelStore(db)
            val dao = db.nutritionDao()
            val plan = PlannedMeal(day, MealSlot.LUNCH, oats, 1.0, MealRepeat.ONCE)
            store.schedule(plan)
            val have = stock("oats",50.0)
            val original = weeklyShopping(listOf(plan),day)
            store.updateStock(null, have)
            assertTrue(runCatching { store.updateStock(null,stock("Oats",2.0)) }.isFailure)
            assertTrue(runCatching { store.shop(day,original) }.isFailure)
            val needed = stillNeeded(original, dao.fuelRecords().pantry())
            val manual = GroceryItemEntity(name="Manual", quantityLabel="2")
            dao.upsertGroceryItem(manual)
            assertEquals(2,store.shop(day,needed))
            assertEquals(0,store.shop(day,needed))
            val added = dao.getAllGroceryItemsOnce().single { it.name == "oats" }
            assertEquals("50 g",added.quantityLabel)
            dao.upsertGroceryItem(added.copy(checked=true))
            store.undoShopping()
            assertEquals(setOf("Manual","oats"),dao.getAllGroceryItemsOnce().map { it.name }.toSet())
            assertTrue(db.familyDao().getAllGroupsOnce().isEmpty())
            val raw = BackupRestoreManager.exportFullBackupJson(db)
            store.updateStock(have, null)
            assertTrue(dao.fuelRecords().pantry().isEmpty())
            BackupRestoreManager.restoreFullBackupJson(db,raw)
            assertEquals(listOf(have),dao.fuelRecords().pantry())
            val edit = have.copy(amount = 40.0)
            store.updateStock(have,edit)
            assertEquals(edit,dao.fuelRecords().pantry().single())
        } finally { db.close() }
    }

    @Test fun sevenDaysUseCurrentRecoveryAndPreserveSavedWork() {
        val catalog = PlanRoutine.catalog(emptyList())
        val current = TrainingPlan(emptyMap()).assign(day.plusDays(3),catalog[1].ref,false)
            .assign(day.plusDays(4),PlanSlot(),false)
        val saved = current.encode()
        val ready = ReadinessLogEntity(day.toString(),5,4,1,1,88)
        fun preview(r: ReadinessLogEntity?, kit: Kit = TrainingKit().active, history: List<WorkoutSessionWithSets> = emptyList()) =
            recommendWeek(day,current,true,catalog,history,listOfNotNull(r),kit,emptyList())
        assertTrue(preview(null).first().slot.rest)
        assertTrue(preview(ready.copy(dateKey=day.minusDays(1).toString())).first().slot.rest)
        assertTrue(preview(ready.copy(sorenessLevel=5)).first().slot.rest)
        assertTrue(preview(ready.copy(readinessScore=20)).first().slot.rest)
        assertTrue(preview(ready,Kit(emptySet(),2)).first().slot.rest)
        val hard = WorkoutSessionEntity(1,"Lift",day.minusDays(1).toString(),100,75)
        assertTrue(preview(ready,history=listOf(WorkoutSessionWithSets(hard,emptyList()))).first().slot.rest)
        val proposal = preview(ready)
        assertEquals(7,proposal.size)
        assertEquals("2026-02-06",proposal.last().date.toString())
        assertFalse(proposal.first().slot.rest)
        assertTrue(proposal[1].slot.rest)
        val applied = applyChoices(current,proposal,setOf(day))
        assertTrue(applied.slot(day).rest)
        assertEquals(catalog[1].ref,applied.slot(day.plusDays(3)))
        assertTrue(applied.slot(day.plusDays(4)).rest)
        assertEquals(saved,current.encode())
    }

    @Test fun exerciseSwapsPreferSameMovementThenEnforceTimeAndPain() {
        val source = DraftExercise(42,"Barbell Bench Press","Chest",listOf(DraftSet(1,completed=true),DraftSet(2)))
        val kit = TrainingKit().active
        val choices = kit.alternatives(source,emptyList())
        assertEquals("Incline Dumbbell Press",choices.first().name)
        assertTrue(sameMovement(source.name,choices.first().name))
        assertFalse(sameMovement(source.name,"Cable Chest Fly"))
        assertTrue(kit.copy(minutes=3).alternatives(source,emptyList()).isEmpty())
        assertTrue(kit.copy(gear=emptySet()).alternatives(source,emptyList()).isEmpty())
        assertTrue(kit.alternatives(source,listOf(InjuryPainLogEntity(dateKey=day.toString(),bodyRegion="Shoulder"))).isEmpty())
        assertTrue(source.sets.first().completed)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BatchNineUiTest {
    @get:Rule val ui = createComposeRule()

    @Test fun pasteReviewCanRejectAndCancelBeforeSaving() {
        var saved = 0
        var canceled = false
        ui.setContent { CoreMetricTheme { RecipePaste({canceled=true}) { saved++ } } }
        ui.onNodeWithTag("paste_ingredients").performTextInput("40 g peanuts")
        ui.onNodeWithText("Review lines").performClick()
        ui.onNodeWithText("Original · 40 g peanuts").assertExists()
        ui.onNodeWithText("Remove line").performScrollTo().performClick()
        ui.onNodeWithText("Restore line").assertExists()
        ui.onNodeWithText("Save recipe").assertIsNotEnabled()
        ui.onNodeWithText("Cancel").performScrollTo().assertIsDisplayed().performClick()
        ui.runOnIdle { assertTrue(canceled); assertEquals(0,saved) }
    }
}
