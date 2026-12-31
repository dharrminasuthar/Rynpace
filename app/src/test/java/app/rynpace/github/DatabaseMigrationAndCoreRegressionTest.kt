package app.rynpace.github

import android.app.Service
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.rynpace.github.data.CoreMetricRepository
import app.rynpace.github.data.ai.BridgeHttpResponse
import app.rynpace.github.data.ai.CoreMetricBridgeService
import app.rynpace.github.data.ai.CoreMetricCloudTunnelClient
import app.rynpace.github.data.local.CoreMetricDatabase
import app.rynpace.github.data.platform.HealthConnectManager
import app.rynpace.github.data.platform.StepSensorManager
import app.rynpace.github.data.preferences.UserPreferencesRepository
import app.rynpace.github.ui.settings.OnboardingPermissionsScreen
import app.rynpace.github.ui.settings.OnboardingResult
import app.rynpace.github.ui.theme.CoreMetricTheme
import app.rynpace.github.ui.wellness.WellnessViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DatabaseMigrationAndCoreRegressionTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun issue255_tunnelShutdownDoesNotKillInjectedSharedOkHttpClient() {
        val sharedClient = OkHttpClient.Builder().build()
        val tunnel = CoreMetricCloudTunnelClient(
            requestDispatcher = { BridgeHttpResponse(200, "application/json", "{}") },
            onAudit = { _, _, _ -> },
            baseHttpClient = sharedClient
        )

        tunnel.shutdown()

        assertFalse(
            "Shared OkHttpClient executor must stay alive after tunnel shutdown",
            sharedClient.dispatcher.executorService.isShutdown
        )
        sharedClient.dispatcher.executorService.shutdown()
    }

    @Test
    fun issue257_databaseMetadataTracksSchemaVersion18() {
        assertEquals(18, CoreMetricDatabase.LATEST_SCHEMA_VERSION)
        assertTrue(18 in CoreMetricDatabase.EXPORTED_SCHEMA_VERSIONS)
        assertTrue(
            "Direct v1 -> v12 migration should exist to avoid 11x redundant DDL sweeps",
            CoreMetricDatabase.ALL_MIGRATIONS.any { it.startVersion == 1 && it.endVersion == 12 }
        )
        assertTrue(
            "MIGRATION_16_17 must be registered",
            CoreMetricDatabase.ALL_MIGRATIONS.any { it.startVersion == 16 && it.endVersion == 17 }
        )
        assertTrue(
            "MIGRATION_17_18 must be registered",
            CoreMetricDatabase.ALL_MIGRATIONS.any { it.startVersion == 17 && it.endVersion == 18 }
        )
    }

    @Test
    fun issue260_bridgeServiceReturnsStartNotStickyAndHasPrivateStopNotification() {
        val controller = Robolectric.buildService(app.rynpace.github.data.ai.CoreMetricBridgeService::class.java).create()
        val service = controller.get()
        try {
            val startIntent = Intent(context, app.rynpace.github.data.ai.CoreMetricBridgeService::class.java).apply {
                action = "com.example.data.ai.ACTION_BRIDGE_START"
                putExtra("extra_endpoint_label", "http://127.0.0.1:8787/mcp")
            }
            val startMode = service.onStartCommand(startIntent, 0, 1)
            assertEquals(Service.START_NOT_STICKY, startMode)

            val notification = shadowOf(service).lastForegroundNotification
            assertNotNull(notification)
            assertEquals(NotificationCompat.VISIBILITY_PRIVATE, notification.visibility)
            assertTrue(
                "Bridge foreground notification must expose an explicit Stop action",
                notification.actions?.any { it.title?.toString()?.equals("Stop", ignoreCase = true) == true } == true
            )
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun issue263_addAndCompleteHabitPersistsHabitAndTodayCompletionAtomically() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, CoreMetricDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = CoreMetricRepository(db, FakeOpenFoodFactsApi())
            val dateKey = "2026-12-28"
            val habitId = repo.addAndCompleteHabit(
                name = "Creatine 5g",
                category = "Supplements",
                targetLabel = "Daily",
                dateKey = dateKey
            )
            assertNotNull(habitId)
            val habits = repo.observeHabits().first()
            assertEquals(1, habits.size)
            assertEquals("Creatine 5g", habits.first().name)
            val completions = repo.observeHabitCompletionsForDate(dateKey).first()
            assertEquals(1, completions.size)
            assertEquals(habitId, completions.first().habitId)
        } finally {
            db.close()
        }
    }

    @Test
    fun issue253_onboardingPrimaryCtaSavesEnteredProfileWithoutSixCheckboxes() {
        var captured: OnboardingResult? = null
        composeRule.setContent {
            CoreMetricTheme(darkTheme = true, dynamicColor = false) {
                OnboardingPermissionsScreen(
                    onFinishOnboarding = { captured = it }
                )
            }
        }

        composeRule.onNodeWithTag("choose_goal").performScrollTo().performClick()
        composeRule.onNodeWithTag("onboarding_next_button").performClick()
        composeRule.onNodeWithTag("onboarding_next_button").performClick()
        composeRule.onNodeWithTag("onboarding_next_button").performClick()
        composeRule.onNodeWithTag("onboarding_start_without_perms_button").performClick()

        assertNotNull(captured)
        assertFalse(
            "Primary CTA on Step 4 must persist user targets instead of silently discarding them",
            captured!!.skippedProfile
        )
    }

    @Test
    fun issue256_wellnessViewModelStopsHardwareSensorCleanlyOnBackground() {
        val db = Room.inMemoryDatabaseBuilder(context, CoreMetricDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = CoreMetricRepository(db, FakeOpenFoodFactsApi())
            val vm = WellnessViewModel(
                repository = repo,
                stepSensorManager = StepSensorManager(context),
                healthConnectManager = HealthConnectManager(context),
                prefsRepo = UserPreferencesRepository(context)
            )
            vm.setHardwareStepTrackingActive(true)
            vm.setHardwareStepTrackingActive(false)
        } finally {
            db.close()
        }
    }

    @Test
    fun sprint3_v18PersistsFoodLogNutrientsAndOfflineBarcodeCache() = kotlinx.coroutines.runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, CoreMetricDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            var failNetwork = false
            val toggleApi = object : app.rynpace.github.data.network.OpenFoodFactsApi {
                override suspend fun getProductByBarcode(barcode: String, fields: String): app.rynpace.github.data.network.OpenFoodFactsResponse {
                    if (failNetwork) throw java.io.IOException("Offline")
                    return app.rynpace.github.data.network.OpenFoodFactsResponse(
                        status = 1,
                        code = barcode,
                        product = app.rynpace.github.data.network.OpenFoodFactsProduct(
                            code = barcode,
                            productName = "Wild Sockeye Salmon",
                            brands = "Nordic Catch",
                            servingQuantity = 150.0,
                            servingQuantityUnit = "g",
                            nutriments = app.rynpace.github.data.network.OpenFoodFactsNutriments(
                                energyKcal100g = 168.0,
                                proteins100g = 22.0,
                                carbohydrates100g = 0.0,
                                fat100g = 8.0
                            )
                        )
                    )
                }

                override suspend fun findHealthierAlternatives(
                    categoryTag: String,
                    grades: String,
                    sortBy: String,
                    pageSize: Int,
                    fields: String
                ) = app.rynpace.github.data.network.OpenFoodFactsSearchResponse()

                override suspend fun searchProducts(
                    query: String,
                    searchSimple: Int,
                    action: String,
                    json: Int,
                    pageSize: Int,
                    fields: String
                ) = app.rynpace.github.data.network.OpenFoodFactsSearchResponse()
            }

            val repo = CoreMetricRepository(db, toggleApi)
            val foodId = repo.addFoodLog(
                app.rynpace.github.data.local.FoodLogEntity(
                    dateKey = "2026-12-31",
                    mealSlot = "DINNER",
                    name = "Salmon",
                    servingGrams = 150.0,
                    calories = 312.0,
                    proteinG = 30.0,
                    carbsG = 0.0,
                    fatG = 19.5
                )
            )
            val nutrients = db.nutritionDao().getFoodLogNutrientsByFoodIds(listOf(foodId))
            org.junit.Assert.assertEquals(1, nutrients.size)
            org.junit.Assert.assertTrue("Expected persisted omega-3 > 3.0g", nutrients.first().omega3G > 3.0)
            org.junit.Assert.assertTrue("Expected persisted leucine > 2000mg", nutrients.first().leucineMg > 2000.0)

            val online = repo.lookupBarcode("737628064502").getOrThrow()
            org.junit.Assert.assertEquals("Wild Sockeye Salmon", online.name)

            failNetwork = true
            val cachedOffline = repo.lookupBarcode("737628064502").getOrThrow()
            org.junit.Assert.assertEquals("Wild Sockeye Salmon", cachedOffline.name)
            org.junit.Assert.assertEquals(22.0, cachedOffline.proteinPer100g, 0.01)
        } finally {
            db.close()
        }
    }
}
