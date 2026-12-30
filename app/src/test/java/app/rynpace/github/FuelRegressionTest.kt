package app.rynpace.github

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.rynpace.github.data.*
import app.rynpace.github.data.local.*
import app.rynpace.github.data.network.*
import app.rynpace.github.data.platform.BackupRestoreManager
import app.rynpace.github.ui.nutrition.*
import java.time.LocalDate
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.*
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class FuelRegressionTest {
    private lateinit var db: CoreMetricDatabase
    private lateinit var repo: CoreMetricRepository
    private lateinit var store: FuelStore
    private val dao get() = db.nutritionDao()
    private val monday = LocalDate.of(2026, 2, 2)
    private val tue = monday.plusDays(1)
    private val wed = monday.plusDays(2)
    private val thu = monday.plusDays(3)
    private val label = PackageLabel("0001234567", "Oats", 40.0, LabelBasis.GRAMS, 123.25, 5.0,
        12.0, 1.5, null, 0.0, null, null, "Gluten and soy free. Contains milk.", "milk", "Package")
    private val lunch = FoodLogEntity(dateKey = tue.toString(), mealSlot = MealSlot.LUNCH.key, name = "Oats",
        barcode = label.code, servingGrams = 100.0, calories = 123.25, proteinG = 5.0, carbsG = 12.0,
        fatG = 1.5, labelSource = "Personal v1", missingFields = "sugar,sodium", ironMg = 0.8)
    private val recipe = SavedRecipeEntity(name = "Bowls", servings = 4, servingGrams = 125.125,
        caloriesPerServing = 375.125, proteinPerServingG = 21.25, carbsPerServingG = 45.0, fatPerServingG = 8.0,
        ingredientsSummary = "0.4 kg rice, Rice 100g, 0.5 l milk, 1 cup milk")
    private val plan = PlannedMeal(monday, MealSlot.BREAKFAST, recipe, 1.0, MealRepeat.WEEKDAYS)

    @Before fun setup() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(),
            CoreMetricDatabase::class.java).allowMainThreadQueries().build()
        repo = CoreMetricRepository(db, FakeOpenFoodFactsApi())
        store = FuelStore(db)
    }

    @After fun close() {
        Dispatchers.resetMain()
        db.close()
    }

    private suspend fun save(row: FoodLogEntity) = row.copy(id = dao.insertFoodLog(row))
    private suspend fun diary(day: LocalDate) = dao.getFoodLogsByDateOnce(day.toString())
    private suspend fun readPlan() = PlannedMeal.read(requireNotNull(dao.fuelRecord(plan.id)))
    @Test fun notesPreserveUnknownEnergyAndTrueZeroAcrossPlansCopyAndUndo(): Unit = runBlocking {
        val absent = editedFields("sodium", "", "0", "", "")
        val note = save(lunch.copy(id = 0, dateKey = monday.toString(), calories = 0.0, missingFields = absent))
        val zero = note.copy(missingFields = editedFields(absent, "0", "0", "", ""))
        assertFalse(note.hasEnergy)
        assertTrue(zero.hasEnergy)
        assertNull(listOf(note, zero).completeEnergy())
        assertEquals(0.0, listOf(zero).completeEnergy()!!, 0.0)
        val copy = repo.copyFoodsFromDateTracked(monday.toString(), tue.toString(), null, false)
        assertFalse(diary(tue).single().hasEnergy)
        repo.undoCopiedFoodBatch(copy.insertedIds, copy.insertedRows)
        assertTrue(diary(tue).isEmpty())
        val scheduled = plan.copy(missingFields = absent)
        assertFalse(PlannedMeal.read(scheduled.record()).entry(monday).hasEnergy)
    }

    @Test fun dayWithANoteIsActivityButNeverAnEnergyTotal(): Unit = runBlocking {
        val incomplete = save(lunch.copy(id = 0, dateKey = monday.toString(), calories = 0.0,
            missingFields = editedFields(missingManualFields("", "", ""), "", "", "", "")))
        val meal = save(lunch.copy(id = 0, dateKey = monday.toString(), calories = 700.0))
        val water = save(lunch.copy(id = 0, dateKey = tue.toString(), calories = 0.0, proteinG = 0.0))
        val breakfast = save(lunch.copy(id = 0, dateKey = wed.toString(), calories = 200.0))
        val items = listOf(incomplete, meal, water, breakfast)
        val totals = dao.observeDailyEnergy(monday.toString(), wed.toString()).first()
        assertEquals(3, totals.size)
        assertEquals(listOf(0.0, 200.0), totals.filter { it.incomplete == 0 }.map { it.calories })
        val report = UnifiedFitnessIntelligence.buildCoachPt4WeekReport(
            emptyList(), emptyList(), items, emptyList(), emptyList(), emptyList(), null,
            app.rynpace.github.data.preferences.WeightUnit.KG, wed.toString())
        assertTrue(report, report.contains("Avg Intake: 100 kcal"))
        assertTrue(report, report.contains("Complete energy days: 2"))
        val estimate = UnifiedFitnessIntelligence.computeAdaptiveTdee(
            NutritionProfileEntity(), items, emptyList(), wed.toString())
        assertEquals(0, estimate.loggedFoodDays14d)
    }

    @Test fun undoWaterKeepsTheNextIdenticalDrink(): Unit = runBlocking {
        val first = repo.addWaterForUndo(monday.toString(), 250)
        val second = repo.addWaterForUndo(monday.toString(), 250)
        repo.undoWater(first)
        repo.undoWater(first)
        assertEquals(listOf(second), dao.getHydrationByDateOnce(monday.toString()))
    }


    @Test fun guestHistoricalLogFavoriteDirectAndManualStayInTheirOwnSlots(): Unit = runBlocking {
        val vm = NutritionViewModel(repo)
        vm.selectDate(tue.toString())
        vm.logFavoriteFood(lunch.asFavorite(), MealSlot.LUNCH)
        vm.logFood(MealSlot.SNACKS, "Tea", servingGrams = 0.0, calories = 8.5, proteinG = 0.0, carbsG = 0.0,
            fatG = 0.0, servingType = FoodServingType.CALORIE_ONLY)
        vm.logFood(MealSlot.DINNER, "Rice", servingGrams = 20.0, calories = 75.0, proteinG = 1.0, carbsG = 14.0, fatG = 0.0)
        vm.selectDate(wed.toString())
        val rows = withTimeout(5000) { dao.observeFoodLogsByDate(tue.toString()).first { it.size == 3 } }
        assertTrue(diary(wed).isEmpty())
        assertEquals(3, rows.map { it.mealSlot }.distinct().size)
        assertEquals(label.code, rows.single { it.name == "Oats" }.barcode)
        assertEquals(206.75, rows.sumOf { it.calories }, 0.0)
        assertTrue(rows.single { it.name == "Tea" }.isCalorieOnly)
        assertNull(repo.observeConfiguredNutritionProfile().first())
        assertNull(DailyEnergy.budget(null, 200, 240, 100))
        assertEquals(240, DailyEnergy.activityKcal(140, 100, 9000))
    }

    @Test fun correctionKeepsLeadingZerosRevertsAndLeavesLoggedProductUnchanged(): Unit = runBlocking {
        val initial = store.correct(label)
        val fromDisk = repo.lookupBarcode(label.code).getOrThrow()
        assertEquals(initial, PackageLabel.from(fromDisk))
        assertFalse(fromDisk.hasSufficientRatingData)
        assertEquals("Unrated personal label", fromDisk.healthRating)
        assertNull(store.label("1234567"))
        val vm = NutritionViewModel(repo)
        vm.selectDate(tue.toString())
        vm.logScannedProduct(MealSlot.LUNCH, fromDisk, 40.0)
        val original = withTimeout(5000) { dao.observeFoodLogsByDate(tue.toString()).first { it.isNotEmpty() }.single() }
        assertEquals(49.3, original.calories, 0.00001)
        assertEquals(IntakeEvidence.UNKNOWN, evidence(listOf(original), "sugar"))
        assertEquals(IntakeEvidence.COMPLETE, evidence(listOf(original), "fiber"))
        assertEquals(IntakeEvidence.PARTIAL, evidence(listOf(original, original.copy(missingFields = null)), "fiber"))
        val second = store.correct(initial.copy(serving = 75.5, kcal = 82.0))
        assertEquals(2, second.version)
        assertTrue(runCatching { store.correct(initial) }.isFailure)
        assertTrue(runCatching { store.revert(label.code, 1) }.isFailure)
        assertEquals(75.5, repo.lookupBarcode(label.code).getOrThrow().defaultServingG, 0.0)
        store.revert(label.code, 2)
        assertTrue(repo.lookupBarcode(label.code).isFailure)
        assertEquals(original, diary(tue).single())
    }

    @Test fun comparePreservesMissingServingZeroSugarAndReasonAndOnlyCapturesExplicitUnits(): Unit = runBlocking {
        val b = label.copy(code = "0009999999", serving = 80.0, sugar = 0.0, addedSugar = 0.0)
        assertEquals(2.0, label.values(true)[1]!!, 0.0)
        assertEquals(4.0, b.values(true)[1]!!, 0.0)
        assertNull(label.values(false)[4])
        assertEquals(0.0, b.values(false)[4]!!, 0.0)
        assertTrue(b.copy(serving = null).values(true).all { it == null })
        assertEquals(mapOf(1 to "3.2", 8 to "0"), captureNumbers("Protein 3,2 g\nSodium 2 g\nAdded sugars 0g\nFat <1g"))
        assertTrue(runCatching { store.prefer(label.code, b.code, b.code, "") }.isFailure)
        store.prefer(label.code, b.code, b.code, "Serving size")
        val obj = JSONObject(dao.fuelRecord(FuelStore.preferenceKey(b.code, label.code))!!.payload)
        assertEquals(b.code, obj.getString("choice"))
    }

    @Test fun splitMoveResizeUndoAndRestoreUseExactRowsAndTrendDays(): Unit = runBlocking {
        val row = save(lunch)
        val move = store.edit(listOf(row), row.distribute(wed, MealSlot.DINNER, 1.0))
        assertTrue(diary(tue).isEmpty())
        assertEquals(MealSlot.DINNER.key, diary(wed).single().mealSlot)
        val split = store.edit(move.after, move.after.single().distribute(tue, MealSlot.BREAKFAST, 0.375))
        val daily = dao.observeDailyEnergy(tue.toString(), wed.toString()).first()
        assertEquals(2, daily.size)
        assertEquals(row.calories, daily.sumOf { it.calories }, 0.0)
        assertEquals(row.ironMg, split.after.sumOf { it.ironMg }, 1e-8)
        assertTrue(split.after.all { it.barcode == row.barcode && it.missingFields == row.missingFields })
        val resized = store.edit(split.after.takeLast(1), listOf(split.after.last().scaledBy(1.5)))
        assertFalse(store.reverse(split))
        assertTrue(store.reverse(resized))
        assertTrue(store.reverse(split))
        assertTrue(store.reverse(move))
        val vm = NutritionViewModel(repo)
        vm.updateFoodServing(row, 150.0)
        withTimeout(5000) { vm.foodChanges.first { it.isNotEmpty() } }
        val deleted = vm.deleteFoodSuspend(row.id)!!
        assertTrue(diary(tue).isEmpty())
        assertTrue(vm.undoFoodDeletionSuspend(deleted.token))
        assertEquals(184.875, diary(tue).single().calories, 0.0)
        assertTrue(diary(wed).isEmpty())
    }

    @Test fun failedSecondWriteRollsBackAndWholeMealRejectsConcurrentInsert(): Unit = runBlocking {
        val first = save(lunch)
        val second = save(lunch.copy(name = "Tea"))
        val merged = listOf(first, second)
        assertTrue(runCatching { store.edit(listOf(first), first.distribute(wed, MealSlot.LUNCH, 1.0), true) }.isFailure)
        db.openHelper.writableDatabase.execSQL("""
            CREATE TRIGGER fail_second BEFORE INSERT ON food_logs WHEN NEW.name = 'Tea'
            BEGIN SELECT RAISE(ABORT, 'simulated failure'); END
        """.trimIndent())
        assertTrue(runCatching {
            store.edit(merged, merged.flatMap { it.distribute(wed, MealSlot.DINNER, 1.0) }, true)
        }.isFailure)
        assertTrue(diary(wed).isEmpty())
        assertEquals(merged.toSet(), diary(tue).toSet())
    }

    @Test fun copyUndoSkipsExactDuplicateAndKeepsSubsequentlyChangedCopies(): Unit = runBlocking {
        val a = save(lunch)
        val b = save(lunch.copy(name = "Coffee"))
        val c = save(lunch.copy(servingGrams = 100.01))
        val original = save(lunch.copy(dateKey = wed.toString()))
        val batch = repo.copyFoodsFromDateTracked(tue.toString(), wed.toString())
        assertEquals(1, batch.skippedDuplicates)
        assertEquals(2, batch.insertedRows.size)
        val newRow = batch.insertedRows.first().copy(calories = 20.0)
        dao.insertFoodLog(newRow)
        assertEquals(1, repo.undoCopiedFoodBatch(batch.insertedIds, batch.insertedRows))
        assertEquals(setOf(original, newRow), diary(wed).toSet())
        assertEquals(setOf(a, b, c), diary(tue).toSet())
    }

    @Test fun plannedWeekSkipsWednesdayAndConcurrentThursdayConfirmationInsertsOnce(): Unit = runBlocking {
        store.schedule(plan)
        assertFalse(store.decide(plan, monday.plusDays(5), MealProgress.EATEN))
        assertTrue(store.decide(plan, wed, MealProgress.SKIPPED))
        assertFalse(store.decide(plan, wed, MealProgress.EATEN))
        assertTrue(diary(wed).isEmpty())
        val decisions = List(2) { async { store.decide(plan, thu, MealProgress.EATEN) } }.awaitAll()
        assertEquals(1, decisions.count { it })
        assertEquals(MealProgress.SKIPPED, readPlan().progress(wed))
        assertEquals(MealProgress.EATEN, readPlan().progress(thu))
        assertEquals(125.125, diary(thu).single().servingGrams, 0.0)
        assertEquals(recipe.caloriesPerServing, diary(thu).single().calories, 0.0)
        assertTrue(readPlan().due(thu.plusWeeks(1)))
        store.stop(plan)
        assertEquals(1, diary(thu).size)
    }

    @Test fun weeklyPreviewScalesYieldSeparatesUnitsAndLeavesFamilyUntouched(): Unit = runBlocking {
        val family = db.familyDao()
        val group = family.insertGroup(FamilyGroupEntity(name = "Test", createdBy = "Test", inviteCode = "123"))
        family.upsertMealPlan(SharedMealPlanEntity(groupId = group, dayOfWeek = "Mon", mealSlot = "LUNCH",
            title = "Family", updatedByName = "Test"))
        val before = family.getAllSharedMealPlansOnce()
        store.schedule(plan)
        val preview = weeklyShopping(listOf(readPlan()), monday)
        assertEquals(3, preview.size)
        assertEquals("625 g", preview.first().quantity)
        assertTrue(dao.getAllGroceryItemsOnce().isEmpty())
        store.decide(plan, wed, MealProgress.SKIPPED)
        assertTrue(runCatching { store.shop(monday, preview) }.isFailure)
        val current = weeklyShopping(listOf(readPlan()), monday)
        assertEquals("500 g", current.first().quantity)
        assertEquals(3, store.shop(monday, current))
        assertEquals(0, store.shop(monday, current))
        val one = dao.getAllGroceryItemsOnce().first()
        repo.setGroceryChecked(one.id, true)
        assertEquals(one.id, repo.takeAndClearCheckedGroceries().single().id)
        assertEquals(2, dao.getAllGroceryItemsOnce().size)
        assertEquals(before, family.getAllSharedMealPlansOnce())
    }

    @Test fun personalDataRoundTripsAndLegacyBackupWithoutOptionalSectionStillRestores(): Unit = runBlocking {
        store.schedule(plan)
        store.decide(plan, wed, MealProgress.SKIPPED)
        val overlay = store.correct(label)
        save(lunch)
        repo.saveFavoriteFood(lunch.asFavorite())
        val json = BackupRestoreManager.exportFullBackupJson(db)
        db.clearAllTables()
        BackupRestoreManager.restoreFullBackupJson(db, json)
        assertEquals(overlay, store.label(label.code))
        assertEquals(MealProgress.SKIPPED, readPlan().progress(wed))
        assertEquals(lunch.missingFields, diary(tue).single().missingFields)
        assertEquals(lunch.barcode, dao.getAllFavoriteFoodsOnce().single().barcode)
        val bad = JSONObject(json)
        bad.getJSONArray("fuelRecords").getJSONObject(0).getJSONObject("value").put("v", 999)
        assertTrue(runCatching { BackupRestoreManager.restoreFullBackupJson(db, bad.toString()) }.isFailure)
        assertEquals(overlay, store.label(label.code))
        val legacy = JSONObject(json).apply { remove("fuelRecords") }
        BackupRestoreManager.restoreFullBackupJson(db, legacy.toString())
        assertTrue(dao.fuelRecords().isEmpty())
        assertEquals(lunch.name, diary(tue).single().name)
    }

    @Test fun renamedSupplementKeepsIdAndCheckInsWaterRemovalAndFastSurviveReopening(): Unit = runBlocking {
        repo.addHabit("Vitamin D", "Supplement", "Daily")
        val item = repo.observeHabits().first().single()
        repo.toggleHabitCompletion(item.id, tue.toString(), false)
        NutritionViewModel(repo).editSupplement(SupplementHabitStatus(item, true, 1), "D3", "Morning")
        val updated = withTimeout(5000) { repo.observeHabits().first { it.single().name == "D3" }.single() }
        assertEquals(item.id, updated.id)
        assertEquals(item.id, repo.observeHabitCompletionsForDate(tue.toString()).first().single().habitId)
        repo.addHydration(tue.toString(), 240)
        repo.addHydration(tue.toString(), 480)
        val pair = repo.observeHydrationForDate(tue.toString()).first()
        repo.deleteHydration(pair.first { it.amountMl == 240 }.id)
        assertEquals(480, repo.observeHydrationForDate(tue.toString()).first().single().amountMl)
        RoomFastingStore(db) { 1000L }.startFasting("16:8", 16)
        val reopened = RoomFastingStore(db) { 3601000L }
        val session = reopened.observeActiveFasting().first()!!
        reopened.endFasting(session.id)
        val result = reopened.observeCompletedFastings().first().single()
        assertEquals(3600000L, result.endedAtEpochMs!! - result.startedAtEpochMs)
        assertNull(reopened.observeActiveFasting().first())
    }

    @Test fun decliningAiProposalsKeepsTargetsDiaryAndShoppingUnchanged(): Unit = runBlocking {
        val profile = NutritionProfileEntity(calorieTarget = 2150)
        repo.saveNutritionProfile(profile)
        save(lunch)
        repo.addGroceryItem("Tea", "1 box")
        val before = dao.getAllGroceryItemsOnce()
        val hub = app.rynpace.github.data.ai.AgentApprovalCoordinator(repo,
            app.rynpace.github.data.preferences.UserPreferencesRepository(ApplicationProvider.getApplicationContext()))
        val meal = hub.enqueueWrite("Fuel", app.rynpace.github.data.ai.PendingWriteActionType.LOG_FOOD,
            "Proposed meal", "Tomorrow", """{"items":[{"name":"Soup","calories":300}]}""")
        val list = hub.enqueueWrite("Fuel", app.rynpace.github.data.ai.PendingWriteActionType.ADD_GROCERY_ITEMS,
            "Shopping", "Tomorrow", """{"items":["Rice"]}""")
        hub.rejectWrite(meal.id)
        hub.rejectWrite(list.id)
        assertTrue(hub.approveWrite(meal.id).isFailure)
        assertTrue(hub.approveWrite(list.id).isFailure)
        assertEquals(1, dao.getAllFoodLogsOnce().size)
        assertEquals(before, dao.getAllGroceryItemsOnce())
        assertEquals(2150, repo.observeConfiguredNutritionProfile().first()!!.calorieTarget)
        listOf(0.0, 0.49, 0.5).forEach { remaining ->
            val result = MacroGapRecommender.recommend(true, 160, 30, remaining)
            assertTrue(result.suggestions.isNotEmpty())
            assertTrue(result.suggestions.all { it.carbsG <= remaining && it.calories <= 160 })
        }
    }

    @Test fun changedSourceCancelsCopyBeforeAnyRowsAreWritten(): Unit = runBlocking {
        save(lunch)
        val preview = repo.previewCopyFoodsFromDate(tue.toString(), wed.toString())
        save(lunch.copy(name = "Late change"))
        assertTrue(runCatching {
            repo.copyFoodsFromDateTracked(tue.toString(), wed.toString(), expected = preview)
        }.isFailure)
        assertTrue(diary(wed).isEmpty())
    }

    @Test fun confirmedAiPortionUsesHistoricalDayAndUserSelectionExactlyOnce(): Unit = runBlocking {
        val hub = app.rynpace.github.data.ai.AgentApprovalCoordinator(repo,
            app.rynpace.github.data.preferences.UserPreferencesRepository(ApplicationProvider.getApplicationContext()))
        val suggested = app.rynpace.github.data.ai.AiParsedFoodItem("Oats", 100.0, 201.5, 4.0, 30.0, 5.0, mealSlot = "DINNER")
        val payload = app.rynpace.github.ui.ai.confirmedMealPayload(listOf(suggested), tue.toString(), MealSlot.LUNCH)
        val write = hub.enqueueWrite("Fuel", app.rynpace.github.data.ai.PendingWriteActionType.LOG_FOOD, "Review", "Lunch", payload)
        assertTrue(dao.getAllFoodLogsOnce().isEmpty())
        hub.approveWrite(write.id).getOrThrow()
        assertTrue(hub.approveWrite(write.id).isFailure)
        val row = dao.getAllFoodLogsOnce().single()
        assertEquals(tue.toString(), row.dateKey)
        assertEquals(MealSlot.LUNCH.key, row.mealSlot)
        assertEquals(201.5, row.calories, 0.0)
    }
}
