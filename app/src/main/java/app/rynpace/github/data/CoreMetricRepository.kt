package app.rynpace.github.data

import app.rynpace.github.data.local.BiometricLogEntity
import app.rynpace.github.data.local.CachedFoodProductEntity
import app.rynpace.github.data.local.CardioSessionEntity
import app.rynpace.github.data.local.CoreMetricDatabase
import app.rynpace.github.data.local.CustomExerciseEntity
import app.rynpace.github.data.local.CycleLogEntity
import app.rynpace.github.data.local.DailyStepEntity
import app.rynpace.github.data.local.FamilyGroupEntity
import app.rynpace.github.data.local.FamilyMemberEntity
import app.rynpace.github.data.local.FavoriteFoodEntity
import app.rynpace.github.data.local.FoodLogEntity
import app.rynpace.github.data.local.FoodLogNutrientsEntity
import app.rynpace.github.data.local.GroceryItemEntity
import app.rynpace.github.data.local.HabitCompletionEntity
import app.rynpace.github.data.local.HabitEntity
import app.rynpace.github.data.local.InjuryPainLogEntity
import app.rynpace.github.data.local.MobilityRomLogEntity
import app.rynpace.github.data.local.NutritionProfileEntity
import app.rynpace.github.data.local.ProgressPhotoEntity
import app.rynpace.github.data.local.ReadinessLogEntity
import app.rynpace.github.data.local.SavedRecipeEntity
import app.rynpace.github.data.local.ScannedProductHistoryEntity
import app.rynpace.github.data.local.SharedMealPlanEntity
import app.rynpace.github.data.local.SharedWorkoutGoalEntity
import app.rynpace.github.data.local.WorkoutRoutineEntity
import app.rynpace.github.data.local.WorkoutSessionEntity
import app.rynpace.github.data.local.WorkoutSessionWithSets
import app.rynpace.github.data.local.WorkoutSetEntity
import app.rynpace.github.data.local.isCalorieOnly
import androidx.room.withTransaction
import app.rynpace.github.data.network.BarcodeLookupException
import app.rynpace.github.data.network.BarcodeLookupFailureReason
import app.rynpace.github.data.network.OpenFoodFactsApi
import app.rynpace.github.data.network.OpenFoodFactsProduct
import app.rynpace.github.data.network.ScannedFoodProduct
import app.rynpace.github.data.network.YukaHealthScorer
import app.rynpace.github.data.nutrition.FoodNutrientInput
import app.rynpace.github.data.nutrition.MicronutrientAndAminoEngine
import app.rynpace.github.data.preferences.UserPreferencesRepository
import com.squareup.moshi.JsonDataException
import com.squareup.moshi.JsonEncodingException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import retrofit2.HttpException
import java.io.IOException
import kotlin.math.roundToInt

data class SavedWorkoutResult(
    val sessionId: Long,
    val newPrExercises: List<String>,
    val estimatedCaloriesBurned: Int
)

data class CopyFoodPreview(
    val fromDateKey: String,
    val toDateKey: String,
    val mealSlot: String?,
    val sourceItems: List<FoodLogEntity>,
    val newItems: List<FoodLogEntity>,
    val overlappingItems: List<FoodLogEntity>
)

data class DeletedHabitSnapshot(
    val habit: HabitEntity,
    val completions: List<HabitCompletionEntity>
)

data class CopyFoodBatchResult(
    val fromDateKey: String,
    val toDateKey: String,
    val mealSlot: String?,
    val insertedIds: List<Long>,
    val skippedDuplicates: Int,
    val insertedRows: List<FoodLogEntity> = emptyList()
)

