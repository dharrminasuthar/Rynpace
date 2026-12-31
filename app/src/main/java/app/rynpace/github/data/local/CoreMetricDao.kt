package app.rynpace.github.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

data class DailyFoodEnergy(val dateKey: String, val calories: Double, val incomplete: Int = 0)

data class PrReplayRow(
    val sessionId: Long,
    val prCount: Int,
    val exerciseName: String?,
    val weightKg: Double?,
    val reps: Int?
)

@Dao
interface WorkoutDao {
    @Query("SELECT * FROM workout_sessions WHERE dateKey = :date ORDER BY startedAtEpochMs DESC")
    fun observeSessionsOnDay(date: String): Flow<List<WorkoutSessionEntity>>

    @Query("SELECT * FROM cardio_sessions WHERE dateKey = :date ORDER BY startedAtEpochMs DESC")
    fun observeCardioOnDay(date: String): Flow<List<CardioSessionEntity>>

    @Query("SELECT * FROM workout_sessions WHERE id = :sessionId")
    suspend fun sessionForEdit(sessionId: Long): WorkoutSessionEntity?

    // Keep empty sessions so deleting the last working set can clear an existing badge.
    @Query("""
        SELECT s.id AS sessionId, s.prCount AS prCount,
               w.exerciseName AS exerciseName, w.weightKg AS weightKg, w.reps AS reps
        FROM workout_sessions s
        LEFT JOIN workout_sets w ON w.sessionId = s.id
            AND w.completed = 1 AND w.setType != 'WARMUP' COLLATE NOCASE
        ORDER BY s.startedAtEpochMs, s.id, w.id
    """)
    suspend fun chronologicalPrRows(): List<PrReplayRow>

    @Transaction
    @Query("SELECT * FROM workout_sessions ORDER BY startedAtEpochMs DESC")
    fun observeSessionsWithSets(): Flow<List<WorkoutSessionWithSets>>

    @Query("SELECT COALESCE(SUM(estimatedCaloriesBurned), 0) FROM workout_sessions WHERE dateKey = :dateKey")
    fun observeExerciseCaloriesByDate(dateKey: String): Flow<Int>

    @Transaction
    @Query("SELECT * FROM workout_sessions ORDER BY startedAtEpochMs DESC")
    suspend fun getAllSessionsWithSetsOnce(): List<WorkoutSessionWithSets>

    @Transaction
    @Query("SELECT * FROM workout_sessions WHERE dateKey = :dateKey ORDER BY startedAtEpochMs DESC")
    suspend fun getSessionsWithSetsByDateOnce(dateKey: String): List<WorkoutSessionWithSets>

    @Query("SELECT EXISTS(SELECT 1 FROM workout_sessions WHERE dateKey = :dateKey)")
    suspend fun hasWorkoutOnDate(dateKey: String): Boolean

    @Query("SELECT EXISTS(SELECT 1 FROM workout_sessions WHERE dateKey = :dateKey) OR " +
        "EXISTS(SELECT 1 FROM cardio_sessions WHERE dateKey = :dateKey)")
    fun observeTrainingOnDate(dateKey: String): Flow<Boolean>

    @Query(
        """
        SELECT ws.* FROM workout_sets ws
        INNER JOIN workout_sessions s ON s.id = ws.sessionId
        WHERE LOWER(ws.exerciseName) = LOWER(:exerciseName)
        ORDER BY s.startedAtEpochMs DESC, ws.setOrder ASC
        LIMIT 12
        """
    )
    suspend fun getRecentSetsForExercise(exerciseName: String): List<WorkoutSetEntity>

    @Query("SELECT * FROM workout_sets WHERE LOWER(exerciseName) = LOWER(:exerciseName)")
    suspend fun getAllSetsForExercise(exerciseName: String): List<WorkoutSetEntity>

