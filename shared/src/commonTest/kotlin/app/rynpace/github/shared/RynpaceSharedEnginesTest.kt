package app.rynpace.github.shared

import app.rynpace.github.shared.store.InMemoryFileStorage
import app.rynpace.github.shared.store.RynpaceDiaryStore
import app.rynpace.github.shared.store.SharedExerciseCatalog
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RynpaceSharedEnginesTest {

    @Test
    fun ensembleOneRepMaxAndPlatesCalculateAccurately() {
        val oneRm = RynpaceSharedApi.estimateOneRepMax(weightKg = 100.0, reps = 5)
        assertTrue(oneRm.estimated1RmKg in 112.0..120.0, "Expected 1RM in 112..120 kg, got ${oneRm.estimated1RmKg}")

        val plates = RynpaceSharedApi.calculateBarbellPlates(targetWeightKg = 100.0, barWeightKg = 20.0)
        assertTrue(plates.isExact)
        assertEquals("25 + 15 kg / side", plates.formatPerSide())
    }

    @Test
    fun offlineMealParserExtractsMultipleFoodsWithoutNetwork() {
        val items = RynpaceSharedApi.parseOfflineMeal("2 eggs, a banana and 200g greek yogurt")
        assertEquals(3, items.size)
        val totalProtein = items.sumOf { it.proteinG }
        assertTrue(totalProtein > 25.0, "Expected >25g protein, got $totalProtein")
    }

    @Test
    fun dailyEnergyBudgetCombinesActivityAndConsumption() {
        val snap = RynpaceSharedApi.dailyEnergySummary(
            baseKcal = 2200,
            strengthMinutes = 45,
            strengthVolumeKg = 8000.0,
            cardioKcal = 150,
            steps = 8000,
            consumedKcal = 1650,
        )
        assertTrue(snap.activityKcal > 400)
        assertEquals(snap.targetKcal - 1650, snap.remainingKcal)
        assertTrue(snap.percentComplete in 50..85)
    }

    @Test
    fun platformSummaryAndCoreCatalogArePopulated() {
        val summary = RynpaceSharedApi.platformSummary()
        assertTrue(summary.startsWith("Rynpace ${RynpaceSharedApi.APP_VERSION}"))
        assertTrue(RynpaceSharedApi.offlineFoodCount() >= 25)
        assertEquals(49, SharedExerciseCatalog.CORE_STAPLES.size)
        assertTrue(SharedExerciseCatalog.search("bench", "Push").isNotEmpty())
        assertTrue(SharedExerciseCatalog.search("", "Legs").size >= 10)
    }

    @Test
    fun diaryStorePersistsMealsWorkoutsWaterAndPreferencesAcrossRestarts() {
        val storage = InMemoryFileStorage()
        val store = RynpaceDiaryStore(storage)

        val loggedCount = store.logMealFromText("2 eggs and 200g greek yogurt", mealSlot = "Breakfast")
        assertEquals(2, loggedCount)
        store.addWater(750)
        store.logWorkoutSet("barbell-bench-press", "Barbell Bench Press", weightKg = 90.0, reps = 6, rpe = 8.5)
        store.logBodyWeight(78.4, label = "Mon")
        store.setDarkTheme(false)
        store.setUsePounds(true)

        // Reload a brand-new store instance from the same persisted storage
        val reloaded = RynpaceDiaryStore(storage)
        val state = reloaded.state.value
        assertEquals(2, state.foods.size)
        assertEquals(750, state.waterMl)
        assertEquals(1, state.workoutSets.size)
        assertTrue(state.bestSet1RmKg > 100.0)
        assertEquals(78.4, state.latestWeightKg)
        assertEquals(false, state.darkTheme)
        assertEquals(true, state.usePounds)
    }
}
