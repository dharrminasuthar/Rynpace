package app.rynpace.github

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.rynpace.github.data.CoreMetricRepository
import app.rynpace.github.data.MealSlot
import app.rynpace.github.data.local.CoreMetricDatabase
import app.rynpace.github.data.local.SavedRecipeEntity
import app.rynpace.github.data.network.ScannedFoodProduct
import app.rynpace.github.data.preferences.UserPreferences
import app.rynpace.github.ui.nutrition.NutritionScreen
import app.rynpace.github.ui.nutrition.NutritionViewModel
import app.rynpace.github.ui.theme.CoreMetricTheme
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-mdpi")
class FuelJourneyTest {
    @get:Rule val ui = createComposeRule()
    private lateinit var db: CoreMetricDatabase
    private lateinit var vm: NutritionViewModel
    private val day = "2026-02-03"

    @Before fun setup() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(),
            CoreMetricDatabase::class.java).allowMainThreadQueries().build()
        vm = NutritionViewModel(CoreMetricRepository(db, FakeOpenFoodFactsApi()), searchFoodsFetcher = {
            Result.success(listOf(ScannedFoodProduct("0001234567", "Blue oats", "Example", 40.0, 100.0, 5.0, 10.0, 2.0)))
        })
        vm.selectDate(day)
    }

    @After fun close() {
        val scope = vm.viewModelScope
        scope.cancel()
        ui.waitUntil(15000) {
            ShadowLooper.idleMainLooper()
            scope.coroutineContext.job.isCompleted
        }
        db.close()
    }

    private fun show(): StateRestorationTester {
        val restoration = StateRestorationTester(ui)
        restoration.setContent {
            CoreMetricTheme(dynamicColor = false) {
                NutritionScreen(vm, UserPreferences(), {}, {})
            }
        }
        ui.waitUntil(10000) {
            ShadowLooper.idleMainLooper()
            vm.uiState.value.dateKey == day
        }
        return restoration
    }

    @Test fun historicalLunchRetainsQueryAndPortionThroughBackAndSavedStateThenWritesOnce() {
        val restoration = show()
        ui.onNodeWithTag("nutrition_diary_list").performScrollToNode(hasTestTag("search_foods_button"))
        ui.onNodeWithTag("search_foods_button").performClick()
        ui.onNodeWithTag("search_meal_slot_chip_lunch").performClick()
        ui.onNodeWithTag("food_search_input").performTextInput("oats")
        ui.onNodeWithTag("food_search_input").performImeAction()
        ui.onNodeWithText("Blue oats").performClick()
        ui.onNodeWithTag("scanned_portion").performScrollTo().performTextReplacement("62.25")
        ui.onNodeWithContentDescription("Back to results").performScrollTo().performClick()
        ui.onNodeWithTag("food_search_input").assertTextContains("oats")
        ui.onNodeWithText("Blue oats").performClick()
        restoration.emulateSavedInstanceStateRestore()
        ui.onNodeWithTag("scanned_portion").assertTextContains("62.25")
        ui.onNodeWithTag("scanner_meal_slot_chip_lunch").assertIsSelected()
        ui.onNodeWithTag("confirm_scanned_food_button").performScrollTo().performClick()
        ui.waitUntil(10000) {
            ShadowLooper.idleMainLooper()
            vm.uiState.value.foodLogs.isNotEmpty()
        }
        val item = runBlocking { db.nutritionDao().getAllFoodLogsOnce().single() }
        assertEquals(MealSlot.LUNCH.key, item.mealSlot)
        assertEquals(day, item.dateKey)
        assertEquals(62.25, item.servingGrams, 0.0)
        assertEquals(62.25, item.calories, 1e-9)
    }

    @Test fun planAndCancelShoppingNeverWriteToIntakeOrShopping() {
        runBlocking { db.nutritionDao().upsertRecipe(SavedRecipeEntity(name = "Oats", servings = 4,
            ingredientsSummary = "400 g oats", servingGrams = 120.0, caloriesPerServing = 300.0,
            proteinPerServingG = 10.0, carbsPerServingG = 45.0, fatPerServingG = 5.0)) }
        show()
        ui.onNodeWithTag("fuel_tab_3").performClick()
        ui.onNodeWithTag("plan_add").performScrollTo().performClick()
        ui.onNodeWithText("Weekdays").performScrollTo().performClick()
        ui.onNodeWithText("Schedule").performScrollTo().performClick()
        ui.waitUntil(10000) {
            ShadowLooper.idleMainLooper()
            vm.fuelRecords.value.isNotEmpty()
        }
        ui.onNodeWithText("Preview weekly shopping").performScrollTo().performClick()
        ui.onNodeWithText("Add oats · 400 g").assertExists()
        ui.onNodeWithText("Apply changes").assertIsEnabled()
        ui.onNodeWithText("Cancel").performClick()
        runBlocking {
            assertTrue(db.nutritionDao().getAllFoodLogsOnce().isEmpty())
            assertTrue(db.nutritionDao().getAllGroceryItemsOnce().isEmpty())
        }
        listOf(4, 2, 1, 0).forEach {
            ui.onNodeWithTag("fuel_tab").performScrollToNode(hasTestTag("fuel_tab_$it"))
            ui.onNodeWithTag("fuel_tab_$it").performClick().assertIsSelected()
        }
    }

    @Test fun deniedCameraManualLookupPreservesZeroPrefixAndOffersCorrection() {
        val application = ApplicationProvider.getApplicationContext<android.app.Application>()
        org.robolectric.Shadows.shadowOf(application).denyPermissions(android.Manifest.permission.CAMERA)
        show()
        ui.onNodeWithTag("nutrition_diary_list").performScrollToNode(hasTestTag("search_foods_button"))
        ui.onNodeWithTag("search_foods_button").performClick()
        ui.onNodeWithTag("scan_barcode_button").performClick()
        ui.onNodeWithTag("manual_barcode_input").performScrollTo().performTextInput("0001212121")
        ui.onNodeWithTag("lookup_barcode_button").performScrollTo().performClick()
        ui.waitUntil(10000) {
            ShadowLooper.idleMainLooper()
            vm.barcodeState.value is app.rynpace.github.ui.nutrition.BarcodeLookupState.Error
        }
        val error = vm.barcodeState.value as app.rynpace.github.ui.nutrition.BarcodeLookupState.Error
        assertEquals("0001212121", error.barcode)
        ui.onNodeWithTag("barcode_lookup_error_card").assertExists()
        ui.onNodeWithTag("correct_label").performScrollTo().performClick()
        ui.onNodeWithText("My label · 0001212121").assertExists()
        ui.onNodeWithText("Cancel").performClick()
        assertTrue(runBlocking { db.nutritionDao().fuelRecords().isEmpty() })
    }
}