    @Upsert
    suspend fun insertSession(session: WorkoutSessionEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSets(sets: List<WorkoutSetEntity>)

    @Query("DELETE FROM workout_sessions WHERE id = :sessionId")
    suspend fun deleteSessionById(sessionId: Long)

    @Query("UPDATE workout_sessions SET prCount = :prCount WHERE id = :sessionId")
    suspend fun updateSessionPrCount(sessionId: Long, prCount: Int)

    @Transaction
    suspend fun insertWorkoutWithSets(
        session: WorkoutSessionEntity,
        sets: List<WorkoutSetEntity>
    ): Long {
        val sessionId = insertSession(session).let { if (it > 0L) it else session.id }
        insertSets(sets.map { it.copy(sessionId = sessionId) })
        return sessionId
    }

    @Transaction
    suspend fun replaceWorkoutWithSets(
        oldSessionId: Long,
        session: WorkoutSessionEntity,
        sets: List<WorkoutSetEntity>
    ): Long {
        deleteSessionById(oldSessionId)
        val sessionId = insertSession(session).let { if (it > 0L) it else session.id }
        insertSets(sets.map { it.copy(sessionId = sessionId) })
        return sessionId
    }

    // Reusable workout routines & split templates
    @Query("SELECT * FROM workout_routines ORDER BY createdAtEpochMs DESC")
    fun observeRoutines(): Flow<List<WorkoutRoutineEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRoutine(routine: WorkoutRoutineEntity): Long

    @Query("UPDATE workout_routines SET name = :name WHERE id = :id")
    suspend fun renameRoutine(id: Long, name: String): Int

    @Query("DELETE FROM workout_routines WHERE id = :id")
    suspend fun deleteRoutine(id: Long)

    @Query("SELECT * FROM workout_routines ORDER BY createdAtEpochMs DESC")
    suspend fun getAllRoutinesOnce(): List<WorkoutRoutineEntity>

    // Custom exercises
    @Query("SELECT * FROM custom_exercises ORDER BY name ASC")
    fun observeCustomExercises(): Flow<List<CustomExerciseEntity>>

    @Query("SELECT * FROM custom_exercises ORDER BY name ASC")
    suspend fun getAllCustomExercisesOnce(): List<CustomExerciseEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCustomExercise(exercise: CustomExerciseEntity): Long

    @Query("DELETE FROM custom_exercises WHERE id = :id")
    suspend fun deleteCustomExercise(id: Long)

    // Cardio & HIIT sessions
    @Query("SELECT * FROM cardio_sessions ORDER BY startedAtEpochMs DESC")
    fun observeCardioSessions(): Flow<List<CardioSessionEntity>>

    @Query("SELECT COALESCE(SUM(caloriesBurned), 0) FROM cardio_sessions WHERE dateKey = :dateKey")
    fun observeCardioCaloriesByDate(dateKey: String): Flow<Int>

    @Query("SELECT * FROM cardio_sessions ORDER BY startedAtEpochMs DESC")
    suspend fun getAllCardioSessionsOnce(): List<CardioSessionEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM cardio_sessions WHERE dateKey = :dateKey)")
    suspend fun hasCardioOnDate(dateKey: String): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCardioSession(session: CardioSessionEntity): Long

    @Query("DELETE FROM cardio_sessions WHERE id = :id")
    suspend fun deleteCardioSession(id: Long)

    // Bulk clear for full JSON restore
    @Query("DELETE FROM workout_sessions")
    suspend fun deleteAllSessions()

    @Query("DELETE FROM workout_routines")
    suspend fun deleteAllRoutines()

    @Query("DELETE FROM custom_exercises")
    suspend fun deleteAllCustomExercises()

    @Query("DELETE FROM cardio_sessions")
    suspend fun deleteAllCardioSessions()
}

@Dao
interface NutritionDao {
    @Query("SELECT * FROM food_logs WHERE dateKey BETWEEN :start AND :end ORDER BY dateKey")
    fun observeFoodLogRange(start: String, end: String): Flow<List<FoodLogEntity>>

