package app.rynpace.github.shared

import app.rynpace.github.shared.anatomy.Anatomy3DModel
import app.rynpace.github.shared.anatomy.MuscleZone
import app.rynpace.github.shared.anatomy.Vec3
import app.rynpace.github.shared.platform.BarcodeLookupCatalog
import app.rynpace.github.shared.platform.DefaultOfflinePlatformBridge
import app.rynpace.github.shared.platform.HealthSyncSummary
import app.rynpace.github.shared.store.InMemoryFileStorage
import app.rynpace.github.shared.store.RynpaceDiaryStore
import app.rynpace.github.shared.store.SharedExerciseCatalog
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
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

    @Test
    fun barcodeCatalogSupportsOfflineStaplesAndOpenFoodFactsV2Json() {
        val staple = BarcodeLookupCatalog.lookupOffline("748927028669")
        assertNotNull(staple)
        assertTrue(staple.found)
        assertEquals(24.0, staple.proteinG)

        val sampleJson = """
            {
              "status": 1,
              "product": {
                "product_name": "Organic Fairlife Milk",
                "brands": "Fairlife, Coca-Cola",
                "serving_size": "240 ml",
                "nutriments": {
                  "energy-kcal_serving": 120,
                  "proteins_serving": 13.0,
                  "carbohydrates_serving": 6.0,
                  "fat_serving": 4.5,
                  "fiber_serving": 0.0
                }
              }
            }
        """.trimIndent()
        val parsed = BarcodeLookupCatalog.parseOpenFoodFactsJson("0811620020169", sampleJson)
        assertTrue(parsed.found)
        assertEquals("Organic Fairlife Milk", parsed.productName)
        assertEquals("Fairlife", parsed.brand)
        assertEquals(120, parsed.caloriesKcal)
        assertEquals(13.0, parsed.proteinG)

        val missing = BarcodeLookupCatalog.parseOpenFoodFactsJson("00000000", """{"status":0}""")
        assertFalse(missing.found)
    }

    @Test
    fun healthSyncBarcodeLoggingAndVaultLockPersistInDiaryStore() {
        val storage = InMemoryFileStorage()
        val store = RynpaceDiaryStore(storage)
        val bridge = DefaultOfflinePlatformBridge("Test Runtime")

        store.applyHealthSync(
            HealthSyncSummary(
                authorized = true,
                stepsToday = 9420,
                activeCaloriesKcal = 410,
                sleepHours = 7.8,
                restingHeartRateBpm = 54,
                latestWeightKg = 76.2,
                sourceLabel = "Apple Health",
                statusMessage = "Synced",
            ),
        )
        store.setVaultLockEnabled(true)
        assertTrue(bridge.saveVaultSecret("demo_key", "secret_val"))
        assertEquals("secret_val", bridge.readVaultSecret("demo_key"))
        bridge.deleteVaultSecret("demo_key")
        assertEquals("", bridge.readVaultSecret("demo_key"))

        val staple = requireNotNull(BarcodeLookupCatalog.lookupOffline("0038000138416"))
        assertTrue(store.logBarcodeFood(staple, mealSlot = "Breakfast"))

        val reloaded = RynpaceDiaryStore(storage).state.value
        assertTrue(reloaded.healthSyncEnabled)
        assertEquals("Apple Health", reloaded.healthSourceLabel)
        assertEquals(9420, reloaded.stepsToday)
        assertEquals(76.2, reloaded.latestWeightKg)
        assertTrue(reloaded.vaultLockEnabled)
        assertEquals(1, reloaded.foods.size)
        assertEquals(150, reloaded.consumedCalories)
    }

    @Test
    fun anatomy3DModelMapsMusclesAndProjectsDepthCleanly() {
        assertEquals(MuscleZone.CHEST, Anatomy3DModel.zoneFromMuscleLabel("Upper Chest"))
        assertEquals(MuscleZone.BACK, Anatomy3DModel.zoneFromMuscleLabel("Lats & Upper Back"))
        assertEquals(MuscleZone.QUADS, Anatomy3DModel.zoneFromMuscleLabel("Quadriceps"))

        val rig = Anatomy3DModel.buildRig(MuscleZone.CHEST, repPhase = 0.25f)
        assertTrue(rig.size >= 24)
        assertTrue(rig.any { it.muscleZone == MuscleZone.CHEST })

        val front = Anatomy3DModel.project(Vec3(0f, 0f, 0.5f), yawDeg = 0f, pitchDeg = 0f, zoom = 1f, viewportWidth = 300f, viewportHeight = 300f)
        val back = Anatomy3DModel.project(Vec3(0f, 0f, -0.5f), yawDeg = 0f, pitchDeg = 0f, zoom = 1f, viewportWidth = 300f, viewportHeight = 300f)
        assertTrue(front.depth > back.depth)
        assertTrue(front.scale > back.scale)
    }

    @Test
    fun sharedAiCoachBuildsRequestsFiltersGeminiThoughtsAndAppliesApprovedProposals() {
        val storage = InMemoryFileStorage()
        val store = RynpaceDiaryStore(storage)
        store.updateAiConfig(
            providerName = "GEMINI",
            modelId = "gemini-2.5-flash",
            shareToday = true,
            shareWorkouts = true,
            shareBiometrics = false,
        )
        store.logCustomFood("Chicken Rice Bowl", "Lunch", 620, 48.0, 62.0, 14.0)

        val snapshot = app.rynpace.github.shared.ai.SharedAiCoachEngine.buildDiarySnapshot(
            state = store.state.value,
            shareToday = true,
            shareWorkouts = true,
            shareBiometrics = false,
        )
        assertTrue(snapshot.contains("Chicken Rice Bowl"))
        assertFalse(snapshot.contains("Latest Weight:"))

        // Gemini thinking-part filtering
        val geminiJson = """
            {"candidates":[{"content":{"parts":[
              {"text":"internal chain of thought","thought":true},
              {"text":"Drink more water! <rynpace_propose type=\"LOG_WATER\">{\"amountMl\":500}</rynpace_propose>"}
            ]}}]}
        """.trimIndent()
        val parsed = app.rynpace.github.shared.ai.SharedAiCoachEngine.parseProviderResponse(
            provider = app.rynpace.github.shared.ai.SharedAiProvider.GEMINI,
            statusCode = 200,
            responseBody = geminiJson,
        ).getOrThrow()
        assertFalse(parsed.contains("internal chain of thought"))
        assertTrue(parsed.contains("Drink more water!"))

        // Proposal parsing & human-approved diary mutation
        val (cleaned, proposals) = app.rynpace.github.shared.ai.SharedAiCoachEngine.parseProposals(parsed, "t1")
        assertEquals("Drink more water!", cleaned)
        assertEquals(1, proposals.size)
        val outcome = app.rynpace.github.shared.ai.SharedAiCoachEngine.applyProposal(proposals.first(), store)
        assertTrue(outcome.contains("500 mL"))
        assertEquals(500, store.state.value.waterMl)

        // OpenAI null content must not become literal "null"
        val openAiNull = """{"choices":[{"message":{"role":"assistant","content":null}}]}"""
        assertTrue(
            app.rynpace.github.shared.ai.SharedAiCoachEngine.parseProviderResponse(
                provider = app.rynpace.github.shared.ai.SharedAiProvider.OPENAI,
                statusCode = 200,
                responseBody = openAiNull,
            ).isFailure
        )
    }

    @Test
    fun full682ExerciseCatalogLoadsAndFiltersByMuscleAndEquipment() {
        assertEquals(49, SharedExerciseCatalog.CORE_STAPLES.size)
        assertTrue(SharedExerciseCatalog.ALL_EXERCISES.size >= 680)
        val kettlebellLegs = SharedExerciseCatalog.search(query = "", splitFilter = "Legs", equipmentFilter = "Kettlebell")
        assertTrue(kettlebellLegs.isNotEmpty())
        assertTrue(kettlebellLegs.all { it.equipment.contains("Kettlebell", ignoreCase = true) })
        assertNotNull(SharedExerciseCatalog.findById("barbell-squat"))
    }

    @Test
    fun adaptiveTdeeAndWarmupGeneratorComputeOfflineRecommendations() {
        val weights = listOf(
            "D1" to 80.0, "D2" to 79.9, "D3" to 79.7, "D4" to 79.6,
            "D5" to 79.4, "D6" to 79.3, "D7" to 79.1, "D8" to 79.0,
        )
        val calories = listOf(2100, 2150, 2050, 2100, 2120, 2080, 2100, 2100)
        val res = app.rynpace.github.shared.engines.SharedAdaptiveTdeeEngine.estimate(
            weighInsAsc = weights,
            dailyCaloriesAsc = calories,
            goalMode = app.rynpace.github.shared.engines.GoalMode.CUT,
        )
        assertEquals(app.rynpace.github.shared.engines.TdeeConfidence.MEDIUM, res.confidence)
        assertTrue(res.estimatedTdeeKcal > 2100)
        assertTrue(res.recommendedCalories < res.estimatedTdeeKcal)
        assertTrue(res.recommendedProteinG >= 140)
        assertEquals(8, res.trendSeries.size)

        val warmups = app.rynpace.github.shared.engines.SharedAdaptiveTdeeEngine.generateWarmupSets(100.0)
        assertEquals(3, warmups.size)
        assertEquals(45.0, warmups[0].weightKg)
        assertEquals(65.0, warmups[1].weightKg)
        assertEquals(82.5, warmups[2].weightKg)
    }

    @Test
    fun sharedCsvImporterHandlesFitNotesCronometerAndNutritionLabelsAndJsonRestore() {
        val storage = InMemoryFileStorage()
        val store = RynpaceDiaryStore(storage)

        val fitNotesCsv = """
            Date,Exercise,Category,Weight (kgs),Reps
            2026-12-20,Barbell Squat,Legs,100,5
            2026-12-20,Barbell Squat,Legs,110,5
        """.trimIndent()
        val workoutRes = store.importCsv(fitNotesCsv)
        assertEquals("FitNotes CSV", workoutRes.detectedFormat)
        assertEquals(2, workoutRes.workouts.size)

        val cronometerCsv = """
            Day,Group,Food Name,Energy (kcal),Protein (g),Carbs (g),Fat (g)
            2026-12-20,Breakfast,Greek Yogurt Bowl,420,38,44,8
            2026-12-20,Lunch,Salmon Rice,680,46,65,24
        """.trimIndent()
        val foodRes = store.importCsv(cronometerCsv)
        assertEquals("Cronometer CSV", foodRes.detectedFormat)
        assertEquals(2, foodRes.foods.size)
        assertEquals(1100, store.state.value.consumedCalories)

        val label = app.rynpace.github.shared.engines.SharedCsvMigrationParser.parseNutritionLabelText(
            """
            Protein Granola
            Serving Size: 55g
            Calories 240
            Total Fat 8g
            Total Carbohydrate 28g
            Dietary Fiber 4g
            Protein 14g
            Sodium 190mg
            """.trimIndent()
        )
        assertTrue(label.hasMacros)
        assertEquals("Protein Granola", label.productName)
        assertEquals(240, label.calories)
        assertEquals(14.0, label.proteinG)
        assertEquals(28.0, label.carbsG)
        assertEquals(8.0, label.fatG)

        // PR celebration detection + cardio + JSON backup round-trip
        store.logWorkoutSet("barbell-bench-press", "Barbell Bench Press", 80.0, 5)
        store.logWorkoutSet("barbell-bench-press", "Barbell Bench Press", 95.0, 5)
        assertTrue(store.state.value.lastPrBanner.contains("New PR!"))
        store.logCardio("HIIT", durationMinutes = 20, intervals = 10)
        assertTrue(store.state.value.cardioKcal > 0)

        val backup = store.exportJsonBackup()
        val freshStore = RynpaceDiaryStore(InMemoryFileStorage())
        assertTrue(freshStore.importJsonBackup(backup).isSuccess)
        assertEquals(store.state.value.foods.size, freshStore.state.value.foods.size)
        assertEquals(store.state.value.workoutSets.size, freshStore.state.value.workoutSets.size)
        assertEquals(1, freshStore.state.value.cardioLogs.size)
    }
}
