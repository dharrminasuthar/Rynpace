package app.rynpace.github

import app.rynpace.github.data.ActivityLevel
import app.rynpace.github.data.BiologicalSex
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.CsvExportHelper
import app.rynpace.github.data.CsvExportScope
import app.rynpace.github.data.FitnessGoal
import app.rynpace.github.data.RoutineExerciseSpec
import app.rynpace.github.data.ai.AiUrlValidator
import app.rynpace.github.data.local.FoodLogEntity
import app.rynpace.github.data.local.WorkoutSessionEntity
import app.rynpace.github.data.local.WorkoutSessionWithSets
import app.rynpace.github.data.local.WorkoutSetEntity
import app.rynpace.github.data.network.AdditiveRiskLevel
import app.rynpace.github.data.network.OpenFoodFactsNutriments
import app.rynpace.github.data.network.OpenFoodFactsProduct
import app.rynpace.github.data.network.YukaHealthScorer
import app.rynpace.github.data.preferences.DistanceUnit
import app.rynpace.github.data.preferences.LengthUnit
import app.rynpace.github.data.preferences.PinHashHelper
import app.rynpace.github.data.preferences.UnitFormatters
import app.rynpace.github.data.preferences.WaterUnit
import app.rynpace.github.data.preferences.WeightUnit
import app.rynpace.github.ui.workout.ActiveWorkoutState
import app.rynpace.github.ui.workout.DraftExercise
import app.rynpace.github.ui.workout.DraftSet
import app.rynpace.github.ui.workout.WeeklySplitScheduleCodec
import app.rynpace.github.ui.workout.WorkoutDraftCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Layer 1 (Domain, Codec & Security Unit Tests):
 * Validates domain math, nutrition/Yuka scoring, unit conversions, URL/PIN security helpers,
 * draft/split codecs, and CSV export edge cases.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CoreMetricDomainAndSecurityUnitTest {

    @Test
    fun estimateOneRepMax_handlesEdgeCasesAndEpleyFormula() {
        assertEquals(0.0, CoreMetricDomain.estimateOneRepMaxKg(0.0, 5), 0.001)
        assertEquals(0.0, CoreMetricDomain.estimateOneRepMaxKg(100.0, 0), 0.001)
        assertEquals(120.0, CoreMetricDomain.estimateOneRepMaxKg(120.0, 1), 0.001)
        // Epley: 100 * (1 + 6/30) = 120.0
        assertEquals(120.0, CoreMetricDomain.estimateOneRepMaxKg(100.0, 6), 0.001)
    }

    @Test
    fun calculateBarbellPlatesKg_computesExactStandardMetricPlates() {
        val breakdown = CoreMetricDomain.calculateBarbellPlatesKg(targetWeightKg = 102.5, barWeightKg = 20.0)
        // (102.5 - 20) / 2 = 41.25 kg per side => 25 + 15 + 1.25
        assertEquals(102.5, breakdown.achievableWeightKg, 0.01)
        assertEquals(listOf(25.0, 15.0, 1.25), breakdown.platesPerSideKg)

        // Target below bar weight clamps to bar weight with zero plates
        val belowBar = CoreMetricDomain.calculateBarbellPlatesKg(targetWeightKg = 10.0, barWeightKg = 20.0)
        assertEquals(20.0, belowBar.achievableWeightKg, 0.01)
        assertTrue(belowBar.platesPerSideKg.isEmpty())
    }

    @Test
    fun calculateTargets_mifflinStJeorMaleAndFemaleAndGoalDeltas() {
        val maleMaintain = CoreMetricDomain.calculateTargets(
            weightKg = 80.0,
            heightCm = 180.0,
            ageYears = 30,
            sex = BiologicalSex.MALE,
            activity = ActivityLevel.MODERATE,
            goal = FitnessGoal.MAINTAIN
        )
        // BMR = 10*80 + 6.25*180 - 5*30 + 5 = 800 + 1125 - 150 + 5 = 1780
        assertEquals(1780, maleMaintain.bmrKcal)
        assertEquals((1780 * 1.55).toInt(), maleMaintain.tdeeKcal)
        assertEquals(maleMaintain.tdeeKcal, maleMaintain.targetCalories)
        assertTrue(maleMaintain.proteinG > 100)
        assertTrue(maleMaintain.waterMl in 1500..6000)

        val femaleCut = CoreMetricDomain.calculateTargets(
            weightKg = 60.0,
            heightCm = 165.0,
            ageYears = 28,
            sex = BiologicalSex.FEMALE,
            activity = ActivityLevel.LIGHT,
            goal = FitnessGoal.CUT
        )
        assertEquals(femaleCut.tdeeKcal - 400, femaleCut.targetCalories)
        assertTrue(femaleCut.bmrKcal < maleMaintain.bmrKcal)
    }

    @Test
    fun dateKeyHelpers_shiftAndFormatCorrectly() {
        assertEquals("2026-03-01", CoreMetricDomain.shiftDateKey("2026-02-28", 1))
        assertEquals("2026-02-28", CoreMetricDomain.shiftDateKey("2026-03-01", -1))
        val today = CoreMetricDomain.todayDateKey()
        assertEquals("Today", CoreMetricDomain.formatDisplayDate(today))
        assertEquals("Yesterday", CoreMetricDomain.formatDisplayDate(CoreMetricDomain.shiftDateKey(today, -1)))
        assertEquals("Tomorrow", CoreMetricDomain.formatDisplayDate(CoreMetricDomain.shiftDateKey(today, 1)))
    }

    @Test
    fun groceryAisleClassification_assignsExpectedAisles() {
        assertEquals("Produce", CoreMetricDomain.classifyGroceryAisle("Fresh Baby Spinach"))
        assertEquals("Protein & Dairy", CoreMetricDomain.classifyGroceryAisle("Greek Yogurt 0%"))
        assertEquals("Grains & Pantry", CoreMetricDomain.classifyGroceryAisle("Rolled Oats"))
        assertEquals("Other", CoreMetricDomain.classifyGroceryAisle("Sparkling Water"))
    }

    @Test
    fun routineSpecCodec_roundTripsCorrectly() {
        val original = listOf(
            RoutineExerciseSpec("Barbell Bench Press", "Chest", 4),
            RoutineExerciseSpec("Pull-Ups", "Back", 3)
        )
        val encoded = CoreMetricDomain.encodeRoutineSpec(original)
        val decoded = CoreMetricDomain.decodeRoutineSpec(encoded)
        assertEquals(original, decoded)
    }

    @Test
    fun computeMuscleRecovery_shouldExcludeWarmupSetsFromFatigue() {
        val now = System.currentTimeMillis()
        val session = WorkoutSessionWithSets(
            session = WorkoutSessionEntity(
                id = 1L,
                title = "Warmup Only Session",
                dateKey = CoreMetricDomain.todayDateKey(),
                startedAtEpochMs = now - 3_600_000L, // 1 hour ago
                durationMinutes = 20
            ),
            sets = (1..6).map { idx ->
                WorkoutSetEntity(
                    id = idx.toLong(),
                    sessionId = 1L,
                    exerciseName = "Barbell Bench Press",
                    muscleGroup = "Chest",
                    setOrder = idx,
                    weightKg = 40.0,
                    reps = 8,
                    completed = true,
                    setType = "WARMUP"
                )
            }
        )
        val chestRecovery = CoreMetricDomain.computeMuscleRecovery(listOf(session), nowMs = now)
            .first { it.muscleGroup == "Chest" }
        // Warm-up sets should NOT cause ~54% muscle fatigue!
        assertEquals(
            "WARMUP sets should be excluded from muscle fatigue calculation",
            100,
            chestRecovery.recoveryPercent
        )
    }

    @Test
    fun yukaHealthScorer_scoresCleanOrganicHighAndCapsHazardousAdditivesAt49() {
        val clean = YukaHealthScorer.mapProduct(
            FakeOpenFoodFactsApi.defaultProducts().getValue(FakeOpenFoodFactsApi.BARCODE_CLEAN_OATS)
        )
        assertTrue("Clean organic oats should score >= 85, got ${clean.healthScore}", clean.healthScore >= 85)
        assertEquals("Excellent", clean.healthRating)
        assertTrue(clean.isOrganic)
        assertTrue(clean.allergens.any { it.equals("Gluten", ignoreCase = true) })
        // 0.0045 g iron -> 4.5 mg
        assertEquals(4.5, clean.ironMgPer100g, 0.01)

        // Even with Nutri-Score A + Organic, a hazardous additive (E102) MUST cap score at 49
        val deceptiveProduct = OpenFoodFactsProduct(
            code = "9999999999999",
            productNameEn = "Dyed Organic Candy",
            nutriScoreGrade = "a",
            labelsTags = listOf("en:organic"),
            additivesTags = listOf("en:e102"),
            nutriments = OpenFoodFactsNutriments(energyKcal100g = 120.0, proteins100g = 12.0, sugars100g = 2.0)
        )
        val scored = YukaHealthScorer.mapProduct(deceptiveProduct)
        assertTrue(scored.additives.any { it.code == "E102" && it.risk == AdditiveRiskLevel.HAZARDOUS })
        assertTrue("Hazardous additive must cap score <= 49, got ${scored.healthScore}", scored.healthScore <= 49)
        assertEquals("Poor", scored.healthRating)
    }

    @Test
    fun aiUrlValidator_blocksPublicAndLanCleartextHttpAndAllowsHttpsAndPackagedLoopback() {
        assertTrue(AiUrlValidator.validateEndpoint("https://api.openai.com/v1", allowLocalHttp = true).isSuccess)
        assertTrue(AiUrlValidator.validateEndpoint("https://192.168.1.50:11434", allowLocalHttp = true).isSuccess)
        assertTrue(AiUrlValidator.validateEndpoint("http://localhost:11434", allowLocalHttp = true).isSuccess)
        assertTrue(AiUrlValidator.validateEndpoint("http://127.0.0.1:8787/mcp", allowLocalHttp = true).isSuccess)
        assertTrue(AiUrlValidator.validateEndpoint("http://10.0.2.2:1234/v1", allowLocalHttp = true).isSuccess)

        // Non-packaged LAN HTTP must be rejected to match Android's packaged network_security_config.xml
        assertTrue(AiUrlValidator.validateEndpoint("http://192.168.1.50:11434", allowLocalHttp = true).isFailure)
        assertTrue(AiUrlValidator.validateEndpoint("http://172.16.5.20:11434", allowLocalHttp = true).isFailure)

        // Public HTTP must be rejected to protect API keys
        assertTrue(AiUrlValidator.validateEndpoint("http://api.openai.com/v1", allowLocalHttp = true).isFailure)
        assertTrue(AiUrlValidator.validateEndpoint("http://8.8.8.8:8080", allowLocalHttp = true).isFailure)
        // Non-http schemes must be rejected
        assertTrue(AiUrlValidator.validateEndpoint("file:///etc/passwd", allowLocalHttp = true).isFailure)
        assertTrue(AiUrlValidator.validateEndpoint("ftp://192.168.1.50", allowLocalHttp = true).isFailure)
        // Local HTTP blocked when allowLocalHttp = false
        assertTrue(AiUrlValidator.validateEndpoint("http://localhost:11434", allowLocalHttp = false).isFailure)
    }

    @Test
    fun unitFormatters_andPinHash_roundTripAccurately() {
        val kg = 100.0
        val lb = UnitFormatters.kgToDisplay(kg, WeightUnit.LB)
        assertEquals(kg, UnitFormatters.displayToKg(lb, WeightUnit.LB), 0.001)

        val cm = 180.0
        val inches = UnitFormatters.cmToDisplay(cm, LengthUnit.IN)
        assertEquals(cm, UnitFormatters.displayToCm(inches, LengthUnit.IN), 0.001)

        val km = 10.0
        val mi = UnitFormatters.kmToDisplay(km, DistanceUnit.MI)
        assertEquals(km, UnitFormatters.displayToKm(mi, DistanceUnit.MI), 0.001)

        val ml = 500
        val oz = UnitFormatters.mlToDisplay(ml, WaterUnit.OZ)
        assertEquals(ml, UnitFormatters.displayToMl(oz, WaterUnit.OZ))

        val hash1 = PinHashHelper.hashPin("1234")
        val hash2 = PinHashHelper.hashPin("1234")
        val hash3 = PinHashHelper.hashPin("4321")
        assertEquals(64, hash1.length)
        assertEquals(hash1, hash2)
        assertNotEquals(hash1, hash3)
    }

    @Test
    fun weeklySplitScheduleCodec_roundTripsAndFallsBackToDefaults() {
        val defaults = WeeklySplitScheduleCodec.decode("")
        assertTrue(defaults.containsKey("Mon"))
        assertTrue(defaults.containsKey("Wed"))
        assertTrue(defaults.containsKey("Fri"))

        val custom = mapOf("Mon" to "Upper A", "Tue" to "Lower A", "Thu" to "Upper B")
        val decoded = WeeklySplitScheduleCodec.decode(WeeklySplitScheduleCodec.encode(custom))
        assertEquals(custom, decoded)
    }

    @Test
    fun workoutDraftCodec_preservesAllFieldsIncludingProgressiveOverloadTargets() {
        val original = ActiveWorkoutState(
            isActive = true,
            title = "Push Day",
            notes = "Felt strong",
            startedAtMs = 1_700_000_000_000L,
            exercises = listOf(
                DraftExercise(
                    localId = 10L,
                    name = "Barbell Bench Press",
                    muscleGroup = "Chest",
                    sets = listOf(
                        DraftSet(localId = 11L, weightKg = "80", reps = "8", completed = true, setType = "NORMAL", rpe = "8.5")
                    ),
                    overloadHint = "Last best: 80 kg × 8 • Target: 82.5 kg × 8",
                    targetWeightDisplay = "82.5",
                    targetReps = 8,
                    supersetGroup = "A"
                )
            )
        )
        val encoded = WorkoutDraftCodec.encode(original)
        val restored = WorkoutDraftCodec.decode(encoded)
        assertNotNull(restored)
        assertEquals("Push Day", restored!!.title)
        assertEquals("A", restored.exercises[0].supersetGroup)
        assertEquals("8.5", restored.exercises[0].sets[0].rpe)
        // Verify progressive overload apply targets survive draft restore!
        assertEquals(
            "WorkoutDraftCodec must preserve targetWeightDisplay so Apply Overload works after restore",
            "82.5",
            restored.exercises[0].targetWeightDisplay
        )
        assertEquals(
            "WorkoutDraftCodec must preserve targetReps so Apply Overload works after restore",
            8,
            restored.exercises[0].targetReps
        )
    }

    @Test
    fun csvExportHelper_escapesQuotesCommasAndChecksFormulaInjection() {
        val food = FoodLogEntity(
            dateKey = "2026-05-01",
            mealSlot = "LUNCH",
            name = "=CMD|' /C calc'!A0, \"Quoted\" Bowl",
            brand = "TestBrand",
            servingGrams = 200.0,
            calories = 450.0,
            proteinG = 35.0,
            carbsG = 40.0,
            fatG = 12.0
        )
        val csv = CsvExportHelper.buildCsvContent(
            scope = CsvExportScope.NUTRITION,
            workouts = emptyList(),
            foodLogs = listOf(food)
        )
        val dataLine = csv.lines().drop(1).first { it.isNotBlank() }
        // Quotes must be doubled per RFC 4180
        assertTrue(dataLine.contains("\"\"Quoted\"\""))
        // Spreadsheet formula injection check: leading '=' cell should be neutralized (e.g. prefixed with ')
        assertFalse(
            "CSV export should neutralize formula-injection cells starting with '='",
            dataLine.contains(",\"=CMD")
        )
    }
}