class CoreMetricRepository(
    val database: CoreMetricDatabase,
    private val openFoodFactsApi: OpenFoodFactsApi,
    private val prefsRepo: UserPreferencesRepository? = null
) : HydrationStore by RoomHydrationStore(database.nutritionDao()),
    FastingStore by RoomFastingStore(database) {
    private val workoutDao = database.workoutDao()
    private val nutritionDao = database.nutritionDao()
    private val wellnessDao = database.wellnessDao()
    private val familyDao = database.familyDao()

    // --- Workouts, Routines & PR Detection ---
    fun observeWorkouts(): Flow<List<WorkoutSessionWithSets>> =
        workoutDao.observeSessionsWithSets()

    /** Daily aggregates avoid reading the user's entire cardio history to compute one date. */
    fun observeExerciseCaloriesForDate(dateKey: String): Flow<Int> = combine(
        workoutDao.observeExerciseCaloriesByDate(dateKey),
        workoutDao.observeCardioCaloriesByDate(dateKey),
        wellnessDao.observeStepsForDate(dateKey)
    ) { strengthKcal, cardioKcal, stepRow ->
        DailyEnergy.activityKcal(strengthKcal, cardioKcal, stepRow?.steps)
    }

    suspend fun getWorkoutsOnce(): List<WorkoutSessionWithSets> =
        workoutDao.getAllSessionsWithSetsOnce()

    suspend fun getWorkoutsByDateOnce(dateKey: String): List<WorkoutSessionWithSets> =
        workoutDao.getSessionsWithSetsByDateOnce(dateKey)

    suspend fun getRecentSetsForExercise(exerciseName: String): List<WorkoutSetEntity> =
        workoutDao.getRecentSetsForExercise(exerciseName)

    suspend fun saveWorkout(
        title: String,
        dateKey: String,
        durationMinutes: Int,
        notes: String,
        sets: List<WorkoutSetEntity>,
        startedAtEpochMs: Long = System.currentTimeMillis(),
        replacingSessionId: Long? = null
    ): SavedWorkoutResult {
        val totalVolume = sets.filter(UnifiedFitnessIntelligence::isCompletedWorkingSet).sumOf { it.weightKg * it.reps }
        val safeDuration = durationMinutes.coerceAtLeast(1)
        val estimatedBurn = DailyEnergy.strengthKcal(safeDuration, totalVolume)

        val session = WorkoutSessionEntity(
            id = replacingSessionId ?: 0L,
            title = title.trim().ifBlank { "Strength Session" },
            dateKey = dateKey,
            startedAtEpochMs = startedAtEpochMs,
            durationMinutes = safeDuration,
            notes = notes.trim(),
            totalVolumeKg = totalVolume,
            estimatedCaloriesBurned = estimatedBurn,
            prCount = 0,
            origin = "LOCAL",
            durationMethod = "RECORDED_DURATION"
        )

        var savedSessionId = 0L
        var prExercises: List<String> = emptyList()
        database.withTransaction {
            savedSessionId = if (replacingSessionId != null) {
                val previous = workoutDao.sessionForEdit(replacingSessionId)
                val edited = session.copy(
                    origin = previous?.origin ?: "UNKNOWN",
                    durationMethod = if (previous?.durationMinutes == safeDuration) previous.durationMethod else "USER_CORRECTED"
                )
                workoutDao.replaceWorkoutWithSets(replacingSessionId, edited, sets)
            } else {
                workoutDao.insertWorkoutWithSets(session, sets)
            }
            val prBySession = recomputeChronologicalPrCounts()
            prExercises = prBySession[savedSessionId].orEmpty()
        }

        return SavedWorkoutResult(
            sessionId = savedSessionId,
            newPrExercises = prExercises,
            estimatedCaloriesBurned = estimatedBurn
        )
    }

    suspend fun deleteWorkout(sessionId: Long) {
        database.withTransaction {
            workoutDao.deleteSessionById(sessionId)
            recomputeChronologicalPrCounts()
        }
    }

    /**
     * Audit 37: Chronologically replays all workout sessions ordered by (startedAtEpochMs ASC, id ASC)
     * and recomputes `prCount` for every session so edits, deletions, same-day lifts, and historical
     * backfills keep PR counts and badges aligned. Warm-up and incomplete sets are consistently excluded.
     */
    suspend fun recomputeChronologicalPrCounts(): Map<Long, List<String>> {
        val rows = workoutDao.chronologicalPrRows()
        val best = mutableMapOf<String, Double>()
        val result = linkedMapOf<Long, List<String>>()
        val names = linkedMapOf<String, String>()
        val estimates = mutableMapOf<String, Double>()
        var i = 0
        while (i < rows.size) {
            val session = rows[i]
            names.clear()
            estimates.clear()
            while (i < rows.size && rows[i].sessionId == session.sessionId) {
                val row = rows[i++]
                val name = row.exerciseName ?: continue
                val key = name.trim().lowercase(java.util.Locale.US)
                if (key.isEmpty()) continue
                val estimate = CoreMetricDomain.estimateOneRepMaxKg(row.weightKg ?: continue, row.reps ?: continue)
                if (key !in names) names[key] = name
                estimates[key] = maxOf(estimates[key] ?: 0.0, estimate)
            }
            val records = mutableListOf<String>()
            for ((key, name) in names) {
                val current = estimates.getValue(key)
                val previous = best[key]
                if (previous != null && current > previous + 0.1) records.add(name)
                if (current > 0.0) best[key] = maxOf(previous ?: 0.0, current)
            }
            if (session.prCount != records.size) {
                workoutDao.updateSessionPrCount(session.sessionId, records.size)
            }
            result[session.sessionId] = records
        }
        return result
    }

    // Reusable Routines
    fun observeRoutines(): Flow<List<WorkoutRoutineEntity>> = workoutDao.observeRoutines()

    suspend fun saveRoutine(name: String, splitTag: String, exercises: List<RoutineExerciseSpec>): Long {
        return workoutDao.upsertRoutine(
            WorkoutRoutineEntity(
                name = name.trim().ifBlank { "Custom Routine" },
                splitTag = splitTag.trim().ifBlank { "Custom" },
                exercisesSpec = CoreMetricDomain.encodeRoutineSpec(exercises)
            )
        )
    }

    suspend fun getAllRoutinesOnce(): List<WorkoutRoutineEntity> = workoutDao.getAllRoutinesOnce()

    internal suspend fun replaceStarterPlannedMeals(meals: List<PlannedMeal>) = database.withTransaction {
        val dao = database.nutritionDao()
        dao.fuelRecords()
            .filter { it.recordKey.startsWith("plan:starter_") }
            .forEach { dao.removeFuelRecord(it.recordKey) }
        meals.forEach { meal ->
            dao.writeFuelRecord(meal.record())
        }
    }

    suspend fun renameRoutine(id: Long, name: String) = workoutDao.renameRoutine(id, name)

    suspend fun deleteRoutine(id: Long) = workoutDao.deleteRoutine(id)

    // Custom Exercises
    fun observeCustomExercises(): Flow<List<CustomExerciseEntity>> =
        workoutDao.observeCustomExercises()

    suspend fun addCustomExercise(
        name: String,
        muscleGroup: String,
        equipment: String,
        notes: String = ""
    ): Long {
        return workoutDao.upsertCustomExercise(
            CustomExerciseEntity(
                name = name.trim(),
                muscleGroup = muscleGroup.trim().ifBlank { "Full Body" },
                equipment = equipment.trim().ifBlank { "Bodyweight" },
                notes = notes.trim()
            )
        )
    }

    suspend fun deleteCustomExercise(id: Long) = workoutDao.deleteCustomExercise(id)

    // --- Cardio & HIIT Sessions ---
    fun observeCardioSessions(): Flow<List<CardioSessionEntity>> =
        workoutDao.observeCardioSessions()

    suspend fun getAllCardioSessionsOnce(): List<CardioSessionEntity> =
        workoutDao.getAllCardioSessionsOnce()

    suspend fun logCardioSession(
        activityType: String,
        durationMinutes: Int,
        distanceKm: Double,
        caloriesBurned: Int? = null,
        avgHeartRateBpm: Int? = null,
        notes: String = "",
        dateKey: String = CoreMetricDomain.todayDateKey(),
        elapsedSeconds: Int? = null,
        splitTimeline: String? = null
    ): Long {
        val safeMin = durationMinutes.coerceAtLeast(1)
        val safeDist = distanceKm.coerceAtLeast(0.0)
        val latestWeightKg = nutritionDao.getAllBiometricsOnce()
            .firstOrNull { it.weightKg != null && it.weightKg > 25.0 }
            ?.weightKg
            ?: nutritionDao.getProfileOnce()?.weightKg?.takeIf { it > 25.0 }
            ?: 74.0
        val burn = caloriesBurned?.takeIf { it > 0 }
            ?: CoreMetricDomain.estimateCardioCalories(
                activityType = activityType,
                durationMinutes = safeMin,
                distanceKm = safeDist,
                bodyWeightKg = latestWeightKg
            )
        return workoutDao.insertCardioSession(
            CardioSessionEntity(
                dateKey = dateKey,
                activityType = activityType,
                durationMinutes = safeMin,
                distanceKm = safeDist,
                caloriesBurned = burn,
                avgHeartRateBpm = avgHeartRateBpm,
                elapsedSeconds = elapsedSeconds,
                splitTimeline = splitTimeline,
                notes = notes.trim()
            )
        )
    }

    suspend fun deleteCardioSession(id: Long) = workoutDao.deleteCardioSession(id)

    // --- Steps, Habits & Readiness (Wellness) ---
    // History must distinguish an absent reading from an explicitly logged zero.
    fun observeLoggedSteps(dateKey: String): Flow<DailyStepEntity?> =
        wellnessDao.observeStepsForDate(dateKey)

    fun observeStepsForDate(dateKey: String): Flow<DailyStepEntity> {
        val preferredGoalFlow: Flow<Int> = prefsRepo?.preferencesFlow?.map { it.dailyStepGoal }
            ?: wellnessDao.observeRecentSteps().map { rows -> rows.firstOrNull()?.goalSteps ?: 10000 }
        return combine(
            wellnessDao.observeStepsForDate(dateKey),
            preferredGoalFlow
        ) { row, preferredGoal ->
            row ?: DailyStepEntity(
                dateKey = dateKey,
                steps = 0,
                goalSteps = preferredGoal.coerceIn(1000, 50000)
            )
        }
    }

    fun observeRecentSteps(): Flow<List<DailyStepEntity>> = wellnessDao.observeRecentSteps()

    fun observeStepRange(from: String, through: String): Flow<List<DailyStepEntity>> =
        wellnessDao.observeStepRange(from, through)

    suspend fun updateDailySteps(dateKey: String, steps: Int, goalSteps: Int = 10000) {
        val clampedGoal = goalSteps.coerceIn(1000, 50000)
        if (prefsRepo != null) {
            val currentGoal = prefsRepo.preferencesFlow.first().dailyStepGoal
            if (currentGoal != clampedGoal) {
                prefsRepo.setDailyStepGoal(clampedGoal)
            }
        }
        wellnessDao.upsertDailySteps(
            DailyStepEntity(
                dateKey = dateKey,
                steps = steps.coerceAtLeast(0),
                goalSteps = clampedGoal,
                updatedAtEpochMs = System.currentTimeMillis()
            )
        )
    }

    suspend fun ensureDefaultHabitsSeeded() {
        if (wellnessDao.countHabits() == 0) {
            wellnessDao.insertHabits(
                listOf(
                    HabitEntity(name = "Creatine 5g", category = "Supplement", targetLabel = "5 g daily", sortOrder = 1),
                    HabitEntity(name = "10,000 Steps", category = "Activity", targetLabel = "10k steps", sortOrder = 2),
                    HabitEntity(name = "8 Hours Sleep", category = "Recovery", targetLabel = "7.5–8.5 h", sortOrder = 3),
                    HabitEntity(name = "10 min Mobility", category = "Recovery", targetLabel = "Stretch / Prep", sortOrder = 4),
                    HabitEntity(name = "Hit Protein Goal", category = "Nutrition", targetLabel = "Daily target", sortOrder = 5)
                )
            )
        }
    }

    fun observeHabits(): Flow<List<HabitEntity>> = wellnessDao.observeHabits()

    fun observeHabitCompletionsForDate(dateKey: String): Flow<List<HabitCompletionEntity>> =
        wellnessDao.observeHabitCompletionsForDate(dateKey)

    fun observeAllHabitCompletions(): Flow<List<HabitCompletionEntity>> =
        wellnessDao.observeAllHabitCompletions()

    suspend fun addHabit(name: String, category: String, targetLabel: String) {
        if (name.isBlank()) return
        wellnessDao.upsertHabit(
            HabitEntity(
                name = name.trim(),
                category = category.trim().ifBlank { "Recovery" },
                targetLabel = targetLabel.trim().ifBlank { "Daily" },
                sortOrder = 99
            )
        )
    }

    suspend fun addAndCompleteHabit(
        name: String,
        category: String,
        targetLabel: String,
        dateKey: String
    ): Long? {
        if (name.isBlank()) return null
        return database.withTransaction {
            val habitId = wellnessDao.upsertHabit(
                HabitEntity(
                    name = name.trim(),
                    category = category.trim().ifBlank { "Recovery" },
                    targetLabel = targetLabel.trim().ifBlank { "Daily" },
                    sortOrder = 99
                )
            )
            if (habitId > 0L) {
                wellnessDao.insertHabitCompletion(HabitCompletionEntity(habitId = habitId, dateKey = dateKey))
            }
            habitId
        }
    }

    suspend fun deleteHabit(id: Long) = wellnessDao.deleteHabit(id)

    suspend fun takeAndDeleteHabit(id: Long): DeletedHabitSnapshot? = database.withTransaction {
        val habit = wellnessDao.getAllHabitsOnce().firstOrNull { it.id == id } ?: return@withTransaction null
        val completions = wellnessDao.getAllHabitCompletionsOnce().filter { it.habitId == id }
        wellnessDao.deleteHabit(id)
        DeletedHabitSnapshot(habit = habit, completions = completions)
    }

    suspend fun restoreHabitSnapshot(snapshot: DeletedHabitSnapshot) = database.withTransaction {
        wellnessDao.upsertHabit(snapshot.habit)
        snapshot.completions.forEach { completion ->
            wellnessDao.insertHabitCompletion(completion)
        }
    }

    suspend fun toggleHabitCompletion(habitId: Long, dateKey: String, currentlyCompleted: Boolean) {
        if (currentlyCompleted) {
            wellnessDao.deleteHabitCompletion(habitId, dateKey)
        } else {
            wellnessDao.insertHabitCompletion(HabitCompletionEntity(habitId = habitId, dateKey = dateKey))
        }
    }

    fun observeReadinessForDate(dateKey: String): Flow<ReadinessLogEntity?> =
        wellnessDao.observeReadinessForDate(dateKey)

    fun observeRecentReadiness(): Flow<List<ReadinessLogEntity>> =
        wellnessDao.observeRecentReadiness()

    suspend fun saveReadiness(
        dateKey: String,
        sleepQuality: Int,
        energyLevel: Int,
        sorenessLevel: Int,
        stressLevel: Int,
        notes: String
    ): Int {
        val score = CoreMetricDomain.computeReadinessScore(sleepQuality, energyLevel, sorenessLevel, stressLevel)
        wellnessDao.upsertReadiness(
            ReadinessLogEntity(
                dateKey = dateKey,
                sleepQuality = sleepQuality.coerceIn(1, 5),
                energyLevel = energyLevel.coerceIn(1, 5),
                sorenessLevel = sorenessLevel.coerceIn(1, 5),
                stressLevel = stressLevel.coerceIn(1, 5),
                readinessScore = score,
                notes = notes.trim(),
                updatedAtEpochMs = System.currentTimeMillis()
            )
        )
        return score
    }

    suspend fun addWaterForUndo(day: String, amount: Int): app.rynpace.github.data.local.HydrationLogEntity {
        require(amount in 1..5000)
        val row = app.rynpace.github.data.local.HydrationLogEntity(
            dateKey = day, amountMl = amount, timeLabel = CoreMetricDomain.currentTimeLabel())
        return row.copy(id = nutritionDao.insertHydration(row))
    }

    suspend fun undoWater(row: app.rynpace.github.data.local.HydrationLogEntity) = database.withTransaction {
        if (nutritionDao.getHydrationByDateOnce(row.dateKey).any { it == row }) {
            nutritionDao.deleteHydrationById(row.id)
        }
    }

    // --- Nutrition, Micronutrients & Hydration ---
    fun observeTrainingOnDate(dateKey: String): Flow<Boolean> = workoutDao.observeTrainingOnDate(dateKey)

    fun observeDiaryDates(): Flow<List<String>> = nutritionDao.observeLoggedFoodDates()

    fun observeFoodLogsForDate(dateKey: String): Flow<List<FoodLogEntity>> =
        nutritionDao.observeFoodLogsByDate(dateKey)

    fun observeDailyEnergy(start: String, end: String) =
        nutritionDao.observeDailyEnergy(start, end)

    internal fun observeFoodWindow(end: String, days: Int): Flow<List<FoodLogEntity>> {
        require(days > 0)
        return nutritionDao.observeFoodLogRange(CoreMetricDomain.shiftDateKey(end, 1 - days), end)
    }

    fun observeAllFoodLogs(): Flow<List<FoodLogEntity>> =
        nutritionDao.observeAllFoodLogs()

    fun observeLoggingStreakDays(
        anchorDateKey: String = CoreMetricDomain.todayDateKey(),
        pauseUntilDateKey: String? = null
    ): Flow<Int> {
        return if (pauseUntilDateKey == null && prefsRepo != null) {
            combine(
                nutritionDao.observeLoggedFoodDates(),
                prefsRepo.preferencesFlow.map { it.streakPauseUntilDateKey to it.streakPauseWindows }
            ) { dates, (prefPauseUntil, prefPauseWindows) ->
                CoreMetricDomain.computeConsecutiveStreak(
                    loggedDates = dates.toSet(),
                    anchorDateKey = anchorDateKey,
                    pauseUntilDateKey = prefPauseUntil,
                    pauseWindows = prefPauseWindows
                )
            }
        } else {
            nutritionDao.observeLoggedFoodDates().map { dates ->
                CoreMetricDomain.computeConsecutiveStreak(
                    loggedDates = dates.toSet(),
                    anchorDateKey = anchorDateKey,
                    pauseUntilDateKey = pauseUntilDateKey.orEmpty()
                )
            }
        }
    }

    suspend fun getAllFoodLogsOnce(): List<FoodLogEntity> =
        nutritionDao.getAllFoodLogsOnce()

    suspend fun getFoodLogByIdOnce(id: Long): FoodLogEntity? =
        nutritionDao.getFoodLogByIdOnce(id)

    private val offProductAdapter by lazy {
        OpenFoodFactsApi.createMoshi().adapter(OpenFoodFactsProduct::class.java)
    }

    private fun buildNutrientsEntity(foodLogId: Long, entry: FoodLogEntity): FoodLogNutrientsEntity {
        val profile = MicronutrientAndAminoEngine.estimateProfileForFood(
            FoodNutrientInput(
                name = entry.name,
                brand = entry.brand,
                mealSlot = entry.mealSlot,
                servingGrams = entry.servingGrams,
                proteinG = entry.proteinG,
                isCalorieOnly = entry.isCalorieOnly,
                fiberG = entry.fiberG,
                sodiumMg = entry.sodiumMg,
                vitaminAMcg = entry.vitaminAMcg,
                vitaminCMg = entry.vitaminCMg,
                vitaminDMcg = entry.vitaminDMcg,
                vitaminB12Mcg = entry.vitaminB12Mcg,
                calciumMg = entry.calciumMg,
                ironMg = entry.ironMg,
                potassiumMg = entry.potassiumMg,
                magnesiumMg = entry.magnesiumMg,
                zincMg = entry.zincMg,
                missingFieldsCsv = entry.missingFields
            )
        )
        return FoodLogNutrientsEntity(
            foodLogId = foodLogId,
            vitaminEMg = profile.vitaminEMg,
            vitaminKMcg = profile.vitaminKMcg,
            vitaminB1Mg = profile.vitaminB1Mg,
            vitaminB2Mg = profile.vitaminB2Mg,
            vitaminB3Mg = profile.vitaminB3Mg,
            vitaminB5Mg = profile.vitaminB5Mg,
            vitaminB6Mg = profile.vitaminB6Mg,
            vitaminB9Mcg = profile.vitaminB9Mcg,
            cholineMg = profile.cholineMg,
            seleniumMcg = profile.seleniumMcg,
            phosphorusMg = profile.phosphorusMg,
            copperMg = profile.copperMg,
            manganeseMg = profile.manganeseMg,
            omega3G = profile.omega3G,
            addedSugarG = profile.addedSugarG,
            histidineMg = profile.histidineMg,
            isoleucineMg = profile.isoleucineMg,
            leucineMg = profile.leucineMg,
            lysineMg = profile.lysineMg,
            methionineMg = profile.methionineMg,
            cysteineMg = profile.cysteineMg,
            phenylalanineMg = profile.phenylalanineMg,
            tyrosineMg = profile.tyrosineMg,
            threonineMg = profile.threonineMg,
            tryptophanMg = profile.tryptophanMg,
            valineMg = profile.valineMg,
            microSource = entry.labelSource ?: profile.confidence.name,
            aminoConfidence = profile.confidence.name,
            aminoSourceLabel = profile.sourceLabel
        )
    }

    suspend fun addFoodLog(entry: FoodLogEntity): Long = database.withTransaction {
        val insertedId = nutritionDao.insertFoodLog(entry)
        if (insertedId > 0L) {
            nutritionDao.upsertFoodLogNutrients(buildNutrientsEntity(insertedId, entry))
        }
        insertedId
    }

    suspend fun deleteFoodLog(id: Long): Int =
        nutritionDao.deleteFoodLogById(id)

    suspend fun takeAndDeleteFoodLog(id: Long): FoodLogEntity? =
        nutritionDao.takeAndDeleteFoodLogById(id)

    suspend fun deleteFoodLogsByIds(ids: List<Long>): Int =
        if (ids.isEmpty()) 0 else nutritionDao.deleteFoodLogsByIds(ids)

    private fun foodCopyFingerprint(item: FoodLogEntity): String {
        val normBarcode = item.barcode?.trim()?.replace(" ", "")?.replace("-", "").orEmpty()
        val normBrand = item.brand.trim().lowercase()
        return listOf(
            item.mealSlot.trim().lowercase(),
            item.name.trim().lowercase(),
            normBrand,
            normBarcode,
            item.servingType.trim().uppercase(),
            item.servingGrams, item.calories, item.proteinG, item.carbsG, item.fatG, item.fiberG,
            item.sugarG, item.satFatG, item.sodiumMg, item.vitaminAMcg, item.vitaminCMg, item.vitaminDMcg,
            item.vitaminB12Mcg, item.calciumMg, item.ironMg, item.potassiumMg, item.magnesiumMg, item.zincMg,
            item.missingFields, item.labelSource
        ).joinToString("|")
    }

    suspend fun previewCopyFoodsFromDate(
        fromDateKey: String,
        toDateKey: String,
        mealSlot: String? = null
    ): CopyFoodPreview {
        val source = nutritionDao.getFoodLogsByDateOnce(fromDateKey)
            .filter { mealSlot == null || it.mealSlot.equals(mealSlot, ignoreCase = true) }
        val destination = nutritionDao.getFoodLogsByDateOnce(toDateKey)
            .filter { mealSlot == null || it.mealSlot.equals(mealSlot, ignoreCase = true) }

        val destCounts = destination
            .groupingBy { foodCopyFingerprint(it) }
            .eachCount()
            .toMutableMap()

        val newItems = mutableListOf<FoodLogEntity>()
        val overlappingItems = mutableListOf<FoodLogEntity>()
        for (item in source) {
            val fp = foodCopyFingerprint(item)
            val remaining = destCounts[fp] ?: 0
            if (remaining > 0) {
                destCounts[fp] = remaining - 1
                overlappingItems.add(item)
            } else {
                newItems.add(item)
            }
        }

        return CopyFoodPreview(
            fromDateKey = fromDateKey,
            toDateKey = toDateKey,
            mealSlot = mealSlot,
            sourceItems = source,
            newItems = newItems,
            overlappingItems = overlappingItems
        )
    }

    suspend fun copyFoodsFromDateTracked(
        fromDateKey: String,
        toDateKey: String,
        mealSlot: String? = null,
        includeOverlapping: Boolean = false,
        expected: CopyFoodPreview? = null
    ): CopyFoodBatchResult = database.withTransaction {
        val preview = previewCopyFoodsFromDate(fromDateKey, toDateKey, mealSlot)
        check(expected == null || expected == preview) { "Meal contents changed. Review the copy again." }
        val itemsToCopy = if (includeOverlapping) preview.sourceItems else preview.newItems
        if (itemsToCopy.isEmpty()) {
            return@withTransaction CopyFoodBatchResult(
                fromDateKey = fromDateKey,
                toDateKey = toDateKey,
                mealSlot = mealSlot,
                insertedIds = emptyList(),
                skippedDuplicates = preview.overlappingItems.size
            )
        }
        val now = System.currentTimeMillis()
        val copies = itemsToCopy.mapIndexed { index, item ->
            item.copy(
                id = 0L,
                dateKey = toDateKey,
                createdAtEpochMs = now + index
            )
        }
        val insertedIds = nutritionDao.insertFoodLogsReturningIds(copies)
        insertedIds.zip(copies).forEach { (id, copy) ->
            if (id > 0L) nutritionDao.upsertFoodLogNutrients(buildNutrientsEntity(id, copy))
        }
        return@withTransaction CopyFoodBatchResult(
            fromDateKey = fromDateKey,
            toDateKey = toDateKey,
            mealSlot = mealSlot,
            insertedIds = insertedIds,
            insertedRows = copies.zip(insertedIds) { row, id -> row.copy(id = id) },
            skippedDuplicates = if (includeOverlapping) 0 else preview.overlappingItems.size
        )
    }

    suspend fun copyFoodsFromDate(
        fromDateKey: String,
        toDateKey: String,
        mealSlot: String? = null,
        includeOverlapping: Boolean = false
    ): Int = copyFoodsFromDateTracked(
        fromDateKey = fromDateKey,
        toDateKey = toDateKey,
        mealSlot = mealSlot,
        includeOverlapping = includeOverlapping
    ).insertedIds.size

    suspend fun undoCopiedFoodBatch(insertedIds: List<Long>, rows: List<FoodLogEntity> = emptyList()): Int =
        database.withTransaction {
            val snapshots = rows.associateBy { it.id }
            deleteFoodLogsByIds(insertedIds.filter { id ->
                rows.isEmpty() || nutritionDao.getFoodLogByIdOnce(id) == snapshots[id]
            })
        }

    // Favorite foods for 1-tap logging
    fun observeFavoriteFoods(): Flow<List<FavoriteFoodEntity>> =
        nutritionDao.observeFavoriteFoods()

    suspend fun saveFavoriteFood(food: FavoriteFoodEntity): Long =
        nutritionDao.upsertFavoriteFood(food)

    suspend fun deleteFavoriteFood(id: Long) =
        nutritionDao.deleteFavoriteFood(id)

    fun observeConfiguredNutritionProfile(): Flow<NutritionProfileEntity?> =
        nutritionDao.observeProfile()

    fun observeNutritionProfile(): Flow<NutritionProfileEntity> =
        nutritionDao.observeProfile().map { it ?: NutritionProfileEntity() }

    suspend fun saveNutritionProfile(profile: NutritionProfileEntity) =
        nutritionDao.upsertProfile(profile)

    // --- Grocery List & Auto-Generation from Recipes + Family Meal Plans ---
    fun observeGroceryItems(): Flow<List<GroceryItemEntity>> =
        nutritionDao.observeGroceryItems()

    suspend fun addGroceryItem(name: String, quantityLabel: String, aisle: String? = null, sourceLabel: String = "Manual") {
        val clean = name.trim()
        if (clean.isBlank()) return
        val resolvedAisle = aisle?.takeIf { it.isNotBlank() } ?: CoreMetricDomain.classifyGroceryAisle(clean)
        nutritionDao.upsertGroceryItem(
            GroceryItemEntity(
                name = clean,
                quantityLabel = quantityLabel.trim(),
                aisle = resolvedAisle,
                checked = false,
                sourceLabel = sourceLabel
            )
        )
    }

    suspend fun setGroceryChecked(id: Long, checked: Boolean) =
        nutritionDao.setGroceryChecked(id, checked)

    suspend fun deleteGroceryItem(id: Long) =
        nutritionDao.deleteGroceryItem(id)

    suspend fun takeAndDeleteGroceryItem(id: Long): GroceryItemEntity? = database.withTransaction {
        val item = nutritionDao.getGroceryItemByIdOnce(id) ?: return@withTransaction null
        nutritionDao.deleteGroceryItem(id)
        item
    }

    suspend fun restoreGroceryItem(item: GroceryItemEntity) =
        nutritionDao.upsertGroceryItem(item)

    suspend fun clearCheckedGroceries() =
        nutritionDao.clearCheckedGroceries()

    suspend fun takeAndClearCheckedGroceries(): List<GroceryItemEntity> = database.withTransaction {
        val checked = nutritionDao.getAllGroceryItemsOnce().filter { it.checked }
        if (checked.isNotEmpty()) {
            nutritionDao.clearCheckedGroceries()
        }
        checked
    }

    suspend fun restoreGroceryItems(items: List<GroceryItemEntity>) {
        if (items.isNotEmpty()) {
            nutritionDao.insertGroceryItems(items)
        }
    }

    suspend fun generateGroceriesFromMealPlansAndRecipes(
        specificMealPlans: List<SharedMealPlanEntity>? = null,
        familyTarget: Long? = null,
        includeFamilyPlans: Boolean = true
    ): Int {
        val plans = specificMealPlans ?: if (includeFamilyPlans) familyDao.getAllSharedMealPlansOnce() else emptyList()
        require(familyTarget == null || (specificMealPlans != null && plans.all { it.groupId == familyTarget }))
        val recipes = nutritionDao.getSavedRecipesOnce()
        val itemsToInsert = mutableListOf<GroceryItemEntity>()

        plans.forEach { plan ->
            val rawTokens = if (plan.description.isNotBlank()) {
                plan.description.split(",", "\n", "•", ";")
            } else {
                listOf(plan.title)
            }
            rawTokens.map { it.trim() }.filter { it.length >= 2 }.forEach { token ->
                itemsToInsert.add(
                    GroceryItemEntity(
                        name = token,
                        quantityLabel = "${plan.dayOfWeek} ${MealSlot.fromKey(plan.mealSlot).label}",
                        aisle = CoreMetricDomain.classifyGroceryAisle(token),
                        checked = false,
                        sourceLabel = "Meal Plan"
                    )
                )
            }
        }

        if (specificMealPlans == null) {
            recipes.forEach { recipe ->
                val rawTokens = if (recipe.ingredientsSummary.isNotBlank()) {
                    recipe.ingredientsSummary.split(",", "\n", "•", ";")
                } else {
                    listOf(recipe.name)
                }
                rawTokens.map { it.trim() }.filter { it.length >= 2 }.forEach { token ->
                    itemsToInsert.add(
                        GroceryItemEntity(
                            name = token,
                            quantityLabel = recipe.name,
                            aisle = CoreMetricDomain.classifyGroceryAisle(token),
                            checked = false,
                            sourceLabel = "Recipe"
                        )
                    )
                }
            }
        }

        if (familyTarget != null) return database.withTransaction {
            if (familyDao.getGroupByIdOnce(familyTarget) == null) return@withTransaction 0
            val names = familyDao.shoppingOnce(familyTarget).map { it.name.trim().lowercase() }.toMutableSet()
            val rows = itemsToInsert.filter { names.add(it.name.trim().lowercase()) }.map {
                app.rynpace.github.data.local.FamilyShoppingItem(groupId = familyTarget, name = it.name,
                    quantityLabel = it.quantityLabel, aisle = it.aisle)
            }
            familyDao.addShopping(rows)
            rows.size
        }
        val existingNames = nutritionDao.observeGroceryItems()
            .first()
            .filter { !it.checked }
            .map { it.name.trim().lowercase() }
            .toSet()

        val deduped = itemsToInsert
            .distinctBy { it.name.lowercase() }
            .filter { it.name.trim().lowercase() !in existingNames }
        if (deduped.isNotEmpty()) {
            nutritionDao.insertGroceryItems(deduped)
        }
        return deduped.size
    }

    // --- Barcode Scan History, Lookup & Healthier Alternatives ---
    fun observeScanHistory(): Flow<List<ScannedProductHistoryEntity>> =
        nutritionDao.observeScanHistory()

    suspend fun deleteScanHistory(id: Long) = nutritionDao.deleteScanHistory(id)

    suspend fun lookupBarcode(rawBarcode: String): Result<ScannedFoodProduct> {
        val cleanCode = app.rynpace.github.data.nutrition.BarcodeNormalizer.sanitize(rawBarcode)
        if (cleanCode.length < 6) {
            return Result.failure(
                BarcodeLookupException(
                    reason = BarcodeLookupFailureReason.INVALID_BARCODE,
                    barcode = rawBarcode,
                    message = "Enter a valid numeric barcode (at least 6 digits)."
                )
            )
        }
        val candidates = app.rynpace.github.data.nutrition.BarcodeNormalizer.candidateLookupCodes(cleanCode)
        val fuelStore = FuelStore(database)
        for (candidate in candidates) {
            fuelStore.label(candidate)?.let { return Result.success(it.product()) }
        }

        var lastHttpError: HttpException? = null
        var lastNetworkError: Throwable? = null
        var lastMalformedError: Throwable? = null

        val nowMs = System.currentTimeMillis()
        val cacheTtlMs = 30L * 24L * 60L * 60L * 1000L

        for (candidate in candidates) {
            try {
                val response = openFoodFactsApi.getProductByBarcode(candidate)
                val product = response.product
                if (response.status == 1 && product != null) {
                    val mapped = YukaHealthScorer.mapProduct(product, fallbackBarcode = candidate)
                    runCatching {
                        val json = offProductAdapter.toJson(product)
                        nutritionDao.upsertCachedFoodProduct(
                            CachedFoodProductEntity(
                                barcode = candidate,
                                payloadJson = json,
                                cachedAtEpochMs = nowMs
                            )
                        )
                        nutritionDao.pruneExpiredCachedFoodProducts(nowMs - cacheTtlMs)
                    }
                    nutritionDao.upsertScanHistory(
                        ScannedProductHistoryEntity(
                            barcode = mapped.barcode,
                            name = mapped.name,
                            brand = mapped.brand,
                            healthScore = if (mapped.hasSufficientRatingData) mapped.healthScore else null,
                            healthRating = mapped.healthRating,
                            nutriScoreGrade = mapped.nutriScoreGrade,
                            novaGroup = mapped.novaGroup,
                            additivesCount = mapped.additives.size,
                            kcalPer100g = mapped.measuredKcalPer100g,
                            proteinPer100g = mapped.measuredProteinPer100g,
                            carbsPer100g = mapped.measuredCarbsPer100g,
                            fatPer100g = mapped.measuredFatPer100g,
                            imageUrl = mapped.imageUrl,
                            scannedAtEpochMs = nowMs
                        )
                    )
                    return Result.success(mapped)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: HttpException) {
                if (e.code() == 404) {
                    lastHttpError = e
                    continue
                }
                lastHttpError = e
                break
            } catch (e: JsonDataException) {
                lastMalformedError = e
                break
            } catch (e: JsonEncodingException) {
                lastMalformedError = e
                break
            } catch (e: IOException) {
                lastNetworkError = e
                break
            } catch (e: Exception) {
                lastNetworkError = e
                break
            }
        }

        if (lastMalformedError == null && (lastNetworkError != null || (lastHttpError != null && lastHttpError.code() != 404))) {
            for (candidate in candidates) {
                val cached = runCatching { nutritionDao.getCachedFoodProduct(candidate) }.getOrNull()
                if (cached != null && nowMs - cached.cachedAtEpochMs <= cacheTtlMs) {
                    val decoded = runCatching { offProductAdapter.fromJson(cached.payloadJson) }.getOrNull()
                    if (decoded != null) {
                        return Result.success(YukaHealthScorer.mapProduct(decoded, fallbackBarcode = candidate))
                    }
                }
            }
        }

        val offlineStaple = app.rynpace.github.shared.platform.BarcodeLookupCatalog.lookupOffline(cleanCode)
        if (offlineStaple != null && offlineStaple.found && lastMalformedError == null) {
            val servingMatch = Regex("""(\d+(?:\.\d+)?)\s*(g|ml)\b""", RegexOption.IGNORE_CASE).find(offlineStaple.servingLabel)
            val servingAmt = servingMatch?.groupValues?.getOrNull(1)?.toDoubleOrNull()?.takeIf { it > 0.0 } ?: 100.0
            val isVol = servingMatch?.groupValues?.getOrNull(2)?.equals("ml", ignoreCase = true) == true
            val scale = 100.0 / servingAmt
            return Result.success(
                ScannedFoodProduct(
                    barcode = offlineStaple.barcode,
                    name = offlineStaple.productName,
                    brand = offlineStaple.brand,
                    defaultServingG = servingAmt,
                    declaredServing = servingAmt,
                    volumeBasis = isVol,
                    kcalPer100g = offlineStaple.caloriesKcal * scale,
                    proteinPer100g = offlineStaple.proteinG * scale,
                    carbsPer100g = offlineStaple.carbsG * scale,
                    fatPer100g = offlineStaple.fatG * scale,
                    fiberPer100g = offlineStaple.fiberG * scale,
                    measuredKcalPer100g = offlineStaple.caloriesKcal * scale,
                    measuredProteinPer100g = offlineStaple.proteinG * scale,
                    measuredCarbsPer100g = offlineStaple.carbsG * scale,
                    measuredFatPer100g = offlineStaple.fatG * scale,
                    measuredFiberPer100g = offlineStaple.fiberG * scale,
                    measuredSugarPer100g = null,
                    measuredSatFatPer100g = null,
                    measuredSodiumMgPer100g = null,
                    hasSufficientRatingData = false,
                    healthScore = 0,
                    healthRating = "Offline Staple",
                    scoreExplanation = "Matched from bundled offline staple catalog.",
                    missingMicros = PackageLabel.DEFAULT_ALL_MICROS,
                    hasAllergenMetadata = false,
                    hasLabelsMetadata = false
                )
            )
        }

        lastMalformedError?.let { e ->
            return Result.failure(
                BarcodeLookupException(
                    reason = BarcodeLookupFailureReason.MALFORMED_RESPONSE,
                    barcode = cleanCode,
                    message = if (e is JsonEncodingException) {
                        "Received malformed JSON from Open Food Facts. Retry or log manually."
                    } else {
                        "Received an unreadable product payload from Open Food Facts. Retry or log manually."
                    },
                    cause = e
                )
            )
        }
        lastHttpError?.let { e ->
            val code = e.code()
            val (reason, msg) = when (code) {
                404 -> BarcodeLookupFailureReason.NOT_FOUND to
                    "Barcode $cleanCode was not found in Open Food Facts (HTTP 404). You can log this item manually or scan its nutrition label."
                429 -> BarcodeLookupFailureReason.RATE_LIMITED to
                    "Open Food Facts is rate-limiting requests right now (HTTP 429). Wait a moment and retry, or log manually."
                in 500..599 -> BarcodeLookupFailureReason.SERVER_ERROR to
                    "Open Food Facts is temporarily unavailable (HTTP $code). Retry in a moment or log manually."
                else -> BarcodeLookupFailureReason.SERVER_ERROR to
                    "Unexpected response from Open Food Facts (HTTP $code). Retry or log manually."
            }
            return Result.failure(
                BarcodeLookupException(
                    reason = reason,
                    barcode = cleanCode,
                    httpStatusCode = code,
                    message = msg,
                    cause = e
                )
            )
        }
        lastNetworkError?.let { e ->
            return Result.failure(
                BarcodeLookupException(
                    reason = BarcodeLookupFailureReason.OFFLINE_OR_NETWORK,
                    barcode = cleanCode,
                    message = if (e is IOException) {
                        "You appear to be offline or the connection timed out. Check your connection and retry, or log manually."
                    } else {
                        "Could not reach Open Food Facts (${e.localizedMessage ?: "network error"})."
                    },
                    cause = e
                )
            )
        }
        return Result.failure(
            BarcodeLookupException(
                reason = BarcodeLookupFailureReason.NOT_FOUND,
                barcode = cleanCode,
                message = "Barcode $cleanCode was not found in Open Food Facts. You can log this item manually or scan its nutrition label."
            )
        )
    }

    suspend fun fetchHealthierAlternatives(product: ScannedFoodProduct): List<ScannedFoodProduct> {
        val category = product.primaryCategoryTag?.takeIf { it.isNotBlank() } ?: return emptyList()
        return try {
            val response = openFoodFactsApi.findHealthierAlternatives(categoryTag = category)
            response.products
                .mapNotNull { raw ->
                    val mapped = YukaHealthScorer.mapProduct(raw)
                    if (mapped.barcode == product.barcode || mapped.name.isBlank()) null else mapped
                }
                .filter { it.healthScore > product.healthScore && it.healthScore >= 60 }
                .sortedByDescending { it.healthScore }
                .take(4)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    // --- Live Food Database Search (blended with Offline USDA Whole-Food Catalog) ---
    suspend fun searchFoods(query: String): Result<List<ScannedFoodProduct>> {
        val trimmed = query.trim()
        if (trimmed.length < 2) {
            return Result.failure(IllegalArgumentException("Type at least 2 characters to search foods."))
        }
        val offlineMatches = app.rynpace.github.data.nutrition.MealTextParser.searchCatalog(trimmed)
            .take(5)
            .map { food ->
                ScannedFoodProduct(
                    barcode = "usda_${food.id}",
                    name = food.name,
                    brand = "Whole Food (USDA Reference)",
                    defaultServingG = food.defaultServingGrams,
                    declaredServing = food.defaultServingGrams,
                    volumeBasis = false,
                    kcalPer100g = food.kcalPer100g,
                    proteinPer100g = food.proteinPer100g,
                    carbsPer100g = food.carbsPer100g,
                    fatPer100g = food.fatPer100g,
                    fiberPer100g = food.fiberPer100g ?: 0.0,
                    ironMgPer100g = food.ironMgPer100g ?: 0.0,
                    calciumMgPer100g = food.calciumMgPer100g ?: 0.0,
                    potassiumMgPer100g = food.potassiumMgPer100g ?: 0.0,
                    vitaminCMgPer100g = food.vitaminCMgPer100g ?: 0.0,
                    magnesiumMgPer100g = food.magnesiumMgPer100g ?: 0.0,
                    measuredKcalPer100g = food.kcalPer100g,
                    measuredProteinPer100g = food.proteinPer100g,
                    measuredCarbsPer100g = food.carbsPer100g,
                    measuredFatPer100g = food.fatPer100g,
                    measuredFiberPer100g = food.fiberPer100g,
                    measuredSugarPer100g = null,
                    measuredSatFatPer100g = null,
                    measuredSodiumMgPer100g = null,
                    hasSufficientRatingData = true,
                    healthScore = 88,
                    healthRating = "Whole Food",
                    scoreExplanation = "Unprocessed whole food from bundled USDA FoodData Central reference.",
                    missingMicros = setOfNotNull(
                        "vitaminA",
                        if (food.vitaminCMgPer100g == null) "vitaminC" else null,
                        "vitaminD",
                        "vitaminB12",
                        if (food.calciumMgPer100g == null) "calcium" else null,
                        if (food.ironMgPer100g == null) "iron" else null,
                        if (food.potassiumMgPer100g == null) "potassium" else null,
                        if (food.magnesiumMgPer100g == null) "magnesium" else null,
                        "zinc"
                    ),
                    hasAllergenMetadata = false,
                    hasLabelsMetadata = false
                )
            }
        return try {
            val response = openFoodFactsApi.searchProducts(query = trimmed)
            val remoteItems = response.products
                .filter { !it.productNameEn.isNullOrBlank() || !it.productName.isNullOrBlank() }
                .map { YukaHealthScorer.mapProduct(it) }
                .sortedBy { if (it.hasMissingCoreMacros) 1 else 0 }
                .distinctBy { "${it.name.lowercase()}|${it.brand.lowercase()}" }
            Result.success((offlineMatches + remoteItems).distinctBy { "${it.name.lowercase()}|${it.brand.lowercase()}" })
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpException) {
            if (offlineMatches.isNotEmpty()) {
                Result.success(offlineMatches)
            } else {
                val msg = when (e.code()) {
                    429 -> "Open Food Facts is rate-limiting searches right now (HTTP 429). Try again shortly."
                    in 500..599 -> "Open Food Facts search is temporarily unavailable (HTTP ${e.code()})."
                    else -> "Food search failed (HTTP ${e.code()})."
                }
                Result.failure(Exception(msg, e))
            }
        } catch (e: Exception) {
            if (offlineMatches.isNotEmpty()) {
                Result.success(offlineMatches)
            } else {
                Result.failure(Exception("Food search failed (${e.localizedMessage ?: "network error"})."))
            }
        }
    }

    // --- Saved Recipes & Meals ---
    fun observeSavedRecipes(): Flow<List<SavedRecipeEntity>> =
        nutritionDao.observeSavedRecipes()

    suspend fun saveRecipe(recipe: SavedRecipeEntity): Long =
        nutritionDao.upsertRecipe(recipe)

    suspend fun deleteRecipe(id: Long) = nutritionDao.deleteRecipe(id)

    // --- Intermittent Fasting ---
    // --- Biometrics & Visual Progress Photos ---
    fun observeBiometrics(): Flow<List<BiometricLogEntity>> =
        nutritionDao.observeBiometrics()

    suspend fun getAllBiometricsOnce(): List<BiometricLogEntity> =
        nutritionDao.getAllBiometricsOnce()

    suspend fun addBiometricLog(entry: BiometricLogEntity): Long =
        nutritionDao.insertBiometric(entry)

    /**
     * Upserts a Health Connect weight measurement using its stable external record ID,
     * updating only sync-owned fields while preserving tape measurements, body fat %,
     * unrelated synced metrics, and custom user notes (#95).
     */
    suspend fun upsertHealthConnectWeights(
        measurements: List<app.rynpace.github.data.platform.HealthConnectWeightMeasurement>
    ) {
        if (measurements.isEmpty()) return
        database.withTransaction {
            measurements.forEach { measurement ->
                upsertHealthConnectWeight(measurement)
            }
        }
    }

    suspend fun upsertHealthConnectWeight(
        measurement: app.rynpace.github.data.platform.HealthConnectWeightMeasurement
    ): Long {
        val externalId = "hc_weight:${measurement.recordId}"
        val existing = nutritionDao.getBiometricByExternalRecordId(externalId)
        val preservedNotes = existing?.notes?.takeIf { it.isNotBlank() } ?: "Synced via Health Connect"
        val entry = existing?.copy(
            dateKey = measurement.localDateKey,
            weightKg = measurement.weightKg,
            notes = preservedNotes,
            recordedAtEpochMs = measurement.measuredAtEpochMs,
            sourceType = "HEALTH_CONNECT",
            externalRecordId = externalId
        ) ?: BiometricLogEntity(
            dateKey = measurement.localDateKey,
            weightKg = measurement.weightKg,
            notes = preservedNotes,
            recordedAtEpochMs = measurement.measuredAtEpochMs,
            sourceType = "HEALTH_CONNECT",
            externalRecordId = externalId
        )
        return nutritionDao.insertBiometric(entry)
    }

    /**
     * Upserts a dedicated Health Connect RestingHeartRateRecord measurement using its stable
     * external record ID, updating only sync-owned fields while preserving user tape
     * measurements and custom notes (#95).
     */
    suspend fun upsertHealthConnectRestingHr(
        measurement: app.rynpace.github.data.platform.HealthConnectRestingHrMeasurement
    ): Long {
        val externalId = "hc_rhr:${measurement.recordId}"
        val existing = nutritionDao.getBiometricByExternalRecordId(externalId)
        val preservedNotes = existing?.notes?.takeIf { it.isNotBlank() } ?: "Synced via Health Connect"
        val entry = existing?.copy(
            dateKey = measurement.localDateKey,
            restingHrBpm = measurement.bpm,
            notes = preservedNotes,
            recordedAtEpochMs = measurement.measuredAtEpochMs,
            sourceType = "HEALTH_CONNECT",
            externalRecordId = externalId
        ) ?: BiometricLogEntity(
            dateKey = measurement.localDateKey,
            restingHrBpm = measurement.bpm,
            notes = preservedNotes,
            recordedAtEpochMs = measurement.measuredAtEpochMs,
            sourceType = "HEALTH_CONNECT",
            externalRecordId = externalId
        )
        return nutritionDao.insertBiometric(entry)
    }

    /**
     * Upserts a Health Connect biometric snapshot (e.g. sleep duration) in place so repeated syncs
     * never create duplicate rows on the same date, never clobber manual biometric rows, and
     * preserve tape measurements (waist, chest, arms, thighs, shoulders), bodyFatPct, and notes (#95).
     */
    suspend fun upsertHealthConnectBiometric(
        dateKey: String,
        weightKg: Double?,
        restingHrBpm: Int?,
        sleepHours: Double?
    ): Long {
        val existing = nutritionDao.getBiometricsByDateOnce(dateKey)
            .firstOrNull {
                it.externalRecordId == null && (
                    it.sourceType.equals("HEALTH_CONNECT", ignoreCase = true) ||
                        it.notes == "Synced via Health Connect"
                    )
            }
        val preservedNotes = existing?.notes?.takeIf { it.isNotBlank() } ?: "Synced via Health Connect"
        val entry = existing?.copy(
            dateKey = dateKey,
            weightKg = weightKg ?: existing.weightKg,
            restingHrBpm = restingHrBpm ?: existing.restingHrBpm,
            sleepHours = sleepHours ?: existing.sleepHours,
            notes = preservedNotes,
            sourceType = "HEALTH_CONNECT",
            externalRecordId = null
        ) ?: BiometricLogEntity(
            dateKey = dateKey,
            weightKg = weightKg,
            restingHrBpm = restingHrBpm,
            sleepHours = sleepHours,
            notes = preservedNotes,
            recordedAtEpochMs = System.currentTimeMillis(),
            sourceType = "HEALTH_CONNECT",
            externalRecordId = null
        )
        return nutritionDao.insertBiometric(entry)
    }

    suspend fun deleteBiometricLog(id: Long) = nutritionDao.deleteBiometric(id)

    suspend fun takeAndDeleteBiometricLog(id: Long): BiometricLogEntity? = database.withTransaction {
        val entry = nutritionDao.getBiometricByIdOnce(id) ?: return@withTransaction null
        nutritionDao.deleteBiometric(id)
        entry
    }

    suspend fun restoreBiometricLog(entry: BiometricLogEntity): Long =
        nutritionDao.insertBiometric(entry)

    fun observeProgressPhotos(): Flow<List<ProgressPhotoEntity>> =
        nutritionDao.observeProgressPhotos()

    suspend fun addProgressPhoto(photo: ProgressPhotoEntity): Long =
        nutritionDao.insertProgressPhoto(photo)

    suspend fun deleteProgressPhoto(id: Long) =
        nutritionDao.deleteProgressPhoto(id)

    // --- Injury / Pain Body Map, Cycle Tracking, & Mobility ROM ---
    fun observeAllInjuries(): Flow<List<InjuryPainLogEntity>> =
        wellnessDao.observeAllInjuries()

    fun observeActiveInjuries(): Flow<List<InjuryPainLogEntity>> =
        wellnessDao.observeActiveInjuries()

    suspend fun getAllInjuriesOnce(): List<InjuryPainLogEntity> =
        wellnessDao.getAllInjuriesOnce()

    suspend fun saveInjuryLog(entry: InjuryPainLogEntity): Long =
        wellnessDao.upsertInjury(entry)

    suspend fun setInjuryActive(id: Long, active: Boolean) =
        wellnessDao.setInjuryActive(id, active)

    suspend fun deleteInjuryLog(id: Long) =
        wellnessDao.deleteInjury(id)

    suspend fun takeAndDeleteInjuryLog(id: Long): InjuryPainLogEntity? = database.withTransaction {
        val entry = wellnessDao.getInjuryByIdOnce(id) ?: return@withTransaction null
        wellnessDao.deleteInjury(id)
        entry
    }

    fun observeCycleLogs(): Flow<List<CycleLogEntity>> =
        wellnessDao.observeCycleLogs()

    suspend fun getAllCycleLogsOnce(): List<CycleLogEntity> =
        wellnessDao.getAllCycleLogsOnce()

    suspend fun addCycleLog(entry: CycleLogEntity): Long =
        wellnessDao.insertCycleLog(entry)

    suspend fun deleteCycleLog(id: Long) =
        wellnessDao.deleteCycleLog(id)

    fun observeMobilityRomLogs(): Flow<List<MobilityRomLogEntity>> =
        wellnessDao.observeMobilityRomLogs()

    suspend fun getAllMobilityRomLogsOnce(): List<MobilityRomLogEntity> =
        wellnessDao.getAllMobilityRomLogsOnce()

    suspend fun addMobilityRomLog(entry: MobilityRomLogEntity): Long =
        wellnessDao.insertMobilityRomLog(entry)

    suspend fun deleteMobilityRomLog(id: Long) =
        wellnessDao.deleteMobilityRomLog(id)

    suspend fun takeAndDeleteMobilityRomLog(id: Long): MobilityRomLogEntity? = database.withTransaction {
        val entry = wellnessDao.getMobilityRomLogByIdOnce(id) ?: return@withTransaction null
        wellnessDao.deleteMobilityRomLog(id)
        entry
    }

    // --- Family Sharing ---
    fun observeFamilyGroups(): Flow<List<FamilyGroupEntity>> =
        familyDao.observeFamilyGroups()

    fun observeFamilyMembers(groupId: Long): Flow<List<FamilyMemberEntity>> =
        familyDao.observeMembers(groupId)

    fun observeSharedMealPlans(groupId: Long): Flow<List<SharedMealPlanEntity>> =
        familyDao.observeMealPlans(groupId)

    fun observeSharedWorkoutGoals(groupId: Long): Flow<List<SharedWorkoutGoalEntity>> =
        familyDao.observeWorkoutGoals(groupId)

    suspend fun createFamilyGroup(groupName: String, creatorName: String): Result<FamilyGroupEntity> {
        val trimmedGroup = groupName.trim()
        val trimmedCreator = creatorName.trim()
        if (trimmedGroup.isBlank() || trimmedCreator.isBlank()) {
            return Result.failure(IllegalArgumentException("Enter both a family group name and your name."))
        }
        return try {
            val code = CoreMetricDomain.generateInviteCode().uppercase()
            val group = FamilyGroupEntity(
                name = trimmedGroup,
                inviteCode = code,
                createdBy = trimmedCreator
            )
            val id = database.withTransaction {
                val insertedId = familyDao.insertGroup(group)
                familyDao.insertMember(
                    FamilyMemberEntity(
                        groupId = insertedId,
                        displayName = trimmedCreator,
                        role = "Organizer",
                        isActiveProfile = true
                    )
                )
                insertedId
            }
            Result.success(group.copy(id = id))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun joinFamilyByInviteCode(inviteCode: String, memberName: String): Result<FamilyGroupEntity> {
        val cleanCode = inviteCode.trim().uppercase()
        val trimmedMember = memberName.trim()
        if (cleanCode.length < 4 || trimmedMember.isBlank()) {
            return Result.failure(IllegalArgumentException("Enter a valid invite code and your display name."))
        }
        return try {
            val existing = familyDao.findGroupByInviteCode(cleanCode)
            if (existing != null) {
                database.withTransaction {
                    val memberId = familyDao.insertMember(
                        FamilyMemberEntity(
                            groupId = existing.id,
                            displayName = trimmedMember,
                            role = "Member",
                            isActiveProfile = true
                        )
                    )
                    familyDao.setActiveMember(existing.id, memberId)
                }
                Result.success(existing)
            } else {
                Result.failure(
                    NoSuchElementException(
                        "No family group with code $cleanCode found on this device. Ask the organizer to export a Family Pack JSON file and tap Import Pack."
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun addFamilyMember(groupId: Long, displayName: String): Result<Unit> {
        val clean = displayName.trim()
        if (clean.isBlank()) return Result.failure(IllegalArgumentException("Member name cannot be blank."))
        database.withTransaction {
            val id = familyDao.insertMember(
                FamilyMemberEntity(
                    groupId = groupId,
                    displayName = clean,
                    role = "Member",
                    isActiveProfile = false
                )
            )
            familyDao.setActiveMember(groupId, id)
        }
        return Result.success(Unit)
    }

    suspend fun switchActiveFamilyMember(groupId: Long, memberId: Long) {
        database.withTransaction {
            if (familyDao.getMembersForGroupOnce(groupId).any { it.id == memberId }) {
                familyDao.setActiveMember(groupId, memberId)
            }
        }
    }

    suspend fun removeFamilyMember(groupId: Long, memberId: Long): Boolean =
        database.withTransaction {
            val members = familyDao.getMembersForGroupOnce(groupId)
            if (members.size < 2 || members.none { it.id == memberId }) return@withTransaction false
            val remaining = members.filterNot { it.id == memberId }
            val editor = remaining.firstOrNull { it.isActiveProfile } ?: remaining.first()
            if (familyDao.removeMember(groupId, memberId) != 1) return@withTransaction false
            // Goal assignments and historical author names are snapshots, independent of membership.
            familyDao.setActiveMember(groupId, editor.id)
            true
        }

    suspend fun deleteFamilyGroup(groupId: Long) {
        familyDao.deleteGroup(groupId)
    }

    suspend fun saveSharedMealPlan(plan: SharedMealPlanEntity) {
        familyDao.upsertMealPlan(plan.copy(updatedAtEpochMs = System.currentTimeMillis()))
    }

    suspend fun deleteSharedMealPlan(planId: Long) {
        familyDao.deleteMealPlan(planId)
    }

    suspend fun takeAndDeleteSharedMealPlan(planId: Long): SharedMealPlanEntity? = database.withTransaction {
        val plan = familyDao.getSharedMealPlanByIdOnce(planId) ?: return@withTransaction null
        familyDao.deleteMealPlan(planId)
        plan
    }

    suspend fun restoreSharedMealPlan(plan: SharedMealPlanEntity) = database.withTransaction {
        check(familyDao.getGroupByIdOnce(plan.groupId) != null) { "Group no longer exists" }
        familyDao.upsertMealPlan(plan)
    }

    suspend fun getSharedWorkoutGoalByIdOnce(goalId: Long): SharedWorkoutGoalEntity? =
        familyDao.getWorkoutGoalByIdOnce(goalId)

    suspend fun saveSharedWorkoutGoal(goal: SharedWorkoutGoalEntity) {
        familyDao.upsertWorkoutGoal(goal.copy(updatedAtEpochMs = System.currentTimeMillis()))
    }

    suspend fun deleteSharedWorkoutGoal(goalId: Long) {
        familyDao.deleteWorkoutGoal(goalId)
    }

    suspend fun takeAndDeleteSharedWorkoutGoal(goalId: Long): SharedWorkoutGoalEntity? = database.withTransaction {
        val goal = familyDao.getWorkoutGoalByIdOnce(goalId) ?: return@withTransaction null
        familyDao.deleteWorkoutGoal(goalId)
        goal
    }

    suspend fun restoreSharedWorkoutGoal(goal: SharedWorkoutGoalEntity) = database.withTransaction {
        check(familyDao.getGroupByIdOnce(goal.groupId) != null) { "Group no longer exists" }
        familyDao.upsertWorkoutGoal(goal)
    }
}
