package app.rynpace.github.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * CoreMetric Room database (current schema version = 17).
 *
 * Supported upgrade paths & schema inventory (#162):
 * - Exported Room schema JSONs in `app/schemas/app.rynpace.github.data.local.CoreMetricDatabase/`:
 *   versions 8 through 17 (versions 1..7 predate `exportSchema = true`).
 * - Incremental migrations [MIGRATION_1_2] through [MIGRATION_16_17] upgrade every historical
 *   schema version (1..15) to version 16 without destructive fallback, creating any missing
 *   entity tables before adding newer columns or indices and preserving all seeded user rows.
 */
@Database(
    entities = [
        WorkoutSessionEntity::class,
        WorkoutSetEntity::class,
        WorkoutRoutineEntity::class,
        CustomExerciseEntity::class,
        CardioSessionEntity::class,
        DailyStepEntity::class,
        FoodLogEntity::class,
        FoodLogNutrientsEntity::class,
        CachedFoodProductEntity::class,
        FuelRecordEntity::class,
        FavoriteFoodEntity::class,
        ScannedProductHistoryEntity::class,
        SavedRecipeEntity::class,
        GroceryItemEntity::class,
        FamilyShoppingItem::class,
        BiometricLogEntity::class,
        ProgressPhotoEntity::class,
        HabitEntity::class,
        HabitCompletionEntity::class,
        ReadinessLogEntity::class,
        FastingSessionEntity::class,
        HydrationLogEntity::class,
        NutritionProfileEntity::class,
        FamilyGroupEntity::class,
        FamilyMemberEntity::class,
        SharedMealPlanEntity::class,
        SharedWorkoutGoalEntity::class,
        InjuryPainLogEntity::class,
        CycleLogEntity::class,
        MobilityRomLogEntity::class
    ],
    version = 18,
    exportSchema = true
)
abstract class CoreMetricDatabase : RoomDatabase() {
    abstract fun workoutDao(): WorkoutDao
    abstract fun nutritionDao(): NutritionDao
    abstract fun wellnessDao(): WellnessDao
    abstract fun familyDao(): FamilyDao

    companion object {
        const val LATEST_SCHEMA_VERSION = 18
        val EXPORTED_SCHEMA_VERSIONS: Set<Int> = setOf(8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18)

        @Volatile
        private var INSTANCE: CoreMetricDatabase? = null

        private fun SupportSQLiteDatabase.hasTable(table: String): Boolean {
            query("SELECT name FROM sqlite_master WHERE type = 'table' AND name = ?", arrayOf(table)).use { c ->
                return c.moveToFirst()
            }
        }

        private fun SupportSQLiteDatabase.addColumnIfMissing(
            table: String,
            column: String,
            definition: String
        ) {
            if (!hasTable(table)) return
            val cursor = query("PRAGMA table_info(`$table`)")
            var exists = false
            cursor.use {
                val nameIdx = it.getColumnIndex("name")
                while (it.moveToNext()) {
                    if (nameIdx >= 0 && it.getString(nameIdx).equals(column, ignoreCase = true)) {
                        exists = true
                        break
                    }
                }
            }
            if (!exists) {
                execSQL("ALTER TABLE `$table` ADD COLUMN `$column` $definition")
            }
        }

        /**
         * Idempotently ensures every entity table, column, and index required by schema v11
         * exists without assuming any pre-existing table from historical versions (v1..v10).
         */
        internal fun ensureLatestSchemaObjects(db: SupportSQLiteDatabase) {
            // 1. Create all 26 entity tables if missing (parents before FK children)
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `workout_sessions` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `title` TEXT NOT NULL,
                    `dateKey` TEXT NOT NULL,
                    `startedAtEpochMs` INTEGER NOT NULL,
                    `durationMinutes` INTEGER NOT NULL,
                    `notes` TEXT NOT NULL,
                    `totalVolumeKg` REAL NOT NULL,
                    `estimatedCaloriesBurned` INTEGER NOT NULL,
                    `prCount` INTEGER NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `workout_sets` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `sessionId` INTEGER NOT NULL,
                    `exerciseName` TEXT NOT NULL,
                    `muscleGroup` TEXT NOT NULL,
                    `setOrder` INTEGER NOT NULL,
                    `weightKg` REAL NOT NULL,
                    `reps` INTEGER NOT NULL,
                    `completed` INTEGER NOT NULL,
                    `setType` TEXT NOT NULL,
                    `rpe` REAL,
                    `supersetGroup` TEXT,
                    FOREIGN KEY(`sessionId`) REFERENCES `workout_sessions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `workout_routines` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `name` TEXT NOT NULL,
                    `splitTag` TEXT NOT NULL,
                    `exercisesSpec` TEXT NOT NULL,
                    `createdAtEpochMs` INTEGER NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `custom_exercises` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `name` TEXT NOT NULL,
                    `muscleGroup` TEXT NOT NULL,
                    `equipment` TEXT NOT NULL,
                    `notes` TEXT NOT NULL,
                    `createdAtEpochMs` INTEGER NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `cardio_sessions` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `dateKey` TEXT NOT NULL,
                    `activityType` TEXT NOT NULL,
                    `durationMinutes` INTEGER NOT NULL,
                    `distanceKm` REAL NOT NULL,
                    `caloriesBurned` INTEGER NOT NULL,
                    `avgHeartRateBpm` INTEGER,
                    `notes` TEXT NOT NULL,
                    `startedAtEpochMs` INTEGER NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `daily_steps` (
                    `dateKey` TEXT NOT NULL,
                    `steps` INTEGER NOT NULL,
                    `goalSteps` INTEGER NOT NULL,
                    `updatedAtEpochMs` INTEGER NOT NULL,
                    PRIMARY KEY(`dateKey`)
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `food_logs` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `dateKey` TEXT NOT NULL,
                    `mealSlot` TEXT NOT NULL,
                    `name` TEXT NOT NULL,
                    `brand` TEXT NOT NULL,
                    `barcode` TEXT,
                    `servingGrams` REAL NOT NULL,
                    `calories` REAL NOT NULL,
                    `proteinG` REAL NOT NULL,
                    `carbsG` REAL NOT NULL,
                    `fatG` REAL NOT NULL,
                    `fiberG` REAL NOT NULL,
                    `sugarG` REAL NOT NULL,
                    `satFatG` REAL NOT NULL,
                    `sodiumMg` REAL NOT NULL,
                    `vitaminAMcg` REAL NOT NULL,
                    `vitaminCMg` REAL NOT NULL,
                    `vitaminDMcg` REAL NOT NULL,
                    `vitaminB12Mcg` REAL NOT NULL,
                    `calciumMg` REAL NOT NULL,
                    `ironMg` REAL NOT NULL,
                    `potassiumMg` REAL NOT NULL,
                    `magnesiumMg` REAL NOT NULL,
                    `zincMg` REAL NOT NULL,
                    `healthScore` INTEGER,
                    `imageUrl` TEXT,
                    `createdAtEpochMs` INTEGER NOT NULL,
                    `servingType` TEXT NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `favorite_foods` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `name` TEXT NOT NULL,
                    `brand` TEXT NOT NULL,
                    `servingGrams` REAL NOT NULL,
                    `calories` REAL NOT NULL,
                    `proteinG` REAL NOT NULL,
                    `carbsG` REAL NOT NULL,
                    `fatG` REAL NOT NULL,
                    `fiberG` REAL NOT NULL,
                    `sugarG` REAL NOT NULL,
                    `satFatG` REAL NOT NULL,
                    `sodiumMg` REAL NOT NULL,
                    `vitaminAMcg` REAL NOT NULL,
                    `vitaminCMg` REAL NOT NULL,
                    `vitaminDMcg` REAL NOT NULL,
                    `vitaminB12Mcg` REAL NOT NULL,
                    `calciumMg` REAL NOT NULL,
                    `ironMg` REAL NOT NULL,
                    `potassiumMg` REAL NOT NULL,
                    `magnesiumMg` REAL NOT NULL,
                    `zincMg` REAL NOT NULL,
                    `healthScore` INTEGER,
                    `imageUrl` TEXT,
                    `createdAtEpochMs` INTEGER NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `scanned_products_history` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `barcode` TEXT NOT NULL,
                    `name` TEXT NOT NULL,
                    `brand` TEXT NOT NULL,
                    `healthScore` INTEGER,
                    `healthRating` TEXT NOT NULL,
                    `nutriScoreGrade` TEXT,
                    `novaGroup` INTEGER,
                    `additivesCount` INTEGER NOT NULL,
                    `kcalPer100g` REAL,
                    `proteinPer100g` REAL,
                    `carbsPer100g` REAL,
                    `fatPer100g` REAL,
                    `imageUrl` TEXT,
                    `scannedAtEpochMs` INTEGER NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `saved_recipes` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `name` TEXT NOT NULL,
                    `ingredientsSummary` TEXT NOT NULL,
                    `servings` INTEGER NOT NULL,
                    `servingGrams` REAL NOT NULL,
                    `caloriesPerServing` REAL NOT NULL,
                    `proteinPerServingG` REAL NOT NULL,
                    `carbsPerServingG` REAL NOT NULL,
                    `fatPerServingG` REAL NOT NULL,
                    `fiberPerServingG` REAL NOT NULL,
                    `sugarPerServingG` REAL NOT NULL,
                    `sodiumPerServingMg` REAL NOT NULL,
                    `createdAtEpochMs` INTEGER NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `grocery_items` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `name` TEXT NOT NULL,
                    `quantityLabel` TEXT NOT NULL,
                    `aisle` TEXT NOT NULL,
                    `checked` INTEGER NOT NULL,
                    `sourceLabel` TEXT NOT NULL,
                    `createdAtEpochMs` INTEGER NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `biometric_logs` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `dateKey` TEXT NOT NULL,
                    `weightKg` REAL,
                    `bodyFatPct` REAL,
                    `waistCm` REAL,
                    `chestCm` REAL,
                    `armsCm` REAL,
                    `thighsCm` REAL,
                    `shouldersCm` REAL,
                    `restingHrBpm` INTEGER,
                    `sleepHours` REAL,
                    `notes` TEXT NOT NULL,
                    `recordedAtEpochMs` INTEGER NOT NULL,
                    `sourceType` TEXT NOT NULL,
                    `externalRecordId` TEXT
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `progress_photos` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `dateKey` TEXT NOT NULL,
                    `filePath` TEXT NOT NULL,
                    `pose` TEXT NOT NULL,
                    `weightKg` REAL,
                    `note` TEXT NOT NULL,
                    `createdAtEpochMs` INTEGER NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `daily_habits` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `name` TEXT NOT NULL,
                    `category` TEXT NOT NULL,
                    `targetLabel` TEXT NOT NULL,
                    `sortOrder` INTEGER NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `habit_completions` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `habitId` INTEGER NOT NULL,
                    `dateKey` TEXT NOT NULL,
                    `completedAtEpochMs` INTEGER NOT NULL,
                    FOREIGN KEY(`habitId`) REFERENCES `daily_habits`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `readiness_logs` (
                    `dateKey` TEXT NOT NULL,
                    `sleepQuality` INTEGER NOT NULL,
                    `energyLevel` INTEGER NOT NULL,
                    `sorenessLevel` INTEGER NOT NULL,
                    `stressLevel` INTEGER NOT NULL,
                    `readinessScore` INTEGER NOT NULL,
                    `notes` TEXT NOT NULL,
                    `updatedAtEpochMs` INTEGER NOT NULL,
                    PRIMARY KEY(`dateKey`)
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `fasting_sessions` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `protocolLabel` TEXT NOT NULL,
                    `targetHours` INTEGER NOT NULL,
                    `startedAtEpochMs` INTEGER NOT NULL,
                    `endedAtEpochMs` INTEGER
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `hydration_logs` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `dateKey` TEXT NOT NULL,
                    `amountMl` INTEGER NOT NULL,
                    `timeLabel` TEXT NOT NULL,
                    `createdAtEpochMs` INTEGER NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `nutrition_profile` (
                    `id` INTEGER NOT NULL,
                    `heightCm` REAL NOT NULL,
                    `weightKg` REAL NOT NULL,
                    `ageYears` INTEGER NOT NULL,
                    `sex` TEXT NOT NULL,
                    `activityLevel` TEXT NOT NULL,
                    `goalType` TEXT NOT NULL,
                    `calorieTarget` INTEGER NOT NULL,
                    `proteinTargetG` INTEGER NOT NULL,
                    `carbsTargetG` INTEGER NOT NULL,
                    `fatTargetG` INTEGER NOT NULL,
                    `waterTargetMl` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `family_groups` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `name` TEXT NOT NULL,
                    `inviteCode` TEXT NOT NULL,
                    `createdBy` TEXT NOT NULL,
                    `createdAtEpochMs` INTEGER NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `family_members` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `groupId` INTEGER NOT NULL,
                    `displayName` TEXT NOT NULL,
                    `role` TEXT NOT NULL,
                    `isActiveProfile` INTEGER NOT NULL,
                    FOREIGN KEY(`groupId`) REFERENCES `family_groups`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `shared_meal_plans` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `groupId` INTEGER NOT NULL,
                    `dayOfWeek` TEXT NOT NULL,
                    `mealSlot` TEXT NOT NULL,
                    `title` TEXT NOT NULL,
                    `description` TEXT NOT NULL,
                    `calories` INTEGER NOT NULL,
                    `proteinG` INTEGER NOT NULL,
                    `carbsG` INTEGER NOT NULL,
                    `fatG` INTEGER NOT NULL,
                    `updatedByName` TEXT NOT NULL,
                    `updatedAtEpochMs` INTEGER NOT NULL,
                    FOREIGN KEY(`groupId`) REFERENCES `family_groups`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `shared_workout_goals` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `groupId` INTEGER NOT NULL,
                    `title` TEXT NOT NULL,
                    `category` TEXT NOT NULL,
                    `targetValue` REAL NOT NULL,
                    `currentValue` REAL NOT NULL,
                    `unit` TEXT NOT NULL,
                    `assignedToName` TEXT NOT NULL,
                    `completed` INTEGER NOT NULL,
                    `updatedByName` TEXT NOT NULL,
                    `updatedAtEpochMs` INTEGER NOT NULL,
                    FOREIGN KEY(`groupId`) REFERENCES `family_groups`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `injury_pain_logs` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `dateKey` TEXT NOT NULL,
                    `bodyRegion` TEXT NOT NULL,
                    `side` TEXT NOT NULL,
                    `painScale` INTEGER NOT NULL,
                    `painType` TEXT NOT NULL,
                    `active` INTEGER NOT NULL,
                    `notes` TEXT NOT NULL,
                    `createdAtEpochMs` INTEGER NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `cycle_logs` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `dateKey` TEXT NOT NULL,
                    `isPeriodStart` INTEGER NOT NULL,
                    `phaseOverride` TEXT NOT NULL,
                    `symptomsCsv` TEXT NOT NULL,
                    `energyMood` INTEGER NOT NULL,
                    `notes` TEXT NOT NULL,
                    `createdAtEpochMs` INTEGER NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `mobility_rom_logs` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `dateKey` TEXT NOT NULL,
                    `jointMetric` TEXT NOT NULL,
                    `scoreValue` REAL NOT NULL,
                    `unit` TEXT NOT NULL,
                    `side` TEXT NOT NULL,
                    `notes` TEXT NOT NULL,
                    `createdAtEpochMs` INTEGER NOT NULL
                )
                """.trimIndent()
            )

            // 2. Idempotently add columns introduced across historical schemas (v1..v10)
            db.addColumnIfMissing("workout_sessions", "notes", "TEXT NOT NULL DEFAULT ''")
            db.addColumnIfMissing("workout_sessions", "totalVolumeKg", "REAL NOT NULL DEFAULT 0.0")
            db.addColumnIfMissing("workout_sessions", "estimatedCaloriesBurned", "INTEGER NOT NULL DEFAULT 0")
            db.addColumnIfMissing("workout_sessions", "prCount", "INTEGER NOT NULL DEFAULT 0")

            db.addColumnIfMissing("workout_sets", "completed", "INTEGER NOT NULL DEFAULT 1")
            db.addColumnIfMissing("workout_sets", "setType", "TEXT NOT NULL DEFAULT 'NORMAL'")
            db.addColumnIfMissing("workout_sets", "rpe", "REAL")
            db.addColumnIfMissing("workout_sets", "supersetGroup", "TEXT")

            db.addColumnIfMissing("workout_routines", "splitTag", "TEXT NOT NULL DEFAULT 'Custom'")
            db.addColumnIfMissing("workout_routines", "createdAtEpochMs", "INTEGER NOT NULL DEFAULT 0")

            db.addColumnIfMissing("custom_exercises", "equipment", "TEXT NOT NULL DEFAULT 'Bodyweight'")
            db.addColumnIfMissing("custom_exercises", "notes", "TEXT NOT NULL DEFAULT ''")
            db.addColumnIfMissing("custom_exercises", "createdAtEpochMs", "INTEGER NOT NULL DEFAULT 0")

            db.addColumnIfMissing("cardio_sessions", "distanceKm", "REAL NOT NULL DEFAULT 0.0")
            db.addColumnIfMissing("cardio_sessions", "caloriesBurned", "INTEGER NOT NULL DEFAULT 0")
            db.addColumnIfMissing("cardio_sessions", "avgHeartRateBpm", "INTEGER")
            db.addColumnIfMissing("cardio_sessions", "notes", "TEXT NOT NULL DEFAULT ''")
            db.addColumnIfMissing("cardio_sessions", "startedAtEpochMs", "INTEGER NOT NULL DEFAULT 0")

            db.addColumnIfMissing("daily_steps", "goalSteps", "INTEGER NOT NULL DEFAULT 10000")
            db.addColumnIfMissing("daily_steps", "updatedAtEpochMs", "INTEGER NOT NULL DEFAULT 0")

            db.addColumnIfMissing("food_logs", "brand", "TEXT NOT NULL DEFAULT ''")
            db.addColumnIfMissing("food_logs", "barcode", "TEXT")
            db.addColumnIfMissing("food_logs", "fiberG", "REAL NOT NULL DEFAULT 0.0")
            db.addColumnIfMissing("food_logs", "sugarG", "REAL NOT NULL DEFAULT 0.0")
            db.addColumnIfMissing("food_logs", "satFatG", "REAL NOT NULL DEFAULT 0.0")
            db.addColumnIfMissing("food_logs", "sodiumMg", "REAL NOT NULL DEFAULT 0.0")
            db.addColumnIfMissing("food_logs", "vitaminAMcg", "REAL NOT NULL DEFAULT 0.0")
            db.addColumnIfMissing("food_logs", "vitaminCMg", "REAL NOT NULL DEFAULT 0.0")
            db.addColumnIfMissing("food_logs", "vitaminDMcg", "REAL NOT NULL DEFAULT 0.0")
            db.addColumnIfMissing("food_logs", "vitaminB12Mcg", "REAL NOT NULL DEFAULT 0.0")
            db.addColumnIfMissing("food_logs", "calciumMg", "REAL NOT NULL DEFAULT 0.0")
            db.addColumnIfMissing("food_logs", "ironMg", "REAL NOT NULL DEFAULT 0.0")
            db.addColumnIfMissing("food_logs", "potassiumMg", "REAL NOT NULL DEFAULT 0.0")
            db.addColumnIfMissing("food_logs", "magnesiumMg", "REAL NOT NULL DEFAULT 0.0")
            db.addColumnIfMissing("food_logs", "zincMg", "REAL NOT NULL DEFAULT 0.0")
            db.addColumnIfMissing("food_logs", "healthScore", "INTEGER")
            db.addColumnIfMissing("food_logs", "imageUrl", "TEXT")
            db.addColumnIfMissing("food_logs", "createdAtEpochMs", "INTEGER NOT NULL DEFAULT 0")
            db.addColumnIfMissing("food_logs", "servingType", "TEXT NOT NULL DEFAULT 'MEASURED_GRAMS'")

            db.addColumnIfMissing("favorite_foods", "brand", "TEXT NOT NULL DEFAULT ''")
            db.addColumnIfMissing("favorite_foods", "servingGrams", "REAL NOT NULL DEFAULT 100.0")
            db.addColumnIfMissing("favorite_foods", "fiberG", "REAL NOT NULL DEFAULT 0.0")
            db.addColumnIfMissing("favorite_foods", "sugarG", "REAL NOT NULL DEFAULT 0.0")
            db.addColumnIfMissing("favorite_foods", "satFatG", "REAL NOT NULL DEFAULT 0.0")
            db.addColumnIfMissing("favorite_foods", "sodiumMg", "REAL NOT NULL DEFAULT 0.0")
            db.addColumnIfMissing("favorite_foods", "vitaminAMcg", "REAL NOT NULL DEFAULT 0.0")
            db.addColumnIfMissing("favorite_foods", "vitaminCMg", "REAL NOT NULL DEFAULT 0.0")
            db.addColumnIfMissing("favorite_foods", "vitaminDMcg", "REAL NOT NULL DEFAULT 0.0")
            db.addColumnIfMissing("favorite_foods", "vitaminB12Mcg", "REAL NOT NULL DEFAULT 0.0")
            db.addColumnIfMissing("favorite_foods", "calciumMg", "REAL NOT NULL DEFAULT 0.0")
            db.addColumnIfMissing("favorite_foods", "ironMg", "REAL NOT NULL DEFAULT 0.0")
            db.addColumnIfMissing("favorite_foods", "potassiumMg", "REAL NOT NULL DEFAULT 0.0")
            db.addColumnIfMissing("favorite_foods", "magnesiumMg", "REAL NOT NULL DEFAULT 0.0")
            db.addColumnIfMissing("favorite_foods", "zincMg", "REAL NOT NULL DEFAULT 0.0")
            db.addColumnIfMissing("favorite_foods", "healthScore", "INTEGER")
            db.addColumnIfMissing("favorite_foods", "imageUrl", "TEXT")
            db.addColumnIfMissing("favorite_foods", "createdAtEpochMs", "INTEGER NOT NULL DEFAULT 0")

            db.addColumnIfMissing("saved_recipes", "ingredientsSummary", "TEXT NOT NULL DEFAULT ''")
            db.addColumnIfMissing("saved_recipes", "servings", "INTEGER NOT NULL DEFAULT 1")
            db.addColumnIfMissing("saved_recipes", "servingGrams", "REAL NOT NULL DEFAULT 250.0")
            db.addColumnIfMissing("saved_recipes", "fiberPerServingG", "REAL NOT NULL DEFAULT 0.0")
            db.addColumnIfMissing("saved_recipes", "sugarPerServingG", "REAL NOT NULL DEFAULT 0.0")
            db.addColumnIfMissing("saved_recipes", "sodiumPerServingMg", "REAL NOT NULL DEFAULT 0.0")
            db.addColumnIfMissing("saved_recipes", "createdAtEpochMs", "INTEGER NOT NULL DEFAULT 0")

            db.addColumnIfMissing("grocery_items", "quantityLabel", "TEXT NOT NULL DEFAULT ''")
            db.addColumnIfMissing("grocery_items", "aisle", "TEXT NOT NULL DEFAULT 'Other'")
            db.addColumnIfMissing("grocery_items", "checked", "INTEGER NOT NULL DEFAULT 0")
            db.addColumnIfMissing("grocery_items", "sourceLabel", "TEXT NOT NULL DEFAULT 'Manual'")
            db.addColumnIfMissing("grocery_items", "createdAtEpochMs", "INTEGER NOT NULL DEFAULT 0")

            db.addColumnIfMissing("biometric_logs", "bodyFatPct", "REAL")
            db.addColumnIfMissing("biometric_logs", "waistCm", "REAL")
            db.addColumnIfMissing("biometric_logs", "chestCm", "REAL")
            db.addColumnIfMissing("biometric_logs", "armsCm", "REAL")
            db.addColumnIfMissing("biometric_logs", "thighsCm", "REAL")
            db.addColumnIfMissing("biometric_logs", "shouldersCm", "REAL")
            db.addColumnIfMissing("biometric_logs", "restingHrBpm", "INTEGER")
            db.addColumnIfMissing("biometric_logs", "sleepHours", "REAL")
            db.addColumnIfMissing("biometric_logs", "notes", "TEXT NOT NULL DEFAULT ''")
            db.addColumnIfMissing("biometric_logs", "recordedAtEpochMs", "INTEGER NOT NULL DEFAULT 0")
            db.addColumnIfMissing("biometric_logs", "sourceType", "TEXT NOT NULL DEFAULT 'UNKNOWN'")
            db.addColumnIfMissing("biometric_logs", "externalRecordId", "TEXT")

            db.addColumnIfMissing("readiness_logs", "notes", "TEXT NOT NULL DEFAULT ''")
            db.addColumnIfMissing("readiness_logs", "updatedAtEpochMs", "INTEGER NOT NULL DEFAULT 0")
            db.addColumnIfMissing("nutrition_profile", "waterTargetMl", "INTEGER NOT NULL DEFAULT 2800")

            // 3. v10 nullable nutrient & health score columns on scanned_products_history (#30)
            var needsNullableRecreate = false
            db.query("PRAGMA table_info(`scanned_products_history`)").use { cursor ->
                val nameIdx = cursor.getColumnIndex("name")
                val notNullIdx = cursor.getColumnIndex("notnull")
                while (cursor.moveToNext()) {
                    val colName = if (nameIdx >= 0) cursor.getString(nameIdx) else ""
                    val isNotNull = if (notNullIdx >= 0) cursor.getInt(notNullIdx) == 1 else false
                    if (colName in setOf("healthScore", "kcalPer100g", "proteinPer100g", "carbsPer100g", "fatPer100g") && isNotNull) {
                        needsNullableRecreate = true
                        break
                    }
                }
            }
            if (needsNullableRecreate) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `scanned_products_history_v10` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `barcode` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `brand` TEXT NOT NULL,
                        `healthScore` INTEGER,
                        `healthRating` TEXT NOT NULL,
                        `nutriScoreGrade` TEXT,
                        `novaGroup` INTEGER,
                        `additivesCount` INTEGER NOT NULL,
                        `kcalPer100g` REAL,
                        `proteinPer100g` REAL,
                        `carbsPer100g` REAL,
                        `fatPer100g` REAL,
                        `imageUrl` TEXT,
                        `scannedAtEpochMs` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                val legacyIncompleteExpr = """
                    (
                        COALESCE(`healthScore`, 0) = 0
                        AND (
                            `healthRating` = 'Incomplete Data'
                            OR LOWER(`healthRating`) LIKE '%incomplete%'
                            OR (
                                `nutriScoreGrade` IS NULL
                                AND COALESCE(`kcalPer100g`, 0.0) = 0.0
                                AND COALESCE(`proteinPer100g`, 0.0) = 0.0
                                AND COALESCE(`carbsPer100g`, 0.0) = 0.0
                                AND COALESCE(`fatPer100g`, 0.0) = 0.0
                            )
                        )
                    )
                """.trimIndent()
                db.execSQL(
                    """
                    INSERT INTO `scanned_products_history_v10` (
                        `id`, `barcode`, `name`, `brand`, `healthScore`, `healthRating`,
                        `nutriScoreGrade`, `novaGroup`, `additivesCount`,
                        `kcalPer100g`, `proteinPer100g`, `carbsPer100g`, `fatPer100g`,
                        `imageUrl`, `scannedAtEpochMs`
                    )
                    SELECT
                        `id`, `barcode`, `name`, `brand`,
                        CASE WHEN $legacyIncompleteExpr THEN NULL ELSE `healthScore` END,
                        `healthRating`,
                        `nutriScoreGrade`, `novaGroup`, `additivesCount`,
                        CASE WHEN $legacyIncompleteExpr AND `kcalPer100g` = 0.0 THEN NULL ELSE `kcalPer100g` END,
                        CASE WHEN $legacyIncompleteExpr AND `proteinPer100g` = 0.0 THEN NULL ELSE `proteinPer100g` END,
                        CASE WHEN $legacyIncompleteExpr AND `carbsPer100g` = 0.0 THEN NULL ELSE `carbsPer100g` END,
                        CASE WHEN $legacyIncompleteExpr AND `fatPer100g` = 0.0 THEN NULL ELSE `fatPer100g` END,
                        `imageUrl`, `scannedAtEpochMs`
                    FROM `scanned_products_history`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `scanned_products_history`")
                db.execSQL("ALTER TABLE `scanned_products_history_v10` RENAME TO `scanned_products_history`")
            } else {
                // v11 idempotent cleanup for databases that upgraded from v9 -> v10 with legacy non-null 0 placeholders.
                // Rows created natively in v10+ with incomplete rating data ALREADY store healthScore = NULL and
                // keep genuine measured 0.0 values (e.g. sparkling water / diet soda), so require healthScore = 0.
                db.execSQL(
                    """
                    UPDATE `scanned_products_history`
                    SET
                        `healthScore` = NULL,
                        `kcalPer100g` = CASE WHEN `kcalPer100g` = 0.0 THEN NULL ELSE `kcalPer100g` END,
                        `proteinPer100g` = CASE WHEN `proteinPer100g` = 0.0 THEN NULL ELSE `proteinPer100g` END,
                        `carbsPer100g` = CASE WHEN `carbsPer100g` = 0.0 THEN NULL ELSE `carbsPer100g` END,
                        `fatPer100g` = CASE WHEN `fatPer100g` = 0.0 THEN NULL ELSE `fatPer100g` END
                    WHERE
                        `healthScore` IS NOT NULL
                        AND `healthScore` = 0
                        AND `kcalPer100g` IS NOT NULL
                        AND `proteinPer100g` IS NOT NULL
                        AND `carbsPer100g` IS NOT NULL
                        AND `fatPer100g` IS NOT NULL
                        AND (
                            `healthRating` = 'Incomplete Data'
                            OR LOWER(`healthRating`) LIKE '%incomplete%'
                            OR (
                                `nutriScoreGrade` IS NULL
                                AND `kcalPer100g` = 0.0
                                AND `proteinPer100g` = 0.0
                                AND `carbsPer100g` = 0.0
                                AND `fatPer100g` = 0.0
                            )
                        )
                    """.trimIndent()
                )
            }

            // 4. Ensure every index required by schema v11 exists across all tables
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_workout_sessions_dateKey` ON `workout_sessions` (`dateKey`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_workout_sessions_startedAtEpochMs` ON `workout_sessions` (`startedAtEpochMs`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_workout_sets_sessionId` ON `workout_sets` (`sessionId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_workout_sets_exerciseName` ON `workout_sets` (`exerciseName`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_cardio_sessions_dateKey` ON `cardio_sessions` (`dateKey`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_food_logs_dateKey` ON `food_logs` (`dateKey`)")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_scanned_products_history_barcode` ON `scanned_products_history` (`barcode`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_grocery_items_checked` ON `grocery_items` (`checked`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_grocery_items_aisle` ON `grocery_items` (`aisle`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_biometric_logs_dateKey` ON `biometric_logs` (`dateKey`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_biometric_logs_externalRecordId` ON `biometric_logs` (`externalRecordId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_progress_photos_dateKey` ON `progress_photos` (`dateKey`)")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_habit_completions_habitId_dateKey` ON `habit_completions` (`habitId`, `dateKey`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_habit_completions_dateKey` ON `habit_completions` (`dateKey`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_fasting_sessions_endedAtEpochMs` ON `fasting_sessions` (`endedAtEpochMs`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_fasting_sessions_startedAtEpochMs` ON `fasting_sessions` (`startedAtEpochMs`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_hydration_logs_dateKey` ON `hydration_logs` (`dateKey`)")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_family_groups_inviteCode` ON `family_groups` (`inviteCode`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_family_members_groupId` ON `family_members` (`groupId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_shared_meal_plans_groupId` ON `shared_meal_plans` (`groupId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_shared_workout_goals_groupId` ON `shared_workout_goals` (`groupId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_injury_pain_logs_dateKey` ON `injury_pain_logs` (`dateKey`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_injury_pain_logs_active` ON `injury_pain_logs` (`active`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_cycle_logs_dateKey` ON `cycle_logs` (`dateKey`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_mobility_rom_logs_dateKey` ON `mobility_rom_logs` (`dateKey`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_mobility_rom_logs_jointMetric` ON `mobility_rom_logs` (`jointMetric`)")
        }

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) = ensureLatestSchemaObjects(db)
        }
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) = ensureLatestSchemaObjects(db)
        }
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) = ensureLatestSchemaObjects(db)
        }
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) = ensureLatestSchemaObjects(db)
        }
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) = ensureLatestSchemaObjects(db)
        }
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) = ensureLatestSchemaObjects(db)
        }
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) = ensureLatestSchemaObjects(db)
        }
        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) = ensureLatestSchemaObjects(db)
        }
        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) = ensureLatestSchemaObjects(db)
        }
        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) = ensureLatestSchemaObjects(db)
        }
        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) = ensureLatestSchemaObjects(db)
        }

        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.addColumnIfMissing("cycle_logs", "energyMoodRecorded", "INTEGER NOT NULL DEFAULT 0")
                // Prior check-ins automatically submitted 3 even with no rating.
                db.execSQL("UPDATE cycle_logs SET energyMoodRecorded = 1 WHERE energyMood IN (1,2,4,5)")
            }
        }

        val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Old free-form notes cannot reliably establish the origin of a record.
                db.addColumnIfMissing("workout_sessions", "origin", "TEXT NOT NULL DEFAULT 'UNKNOWN'")
                db.addColumnIfMissing("workout_sessions", "durationMethod", "TEXT NOT NULL DEFAULT 'UNKNOWN'")
            }
        }

        val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS fuel_records (recordKey TEXT NOT NULL PRIMARY KEY, payload TEXT NOT NULL)")
                for (table in listOf("food_logs", "favorite_foods")) {
                    db.addColumnIfMissing(table, "labelSource", "TEXT")
                    db.addColumnIfMissing(table, "missingFields", "TEXT")
                }
                db.addColumnIfMissing("favorite_foods", "barcode", "TEXT")
            }
        }

        val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.addColumnIfMissing("cardio_sessions", "elapsedSeconds", "INTEGER")
                db.addColumnIfMissing("cardio_sessions", "splitTimeline", "TEXT")
            }
        }

        val MIGRATION_16_17 = object : Migration(16, 17) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""CREATE TABLE IF NOT EXISTS family_shopping (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, groupId INTEGER NOT NULL,
                    name TEXT NOT NULL, quantityLabel TEXT NOT NULL, aisle TEXT NOT NULL,
                    checked INTEGER NOT NULL, FOREIGN KEY(groupId) REFERENCES family_groups(id)
                    ON UPDATE NO ACTION ON DELETE CASCADE)""")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_family_shopping_groupId ON family_shopping(groupId)")
            }
        }

        val MIGRATION_17_18 = object : Migration(17, 18) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `food_log_nutrients` (
                        `foodLogId` INTEGER NOT NULL,
                        `vitaminEMg` REAL NOT NULL,
                        `vitaminKMcg` REAL NOT NULL,
                        `vitaminB1Mg` REAL NOT NULL,
                        `vitaminB2Mg` REAL NOT NULL,
                        `vitaminB3Mg` REAL NOT NULL,
                        `vitaminB5Mg` REAL NOT NULL,
                        `vitaminB6Mg` REAL NOT NULL,
                        `vitaminB9Mcg` REAL NOT NULL,
                        `cholineMg` REAL NOT NULL,
                        `seleniumMcg` REAL NOT NULL,
                        `phosphorusMg` REAL NOT NULL,
                        `copperMg` REAL NOT NULL,
                        `manganeseMg` REAL NOT NULL,
                        `omega3G` REAL NOT NULL,
                        `addedSugarG` REAL NOT NULL,
                        `histidineMg` REAL NOT NULL,
                        `isoleucineMg` REAL NOT NULL,
                        `leucineMg` REAL NOT NULL,
                        `lysineMg` REAL NOT NULL,
                        `methionineMg` REAL NOT NULL,
                        `cysteineMg` REAL NOT NULL,
                        `phenylalanineMg` REAL NOT NULL,
                        `tyrosineMg` REAL NOT NULL,
                        `threonineMg` REAL NOT NULL,
                        `tryptophanMg` REAL NOT NULL,
                        `valineMg` REAL NOT NULL,
                        `microSource` TEXT NOT NULL,
                        `aminoConfidence` TEXT NOT NULL,
                        `aminoSourceLabel` TEXT NOT NULL,
                        PRIMARY KEY(`foodLogId`),
                        FOREIGN KEY(`foodLogId`) REFERENCES `food_logs`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `cached_food_products` (
                        `barcode` TEXT NOT NULL,
                        `payloadJson` TEXT NOT NULL,
                        `cachedAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`barcode`)
                    )
                    """.trimIndent()
                )
                db.addColumnIfMissing("daily_habits", "nutrientPayloadJson", "TEXT")
            }
        }

        private val DIRECT_MIGRATIONS_TO_12: Array<Migration> = (1..10).map { fromVersion ->
            object : Migration(fromVersion, 12) {
                override fun migrate(db: SupportSQLiteDatabase) = ensureLatestSchemaObjects(db)
            }
        }.toTypedArray()

        val ALL_MIGRATIONS = arrayOf(
            *DIRECT_MIGRATIONS_TO_12,
            MIGRATION_1_2,
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5,
            MIGRATION_5_6,
            MIGRATION_6_7,
            MIGRATION_7_8,
            MIGRATION_8_9,
            MIGRATION_9_10,
            MIGRATION_10_11,
            MIGRATION_11_12,
            MIGRATION_12_13,
            MIGRATION_13_14,
            MIGRATION_14_15,
            MIGRATION_15_16,
            MIGRATION_16_17,
            MIGRATION_17_18
        )

        fun getInstance(context: Context): CoreMetricDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    CoreMetricDatabase::class.java,
                    "coremetric_db"
                )
                    .addMigrations(*ALL_MIGRATIONS)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
