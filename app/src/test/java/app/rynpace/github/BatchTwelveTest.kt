package app.rynpace.github

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.rynpace.github.data.*
import app.rynpace.github.data.local.*
import app.rynpace.github.ui.nutrition.RecipeDraft
import app.rynpace.github.ui.workout.*
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BatchTwelveTest {
    private val day = LocalDate.of(2026, 12, 28)
    private val oats = SavedRecipeEntity(name = "Oats", ingredientsSummary = "100 g oats", servings = 1,
        servingGrams = 100.0, caloriesPerServing = 300.0, proteinPerServingG = 8.0, carbsPerServingG = 44.0, fatPerServingG = 9.0)

    private fun database() = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(), CoreMetricDatabase::class.java
    ).allowMainThreadQueries().build()

    @Test fun reconcileOnlyThisWeekAndUndoUpdatesAndRemovals(): Unit = runBlocking {
        val db = database()
        try {
            val dao = db.nutritionDao()
            val store = FuelStore(db)
            val meal = PlannedMeal(day, MealSlot.LUNCH, oats, 1.0, MealRepeat.ONCE)
            val next = day.plusWeeks(1)
            store.schedule(meal)
            store.schedule(PlannedMeal(next, MealSlot.LUNCH, oats, 1.0, MealRepeat.ONCE))
            val original = listOf(ShoppingLine("oats", "g", 100.0))
            store.shop(next, original)
            store.shop(day, original)
            val initial = dao.getAllGroceryItemsOnce().associateBy { it.id }
            assertEquals(2, initial.size)
            val stock = PantryItem("stock:" + UUID.randomUUID(), "oats", "g", 50.0)
            store.updateStock(null, stock)
            val half = listOf(ShoppingLine("oats", "g", 50.0))
            val preview = weeklyGroceryChanges(day, half, initial.values.toList())
            assertEquals(1, store.shop(day, half, preview))
            assertTrue(runCatching { store.shop(day, half, preview) }.isFailure)
            store.undoShopping()
            assertEquals(initial, dao.getAllGroceryItemsOnce().associateBy { it.id })
            val full = stock.copy(amount = 100.0)
            store.updateStock(stock, full)
            assertEquals(1, store.shop(day, emptyList()))
            assertEquals(1, dao.getAllGroceryItemsOnce().size)
            store.undoShopping()
            assertEquals(initial, dao.getAllGroceryItemsOnce().associateBy { it.id })
            store.updateStock(full, null)
            store.stop(meal)
            assertEquals(1, store.shop(day, emptyList()))
            assertTrue(dao.getAllGroceryItemsOnce().single().displaySource().endsWith(next.toString()))
        } finally { db.close() }
    }

    @Test fun manualEditsCheckedItemsAndLegacyDuplicates() {
        val desired = listOf(ShoppingLine("oats", "g", 50.0))
        val old = GroceryItemEntity(1L, "oats", "100 g", sourceLabel = "Weekly plan · $day")
        val other = old.copy(id = 2, quantityLabel = "50 g")
        val changes = weeklyGroceryChanges(day, desired, listOf(old, other))
        assertEquals(2, changes.size)
        assertEquals(1, changes.count { it.after == null })
        val generated = changes.first().after!!
        assertEquals("50 g", generated.quantityLabel)
        assertTrue(weeklyGroceryChanges(day, emptyList(), listOf(generated.copy(checked = true),
            generated.copy(id = 5, quantityLabel = "75 g"), old.copy(sourceLabel = "Manual"))).isEmpty())
        assertTrue(weeklyGroceryChanges(day, desired, listOf(generated.copy(quantityLabel = "75 g"))).isEmpty())
    }

    @Test fun queryIncludesBothBoundariesAndMovesWithDate(): Unit = runBlocking {
        val db = database()
        try {
            val repo = CoreMetricRepository(db, FakeOpenFoodFactsApi())
            val rows = (-16L..1L).map { offset ->
                FoodLogEntity(dateKey = day.plusDays(offset).toString(), mealSlot = "LUNCH", name = "Fixture",
                    servingGrams = 100.0, calories = 200.0, proteinG = 8.0, carbsG = 10.0, fatG = 4.0)
            }
            db.nutritionDao().insertFoodLogs(rows)
            for (end in listOf(day.minusDays(1), day, day.plusDays(1))) {
                for (length in listOf(7, 14)) {
                    val keys = repo.observeFoodWindow(end.toString(), length).first().map { it.dateKey }
                    assertEquals((length-1 downTo 0).map { end.minusDays(it.toLong()).toString() }, keys)
                }
            }
        } finally { db.close() }
    }

    @Test fun recoveryCautionsPreserveScheduledTrainingAndRest() {
        val catalog = PlanRoutine.catalog(emptyList())
        val routine = catalog.first().ref
        val plan = TrainingPlan(emptyMap()).assign(day, routine, false)
        val normal = ReadinessLogEntity(day.toString(), 5, 5, 1, 1, 100)
        fun recommendation(readiness: ReadinessLogEntity, schedule: TrainingPlan = plan) =
            recommendWeek(day, schedule, true, catalog, emptyList(), listOf(readiness),
                TrainingKit().active, emptyList()).first()
        for (signal in listOf(normal.copy(energyLevel = 2), normal.copy(sorenessLevel = 4),
            normal.copy(readinessScore = 49), normal.copy(dateKey = day.minusDays(1).toString()))) {
            val row = recommendation(signal)
            assertEquals(plan.slot(day), row.slot)
            assertTrue(row.reason.contains("recovery"))
            assertTrue(recommendation(signal, TrainingPlan(emptyMap())).slot.rest)
        }
        assertFalse(recommendation(normal).reason.contains("recovery"))
    }

    @Test fun editsInvalidateTotalsOnlyWhenTheLineActuallyChanges() {
        val draft = RecipeDraft()
        draft.edits = listOf("100 g oats", null)
        draft.totals = List(8) { "10" }
        draft.editLine(0, "100 g oats")
        assertEquals("10", draft.totals.first())
        draft.editLine(0, "75 g oats")
        assertTrue(draft.totals.all { it.isEmpty() })
        assertNull(draft.edits.last())
    }
}
