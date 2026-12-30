package app.rynpace.github

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.rynpace.github.data.ActivityLevel
import app.rynpace.github.data.BiologicalSex
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.CoreMetricRepository
import app.rynpace.github.data.FitnessGoal
import app.rynpace.github.data.MealSlot
import app.rynpace.github.data.local.CoreMetricDatabase
import app.rynpace.github.data.local.FoodLogEntity
import app.rynpace.github.data.local.MobilityRomLogEntity
import app.rynpace.github.data.local.SharedWorkoutGoalEntity
import app.rynpace.github.data.network.BarcodeLookupException
import app.rynpace.github.data.network.BarcodeLookupFailureReason
import app.rynpace.github.data.network.OpenFoodFactsApi
import app.rynpace.github.data.preferences.LengthUnit
import app.rynpace.github.data.preferences.ProgressUnitFormatter
import app.rynpace.github.data.preferences.StreakPauseCodec
import app.rynpace.github.data.preferences.StreakPauseWindow
import app.rynpace.github.data.preferences.UnitFormatters
import app.rynpace.github.data.preferences.UserPreferencesRepository
import app.rynpace.github.data.preferences.WaterUnit
import app.rynpace.github.data.preferences.WeightUnit
import app.rynpace.github.ui.family.FamilyViewModel
import app.rynpace.github.ui.nutrition.BarcodeScannerSessionController
import app.rynpace.github.ui.nutrition.CalorieCalculatorHelper
import app.rynpace.github.ui.nutrition.NutritionViewModel
import app.rynpace.github.ui.settings.OnboardingUnitStepper
import app.rynpace.github.ui.wellness.MobilityRomSeriesAnalyzer
import app.rynpace.github.ui.workout.BarbellPlateCalculatorMath
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * Comprehensive regression tests covering Batch 4 P1 issues:
 * #9, #10, #20, #26, #97, #103, #106, #107, #116, #126.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CoreMetricP1Batch4RegressionTest {

    private lateinit var context: Context
    private lateinit var db: CoreMetricDatabase
    private lateinit var repository: CoreMetricRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, CoreMetricDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = CoreMetricRepository(db, FakeOpenFoodFactsApi())
    }

    @After
    fun tearDown() {
        db.close()
    }

    // =========================================================================
    // #9 — Prevent accidental duplicate meals when copying a day
    // =========================================================================

    @Test
    fun issue09_copyYesterday_singleFlightPreventsDoubleBatchAndOverlapPreviewAndUndoWork() = runBlocking {
        val yesterday = "2026-04-10"
        val today = "2026-04-11"
        repository.addFoodLog(
            FoodLogEntity(
                dateKey = yesterday,
                mealSlot = MealSlot.BREAKFAST.key,
                name = "Greek Yogurt",
                brand = "Fage",
                servingGrams = 170.0,
                calories = 100.0,
                proteinG = 18.0,
                carbsG = 5.0,
                fatG = 0.0
            )
        )
        repository.addFoodLog(
            FoodLogEntity(
                dateKey = yesterday,
                mealSlot = MealSlot.LUNCH.key,
                name = "Chicken Bowl",
                brand = "Home",
                servingGrams = 350.0,
                calories = 520.0,
                proteinG = 45.0,
                carbsG = 52.0,
                fatG = 14.0
            )
        )
        // Intentional pre-existing meal on today that should NOT be touched by copy/undo
        val preexistingId = repository.addFoodLog(
            FoodLogEntity(
                dateKey = today,
                mealSlot = MealSlot.SNACKS.key,
                name = "Espresso",
                servingGrams = 60.0,
                calories = 5.0,
                proteinG = 0.0,
                carbsG = 0.0,
                fatG = 0.0
            )
        )

        val vm = NutritionViewModel(repository)

        // Rapid concurrent copy-breakfast taps execute only once
        val results = listOf(
            async { vm.requestCopyFromDateSuspend(yesterday, today, MealSlot.BREAKFAST.key) },
            async { vm.requestCopyFromDateSuspend(yesterday, today, MealSlot.BREAKFAST.key) }
        ).awaitAll()
        assertEquals(1, results.count { it != null && it.insertedIds.isNotEmpty() })
        assertEquals(2, repository.observeFoodLogsForDate(today).first().size)

        // Now copy the FULL day: Breakfast overlaps, Lunch is non-overlapping -> triggers overlap preview!
        val overlapResult = vm.requestCopyFromDateSuspend(yesterday, today, mealSlot = null)
        assertNull("Full-day copy with overlap must wait for user confirmation", overlapResult)
        val preview = vm.pendingCopyPreview.value
        assertNotNull(preview)
        assertEquals(1, preview!!.overlappingItems.size)
        assertEquals("Greek Yogurt", preview.overlappingItems.first().name)
        assertEquals(1, preview.newItems.size)
        assertEquals("Chicken Bowl", preview.newItems.first().name)

        // Confirm "Copy New Only" (skip overlapping Breakfast, copy only Lunch)
        val confirmedBatch = vm.confirmPendingCopySuspend(includeOverlapping = false)
        assertNotNull(confirmedBatch)
        assertEquals(1, confirmedBatch!!.insertedIds.size)
        assertEquals(1, confirmedBatch.skippedDuplicates)
        val afterCopy = repository.observeFoodLogsForDate(today).first()
        assertEquals(3, afterCopy.size)
        assertEquals(625.0, afterCopy.sumOf { it.calories }, 0.01)

        // Undo removes ONLY the last copied batch (Chicken Bowl), preserving pre-existing Espresso & earlier Breakfast
        val undoneCount = vm.undoLastCopyBatchSuspend()
        assertEquals(1, undoneCount)
        val afterUndo = repository.observeFoodLogsForDate(today).first()
        assertEquals(2, afterUndo.size)
        assertTrue(afterUndo.any { it.id == preexistingId && it.name == "Espresso" })
        assertTrue(afterUndo.any { it.name == "Greek Yogurt" })
        assertFalse(afterUndo.any { it.name == "Chicken Bowl" })
        assertEquals(105.0, afterUndo.sumOf { it.calories }, 0.01)

        // Intentional duplicate copy via includeOverlapping=true still works when user confirms it
        assertNull(vm.requestCopyFromDateSuspend(yesterday, today, MealSlot.BREAKFAST.key))
        val intentionalDupBatch = vm.confirmPendingCopySuspend(includeOverlapping = true)
        assertNotNull(intentionalDupBatch)
        assertEquals(1, intentionalDupBatch!!.insertedIds.size)
        assertEquals(2, repository.observeFoodLogsForDate(today).first().count { it.name == "Greek Yogurt" })
    }

    // =========================================================================
    // #10 — Let users undo a deleted food entry
    // =========================================================================

    @Test
    fun issue10_deleteFoodUndo_restoresFullScannedEntryExactlyOnceAndRespectsExpiryAndMultipleDeletes() = runBlocking {
        val today = "2026-04-12"
        val scannedId = repository.addFoodLog(
            FoodLogEntity(
                dateKey = today,
                mealSlot = MealSlot.DINNER.key,
                name = "Wild Salmon Fillet",
                brand = "Nordic Catch",
                barcode = "737628064502",
                servingGrams = 185.5,
                calories = 385.0,
                proteinG = 42.3,
                carbsG = 0.0,
                fatG = 23.1,
                fiberG = 0.0,
                sugarG = 0.0,
                satFatG = 4.2,
                sodiumMg = 115.0,
                vitaminDMcg = 18.4,
                vitaminB12Mcg = 5.6,
                potassiumMg = 680.0,
                healthScore = 92,
                imageUrl = "https://example.com/salmon.jpg"
            )
        )
        val secondId = repository.addFoodLog(
            FoodLogEntity(
                dateKey = today,
                mealSlot = MealSlot.SNACKS.key,
                name = "Almonds",
                servingGrams = 28.0,
                calories = 164.0,
                proteinG = 6.0,
                carbsG = 6.0,
                fatG = 14.0
            )
        )

        val vm = NutritionViewModel(repository)
        vm.deleteUndoWindowMs = 200L

        val pending1 = vm.deleteFoodSuspend(scannedId)
        assertNotNull(pending1)
        val pending2 = vm.deleteFoodSuspend(secondId)
        assertNotNull(pending2)
        assertEquals(0, repository.observeFoodLogsForDate(today).first().size)
        assertEquals(2, vm.pendingDeletedFoods.value.size)

        // Undo the scanned salmon entry; rapid double-undo must NOT create duplicates
        val firstUndo = vm.undoFoodDeletionSuspend(pending1!!.token)
        val secondUndo = vm.undoFoodDeletionSuspend(pending1.token)
        assertTrue(firstUndo)
        assertFalse("Second undo of same deletion token must be a no-op", secondUndo)

        val restoredList = repository.observeFoodLogsForDate(today).first()
        assertEquals(1, restoredList.size)
        val restored = restoredList.single()
        assertEquals(today, restored.dateKey)
        assertEquals(MealSlot.DINNER.key, restored.mealSlot)
        assertEquals("Wild Salmon Fillet", restored.name)
        assertEquals("Nordic Catch", restored.brand)
        assertEquals("737628064502", restored.barcode)
        assertEquals(185.5, restored.servingGrams, 0.001)
        assertEquals(385.0, restored.calories, 0.001)
        assertEquals(42.3, restored.proteinG, 0.001)
        assertEquals(18.4, restored.vitaminDMcg, 0.001)
        assertEquals(92, restored.healthScore)

        // Wait for second pending deletion's undo window to expire -> remains deleted and cannot be undone
        delay(320L)
        org.robolectric.shadows.ShadowLooper.idleMainLooper(350, java.util.concurrent.TimeUnit.MILLISECONDS)
        assertTrue(vm.pendingDeletedFoods.value.isEmpty())
        assertFalse(vm.undoFoodDeletionSuspend(pending2!!.token))
        assertEquals(1, repository.observeFoodLogsForDate(today).first().size)
    }

    // =========================================================================
    // #20 & #26 — Progress unit formatting contract + no hardcoded kg labels
    // =========================================================================

    @Test
    fun issue20_issue26_progressUnitFormatter_metricAndImperialNoDoubleConversion() {
        val metric = ProgressUnitFormatter(WeightUnit.KG, LengthUnit.CM)
        val imperial = ProgressUnitFormatter(WeightUnit.LB, LengthUnit.IN)

        // Canonical 100 kg converted once -> 100.0 kg in metric, 220.5 lb in imperial
        val metricDisplay = metric.convertWeightFromKg(100.0)
        val imperialDisplay = imperial.convertWeightFromKg(100.0)
        assertEquals(100.0, metricDisplay, 0.001)
        assertEquals(220.462262, imperialDisplay, 0.001)

        assertEquals("Peak 100.0 kg", metric.formatPeakCaption(metricDisplay))
        assertEquals("Latest 100.0 kg", metric.formatLatestCaption(metricDisplay))
        assertEquals("Peak 220.5 lb", imperial.formatPeakCaption(imperialDisplay))
        assertEquals("Latest 220.5 lb", imperial.formatLatestCaption(imperialDisplay))
        assertFalse(imperial.formatPeakCaption(imperialDisplay).contains("kg"))
        assertFalse(imperial.formatLatestCaption(imperialDisplay).contains("kg"))

        // Headings & accessible summaries match active unit
        assertEquals("Strength Progression (Est. 1RM lb)", imperial.strengthChartHeading())
        assertEquals("Weight Trend (lb)", imperial.weightTrendHeading())
        assertEquals("Recent Training Volume (lb)", imperial.volumeChartHeading())
        assertEquals("39.4 in", imperial.formatLengthFromCm(100.0))
        assertEquals("100.0 cm", metric.formatLengthFromCm(100.0))

        // Already-converted volume formatting never converts twice (1000 kg -> 2204.6 lb -> "2.2k lb", NOT 4.9k lb)
        val volDisplayLb = imperial.convertWeightFromKg(1000.0)
        assertEquals("2.2k lb", imperial.formatAlreadyConvertedVolume(volDisplayLb))
        assertEquals("1.0k kg", metric.formatVolumeFromKg(1000.0))
    }

    // =========================================================================
    // #97 — Honor measurement preferences in calculators and onboarding controls
    // =========================================================================

    @Test
    fun issue97_calculatorsAndOnboarding_honorImperialAndMetricWithoutDrift() {
        // 1) BarbellPlateCalculatorMath: 100 kg in LB mode must be 220.5 lb (NOT hardcoded 185 lb)
        assertEquals(100.0, BarbellPlateCalculatorMath.initialTargetDisplay(100.0, WeightUnit.KG), 0.01)
        assertEquals(220.5, BarbellPlateCalculatorMath.initialTargetDisplay(100.0, WeightUnit.LB), 0.01)
        assertEquals(45.0, BarbellPlateCalculatorMath.defaultBarDisplay(20.0, WeightUnit.LB), 0.01)
        assertEquals(35.0, BarbellPlateCalculatorMath.defaultBarDisplay(15.0, WeightUnit.LB), 0.01)
        assertEquals(25.0, BarbellPlateCalculatorMath.defaultBarDisplay(10.0, WeightUnit.LB), 0.01)

        // 2) CalorieCalculatorHelper: preserves fractional precision & canonical values when unedited
        assertEquals("74.6", CalorieCalculatorHelper.formatWeightInput(74.6, WeightUnit.KG))
        assertEquals("164.5", CalorieCalculatorHelper.formatWeightInput(74.6, WeightUnit.LB))
        assertEquals("175.5", CalorieCalculatorHelper.formatHeightInput(175.5, LengthUnit.CM))
        assertEquals("69.1", CalorieCalculatorHelper.formatHeightInput(175.5, LengthUnit.IN))

        // Unedited save preserves exact canonical 74.63 kg and 175.48 cm with zero rounding drift
        assertEquals(
            74.63,
            CalorieCalculatorHelper.resolveCanonicalWeightKg("164.5", wasEdited = false, originalWeightKg = 74.63, weightUnit = WeightUnit.LB)!!,
            0.0001
        )
        assertEquals(
            175.48,
            CalorieCalculatorHelper.resolveCanonicalHeightCm("69.1", wasEdited = false, originalHeightCm = 175.48, lengthUnit = LengthUnit.IN)!!,
            0.0001
        )

        // Decimal-comma imperial input converts accurately and rejects invalid/out-of-range inputs
        val parsedLbToKg = CalorieCalculatorHelper.resolveCanonicalWeightKg(
            rawInput = "180,5",
            wasEdited = true,
            originalWeightKg = 74.0,
            weightUnit = WeightUnit.LB
        )
        assertNotNull(parsedLbToKg)
        assertEquals(UnitFormatters.displayToKg(180.5, WeightUnit.LB), parsedLbToKg!!, 0.001)
        assertNull(CalorieCalculatorHelper.resolveCanonicalWeightKg("", true, 74.0, WeightUnit.LB))
        assertNull(CalorieCalculatorHelper.resolveCanonicalWeightKg("9999", true, 74.0, WeightUnit.LB))
        assertTrue(CalorieCalculatorHelper.formatWaterPreview(2500, WaterUnit.OZ).contains("fl oz"))
        assertTrue(CalorieCalculatorHelper.formatWaterPreview(2500, WaterUnit.ML).contains("mL"))

        // Switching units with unchanged canonical biometrics produces identical derived targets
        val metricTargets = CoreMetricDomain.calculateTargets(74.6, 175.5, 29, BiologicalSex.MALE, ActivityLevel.MODERATE, FitnessGoal.MAINTAIN)
        val imperialRoundTripW = CalorieCalculatorHelper.resolveCanonicalWeightKg("164.5", false, 74.6, WeightUnit.LB)!!
        val imperialRoundTripH = CalorieCalculatorHelper.resolveCanonicalHeightCm("69.1", false, 175.5, LengthUnit.IN)!!
        val imperialTargets = CoreMetricDomain.calculateTargets(imperialRoundTripW, imperialRoundTripH, 29, BiologicalSex.MALE, ActivityLevel.MODERATE, FitnessGoal.MAINTAIN)
        assertEquals(metricTargets, imperialTargets)

        // 3) OnboardingUnitStepper: imperial steps by exactly 1 inch and 1 lb; metric by 1 cm and 0.5 kg
        val startHeightCm = 69 * 2.54 // 5'9"
        val nextImperialHeight = OnboardingUnitStepper.stepHeightCm(startHeightCm, +1, useImperial = true)
        assertEquals(70, kotlin.math.round(nextImperialHeight / 2.54).toInt()) // 5'10" on single tap!
        val nextMetricHeight = OnboardingUnitStepper.stepHeightCm(175.0, +1, useImperial = false)
        assertEquals(176.0, nextMetricHeight, 0.001)

        val startWeightKg = UnitFormatters.displayToKg(165.0, WeightUnit.LB)
        val nextImperialWeight = OnboardingUnitStepper.stepWeightKg(startWeightKg, +1, useImperial = true)
        assertEquals(166.0, UnitFormatters.kgToDisplay(nextImperialWeight, WeightUnit.LB), 0.01)
        val nextMetricGoalWeight = OnboardingUnitStepper.stepWeightKg(74.0, -1, useImperial = false, minKg = 38.0, maxKg = 170.0)
        assertEquals(73.5, nextMetricGoalWeight, 0.001)
    }

    // =========================================================================
    // #103 — Retain earned streaks when users resume after a planned pause
    // =========================================================================

    @Test
    fun issue103_plannedStreakPause_retainsEarnedStreakOnReturnAndBreaksOnMissedDays() {
        val logged3Days = setOf("2025-12-29", "2025-12-30", "2025-12-31")
        val twoDayPause = listOf(StreakPauseWindow(startDateKey = "2026-01-01", endDateKey = "2026-01-02", reason = "Travel"))

        // During pause: streak remains 3 (no unearned completions added for paused days)
        assertEquals(
            3,
            CoreMetricDomain.computeConsecutiveStreak(
                loggedDates = logged3Days,
                anchorDateKey = "2026-01-02",
                pauseWindows = twoDayPause
            )
        )

        // Timely return on first day after pause across year boundary -> streak becomes 4!
        assertEquals(
            4,
            CoreMetricDomain.computeConsecutiveStreak(
                loggedDates = logged3Days + "2026-01-03",
                anchorDateKey = "2026-01-03",
                pauseWindows = twoDayPause
            )
        )

        // Early return during pause (logs on 2026-01-02) -> counts logged day, bridges 2026-01-01 -> streak becomes 4!
        assertEquals(
            4,
            CoreMetricDomain.computeConsecutiveStreak(
                loggedDates = logged3Days + "2026-01-02",
                anchorDateKey = "2026-01-02",
                pauseWindows = twoDayPause
            )
        )

        // Missed return: user skips unpaused 2026-01-03, then logs 2026-01-04 -> prior streak broken, new streak = 1
        assertEquals(
            1,
            CoreMetricDomain.computeConsecutiveStreak(
                loggedDates = logged3Days + "2026-01-04",
                anchorDateKey = "2026-01-04",
                pauseWindows = twoDayPause
            )
        )

        // Missed return checked without logging on 2026-01-04 -> streak = 0
        assertEquals(
            0,
            CoreMetricDomain.computeConsecutiveStreak(
                loggedDates = logged3Days,
                anchorDateKey = "2026-01-04",
                pauseWindows = twoDayPause
            )
        )

        // Ending a pause early retains already-elapsed paused days while dropping future unused days
        val trimmed = StreakPauseCodec.endPauseEarly(
            existing = listOf(StreakPauseWindow("2026-01-01", "2026-01-05", "Rest")),
            todayDateKey = "2026-01-03"
        )
        assertEquals(1, trimmed.size)
        assertEquals("2026-01-01", trimmed.first().startDateKey)
        assertEquals("2026-01-02", trimmed.first().endDateKey)

        // Repository + UserPreferencesRepository integration
        runBlocking {
            val prefsRepo = UserPreferencesRepository(context)
            prefsRepo.setStreakPause("Travel", untilDateKey = "2026-01-02", startDateKey = "2026-01-01")
            val prefs = prefsRepo.preferencesFlow.first()
            assertTrue(prefs.streakPauseWindows.any { it.startDateKey == "2026-01-01" && it.endDateKey == "2026-01-02" })
            prefsRepo.clearStreakPause(todayDateKey = "2026-01-03")
            val afterClear = prefsRepo.preferencesFlow.first()
            assertEquals("", afterClear.streakPauseReason)
            assertTrue(afterClear.streakPauseWindows.any { it.startDateKey == "2026-01-01" && it.endDateKey == "2026-01-02" })
        }
    }

    // =========================================================================
    // #106 — Camera binding recovery & reliable barcode analysis disposal
    // =========================================================================

    @Test
    fun issue106_barcodeScannerSessionController_disposesSafelyClosesProxyOnceAndGatesTorch() {
        val scannerCloseCount = AtomicInteger(0)
        val executorShutdownCount = AtomicInteger(0)
        val unbindCount = AtomicInteger(0)

        val controller = BarcodeScannerSessionController(
            onCloseScanner = { scannerCloseCount.incrementAndGet() },
            onShutdownExecutor = { executorShutdownCount.incrementAndGet() }
        )

        // Flash gating when device lacks flash unit
        controller.updateFlashCapability(false)
        assertFalse(controller.canEnableTorch(true))
        controller.updateFlashCapability(true)
        assertTrue(controller.canEnableTorch(true))

        // 1) Frame throws synchronously during handoff -> proxy still closed exactly once
        val throwingProxyClosed = AtomicInteger(0)
        runCatching {
            controller.dispatchFrame(
                enabled = true,
                closeProxy = { throwingProxyClosed.incrementAndGet() },
                processFrame = { throw IllegalStateException("Simulated ML Kit failure") }
            )
        }
        assertEquals(1, throwingProxyClosed.get())

        // 2) In-flight frame completes AFTER dispose() -> scanner closes ONLY after frame releases, proxy closed once
        val inFlightProxyClosed = AtomicInteger(0)
        val pendingCompletion = AtomicReference<(() -> Unit)?>(null)
        controller.dispatchFrame(
            enabled = true,
            closeProxy = { inFlightProxyClosed.incrementAndGet() },
            processFrame = { onComplete -> pendingCompletion.set(onComplete) }
        )

        // Dispose while frame is in flight
        controller.dispose { unbindCount.incrementAndGet() }
        assertEquals(1, unbindCount.get())
        assertEquals(1, executorShutdownCount.get())
        assertEquals(0, scannerCloseCount.get()) // MUST wait for in-flight frame!
        assertFalse(controller.canEnableTorch(true))

        // New frame arriving after dispose is immediately closed and dropped
        val postDisposeProxyClosed = AtomicInteger(0)
        var processedPostDispose = false
        controller.dispatchFrame(
            enabled = true,
            closeProxy = { postDisposeProxyClosed.incrementAndGet() },
            processFrame = { processedPostDispose = true }
        )
        assertFalse(processedPostDispose)
        assertEquals(1, postDisposeProxyClosed.get())

        // Complete the in-flight frame (even if invoked twice, proxy and scanner each close ONCE)
        pendingCompletion.get()!!.invoke()
        pendingCompletion.get()!!.invoke()
        assertEquals(1, inFlightProxyClosed.get())
        assertEquals(1, scannerCloseCount.get())
    }

    // =========================================================================
    // #107 — Open Food Facts response variants & missing barcodes distinctly
    // =========================================================================

    @Test
    fun issue107_openFoodFacts_parsesLenientVariantsAndMapsFailuresDistinctly() = runBlocking {
        val capturedUserAgent = AtomicReference<String?>(null)
        val nextResponse = AtomicReference<() -> Response>()

        val interceptor = Interceptor { chain ->
            capturedUserAgent.set(chain.request().header("User-Agent"))
            nextResponse.get().invoke()
        }
        val mockClient = OkHttpClient.Builder().addInterceptor(interceptor).build()
        val api = OpenFoodFactsApi.create(baseUrl = "https://mock.openfoodfacts.test/", customClient = mockClient)
        val repoWithApi = CoreMetricRepository(db, openFoodFactsApi = api)

        fun jsonResponse(code: Int, body: String): Response {
            val req = okhttp3.Request.Builder().url("https://mock.openfoodfacts.test/api/v2/product/test.json").build()
            return Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message("Mock")
                .body(body.toResponseBody("application/json".toMediaType()))
                .build()
        }

        // 1) Mixed numeric variants: numeric string, decimal-comma string, explicit zero, empty string, malformed "N/A"
        nextResponse.set {
            jsonResponse(
                200,
                """
                {
                  "status": 1,
                  "code": "5000112637922",
                  "product": {
                    "code": "5000112637922",
                    "product_name": "Sparkling Zero",
                    "brands": "TestBrand",
                    "serving_quantity": "330",
                    "nova_group": "4",
                    "nutriments": {
                      "energy-kcal_100g": 0,
                      "proteins_100g": "12,5",
                      "carbohydrates_100g": "0.0",
                      "fat_100g": "",
                      "sugars_100g": "N/A",
                      "sodium_100g": "0.04"
                    }
                  }
                }
                """.trimIndent()
            )
        }
        val okResult = repoWithApi.lookupBarcode("5000112637922")
        assertTrue(okResult.isSuccess)
        val product = okResult.getOrThrow()
        assertEquals(OpenFoodFactsApi.USER_AGENT, capturedUserAgent.get())
        assertEquals("Sparkling Zero", product.name)
        assertEquals(330.0, product.defaultServingG, 0.01)
        assertEquals(4, product.novaGroup)
        assertEquals(0.0, product.measuredKcalPer100g!!, 0.001) // Explicit 0 preserved!
        assertEquals(12.5, product.measuredProteinPer100g!!, 0.001) // Comma decimal parsed!
        assertEquals(0.0, product.measuredCarbsPer100g!!, 0.001)
        assertNull(product.measuredFatPer100g) // Empty string -> null (missing), does NOT discard product!
        assertNull(product.measuredSugarPer100g) // "N/A" -> null (missing), does NOT fail parsing!

        // 2) HTTP 404 -> NOT_FOUND
        nextResponse.set { jsonResponse(404, """{"status":0,"status_verbose":"product not found"}""") }
        val err404 = repoWithApi.lookupBarcode("0000000000001").exceptionOrNull() as? BarcodeLookupException
        assertNotNull(err404)
        assertEquals(BarcodeLookupFailureReason.NOT_FOUND, err404!!.reason)

        // 3) HTTP 200 with status=0 -> NOT_FOUND
        nextResponse.set { jsonResponse(200, """{"status":0,"code":"0000000000002"}""") }
        val errStatus0 = repoWithApi.lookupBarcode("0000000000002").exceptionOrNull() as? BarcodeLookupException
        assertNotNull(errStatus0)
        assertEquals(BarcodeLookupFailureReason.NOT_FOUND, errStatus0!!.reason)

        // 4) HTTP 429 -> RATE_LIMITED
        nextResponse.set { jsonResponse(429, """{"error":"rate limit"}""") }
        val err429 = repoWithApi.lookupBarcode("0000000000003").exceptionOrNull() as? BarcodeLookupException
        assertNotNull(err429)
        assertEquals(BarcodeLookupFailureReason.RATE_LIMITED, err429!!.reason)

        // 5) Network IOException -> OFFLINE_OR_NETWORK
        nextResponse.set { throw IOException("No network route") }
        val errOffline = repoWithApi.lookupBarcode("0000000000004").exceptionOrNull() as? BarcodeLookupException
        assertNotNull(errOffline)
        assertEquals(BarcodeLookupFailureReason.OFFLINE_OR_NETWORK, errOffline!!.reason)
    }

    // =========================================================================
    // #116 — Compare mobility range of motion by side and unit
    // =========================================================================

    @Test
    fun issue116_mobilityRomAnalyzer_groupsBySideAndUnitAndRecomputesAffectedSeriesOnDelete() {
        val logs = listOf(
            MobilityRomLogEntity(id = 1, dateKey = "2026-04-01", jointMetric = "Ankle Dorsiflexion", scoreValue = 10.0, unit = "cm", side = "Left", createdAtEpochMs = 1000L),
            MobilityRomLogEntity(id = 2, dateKey = "2026-04-02", jointMetric = "Ankle Dorsiflexion", scoreValue = 20.0, unit = "cm", side = "Right", createdAtEpochMs = 2000L),
            MobilityRomLogEntity(id = 3, dateKey = "2026-04-03", jointMetric = "Ankle Dorsiflexion", scoreValue = 12.0, unit = "cm", side = "Left", createdAtEpochMs = 3000L),
            MobilityRomLogEntity(id = 4, dateKey = "2026-04-03", jointMetric = "Ankle Dorsiflexion", scoreValue = 38.0, unit = "deg", side = "Left", createdAtEpochMs = 3500L),
            MobilityRomLogEntity(id = 5, dateKey = "2026-04-03", jointMetric = "Ankle Dorsiflexion", scoreValue = 15.0, unit = "cm", side = "Both", createdAtEpochMs = 4000L),
            MobilityRomLogEntity(id = 6, dateKey = "2026-04-03", jointMetric = "Ankle Dorsiflexion", scoreValue = 11.0, unit = "cm", side = "", createdAtEpochMs = 4500L)
        )

        val summaries = MobilityRomSeriesAnalyzer.buildSeriesSummaries(logs)
        assertEquals(5, summaries.size)

        val leftCm = summaries.first { it.key.side == "Left" && it.key.unit == "cm" }
        val rightCm = summaries.first { it.key.side == "Right" && it.key.unit == "cm" }
        val leftDeg = summaries.first { it.key.side == "Left" && it.key.unit == "deg" }
        val bilateralCm = summaries.first { it.key.side == "Bilateral" && it.key.unit == "cm" }
        val unspecifiedCm = summaries.first { it.key.side == "Unspecified" && it.key.unit == "cm" }

        assertEquals(12.0, leftCm.latest.scoreValue, 0.001)
        assertEquals(2.0, leftCm.delta!!, 0.001) // Left 10 -> 12 = +2.0 cm!
        assertEquals(20.0, rightCm.latest.scoreValue, 0.001)
        assertNull("Right has only one entry so must have no delta", rightCm.delta)
        assertNull("Left deg must never compare against Left cm", leftDeg.delta)
        assertNull("Bilateral must never compare against Left or Right", bilateralCm.delta)
        assertNull("Legacy blank side stays distinct as Unspecified", unspecifiedCm.delta)

        // Deleting latest Left cm (id=3) recomputes ONLY Left cm, leaving Right/Bilateral/deg untouched
        val afterDelete = MobilityRomSeriesAnalyzer.buildSeriesSummaries(logs.filterNot { it.id == 3L })
        val leftAfterDelete = afterDelete.first { it.key.side == "Left" && it.key.unit == "cm" }
        assertEquals(10.0, leftAfterDelete.latest.scoreValue, 0.001)
        assertNull(leftAfterDelete.delta)
        assertEquals(20.0, afterDelete.first { it.key.side == "Right" && it.key.unit == "cm" }.latest.scoreValue, 0.001)
    }

    // =========================================================================
    // #126 — Preserve family goal completion when editing an existing goal
    // =========================================================================

    @Test
    fun issue126_familyGoalEdit_preservesCompletedStateAndGroupOwnership() = runBlocking {
        val groupA = repository.createFamilyGroup("Alpha Crew", "Alex").getOrThrow()
        val groupB = repository.createFamilyGroup("Beta Crew", "Sam").getOrThrow()
        val vm = FamilyViewModel(repository)

        // Create and complete a goal in Group A, and an unfinished goal in Group B
        assertTrue(
            vm.saveWorkoutGoalSuspend(
                existingId = 0L,
                title = "Squat 100 kg",
                category = "STRENGTH",
                targetValue = 100.0,
                currentValue = 100.0,
                unit = "kg",
                assignedToName = "Alex",
                completed = true,
                groupIdOverride = groupA.id,
                editorNameOverride = "Alex"
            )
        )
        assertTrue(
            vm.saveWorkoutGoalSuspend(
                existingId = 0L,
                title = "Run 20 km",
                category = "CARDIO",
                targetValue = 20.0,
                currentValue = 8.0,
                unit = "km",
                assignedToName = "Sam",
                completed = false,
                groupIdOverride = groupB.id,
                editorNameOverride = "Sam"
            )
        )

        val goalA = repository.observeSharedWorkoutGoals(groupA.id).first().single()
        val goalB = repository.observeSharedWorkoutGoals(groupB.id).first().single()
        assertTrue(goalA.completed)
        assertFalse(goalB.completed)

        // Metadata-only edit (rename + change assignee) on completed goalA -> MUST stay completed!
        assertTrue(
            vm.saveWorkoutGoalSuspend(
                existingId = goalA.id,
                title = "Back Squat 100 kg PR",
                category = goalA.category,
                targetValue = goalA.targetValue,
                currentValue = goalA.currentValue,
                unit = goalA.unit,
                assignedToName = "Everyone",
                completed = null,
                editorNameOverride = "Alex"
            )
        )
        val editedGoalA = repository.getSharedWorkoutGoalByIdOnce(goalA.id)!!
        assertEquals(groupA.id, editedGoalA.groupId)
        assertEquals("Back Squat 100 kg PR", editedGoalA.title)
        assertEquals("Everyone", editedGoalA.assignedToName)
        assertTrue("Completed goal must remain completed after metadata edit", editedGoalA.completed)

        // Metadata-only edit on unfinished goalB -> MUST stay unfinished!
        assertTrue(
            vm.saveWorkoutGoalSuspend(
                existingId = goalB.id,
                title = "Weekly Run 20 km",
                category = goalB.category,
                targetValue = goalB.targetValue,
                currentValue = goalB.currentValue,
                unit = goalB.unit,
                assignedToName = "Everyone",
                completed = null,
                editorNameOverride = "Sam"
            )
        )
        assertFalse(repository.getSharedWorkoutGoalByIdOnce(goalB.id)!!.completed)

        // Progress edit reaching target on unfinished goalB -> auto-completes!
        assertTrue(
            vm.saveWorkoutGoalSuspend(
                existingId = goalB.id,
                title = "Weekly Run 20 km",
                category = goalB.category,
                targetValue = 20.0,
                currentValue = 20.0,
                unit = "km",
                assignedToName = "Everyone",
                completed = null,
                editorNameOverride = "Sam"
            )
        )
        assertTrue(repository.getSharedWorkoutGoalByIdOnce(goalB.id)!!.completed)

        // Explicit reopen on goalA -> sets completed = false, and subsequent metadata edit keeps it reopened!
        assertTrue(
            vm.saveWorkoutGoalSuspend(
                existingId = goalA.id,
                title = editedGoalA.title,
                category = editedGoalA.category,
                targetValue = editedGoalA.targetValue,
                currentValue = editedGoalA.currentValue,
                unit = editedGoalA.unit,
                assignedToName = editedGoalA.assignedToName,
                completed = false,
                editorNameOverride = "Alex"
            )
        )
        assertFalse(repository.getSharedWorkoutGoalByIdOnce(goalA.id)!!.completed)

        // Metadata-only edit on explicitly reopened goalA (even though current == target) stays unfinished
        assertTrue(
            vm.saveWorkoutGoalSuspend(
                existingId = goalA.id,
                title = "Back Squat 100 kg Reopened",
                category = editedGoalA.category,
                targetValue = editedGoalA.targetValue,
                currentValue = editedGoalA.currentValue,
                unit = editedGoalA.unit,
                assignedToName = "Alex",
                completed = null,
                editorNameOverride = "Alex"
            )
        )
        assertFalse(repository.getSharedWorkoutGoalByIdOnce(goalA.id)!!.completed)
        // Group B remains completely independent and completed
        assertTrue(repository.getSharedWorkoutGoalByIdOnce(goalB.id)!!.completed)
    }
}