    @Query("SELECT * FROM hydration_logs WHERE dateKey BETWEEN :start AND :end ORDER BY dateKey")
    fun observeHydrationLogRange(start: String, end: String): Flow<List<HydrationLogEntity>>

    @Query("SELECT * FROM fuel_records ORDER BY recordKey")
    fun observeFuelRecords(): Flow<List<FuelRecordEntity>>

    @Query("SELECT * FROM fuel_records WHERE recordKey = :key")
    suspend fun fuelRecord(key: String): FuelRecordEntity?

    @Query("SELECT * FROM fuel_records ORDER BY recordKey")
    suspend fun fuelRecords(): List<FuelRecordEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun writeFuelRecord(record: FuelRecordEntity)

    @Query("DELETE FROM fuel_records WHERE recordKey = :key")
    suspend fun removeFuelRecord(key: String)

    @Query("DELETE FROM fuel_records")
    suspend fun clearFuelRecords()

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun restoreDeletedFood(entry: FoodLogEntity): Long

    @Query("""
        SELECT dateKey, SUM(calories) AS calories,
            MAX(CASE WHEN (',' || COALESCE(missingFields, '') || ',') LIKE '%,calories,%'
                THEN 1 ELSE 0 END) AS incomplete
        FROM food_logs
        WHERE dateKey BETWEEN :start AND :end
        GROUP BY dateKey ORDER BY dateKey
    """)
    fun observeDailyEnergy(start: String, end: String): Flow<List<DailyFoodEnergy>>

    @Query("SELECT * FROM food_logs WHERE dateKey = :dateKey ORDER BY createdAtEpochMs ASC")
    fun observeFoodLogsByDate(dateKey: String): Flow<List<FoodLogEntity>>

    @Query("SELECT * FROM food_logs ORDER BY dateKey DESC, createdAtEpochMs DESC")
    fun observeAllFoodLogs(): Flow<List<FoodLogEntity>>

    @Query("SELECT * FROM food_logs ORDER BY createdAtEpochMs DESC, id DESC LIMIT 80")
    fun observeRecentFoods(): Flow<List<FoodLogEntity>>

    @Query("SELECT DISTINCT dateKey FROM food_logs ORDER BY dateKey DESC")
    fun observeLoggedFoodDates(): Flow<List<String>>

    @Query("SELECT * FROM food_logs WHERE dateKey = :dateKey ORDER BY createdAtEpochMs ASC")
    suspend fun getFoodLogsByDateOnce(dateKey: String): List<FoodLogEntity>

    @Query("SELECT * FROM food_logs ORDER BY dateKey DESC, createdAtEpochMs DESC")
    suspend fun getAllFoodLogsOnce(): List<FoodLogEntity>

