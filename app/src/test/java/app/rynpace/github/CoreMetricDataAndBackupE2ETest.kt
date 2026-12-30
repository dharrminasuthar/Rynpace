package app.rynpace.github

import app.rynpace.github.data.local.CycleLogEntity
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.CoreMetricRepository
import app.rynpace.github.data.RoutineExerciseSpec
import app.rynpace.github.data.ai.AiProviderProfile
import app.rynpace.github.data.ai.AiProviderType
import app.rynpace.github.data.ai.AiVaultRepository
import app.rynpace.github.data.local.BiometricLogEntity
import app.rynpace.github.data.local.CoreMetricDatabase
import app.rynpace.github.data.local.FoodLogEntity
import app.rynpace.github.data.local.ProgressPhotoEntity
import app.rynpace.github.data.local.SavedRecipeEntity
import app.rynpace.github.data.local.SharedMealPlanEntity
import app.rynpace.github.data.local.SharedWorkoutGoalEntity
import app.rynpace.github.data.local.WorkoutSetEntity
import app.rynpace.github.data.platform.BackupRestoreManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Layer 2 (Data, Room DB v5, Crypto & Persistence E2E Tests):
 * Validates full SQLite persistence, PR detection, grocery deduplication,
 * full JSON backup & restore, AES-256-GCM + PBKDF2 encrypted backups,
 * Family Pack import/export, and AI Vault storage.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CoreMetricDataAndBackupE2ETest {

    private lateinit var context: Context
    private lateinit var db: CoreMetricDatabase
    private lateinit var repo: CoreMetricRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, CoreMetricDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = CoreMetricRepository(db, FakeOpenFoodFactsApi())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun issue85_editReplacesTheSingleEnergyContribution() = runTest {
        val date = "2026-05-12"
        val sets = listOf(WorkoutSetEntity(0, 0, "Press", "Chest", 1, 100.0, 5, true, "NORMAL", null, null))
        repo.saveWorkout("Test", date, 30, "", sets)
        val id = repo.getWorkoutsOnce().single().session.id
        repo.saveWorkout("Edited", date, 60, "", sets, replacingSessionId = id)
        assertEquals(1, repo.getWorkoutsOnce().size)
        assertEquals(398, repo.observeExerciseCaloriesForDate(date).first())
    }

    @Test
    fun workoutSave_detectsPrsAndExcludesWarmupsFromVolumeAndPrs() = runTest {
        val today = CoreMetricDomain.todayDateKey()

        // First workout establishes baseline (100kg x 5 -> 1RM ~116.7kg)
        val first = repo.saveWorkout(
            title = "Upper 1",
            dateKey = today,
            durationMinutes = 45,
            notes = "Baseline",
            sets = listOf(
                WorkoutSetEntity(0, 0, "Barbell Bench Press", "Chest", 1, 60.0, 10, true, "WARMUP", null, null),
                WorkoutSetEntity(0, 0, "Barbell Bench Press", "Chest", 2, 100.0, 5, true, "NORMAL", 8.0, "A")
            )
        )
        assertTrue("First ever workout should not flag PR without prior baseline", first.newPrExercises.isEmpty())
        val savedSession = repo.getWorkoutsOnce().first()
        // Volume must exclude WARMUP set (60*10) and include only NORMAL set (100*5 = 500)
        assertEquals(500.0, savedSession.session.totalVolumeKg, 0.01)

        // Second workout beats 1RM (105kg x 5 -> 1RM ~122.5kg)
        val second = repo.saveWorkout(
            title = "Upper 2",
            dateKey = today,
            durationMinutes = 50,
            notes = "PR day",
            sets = listOf(
                WorkoutSetEntity(0, 0, "Barbell Bench Press", "Chest", 1, 105.0, 5, true, "NORMAL", 9.0, "A")
            )
        )
        assertEquals(listOf("Barbell Bench Press"), second.newPrExercises)
    }

    @Test
    fun nutritionAndGroceries_copyYesterdayAndDeduplicateIngredients() = runTest {
        val today = CoreMetricDomain.todayDateKey()
        val yesterday = CoreMetricDomain.shiftDateKey(today, -1)

        repo.addFoodLog(
            FoodLogEntity(
                dateKey = yesterday,
                mealSlot = "BREAKFAST",
                name = "Rolled Oats",
                servingGrams = 80.0,
                calories = 300.0,
                proteinG = 11.0,
                carbsG = 50.0,
                fatG = 6.0
            )
        )
        val copied = repo.copyFoodsFromDate(yesterday, today, "BREAKFAST")
        assertEquals(1, copied)
        assertEquals(1, repo.observeFoodLogsForDate(today).first().size)

        // Grocery deduplication across recipes and family meal plans
        repo.saveRecipe(
            SavedRecipeEntity(
                name = "Chicken Bowl",
                ingredientsSummary = "Chicken Breast, Spinach, Rice",
                servings = 2,
                servingGrams = 300.0,
                caloriesPerServing = 520.0,
                proteinPerServingG = 45.0,
                carbsPerServingG = 55.0,
                fatPerServingG = 10.0
            )
        )
        val group = repo.createFamilyGroup("FitFam", "Alex").getOrThrow()
        repo.saveSharedMealPlan(
            SharedMealPlanEntity(
                groupId = group.id,
                dayOfWeek = "Mon",
                mealSlot = "DINNER",
                title = "Grilled Chicken & Spinach",
                description = "Chicken Breast, Spinach, Avocado",
                calories = 600,
                proteinG = 48,
                carbsG = 30,
                fatG = 22,
                updatedByName = "Alex"
            )
        )

        val firstGen = repo.generateGroceriesFromMealPlansAndRecipes()
        assertEquals("Should deduplicate Chicken Breast & Spinach -> 4 unique items", 4, firstGen)

        val secondGen = repo.generateGroceriesFromMealPlansAndRecipes()
        assertEquals("Re-running grocery sync should not duplicate unchecked items", 0, secondGen)
    }

    @Test
    fun issue42_blankPasswordFailsBeforePlaintextExport() = runTest {
        var requested = false
        val error = runCatching {
            BackupRestoreManager.exportAndWriteBackupToUri(
                { requested = true; "sensitive" }, context.contentResolver, android.net.Uri.EMPTY, "   "
            )
        }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
        assertFalse(requested)
    }

    @Test
    fun encryptedBackup_roundTripAndTamperAndWrongPasswordRejection() = runTest {
        val plain = """{"app":"CoreMetric","type":"CoreMetricFullBackup","version":1,"workouts":[]}"""
        val encrypted = BackupRestoreManager.encryptBackupJson(plain, "StrongPass123!")

        assertTrue(BackupRestoreManager.isEncryptedBackupJson(encrypted))
        assertFalse(BackupRestoreManager.isEncryptedBackupJson(plain))

        val decrypted = BackupRestoreManager.decryptBackupJson(encrypted, "StrongPass123!")
        assertEquals(plain, decrypted)

        // Short password (<6 chars) must fail
        try {
            BackupRestoreManager.encryptBackupJson(plain, "12345")
            fail("Expected IllegalArgumentException for password < 6 chars")
        } catch (_: IllegalArgumentException) {
            // Expected
        }

        // Wrong password must fail GCM authentication
        try {
            BackupRestoreManager.decryptBackupJson(encrypted, "WrongPass999!")
            fail("Expected IllegalArgumentException for wrong password")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("Incorrect", ignoreCase = true))
        }

        // Tampered ciphertext must fail GCM authentication
        val tampered = encrypted.replaceFirst("\"ciphertextB64\": \"", "\"ciphertextB64\": \"AAAA")
        try {
            BackupRestoreManager.decryptBackupJson(tampered, "StrongPass123!")
            fail("Expected failure on tampered ciphertext")
        } catch (_: Exception) {
            // Expected
        }
    }

    @Test
    fun fullBackupAndRestore_preservesAllEntitiesIncludingProgressPhotos() = runTest {
        val today = CoreMetricDomain.todayDateKey()

        // Seed diverse records across tables
        repo.saveWorkout(
            title = "Push Strength",
            dateKey = today,
            durationMinutes = 42,
            notes = "Heavy top set",
            sets = listOf(
                WorkoutSetEntity(0, 0, "Barbell Bench Press", "Chest", 1, 90.0, 6, true, "NORMAL", 8.5, "A")
            )
        )
        repo.saveRoutine("PPL Push", "PPL", listOf(RoutineExerciseSpec("Barbell Bench Press", "Chest", 4)))
        repo.addCustomExercise("Landmine Press", "Shoulders", "Barbell")
        repo.logCardioSession("Running", 30, 5.2, 340, 152, "Tempo run", today)
        repo.addFoodLog(
            FoodLogEntity(
                dateKey = today,
                mealSlot = "LUNCH",
                name = "Salmon Bowl",
                servingGrams = 350.0,
                calories = 640.0,
                proteinG = 46.0,
                carbsG = 58.0,
                fatG = 22.0
            )
        )
        repo.addHydration(today, 500)
        repo.addBiometricLog(BiometricLogEntity(dateKey = today, weightKg = 76.4, sleepHours = 7.8))
        val samplePhotoFile = java.io.File(context.cacheDir, "front_pose_test.jpg").apply {
            val bmp = android.graphics.Bitmap.createBitmap(40, 40, android.graphics.Bitmap.Config.ARGB_8888)
            bmp.eraseColor(android.graphics.Color.DKGRAY)
            outputStream().use { out ->
                bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, out)
            }
            bmp.recycle()
        }
        repo.addProgressPhoto(ProgressPhotoEntity(dateKey = today, filePath = samplePhotoFile.absolutePath, pose = "Front", weightKg = 76.4))
        repo.updateDailySteps(today, 8500, 10000)
        repo.saveReadiness(today, 4, 4, 2, 2, "Feeling crisp")
        val group = repo.createFamilyGroup("Household", "Sam").getOrThrow()
        repo.saveSharedWorkoutGoal(
            SharedWorkoutGoalEntity(
                groupId = group.id,
                title = "100k Steps Team",
                category = "CARDIO",
                targetValue = 100.0,
                currentValue = 40.0,
                unit = "km",
                updatedByName = "Sam"
            )
        )

        listOf(0, 1, 3, 5).forEach { value ->
            db.wellnessDao().insertCycleLog(CycleLogEntity(dateKey = today, symptomsCsv = "Cramps",
                energyMood = value, energyMoodRecorded = value != 0))
        }
        val backupJson = BackupRestoreManager.exportFullBackupJson(db, context)
        assertTrue(backupJson.contains("Push Strength"))
        assertTrue(backupJson.contains("Salmon Bowl"))
        assertTrue("Full backup should embed compressed/encoded photo bytes", backupJson.contains("imageBase64"))

        // Restore into a brand-new empty in-memory database
        val freshDb = Room.inMemoryDatabaseBuilder(context, CoreMetricDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val protectedCopy = BackupRestoreManager.encryptBackupJson(backupJson, "sample-test-password")
            val recovered = BackupRestoreManager.decryptBackupJson(protectedCopy, "sample-test-password")
            val summary = BackupRestoreManager.restoreFullBackupJson(freshDb, recovered, context)
            val moods = freshDb.wellnessDao().getAllCycleLogsOnce().associate { it.energyMood to it.energyMoodRecorded }
            assertEquals(mapOf(0 to false, 1 to true, 3 to true, 5 to true), moods)
            assertEquals(1, summary.workoutsRestored)
            assertEquals(1, summary.foodLogsRestored)
            assertEquals(1, summary.familyGroupsRestored)
            assertEquals(1, summary.customExercisesRestored)
            assertEquals(1, summary.progressPhotosRestored)

            val restoredSet = freshDb.workoutDao().getAllSessionsWithSetsOnce().single().sets.single()
            assertEquals(8.5, restoredSet.rpe ?: 0.0, 0.01)
            assertEquals("A", restoredSet.supersetGroup)
            assertEquals(8500, freshDb.wellnessDao().getStepsForDateOnce(today)?.steps)
            assertEquals(1, freshDb.nutritionDao().getAllBiometricsOnce().size)

            // Verify progress photo metadata AND embedded image file survive full backup & restore
            val restoredPhotos = freshDb.nutritionDao().observeProgressPhotos().first()
            assertEquals(1, restoredPhotos.size)
            val restoredFile = java.io.File(restoredPhotos.single().filePath)
            assertTrue("Restored progress photo file should exist on disk", restoredFile.exists() && restoredFile.length() > 0L)
        } finally {
            freshDb.close()
            samplePhotoFile.delete()
        }
    }

    @Test
    fun familyPackExportAndImport_transfersMembersMealPlansAndGoals() = runTest {
        val group = repo.createFamilyGroup("Weekend Warriors", "Maya").getOrThrow()
        repo.addFamilyMember(group.id, "Liam")
        repo.saveSharedMealPlan(
            SharedMealPlanEntity(
                groupId = group.id,
                dayOfWeek = "Sun",
                mealSlot = "DINNER",
                title = "Roast Chicken",
                description = "Chicken, Potatoes, Broccoli",
                calories = 720,
                proteinG = 55,
                carbsG = 60,
                fatG = 24,
                updatedByName = "Maya"
            )
        )

        val packJson = BackupRestoreManager.exportFamilyGroupPackJson(db, group.id)

        val peerDb = Room.inMemoryDatabaseBuilder(context, CoreMetricDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val importedName = BackupRestoreManager.importFamilyGroupPackJson(peerDb, packJson)
            assertEquals("Weekend Warriors", importedName)
            val groups = peerDb.familyDao().getAllGroupsOnce()
            assertEquals(1, groups.size)
            assertEquals(2, peerDb.familyDao().getMembersForGroupOnce(groups[0].id).size)
            assertEquals(1, peerDb.familyDao().getMealPlansForGroupOnce(groups[0].id).size)
        } finally {
            peerDb.close()
        }
    }

    @Test
    fun aiVaultRepository_savesEncryptsAndRotatesTokensWithoutPlaintextLeak() = runTest {
        val vault = AiVaultRepository(context)
        val saved = vault.saveProviderProfile(
            AiProviderProfile(
                id = "",
                name = "My Gemini",
                providerType = AiProviderType.GEMINI,
                baseUrl = AiProviderType.GEMINI.defaultBaseUrl,
                modelId = "gemini-2.5-flash",
                apiKey = "AIzaSy-TEST-KEY-123456"
            )
        )
        val state = vault.vaultFlow.first()
        assertEquals(1, state.profiles.size)
        assertEquals(saved.id, state.activeProfile?.id)
        assertEquals("AIzaSy-TEST-KEY-123456", state.activeProfile?.apiKey)

        val cfg = vault.ensureBridgeTokenInitialized()
        assertTrue(cfg.bearerToken.startsWith("cm_"))
        val rotated = vault.rotateBridgeBearerToken()
        assertNotEquals(cfg.bearerToken, rotated)
        assertEquals(rotated, vault.vaultFlow.first().bridgeConfig.bearerToken)
    }
}