    @Query("SELECT * FROM food_logs WHERE id = :id LIMIT 1")
    suspend fun getFoodLogByIdOnce(id: Long): FoodLogEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFoodLog(entry: FoodLogEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFoodLogs(entries: List<FoodLogEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFoodLogsReturningIds(entries: List<FoodLogEntity>): List<Long>

    @Query("DELETE FROM food_logs WHERE id = :id")
    suspend fun deleteFoodLogById(id: Long): Int

    @Transaction
    suspend fun takeAndDeleteFoodLogById(id: Long): FoodLogEntity? {
        val existing = getFoodLogByIdOnce(id) ?: return null
        val affectedRows = deleteFoodLogById(id)
        return if (affectedRows == 1) existing else null
    }

    @Query("DELETE FROM food_logs WHERE id IN (:ids)")
    suspend fun deleteFoodLogsByIds(ids: List<Long>): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFoodLogNutrients(nutrients: FoodLogNutrientsEntity)

    @Query("SELECT * FROM food_log_nutrients WHERE foodLogId IN (:foodLogIds)")
    suspend fun getFoodLogNutrientsByFoodIds(foodLogIds: List<Long>): List<FoodLogNutrientsEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCachedFoodProduct(entry: CachedFoodProductEntity)

    @Query("SELECT * FROM cached_food_products WHERE barcode = :barcode LIMIT 1")
    suspend fun getCachedFoodProduct(barcode: String): CachedFoodProductEntity?

    @Query("DELETE FROM cached_food_products WHERE cachedAtEpochMs < :cutoffEpochMs")
    suspend fun pruneExpiredCachedFoodProducts(cutoffEpochMs: Long)

    // Favorite foods for 1-tap logging
    @Query("SELECT * FROM favorite_foods ORDER BY createdAtEpochMs DESC")
    fun observeFavoriteFoods(): Flow<List<FavoriteFoodEntity>>

    @Query("SELECT * FROM favorite_foods ORDER BY createdAtEpochMs DESC")
    suspend fun getAllFavoriteFoodsOnce(): List<FavoriteFoodEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFavoriteFood(food: FavoriteFoodEntity): Long

    @Query("DELETE FROM favorite_foods WHERE id = :id")
    suspend fun deleteFavoriteFood(id: Long)

    @Query("SELECT * FROM hydration_logs WHERE dateKey = :dateKey ORDER BY createdAtEpochMs DESC")
    fun observeHydrationByDate(dateKey: String): Flow<List<HydrationLogEntity>>

    @Query("SELECT * FROM hydration_logs WHERE dateKey = :dateKey ORDER BY createdAtEpochMs DESC")
    suspend fun getHydrationByDateOnce(dateKey: String): List<HydrationLogEntity>

    @Query("SELECT * FROM hydration_logs ORDER BY createdAtEpochMs DESC")
    suspend fun getAllHydrationOnce(): List<HydrationLogEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHydration(entry: HydrationLogEntity): Long

    @Query("DELETE FROM hydration_logs WHERE id = :id")
    suspend fun deleteHydrationById(id: Long)

    @Query("SELECT * FROM nutrition_profile WHERE id = 1")
    fun observeProfile(): Flow<NutritionProfileEntity?>

    @Query("SELECT * FROM nutrition_profile WHERE id = 1")
    suspend fun getProfileOnce(): NutritionProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProfile(profile: NutritionProfileEntity)

    @Query("DELETE FROM nutrition_profile")
    suspend fun deleteProfile()

    // Barcode scan history
    @Query("SELECT * FROM scanned_products_history ORDER BY scannedAtEpochMs DESC LIMIT 30")
    fun observeScanHistory(): Flow<List<ScannedProductHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertScanHistory(item: ScannedProductHistoryEntity)

    @Query("DELETE FROM scanned_products_history WHERE id = :id")
    suspend fun deleteScanHistory(id: Long)

    // Saved recipes & meals
    @Query("SELECT * FROM saved_recipes ORDER BY createdAtEpochMs DESC")
    fun observeSavedRecipes(): Flow<List<SavedRecipeEntity>>

    @Query("SELECT * FROM saved_recipes ORDER BY createdAtEpochMs DESC")
    suspend fun getSavedRecipesOnce(): List<SavedRecipeEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRecipe(recipe: SavedRecipeEntity): Long

    @Query("DELETE FROM saved_recipes WHERE id = :id")
    suspend fun deleteRecipe(id: Long)

    // Grocery List
    @Query("SELECT * FROM grocery_items ORDER BY checked ASC, aisle ASC, createdAtEpochMs DESC")
    fun observeGroceryItems(): Flow<List<GroceryItemEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGroceryItems(items: List<GroceryItemEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGroceryItem(item: GroceryItemEntity): Long

    @Query("UPDATE grocery_items SET checked = :checked WHERE id = :id")
    suspend fun setGroceryChecked(id: Long, checked: Boolean)

    @Query("DELETE FROM grocery_items WHERE id = :id")
    suspend fun deleteGroceryItem(id: Long)

    @Query("DELETE FROM grocery_items WHERE checked = 1")
    suspend fun clearCheckedGroceries()

    // Intermittent Fasting tracker
    @Query("SELECT * FROM fasting_sessions WHERE endedAtEpochMs IS NULL ORDER BY startedAtEpochMs DESC LIMIT 1")
    fun observeActiveFasting(): Flow<FastingSessionEntity?>

    @Query("SELECT * FROM fasting_sessions WHERE endedAtEpochMs IS NOT NULL ORDER BY startedAtEpochMs DESC LIMIT 10")
    fun observeCompletedFastings(): Flow<List<FastingSessionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFasting(session: FastingSessionEntity): Long

    @Query("UPDATE fasting_sessions SET endedAtEpochMs = :endedAt WHERE id = :id")
    suspend fun endFasting(id: Long, endedAt: Long)

    @Query("UPDATE fasting_sessions SET endedAtEpochMs = :endedAt WHERE endedAtEpochMs IS NULL")
    suspend fun closeAllOpenFastings(endedAt: Long)

    // Biometrics & full body measurements
    @Query("SELECT * FROM biometric_logs ORDER BY recordedAtEpochMs DESC")
    fun observeBiometrics(): Flow<List<BiometricLogEntity>>

    @Query("SELECT * FROM biometric_logs ORDER BY recordedAtEpochMs DESC")
    suspend fun getAllBiometricsOnce(): List<BiometricLogEntity>

    @Query("SELECT * FROM biometric_logs WHERE dateKey = :dateKey ORDER BY recordedAtEpochMs DESC")
    suspend fun getBiometricsByDateOnce(dateKey: String): List<BiometricLogEntity>

    @Query("SELECT * FROM biometric_logs WHERE id = :id LIMIT 1")
    suspend fun getBiometricByIdOnce(id: Long): BiometricLogEntity?

    @Query("SELECT * FROM biometric_logs WHERE externalRecordId = :externalRecordId LIMIT 1")
    suspend fun getBiometricByExternalRecordId(externalRecordId: String): BiometricLogEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBiometric(entry: BiometricLogEntity): Long

    @Query("DELETE FROM biometric_logs WHERE id = :id")
    suspend fun deleteBiometric(id: Long)

    // Visual progress photos
    @Query("SELECT * FROM progress_photos ORDER BY createdAtEpochMs DESC")
    fun observeProgressPhotos(): Flow<List<ProgressPhotoEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProgressPhoto(photo: ProgressPhotoEntity): Long

    @Query("DELETE FROM progress_photos WHERE id = :id")
    suspend fun deleteProgressPhoto(id: Long)

    @Query("SELECT * FROM progress_photos ORDER BY createdAtEpochMs DESC")
    suspend fun getAllProgressPhotosOnce(): List<ProgressPhotoEntity>

    @Query("DELETE FROM progress_photos")
    suspend fun deleteAllProgressPhotos()

    // Bulk read/clear helpers for full JSON backup & restore
    @Query("SELECT * FROM scanned_products_history ORDER BY scannedAtEpochMs DESC")
    suspend fun getAllScanHistoryOnce(): List<ScannedProductHistoryEntity>

    @Query("SELECT * FROM grocery_items ORDER BY createdAtEpochMs DESC")
    suspend fun getAllGroceryItemsOnce(): List<GroceryItemEntity>

    @Query("SELECT * FROM grocery_items WHERE id = :id LIMIT 1")
    suspend fun getGroceryItemByIdOnce(id: Long): GroceryItemEntity?

    @Query("SELECT * FROM fasting_sessions ORDER BY startedAtEpochMs DESC")
    suspend fun getAllFastingsOnce(): List<FastingSessionEntity>

    @Query("DELETE FROM food_logs")
    suspend fun deleteAllFoodLogs()

    @Query("DELETE FROM favorite_foods")
    suspend fun deleteAllFavoriteFoods()

    @Query("DELETE FROM hydration_logs")
    suspend fun deleteAllHydration()

    @Query("DELETE FROM scanned_products_history")
    suspend fun deleteAllScanHistory()

    @Query("DELETE FROM saved_recipes")
    suspend fun deleteAllRecipes()

    @Query("DELETE FROM grocery_items")
    suspend fun deleteAllGroceryItems()

    @Query("DELETE FROM fasting_sessions")
    suspend fun deleteAllFastings()

    @Query("DELETE FROM biometric_logs")
    suspend fun deleteAllBiometrics()
}

@Dao
interface WellnessDao {
    @Query("SELECT * FROM readiness_logs WHERE dateKey BETWEEN :start AND :end ORDER BY dateKey")
    fun observeReadinessLogRange(start: String, end: String): Flow<List<ReadinessLogEntity>>

    // Daily steps
    @Query("SELECT * FROM daily_steps WHERE dateKey = :dateKey")
    fun observeStepsForDate(dateKey: String): Flow<DailyStepEntity?>

    @Query("SELECT * FROM daily_steps ORDER BY dateKey DESC LIMIT 14")
    fun observeRecentSteps(): Flow<List<DailyStepEntity>>

    @Query("SELECT * FROM daily_steps WHERE dateKey BETWEEN :from AND :through ORDER BY dateKey")
    fun observeStepRange(from: String, through: String): Flow<List<DailyStepEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDailySteps(entity: DailyStepEntity)

    // Habits & daily checklist
    @Query("SELECT * FROM daily_habits ORDER BY sortOrder ASC, id ASC")
    fun observeHabits(): Flow<List<HabitEntity>>

    @Query("SELECT COUNT(*) FROM daily_habits")
    suspend fun countHabits(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHabits(habits: List<HabitEntity>)

    @Upsert
    suspend fun upsertHabit(habit: HabitEntity): Long

    @Query("DELETE FROM daily_habits WHERE id = :id")
    suspend fun deleteHabit(id: Long)

    @Query("SELECT * FROM habit_completions WHERE dateKey = :dateKey")
    fun observeHabitCompletionsForDate(dateKey: String): Flow<List<HabitCompletionEntity>>

    @Query("SELECT * FROM habit_completions ORDER BY dateKey DESC")
    fun observeAllHabitCompletions(): Flow<List<HabitCompletionEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertHabitCompletion(completion: HabitCompletionEntity)

    @Query("DELETE FROM habit_completions WHERE habitId = :habitId AND dateKey = :dateKey")
    suspend fun deleteHabitCompletion(habitId: Long, dateKey: String)

    // Readiness & soreness check-in
    @Query("SELECT * FROM readiness_logs WHERE dateKey = :dateKey")
    fun observeReadinessForDate(dateKey: String): Flow<ReadinessLogEntity?>

    @Query("SELECT * FROM readiness_logs ORDER BY dateKey DESC LIMIT 14")
    fun observeRecentReadiness(): Flow<List<ReadinessLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReadiness(log: ReadinessLogEntity)

    // Snapshot & backup/restore helpers
    @Query("SELECT * FROM daily_steps WHERE dateKey = :dateKey")
    suspend fun getStepsForDateOnce(dateKey: String): DailyStepEntity?

    @Query("SELECT * FROM daily_steps ORDER BY dateKey DESC")
    suspend fun getAllStepsOnce(): List<DailyStepEntity>

    @Query("SELECT * FROM daily_habits ORDER BY sortOrder ASC, id ASC")
    suspend fun getAllHabitsOnce(): List<HabitEntity>

    @Query("SELECT * FROM habit_completions ORDER BY dateKey DESC")
    suspend fun getAllHabitCompletionsOnce(): List<HabitCompletionEntity>

    @Query("SELECT * FROM readiness_logs ORDER BY dateKey DESC")
    suspend fun getAllReadinessOnce(): List<ReadinessLogEntity>

    @Query("DELETE FROM daily_steps")
    suspend fun deleteAllSteps()

    @Query("DELETE FROM daily_habits")
    suspend fun deleteAllHabits()

    @Query("DELETE FROM readiness_logs")
    suspend fun deleteAllReadiness()

    // Injury / Pain Body Map logs
    @Query("SELECT * FROM injury_pain_logs ORDER BY active DESC, createdAtEpochMs DESC")
    fun observeAllInjuries(): Flow<List<InjuryPainLogEntity>>

    @Query("SELECT * FROM injury_pain_logs WHERE active = 1 ORDER BY painScale DESC, createdAtEpochMs DESC")
    fun observeActiveInjuries(): Flow<List<InjuryPainLogEntity>>

    @Query("SELECT * FROM injury_pain_logs ORDER BY createdAtEpochMs DESC")
    suspend fun getAllInjuriesOnce(): List<InjuryPainLogEntity>

    @Query("SELECT * FROM injury_pain_logs WHERE id = :id LIMIT 1")
    suspend fun getInjuryByIdOnce(id: Long): InjuryPainLogEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertInjury(entry: InjuryPainLogEntity): Long

    @Query("UPDATE injury_pain_logs SET active = :active WHERE id = :id")
    suspend fun setInjuryActive(id: Long, active: Boolean)

    @Query("DELETE FROM injury_pain_logs WHERE id = :id")
    suspend fun deleteInjury(id: Long)

    // Cycle-Synced physiology logs
    @Query("SELECT * FROM cycle_logs ORDER BY dateKey DESC, createdAtEpochMs DESC")
    fun observeCycleLogs(): Flow<List<CycleLogEntity>>

    @Query("SELECT * FROM cycle_logs ORDER BY dateKey DESC, createdAtEpochMs DESC")
    suspend fun getAllCycleLogsOnce(): List<CycleLogEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCycleLog(entry: CycleLogEntity): Long

    @Query("DELETE FROM cycle_logs WHERE id = :id")
    suspend fun deleteCycleLog(id: Long)

    // Mobility ROM longevity logs
    @Query("SELECT * FROM mobility_rom_logs ORDER BY dateKey DESC, createdAtEpochMs DESC")
    fun observeMobilityRomLogs(): Flow<List<MobilityRomLogEntity>>

    @Query("SELECT * FROM mobility_rom_logs ORDER BY dateKey DESC, createdAtEpochMs DESC")
    suspend fun getAllMobilityRomLogsOnce(): List<MobilityRomLogEntity>

    @Query("SELECT * FROM mobility_rom_logs WHERE id = :id LIMIT 1")
    suspend fun getMobilityRomLogByIdOnce(id: Long): MobilityRomLogEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMobilityRomLog(entry: MobilityRomLogEntity): Long

    @Query("DELETE FROM mobility_rom_logs WHERE id = :id")
    suspend fun deleteMobilityRomLog(id: Long)

    @Query("DELETE FROM injury_pain_logs")
    suspend fun deleteAllInjuries()

    @Query("DELETE FROM cycle_logs")
    suspend fun deleteAllCycleLogs()

    @Query("DELETE FROM mobility_rom_logs")
    suspend fun deleteAllMobilityRomLogs()
}

@Dao
interface FamilyDao {
    @Query("SELECT * FROM family_shopping WHERE groupId = :groupId ORDER BY checked, aisle, id")
    fun shopping(groupId: Long): Flow<List<FamilyShoppingItem>>

    @Query("SELECT * FROM family_shopping WHERE groupId = :groupId ORDER BY id")
    suspend fun shoppingOnce(groupId: Long): List<FamilyShoppingItem>

    @Insert
    suspend fun addShopping(items: List<FamilyShoppingItem>)

    @Query("UPDATE family_shopping SET checked = :checked WHERE id = :item AND groupId = :groupId")
    suspend fun checkShopping(groupId: Long, item: Long, checked: Boolean)

    @Query("DELETE FROM family_shopping WHERE id = :item AND groupId = :groupId")
    suspend fun deleteShopping(groupId: Long, item: Long)

    @Query("DELETE FROM family_shopping WHERE checked = 1 AND groupId = :groupId")
    suspend fun clearShopping(groupId: Long)


    @Query("SELECT * FROM family_groups ORDER BY createdAtEpochMs DESC")
    fun observeFamilyGroups(): Flow<List<FamilyGroupEntity>>

    @Query("SELECT * FROM family_groups WHERE inviteCode = UPPER(:code) OR UPPER(inviteCode) = UPPER(:code) LIMIT 1")
    suspend fun findGroupByInviteCode(code: String): FamilyGroupEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertGroup(group: FamilyGroupEntity): Long

    @Query("DELETE FROM family_groups WHERE id = :groupId")
    suspend fun deleteGroup(groupId: Long)

    @Query("SELECT * FROM family_members WHERE groupId = :groupId ORDER BY id ASC")
    fun observeMembers(groupId: Long): Flow<List<FamilyMemberEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMember(member: FamilyMemberEntity): Long

    @Query("UPDATE family_members SET isActiveProfile = (id = :memberId) WHERE groupId = :groupId")
    suspend fun setActiveMember(groupId: Long, memberId: Long)

    @Query("DELETE FROM family_members WHERE groupId = :groupId AND id = :memberId")
    suspend fun removeMember(groupId: Long, memberId: Long): Int

    @Query("SELECT * FROM shared_meal_plans WHERE groupId = :groupId ORDER BY updatedAtEpochMs DESC")
    fun observeMealPlans(groupId: Long): Flow<List<SharedMealPlanEntity>>

    @Query("SELECT * FROM shared_meal_plans")
    suspend fun getAllSharedMealPlansOnce(): List<SharedMealPlanEntity>

    @Query("SELECT * FROM shared_meal_plans WHERE id = :planId LIMIT 1")
    suspend fun getSharedMealPlanByIdOnce(planId: Long): SharedMealPlanEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMealPlan(plan: SharedMealPlanEntity): Long

    @Query("DELETE FROM shared_meal_plans WHERE id = :planId")
    suspend fun deleteMealPlan(planId: Long)

    @Query("SELECT * FROM shared_workout_goals WHERE groupId = :groupId ORDER BY completed ASC, updatedAtEpochMs DESC")
    fun observeWorkoutGoals(groupId: Long): Flow<List<SharedWorkoutGoalEntity>>

    @Query("SELECT * FROM shared_workout_goals WHERE id = :goalId LIMIT 1")
    suspend fun getWorkoutGoalByIdOnce(goalId: Long): SharedWorkoutGoalEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWorkoutGoal(goal: SharedWorkoutGoalEntity): Long

    @Update
    suspend fun updateWorkoutGoal(goal: SharedWorkoutGoalEntity)

    @Query("DELETE FROM shared_workout_goals WHERE id = :goalId")
    suspend fun deleteWorkoutGoal(goalId: Long)

    // Backup/restore & Family Pack export helpers
    @Query("SELECT * FROM family_groups ORDER BY createdAtEpochMs DESC")
    suspend fun getAllGroupsOnce(): List<FamilyGroupEntity>

    @Query("SELECT * FROM family_groups WHERE id = :groupId LIMIT 1")
    suspend fun getGroupByIdOnce(groupId: Long): FamilyGroupEntity?

    @Query("SELECT * FROM family_members WHERE groupId = :groupId ORDER BY id ASC")
    suspend fun getMembersForGroupOnce(groupId: Long): List<FamilyMemberEntity>

    @Query("SELECT * FROM shared_meal_plans WHERE groupId = :groupId ORDER BY updatedAtEpochMs DESC")
    suspend fun getMealPlansForGroupOnce(groupId: Long): List<SharedMealPlanEntity>

    @Query("SELECT * FROM shared_workout_goals WHERE groupId = :groupId ORDER BY updatedAtEpochMs DESC")
    suspend fun getWorkoutGoalsForGroupOnce(groupId: Long): List<SharedWorkoutGoalEntity>

    @Query("DELETE FROM family_groups")
    suspend fun deleteAllGroups()
}
